package kz.siva.app.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kz.siva.app.net.MeResp
import kz.siva.app.net.TokenStore
import kz.siva.app.platform.WebCookies

/**
 * The ONE place that forgets an account's data on this device, whatever ended the session: «Шығу» in the app, a
 * sign-out inside a web page (its sh_session written back as none), any 401, /api/me answering no user, or a
 * different account signing in. It remembers the account whose data the device holds ([OWNER_KEY]); when the session
 * is gone, or another account shows up, [accountData] runs: the account's server copies ([kz.siva.app.di.SessionCaches]:
 * official timetable, the Platonus gradebook copy, quiz live-room identities, the student feed pages) and the web views'
 * session. Kept on a plain sign-out, as on the site: everything made on this phone and stored nowhere else (the grades
 * sheet, GPA plan, study notes and cards, the AI chat history). [deviceData] (account deletion) forgets those as well.
 */
class SessionJanitor(
    private val tokens: TokenStore,
    private val me: kotlinx.coroutines.flow.StateFlow<MeResp?>,
    private val kv: Settings,
    private val origin: () -> String,
    private val web: WebCookies,
    /** the account's caches, cleared on every end of a session */
    private val accountCaches: List<() -> Unit>,
    /** the device-only study and chat data, cleared only when the account is deleted */
    private val deviceCaches: List<() -> Unit>,
    /** the in-app web views: torn down before the site's data is cleared, built again after ([kz.siva.app.ui.web.WebViews]) */
    private val webViews: kz.siva.app.platform.WebGate = kz.siva.app.platform.WebGate.Direct,
) {
    /** the account id whose data the device holds; 0 = none (or not confirmed yet) */
    val owner: Long get() = kv.getLong(OWNER_KEY, 0L)

    /**
     * Bumped each time an account's data is forgotten. A cache writer reads it before its request and writes the answer
     * only if it is unchanged after: an answer that arrives after a sign-out (or an account switch) is not put back.
     */
    @kotlin.concurrent.Volatile var epoch: Long = 0L
        private set

    /** follows the session until [scope] ends; the current state is checked at once */
    fun watch(scope: CoroutineScope) {
        scope.launch {
            combine(tokens.signedIn, me) { signedIn, m -> if (!signedIn) 0L else m?.user?.id?.takeIf { it > 0 } }
                .distinctUntilChanged()
                .collect { id -> if (id != null) seen(id) }
        }
    }

    /** the session now belongs to [id] (0 = signed out): another owner's data goes first */
    fun seen(id: Long) {
        val was = owner
        if (was != 0L && was != id) accountData()
        if (was != id) kv.putLong(OWNER_KEY, id)
    }

    /** an account's data: its caches and what the site's own sign-out forgets in the web views; the session held at
        the end of the clear (another account's, after a switch) is put back */
    fun accountData() {
        epoch++
        for (c in accountCaches) runCatching { c() }
        val o = origin()
        webViews.clear { done -> web.clearAccount(o, { tokens.get() }, done) }
    }

    /** account deletion: the account's caches, the study tools and the AI chat history, all of the site's web data */
    fun deviceData() {
        epoch++
        for (c in accountCaches) runCatching { c() }
        for (c in deviceCaches) runCatching { c() }
        val o = origin()
        webViews.clear { done -> web.clearAll(o, { tokens.get() }, done) }
        kv.remove(OWNER_KEY)
    }

    companion object { const val OWNER_KEY = "session.owner" }
}
