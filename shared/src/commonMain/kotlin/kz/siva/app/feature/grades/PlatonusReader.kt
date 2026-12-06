package kz.siva.app.feature.grades

import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson

/** what a read of the Platonus snapshot came back with */
sealed interface PlLoad {
    /** the student is not signed in: nothing to read */
    data object SignedOut : PlLoad
    /** the server offers no Platonus (AppConfig.platonus false: platonusConnect and platonusLogin both off): no request */
    data object Off : PlLoad
    /** [fromCache]: the server could not be reached, this is the copy saved on this phone last time */
    data class Ok(val data: PlatonusData, val fromCache: Boolean = false) : PlLoad
    data class Failed(val error: ApiException) : PlLoad
}

/**
 * Reads the student's Platonus snapshot (the gradebook the daily sync keeps, the transcript, the academic calendar) from
 * the same API the website uses. READ ONLY: no sync button, no connect flow (those write; connect Platonus on the
 * website). Like the website's apiRead, an unreachable or failing server shows the copy saved on this phone last time.
 */
/** the code of the [ApiException] [PlatonusReader.term] throws when Platonus is off: no request was made */
const val PLATONUS_OFF = "platonus_off"

class PlatonusReader(
    private val api: Api, private val account: AccountRepository, private val store: GradesStore,
    /** AppConfig.platonus; null = the config is not known (not cached, not reachable): read as off, nothing is asked */
    private val platonusOn: suspend () -> Boolean? = { true },
    /** the account whose data the device holds (SessionJanitor.owner; 0 = not confirmed): the copy is saved for it */
    private val owner: () -> Long = { 0L },
    /** SessionJanitor.epoch: an answer that arrives after the session's data was forgotten is not saved */
    private val epoch: () -> Long = { 0L },
) {

    suspend fun data(): PlLoad {
        when (platonusOn()) {
            true -> {}
            false -> { store.dropPlCache(); return PlLoad.Off }
            null -> return PlLoad.Off
        }
        if (!account.signedIn.value) return PlLoad.SignedOut
        val gen = epoch()
        val uid = owner()
        return try {
            val raw = api.get("/api/me/platonus/data")
            val parsed = ApiJson.decodeFromString(PlatonusData.serializer(), raw)
            if (epoch() == gen && owner() == uid) store.putPlCache(uid, raw)
            PlLoad.Ok(parsed)
        } catch (e: ApiException) {
            if (e.unauthorized) { store.dropPlCache(); return PlLoad.Failed(e) }
            val saved = if (e.offline || e.status >= 500 || e.status == 429) store.plCache(owner()) else null
            val cached = saved?.let { runCatching { ApiJson.decodeFromString(PlatonusData.serializer(), it) }.getOrNull() }
            if (cached != null) PlLoad.Ok(cached, fromCache = true) else PlLoad.Failed(e)
        } catch (e: kotlinx.serialization.SerializationException) {
            PlLoad.Failed(ApiException(502, "bad_response", ""))
        }
    }

    /** another term of the gradebook: read live at most once per 20 s per student, the stored copy otherwise. Behind
        the same gate as [data]: with Platonus off (or not known) nothing is asked. */
    suspend fun term(year: Int, term: Int): GradebookTermResp {
        if (platonusOn() != true) throw ApiException(404, PLATONUS_OFF, "")
        val raw = api.get("/api/me/platonus/gradebook?year=$year&term=$term")
        return ApiJson.decodeFromString(GradebookTermResp.serializer(), raw)
    }
}
