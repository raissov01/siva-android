package kz.siva.app.feature.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/**
 * «Ресми сабақ кестесі» (feature flag `katu_timetable`): the university's official timetable of the followed group,
 * read from the server DB through GET /api/groups/mine. Port of components/views/official-tt.tsx.
 * [onOpenWeb] opens a site path (used by the «unavailable» state); [onSignIn] is shown to guests (null = no button).
 */
@Composable
fun OfficialTimetableScreen(onBack: () -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: (() -> Unit)? = null, vm: OfficialTimetableViewModel = koinViewModel()) {
    val ms by vm.mine.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    OfficialTimetableContent(ms, ui, vm, onBack, { onOpenWeb("/timetable") }, onSignIn)
}

@Composable
internal fun OfficialTimetableContent(ms: MineState, ui: OfficialUi, vm: OfficialTimetableViewModel, onBack: () -> Unit, onWeb: () -> Unit, onSignIn: (() -> Unit)?) {
    val mine = ms.mine
    val title = tr("Ресми сабақ кестесі", "Официальное расписание", "Official timetable")
    Column(Modifier.fillMaxSize().testTag("official-tt")) {
        TopBar(title, onBack = onBack) {
            IconButton(onClick = vm::reload, enabled = !ms.loading) { SIcon(SivaIcons.Sync, contentDescription = tr("Жаңарту", "Обновить", "Refresh")) }
        }
        when {
            !ms.loaded && mine == null -> Loading()
            ms.signedOut -> Column(Modifier.padding16()) {
                SignInNeeded(tr("Алдымен топты таңда: сонда университеттің ресми кестесі «Бүгін» мен күнтізбеде шығады. Топты таңдау үшін аккаунтқа кіру керек.",
                    "Сначала выбери группу: тогда официальное расписание университета появится в «Сегодня» и в календаре. Для выбора группы нужен вход в аккаунт.",
                    "Pick your group first: the university's official timetable then shows in «Today» and the calendar. Picking a group needs an account."), onSignIn)
            }
            mine == null -> Column(Modifier.padding16()) {
                Unavailable(tr("Ресми кесте қазір қолжетімсіз", "Официальное расписание сейчас недоступно", "The official timetable is unavailable right now"),
                    tr("Кестені жүктей алмадық. Бұл кестенің жоғалғанын білдірмейді: қайта жүктеп көріңіз.",
                        "Не удалось загрузить расписание. Это не значит, что оно пропало: попробуйте загрузить снова.",
                        "We could not load the timetable. It has not gone away: try again.") + (ms.error?.message?.let { "\n$it" } ?: ""),
                    vm::reload, onWeb)
            }
            else -> {
                val official = mine.official
                if (official == null || ui.picking) OfficialPicker(mine, ms, ui, vm) else OfficialBody(mine, official, ms, ui, vm)
            }
        }
    }
}

private fun Modifier.padding16() = this.fillMaxWidth().padding(16.dp)

@Composable
private fun OfficialBody(mine: Mine, o: Official, ms: MineState, ui: OfficialUi, vm: OfficialTimetableViewModel) {
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    val today = AlmatyDate.today()
    val entries = remember(mine) { TtLogic.officialEntries(mine) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ms.stale) item { CopyNote(ms.savedAt, ms.error?.offline == true) }
        ui.error?.let { e -> item { Notice(e, danger = true) } }
        item {
            SCard(Modifier.fillMaxWidth()) {
                Text(TtLogic.officialName(o.code) { langLabel(it, lang) }, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.testTag("official-code"))
                val meta = listOf(o.programme, if (o.course != null) lang.t("${o.course}-курс", "${o.course} курс", "Year ${o.course}") else "", o.institute).filter { it.isNotBlank() }
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Text(officialStamp(o, lang) + (if (o.auto) " · " + tr("Platonus тобыңыз бойынша", "по вашей группе в Platonus", "from your Platonus group") else ""),
                    style = MaterialTheme.typography.labelSmall, color = c.muted)
                if (o.sourceUrl.startsWith("https://")) {
                    Text(tr("Дереккөз: kazatu.edu.kz", "Источник: kazatu.edu.kz", "Source: kazatu.edu.kz"), style = MaterialTheme.typography.labelLarge, color = c.primary,
                        modifier = Modifier.padding(top = 6.dp).clickableLink { platform.openUrl(o.sourceUrl) })
                }
                if (!o.active) {
                    val past = o.validTo != null && o.validTo < (mine.today.ifBlank { today.toString() })
                    Text(
                        if (past) lang.t("Бұл кесте ${TtLogic.ddmm(o.validTo)} дейін болатын; университет жаңасын әлі жарияламады.",
                            "Это расписание действовало до ${TtLogic.ddmm(o.validTo)}; университет ещё не опубликовал новое.",
                            "This timetable ran until ${TtLogic.ddmm(o.validTo)}; the university has not published a new one yet.")
                        else lang.t("Бұл кесте ${TtLogic.ddmm(o.validFrom)} бастап басталады.", "Это расписание начнётся с ${TtLogic.ddmm(o.validFrom)}.",
                            "This timetable starts on ${TtLogic.ddmm(o.validFrom)}."),
                        style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp).testTag("official-inactive"))
                }
                if (o.stale) Text(tr("Университеттің соңғы файлында бұл топ табылмады — кесте бұрынғыдай қалды.", "В последнем файле университета этой группы нет — расписание осталось прежним.",
                    "This group is not in the university's latest file: the timetable stays as it was."), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Кесте өзгерсе, хабарла", "Сообщать об изменениях расписания", "Tell me when the timetable changes"), style = MaterialTheme.typography.titleSmall, color = c.text)
                        Text(tr("Университет файлды жаңартқанда, тек осы топтың өзгерісі туралы", "Когда университет обновит файл — только об изменениях этой группы",
                            "When the university updates its file: only changes to this group"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                    Switch(checked = ui.notifyOverride ?: o.notify, onCheckedChange = vm::setNotify, enabled = !ui.busy, modifier = Modifier.testTag("official-notify"))
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SButton(tr("Басқа топ", "Другая группа", "Another group"), vm::openPicker, Modifier.weight(1f), kind = BtnKind.Ghost, icon = SivaIcons.Users)
                    SButton(tr("Көрсетпеу", "Не показывать", "Hide"), vm::hide, Modifier.weight(1f), kind = BtnKind.Ghost, enabled = !ui.busy)
                }
            }
        }
        o.subgroup?.let { info -> item { SubgroupChooser(info, ui.busy, vm) } }
        item { SectionHead(tr("Апта кестесі", "Расписание недели", "Week")) }
        if (entries.isEmpty()) item {
            Empty(SivaIcons.Timetable, if (o.active) tr("Бұл топтың сабағы кестеде жоқ.", "У этой группы нет пар в расписании.", "This group has no classes in the timetable.")
                else tr("Қазір сабақ көрсетілмейді.", "Сейчас пары не показываются.", "No classes are shown right now."))
        } else item { WeekView(entries, emptyList(), null, today) }
    }
}

/** «Сіз қай кіші топтасыз?»: the student's subgroup for the whole group (А / Б / білмеймін) and, folded away, one subject at a time */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubgroupChooser(info: SubgroupInfo, busy: Boolean, vm: OfficialTimetableViewModel) {
    val c = Siva.c
    var open by remember(info) { mutableStateOf(info.choice.subjects.isNotEmpty()) } // initial state only
    val all = info.choice.all
    SCard(Modifier.fillMaxWidth().testTag("subgroup-chooser")) {
        Text(tr("Сіз қай кіші топтасыз?", "В какой вы подгруппе?", "Which subgroup are you in?"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(tr("Зертханалық сабақтар А және Б топқа бөлінген: таңдағаныңыздың сабағы ғана көрінеді.", "Лабораторные занятия делятся на подгруппы А и Б: останутся только занятия вашей.",
            "Lab classes are split into subgroups А and Б: only your subgroup's classes stay."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (sub in info.options) Chip(TtLogic.subgroupLabel(sub), all == sub, { if (!busy) vm.setSubgroup("", sub) })
            Chip(tr("Білмеймін", "Не знаю", "Not sure"), all.isEmpty(), { if (!busy) vm.setSubgroup("", "") })
        }
        if (all.isEmpty()) {
            val opts = info.options.joinToString("/") { TtLogic.subgroupLabel(it) }
            Text(tr("Таңдалмаған: екі топтың сабағы да көрінеді, «$opts» белгісімен. Топты таңдасаңыз, артық сабақтар жасырылады.",
                "Не выбрано: показываем занятия обеих подгрупп с пометкой «$opts». Выберите подгруппу — лишнее скроется.",
                "Not chosen: classes of both subgroups show, tagged «$opts». Choose a subgroup and the rest is hidden."),
                style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 8.dp))
        }
        if (info.subjects.isNotEmpty()) {
            Text((if (open) "− " else "+ ") + tr("Пәндер бойынша таңдау", "Выбор по предметам", "Choose per subject"), style = MaterialTheme.typography.labelLarge, color = c.primary,
                modifier = Modifier.padding(top = 8.dp).clickableLink { open = !open })
            if (open) for (sj in info.subjects) {
                val own = info.choice.subjects[sj.key].orEmpty()
                val eff = TtLogic.pickedSubgroup(info, sj.key)
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(sj.name, style = MaterialTheme.typography.titleSmall, color = c.text)
                    Text(if (own.isNotEmpty()) tr("Осы пән үшін бөлек таңдау", "Отдельный выбор для предмета", "Chosen for this subject only")
                        else if (eff.isNotEmpty()) tr("Жалпы таңдау бойынша", "По общему выбору", "From the general choice") else tr("Таңдалмаған", "Не выбрано", "Not chosen"),
                        style = MaterialTheme.typography.bodySmall, color = c.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (sub in sj.subs) Chip(TtLogic.subgroupLabel(sub), own == sub, { if (!busy) vm.setSubgroup(sj.key, sub) })
                        Chip(tr("Жалпы", "Общий", "General"), own.isEmpty(), { if (!busy) vm.setSubgroup(sj.key, "") })
                    }
                }
            }
        }
    }
}

/** institute -> course -> group, or a search; a Platonus code with several official groups (subgroups) offers just those first */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfficialPicker(mine: Mine, ms: MineState, ui: OfficialUi, vm: OfficialTimetableViewModel) {
    val c = Siva.c
    val lang = LocalLang.current
    var query by remember { mutableStateOf("") }
    var inst by remember { mutableStateOf<String?>(null) }
    var course by remember { mutableStateOf<Int?>(null) }
    var courseSet by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().testTag("official-picker"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(tr("Тобыңызды таңдаңыз — университеттің ресми кестесі «Бүгін» мен күнтізбеде көрінеді.", "Выберите свою группу — официальное расписание университета появится в «Сегодня» и в календаре.",
                "Choose your group: the university's official timetable then shows in «Today» and the calendar."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
        }
        ui.error?.let { e -> item { Notice(e, danger = true) } }
        if (mine.official != null) item { SButton(tr("Болдырмау", "Отмена", "Cancel"), vm::closePicker, kind = BtnKind.Ghost) }
        when (val cat = ui.catalog) {
            CatalogState.Idle, CatalogState.Loading -> item { Loading() }
            is CatalogState.Failed -> item {
                Unavailable(tr("Топ тізімі жүктелмеді", "Список групп не загрузился", "The group list did not load"), cat.message, { vm.loadCatalog(force = true) })
            }
            is CatalogState.Ready -> {
                val list = cat.groups
                if (list.isEmpty()) item {
                    Empty(SivaIcons.Timetable, tr("Ресми кестелер әлі жүктелмеген.", "Официальные расписания ещё не загружены.", "Official timetables are not loaded yet."))
                }
                val matches = TtLogic.catalogMatches(list, mine.officialMatch)
                if (matches.isNotEmpty()) {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (g in matches) SButton(TtLogic.officialName(g.code) { langLabel(it, lang) }, { vm.pick(g) }, kind = BtnKind.Secondary, enabled = !ui.busy)
                        }
                    }
                }
                item { SField(query, { query = it }, tr("Топ коды не атауы", "Код или название группы", "Group code or name"), placeholder = "06-057-26-01") }
                if (query.isNotBlank()) {
                    val found = TtLogic.catalogSearch(list, query).take(40)
                    if (found.isEmpty()) item { Text(tr("Ештеңе табылмады.", "Ничего не найдено.", "Nothing found."), style = MaterialTheme.typography.bodyMedium, color = c.muted) }
                    items40(found, ui.busy, lang) { vm.pick(it) }
                } else {
                    val tree = TtLogic.catalogTree(list)
                    val curInst = tree.firstOrNull { it.institute == inst }
                    if (curInst == null) {
                        item { SectionHead(tr("Институт", "Институт", "Institute")) }
                        for (t in tree) item(key = "i:" + t.institute) { RowItem(t.institute, sub = tr("${t.courses.sumOf { it.groups.size }} топ", "групп: ${t.courses.sumOf { it.groups.size }}", "${t.courses.sumOf { it.groups.size }} groups"),
                            icon = SivaIcons.Building, onClick = { inst = t.institute; course = null; courseSet = false }) }
                    } else {
                        item { RowItem(curInst.institute, icon = SivaIcons.Building, trailing = { SIcon(SivaIcons.X, tint = c.muted, size = 18.dp) }, onClick = { inst = null; course = null; courseSet = false }) }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (cn in curInst.courses) Chip(
                                    if (cn.course != null) lang.t("${cn.course}-курс", "${cn.course} курс", "Year ${cn.course}") else tr("Курсы белгісіз", "Курс не указан", "Year unknown"),
                                    courseSet && course == cn.course, { course = cn.course; courseSet = true })
                            }
                        }
                        val groups = if (courseSet) curInst.courses.firstOrNull { it.course == course }?.groups.orEmpty() else emptyList()
                        items40(groups, ui.busy, lang) { vm.pick(it) }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.items40(list: List<CatalogGroup>, busy: Boolean, lang: Lang, pick: (CatalogGroup) -> Unit) {
    for (g in list) item(key = "g:" + g.groupId) {
        RowItem(TtLogic.officialName(g.code) { langLabel(it, lang) }, sub = g.programme.ifBlank { null },
            icon = SivaIcons.Users, tone = 2, onClick = { if (!busy) pick(g) })
    }
}
