package kz.siva.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kz.siva.app.logic.Nav
import kz.siva.app.logic.WebRoutes
import kz.siva.app.net.AppConfig
import kz.siva.app.net.Content
import kz.siva.app.net.MeResp
import kz.siva.app.net.User
import kz.siva.app.ui.web.WebLinks

class OpenerTest {
    private fun native(r: String) = OpenTarget.Native(r)

    @Test fun nativeWhereTheAppHasAScreen() {
        assertEquals(native(Routes.TIMETABLE), Opener.target("timetable"))
        assertEquals(native(Routes.CALENDAR), Opener.target("calendar"))
        assertEquals(native(Routes.GRADES), Opener.target("grades"))
        assertEquals(native(Routes.APPS), Opener.target("applications"))
        assertEquals(native(Routes.MAP), Opener.target("map"))
        assertEquals(native(Routes.CLUBS), Opener.target("clubs"))
        assertEquals(native(Routes.club(4)), Opener.target("club:4"))
        assertEquals(native(Routes.CAFE), Opener.target("cafe"))
        assertEquals(native(Routes.cafeMenu(12)), Opener.target("cafe:12"))
        assertEquals(native(Routes.cafeOrder(7)), Opener.target("cafe:o7"))
        assertEquals(native(Routes.PRINT), Opener.target("print"))
        assertEquals(native(Routes.printJob(9)), Opener.target("print:j9"))
        assertEquals(native(Routes.LOSTFOUND), Opener.target("lostfound"))
        assertEquals(native(Routes.SAVED), Opener.target("saved"))
        assertEquals(native(Routes.INBOX), Opener.target("notif"))
        assertEquals(native(Routes.SETTINGS), Opener.target("settings"))
        assertEquals(native(Routes.PROFILE), Opener.target("profile"))
        assertEquals(native(Routes.detail("job:j1")), Opener.target("job:j1"))
        assertEquals(native(Routes.detail("opp:o2")), Opener.target("opp:o2"))
    }

    @Test fun sectionsMapToTheNativeSectionsScreen() {
        assertEquals(native(Routes.sections("jobs")), Opener.target("opps:jobs"))
        assertEquals(native(Routes.sections("intern")), Opener.target("opps:intern"))
        assertEquals(native(Routes.sections("intern", "grants")), Opener.target("opps:grants"))
        assertEquals(native(Routes.sections("intern", "mobility")), Opener.target("opps:intern?t=mobility"))
        assertEquals(native(Routes.sections("events", "hackathons")), Opener.target("opps:events?t=hackathons"))
        assertEquals(native(Routes.sections("courses")), Opener.target("opps:courses"))
        assertEquals(native(Routes.sections("deals")), Opener.target("bonus"))
        // a web-only sub-tab lands on the section's first tab
        assertEquals(native(Routes.sections("intern")), Opener.target("opps:intern?t=research"))
        assertEquals(OpenTarget.Web("/discounts?t=free"), Opener.target("bonus?t=free"))
    }

    @Test fun tabsAndWeb() {
        for (t in Nav.TAB_IDS) assertEquals(OpenTarget.Tab(t), Opener.target(t))
        assertEquals(OpenTarget.Web("/grades?t=platonus"), Opener.target("grades?t=platonus"))
        assertEquals(OpenTarget.Web("/map/near"), Opener.target("map:near"))
        assertEquals(OpenTarget.Web("/tools"), Opener.target("tools"))
        assertEquals(OpenTarget.Web("/feed"), Opener.target("feed"))
        assertEquals(OpenTarget.Web("/profile"), Opener.targetOf(Nav.moduleById("verify")!!))
    }

    /** every catalog module opens somewhere: natively, or its own site page in the web view */
    @Test fun everyModuleOpens() {
        for (m in Nav.MODULES) {
            when (val t = Opener.targetOf(m)) {
                is OpenTarget.Web -> assertTrue(t.path == WebRoutes.pathOf(m.view) || m.id == "verify", m.id)
                is OpenTarget.Native -> assertTrue(t.route.isNotBlank(), m.id)
                is OpenTarget.Tab -> assertEquals("ai", t.id, m.id)
            }
        }
    }

    @Test fun ctxFromConfigFeedAndAccount() {
        val cfg = AppConfig(features = mapOf("cafe" to true), platonusConnect = true)
        val c = navCtxOf(cfg, Content(source = "loading"), MeResp(User(id = 1, role = "admin")), social = false)
        assertTrue(c.signedIn && c.console && c.platonus && c.sections!!.loading)
        val anon = navCtxOf(AppConfig(), Content(source = "api"), MeResp(), social = false)
        assertTrue(!anon.signedIn && !anon.console && !anon.sections!!.loading)
    }
}

class WebLinksTest {
    @Test fun insideOrOutside() {
        val host = "studenthub.studywithraissov.com"
        assertTrue(WebLinks.staysInside("https://studenthub.studywithraissov.com/grants?t=x", host))
        assertTrue(!WebLinks.staysInside("https://t.me/raissov01", host))
        assertTrue(!WebLinks.staysInside("https://evil.com/?studenthub.studywithraissov.com", host))
        assertTrue(!WebLinks.staysInside("mailto:a@b.kz", host))
        assertTrue(!WebLinks.staysInside("tel:+7700", host))
        assertTrue(WebLinks.staysInside("blob:https://x/1", host))
        assertEquals("127.0.0.1", WebLinks.hostOf("http://127.0.0.1:8080/ai"))
    }

    @Test fun sessionCookie() {
        assertEquals("abc", WebLinks.sessionOf("a=1; sh_session=abc; b=2"))
        assertEquals(null, WebLinks.sessionOf("a=1"))
        assertEquals(null, WebLinks.sessionOf("sh_session="))
        assertEquals(null, WebLinks.sessionOf(null))
        assertEquals("sh_session=t1; Path=/; HttpOnly; SameSite=Lax; Secure", WebLinks.cookieLine("t1", true))
        assertEquals("sh_session=; Path=/; Max-Age=0", WebLinks.cookieLine(null, false))
    }

    @Test fun titles() {
        assertEquals("Гранттар", WebLinks.cleanTitle("Гранттар · SIVA"))
        assertEquals("", WebLinks.cleanTitle("SIVA"))
        assertEquals("", WebLinks.cleanTitle(null))
        assertTrue(WebLinks.HIDE_CHROME_CSS.contains("header.top") && WebLinks.HIDE_CHROME_CSS.contains("nav.tabbar") && WebLinks.HIDE_CHROME_CSS.contains("aside.sidenav") && WebLinks.HIDE_CHROME_CSS.contains(".install-chip"))
    }
}

class AppConfigTest {
    @Test fun everyFlagUnknownOnesKeptBadOnesDropped() {
        val c = AppConfig.parse("""{"botUsername":"b","emailAuth":true,"features":{"cafe":true,"examsim":false,"brand_new":true,"odd":"yes","nil":null},"platonusConnect":true,"mapSatellite":null,"webPush":{"enabled":true}}""")
        assertEquals(mapOf("cafe" to true, "examsim" to false, "brand_new" to true), c.features)
        assertTrue(c.platonusConnect && c.emailAuth && c.on("brand_new") && !c.on("odd"))
        assertEquals(AppConfig(), AppConfig.parse("{}"))
    }
}
