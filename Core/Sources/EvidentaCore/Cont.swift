import Foundation
import Observation

public struct StareCont: Codable, Equatable, Sendable {
    public var email: String, accesPana: Int64, proba: Bool, abonament: Bool, seOpreste: Bool
    /// Lipsesc la un server sau un fișier mai vechi.
    public var stare: String?, plan: String?, seTaxeaza: Int64?, admin: Bool?
    /// Numărul contului. Adresa se poate repeta, după ce un cont e șters și făcut din nou; numărul nu.
    public var id: String?
    public var anual: Bool { plan != "lunar" }
    public var abonare: StareAbonament { .din(stare, accesPana: accesPana, abonament: abonament, acum: Int64(Date().timeIntervalSince1970)) }
}

/// Conturile clienților, pentru administrator. Textele vin gata scrise de la server.
public struct Administrare: Decodable, Sendable {
    public struct Cifra: Decodable, Sendable, Identifiable { public let nume: String, valoare: String, detaliu: String?; public var id: String { nume } }
    public struct Filtru: Decodable, Sendable, Identifiable { public let cheie: String, nume: String, n: Int; public var id: String { cheie } }
    public struct Client: Decodable, Sendable, Identifiable { public let id: String, email: String, stare: String, stareText: String, detaliu: String }
    public struct Perioada: Decodable, Sendable, Identifiable { public let cheie: String, nume: String; public var id: String { cheie } }
    public struct Grafic: Decodable, Sendable, Identifiable {
        public struct Punct: Decodable, Sendable { public let nume: String, valoare: Double, text: String }
        public let cheie: String, tip: String, titlu: String, total: String, detaliu: String, gol: String?, puncte: [Punct]
        public var id: String { cheie }
    }
    public let cifre: [Cifra], filtre: [Filtru], conturi: [Client], total: Int
    public let perioade: [Perioada]?, grafice: [Grafic]?
    /// Ce s-a mai întâmplat: conturi noi și plăți. `fel`: b nou, v bine, a atenție. Lipsesc la un server mai vechi.
    public struct Intamplare: Decodable, Sendable { public let id: String?, nume: String, ce: String, fel: String, cand: String }
    public let intamplari: [Intamplare]?
}
/// Un telefon sau un browser conectat la cont.
public struct Dispozitiv: Decodable, Equatable, Sendable { public let nume: String?, folosita: Int64, acesta: Bool }
/// Plățile abonamentului și cardul, doar ce arată Stripe: ultimele patru cifre și legătura chitanței.
public struct PlatiCont: Decodable, Sendable {
    public struct Plata: Decodable, Sendable { public let data: String, ce: String, suma: String, chitanta: String? }
    public let plati: [Plata], card: String
}
public struct ContClient: Decodable, Sendable {
    public struct Rand: Decodable, Sendable, Identifiable { public let nume: String, valoare: String, detaliu: String?; public var id: String { nume } }
    public struct Actiune: Decodable, Sendable, Identifiable { public let cheie: String, nume: String, intrebare: String, periculos: Bool; public var id: String { cheie } }
    public struct Zile: Decodable, Sendable { public let acum: Int, min: Int, max: Int, text: String }
    public let id: String, email: String, randuri: [Rand], actiuni: [Actiune], plati: [Rand], nota: String?
    /// Zilele gratuite care se pot da acum și contul așa cum îl primește clientul. Lipsesc la un server mai vechi.
    public let zile: Zile?, vedere: StareCont?
}

/// Serverul a refuzat cererea, cu un mesaj pentru om.
public struct RefuzServer: LocalizedError, Sendable {
    public let cod: Int, mesaj: String, revizie: Int?
    /// Ce a mai spus serverul la o factură refuzată.
    public var cereCurs = false, lipsaStoc: [LipsaStoc] = []
    public struct LipsaStoc: Decodable, Sendable { public let nume: String, um: String, ai: Int64, vrei: Int64 }
    public var errorDescription: String? { mesaj }
}
public struct EroareCont: LocalizedError, Sendable {
    public let mesaj: String
    public init(_ m: String) { mesaj = m }
    public var errorDescription: String? { mesaj }
}

/// Datele de pe telefon, așa cum le vede sincronizarea.
@MainActor public protocol RegistruLocal: AnyObject {
    var evidenta: Evidenta? { get }
    /// Evidența venită din cont: se scrie pe telefon, dar nu pleacă înapoi.
    func dinCont(_ e: Evidenta) throws
    /// nil doar când documentul nu există. Un fișier care există, dar nu se poate citi (telefonul e blocat), e o eroare: altfel ar trece drept șters.
    func document(_ id: Int) throws -> Data?
    func documentDinCont(_ d: Data, id: Int) throws
    func stergeDocumentul(_ id: Int) throws
    /// Șterge documentele de pe telefon, fără cele ale operațiunilor `raman`.
    func stergeDocumentele(fara raman: Set<Int>) throws
}

/// Unde își ține contul lucrurile. Cheia stă în Keychain, restul în fișiere.
@MainActor public struct PastrareCont {
    public var token: () throws -> String?, puneToken: (String?) throws -> Void
    public var meta: () -> Data?, puneMeta: (Data?) throws -> Void
    /// Al cui e registrul de pe telefon, ca datele unui client să nu ajungă în contul altuia: adresa și, pe rândul al doilea, numărul contului.
    public var proprietar: () -> String?, puneProprietar: (String?) throws -> Void
    public init(token: @escaping () throws -> String?, puneToken: @escaping (String?) throws -> Void, meta: @escaping () -> Data?, puneMeta: @escaping (Data?) throws -> Void,
                proprietar: @escaping () -> String?, puneProprietar: @escaping (String?) throws -> Void) {
        self.token = token; self.puneToken = puneToken; self.meta = meta; self.puneMeta = puneMeta; self.proprietar = proprietar; self.puneProprietar = puneProprietar
    }
}

/// Contul utilizatorului și copia evidenței din el. Telefonul lucrează mereu pe copia lui, și fără internet;
/// ce se schimbă pleacă în cont când se poate. Aceleași reguli ca pe Android.
@MainActor @Observable public final class Cont {
    public enum Sincron: Sendable { case salvat, seSalveaza, faraInternet, conflict, oprit, faraAcces }
    public typealias Trimite = @Sendable (_ metoda: String, _ cale: String, _ corp: Data?, _ tip: String, _ token: String?, _ cont: String?) async throws -> (Int, Data)
    private struct Meta: Codable { var baza = 0, murdar = false, deTrimis: Set<Int> = [], stiute: [Int: String] = [:], stare: StareCont?, documente: Set<Int>?
        /// Amprenta variantei trimise ultima oară, fără răspuns încă: dacă o găsim în cont, e a noastră, nu a altui dispozitiv.
        var trimisa: String?
        /// Cel mai mare număr din ultima variantă comună. Ce are număr mai mare s-a adăugat după aceea, deci în cont același număr poate fi al altei operațiuni. Lipsește la un fișier mai vechi.
        var comuna: Int?
    }

    /// Fără server configurat, aplicația rămâne doar pe telefon.
    public let pornit: Bool
    public private(set) var stare: StareCont?
    public private(set) var sincron = Sincron.seSalveaza   // până la prima verificare nu spunem că totul e salvat
    /// Evidența din cont, când diferă și ea, și cea de pe telefon. Alege utilizatorul.
    public private(set) var conflict: Evidenta?
    /// Crește la fiecare schimbare locală; aplicația pornește sincronizarea după ea.
    public private(set) var schimbari = 0
    public private(set) var proprietar: String?
    /// S-a intrat într-un cont, dar registrul de pe telefon e al altuia. Nimic nu se scrie până nu alege omul.
    public struct Strain: Equatable, Sendable {
        public let email: String, proprietar: String
        /// Aceeași adresă, dar contul a fost șters și făcut din nou.
        public var refacut: Bool { email == proprietar }
    }
    public private(set) var strain: Strain?

    @ObservationIgnored private let trimite: Trimite
    @ObservationIgnored private let pastrare: PastrareCont?
    @ObservationIgnored private let sha: (Data) -> String
    @ObservationIgnored private var token: String?
    @ObservationIgnored private var meta = Meta()
    @ObservationIgnored private var revizieConflict = 0
    @ObservationIgnored private var curent: Task<Void, Never>?
    @ObservationIgnored private var idProprietar: String?
    @ObservationIgnored private var inAsteptare: (token: String, cont: StareCont)?
    /// Crește la intrare și la ieșire. Un răspuns cerut înainte și venit după se aruncă.
    @ObservationIgnored public private(set) var sesiune = 0

    public init(trimite: Trimite?, pastrare: PastrareCont?, sha: @escaping (Data) -> String) {
        pornit = trimite != nil
        self.trimite = trimite ?? { _, _, _, _, _, _ in throw EroareCont("Contul nu este pornit.") }
        self.pastrare = pastrare; self.sha = sha
        let p = pastrare?.proprietar()?.split(separator: "\n").map(String.init) ?? []
        proprietar = p.first; idProprietar = p.count > 1 ? p[1] : nil
        guard pornit, let pastrare else { return }
        guard let d = pastrare.meta(), let m = try? JSONDecoder().decode(Meta.self, from: d) else {
            // Keychain supraviețuiește dezinstalării; la o instalare nouă omul intră din nou.
            try? pastrare.puneToken(nil); return
        }
        meta = m; documenteInCont = m.documente
        // Dacă Keychain nu se poate citi, se cere din nou intrarea; evidența de pe telefon rămâne.
        if let t = try? pastrare.token() { token = t; stare = m.stare }
    }
    /// Doar pe telefon, fără cont: teste și versiuni fără server.
    public static var oprit: Cont { Cont(trimite: nil, pastrare: nil, sha: { _ in "" }) }

    /// Starea unui client, arătată administratorului. Contul acesta nu are cheie și nu vorbește cu serverul.
    public static func caClientul(_ s: StareCont) -> Cont {
        let c = Cont(trimite: { _, _, _, _, _, _ in throw EroareCont("Asta e doar o previzualizare, cu date de exemplu. Aici nu se plătește și nu se trimite nimic.") }, pastrare: nil, sha: { _ in "" })
        c.stare = s; c.sincron = .salvat; c.previzualizare = true; return c
    }
    public private(set) var previzualizare = false

    public var conectat: Bool { !pornit || stare != nil }
    public var acces: Bool { !pornit || (stare?.accesPana ?? 0) > Int64(Date().timeIntervalSince1970) }
    /// Are ceva ce nu a ajuns încă în cont.
    public var nesalvat: Bool { _ = schimbari; return pornit && token != nil && (meta.murdar || !meta.deTrimis.isEmpty) }

    /// La fel, chiar dacă s-a ieșit din cont între timp și registrul a rămas pe telefon.
    public var ramasNesalvat: Bool { _ = schimbari; return pornit && (meta.murdar || !meta.deTrimis.isEmpty) }

    private func tineMinte() { guard let stare else { return }; meta.stare = stare; meta.documente = documenteInCont; try? pastrare?.puneMeta(JSONEncoder().encode(meta)) }

    // MARK: Cereri
    private struct Eroare: Decodable { var eroare: String?, revizie: Int?, cereCurs: Bool?, lipsaStoc: [RefuzServer.LipsaStoc]?, altCont: Bool? }
    private func brut(_ metoda: String, _ cale: String, _ corp: Data? = nil, tip: String = "application/json") async throws -> Data {
        let s = sesiune, cod: Int, d: Data
        // Cine scrie spune și pentru ce cont, ca nimic să nu ajungă în altul.
        do { (cod, d) = try await trimite(metoda, cale, corp, tip, token, metoda == "GET" || token == nil ? nil : stare?.id) }
        catch { throw s == sesiune ? error : CancellationError() }
        guard s == sesiune else { throw CancellationError() }
        if cod == 200 { return d }
        throw await refuz(cod, d)
    }
    private func refuz(_ cod: Int, _ d: Data) async -> RefuzServer {
        let e = try? JSONDecoder().decode(Eroare.self, from: d)
        if cod == 412, e?.altCont == true { await reiaContul(); return RefuzServer(cod: cod, mesaj: "Telefonul e acum în alt cont. Nu s-a schimbat nimic. Încearcă din nou.", revizie: nil) }
        return RefuzServer(cod: cod, mesaj: e?.eroare ?? "Serverul nu a putut răspunde acum. Încearcă mai târziu.", revizie: e?.revizie, cereCurs: e?.cereCurs ?? false, lipsaStoc: e?.lipsaStoc ?? [])
    }
    /// Nu scriem nimic până nu știm al cui e contul. Dacă nu e al registrului de pe telefon, omul intră din nou.
    private func reiaContul() async {
        let s = sesiune
        guard let (cod, d) = try? await trimite("GET", "/cont", nil, "application/json", token, nil), s == sesiune, cod == 200, let c = try? JSONDecoder().decode(StareCont.self, from: d) else { return }
        if eAltul(c, nil) { deconecteaza() } else { stare = c; tineMinte() }
    }
    private func deconecteaza() { sesiune += 1; token = nil; stare = nil; try? pastrare?.puneToken(nil); sincron = .oprit }
    private func cere<T: Decodable>(_ metoda: String, _ cale: String, _ corp: some Encodable = [String: String]()) async throws -> T {
        let d = try await brut(metoda, cale, metoda == "GET" ? nil : JSONEncoder().encode(corp))
        do { return try JSONDecoder().decode(T.self, from: d) } catch { throw EroareCont("Serverul a trimis un răspuns neașteptat. Încearcă mai târziu.") }
    }

    // MARK: Facturarea
    public func api<T: Decodable>(_ metoda: String, _ cale: String) async throws -> T { try await cere(metoda, cale) }
    public func api<T: Decodable>(_ metoda: String, _ cale: String, corp: some Encodable) async throws -> T { try await cere(metoda, cale, corp) }
    public func fisier(_ metoda: String, _ cale: String) async throws -> Data { try await brut(metoda, cale) }
    public func fisier(_ metoda: String, _ cale: String, corp: some Encodable) async throws -> Data { try await brut(metoda, cale, JSONEncoder().encode(corp)) }
    public func trimiteSigla(_ d: Data) async throws { _ = try await brut("PUT", "/facturare/sigla", d, tip: "application/octet-stream") }

    // MARK: Intrarea
    public func esteAlLui(_ email: String) -> Bool { proprietar == nil || proprietar == email.trimmingCharacters(in: .whitespaces).lowercased() }
    private struct Intrare: Decodable {
        struct Revizie: Decodable { let revizie: Int? }
        enum Chei: CodingKey { case token, cont }
        let token: String, cont: StareCont, revizie: Int?
        init(from d: any Decoder) throws {
            let c = try d.container(keyedBy: Chei.self)
            token = try c.decode(String.self, forKey: .token); cont = try c.decode(StareCont.self, forKey: .cont); revizie = try c.decode(Revizie.self, forKey: .cont).revizie
        }
    }
    /// Contul e altul decât al registrului de pe telefon? Numărul contului decide, chiar dacă adresa e aceeași.
    private func eAltul(_ c: StareCont, _ revizie: Int?) -> Bool {
        guard let proprietar else { return false }   // registru făcut înainte de conturi
        if let a = idProprietar, let b = c.id { return a != b }
        // Registru fără număr: dacă în cont e o versiune mai veche decât cea văzută de telefon, contul e făcut din nou.
        return proprietar != c.email || (revizie ?? .max) < meta.baza
    }
    private func puneProprietar(_ c: StareCont) throws {
        try pastrare?.puneProprietar(c.email + (c.id.map { "\n" + $0 } ?? "")); proprietar = c.email; idProprietar = c.id
    }
    /// Adresa din biletul Google. Serverul verifică biletul.
    public nonisolated static func email(dinBilet bilet: String) -> String? {
        struct Date: Decodable { let email: String }
        let p = bilet.split(separator: ".", omittingEmptySubsequences: false)
        guard p.count == 3 else { return nil }
        var t = String(p[1]).replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        t += String(repeating: "=", count: (4 - t.count % 4) % 4)
        return Data(base64Encoded: t).flatMap { try? JSONDecoder().decode(Date.self, from: $0).email }
    }
    /// Clientul Google cu care se intră din aplicație; nil cât timp intrarea cu Google nu e pornită pe server.
    public func clientGoogle() async -> String? {
        struct Server: Decodable { var googleAplicatie: String? }
        let s: Server? = try? await cere("GET", "/")
        return s?.googleAplicatie
    }
    public func trimiteCod(_ email: String) async throws { let _: Gol = try await cere("POST", "/cod", ["email": email.trimmingCharacters(in: .whitespaces)]) }
    /// Intrarea cu codul primit pe email.
    public func intra(email: String, cod: String, dispozitiv: String, areEvidenta: Bool) async throws {
        try await intra("/intra", email, ["email": email.trimmingCharacters(in: .whitespaces), "cod": cod, "dispozitiv": dispozitiv], areEvidenta)
    }
    public func intra(bilet: String, dispozitiv: String, areEvidenta: Bool) async throws {
        guard let email = Self.email(dinBilet: bilet) else { throw EroareCont("Google nu a confirmat adresa. Încearcă din nou.") }
        try await intra("/google", email, ["bilet": bilet, "dispozitiv": dispozitiv], areEvidenta)
    }
    private func intra(_ cale: String, _ email: String, _ corp: [String: String], _ areEvidenta: Bool) async throws {
        let r: Intrare = try await cere("POST", cale, corp)
        // Verificarea stă aici, nu doar în ecran: registrul altui cont nu are voie să plece în contul acesta.
        if areEvidenta, eAltul(r.cont, r.revizie) { inAsteptare = (r.token, r.cont); strain = Strain(email: r.cont.email, proprietar: proprietar ?? ""); return }
        // La reintrarea în același cont continuăm de unde am rămas. Un registru fără proprietar, făcut înainte de conturi, devine al acestui cont.
        try primeste(r.token, r.cont, areEvidenta, deLaCapat: proprietar == nil)
    }
    private func primeste(_ t: String, _ c: StareCont, _ areEvidenta: Bool, deLaCapat: Bool) throws {
        try pastrare?.puneToken(t)
        token = t; sesiune += 1
        if deLaCapat || !areEvidenta { meta = Meta(); meta.murdar = areEvidenta; documenteInCont = nil }
        try puneProprietar(c); stare = c; tineMinte(); schimbari += 1
    }
    /// Omul a ales. `goleste` șterge registrul de pe telefon; fără el, registrul se pune în contul acesta, doar dacă adresa e aceeași.
    public func continuaIntrarea(goleste: (() throws -> Void)?) throws {
        guard let x = inAsteptare, let s = strain else { return }
        guard goleste != nil || s.refacut else { throw EroareCont("Pe telefon sunt datele contului \(s.proprietar).") }
        try goleste?()
        inAsteptare = nil; strain = nil
        try primeste(x.token, x.cont, goleste == nil, deLaCapat: true)
    }
    public func renuntaLaIntrare() async {
        guard let x = inAsteptare else { return }
        inAsteptare = nil; strain = nil
        _ = try? await trimite("POST", "/iesire", Data("{}".utf8), "application/json", x.token, x.cont.id)
    }

    public func schimbat() { if pornit, token != nil { meta.murdar = true; tineMinte(); schimbari += 1 } }
    public func documentSchimbat(_ id: Int) { if pornit, token != nil { meta.deTrimis.insert(id); tineMinte(); schimbari += 1 } }

    // MARK: Sincronizarea
    /// Una câte una: a doua cerere o așteaptă pe prima.
    public func sincronizeaza(_ d: any RegistruLocal) async {
        guard pornit, token != nil else { return }
        let inainte = curent
        let t = Task { await inainte?.value; await self.ruleaza(d) }
        curent = t
        await t.value
    }
    private struct Vedere: Decodable {
        let revizie: Int, stare: StareCont
        init(from d: any Decoder) throws { stare = try StareCont(from: d); revizie = try d.container(keyedBy: Cheie.self).decode(Int.self, forKey: .revizie) }
        enum Cheie: CodingKey { case revizie }
    }
    private func ruleaza(_ d: any RegistruLocal) async {
        guard token != nil else { return }
        sincron = .seSalveaza
        do {
            let c: Vedere = try await cere("GET", "/cont")
            if eAltul(c.stare, nil) { deconecteaza(); return }
            stare = c.stare; tineMinte()
            if idProprietar == nil, c.stare.id != nil { try? puneProprietar(c.stare) }
            guard try await evidenta(d, c.revizie) else { sincron = .conflict; return }
            try await documente(d)
            sincron = meta.murdar || !meta.deTrimis.isEmpty ? (acces ? .oprit : .faraAcces) : .salvat
        } catch let e as RefuzServer {
            switch e.cod {
            case 401: deconecteaza()
            case 402: sincron = .faraAcces
            default: sincron = .oprit
            }
        } catch is URLError { sincron = .faraInternet } catch is CancellationError {} catch { sincron = .oprit }
    }

    private struct Citita: Decodable { let revizie: Int, date: String? }
    private struct DeScris: Encodable { let baza: Int, date: String }
    private struct Scrisa: Decodable { let revizie: Int }
    private static func laFel(_ a: Evidenta?, _ b: Evidenta?) -> Bool {
        guard let a = a?.fel(), let b = b?.fel() else { return a == nil && b == nil }
        let e = JSONEncoder(); e.outputFormatting = .sortedKeys
        return a.bife == b.bife && (try? e.encode(a.rest)) == (try? e.encode(b.rest))
    }
    private func evidenta(_ d: any RegistruLocal, _ revizie: Int, incercari: Int = 4) async throws -> Bool {
        if !meta.murdar, revizie == meta.baza, let e = d.evidenta { meta.comuna = e.ultimulNumar }
        if revizie != meta.baza || (d.evidenta == nil && revizie > 0) {
            let r: Citita = try await cere("GET", "/evidenta")
            if let text = r.date {
                let dinCont = try JSONDecoder().decode(Evidenta.self, from: Data(text.utf8)), laFel = Self.laFel(d.evidenta, dinCont)
                if !meta.murdar || d.evidenta == nil || laFel {
                    if !laFel { let veche = d.evidenta; try d.dinCont(dinCont); if let veche { try desparteDocumentele(d, veche, dinCont) } }
                    meta.baza = r.revizie; meta.murdar = false; meta.trimisa = nil; meta.comuna = dinCont.ultimulNumar
                } else if meta.trimisa != nil, meta.trimisa == sha(Data(text.utf8)) { meta.baza = r.revizie; meta.trimisa = nil; meta.comuna = dinCont.ultimulNumar } else { conflict = dinCont; revizieConflict = r.revizie; return false }
            } else { meta.baza = 0; meta.murdar = d.evidenta != nil }
            tineMinte()
        }
        if meta.murdar, let e = d.evidenta, acces {
            let acum = schimbari, d0 = try JSONEncoder().encode(e)
            do {
                // Răspunsul se poate pierde după ce serverul a scris, iar între timp omul mai adaugă ceva: nu e o a doua variantă.
                meta.trimisa = sha(d0); tineMinte()
                let r: Scrisa = try await cere("PUT", "/evidenta", DeScris(baza: meta.baza, date: String(decoding: d0, as: UTF8.self)))
                meta.baza = r.revizie; meta.trimisa = nil; meta.comuna = e.ultimulNumar
            } catch let x as RefuzServer where x.cod == 409 && incercari > 0 { return try await evidenta(d, x.revizie ?? -1, incercari: incercari - 1) }
            // Dacă s-a schimbat între timp, mai pleacă o dată.
            meta.murdar = schimbari != acum && !Self.laFel(d.evidenta, e)
            tineMinte()
        }
        conflict = nil
        return true
    }

    private var documenteInCont: Set<Int>?
    /// Lista documentelor din cont a venit măcar o dată? Se ține minte și fără internet.
    public var documenteStiute: Bool { documenteInCont != nil }
    /// Plata are document în cont, chiar dacă încă nu a coborât pe telefon? Până nu știm, zicem că da, ca să nu îl înlocuim.
    /// Ce așteaptă să plece hotărăște telefonul, deci copia din cont nu mai contează.
    public func areDocument(_ id: Int) -> Bool { _ = schimbari; return !meta.deTrimis.contains(id) && documenteInCont?.contains(id) ?? true }
    /// Ștergerea spune de la ce versiune a registrului pornim: dacă între timp s-a schimbat pe alt telefon, serverul nu șterge, iar noi mai încercăm data viitoare.
    private func stergeDocument(_ id: Int) async throws -> Bool {
        do { _ = try await brut("DELETE", "/documente/\(id)?baza=\(meta.baza)"); return true } catch let e as RefuzServer where e.cod == 409 { return false }
    }
    private struct Lista: Decodable { struct Doc: Decodable { let id: Int, amprenta: String }; let documente: [Doc] }
    private func documente(_ d: any RegistruLocal) async throws {
        guard let ids = d.evidenta.map({ Set($0.registru.operatiuni.map(\.id)) }) else { return }
        let l: Lista = try await cere("GET", "/documente")
        var inCont = Dictionary(l.documente.map { ($0.id, $0.amprenta) }) { a, _ in a }
        documenteInCont = Set(inCont.keys)
        for id in ids where inCont[id] == nil { if try d.document(id) != nil { meta.deTrimis.insert(id) } }
        for id in meta.deTrimis.sorted() {
            if ids.contains(id), let b = try d.document(id) {
                guard acces else { continue }
                _ = try await brut("PUT", "/documente/\(id)", b, tip: "application/octet-stream")
                meta.stiute[id] = sha(b); documenteInCont?.insert(id)
            } else {
                if inCont[id] != nil { guard try await stergeDocument(id) else { continue } }
                meta.stiute[id] = nil; inCont[id] = nil; documenteInCont?.remove(id)
            }
            meta.deTrimis.remove(id); tineMinte()
        }
        for (id, amprenta) in inCont {
            // Un document fără operațiune, rămas după o copie restaurată în browser, se vede acolo la Copie de siguranță. Îl șterge omul, nu telefonul.
            guard ids.contains(id) else { continue }
            if meta.deTrimis.contains(id) { continue }
            let local = try d.document(id)
            if local != nil, meta.stiute[id] == amprenta { continue }
            if local.map(sha) != amprenta {
                let b = try await brut("GET", "/documente/\(id)")
                guard sha(b) == amprenta else { continue }
                try d.documentDinCont(b, id: id)
            }
            meta.stiute[id] = amprenta; tineMinte()
        }
    }

    /// Rezolvă conflictul: rămâne evidența de pe telefon sau cea din cont. Serverul ține oricum copii zilnice, 60 de zile.
    public func alege(_ d: any RegistruLocal, dePeTelefon: Bool) async throws {
        guard let c = conflict else { return }
        if dePeTelefon { try pastreazaDocumentele(d, c); meta.murdar = true } else {
            // Documentele puse aici la operațiuni care sunt și în cont rămân și pleacă după ele; restul coboară din nou din cont.
            let raman = Set(doarPeTelefon(d).filter { oAre(c, $0) }.map(\.id))
            try d.dinCont(c); try d.stergeDocumentele(fara: raman)
            meta.deTrimis.formIntersection(raman); meta.stiute = [:]; meta.murdar = false; meta.comuna = c.ultimulNumar
        }
        meta.baza = revizieConflict; meta.trimisa = nil; conflict = nil; tineMinte()
        await sincronizeaza(d)
    }
    /// Documentele puse pe telefon care nu se știe să fi ajuns în cont. Unul care nu se poate citi acum tot există.
    private func doarPeTelefon(_ d: any RegistruLocal) -> [Operatiune] {
        (d.evidenta?.registru.operatiuni ?? []).filter { o in
            guard meta.deTrimis.contains(o.id) || meta.stiute[o.id] == nil else { return false }
            do { return try d.document(o.id) != nil } catch { return true }
        }
    }
    private func oAre(_ c: Evidenta, _ o: Operatiune) -> Bool { c.registru.operatiuni.contains { $0.id == o.id && eChiarEa($0, o) } }
    /// Pusă după despărțire, e aceeași doar dacă e la fel: două bonuri din aceeași zi și cu aceeași sumă pot avea același număr pe două dispozitive.
    private func eChiarEa(_ a: Operatiune, _ b: Operatiune) -> Bool { a == b || (meta.comuna.map { a.id <= $0 } ?? true) && Self.aceeasi(a, b) }
    /// Operațiunile care lipsesc din varianta din cont și al căror document e doar pe telefon: s-ar pierde la „Ia din cont”.
    public func documentePierdute(_ d: any RegistruLocal) -> [Operatiune] { conflict.map { c in doarPeTelefon(d).filter { !oAre(c, $0) } } ?? [] }
    /// Ce se spune despre ele înainte de alegere; `nil` dacă nu se pierde niciun document.
    public func textPierdute(_ d: any RegistruLocal) -> String? {
        let l = documentePierdute(d).map { "\($0.document) (\($0.explicatie))" }
        return l.isEmpty ? nil : "Dacă iei din cont, se \(l.count == 1 ? "pierde și documentul pus" : "pierd și documentele puse") doar pe telefon la: \(l.prefix(3).joined(separator: ", "))\(l.count > 3 ? " și încă \(l.count - 3)" : "")."
    }
    /// Rămâne registrul de pe telefon, deci și documentele lui. Același număr poate fi altă operațiune în cont: documentul ei nu are ce căuta la a noastră.
    /// Dacă e aceeași operațiune, un document mai nou din cont rămâne.
    private func pastreazaDocumentele(_ d: any RegistruLocal, _ c: Evidenta) throws {
        let inCont = Dictionary(c.registru.operatiuni.map { ($0.id, $0) }) { a, _ in a }
        for o in d.evidenta?.registru.operatiuni ?? [] {
            if let x = inCont[o.id], eChiarEa(o, x) { if meta.stiute[o.id] == nil, try d.document(o.id) != nil { meta.deTrimis.insert(o.id) } } else { meta.deTrimis.insert(o.id) }
        }
    }
    /// Registrul a venit din cont, de pe alt dispozitiv. Un număr care e acum al altei operațiuni, de exemplu după o copie restaurată acolo, nu păstrează documentul celei vechi, altfel ar pleca înapoi în cont.
    private func desparteDocumentele(_ d: any RegistruLocal, _ veche: Evidenta, _ noua: Evidenta) throws {
        let acum = Dictionary(noua.registru.operatiuni.map { ($0.id, $0) }) { a, _ in a }
        for o in veche.registru.operatiuni { if let x = acum[o.id], !Self.aceeasi(o, x) { try d.stergeDocumentul(o.id); meta.stiute[o.id] = nil; meta.deTrimis.remove(o.id) } }
    }
    /// Aceeași operațiune, poate corectată: cel puțin două din dată, număr, nume și sumă au rămas.
    private static func aceeasi(_ a: Operatiune, _ b: Operatiune) -> Bool {
        a.fel.esteIncasare == b.fel.esteIncasare && [a.data == b.data, a.document == b.document, a.explicatie == b.explicatie, a.suma == b.suma].filter { $0 }.count >= 2
    }

    /// Datele activității, de la ANAF.
    public func cautaFirma(_ cui: String) async throws -> FirmaGasita { try await cere("POST", "/firma", ["cui": cui]) }

    // MARK: Administrarea, doar pentru adresa de administrator; serverul verifică la fiecare cerere
    private func parametri(_ p: [(String, String)]) -> String {
        var permise = CharacterSet.alphanumerics; permise.insert(charactersIn: "-._~")
        return p.map { "\($0)=\($1.trimmingCharacters(in: .whitespaces).addingPercentEncoding(withAllowedCharacters: permise) ?? "")" }.joined(separator: "&")
    }
    public func administrare(cauta: String, stare: String, de: Int, perioada: String = "30", exemplu: Bool = false) async throws -> Administrare {
        try await cere("GET", "/admin?" + parametri([("cauta", cauta), ("stare", stare), ("de", String(de)), ("perioada", perioada)] + (exemplu ? [("exemplu", "1")] : [])))
    }
    public func client(_ id: String) async throws -> ContClient { try await cere("GET", "/admin/cont?" + parametri([("id", id)])) }
    public func administreaza(_ id: String, _ actiune: String) async throws -> String {
        struct Mesaj: Decodable { let mesaj: String }
        let m: Mesaj = try await cere("POST", "/admin/actiune", ["id": id, "cheie": actiune]); return m.mesaj
    }

    // MARK: Abonamentul și ieșirea
    private struct Adresa: Decodable { let adresa: String }
    private struct Gol: Decodable {}
    private func pagina(_ cale: String, _ corp: [String: String] = [:]) async throws -> URL {
        let r: Adresa = try await cere("POST", cale, corp)
        guard let u = URL(string: r.adresa), u.scheme == "https" || Self.deProba(u) else { throw EroareCont("Serverul a trimis un răspuns neașteptat. Încearcă mai târziu.") }
        return u
    }
    private static func deProba(_ u: URL) -> Bool {
        #if DEBUG
        return u.host() == "localhost"
        #else
        return false
        #endif
    }
    /// Oprește sau reia plata automată.
    public func opreste(_ da: Bool) async throws { let c: Vedere = try await cere("POST", da ? "/opreste" : "/reia"); stare = c.stare; tineMinte() }
    public func adresaPlata(anual: Bool) async throws -> URL { try await pagina("/plata", ["plan": anual ? "anual" : "lunar"]) }
    public func adresaPortal() async throws -> URL { try await pagina("/portal") }
    public func retrage() async throws { let _: Gol = try await cere("POST", "/retragere"); try await improspateaza() }
    public func improspateaza() async throws { let c: Vedere = try await cere("GET", "/cont"); stare = c.stare; tineMinte() }
    public func plati() async throws -> PlatiCont { try await cere("GET", "/plati") }
    public func dispozitive() async throws -> [Dispozitiv] { struct Lista: Decodable { let dispozitive: [Dispozitiv] }; let l: Lista = try await cere("GET", "/dispozitive"); return l.dispozitive }
    /// Scoate din cont toate celelalte telefoane și browsere. Întoarce câte erau.
    public func iesiDePeCelelalte() async throws -> Int { struct Iesite: Decodable { let iesite: Int }; let r: Iesite = try await cere("POST", "/iesire-peste-tot"); return r.iesite }
    /// Înainte de ieșire, tot ce e nou trebuie să ajungă în cont. Întoarce `false` când pe telefon rămân schimbări care nu pot ajunge acolo,
    /// fiindcă pe cont nu e abonament: atunci se iese doar dacă omul spune că le pierde.
    public func pregatesteIesirea(_ d: any RegistruLocal) async throws -> Bool {
        if previzualizare { throw EroareCont("Asta e doar o previzualizare. Apasă Ieși, sus.") }
        await sincronizeaza(d)
        // Telefonul a fost scos din cont între timp: nu știm ce mai e acolo, deci registrul rămâne pe telefon.
        guard conectat else { throw EroareCont("Telefonul fusese deja scos din cont, deci nu s-a șters nimic de pe el. Intră din nou, ca ultimele schimbări să ajungă în cont.") }
        if nesalvat, acces { throw EroareCont("Pe telefon ai schimbări care nu au ajuns în cont. Verifică internetul și încearcă din nou.") }
        return !nesalvat
    }
    /// Întâi se golește telefonul, apoi se uită al cui era: dacă ștergerea pică, registrul rămâne al contului lui.
    public func iesi(_ goleste: () throws -> Void = {}) async throws {
        let t = token, id = stare?.id
        sesiune += 1
        try goleste(); try uita()
        if let t { _ = try? await trimite("POST", "/iesire", Data("{}".utf8), "application/json", t, id) }
    }
    public func stergeCont(_ goleste: () throws -> Void = {}) async throws {
        if pornit, let t = token {
            let s = sesiune, (cod, d) = try await trimite("DELETE", "/cont", nil, "application/json", t, stare?.id)
            guard cod == 200 else { throw s == sesiune ? await refuz(cod, d) : CancellationError() }
            // Cât a răspuns serverul, o sincronizare a putut vedea că nu mai e contul și a scos telefonul din el; tot trebuie golit.
            // Dacă între timp s-a intrat în alt cont, nu se atinge nimic.
            guard token == t || token == nil else { throw CancellationError() }
        }
        sesiune += 1
        // Contul nu mai există; dacă telefonul nu se poate goli acum, la reluare rămâne doar asta de făcut.
        do { try goleste() } catch { token = nil; try? pastrare?.puneToken(nil); throw error }
        if pornit { try uita() }
    }
    public func uita() throws {
        sesiune += 1
        try pastrare?.puneToken(nil); try pastrare?.puneMeta(nil); try pastrare?.puneProprietar(nil)
        token = nil; stare = nil; meta = Meta(); conflict = nil; proprietar = nil; idProprietar = nil; documenteInCont = nil; sincron = .seSalveaza
    }
}
