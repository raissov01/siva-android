package kz.siva.app.feature.quiz

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kz.siva.app.net.Api
import kz.siva.app.net.ApiEnv
import kz.siva.app.net.TokenStore
import kz.siva.app.ui.web.WebLinks

/**
 * What the shared [Api] cannot do, because it returns text only and has no WebSocket plugin: question images
 * (bytes, with the session cookie, like the web's blob fetch in QuizMedia) and the live-game socket. A second Ktor
 * client on the SAME platform engine (OkHttp / Darwin); the cookie and Origin are added here the way Api adds them.
 * (Integration note: an `Api.getBytes()` and a shared WebSocket-enabled client would make this class unnecessary.)
 */
class QuizNet(engine: HttpClientEngine, private val tokens: TokenStore, private val env: ApiEnv) : QuizMediaLoader, LiveTransport {
    private val http = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
        install(WebSockets)
    }

    /**
     * GET a media url of the API (/api/quiz/media/<hex>.jpg, relative or on the API's own origin) → its bytes; null on
     * any failure. The request carries the session cookie, so any other URL (another host, another path) is not fetched.
     */
    override suspend fun bytes(path: String): ByteArray? = runCatching {
        val url = WebLinks.ownMediaUrl(path, env.baseUrl, MEDIA_PREFIX) ?: return null
        withTimeout(30_000) {
            val res = http.get(url) {
                header("User-Agent", "SIVA-App")
                tokens.get()?.let { header("Cookie", "${Api.COOKIE}=$it") }
            }
            if (res.status.value in 200..299) res.readRawBytes() else null
        }
    }.getOrNull()

    override val origin: String get() = env.baseUrl

    companion object { const val MEDIA_PREFIX = "/api/quiz/media/" }

    override suspend fun run(url: String, sendQueue: ReceiveChannel<String>, onOpen: () -> Unit, onText: suspend (String) -> Unit): Int? {
        var code: Int? = null
        http.webSocket(urlString = url, request = { header("Origin", env.baseUrl); header("User-Agent", "SIVA-App") }) {
            onOpen()
            val sender = launch { for (m in sendQueue) send(Frame.Text(m)) }
            try {
                for (f in incoming) if (f is Frame.Text) onText(f.readText())
            } finally {
                sender.cancel()
            }
            code = runCatching { closeReason.await()?.code?.toInt() }.getOrNull()
        }
        return code
    }
}

/** question media bytes (fake in tests) */
fun interface QuizMediaLoader {
    suspend fun bytes(path: String): ByteArray?
}

/** one live-game socket: runs until the socket closes and returns its close code (fake in tests) */
interface LiveTransport {
    val origin: String
    suspend fun run(url: String, sendQueue: ReceiveChannel<String>, onOpen: () -> Unit, onText: suspend (String) -> Unit): Int?
}

/** what the quiz screens read from the rest of the app (feature flags, the session) */
interface QuizSession {
    val signedIn: StateFlow<Boolean>
    /** the account still has to accept the consent screen (writes answer 403 consent_required) */
    val needsConsent: Boolean
    /** a FEATURE_* switch from /api/config; true while the config is not loaded yet */
    fun feature(name: String): Boolean
}

/** the player's identity in a live room, kept for the app session like the web's sessionStorage */
data class LiveIdentity(val code: String, val nickname: String, val rejoinKey: String)

class LiveIdentityStore {
    private val map = mutableMapOf<String, LiveIdentity>()
    fun save(i: LiveIdentity) { map[i.code] = i }
    fun read(code: String): LiveIdentity? = map[code]
    /** signed out / account deleted: the rejoin keys of live rooms go with the account */
    fun clear() = map.clear()
}
