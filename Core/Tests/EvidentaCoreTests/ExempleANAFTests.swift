import XCTest
@testable import EvidentaCore

/// Exemplele calculate de ANAF în „Declarația unică, activități independente” (DGRFP Ploiești, venituri 2025).
/// Dacă unul dintre ele nu mai iese la leu, calculul aplicației e greșit.
final class ExempleANAFTests: XCTestCase {
    private let r = ReguliFiscale.pentru(2025)!
    private func real(_ net: Int64, pierderi: [Pierdere] = [], _ f: (inout SituatiePersonala) -> Void = { _ in }) -> RezultatTaxe {
        var p = SituatiePersonala(); f(&p)
        return CalculTaxe.sistemReal(net: .lei(net), pierderi: pierderi, persoana: p, reguli: r)
    }
    private func verifica(_ t: RezultatTaxe, cas: Int64, cass: Int64, diferenta: Int64 = 0, impozit: Int64, linie: UInt = #line) {
        XCTAssertEqual(t.cas, .lei(cas), "CAS", line: linie); XCTAssertEqual(t.cass, .lei(cass), "CASS", line: linie)
        XCTAssertEqual(t.diferentaCASS, .lei(diferenta), "diferență", line: linie); XCTAssertEqual(t.impozit, .lei(impozit), "impozit", line: linie)
    }

    func testExemplul1_normaSiSalariat() {
        var p = SituatiePersonala(); p.salarii = .lei(60_000)
        verifica(CalculTaxe.norma(ajustata: .lei(23_000), persoana: p, reguli: r), cas: 0, cass: 2_300, impozit: 2_300)
    }
    func testExemplul2_pensionar() { verifica(real(10_000) { $0.pensionar = true }, cas: 0, cass: 1_000, impozit: 900) }
    func testExemplul3_studentSubMinim() { verifica(real(20_500) { $0.elevSauStudent = true }, cas: 0, cass: 2_050, impozit: 1_845) }
    func testExemplul3_studentPestePrag() { verifica(real(50_000) { $0.elevSauStudent = true }, cas: 12_150, cass: 5_000, impozit: 3_285) }
    func testExemplul4_pierdereDinAnulTrecut() { verifica(real(70_000, pierderi: [Pierdere(an: 2024, suma: .lei(5_000))]), cas: 12_150, cass: 7_000, impozit: 4_585) }
    func testExemplul5_dobanziPestePrag() { verifica(real(17_000) { $0.cassPasivLaMinim = true }, cas: 0, cass: 1_700, impozit: 1_530) }
    func testExemplul5_dobanziSubPrag() { verifica(real(17_000), cas: 0, cass: 1_700, diferenta: 730, impozit: 1_530) }

    func testEvidentaVecheFaraElev() throws {
        var p = SituatiePersonala(); p.pensionar = true
        let t = String(decoding: try JSONEncoder().encode(p), as: UTF8.self); XCTAssertFalse(t.contains("elev"))
        XCTAssertFalse(try JSONDecoder().decode(SituatiePersonala.self, from: Data(t.utf8)).elevSauStudent)
    }
}
