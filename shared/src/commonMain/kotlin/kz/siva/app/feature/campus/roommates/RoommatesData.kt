package kz.siva.app.feature.campus.roommates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.TextRules
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.plusDays
import kz.siva.app.logic.plusMonths
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.net.MeResp
import kotlinx.datetime.LocalDate

/* «Пәтерлес» (FEATURE_ROOMMATES). Shapes: frontend/src/lib/community.ts + backend/internal/community/roommates.go. */

/** the other side's contact: present only after the owner accepted */
@Serializable data class RmContact(val name: String = "", val username: String? = null, val telegramUrl: String? = null, val email: String? = null, val studentVerified: Boolean = false)

@Serializable data class RmListing(
    val id: Long = 0, val kind: String = "looking", val housing: String = "flat", val district: String = "", val budgetMin: Long = 0, val budgetMax: Long = 0,
    val moveIn: String = "", val habits: List<String> = emptyList(), val about: String = "", val sameGender: Boolean = false, val gender: String? = null,
    val university: String = "", val status: String = "active", val createdAt: String = "", val expiresAt: String = "", val mine: Boolean = false,
    val myRequest: String? = null, val common: Int? = null, val studentVerified: Boolean = false,
)
@Serializable data class RmRequest(
    val id: Long = 0, val listingId: Long = 0, val status: String = "pending", val createdAt: String = "", val incoming: Boolean = false,
    val course: Int? = null, val university: String? = null, val listing: RmListing? = null, val contact: RmContact? = null,
)
@Serializable data class RmMe(val gender: String? = null, val listing: RmListing? = null, val requestsToday: Int = 0, val dailyLimit: Int = 10, val blockers: List<String> = emptyList())
@Serializable data class RmListings(val listings: List<RmListing> = emptyList(), val needListing: Boolean = false)
@Serializable data class RmOne(val listing: RmListing = RmListing())
@Serializable data class RmRequests(val requests: List<RmRequest> = emptyList())

object RmLimits { const val DISTRICT = 60; const val ABOUT = 400; const val HABITS = 8; const val BUDGET_MIN = 5000L; const val BUDGET_MAX = 1_000_000L }

val RmHabits = listOf(
    "no_smoking" to Triple("Темекі шекпеймін", "Не курю", "I do not smoke"),
    "smoker" to Triple("Темекі шегемін", "Курю", "I smoke"),
    "early_bird" to Triple("Ерте тұрамын", "Жаворонок", "Early bird"),
    "night_owl" to Triple("Кеш жатамын", "Сова", "Night owl"),
    "quiet" to Triple("Тыныштық", "Тишина", "Quiet"),
    "social" to Triple("Қонақ жиі келеді", "Часто гости", "Guests often"),
    "tidy" to Triple("Тазалық", "Чистота", "Tidy"),
    "pets_ok" to Triple("Үй жануары болса болады", "Можно с питомцем", "Pets are fine"),
    "no_pets" to Triple("Жануарсыз", "Без животных", "No pets"),
    "cooks" to Triple("Үйде тамақ істеймін", "Готовлю дома", "I cook at home"),
    "sport" to Triple("Спорт", "Спорт", "Sport"),
    "studious" to Triple("Көп оқимын", "Много учусь", "I study a lot"),
)
fun habitLabel(key: String, lang: Lang) = RmHabits.firstOrNull { it.first == key }?.second?.let { lang.t(it.first, it.second, it.third) } ?: key
fun kindLabel(kind: String, lang: Lang) = if (kind == "have_room") lang.t("Бөлмем бар, көрші іздеймін", "Есть комната, ищу соседа", "I have a room, looking for a roommate")
    else lang.t("Бірге жалдайық", "Ищу, с кем снять", "Looking for someone to rent with")
fun housingLabel(h: String, lang: Lang) = if (h == "dorm") lang.t("Жатақхана", "Общежитие", "Dorm") else lang.t("Пәтер", "Квартира", "Flat")
fun genderOnlyLabel(g: String, lang: Lang) = if (g == "f") lang.t("Қыздар ғана", "Только девушки", "Girls only") else lang.t("Ұлдар ғана", "Только парни", "Boys only")

/** the site's route: `` home, `new`, `requests`, `<n>` one listing */
sealed interface RmRoute {
    data object Home : RmRoute
    data object New : RmRoute
    data object Requests : RmRoute
    data class Listing(val id: Long) : RmRoute
    data object Unknown : RmRoute
}
fun parseRmRoute(prm: String?): RmRoute = when {
    prm.isNullOrEmpty() -> RmRoute.Home
    prm == "new" -> RmRoute.New
    prm == "requests" -> RmRoute.Requests
    prm.all { it in '0'..'9' } -> prm.toLongOrNull()?.let { RmRoute.Listing(it) } ?: RmRoute.Unknown
    else -> RmRoute.Unknown
}

data class RmDraft(
    val kind: String = "looking", val housing: String = "flat", val district: String = "", val budgetMin: String = "30000", val budgetMax: String = "70000",
    val moveIn: String = "", val habits: List<String> = emptyList(), val about: String = "", val sameGender: Boolean = false,
)

/** the site's rmProblem: "" = fine, else a rule code (see RuleMessages) */
fun rmProblem(d: RmDraft, gender: String?, today: LocalDate = AlmatyDate.today()): String {
    val district = d.district.trim(); val about = d.about.trim()
    if (TextRules.len(district) < 2 || TextRules.len(district) > RmLimits.DISTRICT || TextRules.len(about) > RmLimits.ABOUT) return "bad_text"
    if (TextRules.hasContact(district + "\n" + about)) return "has_contact"
    val min = d.budgetMin.trim().toLongOrNull(); val max = d.budgetMax.trim().toLongOrNull()
    if (min == null || max == null || min < 0 || max < RmLimits.BUDGET_MIN || max > RmLimits.BUDGET_MAX || min > max) return "bad_budget"
    val move = if (AlmatyDate.isYmd(d.moveIn)) LocalDate.parse(d.moveIn) else null
    if (move == null || move < today || move > today.plusMonths(6)) return "bad_move_in"
    if (d.habits.size > RmLimits.HABITS) return "bad_text"
    if (d.sameGender && gender == null) return "need_gender"
    return ""
}

class RoommatesApi(private val api: Api) {
    suspend fun me() = ApiJson.decodeFromString(RmMe.serializer(), api.get("/api/roommates/me"))
    suspend fun list(match: Boolean, kind: String, housing: String): RmListings {
        val qs = buildList { if (match) add("match=1") else { if (kind.isNotEmpty()) add("kind=$kind"); if (housing.isNotEmpty()) add("housing=$housing") } }.joinToString("&")
        return ApiJson.decodeFromString(RmListings.serializer(), api.get("/api/roommates/listings" + if (qs.isEmpty()) "" else "?$qs"))
    }
    suspend fun listing(id: Long) = ApiJson.decodeFromString(RmOne.serializer(), api.get("/api/roommates/listings/$id")).listing
    suspend fun create(d: RmDraft) {
        api.post("/api/roommates/listings", buildJsonObject {
            put("kind", d.kind); put("housing", d.housing); put("district", d.district.trim()); put("budgetMin", d.budgetMin.trim().toLong()); put("budgetMax", d.budgetMax.trim().toLong())
            put("moveIn", d.moveIn); put("habits", JsonArray(d.habits.map { JsonPrimitive(it) })); put("about", d.about.trim()); put("sameGender", d.sameGender)
        })
    }
    suspend fun close(id: Long) { api.post("/api/roommates/listings/$id/close") }
    suspend fun request(id: Long) { api.post("/api/roommates/listings/$id/requests") }
    suspend fun requests() = ApiJson.decodeFromString(RmRequests.serializer(), api.get("/api/roommates/requests")).requests
    suspend fun decide(id: Long, accept: Boolean) { api.post("/api/roommates/requests/$id/decide", buildJsonObject { put("accept", accept) }) }
    suspend fun setGender(g: String?) { api.post("/api/roommates/gender", buildJsonObject { put("gender", g?.let { JsonPrimitive(it) } ?: JsonNull) }) }
}

class RoommatesHomeViewModel(private val rm: RoommatesApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _my = MutableStateFlow(Loadable<RmMe>())
    val my = _my.asStateFlow()
    private val _list = MutableStateFlow(Loadable<RmListings>())
    val list = _list.asStateFlow()
    private val _tab = MutableStateFlow(false)
    /** true = «Маған сай» */
    val match = _tab.asStateFlow()
    private val _kind = MutableStateFlow("")
    val kind = _kind.asStateFlow()
    private val _housing = MutableStateFlow("")
    val housing = _housing.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    internal fun filters(match: Boolean = _tab.value, kind: String = _kind.value, housing: String = _housing.value) { _tab.value = match; _kind.value = kind; _housing.value = housing }
    fun start() { if (_list.value.data == null) refresh() }
    fun setMatch(v: Boolean) { _tab.value = v; refresh() }
    fun setKind(k: String) { _kind.value = k; refresh() }
    fun toggleHousing(h: String) { _housing.value = if (_housing.value == h) "" else h; refresh() }
    fun refresh() { viewModelScope.launch { load() } }

    internal suspend fun load() {
        _list.value = _list.value.copy(loading = true, error = null)
        attempt { rm.me() }.onSuccess { _my.value = Loadable(it, null, false) }.onFailure { _my.value = Loadable(_my.value.data, it.apiError(), false) }
        attempt { rm.list(_tab.value, _kind.value, _housing.value) }
            .onSuccess { _list.value = Loadable(it, null, false) }
            .onFailure { _list.value = Loadable(_list.value.data, it.apiError(), false) }
    }
    private suspend fun act(block: suspend () -> Unit): Boolean {
        _message.value = null
        val r = attempt(block)
        r.onFailure { _message.value = it.apiError().message }
        if (r.isSuccess) load()
        return r.isSuccess
    }
    fun setGender(g: String?) { viewModelScope.launch { setGenderNow(g) } }
    internal suspend fun setGenderNow(g: String?) = act { rm.setGender(g) }
    fun close(id: Long) { viewModelScope.launch { closeNow(id) } }
    internal suspend fun closeNow(id: Long) = act { rm.close(id) }
    /** the request dialog reports its own failure; true = sent */
    suspend fun request(id: Long) { rm.request(id); load() }
}

class RmListingViewModel(private val rm: RoommatesApi, val session: CampusSession) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<RmListing>())
    val state = _state.asStateFlow()
    private var id = 0L
    internal fun select(id: Long) { if (this.id != id) { this.id = id; _state.value = Loadable() } }
    fun open(id: Long) { select(id); viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { rm.listing(id) }.onSuccess { _state.value = Loadable(it, null, false) }.onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
    suspend fun request(listingId: Long) { rm.request(listingId); load() }
}

class RmNewViewModel(private val rm: RoommatesApi, val session: CampusSession) : ViewModel() {
    private val _me = MutableStateFlow(Loadable<RmMe>())
    val my = _me.asStateFlow()
    private val _draft = MutableStateFlow(RmDraft(moveIn = AlmatyDate.today().plusDays(14).toString()))
    val draft = _draft.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _tried = MutableStateFlow(false)
    val tried = _tried.asStateFlow()

    fun edit(f: (RmDraft) -> RmDraft) { _draft.update(f) }
    fun toggleHabit(h: String) { _draft.update { d -> d.copy(habits = if (h in d.habits) d.habits - h else if (d.habits.size >= RmLimits.HABITS) d.habits else d.habits + h) } }
    fun start() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        attempt { rm.me() }.onSuccess { _me.value = Loadable(it, null, false) }.onFailure { _me.value = Loadable(_me.value.data, it.apiError(), false) }
    }
    fun setGender(g: String?) { viewModelScope.launch { attempt { rm.setGender(g) }.onFailure { _error.value = it.apiError().message }; load() } }
    fun submit(onDone: () -> Unit) { viewModelScope.launch { if (send()) onDone() } }
    /** true when the listing was created */
    internal suspend fun send(): Boolean {
        _tried.value = true
        val d = _draft.value
        if (_busy.value || rmProblem(d, _me.value.data?.gender).isNotEmpty()) return false
        _busy.value = true; _error.value = null
        val r = attempt { rm.create(d) }
        _busy.value = false
        r.onFailure { _error.value = it.apiError().message }
        return r.isSuccess
    }
}

class RmRequestsViewModel(private val rm: RoommatesApi, val session: CampusSession) : ViewModel() {
    private val _state = MutableStateFlow(Loadable<List<RmRequest>>())
    val state = _state.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    fun refresh() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { rm.requests() }.onSuccess { _state.value = Loadable(it, null, false) }.onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
    fun decide(id: Long, accept: Boolean) { viewModelScope.launch { decideNow(id, accept) } }
    internal suspend fun decideNow(id: Long, accept: Boolean) {
        _message.value = null
        attempt { rm.decide(id, accept) }.onSuccess { load() }.onFailure { _message.value = it.apiError().message }
    }
}
