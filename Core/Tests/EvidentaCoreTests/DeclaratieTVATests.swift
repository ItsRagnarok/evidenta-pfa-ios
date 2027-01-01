import XCTest
@testable import EvidentaCore

/// Aceleași cazuri ca DeclaratieTVATest din Kotlin. Furnizori și cursuri inventate.
final class DeclaratieTVATests: XCTestCase {
    private let irlanda = Valuta(suma: Bani(5_400), moneda: "EUR", curs: 51_000), sua = Valuta(suma: Bani(2_000), moneda: "USD", curs: 44_000)
    private func gol() -> Evidenta { Evidenta(nume: "Ana Exemplu PFA", profil: .init(forma: .pfa, regim: .real)) }
    @discardableResult
    private func ia(_ e: inout Evidenta, _ zi: Int, _ doc: String, _ suma: Int64, _ o: Origine, _ v: Valuta? = nil, tva: Int64? = nil, nume: String = "Exemplu Ltd") throws -> Int {
        try e.plata(data: Zi(2026, 12, zi), document: doc, explicatie: nume, suma: Bani(suma), mod: .banca, categorie: .software, origine: o, valuta: v, tvaFactura: tva.map { Bani($0) })
    }
    private func eroare(_ f: EroareRegistru, _ x: () throws -> Void) { XCTAssertThrowsError(try x()) { XCTAssertEqual($0 as? EroareRegistru, f) } }

    func testExempluANAF() throws {
        var e = gol(); try ia(&e, 10, "FACT-IE-001", 27_540, .ue, irlanda); try ia(&e, 15, "INV-US-002", 8_800, .afaraUE, sua); try ia(&e, 16, "RO-1", 99_900, .romania)
        let d = e.declaratiaTVA(an: 2026, luna: 12)
        XCTAssertEqual(d.randuri.map(\.sectiuni), ["4 și 4.1", "4"]); XCTAssertEqual(d.randuri.map(\.baza), [.lei(275), .lei(88)]); XCTAssertEqual(d.randuri.map(\.tva.valoare), [5_775, 1_848])
        XCTAssertEqual(d.dePlatit, Bani(7_623)); XCTAssertEqual(d.textSuma, "76,23 lei"); XCTAssertNil(d.minim); XCTAssertNil(d.maxim); XCTAssertEqual(d.randuriUE.map(\.document), ["FACT-IE-001"])
        let c = d.randuri[0].casute()
        XCTAssertEqual(c.map(\.nume), ["Număr document", "Data document", "Valoare în valută", "Tip valută", "Curs valutar", "Bază de impozitare", "TVA datorat"]); XCTAssertEqual(c.map(\.valoare), ["FACT-IE-001", "10/12/2026", "54,00", "EUR", "5,1000", "275", "57,75"])
        XCTAssertNil(e.intrebareANAF(an: 2026, luna: 12)); XCTAssertNil(e.mesajFurnizor(d.randuri[0])); XCTAssertTrue(e.declaratiaTVA(an: 2026, luna: 11).randuri.isEmpty); XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 11).textSuma, "0 lei")
    }
    func testRotunjiri() throws {
        func baza(_ suma: Int64, _ v: Valuta?) throws -> RandTVA { var e = gol(); try ia(&e, 1, "A", suma, .ue, v); return e.declaratiaTVA(an: 2026, luna: 12).randuri[0] }
        // 1,00 × 5,4950 = 5,495: o singură rotunjire, la 5 lei, nu întâi la ban și apoi la 6.
        XCTAssertEqual(try baza(550, Valuta(suma: Bani(100), moneda: "EUR", curs: 54_950)).baza, .lei(5)); XCTAssertEqual(try baza(550, Valuta(suma: Bani(100), moneda: "EUR", curs: 55_000)).baza, .lei(6))
        let l = try baza(12_350, nil); XCTAssertEqual(l.moneda, "RON"); XCTAssertEqual(l.textCurs, "1,0000"); XCTAssertEqual(l.suma, Bani(12_350)); XCTAssertEqual(l.baza, .lei(124)); XCTAssertEqual(l.tva, Bani(2_604))
        // Forintul e cotat la 100 de unități: în formular se trece suma în lei.
        let h = try baza(13_456, Valuta(suma: Bani(1_000_000), moneda: "HUF", curs: 13_456, unitati: 100)); XCTAssertEqual(h.moneda, "RON"); XCTAssertEqual(h.suma, Bani(13_456)); XCTAssertEqual(h.baza, .lei(135))
        XCTAssertEqual(try baza(123_450, nil).casute()[2].valoare, "1234,50")
    }
    func testFacturaCuTVA() throws {
        // 121 EUR, din care 21 EUR TVA, la 5,1000.
        var e = gol(); e.firma = Firma(cui: "12345674", denumire: "ANA EXEMPLU PFA", regCom: "", adresa: "", caen: "", deLa: "")
        try ia(&e, 10, "F-1", 61_710, .ue, Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000), tva: 10_710); try ia(&e, 12, "F-2", 10_000, .afaraUE, tva: 1_000, nume: "Sample Inc")
        let d = e.declaratiaTVA(an: 2026, luna: 12), a = d.randuri[0], b = d.randuri[1]
        XCTAssertEqual(a.faraTVA, ValoriTVA(suma: Bani(10_000), baza: .lei(510), tva: Bani(10_710))); XCTAssertEqual(a.baza, .lei(617)); XCTAssertEqual(a.tva, Bani(12_957)); XCTAssertEqual(a.tvaFurnizor, Bani(2_100))
        XCTAssertEqual(b.faraTVA, ValoriTVA(suma: Bani(9_000), baza: .lei(90), tva: Bani(1_890))); XCTAssertEqual(b.tva, Bani(2_100))
        XCTAssertEqual(d.minim, Bani(12_600)); XCTAssertEqual(d.maxim, Bani(15_057)); XCTAssertEqual(d.dePlatit, d.maxim); XCTAssertEqual(d.textSuma, "între 126 și 150,57 lei")
        XCTAssertEqual(a.casute(faraTVAulFurnizorului: true).dropFirst(2).map(\.valoare), ["100,00", "EUR", "5,1000", "510", "107,10"]); XCTAssertEqual(a.casute()[2].valoare, "121,00")
        XCTAssertEqual(e.intrebareANAF(an: 2026, luna: 12), """
            Bună ziua,

            Activitatea mea (PFA) nu este înregistrată în scopuri de TVA. În decembrie 2026 am cumpărat servicii din străinătate, iar pe factură era deja TVA:
            - Exemplu Ltd, din UE: factura F-1 din 10 decembrie 2026, 121,00 EUR, din care TVA 21,00 EUR
            - Sample Inc, din afara UE: factura F-2 din 12 decembrie 2026, 100,00 RON, din care TVA 10,00 RON

            Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?
            Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.

            Vă mulțumesc,
            ANA EXEMPLU PFA, CUI 12345674
            """)
        XCTAssertEqual(e.mesajFurnizor(a), """
            Hello,

            Invoice F-1, dated 2026-12-10, includes 21.00 EUR of VAT.
            I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).
            Please send me a corrected invoice without VAT and refund the VAT I paid.

            My EU VAT number: [scrie aici codul tău special de TVA]

            Thank you,
            ANA EXEMPLU PFA
            """)
        XCTAssertEqual(e.mesajFurnizor(b)?.contains("My Romanian tax number: 12345674"), true)
    }
    func testAdaugareModificareStornare() throws {
        var e = gol(); let id = try ia(&e, 10, "F-1", 61_710, .ue, irlanda, tva: 10_710)
        func o(_ e: Evidenta, _ id: Int) throws -> Operatiune { try XCTUnwrap(e.registru.operatiuni.first { $0.id == id }) }
        // Nu schimbă cheltuiala: din registru se scade tot ce s-a plătit.
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, Bani(61_710))
        func m(_ og: Origine, _ v: Valuta?, _ t: Int64?) throws -> Evidenta { var x = e; try x.modificaPlata(id, data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: og, valuta: v, tvaFactura: t.map { Bani($0) }); return x }
        e = try m(.ue, sua, 0); XCTAssertEqual(try o(e, id).valuta, sua); XCTAssertNil(try o(e, id).tvaFactura)
        for t: Int64 in [61_710, -1] { eroare(.tvaInvalid) { _ = try m(.ue, nil, t) } }; eroare(.sumaInvalida) { _ = try m(.ue, Valuta(suma: Bani(1), moneda: "EUR", curs: 0), nil) }
        let r = try o(m(.romania, sua, 99_999), id); XCTAssertNil(r.valuta); XCTAssertNil(r.tvaFactura)
        e = try m(.ue, irlanda, 500); let ids = try e.storneaza(id, data: Zi(2026, 12, 20), motiv: "x"), s = try o(e, ids); XCTAssertNil(s.valuta); XCTAssertNil(s.tvaFactura)
        XCTAssertTrue(e.declaratiaTVA(an: 2026, luna: 12).randuri.isEmpty)
    }
    private func fisier(_ extra: String = "") -> String {
        let o = #"{"id":1,"data":{"an":2026,"luna":12,"zi":10},"document":"F-1","explicatie":"Exemplu Ltd","suma":{"valoare":61710},"mod":"banca","fel":{"cheltuiala":{"_0":{"integral":{}}}},"categorie":"software","origine":"ue"\#(extra)}"#
        return #"{"versiune":1,"nume":"Ana","profil":{"forma":"pfa","regim":"real"},"persoana":{"salarii":{"valoare":0},"pensionar":false,"elev":false,"sistemPropriuDePensii":false,"cassPasivLaMinim":false,"alteVenituriIndependente":{"valoare":0}},"norme":{},"pierderi":[],"registru":{"operatiuni":[\#(o)]},"mijloaceFixe":[],"blocare":false}"#
    }
    private func citeste(_ s: String) throws -> Evidenta { try JSONDecoder().decode(Evidenta.self, from: Data(s.utf8)) }
    private func dict(_ d: Data) throws -> NSDictionary { try XCTUnwrap(JSONSerialization.jsonObject(with: d) as? NSDictionary) }
    func testFisierVechiNeschimbat() throws { let e = try citeste(fisier()); XCTAssertNil(e.registru.operatiuni[0].valuta); XCTAssertEqual(try dict(JSONEncoder().encode(e)), try dict(Data(fisier().utf8))) }
    func testFisierNouNeschimbat() throws {
        let s = fisier(#","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":1},"tvaFactura":{"valoare":10710}"#), e = try citeste(s)
        XCTAssertEqual(e.registru.operatiuni[0].valuta, Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000)); XCTAssertEqual(e.registru.operatiuni[0].tvaFactura, Bani(10_710)); XCTAssertEqual(try dict(JSONEncoder().encode(e)), try dict(Data(s.utf8)))
        // Valori fără sens într-un fișier: se citește, iar declarația folosește suma în lei.
        let r = try citeste(fisier(#","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":0},"tvaFactura":{"valoare":99999}"#)).declaratiaTVA(an: 2026, luna: 12).randuri[0]; XCTAssertEqual(r.moneda, "RON"); XCTAssertNil(r.faraTVA)
    }
}
