package kz.siva.app.services

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.groupThousands

/* «Кофехана» pre-order (docs/cafe.md, frontend/src/lib/cafe.ts). All sums are tiyn; the server re-prices every order
   from its own menu, the client sends only item ids, quantities and option ids. */

@Serializable data class CafeChoice(val id: String = "", val nameKk: String = "", val nameRu: String = "", val delta: Long = 0)
@Serializable data class CafeOption(val id: String = "", val nameKk: String = "", val nameRu: String = "", val required: Boolean = false,
                                    val multi: Boolean = false, val choices: List<CafeChoice> = emptyList())
@Serializable data class Cafe(
    val id: Long = 0, val nameKk: String = "", val nameRu: String = "", val building: String = "", val placeKk: String = "",
    val placeRu: String = "", val openTime: String = "", val closeTime: String = "", val openDays: List<Int> = emptyList(),
    val slotMinutes: Int = 10, val leadMinutes: Int = 10, val active: Boolean = true, val paymentMode: String = "pickup",
    val isDemo: Boolean = false, val openNow: Boolean = false, val payments: List<String> = emptyList(),
)
@Serializable data class CafeCategory(val id: Long = 0, val nameKk: String = "", val nameRu: String = "", val sort: Int = 0, val active: Boolean = true)
@Serializable data class CafeItem(
    val id: Long = 0, val cafeId: Long = 0, val categoryId: Long? = null, val nameKk: String = "", val nameRu: String = "",
    val descKk: String = "", val descRu: String = "", val price: Long = 0, val available: Boolean = true, val archived: Boolean = false,
    val options: List<CafeOption> = emptyList(), val sort: Int = 0,
)
@Serializable data class Slot(val at: String = "", val full: Boolean = false)
@Serializable data class CafeMenu(val cafe: Cafe = Cafe(), val categories: List<CafeCategory> = emptyList(), val items: List<CafeItem> = emptyList(), val slots: List<Slot> = emptyList())
@Serializable data class LineOption(val group: String = "", val choice: String = "", val nameKk: String = "", val nameRu: String = "", val delta: Long = 0)
@Serializable data class OrderLine(val itemId: Long = 0, val nameKk: String = "", val nameRu: String = "", val qty: Int = 1, val unitPrice: Long = 0,
                                   val options: List<LineOption> = emptyList(), val total: Long = 0)
@Serializable data class PayInfo(val url: String = "", val qr: String = "", val expiresAt: String? = null)
@Serializable data class CafeOrder(
    val id: Long = 0, val cafeId: Long = 0, val cafeNameKk: String = "", val cafeNameRu: String = "", val placeKk: String = "", val placeRu: String = "",
    val items: List<OrderLine> = emptyList(), val total: Long = 0, val pickupAt: String = "", val pickupCode: String = "", val note: String = "",
    val status: String = "new", val paymentMethod: String = "pickup", val paymentStatus: String = "unpaid", val refundManual: Boolean = false,
    val pay: PayInfo? = null, val cancelReason: String? = null, val createdAt: String = "",
)
@Serializable private data class CafesResp(val cafes: List<Cafe> = emptyList())
@Serializable private data class OrderResp(val order: CafeOrder = CafeOrder(), val duplicate: Boolean = false)
@Serializable private data class OrdersResp(val orders: List<CafeOrder> = emptyList())

/** a cart line on the device: the item and the chosen option ids, never a price the server would trust */
data class CartLine(val key: String, val itemId: Long, val qty: Int, val options: Map<String, List<String>>)

object Cafes {
    fun money(tiyn: Long): String = groupThousands(kotlin.math.round(tiyn / 100.0).toLong()) + " ₸"
    fun name(lang: Lang, kk: String, ru: String) = if (lang == Lang.KK) kk.ifBlank { ru } else ru.ifBlank { kk }

    /** the unit price the menu implies (shown before the server confirms it) */
    fun unitPrice(item: CafeItem, opts: Map<String, List<String>>): Long =
        item.price + item.options.sumOf { o -> o.choices.filter { it.id in opts[o.id].orEmpty() }.sumOf { it.delta } }

    /** required groups without a choice, by name */
    fun missing(item: CafeItem, opts: Map<String, List<String>>): List<CafeOption> = item.options.filter { it.required && opts[it.id].isNullOrEmpty() }

    /** the default options: the first choice of each required single-choice group */
    fun defaults(item: CafeItem): Map<String, List<String>> =
        item.options.filter { it.required && !it.multi && it.choices.isNotEmpty() }.associate { it.id to listOf(it.choices.first().id) }

    fun lineKey(itemId: Long, opts: Map<String, List<String>>) = itemId.toString() + "|" + opts.entries.sortedBy { it.key }.joinToString(";") { it.key + "=" + it.value.sorted().joinToString(",") }

    fun cartTotal(cart: List<CartLine>, items: List<CafeItem>): Long = cart.sumOf { l -> items.firstOrNull { it.id == l.itemId }?.let { unitPrice(it, l.options) * l.qty } ?: 0 }

    fun statusLabel(o: CafeOrder, lang: Lang): String = when (o.status) {
        "new" -> if (o.paymentMethod == "kaspi" && o.paymentStatus != "paid") lang.t("Төлем күтілуде", "Ожидает оплаты", "Awaiting payment") else lang.t("Жіберілді", "Отправлен", "Sent")
        "accepted" -> lang.t("Дайындалып жатыр", "Готовится", "Being prepared")
        "ready" -> lang.t("Дайын — алып кетіңіз", "Готов — заберите", "Ready — pick it up")
        "picked_up" -> lang.t("Алынды", "Получен", "Picked up")
        "cancelled" -> lang.t("Болдырылмады", "Отменён", "Cancelled")
        "no_show" -> lang.t("Алынбады", "Не забрали", "Not picked up")
        else -> o.status
    }
    val ACTIVE = setOf("new", "accepted", "ready")
}

class CafeRepository(private val api: Api) {
    suspend fun cafes(): List<Cafe> = ApiJson.decodeFromString(CafesResp.serializer(), api.get("/api/cafes")).cafes
    suspend fun menu(id: Long): CafeMenu = ApiJson.decodeFromString(CafeMenu.serializer(), api.get("/api/cafes/$id/menu"))
    suspend fun mine(): List<CafeOrder> = ApiJson.decodeFromString(OrdersResp.serializer(), api.get("/api/cafe/orders/mine")).orders
    suspend fun order(id: Long): CafeOrder = ApiJson.decodeFromString(OrderResp.serializer(), api.get("/api/cafe/orders/$id")).order
    suspend fun cancel(id: Long): CafeOrder = ApiJson.decodeFromString(OrderResp.serializer(), api.post("/api/cafe/orders/$id/cancel")).order
    suspend fun pay(id: Long, method: String): CafeOrder =
        ApiJson.decodeFromString(OrderResp.serializer(), api.post("/api/cafe/orders/$id/pay", buildJsonObject { put("method", method) })).order

    /** POST /api/cafe/orders; [key] makes a retried tap return the same order (idempotency) */
    suspend fun place(cafeId: Long, cart: List<CartLine>, pickupAt: String, payment: String, note: String, key: String): CafeOrder {
        val body = buildJsonObject {
            put("cafeId", cafeId); put("pickupAt", pickupAt); put("payment", payment); put("note", note); put("key", key)
            put("items", buildJsonArray {
                for (l in cart) add(buildJsonObject {
                    put("itemId", l.itemId); put("qty", l.qty)
                    put("options", buildJsonObject { for ((g, c) in l.options) put(g, JsonArray(c.map { JsonPrimitive(it) })) })
                })
            })
        }
        return ApiJson.decodeFromString(OrderResp.serializer(), api.post("/api/cafe/orders", body)).order
    }
}
