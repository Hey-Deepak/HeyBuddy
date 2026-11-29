import Clarity
import FirebaseAnalytics
import FirebaseCore
import FirebaseCrashlytics
import PhoneApp
import UIKit

/// The Kotlin `IosAnalytics`: Firebase Analytics + Crashlytics and Clarity. Each part stays off
/// when its config is missing (no GoogleService-Info.plist bundled, or no Clarity project ID).
final class AppAnalytics: NSObject, IosAnalytics {

    private static let firebasePlist = "GoogleService-Info"
    private static let clarityProjectIdKey = "HeyBuddyClarityProjectId"
    private static let errorDomain = "com.heybuddy.handled"

    private let firebaseOn: Bool
    private let replayOn: Bool

    override init() {
        firebaseOn = Bundle.main.path(forResource: Self.firebasePlist, ofType: "plist") != nil
        if firebaseOn {
            FirebaseApp.configure()
        }
        let projectId = (Bundle.main.object(forInfoDictionaryKey: Self.clarityProjectIdKey) as? String ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        replayOn = !projectId.isEmpty && ClaritySDK.initialize(config: ClarityConfig(projectId: projectId))
        super.init()
    }

    func logEvent(name: String, params: [String: String]) {
        guard firebaseOn else { return }
        FirebaseAnalytics.Analytics.logEvent(name, parameters: params)
    }

    func log(message: String) {
        guard firebaseOn else { return }
        Crashlytics.crashlytics().log(message)
    }

    // A handled error: its kind and where, never a message.
    func recordError(type: String, where: String) {
        guard firebaseOn else { return }
        let error = NSError(domain: Self.errorDomain, code: 0, userInfo: [NSLocalizedDescriptionKey: "\(`where`): \(type)"])
        Crashlytics.crashlytics().record(error: error)
    }

    func pauseReplay(paused: Bool) {
        guard replayOn else { return }
        if paused {
            ClaritySDK.pause()
        } else {
            ClaritySDK.resume()
        }
    }

    func maskView(view: UIView) {
        guard replayOn else { return }
        ClaritySDK.maskView(view)
    }
}
