package kz.siva.app.feature.study

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * The FSRS scheduler of the web (frontend/src/lib/srs-engine.ts) ported to Kotlin: the same ts-fsrs 5.4.2 maths
 * (FSRS-6 default weights, LongTermScheduler = "short term off", fuzz on, desired retention, 365-day cap) and the
 * same seeded fuzz, so one card history gives the same intervals and due days here and on the site.
 * Seed of the fuzz: "<card key>:<reps after this review>" fed to the Alea PRNG of ts-fsrs, as the web does.
 * Deviation, on purpose: when the stored last-review day is later than "today" (the clock was set back) the web's
 * library throws; here the elapsed time is 0 days.
 */

/** JS Math.round: halves go up (towards +Infinity), unlike kotlin.math.round which goes to even */
internal fun jsRound(x: Double): Double {
    val f = floor(x)
    return if (x - f >= 0.5) f + 1.0 else f
}

/** ToUint32 of a double, as a double (JS `n >>> 0`) */
private fun u32(x: Double): Double = (x.toLong() and 0xFFFFFFFFL).toDouble()

/** the Mash string hasher of the Alea PRNG (a closure with state in JS) */
private class Mash {
    private var n = 4022871197.0
    fun next(data: String): Double {
        for (ch in data) {
            n += ch.code
            var h = 0.02519603282416938 * n
            n = u32(h)
            h -= n
            h *= n
            n = u32(h)
            h -= n
            n += h * 4294967296.0
        }
        return u32(n) * 2.3283064365386963e-10
    }
}

/** Alea PRNG, the one ts-fsrs uses to fuzz intervals; `next()` is its prng() in [0, 1) */
internal class Alea(seed: String) {
    private var c = 1
    private var s0: Double
    private var s1: Double
    private var s2: Double

    init {
        val mash = Mash()
        s0 = mash.next(" ")
        s1 = mash.next(" ")
        s2 = mash.next(" ")
        s0 -= mash.next(seed)
        if (s0 < 0) s0 += 1.0
        s1 -= mash.next(seed)
        if (s1 < 0) s1 += 1.0
        s2 -= mash.next(seed)
        if (s2 < 0) s2 += 1.0
    }

    fun next(): Double {
        val t = 2091639.0 * s0 + c * 2.3283064365386963e-10
        s0 = s1
        s1 = s2
        c = t.toInt()
        s2 = t - c
        return s2
    }
}

/** what plan() returns: the card after each answer and the day gaps the buttons show (again is 0) */
internal class FsrsPlan(val next: Map<Grade, SrState>, val days: Map<Grade, Int>)

internal object Fsrs {
    private const val S_MIN = 1e-3
    private const val S_MAX = 36500.0

    /** FSRS-6 default parameters of ts-fsrs 5.4.2 (none of them is moved by the clip for the web's settings) */
    private val W = doubleArrayOf(
        0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 1e-3, 1.8722, 0.1666, 0.796, 1.4835, 0.0614, 0.2629,
        1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
    )

    private val decay = -W[20]
    private val factor = roundTo(exp(1.0 / decay * ln(0.9)) - 1, 8)

    private fun clamp(v: Double, lo: Double, hi: Double) = min(max(v, lo), hi)

    fun roundTo(num: Double, decimals: Int): Double {
        val f = 10.0.pow(decimals)
        return jsRound(num * f) / f
    }

    private fun intervalModifier(retention: Double) = roundTo((retention.pow(1.0 / decay) - 1) / factor, 8)

    private fun forgettingCurve(elapsed: Int, stability: Double) = roundTo((1 + factor * elapsed / stability).pow(decay), 8)

    private fun initStability(g: Int) = max(W[g - 1], 0.1)

    private fun initDifficulty(g: Int) = roundTo(W[4] - exp((g - 1) * W[5]) + 1, 8)

    private fun fuzzRange(interval: Double, elapsed: Int, maxInterval: Int): Pair<Int, Int> {
        var delta = 1.0
        // (start, end, factor) of ts-fsrs FUZZ_RANGES
        delta += 0.15 * max(min(interval, 7.0) - 2.5, 0.0)
        delta += 0.1 * max(min(interval, 20.0) - 7.0, 0.0)
        delta += 0.05 * max(interval - 20.0, 0.0)
        val ivl = min(interval, maxInterval.toDouble())
        var minIvl = max(2.0, jsRound(ivl - delta))
        val maxIvl = min(jsRound(ivl + delta), maxInterval.toDouble())
        if (ivl > elapsed) minIvl = max(minIvl, elapsed + 1.0)
        minIvl = min(minIvl, maxIvl)
        return minIvl.toInt() to maxIvl.toInt()
    }

    private fun nextInterval(s: Double, elapsed: Int, modifier: Double, seed: String): Int {
        val ivl = min(max(1.0, jsRound(s * modifier)), Srs.MAX_DAYS.toDouble())
        if (ivl < 2.5) return jsRound(ivl).toInt()
        val fuzz = Alea(seed).next()
        val (lo, hi) = fuzzRange(ivl, elapsed, Srs.MAX_DAYS)
        return floor(fuzz * (hi - lo + 1) + lo).toInt()
    }

    private fun nextDifficulty(d: Double, g: Int): Double {
        val delta = -W[6] * (g - 3)
        val damped = roundTo(delta * (10 - d) / 9, 8)
        val nextD = d + damped
        return clamp(roundTo(W[7] * initDifficulty(4) + (1 - W[7]) * nextD, 8), 1.0, 10.0)
    }

    private fun nextRecallStability(d: Double, s: Double, r: Double, g: Int): Double {
        val hardPenalty = if (g == 2) W[15] else 1.0
        val easyBound = if (g == 4) W[16] else 1.0
        return roundTo(
            clamp(s * (1 + exp(W[8]) * (11 - d) * s.pow(-W[9]) * (exp((1 - r) * W[10]) - 1) * hardPenalty * easyBound), S_MIN, S_MAX),
            8,
        )
    }

    private fun nextForgetStability(d: Double, s: Double, r: Double): Double =
        roundTo(clamp(W[11] * d.pow(-W[12]) * ((s + 1).pow(W[13]) - 1) * exp((1 - r) * W[14]), S_MIN, S_MAX), 8)

    private class Mem(val d: Double, val s: Double)

    /** ts-fsrs next_state with the short-term scheduler off: the memory after answering g (1..4) */
    private fun nextState(old: SrState?, elapsed: Int, g: Int, r: Double): Mem {
        if (old == null) return Mem(clamp(initDifficulty(g), 1.0, 10.0), initStability(g))
        val d = old.difficulty
        val s = old.stability
        val newS = if (g == 1) {
            val afterFail = nextForgetStability(d, s, r)
            clamp(roundTo(s, 8), S_MIN, afterFail)
        } else {
            nextRecallStability(d, s, r, g)
        }
        return Mem(nextDifficulty(d, g), newS)
    }

    private val modifiers = HashMap<Double, Double>()

    /** the web's plan(): a card (or none = new) reviewed on `today` ('YYYY-MM-DD'), the four possible results */
    fun plan(s: SrState?, today: String, key: String, retention: Double): FsrsPlan {
        val ret = Srs.cleanRetention(retention)
        val modifier = modifiers.getOrPut(ret) { intervalModifier(ret) }
        val elapsed = if (s == null) 0 else max(0, Ymd.daysBetween(s.last, today))
        val seed = "$key:${(s?.reps ?: 0) + 1}"
        val r = if (s == null) 0.0 else forgettingCurve(elapsed, s.stability)
        val mem = IntArray(4) { it + 1 }.map { g -> nextState(s, elapsed, g, r) }
        val raw = mem.map { nextInterval(it.s, elapsed, modifier, seed) }
        // again <= hard, then strictly hard < good < easy
        val again = min(raw[0], raw[1])
        val hardI = max(raw[1], again + 1)
        val goodI = max(raw[2], hardI + 1)
        val easyI = max(raw[3], goodI + 1)
        val scheduled = listOf(again, hardI, goodI, easyI)
        // whole days, at least 1, strictly hard < good < easy, never over the cap (srs-engine.ts)
        val cap = Srs.MAX_DAYS
        val hard = scheduled[1].coerceIn(1, cap)
        val good = max(scheduled[2], hard + (if (hard < cap) 1 else 0)).coerceIn(1, cap)
        val easy = max(scheduled[3], good + (if (good < cap) 1 else 0)).coerceIn(1, cap)
        val days = mapOf(Grade.AGAIN to 0, Grade.HARD to hard, Grade.GOOD to good, Grade.EASY to easy)
        val next = HashMap<Grade, SrState>()
        for ((i, g) in Grade.entries.withIndex()) {
            val difficulty = Srs.round2(mem[i].d.coerceIn(1.0, 10.0))
            val lapses = (s?.lapses ?: 0) + (if (s != null && g == Grade.AGAIN) 1 else 0)
            next[g] = SrState(
                stability = max(0.01, Srs.round2(mem[i].s)),
                difficulty = difficulty,
                phase = if (g == Grade.AGAIN) (if (s == null || s.phase == 1) 1 else 3) else 2,
                reps = (s?.reps ?: 0) + 1,
                interval = days.getValue(g),
                due = Ymd.addDays(today, days.getValue(g)),
                lapses = lapses,
                last = today,
            )
        }
        return FsrsPlan(next, days)
    }
}
