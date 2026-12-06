package kz.siva.app.feature.grades

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/*
 * Port of frontend/src/lib/scores.ts (spec 04 «Бағалар»): the student's own score and absence sheet in the Kazakhstan
 * credit-system format (RK1, RK2, admission rating, exam, final, letter) and «what do I need on the exam».
 * Device-only, pure (no UI, no storage). The numbers must match the site one to one: tests mirror lib/scores.test.ts.
 *
 * The formula is the one widely used by KZ credit-system universities. It is NOT confirmed for KazATU yet: every weight,
 * threshold and the letter table live in [Grading], so a different policy is a data change.
 */

/** the tolerance of every threshold comparison here (a score equal to a threshold passes it) */
const val EPS = 1e-9

/** JS Math.round: half up, towards +infinity */
internal fun jsRound(x: Double): Double = floor(x + 0.5)
internal fun round1(x: Double): Double = jsRound(x * 10 + EPS) / 10

/** `n.toFixed(2)` for values already rounded to 2 decimals */
internal fun fix2(x: Double): String {
    val r = jsRound(abs(x) * 100)
    val i = (r / 100).toLong()
    val f = (r % 100).toInt()
    val s = "$i." + (if (f < 10) "0$f" else "$f")
    return if (x < 0 && r > 0) "-$s" else s
}

data class Grading(
    /** false until the university's academic policy is checked: the screens label the numbers as an estimate */
    val confirmed: Boolean = false,
    val noteKk: String = "",
    val noteRu: String = "",
    /** admission rating R = rk1·w1 + rk2·w2 */
    val rk1: Double = 0.5,
    val rk2: Double = 0.5,
    /** final F = R·admission + E·exam */
    val admission: Double = 0.6,
    val exam: Double = 0.4,
    val minAdmission: Double = 50.0,
    val minExam: Double = 50.0,
    val minFinal: Double = 50.0,
    /** letter and its lower bound (inclusive), best first; F is compared unrounded */
    val letters: List<Pair<String, Double>> = DEFAULT_LETTERS,
)

val DEFAULT_LETTERS: List<Pair<String, Double>> = listOf(
    "A" to 95.0, "A-" to 90.0, "B+" to 85.0, "B" to 80.0, "B-" to 75.0, "C+" to 70.0, "C" to 65.0, "C-" to 60.0,
    "D+" to 55.0, "D" to 50.0, "F" to 0.0,
)

val GRADING = Grading(
    confirmed = false,
    noteKk = "Рұқсат рейтингі R = (Р1 + Р2) / 2, қорытынды = 0,6·R + 0,4·емтихан (Р — әр аралық кезеңнің рейтингі). Platonus журналының нақты беттерімен сәйкес келеді, бірақ университет ережесімен ресми расталмаған.",
    noteRu = "Рейтинг допуска R = (Р1 + Р2) / 2, итог = 0,6·R + 0,4·экзамен (Р — рейтинг рубежного периода). Совпадает с реальными страницами журнала Platonus, но официально с правилами университета не сверен.",
)

/** The student's own formula (device-only): exam share 20–60 %, pass mark 40–60. Anything else falls back to the default. */
fun gradingOf(examShare: Double?, min: Double?): Grading {
    if (examShare == null || min == null || examShare < 0.2 || examShare > 0.6 || min < 40 || min > 60) return GRADING
    return GRADING.copy(exam = examShare, admission = jsRound((1 - examShare) * 100) / 100, minAdmission = min, minExam = min, minFinal = min)
}

/** the result of typing a score */
sealed interface ScoreInput {
    data object Empty : ScoreInput
    data object Invalid : ScoreInput
    data class Num(val v: Double) : ScoreInput
}

private val SCORE_RE = Regex("^\\d{1,3}(\\.\\d)?$")

/** parse a typed score: '' → Empty, 0–100 with at most one decimal (comma or dot), otherwise Invalid */
fun parseScore(raw: String): ScoreInput {
    val s = raw.trim().replace(',', '.')
    if (s.isEmpty()) return ScoreInput.Empty
    if (!SCORE_RE.matches(s)) return ScoreInput.Invalid
    val n = s.toDouble()
    return if (n in 0.0..100.0) ScoreInput.Num(n) else ScoreInput.Invalid
}

/** the typed score as a value (Empty → null; Invalid → null too, check [parseScore] first) */
fun ScoreInput.orNull(): Double? = (this as? ScoreInput.Num)?.v

interface RkPair { val rk1: Double?; val rk2: Double? }
interface ExamMarks : RkPair { val exam: Double?; val retake: Double? }

data class Rks(override val rk1: Double?, override val rk2: Double?) : RkPair
data class RkExam(override val rk1: Double?, override val rk2: Double?, override val exam: Double?, override val retake: Double? = null) : ExamMarks

/** Platonus' own marks of a row, kept beside what the student typed */
@Serializable
data class PlMarks(val rk1: Double? = null, val rk2: Double? = null, val exam: Double? = null)

/** one subject's sheet (ScoreEntry of lib/scores.ts) */
@Serializable
data class GradeEntry(
    /** subject id (subjectId of the name), so the sheet follows the subject */
    val subject: String,
    /** the subject's name when the entry was last edited: the row survives a timetable change */
    val name: String = "",
    override val rk1: Double? = null,
    override val rk2: Double? = null,
    override val exam: Double? = null,
    /** FX / пересдача: the latest attempt counts */
    override val retake: Double? = null,
    val absences: Int = 0,
    /** null = unknown: count only, no warning */
    val absenceLimit: Int? = null,
    val updated: Long = 0,
    /** 'import' rows (a future university journal) are read-only */
    val source: String = "self",
    /** what the Platonus gradebook last said: a field still equal to it is Platonus-driven and follows it */
    val pl: PlMarks? = null,
) : ExamMarks

/** the exam that counts: a retake replaces the first attempt */
fun examOf(e: ExamMarks): Double? = e.retake ?: e.exam

/** admission rating; with one RK only, that RK is the partial value; null with neither */
fun admission(e: RkPair, g: Grading = GRADING): Double? {
    val a = e.rk1
    val b = e.rk2
    if (a != null && b != null) return a * g.rk1 + b * g.rk2
    return a ?: b
}

fun admissionPartial(e: RkPair): Boolean = (e.rk1 == null) != (e.rk2 == null)

/** final score, once both RKs and an exam are in */
fun finalScore(e: ExamMarks, g: Grading = GRADING): Double? {
    val ex = examOf(e)
    if (e.rk1 == null || e.rk2 == null || ex == null) return null
    return admission(e, g)!! * g.admission + ex * g.exam
}

fun letter(f: Double, g: Grading = GRADING): String =
    (g.letters.firstOrNull { f >= it.second - EPS } ?: g.letters.last()).first

/** the exam score needed for a letter (one decimal, rounded up); null when it is out of reach or the student is not admitted */
fun needFor(e: RkPair, l: String, g: Grading = GRADING): Double? {
    if (e.rk1 == null || e.rk2 == null) return null
    val r = admission(e, g)!!
    if (r < g.minAdmission - EPS) return null
    val min = g.letters.firstOrNull { it.first == l }?.second ?: return null
    val need = max(g.minExam, ceil(((max(min, g.minFinal) - r * g.admission) / g.exam) * 10 - EPS) / 10)
    return if (need > 100 + EPS) null else need
}

data class NeedRow(val letter: String, val need: Double?)
data class Reach(val letter: String, val need: Double)

/** «what do I need» for every passing letter, best first */
fun needTable(e: RkPair, g: Grading = GRADING): List<NeedRow> =
    g.letters.filter { it.second >= g.minFinal }.map { NeedRow(it.first, needFor(e, it.first, g)) }

/** the best letter still within reach (never say «impossible» without it) */
fun nextReachable(e: RkPair, g: Grading = GRADING): Reach? {
    for (row in needTable(e, g)) if (row.need != null) return Reach(row.letter, row.need)
    return null
}

enum class ScoreState { Empty, Partial, NotAdmitted, AwaitingExam, ExamFailed, Failed, Passed }

fun scoreState(e: ExamMarks, g: Grading = GRADING): ScoreState {
    if (e.rk1 == null && e.rk2 == null) return ScoreState.Empty
    if (admissionPartial(e)) return ScoreState.Partial
    if (admission(e, g)!! < g.minAdmission - EPS) return ScoreState.NotAdmitted
    val ex = examOf(e) ?: return ScoreState.AwaitingExam
    if (ex < g.minExam - EPS) return ScoreState.ExamFailed
    return if (finalScore(e, g)!! < g.minFinal - EPS) ScoreState.Failed else ScoreState.Passed
}

/** RK points missing for admission, one decimal */
fun admissionShortfall(e: RkPair, g: Grading = GRADING): Double {
    val r = admission(e, g) ?: return g.minAdmission
    return max(0.0, round1(g.minAdmission - r))
}

enum class AbsenceState { None, Ok, Near, Limit }

/** None when the limit is unknown: count only, no warning */
fun absenceState(absences: Int, absenceLimit: Int?): AbsenceState {
    if (absenceLimit == null || absenceLimit <= 0) return AbsenceState.None
    if (absences >= absenceLimit) return AbsenceState.Limit
    return if (absences >= absenceLimit - 1) AbsenceState.Near else AbsenceState.Ok
}

/** `String(round1(n))` without «.0»; null → «—» */
fun fmtScore(n: Double?): String {
    if (n == null) return "—"
    val r = round1(n)
    return if (r == floor(r)) r.toLong().toString() else r.toString()
}

fun emptyEntry(subject: String, name: String, now: Long = 0): GradeEntry = GradeEntry(subject = subject, name = name, updated = now)

private fun score(v: Double?): Double? = if (v != null && v.isFinite() && v in 0.0..100.0) round1(v) else null

private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString && this !is JsonNull }?.doubleOrNull
private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun Double?.intOrNull(): Int? = this?.takeIf { it == floor(it) && abs(it) < 1e9 }?.toInt()

/** stored scores (absent in data saved before the feature, or damaged) → a valid list */
fun cleanScores(raw: JsonElement?): List<GradeEntry> {
    if (raw !is JsonArray) return emptyList()
    val out = ArrayList<GradeEntry>()
    val seen = HashSet<String>()
    for (x in raw) {
        val r = x as? JsonObject ?: continue
        val subject = r["subject"].str()
        if (subject.isNullOrEmpty() || !seen.add(subject)) continue
        val abs = r["absences"].num().intOrNull()?.takeIf { it >= 0 }?.let { minOf(it, 999) } ?: 0
        val lim = r["absenceLimit"].num().intOrNull()?.takeIf { it > 0 }?.let { minOf(it, 999) }
        val pl = (r["pl"] as? JsonObject)?.let { PlMarks(score(it["rk1"].num()), score(it["rk2"].num()), score(it["exam"].num())) }
        out.add(
            GradeEntry(
                subject = subject, name = r["name"].str()?.take(120) ?: "",
                rk1 = score(r["rk1"].num()), rk2 = score(r["rk2"].num()), exam = score(r["exam"].num()), retake = score(r["retake"].num()),
                absences = abs, absenceLimit = lim, updated = r["updated"].num()?.toLong() ?: 0,
                source = if (r["source"].str() == "import") "import" else "self", pl = pl,
            ),
        )
    }
    return out
}

internal fun fold(s: String): String = s.lowercase().replace('ё', 'е').trim()

/* ---------- Platonus gradebook → the score sheet ---------- */

/** the slice of a Platonus gradebook subject the sheet uses: the marks are Platonus' own text, «85», «н.п.», «»;
    Platonus' ratings Р1/Р2 (r1, r2), not the РК columns, make the admission rating */
data class GradebookRow(val name: String, val rk1: String = "", val rk2: String = "", val finalControl: String = "", val r1: String = "", val r2: String = "")

/** a Platonus mark as a score: only a plain number 0–100 counts («н.п.», «недоп.», empty → null) */
fun plScore(raw: String?): Double? {
    val t = (raw ?: "").trim().replace(',', '.')
    // Platonus prints ratings with two decimals («78.57»): kept to the sheet's one decimal
    val v = if (Regex("^\\d{1,3}\\.\\d{2,}$").matches(t)) parseScore(round1(t.toDouble()).toString()) else parseScore(t)
    return (v as? ScoreInput.Num)?.v
}

data class KnownSubject(val id: String, val names: List<String>)
data class MergeResult(val scores: List<GradeEntry>, val changed: Boolean)

/**
 * The current term's subjects from the Platonus gradebook go into the sheet.
 * - a subject the sheet has no row for (matched by id, then by name against [known]) gets a new row;
 * - a row is never deleted or renamed, whatever the gradebook says;
 * - per field (РК1, РК2, exam): an empty field or one still equal to what Platonus said last time takes the new Platonus
 *   value; a field the student typed something else into is left alone (`pl` keeps the Platonus value for the screen);
 * - a Platonus mark that is not a number never clears anything.
 * Idempotent: running it again on its own result changes nothing (the same list instance comes back).
 */
fun mergeGradebook(scores: List<GradeEntry>, book: List<GradebookRow>, known: List<KnownSubject>, idOf: (String) -> String, now: Long = 0): MergeResult {
    val out = scores.toMutableList()
    var changed = false
    for (row in book) {
        val name = row.name.trim()
        if (name.isEmpty()) continue
        val hit = known.firstOrNull { k -> k.names.any { fold(it) == fold(name) } }
        val id = hit?.id ?: idOf(name)
        val plRk1 = plScore(row.r1) ?: plScore(row.rk1)
        val plRk2 = plScore(row.r2) ?: plScore(row.rk2)
        val plExam = plScore(row.finalControl)
        var i = out.indexOfFirst { it.subject == id }
        if (i < 0) { out.add(emptyEntry(id, name, now)); i = out.size - 1; changed = true }
        val e = out[i]
        val prev = e.pl
        var rk1 = e.rk1; var rk2 = e.rk2; var exam = e.exam
        var nrk1 = plRk1; var nrk2 = plRk2; var nexam = plExam
        if (plRk1 == null) nrk1 = prev?.rk1 else if (e.rk1 == null || e.rk1 == prev?.rk1) rk1 = plRk1
        if (plRk2 == null) nrk2 = prev?.rk2 else if (e.rk2 == null || e.rk2 == prev?.rk2) rk2 = plRk2
        if (plExam == null) nexam = prev?.exam else if (e.exam == null || e.exam == prev?.exam) exam = plExam
        val next = e.copy(rk1 = rk1, rk2 = rk2, exam = exam, pl = PlMarks(nrk1, nrk2, nexam))
        if (next.rk1 != e.rk1 || next.rk2 != e.rk2 || next.exam != e.exam || nrk1 != prev?.rk1 || nrk2 != prev?.rk2 || nexam != prev?.exam || prev == null) {
            out[i] = next.copy(updated = now); changed = true
        }
    }
    return if (changed) MergeResult(out, true) else MergeResult(scores, false)
}

/** a row of the GPA calculator's plan (AppState.gpaPlan): name, credits, expected letter */
@Serializable
data class PlanRow(val n: String = "", val cr: Int = 5, val g: String = "B")

data class FillResult(val plan: List<PlanRow>, val changed: Int)

/** GPA «Бағалардан толтыру»: every subject with a final sets the expected letter of its GPA row (matched by name),
    a subject without a row gets one; rows without a final are left as they are */
fun fillGpa(plan: List<PlanRow>, scores: List<GradeEntry>, names: (GradeEntry) -> List<String>, g: Grading = GRADING): FillResult {
    val next = plan.toMutableList()
    var changed = 0
    for (e in scores) {
        val f = finalScore(e, g) ?: continue
        val l = letter(f, g)
        val ns = names(e).map { fold(it) }.filter { it.length >= 2 }
        val idx = next.indexOfFirst { r -> ns.any { n -> fold(r.n).contains(n) } }
        if (idx >= 0) {
            if (next[idx].g != l) { next[idx] = next[idx].copy(g = l); changed++ }
        } else {
            next.add(PlanRow(n = e.name.ifEmpty { names(e).firstOrNull() ?: e.subject }, cr = 5, g = l)); changed++
        }
    }
    return FillResult(next, changed)
}

/** a stable ASCII id from a timetable subject's name (subjectId of lib/subjects.ts: djb2-xor over code points, base 36) */
fun subjectId(nameKk: String): String {
    var h = 5381L
    val s = nameKk.trim().lowercase()
    var i = 0
    while (i < s.length) {
        val c = s[i]
        var cp = c.code
        if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
            cp = 0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)
            i++
        }
        h = (((h * 33) and 0xFFFFFFFFL) xor cp.toLong()) and 0xFFFFFFFFL
        i++
    }
    return "s" + h.toString(36)
}
