package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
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
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel
import kz.siva.app.ui.screens.Toggle as PrintToggle

/* «Полиграфия» (docs/print.md, frontend/src/lib/print.ts): upload a file, choose options, the server prices it,
   pay at the counter or with Kaspi, pick up with the code / QR. Prices in tiyn. */

@Serializable data class SizePrice(val bw: Long = 0, val color: Long = 0, val bwDuplex: Long = 0, val colorDuplex: Long = 0)
@Serializable data class Pricing(val sizes: Map<String, SizePrice> = emptyMap(), val price: Long = 0)
@Serializable data class PrintService(val id: Long = 0, val kind: String = "print", val nameKk: String = "", val nameRu: String = "",
                                      val pricing: Pricing = Pricing(), val online: Boolean = true, val active: Boolean = true, val sort: Int = 0)
@Serializable data class PrintShop(val id: Long = 0, val nameKk: String = "", val nameRu: String = "", val placeKk: String = "", val placeRu: String = "",
                                   val openTime: String = "", val closeTime: String = "", val openNow: Boolean = false, val payments: List<String> = emptyList(),
                                   val accepts: List<String> = emptyList(), val minOrder: Long = 0, val active: Boolean = true)
@Serializable data class PrintLimits(val maxFileBytes: Long = 0, val maxFiles: Int = 0)
@Serializable data class Catalog(val shop: PrintShop = PrintShop(), val services: List<PrintService> = emptyList(), val limits: PrintLimits = PrintLimits())
@Serializable data class Upload(val id: Long = 0, val name: String = "", val kind: String = "", val bytes: Long = 0, val pages: Int? = null, val pagesHint: Int? = null)
@Serializable data class PrintLine(val kind: String = "", val nameKk: String = "", val nameRu: String = "", val total: Long = 0, val pages: Int? = null, val copies: Int? = null)
@Serializable data class Quote(val lines: List<PrintLine> = emptyList(), val total: Long = 0, val review: Boolean = false)
@Serializable data class PrintJob(
    val id: Long = 0, val shopNameKk: String = "", val shopNameRu: String = "", val placeKk: String = "", val placeRu: String = "",
    val lines: List<PrintLine> = emptyList(), val total: Long = 0, val priceState: String = "final", val proposedTotal: Long? = null,
    val pickupCode: String = "", val status: String = "new", val paymentMethod: String = "pickup", val paymentStatus: String = "unpaid",
    val pay: PayInfo? = null, val ahead: Int? = null, val pickupToken: String? = null, val etaMin: Int? = null,
)
@Serializable private data class ShopsResp(val shops: List<PrintShop> = emptyList())
@Serializable private data class UploadResp(val upload: Upload = Upload())
@Serializable private data class QuoteResp(val quote: Quote = Quote())
@Serializable private data class JobResp(val job: PrintJob = PrintJob())
@Serializable private data class JobsResp(val jobs: List<PrintJob> = emptyList())

/**
 * A file the student picked on the phone (SAF on Android, UIDocumentPicker on iOS). [tooLarge]: the file is bigger than
 * the picker's limit; then [bytes] holds only its first limit + 1 bytes (never the whole file), enough for a size check.
 */
class PickedFile(val name: String, val mime: String, val bytes: ByteArray, val tooLarge: Boolean = false)

/** what a picker reads at most when the caller names no limit (the print uploads; the server caps them lower) */
const val PICK_MAX_BYTES = 20 * 1024 * 1024

/** returns a launcher; the callback gets null when the student cancels. At most [maxBytes] + 1 bytes are read, off the main thread. */
@Composable
expect fun rememberFilePicker(mimes: List<String>, maxBytes: Int = PICK_MAX_BYTES, onPicked: (PickedFile?) -> Unit): () -> Unit

/** the pickup QR (the operator scans it); on iOS phase 3 */
@Composable
expect fun QrImage(text: String, modifier: Modifier)

data class FileOpts(val size: String = "A4", val color: Boolean = false, val duplex: Boolean = false, val copies: Int = 1, val range: String = "")

class PrintRepository(private val api: Api) {
    suspend fun shops(): List<PrintShop> = ApiJson.decodeFromString(ShopsResp.serializer(), api.get("/api/print/shops")).shops
    suspend fun catalog(id: Long): Catalog = ApiJson.decodeFromString(Catalog.serializer(), api.get("/api/print/shops/$id"))
    suspend fun upload(f: PickedFile): Upload {
        val body = MultiPartFormDataContent(formData {
            append("file", f.bytes, Headers.build { append(HttpHeaders.ContentType, f.mime); append(HttpHeaders.ContentDisposition, "filename=\"${f.name.replace("\"", "")}\"") })
        })
        return ApiJson.decodeFromString(UploadResp.serializer(), api.send("/api/print/uploads", HttpMethod.Post, body)).upload
    }
    private fun input(shopId: Long, serviceId: Long, up: Upload, o: FileOpts) = buildJsonObject {
        put("shopId", shopId)
        put("files", buildJsonArray { add(buildJsonObject {
            put("fileId", up.id); put("serviceId", serviceId); put("size", o.size); put("color", o.color); put("duplex", o.duplex)
            put("copies", o.copies); put("range", o.range.trim()); put("pages", up.pages ?: up.pagesHint ?: 0); put("bindingId", 0); put("laminationId", 0)
        }) })
        put("goods", buildJsonArray {}); put("services", buildJsonArray {})
    }
    suspend fun quote(shopId: Long, serviceId: Long, up: Upload, o: FileOpts): Quote =
        ApiJson.decodeFromString(QuoteResp.serializer(), api.post("/api/print/quote", input(shopId, serviceId, up, o))).quote
    suspend fun place(shopId: Long, serviceId: Long, up: Upload, o: FileOpts, payment: String, note: String, key: String): PrintJob {
        val body = buildJsonObject {
            for ((k, v) in input(shopId, serviceId, up, o)) put(k, v)
            put("pickupAt", JsonNull); put("payment", payment); put("note", note); put("key", key)
        }
        return ApiJson.decodeFromString(JobResp.serializer(), api.post("/api/print/jobs", body)).job
    }
    suspend fun mine(): List<PrintJob> = ApiJson.decodeFromString(JobsResp.serializer(), api.get("/api/print/jobs/mine")).jobs
    suspend fun job(id: Long): PrintJob = ApiJson.decodeFromString(JobResp.serializer(), api.get("/api/print/jobs/$id")).job
    suspend fun cancel(id: Long): PrintJob = ApiJson.decodeFromString(JobResp.serializer(), api.post("/api/print/jobs/$id/cancel")).job
    suspend fun pay(id: Long, method: String): PrintJob = ApiJson.decodeFromString(JobResp.serializer(), api.post("/api/print/jobs/$id/pay", buildJsonObject { put("method", method) })).job
}

data class PrintUi(
    val loading: Boolean = true, val shops: List<PrintShop> = emptyList(), val jobs: List<PrintJob> = emptyList(), val catalog: Catalog? = null,
    val upload: Upload? = null, val quote: Quote? = null, val job: PrintJob? = null, val busy: Boolean = false, val error: ApiException? = null,
)

class PrintViewModel(private val repo: PrintRepository, private val account: AccountRepository) : ViewModel() {
    private val _ui = MutableStateFlow(PrintUi())
    val ui = _ui.asStateFlow()
    val signedIn = account.signedIn
    val me = account.me
    private var key = Uuid.random().toHexString().take(24)

    private fun act(block: suspend () -> Unit) {
        _ui.value = _ui.value.copy(busy = true, error = null)
        viewModelScope.launch { try { block() } catch (e: ApiException) { _ui.value = _ui.value.copy(error = e) } finally { _ui.value = _ui.value.copy(busy = false, loading = false) } }
    }
    fun loadShops() = act {
        _ui.value = _ui.value.copy(shops = repo.shops(), jobs = if (account.signedIn.value) runCatching { repo.mine() }.getOrDefault(emptyList()) else emptyList())
    }
    fun loadCatalog(id: Long) = act { if (_ui.value.catalog?.shop?.id != id) _ui.value = _ui.value.copy(upload = null, quote = null); _ui.value = _ui.value.copy(catalog = repo.catalog(id)) }
    /** [tooLarge]: the message for a file over the picker's limit (only its first bytes were read: nothing is sent) */
    fun upload(f: PickedFile, tooLarge: String = "") = act {
        if (f.tooLarge) throw ApiException(413, "too_large", tooLarge)
        _ui.value = _ui.value.copy(upload = repo.upload(f), quote = null)
    }
    fun printService(): PrintService? = _ui.value.catalog?.services?.filter { it.kind == "print" && it.active && it.online }?.minByOrNull { it.sort }
    fun quote(o: FileOpts) {
        val c = _ui.value.catalog ?: return; val up = _ui.value.upload ?: return; val s = printService() ?: return
        act { _ui.value = _ui.value.copy(quote = repo.quote(c.shop.id, s.id, up, o)) }
    }
    fun place(o: FileOpts, payment: String, note: String, done: (PrintJob) -> Unit) {
        val c = _ui.value.catalog ?: return; val up = _ui.value.upload ?: return; val s = printService() ?: return
        act {
            val j = repo.place(c.shop.id, s.id, up, o, payment, note.take(300), key)
            key = Uuid.random().toHexString().take(24)
            _ui.value = _ui.value.copy(job = j, upload = null, quote = null); done(j)
        }
    }
    fun loadJob(id: Long) = act { _ui.value = _ui.value.copy(job = repo.job(id)) }
    fun cancel(id: Long) = act { _ui.value = _ui.value.copy(job = repo.cancel(id)) }
    fun pay(id: Long, method: String, open: (String) -> Unit) = act {
        val j = repo.pay(id, method); _ui.value = _ui.value.copy(job = j); j.pay?.url?.takeIf { it.isNotBlank() }?.let(open)
    }
}

fun printStatus(s: String, lang: Lang) = when (s) {
    "new" -> lang.t("Кезекте", "В очереди", "Queued"); "printing" -> lang.t("Басылып жатыр", "Печатается", "Printing")
    "ready" -> lang.t("Дайын — алып кетіңіз", "Готово — заберите", "Ready — pick it up"); "picked_up" -> lang.t("Алынды", "Получено", "Picked up")
    "cancelled" -> lang.t("Болдырылмады", "Отменено", "Cancelled"); "no_show" -> lang.t("Алынбады", "Не забрали", "Not picked up"); else -> s
}

@Composable
fun PrintShopsScreen(nav: NavController, vm: PrintViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    LaunchedEffect(signedIn) { vm.loadShops() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Полиграфия", "Полиграфия", "Print shop"), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ui.error?.let { e -> item { Notice(e.message, danger = !e.offline) } }
            val active = ui.jobs.filter { it.status in setOf("new", "printing", "ready") }
            if (active.isNotEmpty()) {
                item { SectionHead(tr("Менің тапсырыстарым", "Мои заказы", "My orders")) }
                items(active, key = { "j" + it.id }) { j -> RowItem("№${j.pickupCode} · " + Cafes.name(lang, j.shopNameKk, j.shopNameRu), sub = printStatus(j.status, lang) + " · " + Cafes.money(j.total),
                    icon = SivaIcons.Printer, tone = if (j.status == "ready") 2 else 1, onClick = { nav.navigate(Routes.printJob(j.id)) }) }
            }
            item { SectionHead(tr("Басып шығару нүктелері", "Точки печати", "Print points")) }
            if (ui.loading) item { Loading() } else if (ui.shops.isEmpty()) item { Empty(SivaIcons.Printer, tr("Әзірге полиграфия қосылмаған.", "Полиграфия пока не подключена.", "No print shops yet.")) }
            items(ui.shops, key = { it.id }) { s ->
                RowItem(Cafes.name(lang, s.nameKk, s.nameRu), sub = listOf(Cafes.name(lang, s.placeKk, s.placeRu), "${s.openTime}–${s.closeTime}",
                    if (s.openNow) lang.t("Ашық", "Открыто", "Open") else lang.t("Жабық", "Закрыто", "Closed")).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = SivaIcons.Printer, tone = 1, onClick = { nav.navigate(Routes.printNew(s.id)) }, modifier = Modifier.testTag("shop-${s.id}"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrintNewScreen(nav: NavController, shopId: Long, vm: PrintViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(shopId) { vm.loadCatalog(shopId) }
    var o by remember { mutableStateOf(FileOpts()) }
    var pay by remember { mutableStateOf("pickup") }
    var note by remember { mutableStateOf("") }
    val mimes = listOf("application/pdf", "image/jpeg", "image/png", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
    val tooLarge = tr("Файл тым үлкен (${PICK_MAX_BYTES / 1024 / 1024} МБ дейін).", "Файл слишком большой (до ${PICK_MAX_BYTES / 1024 / 1024} МБ).", "The file is too large (up to ${PICK_MAX_BYTES / 1024 / 1024} MB).")
    val pick = rememberFilePicker(mimes) { f -> if (f != null) vm.upload(f, tooLarge) }
    val cat = ui.catalog?.takeIf { it.shop.id == shopId }
    LaunchedEffect(ui.upload, o) { if (ui.upload != null) vm.quote(o) }
    Column(Modifier.fillMaxSize()) {
        TopBar(cat?.let { Cafes.name(lang, it.shop.nameKk, it.shop.nameRu) } ?: tr("Полиграфия", "Полиграфия", "Print shop"), onBack = { nav.popBackStack() })
        if (cat == null) { if (ui.error != null) Notice(ui.error!!.message, Modifier.padding(16.dp), danger = true) else Loading(); return }
        val svc = vm.printService()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!signedIn) { Notice(tr("Файл жүктеу үшін аккаунтқа кіріңіз.", "Чтобы загрузить файл, войдите в аккаунт.", "Sign in to upload a file.")); SButton(tr("Кіру", "Войти", "Sign in"), { nav.navigate(Routes.SIGNIN) }) }
            else if (me?.needsConsent == true) SButton(tr("Келісім беру", "Дать согласие", "Give consent"), { nav.navigate(Routes.CONSENT) })
            else {
                SCard {
                    val up = ui.upload
                    if (up == null) Text(tr("PDF, DOCX, XLSX, PPTX, JPG не PNG файлын таңдаңыз.", "Выберите файл PDF, DOCX, XLSX, PPTX, JPG или PNG.", "Pick a PDF, DOCX, XLSX, PPTX, JPG or PNG file."), color = c.muted)
                    else Text(up.name + (up.pages?.let { " · " + lang.t("$it бет", "$it стр.", "$it pages") } ?: ""), style = MaterialTheme.typography.titleSmall, color = c.text)
                    SButton(if (up == null) tr("Файл таңдау", "Выбрать файл", "Choose a file") else tr("Басқа файл", "Другой файл", "Another file"), pick,
                        Modifier.padding(top = 8.dp).testTag("pick-file"), kind = BtnKind.Secondary, icon = SivaIcons.File, loading = ui.busy && ui.upload == null)
                }
                if (svc == null) Notice(tr("Бұл нүктеде онлайн басып шығару әзірге жоқ.", "В этой точке онлайн-печати пока нет.", "No online printing here yet."))
                if (ui.upload != null && svc != null) {
                    Text(tr("Өлшемі", "Формат", "Size"), style = MaterialTheme.typography.titleSmall, color = c.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (s in svc.pricing.sizes.keys.ifEmpty { setOf("A4") }) Chip(s, o.size == s, { o = o.copy(size = s) }) }
                    PrintToggle(tr("Түрлі-түсті", "Цветная", "Colour"), o.color) { o = o.copy(color = it) }
                    PrintToggle(tr("Екі жағынан", "Двусторонняя", "Double-sided"), o.duplex) { o = o.copy(duplex = it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Даналар", "Копии", "Copies"), Modifier.weight(1f), color = c.text)
                        SButton("−", { if (o.copies > 1) o = o.copy(copies = o.copies - 1) }, kind = BtnKind.Ghost)
                        Text("${o.copies}", Modifier.padding(horizontal = 12.dp), color = c.text)
                        SButton("+", { if (o.copies < 100) o = o.copy(copies = o.copies + 1) }, kind = BtnKind.Ghost)
                    }
                    SField(o.range, { o = o.copy(range = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '-' || ch == ' ' }.take(60)) }, tr("Беттер (бос — бәрі)", "Страницы (пусто — все)", "Pages (empty = all)"), placeholder = "1-5, 8", keyboard = KeyboardType.Number)
                    Text(tr("Төлем", "Оплата", "Payment"), style = MaterialTheme.typography.titleSmall, color = c.text)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if ("pickup" in cat.shop.payments || cat.shop.payments.isEmpty()) Chip(tr("Алғанда", "При получении", "On pickup"), pay == "pickup", { pay = "pickup" })
                        if ("kaspi" in cat.shop.payments) Chip("Kaspi", pay == "kaspi", { pay = "kaspi" })
                    }
                    SField(note, { note = it.take(300) }, tr("Ескертпе", "Комментарий", "Note"))
                    ui.quote?.let { q ->
                        SCard {
                            for (l in q.lines) Row { Text(Cafes.name(lang, l.nameKk, l.nameRu), Modifier.weight(1f), color = c.text); Text(Cafes.money(l.total), color = c.text) }
                            Text(tr("Барлығы: ", "Итого: ", "Total: ") + Cafes.money(q.total), style = MaterialTheme.typography.titleMedium, color = c.text)
                            if (q.review) Text(tr("Бағаны оператор растайды.", "Цену подтвердит оператор.", "The operator will confirm the price."), color = c.muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            ui.error?.let { Notice(it.message, danger = true) }
        }
        if (ui.upload != null && svc != null) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            SButton(tr("Тапсырыс беру", "Оформить заказ", "Place order"), { vm.place(o, pay, note) { j -> nav.navigate(Routes.printJob(j.id)) } }, Modifier.fillMaxWidth().testTag("print-place"),
                enabled = ui.quote != null, loading = ui.busy)
        }
    }
}

@Composable
fun PrintJobScreen(nav: NavController, id: Long, vm: PrintViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    LaunchedEffect(id) { while (true) { vm.loadJob(id); delay(15_000) } }
    val j = ui.job?.takeIf { it.id == id }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Тапсырыс", "Заказ", "Order") + (j?.let { " №" + it.pickupCode } ?: ""), onBack = { nav.popBackStack() })
        if (j == null) { if (ui.error != null) Notice(ui.error!!.message, Modifier.padding(16.dp), danger = true) else Loading(); return }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SCard(Modifier.fillMaxWidth(), fill = if (j.status == "ready") c.pale[2] else c.primarySoft, border = if (j.status == "ready") c.pale[2] else c.primarySoft) {
                Text(printStatus(j.status, lang), style = MaterialTheme.typography.titleLarge, color = c.text)
                j.ahead?.takeIf { j.status == "new" && it > 0 }?.let { Text(lang.t("Алдыңызда $it тапсырыс", "Перед вами $it заказ(ов)", "$it ahead of you") + (j.etaMin?.let { m -> " · ≈ $m " + lang.t("мин", "мин", "min") } ?: ""), color = c.muted) }
                Text(j.pickupCode, fontSize = 44.sp, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.fillMaxWidth().testTag("print-code"), textAlign = TextAlign.Center)
                Text(Cafes.name(lang, j.shopNameKk, j.shopNameRu) + " · " + Cafes.name(lang, j.placeKk, j.placeRu), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            j.pickupToken?.takeIf { it.isNotBlank() && j.status in setOf("new", "printing", "ready") }?.let { QrImage(it, Modifier.size(200.dp)) }
            if (j.priceState == "proposed" && j.proposedTotal != null) Notice(tr("Оператор жаңа баға ұсынды: ", "Оператор предложил новую цену: ", "New price proposed: ") + Cafes.money(j.proposedTotal))
            Text(tr("Барлығы: ", "Итого: ", "Total: ") + Cafes.money(j.total), style = MaterialTheme.typography.titleMedium, color = c.text)
            ui.error?.let { Notice(it.message, danger = true) }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (j.paymentMethod == "kaspi" && j.paymentStatus in setOf("unpaid", "pending", "failed") && j.status == "new")
                SButton(tr("Kaspi арқылы төлеу", "Оплатить в Kaspi", "Pay with Kaspi"), { j.pay?.url?.takeIf { it.isNotBlank() }?.let(platform::openUrl) ?: vm.pay(j.id, "kaspi", platform::openUrl) }, Modifier.fillMaxWidth(), icon = SivaIcons.Ext)
            if (j.status == "new") SButton(tr("Болдырмау", "Отменить", "Cancel"), { vm.cancel(j.id) }, Modifier.fillMaxWidth(), kind = BtnKind.Danger)
        }
    }
}
