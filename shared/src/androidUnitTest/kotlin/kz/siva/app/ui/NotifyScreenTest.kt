package kz.siva.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.rememberNavController
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text
import kz.siva.app.ui.screens.NotifyScreen
import kz.siva.app.ui.screens.NotifyViewModel
import kz.siva.app.ui.theme.SivaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings → «Хабарламалар» on a fake API: loads the prefs, a switch is a PUT of that field alone, a refusal puts it back */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NotifyScreenTest {
    @get:Rule val rule = createComposeRule()
    private val script = Script()
    private val prefs = """{"prefs":{"categories":{"deadlines":true,"digest":false},"quietHours":{"enabled":false,"start":"22:00","end":"08:00"},"dailyCap":3,"locked":[]}}"""

    private fun vm(signedIn: Boolean): NotifyViewModel {
        val tokens = FakeTokens(if (signedIn) "tok" else null)
        return NotifyViewModel(AccountRepository(Api(tokens, FakeEnv("http://127.0.0.1:8080"), script.engine), tokens))
    }

    @Test fun signedOutAsksToSignInAndSendsNothing() {
        val v = vm(false)
        rule.setContent { SivaTheme { NotifyScreen(rememberNavController(), v) } }
        rule.onNodeWithTag("notify-signin").assertIsDisplayed()
        assertTrue(script.requests.isEmpty())
    }

    @Test fun aSwitchPutsOnlyItsFieldAndAFailurePutsTheOldValueBack() {
        script.answer(200, prefs)
        val v = vm(true)
        rule.setContent { SivaTheme { NotifyScreen(rememberNavController(), v) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("notify-digest").fetchSemanticsNodes().isNotEmpty() }
        script.answer(200, prefs.replace("\"digest\":false", "\"digest\":true"))
        rule.onNodeWithTag("notify-digest").performScrollTo().performClick()
        rule.waitUntil(5000) { v.prefs.value?.categories?.get("digest") == true && !v.saving.value }
        assertEquals("""{"categories":{"digest":true}}""", script.requests[1].text())
        // a refused change is shown and the switch goes back
        script.answer(400, """{"error":{"code":"x","message":"no"}}""")
        rule.waitForIdle()
        rule.onNodeWithTag("notify-events").performScrollTo().performClick()
        rule.waitUntil(5000) { script.requests.size == 3 }
        rule.waitUntil(5000) { v.error.value != null }
        assertEquals(false, v.prefs.value?.categories?.get("events") ?: false)
        rule.onNodeWithTag("notify-error").performScrollTo().assertIsDisplayed()
    }
}
