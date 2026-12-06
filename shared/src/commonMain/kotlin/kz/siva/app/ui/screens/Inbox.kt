package kz.siva.app.ui.screens

import kz.siva.app.ui.open
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.InboxRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.ApiException
import kz.siva.app.net.InboxItem
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.IconTile
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.theme.Siva

data class InboxUi(
    val loading: Boolean = false,
    val items: List<InboxItem> = emptyList(),
    val unread: Int = 0,
    val nextBefore: Long? = null,
    val onlyUnread: Boolean = false,
    val error: ApiException? = null,
    val loaded: Boolean = false,
)

class InboxViewModel(private val repo: InboxRepository, private val account: AccountRepository, val settings: Prefs) : ViewModel() {
    val signedIn = account.signedIn
    private val _ui = MutableStateFlow(InboxUi())
    val ui = _ui.asStateFlow()

    fun load(reset: Boolean = true) {
        if (!account.signedIn.value) return
        val cur = _ui.value
        if (cur.loading) return
        _ui.value = cur.copy(loading = true, error = null)
        viewModelScope.launch {
            try {
                val p = repo.page(if (reset) null else cur.nextBefore, cur.onlyUnread)
                _ui.value = _ui.value.copy(loading = false, loaded = true, items = if (reset) p.items else cur.items + p.items, unread = p.unread, nextBefore = p.nextBefore)
                account.setUnread(p.unread)
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(loading = false, loaded = true, error = e)
            }
        }
    }

    fun filter(unread: Boolean) { _ui.value = _ui.value.copy(onlyUnread = unread); load() }

    fun open(item: InboxItem) {
        if (item.read) return
        _ui.value = _ui.value.copy(items = _ui.value.items.map { if (it.id == item.id) it.copy(read = true) else it })
        viewModelScope.launch { runCatching { repo.markRead(listOf(item.id)) }.onSuccess { _ui.value = _ui.value.copy(unread = it.unread); account.setUnread(it.unread) } }
    }

    fun markAll() = viewModelScope.launch {
        runCatching { repo.markAll() }.onSuccess { r ->
            _ui.value = _ui.value.copy(unread = r.unread, items = _ui.value.items.map { it.copy(read = true) })
            account.setUnread(r.unread)
        }.onFailure { e -> if (e is ApiException) _ui.value = _ui.value.copy(error = e) }
    }
}

data class Cat(val label: String, val icon: String, val tone: Int)

fun inboxCategory(c: String, lang: Lang): Cat = when (c) {
    "cafe" -> Cat(lang.t("Кофехана", "Кофейня", "Café"), "cup", 3)
    "print" -> Cat(lang.t("Полиграфия", "Полиграфия", "Print shop"), "printer", 1)
    "deadlines" -> Cat(lang.t("Мерзім", "Дедлайн", "Deadline"), "clock", 3)
    "digest" -> Cat(lang.t("Топтама", "Подборка", "Digest"), "spark", 4)
    "events" -> Cat(lang.t("Іс-шара", "Мероприятие", "Event"), "ticket", 1)
    "mentors" -> Cat(lang.t("Менторлар", "Менторы", "Mentors"), "mentor", 2)
    "market" -> Cat(lang.t("Маркет", "Маркет", "Market"), "bag", 2)
    "jobs" -> Cat(lang.t("Жұмыс", "Работа", "Jobs"), "briefcase", 0)
    "community" -> Cat(lang.t("Қауымдастық", "Сообщество", "Community"), "users", 4)
    "moderation" -> Cat(lang.t("Модерация", "Модерация", "Moderation"), "shield", 3)
    else -> Cat(lang.t("Хабарлама", "Уведомление", "Notice"), "bell", 4)
}

/** «5 мин бұрын» … like inboxAgo() */
fun ago(iso: String, now: Instant, lang: Lang): String {
    val t = AlmatyDate.parseInstant(iso) ?: return ""
    val min = maxOf(0, (now.epochSeconds - t.epochSeconds) / 60)
    if (min < 1) return lang.t("Жаңа ғана", "Только что", "Just now")
    if (min < 60) return lang.t("$min мин бұрын", "$min мин назад", "$min min ago")
    val h = min / 60
    if (h < 24) return lang.t("$h сағ бұрын", "$h ч назад", "$h h ago")
    val d = h / 24
    if (d < 7) return lang.t("$d күн бұрын", "$d дн. назад", "$d days ago")
    return AlmatyDate.fDate(AlmatyDate.today(t), lang)
}

/** an in-site path the app knows → its screen; else null (opened on the web) */
fun routeOfLink(link: String): String? {
    Regex("^/event/(\\d+)").find(link)?.let { return Routes.detail("event:" + it.groupValues[1]) }
    Regex("^/job/([^/?#]+)").find(link)?.let { return Routes.detail("job:" + it.groupValues[1]) }
    Regex("^/opportunity/([^/?#]+)").find(link)?.let { return Routes.detail("opp:" + it.groupValues[1]) }
    if (link.startsWith("/calendar")) return Routes.CALENDAR
    return null
}

/** where a notification's site path opens: its native screen ([routeOfLink], then [Opener.targetOfPath]), else the
    site page inside the app (never the system browser, which has no session) */
fun inboxTarget(link: String): kz.siva.app.ui.OpenTarget =
    routeOfLink(link)?.let { kz.siva.app.ui.OpenTarget.Native(it) } ?: kz.siva.app.ui.Opener.targetOfPath(link) ?: kz.siva.app.ui.OpenTarget.Web(link)

@Composable
fun InboxScreen(nav: NavController, vm: InboxViewModel = koinViewModel()) {
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(signedIn) { if (signedIn) vm.load() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Хабарлар", "Уведомления", "Inbox"), onBack = { nav.popBackStack() }) {
            if (signedIn && ui.unread > 0) LinkButton(tr("Бәрін оқылды деу", "Прочитать все", "Mark all read"), { vm.markAll() }, Modifier.testTag("mark-all"))
        }
        if (!signedIn) {
            Column(Modifier.padding(16.dp)) {
                Empty(SivaIcons.Bell, tr("Хабарлар аккаунтпен келеді: іс-шара, мерзім, кофехана мен полиграфия тапсырыстары. Кіріңіз — бұрын сайтта не ботта болған хабарлар да осында.",
                    "Уведомления приходят в аккаунт: мероприятия, сроки, заказы в кофейне и полиграфии. Войдите — здесь будут и уведомления с сайта и бота.",
                    "Notifications come with an account: events, deadlines, café and print orders. Sign in to see them here."),
                    action = { SButton(tr("Кіру", "Войти", "Sign in"), { nav.navigate(Routes.SIGNIN) }, icon = SivaIcons.User, modifier = Modifier.testTag("inbox-signin")) })
            }
            return
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Барлығы", "Все", "All"), !ui.onlyUnread, { vm.filter(false) })
            Chip(tr("Оқылмаған", "Непрочитанные", "Unread") + if (ui.unread > 0) " · ${ui.unread}" else "", ui.onlyUnread, { vm.filter(true) })
        }
        val now = AlmatyDate.now()
        PullToRefreshBox(isRefreshing = ui.loading && ui.items.isNotEmpty(), onRefresh = { vm.load() }, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ui.error?.let { e -> item { Notice(e.message, danger = !e.offline) } }
                if (ui.loading && ui.items.isEmpty()) item { Loading() }
                else if (ui.loaded && ui.items.isEmpty() && ui.error == null) item {
                    Empty(SivaIcons.Bell, if (ui.onlyUnread) tr("Оқылмаған хабар жоқ.", "Непрочитанных нет.", "No unread notifications.")
                        else tr("Әзірге хабарлама жоқ. Сізге сәйкес вакансия, жақын мерзім немесе тапсырыс күйі өзгергенде осында шығады.",
                            "Уведомлений пока нет. Здесь появятся подходящие вакансии, близкие сроки и статусы заказов.",
                            "No notifications yet. Matching vacancies, close deadlines and order updates will show here."))
                }
                items(ui.items, key = { it.id }) { it2 ->
                    val cat = inboxCategory(it2.category, lang)
                    SCard(onClick = {
                        vm.open(it2)
                        it2.link?.takeIf { l -> l.startsWith("/") }?.let { l -> nav.open(inboxTarget(l)) }
                    }, fill = if (it2.read) c.surface else c.surface2) {
                        Row(verticalAlignment = Alignment.Top) {
                            IconTile(kz.siva.app.ui.components.iconOf(cat.icon), cat.tone, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(cat.label, style = MaterialTheme.typography.labelMedium, color = c.ink[cat.tone], modifier = Modifier.weight(1f))
                                    Text(ago(it2.createdAt, now, lang), style = MaterialTheme.typography.labelSmall, color = c.muted)
                                    if (!it2.read) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(8.dp).clip(CircleShape).background(c.primary)) }
                                }
                                Text(it2.text, style = MaterialTheme.typography.bodyMedium, color = c.text)
                            }
                        }
                    }
                }
                if (ui.nextBefore != null && ui.items.isNotEmpty()) item {
                    SButton(tr("Тағы жүктеу", "Загрузить ещё", "Load more"), { vm.load(reset = false) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, loading = ui.loading)
                }
            }
        }
    }
}
