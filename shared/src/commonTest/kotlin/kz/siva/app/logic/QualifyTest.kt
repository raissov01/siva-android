package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.net.Opportunity
import kz.siva.app.net.OppReq
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QualifyTest {
    private val today = LocalDate.parse("2026-11-07")

    @Test fun courseFieldAndDeadlineRows() {
        val o = Opportunity(id = "o", req = OppReq(course = 3), spec = listOf("it", "econ"), deadline = "2026-11-17")
        val ok = Qualify.check(o, course = 3, spec = "it", lang = Lang.RU, today = today)
        assertTrue(ok.ok)
        assertEquals(listOf("Курс: не ниже 3", "Специальность: Информационные системы, Экономика", "Приём заявок до: 17 ноя"), ok.rows.map { it.title })
        assertEquals("У вас: 3 курс", ok.rows[0].you)
        assertEquals("Осталось 10 дней", ok.rows[2].you)
        // too early in the studies, wrong field
        val no = Qualify.check(o, course = 1, spec = "vet", lang = Lang.RU, today = today)
        assertFalse(no.ok)
        assertEquals(listOf(false, false, true), no.rows.map { it.ok })
    }

    @Test fun anUnsetProfileIsAQuestionNotAFailure() {
        val o = Opportunity(id = "o", req = OppReq(course = 2, gpa = 3.5, en = "B2"), spec = listOf("it"))
        val q = Qualify.check(o, course = 0, spec = "", lang = Lang.KK, today = today)
        assertFalse(q.ok)
        assertTrue(q.rows.all { it.mid && !it.ok })
        assertEquals("GPA ≥ 3.50", q.rows[1].title)
        assertEquals("Ағылшын тілі: B2 және жоғары", q.rows[2].title)
    }

    @Test fun anyFieldAndNoDeadlineHaveNoRows() {
        val q = Qualify.check(Opportunity(id = "o", spec = listOf("all")), 2, "it", Lang.EN, today)
        assertTrue(q.rows.isEmpty() && q.ok)
        // a deadline that has passed is a failed row; one within 14 days is flagged
        val past = Qualify.check(Opportunity(id = "o", spec = listOf("all"), deadline = "2026-11-01"), 2, "it", Lang.EN, today).rows.single()
        assertFalse(past.ok)
        assertEquals("Deadline passed", past.you)
    }

    @Test fun reportLink() {
        assertNull(Qualify.reportHref("", "j1", "job", "https://x/job/j1", Lang.KK))
        assertEquals("https://t.me/support?text=" + kz.siva.app.platform.urlEncode("Ошибка или мошенничество: job j1\nhttps://x/job/j1\n"),
            Qualify.reportHref("https://t.me/support", "j1", "job", "https://x/job/j1", Lang.RU))
        assertEquals("https://forms.example.org/report?id=o%201", Qualify.reportHref("https://forms.example.org/report", "o 1", "opp", "https://x/opportunity/o%201", Lang.KK))
        assertEquals("example.org", Qualify.hostOf("https://www.example.org/a?b=1"))
    }
}
