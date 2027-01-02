import XCTest
import UIKit
import StoreKitTest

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

    /// Orice element al cărui text conține `t`: în liste, un rând întreg e un singur buton, cu toate textele lui.
    private func el(_ a: XCUIApplication, _ t: String) -> XCUIElement { a.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", t)).firstMatch }
    private func buton(_ a: XCUIApplication, _ t: String) -> XCUIElement { a.buttons.matching(NSPredicate(format: "label CONTAINS %@ OR identifier == %@", t, t)).firstMatch }
    private func apare(_ e: XCUIElement, _ s: TimeInterval = 10, _ m: String = "", linie: UInt = #line) { XCTAssertTrue(e.waitForExistence(timeout: s), "nu apare: \(m.isEmpty ? e.description : m)", line: linie) }
    /// Coboară până când elementul se poate apăsa. Cu tastatura deschisă, rândul de sub ea pare la vedere, dar atingerea nu ajunge la el.
    /// Un buton din bara de jos nu se mișcă la derulare, deci dacă a rămas pe loc și se poate apăsa, e bun așa.
    private func la(_ a: XCUIApplication, _ e: XCUIElement) {
        var inainte = CGFloat.infinity
        for _ in 0..<12 {
            let t = a.keyboards.firstMatch, acum = e.exists ? e.frame.minY : .infinity
            // Barele de jos plutesc peste listă: un rând de sub ele pare că se poate apăsa, dar atingerea o ia bara.
            let bara = a.buttons["salveaza"].firstMatch, jos = t.exists ? min(t.frame.minY - 60, bara.exists ? bara.frame.minY - 12 : .infinity) : 0
            let liber = t.exists ? e.exists && e.frame.maxY < jos : e.exists && e.frame.midY < a.frame.height * 0.8
            // Cât ecranul încă se mișcă, atingerea ar nimeri rândul vecin.
            if e.exists, e.isHittable, liber || abs(acum - inainte) < 2 { usleep(250_000); if !e.exists || abs(e.frame.minY - acum) < 1 { return }; continue }
            inainte = acum
            if t.exists { a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.45)).press(forDuration: 0.05, thenDragTo: a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.28))) } else { a.swipeUp(velocity: .slow) }
            usleep(300_000)
        }
    }
    /// Înapoi spre capul listei, până iese rândul de sub titlul de sus: acolo pare că se poate apăsa, dar atingerea o ia bara.
    private func coboara(_ a: XCUIApplication, _ e: XCUIElement, _ ori: Int) { for _ in 0..<ori where !(e.exists && e.isHittable && e.frame.minY > 130) { a.swipeDown(velocity: .slow) } }
    private func apasa(_ a: XCUIApplication, _ e: XCUIElement, linie: UInt = #line) {
        // Listele își fac rândurile abia când ajung pe ecran: întâi se derulează, apoi se cere să existe.
        _ = e.waitForExistence(timeout: 3); la(a, e); apare(e, 5, linie: linie); e.tap()
    }
    private func fila(_ a: XCUIApplication, _ n: String, linie: UInt = #line) { let b = a.tabBars.buttons[n]; apare(b, 60, n, linie: linie); b.tap() }
    /// Butonul din mijlocul barei, apoi ce s-a cerut din „Ce adaugi?”. Fila de dinainte rămâne aleasă.
    private func adauga(_ a: XCUIApplication, _ ce: String, linie: UInt = #line) { fila(a, "Adaugă", linie: linie); let b = a.buttons["ce-\(ce)"].firstMatch; if !b.waitForExistence(timeout: 6) { fila(a, "Adaugă", linie: linie) }; apare(b, 10, ce, linie: linie); b.tap() }
    private func scrie(_ a: XCUIApplication, _ c: String, _ t: String, linie: UInt = #line) { let x = a.textFields[c].firstMatch; _ = x.waitForExistence(timeout: 3); la(a, x); apare(x, 5, c, linie: linie); x.prinde(); x.typeText(t) }
    private func setari(_ a: XCUIApplication, linie: UInt = #line) { let b = a.buttons["Setări"].firstMatch; if !b.waitForExistence(timeout: 5) { fila(a, "Acasă", linie: linie) }; apare(b, 60, "Setări", linie: linie); b.tap(); apare(a.navigationBars["Setări"], linie: linie) }
    /// Pornirea fără cont: numele, forma și impozitarea.
    private func pornire(_ nume: String, _ capturi: Bool = false) -> XCUIApplication {
        let a = porneste("-gol"), n = a.textFields["nume"]; apare(n, 60); n.prinde(); n.typeText(nume)
        if capturi { captura("PasNume") }; a.buttons["Continuă"].tap(); apare(el(a, "Persoană fizică autorizată")); if capturi { captura("PasForma") }
        a.buttons["Continuă"].tap(); apare(el(a, "Sistem real")); return a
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

    /// Ora rămâne albă pe antetul închis și când tema e aleasă luminoasă, apoi redevine neagră pe ecranele deschise.
    func testOraSeCiteste() {
        let a = porneste("-demo", "-tema", "luminoasa"); apare(el(a, "Urmează"), 60); sleep(2); captura("Ora-sus"); XCTAssertTrue(oraAlba(), "ora e neagră pe antetul închis")
        a.swipeUp(); sleep(1); captura("Ora-jos"); XCTAssertTrue(oraAlba(), "ora e neagră după derulare")
        let t = buton(a, "Inventar pe 2026"); la(a, t); t.tap(); apare(a.navigationBars.buttons.firstMatch, 10); sleep(1); captura("Ora-pas"); XCTAssertFalse(oraAlba(), "ora e albă pe ecranul deschis")
        a.navigationBars.buttons.firstMatch.tap(); sleep(2); captura("Ora-inapoi"); XCTAssertTrue(oraAlba(), "ora nu revine albă"); fila(a, "Registru"); sleep(1); captura("Ora-registru"); XCTAssertFalse(oraAlba(), "ora e albă în Registru"); fila(a, "Acasă"); sleep(1); XCTAssertTrue(oraAlba())
    }
    /// Cel mai depărtat de fond pixel din colțul cu ora.
    private func oraAlba() -> Bool {
        guard let tot = XCUIScreen.main.screenshot().image.cgImage, let i = tot.cropping(to: CGRect(x: 150, y: 75, width: 150, height: 50)) else { return false }
        let w = i.width, h = i.height; var p = [UInt8](repeating: 0, count: w * h * 4)
        guard let c = CGContext(data: &p, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
        c.draw(i, in: CGRect(x: 0, y: 0, width: w, height: h))
        let fond = Int(p[1]); var scris = fond
        for k in stride(from: 1, to: p.count, by: 4) { let v = Int(p[k]); if abs(v - fond) > abs(scris - fond) { scris = v } }
        return fond < 110 && scris > 200
    }
    func testEcrane() {
        let a = porneste("-demo")
        apare(el(a, "Urmează"), 60); apare(el(a, "75.330,00 lei"), 5, "ce rămâne după taxe"); XCTAssertTrue(el(a, "pui deoparte pentru taxe").exists); captura("Main")
        // Anul încheiat se vede de pe Acasă și rămâne ales în Taxe.
        let an = a.segmentedControls["Anul"].exists ? a.segmentedControls["Anul"] : a.segmentedControls.firstMatch; an.buttons["2025"].tap(); apare(el(a, "încasați în 2025"), 5); captura("Main-an-trecut"); an.buttons["2026"].tap(); apare(el(a, "încasați în 2026"), 5)
        a.swipeUp(); captura("Main-jos"); a.swipeDown(); a.swipeDown()
        // „Adaugă” deschide foaia, dar fila rămâne cea dinainte.
        fila(a, "Adaugă"); apare(el(a, "Fotografiază un bon")); captura("Plus"); a.swipeDown(velocity: .fast); XCTAssertTrue(el(a, "Fotografiază un bon").waitForNonExistence(timeout: 5)); XCTAssertTrue(a.tabBars.buttons["Acasă"].isSelected)
        fila(a, "Registru"); apare(el(a, "14.200,00 lei"), 5); XCTAssertTrue(el(a, "3 operațiuni").exists); captura("Registru")
        XCTAssertTrue(areAlbastru(buton(a, "+6.500,00")), "suma încasată nu se vede"); XCTAssertTrue(areAlbastru(a.buttons["Luna precedentă"]), "săgeata nu se vede")
        a.buttons["Plăți"].firstMatch.tap(); XCTAssertTrue(buton(a, "+6.500,00").waitForNonExistence(timeout: 5)); XCTAssertTrue(buton(a, "Petrol Vest SRL").exists); a.buttons["Încasări"].firstMatch.tap(); apare(buton(a, "+6.500,00"), 5); XCTAssertFalse(buton(a, "Petrol Vest SRL").exists)
        fila(a, "Taxe"); apare(el(a, "44.670,00 lei"), 5); captura("Taxe")
        // Încă 5.000 lei cheltuiți ar scădea taxele cu 950 lei.
        scrie(a, "Mai cheltui, lei", "5000"); apare(el(a, "950,00 lei"), 5); captura("Taxe-jos"); for _ in 0..<4 { a.swipeDown() }
        let d = a.buttons["Declarația unică"].firstMatch; apasa(a, d); apare(a.navigationBars["Declarația unică"], 5); captura("Declaratie"); buton(a, "Venit brut").tap(); apare(el(a, "Copiat"), 5)
        a.navigationBars.buttons.firstMatch.tap(); apasa(a, a.buttons["Termene"].firstMatch); apare(a.navigationBars["Termene"], 5); let d301 = buton(a, "De plătit 65,52 lei"); _ = d301.waitForExistence(timeout: 3); la(a, d301); apare(d301, 5); captura("Termene")
    }

    /// Setările, împărțite pe ecrane, și căutarea din orice loc.
    func testSetariSiCautare() {
        let a = porneste("-demo"); setari(a); captura("Setari"); func inapoi() { a.navigationBars.buttons.firstMatch.tap(); apare(a.navigationBars["Setări"], 5) }
        a.buttons["Activitatea"].firstMatch.tap(); apare(a.navigationBars["Activitatea"], 5); captura("Activitate"); inapoi()
        a.buttons["Situația ta"].firstMatch.tap(); apare(a.navigationBars["Situația ta"], 5); captura("Situatie"); let p = a.switches["Pensionar"].firstMatch; la(a, p); p.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); a.buttons["Salvează"].firstMatch.tap()
        // Pensionarul nu plătește CAS: taxele scad de la 44.670 lei.
        apare(a.navigationBars["Setări"], 5); XCTAssertTrue(buton(a, "Pensionar").exists); a.buttons["Închide"].firstMatch.tap(); fila(a, "Taxe"); apare(el(a, "Nu datorezi CAS"), 5); XCTAssertFalse(el(a, "44.670,00 lei").exists)
        fila(a, "Registru"); a.buttons["Caută"].firstMatch.tap(); let s = a.searchFields.firstMatch; apare(s); s.prinde()
        // Suma se găsește și scrisă fără punctul de la mii.
        s.typeText("3500"); apare(buton(a, "Atelier Brad SRL")); s.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 4) + "brad"); apare(buton(a, "Atelier Brad SRL")); captura("Cautare")
        buton(a, "Atelier Brad SRL").tap(); apare(el(a, "3.500,00 lei"), 5); captura("Operatiune-incasare")
    }

    func testPornireSiAdaugare() {
        let a = pornire("Test PFA", true); captura("PasImpozit"); a.buttons["Începe"].tap()
        apare(el(a, "Bine ai venit")); captura("AcasaGoala"); adauga(a, "Încasare")
        scrie(a, "Suma, lei", "1500,50"); scrie(a, "document", "F1"); scrie(a, "explicatie", "Client Test")
        captura("Incasare"); a.buttons["salveaza"].tap(); fila(a, "Registru")
        apare(buton(a, "Client Test"), 5); XCTAssertTrue(buton(a, "Client Test").label.contains("+1.500,50")); captura("Registru-dupa-adaugare")
    }

    func testPlata() {
        let a = porneste("-demo"); adauga(a, "Plată")
        scrie(a, "Suma, lei", "300"); scrie(a, "document", "B9"); scrie(a, "explicatie", "Benzinaria Test\n")
        apasa(a, a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Categorie'")).firstMatch)
        let auto = a.buttons["Combustibil și mașină"]; apare(auto, 5); auto.tap()
        // Înainte de salvare se vede cât se scade și cu cât scad taxele.
        let s = el(a, "Se scad 150,00 lei"); la(a, s); apare(s, 5); XCTAssertTrue(el(a, "28,00 lei").exists); captura("Adauga"); a.buttons["salveaza"].tap(); fila(a, "Registru")
        let r = buton(a, "Benzinaria Test"); apare(r, 5); XCTAssertTrue(r.label.contains("B9, combustibil și mașină, se scad 150,00"), r.label); XCTAssertTrue(r.label.contains("−300,00"), r.label)
        // Plata trebuie să micșoreze taxele imediat: 44.670 → 44.642.
        fila(a, "Taxe"); apare(el(a, "44.642,00 lei"), 5); captura("Taxe-dupa-plata")
    }

    func testStornare() {
        let a = porneste("-demo"); fila(a, "Registru")
        let r = buton(a, "Studio Nord SRL"); apare(r, 5); r.swipeLeft()
        let b = a.buttons["Stornează"].firstMatch; apare(b, 5); b.tap()
        apare(a.staticTexts["Stornezi operațiunea?"], 5); captura("Registru-stornare")
        a.buttons.matching(identifier: "Stornează").allElementsBoundByIndex.last { $0.isHittable }?.tap()
        apare(buton(a, "−6.500,00"), 5); captura("Registru-stornat")
    }

    func testNorma() {
        let a = pornire("Test II"); apasa(a, buton(a, "Normă de venit")); XCTAssertFalse(a.buttons["Începe"].isEnabled, "merge mai departe fără normă")
        scrie(a, "norma", "52000"); captura("PasImpozit-norma"); a.buttons["Începe"].tap()
        apare(el(a, "Urmează"), 5); fila(a, "Taxe"); apare(el(a, "22.550,00 lei"), 5); captura("Taxe-norma")
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "10000"); scrie(a, "document", "F1"); scrie(a, "explicatie", "Client Test"); a.buttons["salveaza"].tap()
        fila(a, "Acasă"); apare(el(a, "din plafonul de 25.000 euro"), 5); XCTAssertTrue(el(a, "22.550,00 lei").exists); captura("Main-norma")
    }

    func testOblio() {
        let a = porneste("-demo"); fila(a, "Registru")
        a.buttons["Acțiuni"].tap(); apare(a.buttons["Importă din Oblio"], 5); a.buttons["Importă din Oblio"].tap()
        let e = a.textFields["oblio-email"]; apare(e, 5); captura("OblioImport-conectare")
        e.prinde(); e.typeText("test@exemplu.ro"); let c = a.secureTextFields["oblio-cheie"]; c.prinde(); c.typeText("gresit")
        a.buttons["Conectează"].tap(); apare(a.alerts.buttons["OK"], 5); a.alerts.buttons["OK"].tap()
        c.prinde(); c.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8) + "cheie"); a.buttons["Conectează"].tap()
        let k = a.buttons["Caută toate încasările"]; apare(k, 5); captura("OblioAni"); k.tap(); apare(a.buttons["importa"], 5)
        // Anul se schimbă fără altă căutare.
        a.segmentedControls.buttons["2025"].tap(); apare(el(a, "Nicio încasare găsită pentru 2025"), 5); a.segmentedControls.buttons["2026"].tap()
        apare(a.buttons["importa"], 5); XCTAssertEqual(a.buttons["importa"].label, "Importă 2 încasări"); XCTAssertTrue(el(a, "3.250,50").exists, "totalul de importat"); captura("OblioImport")
        a.buttons["importa"].tap(); apare(buton(a, "Pensiunea Mălin"), 5); captura("Registru-dupa-oblio")
    }

    /// Factură în engleză și în euro: aplicația trebuie să completeze singură totul.
    private func verificaFactura(_ mod: String, _ nume: String) {
        let a = porneste("-demo", mod); adauga(a, "Plată")
        apare(a.staticTexts["curs"], 40); captura(nume)
        XCTAssertEqual(a.textFields["Suma, lei"].value as? String, "32,36")
        XCTAssertEqual(a.textFields["document"].value as? String, "AB12CD34-0007")
        XCTAssertEqual(a.textFields["explicatie"].value as? String, "Exemplu Ireland, Limited")
        a.buttons["salveaza"].tap(); fila(a, "Registru")
        let r = buton(a, "Exemplu Ireland, Limited"); apare(r, 5); XCTAssertTrue(r.label.contains("AB12CD34-0007, software și abonamente"), r.label); XCTAssertTrue(r.label.contains("D301 până pe 25 ian"), r.label)
        r.tap(); apare(el(a, "32,36 lei, integral"), 5); XCTAssertTrue(el(a, "21 decembrie").exists)
    }
    func testFacturaPDF() { verificaFactura("-factura-pdf", "Adauga-pdf") }
    /// Pe 1 ianuarie pui o factură din decembrie: ziua e a facturii, deci ești întrebat, iar registrul se deschide pe luna salvată. A doua oară nu se mai adaugă.
    func testPlataDinLunaTrecuta() {
        let a = porneste("-demo", "-factura-pdf", "-anul-nou"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40); vad(a, el(a, "Pune ziua în care ai plătit")); captura("Adauga-verifica-data"); a.buttons["salveaza"].tap()
        apare(a.navigationBars["Registru"], 10); apare(buton(a, "Exemplu Ireland, Limited"), 5); XCTAssertTrue(el(a, "Decembrie 2026").exists); captura("Registru-luna-platii")
        adauga(a, "Plată"); apare(a.staticTexts["curs"], 40); a.buttons["salveaza"].tap(); apare(a.alerts["O ai deja în registru"], 5); captura("Adauga-dublura")
        // „Arată-mi-o” deschide chiar fișa ei; sub fișă, registrul e pe luna ei.
        a.alerts.buttons["Arată-mi-o"].firstMatch.tap(); apare(el(a, "prin bancă, 21 decembrie"), 10); captura("Dublura-fisa"); inchideFisa(a); XCTAssertTrue(el(a, "Decembrie 2026").exists); seVede(a, buton(a, "Exemplu Ireland, Limited"))
        XCTAssertEqual(a.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Exemplu Ireland, Limited")).count, 1)
    }
    private func inchideFisa(_ a: XCUIApplication, linie: UInt = #line) { let b = a.buttons["Închide"].firstMatch; apare(b, 5, "Închide", linie: linie); b.tap(); XCTAssertTrue(b.waitForNonExistence(timeout: 5), "fișa nu s-a închis", line: linie) }
    /// E chiar pe ecran, fără să derulezi tu.
    private func seVede(_ a: XCUIApplication, _ e: XCUIElement, linie: UInt = #line) {
        apare(e, 10, linie: linie)
        func bine() -> Bool { e.exists && e.isHittable && e.frame.midY < a.frame.height * 0.88 }
        for _ in 0..<20 where !bine() { usleep(300_000) }
        XCTAssertTrue(bine(), "nu e pe ecran: \(e.frame)", line: linie)
    }
    /// Plata nouă nu e în capul listei și nici nu se potrivește cu filtrul ales: registrul renunță la filtru și se derulează până la ea.
    func testSeVedeDupaSalvare() {
        let a = porneste("-demo"); fila(a, "Registru"); a.buttons["Încasări"].firstMatch.tap(); XCTAssertTrue(buton(a, "Petrol Vest SRL").waitForNonExistence(timeout: 5))
        adauga(a, "Plată"); scrie(a, "Suma, lei", "12,50"); scrie(a, "document", "B9"); scrie(a, "explicatie", "Exemplu Papetarie\n"); ziua(a, "data-platii", "10 decembrie"); a.buttons["salveaza"].tap()
        apare(a.navigationBars["Registru"], 10); seVede(a, buton(a, "Exemplu Papetarie")); captura("Registru-dupa-salvare")
    }
    /// Plata era pusă cu data facturii, iar pe document scrie că s-a plătit în ianuarie: se mută pe ziua bună, își primește documentul și rămâne una singură.
    func testMutaPlataDejaPusa() {
        let a = porneste("-demo", "-anul-nou", "-factura-achitata"), r = buton(a, "Proiecte Exemplu SRL")
        func intreaba() -> XCUIElement { adauga(a, "Plată"); apare(el(a, "Factura e pe CNP, nu pe activitate."), 40); let b = a.buttons["salveaza"].firstMatch; captura("Adauga-pe-cnp"); b.tap(); let q = a.alerts["E aceeași factură?"]; apare(q, 5); return q }
        let q = intreaba(); XCTAssertTrue(q.buttons["Mut-o pe 1 ianuarie 2027"].exists); XCTAssertTrue(q.buttons["E altă plată"].exists); XCTAssertTrue(q.buttons["Înapoi"].exists); captura("Dublura-alta-zi")
        q.buttons["Arată-mi-o"].firstMatch.tap(); apare(el(a, "prin bancă, 10 decembrie"), 10); XCTAssertFalse(a.buttons["Vezi documentul"].exists); inchideFisa(a); seVede(a, r); sus(a); apare(el(a, "Decembrie 2026"), 5)
        intreaba().buttons["Mut-o pe 1 ianuarie 2027"].firstMatch.tap(); apare(el(a, "prin bancă, 1 ianuarie"), 10); apare(a.buttons["Vezi documentul"].firstMatch, 5); captura("Dublura-mutata")
        inchideFisa(a); sus(a); apare(el(a, "Ianuarie 2027"), 5); seVede(a, r); XCTAssertEqual(a.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Proiecte Exemplu SRL")).count, 1)
        a.buttons["Luna precedentă"].firstMatch.tap(); apare(el(a, "Decembrie 2026"), 5); XCTAssertFalse(r.exists, "a rămas și în decembrie")
    }

    /// Ecranul de verificare, pornit de pe Acasă: documentele se citesc, iar fiecare problemă se rezolvă de acolo, fără să plece omul din el.
    func testVerificare() {
        let a = porneste("-demo", "-anul-nou", "-verificare"), b = a.buttons["defacut-verificare"].firstMatch; vad(a, b); XCTAssertTrue(b.label.contains("De verificat în registru"), b.label); captura("Acasa-de-verificat"); apasa(a, b)
        let sus = a.navigationBars["Verificare"]; apare(sus, 5); apare(el(a, "4 lucruri de văzut"), 60); XCTAssertTrue(el(a, "Un document nu s-a putut citi.").exists); captura("Verificare")
        // Un singur an, apoi ghidul declarației lui.
        apasa(a, a.buttons["2025"].firstMatch); apare(el(a, "Ai depus declarația pe 2025?"), 5); XCTAssertFalse(el(a, "Aceeași factură, în două zile").exists); captura("Verificare-2025")
        apasa(a, a.buttons["Vezi ce depui"].firstMatch); apare(a.navigationBars["Declarația unică pe 2025"], 5); a.navigationBars.buttons.firstMatch.tap(); apare(sus, 5)
        apasa(a, a.buttons["Am depus-o"].firstMatch); apare(el(a, "3 lucruri de văzut"), 10)
        // Ștergerea întreabă mereu și spune ce se întâmplă cu luna închisă și cu declarația.
        let s = a.buttons["Șterge-o pe cea din 3 noiembrie 2025"].firstMatch, q = a.alerts["Ștergi operațiunea?"]
        apasa(a, s); apare(q, 5); XCTAssertTrue(el(a, "Luna noiembrie 2025 e închisă.").exists); XCTAssertTrue(el(a, "depui una rectificativă").exists); captura("Verificare-sterge"); q.buttons["Renunță"].firstMatch.tap(); XCTAssertTrue(q.waitForNonExistence(timeout: 5)); XCTAssertTrue(el(a, "3 lucruri de văzut").exists)
        apasa(a, s); apare(q, 5); q.buttons["Șterge definitiv"].firstMatch.tap(); apare(el(a, "2 lucruri de văzut"), 10); XCTAssertTrue(sus.exists)
        // Mutarea într-o lună deschisă se face pe loc.
        apasa(a, a.buttons["Mut-o pe 1 ianuarie 2027"].firstMatch); apare(el(a, "Am mutat-o pe 1 ianuarie 2027"), 5); apare(el(a, "Un lucru de văzut"), 5); captura("Verificare-mutata")
        apasa(a, a.buttons["Vezi plata"].firstMatch); apare(el(a, "prin bancă, 1 ianuarie"), 10); XCTAssertTrue(a.buttons["Vezi documentul"].exists); inchideFisa(a)
        apasa(a, a.buttons["E bine așa"].firstMatch); apare(el(a, "Nimic de corectat"), 10); XCTAssertTrue(sus.exists, "a plecat din ecran după ultima reparație"); captura("Verificare-gata")
        a.navigationBars.buttons.firstMatch.tap(); XCTAssertTrue(b.waitForNonExistence(timeout: 5))
    }
    /// Celelalte intrări: meniul din Registru, Taxe și căutarea. O plată salvată între timp readuce registrul, nu ecranul de verificare rămas deschis.
    func testVerificareIntrari() {
        let a = porneste("-demo"), sus = a.navigationBars["Verificare"]; fila(a, "Registru"); a.buttons["Acțiuni"].tap(); let m = a.buttons["Verifică registrul"].firstMatch; apare(m, 5); m.tap(); apare(sus, 5); apare(el(a, "Nimic de corectat"), 30); captura("Verificare-nimic")
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "100"); scrie(a, "document", "F9"); scrie(a, "explicatie", "Client Test"); a.buttons["salveaza"].tap(); apare(a.navigationBars["Registru"], 10); seVede(a, buton(a, "Client Test"))
        fila(a, "Taxe"); apasa(a, a.buttons["Verifică registrul"].firstMatch); apare(sus, 5); a.navigationBars.buttons.firstMatch.tap()
        fila(a, "Registru"); a.buttons["Caută"].firstMatch.tap(); let s = a.searchFields.firstMatch; apare(s); s.prinde(); s.typeText("verific"); apasa(a, buton(a, "Verifică registrul")); apare(sus, 5)
    }
    func testVerificareIntunecat() {
        let a = porneste("-demo", "-anul-nou", "-verificare", "-intunecat"); apasa(a, a.buttons["defacut-verificare"].firstMatch); apare(a.navigationBars["Verificare"], 5); apare(el(a, "4 lucruri de văzut"), 60); captura("VerificareIntunecat"); a.swipeUp(); captura("VerificareIntunecat-jos")
    }

    /// Aceeași plată pusă de trei ori: la deschidere rămâne una singură, iar omul află.
    func testCopiiSterse() {
        let a = porneste("-demo", "-copii"); apare(a.alerts["Registrul e curat"], 20); XCTAssertTrue(el(a, "Am șters 2 copii din registru: FF-431000").exists); captura("Copii-sterse"); a.alerts.buttons["Am înțeles"].firstMatch.tap()
        apasa(a, a.buttons["toate-termenele"].firstMatch); apare(a.navigationBars["Termene"], 5); a.navigationBars.buttons.firstMatch.tap()
        fila(a, "Registru"); vad(a, buton(a, "Proiecte Exemplu SRL")); XCTAssertEqual(a.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Proiecte Exemplu SRL")).count, 1)
    }
    /// Foaia se închide peste Acasă, apoi se deschid termenele: butoanele din bară se citesc și în afara ecranului lor, ca la VoiceOver.
    func testTermeneDupaPlata() {
        let a = porneste("-demo", "-factura-pdf", "-ramane"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40); a.buttons["salveaza"].tap()
        fila(a, "Acasă"); apasa(a, a.buttons["toate-termenele"].firstMatch); apare(a.navigationBars["Termene"], 10); apare(buton(a, "De plătit între 71,19 și 72,24 lei"), 5)
    }
    func testFacturaPoza() { verificaFactura("-factura-poza", "Adauga-poza") }

    /// Coboară până la element și cere să fie acolo.
    private func vad(_ a: XCUIApplication, _ e: XCUIElement, linie: UInt = #line) { _ = e.waitForExistence(timeout: 3); la(a, e); apare(e, 5, linie: linie) }

    /// Furnizorul a pus TVA pe factură: se citește singur, suma de plată e un interval, iar după ce alegi rămâne una singură, peste tot.
    func testD301CuTVA() {
        let a = porneste("-demo", "-factura-pdf"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40)
        func tva() { let t = a.textFields["TVA pe factură, EUR"].firstMatch; vad(a, t); XCTAssertEqual(t.value as? String, "1,05") }
        tva(); XCTAssertTrue(a.descendants(matching: .any)["data-facturii"].firstMatch.exists); let nota = el(a, "Până pe 25 ianuarie depui D301 și D390"); vad(a, nota); captura("Adauga-tva"); a.buttons["salveaza"].tap()
        fila(a, "Acasă"); apasa(a, a.buttons["toate-termenele"].firstMatch); apare(a.navigationBars["Termene"], 5); apasa(a, buton(a, "De plătit între 71,19 și 72,24 lei")); apare(a.navigationBars["D301"], 5)
        let suma = a.descendants(matching: .any)["de-platit"].firstMatch; apare(suma, 5); XCTAssertTrue(suma.label.contains("între 71,19 și 72,24 lei"), suma.label); XCTAssertTrue(suma.label.contains("Întreabă ANAF"), suma.label); captura("D301-cu-tva")
        apasa(a, buton(a, "Exemplu Ireland, Limited"))
        func casuta(_ n: String, _ v: String, linie: UInt = #line) { let c = a.buttons["copiaza-\(n)"].firstMatch; vad(a, c, linie: linie); XCTAssertTrue(c.label.contains(v), c.label, line: linie) }
        // Până alegi, sumele care depind de alegere nu se pot copia.
        casuta("Data document", "21/12/2026"); XCTAssertTrue(el(a, "Alege după ce îți răspunde ANAF").exists); vad(a, el(a, "alege mai sus")); XCTAssertFalse(a.buttons["copiaza-Valoare în valută"].exists); captura("D301-de-ales")
        let fara = a.buttons["Fără TVA-ul ei"].firstMatch; coboara(a, fara, 4); apare(fara, 5); fara.tap(); XCTAssertTrue(el(a, "Alege după ce îți răspunde ANAF").waitForNonExistence(timeout: 5))
        casuta("Valoare în valută", "5,00")
        // Cursul e cel dinaintea zilei facturii, nu cel din ziua ei.
        casuta("Curs valutar", "5,3000"); casuta("TVA datorat", "5,67"); captura("D301-fara-tva")
        coboara(a, suma, 8)
        apare(suma, 5); XCTAssertTrue(suma.label.contains("71,19 lei"), suma.label); XCTAssertFalse(suma.label.contains("între"), suma.label)
        apasa(a, a.buttons["tva"].firstMatch); apasa(a, a.buttons["Copiază întrebarea pentru ANAF"].firstMatch); apare(el(a, "Copiat"), 5); captura("D301-mesaje")
        // Alegerea se vede și în listă, și în D390.
        a.navigationBars.buttons.firstMatch.tap(); apare(buton(a, "De plătit 71,19 lei"), 5); apasa(a, buton(a, "D390")); apare(a.navigationBars["D390"], 5); apasa(a, buton(a, "Exemplu Ireland, Limited")); casuta("Denumire", "Exemplu Ireland, Limited"); casuta("Bază de impozitare", "27"); captura("D390-fara-tva")
        // La modificare, valuta și TVA-ul sunt tot acolo.
        a.navigationBars.buttons.firstMatch.tap(); fila(a, "Registru"); let r = buton(a, "Exemplu Ireland, Limited"); apare(r, 5); r.tap(); apasa(a, a.buttons["Modifică"].firstMatch); apare(a.navigationBars["Modifică plata"], 5); apare(el(a, "Pe factură sunt 6,05 EUR."), 5); tva()
    }

    /// Factura din octombrie plătită în decembrie: termenele ei au trecut, dar stau primele până le bifezi.
    func testTermenTrecut() {
        let a = porneste("-demo", "-facturi-straine"); fila(a, "Taxe"); let t = a.buttons["Termene"].firstMatch; vad(a, t); XCTAssertTrue(t.label.contains("D301: termenul a trecut"), t.label)
        fila(a, "Acasă"); let acasa = buton(a, "A trecut. De plătit 210 lei"); vad(a, acasa); captura("Acasa-termen-trecut"); apasa(a, a.buttons["toate-termenele"].firstMatch); apare(a.navigationBars["Termene"], 5)
        let r = buton(a, "De plătit 210 lei"); apare(r, 5); XCTAssertTrue(r.label.contains("a trecut"), r.label); XCTAssertLessThan(r.frame.minY, buton(a, "Inventar").frame.minY); captura("Termene-trecute")
        apasa(a, r); apare(a.navigationBars["D301"], 5); apare(el(a, "Termenul a trecut. Depune cât mai repede."), 5); XCTAssertTrue(el(a, "termenul a fost 25 noiembrie").exists); captura("D301-trecut")
        let g = a.buttons["Am făcut tot"]; apare(g, 5); g.tap(); apare(a.buttons["Nu e făcut încă"], 5); a.navigationBars.buttons.firstMatch.tap(); apare(a.navigationBars["Termene"], 5)
        XCTAssertTrue(r.waitForNonExistence(timeout: 5)); let d390 = buton(a, "D390"); apare(d390, 5); XCTAssertTrue(d390.label.contains("a trecut"), d390.label)
    }

    /// Înapoi la capul registrului, unde scrie luna.
    private func sus(_ a: XCUIApplication) { let l = a.buttons["Luna precedentă"].firstMatch; for _ in 0..<8 where !(l.exists && l.isHittable) { a.swipeDown() } }
    /// Alege o zi din luna arătată de calendarul unui câmp de dată.
    private func ziua(_ a: XCUIApplication, _ camp: String, _ zi: String, linie: UInt = #line) {
        apasa(a, a.descendants(matching: .any)[camp].firstMatch, linie: linie); let z = a.buttons.matching(NSPredicate(format: "label CONTAINS %@", zi)).firstMatch; apare(z, 25, zi, linie: linie); z.tap()
        let afara = a.buttons["PopoverDismissRegion"].firstMatch; if afara.exists { afara.tap() } else { a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.02)).tap() }
    }
    /// Când corectezi ziua plății, data facturii rămâne pe loc dacă factura a fost citită, în valută; altfel merge după plată.
    func testCorecteazaZiuaPlatii() {
        let a = porneste("-demo", "-facturi-straine"); fila(a, "Registru")
        for (nume, ramane) in [("Exemplu Valuta", true), ("Exemplu Lei", false)] {
            apasa(a, buton(a, nume)); apasa(a, a.buttons["Modifică"].firstMatch); apare(a.navigationBars["Modifică plata"], 5)
            ziua(a, "data-platii", "10 decembrie"); captura("Modifica-ziua-\(ramane ? "valuta" : "lei")"); a.buttons["salveaza"].tap()
            XCTAssertTrue(a.navigationBars["Modifică plata"].waitForNonExistence(timeout: 15)); apare(el(a, "prin bancă, 10 decembrie"), 5)
            let f = el(a, "Data facturii"); if ramane { apare(f, 5); XCTAssertTrue(f.label.contains("16 decembrie 2026"), f.label) } else { XCTAssertFalse(f.exists) }
            a.buttons["Închide"].firstMatch.tap(); XCTAssertTrue(a.buttons["Închide"].firstMatch.waitForNonExistence(timeout: 5))
        }
    }

    /// O sumă care nu seamănă cu factura e anunțată, iar un produs din străinătate nu intră în D301.
    func testProdusDinStrainatate() {
        let a = porneste("-demo", "-factura-pdf"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40)
        let s = a.textFields["Suma, lei"].firstMatch; s.prinde(); s.typeText("330"); XCTAssertEqual(s.value as? String, "330"); apare(el(a, "Suma în lei nu seamănă"), 5); captura("Adauga-alta-suma")
        // Avertismentul stă chiar sub sumă, înaintea cursului.
        XCTAssertLessThan(a.staticTexts["avertisment-curs"].firstMatch.frame.minY, a.staticTexts["curs"].firstMatch.frame.minY)
        func categoria(_ n: String) { apasa(a, a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Categorie'")).firstMatch); let c = a.buttons[n].firstMatch; apare(c, 5); c.tap() }
        // La produs câmpurile facturii dispar, dar ce era scris revine odată cu categoria.
        categoria("Echipament"); vad(a, el(a, "La produse din străinătate regula e alta")); XCTAssertFalse(a.textFields["TVA pe factură, EUR"].exists); categoria("Software și abonamente"); let t = a.textFields["TVA pe factură, EUR"].firstMatch; vad(a, t); XCTAssertEqual(t.value as? String, "1,05")
        for _ in 0..<6 where !el(a, "Software și abonamente").isHittable { a.swipeDown(velocity: .slow) }; categoria("Echipament")
        vad(a, el(a, "La produse din străinătate regula e alta")); XCTAssertFalse(a.textFields["TVA pe factură, EUR"].exists); XCTAssertFalse(a.descendants(matching: .any)["data-facturii"].firstMatch.exists); captura("Adauga-produs"); a.buttons["salveaza"].tap()
        fila(a, "Registru"); let r = buton(a, "Exemplu Ireland, Limited"); apare(r, 5); XCTAssertTrue(r.label.contains("330,00"), r.label); XCTAssertFalse(r.label.contains("D301"), r.label)
    }

    func testModificaSiSterge() {
        let a = porneste("-demo"); fila(a, "Registru")
        let r = buton(a, "Petrol Vest SRL"); apare(r, 5); r.tap()
        // Rândul deschide foaia cu detalii; modificarea e de acolo.
        apare(el(a, "Se scade"), 5); XCTAssertTrue(el(a, "140,00 lei").exists); captura("Operatiune"); XCTAssertTrue(el(a, "Nu are document").exists); apasa(a, a.buttons["Modifică"].firstMatch)
        apare(a.navigationBars["Modifică plata"], 5); captura("Adauga-modifica")
        let s = a.textFields["Suma, lei"]; XCTAssertEqual(s.value as? String, "280,00")
        s.prinde(); s.typeText("300,50"); XCTAssertEqual(s.value as? String, "300,50"); a.buttons["salveaza"].tap()
        apare(el(a, "−300,50 lei"), 5); a.buttons["Închide"].firstMatch.tap(); apare(r, 5); XCTAssertTrue(r.label.contains("−300,50"), r.label); XCTAssertFalse(buton(a, "−280,00").exists)
        r.swipeLeft(); apare(a.buttons["Șterge"], 5); a.buttons["Șterge"].tap()
        apare(a.buttons["Șterge definitiv"], 5); a.buttons["Șterge definitiv"].tap()
        XCTAssertTrue(r.waitForNonExistence(timeout: 5)); captura("Registru-dupa-stergere")
    }

    /// Ștearsă din formular, operațiunea nu lasă în urmă o foaie goală.
    func testStergeDinFormular() {
        let a = porneste("-demo"); fila(a, "Registru"); let r = buton(a, "Petrol Vest SRL"); apare(r, 5); r.tap(); apasa(a, a.buttons["Modifică"].firstMatch); apare(a.navigationBars["Modifică plata"], 5)
        apasa(a, a.buttons["Șterge operațiunea"].firstMatch); apare(a.staticTexts["Ștergi operațiunea?"], 5); a.buttons.matching(identifier: "Șterge").allElementsBoundByIndex.last { $0.isHittable }?.tap()
        XCTAssertTrue(a.buttons["Închide"].firstMatch.waitForNonExistence(timeout: 10), "a rămas o foaie goală"); XCTAssertFalse(r.exists); XCTAssertTrue(buton(a, "Studio Nord SRL").isHittable)
    }

    func testStergeTot() {
        let a = porneste("-demo"); setari(a); apasa(a, a.buttons["sterge-tot"].firstMatch)
        let b = a.buttons["Șterge tot"]; apare(b, 5); XCTAssertFalse(b.isEnabled)
        let t = a.switches["Am înțeles că nu se mai pot recupera"]; la(a, t); t.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        let activ = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: b)
        XCTAssertEqual(XCTWaiter.wait(for: [activ], timeout: 5), .completed); captura("StergeCont"); b.tap()
        apare(a.textFields["nume"], 5)
    }

    func testSalariu() {
        let a = pornire("Test PFA"); a.buttons["Începe"].tap(); adauga(a, "Încasare")
        scrie(a, "Suma, lei", "10000"); scrie(a, "document", "F1"); scrie(a, "explicatie", "Client Test"); a.buttons["salveaza"].tap()
        fila(a, "Taxe"); apare(el(a, "3.330,00 lei"), 5)
        XCTAssertTrue(el(a, "Ai avut și salariu în 2026?").exists); apasa(a, a.buttons["Scrie salariul"].firstMatch)
        apasa(a, a.buttons["Calculează din salariul pe lună"].firstMatch); scrie(a, "Salariu pe lună, lei", "5000")
        captura("Situatie-salariu"); a.buttons["Salvează"].firstMatch.tap()
        let t = el(a, "1.900,00 lei"); if !t.waitForExistence(timeout: 5) { a.swipeDown() }
        apare(t, 5); captura("Taxe-cu-salariu")
    }

    func testGhidTermene() {
        let a = porneste("-demo"); apasa(a, a.buttons["toate-termenele"].firstMatch); apare(a.navigationBars["Termene"], 5)
        apasa(a, buton(a, "D301")); apare(a.navigationBars["D301"], 5)
        // Întâi suma și termenul, apoi căsuțele formularului, care se deschid și se copiază.
        apare(el(a, "65,52 lei"), 5); XCTAssertTrue(el(a, "până pe 25 ianuarie").exists); captura("Termen")
        apasa(a, buton(a, "Secțiunea 4 și 4.1")); let baza = a.buttons["copiaza-Bază de impozitare"].firstMatch; apasa(a, baza); apare(el(a, "Copiat"), 5); XCTAssertTrue(baza.label.contains("312"), baza.label); captura("D301-formular")
        // Din rândul facturii se ajunge direct la plata ei.
        apasa(a, a.buttons["corecteaza-plata"].firstMatch); apare(a.navigationBars["Modifică plata"], 5); a.navigationBars["Modifică plata"].buttons["Renunță"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Modifică plata"].waitForNonExistence(timeout: 5)); apare(a.navigationBars["D301"], 5)
        // Pașii se bifează pe rând și rămân bifați.
        func pas(_ t: String, _ m: String = "") -> XCUIElement { let p = a.buttons["pas-0"].firstMatch; _ = p.waitForExistence(timeout: 3); la(a, p); apare(el(a, t), 5, m); return p }
        pas("0 din 4").tap(); apare(el(a, "1 din 4"), 5)
        // Lista cu IBAN-uri e o pagină obișnuită, deci are rândul ei și pe telefon.
        let iban = a.descendants(matching: .any)["coduri-iban"].firstMatch; vad(a, iban); XCTAssertTrue(iban.label.contains("Coduri IBAN"), iban.label)
        let trimite = a.descendants(matching: .any)["trimite-email"].firstMatch; _ = trimite.waitForExistence(timeout: 3); la(a, trimite); apare(trimite, 5); captura("D301-pasi")
        apasa(a, a.buttons["cod"].firstMatch); let f700 = el(a, "Descarcă formularul 700"); _ = f700.waitForExistence(timeout: 3); la(a, f700); apare(f700, 5); XCTAssertTrue(el(a, "Nu aștepta codul").exists); captura("D301-cod-special"); XCTAssertFalse(a.buttons["tva"].exists)
        a.navigationBars.buttons.firstMatch.tap(); apasa(a, buton(a, "D301")); _ = pas("1 din 4", "bifa pasului s-a pierdut"); a.navigationBars.buttons.firstMatch.tap()
        apasa(a, buton(a, "D390")); apare(a.navigationBars["D390"], 5); apare(el(a, "Nu plătești nimic"), 5); apasa(a, buton(a, "Abonament software")); let b390 = a.buttons["copiaza-Bază de impozitare"].firstMatch; _ = b390.waitForExistence(timeout: 3); la(a, b390); apare(b390, 5); XCTAssertTrue(b390.label.contains("312"), b390.label); captura("D390"); a.navigationBars.buttons.firstMatch.tap()
        apasa(a, buton(a, "Inventar")); let c = a.buttons["Completează și fă PDF-ul"].firstMatch; apasa(a, c)
        scrie(a, "Bancă, lei", "1234,56"); apare(el(a, "Nu se potrivește cu registrul"), 5); captura("Inventar")
        a.buttons["Salvează și fă PDF-ul"].firstMatch.tap(); let t = buton(a, "Trimite sau printează"); for _ in 0..<6 where !t.waitForExistence(timeout: 3) { a.swipeUp() }; XCTAssertTrue(t.exists)
        a.navigationBars.buttons.firstMatch.tap(); let g = a.buttons["Am făcut tot"]; apare(g, 5); g.tap(); apare(a.buttons["Nu e făcut încă"], 5)
        a.navigationBars.buttons.firstMatch.tap(); let f = buton(a, "Făcut"); la(a, f); apare(f, 5); captura("Termene-bifate")
    }

    func testExtras() {
        let a = porneste("-demo", "-extras-demo"); fila(a, "Registru")
        a.buttons["Acțiuni"].tap(); apare(a.buttons["Importă extrasul bancar"], 5); a.buttons["Importă extrasul bancar"].tap()
        let i = a.buttons["importa-extras"]; apare(i, 5); XCTAssertEqual(i.label, "Importă 2 mișcări"); XCTAssertTrue(el(a, "1, au nevoie de tine").exists); captura("Extras")
        buton(a, "Atelier Lemn SRL, ").tap(); let g = a.buttons["Gata"]; apare(g, 5); a.buttons["categorie-materiale"].firstMatch.tap(); captura("ExtrasAlege"); g.tap()
        apare(a.buttons.matching(NSPredicate(format: "identifier == 'importa-extras' AND label == 'Importă 3 mișcări'")).firstMatch, 5); i.tap()
        let r = buton(a, "Atelier Lemn SRL"); XCTAssertTrue(a.buttons["importa-extras"].waitForNonExistence(timeout: 10)); let oran = buton(a, "Orange Romania"); _ = oran.waitForExistence(timeout: 3); la(a, oran); apare(oran, 5); la(a, r); apare(r, 5); XCTAssertTrue(r.label.contains("materiale și marfă"), r.label); XCTAssertTrue(r.label.contains("Lipsește factura"), r.label); captura("Registru-dupa-extras")
        // Plata fără factură: din foaia ei se pune documentul, iar în Facturi apare la Plăți fără factură.
        r.tap(); apare(a.buttons["Fotografiază"].firstMatch, 5); XCTAssertTrue(a.buttons["Alege un fișier"].exists); captura("Operatiune-fara-factura"); a.buttons["Închide"].firstMatch.tap()
        fila(a, "Facturi"); let p = a.buttons["Plăți"].firstMatch; apare(p, 15); p.tap(); apare(el(a, "Plăți fără factură"), 15); apare(buton(a, "Atelier Lemn SRL"), 5); captura("FacturiPlati-extras")
        fila(a, "Acasă"); let d = a.buttons["defacut-cheltuieli"].firstMatch; apare(d, 5); XCTAssertTrue(d.label.contains("Plăți fără factură: 2"), d.label)
    }

    /// Extrasul găsește singur factura plătită: în registru intră cu numărul ei, iar din „de încasat” dispare.
    func testExtrasCuFactura() {
        let a = porneste("-demo", "-oblio-auto", "-extras-demo"); apare(a.buttons["dator-53"].firstMatch, 60); fila(a, "Registru")
        a.buttons["Acțiuni"].tap(); apare(a.buttons["Importă extrasul bancar"], 5); a.buttons["Importă extrasul bancar"].tap()
        let i = a.buttons["importa-extras"]; apare(i, 10); XCTAssertEqual(i.label, "Importă 3 mișcări")
        let f = el(a, "Plătește factura MD 0053"); la(a, f); XCTAssertTrue(f.exists); captura("Extras-cu-factura"); i.tap()
        apare(buton(a, "MD 0053"), 15); XCTAssertTrue(i.waitForNonExistence(timeout: 5))
        fila(a, "Acasă"); apare(el(a, "Toate facturile sunt plătite."), 5); XCTAssertFalse(a.buttons["dator-53"].exists)
    }

    /// Ce scriai înainte de blocare trebuie să fie tot acolo după deblocare.
    func testBlocareaNuPierdeDate() {
        let a = porneste("-demo", "-blocat")
        let d = a.buttons["Deblochează"]; apare(d, 60); apare(el(a, "Nu s-a deblocat. Încearcă din nou."), 5)
        XCTAssertFalse(el(a, "Urmează").exists); captura("Blocat"); d.tap(); adauga(a, "Încasare")
        let s = a.textFields["Suma, lei"]; apare(s, 5); s.prinde(); s.typeText("777")
        XCUIDevice.shared.press(.home); sleep(2); a.activate()
        apare(s, 10); XCTAssertEqual(s.value as? String, "777")
        XCTAssertTrue(d.waitForNonExistence(timeout: 5))
    }

    func testAnuntOblio() {
        let a = porneste("-demo", "-oblio-auto")
        let b = a.buttons["anunt-oblio"]; apare(b, 60); captura("Main-oblio"); b.tap()
        apare(a.buttons["importa"], 5); XCTAssertEqual(a.buttons["importa"].label, "Importă 2 încasări"); a.buttons["importa"].tap()
        XCTAssertTrue(b.waitForNonExistence(timeout: 5))
    }

    /// Cine nu a plătit, încasare trecută o singură dată în ambele locuri și factură nouă al cărei răspuns se pierde.
    func testFacturi() {
        let a = porneste("-demo", "-oblio-auto")
        let b = a.buttons["dator-53"].firstMatch; apare(b, 60); XCTAssertTrue(b.label.contains("3.000,00"), b.label); XCTAssertTrue(b.label.contains("Întârzie 3 zile"), b.label); XCTAssertTrue(el(a, "De încasat").exists)
        fila(a, "Facturi"); let r = a.buttons["factura-53"].firstMatch; apare(r, 15); XCTAssertTrue(r.label.contains("Întârzie 3 zile"), r.label); XCTAssertTrue(r.label.contains("Netrimisă în SPV"), r.label); captura("Facturi-oblio"); r.tap()
        apare(a.navigationBars["Factura MD 0053"], 5); captura("Factura-oblio"); a.buttons["Trece încasarea"].firstMatch.tap(); let t = a.buttons["trece"]; apare(t, 5); captura("Incaseaza-oblio"); t.tap()
        apare(el(a, "Plătită"), 15); captura("Factura-oblio-platita"); a.navigationBars.buttons.firstMatch.tap(); apare(el(a, "Toate facturile din Oblio sunt plătite"), 10)
        adauga(a, "Factură nouă"); let c = a.buttons["client-Studio Nord SRL"]; apare(c, 10); c.tap()
        scrie(a, "pentru-ce", "pica"); scrie(a, "Suma, lei", "1500,50"); captura("FacturaNoua-oblio")
        apasa(a, a.buttons["emite"]); let da = a.alerts.buttons["Emite"]; apare(da, 5); da.tap()
        apare(a.alerts.buttons["OK"], 10); a.alerts.buttons["OK"].tap(); let v = a.buttons["Verifică factura"]; apare(v, 5); captura("FacturaNoua-verifica"); v.tap()
        apare(a.alerts.staticTexts["Factura MD 0055 e emisă și trimisă în SPV."], 10); a.alerts.buttons["Gata"].tap()
        let n = buton(a, "MD 0055"); apare(n, 15); XCTAssertTrue(n.label.contains("1.500,50"), n.label); captura("Facturi-dupa-emitere")
        fila(a, "Registru"); apare(buton(a, "MD 0053"), 5)
    }

    /// Aceleași ecrane pe modul întunecat, cum le vede cine îl folosește pe telefon.
    func testIntunecat() {
        let a = porneste("-demo", "-oblio-auto", "-intunecat")
        apare(a.buttons["anunt-oblio"], 60); captura("AcasaIntunecat"); a.swipeUp(); captura("AcasaIntunecat-jos"); a.swipeDown(); a.swipeDown()
        // Nicio fereastră de sistem nu are voie să apară la deschidere.
        XCTAssertFalse(XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch.waitForExistence(timeout: 3))
        fila(a, "Registru"); apare(buton(a, "Petrol Vest SRL"), 5); captura("RegistruIntunecat")
        XCTAssertLessThan(luminozitate(a.navigationBars["Registru"]), 60, "nu e pe modul întunecat")
        buton(a, "Petrol Vest SRL").tap(); apare(el(a, "Se scade"), 5); captura("OperatiuneIntunecat"); a.buttons["Închide"].firstMatch.tap()
        fila(a, "Facturi"); apare(a.buttons["factura-53"].firstMatch, 15); captura("FacturiIntunecat"); fila(a, "Taxe"); apare(el(a, "44.670,00 lei"), 5); captura("TaxeIntunecat")
        fila(a, "Adaugă"); apare(el(a, "Fotografiază un bon")); captura("PlusIntunecat"); a.buttons["ce-Plată"].firstMatch.tap(); apare(a.textFields["Suma, lei"], 5); captura("AdaugaIntunecat"); a.buttons["Renunță"].firstMatch.tap()
        fila(a, "Acasă"); setari(a); captura("SetariIntunecat")
        let v = a.staticTexts["versiune"]; for _ in 0..<6 where !v.exists { a.swipeUp() }
        XCTAssertTrue(v.label.contains("build"))
    }

    /// Ce trebuie să se poată face pe orice ecran fără abonament: copia, ieșirea și ștergerea, plus condițiile și legăturile cerute de Apple.
    private func ecranDeAbonament(_ a: XCUIApplication, linie: UInt = #line) {
        apare(a.staticTexts["pentru-cine"].firstMatch, 30, "pentru cine e", linie: linie); XCTAssertTrue(a.staticTexts["pentru-cine"].label.contains("Nu pentru SRL"), line: linie); XCTAssertFalse(a.tabBars.buttons["Acasă"].exists, line: linie)
        // Prețurile vin doar din App Store. Fără el, ecranul spune asta și se poate încerca din nou.
        XCTAssertTrue(a.buttons["cumpara"].waitForExistence(timeout: 60) || a.buttons["Încearcă din nou"].exists, "nici ofertă, nici mesaj", line: linie)
        for n in ["Restaurează abonamentul", "Ieși din cont", "Șterge contul"] { vad(a, a.buttons[n].firstMatch, linie: linie) }
        for n in ["Exportă o copie a datelor", "Termeni", "Confidențialitate", "Licența Apple"] { XCTAssertTrue(el(a, n).exists, n, line: linie) }
    }
    /// Șterge contul de unde e omul și cere să ajungă la intrare.
    private func stergeContul(_ a: XCUIApplication, _ buton: String = "Șterge contul", linie: UInt = #line) {
        apasa(a, a.buttons[buton].firstMatch, linie: linie); let t = a.switches["Am înțeles că nu se mai pot recupera"].firstMatch; apare(t, 10, "ștergerea", linie: linie); la(a, t)
        t.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); a.buttons["Șterge tot"].firstMatch.tap(); apare(a.textFields["Emailul tău"], 60, "intrarea", linie: linie)
    }
    func testEcranAbonament() {
        var a = porneste("-nou"); apare(el(a, "Un singur abonament, cu tot inclus."), 60); captura("Abonament-nou"); ecranDeAbonament(a); captura("Abonament-nou-jos"); stergeContul(a); captura("Intrare-dupa-stergere")
        a = porneste("-inchis"); apare(el(a, "Contul este închis"), 60); XCTAssertTrue(el(a, "Datele tale sunt toate aici.").exists); captura("ContInchis"); ecranDeAbonament(a); captura("ContInchis-jos")
        apasa(a, a.buttons["Ieși din cont"].firstMatch); apare(a.textFields["Emailul tău"], 30)
    }

    /// Fără cont: aplicația se vede cu date inventate, iar la ieșire nu rămâne nimic din ele.
    func testDateDeExemplu() {
        let a = porneste("-server", "http://localhost:9", "-curat"); apasa(a, a.buttons["Vezi cu date de exemplu"].firstMatch); let b = el(a, "Date de exemplu. Nimic nu se salvează."); apare(b, 10); apare(el(a, "îți rămân după taxe"), 10); captura("Exemplu-acasa")
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "123,45"); scrie(a, "document", "F9"); scrie(a, "explicatie", "Client Test"); a.buttons["salveaza"].tap(); fila(a, "Registru"); seVede(a, buton(a, "Client Test")); XCTAssertTrue(b.exists)
        fila(a, "Facturi"); apare(el(a, "Fă facturile direct de aici"), 15); captura("Exemplu-facturi"); setari(a); XCTAssertFalse(a.buttons["Abonament"].exists); XCTAssertFalse(a.buttons["sterge-tot"].exists); a.buttons["Închide"].firstMatch.tap()
        a.buttons["iesi-exemplu"].firstMatch.tap(); apare(a.textFields["Emailul tău"], 10); XCTAssertFalse(a.tabBars.buttons["Acasă"].exists)
        apasa(a, a.buttons["Vezi cu date de exemplu"].firstMatch); fila(a, "Registru"); apare(el(a, "Studio Nord SRL"), 10); XCTAssertFalse(buton(a, "Client Test").exists, "s-a păstrat ceva din exemplu")
    }

    /// Ajutorul, contactul și paginile legale se găsesc în setări, lângă ce nu suntem.
    func testAjutorSiContact() {
        let a = porneste("-demo"); setari(a)
        for n in ["Ajutor", "Scrie-ne", "Confidențialitate", "Termeni"] { vad(a, a.descendants(matching: .any)[n].firstMatch) }; captura("Setari-ajutor")
        let v = a.staticTexts["versiune"].firstMatch; for _ in 0..<6 where !v.exists { a.swipeUp() }; XCTAssertTrue(v.label.contains("nici aprobat de ANAF"), v.label); XCTAssertFalse(el(a, "Deschide în browser").exists)
    }

    /// Aplicația de iPhone se poate instala și pe iPad. Proba merge pe amândouă: intrarea, exemplul, foaia de adăugare, documentul trimis și abonamentul.
    func testPeIPad() {
        var a = porneste("-server", "http://localhost:9", "-curat"); let e = a.textFields["Emailul tău"]; apare(e, 60); e.prinde(); e.typeText("ana@exemplu.ro"); XCTAssertTrue(a.buttons["Continuă cu emailul"].firstMatch.isEnabled); captura("iPad-intrare")
        a = porneste("-demo"); apare(el(a, "Urmează"), 60); captura("iPad-acasa"); fila(a, "Adaugă"); apare(el(a, "Fotografiază un bon")); captura("iPad-adauga"); a.buttons["ce-Plată"].firstMatch.tap(); apare(a.textFields["Suma, lei"], 10); captura("iPad-plata"); a.buttons["Renunță"].firstMatch.tap()
        for f in ["Registru", "Facturi", "Taxe"] { fila(a, f); sleep(1); captura("iPad-\(f.lowercased())") }
        fila(a, "Registru"); a.buttons["Acțiuni"].tap(); let x = buton(a, "Exportă registrul"); if x.waitForExistence(timeout: 5) { captura("iPad-actiuni") }
        a = porneste("-inchis"); apare(el(a, "Contul este închis"), 60); ecranDeAbonament(a); captura("iPad-abonament")
    }

    /// Pozele pentru App Store, doar cu date inventate. Numele lor le citește AppStore/capturi.py.
    func testMagazin() {
        var a = porneste("-demo"); apare(el(a, "Urmează"), 60); sleep(1); captura("magazin-1-acasa")
        fila(a, "Registru"); apare(buton(a, "+6.500,00"), 5); sleep(1); captura("magazin-2-registru"); buton(a, "Petrol Vest SRL").tap(); apare(el(a, "Se scade"), 5); sleep(1); captura("magazin-6-cheltuiala"); a.buttons["Închide"].firstMatch.tap()
        fila(a, "Taxe"); apare(el(a, "44.670,00 lei"), 5); sleep(1); captura("magazin-4-taxe"); apasa(a, a.buttons["Termene"].firstMatch); apare(a.navigationBars["Termene"], 5); sleep(1); captura("magazin-5-termene")
        a = porneste("-demo", "-factura-pdf"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40); sleep(1); captura("magazin-3-bon")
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
        let a = porneste("-demo"); setari(a); a.buttons["Activitatea"].firstMatch.tap(); apare(a.navigationBars["Activitatea"], 5)
        scrie(a, "Pierdere, lei", "5000"); apasa(a, a.buttons["Adaugă pierderea"].firstMatch)
        apare(el(a, "Pierdere din 2025"), 5); captura("Activitate-pierdere"); a.buttons["Salvează"].firstMatch.tap()
        apare(a.navigationBars["Setări"], 5); a.buttons["Închide"].firstMatch.tap(); fila(a, "Taxe"); apare(el(a, "44.170,00 lei"), 5)
    }

    func testDeFacutSiCumFac() {
        let a = porneste("-demo", "-oblio-auto")
        // Factura 53 din datele fictive e emisă vineri 18 decembrie și netrimisă: termenul e luni 28.
        let f = a.buttons["defacut-efactura"].firstMatch; apare(f, 60); XCTAssertTrue(f.label.contains("28 decembrie"), f.label)
        XCTAssertTrue(a.buttons["defacut-lunar"].exists); apasa(a, f); apare(a.navigationBars["Factura MD 0053"], 5); XCTAssertTrue(buton(a, "Trimite în SPV").waitForExistence(timeout: 5)); a.navigationBars.buttons.firstMatch.tap()
        // Aceeași factură stă și la termene.
        apasa(a, a.buttons["toate-termenele"].firstMatch); apare(buton(a, "MD 0053 în e-Factura"), 5); let c = a.buttons["cum-fac"].firstMatch; apasa(a, c)
        apare(el(a, "Abia am început"), 5); captura("CumFac")
        let s = a.searchFields.firstMatch; s.prinde(); s.typeText("casă de marcat")
        apare(el(a, "Abia am început"), 5); XCTAssertFalse(el(a, "Emit o factură").exists); buton(a, "Abia am început").tap(); apare(el(a, "În primele zile"), 5); captura("Subiect")
    }

    /// Subiectele cu formulare ANAF au butonul de trimis pe calculator; celelalte nu.
    func testCumFacCuFormulare() {
        let a = porneste("-demo"); apasa(a, a.buttons["toate-termenele"].firstMatch); apasa(a, a.buttons["cum-fac"].firstMatch)
        apasa(a, buton(a, "Cumpăr din străinătate")); apare(el(a, "Ai cumpărat deja? Depui D301 și fără el."), 5); vad(a, a.descendants(matching: .any)["trimite-email"].firstMatch); captura("Subiect-strain"); a.navigationBars.buttons.firstMatch.tap()
        apasa(a, buton(a, "Mă apropii de plafonul de TVA")); vad(a, a.descendants(matching: .any)["trimite-email"].firstMatch); a.navigationBars.buttons.firstMatch.tap()
        apasa(a, buton(a, "Am greșit ceva")); apare(el(a, "Imediat ce observi"), 5); XCTAssertFalse(a.descendants(matching: .any)["trimite-email"].exists)
    }

    /// Închiderea lunii: se vede ce lipsește, iar după ea luna nu se mai schimbă.
    func testInchideLuna() {
        let a = porneste("-demo"); apasa(a, a.buttons["defacut-lunar"].firstMatch); apare(el(a, "Ianuarie 2026"), 5); XCTAssertTrue(a.tabBars.buttons["Registru"].isSelected)
        a.buttons["Acțiuni"].tap(); apare(a.buttons["Închide luna"], 5); a.buttons["Închide luna"].tap(); apare(el(a, "Închizi luna ianuarie 2026?"), 5); XCTAssertTrue(el(a, "2 plăți nu au document").exists); XCTAssertTrue(el(a, "Nu ai adus extrasul bancar").exists); captura("InchideLuna")
        a.buttons["Mai aștept"].firstMatch.tap(); apare(el(a, "lună deschisă"), 5); a.buttons["Acțiuni"].tap(); apare(a.buttons["Închide luna"], 5); a.buttons["Închide luna"].tap(); apare(a.buttons["Mai aștept"].firstMatch, 5)
        a.buttons.matching(identifier: "Închide luna").allElementsBoundByIndex.last { $0.isHittable }?.tap(); apare(el(a, "lună închisă"), 5)
        buton(a, "Chirie birou").tap(); apare(el(a, "Se scade"), 5); XCTAssertTrue(a.buttons["Stornează"].firstMatch.exists); XCTAssertFalse(a.buttons["Modifică"].exists); inchideFisa(a)
        // Închisă prea devreme, se deschide din nou de unde s-a închis.
        a.buttons["Acțiuni"].tap(); let d = a.buttons["Deschide luna din nou"].firstMatch; apare(d, 5); XCTAssertFalse(a.buttons["Închide luna"].exists); d.tap(); let q = a.alerts["Deschizi luna ianuarie 2026 din nou?"]; apare(q, 5); captura("DeschideLuna"); q.buttons["Deschide luna"].firstMatch.tap(); apare(el(a, "lună deschisă"), 5)
    }

    // MARK: Sfârșitul de an

    private func cate(_ a: XCUIApplication, _ t: String) -> Int { a.buttons.matching(NSPredicate(format: "label CONTAINS %@", t)).count }
    /// Pe 1 ianuarie registrul e gol: spune unde sunt operațiunile, iar luna de acum nu se poate închide.
    func testRegistrulPeUnuIanuarie() {
        let a = porneste("-demo", "-anul-nou"); fila(a, "Registru"); apare(el(a, "Ultimele operațiuni sunt în decembrie 2026."), 5); captura("Registru-an-nou")
        a.buttons["Acțiuni"].tap(); apare(a.buttons["Verifică registrul"].firstMatch, 5); XCTAssertFalse(a.buttons["Închide luna"].exists, "luna de acum se poate închide"); a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.7)).tap()
        let v = a.buttons["Vezi decembrie 2026"].firstMatch; apare(v, 5); v.tap(); apare(el(a, "Decembrie 2026"), 5); apare(buton(a, "Studio Nord SRL"), 5); a.buttons["Acțiuni"].tap(); apare(a.buttons["Închide luna"].firstMatch, 5); a.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.7)).tap()
        // Cu filtru, luna nu e goală, doar nu are plăți.
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "100"); scrie(a, "document", "F9"); scrie(a, "explicatie", "Client Test"); a.buttons["salveaza"].tap(); apare(buton(a, "Client Test"), 10)
        a.buttons["Plăți"].firstMatch.tap(); apare(el(a, "Nicio plată în această lună"), 5); captura("Registru-filtru-gol"); a.buttons["Vezi toate"].firstMatch.tap(); apare(buton(a, "Client Test"), 5)
    }
    /// „Sunt două plăți” ține și după ce luna se deschide din nou, și după ce aplicația se redeschide.
    func testDouaPlatiRaman() {
        let a = porneste("-demo", "-doua-plati"), b = a.buttons["defacut-verificare"].firstMatch; apasa(a, b); apare(el(a, "Pusă de două ori"), 30); apasa(a, a.buttons["Sunt două plăți"].firstMatch); apare(el(a, "Nimic de corectat"), 10); a.navigationBars.buttons.firstMatch.tap()
        let m = a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'martie:'")).firstMatch; vad(a, m); m.tap(); apare(el(a, "Martie 2026"), 5); vad(a, buton(a, "Exemplu Parcare SRL")); XCTAssertEqual(cate(a, "Exemplu Parcare SRL"), 2); XCTAssertFalse(el(a, "Pare pusă de două ori").exists)
        a.buttons["Acțiuni"].tap(); let d = a.buttons["Deschide luna din nou"].firstMatch; apare(d, 5); d.tap(); let q = a.alerts.buttons["Deschide luna"].firstMatch; apare(q, 5); q.tap(); apare(el(a, "Luna martie 2026 e deschisă"), 5)
        XCUIDevice.shared.press(.home); sleep(2); a.activate(); XCTAssertFalse(a.alerts["Registrul e curat"].waitForExistence(timeout: 6), "a șters o plată confirmată"); vad(a, buton(a, "Exemplu Parcare SRL")); XCTAssertEqual(cate(a, "Exemplu Parcare SRL"), 2)
    }
    /// O plată modificată până ajunge la fel cu alta: se întreabă, nu se șterge singură mai târziu.
    func testModificataLaFel() {
        let a = porneste("-demo")
        for n in ["B9", "B10"] { adauga(a, "Plată"); scrie(a, "Suma, lei", "10"); scrie(a, "document", n); scrie(a, "explicatie", "Exemplu Parcare SRL\n"); a.buttons["salveaza"].tap(); apare(a.navigationBars["Registru"], 10); apare(buton(a, n + ","), 5) }
        let r = buton(a, "B10,"); apasa(a, r); apasa(a, a.buttons["Modifică"].firstMatch); apare(a.navigationBars["Modifică plata"], 5); let t = a.textFields["document"]; t.prinde(); t.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 3) + "B9"); a.buttons["salveaza"].tap()
        let q = a.alerts["O ai deja în registru"]; apare(q, 5); XCTAssertTrue(el(a, "rămân două la fel").exists); XCTAssertFalse(el(a, "Nu o mai adaug").exists); captura("Modifica-la-fel"); q.buttons["Sunt două plăți"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Modifică plata"].waitForNonExistence(timeout: 5)); inchideFisa(a)
        XCUIDevice.shared.press(.home); sleep(2); a.activate(); XCTAssertFalse(a.alerts["Registrul e curat"].waitForExistence(timeout: 6)); XCTAssertEqual(cate(a, "Exemplu Parcare SRL"), 2)
    }
    /// Plata adusă din extras își primește factura fotografiată; nu se pune a doua oară.
    func testFacturaLaPlataDinExtras() {
        let a = porneste("-demo", "-anul-nou", "-factura-achitata", "-banca"); adauga(a, "Plată"); apare(el(a, "Document atașat"), 40); a.buttons["salveaza"].firstMatch.tap(); let q = a.alerts["E plata din extras?"]; apare(q, 5); XCTAssertTrue(q.buttons["E altă plată"].exists); captura("Plata-din-extras"); q.buttons["Pune factura la ea"].firstMatch.tap()
        apare(el(a, "prin bancă, 1 ianuarie 2027"), 10); XCTAssertTrue(el(a, "FF-431000").exists); apare(a.buttons["Vezi documentul"].firstMatch, 5); XCTAssertFalse(el(a, "Lipsește factura").exists); captura("Plata-din-extras-cu-factura"); inchideFisa(a); seVede(a, buton(a, "FF-431000")); XCTAssertEqual(cate(a, "19,74"), 1)
    }
    /// Plățile vechi fără factură se văd în lista la care duce rândul de pe Acasă, iar „E bine așa” le scoate și de acolo.
    func testPlatiVechiFaraFactura() {
        let a = porneste("-demo", "-anul-nou", "-banca-veche"), d = a.buttons["defacut-cheltuieli"].firstMatch; vad(a, d); XCTAssertTrue(d.label.contains("Plăți fără factură: 3"), d.label); apasa(a, d); apare(el(a, "Plăți fără factură"), 15); for i in 1...3 { XCTAssertTrue(buton(a, "Exemplu Vechi \(i)").waitForExistence(timeout: 5)) }; captura("FacturiPlati-vechi")
        fila(a, "Registru"); a.buttons["Acțiuni"].tap(); let m = a.buttons["Verifică registrul"].firstMatch; apare(m, 5); m.tap(); apare(el(a, "Lipsește factura"), 30); apasa(a, a.buttons["E bine așa"].firstMatch); apare(el(a, "Nu te mai întreb"), 5); fila(a, "Acasă"); vad(a, d); XCTAssertTrue(d.label.contains("Plăți fără factură: 2"), d.label)
    }
    /// Importul făcut în ianuarie deschide registrul pe luna mișcărilor și spune ce a adus.
    func testExtrasDinAnulTrecut() {
        let a = porneste("-demo", "-anul-nou", "-extras-demo"); fila(a, "Registru"); a.buttons["Acțiuni"].tap(); let e = a.buttons["Importă extrasul bancar"]; apare(e, 5); e.tap(); let i = a.buttons["importa-extras"]; apare(i, 10); i.tap()
        apare(el(a, "Am adăugat"), 10); captura("Registru-dupa-extras-ianuarie"); XCTAssertTrue(el(a, "Decembrie 2026").exists); vad(a, buton(a, "Orange Romania"))
    }
    /// De la normă la sistem real din 2027: anul 2026 rămâne la normă, iar plățile lui nu pomenesc de scădere.
    func testDeLaNormaLaReal() {
        let a = porneste("-demo", "-anul-nou", "-norma"); adauga(a, "Plată"); scrie(a, "Suma, lei", "300"); let s = a.descendants(matching: .any)["se-scad"].firstMatch; vad(a, s); XCTAssertTrue(s.label.contains("La normă, cheltuielile nu scad taxele"), s.label); captura("Adauga-la-norma"); a.buttons["Renunță"].firstMatch.tap(); let l = a.buttons["Renunță la ele"].firstMatch; apare(l, 5); l.tap(); XCTAssertTrue(l.waitForNonExistence(timeout: 5))
        setari(a); a.buttons["Activitatea"].firstMatch.tap(); apare(a.navigationBars["Activitatea"], 5); apasa(a, a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Impozitare'")).firstMatch); let r = a.buttons["Sistem real"].firstMatch; apare(r, 5); r.tap()
        vad(a, el(a, "Până în 2026 inclusiv rămâne normă de venit")); captura("Activitate-din-ce-an"); a.buttons["Salvează"].firstMatch.tap(); apare(a.navigationBars["Setări"], 5); a.buttons["Închide"].firstMatch.tap()
        fila(a, "Taxe"); let an = a.segmentedControls["Anul"].exists ? a.segmentedControls["Anul"] : a.segmentedControls.firstMatch; an.buttons["2026"].tap(); apare(el(a, "22.550,00 lei"), 5); captura("Taxe-2026-la-norma")
    }
    /// În ianuarie se face inventarul anului încheiat, iar din căutare se deschide declarația lui. Ce e scris și nesalvat nu se pierde fără întrebare.
    func testInventarulDupaAnulNou() {
        let a = porneste("-demo", "-anul-nou"); let f = a.buttons["defacut-inventar"].firstMatch; vad(a, f); XCTAssertTrue(f.label.contains("Fă inventarul pe 2026"), f.label); let i = buton(a, "Inventar pe 2026"); vad(a, i); XCTAssertTrue(i.label.contains("De făcut"), i.label); captura("Acasa-inventar"); apasa(a, i); apasa(a, a.buttons["Completează și fă PDF-ul"].firstMatch); apare(a.navigationBars["Inventar 2026"], 5)
        scrie(a, "Bancă, lei", "1234,56"); let r = a.navigationBars.buttons["Renunță"].firstMatch; apare(r, 5); r.tap(); apare(el(a, "Renunți la modificări?"), 5); captura("Inventar-renunti"); a.buttons["Renunță la ele"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Inventar 2026"].waitForNonExistence(timeout: 5)); a.navigationBars.buttons.firstMatch.tap()
        fila(a, "Taxe"); let an = a.segmentedControls["Anul"].exists ? a.segmentedControls["Anul"] : a.segmentedControls.firstMatch; an.buttons["2026"].tap(); vad(a, a.buttons["document-inventar-2026-12-31"].firstMatch); XCTAssertTrue(a.buttons["document-evidentaFiscala-2027-05-25"].firstMatch.exists); captura("Taxe-documente")
        fila(a, "Registru"); a.buttons["Caută"].firstMatch.tap(); let s = a.searchFields.firstMatch; apare(s); s.prinde(); s.typeText("declara"); apasa(a, buton(a, "Declarația unică pe 2026")); apare(a.navigationBars["Declarația unică"], 5); apare(el(a, "până pe 25 mai 2027"), 5); captura("Declaratie-anul-incheiat")
    }
    /// La IF se vede partea omului, nu banii tuturor: 60.000 lei din 120.000, fără 22.335 lei taxe.
    func testParteaTa() { let a = porneste("-demo", "-if"); apare(el(a, "Partea ta, 50%: 60.000,00 lei"), 60); XCTAssertTrue(el(a, "37.665,00 lei").exists); XCTAssertTrue(el(a, "22.335,00 lei").exists); captura("Main-IF") }
    /// Facturile din Oblio plătite, dar netrimise, se văd în lista la care duce rândul de pe Acasă.
    func testNetrimiseDinOblio() {
        let a = porneste("-demo", "-oblio-auto", "-oblio-netrimise"), d = a.buttons["defacut-efactura"].firstMatch; apare(d, 60); XCTAssertTrue(d.label.contains("Trimite 3 facturi în SPV"), d.label); apasa(a, d); for n in [51, 52, 53] { apare(a.buttons["netrimisa-\(n)"].firstMatch, 15) }; captura("Facturi-netrimise-oblio")
        a.buttons["netrimisa-51"].firstMatch.tap(); apare(buton(a, "Trimite în SPV"), 5); a.navigationBars.buttons.firstMatch.tap(); a.buttons["Toate"].firstMatch.tap(); apare(a.buttons["factura-53"].firstMatch, 5)
    }
    /// Fără internet nu se spune că totul e trimis.
    func testInchideLunaFaraInternet() {
        let a = porneste("-demo", "-oblio-auto", "-fara-internet"); apasa(a, a.buttons["defacut-lunar"].firstMatch); a.buttons["Acțiuni"].tap(); let i = a.buttons["Închide luna"]; apare(i, 5); i.tap(); apare(el(a, "Nu am putut verifica facturile. Încearcă cu internet."), 10); XCTAssertFalse(el(a, "Nicio factură netrimisă în SPV").exists); captura("InchideLuna-fara-internet")
    }
    /// D301 bifată nu mai cere nimic în Registru.
    func testD301Depusa() {
        let a = porneste("-demo"); apasa(a, a.buttons["toate-termenele"].firstMatch); apasa(a, buton(a, "D301")); apare(a.navigationBars["D301"], 5); a.buttons["Am făcut tot"].tap(); apare(a.buttons["Nu e făcut încă"], 5); a.navigationBars.buttons.firstMatch.tap(); apare(a.navigationBars["Termene"], 5); fila(a, "Registru"); let r = buton(a, "Abonament software"); apare(r, 5); XCTAssertTrue(r.label.contains("D301 depusă"), r.label); XCTAssertFalse(r.label.contains("până pe"), r.label)
    }
    /// Numărul ordinului de plată nu desface legătura: factura se marchează, iar în registru intră cu numărul ei.
    func testIncasareCuAltNumar() {
        let a = porneste("-demo", "-oblio-auto"); apare(a.buttons["dator-53"].firstMatch, 60); adauga(a, "Încasare"); scrie(a, "Suma, lei", "3000"); let p = a.buttons["factura-potrivita"].firstMatch; apasa(a, p); let t = a.textFields["document"]; XCTAssertEqual(t.value as? String, "MD 0053"); la(a, t); t.prinde(); t.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 7) + "OP 12")
        XCTAssertTrue(p.label.contains("iar în registru intră cu numărul ei"), p.label); captura("Incasare-alt-numar"); a.buttons["salveaza"].tap(); apare(buton(a, "MD 0053"), 15); fila(a, "Acasă"); apare(el(a, "Toate facturile sunt plătite."), 10); XCTAssertFalse(a.buttons["dator-53"].exists)
    }

    /// O plată uitată dintr-o lună închisă: se spune ce înseamnă, luna se deschide și operațiunea intră la data ei.
    func testSalveazaInLunaInchisa() {
        let a = porneste("-demo", "-luna-inchisa"); adauga(a, "Plată"); scrie(a, "Suma, lei", "12,50"); scrie(a, "document", "B9"); scrie(a, "explicatie", "Exemplu Papetarie\n"); a.buttons["salveaza"].tap(); let q = a.alerts["Plata e într-o lună închisă"]; apare(q, 5); XCTAssertTrue(el(a, "Luna decembrie 2026 e închisă.").exists); captura("Adauga-luna-inchisa")
        q.buttons["Renunță"].firstMatch.tap(); XCTAssertTrue(a.navigationBars["Plată nouă"].exists); a.buttons["salveaza"].tap(); apare(q, 5); q.buttons["Deschide luna și salvează"].firstMatch.tap(); apare(a.navigationBars["Registru"], 10); seVede(a, buton(a, "Exemplu Papetarie")); XCTAssertTrue(el(a, "lună deschisă").exists)
    }
    /// Încasarea unei facturi într-o lună închisă: întâi întrebarea, apoi registrul și factura, amândouă.
    func testIncasareaFacturiiInLunaInchisa() {
        let a = porneste("-demo", "-oblio-auto", "-luna-inchisa"), d = a.buttons["dator-53"].firstMatch; apare(d, 60); apasa(a, d); a.buttons["Trece încasarea"].firstMatch.tap(); let t = a.buttons["trece"]; apare(t, 5); t.tap(); let q = a.alerts["Încasarea e într-o lună închisă"]; apare(q, 5); captura("Incaseaza-luna-inchisa")
        q.buttons["Deschide luna și trece-o"].firstMatch.tap(); apare(el(a, "Plătită"), 15); a.navigationBars.buttons.firstMatch.tap(); fila(a, "Registru"); vad(a, buton(a, "MD 0053")); XCTAssertTrue(el(a, "lună deschisă").exists)
    }
    /// Banii facturii au venit deja prin extras: încasarea de acolo îi ia numărul și rămâne una singură.
    func testFacturaCuIncasareaDinExtras() {
        let a = porneste("-demo", "-oblio-auto", "-incasare-banca"), d = a.buttons["dator-53"].firstMatch; apare(d, 60); apasa(a, d); a.buttons["Trece încasarea"].firstMatch.tap(); let t = a.buttons["trece"]; apare(t, 5); t.tap(); let q = a.alerts["E încasarea din extras?"]; apare(q, 5); XCTAssertTrue(q.buttons["E altă încasare"].exists); captura("Incaseaza-din-extras")
        q.buttons["E încasarea din 21 decembrie 2026"].firstMatch.tap(); apare(el(a, "Plătită"), 15); a.navigationBars.buttons.firstMatch.tap(); fila(a, "Registru"); let r = buton(a, "MD 0053"); vad(a, r); XCTAssertTrue(r.label.contains("ATELIER BRAD"), r.label); XCTAssertEqual(cate(a, "3.000,00"), 1)
    }
    /// Încasarea scrisă de mână, deja adusă din extras: primește numărul facturii, nu se pune încă una.
    func testIncasareaDinExtrasScrisaDeMana() {
        let a = porneste("-demo", "-incasare-banca"); adauga(a, "Încasare"); scrie(a, "Suma, lei", "3000"); scrie(a, "document", "F 12"); scrie(a, "explicatie", "Atelier Brad SRL\n"); a.buttons["salveaza"].tap(); let q = a.alerts["E încasarea din extras?"]; apare(q, 5); captura("Incasare-din-extras"); q.buttons["Pune factura la ea"].firstMatch.tap()
        apare(el(a, "prin bancă, 21 decembrie 2026"), 10); XCTAssertTrue(el(a, "F 12").exists); inchideFisa(a); XCTAssertEqual(cate(a, "3.000,00"), 1)
    }
    /// Ziua din bancă e cea bună: la factura ei se propune doar să fie pusă la plată, nu să mute plata pe altă zi.
    func testPlataDinBancaNuSeMuta() {
        let a = porneste("-demo", "-anul-nou", "-factura-achitata", "-banca-cu-numar"); adauga(a, "Plată"); apare(el(a, "Document atașat"), 40); a.buttons["salveaza"].firstMatch.tap(); let q = a.alerts["E aceeași factură?"]; apare(q, 5); XCTAssertFalse(q.buttons["Mut-o pe 1 ianuarie 2027"].exists); XCTAssertTrue(q.buttons["E altă plată"].exists); captura("Dublura-din-banca"); q.buttons["Pune factura la ea"].firstMatch.tap()
        apare(el(a, "prin bancă, 28 decembrie 2026"), 10); apare(a.buttons["Vezi documentul"].firstMatch, 5); inchideFisa(a); XCTAssertEqual(cate(a, "FF-431000"), 1)
    }
    /// A doua rată a unei facturi, venită deja prin extras: după „E altă plată” se întreabă și de ea, ca să nu se socotească de două ori.
    func testAltaRataDinExtras() {
        let a = porneste("-demo", "-rata-in-extras"); adauga(a, "Plată"); scrie(a, "Suma, lei", "123,45"); scrie(a, "document", "FF-77"); scrie(a, "explicatie", "Exemplu Rate SRL\n"); a.buttons["salveaza"].tap(); let q = a.alerts["E aceeași factură?"]; apare(q, 5); q.buttons["E altă plată"].firstMatch.tap()
        let e = a.alerts["E plata din extras?"]; apare(e, 5); captura("Alta-rata-din-extras"); e.buttons["Pune factura la ea"].firstMatch.tap(); apare(el(a, "prin bancă, 21 decembrie 2026"), 10); inchideFisa(a); seVede(a, buton(a, "FF-77")); XCTAssertEqual(cate(a, "123,45"), 1); fila(a, "Acasă"); XCTAssertFalse(a.buttons["defacut-verificare"].waitForExistence(timeout: 3))
    }
    /// „Renunță” întreabă și când e scris doar numărul sau e schimbată doar categoria; un formular neatins se închide pe loc.
    func testRenuntaIntreaba() {
        let a = porneste("-demo"); adauga(a, "Încasare"); scrie(a, "document", "F9"); func renunta() { a.buttons["Renunță"].firstMatch.tap(); let l = a.buttons["Renunță la ele"].firstMatch; apare(l, 5, "a renunțat fără întrebare"); captura("Adauga-renunti"); l.tap(); XCTAssertTrue(l.waitForNonExistence(timeout: 5)) }
        renunta(); fila(a, "Registru"); let r = buton(a, "Telefon"); apasa(a, r); apasa(a, a.buttons["Modifică"].firstMatch); let n = a.navigationBars["Modifică plata"]; apare(n, 5); n.buttons["Renunță"].firstMatch.tap(); XCTAssertTrue(n.waitForNonExistence(timeout: 5), "întreabă deși nu s-a schimbat nimic")
        apasa(a, a.buttons["Modifică"].firstMatch); apare(n, 5); apasa(a, a.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Categorie'")).firstMatch); let c = a.buttons["Echipament"].firstMatch; apare(c, 5); c.tap(); renunta(); XCTAssertTrue(n.waitForNonExistence(timeout: 5))
    }
    /// Un bon din România pus în locul facturii din Irlanda nu rămâne cu furnizor din UE și nu cere D301.
    func testSchimbaDocumentul() {
        let a = porneste("-demo", "-factura-pdf", "-al-doilea-document"); adauga(a, "Plată"); apare(a.staticTexts["curs"], 40); for _ in 0..<3 where !a.buttons["Schimbă"].firstMatch.isHittable { a.swipeDown(velocity: .slow) }; a.buttons["Schimbă"].firstMatch.tap(); let d = a.buttons["Alege un document (PDF)"].firstMatch; apare(d, 5); d.tap()
        XCTAssertTrue(a.staticTexts["curs"].waitForNonExistence(timeout: 40)); let s = a.textFields["Suma, lei"].firstMatch; for _ in 0..<40 where s.value as? String != "150,00" { usleep(300_000) }; XCTAssertEqual(s.value as? String, "150,00"); captura("Adauga-alt-document")
        XCTAssertFalse(a.textFields["TVA pe factură, EUR"].exists); vad(a, el(a, "Furnizor din")); XCTAssertFalse(a.descendants(matching: .any)["data-facturii"].firstMatch.exists); XCTAssertTrue(el(a, "România").exists)
    }
    /// Fără internet, plățile fără factură se văd: lista lor e pe telefon.
    func testPlatiFaraFacturaFaraInternet() {
        let a = porneste("-demo", "-anul-nou", "-banca-veche", "-fara-internet"), d = a.buttons["defacut-cheltuieli"].firstMatch; vad(a, d); apasa(a, d); apare(el(a, "Facturile nu au venit"), 15); for i in 1...3 { vad(a, buton(a, "Exemplu Vechi \(i)")) }; XCTAssertFalse(a.alerts["Nu a mers"].exists); XCTAssertFalse(el(a, "Totul se potrivește").exists); captura("FacturiPlati-fara-internet")
    }
    /// „Registru” apăsat încă o dată duce înapoi la luna de azi, iar căutarea arată și declarația anului încheiat, și pe cea a anului ales.
    func testRegistrulDeAzi() {
        let a = porneste("-demo", "-anul-nou"); fila(a, "Registru"); apare(el(a, "Ianuarie 2027"), 5); for _ in 0..<2 { a.buttons["Luna precedentă"].firstMatch.tap() }; apare(el(a, "Noiembrie 2026"), 5); fila(a, "Registru"); apare(el(a, "Ianuarie 2027"), 5)
        a.buttons["Caută"].firstMatch.tap(); let s = a.searchFields.firstMatch; apare(s); s.prinde(); s.typeText("declara"); apare(buton(a, "Declarația unică pe 2026"), 5); apare(buton(a, "Declarația unică pe 2027"), 5); captura("Cauta-declaratia")
    }
    /// În ianuarie, termenele a doi ani se deosebesc după an.
    func testTermeneleIsiSpunAnul() {
        let a = porneste("-demo", "-anul-nou"); apasa(a, a.buttons["toate-termenele"].firstMatch); for t in ["Inventar pe 2026", "Declarația unică pe 2026", "Registrul de evidență fiscală pe 2026", "Declarația unică pe 2027"] { vad(a, buton(a, t)) }; captura("Termene-doi-ani")
    }

    // MARK: Cu serverul de probă

    private func serverul() throws -> String {
        guard let s = ProcessInfo.processInfo.environment["SERVER_PROBA"], !s.isEmpty else { throw XCTSkip("fără server de probă") }
        return s
    }
    private func cere(_ server: String, _ metoda: String, _ cale: String, _ corp: [String: Any]? = nil, _ token: String? = nil) async throws -> [String: Any] {
        var r = URLRequest(url: URL(string: server + cale)!); r.httpMethod = metoda; r.timeoutInterval = 60; if let corp { r.httpBody = try JSONSerialization.data(withJSONObject: corp) }; if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        return try JSONSerialization.jsonObject(with: await URLSession.shared.data(for: r).0) as? [String: Any] ?? [:]
    }
    /// Ce se întâmplă în afara aplicației, făcut de serverul de probă. Mac-ul din cloud e uneori foarte încărcat, deci cererea se repetă.
    private func laServer(_ server: String, _ cale: String, linie: UInt = #line) async throws {
        for _ in 0..<5 { if let (_, h) = try? await URLSession.shared.data(from: URL(string: server + cale)!), (h as? HTTPURLResponse)?.statusCode == 200 { return }; sleep(2) }
        XCTFail("serverul de probă nu răspunde la \(cale)", line: linie); throw CancellationError()
    }
    /// Abonamentul din App Store al contului, așa cum l-ar afla serverul de la Apple.
    private func apple(_ server: String, _ email: String, _ stare: String, plan: String = "lunar", zile: Int = 30, oprit: Bool = false) async throws { try await laServer(server, "/test/apple?email=\(email)&stare=\(stare)&plan=\(plan)&zile=\(zile)&opreste=\(oprit ? 1 : 0)") }
    private func intra(_ server: String, _ e: String) async throws -> String {
        try await laServer(server, "/test/limite"); _ = try await cere(server, "POST", "/api/cod", ["email": e])
        let r = try await cere(server, "POST", "/api/intra", ["email": e, "cod": codul(server, e), "dispozitiv": "Proba"]); return try XCTUnwrap(r["token"] as? String)
    }
    /// Un client care are acces de la început, ca să nu treacă prin abonament. Întoarce cheia lui.
    private func clientGratuit(_ server: String, _ e: String) async throws -> String { let t = try await intra(server, e); try await laServer(server, "/test/fara-card"); return t }
    /// Intrarea din aplicație, cu codul primit pe email.
    private func intraInAplicatie(_ a: XCUIApplication, _ server: String, _ email: String, linie: UInt = #line) async throws {
        try await laServer(server, "/test/limite"); let e = a.textFields["Emailul tău"]; apare(e, 60, "intrarea", linie: linie); la(a, e); e.prinde()
        if let v = e.value as? String, !v.isEmpty, v != e.placeholderValue { e.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: v.count)) }
        e.typeText(email); apasa(a, a.buttons["Continuă cu emailul"].firstMatch, linie: linie); let c = a.textFields["Codul din email"]; apare(c, 60, "codul", linie: linie); let bun = try await codul(server, email); c.prinde(); c.typeText(bun)
    }
    /// Aplicația iese și revine, deci întreabă serverul din nou.
    private func revine(_ a: XCUIApplication) { XCUIDevice.shared.press(.home); sleep(2); a.activate() }
    private struct Mesaj: Decodable { let to: String, subject: String, text: String }
    private func codul(_ server: String, _ email: String) async throws -> String {
        let m = try JSONDecoder().decode(Mesaj.self, from: try await URLSession.shared.data(from: URL(string: server + "/test/email")!).0)
        XCTAssertEqual(m.to, email); XCTAssertFalse(m.text.contains("https://")); return String(m.subject.prefix(6))
    }
    /// Activitatea după CUI: găsită la ANAF, forma aleasă, impozitarea.
    private func dupaCUI(_ a: XCUIApplication, capturi: Bool = false) {
        let u = a.textFields["cui"]; apare(u, 60); for _ in 0..<5 { u.tap(); if a.keyboards.firstMatch.waitForExistence(timeout: 5) { break } }; u.typeText("12345674"); a.buttons["Caută"].tap()
        apare(el(a, "Marin Ana PFA"), 60); XCTAssertTrue(el(a, "Găsită la ANAF").exists); if capturi { captura("PasCUI") }
        a.buttons["Da, e activitatea mea"].tap(); apare(a.buttons["Continuă"], 5); a.buttons["Continuă"].tap(); apare(a.buttons["Începe"], 5); a.buttons["Începe"].tap()
    }

    /// Intrarea cu codul primit pe email, fără browser.
    func testContCuEmail() async throws {
        let server = try serverul()
        let a = porneste("-server", server, "-curat"), email = "cod.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro"
        let e = a.textFields["Emailul tău"]; apare(e, 60); XCTAssertFalse(a.buttons["Continuă cu emailul"].isEnabled)
        // Împărțirea celor 100 de lei e un exemplu, dar cifrele ies din calculul adevărat.
        XCTAssertTrue(el(a, "51,53").exists); captura("Intrare")
        e.prinde(); e.typeText(email); a.buttons["Continuă cu emailul"].tap()
        let c = a.textFields["Codul din email"]; apare(c, 30); XCTAssertTrue(el(a, email).exists); captura("Verifica")
        let bun = try await codul(server, email)
        c.prinde(); c.typeText(bun == "111111" ? "222222" : "111111"); apare(a.alerts["Nu ai intrat în cont"], 60); a.alerts.buttons["OK"].tap()
        c.prinde(); c.typeText(bun)
        // Contul nou începe cu activitatea, nu cu plata, și se poate șterge chiar de aici.
        apare(a.textFields["cui"], 60); XCTAssertFalse(a.buttons["cumpara"].exists); captura("PasCUI-gol"); stergeContul(a)
    }

    /// Registrul unui cont nu ajunge în altul: nici în contul altei adrese, nici în cel refăcut pe aceeași adresă.
    func testAltCont() async throws {
        let server = try serverul(), unic = UUID().uuidString.prefix(8).lowercased(), ana = "alt.\(unic)@gmail.com", ion = "ion.\(unic)@gmail.com"
        let cheie = try await clientGratuit(server, ana)
        let a = porneste("-server", server, "-curat"), titlu = "Un singur abonament, cu tot inclus."; try await intraInAplicatie(a, server, ana); dupaCUI(a, capturi: true)
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "1500,50"); scrie(a, "document", "F1"); scrie(a, "explicatie", "Clientul Anei"); a.buttons["salveaza"].tap()
        setari(a); let stare = el(a, "Toate datele sunt salvate în cont"); for _ in 0..<8 where !stare.waitForExistence(timeout: 4) { a.swipeUp() }; XCTAssertTrue(stare.exists)
        // Telefonul e scos din cont de pe alt dispozitiv. Registrul rămâne pe el, dar se intră cu altă adresă.
        _ = try await cere(server, "POST", "/api/iesire-peste-tot", [:], cheie); revine(a); try await intraInAplicatie(a, server, ion)
        apare(el(a, "Intri în contul acesta?"), 60); XCTAssertTrue(el(a, ion).exists); XCTAssertTrue(el(a, ana).exists); XCTAssertFalse(a.buttons["Pune registrul în contul acesta"].exists); captura("LinkStrain")
        let alLuiIon = try await intra(server, ion), laIon = try await cere(server, "GET", "/api/evidenta", nil, alLuiIon); XCTAssertTrue(laIon["date"] is NSNull, "registrul Anei a ajuns la Ion")
        apasa(a, a.buttons["Nu, intru cu altă adresă"].firstMatch); try await intraInAplicatie(a, server, ana); fila(a, "Registru"); apare(buton(a, "Clientul Anei"), 10)
        // Contul e șters și făcut din nou, cu aceeași adresă: omul alege ce se întâmplă cu registrul vechi.
        _ = try await cere(server, "DELETE", "/api/cont", nil, cheie); let nou = try await clientGratuit(server, ana); revine(a); try await intraInAplicatie(a, server, ana)
        apare(el(a, "Contul acesta e nou"), 60); captura("LinkStrain-refacut")
        // Pe telefon e ultima copie: se spune pe față și se poate salva întâi.
        apare(buton(a, "Exportă întâi o copie"), 5); apasa(a, a.buttons["Șterge de pe telefon și intră"].firstMatch); apare(el(a, "pe telefon e ultima copie"), 5); captura("LinkStrain-ultima-copie"); a.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap(); XCTAssertTrue(el(a, "pe telefon e ultima copie").waitForNonExistence(timeout: 5)); let inainte = try await cere(server, "GET", "/api/evidenta", nil, nou); XCTAssertTrue(inainte["date"] is NSNull, "registrul vechi a urcat singur")
        apasa(a, a.buttons["Pune registrul în contul acesta"].firstMatch); fila(a, "Registru"); apare(buton(a, "Clientul Anei"), 10)
        var ajuns = false; for _ in 0..<10 where !ajuns { sleep(2); let d = try await cere(server, "GET", "/api/evidenta", nil, nou); ajuns = (d["date"] as? String)?.contains("Clientul Anei") == true }; XCTAssertTrue(ajuns, "registrul ales nu a ajuns în cont")
        // Încă o dată refăcut, dar fără abonament: registrul nu are cum să urce, deci ieșirea întreabă înainte să îl șteargă.
        _ = try await cere(server, "DELETE", "/api/cont", nil, nou); revine(a); try await intraInAplicatie(a, server, ana); apare(el(a, "Contul acesta e nou"), 60); apasa(a, a.buttons["Pune registrul în contul acesta"].firstMatch)
        apare(el(a, titlu), 60); apasa(a, a.buttons["Ieși din cont"].firstMatch); apare(el(a, "Pe telefon ai schimbări care nu au ajuns în cont"), 60); XCTAssertTrue(buton(a, "Exportă întâi o copie").exists); captura("IesireCuPierdere")
        a.buttons["Rămân"].firstMatch.tap(); XCTAssertTrue(a.buttons["Rămân"].waitForNonExistence(timeout: 5)); XCTAssertTrue(el(a, titlu).exists)
        apasa(a, a.buttons["Ieși din cont"].firstMatch); apare(a.buttons["Ieși și șterge"].firstMatch, 60); a.buttons["Ieși și șterge"].firstMatch.tap(); apare(a.textFields["Emailul tău"], 60); XCTAssertFalse(a.staticTexts["Contul acesta e nou"].exists)
    }

    /// Facturarea, de la setări la storno, cu serverul adevărat pornit lângă simulator.
    func testFacturare() async throws {
        let server = try serverul(), client = "fact.\(UUID().uuidString.prefix(8).lowercased())@gmail.com", alLui = try await clientGratuit(server, client)
        let a = porneste("-server", server, "-curat", "-extras-demo")
        struct Oprit: Error {}
        /// Într-un test async, o verificare picată nu oprește singură testul.
        func cer(_ b: Bool, _ m: String = "") throws { if !b { XCTFail(m); captura("oprit"); throw Oprit() } }
        func astept(_ t: String, _ s: TimeInterval = 25) throws { try cer(el(a, t).waitForExistence(timeout: s), "nu apare: \(t)") }
        func apas(_ n: String) throws { let b = a.buttons[n].firstMatch; _ = b.waitForExistence(timeout: 8); la(a, b); try cer(b.exists, "nu găsesc: \(n)"); b.tap() }
        func pune(_ c: String, _ t: String) { let x = a.textFields[c].firstMatch; _ = x.waitForExistence(timeout: 8); la(a, x); x.prinde(); if let v = x.value as? String, !v.isEmpty, v != x.placeholderValue { x.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: v.count)) }; x.typeText(t) }
        func da(_ n: String) throws { let b = a.alerts.buttons[n].firstMatch; try cer(b.waitForExistence(timeout: 15), "nu întreabă: \(n)"); b.tap() }
        /// Clientul se ia după CUI. Formularul poate rămâne derulat, deci cardul lui se caută și mai sus.
        func clientul() throws { pune("Nume sau CUI", "10000008"); try apas("Ia datele de la ANAF"); let e = el(a, "EXEMPLU SRL"); if !e.waitForExistence(timeout: 20) { for _ in 0..<3 where !e.exists { a.swipeDown(velocity: .slow); sleep(1) } }; try astept("EXEMPLU SRL", 5) }
        func inapoi() { a.navigationBars.buttons.element(boundBy: 0).tap() }
        /// Emite și confirmă în foaia care întreabă; factura se deschide singură.
        func emite(_ numar: String) throws { try apas("emite"); try astept("Emiți factura \(numar)?"); captura("Confirma"); try apas("confirma-emiterea"); try cer(a.navigationBars["Factură \(numar)"].waitForExistence(timeout: 60), "nu s-a deschis \(numar)") }

        try await intraInAplicatie(a, server, client); dupaCUI(a)
        fila(a, "Facturi"); try astept("Fă facturile direct de aici", 60); captura("Facturi-inceput")
        try apas("Pornește facturarea"); try astept("Numele de pe factură"); let oras = a.textFields["Localitatea"]; try cer(oras.waitForExistence(timeout: 30)); la(a, oras); try cer(oras.value as? String == "Oradea", "localitatea"); pune("Pornește de la numărul", "14")
        let st = a.switches["Țin și stocul"].firstMatch; la(a, st); st.switches.firstMatch.exists ? st.switches.firstMatch.tap() : st.tap(); try apas("Gata, pot factura"); try astept("Nicio factură încă", 60)
        // Ce se pune o dată: modelul, SPV, seriile, clienții
        try apas("Setările facturilor"); try astept("Pentru facturi"); captura("Facturare"); try apas("Cum arată factura"); try apas("Modern"); sleep(4); captura("Model"); try apas("Salvează"); try cer(a.navigationBars["Pentru facturi"].waitForExistence(timeout: 60)); try astept("Modern")
        #if SPV
        try apas("SPV, e-Factura"); try astept("O faci o dată, de pe calculator"); captura("SPV"); inapoi()
        #else
        try cer(!el(a, "SPV, e-Factura").exists, "legătura cu SPV nu e în aplicația din App Store"); _ = alLui
        #endif
        try apas("Datele tale și seriile"); try astept("Numele de pe factură"); la(a, el(a, "Urmează TC 0014")); try astept("Urmează TC 0014"); captura("SetariFacturi"); try apas("Renunță"); try cer(a.navigationBars["Pentru facturi"].waitForExistence(timeout: 30)); inapoi()
        // Factura după CUI, văzută înainte cum o primește clientul
        try apas("Factură nouă"); try clientul()
        // Un rând început nu se pierde fără întrebare.
        try apas("Adaugă un rând"); pune("Produs sau serviciu", "Ceva"); try apas("Închide"); let rl = a.buttons["Renunță la ele"].firstMatch; try cer(rl.waitForExistence(timeout: 5), "rândul s-a pierdut fără întrebare"); rl.tap(); try cer(a.navigationBars["Ce facturezi"].waitForNonExistence(timeout: 5))
        try apas("Adaugă un rând"); pune("Produs sau serviciu", "Creare site"); pune("Preț, lei", "1250,50"); try astept("1.250,50 lei"); captura("Rand"); try apas("Gata"); try cer(a.navigationBars["Factură nouă"].waitForExistence(timeout: 10)); try astept("1.250,50 lei"); captura("FacturaNoua")
        try apas("previzualizare"); try cer(a.navigationBars["Așa o vede clientul"].waitForExistence(timeout: 10)); sleep(4); captura("Previzualizare"); try cer(!el(a, "Nu ai internet").exists); try apas("Înapoi la factură"); try emite("TC 0014"); try astept("1.250,50 lei"); captura("Factura")
        try apas("Vezi PDF-ul"); sleep(4); captura("Factura-pdf"); let sub = a.buttons["Vezi PDF-ul"].firstMatch
        // Previzualizarea e a sistemului și nu își spune mereu butoanele, deci X-ul se apasă după loc; dacă barele sunt ascunse, o atingere le aduce.
        for n in 0..<10 where !sub.isHittable { a.coordinate(withNormalizedOffset: n % 2 == 0 ? CGVector(dx: 0.905, dy: 0.097) : CGVector(dx: 0.5, dy: 0.5)).tap(); sleep(3) }
        try cer(sub.isHittable, "previzualizarea nu s-a închis")
        // Numerar, cu chitanță; apoi în registru
        try apas("Trece încasarea"); try astept("A plătit?"); try apas("Numerar"); try astept("TCC 0001"); captura("Incaseaza"); try apas("trece"); try cer(a.navigationBars["A plătit?"].waitForNonExistence(timeout: 30), "foaia nu s-a închis"); let ch = el(a, "Chitanța TCC 0001"); _ = ch.waitForExistence(timeout: 30); la(a, ch); try cer(ch.exists, "chitanța"); captura("Factura-incasata"); a.navigationBars.buttons["Gata"].tap()
        try cer(a.buttons["doc-TC 0014"].firstMatch.waitForExistence(timeout: 60) || el(a, "TC 0014").exists); try cer(buton(a, "TC 0014").label.contains("Încasată"), "eticheta din listă"); captura("Facturi")
        #if SPV
        // Contul se leagă la ANAF-ul de probă, cum ar face omul din browser. De aici, facturile pleacă singure și vin cele de la furnizori.
        let legare = try await cere(server, "POST", "/api/spv/leaga", nil, alLui), adresa = try XCTUnwrap(legare["adresa"] as? String), stare = URLComponents(string: adresa)?.queryItems?.first { $0.name == "state" }?.value ?? ""
        _ = try await cere(server, "POST", "/api/spv/gata", ["cod": "x", "stare": stare], alLui)
        #endif
        // Încă una, stornată
        try apas("Factură nouă"); try cer(a.buttons["client-EXEMPLU SRL"].waitForExistence(timeout: 60)); a.buttons["client-EXEMPLU SRL"].tap(); try apas("Adaugă un rând"); try apas("produs-Creare site"); try apas("Gata"); try emite("TC 0015"); try apas("Stornează factura"); try da("Stornează"); try cer(a.navigationBars["Storno TC 0016"].waitForExistence(timeout: 60)); captura("Factura-storno"); a.navigationBars.buttons["Gata"].tap()
        func parte(_ n: String) throws { let b = a.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", n)).firstMatch; try cer(b.waitForExistence(timeout: 30), n); for _ in 0..<6 where !b.isHittable { a.swipeDown(velocity: .slow) }; b.tap() }
        #if SPV
        // Una de la furnizor, trecută la cheltuieli cu datele și PDF-ul ei
        try parte("Primite"); sleep(1); try apas("Caută acum în SPV"); try astept("Curent Nord SA", 60); captura("Primite"); try parte("Plăți"); try astept("De plătit"); captura("FacturiPlati"); try parte("Primite"); let pr = a.buttons["primita-CN 88"].firstMatch; try cer(pr.waitForExistence(timeout: 60)); la(a, pr); pr.tap(); try astept("184,37 lei"); captura("Primita"); try apas("Trece la cheltuieli")
        let nr = a.textFields["document"]; try cer(nr.waitForExistence(timeout: 60)); try cer(nr.value as? String == "CN 88", "numărul facturii"); try astept("Document atașat"); captura("Adauga-din-factura"); try apas("salveaza"); try astept("Trece încă o plată", 60); inapoi()
        #else
        try cer(!a.buttons["Primite"].exists, "facturile primite nu sunt în aplicația din App Store")
        #endif
        // Clienții și produsele
        try parte("Emise"); try apas("Setările facturilor"); try apas("Clienți"); try astept("EXEMPLU SRL", 60); captura("Clienti"); buton(a, "EXEMPLU SRL").tap(); try astept("Facturat"); captura("Client"); inapoi(); _ = a.navigationBars["Clienți"].waitForExistence(timeout: 10); inapoi(); try apas("Produse și servicii"); try astept("Creare site", 60); captura("Produse"); buton(a, "Creare site").tap(); try cer(a.navigationBars["Creare site"].waitForExistence(timeout: 30)); captura("Produs"); inapoi(); _ = buton(a, "Creare site").waitForExistence(timeout: 10); inapoi(); inapoi()
        // Banii intrați din extras fără factură: factura se face din ei, rămâne plătită, iar încasarea îi ia numărul
        adauga(a, "Extras bancar"); try cer(a.buttons["importa-extras"].waitForExistence(timeout: 30)); let sn = a.buttons["Importă Studio Nord SRL"].firstMatch; la(a, sn); try cer(sn.exists, "încasarea din extras"); sn.tap(); try apas("importa-extras"); try cer(a.buttons["importa-extras"].waitForNonExistence(timeout: 30))
        fila(a, "Facturi"); try parte("Plăți"); try astept("Încasări fără factură", 60); let fa = buton(a, "Fă factura"); la(a, fa); try cer(fa.exists, "nu se poate face factura"); captura("FacturiPlati-banca"); fa.tap(); try astept("Pentru încasarea de 6.500,00 lei", 60); try clientul(); try apas("rand-"); pune("Produs sau serviciu", "Avans proiect"); try apas("Gata"); try astept("factura rămâne plătită"); captura("FacturaNoua-din-banca"); try emite("TC 0017"); let pp = el(a, "Prin bancă"); _ = pp.waitForExistence(timeout: 20); la(a, pp); try cer(pp.exists, "plata nu e pe factură"); a.navigationBars.buttons["Gata"].tap()
        // După import, registrul e pe luna din extras; apăsat din nou, fila duce la luna de azi.
        fila(a, "Registru"); _ = a.buttons["Luna precedentă"].waitForExistence(timeout: 20); fila(a, "Registru"); sleep(1)
        /// Caută în luna de acum și în cea dinainte: la început de lună, datele de acum câteva zile sunt acolo.
        func inRegistru(_ t: String) -> Bool {
            func vad() -> Bool { if el(a, t).waitForExistence(timeout: 4) { return true }; a.swipeUp(); sleep(1); let b = el(a, t).exists; a.swipeDown(); a.swipeDown(); return b }
            if vad() { return true }
            a.buttons["Luna precedentă"].tap(); sleep(1); let b = vad(); let inainte = a.buttons["Luna următoare"]; for _ in 0..<3 where !inainte.isHittable { a.swipeDown() }; inainte.tap(); sleep(1); return b
        }
        #if SPV
        try cer(inRegistru("CN 88"), "cheltuiala din factura primită")
        #endif
        try cer(inRegistru("TC 0014"), "încasarea facturii"); try cer(inRegistru("TC 0017"), "încasarea din bancă nu a luat numărul facturii"); try cer(!inRegistru("TC 0015"), "factura stornată e în registru")
    }

    /// Cumpărarea, cu abonamentele de probă din Xcode. Serverul de probă nu e legat la Apple, deci nu confirmă: contul trebuie să rămână închis și omul să nu fie pus să plătească din nou.
    func testCumparare() async throws {
        let server = try serverul(), email = "cumpar.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro"
        let magazin = try SKTestSession(configurationFileNamed: "Abonamente"); magazin.resetToDefaultState(); magazin.disableDialogs = true; magazin.clearTransactions(); defer { magazin.clearTransactions() }
        let a = porneste("-server", server, "-curat"); try await intraInAplicatie(a, server, email); dupaCUI(a); apare(el(a, "Un singur abonament, cu tot inclus."), 60)
        let b = a.buttons["cumpara"].firstMatch; guard b.waitForExistence(timeout: 60) else { captura("Cumparare-fara-magazin"); ecranDeAbonament(a); throw XCTSkip("App Store de probă nu a dat abonamentele aplicației") }
        // Suma întreagă e pe fiecare plan; condițiile spun cât e gratuit și cât se plătește după.
        let an = a.buttons["plan-ro.evidentapfa.pro.anual"].firstMatch, luna = a.buttons["plan-ro.evidentapfa.pro.lunar"].firstMatch, c = a.staticTexts["conditii"].firstMatch
        vad(a, an); XCTAssertTrue(an.label.contains("249,99"), an.label); XCTAssertTrue(luna.label.contains("29,99"), luna.label); XCTAssertTrue(c.label.hasPrefix("Gratuit 3 zile, apoi"), c.label); captura("Cumparare")
        apasa(a, luna); XCTAssertTrue(c.label.contains("29,99"), c.label); XCTAssertTrue(c.label.contains("pe lună. Se reînnoiește singur."), c.label)
        apasa(a, b); let m = a.staticTexts["mesaj-plata"].firstMatch, q = a.alerts["Nu a mers"]; for _ in 0..<60 where !m.exists && !q.exists { sleep(1) }; captura("Cumparare-neconfirmata"); XCTAssertTrue(m.exists || q.exists, "nu spune nimic după plată"); if q.exists { q.buttons["OK"].tap() }
        XCTAssertFalse(a.tabBars.buttons["Acasă"].exists, "s-a deschis fără confirmarea serverului")
        // Apple îi spune serverului pe altă cale; la revenire contul e deschis, cu activitatea pusă înainte de plată.
        try await apple(server, email, "trialing", zile: 3); revine(a); apare(a.tabBars.buttons["Acasă"], 60); setari(a); XCTAssertTrue(buton(a, "Marin Ana PFA").exists || el(a, "Marin Ana PFA").exists); captura("Cumparare-deschis")
    }

    /// Contul se poate șterge și de pe ecranul abonamentului, și când e închis, fără nicio plată.
    func testStergereFaraAbonament() async throws {
        let server = try serverul(), email = "sterg.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro"
        var a = porneste("-server", server, "-curat"); try await intraInAplicatie(a, server, email); dupaCUI(a); apare(el(a, "Un singur abonament, cu tot inclus."), 60); ecranDeAbonament(a); stergeContul(a)
        try await intraInAplicatie(a, server, email); dupaCUI(a); apare(el(a, "Un singur abonament, cu tot inclus."), 60); try await apple(server, email, "canceled", zile: 0); revine(a); apare(el(a, "Contul este închis"), 60); captura("ContInchis-cu-cont"); ecranDeAbonament(a); stergeContul(a)
        // Cu facturi emise: pe contul închis se văd și se salvează, iar ștergerea spune că se pierd.
        try await intraInAplicatie(a, server, email); dupaCUI(a); apare(el(a, "Un singur abonament, cu tot inclus."), 60); let cheie = try await clientGratuit(server, email)
        _ = try await cere(server, "PUT", "/api/facturare", ["emitent": ["denumire": "Ana Marin PFA", "cui": "12345674", "regCom": "F2024000001057", "adresa": "Str. Exemplu 1", "oras": "Oradea", "judet": "BH"], "model": "modern", "mentiuni": "", "scadentaZile": 14], cheie); _ = try await cere(server, "PUT", "/api/facturare/serie", ["serie": "AM", "tip": "factura", "urmator": 7, "cifre": 4, "implicita": true], cheie)
        let f = try await cere(server, "POST", "/api/facturi", ["tip": "factura", "client": ["nume": "Casa Lină SRL", "adresa": "Str. Exemplu 2", "oras": "Oradea", "judet": "BH"], "linii": [["nume": "Pagină de prezentare", "um": "buc", "cant": 1000, "pret": 750_000]], "cheie": UUID().uuidString.lowercased()], cheie); XCTAssertNotNil(f["id"], "\(f)")
        try await apple(server, email, "canceled", zile: 0); a.terminate(); a = porneste("-server", server); apare(el(a, "Contul este închis"), 60); apasa(a, a.buttons["Facturile emise"].firstMatch); let d = a.buttons["salveaza-AM 0007"].firstMatch; apare(d, 30); captura("ContInchis-facturi"); a.buttons["Închide"].firstMatch.tap()
        apasa(a, a.buttons["Șterge contul"].firstMatch); apare(el(a, "facturile făcute aici, clienții și produsele. Salvează întâi PDF-urile."), 15); vad(a, a.buttons["facturi-de-salvat"].firstMatch); captura("Sterge-cu-facturi")
    }

    /// Factura, pentru pozele din App Store: cont și client inventate, făcute direct pe server.
    func testMagazinFactura() async throws {
        let server = try serverul(), email = "magazin.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro", cheie = try await clientGratuit(server, email)
        _ = try await cere(server, "PUT", "/api/facturare", ["emitent": ["denumire": "Ana Marin PFA", "cui": "12345674", "regCom": "F2024000001057", "adresa": "Str. Exemplu 1", "oras": "Oradea", "judet": "BH"], "model": "modern", "mentiuni": "", "scadentaZile": 14], cheie)
        _ = try await cere(server, "PUT", "/api/facturare/serie", ["serie": "AM", "tip": "factura", "urmator": 41, "cifre": 4, "implicita": true], cheie)
        let z = DateFormatter(); z.calendar = Calendar(identifier: .gregorian); z.timeZone = TimeZone(identifier: "Europe/Bucharest"); z.dateFormat = "yyyy-MM-dd"; let azi = z.string(from: Date()), scadenta = z.string(from: Date().addingTimeInterval(14 * 86_400))
        for (i, x) in [("Casa Lină SRL", "Pagină de prezentare", 750_000), ("Atelier Brad SRL", "Consultanță tehnică", 540_000), ("Studio Nord SRL", "Aplicație de programări", 980_000)].enumerated() {
            let f = try await cere(server, "POST", "/api/facturi", ["tip": "factura", "emisa": azi, "scadenta": scadenta, "client": ["nume": x.0, "adresa": "Str. Exemplu \(i + 2)", "oras": "Oradea", "judet": "BH"], "linii": [["nume": x.1, "um": "buc", "cant": 1000, "pret": x.2]], "cheie": UUID().uuidString.lowercased()], cheie); XCTAssertNotNil(f["id"], "\(f)")
        }
        let a = porneste("-server", server, "-curat"); try await intraInAplicatie(a, server, email); dupaCUI(a); fila(a, "Facturi"); let d = a.buttons["doc-AM 0043"].firstMatch; apare(d, 60); sleep(1); captura("magazin-7-facturi"); d.tap(); apare(el(a, "9.800,00"), 60); sleep(1); captura("magazin-8-factura")
    }

    /// Contul, cu serverul adevărat pornit lângă simulator: intrare, activitatea, abonamentul Apple, telefon golit, datele revin, ștergerea contului.
    func testCont() async throws {
        let server = try serverul(), email = "iphone.\(UUID().uuidString.prefix(8).lowercased())@exemplu.ro", titlu = "Un singur abonament, cu tot inclus."
        var a = porneste("-server", server, "-curat"); try await intraInAplicatie(a, server, email)
        // Cui nu i se potrivește află înainte de orice preț.
        let u = a.textFields["cui"]; apare(u, 60); XCTAssertFalse(a.buttons["cumpara"].exists); for _ in 0..<5 { u.tap(); if a.keyboards.firstMatch.waitForExistence(timeout: 5) { break } }; u.typeText("10000008"); a.buttons["Caută"].tap()
        apare(el(a, "nu pentru SRL"), 60); XCTAssertFalse(a.buttons["Da, e activitatea mea"].isEnabled); XCTAssertFalse(a.buttons["Completez singur"].exists); captura("PasCUI-srl"); a.buttons["Alt CUI"].tap(); u.prinde(); u.typeText("12345674"); a.buttons["Caută"].tap()
        // CUI-ul aduce singur datele; apoi completarea de mână, cum fac cei fără CUI la îndemână.
        apare(el(a, "Marin Ana PFA"), 60); captura("PasCUI-gasit"); a.buttons["Completez singur"].tap()
        let n = a.textFields["nume"]; apare(n, 60); XCTAssertEqual(n.value as? String, "Marin Ana PFA"); n.prinde(); n.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 20) + "Cabinet Test"); a.buttons["Continuă"].tap()
        apasa(a, buton(a, "Cabinet individual")); a.buttons["Continuă"].tap(); apare(el(a, "doar în sistem real"), 5); a.buttons["Începe"].tap()
        // Activitatea rămâne pe telefon și după repornire, până se deschide contul.
        apare(el(a, titlu), 60); a.terminate(); a = porneste("-server", server); apare(el(a, titlu), 60); XCTAssertFalse(a.textFields["cui"].exists); XCTAssertFalse(a.tabBars.buttons["Acasă"].exists)
        try await apple(server, email, "trialing", zile: 3); revine(a); apare(a.tabBars.buttons["Acasă"], 60); apare(a.buttons["anunt-abonament"], 30); captura("AcasaGoala-cu-cont")
        adauga(a, "Încasare"); scrie(a, "Suma, lei", "1500,50"); scrie(a, "document", "F1"); scrie(a, "explicatie", "Client din cont"); a.buttons["salveaza"].tap()
        // Setările: contul e salvat, abonamentul se vede, iar telefonul acesta e conectat.
        setari(a); captura("Setari-cu-cont"); func inapoi() { a.navigationBars.buttons.firstMatch.tap(); apare(a.navigationBars["Setări"], 10) }
        a.buttons["Dispozitive"].firstMatch.tap(); apare(el(a, "Telefonul acesta"), 30); XCTAssertTrue(el(a, "aici").exists); captura("Dispozitive"); inapoi()
        a.buttons["Abonament"].firstMatch.tap(); let laApple = a.buttons["abonamente-apple"].firstMatch; apare(laApple, 30); XCTAssertTrue(el(a, "gratuit până").exists); XCTAssertFalse(laApple.waitForNonExistence(timeout: 3), "ecranul de abonament s-a închis singur"); captura("Abonament"); inapoi()
        let salvat = el(a, "Toate datele sunt salvate în cont"); for _ in 0..<8 where !salvat.waitForExistence(timeout: 4) { a.swipeUp() }; XCTAssertTrue(salvat.exists)
        // Ieșirea golește telefonul; la intrare, datele revin din cont.
        apasa(a, a.buttons["Ieși din cont"].firstMatch); apare(a.buttons["Ieși"], 5); captura("Setari-iesire"); a.buttons["Ieși"].tap(); try await intraInAplicatie(a, server, email); fila(a, "Registru"); apare(buton(a, "Client din cont"), 30)

        // Plata nu trece: contul se închide, iar după ce Apple o ia se redeschide cu tot ce avea.
        try await apple(server, email, "past_due", zile: 0); revine(a); apare(el(a, "Plata nu a trecut"), 60); XCTAssertTrue(a.buttons["Repară plata la Apple"].exists); XCTAssertFalse(a.tabBars.buttons["Registru"].exists); XCTAssertFalse(el(a, "Client din cont").exists); captura("ContInchis-plata-picata")
        try await apple(server, email, "active"); apasa(a, a.buttons["Verifică din nou"].firstMatch); fila(a, "Registru"); apare(buton(a, "Client din cont"), 30)
        fila(a, "Acasă"); setari(a); a.buttons["Abonament"].firstMatch.tap(); apare(el(a, "Abonament lunar, activ"), 30); captura("Abonament-activ"); inapoi(); a.buttons["Închide"].firstMatch.tap()

        // Telefon golit, ca după o reinstalare: după intrare, totul revine din cont.
        a.terminate(); a = porneste("-server", server, "-curat"); try await intraInAplicatie(a, server, email); fila(a, "Registru"); apare(buton(a, "Client din cont"), 30); captura("Registru-revenit")
        // Abonamentul Apple nu îl putem opri noi, deci ștergerea o spune înainte.
        fila(a, "Acasă"); setari(a); apasa(a, a.buttons["sterge-tot"].firstMatch); apare(el(a, "Abonamentul de la Apple nu se oprește singur."), 10); XCTAssertTrue(a.buttons["opreste-apple"].exists); XCTAssertTrue(el(a, email).exists); captura("StergeCont-cu-cont")
        let t = a.switches["Am înțeles că nu se mai pot recupera"]; la(a, t); t.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap(); a.buttons["Șterge tot"].tap(); apare(a.textFields["Emailul tău"], 30)
    }
}

extension XCUIElement {
    /// Atinge câmpul până când scrisul chiar ajunge în el. Pe telefoanele lente tastatura întârzie.
    func prinde() {
        for _ in 0..<4 { tap(); for _ in 0..<10 { if value(forKey: "hasKeyboardFocus") as? Bool == true { return }; usleep(200_000) } }
    }
}
