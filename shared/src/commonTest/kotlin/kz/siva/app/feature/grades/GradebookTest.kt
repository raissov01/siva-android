package kz.siva.app.feature.grades

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** one to one with frontend/src/lib/gradebook.test.ts */
class GradebookTest {
    private fun sub(
        r1: String = "", r2: String = "", rk1: String = "", rk2: String = "", admission: String = "",
        finalControl: String = "", finalPercent: String = "", finalLetter: String = "", groups: List<PlGradeGroup> = emptyList(),
    ) = PlGradeSubject(name = "X", groups = groups, rk1 = rk1, r1 = r1, rk2 = rk2, r2 = r2, admission = admission, finalControl = finalControl, finalPercent = finalPercent, finalLetter = finalLetter)

    private fun grp(weeks: Map<String, String>, code: String = "", teacher: String = "") = PlGradeGroup(code = code, teacher = teacher, weeks = weeks)

    @Test fun band_the_edges_belong_to_the_higher_band() {
        assertEquals(Band.A, band(100.0)); assertEquals(Band.A, band(90.0)); assertEquals(Band.B, band(89.9))
        assertEquals(Band.B, band(75.0)); assertEquals(Band.C, band(74.9)); assertEquals(Band.C, band(50.0)); assertEquals(Band.D, band(49.9)); assertEquals(Band.D, band(0.0))
    }

    @Test fun mark_plain_numbers_only() {
        assertEquals(90.0, mark("90.0")); assertEquals(80.67, mark("80,67")); assertNull(mark("н.п."))
        assertNull(mark("недоп.")); assertNull(mark("")); assertNull(mark("101")); assertNull(mark(null))
    }

    @Test fun cells_number_np_abs_empty_other_text() {
        assertEquals(Cell(6, CellKind.Num, 90.0, "90"), cellOf(6, "90"))
        assertEquals(CellKind.Np, cellOf(1, "н.п.").kind)
        assertEquals(CellKind.Abs, cellOf(1, "Н").kind)
        assertEquals(CellKind.Empty, cellOf(1, "").kind)
        assertEquals(CellKind.Empty, cellOf(1, null).kind)
        assertEquals(CellKind.Text, cellOf(1, "зачёт").kind)
    }

    @Test fun week_strip_15_weeks_number_wins_over_n_over_np_across_groups_empty_stays_empty() {
        val strip = weekStrip(listOf(
            grp(mapOf("1" to "н.п.", "2" to "н", "3" to "85", "4" to "н.п.")),
            grp(mapOf("1" to "н.п.", "2" to "70", "3" to "н", "4" to "н")),
        ))
        assertEquals(15, strip.size)
        assertEquals(listOf(CellKind.Np to null, CellKind.Num to 70.0, CellKind.Num to 85.0, CellKind.Abs to null), strip.take(4).map { it.kind to it.value })
        assertTrue(strip.drop(4).all { it.kind == CellKind.Empty })
        assertEquals(15, weekStrip(emptyList()).size)
    }

    @Test fun absences_counts_every_n_of_every_group() {
        assertEquals(3, absences(listOf(grp(mapOf("1" to "н", "2" to "90", "3" to "н")), grp(mapOf("1" to "н", "2" to "н.п.")))))
        assertEquals(3, totalAbsences(listOf(sub(groups = listOf(grp(mapOf("1" to "н")))), sub(groups = listOf(grp(mapOf("5" to "н", "6" to "н")))))))
        assertEquals(0, absences(emptyList()))
    }

    @Test fun current_result_final_once_the_exam_is_in_otherwise_the_latest_rating() {
        assertEquals(GradeResult.Rating("Р1", 85.0), currentResult(sub(r1 = "85", finalPercent = "0", finalLetter = "F")))
        assertEquals(GradeResult.Rating("Р2", 70.5), currentResult(sub(r1 = "85", r2 = "70.5")))
        assertEquals(GradeResult.Final(84.5, "B"), currentResult(sub(r1 = "80", finalControl = "90", finalPercent = "84.5", finalLetter = "B")))
        // «недоп.» with a 0 % F is not a result: the rating stays
        assertEquals(GradeResult.Rating("Р1", 80.0), currentResult(sub(r1 = "80", finalControl = "недоп.", finalPercent = "0", finalLetter = "F")))
        // a final % above zero counts even without a numeric exam mark
        assertTrue(currentResult(sub(finalPercent = "61", finalLetter = "C")) is GradeResult.Final)
        assertEquals(GradeResult.None, currentResult(sub()))
    }

    @Test fun average_of_the_current_results_subjects_without_one_are_skipped() {
        assertEquals(75.5, averageRating(listOf(sub(r1 = "80"), sub(r1 = "90", r2 = "71"), sub())))
        assertNull(averageRating(listOf(sub())))
        assertNull(averageRating(emptyList()))
    }

    @Test fun teacher_line_and_stream_code() {
        assertEquals(TeacherLine("Иванов И., Петров П.", "A-L +2"), teacherLine(listOf(grp(emptyMap(), "A-L", "Иванов И."), grp(emptyMap(), "A-P", "Иванов И."), grp(emptyMap(), "A-S", "Петров П."))))
        assertEquals(TeacherLine("", ""), teacherLine(emptyList()))
    }

    @Test fun next_RK_from_the_calendar_and_the_term_label() {
        val ev = listOf(
            PlCalEvent("boundary", 1, "2026-10-12", "2026-10-16"),
            PlCalEvent("boundary", 2, "2026-12-01", "2026-12-05"),
            PlCalEvent("holiday", null, "2026-11-25", "2026-11-25"),
        )
        assertEquals(1, nextBoundary(ev, "2026-10-16")?.number)
        assertEquals(2, nextBoundary(ev, "2026-10-17")?.number)
        assertNull(nextBoundary(ev, "2027-01-01"))
        assertNull(nextBoundary(null, "2026-01-01"))
        assertEquals(TermParts("2026–2027", 1, false), termParts(2026, 1))
        assertEquals(TermParts("2026–2027", 2, true), termParts(2026, -2))
    }

    @Test fun group_type_from_the_code_suffix() {
        assertEquals(GroupType(GroupKind.Lecture, "L"), groupKind("PYaP 112252-16-L"))
        assertEquals(GroupKind.Lab, groupKind("PYaP 112252-35-Lab").kind)
        assertEquals(GroupKind.Srsp, groupKind("PYaP 112252-15-SRSP").kind)
        assertEquals(GroupKind.Srsp, groupKind("X-1-СРСП").kind)
        assertEquals(GroupKind.Practice, groupKind("X-2-P").kind)
        assertEquals(GroupKind.Practice, groupKind("X-2-Pr").kind)
        assertEquals(GroupKind.Practice, groupKind("X-2-S").kind)
        assertEquals(GroupType(GroupKind.Other, "Zz"), groupKind("X-2-Zz"))
        assertEquals(GroupType(GroupKind.Other, ""), groupKind("112252-16"))
        assertEquals(GroupType(GroupKind.Other, ""), groupKind(""))
    }

    @Test fun groups_sorted_lecture_practice_lab_srsp_a_strip_and_the_absences_per_group() {
        val python = listOf(
            grp(mapOf("7" to "85", "9" to "н.п.", "10" to "н.п.", "11" to "90"), "PYaP 112252-15-SRSP"),
            grp(mapOf("2" to "90", "3" to "н", "11" to "95", "12" to "95"), "PYaP 112252-35-Lab"),
            grp(mapOf("2" to "90", "11" to "95", "4" to "н", "5" to "н"), "PYaP 112252-16-L"),
        )
        val sorted = sortedGroups(python)
        assertEquals(listOf(GroupKind.Lecture, GroupKind.Lab, GroupKind.Srsp), sorted.map { groupKind(it.code).kind })
        // each group keeps its own marks: nothing is merged away
        assertEquals(listOf(2, 11), weekStrip(listOf(sorted[0])).filter { it.kind == CellKind.Num }.map { it.week })
        assertEquals(listOf(2, 11, 12), weekStrip(listOf(sorted[1])).filter { it.kind == CellKind.Num }.map { it.week })
        assertEquals(listOf(CellKind.Num, CellKind.Empty, CellKind.Np, CellKind.Np, CellKind.Num), weekStrip(listOf(sorted[2])).map { it.kind }.subList(6, 11))
        assertEquals(listOf(2, 1, 0), sorted.map { groupAbsences(it) })
        assertEquals(3, totalAbsences(listOf(sub(groups = python))))
    }

    @Test fun teacher_is_printed_beside_a_group_only_when_it_differs_from_the_lead_one() {
        val gs = listOf("А.", "А.", "Б.", "").map { grp(emptyMap(), teacher = it) }
        assertEquals(listOf("", "", "Б.", ""), gs.map { groupTeacher(gs, it) })
    }

    private fun st(s: PlGradeSubject): Pair<Status, StatusWhy>? = subjectView(s).let { v -> if (v.status != null) v.status to v.why!! else null }

    @Test fun subjectView_both_ratings_in_the_admission_rating_decides_not_the_latest_rating() {
        // R1=20, R2=75: the admission rating 47.5 is below 50 → not admitted, whatever Р2 says
        val low = subjectView(sub(r1 = "20", r2 = "75"))
        assertEquals(Triple(Status.Risk, StatusWhy.AdmBelow, 47.5), Triple(low.status, low.why, low.admission))
        assertEquals(GradeResult.Admission(47.5), low.result)
        // R1=80, R2=44.9: the admission rating 62.45 → shown 62.5, admitted, at the edge (50–74)
        val ok = subjectView(sub(r1 = "80", r2 = "44.9"))
        assertEquals(Triple(Status.Edge, StatusWhy.AdmOk, 62.5), Triple(ok.status, ok.why, ok.admission))
        assertEquals(62.5, resultValue(ok.result))
        assertEquals(Status.Good to StatusWhy.AdmOk, st(sub(r1 = "80", r2 = "90")))
        assertEquals(Status.Good to StatusWhy.AdmOk, st(sub(r1 = "75", r2 = "75")))
    }

    @Test fun subjectView_Platonus_own_admission_wins_over_R1_plus_R2_over_2() {
        val v = subjectView(sub(r1 = "75", r2 = "64.5", admission = "69.8"))
        assertEquals(Triple(Status.Edge, StatusWhy.AdmOk, 69.8), Triple(v.status, v.why, v.admission))
        assertEquals(Status.Risk to StatusWhy.AdmBelow, st(sub(r1 = "60", r2 = "60", admission = "45")))
        // with only Р1 in, Platonus' partial «admission» (= Р1) is not an admission rating yet
        val one = subjectView(sub(r1 = "80.67", admission = "80.67"))
        assertEquals(StatusWhy.OneOk, one.why); assertNull(one.admission); assertTrue(one.result is GradeResult.Rating)
        // the РК columns stand in for a missing rating, as in the sheet's exam maths
        assertEquals(45.0, subjectView(sub(rk1 = "40", rk2 = "50")).admission)
    }

    @Test fun subjectView_rounding_edge_compared_as_shown_with_the_EPS() {
        // 49.95 is shown as «50»: not «below 50»
        val edge = subjectView(sub(r1 = "49.9", r2 = "50"))
        assertEquals(Triple(50.0, Status.Edge, StatusWhy.AdmOk), Triple(edge.admission, edge.status, edge.why))
        assertEquals(Status.Edge to StatusWhy.AdmOk, st(sub(admission = "49.95", r1 = "49.9", r2 = "50")))
        assertEquals(Status.Risk to StatusWhy.AdmBelow, st(sub(r1 = "49.8", r2 = "50")))
        assertEquals(Status.Edge to StatusWhy.AdmOk, st(sub(r1 = "50", r2 = "50")))
        assertEquals(Status.Good to StatusWhy.AdmOk, st(sub(r1 = "74.9", r2 = "75")))
        assertEquals(Status.Edge to StatusWhy.AdmOk, st(sub(r1 = "74.8", r2 = "75")))
    }

    @Test fun subjectView_only_R1_in_the_same_bands_and_the_R2_needed_for_admission() {
        assertNull(subjectView(sub()).status)
        val a = subjectView(sub(r1 = "40"))
        assertEquals(listOf<Any?>(Status.Risk, StatusWhy.OneBelow, 60.0, "Р2"), listOf(a.status, a.why, a.need, a.other))
        assertEquals(GradeResult.Rating("Р1", 40.0), a.result)
        val b = subjectView(sub(r1 = "31.25")) // shown 31.3 → Р2 ≥ 68.7 makes (31.3 + 68.7) / 2 = 50
        assertEquals(listOf<Any?>(StatusWhy.OneBelow, 68.7), listOf(b.why, b.need))
        val c74 = subjectView(sub(r1 = "74.9"))
        assertEquals(listOf<Any?>(Status.Edge, 25.1), listOf(c74.status, c74.need))
        val c50 = subjectView(sub(r1 = "50"))
        assertEquals(listOf<Any?>(Status.Edge, StatusWhy.OneOk), listOf(c50.status, c50.why))
        val c80 = subjectView(sub(r1 = "80.67"))
        assertEquals(listOf<Any?>(Status.Good, 19.3), listOf(c80.status, c80.need))
        assertEquals(0.0, subjectView(sub(r1 = "100")).need)
        assertEquals(100.0, subjectView(sub(r1 = "0")).need) // still reachable: 100 on Р2
        // a policy where Р2 alone cannot lift it (weights from the grading, not hard-coded)
        val g = GRADING.copy(rk1 = 0.8, rk2 = 0.2)
        val c = subjectView(sub(r1 = "30"), g)
        assertEquals(listOf<Any?>(Status.Risk, StatusWhy.OneUnreachable, null), listOf(c.status, c.why, c.need))
    }

    @Test fun subjectView_a_finished_subject_is_passed_whatever_the_letter_or_a_risk_when_it_failed() {
        assertEquals(Status.Passed to StatusWhy.FinalPass, st(sub(r2 = "40", finalControl = "92", finalPercent = "96", finalLetter = "A")))
        assertEquals(Status.Passed to StatusWhy.FinalPass, st(sub(r1 = "60", r2 = "62", finalControl = "60", finalPercent = "62", finalLetter = "C-")))
        assertEquals(GradeResult.Final(62.0, "C-"), subjectView(sub(r1 = "60", r2 = "62", finalControl = "60", finalPercent = "62", finalLetter = "C-")).result)
        assertEquals(Status.Risk to StatusWhy.ExamBelow, st(sub(finalControl = "30", finalPercent = "45", finalLetter = "F")))
        assertEquals(Status.Risk to StatusWhy.FinalFail, st(sub(finalControl = "55", finalPercent = "45", finalLetter = "F")))
        assertEquals(Status.Risk to StatusWhy.FinalFail, st(sub(finalControl = "55", finalPercent = "52", finalLetter = "F"))) // Platonus' «F» counts
        // an exam below the minimum fails even with a passing final
        assertEquals(Status.Risk to StatusWhy.ExamBelow, st(sub(r1 = "90", r2 = "90", finalControl = "40", finalPercent = "70", finalLetter = "C+")))
        assertEquals(Status.Passed to StatusWhy.FinalPass, st(sub(finalControl = "50", finalPercent = "50", finalLetter = "D")))
        assertEquals(Status.Passed to StatusWhy.FinalPass, st(sub(finalControl = "зачет", finalPercent = "100", finalLetter = "A")))
    }

    @Test fun subjectView_nedop_and_a_fail_word_in_the_exam_column_is_a_risk_with_its_own_reason() {
        assertEquals(Status.Risk to StatusWhy.NotAdmitted, st(sub(finalControl = "недоп.", finalPercent = "0", finalLetter = "F", admission = "40")))
        for (w in listOf("незачет", "Незачёт", "не зачтено", "Не зачтено", "неявка", "не явился", "fail", "сынақтан өтпеді"))
            assertEquals(Status.Risk to StatusWhy.ExamFail, st(sub(r1 = "90", r2 = "90", finalControl = w)), w)
        // even with a final percent printed
        assertEquals(Status.Risk to StatusWhy.ExamFail, st(sub(finalControl = "незачет", finalPercent = "100", finalLetter = "A")))
        // a pass word mid-term: the ratings still decide
        assertEquals(Status.Good to StatusWhy.AdmOk, st(sub(r1 = "90", r2 = "90", finalControl = "зачет")))
    }

    @Test fun examText_and_examBad_one_pass_fail_rule() {
        val cases = listOf(
            Triple("зачет", ExamText.Pass, false), Triple("Зачёт", ExamText.Pass, false), Triple("зачтено", ExamText.Pass, false),
            Triple("сынақ", ExamText.Pass, false), Triple("сынақтан өтті", ExamText.Pass, false), Triple("pass", ExamText.Pass, false),
            Triple("незачет", ExamText.Fail, true), Triple("незачёт", ExamText.Fail, true), Triple("не зачтено", ExamText.Fail, true),
            Triple("не зачет", ExamText.Fail, true), Triple("неявка", ExamText.Fail, true), Triple("не явился", ExamText.Fail, true),
            Triple("сынақтан өтпеді", ExamText.Fail, true), Triple("fail", ExamText.Fail, true),
            Triple("недоп.", ExamText.NotAdmitted, true), Triple("Недопуск", ExamText.NotAdmitted, true),
            Triple("отл", ExamText.Other, true),
            Triple("85", null, false), Triple("", null, false), Triple("  ", null, false),
        )
        for ((raw, kind, bad) in cases) {
            assertEquals(kind, examText(raw), raw)
            assertEquals(bad, examBad(raw), raw)
        }
        assertNull(examText(null))
    }

    @Test fun subjectStatus_the_status_of_subjectView_alone() {
        assertNull(subjectStatus(sub()))
        assertEquals(StatusPair(Status.Risk, StatusWhy.AdmBelow), subjectStatus(sub(r1 = "20", r2 = "75")))
    }

    @Test fun termChoices_numbers_only_years_newest_first_terms_in_platonus_order() {
        val g = PlGradebook(
            year = 2026, term = -1,
            years = listOf(TermOption("2024"), TermOption("2025"), TermOption("x")),
            terms = listOf(TermOption("2"), TermOption("1"), TermOption("-2")),
        )
        val c = termChoices(g)
        assertEquals(listOf(2026, 2025, 2024), c.years)
        assertEquals(listOf(1, 2, -1, -2), c.terms)
    }
}
