package kz.siva.app.feature.grades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.theme.Siva

/* Port of components/views/grades-help.tsx: the grade words a first-year student meets (ТК, РК, Р, рұқсат, емтихан,
   қорытынды, н, н.п., ОСӨЖ, GPA, транскрипт) in plain words, and the «Бағалар қалай есептеледі» explainer with one worked
   example computed by the app's own formula. */

enum class GradeTerm { Tk, Rk, R, Adm, Exam, Final, Abs, Np, Srsp, Gpa, Transcript, Avg }

private fun pct(x: Double) = fmtScore(jsRound(x * 100))

data class TermText(val name: String, val text: String)

fun termText(k: GradeTerm, lang: Lang, g: Grading = GRADING): TermText = with(lang) {
    when (k) {
        GradeTerm.Tk -> TermText(xt("Ағымдағы бақылау (ТК)", "Текущий контроль (ТК)"), xt("Әр сабақ түрінің апталық бағаларының орташасы, салмақпен қосылады: дәріс 0,2, ОСӨЖ 0,3, қалғаны практика мен зертханаға.", "Средние недельных оценок по видам занятий, сложенные с весами: лекция 0,2, СРСП 0,3, остальное — практика и лабораторные."))
        GradeTerm.Rk -> TermText(xt("Аралық бақылау (РК)", "Рубежный контроль (РК)"), xt("Сабақ түрлері ТК-ының қарапайым орташасы (салмақсыз); Platonus оны бүтінге дейін кесіп көрсетеді. РК1 — 1–7 апта, РК2 — 8–15 апта.", "Простое среднее ТК видов занятий (без весов); Platonus показывает его без дробной части. РК1 — недели 1–7, РК2 — недели 8–15."))
        GradeTerm.R -> TermText(xt("Рейтинг (Р1, Р2)", "Рейтинг (Р1, Р2)"), xt("Жартыжылдықтың бағасы: Р = (ТК + РК) / 2. Р1 — 1–7 апта, Р2 — 8–15 апта.", "Оценка половины семестра: Р = (ТК + РК) / 2. Р1 — недели 1–7, Р2 — недели 8–15."))
        GradeTerm.Adm -> TermText(xt("Рұқсат рейтингі", "Рейтинг допуска"), xt("Екі рейтингтің орташасы, (Р1 + Р2) / 2: кемінде {0} болса, емтиханға жіберіледі.", "Среднее двух рейтингов, (Р1 + Р2) / 2: если не меньше {0}, вас допускают к экзамену.", fmtScore(g.minAdmission)))
        GradeTerm.Exam -> TermText(xt("Емтихан", "Экзамен"), xt("Сессиядағы қорытынды емтихан, 0–100 балл: пән жабылу үшін кемінде {0} алу керек.", "Итоговый экзамен в сессию, 0–100 баллов: чтобы закрыть предмет, нужно не меньше {0}.", fmtScore(g.minExam)))
        GradeTerm.Final -> TermText(xt("Қорытынды баға", "Итоговая оценка"), xt("Рұқсат рейтингінің {0} %-ы мен емтиханның {1} %-ы қосылады; осы балдан әріптік баға (A, B+ …) шығады.", "Складываются {0} % рейтинга допуска и {1} % экзамена; из этого балла получается буквенная оценка (A, B+ …).", pct(g.admission), pct(g.exam)))
        GradeTerm.Abs -> TermText(xt("н — қатыспады", "н — отсутствие"), xt("Сабаққа келмедіңіз: бұл апта 0 балл болып есептеледі.", "Вы не пришли на занятие: эта неделя считается как 0 баллов."))
        GradeTerm.Np -> TermText(xt("н.п. — баға қарастырылмаған", "н.п. — оценка не предусмотрена"), xt("Бұл аптада бұл сабақ түріне баға қойылмайды, сондықтан есепке кірмейді.", "На этой неделе по этому виду занятий оценки нет, поэтому она не считается."))
        GradeTerm.Srsp -> TermText(xt("ОСӨЖ", "СРСП"), xt("Оқытушының басшылығымен студенттің өзіндік жұмысы: оқытушымен бірге орындайтын тапсырмалар.", "Самостоятельная работа студента под руководством преподавателя: задания, которые вы делаете вместе с преподавателем."))
        GradeTerm.Gpa -> TermText("GPA", xt("Әріптік бағалардың 0–4 шкаласындағы орташасы (A = 4,0), әр пән кредитіне қарай өлшенеді. Шәкіртақы мен грант кезінде жиі ескеріледі.", "Среднее буквенных оценок по шкале 0–4 (A = 4,0), каждый предмет весит по своим кредитам. Его часто учитывают при стипендии и гранте."))
        GradeTerm.Transcript -> TermText(xt("Транскрипт", "Транскрипт"), xt("Өткен семестрлердің барлық қорытынды бағалары мен GPA жазылған ресми тізім.", "Официальный список всех итоговых оценок прошлых семестров и GPA."))
        GradeTerm.Avg -> TermText(xt("Орташа рейтинг", "Средний рейтинг"), xt("Осы семестрдегі барлық пәннің қазіргі рейтингінің орташасы.", "Среднее текущих рейтингов всех предметов этого семестра."))
    }
}

/** a small «what is this?» line under a word: tap to show the one-sentence meaning (no hover on a phone) */
@Composable
fun Tip(k: GradeTerm) {
    var open by remember { mutableStateOf(false) }
    val t = termText(k, LocalLang.current)
    Column {
        LinkButton(tx("{0}: бұл не?", "{0}: что это?", t.name), { open = !open })
        if (open) Muted(t.text, Modifier.padding(horizontal = 6.dp))
    }
}

/** «Бағалар қалай есептеледі?»: a link-button that opens the explainer sheet */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowButton() {
    var open by remember { mutableStateOf(false) }
    LinkButton(tx("Бағалар қалай есептеледі?", "Как считаются оценки?"), { open = true })
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Siva.c.surface) {
            HowSheet()
        }
    }
}

/** the whole formula in words, step by step, with one worked example computed by the app's own formula */
@Composable
fun HowSheet() {
    val g = GRADING
    val lang = LocalLang.current
    val ex = Triple(80.0, 70.0, 85.0)
    val adm = (ex.first + ex.second) / 2
    val fin = finalScore(RkExam(ex.first, ex.second, ex.third))!!
    val steps = listOf(
        tx("1. Апталық бағалар", "1. Оценки по неделям") to tx("Әр аптада оқытушы 0–100 балл қояды. «н» — қатыспадыңыз (0 балл), «н.п.» — бұл аптаға баға жоқ (есепке кірмейді). Сабақ түрлері: дәріс, практикалық, зертханалық, ОСӨЖ (оқытушымен өзіндік жұмыс).", "Каждую неделю преподаватель ставит 0–100 баллов. «н» — вы отсутствовали (0 баллов), «н.п.» — оценки за неделю нет (не считается). Виды занятий: лекция, практика, лабораторная, СРСП (работа с преподавателем)."),
        tx("2. Екі рейтинг: Р1 және Р2", "2. Два рейтинга: Р1 и Р2") to tx("Семестр екіге бөлінеді: 1–7 апта және 8–15 апта. Әр бөлікте әр сабақ түрінің апталық бағаларының орташасы алынады. Ағымдағы бақылау (ТК) — олардың салмақпен қосындысы (дәріс 0,2, ОСӨЖ 0,3, қалғаны практика мен зертхана). Аралық бақылау (РК) — сол орташалардың қарапайым орташасы. Рейтинг Р = (ТК + РК) / 2: 1-рейтинг (Р1) және 2-рейтинг (Р2).", "Семестр делится на две части: недели 1–7 и 8–15. В каждой берётся среднее недельных оценок по каждому виду занятий. Текущий контроль (ТК) — их сумма с весами (лекция 0,2, СРСП 0,3, остальное — практика и лабораторные). Рубежный контроль (РК) — простое среднее тех же средних. Рейтинг Р = (ТК + РК) / 2: Р1 и Р2."),
        tx("3. Емтиханға рұқсат", "3. Допуск к экзамену") to tx("Рұқсат рейтингі = (Р1 + Р2) / 2. Ол кемінде {0} болса, емтиханға жіберілесіз; төмен болса — жоқ.", "Рейтинг допуска = (Р1 + Р2) / 2. Если он не меньше {0}, вас допускают к экзамену; если ниже — нет.", fmtScore(g.minAdmission)),
        tx("4. Қорытынды баға", "4. Итоговая оценка") to tx("Қорытынды = {0} × рұқсат + {1} × емтихан. Емтиханнан кемінде {2} алу керек. Қорытынды балл әріпке айналады.", "Итог = {0} × допуск + {1} × экзамен. На экзамене нужно не меньше {2}. Итоговый балл переводится в букву.", fmtScore(g.admission), fmtScore(g.exam), fmtScore(g.minExam)),
    )
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        H3(tx("Бағалар қалай есептеледі", "Как считаются оценки"))
        for ((h, p) in steps) SCard(modifier = Modifier.fillMaxWidth()) { H3(h); Gap(4); Body(p) }
        SCard(modifier = Modifier.fillMaxWidth()) {
            H3(tx("Мысал", "Пример")); Gap(4)
            Body(tx("Р1 = {0}, Р2 = {1} → рұқсат = ({0} + {1}) / 2 = {2}: емтиханға жіберілесіз.", "Р1 = {0}, Р2 = {1} → допуск = ({0} + {1}) / 2 = {2}: вы допущены.", fmtScore(ex.first), fmtScore(ex.second), fmtScore(adm)))
            Gap(4)
            Body(tx("Емтихан {0} → қорытынды = {1} × {2} + {3} × {0} = {4} → {5}.", "Экзамен {0} → итог = {1} × {2} + {3} × {0} = {4} → {5}.", fmtScore(ex.third), fmtScore(g.admission), fmtScore(adm), fmtScore(g.exam), fmtScore(fin), letter(fin)))
        }
        SCard(modifier = Modifier.fillMaxWidth()) {
            H3(tx("Әріптік бағалар", "Буквенные оценки")); Gap(4)
            for ((l, min) in g.letters.filter { it.first != "F" }) Row { Body("$l  ≥ ${fmtScore(min)}", bold = false) }
            Body(tx("F — {0}-ден төмен", "F — ниже {0}", fmtScore(g.minFinal)))
        }
        SCard(modifier = Modifier.fillMaxWidth()) { H3("GPA"); Gap(4); Body(termText(GradeTerm.Gpa, lang).text) }
        Muted(tx("Бұл SIVA-ның түсіндірмесі, Platonus журналының нақты беттерімен тексерілген. Ресми ереже — университеттің академиялық саясатында.", "Это объяснение SIVA, сверенное с реальными страницами журнала Platonus. Официальные правила — в академической политике университета."))
        Gap(20)
    }
}
