package kz.siva.app.logic

import kz.siva.app.logic.NavSections.SectionData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ports of frontend/src/lib/sections.test.ts (the cases that do not need the web's static page list or legacy hashes) */
class SectionsPortTest {
    private val ids = NavSections.SECTIONS.mapValues { it.value.second }

    private fun off(jobs: List<String?> = listOf(null)) = SectionData(jobSubtypes = jobs, clubs = false, market = false)

    @Test fun oldUrlsLandOnTheirSectionAndTheSubTabRidesInTheQuery() {
        assertEquals("opps:jobs", WebRoutes.viewOfPath("/jobs"))
        assertEquals("opps:intern", WebRoutes.viewOfPath("/internships"))
        assertEquals("opps:events", WebRoutes.viewOfPath("/events"))
        assertEquals("opps:courses", WebRoutes.viewOfPath("/courses"))
        assertEquals("bonus", WebRoutes.viewOfPath("/discounts"))
        assertEquals("intern", NavSections.sectionOfView("opps", "intern"))
        assertEquals("intern", NavSections.sectionOfView("opps", "intern?t=wat"))
        assertEquals("deals", NavSections.sectionOfView("bonus", ""))
        assertEquals("jobs", NavSections.sectionOfView("opps", ""))
        assertNull(NavSections.sectionOfView("timetable", ""))
        assertEquals("/jobs", WebRoutes.pathOf(NavSections.sectionView("jobs", "parttime")))
        assertEquals("/jobs?t=youth", WebRoutes.pathOf(NavSections.sectionView("jobs", "youth")))
        assertEquals("/internships?t=wat", WebRoutes.pathOf(NavSections.sectionView("intern", "wat")))
        assertEquals("/discounts?t=free", WebRoutes.pathOf(NavSections.sectionView("deals", "free")))
        // «Гранттар мен стипендиялар» is a section of its own
        assertEquals("opps:grants", WebRoutes.viewOfPath("/grants"))
        assertEquals("grants", NavSections.sectionOfView("opps", "grants"))
        assertEquals("grants", NavSections.sectionOfView("opps", "grants?t=mobility"))
        assertEquals("/grants", WebRoutes.pathOf(NavSections.sectionView("grants")))
        assertEquals("/grants?t=mobility", WebRoutes.pathOf(NavSections.sectionView("grants", "mobility")))
        assertEquals("/grants?t=exchange", WebRoutes.pathOf("opps:grants?t=exchange"))
    }

    @Test fun oldInternshipTabsResolveToGrants() {
        assertEquals("/grants", WebRoutes.pathOf("opps:intern?t=grants"))
        assertEquals("/grants?t=mobility", WebRoutes.pathOf("opps:intern?t=mobility"))
        assertEquals("/grants?t=exchange", WebRoutes.pathOf("opps:intern?t=exchange"))
        assertEquals("/internships?t=wat", WebRoutes.pathOf("opps:intern?t=wat"))
        assertEquals("/internships?t=practice", WebRoutes.pathOf("opps:intern?t=practice"))
        assertEquals("/internships", WebRoutes.pathOf("opps:intern"))
        assertEquals("opps:grants?t=mobility", NavSections.resolveMovedView("opps:intern?t=mobility"))
        assertEquals("opps:intern?t=wat", NavSections.resolveMovedView("opps:intern?t=wat"))
        assertEquals(listOf("grants", "mobility", "exchange"), NavSections.MOVED_TABS)
        for (t in NavSections.MOVED_TABS) assertTrue(t in ids.getValue("grants"), t)
        for (t in NavSections.MOVED_TABS) assertFalse(t in ids.getValue("intern"), t)
    }

    @Test fun searchCategoriesMapToTheSectionThatHoldsThem() {
        assertEquals("opps:jobs", NavSections.viewOfSearchCat("jobs"))
        assertEquals("opps:grants?t=mobility", NavSections.viewOfSearchCat("mobility"))
        assertEquals("opps:grants", NavSections.viewOfSearchCat("grant"))
        assertEquals("bonus?t=free", NavSections.viewOfSearchCat("market"))
        assertEquals("bonus", NavSections.viewOfSearchCat("deals"))
        assertNull(NavSections.viewOfSearchCat("all"))
        assertNull(NavSections.viewOfSearchCat(null))
        assertEquals("/grants", WebRoutes.pathOf("search:grant"))
        assertEquals("/grants?t=mobility", WebRoutes.pathOf("search:mobility"))
        assertEquals("/search", WebRoutes.pathOf("search:all"))
        assertEquals("/search", WebRoutes.pathOf("search"))
    }

    @Test fun itemsGoToTheirSubTabAndAbsentSubtypeFallsBack() {
        assertEquals("parttime", NavSections.jobTab(null))
        assertEquals("youth", NavSections.jobTab("youthpractice"))
        assertEquals("fulltime", NavSections.jobTab("fulltime"))
        assertEquals("parttime", NavSections.jobTab("unknown"))
        assertEquals("intern" to "company", NavSections.oppPlace("company", null))
        assertEquals("grants" to "mobility", NavSections.oppPlace("mobility", null))
        assertEquals("grants" to "exchange", NavSections.oppPlace("intl", null))
        assertEquals("intern" to "wat", NavSections.oppPlace("intl", "workandtravel"))
        assertEquals("grants" to "grants", NavSections.oppPlace("grant", null))
        assertEquals("grants" to "grants", NavSections.oppPlace("grant", "scholarship"))
        assertEquals("events" to "contests", NavSections.oppPlace("grant", "competition"))
        assertTrue(NavSections.eventInTab("hackathon", "hackathons"))
        assertTrue(NavSections.eventInTab("conf", "conf") && NavSections.eventInTab("career", "conf"))
        assertTrue(!NavSections.eventInTab("sport", "conf") && NavSections.eventInTab("sport", "all"))
    }

    @Test fun optionalSubTabsFullTimeOnlyWithDataClubsAndMarketBehindTheirSwitches() {
        fun vt(id: String, d: SectionData) = NavSections.visibleTabs(id, d)
        assertEquals(listOf("parttime", "youth"), vt("jobs", off()))
        assertEquals(listOf("parttime", "youth", "fulltime"), vt("jobs", off(listOf("fulltime"))))
        assertEquals(listOf("all", "contests", "hackathons", "conf"), vt("events", off()))
        assertEquals(listOf("all", "contests", "hackathons", "clubs", "conf"), vt("events", off().copy(clubs = true)))
        assertEquals(listOf("deals"), vt("deals", off()))
        assertEquals(listOf("deals", "free"), vt("deals", off().copy(market = true)))
        assertEquals(emptyList(), vt("courses", off()))
        assertEquals("deals", NavSections.pickTab(vt("deals", off()), "free"))
        assertEquals("wat", NavSections.pickTab(vt("intern", off()), "wat"))
        assertEquals("company", NavSections.pickTab(vt("intern", off()), null))
    }

    @Test fun hackathonsStoredAsOpportunitiesGoToEventsHackathons() {
        assertEquals("events" to "hackathons", NavSections.oppPlace("grant", "hackathon"))
        assertEquals("events" to "hackathons", NavSections.oppPlace("intl", "hackathon"))
    }

    // prod on 2026-11-14: jobs 0, discounts 0, events 0, opportunities 49 (hackathons among them once classified)
    private val prod = SectionData(
        jobSubtypes = emptyList(), discounts = 0, eventCats = emptyList(), clubs = false, market = false,
        opportunities = listOf("company" to null, "company" to null, "grant" to null, "grant" to null, "grant" to "scholarship",
            "grant" to "hackathon", "grant" to "competition", "mobility" to null),
    )

    @Test fun countsPerSectionAndSubTab() {
        assertEquals(0, NavSections.sectionCount("jobs", prod))
        assertEquals(2, NavSections.sectionCount("intern", prod))
        assertEquals(4, NavSections.sectionCount("grants", prod))
        assertEquals(2, NavSections.sectionCount("events", prod))
        assertEquals(0, NavSections.sectionCount("deals", prod))
        assertNull(NavSections.sectionCount("courses", prod))
        assertEquals(3, NavSections.tabCount("grants", "grants", prod))
        assertEquals(1, NavSections.tabCount("grants", "mobility", prod))
        assertEquals(0, NavSections.tabCount("grants", "exchange", prod))
        assertEquals(0, NavSections.tabCount("intern", "wat", prod))
        assertEquals(1, NavSections.tabCount("events", "hackathons", prod))
        assertEquals(2, NavSections.tabCount("events", "contests", prod.copy(eventCats = listOf("contest", "sport"))))
        assertNull(NavSections.tabCount("events", "clubs", prod))
    }

    @Test fun emptySubTabsAndSectionsAreNotOffered() {
        fun live(id: String, d: SectionData) = NavSections.liveTabs(id, d)
        assertEquals(listOf("company"), live("intern", prod))
        assertEquals(listOf("grants", "mobility"), live("grants", prod))
        assertEquals(listOf("all", "contests", "hackathons"), live("events", prod))
        // one tab stays, so a direct link still lands somewhere; the clubs tab is not counted, so it is never «empty»
        assertEquals(listOf("clubs"), live("events", prod.copy(opportunities = emptyList(), clubs = true)))
        assertEquals(listOf("parttime"), live("jobs", prod))
        // nothing hides while the feed has not arrived
        assertEquals(listOf("parttime", "youth"), live("jobs", prod.copy(loading = true)))
        assertFalse(NavSections.sectionShown("jobs", prod))
        assertFalse(NavSections.sectionShown("deals", prod))
        assertTrue(NavSections.sectionShown("deals", prod.copy(market = true)))
        assertFalse(NavSections.sectionShown("events", prod.copy(opportunities = emptyList())))
        assertTrue(NavSections.sectionShown("events", prod.copy(opportunities = emptyList(), clubs = true)))
        assertTrue(NavSections.sectionShown("intern", prod))
        assertTrue(NavSections.sectionShown("grants", prod))
        assertFalse(NavSections.sectionShown("grants", prod.copy(opportunities = listOf("company" to null))))
        assertFalse(NavSections.sectionShown("intern", prod.copy(opportunities = listOf("grant" to null))))
        assertTrue(NavSections.sectionShown("courses", prod))
        assertTrue(NavSections.sectionShown("jobs", prod.copy(loading = true)))
    }

    @Test fun feedJobsAndSummerProgramsLandInTheirTabs() {
        assertEquals("parttime", NavSections.jobTab("parttime"))
        assertEquals("youth", NavSections.jobTab("youthpractice"))
        assertEquals("grants" to "exchange", NavSections.oppPlace("intl", "exchange"))
        assertEquals("intern" to "wat", NavSections.oppPlace("mobility", "workandtravel"))
    }

    @Test fun campsSummitsAndResearchHaveTheirOwnInternshipTabsAcademicOnesFirst() {
        assertEquals("intern" to "camps", NavSections.oppPlace("intl", "camp"))
        assertEquals("intern" to "camps", NavSections.oppPlace("intl", "summit"))
        assertEquals("intern" to "research", NavSections.oppPlace("intl", "research"))
        assertEquals("events" to "contests", NavSections.oppPlace("grant", "competition"))
        assertEquals(listOf("company", "practice", "research", "camps", "wat"), NavSections.visibleTabs("intern", off()))
        assertEquals(listOf("grants", "mobility", "exchange"), NavSections.visibleTabs("grants", off()))
        assertEquals(2, NavSections.tabCount("intern", "camps", prod.copy(opportunities = listOf("intl" to "camp", "intl" to "summit"))))
        assertEquals(1, NavSections.tabCount("intern", "research", prod.copy(opportunities = listOf("intl" to "research"))))
    }

    private val all: List<Pair<String, String?>> = listOf(
        "company" to null, "company" to "practice", "mobility" to null, "mobility" to "workandtravel",
        "intl" to null, "intl" to "exchange", "intl" to "camp", "intl" to "summit",
        "intl" to "conference", "grant" to null, "grant" to "scholarship", "grant" to "competition",
        "grant" to "hackathon", "company" to "research",
    )

    @Test fun anOpportunityIsListedInExactlyOnePlace() {
        val tabs = listOf("intern", "grants", "events").flatMap { s -> ids.getValue(s).filter { !(s == "events" && (it == "all" || it == "clubs")) }.map { s to it } }
        for (o in all) {
            val holders = tabs.filter { it == NavSections.oppPlace(o.first, o.second) }
            assertEquals(1, holders.size, "$o is in ${holders.size} tabs")
        }
        assertEquals("intern" to "practice", NavSections.oppPlace("company", "practice"))
        assertEquals("intern" to "company", NavSections.oppPlace("company", null))
        assertEquals("events" to "conf", NavSections.oppPlace("intl", "conference"))
        // «Практика» does not leak into «Компаниядағы тағылымдама», a scholarship stays out of both
        val list = listOf("company" to null, "company" to "practice", "grant" to "scholarship")
        fun inTab(tab: String) = list.count { NavSections.oppPlace(it.first, it.second).second == tab }
        assertEquals(1, inTab("company"))
        assertEquals(1, inTab("practice"))
        assertEquals(1, inTab("grants"))
    }

    @Test fun aGrantNeverLandsInInternshipsAndAnInternshipNeverInGrants() {
        val grantish = listOf("grant" to null, "grant" to "scholarship", "mobility" to null, "intl" to null, "intl" to "exchange")
        val internish = listOf("company" to null, "company" to "practice", "company" to "research", "intl" to "camp", "intl" to "summit", "mobility" to "workandtravel")
        for (o in grantish) assertEquals("grants", NavSections.oppPlace(o.first, o.second).first, o.toString())
        for (o in internish) assertEquals("intern", NavSections.oppPlace(o.first, o.second).first, o.toString())
        val d = prod.copy(opportunities = grantish + internish)
        assertEquals(grantish.size, NavSections.sectionCount("grants", d))
        assertEquals(internish.size, NavSections.sectionCount("intern", d))
        for (o in grantish) assertTrue(NavSections.oppPlace(o.first, o.second).second in ids.getValue("grants") && NavSections.oppPlace(o.first, o.second).second !in ids.getValue("intern"), o.toString())
        for (o in internish) assertTrue(NavSections.oppPlace(o.first, o.second).second in ids.getValue("intern") && NavSections.oppPlace(o.first, o.second).second !in ids.getValue("grants"), o.toString())
        assertTrue(NavSections.SECTIONS.getValue("intern").first != NavSections.SECTIONS.getValue("grants").first)
    }
}
