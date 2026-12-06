package kz.siva.app.feature.campus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.core.tr
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.MeResp
import kz.siva.app.platform.urlEncode
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.theme.Siva

/**
 * Routes of the campus-life services. Every service is ONE route with the web view's own parameter in `p`
 * (the part after the colon of `qa:123`, `market:new` ...), so the app's navigation host registers one
 * `composable(CampusRoutes.QA) { backStack -> QaScreen(prm = backStack.arguments?.getString("p").orEmpty(), ...) }` per service.
 * The builders below produce the concrete route; the patterns are what goes into the NavHost.
 */
object CampusRoutes {
    const val QA = "campus/qa?p={p}"
    const val MARKET = "campus/market?p={p}"
    const val ROOMMATES = "campus/roommates?p={p}"
    const val MENTORS = "campus/mentors?p={p}"
    const val SURVEYS = "campus/surveys?p={p}"
    const val CAMPUS = "campus/news?p={p}"

    private fun with(base: String, prm: String) = "$base?p=" + urlEncode(prm)
    fun qa(prm: String = "") = with("campus/qa", prm)
    fun market(prm: String = "") = with("campus/market", prm)
    fun roommates(prm: String = "") = with("campus/roommates", prm)
    fun mentors(prm: String = "") = with("campus/mentors", prm)
    fun surveys(prm: String = "") = with("campus/surveys", prm)
    fun campus(prm: String = "") = with("campus/news", prm)
}

/** What the screens need to know about the signed-in student; the app implements it over its AccountRepository. */
interface CampusSession {
    /** null = not loaded (or signed out: the app loads /api/me only when it holds a session); MeResp(user = null) = signed out */
    val me: StateFlow<MeResp?>
    /** a session token is held */
    val signedIn: StateFlow<Boolean>
}

/** where the student stands: [Ready] is the web's hasAccount (a user who has also given consent) */
enum class Acct { Loading, SignedOut, NeedsConsent, Ready }

fun acctOf(me: MeResp?, signedIn: Boolean): Acct = when {
    !signedIn -> Acct.SignedOut
    me == null -> Acct.Loading
    me.user == null -> Acct.SignedOut
    me.needsConsent -> Acct.NeedsConsent
    else -> Acct.Ready
}

@Composable
fun CampusSession.acct(): Acct {
    val m by me.collectAsStateWithLifecycle()
    val s by signedIn.collectAsStateWithLifecycle()
    return acctOf(m, s)
}

/** a request in flight, its result or its failure; the server's text is kept verbatim in [error] */
data class Loadable<T>(val data: T? = null, val error: ApiException? = null, val loading: Boolean = true)

/** Runs a request; an [ApiException] becomes a value, everything else (and cancellation) propagates. */
internal suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try { Result.success(block()) } catch (e: ApiException) { Result.failure(e) }

internal fun Throwable.apiError(): ApiException = this as? ApiException ?: ApiException(0, "error", message ?: "")

/** shared POST /api/reports (kind, id, reason), the same endpoint every community feature reports through */
class ReportApi(private val api: Api) {
    suspend fun send(kind: String, id: String, reason: String) {
        api.post("/api/reports", buildJsonObject { put("kind", kind); put("id", id); put("reason", reason) })
    }
}

/* ---------- text rules (frontend/src/lib/community.ts), the server applies the same ones ---------- */

object TextRules {
    private val handle = Regex("(^|[^a-z0-9._%+-])@[a-z0-9_]{4,}", RegexOption.IGNORE_CASE)
    private val phone = Regex("\\+?\\d{7,}")
    private val contact = Regex(
        "@[a-z0-9_]{4,}|t\\.me/|wa\\.me/|https?://|www\\.|[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}|\\b[a-z0-9-]+\\.(kz|ru|com|me|org|net|io)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val longNumber = Regex("\\d{6,}")
    private fun squeeze(s: String) = s.replace(Regex("[\\s\\-().]"), "")

    /** a phone, @handle, e-mail or link */
    fun hasContact(s: String) = contact.containsMatchIn(s) || phone.containsMatchIn(squeeze(s))
    /** Q&A: study links are fine, personal contacts are not */
    fun hasPhoneOrHandle(s: String) = handle.containsMatchIn(s) || phone.containsMatchIn(squeeze(s))
    /** 6+ digits in a row */
    fun hasLongNumber(s: String) = longNumber.containsMatchIn(squeeze(s))
    fun len(s: String) = s.trim().let { t -> var n = 0; var i = 0; while (i < t.length) { i += if (t[i].isHighSurrogate()) 2 else 1; n++ }; n }
}

/** «бүгін / кеше / N күн бұрын» exactly as the site's agoDays */
fun agoDays(n: Int, lang: Lang): String {
    if (n <= 0) return lang.t("бүгін", "сегодня", "today")
    if (n == 1) return lang.t("кеше", "вчера", "yesterday")
    val ru = if (n % 10 == 1 && n % 100 != 11) "день" else if (n % 10 in 2..4 && (n % 100 < 10 || n % 100 >= 20)) "дня" else "дней"
    return lang.t("$n күн бұрын", "$n $ru назад", "$n days ago")
}

/** whole days between an ISO timestamp and now (0 when it cannot be read) */
fun daysSince(iso: String, now: Instant = Clock.System.now()): Int =
    runCatching { ((now - Instant.parse(iso)).inWholeDays).toInt().coerceAtLeast(0) }.getOrDefault(0)

/* ---------- shared UI ---------- */

/** the site's SignInCard: a sentence and the way in */
@Composable
fun SignInCard(text: String, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    SCard(modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 10.dp))
        SButton(tr("Кіру", "Войти", "Sign in"), onSignIn)
    }
}

/** a failure shown with the server's own words */
@Composable
fun ErrorLine(e: ApiException?, modifier: Modifier = Modifier) {
    if (e != null) Notice(e.message, modifier, danger = !e.offline)
}

@Composable
fun ErrorText(msg: String?, modifier: Modifier = Modifier) {
    if (!msg.isNullOrBlank()) Notice(msg, modifier, danger = true)
}

/** [kind, kk, ru, en] */
data class ReportReason(val key: String, val kk: String, val ru: String, val en: String)

val CommonReportReasons = listOf(
    ReportReason("contact", "Байланыс деректері / жарнама", "Контакты / реклама", "Contact details / advertising"),
    ReportReason("personal", "Біреудің жеке деректері", "Чужие личные данные", "Someone's personal data"),
    ReportReason("scam", "Алаяқтық", "Мошенничество", "Fraud"),
    ReportReason("honesty", "Емтихан жауаптары, көшіру", "Ответы на экзамен, списывание", "Exam answers, cheating"),
    ReportReason("rude", "Дөрекілік", "Оскорбления", "Abuse"),
)

/** the shared report's text, as the site composes it: the reason in kk/ru, then the student's words, at most 300 chars */
fun reportText(r: ReportReason, text: String, lang: Lang): String =
    listOf(if (lang == Lang.KK) r.kk else r.ru, text.trim()).filter { it.isNotBlank() }.joinToString(": ").take(300)

/** the site's ReportSheet. [send] throws ApiException on failure (shown verbatim) and may return its own thank-you text. */
@Composable
fun ReportDialog(onDismiss: () -> Unit, reasons: List<ReportReason> = CommonReportReasons, maxText: Int = 200, send: suspend (reason: ReportReason, text: String) -> String?) {
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var text by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val thanks = tr("Шағым жіберілді. Рақмет!", "Жалоба отправлена. Спасибо!", "Report sent. Thank you!")
    val lang = kz.siva.app.core.LocalLang.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Siva.c.surface,
        title = { Text(tr("Шағымдану", "Пожаловаться", "Report")) },
        text = {
            if (sent != null) Text(sent!!)
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reasons.forEach { r -> Chip(lang.t(r.kk, r.ru, r.en), reason == r, { reason = r }, Modifier.fillMaxWidth()) }
                SField(text, { if (it.length <= maxText) text = it }, tr("Толығырақ (міндетті емес)", "Подробнее (необязательно)", "Details (optional)"))
                ErrorText(err)
            }
        },
        confirmButton = {
            if (sent != null) SButton(tr("Жабу", "Закрыть", "Close"), onDismiss)
            else SButton(tr("Жіберу", "Отправить", "Send"), {
                val r = reason ?: return@SButton
                busy = true; err = null
                scope.launch {
                    try { sent = send(r, text) ?: thanks } catch (e: ApiException) { err = e.message } catch (e: CancellationException) { throw e }
                    busy = false
                }
            }, enabled = reason != null, loading = busy)
        },
        dismissButton = { if (sent == null) SButton(tr("Бас тарту", "Отмена", "Cancel"), onDismiss, kind = BtnKind.Ghost) },
    )
}

/** a yes/no question before a destructive action */
@Composable
fun ConfirmDialog(message: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Siva.c.surface,
        text = { Text(message) },
        confirmButton = { SButton(tr("Иә", "Да", "Yes"), { onYes(); onDismiss() }, kind = BtnKind.Danger) },
        dismissButton = { SButton(tr("Жоқ", "Нет", "No"), onDismiss, kind = BtnKind.Ghost) },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun LabeledCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked, onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text, modifier = Modifier.weight(1f))
    }
}
