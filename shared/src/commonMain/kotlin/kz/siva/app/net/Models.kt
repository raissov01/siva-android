package kz.siva.app.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** API JSON: unknown keys ignored, nulls where a default is expected read as the default. Feed records come from AI,
    sheets and admins, so the shape is treated as a hint, not a contract. */
val ApiJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
    encodeDefaults = true
}

@Serializable data class LText(val kk: String = "", val ru: String = "", val en: String? = null)

@Serializable data class Contact(val phone: String? = null, val email: String? = null, val site: String? = null)

@Serializable data class FeedMeta(
    val category: String = "", @SerialName("source_name") val sourceName: String = "",
    @SerialName("original_url") val originalUrl: String = "", @SerialName("apply_url") val applyUrl: String = "",
    @SerialName("event_date") val eventDate: String = "", val online: Boolean = false, val eligibility: String = "",
    val funding: String = "unknown", val country: String = "", val reviewed: Boolean = false, val note: LText? = null,
)

@Serializable data class Job(
    val id: String = "", val title: LText = LText(), val org: LText = LText(), val pay: Long = 0, val per: String = "month",
    val hours: Int = 0, val sched: LText = LText(), val tags: List<String> = emptyList(), val skills: List<String> = emptyList(),
    val spec: List<String> = emptyList(), val desc: LText = LText(), val req: List<LText> = emptyList(), val subtype: String? = null,
    val apply: LText? = null, val today: Boolean = false,
    @SerialName("source_url") val sourceUrl: String = "", @SerialName("posted_at") val postedAt: String = "",
    @SerialName("verified_at") val verifiedAt: String? = null, val contact: Contact = Contact(),
    @SerialName("is_demo") val isDemo: Boolean = false, val deadline: String? = null, val city: String = "",
)

@Serializable data class OppReq(val course: Int = 0, val gpa: Double? = null, val en: String? = null, val skills: List<String> = emptyList())

@Serializable data class Opportunity(
    val id: String = "", val type: String = "company", val subtype: String? = null, val funded: Boolean = false,
    val title: LText = LText(), val org: LText = LText(), val req: OppReq = OppReq(), val spec: List<String> = emptyList(),
    val desc: LText = LText(), val docs: List<LText> = emptyList(), val steps: List<LText> = emptyList(),
    val source: String? = null, val feed: FeedMeta? = null,
    @SerialName("source_url") val sourceUrl: String = "", @SerialName("posted_at") val postedAt: String = "",
    @SerialName("verified_at") val verifiedAt: String? = null, val contact: Contact = Contact(),
    @SerialName("is_demo") val isDemo: Boolean = false, val deadline: String? = null, val city: String = "",
)

@Serializable data class Discount(
    val id: String = "", val cat: String = "", val pct: String = "", val name: LText = LText(), val what: LText = LText(),
    val cond: LText = LText(), @SerialName("source_url") val sourceUrl: String = "", val contact: Contact = Contact(),
    @SerialName("is_demo") val isDemo: Boolean = false, val deadline: String? = null, val city: String = "",
)

@Serializable data class ContentEvent(
    val id: Long = 0, @SerialName("title_kk") val titleKk: String = "", @SerialName("title_ru") val titleRu: String? = null,
    @SerialName("desc_kk") val descKk: String? = null, @SerialName("desc_ru") val descRu: String? = null, val cat: String = "other",
    @SerialName("starts_at") val startsAt: String = "", @SerialName("ends_at") val endsAt: String = "", val university: String = "",
    @SerialName("place_text") val placeText: String? = null, @SerialName("building_id") val buildingId: String? = null,
    @SerialName("is_demo") val isDemo: Boolean = false,
) {
    val title: LText get() = LText(titleKk, titleRu ?: "")
    val desc: LText get() = LText(descKk ?: "", descRu ?: "")
}

@Serializable data class CommunityPlace(
    val id: String = "", val cat: String = "", val name: LText = LText(), val desc: LText = LText(), val address: String = "",
    val hours: String = "", @SerialName("source_url") val sourceUrl: String = "",
)

data class Content(
    val opportunities: List<Opportunity> = emptyList(),
    val jobs: List<Job> = emptyList(),
    val discounts: List<Discount> = emptyList(),
    val events: List<ContentEvent> = emptyList(),
    val places: List<CommunityPlace> = emptyList(),
    val source: String = "loading",
    val updatedAt: String = "",
) {
    companion object {
        val EMPTY = Content()

        /** GET /api/content → Content; records that do not parse are dropped one by one, a body without the three
            lists is rejected (like validContent() on the web) */
        fun parse(body: String): Content {
            val root = ApiJson.parseToJsonElement(body) as? JsonObject ?: error("unexpected shape")
            fun arr(k: String): JsonArray? = root[k] as? JsonArray
            val opps = arr("opportunities"); val jobs = arr("jobs"); val deals = arr("discounts")
            if (opps == null || jobs == null || deals == null) error("unexpected shape")
            fun <T> each(a: JsonArray?, f: (JsonElement) -> T): List<T> = a?.mapNotNull { runCatching { f(it) }.getOrNull() } ?: emptyList()
            return Content(
                opportunities = each(opps) { ApiJson.decodeFromJsonElement(Opportunity.serializer(), it) }.filter { it.id.isNotBlank() },
                jobs = each(jobs) { ApiJson.decodeFromJsonElement(Job.serializer(), it) }.filter { it.id.isNotBlank() },
                discounts = each(deals) { ApiJson.decodeFromJsonElement(Discount.serializer(), it) }.filter { it.id.isNotBlank() },
                events = each(arr("events")) { ApiJson.decodeFromJsonElement(ContentEvent.serializer(), it) }.filter { it.id > 0 },
                places = each(arr("places")) { ApiJson.decodeFromJsonElement(CommunityPlace.serializer(), it) },
                source = root["source"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: "api",
                updatedAt = root["updated_at"]?.jsonPrimitive?.contentOrNull ?: "",
            )
        }
    }
}

@Serializable data class User(
    val id: Long = 0, val telegramId: Long? = null, val email: String? = null, val emailVerified: Boolean = false,
    val username: String? = null, val name: String? = null, val lang: String = "kk", val university: String? = null,
    val faculty: String? = null, val course: Int? = null, val city: String? = null, val role: String = "student",
    val consentAt: String? = null, val isAdult: Boolean? = null, val createdAt: String? = null, val blocked: Boolean = false,
)

@Serializable data class MeResp(val user: User? = null, val needsConsent: Boolean = false, val inboxUnread: Int = 0, val console: Boolean = false)

@Serializable data class InboxItem(
    val id: Long = 0, val category: String = "", val text: String = "", val link: String? = null,
    val createdAt: String = "", val readAt: String? = null, val read: Boolean = false,
)
@Serializable data class InboxPage(val items: List<InboxItem> = emptyList(), val unread: Int = 0, val nextBefore: Long? = null)
@Serializable data class InboxReadResp(val ok: Boolean = false, val marked: Int = 0, val unread: Int = 0)

/** GET /api/config. [features] holds every FEATURE_* switch the server sends (the catalog reads them by name); a switch
    this app does not know is kept, a value that is not a boolean is dropped, never failing the whole config. */
data class AppConfig(
    val botUsername: String = "", val emailAuth: Boolean = false, val features: Map<String, Boolean> = emptyMap(),
    val reportUrl: String = "",
    /** the server offers the Platonus link (lib/config.ts platonusConnect) */
    val platonusConnect: Boolean = false,
    /** the server offers the sign-in with Platonus credentials (lib/config.ts platonusLogin) */
    val platonusLogin: Boolean = false,
) {
    fun on(f: String) = features[f] == true

    /** any Platonus UI (the gradebook, its home action, its catalog module) shows only while the server offers Platonus:
        both switches off means it is turned off on purpose, and the app shows no Platonus entry at all */
    val platonus: Boolean get() = platonusConnect || platonusLogin

    companion object {
        fun parse(body: String): AppConfig {
            val root = ApiJson.parseToJsonElement(body) as? JsonObject ?: error("unexpected shape")
            fun str(k: String) = (root[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
            fun bool(k: String) = (root[k] as? JsonPrimitive)?.booleanOrNull ?: false
            val f = (root["features"] as? JsonObject).orEmpty().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.booleanOrNull?.let { k to it } }.toMap()
            return AppConfig(str("botUsername"), bool("emailAuth"), f, str("reportUrl"), bool("platonusConnect"), bool("platonusLogin"))
        }
    }
}

/** GET/PUT /api/me/notifications (docs/api/notifications.md): the switches of the Telegram bot's messages */
@Serializable data class QuietHours(val enabled: Boolean = false, val start: String = "22:00", val end: String = "08:00", val timezone: String = "")
@Serializable data class NotifyPrefs(
    val categories: Map<String, Boolean> = emptyMap(), val quietHours: QuietHours = QuietHours(), val dailyCap: Int = 3,
    val locked: List<String> = emptyList(),
)
@Serializable data class NotifyResp(val prefs: NotifyPrefs = NotifyPrefs())

@Serializable internal data class ErrorBody(val error: ErrorInfo? = null)
@Serializable internal data class ErrorInfo(val code: String = "", val message: String = "")
