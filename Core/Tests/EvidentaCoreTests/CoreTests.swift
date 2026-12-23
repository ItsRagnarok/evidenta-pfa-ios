import XCTest
@testable import EvidentaCore

final class TaxeTests: XCTestCase {
    let r25 = ReguliFiscale.pentru(2025)!, r26 = ReguliFiscale.pentru(2026)!, r27 = ReguliFiscale.pentru(2027)!
    func lei(_ n: Int64) -> Bani { .lei(n) }

    // Exemplele ANAF Cluj, aprilie 2026 (venituri 2025).
    func testANAF1_sistemRealCuDividende() {
        var p = SituatiePersonala(); p.cassPasivLaMinim = true
        let t = CalculTaxe.sistemReal(net: lei(57_000), persoana: p, reguli: r25, cuBonificatie: true)
        XCTAssertEqual(t.cas, lei(12_150)); XCTAssertEqual(t.cass, lei(5_700))
        XCTAssertEqual(t.venitImpozabil, lei(39_150)); XCTAssertEqual(t.impozit, lei(3_915))
        XCTAssertEqual(t.bonificatie, lei(117)); XCTAssertEqual(t.impozit - t.bonificatie, lei(3_798))
    }
    func testANAF2_norma() {
        let t = CalculTaxe.norma(ajustata: lei(42_150), reguli: r25)
        XCTAssertEqual(t.cas, .zero); XCTAssertEqual(t.cass, lei(4_215)); XCTAssertEqual(t.impozit, lei(4_215))
    }
    func testANAF3_realPlusContracteSportive() {
        var p = SituatiePersonala(); p.alteVenituriIndependente = lei(45_000)
        let t = CalculTaxe.sistemReal(net: lei(42_000), persoana: p, reguli: r25)
        XCTAssertEqual(t.cas, lei(12_150)); XCTAssertEqual(t.cass, lei(4_200)); XCTAssertEqual(t.diferentaCASS, .zero)
        XCTAssertEqual(t.venitImpozabil, lei(31_934)); XCTAssertEqual(t.impozit, lei(3_193))
    }
    // Calculate manual, 2026.
    func testMockup120000() {
        let t = CalculTaxe.sistemReal(net: lei(120_000), reguli: r26)
        XCTAssertEqual(t.venitImpozabil, lei(83_700)); XCTAssertEqual(t.impozit, lei(8_370)); XCTAssertEqual(t.total, lei(44_670))
    }
    func testSubMinimCASS() {
        let t = CalculTaxe.sistemReal(net: lei(10_000), reguli: r26)
        XCTAssertEqual(t.diferentaCASS, lei(1_430)); XCTAssertEqual(t.impozit, lei(900)); XCTAssertEqual(t.total, lei(3_330))
        var p = SituatiePersonala(); p.salarii = lei(24_300)
        XCTAssertEqual(CalculTaxe.sistemReal(net: lei(10_000), persoana: p, reguli: r26).total, lei(1_900))
        p.salarii = lei(24_299)
        XCTAssertEqual(CalculTaxe.sistemReal(net: lei(10_000), persoana: p, reguli: r26).total, lei(3_330))
    }
    func testPlafonCASS() {
        let t = CalculTaxe.sistemReal(net: lei(400_000), reguli: r26)
        XCTAssertEqual(t.cass, lei(29_160)); XCTAssertEqual(t.impozit, lei(34_654))
    }
    func testPraguriCAS() {
        func cas(_ n: Bani) -> Bani { CalculTaxe.sistemReal(net: n, reguli: r26).cas }
        XCTAssertEqual(cas(lei(48_600) - Bani(1)), .zero); XCTAssertEqual(cas(lei(48_600)), lei(12_150))
        XCTAssertEqual(cas(lei(97_200) - Bani(1)), lei(12_150)); XCTAssertEqual(cas(lei(97_200)), lei(24_300))
    }
    func testPierderi() {
        let t = CalculTaxe.sistemReal(net: lei(20_000), pierderi: [.init(an: 2025, suma: lei(5_000))], reguli: r27)
        XCTAssertEqual(t.cass, lei(2_000)); XCTAssertEqual(t.diferentaCASS, lei(595)); XCTAssertEqual(t.impozit, lei(1_300))
        let l = CalculTaxe.sistemReal(net: lei(10_000), pierderi: [.init(an: 2020, suma: lei(9_000)), .init(an: 2024, suma: lei(6_000)), .init(an: 2022, suma: lei(3_000))], reguli: r26)
        XCTAssertEqual(l.pierdereFolosita, lei(7_000)); XCTAssertEqual(l.pierderiRamase, [.init(an: 2024, suma: lei(2_000))])
    }
    func testAnPePierdere() {
        let t = CalculTaxe.sistemReal(net: lei(-4_000), reguli: r26)
        XCTAssertEqual(t.total, .zero); XCTAssertEqual(t.pierderiRamase, [.init(an: 2026, suma: lei(4_000))])
    }
    func testNormaSiPensionar() {
        XCTAssertEqual(CalculTaxe.norma(ajustata: lei(51_900), reguli: r27).total, lei(23_355))
        XCTAssertEqual(CalculTaxe.norma(ajustata: lei(52_000), reguli: r26).total, lei(22_550))
        var p = SituatiePersonala(); p.pensionar = true
        let t = CalculTaxe.sistemReal(net: lei(10_000), persoana: p, reguli: r26)
        XCTAssertEqual(t.cas, .zero); XCTAssertEqual(t.diferentaCASS, .zero)
    }
    func testBani() {
        XCTAssertEqual(Bani(123_456_750).text, "1.234.567,50"); XCTAssertEqual(Bani(-5).text, "-0,05")
        XCTAssertEqual(Bani(150).rotunjitLaLeu, lei(2)); XCTAssertEqual(Bani(149).rotunjitLaLeu, lei(1)); XCTAssertEqual(Bani(-150).rotunjitLaLeu, lei(-2))
    }
}

final class RegistruTests: XCTestCase {
    func decembrie() throws -> Registru {
        var r = Registru()
        func a(_ z: Int, _ d: String, _ b: Int64, _ f: FelOperatiune) throws { try r.adauga(data: Zi(2026, 12, z), document: d, explicatie: d, suma: Bani(b), mod: .banca, fel: f) }
        try a(22, "MD-0048", 650_000, .venit); try a(19, "SW-1", 31_240, .cheltuiala(.integral)); try a(17, "BON-7", 28_000, .cheltuiala(.autoMixt))
        try a(15, "MD-0047", 420_000, .venit); try a(11, "TEL-12", 8_900, .cheltuiala(.parteActivitate(procent: 60)))
        try a(8, "CH-12", 120_000, .cheltuiala(.integral)); try a(3, "MD-0046", 350_000, .venit)
        return r
    }
    func testTotaluriSiDeduceri() throws {
        let r = try decembrie(), t = r.totaluri(an: 2026, luna: 12)
        XCTAssertEqual(t.incasari.banca.text, "14.200,00"); XCTAssertEqual(t.plati.suma.text, "1.881,40")
        XCTAssertEqual(SituatieAnuala(r, an: 2026).cheltuieliDeductibile.text, "1.705,80")
        XCTAssertEqual(r.cronologic(an: 2026).map(\.data.zi), [3, 8, 11, 15, 17, 19, 22])
    }
    func testStornareSiLunaInchisa() throws {
        var r = try decembrie()
        r.inchideLuna(an: 2026, luna: 12)
        XCTAssertThrowsError(try r.adauga(data: Zi(2026, 11, 2), document: "X", explicatie: "", suma: .lei(1), mod: .banca, fel: .venit)) { XCTAssertEqual($0 as? EroareRegistru, .lunaInchisa) }
        try r.storneaza(1, data: Zi(2027, 1, 5), motiv: "sumă greșită")
        XCTAssertEqual(r.totaluri(an: 2027).incasari.suma, .lei(-6_500)); XCTAssertEqual(r.operatiuni.count, 8)
        XCTAssertThrowsError(try r.storneaza(1, data: Zi(2027, 1, 6), motiv: "")) { XCTAssertEqual($0 as? EroareRegistru, .dejaStornata) }
    }
    func testValidari() {
        var r = Registru()
        XCTAssertThrowsError(try r.adauga(data: Zi(2026, 1, 9), document: " ", explicatie: "", suma: .lei(1), mod: .banca, fel: .venit))
        XCTAssertThrowsError(try r.adauga(data: Zi(2026, 1, 9), document: "A", explicatie: "", suma: .zero, mod: .banca, fel: .venit))
        XCTAssertThrowsError(try r.adauga(data: Zi(2026, 1, 9), document: "A", explicatie: "", suma: .lei(1), mod: .banca, fel: .cheltuiala(.parteActivitate(procent: 101))))
    }
    func testAportProtocolAmortizare() throws {
        var r = Registru()
        try r.adauga(data: Zi(2026, 3, 2), document: "A", explicatie: "", suma: .lei(100_000), mod: .banca, fel: .venit)
        try r.adauga(data: Zi(2026, 3, 2), document: "B", explicatie: "", suma: .lei(2_000), mod: .banca, fel: .incasareNeimpozabila)
        try r.adauga(data: Zi(2026, 3, 3), document: "C", explicatie: "", suma: .lei(3_000), mod: .banca, fel: .cheltuiala(.protocolLimitat))
        let m = MijlocFix(denumire: "Laptop", valoare: .lei(7_000), pusInFunctiune: Zi(2026, 3, 10), luni: 36)
        let s = SituatieAnuala(r, mijloaceFixe: [m], an: 2026)
        XCTAssertEqual(s.venitBrut, .lei(100_000)); XCTAssertEqual(s.amortizare, .lei(1_750)); XCTAssertEqual(s.protocolDedus, .lei(1_965))
        XCTAssertEqual((2025...2031).reduce(Bani.zero) { $0 + m.amortizare(an: $1) }, .lei(7_000))
    }
    func testCSV() throws {
        var r = Registru()
        try r.adauga(data: Zi(2026, 1, 9), document: "F;1", explicatie: "=SUM(\"x\")", suma: Bani(123_450), mod: .numerar, fel: .venit)
        let l = r.csv(an: 2026, luna: 1).split(separator: "\r\n")
        XCTAssertEqual(l[1], "1;2026-01-09;\"F;1\";\"'=SUM(\"\"x\"\")\";1.234,50;;;"); XCTAssertEqual(l[2], ";;;Total;1.234,50;0,00;0,00;0,00")
    }
}

final class TermeneTests: XCTestCase {
    func testCalendar() {
        XCTAssertEqual(Zi(2026, 12, 23).ziuaSaptamanii, 3)
        XCTAssertEqual(Zi.paste(2025), Zi(2025, 4, 20)); XCTAssertEqual(Zi.paste(2026), Zi(2026, 4, 12)); XCTAssertEqual(Zi.paste(2027), Zi(2027, 5, 2))
        for n in stride(from: -800, to: 40_000, by: 17) { XCTAssertEqual(Zi(numar: n).numar, n) }
    }
    func testEFactura() { XCTAssertEqual(Termene.eFactura(emisa: Zi(2026, 12, 22)), Zi(2026, 12, 30)) }
    func testZileNelucratoare2027() {
        let zile = (1...12).map { Zi(2027, $0, 25).mutatInZiLucratoare.zi }
        XCTAssertEqual(zile, [25, 25, 25, 26, 25, 25, 26, 25, 27, 25, 25, 27])
        XCTAssertEqual(Zi(2027, 4, 30).mutatInZiLucratoare, Zi(2027, 5, 4))
    }
    func testObligatii() {
        let t = Termene.pentru(.init(forma: .pfa, regim: .real), anVenit: 2026, achizitii: [.init(data: Zi(2026, 12, 19), dinUE: true)])
        XCTAssertEqual(t.map(\.fel), [.inventar, .d301, .d390, .d212, .evidentaFiscala])
        XCTAssertEqual(t.map(\.data), [Zi(2026, 12, 31), Zi(2027, 1, 25), Zi(2027, 1, 25), Zi(2027, 5, 25), Zi(2027, 5, 25)])
        XCTAssertEqual(Termene.pentru(.init(forma: .ii, regim: .norma), anVenit: 2026).map(\.fel), [.d212, .evidentaFiscala])
        XCTAssertFalse(Termene.pentru(.init(forma: .pfa, regim: .real), anVenit: 2026, achizitii: [.init(data: Zi(2026, 2, 1), dinUE: false)]).contains { $0.fel == .d390 })
    }
    func testCIF() { XCTAssertTrue(cifValid("RO 1590082")); XCTAssertFalse(cifValid("1590083")); XCTAssertFalse(cifValid("abc")) }
}
