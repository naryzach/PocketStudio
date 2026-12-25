import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

@main
public struct PocketStudioApp: App {
    @StateObject private var appState = AppState()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            MainTabView()
                .environmentObject(appState)
                .pocketStudioTheme(mode: appState.settings.theme)
        }
    }
}
