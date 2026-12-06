package kz.siva.app.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.net.ApiException
import kz.siva.app.platform.nowMs

/** one list of the feed: what the current tab / sort / period answered. `cached` = the copy kept on the device, shown
    because the network failed (`error` says why). */
data class ListState(
    val key: String, val posts: List<SocialPost> = emptyList(), val next: String? = null, val error: ApiException? = null,
    val off: Boolean = false, val personalized: Boolean = false, val session: String? = null, val cached: Boolean = false,
)

data class FeedUi(
    val avail: SocialAvail = SocialAvail.Unknown,
    val signedIn: Boolean = false,
    val rec: Boolean = false,
    val writable: Boolean = true,
    val topics: List<SocialTopic> = emptyList(),
    /** the tab: "foryou" | "all" | "following" | a topic slug */
    val topic: String = "all",
    val sort: String = "hot",
    val period: String = "week",
    val list: ListState? = null,
    val loadingMore: Boolean = false,
    /** after a failed page the list stops loading by itself; «Тағы көрсету» tries again */
    val paused: Boolean = false,
    val refreshing: Boolean = false,
    /** posts marked «Қызық емес» in this list */
    val hidden: Set<String> = emptySet(),
    val variant: String? = null,
)

data class MutesUi(val list: List<SocialMute>? = null, val error: ApiException? = null, val busy: String = "")

data class Pic(val id: String, val bytes: ByteArray)
data class ComposerUi(
    val draft: PostDraft = PostDraft(), val pics: List<Pic> = emptyList(), val uploading: Int = 0, val tried: Boolean = false,
    val error: String? = null, val busy: Boolean = false, val pending: Boolean = false, val me: SocialMe? = null, val done: Boolean = false,
)

/** «Студент ағыны» feed (social.tsx Feed): Сен үшін · Ортақ · Жазылғандар · topic chips, Ыстық / Жаңа / Үздік with a
    period, cursor pages, pull-to-refresh, the last page offline, mutes, «Қызық емес», follows, the composer and the
    impression log of the personalized tab. */
class SocialFeedViewModel(private val repo: SocialRepository, private val lang: () -> Lang) : ViewModel() {
    private val _ui = MutableStateFlow(FeedUi())
    val ui: StateFlow<FeedUi> = _ui.asStateFlow()
    /** a write answered `consent_required` (the screen opens the app's consent screen) */
    val consentRequired = repo.consentRequired
    val actions = SocialActions(repo, viewModelScope, lang) { id, f -> patchPost(id, f) }
    private var picked: String? = null
    private var rev = 0
    private var loadJob: Job? = null
    private var started = false

    init {
        viewModelScope.launch { repo.variant.collect { v -> _ui.value = _ui.value.copy(variant = v) } }
        // a sign-in or sign-out changes the probe (preview list), the variant and the personalized tab: start again
        viewModelScope.launch { repo.signedIn.drop(1).collect { if (started) { picked = null; start(force = true) } } }
    }

    private fun t(kk: String, ru: String, en: String) = lang().t(kk, ru, en)

    /** the tab a student lands on: «Сен үшін» for a signed-in student when it exists, else the common feed */
    private fun resolveTopic(): String { val rec = repo.rec; val p = picked; return if (p == "foryou" && !rec) "all" else p ?: if (rec) "foryou" else "all" }
    private fun listKey(u: FeedUi) = listOf(u.topic, u.sort, if (u.sort == "top") u.period else "").joinToString("|")
    private fun fullKey(u: FeedUi) = listKey(u) + "|" + rev

    fun start(force: Boolean = false) {
        started = true
        viewModelScope.launch {
            if (_ui.value.avail !is SocialAvail.On || force) _ui.value = _ui.value.copy(avail = SocialAvail.Unknown)
            val a = repo.ensure(force)
            _ui.value = _ui.value.copy(avail = a, signedIn = repo.signedIn.value, rec = repo.rec, writable = repo.writable,
                topics = (a as? SocialAvail.On)?.topics ?: emptyList())
            if (a is SocialAvail.On) load()
        }
    }

    fun retryProbe() = start(force = true)

    private fun load(keepPosts: Boolean = false) {
        loadJob?.cancel()
        val u0 = _ui.value.copy(topic = resolveTopic(), rec = repo.rec, writable = repo.writable, signedIn = repo.signedIn.value)
        val key = fullKey(u0)
        val lk = listKey(u0)
        _ui.value = u0.copy(list = if (keepPosts) u0.list else null, paused = false, hidden = if (keepPosts) u0.hidden else emptySet())
        loadJob = viewModelScope.launch {
            val gen = repo.generation
            try {
                val r = repo.source.feed(FeedQuery(u0.topic, u0.sort, u0.period))
                repo.rememberVariant(r.reactionVariant)
                val personalized = u0.topic == "foryou" && r.personalized == true
                val session = if (repo.rec) (if (personalized && r.sessionId != null) r.sessionId else if (u0.topic == "foryou") null else SocialRepository.viewSessionId()) else null
                _ui.value = _ui.value.copy(list = ListState(key, r.posts, r.nextCursor, personalized = personalized, session = session), refreshing = false)
                repo.keepPage(lk, r.copy(sessionId = null), gen)
            } catch (e: ApiException) {
                // a 404 of the personalized tab (FEATURE_SOCIAL_REC turned off meanwhile) is not the feed being off
                if (u0.topic == "foryou" && e.status == 404) { picked = "all"; load(); return@launch }
                val kept = if (e.offline) repo.keptPage(lk) else null
                _ui.value = _ui.value.copy(refreshing = false, list = if (kept != null) {
                    repo.rememberVariant(kept.reactionVariant)
                    ListState(key, kept.posts, null, error = e, cached = true)
                } else ListState(key, error = e, off = e.status == 404))
            }
        }
    }

    fun reload() { rev++; load() }

    /** pull-to-refresh: the list stays on screen while the first page loads again (the probe is asked again too when it
        failed) */
    fun refresh() {
        if (_ui.value.avail !is SocialAvail.On) { start(force = true); return }
        rev++
        _ui.value = _ui.value.copy(refreshing = true)
        load(keepPosts = true)
    }

    fun pickTopic(t: String) { if (t == _ui.value.topic && picked != null) return; picked = t; load() }
    fun setSort(s: String) { if (s == _ui.value.sort) return; _ui.value = _ui.value.copy(sort = s); load() }
    fun setPeriod(p: String) { if (p == _ui.value.period) return; _ui.value = _ui.value.copy(period = p); load() }

    fun loadMore() {
        val u = _ui.value
        val cur = u.list ?: return
        val next = cur.next ?: return
        if (u.loadingMore || cur.cached) return
        _ui.value = u.copy(loadingMore = true, paused = false)
        viewModelScope.launch {
            try {
                val r = repo.source.feed(FeedQuery(u.topic, u.sort, u.period, cursor = next))
                repo.rememberVariant(r.reactionVariant)
                val s = _ui.value.list
                if (s != null && s.key == cur.key) _ui.value = _ui.value.copy(list = s.copy(posts = mergePage(s.posts, r.posts), next = r.nextCursor))
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(paused = true)
                actions.say(e.message)
            } finally { _ui.value = _ui.value.copy(loadingMore = false) }
        }
    }

    private fun patchPost(id: String, f: (SocialPost) -> SocialPost) {
        val s = _ui.value.list ?: return
        _ui.value = _ui.value.copy(list = s.copy(posts = s.posts.map { if (it.id == id) f(it) else it }))
    }
    private fun dropPost(id: String) {
        val s = _ui.value.list ?: return
        _ui.value = _ui.value.copy(list = s.copy(posts = s.posts.filter { it.id != id }))
    }

    fun react(post: SocialPost, a: ReactAction) = actions.reactPost(post, a)
    fun pollVote(post: SocialPost, optionId: Long) = actions.pollVote(post, optionId)
    fun deletePost(post: SocialPost) = actions.deletePost(post) { dropPost(post.id) }
    fun markAppealed(postId: String) = patchPost(postId) { p -> p.moderation?.let { p.copy(moderation = appealedModeration(it)) } ?: p }

    /** a muted author leaves the list at once; «Қайтару» puts the posts back (only into the list they came from) */
    fun mute(post: SocialPost) {
        val channel = post.author.type == "channel"
        var before: ListState? = null
        actions.mute(post.id, null, channel, hidden = {
            val s = _ui.value.list
            if (s != null) {
                before = s
                _ui.value = _ui.value.copy(list = s.copy(posts = withoutAuthor(s.posts, post)))
            }
        }, restored = {
            val b = before
            val s = _ui.value.list
            if (b != null && s != null && s.key == b.key) _ui.value = _ui.value.copy(list = s.copy(posts = mergePage(b.posts, s.posts)))
        })
    }

    /** «Қызық емес» (personalized tab) and its undo; the mark stays in this list only */
    fun hide(id: String, on: Boolean) {
        val key = _ui.value.list?.key
        fun mark(v: Boolean) {
            if (_ui.value.list?.key != key) return
            _ui.value = _ui.value.copy(hidden = if (v) _ui.value.hidden + id else _ui.value.hidden - id)
        }
        mark(on)
        viewModelScope.launch { try { repo.source.hide(id, on) } catch (e: ApiException) { mark(!on); actions.say(e.message) } }
    }

    fun follow(topic: SocialTopic) {
        val on = !topic.followed
        fun set(v: Boolean) {
            val n = _ui.value.topics.map { if (it.slug == topic.slug) it.copy(followed = v) else it }
            _ui.value = _ui.value.copy(topics = n)
            repo.setTopics(n)
        }
        set(on)
        viewModelScope.launch {
            try { val r = repo.source.follow(topic.slug, on); set(r.followed); if (_ui.value.topic == "following") reload() }
            catch (e: ApiException) { set(!on); actions.say(e.message) }
        }
    }

    /* ---------- hidden authors ---------- */

    private val _mutes = MutableStateFlow(MutesUi())
    val mutes: StateFlow<MutesUi> = _mutes.asStateFlow()

    fun openMutes() {
        _mutes.value = MutesUi()
        viewModelScope.launch {
            try { _mutes.value = MutesUi(list = repo.source.mutes().mutes) } catch (e: ApiException) { _mutes.value = MutesUi(error = e) }
        }
    }

    fun unmute(m: SocialMute) {
        if (_mutes.value.busy.isNotEmpty()) return
        _mutes.value = _mutes.value.copy(busy = m.id)
        viewModelScope.launch {
            try {
                repo.source.unmute(m.id)
                _mutes.value = _mutes.value.copy(list = _mutes.value.list?.filter { it.id != m.id })
                reload()
                actions.say(t("${m.name} қайтарылды", "${m.name}: снова в ленте", "${m.name} is back in your feed"))
            } catch (e: ApiException) { actions.say(e.message) } finally { _mutes.value = _mutes.value.copy(busy = "") }
        }
    }

    /* ---------- composer ---------- */

    private val _composer = MutableStateFlow(ComposerUi())
    val composer: StateFlow<ComposerUi> = _composer.asStateFlow()

    fun openComposer() {
        val tp = _ui.value.topic
        // the draft is kept while the sheet is closed and opened again (the web keeps it in localStorage)
        val d = _composer.value.draft
        _composer.value = ComposerUi(draft = if (d.topic.isEmpty() && tp != "all" && tp != "following" && tp != "foryou") d.copy(topic = tp) else d, pics = _composer.value.pics)
        viewModelScope.launch { runCatching { repo.source.me() }.getOrNull()?.let { m -> _composer.value = _composer.value.copy(me = m) } }
    }

    fun editDraft(f: (PostDraft) -> PostDraft) { _composer.value = _composer.value.copy(draft = f(_composer.value.draft)) }
    fun discardDraft() { _composer.value = _composer.value.copy(draft = PostDraft(), pics = emptyList(), tried = false, error = null) }
    fun removePic(id: String) { _composer.value = _composer.value.copy(pics = _composer.value.pics.filter { it.id != id }) }

    fun uploadPic(bytes: ByteArray, name: String, mime: String) {
        val c = _composer.value
        if (c.pics.size + c.uploading >= SocialRules.images) return
        if (!Regex("^image/(jpeg|png|webp)$").matches(mime)) { _composer.value = c.copy(error = t("Тек JPEG, PNG не WebP сурет", "Только изображения JPEG, PNG или WebP", "JPEG, PNG or WebP images only")); return }
        if (bytes.size > SocialRules.imageBytes) { _composer.value = c.copy(error = t("Сурет 5 МБ-тан аспасын", "Изображение не больше 5 МБ", "The image must be at most 5 MB")); return }
        _composer.value = c.copy(uploading = c.uploading + 1, error = null)
        viewModelScope.launch {
            try {
                val r = repo.source.upload(bytes, name, mime)
                val cur = _composer.value
                if (cur.pics.size < SocialRules.images) _composer.value = cur.copy(pics = cur.pics + Pic(r.id, bytes))
            } catch (e: ApiException) {
                _composer.value = _composer.value.copy(error = repo.failText(e, SocialAction.image, lang(), t("Сурет жүктелмеді", "Изображение не загрузилось", "The image did not upload")))
            } finally { _composer.value = _composer.value.copy(uploading = _composer.value.uploading - 1) }
        }
    }

    /** the draft as it is sent: a link restored while links are locked is neither checked nor sent */
    fun sendable(c: ComposerUi = _composer.value): PostDraft = if (trustLock(c.me)?.links == true) c.draft.copy(link = "") else c.draft

    fun submitPost() {
        val c = _composer.value.copy(tried = true)
        _composer.value = c
        val d = sendable(c)
        if (draftIssues(d, c.pics.size, c.uploading).isNotEmpty() || c.busy) return
        val images = if (trustLock(c.me)?.images == true) emptyList() else c.pics.map { it.id }
        _composer.value = c.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val p = repo.source.create(draftBody(d, images)).post ?: throw ApiException(200, "bad_shape", "Bad answer")
                val s = _ui.value.list
                if (s != null) _ui.value = _ui.value.copy(list = s.copy(posts = listOf(p) + s.posts.filter { it.id != p.id }))
                if (p.status == "pending") _composer.value = ComposerUi(pending = true)
                else { _composer.value = ComposerUi(done = true); actions.say(t("Жарияланды", "Опубликовано", "Published")) }
            } catch (e: ApiException) {
                _composer.value = _composer.value.copy(busy = false, error = repo.failText(e, SocialAction.post, lang()))
            }
        }
    }

    fun closeComposer() { if (_composer.value.pending || _composer.value.done) _composer.value = ComposerUi() }

    /* ---------- impressions («Сен үшін», docs/SOCIAL_REC.md) ---------- */

    private var tracker: ImpressionTracker? = null
    private var trackerSession: String? = null
    private var visible: Set<String> = emptySet()
    private var ticker: Job? = null

    private fun log(): ImpressionTracker? {
        val session = _ui.value.list?.session
        if (session != trackerSession) {
            flush()
            ticker?.cancel()
            trackerSession = session
            tracker = session?.let { ImpressionTracker(now = { nowMs() }) }
            visible = emptySet()
            if (session != null) ticker = viewModelScope.launch { while (isActive) { delay(FLUSH_MS); flush() } }
        }
        return tracker
    }

    /** the post cards at least half on screen now (the UI computes them from the list's layout) */
    fun visibleNow(ids: Set<String>) {
        val t = log() ?: return
        for (id in visible - ids) t.hide(id)
        for (id in ids - visible) t.show(id)
        visible = ids
    }
    fun opened(id: String) { log()?.open(id) }
    fun pauseLog() { tracker?.pause(); flush() }
    fun resumeLog() { tracker?.resume() }
    private fun flush() {
        val t = tracker ?: return
        val s = trackerSession ?: return
        repo.sendImpressions(s, t.flush())
    }

    override fun onCleared() { tracker?.pause(); flush() }

    companion object { const val FLUSH_MS = 15_000L }
}
