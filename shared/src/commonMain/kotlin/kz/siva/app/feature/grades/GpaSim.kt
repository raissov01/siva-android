package kz.siva.app.feature.grades

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/*
 * Port of frontend/src/lib/gpa-sim.ts: GPA what-if simulator, pure functions, nothing leaves the device. The letter →
 * points table is the app's own (GRADES in lib/data/static.ts, the KZ 4.0 scale) and a typed 0–100 score becomes a
 * letter through the grading table (letter()). Averages are weighted by credits and rounded to 2 decimals.
 * Scholarship / grant thresholds are NOT known here: the student types their own.
 */

/** GRADES of lib/data/static.ts: letter, points, percent range */
val GRADES: List<Triple<String, Double, String>> = listOf(
    Triple("A", 4.0, "95–100"), Triple("A-", 3.67, "90–94"), Triple("B+", 3.33, "85–89"), Triple("B", 3.0, "80–84"),
    Triple("B-", 2.67, "75–79"), Triple("C+", 2.33, "70–74"), Triple("C", 2.0, "65–69"), Triple("C-", 1.67, "60–64"),
    Triple("D+", 1.33, "55–59"), Triple("D", 1.0, "50–54"), Triple("F", 0.0, "0–49"),
)

data class Item(val cr: Double, val g: String)

@Serializable
data class PastSubject(val n: String = "", val cr: Double = 0.0, val l: String = "B")

/** where the student stands before the semester: either a typed GPA + credits or computed from `past` */
data class Standing(val gpa: Double?, val credits: Double)

@Serializable
data class Retake(val i: Int, val l: String)

/** device state of the simulator (AppState.gpaSim) */
@Serializable
data class GpaSim(
    /** typed cumulative GPA and earned credits; null = take them from the profile / transcript */
    val gpa: Double? = null,
    val credits: Int? = null,
    /** past subjects; when [usePast] is on and the list is not empty the standing is computed from it */
    val past: List<PastSubject> = emptyList(),
    val usePast: Boolean = false,
    /** the student's own threshold chip (scholarship, grant, honours…); null = none */
    val threshold: Double? = null,
    /** retake what-if: index in `past` and the new letter */
    val retake: Retake? = null,
)

/** typed input a later import from Platonus will fill */
data class Transcript(val gpa: Double?, val credits: Double, val subjects: List<PastSubject>? = null)

fun round2(x: Double): Double = jsRound(x * 100 + 1e-9) / 100
fun emptyGpaSim() = GpaSim()

private fun norm(s: String): String = s.trim().uppercase().replace(Regex("[−–—]"), "-")
val LETTERS: List<String> = GRADES.map { it.first }

/** a letter ('B+', 'b-') or a 0–100 score → the letter; null if it is neither */
fun toLetter(raw: String): String? {
    val t = norm(raw)
    if (t.isEmpty()) return null
    if (t == "FX") return "F"
    if (t in LETTERS) return t
    val sc = parseScore(raw) as? ScoreInput.Num ?: return null
    return letter(sc.v)
}

/** grade points of a letter or score; null if unknown */
fun pointsOf(raw: String): Double? {
    val l = toLetter(raw) ?: return null
    return GRADES.firstOrNull { it.first == l }?.second
}

private fun okCr(cr: Double) = cr.isFinite() && cr > 0

data class Weighted(val gpa: Double?, val credits: Double)

/** credit-weighted GPA of graded items; items with unknown grade or no credits are skipped. null without credits */
fun weighted(items: List<Item>): Weighted {
    var cr = 0.0
    var pts = 0.0
    for (it in items) {
        val p = pointsOf(it.g)
        if (p == null || !okCr(it.cr)) continue
        cr += it.cr; pts += it.cr * p
    }
    return Weighted(if (cr > 0) round2(pts / cr) else null, cr)
}

fun standingFromSubjects(past: List<PastSubject>): Standing =
    weighted(past.map { Item(it.cr, it.l) }).let { Standing(it.gpa, it.credits) }

data class FromTranscript(val standing: Standing, val sim: GpaSim)

/** the hook for a Platonus import: a transcript becomes a standing (its subject list wins when it has one) */
fun fromTranscript(t: Transcript): FromTranscript {
    val past = (t.subjects ?: emptyList()).filter { okCr(it.cr) && toLetter(it.l) != null }.map { PastSubject(it.n, it.cr, toLetter(it.l)!!) }
    val usePast = past.isNotEmpty()
    val gpa = t.gpa?.takeIf { it.isFinite() }?.let { round2(max(0.0, min(4.0, it))) }
    val credits = max(0, jsRound(t.credits).toInt())
    return FromTranscript(
        if (usePast) standingFromSubjects(past) else Standing(gpa, credits.toDouble()),
        GpaSim(gpa = gpa, credits = credits, past = past, usePast = usePast),
    )
}

/** the simulator's inputs with a connected Platonus transcript under them: what the student typed wins, an empty field
    takes the transcript's GPA / credits, and the transcript's subjects are used while the student listed none. Both the
    «Ағымдағы GPA» card and the simulator read this, so they never disagree */
fun withTranscript(manual: GpaSim, t: Transcript?): GpaSim {
    val plat = fromTranscript(t ?: Transcript(null, 0.0))
    if (plat.sim.gpa == null && (plat.sim.credits ?: 0) == 0) return manual
    val creditsFromPlat = (plat.sim.credits ?: 0).takeIf { it != 0 }
    return manual.copy(
        gpa = manual.gpa ?: plat.sim.gpa,
        credits = manual.credits ?: creditsFromPlat,
        past = if (manual.past.isNotEmpty()) manual.past else plat.sim.past,
        usePast = if (manual.past.isNotEmpty()) manual.usePast else plat.sim.usePast,
    )
}

/** the standing the simulator starts from: computed from past subjects, else typed values, else the profile's */
fun currentStanding(sim: GpaSim, profileGpa: Double?, profileCredits: Double): Standing {
    if (sim.usePast && sim.past.isNotEmpty()) return standingFromSubjects(sim.past)
    val gpa = sim.gpa ?: profileGpa
    val credits = sim.credits?.toDouble() ?: profileCredits
    return Standing(gpa?.let { round2(it) }, max(0.0, credits))
}

data class Projection(val semGpa: Double?, val semCredits: Double, val newGpa: Double?, val newCredits: Double, val delta: Double?)

/** this semester's GPA and the new cumulative GPA; with no earned credits the cumulative is the semester GPA */
fun project(st: Standing, plan: List<Item>): Projection {
    val sem = weighted(plan)
    val hasBase = st.gpa != null && st.credits > 0
    val basePts = if (hasBase) st.gpa!! * st.credits else 0.0
    val baseCr = if (hasBase) st.credits else 0.0
    val cr = baseCr + sem.credits
    val newGpa = if (sem.gpa == null) (if (hasBase) round2(st.gpa!!) else null)
    else round2((basePts + sem.gpa * sem.credits) / cr)
    val delta = if (newGpa != null && hasBase) round2(newGpa - round2(st.gpa!!)) else null
    return Projection(sem.gpa, sem.credits, newGpa, cr, delta)
}

/** lowest letter whose points reach `need` (need in (0, 4]); null if above 4 */
fun letterFor(need: Double): String? {
    if (need > 4 + 1e-9) return null
    return GRADES.reversed().firstOrNull { it.second >= need - 1e-9 }?.first
}

sealed interface Target {
    /** nothing to spread the grades over */
    data object NoCredits : Target
    /** reached even with all F (need <= 0) */
    data class Met(val need: Double) : Target
    /** would need more than 4.0; maxGpa = best possible cumulative */
    data class Unreachable(val need: Double, val maxGpa: Double) : Target
    data class Ok(val need: Double, val letter: String, val below: List<String>) : Target
}

/** the minimum average GPA on `credits` remaining credits that lifts the cumulative to `target`, the letter that
    covers it, and (when planned subjects are given) which of them are expected below that letter */
fun solveTarget(st: Standing, target: Double, credits: Double, plan: List<PlanRow> = emptyList()): Target {
    if (!okCr(credits)) return Target.NoCredits
    val hasBase = st.gpa != null && st.credits > 0
    val base = if (hasBase) st.gpa!! * st.credits else 0.0
    val baseCr = if (hasBase) st.credits else 0.0
    val need = round2((target * (baseCr + credits) - base) / credits)
    if (need <= 0) return Target.Met(0.0)
    if (need > 4) return Target.Unreachable(need, round2((base + 4 * credits) / (baseCr + credits)))
    val l = letterFor(need)!!
    val lp = pointsOf(l)!!
    val below = plan.filter { val p = pointsOf(it.g); p != null && p < lp - 1e-9 }.map { it.n.ifEmpty { "—" } }
    return Target.Ok(need, l, below)
}

data class RetakeEffect(val before: Double?, val after: Double?, val delta: Double?)

/** replace one past grade (retake): the cumulative before and after; null when the list/index/letter is unusable */
fun retakeEffect(past: List<PastSubject>, i: Int, newLetter: String): RetakeEffect? {
    val nl = toLetter(newLetter)
    if (past.getOrNull(i) == null || nl == null) return null
    val before = standingFromSubjects(past).gpa
    val after = standingFromSubjects(past.mapIndexed { j, s -> if (j == i) s.copy(l = nl) else s }).gpa
    return RetakeEffect(before, after, if (before != null && after != null) round2(after - before) else null)
}

/** does the projected GPA clear the student's own threshold? null when either is missing */
fun clears(gpa: Double?, threshold: Double?): Boolean? = if (gpa == null || threshold == null) null else round2(gpa) >= round2(threshold)

private fun JsonElement?.numOrNull(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
private fun JsonElement?.strOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** device state read back from storage: anything malformed becomes the empty simulator */
fun cleanGpaSim(raw: JsonElement?): GpaSim {
    val r = raw as? JsonObject ?: return emptyGpaSim()
    fun num(v: JsonElement?, lo: Double, hi: Double): Double? = v.numOrNull()?.let { max(lo, min(hi, it)) }
    val past = ((r["past"] as? JsonArray) ?: JsonArray(emptyList())).take(80).mapNotNull { x ->
        val o = x as? JsonObject ?: return@mapNotNull null
        val l = o["l"].strOrNull()?.let { toLetter(it) }
        val cr = num(o["cr"], 0.0, 30.0)
        if (l != null && cr != null) PastSubject(o["n"].strOrNull()?.take(80) ?: "", cr, l) else null
    }
    val rt = r["retake"] as? JsonObject
    val rl = rt?.get("l").strOrNull()?.let { toLetter(it) }
    val riD = rt?.get("i").numOrNull()
    val ri = riD?.takeIf { it == kotlin.math.floor(it) && it >= 0 && it < past.size }?.toInt()
    val cr = num(r["credits"], 0.0, 1000.0)
    return GpaSim(
        gpa = num(r["gpa"], 0.0, 4.0), credits = cr?.let { jsRound(it).roundToInt() }, past = past,
        usePast = (r["usePast"] as? JsonPrimitive)?.let { !it.isString && it.content == "true" } == true && past.isNotEmpty(),
        threshold = num(r["threshold"], 0.0, 4.0), retake = if (ri != null && rl != null) Retake(ri, rl) else null,
    )
}
