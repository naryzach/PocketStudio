import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct MainTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette

    public init() {}

    public var body: some View {
        screens
            .alert(item: $state.notice) { notice in
                Alert(title: Text(notice.title), message: Text(notice.message), dismissButton: .default(Text("OK")))
            }
    }

    @ViewBuilder
    private var screens: some View {
        if state.showStudioDirectly {
            NavigationStack(path: $state.navPath) {
                StudioView(initialIdeaId: state.activeIdea?.id)
                    .navigationDestination(for: AppRoute.self, destination: routeDestination)
            }
            .background(palette.background.ignoresSafeArea())
        } else {
            NavigationStack(path: $state.navPath) {
                rootTabContent
                    .padding(.bottom, state.isShowingBottomBar ? 78 : 0)
                    .background(palette.background.ignoresSafeArea())
                    .navigationDestination(for: AppRoute.self, destination: routeDestination)
            }
            .overlay {
                // Only the bar stays behind the keyboard. What is written on the screens has to move out of its way.
                VStack(spacing: 0) {
                    Spacer(minLength: 0)
                    if state.isShowingBottomBar {
                        studioBottomBarOverlay
                            .transition(.move(edge: .bottom).combined(with: .opacity))
                    }
                }
                .ignoresSafeArea(.keyboard, edges: .bottom)
            }
            .background(palette.background.ignoresSafeArea())
        }
    }

    @ViewBuilder
    private var rootTabContent: some View {
        switch state.selectedTab {
        case .sessions:
            SessionsView()
        case .tuner:
            TunerHomeView()
        case .chords:
            ChordsHomeView()
        case .theory:
            TheoryView()
        }
    }

    @ViewBuilder
    private func routeDestination(_ route: AppRoute) -> some View {
        switch route {
        case .idea(let id):
            SessionDetailView(ideaId: id)
        case .studio(let id, let songBuilder):
            StudioView(initialIdeaId: id, isSongBuilder: songBuilder)
        case .record(let ideaId):
            RecordView(ideaId: ideaId, recorder: state.recorder)
        case .piano(let id):
            InstrumentView(ideaId: id)
        case .pads(let id):
            PadsView(ideaId: id)
        case .loops(let id):
            LoopsView(ideaId: id)
        case .midiEditor(let takeId):
            MidiEditorView(takeId: takeId)
        case .settings:
            SettingsView()
        case .backup:
            BackupView()
        case .trash:
            TrashView()
        case .midiController:
            MidiControllerView()
        }
    }

    /// Matches Android `StudioBottomBar` + protruding `RecordButton` (64pt circle with 5pt cutout ring).
    private var studioBottomBarOverlay: some View {
        ZStack(alignment: .bottom) {
            // Bar background + 4 tabs with center gap
            VStack(spacing: 0) {
                Rectangle()
                    .fill(palette.outlineVariant)
                    .frame(height: 0.75)

                HStack(spacing: 0) {
                    barItem(.sessions)
                    barItem(.tuner)
                    Spacer()
                        .frame(width: 84)
                    barItem(.chords)
                    barItem(.theory)
                }
                .frame(height: 67)
            }
            .background(palette.surfaceContainer.ignoresSafeArea(edges: .bottom))

            // Protruding 64pt RecordButton sitting half above the bar
            Button {
                state.push(.record(ideaId: nil))
            } label: {
                VStack(spacing: 2) {
                    ZStack {
                        SwiftUI.Circle()
                            .fill(palette.surfaceContainer)
                            .frame(width: 64, height: 64)
                            .shadow(color: Color.black.opacity(0.22), radius: 8, x: 0, y: 4)

                        SwiftUI.Circle()
                            .fill(palette.record)
                            .frame(width: 54, height: 54) // 5pt cutout ring on every side

                        Image(systemName: state.isRecording ? "stop.fill" : "mic.fill")
                            .font(.system(size: 24, weight: .semibold))
                            .foregroundColor(palette.onRecord)
                    }

                    Text(state.isRecording ? "Recording" : "Record")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(state.isRecording ? palette.record : palette.onSurface)
                        .lineLimit(1)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(state.isRecording ? "Recording in progress. Go back to it" : "Record")
            .padding(.bottom, 12)
        }
    }

    private func barItem(_ tab: AppState.AppTab) -> some View {
        let selected = state.selectedTab == tab
        let labelTint = selected ? palette.primary : palette.onSurfaceVariant
        return Button {
            if state.selectedTab != tab {
                state.selectedTab = tab
            }
        } label: {
            VStack(spacing: 3) {
                ZStack {
                    Capsule()
                        .fill(selected ? palette.primaryContainer : Color.clear)
                        .frame(width: 54, height: 28)
                    Image(systemName: tab.systemImage)
                        .font(.system(size: 18, weight: selected ? .semibold : .regular))
                        .foregroundColor(selected ? palette.onPrimaryContainer : labelTint)
                }
                Text(tab.label)
                    .font(.system(size: 11, weight: selected ? .semibold : .medium))
                    .foregroundColor(labelTint)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(tab.label)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
