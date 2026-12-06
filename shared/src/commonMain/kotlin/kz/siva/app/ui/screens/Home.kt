package kz.siva.app.ui.screens

import kz.siva.app.logic.plusDays
import kz.siva.app.logic.minusDays
import kz.siva.app.logic.plusWeeks
import kz.siva.app.logic.minusWeeks
import kz.siva.app.logic.plusMonths
import kz.siva.app.logic.minusMonths
import kz.siva.app.logic.withDayOfMonth
import kz.siva.app.logic.isBefore
import kz.siva.app.logic.isAfter
import kz.siva.app.logic.monthValue
import kz.siva.app.logic.dom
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ClassEntry
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.Agenda
import kz.siva.app.logic.ListItem
import kz.siva.app.logic.Listing
import kz.siva.app.logic.SectionId
import kz.siva.app.logic.Sections
import kz.siva.app.logic.Timetable
import kz.siva.app.net.Content
import kz.siva.app.ui.Routes
import kz.siva.app.ui.CatalogViewModel
import kz.siva.app.ui.TileGrid
import kz.siva.app.ui.openModule
import kz.siva.app.ui.openTab
import kz.siva.app.ui.openView
import kz.siva.app.logic.Nav
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.IconTile
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

data class HomeState(
    val content: Content = Content.EMPTY,
    val classes: List<ClassEntry> = emptyList(),
    val agenda: List<Agenda.Entry> = emptyList(),
    val name: String = "",
)

class HomeViewModel(
    private val contentRepo: ContentRepository,
    local: LocalRepository,
    settings: Prefs,
    account: AccountRepository,
) : ViewModel() {
    val now = MutableStateFlow(AlmatyDate.now())
    val refreshing = contentRepo.refreshing
    val error = contentRepo.error
    val state = combine(contentRepo.content, local.timetable, local.own, local.pins, combine(settings.state, account.me, now) { s, m, n -> Triple(s, m, n) }) { c, tt, own, pins, (s, me, n) ->
        val today = AlmatyDate.today(n)
        HomeState(c, tt, Agenda.upcoming(own, pins, today, 7), me?.user?.name?.takeIf { it.isNotBlank() } ?: s.name)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    init { viewModelScope.launch { while (true) { delay(60_000); now.value = AlmatyDate.now() } } }
    fun refresh() { viewModelScope.launch { contentRepo.refresh() } }
}

/**
 * «Бүгін» (web components/views/home.tsx + today.tsx), from the data the app has: the nearest deadline as the banner,
 * the pinned services grid, the 2×2 quick actions, the «Бүгін» list (next class, reminded deadlines; one hint row when
 * empty), then the contextual blocks the app already had (today's classes, news). Search, the bell and the avatar are
 * in the header (AppRoot). The Platonus banner/marks and «Соңғы ашылғандар» need data the app does not have yet.
 */
@Composable
fun HomeScreen(nav: NavController, vm: HomeViewModel = koinViewModel(), cat: CatalogViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val ctx by cat.ctx.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val today = AlmatyDate.today(now)
    val wd = AlmatyDate.weekdayMon(today)
    val todays = Timetable.on(st.classes, wd)
    val next = Timetable.next(st.classes, wd, AlmatyDate.nowMinutes(now))
    val open = { ref: String -> nav.navigate(Routes.detail(ref)) }
    val pins = Nav.resolveIds(Nav.DEFAULT_PINS, ctx)

    val list = rememberLazyListState()
    // the offline / error notice arrives after the first frame as a new first item; the list keeps its first visible
    // item (the tiles) in place, so the notice would sit above the top edge: a list still at the top shows it
    val notice = (err != null && st.content.source == "unavailable") || err?.offline == true
    LaunchedEffect(notice) { if (notice && list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset == 0) list.scrollToItem(0) }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("home"), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (err != null && st.content.source == "unavailable") item { Notice(err!!.message, danger = true) }
            else if (err?.offline == true) item { Notice(tr("Желі жоқ: соңғы сақталған дерек көрсетілген.", "Нет сети: показаны последние сохранённые данные.", "Offline: showing the last saved data.")) }

            // one banner: the nearest reminded deadline
            st.agenda.firstOrNull()?.let { a ->
                item(key = "banner") {
                    SCard(fill = c.primary, border = c.primary, onClick = { a.ref?.let(open) ?: nav.navigate(Routes.CALENDAR) }, modifier = Modifier.fillMaxWidth().testTag("home-banner")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.title(lang), style = MaterialTheme.typography.titleMedium, color = c.onPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(tr("Ең жақын мерзім", "Ближайший срок", "Nearest deadline") + " · " + agendaWhen(a, today, lang), style = MaterialTheme.typography.bodySmall, color = c.onPrimary)
                            }
                            Spacer(Modifier.width(12.dp))
                            SIcon(SivaIcons.Clock, tint = c.onPrimary, size = 26.dp)
                        }
                    }
                }
            }

            if (pins.isNotEmpty()) item(key = "pins") { TileGrid(pins) { m -> nav.openModule(m, lang.l(m.label)) } }

            item(key = "acts") { HomeActions(nav, ctx.platonus, ctx.signedIn) }

            // «Бүгін»: next class, reminded deadlines; nothing: one hint row
            item(key = "today-h") { SectionHead(tr("Бүгін", "Сегодня", "Today"), more = { LinkButton(tr("Күнтізбе", "Календарь", "Calendar"), { nav.navigate(Routes.CALENDAR) }) }) }
            if (st.classes.isNotEmpty()) item(key = "next") {
                if (next == null) RowItem(tr("Бүгін басқа сабақ жоқ", "Сегодня больше нет пар", "No more classes today"), sub = tr("Аптаның кестесі күнтізбеде", "Расписание недели — в календаре", "The week's timetable is in the calendar"),
                    icon = SivaIcons.Timetable, tone = 0, onClick = { nav.navigate(Routes.CALENDAR) }, modifier = Modifier.testTag("next-class"))
                else {
                    val left = AlmatyDate.toMin(next.t) - AlmatyDate.nowMinutes(now)
                    val whenTxt = if (left > 0) tr("Келесі сабақ", "Следующая пара", "Next class") + ", " + inMinutes(left, lang) else tr("Қазір жүріп жатыр", "Идёт сейчас", "In progress")
                    val where = if (next.room.isNotBlank()) tr("аудитория", "аудитория", "room") + " " + next.room else ""
                    RowItem("${next.t} · ${next.name}", sub = listOf(whenTxt, where).filter { it.isNotBlank() }.joinToString(" · "),
                        icon = SivaIcons.Timetable, tone = 0, onClick = { nav.navigate(if (next.room.isNotBlank()) Routes.MAP else Routes.TIMETABLE) }, modifier = Modifier.testTag("next-class"))
                }
            }
            items(st.agenda.take(5), key = { "a" + it.id }) { a ->
                RowItem(a.title(lang), sub = agendaWhen(a, today, lang), icon = iconOf(a.icon), tone = a.tone,
                    onClick = a.ref?.let { r -> { open(r) } } ?: { nav.navigate(Routes.CALENDAR) })
            }
            if (st.classes.isEmpty() && st.agenda.isEmpty()) item(key = "today-empty") {
                RowItem(tr("Бүгінгі сабақтар белгісіз", "Пары на сегодня неизвестны", "Today's classes are unknown"),
                    sub = tr("Кестені қосыңыз немесе мерзімді күнтізбеге қосыңыз", "Добавьте расписание или срок в календарь", "Add your timetable or a deadline to the calendar"),
                    icon = SivaIcons.Timetable, tone = 0, onClick = { nav.navigate(Routes.TIMETABLE) }, modifier = Modifier.testTag("today-empty"))
            }

            if (todays.isNotEmpty()) {
                item { SectionHead(tr("Бүгінгі сабақтар", "Пары сегодня", "Today's classes"), more = { LinkButton(tr("Кестені өзгерту", "Изменить", "Edit"), { nav.navigate(Routes.TIMETABLE) }) }) }
                items(todays, key = { "c" + it.id }) { e ->
                    RowItem(e.name, sub = "${e.t}–${e.end}" + listOf(e.kind, if (e.room.isNotBlank()) tr("ауд.", "ауд.", "room") + " " + e.room else "").filter { it.isNotBlank() }.joinToString(", ", prefix = " · "),
                        icon = SivaIcons.Book, tone = 0, titleWeight = if (e.id == next?.id) FontWeight.Bold else FontWeight.SemiBold)
                }
            }
            item { SectionHead(tr("Жаңалықтар", "Новости", "News"), more = { LinkButton(tr("Барлығын қарау", "Смотреть все", "See all"), { nav.navigate(Routes.sections("events")) }) }) }
            val news = news(st.content, today)
            if (news.isEmpty()) item {
                if (st.content.source == "loading") kz.siva.app.ui.components.Loading()
                else Empty(SivaIcons.Megaphone, tr("Әзірге жаңалық жоқ.", "Пока новостей нет.", "No news yet."))
            } else items(news, key = { "n" + it.ref }) { n -> ItemRow(n, onClick = { open(n.ref) }) }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/** the quick actions of «Бүгін», in order. Platonus only while the server offers it ([kz.siva.app.net.AppConfig.platonus]):
    the site keeps the tile and sends it to the grades page, but with Platonus turned off the app shows no Platonus entry */
internal fun homeActionIds(platonus: Boolean): List<String> = listOf("ai", "gpa", "certificates") + if (platonus) listOf("platonus") else emptyList()

/** the 2×2 quick actions (today.tsx HomeActions): ask the AI, the GPA simulator, a certificate, Platonus ([homeActionIds]) */
@Composable
private fun HomeActions(nav: NavController, platonus: Boolean, signedIn: Boolean) {
    val all = mapOf(
        "ai" to (SivaIcons.Spark to tr("ЖИ-ден сұра", "Спроси ИИ", "Ask the AI")),
        "gpa" to (SivaIcons.Calc to tr("GPA симулятор", "Симулятор GPA", "GPA simulator")),
        "certificates" to (SivaIcons.Doc to tr("Анықтама алу", "Получить справку", "Get a certificate")),
        "platonus" to (SivaIcons.Chart to "Platonus"),
    )
    val acts = homeActionIds(platonus).map { id -> all.getValue(id).let { (icon, label) -> Triple(id, icon, label) } }
    val titles = acts.associate { it.first to it.third }
    val run = { id: String ->
        when (id) {
            "ai" -> nav.openTab("ai")
            "gpa" -> nav.openView("gpa", titles.getValue(id))
            "certificates" -> nav.openView("certificates", titles.getValue(id))
            // signed out, the site asks to sign in first
            else -> if (!signedIn) nav.navigate(Routes.SIGNIN) else nav.openView("grades?t=platonus", "Platonus")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (pair in acts.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((id, icon, label) in pair) {
                SCard(Modifier.weight(1f).testTag("act-$id"), onClick = { run(id) }, padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(icon, 0, 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, color = Siva.c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun inMinutes(left: Int, lang: Lang): String = if (left >= 60) lang.t("${left / 60} сағ ${left % 60} мин кейін", "через ${left / 60} ч ${left % 60} мин", "in ${left / 60} h ${left % 60} min")
    else lang.t("$left мин кейін", "через $left мин", "in $left min")

fun agendaWhen(a: Agenda.Entry, today: LocalDate, lang: Lang): String {
    val d = LocalDate.parse(a.date)
    val days = AlmatyDate.daysBetween(today, d)
    val rel = when (days) { 0L -> lang.t("Бүгін", "Сегодня", "Today"); 1L -> lang.t("Ертең", "Завтра", "Tomorrow"); else -> AlmatyDate.fDate(d, lang, today) }
    return rel + (if (a.time.isNotBlank()) ", ${a.time}" else "") + " · " + a.kindLabel(lang)
}

/** home news: the next 3 events, then the newest opportunities (like home.tsx) */
private fun news(c: Content, today: LocalDate): List<ListItem> {
    val ev = c.events.map(Listing::event).filter { it.date != null && !LocalDate.parse(it.date).isBefore(today) }.sortedBy { it.date }.take(3)
    val opps = c.opportunities.filter { Sections.isOpen(it.deadline, today) }.sortedByDescending { it.postedAt }.take(4).map(Listing::opp)
    val jobs = c.jobs.filter { Sections.isOpen(it.deadline, today) }.sortedByDescending { it.postedAt }.take(2).map(Listing::job)
    return ev + opps + jobs
}

/** feed items matching a query, across every section (the content half of «Іздеу») */
fun searchContent(c: Content, q: String, lang: Lang, today: LocalDate): List<ListItem> {
    val f = kz.siva.app.logic.Filters(q = q)
    return SectionId.entries.flatMap { id ->
        val tabs = Sections.of(id).tabs.ifEmpty { listOf(kz.siva.app.logic.Tab("", kz.siva.app.net.LText())) }
        tabs.flatMap { t -> Listing.items(c, id, t.id, f, "", lang, today) }
    }.distinctBy { it.ref }.take(30)
}

/** one feed row: icon tile, title, org, deadline/date, badge */
@Composable
fun ItemRow(it: ListItem, onClick: () -> Unit, saved: Boolean = false) {
    val c = Siva.c
    val lang = LocalLang.current
    val today = AlmatyDate.today()
    val tone = when (it.kind) { "job" -> 2; "opp" -> 0; "event" -> 1; "deal" -> 3; else -> 4 }
    val sub = buildList {
        lang.l(it.org).takeIf { s -> s.isNotBlank() }?.let(::add)
        if (it.date != null) add(AlmatyDate.fDate(LocalDate.parse(it.date), lang, today) + (it.time?.let { t -> ", $t" } ?: ""))
        else it.deadline?.takeIf { d -> d.isNotBlank() }?.let { d ->
            runCatching { LocalDate.parse(d.take(10)) }.getOrNull()?.let { dd ->
                val left = AlmatyDate.daysBetween(today, dd)
                add(if (left <= 7) lang.t("$left күн қалды", "осталось $left дн.", "$left days left") else lang.t("мерзімі ", "до ", "until ") + AlmatyDate.fDate(dd, lang, today))
            }
        }
    }.joinToString(" · ")
    RowItem(lang.l(it.title), sub = sub, icon = iconOf(it.icon), tone = tone, onClick = onClick, trailing = {
        Column(horizontalAlignment = Alignment.End) {
            if (it.badge != null) Tag(it.badge, tone)
            if (saved) SIcon(SivaIcons.Heart, tint = c.heart, size = 16.dp)
        }
        SIcon(SivaIcons.Chev, tint = c.muted, size = 18.dp)
    })
}

