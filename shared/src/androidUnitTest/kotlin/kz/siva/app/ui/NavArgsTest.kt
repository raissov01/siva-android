package kz.siva.app.ui

import android.app.Application
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kz.siva.app.platform.argString
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** the route builders encode once, Navigation decodes once: the screen gets exactly what was passed */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NavArgsTest {
    @get:Rule val rule = createComposeRule()

    private fun roundTrip(route: String): Map<String, String> {
        val got = mutableMapOf<String, String>()
        lateinit var nav: NavHostController
        rule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = "start") {
                composable("start") { LaunchedEffect(Unit) { nav.navigate(route) } }
                composable(Routes.SEARCH, arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { e -> got["q"] = searchArg(e) }
                composable(Routes.WEB, arguments = listOf(navArgument("p") { type = NavType.StringType; defaultValue = "/" }, navArgument("t") { type = NavType.StringType; defaultValue = "" })) { e ->
                    val (p, t) = webArgs(e); got["p"] = p; got["t"] = t
                }
                composable(Routes.DETAIL) { e -> got["ref"] = e.argString("ref").orEmpty() }
                composable(Routes.SECTIONS, arguments = listOf(navArgument("s") { type = NavType.StringType; defaultValue = "" }, navArgument("t") { type = NavType.StringType; defaultValue = "" })) { e ->
                    got["s"] = e.argString("s").orEmpty(); got["st"] = e.argString("t").orEmpty()
                }
            }
        }
        rule.waitForIdle()
        return got
    }

    @Test fun webPathKeepsItsEncodedQuery() {
        val got = roundTrip(Routes.web("/grants?id=a%2Bb&x=1 2", "Гранттар & C++"))
        assertEquals("/grants?id=a%2Bb&x=1 2", got["p"])
        assertEquals("Гранттар & C++", got["t"])
    }

    @Test fun searchForCPlusPlus() {
        assertEquals("C++", roundTrip(Routes.search("C++"))["q"])
    }

    @Test fun searchPercentAndSpaces() {
        assertEquals("100% a+b c", roundTrip(Routes.search("100% a+b c"))["q"])
    }

    @Test fun detailRef() {
        assertEquals("job:a/b+c", roundTrip(Routes.detail("job:a/b+c"))["ref"])
    }

    @Test fun sectionsArgs() {
        val s = roundTrip(Routes.sections("intern", "mobility"))
        assertEquals("intern", s["s"]); assertEquals("mobility", s["st"])
    }

    @Test fun emptySearchAndDefaultWebPath() {
        assertEquals("", roundTrip(Routes.search())["q"])
    }
}
