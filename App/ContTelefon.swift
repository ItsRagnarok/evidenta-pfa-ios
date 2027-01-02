import SwiftUI
import SafariServices
import CryptoKit
import Security
import EvidentaCore

extension Data { var amprenta: String { SHA256.hash(data: self).map { String(format: "%02x", $0) }.joined() } }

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
        ), sha: { $0.amprenta })
    }
    private static func retea(_ server: String) -> Cont.Trimite {
        let c = URLSessionConfiguration.ephemeral   // fără cache, fără cookie-uri pe disc
        c.urlCache = nil; c.httpCookieStorage = nil; c.timeoutIntervalForRequest = 60
        let s = URLSession(configuration: c, delegate: FaraRedirectionari(), delegateQueue: nil)
        return { metoda, cale, corp, tip, token, cont in
            guard let u = URL(string: server + cale) else { throw URLError(.badURL) }
            var r = URLRequest(url: u)
            r.httpMethod = metoda; r.httpBody = corp
            if corp != nil { r.setValue(tip, forHTTPHeaderField: "Content-Type") }
            if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
            if let cont { r.setValue(cont, forHTTPHeaderField: "X-Cont") }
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

/// Pornirile din teste, de exemplu „-server adresă”.
enum Probe {
    static func argument(_ n: String) -> String? {
        #if DEBUG
        let a = ProcessInfo.processInfo.arguments; return a.firstIndex(of: n).flatMap { $0 + 1 < a.count ? a[$0 + 1] : nil }
        #else
        return nil
        #endif
    }
}

/// Paginile web se deschid într-o fereastră peste aplicație, nu în Safari.
@MainActor enum Fereastra {
    static func deschide(_ u: URL) {
        guard ["http", "https"].contains(u.scheme?.lowercased() ?? ""), var v = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first?.rootViewController else { UIApplication.shared.open(u); return }
        while let p = v.presentedViewController, !p.isBeingDismissed { v = p }
        let s = SFSafariViewController(url: u); s.dismissButtonStyle = .close
        v.present(s, animated: true)
    }
}
