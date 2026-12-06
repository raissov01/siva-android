import SwiftUI
import UIKit
import Shared

/// Hosts the shared Compose Multiplatform UI (shared/src/iosMain/kotlin/kz/siva/app/MainViewController.kt).
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        // edge to edge: Compose pads the status bar, home indicator and keyboard itself (WindowInsets in AppRoot and
        // the screens); inside the safe area the bars' strips would stay the window's own colour
        ComposeView()
            .ignoresSafeArea()
    }
}
