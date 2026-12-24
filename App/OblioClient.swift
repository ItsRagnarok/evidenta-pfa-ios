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
    var errorDescription: String? {
        switch self {
        case .autentificare: "Oblio nu a acceptat emailul sau cheia. Cheia se schimbă când îți resetezi parola Oblio."
        case .preaMulte: "Prea multe cereri către Oblio. Încearcă din nou peste un minut."
        case .server(let c): "Oblio nu a putut răspunde acum (cod \(c)). Încearcă mai târziu."
        case .raspuns: "Oblio a trimis un răspuns pe care aplicația nu îl înțelege. Nu s-a importat nimic."
        case .faraFirme: "Contul Oblio nu are nicio firmă."
        case .seif(let c): "Telefonul nu a putut accesa datele salvate în siguranță (cod \(c))."
        }
    }
}

/// Vorbește direct cu Oblio, fără alt server. Folosește doar trei adrese: autentificare, lista firmelor și lista facturilor.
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
        default: throw EroareOblio.server(cod)
        }
        do { return try JSONDecoder().decode(T.self, from: d) } catch { throw EroareOblio.raspuns }
    }
}

/// O redirecționare ar putea trimite cheia la altă adresă, așa că nu urmăm niciuna.
private final class FaraRedirectionari: NSObject, URLSessionTaskDelegate {
    func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest) async -> URLRequest? { nil }
}

#if DEBUG
extension ClientOblio {
    /// Răspunsuri fictive, în formatul din documentația Oblio.
    static let demo = ClientOblio { r in
        let u = r.url!.absoluteString
        func f(_ id: Int, _ client: String, _ c: String) -> String {
            #"{"id":"\#(id)","draft":"0","canceled":"0","seriesName":"MD","number":"00\#(id)","currency":"RON","issueDate":"2026-12-\#(id == 53 ? "18" : "10")","einvoiceStatus":{"text":"","sent":\#(id == 53 ? "false" : "true"),"code":0},"client":{"name":"\#(client)"},"collects":[\#(c)]}"#
        }
        func c(_ d: String, _ v: String, _ t: String) -> String { #"{"issueDate":"\#(d)","type":"\#(t)","number":"1","value":\#(v)}"# }
        let j: String
        if u.hasSuffix("/authorize/token") {
            guard String(decoding: r.httpBody ?? Data(), as: UTF8.self).contains("client_secret=cheie") else { return (Data("{}".utf8), 401) }
            j = #"{"access_token":"demo","expires_in":"3600"}"#
        } else if u.hasSuffix("/companies") {
            j = #"{"status":200,"data":[{"cif":"12345674","company":"Ana Marin PFA"}]}"#
        } else {
            j = #"{"status":200,"data":["# + [
                f(51, "Librăria Cedru SRL", c("2026-12-18", "2450.5", "Ordin de plata")), f(52, "Pensiunea Mălin", c("2026-12-20", "800", "Chitanta")),
                f(48, "Studio Nord SRL", c("2026-12-22", "6500", "Ordin de plata")), f(53, "Atelier Brad SRL", ""),
            ].joined(separator: ",") + "]}"
        }
        return (Data(j.utf8), 200)
    }
}
#endif
