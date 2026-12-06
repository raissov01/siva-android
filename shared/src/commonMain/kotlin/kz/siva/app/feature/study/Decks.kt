package kz.siva.app.feature.study

/** Flashcard decks: «Дәріс мәтінінен жасау» and the «Оқу» / «Емтихан режимі» session of the site (lib/domain.ts, ai.tsx). */
object Decks {
    private val LEAD = Regex("^[-•*\\d.)\\s]+")
    private val PAIR = Regex("^(.{2,80}?)\\s*(?:—|–|-|:|\\|)\\s+(.{3,})$")

    /** lines like «Термин — анықтама» or «Термин: анықтама» become cards */
    fun cardsFromText(text: String): List<Card> {
        val out = ArrayList<Card>()
        for (line in text.split(Regex("\n+"))) {
            val l = LEAD.replace(line.trim(), "")
            val m = PAIR.find(l) ?: continue
            out.add(Card(m.groupValues[1].trim(), m.groupValues[2].trim()))
        }
        return out
    }

    fun newDeckId(now: Long): String = "dk$now"
}

/** one «Оқу» (learn) or «Емтихан режимі» (exam) pass over a deck: not scheduled, a wrong card comes back at the end */
data class StudySession(
    val deckId: String,
    val mode: String,
    val queue: List<Card>,
    val total: Int,
    val firstOk: Int = 0,
    val wrong: List<String> = emptyList(),
    val flipped: Boolean = false,
) {
    val finished: Boolean get() = queue.isEmpty()
    val percent: Int get() = if (total > 0) jsRound(100.0 * firstOk / total).toInt() else 0

    fun flip(): StudySession = copy(flipped = !flipped)

    /** «Білемін» (ok) drops the card; «Қайталау керек» puts it at the end and remembers it was missed */
    fun grade(ok: Boolean): StudySession {
        val c = queue.firstOrNull() ?: return this
        val rest = queue.drop(1)
        var first = firstOk
        val miss = wrong.toMutableList()
        var q = rest
        if (ok) {
            if (!miss.contains(c.q)) first++
        } else {
            if (!miss.contains(c.q)) miss.add(c.q)
            q = rest + c
        }
        return copy(queue = q, firstOk = first, wrong = miss, flipped = false)
    }

    companion object {
        const val LEARN = "learn"
        const val EXAM = "exam"

        /** exam mode shuffles; `shuffle` is injectable for tests */
        fun start(deck: Deck, mode: String, shuffle: (List<Card>) -> List<Card> = { it.shuffled() }): StudySession {
            val cards = if (mode == EXAM) shuffle(deck.cards) else deck.cards
            return StudySession(deck.id, mode, cards, cards.size)
        }
    }
}
