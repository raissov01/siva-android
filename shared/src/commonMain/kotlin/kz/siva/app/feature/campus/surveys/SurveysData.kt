package kz.siva.app.feature.campus.surveys

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.urlEncode

/* Surveys (FEATURE_SURVEYS), the student side of «University voice». Shapes: frontend/src/lib/voice.ts. */

@Serializable data class Question(
    val id: String = "", val type: String = "single", val text: String = "", val help: String? = null, val required: Boolean = false,
    val options: List<String>? = null, val max: Int? = null, val minLabel: String? = null, val maxLabel: String? = null, val rows: List<String>? = null,
)
@Serializable data class Survey(
    val id: Long = 0, val university: String = "", val title: String = "", val intro: String = "", val questions: List<Question> = emptyList(),
    val anonymous: Boolean = false, val status: String = "published", val closesAt: String? = null, val done: Boolean = false,
)
@Serializable data class SurveyList(val surveys: List<Survey> = emptyList())
@Serializable data class SurveyOne(val survey: Survey = Survey())
@Serializable data class Award(val xp: Int = 0, val coins: Int = 0)
@Serializable data class SurveySent(val award: Award? = null)

/** an answer as the site keeps it: a number (single / scale), a list (multiple / matrix) or a text */
sealed interface Answer {
    data class Num(val n: Int) : Answer
    data class Many(val v: List<Int>) : Answer
    data class Text(val s: String) : Answer
}

/** is a value a real answer to q (an untouched optional question is not) */
fun isAnswered(q: Question, a: Answer?): Boolean = when (q.type) {
    "single" -> a is Answer.Num && a.n >= 0 && a.n < (q.options?.size ?: 0)
    "multiple" -> a is Answer.Many && a.v.isNotEmpty()
    "scale" -> a is Answer.Num && a.n >= 1 && a.n <= (q.max ?: 5)
    "text" -> a is Answer.Text && a.s.trim().isNotEmpty()
    "matrix" -> a is Answer.Many && if (q.required) a.v.all { it > 0 } else a.v.any { it > 0 }
    else -> false
}

fun canContinue(q: Question, a: Answer?) = !q.required || isAnswered(q, a)

/** the payload the server takes: unanswered optional questions are left out */
fun answersPayload(qs: List<Question>, a: Map<String, Answer>): JsonObject = buildJsonObject {
    for (q in qs) {
        val v = a[q.id] ?: continue
        if (!isAnswered(q, v)) continue
        put(q.id, when (v) {
            is Answer.Num -> JsonPrimitive(v.n)
            is Answer.Many -> JsonArray(v.v.map { JsonPrimitive(it) })
            is Answer.Text -> JsonPrimitive(v.s.trim())
        })
    }
}

fun toggleOption(v: Answer?, i: Int): Answer.Many {
    val cur = (v as? Answer.Many)?.v.orEmpty()
    return Answer.Many(if (i in cur) cur.filter { it != i } else (cur + i).sorted())
}

fun flowPct(i: Int, n: Int) = if (n <= 0) 0 else (minOf(i, n).toDouble() / n * 100).let { kotlin.math.round(it).toInt() }

class SurveysApi(private val api: Api) {
    suspend fun list() = ApiJson.decodeFromString(SurveyList.serializer(), api.get("/api/surveys")).surveys
    suspend fun get(id: Long) = ApiJson.decodeFromString(SurveyOne.serializer(), api.get("/api/surveys/" + urlEncode(id.toString()))).survey
    suspend fun send(id: Long, answers: JsonObject) = ApiJson.decodeFromString(SurveySent.serializer(), api.post("/api/surveys/$id/responses", buildJsonObject { put("answers", answers) }))
}

class SurveyListViewModel(private val surveys: SurveysApi, val session: CampusSession) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<Survey>>())
    val state = _state.asStateFlow()
    fun refresh() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { surveys.list() }.onSuccess { _state.value = Loadable(it, null, false) }.onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
}

class SurveyFlowViewModel(private val surveys: SurveysApi, val session: CampusSession) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<Survey>())
    val state = _state.asStateFlow()
    private val _step = MutableStateFlow(-1)
    /** -1 = the intro, then the question index */
    val step = _step.asStateFlow()
    private val _answers = MutableStateFlow<Map<String, Answer>>(emptyMap())
    val answers = _answers.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _sendError = MutableStateFlow<String?>(null)
    val sendError = _sendError.asStateFlow()
    private val _done = MutableStateFlow<Award?>(null)
    /** set once the answer went through (or the server says it was already sent) */
    val done = _done.asStateFlow()
    private val _finished = MutableStateFlow(false)
    val finished = _finished.asStateFlow()
    private var id = 0L

    internal fun select(id: Long) { if (this.id != id) { this.id = id; _state.value = Loadable(); _step.value = -1; _answers.value = emptyMap(); _done.value = null; _finished.value = false } }
    fun open(id: Long) { select(id); viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { surveys.get(id) }.onSuccess { _state.value = Loadable(it, null, false) }.onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
    fun start() { _step.value = 0 }
    fun back() { _step.update { it - 1 } }
    fun next() { _step.update { it + 1 } }
    fun answer(q: String, a: Answer) { _answers.update { it + (q to a) } }
    fun submit() { viewModelScope.launch { sendNow() } }
    internal suspend fun sendNow() {
        val s = _state.value.data ?: return
        if (_busy.value) return
        _busy.value = true; _sendError.value = null
        val r = attempt { surveys.send(s.id, answersPayload(s.questions, _answers.value)) }
        _busy.value = false
        r.onSuccess { _done.value = it.award ?: Award(); _finished.value = true }
            .onFailure { e -> val ex = e.apiError(); if (ex.code == "already_answered") { _done.value = Award(); _finished.value = true } else _sendError.value = ex.message }
    }
}
