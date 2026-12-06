package kz.siva.app.feature.study

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kz.siva.app.core.Lang
import kotlin.time.Instant

/** Ports of frontend/src/lib/focus.test.ts: absolute end instants, the 90 % rule, the Almaty day line, broken storage */
class FocusTest {
    // 2026-12-02 10:00 Almaty (UTC+5) = 05:00Z
    private val t0 = Instant.parse("2026-12-02T05:00:00Z").toEpochMilliseconds()
    private fun at(min: Long) = t0 + min * Focus.MIN_MS
    private fun run25() = Focus.start(Focus.IDLE, t0)

    @Test fun aSessionIsAnAbsoluteIntervalWhatIsLeftComesFromEndsAtNotFromCounting() {
        val s = run25()
        assertEquals(Phase.RUNNING, s.phase)
        assertEquals(at(25), s.endsAt)
        assertEquals(25 * Focus.MIN_MS, Focus.remainingMs(s, at(0)))
        assertEquals("25:00", Focus.clock(Focus.remainingMs(s, at(0))))
        // the screen was left for 10 minutes and looked at again: the same instants give the right time
        assertEquals("14:30", Focus.clock(Focus.remainingMs(s, at(10) + 30_000)))
        assertEquals("00:01", Focus.clock(Focus.remainingMs(s, at(24) + 59_100)))
        assertEquals(0, Focus.remainingMs(s, at(40)))
        assertTrue(kotlin.math.abs(Focus.progress(s, at(5)) - 0.2) < 1e-9)
    }

    @Test fun aClockSetBackCannotShowMoreThanThePhaseIsLong() {
        assertEquals(25 * Focus.MIN_MS, Focus.remainingMs(run25(), t0 - 3 * 3600_000))
    }

    @Test fun theWorkPartEndsOnceRestFollowsThenDoneTheCreditIsYieldedASingleTime() {
        val s = run25()
        assertNull(Focus.settle(s, at(24)).credit)
        val a = Focus.settle(s, at(25))
        assertEquals(Phase.BREAK, a.state.phase)
        assertEquals(at(30), a.state.endsAt)
        assertEquals(Credit("2026-12-02", 25, ""), a.credit)
        assertNull(Focus.settle(a.state, at(26)).credit, "settling the rest again gives nothing")
        assertEquals(a.state, Focus.settle(a.state, at(26)).state)
        val b = Focus.settle(a.state, at(31))
        assertEquals(Phase.DONE, b.state.phase)
        assertEquals(25, b.state.credited)
        // looked at only after everything is over: running -> done in one step, still one credit
        val late = Focus.settle(s, at(500))
        assertEquals(Phase.DONE, late.state.phase)
        assertEquals(25, late.credit?.minutes)
    }

    @Test fun noRestTheWorkPartGoesStraightToDone() {
        val s = Focus.start(Focus.configure(Focus.IDLE, work = 30, rest = 0), t0)
        assertEquals(Phase.DONE, Focus.settle(s, at(30)).state.phase)
    }

    @Test fun stoppingNinetyPercentOfTheWorkPartCountsTheMinutesPassedLessCountsNothing() {
        val s = run25()
        assertEquals(Finish(false, 0, 22), Focus.finish(s, at(22)), "22 of 25 is 88 %")
        val f = Focus.finish(s, at(22) + 30_000) // 22.5 min = exactly 90 %
        assertTrue(f.counted)
        assertEquals(22, f.minutes)
        val early = Focus.stop(s, at(5))
        assertFalse(early.counted)
        assertNull(early.credit)
        assertEquals(Phase.IDLE, early.state.phase)
        assertEquals(25, early.state.work, "the chosen length is kept")
        val late = Focus.stop(s, at(23))
        assertEquals(Credit("2026-12-02", 23, ""), late.credit)
        // a stop after the end is a normal end
        assertEquals(25, Focus.stop(s, at(26)).credit?.minutes)
        // stopping the rest gives nothing new
        val inRest = Focus.settle(s, at(26)).state
        assertNull(Focus.stop(inRest, at(27)).credit)
        assertNull(Focus.stop(Focus.IDLE, at(1)).credit)
    }

    @Test fun theDayOfASessionIsTheAlmatyDayItEnded() {
        val start2350 = Instant.parse("2026-09-30T18:50:00Z").toEpochMilliseconds() // 23:50 on 30 Sep, UTC+5
        val s = Focus.start(Focus.configure(Focus.IDLE, subject = "s1"), start2350)
        assertEquals(Credit("2026-10-01", 25, "s1"), Focus.settle(s, start2350 + 25 * Focus.MIN_MS).credit)
        // the same instants an hour earlier stay on the same day
        val h17 = Instant.parse("2026-09-30T17:00:00Z").toEpochMilliseconds()
        assertEquals("2026-09-30", Focus.settle(Focus.start(Focus.IDLE, h17), h17 + 25 * Focus.MIN_MS).credit?.day)
        // the UTC date is not the Almaty date: 19:25Z on 30 Sep is already 1 Oct in Almaty
        val h19 = Instant.parse("2026-09-30T19:00:00Z").toEpochMilliseconds()
        assertEquals("2026-10-01", Focus.settle(Focus.start(Focus.IDLE, h19), h19 + 25 * Focus.MIN_MS).credit?.day)
    }

    @Test fun lengthsPresetsOwn5To120TheRestFollowsAFifthOfTheWork() {
        assertEquals(listOf(25 to 5, 50 to 10), Focus.PRESETS.map { it.work to it.rest })
        assertEquals(5, Focus.restFor(25))
        assertEquals(10, Focus.restFor(50))
        assertEquals(1, Focus.restFor(5))
        assertEquals(24, Focus.restFor(120))
        assertTrue(Focus.validWork(5) && Focus.validWork(120))
        assertTrue(!Focus.validWork(4) && !Focus.validWork(121))
        val c = Focus.configure(Focus.IDLE, work = 40)
        assertEquals(40 to 8, c.work to c.rest)
        assertEquals(25, Focus.configure(Focus.IDLE, work = 3).work, "an out-of-range length is ignored")
        assertEquals(25, Focus.configure(run25(), work = 50).work, "no change while running")
    }

    @Test fun cleanStateTheEndInstantsAreRecomputedAnOldSessionIsDropped() {
        assertEquals(Phase.IDLE, Focus.cleanState(null, t0).phase)
        assertEquals(Phase.IDLE, Focus.cleanState(FocusState(phase = "nope", startedAt = t0), t0).phase)
        assertEquals(Phase.IDLE, Focus.cleanState(FocusState(phase = Phase.RUNNING, startedAt = 0), t0).phase)
        val s = Focus.cleanState(FocusState(phase = Phase.RUNNING, work = 25, rest = 5, subject = "a", startedAt = t0, endsAt = 1), at(3))
        assertEquals(at(25), s.endsAt, "endsAt is derived from startedAt, not trusted")
        assertEquals(25, Focus.cleanState(FocusState(phase = Phase.RUNNING, work = 9999, rest = 5, startedAt = t0), at(1)).work)
        assertEquals(Phase.IDLE, Focus.cleanState(FocusState(phase = Phase.RUNNING, startedAt = t0), at(25 + 24 * 60 + 1)).phase, "ended more than a day ago")
        assertEquals(Phase.RUNNING, Focus.cleanState(FocusState(phase = Phase.RUNNING, startedAt = t0), at(25 + 60)).phase, "ended an hour ago: still credited when looked at")
        assertEquals(Phase.IDLE, Focus.cleanState(FocusState(phase = Phase.RUNNING, startedAt = t0 + 3 * 24 * 3600_000L), t0).phase, "started days in the future")
        assertEquals("a", Focus.toIdle(s).subject)
    }

    /* ---------- the store: the timer survives leaving the screen (a new process reads the same settings) ---------- */

    private fun stores(settings: MapSettings = MapSettings()): Triple<MapSettings, StudyStore, FocusStore> {
        val store = StudyStore(settings) { t0 }
        return Triple(settings, store, FocusStore(store))
    }

    @Test fun aReloadSeesTheSameEndTimeTheFinishedSessionIsLoggedOnce() {
        val (kv, _, focus) = stores()
        focus.setPlan(t0, work = 25, subject = "math")
        focus.startSession(t0)
        // «the app is killed and opened again 12 minutes later»: nothing but the stored settings survives
        val (_, store2, focus2) = stores(kv)
        val back = focus2.read(at(12))
        assertEquals(Phase.RUNNING, back.phase)
        assertEquals("13:00", Focus.clock(Focus.remainingMs(back, at(12))))
        // reopened after the end: caught up, logged once, even if looked at several times and from a second process
        assertEquals(Phase.BREAK, focus2.advance(at(26)).phase)
        assertEquals(Phase.BREAK, focus2.advance(at(26)).phase)
        val (_, store3, focus3) = stores(kv)
        assertEquals(Phase.BREAK, focus3.advance(at(27)).phase)
        val day = store3.log.value.getValue("2026-12-02")
        assertEquals(25, day.focusMin)
        assertEquals(mapOf("math" to 25), day.bySubject)
        assertEquals(Phase.DONE, focus3.advance(at(40)).phase)
        assertEquals(25, store3.log.value.getValue("2026-12-02").focusMin)
        assertEquals(Phase.IDLE, focus3.dismiss(at(41)).phase)
        assertNotNull(store2)
    }

    @Test fun stoppingBelowNinetyPercentLeavesTheLogAloneAboveItAddsTheMinutes() {
        val (_, store, focus) = stores()
        focus.startSession(t0)
        val r = focus.stopSession(at(10))
        assertFalse(r.counted)
        assertTrue(store.log.value.isEmpty())
        focus.startSession(at(11))
        val r2 = focus.stopSession(at(11 + 24))
        assertTrue(r2.counted)
        assertEquals(24, store.log.value.getValue("2026-12-02").focusMin)
    }

    @Test fun aBrokenStoredValueReadsAsIdleTheNextStartOverwritesIt() {
        val kv = MapSettings()
        kv.putString("study.focus", "{not json")
        kv.putString("study.log", "[1,2")
        val (_, store, focus) = stores(kv)
        assertEquals(Phase.IDLE, focus.read(t0).phase)
        assertTrue(store.log.value.isEmpty())
        focus.startSession(t0)
        assertEquals(Phase.RUNNING, focus.read(t0).phase)
    }

    @Test fun anOwnLengthAndSubjectSurviveAReload() {
        val (kv, _, focus) = stores()
        focus.setPlan(t0, work = 40, rest = null, subject = "s1")
        val (_, _, again) = stores(kv)
        val s = again.read(t0)
        assertEquals(Triple(40, 8, "s1"), Triple(s.work, s.rest, s.subject))
    }

    @Test fun durationsInTheTotalsLineMinutesHoursAndMinutesWholeHours() {
        assertEquals(listOf("0 мин", "45 мин", "1 сағ 20 мин", "2 сағ", "6 сағ 20 мин"), listOf(0, 45, 80, 120, 380).map { StudyLogs.fmtDuration(it, Lang.KK) })
        assertEquals("1 ч 20 мин", StudyLogs.fmtDuration(80, Lang.RU))
    }

    @Test fun theLogCutsOldDaysAndCapsADay() {
        val today = "2026-12-02"
        var log = StudyLogs.applyPatch(emptyMap(), today, focusMin = 30, subject = "a")
        log = StudyLogs.applyPatch(log, today, cards = 3, focusMin = 2000, subject = "a")
        assertEquals(DayLog(3, 1440, mapOf("a" to 1440)), log.getValue(today))
        assertEquals(log, StudyLogs.applyPatch(log, "garbage", cards = 1))
        val raw = mapOf(today to DayLog(1, 0), "2026-01-01" to DayLog(5, 5), "2026-12-30" to DayLog(1, 1), "x" to DayLog(1, 1))
        assertEquals(setOf(today), StudyLogs.cleanLog(raw, today).keys)
        assertEquals(StudyLogs.todayTotals(log, today).focusMin, 1440)
        // 2026-12-02 is a Wednesday: the week is Monday 30 Nov to today
        val week = StudyLogs.applyPatch(StudyLogs.applyPatch(log, "2026-11-30", cards = 2), "2026-11-29", cards = 7)
        assertEquals(5, StudyLogs.weekTotals(week, today).cards)
    }
}
