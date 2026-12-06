package kz.siva.app.feature.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/**
 * «Бағалар»: the Platonus gradebook (read only, from the server) and the student's own score sheet (device only), plus links
 * to the GPA calculator and the session calculator. [onOpen] gets [ROUTE_GPA_SIM] or [ROUTE_SESSION_CALC]; the host wires them.
 * [platonus] false (the server offers no Platonus, AppConfig.platonus): only the score sheet, no gradebook tab, no
 * session calculator (it is the gradebook in what-if mode).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(onBack: () -> Unit, onOpen: (route: String) -> Unit, platonus: Boolean = true, vm: GradesViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf(0) }
    val tab = if (platonus) picked else 1
    var own by remember { mutableStateOf<String?>(null) }
    var journal by remember { mutableStateOf<PlGradeSubject?>(null) }
    val c = Siva.c
    Column(Modifier.fillMaxSize()) {
        TopBar(tx("Бағалар", "Оценки"), onBack = onBack) {
            if (tab == 0) IconButton({ vm.refresh() }) { SIcon(SivaIcons.Chart, contentDescription = tx("Жаңарту", "Обновить")) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (platonus) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(tx("Platonus журналы", "Журнал Platonus"), tab == 0, { picked = 0 })
                    Chip(tx("Баға есебі", "Личный учёт"), tab == 1, { picked = 1 })
                }
            }
            if (tab == 0) journalItems(ui, vm, onOpen) { journal = it }
            else ownItems(ui, vm, onOpen) { own = it }
        }
    }
    val ownSubject = own?.let { id -> ui.subjects.firstOrNull { it.id == id } }
    if (ownSubject != null) {
        ModalBottomSheet(onDismissRequest = { own = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            SubjectSheet(ownSubject, ui.scores.firstOrNull { it.subject == ownSubject.id }, ui.grading, vm, showPlatonus = platonus && ui.pl != PlState.Off) { own = null }
        }
    }
    journal?.let { s ->
        ModalBottomSheet(onDismissRequest = { journal = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
            JournalSheet(s)
        }
    }
}
