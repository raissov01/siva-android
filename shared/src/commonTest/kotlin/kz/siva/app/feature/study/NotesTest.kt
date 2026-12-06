package kz.siva.app.feature.study

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/** Ports of frontend/src/lib/notes.test.ts (the AI prompt cases are not ported: «Қорытып, карточка жаса» is not in the app) */
class NotesTest {
    private fun note(
        id: String = "n1", template: String = Template.LECTURE, title: String = "", blocks: List<Block> = emptyList(),
        date: String = "", classT: String = "", updated: Long = 1000,
    ) = Note(id, "s1", template, title, blocks, date, classT, 1000, updated)

    private fun b(t: String, text: String = "", checked: Boolean = false, indent: Boolean = false, zone: String? = null, img: String? = null) =
        Notes.block(t, text, checked, indent, zone, img)

    @Test fun templatesLectureAndSeminarHeadingsInTheNotesLanguageCornellHasThreeZones() {
        val lec = Notes.templateBlocks(Template.LECTURE, NoteLang.RU)
        assertEquals(listOf("Главные мысли", "Термины", "Вопросы"), lec.filter { it.t == BlockType.H }.map { it.text })
        val sem = Notes.templateBlocks(Template.SEMINAR, NoteLang.KK)
        assertTrue(sem.any { it.t == BlockType.TODO } && sem.any { it.t == BlockType.CALLOUT })
        assertEquals("Тапсырма", sem[0].text)
        val cor = Notes.templateBlocks(Template.CORNELL, NoteLang.KK)
        assertEquals(listOf(Zone.CUE, Zone.MAIN, Zone.SUM), cor.map { it.zone })
        assertEquals(lec.size + sem.size + cor.size, (lec + sem + cor).map { it.id }.toSet().size)
    }

    @Test fun titleFallsBackToTemplateAndDate() {
        assertEquals("Cornell 04.11.2026", Notes.noteTitle(note(template = Template.CORNELL, date = "2026-11-04"), NoteLang.KK))
        assertEquals("Сұраныс", Notes.noteTitle(note(title = " Сұраныс "), NoteLang.KK))
    }

    @Test fun markdownExport() {
        val n = note(
            title = "Сұраныс заңы", date = "2026-11-04", classT = "09:00",
            blocks = listOf(
                b(BlockType.H, "Негізгі ойлар"), b(BlockType.LI, "Баға өссе"), b(BlockType.LI, "сұраныс азаяды", indent = true), b(BlockType.LI, ""),
                b(BlockType.TODO, "Кестені қайталау", checked = true), b(BlockType.CALLOUT, "Емтиханда болады"), b(BlockType.P, "# не тақырып"),
                b(BlockType.IMG, "тақта", img = "i1"),
            ),
        )
        val md = Notes.noteToMarkdown(n, "Микроэкономика", NoteLang.KK)
        assertEquals(
            listOf(
                "# Сұраныс заңы", "", "_Микроэкономика · Лекция · 2026-11-04 09:00_", "",
                "## Негізгі ойлар", "", "- Баға өссе", "  - сұраныс азаяды", "- [x] Кестені қайталау", "",
                "> **Маңызды:** Емтиханда болады", "", "\\# не тақырып", "", "*[Сурет: тақта]*", "",
            ).joinToString("\n"),
            md,
        )
        val txt = Notes.noteToText(n, "Микроэкономика", NoteLang.KK)
        assertTrue(txt.startsWith("Сұраныс заңы\n\nМикроэкономика · Лекция"))
        assertTrue(Regex("НЕГІЗГІ ОЙЛАР\n\n• Баға өссе\n {4}• сұраныс азаяды\n\\[x\\] Кестені қайталау").containsMatchIn(txt), txt)
        assertTrue(txt.contains("! Маңызды: Емтиханда болады"))
    }

    @Test fun cornellExportGroupsTheZonesUnderTheirHeadings() {
        val n = note(
            template = Template.CORNELL, title = "C",
            blocks = listOf(b(BlockType.P, "негізгі", zone = Zone.MAIN), b(BlockType.P, "не?", zone = Zone.CUE), b(BlockType.P, "итог", zone = Zone.SUM)),
        )
        assertEquals(listOf("не?", "негізгі", "итог"), Notes.orderedBlocks(n).map { it.text })
        val md = Notes.noteToMarkdown(n, "S", NoteLang.RU)
        assertTrue(md.indexOf("## Вопросы и ключевые слова\n\nне?") < md.indexOf("## Записи\n\nнегізгі"))
        assertTrue(md.contains("## Итог\n\nитог"))
        assertEquals("C\nне?\nнегізгі\nитог", Notes.plainText(n))
    }

    @Test fun fileNamesAreSafeAndKeepCyrillic() {
        assertEquals("сұраныс-заңы-1.md", Notes.fileName(note(title = "Сұраныс / заңы: 1?"), NoteLang.KK, "md"))
        assertEquals("note.txt", Notes.fileName(note(title = "///"), NoteLang.KK, "txt"))
    }

    @Test fun searchEveryWordAnyCaseNewestFirstWithASnippet() {
        val a = note("a", title = "Икемділік", updated = 1, blocks = listOf(b(BlockType.P, "Сұраныстың баға бойынша икемділігі")))
        val c0 = note("b", title = "Статистика", updated = 2, blocks = listOf(b(BlockType.P, "Медиана және мода")))
        val c = note("c", title = "Ещё", updated = 3, blocks = listOf(b(BlockType.P, "ёлка и сұраныс")))
        val all = listOf(a, c0, c)
        assertEquals(listOf("c", "b", "a"), Notes.searchNotes(all, "").map { it.note.id })
        assertEquals(listOf("c", "a"), Notes.searchNotes(all, "СҰРАНЫС").map { it.note.id })
        assertEquals(listOf("a"), Notes.searchNotes(all, "сұраныс баға").map { it.note.id })
        assertEquals(listOf("c"), Notes.searchNotes(all, "елка").map { it.note.id })
        assertTrue(Regex("баға бойынша").containsMatchIn(Notes.searchNotes(listOf(a), "баға")[0].snippet))
        assertEquals(0, Notes.searchNotes(listOf(a, c0), "химия").size)
    }

    @Test fun storedNotesAreValidated() {
        assertNull(Notes.cleanNote(null))
        assertNull(Notes.cleanNote(note(id = "")))
        val n = Notes.cleanNote(
            Note(
                "x", "s", "weird",
                blocks = listOf(
                    Block("1", "li", "a", indent = true), Block("2", "p", "b", indent = true), Block("3", "img"), Block("4", "bad"),
                ),
                date = "x",
            ),
        )!!
        assertEquals(Template.LECTURE, n.template)
        assertEquals(listOf(Block("1", "li", "a", indent = true), Block("2", "p", "b")), n.blocks)
        assertEquals("", n.date)
    }

    @Test fun storedNoteBlocksPreserveTextPastTheOldTruncationBoundary() {
        val text = "a".repeat(19_999) + "📚 preserved tail"
        val n = note(blocks = listOf(b(BlockType.P, text), b(BlockType.IMG, text, img = "fixture-image")))
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val back = json.decodeFromString(Note.serializer(), json.encodeToString(Note.serializer(), n))
        assertEquals(n, Notes.cleanNote(back))
    }

    /* ---------- the editor's moves ---------- */

    @Test fun enterOnAListItemMakesAnotherAnEmptyOneEndsTheList() {
        val n = note(blocks = listOf(b(BlockType.H, "Тақырып"), b(BlockType.LI, "бір", indent = true)))
        val (n2, focus) = NoteEdit.enter(n, n.blocks[1].id)
        assertEquals(3, n2.blocks.size)
        assertEquals(BlockType.LI, n2.blocks[2].t)
        assertTrue(n2.blocks[2].indent)
        assertEquals(n2.blocks[2].id, focus)
        // the empty indented item steps out, then the empty item turns to text
        val (n3, _) = NoteEdit.enter(n2, n2.blocks[2].id)
        assertEquals(false, n3.blocks[2].indent)
        val (n4, _) = NoteEdit.enter(n3, n3.blocks[2].id)
        assertEquals(BlockType.P, n4.blocks[2].t)
        // Enter in a heading starts a paragraph
        val (n5, f5) = NoteEdit.enter(n, n.blocks[0].id)
        assertEquals(BlockType.P, n5.blocks[1].t)
        assertEquals(n5.blocks[1].id, f5)
    }

    @Test fun moveSwapsWithTheNeighbourOfTheSameZone() {
        val n = note(
            template = Template.CORNELL,
            blocks = listOf(b(BlockType.P, "c1", zone = Zone.CUE), b(BlockType.P, "m1", zone = Zone.MAIN), b(BlockType.P, "c2", zone = Zone.CUE), b(BlockType.P, "m2", zone = Zone.MAIN)),
        )
        val moved = NoteEdit.move(n, n.blocks[2].id, -1)
        assertEquals(listOf("c2", "m1", "c1", "m2"), moved.blocks.map { it.text })
        // nothing above in the zone: no change
        assertEquals(n, NoteEdit.move(n, n.blocks[0].id, -1))
        // add goes to the end of its zone
        val (added, nb) = NoteEdit.add(n, BlockType.LI, Zone.CUE)
        assertEquals(listOf("c1", "m1", "c2", "", "m2"), added.blocks.map { it.text })
        assertEquals(Zone.CUE, nb.zone)
        assertEquals("c1", n.blocks.first { it.zone == Zone.CUE }.text)
        // removing hands the cursor to the previous block of the same zone
        assertEquals(n.blocks[0].id, NoteEdit.focusAfterRemove(n, n.blocks[2].id))
        assertNull(NoteEdit.focusAfterRemove(n, n.blocks[0].id))
        assertEquals(3, NoteEdit.remove(n, n.blocks[1].id).blocks.size)
    }

    @Test fun changingTheTypeKeepsIndentOnlyOnListItems() {
        val n = note(blocks = listOf(b(BlockType.LI, "x", indent = true)))
        assertEquals(false, NoteEdit.setType(n, n.blocks[0].id, BlockType.P).blocks[0].indent)
        assertEquals(true, NoteEdit.setType(n, n.blocks[0].id, BlockType.TODO).blocks[0].indent)
    }

    @Test fun subjectIdsAreStableAndTimetableSubjectsComeBeforeOwnOnes() {
        assertEquals(Subjects.subjectId("Физика"), Subjects.subjectId(" физика "))
        assertTrue(Regex("^s[0-9a-z]+$").matches(Subjects.subjectId("Физика")))
        val rows = listOf(
            TimetableRow("Физика", "09:00", "10:00", "101", "Лекция", 0), TimetableRow("Физика", "11:00", "12:00", "102", "Практика", 2),
            TimetableRow("Химия", "10:00", "11:00", "201", "Лекция", 1),
        )
        val list = Subjects.subjectsFrom(rows, listOf(SubjectMeta("c1", "Философия")))
        assertEquals(listOf("Физика", "Химия", "Философия"), list.map { it.name })
        assertEquals(2, list[0].slots.size)
        assertEquals(listOf(false, false, true), list.map { it.custom })
        // a hidden timetable subject disappears
        val hidden = Subjects.subjectsFrom(rows, listOf(SubjectMeta(Subjects.subjectId("Химия"), "", custom = false, hidden = true)))
        assertEquals(listOf("Физика"), hidden.map { it.name })
        // the class running now (a quarter of an hour of grace), never on a weekend
        assertEquals("09:00", Subjects.classNow(list[0], 0, 9 * 60 - 10))
        assertEquals("", Subjects.classNow(list[0], 0, 8 * 60))
        assertEquals("", Subjects.classNow(list[0], 5, 9 * 60))
        // a deck belongs to a subject by id, else by naming it
        assertTrue(Subjects.belongs(list[0], Deck("d", "Физика: механика")))
        assertTrue(!Subjects.belongs(list[1], Deck("d", "Физика: механика")))
        assertTrue(Subjects.belongs(list[1], Deck("d", "что-то", subject = list[1].id)))
    }
}
