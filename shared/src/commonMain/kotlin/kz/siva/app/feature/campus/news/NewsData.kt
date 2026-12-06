package kz.siva.app.feature.campus.news

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.net.LText
import kz.siva.app.platform.urlEncode
import kotlin.time.Clock
import kotlin.time.Instant

/* «Университет жаңалықтары» (FEATURE_CAMPUS): the read path of the closed feed of one university + the official announcements
   (GET /api/announcements, FEATURE_B2B). Shapes: frontend/src/lib/campusfeed.ts + backend/internal/community/campus.go. Posting, answering,
   voting and polls are writes that need a confirmed student status: they stay on the site. */

@Serializable data class CampusAuthor(val name: String = "")
@Serializable data class PollOption(val idx: Int = 0, val label: String = "", val votes: Int? = null)
@Serializable data class Poll(val options: List<PollOption> = emptyList(), val total: Int? = null, val myVote: Int? = null, val closesAt: String = "", val closed: Boolean = false)
@Serializable data class CampusPost(
    val id: Long = 0, val kind: String = "question", val topic: String = "other", val title: String = "", val body: String = "", val anonymous: Boolean = false,
    val author: CampusAuthor? = null, val status: String = "active", val bestAnswerId: Long? = null, val answers: Int = 0, val score: Int = 0, val voted: Boolean = false,
    val mine: Boolean = false, val editedByMod: Boolean = false, val createdAt: String = "", val poll: Poll? = null, val authorId: Long? = null,
)
@Serializable data class CampusAnswer(
    val id: Long = 0, val body: String = "", val anonymous: Boolean = false, val author: CampusAuthor? = null, val score: Int = 0, val voted: Boolean = false,
    val mine: Boolean = false, val best: Boolean = false, val editedByMod: Boolean = false, val createdAt: String = "", val authorId: Long? = null,
)
@Serializable data class CampusFeed(
    val posts: List<CampusPost> = emptyList(), val pinned: CampusPost? = null, val topics: Map<String, Int> = emptyMap(), val total: Int = 0, val university: String = "",
    val nextBefore: Long? = null, val nextPage: Int? = null,
)
@Serializable data class CampusDetail(val post: CampusPost = CampusPost(), val answers: List<CampusAnswer> = emptyList())
@Serializable data class CampusLimits(val postsPerDay: Int = 0, val answersPerHour: Int = 0)
@Serializable data class CampusMe(
    val signedIn: Boolean = false, val university: String? = null, val member: Boolean = false, val verified: Boolean = false, val canPost: Boolean = false,
    val block: String = "", val rulesAccepted: Boolean = false, val recent: Int = 0, val limits: CampusLimits = CampusLimits(),
)
@Serializable data class Announcement(
    val id: String = "", val university: String = "", val title: LText = LText(), val body: LText = LText(), val url: String = "", val until: String? = null, val publishedAt: String = "",
)
@Serializable data class Announcements(val announcements: List<Announcement> = emptyList())

val CampusTopics = listOf(
    "teachers" to Triple("Оқытушылар", "Преподаватели", "Teachers"), "schedule" to Triple("Кесте", "Расписание", "Schedule"), "dorm" to Triple("Жатақхана", "Общежитие", "Dorm"),
    "events" to Triple("Іс-шара", "Мероприятия", "Events"), "food" to Triple("Тамақ", "Еда", "Food"), "study" to Triple("Оқу", "Учёба", "Study"),
    "work" to Triple("Жұмыс", "Работа", "Work"), "other" to Triple("Басқа", "Другое", "Other"),
)
fun topicLabel(t: String, lang: Lang) = CampusTopics.firstOrNull { it.first == t }?.second?.let { lang.t(it.first, it.second, it.third) } ?: t
fun kindLabel(k: String, lang: Lang) = when (k) {
    "poll" -> lang.t("Сауалнама", "Опрос", "Poll"); "discussion" -> lang.t("Талқылау", "Обсуждение", "Discussion"); else -> lang.t("Сұрақ", "Вопрос", "Question")
}

/** the site's route: `` the feed, `t:<topic>` a topic, `<n>` a post */
sealed interface CampusRoute {
    data class Feed(val topic: String) : CampusRoute
    data class Post(val id: Long) : CampusRoute
    data object Bad : CampusRoute
}
fun parseCampusRoute(prm: String?): CampusRoute {
    val p = prm.orEmpty().trim()
    if (p.isEmpty()) return CampusRoute.Feed("")
    if (p.length <= 15 && p.all { it in '0'..'9' }) return p.toLongOrNull()?.takeIf { it > 0 }?.let { CampusRoute.Post(it) } ?: CampusRoute.Bad
    if (p.startsWith("t:") && CampusTopics.any { it.first == p.drop(2) }) return CampusRoute.Feed(p.drop(2))
    return CampusRoute.Bad
}

fun pollPercent(votes: Int?, total: Int?): Int = if (votes == null || votes == 0 || total == null || total == 0) 0 else kotlin.math.round(votes.toDouble() / total * 100).toInt()
/** results are visible once the viewer voted, the poll closed, or the server sent the counts (the author) */
fun pollShowsResults(p: Poll) = p.total != null && (p.myVote != null || p.closed || p.options.all { it.votes != null })
fun pollClosed(p: Poll, now: Instant = Clock.System.now()) = p.closed || runCatching { Instant.parse(p.closesAt) <= now }.getOrDefault(false)

class CampusApi(private val api: Api) {
    suspend fun me() = ApiJson.decodeFromString(CampusMe.serializer(), api.get("/api/campus/me"))
    suspend fun feed(topic: String, top: Boolean, before: Long? = null, page: Int? = null): CampusFeed {
        val qs = buildList { if (topic.isNotEmpty()) add("topic=" + urlEncode(topic)); if (top) add("sort=top"); if (before != null) add("before=$before"); if (page != null) add("page=$page") }.joinToString("&")
        return ApiJson.decodeFromString(CampusFeed.serializer(), api.get("/api/campus/posts" + if (qs.isEmpty()) "" else "?$qs"))
    }
    suspend fun post(id: Long) = ApiJson.decodeFromString(CampusDetail.serializer(), api.get("/api/campus/posts/$id"))
    suspend fun announcements() = ApiJson.decodeFromString(Announcements.serializer(), api.get("/api/announcements")).announcements
}

class CampusFeedViewModel(private val campus: CampusApi, val session: CampusSession) : ViewModel() {
    private val _me = MutableStateFlow(Loadable<CampusMe>())
    val me = _me.asStateFlow()
    private val _feed = MutableStateFlow(Loadable<CampusFeed>())
    val feed = _feed.asStateFlow()
    private val _posts = MutableStateFlow<List<CampusPost>>(emptyList())
    /** the posts loaded so far (pages appended) */
    val posts = _posts.asStateFlow()
    private val _next = MutableStateFlow<Pair<Long?, Int?>?>(null)
    val hasMore = MutableStateFlow(false)
    private val _topic = MutableStateFlow("")
    val topic = _topic.asStateFlow()
    private val _top = MutableStateFlow(false)
    val top = _top.asStateFlow()
    private val _news = MutableStateFlow<List<Announcement>>(emptyList())
    val announcements = _news.asStateFlow()

    internal fun start0(topic: String, top: Boolean) { _topic.value = topic; _top.value = top }
    fun start(topic: String) { _topic.value = topic; viewModelScope.launch { loadMe(); loadFeed(); loadNews() } }
    fun setTopic(t: String) { _topic.value = t; viewModelScope.launch { loadFeed() } }
    fun setTop(v: Boolean) { _top.value = v; viewModelScope.launch { loadFeed() } }
    fun more() { viewModelScope.launch { moreNow() } }

    internal suspend fun loadMe() {
        attempt { campus.me() }.onSuccess { _me.value = Loadable(it, null, false) }.onFailure { _me.value = Loadable(_me.value.data, it.apiError(), false) }
    }
    internal suspend fun loadNews() { attempt { campus.announcements() }.onSuccess { _news.value = it } }
    internal suspend fun loadFeed() {
        _feed.value = _feed.value.copy(loading = true, error = null)
        attempt { campus.feed(_topic.value, _top.value) }
            .onSuccess { _feed.value = Loadable(it, null, false); _posts.value = it.posts; _next.value = it.nextBefore to it.nextPage; hasMore.value = (if (_top.value) it.nextPage else it.nextBefore) != null }
            .onFailure { _feed.value = Loadable(_feed.value.data, it.apiError(), false) }
    }
    internal suspend fun moreNow() {
        val n = _next.value ?: return
        val r = attempt { if (_top.value) campus.feed(_topic.value, true, page = n.second) else campus.feed(_topic.value, false, before = n.first) }
        r.onSuccess { _posts.update { cur -> cur + it.posts }; _next.value = it.nextBefore to it.nextPage; hasMore.value = (if (_top.value) it.nextPage else it.nextBefore) != null }
            .onFailure { _feed.value = _feed.value.copy(error = it.apiError()) }
    }
}

class CampusPostViewModel(private val campus: CampusApi, val session: CampusSession) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<CampusDetail>())
    val state = _state.asStateFlow()
    private var id = 0L
    internal fun select(id: Long) { if (this.id != id) { this.id = id; _state.value = Loadable() } }
    fun open(id: Long) { select(id); viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { campus.post(id) }.onSuccess { _state.value = Loadable(it, null, false) }.onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
}
