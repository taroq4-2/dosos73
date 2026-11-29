import AppIntents
import SwiftUI
import UIKit

@MainActor final class Router: ObservableObject {
    static let shared = Router()
    @Published var tab = 0
    @Published var pasteRequest = false
    func paste() { tab = 0; pasteRequest = true }
}
struct ReviewCopiedLink: AppIntent {
    static var title: LocalizedStringResource = "Review copied link"
    static var openAppWhenRun = true
    @MainActor func perform() async throws -> some IntentResult {
        Router.shared.paste()
        return .result()
    }
}
struct Shortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: ReviewCopiedLink(), phrases: ["Review a link in \(.applicationName)"],
                    shortTitle: "Review copied link", systemImageName: "link.badge.plus")
    }
}
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String, completionHandler: @escaping () -> Void) {
        guard identifier == Transfers.sessionID else { completionHandler(); return }
        Transfers.shared.backgroundCompletion = completionHandler
        Transfers.shared.reconnect()
    }
}
@main struct DosOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var delegate
    @StateObject private var router = Router.shared
    @AppStorage("theme") private var theme = "system"
    @AppStorage("language") private var language = "system"
    var body: some Scene {
        WindowGroup {
            WorkspaceView().environmentObject(router).environmentObject(Transfers.shared)
                .environment(\.locale, language == "system" ? Locale.current : Locale(identifier: language))
                .environment(\.layoutDirection, (language == "ar" || (language == "system" && Bundle.main.preferredLocalizations.first == "ar")) ? .rightToLeft : .leftToRight)
                .preferredColorScheme(theme == "dark" ? .dark : theme == "light" ? .light : nil)
                .onAppear { Transfers.shared.reconnect() }
                .onOpenURL { url in
                    guard url.scheme == "dosos73" else { return }
                    if url.host == "paste" { router.paste() }
                    if url.host == "queue" { router.tab = 1 }
                }
        }
    }
}

