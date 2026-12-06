package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.net.Content
import kz.siva.app.net.ContentEvent
import kz.siva.app.net.Discount
import kz.siva.app.net.FeedMeta
import kz.siva.app.net.Job
import kz.siva.app.net.LText
import kz.siva.app.net.Opportunity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SectionsTest {
    private val today = LocalDate.parse("2026-11-07")
    private val none = Filters()

    private fun items(c: Content, id: SectionId, tab: String, f: Filters = none, lang: Lang = Lang.KK, spec: String = "") =
        Listing.items(c, id, tab, f, spec, lang, today).map { it.ref }

    @Test fun jobTabs() {
        assertEquals("parttime", Sections.jobTab(Job(id = "1")))
        assertEquals("youth", Sections.jobTab(Job(id = "1", subtype = "youthpractice")))
        assertEquals("fulltime", Sections.jobTab(Job(id = "1", subtype = "fulltime")))
    }

    @Test fun oppPlaces() {
        assertEquals(SectionId.EVENTS to "contests", Sections.oppPlace(Opportunity(type = "grant", subtype = "competition")))
        assertEquals(SectionId.INTERN to "wat", Sections.oppPlace(Opportunity(type = "intl", subtype = "workandtravel")))
        assertEquals(SectionId.GRANTS to "grants", Sections.oppPlace(Opportunity(type = "grant")))
        assertEquals(SectionId.GRANTS to "exchange", Sections.oppPlace(Opportunity(type = "intl")))
        assertEquals(SectionId.GRANTS to "mobility", Sections.oppPlace(Opportunity(type = "mobility")))
        assertEquals(SectionId.INTERN to "company", Sections.oppPlace(Opportunity(type = "weird")))
    }

    @Test fun sixSectionsWithTheWebsTabs() {
        assertEquals(listOf("jobs", "intern", "grants", "events", "courses", "deals"), Sections.ALL.map { it.id.key })
        // the labels' tab ids are exactly the catalog's (lib/sections.ts SECTIONS)
        for (s in Sections.ALL) assertEquals(NavSections.SECTIONS.getValue(s.id.key).second, s.tabs.map { it.id }, s.id.key)
    }

    @Test fun fullTimeTabOnlyWhenSuchJobExists() {
        fun tabs(c: Content) = Sections.visibleTabs(SectionId.JOBS, Sections.data(c, emptyMap())).map { it.id }
        assertFalse("fulltime" in tabs(Content(jobs = listOf(Job(id = "1")), source = "api")))
        assertTrue("fulltime" in tabs(Content(jobs = listOf(Job(id = "1", subtype = "fulltime")), source = "api")))
    }

    @Test fun clubsAndMarketTabsBehindTheirSwitches() {
        val c = Content(source = "api")
        fun ev(f: Map<String, Boolean>) = Sections.visibleTabs(SectionId.EVENTS, Sections.data(c, f)).map { it.id }
        assertEquals(listOf("all", "contests", "hackathons", "conf"), ev(emptyMap()))
        assertEquals(listOf("all", "contests", "hackathons", "clubs", "conf"), ev(mapOf("clubs" to true)))
        assertEquals(listOf("deals", "free"), Sections.visibleTabs(SectionId.DEALS, Sections.data(c, mapOf("market" to true))).map { it.id })
    }

    @Test fun listsDropExpiredAndFilter() {
        val c = Content(jobs = listOf(
            Job(id = "old", title = LText("Ескі", "Старая"), deadline = "2026-11-06"),
            Job(id = "new", title = LText("Бариста", "Бариста"), deadline = "2026-11-07", city = "astana", tags = listOf("noexp")),
            Job(id = "open", title = LText("Курьер", "Курьер"), city = "almaty"),
        ))
        assertEquals(listOf("job:new", "job:open"), items(c, SectionId.JOBS, "parttime"))
        assertEquals(listOf("job:new"), items(c, SectionId.JOBS, "parttime", Filters(jobFlags = setOf("noexp"))))
        assertEquals(listOf("job:open"), items(c, SectionId.JOBS, "parttime", Filters(city = "almaty")))
        assertEquals(listOf("job:open"), items(c, SectionId.JOBS, "parttime", Filters(q = "курь"), Lang.RU))
        // every word of the query must be somewhere (title, org, text or the city's name)
        assertEquals(listOf("job:new"), items(c, SectionId.JOBS, "parttime", Filters(q = "бариста астана")))
        assertEquals(emptyList(), items(c, SectionId.JOBS, "parttime", Filters(q = "бариста алматы")))
    }

    @Test fun jobFiltersAndOrder() {
        val c = Content(jobs = listOf(
            Job(id = "month", pay = 220_000, per = "month", hours = 0, today = false),
            Job(id = "hour", pay = 2_000, per = "hour", today = true, tags = listOf("remote", "evening")),
            Job(id = "shift", pay = 16_000, per = "shift", hours = 4),
        ))
        assertEquals(listOf("job:shift", "job:hour", "job:month"), items(c, SectionId.JOBS, "parttime", Filters(sortPay = true)))
        assertEquals(listOf("job:hour"), items(c, SectionId.JOBS, "parttime", Filters(jobFlags = setOf("today"))))
        assertEquals(listOf("job:hour"), items(c, SectionId.JOBS, "parttime", Filters(jobFlags = setOf("remote", "evening"))))
        assertEquals(emptyList(), items(c, SectionId.JOBS, "parttime", Filters(jobFlags = setOf("daily"))))
        assertEquals(3, Filters(jobFlags = setOf("today", "remote"), sortPay = true).active(SectionId.JOBS))
        assertEquals(0, none.active(SectionId.JOBS))
    }

    @Test fun oppFiltersKazakhstanMasterAndSoon() {
        val kz = Opportunity(id = "kz", type = "grant", title = LText("Магистрлік грант", "Магистерский грант"), city = "astana", deadline = "2026-11-20")
        val abroad = Opportunity(id = "ab", type = "grant", title = LText("Stipend", "Stipend"), feed = FeedMeta(country = "Germany"), deadline = "2026-11-08")
        val feedKz = Opportunity(id = "fk", type = "grant", title = LText("X", "X"), feed = FeedMeta(country = "Қазақстан"), deadline = "2027-05-01")
        val c = Content(opportunities = listOf(abroad, kz, feedKz))
        // default order: a deadline you can still meet, soonest first; ending tomorrow (< 2 days) goes after them
        assertEquals(listOf("opp:kz", "opp:fk", "opp:ab"), items(c, SectionId.GRANTS, "grants"))
        assertEquals(listOf("opp:kz", "opp:fk"), items(c, SectionId.GRANTS, "grants", Filters(kz = true)))
        assertEquals(listOf("opp:kz"), items(c, SectionId.GRANTS, "grants", Filters(ma = true)))
        assertEquals(listOf("opp:kz", "opp:fk"), items(c, SectionId.GRANTS, "grants", Filters(soon = true)))
        assertEquals(3, Filters(kz = true, ma = true, soon = true).active(SectionId.GRANTS))
        // intern shows none of them: a grant is never an internship
        assertEquals(emptyList(), items(c, SectionId.INTERN, "company"))
    }

    @Test fun eventsHonourTopicTabAndPastDates() {
        val e = listOf(
            ContentEvent(id = 1, titleKk = "Хакатон", cat = "hackathon", startsAt = "2026-11-10T05:00:00Z"),
            ContentEvent(id = 2, titleKk = "Спорт күні", cat = "sport", startsAt = "2026-11-09T05:00:00Z", placeText = "Спортзал"),
            ContentEvent(id = 3, titleKk = "Өткен", cat = "sport", startsAt = "2026-11-01T05:00:00Z"),
            ContentEvent(id = 4, titleKk = "Форум", cat = "career", startsAt = "2026-11-12T05:00:00Z"),
        )
        val competition = Opportunity(id = "c1", type = "grant", subtype = "competition", title = LText("Олимпиада", "Олимпиада"))
        val c = Content(events = e, opportunities = listOf(competition))
        assertEquals(listOf("event:2", "event:1", "event:4", "opp:c1"), items(c, SectionId.EVENTS, "all"))
        assertEquals(listOf("opp:c1"), items(c, SectionId.EVENTS, "contests"))
        assertEquals(listOf("event:1"), items(c, SectionId.EVENTS, "hackathons"))
        assertEquals(listOf("event:4"), items(c, SectionId.EVENTS, "conf"))
        // the category chips narrow the events only; competitions stored as opportunities stay, as on the site
        assertEquals(listOf("event:2", "opp:c1"), items(c, SectionId.EVENTS, "all", Filters(evCat = "sport")))
        assertEquals(listOf("event:2"), items(c, SectionId.EVENTS, "all", Filters(q = "спортзал")))
        // the clubs tab is its own screen, not a list
        assertEquals(emptyList(), items(c, SectionId.EVENTS, "clubs"))
        assertEquals(listOf("career", "youth", "volunteer", "sport", "training", "holiday"), kz.siva.app.ui.screens.eventTopics(false))
    }

    @Test fun coursesAndDeals() {
        assertEquals(StaticData.COURSES.size, items(Content(), SectionId.COURSES, "").size)
        assertEquals(listOf("course:c8"), items(Content(), SectionId.COURSES, "", Filters(courseMine = true), spec = "it"))
        assertEquals(emptyList(), items(Content(), SectionId.COURSES, "", Filters(courseMine = true), spec = ""))
        val d = listOf(
            Discount(id = "a", cat = "food", pct = "10%", name = LText("Кофе", "Кофе"), what = LText("Кофе жеңілдігі", "Скидка"), cond = LText("Билетпен", "По билету")),
            Discount(id = "b", cat = "ai", name = LText("Құрал", "Инструмент"), what = LText("ЖИ", "ИИ")),
        )
        val c = Content(discounts = d)
        assertEquals(listOf("deal:a", "deal:b"), items(c, SectionId.DEALS, "deals"))
        assertEquals(listOf("deal:b"), items(c, SectionId.DEALS, "deals", Filters(dealCat = "ai")))
        assertEquals(listOf("deal:a"), items(c, SectionId.DEALS, "deals", Filters(q = "билетпен")))
        assertEquals(emptyList(), items(c, SectionId.DEALS, "free"))
        assertEquals(1, Filters(dealCat = "ai").active(SectionId.DEALS, "deals"))
        assertEquals(0, Filters(dealCat = "ai").active(SectionId.DEALS, "free"))
    }

    @Test fun rowsCarryTheirLines() {
        val j = Listing.job(Job(id = "1", title = LText("Бариста", "Бариста"), org = LText("Кофехана", "Кофейня"), city = "astana", pay = 150_000, per = "month", tags = listOf("noexp")), Lang.RU, today)
        assertEquals(listOf("Кофейня, Астана", "150 000 ₸ в месяц"), j.lines)
        assertEquals(listOf("Без опыта"), j.chips)
        assertEquals("Келісім бойынша", Listing.payText(Job(id = "x"), Lang.KK))
        val o = Listing.opp(Opportunity(id = "o", type = "grant", subtype = "hackathon", deadline = "2026-11-10", funded = true, org = LText("Фонд", "Фонд")), Lang.RU, today)
        assertEquals(listOf("Фонд", "10 ноя, осталось 3 дня"), o.lines.map { it.replace("Осталось", "осталось") })
        assertEquals(listOf("Хакатон", "Финансируется"), o.chips)
        assertNull(Sections.daysLeft(null, today))
        assertEquals(0L, Sections.daysLeft("2026-11-07", today))
    }

    @Test fun matchesNeedsEveryWord() {
        assertTrue(Listing.matches("", "x"))
        assertTrue(Listing.matches("  grant   fund ", "Big Grant", "Fund"))
        assertFalse(Listing.matches("grant zzz", "Big Grant", "Fund"))
        assertEquals("1 день", "1 " + Sections.ruPlural(1, "день", "дня", "дней"))
        assertEquals("11 дней", "11 " + Sections.ruPlural(11, "день", "дня", "дней"))
        assertEquals("22 дня", "22 " + Sections.ruPlural(22, "день", "дня", "дней"))
    }

    /** the tab chips sit right under the section chips: the grants tab does not repeat «Гранттар мен стипендиялар» */
    @Test fun grantsTabDoesNotRepeatItsSectionTitle() {
        val sec = Sections.of(SectionId.GRANTS)
        for (t in sec.tabs) {
            kotlin.test.assertNotEquals(sec.label.kk, t.label.kk, "${sec.id}/${t.id}")
            kotlin.test.assertNotEquals(sec.label.ru, t.label.ru, "${sec.id}/${t.id}")
        }
    }
}
