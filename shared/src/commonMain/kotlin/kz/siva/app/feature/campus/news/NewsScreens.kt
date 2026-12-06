package kz.siva.app.feature.campus.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.Acct
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.ChipRow
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.acct
import kz.siva.app.feature.campus.agoDays
import kz.siva.app.feature.campus.daysSince
import kz.siva.app.logic.WebRoutes
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

private val title @Composable get() = tr("Университет жаңалықтары", "Новости университета", "University news")

/**
 * One entry for `campus` (the feed), `campus:t:<topic>` and `campus:<n>` (a post): [prm] is the part after `campus:`. Read only: writing a
 * post, an answer or a vote needs a confirmed student status and stays on the site, reached through [onOpenWeb].
 */
@Composable
fun CampusNewsScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    when (val r = parseCampusRoute(prm)) {
        is CampusRoute.Feed -> FeedScreen(r.topic, onBack, onOpen, onOpenWeb, onSignIn)
        is CampusRoute.Post -> PostScreen(r.id, onBack, onOpen, onOpenWeb, onSignIn)
        CampusRoute.Bad -> Column(Modifier.fillMaxSize()) { TopBar(title, onBack = onBack); Empty(SivaIcons.Megaphone, tr("Бет табылмады", "Страница не найдена", "Page not found"), Modifier.padding(16.dp)) }
    }
}

@Composable
private fun authorName(anonymous: Boolean, name: String?, id: Long?): String =
    (name ?: if (anonymous) tr("Аноним студент", "Анонимный студент", "Anonymous student") else tr("Студент", "Студент", "Student")) + (if (id != null) " · id $id" else "")

@Composable
private fun PrivacyNote() = Text(tr("Лента тек сіздің университетіңіздің студенттеріне көрінеді. «Аноним» басқа студенттерден атыңызды жасырады, бірақ автор сақталады және модераторларға көрінеді. Жеке хабарлар жоқ.",
    "Лента видна только студентам вашего университета. «Аноним» скрывает имя от других студентов, но автор сохраняется и виден модераторам. Личных сообщений нет.",
    "The feed is visible only to students of your university. \"Anonymous\" hides your name from other students, but the author is kept and visible to moderators. There are no private messages."),
    style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)

@Composable
private fun PostRow(p: CampusPost, onClick: () -> Unit) {
    val lang = LocalLang.current
    val badge: (@Composable RowScope.() -> Unit) = { Tag("${p.score}") }
    RowItem(p.title, icon = when (p.kind) { "poll" -> SivaIcons.Survey; "discussion" -> SivaIcons.Chat; else -> SivaIcons.Qa },
        sub = listOf(kindLabel(p.kind, lang), topicLabel(p.topic, lang), authorName(p.anonymous, p.author?.name, p.authorId), tr("${p.answers} жауап", "ответов: ${p.answers}", "${p.answers} answers"), agoDays(daysSince(p.createdAt), lang)).joinToString(" · "),
        onClick = onClick, trailing = badge)
}

@Composable
private fun FeedScreen(topic0: String, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit, onSignIn: () -> Unit, vm: CampusFeedViewModel = koinViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val feed by vm.feed.collectAsStateWithLifecycle()
    val posts by vm.posts.collectAsStateWithLifecycle()
    val more by vm.hasMore.collectAsStateWithLifecycle()
    val topic by vm.topic.collectAsStateWithLifecycle()
    val top by vm.top.collectAsStateWithLifecycle()
    val news by vm.announcements.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    LaunchedEffect(acct, topic0) { if (acct == Acct.Ready) vm.start(topic0) }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val m = me.data
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { SignInCard(tr("Кампус сұрақтары тек өз университетіңіздің студенттеріне ашық. Оқу үшін кіріңіз.", "Вопросы кампуса открыты только студентам вашего университета. Войдите, чтобы читать.", "Campus questions are open only to students of your university. Sign in to read."), onSignIn) }
            else if (me.error != null) item { ErrorLine(me.error) }
            else if (m == null) item { Loading() }
            else if (!m.member || m.block == "no_university") item {
                SCard(Modifier.fillMaxWidth()) {
                    Text(tr("Кампус сұрақтарын оқу үшін профильде университетіңізді көрсетіңіз.", "Чтобы читать вопросы кампуса, укажите университет в профиле.", "To read campus questions, set your university in the profile."), style = MaterialTheme.typography.bodyMedium, color = Siva.c.text)
                    SButton(tr("Профильді толтыру", "Заполнить профиль", "Fill in the profile"), { onOpen(CampusRoutes.PROFILE_UNIVERSITY) }, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("campus-set-university"))
                }
            } else {
                if (news.isNotEmpty()) {
                    item { SectionHead(tr("Ресми хабарландырулар", "Официальные объявления", "Official announcements")) }
                    items(news, key = { it.id }) { a ->
                        SCard(Modifier.fillMaxWidth()) {
                            ChipRow { Tag(tr("Университеттен ресми", "Официально от университета", "Official, from the university"), 2); Tag(a.university) }
                            Text(lt(a.title), style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
                            SelectionContainer { Text(lt(a.body), style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 4.dp)) }
                            Text(a.publishedAt.take(10) + (a.until?.let { u -> " · " + tr("дейін", "до", "until") + " " + u } ?: ""), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted, modifier = Modifier.padding(top = 4.dp))
                            if (a.url.isNotBlank()) SButton(tr("Толығырақ", "Подробнее", "Read more"), { platform.openUrl(a.url) }, Modifier.padding(top = 6.dp), kind = BtnKind.Ghost, icon = SivaIcons.Ext)
                        }
                    }
                }
                item {
                    if (m.canPost) SButton(tr("Жазу — сайтта", "Написать — на сайте", "Write on the website"), { onOpenWeb(WebRoutes.pathOf("campus")) }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary, icon = SivaIcons.Ext)
                    else Notice(if (m.block == "blocked") tr("Аккаунтыңыз шектелген: жазу уақытша жабық.", "Ваш аккаунт ограничен: писать временно нельзя.", "Your account is restricted: writing is closed for now.")
                        else tr("Жазу үшін студент мәртебесін растаңыз. Оқуға болады.", "Чтобы писать, подтвердите статус студента. Читать можно.", "Confirm your student status to write. You can read."))
                }
                item {
                    ChipRow {
                        Chip(tr("Барлығы", "Все", "All") + " " + (feed.data?.total ?: ""), topic.isEmpty(), { vm.setTopic("") })
                        CampusTopics.forEach { (k, _) -> Chip(topicLabel(k, lang) + " " + (feed.data?.topics?.get(k) ?: 0), topic == k, { vm.setTopic(k) }) }
                    }
                }
                item { ChipRow { Chip(tr("Жаңалары", "Новые", "New"), !top, { vm.setTop(false) }); Chip(tr("Үздіктері", "Лучшие", "Top"), top, { vm.setTop(true) }) } }
                feed.error?.let { e -> item { ErrorLine(e) } }
                val pinned = if (topic.isEmpty()) feed.data?.pinned else null
                if (pinned != null) {
                    item { SectionHead(tr("Күн посты", "Пост дня", "Post of the day")) }
                    item { PostRow(pinned) { onOpen(CampusRoutes.campus(pinned.id.toString())) } }
                }
                val list = posts.filter { it.id != pinned?.id }
                if (feed.data == null) { if (feed.error == null) item { Loading() } }
                else if (list.isEmpty() && pinned == null) item {
                    Empty(SivaIcons.Users, if (topic.isNotEmpty()) tr("Бұл тақырыпта әзірге жазба жоқ.", "В этой теме пока нет записей.", "No posts on this topic yet.")
                        else tr("Әзірге ешкім сұрамады. Жатақхана, кесте, асхана туралы бірінші болып сұраңыз.", "Пока никто не спрашивал. Спросите первым — про общежитие, расписание, столовую.", "Nobody has asked yet. Be the first: dorm, schedule, canteen."))
                } else items(list, key = { it.id }) { p -> PostRow(p) { onOpen(CampusRoutes.campus(p.id.toString())) } }
                if (more && list.isNotEmpty()) item { SButton(tr("Тағы көрсету", "Показать ещё", "Show more"), { vm.more() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
                item { PrivacyNote() }
            }
        }
    }
}

@Composable
private fun PostScreen(id: Long, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit, onSignIn: () -> Unit, vm: CampusPostViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    LaunchedEffect(id, acct) { if (acct == Acct.Ready) vm.open(id) }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val d = st.data
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { SignInCard(tr("Кампус сұрақтары тек өз университетіңіздің студенттеріне ашық. Оқу үшін кіріңіз.", "Вопросы кампуса открыты только студентам вашего университета. Войдите, чтобы читать.", "Campus questions are open only to students of your university. Sign in to read."), onSignIn) }
            else if (d == null) item {
                if (st.error?.code == "not_found") Empty(SivaIcons.Megaphone, tr("Жазба табылмады", "Запись не найдена", "Post not found")) else if (st.error != null) ErrorLine(st.error) else Loading()
            } else {
                val p = d.post
                item {
                    SCard(Modifier.fillMaxWidth()) {
                        ChipRow { Tag(kindLabel(p.kind, lang), 0); Tag(topicLabel(p.topic, lang)) }
                        Text(p.title, style = MaterialTheme.typography.titleLarge, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
                        if (p.body.isNotBlank()) SelectionContainer { Text(p.body, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp)) }
                        Text(listOf(authorName(p.anonymous, p.author?.name, p.authorId), agoDays(daysSince(p.createdAt), lang), "${p.score}").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
                        if (p.editedByMod) Text(tr("Модератор өзгерткен", "Изменено модератором", "Edited by a moderator"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
                    }
                }
                p.poll?.let { poll ->
                    item {
                        SCard(Modifier.fillMaxWidth()) {
                            val shows = pollShowsResults(poll)
                            poll.options.forEach { o ->
                                Text(o.label + if (shows) " · ${pollPercent(o.votes, poll.total)}% (${o.votes ?: 0})" + (if (poll.myVote == o.idx) " · " + tr("сіздің дауысыңыз", "ваш голос", "your vote") else "") else "", style = MaterialTheme.typography.bodyMedium, color = Siva.c.text, modifier = Modifier.padding(vertical = 3.dp))
                            }
                            Text(if (pollClosed(poll)) tr("Сауалнама жабылды", "Опрос закрыт", "The poll is closed") else tr("Ашық · ${poll.closesAt.take(10)} дейін", "Открыт · до ${poll.closesAt.take(10)}", "Open until ${poll.closesAt.take(10)}"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
                            if (!shows && !pollClosed(poll)) SButton(tr("Дауыс беру — сайтта", "Голосовать — на сайте", "Vote on the website"), { onOpenWeb(WebRoutes.pathOf("campus:${p.id}")) }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = BtnKind.Secondary, icon = SivaIcons.Ext)
                        }
                    }
                }
                if (p.kind != "poll") {
                    item { SectionHead(tr("Жауаптар (${d.answers.size})", "Ответы (${d.answers.size})", "Answers (${d.answers.size})")) }
                    if (d.answers.isEmpty()) item { Text(tr("Әзірге жауап жоқ.", "Пока нет ответов.", "No answers yet."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                    items(d.answers, key = { it.id }) { a ->
                        SCard(Modifier.fillMaxWidth(), border = if (a.best) Siva.c.ink[2] else Siva.c.line) {
                            if (a.best) Tag(tr("Үздік жауап", "Лучший ответ", "Best answer"), 2, Modifier.padding(bottom = 6.dp))
                            SelectionContainer { Text(a.body, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text) }
                            Text(listOf(authorName(a.anonymous, a.author?.name, a.authorId), agoDays(daysSince(a.createdAt), lang), "${a.score}").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                    item { SButton(tr("Жауап беру — сайтта", "Ответить — на сайте", "Answer on the website"), { onOpenWeb(WebRoutes.pathOf("campus:${p.id}")) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Ext) }
                }
            }
        }
    }
}
