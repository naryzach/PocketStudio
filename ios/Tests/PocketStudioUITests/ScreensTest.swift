import XCTest

/// Goes through the app like a person would, and saves a picture of every screen.
/// The tests run in the order of their names on a new simulator, and each one goes on with the data of the one before.
final class ScreensTest: XCTestCase {
    private let app = XCUIApplication()
    private var isReporting = false

    override func setUp() {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .portrait
        // A plucked string in place of the microphone, so that nothing has to be allowed on the Mac.
        app.launchEnvironment["PRETEND_MICROPHONE"] = "1"
        app.launch()
    }

    override func tearDown() { XCUIDevice.shared.orientation = .portrait }

    /// Leaves the reason and what was on the screen next to the pictures. The build prints it.
    override func record(_ issue: XCTIssue) {
        // SwiftUI says this about its own bar above the keyboard, which has no size yet when it comes up.
        // It is left out before the app is asked for anything, because asking can bring up the next message.
        if issue.compactDescription.contains("Invalid frame dimension") { return }
        let folder = ProcessInfo.processInfo.environment["SCREENS"]
        if let folder, isReporting {
            // Something went wrong while the reason was being written down. Without this, nobody would know what.
            let file = URL(fileURLWithPath: folder).appendingPathComponent("problem-\(name.suffix(14).filter(\.isLetter))-\(ProcessInfo.processInfo.processIdentifier).txt")
            try? FileManager.default.createDirectory(atPath: folder, withIntermediateDirectories: true)
            try? Data("\(name), while reporting: \(issue.compactDescription)\n".utf8).write(to: file)
        }
        if let folder, !isReporting {
            isReporting = true
            defer { isReporting = false }
            let width = Int(min(app.frame.width, app.frame.height))
            let line = issue.sourceCodeContext.location?.lineNumber ?? 0
            let report = "\(name) on \(width), line \(line): \(issue.compactDescription)\n\(app.debugDescription)\n"
            try? FileManager.default.createDirectory(atPath: folder, withIntermediateDirectories: true)
            try? Data(report.utf8).write(to: URL(fileURLWithPath: folder).appendingPathComponent("problem-\(width)-\(line).txt"))
        }
        super.record(issue)
    }

    // MARK: - Helpers

    private func picture(_ name: String, after seconds: Double = 0.7) {
        Thread.sleep(forTimeInterval: seconds)
        guard let folder = ProcessInfo.processInfo.environment["SCREENS"] else { return }
        let size = app.frame.size
        let file = "\(Int(min(size.width, size.height)))-\(name).jpg"
        try? FileManager.default.createDirectory(atPath: folder, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().image.jpegData(compressionQuality: 0.7)?
            .write(to: URL(fileURLWithPath: folder).appendingPathComponent(file))
    }

    private func button(_ name: String) -> XCUIElement { app.buttons[name].firstMatch }

    /// The first button whose name starts like this.
    private func button(startingWith start: String) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", start)).firstMatch
    }

    private func tap(_ name: String, scroll: Bool = false, line: UInt = #line) {
        tap(button(name), name, scroll: scroll, line: line)
    }

    /// Scrolls down to the element first, when asked to.
    private func tap(_ element: XCUIElement, _ name: String, scroll: Bool = false, line: UInt = #line) {
        if scroll {
            for _ in 0..<12 where !(element.exists && element.isHittable) { app.swipeUp(velocity: .slow) }
            // Half under the tab bar it counts as reachable, but the tap would go to the bar.
            if element.exists, element.frame.maxY > app.frame.height - 110 { app.swipeUp(velocity: .slow) }
        }
        guard element.waitForExistence(timeout: 5) else {
            picture("99-missing-\(line)")
            return XCTFail("There is no \(name)", line: line)
        }
        element.tap()
    }

    /// Plays a key or a pad. They are drawn under one surface that takes all the fingers, so they are touched by place.
    private func play(_ name: String, holding seconds: Double = 0.3, line: UInt = #line) {
        let key = button(name)
        guard key.waitForExistence(timeout: 5) else {
            picture("99-missing-\(line)")
            return XCTFail("There is no \(name)", line: line)
        }
        key.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7)).press(forDuration: seconds)
    }

    /// Types into a field, in place of what is there.
    private func type(_ text: String, into label: String, line: UInt = #line) {
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ AND (elementType == %d OR elementType == %d OR elementType == %d)", label,
            XCUIElement.ElementType.textField.rawValue, XCUIElement.ElementType.textView.rawValue, XCUIElement.ElementType.searchField.rawValue)).firstMatch
        tap(field, "field \(label)", line: line)
        if let old = field.value as? String, !old.isEmpty, old != field.placeholderValue {
            field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: old.count))
        }
        field.typeText(text)
    }

    private func text(_ part: String) -> XCUIElement {
        app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", part)).firstMatch
    }

    private func see(_ part: String, within seconds: Double = 5, line: UInt = #line) {
        guard !text(part).waitForExistence(timeout: seconds) else { return }
        picture("99-missing-\(line)")
        XCTFail("\(part) is not on the screen", line: line)
    }

    private func back() { app.navigationBars.buttons.element(boundBy: 0).tap() }

    private func openSong(line: UInt = #line) { tap(button(startingWith: "My First Song"), "the first song", line: line) }

    // MARK: - Tests

    func testA_Recording() {
        picture("01-sessions", after: 1.5)
        openSong()
        picture("02-session")
        tap("Title, tempo, key and tags")
        type("first, acoustic", into: "Tags")
        picture("03-details")
        app.typeText("\n")
        tap("Hide the details")
        tap("Record")
        picture("04-record")
        tap("Start recording")
        picture("05-count-in", after: 0.3)
        XCTAssertTrue(button("Pause").waitForExistence(timeout: 5))
        picture("06-recording", after: 5)
        tap("Pause")
        picture("07-paused")
        tap("Resume")
        Thread.sleep(forTimeInterval: 1)
        tap("Stop and save recording")
        picture("08-saved", after: 2)
        XCTAssertTrue(button(startingWith: "Play ").waitForExistence(timeout: 5))
        picture("09-takes")
        tap(button(startingWith: "Play "), "the take")
        picture("10-playing", after: 1.5)
        tap(button(startingWith: "More for"), "the menu of the take")
        picture("11-take-menu")
        tap("Add a marker here")
        app.typeText("Good part")
        picture("12-marker")
        tap("Add")
        XCTAssertTrue(button("Play from Good part").waitForExistence(timeout: 5))
        picture("13-takes-marker")
    }

    func testB_Playing() {
        openSong()
        tap("Pads")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Kick'")).firstMatch.waitForExistence(timeout: 5))
        picture("20-pads")
        tap("Record")
        Thread.sleep(forTimeInterval: 2.6)
        let kick = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Kick'")).firstMatch
        for _ in 0..<4 { kick.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 0.1) }
        picture("21-pads-recording", after: 0)
        tap("Stop recording")
        see("Saved in the session", within: 15)
        picture("22-pads-saved", after: 0.2)
        back()

        tap("Loops")
        picture("23-loops")
        tap("Hear Warm pad")
        picture("24-loop-playing", after: 1.5)
        tap("Add Warm pad", scroll: true)
        see("to the mix", within: 20)
        picture("25-loop-added", after: 0.2)
        back()

        tap(button(startingWith: "Edit the notes of Warm pad"), "the notes", scroll: true)
        picture("26-notes", after: 1)
        // Right of the names of the notes, in the middle of the grid.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        picture("27-notes-one")
        tap("Play")
        picture("28-notes-playing", after: 1.5)
        tap("Stop")
        if button("Longer").exists { tap("Longer") } else { tap("Higher by a half step") }
        tap("Save")
        tap("Replace this take")
        see("Saved", within: 20)
        back()

        tap("Studio")
        picture("29-studio", after: 1)
        tap("Piano")
        picture("30-piano")
        play("C3")
        play("E3")
        tap("Record")
        Thread.sleep(forTimeInterval: 2.6)
        play("C3")
        play("G3")
        tap("Stop recording")
        see("Saved", within: 15)
        picture("31-piano-saved", after: 0.2)
        XCUIDevice.shared.orientation = .landscapeLeft
        picture("32-piano-landscape", after: 1.5)
    }

    func testC_Song() {
        openSong()
        tap("Studio")
        picture("40-studio", after: 1)
        app.swipeUp()
        picture("41-studio-layers")
        app.swipeDown()
        tap("Song builder")
        picture("42-song-builder", after: 1)
        tap("Add a lane")
        picture("43-add-lane")
        tap("Guitar")
        picture("44-lane", after: 1)
        tap("Add a clip to Vocals")
        picture("44a-add-clip", after: 1)
        tap(button(startingWith: "Take 1"), "Take 1")
        picture("44b-clip", after: 1.5)
        tap("Play the song")
        picture("44c-song-playing", after: 2)
        tap("Pause the song")
        tap("Song options")
        picture("45-song-options")
        tap("Insert a silent break…")
        picture("46-silent-break", after: 1)
        tap("Cancel")
        XCUIDevice.shared.orientation = .landscapeLeft
        picture("47-song-landscape", after: 1.5)
    }

    func testD_Writing() {
        openSong()
        tap("Lyrics")
        picture("50-lyrics")
        app.textViews.firstMatch.tap()
        app.typeText("La la la\n")
        picture("51-lyrics-typing")
        tap("Done")
        tap("Music")
        picture("52-tab")
        tap("Low E string, step 1")
        picture("53-tab-cell")
        tap("Fret 3")
        picture("54-tab-note")
        tap("Sheet music")
        picture("55-score", after: 1)
        let line = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Bar'")).firstMatch
        XCTAssertTrue(line.waitForExistence(timeout: 5))
        line.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.3)).tap()
        line.coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.25)).tap()
        picture("56-score-notes")
        tap("Time, key and bars")
        picture("57-score-settings", after: 1)
        app.swipeDown(velocity: .fast)
        Thread.sleep(forTimeInterval: 1)
        if button("Done").exists { tap("Done") }
        tap("Play the sheet music")
        picture("58-score-playing", after: 1)
    }

    func testE_Tuner() {
        tap("Tuner")
        if button("Listen").waitForExistence(timeout: 1) { tap("Listen") }
        picture("60-tuner", after: 2.5)
        tap("Any note")
        picture("61-tuner-any", after: 1.5)
        tap("Any note")
        tap(app.buttons.matching(NSPredicate(format: "label CONTAINS 'Guitar'")).firstMatch, "the tuning")
        picture("62-tunings", after: 1)
        tap("Close")
        Thread.sleep(forTimeInterval: 1)

        tap("Chords")
        picture("63-chords")
        tap("Design a chord")
        picture("64-design", after: 1)
        tap("Cancel")
        Thread.sleep(forTimeInterval: 1)

        tap("Theory")
        picture("65-theory")
        app.swipeUp()
        picture("66-theory-progression")
        app.swipeUp()
        picture("67-theory-listen")
        app.swipeUp()
        picture("68-theory-scales")
    }

    func testF_Settings() {
        tap("Settings")
        picture("70-settings")
        tap(button(startingWith: "Backup"), "the backup", scroll: true)
        picture("71-backup")
        app.swipeUp()
        picture("72-backup-server")
        back()
        back()
        tap("MIDI Out")
        picture("73-midi", after: 1)
        tap("Guitar")
        picture("74-midi-guitar")
        tap("Drums")
        picture("75-midi-drums")
        back()
        tap("New Session")
        picture("76-new-session")
        back()
        let idea = button(startingWith: "Idea #")
        XCTAssertTrue(idea.waitForExistence(timeout: 5))
        idea.press(forDuration: 1.2)
        picture("77-session-menu")
        if button("Move to Trash").exists { tap("Move to Trash") }
        Thread.sleep(forTimeInterval: 1)
        tap("Trash")
        picture("78-trash")
        back()

        tap("Settings")
        tap("Dark")
        picture("80-settings-dark")
        back()
        picture("81-sessions-dark")
        openSong()
        picture("82-session-dark")
        tap("Studio")
        picture("83-studio-dark", after: 1)
        back()
        back()
        tap("Theory")
        picture("84-theory-dark")
        tap("Tuner")
        picture("85-tuner-dark", after: 1.5)
        XCUIDevice.shared.orientation = .landscapeLeft
        picture("86-tuner-landscape", after: 1.5)
        XCUIDevice.shared.orientation = .portrait
        tap("Sessions")
        tap("Settings")
        tap("System")
    }
}
