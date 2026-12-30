import SwiftUI
import CryptoKit
import Security
import EvidentaCore

/// Leagă contul de telefon: internetul, Keychain și fișierele.
@MainActor enum ContTelefon {
    static let server = Bundle.main.object(forInfoDictionaryKey: "ServerCont") as? String ?? ""

    /// nil la server = doar pe telefon, fără cont.
    static func creeaza(server: String?, dosar: URL, seif: String = "cont") -> Cont {
        guard let server else { return .oprit }
        let meta = dosar.appending(path: "cont.json"), proprietar = dosar.appending(path: "proprietar")
        func scrie(_ d: Data?, _ u: URL) throws {
            guard let d else { if FileManager.default.fileExists(atPath: u.path) { try FileManager.default.removeItem(at: u) }; return }
            try FileManager.default.createDirectory(at: dosar, withIntermediateDirectories: true)
            try d.write(to: u, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
        return Cont(trimite: retea(server), pastrare: PastrareCont(
            token: { try Seif.citeste(seif) }, puneToken: { if let t = $0 { try Seif.salveaza(t, seif) } else { try Seif.sterge(seif) } },
            meta: { try? Data(contentsOf: meta) }, puneMeta: { try scrie($0, meta) },
            proprietar: { (try? Data(contentsOf: proprietar)).map { String(decoding: $0, as: UTF8.self) } }, puneProprietar: { try scrie($0.map { Data($0.utf8) }, proprietar) }
        ), sha: { SHA256.hash(data: $0).map { String(format: "%02x", $0) }.joined() })
    }
    private static func retea(_ server: String) -> Cont.Trimite {
        let c = URLSessionConfiguration.ephemeral   // fără cache, fără cookie-uri pe disc
        c.urlCache = nil; c.httpCookieStorage = nil; c.timeoutIntervalForRequest = 60
        let s = URLSession(configuration: c, delegate: FaraRedirectionari(), delegateQueue: nil)
        return { metoda, cale, corp, tip, token in
            guard let u = URL(string: server + cale) else { throw URLError(.badURL) }
            var r = URLRequest(url: u)
            r.httpMethod = metoda; r.httpBody = corp
            if corp != nil { r.setValue(tip, forHTTPHeaderField: "Content-Type") }
            if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
            let (d, h) = try await s.data(for: r)
            return ((h as? HTTPURLResponse)?.statusCode ?? 0, d)
        }
    }

    /// Cheia contului, în Keychain: doar pe acest telefon, nu și în copii sau iCloud.
    private enum Seif {
        private static func baza(_ s: String) -> [CFString: Any] { [kSecClass: kSecClassGenericPassword, kSecAttrService: s, kSecAttrAccount: "token"] }
        private static func eroare(_ s: OSStatus) -> EroareCont { EroareCont("Telefonul nu a putut accesa datele salvate în siguranță (cod \(s)).") }
        static func citeste(_ n: String) throws -> String? {
            var r: CFTypeRef?
            let s = SecItemCopyMatching(baza(n).merging([kSecReturnData: true]) { $1 } as CFDictionary, &r)
            if s == errSecItemNotFound { return nil }
            guard s == errSecSuccess, let d = r as? Data else { throw eroare(s) }
            return String(decoding: d, as: UTF8.self)
        }
        static func salveaza(_ t: String, _ n: String) throws {
            try sterge(n)
            let s = SecItemAdd(baza(n).merging([kSecValueData: Data(t.utf8), kSecAttrAccessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]) { $1 } as CFDictionary, nil)
            guard s == errSecSuccess else { throw eroare(s) }
        }
        static func sterge(_ n: String) throws {
            let s = SecItemDelete(baza(n) as CFDictionary)
            guard s == errSecSuccess || s == errSecItemNotFound else { throw eroare(s) }
        }
    }
}

/// Intrarea prin pagina ȚinCont din browser, unde merge contul Google. Aplicația nu vede nici parola, nici biletul Google:
/// primește un cod bun 5 minute, o singură dată și doar pentru secretul ținut aici.
@MainActor enum IntrareBrowser {
    private static let cheie = "intrare-secret"
    static func adresa() -> URL {
        let secret = Data((0..<32).map { _ in UInt8.random(in: .min ... .max) }).base64EncodedString()
        // Rămâne și dacă iOS închide aplicația cât ești în browser.
        UserDefaults.standard.set(secret, forKey: cheie)
        return URL(string: "https://tincont.electrofield.ro/app/#/telefon/\(amprenta(secret))")!
    }
    private static func amprenta(_ s: String) -> String { SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined() }
    /// Codul și secretul lui, dacă adresa vine de la pagina de intrare.
    static func cod(din u: URL) -> (cod: String, secret: String)? {
        guard u.scheme == "tincont", u.host() == "intra", let c = URLComponents(url: u, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "cod" })?.value,
              let s = UserDefaults.standard.string(forKey: cheie) else { return nil }
        return (c, s)
    }
    static func terminata() { UserDefaults.standard.removeObject(forKey: cheie) }
    #if DEBUG
    /// În teste, serverul de probă ține locul paginii din browser.
    static func deProba() async throws -> URL? {
        guard let e = argument("-bilet-proba"), let s = argument("-server") else { return nil }
        let provocare = adresa().absoluteString.split(separator: "/").last.map(String.init) ?? ""
        func cere(_ cale: String, _ corp: [String: String], _ token: String?) async throws -> [String: Any] {
            var r = URLRequest(url: URL(string: s + "/api" + cale)!)
            r.httpMethod = "POST"; r.httpBody = try JSONEncoder().encode(corp)
            if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
            return try JSONSerialization.jsonObject(with: try await URLSession.shared.data(for: r).0) as? [String: Any] ?? [:]
        }
        let bilet = String(decoding: try await URLSession.shared.data(from: URL(string: "\(s)/test/bilet?email=\(e)")!).0, as: UTF8.self)
        let token = try await cere("/google", ["bilet": bilet], nil)["token"] as? String
        let cod = try await cere("/telefon", ["provocare": provocare], token)["cod"] as? String ?? ""
        return URL(string: "tincont://intra?cod=\(cod)")
    }
    static func argument(_ n: String) -> String? { let a = ProcessInfo.processInfo.arguments; return a.firstIndex(of: n).flatMap { $0 + 1 < a.count ? a[$0 + 1] : nil } }
    #endif
}
