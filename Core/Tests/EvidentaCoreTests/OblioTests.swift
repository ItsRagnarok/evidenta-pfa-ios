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

    func testProduseleDinOblio() throws {
        struct R: Decodable { let data: [ProdusOblio] }
        let p = try JSONDecoder().decode(R.self, from: Data(#"{"data":[{"name":"Montare","code":"M1","measuringUnit":"ora","price":"119.00","currency":"RON"},{"name":"Birou","measuringUnit":"","stock":[{"quantity":2,"price":200.5,"currency":"RON"}]},{"name":"Extern","price":"50","currency":"EUR"},{"name":"Gol"},{"name":" "}]}"#.utf8)).data
        let b = MutareOblio.bucati((0..<501).map { ClientFactura(nume: "C\($0)") }, p, odata: true)
        XCTAssertEqual(b[0].produse.map { "\($0.nume) \($0.um) \($0.pret) \($0.cod)" }, ["Montare ora 11900 M1", "Birou buc 20050 ", "Extern buc 0 ", "Gol buc 0 "])
        XCTAssertEqual(b.map(\.oblio), [false, true]); XCTAssertEqual(b.map(\.clienti.count), [500, 1]); XCTAssertEqual(MutareOblio.bucati([], [], odata: true).count, 1)
        let j = String(decoding: try JSONEncoder().encode(b[1]), as: UTF8.self); XCTAssertTrue(j.contains(#""noi":true"#)); XCTAssertTrue(j.contains(#""odata":true"#))
        XCTAssertEqual(MutareOblio.spune(21, 1), "Din Oblio: 21 de clienți și un produs"); XCTAssertEqual(MutareOblio.spune(0, 0), "Totul din Oblio era deja aici")
    }
    /// La început de an, încasările din decembrie marcate târziu se anunță și ele.
    func testAniiDinOblio() {
        XCTAssertEqual(ImportOblio.aniDeAnuntat(Zi(2027, 1, 1)), 2026...2027); XCTAssertEqual(ImportOblio.aniDeAnuntat(Zi(2027, 5, 26)), 2027...2027); XCTAssertEqual(ImportOblio.ani(Zi(2027, 1, 1)), 2025...2027)
    }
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
        // Două rate egale în aceeași zi, una scrisă de mână: a doua încă se poate alege.
        let w = try citeste(f(1, "1", collects: "[\(c("2026-03-02", "100")),\(c("2026-03-02", "100"))]"))
        var h = gol; try h.incasare(data: Zi(2026, 3, 2), document: "FCT 1", explicatie: "Client 1", suma: .lei(100), mod: .banca); XCTAssertEqual(import_(w, h.registru).propuneri.map(\.stare), [.importata, .posibilDublu])
        try h.incasare(data: Zi(2026, 3, 2), document: "FCT 1", explicatie: "Client 1", suma: .lei(100), mod: .banca); XCTAssertEqual(import_(w, h.registru).propuneri.map(\.stare), [.importata, .importata])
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

/// Aceleași cazuri sunt verificate și în Kotlin, în FacturiOblioTest.
final class FacturiOblioTests: XCTestCase {
    private let azi = Zi(2026, 12, 30)
    private var gol: Evidenta { Evidenta(nume: "Ana Marin", profil: .init(forma: .pfa, regim: .real)) }
    private func f(_ id: Int, _ client: String, _ total: String, _ collects: String = "[]", emisa: String = "2026-12-01", scadenta: String = "2026-12-18", moneda: String = "RON", spv: String = #"{"text":"Neconfigurat","sent":false,"code":-1}"#) -> String {
        #"{"id":"\#(id)","draft":"0","canceled":"0","seriesName":"AM","number":"00\#(id)","currency":"\#(moneda)","issueDate":"\#(emisa)","dueDate":"\#(scadenta)","total":"\#(total)","link":"https://www.oblio.eu/f/\#(id)","einvoiceStatus":\#(spv),"client":{"name":"\#(client)"},"collects":\#(collects)}"#
    }
    private func c(_ d: String, _ v: String) -> String { #"[{"issueDate":"\#(d)","type":"Ordin de plata","number":"1","value":\#(v)}]"# }
    private func citeste(_ x: String...) throws -> [FacturaOblio] { try JSONDecoder().decode(RaspunsOblio<[FacturaOblio]>.self, from: Data(#"{"data":[\#(x.joined(separator: ","))]}"#.utf8)).data }
    private func deIncasat(_ x: [FacturaOblio], _ e: Evidenta? = nil) -> [FacturaDeIncasat] { FacturaDeIncasat.gaseste(x, registru: (e ?? gol).registru) }
    private func l(_ d: Zi, _ s: Int64, _ p: String, _ t: String = "") -> LinieExtras { LinieExtras(data: d, suma: Bani(s), moneda: "RON", partener: p, detalii: t, referinta: "R\(d.zi)") }

    func testDeIncasat() throws {
        let x = deIncasat(try citeste(f(14, "Studio Nord SRL", "5200.0000"), f(15, "Atelier Brad", "4000", c("2026-12-20", "1000.55"), scadenta: "2027-01-05"), f(16, "Platita", "100", c("2026-12-20", "100")),
                                      f(17, "Stornata", "900"), f(18, "Stornata", "-900.0000", emisa: "2026-12-05"), f(19, "Gmbh", "70", scadenta: "2026-12-29", moneda: "EUR")))
        XCTAssertEqual(x.map(\.document), ["AM 0014", "AM 0019", "AM 0015"]); XCTAssertEqual(x.map(\.rest), [.lei(5200), .lei(70), Bani(299_945)])
        XCTAssertEqual(x.map { $0.intarziere(azi) }, [12, 1, 0]); XCTAssertEqual(FacturaDeIncasat.totalLei(x), Bani(819_945)); XCTAssertNil(x[0].inSPV)
        XCTAssertEqual(x[0].mesaj(nume: "Ana Marin"), "Bună ziua,\n\nVă reamintesc de factura AM 0014 din 1 decembrie 2026, cu suma de plată de 5.200,00 lei, scadentă pe 18 decembrie 2026.\nO găsiți aici: https://www.oblio.eu/f/14\n\nDacă ați plătit-o deja, vă rog să ignorați mesajul.\n\nMulțumesc,\nAna Marin")
        XCTAssertTrue(x[2].mesaj(nume: "A").contains("cu un rest de plată de 2.999,45 lei"))
        XCTAssertEqual(try citeste(f(1, "a", "1", spv: #"{"text":"Netrimisa","sent":false,"code":-1}"#))[0].inSPV, false); XCTAssertNil(FacturaOblio.linkBun("https://www.oblio.eu.rau.ro/x")); XCTAssertNil(FacturaOblio.linkBun("javascript:alert(1)"))
    }
    func testPotrivireCuBanca() throws {
        let x = deIncasat(try citeste(f(14, "Studio Nord SRL", "5200"), f(15, "Atelier Brad", "4000"), f(16, "Casa Lemn", "4000"), f(7, "Alt Client", "300"), f(21, "Doi", "250"), f(22, "Doi", "250", emisa: "2026-12-02")))
        func p(_ l: LinieExtras...) -> [String?] { ReguliExtras.propuneri(l, evidenta: gol, deIncasat: x).map { $0.factura?.document } }
        XCTAssertEqual(p(l(Zi(2026, 12, 20), 520_000, "STUDIO NORD S.R.L.")), ["AM 0014"])
        XCTAssertEqual(p(l(Zi(2026, 12, 20), 400_000, "Ion Pop", "plata factura AM 16")), ["AM 0016"]); XCTAssertEqual(p(l(Zi(2026, 12, 20), 400_000, "Ion Pop", "CV AM0015")), ["AM 0015"])
        XCTAssertEqual(p(l(Zi(2026, 12, 20), 400_000, "Ion Pop", "plata")), [nil]); XCTAssertEqual(p(l(Zi(2026, 12, 20), 400_001, "Atelier Brad")), [nil]); XCTAssertEqual(p(l(Zi(2026, 12, 20), -400_000, "Atelier Brad")), [nil])
        XCTAssertEqual(p(l(Zi(2026, 12, 20), 30_000, "Ion Pop", "chirie 7")), [nil]); XCTAssertEqual(p(l(Zi(2026, 12, 20), 30_000, "Ion Pop", "factura 7")), ["AM 007"])
        XCTAssertEqual(p(l(Zi(2026, 12, 20), 25_000, "Doi SRL Impex"), l(Zi(2026, 12, 21), 25_000, "Doi Impex")), [nil, nil]); XCTAssertEqual(p(l(Zi(2026, 11, 20), 520_000, "Studio Nord")), [nil])
    }
    func testNuSeDubleaza() throws {
        let inainte = try citeste(f(14, "Studio Nord SRL", "5200"), f(15, "Atelier Brad", "4000"))
        var e = gol; let p = ReguliExtras.propuneri([l(Zi(2026, 12, 20), 520_000, "Studio Nord"), l(Zi(2026, 12, 21), 400_000, "Necunoscut")], evidenta: e, deIncasat: deIncasat(inainte))
        XCTAssertEqual(p.map(\.seLeaga), [true, false]); try e.importaExtras(p); try e.importaExtras(p)
        XCTAssertEqual(e.registru.operatiuni.map(\.document), ["AM 0014", "Extras 12.2026"]); XCTAssertEqual(e.registru.operatiuni[0].explicatie, "Studio Nord SRL")
        XCTAssertEqual(IncasareOblio.din(p).map { FormularOblio.codifica($0.campuri(cif: "1")) }, ["cif=1&seriesName=AM&number=0014&collect%5Btype%5D=Ordin%20de%20plata&collect%5BdocumentNumber%5D=R20&collect%5Bvalue%5D=5200.00&collect%5BissueDate%5D=2026-12-20"])
        // Până se marchează în Oblio, factura spune că plata e deja în registru și nu se mai așteaptă.
        let d = deIncasat(inainte, e); XCTAssertEqual(d.map { $0.dinRegistru?.suma }, [.lei(5200), nil]); XCTAssertEqual(FacturaDeIncasat.totalLei(d), .lei(4000))
        // O plată parțială lasă restul de primit.
        var y = gol; _ = try y.incasare(data: Zi(2026, 12, 20), document: "AM 0014", explicatie: "Studio Nord SRL", suma: .lei(200), mod: .banca)
        XCTAssertEqual(deIncasat(inainte, y).map(\.deLuat), [.lei(5000), .lei(4000)]); XCTAssertEqual(FacturaDeIncasat.totalLei(deIncasat(inainte, y)), .lei(9000))
        XCTAssertEqual(FacturiSiPlati(registru: y.registru, facturi: deIncasat(inainte, y), primite: [], azi: azi) { _ in true }.totalDePrimit, .lei(9000))
        // După marcare, importul din Oblio o recunoaște; cea fără factură rămâne de verificat, nu nouă.
        let dupa = try citeste(f(14, "Studio Nord SRL", "5200", c("2026-12-20", "5200")), f(15, "Atelier Brad", "4000", c("2026-12-21", "4000")))
        XCTAssertEqual(ImportOblio(dupa, registru: e.registru, an: 2026, azi: azi).propuneri.map(\.stare), [.importata, .posibilDublu]); XCTAssertEqual(deIncasat(dupa, e), [])
        let i = IncasareOblio(serie: "AM", numar: "0014", data: Zi(2026, 12, 20), suma: .lei(5200), mod: .banca, document: "")
        XCTAssertEqual([i.verifica(inainte), i.verifica(dupa), i.verifica([]), i.verifica(try citeste(f(14, "x", "5200", c("2026-12-19", "1"))))], [.sePoate, .dejaMarcata, .lipsa, .platita])
    }
    /// Două rate egale în aceeași zi: cât factura are una singură, cealaltă e de trecut pe ea, nu de încasat încă o dată.
    func testDouaRateEgale() throws {
        var e = gol; for _ in 1...2 { _ = try e.incasare(data: Zi(2026, 12, 20), document: "AM 0014", explicatie: "X", suma: .lei(100), mod: .banca) }
        func cu(_ n: Int) throws -> [FacturaDeIncasat] { deIncasat(try citeste(f(14, "X", "300", "[" + Array(repeating: #"{"issueDate":"2026-12-20","type":"Ordin de plata","number":"1","value":100}"#, count: n).joined(separator: ",") + "]")), e) }
        XCTAssertEqual(try (0...2).map { try cu($0)[0].dinRegistru?.suma }, [.lei(100), .lei(100), nil]); XCTAssertEqual(try (0...2).map { try cu($0)[0].deLuat }, [.lei(200), .lei(100), .lei(100)])
        XCTAssertEqual(e.registru.incasariLaFel("AM 0014", Zi(2026, 12, 20), .lei(100)), 2); try e.storneaza(1, data: Zi(2026, 12, 21), motiv: "x"); XCTAssertNil(try cu(1)[0].dinRegistru)
        // Cea adusă din Oblio e pe factură; cea scrisă de mână, la fel, încă nu.
        var o = gol; _ = try o.incasare(data: Zi(2026, 12, 20), document: "AM 0014", explicatie: "X", suma: .lei(100), mod: .banca, sursa: "oblio:14:x"); _ = try o.incasare(data: Zi(2026, 12, 20), document: "AM 0014", explicatie: "X", suma: .lei(100), mod: .banca); e = o; XCTAssertNotNil(try cu(1)[0].dinRegistru)
    }
    func testFacturaNoua() throws {
        var n = FacturaNoua(client: .init(nume: " Studio Nord ", cif: "RO12345674", nou: true), descriere: "Design, decembrie", suma: Bani(500_050), emisa: Zi(2026, 12, 30), scadenta: Zi(2027, 1, 14), serie: "AM", cheie: "k1")
        XCTAssertNil(n.lipsa)
        let j = JSONEncoder(); j.outputFormatting = [.sortedKeys]
        XCTAssertEqual(String(decoding: try j.encode(n.cerere(cif: "1")), as: UTF8.self), #"{"cif":"1","client":{"autocomplete":1,"cif":"RO12345674","name":"Studio Nord"},"currency":"RON","dueDate":"2027-01-14","idempotencyKey":"k1","issueDate":"2026-12-30","language":"RO","precision":2,"products":[{"measuringUnit":"buc","name":"Design, decembrie","price":5000.5,"productType":"Serviciu","quantity":1,"save":0,"vatIncluded":1}],"seriesName":"AM"}"#)
        XCTAssertEqual(n.regasita(try citeste(f(9, "Studio Nord", "5000.5", emisa: "2026-12-30")), stiute: [])?.id, "9"); XCTAssertNil(n.regasita(try citeste(f(9, "Studio Nord", "5000.5", emisa: "2026-12-30")), stiute: ["9"]))
        n.client.cif = "RO12345675"; XCTAssertEqual(n.lipsa, "CUI-ul nu este corect. Verifică cifrele."); n.client.cif = ""; XCTAssertEqual(n.lipsa, "Pentru o persoană fizică trebuie județul, localitatea și adresa.")
        n.client = .init(nume: "Ion", nou: false); XCTAssertNil(n.lipsa); n.scadenta = Zi(2026, 12, 29); XCTAssertNotNil(n.lipsa); n.scadenta = n.emisa; n.suma = .zero; XCTAssertEqual(n.lipsa, "Scrie suma.")
        let d = JSONDecoder()
        XCTAssertEqual(SerieOblio.deFacturi(try d.decode(RaspunsOblio<[SerieOblio]>.self, from: Data(#"{"data":[{"type":"Proforma","name":"PR","default":true},{"type":"Factura","name":"B","next":"3","default":false},{"type":"Factura","name":"AM","next":"0017","default":true}]}"#.utf8)).data).map(\.nume), ["AM", "B"])
        XCTAssertEqual(try d.decode(StareSPV.self, from: Data(#"{"text":"ok","sent":true,"code":0}"#.utf8)).trimisa, true); XCTAssertEqual(try d.decode(StareSPV.self, from: Data(#"{"text":"Are erori","sent":true,"code":2}"#.utf8)).trimisa, false)
        XCTAssertEqual(try d.decode(MotivOblio.self, from: Data(#"{"statusMessage":"Seria <b>AM</b>  nu exista"}"#.utf8)).text, "Seria AM nu exista")
    }
}
