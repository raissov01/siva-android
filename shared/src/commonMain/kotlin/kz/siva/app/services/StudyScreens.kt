package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import kz.siva.app.data.TrackedApp
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

class StudyViewModel(private val local: LocalRepository) : ViewModel() {
    val apps = local.apps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val classes = local.timetable.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun putApp(a: TrackedApp) = viewModelScope.launch { local.putApp(a) }
    fun deleteApp(r: String) = viewModelScope.launch { local.deleteApp(r) }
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
