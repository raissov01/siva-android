package kz.siva.app.feature.study

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.tr
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.web.PlatformBackHandler
import org.koin.compose.viewmodel.koinViewModel

/**
 * «Оқу құралдары»: the tools page with its tabs. Answers the web views `tools` (and `materials`).
 * Notes, Cards and Review are tabs of this screen. «Файлдан оқу», «Емтиханға дайындық» and «Менің кітаптарым» are not
 * native: their tabs open the site through [onOpenWeb] ("/notes?files=1", "/exam", "/tools?t=books"). «Фокус» is
 * its own screen: [onOpen] is called with the web view id "focus".
 */
@Composable
fun StudyToolsScreen(onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit) {
    val notesVm: NotesViewModel = koinViewModel()
    val cardsVm: CardsViewModel = koinViewModel()
    val reviewVm: ReviewViewModel = koinViewModel()
    val decks by cardsVm.decks.collectAsStateWithLifecycle()
    val notes by notesVm.notes.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(TAB_NOTES) }
    var openNote by rememberSaveable { mutableStateOf<String?>(null) }
    var deck by rememberSaveable { mutableStateOf<String?>(null) }
    val due = remember(decks, notes, tab) { reviewVm.dueCount() }

    val id = openNote
    if (id != null) {
        NoteScreen(id, onBack = { openNote = null })
        return
    }
    PlatformBackHandler(enabled = tab == TAB_CARDS && deck != null) { deck = null }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Оқу құралдары", "Учебные инструменты", "Study tools"), onBack = onBack)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Конспектілер", "Конспекты", "Notes"), tab == TAB_NOTES, { tab = TAB_NOTES }, Modifier.testTag("tab-notes"))
            Chip(tr("Карточкалар", "Карточки", "Cards"), tab == TAB_CARDS, { tab = TAB_CARDS }, Modifier.testTag("tab-cards"))
            Chip(
                tr("Қайталау", "Повторение", "Review") + if (due > 0) " · $due" else "",
                tab == TAB_REVIEW, { tab = TAB_REVIEW }, Modifier.testTag("tab-review"),
            )
            Chip(tr("Файлдан оқу", "Учёба по файлам", "Study from a file"), false, { onOpenWeb("/notes?files=1") })
            Chip(tr("Емтиханға дайындық", "Подготовка к экзамену", "Exam preparation"), false, { onOpenWeb("/exam") })
            Chip(tr("Менің кітаптарым", "Мои книги", "My books"), false, { onOpenWeb("/tools?t=books") })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                TAB_CARDS -> CardsPane(cardsVm, deck, { deck = it }, onOpenWeb)
                TAB_REVIEW -> ReviewPane(reviewVm, null, null)
                else -> NotesPane(notesVm, onOpenNote = { openNote = it }, onOpenWeb = onOpenWeb)
            }
        }
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            RowItem(
                tr("Фокус", "Фокус", "Focus"),
                sub = tr("Таймер: 25 + 5, 50 + 10 немесе өз уақытың", "Таймер: 25 + 5, 50 + 10 или своё время", "Timer: 25 + 5, 50 + 10 or your own time"),
                icon = SivaIcons.Clock, onClick = { onOpen("focus") },
            )
        }
    }
}

private const val TAB_NOTES = "notes"
private const val TAB_CARDS = "cards"
private const val TAB_REVIEW = "review"
