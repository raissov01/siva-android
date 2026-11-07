package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.data.ClassEntry
import kz.siva.app.data.OwnItem
import kz.siva.app.data.Pin
import kotlin.test.assertEquals
import kotlin.test.Test

class AgendaTest {
    private val mon = LocalDate.parse("2026-11-09")

    @Test fun upcomingSkipsDoneUndatedAndFar() {
        val own = listOf(
            OwnItem("a", "Курстық", "2026-11-10", "18:00"), OwnItem("b", "Done", "2026-11-10", done = 5),
            OwnItem("c", "To-do", ""), OwnItem("d", "Far", "2026-12-01"),
        )
        val pins = listOf(Pin("opp:1", "opp", "Грант", "Грант", "2026-11-09"))
        assertEquals(listOf("pin:opp:1", "own:a"), Agenda.upcoming(own, pins, mon, 7).map { it.id })
    }

    @Test fun dayHasWeeklyClassesPinsAndOwn() {
        val day = Agenda.onDay(mon, listOf(ClassEntry("x", "Math", 0, "09:00", "09:50"), ClassEntry("y", "Bio", 1, "09:00", "09:50")),
            listOf(OwnItem("a", "Own", "2026-11-09", "08:00")), listOf(Pin("job:1", "job", "J", "J", "2026-11-09")))
        assertEquals(listOf(Agenda.Kind.JOB, Agenda.Kind.OWN, Agenda.Kind.CLASS), day.map { it.kind })
    }
}
