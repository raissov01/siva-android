package kz.siva.app.feature.grades

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** one to one with frontend/src/lib/session-calc.test.ts */
class SessionCalcTest {
    private fun sub(
        groups: List<PlGradeGroup> = emptyList(), admission: String = "", finalControl: String = "",
        tk1: String = "", rk1: String = "", r1: String = "",
    ) = PlGradeSubject(name = "X", groups = groups, tk1 = tk1, rk1 = rk1, r1 = r1, admission = admission, finalControl = finalControl)

    private fun grp(code: String, weeks: Map<String, String>) = PlGradeGroup(code = code, weeks = weeks)

    /** a finished term: every week not given is «н.п.» (no empty cell left) */
    private fun done(weeks: Map<String, String>): Map<String, String> = (1..15).associate { it.toString() to (weeks[it.toString()] ?: "н.п.") }

    private fun near(a: Double?, b: Double, eps: Double, msg: String) = assertTrue(a != null && abs(a - b) <= eps, "$msg: $a vs $b")

    private val real: List<PlGradeSubject> by lazy {
        Json { ignoreUnknownKeys = true }.decodeFromString(ListSerializer(PlGradeSubject.serializer()), REAL_GRADEBOOK_JSON)
    }

    @Test fun real_pages_no_typed_marks_our_rule_gives_Platonus_own_numbers() {
        assertEquals(13, real.size)
        for (r in real) {
            val s = r
            for (half in listOf(1, 2)) {
                val h = halfOf(s, half)
                assertNotNull(h, "${r.name} half $half")
                s.groups.forEachIndexed { i, g -> near(h.groups[i], mark(if (half == 1) g.tk1 else g.tk2)!!, 0.006, "${r.name} ${g.code} ТК$half") }
                near(h.tk, mark(if (half == 1) r.tk1 else r.tk2)!!, 0.006, "${r.name} ТК$half ОБЩ.")
                assertEquals(mark(if (half == 1) r.rk1 else r.rk2), h.rk, "${r.name} РК$half")
                near(h.r, mark(if (half == 1) r.r1 else r.r2)!!, 0.006, "${r.name} Р$half")
            }
            val p = predict(s)
            assertEquals(mark(r.admission), roundPl(p.admission!!), "${r.name} admission")
            assertEquals(true, p.admitted)
            near(roundPl(p.finalValue!!), mark(r.finalPercent)!!, 1.0, "${r.name} final") // 12 of 13 exact, one is 1 off in Platonus' own rounding
            assertNull(p.need) // the exam is in
            assertEquals(0, p.typedCount)
        }
    }

    @Test fun group_TK_numbers_count_n_is_0_np_and_empty_are_skipped_typed_fills_an_empty_cell_only() {
        val g = grp("A-1-L", mapOf("1" to "80", "2" to "н", "3" to "н.п.", "4" to "100", "9" to "90"))
        assertEquals(listOf(80.0, 0.0, 100.0), groupMarks(g, "A-1-L", 1))
        assertEquals(listOf(80.0, 0.0, 100.0, 70.0), groupMarks(g, "A-1-L", 1, mapOf("A-1-L|5" to 70.0, "A-1-L|1" to 10.0, "A-1-L|3" to 50.0)))
        assertEquals(listOf(90.0), groupMarks(g, "A-1-L", 2))
        assertEquals(listOf(5, 6, 7, 8, 10, 11, 12, 13, 14, 15), emptyWeeks(g))
        assertFalse(3 in emptyWeeks(g), "«н.п.» is read-only: no input slot")
    }

    @Test fun weights_lecture_02_srsp_03_practical_groups_share_the_rest_one_group_is_1() {
        fun r(xs: List<Double>) = xs.map { jsRound(it * 1000) / 1000 }
        assertEquals(listOf(0.2, 0.5, 0.3), r(groupWeights(listOf(GroupKind.Lecture, GroupKind.Lab, GroupKind.Srsp))))
        assertEquals(listOf(0.7, 0.3), r(groupWeights(listOf(GroupKind.Practice, GroupKind.Srsp))))
        assertEquals(listOf(0.2, 0.25, 0.25, 0.3), r(groupWeights(listOf(GroupKind.Lecture, GroupKind.Practice, GroupKind.Lab, GroupKind.Srsp))))
        assertEquals(listOf(0.4, 0.6), r(groupWeights(listOf(GroupKind.Lecture, GroupKind.Srsp))))
        assertEquals(listOf(1.0), groupWeights(listOf(GroupKind.Practice)))
    }

    @Test fun partial_typed_marks_only_the_touched_half_is_recomputed_the_other_keeps_printed_values() {
        // first half graded and printed, second half empty in the lecture and practice
        val s = sub(
            groups = listOf(grp("B-1-L", mapOf("1" to "90", "8" to "80")), grp("B-2-P", mapOf("1" to "70", "2" to "80")), grp("B-3-SRSP", mapOf("7" to "60", "15" to "100"))),
            tk1 = "74", rk1 = "73", r1 = "73.9",
        )
        val base = predict(s)
        assertEquals(73.9, base.h1!!.r) // printed value wins while untouched
        near(base.h2!!.r, (0.4 * 80 + 0.6 * 100 + (80 + 100) / 2.0) / 2, 1e-9, "Р2 from real marks only (no practice mark yet → lecture + СРСП)")
        val typed = mapOf("B-2-P#1|9" to 60.0, "B-2-P#1|10" to 80.0)
        val p = predict(s, typed)
        assertEquals(73.9, p.h1!!.r)
        val tk2 = 0.2 * 80 + 0.5 * 70 + 0.3 * 100
        val rk2 = (80 + 70 + 100) / 3.0
        near(p.h2!!.tk, tk2, 1e-9, "ТК2"); near(p.h2!!.rkRaw, rk2, 1e-9, "РК2"); assertEquals(83.0, p.h2!!.rk)
        near(p.admission, (73.9 + (tk2 + rk2) / 2) / 2, 1e-9, "admission")
        // weeks are still empty in this term: no «admitted» verdict and no exam table yet
        assertFalse(p.complete); assertTrue(p.open > 0); assertNull(p.admitted); assertNull(p.need)
        assertEquals(2, p.typedCount)
    }

    @Test fun admission_below_50_not_admitted_no_exam_table() {
        val s = sub(groups = listOf(grp("C-1-P", done(mapOf("1" to "40", "8" to "30", "2" to "", "9" to "", "10" to "", "11" to "")))))
        assertNull(predict(s).admitted, "four empty weeks left: no verdict")
        val p = predict(sub(groups = listOf(grp("C-1-P", done(mapOf("1" to "40", "8" to "30"))))))
        assertEquals(false, p.admitted)
        assertNull(p.need)
        val q = predict(s, mapOf("C-1-P#0|9" to 100.0, "C-1-P#0|10" to 100.0, "C-1-P#0|11" to 100.0, "C-1-P#0|2" to 100.0))
        assertEquals(true, q.admitted)
    }

    @Test fun empty_subjects_no_groups_or_no_marks_give_no_prediction_one_half_only_is_partial() {
        for (s in listOf(sub(), sub(groups = listOf(grp("D-1-L", emptyMap()))), sub(groups = listOf(grp("D-1-L", mapOf("1" to "н.п.")))))) {
            val p = predict(s)
            assertNull(p.h1); assertNull(p.h2); assertNull(p.admission); assertNull(p.admitted); assertNull(p.need)
        }
        val one = predict(sub(groups = listOf(grp("D-1-L", emptyMap()))), mapOf("D-1-L#0|3" to 80.0))
        assertTrue(one.partial); assertEquals(80.0, one.admission); assertNull(one.admitted)
    }

    @Test fun typed_marks_parse_set_clear_store_key_damaged_storage() {
        assertEquals(ScoreInput.Empty, parseTyped("")); assertEquals(ScoreInput.Num(85.0), parseTyped("85")); assertEquals(ScoreInput.Num(88.5), parseTyped("88,5"))
        assertEquals(ScoreInput.Invalid, parseTyped("101")); assertEquals(ScoreInput.Invalid, parseTyped("-1")); assertEquals(ScoreInput.Invalid, parseTyped("abc"))
        var t: TermTyped = setTyped(emptyMap(), "Пән", slotKey("A", 9), 80.0)
        t = setTyped(t, "Пән", slotKey("A", 10), 90.0)
        t = setTyped(t, "Басқа", slotKey("B", 2), 70.0)
        assertEquals(mapOf("Пән" to mapOf("A|9" to 80.0, "A|10" to 90.0), "Басқа" to mapOf("B|2" to 70.0)), t)
        t = setTyped(t, "Басқа", "B|2", null)
        assertEquals(listOf("Пән"), t.keys.toList())
        assertEquals(emptyMap(), clearSubject(t, "Пән"))
        assertEquals("siva.sesscalc.v1:7:2026:1", storageKey(7, 2026, 1))
        assertEquals("siva.sesscalc.v1:guest:2026:-1", storageKey(null, 2026, -1))
        assertEquals(emptyMap(), cleanTyped(null)); assertEquals(emptyMap(), cleanTyped(Json.parseToJsonElement("[1]")))
        assertEquals(
            mapOf("a" to mapOf("x|3" to 50.0)),
            cleanTyped(Json.parseToJsonElement("""{"a":{"x|3":50,"x|4":150,"bad":3,"x|5":"9"},"b":"no","c":{}}""")),
        )
    }

    @Test fun admitted_on_the_printed_rounded_admission_49_6_to_50_admitted_49_4_to_49_not() {
        // one practice group: Р = ТК = РК, so the admission is the mean of the two halves' marks
        fun at(a: Double, b: Double) = predict(sub(groups = listOf(grp("E-1-P", done(mapOf("1" to fmtRaw(a), "8" to fmtRaw(b)))))))
        val yes = at(49.2, 50.0)
        assertTrue(abs(yes.admission!! - 49.6) < 1e-9)
        assertEquals(50.0, roundPl(yes.admission!!))
        assertEquals(true, yes.admitted)
        assertTrue(yes.need != null && yes.need.any { it.need != null }, "the exam table is shown and reachable")
        val no = at(48.8, 50.0)
        assertTrue(abs(no.admission!! - 49.4) < 1e-9)
        assertEquals(49.0, roundPl(no.admission!!))
        assertEquals(false, no.admitted)
        assertNull(no.need)
    }

    private fun fmtRaw(x: Double): String = x.toString().removeSuffix(".0")

    @Test fun two_groups_with_the_same_code_keep_their_own_slots_a_stale_typed_key_changes_nothing() {
        val s = sub(groups = listOf(grp("F-1-P", mapOf("1" to "80")), grp("F-1-P", mapOf("1" to "60"))), r1 = "70", tk1 = "70", rk1 = "70")
        assertNotEquals(groupId(s.groups[0], 0), groupId(s.groups[1], 1))
        val p = predict(s, mapOf(slotKey(groupId(s.groups[0], 0), 2) to 100.0))
        assertEquals(listOf<Double?>(90.0, 60.0), p.h1!!.groups)
        assertEquals(1, p.typedCount)
        // a key for week 1, already graded: ignored, Platonus' printed Р1 stays
        val q = predict(s, mapOf(slotKey(groupId(s.groups[0], 0), 1) to 0.0))
        assertEquals(70.0, q.h1!!.r)
        assertEquals(0, q.typedCount)
    }

    @Test fun the_term_is_still_running_no_admitted_until_every_empty_week_has_a_mark() {
        // weeks 1–10 graded, 11–15 not yet
        val w = (1..10).associate { it.toString() to "90" }
        val s = sub(groups = listOf(grp("F-1-P", w)))
        val p = predict(s)
        assertNotNull(p.h2, "Р2 is computed from the marks so far")
        assertEquals(5, p.open); assertFalse(p.complete); assertNull(p.admitted); assertNull(p.need)
        val typed = (11..15).associate { "F-1-P#0|$it" to 70.0 }
        val q = predict(s, typed)
        assertEquals(0, q.open); assertTrue(q.complete); assertEquals(true, q.admitted); assertNotNull(q.need)
        // a finished past term with Platonus' printed admission is complete even if a cell stayed empty
        val past = predict(sub(groups = listOf(grp("F-1-P", mapOf("1" to "90", "8" to "90"))), admission = "90"))
        assertTrue(past.complete); assertEquals(true, past.admitted)
    }

    /* ---------- the main path: one average for the remaining weeks ---------- */
    // a term in its 10th week: one practice group graded in weeks 1–10, weeks 11–15 empty
    private fun mid(marks: List<Int>) = sub(groups = listOf(grp("M-1-P", marks.mapIndexed { i, m -> (i + 1).toString() to m.toString() }.toMap())))

    @Test fun fill_remaining_weeks_every_empty_cell_gets_the_average_graded_cells_untouched_null_clears() {
        val s = sub(groups = listOf(grp("A-1-L", mapOf("1" to "80", "2" to "н", "3" to "н.п.")), grp("A-2-P", done(mapOf("1" to "70", "9" to "")))))
        val slots = emptySlots(s)
        assertEquals(12 + 1, slots.size)
        assertTrue("A-1-L#0|1" !in slots && "A-1-L#0|3" !in slots)
        val t = fillRemaining(s, 70.0)
        assertEquals(slots.sorted(), t.keys.sorted())
        assertTrue(t.values.all { it == 70.0 })
        assertEquals(emptyMap(), fillRemaining(s, null))
        assertEquals(100.0, fillRemaining(s, 150.0)["A-2-P#1|9"], "clamped to 0–100")
        // filling every remaining week closes the term: a verdict appears
        assertNull(predict(s).admitted)
        val p = predict(s, t)
        assertEquals(0, p.open); assertTrue(p.complete); assertEquals(true, p.admitted)
        assertEquals(Uniform.Value(70.0), uniformAvg(s, t))
        assertEquals(Uniform.NoneTyped, uniformAvg(s, emptyMap()))
        assertEquals(Uniform.Mixed, uniformAvg(s, t + ("A-2-P#1|9" to 90.0)))
        assertEquals(Uniform.Mixed, uniformAvg(s, mapOf("A-2-P#1|9" to 90.0)), "only some weeks filled")
        assertEquals(12, weeksLeft(s))
        assertEquals(0, weeksLeft(s, t))
        // a gap before the last graded week is not «ahead»: weeks 11–15 are
        val gap = sub(groups = listOf(grp("G-1-P", mapOf("1" to "80", "10" to "70")), grp("G-2-L", mapOf("3" to "90"))))
        assertEquals(5, weeksLeft(gap))
    }

    @Test fun minimum_average_for_admission_the_lowest_whole_average_that_is_admitted() {
        // weeks 1–7 at 40, 8–10 at 40, weeks 11–15 empty → x ≥ 70.4 → 71
        val s = mid(List(10) { 40 })
        val x = minAvgForAdmission(s)
        assertEquals(71, x)
        assertEquals(true, predict(s, fillRemaining(s, x!!.toDouble())).admitted)
        assertEquals(false, predict(s, fillRemaining(s, (x - 1).toDouble())).admitted)
        // already safe: 0 is enough; hopeless: null
        assertEquals(0, minAvgForAdmission(mid(List(10) { 90 })))
        assertNull(minAvgForAdmission(mid(List(10) { 0 })))
        // nothing left to fill
        assertNull(minAvgForAdmission(sub(groups = listOf(grp("C-1-P", done(mapOf("1" to "40", "8" to "30")))))))
    }

    @Test fun subject_status_in_words_admitted_not_admitted_risky_open_exam_in_nothing_risky_first() {
        fun st(s: PlGradeSubject) = subjectCalcStatus(s)
        val open = st(mid(List(10) { 80 }))
        assertEquals(CalcStatusKind.Open, open.kind); assertEquals(5, open.weeksLeft); assertEquals(80.0, open.admission); assertEquals(0, open.minAvg)
        val risky = st(mid(List(10) { 40 }))
        assertEquals(CalcStatusKind.Risky, risky.kind); assertEquals(40.0, risky.admission); assertEquals(71, risky.minAvg)
        assertEquals(CalcStatusKind.Risky, st(mid(List(10) { 0 })).kind)
        assertEquals(CalcStatusKind.NotAdmitted, st(sub(groups = listOf(grp("C-1-P", done(mapOf("1" to "40", "8" to "30")))))).kind)
        assertEquals(CalcStatusKind.Admitted, st(sub(groups = listOf(grp("C-1-P", done(mapOf("1" to "80", "8" to "70")))))).kind)
        assertEquals(CalcStatusKind.Exam, st(real[0]).kind)
        assertEquals(CalcStatusKind.None, st(sub()).kind)
        // a closed term with an exam mark: Platonus' printed admission is shown while nothing is typed
        val examIn = sub(groups = listOf(grp("P-1-L", done(mapOf("1" to "90", "9" to "95")))), admission = "81", finalControl = "35")
        assertEquals(CalcStatusKind.Exam to 81.0, st(examIn).let { it.kind to it.admission })
        // the student's own answer changes the status: 75 in the remaining weeks admits the risky subject
        val s = mid(List(10) { 40 })
        assertEquals(CalcStatusKind.Admitted, subjectCalcStatus(s, fillRemaining(s, 75.0)).kind)
        assertEquals(CalcStatusKind.NotAdmitted, subjectCalcStatus(s, fillRemaining(s, 30.0)).kind)
        val order = listOf(CalcStatusKind.Admitted, CalcStatusKind.Open, CalcStatusKind.None, CalcStatusKind.Risky, CalcStatusKind.Exam, CalcStatusKind.NotAdmitted).sortedBy { STATUS_RANK[it] }
        assertEquals(listOf(CalcStatusKind.NotAdmitted, CalcStatusKind.Risky, CalcStatusKind.Open, CalcStatusKind.Admitted, CalcStatusKind.Exam, CalcStatusKind.None), order)
    }

    @Test fun Platonus_nedop_with_empty_weeks_only_means_incomplete_with_none_left_it_is_final() {
        assertEquals(ExamWord.NotAdmitted, examWord(" недоп. ")); assertEquals(ExamWord.NotAdmitted, examWord("Недопуск"))
        assertEquals(ExamWord.NoShow, examWord("н")); assertNull(examWord("85")); assertNull(examWord(""))
        // «недоп.» + 62 printed, weeks 11–15 still empty: open, the forecast decides (62 is not a verdict)
        val running = sub(groups = listOf(grp("N-1-P", (1..10).associate { it.toString() to "62" })), admission = "62", finalControl = "недоп.")
        assertTrue(pendingNotAdmitted(running))
        assertEquals("", forCalc(running).finalControl)
        val r = subjectCalcStatus(running)
        assertEquals(CalcStatusKind.Open, r.kind); assertEquals(ExamWord.NotAdmitted, r.platonus); assertEquals(5, r.weeksLeft)
        assertEquals(CalcStatusKind.Admitted, subjectCalcStatus(running, fillRemaining(forCalc(running), 70.0)).kind)
        // the same «недоп.» + 62 with no empty week left: Platonus' verdict stands, the admission number is kept
        val final = sub(groups = listOf(grp("N-1-P", done(mapOf("1" to "62", "8" to "62")))), admission = "62", finalControl = "недоп.")
        assertFalse(pendingNotAdmitted(final))
        val f = subjectCalcStatus(final)
        assertEquals(Triple(CalcStatusKind.NotAdmitted, 62.0, ExamWord.NotAdmitted), Triple(f.kind, f.admission, f.platonus))
        // «н» in the exam column: did not come to the exam, never «admitted»
        val absent = sub(groups = listOf(grp("N-1-P", done(mapOf("1" to "80", "8" to "80")))), admission = "80", finalControl = "н")
        assertEquals(CalcStatusKind.NoShow, subjectCalcStatus(absent).kind)
        assertEquals(STATUS_RANK[CalcStatusKind.NoShow], STATUS_RANK[CalcStatusKind.NotAdmitted])
    }

    @Test fun a_half_with_only_np_never_closes_no_unreachable_the_status_stays_open_not_risky() {
        // weeks 1–5 at 90, 6–7 empty, 8–15 «н.п.»: the second half has no mark, so no verdict can come
        val weeks = mutableMapOf("1" to "90", "2" to "90", "3" to "90", "4" to "90", "5" to "90")
        for (w in 8..15) weeks[w.toString()] = "н.п."
        val s = sub(groups = listOf(grp("H-1-P", weeks)))
        assertNull(minAvgForAdmission(s))
        assertFalse(admissionUnreachable(s))
        val st = subjectCalcStatus(s)
        assertEquals(CalcStatusKind.Open, st.kind); assertFalse(st.unreachable)
        // a really hopeless subject is still «unreachable»
        val zero = mid(List(10) { 0 })
        assertTrue(admissionUnreachable(zero))
        assertEquals(CalcStatusKind.Risky, subjectCalcStatus(zero).kind)
    }
}
