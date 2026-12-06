package kz.siva.app.data

import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.LText
import kz.siva.app.net.Script
import kz.siva.app.net.testPrefs
import kz.siva.app.net.text

/** «Мерзімді еске сал» against a fake API: off by itself, only the student's switch writes anything */
class OppRemindersTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val prefs = testPrefs()
    private val reminders = OppReminders(Api(FakeTokens("tok"), FakeEnv(base), script.engine), prefs)
    private val title = LText("Грант", "Грант")

    @Test fun nothingIsOnByItself() {
        assertTrue(prefs.reminded.value.isEmpty())
        assertTrue(script.requests.isEmpty())
    }

    @Test fun signedInTurnOnPutsTheDeadlineAndTurnOffDeletes() = runTest {
        script.answer(); script.answer()
        reminders.set("amb-1", true, title, "2026-12-20T00:00:00Z", signedIn = true)
        assertEquals(setOf("amb-1"), prefs.reminded.value)
        val put = script.requests[0]
        assertEquals(HttpMethod.Put, put.method)
        assertEquals("/api/me/opp-reminders/amb-1", put.url.encodedPath)
        assertEquals(base, put.headers["Origin"])
        assertTrue(put.text().contains("\"deadline\":\"2026-12-20\"") && put.text().contains("\"kk\":\"Грант\""), put.text())
        reminders.set("amb-1", false, title, "2026-12-20", signedIn = true)
        assertTrue(prefs.reminded.value.isEmpty())
        assertEquals(HttpMethod.Delete, script.requests[1].method)
    }

    @Test fun signedOutKeepsItOnTheDeviceOnly() = runTest {
        reminders.set("o2", true, title, "2026-12-20", signedIn = false)
        assertEquals(setOf("o2"), prefs.reminded.value)
        assertTrue(script.requests.isEmpty())
    }

    @Test fun aRefusedOrFailedCallDoesNotUndoTheChoice() = runTest {
        script.answer(400, """{"error":{"code":"too_many","message":"limit"}}""")
        reminders.set("o3", true, title, "2026-12-20", signedIn = true)
        assertEquals(setOf("o3"), prefs.reminded.value)
        script.fail()
        reminders.set("o4", true, title, "2026-12-20", signedIn = true)
        assertEquals(setOf("o3", "o4"), prefs.reminded.value)
    }

    @Test fun onlyARealFutureDeadlineIsRemindable() {
        assertTrue(reminders.remindable("2026-12-20", "2026-12-20"))
        assertTrue(reminders.remindable("2026-12-21T00:00:00Z", "2026-12-20"))
        assertTrue(!reminders.remindable("2026-12-19", "2026-12-20"))
        assertTrue(!reminders.remindable(null, "2026-12-20"))
        assertTrue(!reminders.remindable("soon", "2026-12-20"))
    }
}
