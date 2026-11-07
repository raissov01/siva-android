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

@Composable
fun HomeScreen(nav: NavController, vm: HomeViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var q by remember { mutableStateOf("") }
    val today = AlmatyDate.today(now)
    val wd = AlmatyDate.weekdayMon(today)
    val todays = Timetable.on(st.classes, wd)
    val next = Timetable.next(st.classes, wd, AlmatyDate.nowMinutes(now))
    val open = { ref: String -> nav.navigate(Routes.detail(ref)) }

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("home"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (st.name.isNotBlank()) tr("Сәлем, ${st.name}", "Привет, ${st.name}", "Hi, ${st.name}") else tr("Сәлем!", "Привет!", "Hi!"),
                            style = MaterialTheme.typography.headlineSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(AlmatyDate.WEEK_LONG.getValue(lang)[wd] + ", " + AlmatyDate.fDate(today, lang, today), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { SIcon(SivaIcons.Gear, tint = c.muted, contentDescription = tr("Баптаулар", "Настройки", "Settings")) }
                }
            }
            item {
                SField(q, { q = it }, tr("Не іздейсің?", "Что ищешь?", "What are you looking for?"),
                    trailing = { SIcon(SivaIcons.Search, tint = c.muted, size = 20.dp) }, modifier = Modifier.testTag("home-search"))
            }
            if (q.isNotBlank()) {
                val hits = search(st.content, q, lang, today)
                if (hits.isEmpty()) item { Empty(SivaIcons.Search, tr("Ештеңе табылмады.", "Ничего не найдено.", "Nothing found.")) }
                items(hits, key = { "s" + it.ref }) { h -> ItemRow(h, onClick = { open(h.ref) }) }
                return@LazyColumn
            }
            if (err != null && st.content.source == "unavailable") item { Notice(err!!.message, danger = true) }
            else if (err?.offline == true) item { Notice(tr("Желі жоқ: соңғы сақталған дерек көрсетілген.", "Нет сети: показаны последние сохранённые данные.", "Offline: showing the last saved data.")) }

            // next class
            item {
                when {
                    st.classes.isEmpty() -> SCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(SivaIcons.Timetable, 0)
                            Spacer(Modifier.width(12.dp))
                            Text(tr("Кестеңізді қосыңыз", "Добавьте своё расписание", "Add your timetable"), style = MaterialTheme.typography.titleMedium, color = c.text)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(tr("Сабақтарыңызды бір рет енгізіңіз: мұнда келесі сабақ, күнтізбеде апталық кесте шығады. Кесте тек осы құрылғыда сақталады.",
                            "Внесите пары один раз: здесь появится следующая пара, в календаре — недельное расписание. Расписание хранится только на этом устройстве.",
                            "Enter your classes once: the next class shows here and the week in the calendar. Stored only on this device."),
                            style = MaterialTheme.typography.bodySmall, color = c.muted)
                        Spacer(Modifier.height(12.dp))
                        SButton(tr("Кестені қосу", "Добавить расписание", "Add timetable"), { nav.navigate(Routes.TIMETABLE) }, icon = SivaIcons.Plus, modifier = Modifier.testTag("add-timetable"))
                    }
                    next == null -> SCard {
                        Text(tr("Бүгін басқа сабақ жоқ", "Сегодня больше нет пар", "No more classes today"), style = MaterialTheme.typography.titleMedium, color = c.text)
                        Text(tr("Аптаның кестесі күнтізбеде.", "Расписание недели — в календаре.", "The week's timetable is in the calendar."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        LinkButton(tr("Күнтізбені ашу", "Открыть календарь", "Open calendar"), { nav.navigate(Routes.CALENDAR) })
                    }
                    else -> {
                        val left = AlmatyDate.toMin(next.t) - AlmatyDate.nowMinutes(now)
                        SCard(fill = c.primarySoft, border = c.primarySoft) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (left > 0) tr("Келесі сабақ", "Следующая пара", "Next class") + ", " + inMinutes(left, lang) else tr("Қазір жүріп жатыр", "Идёт сейчас", "In progress"),
                                    style = MaterialTheme.typography.labelMedium, color = c.primary, modifier = Modifier.weight(1f))
                                Text(next.t, style = MaterialTheme.typography.titleLarge, color = c.primary)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(next.name, style = MaterialTheme.typography.titleLarge, color = c.text)
                            Text(listOf(next.kind, if (next.room.isNotBlank()) tr("аудитория", "аудитория", "room") + " " + next.room else "").filter { it.isNotBlank() }.joinToString(", ") +
                                " · ${next.t}–${next.end}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                }
            }
            // sections
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(Sections.ALL, key = { it.id.name }) { s ->
                        val tone = s.id.ordinal % 5
                        SCard(Modifier.width(132.dp).height(108.dp), onClick = { nav.navigate(Routes.sections(s.id.name.lowercase())) }, padding = PaddingValues(12.dp)) {
                            IconTile(iconOf(s.icon), tone, 36.dp)
                            Spacer(Modifier.height(8.dp))
                            Text(lt(s.label), style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 2, softWrap = true)
                        }
                    }
                }
            }
            item {
                RowItem(tr("Қызметтер", "Сервисы", "Services"), sub = tr("Кофехана, полиграфия, клубтар, карта", "Кофейня, полиграфия, клубы, карта", "Café, print shop, clubs, map"),
                    icon = SivaIcons.Cup, tone = 3, onClick = { nav.navigate(Routes.SERVICES) }, modifier = Modifier.testTag("home-services"))
            }
            if (todays.isNotEmpty()) {
                item { SectionHead(tr("Бүгінгі сабақтар", "Пары сегодня", "Today's classes"), more = { LinkButton(tr("Кестені өзгерту", "Изменить", "Edit"), { nav.navigate(Routes.TIMETABLE) }) }) }
                items(todays, key = { "c" + it.id }) { e ->
                    RowItem(e.name, sub = "${e.t}–${e.end}" + listOf(e.kind, if (e.room.isNotBlank()) tr("ауд.", "ауд.", "room") + " " + e.room else "").filter { it.isNotBlank() }.joinToString(", ", prefix = " · "),
                        icon = SivaIcons.Book, tone = 0, titleWeight = if (e.id == next?.id) FontWeight.Bold else FontWeight.SemiBold)
                }
            }
            item { SectionHead(tr("Жақын мерзімдер", "Ближайшие сроки", "Upcoming deadlines"), more = { LinkButton(tr("Күнтізбе", "Календарь", "Calendar"), { nav.navigate(Routes.CALENDAR) }) }) }
            if (st.agenda.isEmpty()) item {
                Empty(SivaIcons.Clock, tr("Алдағы 7 күнде мерзім жоқ. Мүмкіндікті күнтізбеге қосыңыз немесе өз мерзіміңізді жазыңыз.",
                    "На ближайшие 7 дней сроков нет. Добавьте возможность в календарь или запишите свой срок.",
                    "No deadlines in the next 7 days. Pin an opportunity or add your own."))
            } else items(st.agenda.take(5), key = { "a" + it.id }) { a ->
                RowItem(a.title(lang), sub = agendaWhen(a, today, lang), icon = iconOf(a.icon), tone = a.tone,
                    onClick = a.ref?.let { r -> { open(r) } } ?: { nav.navigate(Routes.CALENDAR) })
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

private fun search(c: Content, q: String, lang: Lang, today: LocalDate): List<ListItem> {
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

