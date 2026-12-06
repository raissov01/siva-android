package kz.siva.app.feature.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.urlEncode
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Divider1
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/* /quiz/[id]/play (components/quiz/play.tsx) — practice: one question per screen, an informational timer, one
   submit at the end, then the result with the review of every answer. Also /quiz/guest/[code] (the WhatsApp
   capability link; graded on the server, nothing stored) and a stored attempt (?attempt=). */

/** the question stage shared by practice and homework: header (exit, title, n/N, progress, timer), the question,
    the answer input and the footer button */
@Composable
internal fun QuestionStage(
    title: String,
    run: PlayRun,
    busy: Boolean,
    error: QuizError?,
    onExit: () -> Unit,
    onAnswer: (kotlinx.serialization.json.JsonElement?) -> Unit,
    onExpire: () -> Unit,
    onNext: () -> Unit,
    expiredText: String,
    lastLabel: String,
    showSkipNote: Boolean,
) {
    val c = Siva.c
    val q = run.current ?: return
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinkButton(tr("Шығу", "Выйти", "Exit"), onExit)
                Spacer(Modifier.weight(1f))
                key(q.id, run.deadline) { QuizTimer(run.deadline, onExpire) }
            }
            Text(title, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1)
            Text(tr("Сұрақ", "Вопрос", "Question") + " ${run.index + 1}/${run.questions.size}", style = MaterialTheme.typography.labelLarge, color = c.text)
            FlatProgress(run.index + 1, run.questions.size, label = tr("Орындалуы", "Прогресс", "Progress"))
        }
        Divider1()
        val scroll = androidx.compose.runtime.remember(q.id) { androidx.compose.foundation.ScrollState(0) }
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(q.prompt, style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.testTag("quiz-prompt"))
            if (q.type != QuestionType.HOTSPOT && q.type != QuestionType.LABELING) QuestionMedia(q.imageUrl, q.audioUrl, q.prompt)
            key(q.id) {
                AnswerControl(q, run.answer, onAnswer, enabled = !busy, order = run.orders[q.id.toString()] ?: q.options.indices.toList(), orders = run.orders)
            }
            if (run.expired) Notice(expiredText)
        }
        Divider1()
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSkipNote && run.answer == null) Text(tr("Жауапсыз жалғастырсаңыз, сұрақ өткізіледі.", "Если продолжить без ответа, вопрос будет пропущен.",
                "If you continue without an answer, the question is skipped."), style = MaterialTheme.typography.bodySmall, color = c.muted)
            SButton(if (run.isLast) lastLabel else tr("Келесі", "Далее", "Next"), onNext, Modifier.fillMaxWidth().testTag("quiz-next"), loading = busy)
            error?.let { QuizErrorBlock(it, null) }
        }
    }
}

/**
 * /quiz/[id]/play?share=&attempt=&retry=&from=&limit= — and, with [guest] set, /quiz/guest/[code].
 * [onOpenPath] gets the site paths of the quiz page, the library and the history (route them with [QuizLinks]).
 */
@Composable
fun QuizPlayScreen(
    id: String,
    onBack: () -> Unit,
    onOpenPath: (path: String) -> Unit,
    onOpenWeb: (path: String) -> Unit,
    onSignIn: () -> Unit,
    share: String = "",
    attempt: String = "",
    retry: String = "",
    from: String? = null,
    limit: String? = null,
    guest: String = "",
    vm: QuizPlayViewModel = koinViewModel(key = "quiz-play-$id-$share-$attempt-$retry-$from-$limit-$guest"),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    vm.lang = lang
    LaunchedEffect(id, share, attempt, retry, from, limit, guest) { vm.start(PlayArgs(id, share, attempt, retry, from, limit, guest)) }
    val resultShare = QuizLogic.shareFor(share, ui.quiz)
    val exitPath = when {
        guest.isNotEmpty() -> "/quiz"
        resultShare.isNotEmpty() -> "/quiz/s/" + urlEncode(resultShare)
        else -> "/quiz/$id"
    }
    val result = ui.result
    val run = ui.run
    val loadErr = ui.loadError
    when {
        loadErr != null -> Column(Modifier.fillMaxSize()) {
            TopBar(tr("Квиз", "Квиз", "Quiz"), onBack = onBack)
            Column(Modifier.padding(16.dp)) { QuizErrorBlock(loadErr, onRetry = null, onSignIn = onSignIn) }
        }
        result != null -> QuizResultView(result, ui, signedIn, vm.studyAiOn, onBack, guest.isNotEmpty(),
            backToQuiz = {
                onOpenPath(when {
                    guest.isNotEmpty() -> "/quiz"
                    resultShare.isNotEmpty() -> "/quiz/s/" + urlEncode(resultShare)
                    ui.quiz != null || ui.playedHere -> "/quiz/${result.quizId}"
                    else -> "/quiz"
                })
            },
            backLabel = if (ui.quiz != null || share.isNotEmpty()) tr("Квизге оралу", "К квизу", "Back to the quiz") else tr("Квиздерге оралу", "К квизам", "Back to quizzes"),
            onHistory = { onOpenPath("/quiz?tab=history") }, onRetry = vm::retryWrong, onSignIn = onSignIn,
            onExplain = { pos -> vm.explain(pos, lang.code) })
        ui.loading || run == null -> Column(Modifier.fillMaxSize()) { TopBar(tr("Квиз", "Квиз", "Quiz"), onBack = onBack); Loading() }
        else -> QuestionStage(
            title = ui.quiz?.title.orEmpty(), run = run, busy = ui.busy, error = ui.error,
            onExit = { onOpenPath(exitPath) }, onAnswer = vm::setAnswer, onExpire = vm::expire, onNext = vm::next,
            expiredText = tr("Уақыт бітті. Жаттығуда жауап беруді жалғастыра аласыз.", "Время вышло. В тренировке можно продолжить отвечать.",
                "Time is up. In practice you can keep answering."),
            lastLabel = tr("Аяқтау", "Завершить", "Finish"), showSkipNote = true,
        )
    }
}

/** /quiz/guest/[code]: a quiz made in an unlinked WhatsApp chat, playable without an account for 24 hours */
@Composable
fun QuizGuestScreen(code: String, onBack: () -> Unit, onOpenPath: (path: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) =
    QuizPlayScreen(id = "0", guest = code, onBack = onBack, onOpenPath = onOpenPath, onOpenWeb = onOpenWeb, onSignIn = onSignIn)

@Composable
private fun QuizResultView(
    r: QuizResult, ui: QuizPlayUi, signedIn: Boolean, studyAi: Boolean, onBack: () -> Unit, guest: Boolean,
    backToQuiz: () -> Unit, backLabel: String, onHistory: () -> Unit, onRetry: () -> Unit, onSignIn: () -> Unit, onExplain: (Int) -> Unit,
) {
    val c = Siva.c
    val lang = LocalLang.current
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Нәтиже", "Результат", "Result"), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(r.quizTitle, style = MaterialTheme.typography.titleMedium, color = c.muted)
            Text("${r.percentage}%", style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp), color = c.primary, modifier = Modifier.testTag("quiz-score"))
            Text(tr("Дұрыс: ${r.correctCount} / ${r.maxScore}", "Верно: ${r.correctCount} / ${r.maxScore}", "Correct: ${r.correctCount} / ${r.maxScore}"),
                style = MaterialTheme.typography.titleMedium, color = c.text)
            QuizLogic.awardText(r.points, lang).takeIf { it.isNotEmpty() }?.let { Notice(it) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.wrongCount > 0) SButton(tr("Қате жауаптарды қайталау", "Повторить ошибки", "Retry the mistakes"), onRetry, Modifier.fillMaxWidth().testTag("quiz-retry"), loading = ui.busy)
                SButton(backLabel, backToQuiz, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                if (!guest) SButton(tr("Тарих", "История", "History"), onHistory, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            }
            if (!signedIn) {
                Notice(tr("Қонақ нәтижесі сақталмайды. Қателерді осы бетте қайталауға болады.", "Результат гостя не сохраняется. Ошибки можно повторить на этой странице.",
                    "A guest result is not saved. You can retry the mistakes on this page."))
                SButton(tr("Кіру немесе аккаунт ашу", "Войти или создать аккаунт", "Sign in or create an account"), onSignIn, kind = BtnKind.Secondary)
            }
            ui.error?.let { QuizErrorBlock(it, null) }
            for (a in r.answers) {
                ReviewAnswerCard(a) { if (a.graded && !a.isCorrect && r.attemptId != null && studyAi) WhyWrong(a.position, ui, onExplain) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** «Неге қате?»: a short AI explanation of one wrong answer, asked once (the server caches it) */
@Composable
private fun WhyWrong(position: Int, ui: QuizPlayUi, onExplain: (Int) -> Unit) {
    val c = Siva.c
    val text = ui.explanations[position]
    Spacer(Modifier.height(8.dp))
    if (text == null) {
        SButton(if (ui.explaining == position) tr("ЖИ түсіндіруде…", "AI объясняет…", "AI is explaining…") else tr("Неге қате?", "Почему неверно?", "Why is it wrong?"),
            { onExplain(position) }, kind = BtnKind.Ghost, loading = ui.explaining == position)
        ui.explainError?.takeIf { it.first == position }?.let { Text(it.second, color = c.danger, style = MaterialTheme.typography.bodySmall) }
    } else {
        SCard(Modifier.fillMaxWidth(), fill = c.surface2) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text)
            Text(tr("ЖИ түсіндірмесі — тексеріп оқыңыз.", "Объяснение AI — проверяйте.", "AI explanation: double-check it."),
                style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/* ======================= homework ======================= */

/** /quiz/hw/[code]: the homework for a student — deadline, attempts, solo play before the deadline, right / wrong per question */
@Composable
fun QuizHomeworkScreen(
    code: String,
    onBack: () -> Unit,
    onOpenPath: (path: String) -> Unit,
    onOpenWeb: (path: String) -> Unit,
    onSignIn: () -> Unit,
    vm: HomeworkViewModel = koinViewModel(key = "quiz-hw-$code"),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(code, signedIn) { vm.start(code); if (ui.needsAccount && signedIn) vm.load() }
    val run = ui.run
    val h = ui.homework
    if (run != null && h != null) {
        QuestionStage(title = h.title, run = run, busy = ui.busy, error = ui.error, onExit = vm::quitRun, onAnswer = vm::setAnswer, onExpire = vm::expire,
            onNext = vm::next, expiredText = tr("Уақыт бітті. Жауап беріп, жалғастырыңыз.", "Время вышло. Ответьте и продолжайте.", "Time is up. Answer and continue."),
            lastLabel = tr("Тапсыру", "Сдать", "Submit"), showSkipNote = false)
        return
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(h?.title ?: tr("Тест-тапсырма", "Тест-задание", "Quiz homework"), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val err = ui.loadError
            when {
                ui.needsAccount -> QuizAccountWall(onSignIn)
                err != null -> QuizErrorBlock(err, { vm.load() }, onSignIn)
                h == null -> Loading()
                else -> {
                    Text(listOfNotNull(tr("Тест-тапсырма", "Тест-задание", "Quiz homework"), h.subject.ifEmpty { null }, h.groupName?.ifEmpty { null }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.muted)
                    Text(h.title, style = MaterialTheme.typography.headlineSmall, color = c.text)
                    if (h.note.isNotBlank()) Text(h.note, style = MaterialTheme.typography.bodyLarge, color = c.text)
                    Text((if (h.closed) tr("Мерзімі өтті: ", "Срок истёк: ", "Closed: ") else tr("Мерзімі: ", "Срок: ", "Due: ")) + QuizLogic.dueText(h.dueAt, lang),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                    if (!h.isOwner) Text(tr("Әрекет: ${h.attemptsUsed} / ${h.maxAttempts}", "Попытки: ${h.attemptsUsed} / ${h.maxAttempts}", "Attempts: ${h.attemptsUsed} / ${h.maxAttempts}") +
                        (h.bestPercentage?.let { " · " + tr("Ең жақсы нәтиже: $it%", "Лучший результат: $it%", "Best result: $it%") } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = c.text)
                    ui.result?.let { HomeworkResultCard(it) }
                    val left = QuizLogic.attemptsLeft(h)
                    when {
                        h.isOwner -> SButton(tr("Есепті ашу", "Открыть отчёт", "Open the report"), { onOpenPath("/quiz/homework/${h.id}") }, Modifier.fillMaxWidth())
                        left > 0 && ui.questions.isNotEmpty() -> SButton(if (h.attemptsUsed > 0) tr("Қайта тапсыру", "Пройти ещё раз", "Take it again") else tr("Бастау", "Начать", "Start"),
                            vm::begin, Modifier.fillMaxWidth().testTag("hw-start"))
                        else -> Notice(if (h.closed) tr("Тапсырма жабылды.", "Задание закрыто.", "The homework is closed.") else tr("Барлық әрекет жұмсалды.", "Все попытки использованы.", "All attempts are used."))
                    }
                    ui.error?.let { QuizErrorBlock(it, null) }
                    SButton(tr("Барлық тапсырмалар", "Все задания", "All homework"), { onOpenPath("/quiz?tab=homework") }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                    if (!h.isOwner) Notice(tr("Жауап кілттері көрсетілмейді: тек қай сұраққа дұрыс жауап бергеніңіз.", "Ключи ответов не показываются: только на какие вопросы вы ответили верно.",
                        "Answer keys are not shown: only which questions you got right."))
                }
            }
        }
    }
}

@Composable
private fun HomeworkResultCard(r: HomeworkResult) {
    val c = Siva.c
    SCard(Modifier.fillMaxWidth().testTag("hw-result")) {
        Text(tr("Нәтиже", "Результат", "Result"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text("${r.percentage}%", style = MaterialTheme.typography.displaySmall, color = c.primary)
        Text(tr("Дұрыс: ${r.correctCount} / ${r.maxScore}", "Верно: ${r.correctCount} / ${r.maxScore}", "Correct: ${r.correctCount} / ${r.maxScore}"),
            style = MaterialTheme.typography.bodyMedium, color = c.text)
        Spacer(Modifier.height(6.dp))
        for (a in r.answers.filter { it.graded }) Text(
            tr("${a.position}-сұрақ", "Вопрос ${a.position}", "Question ${a.position}") + ": " +
                if (a.isCorrect) tr("дұрыс", "верно", "right") else tr("қате", "неверно", "wrong"),
            style = MaterialTheme.typography.bodySmall, color = if (a.isCorrect) c.ink[2] else c.danger)
        Spacer(Modifier.height(6.dp))
        Text(if (r.attemptsLeft > 0) tr("Тағы ${r.attemptsLeft} әрекет бар.", "Осталось попыток: ${r.attemptsLeft}.", "${r.attemptsLeft} attempts left.")
            else tr("Әрекет қалмады.", "Попыток не осталось.", "No attempts left."), style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

/** /quiz/homework/[id]: the owner's report — who completed, the distribution, the hardest questions; «withdraw» */
@Composable
fun QuizHomeworkReportScreen(
    id: String,
    onBack: () -> Unit,
    onOpenPath: (path: String) -> Unit,
    onSignIn: () -> Unit,
    vm: HomeworkReportViewModel = koinViewModel(key = "quiz-hw-report-$id"),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(id) { vm.start(id) }
    val rep = ui.report
    Column(Modifier.fillMaxSize()) {
        TopBar(rep?.homework?.title ?: tr("Тапсырма есебі", "Отчёт по заданию", "Homework report"), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val err = ui.error
            when {
                ui.gone -> Notice(tr("Тапсырма алынып тасталды.", "Задание отозвано.", "The homework was withdrawn."))
                ui.needsAccount -> QuizAccountWall(onSignIn)
                err != null -> QuizErrorBlock(err, { vm.load() }, onSignIn)
                rep == null -> Loading()
                else -> {
                    val h = rep.homework
                    Text(listOfNotNull(tr("Тапсырма есебі", "Отчёт по заданию", "Homework report"), h.subject.ifEmpty { null }, h.groupName?.ifEmpty { null }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = c.muted)
                    Text(h.title, style = MaterialTheme.typography.headlineSmall, color = c.text)
                    Text((if (h.closed) tr("Мерзімі өтті: ", "Срок истёк: ", "Closed: ") else tr("Мерзімі: ", "Срок: ", "Due: ")) + QuizLogic.dueText(h.dueAt, lang),
                        style = MaterialTheme.typography.bodyMedium, color = c.text)
                    Text(tr("Орындағандар: ${rep.completed} / ${rep.assigned}", "Выполнили: ${rep.completed} / ${rep.assigned}", "Completed: ${rep.completed} / ${rep.assigned}") +
                        (rep.average?.let { " · " + tr("Орташа: $it%", "Средний: $it%", "Average: $it%") } ?: ""), style = MaterialTheme.typography.bodyMedium, color = c.text)
                    SCard(Modifier.fillMaxWidth(), fill = c.surface2) {
                        Text(tr("Студенттерге сілтеме", "Ссылка для студентов", "Link for students"), style = MaterialTheme.typography.labelMedium, color = c.muted)
                        Text(vm.siteUrl.trimEnd('/') + "/quiz/hw/" + h.code, style = MaterialTheme.typography.bodyMedium, color = c.text)
                    }
                    Text(tr("Нәтижелердің таралуы", "Распределение результатов", "Distribution of results"), style = MaterialTheme.typography.titleMedium, color = c.text)
                    if (rep.completed > 0) {
                        val top = maxOf(1, rep.distribution.maxOrNull() ?: 0)
                        rep.distribution.forEachIndexed { i, n ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(QuizLogic.BUCKETS.getOrElse(i) { "" }, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(0.3f))
                                FlatProgress(n, top, Modifier.weight(0.6f), QuizLogic.BUCKETS.getOrElse(i) { "" })
                                Text("$n", style = MaterialTheme.typography.labelLarge, color = c.text)
                            }
                        }
                    } else Notice(tr("Әзірге ешкім тапсырған жоқ.", "Пока никто не сдал.", "Nobody has submitted yet."))
                    if (rep.hardest.isNotEmpty()) {
                        Text(tr("Ең қиын сұрақтар", "Самые трудные вопросы", "Hardest questions"), style = MaterialTheme.typography.titleMedium, color = c.text)
                        for (q in rep.hardest) SCard(Modifier.fillMaxWidth()) {
                            Text(q.prompt, style = MaterialTheme.typography.bodyMedium, color = c.text)
                            Text(tr("${q.rate}% дұрыс (${q.correct} / ${q.answered})", "${q.rate}% верно (${q.correct} / ${q.answered})", "${q.rate}% right (${q.correct} / ${q.answered})"),
                                style = MaterialTheme.typography.labelMedium, color = c.muted)
                        }
                    }
                    Text(tr("Кім орындады", "Кто выполнил", "Who completed"), style = MaterialTheme.typography.titleMedium, color = c.text)
                    if (rep.students.isEmpty()) Notice(tr("Сілтемені әлі ешкім ашқан жоқ.", "Ссылку ещё никто не открыл.", "Nobody has opened the link yet."))
                    for (s in rep.students) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                        Text(s.best?.let { tr("$it% · ${s.attempts} әрекет", "$it% · попыток: ${s.attempts}", "$it% · ${s.attempts} attempts") }
                            ?: tr("орындамады", "не выполнил(а)", "not done"), style = MaterialTheme.typography.labelLarge, color = c.text)
                    }
                    if (confirm) {
                        Notice(tr("Тапсырманы және оның нәтижелерін өшіру керек пе?", "Удалить задание и его результаты?", "Delete the homework and its results?"), danger = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SButton(tr("Тапсырманы алып тастау", "Отозвать задание", "Withdraw"), { confirm = false; vm.remove() }, kind = BtnKind.Danger, loading = ui.busy)
                            SButton(tr("Жабу", "Закрыть", "Close"), { confirm = false }, kind = BtnKind.Ghost)
                        }
                    } else SButton(tr("Тапсырманы алып тастау", "Отозвать задание", "Withdraw"), { confirm = true }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                    ui.actionError?.let { QuizErrorBlock(it, null) }
                }
            }
        }
    }
}

/* ======================= live game (player) ======================= */

/** /quiz/join?code=: the 6-digit code and a nickname → the live room */
@Composable
fun QuizJoinScreen(
    onBack: () -> Unit,
    onJoined: (code: String) -> Unit,
    initialCode: String = "",
    vm: LiveJoinViewModel = koinViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = Siva.c
    LaunchedEffect(initialCode) { vm.start(initialCode) }
    LaunchedEffect(ui.joined) { ui.joined?.let { onJoined(it); vm.joinedHandled() } }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Ойынға қосылу", "Присоединиться к игре", "Join a game"), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Жүргізуші көрсеткен 6 таңбалы кодты енгізіңіз.", "Введите шестизначный код с экрана ведущего.", "Enter the 6-digit code from the host's screen."),
                style = MaterialTheme.typography.bodyLarge, color = c.text)
            kz.siva.app.ui.components.SField(ui.code, vm::setCode, tr("Ойын коды", "Код игры", "Game code"), Modifier.testTag("live-code"),
                keyboard = androidx.compose.ui.text.input.KeyboardType.NumberPassword)
            kz.siva.app.ui.components.SField(ui.nickname, vm::setNickname, tr("Лақап ат", "Никнейм", "Nickname"), Modifier.testTag("live-nick"))
            SButton(tr("Қосылу", "Присоединиться", "Join"), vm::join, Modifier.fillMaxWidth().testTag("live-join"), enabled = ui.canJoin, loading = ui.busy)
            ui.error?.let { QuizErrorBlock(it, null) }
        }
    }
}

private fun liveMessage(code: String, lang: kz.siva.app.core.Lang): String = when (code) {
    "power_unavailable" -> lang.t("Бұл күшейткіш қазір қолжетімсіз.", "Это усиление сейчас недоступно.", "This power is not available now.")
    "late" -> lang.t("Уақыт бітті.", "Время истекло.", "Time is up.")
    "bad_answer" -> lang.t("Жауапты толықтырыңыз.", "Заполните ответ полностью.", "Complete the answer.")
    "duplicate" -> lang.t("Жауап қабылданған.", "Ответ уже принят.", "The answer is already in.")
    "no_players" -> lang.t("Қатысушыларды күтіңіз.", "Дождитесь участников.", "Wait for players.")
    "offline" -> lang.t("Қайта қосылуды күтіңіз.", "Дождитесь переподключения.", "Wait for the reconnect.")
    "not_active" -> lang.t("Келесі сұрақты күтіңіз.", "Дождитесь следующего вопроса.", "Wait for the next question.")
    "live_not_found" -> lang.t("Мұндай коды бар ойын жоқ.", "Игры с таким кодом нет.", "No game with this code.")
    else -> lang.t("Әрекет орындалмады. Қайталап көріңіз.", "Действие не выполнено. Попробуйте снова.", "That did not work. Try again.")
}

private fun powerLabel(p: String, lang: kz.siva.app.core.Lang): String = when (p) {
    "fifty_fifty" -> "50/50"
    "plus_time" -> lang.t("+10 с", "+10 с", "+10 s")
    "double_score" -> lang.t("×2 ұпай", "×2 балла", "×2 points")
    "skip" -> lang.t("Өткізу", "Пропуск", "Skip")
    "streak_shield" -> lang.t("Қорғау", "Защита", "Shield")
    else -> p
}

/** /quiz/live/[code]: the player's room — lobby, question with the server countdown, reveal, final ranking */
@Composable
fun QuizLiveScreen(
    code: String,
    onBack: () -> Unit,
    onJoin: (code: String) -> Unit,
    onOpenPath: (path: String) -> Unit,
    vm: LiveViewModel = koinViewModel(key = "quiz-live-$code"),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    LaunchedEffect(code) { vm.start(code) }
    Column(Modifier.fillMaxSize()) {
        TopBar(ui.title.ifEmpty { tr("Тікелей ойын", "Игра в прямом эфире", "Live game") }, onBack = onBack)
        if (ui.needsJoin) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Ойынға қосылыңыз", "Присоединитесь к игре", "Join the game"), style = MaterialTheme.typography.titleLarge, color = c.text)
                SButton(tr("Лақап атты енгізу", "Ввести никнейм", "Enter a nickname"), { onJoin(code) }, Modifier.fillMaxWidth())
            }
            return
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(ui.nickname, style = MaterialTheme.typography.labelLarge, color = c.muted)
            Text(when {
                ui.ended -> tr("Ойын аяқталды", "Игра завершена", "The game is over")
                ui.connection == "connected" -> tr("Байланыс орнатылды", "Соединение установлено", "Connected")
                ui.connection == "reconnecting" -> tr("Қайта қосылуда… Жауабыңыз серверде сақталады.", "Переподключение… Ваш ответ сохранён на сервере.",
                    "Reconnecting… Your answer is kept on the server.")
                else -> tr("Қосылуда…", "Подключение…", "Connecting…")
            }, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.testTag("live-status"))
            if (ui.phase != "lobby") Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${ui.score} " + tr("Ойын ұпайы", "Игровые баллы", "Game points"), style = MaterialTheme.typography.labelLarge, color = c.text)
                Text("${ui.streak} " + tr("Дұрыс жауап сериясы", "Серия верных ответов", "Correct streak"), style = MaterialTheme.typography.labelLarge, color = c.text)
            }
        }
        Divider1()
        val q = ui.question
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                ui.ended -> {
                    if (ui.kicked) Notice(tr("Жүргізуші сізді ойыннан шығарды.", "Ведущий удалил вас из игры.", "The host removed you from the game."), danger = true)
                    Text(tr("Қорытынды орындар", "Итоговый пьедестал", "Final ranking"), style = MaterialTheme.typography.titleLarge, color = c.text)
                    for (p in ui.leaders) LeaderRow(p)
                }
                ui.phase == "lobby" -> {
                    Text(tr("Жүргізуші ойынды бастағанша күтіңіз.", "Дождитесь, пока ведущий начнёт игру.", "Wait for the host to start the game."),
                        style = MaterialTheme.typography.bodyLarge, color = c.text)
                    Text(tr("Қатысушылар", "Участники", "Players") + " · ${ui.players.size}", style = MaterialTheme.typography.titleMedium, color = c.text)
                    for (p in ui.players) Text(p.nickname + if (!p.online) " · " + tr("байланыс жоқ", "нет связи", "offline") else "",
                        style = MaterialTheme.typography.bodyMedium, color = c.text)
                }
                q != null && (ui.phase == "question" || ui.phase == "reveal") -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Сұрақ", "Вопрос", "Question") + " ${ui.index + 1} / ${ui.total}", style = MaterialTheme.typography.labelLarge, color = c.text, modifier = Modifier.weight(1f))
                        if (ui.phase == "question") key(ui.index, ui.deadline) { QuizTimer(ui.deadline) }
                    }
                    Text(q.prompt, style = MaterialTheme.typography.titleLarge, color = c.text)
                    if (q.type != QuestionType.HOTSPOT && q.type != QuestionType.LABELING) QuestionMedia(q.imageUrl, q.audioUrl, q.prompt)
                    if (!q.passage.isNullOrEmpty() && q.type != QuestionType.COMPREHENSION) Text(q.passage, style = MaterialTheme.typography.bodyMedium, color = c.text)
                    val r = ui.reveal
                    if (ui.phase == "question") key(q.id) {
                        AnswerControl(q, ui.answer, vm::setAnswer, enabled = !ui.acked && !ui.pending && ui.connection == "connected", hiddenOptions = ui.hidden)
                    } else if (r != null) SCard(Modifier.fillMaxWidth(), border = when (r.isCorrect) { true -> c.ink[2]; false -> c.danger; null -> c.line }) {
                        Text(tr("Дұрыс жауап:", "Верный ответ:", "Correct answer:") + " " + QuizLogic.answerText(r.correct, q, lang),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                        if (r.explanation.isNotBlank()) Text(r.explanation, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                        if (r.isCorrect != null) {
                            Text(tr("Осы жауапқа: +${r.points} ұпай", "За этот ответ: +${r.points} баллов", "This answer: +${r.points} points"), style = MaterialTheme.typography.bodyMedium, color = c.text)
                            Text(tr("Ұпай: ${r.score} · орын: ${r.rank}", "Баллы: ${r.score} · место: ${r.rank}", "Points: ${r.score} · place: ${r.rank}"), style = MaterialTheme.typography.bodyMedium, color = c.text)
                        }
                    }
                    if (ui.phase == "reveal" && ui.leaders.isNotEmpty()) {
                        Text(tr("Көшбасшылар", "Лидеры", "Leaders"), style = MaterialTheme.typography.titleMedium, color = c.text)
                        for (p in ui.leaders.take(5)) LeaderRow(p)
                    }
                }
                else -> {
                    Text(tr("Сұрақ аяқталды. Келесі сұрақты күтіңіз.", "Вопрос завершён. Ожидайте следующий вопрос.", "The question is over. Wait for the next one."),
                        style = MaterialTheme.typography.bodyLarge, color = c.text)
                    for (p in ui.leaders.take(5)) LeaderRow(p)
                }
            }
        }
        Divider1()
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ui.ended && q != null && ui.phase == "question") {
                val busy = ui.acked || ui.pending || ui.connection != "connected"
                Text(tr("Күшейткіштер", "Усиления", "Powers"), style = MaterialTheme.typography.labelLarge, color = c.text)
                PowerRow(busy, ui.usedPowers, q.type == QuestionType.MCQ && q.options.size >= 3, lang, vm::power)
                if (ui.double || ui.shield) Text(listOfNotNull(
                    if (ui.double) tr("Келесі дұрыс жауап ×2", "Следующий верный ответ ×2", "Next right answer ×2") else null,
                    if (ui.shield) tr("Серия қорғалған", "Серия защищена", "Streak protected") else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
                if (ui.acked) Notice(tr("Жауап қабылданды. Нәтижені күтіңіз.", "Ответ принят. Дождитесь результата.", "Answer accepted. Wait for the result."))
                else SButton(if (ui.pending) tr("Жіберілуде…", "Отправка…", "Sending…") else tr("Жауап беру", "Ответить", "Answer"), vm::submit,
                    Modifier.fillMaxWidth().testTag("live-submit"), enabled = ui.answer != null && !ui.pending && ui.connection == "connected")
            }
            if (!ui.ended && q != null && ui.phase == "reveal") Text(if (ui.reveal?.last == true) tr("Ойын аяқталуда…", "Игра завершается…", "The game is ending…")
                else tr("Келесі сұрақты күтіңіз.", "Ожидайте следующий вопрос.", "Wait for the next question."), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            if (ui.errorCode.isNotEmpty()) Text(liveMessage(ui.errorCode, lang), color = c.danger, style = MaterialTheme.typography.bodySmall)
            if (ui.ended) SButton(tr("Квиздерге оралу", "К квизам", "Back to quizzes"), { onOpenPath("/quiz") }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun LeaderRow(p: Leader) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth().background(c.surface).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${p.rank}. ${p.nickname}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.weight(1f))
        Text("${p.score} " + tr("ұпай", "баллов", "points"), style = MaterialTheme.typography.bodyMedium, color = c.muted)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PowerRow(busy: Boolean, used: List<String>, mcq: Boolean, lang: kz.siva.app.core.Lang, onPower: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (p in GAME_POWERS) {
            val off = busy || p in used || (p == "fifty_fifty" && !mcq)
            kz.siva.app.ui.components.Chip(powerLabel(p, lang) + if (p in used) " ✓" else "", false, { if (!off) onPower(p) },
                Modifier.then(if (off) Modifier.alpha(0.45f) else Modifier))
        }
    }
}
