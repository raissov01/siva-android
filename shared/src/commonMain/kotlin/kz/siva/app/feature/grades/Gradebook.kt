package kz.siva.app.feature.grades

import kotlin.math.ceil
import kotlin.math.max

/*
 * Port of frontend/src/lib/gradebook.ts: the Platonus gradebook for the «Бағалар» screen, pure shaping of
 * GET /api/me/platonus/data → data.gradebook. Marks are Platonus' own text: «85», «н.п.» («не предусмотрено»: no mark is
 * provided for that week / group), «н» (absent), «» (still to come).
 */
const val WEEKS = 15
/** the weeks before and after the first boundary control (РК1 stands between them) */
const val FIRST_HALF = 7

private val MARK_RE = Regex("^\\d{1,3}(\\.\\d+)?$")

/** a plain Platonus number («90», «80.67», «88,5»); anything else is null */
fun mark(raw: String?): Double? {
    val t = (raw ?: "").trim().replace(',', '.')
    if (!MARK_RE.matches(t)) return null
    val n = t.toDouble()
    return if (n in 0.0..100.0) n else null
}

/** the colour band of a score: ≥90 a, 75–89 b, 50–74 c, below 50 d */
enum class Band { A, B, C, D }
fun band(v: Double): Band = if (v >= 90) Band.A else if (v >= 75) Band.B else if (v >= 50) Band.C else Band.D

enum class CellKind { Num, Np, Abs, Text, Empty }
data class Cell(val week: Int, val kind: CellKind, val value: Double?, val raw: String)

fun cellOf(week: Int, raw: String?): Cell {
    val t = (raw ?: "").trim()
    if (t.isEmpty()) return Cell(week, CellKind.Empty, null, "")
    val low = t.lowercase()
    if (low == "н.п." || low == "н.п") return Cell(week, CellKind.Np, null, t)
    if (low == "н") return Cell(week, CellKind.Abs, null, t)
    val v = mark(t)
    return if (v != null) Cell(week, CellKind.Num, v, t) else Cell(week, CellKind.Text, null, t)
}

/** one week across the subject's groups (lecture, seminar, SRSP…): a number wins, then an absence, then «н.п.» (not provided),
    then other text; an empty cell only when every group is empty */
fun weekCell(groups: List<PlGradeGroup>, week: Int): Cell {
    val cells = groups.map { cellOf(week, it.weeks[week.toString()]) }
    for (kind in listOf(CellKind.Num, CellKind.Abs, CellKind.Np, CellKind.Text)) {
        cells.firstOrNull { it.kind == kind }?.let { return it }
    }
    return Cell(week, CellKind.Empty, null, "")
}

fun weekStrip(groups: List<PlGradeGroup>): List<Cell> = (1..WEEKS).map { weekCell(groups, it) }

/** every «н» of every group (an absence at a lecture and at a seminar are two absences) */
fun absences(groups: List<PlGradeGroup>): Int = groups.sumOf { g -> g.weeks.values.count { cellOf(0, it).kind == CellKind.Abs } }

sealed interface GradeResult {
    data class Final(val percent: Double, val letter: String) : GradeResult
    data class Rating(val label: String, val value: Double) : GradeResult
    /** the admission rating (Р1 + Р2) / 2 once both ratings are in */
    data class Admission(val value: Double) : GradeResult
    data object None : GradeResult
}

/** the big number of a card: the final result once the exam is in (a number for «Итоговый контроль», or a final % above
    zero), otherwise the latest rating (Р2, else Р1); «недоп.» and a 0 % «F» during the term are not a result yet */
fun currentResult(s: PlGradeSubject): GradeResult {
    val pct = mark(s.finalPercent)
    if (pct != null && (mark(s.finalControl) != null || pct > 0)) return GradeResult.Final(pct, s.finalLetter.trim())
    val r2 = mark(s.r2)
    val r1 = mark(s.r1)
    if (r2 != null) return GradeResult.Rating("Р2", r2)
    if (r1 != null) return GradeResult.Rating("Р1", r1)
    return GradeResult.None
}

fun resultValue(r: GradeResult): Double? = when (r) {
    is GradeResult.Final -> r.percent
    is GradeResult.Rating -> r.value
    is GradeResult.Admission -> r.value
    GradeResult.None -> null
}

/** the average of the subjects' current results, one decimal; null when none has one */
fun averageRating(subjects: List<PlGradeSubject>): Double? {
    val vs = subjects.mapNotNull { resultValue(currentResult(it)) }
    return if (vs.isEmpty()) null else jsRound(vs.sum() / vs.size * 10) / 10
}

fun totalAbsences(subjects: List<PlGradeSubject>): Int = subjects.sumOf { absences(it.groups) }

data class TeacherLine(val teacher: String, val code: String)

/** the teacher line: distinct teachers, then the stream code of the first group («+2» for the others) */
fun teacherLine(groups: List<PlGradeGroup>): TeacherLine {
    val teachers = groups.map { it.teacher.trim() }.filter { it.isNotEmpty() }.distinct()
    val codes = groups.map { it.code.trim() }.filter { it.isNotEmpty() }
    val code = if (codes.size > 1) "${codes[0]} +${codes.size - 1}" else codes.firstOrNull() ?: ""
    return TeacherLine(teachers.take(2).joinToString(", ") + if (teachers.size > 2) "…" else "", code)
}

data class Boundary(val number: Int?, val start: String, val end: String)

/** the next boundary control (РК) on or after `today` (YYYY-MM-DD) from the academic calendar */
fun nextBoundary(events: List<PlCalEvent>?, today: String): Boundary? {
    val hit = (events ?: emptyList())
        .filter { it.kind == "boundary" && !it.start.isNullOrEmpty() && (it.end ?: it.start ?: "") >= today }
        .sortedBy { it.start }.firstOrNull() ?: return null
    return Boundary(hit.number, hit.start!!, hit.end ?: hit.start)
}

data class TermParts(val years: String, val term: Int, val additional: Boolean)

/** the semester of the cached gradebook: «2026–2027», term 1/2, or an additional period (−1/−2) */
fun termParts(year: Int, term: Int): TermParts = TermParts("$year–${year + 1}", kotlin.math.abs(term), term < 0)

/* ---------- groups of a subject: lecture, practice, lab, СРСП ---------- */
enum class GroupKind { Lecture, Practice, Lab, Srsp, Other }

private val KIND_OF = mapOf(
    "l" to GroupKind.Lecture, "lec" to GroupKind.Lecture, "lect" to GroupKind.Lecture,
    "p" to GroupKind.Practice, "pr" to GroupKind.Practice, "prac" to GroupKind.Practice, "s" to GroupKind.Practice, "sem" to GroupKind.Practice,
    "lab" to GroupKind.Lab, "lb" to GroupKind.Lab,
    "srsp" to GroupKind.Srsp, "срсп" to GroupKind.Srsp, "srs" to GroupKind.Srsp,
)

data class GroupType(val kind: GroupKind, val suffix: String)

private val SPLIT_RE = Regex("[-\\s]+")
private val DIGITS_RE = Regex("^\\d+$")

/** the type of a group from its code's last segment («PYaP 112252-35-Lab» → lab); an unknown suffix is kept raw */
fun groupKind(code: String): GroupType {
    val suffix = code.trim().split(SPLIT_RE).last().trim()
    val kind = KIND_OF[suffix.lowercase()]
    return if (kind != null) GroupType(kind, suffix) else GroupType(GroupKind.Other, if (DIGITS_RE.matches(suffix)) "" else suffix)
}

private val KIND_ORDER = listOf(GroupKind.Lecture, GroupKind.Practice, GroupKind.Lab, GroupKind.Srsp, GroupKind.Other)

/** lecture first, then practice, lab, СРСП, the rest; the order Platonus gave is kept inside a type */
fun <G> sortedGroups(groups: List<G>, code: (G) -> String): List<G> =
    groups.withIndex().sortedWith(compareBy({ KIND_ORDER.indexOf(groupKind(code(it.value)).kind) }, { it.index })).map { it.value }

fun sortedGroups(groups: List<PlGradeGroup>): List<PlGradeGroup> = sortedGroups(groups) { it.code }

/** the «н» marks of one group */
fun groupAbsences(g: PlGradeGroup): Int = absences(listOf(g))

/** the teacher to print beside a group: only when it differs from the subject's first teacher */
fun groupTeacher(groups: List<PlGradeGroup>, g: PlGradeGroup): String {
    val lead = groups.firstOrNull()?.teacher?.trim() ?: ""
    val t = g.teacher.trim()
    return if (t.isNotEmpty() && t != lead) t else ""
}

/* ---------- the exam column when it is text ---------- */
enum class ExamText { Pass, Fail, NotAdmitted, Other }

private val FAIL_RE = Regex("^не\\s*зач|незач|неявк|не\\s*явил|\\bfail|өтпеді|келмеді")
private val PASS_RE = Regex("^(зач|сынақ|pass)")

/** Platonus' exam column when it holds a word, not a number: «зачет» / «зачтено» / «сынақ» a pass; «незачет», «не зачтено»,
    «неявка», «не явился» a fail; «недоп.» not admitted; anything else Other. The fail words are checked first («незачет»
    contains «зачет»), the pass words only at the start. A number or an empty cell → null. */
fun examText(raw: String?): ExamText? {
    val t = (raw ?: "").trim().lowercase().replace('ё', 'е')
    if (t.isEmpty() || mark(t) != null) return null
    if (t.contains("недоп")) return ExamText.NotAdmitted
    if (FAIL_RE.containsMatchIn(t)) return ExamText.Fail
    if (PASS_RE.containsMatchIn(t)) return ExamText.Pass
    return ExamText.Other
}

/** the exam cell is flagged (red) unless it is a number or a pass word */
fun examBad(raw: String?): Boolean { val k = examText(raw); return k != null && k != ExamText.Pass }

/* ---------- «how am I doing» for a card and the detail sheet ---------- */
enum class Status { Good, Edge, Risk, Passed }
enum class StatusWhy { FinalPass, FinalFail, ExamBelow, ExamFail, NotAdmitted, AdmOk, AdmBelow, OneOk, OneBelow, OneUnreachable }

/** what a card and its sheet say about a subject: the big number, a status and the numbers its sentence names */
data class SubjectView(
    /** the big number: the final, else the admission rating once both ratings are in, else the latest rating */
    val result: GradeResult,
    val status: Status?,
    val why: StatusWhy?,
    /** the admission rating as shown (one decimal): Platonus' own «Рейтинг допуска», else (Р1 + Р2) / 2; null until both are in */
    val admission: Double?,
    /** with one rating in: the other rating that makes the admission rating reach minAdmission (one decimal, rounded up) */
    val need: Double?,
    /** the rating still to come («Р2» when only Р1 is in) */
    val other: String?,
    /** the exam column when it is a word */
    val exam: ExamText?,
)

private fun shownScore(v: Double): Double = fmtScore(v).toDouble()
private fun below(v: Double, min: Double) = v < min - EPS

/**
 * One function for the card and the detail sheet, by lib/scores rules only (Grading thresholds, admission(), EPS), never
 * contradicting each other:
 * - a fail word in the exam column («незачет», «неявка») → risk;
 * - the final is in: exam below minExam (exam_failed), final below minFinal or «F» → risk; otherwise «Өтті» (passed);
 * - «недоп.» → risk;
 * - both ratings in: the admission rating (Platonus' own, else admission() of Р1/Р2), compared as shown (one decimal):
 *   below minAdmission risk, below 75 at the edge, else good;
 * - one rating in: the same bands on it, and the other rating needed for admission.
 */
fun subjectView(s: PlGradeSubject, g: Grading = GRADING): SubjectView {
    val exam = examText(s.finalControl)
    val cur = currentResult(s)
    val e = Rks(plScore(s.r1) ?: plScore(s.rk1), plScore(s.r2) ?: plScore(s.rk2))
    val both = e.rk1 != null && e.rk2 != null
    val adm = if (both) plScore(s.admission) ?: shownScore(admission(e, g)!!) else null
    val result: GradeResult = if (cur !is GradeResult.Final && adm != null) GradeResult.Admission(adm) else cur
    fun v(status: Status, why: StatusWhy, need: Double? = null, other: String? = null) = SubjectView(result, status, why, adm, need, other, exam)
    if (exam == ExamText.Fail) return v(Status.Risk, StatusWhy.ExamFail)
    if (cur is GradeResult.Final) {
        val x = mark(s.finalControl)
        if (x != null && below(x, g.minExam)) return v(Status.Risk, StatusWhy.ExamBelow)
        if (below(cur.percent, g.minFinal) || cur.letter.uppercase() == "F") return v(Status.Risk, StatusWhy.FinalFail)
        return v(Status.Passed, StatusWhy.FinalPass)
    }
    if (exam == ExamText.NotAdmitted) return v(Status.Risk, StatusWhy.NotAdmitted)
    if (adm != null) return if (below(adm, g.minAdmission)) v(Status.Risk, StatusWhy.AdmBelow) else v(if (below(adm, 75.0)) Status.Edge else Status.Good, StatusWhy.AdmOk)
    if (cur is GradeResult.Rating) {
        val one = shownScore(cur.value)
        val first = cur.label == "Р1"
        val mine = if (first) g.rk1 else g.rk2
        val theirs = if (first) g.rk2 else g.rk1
        var need = max(0.0, ceil(((g.minAdmission - one * mine) / theirs) * 10 - EPS) / 10)
        fun withNeed(n: Double) = admission(if (first) Rks(one, n) else Rks(n, one), g)!!
        if (below(withNeed(need), g.minAdmission)) need = jsRound((need + 0.1) * 10) / 10 // float guard: admission() decides
        val other = if (first) "Р2" else "Р1"
        if (need > 100 + EPS) return v(Status.Risk, StatusWhy.OneUnreachable, other = other)
        if (below(one, g.minAdmission)) return v(Status.Risk, StatusWhy.OneBelow, need, other)
        return v(if (below(one, 75.0)) Status.Edge else Status.Good, StatusWhy.OneOk, need, other)
    }
    return SubjectView(result, null, null, adm, null, null, exam)
}

data class StatusPair(val status: Status, val why: StatusWhy)

/** the status alone (subjectView without the numbers); no result yet → null */
fun subjectStatus(s: PlGradeSubject, g: Grading = GRADING): StatusPair? {
    val v = subjectView(s, g)
    return if (v.status != null && v.why != null) StatusPair(v.status, v.why) else null
}
