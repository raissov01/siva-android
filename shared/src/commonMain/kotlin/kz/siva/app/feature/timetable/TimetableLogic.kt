package kz.siva.app.feature.timetable

import kotlinx.datetime.LocalDate
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.minusDays
import kz.siva.app.logic.plusDays

/* Pure logic of the group / official timetable, the twin of frontend/src/lib/groups.ts (parity, one day's classes with
   the starosta's one-day changes, subgroup labels, the picker tree). No UI, no storage, so unit tests run it. */

object TtLogic {
    const val EVERY = "every"
    const val NUM = "num"
    const val DEN = "den"

    private val CYR = mapOf("A" to "А", "B" to "Б", "C" to "В")

    fun parseDate(s: String?): LocalDate? = if (AlmatyDate.isYmd(s)) LocalDate.parse(s!!) else null

    fun mondayOf(d: LocalDate): LocalDate = d.minusDays(AlmatyDate.weekdayMon(d).toLong())

    /** 'num' for the week of the semester start and every second week from it (both directions), else 'den'; weeks run Monday–Sunday */
    fun weekParity(semesterStart: LocalDate, day: LocalDate): String {
        val weeks = AlmatyDate.daysBetween(mondayOf(semesterStart), mondayOf(day)) / 7
        return if (weeks % 2 == 0L) NUM else DEN
    }

    /** a weekly class happens on a date: the weekday matches and, with a semester start, the parity does;
        without a semester start numerator / denominator classes show every week */
    fun occurs(wd: Int, parity: String, day: LocalDate, semesterStart: String?): Boolean {
        if (AlmatyDate.weekdayMon(day) != wd) return false
        val start = parseDate(semesterStart)
        if (parity == EVERY || start == null) return true
        return weekParity(start, day) == parity
    }

    /** one class on one date, the one-day change (override) already applied */
    data class Occurrence(
        val entry: GroupEntry,
        val date: LocalDate,
        val t: String,
        val end: String,
        val room: String,
        val cancelled: Boolean,
        val changed: Boolean,
        val note: String,
    ) {
        val title get() = entryTitle(entry.subject, entry.subgroup)
    }

    /** one date's classes of one group: parity applied, then the override of that date (its room / time replace the
        entry's; a cancelled class stays in the list, marked); sorted by start, then subject */
    fun groupDay(entries: List<GroupEntry>, overrides: List<GroupOverride>, semesterStart: String?, day: LocalDate): List<Occurrence> {
        val key = day.toString()
        val ov = overrides.filter { it.date == key }.associateBy { it.entryId }
        return entries.filter { occurs(it.wd, it.parity, day, semesterStart) }.map { e ->
            val o = ov[e.id]
            var t = e.t
            var end = e.end
            var room = e.room
            if (o != null) {
                if (o.room != null) room = o.room
                if (!o.t.isNullOrBlank() && !o.end.isNullOrBlank()) { t = o.t; end = o.end }
            }
            Occurrence(e, day, t, end, room, o?.cancelled == true, o != null, o?.note.orEmpty())
        }.sortedWith(compareBy({ it.t }, { it.entry.subject }))
    }

    /** the seven days of the Monday–Sunday week that holds [anchor], each with its classes */
    fun week(entries: List<GroupEntry>, overrides: List<GroupOverride>, semesterStart: String?, anchor: LocalDate): List<Pair<LocalDate, List<Occurrence>>> {
        val mon = mondayOf(anchor)
        return (0..6).map { i -> val d = mon.plusDays(i.toLong()); d to groupDay(entries, overrides, semesterStart, d) }
    }

    /** the next class of a date that has not ended at minute [mins] (in progress or next); cancelled classes are skipped */
    fun nextOf(list: List<Occurrence>, mins: Int): Occurrence? =
        list.firstOrNull { !it.cancelled && AlmatyDate.isHm(it.end) && AlmatyDate.toMin(it.end) > mins }

    /** a subgroup as the sheets write it: 'A' -> «А», 'B' -> «Б», 'C' -> «В», digits as they are */
    fun subgroupLabel(sub: String): String = CYR[sub] ?: sub

    /** the class name with its subgroup tag: «Python тілінде программалау (А)»; a class without one is just its subject */
    fun entryTitle(subject: String, subgroup: String): String = if (subgroup.isBlank()) subject else "$subject (${subgroupLabel(subgroup)})"

    /** the option the student picked (a subject override first), "" = «білмеймін» */
    fun pickedSubgroup(info: SubgroupInfo, subjectKey: String = ""): String =
        (if (subjectKey.isNotEmpty()) info.choice.subjects[subjectKey] else null)?.takeIf { it.isNotEmpty() } ?: info.choice.all

    /** «2026-11-20» -> «20.11»; anything else -> "" */
    fun ddmm(ymd: String?): String = if (AlmatyDate.isYmd(ymd)) "${ymd!!.substring(8, 10)}.${ymd.substring(5, 7)}" else ""

    /** «06-057-26-01 а» -> base code and the rest ("а", "kk" …); the rest is "" when there is none */
    fun splitCode(code: String): Pair<String, String> {
        val i = code.indexOf(' ')
        return if (i < 0) code to "" else code.substring(0, i) to code.substring(i + 1).trim()
    }

    /** «06-057-26-01 а» -> «06-057-26-01 · а тобы»; «02-076-24-29 kk» -> the base code and the language label */
    fun officialName(code: String, langLabel: (String) -> String): String {
        val (base, suf) = splitCode(code)
        if (suf.isEmpty()) return base
        return "$base · " + (if (suf == "kk" || suf == "ru" || suf == "en") langLabel(suf) else suf)
    }

    /** the official group's own classes of the week, by weekday then start */
    fun officialEntries(mine: Mine?): List<GroupEntry> {
        val o = mine?.official ?: return emptyList()
        return mine.entriesOf(o.groupId).sortedWith(compareBy({ it.wd }, { it.t }))
    }

    data class CourseNode(val course: Int?, val groups: List<CatalogGroup>)
    data class InstituteNode(val institute: String, val courses: List<CourseNode>)

    /** the picker's tree: institute -> course -> groups (sorted; unknown course last) */
    fun catalogTree(list: List<CatalogGroup>): List<InstituteNode> =
        list.filter { it.groupId > 0 && it.code.isNotBlank() }
            .groupBy { it.institute }
            .entries.sortedBy { it.key }
            .map { (inst, gs) ->
                InstituteNode(inst, gs.groupBy { it.course }.entries
                    .sortedBy { it.key ?: 99 }
                    .map { (c, g) -> CourseNode(c, g.sortedBy { it.code }) })
            }

    /** the catalogue rows that match a Platonus code (its subgroups and language variants) */
    fun catalogMatches(list: List<CatalogGroup>, base: String): List<CatalogGroup> =
        if (base.isBlank()) emptyList() else list.filter { it.code == base || it.code.startsWith("$base ") }

    /** the picker's search box: every word of the query must be in the code, programme or institute */
    fun catalogSearch(list: List<CatalogGroup>, query: String): List<CatalogGroup> {
        val words = query.lowercase().split(' ', '-').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val q = query.lowercase().trim()
        return list.filter { g ->
            val hay = "${g.code} ${g.programme} ${g.institute}".lowercase()
            hay.contains(q) || words.all { hay.contains(it) }
        }.sortedBy { it.code }
    }
}
