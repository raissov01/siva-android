package kz.siva.app.feature.social

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.net.ApiException

/** a short message under the screen (the web's toast), optionally with «Қайтару» */
data class SocialToast(val id: Long, val text: String, val undoLabel: String? = null, val undo: (() -> Unit)? = null)

/** the state of a sheet that sends something (report, appeal): busy, the error line, done */
data class SheetState(val busy: Boolean = false, val error: String? = null, val done: Boolean = false, val crisis: Boolean = false)


/** What the feed and the post page share: optimistic reactions with their request queue (social.tsx usePostReact),
    comment reactions, the poll vote, mute with undo, report (with the crisis card after «self-harm») and the appeal.
    Each screen passes how it patches the post it shows. */
class SocialActions(
    private val repo: SocialRepository,
    private val scope: CoroutineScope,
    private val lang: () -> Lang,
    private val patchPost: (String, (SocialPost) -> SocialPost) -> Unit,
) {
    private val _toast = MutableStateFlow<SocialToast?>(null)
    val toast: StateFlow<SocialToast?> = _toast.asStateFlow()
    private var toastSeq = 0L
    fun say(text: String, undoLabel: String? = null, undo: (() -> Unit)? = null) { _toast.value = SocialToast(++toastSeq, text, undoLabel, undo) }
    fun dismissToast(id: Long) { if (_toast.value?.id == id) _toast.value = null }
    fun fail(e: Throwable, what: SocialAction, fallback: String = "") {
        if (e is ApiException) say(repo.failText(e, what, lang(), fallback)) else say(fallback.ifEmpty { e.message ?: "" })
    }
    private fun t(kk: String, ru: String, en: String) = lang().t(kk, ru, en)

    /* ---------- post reactions ---------- */

    private val postQueues = HashMap<String, ReactQueue<ReactAction, ReactAnswer, Reactable>>()

    fun reactPost(post: SocialPost, a: ReactAction) {
        val q = postQueues.getOrPut(post.id) {
            ReactQueue(scope,
                send = { x -> when (x) {
                    is ReactAction.Vote -> repo.source.vote(post.id, x.value)
                    is ReactAction.Like -> repo.source.like(post.id, x.liked)
                    is ReactAction.Save -> repo.source.save(post.id, x.saved)
                } },
                done = { _, r, last -> if (last && r.counts != null && r.my != null) patchPost(post.id) { withReaction(it, r) } },
                fail = { _, e, snap ->
                    patchPost(post.id) { it.copy(counts = it.counts.copy(up = snap.up, down = snap.down, likes = snap.likes), my = it.my.copy(vote = snap.vote, liked = snap.liked, saved = snap.saved ?: it.my.saved)) }
                    fail(e, SocialAction.react)
                })
        }
        patchPost(post.id) { reactReducer(it, a) }
        q(a, post.reactable())
    }

    /* ---------- comment reactions ---------- */

    private val commentQueues = HashMap<String, ReactQueue<ReactAction, ReactAnswer, Reactable>>()

    fun reactComment(c: SocialComment, a: ReactAction, patch: (String, (SocialComment) -> SocialComment) -> Unit) {
        if (a is ReactAction.Save) return
        val q = commentQueues.getOrPut(c.id) {
            ReactQueue(scope,
                send = { x -> if (x is ReactAction.Vote) repo.source.commentVote(c.id, x.value) else repo.source.commentLike(c.id, (x as? ReactAction.Like)?.liked ?: false) },
                done = { _, r, last -> if (last && r.counts != null && r.my != null) patch(c.id) { withReaction(it, r) } },
                fail = { _, e, snap ->
                    patch(c.id) { it.copy(counts = CommentCounts(snap.up, snap.down, snap.likes), my = it.my.copy(vote = snap.vote, liked = snap.liked)) }
                    fail(e, SocialAction.react)
                })
        }
        patch(c.id) { reactReducer(it, a) }
        q(a, c.reactable())
    }

    /* ---------- poll ---------- */

    private val _pollBusy = MutableStateFlow<String?>(null)
    val pollBusy: StateFlow<String?> = _pollBusy.asStateFlow()

    fun pollVote(post: SocialPost, optionId: Long, onVoted: () -> Unit = {}) {
        if (_pollBusy.value != null) return
        _pollBusy.value = post.id
        scope.launch {
            try {
                val r = repo.source.pollVote(post.id, optionId)
                r.poll?.let { p -> patchPost(post.id) { it.copy(poll = p) }; onVoted() }
            } catch (e: ApiException) { fail(e, SocialAction.poll) } finally { _pollBusy.value = null }
        }
    }

    /* ---------- mute ---------- */

    /** hides the author of a post or a comment; the toast offers «Қайтару» (removes the mute, then `restored`) */
    fun mute(postId: String?, commentId: String?, channel: Boolean, hidden: () -> Unit, restored: () -> Unit) {
        scope.launch {
            val m = try { repo.source.mute(postId, commentId).mute } catch (e: ApiException) { fail(e, SocialAction.react); return@launch }
            hidden()
            say(if (channel) t("Арна жасырылды", "Канал скрыт", "Channel hidden") else t("Пайдаланушы жасырылды", "Пользователь скрыт", "User hidden"),
                t("Қайтару", "Вернуть", "Undo")) {
                if (m != null) scope.launch {
                    try { repo.source.unmute(m.id); restored() } catch (e: ApiException) { say(e.message) }
                }
            }
        }
    }

    /* ---------- report and appeal ---------- */

    private val _report = MutableStateFlow(SheetState())
    val report: StateFlow<SheetState> = _report.asStateFlow()
    fun resetReport() { _report.value = SheetState() }

    fun sendReport(target: String, id: String, reason: String, note: String) {
        if (_report.value.busy || reason.isEmpty()) return
        _report.value = SheetState(busy = true)
        scope.launch {
            try {
                repo.source.report(target, id, reason, note.trim().take(SocialRules.note))
                if (reason == "self_harm") { _report.value = SheetState(crisis = true); return@launch }
                _report.value = SheetState(done = true)
                say(t("Шағымыңыз қабылданды. Нәтижесін хабарламамен айтамыз.", "Жалоба принята. Результат сообщим в уведомлениях.", "Report received. We will tell you the outcome in notifications."))
            } catch (e: ApiException) {
                _report.value = SheetState(error = repo.failText(e, SocialAction.report, lang()))
            }
        }
    }

    private val _appeal = MutableStateFlow(SheetState())
    val appeal: StateFlow<SheetState> = _appeal.asStateFlow()
    fun resetAppeal() { _appeal.value = SheetState() }

    fun sendAppeal(target: String, id: String, note: String, onDone: () -> Unit) {
        if (_appeal.value.busy) return
        _appeal.value = SheetState(busy = true)
        scope.launch {
            try {
                repo.source.appeal(target, id, note.trim().take(SocialRules.note))
                onDone()
                _appeal.value = SheetState(done = true)
                say(t("Қайта қарау сұралды. Әкімші шешімін хабарламамен айтамыз.", "Пересмотр запрошен. Решение администратора придёт в уведомлениях.", "Review requested. The admin's decision will come in notifications."))
            } catch (e: ApiException) {
                _appeal.value = SheetState(error = repo.failText(e, SocialAction.report, lang()))
            }
        }
    }

    /** «⋯ → Өшіру» on a post */
    fun deletePost(post: SocialPost, onDeleted: () -> Unit) {
        scope.launch {
            try {
                repo.source.remove(post.id)
                say(t("Жазба өшірілді", "Запись удалена", "Post deleted"))
                onDeleted()
            } catch (e: ApiException) { say(e.message) }
        }
    }
}

fun appealedModeration(m: SocialModeration): SocialModeration = m.copy(appeal = "open", canAppeal = false)
