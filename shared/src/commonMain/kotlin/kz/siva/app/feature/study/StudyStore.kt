package kz.siva.app.feature.study

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kz.siva.app.platform.nowMs

/**
 * Device storage of the study tools: notes, decks, spaced-repetition states, own subjects, the study log, the focus
 * timer and the retention choice. The web keeps all of this on the device too (IndexedDB "studenthub-study",
 * localStorage "studenthub.v1" decks, "studenthub.studylog.v1", "studenthub.focus.v1") and does not sync it to the
 * server; so does the app: JSON values in the multiplatform-settings store (SharedPreferences / NSUserDefaults),
 * every key prefixed "study.". Nothing here touches the shared Room database.
 *
 *   study.note.<id>     one note (Note, JSON)
 *   study.srs.<key>     one card's SrState (key = deck id + hash, Srs.cardKey)
 *   study.decks         [Deck]
 *   study.subjects      [SubjectMeta] (own subjects; timetable subjects need no record)
 *   study.log           {ymd: DayLog}
 *   study.focus         FocusState
 *   study.retention     0.85 | 0.9 | 0.95
 *
 * Writes are synchronous (the setting is on disk or in the OS cache when the call returns), so there is no write-ahead
 * copy and no merge of two writers: the app has one process. Anything unreadable on load is dropped, not guessed.
 */
class StudyStore(private val kv: Settings, private val clock: () -> Long = { nowMs() }) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

    private val _notes = MutableStateFlow(loadNotes())
    val notes: StateFlow<List<Note>> = _notes.asStateFlow()

    private val _decks = MutableStateFlow(loadDecks())
    val decks: StateFlow<List<Deck>> = _decks.asStateFlow()

    private val _srs = MutableStateFlow(loadSrs())
    val srs: StateFlow<Map<String, SrState>> = _srs.asStateFlow()

    private val _subjects = MutableStateFlow(loadSubjects())
    val customSubjects: StateFlow<List<SubjectMeta>> = _subjects.asStateFlow()

    private val _log = MutableStateFlow(loadLog())
    val log: StateFlow<Map<String, DayLog>> = _log.asStateFlow()

    private val _focus = MutableStateFlow(loadFocus())
    /** the stored focus state as written (FocusStore reads it against the clock) */
    val focus: StateFlow<FocusState> = _focus.asStateFlow()

    private val _retention = MutableStateFlow(loadRetention())
    val retention: StateFlow<Double> = _retention.asStateFlow()

    fun now(): Long = clock()

    /* ---------- reading ---------- */
    private fun <T> decode(key: String, read: (String) -> T): T? {
        val raw = kv.getStringOrNull(key) ?: return null
        return try { read(raw) } catch (e: Exception) { null }
    }

    private fun loadNotes(): List<Note> =
        kv.keys.filter { it.startsWith(NOTE) }.mapNotNull { k ->
            decode(k) { json.decodeFromString(Note.serializer(), it) }?.let { Notes.cleanNote(it) }
        }

    private fun loadDecks(): List<Deck> =
        decode(DECKS) { json.decodeFromString(ListSerializer(Deck.serializer()), it) }
            ?.filter { it.id.isNotEmpty() }
            ?.map { d -> d.copy(cards = d.cards.filter { it.q.isNotBlank() || it.a.isNotBlank() }) }
            ?: emptyList()

    private fun loadSrs(): Map<String, SrState> {
        val out = HashMap<String, SrState>()
        for (k in kv.keys) {
            if (!k.startsWith(SRS)) continue
            val st = decode(k) { json.decodeFromString(SrState.serializer(), it) }
            Srs.cleanState(st)?.let { out[k.removePrefix(SRS)] = it }
        }
        return out
    }

    private fun loadSubjects(): List<SubjectMeta> =
        (decode(SUBJECTS) { json.decodeFromString(ListSerializer(SubjectMeta.serializer()), it) } ?: emptyList())
            .filter { it.id.isNotEmpty() }
            .distinctBy { it.id }
            .map { it.copy(name = it.name.take(120)) }

    private fun loadLog(): Map<String, DayLog> {
        val raw = decode(LOG) { json.decodeFromString(MapSerializer(String.serializer(), DayLog.serializer()), it) } ?: return emptyMap()
        return StudyLogs.cleanLog(raw, Ymd.ofMillis(clock()))
    }

    private fun loadFocus(): FocusState =
        decode(FOCUS) { json.decodeFromString(FocusState.serializer(), it) } ?: Focus.IDLE

    private fun loadRetention(): Double {
        val v = kv.getDouble(RETENTION, Srs.DEFAULT_RETENTION)
        return if (Srs.RETENTIONS.contains(v)) v else Srs.DEFAULT_RETENTION
    }

    /* ---------- notes ---------- */
    /** false when the note could not be written (it stays in memory for this session) */
    fun saveNote(n: Note): Boolean {
        val clean = Notes.cleanNote(n) ?: return false
        _notes.value = _notes.value.filter { it.id != clean.id } + clean
        return try { kv.putString(NOTE + clean.id, json.encodeToString(Note.serializer(), clean)); true } catch (e: Exception) { false }
    }

    fun deleteNote(id: String) {
        _notes.value = _notes.value.filter { it.id != id }
        try { kv.remove(NOTE + id) } catch (e: Exception) { /* nothing to remove */ }
    }

    fun note(id: String): Note? = _notes.value.firstOrNull { it.id == id }

    /* ---------- decks ---------- */
    private fun writeDecks(list: List<Deck>) {
        _decks.value = list
        try { kv.putString(DECKS, json.encodeToString(ListSerializer(Deck.serializer()), list)) } catch (e: Exception) { /* memory only */ }
    }

    fun saveDeck(d: Deck) = writeDecks(_decks.value.filter { it.id != d.id } + d)

    /** replaces a deck in place (keeps its position in the list) */
    fun updateDeck(id: String, f: (Deck) -> Deck) {
        writeDecks(_decks.value.map { if (it.id == id) f(it) else it })
    }

    fun deleteDeck(id: String) = writeDecks(_decks.value.filter { it.id != id })

    /* ---------- spaced repetition ---------- */
    fun saveReview(key: String, st: SrState) {
        _srs.value = _srs.value + (key to st)
        try { kv.putString(SRS + key, json.encodeToString(SrState.serializer(), st)) } catch (e: Exception) { /* memory only */ }
    }

    fun setRetention(r: Double) {
        val v = if (Srs.RETENTIONS.contains(r)) r else Srs.DEFAULT_RETENTION
        _retention.value = v
        try { kv.putDouble(RETENTION, v) } catch (e: Exception) { /* memory only */ }
    }

    /* ---------- subjects ---------- */
    fun saveSubject(m: SubjectMeta): Boolean {
        _subjects.value = _subjects.value.filter { it.id != m.id } + m
        return try { kv.putString(SUBJECTS, json.encodeToString(ListSerializer(SubjectMeta.serializer()), _subjects.value)); true } catch (e: Exception) { false }
    }

    /* ---------- study log ---------- */
    /** add to one day and save; days older than KEEP_DAYS are dropped on the way */
    fun bump(day: String, cards: Int = 0, focusMin: Int = 0, subject: String = "", now: Long = clock()) {
        val patched = StudyLogs.applyPatch(_log.value, day, cards, focusMin, subject)
        if (patched === _log.value) return
        val next = StudyLogs.cleanLog(patched, Ymd.ofMillis(now))
        _log.value = next
        try { kv.putString(LOG, json.encodeToString(MapSerializer(String.serializer(), DayLog.serializer()), next)) } catch (e: Exception) { /* memory only */ }
    }

    /* ---------- focus ---------- */
    fun writeFocus(s: FocusState) {
        _focus.value = s
        try { kv.putString(FOCUS, json.encodeToString(FocusState.serializer(), s)) } catch (e: Exception) { /* memory only */ }
    }

    /** forget everything of the study tools on this device (the privacy erase) */
    fun clearAll() {
        for (k in kv.keys.toList()) if (k.startsWith(PREFIX)) kv.remove(k)
        _notes.value = emptyList(); _decks.value = emptyList(); _srs.value = emptyMap(); _subjects.value = emptyList()
        _log.value = emptyMap(); _focus.value = Focus.IDLE; _retention.value = Srs.DEFAULT_RETENTION
    }

    private companion object {
        const val PREFIX = "study."
        const val NOTE = "study.note."
        const val SRS = "study.srs."
        const val DECKS = "study.decks"
        const val SUBJECTS = "study.subjects"
        const val LOG = "study.log"
        const val FOCUS = "study.focus"
        const val RETENTION = "study.retention"
    }
}

/**
 * The focus timer on this device (lib/focus-store.ts): the Focus state machine over the stored state. A finished work
 * part is put into the study log exactly once: the new state is written first, then the minutes, so a crash in
 * between can lose a session but never counts one twice. The timer is never "running" in memory: leaving the screen,
 * the app going to the background or being killed changes nothing, the next look at `read(now)` is computed from
 * the stored start and end instants.
 */
class FocusStore(private val store: StudyStore) {
    /** the stored state against the clock */
    fun read(now: Long): FocusState = Focus.cleanState(store.focus.value, now)

    /** look at the timer at `now`: a work part that has ended is closed (state first, then its minutes into the log) */
    fun advance(now: Long): FocusState {
        val cur = read(now)
        val settled = Focus.settle(cur, now)
        if (settled.state == cur) {
            if (cur != store.focus.value) store.writeFocus(cur)
            return cur
        }
        store.writeFocus(settled.state)
        settled.credit?.let { store.bump(it.day, focusMin = it.minutes, subject = it.subject, now = now) }
        return settled.state
    }

    /** length / subject while idle */
    fun setPlan(now: Long, work: Int? = null, rest: Int? = null, subject: String? = null): FocusState {
        val cur = advance(now)
        val next = Focus.configure(cur, work, rest, subject)
        if (next != cur) store.writeFocus(next)
        return next
    }

    fun startSession(now: Long): FocusState {
        val cur = advance(now)
        val next = Focus.start(cur, now)
        if (next != cur) store.writeFocus(next)
        return next
    }

    /** «Тоқтату» (or leaving the rest): idle again; a running session below 90 % leaves no record */
    fun stopSession(now: Long): Stopped {
        val cur = read(now)
        val out = Focus.stop(cur, now)
        store.writeFocus(out.state)
        out.credit?.let { store.bump(it.day, focusMin = it.minutes, subject = it.subject, now = now) }
        return out
    }

    /** «Жаңа сессия» after done */
    fun dismiss(now: Long): FocusState {
        val next = Focus.toIdle(advance(now))
        store.writeFocus(next)
        return next
    }
}
