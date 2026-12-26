import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct SessionDetailView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let ideaId: String

    @State private var currentTab: DetailTab = .takes
    @State private var showDetailsBar = false

    public enum DetailTab: String, CaseIterable {
        case takes = "Takes"
        case lyrics = "Lyrics"
        case music = "Music"
        case notes = "Notes"
    }

    public init(ideaId: String) {
        self.ideaId = ideaId
    }

    private var idea: Idea? {
        state.repository.ideas.first(where: { $0.id == ideaId })
    }

    public var body: some View {
        VStack(spacing: 0) {
            if let idea = idea {
                detailsBar(idea)

                Picker("Tab", selection: $currentTab) {
                    ForEach(DetailTab.allCases, id: \.self) { tab in
                        Text(tab.rawValue).tag(tab)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)

                Group {
                    switch currentTab {
                    case .takes:
                        TakesTabView(idea: idea)
                    case .lyrics:
                        LyricsTabView(idea: idea)
                    case .music:
                        MusicTabView(idea: idea)
                    case .notes:
                        NotesTabView(ideaId: idea.id, text: idea.notes)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "exclamationmark.triangle")
                        .font(.system(size: 40))
                        .foregroundColor(palette.onSurfaceVariant)
                    Text("Session not found")
                        .font(.headline)
                        .foregroundColor(palette.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(idea?.title ?? "Session")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                if let idea = idea {
                    Button {
                        state.push(.studio(idea.id))
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "slider.horizontal.3")
                            Text("Studio")
                        }
                        .font(.subheadline.weight(.semibold))
                    }
                }

                Button {
                    withAnimation { showDetailsBar.toggle() }
                } label: {
                    Image(systemName: showDetailsBar ? "info.circle.fill" : "info.circle")
                }
                .accessibilityLabel(showDetailsBar ? "Hide the details" : "Title, tempo, key and tags")
            }
        }
    }

    @ViewBuilder
    private func detailsBar(_ idea: Idea) -> some View {
        if showDetailsBar {
            VStack(alignment: .leading, spacing: 10) {
                field("Session title", idea.title) { new in state.repository.updateIdea(id: idea.id) { $0.title = new } }

                FlowLayout(horizontalSpacing: 14, verticalSpacing: 8) {
                    labelled("BPM") {
                        NumberBox("Beats per minute", value: idea.bpm, range: 30...300) { new in
                            state.repository.updateIdea(id: idea.id) { $0.bpm = new }
                        }
                        .frame(width: 60)
                    }
                    labelled("Key") {
                        field("Key", idea.musicalKey) { new in state.repository.updateIdea(id: idea.id) { $0.musicalKey = new } }
                            .autocorrectionDisabled()
                            .frame(width: 64)
                    }
                    labelled("Capo") {
                        Stepper(value: Binding(
                            get: { idea.capo },
                            set: { new in state.repository.updateIdea(id: idea.id) { $0.capo = new } }
                        ), in: 0...11) {
                            Text(idea.capo == 0 ? "off" : "\(idea.capo)").font(.subheadline.monospacedDigit()).frame(width: 26)
                        }
                        .fixedSize()
                        .accessibilityLabel("Capo")
                        .accessibilityValue(idea.capo == 0 ? "off" : "\(idea.capo)")
                    }
                }

                labelled("Tags") {
                    field("comma, separated, tags", idea.tagsCsv) { new in state.repository.updateIdea(id: idea.id) { $0.tagsCsv = new } }
                        .accessibilityLabel("Tags")
                }
            }
            .padding(14)
            .background(palette.surfaceContainerLow)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }

    private func labelled<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        HStack(spacing: 6) {
            Text(title).font(.caption).foregroundColor(palette.onSurfaceVariant).accessibilityHidden(true)
            content()
        }
    }

    private func field(_ title: String, _ text: String, _ onChange: @escaping (String) -> Void) -> some View {
        TextField(title, text: Binding(get: { text }, set: { new in if new != text { onChange(new) } }))
            .textFieldStyle(.roundedBorder)
            .submitLabel(.done)
            .accessibilityLabel(title)
    }
}

// MARK: - Notes
struct NotesTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let ideaId: String
    @State private var text: String

    init(ideaId: String, text: String) {
        self.ideaId = ideaId
        _text = State(initialValue: text)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Session notes and ideas")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                KeyboardDone()
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)

            TextEditor(text: $text)
                .scrollContentBackground(.hidden)
                .padding(12)
                .background(palette.surfaceContainerLow)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
                .accessibilityLabel("Notes")
                .onChange(of: text) { new in
                    state.repository.updateIdea(id: ideaId) { $0.notes = new }
                }
        }
    }
}

/// Shows while the keyboard is up, as a page of text has no key that closes it.
struct KeyboardDone: View {
    @State private var isShown = false

    var body: some View {
        ZStack {
            if isShown {
                Button("Done") { Keyboard.close() }.font(.subheadline.weight(.semibold))
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in isShown = true }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in isShown = false }
    }
}
