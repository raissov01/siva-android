package kz.siva.app.feature.study

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kz.siva.app.data.LocalRepository

/** one weekly class of a timetable subject: 't' start 'HH:MM', 'end', weekday Monday = 0 */
data class ClassSlot(val t: String, val end: String, val room: String, val kind: String, val wd: Int)

/** an own subject the student added («Пән қосу»), kept on the device; timetable subjects need no record */
@Serializable
data class SubjectMeta(val id: String, val name: String, val custom: Boolean = true, val exam: String = "", val hidden: Boolean = false)

data class Subject(val id: String, val name: String, val custom: Boolean, val slots: List<ClassSlot>)

/** the timetable as the subjects screen of the site reads it, one row per weekly class */
data class TimetableRow(val name: String, val t: String, val end: String, val room: String, val kind: String, val wd: Int)

/** where the timetable subjects come from; the app wires LocalRepository (read only), tests give a fake */
fun interface SubjectSource {
    val timetable: Flow<List<TimetableRow>>
}

class LocalSubjectSource(private val local: LocalRepository) : SubjectSource {
    override val timetable: Flow<List<TimetableRow>> = local.timetable.map { rows ->
        rows.map { TimetableRow(it.name, it.t, it.end, it.room, it.kind, it.wd) }
    }
}

object Subjects {
    /** a stable ASCII id from a timetable subject's name (lib/subjects.ts subjectId) */
    fun subjectId(name: String): String {
        var h = 5381L
        for (ch in name.trim().lowercase()) {
            h = ((h * 33L) and 0xFFFFFFFFL) xor ch.code.toLong()
        }
        return "s" + h.toString(36)
    }

    /** every subject the student sees, in timetable order, own ones last (lib/subjects.ts subjectsFrom) */
    fun subjectsFrom(schedule: List<TimetableRow>, meta: List<SubjectMeta>): List<Subject> {
        val byId = meta.associateBy { it.id }
        val out = ArrayList<Subject>()
        val seen = LinkedHashMap<String, MutableList<ClassSlot>>()
        val names = HashMap<String, String>()
        for (c in schedule) {
            val name = c.name.trim()
            if (name.isEmpty()) continue
            val id = subjectId(name)
            if (byId[id]?.hidden == true) continue
            if (!seen.containsKey(id)) { seen[id] = ArrayList(); names[id] = name }
            seen.getValue(id).add(ClassSlot(c.t, c.end, c.room, c.kind, c.wd))
        }
        for ((id, slots) in seen) out.add(Subject(id, names.getValue(id), false, slots))
        for (m in meta) {
            if (!m.custom || m.hidden || m.name.isBlank() || seen.containsKey(m.id)) continue
            out.add(Subject(m.id, m.name.trim(), true, emptyList()))
        }
        return out
    }

    private fun fold(s: String) = s.lowercase().replace('ё', 'е').trim()

    /** does a free text (a deck name) mention the subject? */
    fun mentions(s: Subject, text: String): Boolean {
        val t = fold(text)
        if (t.isEmpty()) return false
        val n = fold(s.name)
        return n.length >= 2 && t.contains(n)
    }

    /** a deck linked by id (the subject it was made for) or by naming the subject */
    fun belongs(s: Subject, deck: Deck): Boolean {
        if (!deck.subject.isNullOrEmpty()) return deck.subject == s.id
        return mentions(s, deck.name)
    }

    /** the class of this subject running now or started last today (minutes since midnight, weekday Monday = 0), for linking a new note to it */
    fun classNow(s: Subject?, weekday: Int, minutes: Int): String {
        if (s == null || weekday >= 5) return ""
        val mins = minutes + 15
        val started = s.slots.filter { it.t.length >= 5 && it.t.substring(0, 2).toInt() * 60 + it.t.substring(3, 5).toInt() <= mins }
        return started.lastOrNull()?.t ?: ""
    }

    /** the own subject «Пән қосу» makes: trimmed to 120, null when blank; an existing one with the same name is returned instead */
    fun addCustom(name: String, existing: List<Subject>, now: Long): Pair<SubjectMeta?, Subject?> {
        val n = name.trim().take(120)
        if (n.isEmpty()) return null to null
        val dup = existing.firstOrNull { it.name.lowercase() == n.lowercase() }
        if (dup != null) return null to dup
        return SubjectMeta("c" + now.toString(36), n) to null
    }
}
