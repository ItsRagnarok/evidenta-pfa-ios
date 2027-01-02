import XCTest
@testable import EvidentaCore

/// Aceleași cazuri sunt verificate și în Kotlin, în ExempluTest.
final class ExempluTests: XCTestCase {
    func testAceleasiSumeInOriceZi() {
        for (z, n, v): (Zi, Int, Int64) in [(Zi(2026, 1, 1), 0, 0), (Zi(2026, 1, 5), 1, 0), (Zi(2026, 3, 12), 6, 3_600_000), (Zi(2026, 12, 31), 24, 14_400_000)] {
            let o = Exemplu.evidenta(z).registru.operatiuni
            XCTAssertEqual(o.count, n); XCTAssertEqual(o.filter { $0.fel.esteIncasare }.reduce(Bani.zero) { $0 + $1.suma }, Bani(v)); XCTAssertTrue(o.allSatisfy { $0.data <= z })
        }
    }
    /// Contul de exemplu nu trimite nimic, orice ar apăsa.
    @MainActor func testExemplulNuVorbesteCuServerul() async {
        for x in [Cont.exemplu(.nou), .exemplu(.incheiat)] { XCTAssertFalse(x.acces); XCTAssertTrue(x.conectat) }
        let c = Cont.exemplu(.gratuit)
        XCTAssertTrue(c.acces && c.conectat && c.previzualizare); XCTAssertEqual(c.stare?.abonare, .gratuit); c.schimbat(); XCTAssertFalse(c.nesalvat); XCTAssertEqual(c.schimbari, 0)
        do { _ = try await c.cautaFirma("12345674"); XCTFail() } catch { XCTAssertTrue(error is EroareCont) }
    }
}
