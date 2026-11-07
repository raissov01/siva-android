package kz.siva.app

import androidx.compose.ui.window.ComposeUIViewController
import kz.siva.app.di.initKoin
import kz.siva.app.platform.AppEnv
import kz.siva.app.platform.iosModule
import kz.siva.app.ui.AppRoot
import platform.Foundation.NSBundle
import platform.UIKit.UIViewController

private var started = false

/** Called from SwiftUI (iosApp/iosApp/ContentView.swift). */
fun MainViewController(): UIViewController {
    if (!started) {
        val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0"
        val debug = (NSBundle.mainBundle.objectForInfoDictionaryKey("SivaDebug") as? String) == "YES"
        val prod = "https://studenthub.studywithraissov.com"
        // the simulator reaches the Mac's local backend at 127.0.0.1:8090 (tools/local-backend.sh)
        initKoin(iosModule(AppEnv(debug, if (debug) "http://127.0.0.1:8090" else prod, prod, version, "iOS")))
        started = true
    }
    return ComposeUIViewController { AppRoot() }
}
