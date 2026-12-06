package kz.siva.app.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.net.ApiException

data class CommentsState(val key: String, val items: List<SocialComment> = emptyList(), val error: ApiException? = null) {
    val tree: List<CommentNode> by lazy { buildTree(items) }
}

data class PostUi(
    val avail: SocialAvail = SocialAvail.Unknown,
    val post: SocialPost? = null,
    val error: ApiException? = null,
    val off: Boolean = false,
    /** the post's own answer carries the variant; until it arrives, the one the app already knows */
    val variant: String? = null,
    val sort: String = "top",
    val comments: CommentsState? = null,
    val writable: Boolean = true,
    val signedIn: Boolean = false,
    val deleted: Boolean = false,
    /** the comment box being sent ("" = the root box, else the parent id) */
    val sending: String? = null,
    val commentError: Pair<String, String>? = null,
)

/** /feed?id=<uuid> (social.tsx PostPage + Comments): the post with its threaded comments (top / new), replies, reactions
    of the viewer's variant, delete own, report, mute, appeal, the poll; «opened» is logged for the personalized tab. */
class SocialPostViewModel(private val repo: SocialRepository, private val lang: () -> Lang) : ViewModel() {
    private val _ui = MutableStateFlow(PostUi())
    val ui: StateFlow<PostUi> = _ui.asStateFlow()
    /** a write answered `consent_required` (the screen opens the app's consent screen) */
    val consentRequired = repo.consentRequired
    val actions = SocialActions(repo, viewModelScope, lang) { id, f -> val p = _ui.value.post; if (p != null && p.id == id) _ui.value = _ui.value.copy(post = f(p)) }
    private var id = ""
    private var rev = 0
    private var own: String? = null
    private var logged = false
    private var commentsJob: Job? = null

    init { viewModelScope.launch { repo.variant.collect { v -> _ui.value = _ui.value.copy(variant = own ?: v) } } }

    fun open(postId: String, force: Boolean = false) {
        if (postId == id && !force && _ui.value.post != null) return
        id = postId
        viewModelScope.launch {
            val a = repo.ensure(force)
            _ui.value = _ui.value.copy(avail = a, writable = repo.writable, signedIn = repo.signedIn.value, error = null)
            if (a !is SocialAvail.On) return@launch
            try {
                val r = repo.source.post(postId)
                repo.rememberVariant(r.reactionVariant)
                own = r.reactionVariant?.takeIf { Variants.isVariant(it) }
                val p = r.post ?: throw ApiException(404, "not_found", "")
                _ui.value = _ui.value.copy(post = p, variant = own ?: repo.variant.value, off = false, error = null)
                // the personalized tab learns «this post was opened» (the server ignores it with personalization off)
                if (repo.rec && !logged && !p.my.isAuthor && p.status == "published") {
                    logged = true
                    repo.sendImpressions(SocialRepository.viewSessionId(), listOf(ImpressionItem(p.id, 0, true)), "post")
                }
                loadComments()
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(error = e, off = e.status == 404)
            }
        }
    }

    fun retry() = open(id, force = true)

    private fun loadComments() {
        val p = _ui.value.post ?: return
        val sort = _ui.value.sort
        val key = "${p.id}|$sort|$rev"
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            try {
                val r = repo.source.comments(p.id, sort)
                repo.rememberVariant(r.reactionVariant)
                _ui.value = _ui.value.copy(comments = CommentsState(key, r.comments))
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(comments = CommentsState(key, error = e))
            }
        }
    }

    fun reloadComments() { rev++; _ui.value = _ui.value.copy(comments = null); loadComments() }
    fun setSort(s: String) { if (s == _ui.value.sort) return; _ui.value = _ui.value.copy(sort = s, comments = null); loadComments() }

    private fun patchComment(cid: String, f: (SocialComment) -> SocialComment) {
        val c = _ui.value.comments ?: return
        _ui.value = _ui.value.copy(comments = c.copy(items = c.items.map { if (it.id == cid) f(it) else it }))
    }
    private fun onCount(d: Int) { val p = _ui.value.post ?: return; _ui.value = _ui.value.copy(post = p.copy(counts = p.counts.copy(comments = maxOf(0, p.counts.comments + d)))) }

    fun react(a: ReactAction) { val p = _ui.value.post ?: return; actions.reactPost(p, a) }
    fun reactComment(c: SocialComment, a: ReactAction) = actions.reactComment(c, a) { cid, f -> patchComment(cid, f) }
    fun pollVote(optionId: Long) { val p = _ui.value.post ?: return; actions.pollVote(p, optionId) }
    fun markAppealed() { val p = _ui.value.post ?: return; p.moderation?.let { _ui.value = _ui.value.copy(post = p.copy(moderation = appealedModeration(it))) } }
    fun markCommentAppealed(cid: String) = patchComment(cid) { c -> c.moderation?.let { c.copy(moderation = appealedModeration(it)) } ?: c }
    fun deletePost() { val p = _ui.value.post ?: return; actions.deletePost(p) { _ui.value = _ui.value.copy(deleted = true) } }
    fun mutePostAuthor() {
        val p = _ui.value.post ?: return
        actions.mute(p.id, null, p.author.type == "channel", hidden = {}, restored = {})
    }

    /** sends a comment ("" parent = the root box); `onDone` clears the box */
    fun comment(body: String, parentId: String?, onDone: () -> Unit) {
        val p = _ui.value.post ?: return
        val text = body.trim()
        val n = text.length
        if (_ui.value.sending != null || n < 1 || n > SocialRules.comment) return
        val box = parentId ?: ""
        _ui.value = _ui.value.copy(sending = box, commentError = null)
        viewModelScope.launch {
            try {
                val c = repo.source.comment(p.id, text, parentId).comment ?: throw ApiException(200, "bad_shape", "Bad answer")
                val cs = _ui.value.comments
                if (cs != null) _ui.value = _ui.value.copy(comments = cs.copy(items = cs.items + c))
                // the post's counter counts published comments only (a held one waits for the moderator)
                if (c.status == "published") onCount(1)
                onDone()
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(commentError = box to repo.failText(e, SocialAction.comment, lang()))
            } finally { _ui.value = _ui.value.copy(sending = null) }
        }
    }

    fun deleteComment(c: SocialComment) {
        viewModelScope.launch {
            try {
                repo.source.removeComment(c.id)
                actions.say(lang().t("Пікір өшірілді", "Комментарий удалён", "Comment deleted"))
                if (c.status == "published") onCount(-1)
                reloadComments()
            } catch (e: ApiException) { actions.say(e.message) }
        }
    }

    fun muteCommentAuthor(c: SocialComment) = actions.mute(null, c.id, false, hidden = { reloadComments() }, restored = { reloadComments() })
}
