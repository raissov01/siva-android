package kz.siva.app.data

import com.russhwolf.settings.MapSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.platform.WebCookies
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.siva.app.platform.WebGate
import kz.siva.app.ui.web.WebHolder
import kz.siva.app.ui.web.WebViews
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A web page switches the account (signs A out and B in), and what follows: /api/me is asked again for B, the janitor
 * forgets A's data, and the clear of the site's data puts B's session back instead of signing B out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSwitchTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val tokens = FakeTokens("A")
    private val api = Api(tokens, FakeEnv(base), script.engine)
    private val acc = AccountRepository(api, tokens)
    private val kv = MapSettings()
    private val log = mutableListOf<String>()
    private val web = object : WebCookies {
        override fun clearSession(origin: String) { log += "session" }
        override fun clearAccount(origin: String, token: () -> String?, done: () -> Unit) { log += "clear"; log += "cookie:" + token(); done() }
    }
    private val gate = WebGate { run -> log += "views"; run { log += "done" } }
    private val janitor = SessionJanitor(tokens, acc.me, kv, { base }, web, listOf({ log += "caches" }), emptyList(), gate)

    /** waits (real time, up to 5 s) for work the MockEngine finishes on its own threads */
    private suspend fun until(cond: () -> Boolean) {
        repeat(1000) { if (cond()) return; kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { kotlinx.coroutines.delay(5) } }
        assertTrue(cond(), "timed out")
    }

    @Test fun anAccountSwitchInsideAWebPageReloadsTheAccountAndKeepsTheNewSession() = runTest(UnconfinedTestDispatcher()) {
        janitor.watch(backgroundScope)
        acc.followToken(backgroundScope)
        script.answer(body = """{"user":{"id":1}}""")
        acc.refreshMe()
        until { janitor.owner == 1L }
        assertTrue(log.isEmpty())
        // the page's sh_session is written back to the token store (WebSession.onToken); signedIn stays true
        script.answer(body = """{"user":{"id":2}}""")
        tokens.set("B")
        acc.me.first { it?.user?.id == 2L }
        until { janitor.owner == 2L }
        assertEquals("sh_session=B", script.requests.last().headers["Cookie"], "/api/me asked with the new token")
        // the views go first, then the clear, then B's session is put back as the site cookie
        assertEquals(listOf("caches", "views", "clear", "cookie:B", "done"), log)
        assertEquals("B", tokens.get(), "B stays signed in")
    }

    /** a restart with A's data on the device and B's token (switched in a page last time): the same clear, B kept */
    @Test fun aRestartAfterASwitchClearsAAndKeepsB() = runTest(UnconfinedTestDispatcher()) {
        kv.putLong(SessionJanitor.OWNER_KEY, 1)
        tokens.set("B")
        janitor.watch(backgroundScope)
        assertTrue(log.isEmpty(), "nothing is cleared before /api/me answers")
        script.answer(body = """{"user":{"id":2}}""")
        acc.refreshMe()
        until { janitor.owner == 2L }
        assertEquals(listOf("caches", "views", "clear", "cookie:B", "done"), log)
        assertEquals("B", tokens.get())
    }

    /** the token changed while /api/me was asked: that answer is not kept, the question is asked again with the new token */
    @Test fun anAnswerForAnOldTokenIsNotKept() = runTest {
        var n = 0
        val engine = MockEngine { _ ->
            n++
            if (n == 1) { tokens.set("B"); respond("""{"user":null}""", HttpStatusCode.OK) }
            else respond("""{"user":{"id":2}}""", HttpStatusCode.OK)
        }
        val a2 = AccountRepository(Api(tokens, FakeEnv(base), engine), tokens)
        assertEquals(2L, a2.refreshMe().user?.id)
        assertEquals(2L, a2.me.value?.user?.id)
        assertEquals("B", tokens.get(), "A's «no user» does not sign B out")
    }

    /** the official timetable asks whose data it holds: a known answer for another token does not count */
    @Test fun userIdIsTheCurrentTokensAccount() = runTest {
        script.answer(body = """{"user":{"id":1}}""")
        acc.refreshMe()
        assertEquals(1L, acc.userId())
        assertEquals(1, script.requests.size, "the known answer is used for the same token")
        tokens.set("B")
        script.answer(body = """{"user":{"id":2}}""")
        assertEquals(2L, acc.userId())
        tokens.set(null)
        assertNull(acc.userId())
    }

    /** WebViews: every kept view goes before the clear runs, and no view is built until it is done */
    // WebViews.clear arms a fallback on Dispatchers.Main, which a JVM unit test does not have
    @kotlin.test.BeforeTest fun mainOn() = kotlinx.coroutines.Dispatchers.setMain(UnconfinedTestDispatcher())
    @kotlin.test.AfterTest fun mainOff() = kotlinx.coroutines.Dispatchers.resetMain()

    @Test fun theWebViewsGoBeforeTheClearAndComeBackAfterIt() {
        val h = WebHolder()
        var released = false
        val st = h.stateFor("$base/quiz")
        h.view = "view"
        h.release = { released = true }
        val gen = h.generation
        var finish: (() -> Unit)? = null
        WebViews.clear { done ->
            assertTrue(released, "the view and its page are gone before the clear")
            assertTrue(WebViews.clearing)
            finish = done
        }
        assertTrue(WebViews.clearing, "still clearing: no view is built")
        assertTrue(h.generation != gen)
        assertTrue(h.stateFor("$base/quiz") !== st, "a fresh state, so a fresh view")
        // a page load meanwhile sees no cookie: not a sign-out
        val s2 = h.stateFor("$base/quiz").also { it.webToken = "B" }
        assertFalse(s2.cookieSeen(null))
        assertEquals("B", s2.webToken)
        finish!!()
        assertFalse(WebViews.clearing)
        assertTrue(s2.cookieSeen(null), "outside a clear a missing cookie is the page signing out")
    }
}
