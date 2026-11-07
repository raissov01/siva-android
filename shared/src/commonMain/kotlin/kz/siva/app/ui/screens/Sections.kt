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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.Filters
import kz.siva.app.logic.Listing
import kz.siva.app.logic.SectionId
import kz.siva.app.logic.Sections
import kz.siva.app.logic.StaticData
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

class SectionsViewModel(
    private val contentRepo: ContentRepository,
    local: LocalRepository,
    val settings: Prefs,
) : ViewModel() {
    val content = contentRepo.content
    val refreshing = contentRepo.refreshing
    val error = contentRepo.error
    val saved = local.saved.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val section = MutableStateFlow(SectionId.JOBS)
    val tab = MutableStateFlow("")
    val filters = MutableStateFlow(Filters())
    private var initialised = false

    fun init(s: String, t: String) {
        if (initialised) return
        initialised = true
        SectionId.entries.firstOrNull { it.name.equals(s, true) }?.let { section.value = it }
        tab.value = t
    }

    fun pick(id: SectionId) { section.value = id; tab.value = "" }
    fun refresh() { viewModelScope.launch { contentRepo.refresh() } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SectionsScreen(nav: NavController, s: String, t: String, vm: SectionsViewModel = koinViewModel()) {
    vm.init(s, t)
    val content by vm.content.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val section by vm.section.collectAsStateWithLifecycle()
    val tabSel by vm.tab.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val settings by vm.settings.state.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var showFilters by remember { mutableStateOf(false) }
    val tabs = Sections.visibleTabs(section, content)
    val tab = tabs.firstOrNull { it.id == tabSel }?.id ?: tabs.firstOrNull()?.id ?: ""
    val today = AlmatyDate.today()
    val items = Listing.items(content, section, tab, f, settings.spec, lang, today)

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Text(tr("Бөлімдер", "Разделы", "Sections"), style = MaterialTheme.typography.headlineSmall, color = c.text)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Sections.ALL, key = { it.id.name }) { sec ->
                Chip(lt(sec.label), sec.id == section, { vm.pick(sec.id) }, icon = iconOf(sec.icon), modifier = Modifier.testTag("sec-" + sec.id.name.lowercase()))
            }
        }
        if (tabs.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tabs, key = { it.id }) { tb -> Chip(lt(tb.label), tb.id == tab, { vm.tab.value = tb.id }) }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SField(f.q, { vm.filters.value = f.copy(q = it) }, tr("Іздеу", "Поиск", "Search"), modifier = Modifier.weight(1f),
                trailing = { SIcon(SivaIcons.Search, tint = c.muted, size = 20.dp) })
            Spacer(Modifier.width(8.dp))
            SButton(if (f.active > 0) "${f.active}" else "", { showFilters = true }, kind = if (f.active > 0) BtnKind.Secondary else BtnKind.Ghost,
                icon = SivaIcons.Filter, modifier = Modifier.testTag("filters"))
        }
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = vm::refresh, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (err?.offline == true) item { Notice(tr("Желі жоқ: соңғы сақталған дерек көрсетілген.", "Нет сети: показаны последние сохранённые данные.", "Offline: showing the last saved data.")) }
                if (content.source == "loading" && section != SectionId.COURSES) item { Loading() }
                else if (items.isEmpty()) item {
                    Empty(SivaIcons.Search, if (f.active > 0 || f.q.isNotBlank()) tr("Сүзгіге сәйкес ештеңе жоқ.", "По фильтрам ничего нет.", "Nothing matches the filters.")
                        else tr("Бұл бөлімде әзірге ештеңе жоқ. Кейінірек қараңыз.", "В этом разделе пока ничего нет. Загляните позже.", "Nothing here yet. Check back later."),
                        action = if (f.active > 0 || f.q.isNotBlank()) ({ SButton(tr("Сүзгіні тазалау", "Сбросить фильтры", "Clear filters"), { vm.filters.value = Filters() }, kind = BtnKind.Secondary) }) else null)
                }
                items(items, key = { it.ref }) { it2 -> ItemRow(it2, onClick = { nav.navigate(Routes.detail(it2.ref)) }, saved = it2.ref in saved) }
            }
        }
    }

    if (showFilters) ModalBottomSheet(onDismissRequest = { showFilters = false }, containerColor = c.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Сүзгілер", "Фильтры", "Filters"), style = MaterialTheme.typography.titleLarge, color = c.text)
            if (section == SectionId.JOBS) Toggle(tr("Тәжірибесіз", "Без опыта", "No experience"), f.noExp) { vm.filters.value = f.copy(noExp = it) }
            if (section == SectionId.INTERN) Toggle(tr("Толық қаржыландырылған", "Полностью оплачено", "Fully funded"), f.funded) { vm.filters.value = f.copy(funded = it) }
            Toggle(tr("Менің мамандығыма", "По моей специальности", "My field only"), f.mySpec) { vm.filters.value = f.copy(mySpec = it) }
            if (settings.spec.isEmpty() && f.mySpec) Text(tr("Мамандық профильде таңдалмаған.", "Специальность в профиле не выбрана.", "No field chosen in Profile."), color = c.muted, style = MaterialTheme.typography.bodySmall)
            Text(tr("Қала", "Город", "City"), style = MaterialTheme.typography.titleMedium, color = c.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Кез келген", "Любой", "Any"), f.city.isEmpty(), { vm.filters.value = f.copy(city = "") })
                for ((id, name) in StaticData.CITIES.take(8) + StaticData.CITIES.filter { it.first == "remote" }) Chip(lt(name), f.city == id, { vm.filters.value = f.copy(city = id) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SButton(tr("Тазалау", "Сбросить", "Reset"), { vm.filters.value = Filters(q = f.q) }, kind = BtnKind.Ghost, modifier = Modifier.weight(1f))
                SButton(tr("Көрсету", "Показать", "Show"), { showFilters = false }, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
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
