import Foundation

/// Takes that came from the Android app's backup can be MP3 or M4A files. The mixer reads WAV, so it gets a copy.
public enum DecodedAudio {
    private static let lock = NSLock()

    public static var folder: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("decoded", isDirectory: true)
    }

    /// The file itself when it is a WAV file, or a copy that is made once. It can take a while.
    public static func wav(for file: URL) -> URL {
        guard Wav.info(url: file) == nil, FileManager.default.fileExists(atPath: file.path) else { return file }
        lock.lock()
        defer { lock.unlock() }
        let copy = folder.appendingPathComponent(file.lastPathComponent + ".wav")
        if Wav.info(url: copy) != nil { return copy }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let part = folder.appendingPathComponent(UUID().uuidString + ".part.wav")
        guard AudioRecorder.importAudioFile(from: file, to: part) != nil else { return file }
        try? FileManager.default.removeItem(at: copy)
        do {
            try FileManager.default.moveItem(at: part, to: copy)
            return copy
        } catch {
            try? FileManager.default.removeItem(at: part)
            return file
        }
    }
}
