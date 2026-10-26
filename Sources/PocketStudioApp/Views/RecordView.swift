import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

public struct RecordView: View {
    @EnvironmentObject var state: AppState
    @State private var recordTime: Double = 0.0
    @State private var timer: Timer? = nil

    public init() {}

    public var body: some View {
        VStack(spacing: 24) {
            Spacer()

            // Timer display
            Text(timeString(recordTime))
                .font(.system(size: 54, weight: .thin, design: .monospaced))
                .foregroundColor(state.isRecording ? .red : .primary)

            // Simulated live meter / waveform
            HStack(spacing: 4) {
                ForEach(0..<24) { i in
                    RoundedRectangle(cornerRadius: 2)
                        .fill(state.isRecording ? Color.red : Color.secondary.opacity(0.3))
                        .frame(width: 6, height: CGFloat(state.isRecording ? (20 + (i * 7) % 50) : 12))
                }
            }
            .frame(height: 60)

            Spacer()

            // Controls
            HStack(spacing: 40) {
                Button {
                    // Backing track options
                } label: {
                    VStack {
                        Image(systemName: "headphones")
                            .font(.system(size: 22))
                        Text("Backing")
                            .font(.caption)
                    }
                }
                .foregroundColor(.secondary)

                // Big Record Button
                Button {
                    toggleRecording()
                } label: {
                    ZStack {
                        SwiftUI.Circle()
                            .stroke(Color.red, lineWidth: 4)
                            .frame(width: 84, height: 84)

                        if state.isRecording {
                            RoundedRectangle(cornerRadius: 6)
                                .fill(Color.red)
                                .frame(width: 32, height: 32)
                        } else {
                            SwiftUI.Circle()
                                .fill(Color.red)
                                .frame(width: 68, height: 68)
                        }
                    }
                }

                Button {
                    // Metronome toggle
                } label: {
                    VStack {
                        Image(systemName: "metronome")
                            .font(.system(size: 22))
                        Text("Click")
                            .font(.caption)
                    }
                }
                .foregroundColor(.secondary)
            }
            .padding(.bottom, 40)
        }
        .navigationTitle("Record")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button("Done") {
                    state.selectedTab = .sessions
                }
            }
        }
    }

    private func toggleRecording() {
        if state.isRecording {
            state.isRecording = false
            timer?.invalidate()
            timer = nil

            // Save take if we have an active idea
            if let active = state.activeIdea {
                let durationMs = Int64(recordTime * 1000)
                let takeCount = state.repository.takes.filter { $0.ideaId == active.id }.count + 1
                let take = Take(
                    ideaId: active.id,
                    fileName: "\(UUID().uuidString).wav",
                    label: "Take \(takeCount)",
                    durationMs: max(1000, durationMs),
                    sizeBytes: max(1000, durationMs * 96),
                    createdAt: Int64(Date().timeIntervalSince1970 * 1000)
                )
                state.repository.addTake(take)
            }
            recordTime = 0
        } else {
            state.isRecording = true
            recordTime = 0
            timer = Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { _ in
                recordTime += 0.1
            }
        }
    }

    private func timeString(_ seconds: Double) -> String {
        let total = Int(seconds)
        let m = total / 60
        let s = total % 60
        let ms = Int((seconds.truncatingRemainder(dividingBy: 1.0)) * 10)
        return String(format: "%02d:%02d.%d", m, s, ms)
    }
}
