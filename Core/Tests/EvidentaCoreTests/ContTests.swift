import XCTest
@testable import EvidentaCore

/// Un server mic, cu regulile celui adevărat: scrie doar peste versiunea de la care a pornit telefonul.
private actor ServerFals {
    var conturi: [String: (revizie: Int, date: String?, documente: [Int: Data])] = [:], sesiuni: [String: String] = [:], coduri: [String: String] = [:], accesPana: Int64 = 4_000_000_000, faraRetea = false, sursa: String?, cumparari: [String] = []
    /// Numerele conturilor; gol, ca la un server mai vechi. Un cont făcut din nou primește alt număr.
    var iduri: [String: String] = [:], cuNumere = false, scrise: [String] = [], inainteDeRaspuns: (@Sendable () async -> Void)?
    func numere() { cuNumere = true; for e in conturi.keys { iduri[e] = "id-" + e } }
    func refa(_ e: String) { conturi[e] = (0, nil, [:]); iduri[e] = "alt-" + e; sesiuni = [:] }
    func mutaSesiunile(_ e: String) { for k in sesiuni.keys { sesiuni[k] = e } }
    private var pierde = false
    func pierdeRaspunsul() { pierde = true }
    func laRaspuns(_ f: @escaping @Sendable () async -> Void) { inainteDeRaspuns = f }
    func cere(_ m: String, _ cale: String, _ b: Data?, _ t: String?, cont: String?) async throws -> (Int, Data) {
        if m != "GET" { scrise.append("\(m) \(cale) \(cont ?? "-")") }
        if let cont, let e = t.flatMap({ sesiuni[$0] }), let al = iduri[e], al != cont { return (412, Data(#"{"eroare":"alt cont","altCont":true}"#.utf8)) }
        let r = try cere(m, cale, b, t)
        if let f = inainteDeRaspuns { inainteDeRaspuns = nil; await f() }
        if pierde, m == "PUT", cale == "/evidenta" { pierde = false; throw URLError(.networkConnectionLost) }
        return r
    }
    func pune(acces: Int64? = nil, retea: Bool? = nil) { if let acces { accesPana = acces }; if let retea { faraRetea = !retea } }
    func iesiPesteTot() { sesiuni = [:] }
    func evidenta(_ e: String) -> Evidenta? { conturi[e]?.date.flatMap { try? JSONDecoder().decode(Evidenta.self, from: Data($0.utf8)) } }
    func documente(_ e: String) -> [Int: Data] { conturi[e]?.documente ?? [:] }
    func cere(_ m: String, _ cale: String, _ b: Data?, _ t: String?) throws -> (Int, Data) {
        if faraRetea { throw URLError(.notConnectedToInternet) }
        func j(_ x: Any, _ cod: Int = 200) -> (Int, Data) { (cod, try! JSONSerialization.data(withJSONObject: x)) }
        let corp = b.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] } ?? [:]
        func vedere(_ e: String) -> [String: Any] { var v: [String: Any] = ["email": e, "accesPana": accesPana, "proba": true, "abonament": false, "seOpreste": false, "revizie": conturi[e]!.revizie]; if cuNumere { v["id"] = iduri[e] }; if let sursa { v["sursa"] = sursa; v["stare"] = accesPana > 1_700_000_000 ? "activ" : "incheiat" }; return v }
        if cale == "/cod" { coduri[corp["email"] as! String] = "123456"; return j(["ok": true]) }
        if cale == "/intra", coduri[corp["email"] as! String] != corp["cod"] as? String { return j(["eroare": "Codul nu este bun."], 403) }
        if cale == "/intra" { let e = (corp["email"] as! String).lowercased(), t = UUID().uuidString; sesiuni[t] = e; if conturi[e] == nil { conturi[e] = (0, nil, [:]); if cuNumere { iduri[e] = "id-" + e } }; return j(["token": t, "cont": vedere(e)]) }
        if cale == "/firma" { return j(["cui": "12345674", "denumire": "MARIN ANA CABINET MEDICAL", "nume": "Marin Ana Cabinet Medical", "forma": "cabinet", "regCom": "", "adresa": "JUD. BIHOR", "caen": "8621", "deLa": "2024-05-01", "potrivit": true]) }
        guard let e = t.flatMap({ sesiuni[$0] }) else { return j(["eroare": "Intră din nou în cont."], 401) }
        if cale == "/dispozitive" { return j(["dispozitive": [["nume": "iPhone", "folosita": 5, "acesta": true], ["nume": NSNull(), "folosita": 4, "acesta": false]]]) }
        if cale == "/iesire-peste-tot" { return j(["iesite": 1]) }
        let bucati = cale.split(separator: "?"), id = Int(bucati.first?.split(separator: "/").last ?? "")
        // Un document se șterge doar pornind de la versiunea de acum a registrului.
        if m == "DELETE", id != nil, bucati.last != "baza=\(conturi[e]!.revizie)" { return j(["eroare": "s-a schimbat"], 409) }
        switch (m, id == nil ? cale : "/documente/id") {
        case ("POST", "/apple"):
            cumparari.append(corp["jws"] as? String ?? "")
            if corp["jws"] as? String == "alt-cont" { return j(["eroare": "Abonamentul e pe alt cont."], 409) }
            accesPana = 4_000_000_000; sursa = "apple"; return j(vedere(e))
        case ("POST", "/opreste"): sursa = "stripe"; return j(vedere(e))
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
        cont = Cont(trimite: { m, c, b, _, t, x in try await s.cere(m, c, b, t, cont: x) }, pastrare: PastrareCont(token: { self.token }, puneToken: { self.token = $0 }, meta: { self.meta }, puneMeta: { self.meta = $0 }, proprietar: { self.proprietar }, puneProprietar: { self.proprietar = $0 }), sha: amprenta)
    }
    func dinCont(_ e: Evidenta) throws { evidenta = e }
    var incuiat = false
    func document(_ id: Int) throws -> Data? { if incuiat, bonuri[id] != nil { throw CocoaError(.fileReadNoPermission) }; return bonuri[id] }
    func documentDinCont(_ d: Data, id: Int) throws { bonuri[id] = d }
    func stergeDocumentul(_ id: Int) throws { bonuri[id] = nil }
    func stergeDocumentele(fara raman: Set<Int>) throws { bonuri = bonuri.filter { raman.contains($0.key) } }
    func intra(_ e: String) async throws { try await cont.trimiteCod(e); try await cont.intra(email: e, cod: "123456", dispozitiv: "Test", areEvidenta: evidenta != nil); await sinc() }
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
        // A intrat cu alt cont peste datele altuia: rămâne la ușă până alege omul, iar registrul nu poate fi dus acolo.
        try await a.intra("ion@x.ro"); XCTAssertFalse(a.cont.conectat); XCTAssertNil(a.token); XCTAssertEqual(a.cont.strain, .init(email: "ion@x.ro", proprietar: "ana@x.ro")); XCTAssertEqual(a.proprietar, "ana@x.ro")
        do { try a.cont.continuaIntrarea(goleste: nil); XCTFail("registrul a plecat în contul altuia") } catch { XCTAssertTrue(error.localizedDescription.contains("ana@x.ro")) }
        await a.sinc(); let ion = await s.evidenta("ion@x.ro"); XCTAssertNil(ion)
        await a.cont.renuntaLaIntrare(); XCTAssertNil(a.cont.strain); XCTAssertEqual(a.nume, ["Secret"]); let ramase = await s.sesiuni; XCTAssertTrue(ramase.isEmpty)
        try await a.intra("ana@x.ro"); XCTAssertEqual(a.cont.sincron, .salvat)
        try await a.cont.iesi(); XCTAssertNil(a.token); XCTAssertNil(a.proprietar); XCTAssertNil(a.meta)
        a.evidenta = nil; try await a.intra("ion@x.ro"); XCTAssertNil(a.evidenta)
    }

    /// Același email, dar contul a fost șters și făcut din nou: registrul vechi nu urcă singur.
    func testContRefacut() async throws {
        for (cuNumere, pastreaza) in [(true, true), (true, false), (false, false)] {
            let s = ServerFals(), a = Telefon(s); if cuNumere { await s.numere() }
            a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Vechi", bon: Data("%PDF".utf8)); await a.sinc(); XCTAssertEqual(a.proprietar, cuNumere ? "ana@x.ro\nid-ana@x.ro" : "ana@x.ro")
            await s.refa("ana@x.ro"); await a.sinc(); XCTAssertFalse(a.cont.conectat); a.reporneste(s)
            try await a.intra("ana@x.ro"); XCTAssertEqual(a.cont.strain?.refacut, true); XCTAssertFalse(a.cont.conectat); let inca = await s.evidenta("ana@x.ro"); XCTAssertNil(inca)
            if pastreaza { try a.cont.continuaIntrarea(goleste: nil) } else { try a.cont.continuaIntrarea { a.evidenta = nil; a.bonuri = [:] } }
            await a.sinc(); XCTAssertTrue(a.cont.conectat); XCTAssertNil(a.cont.strain)
            let acum = await s.evidenta("ana@x.ro"), doc = await s.documente("ana@x.ro"); XCTAssertEqual(acum?.registru.operatiuni.map(\.explicatie), pastreaza ? ["Vechi"] : nil); XCTAssertEqual(doc.count, pastreaza ? 1 : 0)
        }
    }
    /// Registrul pus pe telefon de versiunea dinainte primește numărul contului la prima sincronizare.
    func testNumarulContuluiLaRegistrulVechi() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); XCTAssertEqual(a.proprietar, "ana@x.ro")
        await s.numere(); await a.sinc(); XCTAssertEqual(a.proprietar, "ana@x.ro\nid-ana@x.ro"); a.reporneste(s); XCTAssertEqual(a.cont.proprietar, "ana@x.ro")
        await s.iesiPesteTot(); await a.sinc(); try await a.intra("ana@x.ro"); XCTAssertNil(a.cont.strain); XCTAssertEqual(a.cont.sincron, .salvat)
    }
    /// Fiecare scriere spune pentru ce cont e, iar un cont schimbat pe server nu primește nimic.
    func testScrieDoarInContulLui() async throws {
        let s = ServerFals(), a = Telefon(s); await s.numere(); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await a.sinc()
        let scrise = await s.scrise; XCTAssertTrue(scrise.contains("PUT /evidenta id-ana@x.ro"), "\(scrise)"); XCTAssertTrue(scrise.contains("POST /intra -"))
        let b = Telefon(s); try await b.intra("ion@x.ro"); await s.mutaSesiunile("ion@x.ro")
        do { let _: [String: Bool] = try await a.cont.api("POST", "/oriunde"); XCTFail("a scris în alt cont") } catch { XCTAssertEqual((error as? RefuzServer)?.cod, 412) }
        XCTAssertFalse(a.cont.conectat); XCTAssertEqual(a.nume, ["Unu"]); XCTAssertEqual(a.proprietar, "ana@x.ro\nid-ana@x.ro"); let ion = await s.evidenta("ion@x.ro"); XCTAssertNil(ion)
    }
    /// La ieșire se golește întâi telefonul. Dacă nu se poate, registrul rămâne al contului lui; ce vine de la server după ieșire se aruncă.
    func testIesirea() async throws {
        let s = ServerFals(), a = Telefon(s); await s.numere(); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await a.sinc()
        do { try await a.cont.iesi { throw EroareCont("plin") }; XCTFail("a ieșit fără să golească") } catch { XCTAssertEqual(error.localizedDescription, "plin") }
        XCTAssertEqual(a.proprietar, "ana@x.ro\nid-ana@x.ro"); XCTAssertTrue(a.cont.conectat); await a.sinc(); XCTAssertEqual(a.cont.sincron, .salvat)
        await s.laRaspuns { @MainActor in try? await a.cont.iesi { XCTAssertNotNil(a.proprietar); a.evidenta = nil } }
        await a.sinc(); XCTAssertNil(a.evidenta); XCTAssertNil(a.meta); XCTAssertNil(a.token); XCTAssertNil(a.proprietar); XCTAssertNil(a.cont.stare)
        let ramase = await s.sesiuni; XCTAssertTrue(ramase.isEmpty)
    }
    /// Ce nu a ajuns în cont nu se șterge fără să știe omul.
    func testPregatireaIesirii() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); let bun = try await a.cont.pregatesteIesirea(a); XCTAssertTrue(bun)
        func refuza(_ cu: String) async { do { _ = try await a.cont.pregatesteIesirea(a); XCTFail("a lăsat să iasă") } catch { XCTAssertTrue(error.localizedDescription.contains(cu), error.localizedDescription) } }
        await s.pune(retea: false); try a.plata("Unu"); await refuza("nu au ajuns în cont")
        // Scos din cont de pe alt dispozitiv: sincronizarea află, iar registrul rămâne, cu tot cu ce era de trimis.
        await s.pune(retea: true); await s.iesiPesteTot(); await refuza("nu s-a șters nimic"); XCTAssertFalse(a.cont.nesalvat); XCTAssertTrue(a.cont.ramasNesalvat); XCTAssertEqual(a.nume, ["Unu"])
        try await a.intra("ana@x.ro"); let urcat = await s.evidenta("ana@x.ro"); XCTAssertEqual(urcat?.registru.operatiuni.count, 1); XCTAssertFalse(a.cont.ramasNesalvat)
        // Fără abonament nu mai urcă nimic: se poate ieși, dar numai după ce omul acceptă pierderea.
        await s.pune(acces: 1_600_000_000); try a.plata("Doi"); let gata = try await a.cont.pregatesteIesirea(a); XCTAssertFalse(gata); XCTAssertEqual(a.nume, ["Unu", "Doi"])
    }
    /// O sincronizare pornită cât serverul șterge contul nu oprește golirea telefonului.
    func testStergereaContului() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await a.sinc()
        await s.laRaspuns { @MainActor in await s.iesiPesteTot(); await a.sinc(); XCTAssertFalse(a.cont.conectat) }
        try await a.cont.stergeCont { a.evidenta = nil }; XCTAssertNil(a.evidenta); XCTAssertNil(a.proprietar); XCTAssertNil(a.meta)
        // Dacă serverul nu șterge contul, telefonul rămâne întreg.
        let b = Telefon(s); b.evidenta = gol; try await b.intra("ion@x.ro"); await s.iesiPesteTot()
        do { try await b.cont.stergeCont { b.evidenta = nil }; XCTFail("s-a golit telefonul") } catch { XCTAssertEqual((error as? RefuzServer)?.cod, 401) }; XCTAssertNotNil(b.evidenta)
    }
    /// Telefonul blocat nu își poate citi pozele. Nu înseamnă că au fost șterse.
    func testDocumentulCareNuSePoateCiti() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); let id = try a.plata("Unu", bon: Data("vechi".utf8)); await a.sinc()
        a.bonuri[id] = Data("nou".utf8); a.cont.documentSchimbat(id); a.incuiat = true; await a.sinc()
        let inca = await s.documente("ana@x.ro"); XCTAssertEqual(inca[id], Data("vechi".utf8)); XCTAssertTrue(a.cont.nesalvat); XCTAssertEqual(a.cont.sincron, .oprit)
        a.incuiat = false; await a.sinc(); let acum = await s.documente("ana@x.ro"); XCTAssertEqual(acum[id], Data("nou".utf8)); XCTAssertEqual(a.cont.sincron, .salvat)
    }
    /// Registrul de pe telefon rămâne cu documentele lui, chiar dacă în cont aceleași numere sunt alte operațiuni.
    func testConflictCuDocumente() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s); await s.numere(); a.evidenta = gol; try await a.intra("ana@x.ro")
        let unu = try a.plata("Unu", bon: Data("a1".utf8)), doi = try a.plata("Doi"); await a.sinc(); await s.refa("ana@x.ro"); await a.sinc()
        try await b.intra("ana@x.ro"); b.evidenta = gol; b.cont.schimbat(); func strain(_ n: String, _ bon: String) throws -> Int { let id = try b.evidenta!.plata(data: Zi(2026, 3, 1), document: n, explicatie: n, suma: .lei(99), mod: .banca, categorie: .servicii); b.bonuri[id] = Data(bon.utf8); b.cont.schimbat(); b.cont.documentSchimbat(id); return id }
        XCTAssertEqual([try strain("X", "b1"), try strain("Y", "b2")], [unu, doi]); await b.sinc(); let urcate = await s.documente("ana@x.ro"); XCTAssertEqual(urcate.count, 2)
        try await a.intra("ana@x.ro"); try a.cont.continuaIntrarea(goleste: nil); await a.sinc(); XCTAssertEqual(a.cont.sincron, .conflict); try await a.cont.alege(a, dePeTelefon: true)
        XCTAssertEqual(a.cont.sincron, .salvat); XCTAssertEqual(a.bonuri, [unu: Data("a1".utf8)]); let ramase = await s.documente("ana@x.ro"); XCTAssertEqual(ramase, [unu: Data("a1".utf8)])
    }
    /// Aceeași operațiune, corectată pe telefon: documentul pus de pe calculator, care încă nu a coborât, nu se șterge.
    func testConflictPastreazaDocumentulDinCont() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); let id = try a.plata("Unu"); await a.sinc(); try await b.intra("ana@x.ro")
        b.bonuri[id] = Data("pc".utf8); b.cont.documentSchimbat(id); try b.plata("Doi"); await b.sinc()
        try a.evidenta!.modificaPlata(id, data: Zi(2026, 5, 5), document: "Unu", explicatie: "Unu", suma: .lei(20), mod: .banca, categorie: .servicii); a.cont.schimbat(); await a.sinc(); XCTAssertEqual(a.cont.sincron, .conflict)
        try await a.cont.alege(a, dePeTelefon: true); XCTAssertEqual(a.bonuri[id], Data("pc".utf8)); let d = await s.documente("ana@x.ro"); XCTAssertEqual(d[id], Data("pc".utf8))
    }
    /// „Ia din cont”: poza pusă pe telefon la o operațiune care e și în cont rămâne și pleacă. Cea a uneia care nu e acolo se spune înainte.
    func testIaDinContPastreazaPozele() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); let unu = try a.plata("Unu"), doi = try a.plata("Doi", bon: Data("urcat".utf8)); await a.sinc(); try await b.intra("ana@x.ro")
        await s.pune(retea: false); a.bonuri[unu] = Data("poza".utf8); a.cont.documentSchimbat(unu); let trei = try a.plata("Trei", bon: Data("doar aici".utf8)); await a.sinc(); XCTAssertEqual(a.cont.sincron, .faraInternet)
        await s.pune(retea: true); try b.evidenta!.plata(data: Zi(2026, 6, 6), document: "PC", explicatie: "De pe calculator", suma: .lei(77), mod: .banca, categorie: .servicii); b.cont.schimbat(); await b.sinc(); await a.sinc(); XCTAssertEqual(a.cont.sincron, .conflict)
        XCTAssertEqual(a.cont.documentePierdute(a).map(\.id), [trei]); XCTAssertEqual(a.cont.textPierdute(a), "Dacă iei din cont, se pierde și documentul pus doar pe telefon la: Trei (Trei).")
        try await a.cont.alege(a, dePeTelefon: false); XCTAssertEqual(a.nume, ["Unu", "Doi", "De pe calculator"]); XCTAssertEqual(a.cont.sincron, .salvat)
        // Documentul plății „Trei” nu se lipește de plata de pe calculator, care are același număr.
        XCTAssertEqual(a.bonuri, [unu: Data("poza".utf8), doi: Data("urcat".utf8)]); let d = await s.documente("ana@x.ro"); XCTAssertEqual(d, a.bonuri); XCTAssertNil(a.cont.textPierdute(a))
    }
    /// Pe alt dispozitiv s-a restaurat o copie în care numărul e al altei plăți: documentul celei vechi nu pleacă înapoi din telefonul acesta.
    func testCopieRestaurataPeAltDispozitiv() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); let unu = try a.plata("Unu", bon: Data("unu".utf8)), doi = try a.plata("Doi", bon: Data("doi".utf8)); await a.sinc(); try await b.intra("ana@x.ro"); XCTAssertEqual(b.bonuri.count, 2)
        var copie = gol; _ = try copie.plata(data: Zi(2026, 2, 2), document: "ALTA 9", explicatie: "Alta Firma", suma: .lei(77), mod: .banca, categorie: .servicii); _ = try copie.plata(data: Zi(2026, 5, 5), document: "Doi", explicatie: "Doi", suma: .lei(12), mod: .banca, categorie: .servicii)
        a.evidenta = copie; a.bonuri[unu] = nil; a.cont.schimbat(); a.cont.documentSchimbat(unu); await a.sinc(); await b.sinc(); await a.sinc()
        XCTAssertEqual(b.nume, ["Alta Firma", "Doi"]); XCTAssertEqual(b.bonuri, [doi: Data("doi".utf8)]); XCTAssertEqual(a.bonuri, b.bonuri); let d = await s.documente("ana@x.ro"); XCTAssertEqual(d, b.bonuri)
    }
    /// Două bonuri din aceeași zi, cu aceeași sumă, puse pe două dispozitive sub același număr: poza unuia nu ajunge la celălalt.
    func testBonuriLaFelPeDouaDispozitive() async throws {
        for dePeTelefon in [true, false] {
            let s = ServerFals(), a = Telefon(s), b = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await a.sinc(); try await b.intra("ana@x.ro")
            await s.pune(retea: false); let id = try a.plata("Parcare", bon: Data("parcare".utf8)); await a.sinc(); await s.pune(retea: true); XCTAssertEqual(try b.plata("Hartie", bon: Data("hartie".utf8)), id); await b.sinc(); await a.sinc(); XCTAssertEqual(a.cont.sincron, .conflict)
            XCTAssertEqual(a.cont.documentePierdute(a).map(\.id), [id]); try await a.cont.alege(a, dePeTelefon: dePeTelefon); await b.sinc(); await a.sinc(); let d = await s.documente("ana@x.ro")
            XCTAssertEqual(d, [id: Data((dePeTelefon ? "parcare" : "hartie").utf8)], "\(dePeTelefon)"); XCTAssertEqual(a.bonuri, d); XCTAssertEqual(b.bonuri, d)
        }
    }
    /// Serverul a scris, dar răspunsul s-a pierdut, iar omul a mai adăugat ceva: nu sunt două variante și nimic nu se pune de două ori.
    func testRaspunsulPierdut() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await s.pierdeRaspunsul(); await a.sinc(); XCTAssertEqual(a.cont.sincron, .faraInternet); XCTAssertTrue(a.cont.nesalvat)
        try a.plata("Doi"); a.reporneste(s); await a.sinc(); XCTAssertNil(a.cont.conflict); XCTAssertEqual(a.cont.sincron, .salvat); let e = await s.evidenta("ana@x.ro"); XCTAssertEqual(e?.registru.operatiuni.map(\.explicatie), ["Unu", "Doi"])
    }
    /// Lista documentelor din cont se ține minte: și fără internet se știe ce lipsește și ce doar nu a coborât.
    func testCeDocumenteSuntInCont() async throws {
        let s = ServerFals(), a = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); XCTAssertTrue(a.cont.documenteStiute); let cu = try a.plata("Cu", bon: Data("x".utf8)), fara = try a.plata("Fără"); await a.sinc()
        await s.pune(retea: false); a.reporneste(s); XCTAssertTrue(a.cont.areDocument(cu)); XCTAssertFalse(a.cont.areDocument(fara))
        a.bonuri[cu] = nil; a.cont.documentSchimbat(cu); XCTAssertFalse(a.cont.areDocument(cu)); await s.pune(retea: true); await a.sinc(); XCTAssertFalse(a.cont.areDocument(cu))
        // Starea scrisă de versiunea dinainte nu are lista: până vine, nu spunem că lipsește ceva.
        var m = try JSONSerialization.jsonObject(with: a.meta!) as! [String: Any]; m["documente"] = nil; a.meta = try JSONSerialization.data(withJSONObject: m); a.reporneste(s)
        XCTAssertTrue(a.cont.conectat); XCTAssertFalse(a.cont.documenteStiute); XCTAssertTrue(a.cont.areDocument(fara)); await a.sinc(); XCTAssertFalse(a.cont.areDocument(fara))
    }
    func testDispozitive() async throws {
        let a = Telefon(ServerFals()); a.evidenta = gol; try await a.intra("ana@x.ro"); let d = try await a.cont.dispozitive(); XCTAssertEqual(d.map(\.acesta), [true, false]); XCTAssertNil(d[1].nume)
        let n = try await a.cont.iesiDePeCelelalte(); XCTAssertEqual(n, 1)
    }

    func testFirmaDupaCUI() async throws {
        let a = Telefon(ServerFals()), g = try await a.cont.cautaFirma("12345674"); XCTAssertEqual(g.randuri.map(\.nume), ["Forma", "CUI", "Cod CAEN", "Adresa"])
        var e = Evidenta(nume: "x", profil: .init(forma: .pfa, regim: .norma)); XCTAssertEqual(e.antet, "x"); e.pune(g)
        XCTAssertEqual(e.nume, "Marin Ana Cabinet Medical"); XCTAssertEqual(e.profil.forma, .cabinet); XCTAssertEqual(e.profil.regim, .real); XCTAssertEqual(e.antet, "MARIN ANA CABINET MEDICAL, CUI 12345674, JUD. BIHOR")
        XCTAssertEqual(try JSONDecoder().decode(Evidenta.self, from: JSONEncoder().encode(e)).firma, e.firma)
    }

    /// Registrul se pornește înainte de abonament: stă pe telefon, rezistă la repornire și pleacă în cont imediat ce Apple și serverul confirmă plata.
    func testIntaiRegistrulApoiAbonamentul() async throws {
        let s = ServerFals(), a = Telefon(s); await s.numere(); await s.pune(acces: 0); try await a.intra("ana@x.ro"); XCTAssertFalse(a.cont.acces); XCTAssertTrue(a.cont.faraRegistru)
        a.evidenta = gol; a.cont.schimbat(); await a.sinc(); XCTAssertEqual(a.cont.sincron, .faraAcces); a.reporneste(s); XCTAssertTrue(a.cont.nesalvat); var urcat = await s.evidenta("ana@x.ro"); XCTAssertNil(urcat)
        // Nu are nimic scris, deci poate ieși fără întrebări.
        let gata = try await a.cont.pregatesteIesirea(a); XCTAssertTrue(gata)
        do { try await a.cont.trimiteApple("alt-cont"); XCTFail("a deschis contul altuia") } catch { XCTAssertEqual((error as? RefuzServer)?.cod, 409) }; XCTAssertFalse(a.cont.acces)
        await s.pune(retea: false); do { try await a.cont.trimiteApple("bun"); XCTFail("fără server nu se deschide nimic") } catch { XCTAssertTrue(error is URLError) }; XCTAssertFalse(a.cont.acces)
        await s.pune(retea: true); let inainte = a.cont.schimbari; try await a.cont.trimiteApple("bun"); XCTAssertTrue(a.cont.acces); XCTAssertEqual(a.cont.stare?.dinApple, true); XCTAssertGreaterThan(a.cont.schimbari, inainte, "registrul trebuie trimis acum")
        await a.sinc(); XCTAssertEqual(a.cont.sincron, .salvat); XCTAssertFalse(a.cont.faraRegistru); urcat = await s.evidenta("ana@x.ro"); XCTAssertNotNil(urcat)
        // Cu cont Apple, fără internet, rămâne deschis până la data știută.
        await s.pune(retea: false); a.reporneste(s); await a.sinc(); XCTAssertTrue(a.cont.acces); XCTAssertEqual(a.cont.stare?.abonare, .activ); XCTAssertEqual(a.cont.sincron, .faraInternet)
    }
    /// După foaia Apple, aceeași cumpărare pleacă din nou, ca serverul să întrebe Apple. Dacă e refuzată sau lipsește, rămâne ce știe serverul.
    func testStareaDupaApple() async throws {
        let s = ServerFals(), a = Telefon(s); await s.numere(); await s.pune(acces: 0); try await a.intra("ana@x.ro")
        try await a.cont.recitesteApple(nil); XCTAssertFalse(a.cont.acces); try await a.cont.recitesteApple("alt-cont"); XCTAssertFalse(a.cont.acces, "refuzul nu e o eroare: se citește contul")
        try await a.cont.recitesteApple("bun"); XCTAssertEqual(a.cont.stare?.dinApple, true); let l = await s.cumparari; XCTAssertEqual(l, ["alt-cont", "bun"])
        await s.pune(retea: false); do { try await a.cont.recitesteApple("bun"); XCTFail("fără internet se spune") } catch { XCTAssertTrue(error is URLError) }
    }
    /// Un cont închis care are registru: telefonul știe că nu trebuie pornit altul.
    func testContInchisCuRegistru() async throws {
        let s = ServerFals(), a = Telefon(s), b = Telefon(s); a.evidenta = gol; try await a.intra("ana@x.ro"); try a.plata("Unu"); await a.sinc(); await s.pune(acces: 1)
        try await b.cont.trimiteCod("ana@x.ro"); try await b.cont.intra(email: "ana@x.ro", cod: "123456", dispozitiv: "T", areEvidenta: false); XCTAssertFalse(b.cont.faraRegistru); XCTAssertNil(b.evidenta); await b.sinc(); XCTAssertEqual(b.nume, ["Unu"]); XCTAssertFalse(b.cont.acces)
    }

    func testIntrareCuEmail() async throws {
        let a = Telefon(ServerFals()); a.evidenta = gol
        try await a.cont.trimiteCod(" Ana@x.ro ")
        do { try await a.cont.intra(email: " Ana@x.ro ", cod: "000000", dispozitiv: "T", areEvidenta: true); XCTFail("cod greșit") } catch { XCTAssertEqual(error.localizedDescription, "Codul nu este bun.") }
        XCTAssertNil(a.token); try await a.cont.intra(email: " Ana@x.ro ", cod: "123456", dispozitiv: "T", areEvidenta: true); await a.sinc()
        XCTAssertEqual(a.proprietar, "ana@x.ro"); XCTAssertEqual(a.cont.sincron, .salvat)
        try await a.cont.trimiteCod("ion@x.ro"); try await a.cont.intra(email: "ion@x.ro", cod: "123456", dispozitiv: "T", areEvidenta: true); XCTAssertEqual(a.cont.strain?.email, "ion@x.ro"); XCTAssertEqual(a.proprietar, "ana@x.ro")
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
