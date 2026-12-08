package kz.siva.app.feature.campus.qa

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.TextRules
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.net.MeResp
import kz.siva.app.platform.urlEncode

/* «Пән бойынша сұрақ-жауап» (FEATURE_COURSEQA). Shapes: backend/internal/community/qa.go (qaQuestion, qaAnswer). */

@Serializable data class QaAuthor(val name: String = "")

@Serializable data class QaQuestion(
    val id: Long = 0, val subject: String = "", val subjectKey: String = "", val facultyOnly: Boolean = false,
    val title: String = "", val body: String = "", val tags: List<String> = emptyList(), val anonymous: Boolean = false,
    val author: QaAuthor? = null, val status: String = "active", val locked: Boolean = false, val lockedReason: String? = null,
    val acceptedAnswerId: Long? = null, val answers: Int = 0, val score: Int = 0, val voted: Boolean = false, val mine: Boolean = false,
    val createdAt: String = "", val authorId: Long? = null,
)

@Serializable data class QaAnswer(
    val id: Long = 0, val body: String = "", val anonymous: Boolean = false, val author: QaAuthor? = null, val score: Int = 0,
    val voted: Boolean = false, val mine: Boolean = false, val accepted: Boolean = false, val createdAt: String = "", val authorId: Long? = null,
)

@Serializable data class QaList(
    val questions: List<QaQuestion> = emptyList(), val subjectKey: String = "", val university: String = "",
    val facultyScoped: Boolean = false, val nextBefore: Long? = null,
)
@Serializable data class QaDetail(val question: QaQuestion = QaQuestion(), val answers: List<QaAnswer> = emptyList())
@Serializable private data class QaCreated(val question: QaQuestion = QaQuestion())

object QaLimits { const val SUBJECT = 80; const val TITLE = 150; const val BODY = 2000; const val ANSWER = 2000; const val TAGS = 5 }

/** the site's parseQaRoute: `` list, `s:<subject>` a subject board, `new[:<subject>]` ask, `<n>` a thread */
sealed interface QaRoute {
    data object Home : QaRoute
    data class Board(val subject: String) : QaRoute
    data class New(val subject: String) : QaRoute
    data class Question(val id: Long) : QaRoute
}

fun parseQaRoute(prm: String?): QaRoute {
    if (prm.isNullOrEmpty()) return QaRoute.Home
    if (prm.isNotEmpty() && prm.all { it in '0'..'9' }) return prm.toLongOrNull()?.let { QaRoute.Question(it) } ?: QaRoute.Home
    if (prm == "new" || prm.startsWith("new:")) return QaRoute.New(prm.drop(4))
    if (prm.startsWith("s:")) return QaRoute.Board(prm.drop(2))
    return QaRoute.Home
}

/** «#Туынды, емтихан» -> [туынды, емтихан]; null when a tag is invalid or there are more than five */
fun parseTags(s: String): List<String>? {
    // no regex: Kotlin/Native rejects the \p{L}\p{N} class the JVM accepts (PatternSyntaxException on iOS)
    fun ok(t: String) = t.length in 2..24 && t.all { it.isLetterOrDigit() || it == '+' || it == '#' || it == '-' }
    val out = ArrayList<String>()
    for (raw in s.split(',', ' ', '\t', '\n', '\r')) {
        val t = raw.trim().removePrefix("#").lowercase()
        if (t.isEmpty()) continue
        if (!ok(t)) return null
        if (t !in out) out += t
    }
    return if (out.size > QaLimits.TAGS) null else out
}

class QaApi(private val api: Api) {
    suspend fun list(subject: String, facultyAll: Boolean, openOnly: Boolean, q: String, before: Long? = null): QaList {
        val qs = buildList {
            if (subject.isNotEmpty()) add("subject=" + urlEncode(subject))
            if (facultyAll) add("faculty=all")
            if (openOnly) add("sort=open")
            if (q.isNotEmpty()) add("q=" + urlEncode(q))
            if (before != null) add("before=$before")
        }.joinToString("&")
        return ApiJson.decodeFromString(QaList.serializer(), api.get("/api/qa/questions" + if (qs.isEmpty()) "" else "?$qs"))
    }

    suspend fun thread(id: Long, userId: Long?): QaDetail =
        ApiJson.decodeFromString(QaDetail.serializer(), api.get("/api/qa/questions/$id" + if (userId != null) "?u=$userId" else ""))

    suspend fun ask(subject: String, title: String, body: String, tags: List<String>, anonymous: Boolean, facultyOnly: Boolean, honesty: Boolean): QaQuestion =
        ApiJson.decodeFromString(QaCreated.serializer(), api.post("/api/qa/questions", buildJsonObject {
            put("subject", subject); put("title", title); put("body", body)
            put("tags", JsonArray(tags.map { JsonPrimitive(it) }))
            put("anonymous", anonymous); put("scope", if (facultyOnly) "faculty" else "university"); put("honesty", honesty)
        })).question

    suspend fun answer(questionId: Long, body: String, anonymous: Boolean) {
        api.post("/api/qa/questions/$questionId/answers", buildJsonObject { put("body", body); put("anonymous", anonymous) })
    }

    suspend fun vote(kind: String, id: Long, up: Boolean) {
        api.post("/api/qa/vote", buildJsonObject { put("kind", kind); put("id", id); put("up", up) })
    }

    suspend fun accept(questionId: Long, answerId: Long?) {
        api.post("/api/qa/questions/$questionId/accept", buildJsonObject { put("answerId", answerId?.let { JsonPrimitive(it) } ?: JsonNull) })
    }

    suspend fun deleteQuestion(id: Long) { api.delete("/api/qa/questions/$id") }
    suspend fun deleteAnswer(id: Long) { api.delete("/api/qa/answers/$id") }
}

data class QaFilters(val subject: String = "", val facultyAll: Boolean = false, val openOnly: Boolean = false, val query: String = "")

class QaListViewModel(private val qa: QaApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<List<QaQuestion>>())
    val state = _state.asStateFlow()
    private val _filters = MutableStateFlow(QaFilters())
    val filters = _filters.asStateFlow()
    private val _more = MutableStateFlow<Long?>(null)
    /** cursor of the next page, null when the list ends */
    val nextBefore = _more.asStateFlow()

    internal fun applySubject(subject: String) { _filters.update { it.copy(subject = subject) } }
    fun setSubject(subject: String) { if (_filters.value.subject != subject || _state.value.data == null) { applySubject(subject); refresh() } }
    fun setFacultyAll(v: Boolean) { _filters.update { it.copy(facultyAll = v) }; refresh() }
    fun toggleOpen() { _filters.update { it.copy(openOnly = !it.openOnly) }; refresh() }
    fun search(q: String) { _filters.update { it.copy(query = q.trim()) }; refresh() }

    fun refresh() { viewModelScope.launch { load() } }
    fun loadMore() { viewModelScope.launch { more() } }

    internal suspend fun load() {
        val f = _filters.value
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { qa.list(f.subject, f.facultyAll, f.openOnly, f.query) }
            .onSuccess { _state.value = Loadable(it.questions, null, false); _more.value = it.nextBefore }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }

    internal suspend fun more() {
        val f = _filters.value
        val cur = _state.value.data ?: return
        val before = _more.value ?: return
        attempt { qa.list(f.subject, f.facultyAll, f.openOnly, f.query, before) }
            .onSuccess { _state.value = Loadable(cur + it.questions, null, false); _more.value = it.nextBefore }
            .onFailure { _state.value = _state.value.copy(error = it.apiError()) }
    }
}

/** what the ask form holds */
data class QaAskForm(
    val subject: String = "", val title: String = "", val body: String = "", val tags: String = "",
    val anonymous: Boolean = false, val facultyOnly: Boolean = false, val honesty: Boolean = false,
)

/** why the form cannot be sent yet: "" = it can */
fun QaAskForm.problem(): String = when {
    parseTags(tags) == null -> "bad_tags"
    TextRules.hasPhoneOrHandle(title + "\n" + body) -> "has_contact"
    else -> ""
}

fun QaAskForm.canSend(): Boolean = problem().isEmpty() && honesty && TextRules.len(title) >= 8 && TextRules.len(subject) >= 2

class QaAskViewModel(private val qa: QaApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _form = MutableStateFlow(QaAskForm())
    val form = _form.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun init(subject: String) { if (_form.value.subject.isEmpty() && _form.value.title.isEmpty()) _form.update { it.copy(subject = subject) } }
    fun edit(f: (QaAskForm) -> QaAskForm) { _form.update(f) }

    fun submit(onCreated: (Long) -> Unit) { viewModelScope.launch { send()?.let(onCreated) } }

    /** the new question's id, or null when it was not sent (the reason is in [error]) */
    internal suspend fun send(): Long? {
        val f = _form.value
        val tags = parseTags(f.tags)
        if (_busy.value || !f.canSend() || tags == null) return null
        _busy.value = true; _error.value = null
        val r = attempt { qa.ask(f.subject.trim(), f.title.trim(), f.body.trim(), tags, f.anonymous, f.facultyOnly, f.honesty) }
        _busy.value = false
        r.onFailure { _error.value = it.apiError().message }
        return r.getOrNull()?.id
    }
}

class QaThreadViewModel(private val qa: QaApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<QaDetail>())
    val state = _state.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    /** an action's failure (vote, accept, delete) in the server's words */
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _answerError = MutableStateFlow<String?>(null)
    val answerError = _answerError.asStateFlow()
    private val _deleted = MutableStateFlow(false)
    val deleted = _deleted.asStateFlow()
    private var id = 0L

    internal fun select(id: Long) { if (this.id != id) { this.id = id; _state.value = Loadable() } }
    fun open(id: Long) { select(id); refresh() }
    fun refresh() { viewModelScope.launch { load() } }
    fun dismissMessage() { _message.value = null }

    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { qa.thread(id, me.value?.user?.id) }
            .onSuccess { _state.value = Loadable(it, null, false) }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }

    private suspend fun act(block: suspend () -> Unit): Boolean {
        _message.value = null
        val r = attempt(block)
        r.onFailure { _message.value = it.apiError().message }
        if (r.isSuccess) load()
        return r.isSuccess
    }

    fun vote(kind: String, itemId: Long, voted: Boolean) { viewModelScope.launch { voteNow(kind, itemId, voted) } }
    internal suspend fun voteNow(kind: String, itemId: Long, voted: Boolean) = act { qa.vote(kind, itemId, !voted) }

    fun accept(answerId: Long?) { viewModelScope.launch { acceptNow(answerId) } }
    internal suspend fun acceptNow(answerId: Long?) = act { qa.accept(id, answerId) }

    fun deleteAnswer(answerId: Long) { viewModelScope.launch { act { qa.deleteAnswer(answerId) } } }
    fun deleteQuestion() { viewModelScope.launch { deleteQuestionNow() } }
    internal suspend fun deleteQuestionNow() {
        _message.value = null
        attempt { qa.deleteQuestion(id) }.onSuccess { _deleted.value = true }.onFailure { _message.value = it.apiError().message }
    }

    /** true when the answer was posted; the text is then cleared by the caller */
    fun answer(body: String, anonymous: Boolean, onDone: () -> Unit) { viewModelScope.launch { if (answerNow(body, anonymous)) onDone() } }
    internal suspend fun answerNow(body: String, anonymous: Boolean): Boolean {
        val t = body.trim()
        if (_busy.value || TextRules.len(t) < 2 || TextRules.hasPhoneOrHandle(t)) return false
        _busy.value = true; _answerError.value = null
        val r = attempt { qa.answer(id, t, anonymous) }
        _busy.value = false
        r.onFailure { _answerError.value = it.apiError().message }
        if (r.isSuccess) load()
        return r.isSuccess
    }
}
