import XCTest
@testable import EvidentaCore

/// Ce a găsit controlul ecranelor Android în motor. Aceleași teste sunt în Kotlin, în ControlTest.
final class ControlTests: XCTestCase {
    private let azi = Zi(2027, 1, 1)
    private var e = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real))
    private func p(_ z: Zi, _ d: String, _ n: String, _ s: Int64, _ sursa: String? = nil, _ v: Valuta? = nil) throws -> Int { try e.plata(data: z, document: d, explicatie: n, suma: Bani(s), mod: .banca, categorie: .software, origine: v == nil ? .romania : .ue, sursa: sursa, valuta: v) }
    private func sterse(_ are: (Int) -> Bool = { _ in false }) -> [Int] { e.copiiDeSters(areDocument: are).map(\.id) }

    /// „Sunt două plăți” ține și după ce luna se redeschide; o a treia e tot o copie.
    func testConfirmateleNuSeSterg() throws {
        let a = try p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000), b = try p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); e.inchideLuna(an: 2026, luna: 12)
        XCTAssertEqual(e.dublate, [b]); try e.repara(.bine("copie-\(b)")); e.redeschideLuna(an: 2026, luna: 10)
        XCTAssertEqual(sterse(), []); XCTAssertEqual(sterse { $0 == b }, []); XCTAssertTrue(e.dublate.isEmpty); XCTAssertTrue(e.verifica(azi: azi).isEmpty); XCTAssertTrue(e.registru.operatiuni.contains { $0.id == a })
        let c = try p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); XCTAssertEqual(sterse(), [c])
    }
    /// „E altă plată”, spus la adăugare, ajunge: verificarea nu mai întreabă, nici după ce cele două ajung în aceeași zi.
    func testAltaPlataNuSeMaiIntreaba() throws {
        _ = try p(Zi(2026, 11, 3), "FF-431000", "Parcare SRL", 5_000); _ = try p(Zi(2027, 1, 1), "FF-431000", "Parcare SRL", 5_000); let c = try p(Zi(2026, 12, 3), "FF-431000", "Parcare SRL", 5_000)
        XCTAssertEqual(e.verifica(azi: azi).count, 2); e.altaPlata(c); XCTAssertTrue(e.verifica(azi: azi).isEmpty); try e.repara(.muta(c, Zi(2026, 11, 3))); XCTAssertEqual(sterse(), [])
    }
    /// Aceeași factură în euro, pusă în altă zi, are alt curs și altă sumă în lei.
    func testFacturaInEuroPusaDeDouaOri() throws {
        func v(_ curs: Int64, _ s: Int64 = 12_100, _ m: String = "EUR") -> Valuta { Valuta(suma: Bani(s), moneda: m, curs: curs) }
        let n = "Exemplu Ireland Limited", a = try p(Zi(2026, 12, 10), "INV-118", n, 61_710, nil, v(51_000))
        func d(_ lei: Int64, _ z: Zi, _ x: (Int64, String)?) -> Dublura.Fel? { e.registru.dublura(plata: true, document: "INV 118", nume: n, suma: Bani(lei), data: z, valuta: x.map { (Bani($0.0), $0.1) })?.fel }
        XCTAssertEqual(d(61_650, azi, (12_100, "EUR")), .altaZi); XCTAssertEqual(d(61_650, Zi(2026, 12, 10), (12_100, "EUR")), .identica)
        // Altă sumă pe factură sau altă monedă: altă tranșă, chiar dacă în lei iese la fel.
        XCTAssertEqual(d(61_710, azi, (12_000, "EUR")), .altaSuma); XCTAssertEqual(d(61_710, azi, (12_100, "USD")), .altaSuma); XCTAssertEqual(d(61_710, azi, nil), .altaZi); XCTAssertEqual(d(61_650, azi, nil), .altaSuma)
        let b = try p(azi, "INV-118", n, 61_650, nil, v(50_950)); _ = try p(Zi(2026, 11, 2), "INV-118", n, 61_710, nil, v(50_000, 12_342)); XCTAssertEqual(e.verifica(azi: Zi(2027, 1, 2)).map(\.cheie), ["repetata-\(a)-\(b)"])
    }
    /// Plata scrisă cu ziua facturii, plătită din bancă mai târziu, nu se bifează singură.
    func testExtrasulDupaScrisDeMana() throws {
        func stare(_ x: Evidenta, _ z: String, _ partener: String, _ detalii: String, _ suma: String = "123,45;") throws -> PropunereExtras.Stare { ReguliExtras.propuneri(try ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n\(z);\(partener);\(detalii);\(suma);R1\n"), evidenta: x)[0].stare }
        _ = try p(Zi(2026, 11, 20), "FF 77", "Hartie SRL", 12_345)
        // După numele partenerului, până la o lună; după numărul facturii din detalii, oricând în cursul anului.
        for (z, partener, detalii) in [("28.11.2026", "Hartie S.R.L.", "plata"), ("21.12.2026", "HARTIE", "plata"), ("30.12.2026", "Alt Nume", "plata factura FF 77"), ("30.12.2026", "Alt Nume", "fact.ff77/20.11"), ("22.11.2026", "Alt Nume", "orice")] { XCTAssertEqual(try stare(e, z, partener, detalii), .seamana, "\(z) \(detalii)") }
        for (z, partener, detalii) in [("22.12.2026", "Hartie SRL", "plata"), ("30.12.2026", "Alt Nume", "factura FF 771"), ("28.11.2026", "Alt Nume", "card")] { XCTAssertEqual(try stare(e, z, partener, detalii), .noua, "\(z) \(detalii)") }
        XCTAssertEqual(try stare(e, "28.11.2026", "Hartie SRL", "FF 77", "123,46;"), .noua); XCTAssertEqual(try stare(e, "28.11.2026", "Hartie SRL", "FF 77", ";123,45"), .noua)
        // Cea adusă din bancă luna trecută e alta, iar două mișcări nu se leagă de aceeași plată.
        var banca = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real)); _ = try banca.plata(data: Zi(2026, 11, 20), document: "Extras 11.2026", explicatie: "Chirie SRL", suma: Bani(12_345), mod: .banca, categorie: .chirie, sursa: "banca:x"); XCTAssertEqual(try stare(banca, "15.12.2026", "Chirie SRL", "chirie"), .noua)
        XCTAssertEqual(ReguliExtras.propuneri(try ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n28.11.2026;Hartie SRL;a;123,45;;R1\n10.12.2026;Hartie SRL;b;123,45;;R2\n"), evidenta: e).map(\.stare), [.seamana, .noua])
        // Clientul care plătește aceeași sumă în fiecare lună nu e o dublură.
        var client = e; try client.incasare(data: Zi(2026, 11, 20), document: "AM 1", explicatie: "Studio Nord SRL", suma: Bani(50_000), mod: .banca)
        XCTAssertEqual(try stare(client, "18.12.2026", "Studio Nord SRL", "luna decembrie", ";500,00"), .noua); XCTAssertEqual(try stare(client, "18.12.2026", "Studio Nord SRL", "factura AM 1", ";500,00"), .seamana)
    }
    func testInventarulSiLunile() throws {
        func chei(_ z: Zi) -> [String] { e.termeneDeAratat(azi: z).map(\.cheie).filter { $0.hasPrefix("inventar") } }
        let doua = ["inventar-2026-12-31", "inventar-2027-12-31"], una = ["inventar-2027-12-31"]
        XCTAssertEqual(chei(azi), una, "fără nimic în 2026 nu e nimic de inventariat"); _ = try p(Zi(2026, 12, 3), "B 1", "Unu SRL", 100); XCTAssertEqual(chei(azi), doua); XCTAssertEqual(chei(Zi(2027, 5, 25)), doua); XCTAssertEqual(chei(Zi(2027, 5, 26)), una)
        e.bifeaza(e.termeneDeAratat(azi: azi)[0], gata: true); XCTAssertEqual(chei(azi), una)
        XCTAssertTrue(e.sePoateInchide(an: 2026, luna: 12, azi: azi)); XCTAssertFalse(e.sePoateInchide(an: 2027, luna: 1, azi: azi)); XCTAssertFalse(e.sePoateInchide(an: 2027, luna: 6, azi: azi)); e.inchideLuna(an: 2026, luna: 12); XCTAssertFalse(e.sePoateInchide(an: 2026, luna: 12, azi: azi))
        XCTAssertEqual(e.atentieDeschidere(an: 2026, luna: 12, azi: azi), "Luna decembrie 2026 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini."); XCTAssertNil(e.atentieDeschidere(an: 2027, luna: 1, azi: azi))
    }
    /// Numărul de pe Acasă, lista din Plăți și verificarea vorbesc despre aceleași plăți.
    func testFaraFactura() throws {
        let a = try p(Zi(2025, 11, 3), "Extras 11.2025", "Unu SRL", 1_000, "banca:1"), b = try p(Zi(2026, 12, 3), "Extras 12.2026", "Doi SRL", 1_001, "banca:2")
        func lipsa() -> [Int] { e.registru.operatiuni.filter { e.lipsesteFactura($0) { _ in false } }.map(\.id) }
        func lista() -> FacturiSiPlati { FacturiSiPlati(registru: e.registru, facturi: [], primite: [], azi: azi, bineAsa: { self.e.eVerificat("document-\($0)") }) { _ in false } }
        XCTAssertEqual(lipsa(), [a, b]); XCTAssertEqual(lista().platiFara.map(\.id), [b, a]); try e.repara(.bine("document-\(a)")); XCTAssertEqual(lipsa(), [b]); XCTAssertEqual(lista().platiFara.map(\.id), [b])
        try e.repara(.bine("document-\(b)")); XCTAssertTrue(lista().totulSePotriveste); XCTAssertFalse(e.verifica(azi: azi).contains { $0.fel == .faraDocument })
    }
    /// O copie mai veche, restaurată: următoarea operațiune nu primește numărul uneia dispărute.
    func testNumerelePeCopie() throws {
        func copie(_ x: Evidenta) throws -> Evidenta { try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(x)) }
        _ = try p(Zi(2026, 12, 3), "B 1", "Unu SRL", 100); let veche = try copie(e); _ = try p(Zi(2026, 12, 4), "B 2", "Doi SRL", 100); let c = try p(Zi(2026, 12, 5), "B 3", "Trei SRL", 100); try e.sterge(c)
        var x = veche; x.puneInLocul(e); e = try copie(x); XCTAssertEqual(e.registru.operatiuni.count, 1); XCTAssertEqual(try p(azi, "B 9", "Nou SRL", 100), c + 1)
        x = veche; x.puneInLocul(e); XCTAssertEqual(try x.plata(data: azi, document: "x1", explicatie: "y", suma: Bani(1), mod: .banca, categorie: .servicii), c + 2)
    }
}
