import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

@main
public struct PocketStudioApp: App {
    @StateObject private var appState = AppState()
    @Environment(\.scenePhase) private var scenePhase

    public init() {}

    public var body: some Scene {
        WindowGroup {
            MainTabView()
                .environmentObject(appState)
                .pocketStudioTheme(mode: appState.settings.theme)
                .onReceive(NotificationCenter.default.publisher(for: UIApplication.willTerminateNotification)) { _ in
                    // A recording that still runs is found again at the next start.
                    appState.leftScreen()
                }
        }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active: appState.cameToFront()
            case .background: appState.leftScreen()
            default: break
            }
        }
    }
}
