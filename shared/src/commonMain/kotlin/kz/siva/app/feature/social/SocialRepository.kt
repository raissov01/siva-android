package kz.siva.app.feature.social

import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.core.Lang
import kz.siva.app.platform.nowMs

/** whether «Студент ағыны» is open to this viewer (lib/social-api.ts useSocial): Unknown while the config or the probe
    loads; Off when `features.social_feed` is false or GET /api/social/topics answered 404 (an account outside the
    preview); Error otherwise (asked again on retry). `offline` = shown from the last answer kept on the device. */
sealed interface SocialAvail {
    data object Unknown : SocialAvail
    data class On(val topics: List<SocialTopic>, val offline: Boolean = false) : SocialAvail
    data object Off : SocialAvail
    data class Error(val e: ApiException) : SocialAvail
}

/** the feature's shared state: the config switches, the probe, the A/B variant last answered (Deviation 16), the offline
    copies and the impression sender. One per app (Koin single). */
class SocialRepository(
    val source: SocialSource,
    private val cache: SocialCache,
    val signedIn: StateFlow<Boolean>,
    private val now: () -> Long = { nowMs() },
    dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _variant = MutableStateFlow<String?>(null)
    /** the viewer's variant as last answered by the API (null until a social answer arrived) */
    val variant: StateFlow<String?> = _variant.asStateFlow()
    private val _config = MutableStateFlow<SocialConfig?>(null)
    val config: StateFlow<SocialConfig?> = _config.asStateFlow()
    private val _avail = MutableStateFlow<SocialAvail>(SocialAvail.Unknown)
    val avail: StateFlow<SocialAvail> = _avail.asStateFlow()

    /** bumped by [clearAccount]: an answer that started before is not kept on the device ([keepPage], [ensure]) */
    @kotlin.concurrent.Volatile var generation: Int = 0
        private set

    private class Probe(val signedIn: Boolean, val avail: SocialAvail, val at: Long)
    private var probe: Probe? = null
    private val lock = Mutex()

    private val _consent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** a write answered `consent_required`: the screens hand this to the app, which opens its consent screen */
    val consentRequired: SharedFlow<Unit> = _consent.asSharedFlow()

    /** the message of a failed write ([socialFail]); `consent_required` also fires [consentRequired] */
    fun failText(e: ApiException, what: SocialAction, lang: Lang, fallback: String = ""): String {
        if (e.code == "consent_required") _consent.tryEmit(Unit)
        return socialFail(e, what, lang, fallback)
    }

    fun rememberVariant(v: String?) { if (Variants.isVariant(v) && v != _variant.value) _variant.value = v }

    /** GET /api/config, then GET /api/social/topics (200 = on, 404 = off, else error), kept for 10 minutes per sign-in
        state like the web's sessionStorage probe. Offline: the last answers saved on the device. */
    suspend fun ensure(force: Boolean = false): SocialAvail = lock.withLock {
        val who = signedIn.value
        val gen = generation
        probe?.let { p -> if (!force && p.signedIn == who && p.avail !is SocialAvail.Error && now() - p.at < PROBE_TTL) return@withLock p.avail }
        val cfg = try {
            source.config().also { c -> _config.value = c; cache.put(SocialKeys.CONFIG, encodeConfig(c)) }
        } catch (e: ApiException) {
            val kept = cache.get(SocialKeys.CONFIG)?.let { decodeConfig(it) }
            if (kept == null) return@withLock settle(who, SocialAvail.Error(e))
            _config.value = kept
            kept
        }
        if (!cfg.socialFeed) return@withLock settle(who, SocialAvail.Off)
        val a = try {
            val t = source.topics().topics
            if (gen != generation) return@withLock SocialAvail.Unknown
            cache.put(topicsKey(who), ApiJson.encodeToString(ListSerializer(SocialTopic.serializer()), t))
            SocialAvail.On(t)
        } catch (e: ApiException) {
            when {
                e.status == 404 -> SocialAvail.Off
                e.offline -> cache.get(topicsKey(who))?.let { j -> runCatching { ApiJson.decodeFromString(ListSerializer(SocialTopic.serializer()), j) }.getOrNull() }
                    ?.let { SocialAvail.On(it, offline = true) } ?: SocialAvail.Error(e)
                else -> SocialAvail.Error(e)
            }
        }
        settle(who, a)
    }

    private fun settle(who: Boolean, a: SocialAvail): SocialAvail {
        probe = Probe(who, a, now())
        _avail.value = a
        return a
    }

    /** the topics after a follow changed, so the next screen knows them */
    fun setTopics(t: List<SocialTopic>) {
        val p = probe ?: return
        if (p.avail is SocialAvail.On) settle(p.signedIn, p.avail.copy(topics = t))
    }

    /** «Сен үшін» exists for this viewer: the switch, and a signed-in student */
    val rec: Boolean get() = _config.value?.socialRec == true && signedIn.value
    val writable: Boolean get() = _config.value?.socialWrite != false

    /* ---------- the last pages, for offline ---------- */

    private fun topicsKey(who: Boolean) = SocialKeys.TOPICS + "|" + who
    private fun feedKey(listKey: String) = SocialKeys.FEED + "|" + signedIn.value + "|" + listKey
    /** keeps [page] for offline, unless the session's data was forgotten since [gen] was read (before the request) */
    suspend fun keepPage(listKey: String, page: FeedPage, gen: Int = generation) {
        if (gen != generation) return
        cache.put(feedKey(listKey), ApiJson.encodeToString(FeedPage.serializer(), page))
    }
    suspend fun keptPage(listKey: String): FeedPage? = cache.get(feedKey(listKey))?.let { runCatching { ApiJson.decodeFromString(FeedPage.serializer(), it) }.getOrNull() }

    /* ---------- «Саған сай» seen marks (device-only, as the web's S.seen) ---------- */

    suspend fun seen(): Map<String, Long> = cache.get(SocialKeys.SEEN)?.let { j ->
        runCatching { ApiJson.decodeFromString(SEEN_SER, j) }.getOrNull()
    } ?: emptyMap()
    suspend fun putSeen(m: Map<String, Long>) {
        cache.put(SocialKeys.SEEN, ApiJson.encodeToString(SEEN_SER, pruneSeen(m)))
    }
    suspend fun hideSeenOn(): Boolean = cache.get(SocialKeys.HIDE_SEEN) == "1"
    suspend fun setHideSeen(on: Boolean) { cache.put(SocialKeys.HIDE_SEEN, if (on) "1" else "0") }

    /** the session ended (sign-out, a 401, another account): what the server gave this account and can give again goes:
        the probe and variant in memory, the kept feed pages and topics. `me` and the mutes live only in the screens'
        ViewModels and go with them. The «Саған сай» seen marks and their switch are the device's own (the site keeps
        S.seen in its device state, which its sign-out keeps): [clearDevice]. */
    fun clearAccount() {
        generation++
        probe = null
        _variant.value = null
        _avail.value = SocialAvail.Unknown
        scope.launch {
            cache.removePrefix(SocialKeys.FEED + "|")
            cache.removePrefix(SocialKeys.TOPICS + "|")
        }
    }

    /** account deletion: the device-only seen marks and the hide-seen switch go too */
    fun clearDevice() {
        scope.launch {
            cache.removePrefix(SocialKeys.SEEN)
            cache.removePrefix(SocialKeys.HIDE_SEEN)
        }
    }

    /** everything of [clearAccount] and [clearDevice] */
    fun clear() { clearAccount(); clearDevice() }

    /* ---------- impressions ---------- */

    /** a batch to POST /api/social/impressions; a background log: its failure loses nothing the student did */
    fun sendImpressions(session: String, items: List<ImpressionItem>, surface: String? = null) {
        if (items.isEmpty() || !signedIn.value) return
        scope.launch { runCatching { source.impressions(session, items, surface) } }
    }

    companion object {
        private val SEEN_SER = MapSerializer(String.serializer(), Long.serializer())
        const val PROBE_TTL = 10 * 60_000L
        fun viewSessionId(): String = Uuid.random().toString()
        private fun encodeConfig(c: SocialConfig) = "${c.socialFeed}|${c.socialRec}|${c.socialWrite}"
        private fun decodeConfig(s: String): SocialConfig? = s.split('|').takeIf { it.size == 3 }?.let { SocialConfig(it[0] == "true", it[1] == "true", it[2] == "true") }
    }
}

/** what a write failure says (social.tsx useSocialFail): the daily limits and rate limits are named per action, the
    rest is the server's own message, verbatim. `consent_required` names the consent; [SocialRepository.failText] also
    fires [SocialRepository.consentRequired], which the screens hand to the app's consent screen (onConsent). */
enum class SocialAction { post, comment, report, image, react, poll }

fun socialFail(e: ApiException, what: SocialAction, lang: Lang, fallback: String = ""): String = when (e.code) {
    "consent_required" -> lang.t("Алдымен деректерді өңдеуге келісім беріңіз.", "Сначала дайте согласие на обработку данных.", "Please give consent to data processing first.")
    "daily_limit" -> when (what) {
        SocialAction.post -> lang.t("Бүгінгі пост шегіне жеттіңіз. Ертең тағы жаза аласыз.", "Лимит постов на сегодня исчерпан. Завтра можно написать снова.", "You have reached today's post limit. You can write again tomorrow.")
        SocialAction.comment -> lang.t("Бүгінгі пікір шегіне жеттіңіз. Ертең жалғастырыңыз.", "Лимит комментариев на сегодня исчерпан. Продолжите завтра.", "You have reached today's comment limit. Continue tomorrow.")
        SocialAction.report -> lang.t("Бүгінгі шағым шегіне жеттіңіз. Ертең қайталаңыз.", "Лимит жалоб на сегодня исчерпан. Повторите завтра.", "You have reached today's report limit. Try again tomorrow.")
        else -> lang.t("Бүгінгі шекке жеттіңіз. Ертең жалғастырыңыз.", "Достигнут дневной лимит. Продолжите завтра.", "Daily limit reached. Continue tomorrow.")
    }
    "rate_limited" -> if (what == SocialAction.image) lang.t("Сурет тым жиі жүктелді. Сәлден соң қайталаңыз.", "Слишком много изображений подряд. Повторите чуть позже.", "Too many images in a row. Try again a bit later.")
        else lang.t("Тым жиі. Сәл күтіп, қайталаңыз.", "Слишком часто. Подождите немного и повторите.", "Too often. Wait a little and try again.")
    else -> e.message.ifBlank { fallback }
}
