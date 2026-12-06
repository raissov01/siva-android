package kz.siva.app.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.webkit.CookieManager
import android.widget.Toast
import androidx.room.Room
import androidx.room.RoomDatabase
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kz.siva.app.data.SivaDb
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.TokenStore
import kz.siva.app.ui.web.WebLinks
import org.koin.dsl.module

class AndroidPlatformActions(private val ctx: Context) : PlatformActions {
    /** false when nothing can take the intent, or the system refuses it (FileUriExposedException for file://, SecurityException) */
    private fun start(i: Intent): Boolean = try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }

    /** only the schemes a link may hand to the phone ([WebLinks.canOpenOutside]: https, http, mailto, tel, geo); callers pass server and user content */
    override fun openUrl(url: String) {
        if (!WebLinks.canOpenOutside(url)) return
        if (!start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) Toast.makeText(ctx, url, Toast.LENGTH_LONG).show()
    }

    override fun share(text: String) {
        start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    override fun addToCalendar(title: String, date: LocalDate, time: String?, place: String?) {
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, title)
        val t = time?.take(5)?.takeIf { AlmatyDate.isHm(it) }
        if (t != null) {
            val start = date.atTime(LocalTime.parse(t)).toInstant(AlmatyDate.ZONE).toEpochMilliseconds()
            i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000)
        } else {
            i.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
        }
        place?.let { i.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        if (!start(i)) openUrl(AlmatyDate.googleCalendarUrl(title, date, t, location = place))
    }
}

/** sign-out: the site's sh_session in the WebView cookie store expires at once (host-only, like the server's) */
class AndroidWebCookies(private val ctx: Context) : WebCookies {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun clearSession(origin: String) {
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setCookie(origin, WebLinks.cookieLine(null, origin.startsWith("https://")))
            cm.flush()
        }
    }

    /** [token] as the site's host-only sh_session (null: an expired one), then [done] */
    private fun putToken(origin: String, token: String?, done: () -> Unit) {
        try {
            val cm = CookieManager.getInstance()
            cm.setCookie(origin, WebLinks.cookieLine(token, origin.startsWith("https://"))) { cm.flush(); done() }
        } catch (_: Exception) { done() }
    }

    /**
     * What the site's sign-out forgets ([WebLinks.ACCOUNT_CLEAR_JS]), run in a throwaway WebView on an empty document
     * of the site origin (no request: loadDataWithBaseURL), then the session held now. At most [TIMEOUT_MS]: a WebView
     * that never finishes must not hold the web screens back.
     */
    override fun clearAccount(origin: String, token: () -> String?, done: () -> Unit) {
        main.post {
            var finished = false
            var w: android.webkit.WebView? = null
            fun finish() {
                if (finished) return
                finished = true
                runCatching { w?.destroy() }
                w = null
                putToken(origin, token(), done)
            }
            try {
                val v = android.webkit.WebView(ctx.applicationContext)
                w = v
                @Suppress("SetJavaScriptEnabled")
                v.settings.javaScriptEnabled = true
                v.settings.domStorageEnabled = true
                v.settings.allowFileAccess = false
                v.settings.allowContentAccess = false
                v.webViewClient = object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: android.webkit.WebView, request: android.webkit.WebResourceRequest) = true
                    override fun onPageFinished(view: android.webkit.WebView, url: String?) {
                        if (!finished) view.evaluateJavascript(WebLinks.ACCOUNT_CLEAR_JS) { finish() }
                    }
                }
                v.loadDataWithBaseURL("$origin/", WebLinks.BLANK_HTML, "text/html", "utf-8", null)
                main.postDelayed({ finish() }, TIMEOUT_MS)
            } catch (_: Exception) { finish() }
        }
    }

    /** account deletion: all cookies and web storage of the app's web views (they only ever show the site) */
    override fun clearAll(origin: String, token: () -> String?, done: () -> Unit) {
        main.post {
            try {
                android.webkit.WebStorage.getInstance().deleteAllData()
                val cm = CookieManager.getInstance()
                cm.removeAllCookies { cm.flush(); putToken(origin, token(), done) }
            } catch (_: Exception) { putToken(origin, token(), done) }
        }
    }

    private companion object { const val TIMEOUT_MS = 5_000L }
}

/** everything the shared graph needs from Android */
fun androidModule(ctx: Context, env: AppEnv) = module {
    single { env }
    single<Settings> { SharedPreferencesSettings(ctx.getSharedPreferences("siva.settings", Context.MODE_PRIVATE)) }
    single<TokenStore> { AndroidTokenStore(ctx) }
    single<HttpClientEngine> { OkHttp.create() }
    single<RoomDatabase.Builder<SivaDb>> { Room.databaseBuilder<SivaDb>(ctx, ctx.getDatabasePath("siva.db").absolutePath) }
    single<PlatformActions> { AndroidPlatformActions(ctx) }
    single<WebCookies> { AndroidWebCookies(ctx) }
}
