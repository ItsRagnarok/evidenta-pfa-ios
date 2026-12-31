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
    func testFacturiSiPlatiFataInFata() throws {
        var r = Registru(); let azi = Zi(2026, 12, 31), chelt = FelOperatiune.cheltuiala(.integral)
        func scrie(_ z: Zi, _ doc: String, _ b: Int64, _ fel: FelOperatiune, _ sursa: String?, _ c: Categorie? = nil) throws -> Int { try r.adauga(data: z, document: doc, explicatie: "X", suma: Bani(b), mod: .banca, fel: fel, categorie: c, sursa: sursa) }
        let venit = try scrie(Zi(2026, 12, 3), "Extras 12.2026", 50_000, .venit, "banca:1"); _ = try scrie(Zi(2026, 12, 3), "TC 0001", 60_000, .venit, "banca:2"); _ = try scrie(Zi(2026, 12, 4), "Extras 12.2026", 70_000, .incasareNeimpozabila, "banca:3")
        _ = try scrie(Zi(2026, 12, 4), "Extras 12.2026", 80_000, .venit, nil); _ = try scrie(Zi(2025, 12, 29), "Extras 12.2025", 90_000, .venit, "banca:4"); let margine = try scrie(Zi(2025, 12, 30), "Extras 12.2025", 100, .venit, "banca:5")
        let veche = try scrie(Zi(2026, 12, 5), "Extras 12.2026", 1_000, chelt, "banca:6", .altele), noua = try scrie(Zi(2026, 12, 22), "Extras 12.2026", 121_000, chelt, "banca:7", .altele)
        let cuAct = try scrie(Zi(2026, 12, 23), "Extras 12.2026", 2_000, chelt, "banca:8", .altele); _ = try scrie(Zi(2026, 12, 23), "Extras 12.2026", 300, chelt, "banca:9", .comisioane)
        let stornata = try scrie(Zi(2026, 12, 24), "Extras 12.2026", 4_000, chelt, "banca:10", .altele); _ = try r.storneaza(stornata, data: Zi(2026, 12, 25), motiv: "greșit")
        func f(_ id: String, _ s: Zi?, _ rest: Int64, _ t: FacturaDeIncasat.PlataTrecuta? = nil, _ m: String = "RON") -> FacturaDeIncasat { .init(id: id, serie: "TC", numar: id, client: "Client", emisa: Zi(2026, 12, 1), scadenta: s, total: Bani(rest), rest: Bani(rest), moneda: m, inSPV: nil, link: nil, dinRegistru: t) }
        func p(_ id: String, _ s: [(String, String)] = []) throws -> FacturaPrimita { try lista { t in s.reduce(t.replacingOccurrences(of: "3000000001", with: id)) { $0.replacingOccurrences(of: $1.0, with: $1.1) } }.primite[0] }
        let a = try p("a")
        let x = FacturiSiPlati(registru: r, facturi: [f("1", nil, 100), f("2", Zi(2027, 1, 5), 200), f("3", Zi(2026, 12, 30), 300), f("4", Zi(2026, 12, 1), 400), f("5", Zi(2026, 11, 1), 500, .init(data: azi, suma: Bani(500), mod: .banca)), f("6", Zi(2027, 1, 9), 600, nil, "EUR")],
            primite: [a, try p("b", [("HX 4471", "B 2"), ("\"total\":121000", "\"total\":5000"), ("\"scadenta\":\"2027-01-19\",", "")]), try p("c", [("noua", "folosita")]), try p("d", [("noua", "ascunsa")]), try p("e", [("\"tip\":\"factura\"", "\"tip\":\"credit\"")]), try p("g", [("HX 4471", "TC-0001"), ("\"total\":121000", "\"total\":60000")]), try p("h", [("\"platit\":0", "\"platit\":0,\"dePlata\":0")]), try p("i", [("HX 4471", "I 9"), ("RON", "EUR")])], azi: azi) { $0 == cuAct }
        XCTAssertEqual(x.dePrimit.map(\.id), ["4", "3", "2", "6", "1"]); XCTAssertEqual(x.totalDePrimit, Bani(1_000))
        XCTAssertEqual(x.dePlatit.map(\.id), ["b", "a", "g", "i"]); XCTAssertEqual(x.parPlatite, ["a"]); XCTAssertEqual(x.totalDePlatit, Bani(65_000))
        XCTAssertEqual(x.incasariFara.map(\.id), [venit, margine]); XCTAssertEqual(x.totalIncasariFara, Bani(50_100)); XCTAssertEqual(x.platiFara.map(\.id), [noua, veche]); XCTAssertEqual(x.totalPlatiFara, Bani(122_000))
        XCTAssertFalse(x.totulSePotriveste); XCTAssertTrue(FacturiSiPlati(registru: Registru(), facturi: [], primite: [try p("c", [("noua", "folosita")])], azi: azi) { _ in false }.totulSePotriveste)
    }
}
