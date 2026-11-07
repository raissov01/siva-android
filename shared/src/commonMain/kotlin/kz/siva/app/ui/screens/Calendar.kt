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
import kz.siva.app.platform.nowMs
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.ClassEntry
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.OwnItem
import kz.siva.app.data.Pin
import kz.siva.app.logic.Agenda
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import kz.siva.app.ui.theme.SivaColors

data class CalData(val classes: List<ClassEntry> = emptyList(), val own: List<OwnItem> = emptyList(), val pins: List<Pin> = emptyList())

class CalendarViewModel(private val local: LocalRepository) : ViewModel() {
    val data = combine(local.timetable, local.own, local.pins) { a, b, c -> CalData(a, b, c) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalData())

    fun put(o: OwnItem) = viewModelScope.launch { local.putOwn(o) }
    fun delete(id: String) = viewModelScope.launch { local.deleteOwn(id) }
    fun done(id: String, on: Boolean) = viewModelScope.launch { local.setOwnDone(id, on) }
    fun unpin(ref: String) = viewModelScope.launch { local.unpin(ref) }
}

fun kindColor(c: SivaColors, k: Agenda.Kind, color: Int = 0): Color = when (k) {
    Agenda.Kind.CLASS -> c.calClass; Agenda.Kind.OPP -> c.calOpp; Agenda.Kind.JOB -> c.calJob; Agenda.Kind.EVENT -> c.calEvent
    Agenda.Kind.OWN -> c.calOwn; Agenda.Kind.OWN_EVENT -> c.cat[(color - 1).coerceAtLeast(0) % 5]
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(nav: NavController, vm: CalendarViewModel = koinViewModel()) {
    val d by vm.data.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val today = AlmatyDate.today()
    var sel by remember { mutableStateOf(today) }
    var month by remember { mutableStateOf(today.withDayOfMonth(1)) }
    var weekMode by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<OwnItem?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Күнтізбе", "Календарь", "Calendar"), style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.weight(1f))
            IconButton(onClick = { nav.navigate(Routes.TIMETABLE) }) { SIcon(SivaIcons.Timetable, tint = c.muted, contentDescription = tr("Сабақ кестесі", "Расписание", "Timetable")) }
            IconButton(onClick = { adding = true }, modifier = Modifier.testTag("cal-add")) { SIcon(SivaIcons.Plus, contentDescription = tr("Қосу", "Добавить", "Add")) }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Ай", "Месяц", "Month"), !weekMode, { weekMode = false })
            Chip(tr("Апта", "Неделя", "Week"), weekMode, { weekMode = true })
            Spacer(Modifier.weight(1f))
            if (sel != today) Chip(tr("Бүгін", "Сегодня", "Today"), false, { sel = today; month = today.withDayOfMonth(1) })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!weekMode) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { month = month.minusMonths(1) }) { SIcon(SivaIcons.Back, contentDescription = tr("Алдыңғы ай", "Предыдущий месяц", "Previous month")) }
                        Text(AlmatyDate.MONTHS.getValue(lang)[month.monthValue - 1] + " " + month.year, style = MaterialTheme.typography.titleLarge, color = c.text,
                            modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                        IconButton(onClick = { month = month.plusMonths(1) }) { SIcon(SivaIcons.Chev, contentDescription = tr("Келесі ай", "Следующий месяц", "Next month")) }
                    }
                }
                item { MonthGrid(month, sel, today, d, lang) { sel = it } }
                item { Legend(lang) }
                item { DayHeader(sel, today, lang) }
                dayItems(this, sel, d, lang, onOpen = { e -> openEntry(e, d, nav) { editing = it } }, onDone = { id, on -> vm.done(id, on) })
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { sel = sel.minusWeeks(1) }) { SIcon(SivaIcons.Back, contentDescription = tr("Алдыңғы апта", "Предыдущая неделя", "Previous week")) }
                        val w = AlmatyDate.weekOf(sel)
                        Text(AlmatyDate.fDate(w.first(), lang, today) + " – " + AlmatyDate.fDate(w.last(), lang, today), style = MaterialTheme.typography.titleMedium,
                            color = c.text, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                        IconButton(onClick = { sel = sel.plusWeeks(1) }) { SIcon(SivaIcons.Chev, contentDescription = tr("Келесі апта", "Следующая неделя", "Next week")) }
                    }
                }
                for (day in AlmatyDate.weekOf(sel)) {
                    item(key = "h$day") { DayHeader(day, today, lang) }
                    dayItems(this, day, d, lang, compact = true, onOpen = { e -> openEntry(e, d, nav) { editing = it } }, onDone = { id, on -> vm.done(id, on) })
                }
            }
            val todos = d.own.filter { it.date.isEmpty() }
            if (todos.isNotEmpty()) {
                item { Text(tr("Тапсырмалар", "Задачи", "To-dos"), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(top = 8.dp)) }
                items(todos, key = { "todo" + it.id }) { o -> EntryRow(Agenda.ofOwn(o), lang, onClick = { editing = o }, onDone = { on -> vm.done(o.id, on) }) }
            }
        }
    }
    if (adding || editing != null) {
        val e = editing
        ModalBottomSheet(onDismissRequest = { adding = false; editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            OwnForm(e, sel, onSave = { vm.put(it); adding = false; editing = null }, onDelete = e?.let { { vm.delete(it.id); editing = null } })
        }
    }
}

private fun openEntry(e: Agenda.Entry, d: CalData, nav: NavController, edit: (OwnItem) -> Unit) {
    when {
        e.ref != null -> nav.navigate(Routes.detail(e.ref))
        e.id.startsWith("own:") -> d.own.firstOrNull { "own:" + it.id == e.id }?.let(edit)
        e.kind == Agenda.Kind.CLASS -> nav.navigate(Routes.TIMETABLE)
    }
}

private fun dayItems(scope: androidx.compose.foundation.lazy.LazyListScope, day: LocalDate, d: CalData, lang: Lang, compact: Boolean = false,
                     onOpen: (Agenda.Entry) -> Unit, onDone: (String, Boolean) -> Unit) {
    val list = Agenda.onDay(day, d.classes, d.own, d.pins)
    if (list.isEmpty()) {
        if (!compact) scope.item(key = "empty$day") {
            Empty(SivaIcons.Calendar, lang.t("Бұл күні ештеңе жоқ.", "В этот день ничего нет.", "Nothing on this day."))
        }
        return
    }
    scope.items(list, key = { it.id + day }) { e ->
        EntryRow(e, lang, onClick = { onOpen(e) }, onDone = if (e.id.startsWith("own:")) ({ on: Boolean -> onDone(e.id.removePrefix("own:"), on) }) else null)
    }
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, lang: Lang) {
    val rel = when (AlmatyDate.daysBetween(today, day)) { 0L -> lang.t("Бүгін", "Сегодня", "Today") + ", "; 1L -> lang.t("Ертең", "Завтра", "Tomorrow") + ", "; else -> "" }
    Text(rel + AlmatyDate.WEEK_LONG.getValue(lang)[AlmatyDate.weekdayMon(day)] + ", " + AlmatyDate.fDate(day, lang, today),
        style = MaterialTheme.typography.titleMedium, color = Siva.c.text, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun EntryRow(e: Agenda.Entry, lang: Lang, onClick: () -> Unit, onDone: ((Boolean) -> Unit)?) {
    val c = Siva.c
    val k = kindColor(c, e.kind, e.color)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.r)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(Radii.r))
            .clickable(role = Role.Button, onClick = onClick).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (e.prio == "high") 6.dp else 3.dp).height(56.dp).background(k))
        if (onDone != null) Checkbox(e.done, onDone, colors = CheckboxDefaults.colors(checkedColor = c.primary, uncheckedColor = c.lineStrong))
        else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(e.title(lang), style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (e.prio == "high") FontWeight.Bold else FontWeight.SemiBold,
                textDecoration = if (e.done) TextDecoration.LineThrough else null), color = if (e.done || e.prio == "low") c.muted else c.text, maxLines = 2)
            Text(listOf(if (e.time.isNotBlank()) e.time + (if (e.end.isNotBlank()) "–" + e.end else "") else lang.t("Күні бойы", "Весь день", "All day").takeIf { e.date.isNotEmpty() } ?: "",
                e.kindLabel(lang), e.place).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        SIcon(iconOf(e.icon), tint = k, size = 18.dp)
    }
}

@Composable
private fun MonthGrid(month: LocalDate, sel: LocalDate, today: LocalDate, d: CalData, lang: Lang, onPick: (LocalDate) -> Unit) {
    val c = Siva.c
    val weeks = AlmatyDate.monthGrid(month.year, month.monthValue)
    val dots = Agenda.dots(weeks.flatten(), d.own, d.pins)
    val classDays = d.classes.map { it.wd }.toSet()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.r)).border(1.dp, c.line, RoundedCornerShape(Radii.r)).padding(6.dp)) {
        Row { AlmatyDate.WEEK_SHORT.getValue(lang).forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = c.muted) } }
        for (w in weeks) Row {
            for (day in w) {
                val inMonth = day.monthValue == month.monthValue
                val isSel = day == sel; val isToday = day == today
                Column(
                    Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(Radii.sm))
                        .background(if (isSel) c.primary else if (isToday) c.primarySoft else Color.Transparent)
                        .clickable(role = Role.Button) { onPick(day) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(day.dom.toString(), style = MaterialTheme.typography.labelLarge,
                        color = if (isSel) c.onPrimary else if (inMonth) c.text else c.muted.copy(alpha = 0.5f))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                        if (inMonth && AlmatyDate.weekdayMon(day) in classDays) Dot(if (isSel) c.onPrimary else c.calClass)
                        for (k in dots[day.toString()].orEmpty().take(3)) Dot(if (isSel) c.onPrimary else kindColor(c, k, 1))
                    }
                }
            }
        }
    }
}

@Composable private fun Dot(color: Color) = Box(Modifier.size(5.dp).clip(CircleShape).background(color))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(lang: Lang) {
    val c = Siva.c
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((k, label) in listOf(Agenda.Kind.CLASS to lang.t("Сабақтар", "Пары", "Classes"), Agenda.Kind.OPP to lang.t("Мүмкіндіктер", "Возможности", "Opportunities"),
            Agenda.Kind.JOB to lang.t("Вакансиялар", "Вакансии", "Vacancies"), Agenda.Kind.EVENT to lang.t("Іс-шаралар", "Мероприятия", "Events"),
            Agenda.Kind.OWN to lang.t("Менікі", "Мои", "Mine"))) {
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(kindColor(c, k, 1)); Spacer(Modifier.width(5.dp)); Text(label, style = MaterialTheme.typography.labelSmall, color = c.muted) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnForm(e: OwnItem?, day: LocalDate, onSave: (OwnItem) -> Unit, onDelete: (() -> Unit)?) {
    val c = Siva.c
    // type: 0 deadline, 1 event, 2 to-do
    var type by remember { mutableIntStateOf(when { e == null -> 0; e.date.isEmpty() -> 2; e.color > 0 -> 1; else -> 0 }) }
    var title by remember { mutableStateOf(e?.title ?: "") }
    var date by remember { mutableStateOf(e?.date?.ifEmpty { null } ?: day.toString()) }
    var time by remember { mutableStateOf(e?.time ?: "") }
    var end by remember { mutableStateOf(e?.end ?: "") }
    var place by remember { mutableStateOf(e?.place ?: "") }
    var note by remember { mutableStateOf(e?.note ?: "") }
    var prio by remember { mutableStateOf(e?.prio ?: "mid") }
    var color by remember { mutableIntStateOf(e?.color?.takeIf { it > 0 } ?: 1) }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (e == null) tr("Қосу", "Добавить", "Add") else tr("Өзгерту", "Изменить", "Edit"), style = MaterialTheme.typography.titleLarge, color = c.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Мерзім", "Дедлайн", "Deadline"), type == 0, { type = 0 })
            Chip(tr("Оқиға", "Событие", "Event"), type == 1, { type = 1 })
            Chip(tr("Тапсырма", "Задача", "To-do"), type == 2, { type = 2 })
        }
        SField(title, { title = it; err = null }, tr("Атауы", "Название", "Title"), error = if (err == "title") tr("Атауын жазыңыз", "Укажите название", "Enter a title") else null, modifier = Modifier.testTag("own-title"))
        if (type != 2) {
            SField(date, { date = it.filter { ch -> ch.isDigit() || ch == '-' }.take(10); err = null }, tr("Күні (ЖЖЖЖ-АА-КК)", "Дата (ГГГГ-ММ-ДД)", "Date (YYYY-MM-DD)"),
                keyboard = KeyboardType.Number, error = if (err == "date") tr("Күн дұрыс емес", "Неверная дата", "Bad date") else null)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SField(time, { time = hmInput(it); err = null }, tr("Уақыты", "Время", "Time"), keyboard = KeyboardType.Number, placeholder = "14:00", modifier = Modifier.weight(1f),
                    error = if (err == "time") tr("СС:ММ", "ЧЧ:ММ", "HH:MM") else null)
                if (type == 1) SField(end, { end = hmInput(it) }, tr("Аяқталуы", "Конец", "End"), keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
            }
        }
        if (type == 1) {
            SField(place, { place = it }, tr("Орны", "Место", "Place"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 1..5) Box(Modifier.size(32.dp).clip(CircleShape).background(c.cat[i - 1]).border(if (color == i) 3.dp else 0.dp, c.text, CircleShape).clickable { color = i })
            }
        }
        Text(tr("Маңыздылығы", "Важность", "Priority"), style = MaterialTheme.typography.titleSmall, color = c.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Жоғары", "Высокая", "High"), prio == "high", { prio = "high" })
            Chip(tr("Орташа", "Средняя", "Medium"), prio == "mid", { prio = "mid" })
            Chip(tr("Төмен", "Низкая", "Low"), prio == "low", { prio = "low" })
        }
        SField(note, { note = it.take(2000) }, tr("Ескертпе", "Заметка", "Note"), singleLine = false, minLines = 2)
        SButton(tr("Сақтау", "Сохранить", "Save"), {
            val t = title.trim()
            err = when {
                t.isEmpty() -> "title"
                type != 2 && !AlmatyDate.isYmd(date) -> "date"
                type != 2 && time.isNotEmpty() && !AlmatyDate.isHm(time) -> "time"
                else -> null
            }
            if (err == null) onSave(OwnItem(
                id = e?.id ?: LocalRepository.newId(), title = t.take(200), date = if (type == 2) "" else date,
                time = if (type == 2) "" else time, end = if (type == 1 && AlmatyDate.isHm(end) && AlmatyDate.isHm(time) && end > time) end else "",
                note = note, place = if (type == 1) place.take(200) else "", prio = prio, done = e?.done ?: 0,
                color = if (type == 1) color else 0, created = e?.created ?: nowMs(),
            ))
        }, Modifier.fillMaxWidth().testTag("own-save"))
        if (onDelete != null) SButton(tr("Өшіру", "Удалить", "Delete"), onDelete, Modifier.fillMaxWidth(), kind = BtnKind.Danger, icon = SivaIcons.Trash)
        Spacer(Modifier.height(16.dp))
    }
}
