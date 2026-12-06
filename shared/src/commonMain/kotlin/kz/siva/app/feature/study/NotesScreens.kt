package kz.siva.app.feature.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.pad2
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import kz.siva.app.ui.web.PlatformBackHandler
import org.koin.compose.viewmodel.koinViewModel

/** «Конспектілер»: the list with search, the editor and the template sheet. Answers the web views `notes` and `notes:<id>`. */
@Composable
fun NotesScreen(onBack: () -> Unit, onOpenWeb: (path: String) -> Unit = {}, vm: NotesViewModel = koinViewModel()) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val id = openId
    if (id != null) {
        NoteScreen(id, onBack = { openId = null })
        return
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Конспектілер", "Конспекты", "Notes"), onBack = onBack)
        NotesPane(vm, onOpenNote = { openId = it }, onOpenWeb = onOpenWeb)
    }
}

/** the note list (no title bar): used by the Notes screen and the «Оқу құралдары» tab */
@Composable
internal fun NotesPane(vm: NotesViewModel, onOpenNote: (String) -> Unit, onOpenWeb: (String) -> Unit) {
    val lang = LocalLang.current
    val notes by vm.notes.collectAsStateWithLifecycle()
    val subjects by vm.subjects.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    var sheet by remember { mutableStateOf(false) }
    val hits = remember(notes, q) { Notes.searchNotes(notes, q) }
    val nl = lang.noteLang()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            val label = tr("Конспектілерден іздеу", "Поиск по конспектам", "Search notes")
            SField(q, { q = it }, label, modifier = Modifier.testTag("notes-search"))
        }
        item {
            SButton(tr("Жаңа конспект", "Новый конспект", "New note"), { sheet = true }, Modifier.fillMaxWidth().testTag("notes-new"), icon = SivaIcons.Plus)
        }
        item {
            SButton(
                tr("Файлдан: карточка, конспект, тест", "Из файла: карточки, конспект, тест", "From a file: cards, notes, quiz"),
                { onOpenWeb("/notes?files=1") }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary, icon = SivaIcons.Spark,
            )
        }
        if (hits.isEmpty()) {
            item {
                Empty(
                    SivaIcons.Doc,
                    if (q.isNotBlank()) tr("Ештеңе табылмады.", "Ничего не найдено.", "Nothing found.")
                    else tr("Әзірге конспект жоқ. Үлгіні таңдап, бастаңыз.", "Пока нет конспектов. Выберите шаблон и начните.", "No notes yet. Pick a template and start."),
                )
            }
        } else {
            items(hits, key = { it.note.id }) { h ->
                val n = h.note
                val subjectName = subjects.firstOrNull { it.id == n.subject }?.name ?: ""
                val label = Notes.TEMPLATE_LABEL[n.template]?.of(lang) ?: ""
                val detail = h.snippet.ifEmpty { listOf(subjectName, label, n.date).filter { it.isNotEmpty() }.joinToString(" · ") }
                RowItem(Notes.noteTitle(n, nl), sub = detail, icon = SivaIcons.Doc, onClick = { onOpenNote(n.id) })
            }
        }
        item {
            Hint(
                tr(
                    "Конспектілер тек осы құрылғыда сақталады және интернетсіз ашылады. Маңыздыларын .md файлына экспорттап қойыңыз.",
                    "Конспекты хранятся только на этом устройстве и открываются без интернета. Важные экспортируйте в файл .md.",
                    "Notes are kept on this device only and open without internet. Export the important ones to a .md file.",
                ),
            )
        }
    }
    if (sheet) {
        NewNoteSheet(vm, subjects, onDismiss = { sheet = false }, onCreated = { sheet = false; onOpenNote(it) })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NewNoteSheet(vm: NotesViewModel, subjects: List<Subject>, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    var chosen by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val subj = if (subjects.any { it.id == chosen }) chosen else subjects.firstOrNull()?.id ?: ""
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr("Жаңа конспект", "Новый конспект", "New note"), style = MaterialTheme.typography.titleLarge, color = c.text)
            Text(tr("Пән", "Предмет", "Subject"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in subjects) Chip(s.name, s.id == subj, { chosen = s.id; error = false })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SField(
                    newName, { newName = it.take(120) }, tr("Пән қосу", "Добавить предмет", "Add a subject"),
                    modifier = Modifier.weight(1f), placeholder = tr("мысалы: Философия", "например: Философия", "e.g. Philosophy"),
                )
                SButton(tr("Қосу", "Добавить", "Add"), {
                    when (val r = vm.addSubject(newName)) {
                        is AddSubject.Added -> { chosen = r.subject.id; newName = ""; error = false }
                        is AddSubject.Existing -> { chosen = r.subject.id; newName = ""; error = false }
                        AddSubject.Empty -> {}
                    }
                }, enabled = newName.isNotBlank())
            }
            if (error) Notice(tr("Алдымен пәнді таңдаңыз немесе қосыңыз.", "Сначала выберите или добавьте предмет.", "Pick or add a subject first."), danger = true)
            Text(tr("Үлгі", "Шаблон", "Template"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            for (t in Template.ALL) {
                RowItem(
                    Notes.TEMPLATE_LABEL.getValue(t).of(lang), sub = Notes.TEMPLATE_HINT.getValue(t).of(lang), icon = SivaIcons.Doc,
                    onClick = {
                        val n = vm.create(t, subj, lang.noteLang())
                        if (n == null) error = true else onCreated(n.id)
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** one note in the editor. Answers the web view `notes:<id>`. */
@Composable
fun NoteScreen(id: String, onBack: () -> Unit, vm: NoteEditorViewModel = koinViewModel()) {
    LaunchedEffect(id) { vm.load(id) }
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val subjects by vm.subjects.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    LaunchedEffect(deleted) { if (deleted) onBack() }
    PlatformBackHandler(enabled = true, onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        TopBar(
            note?.let { Notes.noteTitle(it, lang.noteLang()) } ?: tr("Конспект", "Конспект", "Note"),
            onBack = onBack,
        )
        val n = note
        when {
            !loaded -> Hint(tr("Жүктелуде…", "Загрузка…", "Loading…"), Modifier.padding(16.dp))
            n == null -> Box(Modifier.padding(16.dp)) {
                Empty(SivaIcons.Doc, tr("Конспект табылмады.", "Конспект не найден.", "Note not found."), action = {
                    SButton(tr("Конспектілер", "Конспекты", "Notes"), onBack, kind = BtnKind.Secondary)
                })
            }
            else -> NoteEditor(vm, n, subjects)
        }
    }
}

private fun clockOf(ms: Long): String {
    val t = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault())
    return pad2(t.hour) + ":" + pad2(t.minute)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteEditor(vm: NoteEditorViewModel, note: Note, subjects: List<Subject>) {
    val c = Siva.c
    val lang = LocalLang.current
    val nl = lang.noteLang()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val platform = LocalPlatform.current
    var cur by remember { mutableStateOf("") }
    var focusId by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val subject = subjects.firstOrNull { it.id == note.subject }
    var dateText by remember(note.id) { mutableStateOf(note.date) }
    var newSubject by remember { mutableStateOf("") }
    val curBlock = note.blocks.firstOrNull { it.id == cur }
    val subjectName = subject?.name ?: ""

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding().navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // status
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (saved) {
                Hint(tr("Сақталды ${clockOf(note.updated)}", "Сохранено ${clockOf(note.updated)}", "Saved ${clockOf(note.updated)}"))
            } else {
                Text(
                    tr(
                        "Конспект сақталмады. Осы сеанста қолжетімді. Қайта сақтаңыз немесе файлға экспорттаңыз.",
                        "Конспект не сохранился. Он доступен в этой сессии. Повторите сохранение или экспортируйте в файл.",
                        "The note was not saved. It is available in this session. Retry or export it to a file.",
                    ),
                    style = MaterialTheme.typography.bodySmall, color = c.danger, modifier = Modifier.weight(1f),
                )
                LinkButton(tr("Қайта сақтау", "Повторить сохранение", "Retry"), { vm.retrySave() })
            }
        }
        SField(
            note.title, { vm.setTitle(it) }, tr("Конспект тақырыбы", "Тема конспекта", "Note title"),
            placeholder = Notes.noteTitle(note.copy(title = ""), nl), modifier = Modifier.testTag("note-title"),
        )
        // subject
        Text(tr("Пән", "Предмет", "Subject"), style = MaterialTheme.typography.labelMedium, color = c.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in subjects) Chip(s.name, s.id == note.subject, { vm.setSubject(s.id) })
            if (subject == null) Chip("—", true, {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SField(
                newSubject, { newSubject = it.take(120) }, tr("Пән қосу", "Добавить предмет", "Add a subject"),
                modifier = Modifier.weight(1f), placeholder = tr("мысалы: Философия", "например: Философия", "e.g. Philosophy"),
            )
            SButton(tr("Қосу", "Добавить", "Add"), {
                when (val r = vm.addSubject(newSubject)) {
                    is AddSubject.Added -> { vm.setSubject(r.subject.id); newSubject = "" }
                    is AddSubject.Existing -> { vm.setSubject(r.subject.id); newSubject = "" }
                    AddSubject.Empty -> {}
                }
            }, enabled = newSubject.isNotBlank())
        }
        SField(
            dateText, { v -> dateText = v.filter { it.isDigit() || it == '-' }.take(10); vm.setDate(dateText) },
            tr("Сабақ күні", "Дата занятия", "Class date"), keyboard = KeyboardType.Number,
            placeholder = tr("ЖЖЖЖ-АА-КК", "ГГГГ-ММ-ДД", "YYYY-MM-DD"),
            error = if (dateText.isNotEmpty() && !Ymd.isYmd(dateText)) tr("ЖЖЖЖ-АА-КК", "ГГГГ-ММ-ДД", "YYYY-MM-DD") else null,
        )
        if (subject != null && subject.slots.isNotEmpty()) {
            Text(tr("Сабақ", "Пара", "Class"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("—", note.classT.isEmpty(), { vm.setClass("") })
                for (x in subject.slots.distinctBy { it.t }) {
                    Chip(listOf(x.t, x.kind, x.room).filter { it.isNotEmpty() }.joinToString(" · "), note.classT == x.t, { vm.setClass(x.t) })
                }
            }
        }

        // block tools
        Column(
            Modifier.fillMaxWidth().border(1.dp, c.line, RoundedCornerShape(12.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(tr("Блок құралдары", "Инструменты блока", "Block tools"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val editable = curBlock != null && curBlock.t != BlockType.IMG
                for (t in BlockType.EDITABLE) {
                    Chip(Notes.BLOCK_LABEL.getValue(t).of(lang), editable && curBlock?.t == t, { if (editable && curBlock != null) vm.setType(curBlock.id, t) })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val listy = curBlock != null && (curBlock.t == BlockType.LI || curBlock.t == BlockType.TODO)
                Chip(tr("Ішке жылжыту", "Сдвинуть вправо", "Indent"), listy && curBlock?.indent == true, { if (listy && curBlock != null) vm.toggleIndent(curBlock.id) })
                Chip(tr("Жоғары", "Вверх", "Up"), false, { curBlock?.let { vm.move(it.id, -1) } }, icon = SivaIcons.Up)
                Chip(tr("Төмен", "Вниз", "Down"), false, { curBlock?.let { vm.move(it.id, 1) } }, icon = SivaIcons.Down)
                Chip(tr("Блокты жою", "Удалить блок", "Delete block"), false, {
                    curBlock?.let { b -> val f = vm.remove(b.id); cur = f ?: ""; if (f != null) focusId = f }
                }, icon = SivaIcons.Trash)
            }
        }

        // zones and blocks
        for (z in NoteEdit.zones(note)) {
            if (note.template == Template.CORNELL) SectionHead(Notes.ZONE_LABEL.getValue(z).of(lang))
            val counters = HashMap<String, Int>()
            for (b in NoteEdit.blocksOf(note, z)) {
                val n = (counters[b.t] ?: 0) + 1
                counters[b.t] = n
                androidx.compose.runtime.key(b.id) {
                    BlockRow(
                        b, selected = cur == b.id, requestFocus = focusId == b.id,
                        label = (if (note.template == Template.CORNELL) Notes.ZONE_LABEL.getValue(z).of(lang) + ": " else "") + Notes.BLOCK_LABEL.getValue(b.t).of(lang) + " " + n,
                        onFocusGained = { cur = b.id },
                        onFocusUsed = { if (focusId == b.id) focusId = "" },
                        onText = { vm.setText(b.id, it) },
                        onToggle = { vm.toggleChecked(b.id) },
                        onEnter = { vm.enter(b.id)?.let { focusId = it } },
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in BlockType.EDITABLE) {
                    Chip("+ " + Notes.BLOCK_LABEL.getValue(t).of(lang), false, { vm.add(t, z)?.let { focusId = it; cur = it } })
                }
            }
        }

        // export
        SectionHead(tr("Экспорт", "Экспорт", "Export"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SButton(".md", { platform.share(Notes.noteToMarkdown(note, subjectName, nl)) }, Modifier.weight(1f), kind = BtnKind.Ghost, icon = SivaIcons.File)
            SButton(".txt", { platform.share(Notes.noteToText(note, subjectName, nl)) }, Modifier.weight(1f), kind = BtnKind.Ghost, icon = SivaIcons.File)
        }
        SButton(tr("Жою", "Удалить", "Delete"), { confirmDelete = true }, Modifier.fillMaxWidth().testTag("note-delete"), kind = BtnKind.Danger, icon = SivaIcons.Trash)
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDelete) {
        ConfirmDialog(
            tr("Конспектіні жою керек пе?", "Удалить конспект?", "Delete this note?"),
            onYes = { confirmDelete = false; vm.delete() }, onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun BlockRow(
    b: Block, selected: Boolean, requestFocus: Boolean, label: String,
    onFocusGained: () -> Unit, onFocusUsed: () -> Unit, onText: (String) -> Unit, onToggle: () -> Unit, onEnter: () -> Unit,
) {
    val c = Siva.c
    val lang = LocalLang.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (b.indent) 24.dp else 0.dp)
            .border(1.dp, if (selected) c.primary else c.line, shape)
            .background(if (b.t == BlockType.CALLOUT) c.primarySoft else c.surface, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        when (b.t) {
            BlockType.TODO -> Checkbox(
                checked = b.checked, onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = c.primary, uncheckedColor = c.lineStrong, checkmarkColor = c.onPrimary),
            )
            BlockType.LI -> Text("•", color = c.muted, modifier = Modifier.padding(end = 8.dp, top = 2.dp))
            BlockType.CALLOUT -> SIcon(SivaIcons.Bolt, tint = c.primary, size = 16.dp, modifier = Modifier.padding(end = 8.dp, top = 3.dp))
            else -> {}
        }
        if (b.t == BlockType.IMG) {
            Text(
                "[" + Notes.BLOCK_LABEL.getValue(BlockType.IMG).of(lang) + (if (b.text.isNotBlank()) ": " + b.text.trim() else "") + "]",
                color = c.muted, style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            BlockField(b, label, requestFocus, onFocusGained, onFocusUsed, onText, onEnter, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BlockField(
    b: Block, label: String, requestFocus: Boolean, onFocusGained: () -> Unit, onFocusUsed: () -> Unit,
    onText: (String) -> Unit, onEnter: () -> Unit, modifier: Modifier,
) {
    val c = Siva.c
    // the text lives here while the field is on screen: typing never waits for the store
    var tf by remember(b.id) { mutableStateOf(b.text) }
    val fr = remember(b.id) { FocusRequester() }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { fr.requestFocus() }
            onFocusUsed()
        }
    }
    val base = if (b.t == BlockType.H) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    val style = base.copy(color = c.text, fontWeight = if (b.t == BlockType.H) FontWeight.SemiBold else base.fontWeight)
    val hint = when (b.t) {
        BlockType.H -> tr("Тақырыпша", "Подзаголовок", "Heading")
        BlockType.CALLOUT -> tr("Маңызды ой", "Важная мысль", "Key point")
        else -> ""
    }
    BasicTextField(
        value = tf,
        onValueChange = { v ->
            if (!NoteEdit.keepsNewline(b) && v.contains('\n')) {
                val clean = v.replace("\n", "")
                tf = clean
                onText(clean)
                onEnter()
            } else {
                tf = v
                onText(v)
            }
        },
        modifier = modifier.fillMaxWidth().focusRequester(fr).onFocusChanged { if (it.isFocused) onFocusGained() }.testTag("block-" + b.t),
        textStyle = style,
        cursorBrush = SolidColor(c.primary),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                if (tf.isEmpty() && hint.isNotEmpty()) Text(hint, style = style.copy(color = c.muted))
                inner()
            }
        },
    )
}
