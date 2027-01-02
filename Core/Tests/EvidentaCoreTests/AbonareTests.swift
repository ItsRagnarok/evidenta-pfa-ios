import XCTest
@testable import EvidentaCore

/// Stările și orele sunt verificate și în Kotlin, în AbonareTest. Prețurile lipsesc: pe iPhone vin doar din App Store.
final class AbonareTests: XCTestCase {
    private func s(_ stare: String?, _ pana: Int64, _ abonament: Bool = false) -> StareAbonament { .din(stare, accesPana: pana, abonament: abonament, acum: 100) }
    func testStarea() throws {
        XCTAssertEqual([s("nou", 0), s("proba", 200), s("activ", 200), s("gratuit", 200), s("picata", 0), s("incheiat", 50)], [.nou, .proba, .activ, .gratuit, .picata, .incheiat])
        XCTAssertEqual([s("proba", 100), s("activ", 50), s("gratuit", 50)], [.deVerificat, .deVerificat, .incheiat], "a trecut timpul, fără internet")
        XCTAssertEqual([s(nil, 200, true), s(nil, 200), s(nil, 50), s("altceva", 200)], [.activ, .gratuit, .incheiat, .gratuit], "server mai vechi")
        XCTAssertEqual(StareAbonament.allCases.filter(\.areAcces), [.proba, .gratuit, .activ])
        // Starea salvată pe telefon de o versiune mai veche se citește în continuare.
        let v = try JSONDecoder().decode(StareCont.self, from: Data(#"{"email":"a","accesPana":5,"proba":true,"abonament":false,"seOpreste":false}"#.utf8)); XCTAssertTrue(v.anual); XCTAssertEqual(v.abonare, .incheiat)
        XCTAssertFalse(try JSONDecoder().decode(StareCont.self, from: Data(#"{"email":"a","accesPana":5,"proba":true,"abonament":false,"seOpreste":false,"stare":"picata","plan":"lunar","seTaxeaza":9}"#.utf8)).anual)
        XCTAssertNil(v.sursa); XCTAssertNil(v.admin); XCTAssertFalse(v.dinApple)
        for (x, da) in [(#""apple""#, true), (#""stripe""#, false), ("null", false)] { XCTAssertEqual(try JSONDecoder().decode(StareCont.self, from: Data(#"{"email":"a","accesPana":5,"proba":true,"abonament":true,"seOpreste":false,"stare":"activ","sursa":\#(x)}"#.utf8)).dinApple, da, x) }
    }
    private func stare(_ s: String, _ sursa: String?, pana: Int64 = 4_000_000_000, taxare: Int64? = nil) -> StareCont { StareCont(email: "a", accesPana: pana, proba: false, abonament: s == "activ", seOpreste: false, stare: s, plan: "lunar", seTaxeaza: taxare, sursa: sursa) }
    /// Zilele gratuite date de noi țin accesul mai mult decât abonamentul: se arată data plății de la Apple.
    func testDataPlatii() {
        XCTAssertEqual(stare("activ", "apple", taxare: 2_000_000_000).platitPana, 2_000_000_000); XCTAssertEqual(stare("activ", "apple").platitPana, 4_000_000_000); XCTAssertEqual(stare("activ", "apple", taxare: 0).platitPana, 4_000_000_000); XCTAssertEqual(stare("activ", "stripe", taxare: 2_000_000_000).platitPana, 4_000_000_000)
    }
    func testCinePoateLuaBani() {
        XCTAssertEqual(["activ", "proba", "picata", "gratuit", "incheiat", "nou"].map { stare($0, "apple", pana: ["picata", "incheiat", "nou"].contains($0) ? 0 : 4_000_000_000).poateLuaBani }, [true, true, true, true, false, false]); XCTAssertFalse(stare("gratuit", nil).poateLuaBani)
        XCTAssertEqual(["activ", "picata", "gratuit"].map { stare($0, "apple", pana: $0 == "picata" ? 0 : 4_000_000_000).picataLaApple }, [false, true, true]); XCTAssertFalse(stare("picata", "stripe", pana: 0).picataLaApple)
    }
    /// Răspunsul adevărat al serverului la o plată Apple picată, cu zile gratuite de la noi. Îl verifică și Server/test și AbonareTest din Kotlin.
    func testRaspunsulServerului() throws {
        let u = URL(filePath: #filePath).deletingLastPathComponent().appending(path: "../../../Android/core/src/test/resources/raspuns-apple-gratuit.json"), s = try JSONDecoder().decode(StareCont.self, from: Data(contentsOf: u))
        XCTAssertEqual(s.abonare, .gratuit); XCTAssertTrue(s.picataLaApple); XCTAssertTrue(s.poateLuaBani); XCTAssertFalse(s.abonat)
    }
    func testTextele() {
        let azi = Zi(2026, 12, 30)
        XCTAssertEqual([Abonare.candva(azi, ora: 9, minut: 5, azi: azi), Abonare.candva(Zi(2026, 12, 31), ora: 14, minut: 20, azi: azi), Abonare.candva(Zi(2027, 1, 2), ora: 0, minut: 0, azi: azi)], ["azi, la 9:05", "mâine, la 14:20", "pe 2 ianuarie, la 0:00"])
        let a = Abonare.anunt(.proba, seOpreste: false, ramas: "încă 23 ore", candva: "mâine, la 14:20"); XCTAssertEqual(a?.titlu, "Gratuit încă 23 ore"); XCTAssertEqual(a?.text, "Mâine, la 14:20 se plătește abonamentul. Vezi sau oprește.")
        XCTAssertEqual(Abonare.anunt(.proba, seOpreste: true, ramas: "", candva: "")?.text, "Ai oprit abonamentul. Nu se ia niciun ban."); XCTAssertNil(Abonare.anunt(.activ, seOpreste: false, ramas: "", candva: ""))
        XCTAssertEqual(Abonare.motiv(.picata), "Plata nu a trecut. Se redeschide imediat ce plătești.")
    }
    /// Duratele vin din App Store în unitățile lui; nicio durată și niciun preț nu e scris de noi.
    func testDurateSiConditii() {
        XCTAssertEqual([Durata.zile(1), .zile(3), .zile(20), .saptamani(1), .saptamani(2), .luni(1), .luni(6), .ani(1)].map(\.text), ["o zi", "3 zile", "20 de zile", "o săptămână", "2 săptămâni", "o lună", "6 luni", "un an"])
        XCTAssertEqual([Durata.saptamani(1), .luni(1), .luni(3), .ani(1)].map(\.pe), ["pe săptămână", "pe lună", "la 3 luni", "pe an"]); XCTAssertEqual([Durata.ani(1), .luni(3), .luni(1), .zile(7)].map(\.lunile), [12, 3, nil, nil])
        XCTAssertEqual([Durata.zile(1), .saptamani(1), .luni(1), .ani(1), .luni(3)].map(\.reinnoire), ["în fiecare zi", "în fiecare săptămână", "în fiecare lună", "în fiecare an", "la 3 luni"])
        XCTAssertEqual(Abonare.conditii("10,00 lei", .ani(1), gratuit: .zile(3)), "Gratuit 3 zile, apoi 10,00 lei pe an. Se reînnoiește singur. Îl oprești oricând din Abonamente, pe iPhone.")
        XCTAssertEqual(Abonare.conditii("10,00 lei", .luni(1), gratuit: nil), "10,00 lei pe lună. Se reînnoiește singur. Îl oprești oricând din Abonamente, pe iPhone.")
    }
}
