package kz.siva.app.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.net.testPrefs
import kz.siva.app.net.Script
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.InboxRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.SivaDb
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.ui.screens.InboxScreen
import kz.siva.app.ui.screens.InboxViewModel
import kz.siva.app.ui.screens.OnboardingScreen
import kz.siva.app.ui.screens.OnboardingViewModel
import kz.siva.app.ui.screens.SignInScreen
import kz.siva.app.ui.screens.SignInViewModel
import kz.siva.app.ui.screens.TimetableScreen
import kz.siva.app.ui.screens.TimetableViewModel
import kz.siva.app.ui.theme.SivaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun onboardingCanBeSkipped() {
        val settings = testPrefs()
        var done = false
        rule.setContent { SivaTheme { OnboardingScreen(onDone = { done = true }, vm = OnboardingViewModel(settings)) } }
        rule.onNodeWithText("Студентке керектің бәрі бір жерде").assertIsDisplayed()
        rule.onNodeWithText("Русский").performScrollTo().performClick()
        rule.onNodeWithTag("onb-next").performClick()
        rule.onNodeWithTag("onb-skip").performClick()
        assertTrue(done)
        assertTrue(settings.value.onboarded)
        assertEquals(Lang.RU, settings.value.lang)
        assertEquals("", settings.value.spec)
    }

    @Test fun signInShowsLocalValidation() {
        val tokens = FakeTokens()
        val vm = SignInViewModel(AccountRepository(Api(tokens, FakeEnv("http://127.0.0.1:9"), Script().engine), tokens), testPrefs())
        rule.setContent { SivaTheme { SignInScreen(rememberNavController(), vm) } }
        rule.onNodeWithTag("email").performTextInput("nope")
        rule.onNodeWithTag("submit").performClick()
        rule.onNodeWithText("Email адресі дұрыс емес.").assertIsDisplayed()
    }

    @Test fun inboxSignedOutAsksToSignIn() {
        val tokens = FakeTokens()
        val api = Api(tokens, FakeEnv("http://127.0.0.1:9"), Script().engine)
        val vm = InboxViewModel(InboxRepository(api), AccountRepository(api, tokens), testPrefs())
        rule.setContent { SivaTheme { CompositionLocalProvider(LocalLang provides Lang.EN) { InboxScreen(rememberNavController(), vm) } } }
        rule.onNodeWithTag("inbox-signin").assertIsDisplayed()
        rule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    /** like the site's /timetable: the official and group timetables are entries above the week, only when switched on */
    @Test fun timetableShowsOfficialAndGroupEntriesOnlyWhenOn() {
        val db = Room.inMemoryDatabaseBuilder<SivaDb>(ctx).allowMainThreadQueries().build()
        val local = LocalRepository(db)
        var on by mutableStateOf(false)
        rule.setContent { SivaTheme { TimetableScreen(rememberNavController(), TimetableViewModel(local), officialOn = on, groupOn = on) } }
        rule.onNodeWithTag("tt-official").assertDoesNotExist()
        rule.onNodeWithTag("tt-group").assertDoesNotExist()
        on = true
        rule.onNodeWithTag("tt-official").assertIsDisplayed()
        rule.onNodeWithTag("tt-group").assertIsDisplayed()
        db.close()
    }

    @Test fun timetableAddsAClass() {
        val db = Room.inMemoryDatabaseBuilder<SivaDb>(ctx).allowMainThreadQueries().build()
        val local = LocalRepository(db)
        rule.setContent { SivaTheme { TimetableScreen(rememberNavController(), TimetableViewModel(local)) } }
        rule.onNodeWithTag("tt-add").performClick()
        rule.onNodeWithTag("tt-name").performTextInput("Жоғары математика")
        rule.onNodeWithTag("tt-start").performTextInput("0900")
        rule.onNodeWithTag("tt-save").performClick()
        rule.waitUntil(5000) { runBlocking { local.classCount() } == 1 }
        val e = runBlocking { local.timetable.first() }.single()
        assertEquals("09:00", e.t); assertEquals("09:50", e.end)
        db.close()
    }
}
