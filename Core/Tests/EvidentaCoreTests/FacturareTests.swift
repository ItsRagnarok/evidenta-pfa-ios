import XCTest
@testable import EvidentaCore

/// Aceleași cazuri sunt verificate și în Kotlin, în FacturareTest.
final class FacturareTests: XCTestCase {
    private let document = #"{"id":"d-1","tip":"factura","serie":"TC","numar":"0014","document":"TC 0014","emisa":"2026-12-10","scadenta":"2026-12-20","client":"Studio Nord SRL","total":283750,"moneda":"RON","rest":83750,"stare":"intarziata","trimisa":{"la":1798648785,"catre":"a@exemplu.ro"},"continut":{"furnizor":{"denumire":"Marin Ana PFA","cui":"12345674"},"client":{"nume":"Studio Nord SRL","cui":"RO10000008","oras":"Cluj-Napoca","tara":"RO"},"linii":[{"nume":"Creare site","um":"serv","cant":1000,"pret":240000,"valoare":240000},{"nume":"Fotografii","um":"buc","cant":12500,"pret":3500,"valoare":43750}],"total":283750,"moneda":"RON","temei":"x","mentiuni":"","stil":{"model":"clasic"}},"incasari":[{"data":"2026-12-15","suma":200000,"tip":"Ordin de plata","document":"Banca"}],"stornata":null,"facturata":null,"lipsaXml":null}"#
    func testCantitatile() {
        for (t, m) in [("1", 1000), ("1,5", 1500), ("12.25", 12250), ("0,001", 1), ("1000", 1_000_000)] as [(String, Int64)] { XCTAssertEqual(Cantitate.citeste(t), m, t) }
        for t in ["", "0", "a", "1,2345", "-1", ",5", "1,2,3", "12345678"] { XCTAssertNil(Cantitate.citeste(t), t) }
        for (m, t) in [(1000, "1"), (1500, "1,5"), (1_234_050, "1.234,05"), (-2000, "-2"), (0, "0")] as [(Int64, String)] { XCTAssertEqual(Cantitate.text(m), t) }
    }
    func testValorileCaPeServer() {
        for (c, p, v) in [(12_500, 3_500, 43_750), (333, 100, 33), (335, 100, 34), (-335, 100, -34), (1, 1, 0), (10_000_000_000, 99_999_999, 999_999_990_000_000)] as [(Int64, Int64, Int64)] { XCTAssertEqual(LinieFactura(nume: "x", cant: c, pret: p).suma, Bani(v)) }
    }
    func testNumaratul() {
        for (n, t) in [(0, "0 zile"), (1, "o zi"), (2, "2 zile"), (19, "19 zile"), (20, "20 de zile"), (100, "100 de zile"), (101, "101 zile"), (119, "119 zile"), (120, "120 de zile")] { XCTAssertEqual(numarat(n, "o zi", "zile"), t) }
    }
    func testDePlataPeMonede() throws {
        func f(_ s: [(String, String)]) throws -> DocumentFactura { try JSONDecoder().decode(DocumentFactura.self, from: Data(s.reduce(document) { $0.replacingOccurrences(of: $1.0, with: $1.1) }.utf8)) }
        let eur = ("\"moneda\":\"RON\"", "\"moneda\":\"EUR\""), l = [try f([]), try f([eur]), try f([eur, ("\"rest\":83750", "\"rest\":250")]), try f([("RON", "USD"), ("\"rest\":83750", "\"rest\":0")]), try f([("RON", "USD"), ("intarziata", "stornata")])]
        XCTAssertEqual(l.dePlata, Bani(83_750)); XCTAssertEqual(l.facturat, Bani(283_750)); XCTAssertEqual(l.dePlataInValuta, ["840,00 EUR"])
        XCTAssertEqual(l[0].eticheta(Zi(2027, 1, 14)), "Întârzie 25 de zile")
    }
    func testDocumentulEmis() throws {
        let b = Data(document.utf8), f = try JSONDecoder().decode(DocumentFactura.self, from: b), d = try JSONDecoder().decode(DetaliiFactura.self, from: b)
        XCTAssertEqual(f.suma, "2.837,50 lei"); XCTAssertEqual(f.eticheta(Zi(2026, 12, 23)), "Întârzie 3 zile"); XCTAssertEqual(f.eticheta(Zi(2026, 12, 21)), "Întârzie o zi"); XCTAssertEqual(f.numeTip, "Factură"); XCTAssertEqual(d.continut.linii.totalFactura, Bani(283_750)); XCTAssertEqual(d.continut.client.detaliu, "CUI RO10000008, Cluj-Napoca"); XCTAssertEqual(d.incasari[0].suma, 200_000); XCTAssertNil(d.stornata)
        XCTAssertNil(f.cui); XCTAssertEqual(try JSONDecoder().decode(DocumentFactura.self, from: Data(document.replacingOccurrences(of: #""client":"Studio Nord SRL","total""#, with: #""client":"Studio Nord SRL","cui":"RO10000008","total""#).utf8)).cui, "RO10000008")
    }
    func testDocumentulNou() throws {
        var c = ParteFactura(nume: "Studio Nord SRL", cui: "RO10000008", oras: "Cluj-Napoca"); c.adresa = "Str. 1"; c.judet = "CJ"
        var n = DocumentNou(tip: "factura", client: c, linii: [LinieFactura(nume: "Site", um: "serv", cant: 1500, pret: 200)], emisa: Zi(2026, 12, 23), scadenta: Zi(2027, 1, 2), serie: "TC", cheie: "cheie-1"); n.curs = "5,0123"
        XCTAssertNil(n.lipsa); let j = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(n)) as? [String: Any]); XCTAssertEqual(j["scadenta"] as? String, "2027-01-02"); XCTAssertEqual(j["curs"] as? Double, 5.0123); XCTAssertEqual(((j["linii"] as? [[String: Any]])?[0]["cant"] as? NSNumber)?.int64Value, 1500); XCTAssertEqual(j["cheie"] as? String, "cheie-1")
        XCTAssertNil(j["culoare"]); var colorat = n; colorat.culoare = "#0f766e"; XCTAssertEqual((try JSONSerialization.jsonObject(with: JSONEncoder().encode(colorat)) as? [String: Any])?["culoare"] as? String, "#0f766e")
        func cu(_ f: (inout DocumentNou) -> Void) -> String? { var x = n; f(&x); return x.lipsa }
        for (x, m) in [(cu { $0.client = ParteFactura() }, "numele"), (cu { $0.client.cui = "10000009" }, "CUI"), (cu { $0.client.oras = " " }, "adresa clientului"), (cu { $0.client.judet = "B"; $0.client.oras = "București" }, "sectorul"), (cu { $0.linii = [] }, "cel puțin"), (cu { $0.linii[0].nume = " " }, "ce vinzi"), (cu { $0.linii[0].pret = 0 }, "prețul"), (cu { $0.scadenta = Zi(2026, 12, 1) }, "înaintea")] { XCTAssertTrue(x?.contains(m) == true, m) }
        XCTAssertNil(cu { $0.client = ParteFactura(nume: "Ion", cui: "1900101410011", oras: "Sector 1"); $0.client.adresa = "Str. 1"; $0.client.judet = "B" }); XCTAssertNil(cu { $0.client = ParteFactura(nume: "GmbH", cui: "DE123456789"); $0.client.tara = "DE" })
    }
    func testAdresaPentruAnaf() {
        func p(_ j: String, _ o: String, _ a: String, _ t: String = "RO") -> ParteFactura { var x = ParteFactura(nume: "X", oras: o); x.adresa = a; x.judet = j; x.tara = t; return x }
        for (j, o, a, bun) in [("B", "Sector 3", "Str. 1", true), ("B", "Sectorul 3", "Str. 1", true), ("B", "București 030167", "Str. 1", false), ("B", "București", "Str. 1, Sector 4", true), ("B", "București", "Str. 14", false), ("Caras Severin", "Resita", "Str. 2", false), ("CS", "Reșița", "Str. 2", true), ("", "Cluj", "Str. 1", false)] { XCTAssertEqual(p(j, o, a).lipsaAdresei == nil, bun, "\(j), \(o), \(a)") }
        XCTAssertNil(p("", "", "", "DE").lipsaAdresei); XCTAssertEqual(p("Caras Severin", "", "").cuJudetBun.judet, ""); XCTAssertEqual(p("CJ", "", "").cuJudetBun.judet, "CJ"); XCTAssertEqual(p("Bayern", "", "", "DE").cuJudetBun.judet, "Bayern")
    }
    func testDrumulSpreAnaf() throws {
        func cu(_ stare: String, _ spv: String, _ anaf: String, _ eroare: String = "null") throws -> DocumentFactura { try JSONDecoder().decode(DocumentFactura.self, from: Data(document.replacingOccurrences(of: #""stare":"intarziata""#, with: #""stare":"\#(stare)","spv":\#(spv),"anaf":\#(anaf),"anafEroare":\#(eroare)"#).utf8)) }
        let azi = Zi(2026, 12, 23)
        XCTAssertEqual(try cu("neplatita", "false", "null").eticheta(azi), "De încărcat în SPV"); XCTAssertNil(try cu("neplatita", "true", "\"ok\"").eticheta(azi)); XCTAssertNil(try cu("neplatita", "null", "null").eticheta(azi)); XCTAssertEqual(try cu("emisa", "false", "\"nok\"").eticheta(azi), "Respinsă de ANAF"); XCTAssertEqual(try cu("neplatita", "false", "\"nesigur\"").eticheta(azi), "În lucru la ANAF"); XCTAssertEqual(try cu("platita", "false", "null").eticheta(azi), "Încasată")
        XCTAssertEqual(try cu("neplatita", "false", "\"nok\"", "\"Lipsește strada.\"").explicatieAnaf, "ANAF a respins-o, deci nu e în e-Factura. Lipsește strada. Dacă greșeala e în factură, storneaz-o și fă alta; altfel, trimite-o din nou."); XCTAssertEqual(try cu("neplatita", "false", "\"detrimis\"").explicatieAnaf, "Pleacă singură în câteva minute.")
        XCTAssertEqual(try cu("neplatita", "false", "\"detrimis\"", "\"ANAF e aglomerat.\"").explicatieAnaf, "ANAF e aglomerat."); XCTAssertEqual(try cu("neplatita", "false", "null", "\"Alt CUI.\"").explicatieAnaf, "Alt CUI."); XCTAssertFalse(try cu("neplatita", "false", "\"nesigur\"").sePoateBifa); let m = try cu("neplatita", "false", "\"nesigur\"", "null,\"anafManual\":true"); XCTAssertTrue(m.sePoateBifa); XCTAssertTrue(m.explicatieAnaf!.hasPrefix("ANAF nu ne-a spus")); XCTAssertFalse(try cu("neplatita", "true", "\"ok\"").sePoateBifa)
        for (a, da) in [("null", true), ("\"nok\"", true), ("\"detrimis\"", true), ("\"trimite\"", false), ("\"prelucrare\"", false), ("\"nesigur\"", false)] { XCTAssertEqual(try cu("neplatita", "false", a).sePoateTrimite, da, a) }; XCTAssertFalse(try cu("neplatita", "true", "\"ok\"").sePoateTrimite); XCTAssertFalse(try cu("neplatita", "null", "null").sePoateTrimite)
    }
    func testSetarile() throws {
        var s = try JSONDecoder().decode(Facturare.self, from: Data(##"{"gata":true,"emitent":{"denumire":"Marin Ana PFA","cui":"12345674","adresa":"Str. 1","oras":"Oradea","judet":"BH"},"model":"modern","culoare":"#0f766e","mentiuni":"","scadentaZile":15,"stoc":true,"um":"buc","sigla":null,"serii":[{"serie":"TC","tip":"factura","urmator":15,"cifre":4,"implicita":true,"inchisa":false,"text":"TC 0015"},{"serie":"V","tip":"factura","urmator":1,"cifre":4,"implicita":false,"inchisa":true,"text":"V 0001"}],"modele":[{"cheie":"clasic","nume":"Clasic"}],"culori":["#2337e0"],"judete":{"BH":"Bihor"},"trimite":true}"##.utf8))
        XCTAssertNil(s.lipsa); XCTAssertEqual(s.seriiDe("factura").map(\.text), ["TC 0015"]); XCTAssertTrue(s.seriiDe("chitanta").isEmpty); s.emitent.cui = "1"; XCTAssertNotNil(s.lipsa)
    }
}
