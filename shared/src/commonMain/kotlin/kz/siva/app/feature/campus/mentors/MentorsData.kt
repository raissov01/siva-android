package kz.siva.app.feature.campus.mentors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.net.MeResp

/* Mentors (FEATURE_MENTORS). Shapes: docs/api/mentors.md + frontend/src/lib/mentors.ts. The site has no public mentor list: it is a
   request/matching service (a student asks, an administrator pairs). Native: ask, withdraw, my pairs, check-ins, end, report, pause. */

@Serializable data class MentorStats(val university: String = "", val mentors: Int = 0, val freeMentors: Int = 0, val waiting: Int = 0, val typicalDays: Double? = null)
@Serializable data class MentorRequest(val id: Long = 0, val need: String = "", val goal: String = "", val expect: String = "any", val status: String = "waiting", val createdAt: String = "", val matchedAt: String? = null)
@Serializable data class GroupMeeting(val id: String = "", val title: String = "", val startsAt: String = "", val place: String = "", val online: Boolean = false, val url: String = "")
@Serializable data class MentorMeSummary(val isAdult: Boolean? = null, val request: MentorRequest? = null, val mentorStatus: String? = null)
@Serializable data class MentorSummary(val university: String? = null, val stats: MentorStats? = null, val me: MentorMeSummary? = null, val groupMeetings: List<GroupMeeting> = emptyList())
@Serializable data class MentorProfile(
    val userId: Long = 0, val university: String = "", val areas: List<String> = emptyList(), val format: String = "both", val capacity: Int = 0, val groupCapacity: Int = 0,
    val about: String = "", val alumni: Boolean = false, val status: String = "pending", val approvedAt: String? = null, val activePairs: Int = 0, val badge: Boolean = false,
)
@Serializable data class MentorMe(val mentor: MentorProfile? = null)
@Serializable data class Partner(val id: Long = 0, val name: String = "", val university: String = "", val faculty: String = "", val username: String? = null)
@Serializable data class MentorPair(
    val id: Long = 0, val role: String = "mentee", val need: String = "", val university: String = "", val startedAt: String = "", val continuedAt: String? = null,
    val endedAt: String? = null, val endReason: String? = null, val myScore: Int? = null, val partner: Partner = Partner(), val due: List<String> = emptyList(),
)
@Serializable data class Pairs(val pairs: List<MentorPair> = emptyList())
@Serializable data class RequestCreated(val request: MentorRequest = MentorRequest(), val groupOnly: Boolean = false, val offerGroup: Boolean = false)
@Serializable data class CheckinResult(val ok: Boolean = false, val offerRematch: Boolean = false, val continued: Boolean = false, val ended: Boolean = false)

val MentorNeeds = listOf(
    Triple("adaptation", "Бейімделу: жатақхана, құжаттар", "Адаптация: общежитие, документы") to "Adaptation: dorm, documents",
    Triple("study", "Оқу", "Учёба") to "Study",
    Triple("career", "Мансап", "Карьера") to "Career",
    Triple("life", "Тұрмыс", "Быт") to "Daily life",
)
val MentorExpects = listOf(
    Triple("one_on_one", "Жеке ментор", "Личный ментор") to "A personal mentor",
    Triple("group", "Топтық кездесу", "Групповая встреча") to "A group meeting",
    Triple("any", "Кез келгені", "Любой вариант") to "Any option",
)
val MentorFormats = listOf(
    Triple("one_on_one", "Тек жеке", "Только лично") to "One to one only",
    Triple("group", "Тек топтық", "Только группы") to "Groups only",
    Triple("both", "Екеуі де", "Оба формата") to "Both",
)
val PairReportReasons = listOf(
    Triple("disrespect", "Құрметсіздік", "Неуважение") to "Disrespect",
    Triple("money", "Ақша не қаржылық дерек сұрады", "Просил(а) деньги или финансовые данные") to "Asked for money or financial data",
    Triple("unsafe_meeting", "Қауіпті кездесу орны", "Небезопасное место встречи") to "Unsafe meeting place",
    Triple("no_show", "Келмеді / жауап бермейді", "Не приходит / не отвечает") to "Does not show up or answer",
    Triple("other", "Басқа", "Другое") to "Other",
)
fun labelOf(list: List<Pair<Triple<String, String, String>, String>>, key: String, lang: Lang): String =
    list.firstOrNull { it.first.first == key }?.let { lang.t(it.first.second, it.first.third, it.second) } ?: key

/** the site's route: `` home, `me` my mentoring and pairs, `become` (stays on the site) */
sealed interface MentorsRoute {
    data object Home : MentorsRoute
    data object Me : MentorsRoute
    data object Become : MentorsRoute
    data object Unknown : MentorsRoute
}
fun parseMentorsRoute(prm: String?): MentorsRoute = when (prm.orEmpty()) { "" -> MentorsRoute.Home; "me" -> MentorsRoute.Me; "become" -> MentorsRoute.Become; else -> MentorsRoute.Unknown }

class MentorsApi(private val api: Api) {
    suspend fun summary(userId: Long?) = ApiJson.decodeFromString(MentorSummary.serializer(), api.get("/api/mentors/summary" + if (userId != null) "?u=$userId" else ""))
    suspend fun ask(need: String, goal: String, expect: String) = ApiJson.decodeFromString(RequestCreated.serializer(),
        api.post("/api/mentors/requests", buildJsonObject { put("need", need); put("goal", goal); put("expect", expect) }))
    suspend fun withdraw() { api.post("/api/mentors/requests/close") }
    suspend fun me() = ApiJson.decodeFromString(MentorMe.serializer(), api.get("/api/mentors/me")).mentor
    suspend fun setStatus(status: String) { api.patch("/api/mentors/me", buildJsonObject { put("status", status) }) }
    suspend fun pairs() = ApiJson.decodeFromString(Pairs.serializer(), api.get("/api/mentors/pairs")).pairs
    suspend fun checkin(id: Long, body: JsonObject) = ApiJson.decodeFromString(CheckinResult.serializer(), api.post("/api/mentors/pairs/$id/checkin", body))
    suspend fun end(id: Long, reason: String, score: Int, rematch: Boolean) { api.post("/api/mentors/pairs/$id/end", buildJsonObject {
        if (rematch) put("rematch", true) else { put("reason", reason.trim()); if (score > 0) put("score", score) } }) }
    suspend fun score(id: Long, score: Int) { api.post("/api/mentors/pairs/$id/score", buildJsonObject { put("score", score) }) }
    suspend fun report(id: Long, reason: String, text: String, endPair: Boolean) { api.post("/api/mentors/pairs/$id/report", buildJsonObject { put("reason", reason); put("text", text.trim()); put("endPair", endPair) }) }
}

class MentorsHomeViewModel(private val mentors: MentorsApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<MentorSummary>())
    val state = _state.asStateFlow()
    private val _need = MutableStateFlow("")
    val need = _need.asStateFlow()
    private val _goal = MutableStateFlow("")
    val goal = _goal.asStateFlow()
    private val _expect = MutableStateFlow("any")
    val expect = _expect.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _after = MutableStateFlow<RequestCreated?>(null)
    val after = _after.asStateFlow()

    fun setNeed(v: String) { _need.value = v }
    fun setGoal(v: String) { _goal.value = v.take(300) }
    fun setExpect(v: String) { _expect.value = v }
    fun start() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { mentors.summary(me.value?.user?.id) }
            .onSuccess { _state.value = Loadable(it, null, false) }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
    fun submit() { viewModelScope.launch { submitNow() } }
    internal suspend fun submitNow() {
        val s = _state.value.data
        if (_busy.value || _need.value.isEmpty()) return
        val minor = s?.me?.isAdult != true && s?.me != null
        _busy.value = true; _error.value = null
        val r = attempt { mentors.ask(_need.value, _goal.value.trim(), if (minor) "group" else _expect.value) }
        _busy.value = false
        r.onSuccess { _after.value = it; load() }.onFailure { _error.value = it.apiError().message }
    }
    fun withdraw() { viewModelScope.launch { withdrawNow() } }
    internal suspend fun withdrawNow() {
        _busy.value = true; _error.value = null
        attempt { mentors.withdraw() }.onSuccess { _after.value = null; load() }.onFailure { _error.value = it.apiError().message }
        _busy.value = false
    }
}

class MentorsMeViewModel(private val mentors: MentorsApi, val session: CampusSession) : ViewModel() {
    private val _mentor = MutableStateFlow(Loadable<MentorProfile?>())
    val mentor = _mentor.asStateFlow()
    private val _pairs = MutableStateFlow(Loadable<List<MentorPair>>())
    val pairs = _pairs.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    /** a failure in the server's words, or a short confirmation */
    val message = _message.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()
    private val _rematchFor = MutableStateFlow(0L)
    /** the pair for which the blame-free «find another mentor?» offer is shown */
    val rematchFor = _rematchFor.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    fun refresh() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        attempt { mentors.me() }.onSuccess { _mentor.value = Loadable(it, null, false) }.onFailure { _mentor.value = Loadable(_mentor.value.data, it.apiError(), false) }
        attempt { mentors.pairs() }.onSuccess { _pairs.value = Loadable(it, null, false) }.onFailure { _pairs.value = Loadable(_pairs.value.data, it.apiError(), false) }
    }
    /** runs a write; on success reloads and shows [ok] (or the block's own text), on failure shows the server's message */
    private suspend fun act(ok: String?, reload: Boolean = true, block: suspend () -> String?): Boolean {
        _busy.value = true; _message.value = null; _failed.value = false
        val r = attempt(block)
        _busy.value = false
        r.onFailure { _message.value = it.apiError().message; _failed.value = true }
        if (r.isSuccess) { (r.getOrNull() ?: ok)?.let { _message.value = it }; if (reload) load() }
        return r.isSuccess
    }
    fun togglePause(m: MentorProfile, resumed: String, paused: String) { viewModelScope.launch { togglePauseNow(m, resumed, paused) } }
    internal suspend fun togglePauseNow(m: MentorProfile, resumed: String, paused: String) =
        act(if (m.status == "paused") resumed else paused) { mentors.setStatus(if (m.status == "paused") "approved" else "paused"); null }
    fun checkin3(p: MentorPair, met: Boolean, score: Int, thanks: String) { viewModelScope.launch { checkin3Now(p, met, score, thanks) } }
    internal suspend fun checkin3Now(p: MentorPair, met: Boolean, score: Int, thanks: String) {
        var offer = false
        val ok = act(thanks, reload = false) {
            val r = mentors.checkin(p.id, buildJsonObject { put("kind", "check3"); put("met", met); if (score > 0) put("score", score) })
            offer = r.offerRematch; null
        }
        if (ok) { if (offer) _rematchFor.value = p.id else load() }
    }
    fun rematch(p: MentorPair, done: String) { viewModelScope.launch { rematchNow(p, done) } }
    internal suspend fun rematchNow(p: MentorPair, done: String) { if (act(done) { mentors.end(p.id, "", 0, rematch = true); null }) _rematchFor.value = 0 }
    fun month(p: MentorPair, cont: Boolean, continued: String, saved: String, closed: String) { viewModelScope.launch { monthNow(p, cont, continued, saved, closed) } }
    internal suspend fun monthNow(p: MentorPair, cont: Boolean, continued: String, saved: String, closed: String) {
        act(null) {
            val r = mentors.checkin(p.id, buildJsonObject { put("kind", "month"); put("continue", cont) })
            if (!cont || r.ended) closed else if (r.continued) continued else saved
        }
    }
    fun score(p: MentorPair, n: Int, thanks: String) { viewModelScope.launch { scoreNow(p, n, thanks) } }
    internal suspend fun scoreNow(p: MentorPair, n: Int, thanks: String) = act(thanks) { mentors.score(p.id, n); null }
    fun end(p: MentorPair, reason: String, score: Int, done: String) { viewModelScope.launch { endNow(p, reason, score, done) } }
    internal suspend fun endNow(p: MentorPair, reason: String, score: Int, done: String) = act(done) { mentors.end(p.id, reason, score, rematch = false); null }
    /** throws ApiException so the report dialog can show it */
    suspend fun report(p: MentorPair, reason: String, text: String, endPair: Boolean) { mentors.report(p.id, reason, text, !(p.endedAt != null) && endPair); load() }
}
