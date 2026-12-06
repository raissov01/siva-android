package kz.siva.app.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import platform.Foundation.NSHTTPCookieSameSiteLax
import platform.Foundation.NSHTTPCookieSameSitePolicy
import platform.Foundation.NSHTTPCookieSecure
import platform.Foundation.NSHTTPCookieValue
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.setValue
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleCancel
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UITextField
import platform.UIKit.UIViewController
import platform.WebKit.WKFrameInfo
import platform.WebKit.WKHTTPCookieStore
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKNavigationTypeOther
import platform.WebKit.WKUIDelegateProtocol
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject
import kz.siva.app.ui.theme.Siva

/**
 * The iOS edge swipe-back: ComposeUIViewController hands it to the NavigationEventDispatcher (UIKitNavigationEventInput),
 * which ui-backhandler's BackHandler listens to in CMP 1.10 (deprecated there for navigationevent-compose's handler,
 * which is not among the app's libraries). An enabled handler here wins over the NavHost's pop, so the swipe walks the
 * page history first, like the top bar's arrow.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Suppress("DEPRECATION")
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/**
 * WKWebView of a site page (NOT compiled on the Linux laptop: first compiled by the macOS CI), kept in [holder] with
 * its delegates, so a tab switch reuses it with its typed text and history. The session goes into the web view's own
 * cookie store (WKHTTPCookieStore) before the first load, HttpOnly and SameSite=Lax like the server's; the
 * chrome-hiding <style> is a user script at document start (so it also survives the site's client-side navigation);
 * after each load a changed sh_session is written back to the app's token store. File upload (<input type=file>) is
 * built into WKWebView; alert/confirm/prompt are UIAlertControllers.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun PlatformWebView(state: WebState, session: WebSession, appToken: String?, holder: WebHolder, modifier: Modifier) {
    val dark = Siva.c.isDark
    val web = remember(holder, state) {
        (holder.view as? WKWebView) ?: run {
            val nav = SivaNavDelegate(state, session)
            val ui = SivaUIDelegate(session)
            val cfg = WKWebViewConfiguration()
            cfg.applicationNameForUserAgent = "SIVA-App"
            cfg.userContentController.addUserScript(
                WKUserScript(source = WebLinks.HIDE_CHROME_JS, injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = true),
            )
            // the app's language and theme before the site reads its own state (else: the phone's locale, light)
            cfg.userContentController.addUserScript(
                WKUserScript(source = WebLinks.prefsJs(session.lang, dark, session.profile, session.onboarded), injectionTime = WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = true),
            )
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = cfg).also { w ->
                w.navigationDelegate = nav
                w.UIDelegate = ui
                // one back gesture only: the Compose edge swipe (PlatformBackHandler) walks the history, WebKit's own
                // swipe would fight it over the same edge
                w.allowsBackForwardNavigationGestures = false
                holder.view = w
                // the view holds its delegates weakly: the holder keeps them alive
                holder.keep = listOf(nav, ui)
                // the page goes with the view: an empty document replaces it, so none of its scripts runs any more
                holder.release = {
                    w.navigationDelegate = null; w.UIDelegate = null; w.stopLoading()
                    w.loadHTMLString("", baseURL = null)
                    w.removeFromSuperview()
                }
            }
        }
    }
    SideEffect {
        // this composition's callbacks (the session carries the navigation lambdas)
        holder.keep.forEach { d -> (d as? SivaNavDelegate)?.session = session; (d as? SivaUIDelegate)?.session = session }
        state.navigator = object : WebNavigator {
            override fun canGoBack() = web.canGoBack
            override fun goBack() { web.goBack() }
        }
    }
    // the site's client-side navigation (history.pushState) moves the history without a page load, so no delegate call:
    // the back handler's enabled state follows WKWebView.canGoBack itself
    LaunchedEffect(web, state) {
        while (true) { state.canGoBack = web.canGoBack; kotlinx.coroutines.delay(400) }
    }
    LaunchedEffect(web, appToken) {
        val store = web.configuration.websiteDataStore.httpCookieStore
        if (!state.started) {
            state.started = true
            state.webToken = appToken
            putSession(store, session, appToken) { web.loadRequest(request(state.url, session.lang)) }
        } else {
            val reload = state.tokenChange(appToken) ?: return@LaunchedEffect
            putSession(store, session, appToken) { if (reload) web.reload() }
        }
    }
    LaunchedEffect(web, state.reloadTick) {
        if (state.reloadTick > state.reloadDone) { state.reloadDone = state.reloadTick; web.reload() }
    }
    DisposableEffect(web) { onDispose { web.removeFromSuperview() } }
    // a clear of the site's data replaces the view: the factory runs again for the new one
    androidx.compose.runtime.key(web) { UIKitView(factory = { web.removeFromSuperview(); web }, modifier = modifier) }
}

private fun request(url: String, lang: String): NSMutableURLRequest {
    val r = NSMutableURLRequest(uRL = NSURL(string = url))
    r.setValue(lang, forHTTPHeaderField = "Accept-Language")
    return r
}

/** the site's sh_session cookies in [store] (host-only, or a leading-dot domain of the same host) */
internal fun sessionCookies(all: List<*>?, host: String): List<NSHTTPCookie> =
    all.orEmpty().filterIsInstance<NSHTTPCookie>().filter { it.name == "sh_session" && it.domain.trimStart('.').equals(host, true) }

/** the token as the page's sh_session (host-only, HttpOnly, SameSite=Lax, Secure on https); null: any old one removed */
internal fun putSession(store: WKHTTPCookieStore, s: WebSession, token: String?, then: () -> Unit) = putSession(store, s.host, s.secure, token, then)

internal fun putSession(store: WKHTTPCookieStore, host: String, secure: Boolean, token: String?, then: () -> Unit) {
    store.getAllCookies { all ->
        val old = sessionCookies(all, host)
        fun add() {
            if (token.isNullOrEmpty()) { then(); return }
            val props = mutableMapOf<Any?, Any?>(
                NSHTTPCookieName to "sh_session", NSHTTPCookieValue to token, NSHTTPCookieDomain to host, NSHTTPCookiePath to "/",
                // no public constant for HttpOnly: the property key is the attribute name
                "HttpOnly" to "TRUE", NSHTTPCookieSameSitePolicy to NSHTTPCookieSameSiteLax,
            )
            if (secure) props[NSHTTPCookieSecure] = "TRUE"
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
private class SivaNavDelegate(private val state: WebState, var session: WebSession) : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val action = decidePolicyForNavigationAction
        val url = action.request.URL?.absoluteString ?: ""
        val frame = action.targetFrame
        // null target = a new window (target=_blank, window.open): treated as the main frame
        val main = frame == null || frame.mainFrame
        // the main frame goes outside for a tapped link, a new window, or a script/redirect; a form post or a
        // back/forward/reload to another host is only dropped
        val outside = frame == null || action.navigationType == WKNavigationTypeLinkActivated ||
            action.navigationType == WKNavigationTypeOther
        if (!session.route(url, main, mayOpenOutside = outside)) {
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            return
        }
        // target=_blank on the site: open it in this view
        if (frame == null) {
            webView.loadRequest(action.request)
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
            return
        }
        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
    }

    /** a file the view cannot show (a PDF it can; a .docx or a zip it cannot) is handed to the system */
    override fun webView(webView: WKWebView, decidePolicyForNavigationResponse: WKNavigationResponse, decisionHandler: (WKNavigationResponsePolicy) -> Unit) {
        if (decidePolicyForNavigationResponse.forMainFrame && !decidePolicyForNavigationResponse.canShowMIMEType) {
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
            val now = sessionCookies(all, session.host).firstOrNull()?.value?.takeIf { it.isNotEmpty() }
            if (state.cookieSeen(now)) session.onToken(now)
        }
    }
}

/** window.alert / confirm / prompt as native alerts; without a UI delegate WKWebView answers confirm() with false */
private class SivaUIDelegate(var session: WebSession) : NSObject(), WKUIDelegateProtocol {
    private val ru get() = session.lang == "ru"
    private val ok get() = "OK"
    private val cancel get() = if (ru) "Отмена" else "Болдырмау"

    /**
     * A panel raised by a frame of another site (an embedded player, an ad, a third-party widget) would look like the
     * app asking: only the site's own frames get one; any other gets the default answer at once, no panel.
     */
    private fun fromSite(frame: WKFrameInfo): Boolean {
        val o = frame.securityOrigin
        return session.isOwnFrame(o.host, o.protocol)
    }

    override fun webView(webView: WKWebView, runJavaScriptAlertPanelWithMessage: String, initiatedByFrame: WKFrameInfo, completionHandler: () -> Unit) {
        if (!fromSite(initiatedByFrame)) { completionHandler(); return }
        val done = once<Unit> { completionHandler() }
        val a = UIAlertController.alertControllerWithTitle(null, runJavaScriptAlertPanelWithMessage, UIAlertControllerStyleAlert)
        a.addAction(UIAlertAction.actionWithTitle(ok, UIAlertActionStyleDefault) { _ -> done(Unit) })
        if (!present(a)) done(Unit)
    }

    override fun webView(webView: WKWebView, runJavaScriptConfirmPanelWithMessage: String, initiatedByFrame: WKFrameInfo, completionHandler: (Boolean) -> Unit) {
        if (!fromSite(initiatedByFrame)) { completionHandler(false); return }
        val completionHandler = once(completionHandler)
        val a = UIAlertController.alertControllerWithTitle(null, runJavaScriptConfirmPanelWithMessage, UIAlertControllerStyleAlert)
        a.addAction(UIAlertAction.actionWithTitle(cancel, UIAlertActionStyleCancel) { _ -> completionHandler(false) })
        a.addAction(UIAlertAction.actionWithTitle(ok, UIAlertActionStyleDefault) { _ -> completionHandler(true) })
        if (!present(a)) completionHandler(false)
    }

    override fun webView(webView: WKWebView, runJavaScriptTextInputPanelWithPrompt: String, defaultText: String?, initiatedByFrame: WKFrameInfo, completionHandler: (String?) -> Unit) {
        if (!fromSite(initiatedByFrame)) { completionHandler(null); return }
        val completionHandler = once(completionHandler)
        val a = UIAlertController.alertControllerWithTitle(null, runJavaScriptTextInputPanelWithPrompt, UIAlertControllerStyleAlert)
        a.addTextFieldWithConfigurationHandler { tf -> tf?.text = defaultText }
        a.addAction(UIAlertAction.actionWithTitle(cancel, UIAlertActionStyleCancel) { _ -> completionHandler(null) })
        a.addAction(UIAlertAction.actionWithTitle(ok, UIAlertActionStyleDefault) { _ ->
            completionHandler((a.textFields?.firstOrNull() as? UITextField)?.text ?: "")
        })
        if (!present(a)) completionHandler(null)
    }

    /**
     * On the top-most view controller. false when the panel is not on screen (the page then gets the default answer at
     * once): no controller, one being presented or dismissed (UIKit would drop this presentation silently, and WebKit
     * throws when a panel's completion handler is never called), or the presentation did not take.
     */
    private fun present(a: UIAlertController): Boolean {
        var vc: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (vc?.presentedViewController != null) vc = vc.presentedViewController
        val top = vc ?: return false
        if (top.isBeingPresented() || top.isBeingDismissed()) return false
        top.presentViewController(a, animated = true, completion = null)
        return top.presentedViewController == a
    }

    /** a panel's handler runs once: the default answer already given when the panel shows up late is not given again */
    private fun <T> once(f: (T) -> Unit): (T) -> Unit {
        var called = false
        return { v -> if (!called) { called = true; f(v) } }
    }
}
