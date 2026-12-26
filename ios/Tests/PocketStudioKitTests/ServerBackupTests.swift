import XCTest
@testable import PocketStudioKit

/// Backups to a real WebDAV server on this computer.
final class ServerBackupTests: XCTestCase {
    private static var server: TestServer?
    private var file = URL(fileURLWithPath: "/")

    override func setUpWithError() throws {
        if Self.server == nil { Self.server = try TestServer() }
        file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".wav")
        try Data(repeating: 7, count: 2_000_000).write(to: file)
    }

    override func tearDown() { try? FileManager.default.removeItem(at: file) }

    override class func tearDown() {
        server?.stop()
        server = nil
    }

    private func server() throws -> TestServer { try XCTUnwrap(Self.server) }

    private func place(_ folder: String) async throws -> WebDavDestination {
        let address = try server().address
        let seen = try await PinnedTls.fetchFingerprint(of: try WebDavDestination.parse(address))
        return try WebDavDestination(
            address: address, user: TestServer.username, password: TestServer.password, folder: folder, trustedCertSha256: seen
        )
    }

    func testARecordingThereAndBackAgain() async throws {
        let nas = try await place("apps/Pocket Studio")
        try await nas.check()
        try await nas.upload(file, as: "take 1.wav", to: "audio")
        XCTAssertEqual(try server().files(in: "apps/Pocket Studio/audio"), ["take 1.wav"])
        let there = try await nas.list("audio")
        XCTAssertEqual(there.map(\.name), ["take 1.wav"])
        let back = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: back) }
        try await nas.download("take 1.wav", from: "audio", to: back)
        XCTAssertEqual(try Data(contentsOf: back), try Data(contentsOf: file))
    }

    func testServersThatCanNotRenameOrTakeNoHiddenNames() async throws {
        for folder in ["no-move", "no-hidden"] {
            try await place(folder).upload(file, as: "take.wav", to: "audio")
            XCTAssertEqual(try server().files(in: "\(folder)/audio"), ["take.wav"], folder)
        }
    }

    func testWhatBrokeOffEarlierIsClearedAway() async throws {
        let folder = try server().root.appendingPathComponent("left/audio", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for name in [".pocketstudio-a.wav.part", BackupNames.unfinished("b.wav"), "c.wav"] {
            try Data("x".utf8).write(to: folder.appendingPathComponent(name))
        }
        try await place("left").tidy("audio")
        XCTAssertEqual(try server().files(in: "left/audio"), ["c.wav"])
    }
}
