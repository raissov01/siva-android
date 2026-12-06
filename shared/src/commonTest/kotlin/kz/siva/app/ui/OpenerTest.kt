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
import kz.siva.app.ui.web.WebSession
import kz.siva.app.ui.web.WebState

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
        // a real route, not the pattern "search?q={q}"
        assertEquals(native("search?q="), Opener.target("search"))
    }

    /** the views whose native screens come from the feature packages (grades, timetable, AI) */
    @Test fun featureViewsOpenNatively() {
        assertEquals(native(Routes.GRADES), Opener.target("grades"))
        assertEquals(native(Routes.GPA), Opener.target("gpa"))
        assertEquals(native(Routes.GPA), Opener.target("grades?t=gpa"))
        assertEquals(native(Routes.GROUP), Opener.target("group"))
        assertEquals(native(Routes.GPA), Opener.targetOf(Nav.moduleById("gpa")!!))
        assertEquals(native(Routes.GROUP), Opener.targetOf(Nav.moduleById("group")!!))
        assertEquals(native(Routes.GRADES), Opener.targetOf(Nav.moduleById("grades")!!))
        assertEquals(native(Routes.TIMETABLE), Opener.targetOf(Nav.moduleById("timetable")!!))
        // the AI module is the centre tab, which now hosts the native AiScreen
        assertEquals(OpenTarget.Tab("ai"), Opener.targetOf(Nav.moduleById("ai")!!))
        // a group page by id and the Platonus tab stay on the site
        assertEquals(OpenTarget.Web(WebRoutes.pathOf("group:5")), Opener.target("group:5"))
        assertEquals(OpenTarget.Web("/grades?t=platonus"), Opener.target("grades?t=platonus"))
    }

    @Test fun gradesLinksBecomeAppRoutes() {
        assertEquals(Routes.GPA, gradesLink(kz.siva.app.feature.grades.ROUTE_GPA_SIM))
        assertEquals(Routes.SESSION_CALC, gradesLink(kz.siva.app.feature.grades.ROUTE_SESSION_CALC))
        assertEquals(null, gradesLink("elsewhere"))
    }

    @Test fun switchedOffFeatureScreensAreGated() {
        assertEquals(Gate.OPEN, gateOf(emptyMap(), "groups"), "no config yet: the screen handles the server itself")
        assertEquals(Gate.OPEN, gateOf(mapOf("groups" to true), "groups"))
        assertEquals(Gate.OFF, gateOf(mapOf("groups" to false), "groups"))
        assertEquals(Gate.OFF, gateOf(mapOf("cafe" to true), "katu_timetable"), "a config without the switch: off, like the site")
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
    private val base = "https://studenthub.studywithraissov.com"
    private val site = "studenthub.studywithraissov.com"

    @Test fun insideOrOutside() {
        assertTrue(WebLinks.staysInside("https://$site/grants?t=x", base))
        assertTrue(WebLinks.staysInside("https://$site", base))
        assertTrue(WebLinks.staysInside("https://$site:443/ai", base))
        assertTrue(!WebLinks.staysInside("https://t.me/raissov01", base))
        assertTrue(!WebLinks.staysInside("https://evil.com/?$site", base))
        assertTrue(!WebLinks.staysInside("mailto:a@b.kz", base))
        assertTrue(!WebLinks.staysInside("tel:+7700", base))
        assertTrue(WebLinks.staysInside("blob:https://$site/1f2e", base))
        assertTrue(!WebLinks.staysInside("blob:https://evil.tld/1f2e", base))
        assertEquals("127.0.0.1", WebLinks.hostOf("http://127.0.0.1:8080/ai"))
    }

    /** the review's cases: userinfo, look-alike hosts, other ports and schemes stay out */
    @Test fun sameHostCannotBeFaked() {
        val out = listOf(
            "https://$site:x@evil.tld/login",
            "https://$site:x@evil.tld/",
            "https://$site@evil.tld",
            "https://user@$site/",
            "https://$site.evil.tld/",
            "https://evil.tld/$site",
            "https://$site:8443/",
            "http://$site/",
            "data:text/html,<h1>x</h1>",
            "javascript:alert(1)",
            "https://$site./",
            "https://$site:abc/x",
            "https:$site/x",
            "file:///etc/hosts",
            "intent://scan/#Intent;scheme=zxing;end",
            "about:srcdoc",
        )
        for (u in out) assertTrue(!WebLinks.staysInside(u, base), u)
        assertTrue(WebLinks.staysInside("about:blank", base))
        assertTrue(WebLinks.staysInside("HTTPS://STUDENTHUB.StudyWithRaissov.COM/ai", base))
        // a backslash ends the authority the way the browser reads it: this URL IS the site
        assertTrue(WebLinks.staysInside("https://$site\\@evil.tld/", base))
        assertEquals(null, WebLinks.originOf("https://$site:x@evil.tld/"))
        assertEquals(WebLinks.Origin("https", site, 443), WebLinks.originOf("https://$site/x"))
    }

    @Test fun debugBackendKeepsItsOwnSchemeAndPort() {
        val dev = "http://10.0.2.2:8080"
        assertTrue(WebLinks.staysInside("http://10.0.2.2:8080/ai", dev))
        assertTrue(!WebLinks.staysInside("http://10.0.2.2/ai", dev))
        assertTrue(!WebLinks.staysInside("https://10.0.2.2:8080/ai", dev))
        assertEquals("10.0.2.2", WebLinks.hostOf(dev))
    }

    @Test fun onlySafeSchemesOpenOutside() {
        for (u in listOf("https://t.me/x", "http://example.kz", "mailto:a@b.kz", "tel:+77001234567", "geo:51.1,71.4")) assertTrue(WebLinks.canOpenOutside(u), u)
        for (u in listOf("intent://x#Intent;end", "file:///sdcard/a.pdf", "content://x/y", "javascript:alert(1)", "data:text/html,x",
            "market://details?id=x", "sms:+7700", "https://a:b@evil.tld/", "about:blank", "")) assertTrue(!WebLinks.canOpenOutside(u), u)
    }

    /** one navigation decision for both platforms: frames load, the main frame keeps the site, the rest goes out or nowhere */
    @Test fun sessionRoutesNavigations() {
        val opened = mutableListOf<String>()
        var signIns = 0
        val s = WebSession(base, {}, { opened += it }, { signIns++ }, "kk")
        assertTrue(s.route("$base/ai", mainFrame = true))
        assertTrue(!s.route("https://t.me/x", mainFrame = true))
        assertTrue(!s.route("https://$site:x@evil.tld/login", mainFrame = true))
        assertTrue(!s.route("intent://x#Intent;end", mainFrame = true))
        assertTrue(!s.route("file:///sdcard/a.pdf", mainFrame = true))
        assertTrue(!s.route("data:text/html,x", mainFrame = true))
        assertEquals(listOf("https://t.me/x"), opened, "only the allowed http(s) link went outside")
        // an embedded player or map of another host loads in its frame and opens nothing
        assertTrue(s.route("https://www.youtube.com/embed/x", mainFrame = false))
        assertTrue(!s.route("intent://x#Intent;end", mainFrame = false))
        assertTrue(!s.route("https://t.me/y", mainFrame = true, mayOpenOutside = false))
        assertEquals(1, opened.size)
        assertTrue(!s.route("$base/api/auth/google/start?next=%2Fai", mainFrame = true))
        assertTrue(!s.route("$base/api/auth/google/start?next=%2Fprofile&link=1", mainFrame = true))
        assertEquals(1, signIns)
    }

    @Test fun tokenChangesOfAKeptView() {
        val st = WebState("$base/ai")
        assertEquals(null, st.tokenChange("t1"), "not loaded yet: the first load puts the token")
        st.started = true; st.webToken = null
        assertEquals(true, st.tokenChange("t1"), "signed in natively: put and reload")
        assertEquals(null, st.tokenChange("t1"))
        assertEquals(false, st.tokenChange("t2"), "a refreshed session: put quietly")
        assertEquals(true, st.tokenChange(null), "signed out: expire and reload")
    }

    @Test fun googleSignInGoesNative() {
        assertTrue(WebLinks.isSignInEntry("$base/api/auth/google/start?next=%2Fai&lang=kk", base))
        assertTrue(WebLinks.isSignInEntry("$base/api/auth/google/start", base))
        assertTrue(!WebLinks.isSignInEntry("$base/api/auth/google/start?next=%2Fprofile&link=1", base))
        assertTrue(WebLinks.isGoogleStart("$base/api/auth/google/start?next=%2Fprofile&link=1", base))
        assertTrue(!WebLinks.isSignInEntry("https://evil.tld/api/auth/google/start", base))
        assertTrue(!WebLinks.isSignInEntry("$base/api/auth/google/callback?code=x", base))
        assertTrue(!WebLinks.isSignInEntry("$base/welcome", base))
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
