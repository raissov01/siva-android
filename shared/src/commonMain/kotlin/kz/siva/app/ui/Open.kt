package kz.siva.app.ui

import androidx.navigation.NavController
import kz.siva.app.logic.Nav
import kz.siva.app.logic.NavSections
import kz.siva.app.logic.WebRoutes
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
    /** sub-tabs of the native «Бөлімдер» screen (logic/Sections.kt), per its section */
    private val NATIVE_TABS = mapOf(
        "jobs" to listOf("parttime", "youth", "fulltime"),
        "intern" to listOf("company", "mobility", "wat", "exchange", "grants"),
        "events" to listOf("all", "contests", "hackathons", "conf"),
    )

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
        fun section(s: String, tab: String?) = native(Routes.sections(s, tab?.takeIf { it in NATIVE_TABS[s].orEmpty() } ?: ""))
        return when {
            n in Nav.TAB_IDS && prm.isEmpty() && q.isEmpty() -> OpenTarget.Tab(n)
            n == "opps" -> when (prm.ifEmpty { "jobs" }) {
                "jobs" -> section("jobs", t)
                "intern" -> section("intern", t)
                // the app still files grants, mobility and exchanges as tabs of «Тағылымдама»
                "grants" -> section("intern", t ?: "grants")
                "events" -> if (t == "clubs") native(Routes.CLUBS) else section("events", t)
                "courses" -> native(Routes.sections("courses"))
                else -> web
            }
            n == "bonus" -> if (t == "free") web else native(Routes.sections("deals"))
            (n == "job" || n == "opp" || n == "event") && prm.isNotEmpty() -> native(Routes.detail("$n:$prm"))
            // the GPA calculator is a tab of the site's grades page ('gpa' is its old address)
            n == "grades" && prm.isEmpty() && t == "gpa" -> native(Routes.GPA)
            q.isNotEmpty() -> web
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
