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
        override fun clearAll(origin: String) { webCleared += origin }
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

    @Test fun deletionAlsoClearsTheDeviceData() {
        kv.putLong(SessionJanitor.OWNER_KEY, 7)
        j.deviceData()
        assertEquals(1, account)
        assertEquals(1, device)
        assertEquals(0L, j.owner)
    }
}
