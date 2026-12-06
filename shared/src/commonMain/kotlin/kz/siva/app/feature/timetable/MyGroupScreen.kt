package kz.siva.app.feature.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.platform.LocalAppEnv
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
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/**
 * «Менің тобым» (feature flag `groups`): my study groups, the group's timetable and the starosta's announcements.
 * Port of the read paths of components/views/group.tsx, plus joining by code and voting in a poll. Everything comes from
 * GET /api/groups/mine (which already carries each group's classes, one-day changes and announcements), so it works
 * from the device copy offline. The starosta's editing stays on the website: [onOpenWeb] opens `/group?id=…`.
 */
@Composable
fun MyGroupScreen(onBack: () -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: (() -> Unit)? = null, vm: MyGroupViewModel = koinViewModel()) {
    val ms by vm.mine.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    MyGroupContent(ms, ui, vm, onBack, onOpenWeb, onSignIn)
}

@Composable
internal fun MyGroupContent(ms: MineState, ui: GroupUi, vm: MyGroupViewModel, onBack: () -> Unit, onOpenWeb: (String) -> Unit, onSignIn: (() -> Unit)?) {
    val mine = ms.mine
    var openId by remember { mutableStateOf<Long?>(null) }
    val own = mine?.ownGroups.orEmpty()
    // joined just now: open that group
    LaunchedEffect(ui.joinedId) { ui.joinedId?.let { openId = it; vm.consumeDone() } }
    // a single group opens straight away; a group that is gone (left on the website) goes back to the list
    val shown = own.firstOrNull { it.id == openId } ?: own.singleOrNull()
    val canList = own.size > 1
    Column(Modifier.fillMaxSize().testTag("my-group")) {
        TopBar(shown?.name ?: tr("Менің тобым", "Моя группа", "My group"), onBack = { if (shown != null && canList) openId = null else onBack() }) {
            IconButton(onClick = vm::reload, enabled = !ms.loading) { SIcon(SivaIcons.Sync, contentDescription = tr("Жаңарту", "Обновить", "Refresh")) }
        }
        when {
            !ms.loaded && mine == null -> Loading()
            ms.signedOut -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                SignInNeeded(tr("Топқа қосылу үшін аккаунтқа кіріңіз.", "Чтобы вступить в группу, войдите в аккаунт.", "Sign in to join a group."), onSignIn)
            }
            mine == null -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Unavailable(tr("Топ кестесі қазір қолжетімсіз", "Расписание группы сейчас недоступно", "The group timetable is unavailable right now"), ms.error?.message,
                    vm::reload) { onOpenWeb("/group") }
            }
            shown != null -> GroupPage(mine, shown, ms, ui, vm, onOpenWeb)
            else -> GroupHome(mine, own, ms, ui, vm, { openId = it }, onOpenWeb)
        }
    }
}

/** no group chosen: my groups, join by code, how to create one */
@Composable
private fun GroupHome(mine: Mine, own: List<StudyGroup>, ms: MineState, ui: GroupUi, vm: MyGroupViewModel, onOpen: (Long) -> Unit, onOpenWeb: (String) -> Unit) {
    val c = Siva.c
    var code by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ms.stale) item { CopyNote(ms.savedAt, ms.error?.offline == true) }
        if (own.isNotEmpty()) {
            item { SectionHead(tr("Менің топтарым", "Мои группы", "My groups")) }
            for (g in own) item(key = "g${g.id}") {
                RowItem(g.name, sub = g.university + " · " + (if (g.isStarosta) tr("сіз старостасыз", "вы староста", "you are the starosta") else tr("${g.members} қатысушы", "${g.members} участников", "${g.members} members")),
                    icon = SivaIcons.Users, onClick = { onOpen(g.id) })
            }
        }
        item {
            SCard(Modifier.fillMaxWidth().testTag("group-join")) {
                Text(tr("Топқа қосылу", "Вступить в группу", "Join a group"), style = MaterialTheme.typography.titleMedium, color = c.text)
                SField(code, { code = it }, tr("Топ коды", "Код группы", "Group code"), placeholder = "ABCD-EFGH", modifier = Modifier.padding(top = 8.dp))
                Text(tr("Кодты не сілтемені старостадан сұраңыз.", "Код или ссылку спросите у старосты.", "Ask the starosta for the code or link."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                ui.error?.let { Notice(it, danger = true, modifier = Modifier.padding(top = 8.dp)) }
                SButton(tr("Қосылу", "Вступить", "Join"), { vm.join(code) }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = SivaIcons.Users, enabled = code.isNotBlank(), loading = ui.busy)
            }
        }
        item {
            SCard(Modifier.fillMaxWidth()) {
                Text(tr("Топ құру (староста)", "Создать группу (староста)", "Create a group (starosta)"), style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(tr("Староста кестені бір рет енгізеді — бүкіл топ көреді, өзгеріс болса хабарлама келеді.", "Староста вносит расписание один раз — его видит вся группа, об изменениях приходит уведомление.",
                    "The starosta enters the timetable once; the whole group sees it and gets a message when it changes."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                SButton(tr("Сайтта ашу", "Открыть на сайте", "Open on the website"), { onOpenWeb("/group") }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = BtnKind.Ghost, icon = SivaIcons.Ext)
            }
        }
    }
}

/** one group: head (parity, share), today's changes, the week, the starosta's announcements */
@Composable
private fun GroupPage(mine: Mine, g: StudyGroup, ms: MineState, ui: GroupUi, vm: MyGroupViewModel, onOpenWeb: (String) -> Unit) {
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    val site = LocalAppEnv.current.prodApi
    val today = AlmatyDate.today()
    val entries = remember(mine, g.id) { mine.entriesOf(g.id) }
    val overrides = remember(mine, g.id) { mine.overridesOf(g.id) }
    val broadcasts = remember(mine, g.id) { mine.broadcastsOf(g.id) }
    val changes = remember(entries, overrides, g.semesterStart, today) { TtLogic.groupDay(entries, overrides, g.semesterStart, today).filter { it.changed } }
    val parity = TtLogic.parseDate(g.semesterStart)?.let { TtLogic.weekParity(it, today) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ms.stale) item { CopyNote(ms.savedAt, ms.error?.offline == true) }
        ui.error?.let { e -> item { Notice(e, danger = true) } }
        item {
            SCard(Modifier.fillMaxWidth()) {
                Text(g.name, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(g.university + " · " + tr("${g.members} қатысушы", "${g.members} участников", "${g.members} members") +
                    (if (g.isStarosta) " · " + tr("сіз старостасыз", "вы староста", "you are the starosta") else ""), style = MaterialTheme.typography.bodySmall, color = c.muted)
                Text(
                    if (parity != null) tr("Бұл апта: ", "Эта неделя: ", "This week: ") + parityLabel(parity, lang).lowercase()
                    else tr("Семестр басы белгісіз: алым/бөлім сабақтары әр апта көрінеді", "Начало семестра не указано: пары числителя и знаменателя видны каждую неделю",
                        "Semester start unknown: numerator / denominator classes show every week"),
                    style = MaterialTheme.typography.labelLarge, color = if (parity != null) c.primary else c.muted, modifier = Modifier.padding(top = 8.dp).testTag("group-parity"))
                if (g.joinCode.isNotBlank()) {
                    Text(tr("Қосылу коды", "Код для вступления", "Join code") + ": " + g.joinCode, style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 8.dp))
                    SButton(tr("Сілтемемен бөлісу", "Поделиться ссылкой", "Share the link"), { platform.share("$site/group?join=${g.joinCode}") },
                        Modifier.fillMaxWidth().padding(top = 8.dp), kind = BtnKind.Ghost, icon = SivaIcons.Share)
                }
                if (g.isStarosta) SButton(tr("Кестені сайтта өзгерту", "Править расписание на сайте", "Edit the timetable on the website"), { onOpenWeb("/group?id=${g.id}") },
                    Modifier.fillMaxWidth().padding(top = 8.dp), kind = BtnKind.Ghost, icon = SivaIcons.Ext)
            }
        }
        if (changes.isNotEmpty()) {
            item { SectionHead(tr("Бүгінгі өзгерістер", "Изменения сегодня", "Today's changes")) }
            for (o in changes) item(key = "ch${o.entry.id}") {
                val subj = o.entry.subject
                val txt = if (o.cancelled) lang.t("${o.t} «$subj» болмайды", "${o.t} «$subj» отменена", "${o.t} «$subj» is cancelled")
                    else lang.t("${o.t} «$subj»: аудитория ${o.room.ifBlank { "—" }}", "${o.t} «$subj»: аудитория ${o.room.ifBlank { "—" }}", "${o.t} «$subj»: room ${o.room.ifBlank { "—" }}")
                Notice(txt + if (o.note.isNotBlank()) " — ${o.note}" else "")
            }
        }
        item { SectionHead(tr("Топ кестесі", "Расписание группы", "Group timetable")) }
        if (entries.isEmpty()) item {
            Empty(SivaIcons.Timetable, if (g.isStarosta) tr("Кесте әлі бос. Сайтта сабақ қосыңыз не кестені Excel-ден қойыңыз.", "Расписание пока пустое. Добавьте пары на сайте или вставьте таблицу из Excel.",
                "The timetable is empty. Add classes on the website or paste a table from Excel.")
                else tr("Староста кестені әлі қоспады.", "Староста ещё не добавил расписание.", "The starosta has not added the timetable yet."))
        } else item { WeekView(entries, overrides, g.semesterStart, today) }
        item { SectionHead(tr("Старостаның хабарламалары", "Объявления старосты", "Starosta's announcements")) }
        if (broadcasts.isEmpty()) item {
            Text(tr("Әзірге хабарлама жоқ. Топ чаты Telegram-да қалады; мұнда тек старостаның маңызды хабарлары.", "Объявлений пока нет. Чат группы остаётся в Telegram; здесь только важные объявления старосты.",
                "No announcements yet. The group chat stays in Telegram; only the starosta's important notices come here."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        for (b in broadcasts) item(key = "b${b.id}") { BroadcastCard(b, g.id, ui.busy, vm, lang) }
    }
}

private fun dueText(due: String?): String =
    if (AlmatyDate.isYmd(due)) due!!.split('-').reversed().joinToString(".") else ""

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BroadcastCard(b: Broadcast, groupId: Long, busy: Boolean, vm: MyGroupViewModel, lang: Lang) {
    val c = Siva.c
    val platform = LocalPlatform.current
    val sent = AlmatyDate.parseInstant(b.createdAt)?.let { AlmatyDate.fDate(kotlinx.datetime.LocalDate.parse(AlmatyDate.ymd(it)), lang) }.orEmpty()
    val due = dueText(b.dueDate).let { if (it.isEmpty()) "" else lang.t("мерзімі $it", "срок $it", "due $it") }
    SCard(Modifier.fillMaxWidth()) {
        Text(b.body, style = MaterialTheme.typography.bodyLarge, color = c.text)
        val meta = listOf(due, sent).filter { it.isNotEmpty() }.joinToString(" · ")
        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        val link = b.linkUrl
        if (link != null && link.startsWith("https://")) {
            Text(link, style = MaterialTheme.typography.labelLarge, color = c.primary, maxLines = 2, modifier = Modifier.padding(top = 4.dp).clickableLink { platform.openUrl(link) })
        }
        b.poll?.let { PollBox(it, groupId, b.id, busy, vm, lang) }
    }
}

/** a poll under an announcement: choose and vote once, then the totals (never who chose what) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PollBox(p: Poll, groupId: Long, broadcastId: Long, busy: Boolean, vm: MyGroupViewModel, lang: Lang) {
    val c = Siva.c
    var pick by remember(broadcastId) { mutableStateOf<Int?>(null) }
    val results = p.total != null
    val closes = AlmatyDate.parseInstant(p.closesAt)?.let { AlmatyDate.fDate(kotlinx.datetime.LocalDate.parse(AlmatyDate.ymd(it)), lang) + " " + AlmatyDate.hmOf(it) }.orEmpty()
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(p.question, style = MaterialTheme.typography.titleSmall, color = c.text)
        if (results) {
            val total = p.total ?: 0
            for (o in p.options) {
                val votes = o.votes ?: 0
                val share = if (total > 0) kotlin.math.round(votes * 100f / total).toInt() else 0
                Text(o.label + (if (p.myVote == o.idx) " · " + tr("сіздің таңдауыңыз", "ваш выбор", "your choice") else "") + "  $share% ($votes)",
                    style = MaterialTheme.typography.bodyMedium, color = if (p.myVote == o.idx) c.primary else c.text)
            }
        } else if (!p.closed) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (o in p.options) Chip(o.label, pick == o.idx, { pick = o.idx })
            }
            SButton(tr("Дауыс беру", "Проголосовать", "Vote"), { pick?.let { vm.vote(groupId, broadcastId, it) } }, kind = BtnKind.Secondary, enabled = pick != null && p.myVote == null, loading = busy)
        }
        Text((if (p.closed) tr("Сауалнама жабылды", "Опрос закрыт", "Poll closed") else tr("Жабылады: $closes", "Закроется: $closes", "Closes: $closes")) +
            (if (results) " · " + tr("${p.total} дауыс", "голосов: ${p.total}", "${p.total} votes") else ""), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}
