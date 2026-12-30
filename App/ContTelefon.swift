import SwiftUI
import AuthenticationServices
import CryptoKit
import Security
import EvidentaCore

/// Leagă contul de telefon: internetul, Keychain și fișierele.
@MainActor enum ContTelefon {
    static let server = Bundle.main.object(forInfoDictionaryKey: "ServerCont") as? String ?? ""
    static let clientGoogle = Bundle.main.object(forInfoDictionaryKey: "ClientGoogle") as? String ?? ""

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

/// Intrarea cu Google prin fereastra sigură a sistemului. Aplicația nu vede parola; primește doar un bilet cu adresa de email.
@MainActor enum IntrareGoogle {
    /// nil dacă omul a închis fereastra.
    static func cere(_ sesiune: WebAuthenticationSession) async throws -> (email: String, bilet: String)? {
        #if DEBUG
        // În teste, serverul de probă dă biletul în locul Google.
        if let e = argument("-bilet-proba"), let s = argument("-server"), let u = URL(string: "\(s)/test/bilet?email=\(e)") {
            return (e, String(decoding: try await URLSession.shared.data(from: u).0, as: UTF8.self))
        }
        #endif
        let client = ContTelefon.clientGoogle
        let schema = client.split(separator: ".").reversed().joined(separator: ".")
        let intoarcere = "\(schema):/oauth2redirect", secret = aleator(), stare = aleator(), unic = aleator()
        var c = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")!
        c.queryItems = [("client_id", client), ("redirect_uri", intoarcere), ("response_type", "code"), ("scope", "openid email"), ("state", stare), ("nonce", unic),
                        ("code_challenge", b64(Data(SHA256.hash(data: Data(secret.utf8))))), ("code_challenge_method", "S256"), ("prompt", "select_account"), ("hl", "ro")].map { URLQueryItem(name: $0.0, value: $0.1) }
        let raspuns: URL
        do { raspuns = try await sesiune.authenticate(using: c.url!, callback: .customScheme(schema), additionalHeaderFields: [:]) }
        catch let e as ASWebAuthenticationSessionError where e.code == .canceledLogin { return nil }
        let q = URLComponents(url: raspuns, resolvingAgainstBaseURL: false)?.queryItems ?? []
        func v(_ n: String) -> String? { q.first { $0.name == n }?.value }
        let refuz = EroareCont("Google nu a confirmat contul. Încearcă din nou.")
        if v("error") == "access_denied" { return nil }
        guard v("state") == stare, let cod = v("code") else { throw refuz }

        var r = URLRequest(url: URL(string: "https://oauth2.googleapis.com/token")!)
        r.httpMethod = "POST"; r.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        r.httpBody = Data(FormularOblio.codifica([("client_id", client), ("code", cod), ("code_verifier", secret), ("grant_type", "authorization_code"), ("redirect_uri", intoarcere)]).utf8)
        let (d, h) = try await URLSession.shared.data(for: r)
        struct Raspuns: Decodable { let id_token: String }
        struct Bilet: Decodable { let email: String, nonce: String }
        guard (h as? HTTPURLResponse)?.statusCode == 200, let b = try? JSONDecoder().decode(Raspuns.self, from: d).id_token,
              let mijloc = b.split(separator: ".").dropFirst().first, let date = dinB64(String(mijloc)), let x = try? JSONDecoder().decode(Bilet.self, from: date), x.nonce == unic else { throw refuz }
        return (x.email, b)
    }
    private static func aleator() -> String { b64(Data((0..<32).map { _ in UInt8.random(in: .min ... .max) })) }
    private static func b64(_ d: Data) -> String { d.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "") }
    private static func dinB64(_ s: String) -> Data? {
        let t = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        return Data(base64Encoded: t + String(repeating: "=", count: (4 - t.count % 4) % 4))
    }
    #if DEBUG
    static func argument(_ n: String) -> String? { let a = ProcessInfo.processInfo.arguments; return a.firstIndex(of: n).flatMap { $0 + 1 < a.count ? a[$0 + 1] : nil } }
    #endif
}
