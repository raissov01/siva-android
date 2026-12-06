package kz.siva.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.window.ComposeUIViewController
import org.koin.compose.koinInject
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyleDark
import platform.UIKit.UIUserInterfaceStyleLight
import platform.UIKit.UIUserInterfaceStyleUnspecified
import kotlin.experimental.ExperimentalNativeApi
import kz.siva.app.core.Lang
import kz.siva.app.core.Prefs
import kz.siva.app.di.initKoin
import kz.siva.app.platform.AppEnv
import kz.siva.app.platform.iosModule
import kz.siva.app.ui.AppRoot
import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController

private var started = false
private var launchRoute: String? = null

/** Called from SwiftUI (iosApp/iosApp/ContentView.swift). */
fun MainViewController(): UIViewController {
    if (!started) {
        val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
        val debug = (NSBundle.mainBundle.objectForInfoDictionaryKey("SivaDebug") as? String) == "YES"
        val prod = "https://studenthub.studywithraissov.com"
        val hook = DebugLaunch.read()
        // the simulator reaches the Mac's local backend at 127.0.0.1:8090 (tools/local-backend.sh)
        val api = hook?.api?.let { if (it == "prod") prod else it } ?: if (debug) "http://127.0.0.1:8090" else prod
        val koin = initKoin(iosModule(AppEnv(debug, api, prod, version, "iOS"))).koin
        hook?.let { h ->
            koin.get<Prefs>().update { s ->
                s.copy(
                    onboarded = h.onboarded ?: s.onboarded,
                    lang = h.lang?.let { Lang.of(it) } ?: s.lang,
                    theme = h.theme ?: s.theme,
                )
            }
            launchRoute = h.route
        }
        started = true
    }
    return ComposeUIViewController {
        AppRoot(startRoute = launchRoute)
        SystemAppearance()
    }
}

/**
 * The app's own theme (Settings: light / dark / system) as the window's interface style, so what UIKit draws follows
 * it too: the status bar text (dark text on the dark theme otherwise), the JS alert panels, the share sheet.
 */
@Composable
private fun SystemAppearance() {
    val prefs = koinInject<Prefs>()
    val theme by prefs.state.collectAsState()
    val vc = LocalUIViewController.current
    LaunchedEffect(theme.theme) {
        val style = when (theme.theme) { "dark" -> UIUserInterfaceStyleDark; "light" -> UIUserInterfaceStyleLight; else -> UIUserInterfaceStyleUnspecified }
        (vc.view.window ?: UIApplication.sharedApplication.keyWindow)?.overrideUserInterfaceStyle = style
    }
}

/**
 * Simulator QA hook (docs/IOS.md «Debug launch hook»). Only a DEBUG framework reads it (Platform.isDebugBinary is
 * false in the Release framework, so a release build ignores every argument), and only from the process arguments
 * that `xcrun simctl launch` / Xcode pass: no URL scheme reaches it.
 *
 *   -sivaRoute <app route | /site/path | tab id>   -sivaOnboarded 1|0   -sivaLang kk|ru|en
 *   -sivaTheme dark|light|system                    -sivaApi prod|<origin>
 */
internal class DebugLaunch(val route: String?, val api: String?, val onboarded: Boolean?, val lang: String?, val theme: String?) {
    companion object {
        @OptIn(ExperimentalNativeApi::class)
        fun read(): DebugLaunch? {
            if (!Platform.isDebugBinary) return null
            val a = NSProcessInfo.processInfo.arguments.map { it.toString() }
            fun arg(k: String): String? = a.indexOf("-$k").takeIf { it >= 0 && it + 1 < a.size }?.let { a[it + 1] }?.takeIf { it.isNotBlank() }
            val d = DebugLaunch(
                route = arg("sivaRoute"),
                api = arg("sivaApi"),
                onboarded = arg("sivaOnboarded")?.let { it == "1" || it.equals("yes", true) || it.equals("true", true) },
                lang = arg("sivaLang")?.takeIf { it in setOf("kk", "ru", "en") },
                theme = arg("sivaTheme")?.takeIf { it in setOf("dark", "light", "system") },
            )
            return d.takeIf { it.route != null || it.api != null || it.onboarded != null || it.lang != null || it.theme != null }
        }
    }
}
