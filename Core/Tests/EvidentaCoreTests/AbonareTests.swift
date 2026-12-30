import XCTest
@testable import EvidentaCore

/// Aceleași cazuri sunt verificate și în Kotlin, în AbonareTest.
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
    }
    func testTextele() {
        let azi = Zi(2026, 12, 30)
        XCTAssertEqual([Abonare.candva(azi, ora: 9, minut: 5, azi: azi), Abonare.candva(Zi(2026, 12, 31), ora: 14, minut: 20, azi: azi), Abonare.candva(Zi(2027, 1, 2), ora: 0, minut: 0, azi: azi)], ["azi, la 9:05", "mâine, la 14:20", "pe 2 ianuarie, la 0:00"])
        let a = Abonare.anunt(.proba, anual: true, seOpreste: false, ramas: "încă 23 ore", candva: "mâine, la 14:20"); XCTAssertEqual(a?.titlu, "Gratuit încă 23 ore"); XCTAssertEqual(a?.text, "Mâine, la 14:20 se plătesc 249,99 lei. Vezi sau oprește.")
        XCTAssertEqual(Abonare.anunt(.proba, anual: false, seOpreste: true, ramas: "", candva: "")?.text, "Ai oprit abonamentul. Nu se ia niciun ban."); XCTAssertNil(Abonare.anunt(.activ, anual: true, seOpreste: false, ramas: "", candva: ""))
        XCTAssertEqual(Abonare.motiv(.picata, anual: false), "Plata de 29,99 lei nu a trecut. Se redeschide imediat ce plătești.")
    }
}
