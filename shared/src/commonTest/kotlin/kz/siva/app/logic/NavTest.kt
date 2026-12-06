package kz.siva.app.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kz.siva.app.logic.Nav.NavCtx
import kz.siva.app.logic.NavSections.SectionData

/** ports of frontend/src/lib/nav.test.ts (the cases that do not need the web's routing tables or pins) */
class NavTest {
    /** every switch the prod /api/config sent on 2026-12-06, all on, plus the ones nav.ts names */
    private val allFlags = listOf(
        "alerts", "ambassador", "assignments", "b2b", "cafe", "campus", "clubs", "courseqa", "deandash", "docreq", "events", "examsim",
        "fairs", "feed", "feedback", "feeds", "focus", "groups", "journey", "lostfound", "market", "mentors", "points", "portfolio",
        "print", "quiz", "reader", "roommates", "social_feed", "studyai", "surveys", "verify", "wellbeing",
    ).associateWith { true }

    private val full = SectionData(
        jobSubtypes = listOf("parttime", "youthpractice", "fulltime"),
        opportunities = listOf("company" to null, "mobility" to null, "intl" to null, "grant" to null, "grant" to "workandtravel", "grant" to "competition", "grant" to "hackathon"),
        eventCats = listOf("conf", "hackathon", "contest"), discounts = 2, clubs = true, market = true,
    )
    private val allOn = NavCtx(allFlags, full, signedIn = true, console = true, platonus = true, social = true)
    private val allOff = NavCtx(emptyMap(), full.copy(clubs = false, market = false))

    private fun ids(l: List<Nav.NavModule>) = l.map { it.id }

    @Test fun fourTabsInOrder() {
        assertEquals(listOf("home", "learn", "ai", "all"), Nav.TAB_IDS)
        assertEquals(listOf("Бүгін", "Оқу", "ЖИ", "Барлығы"), Nav.TABS.map { it.label.kk })
        assertEquals(listOf("learn", "opportunities", "campus-life", "profile"), Nav.HUB_IDS)
        assertEquals("/all", WebRoutes.pathOf("all"))
        assertEquals("/ai", WebRoutes.pathOf("ai"))
        for (h in Nav.TAB_IDS) assertEquals(h, WebRoutes.viewOfPath(WebRoutes.pathOf(h)), h)
    }

    @Test fun categoryLists() {
        fun menu(h: String, c: NavCtx = allOn) = Nav.hubMenu(h, c).let { Triple(ids(it.primary), ids(it.more), ids(it.console)) }
        assertEquals(Triple(listOf("foryou", "grants", "internships", "events", "jobs", "courses", "applications"), listOf("mentors", "discounts", "ambassador", "suggest"), emptyList()), menu("opportunities"))
        assertEquals(listOf("grants", "internships", "events", "jobs", "courses", "applications"), menu("opportunities", allOn.copy(features = allFlags + ("feed" to false))).first)
        assertEquals(Triple(listOf("services", "map", "clubs", "campus", "social", "feedback"), listOf("cafe", "print", "lostfound", "market", "roommates", "wellbeing"), emptyList()), menu("campus-life"))
        assertEquals(Triple(listOf("edit", "platonus", "portfolio", "saved", "notif", "settings", "privacy"), emptyList(), listOf("admin")), menu("profile"))
        assertFalse("platonus" in menu("profile", allOn.copy(platonus = false)).first)
        // /ambassador is the site's «no such page» when signed out: no tile, no search hit
        assertFalse("ambassador" in menu("opportunities", allOn.copy(signedIn = false)).second)
        assertFalse(Nav.searchModules("ambassador", allOn.copy(signedIn = false)).any { it.id == "ambassador" })
        assertTrue(Nav.searchModules("ambassador", allOn).any { it.id == "ambassador" })
        // without Platonus on the server no description names it
        val cert = Nav.moduleById("certificates")!!
        assertFalse("Platonus" in Nav.descOf(cert, allOn.copy(platonus = false)).ru)
        assertTrue("Platonus" in Nav.descOf(cert, allOn).ru)
        assertTrue(Nav.MODULES.none { "Platonus" in Nav.descOf(it, allOn.copy(platonus = false)).kk && !it.platonus })
        assertEquals(emptyList(), menu("profile", allOn.copy(console = false)).third)
        // a switched-off module is in neither list
        val m = Nav.hubMenu("campus-life", allOff)
        assertTrue(m.more.none { it.id in listOf("cafe", "print", "lostfound", "market", "roommates", "wellbeing") })
        assertEquals("cafe", Nav.hubMenu("campus-life", allOff.copy(features = mapOf("cafe" to true))).more.first().id)
    }

    @Test fun learnLayout() {
        val l = Nav.learnLayout(allOn)
        assertEquals(Nav.LEARN_MAIN, ids(l.main))
        assertEquals(listOf("notes", "cards", "review", "focus", "studyfiles", "quiz"), ids(l.tools))
        assertEquals(listOf("sim", "qa", "useful"), ids(l.more))
        assertTrue((l.main + l.tools + l.more).none { it.id == "ai" })
        assertEquals(Nav.LEARN_MAIN.filter { it != "group" }, ids(Nav.learnLayout(allOff).main))
    }

    @Test fun allServices() {
        val secs = Nav.allSections(allOn)
        assertEquals(listOf("learn", "opportunities", "campus-life", "profile"), secs.map { it.hub.id })
        val all = secs.flatMap { s -> s.items.map { it.id } }
        assertEquals(all.size, all.toSet().size, "a module in two categories")
        for (x in Nav.MODULES.filter { !it.searchOnly && it.slot != "sub" && Nav.moduleShown(it, allOn) }) assertTrue(x.id in all, "${x.id} not in «Барлығы»")
        assertTrue(Nav.allSections(allOff).flatMap { it.items }.none { it.id == "cafe" || it.id == "admin" })
        // visible entries per hub (every switch on, signed in, a full feed)
        assertEquals(listOf(13, 11, 12, 7), Nav.HUB_IDS.map { h -> Nav.hubMenu(h, allOn).let { it.primary.size + it.more.size } })
        for (x in Nav.MODULES) for (n in listOf(Nav.tileLabel(x).kk, Nav.tileLabel(x).ru)) assertTrue(n.split(' ').size <= 3 && n.length <= 24, "${x.id}: «$n»")
    }

    @Test fun pageWithTabsIsOnWhileAnyTabIs() {
        fun ids(f: Map<String, Boolean>) = Nav.hubMenu("campus-life", allOff.copy(features = f)).primary.map { it.id }
        assertTrue("feedback" in ids(mapOf("surveys" to true)))
        assertTrue("feedback" in ids(mapOf("feedback" to true)))
        assertFalse("feedback" in ids(emptyMap()))
        val fb = Pages.PAGES.first { it.id == "feedback" }
        assertEquals("surveys", Pages.pickPageTab(fb, "feedback", null, Pages.TabEnv(mapOf("surveys" to true), false)))
    }

    @Test fun switchedOffHiddenEverywhereEmptyOnlyFromHubs() {
        val flagged = Nav.MODULES.filter { it.flags.isNotEmpty() }
        assertTrue(flagged.size >= 15)
        for (x in flagged) {
            assertFalse(Nav.moduleShown(x, allOff), "${x.id} shows with its switch off")
            assertFalse(x in Nav.searchModules(x.label.kk, allOff), "${x.id} found while off")
        }
        val empty = allOn.copy(sections = full.copy(jobSubtypes = emptyList(), discounts = 0, market = false, opportunities = listOf("company" to null), eventCats = listOf("contest")))
        val opp = Nav.hubSections("opportunities", empty).flatMap { s -> s.items.map { it.id } }
        assertFalse("jobs" in opp || "discounts" in opp)
        assertFalse("grants" in opp || "hackathons" in opp || "fairs" in opp)
        assertTrue("internships" in opp && "events" in opp)
        assertEquals(1, Nav.moduleCount(Nav.moduleById("internships")!!, empty))
        assertNull(Nav.moduleCount(Nav.moduleById("courses")!!, empty))
        assertEquals(listOf("jobs"), Nav.searchModules("Жұмыс", empty).map { it.id }.take(1))
        // the feed has not arrived: nothing is hidden for being empty
        val loading = empty.copy(sections = empty.sections!!.copy(loading = true))
        assertTrue(Nav.hubSections("opportunities", loading).flatMap { it.items }.any { it.id == "jobs" })
        assertNull(Nav.moduleCount(Nav.moduleById("jobs")!!, loading))
    }

    @Test fun search() {
        assertEquals(emptyList(), Nav.searchModules("", allOn))
        assertEquals("cafe", Nav.searchModules("кофе", allOn)[0].id)
        assertEquals("timetable", Nav.searchModules("расписание", allOn)[0].id)
        assertTrue(Nav.searchModules("общежитие", allOn).any { it.id == "roommates" })
        assertTrue(Nav.searchModules("верификация", allOn).any { it.id == "verify" })
        assertEquals("grades", Nav.searchModules("бағ", allOn)[0].id)
        for (x in Nav.MODULES.filter { Nav.moduleShown(it, allOn) }) for (n in listOf(x.label.kk, x.label.ru)) assertTrue(x in Nav.searchModules(n, allOn), "«$n» (${x.id})")
        for ((q, id) in listOf("Конспектілер" to "notes", "Тапсырмалар" to "calendar", "Задания" to "calendar", "Құжаттарым" to "certificates",
            "Оқу материалдары" to "tools", "Сен үшін" to "foryou", "Жақын маңда" to "near", "Сақталған іздеулер" to "alerts")) {
            assertTrue(Nav.searchModules(q, allOn).any { it.id == id }, "«$q» does not find $id")
        }
    }

    @Test fun tabThatLightsUp() {
        for ((v, t) in listOf("timetable" to "learn", "tools" to "learn", "gpa" to "learn", "ai" to "ai", "chat" to "ai", "opps" to "all", "bonus" to "all",
            "cafe" to "all", "campus" to "all", "club" to "all", "job" to "all", "search" to "all", "points" to "", "privacy" to "", "notif" to "", "profile" to "")) {
            assertEquals(t, Nav.tabOfView(v), v)
        }
        assertEquals("", Nav.moduleTab("job"))
        assertEquals("all", Nav.moduleTab("feed"))
    }

    @Test fun aliasesAndModuleOfView() {
        for ((old, now) in listOf("assignments" to "calendar", "mydocs" to "certificates", "docs" to "certificates", "materials" to "tools", "roadmap" to "journey", "announcements" to "campus")) {
            assertEquals(now, Nav.moduleById(old)?.id, old)
        }
        assertEquals("internships", Nav.moduleOfView("opps:intern")?.id)
        assertEquals("grants", Nav.moduleOfView("opps:grants")?.id)
        assertEquals("near", Nav.moduleOfView("map:near")?.id)
        assertEquals("certificates", Nav.moduleOfView("docs")?.id)
        assertEquals("journey", Nav.moduleOfView("roadmap")?.id)
        assertEquals("campus", Nav.moduleOfView("announcements")?.id)
        for (v in listOf("home", "learn", "ai", "all", "profile", "opportunities", "campus-life", "job:j1", "search")) assertNull(Nav.moduleOfView(v), v)
    }

    @Test fun everyModuleIsListedOnceAndItsViewIsAScreen() {
        val seen = HashSet<String>()
        for (x in Nav.MODULES) {
            assertTrue(seen.add(x.id), "duplicate ${x.id}")
            assertNotNull(WebRoutes.viewOfPath(WebRoutes.pathOf(x.view).substringBefore('?')), "${x.id}: ${x.view}")
            if (x.slot == "sub") {
                val owner = Nav.moduleById(x.inPage ?: "")
                assertNotNull(owner, x.id)
                assertEquals(owner.hub, x.hub, x.id)
            } else assertNull(x.inPage, x.id)
        }
    }

    @Test fun socialNeedsTheProbe() {
        assertTrue("social" in Nav.hubMenu("campus-life", allOn).primary.map { it.id })
        assertFalse("social" in Nav.hubMenu("campus-life", allOn.copy(social = false)).primary.map { it.id })
        assertEquals("/feed?id=3f2a", WebRoutes.pathOf("feed:3f2a"))
        assertEquals("feed", WebRoutes.viewOfPath("/feed"))
    }

    @Test fun sectionData() {
        assertEquals("grants" to "mobility", NavSections.oppPlace("mobility", null))
        assertEquals("intern" to "camps", NavSections.oppPlace("grant", "summit"))
        assertEquals("events" to "conf", NavSections.oppPlace("company", "conference"))
        assertEquals(3, NavSections.tabCount("events", "all", full.copy(opportunities = emptyList())))
        assertNull(NavSections.tabCount("events", "clubs", full))
        assertTrue(NavSections.sectionShown("deals", full.copy(discounts = 0, market = true)), "the market tab is not counted")
        assertFalse(NavSections.sectionShown("deals", full.copy(discounts = 0, market = false)))
    }
}
