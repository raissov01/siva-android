package kz.siva.app.feature.timetable

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import io.ktor.client.engine.mock.respond
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text

class FakeUser(var id: Long? = 7, var offline: Boolean = false) : UserIdSource {
    override suspend fun userId(): Long? {
        if (offline) throw ApiException(0, "offline", "offline")
        return id
    }
}

class TimetableRepositoryTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val settings = MapSettings()
    private val user = FakeUser()
    private var clock = 1_000L
    private val repo = TimetableRepository(TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), script.engine)), user, settings, { clock })

    @Test fun refreshStoresTheAnswerAndTheDeviceCopy() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        val s = repo.state.value
        assertTrue(s.loaded && !s.loading && !s.signedOut && !s.stale)
        assertEquals("06-057-26-01", s.mine?.official?.code)
        assertEquals(1_000L, s.savedAt)
        assertNotNull(settings.getStringOrNull(TimetableRepository.KEY))
        assertEquals("$base/api/groups/mine", script.requests[0].url.toString())
        assertEquals("sh_session=tok", script.requests[0].headers["Cookie"])
    }

    @Test fun offlineKeepsTheCopyAndMarksIt() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        clock = 5_000L
        script.fail()
        repo.refresh()
        val s = repo.state.value
        assertTrue(s.stale && s.error?.offline == true)
        assertEquals(1_000L, s.savedAt)               // the copy keeps its own age
        assertEquals(2, s.mine?.groups?.size)
    }

    @Test fun aFreshRepositoryShowsTheCopyWhenOffline() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        val script2 = Script().also { it.fail() }
        val again = TimetableRepository(TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), script2.engine)), user, settings, { clock })
        again.refresh()
        assertEquals(2, again.state.value.mine?.groups?.size)
        assertTrue(again.state.value.stale)
    }

    @Test fun unconfirmedSessionOfflineStillShowsTheCopy() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        user.offline = true
        repo.refresh()
        val s = repo.state.value
        assertEquals(2, s.mine?.groups?.size)
        assertTrue(s.stale)
        assertEquals(1, script.requests.size)          // no request without a confirmed account
    }

    @Test fun unauthorizedClearsTheCopy() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        script.answer(401, """{"error":{"code":"unauthorized","message":"Алдымен аккаунтқа кіріңіз"}}""")
        repo.refresh()
        val s = repo.state.value
        assertTrue(s.signedOut)
        assertNull(s.mine)
        assertNull(settings.getStringOrNull(TimetableRepository.KEY))
    }

    /** the janitor ran while GET /api/groups/mine was on its way: the answer is neither saved nor shown */
    @Test fun anAnswerArrivingAfterTheSessionWasClearedIsDropped() = runTest {
        var epoch = 0L
        val engine = io.ktor.client.engine.mock.MockEngine { _ ->
            epoch++ // the sign-out happens while the request is in flight
            respond(TtFixtures.MINE, io.ktor.http.HttpStatusCode.OK)
        }
        val late = TimetableRepository(TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), engine)), user, settings, { clock }, epoch = { epoch })
        late.refresh()
        assertNull(settings.getStringOrNull(TimetableRepository.KEY))
        assertNull(late.state.value.mine)
    }

    @Test fun signedOutMakesNoRequestAndDropsTheCopy() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        user.id = null
        repo.refresh()
        assertTrue(repo.state.value.signedOut)
        assertNull(settings.getStringOrNull(TimetableRepository.KEY))
        assertEquals(1, script.requests.size)
    }

    @Test fun anotherAccountNeverSeesTheCopy() = runTest {
        script.answer(body = TtFixtures.MINE)
        repo.refresh()
        user.id = 8
        script.fail()
        repo.refresh()
        val s = repo.state.value
        assertNull(s.mine)
        assertTrue(s.error != null && !s.signedOut)
        assertNull(settings.getStringOrNull(TimetableRepository.KEY))
    }

    @Test fun serverErrorWithoutACopyKeepsTheMessage() = runTest {
        script.answer(500, """{"error":{"code":"internal","message":"Сервер қатесі"}}""")
        repo.refresh()
        val s = repo.state.value
        assertNull(s.mine)
        assertEquals("Сервер қатесі", s.error?.message)
        assertTrue(s.loaded && !s.loading)
    }

    @Test fun brokenJsonIsABadShapeNotACrash() = runTest {
        script.answer(body = "<html>")
        repo.refresh()
        assertEquals("bad_shape", repo.state.value.error?.code)
        assertFalse(repo.state.value.signedOut)
    }

    @Test fun apiWritesUseTheDocumentedBodies() = runTest {
        val api = TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), script.engine))
        script.answer(body = """{"ok":true}""")
        api.follow(FollowMode.Group, 901, true)
        script.answer(body = """{"ok":true}""")
        api.follow(FollowMode.Hidden)
        script.answer(body = """{"ok":true}""")
        api.setSubgroup(900, "python", "B")
        script.answer(body = """{"group":{"id":41,"name":"ВТ-21-1","role":"member"}}""")
        val g = api.join(" abcd-efgh ")
        val r = script.requests
        assertEquals("PUT", r[0].method.value)
        assertEquals("$base/api/katu-timetable/follow", r[0].url.toString())
        assertEquals("""{"mode":"group","group_id":901,"notify":true}""", r[0].text())
        assertEquals("""{"mode":"hidden"}""", r[1].text())
        assertEquals("""{"group_id":900,"subject":"python","subgroup":"B"}""", r[2].text())
        assertEquals(base, r[0].headers["Origin"])
        assertEquals("""{"code":"abcd-efgh"}""", r[3].text())
        assertEquals(41L, g.id)
    }

    @Test fun catalogParses() = runTest {
        script.answer(body = TtFixtures.CATALOG)
        val c = TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), script.engine)).catalog()
        assertEquals(5, c.groups.size)
        assertEquals("$base/api/katu-timetable/catalog", script.requests[0].url.toString())
    }
}
