package kz.siva.app.feature.timetable

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson

/** Who is signed in: the account id, or null when nobody is. Throws [ApiException] when it cannot be confirmed (offline):
    the device copy is then shown for the account it was saved for. */
interface UserIdSource { suspend fun userId(): Long? }

/** What the screens see of the student's groups. */
data class MineState(
    /** the answer (fresh, or the device copy while the refresh failed); null: nothing yet */
    val mine: Mine? = null,
    /** when [mine] was fetched (ms since epoch), 0 = unknown */
    val savedAt: Long = 0,
    val loading: Boolean = false,
    /** the last refresh failed: [mine] (if any) is the device copy */
    val error: ApiException? = null,
    val signedOut: Boolean = false,
    /** a refresh has finished at least once (the first paint should not flash «empty») */
    val loaded: Boolean = false,
) {
    val stale get() = error != null && mine != null
}

/**
 * GET /api/groups/mine with a device copy, like lib/groupstore.ts: the last good answer is kept in the settings (a JSON
 * blob with the account it belongs to), shown at once and whenever the refresh fails (offline), dropped on sign-out
 * and never shown to another account.
 */
class TimetableRepository(
    private val api: TimetableApi,
    private val user: UserIdSource,
    private val settings: Settings,
    private val now: () -> Long,
    /** a session token exists (cheap, no network): lets the device copy show while the account is being confirmed */
    private val signedIn: () -> Boolean = { true },
    /** SessionJanitor.epoch: an answer that arrives after the session's data was forgotten is neither saved nor shown */
    private val epoch: () -> Long = { 0L },
) {
    private val lock = Mutex()
    /** the account the in-memory state belongs to: another account signing in never sees it */
    private var stateUid: Long? = null
    private val _state = MutableStateFlow(MineState())
    val state: StateFlow<MineState> = _state.asStateFlow()

    private fun readSnapshot(): MineSnapshot? {
        val raw = settings.getStringOrNull(KEY) ?: return null
        return runCatching { ApiJson.decodeFromString(MineSnapshot.serializer(), raw) }.getOrNull()
    }

    /** the device copy of [uid], if any; another account's copy is dropped */
    private fun readCache(uid: Long): MineSnapshot? {
        val snap = readSnapshot()
        if (snap == null || snap.uid != uid) { settings.remove(KEY); return null }
        return snap
    }

    private fun writeCache(uid: Long, mine: Mine, at: Long) {
        runCatching { settings.putString(KEY, ApiJson.encodeToString(MineSnapshot.serializer(), MineSnapshot(1, uid, at, mine))) }
    }

    /** the groups again from the server; keeps (and marks) the device copy when that fails */
    suspend fun refresh(): Unit = lock.withLock {
        _state.update { it.copy(loading = true) }
        if (_state.value.mine == null && signedIn()) readSnapshot()?.let { c -> _state.update { it.copy(mine = c.mine, savedAt = c.savedAt) } }
        val uid = try { user.userId() } catch (e: ApiException) {
            // cannot confirm the session (offline): the device copy of the account that saved it, marked as a copy
            val snap = readSnapshot()
            _state.value = MineState(mine = snap?.mine, savedAt = snap?.savedAt ?: 0, error = e, loaded = true)
            return@withLock
        }
        if (uid == null) {
            settings.remove(KEY)
            stateUid = null
            _state.value = MineState(signedOut = true, loaded = true)
            return@withLock
        }
        if (stateUid != uid) { stateUid = uid; _state.value = MineState(loading = true) }
        if (_state.value.mine == null) readCache(uid)?.let { c -> _state.update { it.copy(mine = c.mine, savedAt = c.savedAt) } }
        try {
            val gen = epoch()
            val m = api.mine()
            if (epoch() != gen) { _state.value = MineState(); return@withLock }
            val at = now()
            writeCache(uid, m, at)
            _state.value = MineState(mine = m, savedAt = at, loaded = true)
        } catch (e: ApiException) {
            if (e.unauthorized) {
                settings.remove(KEY)
                stateUid = null
                _state.value = MineState(signedOut = true, loaded = true)
            } else {
                _state.update { it.copy(loading = false, error = e, loaded = true, signedOut = false) }
            }
        }
    }

    /** sign-out elsewhere in the app: forget everything */
    fun clear() {
        settings.remove(KEY)
        stateUid = null
        _state.value = MineState()
    }

    companion object { const val KEY = "tt.mine.v1" }
}
