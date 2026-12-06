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
class PlatonusReader(
    private val api: Api, private val account: AccountRepository, private val store: GradesStore,
    /** AppConfig.platonus; null = the config is not known (not cached, not reachable): read as before */
    private val platonusOn: suspend () -> Boolean? = { true },
) {

    suspend fun data(): PlLoad {
        if (platonusOn() == false) { store.dropPlCache(); return PlLoad.Off }
        if (!account.signedIn.value) return PlLoad.SignedOut
        return try {
            val raw = api.get("/api/me/platonus/data")
            val parsed = ApiJson.decodeFromString(PlatonusData.serializer(), raw)
            store.putPlCache(raw)
            PlLoad.Ok(parsed)
        } catch (e: ApiException) {
            if (e.unauthorized) { store.dropPlCache(); return PlLoad.Failed(e) }
            val saved = if (e.offline || e.status >= 500 || e.status == 429) store.plCache() else null
            val cached = saved?.let { runCatching { ApiJson.decodeFromString(PlatonusData.serializer(), it) }.getOrNull() }
            if (cached != null) PlLoad.Ok(cached, fromCache = true) else PlLoad.Failed(e)
        } catch (e: kotlinx.serialization.SerializationException) {
            PlLoad.Failed(ApiException(502, "bad_response", ""))
        }
    }

    /** another term of the gradebook: read live at most once per 20 s per student, the stored copy otherwise */
    suspend fun term(year: Int, term: Int): GradebookTermResp {
        val raw = api.get("/api/me/platonus/gradebook?year=$year&term=$term")
        return ApiJson.decodeFromString(GradebookTermResp.serializer(), raw)
    }
}
