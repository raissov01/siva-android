package kz.siva.app.feature.quiz

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.nowMs
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.koinInject

/* Shared pieces of the quiz screens, in the app's flat theme (solid fills, 1px lines). The web's glass stage is not
   copied on purpose. Prompts, options and passages are plain text, as the web renders them (no markdown or math). */

/** the type names of components/quiz/common.tsx TYPE_NAMES */
fun typeName(type: String, lang: kz.siva.app.core.Lang): String = when (type) {
    QuestionType.MCQ -> lang.t("Бір жауап", "Один ответ", "Single choice")
    QuestionType.MCQ_MULTI -> lang.t("Бірнеше жауап", "Несколько ответов", "Multiple choice")
    QuestionType.TRUE_FALSE -> lang.t("Дұрыс / бұрыс", "Верно / неверно", "True / false")
    QuestionType.FILL_BLANK -> lang.t("Қысқа жауап", "Короткий ответ", "Short answer")
    QuestionType.REORDER -> lang.t("Ретімен қою", "Порядок", "Order")
    QuestionType.MATCHING -> lang.t("Сәйкестендіру", "Соответствие", "Matching")
    QuestionType.CATEGORIZATION -> lang.t("Топтарға бөлу", "Категории", "Categories")
    QuestionType.DROPDOWN -> lang.t("Тізімнен таңдау", "Выпадающий список", "Dropdown")
    QuestionType.POLL -> lang.t("Сауалнама", "Опрос", "Poll")
    QuestionType.HOTSPOT -> lang.t("Суреттегі аймақ", "Область на изображении", "Image area")
    QuestionType.LABELING -> lang.t("Суретке атау қою", "Подписи к изображению", "Image labels")
    QuestionType.COMPREHENSION -> lang.t("Мәтінді түсіну", "Понимание текста", "Reading")
    else -> type
}

/** loading / offline / server error / sign-in-needed states of a whole screen */
@Composable
fun QuizErrorBlock(error: QuizError, onRetry: (() -> Unit)?, onSignIn: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            error.offline -> Notice(tr("Серверге қосылу мүмкін болмады. Интернетті тексеріңіз.", "Нет связи с сервером. Проверьте интернет.",
                "Can't reach the server. Check your connection."), danger = true)
            else -> Notice(error.message.ifBlank { tr("Қате. Қайталап көріңіз.", "Ошибка. Попробуйте ещё раз.", "Something went wrong. Try again.") }, danger = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (error.unauthorized && onSignIn != null) SButton(tr("Кіру немесе аккаунт ашу", "Войти или создать аккаунт", "Sign in or create an account"), onSignIn)
            if (onRetry != null) SButton(tr("Қайталау", "Повторить", "Retry"), onRetry, kind = BtnKind.Ghost)
        }
    }
}

/** components/quiz/common.tsx AccountGate: the account wall for tabs and pages that need one */
@Composable
fun QuizAccountWall(onSignIn: () -> Unit, title: String = tr("Квиз жасау үшін аккаунт керек", "Чтобы создавать квизы, нужен аккаунт", "You need an account for quizzes")) {
    SCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
        Spacer(Modifier.height(8.dp))
        for (p in listOf(
            tr("Сұрақтарды өзің жазасың: бір жауапты, бірнеше жауапты, дұрыс/бұрыс, қысқа жауап және т.б.", "Вопросы пишете сами: один ответ, несколько ответов, верно/неверно, короткий ответ и другие типы.",
                "Write your own questions: single and multiple choice, true/false, short answer and more."),
            tr("Квизді тобыңмен бірге ойнайсың немесе үй тапсырмасы етіп бересің.", "Квиз можно играть всей группой или задать как домашнее задание.",
                "Play a quiz with your group or set it as homework."),
            tr("Квиздерің мен нәтиже тарихы аккаунтта сақталады.", "Ваши квизы и история результатов сохраняются в аккаунте.",
                "Your quizzes and results history are kept in your account."),
        )) Text("· $p", style = MaterialTheme.typography.bodyMedium, color = Siva.c.muted, modifier = Modifier.padding(vertical = 2.dp))
        Spacer(Modifier.height(12.dp))
        SButton(tr("Кіру немесе аккаунт ашу", "Войти или создать аккаунт", "Sign in or create an account"), onSignIn, Modifier.fillMaxWidth())
    }
}

/** a flat progress line (no Material indicator animation) */
@Composable
fun FlatProgress(value: Int, max: Int, modifier: Modifier = Modifier, label: String = "") {
    val c = Siva.c
    val f = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(Radii.pill)).background(c.surface2)
        .semantics { contentDescription = "$label $value / $max" }) {
        Box(Modifier.fillMaxWidth(f).height(6.dp).background(c.primary))
    }
}

/** answer.tsx Timer: counts down to [deadline], calls [onExpire] once at zero; the student may still answer */
@Composable
fun QuizTimer(deadline: Long, onExpire: (() -> Unit)? = null) {
    var now by remember(deadline) { mutableLongStateOf(nowMs()) }
    LaunchedEffect(deadline) {
        var fired = false
        while (true) {
            now = nowMs()
            if (now >= deadline && !fired) { fired = true; onExpire?.invoke() }
            if (now >= deadline) break
            delay(250)
        }
    }
    val left = QuizLogic.secondsLeft(deadline, now)
    val low = left <= 5
    Text(tr("Қалған уақыт", "Осталось времени", "Time left") + ": $left " + tr("с", "с", "s"),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = if (low) Siva.c.danger else Siva.c.muted)
}

/** an image of a question: bytes through [QuizMediaLoader] (session cookie for private quizzes), decoded on device */
@Composable
fun QuizImage(url: String, alt: String, modifier: Modifier = Modifier, overlay: (@Composable (w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp) -> Unit)? = null) {
    val loader: QuizMediaLoader = koinInject()
    var bmp by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        val b = loader.bytes(url)
        val img = b?.let { decodeImage(it) }
        if (img == null) failed = true else bmp = img
    }
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.sm)
    val b = bmp
    when {
        b != null -> BoxWithConstraints(modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape)
            .aspectRatio(b.width.toFloat() / b.height.coerceAtLeast(1))) {
            Image(b, alt, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            overlay?.invoke(maxWidth, maxHeight)
        }
        failed -> Notice(tr("Сурет жүктелмеді.", "Изображение не загрузилось.", "The image did not load."), danger = true)
        else -> Box(modifier.fillMaxWidth().height(160.dp).clip(shape).background(c.surface2), contentAlignment = Alignment.Center) {
            Text(tr("Медиа жүктелуде…", "Загрузка медиа…", "Loading media…"), color = c.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** question media above the answers: the image (not for hotspot/labeling — they draw it with zones) and audio */
@Composable
fun QuestionMedia(imageUrl: String?, audioUrl: String?, prompt: String) {
    if (!imageUrl.isNullOrEmpty()) QuizImage(imageUrl, prompt)
    if (!audioUrl.isNullOrEmpty()) Notice(tr("Бұл сұрақта аудио бар: оны сайтта тыңдауға болады.", "В этом вопросе есть аудио: его можно прослушать на сайте.",
        "This question has audio: listen to it on the site."))
}

/** a radio / checkbox row (.quiz-choice) */
@Composable
private fun Choice(text: String, selected: Boolean, multi: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.r)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
            .background(if (selected) c.primarySoft else c.surface)
            .border(1.dp, if (selected) c.primary else c.line, shape)
            .clickable(enabled = enabled, role = if (multi) Role.Checkbox else Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val markShape = if (multi) RoundedCornerShape(5.dp) else CircleShape
        Box(Modifier.size(20.dp).clip(markShape).background(if (selected) c.primary else c.surface).border(1.dp, if (selected) c.primary else c.lineStrong, markShape),
            contentAlignment = Alignment.Center) {
            if (selected) SIcon(SivaIcons.Check, tint = c.onPrimary, size = 14.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
    }
}

/** a labelled select (the web's <Select>): the chosen text or «Таңдаңыз», a menu of choices */
@Composable
fun SelectField(label: String, value: String?, choices: List<Pair<String, String>>, enabled: Boolean, onChange: (String?) -> Unit) {
    val c = Siva.c
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radii.sm)
    val choose = tr("Таңдаңыз", "Выберите", "Choose")
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(bottom = 4.dp))
        Box {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(c.surface).border(1.dp, c.lineStrong, shape)
                .clickable(enabled = enabled, role = Role.DropdownList) { open = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(choices.firstOrNull { it.first == value }?.second ?: choose, style = MaterialTheme.typography.bodyLarge,
                    color = if (value == null) c.muted else c.text, modifier = Modifier.weight(1f))
                SIcon(SivaIcons.Chev, tint = c.muted, size = 16.dp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(choose, color = c.muted) }, onClick = { open = false; onChange(null) })
                for ((k, t) in choices) DropdownMenuItem(text = { Text(t) }, onClick = { open = false; onChange(k) })
            }
        }
    }
}

private fun JsonElement?.asInt(): Int? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
private fun JsonElement?.asStr(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
private fun JsonElement?.asBool(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
private fun JsonElement?.asInts(): List<Int> = (this as? JsonArray)?.mapNotNull { it.asInt() } ?: emptyList()
private fun JsonElement?.asStrs(): List<String>? = (this as? JsonArray)?.mapNotNull { it.asStr() }
private fun JsonElement?.asMap(): Map<String, JsonElement> = (this as? JsonObject) ?: emptyMap()

/**
 * components/quiz/answer.tsx AnswerControl: the input for every question type. [order] is the visual option order
 * (shuffled when the quiz asks; answers stay original indexes); [orders] holds the comprehension sub-questions'.
 */
@Composable
fun AnswerControl(
    q: PlayQuestion,
    value: JsonElement?,
    onChange: (JsonElement?) -> Unit,
    enabled: Boolean = true,
    order: List<Int> = q.options.indices.toList(),
    orders: Map<String, List<Int>> = emptyMap(),
    hiddenOptions: List<Int> = emptyList(),
) {
    val c = Siva.c
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (q.type) {
            QuestionType.MCQ, QuestionType.MCQ_MULTI, QuestionType.POLL -> {
                val multi = q.type == QuestionType.MCQ_MULTI
                for (i in order.filter { it !in hiddenOptions && it in q.options.indices }) {
                    val chosen = if (multi) i in value.asInts() else value.asInt() == i
                    Choice(q.options[i], chosen, multi, enabled) {
                        if (multi) {
                            val a = value.asInts()
                            onChange(JsonArray((if (i in a) a - i else a + i).map { JsonPrimitive(it) }))
                        } else onChange(JsonPrimitive(i))
                    }
                }
            }
            QuestionType.DROPDOWN -> SelectField(tr("Жауап", "Ответ", "Answer"), value.asInt()?.toString(),
                order.filter { it in q.options.indices }.map { it.toString() to q.options[it] }, enabled) { v -> onChange(v?.toIntOrNull()?.let { JsonPrimitive(it) }) }
            QuestionType.TRUE_FALSE -> for (b in listOf(true, false)) {
                Choice(if (b) tr("Дұрыс", "Верно", "True") else tr("Бұрыс", "Неверно", "False"), value.asBool() == b, false, enabled) { onChange(JsonPrimitive(b)) }
            }
            QuestionType.FILL_BLANK -> SField(value.asStr() ?: "", { onChange(JsonPrimitive(it.take(200))) }, tr("Жауабыңыз", "Ваш ответ", "Your answer"), enabled = enabled)
            QuestionType.REORDER -> {
                Text(tr("Элементтерді жоғары / төмен батырмаларымен реттеңіз.", "Расположите элементы кнопками выше / ниже.", "Order the items with the up / down buttons."),
                    style = MaterialTheme.typography.bodySmall, color = c.muted)
                val all = value.asStrs() ?: q.items
                all.forEachIndexed { i, s ->
                    SCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}. $s", style = MaterialTheme.typography.bodyLarge, color = c.text, modifier = Modifier.weight(1f))
                            for (d in listOf(-1, 1)) {
                                val ok = enabled && i + d in all.indices
                                val desc = "$s: " + if (d < 0) tr("Жоғары", "Выше", "Up") else tr("Төмен", "Ниже", "Down")
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radii.sm)).clickable(enabled = ok, role = Role.Button) {
                                    val a = all.toMutableList(); val t = a[i]; a[i] = a[i + d]; a[i + d] = t
                                    onChange(JsonArray(a.map { JsonPrimitive(it) }))
                                }.semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
                                    Text(if (d < 0) "↑" else "↓", color = if (ok) c.text else c.lineStrong, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
                SButton(tr("Ретті растау", "Подтвердить порядок", "Confirm the order"), { onChange(JsonArray(all.map { JsonPrimitive(it) })) },
                    kind = BtnKind.Ghost, enabled = enabled)
            }
            QuestionType.MATCHING -> MappingInputs(q.lefts, q.rights, value, onChange, enabled)
            QuestionType.CATEGORIZATION -> MappingInputs(q.items, q.categories, value, onChange, enabled)
            QuestionType.HOTSPOT, QuestionType.LABELING -> {
                val hot = q.type == QuestionType.HOTSPOT
                if (!q.imageUrl.isNullOrEmpty()) QuizImage(q.imageUrl, q.prompt) { w, h ->
                    q.zones.forEachIndexed { i, z ->
                        val sel = hot && value.asStr() == z.id
                        val shape = RoundedCornerShape(6.dp)
                        Box(Modifier.offset(w * (z.x / 100).toFloat(), h * (z.y / 100).toFloat()).size(w * (z.w / 100).toFloat(), h * (z.h / 100).toFloat())
                            .clip(shape).background(if (sel) c.primary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.25f)).border(2.dp, if (sel) c.primary else c.text, shape)
                            .then(if (hot && enabled) Modifier.clickable(role = Role.Button) { onChange(JsonPrimitive(z.id)) } else Modifier),
                            contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = c.text, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (hot) SelectField(tr("Аймақ нөмірі", "Номер области", "Area number"), value.asStr(),
                    q.zones.mapIndexed { i, z -> z.id to "${i + 1}" }, enabled) { v -> onChange(v?.let { JsonPrimitive(it) }) }
                else {
                    val map = value.asMap()
                    q.zones.forEachIndexed { i, z ->
                        SelectField("${tr("Аймақ", "Область", "Area")} ${i + 1}", map[z.id].asStr()?.ifEmpty { null }, q.labels.map { it to it }, enabled) { v ->
                            onChange(JsonObject(map + (z.id to JsonPrimitive(v ?: ""))))
                        }
                    }
                }
            }
            QuestionType.COMPREHENSION -> {
                val map = value.asMap()
                if (!q.passage.isNullOrEmpty()) SCard(Modifier.fillMaxWidth(), fill = c.surface2) {
                    Text(q.passage, style = MaterialTheme.typography.bodyMedium, color = c.text)
                }
                q.subQuestions.forEachIndexed { i, s ->
                    Text(s.prompt, style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.padding(top = 6.dp))
                    AnswerControl(PlayQuestion(id = i.toLong(), position = i, type = s.type, prompt = s.prompt, options = s.options), map[s.id],
                        { v -> onChange(JsonObject(if (v == null) map - s.id else map + (s.id to v))) }, enabled,
                        orders["${q.id}/${s.id}"] ?: s.options.indices.toList())
                }
            }
            else -> Notice(tr("Бұл сұрақ түрі қосымшада әзірге көрсетілмейді.", "Этот тип вопроса пока не поддерживается в приложении.",
                "This question type is not supported in the app yet."))
        }
    }
}

@Composable
private fun MappingInputs(keys: List<String>, choices: List<String>, value: JsonElement?, onChange: (JsonElement?) -> Unit, enabled: Boolean) {
    val map = value.asMap()
    for (k in keys) SelectField(k, map[k].asStr()?.ifEmpty { null }, choices.map { it to it }, enabled) { v ->
        onChange(JsonObject(map + (k to JsonPrimitive(v ?: ""))))
    }
}

/** answer.tsx ReviewAnswer: one question of a result, given vs correct, the explanation and the source quote */
@Composable
fun ReviewAnswerCard(a: ReviewedAnswer, whyWrong: @Composable () -> Unit = {}) {
    val lang = LocalLang.current
    val c = Siva.c
    val view = a.view.copy(type = a.type)
    val state = if (!a.graded) 0 else if (a.isCorrect) 1 else 2
    SCard(Modifier.fillMaxWidth(), border = when (state) { 1 -> c.ink[2]; 2 -> c.danger; else -> c.line }) {
        Text("${a.position}. ${a.prompt}", style = MaterialTheme.typography.titleSmall, color = c.text)
        Spacer(Modifier.height(4.dp))
        Text(when (state) {
            0 -> tr("Сауалнама · бағаланбайды", "Опрос · без оценки", "Poll · not graded")
            1 -> tr("Дұрыс жауап", "Верный ответ", "Correct")
            else -> tr("Қате жауап", "Неверный ответ", "Wrong")
        }, style = MaterialTheme.typography.labelMedium, color = when (state) { 1 -> c.ink[2]; 2 -> c.danger; else -> c.muted })
        if (!a.imageUrl.isNullOrEmpty()) { Spacer(Modifier.height(8.dp)); QuizImage(a.imageUrl, a.prompt) }
        Spacer(Modifier.height(6.dp))
        Text(tr("Сіздің жауабыңыз:", "Ваш ответ:", "Your answer:") + " " + QuizLogic.answerText(a.given, view, lang), style = MaterialTheme.typography.bodyMedium, color = c.text)
        if (a.graded) Text(tr("Дұрыс жауап:", "Верный ответ:", "Correct answer:") + " " + QuizLogic.answerText(a.correct, view, lang),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = c.text)
        if (!a.explanation.isNullOrBlank()) Text(a.explanation, style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.padding(top = 4.dp))
        if (!a.sourceQuote.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            val cite = buildString {
                if (a.sourcePage > 0) append(tr("${a.sourcePage}-бет", "стр. ${a.sourcePage}", "p. ${a.sourcePage}"))
                if (!a.sourceFile.isNullOrBlank()) { if (isNotEmpty()) append(", "); append(a.sourceFile) }
            }
            SCard(Modifier.fillMaxWidth(), fill = c.surface2) {
                Text(tr("Жауап конспектіде мына жерде:", "Ответ в конспекте находится здесь:", "Where the answer is in the notes:") + " " + a.sourceQuote +
                    (if (cite.isNotEmpty()) " ($cite)" else ""), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }
        whyWrong()
    }
}

@Composable
fun StatusLine(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = Siva.c.muted) }
