import SwiftUI
import UIKit
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

struct LyricsTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    let idea: Idea

    @State private var text: String
    @StateObject private var cursor = TextCursor()

    init(idea: Idea) {
        self.idea = idea
        _text = State(initialValue: idea.lyrics)
    }

    /// The chords of the key. Without one, those of the song, and then a few that most songs use.
    private var offered: [String] {
        let ofKey = Chords.keyChords(idea.musicalKey)
        if !ofKey.isEmpty { return ofKey }
        var seen = Set<String>()
        return (Chords.chordsIn(text) + ["C", "G", "Am", "F", "D", "Em"]).filter { seen.insert($0).inserted }.prefix(10).map { $0 }
    }

    var body: some View {
        let chords = Chords.chordsIn(text)
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                transposeButton("♭ Down", "Transpose down", by: -1, hasChords: !chords.isEmpty)
                transposeButton("♯ Up", "Transpose up", by: 1, hasChords: !chords.isEmpty)
                if !chords.isEmpty {
                    let best = Chords.suggestCapo(chords)
                    Text(best == 0 ? "Easiest without a capo" : "Easiest with capo \(best)")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
                KeyboardDone()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(palette.surfaceContainerLow)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(offered, id: \.self) { chord in
                        Button(chord) { insert("[\(chord)]") }
                            .buttonStyle(.plain)
                            .font(.subheadline.weight(.bold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.secondaryContainer)
                            .foregroundColor(palette.onSecondaryContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .accessibilityLabel("Insert \(chord)")
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }

            ZStack(alignment: .topLeading) {
                LyricsBox(text: $text, cursor: cursor, color: UIColor(palette.onSurface))
                if text.isEmpty {
                    Text("Write lyrics here. Put a chord before the word it falls on, like [Am]Walking [G]down. Everything is saved as you go.")
                        .foregroundColor(palette.onSurfaceVariant)
                        .padding(14)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.bottom, 16)
        }
        .onChange(of: text) { new in
            state.repository.updateIdea(id: idea.id) { $0.lyrics = new }
        }
    }

    private func insert(_ chord: String) {
        if let changed = cursor.insert(chord) {
            text = changed
        } else {
            text += (text.isEmpty || text.hasSuffix("\n") || text.hasSuffix(" ") ? "" : " ") + chord
        }
    }

    private func transposeButton(_ title: String, _ label: String, by semitones: Int, hasChords: Bool) -> some View {
        Button {
            text = Chords.transposeText(text, semitones: semitones)
            // A song without a key does not get one from this.
            state.repository.updateIdea(id: idea.id) {
                if !$0.musicalKey.isEmpty { $0.musicalKey = Chords.transpose($0.musicalKey, semitones: semitones) }
            }
        } label: {
            Text(title)
                .font(.caption.weight(.bold))
                .padding(.horizontal, 10)
                .padding(.vertical, 9)
                .background(palette.surfaceContainerHigh)
                .foregroundColor(palette.onSurface)
                .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
        .disabled(!hasChords)
        .opacity(hasChords ? 1 : 0.45)
        .accessibilityLabel(label)
    }
}

/// Knows where the cursor is, so that a chord goes there. SwiftUI's own text box doesn't tell before iOS 18.
@MainActor
final class TextCursor: ObservableObject {
    weak var view: UITextView?

    /// Returns the whole text afterwards, or nil when nobody is writing in the box.
    func insert(_ new: String) -> String? {
        guard let view, view.isFirstResponder else { return nil }
        view.insertText(new)
        return view.text
    }
}

private struct LyricsBox: UIViewRepresentable {
    @Binding var text: String
    let cursor: TextCursor
    let color: UIColor

    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.delegate = context.coordinator
        view.backgroundColor = .clear
        view.font = .preferredFont(forTextStyle: .body)
        view.adjustsFontForContentSizeCategory = true
        view.textContainerInset = UIEdgeInsets(top: 12, left: 9, bottom: 12, right: 9)
        view.keyboardDismissMode = .interactive
        view.accessibilityLabel = "Lyrics"
        view.text = text
        cursor.view = view
        return view
    }

    func updateUIView(_ view: UITextView, context: Context) {
        context.coordinator.text = $text
        view.textColor = color
        // While letters are put together (as in Japanese) the text must not be touched.
        if view.text != text, view.markedTextRange == nil { view.text = text }
    }

    func makeCoordinator() -> Coordinator { Coordinator(text: $text) }

    final class Coordinator: NSObject, UITextViewDelegate {
        var text: Binding<String>
        init(text: Binding<String>) { self.text = text }

        func textViewDidChange(_ textView: UITextView) { text.wrappedValue = textView.text }
    }
}
