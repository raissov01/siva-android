package kz.siva.app.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ports of lib/routes.ts behaviour (the cases nav.test.ts relies on) */
class WebRoutesTest {
    @Test fun fixedPaths() {
        for ((v, p) in listOf(
            "home" to "/", "opps" to "/jobs", "opps:jobs" to "/jobs", "opps:intern" to "/internships", "opps:grants" to "/grants",
            "opps:events" to "/events", "opps:courses" to "/courses", "bonus" to "/discounts", "notif" to "/notifications",
            "map" to "/map", "map:campus" to "/map", "map:near" to "/map/near",
        )) assertEquals(p, WebRoutes.pathOf(v), v)
    }

    @Test fun subTabsAndMovedTabs() {
        assertEquals("/events?t=hackathons", WebRoutes.pathOf("opps:events?t=hackathons"))
        assertEquals("/grants?t=mobility", WebRoutes.pathOf("opps:intern?t=mobility"), "grants tabs moved to /grants")
        assertEquals("/grants", WebRoutes.pathOf("opps:intern?t=grants"))
        assertEquals("/internships?t=wat", WebRoutes.pathOf("opps:intern?t=wat"))
        assertEquals("/discounts?t=free", WebRoutes.pathOf("bonus?t=free"))
        assertEquals("/grants?t=mobility", WebRoutes.pathOf("search:mobility"))
        assertEquals("/search", WebRoutes.pathOf("search"))
    }

    @Test fun ids() {
        assertEquals("/cafe?id=12", WebRoutes.pathOf("cafe:12"))
        assertEquals("/cafe/orders?id=7", WebRoutes.pathOf("cafe:o7"))
        assertEquals("/print?id=3", WebRoutes.pathOf("print:3"))
        assertEquals("/print/jobs?id=9", WebRoutes.pathOf("print:j9"))
        assertEquals("/notes?id=n1", WebRoutes.pathOf("notes:n1"))
        assertEquals("/opportunity/o2", WebRoutes.pathOf("opp:o2"))
        assertEquals("/job/j%201", WebRoutes.pathOf("job:j 1"))
        assertEquals("/admin/content/new?kind=jobs", WebRoutes.pathOf("admin:content/new?kind=jobs"))
        assertEquals("/grades?t=platonus", WebRoutes.pathOf("grades?t=platonus"))
        assertEquals("/tools?t=books", WebRoutes.pathOf("tools?t=books"))
    }

    @Test fun viewOfPath() {
        assertEquals("home", WebRoutes.viewOfPath("/"))
        assertEquals("opps:intern", WebRoutes.viewOfPath("/internships/"))
        assertEquals("job:j1", WebRoutes.viewOfPath("/job/j1"))
        assertEquals("opp:o2", WebRoutes.viewOfPath("/opportunity/o2"))
        assertEquals("admin:content/new", WebRoutes.viewOfPath("/admin/content/new"))
        assertEquals("profile", WebRoutes.viewOfPath("/profile"))
        assertNull(WebRoutes.viewOfPath("/notif"))
        assertNull(WebRoutes.viewOfPath("/nope"))
        for (v in WebRoutes.PLAIN.filter { it != "notif" && it != "bonus" }) assertEquals(v, WebRoutes.viewOfPath(WebRoutes.pathOf(v)), v)
    }

    @Test fun pages() {
        val env = Pages.TabEnv(mapOf("studyai" to true, "quiz" to true, "reader" to true), true)
        val off = Pages.TabEnv(emptyMap(), false)
        val tools = Pages.PAGES.first { it.id == "tools" }
        assertEquals(listOf("notes", "cards", "review", "files", "exam", "books"), Pages.visiblePageTabs(tools, env).map { it.id })
        assertEquals(listOf("notes", "cards", "review", "exam"), Pages.visiblePageTabs(tools, off).map { it.id })
        for ((name, page, tab) in listOf(Triple("cards", "tools", "cards"), Triple("materials", "tools", "notes"), Triple("roadmap", "journey", "roadmap"),
            Triple("docs", "certificates", "docs"), Triple("gpa", "grades", "gpa"), Triple("alerts", "applications", "alerts"), Triple("privacy", "settings", "privacy"))) {
            val p = Pages.pageOfView(name)
            assertEquals(page, p?.id, name)
            assertEquals(tab, Pages.pickPageTab(p!!, name, null, env.copy(features = env.features + ("alerts" to true))), name)
        }
        assertEquals("notes", Pages.pickPageTab(tools, "tools", "files", off))
        assertEquals("tools?t=cards", Pages.pageTabView(tools, "cards"))
        assertEquals("tools", Pages.pageTabView(tools, "notes"))
    }
}
