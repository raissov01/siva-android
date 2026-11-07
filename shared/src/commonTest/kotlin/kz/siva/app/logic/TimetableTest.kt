package kz.siva.app.logic

import kz.siva.app.data.ClassEntry
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class TimetableTest {
    @Test fun makeValidatesNameAndTime() {
        assertEquals(Timetable.Made.BadName, Timetable.make("a", "  ", 0, "09:00", "", "", ""))
        assertEquals(Timetable.Made.BadTime, Timetable.make("a", "Math", 0, "9:00", "", "", ""))
        assertEquals(Timetable.Made.BadTime, Timetable.make("a", "Math", 0, "10:00", "09:00", "", ""))
        assertEquals(Timetable.Made.BadTime, Timetable.make("a", "Math", 7, "10:00", "", "", ""))
        val ok = Timetable.make("a", " Math ", 2, "10:00", "", " 301 ", "дәріс")
        assertTrue(ok is Timetable.Made.Ok)
        val e = (ok as Timetable.Made.Ok).entry
        assertEquals("Math", e.name); assertEquals("10:50", e.end); assertEquals("301", e.room)
    }

    @Test fun addMinutesCapsAtEndOfDay() = assertEquals("23:59", Timetable.addMinutes("23:30", 50))

    @Test fun nextClassIsInProgressOrUpcoming() {
        val list = listOf(
            ClassEntry("1", "A", 0, "08:00", "08:50"), ClassEntry("2", "B", 0, "09:00", "09:50"), ClassEntry("3", "C", 1, "08:00", "08:50"),
        )
        assertEquals("1", Timetable.next(list, 0, 7 * 60)?.id)
        assertEquals("2", Timetable.next(list, 0, 9 * 60 + 10)?.id)
        assertNull(Timetable.next(list, 0, 10 * 60))
        assertEquals(listOf("3"), Timetable.on(list, 1).map { it.id })
    }
}
