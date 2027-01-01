import XCTest
@testable import EvidentaCore

/// Ce a găsit controlul de la sfârșit de an. Aceleași teste sunt în Kotlin, în ReparatiiTest.
final class ReparatiiTests: XCTestCase {
    private let azi = Zi(2027, 1, 1)
    private func gol(_ f: Forma = .pfa, _ r: Regim = .real) -> Evidenta { Evidenta(nume: "Ana Marin PFA", profil: .init(forma: f, regim: r)) }
    private func plata(_ e: inout Evidenta, _ z: Zi, _ d: String, _ n: String, _ s: Int64, _ c: Categorie = .servicii, sursa: String? = nil) throws -> Int { try e.plata(data: z, document: d, explicatie: n, suma: Bani(s), mod: .banca, categorie: c, sursa: sursa) }

    /// „Sunt două plăți” ține și după ce luna se redeschide, și după ce cele două ajung în aceeași zi.
    func testDouaPlatiConfirmate() throws {
        var e = gol(); for _ in 1...2 { _ = try plata(&e, Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000) }
        XCTAssertEqual(e.copiiDeSters { _ in false }.map(\.id), [2]); let p = e.verifica(azi: azi)[0]; XCTAssertEqual(p.butoane.map(\.text), ["Șterge copia", "Sunt două plăți"]); try e.repara(p.butoane[1].ce)
        XCTAssertTrue(e.dublate.isEmpty); XCTAssertTrue(e.copiiDeSters { _ in false }.isEmpty); XCTAssertTrue(e.copiiDeSters { $0 == 2 }.isEmpty); XCTAssertTrue(e.verifica(azi: azi).isEmpty)
        // A treia e tot o copie și se șterge numai ea.
        _ = try plata(&e, Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000); XCTAssertEqual(e.copiiDeSters { _ in false }.map(\.id), [3])
        var r = gol(); _ = try plata(&r, Zi(2026, 3, 5), "R 1", "Rate SRL", 1_000); let b = try plata(&r, Zi(2026, 4, 5), "R 1", "Rate SRL", 1_000)
        XCTAssertEqual(r.verifica(azi: azi).map(\.cheie), ["repetata-1-2"]); try r.repara(.bine("repetata-1-2")); try r.repara(.muta(b, Zi(2026, 3, 5))); XCTAssertTrue(r.copiiDeSters { _ in false }.isEmpty)
    }
    /// La modificare nu se poate spune că nu se mai adaugă. Omul confirmă și rămân amândouă, oricare ar fi cea modificată.
    func testModificataLaFel() throws {
        var e = gol(); let a = try plata(&e, Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000); _ = try plata(&e, Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000)
        let d = try XCTUnwrap(e.registru.dublura(plata: true, document: "B 200", nume: "Parcare SRL", suma: Bani(1_000), data: Zi(2026, 3, 5), fara: a))
        XCTAssertEqual(d.textLaModificare, "Ai deja plata B 200, de 10,00 lei, din 5 martie 2026. Dacă salvezi așa, rămân două la fel și se socotesc amândouă."); XCTAssertEqual(d.butonDoua, "Sunt două plăți")
        e.suntDoua(a); XCTAssertTrue(e.copiiDeSters { _ in false }.isEmpty); XCTAssertTrue(e.dublate.isEmpty)
    }
    /// Plata din extras și factura ei fotografiată apoi: se întreabă la adăugare, iar cea scăpată o găsește verificarea.
    func testPlataDinExtras() throws {
        var e = gol(); let b = try plata(&e, Zi(2026, 12, 12), "Extras 12.2026", "PROIECTE EXEMPLU", 1_974, sursa: "banca:1")
        func d(_ n: String, _ s: Int64, _ z: Zi, _ v: Valuta? = nil, are: Bool = false) -> Int? { e.registru.dinExtras(nume: n, suma: Bani(s), data: z, valuta: v) { _ in are }?.operatiune.id }
        XCTAssertEqual(d("Proiecte Exemplu SRL", 1_974, Zi(2026, 12, 12)), b); XCTAssertEqual(d("Alt nume", 1_974, Zi(2026, 11, 11)), b); XCTAssertEqual(d("Proiecte Exemplu SRL", 1_974, Zi(2026, 12, 17)), b)
        XCTAssertNil(d("Proiecte Exemplu SRL", 1_974, Zi(2026, 11, 10))); XCTAssertNil(d("Proiecte Exemplu SRL", 1_974, Zi(2026, 12, 18))); XCTAssertNil(d("Proiecte Exemplu SRL", 1_975, Zi(2026, 12, 12))); XCTAssertNil(d("Proiecte Exemplu SRL", 1_974, Zi(2026, 12, 12), are: true))
        // În valută, cursul băncii e altul: numele trebuie să fie același.
        let v = Valuta(suma: Bani(380), moneda: "EUR", curs: 51_000); XCTAssertEqual(d("Proiecte Exemplu Ltd", 1_938, Zi(2026, 12, 12), v), b); XCTAssertNil(d("Alt nume", 1_938, Zi(2026, 12, 12), v))
        let x = try XCTUnwrap(e.registru.dinExtras(nume: "", suma: Bani(1_974), data: azi.plus(-20)) { _ in false }); XCTAssertEqual(x.titlu, "E plata din extras?"); XCTAssertEqual(x.text, "Ai deja în registru o plată din extras: PROIECTE EXEMPLU, 19,74 lei, din 12 decembrie 2026, fără factură. Dacă e aceeași, pun factura la ea, ca să nu se socotească de două ori.")
        // Cu numele la fel e prima, chiar dacă alta e mai aproape.
        var m = e; _ = try plata(&m, Zi(2026, 12, 5), "Extras 12.2026", "ALTCINEVA", 1_974, sursa: "banca:2"); XCTAssertEqual(m.registru.dinExtras(nume: "Proiecte Exemplu SRL", suma: Bani(1_974), data: Zi(2026, 12, 4)) { _ in false }?.operatiune.id, b)
        var p = e; try p.puneFactura(la: b, document: "FF-431000", explicatie: "Proiecte Exemplu SRL"); let o = p.registru.operatiuni[0]
        XCTAssertEqual([o.document, o.explicatie, o.sursa], ["FF-431000", "Proiecte Exemplu SRL", "banca:1"]); XCTAssertEqual(o.data, Zi(2026, 12, 12)); XCTAssertEqual(o.categorie, .servicii); XCTAssertFalse(o.cereFactura); XCTAssertEqual(p.situatie(an: 2026).cheltuieliDeductibile, Bani(1_974))

        // Pusă a doua oară: rămâne cea cu factura, cu ziua și cheia din bancă.
        let s = try plata(&e, Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); let l = e.verifica(azi: azi, areDocument: { $0 == s }); XCTAssertEqual(l.map(\.cheie), ["extras-\(b)-\(s)"])
        XCTAssertEqual(l[0].text, "Proiecte Exemplu SRL, FF-431000, 19,74 lei, din 10 decembrie 2026. Din extras: PROIECTE EXEMPLU, 19,74 lei, din 12 decembrie 2026. Dacă e aceeași plată, se socotește de două ori."); XCTAssertEqual(l[0].butoane.map(\.text), ["E aceeași, șterge-o pe cea din extras", "Sunt două plăți"])
        // Documentul pus doar la cea din extras nu se pierde.
        XCTAssertFalse(e.verifica(azi: azi, areDocument: { $0 == b }).contains { $0.fel == .dinExtras })
        var f = e; f.inchideLuna(an: 2026, luna: 12); XCTAssertNotNil(f.atentie(l[0].butoane[0].ce, azi: azi)); try f.repara(l[0].butoane[0].ce); let u = f.registru.operatiuni
        XCTAssertEqual(u.map(\.id), [s]); XCTAssertEqual(u[0].data, Zi(2026, 12, 12)); XCTAssertEqual(u[0].sursa, "banca:1"); XCTAssertEqual(u[0].document, "FF-431000"); XCTAssertEqual(f.situatie(an: 2026).cheltuieliDeductibile, Bani(1_974)); XCTAssertTrue(f.verifica(azi: azi).isEmpty)
        try e.repara(l[0].butoane[1].ce); XCTAssertEqual(e.verifica(azi: azi, areDocument: { $0 == s }).map(\.cheie), ["document-\(b)"])
    }
    /// „E bine așa” la „Lipsește factura” ține peste tot. Plățile vechi fără factură rămân în listă până le rezolvă omul.
    func testFaraFactura() throws {
        var e = gol(); for (n, z) in [Zi(2025, 11, 3), Zi(2026, 12, 3)].enumerated() { _ = try plata(&e, z, "Extras 11.2025", "Exemplu \(n)", 1_000 + Int64(n), sursa: "banca:\(n)") }
        func lipsa() -> [Int] { e.registru.operatiuni.filter { e.lipsesteFactura($0) { _ in false } }.map(\.id) }
        func lista() -> [Int] { FacturiSiPlati(registru: e.registru, facturi: [], primite: [], azi: azi, bineAsa: { e.eVerificat("document-\($0)") }) { _ in false }.platiFara.map(\.id).sorted() }
        XCTAssertEqual(lipsa(), [1, 2]); XCTAssertEqual(lista(), [1, 2]); try e.repara(.bine("document-1")); XCTAssertEqual(lipsa(), [2]); XCTAssertEqual(lista(), [2])
        try e.repara(.bine("document-2")); XCTAssertTrue(FacturiSiPlati(registru: e.registru, facturi: [], primite: [], azi: azi, bineAsa: { e.eVerificat("document-\($0)") }) { _ in false }.totulSePotriveste)
    }
    /// Trecerea la sistem real din 2027 nu atinge anul 2026, care se declară abia în mai.
    func testImpozitareaPeAni() throws {
        var e = gol(.pfa, .norma); e.norme[2026] = .lei(52_000); try e.incasare(data: Zi(2026, 5, 5), document: "F1", explicatie: "Client", suma: .lei(100_000), mod: .banca); XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(22_550))
        e.schimbaRegimul(.real, din: 2027); XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(22_550)); XCTAssertEqual([2025, 2026, 2027, 2028].map { e.regim(an: $0) }, [.norma, .norma, .real, .real]); XCTAssertEqual(e.profil.regim, .real)
        XCTAssertEqual(e.randuriEvidentaFiscala(an: 2026).count, 1); XCTAssertNil(e.taxeleCu(an: 2026, inPlus: .lei(1))); XCTAssertFalse(e.termene(anVenit: 2026).contains { $0.fel == .inventar }); XCTAssertTrue(e.termene(anVenit: 2027).contains { $0.fel == .inventar })
        let t = try XCTUnwrap(e.trecere); XCTAssertEqual(t.din, 2027); XCTAssertEqual(t.inainte, .norma)
        let d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)); XCTAssertEqual(d.taxe(an: 2026)?.total, .lei(22_550)); XCTAssertEqual(d.regim(an: 2027), .real)
        // Se mută doar anul trecerii, înainte sau înapoi.
        var m = e; m.schimbaRegimul(.real, din: 2026); XCTAssertEqual([2025, 2026].map { m.regim(an: $0) }, [.norma, .real]); m.schimbaRegimul(.real, din: 2028); XCTAssertEqual([2025, 2026, 2027, 2028].map { m.regim(an: $0) }, [.norma, .norma, .norma, .real])
        // Răzgândit, sau ales greșit de la început.
        m = e; m.schimbaRegimul(.norma, din: 2027); XCTAssertNil(m.trecere); XCTAssertEqual(m.regim(an: 2028), .norma); m = e; m.schimbaRegimul(.real, din: nil); XCTAssertNil(m.trecere); XCTAssertEqual(m.regim(an: 2026), .real)
        m = e; m.schimbaRegimul(.norma, din: 2029); XCTAssertEqual([2026, 2027, 2028, 2029].map { m.regim(an: $0) }, [.norma, .real, .real, .norma])
        // O evidență veche nu are istoricul și se citește ca înainte.
        let veche = try JSONEncoder().encode(gol()); XCTAssertFalse(String(decoding: veche, as: UTF8.self).contains("regimPana")); XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: veche).regim(an: 2020), .real)
    }
    /// Inventarul pe anul încheiat se face în ianuarie, deci rămâne până la Declarația unică.
    func testInventarulDupaAnulNou() throws {
        var e = gol(); func chei(_ z: Zi) -> [String] { e.termeneDeAratat(azi: z).map(\.cheie).filter { $0.hasPrefix("inventar") } }
        XCTAssertEqual(chei(azi), ["inventar-2027-12-31"], "fără nimic în 2026 nu e nimic de inventariat"); try e.incasare(data: Zi(2026, 5, 5), document: "F1", explicatie: "Client", suma: .lei(100), mod: .banca)
        XCTAssertEqual(chei(azi), ["inventar-2026-12-31", "inventar-2027-12-31"]); XCTAssertEqual(chei(Zi(2027, 5, 25)).count, 2); XCTAssertEqual(chei(Zi(2027, 5, 26)), ["inventar-2027-12-31"])
        e.bifeaza(e.termeneDeAratat(azi: azi)[0], gata: true); XCTAssertEqual(chei(azi), ["inventar-2027-12-31"])
    }
    func testAnulDeDeclarat() throws {
        var e = gol(); XCTAssertEqual(e.anDeDeclarat(azi: azi), 2027); try e.incasare(data: Zi(2026, 5, 5), document: "F1", explicatie: "Client", suma: .lei(100), mod: .banca)
        XCTAssertEqual(e.anDeDeclarat(azi: azi), 2026); XCTAssertEqual(e.anDeDeclarat(azi: Zi(2027, 5, 25)), 2026); XCTAssertEqual(e.anDeDeclarat(azi: Zi(2027, 5, 26)), 2027); XCTAssertEqual(e.anDeDeclarat(azi: Zi(2026, 12, 31)), 2026)
        e.bifeaza(Termen(fel: .d212, data: Zi(2027, 5, 25)), gata: true); XCTAssertEqual(e.anDeDeclarat(azi: azi), 2027)
    }
    func testCeRamaneLaIF() throws {
        var e = gol(.if); e.cota = 50; try e.incasare(data: Zi(2026, 5, 5), document: "F1", explicatie: "Client", suma: .lei(200_000), mod: .banca); XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(40_870)); XCTAssertEqual(e.ramas(an: 2026), .lei(59_130))
        var p = gol(); try p.incasare(data: Zi(2026, 5, 5), document: "F1", explicatie: "Client", suma: .lei(120_000), mod: .banca); XCTAssertEqual(p.ramas(an: 2026), p.situatie(an: 2026).venitNet - (p.taxe(an: 2026)?.total ?? .zero))
    }
    func testStareaD301() throws {
        var e = gol(); let id = try e.plata(data: Zi(2026, 12, 19), document: "SW-1", explicatie: "Exemplu Ltd", suma: .lei(100), mod: .banca, categorie: .software, origine: .ue), o = e.registru.operatiuni[0]
        XCTAssertEqual(e.stareD301(o, azi: azi), .pana(Zi(2027, 1, 25))); XCTAssertEqual(e.stareD301(o, azi: Zi(2027, 1, 26)), .trecut); XCTAssertNil(e.stareD301(o, azi: Zi(2027, 12, 1)))
        var f = e; f.bifeaza(Termen(fel: .d301, data: Zi(2027, 1, 25)), gata: true); XCTAssertEqual(f.stareD301(o, azi: Zi(2027, 12, 1)), .depusa); try e.storneaza(id, data: azi, motiv: "x"); XCTAssertNil(e.stareD301(o, azi: azi))
    }
    /// Luna de acum nu se închide, iar una închisă se deschide din nou.
    func testLunaSeDeschideDinNou() throws {
        var e = gol(); _ = try plata(&e, Zi(2026, 12, 5), "B 1", "Exemplu", 100); XCTAssertTrue(e.sePoateInchide(an: 2026, luna: 12, azi: azi)); XCTAssertFalse(e.sePoateInchide(an: 2027, luna: 1, azi: azi)); XCTAssertFalse(e.sePoateInchide(an: 2027, luna: 2, azi: azi))
        e.inchideLuna(an: 2027, luna: 1); XCTAssertFalse(e.sePoateInchide(an: 2026, luna: 12, azi: azi)); XCTAssertThrowsError(try e.incasare(data: azi, document: "F", explicatie: "C", suma: .lei(1), mod: .banca))
        XCTAssertEqual(e.atentieDeschidere(an: 2027, luna: 1, azi: azi), "Luna ianuarie 2027 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini.")
        e.redeschideLuna(an: 2027, luna: 1); try e.incasare(data: azi, document: "F", explicatie: "C", suma: .lei(1), mod: .banca); XCTAssertTrue(e.registru.esteInchisa(an: 2026, luna: 12))
        XCTAssertTrue(e.atentieDeschidere(an: 2025, luna: 12, azi: azi)?.contains("Dacă ai depus deja declarația pe 2025") == true)
    }
}
