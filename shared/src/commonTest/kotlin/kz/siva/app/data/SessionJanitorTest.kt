package kz.siva.app.data

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.MeResp
import kz.siva.app.net.User
import kz.siva.app.platform.WebCookies
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SessionJanitorTest {
    private val tokens = FakeTokens("t")
    private val me = MutableStateFlow<MeResp?>(null)
    private val kv = MapSettings()
    private var account = 0
    private var device = 0
    private val webCleared = mutableListOf<String>()
    private val web = object : WebCookies {
        override fun clearSession(origin: String) {}
        override fun clearAccount(origin: String, token: () -> String?, done: () -> Unit) { webCleared += origin; done() }
        override fun clearAll(origin: String, token: () -> String?, done: () -> Unit) { webCleared += "all:$origin"; done() }
    }
    private val j = SessionJanitor(tokens, me, kv, { "https://s.kz" }, web, listOf({ account++ }), listOf({ device++ }))

    private fun signIn(id: Long, token: String = "t$id") { tokens.set(token); me.value = MeResp(User(id = id)) }

    @Test fun everyEndOfTheSessionClearsTheAccountData() = runTest(UnconfinedTestDispatcher()) {
        backgroundScope.let { j.watch(it) }
        signIn(7)
        assertEquals(7L, j.owner)
        assertEquals(0, account, "signing in clears nothing")
        // a 401, a web page sign-out, /api/me with no user: all end up as no token
        tokens.set(null)
        assertEquals(1, account)
        assertEquals(listOf("https://s.kz"), webCleared)
        assertEquals(0L, j.owner)
        assertEquals(0, device, "study tools and AI chat stay on a plain sign-out")
        signIn(7)
        tokens.set(null)
        assertEquals(2, account)
    }

    @Test fun anotherAccountSigningInClearsTheFirstOnesData() = runTest(UnconfinedTestDispatcher()) {
        j.watch(backgroundScope)
        signIn(7)
        // the web page signed in as someone else, no sign-out in between
        signIn(8, "other")
        assertEquals(1, account)
        assertEquals(8L, j.owner)
    }

    @Test fun anUnknownAccountStateChangesNothing() = runTest(UnconfinedTestDispatcher()) {
        kv.putLong(SessionJanitor.OWNER_KEY, 7)
        me.value = null // /api/me not loaded yet
        j.watch(backgroundScope)
        assertEquals(0, account)
        me.value = MeResp(User(id = 7))
        assertEquals(0, account, "the same owner after a restart")
    }

    @Test fun signedOutAtStartWithAnOwnerLeftClears() = runTest(UnconfinedTestDispatcher()) {
        kv.putLong(SessionJanitor.OWNER_KEY, 7)
        tokens.set(null)
        j.watch(backgroundScope)
        assertEquals(1, account)
        assertEquals(0L, j.owner)
    }

    /**
     * The real stores, as Koin wires them ([SessionCaches]): a plain end of the session forgets only server copies; what
     * exists only on this phone (hand-entered grades, the GPA plan, study notes, the AI chat, the seen marks) stays until
     * the account is deleted.
     */
    @Test fun endOfSessionForgetsServerCopiesOnlyDeletionForgetsTheRest() = runTest(UnconfinedTestDispatcher()) {
        val settings = MapSettings()
        val api = kz.siva.app.net.Api(tokens, kz.siva.app.net.FakeEnv("http://127.0.0.1:8080"), kz.siva.app.net.Script().engine)
        val grades = kz.siva.app.feature.grades.GradesStore(settings)
        val timetable = kz.siva.app.feature.timetable.TimetableRepository(kz.siva.app.feature.timetable.TimetableApi(api),
            object : kz.siva.app.feature.timetable.UserIdSource { override suspend fun userId(): Long? = 7 }, settings, { 0L })
        val live = kz.siva.app.feature.quiz.LiveIdentityStore()
        val socialCache = object : kz.siva.app.feature.social.SocialCache {
            val m = mutableMapOf<String, String>()
            override suspend fun get(key: String) = m[key]
            override suspend fun put(key: String, json: String) { m[key] = json }
            override suspend fun removePrefix(prefix: String) { m.keys.removeAll { it.startsWith(prefix) } }
        }
        val social = kz.siva.app.feature.social.SocialRepository(kz.siva.app.feature.social.SocialApi(api), socialCache, tokens.signedIn,
            dispatcher = UnconfinedTestDispatcher(testScheduler))
        val study = kz.siva.app.feature.study.StudyStore(settings) { 1L }
        val chat = kz.siva.app.feature.ai.SettingsChatStore(settings)
        val caches = kz.siva.app.di.SessionCaches({ timetable }, { grades }, { live }, { social }, { study }, { chat })
        val jj = SessionJanitor(tokens, me, kv, { "https://s.kz" }, web, caches.account, caches.device)

        grades.setPlan(listOf(kz.siva.app.feature.grades.PlanRow("Физика", 5, "A")))
        grades.updateEntry("phys", "Физика", 1L) { it }
        grades.setCustomSubjects(listOf(kz.siva.app.feature.grades.CustomSubject("own1", "Өз пәнім")))
        grades.saveTyped("7:2026:1", mapOf("Физика" to mapOf("rk1|1" to 90.0)))
        grades.putPlCache(7, """{"status":"ok"}""")
        settings.putString(kz.siva.app.feature.timetable.TimetableRepository.KEY, "{}")
        live.save(kz.siva.app.feature.quiz.LiveIdentity("ABC", "nick", "key"))
        social.keepPage("all", kz.siva.app.feature.social.FeedPage())
        social.putSeen(mapOf("p1" to 1L))
        social.setHideSeen(true)
        val t0 = 1L
        assertTrue(study.saveNote(kz.siva.app.feature.study.Note("n1", "s1", kz.siva.app.feature.study.Template.LECTURE, "x", emptyList(), "", "", t0, t0)))
        chat.save(listOf(kz.siva.app.feature.ai.ChatMsg("user", "сәлем")))

        val genBefore = social.generation
        val epochBefore = jj.epoch
        jj.accountData()
        assertTrue(jj.epoch != epochBefore, "cache writers can tell an answer started before the clear")
        // a feed page asked for before the clear and answered after it is not kept
        social.keepPage("all", kz.siva.app.feature.social.FeedPage(), genBefore)
        // server copies: gone
        assertNull(grades.plCache(7))
        assertNull(settings.getStringOrNull(kz.siva.app.feature.timetable.TimetableRepository.KEY))
        assertNull(live.read("ABC"))
        assertTrue(socialCache.m.keys.none { it.startsWith(kz.siva.app.feature.social.SocialKeys.FEED) })
        // the device's own: kept, in the store and on disk
        assertEquals(1, grades.plan.value.size)
        assertEquals(1, kz.siva.app.feature.grades.GradesStore(settings).plan.value.size)
        assertEquals(1, kz.siva.app.feature.grades.GradesStore(settings).scores.value.size)
        assertEquals(1, kz.siva.app.feature.grades.GradesStore(settings).customSubjects.value.size)
        assertTrue(grades.typed("7:2026:1").isNotEmpty())
        assertEquals(1, kz.siva.app.feature.study.StudyStore(settings).notes.value.size)
        assertEquals(1, chat.load().size)
        assertEquals(mapOf("p1" to 1L), social.seen())
        assertTrue(social.hideSeenOn())

        jj.deviceData()
        assertTrue(kz.siva.app.feature.grades.GradesStore(settings).plan.value.isEmpty())
        assertTrue(grades.scores.value.isEmpty())
        assertTrue(grades.typed("7:2026:1").isEmpty())
        assertTrue(kz.siva.app.feature.study.StudyStore(settings).notes.value.isEmpty())
        assertTrue(chat.load().isEmpty())
        assertTrue(social.seen().isEmpty())
        assertFalse(social.hideSeenOn())
    }

    @Test fun deletionAlsoClearsTheDeviceData() {
        kv.putLong(SessionJanitor.OWNER_KEY, 7)
        j.deviceData()
        assertEquals(1, account)
        assertEquals(1, device)
        assertEquals(listOf("all:https://s.kz"), webCleared, "all of the site's web data, once")
        assertEquals(0L, j.owner)
    }
}
