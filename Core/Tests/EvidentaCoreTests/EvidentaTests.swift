import XCTest
@testable import EvidentaCore

final class EvidentaTests: XCTestCase {
    func testSumeCitite() {
        for (t, b) in [("1.234,50", 123_450), ("1234.5", 123_450), ("280", 28_000), ("1.234", 123_400), ("0,05", 5), ("1.234.567,8", 123_456_780), ("12,", 1_200)] as [(String, Int64)] {
            XCTAssertEqual(Bani(text: t), Bani(b), t)
        }
        for t in ["", "abc", "1,2345", "12.34.5", "-5", ",5", "1..2"] { XCTAssertNil(Bani(text: t), t) }
    }
    func testPraguriSiIncasari() throws {
        func cu(_ net: Int64, pensionar: Bool = false, an: Int = 2026) throws -> Evidenta { var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real)); e.persoana.pensionar = pensionar; try e.incasare(data: Zi(an, 3, 2), document: "F1", explicatie: "", suma: Bani(net), mod: .banca); return e }
        func p(_ net: Int64, pensionar: Bool = false) throws -> [String] { try cu(net, pensionar: pensionar).praguriTaxe(an: 2026).map { "\($0.titlu) \($0.procent)" } }
        XCTAssertEqual(try p(1_712_741), ["Pensie, CAS 35%", "Sănătate, CASS 70%"]); XCTAssertEqual(try p(4_859_999), ["Pensie, CAS 99%", "Sănătate, CASS 16%"]); XCTAssertEqual(try p(4_860_000), ["Pensie, CAS 50%", "Sănătate, CASS 16%"])
        XCTAssertEqual(try p(9_720_000), ["Pensie, CAS 100%", "Sănătate, CASS 33%"]); XCTAssertEqual(try p(30_000_000), ["Pensie, CAS 100%", "Sănătate, CASS 100%"]); XCTAssertEqual(try p(1_000_000, pensionar: true), ["Sănătate, CASS 3%"])
        XCTAssertEqual(try cu(1_712_741).praguriTaxe(an: 2026).map(\.detaliu), ["Nu plătești acum. Ai câștigat net 17.127 lei. De la 48.600 lei plătești 12.150 lei pe an.", "Plătești minimul, 2.430 lei pe an. Ai câștigat net 17.127 lei. Crește abia după 24.300 lei."])
        // Cu salariu destul de mare în an, rămân doar cei 10%, fără completare.
        var cuSalariu = try cu(1_712_741); cuSalariu.persoana.salarii = .lei(24_300); let s = cuSalariu.praguriTaxe(an: 2026)[1].detaliu
        XCTAssertTrue(s.hasPrefix("Plătești 10% din câștig: 1.713 lei."), s)
        XCTAssertEqual(try cu(4_860_000).praguriTaxe(an: 2026).map(\.detaliu), ["Plătești 12.150 lei pe an. Ai câștigat net 48.600 lei. De la 97.200 lei plătești 24.300 lei.", "Plătești 10% din câștig: 4.860 lei. Nu mai crește după 291.600 lei."])
        XCTAssertEqual(try cu(30_000_000).praguriTaxe(an: 2026).map(\.detaliu), ["Plătești 24.300 lei pe an. Nu mai crește, oricât câștigi.", "Plătești 29.160 lei pe an. Nu mai crește, oricât câștigi."])
        var e = try cu(10_000, an: 2025); XCTAssertEqual(e.textIncasari(an: 2025), "Taxele sunt o estimare."); try e.incasare(data: Zi(2026, 5, 5), document: "B", explicatie: "", suma: .lei(250), mod: .banca)
        XCTAssertEqual(e.incasatTotal, .lei(350)); XCTAssertEqual(e.textIncasari(an: 2026), "Toți anii la un loc: 350,00 lei încasați. Taxele sunt o estimare.")
    }
    /// CF art. 310 alin. (2): plafonul de TVA e pe an calendaristic, nu pe ultimele 12 luni.
    func testPragulDeTVAEPeAn() throws {
        var e = Evidenta(nume: "Ana PFA", profil: Profil(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 12, 31), document: "A", explicatie: "x", suma: Bani(39_499_999), mod: .banca); try e.incasare(data: Zi(2027, 1, 1), document: "B", explicatie: "x", suma: .lei(3_950), mod: .banca)
        XCTAssertEqual([2026, 2027, 2028].map { e.pragTVA(an: $0).procent }, ["99%", "1%", "0%"]); XCTAssertTrue(e.pragTVA(an: 2027).detaliu.hasPrefix("Nu plătești TVA. Ai încasat 3.950 lei în 2027."))
    }
    /// La 1 ianuarie, anul încheiat rămâne la o apăsare distanță.
    func testAniiDeAles() throws {
        var e = Evidenta(nume: "Ana PFA", profil: Profil(forma: .pfa, regim: .real)); let azi = Zi(2027, 1, 1); XCTAssertEqual(e.ani(azi: azi), [2026, 2027])
        try e.incasare(data: Zi(2025, 5, 5), document: "A", explicatie: "x", suma: .lei(100), mod: .banca)
        XCTAssertEqual(e.ani(azi: azi), [2025, 2026, 2027]); XCTAssertEqual(e.ani(azi: Zi(2028, 2, 1)), [2025, 2027, 2028])
    }
    func testBon() {
        let b = BonCitit(linii: ["PETROL VEST SRL", "CIF: RO1590082", "MOTORINA 280,00", "SUBTOTAL 281,00", "TOTAL TVA 48,60", "TOTAL LEI 280,00", "CIF CLIENT: 14399840", "DATA: 17-12-2026 ORA: 10:22"])
        XCTAssertEqual(b.furnizor, "PETROL VEST SRL"); XCTAssertEqual(b.cif, "RO1590082")
        XCTAssertEqual(b.total, .lei(280)); XCTAssertEqual(b.data, Zi(2026, 12, 17))
        XCTAssertNil(BonCitit(linii: ["ceva", "99-99-2026"]).data)
    }
    func testBonDinFragmente() {
        let b = BonCitit(fragmente: [.init(text: "1.045,20", x: 0.8, y: 0.502, inaltime: 0.02), .init(text: "TOTAL", x: 0.1, y: 0.5, inaltime: 0.02), .init(text: "Magazin SRL", x: 0.3, y: 0.1, inaltime: 0.02)])
        XCTAssertEqual(b.total, Bani(104_520)); XCTAssertEqual(b.furnizor, "Magazin SRL")
    }
    func testEchipamentSiStornare() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 1, 5), document: "F1", explicatie: "", suma: .lei(50_000), mod: .banca)
        let id = try e.plata(data: Zi(2026, 6, 5), document: "L1", explicatie: "Laptop", suma: .lei(7_200), mod: .banca, categorie: .echipament)
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .lei(1_200))
        try e.storneaza(id, data: Zi(2026, 6, 6), motiv: "retur")
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .zero)
        try e.plata(data: Zi(2026, 7, 5), document: "M", explicatie: "Monitor", suma: Bani(499_999), mod: .banca, categorie: .echipament)
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, Bani(499_999)); XCTAssertEqual(e.mijloaceFixe.count, 1)
    }
    func testSalvareSiTermene() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .ii, regim: .norma))
        e.norme[2026] = .lei(52_000)
        let id = try e.plata(data: Zi(2026, 5, 5), document: "S", explicatie: "Abonament", suma: .lei(100), mod: .banca, categorie: .software, origine: .ue)
        e.inchideLuna(an: 2026, luna: 5)
        let d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e))
        XCTAssertEqual(d.taxe(an: 2026)?.total, .lei(22_550)); XCTAssertTrue(d.registru.esteInchisa(an: 2026, luna: 5)); XCTAssertFalse(d.registru.esteInchisa(an: 2026, luna: 6))
        XCTAssertEqual(d.registru.operatiuni, e.registru.operatiuni); XCTAssertNil(d.taxe(an: 2025)); XCTAssertNil(d.taxe(an: 2030))
        XCTAssertTrue(d.termene(anVenit: 2026).contains { $0.fel == .d390 })
        try e.storneaza(id, data: Zi(2026, 6, 1), motiv: "x")
        XCTAssertFalse(e.termene(anVenit: 2026).contains { $0.fel == .d301 })
    }

    /// Metoda din ghidul ANAF pentru activități independente: CASS minimă întreagă, dar la impozit se scade doar 10% din net.
    func testSubMinimCuBani() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 11, 5), document: "F1", explicatie: "", suma: Bani(1_234_567), mod: .banca)
        XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(3_541))        // 2.430 + 10% × (12.345,67 − 1.235)
        try e.plata(data: Zi(2026, 11, 6), document: "C1", explicatie: "", suma: Bani(34_567), mod: .banca, categorie: .software)
        try e.plata(data: Zi(2026, 11, 7), document: "C2", explicatie: "", suma: Bani(10_050), mod: .banca, categorie: .auto)
        try e.plata(data: Zi(2026, 11, 8), document: "C3", explicatie: "", suma: .lei(500), mod: .banca, categorie: .retragere)
        let s = e.situatie(an: 2026), t = try XCTUnwrap(e.taxe(an: 2026))
        XCTAssertEqual(s.venitNet, Bani(1_194_975)); XCTAssertEqual(s.platiNescazute, Bani(55_025))
        XCTAssertEqual(t.cass, .lei(1_195)); XCTAssertEqual(t.impozit, .lei(1_075)); XCTAssertEqual(t.total, .lei(3_505))
    }
    func testCASSMinimNuSeMutaDinRotunjire() {
        for b in stride(from: Int64(1), to: 2_430_000, by: 7_777) {
            let t = CalculTaxe.sistemReal(net: Bani(b), reguli: .pentru(2026)!)
            XCTAssertEqual(t.cass + t.diferentaCASS, .lei(2_430), "\(b)")
        }
    }

    func testModificaSiSterge() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 5, 1), document: "F1", explicatie: "A", suma: .lei(1_000), mod: .banca)
        let p = try e.plata(data: Zi(2026, 5, 2), document: "None", explicatie: "B", suma: .lei(100), mod: .banca, categorie: .software, origine: .ue)
        try e.modificaPlata(p, data: Zi(2026, 6, 2), document: "F9", explicatie: "C", suma: .lei(200), mod: .numerar, categorie: .software, procent: 50)
        let o = try XCTUnwrap(e.registru.operatiuni.first { $0.id == p })
        XCTAssertEqual(o.document, "F9"); XCTAssertEqual(o.data, Zi(2026, 6, 2)); XCTAssertEqual(o.origine, .romania)
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .lei(100)); XCTAssertEqual(e.registru.operatiuni.count, 2)
        XCTAssertThrowsError(try e.modificaPlata(p, data: Zi(2026, 6, 2), document: " ", explicatie: "", suma: .lei(1), mod: .banca, categorie: .altele))
        XCTAssertEqual(e.registru.operatiuni.first { $0.id == p }?.document, "F9")
        try e.sterge(p)
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .zero)
        // Numărul șters nu se refolosește, nici după salvare și citire.
        var d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e))
        XCTAssertEqual(try d.incasare(data: Zi(2026, 7, 1), document: "F2", explicatie: "", suma: .lei(1), mod: .banca), p + 1)
        XCTAssertThrowsError(try d.sterge(99))
    }
    func testLunaInchisaSiStornarea() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        let a = try e.incasare(data: Zi(2026, 5, 1), document: "F1", explicatie: "A", suma: .lei(10), mod: .banca)
        let b = try e.incasare(data: Zi(2026, 6, 1), document: "F2", explicatie: "B", suma: .lei(20), mod: .banca)
        let s = try e.storneaza(b, data: Zi(2026, 6, 2), motiv: "x")
        XCTAssertFalse(e.registru.sePoateModifica(b)); XCTAssertFalse(e.registru.sePoateSterge(b)); XCTAssertFalse(e.registru.sePoateModifica(s))
        XCTAssertThrowsError(try e.sterge(b)); try e.sterge(s)
        XCTAssertTrue(e.registru.sePoateModifica(b)); XCTAssertEqual(e.situatie(an: 2026).venitBrut, .lei(30))
        e.inchideLuna(an: 2026, luna: 5)
        XCTAssertFalse(e.registru.sePoateModifica(a)); XCTAssertThrowsError(try e.sterge(a))
        // Nici mutată într-o lună închisă.
        XCTAssertThrowsError(try e.modificaIncasare(b, data: Zi(2026, 5, 9), document: "F2", explicatie: "", suma: .lei(20), mod: .banca, esteVenit: true))
        XCTAssertEqual(e.registru.operatiuni.count, 2)
    }
    func testModificaEchipamentSiSursa() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        let id = try e.plata(data: Zi(2026, 6, 5), document: "L", explicatie: "Laptop", suma: .lei(7_200), mod: .banca, categorie: .echipament)
        try e.modificaPlata(id, data: Zi(2026, 6, 5), document: "L", explicatie: "Laptop", suma: .lei(7_200), mod: .banca, categorie: .echipament, luniAmortizare: 24)
        XCTAssertEqual(e.mijloaceFixe.count, 1); XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .lei(1_800))
        try e.modificaPlata(id, data: Zi(2026, 6, 5), document: "L", explicatie: "Laptop", suma: .lei(4_000), mod: .banca, categorie: .echipament)
        XCTAssertTrue(e.mijloaceFixe.isEmpty); XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .lei(4_000))
        var r = Registru(); let k = try r.adauga(data: Zi(2026, 1, 1), document: "x", explicatie: "", suma: .lei(1), mod: .banca, fel: .venit, sursa: "oblio:1")
        try r.modifica(k, data: Zi(2026, 1, 2), document: "y", explicatie: "", suma: .lei(2), mod: .banca, fel: .venit)
        XCTAssertEqual(r.operatiuni[0].sursa, "oblio:1")
    }

    func testAngajare() {
        let a = Angajare(lunar: .lei(5_000), de: Zi(2020, 3, 1), pana: Zi(2026, 8, 31))
        XCTAssertEqual(a.total(an: 2026), .lei(40_000)); XCTAssertEqual(a.total(an: 2025), .lei(60_000))
        XCTAssertEqual(a.total(an: 2027), .zero); XCTAssertEqual(a.total(an: 2019), .zero); XCTAssertEqual(a.total(an: 2020), .lei(50_000))
        XCTAssertEqual(Angajare(lunar: .lei(3_000), de: Zi(2026, 4, 16), pana: Zi(2026, 4, 30)).total(an: 2026), .lei(1_500))
        XCTAssertEqual(Angajare(lunar: .lei(3_000), de: Zi(2026, 11, 1), pana: nil).total(an: 2026), .lei(6_000))
        XCTAssertEqual(Angajare(lunar: .lei(3_000), de: Zi(2026, 5, 9), pana: Zi(2026, 5, 1)).total(an: 2026), .zero)
    }
    func testSalariulConteazaDoarInAnulLui() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 11, 5), document: "F1", explicatie: "", suma: .lei(10_000), mod: .banca)
        try e.incasare(data: Zi(2027, 2, 5), document: "F2", explicatie: "", suma: .lei(10_000), mod: .banca)
        XCTAssertEqual(e.taxe(an: 2026)?.diferentaCASS, .lei(1_430))
        e.angajari = [Angajare(lunar: .lei(5_000), de: Zi(2024, 1, 1), pana: Zi(2026, 10, 31))]
        XCTAssertEqual(e.taxe(an: 2026)?.diferentaCASS, .zero); XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(1_900))
        XCTAssertEqual(e.taxe(an: 2027)?.diferentaCASS, .lei(1_595))
        // Sub 6 salarii minime, diferența rămâne întreagă.
        e.angajari = [Angajare(lunar: .lei(4_050), de: Zi(2026, 1, 1), pana: Zi(2026, 6, 29))]
        XCTAssertEqual(e.taxe(an: 2026)?.diferentaCASS, .lei(1_430))
        e.angajari = []; e.puneSalarii(.lei(24_300), an: 2026)
        XCTAssertEqual(e.taxe(an: 2026)?.diferentaCASS, .zero); XCTAssertNotEqual(e.taxe(an: 2027)?.diferentaCASS, .zero)
    }
    func testSalariulDinVersiuneaVeche() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real)); e.persoana.salarii = .lei(60_000)
        let t = String(decoding: try JSONEncoder().encode(e), as: UTF8.self)
        XCTAssertFalse(t.contains("locuriDeMunca")); XCTAssertFalse(t.contains("salariiPeAn"))
        let d = try JSONDecoder().decode(Evidenta.self, from: Data(t.utf8))
        XCTAssertEqual(d.salarii(an: 2026), .lei(60_000)); XCTAssertEqual(d.salarii(an: 2027), .zero)
    }

    func testDocumenteSiTermeneBifate() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))
        try e.incasare(data: Zi(2026, 12, 1), document: "F1", explicatie: "", suma: .lei(20_000), mod: .banca)
        try e.plata(data: Zi(2026, 12, 2), document: "A", explicatie: "", suma: .lei(100), mod: .banca, categorie: .software, procent: 60, origine: .ue)
        try e.plata(data: Zi(2026, 12, 3), document: "B", explicatie: "", suma: .lei(50), mod: .numerar, categorie: .software, origine: .afaraUE)
        try e.plata(data: Zi(2026, 6, 3), document: "C", explicatie: "Laptop", suma: .lei(7_200), mod: .banca, categorie: .echipament)
        try e.plata(data: Zi(2026, 12, 4), document: "D", explicatie: "", suma: .lei(300), mod: .banca, categorie: .protocol_)
        let st = try e.plata(data: Zi(2026, 12, 5), document: "E", explicatie: "", suma: .lei(9), mod: .banca, categorie: .software, origine: .ue)
        try e.storneaza(st, data: Zi(2026, 12, 6), motiv: "x")
        let ref = e.randuriEvidentaFiscala(an: 2026), s = e.situatie(an: 2026)
        let detalii = ref.filter { !$0.total }.reduce(Bani.zero) { $0 + $1.valoare }
        XCTAssertEqual(detalii, s.cheltuieliDeductibile); XCTAssertEqual(ref.last?.valoare, s.venitNet); XCTAssertEqual(ref.first?.valoare, .lei(20_000))
        XCTAssertEqual(ref.first { $0.text == Categorie.software.nume }?.valoare, .lei(110))
        XCTAssertEqual(e.achizitiiExterne(an: 2026, luna: 12).map(\.document), ["A", "B"]); XCTAssertEqual(e.achizitiiExterne(an: 2026, luna: 12, doarUE: true).map(\.document), ["A"])
        XCTAssertEqual(e.soldDinRegistru(pana: Zi(2026, 12, 31)), { var t = Total(); t.banca = .lei(12_400); t.numerar = .lei(-50); return t }())
        var i = Inventar(); i.banca = .lei(12_400); i.creante = .lei(5); i.bunuri = [.init(id: 1, nume: "Imprimantă", valoare: .lei(900)), .init(id: 2, nume: "", valoare: .zero)]
        e.puneInventar(i, an: 2026)
        XCTAssertEqual(e.randuriInventar(an: 2026).map(\.valoare), [.lei(7_200), .lei(900), .lei(12_400), .zero, .lei(5)])
        XCTAssertEqual(e.randuriInventar(an: 2025).count, 2)
        let t = try XCTUnwrap(e.termene(anVenit: 2026).first { $0.fel == .d301 })
        XCTAssertEqual(t.lunaDeclarata.an, 2026); XCTAssertEqual(t.lunaDeclarata.luna, 12)
        e.bifeaza(t, gata: true); let d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e))
        XCTAssertTrue(d.esteGata(t)); XCTAssertEqual(d.inventar(an: 2026), i); e.bifeaza(t, gata: false); XCTAssertFalse(e.esteGata(t))
    }

    /// Pașii bifați stau lângă termene, sub „cheie#n”, exact ca în Kotlin. O evidență veche, fără bife, se citește la fel.
    func testPasiiBifati() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real)); let t = e.termene(anVenit: 2026).first { $0.fel == .d212 }!
        XCTAssertFalse(e.pasGata("\(t.cheie)#0")); e.bifeazaPas("\(t.cheie)#0", gata: true); e.bifeazaPas("\(t.cheie)#2", gata: true); XCTAssertFalse(e.esteGata(t))
        let d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)); XCTAssertTrue(d.pasGata("d212-2027-05-25#0")); XCTAssertFalse(d.pasGata("d212-2027-05-25#1")); XCTAssertTrue(d.pasGata("d212-2027-05-25#2"))
        e.bifeazaPas("\(t.cheie)#0", gata: false); XCTAssertFalse(e.pasGata("\(t.cheie)#0")); XCTAssertTrue(e.pasGata("\(t.cheie)#2"))
        // Cum scrie Kotlin aceeași evidență: o listă de texte.
        var j = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(e)) as? [String: Any]); XCTAssertEqual(j["termeneBifate"] as? [String], ["d212-2027-05-25#2"])
        j["termeneBifate"] = ["d212-2027-05-25", "d212-2027-05-25#1"]; let k = try JSONDecoder().decode(Evidenta.self, from: JSONSerialization.data(withJSONObject: j)); XCTAssertTrue(k.esteGata(t)); XCTAssertTrue(k.pasGata("\(t.cheie)#1"))
        j["termeneBifate"] = nil; XCTAssertFalse(try JSONDecoder().decode(Evidenta.self, from: JSONSerialization.data(withJSONObject: j)).pasGata("\(t.cheie)#1"))
    }
    /// Cât scad taxele dacă mai cheltui: aceleași sume ca la o plată adevărată. Plus lunile, pentru graficul de pe Acasă.
    func testCeArFiDaca() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real)); try e.incasare(data: Zi(2026, 1, 5), document: "F1", explicatie: "", suma: .lei(120_000), mod: .banca); try e.incasare(data: Zi(2026, 1, 6), document: "F2", explicatie: "", suma: .lei(50), mod: .banca, esteVenit: false)
        XCTAssertEqual(e.taxeleCu(an: 2026, inPlus: .zero), e.taxe(an: 2026)?.total); let inainte = try XCTUnwrap(e.taxeleCu(an: 2026, inPlus: .lei(5_000)))
        let id = try e.plata(data: Zi(2026, 3, 5), document: "B1", explicatie: "", suma: .lei(10_000), mod: .banca, categorie: .auto); XCTAssertEqual(e.taxe(an: 2026)?.total, inainte); XCTAssertEqual(e.registru.operatiuni.first { $0.id == id }?.dedusDirect, .lei(5_000))
        let l = e.peLuni(an: 2026); XCTAssertEqual(l.count, 12); XCTAssertEqual(l[0].incasat, .lei(120_000)); XCTAssertEqual(l[2].cheltuit, .lei(10_000)); XCTAssertEqual(l[1].incasat, .zero)
        e.profil.regim = .norma; XCTAssertNil(e.taxeleCu(an: 2026, inPlus: .lei(1)))
    }
    func testIntreprindereFamiliala() throws {
        var e = Evidenta(nume: "Test IF", profil: .init(forma: .if, regim: .real))
        try e.incasare(data: Zi(2026, 3, 1), document: "F", explicatie: "", suma: .lei(100_000), mod: .banca)
        XCTAssertEqual(e.taxe(an: 2026)?.cas, .lei(24_300))
        e.cota = 40
        // 40.000 lei: sub 12 salarii, deci fără CAS; CASS 4.000; impozit 3.600.
        XCTAssertEqual(e.venitNetPropriu(an: 2026), .lei(40_000)); XCTAssertEqual(e.taxe(an: 2026)?.total, .lei(7_600))
        XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)).cota, 40)
        e.profil.forma = .pfa; XCTAssertEqual(e.cota, 100)
    }
    func testLunaDeInchis() throws {
        var e = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real)); XCTAssertNil(e.lunaDeInchis(azi: Zi(2027, 1, 2)))
        try e.incasare(data: Zi(2026, 12, 1), document: "F", explicatie: "", suma: .lei(1), mod: .banca)
        try e.incasare(data: Zi(2026, 10, 1), document: "F", explicatie: "", suma: .lei(1), mod: .banca)
        XCTAssertTrue(try XCTUnwrap(e.lunaDeInchis(azi: Zi(2026, 12, 9))) == (2026, 10)); e.inchideLuna(an: 2026, luna: 10)
        XCTAssertNil(e.lunaDeInchis(azi: Zi(2026, 12, 9))); XCTAssertTrue(try XCTUnwrap(e.lunaDeInchis(azi: Zi(2027, 1, 1))) == (2026, 12))
    }

    /// Un cabinet are aceleași taxe ca un PFA în sistem real; cabinetele asociate împart venitul și depun D204.
    func testProfesiiLiberale() throws {
        func e(_ f: Forma) throws -> Evidenta {
            var x = Evidenta(nume: "T", profil: .init(forma: f, regim: .real)); x.cota = 40
            try x.incasare(data: Zi(2026, 3, 1), document: "F1", explicatie: "Client", suma: .lei(120_000), mod: .banca)
            return x
        }
        XCTAssertEqual(try e(.pfa).taxe(an: 2026)?.total, try e(.cabinet).taxe(an: 2026)?.total)
        XCTAssertEqual(try e(.if).taxe(an: 2026)?.total, try e(.asociate).taxe(an: 2026)?.total)
        XCTAssertTrue(try e(.asociate).termene(anVenit: 2026).contains { $0.fel == .d204 })
        XCTAssertEqual(Forma.allCases.filter { !$0.poateNorma }, [.cabinet, .asociate])
    }
}
