import XCTest
@testable import EvidentaCore

final class DubluriTests: XCTestCase {
    func testDubluri() throws {
        var e = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real))
        func p(_ z: Zi, _ d: String, _ n: String, _ s: Int64) throws -> Int { try e.plata(data: z, document: d, explicatie: n, suma: Bani(s), mod: .banca, categorie: .servicii) }
        let a = try p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974)
        func d(_ doc: String, _ n: String, _ s: Int64, _ z: Zi, plata: Bool = true, fara: Int? = nil) -> Dublura.Fel? { e.registru.dublura(plata: plata, document: doc, nume: n, suma: Bani(s), data: z, fara: fara)?.fel }
        let zi = Zi(2026, 12, 10), alta = Zi(2027, 1, 1)
        XCTAssertEqual(d("ff 431000", "Proiecte Exemplu SRL Ana Marin", 1_974, zi), .identica); XCTAssertEqual(d("FF-431000", "Proiecte Exemplu SRL", 1_974, alta), .altaZi)
        XCTAssertEqual(d("FF-431000", "Alt Nume", 1_974, zi), .altaZi); XCTAssertEqual(d("FF-431000", "Proiecte Exemplu SRL", 5_000, zi), .altaSuma)
        XCTAssertNil(d("FF-431000", "Alt Nume", 1_974, alta)); XCTAssertNil(d("FF-431001", "Proiecte Exemplu SRL", 1_974, zi)); XCTAssertNil(d("FF-431000", "Proiecte Exemplu SRL", 1_974, zi, plata: false)); XCTAssertNil(d("FF-431000", "Proiecte Exemplu SRL", 1_974, zi, fara: a)); XCTAssertNil(d("-", "Proiecte Exemplu SRL", 1_974, zi))
        XCTAssertEqual(e.registru.dublura(plata: true, document: "FF-431000", nume: "Proiecte Exemplu SRL", suma: Bani(1_974), data: zi)?.text, "Ai deja plata FF-431000, de 19,74 lei, din 10 decembrie 2026. Nu o mai adaug, ca să nu se socotească de două ori.")
        let b = try p(zi, "FF 431000", "Proiecte Exemplu SRL", 1_974), c = try p(zi, "FF-431000", "Proiecte Exemplu SRL", 1_974); _ = try p(alta, "FF-431000", "Proiecte Exemplu SRL", 1_974)
        // Se șterg singure copiile; rămâne cea cu document, iar în luna închisă nu se umblă.
        XCTAssertEqual(e.registru.copiiDeSters { _ in false }.map(\.id), [b, c]); XCTAssertEqual(e.registru.copiiDeSters { $0 == b }.map(\.id), [a, c]); XCTAssertEqual(e.registru.copiiDeSters { _ in true }.map(\.id), [b, c])
        XCTAssertEqual(Registru.textCopii(e.registru.copiiDeSters { _ in false }), "Am șters 2 copii din registru: FF 431000, Proiecte Exemplu SRL; FF-431000, Proiecte Exemplu SRL. A rămas câte una singură.")
        var i = e; i.inchideLuna(an: 2026, luna: 12); XCTAssertEqual(i.registru.copiiDeSters { _ in false }.count, 0); XCTAssertEqual(i.registru.dublate, [b, c])
        // Două comisioane la fel, din extras, sunt chiar două.
        var x = e.registru; for k in ["s1", "s2"] { _ = try x.adauga(data: zi, document: "EX 12", explicatie: "Comision", suma: Bani(500), mod: .banca, fel: .cheltuiala(.integral), categorie: .altele, sursa: k) }; XCTAssertEqual(x.dublate, [b, c]); XCTAssertEqual(x.copiiDeSters { _ in false }.count, 2)
        XCTAssertEqual(e.registru.dublate, [b, c]); _ = try e.storneaza(c, data: alta, motiv: "dublură"); XCTAssertEqual(e.registru.dublate, [b])
    }

    /// Codul fiscal, art. 68 alin. (4) lit. b): cheltuiala e a anului în care a fost plătită, nu a celui de pe factură. D301 merge după data facturii.
    func testAnulPlatii() throws {
        var e = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real))
        _ = try e.incasare(data: Zi(2027, 1, 2), document: "AM 1", explicatie: "Client", suma: Bani(500_000), mod: .banca)   // factură din decembrie, încasată în ianuarie
        _ = try e.plata(data: Zi(2027, 1, 1), document: "FF-431000", explicatie: "Proiecte Exemplu SRL", suma: Bani(10_000), mod: .banca, categorie: .servicii)
        _ = try e.plata(data: Zi(2027, 1, 1), document: "IE-1", explicatie: "Exemplu Limited", suma: Bani(20_000), mod: .banca, categorie: .software, origine: .ue, dataFactura: Zi(2026, 12, 10))
        XCTAssertEqual(e.situatie(an: 2026).venitNet, .zero); XCTAssertEqual(e.situatie(an: 2027).venitNet, Bani(470_000))
        XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 12).randuri.map(\.document), ["IE-1"]); XCTAssertTrue(e.declaratiaTVA(an: 2027, luna: 1).randuri.isEmpty)
    }
}
