import SwiftUI
import os
import StochasticStrengthKit

@main
struct StochasticStrengthApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea()
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        IosApp.shared.start(bridge: SwiftBridgeImpl())
        return true
    }
}

/// Hosts the shared Compose UI; all app logic is Kotlin.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        IosApp.shared.mainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// What only Swift can do for the Kotlin app.
final class SwiftBridgeImpl: NSObject, SwiftBridge {
    private let log = os.Logger(subsystem: "io.github.fowles.stochastic-strength", category: "app")
    let liveActivities: LiveActivityPresenter = ActivityKitPresenter()

    func logInfo(tag: String, message: String) {
        log.info("\(tag, privacy: .public): \(message, privacy: .public)")
    }

    func logWarn(tag: String, message: String) {
        log.error("\(tag, privacy: .public): \(message, privacy: .public)")
    }
}
