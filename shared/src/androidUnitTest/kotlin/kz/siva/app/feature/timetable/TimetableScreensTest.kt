package kz.siva.app.feature.timetable

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.ApiJson
import kz.siva.app.ui.theme.SivaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TimetableScreensTest {
    @get:Rule val rule = createComposeRule()

    private fun vmFor(user: FakeUser, answer: (Script) -> Unit): OfficialTimetableViewModel {
        val script = Script().also(answer)
        val api = TimetableApi(Api(FakeTokens("tok"), FakeEnv("http://127.0.0.1:9"), script.engine))
        return OfficialTimetableViewModel(TimetableRepository(api, user, MapSettings(), { 1L }), api)
    }

    @Test fun officialScreenShowsTheFollowedGroup() {
        val vm = vmFor(FakeUser()) { it.answer(body = TtFixtures.MINE) }
        rule.setContent { SivaTheme { OfficialTimetableScreen(onBack = {}, onOpenWeb = {}, vm = vm) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTagCount("official-code") > 0 }
        rule.onNodeWithTag("official-code").assertIsDisplayed()
        rule.onNodeWithText("Ресми кесте · жаңартылды 20.11 · Platonus тобыңыз бойынша").assertIsDisplayed()
    }

    @Test fun officialScreenAsksGuestsToSignIn() {
        var signIn = false
        val vm = vmFor(FakeUser(id = null)) { }
        rule.setContent { SivaTheme { OfficialTimetableScreen(onBack = {}, onOpenWeb = {}, onSignIn = { signIn = true }, vm = vm) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTagCount("official-tt") > 0 && rule.onAllNodesWithTextCount("Кіру") > 0 }
        rule.onNodeWithText("Кіру").performClick()
        org.junit.Assert.assertTrue(signIn)
    }

    @Test fun officialScreenWithoutDataOffersARetry() {
        val vm = vmFor(FakeUser()) { it.fail() }
        rule.setContent { SivaTheme { OfficialTimetableScreen(onBack = {}, onOpenWeb = {}, vm = vm) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Қайта жүктеу") > 0 }
        rule.onNodeWithText("Ресми кесте қазір қолжетімсіз").assertIsDisplayed()
    }

    @Test fun myGroupScreenOpensTheOnlyGroupWithItsParity() {
        val script = Script().also { it.answer(body = TtFixtures.MINE) }
        val api = TimetableApi(Api(FakeTokens("tok"), FakeEnv("http://127.0.0.1:9"), script.engine))
        val vm = MyGroupViewModel(TimetableRepository(api, FakeUser(), MapSettings(), { 1L }), api)
        rule.setContent { SivaTheme { MyGroupScreen(onBack = {}, onOpenWeb = {}, vm = vm) } }
        rule.waitUntil(5000) { rule.onAllNodesWithTagCount("group-parity") > 0 }
        rule.onNodeWithTag("group-parity").assertIsDisplayed()
    }

    @Test fun weekViewTagsTheUnchosenSubgroupsAndListsTheWholeWeek() {
        val mine = ApiJson.decodeFromString(Mine.serializer(), TtFixtures.MINE)
        val official = TtLogic.officialEntries(mine)
        rule.setContent {
            SivaTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { WeekView(official, emptyList(), null, LocalDate(2026, 12, 7)) }
            }
        }
        rule.onNodeWithText("Философия").assertIsDisplayed()                       // Monday is picked: today
        rule.onNodeWithText("Барлығы").performClick()
        rule.onNodeWithText("Python тілінде программалау (А)").assertIsDisplayed()
        rule.onNodeWithText("Python тілінде программалау (Б)").assertIsDisplayed()
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String): Int =
    onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
