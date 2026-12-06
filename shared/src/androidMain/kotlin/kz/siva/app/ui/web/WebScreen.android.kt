package kz.siva.app.ui.web

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.ViewGroup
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/**
 * Android WebView of a site page, kept in [holder] (its context swapped to the current Activity, so a rotation or a
 * tab switch reuses it with its typed text and history). Before the first load the app's session goes into
 * CookieManager as sh_session for the site host; after each load the site's chrome is hidden by an injected <style>,
 * and a changed sh_session (the student signed in or out on the page) is written back to the app's token store.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
actual fun PlatformWebView(state: WebState, session: WebSession, appToken: String?, holder: WebHolder, modifier: Modifier) {
    val ctx = LocalContext.current
    val dark = kz.siva.app.ui.theme.Siva.c.isDark
    // <input type=file>: the chooser intent the page asks for, its result handed back to the page
    val pending = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pending[0]?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        pending[0] = null
    }
    val web = remember(holder, state) {
        (holder.view as? WebView) ?: newWebView(ctx).also { w ->
            holder.view = w
            holder.release = { (w.parent as? ViewGroup)?.removeView(w); w.stopLoading(); w.destroy() }
        }
    }
    // the clients capture this composition's launcher, context and callbacks (a rotation brings new ones)
    SideEffect {
        web.webViewClient = SivaWebClient(state, session)
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { state.progress = p / 100f; if (p >= 100) state.loading = false }
            override fun onReceivedTitle(view: WebView, title: String?) { state.title = WebLinks.cleanTitle(title) }
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                pending[0]?.onReceiveValue(null)
                pending[0] = cb
                return try { chooser.launch(params.createIntent()); true } catch (_: Exception) { pending[0] = null; cb.onReceiveValue(null); false }
            }
        }
        web.setDownloadListener { url, ua, disposition, mime, _ -> download(ctx.applicationContext, url, ua, disposition, mime, session) }
        state.navigator = object : WebNavigator { override fun canGoBack() = web.canGoBack(); override fun goBack() { web.goBack() } }
    }
    LaunchedEffect(web, appToken) {
        if (!state.started) {
            // the session first, then the page (setCookie is asynchronous)
            state.started = true
            state.webToken = appToken
            // the app's language and theme into the site's own state first (no document-start script without
            // androidx.webkit): a bootstrap document of the site origin writes it and replaces itself with the page
            putSession(session, appToken) {
                web.loadDataWithBaseURL(session.origin + "/", WebLinks.bootHtml(state.url, session.lang, dark, session.profile, session.onboarded), "text/html", "utf-8", null)
            }
        } else {
            val reload = state.tokenChange(appToken) ?: return@LaunchedEffect
            putSession(session, appToken) { if (reload) web.reload() }
        }
    }
    LaunchedEffect(web, state.reloadTick) {
        if (state.reloadTick > state.reloadDone) { state.reloadDone = state.reloadTick; web.reload() }
    }
    DisposableEffect(web, ctx) {
        (web.context as? MutableContextWrapper)?.baseContext = ctx
        onDispose {
            pending[0]?.onReceiveValue(null); pending[0] = null
            // detached until the screen comes back (or the holder is cleared): no reference to this Activity
            (web.parent as? ViewGroup)?.removeView(web)
            (web.context as? MutableContextWrapper)?.baseContext = ctx.applicationContext
        }
    }
    // a clear of the site's data replaces the view: the factory runs again for the new one
    androidx.compose.runtime.key(web) { AndroidView({ (web.parent as? ViewGroup)?.removeView(web); web }, modifier) }
}

@SuppressLint("SetJavaScriptEnabled")
private fun newWebView(ctx: Context): WebView = WebView(MutableContextWrapper(ctx)).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.databaseEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.setSupportMultipleWindows(false)
    settings.userAgentString = settings.userAgentString + " SIVA-App"
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}

/** the app's token as the site's host-only sh_session (null: an expired one), then [then] */
private fun putSession(session: WebSession, token: String?, then: () -> Unit) {
    val cm = CookieManager.getInstance()
    cm.setCookie(session.origin, WebLinks.cookieLine(token, session.secure)) { cm.flush(); then() }
}

private class SivaWebClient(private val state: WebState, private val session: WebSession) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        !session.route(request.url.toString(), request.isForMainFrame)

    /**
     * Every load of the page, on a WebView thread. The Telegram sign-in widget's script and frame are not navigations
     * (shouldOverrideUrlLoading never sees an iframe's first load), so they are caught here: not loaded, and the
     * native sign-in opened instead ([WebSession.askSignIn]).
     */
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (!WebLinks.isTelegramLogin(request.url.toString())) return null
        Handler(Looper.getMainLooper()).post { session.askSignIn() }
        return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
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
    private fun syncSession() {
        val now = WebLinks.sessionOf(CookieManager.getInstance().getCookie(session.origin))
        if (state.cookieSeen(now)) session.onToken(now)
    }
}

/**
 * A file the page offers for download. The session never leaves the app: a file of another host is handed to the
 * system browser (no cookie involved); a file of the site is fetched here with the session, following redirects by
 * hand and sending the cookie only to the site's own origin (a hop to a CDN or anywhere else goes without it), and
 * saved to Downloads (MediaStore; the app's own Downloads folder before Android 10).
 */
private fun download(ctx: Context, url: String, ua: String?, disposition: String?, mime: String?, session: WebSession) {
    val ru = session.lang == "ru"
    if (!WebLinks.staysInside(url, session.origin) || WebLinks.schemeOf(url).let { it != "https" && it != "http" }) {
        if (WebLinks.canOpenOutside(url)) session.openOutside(url)
        else toast(ctx, if (ru) "Файл не скачался" else "Файл жүктелмеді")
        return
    }
    val cookie = runCatching { CookieManager.getInstance().getCookie(session.origin) }.getOrNull()
    toast(ctx, if (ru) "Скачивание…" else "Жүктелуде…")
    thread(name = "siva-download") {
        val name = runCatching { fetch(ctx, url, ua, cookie, disposition, mime, session) }.getOrNull()
        toast(ctx, if (name != null) (if (ru) "Скачано: $name" else "Жүктелді: $name") else (if (ru) "Файл не скачался" else "Файл жүктелмеді"))
    }
}

private const val MAX_HOPS = 5

/** GET with redirects by hand; returns the saved file's name, null on any failure */
private fun fetch(ctx: Context, start: String, ua: String?, cookie: String?, disposition: String?, mime: String?, session: WebSession): String? {
    var url = start
    repeat(MAX_HOPS + 1) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            ua?.let { c.setRequestProperty("User-Agent", it) }
            c.setRequestProperty("Accept-Language", session.lang)
            if (cookie != null && WebLinks.staysInside(url, session.origin)) c.setRequestProperty("Cookie", cookie)
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location")?.let { runCatching { URL(URL(url), it).toString() }.getOrNull() } ?: return null
                if (WebLinks.originOf(next) == null) return null
                url = next
                return@repeat
            }
            if (code !in 200..299) return null
            val type = c.contentType?.substringBefore(';')?.trim()?.ifEmpty { null } ?: mime
            val name = URLUtil.guessFileName(url, c.getHeaderField("Content-Disposition") ?: disposition, type)
            return if (c.inputStream.use { save(ctx, name, type, it) }) name else null
        } finally {
            c.disconnect()
        }
    }
    return null
}

private fun save(ctx: Context, name: String, mime: String?, input: InputStream): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val cr = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            mime?.let { put(MediaStore.Downloads.MIME_TYPE, it) }
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            (cr.openOutputStream(uri) ?: error("no stream")).use { input.copyTo(it) }
            cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) {
            cr.delete(uri, null, null); false
        }
    }
    val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return false
    File(dir, name).outputStream().use { input.copyTo(it) }
    return true
}

private fun toast(ctx: Context, text: String) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }
}
