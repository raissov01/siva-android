package kz.siva.app.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSError
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPCookieDomain
import platform.Foundation.NSHTTPCookieName
import platform.Foundation.NSHTTPCookiePath
import platform.Foundation.NSHTTPCookieSecure
import platform.Foundation.NSHTTPCookieValue
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.setValue
import platform.WebKit.WKHTTPCookieStore
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

/** iOS has no system back gesture for Compose screens: the top bar's back arrow walks the page history first. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {}

/**
 * WKWebView of a site page (NOT compiled on the Linux laptop: first compiled by the macOS CI). The session goes into the
 * web view's own cookie store (WKHTTPCookieStore) before the first load; the chrome-hiding <style> is a user script at
 * document start (so it also survives the site's client-side navigation); after each load a changed sh_session is
 * written back to the app's token store. File upload (<input type=file>) is built into WKWebView.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformWebView(state: WebState, session: WebSession, modifier: Modifier) {
    val delegate = remember(state) { SivaNavDelegate(state, session) }
    val web = remember(state) {
        val cfg = WKWebViewConfiguration()
        cfg.applicationNameForUserAgent = "SIVA-App"
        cfg.userContentController.addUserScript(
            WKUserScript(source = WebLinks.HIDE_CHROME_JS, injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = true),
        )
        WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = cfg).apply {
            navigationDelegate = delegate
            allowsBackForwardNavigationGestures = true
        }
    }
    state.navigator = remember(web) {
        object : WebNavigator {
            override fun canGoBack() = web.canGoBack
            override fun goBack() { web.goBack() }
        }
    }
    LaunchedEffect(web) {
        val store = web.configuration.websiteDataStore.httpCookieStore
        putSession(store, session) { web.loadRequest(request(state.url, session.lang)) }
    }
    LaunchedEffect(state.reloadTick) { if (state.reloadTick > 0) web.reload() }
    DisposableEffect(web) { onDispose { web.stopLoading(); web.navigationDelegate = null } }
    UIKitView(factory = { web }, modifier = modifier)
}

private fun request(url: String, lang: String): NSMutableURLRequest {
    val r = NSMutableURLRequest(uRL = NSURL(string = url))
    r.setValue(lang, forHTTPHeaderField = "Accept-Language")
    return r
}

/** the app's token as the page's sh_session (host-only, Secure on https); signed out: any old sh_session removed */
private fun putSession(store: WKHTTPCookieStore, s: WebSession, then: () -> Unit) {
    store.getAllCookies { all ->
        val old = all.orEmpty().filterIsInstance<NSHTTPCookie>().filter { it.name == "sh_session" && it.domain.trimStart('.').equals(s.host, true) }
        val token = s.token
        fun add() {
            if (token.isNullOrEmpty()) { then(); return }
            val props = mutableMapOf<Any?, Any?>(
                NSHTTPCookieName to "sh_session", NSHTTPCookieValue to token, NSHTTPCookieDomain to s.host, NSHTTPCookiePath to "/",
            )
            if (s.secure) props[NSHTTPCookieSecure] = "TRUE"
            val c = NSHTTPCookie.cookieWithProperties(props)
            if (c == null) then() else store.setCookie(c) { then() }
        }
        if (old.isEmpty()) add()
        else {
            var left = old.size
            for (c in old) store.deleteCookie(c) { left--; if (left == 0) add() }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class SivaNavDelegate(private val state: WebState, private val session: WebSession) : NSObject(), WKNavigationDelegateProtocol {
    private var last: String? = session.token

    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val url = decidePolicyForNavigationAction.request.URL?.absoluteString ?: ""
        if (!WebLinks.staysInside(url, session.origin)) {
            session.openOutside(url)
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            return
        }
        // target=_blank on the site: open it in this view
        if (decidePolicyForNavigationAction.targetFrame == null) {
            webView.loadRequest(decidePolicyForNavigationAction.request)
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            return
        }
        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
    }

    /** a file the view cannot show (a PDF it can; a .docx or a zip it cannot) is handed to the system */
    override fun webView(webView: WKWebView, decidePolicyForNavigationResponse: WKNavigationResponse, decisionHandler: (WKNavigationResponsePolicy) -> Unit) {
        if (!decidePolicyForNavigationResponse.canShowMIMEType) {
            decidePolicyForNavigationResponse.response.URL?.absoluteString?.let { session.openOutside(it) }
            decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
            return
        }
        decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didStartProvisionalNavigation: WKNavigation?) {
        state.loading = true
        state.error = null
        state.progress = 0.3f
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
        state.loading = false
        state.progress = 1f
        state.canGoBack = webView.canGoBack
        WebLinks.cleanTitle(webView.title).takeIf { it.isNotBlank() }?.let { state.title = it }
        webView.evaluateJavaScript(WebLinks.HIDE_CHROME_JS, null)
        syncSession(webView)
    }

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = fail(withError)

    @ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = fail(withError)

    private fun fail(e: NSError) {
        // -999 = cancelled (a new navigation replaced this one, or a link we sent outside): not an error
        if (e.code == -999L) return
        state.error = e.localizedDescription
        state.loading = false
    }

    private fun syncSession(webView: WKWebView) {
        webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { all ->
            val now = all.orEmpty().filterIsInstance<NSHTTPCookie>()
                .firstOrNull { it.name == "sh_session" && it.domain.trimStart('.').equals(session.host, true) }?.value?.takeIf { it.isNotEmpty() }
            if (now != last) { last = now; session.onToken(now) }
        }
    }
}
