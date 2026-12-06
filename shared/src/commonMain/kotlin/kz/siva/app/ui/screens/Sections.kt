package kz.siva.app.ui.screens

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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.Filters
import kz.siva.app.logic.ListItem
import kz.siva.app.logic.Listing
import kz.siva.app.logic.NavSections
import kz.siva.app.logic.SectionId
import kz.siva.app.logic.Sections
import kz.siva.app.logic.StaticData
import kz.siva.app.net.Content
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.IconTile
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.openView
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

class SectionsViewModel(
    private val contentRepo: ContentRepository,
    local: LocalRepository,
    val settings: Prefs,
) : ViewModel() {
    val content = contentRepo.content
    val config = contentRepo.config
    val refreshing = contentRepo.refreshing
    val error = contentRepo.error
    val saved = local.saved.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val applied = local.apps.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val section = MutableStateFlow(SectionId.JOBS)
    val tab = MutableStateFlow("")
    val filters = MutableStateFlow(Filters())
    private var initialised = false

    /** [s]: the section key, [t]: the sub-tab; an old «Тағылымдама» tab that moved to «Гранттар» lands there */
    fun init(s: String, t: String) {
        if (initialised) return
        initialised = true
        val moved = s.equals("intern", true) && t in NavSections.MOVED_TABS
        SectionId.of(if (moved) "grants" else s)?.let { section.value = it }
        tab.value = t
    }

    fun pick(id: SectionId) { section.value = id; tab.value = ""; filters.value = Filters(q = filters.value.q) }
    fun refresh() { viewModelScope.launch { contentRepo.refresh() } }
}

/** the events topics the filter offers: the kinds that have a sub-tab of their own are left to the tabs */
internal fun eventTopics(eventsOn: Boolean): List<String> =
    listOf("career", "youth", "volunteer", "sport", "training", "holiday") + if (eventsOn) listOf("mentoring", "other") else emptyList()

internal val JOB_FLAGS = listOf("today", "noexp", "daily", "remote", "near", "evening")

/** a removable chip per filter that is on (lib/search.ts activeFilters) */
internal class ActiveFilter(val key: String, val label: String, val clear: (Filters) -> Filters)

internal fun activeFilters(id: SectionId, tab: String, f: Filters, lang: Lang): List<ActiveFilter> = buildList {
    when (id) {
        SectionId.JOBS -> {
            for (k in JOB_FLAGS) if (k in f.jobFlags) add(ActiveFilter("jf:$k", if (k == "today") lang.t("Бүгінгі", "На сегодня", "Today") else StaticData.JOB_TAGS[k]?.let(lang::l) ?: k) { it.copy(jobFlags = it.jobFlags - k) })
            if (f.city.isNotEmpty()) add(ActiveFilter("city", StaticData.city(f.city)?.let(lang::l) ?: f.city) { it.copy(city = "") })
            if (f.sortPay) add(ActiveFilter("sortPay", lang.t("Төлем бойынша", "По оплате", "By pay")) { it.copy(sortPay = false) })
        }
        SectionId.INTERN, SectionId.GRANTS -> {
            if (f.kz) add(ActiveFilter("kz", lang.t("Қазақстан", "Казахстан", "Kazakhstan")) { it.copy(kz = false) })
            if (f.ma) add(ActiveFilter("ma", lang.t("Магистратура", "Магистратура", "Master's")) { it.copy(ma = false) })
            if (f.soon) add(ActiveFilter("soon", lang.t("Мерзімі ≥ ${Listing.MIN_DAYS} күн", "Срок ≥ ${Listing.MIN_DAYS} дн.", "Deadline ≥ ${Listing.MIN_DAYS} days")) { it.copy(soon = false) })
        }
        SectionId.EVENTS -> if (f.evCat.isNotEmpty()) add(ActiveFilter("evCat", StaticData.EVENT_CATS[f.evCat]?.let(lang::l) ?: f.evCat) { it.copy(evCat = "") })
        SectionId.COURSES -> if (f.courseMine) add(ActiveFilter("courseMine", lang.t("Мамандығыма", "Для моей профессии", "For my field")) { it.copy(courseMine = false) })
        SectionId.DEALS -> if (tab != "free" && f.dealCat.isNotEmpty()) add(ActiveFilter("dealCat", StaticData.DEAL_CATS[f.dealCat]?.let(lang::l) ?: f.dealCat) { it.copy(dealCat = "") })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SectionsScreen(nav: NavController, s: String, t: String, vm: SectionsViewModel = koinViewModel()) {
    vm.init(s, t)
    val content by vm.content.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val section by vm.section.collectAsStateWithLifecycle()
    val tabSel by vm.tab.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val applied by vm.applied.collectAsStateWithLifecycle()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var showFilters by remember { mutableStateOf(false) }
    val data = Sections.data(content, config.features)
    val tabs = Sections.liveTabs(section, data)
    val tab = NavSections.pickTab(tabs.map { it.id }, tabSel)
    val today = AlmatyDate.today()
    val items = Listing.items(content, section, tab, f, settings.spec, lang, today)
    val active = activeFilters(section, tab, f, lang)
    val sections = Sections.ALL.filter { it.id == section || NavSections.sectionShown(it.id.key, data) }
    val listed = tab != "clubs" && tab != "free"
    val link = sectionLink(section)
    var shown by remember(section, tab, f) { mutableIntStateOf(Listing.PAGE_SIZE) }

    Column(Modifier.fillMaxSize()) {
        TopBar(lt(Sections.of(section).label), onBack = { nav.popBackStack() })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sections, key = { it.id.name }) { sec ->
                Chip(lt(sec.label), sec.id == section, { vm.pick(sec.id) }, icon = iconOf(sec.icon), modifier = Modifier.testTag("sec-" + sec.id.key))
            }
        }
        if (tabs.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tabs, key = { it.id }) { tb -> Chip(lt(tb.label), tb.id == tab, { vm.tab.value = tb.id }, modifier = Modifier.testTag("tab-" + tb.id)) }
        }
        if (listed) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SField(f.q, { vm.filters.value = f.copy(q = it) }, placeholderOf(section, lang), modifier = Modifier.weight(1f).testTag("sq"),
                    trailing = { SIcon(SivaIcons.Search, tint = c.muted, size = 20.dp) })
                Spacer(Modifier.width(8.dp))
                SButton(if (active.isNotEmpty()) "${active.size}" else "", { showFilters = true }, kind = if (active.isNotEmpty()) BtnKind.Secondary else BtnKind.Ghost,
                    icon = SivaIcons.Filter, modifier = Modifier.testTag("filters"))
            }
            if (active.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(active, key = { it.key }) { a -> Chip(a.label, true, { vm.filters.value = a.clear(f) }, icon = SivaIcons.X) }
                if (active.size > 1) item { Chip(tr("Барлығын тазалау", "Сбросить все", "Clear all"), false, { vm.filters.value = f.cleared() }) }
            }
        }
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().testTag("section-list"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (err?.offline == true) item { Notice(tr("Желі жоқ: соңғы сақталған дерек көрсетілген.", "Нет сети: показаны последние сохранённые данные.", "Offline: showing the last saved data.")) }
                when {
                    tab == "clubs" -> item { PanelCard(SivaIcons.Users, tr("Университет клубтары", "Клубы университета", "University clubs"),
                        tr("Клубтың беті, жаңалықтары мен іс-шаралары, қосылу өтінімі.", "Страница клуба, новости и мероприятия, заявка на вступление.", "A club's page, news and events, and a request to join."),
                        tr("Клубтар тізімін ашу", "Открыть список клубов", "Open the club list")) { nav.navigate(Routes.CLUBS) } }
                    tab == "free" -> item { PanelCard(SivaIcons.Tag, tr("Тегін беремін", "Отдам даром", "Free to take"),
                        tr("Студенттер бір-біріне заттарды тегін береді. Хабарландыру беру сайтта.", "Студенты отдают вещи друг другу бесплатно. Объявления подаются на сайте.", "Students give things to each other for free. Listings are made on the site."),
                        tr("Сайтта ашу", "Открыть на сайте", "Open on the site")) { nav.openView("bonus?t=free", Sections.of(SectionId.DEALS).tabs[1].label.let(lang::l)) } }
                    content.source == "loading" && section != SectionId.COURSES -> item { Loading() }
                    nothingYet(section, tab, f, data) -> {
                        item { Empty(iconOfSection(section), tr("Әзірге ештеңе жоқ: жаңалары жарияланғанда осында шығады.", "Пока ничего нет: новое появится здесь, когда будет опубликовано.", "Nothing here yet: new items will appear when published.")) }
                        item { SuggestRow(nav) }
                    }
                    else -> {
                        item { Text(tr("Табылды: ${items.size}", "Найдено: ${items.size}", "Found: ${items.size}"), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.testTag("count")) }
                        if (items.isEmpty()) item {
                            val filtered = active.isNotEmpty() || f.q.isNotBlank()
                            Empty(SivaIcons.Search, noResultsText(section, f, lang), action = if (filtered) ({
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (f.q.isNotBlank()) SButton(tr("Іздеуді тазалау", "Очистить поиск", "Clear search"), { vm.filters.value = f.copy(q = "") }, kind = BtnKind.Secondary)
                                    if (active.isNotEmpty()) SButton(tr("Сүзгілерді тазалау", "Сбросить фильтры", "Clear filters"), { vm.filters.value = f.cleared() }, kind = BtnKind.Secondary)
                                    if (f.q.isNotBlank()) SButton(tr("Барлық бөлімнен іздеу", "Искать во всех разделах", "Search every section"), { nav.navigate(Routes.search(f.q.trim())) }, kind = BtnKind.Ghost)
                                }
                            }) else null)
                        }
                        items(items.take(shown), key = { it.ref }) { it2 -> SectionRow(it2, saved = it2.ref in saved, applied = it2.ref in applied, onClick = { nav.navigate(Routes.detail(it2.ref)) }) }
                        val rest = items.size - shown
                        if (rest > 0) item {
                            SButton(tr("Көбірек көрсету (${minOf(rest, Listing.PAGE_SIZE)} / $rest)", "Показать ещё (${minOf(rest, Listing.PAGE_SIZE)} из $rest)", "Show more (${minOf(rest, Listing.PAGE_SIZE)} of $rest)"),
                                { shown += Listing.PAGE_SIZE }, Modifier.fillMaxWidth().testTag("show-more"), kind = BtnKind.Ghost)
                        }
                        if (section == SectionId.COURSES) item {
                            Text(tr("Оқудың өзі тегін. Сертификат құнын курс бетінен тексеріңіз.", "Само обучение бесплатное. Стоимость сертификата уточняйте на странице курса.", "The course itself is free. Check the certificate fee on the course page."),
                                style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        if (section == SectionId.COURSES && f.courseMine && settings.spec.isEmpty()) item {
                            Text(tr("Мамандық профильде таңдалмаған.", "Специальность в профиле не выбрана.", "No field chosen in Profile."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        if (section == SectionId.JOBS || section == SectionId.INTERN || section == SectionId.GRANTS) item { SuggestRow(nav, quiet = items.isNotEmpty()) }
                    }
                }
                if (link != null) item { RowItem(link.title, sub = link.sub, icon = link.icon, tone = 0, onClick = { nav.openView(link.view, link.title) }, modifier = Modifier.testTag("link-" + link.view)) }
            }
        }
    }

    if (showFilters) ModalBottomSheet(onDismissRequest = { showFilters = false }, containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Сүзгілер", "Фильтры", "Filters") + " · " + lt(Sections.of(section).label), style = MaterialTheme.typography.titleLarge, color = c.text)
            FilterBody(section, f, content, config.features, settings.spec) { vm.filters.value = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (active.isNotEmpty()) SButton(tr("Тазалау", "Сбросить", "Reset"), { vm.filters.value = f.cleared() }, kind = BtnKind.Ghost, modifier = Modifier.weight(1f))
                SButton(tr("Көрсету", "Показать", "Show"), { showFilters = false }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun placeholderOf(id: SectionId, lang: Lang) = when (id) {
    SectionId.JOBS -> lang.t("Вакансия, қала…", "Вакансия, город…", "Vacancy, city…")
    SectionId.INTERN -> lang.t("Бағдарлама, ұйым…", "Программа, вуз…", "Programme, organisation…")
    SectionId.GRANTS -> lang.t("Грант, стипендия…", "Грант, стипендия…", "Grant, scholarship…")
    SectionId.EVENTS -> lang.t("Іс-шара, орын…", "Событие, место…", "Event, place…")
    SectionId.COURSES -> lang.t("Курс, платформа…", "Курс, платформа…", "Course, platform…")
    SectionId.DEALS -> lang.t("Серіктес, жеңілдік…", "Партнёр, скидка…", "Partner, discount…")
}

private fun iconOfSection(id: SectionId) = iconOf(Sections.of(id).icon)

/** «nothing published at all» is about the section, not about this query or these filters */
internal fun nothingYet(id: SectionId, tab: String, f: Filters, d: NavSections.SectionData): Boolean {
    if (d.loading) return false
    return when (id) {
        SectionId.JOBS -> d.jobSubtypes.isEmpty()
        SectionId.INTERN, SectionId.GRANTS -> NavSections.sectionCount(id.key, d) == 0
        SectionId.EVENTS -> tab == "all" && f.q.isBlank() && f.evCat.isEmpty() && NavSections.tabCount("events", "all", d) == 0
        SectionId.DEALS -> tab == "deals" && d.discounts == 0
        SectionId.COURSES -> false
    }
}

private fun noResultsText(id: SectionId, f: Filters, lang: Lang): String = when (id) {
    SectionId.JOBS -> lang.t("Сәйкес вакансия жоқ. Сүзгіні азайтып көріңіз.", "Подходящих вакансий нет. Попробуйте убрать фильтры.", "No matching vacancies. Try fewer filters.")
    SectionId.INTERN, SectionId.GRANTS -> if (f.q.isNotBlank()) lang.t("«${f.q.trim()}» бойынша бағдарлама табылмады.", "По запросу «${f.q.trim()}» программ не найдено.", "No programmes found for “${f.q.trim()}”.")
        else lang.t("Сүзгіге сәйкес бағдарлама жоқ.", "Под фильтры ничего не подошло.", "Nothing matches the filters.")
    SectionId.EVENTS -> lang.t("Іс-шара табылмады.", "Событий не найдено.", "No events found.")
    SectionId.COURSES -> lang.t("Курс табылмады.", "Курсы не найдены.", "No courses found.")
    SectionId.DEALS -> lang.t("Жеңілдік табылмады.", "Скидки не найдены.", "No discounts found.")
}

/** the screens that used to be entries of their own, one tap from the section they belong to (search.tsx SectionLinks) */
internal data class SectionLink(val view: String, val title: String, val sub: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
private fun sectionLink(id: SectionId): SectionLink? = when (id) {
    SectionId.GRANTS -> SectionLink("masters", tr("Шетелде магистратура", "Магистратура за рубежом", "Master's abroad"),
        tr("Стипендиялар, университеттер, мерзімдер", "Стипендии, университеты, сроки", "Scholarships, universities, deadlines"), SivaIcons.Cap)
    SectionId.INTERN -> SectionLink("grad-internships", tr("Шетелде тағылымдама", "Стажировки за рубежом", "Internships abroad"),
        tr("Бітіргеннен кейін", "После выпуска", "After graduation"), SivaIcons.Globe)
    SectionId.JOBS -> SectionLink("interview", tr("Сұхбатқа дайындық", "Подготовка к собеседованию", "Interview prep"),
        tr("Сұрақтар мен жауаптарды жаттықтыру", "Тренировка вопросов и ответов", "Practise questions and answers"), SivaIcons.Mic)
    else -> null
}

/** «Мүмкіндік білесің бе? Ұсын»: the site's form */
@Composable
private fun SuggestRow(nav: NavController, quiet: Boolean = false) {
    SButton(tr("Мүмкіндік білесің бе? Ұсын", "Знаете возможность? Предложите", "Know an opportunity? Suggest it"), { nav.openView("suggest", "") },
        Modifier.fillMaxWidth().testTag("suggest"), kind = if (quiet) BtnKind.Ghost else BtnKind.Secondary, icon = SivaIcons.Plus)
}

@Composable
private fun PanelCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, button: String, onClick: () -> Unit) {
    SCard(Modifier.fillMaxWidth().testTag("panel")) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Siva.c.muted)
        Spacer(Modifier.height(10.dp))
        SButton(button, onClick, Modifier.fillMaxWidth(), icon = icon)
    }
}

/** one row of a list: icon tile, title, the lines under it, the chips; a heart when saved */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SectionRow(item: ListItem, saved: Boolean, applied: Boolean, onClick: () -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val tone = when (item.kind) { "job" -> 2; "opp" -> 0; "event" -> 1; "deal" -> 3; else -> 4 }
    SCard(Modifier.fillMaxWidth().testTag("row-" + item.ref), onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            IconTile(iconOf(item.icon), tone)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(lang.l(item.title), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                for (line in item.lines) Text(line, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val chips = (if (applied) listOf(lang.t("Өтінім жіберілді", "Отклик отправлен", "Applied")) else emptyList()) + item.chips + listOfNotNull(item.badge?.takeIf { b -> b !in item.lines.joinToString() })
                if (chips.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        chips.forEachIndexed { i, t -> Tag(t, if (i == 0 && applied) 2 else -1) }
                    }
                }
            }
            if (saved) SIcon(SivaIcons.Heart, tint = c.heart, size = 16.dp)
            SIcon(SivaIcons.Chev, tint = c.muted, size = 18.dp)
        }
    }
}

/** the body of the filter sheet of one section (search.tsx FilterSheet) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBody(id: SectionId, f: Filters, content: Content, features: Map<String, Boolean>, spec: String, set: (Filters) -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    when (id) {
        SectionId.JOBS -> {
            Text(tr("Көрсету", "Показать", "Show"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in JOB_FLAGS.filter { it != "evening" || it in f.jobFlags || content.jobs.any { j -> "evening" in j.tags } }) {
                    val label = if (k == "today") tr("Бүгінгі", "На сегодня", "Today") else StaticData.JOB_TAGS[k]?.let(lang::l) ?: k
                    Chip(label, k in f.jobFlags, { set(f.copy(jobFlags = if (k in f.jobFlags) f.jobFlags - k else f.jobFlags + k)) }, modifier = Modifier.testTag("jf-$k"))
                }
            }
            Text(tr("Қала", "Город", "City"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Барлық қала", "Все города", "All cities"), f.city.isEmpty(), { set(f.copy(city = "")) })
                for ((cid, name) in StaticData.CITIES.filter { (k, _) -> content.jobs.any { it.city == k } }) Chip(lang.l(name), f.city == cid, { set(f.copy(city = cid)) })
            }
            Text(tr("Ретімен", "Порядок", "Order"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Жаңалары алдымен", "Сначала новые", "Newest first"), !f.sortPay, { set(f.copy(sortPay = false)) })
                Chip(tr("Сағаттық төлем бойынша", "По оплате в час", "By hourly pay"), f.sortPay, { set(f.copy(sortPay = true)) }, modifier = Modifier.testTag("sort-pay"))
            }
        }
        SectionId.EVENTS -> {
            Text(tr("Тақырып", "Тема", "Topic"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Барлығы", "Все", "All"), f.evCat.isEmpty(), { set(f.copy(evCat = "")) })
                for (k in eventTopics(features["events"] == true)) Chip(StaticData.EVENT_CATS[k]?.let(lang::l) ?: k, f.evCat == k, { set(f.copy(evCat = k)) })
            }
        }
        SectionId.COURSES -> {
            Text(tr("Курстар", "Курсы", "Courses"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Барлық курстар", "Все курсы", "All courses"), !f.courseMine, { set(f.copy(courseMine = false)) })
                Chip(tr("Мамандығыма арналған", "Для моей профессии", "For my field"), f.courseMine, { set(f.copy(courseMine = true)) }, icon = SivaIcons.Target)
            }
            if (spec.isEmpty() && f.courseMine) Text(tr("Мамандық профильде таңдалмаған.", "Специальность в профиле не выбрана.", "No field chosen in Profile."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        }
        SectionId.DEALS -> {
            Text(tr("Санат", "Категория", "Category"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Барлығы", "Все", "All"), f.dealCat.isEmpty(), { set(f.copy(dealCat = "")) })
                for ((k, name) in StaticData.DEAL_CATS.filter { (k, _) -> content.discounts.any { it.cat == k } }) Chip(lang.l(name), f.dealCat == k, { set(f.copy(dealCat = k)) })
            }
        }
        SectionId.INTERN, SectionId.GRANTS -> {
            Text(tr("Көрсету", "Показать", "Show"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Қазақстан", "Казахстан", "Kazakhstan"), f.kz, { set(f.copy(kz = !f.kz)) }, modifier = Modifier.testTag("f-kz"))
                Chip(tr("Магистратура", "Магистратура", "Master's"), f.ma, { set(f.copy(ma = !f.ma)) }, modifier = Modifier.testTag("f-ma"))
                Chip(tr("Мерзімі ≥ ${Listing.MIN_DAYS} күн", "Срок ≥ ${Listing.MIN_DAYS} дн.", "Deadline ≥ ${Listing.MIN_DAYS} days"), f.soon, { set(f.copy(soon = !f.soon)) }, modifier = Modifier.testTag("f-soon"))
            }
            Text(tr("Түрін (грант, айырбас, мобильдік) жоғарыдағы қойындылардан таңдаңыз.", "Тип (грант, обмен, мобильность) выберите во вкладках вверху.", "Pick the kind (grant, exchange, mobility) in the tabs above."),
                color = c.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = c.onPrimary, uncheckedTrackColor = c.surface2, uncheckedBorderColor = c.lineStrong, uncheckedThumbColor = c.muted))
    }
}
