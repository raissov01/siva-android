package kz.siva.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.logic.Notify
import kz.siva.app.net.ApiException
import kz.siva.app.net.NotifyPrefs
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/** Settings → «Хабарламалар»: every change is a PUT of only the changed field, the reply's prefs replace the copy; a failure puts the old value back */
class NotifyViewModel(val account: AccountRepository) : ViewModel() {
    val prefs = MutableStateFlow<NotifyPrefs?>(null)
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val loadError = MutableStateFlow<String?>(null)
    val me = account.me
    val signedIn = account.signedIn
    private var loaded = false

    fun load() {
        if (loaded || !account.signedIn.value) return
        loaded = true
        viewModelScope.launch {
            try { prefs.value = account.notifications() } catch (e: ApiException) { loadError.value = e.message; loaded = false }
        }
    }

    fun save(patch: JsonObject, optimistic: NotifyPrefs) {
        val before = prefs.value
        prefs.value = optimistic
        error.value = null
        saving.value = true
        viewModelScope.launch {
            try { prefs.value = account.setNotifications(patch) }
            catch (e: ApiException) { prefs.value = before; error.value = e.message }
            finally { saving.value = false }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotifyScreen(nav: NavController, vm: NotifyViewModel = koinViewModel()) {
    val c = Siva.c
    val lang = LocalLang.current
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val loadErr by vm.loadError.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    LaunchedEffect(signedIn) { vm.load() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Хабарламалар", "Уведомления", "Notifications"), onBack = { nav.popBackStack() })
        if (!signedIn) {
            Column(Modifier.padding(16.dp)) {
                Empty(SivaIcons.Bell, tr("Хабарламаны баптау үшін аккаунтқа кіріңіз: құрылғыға аккаунтсыз хабарлама жіберілмейді.", "Войдите в аккаунт, чтобы настроить уведомления: без аккаунта устройство уведомить нельзя.", "Sign in to set up notifications: a device cannot be notified without an account."),
                    action = { SButton(tr("Аккаунтқа кіру", "Войти в аккаунт", "Sign in"), { nav.navigate(Routes.SIGNIN) }, Modifier.testTag("notify-signin")) })
            }
            return
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Telegram ботынан келетін хабарламалар. Бұл баптаулар аккаунтта сақталады.", "Сообщения от Telegram-бота. Настройки сохраняются в аккаунте.", "Messages from the Telegram bot. These settings are kept in your account."),
                style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (me?.user != null && me?.user?.telegramId == null) Notice(tr("Аккаунтқа Telegram байланыспаған, сондықтан бот хабарлама жібере алмайды. Telegram-ды сайттағы «Аккаунт» бөлімінде байланыстырыңыз.",
                "К аккаунту не привязан Telegram, поэтому бот не может присылать сообщения. Привяжите Telegram в разделе «Аккаунт» на сайте.", "Telegram is not linked to the account, so the bot cannot message you. Link Telegram in the Account section on the site."))
            val p = prefs
            if (p == null) {
                loadErr?.let { Notice(it, danger = true) } ?: Loading()
            } else {
                for (cat in Notify.CATS) {
                    SwitchRow(lang.l(cat.name), cat.sub.let(lang::l), p.categories[cat.id] == true, !saving && cat.id !in p.locked, "notify-" + cat.id) { on ->
                        vm.save(Notify.category(cat.id, on), Notify.withCategory(p, cat.id, on))
                    }
                }
                SectionHead(tr("Тыныш уақыт", "Тихие часы", "Quiet hours"))
                SwitchRow(tr("Тыныш уақыт", "Тихие часы", "Quiet hours"),
                    tr("Бұл уақытта хабарлама келмейді — кейін жіберіледі (Астана уақыты).", "В это время сообщения не приходят — отправим позже (время Астаны).", "No messages arrive during this time: they are sent later (Astana time)."),
                    p.quietHours.enabled, !saving, "notify-quiet") { on -> vm.save(Notify.quietEnabled(on), Notify.withQuiet(p, enabled = on)) }
                if (p.quietHours.enabled) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuietTime(tr("Басталуы", "С", "From"), p.quietHours.start, !saving, "notify-from", Modifier.weight(1f)) { vm.save(Notify.quietTime("start", it), Notify.withQuiet(p, start = it)) }
                    QuietTime(tr("Аяқталуы", "До", "To"), p.quietHours.end, !saving, "notify-to", Modifier.weight(1f)) { vm.save(Notify.quietTime("end", it), Notify.withQuiet(p, end = it)) }
                }
                SectionHead(tr("Күніне тікелей хабарлама", "Прямых сообщений в день", "Direct messages per day"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in Notify.DAILY_CAPS) Chip(capText(n, lang), p.dailyCap == n, { if (!saving && p.dailyCap != n) vm.save(Notify.dailyCap(n), p.copy(dailyCap = n)) }, modifier = Modifier.testTag("notify-cap-$n"))
                }
                Text(tr("Шектен асқаны келесі күні келеді. Дайджест бөлек: күніне ең көбі біреу.", "Сверх лимита придёт на следующий день. Дайджест отдельно: не больше одного в день.", "Anything over the limit arrives the next day. The digest is separate: at most one a day."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
                err?.let { Notice(it.ifBlank { tr("Сақталмады", "Не сохранилось", "Not saved") }, danger = true, modifier = Modifier.testTag("notify-error")) }
                Text(tr("Telegram-да да өзгертуге болады: ботқа /settings жазыңыз.", "Можно изменить и в Telegram: напишите боту /settings.", "You can also change this in Telegram: send the bot /settings."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
    }
}

private fun capText(n: Int, lang: kz.siva.app.core.Lang) = when (lang) {
    kz.siva.app.core.Lang.KK -> "$n хабарлама"
    kz.siva.app.core.Lang.RU -> "$n " + (if (n % 10 == 1 && n % 100 != 11) "сообщение" else if (n % 10 in 2..4 && (n % 100 < 10 || n % 100 >= 20)) "сообщения" else "сообщений")
    else -> if (n == 1) "$n message" else "$n messages"
}

@Composable
private fun SwitchRow(title: String, sub: String, on: Boolean, enabled: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Switch(on, onChange, Modifier.testTag(tag), enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = c.onPrimary, uncheckedTrackColor = c.surface2, uncheckedBorderColor = c.lineStrong, uncheckedThumbColor = c.muted))
    }
}

/** saved as soon as a whole HH:MM that differs from the stored one is typed (as on the site); a half-typed value is only shown */
@Composable
private fun QuietTime(label: String, value: String, enabled: Boolean, tag: String, modifier: Modifier, onSave: (String) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    SField(v, { v = it; if (Notify.validTime(it) && it != value) onSave(it) }, label, modifier.testTag(tag), enabled = enabled,
        placeholder = "HH:MM", error = if (v.isNotEmpty() && !Notify.validTime(v)) "HH:MM" else null)
}
