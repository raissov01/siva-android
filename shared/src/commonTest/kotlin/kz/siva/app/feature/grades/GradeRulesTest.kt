package kz.siva.app.feature.grades

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** one to one with frontend/src/lib/scores.test.ts */
class GradeRulesTest {
    private fun e(subject: String = "s1", name: String = "Экология", rk1: Double? = null, rk2: Double? = null, exam: Double? = null, retake: Double? = null) =
        emptyEntry(subject, name, 1).copy(rk1 = rk1, rk2 = rk2, exam = exam, retake = retake)

    private fun num(raw: String): Double? = (parseScore(raw) as? ScoreInput.Num)?.v

    @Test fun rk78_85_gives_R81_5_exam85_final82_9_letter_B() {
        val x = e(rk1 = 78.0, rk2 = 85.0)
        assertEquals(81.5, admission(x))
        val f = finalScore(x.copy(exam = 85.0))!!
        assertTrue(abs(f - 82.9) < 1e-9)
        assertEquals("B", letter(f))
        assertEquals(ScoreState.Passed, scoreState(x.copy(exam = 85.0)))
    }

    @Test fun letter_bounds_are_inclusive_at_the_lower_end_and_compared_unrounded() {
        assertEquals("B", letter(84.99))
        assertEquals("B+", letter(85.0))
        assertEquals("A-", letter(94.999))
        assertEquals("F", letter(49.99))
        assertEquals("A", letter(100.0))
    }

    @Test fun needFor_A_with_R81_5_is_out_of_reach_and_the_next_reachable_letter_is_offered() {
        val x = e(rk1 = 78.0, rk2 = 85.0)
        assertNull(needFor(x, "A"))
        assertNull(needFor(x, "A-"))
        assertEquals(90.3, needFor(x, "B+"))
        assertEquals(Reach("B+", 90.3), nextReachable(x))
        // never above 100, never below the exam minimum
        for (row in needTable(x)) assertTrue(row.need == null || (row.need >= GRADING.minExam && row.need <= 100))
        assertEquals(50.0, needFor(e(rk1 = 100.0, rk2 = 100.0), "D"))
    }

    @Test fun R45_not_admitted_5_points_short_no_exam_advice() {
        val x = e(rk1 = 40.0, rk2 = 50.0)
        assertEquals(ScoreState.NotAdmitted, scoreState(x))
        assertEquals(5.0, admissionShortfall(x))
        assertNull(nextReachable(x))
    }

    @Test fun one_RK_only_is_a_partial_rating_exam_failed_and_retake() {
        val x = e(rk1 = 70.0)
        assertEquals(ScoreState.Partial, scoreState(x))
        assertEquals(70.0, admission(x))
        assertNull(needFor(x, "B"))
        val y = e(rk1 = 70.0, rk2 = 70.0, exam = 40.0)
        assertEquals(ScoreState.ExamFailed, scoreState(y))
        assertEquals(ScoreState.Passed, scoreState(y.copy(retake = 75.0)))
        assertEquals(72.0, finalScore(y.copy(retake = 75.0)))
    }

    @Test fun scores_input_validation_and_stored_data() {
        assertEquals(ScoreInput.Empty, parseScore(""))
        assertEquals(78.5, num("78,5"))
        assertEquals(100.0, num("100"))
        assertEquals(ScoreInput.Invalid, parseScore("101"))
        assertEquals(ScoreInput.Invalid, parseScore("7.55"))
        assertEquals(ScoreInput.Invalid, parseScore("-1"))
        assertEquals(emptyList(), cleanScores(null))
        assertEquals(emptyList(), cleanScores(Json.parseToJsonElement("{}")))
        val c = cleanScores(Json.parseToJsonElement("""[{"subject":"a","rk1":150,"rk2":80,"absences":-2,"absenceLimit":0},{"subject":"a"},null,{"name":"no id"}]"""))
        assertEquals(1, c.size)
        assertEquals(listOf<Any?>(null, 80.0, 0, null, "self"), listOf(c[0].rk1, c[0].rk2, c[0].absences, c[0].absenceLimit, c[0].source))
    }

    @Test fun absences_no_warning_without_a_limit() {
        assertEquals(AbsenceState.None, absenceState(9, null))
        assertEquals(AbsenceState.Ok, absenceState(3, 6))
        assertEquals(AbsenceState.Near, absenceState(5, 6))
        assertEquals(AbsenceState.Limit, absenceState(6, 6))
    }

    @Test fun gpa_fill_sets_letters_for_subjects_with_finals_and_leaves_the_others_alone() {
        val plan = listOf(PlanRow("Экология", 5, "C"), PlanRow("Философия", 3, "A"))
        val scores = listOf(
            e(rk1 = 78.0, rk2 = 85.0, exam = 85.0),
            e(subject = "s2", name = "Тарих", rk1 = 90.0, rk2 = 90.0, exam = 100.0),
            e(subject = "s3", name = "Философия", rk1 = 60.0),
        )
        val r = fillGpa(plan, scores, { listOf(it.name) })
        assertEquals(listOf(PlanRow("Экология", 5, "B"), PlanRow("Философия", 3, "A"), PlanRow("Тарих", 5, "A-")), r.plan)
        assertEquals(2, r.changed)
        assertEquals(PlanRow("Экология", 5, "C"), plan[0], "input not mutated")
    }

    /* ---------- Platonus gradebook → scores ---------- */
    private val idOf = { n: String -> "p:" + n.lowercase() }
    private fun row(name: String, rk1: String = "", rk2: String = "", finalControl: String = "") = GradebookRow(name, rk1, rk2, finalControl)

    @Test fun plScore_only_plain_0_100_numbers_count() {
        assertEquals(88.0, plScore("88"))
        assertEquals(88.5, plScore("88,5"))
        assertNull(plScore("н.п."))
        assertNull(plScore("недоп."))
        assertNull(plScore(""))
        assertNull(plScore("120"))
        assertEquals(80.7, plScore("80.67"))
    }

    @Test fun gradebook_adds_a_missing_subject_with_the_marks_Platonus_has_nothing_else() {
        val r = mergeGradebook(emptyList(), listOf(row("Математика", "90"), row("Физика")), emptyList(), idOf, 5)
        assertTrue(r.changed)
        assertEquals(2, r.scores.size)
        val m = r.scores.first { it.subject == "p:математика" }
        assertEquals(listOf<Any?>(90.0, null, null, "Математика", "self"), listOf(m.rk1, m.rk2, m.exam, m.name, m.source))
        assertEquals(PlMarks(90.0, null, null), m.pl)
        assertNull(r.scores.first { it.subject == "p:физика" }.rk1)
    }

    @Test fun gradebook_never_deletes_or_renames_rows_the_gradebook_does_not_mention() {
        val own = e(subject = "c1", name = "Моя пән", rk1 = 70.0)
        val r = mergeGradebook(listOf(own), listOf(row("Математика", "90")), listOf(KnownSubject("c1", listOf("Моя пән"))), idOf)
        assertTrue(r.scores.any { it.subject == "c1" && it.rk1 == 70.0 && it.name == "Моя пән" })
        assertEquals(2, r.scores.size)
    }

    @Test fun gradebook_a_subject_already_known_by_name_keeps_its_id() {
        val own = e(subject = "c1", name = "Экология")
        val r = mergeGradebook(listOf(own), listOf(row("экология", "77")), listOf(KnownSubject("c1", listOf("Экология"))), idOf)
        assertEquals(1, r.scores.size)
        assertEquals(77.0, r.scores[0].rk1)
    }

    @Test fun gradebook_a_manual_entry_that_differs_is_kept_the_Platonus_value_sits_beside_it() {
        val typed = e(subject = "c1", name = "Экология", rk1 = 60.0)
        val r = mergeGradebook(listOf(typed), listOf(row("Экология", "88", "75")), listOf(KnownSubject("c1", listOf("Экология"))), idOf)
        val x = r.scores[0]
        assertEquals(60.0, x.rk1, "what the student typed stays")
        assertEquals(75.0, x.rk2, "an empty field takes Platonus")
        assertEquals(PlMarks(88.0, 75.0, null), x.pl)
    }

    @Test fun gradebook_a_Platonus_driven_field_follows_Platonus_a_later_manual_edit_stops_it() {
        val known = listOf(KnownSubject("p:экология", listOf("Экология")))
        var s = mergeGradebook(emptyList(), listOf(row("Экология", "70")), known, idOf).scores
        assertEquals(70.0, s[0].rk1)
        s = mergeGradebook(s, listOf(row("Экология", "72")), known, idOf).scores
        assertEquals(72.0, s[0].rk1, "untouched field updated")
        s = s.map { it.copy(rk1 = 50.0) }
        s = mergeGradebook(s, listOf(row("Экология", "80")), known, idOf).scores
        assertEquals(50.0, s[0].rk1, "manual value wins")
        assertEquals(80.0, s[0].pl?.rk1)
    }

    @Test fun gradebook_a_non_number_mark_never_clears_a_value_and_a_second_run_changes_nothing() {
        val known = listOf(KnownSubject("p:экология", listOf("Экология")))
        val a = mergeGradebook(emptyList(), listOf(row("Экология", "70", "", "80")), known, idOf, 1)
        val b = mergeGradebook(a.scores, listOf(row("Экология", "н.п.", "", "")), known, idOf, 2)
        assertEquals(false, b.changed)
        assertEquals(listOf<Double?>(70.0, 80.0), listOf(b.scores[0].rk1, b.scores[0].exam))
        val c = mergeGradebook(a.scores, listOf(row("Экология", "70", "", "80")), known, idOf, 3)
        assertEquals(false, c.changed)
        assertSame(a.scores, c.scores)
    }

    @Test fun gradebook_marks_feed_the_what_do_I_need_maths_and_survive_cleanScores() {
        val r = mergeGradebook(emptyList(), listOf(row("Экология", "78", "85")), emptyList(), idOf)
        assertEquals(81.5, admission(r.scores[0]))
        assertNotNull(needFor(r.scores[0], "B"))
        val json = Json { encodeDefaults = true }
        val back = cleanScores(Json.parseToJsonElement(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(GradeEntry.serializer()), r.scores)))
        assertEquals(PlMarks(78.0, 85.0, null), back[0].pl)
    }

    @Test fun mergeGradebook_Platonus_ratings_R1_R2_win_over_the_RK_columns_RK_is_the_fallback() {
        val r = mergeGradebook(
            emptyList(),
            listOf(GradebookRow("Экология", rk1 = "75", r1 = "75.4", rk2 = "77", r2 = "78.57"), GradebookRow("Физика", rk1 = "70")),
            emptyList(), { it },
        )
        assertEquals(listOf<Double?>(75.4, 78.6), listOf(r.scores[0].rk1, r.scores[0].rk2))
        assertEquals(70.0, r.scores[1].rk1)
    }

    @Test fun subject_id_is_stable_and_ascii() {
        val a = subjectId("Экология")
        assertEquals(a, subjectId("  экология "))
        assertTrue(a.startsWith("s") && a.all { it.isLetterOrDigit() && it.code < 128 })
    }

    @Test fun custom_formula_stays_inside_its_bounds() {
        assertEquals(GRADING, gradingOf(0.1, 50.0))
        assertEquals(GRADING, gradingOf(0.4, 70.0))
        val g = gradingOf(0.5, 45.0)
        assertEquals(0.5, g.admission)
        assertEquals(45.0, g.minFinal)
    }

    @Test fun fmtScore_trims_the_decimal_zero() {
        assertEquals("82.9", fmtScore(82.9))
        assertEquals("85", fmtScore(85.0))
        assertEquals("—", fmtScore(null))
        assertEquals("73.9", fmtScore(73.9))
    }
}
