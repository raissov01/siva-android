package kz.siva.app.feature.study

import com.russhwolf.settings.MapSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class StudyStoreAndViewModelsTest {
    private val t0 = Instant.parse("2026-12-02T05:00:00Z").toEpochMilliseconds()
    private val source = MutableStateFlow(
        listOf(TimetableRow("Физика", "09:00", "10:00", "101", "Лекция", 2)),
    )

    @BeforeTest fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { Dispatchers.resetMain() }

    private fun store(kv: MapSettings = MapSettings(), now: () -> Long = { t0 }) = StudyStore(kv, now)
    private fun src(): SubjectSource = object : SubjectSource { override val timetable = source }

    /* ---------- store round trip ---------- */

    @Test fun everythingWrittenIsReadBackByANewStoreOnTheSameSettings() {
        val kv = MapSettings()
        val a = store(kv)
        val note = Note("n1", "s1", Template.LECTURE, "Тақырып", listOf(Notes.block(BlockType.P, "мәтін")), "2026-12-02", "09:00", t0, t0)
        assertTrue(a.saveNote(note))
        a.saveDeck(Deck("d1", "Жиын", listOf(Card("q", "a", "src")), "s1"))
        val st = Srs.review(null, Grade.GOOD, "2026-12-02", "d1:k")
        a.saveReview("d1:k", st)
        a.setRetention(0.95)
        a.bump("2026-12-02", cards = 2, focusMin = 25, subject = "s1", now = t0)
        assertTrue(a.saveSubject(SubjectMeta("c1", "Философия")))

        val b = store(kv)
        assertEquals(listOf(note), b.notes.value)
        assertEquals(listOf(Deck("d1", "Жиын", listOf(Card("q", "a", "src")), "s1")), b.decks.value)
        assertEquals(st, b.srs.value["d1:k"])
        assertEquals(0.95, b.retention.value)
        assertEquals(DayLog(2, 25, mapOf("s1" to 25)), b.log.value["2026-12-02"])
        assertEquals(listOf("c1"), b.customSubjects.value.map { it.id })
    }

    @Test fun deletingRemovesFromTheStoreAndFromStorage() {
        val kv = MapSettings()
        val a = store(kv)
        a.saveNote(Note("n1", "s1", Template.LECTURE, "x", emptyList(), "", "", t0, t0))
        a.saveDeck(Deck("d1", "D"))
        a.deleteNote("n1")
        a.deleteDeck("d1")
        assertTrue(a.notes.value.isEmpty() && a.decks.value.isEmpty())
        val b = store(kv)
        assertTrue(b.notes.value.isEmpty() && b.decks.value.isEmpty())
        assertNull(b.note("n1"))
    }

    @Test fun brokenOrForeignRowsAreSkippedNotThrown() {
        val kv = MapSettings()
        kv.putString("study.decks", "{oops")
        kv.putString("study.note.bad", "not json")
        kv.putString("study.srs.d:k", """{"v":3,"stability":1.0}""")
        kv.putString("study.retention", "0.5")
        val s = store(kv)
        assertTrue(s.decks.value.isEmpty())
        assertTrue(s.notes.value.isEmpty())
        assertTrue(s.srs.value.isEmpty())
        assertEquals(Srs.DEFAULT_RETENTION, s.retention.value)
    }

    @Test fun clearAllWipesTheStudyKeysOnly() {
        val kv = MapSettings()
        kv.putString("other.key", "keep")
        val s = store(kv)
        s.saveDeck(Deck("d1", "D"))
        s.clearAll()
        assertTrue(s.decks.value.isEmpty())
        assertEquals("keep", kv.getStringOrNull("other.key"))
        assertTrue(kv.keys.none { it.startsWith("study.") })
    }

    /* ---------- notes ---------- */

    @Test fun notesViewModelCreatesLinkedToTheClassRunningNowAndDeletes() {
        val s = store()
        val vm = NotesViewModel(s, src())
        val phys = vm.subjects.value.single()
        assertEquals("Физика", phys.name)
        // 2026-12-02 is a Wednesday (index 2) and 10:00 Almaty is the lecture hour
        val n = assertNotNull(vm.create(Template.LECTURE, phys.id, NoteLang.KK, t0))
        assertEquals("09:00", n.classT)
        assertEquals("2026-12-02", n.date)
        assertEquals(1, vm.notes.value.size)
        assertNull(vm.create(Template.LECTURE, "nope", NoteLang.KK, t0))
        assertEquals(1, vm.search("").size)
        vm.delete(n.id)
        assertTrue(vm.notes.value.isEmpty())
    }

    @Test fun addingASubjectRejectsEmptyAndReportsDuplicates() {
        val vm = NotesViewModel(store(), src())
        assertEquals(AddSubject.Empty, vm.addSubject("   "))
        assertTrue(vm.addSubject("Философия") is AddSubject.Added)
        assertTrue(vm.addSubject(" философия ") is AddSubject.Existing)
        assertTrue(vm.addSubject("ФИЗИКА") is AddSubject.Existing)
        assertEquals(listOf("Физика", "Философия"), vm.subjects.value.map { it.name })
    }

    @Test fun theEditorSavesEveryChangeAndReportsAFailedSave() {
        val s = store()
        val list = NotesViewModel(s, src())
        val phys = list.subjects.value.single()
        val n = list.create(Template.LECTURE, phys.id, NoteLang.RU, t0)!!
        val vm = NoteEditorViewModel(s, src())
        vm.load(n.id)
        assertTrue(vm.loaded.value)
        vm.setTitle("Механика")
        assertEquals("Механика", s.note(n.id)?.title)
        val first = vm.note.value!!.blocks.first()
        vm.setText(first.id, "жаңа мәтін")
        assertEquals("жаңа мәтін", s.note(n.id)!!.blocks.first().text)
        assertFalse(vm.setDate("2026-02-30"))
        assertTrue(vm.setDate("2026-12-03"))
        assertEquals("2026-12-03", s.note(n.id)?.date)
        vm.delete()
        assertTrue(vm.deleted.value)
        assertNull(s.note(n.id))
        // an unknown id loads nothing
        val other = NoteEditorViewModel(s, src())
        other.load("missing")
        assertNull(other.note.value)
    }

    /* ---------- cards ---------- */

    @Test fun cardsViewModelMakesADeckFromTextAddsDeletesAndValidates() {
        val s = store()
        val vm = CardsViewModel(s, src())
        val d = vm.createDeck("", "Медиана — орта мән\nМода: жиі мән\nбос жол", "Жаңа жиын", t0)
        assertEquals("Жаңа жиын", d.name)
        assertEquals(listOf(Card("Медиана", "орта мән"), Card("Мода", "жиі мән")), d.cards)
        assertEquals(1, vm.decks.value.size)
        assertFalse(vm.addCard(d.id, " ", "a"))
        assertFalse(vm.addCard(d.id, "q", ""))
        assertTrue(vm.addCard(d.id, " q ", " a "))
        assertEquals(Card("q", "a"), vm.decks.value.single().cards.last())
        vm.deleteCard(d.id, 0)
        assertEquals(2, vm.decks.value.single().cards.size)
        vm.deleteDeck(d.id)
        assertTrue(vm.decks.value.isEmpty())
    }

    @Test fun aLearnPassRepeatsMissedCardsAndScoresOnlyFirstTryAnswers() {
        val vm = CardsViewModel(store(), src())
        val d = vm.createDeck("D", "aa — one1\nbb — two2\ncc — thr3", "x", t0)
        vm.startStudy(d.id, StudySession.LEARN)
        assertEquals(3, vm.session.value?.total)
        vm.flip(); assertTrue(vm.session.value!!.flipped)
        vm.grade(false) // a missed: goes to the end
        assertEquals(listOf("bb", "cc", "aa"), vm.session.value!!.queue.map { it.q })
        vm.grade(true); vm.grade(true); vm.grade(true) // b, c, then a again (not first try)
        val done = vm.session.value!!
        assertTrue(done.finished)
        assertEquals(2, done.firstOk)
        assertEquals(67, done.percent)
        assertEquals(listOf("aa"), done.wrong)
        vm.endStudy()
        assertNull(vm.session.value)
    }

    @Test fun examModeShufflesWithTheGivenShuffleAndDeletingTheDeckEndsItsPass() {
        val vm = CardsViewModel(store(), src())
        val d = vm.createDeck("D", "aa — one1\nbb — two2", "x", t0)
        vm.startStudy(d.id, StudySession.EXAM) { it.reversed() }
        assertEquals(listOf("bb", "aa"), vm.session.value!!.queue.map { it.q })
        vm.deleteDeck(d.id)
        assertNull(vm.session.value)
        vm.startStudy("missing", StudySession.LEARN)
        assertNull(vm.session.value)
    }

    /* ---------- review ---------- */

    @Test fun reviewQueueAnswersScheduleAndLogTheActivity() {
        val s = store()
        val cards = CardsViewModel(s, src())
        val d = cards.createDeck("D", "aa — one1\nbb — two2", "x", t0)
        val vm = ReviewViewModel(s, src())
        assertEquals(2, vm.dueCount(now = t0))
        vm.start(now = t0)
        assertEquals(2, vm.ui.value.queue.size)
        val key = vm.ui.value.queue.first().key
        val p = vm.preview(t0)!!
        assertEquals(0, p.getValue(Grade.AGAIN))
        vm.answer(Grade.GOOD, t0)
        assertEquals(1, vm.ui.value.queue.size)
        val saved = s.srs.value.getValue(key)
        assertEquals(p.getValue(Grade.GOOD), saved.interval)
        assertEquals(1, s.log.value.getValue("2026-12-02").cards)
        // «Қайта»: stays due today and comes back at the end of this pass
        vm.answer(Grade.AGAIN, t0)
        assertEquals(1, vm.ui.value.queue.size)
        assertEquals(2, vm.ui.value.done)
        assertEquals(1, vm.dueCount(now = t0))
        assertNotNull(d)
    }

    @Test fun theRetentionChoiceIsStoredAndMovesTheIntervals() {
        val s = store()
        val vm = ReviewViewModel(s, src())
        CardsViewModel(s, src()).createDeck("D", "aa — one1", "x", t0)
        vm.start(now = t0)
        val at90 = vm.preview(t0)!!
        vm.setRetention(0.85)
        assertEquals(0.85, vm.retention.value)
        val at85 = vm.preview(t0)!!
        assertTrue(at85.getValue(Grade.EASY) >= at90.getValue(Grade.EASY))
        vm.setRetention(0.12) // not one of the three paces: back to the default
        assertEquals(Srs.DEFAULT_RETENTION, vm.retention.value)
    }

    /* ---------- focus ---------- */

    @Test fun focusViewModelStartsStopsAndRemembersTheChoiceTheTimerFollowsTheClock() {
        var now = t0
        val s = store { now }
        val vm = FocusViewModel(s, src())
        vm.pickPreset(Focus.PRESETS[1], now)
        assertEquals(50 to 10, vm.ui.value.state.work to vm.ui.value.state.rest)
        assertTrue(vm.setOwnWork(40, now))
        assertFalse(vm.setOwnWork(3, now))
        assertEquals(40, vm.ui.value.state.work)
        vm.setSubject("s1", now)
        vm.start(now)
        assertEquals(Phase.RUNNING, vm.ui.value.state.phase)
        now = t0 + 10 * Focus.MIN_MS
        vm.tick(now)
        assertEquals(30 * Focus.MIN_MS, Focus.remainingMs(vm.ui.value.state, now))
        // «left the screen»: a new ViewModel on the same settings sees the same end
        val vm2 = FocusViewModel(s, src())
        vm2.tick(now)
        assertEquals(vm.ui.value.state.endsAt, vm2.ui.value.state.endsAt)
        // stopped too early: not counted
        vm.stop(now)
        assertEquals(false, vm.ui.value.stopped?.counted)
        assertEquals(Phase.IDLE, vm.ui.value.state.phase)
        assertTrue(s.log.value.isEmpty())
        // a full session passes through the rest to done and is logged once
        vm.start(now)
        now += 41 * Focus.MIN_MS
        vm.tick(now)
        assertEquals(Phase.BREAK, vm.ui.value.state.phase)
        assertEquals(40, vm.ui.value.today.focusMin)
        now += 10 * Focus.MIN_MS
        vm.tick(now)
        assertEquals(Phase.DONE, vm.ui.value.state.phase)
        assertEquals(40, vm.ui.value.today.focusMin)
        vm.again(now)
        assertEquals(Phase.IDLE, vm.ui.value.state.phase)
        assertEquals(40, vm.ui.value.state.work)
    }
}
