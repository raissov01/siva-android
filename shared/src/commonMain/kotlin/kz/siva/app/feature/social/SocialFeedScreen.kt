package kz.siva.app.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/** the shareable address of a post (the web's /feed?id=<uuid>), always on the production site */
fun postUrl(prodOrigin: String, id: String) = prodOrigin.trimEnd('/') + "/feed?id=" + kz.siva.app.platform.urlEncode(id)

/** what the menus of a card need to remember while a sheet is open */
private sealed interface FeedSheet {
    data class Menu(val post: SocialPost) : FeedSheet
    data class Report(val target: String, val id: String) : FeedSheet
    data class Appeal(val post: SocialPost) : FeedSheet
    data object Mutes : FeedSheet
    data object Composer : FeedSheet
}

/** «Студент ағыны» (/feed). Shows itself only when `features.social_feed` is on and GET /api/social/topics answered 200;
    otherwise it says the feed is not open for this account. Reading is open; writing asks to sign in (`onSignIn`); a write
    the server refuses with `consent_required` calls `onConsent`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialFeedScreen(onBack: () -> Unit, onOpenPost: (id: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit,
                     onConsent: () -> Unit = {}, vm: SocialFeedViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val toast by vm.actions.toast.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(Unit) { vm.consentRequired.collect { onConsent() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pauseLog() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.resumeLog() }
    var sheet by remember { mutableStateOf<FeedSheet?>(null) }
    fun need(): Boolean { if (!ui.signedIn) onSignIn(); return ui.signedIn }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(tr("Студент ағыны", "Студенческая лента", "Student feed"), onBack)
            when (val a = ui.avail) {
                SocialAvail.Unknown -> Loading(Modifier.testTag("sf-loading"))
                SocialAvail.Off -> Column(Modifier.padding(16.dp)) { Unavailable() }
                is SocialAvail.Error -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ErrorBox(a.e) { vm.retryProbe() }
                }
                is SocialAvail.On -> FeedBody(ui, vm, offlineProbe = a.offline, need = ::need, onOpenPost = onOpenPost, onOpenWeb = onOpenWeb, onSignIn = onSignIn,
                    openSheet = { sheet = it })
            }
        }
        ToastBar(toast, vm.actions::dismissToast, Modifier.align(Alignment.BottomCenter))
    }

    val prod = LocalAppEnv.current.prodApi
    val clipboard = LocalClipboardManager.current
    when (val s = sheet) {
        is FeedSheet.Menu -> {
            val p = s.post
            val channel = p.author.type == "channel"
            ItemMenuSheet("post", p.my.isAuthor, onDismiss = { sheet = null },
                onCopyLink = { clipboard.setText(AnnotatedString(postUrl(prod, p.id))) },
                onNotInterested = if (ui.list?.personalized == true) ({ vm.hide(p.id, true) }) else null,
                muteLabel = if (channel) lang.t("Бұл арнаны жасыру", "Скрыть канал", "Hide this channel") else lang.t("Бұл пайдаланушыны жасыру", "Скрыть пользователя", "Hide this user"),
                onMute = { if (need()) vm.mute(p) },
                onReport = { if (need()) { vm.actions.resetReport(); sheet = FeedSheet.Report("post", p.id) } },
                onDelete = { vm.deletePost(p) })
        }
        is FeedSheet.Report -> {
            val st by vm.actions.report.collectAsStateWithLifecycle()
            ReportSheet(st, onDismiss = { sheet = null; vm.actions.resetReport() }) { r, n -> vm.actions.sendReport(s.target, s.id, r, n) }
        }
        is FeedSheet.Appeal -> {
            val st by vm.actions.appeal.collectAsStateWithLifecycle()
            AppealSheet(st, onDismiss = { sheet = null; vm.actions.resetAppeal() }) { n -> vm.actions.sendAppeal("post", s.post.id, n) { vm.markAppealed(s.post.id) } }
        }
        FeedSheet.Mutes -> {
            val m by vm.mutes.collectAsStateWithLifecycle()
            MutesSheet(m, onDismiss = { sheet = null }, onRetry = { vm.openMutes() }, onRestore = { vm.unmute(it) })
        }
        FeedSheet.Composer -> {
            val c by vm.composer.collectAsStateWithLifecycle()
            LaunchedEffect(c.done) { if (c.done) { sheet = null; vm.closeComposer() } }
            ComposerSheet(c, ui.topics, onDismiss = { sheet = null; vm.closeComposer() }, onEdit = vm::editDraft, onDiscard = vm::discardDraft,
                onUpload = vm::uploadPic, onRemovePic = vm::removePic, onSubmit = vm::submitPost)
        }
        null -> Unit
    }
}

/** the feed is off for this viewer: the switch, or an account outside the preview list (404) */
@Composable
fun Unavailable() {
    Empty(SivaIcons.Chat, tr("Мұндай бет жоқ.", "Такой страницы нет.", "There is no such page.") + "\n" +
        tr("Студент ағыны бұл аккаунтқа әлі ашылмаған.", "Студенческая лента для этого аккаунта пока не открыта.", "The student feed is not open for this account yet."),
        Modifier.testTag("sf-off"))
}

/** the web's ErrorState: a title by kind, the server's message, «Қайталау» */
@Composable
fun ErrorBox(e: kz.siva.app.net.ApiException, retry: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.r)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(16.dp).testTag("sf-error"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(when {
            e.offline -> tr("Интернет жоқ", "Нет интернета", "No internet")
            e.status >= 500 -> tr("Сервер уақытша істемей тұр", "Сервер временно не работает", "The server is temporarily down")
            e.unauthorized -> tr("Кіру мерзімі бітті", "Сессия истекла", "Session expired")
            else -> tr("Жүктелмеді", "Не загрузилось", "Did not load")
        }, color = c.text, style = MaterialTheme.typography.titleMedium)
        Text(e.message, color = c.muted, style = MaterialTheme.typography.bodySmall)
        SButton(tr("Қайталау", "Повторить", "Retry"), retry, kind = BtnKind.Ghost)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedBody(ui: FeedUi, vm: SocialFeedViewModel, offlineProbe: Boolean, need: () -> Boolean, onOpenPost: (String) -> Unit, onOpenWeb: (String) -> Unit,
                     onSignIn: () -> Unit, openSheet: (FeedSheet) -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    val prod = LocalAppEnv.current.prodApi
    val pollBusy by vm.actions.pollBusy.collectAsStateWithLifecycle()
    val state = rememberLazyListState()
    val cur = ui.list
    val forYou = ui.topic == "foryou"

    // the next page when the end of the list comes into view (the button stays for after an error)
    LaunchedEffect(state, cur?.key, cur?.next, ui.paused) {
        if (cur?.next == null || ui.paused) return@LaunchedEffect
        snapshotFlow { val li = state.layoutInfo; (li.visibleItemsInfo.lastOrNull()?.index ?: 0) >= li.totalItemsCount - 3 }
            .distinctUntilChanged().collect { near -> if (near) vm.loadMore() }
    }
    // the impression log: the post cards at least half on screen (or half of the screen for a tall card)
    LaunchedEffect(state, cur?.session) {
        if (cur?.session == null) return@LaunchedEffect
        snapshotFlow {
            val li = state.layoutInfo
            val view = li.viewportEndOffset - li.viewportStartOffset
            li.visibleItemsInfo.filter { (it.key as? String)?.startsWith("p:") == true }.filter { i ->
                val top = maxOf(i.offset, li.viewportStartOffset); val bottom = minOf(i.offset + i.size, li.viewportEndOffset)
                val shown = (bottom - top).coerceAtLeast(0)
                i.size > 0 && (shown * 2 >= i.size || shown * 2 >= view)
            }.map { (it.key as String).removePrefix("p:") }.toSet()
        }.distinctUntilChanged().collect { vm.visibleNow(it) }
    }

    PullToRefreshBox(isRefreshing = ui.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("sf-list"), state = state, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("compose") {
                if (ui.writable) SButton(tr("Пост жазу", "Написать пост", "Write a post"), { if (need()) { vm.openComposer(); openSheet(FeedSheet.Composer) } },
                    Modifier.fillMaxWidth().testTag("sf-compose"), icon = SivaIcons.Edit)
                else Notice(tr("Ағынға жазу уақытша тоқтатылды. Оқуға болады — сәлден соң қайта келіңіз.", "Публикация в ленте временно приостановлена. Читать можно — загляните чуть позже.",
                    "Posting to the feed is paused for now. You can read — come back a bit later."), Modifier.testTag("sf-paused"))
            }
            if (offlineProbe || cur?.cached == true) item("offline") {
                Notice(cur?.error?.message ?: tr("Сақталған көшірме", "Сохранённая копия", "Saved copy"), Modifier.testTag("sf-offline"))
            }
            item("chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ui.rec) item { Chip(tr("Сен үшін", "Для вас", "For you"), forYou, { vm.pickTopic("foryou") }) }
                    item { Chip(tr("Ортақ", "Общая", "Common"), ui.topic == "all", { vm.pickTopic("all") }, Modifier.testTag("sf-tab-all")) }
                    item { Chip(tr("Жазылғандар", "Подписки", "Following"), ui.topic == "following", { if (need()) vm.pickTopic("following") }) }
                    items(ui.topics, key = { it.slug }) { t -> Chip(topicTitle(t, lang), ui.topic == t.slug, { vm.pickTopic(t.slug) }) }
                }
            }
            item("sortbar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!forYou) {
                            Chip(tr("Ыстық", "Горячее", "Hot"), ui.sort == "hot", { vm.setSort("hot") })
                            Chip(tr("Жаңа", "Новое", "New"), ui.sort == "new", { vm.setSort("new") })
                            Chip(tr("Үздік", "Лучшее", "Top"), ui.sort == "top", { vm.setSort("top") })
                        }
                        Spacer(Modifier.weight(1f))
                        if (ui.signedIn) LinkButton(tr("Жасырылғандар", "Скрытые", "Hidden"), { vm.openMutes(); openSheet(FeedSheet.Mutes) })
                    }
                    if (!forYou && ui.sort == "top") Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip(tr("Тәулік", "Сутки", "Day"), ui.period == "day", { vm.setPeriod("day") })
                        Chip(tr("Апта", "Неделя", "Week"), ui.period == "week", { vm.setPeriod("week") })
                        Chip(tr("Ай", "Месяц", "Month"), ui.period == "month", { vm.setPeriod("month") })
                        Chip(tr("Барлық уақыт", "Всё время", "All time"), ui.period == "all", { vm.setPeriod("all") })
                    }
                    if (forYou && cur != null && cur.error == null && !cur.personalized) Column {
                        Notice(tr("Жекелендірілген ұсыныстар өшірулі, сондықтан мұнда жалпы лента көрсетіледі.", "Персональные рекомендации выключены, поэтому здесь показана общая лента.",
                            "Personal recommendations are off, so the common feed is shown here."))
                        LinkButton(tr("Баптауларда қосу", "Включить в настройках", "Turn on in settings"), { onOpenWeb("/settings?s=privacy") })
                    }
                }
            }
            ui.topics.firstOrNull { it.slug == ui.topic }?.let { t ->
                item("topicbar") {
                    val shape = RoundedCornerShape(Radii.r)
                    Row(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(topicTitle(t, lang), color = c.text, style = MaterialTheme.typography.titleSmall)
                            Text(lang.t("${t.postCount} жазба", "Записей: ${t.postCount}", "${t.postCount} posts"), color = c.muted, style = MaterialTheme.typography.labelSmall)
                        }
                        if (t.followed) SButton(lang.t("Жазылдыңыз", "Вы подписаны", "Following"), { if (need()) vm.follow(t) }, kind = BtnKind.Ghost, icon = SivaIcons.Check)
                        else SButton(lang.t("Жазылу", "Подписаться", "Follow"), { if (need()) vm.follow(t) }, kind = BtnKind.Secondary, icon = SivaIcons.Plus)
                    }
                }
            }
            when {
                cur == null -> item("loading") { Loading(Modifier.testTag("sf-loading")) }
                cur.off -> item("off") { Unavailable() }
                cur.error != null && !cur.cached -> item("error") { ErrorBox(cur.error) { vm.reload() } }
                cur.posts.isEmpty() -> item("empty") {
                    Empty(SivaIcons.Chat, if (ui.topic == "following") tr("Жазылған тақырыптарда әзірге жазба жоқ.", "В ваших подписках пока нет записей.", "No posts in the topics you follow yet.")
                        else tr("Әзірге жазба жоқ. Бірінші болып жазыңыз.", "Пока нет записей. Напишите первым.", "No posts yet. Be the first to write."), Modifier.testTag("sf-empty"),
                        action = { if (ui.writable) SButton(tr("Пост жазу", "Написать пост", "Write a post"), { if (need()) { vm.openComposer(); openSheet(FeedSheet.Composer) } }, kind = BtnKind.Secondary) })
                }
                else -> items(cur.posts, key = { "p:" + it.id }) { p ->
                    if (cur.personalized && p.id in ui.hidden) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.r)).border(1.dp, c.line, RoundedCornerShape(Radii.r)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Жазба жасырылды. Мұндайлар азырақ ұсынылады.", "Запись скрыта. Такие будут предлагаться реже.", "Post hidden. Posts like this will be suggested less."),
                                color = c.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            LinkButton(tr("Қайтару", "Вернуть", "Undo"), { vm.hide(p.id, false) })
                        }
                    } else PostCard(p, ui.variant, ui.signedIn, ui.writable, pollBusy == p.id, detail = false, cb = PostCallbacks(
                        onOpen = { onOpenPost(p.id) },
                        onTopic = { vm.pickTopic(it) },
                        onReact = { a -> if (need()) vm.react(p, a) },
                        onMenu = { openSheet(FeedSheet.Menu(p)) },
                        onComments = { onOpenPost(p.id) },
                        onShare = { platform.share((p.title?.ifBlank { null } ?: p.author.name) + " — SIVA\n" + postUrl(prod, p.id)) },
                        onPollVote = { o -> if (need()) vm.pollVote(p, o) },
                        onAppeal = { vm.actions.resetAppeal(); openSheet(FeedSheet.Appeal(p)) },
                        onSignIn = onSignIn,
                        onOpened = { vm.opened(p.id) },
                    ))
                }
            }
            if (cur?.next != null && !cur.cached) item("more") {
                SButton(if (ui.loadingMore) tr("Жүктеліп жатыр…", "Загрузка…", "Loading…") else tr("Тағы көрсету", "Показать ещё", "Show more"), { vm.loadMore() },
                    Modifier.fillMaxWidth().testTag("sf-more"), kind = BtnKind.Ghost, enabled = !ui.loadingMore)
            }
        }
    }
}
