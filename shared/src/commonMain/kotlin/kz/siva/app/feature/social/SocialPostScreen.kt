package kz.siva.app.feature.social

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

private sealed interface PostSheet {
    data object PostMenu : PostSheet
    data class CommentMenu(val c: SocialComment) : PostSheet
    data class Report(val target: String, val id: String) : PostSheet
    data class Appeal(val target: String, val id: String) : PostSheet
}

/** one visible row of the thread (the tree flattened for the lazy list) */
private data class ThreadRow(val n: CommentNode, val replies: Int)

private fun flatten(nodes: List<CommentNode>, closed: Set<String>, out: MutableList<ThreadRow> = mutableListOf()): List<ThreadRow> {
    for (n in nodes) {
        out += ThreadRow(n, countReplies(n))
        if (n.c.id !in closed) flatten(n.children, closed, out)
    }
    return out
}

/** /feed?id=<uuid>: the post with its threaded comments; a write refused with `consent_required` calls `onConsent` */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialPostScreen(id: String, onBack: () -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit, onConsent: () -> Unit = {},
                     vm: SocialPostViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val toast by vm.actions.toast.collectAsStateWithLifecycle()
    val pollBusy by vm.actions.pollBusy.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    val prod = LocalAppEnv.current.prodApi
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(id) { vm.open(id) }
    LaunchedEffect(Unit) { vm.consentRequired.collect { onConsent() } }
    LaunchedEffect(ui.deleted) { if (ui.deleted) onBack() }
    var sheet by remember { mutableStateOf<PostSheet?>(null) }
    val closed = remember { mutableStateMapOf<String, Boolean>() }
    val shownMuted = remember { mutableStateMapOf<String, Boolean>() }
    var replying by rememberSaveable { mutableStateOf<String?>(null) }
    fun need(): Boolean { if (!ui.signedIn) onSignIn(); return ui.signedIn }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(tr("Студент ағыны", "Студенческая лента", "Student feed"), onBack)
            val post = ui.post
            when {
                ui.avail == SocialAvail.Off || ui.off -> Column(Modifier.padding(16.dp)) { Unavailable() }
                ui.avail is SocialAvail.Error -> Column(Modifier.padding(16.dp)) { ErrorBox((ui.avail as SocialAvail.Error).e) { vm.retry() } }
                ui.error != null && post == null -> Column(Modifier.padding(16.dp)) { ErrorBox(ui.error!!) { vm.retry() } }
                post == null -> Loading(Modifier.testTag("sf-loading"))
                else -> PullToRefreshBox(isRefreshing = false, onRefresh = { vm.retry() }, modifier = Modifier.fillMaxSize()) {
                    val cs = ui.comments
                    val rows = remember(cs, closed.toMap()) { cs?.let { flatten(it.tree, closed.filterValues { v -> v }.keys) } ?: emptyList() }
                    LazyColumn(Modifier.fillMaxSize().testTag("sf-post"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item("post") {
                            PostCard(post, ui.variant, ui.signedIn, ui.writable, pollBusy == post.id, detail = true, cb = PostCallbacks(
                                onReact = { a -> if (need()) vm.react(a) },
                                onMenu = { sheet = PostSheet.PostMenu },
                                onComments = { if (need() && post.status == "published" && ui.writable) replying = "" },
                                onShare = { platform.share((post.title?.ifBlank { null } ?: post.author.name) + " — SIVA\n" + postUrl(prod, post.id)) },
                                onPollVote = { o -> if (need()) vm.pollVote(o) },
                                onAppeal = { vm.actions.resetAppeal(); sheet = PostSheet.Appeal("post", post.id) },
                                onSignIn = onSignIn,
                            ))
                        }
                        item("chead") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(lang.t("Пікірлер (${post.counts.comments})", "Комментарии (${post.counts.comments})", "Comments (${post.counts.comments})"),
                                    color = c.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Chip(tr("Үздік", "Лучшие", "Top"), ui.sort == "top", { vm.setSort("top") })
                                Spacer(Modifier.width(6.dp))
                                Chip(tr("Жаңа", "Новые", "New"), ui.sort == "new", { vm.setSort("new") })
                            }
                        }
                        if (post.status == "published" && ui.writable) item("cbox") {
                            CommentBox(ui, parentId = null, need = ::need, onSend = { b, done -> vm.comment(b, null, done) })
                        }
                        when {
                            cs == null -> item("cloading") { Loading() }
                            cs.error != null -> item("cerror") { ErrorBox(cs.error) { vm.reloadComments() } }
                            rows.isEmpty() -> item("cempty") {
                                Text(tr("Әзірге пікір жоқ. Бірінші болып жазыңыз.", "Пока нет комментариев. Напишите первым.", "No comments yet. Be the first to write."),
                                    color = c.muted, style = MaterialTheme.typography.bodySmall)
                            }
                            else -> items(rows, key = { "c:" + it.n.c.id }) { r ->
                                CommentRow(r, post, ui, open = closed[r.n.c.id] != true, mutedShown = shownMuted[r.n.c.id] == true, replying = replying == r.n.c.id,
                                    onToggle = { closed[r.n.c.id] = closed[r.n.c.id] != true },
                                    onShowMuted = { shownMuted[r.n.c.id] = true },
                                    onReact = { a -> if (need()) vm.reactComment(r.n.c, a) },
                                    onReply = { if (need()) replying = if (replying == r.n.c.id) null else r.n.c.id },
                                    onMenu = { sheet = PostSheet.CommentMenu(r.n.c) },
                                    onAppeal = { vm.actions.resetAppeal(); sheet = PostSheet.Appeal("comment", r.n.c.id) },
                                    reply = { CommentBox(ui, parentId = r.n.c.id, need = ::need, onCancel = { replying = null }, onSend = { b, done -> vm.comment(b, r.n.c.id) { done(); replying = null } }) })
                            }
                        }
                        item("foot") {
                            Text(if (ui.signedIn) tr("Қорлау мен спамға шағымданыңыз.", "На оскорбления и спам жалуйтесь.", "Report insults and spam.")
                                else tr("Пікір жазу үшін кіру керек. Қорлау мен спамға шағымданыңыз.", "Чтобы комментировать, нужно войти. На оскорбления и спам жалуйтесь.",
                                "You need to sign in to comment. Report insults and spam."), color = c.muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        ToastBar(toast, vm.actions::dismissToast, Modifier.align(Alignment.BottomCenter))
    }

    val post = ui.post
    when (val s = sheet) {
        PostSheet.PostMenu -> if (post != null) {
            val channel = post.author.type == "channel"
            ItemMenuSheet("post", post.my.isAuthor, onDismiss = { sheet = null },
                onCopyLink = { clipboard.setText(AnnotatedString(postUrl(prod, post.id))) }, onNotInterested = null,
                muteLabel = if (channel) lang.t("Бұл арнаны жасыру", "Скрыть канал", "Hide this channel") else lang.t("Бұл пайдаланушыны жасыру", "Скрыть пользователя", "Hide this user"),
                onMute = { if (need()) vm.mutePostAuthor() },
                onReport = { if (need()) { vm.actions.resetReport(); sheet = PostSheet.Report("post", post.id) } },
                onDelete = { vm.deletePost() })
        }
        is PostSheet.CommentMenu -> ItemMenuSheet("comment", s.c.my.isAuthor, onDismiss = { sheet = null }, onCopyLink = null, onNotInterested = null,
            muteLabel = if (s.c.muted) null else lang.t("Бұл пайдаланушыны жасыру", "Скрыть пользователя", "Hide this user"),
            onMute = { if (need()) vm.muteCommentAuthor(s.c) },
            onReport = { if (need()) { vm.actions.resetReport(); sheet = PostSheet.Report("comment", s.c.id) } },
            onDelete = { vm.deleteComment(s.c) })
        is PostSheet.Report -> {
            val st by vm.actions.report.collectAsStateWithLifecycle()
            ReportSheet(st, onDismiss = { sheet = null; vm.actions.resetReport() }) { r, n -> vm.actions.sendReport(s.target, s.id, r, n) }
        }
        is PostSheet.Appeal -> {
            val st by vm.actions.appeal.collectAsStateWithLifecycle()
            AppealSheet(st, onDismiss = { sheet = null; vm.actions.resetAppeal() }) { n ->
                vm.actions.sendAppeal(s.target, s.id, n) { if (s.target == "post") vm.markAppealed() else vm.markCommentAppealed(s.id) }
            }
        }
        null -> Unit
    }
}

@Composable
private fun CommentBox(ui: PostUi, parentId: String?, need: () -> Boolean, onSend: (String, () -> Unit) -> Unit, onCancel: (() -> Unit)? = null) {
    val lang = LocalLang.current
    var body by rememberSaveable(parentId) { mutableStateOf("") }
    val box = parentId ?: ""
    val n = body.trim().length
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SField(body, { body = it.take(SocialRules.comment) }, if (parentId == null) lang.t("Пікір жазу", "Написать комментарий", "Write a comment") else lang.t("Жауап жазу", "Написать ответ", "Write a reply"),
            singleLine = false, minLines = 2, placeholder = if (parentId == null) lang.t("Пікір жазу…", "Написать комментарий…", "Write a comment…") else lang.t("Жауап жазу…", "Написать ответ…", "Write a reply…"),
            modifier = Modifier.testTag(if (parentId == null) "sf-cbox" else "sf-reply-$parentId"))
        ui.commentError?.takeIf { it.first == box }?.let { Notice(it.second, danger = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            if (onCancel != null) SButton(lang.t("Бас тарту", "Отмена", "Cancel"), onCancel, kind = BtnKind.Ghost)
            SButton(if (parentId == null) lang.t("Жіберу", "Отправить", "Send") else lang.t("Жауап беру", "Ответить", "Reply"),
                { if (need()) onSend(body) { body = "" } }, enabled = n >= 1, loading = ui.sending == box, modifier = Modifier.testTag("sf-csend"))
        }
    }
}

@Composable
private fun CommentRow(r: ThreadRow, post: SocialPost, ui: PostUi, open: Boolean, mutedShown: Boolean, replying: Boolean, onToggle: () -> Unit, onShowMuted: () -> Unit,
                       onReact: (ReactAction) -> Unit, onReply: () -> Unit, onMenu: () -> Unit, onAppeal: () -> Unit, reply: @Composable () -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val cm = r.n.c
    val deleted = isDeletedComment(cm)
    // one 1px thread line per level, drawn behind the indent (no intrinsic measuring of the text fields inside)
    val line = c.line
    val depth = r.n.depth
    Row(Modifier.fillMaxWidth().drawBehind {
        val step = 14.dp.toPx()
        for (i in 0 until depth) {
            val x = step * i + 10.dp.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        }
    }.padding(start = (14 * depth).dp).testTag("sf-comment-${cm.id}")) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (cm.muted && !mutedShown) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SIcon(SivaIcons.Shield, tint = c.muted, size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(lang.t("Жасырылған пайдаланушы", "Скрытый пользователь", "Hidden user"), color = c.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    LinkButton(lang.t("Көрсету", "Показать", "Show"), onShowMuted)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Avatar(cm.author, small = true)
                    Box(Modifier.weight(1f, fill = false)) { AuthorName(cm.author) }
                    Text(agoText(cm.createdAt), color = c.muted, style = MaterialTheme.typography.labelSmall)
                    if (cm.status == "pending") Tag(lang.t("Модерацияда", "На модерации", "In moderation"), tone = 3)
                    if (cm.status == "removed" && !deleted) Tag(lang.t("Өшірілген", "Удалён", "Removed"), tone = 1)
                }
                val mod = cm.moderation
                if (mod != null && cm.my.isAuthor) ModerationNote(mod, cm.status == "removed", onAppeal)
                if (deleted) Text(lang.t("Пікір өшірілді", "Комментарий удалён", "Comment deleted"), color = c.muted, style = MaterialTheme.typography.bodySmall)
                else Linked(cm.body)
                if (!deleted) Row(verticalAlignment = Alignment.CenterVertically) {
                    val v = ui.variant
                    if (v != null) Reactions(v, cm.counts.up, cm.counts.down, cm.counts.likes, cm.my.vote, cm.my.liked, onReact, small = true, readOnly = !ui.writable)
                    if (post.status == "published" && cm.status == "published" && ui.writable)
                        LinkButton(lang.t("Жауап", "Ответ", "Reply"), onReply, Modifier.testTag("sf-reply-btn-${cm.id}"))
                    Spacer(Modifier.weight(1f))
                    DotsButton(lang.t("Пікір әрекеттері", "Действия с комментарием", "Comment actions"), onMenu)
                }
                if (replying) reply()
            }
            if (r.replies > 0) LinkButton(if (open) lang.t("Жауаптарды жасыру (${r.replies})", "Скрыть ответы (${r.replies})", "Hide replies (${r.replies})")
                else lang.t("${r.replies} жауапты көрсету", "Показать ответы (${r.replies})", "Show ${r.replies} replies"), onToggle)
        }
    }
}
