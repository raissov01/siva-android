package kz.siva.app.feature.study

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.plusDays

/** Almaty calendar days as 'YYYY-MM-DD' strings, the web's lib/calendar.ts Ymd helpers over AlmatyDate */
internal object Ymd {
    fun isYmd(s: String?): Boolean = AlmatyDate.isYmd(s)
    fun addDays(d: String, n: Int): String = LocalDate.parse(d).plusDays(n.toLong()).toString()
    fun daysBetween(a: String, b: String): Int = AlmatyDate.daysBetween(LocalDate.parse(a), LocalDate.parse(b)).toInt()
    /** 0 = Monday … 6 = Sunday */
    fun weekdayMon(d: String): Int = AlmatyDate.weekdayMon(LocalDate.parse(d))
    fun ofMillis(ms: Long): String = AlmatyDate.ymd(Instant.fromEpochMilliseconds(ms))
}

enum class Grade { AGAIN, HARD, GOOD, EASY }

/** a card's scheduling state (the web's SrState, FSRS shape `v: 2`); a card never reviewed has none */
@Serializable
data class SrState(
    val v: Int = 2,
    /** FSRS stability, days */
    val stability: Double,
    /** FSRS difficulty, 1 … 10 */
    val difficulty: Double,
    /** FSRS phase: 1 learning, 2 review, 3 relearning (New is never stored) */
    val phase: Int,
    /** reviews so far */
    val reps: Int,
    /** days until the next review (0 = again today) */
    val interval: Int,
    /** next review day */
    val due: String,
    /** times the card was forgotten */
    val lapses: Int,
    /** day of the last review */
    val last: String,
)

@Serializable
data class Card(val q: String, val a: String, val src: String? = null)

/** `subject`: the subject id a deck made from a note belongs to; older decks link by name */
@Serializable
data class Deck(val id: String, val name: String, val cards: List<Card> = emptyList(), val subject: String? = null)

/** `src`: the card's citation in its source file, shown on the back */
data class QueueCard(val key: String, val deckId: String, val q: String, val a: String, val isNew: Boolean, val src: String? = null)

object Srs {
    val RETENTIONS = listOf(0.85, 0.9, 0.95)
    const val DEFAULT_RETENTION = 0.9
    const val MAX_DAYS = 365
    const val NEW_PER_DAY = 20

    fun round2(n: Double): Double = Fsrs.roundTo(n, 2)

    fun cleanRetention(r: Double): Double = if (r.isNaN() || r.isInfinite()) DEFAULT_RETENTION else r.coerceIn(0.7, 0.97)

    /** a never-reviewed card is due; otherwise when its day has come */
    fun isDue(s: SrState?, today: String): Boolean = s == null || s.due <= today

    /** the intervals (days) each answer would give on `today`, for the button hints; again is always 0 */
    fun previewIntervals(s: SrState?, today: String, key: String = "", retention: Double = DEFAULT_RETENTION): Map<Grade, Int> =
        Fsrs.plan(s, today, key, retention).days

    /** the card's state after one answer on `today` */
    fun review(s: SrState?, grade: Grade, today: String, key: String = "", retention: Double = DEFAULT_RETENTION): SrState =
        Fsrs.plan(s, today, key, retention).next.getValue(grade)

    /** stable key of a card inside a deck (cards have no ids): the deck id and a hash of question and answer.
        Editing a card's text starts it over, which is what the student expects after rewriting it. */
    fun cardKey(deckId: String, q: String, a: String): String {
        var h = 0x811c9dc5L
        val s = q.trim() + "\u0001" + a.trim()
        for (ch in s) {
            h = h xor ch.code.toLong()
            h = (h * 0x01000193L) and 0xFFFFFFFFL
        }
        return "$deckId:${h.toString(36)}"
    }

    /** today's queue: cards already learnt that are due (the most overdue first), then new cards up to `newLimit`.
        Duplicate cards (same text in one deck) appear once. */
    fun dueQueue(decks: List<Deck>, states: Map<String, SrState>, today: String, newLimit: Int = NEW_PER_DAY): List<QueueCard> {
        val old = ArrayList<Pair<QueueCard, String>>()
        val fresh = ArrayList<QueueCard>()
        val seen = HashSet<String>()
        for (d in decks) {
            for (c in d.cards) {
                if (c.q.isBlank() || c.a.isBlank()) continue
                val key = cardKey(d.id, c.q, c.a)
                if (!seen.add(key)) continue
                val st = states[key]
                val src = c.src?.takeIf { it.isNotEmpty() }
                if (st == null) fresh.add(QueueCard(key, d.id, c.q, c.a, true, src))
                else if (st.due <= today) old.add(QueueCard(key, d.id, c.q, c.a, false, src) to st.due)
            }
        }
        val sortedOld = old.sortedBy { it.second }.map { it.first }
        return sortedOld + fresh.take(maxOf(0, newLimit))
    }

    /** a stored value -> a valid FSRS state, or null (a row of another version is neither read nor rewritten) */
    fun cleanState(raw: SrState?): SrState? {
        if (raw == null || raw.v != 2) return null
        if (!Ymd.isYmd(raw.due)) return null
        if (raw.stability.isNaN() || raw.stability.isInfinite() || raw.stability <= 0.0) return null
        if (raw.difficulty.isNaN() || raw.difficulty.isInfinite()) return null
        val phase = if (raw.phase == 1 || raw.phase == 3) raw.phase else 2
        return SrState(
            stability = minOf(raw.stability, 36500.0),
            difficulty = round2(raw.difficulty.coerceIn(1.0, 10.0)),
            phase = phase,
            reps = maxOf(0, raw.reps),
            interval = raw.interval.coerceIn(0, MAX_DAYS),
            due = raw.due,
            lapses = maxOf(0, raw.lapses),
            last = if (Ymd.isYmd(raw.last)) raw.last else raw.due,
        )
    }
}
