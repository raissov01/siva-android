package kz.siva.app

import kz.siva.app.net.ApiJson
import kz.siva.app.net.Content
import kz.siva.app.net.InboxPage
import kz.siva.app.net.MeResp

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class ContentParseTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun parsesARealProductionSnapshot() {
        val c = Content.parse(res("content-prod-2026-11-07.json"))
        assertEquals(4, c.opportunities.size)
        val o = c.opportunities.first()
        assertEquals("feed-65", o.id)
        assertEquals("Astana Hub", o.org.kk)
        assertNull(o.verifiedAt) // null in the feed although the web type says string
        assertTrue(o.feed != null && o.feed!!.originalUrl.isNotBlank())
        assertEquals("fallback", c.source)
    }

    @Test fun dropsBadRecordsKeepsGoodOnes() {
        val c = Content.parse("""{"opportunities":[{"id":"a","title":{"kk":"A","ru":"A"}},{"id":5,"title":{"kk":"B"}},{"id":"x","title":"broken"},{"title":{"kk":"no id"}}],
            "jobs":[{"id":"j","pay":"not a number"},{"id":"k","pay":120000,"per":"month","unknown":1}],"discounts":[],
            "events":[{"id":3,"title_kk":"Іс-шара","starts_at":"2026-11-13T09:00:00Z","ends_at":"2026-11-13T11:00:00Z"}]}""")
        assertEquals(listOf("a", "5"), c.opportunities.map { it.id })
        assertEquals(listOf("k"), c.jobs.map { it.id })
        assertEquals(1, c.events.size)
        assertEquals("api", c.source)
    }

    @Test fun rejectsAnotherShape() { assertFailsWith<IllegalStateException> { Content.parse("""{"opportunities":[]}""") } }

    @Test fun meAndInboxShapes() {
        val me = ApiJson.decodeFromString(MeResp.serializer(), """{"user":null,"needsConsent":false,"inboxUnread":0}""")
        assertNull(me.user)
        val p = ApiJson.decodeFromString(InboxPage.serializer(), """{"items":[{"id":41,"category":"events","text":"Орын босады","link":"/event/12",
            "createdAt":"2026-10-29T10:00:00+05:00","readAt":null,"read":false}],"unread":3,"nextBefore":41}""")
        assertEquals(41L, p.nextBefore); assertEquals("/event/12", p.items[0].link)
    }
}
