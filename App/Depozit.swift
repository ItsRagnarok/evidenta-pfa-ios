import Foundation
import UserNotifications
import Observation
import EvidentaCore

extension Zi {
    /// Ziua din România, oriunde ar fi telefonul: termenele și facturile se țin după ea.
    static var azi: Zi {
        var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "Europe/Bucharest") ?? .current
        let d = c.dateComponents([.year, .month, .day], from: Date()); return Zi(d.year!, d.month!, d.day!)
    }
    init(_ d: Date) {
        let c = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: d)
        self.init(c.year!, c.month!, c.day!)
    }
    var date: Date { Calendar(identifier: .gregorian).date(from: DateComponents(year: an, month: luna, day: zi, hour: 12))! }
    static let luni = ["ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie"]
    var numeLuna: String { Zi.luni[luna - 1] }
    var lunaScurta: String { String(numeLuna.prefix(3)) }
    var text: String { "\(zi) \(numeLuna) \(an)" }
}

/// Ține evidența în memorie și o scrie criptat pe telefon la fiecare modificare.
@MainActor @Observable
final class Depozit {
    private(set) var evidenta: Evidenta?
    private(set) var eroareCitire: String?
    private(set) var azi: Zi
    var an: Int
    /// Document trimis din altă aplicație, care așteaptă să fie adăugat ca plată.
    var primit: Data?
    /// De spus pe ecranul de intrare, când telefonul a ieșit din cont fără să fi cerut omul.
    var deSpus: String?
    private let fisier: URL?   // nil = doar în memorie (demo și teste)
    let cont: Cont
    /// Crește la fiecare document adăugat sau șters, ca listele să se redeseneze.
    private var versiuneDocumente = 0
    /// Ce scrie pe documentele plăților, pentru verificarea registrului.
    let citite: Citite
    @ObservationIgnored private var versiuneRegistru = 0
    @ObservationIgnored private var gasite: (cheie: CheieProbleme, lista: [Problema])?

    init(evidenta: Evidenta?, azi: Zi, fisier: URL?, cont: Cont? = nil) {
        self.cont = cont ?? .oprit; self.evidenta = evidenta; self.azi = azi; self.an = azi.an; self.fisier = fisier
        citite = Citite(fisier: fisier?.deletingLastPathComponent().appending(path: "citite.json"))
    }

    static func laPornire() -> Depozit {
        Temporare.goleste()
        #if DEBUG
        let a = ProcessInfo.processInfo.arguments
        if a.contains("-demo") { var e = Evidenta.demo; e.blocare = a.contains("-blocat"); if a.contains("-facturi-straine") { e.cuFacturiStraine() }; e.cuProbe(a); if a.contains("-copii") { for _ in 1...3 { _ = try? e.plata(data: Zi(2026, 12, 10), document: "FF-431000", explicatie: "Proiecte Exemplu SRL", suma: Bani(1_974), mod: .banca, categorie: .servicii) } }; let d = Depozit(evidenta: e, azi: a.contains("-anul-nou") ? Zi(2027, 1, 1) : Zi(2026, 12, 23), fisier: nil); d.cuDocumenteDeProba(a); return d }
        // Ecranele fără abonament, fără server: „-inchis” e contul închis, „-nou” contul care încă nu l-a ales.
        if a.contains("-inchis") || a.contains("-nou") { return Depozit(evidenta: .demo, azi: Zi(2026, 12, 23), fisier: nil, cont: .exemplu(a.contains("-nou") ? .nou : .incheiat)) }
        if a.contains("-gol") { return Depozit(evidenta: nil, azi: Zi(2026, 12, 23), fisier: nil) }
        // Contul, cu un server de probă și un dosar separat.
        if let s = Probe.argument("-server") {
            let dosar = URL.applicationSupportDirectory.appending(path: "proba")
            if a.contains("-curat") { try? FileManager.default.removeItem(at: dosar) }
            return dinDosar(dosar, ContTelefon.creeaza(server: s + "/api", dosar: dosar, seif: "cont-proba"))
        }
        #endif
        let dosar = URL.applicationSupportDirectory
        return dinDosar(dosar, ContTelefon.creeaza(server: ContTelefon.server.isEmpty ? nil : ContTelefon.server, dosar: dosar))
    }
    private static func dinDosar(_ dosar: URL, _ cont: Cont) -> Depozit {
        let f = dosar.appending(path: "evidenta.json")
        let d = Depozit(evidenta: nil, azi: .azi, fisier: f, cont: cont)
        guard FileManager.default.fileExists(atPath: f.path) else {
            // Keychain supraviețuiește dezinstalării; la o instalare nouă nu păstrăm cheia veche.
            try? SeifOblio.sterge()
            return d
        }
        do { d.evidenta = try JSONDecoder().decode(Evidenta.self, from: Data(contentsOf: f)) }
        catch { d.eroareCitire = error.localizedDescription }
        return d
    }

    /// Salvează întâi pe disc; dacă scrierea eșuează, evidența din memorie rămâne cea veche.
    func inlocuieste(_ noua: Evidenta) throws {
        guard eroareCitire == nil else { throw CocoaError(.fileReadCorruptFile) }
        guard cont.acces else { throw EroareCont("Perioada gratuită sau abonamentul s-a încheiat. Datele rămân în cont; ca să adaugi sau să modifici, alege un abonament din Setări.") }
        try scrie(noua)
        cont.schimbat()
    }
    /// Prima evidență se pornește și înainte de abonament, ca omul să afle întâi dacă i se potrivește. Rămâne pe telefon și pleacă în cont când se deschide.
    func incepe(_ e: Evidenta) throws {
        guard evidenta == nil, eroareCitire == nil else { throw CocoaError(.fileReadCorruptFile) }
        try scrie(e); cont.schimbat()
    }
    private func scrie(_ noua: Evidenta) throws {
        if let fisier {
            try FileManager.default.createDirectory(at: fisier.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(noua).write(to: fisier, options: [.atomic, .completeFileProtection])
        }
        evidenta = noua; versiuneRegistru += 1
    }
    @discardableResult
    func modifica<T>(_ f: (inout Evidenta) throws -> T) throws -> T {
        guard var e = evidenta else { throw CocoaError(.fileNoSuchFile) }
        // Un document rămas pe telefon fără operațiunea lui nu ajunge la una nouă cu același număr.
        e.numereDupa(documente: documentePeTelefon)
        let r = try f(&e)
        try inlocuieste(e)
        return r
    }

    // MARK: Poze de bonuri
    private var dosarBonuri: URL? {
        #if DEBUG
        if let dosarProba { return dosarProba }
        #endif
        return fisier?.deletingLastPathComponent().appending(path: "bonuri")
    }
    func pozaBon(_ id: Int) -> URL? {
        _ = versiuneDocumente
        guard let dosar = dosarBonuri else { return nil }
        return ["jpg", "pdf"].map { dosar.appending(path: "\(id).\($0)") }.first { FileManager.default.fileExists(atPath: $0.path) }
    }
    func salveazaPoza(_ d: Data, id: Int) throws { try scrieDocument(d, id: id); cont.documentSchimbat(id); citesteInFundal() }
    private func scrieDocument(_ d: Data, id: Int) throws {
        defer { versiuneDocumente += 1 }
        guard let dosarBonuri else { return }
        try FileManager.default.createDirectory(at: dosarBonuri, withIntermediateDirectories: true)
        try d.write(to: dosarBonuri.appending(path: "\(id).\(d.estePDF ? "pdf" : "jpg")"), options: [.atomic, .completeFileProtection])
        try? FileManager.default.removeItem(at: dosarBonuri.appending(path: "\(id).\(d.estePDF ? "jpg" : "pdf")"))
        citite.uita(id)
    }
    /// Aplicația poate rămâne deschisă în fundal zile la rând.
    func actualizeazaZiua() {
        guard fisier != nil, azi != .azi else { return }
        treciLa(.azi)
    }
    /// Anul ales se mută și el, dacă era cel curent. Ziua spusă de server la ultima citire a facturării nu mai e cea de azi.
    func treciLa(_ z: Zi) { if an == azi.an { an = z.an }; facturare?.azi = nil; azi = z }

    // MARK: Oblio, verificat singur la deschidere
    /// Încasări noi găsite în Oblio, de confirmat. Nimic nu intră în registru de aici.
    private(set) var noiOblio: ImportOblio?
    /// Facturi emise în Oblio care nu au ajuns în e-Factura.
    private var netrimiseOblio: [FacturaNetrimisa] = []
    private var netrimiseAici: [FacturaNetrimisa] = []
    var netrimise: [FacturaNetrimisa] { (netrimiseOblio + netrimiseAici).sorted { $0.termen < $1.termen } }
    private var ultimaVerificare: Date?
    /// Facturile din Oblio, așa cum au venit ultima oară; `nil` până la prima citire.
    private(set) var facturi: [FacturaOblio]?
    var deIncasat: [FacturaDeIncasat] {
        guard let e = evidenta else { return [] }
        return FacturaDeIncasat.gaseste((facturi ?? []) + (proprii ?? []), registru: e.registru)
    }
    /// Facturile făcute în ȚinCont, în aceeași formă ca cele din Oblio; `nil` până la prima citire.
    private(set) var proprii: [FacturaOblio]?
    private(set) var facturare: Facturare?
    func iaFacturare() async throws {
        #if DEBUG
        if Self.demo, ProcessInfo.processInfo.arguments.contains("-fara-internet") { throw URLError(.notConnectedToInternet) }
        #endif
        facturare = cont.pornit && !cont.previzualizare ? try await cont.api("GET", "/facturare") : Facturare.goala
    }
    func reiaProprii() async throws {
        struct Lista: Decodable { let data: [FacturaOblio], netrimise: [FacturaOblio]? }
        guard facturare?.gata == true else { proprii = []; netrimiseAici = []; return }
        let l: Lista = try await cont.api("GET", "/facturi/lista"); proprii = l.data; netrimiseAici = FacturaNetrimisa.gaseste(l.netrimise ?? [], azi: azi)
    }
    /// Aplicația cu date inventate, doar în memorie. Nu atinge nimic din ce e pe telefon.
    static func exemplu() -> Depozit {
        // Cel puțin trei luni și luna de acum cu ceva în ea.
        let acum = Zi.azi, plina = acum.zi < 13 ? Zi(acum.an, acum.luna, 1).plus(-1) : acum, z = plina.luna < 3 ? Zi(plina.an - 1, 12, 20) : plina
        return Depozit(evidenta: Exemplu.evidenta(z), azi: z, fisier: nil, cont: .exemplu())
    }
    #if DEBUG
    /// Datele de probă stau doar în memorie; documentele lor, într-un dosar temporar.
    @ObservationIgnored private var dosarProba: URL?
    /// `-verificare`: greșeli de toate felurile, în doi ani. `-factura-achitata`: o plată pusă cu data facturii, fără document.
    private func cuDocumenteDeProba(_ a: [String]) {
        guard a.contains("-verificare") || a.contains("-factura-achitata"), var e = evidenta else { return }
        let dosar = URL.temporaryDirectory.appending(path: "documente-proba"); try? FileManager.default.removeItem(at: dosar); dosarProba = dosar
        let plata = a.contains("-banca") || a.contains("-banca-cu-numar") ? nil : try? e.plata(data: Zi(2026, 12, 10), document: "FF-431000", explicatie: "Proiecte Exemplu SRL", suma: Bani(1_974), mod: .banca, categorie: .servicii)
        if a.contains("-verificare") { for z in [Zi(2025, 11, 3), Zi(2026, 2, 3)] { _ = try? e.plata(data: z, document: "B 200", explicatie: "Exemplu Hartie SRL", suma: Bani(5_000), mod: .banca, categorie: .materiale) }; e.inchideLuna(an: 2026, luna: 1) }
        evidenta = e; versiuneRegistru += 1
        guard a.contains("-verificare"), let plata else { return }
        try? scrieDocument(FacturaDemo.achitata, id: plata)
        if let t = e.registru.operatiuni.first(where: { $0.document == "TEL-12" }) { try? scrieDocument(FacturaDemo.goala, id: t.id) }
    }
    @ObservationIgnored private var contDemo: ContOblio?
    private static var demo: Bool { ProcessInfo.processInfo.arguments.contains("-demo") }
    #endif
    func contOblio() throws -> ContOblio? {
        #if DEBUG
        if Self.demo { return contDemo ?? (ProcessInfo.processInfo.arguments.contains("-oblio-auto") ? ContOblio(email: "a", cheie: "cheie", firma: .init(cif: "12345674", company: "Ana Marin PFA")) : nil) }
        #endif
        if cont.previzualizare { return nil }
        return try SeifOblio.citeste()
    }
    func puneContOblio(_ c: ContOblio?) throws {
        if cont.previzualizare { throw EroareCont("Aici sunt doar date de exemplu.") }
        if c == nil { uitaOblio() }
        #if DEBUG
        if Self.demo { contDemo = c; return }
        #endif
        if let c { try SeifOblio.salveaza(c) } else { try SeifOblio.sterge() }
    }
    private func uitaOblio() { noiOblio = nil; facturi = nil; netrimiseOblio = []; ultimaVerificare = nil }
    func primesteFacturi(_ f: [FacturaOblio]) {
        facturi = f; ultimaVerificare = Date()
        netrimiseOblio = FacturaNetrimisa.gaseste(f, azi: azi)
        guard let e = evidenta else { return }
        let i = ImportOblio(f, registru: e.registru, ani: ImportOblio.aniDeAnuntat(azi), azi: azi)
        noiOblio = i.propuneri.contains { $0.stare == .noua } ? i : nil
    }
    func reiaFacturi() async throws {
        guard let c = try contOblio() else { return }
        let client = ClientOblio.curent, s = cont.sesiune, t = try await client.autentifica(email: c.email, cheie: c.cheie)
        let f = try await client.facturi(token: t, cif: c.firma.cif, de: Zi(azi.an - 2, 1, 1), pana: azi)
        // Între timp s-a ieșit din cont: facturile acestea nu mai sunt ale celui de aici.
        guard s == cont.sesiune else { throw CancellationError() }
        primesteFacturi(f)
    }
    /// Clienții și produsele din Oblio, puse în lista de facturare. Ce există deja nu se rescrie.
    func aduDinOblio(odata: Bool = false) async throws -> (clienti: Int, produse: Int) {
        guard let c = try contOblio() else { return (0, 0) }
        let o = ClientOblio.curent, s = cont.sesiune, t = try await o.autentifica(email: c.email, cheie: c.cheie)
        let l = try await o.clienti(token: t, cif: c.firma.cif), p = try await o.produse(token: t, cif: c.firma.cif)
        guard s == cont.sesiune else { throw CancellationError() }
        var n = (clienti: 0, produse: 0)
        for b in MutareOblio.bucati(l, p, odata: odata) { let r: MutareOblio.Aduse = try await cont.api("POST", "/facturare/import", corp: b); n.clienti += r.clienti; n.produse += r.produse }
        facturare?.oblioAdus = true
        return n
    }
    /// Prima oară vin singure, fără să deranjeze dacă nu merge; rămâne butonul din Setările facturilor.
    func aduOdataDinOblio() async {
        if facturare == nil { try? await iaFacturare() }
        guard facturare?.gata == true, facturare?.oblioAdus == false, cont.acces, !cont.previzualizare, !aduceDinOblio, (try? contOblio()) != nil else { return }
        aduceDinOblio = true; defer { aduceDinOblio = false }
        _ = try? await aduDinOblio(odata: true)
    }
    @ObservationIgnored private var aduceDinOblio = false
    /// Încasările sunt deja în registru; aici se marchează și în Oblio. Întoarce ce nu a mers, ca omul să știe. `stiute`: vezi `ClientOblio.incaseaza`.
    func marcheaza(_ toate: [IncasareOblio], stiute: Int = 0) async -> String? {
        guard !toate.isEmpty else { return nil }
        var picate: [(IncasareOblio, String)] = []
        // Registrul știe câte rate egale sunt în ziua aceea; cea de acum e printre ele.
        func laFel(_ i: IncasareOblio) -> Int { evidenta?.registru.incasariLaFel([i.serie, i.numar].filter { !$0.isEmpty }.joined(separator: " "), i.data, i.suma) ?? 0 }
        func eAici(_ i: IncasareOblio) -> Bool { (proprii ?? []).contains { $0.serie == i.serie && $0.numar == i.numar } }
        let aici = toate.filter(eAici), l = toate.filter { !eAici($0) }
        for i in aici { do { try await treceAici(i) } catch { picate.append((i, error.mesajCont)) } }
        if !aici.isEmpty { try? await reiaProprii() }
        if !l.isEmpty { do {
            guard let c = try contOblio() else { throw EroareOblio.refuz("Contul Oblio nu mai e legat.") }
            let client = ClientOblio.curent, t = try await client.autentifica(email: c.email, cheie: c.cheie)
            for i in l { do { try await client.incaseaza(token: t, cif: c.firma.cif, i, stiute: max(stiute, laFel(i) - 1)) } catch { picate.append((i, mesajOblio(error))) } }
        } catch { let m = mesajOblio(error); picate = picate.filter { p in !l.contains(p.0) } + l.map { ($0, m) } }
        try? await reiaFacturi() }
        guard let prima = picate.first else { return nil }
        return "Încasarea e în registru, dar pe factură nu s-a marcat: \(picate.map { "\($0.0.serie) \($0.0.numar)" }.joined(separator: ", ")). \(prima.1) Încearcă din nou din Facturi."
    }

    /// Facturile, dacă nu au venit încă. Fără internet rămâne cum era.
    func aduFacturile() async {
        if proprii == nil { do { try await iaFacturare(); try await reiaProprii() } catch {} }
        if facturi == nil { try? await reiaFacturi() }
    }
    /// Omul are facturi aici sau în Oblio, dar lista lor nu a venit: nu știm dacă vreuna e netrimisă.
    var facturiNestiute: Bool { cont.pornit && !cont.previzualizare && proprii == nil || facturi == nil && (try? contOblio()) != nil }

    func verificaOblio() async {
        if cont.pornit, evidenta != nil, proprii == nil { do { try await iaFacturare(); try await reiaProprii() } catch {} }
        #if DEBUG
        let demo = ProcessInfo.processInfo.arguments.contains("-oblio-auto")
        #else
        let demo = false
        #endif
        guard evidenta != nil, demo || fisier != nil, ultimaVerificare.map({ Date().timeIntervalSince($0) > 3600 }) ?? true else { return }
        // Fără cont conectat sau fără internet nu deranjăm: importul manual arată eroarea.
        guard (try? contOblio()) != nil else { return }
        ultimaVerificare = Date()
        do { try await reiaFacturi() } catch { ultimaVerificare = nil }
        await aduOdataDinOblio()
    }
    func oblioVazut() { noiOblio = nil }
    /// Documentul care lipsește, pus la o operațiune care există deja.
    func ataseaza(_ d: Data, la id: Int) throws {
        guard cont.acces else { throw EroareCont("Contul este închis până la plată.") }
        try salveazaPoza(d, id: id)
    }
    /// Unde e documentul unei operațiuni. `nestiut`: lista din cont nu a venit niciodată, deci nu spunem că lipsește.
    enum StareDocument { case aici, inCont, nestiut, lipsa }
    func stareDocument(_ id: Int) -> StareDocument {
        if pozaBon(id) != nil { return .aici }
        guard cont.pornit, !cont.previzualizare, cont.areDocument(id) else { return .lipsa }
        return cont.documenteStiute ? .inCont : .nestiut
    }
    /// Operațiunea are document, pe telefon sau în cont? Cât nu știm ce e în cont, zicem că da, ca să nu îl înlocuim.
    func areDocument(_ id: Int) -> Bool { stareDocument(id) != .lipsa }
    /// Plățile din bancă fără factură și fără document, nici pe telefon, nici în cont, despre care omul nu a spus că e bine așa.
    var faraFactura: [Operatiune] {
        guard let e = evidenta else { return [] }
        return e.registru.operatiuni.filter { e.lipsesteFactura($0, areDocument: areDocument) }
    }
    /// Termenele de arătat: întâi D301 și D390 trecute și nefăcute, apoi cele care urmează. Regula e în motor.
    var termene: [Termen] { evidenta?.termeneDeAratat(azi: azi) ?? [] }

    private struct CheieProbleme: Equatable { let registru: Int, citite: Int, azi: Zi, lipsa: Set<Int> }
    /// Ce a găsit verificarea registrului, pe toți anii. Se calculează din nou doar când s-a schimbat ceva.
    var probleme: [Problema] {
        guard let e = evidenta else { return [] }
        // Documentul contează doar la plățile din extras și la cele scrise de mână care pot fi aceleași cu ele.
        let ops = e.registru.operatiuni, sume = Set(ops.filter(\.cereFactura).map(\.suma))
        let deVazut = sume.isEmpty ? [] : ops.filter { $0.cereFactura || !$0.fel.esteIncasare && $0.sursa == nil && ($0.valuta != nil || sume.contains($0.suma)) }
        let c = CheieProbleme(registru: versiuneRegistru, citite: citite.versiune, azi: azi, lipsa: Set(deVazut.map(\.id).filter { !areDocument($0) }))
        if let g = gasite, g.cheie == c { return g.lista }
        let l = e.verifica(azi: azi, citite: citite.bonuri, areDocument: { !c.lipsa.contains($0) }); gasite = (c, l); return l
    }

    /// Ce a șters singură din copii; se spune omului o dată.
    var copiiSterse: String?
    /// Aceeași operațiune pusă de mai multe ori se socotește de mai multe ori, deci rămâne una singură. Se face doar cu registrul la zi din cont.
    func curataCopiile() {
        guard cont.acces, !cont.previzualizare, cont.conflict == nil, let e = evidenta else { return }
        let l = e.copiiDeSters(areDocument: areDocument); var sterse: [Operatiune] = []
        for o in l { do { try sterge(o.id); sterse.append(o) } catch { break } }
        if !sterse.isEmpty { copiiSterse = Registru.textCopii(sterse) }
    }

    /// Golește aplicația: documente, registru, contul Oblio, notificări și fișiere exportate rămase pe telefon.
    /// Dacă ceva nu se poate șterge, se oprește și registrul rămâne.
    func stergeTot() throws {
        let fm = FileManager.default
        if let fisier {
            if let d = dosarBonuri, fm.fileExists(atPath: d.path) { try fm.removeItem(at: d) }
            try SeifOblio.sterge()
            try citite.goleste()
            if fm.fileExists(atPath: fisier.path) { try fm.removeItem(at: fisier) }
            Temporare.goleste()
            UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
        }
        primit = nil; uitaOblio(); proprii = nil; netrimiseAici = []; facturare = nil; an = azi.an; evidenta = nil; versiuneRegistru += 1
    }

    /// Șterge operațiunea și documentul ei, în ordinea asta: dacă salvarea eșuează, nu se pierde nimic.
    func sterge(_ id: Int, redeschide: Bool = false) throws {
        try modifica { if redeschide { try $0.repara(.sterge(id)) } else { try $0.sterge(id) } }
        // Și cel care nu a coborât încă: altfel următoarea operațiune cu numărul acesta l-ar primi pe al ei.
        if areDocument(id) { cont.documentSchimbat(id) }
        stergeDocumentul(id)
    }
    func stergeDocumentul(_ id: Int) {
        defer { versiuneDocumente += 1 }
        citite.uita(id)
        while let u = pozaBon(id) { do { try FileManager.default.removeItem(at: u) } catch { return } }
    }

    // MARK: O copie pusă în locul evidenței
    /// Documentele nu sunt în copie: rămân la operațiunile care sunt aceleași. Un număr care e acum al altei operațiuni pierde documentul celei vechi, și aici, și în cont.
    func restaureaza(_ copie: Evidenta) throws {
        let veche = evidenta; var n = copie
        if let veche { n.puneInLocul(veche) }
        // Un document de pe telefon rămas fără operațiune își ține și el numărul.
        n.numereDupa(documente: documentePeTelefon)
        try inlocuieste(n)
        for o in veche?.registru.operatiuni ?? [] where n.registru.operatiuni.contains(where: { $0.id == o.id && !Self.aceeasi($0, o) }) { stergeDocumentul(o.id); cont.documentSchimbat(o.id) }
    }
    /// Operațiunile cu document care nu mai sunt în copie: documentele lor nu se mai văd după restaurare.
    func documenteFaraLoc(_ copie: Evidenta) -> Int {
        (evidenta?.registru.operatiuni ?? []).filter { o in [.aici, .inCont].contains(stareDocument(o.id)) && !copie.registru.operatiuni.contains { $0.id == o.id && Self.aceeasi($0, o) } }.count
    }
    private static func aceeasi(_ a: Operatiune, _ b: Operatiune) -> Bool {
        a.fel.esteIncasare == b.fel.esteIncasare && (a.document == b.document && (a.suma == b.suma || a.explicatie == b.explicatie) || a.suma == b.suma && a.data == b.data && a.explicatie == b.explicatie)
    }
    private var documentePeTelefon: Set<Int> {
        guard let d = dosarBonuri, let l = try? FileManager.default.contentsOfDirectory(at: d, includingPropertiesForKeys: nil) else { return [] }
        return Set(l.compactMap { Int($0.deletingPathExtension().lastPathComponent) })
    }

    // MARK: Plățile fără document
    /// Plățile unei luni care trebuie dovedite cu un document. Comisioanele, taxele, amenzile și retragerile se văd în extras.
    /// `verificate`: cele despre care omul a spus că e bine așa. `nestiute`: nu știm încă ce documente sunt în cont.
    func faraDocument(an: Int, luna: Int) -> (lipsa: Int, verificate: Int, nestiute: Int) {
        guard let e = evidenta else { return (0, 0, 0) }
        var r = (lipsa: 0, verificate: 0, nestiute: 0)
        for o in e.registru.cronologic(an: an, luna: luna) where o.cereDocument && !e.registru.esteStornata(o.id) {
            switch stareDocument(o.id) {
            case .aici, .inCont: break
            case .nestiut: r.nestiute += 1
            case .lipsa: if e.eVerificat("document-\(o.id)") { r.verificate += 1 } else { r.lipsa += 1 }
            }
        }
        return r
    }
}

extension Operatiune {
    /// Comisioanele, taxele, amenzile și retragerile se dovedesc cu extrasul.
    var cereDocument: Bool { !fel.esteIncasare && storneaza == nil && ![.comisioane, .taxePlatite, .retragere, .amenzi].contains(categorie) }
}

extension Depozit: RegistruLocal {
    func dinCont(_ e: Evidenta) throws { try scrie(e); eroareCitire = nil }
    func document(_ id: Int) throws -> Data? { try pozaBon(id).map { try Data(contentsOf: $0) } }
    func documentDinCont(_ d: Data, id: Int) throws { try scrieDocument(d, id: id) }
    func stergeDocumentele(fara raman: Set<Int>) throws {
        defer { versiuneDocumente += 1 }
        guard raman.isEmpty else {
            let fm = FileManager.default
            for u in try dosarBonuri.map({ fm.fileExists(atPath: $0.path) ? try fm.contentsOfDirectory(at: $0, includingPropertiesForKeys: nil) : [] }) ?? [] {
                guard let id = Int(u.deletingPathExtension().lastPathComponent), !raman.contains(id) else { continue }
                try fm.removeItem(at: u); citite.uita(id)
            }
            return
        }
        try citite.goleste()
        if let d = dosarBonuri, FileManager.default.fileExists(atPath: d.path) { try FileManager.default.removeItem(at: d) }
    }
}

extension EroareRegistru: @retroactive LocalizedError {
    public var errorDescription: String? {
        switch self {
        case .sumaInvalida: "Suma trebuie să fie mai mare decât zero."
        case .documentLipsa: "Scrie numărul facturii sau al bonului."
        case .procentInvalid: "Procentul trebuie să fie între 0 și 100."
        case .lunaInchisa: "Luna este închisă. Alege o dată dintr-o lună deschisă sau deschide luna din nou, din Registru, la Acțiuni."
        case .operatiuneInexistenta: "Operațiunea nu mai există sau nu poate fi schimbată."
        case .dejaStornata: "Operațiunea este deja stornată."
        case .areStornare: "Operațiunea are o stornare. Șterge întâi stornarea."
        case .tvaInvalid: "TVA-ul de pe factură trebuie să fie mai mic decât suma plătită."
        }
    }
}

#if DEBUG
extension Evidenta {
    /// Date fictive pentru capturi și teste.
    static var demo: Evidenta {
        var e = Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real))
        func i(_ l: Int, _ z: Int, _ d: String, _ x: String, _ b: Int64) { _ = try? e.incasare(data: Zi(2026, l, z), document: d, explicatie: x, suma: Bani(b), mod: .banca) }
        func p(_ l: Int, _ z: Int, _ d: String, _ x: String, _ b: Int64, _ c: Categorie, _ pr: Int = 100, _ o: Origine = .romania) {
            _ = try? e.plata(data: Zi(2026, l, z), document: d, explicatie: x, suma: Bani(b), mod: .banca, categorie: c, procent: pr, origine: o)
        }
        for l in 1...11 {
            i(l, 12, "MD-00\(10 + l)", "Studio Nord SRL", l == 1 ? 1_580_000 : 1_200_000)
            p(l, 8, "CH-\(l)", "Chirie birou", 120_000, .chirie)
            p(l, 20, "FC-\(l)", "Colaborator grafică", l == 1 ? 209_420 : 130_000, .servicii)
        }
        i(12, 3, "MD-0046", "Atelier Brad SRL", 350_000); p(12, 8, "CH-12", "Chirie birou", 120_000, .chirie)
        p(12, 11, "TEL-12", "Telefon", 8_900, .telefon, 60); i(12, 15, "MD-0047", "Casa Lină SRL", 420_000)
        p(12, 17, "BON-7", "Petrol Vest SRL", 28_000, .auto); p(12, 19, "SW-1", "Abonament software", 31_240, .software, 100, .ue)
        i(12, 22, "MD-0048", "Studio Nord SRL", 650_000)
        return e
    }
    /// Situațiile de la sfârșit de an, fiecare cu argumentul ei.
    mutating func cuProbe(_ a: [String]) {
        func banca(_ z: Zi, _ x: String, _ b: Int64) { _ = try? plata(data: z, document: "Extras \(z.luna < 10 ? "0" : "")\(z.luna).\(z.an)", explicatie: x, suma: Bani(b), mod: .banca, categorie: .materiale, sursa: "banca:\(z.iso):\(b)") }
        // Plata din ianuarie, venită din extras înaintea facturii ei.
        if a.contains("-banca") { banca(Zi(2027, 1, 1), "PROIECTE EXEMPLU", 1_974) }
        if a.contains("-banca-veche") { for i in 1...3 { banca(Zi(2025, 11, i), "Exemplu Vechi \(i)", Int64(i) * 1_000) } }
        // Două bonuri la fel, într-o lună închisă.
        if a.contains("-doua-plati") { for _ in 1...2 { _ = try? plata(data: Zi(2026, 3, 5), document: "B 200", explicatie: "Exemplu Parcare SRL", suma: Bani(1_000), mod: .banca, categorie: .deplasari) }; inchideLuna(an: 2026, luna: 3) }
        if a.contains("-banca-cu-numar") { _ = try? plata(data: Zi(2026, 12, 28), document: "FF-431000", explicatie: "Proiecte Exemplu SRL", suma: Bani(1_974), mod: .banca, categorie: .servicii, sursa: "banca:cu-numar") }
        // Prima rată, scrisă de mână, iar a doua, venită din extras.
        if a.contains("-rata-in-extras") { _ = try? plata(data: Zi(2026, 11, 20), document: "FF-77", explicatie: "Exemplu Rate SRL", suma: Bani(12_345), mod: .banca, categorie: .servicii); banca(Zi(2026, 12, 21), "EXEMPLU RATE", 12_345) }
        // O încasare adusă din extras înaintea facturii ei, și luna de acum închisă cu o versiune mai veche.
        if a.contains("-incasare-banca") { _ = try? incasare(data: Zi(2026, 12, 21), document: "Extras 12.2026", explicatie: "ATELIER BRAD", suma: Bani(300_000), mod: .banca, sursa: "banca:brad") }
        if a.contains("-luna-inchisa") { inchideLuna(an: 2026, luna: 12) }
        if a.contains("-norma") { profil.regim = .norma; norme[2026] = .lei(52_000) }
        if a.contains("-if") { profil.forma = .if; cota = 50 }
    }
    /// O factură din octombrie plătită în decembrie, una citită, în valută, și una scrisă de mână.
    mutating func cuFacturiStraine() {
        func p(_ z: Int, _ d: String, _ x: String, _ b: Int64, _ o: Origine, _ v: Valuta? = nil, _ f: Zi? = nil) { _ = try? plata(data: Zi(2026, 12, z), document: d, explicatie: x, suma: Bani(b), mod: .banca, categorie: .software, origine: o, valuta: v, dataFactura: f) }
        p(21, "OCT-1", "Exemplu Octombrie", 100_000, .ue, nil, Zi(2026, 10, 20))
        p(16, "EUR-1", "Exemplu Valuta", 51_000, .afaraUE, Valuta(suma: Bani(10_000), moneda: "EUR", curs: 51_000)); p(16, "LEI-1", "Exemplu Lei", 50_000, .afaraUE)
    }
}
#endif
