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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.net.Api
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
 * commands the shell sends it (back, reload). The platform view sets [navigator] and updates the fields.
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

    internal var navigator: WebNavigator? = null

    /** one step back in the page's own history; false when there is none (the shell pops the screen then) */
    fun goBack(): Boolean {
        val n = navigator ?: return false
        if (!n.canGoBack()) return false
        n.goBack(); return true
    }

    fun reload() { error = null; loading = true; reloadTick++ }
}

internal interface WebNavigator { fun canGoBack(): Boolean; fun goBack() }

/** what the platform view needs to know about the site and the app's session */
class WebSession(
    /** the site origin, e.g. https://studenthub.studywithraissov.com */
    val origin: String,
    /** the app's sh_session value, null when signed out */
    val token: String?,
    /** the page's sh_session changed (signed in or out inside the web view): store it in the app */
    val onToken: (String?) -> Unit,
    /** a link to another host: open it outside */
    val openOutside: (String) -> Unit,
    val lang: String,
) {
    val host: String get() = WebLinks.hostOf(origin)
    val secure: Boolean get() = origin.startsWith("https://")
}

/** URL rules shared by both platforms. Pure. */
object WebLinks {
    fun hostOf(url: String): String = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').lowercase()

    /** a page of the site stays in the web view; any other host (or scheme: tel:, mailto:, intent:) opens outside */
    fun staysInside(url: String, siteHost: String): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        if (scheme != "http" && scheme != "https") return url.startsWith("about:") || url.startsWith("blob:") || url.startsWith("data:")
        return hostOf(url) == siteHost.lowercase()
    }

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

    /** the page title without the site suffix ("Кесте · SIVA" -> "Кесте") */
    fun cleanTitle(t: String?): String = (t ?: "").substringBefore(" · SIVA").substringBefore(" | SIVA").substringBefore(" — SIVA").trim()
        .takeUnless { it.equals("SIVA", true) || it.startsWith("http") } ?: ""
}

/** the platform web view: Android WebView, iOS WKWebView */
@Composable
expect fun PlatformWebView(state: WebState, session: WebSession, modifier: Modifier)

/** the system back gesture (Android); iOS has none, the top bar's back is the way */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * A page of the site inside the app, signed in with the app's session. [onBack] pops the native screen; null = a tab
 * root (no back arrow, [header] drawn instead of the title bar).
 */
@Composable
fun WebScreen(
    path: String,
    title: String = "",
    onBack: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    api: Api = koinInject(),
    tokens: TokenStore = koinInject(),
) {
    val platform = LocalPlatform.current
    val lang = LocalLang.current
    val origin = api.baseUrl.trimEnd('/')
    val url = origin + (if (path.startsWith("/")) path else "/$path")
    val state = remember(url) { WebState(url) }
    // the token at the time the page opened: a later change made by the page itself must not reload it
    val session = remember(url) { WebSession(origin, tokens.get(), { tokens.set(it) }, { platform.openUrl(it) }, lang.serverLang) }
    PlatformBackHandler(enabled = state.canGoBack) { state.goBack() }
    Column(Modifier.fillMaxSize().background(Siva.c.bg).testTag("web")) {
        if (header != null) header()
        else TopBar(state.title.ifBlank { title }, onBack = { if (!state.goBack()) onBack?.invoke() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PlatformWebView(state, session, Modifier.fillMaxSize())
            if (state.loading && state.error == null) {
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
