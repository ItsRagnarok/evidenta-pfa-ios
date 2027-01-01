import XCTest
@testable import EvidentaCore

/// Banii veniți prin extras și factura lor, ratele egale și numerele după o copie restaurată. Aceleași teste sunt în Kotlin, în IncasariDinExtrasTest.
final class IncasariDinExtrasTests: XCTestCase {
    private let azi = Zi(2027, 1, 1), banca = Zi(2026, 12, 11)
    private func gol() -> Evidenta { Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real)) }
    private func venit(_ e: inout Evidenta, _ z: Zi, _ d: String, _ n: String, _ s: Int64, _ sursa: String? = nil, _ m: Mod = .banca) throws -> Int { try e.incasare(data: z, document: d, explicatie: n, suma: .lei(s), mod: m, sursa: sursa) }

    func testIncasareaFacturii() throws {
        var e = gol(); let b = try venit(&e, banca, "Extras 12.2026", "EXEMPLU SRL", 1_000, "banca:1")
        func g(_ x: Evidenta, _ c: String, _ s: Int64, _ z: Zi?) -> Int? { x.registru.incasareaFacturii(client: c, suma: .lei(s), emisa: z)?.operatiune.id }
        XCTAssertEqual(g(e, "Exemplu SRL", 1_000, Zi(2026, 12, 1)), b); XCTAssertEqual(g(e, "Alt nume", 1_000, nil), b); XCTAssertEqual(g(e, "Exemplu SRL", 1_000, Zi(2027, 1, 11)), b)
        XCTAssertNil(g(e, "Exemplu SRL", 1_000, Zi(2027, 1, 12)), "banii nu vin cu mai mult de o lună înainte de factură"); XCTAssertNil(g(e, "Exemplu SRL", 999, nil))
        // Cea de la același client e prima, chiar dacă alta e mai nouă.
        var d = e; _ = try venit(&d, Zi(2026, 12, 20), "Extras 12.2026", "ALTUL SRL", 1_000, "banca:2"); XCTAssertEqual(g(d, "Exemplu SRL", 1_000, nil), b); XCTAssertEqual(g(d, "Necunoscut", 1_000, nil), 2)
        let x = try XCTUnwrap(e.registru.incasareaFacturii(client: "Exemplu SRL", suma: .lei(1_000), emisa: nil))
        XCTAssertEqual(x.titlu, "E încasarea din extras?"); XCTAssertEqual(x.butonE, "E încasarea din 11 decembrie 2026"); XCTAssertEqual(x.butonAlta, "E altă încasare")
        XCTAssertEqual(x.text, "Ai deja în registru o încasare din extras: EXEMPLU SRL, 1.000,00 lei, din 11 decembrie 2026, fără factură. Dacă e aceeași, pun numărul facturii la ea, ca să nu se socotească de două ori.")
        // Primește numărul facturii și rămâne a băncii: extrasul nu o mai aduce o dată, iar altă factură nu o mai cere.
        var p = e; try p.puneFactura(la: b, document: "TC 0001", explicatie: "Exemplu SRL"); let o = p.registru.operatiuni[0]
        XCTAssertEqual([o.document, o.explicatie, o.sursa], ["TC 0001", "Exemplu SRL", "banca:1"]); XCTAssertEqual(o.fel, .venit); XCTAssertEqual(o.data, banca); XCTAssertEqual(p.situatie(an: 2026).venitBrut, .lei(1_000)); XCTAssertNil(g(p, "Exemplu SRL", 1_000, nil))
    }
    /// Scrisă de mână după ce a venit prin extras: se întreabă la adăugare, iar cea scăpată o găsește verificarea.
    func testIncasareDeDouaOri() throws {
        var e = gol(); let b = try venit(&e, banca, "Extras 12.2026", "EXEMPLU SRL", 1_000, "banca:1")
        func d(_ n: String, _ z: Zi, plata: Bool = false) -> Int? { e.registru.dinExtras(nume: n, suma: .lei(1_000), data: z, plata: plata) { _ in false }?.operatiune.id }
        XCTAssertEqual(d("Exemplu SRL", banca), b); XCTAssertEqual(d("Altul", Zi(2026, 12, 1)), b); XCTAssertNil(d("Exemplu SRL", Zi(2026, 12, 17))); XCTAssertNil(d("Exemplu SRL", banca, plata: true))
        var x = e; let s = try venit(&x, azi.plus(-20), "TC 0001", "Exemplu SRL", 1_000); let l = x.verifica(azi: azi)
        XCTAssertEqual(l.map(\.cheie), ["extras-\(b)-\(s)"]); XCTAssertTrue(l[0].text.contains("Dacă e aceeași încasare, se socotește de două ori.")); XCTAssertEqual(l[0].butoane.map(\.text), ["E aceeași, șterge-o pe cea din extras", "Sunt două încasări"])
        var u = x; try u.repara(l[0].butoane[0].ce); XCTAssertEqual(u.situatie(an: 2026).venitBrut, .lei(1_000)); XCTAssertEqual(u.registru.operatiuni.map { [$0.document, $0.sursa] }, [["TC 0001", "banca:1"]]); XCTAssertTrue(u.verifica(azi: azi).isEmpty)
        x.altaDecatInExtras(b, s); XCTAssertTrue(x.verifica(azi: azi).isEmpty)
        // O plată nu e perechea unei încasări, iar numerarul nu trece prin bancă.
        var p = e; _ = try p.plata(data: banca, document: "B 1", explicatie: "Exemplu SRL", suma: .lei(1_000), mod: .banca, categorie: .servicii); XCTAssertTrue(p.verifica(azi: azi).isEmpty)
        p = e; _ = try venit(&p, banca, "TC 0001", "Exemplu SRL", 1_000, nil, .numerar); XCTAssertTrue(p.verifica(azi: azi).isEmpty)
    }
    /// Două rate egale, în aceeași zi sau în zile diferite, trecute din factură: rămân două și nu se mai întreabă nimic.
    func testRateEgale() throws {
        for z in [azi, azi.plus(1)] {
            var e = gol(); _ = try venit(&e, azi, "TC 0001", "Exemplu SRL", 100); let i = try venit(&e, z, "TC 0001", "Exemplu SRL", 100); e.altaPlata(i); e.suntDoua(i)
            XCTAssertTrue(e.copiiDeSters { _ in false }.isEmpty); XCTAssertTrue(e.dublate.isEmpty); XCTAssertTrue(e.verifica(azi: azi.plus(1)).isEmpty); XCTAssertEqual(e.situatie(an: 2027).venitBrut, .lei(200))
        }
    }
    /// După o copie restaurată, o operațiune nouă nu primește numărul, deci nici documentul, uneia dispărute.
    func testNumereDupaCopie() throws {
        var copie = gol(); _ = try venit(&copie, azi, "F 1", "Unu", 10); var acum = copie; _ = try venit(&acum, azi, "F 2", "Doi", 20); _ = try venit(&acum, azi, "F 3", "Trei", 30); try acum.sterge(3)
        func nou(_ e: Evidenta) throws -> Int { var e = e; return try venit(&e, azi, "F 9", "Nou", 5) }
        func cu(_ e: Evidenta, _ f: (inout Evidenta) -> Void) -> Evidenta { var e = e; f(&e); return e }
        XCTAssertEqual(try nou(copie), 2); XCTAssertEqual(try nou(cu(copie) { $0.puneInLocul(acum) }), 4)
        XCTAssertEqual(try nou(cu(copie) { $0.numereDupa(documente: [1, 7]) }), 8); XCTAssertEqual(try nou(cu(copie) { $0.numereDupa(documente: [1]) }), 2); XCTAssertEqual(try nou(cu(copie) { $0.numereDupa(documente: []) }), 2); XCTAssertEqual(try nou(cu(acum) { $0.numereDupa(documente: [3]) }), 4)
    }
}
