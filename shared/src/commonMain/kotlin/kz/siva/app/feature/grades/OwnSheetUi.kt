package kz.siva.app.feature.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

/* Port of the «Баға есебі» half of components/views/grades.tsx: the student's own score sheet per subject (Р1, Р2, exam,
   FX retake, absences) with the admission rating, the final, the letter and «what do I need on the exam». Device-only. */

/** one line under a subject in the list (summary() of grades.tsx) */
internal fun summaryOf(lang: Lang, e: GradeEntry?, g: Grading): String {
    with(lang) {
        if (e == null) return xt("Балл енгізілмеген", "Баллы не введены")
        val parts = ArrayList<String>()
        val r = admission(e, g)
        val f = finalScore(e, g)
        if (r != null) parts.add(if (admissionPartial(e)) xt("1-рейтинг: {0}", "рейтинг 1: {0}", fmtScore(r)) else xt("рұқсат рейтингі {0}", "рейтинг допуска {0}", fmtScore(r)))
        if (f != null) parts.add(xt("қорытынды {0} · {1}", "итог {0} · {1}", fmtScore(f), letter(f, g)))
        else if (r != null && !admissionPartial(e)) parts.add(if (scoreState(e, g) == ScoreState.NotAdmitted) xt("емтиханға рұқсат жоқ", "нет допуска к экзамену") else xt("емтихан күтілуде", "ждёт экзамена"))
        if (e.absences != 0 || e.absenceLimit != null) parts.add(xt("қатыспаған: {0}", "пропуски: {0}", "${e.absences}${e.absenceLimit?.let { " / $it" } ?: ""}"))
        return parts.joinToString(" · ").ifEmpty { xt("Балл енгізілмеген", "Баллы не введены") }
    }
}

/** the «own sheet» tab as items of the screen's list */
internal fun LazyListScope.ownItems(ui: GradesUi, vm: GradesViewModel, onOpen: (String) -> Unit, onSubject: (String) -> Unit) {
    item {
        Muted(tx("Рейтингтерді (Р1, Р2), емтихан балын және қатыспаған сабақтарды өзіңіз жазып есептейсіз. Деректер тек осы құрылғыда.", "Вы сами вписываете рейтинги (Р1, Р2), балл экзамена и пропуски и считаете итог. Данные только на этом устройстве."))
    }
    if (!ui.loaded) {
        item { Muted(tx("Жүктелуде…", "Загрузка…")) }
    } else if (ui.subjects.isEmpty()) {
        item { Empty(SivaIcons.Grades, tx("Пәнді төменнен өзіңіз қосыңыз: оған аралық бақылау мен емтихан баллдарын енгізесіз.", "Добавьте предмет ниже сами: для него вы введёте баллы РК и экзамена.")) }
    } else {
        items(ui.subjects.size, key = { "own-" + ui.subjects[it].id }) { i ->
            val s = ui.subjects[i]
            val e = ui.scores.firstOrNull { it.subject == s.id }
            val abs = e?.let { absenceState(it.absences, it.absenceLimit) } ?: AbsenceState.None
            val lang = LocalLang.current
            RowItem(
                s.name, sub = summaryOf(lang, e, ui.grading), icon = SivaIcons.Grades, tone = if (abs == AbsenceState.Limit) 1 else 0, onClick = { onSubject(s.id) },
                trailing = { if (ui.pl != PlState.Off && e?.pl != null && (e.pl.rk1 != null || e.pl.rk2 != null || e.pl.exam != null)) Tag("Platonus", 4) },
            )
        }
    }
    item { AddSubjectCard(vm, onSubject) }
    item { FormulaCard(ui.grading, ui.formula, vm) }
    item {
        RowItem(tx("GPA калькуляторы", "Калькулятор GPA"), sub = tx("Қорытынды бағаларды GPA-ға толтыру", "Заполнить GPA итоговыми оценками"), icon = SivaIcons.Calc, onClick = { onOpen(ROUTE_GPA_SIM) })
    }
}

@Composable
private fun AddSubjectCard(vm: GradesViewModel, onSubject: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    SCard(modifier = Modifier.fillMaxWidth()) {
        SField(name, { name = it.take(120) }, tx("Пән қосу", "Добавить предмет"), placeholder = tx("мысалы: Экология", "например: Экология"), modifier = Modifier.testTag("grade-new"))
        Gap(8)
        SButton(tx("Қосу", "Добавить"), {
            when (val r = vm.addSubject(name)) {
                AddResult.Blank -> {}
                is AddResult.Exists -> { name = ""; onSubject(r.id) }
                is AddResult.Added -> name = ""
            }
        }, Modifier.fillMaxWidth().testTag("grade-add"), icon = SivaIcons.Plus, enabled = name.isNotBlank())
    }
}

@Composable
private fun FormulaCard(g: Grading, formula: Formula?, vm: GradesViewModel) {
    val lang = LocalLang.current
    var open by remember { mutableStateOf(false) }
    var exam by remember(g) { mutableStateOf(fmtScore(g.exam * 100)) }
    var min by remember(g) { mutableStateOf(fmtScore(g.minFinal)) }
    var err by remember { mutableStateOf(false) }
    SCard(modifier = Modifier.fillMaxWidth(), onClick = if (open) null else ({ open = true })) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                H3(tx("Есептеу формуласы", "Формула расчёта"))
                if (!open && formula != null) Muted(tx("Сіз өзгерткен мәндер қолданылуда.", "Используются ваши значения."))
            }
            if (!GRADING.confirmed) Tag(tx("расталмаған", "не подтверждена"), 3)
            LinkButton(if (open) tx("Жабу", "Скрыть") else tx("Ашу", "Открыть"), { open = !open })
        }
        if (open) {
            Gap(6)
            Body(tx("R = (Р1 + Р2) / 2; қорытынды = {0} % · R + {1} % · емтихан. Рұқсат пен өту шегі: {2}.", "R = (Р1 + Р2) / 2; итог = {0} % · R + {1} % · экзамен. Допуск и порог: {2}.", fmtScore(g.admission * 100), fmtScore(g.exam * 100), fmtScore(g.minFinal)))
            HowButton()
            Muted((if (lang == Lang.KK) GRADING.noteKk else GRADING.noteRu) + " " + (if (formula == null) "" else tx("Сіз өзгерткен мәндер қолданылуда.", "Используются ваши значения.")))
            Gap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SField(exam, { exam = it.filter(Char::isDigit).take(3) }, tx("Емтихан үлесі, %", "Доля экзамена, %"), keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
                SField(min, { min = it.filter(Char::isDigit).take(3) }, tx("Өту шегі", "Проходной балл"), keyboard = KeyboardType.Number, modifier = Modifier.weight(1f))
            }
            Gap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SButton(tx("Сақтау", "Сохранить"), { err = !vm.saveFormula(exam, min) }, kind = BtnKind.Secondary)
                if (formula != null) SButton(tx("Әдепкіге қайтару", "Сбросить"), { vm.resetFormula(); err = false }, kind = BtnKind.Ghost)
            }
            if (err) { Gap(6); Notice(tx("Емтихан үлесі 20–60 %, өту шегі 40–60 балл.", "Доля экзамена 20–60 %, порог 40–60 баллов."), danger = true) }
        }
    }
}

/** the typed score of one field: valid entries are saved at once, an invalid one is flagged and not counted */
@Composable
private fun ScoreField(label: String, value: Double?, onSave: (Double?) -> Unit, enabled: Boolean, platonus: Double?, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(value?.let { fmtScore(it) } ?: "") }
    var bad by remember { mutableStateOf(false) }
    // a value that arrives from outside (the Platonus gradebook, «Қолдану») shows up in the field
    LaunchedEffect(value) {
        val p = parseScore(text)
        if (p !is ScoreInput.Invalid && p.orNull() != value) { text = value?.let { fmtScore(it) } ?: ""; bad = false }
    }
    Column(modifier) {
        SField(
            text,
            { raw ->
                text = raw
                when (val p = parseScore(raw)) {
                    ScoreInput.Invalid -> bad = true
                    ScoreInput.Empty -> { bad = false; if (value != null) onSave(null) }
                    is ScoreInput.Num -> { bad = false; if (p.v != value) onSave(p.v) }
                }
            },
            label, keyboard = KeyboardType.Decimal, enabled = enabled,
            error = if (bad) tx("0–100, бір ондық таңбаға дейін", "От 0 до 100, не больше одного знака после запятой") else null,
        )
        if (platonus != null) {
            if (platonus == value) Muted(tx("Platonus-тан", "Из Platonus"))
            else Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Muted(tx("Platonus: {0}", "Platonus: {0}", fmtScore(platonus)))
                if (enabled) LinkButton(tx("Қолдану", "Применить"), { onSave(platonus) })
            }
        }
    }
}

@Composable
private fun LimitField(value: Int?, enabled: Boolean, onSave: (Int?) -> Unit) {
    var text by remember { mutableStateOf(value?.toString() ?: "") }
    LaunchedEffect(value) { if (text.toIntOrNull() != value && !(text.isEmpty() && value == null)) text = value?.toString() ?: "" }
    SField(
        text,
        { raw ->
            val t = raw.filter(Char::isDigit).take(3)
            text = t
            val n = t.toIntOrNull()
            if (t.isEmpty()) { if (value != null) onSave(null) } else if (n != null && n in 1..999 && n != value) onSave(n)
        },
        tx("Рұқсат етілген шек (білмесеңіз, бос қалдырыңыз)", "Допустимый лимит (если не знаете, оставьте пустым)"), keyboard = KeyboardType.Number, enabled = enabled,
    )
}

/** the sheet of one subject */
@Composable
internal fun SubjectSheet(s: GradeSubjectRef, e0: GradeEntry?, g: Grading, vm: GradesViewModel, showPlatonus: Boolean = true, onClose: () -> Unit) {
    val lang = LocalLang.current
    val e = e0 ?: emptyEntry(s.id, s.name)
    val ro = e.source == "import"
    fun set(patch: (GradeEntry) -> GradeEntry) = vm.edit(s, patch)
    val state = scoreState(e, g)
    val r = admission(e, g)
    val f = finalScore(e, g)
    val abs = absenceState(e.absences, e.absenceLimit)
    val reach = nextReachable(e, g)
    var confirmDelete by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Eyebrow(tx("Өз есебіңіз, ресми журнал емес", "Ваш личный учёт, не официальный журнал"))
        Text2(s.name)
        SCard(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    BigNum(fmtScore(r), modifier = Modifier.testTag("grade-r"))
                    Muted(if (admissionPartial(e)) tx("рейтинг (Р1 ғана)", "рейтинг (только Р1)") else tx("рұқсат рейтингі", "рейтинг допуска"))
                }
                Column(Modifier.weight(1f)) {
                    BigNum(if (f == null) "—" else "${fmtScore(f)} · ${letter(f, g)}", modifier = Modifier.testTag("grade-f"))
                    Muted(tx("қорытынды", "итог"))
                }
            }
            Gap(8)
            StateLine(e, g, state)
        }

        H3(tx("Баллдар", "Баллы"))
        SCard(modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ScoreField(tx("1-рейтинг (Р1)", "Рейтинг 1 (Р1)"), e.rk1, { v -> set { it.copy(rk1 = v) } }, !ro, e.pl?.rk1?.takeIf { showPlatonus }, Modifier.weight(1f).testTag("grade-rk1"))
                ScoreField(tx("2-рейтинг (Р2)", "Рейтинг 2 (Р2)"), e.rk2, { v -> set { it.copy(rk2 = v) } }, !ro, e.pl?.rk2?.takeIf { showPlatonus }, Modifier.weight(1f).testTag("grade-rk2"))
            }
            Gap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ScoreField(tx("Емтихан", "Экзамен"), e.exam, { v -> set { it.copy(exam = v) } }, !ro, e.pl?.exam?.takeIf { showPlatonus }, Modifier.weight(1f).testTag("grade-exam"))
                ScoreField(tx("Қайта тапсыру (FX)", "Пересдача (FX)"), e.retake, { v -> set { it.copy(retake = v) } }, !ro, null, Modifier.weight(1f))
            }
            Gap(4)
            Muted(tx("Әр балл 0–100. Қайта тапсырсаңыз, соңғы нәтиже есептеледі.", "Каждый балл 0–100. При пересдаче считается последний результат."))
        }

        if (r != null && !admissionPartial(e) && state != ScoreState.NotAdmitted && examOf(e) == null) {
            H3(tx("Емтиханнан қанша керек", "Сколько нужно на экзамене"))
            SCard(modifier = Modifier.fillMaxWidth()) {
                Row { Muted(tx("Баға", "Оценка"), Modifier.weight(1f)); Muted(tx("Емтихан", "Экзамен")) }
                for (row in needTable(e, g)) {
                    KeyValue(row.letter, if (row.need == null) tx("жетпейді", "недостижимо") else tx("кемінде {0}", "не меньше {0}", fmtScore(row.need)))
                }
            }
            if (reach != null) Body(tx("Ең жақын қолжетімді баға — {0}: емтиханнан кемінде {1} балл.", "Ближайшая достижимая оценка — {0}: на экзамене нужно не меньше {1}.", reach.letter, fmtScore(reach.need)))
        }

        H3(tx("Сабақтан қалу", "Пропуски"))
        SCard(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                BigNum("${e.absences}${e.absenceLimit?.let { " / $it" } ?: ""}", Modifier.weight(1f).testTag("grade-abs"))
                SButton("−1", { set { it.copy(absences = maxOf(0, it.absences - 1)) } }, kind = BtnKind.Ghost, enabled = !ro && e.absences > 0)
                Spacer(Modifier.width(8.dp))
                SButton(tx("+1 жоқ", "+1 пропуск"), { set { it.copy(absences = minOf(999, it.absences + 1)) } }, kind = BtnKind.Secondary, enabled = !ro)
            }
            Gap(8)
            LimitField(e.absenceLimit, !ro) { v -> set { it.copy(absenceLimit = v) } }
            when (abs) {
                AbsenceState.Limit -> { Gap(6); Notice(tx("Қалу шегіне жеттіңіз. Эдвайзерге не деканатқа хабарласып, себебін (анықтама болса) айтыңыз — көбіне жұмыс істеп шығуға болады.", "Достигнут лимит пропусков. Напишите эдвайзеру или в деканат и объясните причину (если есть справка) — часто пропуски можно отработать."), danger = true) }
                AbsenceState.Near -> { Gap(6); Body(tx("Шекке бір сабақ қалды.", "До лимита остался один пропуск.")) }
                else -> {}
            }
        }
        Muted(tx("Бұл өз есебіңіз, ресми журнал емес. Ресми бағаны университеттің жүйесінен тексеріңіз.", "Это ваш личный учёт, не официальный журнал. Официальные оценки проверяйте в системе университета."))
        if (confirmDelete) {
            Notice(if (s.custom) tx("Пән мен оның баллдары өшіріледі.", "Предмет и его баллы будут удалены.") else tx("Осы пәннің баллдары мен қатыспаған сабақтары өшіріледі.", "Баллы и пропуски этого предмета будут удалены."), danger = true)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SButton(tx("Өшіру", "Удалить"), { vm.delete(s); onClose() }, kind = BtnKind.Danger, icon = SivaIcons.Trash)
                SButton(tx("Болдырмау", "Отмена"), { confirmDelete = false }, kind = BtnKind.Ghost)
            }
        } else if (!ro) {
            SButton(if (s.custom) tx("Пәнді өшіру", "Удалить предмет") else tx("Баллдарды тазалау", "Очистить баллы"), { confirmDelete = true }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Trash)
        }
        Gap(16)
    }
}

@Composable
private fun Text2(text: String) = androidx.compose.material3.Text(text, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, color = Siva.c.text)

@Composable
private fun StateLine(e: GradeEntry, g: Grading, state: ScoreState) {
    val f = finalScore(e, g)
    when (state) {
        ScoreState.Empty -> Muted(tx("1- және 2-рейтингті (Р1, Р2) жазыңыз — рұқсат рейтингі мен емтиханға керек балл бірден шығады.", "Впишите рейтинги 1 и 2 (Р1, Р2) — рейтинг допуска и нужный балл на экзамене появятся сразу."))
        ScoreState.Partial -> Muted(tx("2-рейтингті (Р2) жазғанда рұқсат рейтингі мен емтиханға керек балл есептеледі.", "Когда впишете рейтинг 2 (Р2), посчитаем рейтинг допуска и нужный балл на экзамене."))
        ScoreState.NotAdmitted -> Body(tx("Емтиханға рұқсат жоқ: рейтинг {0}-ден төмен, рейтинг бойынша {1} балл жетпейді. Оқытушымен не эдвайзермен қайта тапсыру мүмкіндігін сөйлесіңіз.", "Нет допуска к экзамену: рейтинг ниже {0}, по РК не хватает {1} балла. Обсудите с преподавателем или эдвайзером возможность пересдачи.", fmtScore(g.minAdmission), fmtScore(admissionShortfall(e, g))))
        ScoreState.AwaitingExam -> Body(tx("Рұқсат бар, емтихан күтілуде.", "Допуск есть, экзамен впереди."))
        ScoreState.ExamFailed -> Body(tx("Емтихан {0}-ден төмен — пән жабылмады. Қайта тапсыру (FX) нәтижесін жоғарыға енгізіңіз.", "Экзамен ниже {0} — предмет не закрыт. Внесите результат пересдачи (FX) выше.", fmtScore(g.minExam)))
        ScoreState.Failed -> Body(tx("Қорытынды өту шегінен төмен.", "Итог ниже проходного."))
        ScoreState.Passed -> Body(tx("Пән жабылды: {0}.", "Предмет закрыт: {0}.", letter(f!!, g)))
    }
}

const val ROUTE_GPA_SIM = "gpa-sim"
const val ROUTE_SESSION_CALC = "session-calc"
