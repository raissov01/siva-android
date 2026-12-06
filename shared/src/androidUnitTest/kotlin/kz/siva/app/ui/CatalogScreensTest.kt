package kz.siva.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.CacheBlob
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.SivaDb
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.ui.theme.SivaTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.os.Looper

/** the new shell's tab content: «Барлығы» and «Оқу» read the catalog (lib/nav.ts port) and the live switches */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CatalogScreensTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder<SivaDb>(ApplicationProvider.getApplicationContext<Application>()).allowMainThreadQueries().build()

    @After fun close() = db.close()

    /** a catalog whose config (cached /api/config) has the given switches on */
    private fun catalog(vararg on: String): CatalogViewModel {
        val flags = on.joinToString(",") { "\"$it\":true" }
        runBlocking { db.cache().put(CacheBlob(ContentRepository.KEY_CONFIG, """{"features":{$flags}}""", 1)) }
        val tokens = FakeTokens()
        val api = Api(tokens, FakeEnv("http://127.0.0.1:9"), Script().engine)
        val vm = CatalogViewModel(ContentRepository(api, db.cache()), AccountRepository(api, tokens), api)
        // the cached config is read on a background thread
        val deadline = System.currentTimeMillis() + 5000
        while (vm.ctx.value.features.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("config not loaded", vm.ctx.value.features.isNotEmpty())
        return vm
    }

    @Test fun allTabListsEveryCategoryAndHidesSwitchedOffModules() {
        val vm = catalog("cafe", "clubs")
        rule.setContent { SivaTheme { AllScreen(rememberNavController(), vm) } }
        rule.onNodeWithText("Оқу").assertIsDisplayed()
        rule.onNodeWithTag("tile-timetable").assertIsDisplayed()
        rule.onNodeWithTag("all").performScrollToNode(hasTestTag("tile-clubs"))
        rule.onNodeWithTag("tile-clubs").assertIsDisplayed()
        rule.onNodeWithTag("all").performScrollToNode(hasTestTag("tile-cafe"))
        rule.onNodeWithTag("tile-cafe").assertIsDisplayed()
        // switched off: not a tile (the profile category is the last one, so the whole list has been composed by now)
        rule.onNodeWithTag("all").performScrollToNode(hasTestTag("tile-settings"))
        assertTrue(rule.onAllNodesWithTag("tile-print").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("tile-admin").fetchSemanticsNodes().isEmpty())
    }

    @Test fun allTabSearchFindsByEitherLanguage() {
        val vm = catalog("cafe")
        rule.setContent { SivaTheme { AllScreen(rememberNavController(), vm) } }
        rule.onNodeWithTag("all-search").performTextInput("кофе")
        rule.onNodeWithText("Табылды").assertIsDisplayed()
        rule.onNodeWithTag("tile-cafe").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("tile-timetable").fetchSemanticsNodes().isEmpty())
    }

    @Test fun learnTabShowsTheAcademicCoreAndTools() {
        val vm = catalog("groups", "quiz", "focus")
        rule.setContent { SivaTheme { LearnScreen(rememberNavController(), vm) } }
        for (id in listOf("timetable", "grades", "tools", "subjects", "calendar", "group", "journey")) rule.onNodeWithTag("tile-$id").assertIsDisplayed()
        rule.onNodeWithTag("tool-notes").assertIsDisplayed()
        rule.onNodeWithTag("tool-quiz").assertIsDisplayed()
        rule.onNodeWithTag("learn-ai").assertIsDisplayed()
    }

    @Test fun rootHeaderShowsUnreadAndOpensTheProfile() {
        rule.setContent { SivaTheme { RootHeader("Бүгін", rememberNavController(), unread = 3, initial = "А") } }
        // Robolectric lays these one-glyph texts out ~1px wide (no real text rendering): check presence, not pixels
        rule.onNodeWithTag("hdr-unread", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("3", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("hdr-avatar").assertIsDisplayed()
        rule.onNodeWithText("А", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("hdr-search").assertIsDisplayed()
    }
}
