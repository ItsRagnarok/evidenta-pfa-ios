import XCTest
@testable import EvidentaCore

final class FacturaTests: XCTestCase {
    /// Registrul se ține după ziua plății, nu după data facturii.
    func testZiuaPlatii() {
        func b(_ l: String...) -> BonCitit { BonCitit(linii: l) }
        let x = b("FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Scadentă la 2026-12-25", "Furnizor Client", "Proiecte Exemplu SRL Ana Marin", "CUI RO1590082 CNP 0000000000000", "Total 19,74 RON")
        XCTAssertEqual(x.numar, "FF-431000"); XCTAssertEqual(x.total, Bani(1_974)); XCTAssertEqual(x.data, Zi(2026, 12, 10)); XCTAssertEqual(x.platita, Zi(2027, 1, 1)); XCTAssertEqual(x.furnizor, "Proiecte Exemplu SRL"); XCTAssertFalse(x.ziuaPlatiiLipseste)
        for (t, z) in [("De achitat la 25.12.2026", nil), ("Neachitată la 25.12.2026", nil), ("Date paid December 3, 2026", Zi(2026, 12, 3)), ("Plătit pe 3 ianuarie 2027", Zi(2027, 1, 3))] as [(String, Zi?)] { XCTAssertEqual(b("Exemplu Ltd", t).platita, z, t) }
        XCTAssertEqual(b("Data plății", "03.12.2026").platita, Zi(2026, 12, 3)); XCTAssertTrue(b("FACTURA", "Data 03.12.2026").ziuaPlatiiLipseste); XCTAssertFalse(b("BON FISCAL", "03.12.2026").ziuaPlatiiLipseste)
        for (t, n) in [("Factură FF 431000", "FF 431000"), ("Factura fiscală #2211", "2211"), ("Factura din 2026", nil), ("Invoice June 2026", nil), ("Factura 10.12.2026", nil), ("Factura pe 12 luni", nil), ("Invoice AI", nil)] as [(String, String?)] { XCTAssertEqual(b(t).numar, n, t) }
    }
    /// Structura unei facturi Stripe din Irlanda, cu date fictive.
    func testFacturaInEngleza() {
        let b = BonCitit(linii: ["23:05 5G", "X Invoice-AB12CD34-0007.pdf", "Invoice AI", "Invoice number AB12CD34-0007", "Date of issue November 23, 2026", "Date due December 1, 2026",
            "Exemplu Ireland, Limited Bill to", "6th Floor, Example House Ana", "Ireland ana@exemplu.ro", "support@exemplu.com RO TIN 12345674", "IE VAT IE1234567AB",
            "€6.05 due November 23, 2026", "Description Qty Unit price Tax Amount", "Prepaid usage 1 €5.00 21% €5.00", "Subtotal €5.00", "Total excluding tax €5.00",
            "VAT - Romania (21% on €5.00) €1.05", "Total €6.05", "Amount due €6.05"])
        XCTAssertEqual(b.furnizor, "Exemplu Ireland, Limited"); XCTAssertEqual(b.numar, "AB12CD34-0007")
        XCTAssertEqual(b.total, Bani(605)); XCTAssertEqual(b.moneda, "EUR")
        XCTAssertEqual(b.data, Zi(2026, 11, 23)); XCTAssertEqual(b.origine, .ue); XCTAssertEqual(b.tva, Bani(105))
    }
    /// Aceleași rânduri ca în BonTest din Kotlin.
    func testTVAulDePeFactura() {
        func tva(_ l: [String]) -> Int64? { BonCitit(linii: ["Exemplu Ltd"] + l).tva?.valoare }
        let bune: [([String], Int64)] = [
            (["VAT - Romania (21% on €100.00) €21.00", "Total €121.00"], 2_100), (["MwSt. 19% 19,00 EUR", "Total 119,00 EUR"], 1_900), (["19% USt 19,00", "Total 119,00 EUR"], 1_900), (["IVA 22% 22,00", "Total 122,00 EUR"], 2_200),
            (["BTW 21% 21,00", "Total 121,00 EUR"], 2_100), (["GST 10.00", "Total 110.00 USD"], 1_000), (["Sales tax $1.60", "Total $21.60"], 160), (["Taxes 8.00", "Total $108.00"], 800), (["TVA 21% 21,00", "Total 121,00"], 2_100),
            (["Net 100.00 VAT 21.00", "Total 121.00 EUR"], 2_100), (["VAT 19% 100.00 19.00 119.00", "Total 119.00 EUR"], 1_900), (["VAT (21%)", "€21.00", "Total €121.00"], 2_100),
            (["VAT included 21.00", "Total €121.00"], 2_100), (["Total €121.00", "Includes VAT of €21.00"], 2_100), (["VAT 27% 27.00", "Total 127.00 EUR"], 2_700),
            (["VAT 19% 19.00", "VAT 7% 7.00", "Total VAT 26.00", "Total 226.00 EUR"], 2_600), (["VAT €21.00 (RON 107.10)", "Total €121.00"], 2_100)]
        for (l, t) in bune { XCTAssertEqual(tva(l), t, "\(l)") }
        for l in [["VAT 0% 0.00"], ["VAT number IE 1234567.10"], ["VAT 21.00%"], ["VAT 21%"], ["Total excl. VAT 10.00"], ["Hosting incl. VAT 12.10"], ["Tax invoice 20.10"], ["Tax date 16.12.2026"], ["Taxi 12.00"], ["VAT 28.00"], ["VAT RON 20.00"], ["VAT 19% 19.00", "VAT 7% 7.00"], ["VAT 21.00", "Reverse charge"], ["Reverse-charge: VAT 21.00"]] {
            XCTAssertNil(tva(l + ["Total €121.00"]), "\(l)")
        }
        XCTAssertNil(tva(["VAT 21.00"]))
    }
    func testTotalulCuTVA() {
        let l: [([String], Int64?)] = [
            // Totalul obișnuit are întâietate, ca înainte.
            (["TOTAL LEI 121,00", "TVA INCLUS IN TOTAL 21,00"], 12100), (["Total EUR 121.00", "VAT included in total EUR 21.00"], 12100), (["Total $121.00", "Total includes VAT of $21.00"], 12100), (["Total amount 119.00", "Total amount includes 19% VAT: 19.00"], 11900), (["Total cu TVA 21% 121,00", "Total cu TVA 11% 111,00", "TOTAL 232,00 lei"], 23200), (["Total cu TVA 1.210,00", "Avans incasat 210,00", "TOTAL 1.000,00 lei"], 100000), (["Total cu TVA 60,50", "Total cu TVA 60,50", "TOTAL 121,00 lei"], 12100), (["TOTAL cu TVA 99,95", "Rotunjire 0,05", "TOTAL 100,00"], 10000),
            (["Total (incl. VAT) €121.00"], 12_100), (["Total 100,00", "MwSt 19,00", "Total inkl. MwSt 119,00 EUR"], 11_900), (["TOTAL (TVA inclus) 121,00"], 12_100), (["Total cu TVA 121,00"], 12_100), (["Total €121.00 (incl. 21.00% VAT €21.00)"], 12_100), (["Total incl. VAT", "€121.00"], nil),
            (["Subtotal incl. VAT 50.00", "Total 60.00"], 6_000), (["Total excl. VAT 100.00", "Total 121.00"], 12_100), (["Total VAT 21.00", "Total 121.00"], 12_100), (["Total incl. VAT 121.00", "Amount due 21.00"], 2_100),
            // Un cap de tabel nu e total, iar „TOTAL TVA” e doar TVA-ul.
            (["Denumire Cant Pret Total cu TVA", "Gazduire web 1 60,50", "Domeniu 1 60,50", "TOTAL 121,00 lei"], 12_100), (["Description Qty Total (incl. VAT)", "Hosting 1 €60.50", "Backup 1 €60.50", "Total €121.00"], 12_100),
            (["TOTAL LEI 121,00", "TOTAL TVA INCLUS 21,00"], 12_100), (["TOTAL TVA INCLUS 21,00"], nil)]
        for (x, t) in l { XCTAssertEqual(BonCitit(linii: x).total?.valoare, t, "\(x)") }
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
