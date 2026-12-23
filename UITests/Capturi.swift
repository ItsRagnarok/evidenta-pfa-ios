import XCTest

@MainActor
final class Capturi: XCTestCase {
    override func setUp() async throws { continueAfterFailure = false }

    private func porneste(_ mod: String) -> XCUIApplication {
        let a = XCUIApplication()
        a.launchArguments = [mod, "-AppleLanguages", "(ro)", "-AppleLocale", "ro_RO"]
        a.launch()
        return a
    }
    private func captura(_ n: String) {
        let c = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); c.name = n; c.lifetime = .keepAlways; add(c)
    }

    func testEcrane() {
        let a = porneste("-demo")
        XCTAssertTrue(a.staticTexts["Urmează"].waitForExistence(timeout: 20)); captura("1-acasa")
        a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(a.staticTexts["14.200,00"].waitForExistence(timeout: 5) || a.staticTexts["Încasări, 14.200,00"].exists); captura("2-registru")
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["44.670"].waitForExistence(timeout: 5)); captura("3-taxe")
        a.buttons["Declarația unică"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Declarația unică"].waitForExistence(timeout: 5)); captura("4-declaratie")
        a.tabBars.buttons["Termene"].tap(); XCTAssertTrue(a.navigationBars["Termene"].waitForExistence(timeout: 5)); captura("5-termene")
    }

    func testPornireSiAdaugare() {
        let a = porneste("-gol")
        let n = a.textFields["nume"]; XCTAssertTrue(n.waitForExistence(timeout: 20)); n.tap(); n.typeText("Test PFA")
        captura("6-pornire")
        a.buttons["Continuă"].tap(); captura("7-impozitare"); a.buttons["Continuă"].tap(); a.buttons["Începe"].tap()
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 5)); captura("8-gol"); a.buttons["adauga"].tap()
        let s = a.textFields["Suma, lei"]; XCTAssertTrue(s.waitForExistence(timeout: 5)); s.tap(); s.typeText("1500,50")
        a.textFields["document"].tap(); a.textFields["document"].typeText("F1")
        a.textFields["explicatie"].tap(); a.textFields["explicatie"].typeText("Client Test")
        captura("9-adauga"); a.buttons["Salvează"].tap()
        a.tabBars.buttons["Registru"].tap()
        XCTAssertTrue(a.staticTexts["Client Test"].waitForExistence(timeout: 5)); captura("10-dupa-adaugare")
    }
}
