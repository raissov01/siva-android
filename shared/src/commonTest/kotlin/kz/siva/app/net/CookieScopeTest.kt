package kz.siva.app.net

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kz.siva.app.feature.quiz.QuizNet
import kz.siva.app.feature.social.SocialImageLoader
import kz.siva.app.ui.web.WebLinks

/** the session cookie goes to the API's own origin only, whatever URL server content carries */
class CookieScopeTest {
    private val base = "https://studenthub.studywithraissov.com"

    @Test fun ownMediaUrlIsOnlyTheApiOriginUnderThePrefix() {
        val pre = "/api/quiz/media/"
        assertEquals("$base/api/quiz/media/ab.jpg", WebLinks.ownMediaUrl("/api/quiz/media/ab.jpg", base, pre))
        assertEquals("$base/api/quiz/media/ab.jpg", WebLinks.ownMediaUrl("$base/api/quiz/media/ab.jpg", base, pre))
        for (u in listOf("https://evil.tld/api/quiz/media/ab.jpg", "//evil.tld/api/quiz/media/a.jpg", "/\\evil.tld/a",
            "http://studenthub.studywithraissov.com/api/quiz/media/a.jpg", "$base:8443/api/quiz/media/a.jpg",
            "https://$base@evil.tld/api/quiz/media/a.jpg".replace("https://https://", "https://"),
            "/api/auth/google/start", "/api/quiz/media/", "/api/quiz/media/../../auth/google/start",
            "/api/quiz/media/%2e%2e/x", "/api/quiz/media/a\\b", "@evil.tld/api/quiz/media/a.jpg", "javascript:alert(1)", ""))
            assertNull(WebLinks.ownMediaUrl(u, base, pre), u)
    }

    @Test fun apiPathsOnly() {
        assertTrue(Api.isApiPath("/api/me"))
        assertFalse(Api.isApiPath("@evil.tld/x"))
        assertFalse(Api.isApiPath("//evil.tld/x"))
        assertFalse(Api.isApiPath("/\\evil.tld"))
        assertFalse(Api.isApiPath("https://evil.tld/api/me"))
    }

    @Test fun apiRefusesAPathThatIsNotOneWithoutARequest() = runTest {
        val script = Script()
        val api = Api(FakeTokens("tok"), FakeEnv(base), script.engine)
        val e = runCatching { api.get("@evil.tld/x") }.exceptionOrNull()
        assertEquals("bad_path", (e as ApiException).code)
        assertTrue(script.requests.isEmpty())
    }

    @Test fun quizMediaOfAnotherHostIsNotFetched() = runTest { withContext(Dispatchers.Default) {
        val hosts = mutableListOf<String>()
        val cookies = mutableListOf<String?>()
        val engine = MockEngine { req -> hosts += req.url.host; cookies += req.headers[HttpHeaders.Cookie]; respond(byteArrayOf(1, 2), HttpStatusCode.OK) }
        val net = QuizNet(engine, FakeTokens("tok"), FakeEnv(base))
        assertNull(net.bytes("https://evil.tld/x.jpg"))
        assertNull(net.bytes("/api/auth/google/start"))
        assertTrue(hosts.isEmpty(), "nothing was requested")
        assertEquals(2, net.bytes("/api/quiz/media/ab.jpg")?.size)
        assertEquals(listOf("studenthub.studywithraissov.com"), hosts)
        assertEquals(listOf<String?>("sh_session=tok"), cookies)
    } }

    @Test fun socialImagesNeverFollowARedirect() = runTest {
        val urls = mutableListOf<String>()
        val engine = MockEngine { req ->
            urls += req.url.toString()
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.tld/steal"))
        }
        val loader = SocialImageLoader(FakeEnv(base), FakeTokens("tok"), engine)
        assertNull(loader.load("/api/social/images/a.jpg"))
        assertEquals(listOf("$base/api/social/images/a.jpg"), urls, "the redirect was not followed")
        assertNull(loader.load("/api/auth/google/start"))
        assertNull(loader.load("https://evil.tld/api/social/images/a.jpg"))
        assertEquals(1, urls.size)
    }
}
