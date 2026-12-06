package kz.siva.app.feature.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.feature.study.Notes.NoteHit

/** the subjects the student sees: the timetable's, then the own ones («Пән қосу») */
internal fun subjectsOf(source: SubjectSource, store: StudyStore) =
    combine(source.timetable, store.customSubjects) { t, m -> Subjects.subjectsFrom(t, m) }

/** the result of «Пән қосу» */
sealed interface AddSubject {
    data class Added(val subject: Subject) : AddSubject
    /** a subject with this name exists: use it */
    data class Existing(val subject: Subject) : AddSubject
    data object Empty : AddSubject
}

private fun addSubjectTo(store: StudyStore, existing: List<Subject>, name: String): AddSubject {
    val (meta, dup) = Subjects.addCustom(name, existing, store.now())
    if (dup != null) return AddSubject.Existing(dup)
    if (meta == null) return AddSubject.Empty
    store.saveSubject(meta)
    return AddSubject.Added(Subject(meta.id, meta.name, true, emptyList()))
}

/* ---------- notes ---------- */

/** «Конспектілер»: the list, search, and making a note from a template */
class NotesViewModel(private val store: StudyStore, source: SubjectSource) : ViewModel() {
    val notes: StateFlow<List<Note>> = store.notes
    val subjects: StateFlow<List<Subject>> = subjectsOf(source, store).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun search(q: String): List<NoteHit> = Notes.searchNotes(store.notes.value, q)

    fun addSubject(name: String): AddSubject = addSubjectTo(store, subjects.value, name)

    /** a new note of this template for a subject, linked to the class running now; null when the subject is unknown */
    fun create(template: String, subjectId: String, lang: NoteLang, now: Long = store.now()): Note? {
        val s = subjects.value.firstOrNull { it.id == subjectId } ?: return null
        val at = Instant.fromEpochMilliseconds(now)
        val day = AlmatyDate.today(at)
        val classT = Subjects.classNow(s, AlmatyDate.weekdayMon(day), AlmatyDate.nowMinutes(at))
        val n = Notes.newNote(template, s.id, lang, now, day.toString(), classT)
        store.saveNote(n)
        return n
    }

    fun delete(id: String) = store.deleteNote(id)
}

/** one note being edited: every change is written to the device at once */
class NoteEditorViewModel(private val store: StudyStore, source: SubjectSource) : ViewModel() {
    private val _note = MutableStateFlow<Note?>(null)
    val note: StateFlow<Note?> = _note.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    /** the first look for the note's id has been made (so «not found» is not shown before it) */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val _saved = MutableStateFlow(true)
    /** false when the last write did not reach storage: the note stays in memory for this session */
    val saved: StateFlow<Boolean> = _saved.asStateFlow()
    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()
    val subjects: StateFlow<List<Subject>> = subjectsOf(source, store).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun load(id: String) {
        if (_note.value?.id == id) return
        _deleted.value = false
        _note.value = store.note(id)
        _loaded.value = true
        _saved.value = true
    }

    /** apply an edit, stamp `updated`, write */
    fun edit(f: (Note) -> Note) {
        val cur = _note.value ?: return
        val next = f(cur).copy(updated = store.now())
        if (next == cur.copy(updated = next.updated)) return
        _note.value = next
        _saved.value = store.saveNote(next)
    }

    fun retrySave() { _note.value?.let { _saved.value = store.saveNote(it) } }

    fun setTitle(v: String) = edit { it.copy(title = v.take(300)) }
    fun setSubject(id: String) = edit { it.copy(subject = id, classT = "") }
    fun setClass(t: String) = edit { it.copy(classT = t) }

    /** a blank date clears it; anything else must be 'YYYY-MM-DD'. Returns false when it was refused. */
    fun setDate(v: String): Boolean {
        val d = v.trim()
        if (d.isNotEmpty() && !Ymd.isYmd(d)) return false
        edit { it.copy(date = d) }
        return true
    }

    fun setText(blockId: String, text: String) = edit { NoteEdit.updateBlock(it, blockId) { b -> b.copy(text = text) } }
    fun setType(blockId: String, type: String) = edit { NoteEdit.setType(it, blockId, type) }
    fun toggleChecked(blockId: String) = edit { NoteEdit.updateBlock(it, blockId) { b -> b.copy(checked = !b.checked) } }
    fun toggleIndent(blockId: String) = edit { NoteEdit.updateBlock(it, blockId) { b -> b.copy(indent = !b.indent) } }
    fun move(blockId: String, dir: Int) = edit { NoteEdit.move(it, blockId, dir) }

    /** a new empty block at the end of a zone; returns its id */
    fun add(type: String, zone: String): String? {
        val cur = _note.value ?: return null
        val (n, b) = NoteEdit.add(cur, type, zone)
        edit { n }
        return b.id
    }

    /** removes a block; returns the id to put the cursor in (null = none) */
    fun remove(blockId: String): String? {
        val cur = _note.value ?: return null
        val focus = NoteEdit.focusAfterRemove(cur, blockId)
        edit { NoteEdit.remove(it, blockId) }
        return focus
    }

    /** Enter in a heading / list item; returns the id of the block to put the cursor in */
    fun enter(blockId: String): String? {
        val cur = _note.value ?: return null
        val (n, focus) = NoteEdit.enter(cur, blockId)
        edit { n }
        return focus
    }

    fun addSubject(name: String): AddSubject = addSubjectTo(store, subjects.value, name)

    fun delete() {
        val id = _note.value?.id ?: return
        store.deleteNote(id)
        _note.value = null
        _deleted.value = true
    }
}

/* ---------- cards ---------- */

class CardsViewModel(private val store: StudyStore, source: SubjectSource) : ViewModel() {
    val decks: StateFlow<List<Deck>> = store.decks
    val subjects: StateFlow<List<Subject>> = subjectsOf(source, store).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _session = MutableStateFlow<StudySession?>(null)
    val session: StateFlow<StudySession?> = _session.asStateFlow()

    /** «Жиын құру»: the name falls back to «Жаңа жиын»; a text with no «term — definition» line gives an empty deck */
    fun createDeck(name: String, text: String, fallbackName: String, now: Long = store.now()): Deck {
        val cards = Decks.cardsFromText(text)
        val deck = Deck(Decks.newDeckId(now), name.trim().ifEmpty { fallbackName }, cards)
        store.saveDeck(deck)
        return deck
    }

    /** «Қосу»: both sides are required; returns false when one is blank */
    fun addCard(deckId: String, q: String, a: String): Boolean {
        val cq = q.trim()
        val ca = a.trim()
        if (cq.isEmpty() || ca.isEmpty()) return false
        store.updateDeck(deckId) { it.copy(cards = it.cards + Card(cq, ca)) }
        return true
    }

    fun deleteCard(deckId: String, index: Int) {
        store.updateDeck(deckId) { d -> d.copy(cards = d.cards.filterIndexed { i, _ -> i != index }) }
    }

    fun deleteDeck(id: String) {
        store.deleteDeck(id)
        if (_session.value?.deckId == id) _session.value = null
    }

    fun startStudy(deckId: String, mode: String, shuffle: (List<Card>) -> List<Card> = { it.shuffled() }) {
        val d = store.decks.value.firstOrNull { it.id == deckId } ?: return
        _session.value = StudySession.start(d, mode, shuffle)
    }

    fun flip() = _session.update { it?.flip() }
    fun grade(ok: Boolean) = _session.update { it?.grade(ok) }
    fun endStudy() { _session.value = null }
}

/* ---------- review ---------- */

data class ReviewUi(
    /** the queue has been built */
    val started: Boolean = false,
    /** the subject the pass is limited to (null = all decks) */
    val subject: Subject? = null,
    val queue: List<QueueCard> = emptyList(),
    val flipped: Boolean = false,
    /** answers given in this pass */
    val done: Int = 0,
)

/** «Қайталау»: today's spaced-repetition pass over the student's decks, or one subject's */
class ReviewViewModel(private val store: StudyStore, source: SubjectSource) : ViewModel() {
    val subjects: StateFlow<List<Subject>> = subjectsOf(source, store).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val retention: StateFlow<Double> = store.retention

    private val _ui = MutableStateFlow(ReviewUi())
    val ui: StateFlow<ReviewUi> = _ui.asStateFlow()

    private fun today(now: Long = store.now()) = Ymd.ofMillis(now)

    private fun decksFor(subject: Subject?): List<Deck> =
        if (subject == null) store.decks.value else store.decks.value.filter { Subjects.belongs(subject, it) }

    /** how many cards are due today in these decks (for the badge) */
    fun dueCount(subject: Subject? = null, now: Long = store.now()): Int =
        Srs.dueQueue(decksFor(subject), store.srs.value, today(now)).size

    /** build the queue (fixed when the pass starts; «Қайта» puts a card back at the end once more) */
    fun start(subject: Subject? = null, now: Long = store.now()) {
        val cur = _ui.value
        if (cur.started && cur.subject?.id == subject?.id && cur.done > 0) return
        _ui.value = ReviewUi(true, subject, Srs.dueQueue(decksFor(subject), store.srs.value, today(now)))
    }

    fun flip() = _ui.update { it.copy(flipped = !it.flipped) }

    /** the days each answer would give for the first card in the queue (again is 0) */
    fun preview(now: Long = store.now()): Map<Grade, Int>? {
        val c = _ui.value.queue.firstOrNull() ?: return null
        return Srs.previewIntervals(store.srs.value[c.key], today(now), c.key, store.retention.value)
    }

    fun answer(g: Grade, now: Long = store.now()) {
        val cur = _ui.value
        val c = cur.queue.firstOrNull() ?: return
        val day = today(now)
        val st = Srs.review(store.srs.value[c.key], g, day, c.key, store.retention.value)
        store.saveReview(c.key, st)
        // «Оқу белсенділігі»: a graded card is one unit of today's activity
        store.bump(day, cards = 1, now = now)
        val rest = cur.queue.drop(1)
        val queue = if (g == Grade.AGAIN && rest.none { it.key == c.key }) rest + c else rest
        _ui.value = cur.copy(queue = queue, flipped = false, done = cur.done + 1)
    }

    fun setRetention(r: Double) = store.setRetention(r)
}

/* ---------- focus ---------- */

/** what the screen shows: the stored state at the last look, that look's instant, and the note after a stop */
data class FocusUi(
    val state: FocusState = Focus.IDLE,
    val now: Long = 0,
    /** the result of the last «Тоқтату»: null = nothing to say */
    val stopped: Stopped? = null,
    val today: Totals = Totals(0, 0, 0),
    val week: Totals = Totals(0, 0, 0),
)

/** «Фокус»: the timer. It holds no running counter: `tick(now)` re-reads the stored start/end instants, so the time
    survives leaving the screen, the app going to the background and the process being killed. */
class FocusViewModel(private val store: StudyStore, source: SubjectSource) : ViewModel() {
    private val focus = FocusStore(store)
    val subjects: StateFlow<List<Subject>> = subjectsOf(source, store).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _ui = MutableStateFlow(snapshot(store.now(), null))
    val ui: StateFlow<FocusUi> = _ui.asStateFlow()

    private fun snapshot(now: Long, stopped: Stopped?): FocusUi {
        val state = focus.advance(now)
        val day = Ymd.ofMillis(now)
        val log = store.log.value
        return FocusUi(state, now, stopped, StudyLogs.todayTotals(log, day), StudyLogs.weekTotals(log, day))
    }

    /** look at the clock: closes a work part that has ended and redraws */
    fun tick(now: Long = store.now()) { _ui.value = snapshot(now, _ui.value.stopped.takeIf { _ui.value.state.phase == Phase.IDLE }) }

    fun pickPreset(p: Preset, now: Long = store.now()) { focus.setPlan(now, work = p.work, rest = p.rest); tick(now) }

    /** the own length typed in the box: applied only while it is valid (5–120); the rest follows a fifth of it */
    fun setOwnWork(minutes: Int, now: Long = store.now()): Boolean {
        if (!Focus.validWork(minutes)) return false
        focus.setPlan(now, work = minutes, rest = Focus.restFor(minutes))
        tick(now)
        return true
    }

    fun setSubject(id: String, now: Long = store.now()) { focus.setPlan(now, subject = id); tick(now) }

    fun start(now: Long = store.now()) { focus.startSession(now); _ui.value = snapshot(now, null) }

    fun stop(now: Long = store.now()) { val r = focus.stopSession(now); _ui.value = snapshot(now, r) }

    /** «Жаңа сессия» after done */
    fun again(now: Long = store.now()) { focus.dismiss(now); _ui.value = snapshot(now, null) }
}
