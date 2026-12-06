package kz.siva.app.feature.grades

import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/* Port of the GPA page (profile.tsx Gpa: the session plan + the scale) and of components/views/gpa-sim.tsx (the simulator:
   current standing, past subjects, this semester what-if, the student's own threshold, target GPA, retake effect). The maths
   is GpaSim.kt; everything typed stays on this phone. There is no profile GPA/credits on the phone, so «profile» is empty. */

private fun fmt(x: Double?) = if (x == null) "—" else fix2(x)
private fun sign(d: Double) = (if (d > 0) "+" else if (d < 0) "−" else "±") + fix2(kotlin.math.abs(d))

/** a letter (A, B+…) or a 0–100 score; a score is stored as its letter. Free text while typing, committed when focus leaves */
@Composable
internal fun GradeInput(value: String, label: String, onCommit: (String) -> Unit, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    var bad by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!focused) draft = value }
    fun commit() {
        val l = toLetter(draft)
        if (l == null) { bad = draft.isNotBlank(); draft = value; return }
        bad = false; draft = l; if (l != value) onCommit(l)
    }
    SField(
        draft, { draft = it; bad = false }, label, keyboard = KeyboardType.Text, error = if (bad) "A–F / 0–100" else null,
        modifier = modifier.onFocusChanged { st -> if (focused && !st.isFocused) commit(); focused = st.isFocused },
    )
}

/**
 * A number typed as text, committed at once when it parses; '' = null; clamped to 0..max. [above]: the label sits over
 * the field on one line (as on the site) instead of floating inside it, where half a row width wrapped it to two lines.
 */
@Composable
private fun NumField(label: String, value: Double?, max: Double, decimal: Boolean, enabled: Boolean = true, placeholder: String? = null, modifier: Modifier = Modifier, above: Boolean = false, onCommit: (Double?) -> Unit) {
    if (above) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            androidx.compose.material3.Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium, color = Siva.c.muted,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            NumField("", value, max, decimal, enabled, placeholder, Modifier, false, onCommit)
        }
        return
    }
    var draft by remember { mutableStateOf(value?.let { fmtScore(it) } ?: "") }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (!focused) draft = value?.let { fmtScore(it) } ?: "" }
    SField(
        draft,
        { raw ->
            draft = raw
            val t = raw.trim().replace(',', '.')
            if (t.isEmpty()) onCommit(null)
            else (if (decimal) t.toDoubleOrNull() else t.toIntOrNull()?.toDouble())?.takeIf { it.isFinite() }?.let { onCommit(it.coerceIn(0.0, max)) }
        },
        label, keyboard = if (decimal) KeyboardType.Decimal else KeyboardType.Number, enabled = enabled, placeholder = placeholder,
        modifier = modifier.onFocusChanged { st -> if (focused && !st.isFocused) draft = value?.let { fmtScore(it) } ?: ""; focused = st.isFocused },
    )
}

@Composable
fun GpaSimScreen(onBack: () -> Unit, platonus: Boolean = true, vm: GpaSimViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    var toast by remember { mutableStateOf<String?>(null) }
    val sim = withTranscript(st.sim, st.transcript)
    val plat = fromTranscript(st.transcript ?: Transcript(null, 0.0))
    val fromPlat = plat.sim.gpa != null || (plat.sim.credits ?: 0) > 0
    val standing = currentStanding(sim, null, 0.0)
    val computed = sim.usePast && sim.past.isNotEmpty()
    val plan = st.plan
    val pr = project(standing, plan.map { Item(it.cr.toDouble(), it.g) })
    val clear = clears(pr.newGpa, sim.threshold)
    val planCr = pr.semCredits
    val target = if (st.ui.target > 0) st.ui.target else 3.5
    val remaining = if (planCr > 0) planCr else (if (st.ui.nextCr > 0) st.ui.nextCr else 15).toDouble()
    val tg = solveTarget(standing, target, remaining, plan)
    val rt = sim.retake?.takeIf { sim.past.getOrNull(it.i) != null }
    val rEff = rt?.let { retakeEffect(sim.past, it.i, it.l) }
    val lowest = sim.past.indices.fold(0) { m, i -> if (sim.past.getOrNull(m) == null || (toLetter(sim.past[i].l) ?: "A") > (toLetter(sim.past[m].l) ?: "A")) i else m }
    val risk = plan.filter { (pointsOf(it.g) ?: 0.0) < 2.67 }

    Column(Modifier.fillMaxSize()) {
        TopBar(tx("GPA калькуляторы", "Калькулятор GPA"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SCard(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) { Eyebrow(tx("Ағымдағы GPA", "Текущий GPA")); BigNum(fmt(standing.gpa)) }
                        Column(horizontalAlignment = Alignment.End) { Eyebrow(tx("Сессиядан кейін", "После сессии")); BigNum(if (pr.newGpa == null || standing.gpa == null) "—" else fix2(pr.newGpa), color = Siva.c.ink[4]) }
                    }
                    Muted(tx("{0} кредит жиналды", "{0} кредитов набрано", fmtScore(standing.credits)) + " · " + tx("4.0 шкаласы", "шкала 4.0"))
                    Gap(4)
                    Muted(termText(GradeTerm.Gpa, lang).text + " " + tx("Мұнда сессиядан кейін GPA қалай өзгеретінін алдын ала көресіз.", "Здесь можно заранее увидеть, как GPA изменится после сессии."))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    H3(tx("Осы сессиядағы пәндер", "Дисциплины этой сессии"), Modifier.weight(1f))
                    kz.siva.app.ui.components.LinkButton("+ " + tx("Пән қосу", "Добавить"), { vm.addRow() })
                }
            }
            if (plan.isEmpty()) item {
                Empty(SivaIcons.Calc, tx("Осы сессиядағы пәндеріңізді, кредитін және күтілетін бағаңызды қосыңыз — сессиядан кейінгі GPA есептеледі.", "Добавьте предметы этой сессии, их кредиты и ожидаемую оценку — посчитаем GPA после сессии."),
                    action = { SButton(tx("Пән қосу", "Добавить предмет"), { vm.addRow() }, kind = BtnKind.Secondary, icon = SivaIcons.Plus) })
            }
            items(plan.size, key = { "plan-$it" }) { i ->
                val x = plan[i]
                SCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SField(x.n, { v -> vm.setRow(i) { it.copy(n = v.take(120)) } }, tx("Пән атауы", "Название предмета"), modifier = Modifier.weight(1f))
                        IconButton({ vm.removeRow(i) }) { SIcon(SivaIcons.X, tint = Siva.c.muted, contentDescription = tx("Жою", "Удалить")) }
                    }
                    Gap(6)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumField(tx("Кредит", "Кредиты"), x.cr.toDouble(), 15.0, false, modifier = Modifier.weight(1f)) { v -> vm.setRow(i) { it.copy(cr = (v ?: 0.0).toInt()) } }
                        GradeInput(x.g, tx("Баға (әріп немесе балл)", "Оценка (буква или балл)"), { l -> vm.setRow(i) { it.copy(g = l) } }, Modifier.weight(1f))
                    }
                }
            }
            item {
                Muted(tx("Атау · кредит · күтілетін баға", "Название · кредиты · ожидаемая оценка"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                    SButton(tx("Бағалардан толтыру", "Заполнить из оценок"), {
                        vm.fillFromGrades { n -> toast = if (n == 0) lang.xt("Қорытынды балы бар пән әзірге жоқ", "Пока нет предметов с итоговым баллом") else lang.xt("{0} пәннің бағасы жаңартылды", "Обновлено оценок: {0}", n) }
                    }, kind = BtnKind.Secondary, icon = SivaIcons.Check)
                }
                toast?.let { Notice(it, Modifier.padding(top = 8.dp)) }
            }
            if (risk.isNotEmpty()) item {
                val names = risk.joinToString(", ") { it.n }
                Notice(tx("Назар аударыңыз: {0} — C немесе одан төмен баға. Әдетте мемлекеттік шәкіртақы «өте жақсы» және «жақсы» бағалармен (B− және жоғары) жабылған сессияға беріледі. Ережені университеттен нақтылаңыз.", "Внимание: {0} — оценка C или ниже. Обычно госстипендия назначается за сессию, закрытую на «отлично» и «хорошо» (B− и выше). Уточните правила в университете.", names))
            }

            // the simulator
            item {
                H3(tx("Симулятор", "Симулятор"))
                Muted(tx("Не болса, егер… Бағаларды өзгертіп, жиынтық GPA қалай өзгеретінін көріңіз. Деректер тек осы құрылғыда.", "Что будет, если… Меняйте оценки и смотрите, как изменится накопительный GPA. Данные только на этом устройстве."))
            }
            item { StandingCard(vm, st.sim, sim, standing, computed, plat, fromPlat) }
            item {
                SCard(modifier = Modifier.fillMaxWidth()) {
                    H3(tx("Осы семестр: не болса", "Этот семестр: что если"))
                    Gap(4)
                    if (plan.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) { Eyebrow(tx("Семестр GPA", "GPA семестра")); BigNum(fmt(pr.semGpa), Modifier.testTag("gs-sem")) }
                            Column(Modifier.weight(1f)) { Eyebrow(tx("Жаңа жиынтық GPA", "Новый накопительный GPA")); BigNum(fmt(pr.newGpa), Modifier.testTag("gs-new"), Siva.c.ink[4]) }
                        }
                        val d = pr.delta
                        if (d == null) Body(tx("Өзгерісті көру үшін ағымдағы GPA мен кредитті көрсетіңіз.", "Укажите текущий GPA и кредиты, чтобы увидеть изменение."))
                        else Body((if (d > 0) "↑ " else if (d < 0) "↓ " else "= ") + sign(d), bold = true, color = if (d < 0) Siva.c.danger else Siva.c.ink[2])
                        Muted(tx("{0} кредит · барлығы {1}", "{0} кредитов · всего {1}", fmtScore(pr.semCredits), fmtScore(pr.newCredits)))
                        Muted(tx("Пәндер мен бағаларды жоғарыдағы «Осы сессиядағы пәндер» тізімінде өзгертіңіз: әріп (B+) немесе балл (0–100) жазуға болады.", "Предметы и оценки меняются в списке «Дисциплины этой сессии» выше: можно ввести букву (B+) или балл (0–100)."))
                    } else Muted(tx("Алдымен жоғарыда осы сессиядағы пәндерді қосыңыз.", "Сначала добавьте предметы этой сессии выше."))
                    Gap(8)
                    NumField(tx("Менің шегім (өзім қоямын)", "Мой порог (задаю сам)"), sim.threshold, 4.0, true, placeholder = tx("мыс., 3.0", "напр., 3.0")) { v -> vm.patchSim { it.copy(threshold = v) } }
                    Gap(6)
                    Eyebrow(tx("Нәтиже", "Результат"))
                    if (clear == null) Tag(tx("Шек көрсетілмеген", "Порог не задан"), -1)
                    else if (clear) Tag(tx("{0} шегінен өтеді", "Проходит порог {0}", fmt(sim.threshold)), 2)
                    else Tag(tx("{0} шегіне жетпейді", "Не дотягивает до порога {0}", fmt(sim.threshold)), 1)
                    Gap(6)
                    Muted(tx("Шәкіртақы мен грант шектері университет пен жылға қарай өзгереді — қолданбада жазылмаған. Өз шегіңізді университеттен біліп, осында енгізіңіз.", "Пороги стипендий и грантов зависят от университета и года, в приложении их нет. Узнайте свой порог в университете и введите его здесь."))
                }
            }
            item {
                SCard(modifier = Modifier.fillMaxWidth()) {
                    H3(tx("Мақсатты GPA", "Целевой GPA"))
                    Gap(4)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NumField(tx("Мақсат", "Цель"), target, 4.0, true, modifier = Modifier.weight(1f), above = true) { v -> vm.setTarget(v ?: 3.5) }
                        if (planCr > 0) Column(Modifier.weight(1f)) { Eyebrow(tx("Қалған кредит", "Оставшиеся кредиты")); BigNum(fmtScore(planCr)); Muted(tx("осы сессиядағы пәндерден", "из предметов этой сессии")) }
                        else NumField(tx("Алдағы кредиттер", "Предстоящие кредиты"), (if (st.ui.nextCr > 0) st.ui.nextCr else 15).toDouble(), 200.0, false, modifier = Modifier.weight(1f), above = true) { v -> if (v != null && v > 0) vm.setNextCr(jsRound(v).toInt()) }
                    }
                    Gap(6)
                    val rem = fmtScore(remaining)
                    Body(when (tg) {
                        Target.NoCredits -> tx("Кредит санын көрсетіңіз.", "Укажите число кредитов.")
                        is Target.Met -> tx("Мақсатқа жеттіңіз — тіпті ең төмен бағамен де сақталады. Деңгейді ұстаңыз.", "Цель уже достигнута — даже при самых низких оценках. Держите уровень.")
                        is Target.Unreachable -> tx("Қол жетпейді: {0} кредитте {1}-ге жету үшін орташа {2} керек, ал максимум 4.00. Барлығы «A» болса да ең көбі {3}.", "Недостижимо: за {0} кредитов для {1} нужен средний {2}, а максимум 4.00. Даже со всеми «A» выйдет {3}.", rem, fix2(target), fix2(tg.need), fix2(tg.maxGpa))
                        is Target.Ok -> tx("{0} кредитте орташа {1} керек — әр пәннен кемінде {2}.", "На {0} кредитов нужен средний балл {1} — то есть минимум {2} по каждому предмету.", rem, fix2(tg.need), tg.letter)
                    })
                    if (tg is Target.Ok && plan.isNotEmpty()) {
                        Gap(4)
                        Muted(if (tg.below.isNotEmpty()) tx("Қазіргі болжам бойынша {0}-тан төмен: {1}. Орташа есеп: біреуін төмен алсаңыз, басқасын жоғары алу керек.", "По текущему прогнозу ниже {0}: {1}. Это среднее: если где-то ниже, в другом нужно выше.", tg.letter, tg.below.joinToString(", "))
                        else tx("Барлық пән болжамы {0} немесе жоғары — мақсатқа сай.", "Прогноз по всем предметам {0} или выше — цель выполнима.", tg.letter))
                    }
                }
            }
            item { RetakeCard(vm, sim, rt, rEff, lowest) }
            item { ScaleCard(platonus) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StandingCard(vm: GpaSimViewModel, manual: GpaSim, sim: GpaSim, standing: Standing, computed: Boolean, plat: FromTranscript, fromPlat: Boolean) {
    SCard(modifier = Modifier.fillMaxWidth()) {
        H3(tx("Қазіргі жағдай", "Текущее положение"))
        Gap(6)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField(tx("Жиынтық GPA", "Накопительный GPA"), if (computed) standing.gpa else manual.gpa, 4.0, true, enabled = !computed, placeholder = plat.sim.gpa?.let { fix2(it) } ?: "3.25", modifier = Modifier.weight(1f), above = true) { v -> vm.patchSim { it.copy(gpa = v) } }
            NumField(tx("Жиналған кредит", "Набрано кредитов"), if (computed) standing.credits else manual.credits?.toDouble(), 1000.0, false, enabled = !computed, placeholder = (plat.sim.credits ?: 60).toString(), modifier = Modifier.weight(1f), above = true) { v -> vm.patchSim { it.copy(credits = v?.let { x -> jsRound(x).toInt() }) } }
        }
        Muted(if (computed) tx("GPA мен кредит төмендегі өткен пәндерден есептелді.", "GPA и кредиты посчитаны из списка прошлых предметов ниже.")
        else if (fromPlat) tx("Бос өрістер Platonus транскриптінен алынды; өзіңіз жазсаңыз, сіздікі басым.", "Пустые поля взяты из транскрипта Platonus; то, что вы введёте, главнее.")
        else tx("Бос қалдырсаңыз, профильдегі мән алынады.", "Если оставить пустым, берётся значение из профиля."))
        Gap(8)
        Row(verticalAlignment = Alignment.CenterVertically) {
            H3(tx("Өткен пәндер (қосымша)", "Прошлые предметы (необязательно)"))
            if (sim.past.isNotEmpty()) { androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp)); Tag(sim.past.size.toString(), 3) }
        }
        for ((i, x) in sim.past.withIndex()) {
            Gap(6)
            Row(verticalAlignment = Alignment.CenterVertically) {
                SField(x.n, { v -> vm.patchSim { g -> g.copy(past = g.past.mapIndexed { j, p -> if (j == i) p.copy(n = v.take(120)) else p }) } }, tx("Пән атауы", "Название предмета"), modifier = Modifier.weight(1f))
                IconButton({ vm.patchSim { g -> val l = g.past.filterIndexed { j, _ -> j != i }; g.copy(past = l, usePast = g.usePast && l.isNotEmpty(), retake = null) } }) { SIcon(SivaIcons.X, tint = Siva.c.muted, contentDescription = tx("Жою", "Удалить")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField(tx("Кредит", "Кредиты"), x.cr, 30.0, false, modifier = Modifier.weight(1f)) { v -> vm.patchSim { g -> g.copy(past = g.past.mapIndexed { j, p -> if (j == i) p.copy(cr = (v ?: 0.0)) else p }) } }
                GradeInput(x.l, tx("Баға", "Оценка"), { l -> vm.patchSim { g -> g.copy(past = g.past.mapIndexed { j, p -> if (j == i) p.copy(l = l) else p }) } }, Modifier.weight(1f))
            }
        }
        Gap(8)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SButton(tx("Пән қосу", "Добавить предмет"), { vm.patchSim { it.copy(past = it.past + PastSubject("", 5.0, "B")) } }, kind = BtnKind.Secondary, icon = SivaIcons.Plus)
            if (sim.past.isNotEmpty()) Row(Modifier.toggleable(sim.usePast, role = androidx.compose.ui.semantics.Role.Checkbox) { c -> vm.patchSim { it.copy(usePast = c) } },
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(sim.usePast, null, Modifier.padding(12.dp))
                Body(tx("GPA-ды осы тізімнен есептеу", "Считать GPA из этого списка"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetakeCard(vm: GpaSimViewModel, sim: GpaSim, rt: Retake?, eff: RetakeEffect?, lowest: Int) {
    SCard(modifier = Modifier.fillMaxWidth()) {
        H3(tx("Қайта тапсыру әсері", "Эффект пересдачи"))
        Gap(4)
        if (sim.past.isEmpty()) { Muted(tx("Қайта тапсыруды есептеу үшін «Өткен пәндер» тізіміне пән қосыңыз.", "Чтобы посчитать пересдачу, добавьте предметы в список «Прошлые предметы».")); return@SCard }
        Eyebrow(tx("Қай пән", "Какой предмет"))
        val sel = rt?.i ?: lowest
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((i, x) in sim.past.withIndex()) Chip((x.n.ifEmpty { tx("Атаусыз", "Без названия") }) + " · " + x.l, i == sel, { vm.patchSim { it.copy(retake = Retake(i, it.retake?.l ?: "B")) } })
        }
        Gap(6)
        GradeInput(rt?.l ?: "B", tx("Жаңа баға", "Новая оценка"), { l -> vm.patchSim { it.copy(retake = Retake(it.retake?.i ?: lowest, l)) } })
        Gap(6)
        if (eff != null) {
            Body(tx("Жиынтық GPA: {0} → {1}", "Накопительный GPA: {0} → {1}", fmt(eff.before), fmt(eff.after)) + (eff.delta?.let { " (${sign(it)})" } ?: ""), bold = true, color = if ((eff.delta ?: 0.0) < 0) Siva.c.danger else Siva.c.text)
        } else Muted(tx("Пәнді және жаңа бағаны таңдаңыз.", "Выберите предмет и новую оценку."))
        Gap(4)
        Muted(tx("Қайта тапсырылған баға ескісін ауыстырады деп есептелді; кредит саны өзгермейді. Университет ережесі өзгеше болуы мүмкін.", "Считается, что новая оценка заменяет старую, число кредитов не меняется. Правила вуза могут отличаться."))
    }
}

/** [platonus] false (the server offers none): no sentence promising grades from a connected Platonus */
@Composable
private fun ScaleCard(platonus: Boolean) {
    SCard(modifier = Modifier.fillMaxWidth()) {
        H3(tx("Бағалау шкаласы", "Шкала оценок"))
        Gap(4)
        Row { Muted(tx("Әріп", "Буква"), Modifier.weight(1f)); Muted(tx("Балл", "Балл"), Modifier.weight(1f)); Muted("%") }
        for ((l, pts, pct) in GRADES) Row(Modifier.padding(vertical = 3.dp)) { Body(l, Modifier.weight(1f), bold = true); Body(fix2(pts), Modifier.weight(1f)); Body(pct) }
        if (platonus) Gap(4)
        if (platonus) Muted(tx("Ресми бағаларды университеттің ақпараттық жүйесі (мысалы, Platonus) қосылғанда автоматты түрде көрсетеміз.", "Официальные оценки появятся автоматически после подключения информационной системы университета (например, Platonus)."))
    }
}
