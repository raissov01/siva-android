package kz.siva.app.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.testPrefs
import kz.siva.app.net.text
import kz.siva.app.ui.screens.AuthMode
import kz.siva.app.ui.screens.SignInViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

fun await(timeoutMs: Long = 5000, cond: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (!cond()) { check(System.currentTimeMillis() < end) { "timed out" }; Thread.sleep(10) }
}

/** plain JVM: the ViewModel against a scripted server */
@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val script = Script()
    private val tokens = FakeTokens()
    private lateinit var vm: SignInViewModel

    @Before fun up() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = SignInViewModel(AccountRepository(Api(tokens, FakeEnv("http://127.0.0.1:8080"), script.engine), tokens), testPrefs())
    }
    @After fun down() { Dispatchers.resetMain() }

    @Test fun badEmailIsCaughtLocally() {
        vm.submit(AuthMode.LOGIN, "not-an-email", "x", "")
        assertEquals("local", vm.ui.value.errorCode)
        assertEquals(0, script.requests.size)
    }

    @Test fun unverifiedLoginSwitchesToTheCodeScreen() {
        script.answer(403, """{"error":{"code":"email_not_verified","message":"m"}}""")
        vm.submit(AuthMode.LOGIN, "a@b.kz", "password1", "")
        await { !vm.ui.value.busy && script.requests.size == 1 }
        assertEquals(AuthMode.CODE, vm.ui.value.mode)
        assertNotNull(vm.ui.value.info)
        assertTrue(vm.ui.value.resendIn > 0)
    }

    @Test fun registerThenVerifySignsIn() {
        script.answer(body = """{"ok":true,"resendAfter":60}""")
        vm.submit(AuthMode.REGISTER, "new@b.kz", "longpassword", "")
        await { vm.ui.value.mode == AuthMode.CODE && !vm.ui.value.busy }
        script.answer(body = """{"user":{"id":1,"email":"new@b.kz"},"needsConsent":true}""", headers = arrayOf("Set-Cookie" to "sh_session=tok; Path=/"))
        vm.submit(AuthMode.CODE, "", "", "123456")
        await { vm.ui.value.done != null }
        assertTrue(vm.ui.value.done!!.needsConsent)
        assertEquals("tok", tokens.get())
        val verify = script.requests[1].text()
        assertTrue(verify, verify.contains("\"password\":\"longpassword\"") && verify.contains("\"code\":\"123456\""))
    }

    @Test fun wrongPasswordShowsServerText() {
        script.answer(401, """{"error":{"code":"invalid_credentials","message":"Email не құпиясөз қате."}}""")
        vm.submit(AuthMode.LOGIN, "a@b.kz", "wrongpass", "")
        await { vm.ui.value.error != null }
        assertEquals("Email не құпиясөз қате.", vm.ui.value.error)
        assertEquals(AuthMode.LOGIN, vm.ui.value.mode)
    }
}
