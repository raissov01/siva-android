package kz.siva.app.data

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.logic.Notify
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text

/** the account's notification settings, data export and profile PATCH against a fake API (never the real server) */
class NotifyAccountTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val tokens = FakeTokens("tok")
    private val account = AccountRepository(Api(tokens, FakeEnv(base), script.engine), tokens)
    private val prefsJson = """{"prefs":{"categories":{"deadlines":true,"digest":false,"events":true},"quietHours":{"enabled":true,"start":"22:00","end":"08:00","timezone":"Asia/Almaty"},"dailyCap":2,"locked":["moderation"]}}"""

    @Test fun readsThePrefs() = runTest {
        script.answer(200, prefsJson)
        val p = account.notifications()
        assertEquals(HttpMethod.Get, script.requests[0].method)
        assertEquals("/api/me/notifications", script.requests[0].url.encodedPath)
        assertEquals(mapOf("deadlines" to true, "digest" to false, "events" to true), p.categories)
        assertTrue(p.quietHours.enabled)
        assertEquals("08:00", p.quietHours.end)
        assertEquals(2, p.dailyCap)
        assertEquals(listOf("moderation"), p.locked)
    }

    @Test fun aChangeIsAPutOfOnlyThatFieldAndTheReplyWins() = runTest {
        script.answer(200, prefsJson)
        val p = account.notifications()
        script.answer(200, prefsJson.replace("\"digest\":false", "\"digest\":true"))
        val r = account.setNotifications(Notify.category("digest", true))
        val put = script.requests[1]
        assertEquals(HttpMethod.Put, put.method)
        assertEquals(base, put.headers["Origin"])
        assertEquals("""{"categories":{"digest":true}}""", put.text())
        assertEquals(true, r.categories["digest"])
        assertEquals(true, Notify.withCategory(p, "digest", true).categories["digest"])
        assertEquals(false, p.categories["digest"])
    }

    @Test fun quietHoursAndCapBodies() {
        assertEquals("""{"quietHours":{"enabled":false}}""", Notify.quietEnabled(false).toString())
        assertEquals("""{"quietHours":{"start":"23:30"}}""", Notify.quietTime("start", "23:30").toString())
        assertEquals("""{"dailyCap":3}""", Notify.dailyCap(3).toString())
        assertTrue(Notify.validTime("00:00") && Notify.validTime("23:59"))
        assertFalse(Notify.validTime("24:00") || Notify.validTime("7:30") || Notify.validTime("12:6"))
        val p = Notify.withQuiet(kz.siva.app.net.NotifyPrefs(), enabled = true, end = "07:00")
        assertTrue(p.quietHours.enabled)
        assertEquals("07:00", p.quietHours.end)
        assertEquals("22:00", p.quietHours.start)
    }

    @Test fun aRefusedChangeSurfacesTheServersMessage() = runTest {
        script.answer(400, """{"error":{"code":"invalid","message":"quietHours.start: bad time"}}""")
        val e = assertFailsWith<ApiException> { account.setNotifications(Notify.quietTime("start", "99:99")) }
        assertEquals("quietHours.start: bad time", e.message)
    }

    @Test fun everyCategoryHasAllThreeLanguages() {
        assertEquals(10, Notify.CATS.size)
        assertEquals(Notify.CATS.size, Notify.CATS.map { it.id }.toSet().size)
        for (c in Notify.CATS) assertTrue(c.name.kk.isNotBlank() && c.name.ru.isNotBlank() && !c.name.en.isNullOrBlank() && !c.sub.en.isNullOrBlank(), c.id)
    }

    @Test fun exportIsTheRawJsonOfGetMeExport() = runTest {
        script.answer(200, """{"user":{"id":7},"reminders":[]}""")
        assertEquals("""{"user":{"id":7},"reminders":[]}""", account.exportData())
        assertEquals("/api/me/export", script.requests[0].url.encodedPath)
        assertEquals(HttpMethod.Get, script.requests[0].method)
    }

    @Test fun profilePatchCarriesNameCourseFacultyAndCity() = runTest {
        script.answer(200, """{"user":{"id":7,"name":"Айдар","course":3,"faculty":"Ақпараттық жүйелер","city":"Астана"}}""")
        val r = account.patch(mapOf("name" to "Айдар", "course" to 3, "faculty" to "Ақпараттық жүйелер", "city" to "Астана"))
        val req = script.requests[0]
        assertEquals(HttpMethod.Patch, req.method)
        assertEquals("/api/me", req.url.encodedPath)
        assertTrue(req.text().contains("\"city\":\"Астана\"") && req.text().contains("\"course\":3"), req.text())
        assertEquals("Астана", r.user?.city)
    }
}
