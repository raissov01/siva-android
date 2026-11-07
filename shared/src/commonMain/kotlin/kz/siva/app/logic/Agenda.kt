package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.data.ClassEntry
import kz.siva.app.data.OwnItem
import kz.siva.app.data.Pin

/** Calendar items from every layer (classes, pins, own), keyed by Almaty day — lib/calview.ts in short. */
object Agenda {
    enum class Kind { CLASS, OPP, JOB, EVENT, OWN, OWN_EVENT }

    data class Entry(
        val id: String,
        val kind: Kind,
        val titleKk: String,
        val titleRu: String,
        val date: String,
        val time: String = "",
        val end: String = "",
        val ref: String? = null,
        val done: Boolean = false,
        val prio: String = "mid",
        val place: String = "",
        val color: Int = 0,
    ) {
        fun title(lang: Lang) = if (lang == Lang.KK) titleKk.ifBlank { titleRu } else titleRu.ifBlank { titleKk }
        val icon: String get() = when (kind) { Kind.CLASS -> "book"; Kind.OPP -> "globe"; Kind.JOB -> "briefcase"; Kind.EVENT -> "ticket"; Kind.OWN -> "clock"; Kind.OWN_EVENT -> "calendar" }
        val tone: Int get() = when (kind) { Kind.CLASS -> 4; Kind.OPP -> 0; Kind.JOB -> 2; Kind.EVENT -> 1; Kind.OWN -> 3; Kind.OWN_EVENT -> (color - 1).coerceAtLeast(0) % 5 }
        fun kindLabel(lang: Lang) = when (kind) {
            Kind.CLASS -> lang.t("Сабақ", "Пара", "Class")
            Kind.OPP -> lang.t("Мүмкіндік", "Возможность", "Opportunity")
            Kind.JOB -> lang.t("Вакансия", "Вакансия", "Vacancy")
            Kind.EVENT -> lang.t("Іс-шара", "Мероприятие", "Event")
            Kind.OWN -> lang.t("Менің мерзімім", "Мой срок", "My deadline")
            Kind.OWN_EVENT -> lang.t("Менің оқиғам", "Моё событие", "My event")
        }
    }

    fun ofOwn(o: OwnItem) = Entry("own:" + o.id, if (o.color > 0) Kind.OWN_EVENT else Kind.OWN, o.title, o.title, o.date, o.time, o.end,
        done = o.done > 0, prio = o.prio, place = o.place, color = o.color)

    fun ofPin(p: Pin) = Entry("pin:" + p.ref, when (p.kind) { "job" -> Kind.JOB; "event" -> Kind.EVENT; else -> Kind.OPP }, p.titleKk, p.titleRu,
        p.date, p.time, ref = p.ref, done = p.done > 0, prio = p.prio)

    fun ofClass(e: ClassEntry, day: LocalDate) = Entry("class:" + e.id + ":" + day, Kind.CLASS, e.name, e.name, day.toString(), e.t, e.end, place = e.room)

    /** pins and own items with a date in [from, from+days), open first then by date/time */
    fun upcoming(own: List<OwnItem>, pins: List<Pin>, from: LocalDate, days: Int): List<Entry> {
        val until = from.plusDays(days.toLong() - 1)
        return (own.filter { it.date.isNotEmpty() }.map(::ofOwn) + pins.map(::ofPin))
            .filter { !it.done && AlmatyDate.isYmd(it.date) && LocalDate.parse(it.date).let { d -> !d.isBefore(from) && !d.isAfter(until) } }
            .sortedWith(compareBy({ it.date }, { it.time.ifEmpty { "00:00" } }))
    }

    /** everything on one day: weekly classes of that weekday, pins, own items; all-day first, then by time */
    fun onDay(day: LocalDate, classes: List<ClassEntry>, own: List<OwnItem>, pins: List<Pin>): List<Entry> {
        val d = day.toString()
        val wd = AlmatyDate.weekdayMon(day)
        return (classes.filter { it.wd == wd }.map { ofClass(it, day) } +
            pins.filter { it.date == d }.map(::ofPin) + own.filter { it.date == d }.map(::ofOwn))
            .sortedWith(compareBy({ it.time.ifEmpty { "" } }, { it.kind.ordinal }))
    }

    /** the kinds with something on each day of a range, for the month grid dots (classes excluded: they are every week) */
    fun dots(days: List<LocalDate>, own: List<OwnItem>, pins: List<Pin>): Map<String, Set<Kind>> {
        val set = days.map { it.toString() }.toSet()
        val m = mutableMapOf<String, MutableSet<Kind>>()
        for (e in pins.map(::ofPin) + own.filter { it.date.isNotEmpty() }.map(::ofOwn)) if (e.date in set) m.getOrPut(e.date) { mutableSetOf() }.add(e.kind)
        return m
    }
}
