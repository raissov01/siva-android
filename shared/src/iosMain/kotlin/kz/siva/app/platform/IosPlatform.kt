package kz.siva.app.platform

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.russhwolf.settings.NSUserDefaultsSettings
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDate
import kz.siva.app.data.SivaDb
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.TokenStore
import org.koin.dsl.module
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.distantPast
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kz.siva.app.ui.web.WebLinks
import kz.siva.app.ui.web.sessionCookies
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain

/**
 * iOS side. NOT compiled on the Linux laptop (Kotlin/Native Apple targets need macOS): first compiled on a Mac
 * (docs/IOS-ON-MAC.md). Keychain stores the session token (generic password, this device only, after first unlock).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainTokenStore : TokenStore {
    private val service = "kz.siva.app.session"
    private var cached: String? = read()
    override val signedIn = MutableStateFlow(cached != null)
    override fun get(): String? = cached

    override fun set(token: String?) {
        if (token == cached) return
        cached = token
        delete()
        if (!token.isNullOrEmpty()) write(token)
        signedIn.value = !token.isNullOrEmpty()
    }

    private fun base(): MutableMap<Any?, Any?> = mutableMapOf(kSecClass to kSecClassGenericPassword, kSecAttrService to service, kSecAttrAccount to "sh_session")

    @Suppress("UNCHECKED_CAST")
    private fun dict(m: Map<Any?, Any?>): CFDictionaryRef? = CFBridgingRetain(m as Map<Any?, *>) as CFDictionaryRef?

    private fun write(token: String) {
        val data = NSString.create(string = token).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val q = base().apply { put(kSecValueData, data); put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly) }
        SecItemAdd(dict(q), null)
    }

    private fun delete() { SecItemDelete(dict(base())) }

    private fun read(): String? = memScoped {
        val q = base().apply { put(kSecReturnData, true); put(kSecMatchLimit, kSecMatchLimitOne) }
        val out = alloc<CFTypeRefVar>()
        if (SecItemCopyMatching(dict(q), out.ptr) != errSecSuccess) return null
        val data = CFBridgingRelease(out.value) as? NSData ?: return null
        NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
    }
}

class IosPlatformActions : PlatformActions {
    /** only the schemes a link may hand to the phone ([WebLinks.canOpenOutside]: https, http, mailto, tel, geo); callers pass server and user content */
    override fun openUrl(url: String) {
        if (!WebLinks.canOpenOutside(url)) return
        NSURL.URLWithString(url)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any>(), null) }
    }

    override fun share(text: String) {
        val vc = UIActivityViewController(listOf(text), null)
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(vc, true, null)
    }

    /** EventKit needs a permission prompt; the Google Calendar link works without one (phase 3: EKEventEditViewController) */
    override fun addToCalendar(title: String, date: LocalDate, time: String?, place: String?) =
        openUrl(AlmatyDate.googleCalendarUrl(title, date, time?.take(5)?.takeIf { AlmatyDate.isHm(it) }, location = place))
}

/** sign-out: the site's sh_session leaves the web views' (default) WKWebsiteDataStore at once */
class IosWebCookies : WebCookies {
    override fun clearSession(origin: String) {
        val host = WebLinks.hostOf(origin)
        dispatch_async(dispatch_get_main_queue()) {
            val store = WKWebsiteDataStore.defaultDataStore().httpCookieStore
            store.getAllCookies { all -> for (c in sessionCookies(all, host)) store.deleteCookie(c) {} }
        }
    }

    /** the app's web views only ever show the site: every kind of website data of the default store goes */
    override fun clearAll(origin: String) {
        dispatch_async(dispatch_get_main_queue()) {
            WKWebsiteDataStore.defaultDataStore().removeDataOfTypes(WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince = NSDate.distantPast) {}
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun documentsPath(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(NSDocumentDirectory, NSUserDomainMask, null, true, null)
    return requireNotNull(url?.path)
}

fun iosModule(env: AppEnv) = module {
    single { env }
    single<Settings> { NSUserDefaultsSettings(NSUserDefaults.standardUserDefaults) }
    single<TokenStore> { KeychainTokenStore() }
    // no shared cookie storage: the Api sends the session cookie itself
    single<HttpClientEngine> { Darwin.create { configureSession { setHTTPCookieStorage(null); setHTTPShouldSetCookies(false) } } }
    single<RoomDatabase.Builder<SivaDb>> { Room.databaseBuilder<SivaDb>(name = documentsPath() + "/siva.db").setDriver(BundledSQLiteDriver()) }
    single<PlatformActions> { IosPlatformActions() }
    single<WebCookies> { IosWebCookies() }
}
