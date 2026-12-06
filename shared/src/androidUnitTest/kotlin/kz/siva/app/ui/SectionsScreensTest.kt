package kz.siva.app.ui

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.CacheBlob
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.SivaDb
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.testPrefs
import kz.siva.app.ui.screens.DetailScreen
import kz.siva.app.ui.screens.DetailViewModel
import kz.siva.app.ui.screens.HubScreen
import kz.siva.app.ui.screens.SectionsScreen
import kz.siva.app.ui.screens.SectionsViewModel
import kz.siva.app.ui.theme.SivaTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** the native sections (search.tsx) and the opportunity page (detail.tsx) on a fake feed and a fake API */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SectionsScreensTest {
    @get:Rule val rule = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder<SivaDb>(ApplicationProvider.getApplicationContext<Application>()).allowMainThreadQueries().build()
    private val script = Script()
    private val tokens = FakeTokens()
    private val api = Api(tokens, FakeEnv("http://127.0.0.1:9"), script.engine)

    // let the feed's background refresh finish before the database goes away
    @After fun close() { Thread.sleep(300); shadowOf(Looper.getMainLooper()).idle(); runCatching { db.close() } }

    private fun opp(id: String, type: String, title: String, subtype: String? = null, req: String = "{}", spec: String = "[\"all\"]") =
        "{\"id\":\"$id\",\"type\":\"$type\",\"title\":{\"kk\":\"$title\",\"ru\":\"$title\"},\"org\":{\"kk\":\"Фонд\",\"ru\":\"Фонд\"}," +
            "\"desc\":{\"kk\":\"Сипаттама\",\"ru\":\"Описание\"},\"req\":$req,\"spec\":$spec,\"deadline\":\"2099-01-01\"" +
            (if (subtype != null) ",\"subtype\":\"$subtype\"" else "") + "}"

    private fun repo(opps: List<String>, jobs: List<String> = emptyList(), config: String = """{"features":{"clubs":true}}"""): ContentRepository {
        val body = """{"opportunities":[${opps.joinToString(",")}],"jobs":[${jobs.joinToString(",")}],"discounts":[],"events":[],"source":"api"}"""
        runBlocking {
            db.cache().put(CacheBlob(ContentRepository.KEY, body, 1))
            db.cache().put(CacheBlob(ContentRepository.KEY_CONFIG, config, 1))
        }
        val r = ContentRepository(api, db.cache())
        val deadline = System.currentTimeMillis() + 5000
        while ((r.content.value.source == "loading" || r.config.value.features.isEmpty()) && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("feed not loaded", r.content.value.source != "loading")
        return r
    }

    private fun sections(r: ContentRepository) = SectionsViewModel(r, LocalRepository(db), testPrefs())

    @Test fun grantsIsASectionOfItsOwnAndEmptySectionsAreNotOffered() {
        val r = repo(listOf(opp("g1", "grant", "Грант А"), opp("m1", "mobility", "Ұтқырлық Б"), opp("c1", "company", "Компания В")))
        val vm = sections(r)
        rule.setContent { SivaTheme { SectionsScreen(rememberNavController(), "grants", "", vm) } }
        rule.onNodeWithTag("sec-grants").assertIsDisplayed()
        rule.onNodeWithTag("sec-intern").assertIsDisplayed()
        // no jobs, no events, no deals in this feed: those sections are not in the switcher
        assertTrue(rule.onAllNodesWithTag("sec-jobs").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("sec-deals").fetchSemanticsNodes().isEmpty())
        // the grants tab lists the grant only, not the mobility programme or the company internship
        rule.onNodeWithTag("row-opp:g1").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("row-opp:m1").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag("row-opp:c1").fetchSemanticsNodes().isEmpty())
        // the empty «Алмасу» tab is not offered, the mobility tab is
        rule.onNodeWithTag("tab-mobility").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("tab-exchange").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("tab-mobility").performClick()
        rule.onNodeWithTag("row-opp:m1").assertIsDisplayed()
    }

    @Test fun movedInternshipTabOpensInGrants() {
        val r = repo(listOf(opp("m1", "mobility", "Ұтқырлық Б"), opp("g1", "grant", "Грант А")))
        val vm = sections(r)
        rule.setContent { SivaTheme { SectionsScreen(rememberNavController(), "intern", "mobility", vm) } }
        rule.onNodeWithTag("row-opp:m1").assertIsDisplayed()
    }

    @Test fun searchFilterAndTheClubsPanel() {
        val r = repo(listOf(opp("a", "grant", "Алтын грант"), opp("b", "grant", "Күміс грант")))
        val vm = sections(r)
        rule.setContent { SivaTheme { SectionsScreen(rememberNavController(), "grants", "", vm) } }
        rule.onNodeWithTag("count").assertIsDisplayed()
        rule.onNodeWithTag("sq").performTextInput("күміс")
        rule.onNodeWithTag("row-opp:b").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag("row-opp:a").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("sq").performTextInput(" жоқ")
        assertTrue(rule.onAllNodesWithTag("row-opp:b").fetchSemanticsNodes().isEmpty())
    }

    @Test fun eventsClubsTabShowsAPanelNotAList() {
        val r = repo(listOf(opp("h", "grant", "Хакатон 1", subtype = "hackathon")), config = """{"features":{"clubs":true}}""")
        val vm = sections(r)
        rule.setContent { SivaTheme { SectionsScreen(rememberNavController(), "events", "clubs", vm) } }
        rule.onNodeWithTag("panel").assertIsDisplayed()
    }

    @Test fun categoryListPageShowsTheModulesOfTheCategory() {
        val tokensLocal = FakeTokens()
        val apiLocal = Api(tokensLocal, FakeEnv("http://127.0.0.1:9"), Script().engine)
        val r = repo(listOf(opp("g1", "grant", "Грант А")))
        val catalog = CatalogViewModel(r, AccountRepository(apiLocal, tokensLocal), apiLocal)
        rule.setContent { SivaTheme { HubScreen(rememberNavController(), "opportunities", catalog) } }
        rule.onNodeWithTag("hub-opportunities").assertIsDisplayed()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("hub-row-grants").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("hub-row-grants").assertIsDisplayed()
        rule.onNodeWithTag("hub-opportunities").performScrollToNode(hasTestTag("hub-search"))
        rule.onNodeWithTag("hub-search").assertExists()
    }

    @Test fun reminderIsOffUntilTheStudentTurnsItOn() {
        val r = repo(listOf(opp("o1", "grant", "Грант А")))
        val prefs = testPrefs()
        val vm = DetailViewModel(r, LocalRepository(db), prefs, api, AccountRepository(api, tokens))
        rule.setContent { SivaTheme { DetailScreen(rememberNavController(), "opp:o1", vm) } }
        // opening the page changes nothing and sends nothing
        assertTrue(prefs.reminded.value.isEmpty())
        assertTrue(script.requests.isEmpty())
        rule.onNodeWithTag("remind").performScrollTo().performClick()
        rule.waitUntil(5000) { prefs.reminded.value.isNotEmpty() }
        assertEquals(setOf("o1"), prefs.reminded.value)
        // signed out: kept on the device only, no write to the server
        assertTrue(script.requests.isEmpty())
        rule.onNodeWithTag("remind").performScrollTo().performClick()
        rule.waitUntil(5000) { prefs.reminded.value.isEmpty() }
    }

    @Test fun opportunityPageShowsTheMatchCheckAndTheTrustBlock() {
        val r = repo(listOf(opp("o1", "grant", "Грант А", req = "{\"course\":2}", spec = "[\"it\"]")))
        val vm = DetailViewModel(r, LocalRepository(db), testPrefs(), api, AccountRepository(api, tokens))
        rule.setContent { SivaTheme { DetailScreen(rememberNavController(), "opp:o1", vm) } }
        rule.onNodeWithTag("match-run").performScrollTo().performClick()
        rule.onNodeWithTag("match-card").assertExists()
        rule.onNodeWithTag("trust").assertExists()
    }
}
