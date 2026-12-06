package kz.siva.app.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.ApiException
import kz.siva.app.platform.pad2
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/* Port of components/views/gradebook.tsx: the Platonus gradebook (read only). Per subject the one number that matters now
   with its meaning in words and a plain status (жақсы / шекте / қауіпті, өтті once passed; subjectView), a tap opens the
   marks by their plain names and the weekly marks per group. The laptop table is not ported: a phone gets the cards. */

private fun dmyhm(iso: String): String {
    val at = AlmatyDate.parseInstant(iso) ?: return iso
    val d = at.let { AlmatyDate.today(it) }
    return "${pad2(d.day)}.${pad2(d.month.ordinal + 1)}.${d.year} ${AlmatyDate.hmOf(at)}"
}

private fun dm(ymd: String) = ymd.substring(8, 10) + "." + ymd.substring(5, 7)

internal fun termName(lang: Lang, n: Int): String =
    if (n < 0) lang.xt("Қосымша кезең {0}", "Дополнительный период {0}", -n) else lang.xt("{0}-семестр", "{0}-й семестр", n)

internal fun groupLabel(lang: Lang, code: String): String {
    val gt = groupKind(code)
    return with(lang) {
        when (gt.kind) {
            GroupKind.Lecture -> xt("Дәріс", "Лекция")
            GroupKind.Practice -> xt("Практикалық", "Практика")
            GroupKind.Lab -> xt("Зертханалық", "Лабораторная")
            GroupKind.Srsp -> xt("ОСӨЖ (оқытушымен өзіндік жұмыс)", "СРСП (работа с преподавателем)")
            GroupKind.Other -> gt.suffix.ifEmpty { xt("Топ", "Группа") }
        }
    }
}

internal fun resultName(lang: Lang, r: GradeResult): String = with(lang) {
    when (r) {
        is GradeResult.Final -> xt("Қорытынды балл", "Итоговый балл")
        is GradeResult.Rating -> if (r.label == "Р2") xt("2-рейтинг (Р2)", "Рейтинг 2 (Р2)") else xt("1-рейтинг (Р1)", "Рейтинг 1 (Р1)")
        is GradeResult.Admission -> xt("Рұқсат рейтингі", "Рейтинг допуска")
        GradeResult.None -> xt("Нәтиже әлі жоқ", "Результата пока нет")
    }
}

/** one plain sentence: what the status means for this subject; it names the number the status comes from */
internal fun statusText(lang: Lang, v: SubjectView, raw: String, g: Grading = GRADING): String {
    val r = v.result
    val min = fmtScore(g.minAdmission)
    val a = v.admission?.let { fmtScore(it) } ?: ""
    val one = if (r is GradeResult.Rating) fmtScore(r.value) else ""
    val lbl = if (r is GradeResult.Rating) r.label else ""
    val other = v.other ?: ""
    val need = v.need?.let { fmtScore(it) } ?: ""
    val letterOf = (r as? GradeResult.Final)?.letter ?: ""
    return with(lang) {
        when (v.why) {
            StatusWhy.FinalPass -> if (letterOf.isNotEmpty()) xt("Пән жабылды: {0}.", "Предмет закрыт: {0}.", letterOf) else xt("Пән жабылды.", "Предмет закрыт.")
            StatusWhy.FinalFail ->
                if (r is GradeResult.Final && r.percent >= g.minFinal - EPS) xt("Platonus-та қорытынды баға — {0}: пән жабылмады.", "В Platonus итоговая оценка — {0}: предмет не закрыт.", r.letter)
                else xt("Қорытынды өту шегінен ({0}) төмен: пән жабылмады.", "Итог ниже проходного ({0}): предмет не закрыт.", fmtScore(g.minFinal))
            StatusWhy.ExamBelow -> xt("Емтихан {0} — өту шегінен ({1}) төмен: пән жабылмады.", "Экзамен {0} — ниже проходного ({1}): предмет не закрыт.", raw, fmtScore(g.minExam))
            StatusWhy.ExamFail -> xt("Platonus-та «{0}»: бақылау тапсырылмаған. Қайта тапсыру жайын эдвайзерден біліңіз.", "В Platonus «{0}»: контроль не сдан. О пересдаче узнайте у эдвайзера.", raw)
            StatusWhy.NotAdmitted -> xt("Platonus-та «недоп.»: емтиханға жіберілмегенсіз. Эдвайзерге хабарласыңыз.", "В Platonus «недоп.»: вы не допущены к экзамену. Свяжитесь с эдвайзером.")
            StatusWhy.AdmBelow -> xt("Рұқсат рейтингі {0}: емтиханға жіберілу үшін кемінде {1} керек.", "Рейтинг допуска {0}: для допуска к экзамену нужно не меньше {1}.", a, min)
            StatusWhy.AdmOk -> xt("Рұқсат рейтингі {0}: емтиханға жіберілуге жетеді (шегі — {1}).", "Рейтинг допуска {0}: хватает для допуска к экзамену (порог — {1}).", a, min)
            StatusWhy.OneBelow -> xt("{0} {1} — {2}-ден төмен. Емтиханға жіберілу үшін {3}-ден кемінде {4} керек.", "{0} {1} — ниже {2}. Для допуска к экзамену на {3} нужно не меньше {4}.", lbl, one, min, other, need)
            StatusWhy.OneUnreachable -> xt("{0} {1}: {2} 100 болса да, рұқсат рейтингі {3}-ге жетпейді. Эдвайзерге хабарласыңыз.", "{0} {1}: даже со 100 на {2} рейтинг допуска не дойдёт до {3}. Свяжитесь с эдвайзером.", lbl, one, other, min)
            StatusWhy.OneOk -> xt("{0} {1}. Емтиханға жіберілу үшін {2}-ден кемінде {3} жеткілікті.", "{0} {1}. Для допуска к экзамену на {2} хватит {3}.", lbl, one, other, need)
            null -> ""
        }
    }
}

@Composable
private fun ResultBadge(r: GradeResult) {
    if (r is GradeResult.None) { BigNum("—", color = Siva.c.muted); return }
    val v = resultValue(r) ?: 0.0
    val (bg, fg) = bandColors(band(v))
    val sub = when (r) { is GradeResult.Final -> r.letter.ifEmpty { "%" }; is GradeResult.Admission -> tx("Рұқсат", "Допуск"); is GradeResult.Rating -> r.label; else -> "" }
    Column(Modifier.clip(RoundedCornerShape(Radii.sm)).background(bg).padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(fmtScore(v), style = MaterialTheme.typography.titleLarge, color = fg)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = fg)
    }
}

/** the journal tab as items of the screen's list */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.journalItems(ui: GradesUi, vm: GradesViewModel, onOpen: (String) -> Unit, onSubject: (PlGradeSubject) -> Unit) {
    when (val pl = ui.pl) {
        PlState.Loading -> item { Loading() }
        PlState.Off -> {}
        PlState.SignedOut -> item { Empty(SivaIcons.Grades, tx("Platonus бағаларын көру үшін аккаунтқа кіріңіз.", "Войдите в аккаунт, чтобы видеть оценки из Platonus.")) }
        is PlState.Failed -> item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Notice(if (pl.error.offline) tx("Серверге қосылу мүмкін болмады. Интернетті тексеріңіз.", "Нет связи с сервером. Проверьте интернет.") else pl.error.message.ifBlank { tx("Болмады", "Не получилось") }, danger = true)
                SButton(tx("Қайта көру", "Повторить"), { vm.refresh() }, kind = BtnKind.Secondary)
            }
        }
        is PlState.Ready -> {
            val snap = pl.data.data.gradebook
            val current = snap?.data
            if (current == null || (current.subjects.isEmpty() && current.year == 0)) {
                item {
                    if (pl.data.status == "none") Empty(SivaIcons.Grades, tx("Platonus-ты қоссаңыз, пәндер мен бағалар өзі түседі", "Если подключить Platonus, предметы и оценки появятся сами") + ". " + tx("Platonus-ты сайттан қосасыз.", "Platonus подключается на сайте."))
                    else Empty(SivaIcons.Grades, tx("Platonus журналында бұл семестрге баға әлі жоқ. Оқытушы баға қойғанда осында өзі шығады; жоғарыдағы «Жаңарту» батырмасымен қазір тексеруге болады.", "В журнале Platonus за этот семестр оценок пока нет. Когда преподаватель поставит оценку, она появится здесь сама; проверить сейчас можно кнопкой «Обновить» выше."))
                }
            } else {
                val tv = ui.term
                val shown = tv?.book ?: current
                val isCurrent = tv == null
                item { TermPicker(current, tv, vm) }
                if (isCurrent && snap.fetchedAt.isNotEmpty()) item {
                    val stale = pl.data.status == "expired"
                    val line = if (stale) tx("Сақталған көшірме: {0}. Platonus сессиясы аяқталғандықтан бағалар жаңармайды.", "Сохранённая копия: {0}. Сессия Platonus истекла, оценки не обновляются.", dmyhm(snap.fetchedAt))
                    else tx("Platonus-тан алынды: {0}", "Получено из Platonus: {0}", dmyhm(snap.fetchedAt)) + if (pl.fromCache) " · " + tx("Сақталған көшірме", "Сохранённая копия") else ""
                    if (stale) Notice(line, danger = true) else Muted(line)
                }
                if (tv != null) {
                    if (tv.loading) item { Loading() }
                    tv.error?.let { err -> item { Notice(if (err == "other_term") tx("Platonus басқа семестрдің журналын қайтарды.", "Platonus вернул журнал за другой семестр.") else err, danger = true) } }
                    if (tv.cached && tv.fetchedAt.isNotEmpty()) item { Muted(tx("Сақталған көшірме", "Сохранённая копия") + " · " + dmyhm(tv.fetchedAt)) }
                }
                if (tv == null || tv.book != null) {
                    item { Tiles(shown, if (isCurrent) pl.data.data.calendar?.data?.events else null) }
                    if (isCurrent && shown.subjects.isNotEmpty()) item {
                        SButton(tx("Сессия калькуляторы", "Калькулятор сессии"), { onOpen(ROUTE_SESSION_CALC) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Calc)
                        Muted(tx("Емтиханға жіберілесіз бе, емтиханнан қанша керек — тексеру", "Допустят ли к экзамену и сколько на нём нужно — проверить"), Modifier.padding(top = 4.dp))
                    }
                    item { LegendCard() }
                    if (shown.subjects.isEmpty()) item { Muted(tx("Platonus журналында бұл семестрге баға әлі жоқ", "В журнале Platonus за этот семестр оценок пока нет")) }
                    items(shown.subjects.size, key = { "pl-${shown.year}-${shown.term}-$it" }) { i -> SubjectCard(shown.subjects[i]) { onSubject(shown.subjects[i]) } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TermPicker(current: PlGradebook, tv: TermView?, vm: GradesViewModel) {
    val lang = LocalLang.current
    val ch = termChoices(current)
    val selYear = tv?.year ?: current.year
    val selTerm = tv?.term ?: current.term
    if (ch.years.size > 1 || ch.terms.size > 1) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (y in ch.years) Chip("$y–${y + 1}", y == selYear, { vm.pickTerm(y, selTerm, current) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in ch.terms) Chip(termName(lang, n), n == selTerm, { vm.pickTerm(selYear, n, current) })
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tag("${current.year}–${current.year + 1}", 4)
            Body(termName(lang, current.term))
        }
    }
}

@Composable
private fun Tiles(book: PlGradebook, events: List<PlCalEvent>?) {
    val avg = averageRating(book.subjects)
    val abs = totalAbsences(book.subjects)
    val rk = nextBoundary(events, AlmatyDate.today().toString())
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(tx("Орташа рейтинг", "Средний рейтинг"), avg?.let { fmtScore(it) } ?: "—", null, Modifier.weight(1f))
            Tile(tx("Пәндер", "Предметы"), book.subjects.size.toString(), null, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(tx("Қатыспаған сабақ (н)", "Пропуски (н)"), abs.toString(), null, Modifier.weight(1f))
            if (rk != null) Tile(tx("Келесі бақылау", "Следующий контроль"), if (rk.number != null) "РК${rk.number}" else "РК", if (rk.start == rk.end) dm(rk.start) else "${dm(rk.start)}–${dm(rk.end)}", Modifier.weight(1f))
            else Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(label: String, value: String, sub: String?, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(Radii.r)).border(1.dp, Siva.c.line, RoundedCornerShape(Radii.r)).padding(12.dp)) {
        Eyebrow(label)
        BigNum(value)
        if (sub != null) Muted(sub)
    }
}

@Composable
private fun LegendCard() {
    var open by remember { mutableStateOf(false) }
    SCard(modifier = Modifier.fillMaxWidth(), onClick = if (open) null else ({ open = true })) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                H3(tx("Белгілер мен қысқартулар", "Обозначения и сокращения"))
                Muted("ТК, РК, Р, н, н.п.")
            }
            kz.siva.app.ui.components.LinkButton(if (open) tx("Жабу", "Скрыть") else tx("Ашу", "Открыть"), { open = !open })
        }
        if (open) {
            Gap(8)
            Legend()
            Gap(8)
            Abbr()
            HowButton()
        }
    }
}

@Composable
private fun Legend() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LegendRow("н", tx("н — сабаққа қатыспадыңыз (0 балл)", "н — вы отсутствовали (0 баллов)"), CellKind.Abs)
        LegendRow("н.п.", tx("н.п. — бұл аптаға баға қарастырылмаған (есепке кірмейді)", "н.п. — оценка за неделю не предусмотрена (не считается)"), CellKind.Np)
        LegendRow("", tx("бос — баға әлі қойылмаған", "пусто — оценки ещё нет"), CellKind.Empty)
        Muted(tx("түсі: ≥ 90 · 75–89 · 50–74 · 50-ден төмен", "цвет: ≥ 90 · 75–89 · 50–74 · ниже 50"))
    }
}

@Composable
private fun LegendRow(sym: String, text: String, kind: CellKind) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WeekBox(Cell(0, kind, null, sym), size = 30, showWeek = false)
        Muted(text, Modifier.weight(1f))
    }
}

@Composable
private fun Abbr() {
    val lang = LocalLang.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Muted("ТК — " + tx("ағымдағы бақылау: сабақ түрлерінің орташа бағалары салмақпен (дәріс 0,2, ОСӨЖ 0,3, қалғаны практика / зертхана)", "текущий контроль: средние по видам занятий с весами (лекция 0,2, СРСП 0,3, остальное — практика / лабораторные)"))
        Muted("РК — " + tx("аралық бақылау: сол орташалардың салмақсыз орташасы", "рубежный контроль: те же средние без весов"))
        Muted("Р1, Р2 — " + tx("1- және 2-рейтинг, (ТК + РК) / 2: 1–7 және 8–15 апталар", "рейтинги 1 и 2, (ТК + РК) / 2: недели 1–7 и 8–15"))
        Muted(tx("Рұқсат", "Допуск") + " — " + tx("(Р1 + Р2) / 2: емтиханға жіберілу үшін кемінде {0}", "(Р1 + Р2) / 2: для допуска к экзамену не меньше {0}", fmtScore(GRADING.minAdmission)))
        Muted(tx("ОСӨЖ", "СРСП") + " — " + termText(GradeTerm.Srsp, lang).text)
        Muted(tx("Жақсы · Шекте · Қауіпті", "Хорошо · На грани · Опасно") + " — " + tx("рұқсат рейтингі (тек Р1 болса — Р1) 75 және жоғары · {0}–74 · {0}-ден төмен (емтиханға рұқсат шегі)", "рейтинг допуска (пока есть только Р1 — Р1) 75 и выше · {0}–74 · ниже {0} (порог допуска к экзамену)", fmtScore(GRADING.minAdmission)))
        Muted(tx("Өтті", "Сдано") + " — " + tx("пән жабылды: қорытынды мен әріп Platonus-та", "предмет закрыт: итог и буква в Platonus"))
    }
}

@Composable
private fun SubjectCard(s: PlGradeSubject, open: () -> Unit) {
    val lang = LocalLang.current
    val v = subjectView(s)
    val r = v.result
    val abs = absences(s.groups)
    val exam = s.finalControl.trim()
    SCard(modifier = Modifier.fillMaxWidth(), onClick = open) {
        Text(s.name, style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
        Gap(8)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ResultBadge(r)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Muted(resultName(lang, r))
                v.status?.let { StatusPill(it) }
            }
        }
        Gap(8)
        if (v.why != null) Body(statusText(lang, v, exam)) else Muted(tx("Баға әлі қойылмаған", "Оценок пока нет"))
        if ((v.exam == ExamText.Pass || v.exam == ExamText.Other) && r !is GradeResult.Final) Body(tx("Емтихан: {0}", "Экзамен: {0}", exam))
        Gap(6)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (abs != 0) Muted(tx("Қатыспаған (н): {0}", "Пропуски (н): {0}", abs), Modifier.weight(1f)) else Box(Modifier.weight(1f))
            Muted(tx("Апталық бағалар", "Оценки по неделям"))
        }
    }
}

/** one week of one group: the week number above, the mark below; «н» rose, «н.п.» grey, a week still to come empty */
@Composable
private fun WeekBox(c: Cell, size: Int = 40, showWeek: Boolean = true, typed: Boolean = false) {
    val col = Siva.c
    val (bg, fg) = when (c.kind) {
        CellKind.Num -> bandColors(band(c.value!!))
        CellKind.Abs -> col.dangerSoft to col.danger
        CellKind.Np -> col.surface2 to col.muted
        CellKind.Text -> col.surface2 to col.text
        CellKind.Empty -> col.surface to col.muted
    }
    val v = when (c.kind) {
        CellKind.Num -> kotlin.math.round(c.value!!).toLong().toString()
        CellKind.Np -> "н.п."
        CellKind.Abs -> "н"
        CellKind.Text -> c.raw.take(4)
        CellKind.Empty -> ""
    }
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.size(size.dp).clip(shape).background(bg).border(1.dp, if (c.kind == CellKind.Empty || typed) col.lineStrong else bg, shape),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (showWeek) Text(c.week.toString(), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
        Text(v, style = MaterialTheme.typography.labelMedium, color = fg, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** the detail sheet of one Platonus subject */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JournalSheet(s: PlGradeSubject) {
    val lang = LocalLang.current
    val v = subjectView(s)
    val r = v.result
    val abs = absences(s.groups)
    val examIn = s.finalControl.trim().isNotEmpty()
    val e = v.admission?.let { Rks(it, it) }
    val need = if (e != null && v.status != Status.Risk && !examIn) needTable(e) else null
    val reach = if (need != null && e != null) nextReachable(e) else null
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(s.name, style = MaterialTheme.typography.titleLarge, color = Siva.c.text)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ResultBadge(r)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Muted(resultName(lang, r))
                v.status?.let { StatusPill(it) }
            }
        }
        if (v.why != null) Body(statusText(lang, v, s.finalControl.trim()))
        if (need != null) {
            H3(tx("Емтиханнан қанша керек", "Сколько нужно на экзамене"))
            SCard(modifier = Modifier.fillMaxWidth()) {
                for (row in need) KeyValue(row.letter, if (row.need == null) tx("жетпейді", "недостижимо") else tx("кемінде {0}", "не меньше {0}", fmtScore(row.need)))
            }
            if (reach != null) Body(tx("Ең жақын қолжетімді баға — {0}: емтиханнан кемінде {1} балл.", "Ближайшая достижимая оценка — {0}: на экзамене нужно не меньше {1}.", reach.letter, fmtScore(reach.need)))
            Muted(tx("Есеп — өз бағалауыңыз, ресми формула емес.", "Расчёт приблизительный, не официальная формула."))
        }
        H3(tx("Бақылау бағалары", "Контрольные оценки"))
        SCard(modifier = Modifier.fillMaxWidth()) {
            val rows = marksOf(lang, s)
            if (rows.isEmpty()) Muted(tx("Баға әлі қойылмаған", "Оценок пока нет"))
            for ((k, label, value) in rows) KeyValue(label, value, bad = k == "exam" && examBad(value))
            Gap(4)
            Body(tx("Қатыспаған сабақ (н): {0}", "Пропуски (н): {0}", abs))
        }
        H3(tx("Апталық бағалар", "Оценки по неделям"))
        Legend()
        val groups = sortedGroups(s.groups)
        if (groups.isEmpty()) Muted(tx("Апталық баға әлі жоқ", "Оценок по неделям пока нет"))
        for ((gi, g) in groups.withIndex()) {
            val cells = weekStrip(listOf(g))
            val teacher = groupTeacher(groups, g).ifEmpty { if (gi == 0) g.teacher.trim() else "" }
            SCard(modifier = Modifier.fillMaxWidth()) {
                H3(groupLabel(lang, g.code))
                if (teacher.isNotEmpty()) Muted(teacher)
                if (g.code.isNotEmpty()) Muted(tx("Топ коды: {0}", "Код группы: {0}", g.code))
                Body(tx("Қатыспаған сабақ (н): {0}", "Пропуски (н): {0}", groupAbsences(g)))
                Gap(6)
                Muted(tx("1–7 апта → 1-рейтинг (Р1)", "Недели 1–7 → рейтинг 1 (Р1)"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { for (c in cells.take(FIRST_HALF)) WeekBox(c) }
                Gap(6)
                Muted(tx("8–15 апта → 2-рейтинг (Р2)", "Недели 8–15 → рейтинг 2 (Р2)"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { for (c in cells.drop(FIRST_HALF)) WeekBox(c) }
            }
        }
        HowButton()
        Gap(16)
    }
}

/** the labelled marks of a subject; only those Platonus has filled (chipsOf of gradebook.tsx) */
internal fun marksOf(lang: Lang, s: PlGradeSubject): List<Triple<String, String, String>> {
    val fin = listOf(s.finalPercent.takeIf { it.isNotEmpty() && it != "0" } ?: "", s.finalLetter.takeIf { s.finalPercent != "0" } ?: "").filter { it.isNotEmpty() }.joinToString(" · ")
    val rows = with(lang) {
        listOf(
            Triple("tk1", xt("Ағымдағы бақылау 1 (ТК1)", "Текущий контроль 1 (ТК1)"), s.tk1), Triple("rk1", xt("Аралық бақылау 1 (РК1)", "Рубежный контроль 1 (РК1)"), s.rk1),
            Triple("r1", xt("1-рейтинг (Р1)", "Рейтинг 1 (Р1)"), s.r1), Triple("tk2", xt("Ағымдағы бақылау 2 (ТК2)", "Текущий контроль 2 (ТК2)"), s.tk2),
            Triple("rk2", xt("Аралық бақылау 2 (РК2)", "Рубежный контроль 2 (РК2)"), s.rk2), Triple("r2", xt("2-рейтинг (Р2)", "Рейтинг 2 (Р2)"), s.r2),
            Triple("adm", termText(GradeTerm.Adm, lang).name, s.admission), Triple("exam", termText(GradeTerm.Exam, lang).name, s.finalControl),
            Triple("fin", termText(GradeTerm.Final, lang).name, fin),
            Triple("cw", xt("Курстық жұмыс", "Курсовая"), s.coursework), Triple("pr", xt("Практика", "Практика"), s.practice), Triple("rs", xt("Зерттеу жұмысы", "Исследоват. работа"), s.research),
        )
    }
    return rows.filter { it.third.trim().isNotEmpty() }.map { Triple(it.first, it.second, it.third.trim()) }
}

internal fun errText(lang: Lang, e: ApiException): String =
    if (e.offline) lang.xt("Серверге қосылу мүмкін болмады. Интернетті тексеріңіз.", "Нет связи с сервером. Проверьте интернет.") else e.message.ifBlank { lang.xt("Болмады", "Не получилось") }
