package kz.siva.app.feature.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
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

/* Port of components/views/session-calc.tsx: the gradebook in what-if mode. Subjects are listed by where the student has to
   act first; a subject asks one question («what will you average in the remaining classes?»), a number or a chip fills every
   empty week and the answer follows in one sentence. Week-by-week typing sits under «Апта бойынша өзгерту». Typed marks stay
   on this phone (per account, year and term) and are never sent anywhere. */

private val CHIPS = listOf(60, 70, 80, 90, 100)

private fun f1(v: Double?) = if (v == null) "—" else fmtScore(v)

@Composable
fun SessionCalcScreen(onBack: () -> Unit, vm: SessionCalcViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(tx("Сессия калькуляторы", "Калькулятор сессии"), onBack = onBack)
        when (val s = st) {
            CalcState.Loading -> Loading()
            CalcState.SignedOut -> Empty(SivaIcons.Calc, tx("Platonus бағаларын көру үшін аккаунтқа кіріңіз.", "Войдите в аккаунт, чтобы видеть оценки из Platonus."), Modifier.padding(16.dp))
            // Platonus is off on the server: a neutral line, no «connect Platonus», no «no grades this term»
            CalcState.Off -> Empty(SivaIcons.Calc, tx("Сессия калькуляторы қазір қолжетімді емес.", "Калькулятор сессии сейчас недоступен."), Modifier.padding(16.dp).testTag("calc-off"))
            CalcState.Empty -> Empty(SivaIcons.Calc, tx("Platonus журналында бұл семестрге баға әлі жоқ. Оқытушы баға қойғанда осында өзі шығады; жоғарыдағы «Жаңарту» батырмасымен қазір тексеруге болады.", "В журнале Platonus за этот семестр оценок пока нет. Когда преподаватель поставит оценку, она появится здесь сама; проверить сейчас можно кнопкой «Обновить» выше."), Modifier.padding(16.dp))
            is CalcState.Failed -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Notice(errText(LocalLang.current, s.error), danger = true)
                SButton(tx("Қайта көру", "Повторить"), { vm.load() }, kind = BtnKind.Secondary)
            }
            is CalcState.Ready -> {
                val subjects = remember(s.book) { s.book.subjects.withIndex().sortedWith(compareBy({ STATUS_RANK[subjectCalcStatus(it.value).kind] ?: 9 }, { it.index })).map { it.value } }
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tag(tx("болжам", "прогноз"), 3) }
                            Muted(tx("Емтиханға жіберілесіз бе және емтиханнан қанша алу керек — осыны есептейді. Нақты бағаларыңыз өзгермейді, жазғаныңыз тек осы құрылғыда қалады.", "Считает, допустят ли вас к экзамену и сколько на нём нужно набрать. Реальные оценки не меняются, введённое остаётся только на этом устройстве."))
                            if (s.showHint) StepsCard(vm)
                            HowButton()
                            if (s.typed.isNotEmpty()) SButton(tx("Барлығын тазалау", "Очистить всё"), { vm.clearAll() }, kind = BtnKind.Ghost)
                        }
                    }
                    items(subjects, key = { it.name }) { subj ->
                        SubjectCalcCard(subj, s.typed[subj.name] ?: emptyMap(), open == subj.name, { open = if (open == subj.name) null else subj.name }, vm)
                    }
                    item { Muted(tx("Есеп Platonus журналының ережесімен жасалған, бірақ бұл болжам, ресми баға емес: ±1 балл айырма болуы мүмкін.", "Расчёт сделан по правилу журнала Platonus, но это прогноз, не официальная оценка: возможна разница ±1 балл.")) }
                }
            }
        }
    }
}

@Composable
private fun StepsCard(vm: SessionCalcViewModel) {
    SCard(modifier = Modifier.fillMaxWidth()) {
        H3(tx("Қалай қолдану керек", "Как пользоваться"))
        Gap(4)
        Body("1. " + tx("Пәнді таңдаңыз — қауіптілері жоғарыда.", "Выберите предмет — рискованные вверху."))
        Body("2. " + tx("Қалған сабақтарға күтетін бағаңызды қойыңыз (мысалы, 70).", "Поставьте оценку, которую ждёте на оставшихся занятиях (например, 70)."))
        Body("3. " + tx("Емтиханға жіберілетініңізді және емтиханнан қанша керек екенін көресіз.", "Увидите, допустят ли вас к экзамену и сколько нужно на нём набрать."))
        Gap(8)
        SButton(tx("Түсінікті", "Понятно"), { vm.closeHint() }, kind = BtnKind.Secondary)
    }
}

@Composable
private fun CalcStatusBadge(st: CalcStatus, typed: Boolean) {
    val c = Siva.c
    val a = st.admission?.let { fmtScore(it) } ?: ""
    val (text, bg, fg) = when (st.kind) {
        CalcStatusKind.None -> Triple(tx("Баға әлі жоқ", "Оценок пока нет"), c.surface2, c.muted)
        CalcStatusKind.Exam -> Triple(tx("Емтихан бағасы қойылды", "Экзамен в журнале"), c.surface2, c.text)
        CalcStatusKind.NoShow -> Triple(tx("Емтиханға келмеген", "Не явился на экзамен"), c.dangerSoft, c.danger)
        CalcStatusKind.Admitted -> Triple(if (typed) tx("Жіберіледі · рұқсат {0}", "Допуск будет · {0}", a) else tx("Жіберілді · рұқсат {0}", "Допущен · {0}", a), c.pale[2], c.ink[2])
        CalcStatusKind.NotAdmitted -> Triple(tx("Жіберілмейді · рұқсат {0}", "Не допущен · {0}", a), c.dangerSoft, c.danger)
        CalcStatusKind.Risky -> Triple(tx("Қауіпті · {0}", "Под угрозой · {0}", a) + if (st.weeksLeft != 0) tx(" · {0} апта қалды", " · осталось {0} нед.", st.weeksLeft) else "", c.dangerSoft, c.danger)
        CalcStatusKind.Open -> Triple(tx("Әзірше белгісіз · {0} апта қалды", "Пока неизвестно · осталось {0} нед.", st.weeksLeft), c.pale[4], c.ink[4])
    }
    Pill(text, bg, fg)
}

@Composable
private fun SubjectCalcCard(s0: PlGradeSubject, typed: SubjectTyped, open: Boolean, toggle: () -> Unit, vm: SessionCalcViewModel) {
    val lang = LocalLang.current
    val c = remember(s0) { forCalc(s0) }
    val pending = c !== s0
    val p = remember(c, typed) { predict(c, typed) }
    val st = remember(s0, typed) { subjectCalcStatus(s0, typed) }
    val base = remember(c) { Triple(minAvgForAdmission(c), weeksLeft(c), emptySlots(c).size) }
    val closed = c.finalControl.trim().isNotEmpty()
    val ask = base.third > 0 && !closed
    SCard(modifier = Modifier.fillMaxWidth().testTag("sc-" + s0.name), onClick = toggle) {
        H3(s0.name)
        Gap(6)
        CalcStatusBadge(st, p.typedCount > 0)
        if (p.typedCount > 0) Muted(tx("болжам қойылды", "прогноз введён"), Modifier.padding(top = 4.dp))
        if (open) {
            Gap(10)
            if (ask) AvgQuestion(s0, typed, base.second, vm)
            if (pending) Muted(tx("Platonus қазір «недоп.» деп тұр — бағалар әлі толық емес.", "В Platonus сейчас «недоп.» — оценки ещё не полные."), Modifier.padding(top = 6.dp))
            Gap(8)
            Verdict(p, st, base.first, if (closed) 0 else base.second)
            ExamNeed(p)
            Numbers(p, if (closed && p.typedCount == 0) st.admission else null)
            Gap(8)
            if (s0.groups.isEmpty()) Muted(tx("Бұл пәннің апталық журналы жоқ.", "У этого предмета нет журнала по неделям."))
            else WeekEditor(s0, typed, vm, lang)
            if (p.typedCount > 0) { Gap(8); SButton(tx("Болжамды тазалау", "Очистить прогноз"), { vm.clear(s0.name) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
        }
    }
}

@Composable
private fun Verdict(p: Prediction, st: CalcStatus, minAvg: Int?, left: Int) {
    val min = fmtScore(GRADING.minAdmission)
    val howMuch = when {
        left == 0 -> null
        st.unreachable -> tx("Қалған сабақтардың бәрінен 100 алсаңыз да, рұқсат {0}-ге жетпейді — оқытушымен не эдвайзермен сөйлесіңіз.", "Даже со 100 на всех оставшихся занятиях допуск не дойдёт до {0} — поговорите с преподавателем или эдвайзером.", min)
        minAvg == null -> null
        minAvg == 0 -> tx("Рұқсатқа жететін балды жинап қойдыңыз.", "Баллов на допуск уже достаточно.")
        else -> tx("Жіберілу үшін қалған сабақтарда орта есеппен кемінде {0} алу керек.", "Для допуска на оставшихся занятиях нужно в среднем не меньше {0}.", minAvg)
    }
    val adm = st.admission?.let { fmtScore(it) } ?: ""
    var bad = false
    var ok = false
    val main = when {
        st.kind == CalcStatusKind.None -> tx("Бұл пәнде әлі баға жоқ.", "По этому предмету оценок пока нет.")
        st.kind == CalcStatusKind.Exam -> p.finalValue?.let { tx("Емтихан бағасы журналда: қорытынды {0} ({1}).", "Экзамен в журнале: итог {0} ({1}).", fmtScore(roundPl(it)), letter(it)) } ?: tx("Емтихан бағасы журналда.", "Экзамен в журнале.")
        st.kind == CalcStatusKind.NoShow -> { bad = true; tx("Platonus: емтиханға келмеген («н»). Қайта тапсыру туралы эдвайзерден не деканаттан біліңіз.", "Platonus: неявка на экзамен («н»). О пересдаче узнайте у эдвайзера или в деканате.") }
        st.kind == CalcStatusKind.NotAdmitted && st.platonus == ExamWord.NotAdmitted -> { bad = true; if (st.admission != null) tx("Platonus: емтиханға жіберілмеген (рұқсат {0}).", "Platonus: не допущен к экзамену (допуск {0}).", adm) else tx("Platonus: емтиханға жіберілмеген.", "Platonus: не допущен к экзамену.") }
        st.kind == CalcStatusKind.Admitted -> { ok = true; tx("Емтиханға жіберілесіз (рұқсат {0}).", "Вы допущены к экзамену (допуск {0}).", adm) }
        st.kind == CalcStatusKind.NotAdmitted -> {
            bad = true
            if (minAvg != null && minAvg > 0 && left > 0) tx("Жіберілмейсіз: рұқсат {0}, кемінде {1} керек — қалған сабақтарда орта есеппен кемінде {2} алу керек.", "Не допущены: допуск {0}, нужно не меньше {1} — на оставшихся занятиях нужно в среднем не меньше {2}.", adm, min, minAvg)
            else tx("Жіберілмейсіз: рұқсат {0}, кемінде {1} керек.", "Не допущены: допуск {0}, нужно не меньше {1}.", adm, min)
        }
        else -> tx("Әзірше белгісіз: {0} апта қалды, қазіргі рейтинг {1}.", "Пока неизвестно: осталось {0} нед., текущий рейтинг {1}.", st.weeksLeft, adm)
    }
    val extra = if (st.kind == CalcStatusKind.Open || st.kind == CalcStatusKind.Risky) howMuch else null
    Body(main + (extra?.let { " $it" } ?: ""), bold = true, color = if (bad) Siva.c.danger else if (ok) Siva.c.ink[2] else Siva.c.text)
}

@Composable
private fun ExamNeed(p: Prediction) {
    val need = p.need ?: return
    Gap(8)
    H3(tx("Емтиханнан қанша алу керек", "Сколько нужно на экзамене"))
    p.reach?.let { Body(tx("Ең жақын қолжетімді баға — {0}: емтиханнан кемінде {1}.", "Ближайшая достижимая оценка — {0}: на экзамене не меньше {1}.", it.letter, fmtScore(it.need))) }
    for (n in need) KeyValue(tx("{0} үшін", "на {0}", n.letter), if (n.need == null) tx("жетпейді", "недостижимо") else fmtScore(n.need))
}

@Composable
private fun Numbers(p: Prediction, printed: Double?) {
    Gap(8)
    SCard(modifier = Modifier.fillMaxWidth()) {
        KeyValue(tx("1-рейтинг (Р1)", "Рейтинг 1 (Р1)"), f1(p.h1?.r) + (p.h1?.let { " (ТК ${f1(it.tk)} · РК ${fmtScore(it.rk)})" } ?: ""))
        KeyValue(tx("2-рейтинг (Р2)", "Рейтинг 2 (Р2)"), f1(p.h2?.r) + (p.h2?.let { " (ТК ${f1(it.tk)} · РК ${fmtScore(it.rk)})" } ?: ""))
        val adm = p.admission
        KeyValue(tx("Рұқсат рейтингі", "Рейтинг допуска") + " · " + tx("кемінде {0}", "минимум {0}", fmtScore(GRADING.minAdmission)),
            if (printed != null) fmtScore(printed) else if (adm == null) "—" else if (p.partial || !p.complete) f1(adm) else fmtScore(roundPl(adm)))
        p.finalValue?.let { KeyValue(tx("Қорытынды", "Итог") + " · " + tx("емтихан {0}", "экзамен {0}", f1(p.exam)), fmtScore(roundPl(it))) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AvgQuestion(s: PlGradeSubject, typed: SubjectTyped, left: Int, vm: SessionCalcViewModel) {
    val cur = uniformAvg(s, typed)
    var draft by remember { mutableStateOf<String?>(null) }
    val value = draft ?: (cur as? Uniform.Value)?.let { fmtScore(it.v) } ?: ""
    val bad = parseTyped(value) == ScoreInput.Invalid
    H3(tx("Қалған сабақтарда орта есеппен қанша балл аласыз?", "Сколько баллов в среднем получите на оставшихся занятиях?"))
    Muted(tx("{0} апта қалды. Бұл баға барлық бос апталарға бірдей қойылады.", "Осталось {0} нед. Эта оценка ставится во все пустые недели сразу.", left))
    Gap(6)
    SField(value, { raw -> draft = raw; val v = parseTyped(raw); if (v !is ScoreInput.Invalid) vm.fill(s, v.orNull()) }, "0–100", keyboard = KeyboardType.Number,
        error = if (bad) tx("0-ден 100-ге дейінгі сан жазыңыз.", "Введите число от 0 до 100.") else null)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (v in CHIPS) Chip(v.toString(), (cur as? Uniform.Value)?.v == v.toDouble(), { draft = null; vm.fill(s, v.toDouble()) })
    }
    if (cur == Uniform.Mixed) Muted(tx("Апталар бөлек өзгертілген. Жаңа баға таңдасаңыз, барлық бос апта соған ауысады.", "Недели изменены по отдельности. Если выбрать оценку здесь, все пустые недели получат её."), Modifier.padding(top = 4.dp))
}

/** «Апта бойынша өзгерту»: per group the empty weeks as number fields (0–100); an invalid entry is flagged and not counted */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekEditor(s: PlGradeSubject, typed: SubjectTyped, vm: SessionCalcViewModel, lang: Lang) {
    var show by remember { mutableStateOf(false) }
    kz.siva.app.ui.components.LinkButton(if (show) tx("Жабу", "Скрыть") else tx("Апта бойынша өзгерту", "Изменить по неделям"), { show = !show })
    if (!show) return
    Muted(tx("Әр бос аптаға жеке баға жазыңыз. Нақты бағалар өзгермейді; сіздің болжамыңыз үзік сызықпен белгіленеді.", "Впишите оценку в каждую пустую неделю отдельно. Реальные оценки не меняются; ваш прогноз отмечен пунктиром."))
    for ((i, g) in s.groups.withIndex()) {
        val gid = groupId(g, i)
        val weeks = emptyWeeks(g)
        Gap(6)
        H3(groupLabel(lang, g.code))
        if (g.teacher.isNotBlank()) Muted(g.teacher)
        if (weeks.isEmpty()) Muted(tx("Бос апта жоқ — барлық бағалар қойылған.", "Пустых недель нет — все оценки выставлены."))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (w in weeks) {
                val key = slotKey(gid, w)
                var text by remember(key) { mutableStateOf(typed[key]?.let { fmtScore(it) } ?: "") }
                val bad = parseTyped(text) == ScoreInput.Invalid
                SField(
                    text, { raw -> text = raw.take(5); val v = parseTyped(raw); vm.set(s.name, key, if (v is ScoreInput.Invalid) null else v.orNull()) },
                    tx("{0}-апта", "{0} нед.", w), keyboard = KeyboardType.Decimal, modifier = Modifier.width(110.dp),
                    error = if (bad) "0–100" else null,
                )
            }
        }
    }
}
