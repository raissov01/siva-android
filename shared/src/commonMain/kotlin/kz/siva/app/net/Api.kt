package kz.siva.app.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.content.OutgoingContent
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement

/** Where the session token lives: Android Keystore / iOS Keychain; a fake in tests. */
interface TokenStore {
    val signedIn: StateFlow<Boolean>
    /** the token itself: changes on sign-in, sign-out, a sliding refresh and an account switch inside a web page */
    val token: StateFlow<String?>
    fun get(): String?
    fun set(token: String?)
}

/** A failed call: [status] 0 = no network. [code] is the server's error code ("email_not_verified", "bad_origin" …),
    [message] its kk/ru text, shown to the student as is. */
class ApiException(val status: Int, val code: String, override val message: String) : Exception(message) {
    val offline get() = status == 0
    /**
     * The session is dead: a 401 with the backend's own code for it ([Api.SESSION_ENDED], auth.Need and the
     * revoked-session path). Other 401s are ordinary errors: a wrong password at sign-in (invalid_credentials), a wrong
     * Platonus password (platonus_invalid), an old Telegram sign-in (telegram_expired / telegram_invalid), a live quiz's
     * bad_token, or a 401 without the backend's JSON (a proxy).
     */
    val unauthorized get() = status == 401 && code == Api.SESSION_ENDED
}

/** what the client needs from the app: where the API is and which language errors should come in */
interface ApiEnv {
    val baseUrl: String
    val serverLang: String
}

/**
 * The session as the web has it: the server sets `sh_session` in Set-Cookie; the client keeps the value in
 * [TokenStore] and sends it back as a Cookie header itself (no cookie jar, so the Secure flag over a local http
 * backend does not matter and iOS' shared cookie storage is not involved). Sliding refreshes arrive the same way.
 * Writes carry `Origin: <base url>` — auth.Write rejects writes whose Origin host is not in ALLOWED_HOSTS (CSRF guard).
 */
class Api(private val tokens: TokenStore, private val env: ApiEnv, engine: HttpClientEngine) {
    private val http = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
        install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 30_000; socketTimeoutMillis = 20_000 }
    }

    val baseUrl get() = env.baseUrl

    suspend fun get(path: String): String = call(HttpMethod.Get, path, null)
    suspend fun post(path: String, body: JsonElement? = null): String = call(HttpMethod.Post, path, body?.toString() ?: "{}")
    suspend fun patch(path: String, body: JsonElement): String = call(HttpMethod.Patch, path, body.toString())
    suspend fun put(path: String, body: JsonElement): String = call(HttpMethod.Put, path, body.toString())
    suspend fun delete(path: String, body: JsonElement? = null): String = call(HttpMethod.Delete, path, body?.toString())

    /** a raw body (multipart uploads in phase 2) */
    suspend fun send(path: String, method: HttpMethod, body: OutgoingContent): String = call(method, path, null) { setBody(body) }

    private suspend fun call(method: HttpMethod, path: String, json: String?, extra: HttpRequestBuilder.() -> Unit = {}): String {
        // the base URL + an API path: anything else ('@evil.tld/x', '//evil.tld') could turn the URL into another host
        // that would get the session cookie
        if (!isApiPath(path)) throw ApiException(0, "bad_path", fallback(0))
        // the token this request goes out with: an answer may change the stored token only while it is still this one
        val sent = tokens.get()
        val res: HttpResponse = try {
            http.request {
                this.method = method
                url(env.baseUrl + path)
                header("Accept", "application/json")
                header("Accept-Language", env.serverLang)
                header("User-Agent", "SIVA-App")
                if (method != HttpMethod.Get && method != HttpMethod.Head) header("Origin", env.baseUrl)
                sent?.let { header("Cookie", "$COOKIE=$it") }
                if (json != null) { contentType(ContentType.Application.Json); setBody(json) }
                extra()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(0, "offline", offline())
        }
        captureSession(res, sent)
        val text = runCatching { res.bodyAsText() }.getOrDefault("")
        val status = res.status.value
        if (status in 200..299) return text
        val info = runCatching { ApiJson.decodeFromString(ErrorBody.serializer(), text).error }.getOrNull()
        val e = ApiException(status, info?.code?.ifBlank { null } ?: "http_$status", info?.message?.ifBlank { null } ?: fallback(status))
        // only the backend's «nobody is signed in» ends the session here; any other 401 is shown as an error. A session
        // that died without saying so is still found by /api/me (AccountRepository.refreshMe: no user = signed out).
        if (e.unauthorized && tokens.get() == sent) tokens.set(null)
        throw e
    }

    /** a stale answer (the user switched account while it was on the way) must not change the current session */
    private fun captureSession(res: HttpResponse, sent: String?) {
        if (tokens.get() != sent) return
        for (h in res.headers.getAll("Set-Cookie").orEmpty()) {
            val first = h.substringBefore(';')
            if (!first.startsWith("$COOKIE=")) continue
            val value = first.removePrefix("$COOKIE=")
            val expired = Regex("(?i)max-age=(-?\\d+)").find(h)?.groupValues?.get(1)?.toIntOrNull()?.let { it <= 0 } ?: false
            tokens.set(if (value.isEmpty() || expired) null else value)
        }
        // Mini-App style refresh header (Bearer clients); harmless when absent
        res.headers["X-Session-Token"]?.takeIf { it.isNotBlank() }?.let { tokens.set(it) }
    }

    private fun fallback(status: Int) = if (env.serverLang == "ru") "Ошибка сервера ($status). Повторите позже." else "Сервер қатесі ($status). Кейінірек қайталаңыз."
    private fun offline() = if (env.serverLang == "ru") "Нет связи с сервером. Проверьте интернет." else "Серверге қосылу мүмкін болмады. Интернетті тексеріңіз."

    companion object {
        const val COOKIE = "sh_session"
        /** the error code of the backend's 401 for a missing, expired or revoked session (httpx MsgAuth) */
        const val SESSION_ENDED = "unauthorized"
        /** an absolute path of the API's own origin: one leading '/', no second '/' or '\\' right after it */
        fun isApiPath(path: String): Boolean = path.startsWith("/") && !path.startsWith("//") && !path.startsWith("/\\")
    }
}
