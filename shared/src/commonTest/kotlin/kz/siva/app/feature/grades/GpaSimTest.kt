package kz.siva.app.feature.grades

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** one to one with frontend/src/lib/gpa-sim.test.ts */
class GpaSimTest {
    private val profile0 = Pair<Double?, Double>(null, 0.0)

    @Test fun letters_and_scores_map_onto_the_app_scale() {
        assertEquals(4.0, pointsOf("A"))
        assertEquals(3.33, pointsOf("b+"))
        assertEquals(2.67, pointsOf("B−"))
        assertEquals(0.0, pointsOf("FX"))
        assertEquals("B+", toLetter("87"))
        assertEquals("A", toLetter("95"))
        assertEquals("F", toLetter("49,9"))
        assertNull(toLetter("101"))
        assertNull(toLetter("zz"))
        assertNull(pointsOf(""))
    }

    @Test fun weighted_average_by_credits_rounded_to_2_decimals() {
        assertEquals(Weighted(3.63, 8.0), weighted(listOf(Item(5.0, "A"), Item(3.0, "B"))))
        assertEquals(Weighted(0.0, 10.0), weighted(listOf(Item(5.0, "F"), Item(5.0, "FX"))))
        assertEquals(Weighted(null, 0.0), weighted(emptyList()))
        assertEquals(Weighted(null, 0.0), weighted(listOf(Item(0.0, "A"), Item(5.0, "??"))))
    }

    @Test fun projection_semester_gpa_new_cumulative_delta() {
        val p = project(Standing(3.0, 60.0), listOf(Item(5.0, "A"), Item(5.0, "A")))
        assertEquals(4.0, p.semGpa)
        assertEquals(70.0, p.newCredits)
        assertEquals(3.14, p.newGpa)
        assertEquals(0.14, p.delta)
        assertEquals(-0.27, project(Standing(3.5, 60.0), listOf(Item(5.0, "F"))).delta)
    }

    @Test fun projection_edge_cases_no_credits_no_plan_all_F() {
        assertEquals(Projection(null, 0.0, null, 0.0, null), project(Standing(null, 0.0), emptyList()))
        val first = project(Standing(null, 0.0), listOf(Item(4.0, "B")))
        assertEquals(3.0, first.newGpa); assertNull(first.delta)
        assertEquals(3.2, project(Standing(3.2, 40.0), emptyList()).newGpa)
        assertEquals(2.0, project(Standing(3.2, 0.0), listOf(Item(5.0, "C"))).newGpa)
        assertEquals(2.0, project(Standing(4.0, 10.0), listOf(Item(10.0, "F"))).newGpa)
    }

    @Test fun target_needed_average_letter_subjects_below_it() {
        val t = solveTarget(Standing(3.0, 60.0), 3.2, 30.0, listOf(PlanRow("Math", 5, "B"), PlanRow("Eng", 5, "A")))
        assertTrue(t is Target.Ok)
        assertEquals(3.6, t.need); assertEquals("A-", t.letter); assertEquals(listOf("Math"), t.below)
    }

    @Test fun target_already_met_unreachable_no_credits() {
        assertEquals(Target.Met(0.0), solveTarget(Standing(3.8, 100.0), 2.5, 30.0))
        val u = solveTarget(Standing(2.0, 100.0), 3.9, 10.0)
        assertTrue(u is Target.Unreachable)
        assertEquals(2.18, u.maxGpa); assertTrue(u.need > 4)
        assertEquals(Target.NoCredits, solveTarget(Standing(3.0, 10.0), 3.5, 0.0))
        val exact = solveTarget(Standing(3.0, 30.0), 3.5, 30.0)
        assertTrue(exact is Target.Ok)
        assertEquals(4.0, exact.need)
        val fresh = solveTarget(Standing(null, 0.0), 3.5, 20.0)
        assertTrue(fresh is Target.Ok)
        assertEquals(3.5, fresh.need)
    }

    @Test fun letterFor_picks_the_lowest_sufficient_letter() {
        assertEquals("A-", letterFor(3.34))
        assertEquals("B+", letterFor(3.33))
        assertEquals("D", letterFor(0.5))
        assertEquals("A", letterFor(4.0))
        assertNull(letterFor(4.01))
    }

    @Test fun retake_replaces_one_past_grade() {
        val past = listOf(PastSubject("A", 5.0, "F"), PastSubject("B", 5.0, "A"))
        assertEquals(Standing(2.0, 10.0), standingFromSubjects(past))
        assertEquals(RetakeEffect(2.0, 3.5, 1.5), retakeEffect(past, 0, "B"))
        assertEquals(RetakeEffect(2.0, 3.67, 1.67), retakeEffect(past, 0, "85"))
        assertNull(retakeEffect(past, 5, "B"))
        assertNull(retakeEffect(past, 0, "zz"))
    }

    @Test fun threshold_chip_user_defined_never_assumed() {
        assertNull(clears(3.5, null))
        assertNull(clears(null, 3.0))
        assertEquals(true, clears(3.499, 3.5)) // compared on the 2-decimal value shown
        assertEquals(false, clears(3.49, 3.5))
    }

    @Test fun standing_typed_values_profile_fallback_computed_from_past_subjects() {
        val sim = emptyGpaSim()
        assertEquals(Standing(3.1, 40.0), currentStanding(sim, 3.1, 40.0))
        assertEquals(Standing(3.6, 50.0), currentStanding(sim.copy(gpa = 3.6, credits = 50), 3.1, 40.0))
        assertEquals(Standing(4.0, 4.0), currentStanding(sim.copy(usePast = true, past = listOf(PastSubject("x", 4.0, "A"))), 1.0, 1.0))
        assertEquals(Standing(null, 0.0), currentStanding(sim.copy(usePast = true), null, 0.0))
    }

    @Test fun fromTranscript_hook_overall_numbers_or_subjects_when_listed() {
        assertEquals(Standing(3.4, 90.0), fromTranscript(Transcript(3.4, 90.0)).standing)
        val r = fromTranscript(Transcript(9.0, 10.0, listOf(PastSubject("a", 5.0, "a"), PastSubject("b", 5.0, "70"), PastSubject("bad", 5.0, "q"))))
        assertEquals(Standing(3.17, 10.0), r.standing)
        assertEquals(true, r.sim.usePast)
        assertEquals(4.0, r.sim.gpa)
    }

    @Test fun cleanGpaSim_drops_malformed_device_data() {
        assertEquals(emptyGpaSim(), cleanGpaSim(null))
        assertEquals(emptyGpaSim(), cleanGpaSim(Json.parseToJsonElement("\"x\"")))
        val c = cleanGpaSim(Json.parseToJsonElement("""{"gpa":7,"credits":"a","past":[{"n":"ok","cr":4,"l":"b"},{"n":1,"cr":"z","l":"A"},null],"usePast":true,"threshold":3.5,"retake":{"i":3,"l":"A"}}"""))
        assertEquals(4.0, c.gpa)
        assertNull(c.credits)
        assertEquals(listOf(PastSubject("ok", 4.0, "B")), c.past)
        assertEquals(true, c.usePast)
        assertEquals(3.5, c.threshold)
        assertNull(c.retake)
        assertEquals(false, cleanGpaSim(Json.parseToJsonElement("""{"usePast":true}""")).usePast)
    }

    @Test fun withTranscript_the_card_and_the_simulator_read_the_same_standing() {
        // Platonus 3.12 / 30 credits
        assertEquals(Standing(null, 0.0), currentStanding(emptyGpaSim(), profile0.first, profile0.second))
        assertEquals(Standing(3.12, 30.0), currentStanding(withTranscript(emptyGpaSim(), Transcript(3.12, 30.0)), profile0.first, profile0.second))
        // what the student typed wins; no transcript changes nothing
        val typed = emptyGpaSim().copy(gpa = 2.5)
        assertEquals(Standing(2.5, 30.0), currentStanding(withTranscript(typed, Transcript(3.12, 30.0)), profile0.first, profile0.second))
        assertSame(typed, withTranscript(typed, null))
        assertSame(typed, withTranscript(typed, Transcript(null, 0.0)))
        // the transcript's subjects are used while the student listed none
        val subj = withTranscript(emptyGpaSim(), Transcript(3.0, 10.0, listOf(PastSubject("A", 5.0, "A"), PastSubject("B", 5.0, "B"))))
        assertEquals(true, subj.usePast)
        assertEquals(Standing(3.5, 10.0), currentStanding(subj, profile0.first, profile0.second))
    }

    @Test fun fix2_matches_toFixed_2() {
        assertEquals("3.60", fix2(3.6)); assertEquals("0.07", fix2(0.07)); assertEquals("-0.27", fix2(-0.27)); assertEquals("4.00", fix2(4.0))
    }
}
