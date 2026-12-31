import Foundation
import Observation

public struct StareCont: Codable, Equatable, Sendable {
    public var email: String, accesPana: Int64, proba: Bool, abonament: Bool, seOpreste: Bool
    /// Lipsesc la un server sau un fișier mai vechi.
    public var stare: String?, plan: String?, seTaxeaza: Int64?, admin: Bool?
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
    func document(_ id: Int) -> Data?
    func documentDinCont(_ d: Data, id: Int) throws
    func stergeDocumentele() throws
}

/// Unde își ține contul lucrurile. Cheia stă în Keychain, restul în fișiere.
@MainActor public struct PastrareCont {
    public var token: () throws -> String?, puneToken: (String?) throws -> Void
    public var meta: () -> Data?, puneMeta: (Data?) throws -> Void
    /// Al cui e registrul de pe telefon, ca datele unui client să nu ajungă în contul altuia.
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
    public typealias Trimite = @Sendable (_ metoda: String, _ cale: String, _ corp: Data?, _ tip: String, _ token: String?) async throws -> (Int, Data)
    private struct Meta: Codable { var baza = 0, murdar = false, deTrimis: Set<Int> = [], stiute: [Int: String] = [:], stare: StareCont? }

    /// Fără server configurat, aplicația rămâne doar pe telefon.
    public let pornit: Bool
    public private(set) var stare: StareCont?
    public private(set) var sincron = Sincron.seSalveaza   // până la prima verificare nu spunem că totul e salvat
    /// Evidența din cont, când diferă și ea, și cea de pe telefon. Alege utilizatorul.
    public private(set) var conflict: Evidenta?
    /// Crește la fiecare schimbare locală; aplicația pornește sincronizarea după ea.
    public private(set) var schimbari = 0
    public private(set) var proprietar: String?

    @ObservationIgnored private let trimite: Trimite
    @ObservationIgnored private let pastrare: PastrareCont?
    @ObservationIgnored private let sha: (Data) -> String
    @ObservationIgnored private var token: String?
    @ObservationIgnored private var meta = Meta()
    @ObservationIgnored private var revizieConflict = 0
    @ObservationIgnored private var curent: Task<Void, Never>?

    public init(trimite: Trimite?, pastrare: PastrareCont?, sha: @escaping (Data) -> String) {
        pornit = trimite != nil
        self.trimite = trimite ?? { _, _, _, _, _ in throw EroareCont("Contul nu este pornit.") }
        self.pastrare = pastrare; self.sha = sha
        proprietar = pastrare?.proprietar()
        guard pornit, let pastrare else { return }
        guard let d = pastrare.meta(), let m = try? JSONDecoder().decode(Meta.self, from: d) else {
            // Keychain supraviețuiește dezinstalării; la o instalare nouă omul intră din nou.
            try? pastrare.puneToken(nil); return
        }
        meta = m
        // Dacă Keychain nu se poate citi, se cere din nou intrarea; evidența de pe telefon rămâne.
        if let t = try? pastrare.token() { token = t; stare = m.stare }
    }
    /// Doar pe telefon, fără cont: teste și versiuni fără server.
    public static var oprit: Cont { Cont(trimite: nil, pastrare: nil, sha: { _ in "" }) }

    /// Starea unui client, arătată administratorului. Contul acesta nu are cheie și nu vorbește cu serverul.
    public static func caClientul(_ s: StareCont) -> Cont {
        let c = Cont(trimite: { _, _, _, _, _ in throw EroareCont("Asta e doar o previzualizare, cu date de exemplu. Aici nu se plătește și nu se trimite nimic.") }, pastrare: nil, sha: { _ in "" })
        c.stare = s; c.sincron = .salvat; c.previzualizare = true; return c
    }
    public private(set) var previzualizare = false

    public var conectat: Bool { !pornit || stare != nil }
    public var acces: Bool { !pornit || (stare?.accesPana ?? 0) > Int64(Date().timeIntervalSince1970) }
    /// Are ceva ce nu a ajuns încă în cont.
    public var nesalvat: Bool { _ = schimbari; return pornit && token != nil && (meta.murdar || !meta.deTrimis.isEmpty) }

    private func tineMinte() { guard let stare else { return }; meta.stare = stare; try? pastrare?.puneMeta(JSONEncoder().encode(meta)) }

    // MARK: Cereri
    private struct Eroare: Decodable { var eroare: String?, revizie: Int?, cereCurs: Bool?, lipsaStoc: [RefuzServer.LipsaStoc]? }
    private func brut(_ metoda: String, _ cale: String, _ corp: Data? = nil, tip: String = "application/json") async throws -> Data {
        let (cod, d) = try await trimite(metoda, cale, corp, tip, token)
        if cod == 200 { return d }
        let e = try? JSONDecoder().decode(Eroare.self, from: d)
        throw RefuzServer(cod: cod, mesaj: e?.eroare ?? "Serverul nu a putut răspunde acum. Încearcă mai târziu.", revizie: e?.revizie, cereCurs: e?.cereCurs ?? false, lipsaStoc: e?.lipsaStoc ?? [])
    }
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
    private struct Intrare: Decodable { let token: String, cont: StareCont }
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
        // Verificarea stă aici, nu doar în ecran: registrul altui cont nu are voie să plece în contul acesta.
        func alAltuia() -> EroareCont { EroareCont("Pe telefon sunt datele contului \(proprietar ?? "").") }
        if areEvidenta && !esteAlLui(email) { throw alAltuia() }
        let r: Intrare = try await cere("POST", cale, corp)
        if areEvidenta && !esteAlLui(r.cont.email) { throw alAltuia() }
        try pastrare?.puneToken(r.token)
        token = r.token
        // La reintrarea în același cont continuăm de unde am rămas. Un registru fără proprietar, făcut înainte de conturi, devine al acestui cont.
        if proprietar != r.cont.email || !areEvidenta { meta = Meta(); meta.murdar = areEvidenta }
        try pastrare?.puneProprietar(r.cont.email)
        proprietar = r.cont.email; stare = r.cont; tineMinte(); schimbari += 1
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
            stare = c.stare; tineMinte()
            guard try await evidenta(d, c.revizie) else { sincron = .conflict; return }
            try await documente(d)
            sincron = meta.murdar || !meta.deTrimis.isEmpty ? (acces ? .oprit : .faraAcces) : .salvat
        } catch let e as RefuzServer {
            switch e.cod {
            case 401: token = nil; stare = nil; try? pastrare?.puneToken(nil); sincron = .oprit
            case 402: sincron = .faraAcces
            default: sincron = .oprit
            }
        } catch is URLError { sincron = .faraInternet } catch { sincron = .oprit }
    }

    private struct Citita: Decodable { let revizie: Int, date: String? }
    private struct DeScris: Encodable { let baza: Int, date: String }
    private struct Scrisa: Decodable { let revizie: Int }
    private static func laFel(_ a: Evidenta?, _ b: Evidenta?) -> Bool {
        let e = JSONEncoder(); e.outputFormatting = .sortedKeys
        return (try? e.encode(a)) == (try? e.encode(b))
    }
    private func evidenta(_ d: any RegistruLocal, _ revizie: Int, incercari: Int = 4) async throws -> Bool {
        if revizie != meta.baza || (d.evidenta == nil && revizie > 0) {
            let r: Citita = try await cere("GET", "/evidenta")
            if let text = r.date {
                let dinCont = try JSONDecoder().decode(Evidenta.self, from: Data(text.utf8)), laFel = Self.laFel(d.evidenta, dinCont)
                if !meta.murdar || d.evidenta == nil || laFel {
                    if !laFel { try d.dinCont(dinCont) }
                    meta.baza = r.revizie; meta.murdar = false
                } else { conflict = dinCont; revizieConflict = r.revizie; return false }
            } else { meta.baza = 0; meta.murdar = d.evidenta != nil }
            tineMinte()
        }
        if meta.murdar, let e = d.evidenta, acces {
            let acum = schimbari
            do {
                let r: Scrisa = try await cere("PUT", "/evidenta", DeScris(baza: meta.baza, date: String(decoding: JSONEncoder().encode(e), as: UTF8.self)))
                meta.baza = r.revizie
            } catch let x as RefuzServer where x.cod == 409 && incercari > 0 { return try await evidenta(d, x.revizie ?? -1, incercari: incercari - 1) }
            // Dacă s-a schimbat între timp, mai pleacă o dată.
            meta.murdar = schimbari != acum && !Self.laFel(d.evidenta, e)
            tineMinte()
        }
        conflict = nil
        return true
    }

    private var documenteInCont: Set<Int>?
    /// Plata are document în cont, chiar dacă încă nu a coborât pe telefon? Până nu știm, zicem că da, ca să nu îl înlocuim.
    public func areDocument(_ id: Int) -> Bool { documenteInCont?.contains(id) ?? true }
    private struct Lista: Decodable { struct Doc: Decodable { let id: Int, amprenta: String }; let documente: [Doc] }
    private func documente(_ d: any RegistruLocal) async throws {
        guard let ids = d.evidenta.map({ Set($0.registru.operatiuni.map(\.id)) }) else { return }
        let l: Lista = try await cere("GET", "/documente")
        let inCont = Dictionary(l.documente.map { ($0.id, $0.amprenta) }) { a, _ in a }
        documenteInCont = Set(inCont.keys)
        for id in ids where inCont[id] == nil && d.document(id) != nil { meta.deTrimis.insert(id) }
        for id in meta.deTrimis.sorted() {
            if ids.contains(id), let b = d.document(id) {
                guard acces else { continue }
                _ = try await brut("PUT", "/documente/\(id)", b, tip: "application/octet-stream")
                meta.stiute[id] = sha(b)
            } else {
                if inCont[id] != nil { _ = try await brut("DELETE", "/documente/\(id)") }
                meta.stiute[id] = nil
            }
            meta.deTrimis.remove(id); tineMinte()
        }
        for (id, amprenta) in inCont {
            guard ids.contains(id) else { if !meta.murdar { _ = try await brut("DELETE", "/documente/\(id)") }; continue }
            if meta.deTrimis.contains(id) { continue }
            let local = d.document(id)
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
        if dePeTelefon { meta.murdar = true } else {
            try d.dinCont(c); try d.stergeDocumentele()
            meta.deTrimis = []; meta.stiute = [:]; meta.murdar = false
        }
        meta.baza = revizieConflict; conflict = nil; tineMinte()
        await sincronizeaza(d)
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
    public func iesi() async throws { _ = try? await brut("POST", "/iesire"); try uita() }
    public func stergeCont() async throws { if pornit, token != nil { _ = try await brut("DELETE", "/cont"); try uita() } }
    public func uita() throws {
        try pastrare?.puneToken(nil); try pastrare?.puneMeta(nil); try pastrare?.puneProprietar(nil)
        token = nil; stare = nil; meta = Meta(); conflict = nil; proprietar = nil; sincron = .seSalveaza
    }
}
