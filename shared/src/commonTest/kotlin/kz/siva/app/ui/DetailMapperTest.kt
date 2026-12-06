package kz.siva.app.ui

import kz.siva.app.net.Content
import kz.siva.app.net.Contact
import kz.siva.app.net.FeedMeta
import kz.siva.app.net.Job
import kz.siva.app.net.LText
import kz.siva.app.net.Opportunity
import kz.siva.app.ui.screens.DetailMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** what the detail screen shows for a vacancy and an opportunity (components/views/detail.tsx) */
class DetailMapperTest {
    private val web = "https://studenthub.example"

    @Test fun vacancyShowsPayFactsTrustAndTheSafetyNote() {
        val j = Job(id = "j1", title = LText("Бариста", "Бариста"), org = LText("Кофехана", "Кофейня"), pay = 2_000, per = "hour", hours = 0,
            sched = LText("Күн сайын", "Ежедневно"), city = "astana", today = true, tags = listOf("noexp"), req = listOf(LText("18+", "18+")),
            sourceUrl = "https://www.hh.example/v/1", postedAt = "2026-11-01", contact = Contact(phone = "+7 700 000 00 00"), subtype = null)
        val m = DetailMapper.find(Content(jobs = listOf(j), source = "api"), "job:j1", web)!!
        assertEquals("2 000 ₸ в час", m.headline!!.ru)
        assertEquals(listOf("Сағатына", "Кесте", "Қала"), m.facts.map { it.first.kk })
        assertEquals("≈ 2 000 ₸", m.facts[0].second.kk)
        assertEquals(listOf("Бүгінгі жұмыс", "Тәжірибесіз"), m.tags.map { it.kk })
        assertTrue(m.safety)
        assertEquals("match:j1", m.matchView)
        assertEquals("Не істеу керек", m.bodyHead!!.kk)
        val t = m.trust!!
        assertEquals("https://www.hh.example/v/1", t.source)
        assertFalse(t.auto)
        assertEquals("+7 700 000 00 00", t.phone)
        assertEquals(listOf("Талаптар"), m.lists.map { it.first.kk })
        assertNull(m.opp)
    }

    @Test fun vacancyWithoutPayDoesNotShowZero() {
        val m = DetailMapper.find(Content(jobs = listOf(Job(id = "j2")), source = "api"), "job:j2", web)!!
        assertEquals("Келісім бойынша", m.headline!!.kk)
        assertTrue(m.facts.isEmpty())
    }

    @Test fun feedOpportunityCarriesItsSourceBlockAndTheTypeLabel() {
        val o = Opportunity(id = "feed-1", type = "grant", subtype = "scholarship", funded = true, title = LText("Стипендия", "Стипендия"),
            source = "feed", sourceUrl = "https://src.example/p", deadline = "2099-01-01",
            feed = FeedMeta(category = "scholarship", sourceName = "Канал", originalUrl = "https://t.me/c/1", applyUrl = "https://apply.example/a",
                eligibility = "Бакалавр", funding = "fully", reviewed = false, note = LText("ЖИ қорытындысы", "Пересказ ИИ")))
        val m = DetailMapper.find(Content(opportunities = listOf(o), source = "api"), "opp:feed-1", web)!!
        assertEquals("Стипендия", m.tags[0].kk)
        assertEquals("Қаржыландырылады", m.tags[1].kk)
        assertTrue(m.tags[2].ru.startsWith("Собрано автоматически"))
        val f = m.feed!!
        assertEquals("Канал", f.sourceName)
        assertEquals("Полностью финансируется", f.funding!!.ru)
        assertTrue(m.trust!!.auto)
        // the apply link of the feed wins over the source link
        assertEquals("https://apply.example/a", m.link)
        assertNotNull(m.opp)
        assertTrue(m.lists.isEmpty())
    }

    @Test fun handMadeOpportunityIsOfficialNotFeed() {
        val o = Opportunity(id = "o1", type = "mobility", title = LText("Ұтқырлық", "Мобильность"), sourceUrl = "https://uni.example", verifiedAt = "2026-11-02")
        val m = DetailMapper.find(Content(opportunities = listOf(o), source = "api"), "opp:o1", web)!!
        assertFalse(m.trust!!.auto)
        assertNull(m.feed)
        assertEquals("Академиялық ұтқырлық", m.tags[0].kk)
        assertEquals("2026-11-02", m.trust!!.verified)
    }
}
