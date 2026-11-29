import SwiftUI
import PhoneApp

@main
struct iOSApp: App {
    init() {
        // Before any screen or link, so the first events and crashes are caught.
        MainViewControllerKt.startApp(analytics: AppAnalytics())
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                // Compose draws edge to edge and handles the safe area and keyboard itself.
                .ignoresSafeArea()
                .onOpenURL { url in
                    MainViewControllerKt.openPairingLink(url: url.absoluteString)
                }
        }
    }
}

struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(scanner: CameraQrScanner())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
