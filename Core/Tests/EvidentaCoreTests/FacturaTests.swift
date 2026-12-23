import XCTest
@testable import EvidentaCore

final class FacturaTests: XCTestCase {
    /// Structura unei facturi Stripe din Irlanda, cu date fictive.
    func testFacturaInEngleza() {
        let b = BonCitit(linii: ["23:05 5G", "X Invoice-AB12CD34-0007.pdf", "Invoice AI", "Invoice number AB12CD34-0007", "Date of issue November 23, 2026", "Date due December 1, 2026",
            "Exemplu Ireland, Limited Bill to", "6th Floor, Example House Ana", "Ireland ana@exemplu.ro", "support@exemplu.com RO TIN 12345674", "IE VAT IE1234567AB",
            "€6.05 due November 23, 2026", "Description Qty Unit price Tax Amount", "Prepaid usage 1 €5.00 21% €5.00", "Subtotal €5.00", "Total excluding tax €5.00",
            "VAT - Romania (21% on €5.00) €1.05", "Total €6.05", "Amount due €6.05"])
        XCTAssertEqual(b.furnizor, "Exemplu Ireland, Limited"); XCTAssertEqual(b.numar, "AB12CD34-0007")
        XCTAssertEqual(b.total, Bani(605)); XCTAssertEqual(b.moneda, "EUR")
        XCTAssertEqual(b.data, Zi(2026, 11, 23)); XCTAssertEqual(b.origine, .ue)
    }
    func testFacturaSUA() {
        let b = BonCitit(linii: ["Receipt", "Receipt number 2211-9988", "Date paid Dec 3, 2026", "Example Labs, LLC", "United States", "EU372000000", "Amount paid $1,210.00"])
        XCTAssertEqual(b.furnizor, "Example Labs, LLC"); XCTAssertEqual(b.total, .lei(1_210)); XCTAssertEqual(b.moneda, "USD")
        XCTAssertEqual(b.origine, .afaraUE); XCTAssertEqual(b.data, Zi(2026, 12, 3)); XCTAssertEqual(b.numar, "2211-9988")
    }
    func testFacturaRomaneasca() {
        let b = BonCitit(linii: ["FACTURĂ", "Seria FF nr. 428031", "Data emiterii: 16.12.2026", "Furnizor: Găzduire Exemplu SRL", "CIF: RO1590082", "Client: Ana Marin PFA", "CIF: 14399840", "Subtotal 103,38", "Total TVA 21,71", "Total de plată 125,09 lei"])
        XCTAssertEqual(b.numar, "FF 428031"); XCTAssertEqual(b.total, Bani(12_509)); XCTAssertEqual(b.moneda, "RON")
        XCTAssertEqual(b.data, Zi(2026, 12, 16)); XCTAssertEqual(b.cif, "RO1590082"); XCTAssertNil(b.origine)
        XCTAssertTrue(b.furnizor?.contains("Găzduire Exemplu SRL") == true)
    }
    func testDate() {
        for (t, z) in [("23 decembrie 2026", Zi(2026, 12, 23)), ("12/23/2026", Zi(2026, 12, 23)), ("03/04/2026", Zi(2026, 4, 3)), ("5 Noi 2026", Zi(2026, 11, 5)), ("2026-01-09", Zi(2026, 1, 9))] {
            XCTAssertEqual(BonCitit(linii: [t]).data, z, t)
        }
        for t in ["Marina 12 2026", "February 30, 2026", "Total 12 2026"] { XCTAssertNil(BonCitit(linii: [t]).data, t) }
    }
    func testCursBNR() throws {
        let x = #"<Body><Cube date="2026-12-18"><Rate currency="EUR">5.3000</Rate><Rate currency="HUF" multiplier="100">1.4576</Rate></Cube><Cube date="2026-12-21"><Rate currency="EUR">5.3493</Rate></Cube></Body>"#
        let v = try XCTUnwrap(CursBNR(xml: x, moneda: "EUR", pana: Zi(2026, 12, 20)))   // duminică: cursul de vineri
        XCTAssertEqual(v.data, Zi(2026, 12, 18)); XCTAssertEqual(v.text, "5,3000")
        XCTAssertEqual(CursBNR(xml: x, moneda: "EUR", pana: Zi(2026, 12, 23))?.inLei(Bani(605)), Bani(3_236))
        XCTAssertEqual(CursBNR(xml: x, moneda: "HUF", pana: Zi(2026, 12, 18))?.inLei(.lei(1_000)), Bani(1_458))
        XCTAssertNil(CursBNR(xml: x, moneda: "EUR", pana: Zi(2026, 12, 17))); XCTAssertNil(CursBNR(xml: x, moneda: "USD", pana: Zi(2026, 12, 23)))
        XCTAssertNil(CursBNR(xml: x, moneda: "EUR", pana: Zi(2027, 2, 1))); XCTAssertNil(CursBNR(xml: "<html>eroare</html>", moneda: "EUR", pana: Zi(2026, 12, 23)))
    }
    func testCursFaraAntet() {
        XCTAssertEqual(CursBNR(xml: #"<Cube date="2026-12-21"><Rate currency="EUR">5.3493</Rate></Cube>"#, moneda: "EUR", pana: Zi(2026, 12, 21))?.inLei(Bani(605)), Bani(3_236))
    }
    func testCursBCE() throws {
        let x = "<Cube><Cube time='2026-12-22'><Cube currency='USD' rate='1.1700'/><Cube currency='HUF' rate='388.1'/><Cube currency='RON' rate='5.3489'/></Cube><Cube time='2026-12-21'><Cube currency='RON' rate='5.3000'/></Cube></Cube>"
        let e = try XCTUnwrap(CursBNR(bce: x, moneda: "EUR", pana: Zi(2026, 12, 23)))
        XCTAssertEqual(e.text, "5,3489"); XCTAssertFalse(e.oficial); XCTAssertEqual(e.data, Zi(2026, 12, 22))
        XCTAssertEqual(CursBNR(bce: x, moneda: "USD", pana: Zi(2026, 12, 23))?.text, "4,5717"); XCTAssertEqual(CursBNR(bce: x, moneda: "EUR", pana: Zi(2026, 12, 21))?.text, "5,3000")
        XCTAssertNil(CursBNR(bce: "<html>", moneda: "EUR", pana: Zi(2026, 12, 23))); XCTAssertNil(CursBNR(bce: x, moneda: "XXX", pana: Zi(2026, 12, 23)))
    }
    func testSoftwarePartial() {
        XCTAssertEqual(Categorie.software.fel(suma: .lei(100), procent: 60), .cheltuiala(.parteActivitate(procent: 60)))
        XCTAssertEqual(Categorie.software.fel(suma: .lei(100)), .cheltuiala(.integral))
    }
}
