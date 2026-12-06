package kz.siva.app.ui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.ClassEntry
import kz.siva.app.data.LocalRepository
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.Timetable
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.HmField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

class TimetableViewModel(private val local: LocalRepository) : ViewModel() {
    val list = local.timetable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** null = saved; else the reason (name / time / full) */
    fun save(id: String?, name: String, wd: Int, t: String, end: String, room: String, kind: String): String? {
        if (id == null && list.value.size >= Timetable.MAX_ENTRIES) return "full"
        return when (val r = Timetable.make(id ?: LocalRepository.newId(), name, wd, t, end, room, kind)) {
            is Timetable.Made.Ok -> { viewModelScope.launch { local.putClass(r.entry) }; null }
            Timetable.Made.BadName -> "name"
            Timetable.Made.BadTime -> "time"
        }
    }

    fun delete(id: String) = viewModelScope.launch { local.deleteClass(id) }
}

/** "0930" → "09:30" while typing */
fun hmInput(raw: String): String {
    val d = raw.filter { it.isDigit() }.take(4)
    return if (d.length <= 2) d else d.substring(0, 2) + ":" + d.substring(2)
}

/**
 * The personal (device-only) week. As on the site's /timetable page (OfficialCard + GroupCard above the week), the
 * university's official timetable ([officialOn] = flag `katu_timetable`) and the group timetable ([groupOn] = flag
 * `groups` and signed in) are reached from the top of this screen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimetableScreen(nav: NavController, vm: TimetableViewModel = koinViewModel(), officialOn: Boolean = false, groupOn: Boolean = false) {
    val list by vm.list.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var day by remember { mutableIntStateOf(AlmatyDate.weekdayMon(AlmatyDate.today())) }
    var editing by remember { mutableStateOf<ClassEntry?>(null) }
    var adding by remember { mutableStateOf(false) }
    val week = AlmatyDate.WEEK_SHORT.getValue(lang)
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сабақ кестесі", "Расписание", "Timetable"), onBack = { nav.popBackStack() }) {
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("tt-add")) { SIcon(SivaIcons.Plus, contentDescription = tr("Сабақ қосу", "Добавить пару", "Add class")) }
        }
        if (officialOn || groupOn) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (officialOn) RowItem(tr("Ресми сабақ кестесі", "Официальное расписание", "Official timetable"), Modifier.testTag("tt-official"),
                sub = tr("Университеттің кестесі, топ бойынша", "Расписание университета по группе", "The university's timetable, by group"),
                icon = SivaIcons.Timetable, tone = 2, onClick = { nav.navigate(Routes.OFFICIAL_TT) })
            if (groupOn) RowItem(tr("Топ кестесі", "Расписание группы", "Group timetable"), Modifier.testTag("tt-group"),
                sub = tr("Староста кестені бір рет енгізеді — бүкіл топ көреді", "Староста вносит расписание один раз — его видит вся группа", "The group head enters it once — the whole group sees it"),
                icon = SivaIcons.Users, tone = 0, onClick = { nav.navigate(Routes.GROUP) })
        }
        LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items((0..6).toList()) { i ->
                val n = list.count { it.wd == i }
                Chip(week[i] + if (n > 0) " · $n" else "", day == i, { day = i })
            }
        }
        val todays = Timetable.on(list, day)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(AlmatyDate.WEEK_LONG.getValue(lang)[day], style = MaterialTheme.typography.titleLarge, color = c.text) }
            if (todays.isEmpty()) item {
                Empty(SivaIcons.Timetable, tr("Бұл күні сабақ жоқ.", "В этот день пар нет.", "No classes on this day."),
                    action = { SButton(tr("Сабақ қосу", "Добавить пару", "Add class"), { adding = true }, icon = SivaIcons.Plus, kind = BtnKind.Secondary) })
            }
            items(todays, key = { it.id }) { e ->
                RowItem(e.name, sub = "${e.t}–${e.end}" + listOf(e.kind, if (e.room.isNotBlank()) tr("ауд.", "ауд.", "room") + " " + e.room else "").filter { it.isNotBlank() }.joinToString(", ", prefix = " · "),
                    icon = SivaIcons.Book, tone = 0, onClick = { editing = e })
            }
            item { Text(tr("Кесте тек осы құрылғыда сақталады.", "Расписание хранится только на этом устройстве.", "The timetable is stored only on this device."), style = MaterialTheme.typography.bodySmall, color = c.muted) }
        }
    }
    if (adding || editing != null) {
        val e = editing
        ModalBottomSheet(onDismissRequest = { adding = false; editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            ClassForm(e, if (e == null) day else e.wd, onSave = { name, wd, t, end, room, kind -> vm.save(e?.id, name, wd, t, end, room, kind).also { if (it == null) { adding = false; editing = null; day = wd } } },
                onDelete = e?.let { { vm.delete(it.id); editing = null } })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassForm(e: ClassEntry?, wd0: Int, onSave: (String, Int, String, String, String, String) -> String?, onDelete: (() -> Unit)?) {
    val lang = LocalLang.current
    val c = Siva.c
    var name by remember { mutableStateOf(e?.name ?: "") }
    var wd by remember { mutableIntStateOf(wd0) }
    var t by remember { mutableStateOf(e?.t ?: "") }
    var end by remember { mutableStateOf(e?.end ?: "") }
    var room by remember { mutableStateOf(e?.room ?: "") }
    var kind by remember { mutableStateOf(e?.kind ?: "") }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (e == null) tr("Жаңа сабақ", "Новая пара", "New class") else tr("Сабақты өзгерту", "Изменить пару", "Edit class"), style = MaterialTheme.typography.titleLarge, color = c.text)
        SField(name, { name = it; err = null }, tr("Пән атауы", "Название предмета", "Subject"), error = if (err == "name") tr("Атауын жазыңыз", "Укажите название", "Enter a name") else null, modifier = Modifier.testTag("tt-name"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AlmatyDate.WEEK_SHORT.getValue(lang).forEachIndexed { i, w -> Chip(w, wd == i, { wd = i }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HmField(t, { t = it; err = null }, tr("Басталуы", "Начало", "Start"), placeholder = "08:30", modifier = Modifier.weight(1f).testTag("tt-start"),
                error = if (err == "time") tr("СС:ММ", "ЧЧ:ММ", "HH:MM") else null)
            HmField(end, { end = it; err = null }, tr("Аяқталуы", "Конец", "End"), placeholder = "09:20", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SField(room, { room = it }, tr("Аудитория", "Аудитория", "Room"), modifier = Modifier.weight(1f))
            SField(kind, { kind = it }, tr("Түрі", "Тип", "Type"), placeholder = tr("дәріс", "лекция", "lecture"), modifier = Modifier.weight(1f))
        }
        if (err == "time") Text(tr("Уақыт дұрыс емес: басталуы СС:ММ, аяқталуы одан кейін.", "Неверное время: начало ЧЧ:ММ, конец позже начала.", "Bad time: start HH:MM, end after start."), color = c.danger, style = MaterialTheme.typography.bodySmall)
        if (err == "full") Text(tr("Кестеде ${Timetable.MAX_ENTRIES} сабақтан көп болмайды.", "В расписании не больше ${Timetable.MAX_ENTRIES} пар.", "At most ${Timetable.MAX_ENTRIES} classes."), color = c.danger, style = MaterialTheme.typography.bodySmall)
        SButton(tr("Сақтау", "Сохранить", "Save"), { err = onSave(name, wd, t, end, room, kind) }, Modifier.fillMaxWidth().testTag("tt-save"))
        if (onDelete != null) SButton(tr("Өшіру", "Удалить", "Delete"), onDelete, Modifier.fillMaxWidth(), kind = BtnKind.Danger, icon = SivaIcons.Trash)
        Spacer(Modifier.height(16.dp))
    }
}
