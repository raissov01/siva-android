package kz.siva.app.logic

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class AlmatyDateTest {
    @Test fun almatyDayIsUtcPlusFive() {
        // 19:30 UTC is already the next day in Almaty
        assertEquals(LocalDate.parse("2026-11-08"), AlmatyDate.today(Instant.parse("2026-11-07T19:30:00Z")))
        assertEquals("00:30", AlmatyDate.hmOf(Instant.parse("2026-11-07T19:30:00Z")))
    }

    @Test fun monthGridCoversWholeMondayWeeks() {
        val g = AlmatyDate.monthGrid(2026, 11) // 1 Nov 2026 is a Sunday
        assertEquals(LocalDate.parse("2026-10-26"), g.first().first())
        assertEquals(LocalDate.parse("2026-12-06"), g.last().last())
        assertTrue(g.all { it.size == 7 })
        assertEquals(6, g.size)
    }

    @Test fun weekdayMonStartsMonday() {
        assertEquals(0, AlmatyDate.weekdayMon(LocalDate.parse("2026-11-09")))
        assertEquals(6, AlmatyDate.weekdayMon(LocalDate.parse("2026-11-08")))
    }

    @Test fun validators() {
        assertTrue(AlmatyDate.isHm("09:05")); assertFalse(AlmatyDate.isHm("24:00")); assertFalse(AlmatyDate.isHm("9:05"))
        assertTrue(AlmatyDate.isYmd("2026-02-28")); assertFalse(AlmatyDate.isYmd("2026-02-30")); assertFalse(AlmatyDate.isYmd("2026-2-1"))
    }

    @Test fun googleCalendarLinkTimedAndAllDay() {
        val timed = AlmatyDate.googleCalendarUrl("Demo Day", LocalDate.parse("2026-11-13"), "23:30")
        assertTrue(timed.contains("dates=20261113T233000/20261114T003000"))
        assertTrue(timed.contains("ctz=Asia%2FAlmaty"))
        val allDay = AlmatyDate.googleCalendarUrl("Грант", LocalDate.parse("2026-12-31"), null)
        assertTrue(allDay.contains("dates=20261231/20270101"))
        assertTrue(allDay.contains("text=%D0%93%D1%80%D0%B0%D0%BD%D1%82"))
    }

    @Test fun shortDatesPerLanguage() {
        val today = LocalDate.parse("2026-11-07")
        assertEquals("13 қар", AlmatyDate.fDate(LocalDate.parse("2026-11-13"), Lang.KK, today))
        assertEquals("13 ноя", AlmatyDate.fDate(LocalDate.parse("2026-11-13"), Lang.RU, today))
        assertEquals("Jan 2 2027", AlmatyDate.fDate(LocalDate.parse("2027-01-02"), Lang.EN, today))
    }
}
