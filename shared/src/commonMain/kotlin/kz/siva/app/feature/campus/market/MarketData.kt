package kz.siva.app.feature.campus.market

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.CampusSession
import kz.siva.app.feature.campus.Loadable
import kz.siva.app.feature.campus.apiError
import kz.siva.app.feature.campus.attempt
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.net.MeResp
import kz.siva.app.platform.urlEncode

/* «Отдам даром» (FEATURE_MARKET). Shapes: docs/api/market.md + backend/internal/market (the production list is empty, so
   items in the tests are written from that document). */

@Serializable data class MarketAuthor(val name: String = "", val username: String? = null, val telegramUrl: String? = null)

@Serializable data class MarketItem(
    val id: Long = 0, val title: String = "", val desc: String = "", val category: String = "other", val condition: String = "used",
    val university: String = "", val photos: List<String> = emptyList(), val status: String = "active", val hiddenReason: String? = null,
    val createdAt: String = "", val expiresAt: String = "", val givenAt: String? = null, val daysAgo: Int = 0, val mine: Boolean = false,
    val pickup: String? = null, val pickupHint: String = "", val author: MarketAuthor? = null,
    /** "minor": the viewer is under 18 or the age is not confirmed, so the contact is hidden */
    val contactHidden: String? = null, val studentVerified: Boolean = false,
)

@Serializable data class MarketSeason(val from: String = "", val to: String = "", val active: Boolean = false)
@Serializable data class MarketList(val items: List<MarketItem> = emptyList(), val university: String = "", val season: MarketSeason? = null, val nextBefore: Long? = null)
@Serializable data class MarketOne(val item: MarketItem = MarketItem())
@Serializable data class MarketMe(
    val canPublish: Boolean = false, val blockers: List<String> = emptyList(), val rulesAccepted: Boolean = false, val hasUsername: Boolean = false,
    val banUntil: String? = null, val today: Int = 0, val dailyLimit: Int = 3,
)
@Serializable data class MarketCreated(val item: MarketItem = MarketItem(), val pending: Boolean = false)
@Serializable data class MarketReported(val alreadyReported: Boolean = false, val hidden: Boolean = false)
@Serializable data class MarketGiven(val ok: Boolean = false, val badgeAwarded: Boolean = false)
@Serializable data class MarketMine(val items: List<MarketItem> = emptyList())

object MarketLimits { const val TITLE = 60; const val DESC = 300; const val PICKUP = 120; const val PHOTOS = 3 }

/** [key, kk, ru, en] */
data class Label(val key: String, val kk: String, val ru: String, val en: String) { fun t(l: Lang) = l.t(kk, ru, en) }

val MarketCats = listOf(
    Label("books", "Кітап, конспект", "Книги, конспекты", "Books, notes"),
    Label("dorm", "Жатақхана, тұрмыс", "Общежитие, быт", "Dorm, household"),
    Label("tech", "Техника", "Техника", "Electronics"),
    Label("clothes", "Киім", "Одежда", "Clothes"),
    Label("sport", "Спорт", "Спорт", "Sport"),
    Label("other", "Басқа", "Другое", "Other"),
)
val MarketConditions = listOf(
    Label("new", "Жаңа", "Новое", "New"),
    Label("good", "Жақсы", "Хорошее", "Good"),
    Label("used", "Қолданылған", "Б/у", "Used"),
)
val MarketReportReasons = listOf(
    Label("selling", "Сатып жатыр", "Продаёт", "Is selling"),
    Label("prohibited", "Тыйым салынған зат", "Запрещённая вещь", "Prohibited item"),
    Label("scam", "Алаяқтық", "Мошенничество", "Fraud"),
    Label("other", "Басқа", "Другое", "Other"),
)
fun labelOf(list: List<Label>, key: String, lang: Lang) = list.firstOrNull { it.key == key }?.t(lang) ?: key

/** the site's route: `` grid, `new`, `mine`, `<n>` an item */
sealed interface MarketRoute {
    data object Grid : MarketRoute
    data object New : MarketRoute
    data object Mine : MarketRoute
    data class Item(val id: Long) : MarketRoute
    data object Unknown : MarketRoute
}

fun parseMarketRoute(prm: String?): MarketRoute = when {
    prm.isNullOrEmpty() -> MarketRoute.Grid
    prm == "new" -> MarketRoute.New
    prm == "mine" -> MarketRoute.Mine
    prm.all { it in '0'..'9' } -> prm.toLongOrNull()?.let { MarketRoute.Item(it) } ?: MarketRoute.Unknown
    else -> MarketRoute.Unknown
}

class MarketApi(private val api: Api) {
    suspend fun list(allUniversities: Boolean, category: String, condition: String, before: Long? = null, q: String = ""): MarketList {
        val qs = buildList {
            if (allUniversities) add("university=all")
            if (category.isNotEmpty()) add("category=$category")
            if (condition.isNotEmpty()) add("condition=$condition")
            if (q.isNotEmpty()) add("q=" + urlEncode(q.take(64)))
            if (before != null) add("before=$before")
        }.joinToString("&")
        return ApiJson.decodeFromString(MarketList.serializer(), api.get("/api/market/items" + if (qs.isEmpty()) "" else "?$qs"))
    }

    suspend fun item(id: Long, userId: Long?): MarketItem =
        ApiJson.decodeFromString(MarketOne.serializer(), api.get("/api/market/items/$id" + if (userId != null) "?u=$userId" else "")).item

    suspend fun me(): MarketMe = ApiJson.decodeFromString(MarketMe.serializer(), api.get("/api/market/me"))
    suspend fun acceptRules() { api.post("/api/market/rules/accept") }
    suspend fun mine(): List<MarketItem> = ApiJson.decodeFromString(MarketMine.serializer(), api.get("/api/market/mine")).items

    suspend fun publish(title: String, desc: String, category: String, condition: String, pickup: String, photos: List<String> = emptyList()): MarketCreated =
        ApiJson.decodeFromString(MarketCreated.serializer(), api.post("/api/market/items", buildJsonObject {
            put("title", title); put("desc", desc); put("category", category); put("condition", condition); put("pickup", pickup)
            put("photos", JsonArray(photos.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        }))

    suspend fun setStatus(id: Long, status: String) {
        api.patch("/api/market/items/$id", buildJsonObject { put("status", status) })
    }
    suspend fun given(id: Long): MarketGiven = ApiJson.decodeFromString(MarketGiven.serializer(), api.post("/api/market/items/$id/given"))
    suspend fun extend(id: Long) { api.post("/api/market/items/$id/extend") }
    suspend fun delete(id: Long) { api.delete("/api/market/items/$id") }
    suspend fun report(id: Long, reason: String, text: String): MarketReported =
        ApiJson.decodeFromString(MarketReported.serializer(), api.post("/api/market/items/$id/report", buildJsonObject { put("reason", reason); put("text", text) }))
}

data class MarketFilters(val allUniversities: Boolean = false, val category: String = "", val condition: String = "")

class MarketGridViewModel(private val market: MarketApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<List<MarketItem>>())
    val state = _state.asStateFlow()
    private val _filters = MutableStateFlow(MarketFilters())
    val filters = _filters.asStateFlow()
    private val _next = MutableStateFlow<Long?>(null)
    val nextBefore = _next.asStateFlow()
    private val _season = MutableStateFlow<MarketSeason?>(null)
    val season = _season.asStateFlow()

    fun start() { if (_state.value.data == null) refresh() }
    fun setUniversity(all: Boolean) { _filters.update { it.copy(allUniversities = all) }; refresh() }
    internal fun setCategory0(c: String) { _filters.update { it.copy(category = c) } }
    internal fun setCondition0(c: String) { _filters.update { it.copy(condition = c) } }
    fun setCategory(c: String) { setCategory0(c); refresh() }
    fun setCondition(c: String) { setCondition0(c); refresh() }
    fun refresh() { viewModelScope.launch { load() } }
    fun loadMore() { viewModelScope.launch { more() } }

    /** the site: a signed-in student with a university sees their own by default, everyone else sees all */
    private fun scope(f: MarketFilters) = f.allUniversities || me.value?.user?.university.isNullOrBlank()

    internal suspend fun load() {
        val f = _filters.value
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { market.list(scope(f), f.category, f.condition) }
            .onSuccess { _state.value = Loadable(it.items, null, false); _next.value = it.nextBefore; _season.value = it.season }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }

    internal suspend fun more() {
        val f = _filters.value
        val cur = _state.value.data ?: return
        val before = _next.value ?: return
        attempt { market.list(scope(f), f.category, f.condition, before) }
            .onSuccess { _state.value = Loadable(cur + it.items, null, false); _next.value = it.nextBefore }
            .onFailure { _state.value = _state.value.copy(error = it.apiError()) }
    }
}

class MarketItemViewModel(private val market: MarketApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<MarketItem>())
    val state = _state.asStateFlow()
    private var id = 0L
    internal fun select(id: Long) { if (this.id != id) { this.id = id; _state.value = Loadable() } }
    fun open(id: Long) { select(id); viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { market.item(id, me.value?.user?.id) }
            .onSuccess { _state.value = Loadable(it, null, false) }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }

    /** the toast text: the server's «already reported» or thanks */
    suspend fun report(reason: String, text: String): MarketReported = market.report(id, reason, text.trim())
}

data class MarketForm(val title: String = "", val desc: String = "", val category: String = "", val condition: String = "", val pickup: String = "")
fun MarketForm.canSend() = title.trim().isNotEmpty() && category.isNotEmpty() && condition.isNotEmpty()

/** what the publish screen shows: loading, the server's error, the rules, a blocker, the form or «on review» */
sealed interface PublishStep {
    data object Loading : PublishStep
    data class Failed(val message: String) : PublishStep
    data object Rules : PublishStep
    data class Blocked(val code: String, val me: MarketMe) : PublishStep
    data class Form(val me: MarketMe) : PublishStep
    data object Pending : PublishStep
}

/** the site's order: rules screen only when it is the sole real blocker, otherwise the first other blocker */
fun publishStepOf(me: MarketMe): PublishStep {
    val b = me.blockers
    if ("no_rules" in b && b.none { it != "no_rules" && it != "daily_limit" }) return PublishStep.Rules
    val block = b.firstOrNull { it != "no_rules" }
    return if (block != null) PublishStep.Blocked(block, me) else PublishStep.Form(me)
}

class MarketPublishViewModel(private val market: MarketApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _step = MutableStateFlow<PublishStep>(PublishStep.Loading)
    val step = _step.asStateFlow()
    private val _form = MutableStateFlow(MarketForm())
    val form = _form.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    fun edit(f: (MarketForm) -> MarketForm) { _form.update(f) }
    fun start() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        attempt { market.me() }
            .onSuccess { _step.value = publishStepOf(it) }
            .onFailure { _step.value = PublishStep.Failed(it.apiError().message) }
    }
    fun accept() { viewModelScope.launch { acceptNow() } }
    internal suspend fun acceptNow() {
        _error.value = null
        attempt { market.acceptRules() }.onSuccess { load() }.onFailure { _error.value = it.apiError().message }
    }
    /** the id of the new item; null when it went to review or failed (see [step], [error]) */
    fun submit(onCreated: (Long) -> Unit) { viewModelScope.launch { send()?.let(onCreated) } }
    internal suspend fun send(): Long? {
        val f = _form.value
        if (_busy.value || !f.canSend()) return null
        _busy.value = true; _error.value = null
        val r = attempt { market.publish(f.title.trim(), f.desc.trim(), f.category, f.condition, f.pickup.trim()) }
        _busy.value = false
        r.onFailure { _error.value = it.apiError().message; load() }
        val c = r.getOrNull() ?: return null
        if (c.pending) { _step.value = PublishStep.Pending; return null }
        return c.item.id
    }
}

class MarketMineViewModel(private val market: MarketApi, val session: CampusSession) : ViewModel() {
    val me: StateFlow<MeResp?> get() = session.me
    private val _state = MutableStateFlow(Loadable<List<MarketItem>>())
    val state = _state.asStateFlow()
    private val _busyId = MutableStateFlow(0L)
    val busyId = _busyId.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    /** a toast: success text or the server's failure */
    val message = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    fun refresh() { viewModelScope.launch { load() } }
    internal suspend fun load() {
        _state.value = _state.value.copy(loading = true, error = null)
        attempt { market.mine() }
            .onSuccess { _state.value = Loadable(it, null, false) }
            .onFailure { _state.value = Loadable(_state.value.data, it.apiError(), false) }
    }
    private suspend fun run(id: Long, done: String?, block: suspend () -> String?) {
        _busyId.value = id; _message.value = null
        val r = attempt(block)
        r.onSuccess { (it ?: done)?.let { m -> _message.value = m }; load() }.onFailure { _message.value = it.apiError().message }
        _busyId.value = 0
    }
    fun toggleReserved(it: MarketItem) { viewModelScope.launch { toggleReservedNow(it) } }
    internal suspend fun toggleReservedNow(it: MarketItem) = run(it.id, null) { market.setStatus(it.id, if (it.status == "reserved") "active" else "reserved"); null }
    fun give(it: MarketItem, thanks: String, badge: String) { viewModelScope.launch { giveNow(it, thanks, badge) } }
    internal suspend fun giveNow(it: MarketItem, thanks: String, badge: String) = run(it.id, null) { if (market.given(it.id).badgeAwarded) badge else thanks }
    fun extend(it: MarketItem, done: String) { viewModelScope.launch { extendNow(it, done) } }
    internal suspend fun extendNow(it: MarketItem, done: String) = run(it.id, done) { market.extend(it.id); null }
    fun delete(it: MarketItem, done: String) { viewModelScope.launch { deleteNow(it, done) } }
    internal suspend fun deleteNow(it: MarketItem, done: String) = run(it.id, done) { market.delete(it.id); null }
}
