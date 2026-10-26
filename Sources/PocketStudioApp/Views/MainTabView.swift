import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct MainTabView: View {
    @EnvironmentObject var state: AppState

    public init() {}

    public var body: some View {
        if state.showStudioDirectly {
            NavigationStack {
                StudioView(initialIdeaId: state.activeIdea?.id)
            }
        } else {
            ZStack(alignment: .bottom) {
                Group {
                    switch state.selectedTab {
                    case .sessions:
                        NavigationStack {
                            SessionsView()
                        }
                    case .tuner:
                        NavigationStack {
                            TunerHomeView()
                        }
                    case .record:
                        NavigationStack {
                            RecordView()
                        }
                    case .chords:
                        NavigationStack {
                            ChordsHomeView()
                        }
                    case .theory:
                        NavigationStack {
                            TheoryView()
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.bottom, state.selectedTab == .record ? 0 : 64)

                // Custom bottom bar with the half-protruding red record circle
                if state.selectedTab != .record {
                    bottomBar
                }
            }
            .ignoresSafeArea(.keyboard, edges: .bottom)
        }
    }

    private var bottomBar: some View {
        ZStack(alignment: .top) {
            // Bar background
            Rectangle()
                .fill(Color(uiColor: .systemBackground))
                .frame(height: 64)
                .shadow(color: Color.black.opacity(0.08), radius: 6, x: 0, y: -2)
                .overlay(alignment: .top) {
                    Divider()
                }
                .padding(.top, 16)

            // Items
            HStack(spacing: 0) {
                tabButton(title: "Sessions", systemImage: "music.note.list", tab: .sessions)
                tabButton(title: "Tuner", systemImage: "tuningfork", tab: .tuner)

                // Protruding red record button
                VStack(spacing: 2) {
                    Button {
                        state.selectedTab = .record
                    } label: {
                        ZStack {
                            SwiftUI.Circle()
                                .fill(Color.red)
                                .frame(width: 58, height: 58)
                                .shadow(color: Color.red.opacity(0.35), radius: 6, y: 3)
                            SwiftUI.Circle()
                                .stroke(Color(uiColor: .systemBackground), lineWidth: 3)
                                .frame(width: 58, height: 58)
                            if state.isRecording {
                                RoundedRectangle(cornerRadius: 4)
                                    .fill(Color.white)
                                    .frame(width: 20, height: 20)
                            } else {
                                SwiftUI.Circle()
                                    .fill(Color.white)
                                    .frame(width: 22, height: 22)
                            }
                        }
                    }
                    .offset(y: -14)

                    Text("Record")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(state.selectedTab == .record ? .red : .secondary)
                        .offset(y: -10)
                }
                .frame(maxWidth: .infinity)

                tabButton(title: "Chords", systemImage: "music.note", tab: .chords)
                tabButton(title: "Theory", systemImage: "graduationcap", tab: .theory)
            }
            .frame(height: 80)
        }
        .frame(height: 80)
    }

    private func tabButton(title: String, systemImage: String, tab: AppState.AppTab) -> some View {
        Button {
            state.selectedTab = tab
        } label: {
            VStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.system(size: 20))
                Text(title)
                    .font(.system(size: 11, weight: .medium))
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 24)
            .foregroundColor(state.selectedTab == tab ? .accentColor : .secondary)
        }
    }
}
