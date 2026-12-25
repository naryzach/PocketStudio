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

    public func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0

        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x + size.width > maxWidth && x > 0 {
                x = 0
                y += rowHeight + verticalSpacing
                rowHeight = 0
            }
            rowHeight = max(rowHeight, size.height)
            x += size.width + horizontalSpacing
        }
        return CGSize(width: min(maxWidth, x), height: y + rowHeight)
    }

    public func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x + size.width > bounds.maxX && x > bounds.minX {
                x = bounds.minX
                y += rowHeight + verticalSpacing
                rowHeight = 0
            }
            view.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            rowHeight = max(rowHeight, size.height)
            x += size.width + horizontalSpacing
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
                }
                Text(label)
                    .font(.subheadline.weight(selected ? .semibold : .medium))
                    .lineLimit(1)
                if let trailing = trailingIcon {
                    Image(systemName: trailing)
                        .font(.caption2.weight(.semibold))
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
