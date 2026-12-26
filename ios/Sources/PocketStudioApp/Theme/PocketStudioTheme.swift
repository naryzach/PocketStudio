import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

/// Exact Warm Parchment & Studio Teal palette ported from Android `Theme.kt`.
public struct StudioPalette: Equatable, Sendable {
    public let primary: Color
    public let onPrimary: Color
    public let primaryContainer: Color
    public let onPrimaryContainer: Color

    public let secondary: Color
    public let onSecondary: Color
    public let secondaryContainer: Color
    public let onSecondaryContainer: Color

    public let tertiary: Color
    public let onTertiary: Color
    public let tertiaryContainer: Color
    public let onTertiaryContainer: Color

    public let background: Color
    public let onBackground: Color
    public let surface: Color
    public let onSurface: Color
    public let surfaceVariant: Color
    public let onSurfaceVariant: Color

    public let surfaceContainerLowest: Color
    public let surfaceContainerLow: Color
    public let surfaceContainer: Color
    public let surfaceContainerHigh: Color
    public let surfaceContainerHighest: Color

    public let outline: Color
    public let outlineVariant: Color

    public let error: Color
    public let onError: Color
    public let errorContainer: Color
    public let onErrorContainer: Color

    // StudioColors
    public let record: Color
    public let onRecord: Color
    public let recordContainer: Color
    public let wave: Color
    public let wavePlayed: Color
    public let good: Color
    public let warn: Color

    public static let light = StudioPalette(
        primary: Color(hex: 0x1F6F6B),
        onPrimary: Color(hex: 0xFFFFFF),
        primaryContainer: Color(hex: 0xC7EBE6),
        onPrimaryContainer: Color(hex: 0x00201E),

        secondary: Color(hex: 0x6A5A3C),
        onSecondary: Color(hex: 0xFFFFFF),
        secondaryContainer: Color(hex: 0xF1E2C0),
        onSecondaryContainer: Color(hex: 0x241A04),

        tertiary: Color(hex: 0xB4532A),
        onTertiary: Color(hex: 0xFFFFFF),
        tertiaryContainer: Color(hex: 0xFFDBCC),
        onTertiaryContainer: Color(hex: 0x390C00),

        background: Color(hex: 0xF6F3EE),
        onBackground: Color(hex: 0x1C1C19),
        surface: Color(hex: 0xF6F3EE),
        onSurface: Color(hex: 0x1C1C19),
        surfaceVariant: Color(hex: 0xE6E1D6),
        onSurfaceVariant: Color(hex: 0x50524B),

        surfaceContainerLowest: Color(hex: 0xFFFFFF),
        surfaceContainerLow: Color(hex: 0xF1EEE7),
        surfaceContainer: Color(hex: 0xEBE7DE),
        surfaceContainerHigh: Color(hex: 0xE5E1D7),
        surfaceContainerHighest: Color(hex: 0xDFDBD0),

        outline: Color(hex: 0x7F8179),
        outlineVariant: Color(hex: 0xD0CCBF),

        error: Color(hex: 0xBA1A1A),
        onError: .white,
        errorContainer: Color(hex: 0xFFDAD6),
        onErrorContainer: Color(hex: 0x410002),

        record: Color(hex: 0xE5483D),
        onRecord: Color(hex: 0xFFFFFF),
        recordContainer: Color(hex: 0xFFDAD5),
        wave: Color(hex: 0xB4BFBC),
        wavePlayed: Color(hex: 0x1F6F6B),
        good: Color(hex: 0x2E9E5B),
        warn: Color(hex: 0xD97706)
    )

    public static let dark = StudioPalette(
        primary: Color(hex: 0x7FD6C8),
        onPrimary: Color(hex: 0x00201E),
        primaryContainer: Color(hex: 0x004F4B),
        onPrimaryContainer: Color(hex: 0xC7EBE6),

        secondary: Color(hex: 0xD7C6A0),
        onSecondary: Color(hex: 0x241A04),
        secondaryContainer: Color(hex: 0x4B3F25),
        onSecondaryContainer: Color(hex: 0xF1E2C0),

        tertiary: Color(hex: 0xFFB597),
        onTertiary: Color(hex: 0x390C00),
        tertiaryContainer: Color(hex: 0x7F3010),
        onTertiaryContainer: Color(hex: 0xFFDBCC),

        background: Color(hex: 0x14161C),
        onBackground: Color(hex: 0xE5E2DA),
        surface: Color(hex: 0x14161C),
        onSurface: Color(hex: 0xE5E2DA),
        surfaceVariant: Color(hex: 0x2A2E36),
        onSurfaceVariant: Color(hex: 0xB9BCB3),

        surfaceContainerLowest: Color(hex: 0x0F1115),
        surfaceContainerLow: Color(hex: 0x1A1D24),
        surfaceContainer: Color(hex: 0x1E2229),
        surfaceContainerHigh: Color(hex: 0x282C34),
        surfaceContainerHighest: Color(hex: 0x32363F),

        outline: Color(hex: 0x8A8D86),
        outlineVariant: Color(hex: 0x3D414A),

        error: Color(hex: 0xFFB4AB),
        onError: Color(hex: 0x690005),
        errorContainer: Color(hex: 0x93000A),
        onErrorContainer: Color(hex: 0xFFDAD6),

        record: Color(hex: 0xFF6B5E),
        onRecord: Color(hex: 0x3A0905),
        recordContainer: Color(hex: 0x5E1A14),
        wave: Color(hex: 0x4E5A58),
        wavePlayed: Color(hex: 0x7FD6C8),
        good: Color(hex: 0x55C987),
        warn: Color(hex: 0xF2A33C)
    )

    public static func forScheme(_ scheme: ColorScheme) -> StudioPalette {
        scheme == .dark ? .dark : .light
    }
}

public enum StudioRadius {
    public static let xs: CGFloat = 6
    public static let sm: CGFloat = 10
    public static let md: CGFloat = 14
    public static let lg: CGFloat = 20
    public static let xl: CGFloat = 28
}

/// Exact PadGrid, SongBuilder, Piano, and DrumKit instrument colors.
public enum InstrumentColors {
    public static func padColor(_ tone: Pads.Tone) -> Color {
        switch tone {
        case .kick: return Color(hex: 0xB4532A)
        case .snare: return Color(hex: 0x5B6B8C)
        case .hat: return Color(hex: 0xB98A1F)
        case .tom: return Color(hex: 0x2F7FA3)
        case .cymbal: return Color(hex: 0x9A7418)
        case .clap: return Color(hex: 0x7C5CE0)
        case .perc: return Color(hex: 0x3E8E5A)
        case .home: return Color(hex: 0x1F8A70)
        case .away: return Color(hex: 0x3F7CB8)
        case .tension: return Color(hex: 0xD0782A)
        case .chord: return Color(hex: 0x7C5CE0)
        case .root: return Color(hex: 0x1F8A70)
        case .note: return Color(hex: 0x4A5568)
        }
    }

    public static let layerColors: [Color] = [
        Color(hex: 0x1F6F6B),
        Color(hex: 0xB4532A),
        Color(hex: 0x6B4FBB),
        Color(hex: 0xB5446E),
        Color(hex: 0x2F6FB0),
        Color(hex: 0x6F7A2A)
    ]

    public static let layerNames = ["Vocals", "Guitar", "Bass", "Keys", "Drums", "Other"]

    public static func layerColor(_ index: Int) -> Color {
        layerColors[((index % layerColors.count) + layerColors.count) % layerColors.count]
    }

    // Piano keys
    public static let ivory = Color(hex: 0xFAF8F2)
    public static let ebony = Color(hex: 0x1C1C1E)
    public static let keyLine = Color(hex: 0x9A9A94)
    public static let scoreLit = Color(hex: 0x7C5CE0)
    public static let tabLit = Color(hex: 0xE8821E)

    // Acoustic Drum Kit
    public static let kitCream = Color(hex: 0xF6EFDD)
    public static let kitInk = Color(hex: 0x3B342A)
    public static let kitMetal = Color(hex: 0x9AA0AA)
    public static let kitMetalLight = Color(hex: 0xD3D8E0)
    public static let kitGoldLight = Color(hex: 0xEFCB6B)
    public static let kitGoldDark = Color(hex: 0xB9861C)
    public static let kitGoldRim = Color(hex: 0x8A6210)
    public static let kitTom = Color(hex: 0x3F7CB8)
    public static let kitFloorTom = Color(hex: 0x356C9F)
    public static let kitSnare = Color(hex: 0x5B6B8C)
    public static let kitKick = Color(hex: 0xB4532A)
    public static let kitPad = Color(hex: 0x7C5CE0)
}

private struct StudioPaletteKey: EnvironmentKey {
    static let defaultValue: StudioPalette = .light
}

public extension EnvironmentValues {
    var studioPalette: StudioPalette {
        get { self[StudioPaletteKey.self] }
        set { self[StudioPaletteKey.self] = newValue }
    }
}

public struct PocketStudioThemeModifier: ViewModifier {
    @Environment(\.colorScheme) private var systemScheme
    let mode: ThemeMode

    private var effectiveScheme: ColorScheme {
        switch mode {
        case .system: return systemScheme
        case .light: return .light
        case .dark: return .dark
        }
    }

    private var preferredScheme: ColorScheme? {
        switch mode {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    public func body(content: Content) -> some View {
        let palette = StudioPalette.forScheme(effectiveScheme)
        content
            .environment(\.studioPalette, palette)
            .preferredColorScheme(preferredScheme)
            .tint(palette.primary)
    }
}

public extension View {
    func pocketStudioTheme(mode: ThemeMode) -> some View {
        modifier(PocketStudioThemeModifier(mode: mode))
    }
}

/// Reusable collapsible card matching Android's `Collapsible`:
/// `surfaceContainerLow`, 14pt radius, right-aligned collapsed summary + rotating chevron.
public struct CollapsibleCard<Content: View>: View {
    @Environment(\.studioPalette) private var palette
    let title: String
    let summary: String
    let icon: String?
    @State private var expanded: Bool
    @ViewBuilder let content: () -> Content

    public init(
        title: String,
        summary: String = "",
        icon: String? = nil,
        initiallyExpanded: Bool = true,
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.title = title
        self.summary = summary
        self.icon = icon
        self._expanded = State(initialValue: initiallyExpanded)
        self.content = content
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.22)) {
                    expanded.toggle()
                }
            } label: {
                HStack(spacing: 8) {
                    if let icon = icon {
                        Image(systemName: icon)
                            .font(.subheadline)
                            .foregroundColor(palette.primary)
                    }
                    Text(title)
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    Spacer(minLength: 8)
                    if !expanded && !summary.isEmpty {
                        Text(summary)
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .lineLimit(1)
                            .multilineTextAlignment(.trailing)
                    }
                    Image(systemName: "chevron.down")
                        .font(.caption.weight(.semibold))
                        .foregroundColor(palette.onSurfaceVariant)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(title)
            .accessibilityValue(expanded ? "Open" : summary.isEmpty ? "Closed" : "Closed, \(summary)")
            .accessibilityAddTraits(.isHeader)

            if expanded {
                VStack(alignment: .leading, spacing: 12) {
                    content()
                }
                .padding(.horizontal, 14)
                .padding(.bottom, 14)
                .transition(.opacity)
            }
        }
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous)
                .stroke(palette.outlineVariant.opacity(0.45), lineWidth: 0.5)
        )
    }
}

/// Reusable wrapping flow layout (iOS 16+ `Layout` protocol) matching Compose `FlowRow`.
public struct FlowLayout: Layout {
    public var horizontalSpacing: CGFloat
    public var verticalSpacing: CGFloat

    public init(horizontalSpacing: CGFloat = 8, verticalSpacing: CGFloat = 8) {
        self.horizontalSpacing = horizontalSpacing
        self.verticalSpacing = verticalSpacing
    }

    private func place(_ subviews: Subviews, in maxWidth: CGFloat) -> (frames: [CGRect], size: CGSize) {
        var frames: [CGRect] = []
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var width: CGFloat = 0
        for view in subviews {
            var size = view.sizeThatFits(.unspecified)
            // One that is wider than the screen gets as much as there is.
            if size.width > maxWidth { size = view.sizeThatFits(ProposedViewSize(width: maxWidth, height: nil)) }
            size.width = min(size.width, maxWidth)
            if x + size.width > maxWidth && x > 0 {
                x = 0
                y += rowHeight + verticalSpacing
                rowHeight = 0
            }
            frames.append(CGRect(origin: CGPoint(x: x, y: y), size: size))
            width = max(width, x + size.width)
            rowHeight = max(rowHeight, size.height)
            x += size.width + horizontalSpacing
        }
        return (frames, CGSize(width: width, height: y + rowHeight))
    }

    public func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        place(subviews, in: proposal.width ?? .infinity).size
    }

    public func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (view, frame) in zip(subviews, place(subviews, in: bounds.width).frames) {
            view.place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY), proposal: ProposedViewSize(frame.size))
        }
    }
}

/// Reusable tactile pill chip matching Android FilterChip / AssistChip.
public struct StudioChip: View {
    @Environment(\.studioPalette) private var palette
    let label: String
    let selected: Bool
    let icon: String?
    let trailingIcon: String?
    let action: () -> Void

    public init(
        _ label: String,
        selected: Bool = false,
        icon: String? = nil,
        trailingIcon: String? = nil,
        action: @escaping () -> Void
    ) {
        self.label = label
        self.selected = selected
        self.icon = icon
        self.trailingIcon = trailingIcon
        self.action = action
    }

    public var body: some View {
        Button(action: action) {
            HStack(spacing: 5) {
                if let icon = icon {
                    Image(systemName: icon)
                        .font(.caption.weight(.semibold))
                        .accessibilityHidden(true)
                }
                Text(label)
                    .font(.subheadline.weight(selected ? .semibold : .medium))
                    .lineLimit(1)
                if let trailing = trailingIcon {
                    Image(systemName: trailing)
                        .font(.caption2.weight(.semibold))
                        .accessibilityHidden(true)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(selected ? palette.primaryContainer : palette.surfaceContainerHigh)
            .foregroundColor(selected ? palette.onPrimaryContainer : palette.onSurface)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous)
                    .stroke(selected ? palette.primary.opacity(0.45) : palette.outlineVariant, lineWidth: 0.75)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// A row that tells what the app is busy with.
struct JobRow: View {
    @Environment(\.studioPalette) private var palette
    let title: String

    init(_ title: String) { self.title = title }

    var body: some View {
        HStack(spacing: 10) {
            ProgressView()
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundColor(palette.onSurface)
        }
        .accessibilityElement(children: .combine)
    }
}

/// A small field for a whole number. Empty means 0, which stands for "not set".
struct NumberBox: View {
    @Environment(\.studioPalette) private var palette
    let label: String
    let value: Int
    let range: ClosedRange<Int>
    let onChange: (Int) -> Void

    @State private var text: String
    @FocusState private var isFocused: Bool

    init(_ label: String, value: Int, range: ClosedRange<Int>, onChange: @escaping (Int) -> Void) {
        self.label = label
        self.value = value
        self.range = range
        self.onChange = onChange
        _text = State(initialValue: Self.shown(value))
    }

    private static func shown(_ value: Int) -> String { value > 0 ? String(value) : "" }

    var body: some View {
        TextField("–", text: $text)
            .keyboardType(.numberPad)
            .multilineTextAlignment(.center)
            .font(.subheadline.monospacedDigit())
            .foregroundColor(palette.onSurface)
            .frame(height: 34)
            .background(palette.surfaceContainerHighest)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .focused($isFocused)
            .accessibilityLabel(label)
            .onChange(of: text) { new in
                guard isFocused else { return }
                // Half a number, such as the 1 of 120, is not taken over. It is put right when the field is left.
                let number = Int(new) ?? 0
                if new.isEmpty || range.contains(number) { onChange(number) }
            }
            .onChange(of: isFocused) { now in
                guard now else {
                    if let number = Int(text), number > 0, !range.contains(number) {
                        let nearest = min(range.upperBound, max(range.lowerBound, number))
                        text = Self.shown(nearest)
                        onChange(nearest)
                    } else {
                        text = Self.shown(value)
                    }
                    return
                }
                // What is typed takes the place of the old number, wherever the finger landed.
                DispatchQueue.main.async {
                    UIApplication.shared.sendAction(#selector(UIResponder.selectAll(_:)), to: nil, from: nil, for: nil)
                }
            }
            .onChange(of: value) { new in
                if !isFocused { text = Self.shown(new) }
            }
    }
}

/// The sound of a take as bars. Tap it, or slide along it, to go to a place.
struct Waveform: View {
    @Environment(\.studioPalette) private var palette
    let peaks: [Float]
    let progress: Double
    var loop: ClosedRange<Double>?
    var height: CGFloat = 44
    let onSeek: (Double) -> Void

    /// Nil until it is clear whether the finger slides along the sound or scrolls the page.
    @State private var isSliding: Bool? = nil

    var body: some View {
        GeometryReader { space in
            Canvas { context, size in
                if let loop {
                    let area = CGRect(x: loop.lowerBound * size.width, y: 0, width: max(2, (loop.upperBound - loop.lowerBound) * size.width), height: size.height)
                    context.fill(Path(roundedRect: area, cornerRadius: 4), with: .color(palette.primaryContainer.opacity(0.7)))
                }
                let count = max(1, Int(size.width / 5))
                let bars = Self.bars(peaks, count: count)
                let step = size.width / CGFloat(count)
                for (i, amp) in bars.enumerated() {
                    let tall = max(3, CGFloat(amp) * (size.height - 4))
                    let bar = CGRect(x: CGFloat(i) * step + 1, y: (size.height - tall) / 2, width: max(1, step - 2), height: tall)
                    let isPlayed = progress > 0 && Double(i) / Double(count) < progress
                    context.fill(Path(roundedRect: bar, cornerRadius: 1.5), with: .color(isPlayed ? palette.wavePlayed : palette.wave))
                }
            }
            .contentShape(Rectangle())
            .onTapGesture(coordinateSpace: .local) { onSeek(Self.part(of: $0.x, space.size.width)) }
            // The page has to scroll under a finger that moves up or down, so only a sideways one counts.
            .simultaneousGesture(
                DragGesture(minimumDistance: 10)
                    .onChanged { drag in
                        let slides = isSliding ?? (abs(drag.translation.width) > abs(drag.translation.height))
                        isSliding = slides
                        if slides { onSeek(Self.part(of: drag.location.x, space.size.width)) }
                    }
                    .onEnded { _ in isSliding = nil }
            )
        }
        .frame(height: height)
        .accessibilityElement()
        .accessibilityLabel("Position")
        .accessibilityValue("\(Int((progress * 100).rounded())) percent")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: onSeek(min(1, progress + 0.05))
            case .decrement: onSeek(max(0, progress - 0.05))
            @unknown default: break
            }
        }
    }

    private static func part(of x: CGFloat, _ width: CGFloat) -> Double { max(0, min(1, Double(x / max(1, width)))) }

    /// The loudest of each stretch, so that the bars stand for the whole take. Without any, the line is flat.
    static func bars(_ peaks: [Float], count: Int) -> [Float] {
        guard count > 0 else { return [] }
        guard !peaks.isEmpty else { return Array(repeating: 0, count: count) }
        return (0..<count).map { i in
            let from = i * peaks.count / count
            let to = max(from + 1, (i + 1) * peaks.count / count)
            return peaks[from..<min(to, peaks.count)].max() ?? 0
        }
    }
}

enum Keyboard {
    static func close() {
        #if canImport(UIKit)
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        #endif
    }
}

public func formatClock(_ ms: Int64) -> String {
    let totalSec = max(0, Int(ms / 1000))
    return String(format: "%d:%02d", totalSec / 60, totalSec % 60)
}

public func formatClockTenths(_ ms: Int64) -> String {
    let clamped = max(0, ms)
    let totalSec = Int(clamped / 1000)
    let tenths = Int((clamped % 1000) / 100)
    return String(format: "%d:%02d.%d", totalSec / 60, totalSec % 60, tenths)
}
