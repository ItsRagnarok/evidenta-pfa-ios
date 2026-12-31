import XCTest
import UIKit

@MainActor
final class Capturi: XCTestCase {
    override func setUp() async throws { continueAfterFailure = false }

    private func porneste(_ mod: String...) -> XCUIApplication {
        let a = XCUIApplication()
        a.launchArguments = mod + [ "-AppleLanguages", "(ro)", "-AppleLocale", "ro_RO"]
        a.launch()
        return a
    }
    private func captura(_ n: String) {
        let c = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); c.name = n; c.lifetime = .keepAlways; add(c)
    }

    /// Culoarea de accent poate exista în arborele de elemente și totuși să fie transparentă pe ecran.
    private func areAlbastru(_ e: XCUIElement) -> Bool {
        guard let i = e.screenshot().image.cgImage else { return false }
        let w = i.width, h = i.height; var p = [UInt8](repeating: 0, count: w * h * 4)
        guard let c = CGContext(data: &p, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
        c.draw(i, in: CGRect(x: 0, y: 0, width: w, height: h))
        return stride(from: 0, to: p.count, by: 4).filter { Int(p[$0 + 2]) - Int(p[$0]) > 120 }.count > 20
    }

    private func luminozitate(_ e: XCUIElement) -> Int {
        guard let i = e.screenshot().image.cgImage else { return 255 }
        var p = [UInt8](repeating: 0, count: 4)
        guard let c = CGContext(data: &p, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return 255 }
        c.interpolationQuality = .medium; c.draw(i, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return (Int(p[0]) + Int(p[1]) + Int(p[2])) / 3
    }

    func testEcrane() {
        let a = porneste("-demo")
        XCTAssertTrue(a.staticTexts["Urmează"].waitForExistence(timeout: 60)); captura("1-acasa")
        a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(a.staticTexts["14.200,00"].waitForExistence(timeout: 5) || a.staticTexts["Încasări, 14.200,00"].exists); captura("2-registru")
        XCTAssertTrue(areAlbastru(a.staticTexts["+6.500,00"].firstMatch), "suma încasată nu se vede"); XCTAssertTrue(areAlbastru(a.buttons["Luna precedentă"]), "săgeata nu se vede")
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["44.670,00 lei"].waitForExistence(timeout: 5)); captura("3-taxe")
        a.swipeUp()
        a.buttons["Declarația unică"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Declarația unică"].waitForExistence(timeout: 5)); captura("4-declaratie")
        a.tabBars.buttons["Termene"].tap(); XCTAssertTrue(a.navigationBars["Termene"].waitForExistence(timeout: 5)); captura("5-termene")
    }

    func testPornireSiAdaugare() {
        let a = porneste("-gol")
        let n = a.textFields["nume"]; XCTAssertTrue(n.waitForExistence(timeout: 60)); n.prinde(); n.typeText("Test PFA")
        captura("6-pornire")
        a.buttons["Continuă"].tap(); captura("7-impozitare"); a.buttons["Continuă"].tap(); a.buttons["Începe"].tap()
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 5)); captura("8-gol"); a.buttons["adauga"].tap()
        let s = a.textFields["Suma, lei"]; XCTAssertTrue(s.waitForExistence(timeout: 5)); s.prinde(); s.typeText("1500,50")
        a.textFields["document"].prinde(); a.textFields["document"].typeText("F1")
        a.textFields["explicatie"].prinde(); a.textFields["explicatie"].typeText("Client Test")
        captura("9-adauga"); a.buttons["Salvează"].tap()
        a.tabBars.buttons["Registru"].tap()
        XCTAssertTrue(a.staticTexts["Client Test"].waitForExistence(timeout: 5)); captura("10-dupa-adaugare")
    }

    func testPlata() {
        let a = porneste("-demo")
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 60)); a.buttons["adauga"].tap()
        XCTAssertTrue(a.buttons["Plată"].waitForExistence(timeout: 5)); a.buttons["Plată"].tap()
        let s = a.textFields["Suma, lei"]; s.prinde(); s.typeText("300")
        a.textFields["document"].prinde(); a.textFields["document"].typeText("B9")
        a.textFields["explicatie"].prinde(); a.textFields["explicatie"].typeText("Benzinaria Test\n")
        let c = a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Categorie'")).firstMatch
        if !c.waitForExistence(timeout: 2) || !c.isHittable { a.swipeUp() }
        c.tap()
        let auto = a.buttons["Combustibil și mașină"]; XCTAssertTrue(auto.waitForExistence(timeout: 5)); auto.tap()
        captura("11-plata"); a.buttons["Salvează"].tap()
        a.tabBars.buttons["Registru"].tap()
        XCTAssertTrue(a.staticTexts["Benzinaria Test"].waitForExistence(timeout: 5))
        XCTAssertTrue(a.staticTexts["23 dec, B9, se scad 150,00"].exists)
        // Plata trebuie să micșoreze taxele imediat: 44.670 → 44.642.
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["44.642,00 lei"].waitForExistence(timeout: 5)); captura("20-taxe-dupa-plata")
    }

    func testStornare() {
        let a = porneste("-demo")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        let r = a.staticTexts["Studio Nord SRL"].firstMatch; XCTAssertTrue(r.waitForExistence(timeout: 5)); r.swipeLeft()
        let b = a.buttons["Stornează"].firstMatch; XCTAssertTrue(b.waitForExistence(timeout: 5)); b.tap()
        XCTAssertTrue(a.staticTexts["Stornezi operațiunea?"].waitForExistence(timeout: 5)); captura("12-confirmare-stornare")
        a.buttons.matching(identifier: "Stornează").allElementsBoundByIndex.last { $0.isHittable }?.tap()
        XCTAssertTrue(a.staticTexts["−6.500,00"].waitForExistence(timeout: 5)); captura("13-stornat")
    }

    func testNorma() {
        let a = porneste("-gol")
        let n = a.textFields["nume"]; XCTAssertTrue(n.waitForExistence(timeout: 60)); n.prinde(); n.typeText("Test II")
        a.buttons["Continuă"].tap()
        let o = a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Normă de venit'")).firstMatch; XCTAssertTrue(o.waitForExistence(timeout: 5)); o.tap()
        let v = a.textFields.firstMatch; XCTAssertTrue(v.waitForExistence(timeout: 5)); v.prinde(); v.typeText("52000")
        captura("14-norma"); a.buttons["Continuă"].tap(); a.buttons["Începe"].tap()
        XCTAssertTrue(a.staticTexts["Urmează"].waitForExistence(timeout: 5)); captura("15-acasa-norma")
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["22.550,00 lei"].waitForExistence(timeout: 5)); captura("16-taxe-norma")
    }

    func testOblio() {
        let a = porneste("-demo")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        a.buttons["Acțiuni"].tap(); XCTAssertTrue(a.buttons["Importă din Oblio"].waitForExistence(timeout: 5)); a.buttons["Importă din Oblio"].tap()
        let e = a.textFields["oblio-email"]; XCTAssertTrue(e.waitForExistence(timeout: 5)); captura("17-oblio-conectare")
        e.prinde(); e.typeText("test@exemplu.ro"); let c = a.secureTextFields["oblio-cheie"]; c.prinde(); c.typeText("gresit")
        a.buttons["Conectează"].tap(); XCTAssertTrue(a.alerts.buttons["OK"].waitForExistence(timeout: 5)); a.alerts.buttons["OK"].tap()
        c.prinde(); c.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8) + "cheie"); a.buttons["Conectează"].tap()
        let k = a.buttons["Caută încasările din 2026"]; XCTAssertTrue(k.waitForExistence(timeout: 5)); k.tap()
        XCTAssertTrue(a.buttons["importa"].waitForExistence(timeout: 5)); XCTAssertEqual(a.buttons["importa"].label, "Importă 2"); captura("18-oblio-lista")
        a.buttons["importa"].tap()
        XCTAssertTrue(a.staticTexts["Pensiunea Mălin"].waitForExistence(timeout: 5)); captura("19-dupa-import")
    }

    /// Factură în engleză și în euro: aplicația trebuie să completeze singură totul.
    private func verificaFactura(_ mod: String, _ nume: String) {
        let a = porneste("-demo", mod)
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 60)); a.buttons["adauga"].tap()
        XCTAssertTrue(a.staticTexts["curs"].waitForExistence(timeout: 40)); captura(nume)
        XCTAssertEqual(a.textFields["Suma, lei"].value as? String, "32,36")
        XCTAssertEqual(a.textFields["document"].value as? String, "AB12CD34-0007")
        XCTAssertEqual(a.textFields["explicatie"].value as? String, "Exemplu Ireland, Limited")
        a.buttons["Salvează"].tap(); a.tabBars.buttons["Registru"].tap()
        XCTAssertTrue(a.staticTexts["Exemplu Ireland, Limited"].waitForExistence(timeout: 5))
        XCTAssertTrue(a.staticTexts["21 dec, AB12CD34-0007, se scade integral"].exists )
    }
    func testFacturaPDF() { verificaFactura("-factura-pdf", "21-factura-pdf") }
    func testFacturaPoza() { verificaFactura("-factura-poza", "22-factura-poza") }

    func testModificaSiSterge() {
        let a = porneste("-demo")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        let r = a.staticTexts["Petrol Vest SRL"]; XCTAssertTrue(r.waitForExistence(timeout: 5)); r.tap()
        XCTAssertTrue(a.navigationBars["Modifică plata"].waitForExistence(timeout: 5)); captura("23-modifica")
        let s = a.textFields["Suma, lei"]; XCTAssertEqual(s.value as? String, "280,00")
        s.prinde(); s.typeText("300,50"); XCTAssertEqual(s.value as? String, "300,50"); a.buttons["Salvează"].tap()
        XCTAssertTrue(a.staticTexts["−300,50"].waitForExistence(timeout: 5)); XCTAssertFalse(a.staticTexts["−280,00"].exists)
        r.swipeLeft(); XCTAssertTrue(a.buttons["Șterge"].waitForExistence(timeout: 5)); a.buttons["Șterge"].tap()
        XCTAssertTrue(a.buttons["Șterge definitiv"].waitForExistence(timeout: 5)); a.buttons["Șterge definitiv"].tap()
        XCTAssertTrue(r.waitForNonExistence(timeout: 5)); captura("24-dupa-stergere")
    }

    func testStergeTot() {
        let a = porneste("-demo")
        XCTAssertTrue(a.buttons["Setări"].waitForExistence(timeout: 60)); a.buttons["Setări"].tap()
        let l = a.buttons["Șterge toate datele"]; XCTAssertTrue(a.navigationBars["Setări"].waitForExistence(timeout: 5))
        for _ in 0..<3 where !(l.exists && l.isHittable) { a.swipeUp() }
        l.tap(); let b = a.buttons["Șterge tot"]; XCTAssertTrue(b.waitForExistence(timeout: 5)); XCTAssertFalse(b.isEnabled)
        let t = a.switches["Am înțeles că nu se mai pot recupera"]; t.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        let activ = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: b)
        XCTAssertEqual(XCTWaiter.wait(for: [activ], timeout: 5), .completed); captura("25-sterge-tot"); b.tap()
        XCTAssertTrue(a.textFields["nume"].waitForExistence(timeout: 5))
    }

    func testSalariu() {
        let a = porneste("-gol")
        let n = a.textFields["nume"]; XCTAssertTrue(n.waitForExistence(timeout: 60)); n.prinde(); n.typeText("Test PFA")
        a.buttons["Continuă"].tap(); a.buttons["Continuă"].tap(); a.buttons["Începe"].tap()
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 5)); a.buttons["adauga"].tap()
        let s = a.textFields["Suma, lei"]; XCTAssertTrue(s.waitForExistence(timeout: 5)); s.prinde(); s.typeText("10000")
        a.textFields["document"].prinde(); a.textFields["document"].typeText("F1")
        a.textFields["explicatie"].prinde(); a.textFields["explicatie"].typeText("Client Test"); a.buttons["Salvează"].tap()
        a.tabBars.buttons["Taxe"].tap()
        XCTAssertTrue(a.staticTexts["3.330,00 lei"].waitForExistence(timeout: 5))
        let i = a.buttons["Ai avut și salariu în 2026?"]; if !i.isHittable { a.swipeUp() }; i.tap()
        let c = a.buttons["Calculează din salariul pe lună"]; XCTAssertTrue(c.waitForExistence(timeout: 5)); if !c.isHittable { a.swipeUp() }; c.tap()
        let l = a.textFields["Salariu pe lună, lei"]; XCTAssertTrue(l.waitForExistence(timeout: 5)); l.prinde(); l.typeText("5000")
        captura("26-salariu"); a.buttons["Salvează"].tap()
        let t = a.staticTexts["1.900,00 lei"]; if !t.waitForExistence(timeout: 5) { a.swipeDown() }
        XCTAssertTrue(t.waitForExistence(timeout: 5)); captura("27-taxe-cu-salariu")
    }

    func testGhidTermene() {
        let a = porneste("-demo")
        XCTAssertTrue(a.tabBars.buttons["Termene"].waitForExistence(timeout: 60)); a.tabBars.buttons["Termene"].tap()
        func rand(_ t: String) -> XCUIElement { a.buttons.matching(NSPredicate(format: "label CONTAINS %@", t)).firstMatch }
        XCTAssertTrue(rand("D301").waitForExistence(timeout: 5)); rand("D301").tap()
        XCTAssertTrue(a.navigationBars["D301"].waitForExistence(timeout: 5)); captura("28-ghid-d301")
        a.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(rand("Inventar").waitForExistence(timeout: 5)); rand("Inventar").tap()
        let c = a.buttons["Completează și fă PDF-ul"]; XCTAssertTrue(c.waitForExistence(timeout: 5)); captura("29-ghid-inventar"); c.tap()
        let b = a.textFields["Sold în bancă, lei"]; XCTAssertTrue(b.waitForExistence(timeout: 5)); b.prinde(); b.typeText("1234,56"); captura("30-inventar")
        a.swipeUp(); let f = a.buttons["Salvează și fă PDF-ul"]; if !f.isHittable { a.swipeUp() }; f.tap()
        XCTAssertTrue(a.buttons["Trimite sau printează"].waitForExistence(timeout: 10))
        a.navigationBars.buttons.firstMatch.tap()
        let g = a.switches["Am făcut asta"]; XCTAssertTrue(g.waitForExistence(timeout: 5)); g.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        a.navigationBars.buttons.firstMatch.tap(); XCTAssertTrue(rand("Făcut").waitForExistence(timeout: 5)); captura("31-termene-bifate")
    }

    func testExtras() {
        let a = porneste("-demo", "-extras-demo")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        a.buttons["Acțiuni"].tap(); XCTAssertTrue(a.buttons["Importă extrasul bancar"].waitForExistence(timeout: 5)); a.buttons["Importă extrasul bancar"].tap()
        let i = a.buttons["importa-extras"]; XCTAssertTrue(i.waitForExistence(timeout: 5)); XCTAssertEqual(i.label, "Importă 2"); captura("32-extras")
        a.staticTexts["Atelier Lemn SRL"].tap(); let g = a.buttons["Gata"]; XCTAssertTrue(g.waitForExistence(timeout: 5)); g.tap()
        XCTAssertTrue(a.buttons.matching(NSPredicate(format: "identifier == 'importa-extras' AND label == 'Importă 3'")).firstMatch.waitForExistence(timeout: 5)); i.tap()
        XCTAssertTrue(a.staticTexts["Orange Romania"].waitForExistence(timeout: 5)); captura("33-dupa-extras")
    }

    /// Extrasul găsește singur factura plătită: în registru intră cu numărul ei, iar din „de încasat” dispare.
    func testExtrasCuFactura() {
        let a = porneste("-demo", "-oblio-auto", "-extras-demo")
        XCTAssertTrue(a.buttons["anunt-facturi"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        a.buttons["Acțiuni"].tap(); XCTAssertTrue(a.buttons["Importă extrasul bancar"].waitForExistence(timeout: 5)); a.buttons["Importă extrasul bancar"].tap()
        let i = a.buttons["importa-extras"]; XCTAssertTrue(i.waitForExistence(timeout: 10)); XCTAssertEqual(i.label, "Importă 3")
        XCTAssertTrue(a.staticTexts.matching(NSPredicate(format: "label CONTAINS 'plătește factura MD 0053'")).firstMatch.exists); captura("56-extras-factura"); i.tap()
        XCTAssertTrue(a.staticTexts.matching(NSPredicate(format: "label CONTAINS 'MD 0053'")).firstMatch.waitForExistence(timeout: 15)); XCTAssertTrue(i.waitForNonExistence(timeout: 5))
        a.tabBars.buttons["Acasă"].tap(); let b = a.buttons["anunt-facturi"]; XCTAssertTrue(b.waitForExistence(timeout: 5)); XCTAssertTrue(b.label.contains("Toate sunt plătite"), b.label)
    }

    /// Ce scriai înainte de blocare trebuie să fie tot acolo după deblocare.
    func testBlocareaNuPierdeDate() {
        let a = porneste("-demo", "-blocat")
        let d = a.buttons["Deblochează"]; XCTAssertTrue(d.waitForExistence(timeout: 60)); XCTAssertTrue(a.staticTexts["Nu s-a deblocat. Încearcă din nou."].waitForExistence(timeout: 5))
        XCTAssertFalse(a.staticTexts["Urmează"].exists); captura("34-blocat"); d.tap()
        XCTAssertTrue(a.buttons["adauga"].waitForExistence(timeout: 5)); a.buttons["adauga"].tap()
        let s = a.textFields["Suma, lei"]; XCTAssertTrue(s.waitForExistence(timeout: 5)); s.prinde(); s.typeText("777")
        XCUIDevice.shared.press(.home); sleep(2); a.activate()
        XCTAssertTrue(s.waitForExistence(timeout: 10)); XCTAssertEqual(s.value as? String, "777")
        XCTAssertTrue(d.waitForNonExistence(timeout: 5))
    }

    func testAnuntOblio() {
        let a = porneste("-demo", "-oblio-auto")
        let b = a.buttons["anunt-oblio"]; XCTAssertTrue(b.waitForExistence(timeout: 60)); captura("35-anunt-oblio"); b.tap()
        XCTAssertTrue(a.buttons["importa"].waitForExistence(timeout: 5)); XCTAssertEqual(a.buttons["importa"].label, "Importă 2"); a.buttons["importa"].tap()
        XCTAssertTrue(b.waitForNonExistence(timeout: 5))
    }

    /// Cine nu a plătit, încasare trecută o singură dată în ambele locuri și factură nouă al cărei răspuns se pierde.
    func testFacturi() {
        func text(_ a: XCUIApplication, _ t: String) -> XCUIElement { a.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", t)).firstMatch }
        let a = porneste("-demo", "-oblio-auto")
        let b = a.buttons["anunt-facturi"]; XCTAssertTrue(b.waitForExistence(timeout: 60)); XCTAssertTrue(b.label.contains("De încasat: 3.000,00 lei"), b.label); XCTAssertTrue(b.label.contains("întârzie 3 zile"), b.label); b.tap()
        XCTAssertTrue(text(a, "Întârziată 3 zile").waitForExistence(timeout: 5)); captura("50-facturi"); a.buttons["factura-53"].tap()
        let t = a.buttons["Trece încasarea"]; XCTAssertTrue(a.navigationBars["MD 0053"].waitForExistence(timeout: 5)); captura("51-factura"); for _ in 0..<4 where !(t.exists && t.isHittable) { a.swipeUp() }; t.tap()
        XCTAssertTrue(text(a, "Nimic de încasat").waitForExistence(timeout: 15)); captura("52-platita")
        a.buttons["Factură nouă"].tap(); let c = a.buttons["client-Studio Nord SRL"]; XCTAssertTrue(c.waitForExistence(timeout: 10)); c.tap()
        let p = a.textFields["pentru-ce"]; XCTAssertTrue(p.waitForExistence(timeout: 5)); p.prinde(); p.typeText("pica"); let s = a.textFields["Suma, lei"]; s.prinde(); s.typeText("1500,50"); captura("53-factura-noua")
        let e = a.buttons["emite"]; for _ in 0..<4 where !(e.exists && e.isHittable) { a.swipeUp() }; e.tap(); let da = a.alerts.buttons["Emite"]; XCTAssertTrue(da.waitForExistence(timeout: 5)); da.tap()
        XCTAssertTrue(a.alerts.buttons["OK"].waitForExistence(timeout: 10)); a.alerts.buttons["OK"].tap(); let v = a.buttons["Verifică factura"]; XCTAssertTrue(v.waitForExistence(timeout: 5)); captura("54-verifica"); v.tap()
        XCTAssertTrue(a.alerts.staticTexts["Factura MD 0055 e emisă și trimisă în SPV."].waitForExistence(timeout: 10)); a.alerts.buttons["Gata"].tap()
        XCTAssertTrue(text(a, "1.500,50 lei").waitForExistence(timeout: 10)); captura("55-dupa-emitere"); a.buttons["Închide"].tap()
        a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(text(a, "MD 0053").waitForExistence(timeout: 5))
    }

    /// Aceleași ecrane pe modul întunecat, cum le vede cine îl folosește pe telefon.
    func testIntunecat() {
        let a = porneste("-demo", "-oblio-auto", "-intunecat")
        XCTAssertTrue(a.buttons["anunt-oblio"].waitForExistence(timeout: 60)); captura("40-intunecat-acasa")
        // Nicio fereastră de sistem nu are voie să apară la deschidere.
        XCTAssertFalse(XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch.waitForExistence(timeout: 3))
        a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(a.staticTexts["Petrol Vest SRL"].waitForExistence(timeout: 5)); captura("41-intunecat-registru")
        XCTAssertLessThan(luminozitate(a.navigationBars["Registru"]), 60, "nu e pe modul întunecat")
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["44.670,00 lei"].waitForExistence(timeout: 5)); captura("42-intunecat-taxe")
        a.tabBars.buttons["Termene"].tap(); XCTAssertTrue(a.navigationBars["Termene"].waitForExistence(timeout: 5)); captura("43-intunecat-termene")
        a.tabBars.buttons["Acasă"].tap(); a.buttons["Setări"].tap(); XCTAssertTrue(a.navigationBars["Setări"].waitForExistence(timeout: 5))
        let v = a.staticTexts["versiune"]; for _ in 0..<4 where !v.exists { a.swipeUp() }
        XCTAssertTrue(v.label.contains("build"))
    }

    /// Fără abonament: registrul merge, iar funcțiile Pro arată oferta.
    func testFaraAbonament() {
        let a = porneste("-demo", "-abonament")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        a.buttons["Acțiuni"].tap(); XCTAssertTrue(a.buttons["Importă extrasul bancar"].waitForExistence(timeout: 5)); a.buttons["Importă extrasul bancar"].tap()
        XCTAssertTrue(a.staticTexts["ȚinCont Pro"].waitForExistence(timeout: 15))
        XCTAssertTrue(a.buttons["Încearcă din nou"].waitForExistence(timeout: 60)); captura("44-oferta")
        XCTAssertFalse(a.buttons["Alege fișierul"].exists)
        a.buttons["Închide"].tap(); XCTAssertTrue(a.staticTexts["ȚinCont Pro"].waitForNonExistence(timeout: 5))
    }

    /// Registrul și meniul lui trebuie să răspundă repede. XCTest așteaptă până la 2 minute o aplicație blocată,
    /// deci un ecran care se tot redesenează se vede aici în timp. Rulat de mai multe ori la rând în CI.
    func testRegistrulRaspunde() {
        let a = porneste("-demo")
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60))
        let t = Date()
        a.tabBars.buttons["Registru"].tap(); a.buttons["Acțiuni"].tap()
        XCTAssertTrue(a.buttons["Registrul lunii (PDF)"].waitForExistence(timeout: 5))
        XCTAssertLessThan(Date().timeIntervalSince(t), 40, "ecranul rămâne ocupat")
        for n in ["Luna precedentă", "Luna următoare"] { XCTAssertGreaterThanOrEqual(a.buttons[n].frame.width, 44, "\(n) e prea mic de apăsat") }
    }

    /// 5.000 lei pierdere din anul trecut scad impozitul cu 500 lei: 44.670 → 44.170.
    func testPierdereDinAniiTrecuti() {
        let a = porneste("-demo")
        XCTAssertTrue(a.buttons["Setări"].waitForExistence(timeout: 60)); a.buttons["Setări"].tap(); XCTAssertTrue(a.navigationBars["Setări"].waitForExistence(timeout: 5))
        let c = a.textFields["Pierdere, lei"]; for _ in 0..<5 where !(c.exists && c.isHittable) { a.swipeUp(velocity: .slow) }
        c.prinde(); c.typeText("5000")
        let b = a.buttons["Adaugă pierderea"]; if !b.isHittable { a.swipeUp(velocity: .slow) }; b.tap()
        XCTAssertTrue(a.staticTexts["Pierdere din 2025"].waitForExistence(timeout: 5)); captura("45-pierdere"); a.buttons["Salvează"].tap()
        a.tabBars.buttons["Taxe"].tap(); XCTAssertTrue(a.staticTexts["44.170,00 lei"].waitForExistence(timeout: 5))
    }

    func testDeFacutSiCumFac() {
        let a = porneste("-demo", "-oblio-auto")
        // Factura 53 din datele fictive e emisă vineri 18 decembrie și netrimisă: termenul e luni 28.
        let f = a.buttons["defacut-efactura"]; XCTAssertTrue(f.waitForExistence(timeout: 60)); XCTAssertTrue(f.label.contains("28 decembrie"), f.label)
        XCTAssertTrue(a.buttons["defacut-lunar"].exists); a.swipeUp(); captura("46-de-facut"); if !f.isHittable { a.swipeDown() }; f.tap()
        XCTAssertTrue(a.navigationBars["Facturi"].waitForExistence(timeout: 5)); captura("47-facturi"); a.buttons["Închide"].tap(); XCTAssertTrue(a.navigationBars["Facturi"].waitForNonExistence(timeout: 5))
        a.tabBars.buttons["Termene"].tap(); let c = a.buttons["Cum fac?"]; XCTAssertTrue(c.waitForExistence(timeout: 5)); for _ in 0..<3 where !c.isHittable { a.swipeUp() }; c.tap()
        XCTAssertTrue(a.staticTexts["Abia am început"].waitForExistence(timeout: 5)); captura("48-cum-fac")
        let s = a.searchFields.firstMatch; s.prinde(); s.typeText("casă de marcat")
        XCTAssertTrue(a.staticTexts["Abia am început"].waitForExistence(timeout: 5)); XCTAssertFalse(a.staticTexts["Emit o factură"].exists)
    }

    /// Intrarea cu codul primit pe email, fără browser.
    func testContCuEmail() async throws {
        guard let server = ProcessInfo.processInfo.environment["SERVER_PROBA"], !server.isEmpty else { throw XCTSkip("fără server de probă") }
        let a = porneste("-server", server, "-curat"), email = "cod.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro"
        let e = a.textFields["Emailul tău"]; XCTAssertTrue(e.waitForExistence(timeout: 60)); XCTAssertFalse(a.buttons["Continuă cu emailul"].isEnabled)
        e.prinde(); e.typeText(email); captura("36-email"); a.buttons["Continuă cu emailul"].tap()
        let c = a.textFields["Codul din email"]; XCTAssertTrue(c.waitForExistence(timeout: 30)); captura("37-cod")
        struct Mesaj: Decodable { let to: String, subject: String, text: String }
        let m = try JSONDecoder().decode(Mesaj.self, from: try await URLSession.shared.data(from: URL(string: server + "/test/email")!).0)
        XCTAssertEqual(m.to, email); XCTAssertFalse(m.text.contains("https://")); let bun = String(m.subject.prefix(6))
        c.prinde(); c.typeText(bun == "111111" ? "222222" : "111111"); XCTAssertTrue(a.alerts["Nu ai intrat în cont"].waitForExistence(timeout: 60)); a.alerts.buttons["OK"].tap()
        c.prinde(); c.typeText(bun); XCTAssertTrue(a.navigationBars["Încearcă gratuit"].waitForExistence(timeout: 30))
    }

    /// Administratorul vede conturile clienților și poate lucra cu ele, fără card și fără evidența lui.
    func testAdministrare() async throws {
        guard let server = ProcessInfo.processInfo.environment["SERVER_PROBA"], !server.isEmpty else { throw XCTSkip("fără server de probă") }
        let client = "adm.\(UUID().uuidString.prefix(8).lowercased())@gmail.com"
        let bilet = String(decoding: try await URLSession.shared.data(from: URL(string: "\(server)/test/bilet?email=\(client)")!).0, as: UTF8.self)
        var r = URLRequest(url: URL(string: server + "/api/google")!); r.httpMethod = "POST"; r.httpBody = try JSONEncoder().encode(["bilet": bilet]); _ = try await URLSession.shared.data(for: r)
        let a = porneste("-server", server, "-bilet-proba", "sef@gmail.com", "-curat"), g = a.buttons["Continuă cu Google"]; XCTAssertTrue(g.waitForExistence(timeout: 60)); g.tap()
        XCTAssertTrue(a.navigationBars["Administrare"].waitForExistence(timeout: 30)); XCTAssertTrue(a.staticTexts["Venit pe lună"].waitForExistence(timeout: 60) || a.buttons["Panou"].exists); captura("38-panou"); a.buttons["12 luni"].tap(); sleep(2); a.swipeUp(); sleep(1); captura("38a-panou-jos"); a.swipeDown(); a.swipeDown()
        a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Clienți, '")).firstMatch.tap()
        let c = a.buttons.matching(NSPredicate(format: "label CONTAINS %@", client)).firstMatch; XCTAssertTrue(c.waitForExistence(timeout: 60)); captura("38b-clienti"); c.tap()
        func apasa(_ n: String) {
            // Lista încarcă rândurile de jos abia când se derulează până la ele.
            let b = a.buttons[n]; for _ in 0..<6 where !(b.exists && b.isHittable) { a.swipeUp(); sleep(1) }; b.tap()
            let da = a.alerts.buttons[n]; XCTAssertTrue(da.waitForExistence(timeout: 10)); captura("39-intrebare"); da.tap(); XCTAssertTrue(a.alerts.buttons["Renunță"].waitForNonExistence(timeout: 10))
        }
        // Ce vede clientul acum (fără card), apoi trei zile gratuite și din nou.
        let ca = a.buttons["Vezi ca el"], iesi = a.buttons["iesi-previzualizare"], gata = a.alerts.firstMatch
        XCTAssertTrue(ca.waitForExistence(timeout: 60)); captura("39-client"); ca.tap(); XCTAssertTrue(iesi.waitForExistence(timeout: 60)); XCTAssertTrue(a.buttons["Începe cele 24 de ore gratuite"].waitForExistence(timeout: 10)); captura("39b-ca-el"); iesi.tap(); XCTAssertTrue(iesi.waitForNonExistence(timeout: 10))
        let salveaza = a.buttons["Salvează zilele"]; for _ in 0..<4 where !(salveaza.exists && salveaza.isHittable) { a.swipeUp(); sleep(1) }
        a.buttons["3 zile"].tap(); captura("39c-zile"); salveaza.tap(); XCTAssertTrue(gata.waitForExistence(timeout: 60)); XCTAssertTrue(gata.label.hasPrefix("Acces gratuit până pe"), gata.label); gata.buttons["OK"].tap()
        for _ in 0..<4 where !(ca.exists && ca.isHittable) { a.swipeDown(); sleep(1) }; ca.tap(); XCTAssertTrue(iesi.waitForExistence(timeout: 60)); XCTAssertTrue(a.staticTexts.matching(NSPredicate(format: "label CONTAINS 'după taxe'")).firstMatch.waitForExistence(timeout: 60)); captura("39d-ca-el-gratuit"); iesi.tap(); XCTAssertTrue(iesi.waitForNonExistence(timeout: 10))
        apasa("Șterge contul"); XCTAssertTrue(gata.waitForExistence(timeout: 60)); XCTAssertEqual(gata.label, "Contul este șters."); gata.buttons["OK"].tap()
        XCTAssertTrue(a.navigationBars["Administrare"].waitForExistence(timeout: 60)); XCTAssertTrue(c.waitForNonExistence(timeout: 60))
        // Fără niciun client, panoul se poate vedea cu date de exemplu.
        for _ in 0..<3 { a.swipeDown() }; a.buttons["Panou"].tap(); let x = a.buttons["Vezi cu date de exemplu"]
        if x.waitForExistence(timeout: 5) { x.tap(); XCTAssertTrue(a.buttons["Arată datele mele"].waitForExistence(timeout: 60)); sleep(2); captura("38c-exemplu"); a.swipeUp(); sleep(1); captura("38d-exemplu-jos"); for _ in 0..<3 { a.swipeDown() }; a.buttons["Arată datele mele"].tap(); XCTAssertTrue(x.waitForExistence(timeout: 60)) }
        let e = a.buttons["Fac și evidența mea"]; for _ in 0..<8 where !(e.exists && e.isHittable) { a.swipeUp() }; e.tap(); XCTAssertTrue(a.textFields["cui"].waitForExistence(timeout: 10))
    }

    /// Facturarea, de la setări la storno, cu serverul adevărat pornit lângă simulator.
    func testFacturare() async throws {
        guard let server = ProcessInfo.processInfo.environment["SERVER_PROBA"], !server.isEmpty else { throw XCTSkip("fără server de probă") }
        // Un client nou primește zile gratuite de la administrator, ca să nu treacă prin plată.
        let client = "fact.\(UUID().uuidString.prefix(8).lowercased())@gmail.com"
        func cere(_ metoda: String, _ cale: String, _ corp: [String: String]? = nil, _ token: String? = nil) async throws -> [String: Any] {
            var r = URLRequest(url: URL(string: server + cale)!); r.httpMethod = metoda; r.timeoutInterval = 60; if let corp { r.httpBody = try JSONEncoder().encode(corp) }; if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
            return try JSONSerialization.jsonObject(with: await URLSession.shared.data(for: r).0) as? [String: Any] ?? [:]
        }
        func bilet(_ e: String) async throws -> String { String(decoding: try await URLSession.shared.data(from: URL(string: "\(server)/test/bilet?email=\(e)")!).0, as: UTF8.self) }
        let alLuiR = try await cere("POST", "/api/google", ["bilet": bilet(client)]), alLui = try XCTUnwrap(alLuiR["token"] as? String)
        let intrat = try await cere("POST", "/api/google", ["bilet": bilet("sef@gmail.com")]), sef = try XCTUnwrap(intrat["token"] as? String)
        let gasiti = try await cere("GET", "/api/admin?cauta=\(client)", nil, sef)["conturi"] as? [[String: Any]], id = try XCTUnwrap(gasiti?.first?["id"] as? String)
        _ = try await cere("POST", "/api/admin/actiune", ["id": id, "cheie": "gratuit-7"], sef)

        let a = porneste("-server", server, "-bilet-proba", client, "-curat")
        struct Oprit: Error {}
        /// Într-un test async, o verificare picată nu oprește singură testul.
        func cer(_ b: Bool, _ m: String = "") throws { if !b { XCTFail(m); captura("oprit"); throw Oprit() } }
        func text(_ t: String) -> XCUIElement { a.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", t)).firstMatch }
        func astept(_ t: String, _ s: TimeInterval = 25) throws { try cer(text(t).waitForExistence(timeout: s), "nu apare: \(t)") }
        /// Lista desenează rândurile abia când se derulează până la ele.
        /// Cu tastatura deschisă, rândul de sub ea pare la vedere, dar atingerea nu ajunge la el: se derulează deasupra ei.
        func la(_ e: XCUIElement) {
            for _ in 0..<12 {
                let t = a.keyboards.firstMatch, sus = t.exists ? t.frame.minY - 60 : .infinity
                if e.exists && e.isHittable && e.frame.maxY < sus { return }
                if t.exists { a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.5)).press(forDuration: 0.05, thenDragTo: a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.32))) } else { a.swipeUp(velocity: .slow) }
                usleep(300_000)
            }
        }
        func apasa(_ n: String) throws { let b = a.buttons[n].firstMatch; _ = b.waitForExistence(timeout: 8); la(b); try cer(b.exists, "nu găsesc: \(n)"); b.tap() }
        func scrie(_ c: String, _ t: String) { let x = a.textFields[c].firstMatch; _ = x.waitForExistence(timeout: 8); la(x); x.prinde(); if let v = x.value as? String, !v.isEmpty { x.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: v.count)) }; x.typeText(t) }
        func da(_ n: String) throws { let b = a.alerts.buttons[n].firstMatch; try cer(b.waitForExistence(timeout: 15), "nu întreabă: \(n)"); b.tap() }

        let g = a.buttons["Continuă cu Google"]; try cer(g.waitForExistence(timeout: 30)); g.tap()
        let u = a.textFields["cui"]; try cer(u.waitForExistence(timeout: 40)); u.prinde(); u.typeText("12345674"); a.buttons["Caută"].tap(); try apasa("Da, continuă"); try apasa("Continuă"); try apasa("Începe")
        let f = a.buttons["anunt-facturi"]; try cer(f.waitForExistence(timeout: 60)); la(f); f.tap(); try astept("Fă facturile direct de aici"); captura("50-facturi-inceput")
        try apasa("Pornește facturarea"); try astept("Datele tale"); let oras = a.textFields["Localitatea"]; try cer(oras.waitForExistence(timeout: 30)); la(oras); try cer(oras.value as? String == "Oradea", "localitatea"); captura("51-setari"); scrie("Pornește de la numărul", "14")
        try apasa("Modern"); captura("52-aspect"); let st = a.switches["Țin și stocul"].firstMatch; la(st); st.switches.firstMatch.exists ? st.switches.firstMatch.tap() : st.tap(); a.navigationBars.buttons["Salvează"].tap(); try astept("Nicio factură încă")
        // Factura după CUI
        try apasa("Factură nouă"); scrie("Nume sau CUI", "10000008"); try apasa("Ia datele de la ANAF"); try astept("EXEMPLU SRL"); scrie("Produs sau serviciu", "Creare site"); scrie("Preț, lei", "1250,50"); captura("53-noua"); try apasa("Emite factura"); try da("Emite"); try astept("1.250,50 lei"); try cer(a.navigationBars["Factură TC 0014"].waitForExistence(timeout: 60)); captura("54-emisa")
        try apasa("Vezi sau trimite PDF-ul"); sleep(4); captura("55-pdf"); let sub = a.buttons["Vezi sau trimite PDF-ul"].firstMatch
        // Previzualizarea e a sistemului și nu își spune mereu butoanele, deci X-ul se apasă după loc; dacă barele sunt ascunse, o atingere le aduce.
        for n in 0..<10 where !sub.isHittable { a.coordinate(withNormalizedOffset: n % 2 == 0 ? CGVector(dx: 0.905, dy: 0.097) : CGVector(dx: 0.5, dy: 0.5)).tap(); sleep(3) }
        try cer(sub.isHittable, "previzualizarea nu s-a închis")
        // Numerar, cu chitanță; apoi în registru
        let numerar = a.buttons["Numerar"].firstMatch; try cer(numerar.waitForExistence(timeout: 10) || text("A fost plătită").exists); la(numerar); numerar.tap(); try apasa("Trece încasarea"); try astept("Chitanța TCC 0001"); la(text("Chitanța TCC 0001")); try cer(text("Chitanța TCC 0001").exists); captura("56-incasata"); a.navigationBars.buttons["Gata"].tap()
        try cer(a.buttons["doc-TC 0014"].firstMatch.waitForExistence(timeout: 60) || text("TC 0014").exists); captura("57-lista")
        // Contul se leagă la ANAF-ul de probă, cum ar face omul din browser. De aici, facturile pleacă singure și vin cele de la furnizori.
        let legare = try await cere("POST", "/api/spv/leaga", nil, alLui), adresa = try XCTUnwrap(legare["adresa"] as? String), stare = URLComponents(string: adresa)?.queryItems?.first { $0.name == "state" }?.value ?? ""
        _ = try await cere("POST", "/api/spv/gata", ["cod": "x", "stare": stare], alLui)
        // Încă una, stornată
        try apasa("Factură nouă"); try cer(a.buttons["client-EXEMPLU SRL"].waitForExistence(timeout: 60)); a.buttons["client-EXEMPLU SRL"].tap(); let p = a.buttons["produs-Creare site"]; la(p); p.tap(); try apasa("Emite factura"); try da("Emite"); try cer(a.navigationBars["Factură TC 0015"].waitForExistence(timeout: 60)); try apasa("Stornează factura"); try da("Stornează"); try cer(a.navigationBars["Storno TC 0016"].waitForExistence(timeout: 60)); captura("58-storno"); a.navigationBars.buttons["Gata"].tap()
        // Una de la furnizor, trecută la cheltuieli cu datele și PDF-ul ei
        try apasa("Primite"); try apasa("Caută acum în SPV"); try astept("Curent Nord SA"); captura("59-primite"); let sp = a.buttons["spre-plati"].firstMatch; for _ in 0..<6 where !(sp.exists && sp.isHittable) { a.swipeDown(velocity: .slow); usleep(300_000) }; sp.tap(); try astept("De plătit la furnizori"); captura("59b-plati"); a.navigationBars.buttons.element(boundBy: 0).tap(); try astept("Curent Nord SA"); let pr = a.buttons["primita-CN 88"].firstMatch; try cer(pr.waitForExistence(timeout: 60)); la(pr); pr.tap(); try astept("184,37 lei"); captura("60-primita"); try apasa("Trece la cheltuieli")
        let nr = a.textFields["document"]; try cer(nr.waitForExistence(timeout: 60)); try cer(nr.value as? String == "CN 88", "numărul facturii"); try astept("Document atașat"); captura("61-cheltuiala"); a.navigationBars.buttons["Salvează"].tap(); try astept("Trece încă o plată"); a.navigationBars.buttons["Facturi"].firstMatch.tap()
        a.navigationBars.buttons["Închide"].firstMatch.tap(); a.tabBars.buttons["Registru"].tap(); try astept("CN 88"); try astept("TC 0014"); try cer(!text("TC 0015").exists, "factura stornată e în registru")
    }

    /// Contul, cu serverul adevărat pornit lângă simulator: intrare, salvare, telefon golit, datele revin, ștergerea contului.
    func testCont() throws {
        guard let server = ProcessInfo.processInfo.environment["SERVER_PROBA"], !server.isEmpty else { throw XCTSkip("fără server de probă") }
        let email = "iphone.\(UUID().uuidString.prefix(8).lowercased())@gmail.com"
        func text(_ a: XCUIApplication, _ t: String) -> XCUIElement { a.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", t)).firstMatch }
        func deschide() -> XCUIApplication {
            let a = porneste("-server", server, "-bilet-proba", email, "-curat")
            XCTAssertTrue(a.buttons["Continuă cu Google"].waitForExistence(timeout: 60)); return a
        }
        var a = deschide(); captura("30-intrare"); a.buttons["Continuă cu Google"].tap()
        // Întâi cardul: fără el nu se trece mai departe. Pagina de plată se deschide peste aplicație, iar serverul de probă plătește în locul omului.
        // Mac-ul din cloud e uneori foarte încărcat, deci cererea se repetă până răspunde serverul de probă.
        func cere(_ cale: String) {
            final class Raspuns: @unchecked Sendable { var bun = false }
            let raspuns = Raspuns()
            for _ in 0..<6 where !raspuns.bun {
                let e = XCTestExpectation(description: cale); var r = URLRequest(url: URL(string: server + cale)!); r.timeoutInterval = 25
                let t = URLSession.shared.dataTask(with: r) { _, h, _ in raspuns.bun = (h as? HTTPURLResponse)?.statusCode == 200; e.fulfill() }
                t.resume(); _ = XCTWaiter.wait(for: [e], timeout: 30)
            }
            XCTAssertTrue(raspuns.bun, "serverul de probă nu răspunde la \(cale)")
        }
        /// De câte ori a cerut aplicația pagina de plată. Serverul știe sigur, ecranul acoperit nu.
        func vizite() -> Int { (try? String(contentsOf: URL(string: server + "/test/vizite")!, encoding: .utf8)).flatMap { Int($0) } ?? -1 }
        func plateste(_ a: XCUIApplication, _ buton: String, refuza: Bool = false) {
            let b = a.buttons[buton]; XCTAssertTrue(b.waitForExistence(timeout: 60)); for _ in 0..<3 where !b.isHittable { a.swipeUp() }; let inainte = vizite(); b.tap()
            // Pagina acoperă ecranul fără să se plece din aplicație, iar după plată se închide singură.
            for _ in 0..<40 where vizite() == inainte { sleep(1) }
            XCTAssertGreaterThan(vizite(), inainte, "pagina de plată nu s-a deschis"); sleep(4); captura("30c-plata")
            XCTAssertEqual(a.state, .runningForeground); XCTAssertNotEqual(XCUIApplication(bundleIdentifier: "com.apple.mobilesafari").state, .runningForeground, "a plecat în Safari")
            cere("/test/ultim" + (refuza ? "?refuza=1" : ""))
        }
        XCTAssertTrue(a.navigationBars["Încearcă gratuit"].waitForExistence(timeout: 60)); XCTAssertFalse(a.textFields["nume"].exists); captura("30a-card-intai"); a.buttons["plan-luna"].tap(); XCTAssertTrue(text(a, "0 lei").exists)
        plateste(a, "Începe cele 24 de ore gratuite", refuza: true)
        // CUI-ul aduce singur datele; apoi completarea de mână, cum fac cei fără CUI la îndemână.
        let u = a.textFields["cui"]; XCTAssertTrue(u.waitForExistence(timeout: 60)); captura("30d-cui"); for _ in 0..<5 { u.tap(); if a.keyboards.firstMatch.waitForExistence(timeout: 5) { break } }; u.typeText("10000008"); a.buttons["Caută"].tap()
        XCTAssertTrue(text(a, "nu pentru SRL").waitForExistence(timeout: 60)); XCTAssertTrue(a.buttons["Oprește abonamentul"].exists); captura("30f-srl"); a.buttons["Alt CUI"].tap(); u.prinde(); u.typeText("12345674"); a.buttons["Caută"].tap()
        XCTAssertTrue(a.staticTexts["Marin Ana PFA"].waitForExistence(timeout: 60)); captura("30e-gasit"); a.buttons["Completez singur"].tap()
        let n = a.textFields["nume"]; XCTAssertTrue(n.waitForExistence(timeout: 60)); XCTAssertEqual(n.value as? String, "Marin Ana PFA"); n.prinde(); n.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 20) + "Cabinet Test")
        let c = a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Cabinet individual'")).firstMatch
        if !c.isHittable { a.swipeUp() }
        c.tap(); a.buttons["Continuă"].tap(); XCTAssertTrue(text(a, "doar în sistem real").waitForExistence(timeout: 5)); a.buttons["Continuă"].tap(); a.buttons["Începe"].tap()
        XCTAssertTrue(a.buttons["anunt-abonament"].waitForExistence(timeout: 10)); captura("31-acasa-cu-cont")
        a.buttons["adauga"].tap(); let s = a.textFields["Suma, lei"]; XCTAssertTrue(s.waitForExistence(timeout: 5)); s.prinde(); s.typeText("1500,50")
        a.textFields["document"].prinde(); a.textFields["document"].typeText("F1"); a.textFields["explicatie"].prinde(); a.textFields["explicatie"].typeText("Client din cont"); a.buttons["Salvează"].tap()
        XCTAssertTrue(a.buttons["Setări"].waitForExistence(timeout: 5)); a.buttons["Setări"].tap()
        XCTAssertTrue(text(a, "Toate datele sunt salvate în cont").waitForExistence(timeout: 25)); captura("32-setari-cont")
        a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Abonament'")).firstMatch.tap(); let plata = a.buttons["Oprește, nu vreau să plătesc"]; XCTAssertTrue(plata.waitForExistence(timeout: 5)); XCTAssertTrue(text(a, "După aceea se plătesc 29,99 lei").exists)
        XCTAssertFalse(plata.waitForNonExistence(timeout: 3), "ecranul de abonament s-a închis singur"); captura("33-abonament"); a.buttons["Închide"].tap()
        // Ieșirea golește telefonul; la intrare, datele revin din cont.
        let iesi = a.buttons["Ieși din cont"]; XCTAssertTrue(iesi.waitForExistence(timeout: 5)); iesi.tap()
        XCTAssertTrue(a.buttons["Ieși"].waitForExistence(timeout: 5)); captura("35-iesire"); a.buttons["Ieși"].tap(); XCTAssertTrue(a.buttons["Continuă cu Google"].waitForExistence(timeout: 60))
        a.buttons["Continuă cu Google"].tap(); XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(a.staticTexts["Client din cont"].waitForExistence(timeout: 10))

        // Trec cele 24 de ore și cardul e refuzat: contul se închide, iar după plată se redeschide cu tot ce avea.
        cere("/test/trec24"); XCUIDevice.shared.press(.home); sleep(1); a.activate()
        XCTAssertTrue(text(a, "Plata de 29,99 lei nu a trecut").waitForExistence(timeout: 60)); XCTAssertFalse(a.tabBars.buttons["Registru"].exists); XCTAssertFalse(a.staticTexts["Client din cont"].exists); captura("30b-inchis")
        plateste(a, "Plătește 29,99 lei pe lună"); XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap(); XCTAssertTrue(a.staticTexts["Client din cont"].waitForExistence(timeout: 10))

        // Telefon golit, ca după o reinstalare: după intrare, totul revine din cont.
        a.terminate(); a = deschide(); a.buttons["Continuă cu Google"].tap()
        XCTAssertTrue(a.tabBars.buttons["Registru"].waitForExistence(timeout: 60)); a.tabBars.buttons["Registru"].tap()
        XCTAssertTrue(a.staticTexts["Client din cont"].waitForExistence(timeout: 10)); captura("34-revenit-din-cont")
        a.tabBars.buttons["Acasă"].tap(); a.buttons["Setări"].tap()
        let l = a.buttons["Șterge contul și toate datele"]; XCTAssertTrue(a.navigationBars["Setări"].waitForExistence(timeout: 5))
        for _ in 0..<5 where !(l.exists && l.isHittable) { a.swipeUp() }
        l.tap(); let t = a.switches["Am înțeles că nu se mai pot recupera"]; XCTAssertTrue(t.waitForExistence(timeout: 5)); if !t.isHittable { a.swipeUp() }
        t.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); a.buttons["Șterge tot"].tap()
        XCTAssertTrue(a.buttons["Continuă cu Google"].waitForExistence(timeout: 15))
    }
}

extension XCUIElement {
    /// Atinge câmpul până când scrisul chiar ajunge în el. Pe telefoanele lente tastatura întârzie.
    func prinde() {
        for _ in 0..<4 { tap(); for _ in 0..<10 { if value(forKey: "hasKeyboardFocus") as? Bool == true { return }; usleep(200_000) } }
    }
}
