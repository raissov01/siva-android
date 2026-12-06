package kz.siva.app.feature.social

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kz.siva.app.data.ContentSource
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.ApiException
import kz.siva.app.net.Content
import kz.siva.app.platform.nowMs

data class ForYouUi(
    val loading: Boolean = true,
    val items: List<FeedItem> = emptyList(),
    /** null = «Барлығы» */
    val filter: FeedGroup? = null,
    val shown: Int = FOR_YOU_PAGE,
    val hideSeen: Boolean = false,
    /** the profile behind the match is filled enough (the web's useRankInput); false shows the «fill the profile» hint */
    val ranked: Boolean = false,
    val error: ApiException? = null,
    val refreshing: Boolean = false,
) {
    val list: List<FeedItem> get() = filterFeed(items, filter)
    val page: List<FeedItem> get() = list.take(shown)
}

const val FOR_YOU_PAGE = 20

/** «Саған сай» (components/views/feed.tsx FeedScreen over lib/feed.ts): opportunities, vacancies and events of the app's
    /api/content copy (read-only, through ContentSource) in one ranked list, study items first; chips per group,
    «Көрілгенді жасыру» with the device's seen marks, 20 at a time.

    The per-profile match (lib/foryou.ts scoreItem) needs what the web reads from its own profile store: skills, city,
    saved searches and a profile at least half filled (profileFill over name, email, about, experience, skills, credits,
    certificates, English). The app keeps none of these, so `rank` is null, exactly as on the web for a half-empty
    profile: the order is then academic first, then the nearer deadline, without a reason line. */
class ForYouViewModel(private val content: ContentSource, private val repo: SocialRepository) : ViewModel() {
    private val _ui = MutableStateFlow(ForYouUi())
    val ui: StateFlow<ForYouUi> = _ui.asStateFlow()
    private val seen = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val hide = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            seen.value = repo.seen()
            hide.value = repo.hideSeenOn()
            combine(content.content, seen, hide, content.error) { c, s, h, e -> Quad(c, s, h, e) }.collect { (c, s, h, e) ->
                _ui.value = _ui.value.copy(loading = c.source == "loading", items = items(c, s, h), hideSeen = h, error = e, ranked = false)
            }
        }
        viewModelScope.launch { content.refreshing.collect { r -> _ui.value = _ui.value.copy(refreshing = r) } }
    }

    private data class Quad(val c: Content, val s: Map<String, Long>, val h: Boolean, val e: ApiException?)

    private fun items(c: Content, s: Map<String, Long>, h: Boolean): List<FeedItem> =
        feedItems(FeedInput(c.opportunities, c.jobs, c.events, today = AlmatyDate.today().toString(), rank = null, seen = s, hideSeen = h))

    fun pick(f: FeedGroup?) { if (f != _ui.value.filter) _ui.value = _ui.value.copy(filter = f, shown = FOR_YOU_PAGE) }
    fun more() { _ui.value = _ui.value.copy(shown = _ui.value.shown + FOR_YOU_PAGE) }
    fun toggleHideSeen() { val v = !hide.value; hide.value = v; viewModelScope.launch { repo.setHideSeen(v) } }
    fun refresh() { viewModelScope.launch { content.refresh() } }

    /** the student opened an item: it counts as seen (an event never does, as on the web) */
    fun opened(x: FeedItem) {
        if (x.kind == "event") return
        val m = seen.value + (x.id to nowMs())
        seen.value = m
        viewModelScope.launch { repo.putSeen(m) }
    }
}
