package kz.siva.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.max
import kotlin.math.roundToInt

/** A tool of the web's AI page that is a screen of its own: opened in the web view at [path]. */
private class WebTool(val path: String, val icon: ImageVector, val tone: Int, val titleKk: String, val titleRu: String, val titleEn: String,
                      val subKk: String, val subRu: String, val subEn: String)

private val TOOLS = listOf(
    WebTool("/resume", SivaIcons.Doc, 0, "Түйіндеме құрастыру", "Конструктор резюме", "Résumé builder",
        "Профиліңізден қазақша, орысша, ағылшынша", "Из профиля: на казахском, русском, английском", "From your profile, in Kazakh, Russian or English"),
    WebTool("/interview", SivaIcons.Mic, 1, "Сұхбатқа дайындық", "Подготовка к собеседованию", "Interview practice",
        "Жиі қойылатын 10 сұрақ және жаттығу", "10 частых вопросов и тренировка", "10 common questions and practice"),
    WebTool("/exam", SivaIcons.Calendar, 2, "Емтиханға дайында", "Подготовь меня к экзамену", "Exam preparation",
        "Күн бойынша жоспар және тексеру", "План по дням и самопроверка", "A day-by-day plan and self-check"),
    WebTool("/cards", SivaIcons.Cards, 3, "Карточкалар және тест", "Карточки и тесты", "Flashcards and tests",
        "Қате жауаптарды қайталау режимі", "Повторение ошибок", "Review your mistakes"),
    WebTool("/match", SivaIcons.Target, 4, "Вакансияға сәйкестік", "Совпадение с вакансией", "Job match",
        "Күшті жақтар және не жетіспейді", "Сильные стороны и что подтянуть", "Your strengths and what to improve"),
    WebTool("/courses", SivaIcons.Book, 0, "Мамандығыма арналған курстар", "Курсы для моей профессии", "Courses for my field",
        "Пайдалы тегін курстар", "Полезные бесплатные курсы", "Useful free courses"),
)

/**
 * The centre tab: SIVA AI chat (web: components/views/ai.tsx Chat + Ai). Study tools that are screens of their own
 * (résumé, interview, exam plans, flashcards, job match, courses) open in the web view through [onOpenWeb].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiScreen(
    isTabRoot: Boolean,
    onBack: () -> Unit,
    onOpenWeb: (path: String) -> Unit,
    onSignIn: () -> Unit,
    /** a tab root draws the app's shared root header instead of its own title bar; the chat's actions go into its slot */
    header: (@Composable (actions: @Composable RowScope.() -> Unit) -> Unit)? = null,
) {
    val vm = koinViewModel<AiViewModel>()
    val ui by vm.ui.collectAsState()
    val signedIn by vm.signedIn.collectAsState()
    val c = Siva.c
    val density = LocalDensity.current
    val windowH = LocalWindowInfo.current.containerSize.height
    // keyboard / system bar room, measured from what is below this screen (the tab bar when it is a tab root)
    var below by remember { mutableIntStateOf(0) }
    val ime = WindowInsets.ime.getBottom(density)
    val nav = WindowInsets.navigationBars.getBottom(density)
    val bottomPad = with(density) { max(max(ime, nav) - below, 0).toDp() }

    var text by remember { mutableStateOf(ui.draft) }
    val listState = rememberLazyListState()
    val extra = (if (ui.busy) 1 else 0) + (if (ui.error != null || ui.canRetry) 1 else 0)
    // items in the list: guest notice, the empty-state blocks, messages, spinner, error / retry
    val count = (if (signedIn) 0 else 1) + (if (ui.messages.isEmpty()) 3 else 0) + ui.messages.size + extra
    LaunchedEffect(ui.messages.size, ui.busy, ui.error) { if (ui.messages.isNotEmpty()) listState.animateScrollToItem(count - 1) }

    Column(
        Modifier.fillMaxSize().background(c.bg)
            .onGloballyPositioned { below = (windowH - it.boundsInWindow().bottom).roundToInt().coerceAtLeast(0) }
            .padding(bottom = bottomPad),
    ) {
        val actions: @Composable RowScope.() -> Unit = {
            if (ui.messages.isNotEmpty()) {
                Box(
                    Modifier.size(48.dp).clickable(enabled = !ui.busy, role = Role.Button) { vm.clear(); text = "" }.testTag("ai-clear"),
                    contentAlignment = Alignment.Center,
                ) { SIcon(SivaIcons.Trash, tint = c.muted, contentDescription = tr("Чатты тазалау", "Очистить чат", "Clear chat")) }
            }
        }
        if (isTabRoot && header != null) header(actions)
        else TopBar(title = "SIVA AI", onBack = if (isTabRoot) null else onBack, actions = actions)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("ai-list"), state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!signedIn) item(key = "guest") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Notice(tr("Кірсеңіз, күндік лимит жоғарырақ және тарих ұзағырақ.", "После входа дневной лимит выше, а история длиннее.",
                            "Sign in for a higher daily limit and a longer history."))
                    }
                    LinkButton(tr("Кіру", "Войти", "Sign in"), onSignIn, Modifier.testTag("ai-signin"))
                }
            }
            if (ui.messages.isEmpty()) {
                item(key = "hello") {
                    val name = vm.studentName
                    Bubble(false) {
                        Text(
                            if (name.isEmpty()) tr("Сәлем! Мен SIVA AI-мын. Түйіндеме, сұхбат, оқу немесе мансап туралы сұраңыз.",
                                "Привет! Я SIVA AI. Спрашивай про резюме, собеседование, учёбу или карьеру.",
                                "Hi! I'm SIVA AI. Ask me about résumés, interviews, studies or your career.")
                            else tr("Сәлем, $name! Мен SIVA AI-мын. Түйіндеме, сұхбат, оқу немесе мансап туралы сұраңыз.",
                                "Привет, $name! Я SIVA AI. Спрашивай про резюме, собеседование, учёбу или карьеру.",
                                "Hi, $name! I'm SIVA AI. Ask me about résumés, interviews, studies or your career."),
                            style = MaterialTheme.typography.bodyMedium, color = c.text,
                        )
                    }
                }
                item(key = "starters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHead(tr("Тез сұрақтар", "Быстрые вопросы", "Quick questions"))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (s in starters(LocalLang.current)) Chip(s, false, { vm.send(s) })
                        }
                    }
                }
                item(key = "tools") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHead(tr("Құралдар", "Инструменты", "Tools"))
                        for (t in TOOLS) RowItem(
                            title = tr(t.titleKk, t.titleRu, t.titleEn), sub = tr(t.subKk, t.subRu, t.subEn),
                            icon = t.icon, tone = t.tone, onClick = { onOpenWeb(t.path) },
                            modifier = Modifier.testTag("ai-tool-" + t.path.removePrefix("/")),
                        )
                    }
                }
            }
            itemsIndexed(ui.messages, key = { i, _ -> "m$i" }) { _, m ->
                if (m.isUser) Bubble(true) { Text(m.content, style = MaterialTheme.typography.bodyMedium, color = c.onPrimary) }
                else AssistantMessage(m.content)
            }
            if (ui.busy) item(key = "busy") {
                Bubble(false) {
                    CircularProgressIndicator(Modifier.size(18.dp).testTag("ai-busy"), color = c.primary, strokeWidth = 2.dp)
                }
            }
            val err = ui.error
            if (err != null) item(key = "error") {
                Column(Modifier.testTag("ai-error"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Notice(err.message, danger = !err.quota)
                    if (err.retryable && ui.canRetry) LinkButton(tr("Қайталау", "Повторить", "Retry"), { vm.retry() }, Modifier.testTag("ai-retry"))
                }
            } else if (ui.canRetry) item(key = "dangling") {
                // the last question has no answer (the app was closed or the request failed earlier): say so, not a bare link
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Бұл сұраққа жауап келмеді.", "На этот вопрос ответа нет.", "This question got no answer."),
                        style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                    LinkButton(tr("Қайталау", "Повторить", "Retry"), { vm.retry() }, Modifier.testTag("ai-retry"))
                }
            }
        }
        Composer(
            value = text,
            onChange = { text = it.take(ChatLimits.MAX_LEN); vm.setDraft(text) },
            busy = ui.busy,
            onSend = { val t = text; text = ""; vm.send(t) },
        )
    }
}

private fun starters(l: kz.siva.app.core.Lang) = listOf(
    l.t("Маған тәжірибесіз түйіндеме жазып бер", "Напиши мне резюме без опыта", "Write me a résumé with no experience"),
    l.t("Банкке тағылымдамаға сұхбат өткізіп көр", "Проведи со мной пробное собеседование в банк", "Run a practice interview for a bank internship with me"),
    l.t("GPA-ымды 3,5-ке қалай көтеремін?", "Как поднять GPA до 3,5?", "How do I raise my GPA to 3.5?"),
    l.t("Дәріс мәтінінен 5 тест сұрағын құрастыр", "Составь 5 тестовых вопросов по тексту лекции", "Make 5 quiz questions from a lecture text"),
)

@Composable
private fun Bubble(mine: Boolean, content: @Composable () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.r)
    Box(
        Modifier.fillMaxWidth().padding(start = if (mine) 44.dp else 0.dp, end = if (mine) 0.dp else 44.dp),
        contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier.widthIn(max = 560.dp).clip(shape)
                .background(if (mine) c.primary else c.surface2)
                .border(1.dp, if (mine) c.primary else c.line, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) { content() }
    }
}

@Composable
private fun AssistantMessage(content: String) {
    val c = Siva.c
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1600); copied = false } }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Bubble(false) {
            SelectionContainer {
                Text(renderMd(content), style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
        }
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { clipboard.setText(AnnotatedString(content)); copied = true }
                .heightIn(min = 36.dp).padding(horizontal = 6.dp).testTag("ai-copy"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SIcon(if (copied) SivaIcons.Check else SivaIcons.Copy, tint = c.muted, size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text(if (copied) tr("Көшірілді", "Скопировано", "Copied") else tr("Көшіру", "Скопировать", "Copy"),
                style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
    }
}

@Composable
private fun Composer(value: String, onChange: (String) -> Unit, busy: Boolean, onSend: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.sm + 2.dp)
    val can = value.isNotBlank() && !busy
    Column {
        Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(c.line))
        Row(Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            val hint = tr("Сұрағыңызды жазыңыз…", "Напишите вопрос…", "Write your question…")
            BasicTextField(
                value = value, onValueChange = onChange, maxLines = 5,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                cursorBrush = SolidColor(c.primary),
                modifier = Modifier.weight(1f).testTag("ai-input"),
                decorationBox = { inner ->
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(c.surface).border(1.dp, c.lineStrong, shape)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.muted)
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            val btnShape = RoundedCornerShape(Radii.sm + 2.dp)
            Box(
                Modifier.size(48.dp).clip(btnShape).background(if (can) c.primary else c.primary.copy(alpha = 0.45f))
                    .clickable(enabled = can, role = Role.Button, onClick = onSend).testTag("ai-send"),
                contentAlignment = Alignment.Center,
            ) { SIcon(SivaIcons.Send, tint = c.onPrimary, size = 20.dp, contentDescription = tr("Жіберу", "Отправить", "Send")) }
        }
    }
}
