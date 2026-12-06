package kz.siva.app.ui

import androidx.navigation.NavController
import kz.siva.app.logic.Nav
import kz.siva.app.logic.NavSections
import kz.siva.app.logic.SectionId
import kz.siva.app.logic.Sections
import kz.siva.app.logic.WebRoutes
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.market.MarketRoute
import kz.siva.app.feature.campus.market.parseMarketRoute
import kz.siva.app.feature.campus.mentors.MentorsRoute
import kz.siva.app.feature.campus.mentors.parseMentorsRoute
import kz.siva.app.feature.campus.news.CampusRoute
import kz.siva.app.feature.campus.news.parseCampusRoute
import kz.siva.app.feature.campus.roommates.RmRoute
import kz.siva.app.feature.campus.roommates.parseRmRoute
import kz.siva.app.feature.quiz.QuizDest
import kz.siva.app.feature.quiz.QuizLinks
import kz.siva.app.platform.urlDecode
import kz.siva.app.platform.urlEncode

/** where a view opens: one of the four tabs, a native screen, or the site page in the in-app web view */
sealed interface OpenTarget {
    data class Tab(val id: String) : OpenTarget
    data class Native(val route: String) : OpenTarget
    data class Web(val path: String) : OpenTarget
}

/**
 * THE rule for opening a module or any other view id of the web (lib/routes.ts vocabulary): the native screen when
 * the app has one for that view, else the site page (pathOf) in [kz.siva.app.ui.web.WebScreen]. Pure.
 */
object Opener {
    private fun query(q: String, key: String): String? =
        q.split('&').firstOrNull { it.substringBefore('=') == key }?.substringAfter('=', "")?.takeIf { it.isNotEmpty() }

    fun target(view: String): OpenTarget {
        val v = NavSections.resolveMovedView(view)
        val base = v.substringBefore('?')
        val q = v.substringAfter('?', "")
        val t = query(q, "t")
        val (n, prm) = WebRoutes.parseView(base)
        val web = OpenTarget.Web(WebRoutes.pathOf(v))
        fun native(r: String) = OpenTarget.Native(r)
        /** a section of the native «Бөлімдер» screen; a tab the section does not have opens its first tab */
        fun section(s: String, tab: String?): OpenTarget {
            if (s == "events" && tab == "clubs") return native(Routes.CLUBS)
            val sec = SectionId.of(s) ?: return web
            return native(Routes.sections(s, tab?.takeIf { x -> Sections.of(sec).tabs.any { it.id == x } } ?: ""))
        }
        return when {
            n in Nav.TAB_IDS && prm.isEmpty() && q.isEmpty() -> OpenTarget.Tab(n)
            n == "opps" -> prm.ifEmpty { "jobs" }.let { sec -> if (SectionId.of(sec) != null && sec != "deals") section(sec, t) else web }
            n == "bonus" -> if (t == "free") web else native(Routes.sections("deals", if (t == "deals") "deals" else ""))
            // the two category list pages (hub.tsx HubScreen): module lists of the catalog
            n == "opportunities" && prm.isEmpty() -> native(Routes.hub("opportunities"))
            n == "campus-life" && prm.isEmpty() -> native(Routes.hub("campus-life"))
            (n == "job" || n == "opp" || n == "event") && prm.isNotEmpty() -> native(Routes.detail("$n:$prm"))
            // the GPA calculator is a tab of the site's grades page ('gpa' is its old address)
            n == "grades" && prm.isEmpty() && t == "gpa" -> native(Routes.GPA)
            // every quiz page, its query included: QuizLinks decides native screen or site
            n == "quiz" -> quizTarget(WebRoutes.pathOf(v)) ?: web
            q.isNotEmpty() -> web
            // «Студент ағыны» (view 'feed', the catalog's 'social' module) and one post ('feed:<id>' = /feed?id=<id>)
            n == "feed" -> native(if (prm.isEmpty()) Routes.SOCIAL else Routes.socialPost(prm))
            n == "foryou" && prm.isEmpty() -> native(Routes.FORYOU)
            // study tools (feature.study); «Файлдан оқу», /exam and the books tab stay on the site
            (n == "tools" || n == "materials") && prm.isEmpty() -> native(Routes.STUDY_TOOLS)
            n == "notes" -> native(if (prm.isEmpty()) Routes.NOTES else Routes.note(prm))
            (n == "cards" || n == "study") && prm.isEmpty() -> native(Routes.CARDS)
            n == "deck" && prm.isNotEmpty() -> native(Routes.CARDS)
            n == "review" -> native(Routes.review(prm))
            n == "focus" -> native(Routes.focus(prm))
            // campus-life services (feature.campus): one route each, the view's parameter passed on; a parameter the
            // service's own parser does not know stays on the site
            n == "qa" -> native(CampusRoutes.qa(prm))
            n == "market" -> if (parseMarketRoute(prm) == MarketRoute.Unknown) web else native(CampusRoutes.market(prm))
            n == "roommates" -> if (parseRmRoute(prm) == RmRoute.Unknown) web else native(CampusRoutes.roommates(prm))
            n == "mentors" -> if (parseMentorsRoute(prm) == MentorsRoute.Unknown) web else native(CampusRoutes.mentors(prm))
            n == "surveys" -> if (prm.isNotEmpty() && prm.toLongOrNull() == null) web else native(CampusRoutes.surveys(prm))
            n == "campus" -> if (parseCampusRoute(prm) == CampusRoute.Bad) web else native(CampusRoutes.campus(prm))
            n == "timetable" -> native(Routes.TIMETABLE)
            n == "gpa" && prm.isEmpty() -> native(Routes.GPA)
            n == "group" && prm.isEmpty() -> native(Routes.GROUP)
            n == "calendar" -> native(Routes.CALENDAR)
            n == "applications" && prm.isEmpty() -> native(Routes.APPS)
            n == "grades" && prm.isEmpty() -> native(Routes.GRADES)
            n == "map" && (prm.isEmpty() || prm == "campus") -> native(Routes.MAP)
            n == "clubs" && prm.isEmpty() -> native(Routes.CLUBS)
            n == "club" -> prm.toLongOrNull()?.let { native(Routes.club(it)) } ?: native(Routes.CLUBS)
            n == "cafe" && prm.isEmpty() -> native(Routes.CAFE)
            n == "cafe" && prm.toLongOrNull() != null -> native(Routes.cafeMenu(prm.toLong()))
            n == "cafe" && prm.startsWith("o") && prm.drop(1).toLongOrNull() != null -> native(Routes.cafeOrder(prm.drop(1).toLong()))
            n == "print" && prm.isEmpty() -> native(Routes.PRINT)
            n == "print" && prm.toLongOrNull() != null -> native(Routes.printNew(prm.toLong()))
            n == "print" && prm.startsWith("j") && prm.drop(1).toLongOrNull() != null -> native(Routes.printJob(prm.drop(1).toLong()))
            n == "lostfound" && prm.isEmpty() -> native(Routes.LOSTFOUND)
            n == "saved" -> native(Routes.SAVED)
            n == "notif" -> native(Routes.INBOX)
            n == "settings" -> native(Routes.SETTINGS)
            n == "profile" -> native(Routes.PROFILE)
            n == "search" && prm.isEmpty() -> native(Routes.search())
            else -> web
        }
    }

    /** a site path under /quiz: its native screen ([QuizLinks.match] is the only rule), the site page, or null (not a quiz path) */
    fun quizTarget(path: String): OpenTarget? = when (val d = QuizLinks.match(path)) {
        null -> null
        is QuizDest.Web -> OpenTarget.Web(d.path)
        else -> OpenTarget.Native(Routes.quiz(path))
    }

    /**
     * A site path ('/event/5', '/qa?id=12', '/quiz/s/ab') -> where the app opens it, the way [target] opens its view;
     * null when the path is not a screen the app knows. `?id=` of the views that carry their id in the query
     * (WebRoutes.QUERY_ID) becomes the view's parameter again.
     */
    fun targetOfPath(path: String): OpenTarget? {
        val clean = path.substringBefore('#')
        quizTarget(clean)?.let { return it }
        val pathname = clean.substringBefore('?')
        val q = clean.substringAfter('?', "")
        val view = WebRoutes.viewOfPath(pathname) ?: return null
        val id = query(q, "id")
        val v = when {
            q.isEmpty() -> view
            view in WebRoutes.QUERY_ID && id != null && !q.contains('&') -> view + ":" + urlDecode(id)
            else -> "$view?$q"
        }
        return target(v)
    }

    /**
     * THE rule for a site path a native feature screen hands to its onOpenWeb: the native screen of ANOTHER screen
     * family when the app has one (a quiz link inside campus, /settings, /event/5), else the site page itself, as is.
     * A path that leads back to [fromRoute]'s own family (the market's «photos on the site» → /market/5) stays on the
     * site: that is why the feature handed it over, and routing it natively would loop.
     */
    fun handoff(path: String, fromRoute: String): OpenTarget {
        val web = OpenTarget.Web(path)
        return when (val t = targetOfPath(path)) {
            is OpenTarget.Native -> if (routeFamily(t.route) == routeFamily(fromRoute)) web else t
            is OpenTarget.Tab -> t
            else -> web
        }
    }

    /** the route without its arguments: "campus/market?p=5" and "campus/market?p={p}" are one family */
    internal fun routeFamily(route: String): String = route.substringBefore('?')

    /** a module: its view, except the verification block that lives on the site's profile page */
    fun targetOf(m: Nav.NavModule): OpenTarget = if (m.id == "verify") OpenTarget.Web("/profile") else target(m.view)
}

/** the tab roots: switching keeps each tab's own back stack */
fun NavController.openTab(id: String) {
    val route = when (id) { "learn" -> Routes.LEARN; "ai" -> Routes.AI; "all" -> Routes.ALL; else -> Routes.HOME }
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

fun NavController.open(target: OpenTarget, title: String = "") {
    when (target) {
        is OpenTarget.Tab -> openTab(target.id)
        is OpenTarget.Native -> navigate(target.route)
        is OpenTarget.Web -> navigate(Routes.web(target.path, title))
    }
}

/** open any web view id ('opps:intern', 'gpa', 'feed:3f2a') the way [Opener] decides */
fun NavController.openView(view: String, title: String = "") = open(Opener.target(view), title)

fun NavController.openModule(m: Nav.NavModule, title: String) = open(Opener.targetOf(m), title)

internal fun webRoute(path: String, title: String) = "web?p=" + urlEncode(path) + "&t=" + urlEncode(title)
