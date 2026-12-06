package kz.siva.app.feature.study

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ports of frontend/src/lib/srs.test.ts (the FSRS cases) plus golden histories produced by the site's own code:
 * `ts-fsrs` 5.4.2 with the srs-engine.ts wrapper, run in node for the scenarios below. The same card history must
 * give the same next-due day here.
 */
class SrsTest {
    private val t = "2026-11-04"
    private val key = "d:abc"

    /** a card reviewed n times with `grade` on the days it came due */
    private fun grown(n: Int, grade: Grade = Grade.GOOD, k: String = key, retention: Double = Srs.DEFAULT_RETENTION): Pair<SrState, String> {
        var s: SrState? = null
        var day = t
        repeat(n) { s = Srs.review(s, grade, day, k, retention); day = s!!.due }
        return s!! to day
    }

    @Test fun newCardHardGoodEasyAllAtLeastADayAgainStaysDueToday() {
        val p = Srs.previewIntervals(null, t, key)
        assertEquals(0, p.getValue(Grade.AGAIN))
        assertTrue(p.getValue(Grade.HARD) >= 1 && p.getValue(Grade.HARD) < p.getValue(Grade.GOOD) && p.getValue(Grade.GOOD) < p.getValue(Grade.EASY), p.toString())
        val good = Srs.review(null, Grade.GOOD, t, key)
        assertEquals(2, good.v)
        assertEquals(p.getValue(Grade.GOOD), good.interval)
        assertEquals(p.getValue(Grade.GOOD), Ymd.daysBetween(t, good.due))
        assertEquals(2, good.phase)
        val again = Srs.review(null, Grade.AGAIN, t, key)
        assertEquals(t, again.due)
        assertEquals(1, again.phase)
        assertTrue(Srs.isDue(again, t))
        assertFalse(Srs.isDue(good, t))
    }

    @Test fun theIntervalUnderAButtonIsExactlyTheOneTheButtonGivesBecauseFuzzIsSeeded() {
        var s: SrState? = null
        var day = t
        repeat(8) {
            val p = Srs.previewIntervals(s, day, key)
            for (g in listOf(Grade.HARD, Grade.GOOD, Grade.EASY)) assertEquals(p.getValue(g), Srs.review(s, g, day, key).interval)
            assertEquals(p, Srs.previewIntervals(s, day, key))
            s = Srs.review(s, Grade.GOOD, day, key)
            day = s!!.due
        }
    }

    @Test fun fuzzDiffersPerCardEachPreviewStillEqualsItsAnswer() {
        val (s, day) = grown(3, Grade.GOOD, "base")
        assertTrue(Srs.previewIntervals(s, day, "base").getValue(Grade.GOOD) >= 3)
        val goods = HashSet<Int>()
        for (k in listOf("a", "b", "c", "d", "e", "f", "g", "h")) {
            val p = Srs.previewIntervals(s, day, k)
            for (g in listOf(Grade.HARD, Grade.GOOD, Grade.EASY)) assertEquals(p.getValue(g), Srs.review(s, g, day, k).interval)
            goods.add(p.getValue(Grade.GOOD))
        }
        assertTrue(goods.size > 1, "all keys gave $goods")
    }

    @Test fun againKeepsALearningCardLearningAReviewCardGoesToRelearning() {
        val learning = Srs.review(null, Grade.AGAIN, t, key)
        assertEquals(1, learning.phase)
        assertEquals(1, Srs.review(learning, Grade.AGAIN, t, key).phase)
        val (g, day) = grown(3)
        assertEquals(3, Srs.review(g, Grade.AGAIN, day, key).phase)
    }

    @Test fun rowsOfAnotherVersionAreNeitherReadNorRewritten() {
        val future = SrState(v = 3, stability = 4.0, difficulty = 5.0, phase = 2, reps = 1, interval = 3, due = t, lapses = 0, last = t)
        assertNull(Srs.cleanState(future))
    }

    @Test fun intervalsGrowWithEveryGoodAnswerAndKeepHardGoodEasy() {
        var s: SrState? = null
        var day = t
        var prev = 0
        repeat(5) {
            val p = Srs.previewIntervals(s, day, key)
            assertTrue(p.getValue(Grade.HARD) < p.getValue(Grade.GOOD) && p.getValue(Grade.GOOD) < p.getValue(Grade.EASY), p.toString())
            s = Srs.review(s, Grade.GOOD, day, key)
            assertTrue(s!!.interval > prev, "${s!!.interval} after $prev")
            prev = s!!.interval
            day = s!!.due
        }
    }

    @Test fun forgettingAgainIsDueTodayAsRelearningCountsALapseLowersStability() {
        val (s, day) = grown(4)
        val a = Srs.review(s, Grade.AGAIN, day, key)
        assertEquals(day, a.due)
        assertEquals(0, a.interval)
        assertEquals(3, a.phase)
        assertEquals(s.lapses + 1, a.lapses)
        assertTrue(a.stability < s.stability)
        assertTrue(a.difficulty >= s.difficulty)
        val back = Srs.review(a, Grade.GOOD, day, key)
        assertTrue(back.interval < s.interval, "${back.interval} should be shorter than ${s.interval}")
        assertEquals(2, back.phase)
    }

    @Test fun easyGivesALongerGapThanGoodAndLowersDifficulty() {
        val (s, day) = grown(3)
        val g = Srs.review(s, Grade.GOOD, day, key)
        val e = Srs.review(s, Grade.EASY, day, key)
        val h = Srs.review(s, Grade.HARD, day, key)
        val a = Srs.review(s, Grade.AGAIN, day, key)
        assertTrue(e.interval > g.interval && g.interval > h.interval)
        assertTrue(e.difficulty <= g.difficulty && g.difficulty <= h.difficulty && h.difficulty <= a.difficulty)
    }

    @Test fun desiredRetentionHigherGivesShorterGaps() {
        val (s, day) = grown(3, Grade.GOOD, "x")
        fun at(r: Double) = Srs.previewIntervals(s, day, "x", r)
        val (lo, mid, hi) = Srs.RETENTIONS.map { at(it) }
        assertTrue(lo.getValue(Grade.GOOD) > mid.getValue(Grade.GOOD) && mid.getValue(Grade.GOOD) > hi.getValue(Grade.GOOD), listOf(lo, mid, hi).toString())
        assertEquals(mid, Srs.previewIntervals(s, day, "x")) // the default is 0.9
        assertEquals(mid, Srs.previewIntervals(s, day, "x", Double.NaN)) // junk falls back to the default
        for (p in listOf(lo, mid, hi)) assertTrue(p.getValue(Grade.HARD) < p.getValue(Grade.GOOD) && p.getValue(Grade.GOOD) < p.getValue(Grade.EASY))
    }

    @Test fun noIntervalPassesTheCapHoweverWellTheCardIsKnown() {
        val (s, day) = grown(14, Grade.EASY)
        assertTrue(s.interval <= Srs.MAX_DAYS)
        val p = Srs.previewIntervals(s, day, key)
        assertTrue(p.getValue(Grade.HARD) <= Srs.MAX_DAYS && p.getValue(Grade.GOOD) <= Srs.MAX_DAYS && p.getValue(Grade.EASY) <= Srs.MAX_DAYS)
        assertTrue(p.getValue(Grade.HARD) >= 1)
        val long = SrState(stability = 5000.0, difficulty = 3.0, phase = 2, reps = 12, interval = 365, due = t, lapses = 0, last = t)
        val q = Srs.previewIntervals(long, t, key)
        assertTrue(q.getValue(Grade.EASY) <= Srs.MAX_DAYS && q.getValue(Grade.GOOD) <= Srs.MAX_DAYS)
    }

    @Test fun storedStatesAreValidated() {
        assertNull(Srs.cleanState(null))
        val base = SrState(stability = 5.0, difficulty = 5.0, phase = 2, reps = 1, interval = 3, due = t, lapses = 0, last = t)
        assertNull(Srs.cleanState(base.copy(due = "soon")))
        assertNull(Srs.cleanState(base.copy(stability = 0.0)))
        assertNull(Srs.cleanState(base.copy(difficulty = Double.NaN)))
        val v2 = Srs.cleanState(base.copy(difficulty = 99.0, phase = 7, interval = 9999))!!
        assertEquals(10.0, v2.difficulty)
        assertEquals(2, v2.phase)
        assertEquals(Srs.MAX_DAYS, v2.interval)
        assertEquals(t, Srs.cleanState(base.copy(last = "x"))!!.last)
    }

    @Test fun cardKeysAreStableDifferByDeckAndTextIgnoreSurroundingSpaces() {
        assertEquals(Srs.cardKey("d1", "Медиана", "орта"), Srs.cardKey("d1", " Медиана ", "орта "))
        assertNotEquals(Srs.cardKey("d1", "Медиана", "орта"), Srs.cardKey("d2", "Медиана", "орта"))
        assertNotEquals(Srs.cardKey("d1", "Медиана", "орта"), Srs.cardKey("d1", "Медиана", "ортасы"))
        assertTrue(Regex("^d1:[0-9a-z]+$").matches(Srs.cardKey("d1", "q", "a")))
        // values of lib/srs.ts cardKey, computed in node
        assertEquals("d1:1qt8epe", Srs.cardKey("d1", "q", "a"))
        assertEquals("dk1:mdsqwe", Srs.cardKey("dk1", "Медиана", "орта"))
        assertEquals("d:1gi7fwe", Srs.cardKey("d", "Қазақ тілі", "тіл"))
    }

    @Test fun todaysQueueOverdueFirstThenNewCardsUpToTheLimitDuplicatesAndEmptySkipped() {
        val deck = Deck("d", "D", listOf(Card("a", "1"), Card("b", "2"), Card("c", "3"), Card("a", "1"), Card("", "x"), Card("e", "5")))
        fun st(due: String, last: String) = SrState(stability = 2.0, difficulty = 5.0, phase = 2, reps = 1, interval = 2, due = due, lapses = 0, last = last)
        val states = mapOf(
            Srs.cardKey("d", "b", "2") to st("2026-11-03", "2026-11-01"),
            Srs.cardKey("d", "c", "3") to st("2026-11-09", t),
            Srs.cardKey("d", "e", "5") to Srs.review(null, Grade.GOOD, "2026-10-29", key),
        )
        assertTrue(states.getValue(Srs.cardKey("d", "e", "5")).due <= t)
        val q = Srs.dueQueue(listOf(deck), states, t, 1)
        assertEquals(listOf("e", "b", "a"), q.map { it.q })
        assertEquals(listOf(false, false, true), q.map { it.isNew })
        assertEquals(2, Srs.dueQueue(listOf(deck), states, t, 0).size)
    }

    /* ---------- golden histories from the site's code (ts-fsrs 5.4.2 through srs-engine.ts) ---------- */

    @Test fun sameHistoryGivesTheSameNextDueDayAsTheSite() {
        var scenarios = 0
        var rows = 0
        var key = ""
        var retention = Srs.DEFAULT_RETENTION
        var s: SrState? = null
        for (line in GOLDEN.lines()) {
            if (line.isBlank()) continue
            val f = line.trim().split(" ")
            if (f[0] == "#") {
                key = f[1]
                retention = if (f[2] == "-") Srs.DEFAULT_RETENTION else f[2].toDouble()
                s = null
                scenarios++
                continue
            }
            val day = f[0]
            val grade = Grade.valueOf(f[1].uppercase())
            val p = Srs.previewIntervals(s, day, key, retention)
            assertEquals(listOf(f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5].toInt()), Grade.entries.map { p.getValue(it) }, "preview $key $day")
            val n = Srs.review(s, grade, day, key, retention)
            assertEquals(f[6].toDouble(), n.stability, 1e-9, "stability $key $day")
            assertEquals(f[7].toDouble(), n.difficulty, 1e-9, "difficulty $key $day")
            assertEquals(f[8].toInt(), n.phase, "phase $key $day")
            assertEquals(f[9].toInt(), n.reps, "reps $key $day")
            assertEquals(f[10].toInt(), n.interval, "interval $key $day")
            assertEquals(f[11], n.due, "due $key $day")
            assertEquals(f[12].toInt(), n.lapses, "lapses $key $day")
            s = n
            rows++
        }
        assertEquals(4, scenarios)
        assertEquals(52, rows)
    }

    @Test fun aleaGivesTheSamePseudoRandomNumbersAsTheLibrary() {
        // the first three numbers of ts-fsrs' alea(seed), computed in node from the library's own bundle
        val expected = mapOf(
            "d:abc:1" to listOf(0.38835241878405213, 0.8229224642273039, 0.927658332278952),
            "Қазақ:ж1:2" to listOf(0.18167686508968472, 0.03589570755138993, 0.07360330875962973),
            "seed" to listOf(0.03475257847458124, 0.5790662220679224, 0.605906231328845),
            "math:1x9k:7" to listOf(0.791555866599083, 0.011858528014272451, 0.18600869388319552),
        )
        for ((seed, values) in expected) {
            val a = Alea(seed)
            assertEquals(values, List(3) { a.next() }, seed)
        }
    }

    private companion object {
        val GOLDEN = """
# d:abc - 2026-11-04
2026-11-04 good 0 2 3 7 2.31 2.12 2 1 3 2026-11-07 0
2026-11-07 good 0 9 14 24 13.83 2.11 2 2 14 2026-11-21 0
2026-11-21 good 0 43 61 100 56.97 2.1 2 3 61 2027-01-21 0
2027-01-21 hard 0 136 191 312 144.9 4.74 2 4 136 2027-06-06 0
2027-06-06 again 0 257 336 348 4.27 8.26 3 5 0 2027-06-06 1
2027-06-06 good 0 4 5 6 4.27 8.25 2 6 5 2027-06-11 1
2027-06-11 easy 0 9 11 16 14.66 7.65 2 7 16 2027-06-27 1
2027-06-27 good 0 27 36 51 32.66 7.64 2 8 36 2027-08-02 1
2027-08-02 good 0 59 73 106 68.09 7.63 2 9 73 2027-10-14 1
2027-10-14 again 0 111 137 195 3.18 9.21 3 10 0 2027-10-14 2
2027-10-14 again 0 4 5 6 0.59 9.73 3 11 0 2027-10-14 3
2027-10-14 good 0 2 3 4 0.59 9.72 2 12 3 2027-10-17 3
2027-10-17 easy 0 2 3 4 2.71 9.61 2 13 4 2027-10-21 3
2027-10-21 easy 0 4 6 8 6.91 9.46 2 14 8 2027-10-29 3
2027-10-29 good 0 9 10 13 11.51 9.45 2 15 10 2027-11-08 3
2027-11-08 good 0 13 14 19 17.29 9.44 2 16 14 2027-11-22 3
# math:1x9k 0.85 2026-12-01
2026-12-01 easy 0 2 3 14 8.3 1 2 1 14 2026-12-15 0
2026-12-17 easy 0 72 109 190 99.01 1 2 2 190 2027-06-25 0
2027-06-25 good 0 346 347 348 480.25 1 2 3 347 2028-06-06 0
2028-06-11 hard 0 359 360 361 922.31 4.01 2 4 359 2029-06-05 0
2029-06-05 good 0 365 365 365 1452.78 4 2 5 365 2030-06-05 0
2030-06-05 again 0 350 351 352 8.32 8.01 3 6 0 2030-06-05 1
2030-06-06 good 0 20 21 23 9.87 8 2 7 21 2030-06-27 1
2030-06-27 good 0 36 49 78 27.67 7.99 2 8 49 2030-08-15 1
2030-08-15 easy 0 97 126 190 98.4 7.3 2 9 190 2031-02-21 1
2031-02-24 good 0 351 357 358 240.59 7.29 2 10 357 2032-02-16 1
# k2 0.95 2026-11-20
2026-11-20 hard 0 2 3 4 1.29 5.11 2 1 2 2026-11-22 0
2026-11-22 hard 0 2 4 6 4.47 6.74 2 2 2 2026-11-24 0
2026-11-25 good 0 4 5 7 10.41 6.73 2 3 5 2026-11-30 0
2026-11-30 good 0 8 9 12 19.62 6.72 2 4 9 2026-12-09 0
2026-12-09 again 0 11 13 18 1.76 8.91 3 5 0 2026-12-09 1
2026-12-09 hard 0 2 3 4 1.76 9.26 2 6 2 2026-12-11 1
2026-12-11 good 0 2 3 4 3.4 9.25 2 7 3 2026-12-14 1
2026-12-21 good 0 2 3 4 8.52 9.24 2 8 3 2026-12-24 1
2026-12-24 good 0 4 5 6 10.99 9.23 2 9 5 2026-12-29 1
2026-12-29 easy 0 6 8 9 18.14 8.96 2 10 9 2027-01-07 1
# Қазақ:ж1 0.9 2027-02-27
2027-02-27 again 0 2 3 6 0.21 6.41 1 1 0 2027-02-27 0
2027-02-27 again 0 2 3 4 0.07 8.81 1 2 0 2027-02-27 1
2027-02-27 good 0 2 3 4 0.07 8.8 2 3 3 2027-03-02 1
2027-03-02 good 0 2 3 4 0.72 8.79 2 4 3 2027-03-05 1
2027-03-05 good 0 2 3 5 2.83 8.78 2 5 3 2027-03-08 1
2027-03-08 good 0 5 6 8 5.8 8.77 2 6 6 2027-03-14 1
2027-03-14 good 0 10 12 17 11.13 8.76 2 7 12 2027-03-26 1
2027-03-26 good 0 19 23 31 20.61 8.75 2 8 23 2027-04-18 1
2027-04-18 good 0 33 41 56 36.92 8.74 2 9 41 2027-05-29 1
2027-05-29 good 0 52 62 86 63.45 8.73 2 10 62 2027-07-30 1
2027-07-30 good 0 87 103 136 101.68 8.72 2 11 103 2027-11-10 1
2027-11-10 good 0 141 164 216 160.05 8.71 2 12 164 2028-04-22 1
2028-04-22 easy 0 222 256 335 321.61 8.26 2 13 335 2029-03-23 1
2029-03-23 easy 0 365 365 365 671.45 7.66 2 14 365 2030-03-23 1
2030-03-23 easy 0 348 349 350 1152.09 6.86 2 15 350 2031-03-08 1
2031-03-08 easy 0 355 356 357 1723.96 5.8 2 16 357 2032-02-28 1
"""
    }
}
