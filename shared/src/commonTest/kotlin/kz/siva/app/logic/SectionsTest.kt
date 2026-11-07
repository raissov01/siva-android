package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.net.Content
import kz.siva.app.net.Job
import kz.siva.app.net.LText
import kz.siva.app.net.Opportunity
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class SectionsTest {
    private val today = LocalDate.parse("2026-11-07")

    @Test fun jobTabs() {
        assertEquals("parttime", Sections.jobTab(Job(id = "1")))
        assertEquals("youth", Sections.jobTab(Job(id = "1", subtype = "youthpractice")))
        assertEquals("fulltime", Sections.jobTab(Job(id = "1", subtype = "fulltime")))
    }

    @Test fun oppPlaces() {
        assertEquals(SectionId.EVENTS to "contests", Sections.oppPlace(Opportunity(type = "grant", subtype = "competition")))
        assertEquals(SectionId.INTERN to "wat", Sections.oppPlace(Opportunity(type = "intl", subtype = "workandtravel")))
        assertEquals(SectionId.INTERN to "grants", Sections.oppPlace(Opportunity(type = "grant")))
        assertEquals(SectionId.INTERN to "exchange", Sections.oppPlace(Opportunity(type = "intl")))
        assertEquals(SectionId.INTERN to "company", Sections.oppPlace(Opportunity(type = "weird")))
    }

    @Test fun fullTimeTabOnlyWhenSuchJobExists() {
        assertFalse(Sections.visibleTabs(SectionId.JOBS, Content(jobs = listOf(Job(id = "1")))).any { it.id == "fulltime" })
        assertTrue(Sections.visibleTabs(SectionId.JOBS, Content(jobs = listOf(Job(id = "1", subtype = "fulltime")))).any { it.id == "fulltime" })
    }

    @Test fun listsDropExpiredAndFilter() {
        val c = Content(jobs = listOf(
            Job(id = "old", title = LText("Ескі", "Старая"), deadline = "2026-11-06"),
            Job(id = "new", title = LText("Бариста", "Бариста"), deadline = "2026-11-07", city = "astana", tags = listOf("noexp")),
            Job(id = "open", title = LText("Курьер", "Курьер"), city = "almaty"),
        ))
        val all = Listing.items(c, SectionId.JOBS, "parttime", Filters(), "", Lang.KK, today).map { it.ref }
        assertEquals(listOf("job:new", "job:open"), all)
        assertEquals(listOf("job:new"), Listing.items(c, SectionId.JOBS, "parttime", Filters(noExp = true), "", Lang.KK, today).map { it.ref })
        assertEquals(listOf("job:open"), Listing.items(c, SectionId.JOBS, "parttime", Filters(city = "almaty"), "", Lang.KK, today).map { it.ref })
        assertEquals(listOf("job:open"), Listing.items(c, SectionId.JOBS, "parttime", Filters(q = "курь"), "", Lang.RU, today).map { it.ref })
    }

    @Test fun coursesComeFromStaticData() =
        assertEquals(StaticData.COURSES.size, Listing.items(Content(), SectionId.COURSES, "", Filters(), "", Lang.KK, today).size)
}
