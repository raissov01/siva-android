package kz.siva.app.feature.study

import kotlinx.serialization.Serializable
import kz.siva.app.core.Lang

/*
 * «Фокус»: the state machine of the focus timer. Port of frontend/src/lib/focus.ts. Pure: every function takes `now`
 * (ms), nothing reads the clock, a timer or storage, so the unit tests drive it with fixed instants.
 * The timer never counts. A session is {startedAt, endsAt}, absolute instants: what is left is `endsAt - now`, so
 * leaving the screen, locking the phone or killing the app shows the right time the moment it is looked at again.
 * idle -> running (work) -> break (rest) -> done; stopping a running session returns to idle.
 * A session counts for the study log only when at least COUNT_RATIO of the work part has passed; a shorter one is
 * simply not recorded. No points, no penalty. Persistence and the log write: StudyStore / FocusStore.
 */
object Phase {
    const val IDLE = "idle"
    const val RUNNING = "running"
    const val BREAK = "break"
    const val DONE = "done"
}

@Serializable
data class FocusState(
    val phase: String = Phase.IDLE,
    /** minutes of the work and rest parts */
    val work: Int = 25,
    val rest: Int = 5,
    /** subject id, '' = none */
    val subject: String = "",
    /** when the work part started (0 while idle) */
    val startedAt: Long = 0,
    /** when the current phase ends (running: the work part, break: the rest) */
    val endsAt: Long = 0,
    /** minutes put into the log for this session (set when the work part is over) */
    val credited: Int = 0,
)

data class Credit(val day: String, val minutes: Int, val subject: String)
data class Settled(val state: FocusState, val credit: Credit?)
data class Finish(val counted: Boolean, val minutes: Int, val elapsedMin: Int)
data class Stopped(val state: FocusState, val credit: Credit?, val counted: Boolean, val minutes: Int)
data class Preset(val work: Int, val rest: Int)

object Focus {
    const val MIN_MS = 60_000L
    /** ready-made lengths: work and rest, minutes */
    val PRESETS = listOf(Preset(25, 5), Preset(50, 10))
    const val CUSTOM_MIN = 5
    const val CUSTOM_MAX = 120
    const val MAX_REST = 30
    /** the share of the work part that has to pass for the session to count */
    const val COUNT_RATIO = 0.9
    /** a session whose end is older than this is dropped on load, not credited */
    const val STALE_MS = 24 * 3600_000L

    val IDLE = FocusState()

    /** a rest that goes with an own length: a fifth of the work, 1–30 minutes (25 -> 5, 50 -> 10) */
    fun restFor(work: Int): Int = jsRound(work / 5.0).toInt().coerceIn(1, MAX_REST)
    fun validWork(n: Int): Boolean = n in CUSTOM_MIN..CUSTOM_MAX
    fun validRest(n: Int): Boolean = n in 0..MAX_REST

    /** the idle state that keeps the chosen length and subject */
    fun toIdle(s: FocusState): FocusState = IDLE.copy(work = s.work, rest = s.rest, subject = s.subject)

    /** idle with another length (an invalid one is ignored) or subject */
    fun configure(s: FocusState, work: Int? = null, rest: Int? = null, subject: String? = null): FocusState {
        if (s.phase != Phase.IDLE) return s
        val w = if (work != null && validWork(work)) work else s.work
        val r = when {
            rest != null && validRest(rest) -> rest
            work != null && validWork(work) -> restFor(w)
            else -> s.rest
        }
        val subj = if (subject != null && subject.length <= 64) subject else s.subject
        return s.copy(work = w, rest = r, subject = subj)
    }

    fun start(s: FocusState, now: Long): FocusState {
        if (s.phase == Phase.RUNNING || s.phase == Phase.BREAK) return s
        return s.copy(phase = Phase.RUNNING, startedAt = now, endsAt = now + s.work * MIN_MS, credited = 0)
    }

    /** time passes: a work part that has ended turns into the rest (or done) and yields its credit once; a rest that
        has ended turns into done. Called on every look at the state, so a state older than any interval is caught up at once. */
    fun settle(s: FocusState, now: Long): Settled {
        var state = s
        var credit: Credit? = null
        if (state.phase == Phase.RUNNING && now >= state.endsAt) {
            credit = Credit(Ymd.ofMillis(state.endsAt), state.work, state.subject)
            state = if (state.rest > 0) state.copy(phase = Phase.BREAK, endsAt = state.endsAt + state.rest * MIN_MS, credited = state.work)
            else state.copy(phase = Phase.DONE, credited = state.work)
        }
        if (state.phase == Phase.BREAK && now >= state.endsAt) state = state.copy(phase = Phase.DONE)
        return Settled(state, credit)
    }

    /** what a session stopped at `now` is worth: counted when COUNT_RATIO of the work part has passed */
    fun finish(s: FocusState, now: Long): Finish {
        if (s.phase != Phase.RUNNING) return Finish(false, 0, 0)
        val total = s.work * MIN_MS
        val elapsed = (minOf(now, s.endsAt) - s.startedAt).coerceIn(0L, total)
        val counted = elapsed >= COUNT_RATIO * total
        val elapsedMin = (elapsed / MIN_MS).toInt()
        return Finish(counted, if (counted) minOf(s.work, elapsedMin) else 0, elapsedMin)
    }

    /** «Тоқтату» (or leaving the rest): back to idle. A running session below COUNT_RATIO is dropped without a record. */
    fun stop(s: FocusState, now: Long): Stopped {
        val caught = settle(s, now)
        val credit = caught.credit
        if (credit != null) return Stopped(toIdle(caught.state), credit, true, credit.minutes)
        if (caught.state.phase != Phase.RUNNING) {
            return Stopped(toIdle(caught.state), null, caught.state.credited > 0, caught.state.credited)
        }
        val f = finish(caught.state, now)
        return Stopped(
            toIdle(caught.state),
            if (f.counted) Credit(Ymd.ofMillis(now), f.minutes, caught.state.subject) else null,
            f.counted,
            f.minutes,
        )
    }

    /** milliseconds left in the current phase; a clock set back cannot show more than the phase is long */
    fun remainingMs(s: FocusState, now: Long): Long {
        if (s.phase != Phase.RUNNING && s.phase != Phase.BREAK) return 0
        val len = (if (s.phase == Phase.RUNNING) s.work else s.rest) * MIN_MS
        return (s.endsAt - now).coerceIn(0L, len)
    }

    /** 0..1 of the current phase that has passed */
    fun progress(s: FocusState, now: Long): Double {
        if (s.phase != Phase.RUNNING && s.phase != Phase.BREAK) return if (s.phase == Phase.DONE) 1.0 else 0.0
        val len = (if (s.phase == Phase.RUNNING) s.work else s.rest) * MIN_MS
        return if (len > 0) 1.0 - remainingMs(s, now).toDouble() / len else 1.0
    }

    /** has the 90 % line been passed (the note under a running timer switches from «will not count» to «will count») */
    fun countsNow(s: FocusState, now: Long): Boolean = finish(s, now).counted

    /** 'MM:SS' of the time left, rounded up to the second (a fresh 25-minute session reads 25:00, not 24:59) */
    fun clock(ms: Long): String {
        val sec = (maxOf(ms, 0L) + 999L) / 1000L
        return (sec / 60).toString().padStart(2, '0') + ":" + (sec % 60).toString().padStart(2, '0')
    }

    /** a stored value -> a state that is consistent with the clock; anything unusable is idle (the chosen length is kept
        when it is readable). The end instants are recomputed from startedAt, never trusted. */
    fun cleanState(raw: FocusState?, now: Long): FocusState {
        if (raw == null) return IDLE
        val work = if (validWork(raw.work)) raw.work else IDLE.work
        val rest = if (validRest(raw.rest)) raw.rest else if (validWork(raw.work)) restFor(work) else IDLE.rest
        val subject = if (raw.subject.length <= 64) raw.subject else ""
        val idle = IDLE.copy(work = work, rest = rest, subject = subject)
        val phase = raw.phase
        if (phase != Phase.RUNNING && phase != Phase.BREAK && phase != Phase.DONE) return idle
        val startedAt = raw.startedAt
        if (startedAt <= 0 || startedAt > now + 24 * 3600_000L) return idle
        val workEnd = startedAt + work * MIN_MS
        val restEnd = workEnd + rest * MIN_MS
        val credited = if (raw.credited in 0..work) raw.credited else 0
        if (phase == Phase.RUNNING) {
            if (now - workEnd > STALE_MS) return idle
            return FocusState(phase, work, rest, subject, startedAt, workEnd, 0)
        }
        if (now - restEnd > STALE_MS) return idle
        return FocusState(phase, work, rest, subject, startedAt, restEnd, credited)
    }
}

/* ---------- «Оқу журналы»: what the student did on this device, per Almaty day ---------- */

@Serializable
data class DayLog(val cards: Int = 0, val focusMin: Int = 0, val bySubject: Map<String, Int> = emptyMap())

data class Totals(val cards: Int, val focusMin: Int, val days: Int)

object StudyLogs {
    const val KEEP_DAYS = 120
    private const val MAX_CARDS = 100_000
    private const val MAX_FOCUS_MIN = 1440
    private const val MAX_SUBJECTS = 40

    private fun count(v: Int, max: Int) = if (v > 0) minOf(v, max) else 0

    private fun cleanDay(raw: DayLog): DayLog? {
        val by = LinkedHashMap<String, Int>()
        for ((id, v) in raw.bySubject) {
            val n = count(v, MAX_FOCUS_MIN)
            if (n > 0 && id.isNotEmpty() && id.length <= 64 && by.size < MAX_SUBJECTS) by[id] = n
        }
        val day = DayLog(count(raw.cards, MAX_CARDS), count(raw.focusMin, MAX_FOCUS_MIN), by)
        return if (day.cards > 0 || day.focusMin > 0) day else null
    }

    /** a stored log -> a clean one: bad days dropped, days older than KEEP_DAYS (and further ahead than tomorrow) cut */
    fun cleanLog(raw: Map<String, DayLog>, today: String): Map<String, DayLog> {
        val out = LinkedHashMap<String, DayLog>()
        for ((ymd, v) in raw) {
            if (!Ymd.isYmd(ymd)) continue
            val age = Ymd.daysBetween(ymd, today)
            if (age >= KEEP_DAYS || age < -1) continue
            cleanDay(v)?.let { out[ymd] = it }
        }
        return out
    }

    /** apply a patch to one day of a log (a copy); an unusable patch or day changes nothing */
    fun applyPatch(log: Map<String, DayLog>, day: String, cards: Int = 0, focusMin: Int = 0, subject: String = ""): Map<String, DayLog> {
        if (!Ymd.isYmd(day)) return log
        val c = count(cards, MAX_CARDS)
        val f = count(focusMin, MAX_FOCUS_MIN)
        if (c == 0 && f == 0) return log
        val prev = log[day] ?: DayLog()
        val by = LinkedHashMap(prev.bySubject)
        if (f > 0 && subject.isNotEmpty() && subject.length <= 64 && (by.containsKey(subject) || by.size < MAX_SUBJECTS)) {
            by[subject] = minOf((by[subject] ?: 0) + f, MAX_FOCUS_MIN)
        }
        val next = LinkedHashMap(log)
        next[day] = DayLog(minOf(prev.cards + c, MAX_CARDS), minOf(prev.focusMin + f, MAX_FOCUS_MIN), by)
        return next
    }

    private fun sum(rows: List<DayLog>) = Totals(rows.sumOf { it.cards }, rows.sumOf { it.focusMin }, rows.count { it.cards > 0 || it.focusMin > 0 })

    /** the last n days ending today, oldest first (days without a record are zeros) */
    fun lastDays(log: Map<String, DayLog>, n: Int, today: String): List<DayLog> =
        (n - 1 downTo 0).map { i -> log[Ymd.addDays(today, -i)] ?: DayLog() }

    fun todayTotals(log: Map<String, DayLog>, today: String): Totals = sum(lastDays(log, 1, today))

    /** this week (Monday to today) */
    fun weekTotals(log: Map<String, DayLog>, today: String): Totals = sum(lastDays(log, Ymd.weekdayMon(today) + 1, today))

    /** 80 -> «1 сағ 20 мин»; 45 -> «45 мин»; 120 -> «2 сағ» */
    fun fmtDuration(min: Int, lang: Lang): String {
        val h = min / 60
        val m = min % 60
        val hUnit = lang.t("сағ", "ч", "h")
        val mUnit = lang.t("мин", "мин", "min")
        if (h == 0) return "$m $mUnit"
        return if (m > 0) "$h $hUnit $m $mUnit" else "$h $hUnit"
    }
}
