package kz.siva.app.feature.grades

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/*
 * Port of frontend/src/lib/session-calc.ts: «Сессия калькуляторы», the Platonus gradebook in what-if mode. The student
 * types hypothetical marks into the empty week cells of a subject's groups and sees the predicted ТК, РК, Р of each half,
 * the admission rating and «what do I need on the exam». Device-only: typed marks never leave the phone.
 *
 * The rule reproduces what KazATU's Platonus shows (checked on 26 real halves of 13 subjects):
 * - group ТК of a half = the mean of its numeric week marks, «н» counts as 0, «н.п.» / empty / other text are skipped;
 * - ТК ОБЩ. = a weighted sum of the group ТК: lecture 0.2, СРСП 0.3, the practical groups share the rest equally;
 * - РК = the plain mean of the group ТК (Platonus prints it cut down to an integer);
 * - Р = (ТК ОБЩ. + РК) / 2, with the unrounded РК;
 * - admission = (Р1 + Р2) / 2 (printed rounded), final = 0.6·admission + 0.4·exam.
 * Cases the real pages did not have follow the same rule and are a guess: the screen labels every number «болжам».
 */

/** typed marks of one subject: slot key (`slotKey`) → 0–100 */
typealias SubjectTyped = Map<String, Double>
/** typed marks of a term: subject name → its typed marks */
typealias TermTyped = Map<String, SubjectTyped>

/** a group's slot id: its stream code and its position (two groups may share a code) */
fun groupId(g: PlGradeGroup, i: Int): String = "${g.code.trim()}#$i"
fun slotKey(gid: String, week: Int): String = "$gid|$week"

fun halfWeeks(half: Int): List<Int> = if (half == 1) (1..FIRST_HALF).toList() else ((FIRST_HALF + 1)..WEEKS).toList()

/** the empty week cells of a group: the only ones a student may type into */
fun emptyWeeks(g: PlGradeGroup): List<Int> = (1..WEEKS).filter { cellOf(it, g.weeks[it.toString()]).kind == CellKind.Empty }

/** the marks of one group in a half that count: numbers, «н» as 0, a typed mark in an empty cell */
fun groupMarks(g: PlGradeGroup, gid: String, half: Int, typed: SubjectTyped = emptyMap()): List<Double> {
    val out = ArrayList<Double>()
    for (w in halfWeeks(half)) {
        val c = cellOf(w, g.weeks[w.toString()])
        when (c.kind) {
            CellKind.Num -> out.add(c.value!!)
            CellKind.Abs -> out.add(0.0)
            CellKind.Empty -> typed[slotKey(gid, w)]?.let { out.add(it) }
            else -> {}
        }
    }
    return out
}

private fun mean(xs: List<Double>): Double = xs.sum() / xs.size

/** the ТК ОБЩ. weights of the groups (by kind): lecture 0.2, СРСП 0.3, the practical groups share the rest equally;
    a single group weighs 1; nothing practical left → the lecture and СРСП weights are scaled to sum to 1 */
fun groupWeights(kinds: List<GroupKind>): List<Double> {
    if (kinds.size == 1) return listOf(1.0)
    fun fixed(k: GroupKind): Double? = when (k) { GroupKind.Lecture -> 0.2; GroupKind.Srsp -> 0.3; else -> null }
    val practical = kinds.count { fixed(it) == null }
    val taken = kinds.sumOf { fixed(it) ?: 0.0 }
    val w = kinds.map { fixed(it) ?: if (practical > 0) max(0.0, 1 - taken) / practical else 0.0 }
    val sum = w.sum()
    return if (sum > 0) w.map { it / sum } else kinds.map { 1.0 / kinds.size }
}

data class Half(
    /** each group's ТК (null: no mark in this half) in Platonus' order */
    val groups: List<Double?>,
    /** ТК ОБЩ. */
    val tk: Double,
    /** РК unrounded (the plain mean of the group ТК) and as Platonus prints it */
    val rkRaw: Double, val rk: Double,
    /** Р */
    val r: Double,
)

/** one half of a subject; null when no group has a mark in it */
fun halfOf(s: PlGradeSubject, half: Int, typed: SubjectTyped = emptyMap()): Half? {
    val groups = s.groups.mapIndexed { i, g -> val m = groupMarks(g, groupId(g, i), half, typed); if (m.isNotEmpty()) mean(m) else null }
    val live = groups.mapIndexedNotNull { i, v -> if (v != null) Pair(v, groupKind(s.groups[i].code).kind) else null }
    if (live.isEmpty()) return null
    val w = groupWeights(live.map { it.second })
    val tk = live.mapIndexed { i, x -> x.first * w[i] }.sum()
    val rkRaw = mean(live.map { it.first })
    return Half(groups, tk, rkRaw, floor(rkRaw + 1e-9), (tk + rkRaw) / 2)
}

/** Platonus' admission and final print: half up to an integer */
fun roundPl(x: Double): Double = floor(x + 0.5 + 1e-9)

data class Prediction(
    val h1: Half?, val h2: Half?,
    /** (Р1 + Р2) / 2 unrounded; Р1 alone while the second half is empty; null with no marks at all */
    val admission: Double?,
    /** only one half has marks yet */
    val partial: Boolean,
    /** the printed (rounded) admission ≥ the minimum; null until both halves are complete */
    val admitted: Boolean?,
    /** empty week cells still without a mark (graded or typed) in the term; 0 = the rating is final */
    val open: Int,
    /** both halves are complete: no open cell left, or Platonus already printed the admission / the exam */
    val complete: Boolean,
    /** the exam Platonus already has (a number), and the final it gives */
    val exam: Double?, val finalValue: Double?,
    /** «what do I need on the exam» per letter, only while admitted and the exam is not in */
    val need: List<NeedRow>?,
    val reach: Reach?,
    /** how many typed marks this subject uses */
    val typedCount: Int,
)

/** a half with no typed mark keeps Platonus' own printed ТК ОБЩ. / РК / Р when it has them (our rule reproduces them,
    but what Platonus says wins); a half with a typed mark is recomputed */
private fun halfShown(s: PlGradeSubject, half: Int, typed: SubjectTyped): Half? {
    val calc = halfOf(s, half, typed)
    // only a typed mark still sitting in an empty cell of this half counts (a stale one, since graded, does not)
    val slots = s.groups.flatMapIndexed { i, g -> emptyWeeks(g).filter { it in halfWeeks(half) }.map { slotKey(groupId(g, i), it) } }.toSet()
    val touched = typed.keys.any { it in slots }
    val r = mark(if (half == 1) s.r1 else s.r2)
    if (touched || r == null) return calc
    val tk = mark(if (half == 1) s.tk1 else s.tk2)
    val rk = mark(if (half == 1) s.rk1 else s.rk2)
    return Half(
        groups = calc?.groups ?: s.groups.map { null }, tk = tk ?: calc?.tk ?: r, rkRaw = calc?.rkRaw ?: rk ?: r,
        rk = rk ?: calc?.rk ?: floor(r), r = r,
    )
}

fun predict(s: PlGradeSubject, typed: SubjectTyped = emptyMap()): Prediction {
    val h1 = halfShown(s, 1, typed)
    val h2 = halfShown(s, 2, typed)
    val e = Rks(h1?.r, h2?.r)
    val adm = admission(e)
    val both = h1 != null && h2 != null
    // a half that has started is not finished: weeks still empty (not graded, not typed) keep the rating open, so no
    // «admitted» verdict until every empty cell has a mark — unless Platonus already printed the admission or the exam
    val open = s.groups.foldIndexed(0) { i, n, g -> n + emptyWeeks(g).count { typed[slotKey(groupId(g, i), it)] == null } }
    val printed = mark(s.admission) != null || mark(s.finalControl) != null
    val complete = both && (open == 0 || printed)
    // admitted on the value Platonus prints (rounded half up): 49.6 shows 50 and is admitted, 49.4 shows 49 and is not
    val admitted = if (complete) roundPl(adm!!) >= GRADING.minAdmission else null
    // the exam table follows the same edge (the sheet compares the unrounded rating)
    val g = GRADING.copy(minAdmission = GRADING.minAdmission - 0.5)
    val exam = mark(s.finalControl)
    val fin = if (both && exam != null) finalScore(RkExam(e.rk1, e.rk2, exam)) else null
    val need = if (complete && admitted == true && exam == null) needTable(e, g) else null
    val ids = s.groups.flatMapIndexed { i, gr -> emptyWeeks(gr).map { slotKey(groupId(gr, i), it) } }.toSet()
    return Prediction(
        h1 = h1, h2 = h2, admission = adm, partial = (h1 == null) != (h2 == null), admitted = admitted, open = open, complete = complete,
        exam = exam, finalValue = fin, need = need, reach = if (need != null) nextReachable(e, g) else null, typedCount = typed.keys.count { it in ids },
    )
}

/** parse a typed mark: '' → Empty, an integer or one decimal 0–100, otherwise Invalid */
fun parseTyped(raw: String): ScoreInput = parseScore(raw)

/** set or clear one typed mark of a subject; an empty subject is dropped */
fun setTyped(all: TermTyped, subject: String, key: String, v: Double?): TermTyped {
    val cur = (all[subject] ?: emptyMap()).toMutableMap()
    if (v == null) cur.remove(key) else cur[key] = v
    val next = all.toMutableMap()
    if (cur.isNotEmpty()) next[subject] = cur else next.remove(subject)
    return next
}

fun clearSubject(all: TermTyped, subject: String): TermTyped = all.toMutableMap().also { it.remove(subject) }

/** the storage key: per account (or this device's guest), academic year and term */
fun storageKey(user: Any?, year: Int, term: Int): String = "siva.sesscalc.v1:${user ?: "guest"}:$year:$term"

private val SLOT_KEY_RE = Regex("\\|\\d{1,2}$")

/** stored typed marks (damaged, foreign or out-of-range values dropped) → a valid map */
fun cleanTyped(raw: JsonElement?): TermTyped {
    if (raw !is JsonObject) return emptyMap()
    val out = LinkedHashMap<String, SubjectTyped>()
    for ((subject, marks) in raw) {
        if (subject.isEmpty() || marks !is JsonObject) continue
        val m = LinkedHashMap<String, Double>()
        for ((k, v) in marks) {
            if (!SLOT_KEY_RE.containsMatchIn(k)) continue
            val d = (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: continue
            if (!d.isFinite() || d < 0 || d > 100) continue
            m[k] = jsRound(d * 10) / 10
        }
        if (m.isNotEmpty()) out[subject] = m
    }
    return out
}

/* ---------- the main path: «what will you average in the remaining classes?» ---------- */

/** every empty week cell of a subject as a slot key, in Platonus' group order */
fun emptySlots(s: PlGradeSubject): List<String> = s.groups.flatMapIndexed { i, g -> emptyWeeks(g).map { slotKey(groupId(g, i), it) } }

/** the typed marks that put one average into every remaining (empty) week of a subject; null clears them all.
    It replaces the subject's typed marks: the single question overrides any per-week edit */
fun fillRemaining(s: PlGradeSubject, avg: Double?): SubjectTyped {
    if (avg == null) return emptyMap()
    val v = jsRound(min(100.0, max(0.0, avg)) * 10) / 10
    return emptySlots(s).associateWith { v }
}

/** the one value every remaining week shares (the answer to the question), null when none is typed,
    'mixed' when the weeks were edited one by one (or only some are filled) */
sealed interface Uniform {
    data object NoneTyped : Uniform
    data object Mixed : Uniform
    data class Value(val v: Double) : Uniform
}

fun uniformAvg(s: PlGradeSubject, typed: SubjectTyped): Uniform {
    val slots = emptySlots(s)
    val vals = slots.mapNotNull { typed[it] }
    if (vals.isEmpty()) return Uniform.NoneTyped
    return if (vals.size == slots.size && vals.all { it == vals[0] }) Uniform.Value(vals[0]) else Uniform.Mixed
}

/** the lowest whole average (0–100) in every remaining week that gets the student admitted; null when even 100 is not
    enough or nothing is left to fill. Admission only grows with the average, so the first hit is the minimum */
fun minAvgForAdmission(s: PlGradeSubject): Int? {
    if (emptySlots(s).isEmpty()) return null
    for (x in 0..100) if (predict(s, fillRemaining(s, x.toDouble())).admitted == true) return x
    return null
}

/** how many weeks are still ahead («5 апта қалды»): the weeks after the last one with a real mark («н» counts) that
    still have an empty, untyped cell in some group; a term with gaps only before that week counts its gap weeks */
fun weeksLeft(s: PlGradeSubject, typed: SubjectTyped = emptyMap()): Int {
    val weeks = HashSet<Int>()
    var last = 0
    s.groups.forEachIndexed { i, g ->
        for (w in 1..WEEKS) { val k = cellOf(w, g.weeks[w.toString()]).kind; if ((k == CellKind.Num || k == CellKind.Abs) && w > last) last = w }
        emptyWeeks(g).forEach { w -> if (typed[slotKey(groupId(g, i), w)] == null) weeks.add(w) }
    }
    val ahead = weeks.count { it > last }
    return if (ahead != 0) ahead else weeks.size
}

enum class CalcStatusKind { Admitted, NotAdmitted, NoShow, Risky, Open, Exam, None }

data class CalcStatus(
    val kind: CalcStatusKind,
    /** the admission as Platonus would print it (rounded) once complete, else the current one (one decimal) */
    val admission: Double?,
    val weeksLeft: Int,
    /** the lowest average needed in the remaining weeks (minAvgForAdmission), null when not found or nothing left */
    val minAvg: Int?,
    /** even 100 in every remaining week gives a «not admitted» verdict (an unknown verdict is not «unreachable») */
    val unreachable: Boolean,
    /** Platonus' own word in the exam column: «недоп.» (not admitted) or «н» (did not come to the exam) */
    val platonus: ExamWord?,
)

enum class ExamWord { NotAdmitted, NoShow }

/** the exam column's own verdict: «недоп.» / «недопуск» → not admitted, «н» → did not come to the exam */
fun examWord(raw: String?): ExamWord? {
    val t = (raw ?: "").trim().lowercase()
    if (t.startsWith("недоп")) return ExamWord.NotAdmitted
    if (t == "н" || t == "н.") return ExamWord.NoShow
    return null
}

/** «недоп.» while the term still has empty weeks is Platonus saying «marks not complete yet», not a verdict */
fun pendingNotAdmitted(s: PlGradeSubject): Boolean = examWord(s.finalControl) == ExamWord.NotAdmitted && emptySlots(s).isNotEmpty()

/** the subject as the calculator reads it: a pending «недоп.» (above) and the admission printed with it are set aside, so
    the term counts as still running and the student's own forecast decides; otherwise the subject as it is */
fun forCalc(s: PlGradeSubject): PlGradeSubject = if (pendingNotAdmitted(s)) s.copy(finalControl = "", admission = "") else s

/** «not admitted» for sure: filling every remaining week with 100 still gives admitted === false */
fun admissionUnreachable(s: PlGradeSubject): Boolean = emptySlots(s).isNotEmpty() && predict(s, fillRemaining(s, 100.0)).admitted == false

/** a subject's status in words for the list: Platonus' «н» and a final «недоп.» (no empty week left) in the exam column
    win — a «недоп.» while weeks are still empty only means the marks are incomplete, so the forecast decides; the exam mark is in →
    «exam»; complete → admitted or not; still open → «risky» when the rating so far is under the minimum or admission is
    surely out of reach, else «open». A closed term (the exam column filled) with nothing typed shows the admission
    Platonus printed */
fun subjectCalcStatus(raw: PlGradeSubject, typed: SubjectTyped = emptyMap()): CalcStatus {
    val pending = pendingNotAdmitted(raw)
    val s = forCalc(raw)
    val p = predict(s, typed)
    val left = weeksLeft(s, typed)
    val minAvg = minAvgForAdmission(s)
    val unreachable = admissionUnreachable(s)
    val printed = mark(s.admission)
    val word = if (pending) ExamWord.NotAdmitted else examWord(s.finalControl)
    fun base(kind: CalcStatusKind, adm: Double?, weeks: Int = 0) = CalcStatus(kind, adm, weeks, minAvg, unreachable, word)
    val shownAdm = if (printed != null) roundPl(printed) else p.admission?.let { roundPl(it) }
    if (word == ExamWord.NotAdmitted && !pending) return base(CalcStatusKind.NotAdmitted, shownAdm)
    if (word == ExamWord.NoShow) return base(CalcStatusKind.NoShow, shownAdm)
    // the term is closed (the exam column has a mark or other text) and nothing is typed: Platonus' printed admission wins
    if (s.finalControl.trim().isNotEmpty() && printed != null && p.typedCount == 0) {
        if (p.exam != null) return base(CalcStatusKind.Exam, roundPl(printed))
        return base(if (roundPl(printed) >= GRADING.minAdmission) CalcStatusKind.Admitted else CalcStatusKind.NotAdmitted, roundPl(printed))
    }
    if (p.admission == null) return base(CalcStatusKind.None, null, left)
    if (p.exam != null) return base(CalcStatusKind.Exam, roundPl(p.admission))
    if (p.complete) return base(if (p.admitted == true) CalcStatusKind.Admitted else CalcStatusKind.NotAdmitted, roundPl(p.admission))
    val risky = roundPl(p.admission) < GRADING.minAdmission || unreachable
    return base(if (risky) CalcStatusKind.Risky else CalcStatusKind.Open, jsRound(p.admission * 10) / 10, left)
}

/** list order: where the student must act first */
val STATUS_RANK: Map<CalcStatusKind, Int> = mapOf(
    CalcStatusKind.NotAdmitted to 0, CalcStatusKind.NoShow to 0, CalcStatusKind.Risky to 1, CalcStatusKind.Open to 2,
    CalcStatusKind.Admitted to 3, CalcStatusKind.Exam to 4, CalcStatusKind.None to 5,
)

