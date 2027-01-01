import Foundation
import Security
import EvidentaCore

struct ContOblio: Codable, Equatable {
    var email: String, cheie: String, firma: FirmaOblio
}

/// Ține contul Oblio în Keychain: criptat, doar pe acest telefon, citibil doar cât e deblocat.
/// Nu intră în copia de siguranță a aplicației și nici în iCloud.
enum SeifOblio {
    private static var baza: [CFString: Any] { [kSecClass: kSecClassGenericPassword, kSecAttrService: "oblio", kSecAttrAccount: "cont"] }

    static func citeste() throws -> ContOblio? {
        var r: CFTypeRef?
        let s = SecItemCopyMatching(baza.merging([kSecReturnData: true]) { $1 } as CFDictionary, &r)
        if s == errSecItemNotFound { return nil }
        guard s == errSecSuccess, let d = r as? Data else { throw EroareOblio.seif(s) }
        return try JSONDecoder().decode(ContOblio.self, from: d)
    }
    static func salveaza(_ c: ContOblio) throws {
        try sterge()
        let s = SecItemAdd(baza.merging([kSecValueData: try JSONEncoder().encode(c), kSecAttrAccessible: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]) { $1 } as CFDictionary, nil)
        guard s == errSecSuccess else { throw EroareOblio.seif(s) }
    }
    static func sterge() throws {
        let s = SecItemDelete(baza as CFDictionary)
        guard s == errSecSuccess || s == errSecItemNotFound else { throw EroareOblio.seif(s) }
    }
}

enum EroareOblio: LocalizedError {
    case autentificare, preaMulte, server(Int), raspuns, faraFirme, seif(OSStatus)
    /// Oblio a înțeles cererea și a refuzat-o, deci sigur nu a făcut nimic.
    case refuz(String)
    var errorDescription: String? {
        switch self {
        case .autentificare: "Oblio nu a acceptat emailul sau cheia. Cheia se schimbă când îți resetezi parola Oblio."
        case .preaMulte: "Prea multe cereri către Oblio. Încearcă din nou peste un minut."
        case .server(let c): "Oblio nu a putut răspunde acum (cod \(c)). Încearcă mai târziu."
        case .raspuns: "Oblio a trimis un răspuns pe care aplicația nu îl înțelege. Nu s-a importat nimic."
        case .refuz(let m): m
        case .faraFirme: "Contul Oblio nu are nicio firmă."
        case .seif(let c): "Telefonul nu a putut accesa datele salvate în siguranță (cod \(c))."
        }
    }
}

/// Mesajul de arătat pentru orice eroare de la Oblio.
func mesajOblio(_ e: any Error) -> String {
    if let u = e as? URLError { return u.code == .notConnectedToInternet ? "Nu ai internet." : "Nu m-am putut conecta la Oblio. Încearcă din nou." }
    return e.localizedDescription
}

/// Vorbește direct cu Oblio, fără alt server.
struct ClientOblio: Sendable {
    let trimite: @Sendable (URLRequest) async throws -> (Data, Int)

    static let real: ClientOblio = {
        let c = URLSessionConfiguration.ephemeral   // fără cache, fără cookie-uri pe disc
        c.urlCache = nil; c.httpCookieStorage = nil; c.timeoutIntervalForRequest = 30; c.tlsMinimumSupportedProtocolVersion = .TLSv12
        let s = URLSession(configuration: c, delegate: FaraRedirectionari(), delegateQueue: nil)
        return ClientOblio { r in
            let (d, h) = try await s.data(for: r)
            return (d, (h as? HTTPURLResponse)?.statusCode ?? 0)
        }
    }()

    static var curent: ClientOblio {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-demo") { return .demo }
        #endif
        return .real
    }

    private struct Token: Decodable { let access_token: String }

    func autentifica(email: String, cheie: String) async throws -> String {
        var r = URLRequest(url: URL(string: "https://www.oblio.eu/api/authorize/token")!)
        r.httpMethod = "POST"
        r.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        r.httpBody = Data(FormularOblio.codifica([("client_id", email), ("client_secret", cheie)]).utf8)
        let t: Token = try await cere(r, autentificare: true)
        return t.access_token
    }
    func firme(token: String) async throws -> [FirmaOblio] {
        let r: RaspunsOblio<[FirmaOblio]> = try await cere(get("nomenclature/companies", [], token))
        guard !r.data.isEmpty else { throw EroareOblio.faraFirme }
        return r.data
    }
    /// Facturile emise între cele două date, cu încasările lor.
    func facturi(token: String, cif: String, de: Zi, pana: Zi) async throws -> [FacturaOblio] {
        var toate: [FacturaOblio] = []
        while true {
            let r: RaspunsOblio<[FacturaOblio]> = try await cere(get("docs/invoice/list", [
                ("cif", cif), ("issuedAfter", de.iso), ("issuedBefore", pana.iso), ("draft", "0"), ("canceled", "0"), ("withCollects", "1"), ("withEinvoiceStatus", "1"),
                ("orderBy", "id"), ("orderDir", "ASC"), ("limitPerPage", "100"), ("offset", String(toate.count)),
            ], token))
            toate += r.data
            if r.data.count < 100 { return toate }
            guard toate.count < 20_000 else { throw EroareOblio.raspuns }
            try await Task.sleep(for: .milliseconds(400))   // limita Oblio: 30 de cereri la 10 secunde
        }
    }

    func serii(token: String, cif: String) async throws -> [SerieOblio] {
        let r: RaspunsOblio<[SerieOblio]> = try await cere(get("nomenclature/series", [("cif", cif)], token))
        return SerieOblio.deFacturi(r.data)
    }
    func clienti(token: String, cif: String) async throws -> [ClientFactura] {
        var toti: [ClientFactura] = []
        while toti.count < 5_000 {
            let r: RaspunsOblio<[ClientFactura]> = try await cere(get("nomenclature/clients", [("cif", cif), ("offset", String(toti.count))], token))
            toti += r.data
            if r.data.count < 250 { break }
            try await Task.sleep(for: .milliseconds(400))
        }
        return toti.filter { !$0.nume.isEmpty }
    }
    func produse(token: String, cif: String) async throws -> [ProdusOblio] {
        var toate: [ProdusOblio] = []
        while toate.count < 5_000 {
            let r: RaspunsOblio<[ProdusOblio]> = try await cere(get("nomenclature/products", [("cif", cif), ("offset", String(toate.count))], token))
            toate += r.data
            if r.data.count < 250 { break }
            try await Task.sleep(for: .milliseconds(400))
        }
        return toate.filter(\.bun)
    }
    func emite(token: String, cif: String, _ f: FacturaNoua) async throws -> FacturaEmisa {
        let r: RaspunsOblio<FacturaEmisa> = try await cere(trimitere("POST", "docs/invoice", try JSONEncoder().encode(f.cerere(cif: cif)), "application/json", token))
        return r.data
    }
    func trimiteSPV(token: String, cif: String, serie: String, numar: String) async throws -> StareSPV {
        let r: RaspunsOblio<StareSPV> = try await cere(trimitere("POST", "docs/einvoice", Data(FormularOblio.codifica([("cif", cif), ("seriesName", serie), ("number", numar)]).utf8), Self.formular, token))
        return r.data
    }
    private struct Orice: Decodable {}
    /// Marchează încasarea. Se uită întâi dacă nu e deja acolo. `stiute`: câte la fel, din aceeași zi, avea factura când omul a cerut-o, ca a doua rată egală să nu pară o repetare.
    func incaseaza(token: String, cif: String, _ i: IncasareOblio, stiute: Int = 0) async throws {
        let f: RaspunsOblio<[FacturaOblio]> = try await cere(get("docs/invoice/list", [("cif", cif), ("seriesName", i.serie), ("number", i.numar), ("draft", "0"), ("canceled", "0"), ("withCollects", "1")], token))
        func pune() async throws { let _: Orice = try await cere(trimitere("PUT", "docs/invoice/collect", Data(FormularOblio.codifica(i.campuri(cif: cif)).utf8), Self.formular, token)) }
        switch i.verifica(f.data) {
        case .dejaMarcata:
            guard let x = f.data.first(where: { $0.serie == i.serie && $0.numar == i.numar && $0.laFel(i.data, i.suma) > 0 }), x.laFel(i.data, i.suma) <= stiute else { return }
            guard x.incape(i.suma) else { throw EroareOblio.refuz("Factura \(i.serie) \(i.numar) are deja altă încasare în Oblio.") }
            try await pune()
        case .platita: throw EroareOblio.refuz("Factura \(i.serie) \(i.numar) are deja altă încasare în Oblio.")
        case .lipsa: throw EroareOblio.refuz("Nu mai găsesc factura \(i.serie) \(i.numar) în Oblio.")
        case .sePoate: try await pune()
        }
    }

    private static let formular = "application/x-www-form-urlencoded"
    private func trimitere(_ metoda: String, _ cale: String, _ corp: Data, _ tip: String, _ token: String) -> URLRequest {
        var r = get(cale, [], token)
        r.httpMethod = metoda; r.httpBody = corp; r.setValue(tip, forHTTPHeaderField: "Content-Type")
        return r
    }
    private func get(_ cale: String, _ q: [(String, String)], _ token: String) -> URLRequest {
        var r = URLRequest(url: URL(string: "https://www.oblio.eu/api/\(cale)" + (q.isEmpty ? "" : "?" + FormularOblio.codifica(q)))!)
        r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        return r
    }
    private func cere<T: Decodable>(_ r: URLRequest, autentificare: Bool = false) async throws -> T {
        let (d, cod) = try await trimite(r)
        switch cod {
        case 200: break
        case 401, 403: throw EroareOblio.autentificare
        case 400 where autentificare: throw EroareOblio.autentificare
        case 429: throw EroareOblio.preaMulte
        // La emitere și încasare, Oblio spune ce nu e bine: seria, clientul, factura deja încasată.
        case 400..<500 where r.httpMethod != "GET": throw EroareOblio.refuz((try? JSONDecoder().decode(MotivOblio.self, from: d))?.text.map { "Oblio a refuzat: \($0)" } ?? "Oblio a refuzat cererea. Verifică datele.")
        default: throw EroareOblio.server(cod)
        }
        do { return try JSONDecoder().decode(T.self, from: d) } catch { throw EroareOblio.raspuns }
    }
}

/// O redirecționare ar putea trimite cheia la altă adresă, așa că nu urmăm niciuna.
final class FaraRedirectionari: NSObject, URLSessionTaskDelegate {
    func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest) async -> URLRequest? { nil }
}

#if DEBUG
/// Ține minte ce se emite și ce se încasează, ca Oblio.
private actor OblioDemo {
    static let unul = OblioDemo()
    var incasat = false, emise: [String] = []
    func incaseaza() { incasat = true }
    func emite(_ d: Data) -> Bool {
        guard let x = try? JSONSerialization.jsonObject(with: d) as? [String: Any], let c = x["client"] as? [String: Any], let p = (x["products"] as? [[String: Any]])?.first else { return false }
        emise.append(#"{"id":"90","draft":"0","canceled":"0","seriesName":"MD","number":"0055","currency":"RON","issueDate":"\#(x["issueDate"] ?? "")","dueDate":"\#(x["dueDate"] ?? "")","total":"\#(p["price"] ?? 0)","client":{"name":"\#(c["name"] ?? "")"},"collects":[]}"#)
        return p["name"] as? String == "pica"
    }
}
extension ClientOblio {
    /// Răspunsuri fictive, în formatul din documentația Oblio.
    static let demo = ClientOblio { r in
        if ProcessInfo.processInfo.arguments.contains("-fara-internet") { throw URLError(.notConnectedToInternet) }
        let u = r.url!.absoluteString
        func f(_ id: Int, _ client: String, _ c: String) -> String {
            #"{"id":"\#(id)","draft":"0","canceled":"0","seriesName":"MD","number":"00\#(id)","currency":"RON","issueDate":"2026-12-\#(id == 53 ? "18" : "10")","dueDate":"2026-12-\#(id == 53 ? "20" : "27")","total":"\#([51: "2450.5", 52: "800", 48: "6500"][id] ?? "3000")","link":"https://www.oblio.eu/f/\#(id)","einvoiceStatus":{"text":"","sent":\#(id == 53 || id != 48 && ProcessInfo.processInfo.arguments.contains("-oblio-netrimise") ? "false" : "true"),"code":0},"client":{"name":"\#(client)"},"collects":[\#(c)]}"#
        }
        func c(_ d: String, _ v: String, _ t: String) -> String { #"{"issueDate":"\#(d)","type":"\#(t)","number":"1","value":\#(v)}"# }
        let j: String
        if u.hasSuffix("/authorize/token") {
            guard String(decoding: r.httpBody ?? Data(), as: UTF8.self).contains("client_secret=cheie") else { return (Data("{}".utf8), 401) }
            j = #"{"access_token":"demo","expires_in":"3600"}"#
        } else if u.hasSuffix("/companies") {
            j = #"{"status":200,"data":[{"cif":"12345674","company":"Ana Marin PFA"}]}"#
        } else if u.contains("/nomenclature/series") {
            j = #"{"data":[{"type":"Factura","name":"MD","next":"0055","default":true}]}"#
        } else if u.contains("/nomenclature/products") {
            j = #"{"data":[{"name":"Montare mobilă","code":"M1","measuringUnit":"ora","price":"119.00","currency":"RON"}]}"#
        } else if u.contains("/nomenclature/clients") {
            j = #"{"data":[{"cif":"RO12345674","name":"Studio Nord SRL","city":"Cluj-Napoca"}]}"#
        } else if u.hasSuffix("/docs/invoice") {
            // Oblio emite, dar răspunsul se pierde.
            if await OblioDemo.unul.emite(r.httpBody ?? Data()) { throw URLError(.timedOut) }
            j = #"{"data":{"seriesName":"MD","number":"0055"}}"#
        } else if u.hasSuffix("/einvoice") {
            j = #"{"data":{"text":"ok","sent":true,"code":0}}"#
        } else if u.hasSuffix("/collect") {
            await OblioDemo.unul.incaseaza(); j = #"{"data":{}}"#
        } else {
            let platita = await OblioDemo.unul.incasat, emise = await OblioDemo.unul.emise
            let numar = URLComponents(string: u)?.queryItems?.first { $0.name == "number" }?.value
            let toate = [
                f(51, "Librăria Cedru SRL", c("2026-12-18", "2450.5", "Ordin de plata")), f(52, "Pensiunea Mălin", c("2026-12-20", "800", "Chitanta")),
                f(48, "Studio Nord SRL", c("2026-12-22", "6500", "Ordin de plata")), f(53, "Atelier Brad SRL", platita ? c("2026-12-23", "3000", "Ordin de plata") : ""),
            ] + emise
            j = #"{"status":200,"data":["# + toate.filter { x in numar.map { x.contains("\"number\":\"\($0)\"") } ?? true }.joined(separator: ",") + "]}"
        }
        return (Data(j.utf8), 200)
    }
}
#endif
