package kz.siva.app.services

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
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.ScoreEntry
import kz.siva.app.data.TrackedApp
import kz.siva.app.logic.Scores
import kz.siva.app.platform.nowMs
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

class StudyViewModel(private val local: LocalRepository) : ViewModel() {
    val scores = local.scores.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val apps = local.apps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val classes = local.timetable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun putScore(e: ScoreEntry) = viewModelScope.launch { local.putScore(e.copy(updated = nowMs())) }
    fun deleteScore(s: String) = viewModelScope.launch { local.deleteScore(s) }
    fun putApp(a: TrackedApp) = viewModelScope.launch { local.putApp(a) }
    fun deleteApp(r: String) = viewModelScope.launch { local.deleteApp(r) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(nav: NavController, vm: StudyViewModel = koinViewModel()) {
    val scores by vm.scores.collectAsStateWithLifecycle()
    val classes by vm.classes.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var editing by remember { mutableStateOf<ScoreEntry?>(null) }
    val fromTimetable = classes.map { it.name }.distinct().filter { n -> scores.none { it.name == n } }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Бағалар мен қатысу", "Оценки и посещаемость", "Grades and attendance"), onBack = { nav.popBackStack() }) {
            IconButton(onClick = { editing = ScoreEntry(subject = "", name = "") }, modifier = Modifier.testTag("grade-add")) { SIcon(SivaIcons.Plus, contentDescription = tr("Пән қосу", "Добавить предмет", "Add subject")) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Notice(tr("Бұл өз есебіңіз, ресми журнал емес: R = (АБ1 + АБ2) / 2, қорытынды = 0,6·R + 0,4·емтихан. Тек осы құрылғыда сақталады.",
                "Это ваш собственный расчёт, не официальный журнал: R = (РК1 + РК2) / 2, итог = 0,6·R + 0,4·экзамен. Хранится только на этом устройстве.",
                "Your own estimate, not the official record: R = (RK1 + RK2) / 2, final = 0.6·R + 0.4·exam. Stored on this device only.")) }
            if (scores.isEmpty()) item { Empty(SivaIcons.Grades, tr("Пән қосыңыз: АБ1, АБ2, емтихан мен жіберген сабақтарды жазып отырыңыз.", "Добавьте предмет и записывайте РК1, РК2, экзамен и пропуски.", "Add a subject to track RK1, RK2, exam and absences.")) }
            items(scores, key = { it.subject }) { e ->
                val f = Scores.final(e); val r = Scores.admission(e); val next = Scores.nextReachable(e)
                val sub = buildList {
                    add("АБ1 ${e.rk1?.let(Scores::fmt) ?: "—"} · АБ2 ${e.rk2?.let(Scores::fmt) ?: "—"} · " + lang.t("Емт.", "Экз.", "Exam") + " ${Scores.examOf(e)?.let(Scores::fmt) ?: "—"}")
                    if (f == null && r != null && e.rk1 != null && e.rk2 != null) add(if (r < Scores.MIN_ADMISSION) lang.t("Рейтинг 50-ден төмен: емтиханға жіберілмейсіз", "Рейтинг ниже 50: не допущены к экзамену", "Rating below 50: not admitted")
                        else next?.let { lang.t("${it.first} үшін емтиханда ${Scores.fmt(it.second)} керек", "Для ${it.first} нужно ${Scores.fmt(it.second)} на экзамене", "${it.first} needs ${Scores.fmt(it.second)} on the exam") } ?: "")
                    if (e.absences > 0) add(lang.t("Жіберілген: ${e.absences}", "Пропуски: ${e.absences}", "Absences: ${e.absences}") + (e.absenceLimit?.let { " / $it" } ?: ""))
                }.filter { it.isNotBlank() }.joinToString("\n")
                RowItem(e.name, sub = sub, icon = SivaIcons.Grades, tone = if (f != null && f >= Scores.MIN_FINAL) 2 else 0, onClick = { editing = e },
                    trailing = { if (f != null) Tag(Scores.letter(f) + " · " + Scores.fmt(f), if (f >= Scores.MIN_FINAL) 2 else 1) })
            }
            if (fromTimetable.isNotEmpty()) {
                item { SectionHead(tr("Кестедегі пәндер", "Предметы из расписания", "From your timetable")) }
                items(fromTimetable, key = { "tt$it" }) { n -> RowItem(n, icon = SivaIcons.Plus, tone = 4, onClick = { editing = ScoreEntry(subject = n.lowercase(), name = n) }) }
            }
        }
    }
    editing?.let { e ->
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            ScoreForm(e, lang, onSave = { vm.putScore(it); editing = null }, onDelete = if (e.subject.isNotEmpty() && scores.any { it.subject == e.subject }) ({ vm.deleteScore(e.subject); editing = null }) else null)
        }
    }
}

@Composable
private fun ScoreForm(e: ScoreEntry, lang: Lang, onSave: (ScoreEntry) -> Unit, onDelete: (() -> Unit)?) {
    val c = Siva.c
    var name by remember { mutableStateOf(e.name) }
    var rk1 by remember { mutableStateOf(e.rk1?.let(Scores::fmt) ?: "") }
    var rk2 by remember { mutableStateOf(e.rk2?.let(Scores::fmt) ?: "") }
    var exam by remember { mutableStateOf(e.exam?.let(Scores::fmt) ?: "") }
    var retake by remember { mutableStateOf(e.retake?.let(Scores::fmt) ?: "") }
    var abs by remember { mutableStateOf(if (e.absences > 0) e.absences.toString() else "") }
    var limit by remember { mutableStateOf(e.absenceLimit?.toString() ?: "") }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Пән", "Предмет", "Subject"), style = MaterialTheme.typography.titleLarge, color = c.text)
        SField(name, { name = it }, tr("Атауы", "Название", "Name"), modifier = Modifier.testTag("grade-name"))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SField(rk1, { rk1 = it }, "АБ1 / РК1", keyboard = KeyboardType.Decimal, modifier = Modifier.weight(1f).testTag("grade-rk1"))
            SField(rk2, { rk2 = it }, "АБ2 / РК2", keyboard = KeyboardType.Decimal, modifier = Modifier.weight(1f).testTag("grade-rk2"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SField(exam, { exam = it }, tr("Емтихан", "Экзамен", "Exam"), keyboard = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            SField(retake, { retake = it }, tr("Қайта тапсыру", "Пересдача", "Retake"), keyboard = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SField(abs, { abs = it.filter(Char::isDigit).take(3) }, tr("Жіберген сабақ", "Пропуски", "Absences"), keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
            SField(limit, { limit = it.filter(Char::isDigit).take(3) }, tr("Шегі", "Лимит", "Limit"), keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
        }
        err?.let { Notice(it, danger = true) }
        SButton(tr("Сақтау", "Сохранить", "Save"), {
            val parsed = listOf(rk1, rk2, exam, retake).map(Scores::parse)
            err = when {
                name.isBlank() -> lang.t("Атауын жазыңыз.", "Укажите название.", "Enter a name.")
                parsed.any { it.isFailure } -> lang.t("Балл 0–100 болуы керек (бір ондық таңба).", "Балл от 0 до 100 (один знак после запятой).", "Scores are 0–100 (one decimal).")
                else -> null
            }
            if (err == null) onSave(e.copy(subject = e.subject.ifEmpty { name.trim().lowercase() }, name = name.trim().take(120), rk1 = parsed[0].getOrNull(), rk2 = parsed[1].getOrNull(),
                exam = parsed[2].getOrNull(), retake = parsed[3].getOrNull(), absences = abs.toIntOrNull() ?: 0, absenceLimit = limit.toIntOrNull()))
        }, Modifier.fillMaxWidth().testTag("grade-save"))
        if (onDelete != null) SButton(tr("Өшіру", "Удалить", "Delete"), onDelete, Modifier.fillMaxWidth(), kind = BtnKind.Danger, icon = SivaIcons.Trash)
        Spacer(Modifier.height(16.dp))
    }
}

val STAGES = listOf("sent", "interview", "offer", "rejected", "withdrawn")
fun stageLabel(s: String, lang: Lang) = when (s) {
    "sent" -> lang.t("Жіберілді", "Отправлено", "Sent"); "interview" -> lang.t("Сұхбат", "Собеседование", "Interview")
    "offer" -> lang.t("Ұсыныс", "Оффер", "Offer"); "rejected" -> lang.t("Бас тартылды", "Отказ", "Rejected")
    else -> lang.t("Кері алдым", "Отозвано", "Withdrawn")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ApplicationsScreen(nav: NavController, vm: StudyViewModel = koinViewModel()) {
    val apps by vm.apps.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var editing by remember { mutableStateOf<TrackedApp?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Менің өтінімдерім", "Мои заявки", "My applications"), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (apps.isEmpty()) item {
                Empty(SivaIcons.Briefcase, tr("Вакансия не мүмкіндік бетінде «Өтінім бердім» басыңыз — осында кезеңін, еске салуды және жазбаны жүргізесіз.",
                    "Нажмите «Я откликнулся» на странице вакансии или возможности — здесь будет этап, напоминание и заметка.",
                    "Tap “I applied” on a vacancy or opportunity to track its stage, follow-up and notes here."),
                    action = { SButton(tr("Бөлімдерге өту", "К разделам", "Go to sections"), { nav.navigate(Routes.sections()) }, kind = BtnKind.Secondary) })
            }
            for (group in listOf(listOf("sent", "interview"), listOf("offer"), listOf("rejected", "withdrawn"))) {
                val list = apps.filter { it.stage in group }
                if (list.isEmpty()) continue
                item { SectionHead(when (group.first()) { "sent" -> lang.t("Белсенді", "Активные", "Active"); "offer" -> lang.t("Ұсыныстар", "Офферы", "Offers"); else -> lang.t("Жабылған", "Закрытые", "Closed") }) }
                items(list, key = { it.ref }) { a ->
                    RowItem(if (lang == Lang.KK) a.titleKk else a.titleRu, sub = listOf(a.company, a.followUp.takeIf { it.isNotBlank() }?.let { lang.t("Еске салу: $it", "Напомнить: $it", "Follow up: $it") } ?: "",
                        a.note).filter { it.isNotBlank() }.joinToString(" · "), icon = SivaIcons.Briefcase, tone = when (a.stage) { "offer" -> 2; "interview" -> 4; "sent" -> 0; else -> 1 },
                        onClick = { editing = a }, trailing = { Tag(stageLabel(a.stage, lang), when (a.stage) { "offer" -> 2; "interview" -> 4; else -> -1 }) })
                }
            }
        }
    }
    editing?.let { a ->
        ModalBottomSheet(onDismissRequest = { editing = null }, containerColor = c.surface) {
            var stage by remember { mutableStateOf(a.stage) }
            var note by remember { mutableStateOf(a.note) }
            var follow by remember { mutableStateOf(a.followUp) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding().navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (lang == Lang.KK) a.titleKk else a.titleRu, style = MaterialTheme.typography.titleLarge, color = c.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (s in STAGES) Chip(stageLabel(s, lang), stage == s, { stage = s }) }
                SField(follow, { follow = it.filter { ch -> ch.isDigit() || ch == '-' }.take(10) }, tr("Еске салу күні (ЖЖЖЖ-АА-КК)", "Напомнить (ГГГГ-ММ-ДД)", "Follow-up (YYYY-MM-DD)"), keyboard = KeyboardType.Number)
                SField(note, { note = it.take(500) }, tr("Жазба", "Заметка", "Note"), singleLine = false, minLines = 2)
                SButton(tr("Сақтау", "Сохранить", "Save"), { vm.putApp(a.copy(stage = stage, note = note, followUp = follow)); editing = null }, Modifier.fillMaxWidth())
                SButton(tr("Тізімнен алу", "Убрать из списка", "Remove"), { vm.deleteApp(a.ref); editing = null }, Modifier.fillMaxWidth(), kind = BtnKind.Danger, icon = SivaIcons.Trash)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
