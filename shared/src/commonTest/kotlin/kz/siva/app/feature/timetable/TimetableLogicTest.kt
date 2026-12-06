package kz.siva.app.feature.timetable

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kz.siva.app.net.ApiJson

class TimetableLogicTest {
    private val mine = ApiJson.decodeFromString(Mine.serializer(), TtFixtures.MINE)
    private val mon = LocalDate(2026, 12, 7)      // Monday, 14 weeks after the Monday of the semester start: numerator
    private val wed = LocalDate(2026, 12, 9)
    private val nextMon = LocalDate(2026, 12, 14) // denominator

    @Test fun parsesTheMineAnswer() {
        assertEquals(2, mine.groups.size)
        assertEquals(1, mine.ownGroups.size)
        assertTrue(mine.groups[1].isOfficial)
        assertEquals("06-057-26-01", mine.official?.code)
        assertEquals(true, mine.official?.auto)
        assertEquals(listOf("A", "B"), mine.official?.subgroup?.options)
        assertEquals("A", mine.entries.first { it.id == 10L }.subgroup)
        assertEquals("", mine.entries.first { it.id == 1L }.subgroup)
        assertEquals(3, mine.entriesOf(41).size)
        assertEquals(2, mine.overridesOf(41).size)
        assertEquals(1, mine.broadcastsOf(41).size)
        assertNull(mine.broadcastsOf(41)[0].poll?.total)
    }

    @Test fun nullSlicesAndUnknownKeysParse() {
        val m = ApiJson.decodeFromString(Mine.serializer(), TtFixtures.MINE_SPARSE)
        assertTrue(m.groups.isEmpty() && m.entries.isEmpty() && m.overrides.isEmpty() && m.broadcasts.isEmpty())
        assertNull(m.official)
        assertEquals("2026-12-06", m.today)
    }

    @Test fun weekParityAlternatesFromTheSemesterWeek() {
        val start = LocalDate(2026, 9, 1) // a Tuesday: its week (from Monday 31 Aug) is the numerator
        assertEquals("num", TtLogic.weekParity(start, start))
        assertEquals("num", TtLogic.weekParity(start, LocalDate(2026, 9, 6))) // Sunday of the same week
        assertEquals("den", TtLogic.weekParity(start, LocalDate(2026, 9, 7)))
        assertEquals("num", TtLogic.weekParity(start, LocalDate(2026, 9, 14)))
        assertEquals("num", TtLogic.weekParity(start, mon))
        assertEquals("den", TtLogic.weekParity(start, nextMon))
        // before the semester start both directions alternate
        assertEquals("den", TtLogic.weekParity(start, LocalDate(2026, 8, 30)))
        assertEquals("num", TtLogic.weekParity(start, LocalDate(2026, 8, 23)))
    }

    @Test fun occursChecksWeekdayAndParity() {
        assertFalse(TtLogic.occurs(0, "every", wed, null))
        assertTrue(TtLogic.occurs(2, "every", wed, null))
        assertTrue(TtLogic.occurs(0, "num", mon, "2026-09-01"))
        assertFalse(TtLogic.occurs(0, "den", mon, "2026-09-01"))
        assertTrue(TtLogic.occurs(0, "den", nextMon, "2026-09-01"))
        // no semester start (or a bad one): numerator / denominator classes show every week
        assertTrue(TtLogic.occurs(0, "den", mon, null))
        assertTrue(TtLogic.occurs(0, "num", nextMon, "garbage"))
    }

    @Test fun groupDayAppliesParityAndTheOneDayChange() {
        val g = mine.ownGroups[0]
        val e = mine.entriesOf(g.id)
        val o = mine.overridesOf(g.id)
        val d1 = TtLogic.groupDay(e, o, g.semesterStart, mon)
        assertEquals(listOf("Алгоритмдер"), d1.map { it.entry.subject })    // the denominator class is not this week
        assertEquals("09:00", d1[0].t)                                       // override: new time and room
        assertEquals("10:20", d1[0].end)
        assertEquals("3001", d1[0].room)
        assertTrue(d1[0].changed && !d1[0].cancelled)
        val d2 = TtLogic.groupDay(e, o, g.semesterStart, nextMon)
        assertEquals(listOf("Физика"), d2.map { it.entry.subject })
        assertFalse(d2[0].changed)
        val d3 = TtLogic.groupDay(e, o, g.semesterStart, wed)
        assertEquals(1, d3.size)
        assertTrue(d3[0].cancelled)                                          // a cancelled class stays, marked
        assertEquals("Оқытушы ауырып қалды", d3[0].note)
        assertEquals("10:00", d3[0].t)
    }

    @Test fun overrideOfAnotherDateDoesNotLeak() {
        val g = mine.ownGroups[0]
        val d = TtLogic.groupDay(mine.entriesOf(g.id), mine.overridesOf(g.id), g.semesterStart, LocalDate(2026, 12, 16))
        assertEquals(1, d.size)
        assertFalse(d[0].changed)
    }

    @Test fun weekHasSevenDaysFromMonday() {
        val g = mine.ownGroups[0]
        val w = TtLogic.week(mine.entriesOf(g.id), mine.overridesOf(g.id), g.semesterStart, wed)
        assertEquals(7, w.size)
        assertEquals(mon, w.first().first)
        assertEquals(LocalDate(2026, 12, 13), w.last().first)
        assertEquals(listOf(1, 0, 1, 0, 0, 0, 0), w.map { it.second.size })
    }

    @Test fun sortsByStartThenSubject() {
        val es = listOf(
            GroupEntry(id = 1, wd = 0, t = "10:00", end = "11:00", subject = "Б"),
            GroupEntry(id = 2, wd = 0, t = "08:00", end = "09:00", subject = "Я"),
            GroupEntry(id = 3, wd = 0, t = "08:00", end = "09:00", subject = "А"),
        )
        assertEquals(listOf("А", "Я", "Б"), TtLogic.groupDay(es, emptyList(), null, mon).map { it.entry.subject })
    }

    @Test fun nextOfSkipsEndedAndCancelled() {
        val g = mine.ownGroups[0]
        val es = listOf(
            GroupEntry(id = 1, wd = 0, t = "08:00", end = "09:00", subject = "A"),
            GroupEntry(id = 2, wd = 0, t = "10:00", end = "11:00", subject = "B"),
            GroupEntry(id = 3, wd = 0, t = "12:00", end = "13:00", subject = "C"),
        )
        val ov = listOf(GroupOverride(entryId = 2, groupId = g.id, date = "2026-12-07", cancelled = true))
        val day = TtLogic.groupDay(es, ov, null, mon)
        assertEquals("A", TtLogic.nextOf(day, 8 * 60 + 30)?.entry?.subject)  // in progress
        assertEquals("C", TtLogic.nextOf(day, 9 * 60 + 30)?.entry?.subject)  // B is cancelled
        assertNull(TtLogic.nextOf(day, 14 * 60))
    }

    @Test fun subgroupTextAndChoice() {
        assertEquals("А", TtLogic.subgroupLabel("A"))
        assertEquals("Б", TtLogic.subgroupLabel("B"))
        assertEquals("В", TtLogic.subgroupLabel("C"))
        assertEquals("2", TtLogic.subgroupLabel("2"))
        assertEquals("Python (А)", TtLogic.entryTitle("Python", "A"))
        assertEquals("Философия", TtLogic.entryTitle("Философия", ""))
        val info = SubgroupInfo(listOf("A", "B"), emptyList(), SubgroupChoice("A", mapOf("math" to "B")))
        assertEquals("B", TtLogic.pickedSubgroup(info, "math"))   // a subject override first
        assertEquals("A", TtLogic.pickedSubgroup(info, "other"))
        assertEquals("A", TtLogic.pickedSubgroup(info))
        assertEquals("", TtLogic.pickedSubgroup(SubgroupInfo()))
    }

    @Test fun unchosenSubgroupKeepsBothHalvesTagged() {
        val official = TtLogic.officialEntries(mine)
        assertEquals(listOf(0, 1, 3), official.map { it.wd })
        assertEquals(listOf("Философия", "Python тілінде программалау (А)", "Python тілінде программалау (Б)"),
            official.map { TtLogic.entryTitle(it.subject, it.subgroup) })
        assertTrue(TtLogic.officialEntries(null).isEmpty())
        assertTrue(TtLogic.officialEntries(Mine()).isEmpty())
    }

    @Test fun officialClassesAreWeeklyWithoutASemesterStart() {
        val official = TtLogic.officialEntries(mine)
        val w = TtLogic.week(official, emptyList(), null, wed)
        assertEquals(listOf(1, 1, 0, 1, 0, 0, 0), w.map { it.second.size })
    }

    @Test fun dateAndNameHelpers() {
        assertEquals("20.11", TtLogic.ddmm("2026-11-20"))
        assertEquals("", TtLogic.ddmm(null))
        assertEquals("", TtLogic.ddmm("20.11.2026"))
        val lbl = { l: String -> "<$l>" }
        assertEquals("06-057-26-01", TtLogic.officialName("06-057-26-01", lbl))
        assertEquals("06-057-26-01 · а", TtLogic.officialName("06-057-26-01 а", lbl))
        assertEquals("02-076-24-29 · <kk>", TtLogic.officialName("02-076-24-29 kk", lbl))
        assertNotNull(TtLogic.parseDate("2026-12-07"))
        assertNull(TtLogic.parseDate("2026-13-40"))
        assertNull(TtLogic.parseDate(null))
    }

    @Test fun catalogTreeSortsAndGroups() {
        val cat = ApiJson.decodeFromString(Catalog.serializer(), TtFixtures.CATALOG)
        val tree = TtLogic.catalogTree(cat.groups)
        assertEquals(listOf("Институт цифровых технологий", "Энергетический институт"), tree.map { it.institute })
        assertEquals(listOf(1, 3), tree[0].courses.map { it.course })
        assertEquals(listOf("06-057-26-01 а", "06-057-26-01 б"), tree[0].courses[0].groups.map { it.code })
        assertEquals(listOf(2, null), tree[1].courses.map { it.course })       // unknown course last
        assertTrue(tree[1].courses[0].groups[0].stale)
    }

    @Test fun catalogMatchesAndSearch() {
        val list = ApiJson.decodeFromString(Catalog.serializer(), TtFixtures.CATALOG).groups
        assertEquals(listOf(901L, 902L), TtLogic.catalogMatches(list, "06-057-26-01").map { it.groupId })
        assertTrue(TtLogic.catalogMatches(list, "").isEmpty())
        assertTrue(TtLogic.catalogMatches(list, "06-057-26-0").isEmpty())      // a prefix of the digits is not a code
        assertEquals(listOf(901L, 902L), TtLogic.catalogSearch(list, "06-057-26").map { it.groupId })
        assertEquals(listOf(903L), TtLogic.catalogSearch(list, "057 24").map { it.groupId })
        assertEquals(listOf(904L, 905L), TtLogic.catalogSearch(list, "энергетический").map { it.groupId }.sorted())
        assertTrue(TtLogic.catalogSearch(list, "   ").isEmpty())
    }
}
