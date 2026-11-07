package kz.siva.app.logic

import kotlin.math.ceil
import kotlin.math.max
import kz.siva.app.data.ScoreEntry

/** Port of frontend/src/lib/scores.ts (spec 04 «Бағалар»). The weights are the common KZ credit-system formula,
    NOT confirmed for KazATU: the screen labels the numbers as an estimate. */
object Scores {
    const val RK1 = 0.5; const val RK2 = 0.5; const val ADMISSION = 0.6; const val EXAM = 0.4
    const val MIN_ADMISSION = 50.0; const val MIN_EXAM = 50.0; const val MIN_FINAL = 50.0
    val LETTERS = listOf("A" to 95.0, "A-" to 90.0, "B+" to 85.0, "B" to 80.0, "B-" to 75.0, "C+" to 70.0, "C" to 65.0, "C-" to 60.0, "D+" to 55.0, "D" to 50.0, "F" to 0.0)
    private const val EPS = 1e-9

    /** '' → null, 0–100 with at most one decimal (comma or dot), otherwise invalid (Result.failure) */
    fun parse(raw: String): Result<Double?> {
        val s = raw.trim().replace(',', '.')
        if (s.isEmpty()) return Result.success(null)
        if (!Regex("^\\d{1,3}(\\.\\d)?$").matches(s)) return Result.failure(IllegalArgumentException(raw))
        val n = s.toDouble()
        return if (n in 0.0..100.0) Result.success(n) else Result.failure(IllegalArgumentException(raw))
    }

    fun examOf(e: ScoreEntry): Double? = e.retake ?: e.exam
    fun admission(e: ScoreEntry): Double? = if (e.rk1 != null && e.rk2 != null) e.rk1 * RK1 + e.rk2 * RK2 else e.rk1 ?: e.rk2
    fun final(e: ScoreEntry): Double? { val ex = examOf(e); if (e.rk1 == null || e.rk2 == null || ex == null) return null; return admission(e)!! * ADMISSION + ex * EXAM }
    fun letter(f: Double): String = (LETTERS.firstOrNull { f >= it.second - EPS } ?: LETTERS.last()).first

    /** the exam score needed for a letter (one decimal, rounded up); null when out of reach or not admitted */
    fun needFor(e: ScoreEntry, l: String): Double? {
        if (e.rk1 == null || e.rk2 == null) return null
        val r = admission(e)!!
        if (r < MIN_ADMISSION - EPS) return null
        val min = LETTERS.firstOrNull { it.first == l }?.second ?: return null
        val need = max(MIN_EXAM, ceil(((max(min, MIN_FINAL) - r * ADMISSION) / EXAM) * 10 - EPS) / 10)
        return if (need > 100 + EPS) null else need
    }

    fun nextReachable(e: ScoreEntry): Pair<String, Double>? =
        LETTERS.filter { it.second >= MIN_FINAL }.firstNotNullOfOrNull { (l, _) -> needFor(e, l)?.let { l to it } }

    fun fmt(x: Double): String { val r = kotlin.math.round(x * 10) / 10; return if (r == kotlin.math.floor(r)) r.toLong().toString() else r.toString() }
}
