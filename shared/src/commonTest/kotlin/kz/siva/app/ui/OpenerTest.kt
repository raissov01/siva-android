package kz.siva.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.logic.Nav
import kz.siva.app.logic.WebRoutes
import kz.siva.app.net.AppConfig
import kz.siva.app.net.Content
import kz.siva.app.net.MeResp
import kz.siva.app.net.User
import kz.siva.app.ui.web.SIGN_IN_DEBOUNCE_MS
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

    /** feature.study: the tools page and its parts, with their parameters; the file / exam / books pages stay on the site */
    @Test fun studyViewsOpenNatively() {
        assertEquals(native(Routes.STUDY_TOOLS), Opener.target("tools"))
        assertEquals(native(Routes.STUDY_TOOLS), Opener.target("materials"))
        assertEquals(native(Routes.STUDY_TOOLS), Opener.targetOf(Nav.moduleById("tools")!!))
        assertEquals(native(Routes.NOTES), Opener.target("notes"))
        assertEquals(native(Routes.note("n1")), Opener.target("notes:n1"))
        assertEquals("study/note?id=n1", Routes.note("n1"))
        assertEquals(native(Routes.CARDS), Opener.target("cards"))
        assertEquals(native(Routes.CARDS), Opener.target("deck:d7"))
        assertEquals(native(Routes.CARDS), Opener.target("study"))
        assertEquals(native(Routes.review()), Opener.target("review"))
        assertEquals(native(Routes.review("s:физика")), Opener.target("review:s:физика"))
        assertEquals(native(Routes.focus()), Opener.target("focus"))
        assertEquals(native(Routes.focus("x1")), Opener.target("focus:x1"))
        assertEquals(OpenTarget.Web("/notes?files=1"), Opener.target("notes?files=1"))
        assertEquals(OpenTarget.Web("/exam"), Opener.target("exam"))
        assertEquals(OpenTarget.Web("/tools?t=books"), Opener.target("tools?t=books"))
    }

    /** feature.quiz: QuizLinks.match decides every /quiz path; the editor, hosting and game mode stay on the site */
    @Test fun quizViewsOpenNatively() {
        assertEquals(native(Routes.quiz("/quiz")), Opener.target("quiz"))
        assertEquals(native(Routes.quiz("/quiz?tab=history")), Opener.target("quiz?tab=history"))
        assertEquals(native(Routes.quiz("/quiz/12")), Opener.target("quiz:12"))
        assertEquals(native(Routes.quiz("/quiz/12/play?share=ab")), Opener.target("quiz:12/play?share=ab"))
        assertEquals(native(Routes.quiz("/quiz/s/ab")), Opener.target("quiz:s/ab"))
        assertEquals(native(Routes.quiz("/quiz/live/123456")), Opener.target("quiz:live/123456"))
        assertEquals(native(Routes.quiz("/quiz/hw/CODE")), Opener.target("quiz:hw/CODE"))
        assertEquals(native(Routes.quiz("/quiz")), Opener.targetOf(Nav.moduleById("quiz")!!))
        assertEquals(OpenTarget.Web("/quiz/new"), Opener.target("quiz:new"))
        assertEquals(OpenTarget.Web("/quiz/12/edit"), Opener.target("quiz:12/edit"))
        assertEquals(OpenTarget.Web("/quiz/12/host"), Opener.target("quiz:12/host"))
        assertEquals(OpenTarget.Web("/quiz/12/game"), Opener.target("quiz:12/game"))
    }

    /** feature.campus: one route per service, the view's parameter passed on */
    @Test fun campusViewsOpenNatively() {
        assertEquals(native(CampusRoutes.qa()), Opener.target("qa"))
        assertEquals(native(CampusRoutes.qa("12")), Opener.target("qa:12"))
        assertEquals(native(CampusRoutes.qa("s:Физика")), Opener.target("qa:s:Физика"))
        assertEquals(native(CampusRoutes.market()), Opener.target("market"))
        assertEquals(native(CampusRoutes.market("new")), Opener.target("market:new"))
        assertEquals(native(CampusRoutes.roommates()), Opener.target("roommates"))
        assertEquals(native(CampusRoutes.mentors()), Opener.target("mentors"))
        assertEquals(native(CampusRoutes.surveys()), Opener.target("surveys"))
        assertEquals(native(CampusRoutes.surveys("4")), Opener.target("surveys:4"))
        assertEquals(native(CampusRoutes.campus()), Opener.target("campus"))
        assertEquals(native(CampusRoutes.campus("t:dorm")), Opener.target("campus:t:dorm"))
        assertEquals(native(CampusRoutes.mentors("me")), Opener.target("mentors:me"))
        assertEquals(native(CampusRoutes.roommates("requests")), Opener.target("roommates:requests"))
        // parameters the native services do not know stay on the site
        assertEquals(OpenTarget.Web(WebRoutes.pathOf("mentors:42")), Opener.target("mentors:42"))
        assertEquals(OpenTarget.Web(WebRoutes.pathOf("market:abc")), Opener.target("market:abc"))
        assertEquals(OpenTarget.Web(WebRoutes.pathOf("surveys:x")), Opener.target("surveys:x"))
        for (id in listOf("qa", "market", "roommates", "mentors", "surveys", "campus")) {
            assertTrue(Opener.targetOf(Nav.moduleById(id)!!) is OpenTarget.Native, id)
        }
    }

    /** every newly native route sits behind the site's switch: off in the config -> the «not available» page */
    @Test fun newFeatureRoutesAreGatedByTheirFlags() {
        val expect = mapOf(
            Routes.focus() to "focus", Routes.quiz("/quiz/12") to "quiz",
            CampusRoutes.qa("1") to "courseqa", CampusRoutes.market() to "market", CampusRoutes.roommates() to "roommates",
            CampusRoutes.mentors() to "mentors", CampusRoutes.surveys() to "surveys", CampusRoutes.campus() to "campus",
            // the NavHost patterns give the same switch
            Routes.FOCUS to "focus", Routes.QUIZ to "quiz", CampusRoutes.MARKET to "market", Routes.GROUP to "groups",
        )
        for ((route, flag) in expect) {
            assertEquals(flag, flagOfRoute(route), route)
            assertEquals(Gate.OFF, gateOf(mapOf(flag to false), flagOfRoute(route)!!), route)
            assertEquals(Gate.OPEN, gateOf(mapOf(flag to true), flagOfRoute(route)!!), route)
        }
        // no switch on the site: never gated
        for (r in listOf(Routes.STUDY_TOOLS, Routes.NOTES, Routes.note("a"), Routes.CARDS, Routes.review())) assertEquals(null, flagOfRoute(r), r)
    }

    /** feature.social: the catalog's «Студент ағыны» (module 'social', view 'feed'), one post, «Саған сай» */
    @Test fun socialViewsOpenNatively() {
        assertEquals(native(Routes.SOCIAL), Opener.target("feed"))
        assertEquals(native(Routes.SOCIAL), Opener.targetOf(Nav.moduleById("social")!!))
        assertEquals(native(Routes.socialPost("3f2a")), Opener.target("feed:3f2a"))
        assertEquals("social/post?id=a%2Bb", Routes.socialPost("a+b"))
        assertEquals(native(Routes.FORYOU), Opener.target("foryou"))
        assertEquals(native(Routes.FORYOU), Opener.targetOf(Nav.moduleById("foryou")!!))
        // a feed filter the native screen does not take stays on the site
        assertEquals(OpenTarget.Web("/feed?topic=qa"), Opener.target("feed?topic=qa"))
        // what «Саған сай» hands to onOpenItem(kind, id) opens the native detail screen
        for (k in listOf("opp", "job", "event")) assertEquals(native(Routes.detail("$k:x1")), Opener.target("$k:x1"), k)
    }

    /** the feed routes sit behind social_feed (on unless the config says false, like the catalog's probe); «Саған сай» behind feed */
    @Test fun socialRoutesAreGated() {
        for (r in listOf(Routes.SOCIAL, Routes.SOCIAL_POST, Routes.socialPost("p1"))) {
            assertEquals("social_feed", flagOfRoute(r), r)
            assertEquals(Gate.OFF, gateOf(mapOf("social_feed" to false), "social_feed"), r)
            assertEquals(Gate.OPEN, gateOf(mapOf("social_feed" to true), "social_feed"), r)
        }
        // a config without the switch: the catalog shows the module (social_feed != false), so the screen opens too
        assertEquals(Gate.OPEN, gateOf(mapOf("cafe" to true), "social_feed"))
        assertEquals("feed", flagOfRoute(Routes.FORYOU))
        assertEquals(Gate.OFF, gateOf(mapOf("feed" to false), "feed"))
        assertEquals(Gate.OFF, gateOf(mapOf("cafe" to true), "feed"))
        assertEquals(Gate.OPEN, gateOf(mapOf("feed" to true), "feed"))
        // the catalog: «Саған сай» needs feed; «Студент ағыны» needs the topics probe (NavCtx.social)
        val on = Nav.NavCtx(features = mapOf("feed" to true, "social_feed" to true), social = true)
        assertTrue(Nav.moduleOn(Nav.moduleById("foryou")!!, on) && Nav.moduleOn(Nav.moduleById("social")!!, on))
        val off = Nav.NavCtx(features = mapOf("feed" to false, "social_feed" to true), social = false)
        assertTrue(!Nav.moduleOn(Nav.moduleById("foryou")!!, off) && !Nav.moduleOn(Nav.moduleById("social")!!, off))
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
        assertEquals(native(Routes.sections("jobs", "youth")), Opener.target("opps:jobs?t=youth"))
        // «Гранттар мен стипендиялар» is a section of its own
        assertEquals(native(Routes.sections("grants")), Opener.target("opps:grants"))
        assertEquals(native(Routes.sections("grants", "mobility")), Opener.target("opps:grants?t=mobility"))
        // the old tabs of «Тағылымдама» resolve like the web's resolveMovedView
        assertEquals(native(Routes.sections("grants", "mobility")), Opener.target("opps:intern?t=mobility"))
        assertEquals(native(Routes.sections("grants", "exchange")), Opener.target("opps:intern?t=exchange"))
        // the first tab of the section has no ?t= on the site, so it opens the section itself
        assertEquals(native(Routes.sections("grants")), Opener.target("opps:intern?t=grants"))
        assertEquals(native(Routes.sections("intern", "research")), Opener.target("opps:intern?t=research"))
        assertEquals(native(Routes.sections("intern", "camps")), Opener.target("opps:intern?t=camps"))
        assertEquals(native(Routes.sections("intern", "wat")), Opener.target("opps:intern?t=wat"))
        assertEquals(native(Routes.sections("events", "hackathons")), Opener.target("opps:events?t=hackathons"))
        assertEquals(native(Routes.sections("events", "conf")), Opener.target("opps:events?t=conf"))
        assertEquals(native(Routes.CLUBS), Opener.target("opps:events?t=clubs"))
        assertEquals(native(Routes.sections("courses")), Opener.target("opps:courses"))
        assertEquals(native(Routes.sections("deals")), Opener.target("bonus"))
        // a tab the section does not have opens its first tab
        assertEquals(native(Routes.sections("jobs")), Opener.target("opps:jobs?t=bogus"))
        assertEquals(native(Routes.sections("jobs")), Opener.target("opps"))
        // the market (own API, uploads) stays on the site
        assertEquals(OpenTarget.Web("/discounts?t=free"), Opener.target("bonus?t=free"))
    }

    @Test fun everyOppsViewOfTheCatalogIsNative() {
        for (m in Nav.MODULES) {
            if (!m.view.startsWith("opps:")) continue
            assertTrue(Opener.targetOf(m) is OpenTarget.Native, m.id + " -> " + Opener.targetOf(m))
        }
        assertEquals(native(Routes.sections("grants")), Opener.targetOf(Nav.moduleById("grants")!!))
        assertEquals(native(Routes.sections("events", "hackathons")), Opener.targetOf(Nav.moduleById("hackathons")!!))
        assertEquals(native(Routes.sections("events", "conf")), Opener.targetOf(Nav.moduleById("fairs")!!))
    }

    @Test fun categoryListPagesAreNative() {
        assertEquals(native(Routes.hub("opportunities")), Opener.target("opportunities"))
        assertEquals(native(Routes.hub("campus-life")), Opener.target("campus-life"))
        // the master's and the graduate internships abroad keep the site (a 350 KB university catalogue and an estimator)
        assertEquals(OpenTarget.Web("/masters"), Opener.targetOf(Nav.moduleById("masters")!!))
        assertEquals(OpenTarget.Web("/grad-internships"), Opener.targetOf(Nav.moduleById("gradintern")!!))
    }

    @Test fun tabsAndWeb() {
        for (t in Nav.TAB_IDS) assertEquals(OpenTarget.Tab(t), Opener.target(t))
        assertEquals(OpenTarget.Web("/grades?t=platonus"), Opener.target("grades?t=platonus"))
        assertEquals(OpenTarget.Web("/map/near"), Opener.target("map:near"))
        assertEquals(OpenTarget.Web("/exam"), Opener.target("exam"))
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
        // the Platonus sign-in alone also counts as Platonus offered; neither = no Platonus anywhere
        assertTrue(navCtxOf(AppConfig(platonusLogin = true), Content(source = "api"), MeResp(), social = false).platonus)
        assertTrue(!anon.platonus)
    }

    @Test fun noPlatonusEntryWhileTheServerOffersNone() {
        assertEquals(listOf("ai", "gpa", "certificates"), kz.siva.app.ui.screens.homeActionIds(platonus = false))
        assertEquals(listOf("ai", "gpa", "certificates", "platonus"), kz.siva.app.ui.screens.homeActionIds(platonus = true))
        val off = navCtxOf(AppConfig(features = mapOf("cafe" to true)), Content(source = "api"), MeResp(User(id = 1)), social = false)
        val mods = Nav.allSections(off).flatMap { it.items } + Nav.hubMenu("profile", off).let { it.primary + it.more + it.console }
        assertTrue(mods.none { it.id == "platonus" || it.view.contains("platonus") }, mods.map { it.id }.toString())
    }
}

/** what a feature hands to onOpenWeb: another native family when the app has one, else the site page as is */
class HandoffTest {
    private fun native(r: String) = OpenTarget.Native(r)

    @Test fun otherFamiliesOpenNatively() {
        assertEquals(native(Routes.SETTINGS), Opener.handoff("/settings", CampusRoutes.MARKET))
        assertEquals(native(Routes.detail("event:5")), Opener.handoff("/event/5", CampusRoutes.MENTORS))
        assertEquals(native(Routes.quiz("/quiz/s/ab")), Opener.handoff("/quiz/s/ab", CampusRoutes.QA))
        assertEquals(native(CampusRoutes.qa("12")), Opener.handoff("/qa?id=12", Routes.QUIZ))
        assertEquals(native(CampusRoutes.market("7")), Opener.handoff("/market/7", CampusRoutes.QA))
        assertEquals(native(Routes.note("n1")), Opener.handoff("/notes?id=n1", CampusRoutes.QA))
        assertEquals(OpenTarget.Tab("ai"), Opener.handoff("/ai", CampusRoutes.CAMPUS))
        // the site's feed addresses, from any other screen (a link in a Q&A answer, a notification page)
        assertEquals(native(Routes.SOCIAL), Opener.handoff("/feed", CampusRoutes.QA))
        assertEquals(native(Routes.socialPost("7d1e")), Opener.handoff("/feed?id=7d1e", CampusRoutes.QA))
        assertEquals(native(Routes.FORYOU), Opener.handoff("/foryou", CampusRoutes.CAMPUS))
        // what the feed hands over: the privacy settings stay on the site, an item of «Саған сай» is the native detail
        assertEquals(OpenTarget.Web("/settings?s=privacy"), Opener.handoff("/settings?s=privacy", Routes.SOCIAL))
        assertEquals(native(Routes.detail("job:j1")), Opener.handoff("/job/j1", Routes.FORYOU))
    }

    @Test fun ownFamilyAndUnknownPagesStayOnTheSite() {
        // the market's «photos on the site» and «add photos», the news «write / vote on the site», «become a mentor»
        assertEquals(OpenTarget.Web("/market/7"), Opener.handoff("/market/7", CampusRoutes.MARKET))
        assertEquals(OpenTarget.Web("/market/new"), Opener.handoff("/market/new", CampusRoutes.MARKET))
        assertEquals(OpenTarget.Web("/campus"), Opener.handoff("/campus", CampusRoutes.CAMPUS))
        assertEquals(OpenTarget.Web("/campus?id=9"), Opener.handoff("/campus?id=9", CampusRoutes.CAMPUS))
        assertEquals(OpenTarget.Web("/mentors/become"), Opener.handoff("/mentors/become", CampusRoutes.MENTORS))
        // a quiz screen handing its own page to the site (set as homework there) stays there
        assertEquals(OpenTarget.Web("/quiz/12"), Opener.handoff("/quiz/12", Routes.QUIZ))
        assertEquals(OpenTarget.Web("/quiz/12/edit"), Opener.handoff("/quiz/12/edit", CampusRoutes.QA))
        // pages without a native screen, and the study tools' site-only tabs
        assertEquals(OpenTarget.Web("/edit"), Opener.handoff("/edit", CampusRoutes.CAMPUS))
        assertEquals(OpenTarget.Web("/notes?files=1"), Opener.handoff("/notes?files=1", Routes.STUDY_TOOLS))
        assertEquals(OpenTarget.Web("/exam"), Opener.handoff("/exam", Routes.STUDY_TOOLS))
        assertEquals(OpenTarget.Web("/tools?t=books"), Opener.handoff("/tools?t=books", Routes.STUDY_TOOLS))
        assertEquals(OpenTarget.Web("/no/such/page"), Opener.handoff("/no/such/page", CampusRoutes.QA))
    }

    @Test fun pathsOfTheSite() {
        assertEquals(native(Routes.review("s1")), Opener.targetOfPath("/review?id=s1"))
        assertEquals(native(Routes.quiz("/quiz/join?code=123456")), Opener.targetOfPath("/quiz/join?code=123456#x"))
        assertEquals(native(Routes.socialPost("ab-12")), Opener.targetOfPath("/feed?id=ab-12"))
        assertEquals(native(Routes.SOCIAL), Opener.targetOfPath("/feed"))
        assertEquals(null, Opener.targetOfPath("/no/such/page"))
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

    /** a same-site page other than the one the view opened with may be taken by the shell (native quiz pages) */
    @Test fun sessionHandsNativePagesToTheShell() {
        val taken = mutableListOf<String>()
        val s = WebSession(base, {}, {}, {}, "kk", { p -> (p.startsWith("/quiz/s/")).also { if (it) taken += p } }, "/quiz/s/start")
        assertTrue(!s.route("$base/quiz/s/ab?x=1#top", mainFrame = true), "taken by the shell: the view drops it")
        assertTrue(s.route("$base/quiz/s/start", mainFrame = true), "the view's own first page is never handed back")
        assertTrue(s.route("$base/quiz/12/edit", mainFrame = true))
        assertTrue(s.route("$base/quiz/s/ab", mainFrame = false), "frames are not navigations of the page")
        assertEquals(listOf("/quiz/s/ab?x=1"), taken)
        assertEquals("/", WebLinks.pathOf(base))
        assertEquals("/?a=1", WebLinks.pathOf("$base?a=1"))
        assertEquals("/quiz/12/play?share=x", WebLinks.pathOf("$base/quiz/12/play?share=x#q"))
        assertEquals(null, WebLinks.pathOf("mailto:a@b.kz"))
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

    @Test fun telegramWidgetIsRecognised() {
        assertTrue(WebLinks.isTelegramLogin("https://telegram.org/js/telegram-widget.js?22"))
        assertTrue(WebLinks.isTelegramLogin("https://oauth.telegram.org/embed/siva_bot?origin=https%3A%2F%2Fs.kz&size=large"))
        assertTrue(WebLinks.isTelegramLogin("https://oauth.telegram.org/auth?bot_id=1&origin=x"))
        assertTrue(!WebLinks.isTelegramLogin("https://telegram.org/"))
        assertTrue(!WebLinks.isTelegramLogin("https://t.me/siva_bot"))
        assertTrue(!WebLinks.isTelegramLogin("http://oauth.telegram.org/embed/x"))
        assertTrue(!WebLinks.isTelegramLogin("https://oauth.telegram.org.evil.tld/embed/x"))
        assertTrue(!WebLinks.isTelegramLogin("https://oauth.telegram.org:8443/embed/x"))
        assertTrue(!WebLinks.isTelegramLogin("https://evil.tld/js/telegram-widget.js"))
    }

    /** the widget's script and frame (any frame) open the native sign-in once when signed out; never load; signed in: dropped */
    @Test fun telegramWidgetOpensNativeSignIn() {
        var signIns = 0
        var t = 10_000L
        var signedIn = false
        val s = WebSession(base, {}, {}, { signIns++ }, "kk", signedIn = { signedIn }, now = { t })
        assertTrue(!s.route("https://telegram.org/js/telegram-widget.js?22", mainFrame = false))
        assertTrue(!s.route("https://oauth.telegram.org/embed/siva_bot?origin=x", mainFrame = false))
        assertEquals(1, signIns, "script + frame of one widget: one sign-in")
        t += SIGN_IN_DEBOUNCE_MS + 1
        assertTrue(!s.route("https://oauth.telegram.org/auth?bot_id=1", mainFrame = true))
        assertEquals(2, signIns, "asked again later: opens again")
        signedIn = true; t += SIGN_IN_DEBOUNCE_MS + 1
        assertTrue(!s.route("https://oauth.telegram.org/embed/siva_bot", mainFrame = false))
        assertEquals(2, signIns, "signed in: linking Telegram is not possible in the app, dropped")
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
        // a page without <title>: Android WebView reports its address without the scheme
        assertEquals("", WebLinks.cleanTitle("127.0.0.1:8080/journey"))
        assertEquals("", WebLinks.cleanTitle("studenthub.studywithraissov.com/subjects?t=1"))
        assertEquals("", WebLinks.cleanTitle("studenthub.studywithraissov.com"))
        assertEquals("GPA 3.5", WebLinks.cleanTitle("GPA 3.5"))
        assertEquals("IELTS", WebLinks.cleanTitle("IELTS · SIVA"))
        assertTrue(WebLinks.HIDE_CHROME_CSS.contains("header.top") && WebLinks.HIDE_CHROME_CSS.contains("nav.tabbar") && WebLinks.HIDE_CHROME_CSS.contains("aside.sidenav") && WebLinks.HIDE_CHROME_CSS.contains(".install-chip"))
    }
}

class AppConfigTest {
    @Test fun everyFlagUnknownOnesKeptBadOnesDropped() {
        val c = AppConfig.parse("""{"botUsername":"b","emailAuth":true,"features":{"cafe":true,"examsim":false,"brand_new":true,"odd":"yes","nil":null},"platonusConnect":true,"mapSatellite":null,"webPush":{"enabled":true}}""")
        assertEquals(mapOf("cafe" to true, "examsim" to false, "brand_new" to true), c.features)
        assertTrue(c.platonusConnect && c.emailAuth && c.on("brand_new") && !c.on("odd") && c.platonus && !c.platonusLogin)
        assertTrue(AppConfig.parse("""{"platonusLogin":true}""").platonus)
        assertTrue(!AppConfig.parse("""{"platonusConnect":false,"platonusLogin":false}""").platonus)
        assertEquals(AppConfig(), AppConfig.parse("{}"))
    }

    @Test fun onlyTheSitesOwnFramesRaisePanels() {
        val s = WebSession("https://siva.kz", {}, {}, {}, "kk")
        assertTrue(s.isOwnFrame("siva.kz", "https"))
        assertTrue(s.isOwnFrame("SIVA.kz", "HTTPS"))
        kotlin.test.assertFalse(s.isOwnFrame("evil.tld", "https"))
        kotlin.test.assertFalse(s.isOwnFrame("siva.kz.evil.tld", "https"))
        kotlin.test.assertFalse(s.isOwnFrame("siva.kz", "http"))
        kotlin.test.assertFalse(s.isOwnFrame("", ""))
        kotlin.test.assertFalse(s.isOwnFrame(null, "https"))
        assertTrue(WebSession("http://10.0.2.2:8080", {}, {}, {}, "kk").isOwnFrame("10.0.2.2", "http"))
    }
}
