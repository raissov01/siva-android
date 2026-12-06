package kz.siva.app.net

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.data.AccountRepository
import kz.siva.app.platform.WebCookies

/** a scripted server: each request gets the next answer; requests are recorded */
class Script {
    val requests = mutableListOf<HttpRequestData>()
    private val answers = ArrayDeque<MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>()
    fun answer(status: Int = 200, body: String = "{}", vararg headers: Pair<String, String>) {
        answers.addLast { respond(body, HttpStatusCode.fromValue(status), headersOf(*headers.map { it.first to listOf(it.second) }.toTypedArray())) }
    }
    fun fail() { answers.addLast { throw RuntimeException("no network") } }
    val engine = MockEngine { req -> requests += req; val a = answers.removeFirstOrNull() ?: error("no answer queued"); a(req) }
}

fun HttpRequestData.text(): String = (body as? TextContent)?.text ?: ""

class ApiTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val tokens = FakeTokens()
    private val api = Api(tokens, FakeEnv(base, "ru"), script.engine)

    @Test fun loginStoresCookieAndSendsItBackWithOrigin() = runTest {
        script.answer(body = """{"user":{"id":7,"email":"a@b.kz","role":"student"},"needsConsent":true}""",
            headers = arrayOf(HttpHeaders.SetCookie to "sh_session=abc.def; Path=/; Max-Age=7776000; HttpOnly; Secure; SameSite=Lax"))
        script.answer(body = """{"user":{"id":7},"needsConsent":false,"inboxUnread":3}""")
        val acc = AccountRepository(api, tokens)
        assertTrue(acc.login("a@b.kz", "secret123").needsConsent)
        assertEquals("abc.def", tokens.get())
        val login = script.requests[0]
        assertEquals(base, login.headers["Origin"])
        assertEquals("ru", login.headers["Accept-Language"])
        assertNull(login.headers["Cookie"])
        assertTrue(login.text().contains("\"email\":\"a@b.kz\""))
        assertEquals(3, acc.refreshMe().inboxUnread)
        val me = script.requests[1]
        assertEquals("sh_session=abc.def", me.headers["Cookie"])
        assertNull(me.headers["Origin"], "GET carries no Origin")
    }

    @Test fun slidingRefreshReplacesTokenAndExpiryClearsIt() = runTest {
        tokens.set("old")
        script.answer(headers = arrayOf(HttpHeaders.SetCookie to "sh_session=new; Path=/; Max-Age=100"))
        api.get("/api/me"); assertEquals("new", tokens.get())
        script.answer(headers = arrayOf(HttpHeaders.SetCookie to "sh_session=; Path=/; Max-Age=0"))
        api.post("/api/auth/logout"); assertNull(tokens.get())
    }

    @Test fun errorsCarryServerCodeAndMessage() = runTest {
        script.answer(403, """{"error":{"code":"email_not_verified","message":"Подтвердите адрес"}}""")
        try { api.post("/api/auth/email/login", buildJsonObject { put("email", "x@y.kz") }); fail() } catch (e: ApiException) {
            assertEquals(403, e.status); assertEquals("email_not_verified", e.code); assertEquals("Подтвердите адрес", e.message)
        }
    }

    /** signing out clears the web views' sh_session too, also when the logout call cannot reach the server */
    @Test fun logoutClearsTheWebCookieEvenOffline() = runTest {
        val cleared = mutableListOf<String>()
        val acc = AccountRepository(api, tokens, object : WebCookies { override fun clearSession(origin: String) { cleared += origin } })
        tokens.set("t")
        script.fail()
        acc.logout()
        assertNull(tokens.get())
        assertEquals(listOf(base), cleared)
        tokens.set("t2")
        script.answer(500)
        acc.logout()
        assertNull(tokens.get())
        assertEquals(2, cleared.size)
    }

    @Test fun unauthorizedDropsTheSession() = runTest {
        tokens.set("t")
        script.answer(401, """{"error":{"code":"unauthorized","message":"m"}}""")
        try { api.get("/api/me/inbox"); fail() } catch (e: ApiException) { assertTrue(e.unauthorized) }
        assertNull(tokens.get())
    }

    /** a 401 that is not the backend's «no session» (wrong password, wrong Platonus password, a proxy) keeps the session */
    @Test fun otherUnauthorizedAnswersKeepTheSession() = runTest {
        tokens.set("t")
        for ((code, path) in listOf("invalid_credentials" to "/api/auth/email/login", "platonus_invalid" to "/api/auth/platonus/connect",
            "telegram_expired" to "/api/auth/telegram", "bad_token" to "/api/quiz/live")) {
            script.answer(401, """{"error":{"code":"$code","message":"m"}}""")
            try { api.post(path); fail() } catch (e: ApiException) { assertEquals(401, e.status); assertEquals(code, e.code); assertTrue(!e.unauthorized) }
            assertEquals("t", tokens.get(), code)
        }
        script.answer(401, "<html>401 Authorization Required</html>")
        try { api.get("/api/me/inbox"); fail() } catch (e: ApiException) { assertEquals("http_401", e.code); assertTrue(!e.unauthorized) }
        assertEquals("t", tokens.get())
    }

    @Test fun nonJsonErrorFallsBack() = runTest {
        script.answer(502, "<html>bad gateway</html>")
        try { api.get("/api/content"); fail() } catch (e: ApiException) { assertEquals("http_502", e.code); assertTrue(e.message.contains("502")) }
    }

    @Test fun offlineIsStatusZero() = runTest {
        script.fail()
        try { api.get("/api/content"); fail() } catch (e: ApiException) { assertTrue(e.offline) }
    }

    /** a request sent with A whose answer comes after the user switched to B: A's refreshed cookie must not switch back */
    @Test fun staleRefreshedCookieDoesNotSwitchTheAccountBack() = runTest {
        val t = FakeTokens("A")
        val a = Api(t, FakeEnv(base, "ru"), io.ktor.client.engine.mock.MockEngine {
            t.set("B")
            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.SetCookie, "sh_session=A2; Path=/; Max-Age=7776000"))
        })
        a.get("/api/me")
        assertEquals("B", t.get())
    }

    @Test fun staleUnauthorizedDoesNotSignTheNewAccountOut() = runTest {
        val t = FakeTokens("A")
        val a = Api(t, FakeEnv(base, "ru"), io.ktor.client.engine.mock.MockEngine {
            t.set("B")
            respond("""{"error":{"code":"unauthorized","message":"m"}}""", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.ContentType, "application/json"))
        })
        try { a.get("/api/me/inbox"); fail() } catch (e: ApiException) { assertTrue(e.unauthorized) }
        assertEquals("B", t.get())
    }
}
