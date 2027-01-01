/// Răspunsurile Oblio folosite la import. API-ul amestecă numere și texte pentru aceleași câmpuri.
public struct RaspunsOblio<T: Decodable & Sendable>: Decodable, Sendable { public let data: T }

public struct FirmaOblio: Codable, Equatable, Hashable, Sendable {
    public let cif: String, company: String
    public init(cif: String, company: String) { self.cif = cif; self.company = company }
}

public struct FacturaOblio: Decodable, Sendable {
    public struct Incasare: Decodable, Sendable {
        let data: Zi?, tip: String, numar: String, valoare: Bani?
        enum CodingKeys: String, CodingKey { case issueDate, type, number, value }
        public init(from d: any Decoder) throws {
            let c = try d.container(keyedBy: CodingKeys.self)
            data = Zi(iso: c.text(.issueDate)); tip = c.text(.type); numar = c.text(.number); valoare = c.bani(.value)
        }
    }
    public let id: String, serie: String, numar: String, client: String
    let moneda: String
    let activa: Bool
    let emisa: Zi?
    /// Trimisă în SPV din Oblio; `nil` dacă Oblio nu e legat la SPV, deci nu știm.
    public let inSPV: Bool?
    /// `nil` când Oblio nu a trimis deloc lista de încasări.
    let incasari: [Incasare]?
    let scadenta: Zi?, total: Bani?
    public let link: String?
    /// Pentru capul facturii, în aplicație.
    public var sumaTotala: Bani { total ?? .zero }
    /// Cele din care se face lista de neîncasate: de anul acesta și din ultimii doi ani.
    public static func recente(_ l: [FacturaOblio], azi: Zi) -> [FacturaOblio] { l.filter { ($0.emisa?.an ?? azi.an) >= azi.an - 2 } }
    public var valuta: String { Self.lei.contains(moneda) ? "lei" : moneda }
    static let lei: Set<String> = ["RON", "LEI", ""]
    /// Deschidem doar adrese de la Oblio.
    static func linkBun(_ s: String) -> String? { s.hasPrefix("https://www.oblio.eu/") && !s.contains { $0.isWhitespace || $0 == "\"" || $0 == "<" } ? s : nil }
    /// Cât a rămas de plată; `nil` dacă Oblio nu a trimis suma sau încasările.
    var rest: Bani? { guard let total, let incasari else { return nil }; return total - incasari.compactMap(\.valoare).reduce(.zero, +) }
    func areIncasare(_ d: Zi, _ s: Bani) -> Bool { (incasari ?? []).contains { $0.data == d && $0.valoare == s } }
    /// Câte încasări egale are factura în ziua dată.
    public func laFel(_ d: Zi, _ s: Bani) -> Int { (incasari ?? []).filter { $0.data == d && $0.valoare == s }.count }
    /// Mai încape suma aceasta pe ea?
    public func incape(_ s: Bani) -> Bool { rest.map { $0 >= s } ?? false }
    public var document: String { [serie, numar].filter { !$0.isEmpty }.joined(separator: " ") }

    enum CodingKeys: String, CodingKey { case id, seriesName, number, currency, canceled, draft, client, collects, issueDate, type, einvoiceStatus, dueDate, total, link }
    enum ClientKeys: String, CodingKey { case name }
    enum StareKeys: String, CodingKey { case sent, code, text }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        id = c.text(.id); serie = c.text(.seriesName); numar = c.text(.number)
        guard !id.isEmpty else { throw DecodingError.dataCorruptedError(forKey: .id, in: c, debugDescription: "factură fără id") }
        moneda = c.text(.currency).uppercased()
        activa = !["1", "true"].contains(c.text(.canceled)) && !["1", "true"].contains(c.text(.draft))
        emisa = Zi(iso: c.text(.issueDate)); scadenta = Zi(iso: c.text(.dueDate)); total = c.bani(.total); link = Self.linkBun(c.text(.link))
        if let s = try? c.nestedContainer(keyedBy: StareKeys.self, forKey: .einvoiceStatus), !s.text(.code).isEmpty {
            if s.text(.code) == "-1" { inSPV = s.text(.text).isEmpty || s.text(.text).lowercased().contains("neconfigurat") ? nil : false } else { inSPV = ["1", "true"].contains(s.text(.sent)) }
        } else { inSPV = nil }
        client = (try? c.nestedContainer(keyedBy: ClientKeys.self, forKey: .client).text(.name)) ?? ""
        // PHP trimite o listă cu goluri ca obiect cu chei numerice.
        if let l = try? c.decode([Incasare].self, forKey: .collects) { incasari = l }
        else if let m = try? c.decode([String: Incasare].self, forKey: .collects) { incasari = m.sorted { (Int($0.key) ?? 0, $0.key) < (Int($1.key) ?? 0, $1.key) }.map(\.value) }
        else if c.contains(.collects), (try? c.decodeNil(forKey: .collects)) != true {
            throw DecodingError.dataCorruptedError(forKey: .collects, in: c, debugDescription: "încasări necitibile")
        } else { incasari = nil }
    }
}

extension KeyedDecodingContainer {
    func text(_ k: Key) -> String {
        if let s = try? decode(String.self, forKey: k) { return s }
        if let i = try? decode(Int.self, forKey: k) { return String(i) }
        if let b = try? decode(Bool.self, forKey: k) { return b ? "1" : "0" }
        return ""
    }
    func bani(_ k: Key) -> Bani? {
        guard let v = (try? decode(Double.self, forKey: k)) ?? Double(text(k)), v.isFinite, abs(v) < 1e12 else { return nil }
        return Bani(Int64((v * 100).rounded()))
    }
}

/// O factură emisă care nu a ajuns încă în RO e-Factura.
public struct FacturaNetrimisa: Identifiable, Equatable, Sendable {
    public let id: String, document: String, client: String, emisa: Zi, termen: Zi
    /// Facturile din ultimele 60 de zile; cele mai vechi au altă problemă decât termenul.
    public static func gaseste(_ facturi: [FacturaOblio], azi: Zi) -> [FacturaNetrimisa] {
        facturi.compactMap { f in
            guard f.activa, f.inSPV == false, let z = f.emisa, z <= azi, azi.numar - z.numar <= 60 else { return nil }
            return FacturaNetrimisa(id: f.id, document: [f.serie, f.numar].filter { !$0.isEmpty }.joined(separator: " "), client: f.client, emisa: z, termen: Termene.eFactura(emisa: z))
        }.sorted { ($0.termen, $0.id) < ($1.termen, $1.id) }
    }
}

/// O încasare din Oblio, pregătită pentru registru. Utilizatorul alege ce se importă.
public struct PropunereImport: Identifiable, Equatable, Sendable {
    public enum Stare: Equatable, Sendable {
        case noua, posibilDublu, stornata          // se pot alege
        case importata, lunaInchisa, valuta(String), negativa   // nu se pot alege
    }
    public let id: String          // cheia salvată în registru, ca să nu importăm de două ori
    public let data: Zi, document: String, client: String, suma: Bani, mod: Mod, tip: String
    public let stare: Stare
    public var sePoateAlege: Bool { [.noua, .posibilDublu, .stornata].contains(stare) }
}

public struct ImportOblio: Equatable, Sendable {
    public var propuneri: [PropunereImport] = []
    /// Facturi fără nicio încasare: nu intră la venit până nu sunt plătite.
    public var neincasate = 0
    /// Încasări fără dată sau sumă corectă.
    public var necitite = 0
    /// Oblio nu a trimis lista de încasări pentru nicio factură.
    public var faraDetalii = false

    public init(_ facturi: [FacturaOblio], registru: Registru, an: Int, azi: Zi) { self.init(facturi, registru: registru, ani: an...an, azi: azi) }
    /// Anii pe care îi poate alege omul la import: cel de acum și doi înapoi.
    public static func ani(_ azi: Zi) -> ClosedRange<Int> { azi.an - 2...azi.an }
    /// Ce se anunță singur pe Acasă. Până la termenul Declarației unice, anul dinainte e încă în lucru.
    public static func aniDeAnuntat(_ azi: Zi) -> ClosedRange<Int> { (azi <= Zi(azi.an, 5, 25) ? azi.an - 1 : azi.an)...azi.an }
    public init(_ facturi: [FacturaOblio], registru: Registru, ani: ClosedRange<Int>, azi: Zi) {
        let active = facturi.filter(\.activa)
        faraDetalii = !active.isEmpty && active.allSatisfy { $0.incasari == nil }
        var vazute = Set<String>(), potrivite: [String: Int] = [:]
        for f in active where vazute.insert(f.id).inserted {
            guard let incasari = f.incasari, !incasari.isEmpty else { neincasate += 1; continue }
            var aparitii: [String: Int] = [:]
            let chei = incasari.map { i in
                let baza = "oblio:\(f.id):\(i.data?.iso ?? ""):\(i.tip):\(i.numar):\(i.valoare?.valoare ?? 0)"
                aparitii[baza, default: 0] += 1
                return aparitii[baza]! == 1 ? baza : "\(baza)#\(aparitii[baza]!)"
            }
            for (i, cheie) in zip(incasari, chei) {
                guard let data = i.data, let suma = i.valoare, suma != .zero else { necitite += 1; continue }
                guard ani.contains(data.an), data <= azi else { continue }
                let document = [f.serie, f.numar].filter { !$0.isEmpty }.joined(separator: " ")
                // Două rate egale în aceeași zi cer două încasări în registru, nu una.
                let la = "\(document)|\(data.iso)|\(suma.valoare)", stare = Self.stare(cheie, chei: chei, factura: f, document: document, data: data, suma: suma, registru: registru, potrivite: potrivite[la] ?? 0)
                if stare == .importata, !registru.operatiuni.contains(where: { $0.sursa == cheie }) { potrivite[la, default: 0] += 1 }
                propuneri.append(PropunereImport(
                    id: cheie, data: data, document: document.isEmpty ? "Oblio \(f.id)" : document,
                    client: f.client.isEmpty ? "Client" : f.client, suma: suma, mod: Self.mod(i.tip), tip: i.tip,
                    stare: stare))
            }
        }
        propuneri.sort { ($0.data, $0.id) < ($1.data, $1.id) }
    }

    static func mod(_ tip: String) -> Mod {
        ["chitanta", "chitanță", "bon fiscal", "alta incasare numerar"].contains(tip.lowercased()) ? .numerar : .banca
    }

    private static func stare(_ cheie: String, chei: [String], factura f: FacturaOblio, document: String, data: Zi, suma: Bani,
                              registru: Registru, potrivite: Int) -> PropunereImport.Stare {
        let aceeasi = registru.operatiuni.filter { $0.sursa == cheie && $0.storneaza == nil }
        if aceeasi.contains(where: { !registru.esteStornata($0.id) }) { return .importata }
        // Trecută din extras sau de mână cu numărul facturii, apoi marcată în Oblio: e aceeași încasare.
        if !document.isEmpty, registru.operatiuni.count(where: { $0.fel.esteIncasare && $0.storneaza == nil && !registru.esteStornata($0.id) && $0.sursa?.hasPrefix("oblio:") != true && $0.suma == suma && $0.data == data && $0.document == document }) > potrivite { return .importata }
        if !FacturaOblio.lei.contains(f.moneda) { return .valuta(f.moneda) }
        if suma < .zero { return .negativa }
        if registru.esteInchisa(an: data.an, luna: data.luna) { return .lunaInchisa }
        if !aceeasi.isEmpty { return .stornata }
        let seamana = registru.operatiuni.contains { o in
            guard o.fel.esteIncasare, o.storneaza == nil, o.suma == suma, !registru.esteStornata(o.id) else { return false }
            // Scrisă de mână sau luată din extras: același document sau o dată apropiată.
            guard let s = o.sursa, s.hasPrefix("oblio:") else { return o.document == document || abs(o.data.numar - data.numar) <= (o.sursa == nil ? 3 : 5) }
            // Importată mai demult și modificată apoi în Oblio: cheia veche nu mai există în factură.
            return s.hasPrefix("oblio:\(f.id):") && !chei.contains(s)
        }
        return seamana ? .posibilDublu : .noua
    }
}

public enum FormularOblio {
    /// application/x-www-form-urlencoded, fără să lase caractere speciale din cheie necodate.
    public static func codifica(_ campuri: [(String, String)]) -> String {
        campuri.map { "\(procente($0.0))=\(procente($0.1))" }.joined(separator: "&")
    }
    private static func procente(_ s: String) -> String {
        let hex = Array("0123456789ABCDEF")
        return s.utf8.reduce(into: "") { r, b in
            switch b {
            case 0x30...0x39, 0x41...0x5A, 0x61...0x7A, 0x2D, 0x2E, 0x5F, 0x7E: r.append(Character(UnicodeScalar(b)))
            default: r += "%\(hex[Int(b >> 4)])\(hex[Int(b & 15)])"
            }
        }
    }
}
