package kz.siva.app.platform

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.time.Clock
import kotlinx.datetime.LocalDate

/** What the shared UI needs from the phone. Android: Intents; iOS: UIApplication / UIActivityViewController. */
interface PlatformActions {
    fun openUrl(url: String)
    fun share(text: String)
    /** the phone's own calendar app (Android ACTION_INSERT; iOS: Google Calendar link) */
    fun addToCalendar(title: String, date: LocalDate, time: String?, place: String?)
}

/**
 * The in-app web views' cookie store (Android CookieManager, iOS WKWebsiteDataStore): when the app signs out, the
 * page's sh_session is removed at once, even if the logout request never reached the server.
 */
interface WebCookies {
    fun clearSession(origin: String)

    /**
     * Everything the web views keep for the site: all cookies, localStorage (the site's 'studenthub.v1' with its chat
     * and profile), IndexedDB ('studenthub-study'), caches. The session ended or the account was deleted: the next
     * person on the phone must not open the previous one's pages.
     */
    fun clearAll(origin: String) = clearSession(origin)

    object None : WebCookies { override fun clearSession(origin: String) {} }
}

/** build facts the app shell passes in (Android BuildConfig, iOS Info.plist) */
data class AppEnv(
    val debug: Boolean,
    val defaultApi: String,
    val prodApi: String,
    val version: String,
    val platform: String,
)

/** no-op actions for previews and UI tests */
object NoPlatformActions : PlatformActions {
    override fun openUrl(url: String) {}
    override fun share(text: String) {}
    override fun addToCalendar(title: String, date: LocalDate, time: String?, place: String?) {}
}

val LocalPlatform = staticCompositionLocalOf<PlatformActions> { NoPlatformActions }
val LocalAppEnv = staticCompositionLocalOf { AppEnv(false, "https://studenthub.studywithraissov.com", "https://studenthub.studywithraissov.com", "0", "test") }

fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** RFC 3986 percent-encoding of a query/path component (UTF-8), spaces as %20 */
fun urlEncode(s: String): String {
    val sb = StringBuilder()
    for (b in s.encodeToByteArray()) {
        val c = b.toInt() and 0xFF
        val ch = c.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') sb.append(ch)
        else { sb.append('%'); sb.append("0123456789ABCDEF"[c shr 4]); sb.append("0123456789ABCDEF"[c and 15]) }
    }
    return sb.toString()
}

fun urlDecode(s: String): String {
    val out = ArrayList<Byte>()
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == '%' && i + 2 < s.length + 0 && i + 2 <= s.length - 1) { out.add(s.substring(i + 1, i + 3).toInt(16).toByte()); i += 3 }
        else if (ch == '+') { out.add(' '.code.toByte()); i++ }
        else { out.addAll(ch.toString().encodeToByteArray().toList()); i++ }
    }
    return out.toByteArray().decodeToString()
}

/** 120000 → "120 000" */
fun groupThousands(n: Long): String {
    val s = kotlin.math.abs(n).toString()
    val sb = StringBuilder()
    s.forEachIndexed { i, ch -> if (i > 0 && (s.length - i) % 3 == 0) sb.append(' '); sb.append(ch) }
    return (if (n < 0) "−" else "") + sb
}

fun pad2(n: Int): String = n.toString().padStart(2, '0')
