package kz.siva.app.feature.quiz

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.urlEncode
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
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/* /quiz (components/quiz/catalog.tsx QuizCatalog) and /quiz/[id] · /quiz/s/[code] (QuizDetail). */

/**
 * The quiz library: «Шолу» (public, search, pages), «Менің» (own, drafts open the editor on the site), «Тарих»
 * (results → the stored result), «Тапсырма» (homework given to me / by me, FEATURE_QUIZHW).
 * [onOpenPath] gets site paths of other quiz pages (/quiz/12/play?attempt=5, /quiz/hw/CODE …): route them with
 * [QuizLinks.match]. [onOpenWeb] gets the pages that stay on the site (creating, editing).
 */
@Composable
fun QuizListScreen(
    onBack: () -> Unit,
    onOpenQuiz: (id: String) -> Unit,
    onJoin: () -> Unit,
    onOpenWeb: (path: String) -> Unit,
    onSignIn: () -> Unit,
    onOpenPath: (path: String) -> Unit = onOpenWeb,
    initialTab: String = "discover",
    vm: QuizListViewModel = koinViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(initialTab) { vm.start(initialTab) }
    LaunchedEffect(signedIn) { vm.refreshIfGated() }
    val tabs = buildList {
        add("discover" to tr("Шолу", "Обзор", "Explore"))
        add("mine" to tr("Менің", "Мои", "Mine"))
        add("history" to tr("Тарих", "История", "History"))
        if (vm.homeworkOn) add("homework" to tr("Тапсырма", "Задания", "Homework"))
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Квиздер", "Квизы", "Quizzes"), onBack = onBack)
        LazyColumn(Modifier.fillMaxSize().testTag("quiz-list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Біліміңді тексер", "Проверь свои знания", "Test your knowledge"), style = MaterialTheme.typography.headlineSmall, color = c.text)
                    Text(tr("Өз қарқыныңмен жаттық немесе достарыңмен бірге ойна.", "Тренируйся в своём темпе или играй вместе с друзьями.",
                        "Practise at your own pace or play together with friends."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SButton(tr("Квиз жасау", "Создать квиз", "Create a quiz"), { onOpenWeb("/quiz/new") }, icon = SivaIcons.Plus)
                        SButton(tr("Кодпен қосылу", "Войти по коду", "Join with a code"), onJoin, kind = BtnKind.Ghost)
                    }
                    RowItem(tr("Дайын тест", "Готовый тест", "Ready-made test"), sub = "Word, PDF, Excel", icon = SivaIcons.File, tone = 4,
                        onClick = { onOpenWeb("/quiz/new?ready=1") })
                    RowItem(tr("Конспектіден", "Из конспекта", "From notes"), sub = tr("Мәтіннен сұрақтар", "Вопросы из текста", "Questions from text"),
                        icon = SivaIcons.Spark, tone = 0, onClick = { onOpenWeb("/quiz/new?notes=1") })
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabs, key = { it.first }) { (k, label) -> Chip(label, ui.tab == k, { vm.selectTab(k) }, Modifier.testTag("quiz-tab-$k")) }
                }
            }
            if (ui.tab == "discover") item {
                OutlinedTextField(ui.query, vm::setQuery, Modifier.fillMaxWidth().testTag("quiz-search"), singleLine = true,
                    placeholder = { Text(tr("Квиз, пән…", "Квиз, предмет…", "Quiz, subject…"), color = c.muted) },
                    leadingIcon = { SIcon(SivaIcons.Search, tint = c.muted, size = 18.dp) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { vm.submitSearch() }),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(Radii.sm),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.primary, unfocusedBorderColor = c.lineStrong,
                        focusedContainerColor = c.surface, unfocusedContainerColor = c.surface))
            }
            val err = ui.error
            when {
                ui.needsAccount -> item { QuizAccountWall(onSignIn) }
                err != null -> item { QuizErrorBlock(err, onRetry = { vm.load() }, onSignIn = onSignIn) }
                ui.loading -> item { Loading() }
                ui.tab == "history" -> {
                    item { SectionHead(tr("Соңғы нәтижелер", "Последние результаты", "Recent results")) }
                    if (ui.history.isEmpty()) item { Empty(SivaIcons.History, tr("Әзірге нәтижелер жоқ.", "Пока нет результатов.", "No results yet.")) }
                    items(ui.history, key = { "a" + it.id }) { a ->
                        RowItem(a.quizTitle.ifEmpty { tr("Квиз", "Квиз", "Quiz") }, sub = "${a.percentage}% · ${QuizLogic.shortDate(a.createdAt, lang)}",
                            icon = SivaIcons.History, tone = 0, onClick = { onOpenPath("/quiz/${a.quizId}/play?attempt=${a.id}") })
                    }
                }
                ui.tab == "homework" -> {
                    val hw = ui.homework
                    if (!vm.homeworkOn || hw == null) item { Empty(SivaIcons.Cards, tr("Тапсырмалар әзірге қолжетімсіз.", "Задания пока недоступны.", "Homework is not available yet.")) }
                    else {
                        item { SectionHead(tr("Маған берілгендер", "Выданные мне", "Given to me")) }
                        if (hw.assigned.isEmpty()) item { Empty(SivaIcons.Cards, tr("Сізге тапсырма берілмеген.", "Вам не выдано заданий.", "No homework for you.")) }
                        items(hw.assigned, key = { "h" + it.id }) { h ->
                            val due = if (h.closed) tr("мерзімі өтті", "срок истёк", "closed") else tr("мерзімі ", "срок ", "due ") + QuizLogic.dueText(h.dueAt, lang)
                            val best = h.bestPercentage?.let { "$it%" } ?: tr("орындалмаған", "не выполнено", "not done")
                            RowItem(h.title, sub = listOf(listOfNotNull(h.subject.ifEmpty { null }, h.groupName?.ifEmpty { null }).joinToString(" · ")
                                .ifEmpty { tr("Тест-тапсырма", "Тест-задание", "Quiz homework") }, "$due · $best").joinToString("\n"),
                                icon = SivaIcons.Cards, tone = 3, onClick = { onOpenPath("/quiz/hw/${h.code}") })
                        }
                        item { SectionHead(tr("Мен бергендер", "Выданные мной", "Given by me")) }
                        if (hw.created.isEmpty()) item {
                            Notice(tr("Квиз бетінде «Үй тапсырмасы ретінде беру» батырмасы бар.", "На странице квиза есть кнопка «Выдать как домашнее задание».",
                                "The quiz page has a «Set as homework» button."))
                        }
                        items(hw.created, key = { "c" + it.id }) { h ->
                            val due = if (h.closed) tr("мерзімі өтті", "срок истёк", "closed") else tr("мерзімі ", "срок ", "due ") + QuizLogic.dueText(h.dueAt, lang)
                            RowItem(h.title, sub = (h.groupName?.ifEmpty { null } ?: tr("Сілтеме арқылы", "По ссылке", "By link")) + "\n" + due + " · " +
                                tr("орындағандар ${h.completed} / ${h.assigned}", "выполнили ${h.completed} / ${h.assigned}", "done ${h.completed} / ${h.assigned}"),
                                icon = SivaIcons.Chart, tone = 4, onClick = { onOpenPath("/quiz/homework/${h.id}") })
                        }
                    }
                }
                else -> {
                    if (ui.quizzes.isEmpty()) item {
                        Empty(SivaIcons.Cards, if (ui.search.isNotEmpty()) tr("Квиз табылмады. Басқа сөзбен іздеп көріңіз.", "Квизы не найдены. Попробуйте другое слово.",
                            "No quizzes found. Try another word.") else tr("Квиз табылмады. Жаңасын жасаңыз.", "Квизы не найдены. Создайте новый.", "No quizzes found. Create a new one."))
                    }
                    items(ui.quizzes, key = { "q" + it.id }) { q -> QuizCard(q) { if (q.isDraft) onOpenWeb("/quiz/${q.id}/edit") else onOpenQuiz(q.id.toString()) } }
                    if (ui.tab == "discover" && (ui.page > 0 || ui.hasMore)) item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (ui.page > 0) SButton(tr("Алдыңғы бет", "Предыдущая страница", "Previous page"), { vm.page(-1) }, kind = BtnKind.Ghost)
                            if (ui.hasMore) SButton(tr("Келесі бет", "Следующая страница", "Next page"), { vm.page(1) }, kind = BtnKind.Ghost)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizCard(q: QuizMeta, onClick: () -> Unit) {
    val c = Siva.c
    SCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Text(q.title, style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(q.subject.ifEmpty { tr("Квиз", "Квиз", "Quiz") } + if (q.isDraft) " · " + tr("Жоба", "Черновик", "Draft") else "",
            style = MaterialTheme.typography.labelMedium, color = c.muted)
        if (q.description.isNotBlank()) Text(q.description, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 3, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(6.dp))
        Text(tr("${q.questionCount} сұрақ · ${q.plays} өту", "${q.questionCount} вопросов · ${q.plays} прохождений", "${q.questionCount} questions · ${q.plays} plays"),
            style = MaterialTheme.typography.bodySmall, color = c.text)
    }
}

/** /quiz/[id]: the quiz page — info, question count, «Жаттығуды бастау», parts, sharing; owner actions open the site */
@Composable
fun QuizScreen(
    id: String,
    onBack: () -> Unit,
    onOpenPath: (path: String) -> Unit,
    onOpenWeb: (path: String) -> Unit,
    onSignIn: () -> Unit,
    share: String = "",
    vm: QuizDetailViewModel = koinViewModel(key = "quiz-detail-$id-$share"),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val c = Siva.c
    val platform = LocalPlatform.current
    LaunchedEffect(id, share) { vm.start(id, share) }
    LaunchedEffect(ui.clonedId) { ui.clonedId?.let { onOpenWeb("/quiz/$it/edit"); vm.clonedHandled() } }
    val q = ui.quiz
    val shareQ = if (share.isNotEmpty()) "?share=" + urlEncode(share) else ""
    Column(Modifier.fillMaxSize()) {
        TopBar(q?.title ?: tr("Квиз", "Квиз", "Quiz"), onBack = onBack)
        val err = ui.error
        if (q == null) {
            Column(Modifier.padding(16.dp)) { if (err != null) QuizErrorBlock(err, { vm.load() }, onSignIn) else Loading() }
            return
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (q.subject.isNotBlank()) Tag(q.subject, 0)
            Text(q.title, style = MaterialTheme.typography.headlineSmall, color = c.text)
            if (q.description.isNotBlank()) Text(q.description, style = MaterialTheme.typography.bodyLarge, color = c.text)
            Text(tr("${q.questionCount} сұрақ · әр сұраққа ${q.timePerQuestion} с", "${q.questionCount} вопросов · ${q.timePerQuestion} с на вопрос",
                "${q.questionCount} questions · ${q.timePerQuestion} s per question"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            SButton(tr("Жаттығуды бастау", "Начать тренировку", "Start practice"), { onOpenPath("/quiz/${q.id}/play$shareQ") }, Modifier.fillMaxWidth().testTag("quiz-start"))
            SButton(tr("Ойын режимі", "Игровой режим", "Game mode"), { onOpenWeb("/quiz/${q.id}/game$shareQ") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            ShareBlock(q, vm.siteUrl, onOpenWeb) { platform.share(it) }
            if (q.isMine) {
                SButton(tr("Өңдеу", "Редактировать", "Edit"), { onOpenWeb("/quiz/${q.id}/edit") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Edit)
                SButton(tr("Тікелей ойын өткізу", "Провести игру", "Host a live game"), { onOpenWeb("/quiz/${q.id}/host") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                if (vm.homeworkOn && !q.isDraft) SButton(tr("Үй тапсырмасы ретінде беру", "Выдать как домашнее задание", "Set as homework"),
                    { onOpenWeb("/quiz/${q.id}$shareQ") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            }
            if (signedIn && vm.canClone) SButton(tr("Көшірме жасау", "Создать копию", "Make a copy"), { vm.clone() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, loading = ui.busy)
            SButton(tr("Нәтижелер тарихы", "История результатов", "Results history"), { onOpenPath("/quiz?tab=history") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            ui.actionError?.let { QuizErrorBlock(it, null, onSignIn) }
            if (q.questionCount > 1) PartsBlock(q, share, onOpenPath)
        }
    }
}

/** /quiz/s/[code]: the same quiz page, opened by its share code (unlisted quizzes too) */
@Composable
fun QuizSharedScreen(code: String, onBack: () -> Unit, onOpenPath: (path: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) =
    QuizScreen(id = "", share = code, onBack = onBack, onOpenPath = onOpenPath, onOpenWeb = onOpenWeb, onSignIn = onSignIn)

/** catalog.tsx ShareQuiz: private / draft quizzes cannot be shared; others share /quiz/s/{code} (QR is on the site) */
@Composable
private fun ShareBlock(q: QuizMeta, site: String, onOpenWeb: (String) -> Unit, share: (String) -> Unit) {
    if (q.visibility == "private" || q.isDraft) {
        if (q.isMine) SCard(Modifier.fillMaxWidth()) {
            Text(tr("Квиз тек сізге көрінеді. Бөлісу үшін қолжетімділікті өзгертіп, сақтаңыз.", "Квиз виден только вам. Для публикации измените доступ и сохраните.",
                "Only you can see this quiz. Change its access and save to share it."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
            Spacer(Modifier.height(8.dp))
            SButton(tr("Қолжетімділікті өзгерту", "Изменить доступ", "Change access"), { onOpenWeb("/quiz/${q.id}/edit") }, kind = BtnKind.Ghost)
        }
        return
    }
    val path = q.shareCode?.let { "/quiz/s/$it" } ?: "/quiz/${q.id}"
    SButton(tr("Бөлісу", "Поделиться", "Share"), { share("${q.title}\n${site.trimEnd('/')}$path") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Share)
}

/** split-links.tsx: practise the quiz by parts or by a custom range (links to the same quiz, graded on that subset) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PartsBlock(q: QuizMeta, share: String, onOpenPath: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var size by remember(q.id) { mutableStateOf(minOf(50, q.questionCount).toString()) }
    var from by remember(q.id) { mutableStateOf("1") }
    var to by remember(q.id) { mutableStateOf(minOf(50, q.questionCount).toString()) }
    val c = Siva.c
    SCard(Modifier.fillMaxWidth(), onClick = if (open) null else ({ open = true })) {
        Text(tr("Бөліктерге бөлу және аралықпен жаттығу", "Разделить на части и пройти диапазон", "Split into parts and practise a range"),
            style = MaterialTheme.typography.titleSmall, color = c.text)
        if (!open) return@SCard
        Spacer(Modifier.height(6.dp))
        Text(tr("Әр бөлік — осы квиздің таңдалған сұрақтарына сілтеме. Нәтиже тек сол сұрақтар бойынша есептеледі.",
            "Каждая часть — ссылка на выбранные вопросы этого квиза. Результат считается только по ним.",
            "Each part links to chosen questions of this quiz. The result counts only those."), style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        SField(size, { size = it.filter { ch -> ch.isDigit() }.take(4) }, tr("Бір бөліктегі сұрақ саны", "Вопросов в одной части", "Questions per part"),
            keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
        val parts = QuizLogic.parts(q.questionCount, size.toIntOrNull() ?: 0)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            for ((start, count) in parts) Chip("$start–${start + count - 1}", false, { onOpenPath(QuizLogic.partPath(q, share, start, count)) })
        }
        Text(tr("Өз аралығыңыз", "Свой диапазон", "Your own range"), style = MaterialTheme.typography.labelLarge, color = c.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SField(from, { from = it.filter { ch -> ch.isDigit() }.take(4) }, tr("Бастапқы сұрақ", "С вопроса", "From question"), Modifier.weight(1f),
                keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            SField(to, { to = it.filter { ch -> ch.isDigit() }.take(4) }, tr("Соңғы сұрақ", "По вопрос", "To question"), Modifier.weight(1f),
                keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
        }
        val f = from.toIntOrNull() ?: 0
        val t = to.toIntOrNull() ?: 0
        val valid = f > 0 && t >= f && t <= q.questionCount
        Spacer(Modifier.height(8.dp))
        SButton(tr("Осы аралықты бастау", "Начать этот диапазон", "Start this range"), { onOpenPath(QuizLogic.partPath(q, share, f, t - f + 1)) }, enabled = valid)
    }
}
