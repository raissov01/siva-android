package kz.siva.app.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kz.siva.app.data.ScoreEntry

class ScoresTest {
    private fun e(rk1: Double?, rk2: Double?, exam: Double? = null, retake: Double? = null) = ScoreEntry("s", "S", rk1, rk2, exam, retake)

    @Test fun parse() {
        assertEquals(null, Scores.parse("").getOrThrow())
        assertEquals(85.5, Scores.parse("85,5").getOrThrow())
        assertTrue(Scores.parse("101").isFailure); assertTrue(Scores.parse("8.55").isFailure); assertTrue(Scores.parse("abc").isFailure)
    }

    @Test fun finalAndLetter() {
        val f = Scores.final(e(90.0, 80.0, 70.0))!!
        assertEquals(79.0, f, 1e-9) // R = 85, 0.6·85 + 0.4·70
        assertEquals("B-", Scores.letter(f))
        assertEquals(81.0, Scores.final(e(90.0, 80.0, 50.0, 75.0))!!, 1e-9) // the retake counts: 0.6·85 + 0.4·75
        assertNull(Scores.final(e(90.0, null, 70.0)))
    }

    @Test fun whatDoINeed() {
        assertEquals(50.0, Scores.needFor(e(90.0, 90.0), "D")) // never below the exam minimum
        assertNull(Scores.needFor(e(60.0, 60.0), "A")) // out of reach: needs 147.5
        assertNull(Scores.needFor(e(40.0, 50.0), "D")) // not admitted
        assertEquals("A-" to 90.0, Scores.nextReachable(e(90.0, 90.0))) // A needs 102.5
    }
}
