import XCTest

final class InterfaceTests: XCTestCase {
    func testReviewAndSettings() {
        let app = XCUIApplication()
        app.launchArguments = ["-AppleLanguages","(en)","-AppleLocale","en_US"]
        app.launch()
        let field = app.descendants(matching:.any).matching(identifier:"address").firstMatch
        XCTAssertTrue(field.waitForExistence(timeout:12))
        field.tap()
        field.typeText("https://example.org/recording.mp4")
        app.buttons["Review link"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Start download"].waitForExistence(timeout:5))
        XCTAssertTrue(app.staticTexts["example.org"].exists)
    }
}

