import XCTest
@testable import EvidentaCore

final class OblioTests: XCTestCase {
    private func f(_ id: Int, _ nr: String, collects: String, extra: String = "") -> String {
        #"{"id":"\#(id)","draft":"0","canceled":"0","seriesName":"FCT","number":"\#(nr)","currency":"RON","total":"51.2700","client":{"name":"Client \#(id)"}\#(extra)\#(collects.isEmpty ? "" : ",\"collects\":" + collects)}"#
    }
    private func c(_ d: String, _ v: String, _ t: String = "Ordin de plata", _ n: String = "OP 1") -> String { #"{"issueDate":"\#(d)","type":"\#(t)","number":"\#(n)","value":\#(v)}"# }
    private func citeste(_ facturi: String...) throws -> [FacturaOblio] {
        try JSONDecoder().decode(RaspunsOblio<[FacturaOblio]>.self, from: Data(#"{"status":200,"statusMessage":"Success","data":[\#(facturi.joined(separator: ","))]}"#.utf8)).data
    }
    private func import_(_ x: [FacturaOblio], _ r: Registru = Registru()) -> ImportOblio { ImportOblio(x, registru: r, an: 2026, azi: Zi(2026, 12, 23)) }
    private var gol: Evidenta { Evidenta(nume: "T", profil: .init(forma: .pfa, regim: .real)) }

    func testIncasariPartialeSiTipuri() throws {
        let i = import_(try citeste(f(1, "0126", collects: "[\(c("2026-03-02", "428.4")),\(c("2026-02-01 10:00:00", "\"51.2700\"", "Chitanta"))]"), f(2, "0127", collects: "[]")))
        XCTAssertEqual(i.propuneri.map(\.suma), [Bani(5_127), Bani(42_840)])
        XCTAssertEqual(i.propuneri.map(\.mod), [.numerar, .banca]); XCTAssertEqual(i.propuneri[0].document, "FCT 0126")
        XCTAssertEqual(i.neincasate, 1); XCTAssertFalse(i.faraDetalii)
        XCTAssertEqual(ImportOblio.mod("Bon fiscal card"), .banca); XCTAssertEqual(ImportOblio.mod("Bon fiscal"), .numerar)
    }
    func testVenitulEsteLaDataIncasarii() throws {
        let i = import_(try citeste(f(1, "1", collects: "[\(c("2025-12-31", "10")),\(c("2026-01-01", "20")),\(c("2026-12-24", "30"))]")))
        XCTAssertEqual(i.propuneri.map(\.suma), [.lei(20)])
    }
    func testNuImportaDeDouaOri() throws {
        let x = try citeste(f(1, "1", collects: "[\(c("2026-03-02", "100")),\(c("2026-03-02", "100"))]"))
        var e = gol; let p = import_(x).propuneri
        XCTAssertEqual(Set(p.map(\.id)).count, 2); XCTAssertEqual(p.map(\.stare), [.noua, .noua])
        try e.importa(p); try e.importa(p)
        XCTAssertEqual(e.situatie(an: 2026).venitBrut, .lei(200))
        let d = try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e))
        XCTAssertEqual(import_(x, d.registru).propuneri.map(\.stare), [.importata, .importata])
        try e.storneaza(1, data: Zi(2026, 4, 1), motiv: "x")
        XCTAssertEqual(import_(x, e.registru).propuneri.map(\.stare), [.stornata, .importata])
    }
    func testPosibilDublu() throws {
        var e = gol; try e.incasare(data: Zi(2026, 3, 4), document: "x", explicatie: "", suma: .lei(100), mod: .banca)
        let x = try citeste(f(1, "1", collects: "[\(c("2026-03-02", "100"))]"))
        XCTAssertEqual(import_(x, e.registru).propuneri[0].stare, .posibilDublu)
        // Modificată în Oblio după import; altă factură cu aceeași sumă rămâne nouă.
        var g = gol; try g.importa(import_(x).propuneri)
        let y = try citeste(f(1, "1", collects: "[\(c("2026-03-09", "100"))]"), f(2, "2", collects: "[\(c("2026-03-02", "100"))]"))
        XCTAssertEqual(import_(y, g.registru).propuneri.map(\.stare), [.noua, .posibilDublu])
        // A doua rată egală nu e dublură.
        let z = try citeste(f(1, "1", collects: "[\(c("2026-03-02", "100")),\(c("2026-04-02", "100"))]"))
        XCTAssertEqual(import_(z, g.registru).propuneri.map(\.stare), [.importata, .noua])
    }
    func testExcluse() throws {
        var e = gol; e.inchideLuna(an: 2026, luna: 1)
        let s = f(1, "1", collects: "[\(c("2026-01-05", "10")),\(c("2026-02-05", "-10")),\(c("0000-00-00", "10"))]")
        let v = f(2, "2", collects: "{\"3\":\(c("2026-02-05", "10"))}").replacing("RON", with: "EUR")
        let a = f(3, "3", collects: "[\(c("2026-02-05", "10"))]").replacing(#""canceled":"0""#, with: #""canceled":1"#)
        let i = import_(try citeste(s, v, a), e.registru)
        XCTAssertEqual(i.propuneri.map(\.stare), [.lunaInchisa, .negativa, .valuta("EUR")]); XCTAssertEqual(i.necitite, 1)
        XCTAssertFalse(i.propuneri.contains(where: \.sePoateAlege))
        try e.importa(i.propuneri); XCTAssertTrue(e.registru.operatiuni.isEmpty)
    }
    func testFaraDetaliiSiRaspunsGresit() throws {
        XCTAssertTrue(import_(try citeste(f(1, "1", collects: ""))).faraDetalii)
        XCTAssertThrowsError(try citeste(f(1, "1", collects: "\"?\"")))
        XCTAssertThrowsError(try citeste("{\"altceva\":1}"))
    }
    func testDateVechiFaraSursa() throws {
        var e = gol; try e.incasare(data: Zi(2026, 3, 4), document: "x", explicatie: "", suma: .lei(1), mod: .banca)
        let t = String(decoding: try JSONEncoder().encode(e), as: UTF8.self); XCTAssertFalse(t.contains("sursa"))
        XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: Data(t.utf8)).registru.operatiuni.count, 1)
    }
    func testFormularSiData() {
        XCTAssertEqual(FormularOblio.codifica([("client_id", "a+b@x.ro"), ("client_secret", "1&2=ț")]), "client_id=a%2Bb%40x.ro&client_secret=1%262%3D%C8%9B")
        XCTAssertNil(Zi(iso: "2026-02-30")); XCTAssertNil(Zi(iso: "")); XCTAssertEqual(Zi(iso: "2026-02-28T00:00"), Zi(2026, 2, 28))
    }

    func testEFacturaNetrimisa() throws {
        func s(_ d: String, _ sent: String, _ cod: String) -> String { ",\"issueDate\":\"\(d)\",\"einvoiceStatus\":{\"sent\":\(sent),\"code\":\(cod)}" }
        let x = try citeste(f(1, "1", collects: "[]", extra: s("2026-12-18", "false", "0")), f(2, "2", collects: "[]", extra: s("2026-12-18", "true", "1")),
                            f(3, "3", collects: "[]", extra: s("2026-12-18", "false", "-1")), f(4, "4", collects: "[]"), f(5, "5", collects: "[]", extra: s("2026-09-01", "false", "0")))
        let n = FacturaNetrimisa.gaseste(x, azi: Zi(2026, 12, 23))
        // Emisă vineri 18 decembrie; 25 și 26 sunt sărbători legale: termenul e luni, 28 decembrie.
        XCTAssertEqual(n.map(\.document), ["FCT 1"]); XCTAssertEqual(n.first?.termen, Zi(2026, 12, 28))
    }
}
