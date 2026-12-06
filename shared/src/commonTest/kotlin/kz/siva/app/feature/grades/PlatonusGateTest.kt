package kz.siva.app.feature.grades

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kz.siva.app.net.ApiException
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** with platonusConnect and platonusLogin both off nothing of Platonus is read, and its saved copy goes */
class PlatonusGateTest {
    private val script = Script()
    private val tokens = FakeTokens("tok")
    private val api = Api(tokens, FakeEnv("http://127.0.0.1:8080"), script.engine)
    private val store = GradesStore(MapSettings())

    @Test fun offMeansNoRequestAndNoCache() = runTest {
        store.putPlCache(7, """{"status":"ok"}""")
        val r = PlatonusReader(api, AccountRepository(api, tokens), store, { false }, { 7L }).data()
        assertEquals(PlLoad.Off, r)
        assertTrue(script.requests.isEmpty())
        assertNull(store.plCache(7))
    }

    /** the config is not known (not cached, the server slow or away): nothing of Platonus is asked */
    @Test fun unknownConfigReadsAsOff() = runTest {
        val r = PlatonusReader(api, AccountRepository(api, tokens), store, { null }, { 7L }).data()
        assertEquals(PlLoad.Off, r)
        assertTrue(script.requests.isEmpty())
    }

    @Test fun anotherTermIsBehindTheSameGate() = runTest {
        for (on in listOf<Boolean?>(false, null)) {
            val e = assertFailsWith<ApiException> { PlatonusReader(api, AccountRepository(api, tokens), store, { on }, { 7L }).term(2026, 1) }
            assertEquals(PLATONUS_OFF, e.code)
        }
        assertTrue(script.requests.isEmpty())
    }

    /** the saved copy belongs to the account it was read for; offline, another account never gets it */
    @Test fun theCopyIsBoundToTheAccount() = runTest {
        var owner = 7L
        val reader = PlatonusReader(api, AccountRepository(api, tokens), store, { true }, { owner })
        script.answer(200, OK)
        assertTrue(reader.data() is PlLoad.Ok)
        assertEquals(OK, store.plCache(7))
        script.fail()
        assertEquals(PlLoad.Ok(kz.siva.app.net.ApiJson.decodeFromString(PlatonusData.serializer(), OK), fromCache = true), reader.data())
        owner = 8
        script.fail()
        assertTrue(reader.data() is PlLoad.Failed)
        assertNull(store.plCache(7), "another account's copy is dropped on read")
    }

    /** the janitor ran while the request was on its way (sign-out, a 401 elsewhere): the answer is not saved */
    @Test fun anAnswerArrivingAfterTheSessionWasClearedIsNotSaved() = runTest {
        var epoch = 0L
        val engine = MockEngine { _ -> epoch++; respond(OK, HttpStatusCode.OK) }
        val api2 = Api(tokens, FakeEnv("http://127.0.0.1:8080"), engine)
        val r = PlatonusReader(api2, AccountRepository(api2, tokens), store, { true }, { 7L }, { epoch }).data()
        assertTrue(r is PlLoad.Ok, "the screen still gets what it asked for")
        assertNull(store.plCache(7))
    }

    /** no confirmed account yet (owner 0): nothing is saved, so no copy can be read by whoever is confirmed later */
    @Test fun noOwnerNoCopy() = runTest {
        script.answer(200, OK)
        PlatonusReader(api, AccountRepository(api, tokens), store, { true }, { 0L }).data()
        store.putPlCache(0, OK)
        assertNull(store.plCache(0))
    }

    /** the session calculator says it is not available, not «no grades this term» or «connect Platonus» */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun sessionCalculatorIsNeutralWhenOff() {
        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.UnconfinedTestDispatcher())
        try {
            val vm = SessionCalcViewModel(store, PlatonusReader(api, AccountRepository(api, tokens), store, { false }), AccountRepository(api, tokens))
            assertEquals(CalcState.Off, vm.state.value)
            assertTrue(script.requests.isEmpty())
        } finally { kotlinx.coroutines.Dispatchers.resetMain() }
    }

    private companion object { const val OK = """{"status":"none","data":{}}""" }
}
