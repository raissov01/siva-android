package kz.siva.app.feature.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/* ---------- «Қайталау» ---------- */

/** «Қайталау»: today's spaced-repetition pass over all decks, or over one subject's (`subjectId`).
    Answers the web views `review` and `review:<subject id>`. */
@Composable
fun ReviewScreen(onBack: () -> Unit, subjectId: String? = null, vm: ReviewViewModel = koinViewModel()) {
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Қайталау", "Повторение", "Review"), onBack = onBack)
        ReviewPane(vm, subjectId, onBack)
    }
}

/** the review content (no title bar): used by the Review screen and the «Оқу құралдары» tab */
@Composable
internal fun ReviewPane(vm: ReviewViewModel, subjectId: String?, onBack: (() -> Unit)?) {
    val c = Siva.c
    val lang = LocalLang.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val subjects by vm.subjects.collectAsStateWithLifecycle()
    val retention by vm.retention.collectAsStateWithLifecycle()
    val subject = subjectId?.let { id -> subjects.firstOrNull { it.id == id } }
    LaunchedEffect(subject?.id, subjectId) { vm.start(subject) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!ui.started) return@Column
        val card = ui.queue.firstOrNull()
        if (card == null) {
            val text = if (ui.done > 0) tr(
                "Бүгінге бітті: ${ui.done} жауап. Келесі қайталау күні сақталды.",
                "На сегодня всё: ответов ${ui.done}. Дата следующего повтора сохранена.",
                "Done for today: ${ui.done} answers. The next review dates are saved.",
            ) else tr("Бүгін қайталайтын карточка жоқ.", "Сегодня повторять нечего.", "Nothing to review today.")
            if (onBack != null) {
                Empty(SivaIcons.Check, text, action = { SButton(tr("Артқа", "Назад", "Back"), onBack, kind = BtnKind.Ghost) })
            } else {
                Empty(SivaIcons.Check, text)
            }
        } else {
            val pre = vm.preview() ?: emptyMap()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Hint(tr("Қалды", "Осталось", "Left") + ": ${ui.queue.size}")
                Hint((ui.subject?.name ?: tr("Барлық жиындар", "Все наборы", "All decks")) + if (card.isNew) " · " + tr("жаңа", "новая", "new") else "")
            }
            FlashCard(
                eyebrow = if (ui.flipped) tr("Жауап", "Ответ", "Answer") else tr("Сұрақ", "Вопрос", "Question"),
                text = if (ui.flipped) card.a else card.q,
                hint = if (ui.flipped) null else tr("Ойша жауап беріп, түртіңіз", "Ответьте мысленно и нажмите", "Answer in your head, then tap"),
                cite = if (ui.flipped) card.src else null,
                onClick = { vm.flip() },
            )
            if (ui.flipped) {
                Text(tr("Қаншалықты есте қалды?", "Насколько хорошо помните?", "How well do you remember?"), style = MaterialTheme.typography.labelMedium, color = c.muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (g in Grade.entries) {
                        GradeButton(gradeLabel(g, lang), daysText(pre[g] ?: 0, lang), g, Modifier.weight(1f)) { vm.answer(g) }
                    }
                }
            } else {
                SButton(tr("Жауапты көрсету", "Показать ответ", "Show the answer"), { vm.flip() }, Modifier.fillMaxWidth().testTag("review-show"))
            }
            Hint(
                tr(
                    "Аралықпен қайталау (FSRS): жақсы білетін карточка сирек, қиыны жиі шығады.",
                    "Интервальное повторение (FSRS): то, что знаете хорошо, — реже, трудное — чаще.",
                    "Spaced repetition (FSRS): what you know well comes up less often, what is hard comes up more.",
                ),
            )
        }
        PaceChoice(retention) { vm.setRetention(it) }
    }
}

private fun gradeLabel(g: Grade, lang: Lang): String = when (g) {
    Grade.AGAIN -> lang.t("Қайта", "Снова", "Again")
    Grade.HARD -> lang.t("Қиын", "Трудно", "Hard")
    Grade.GOOD -> lang.t("Жақсы", "Хорошо", "Good")
    Grade.EASY -> lang.t("Оңай", "Легко", "Easy")
}

@Composable
private fun GradeButton(label: String, days: String, g: Grade, modifier: Modifier, onClick: () -> Unit) {
    val c = Siva.c
    val (bg, fg, line) = when (g) {
        Grade.AGAIN -> Triple(c.dangerSoft, c.danger, c.dangerSoft)
        Grade.HARD -> Triple(Color.Transparent, c.text, c.line)
        Grade.GOOD -> Triple(c.primary, c.onPrimary, c.primary)
        Grade.EASY -> Triple(c.primarySoft, c.primary, c.primarySoft)
    }
    val shape = RoundedCornerShape(Radii.sm + 2.dp)
    Column(
        modifier.heightIn(min = 56.dp).clip(shape).background(bg).border(1.dp, line, shape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Text(days, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** «Қайталау қарқыны»: the desired retention of the scheduler */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaceChoice(value: Double, onChange: (Double) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("review-pace"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Hint(tr("Қайталау қарқыны", "Темп повторения", "Review pace"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in Srs.RETENTIONS) Chip("${jsRound(r * 100).toInt()}%", r == value, { onChange(r) })
        }
        Hint(
            tr(
                "Қанша пайызын есте сақтағыңыз келеді: жоғары болса карточка жиірек қайталанады, төмен болса сирегірек.",
                "Сколько хотите помнить: чем выше процент, тем чаще повторяются карточки; чем ниже, тем реже.",
                "How much you want to remember: a higher percentage repeats cards more often, a lower one less often.",
            ),
        )
    }
}

/* ---------- «Фокус» ---------- */

/** «Фокус»: a work / rest timer tied to a subject, 25 + 5, 50 + 10 or an own length. The timer is the stored start
    and end instants of the session, not a running counter: leave the screen and come back, the time is right.
    A system notification at the end is not part of the app yet. Answers the web view `focus`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(onBack: () -> Unit, subjectId: String? = null, vm: FocusViewModel = koinViewModel()) {
    val c = Siva.c
    val lang = LocalLang.current
    val ui by vm.ui.collectAsStateWithLifecycle()
    val subjects by vm.subjects.collectAsStateWithLifecycle()
    val st = ui.state
    val live = st.phase == Phase.RUNNING || st.phase == Phase.BREAK
    // repaint twice a second while a phase is running; the instants decide what is shown, the loop only redraws
    LaunchedEffect(live) {
        vm.tick()
        while (live) { delay(500); vm.tick() }
    }
    // a subject chosen on its page: focus:<subject id>
    LaunchedEffect(subjectId, subjects.size) {
        if (subjectId != null && st.phase == Phase.IDLE && subjects.any { it.id == subjectId } && st.subject != subjectId) vm.setSubject(subjectId)
    }
    var draft by remember { mutableStateOf<String?>(null) }
    val isOwn = Focus.PRESETS.none { it.work == st.work && it.rest == st.rest }
    val custom = isOwn || draft != null
    val ownText = draft ?: st.work.toString()
    val left = Focus.remainingMs(st, ui.now)
    val shown = when (st.phase) {
        Phase.RUNNING, Phase.BREAK -> Focus.clock(left)
        Phase.DONE -> "00:00"
        else -> Focus.clock(st.work * Focus.MIN_MS)
    }
    val subjectName = subjects.firstOrNull { it.id == st.subject }?.name ?: ""
    val phaseLabel = when (st.phase) {
        Phase.RUNNING -> tr("Фокус уақыты", "Время фокуса", "Focus time")
        Phase.BREAK -> tr("Үзіліс", "Перерыв", "Break")
        Phase.DONE -> tr("Сессия аяқталды", "Сессия завершена", "Session finished")
        else -> tr("Бастауға дайын", "Готов к старту", "Ready to start")
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Фокус", "Фокус", "Focus"), onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding().navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hint(
                tr(
                    "Таймер құрылғы сағатымен жұмыс істейді: бетті жапсаңыз да, экран құлыпталса да уақыт дұрыс қалады.",
                    "Таймер считает по часам устройства: закрытая страница и заблокированный экран его не сбивают.",
                    "The timer follows the device clock: closing the screen or locking the phone does not throw it off.",
                ),
            )
            Text(tr("Пән", "Предмет", "Subject"), style = MaterialTheme.typography.labelMedium, color = c.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val enabled = st.phase == Phase.IDLE
                Chip(tr("Пәнсіз", "Без предмета", "No subject"), subjectName.isEmpty(), { if (enabled) vm.setSubject("") })
                for (s in subjects) Chip(s.name, s.id == st.subject, { if (enabled) vm.setSubject(s.id) })
            }
            if (st.phase == Phase.IDLE) {
                Text(tr("Ұзақтығы", "Длительность", "Length"), style = MaterialTheme.typography.labelMedium, color = c.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in Focus.PRESETS) {
                        Chip("${p.work} + ${p.rest} " + tr("мин", "мин", "min"), !custom && st.work == p.work, { draft = null; vm.pickPreset(p) })
                    }
                    Chip(tr("Өз уақытым", "Своё время", "Own time"), custom, { draft = st.work.toString() })
                }
                if (custom) {
                    SField(
                        ownText,
                        { v ->
                            val t = v.filter { it.isDigit() }.take(3)
                            draft = t
                            t.toIntOrNull()?.let { vm.setOwnWork(it) }
                        },
                        tr("Жұмыс, мин (${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX})", "Работа, мин (${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX})", "Work, min (${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX})"),
                        keyboard = KeyboardType.Number,
                        error = if (!Focus.validWork(ownText.toIntOrNull() ?: -1)) tr("${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX}", "${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX}", "${Focus.CUSTOM_MIN}–${Focus.CUSTOM_MAX}") else null,
                        modifier = Modifier.testTag("focus-own"),
                    )
                }
                if (isOwn) Hint(tr("Үзіліс: ${st.rest} мин", "Перерыв: ${st.rest} мин", "Break: ${st.rest} min"))
            }

            // the clock
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(phaseLabel + if (subjectName.isNotEmpty() && st.phase != Phase.IDLE) " · $subjectName" else "", style = MaterialTheme.typography.titleSmall, color = c.muted)
                Text(shown, style = MaterialTheme.typography.displaySmall.copy(fontSize = 56.sp, lineHeight = 64.sp), color = c.text, modifier = Modifier.testTag("focus-clock"))
                if (live) FlatMeter(Focus.progress(st, ui.now).toFloat())
            }

            when (st.phase) {
                Phase.IDLE -> SButton(tr("Бастау", "Начать", "Start"), { vm.start() }, Modifier.fillMaxWidth().testTag("focus-start"), icon = SivaIcons.Clock)
                Phase.RUNNING -> {
                    SButton(tr("Сессияны тоқтату", "Остановить сессию", "Stop the session"), { vm.stop() }, Modifier.fillMaxWidth().testTag("focus-stop"), kind = BtnKind.Secondary)
                    Hint(
                        if (Focus.countsNow(st, ui.now)) tr("Қазір тоқтатсаңыз да, өткен минуттар есептеледі.", "Если остановить сейчас, пройденные минуты засчитаются.", "If you stop now, the minutes so far still count.")
                        else tr("Қазір тоқтатсаңыз, сессия есептелмейді: кемінде 90 % өтуі керек.", "Если остановить сейчас, сессия не засчитается: нужно пройти не меньше 90 %.", "If you stop now, the session will not count: at least 90 % has to pass."),
                    )
                }
                Phase.BREAK -> {
                    Text(
                        tr("Журналға ${st.credited} мин жазылды. Тұрыңыз, су ішіңіз.", "В журнал записано ${st.credited} мин. Встаньте, выпейте воды.", "${st.credited} min logged. Stand up, drink some water."),
                        style = MaterialTheme.typography.bodyMedium, color = c.text,
                    )
                    SButton(tr("Үзілісті өткізу", "Пропустить перерыв", "Skip the break"), { vm.stop() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                }
                Phase.DONE -> {
                    Text(
                        tr("Сессия аяқталды: журналға ${st.credited} мин жазылды.", "Сессия завершена: в журнал записано ${st.credited} мин.", "Session finished: ${st.credited} min logged."),
                        style = MaterialTheme.typography.bodyMedium, color = c.text,
                    )
                    SButton(tr("Жаңа сессия", "Новая сессия", "New session"), { vm.again() }, Modifier.fillMaxWidth())
                }
            }
            val stopped = ui.stopped
            if (stopped != null && st.phase == Phase.IDLE) {
                Notice(
                    if (stopped.counted) tr("Сессия есептелді: ${stopped.minutes} мин", "Сессия засчитана: ${stopped.minutes} мин", "Session counted: ${stopped.minutes} min")
                    else tr("Сессия есептелмеді: 90 %-ға жетпеді.", "Сессия не засчитана: не дошла до 90 %.", "Session not counted: it did not reach 90 %."),
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(tr("Бүгін", "Сегодня", "Today") + ": " + StudyLogs.fmtDuration(ui.today.focusMin, lang), style = MaterialTheme.typography.bodyMedium, color = c.text)
                Text(tr("Осы апта", "Эта неделя", "This week") + ": " + StudyLogs.fmtDuration(ui.week.focusMin, lang), style = MaterialTheme.typography.bodyMedium, color = c.text)
            }
            Hint(
                tr(
                    "Сессия аяқталғанда жүйелік хабарлама шықпайды: таймерге қайта кіріңіз, уақыт сақталған.",
                    "Системного уведомления по окончании пока нет: вернитесь к таймеру, время сохранено.",
                    "There is no system notification at the end yet: come back to the timer, the time is kept.",
                ),
            )
            Hint(tr("Деректер тек осы құрылғыда сақталады.", "Данные хранятся только на этом устройстве.", "Data is kept on this device only."))
        }
    }
}
