package kz.siva.app.feature.campus.surveys

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.Acct
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.ChipRow
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.ErrorText
import kz.siva.app.feature.campus.LabeledCheck
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.acct
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

private val title @Composable get() = tr("Сауалнамалар", "Опросы", "Surveys")

/** One entry for `surveys` (the list) and `surveys:<id>` (answer one survey): [prm] is the part after `surveys:`. The whole service needs an account, as on the site. */
@Composable
fun SurveysScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    val id = prm.toLongOrNull()
    if (prm.isNotEmpty() && id == null) Column(Modifier.fillMaxSize()) { TopBar(title, onBack = onBack); Empty(SivaIcons.Survey, tr("Бет табылмады", "Страница не найдена", "Page not found"), Modifier.padding(16.dp)) }
    else if (id == null) SurveyListScreen(onBack, onOpen, onSignIn) else SurveyFlowScreen(id, onBack, onOpen, onSignIn)
}

@Composable
private fun Gate(onSignIn: () -> Unit) = SignInCard(tr("Сауалнамаға жауап беру үшін аккаунтқа кіріңіз. Анонимді сауалнамада жауабыңыз атыңызбен байланыспайды.",
    "Чтобы отвечать на опросы, войдите в аккаунт. В анонимном опросе ответ не связывается с вашим именем.",
    "Sign in to answer surveys. In an anonymous survey your answer is not linked to your name."), onSignIn)

@Composable
private fun SurveyListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: SurveyListViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.refresh() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { Gate(onSignIn) }
            else {
                st.error?.let { e -> item { ErrorLine(e) } }
                val list = st.data
                if (list == null) { if (st.error == null) item { Loading() } }
                else if (list.isEmpty()) item { Empty(SivaIcons.Survey, tr("Қазір сізге арналған ашық сауалнама жоқ.", "Сейчас нет открытых опросов для вас.", "There are no open surveys for you now.")) }
                else items(list, key = { it.id }) { s ->
                    SCard(Modifier.fillMaxWidth()) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
                        ChipRow {
                            if (s.anonymous) Tag(tr("Анонимді", "Анонимно", "Anonymous"), 2) else Tag(tr("Атыңызбен", "С именем", "With your name"))
                            Tag(tr("${s.questions.size} сұрақ", "${s.questions.size} вопр.", "${s.questions.size} questions"))
                            s.closesAt?.let { Tag(tr("Соңғы күн: ", "До: ", "Until: ") + it.take(10)) }
                            if (s.done) Tag(tr("Жауап берілді", "Ответ отправлен", "Answered"), 2)
                        }
                        if (!s.done) SButton(tr("Бастау", "Начать", "Start"), { onOpen(CampusRoutes.surveys(s.id.toString())) }, Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SurveyFlowScreen(id: Long, onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: SurveyFlowViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val answers by vm.answers.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val sendErr by vm.sendError.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    LaunchedEffect(id, acct) { if (acct == Acct.Ready) vm.open(id) }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val s = st.data
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { Gate(onSignIn) }
            else if (s == null) item {
                if (st.error != null && st.error?.code != "not_found") ErrorLine(st.error)
                else if (st.error != null) Empty(SivaIcons.Survey, tr("Сауалнама табылмады не жабылған.", "Опрос не найден или закрыт.", "The survey was not found or is closed."),
                    action = { SButton(tr("Сауалнамалар", "Опросы", "Surveys"), { onOpen(CampusRoutes.surveys()) }, kind = BtnKind.Secondary) })
                else Loading()
            }
            else if (done != null || s.done) item {
                val d = done
                val award = if (d != null && (d.xp > 0 || d.coins > 0)) listOfNotNull(if (d.xp > 0) "+${d.xp} XP" else null, if (d.coins > 0) tr("+${d.coins} монета", "+${d.coins} монет", "+${d.coins} coins") else null).joinToString(" · ") else ""
                SCard(Modifier.fillMaxWidth()) {
                    Text(tr("Рақмет! Жауабыңыз жіберілді.", "Спасибо! Ответ отправлен.", "Thank you! Your answer was sent."), style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
                    Text(tr("Жіберілген жауапты өзгертуге болмайды.", "Отправленный ответ изменить нельзя.", "A sent answer cannot be changed.") + if (award.isNotEmpty()) " $award" else "", style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 4.dp))
                    SButton(tr("Барлық сауалнамалар", "Все опросы", "All surveys"), { onOpen(CampusRoutes.surveys()) }, Modifier.padding(top = 8.dp), kind = BtnKind.Secondary)
                }
            }
            else if (step < 0) {
                item {
                    SCard(Modifier.fillMaxWidth()) {
                        Text(s.title, style = MaterialTheme.typography.titleLarge, color = Siva.c.text)
                        if (s.intro.isNotBlank()) Text(s.intro, style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
                        Text(if (s.anonymous) tr("Анонимді сауалнама: жауаптар атыңызсыз, уақытсыз сақталады; ұйымдастырушылар тек кемінде 5 адамның жиынтық нәтижесін көреді. Сіздің жауап бергеніңіз тек қайта дауыс бермеу үшін бір жақты кодпен белгіленеді.",
                            "Анонимный опрос: ответы хранятся без имени и времени; организаторы видят только сводку минимум по 5 людям. Факт ответа отмечается односторонним кодом — только чтобы нельзя было голосовать дважды.",
                            "Anonymous survey: answers are stored without your name and time; organisers see only a summary of at least 5 people. The fact of answering is marked by a one-way code, only to prevent voting twice.")
                            else tr("Бұл сауалнама анонимді емес: жауабыңыз аккаунтыңызбен байланысады, бірақ ұйымдастырушылар тек жиынтық нәтижені көреді.",
                            "Этот опрос не анонимный: ответ связан с аккаунтом, но организаторы видят только сводные результаты.",
                            "This survey is not anonymous: the answer is linked to your account, but organisers see only summary results."),
                            style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 8.dp))
                        SButton(tr("Бастау", "Начать", "Start") + " · " + tr("${s.questions.size} сұрақ", "${s.questions.size} вопр.", "${s.questions.size} questions"), { vm.start() },
                            Modifier.fillMaxWidth().padding(top = 10.dp), enabled = s.questions.isNotEmpty())
                    }
                }
            } else {
                val qs = s.questions
                val q = qs.getOrNull(step)
                if (q != null) {
                    val last = step == qs.size - 1
                    val a = answers[q.id]
                    val ok = canContinue(q, a)
                    item {
                        Column(Modifier.fillMaxWidth().height(4.dp).background(Siva.c.line)) {
                            Row(Modifier.fillMaxWidth(flowPct(step + 1, qs.size) / 100f).height(4.dp).background(Siva.c.primary)) {}
                        }
                    }
                    item { Text(tr("${step + 1}/${qs.size} сұрақ", "Вопрос ${step + 1} из ${qs.size}", "Question ${step + 1} of ${qs.size}"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                    item { SCard(Modifier.fillMaxWidth()) { QuestionInput(q, a) { vm.answer(q.id, it) } } }
                    item { ErrorText(sendErr) }
                    item {
                        ChipRow {
                            SButton(tr("Артқа", "Назад", "Back"), { vm.back() }, kind = BtnKind.Ghost)
                            SButton(if (last) tr("Жіберу", "Отправить", "Send") else tr("Келесі", "Далее", "Next"), { if (last) vm.submit() else vm.next() }, enabled = ok, loading = busy)
                        }
                    }
                    if (last) item { Text(tr("Жібергеннен кейін жауапты өзгертуге болмайды.", "После отправки ответ изменить нельзя.", "After sending, the answer cannot be changed."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                }
            }
        }
    }
}

@Composable
private fun ScaleRow(max: Int, v: Int, label: String, minLabel: String?, maxLabel: String?, set: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Siva.c.text)
        ChipRow { (1..max).forEach { n -> Chip("$n", v == n, { set(n) }) } }
        if (!minLabel.isNullOrBlank() || !maxLabel.isNullOrBlank()) Text("1 — ${minLabel.orEmpty()}   $max — ${maxLabel.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
    }
}

@Composable
private fun QuestionInput(q: Question, v: Answer?, set: (Answer) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(q.text + if (q.required) " *" else "", style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
        Text(if (q.required) tr("Міндетті сұрақ", "Обязательный вопрос", "Required question") else tr("Міндетті емес — өткізіп жіберуге болады", "Необязательный — можно пропустить", "Optional: you can skip it"),
            style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
        if (!q.help.isNullOrBlank()) Text(q.help, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
        when (q.type) {
            "single" -> q.options.orEmpty().forEachIndexed { i, o -> Chip(o, (v as? Answer.Num)?.n == i, { set(Answer.Num(i)) }, Modifier.fillMaxWidth()) }
            "multiple" -> q.options.orEmpty().forEachIndexed { i, o -> LabeledCheck(o, (v as? Answer.Many)?.v?.contains(i) == true) { set(toggleOption(v, i)) } }
            "scale" -> ScaleRow(q.max ?: 5, (v as? Answer.Num)?.n ?: 0, tr("Бағаңыз", "Ваша оценка", "Your rating"), q.minLabel, q.maxLabel) { set(Answer.Num(it)) }
            "text" -> {
                val t = (v as? Answer.Text)?.s.orEmpty()
                SField(t, { set(Answer.Text(it.take(500))) }, q.text, singleLine = false, minLines = 4)
                Text("${t.length}/500", style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
            }
            "matrix" -> {
                val rows = q.rows.orEmpty()
                val cur = (v as? Answer.Many)?.v?.takeIf { it.size == rows.size } ?: rows.map { 0 }
                rows.forEachIndexed { i, r ->
                    ScaleRow(q.max ?: 5, cur[i], r, if (i == rows.size - 1) q.minLabel else null, if (i == rows.size - 1) q.maxLabel else null) { n -> set(Answer.Many(cur.mapIndexed { j, x -> if (j == i) n else x })) }
                }
            }
        }
    }
}
