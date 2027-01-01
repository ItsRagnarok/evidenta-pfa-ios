import XCTest
@testable import EvidentaCore

final class VerificareTests: XCTestCase {
    private var e = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real))
    private let azi = Zi(2027, 1, 1)
    private func p(_ z: Zi, _ d: String, _ n: String, _ s: Int64, _ o: Origine = .romania, _ c: Categorie = .servicii) throws -> Int { try e.plata(data: z, document: d, explicatie: n, suma: Bani(s), mod: .banca, categorie: c, origine: o) }
    private func bon(_ l: String...) -> BonCitit { BonCitit(linii: l) }

    func testZiuaPlatiiDinDocument() throws {
        let a = try p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974)
        let c = bon("FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Furnizor Client", "Proiecte Exemplu SRL Ana Marin", "CUI RO1590082 CNP 1900101000000", "Total 19,74 RON")
        XCTAssertTrue(c.peCNP); XCTAssertFalse(bon("Proiecte Exemplu SRL", "CUI RO1590082", "Client Ana Marin PFA", "CUI RO14399840 CNP 1900101000000").peCNP); XCTAssertFalse(bon("Proiecte Exemplu SRL", "CUI RO1590082", "CNP:").peCNP)
        let l = e.verifica(azi: azi, citite: [a: c]); XCTAssertEqual(l.map(\.fel), [.ziuaPlatii, .peCNP])
        XCTAssertEqual(l[0].text, "Proiecte Exemplu SRL, FF-431000, 19,74 lei, din 10 decembrie 2026. Pe document scrie că ai plătit pe 1 ianuarie 2027. Se scade în 2027, nu în 2026."); XCTAssertEqual(l[0].butoane.map(\.text), ["Mut-o pe 1 ianuarie 2027", "E bine așa"])
        XCTAssertNil(e.atentie(l[0].butoane[0].ce, azi: azi)); try e.repara(l[0].butoane[0].ce); try e.repara(l[1].butoane[1].ce)
        XCTAssertEqual(e.registru.operatiuni[0].data, azi); XCTAssertEqual(e.situatie(an: 2026).venitNet, .zero); XCTAssertEqual(e.situatie(an: 2027).venitNet, Bani(-1_974)); XCTAssertTrue(e.verifica(azi: azi, citite: [a: c]).isEmpty)
    }
    func testLunaInchisaSiDeclaratia() throws {
        let a = try p(Zi(2025, 12, 20), "A 100", "Exemplu Echipamente SRL", 600_000, .romania, .echipament), b = try p(Zi(2025, 11, 3), "B 200", "Exemplu Hartie SRL", 5_000), b2 = try p(Zi(2026, 2, 3), "B-200", "Exemplu Hartie SRL", 5_000)
        e.inchideLuna(an: 2026, luna: 6); let d = Zi(2026, 1, 5)
        XCTAssertEqual(e.verifica(azi: azi).map(\.cheie), ["repetata-\(b)-\(b2)", "d212-2025"])
        XCTAssertEqual(e.atentie(.muta(a, d), azi: azi), "Luna decembrie 2025 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini. Dacă ai depus deja declarația pe 2025, depui una rectificativă, fiindcă sumele se schimbă.")
        try e.repara(.muta(a, d)); XCTAssertEqual(e.mijloaceFixe[0].pusInFunctiune, d); XCTAssertTrue(e.registru.esteInchisa(an: 2025, luna: 11)); XCTAssertFalse(e.registru.esteInchisa(an: 2025, luna: 12))
        let l = e.verifica(azi: azi); try e.repara(l[0].butoane[0].ce); XCTAssertFalse(e.registru.operatiuni.contains { $0.id == b }); try e.repara(l[1].butoane[0].ce); XCTAssertTrue(e.verifica(azi: azi).isEmpty)
        // Un fișier vechi, fără bifele de verificare, se citește; cel nou le ține minte.
        e.marcheazaVerificat("x"); let x = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)); XCTAssertTrue(x.eVerificat("x"))
    }
    /// „Sunt două plăți” rămâne valabil și după ce luna se deschide din nou: a doua nu se șterge singură.
    func testDouaPlatiLaFel() throws {
        let a = try p(Zi(2026, 10, 5), "D 400", "Exemplu Chirii SRL", 90_000), b = try p(Zi(2026, 10, 5), "D 400", "Exemplu Chirii SRL", 90_000); e.inchideLuna(an: 2026, luna: 10)
        let l = e.verifica(azi: azi); XCTAssertEqual(l.map(\.cheie), ["copie-\(b)"]); XCTAssertEqual(l[0].butoane[1].text, "Sunt două plăți"); var spus = e; try spus.repara(l[0].butoane[1].ce)
        XCTAssertTrue(spus.verifica(azi: azi).isEmpty); spus.redeschideLuna(an: 2026, luna: 10); XCTAssertTrue(spus.copiiDeSters { _ in false }.isEmpty); XCTAssertTrue(spus.copiiDeSters { $0 == b }.isEmpty)
        XCTAssertTrue(e.copiiDeSters { _ in false }.isEmpty); e.redeschideLuna(an: 2026, luna: 10); XCTAssertEqual(e.copiiDeSters { _ in false }.map(\.id), [b]); XCTAssertEqual(e.copiiDeSters { $0 == b }.map(\.id), [a])
    }
    func testDeVerificat() throws {
        let a = try p(Zi(2026, 12, 22), "C 300", "Exemplu Papetarie SRL", 12_100), s = try p(Zi(2026, 12, 21), "IE-1", "Exemplu Limited", 20_000, .ue, .software), n = try p(Zi(2026, 10, 22), "C 301", "Exemplu Papetarie SRL", 12_100)
        let c = bon("FACTURA nr. C 300", "Exemplu Papetarie SRL", "Data 22.12.2026", "Total de plată 121,50 lei")
        XCTAssertEqual(e.verifica(azi: azi, citite: [a: c, s: bon("Invoice IE-1", "Date of issue December 21, 2026", "Total €40.00"), n: bon("FACTURA", "Data 22.10.2026", "TOTAL 121,00 lei")]).map(\.cheie), ["suma-\(a)-12100-12150", "nesigura-\(a)-2026-12-22", "nesigura-\(s)-2026-12-21"])
        // Mutarea unei facturi din străinătate ține data facturii pentru D301.
        try e.repara(.muta(s, azi)); XCTAssertEqual(e.registru.operatiuni[1].dataFactura, Zi(2026, 12, 21)); XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 12).randuri.count, 1)
        XCTAssertEqual(e.registru.dublura(plata: true, document: "C 300", nume: "Exemplu Papetarie SRL", suma: Bani(12_100), data: azi)?.butonMuta(azi), "Mut-o pe 1 ianuarie 2027")
    }
}
