package kz.siva.app.feature.grades

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** with platonusConnect and platonusLogin both off nothing of Platonus is read, and its saved copy goes */
class PlatonusGateTest {
    private val script = Script()
    private val tokens = FakeTokens("tok")
    private val api = Api(tokens, FakeEnv("http://127.0.0.1:8080"), script.engine)
    private val store = GradesStore(MapSettings())

    @Test fun offMeansNoRequestAndNoCache() = runTest {
        store.putPlCache("""{"status":"ok"}""")
        val r = PlatonusReader(api, AccountRepository(api, tokens), store) { false }.data()
        assertEquals(PlLoad.Off, r)
        assertTrue(script.requests.isEmpty())
        assertNull(store.plCache())
    }

    @Test fun unknownConfigReadsAsBefore() = runTest {
        script.answer(200, """{"status":"none","data":{}}""")
        val r = PlatonusReader(api, AccountRepository(api, tokens), store) { null }.data()
        assertTrue(r is PlLoad.Ok || r is PlLoad.Failed)
        assertEquals("/api/me/platonus/data", script.requests.single().url.encodedPath)
    }
}
