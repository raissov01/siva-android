package kz.siva.app.services

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.ApiException
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

data class CafeUi(
    val loading: Boolean = true,
    val cafes: List<Cafe> = emptyList(),
    val orders: List<CafeOrder> = emptyList(),
    val menu: CafeMenu? = null,
    val cart: List<CartLine> = emptyList(),
    val order: CafeOrder? = null,
    val busy: Boolean = false,
    val error: ApiException? = null,
)

class CafeViewModel(private val repo: CafeRepository, private val account: AccountRepository) : ViewModel() {
    private val _ui = MutableStateFlow(CafeUi())
    val ui = _ui.asStateFlow()
    val signedIn = account.signedIn
    val me = account.me
    /** one key per checkout: a retried tap returns the same order */
    private var idemKey = Uuid.random().toString()

    private fun act(busy: Boolean = true, block: suspend () -> Unit) {
        _ui.value = _ui.value.copy(busy = busy, error = null)
        viewModelScope.launch {
            try { block() } catch (e: ApiException) { _ui.value = _ui.value.copy(error = e) } finally { _ui.value = _ui.value.copy(busy = false, loading = false) }
        }
    }

    fun loadList() = act(busy = false) {
        val cafes = repo.cafes()
        val orders = if (account.signedIn.value) runCatching { repo.mine() }.getOrDefault(emptyList()) else emptyList()
        _ui.value = _ui.value.copy(cafes = cafes, orders = orders)
    }

    fun loadMenu(id: Long) = act(busy = false) {
        if (_ui.value.menu?.cafe?.id != id) _ui.value = _ui.value.copy(menu = null, cart = emptyList())
        _ui.value = _ui.value.copy(menu = repo.menu(id))
    }

    fun add(item: CafeItem, opts: Map<String, List<String>>, qty: Int) {
        val key = Cafes.lineKey(item.id, opts)
        val cart = _ui.value.cart
        val cur = cart.firstOrNull { it.key == key }
        _ui.value = _ui.value.copy(cart = if (cur != null) cart.map { if (it.key == key) it.copy(qty = (it.qty + qty).coerceAtMost(20)) else it }
            else cart + CartLine(key, item.id, qty, opts))
    }

    fun setQty(key: String, qty: Int) {
        _ui.value = _ui.value.copy(cart = if (qty <= 0) _ui.value.cart.filter { it.key != key } else _ui.value.cart.map { if (it.key == key) it.copy(qty = qty.coerceAtMost(20)) else it })
    }

    fun place(slot: String, payment: String, note: String, onDone: (CafeOrder) -> Unit) {
        val m = _ui.value.menu ?: return
        act {
            val o = repo.place(m.cafe.id, _ui.value.cart, slot, payment, note.trim().take(200), idemKey)
            idemKey = Uuid.random().toString()
            _ui.value = _ui.value.copy(cart = emptyList(), order = o)
            onDone(o)
        }
    }

    fun loadOrder(id: Long) = act(busy = false) { _ui.value = _ui.value.copy(order = repo.order(id)) }
    fun cancel(id: Long) = act { _ui.value = _ui.value.copy(order = repo.cancel(id)) }
    fun pay(id: Long, method: String, open: (String) -> Unit) = act {
        val o = repo.pay(id, method)
        _ui.value = _ui.value.copy(order = o)
        o.pay?.url?.takeIf { it.isNotBlank() }?.let(open)
    }
}

private fun cafeName(c: Cafe, lang: Lang) = Cafes.name(lang, c.nameKk, c.nameRu)

@Composable
fun CafeListScreen(nav: NavController, vm: CafeViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(signedIn) { vm.loadList() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Кофехана", "Кофейня", "Café"), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(tr("Алдын ала тапсырыс беріп, кезексіз алыңыз. Төлем — кассада не Kaspi арқылы.", "Закажите заранее и заберите без очереди. Оплата — на кассе или через Kaspi.",
                "Order ahead and skip the queue. Pay at the counter or with Kaspi."), style = MaterialTheme.typography.bodyMedium, color = c.muted) }
            ui.error?.let { e -> item { Notice(e.message, danger = !e.offline) } }
            val active = ui.orders.filter { it.status in Cafes.ACTIVE }
            if (active.isNotEmpty()) {
                item { SectionHead(tr("Менің тапсырыстарым", "Мои заказы", "My orders")) }
                items(active, key = { "o" + it.id }) { o ->
                    RowItem("№${o.pickupCode} · " + Cafes.name(lang, o.cafeNameKk, o.cafeNameRu), sub = Cafes.statusLabel(o, lang) + " · " + Cafes.money(o.total),
                        icon = SivaIcons.Cup, tone = if (o.status == "ready") 2 else 3, onClick = { nav.navigate(Routes.cafeOrder(o.id)) })
                }
            }
            item { SectionHead(tr("Кофеханалар", "Кофейни", "Cafés")) }
            if (ui.loading) item { Loading() }
            else if (ui.cafes.isEmpty()) item { Empty(SivaIcons.Cup, tr("Әзірге кофехана қосылмаған.", "Кофейни пока не подключены.", "No cafés yet.")) }
            items(ui.cafes, key = { it.id }) { cf ->
                RowItem(cafeName(cf, lang), sub = listOf(Cafes.name(lang, cf.placeKk, cf.placeRu), "${cf.openTime}–${cf.closeTime}",
                    if (cf.openNow) tr("Ашық", "Открыто", "Open") else tr("Жабық", "Закрыто", "Closed")).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = SivaIcons.Cup, tone = if (cf.openNow) 2 else 4, onClick = { nav.navigate(Routes.cafeMenu(cf.id)) }, modifier = Modifier.testTag("cafe-${cf.id}"))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CafeMenuScreen(nav: NavController, cafeId: Long, vm: CafeViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(cafeId) { vm.loadMenu(cafeId) }
    var cat by remember { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf<CafeItem?>(null) }
    var checkout by remember { mutableStateOf(false) }
    val m = ui.menu
    Column(Modifier.fillMaxSize()) {
        TopBar(m?.let { cafeName(it.cafe, lang) } ?: tr("Мәзір", "Меню", "Menu"), onBack = { nav.popBackStack() })
        if (m == null) { if (ui.error != null) Notice(ui.error!!.message, Modifier.padding(16.dp), danger = true) else Loading(); return }
        val cats = m.categories.filter { it.active }.sortedBy { it.sort }
        val items = m.items.filter { !it.archived && (cat == null || it.categoryId == cat) }.sortedBy { it.sort }
        if (cats.size > 1) LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip(tr("Барлығы", "Все", "All"), cat == null, { cat = null }) }
            items(cats, key = { it.id }) { k -> Chip(Cafes.name(lang, k.nameKk, k.nameRu), cat == k.id, { cat = k.id }) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!m.cafe.openNow) item { Notice(tr("Қазір жабық: ${m.cafe.openTime}–${m.cafe.closeTime} аралығында тапсырыс беруге болады.", "Сейчас закрыто: заказ можно сделать с ${m.cafe.openTime} до ${m.cafe.closeTime}.",
                "Closed now: orders open ${m.cafe.openTime}–${m.cafe.closeTime}.")) }
            if (items.isEmpty()) item { Empty(SivaIcons.Cup, tr("Мәзір бос.", "Меню пусто.", "The menu is empty.")) }
            items(items, key = { it.id }) { it2 ->
                RowItem(Cafes.name(lang, it2.nameKk, it2.nameRu), sub = Cafes.name(lang, it2.descKk, it2.descRu).ifBlank { null },
                    icon = SivaIcons.Cup, tone = 3, onClick = if (it2.available) ({ picking = it2 }) else null, modifier = Modifier.testTag("item-${it2.id}"),
                    trailing = { if (it2.available) Tag(Cafes.money(it2.price), 3) else Tag(tr("Таусылды", "Нет в наличии", "Sold out")) })
            }
        }
        if (ui.cart.isNotEmpty()) {
            val n = ui.cart.sumOf { it.qty }
            Column(Modifier.fillMaxWidth().background(c.surface).navigationBarsPadding().padding(16.dp)) {
                SButton(tr("Себет · $n · ", "Корзина · $n · ", "Cart · $n · ") + Cafes.money(Cafes.cartTotal(ui.cart, m.items)), { checkout = true },
                    Modifier.fillMaxWidth().testTag("cart"), icon = SivaIcons.Cart)
            }
        }
    }
    picking?.let { item ->
        ModalBottomSheet(onDismissRequest = { picking = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            ItemSheet(item, lang) { opts, qty -> vm.add(item, opts, qty); picking = null }
        }
    }
    if (checkout && m != null) ModalBottomSheet(onDismissRequest = { checkout = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Checkout(m, ui, lang, signedIn, me?.needsConsent == true, onSignIn = { checkout = false; nav.navigate(Routes.SIGNIN) },
            onConsent = { checkout = false; nav.navigate(Routes.CONSENT) }, setQty = vm::setQty) { slot, pay, note ->
            vm.place(slot, pay, note) { o -> checkout = false; nav.navigate(Routes.cafeOrder(o.id)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemSheet(item: CafeItem, lang: Lang, add: (Map<String, List<String>>, Int) -> Unit) {
    val c = Siva.c
    var opts by remember(item.id) { mutableStateOf(Cafes.defaults(item)) }
    var qty by remember(item.id) { mutableIntStateOf(1) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(Cafes.name(lang, item.nameKk, item.nameRu), style = MaterialTheme.typography.titleLarge, color = c.text)
        Cafes.name(lang, item.descKk, item.descRu).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) }
        for (o in item.options) {
            Text(Cafes.name(lang, o.nameKk, o.nameRu) + if (o.required) " *" else "", style = MaterialTheme.typography.titleSmall, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ch in o.choices) {
                    val sel = ch.id in opts[o.id].orEmpty()
                    Chip(Cafes.name(lang, ch.nameKk, ch.nameRu) + if (ch.delta > 0) " +" + Cafes.money(ch.delta) else "", sel, {
                        val cur = opts[o.id].orEmpty()
                        val next = if (o.multi) (if (sel) cur - ch.id else cur + ch.id) else if (sel && !o.required) emptyList() else listOf(ch.id)
                        opts = opts + (o.id to next)
                    })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SButton("−", { if (qty > 1) qty-- }, kind = BtnKind.Ghost)
            Text("$qty", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 16.dp))
            SButton("+", { if (qty < 20) qty++ }, kind = BtnKind.Ghost)
        }
        val missing = Cafes.missing(item, opts)
        SButton(tr("Себетке қосу", "В корзину", "Add to cart") + " · " + Cafes.money(Cafes.unitPrice(item, opts) * qty), { add(opts, qty) },
            Modifier.fillMaxWidth().testTag("add-to-cart"), enabled = missing.isEmpty())
        if (missing.isNotEmpty()) Text(tr("Таңдаңыз: ", "Выберите: ", "Choose: ") + missing.joinToString { Cafes.name(lang, it.nameKk, it.nameRu) }, color = c.muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Checkout(m: CafeMenu, ui: CafeUi, lang: Lang, signedIn: Boolean, needsConsent: Boolean, onSignIn: () -> Unit, onConsent: () -> Unit,
                     setQty: (String, Int) -> Unit, place: (String, String, String) -> Unit) {
    val c = Siva.c
    val slots = m.slots.filter { !it.full }
    var slot by remember { mutableStateOf(slots.firstOrNull()?.at ?: "") }
    var pay by remember { mutableStateOf(m.cafe.payments.firstOrNull() ?: "pickup") }
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Тапсырыс", "Заказ", "Order"), style = MaterialTheme.typography.titleLarge, color = c.text)
        for (l in ui.cart) {
            val item = m.items.firstOrNull { it.id == l.itemId } ?: continue
            val opt = item.options.flatMap { o -> o.choices.filter { it.id in l.options[o.id].orEmpty() } }.joinToString { Cafes.name(lang, it.nameKk, it.nameRu) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(Cafes.name(lang, item.nameKk, item.nameRu), style = MaterialTheme.typography.titleSmall, color = c.text)
                    if (opt.isNotBlank()) Text(opt, style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                SButton("−", { setQty(l.key, l.qty - 1) }, kind = BtnKind.Ghost)
                Text("${l.qty}", Modifier.padding(horizontal = 8.dp), color = c.text)
                SButton("+", { setQty(l.key, l.qty + 1) }, kind = BtnKind.Ghost)
            }
        }
        Text(tr("Барлығы: ", "Итого: ", "Total: ") + Cafes.money(Cafes.cartTotal(ui.cart, m.items)), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(tr("Алу уақыты", "Время получения", "Pickup time"), style = MaterialTheme.typography.titleSmall, color = c.text)
        if (slots.isEmpty()) Notice(tr("Бүгін бос уақыт жоқ.", "Свободного времени на сегодня нет.", "No free slots today."))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in slots.take(18)) Chip(AlmatyDate.parseInstant(s.at)?.let { AlmatyDate.hmOf(it) } ?: s.at, slot == s.at, { slot = s.at })
        }
        Text(tr("Төлем", "Оплата", "Payment"), style = MaterialTheme.typography.titleSmall, color = c.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if ("pickup" in m.cafe.payments) Chip(tr("Кассада", "На кассе", "At the counter"), pay == "pickup", { pay = "pickup" })
            if ("kaspi" in m.cafe.payments) Chip("Kaspi", pay == "kaspi", { pay = "kaspi" })
        }
        SField(note, { note = it.take(200) }, tr("Ескертпе (міндетті емес)", "Комментарий (необязательно)", "Note (optional)"))
        ui.error?.let { Notice(it.message, danger = true) }
        when {
            !signedIn -> SButton(tr("Тапсырыс үшін кіріңіз", "Войдите, чтобы заказать", "Sign in to order"), onSignIn, Modifier.fillMaxWidth(), icon = SivaIcons.User)
            needsConsent -> SButton(tr("Келісім беру", "Дать согласие", "Give consent"), onConsent, Modifier.fillMaxWidth(), icon = SivaIcons.Shield)
            else -> SButton(tr("Тапсырыс беру", "Оформить заказ", "Place order"), { place(slot, pay, note) }, Modifier.fillMaxWidth().testTag("place"),
                enabled = slot.isNotEmpty() && ui.cart.isNotEmpty(), loading = ui.busy)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun CafeOrderScreen(nav: NavController, id: Long, vm: CafeViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    LaunchedEffect(id) { while (true) { vm.loadOrder(id); delay(15_000) } }
    val o = ui.order?.takeIf { it.id == id }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Тапсырыс", "Заказ", "Order") + (o?.let { " №" + it.pickupCode } ?: ""), onBack = { nav.popBackStack() })
        if (o == null) { if (ui.error != null) Notice(ui.error!!.message, Modifier.padding(16.dp), danger = true) else Loading(); return }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SCard(fill = if (o.status == "ready") c.pale[2] else c.primarySoft, border = if (o.status == "ready") c.pale[2] else c.primarySoft) {
                Text(Cafes.statusLabel(o, lang), style = MaterialTheme.typography.titleLarge, color = c.text)
                Text(tr("Алу коды", "Код получения", "Pickup code"), style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(top = 8.dp))
                Text(o.pickupCode, fontSize = 44.sp, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.fillMaxWidth().testTag("pickup-code"), textAlign = TextAlign.Center)
                Text(Cafes.name(lang, o.cafeNameKk, o.cafeNameRu) + " · " + Cafes.name(lang, o.placeKk, o.placeRu) + " · " +
                    (AlmatyDate.parseInstant(o.pickupAt)?.let { AlmatyDate.hmOf(it) } ?: ""), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            for (l in o.items) Row {
                Text("${l.qty} × " + Cafes.name(lang, l.nameKk, l.nameRu) + l.options.joinToString("") { ", " + Cafes.name(lang, it.nameKk, it.nameRu) },
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.text)
                Text(Cafes.money(l.total), style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
            Text(tr("Барлығы: ", "Итого: ", "Total: ") + Cafes.money(o.total) + " · " + when (o.paymentStatus) {
                "paid" -> tr("төленді", "оплачено", "paid"); "refunded" -> tr("қайтарылды", "возвращено", "refunded")
                else -> if (o.paymentMethod == "pickup") tr("кассада төлейсіз", "оплата на кассе", "pay at the counter") else tr("төленбеген", "не оплачено", "unpaid") },
                style = MaterialTheme.typography.titleMedium, color = c.text)
            ui.error?.let { Notice(it.message, danger = true) }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (o.paymentMethod == "kaspi" && o.paymentStatus in setOf("unpaid", "pending", "failed") && o.status == "new") {
                SButton(tr("Kaspi арқылы төлеу", "Оплатить в Kaspi", "Pay with Kaspi"), { o.pay?.url?.takeIf { it.isNotBlank() }?.let(platform::openUrl) ?: vm.pay(o.id, "kaspi", platform::openUrl) },
                    Modifier.fillMaxWidth(), icon = SivaIcons.Ext, loading = ui.busy)
                SButton(tr("Кассада төлеймін", "Оплачу на кассе", "I'll pay at the counter"), { vm.pay(o.id, "pickup") {} }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            }
            if (o.status == "new") SButton(tr("Тапсырысты болдырмау", "Отменить заказ", "Cancel order"), { vm.cancel(o.id) }, Modifier.fillMaxWidth().testTag("cancel"), kind = BtnKind.Danger)
        }
    }
}

