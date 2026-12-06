package kz.siva.app.data

import kz.siva.app.platform.WebCookies
import kz.siva.app.platform.nowMs
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.net.AppConfig
import kz.siva.app.net.Content
import kz.siva.app.net.InboxPage
import kz.siva.app.net.InboxReadResp
import kz.siva.app.net.MeResp
import kz.siva.app.net.NotifyPrefs
import kz.siva.app.net.NotifyResp
import kz.siva.app.net.TokenStore
import kotlinx.coroutines.IO

/** The feed (GET /api/content), like lib/content-client.ts: the last good copy is shown at once (Room), refreshed in
    the background; a failed refresh keeps what is shown. */
interface ContentSource {
    val content: StateFlow<Content>
    val refreshing: StateFlow<Boolean>
    val error: StateFlow<ApiException?>
    suspend fun refresh()
}

class ContentRepository(private val api: Api, private val cache: CacheDao) : ContentSource {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _content = MutableStateFlow(Content.EMPTY)
    override val content = _content.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    override val refreshing = _refreshing.asStateFlow()
    private val _error = MutableStateFlow<ApiException?>(null)
    override val error = _error.asStateFlow()
    private val _config = MutableStateFlow(AppConfig())
    val config = _config.asStateFlow()
    private val _configKnown = MutableStateFlow(false)
    /** [config] came from the device cache or the server (false: still the empty default) */
    val configKnown = _configKnown.asStateFlow()
    private val lock = Mutex()
    var fetchedAt = 0L; private set

    init {
        scope.launch {
            cache.get(KEY)?.let { b -> runCatching { Content.parse(b.json) }.getOrNull()?.let { if (_content.value.source == "loading") { _content.value = it; fetchedAt = b.at } } }
            cache.get(KEY_CONFIG)?.let { b -> runCatching { AppConfig.parse(b.json) }.getOrNull()?.let { _config.value = it; _configKnown.value = true } }
        }
    }

    override suspend fun refresh() {
        lock.withLock {
            _refreshing.value = true
            try {
                val body = api.get("/api/content")
                val parsed = runCatching { Content.parse(body) }.getOrElse { throw ApiException(200, "bad_shape", "Content unavailable") }
                _content.value = parsed
                fetchedAt = nowMs()
                cache.put(CacheBlob(KEY, body, fetchedAt))
                _error.value = null
                runCatching {
                    val cfg = api.get("/api/config")
                    _config.value = AppConfig.parse(cfg)
                    _configKnown.value = true
                    cache.put(CacheBlob(KEY_CONFIG, cfg, fetchedAt))
                }
            } catch (e: ApiException) {
                _error.value = e
                if (_content.value.source == "loading") _content.value = Content.EMPTY.copy(source = "unavailable")
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun refreshQuietly() { scope.launch { refresh() } }
    val stale get() = nowMs() - fetchedAt > 5 * 60_000

    companion object { const val KEY = "content.v1"; const val KEY_CONFIG = "config.v1" }
}

/** Account: email sign-in, consent, profile, logout, delete (docs/ACCOUNTS.md, docs/api/email-auth.md). */
class AccountRepository(private val api: Api, private val tokens: TokenStore, private val webCookies: WebCookies = WebCookies.None) {
    private val _me = MutableStateFlow<MeResp?>(null)
    /** null = not loaded yet; MeResp(user = null) = signed out */
    val me: StateFlow<MeResp?> = _me.asStateFlow()
    val signedIn: StateFlow<Boolean> get() = tokens.signedIn
    /** the token [me] was answered for: another token (a web page switched the account) makes [me] unknown for it */
    @kotlin.concurrent.Volatile private var meToken: String? = null

    /**
     * GET /api/me. Its answer is kept only when the token did not change while it was asked: the change may be this
     * answer's own sliding refresh, or another account signing in inside a web page; either way it is asked again with
     * the new token (at most twice more), so [me] never holds one account while the token is another's. «No user» signs
     * out only the token the question was asked with.
     */
    suspend fun refreshMe(): MeResp {
        var r = MeResp()
        repeat(3) {
            val sent = tokens.get()
            r = ApiJson.decodeFromString(MeResp.serializer(), api.get("/api/me"))
            if (tokens.get() == sent) {
                if (r.user == null) tokens.set(null)
                meToken = tokens.get()
                _me.value = r
                return r
            }
        }
        return r
    }

    /** /api/me again whenever the token VALUE changes (sign-in, sign-out, an account switch inside a web page), until [scope] ends */
    fun followToken(scope: CoroutineScope) {
        scope.launch {
            tokens.token.drop(1).distinctUntilChanged().collectLatest { runCatching { refreshMe() } }
        }
    }

    /** the account of the token held now: the known answer when it is for this token, else /api/me (throws when offline) */
    suspend fun userId(): Long? {
        if (!tokens.signedIn.value) return null
        _me.value?.takeIf { meToken == tokens.get() }?.let { return it.user?.id }
        return refreshMe().user?.id
    }

    private fun session(body: String): MeResp {
        val r = ApiJson.decodeFromString(MeResp.serializer(), body)
        meToken = tokens.get()
        _me.value = r.copy(inboxUnread = _me.value?.inboxUnread ?: 0)
        return r
    }

    suspend fun login(email: String, password: String): MeResp =
        session(api.post("/api/auth/email/login", buildJsonObject { put("email", email.trim()); put("password", password) }))

    suspend fun register(email: String, password: String, lang: String) {
        api.post("/api/auth/email/register", buildJsonObject { put("email", email.trim()); put("password", password); put("lang", lang) })
    }

    suspend fun verify(email: String, code: String, password: String): MeResp =
        session(api.post("/api/auth/email/verify", buildJsonObject { put("email", email.trim()); put("code", code.trim()); put("password", password) }))

    suspend fun resend(email: String, purpose: String = "verify_email") {
        api.post("/api/auth/email/resend", buildJsonObject { put("email", email.trim()); put("purpose", purpose) })
    }

    suspend fun resetRequest(email: String) { api.post("/api/auth/email/reset/request", buildJsonObject { put("email", email.trim()) }) }

    suspend fun resetConfirm(email: String, code: String, newPassword: String): MeResp =
        session(api.post("/api/auth/email/reset/confirm", buildJsonObject { put("email", email.trim()); put("code", code.trim()); put("newPassword", newPassword) }))

    suspend fun consent(isAdult: Boolean?): MeResp {
        val r = session(api.post("/api/me/consent", buildJsonObject { if (isAdult != null) put("isAdult", isAdult) }))
        return r
    }

    /** PATCH /api/me: name, faculty, course (1–6), city, lang (kk/ru); null clears */
    suspend fun patch(fields: Map<String, Any?>): MeResp {
        val body = buildJsonObject {
            for ((k, v) in fields) when (v) {
                null -> put(k, kotlinx.serialization.json.JsonNull)
                is Number -> put(k, v)
                is String -> put(k, v)
                is Boolean -> put(k, v)
            }
        }
        return session(api.patch("/api/me", body))
    }

    suspend fun notifications(): NotifyPrefs = ApiJson.decodeFromString(NotifyResp.serializer(), api.get("/api/me/notifications")).prefs

    /** PUT /api/me/notifications with only the changed fields; the reply carries the full prefs */
    suspend fun setNotifications(patch: kotlinx.serialization.json.JsonObject): NotifyPrefs =
        ApiJson.decodeFromString(NotifyResp.serializer(), api.put("/api/me/notifications", patch)).prefs

    /** GET /api/me/export: everything the server holds about the account, as the JSON text the site saves as a file */
    suspend fun exportData(): String = api.get("/api/me/export")

    suspend fun logout(all: Boolean = false) {
        // signed out locally anyway: offline, a server error, or the call cancelled
        try { api.post("/api/auth/logout", buildJsonObject { if (all) put("all", true) }) } catch (_: ApiException) { } finally { signedOut() }
    }

    /** the token, the account and the web views' sh_session go together */
    private fun signedOut() {
        tokens.set(null)
        _me.value = MeResp()
        webCookies.clearSession(api.baseUrl.trimEnd('/'))
    }

    suspend fun deleteAccount() {
        api.delete("/api/me", buildJsonObject { put("confirm", "DELETE") })
        signedOut()
    }

    fun setUnread(n: Int) { _me.value = _me.value?.copy(inboxUnread = n) }
}

class InboxRepository(private val api: Api) {
    suspend fun page(before: Long? = null, unread: Boolean = false): InboxPage {
        val q = buildString {
            append("/api/me/inbox?limit=20")
            if (before != null) append("&before=").append(before)
            if (unread) append("&unread=1")
        }
        return ApiJson.decodeFromString(InboxPage.serializer(), api.get(q))
    }

    suspend fun markRead(ids: List<Long>): InboxReadResp =
        ApiJson.decodeFromString(InboxReadResp.serializer(), api.post("/api/me/inbox/read", buildJsonObject { put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) }))

    suspend fun markAll(): InboxReadResp =
        ApiJson.decodeFromString(InboxReadResp.serializer(), api.post("/api/me/inbox/read", buildJsonObject { put("all", true) }))
}

/** Device-only student data (Room), as the web keeps it in localStorage. */
class LocalRepository(private val db: SivaDb) {
    val timetable: Flow<List<ClassEntry>> = db.timetable().all()
    val own: Flow<List<OwnItem>> = db.own().all()
    val pins: Flow<List<Pin>> = db.pins().all()
    val saved: Flow<List<Saved>> = db.saved().all()

    suspend fun putClass(e: ClassEntry) = db.timetable().upsert(e)
    suspend fun deleteClass(id: String) = db.timetable().delete(id)
    suspend fun classCount() = db.timetable().count()

    suspend fun putOwn(e: OwnItem) = db.own().upsert(e)
    suspend fun deleteOwn(id: String) = db.own().delete(id)
    suspend fun setOwnDone(id: String, done: Boolean) = db.own().setDone(id, if (done) nowMs() else 0)

    suspend fun pin(p: Pin) = db.pins().upsert(p)
    suspend fun unpin(ref: String) = db.pins().delete(ref)

    suspend fun save(s: Saved) = db.saved().put(s)
    suspend fun unsave(ref: String) = db.saved().delete(ref)

    val apps: Flow<List<TrackedApp>> = db.apps().all()
    suspend fun putApp(a: TrackedApp) = db.apps().put(a)
    suspend fun deleteApp(ref: String) = db.apps().delete(ref)

    suspend fun wipe() { db.timetable().clear(); db.own().clear(); db.pins().clear(); db.saved().clear(); db.cache().clear(); db.scores().clear(); db.apps().clear() }

    companion object { fun newId(): String = Uuid.random().toHexString().take(12) }
}
