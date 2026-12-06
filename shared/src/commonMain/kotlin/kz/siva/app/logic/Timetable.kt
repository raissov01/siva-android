package kz.siva.app.logic

import kz.siva.app.data.ClassEntry
import kz.siva.app.logic.AlmatyDate.isHm
import kz.siva.app.logic.AlmatyDate.toMin

/** Port of frontend/src/lib/timetable.ts. */
object Timetable {
    const val MAX_ENTRIES = 80
    const val MAX_NAME = 120
    const val MAX_ROOM = 40
    const val MAX_KIND = 40

    sealed interface Made {
        data class Ok(val entry: ClassEntry) : Made
        data object BadName : Made
        data object BadTime : Made
    }

    fun addMinutes(t: String, n: Int): String = AlmatyDate.hm(toMin(t) + n)

    /** an entry for a form's values, or the reason it is not valid (name / time) */
    fun make(id: String, name: String, wd: Int, t: String, end: String, room: String, kind: String): Made {
        val n = name.trim().take(MAX_NAME)
        if (n.isEmpty()) return Made.BadName
        if (!isHm(t) || (end.isNotEmpty() && (!isHm(end) || toMin(end) <= toMin(t)))) return Made.BadTime
        if (wd !in 0..6) return Made.BadTime
        return Made.Ok(ClassEntry(id, n, wd, t, end.ifEmpty { addMinutes(t, 50) }, room.trim().take(MAX_ROOM), kind.trim().take(MAX_KIND)))
    }

    fun sorted(list: List<ClassEntry>) = list.sortedWith(compareBy({ it.wd }, { toMin(it.t) }))

    /** the classes of one weekday (Monday = 0), by start time */
    fun on(list: List<ClassEntry>, wd: Int) = list.filter { it.wd == wd }.sortedBy { toMin(it.t) }

    /** today's class that has not ended yet (in progress, or the next one); null when the day is over or empty */
    fun next(list: List<ClassEntry>, wd: Int, nowMin: Int): ClassEntry? = on(list, wd).firstOrNull { toMin(it.end) > nowMin }
}
