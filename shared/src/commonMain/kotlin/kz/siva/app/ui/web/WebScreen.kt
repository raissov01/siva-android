package kz.siva.app.ui.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.tr
import kz.siva.app.net.Api
import kz.siva.app.net.LText
import kz.siva.app.net.TokenStore
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.koinInject

/**
 * The state one in-app web view shares with the native shell: what it shows (loading, error, title, history) and the
 * commands the shell sends it (back, reload). The platform view sets [navigator] and updates the fields. It lives in a
 * [WebHolder] together with the view, so both outlast a tab switch or a rotation.
 */
class WebState(val url: String) {
    var loading by mutableStateOf(true)
    var progress by mutableStateOf(0f)
    /** a failed main-frame load (offline, DNS, 5xx): the view is replaced by a retry screen */
    var error by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
    var canGoBack by mutableStateOf(false)
    /** bumped by [reload] after an error: the platform view reloads the current page */
    var reloadTick by mutableStateOf(0)

    /** the first load was started: a kept view is not loaded again when its screen comes back */
    internal var started = false
    /** the [reloadTick] the view has acted on */
    internal var reloadDone = 0
    /** the sh_session the view's cookie store holds: put there by the app, or seen after a page load */
    internal var webToken: String? = null

    internal var navigator: WebNavigator? = null

    /** one step back in the page's own history; false when there is none (the shell pops the screen then) */
    fun goBack(): Boolean {
        val n = navigator ?: return false
        if (!n.canGoBack()) return false
        n.goBack(); return true
    }

    fun reload() { error = null; loading = true; reloadTick++ }

    /**
     * After a page load the view's cookie store holds [now] as sh_session: true = a change made by the page (signed in,
     * out, or as someone else), to be written to the app. While the site's data is being cleared ([WebViews.clearing])
     * the cookie may be missing for a moment: that is never read as a sign-out.
     */
    internal fun cookieSeen(now: String?, clearing: Boolean = WebViews.clearing): Boolean {
        if (clearing || now == webToken) return false
        webToken = now
        return true
    }

    /**
     * The app's token changed while the view is alive (native sign-in, sign-out): what to do with the view's cookie.
     * null = nothing; false = put the new value quietly (a refreshed session); true = put it and reload (signed in or out).
     */
    internal fun tokenChange(appToken: String?): Boolean? {
        if (!started || appToken == webToken) return null
        val reload = (appToken == null) != (webToken == null)
        webToken = appToken
        return reload
    }
}

/** one sign-in per widget: its script and its frame arrive together */
internal const val SIGN_IN_DEBOUNCE_MS = 3000L

internal interface WebNavigator { fun canGoBack(): Boolean; fun goBack() }

/**
 * Keeps one web view (and its [WebState]) for a back-stack entry: typed text and in-page history survive a tab switch
 * (Navigation saves the tab's entry with its ViewModelStore) and a rotation. The platform view puts itself in [view]
 * and its teardown in [release]; [onCleared] runs it when the entry is popped for good.
 */
class WebHolder : ViewModel() {
    internal var state: WebState? = null
    internal var view: Any? = null
    /** objects the view only references weakly (iOS delegates) */
    internal var keep: List<Any> = emptyList()
    internal var release: (() -> Unit)? = null
    /** bumped by [reset]: the screen takes a new [WebState] and builds a new view */
    var generation by mutableStateOf(0)
        private set

    init { WebViews.add(this) }

    fun stateFor(url: String): WebState = state?.takeIf { it.url == url } ?: WebState(url).also { drop(); state = it }

    private fun drop() { release?.invoke(); release = null; view = null; keep = emptyList() }

    /** the view and its page go (no script of it runs any more); the screen builds a fresh one when shown */
    internal fun reset() { drop(); state = null; generation++ }

    override fun onCleared() { drop(); state = null; WebViews.remove(this) }
}

/**
 * The in-app web views alive now (every [WebHolder], shown or kept for a back-stack entry) and the gate a clear of the
 * site's data goes through ([kz.siva.app.platform.WebGate]): first every view is destroyed with its page, so no script
 * of the old session writes its state back; then the clear runs; until it calls `done`, [clearing] is true and no web
 * view is built or loaded. Main thread only.
 */
object WebViews : kz.siva.app.platform.WebGate {
    private val holders = mutableListOf<WebHolder>()
    private var running = 0
    /** a clear of the site's data is running: web screens wait (no view, no load, no cookie read) */
    var clearing by mutableStateOf(false)
        private set

    internal fun add(h: WebHolder) { holders += h }
    internal fun remove(h: WebHolder) { holders -= h }

    override fun clear(run: (done: () -> Unit) -> Unit) {
        running++
        clearing = true
        for (h in holders.toList()) h.reset()
        var finished = false
        var fallback: kotlinx.coroutines.Job? = null
        val done: () -> Unit = {
            if (!finished) {
                finished = true
                fallback?.cancel()
                running--
                if (running == 0) clearing = false
            }
        }
        // a platform cookie callback that never fires (WKHTTPCookieStore without a live WKWebView) must not leave the web screens waiting for good
        fallback = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            kotlinx.coroutines.delay(CLEAR_FALLBACK_MS)
            done()
        }
        run(done)
    }

    internal const val CLEAR_FALLBACK_MS = 10_000L
}

/** what the platform view needs to know about the site, and where its navigations lead */
class WebSession(
    /** the site origin, e.g. https://studenthub.studywithraissov.com */
    val origin: String,
    /** the page's sh_session changed (signed in or out inside the web view): store it in the app */
    val onToken: (String?) -> Unit,
    /** a link to another host or app: opened by the system, when its scheme is allowed ([WebLinks.canOpenOutside]) */
    private val openUrl: (String) -> Unit,
    /** the site's sign-in entry was asked for: the native sign-in screen */
    val onSignIn: () -> Unit,
    val lang: String,
    /** a same-site main-frame page other than [startPath] (path + query): true = the shell opened it natively, drop it */
    private val onNative: (String) -> Boolean = { false },
    /** the page this view was opened with: never handed back to the shell (no loop) */
    private val startPath: String = "",
    /** the app's profile, written into the site's device state before the page reads it ([WebLinks.prefsJs]) */
    val profile: WebLinks.WebProfile = WebLinks.WebProfile(),
    /** the app's onboarding was done: the site does not open its own onboarding sheet */
    val onboarded: Boolean = false,
    /** the app holds a session now (read on any thread) */
    private val signedIn: () -> Boolean = { false },
    /** a clock in ms, for [askSignIn]'s debounce */
    private val now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) {
    private var askedAt = Long.MIN_VALUE / 2

    /**
     * The site's Telegram sign-in widget is starting (its script or its oauth.telegram.org frame): the page opened its
     * sign-in sheet. The widget cannot sign in inside a web view (its popup and the session would land in the system
     * browser), so a signed-out student gets the app's native sign-in, as for Google; the page reloads signed in when
     * they come back. Signed in, the widget only links Telegram to the account, which the app cannot do: dropped.
     * The script and the frame of one widget come within moments of each other: asked once.
     */
    fun askSignIn() {
        if (signedIn()) return
        val t = now()
        if (t - askedAt < SIGN_IN_DEBOUNCE_MS) return
        askedAt = t
        onSignIn()
    }

    val host: String get() = WebLinks.hostOf(origin)
    val secure: Boolean get() = origin.startsWith("https://")

    /** a frame of the site itself (its securityOrigin host and scheme): only those may raise a JS alert, confirm or prompt panel */
    fun isOwnFrame(host: String?, scheme: String?): Boolean =
        !host.isNullOrEmpty() && host.equals(this.host, ignoreCase = true) && scheme.equals(if (secure) "https" else "http", ignoreCase = true)

    fun openOutside(url: String) { if (WebLinks.canOpenOutside(url)) openUrl(url) }

    /**
     * THE decision for a navigation the view is about to make: true = load it in the view. A frame of the page (iframe)
     * loads ordinary web content and is never sent outside; the main frame keeps the site's own pages, sends the
     * site's Google sign-in and (any frame) its Telegram login widget to the native screen, and hands everything else
     * to the system ([mayOpenOutside] false: only dropped).
     */
    fun route(url: String, mainFrame: Boolean, mayOpenOutside: Boolean = true): Boolean {
        if (WebLinks.isGoogleStart(url, origin)) {
            if (mainFrame && WebLinks.isSignInEntry(url, origin)) onSignIn()
            return false
        }
        if (WebLinks.isTelegramLogin(url)) { askSignIn(); return false }
        if (!mainFrame) return WebLinks.frameMayLoad(url)
        if (WebLinks.staysInside(url, origin)) {
            val p = WebLinks.pathOf(url)
            return p == null || p == startPath || !onNative(p)
        }
        if (mayOpenOutside) openOutside(url)
        return false
    }
}

/** URL rules shared by both platforms. Pure. */
object WebLinks {
    /** scheme + host + port of an absolute hierarchical URL, lower-cased, the port made explicit */
    data class Origin(val scheme: String, val host: String, val port: Int)

    private fun defaultPort(scheme: String) = when (scheme) { "https" -> 443; "http" -> 80; else -> -1 }

    /** the URL's scheme, lower-cased ("" when it has none) */
    fun schemeOf(url: String): String {
        val s = url.trim().substringBefore(':', "")
        val ok = s.isNotEmpty() && s[0].isLetter() && s.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
        return if (ok) s.lowercase() else ""
    }

    /**
     * The origin of an http(s) URL, or null when it is not one or cannot be trusted: any userinfo
     * (https://site:x@evil.tld/ is evil.tld to the browser), an empty or malformed host or port. The authority ends at
     * the first '/', '?', '#' or '\' (browsers read a backslash as '/' in http(s) URLs).
     */
    fun originOf(url: String): Origin? {
        val u = url.trim()
        val scheme = schemeOf(u)
        if (scheme != "http" && scheme != "https") return null
        val rest = u.substring(scheme.length + 1)
        if (!rest.startsWith("//")) return null
        val afterSlashes = rest.substring(2)
        val end = afterSlashes.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }.let { if (it < 0) afterSlashes.length else it }
        val authority = afterSlashes.substring(0, end)
        if (authority.isEmpty() || '@' in authority) return null
        val host: String
        val portText: String?
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            host = authority.substring(0, close + 1)
            val tail = authority.substring(close + 1)
            portText = if (tail.isEmpty()) null else if (tail.startsWith(":")) tail.substring(1) else return null
        } else {
            host = authority.substringBefore(':')
            portText = if (':' in authority) authority.substringAfter(':') else null
        }
        if (host.isEmpty()) return null
        val port = when {
            portText == null || portText.isEmpty() -> defaultPort(scheme)
            portText.all { it in '0'..'9' } && portText.length <= 5 -> portText.toInt().takeIf { it in 1..65535 } ?: return null
            else -> return null
        }
        return Origin(scheme, host.lowercase(), port)
    }

    /** path + query of an http(s) URL ("/quiz/s/ab?x=1"; "/" when it has none), no fragment; null when not http(s) */
    fun pathOf(url: String): String? {
        if (originOf(url) == null) return null
        val afterSlashes = url.trim().substringAfter("//")
        val i = afterSlashes.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }
        val rest = if (i < 0) "" else afterSlashes.substring(i).substringBefore('#')
        return when {
            rest.isEmpty() -> "/"
            rest.startsWith("?") -> "/$rest"
            else -> rest
        }
    }

    /** the host of the site's base URL, for its host-only cookie ("" when the base URL is not http(s)) */
    fun hostOf(url: String): String = originOf(url)?.host?.removePrefix("[")?.removeSuffix("]") ?: ""

    /**
     * A page of the site stays in the web view: exactly the base URL's scheme, host and port (so https only, except a
     * local http debug backend), no userinfo. about:blank stays (an empty frame); blob: only when made by the site itself.
     * Everything else (other hosts, other ports, http on an https site, data:, javascript:, tel:, intent:) does not.
     */
    fun staysInside(url: String, base: String): Boolean {
        val site = originOf(base) ?: return false
        return when (schemeOf(url)) {
            "about" -> url.trim().lowercase().let { it == "about:blank" || it.startsWith("about:blank#") || it.startsWith("about:blank?") }
            "blob" -> originOf(url.trim().substring(5)) == site
            "http", "https" -> originOf(url) == site
            else -> false
        }
    }

    /** schemes a link may hand to the phone (the system browser, mail, dialer, maps); intent:, file:, custom ones are dropped */
    private val OUTSIDE_SCHEMES = setOf("https", "http", "mailto", "tel", "geo")

    /** a link that leaves the web view may be opened by the system: an allowed scheme, and an http(s) URL with a sound origin */
    fun canOpenOutside(url: String): Boolean {
        val scheme = schemeOf(url)
        if (scheme !in OUTSIDE_SCHEMES) return false
        return if (scheme == "http" || scheme == "https") originOf(url) != null else true
    }

    /** the site's Google sign-in entry (lib/account.ts googleStartUrl), not with link=1 (attaching Google to an account) */
    const val GOOGLE_START = "/api/auth/google/start"

    /** a navigation to the site's [GOOGLE_START] (any query): it never loads inside the web view */
    fun isGoogleStart(url: String, base: String): Boolean {
        val site = originOf(base) ?: return false
        if (originOf(url) != site) return false
        val a = url.trim().substringAfter("//")
        val i = a.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val path = if (i < 0) "" else a.substring(i).substringBefore('#').substringBefore('?')
        return path.trimEnd('/') == GOOGLE_START
    }

    /**
     * A navigation to the site's own sign-in entry: Google refuses embedded web views and the session would land in the
     * system browser, so the app's native sign-in opens instead. The site has no sign-in page (its sign-in is a sheet
     * inside the page, /welcome is the public landing); the only URL that starts a sign-in is [GOOGLE_START] without
     * link=1 (link=1 attaches Google to a signed-in account, which the app cannot do: that navigation is just dropped).
     */
    fun isSignInEntry(url: String, base: String): Boolean =
        isGoogleStart(url, base) && url.substringBefore('#').substringAfter('?', "").split('&').none { it == "link=1" }

    /**
     * The absolute URL of a media file of the API itself, for a client that sends the session cookie: [path] is
     * relative ('/api/quiz/media/ab.jpg') or absolute on exactly [base]'s scheme, host and port, and its path lies
     * under [prefix] with no '..' segment, backslash or percent-escape (nothing the server could resolve elsewhere).
     * null for anything else: such a URL is not fetched at all, so the cookie never goes to another host.
     */
    fun ownMediaUrl(path: String, base: String, prefix: String): String? {
        val site = originOf(base) ?: return null
        val p = path.trim()
        val abs = when {
            p.startsWith("//") || p.startsWith("/\\") -> return null
            p.startsWith("/") -> base.trimEnd('/') + p
            else -> p
        }
        if (originOf(abs) != site) return null
        val pathname = pathOf(abs)?.substringBefore('?') ?: return null
        if (!pathname.startsWith(prefix) || pathname.length == prefix.length) return null
        if ('\\' in pathname || '%' in pathname || pathname.split('/').any { it == ".." || it == "." }) return null
        return abs
    }

    /** the Telegram Login Widget's script (lib/account.ts LoginWidget) */
    const val TELEGRAM_WIDGET = "https://telegram.org/js/telegram-widget.js"

    /**
     * A load of the Telegram Login Widget: its script (telegram.org/js/telegram-widget.js), its button frame and its
     * sign-in popup (any page of oauth.telegram.org). Only https, a sound origin, the exact hosts.
     */
    fun isTelegramLogin(url: String): Boolean {
        val o = originOf(url) ?: return false
        if (o.scheme != "https" || o.port != 443) return false
        if (o.host == "oauth.telegram.org") return true
        return o.host == "telegram.org" && pathOf(url)?.substringBefore('?')?.trimEnd('/') == "/js/telegram-widget.js"
    }

    /** a sub-frame (iframe) may load the web's ordinary content schemes; it is never sent outside */
    fun frameMayLoad(url: String): Boolean = schemeOf(url) in setOf("https", "http", "about", "blob", "data")

    /**
     * What the site's own sign-out forgets on the device (lib/account.ts clearLocalSession → forget, publishCookieOwner(0);
     * lib/tickets.ts TICKETS_KEY, lib/offline.ts READ_PREFIX, COOKIE_OWNER), as a fixed script for a page of the site
     * origin: the saved reads 'siva.read.*', the tickets 'studenthub.tickets', the cookie-owner mark set to '0'. The
     * site's device state ('studenthub.v1', IndexedDB 'studenthub-study') is not touched. Nothing is pasted into it.
     */
    const val ACCOUNT_CLEAR_JS =
        "(function(){try{var ls=window.localStorage,k=[],i,n;for(i=0;i<ls.length;i++){n=ls.key(i);" +
            "if(n&&n.indexOf('siva.read.')===0)k.push(n);}k.push('studenthub.tickets');" +
            "for(i=0;i<k.length;i++)ls.removeItem(k[i]);ls.setItem('studenthub.cookieOwner','0');}catch(e){}})();"

    /** the empty document of the site origin [ACCOUNT_CLEAR_JS] runs in (loaded with the origin as its base URL, no request) */
    const val BLANK_HTML = "<!doctype html><meta charset=utf-8><title></title>"

    /** the value of sh_session in a Cookie header line ("a=1; sh_session=xyz; b=2"), null when absent or empty */
    fun sessionOf(cookieHeader: String?): String? = cookieHeader?.split(';')?.map { it.trim() }
        ?.firstOrNull { it.startsWith(Api.COOKIE + "=") }?.removePrefix(Api.COOKIE + "=")?.takeIf { it.isNotEmpty() }

    /** the Set-Cookie line the web view gets before loading: host-only, Secure on https, like the server's own */
    fun cookieLine(token: String?, secure: Boolean): String =
        if (token.isNullOrEmpty()) "${Api.COOKIE}=; Path=/; Max-Age=0" + (if (secure) "; Secure" else "")
        else "${Api.COOKIE}=$token; Path=/; HttpOnly; SameSite=Lax" + (if (secure) "; Secure" else "")

    /** hides the site's own chrome (header, tab bar, laptop sidebar, install hint): the native shell draws its own */
    const val HIDE_CHROME_CSS =
        "header.top,nav.tabbar,aside.sidenav,.install-chip,#installHint{display:none!important}" +
            ":root{--nav-h:0px!important}"

    /** idempotent: adds (once) a <style id=siva-app> with [HIDE_CHROME_CSS] */
    val HIDE_CHROME_JS = """
        (function(){try{var d=document;if(d.getElementById('siva-app'))return;var s=d.createElement('style');s.id='siva-app';
        s.textContent='$HIDE_CHROME_CSS';(d.head||d.documentElement).appendChild(s);d.documentElement.setAttribute('data-siva-app','1');}catch(e){}})();
    """.trimIndent()

    /** what a web view reports as the title of a page without <title>: its address, often without the scheme */
    private val ADDRESS_TITLE = Regex("""^[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+(:\d+)?([/?#]\S*)?$|^[A-Za-z0-9.-]+:\d+([/?#]\S*)?$""")

    /**
     * The profile fields of the site's device state (AppState.profile in lib/types.ts) that the app keeps too:
     * the name, the matching category (StaticData.SPECS key, the site's SPECS), the course and the city
     * (StaticData.CITIES key). The university is not there: the site keeps it in the account only (PATCH /api/me).
     */
    data class WebProfile(val name: String = "", val spec: String = "", val course: Int = 0, val city: String = "") {
        /** the fields the app has a value for; an empty one is left out, so it never replaces what the site holds */
        fun json(): JsonObject = buildJsonObject {
            name.trim().takeIf { it.isNotEmpty() }?.let { put("name", it.take(80)) }
            spec.takeIf { it.isNotEmpty() }?.let { put("spec", it) }
            course.takeIf { it in 1..6 }?.let { put("course", it) }
            city.takeIf { it.isNotEmpty() }?.let { put("city", it) }
        }
    }

    /**
     * A JSON value as a JS expression that is safe inside an inline <script>: JSON is valid JS, and the characters
     * that could end the script element or a JS line (<, >, &, U+2028, U+2029) only ever occur inside JSON strings,
     * where their \u escapes mean the same.
     */
    fun jsValue(e: JsonElement): String = buildString {
        for (ch in e.toString()) when (ch) {
            '<' -> append("\\u003c")
            '>' -> append("\\u003e")
            '&' -> append("\\u0026")
            ' ' -> append("\\u2028")
            ' ' -> append("\\u2029")
            else -> append(ch)
        }
    }

    /**
     * The app's language, theme and profile as the site's own device state (localStorage 'studenthub.v1', merged by
     * the site over its defaults): without it the page takes the phone's language (a Russian-locale phone shows a
     * Kazakh app's pages in Russian), its light theme, and asks again for what the app's onboarding already asked
     * («Менің жолым» wants the course). Meant for document start, before the site reads the state, so it runs on every
     * page load. Only these fields are touched, and `onboarded` is only ever set to true.
     *
     * The profile rule: the site's value wins, the app's only fills a blank. Both sides keep the profile on the device
     * only (the site's 'studenthub.v1', the app's Prefs; neither is the server's copy, which the site itself only ever
     * uses to fill empty device fields: lib/platonus-view.ts profileFill), and a course or city the student changes on a
     * site page lives only in the site's state: written over on every load, it would revert at once. So a profile
     * field is written only where the site holds nothing (absent, null, '' or a course of 0, the site's defaults), and
     * a field the app has no value for is never written. The profile goes in as JSON ([jsValue]), never pasted into the script as
     * text; a legacy 'studygo.v1' state is carried over the way the site itself reads it.
     */
    fun prefsJs(lang: String, dark: Boolean, profile: WebProfile = WebProfile(), onboarded: Boolean = false): String {
        val l = if (lang in setOf("kk", "ru", "en")) lang else "kk"
        val t = if (dark) "dark" else "light"
        return "(function(){try{var k='studenthub.v1',ls=window.localStorage,raw=ls.getItem(k)||ls.getItem('studygo.v1'),s={};" +
            "try{s=JSON.parse(raw||'{}')||{};}catch(e){s={};}if(typeof s!=='object'||Array.isArray(s))s={};" +
            "var ch=!ls.getItem(k),p=" + jsValue(profile.json()) + ",q=s.profile;" +
            "if(s.lang!=='$l'){s.lang='$l';ch=true;}if(s.theme!=='$t'){s.theme='$t';ch=true;}" +
            (if (onboarded) "if(s.onboarded!==true){s.onboarded=true;ch=true;}" else "") +
            "if(!q||typeof q!=='object'||Array.isArray(q))q={};" +
            "for(var f in p){var v=q[f];if(v===undefined||v===null||v===''||v===0){q[f]=p[f];ch=true;}}" +
            "if(ch){s.profile=q;ls.setItem(k,JSON.stringify(s));}}catch(e){}})();"
    }

    /**
     * A first document of the site's origin that writes [prefsJs] and goes on to [url] in place (location.replace, so
     * it leaves no history entry). For a web view without a document-start script (Android WebView without
     * androidx.webkit): loaded with the site origin as its base URL, it may write the site's localStorage before any of
     * the site's own scripts run. [url] is quoted as a JS string with every character outside [A-Za-z0-9/:.?=&%_~-]
     * escaped, so no URL can close the string or the <script>.
     */
    fun bootHtml(url: String, lang: String, dark: Boolean, profile: WebProfile = WebProfile(), onboarded: Boolean = false): String {
        val q = buildString {
            for (ch in url) {
                if (ch.isLetterOrDigit() && ch.code < 128 || ch in "/:.?=&%_~-") append(ch)
                else { append("\\u"); append(ch.code.toString(16).padStart(4, '0')) }
            }
        }
        return "<!doctype html><meta charset=utf-8><script>" + prefsJs(lang, dark, profile, onboarded) + "location.replace('" + q + "');</script>"
    }

    /**
     * The title bar's text when neither the page (not loaded: an error, offline) nor the caller gave one: the menu
     * label of the module the path belongs to, else a neutral «Сайт беті». Never an empty bar.
     */
    fun fallbackTitle(path: String): LText {
        val p = path.substringBefore('?').substringBefore('#')
        val view = kz.siva.app.logic.WebRoutes.viewOfPath(p)
        val name = view?.substringBefore(':')?.substringBefore('?')
        val m = view?.let { v -> kz.siva.app.logic.Nav.MODULES.firstOrNull { it.view == v } ?: kz.siva.app.logic.Nav.MODULES.firstOrNull { it.view == name } }
        return m?.label ?: LText("Сайт беті", "Страница сайта", "Website page")
    }

    /** the page title without the site suffix ("Кесте · SIVA" -> "Кесте"); "" for an address shown as the title */
    fun cleanTitle(t: String?): String = (t ?: "").substringBefore(" · SIVA").substringBefore(" | SIVA").substringBefore(" — SIVA").trim()
        .takeUnless { it.equals("SIVA", true) || it.startsWith("http") || ADDRESS_TITLE.matches(it) } ?: ""
}

/**
 * The platform web view: Android WebView, iOS WKWebView, kept in [holder]. [appToken] is the app's session now: the
 * first load carries it as the page's sh_session, and a later change (native sign-in, sign-out) is put into the view.
 */
@Composable
expect fun PlatformWebView(state: WebState, session: WebSession, appToken: String?, holder: WebHolder, modifier: Modifier)

/** the system back (Android back button and gesture, iOS edge swipe): enabled while the page has history to walk back */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * A page of the site inside the app, signed in with the app's session. [onBack] pops the native screen; null = a tab
 * root (no back arrow, [header] drawn instead of the title bar). [onSignIn] opens the native sign-in (the site's
 * Google sign-in cannot run in a web view).
 */
@Composable
fun WebScreen(
    path: String,
    title: String = "",
    onBack: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    onSignIn: () -> Unit = {},
    /** a same-site page the view is about to load (path + query): true = the shell opened it natively instead */
    onNativePath: (String) -> Boolean = { false },
    api: Api = koinInject(),
    tokens: TokenStore = koinInject(),
    prefs: Prefs = koinInject(),
) {
    val platform = LocalPlatform.current
    val lang = LocalLang.current
    val origin = api.baseUrl.trimEnd('/')
    val url = origin + (if (path.startsWith("/")) path else "/$path")
    val holder: WebHolder = viewModel(key = "web:$url") { WebHolder() }
    // a clear of the site's data destroys the view (generation): a fresh state and view follow
    val state = remember(holder, url, holder.generation) { holder.stateFor(url) }
    val signIn by rememberUpdatedState(onSignIn)
    val nativePath by rememberUpdatedState(onNativePath)
    val startPath = WebLinks.pathOf(url) ?: ""
    val session = remember(url, lang) {
        val p = prefs.value
        WebSession(origin, { tokens.set(it) }, { platform.openUrl(it) }, { signIn() }, lang.serverLang, { nativePath(it) }, startPath,
            WebLinks.WebProfile(p.name, p.spec, p.course, p.city), p.onboarded, { tokens.get() != null })
    }
    // the token itself, not only signed in or out: after an account switch a new view must start with the new session
    val appToken by tokens.token.collectAsState()
    PlatformBackHandler(enabled = state.canGoBack) { state.goBack() }
    Column(Modifier.fillMaxSize().background(Siva.c.bg).testTag("web")) {
        if (header != null) header()
        else TopBar(state.title.ifBlank { title }.ifBlank { lang.l(WebLinks.fallbackTitle(startPath)) },
            onBack = { if (!state.goBack()) onBack?.invoke() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // while the site's data is being cleared no view is built (it would load the old state or read no cookie)
            val clearing = WebViews.clearing
            if (!clearing) PlatformWebView(state, session, appToken, holder, Modifier.fillMaxSize())
            if (clearing || state.loading && state.error == null) {
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter).testTag("web-loading"),
                    color = Siva.c.primary, trackColor = Siva.c.line,
                )
            }
            state.error?.let { _ ->
                Box(Modifier.fillMaxSize().background(Siva.c.bg).padding(16.dp), contentAlignment = Alignment.Center) {
                    Empty(SivaIcons.Globe, tr("Бет ашылмады. Интернетті тексеріп, қайталап көріңіз.", "Страница не открылась. Проверьте интернет и повторите.", "The page did not open. Check the internet and try again."),
                        modifier = Modifier.testTag("web-error"),
                        action = { SButton(tr("Қайталау", "Повторить", "Retry"), { state.reload() }, kind = BtnKind.Secondary, icon = SivaIcons.Sync) })
                }
            }
        }
    }
}
