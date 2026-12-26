import SwiftUI
import UIKit
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Takes the touches for something that is played: many fingers at once, without the wait of a scroll view,
/// and with an end for every note, even when iOS takes the touch away.
struct TouchSurface: UIViewRepresentable {
    /// What lies at a point: the number of a key or a pad.
    let itemAt: (CGPoint) -> Int?
    /// Whether a finger that slides on to the next one plays that, too.
    var slides = false
    let onDown: (Int, CGPoint) -> Void
    let onUp: (Int) -> Void

    func makeUIView(context: Context) -> Surface { Surface() }

    func updateUIView(_ view: Surface, context: Context) {
        view.itemAt = itemAt
        view.slides = slides
        view.onDown = onDown
        view.onUp = onUp
    }

    static func dismantleUIView(_ view: Surface, coordinator: ()) { view.letGo() }

    final class Surface: UIView {
        var itemAt: (CGPoint) -> Int? = { _ in nil }
        var slides = false
        var onDown: (Int, CGPoint) -> Void = { _, _ in }
        var onUp: (Int) -> Void = { _ in }

        private var held: [ObjectIdentifier: Int] = [:]

        init() {
            super.init(frame: .zero)
            isMultipleTouchEnabled = true
            isExclusiveTouch = false
            backgroundColor = .clear
        }

        required init?(coder: NSCoder) { return nil }

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
            for touch in touches { move(touch) }
        }

        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard slides else { return }
            for touch in touches { move(touch) }
        }

        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
            for touch in touches { end(ObjectIdentifier(touch)) }
        }

        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
            for touch in touches { end(ObjectIdentifier(touch)) }
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if window == nil { letGo() }
        }

        func letGo() {
            for touch in Array(held.keys) { end(touch) }
        }

        private func move(_ touch: UITouch) {
            let id = ObjectIdentifier(touch)
            let point = touch.location(in: self)
            let item = itemAt(point)
            guard item != held[id] else { return }
            end(id)
            guard let item else { return }
            let isHeldAlready = held.values.contains(item)
            held[id] = item
            if !isHeldAlready { onDown(item, point) }
        }

        private func end(_ touch: ObjectIdentifier) {
            guard let item = held.removeValue(forKey: touch), !held.values.contains(item) else { return }
            onUp(item)
        }
    }
}

extension View {
    /// Plays `item` for as long as a finger is on it.
    func played(_ item: Int, name: String, onDown: @escaping (Int) -> Void, onUp: @escaping (Int) -> Void) -> some View {
        accessibilityElement(children: .ignore)
            .accessibilityLabel(name)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction {
                onDown(item)
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { onUp(item) }
            }
            .overlay(
                TouchSurface(itemAt: { _ in item }, onDown: { item, _ in onDown(item) }, onUp: onUp)
                    .accessibilityHidden(true)
            )
    }
}

/// Opens the MIDI controller, and shows whether anything listens to it.
struct MidiOutButton: View {
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var midi = MidiOutputEngine.shared
    @State private var isOpen = false

    var body: some View {
        Button {
            isOpen = true
        } label: {
            HStack(spacing: 5) {
                SwiftUI.Circle()
                    .fill(midi.hasReceiver ? palette.good : palette.onSurfaceVariant.opacity(0.45))
                    .frame(width: 7, height: 7)
                Text("MIDI")
                    .font(.subheadline.weight(.semibold))
            }
            .padding(.horizontal, 10)
            .frame(minHeight: 34)
            .background(palette.surfaceContainerHigh)
            .foregroundColor(palette.onSurface)
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("MIDI out")
        .accessibilityValue(midi.hasReceiver ? "Connected" : "Not connected")
        .sheet(isPresented: $isOpen) {
            NavigationStack { MidiControllerView(isSheet: true) }
        }
    }
}

/// The keys of a piano, as many as there is room for.
struct KeyboardView: View {
    @Environment(\.studioPalette) private var palette
    /// The key on the left. It has to be a C.
    let lowest: Int
    /// Nil shows as many as there is room for.
    var whiteKeys: Int?
    var down: Set<Int> = []
    /// What is written on the keys. Without it the white ones have their names.
    var marks: [Int: KeyMarking]?
    let onDown: (Int) -> Void
    var onUp: (Int) -> Void = { _ in }

    struct KeyMarking {
        let text: String
        let color: Color
        let ink: Color
    }

    static func whiteKeys(in width: CGFloat) -> Int { max(8, Int(width / 46)) }

    var body: some View {
        GeometryReader { geo in
            let layout = PianoLayout(from: lowest, whiteKeys: whiteKeys ?? Self.whiteKeys(in: geo.size.width), size: geo.size)
            ZStack(alignment: .topLeading) {
                ForEach(layout.keys) { key in
                    face(of: key)
                        .frame(width: key.frame.width, height: key.frame.height)
                        .offset(x: key.frame.minX, y: key.frame.minY)
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(name(of: key.midi))
                        .accessibilityAddTraits(.isButton)
                        .accessibilityAction {
                            onDown(key.midi)
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { onUp(key.midi) }
                        }
                }
                TouchSurface(itemAt: { layout.key(at: $0) }, slides: true, onDown: { key, _ in onDown(key) }, onUp: onUp)
                    .accessibilityHidden(true)
            }
        }
    }

    private func name(of midi: Int) -> String {
        guard let marks else { return Tunings.label(midi) }
        return marks[midi].map { "\($0.text), \(Tunings.label(midi))" } ?? "\(Tunings.label(midi)), not in the scale"
    }

    private func face(of key: PianoLayout.Key) -> some View {
        let isDown = down.contains(key.midi)
        let shape = RoundedRectangle(cornerRadius: key.isBlack ? 4 : 6, style: .continuous)
        return shape
            .fill(isDown ? (key.isBlack ? palette.primary : palette.primaryContainer) : (key.isBlack ? InstrumentColors.ebony : InstrumentColors.ivory))
            .overlay(shape.stroke(key.isBlack ? Color.black.opacity(0.5) : InstrumentColors.keyLine.opacity(0.6), lineWidth: 1))
            .overlay(alignment: .bottom) {
                if let marks {
                    if let mark = marks[key.midi] {
                        Text(mark.text)
                            .font(.system(size: 11, weight: .bold))
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                            .foregroundColor(mark.ink)
                            .frame(width: min(24, key.frame.width - 2), height: min(24, key.frame.width - 2))
                            .background(mark.color)
                            .clipShape(SwiftUI.Circle())
                            .padding(.bottom, 7)
                    }
                } else if !key.isBlack {
                    let isC = key.midi % 12 == 0
                    Text(Tunings.label(key.midi))
                        .font(.system(size: isC ? 13 : 11, weight: isC ? .bold : .regular))
                        .foregroundColor(isDown ? palette.onPrimaryContainer : isC ? InstrumentColors.ebony : Color(hex: 0x6E6E68))
                        .padding(.bottom, 10)
                }
            }
    }
}
