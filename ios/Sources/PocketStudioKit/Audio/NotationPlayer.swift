import Foundation

/// Plays written music, and tells which place in it is heard.
@MainActor
public final class NotationPlayer: ObservableObject {
    @Published public private(set) var isPlaying = false
    @Published public private(set) var place: TabPosition?

    private var tune = 0
    private var placeAt: ((Double) -> TabPosition?)?
    private var timer: Timer?

    public init() {}

    deinit { timer?.invalidate() }

    public func play(_ events: [NoteEvent], sound: KeySound = .grand, placeAt: @escaping (Double) -> TabPosition?) {
        stop()
        guard !events.isEmpty else { return }
        tune = SoundPreview.shared.playEvents(events, sound: sound)
        self.placeAt = placeAt
        isPlaying = true
        let timer = Timer(timeInterval: 0.04, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in self?.follow() }
        }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    public func stop() {
        guard isPlaying else { return }
        if SoundPreview.shared.tuneNumber == tune { SoundPreview.shared.stopTune() }
        end()
    }

    private func follow() {
        guard isPlaying else { return }
        // Something else is played now, such as a chord that was tapped.
        guard SoundPreview.shared.tuneNumber == tune else { return end() }
        switch SoundPreview.shared.tuneState {
        case .making: break
        case .playing(let second):
            let now = placeAt?(second)
            if now != place { place = now }
        case .done: end()
        }
    }

    private func end() {
        timer?.invalidate()
        timer = nil
        placeAt = nil
        place = nil
        isPlaying = false
    }
}
