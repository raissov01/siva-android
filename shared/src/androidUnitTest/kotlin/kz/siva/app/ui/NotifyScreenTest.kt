package kz.siva.app.ui

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.compose.rememberNavController
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.logic.Notify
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Settings → «Хабарламалар» on a fake API: loads the prefs, a switch is a PUT of that field alone, a refusal puts it back */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NotifyScreenTest {
    @get:Rule val rule = createComposeRule()
    private val script = Script()
    private val prefs = """{"prefs":{"categories":{"deadlines":true,"digest":false},"quietHours":{"enabled":false,"start":"22:00","end":"08:00"},"dailyCap":3,"locked":[]}}"""

    /** the view model works on the main looper; Robolectric's paused looper only runs it when told to */
    private fun settle(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            rule.waitForIdle()
            if (cond()) return
            Thread.sleep(25)
        }
        throw AssertionError("condition not met in 20 s")
    }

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

    @Test fun loadsThePrefsAndShowsASwitchPerCategory() {
        script.answer(200, prefs)
        val v = vm(true)
        rule.setContent { SivaTheme { NotifyScreen(rememberNavController(), v) } }
        settle { v.prefs.value != null }
        rule.waitForIdle()
        rule.onNodeWithTag("notify-deadlines").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("notify-quiet").performScrollTo().assertIsDisplayed()
        assertEquals("/api/me/notifications", script.requests.single().url.encodedPath)
    }

    @Test fun aChangePutsOnlyItsFieldAndAFailurePutsTheOldValueBack() {
        script.answer(200, prefs)
        val v = vm(true)
        rule.setContent { SivaTheme { NotifyScreen(rememberNavController(), v) } }
        settle { v.prefs.value != null }
        rule.waitForIdle()
        script.answer(200, prefs.replace("\"digest\":false", "\"digest\":true"))
        rule.runOnUiThread { v.save(Notify.category("digest", true), Notify.withCategory(v.prefs.value!!, "digest", true)) }
        settle { script.requests.size == 2 && !v.saving.value }
        assertEquals("""{"categories":{"digest":true}}""", script.requests[1].text())
        assertEquals(true, v.prefs.value?.categories?.get("digest"))
        // a refused change is shown and the old value comes back
        script.answer(400, """{"error":{"code":"x","message":"no"}}""")
        rule.runOnUiThread { v.save(Notify.category("events", true), Notify.withCategory(v.prefs.value!!, "events", true)) }
        settle { script.requests.size == 3 && !v.saving.value }
        assertEquals("no", v.error.value)
        assertEquals(false, v.prefs.value?.categories?.get("events") ?: false)
        rule.waitForIdle()
        rule.onNodeWithTag("notify-error").performScrollTo().assertIsDisplayed()
    }
}
