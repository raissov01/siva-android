package kz.siva.app.ui.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/**
 * Android WebView of a site page. Before the first load the app's session goes into CookieManager as sh_session for
 * the site host; after each load the site's chrome is hidden by an injected <style>, and a changed sh_session (the
 * student signed in or out on the page) is written back to the app's token store.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PlatformWebView(state: WebState, session: WebSession, modifier: Modifier) {
    val ctx = LocalContext.current
    // <input type=file>: the chooser intent the page asks for, its result handed back to the page
    val pending = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pending[0]?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        pending[0] = null
    }
    val web = remember(state) {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            settings.userAgentString = settings.userAgentString + " SIVA-App"
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webViewClient = SivaWebClient(state, session)
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, p: Int) { state.progress = p / 100f; if (p >= 100) state.loading = false }
                override fun onReceivedTitle(view: WebView, title: String?) { state.title = WebLinks.cleanTitle(title) }
                override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    pending[0]?.onReceiveValue(null)
                    pending[0] = cb
                    return try { chooser.launch(params.createIntent()); true } catch (_: Exception) { pending[0] = null; cb.onReceiveValue(null); false }
                }
            }
            setDownloadListener { url, ua, disposition, mime, _ -> download(ctx, url, ua, disposition, mime, session) }
        }
    }
    state.navigator = remember(web) { object : WebNavigator { override fun canGoBack() = web.canGoBack(); override fun goBack() { web.goBack() } } }
    LaunchedEffect(web) {
        // the session first, then the page (setCookie is asynchronous)
        val cm = CookieManager.getInstance()
        cm.setCookie(session.origin, WebLinks.cookieLine(session.token, session.secure)) {
            cm.flush()
            web.loadUrl(state.url, mapOf("Accept-Language" to session.lang))
        }
    }
    LaunchedEffect(state.reloadTick) { if (state.reloadTick > 0) web.reload() }
    DisposableEffect(web) {
        onDispose {
            pending[0]?.onReceiveValue(null); pending[0] = null
            web.stopLoading(); web.destroy()
        }
    }
    AndroidView({ web }, modifier)
}

private class SivaWebClient(private val state: WebState, private val session: WebSession) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url.toString()
        if (WebLinks.staysInside(url, session.origin)) return false
        session.openOutside(url)
        return true
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        state.loading = true
        state.error = null
    }

    override fun onPageCommitVisible(view: WebView, url: String?) { view.evaluateJavascript(WebLinks.HIDE_CHROME_JS, null) }

    override fun onPageFinished(view: WebView, url: String?) {
        view.evaluateJavascript(WebLinks.HIDE_CHROME_JS, null)
        state.loading = false
        state.canGoBack = view.canGoBack()
        WebLinks.cleanTitle(view.title).takeIf { it.isNotBlank() }?.let { state.title = it }
        syncSession()
    }

    /** client-side (SPA) navigation: history and title change without a page load */
    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        state.canGoBack = view.canGoBack()
        view.evaluateJavascript(WebLinks.HIDE_CHROME_JS, null)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) { state.error = error.description?.toString() ?: "error"; state.loading = false }
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, r: WebResourceResponse) {
        // the site answers its own 404 screen; only a server failure of the page itself gets the retry screen
        if (request.isForMainFrame && r.statusCode >= 500) { state.error = "HTTP ${r.statusCode}"; state.loading = false }
    }

    /** the page signed in or out (or the server slid the session): keep the app's token store in step */
    private var last: String? = session.token
    private fun syncSession() {
        val now = WebLinks.sessionOf(CookieManager.getInstance().getCookie(session.origin))
        if (now != last) { last = now; session.onToken(now) }
    }
}

/** downloads go to the system DownloadManager (the session cookie rides along for files behind sign-in) */
private fun download(ctx: Context, url: String, ua: String?, disposition: String?, mime: String?, session: WebSession) {
    if (!url.startsWith("http")) { Toast.makeText(ctx, url.take(60), Toast.LENGTH_SHORT).show(); return }
    val name = URLUtil.guessFileName(url, disposition, mime)
    val req = DownloadManager.Request(Uri.parse(url))
        .setMimeType(mime)
        .setTitle(name)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
    if (WebLinks.staysInside(url, session.origin)) CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
    ua?.let { req.addRequestHeader("User-Agent", it) }
    runCatching { (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req) }
        .onFailure { session.openOutside(url) }
}
