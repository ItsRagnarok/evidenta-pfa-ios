import XCTest
@testable import EvidentaCore

/// Un curs inventat, citit ca de la BNR, din 9 decembrie 2026 dacă nu se dă altă zi.
func curs(_ c: Int64, _ unitati: Int64 = 1, _ zi: Zi = Zi(2026, 12, 9), oficial: Bool = true) -> CursBNR {
    let z = String(c % 10_000), x = "\(c / 10_000)." + String(repeating: "0", count: 4 - z.count) + z
    return oficial ? CursBNR(xml: "<Cube date=\"\(zi.iso)\"><Rate currency=\"AAA\" multiplier=\"\(unitati)\">\(x)</Rate></Cube>", moneda: "AAA", pana: zi)! : CursBNR(bce: "<Cube time='\(zi.iso)'><Cube currency='RON' rate='\(x)'/></Cube>", moneda: "EUR", pana: zi)!
}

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
        let c = d.randuri[0].casuteAlese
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
        XCTAssertEqual(try baza(123_450, nil).casuteAlese[2].valoare, "1234,50")
    }
    func testFacturaCuTVA() throws {
        // 121 EUR, din care 21 EUR TVA, la 5,1000.
        var e = gol(); e.firma = Firma(cui: "12345674", denumire: "ANA EXEMPLU PFA", regCom: "", adresa: "", caen: "", deLa: "")
        try ia(&e, 10, "F-1", 61_710, .ue, Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000), tva: 10_710); try ia(&e, 12, "F-2", 10_000, .afaraUE, tva: 1_000, nume: "Sample Inc")
        let d = e.declaratiaTVA(an: 2026, luna: 12), a = d.randuri[0], b = d.randuri[1]
        XCTAssertEqual(a.faraTVA, ValoriTVA(suma: Bani(10_000), baza: .lei(510), tva: Bani(10_710))); XCTAssertEqual(a.baza, .lei(617)); XCTAssertEqual(a.tva, Bani(12_957)); XCTAssertEqual(a.tvaInValuta, Bani(2_100)); XCTAssertNil(b.tvaInValuta)
        XCTAssertEqual(b.faraTVA, ValoriTVA(suma: Bani(9_000), baza: .lei(90), tva: Bani(1_890))); XCTAssertEqual(b.tva, Bani(2_100))
        XCTAssertEqual(d.minim, Bani(12_600)); XCTAssertEqual(d.maxim, Bani(15_057)); XCTAssertEqual(d.dePlatit, d.maxim); XCTAssertEqual(d.textSuma, "între 126 și 150,57 lei")
        XCTAssertEqual(a.casute(faraTVAulFurnizorului: true).dropFirst(2).map(\.valoare), ["100,00", "EUR", "5,1000", "510", "107,10"]); XCTAssertEqual(a.casute(faraTVAulFurnizorului: false)[2].valoare, "121,00")
        XCTAssertEqual(e.intrebareANAF(an: 2026, luna: 12), """
            Bună ziua,

            Activitatea mea (PFA) nu este înregistrată în scopuri de TVA. În decembrie 2026 am cumpărat servicii din străinătate, iar pe factură era deja TVA:
            - Exemplu Ltd, din UE: factura F-1 din 10 decembrie 2026, 121,00 EUR, din care TVA 21,00 EUR
            - Sample Inc, din afara UE: factura F-2 din 12 decembrie 2026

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
        XCTAssertEqual(e.mesajFurnizor(b)?.contains("My Romanian tax number: 12345674"), true); XCTAssertEqual(e.mesajFurnizor(b)?.contains("Invoice F-2, dated 2026-12-12, includes VAT."), true)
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
    private func strain(_ e: Evidenta, _ data: Zi, _ factura: Zi?, _ doc: String = "F-1", _ o: Origine = .ue, c: Categorie = .software, v: Valuta? = nil, tva: Int64? = nil) throws -> Evidenta {
        var x = e; try x.plata(data: data, document: doc, explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: c, origine: o, valuta: v, tvaFactura: tva.map { Bani($0) }, dataFactura: factura); return x
    }
    func testDataFacturii() throws {
        // Factura din 30 decembrie, plătită pe 3 ianuarie: se declară în decembrie, cu termen pe 25 ianuarie.
        var e = try strain(gol(), Zi(2027, 1, 3), Zi(2026, 12, 30)); let o = e.registru.operatiuni[0]
        XCTAssertEqual(o.ziuaTVA, Zi(2026, 12, 30)); XCTAssertEqual(o.termenD301, Zi(2027, 1, 25)); XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 12).randuri.first?.casuteAlese[1].valoare, "30/12/2026"); XCTAssertTrue(e.declaratiaTVA(an: 2027, luna: 1).randuri.isEmpty)
        func tva(_ an: Int) -> [String] { e.termene(anVenit: an).filter { $0.pasiTVA != nil }.map(\.cheie) }
        XCTAssertEqual(tva(2026), ["d301-2027-01-25", "d390-2027-01-25"]); XCTAssertTrue(tva(2027).isEmpty); XCTAssertEqual(e.situatie(an: 2027).cheltuieliDeductibile, Bani(61_710))
        // Plătită înainte de factură: contează plata, dar în formular se scrie data de pe factură.
        e = try strain(gol(), Zi(2026, 11, 28), Zi(2026, 12, 2)); XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 11).randuri.first?.casuteAlese[1].valoare, "02/12/2026"); XCTAssertEqual(tva(2026), ["d301-2026-12-28", "d390-2026-12-28"])
        // Nu se ține când e chiar ziua plății sau la un furnizor din România; stornarea nu o ia.
        XCTAssertNil(try strain(gol(), Zi(2026, 12, 2), Zi(2026, 12, 2)).registru.operatiuni[0].dataFactura); XCTAssertNil(try strain(gol(), Zi(2026, 12, 2), Zi(2026, 11, 2), "F-1", .romania).registru.operatiuni[0].dataFactura)
        e = try strain(gol(), Zi(2026, 12, 2), Zi(2026, 11, 2)); var s = e; try s.storneaza(1, data: Zi(2026, 12, 3), motiv: "x"); XCTAssertNil(s.registru.operatiuni[1].dataFactura)
        func m(_ z: Zi?) throws -> Zi? { var x = e; try x.modificaPlata(1, data: Zi(2026, 12, 2), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, dataFactura: z); return x.registru.operatiuni[0].dataFactura }
        XCTAssertEqual(try m(Zi(2026, 10, 1)), Zi(2026, 10, 1)); XCTAssertNil(try m(nil)); XCTAssertNil(try m(Zi(2026, 12, 2)))
    }
    func testProduseleNuIntra() throws {
        for c in [Categorie.echipament, .materiale] { let e = try strain(gol(), Zi(2026, 12, 2), nil, c: c); XCTAssertTrue(e.declaratiaTVA(an: 2026, luna: 12).randuri.isEmpty); XCTAssertNil(e.registru.operatiuni[0].termenD301); XCTAssertFalse(e.termene(anVenit: 2026).contains { $0.pasiTVA != nil }) }
        XCTAssertEqual(Categorie.allCases.filter(\.eProdus).count, 2); XCTAssertNotNil(try strain(gol(), Zi(2026, 12, 2), nil, c: .servicii).registru.operatiuni[0].termenD301)
    }
    func testAlegereaSeTineMinte() throws {
        let eur = Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000)
        var e = try strain(strain(strain(gol(), Zi(2026, 12, 10), nil, v: eur, tva: 10_710), Zi(2026, 12, 12), nil, "F-2", v: eur, tva: 10_710), Zi(2026, 12, 13), nil, "F-3", .afaraUE)
        func d() -> DeclaratieTVA { e.declaratiaTVA(an: 2026, luna: 12) }
        XCTAssertEqual(d().textSuma, "între 343,77 și 388,71 lei"); XCTAssertEqual(d().randuri[0].textTVA, "între 107,10 și 129,57 lei"); XCTAssertEqual(d().randuri[0].casuteAlese.map(\.seCopiaza), [true, true, false, true, true, false, false]); XCTAssertEqual(d().randuri[0].casuteAlese[2].valoare, "alege mai sus")
        XCTAssertEqual(d().furnizoriUE[0].textBaza.filter { $0 != "." }, "între 1020 și 1234 lei")
        try e.alegeTVA([1], inBaza: false); XCTAssertEqual(d().textSuma, "între 343,77 și 366,24 lei"); XCTAssertEqual(d().randuri[0].textTVA, "107,10 lei"); XCTAssertEqual(d().randuri[0].casuteAlese[5].valoare, "510"); XCTAssertNil(d().furnizoriUE[0].tvaInBaza)
        // După închiderea lunii se poate alege: nicio sumă din registru nu se schimbă.
        e.inchideLuna(an: 2026, luna: 12); try e.alegeTVA([2], inBaza: true); let x = d()
        XCTAssertEqual(x.textSuma, "366,24 lei"); XCTAssertNil(x.minim); XCTAssertNil(x.maxim); XCTAssertTrue(x.areTVA); XCTAssertEqual(x.furnizoriUE.count, 1); XCTAssertEqual(x.furnizoriUE[0].baza, .lei(1_127)); XCTAssertEqual(x.furnizoriUE[0].casuteAlese.last?.valoare, "1127")
        XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)).registru.operatiuni, e.registru.operatiuni)
        var y = e; try y.alegeTVA([1, 2], inBaza: nil); XCTAssertEqual(y.declaratiaTVA(an: 2026, luna: 12).textSuma, "între 343,77 și 388,71 lei")
        for z in [3, 9] { var w = e; eroare(.operatiuneInexistenta) { try w.alegeTVA([1, z], inBaza: true) }; XCTAssertEqual(w.registru.operatiuni, e.registru.operatiuni) }
        // Corectarea plății păstrează alegerea, cât factura are TVA.
        e = try strain(gol(), Zi(2026, 12, 10), nil, v: eur, tva: 10_710); try e.alegeTVA([1], inBaza: false)
        func m(_ t: Int64?) throws -> Bool? { var x = e; try x.modificaPlata(1, data: Zi(2026, 12, 10), document: "F-9", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, valuta: eur, tvaFactura: t.map { Bani($0) }); return x.registru.operatiuni[0].tvaInBaza }
        XCTAssertEqual(try m(5_000), false); XCTAssertNil(try m(nil)); try e.storneaza(1, data: Zi(2026, 12, 11), motiv: "x"); XCTAssertNil(e.registru.operatiuni[1].tvaInBaza)
    }
    func testGrupareaPeFurnizor() throws {
        var e = gol(); try ia(&e, 1, "A", 10_000, .ue); try ia(&e, 2, "B", 20_000, .ue, nume: " EXEMPLU  LTD "); try ia(&e, 3, "C", 5_000, .ue, nume: "Școala Țării"); try ia(&e, 4, "D", 5_000, .ue, nume: "Scoala Tarii"); try ia(&e, 5, "E", 7_000, .afaraUE)
        let f = e.declaratiaTVA(an: 2026, luna: 12).furnizoriUE; XCTAssertEqual(f.map(\.nume), ["Exemplu Ltd", "Școala Țării"]); XCTAssertEqual(f.map(\.baza), [.lei(300), .lei(100)])
    }
    /// În mesaje apare suma scrisă pe factură, și la monedele mici, unde din lei nu iese la fel.
    func testSumaDinMesajECeaDePeFactura() throws {
        let cazuri: [(Int64, Int64, String, Int64, Int64, String)] = [(1_000_000, 212_598, "HUF", 13_456, 100, "2125.98"), (12_100, 2_100, "CZK", 2_093, 1, "21.00"), (12_100, 2_100, "EUR", 51_000, 1, "21.00")]
        for (s, t, m, c, u, text) in cazuri {
            let v = Valuta(suma: Bani(s), moneda: m, curs: c, unitati: u), lei = v.inLei, f = FacturaStraina.din(suma: lei, sumaFacturii: v.suma, moneda: m, curs: curs(c, u), tva: Bani(t), ziuaCursului: Zi(2026, 12, 9))
            var e = gol(); try e.plata(data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: lei, mod: .banca, categorie: .software, origine: .ue, valuta: f.valuta, tvaFactura: f.tvaFactura); let r = e.declaratiaTVA(an: 2026, luna: 12).randuri[0]
            XCTAssertEqual(r.tvaInValuta, Bani(t)); XCTAssertEqual(e.mesajFurnizor(r)?.contains("includes \(text) \(m) of VAT"), true); XCTAssertEqual(e.intrebareANAF(an: 2026, luna: 12)?.contains("\(v.suma.text) \(m), din care TVA \(Bani(t).text) \(m)"), true); XCTAssertEqual(r.moneda, u == 1 ? m : "RON")
        }
    }
    private func fisier(_ extra: String = "") -> String {
        let o = #"{"id":1,"data":{"an":2026,"luna":12,"zi":10},"document":"F-1","explicatie":"Exemplu Ltd","suma":{"valoare":61710},"mod":"banca","fel":{"cheltuiala":{"_0":{"integral":{}}}},"categorie":"software","origine":"ue"\#(extra)}"#
        return #"{"versiune":1,"nume":"Ana","profil":{"forma":"pfa","regim":"real"},"persoana":{"salarii":{"valoare":0},"pensionar":false,"elev":false,"sistemPropriuDePensii":false,"cassPasivLaMinim":false,"alteVenituriIndependente":{"valoare":0}},"norme":{},"pierderi":[],"registru":{"operatiuni":[\#(o)]},"mijloaceFixe":[],"blocare":false}"#
    }
    private func citeste(_ s: String) throws -> Evidenta { try JSONDecoder().decode(Evidenta.self, from: Data(s.utf8)) }
    private func dict(_ d: Data) throws -> NSDictionary { try XCTUnwrap(JSONSerialization.jsonObject(with: d) as? NSDictionary) }
    func testFisierVechiNeschimbat() throws { let e = try citeste(fisier()); XCTAssertNil(e.registru.operatiuni[0].valuta); XCTAssertEqual(try dict(JSONEncoder().encode(e)), try dict(Data(fisier().utf8))) }
    func testFisierNouNeschimbat() throws {
        let s = fisier(#","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":1},"tvaFactura":{"valoare":10710},"dataFactura":{"an":2026,"luna":11,"zi":30},"tvaInBaza":false"#), e = try citeste(s)
        XCTAssertEqual(e.registru.operatiuni[0].valuta, Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000)); XCTAssertEqual(e.registru.operatiuni[0].tvaFactura, Bani(10_710)); XCTAssertEqual(e.registru.operatiuni[0].dataFactura, Zi(2026, 11, 30)); XCTAssertEqual(e.registru.operatiuni[0].tvaInBaza, false); XCTAssertEqual(try dict(JSONEncoder().encode(e)), try dict(Data(s.utf8)))
        // Valori fără sens într-un fișier: se citește, iar declarația folosește suma în lei.
        let r = try citeste(fisier(#","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":0},"tvaFactura":{"valoare":99999}"#)).declaratiaTVA(an: 2026, luna: 12).randuri[0]; XCTAssertEqual(r.moneda, "RON"); XCTAssertNil(r.faraTVA)
    }
}
