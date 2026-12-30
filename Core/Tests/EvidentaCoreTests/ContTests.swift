import XCTest
@testable import EvidentaCore

/// Un server mic, cu regulile celui adevărat: scrie doar peste versiunea de la care a pornit telefonul.
private actor ServerFals {
    var conturi: [String: (revizie: Int, date: String?, documente: [Int: Data])] = [:], sesiuni: [String: String] = [:], coduri: [String: String] = [:], accesPana: Int64 = 4_000_000_000, faraRetea = false
    func pune(acces: Int64? = nil, retea: Bool? = nil) { if let acces { accesPana = acces }; if let retea { faraRetea = !retea } }
    func iesiPesteTot() { sesiuni = [:] }
    func evidenta(_ e: String) -> Evidenta? { conturi[e]?.date.flatMap { try? JSONDecoder().decode(Evidenta.self, from: Data($0.utf8)) } }
    func documente(_ e: String) -> [Int: Data] { conturi[e]?.documente ?? [:] }
    func cere(_ m: String, _ cale: String, _ b: Data?, _ t: String?) throws -> (Int, Data) {
        if faraRetea { throw URLError(.notConnectedToInternet) }
        func j(_ x: Any, _ cod: Int = 200) -> (Int, Data) { (cod, try! JSONSerialization.data(withJSONObject: x)) }
        let corp = b.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] } ?? [:]
        func vedere(_ e: String) -> [String: Any] { ["email": e, "accesPana": accesPana, "proba": true, "abonament": false, "seOpreste": false, "revizie": conturi[e]!.revizie] }
        if cale == "/" { return j(["email": true, "googleAplicatie": "client"]) }
        if cale == "/cod" { coduri[corp["email"] as! String] = "123456"; return j(["ok": true]) }
        if cale == "/intra", coduri[corp["email"] as! String] != corp["cod"] as? String { return j(["eroare": "Codul nu este bun."], 403) }
        if ["/intra", "/google"].contains(cale) { let e = (corp["bilet"] as? String).map { Cont.email(dinBilet: $0)! } ?? (corp["email"] as! String).lowercased(), t = UUID().uuidString; sesiuni[t] = e; if conturi[e] == nil { conturi[e] = (0, nil, [:]) }; return j(["token": t, "cont": vedere(e)]) }
        if cale.hasPrefix("/admin?") { XCTAssertEqual(cale, "/admin?cauta=ana%2B1%40x.ro&stare=activ&de=0&perioada=30"); return j(["cifre": [["nume": "Venit", "valoare": "1,00 lei", "detaliu": "x"], ["nume": "Noi", "valoare": "2"]], "filtre": [["cheie": "", "nume": "Toate", "n": 1]], "conturi": [["id": "a-1", "email": "ana@x.ro", "stare": "activ", "stareText": "Abonat", "detaliu": "Din azi"]], "total": 1, "perioade": [["cheie": "30", "nume": "30 de zile"]], "grafice": [["cheie": "noi", "tip": "coloane", "titlu": "Clienți noi", "total": "1", "detaliu": "x", "puncte": [["nume": "azi", "valoare": 1, "text": "1 client"]]]]]) }
        if cale == "/admin/cont?id=a-1" { return j(["id": "a-1", "email": "ana@x.ro", "stare": "activ", "stareText": "Abonat", "randuri": [["nume": "Stare", "valoare": "Abonat"]], "actiuni": [["cheie": "sterge", "nume": "Șterge", "intrebare": "?", "periculos": true]], "plati": [["nume": "azi", "valoare": "1,00 lei", "detaliu": "plătit"]]]) }
        if cale == "/admin/actiune" { return j(["mesaj": "\(corp["id"]!) \(corp["cheie"]!)"]) }
        if cale == "/firma" { return j(["cui": "12345674", "denumire": "MARIN ANA CABINET MEDICAL", "nume": "Marin Ana Cabinet Medical", "forma": "cabinet", "regCom": "", "adresa": "JUD. BIHOR", "caen": "8621", "deLa": "2024-05-01", "potrivit": true]) }
        guard let e = t.flatMap({ sesiuni[$0] }) else { return j(["eroare": "Intră din nou în cont."], 401) }
        let id = Int(cale.split(separator: "/").last ?? "")
        switch (m, id == nil ? cale : "/documente/id") {
        case ("GET", "/cont"): return j(vedere(e))
        case ("GET", "/evidenta"): return j(["revizie": conturi[e]!.revizie, "date": conturi[e]!.date as Any? ?? NSNull()])
        case ("PUT", "/evidenta"):
            if accesPana < 1_700_000_000 { return j(["eroare": "s-a încheiat"], 402) }
            guard corp["baza"] as! Int == conturi[e]!.revizie else { return j(["eroare": "s-a schimbat", "revizie": conturi[e]!.revizie], 409) }
            conturi[e]!.revizie += 1; conturi[e]!.date = corp["date"] as? String; return j(["revizie": conturi[e]!.revizie])
        case ("GET", "/documente"): return j(["documente": conturi[e]!.documente.map { ["id": $0.key, "amprenta": amprenta($0.value)] }])
        case ("GET", "/documente/id"): return (200, conturi[e]!.documente[id!]!)
        case ("PUT", "/documente/id"): conturi[e]!.documente[id!] = b; return j(["ok": true])
        case ("DELETE", "/documente/id"): conturi[e]!.documente[id!] = nil; return j(["ok": true])
        default: if m == "DELETE" { conturi[e] = nil }; if cale == "/iesire" { sesiuni[t!] = nil }; return j(["ok": true])
        }
    }
}
private func amprenta(_ d: Data) -> String { d.base64EncodedString() }

@MainActor private final class Telefon: RegistruLocal {
    var evidenta: Evidenta?, bonuri: [Int: Data] = [:], token: String?, meta: Data?, proprietar: String?
    var cont: Cont!
    init(_ s: ServerFals) { reporneste(s) }
    func reporneste(_ s: ServerFals) {
        cont = Cont(trimite: { m, c, b, _, t in try await s.cere(m, c, b, t) }, pastrare: PastrareCont(token: { self.token }, puneToken: { self.token = $0 }, meta: { self.meta }, puneMeta: { self.meta = $0 }, proprietar: { self.proprietar }, puneProprietar: { self.proprietar = $0 }), sha: amprenta)
    }
    func dinCont(_ e: Evidenta) throws { evidenta = e }
    func document(_ id: Int) -> Data? { bonuri[id] }
    func documentDinCont(_ d: Data, id: Int) throws { bonuri[id] = d }
    func stergeDocumentele() throws { bonuri = [:] }
    func intra(_ e: String) async throws { try await cont.intra(bilet: "a." + Data(#"{"email":"\#(e)"}"#.utf8).base64EncodedString().replacingOccurrences(of: "=", with: "") + ".semn", dispozitiv: "Test", areEvidenta: evidenta != nil); await sinc() }
    func sinc() async { await cont.sincronizeaza(self) }
    @discardableResult func plata(_ nume: String, bon: Data? = nil) throws -> Int {
        let id = try evidenta!.plata(data: Zi(2026, 5, 5), document: nume, explicatie: nume, suma: .lei(10), mod: .banca, categorie: .servicii)
        cont.schimbat(); if let bon { bonuri[id] = bon; cont.documentSchimbat(id) }
        return id
    }
    var nume: [String] { evidenta?.registru.operatiuni.map(\.explicatie) ?? [] }
}

@MainActor final class ContTests: XCTestCase {
    private let gol = Evidenta(nume: "Test", profil: .init(forma: .pfa, regim: .real))

    func testDouaTelefoane() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s)
        a.evidenta = gol; try await a.intra("ana@x.ro"); XCTAssertEqual(a.cont.sincron, .salvat)
        let id = try a.plata("Unu", bon: Data("%PDF1".utf8)); XCTAssertTrue(a.cont.nesalvat); await a.sinc(); XCTAssertFalse(a.cont.nesalvat)
        try await b.intra("ana@x.ro"); XCTAssertEqual(b.nume, ["Unu"]); XCTAssertEqual(b.bonuri[id], Data("%PDF1".utf8))
        try b.plata("Doi"); await b.sinc(); await a.sinc(); XCTAssertEqual(a.nume, ["Unu", "Doi"]); XCTAssertNil(a.cont.conflict)
        // Ștergerea operațiunii șterge și documentul din cont și de pe celălalt telefon rămâne doar registrul.
        try a.evidenta!.sterge(id); a.bonuri[id] = nil; a.cont.schimbat(); a.cont.documentSchimbat(id); await a.sinc()
        let d = await s.documente("ana@x.ro"); XCTAssertTrue(d.isEmpty); await b.sinc(); XCTAssertEqual(b.nume, ["Doi"])
        // După repornire continuă de unde a rămas, fără intrare nouă.
        a.reporneste(s); XCTAssertTrue(a.cont.conectat); await a.sinc(); XCTAssertEqual(a.cont.sincron, .salvat)
    }

    func testFaraInternetSiConflict() async throws {
        for dePeTelefon in [true, false] {
            let s = ServerFals(), a = Telefon(s), b = Telefon(s)
            a.evidenta = gol; try await a.intra("ana@x.ro"); try await b.intra("ana@x.ro")
            await s.pune(retea: false); try a.plata("De pe A"); await a.sinc(); XCTAssertEqual(a.cont.sincron, .faraInternet); XCTAssertTrue(a.cont.nesalvat)
            await s.pune(retea: true); try b.plata("De pe B"); await b.sinc()
            await a.sinc(); XCTAssertEqual(a.cont.sincron, .conflict); XCTAssertEqual(a.nume, ["De pe A"]); XCTAssertNotNil(a.cont.conflict)
            try await a.cont.alege(a, dePeTelefon: dePeTelefon); await b.sinc()
            XCTAssertEqual(a.cont.sincron, .salvat); XCTAssertEqual(a.nume, [dePeTelefon ? "De pe A" : "De pe B"]); XCTAssertEqual(b.nume, a.nume)
        }
    }

    func testDateleNuAjungInAltCont() async throws {
        let s = ServerFals(), a = Telefon(s)
        a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Secret"); await a.sinc()
        await s.iesiPesteTot(); await a.sinc(); XCTAssertFalse(a.cont.conectat); XCTAssertEqual(a.nume, ["Secret"])
        do { try await a.intra("ion@x.ro"); XCTFail("a intrat cu alt cont peste datele altuia") } catch { XCTAssertTrue(error.localizedDescription.contains("ana@x.ro")) }
        let ion = await s.evidenta("ion@x.ro"); XCTAssertNil(ion)
        try await a.intra("ana@x.ro"); XCTAssertEqual(a.cont.sincron, .salvat)
        try await a.cont.iesi(); XCTAssertNil(a.token); XCTAssertNil(a.proprietar); XCTAssertNil(a.meta)
        a.evidenta = nil; try await a.intra("ion@x.ro"); XCTAssertNil(a.evidenta)
    }

    func testFirmaDupaCUI() async throws {
        let a = Telefon(ServerFals()), g = try await a.cont.cautaFirma("12345674"); XCTAssertEqual(g.randuri.map(\.nume), ["Forma", "CUI", "Cod CAEN", "Adresa"])
        var e = Evidenta(nume: "x", profil: .init(forma: .pfa, regim: .norma)); XCTAssertEqual(e.antet, "x"); e.pune(g)
        XCTAssertEqual(e.nume, "Marin Ana Cabinet Medical"); XCTAssertEqual(e.profil.forma, .cabinet); XCTAssertEqual(e.profil.regim, .real); XCTAssertEqual(e.antet, "MARIN ANA CABINET MEDICAL, CUI 12345674, JUD. BIHOR")
        XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)).firma, e.firma)
    }

    func testAdministrarea() async throws {
        let a = Telefon(ServerFals()), l = try await a.cont.administrare(cauta: " ana+1@x.ro ", stare: "activ", de: 0); XCTAssertEqual(l.conturi.first?.email, "ana@x.ro"); XCTAssertNil(l.cifre[1].detaliu); XCTAssertEqual(l.grafice?.first?.puncte.first?.valoare, 1); XCTAssertNil(l.grafice?.first?.gol)
        let c = try await a.cont.client("a-1"); XCTAssertTrue(c.actiuni[0].periculos); XCTAssertNil(c.nota); let m = try await a.cont.administreaza("a-1", "sterge"); XCTAssertEqual(m, "a-1 sterge")
        XCTAssertNil(try JSONDecoder().decode(StareCont.self, from: Data(#"{"email":"a","accesPana":1,"proba":true,"abonament":false,"seOpreste":false}"#.utf8)).admin)
    }

    func testIntrareCuEmail() async throws {
        let a = Telefon(ServerFals()); a.evidenta = gol; let g = await a.cont.clientGoogle(); XCTAssertEqual(g, "client")
        try await a.cont.trimiteCod(" Ana@x.ro ")
        do { try await a.cont.intra(email: " Ana@x.ro ", cod: "000000", dispozitiv: "T", areEvidenta: true); XCTFail("cod greșit") } catch { XCTAssertEqual(error.localizedDescription, "Codul nu este bun.") }
        XCTAssertNil(a.token); try await a.cont.intra(email: " Ana@x.ro ", cod: "123456", dispozitiv: "T", areEvidenta: true); await a.sinc()
        XCTAssertEqual(a.proprietar, "ana@x.ro"); XCTAssertEqual(a.cont.sincron, .salvat)
        do { try await a.cont.intra(email: "ion@x.ro", cod: "1", dispozitiv: "T", areEvidenta: true); XCTFail("alt cont peste datele altuia") } catch { XCTAssertTrue(error.localizedDescription.contains("ana@x.ro")) }
        XCTAssertNil(Cont.email(dinBilet: "stricat")); XCTAssertNil(Cont.email(dinBilet: "a.b.c"))
    }

    func testPerioadaIncheiataSiCheieVeche() async throws {
        let s = ServerFals(), a = Telefon(s)
        a.evidenta = gol; try await a.intra("ana@x.ro"); XCTAssertTrue(a.cont.acces)
        await s.pune(acces: 1); await a.sinc(); XCTAssertFalse(a.cont.acces); XCTAssertEqual(a.cont.sincron, .salvat)
        try a.plata("X"); await a.sinc(); XCTAssertEqual(a.cont.sincron, .faraAcces); XCTAssertTrue(a.cont.nesalvat)
        await s.pune(acces: 4_000_000_000); await a.sinc(); XCTAssertEqual(a.cont.sincron, .salvat)
        // Aplicația reinstalată: cheia rămasă în Keychain nu se folosește.
        a.meta = nil; a.reporneste(s); XCTAssertNil(a.token); XCTAssertFalse(a.cont.conectat)
        XCTAssertTrue(Cont.oprit.acces); XCTAssertTrue(Cont.oprit.conectat)
    }
}
