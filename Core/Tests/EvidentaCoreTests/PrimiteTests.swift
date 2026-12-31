import XCTest
@testable import EvidentaCore

final class PrimiteTests: XCTestCase {
    private func lista(_ f: (String) -> String = { $0 }) throws -> FacturaPrimita.Lista { try JSONDecoder().decode(FacturaPrimita.Lista.self, from: Data(f(#"{"primite":[{"id":"3000000001","tip":"factura","numar":"HX 4471","emisa":"2026-12-20","scadenta":"2027-01-19","moneda":"RON","total":121000,"tva":21000,"platit":0,"furnizor":{"nume":"Hârtie SRL","cui":"RO10000008","adresa":"Str. 1","tara":"RO"},"client":{"nume":"Marin Ana PFA"},"note":"","stare":"noua","pana":"2027-12-30"},{"id":"3000000002","tip":"credit","numar":"S 1","emisa":"2026-12-21","scadenta":null,"moneda":"EUR","total":-5000,"tva":0,"furnizor":{"nume":" ","cui":"","adresa":"","tara":"DE"},"note":"","stare":"noua","pana":"2027-12-30"}],"dupa":"2026-12-20|3000000001","verificate":1,"noi":2}"#).utf8)) }
    func testSeCitesteLista() throws {
        let l = try lista(), a = l.primite[0], b = l.primite[1]; XCTAssertEqual(l.dupa, "2026-12-20|3000000001"); XCTAssertEqual(l.noi, 2); XCTAssertEqual(a.suma, "1.210,00 lei"); XCTAssertEqual(b.suma, "-50,00 EUR"); XCTAssertEqual(b.nume, "Furnizor fără nume"); XCTAssertTrue(b.eStorno)
        XCTAssertEqual(a.eticheta(Zi(2027, 1, 19)), "Nouă"); XCTAssertEqual(a.eticheta(Zi(2027, 1, 20)), "Termen depășit"); XCTAssertEqual(b.eticheta(Zi(2027, 1, 1)), "Storno")
        XCTAssertEqual(try lista { $0.replacingOccurrences(of: "noua", with: "folosita") }.primite[0].eticheta(Zi(2027, 2, 1)), "La cheltuieli"); XCTAssertEqual(try lista { $0.replacingOccurrences(of: "noua", with: "ascunsa") }.primite[0].eticheta(Zi(2027, 1, 1)), "Ascunsă")
    }
    func testIsiGasestePlata() throws {
        let a = try lista().primite[0]; var r = Registru(); func plata(_ z: Zi, _ b: Int64) throws -> Int { try r.adauga(data: z, document: "Extras \(b)", explicatie: "X", suma: Bani(b), mod: .banca, fel: .cheltuiala(.integral)) }
        let departe = try plata(Zi(2026, 12, 1), 121_000), aproape = try plata(Zi(2026, 12, 22), 121_000); _ = try plata(Zi(2026, 12, 21), 120_999); _ = try plata(Zi(2026, 11, 10), 121_000); let cuAct = try plata(Zi(2026, 12, 20), 121_000)
        _ = try r.adauga(data: Zi(2026, 12, 20), document: "F 1", explicatie: "Client", suma: Bani(121_000), mod: .banca, fel: .venit)
        XCTAssertEqual(a.platiPotrivite(r) { $0 == cuAct }.map(\.id), [aproape, departe]); XCTAssertTrue(try lista { $0.replacingOccurrences(of: "RON", with: "EUR") }.primite[0].platiPotrivite(r) { _ in false }.isEmpty)
    }
    func testStieCeEDejaTrecut() throws {
        func a(_ tip: String = "factura") throws -> FacturaPrimita { try lista { $0.replacingOccurrences(of: #""tip":"factura""#, with: #""tip":"\#(tip)","dePlata":81000"#) }.primite[0] }
        func cu(_ doc: String, _ b: Int64, _ n: String) throws -> Registru { var r = Registru(); _ = try r.adauga(data: Zi(2026, 12, 22), document: doc, explicatie: n, suma: Bani(b), mod: .banca, fel: .cheltuiala(.integral)); return r }
        for (r, da) in [(try cu("hx-4471", 81_000, "X"), true), (try cu("HX 4471", 121_000, "X"), true), (try cu("HX4471", 5_000, "HÂRTIE  SRL"), true), (try cu("HX 4471", 5_000, "X"), false), (try cu("HX 447", 81_000, "Hârtie SRL"), false)] { XCTAssertEqual(try a().inRegistru(r) != nil, da) }
        XCTAssertEqual(try a().platiPotrivite(cu("Extras", 81_000, "X")) { _ in false }.count, 1); XCTAssertTrue(try a().platiPotrivite(cu("Extras", 121_000, "X")) { _ in false }.isEmpty); XCTAssertEqual(try a().eticheta(Zi(2027, 1, 1), eInRegistru: true), "La cheltuieli")
        for t in ["autofactura", "necitita", "credit"] { let x = try a(t); XCTAssertFalse(x.seCheltuie); XCTAssertNotNil(x.lamurire); XCTAssertNil(x.inRegistru(try cu("HX 4471", 81_000, "X"))) }; XCTAssertNil(try a().lamurire); XCTAssertEqual(try lista().primite[0].plata, Bani(121_000))
    }
}
