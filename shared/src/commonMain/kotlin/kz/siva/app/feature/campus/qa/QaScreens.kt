package kz.siva.app.feature.campus.qa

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.ChipRow
import kz.siva.app.feature.campus.ConfirmDialog
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.ErrorText
import kz.siva.app.feature.campus.LabeledCheck
import kz.siva.app.feature.campus.ReportApi
import kz.siva.app.feature.campus.ReportDialog
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.TextRules
import kz.siva.app.feature.campus.agoDays
import kz.siva.app.feature.campus.reportText
import kz.siva.app.feature.campus.daysSince
import kz.siva.app.feature.campus.Acct
import kz.siva.app.feature.campus.acct
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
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
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
private fun HonestyRule() {
    Text(tr("Академиялық адалдық: емтихан не бақылау кезінде тапсырма жауаптарын жарияламаңыз. Модераторлар мұндай тақырыпты жабады.",
        "Академическая честность: не публикуйте ответы во время экзамена или контрольной. Модераторы закрывают такие темы.",
        "Academic honesty: do not post answers during an exam or a test. Moderators close such threads."),
        style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
}

/**
 * One entry for every Q&A view of the web (`qa`, `qa:s:<subject>`, `qa:new[:<subject>]`, `qa:<n>`): [prm] is the part
 * after `qa:`. [onOpen] receives a route built with [CampusRoutes.qa].
 */
@Composable
fun QaScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    when (val r = parseQaRoute(prm)) {
        QaRoute.Home -> QaListScreen("", onBack, onOpen, onSignIn)
        is QaRoute.Board -> QaListScreen(r.subject, onBack, onOpen, onSignIn)
        is QaRoute.New -> QaAskScreen(r.subject, onBack, onOpen, onSignIn)
        is QaRoute.Question -> QaThreadScreen(r.id, onBack, onOpen, onSignIn)
    }
}

private fun ask(subject: String) = CampusRoutes.qa(if (subject.isEmpty()) "new" else "new:$subject")

@Composable
private fun QaListScreen(subject: String, onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: QaListViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val more by vm.nextBefore.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    var q by remember { mutableStateOf("") }
    LaunchedEffect(subject) { vm.setSubject(subject) }
    val hasFaculty = !me?.user?.faculty.isNullOrBlank()
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сұрақ-жауап", "Вопросы и ответы", "Q&A"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (subject.isNotEmpty()) item {
                SCard(Modifier.fillMaxWidth()) {
                    Text(tr("Пән", "Предмет", "Subject"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
                    Text(subject, style = MaterialTheme.typography.titleLarge, color = Siva.c.text)
                }
            }
            item { SButton(tr("Сұрақ қою", "Задать вопрос", "Ask a question"), { onOpen(ask(subject)) }, Modifier.fillMaxWidth(), icon = SivaIcons.Plus) }
            item {
                SField(q, { q = it.take(64) }, tr("Сұрақтардан іздеу", "Поиск по вопросам", "Search questions"),
                    trailing = { IconButton({ vm.search(q) }) { SIcon(SivaIcons.Search, contentDescription = tr("Іздеу", "Искать", "Search")) } })
            }
            item {
                ChipRow {
                    if (hasFaculty) {
                        Chip(tr("Менің факультетім", "Мой факультет", "My faculty"), !f.facultyAll, { vm.setFacultyAll(false) })
                        Chip(tr("Бүкіл университет", "Весь университет", "Whole university"), f.facultyAll, { vm.setFacultyAll(true) })
                    }
                    Chip(tr("Шешілмегендер", "Без решения", "Unsolved"), f.openOnly, { vm.toggleOpen() })
                }
            }
            st.error?.let { e -> item { ErrorLine(e) } }
            val list = st.data
            if (list == null) { if (st.error == null) item { Loading() } }
            else if (list.isEmpty()) item {
                Empty(SivaIcons.Qa, if (subject.isNotEmpty()) tr("Бұл пән бойынша әзірге сұрақ жоқ.", "По этому предмету пока нет вопросов.", "No questions on this subject yet.")
                    else tr("Әзірге сұрақ жоқ.", "Пока нет вопросов.", "No questions yet."),
                    action = { SButton(tr("Бірінші сұрақ", "Первый вопрос", "The first question"), { onOpen(ask(subject)) }, kind = BtnKind.Secondary) })
            } else {
                items(list, key = { it.id }) { x ->
                    val badge: (@Composable RowScope.() -> Unit)? = when {
                        x.acceptedAnswerId != null -> { { Tag(tr("Шешілді", "Решено", "Solved"), 2) } }
                        x.locked -> { { Tag(tr("Жабық", "Закрыто", "Closed")) } }
                        else -> null
                    }
                    RowItem(x.title, icon = SivaIcons.Qa,
                        sub = listOf(x.subject, tr("${x.answers} жауап", "ответов: ${x.answers}", "${x.answers} answers"), agoDays(daysSince(x.createdAt), lang)).joinToString(" · "),
                        onClick = { onOpen(CampusRoutes.qa(x.id.toString())) }, trailing = badge)
                }
                if (more != null) item { SButton(tr("Тағы көрсету", "Показать ещё", "Show more"), { vm.loadMore() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
            }
            item { HonestyRule() }
        }
    }
}

@Composable
private fun QaAskScreen(subject: String, onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: QaAskViewModel = koinViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val f by vm.form.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    LaunchedEffect(subject) { vm.init(subject) }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сұрақ қою", "Задать вопрос", "Ask a question"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item {
                SignInCard(tr("Сұрақ қою үшін кіріңіз. Курстастарыңыздан аноним түрде де сұрай аласыз.",
                    "Чтобы задать вопрос, войдите. Можно спросить однокурсников и анонимно.",
                    "Sign in to ask. You can also ask your classmates anonymously."), onSignIn)
            } else {
                val problem = f.problem()
                val titleLen = TextRules.len(f.title)
                item { Text(tr("Жақсы сұрақ", "Хороший вопрос", "A good question"), style = MaterialTheme.typography.titleMedium, color = Siva.c.text) }
                item {
                    Text(listOf(
                        tr("Тақырыпта мәселені бір сөйлеммен айтыңыз.", "В заголовке опишите проблему одним предложением.", "Describe the problem in one sentence in the title."),
                        tr("Не істеп көргеніңізді және қай жерде тұрып қалғаныңызды жазыңыз.", "Напишите, что уже пробовали и где застряли.", "Write what you have tried and where you got stuck."),
                        tr("Тегтер сұрақты табуға көмектеседі.", "Теги помогают найти вопрос.", "Tags help others find the question."),
                        tr("Емтихан кезінде жауап жарияламаңыз.", "Не публикуйте ответы во время экзамена.", "Do not post answers during an exam."),
                    ).joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                }
                item { SField(f.subject, { v -> vm.edit { it.copy(subject = v.take(QaLimits.SUBJECT)) } }, tr("Пән", "Предмет", "Subject")) }
                item {
                    SField(f.title, { v -> vm.edit { it.copy(title = v.take(QaLimits.TITLE)) } }, tr("Сұрақ", "Вопрос", "Question"),
                        placeholder = tr("Мысалы: Туындыны қалай табамыз?", "Например: как найти производную?", "For example: how do I find a derivative?"))
                }
                item { Text("$titleLen / ${QaLimits.TITLE}", style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                item {
                    SField(f.body, { v -> vm.edit { it.copy(body = v.take(QaLimits.BODY)) } }, tr("Толығырақ (міндетті емес)", "Подробнее (необязательно)", "Details (optional)"),
                        singleLine = false, minLines = 4)
                }
                item {
                    SField(f.tags, { v -> vm.edit { it.copy(tags = v.take(140)) } }, tr("Тегтер (5-ке дейін, үтірмен)", "Теги (до 5, через запятую)", "Tags (up to 5, comma separated)"),
                        placeholder = tr("туынды, емтихан", "производная, экзамен", "derivative, exam"))
                }
                val faculty = me?.user?.faculty
                if (!faculty.isNullOrBlank()) item {
                    LabeledCheck(tr("Тек менің факультетім ($faculty)", "Только мой факультет ($faculty)", "Only my faculty ($faculty)"), f.facultyOnly) { v -> vm.edit { it.copy(facultyOnly = v) } }
                }
                item { LabeledCheck(tr("Курстастарға атымды көрсетпеу (модераторлар көреді)", "Не показывать имя однокурсникам (модераторы видят)", "Hide my name from classmates (moderators can see it)"), f.anonymous) { v -> vm.edit { it.copy(anonymous = v) } } }
                item { LabeledCheck(tr("Бұл емтихан не бақылау тапсырмасының жауабын сұрау емес", "Это не просьба дать ответы на экзамен или контрольную", "This is not a request for exam or test answers"), f.honesty) { v -> vm.edit { it.copy(honesty = v) } } }
                if (problem.isNotEmpty()) item { ErrorText(ruleText(problem)) }
                item { ErrorText(err) }
                item {
                    SButton(tr("Жариялау", "Опубликовать", "Publish"), { vm.submit { id -> onOpen(CampusRoutes.qa(id.toString())) } }, Modifier.fillMaxWidth(), enabled = f.canSend(), loading = busy)
                }
                item { HonestyRule() }
            }
        }
    }
}

@Composable
private fun ruleText(code: String): String = when (code) {
    "bad_tags" -> tr("Тегтер: 2-24 таңба, 5-ке дейін.", "Теги: 2-24 символа, не больше 5.", "Tags: 2-24 characters, at most 5.")
    else -> tr("Телефон мен @аккаунтты мәтінге жазбаңыз.", "Не пишите телефон и @аккаунт в тексте.", "Do not put a phone number or an @handle in the text.")
}

@Composable
private fun QaThreadScreen(id: Long, onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: QaThreadViewModel = koinViewModel(), reports: ReportApi = koinInject()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val answerErr by vm.answerError.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    var body by remember { mutableStateOf("") }
    var anon by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val acct = vm.session.acct()
    val delQuestion = tr("Сұрақты өшіру керек пе?", "Удалить вопрос?", "Delete the question?")
    val delAnswer = tr("Жауапты өшіру керек пе?", "Удалить ответ?", "Delete the answer?")
    LaunchedEffect(id) { vm.open(id) }
    val detail = st.data
    LaunchedEffect(deleted) { if (deleted) onOpen(CampusRoutes.qa(if (detail != null) "s:" + detail.question.subject else "")) }
    // a vote or any write asks a signed-out student to sign in first, as the site's useNeedAccount does
    fun need(): Boolean { if (acct == Acct.Ready) return true; onSignIn(); return false }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сұрақ", "Вопрос", "Question"), onBack = onBack)
        if (detail == null) {
            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { if (st.error != null) ErrorLine(st.error) else Loading() }
            }
        } else {
            val q = detail.question
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    SCard(Modifier.fillMaxWidth()) {
                        LinkButton(q.subject, { onOpen(CampusRoutes.qa("s:" + q.subject)) })
                        Text(q.title, style = MaterialTheme.typography.titleLarge, color = Siva.c.text)
                        if (q.body.isNotBlank()) SelectionContainer { Text(q.body, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text, modifier = Modifier.padding(top = 8.dp)) }
                        if (q.tags.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { q.tags.forEach { Tag("#$it") } }
                        Text(listOfNotNull(
                            if (q.anonymous) tr("Аноним", "Аноним", "Anonymous") else q.author?.name ?: tr("Студент", "Студент", "Student"),
                            if (q.facultyOnly) tr("Факультет ішінде", "Внутри факультета", "Within the faculty") else null,
                            agoDays(daysSince(q.createdAt), lang),
                        ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 8.dp))
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SButton("${q.score}", { if (need()) vm.vote("question", q.id, q.voted) }, kind = if (q.voted) BtnKind.Secondary else BtnKind.Ghost, icon = SivaIcons.Check, enabled = !q.mine)
                            if (q.mine) SButton(tr("Өшіру", "Удалить", "Delete"), { confirm = delQuestion to { vm.deleteQuestion() } }, kind = BtnKind.Ghost)
                        }
                        if (!q.mine) LinkButton(tr("Шағымдану", "Пожаловаться", "Report"), { if (need()) report = "qa_question" to q.id }, color = Siva.c.muted)
                    }
                }
                msg?.let { m -> item { ErrorText(m) } }
                if (q.locked) item {
                    Notice(listOfNotNull(tr("Тақырып модератормен жабылған", "Тема закрыта модератором", "The thread is closed by a moderator"), q.lockedReason).joinToString("\n"), danger = true)
                }
                item { SectionHead(tr("Жауаптар (${detail.answers.size})", "Ответы (${detail.answers.size})", "Answers (${detail.answers.size})")) }
                if (detail.answers.isEmpty()) item {
                    Text(tr("Әзірге жауап жоқ. Бірінші болып көмектесіңіз.", "Пока нет ответов. Помогите первым.", "No answers yet. Be the first to help."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                }
                items(detail.answers, key = { it.id }) { a ->
                    SCard(Modifier.fillMaxWidth(), border = if (a.accepted) Siva.c.ink[2] else Siva.c.line) {
                        if (a.accepted) Tag(tr("Шешілді", "Решение", "Solution"), 2, Modifier.padding(bottom = 6.dp))
                        SelectionContainer { Text(a.body, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text) }
                        Text(listOf(if (a.anonymous) tr("Аноним", "Аноним", "Anonymous") else a.author?.name ?: tr("Студент", "Студент", "Student"),
                            agoDays(daysSince(a.createdAt), lang)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SButton("${a.score}", { if (need()) vm.vote("answer", a.id, a.voted) }, kind = if (a.voted) BtnKind.Secondary else BtnKind.Ghost, icon = SivaIcons.Check, enabled = !a.mine)
                            if (q.mine && q.status == "active") {
                                if (a.accepted) SButton(tr("Белгіні алу", "Снять отметку", "Remove mark"), { vm.accept(null) }, kind = BtnKind.Ghost)
                                else SButton(tr("Шешім деп белгілеу", "Отметить решением", "Mark as solution"), { vm.accept(a.id) }, kind = BtnKind.Secondary)
                            }
                            if (a.mine) SButton(tr("Өшіру", "Удалить", "Delete"), { confirm = delAnswer to { vm.deleteAnswer(a.id) } }, kind = BtnKind.Ghost)
                        }
                        if (!a.mine) LinkButton(tr("Шағымдану", "Пожаловаться", "Report"), { if (need()) report = "qa_answer" to a.id }, color = Siva.c.muted)
                    }
                }
                if (!q.locked && q.status == "active") item {
                    if (acct != Acct.Ready) SignInCard(tr("Жауап беру үшін кіріңіз.", "Чтобы ответить, войдите.", "Sign in to answer."), onSignIn)
                    else SCard(Modifier.fillMaxWidth()) {
                        val n = TextRules.len(body)
                        val contact = TextRules.hasPhoneOrHandle(body)
                        SField(body, { body = it.take(QaLimits.ANSWER) }, tr("Сіздің жауабыңыз", "Ваш ответ", "Your answer"), singleLine = false, minLines = 3)
                        LabeledCheck(tr("Атымды көрсетпеу", "Не показывать имя", "Hide my name"), anon) { anon = it }
                        if (contact) ErrorText(ruleText("has_contact"))
                        ErrorText(answerErr)
                        SButton(tr("Жауап беру", "Ответить", "Answer"), { vm.answer(body, anon) { body = "" } }, Modifier.fillMaxWidth(), enabled = n >= 2 && !contact, loading = busy)
                    }
                }
                item { HonestyRule() }
            }
        }
    }
    report?.let { (kind, rid) -> ReportDialog(onDismiss = { report = null }) { r, t -> reports.send(kind, rid.toString(), reportText(r, t, lang)); null } }
    confirm?.let { (text, run) -> ConfirmDialog(text, { run() }, { confirm = null }) }
}
