/// O factură din Oblio care nu e plătită toată.
public struct FacturaDeIncasat: Identifiable, Equatable, Hashable, Sendable {
    public let id: String, serie: String, numar: String, client: String
    public let emisa: Zi?, scadenta: Zi?
    public let total: Bani, rest: Bani, moneda: String
    public let inSPV: Bool?, link: String?
    /// Plata trecută deja în registru, dar nemarcată în Oblio.
    public let dinRegistru: PlataTrecuta?
    public struct PlataTrecuta: Equatable, Hashable, Sendable { public let data: Zi, suma: Bani, mod: Mod }

    public var document: String { [serie, numar].filter { !$0.isEmpty }.joined(separator: " ") }
    public var inLei: Bool { FacturaOblio.lei.contains(moneda) }
    /// Cât mai e de primit, fără ce a intrat deja în registru.
    public var deLuat: Bani { max(.zero, rest - (dinRegistru?.suma ?? .zero)) }
    /// Zile trecute de la scadență; 0 dacă mai are timp sau nu are scadență.
    public func intarziere(_ azi: Zi) -> Int { scadenta.map { max(0, azi.numar - $0.numar) } ?? 0 }

    /// Mesaj politicos pentru clientul care nu a plătit încă.
    public func mesaj(nume: String) -> String {
        let suma = "\(rest.text) \(inLei ? "lei" : moneda)"
        var l = ["Bună ziua,", "", "Vă reamintesc de factura \(document)" + (emisa.map { " din \($0.lung)" } ?? "") + ", cu \(rest == total ? "suma" : "un rest") de plată de \(suma)" + (scadenta.map { ", scadentă pe \($0.lung)" } ?? "") + "."]
        if let link { l.append("O găsiți aici: \(link)") }
        return (l + ["", "Dacă ați plătit-o deja, vă rog să ignorați mesajul.", "", "Mulțumesc,", nume]).joined(separator: "\n")
    }

    public static func gaseste(_ facturi: [FacturaOblio], registru: Registru) -> [FacturaDeIncasat] {
        var vazute = Set<String>()
        let active = facturi.filter { $0.activa && $0.total != nil && $0.incasari != nil && vazute.insert($0.id).inserted }
        let ordine: (FacturaOblio, FacturaOblio) -> Bool = { ($0.emisa?.numar ?? 0, $0.id) < ($1.emisa?.numar ?? 0, $1.id) }
        var neplatite = active.filter { $0.rest! > .zero && $0.total! > .zero }.sorted(by: ordine)
        // O factură stornată total rămâne neîncasată în Oblio; storno-ul ei are aceeași sumă, cu minus.
        for s in active.filter({ $0.total! < .zero }).sorted(by: ordine) {
            if let i = neplatite.lastIndex(where: { $0.client == s.client && $0.moneda == s.moneda && $0.total! == -s.total! && ($0.emisa?.numar ?? 0) <= (s.emisa?.numar ?? .max) }) { neplatite.remove(at: i) }
        }
        let platite = registru.operatiuni.filter { $0.fel.esteIncasare && $0.storneaza == nil && !registru.esteStornata($0.id) && $0.sursa?.hasPrefix("oblio:") != true }
        return neplatite.map { f in
            // Două rate egale în aceeași zi sunt două: cât factura are mai puține decât registrul, una e nemarcată.
            let o = !FacturaOblio.lei.contains(f.moneda) ? nil : platite.first { $0.document == f.document && $0.suma <= f.rest! && f.laFel($0.data, $0.suma) < registru.incasariLaFel(f.document, $0.data, $0.suma) }
            return FacturaDeIncasat(id: f.id, serie: f.serie, numar: f.numar, client: f.client, emisa: f.emisa, scadenta: f.scadenta, total: f.total!, rest: f.rest!, moneda: f.moneda.isEmpty ? "RON" : f.moneda,
                                    inSPV: f.inSPV, link: f.link, dinRegistru: o.map { .init(data: $0.data, suma: $0.suma, mod: $0.mod) })
        }.sorted { (($0.scadenta ?? $0.emisa)?.numar ?? 0, $0.id) < (($1.scadenta ?? $1.emisa)?.numar ?? 0, $1.id) }
    }
    /// Cât mai e de primit, în lei. Ce a intrat deja în registru nu se mai așteaptă.
    public static func totalLei(_ l: [FacturaDeIncasat]) -> Bani { l.filter(\.inLei).reduce(.zero) { $0 + $1.deLuat } }
}

extension Zi {
    static let lunile = ["ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie"]
    var lung: String { "\(zi) \(Zi.lunile[luna - 1]) \(an)" }
}

/// O încasare de marcat în Oblio.
public struct IncasareOblio: Equatable, Sendable {
    public let serie: String, numar: String, data: Zi, suma: Bani, mod: Mod, document: String
    public init(serie: String, numar: String, data: Zi, suma: Bani, mod: Mod, document: String) { self.serie = serie; self.numar = numar; self.data = data; self.suma = suma; self.mod = mod; self.document = document }
    public func campuri(cif: String) -> [(String, String)] {
        [("cif", cif), ("seriesName", serie), ("number", numar), ("collect[type]", mod == .numerar ? "Alta incasare numerar" : "Ordin de plata"),
         ("collect[documentNumber]", String((document.allSatisfy(\.isWhitespace) ? "Banca" : document).prefix(30))), ("collect[value]", Self.zecimal(suma)), ("collect[issueDate]", data.iso)]
    }
    public enum Verificare: Equatable, Sendable { case sePoate, dejaMarcata, platita, lipsa }
    /// Se verifică în Oblio chiar înainte de marcare, ca o cerere repetată să nu încaseze de două ori.
    public func verifica(_ facturi: [FacturaOblio]) -> Verificare {
        guard let f = facturi.first(where: { $0.serie == serie && $0.numar == numar && $0.activa }) else { return .lipsa }
        if f.areIncasare(data, suma) { return .dejaMarcata }
        guard let r = f.rest else { return .lipsa }
        return r < suma ? .platita : .sePoate
    }
    /// Aceeași încasare, pentru o factură făcută în ȚinCont.
    public var corp: [String: String] { ["serie": serie, "numar": numar, "tip": mod == .numerar ? "Alta incasare numerar" : "Ordin de plata", "document": String((document.allSatisfy(\.isWhitespace) ? "Banca" : document).prefix(30)), "valoare": Self.zecimal(suma), "data": data.iso] }
    /// 1234.50: cu punct și fără mii, cum cere Oblio.
    static func zecimal(_ b: Bani) -> String { "\(b.valoare / 100)." + (b.valoare % 100 < 10 ? "0" : "") + "\(b.valoare % 100)" }
    /// Încasările din extras legate de facturi.
    public static func din(_ alese: [PropunereExtras]) -> [IncasareOblio] {
        alese.compactMap { p in p.seLeaga ? p.factura.map { IncasareOblio(serie: $0.serie, numar: $0.numar, data: p.linie.data, suma: p.linie.suma, mod: .banca, document: p.linie.referinta) } : nil }
    }
}

public struct ClientFactura: Equatable, Hashable, Sendable {
    public var nume: String, cif: String, rc: String, judet: String, oras: String, adresa: String, tara: String, email: String, telefon: String
    /// Scris acum de om, nu luat din Oblio.
    public var nou: Bool
    public init(nume: String, cif: String = "", rc: String = "", judet: String = "", oras: String = "", adresa: String = "", tara: String = "", email: String = "", telefon: String = "", nou: Bool = false) {
        self.nume = nume; self.cif = cif; self.rc = rc; self.judet = judet; self.oras = oras; self.adresa = adresa; self.tara = tara; self.email = email; self.telefon = telefon; self.nou = nou
    }
    private var esteCNP: Bool { let c = curat(cif); return c.count == 13 && c.allSatisfy { $0.isASCII && $0.isNumber } }
    /// Firmă românească nouă: Oblio îi completează singur adresa după CUI.
    var dupaCUI: Bool { nou && !gol(cif) && !esteCNP }
    /// Ce mai lipsește ca factura să fie bună; `nil` dacă e tot.
    public var lipsa: String? {
        if gol(nume) { return "Scrie numele clientului." }
        if nou, !gol(cif), !esteCNP, !cifValid(cif) { return "CUI-ul nu este corect. Verifică cifrele." }
        if nou, !dupaCUI, gol(judet) || gol(oras) || gol(adresa) { return "Pentru o persoană fizică trebuie județul, localitatea și adresa." }
        return nil
    }
}
private func gol(_ s: String) -> Bool { s.allSatisfy(\.isWhitespace) }
private func curat(_ s: String) -> String {
    var x = Substring(s)
    while x.first?.isWhitespace == true { x.removeFirst() }
    while x.last?.isWhitespace == true { x.removeLast() }
    return String(x)
}

public struct SerieOblio: Decodable, Equatable, Hashable, Sendable {
    public let nume: String, urmatorul: String, implicita: Bool
    let tip: String
    enum CodingKeys: String, CodingKey { case type, name, next, `default` }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        tip = c.text(.type); nume = c.text(.name); urmatorul = c.text(.next); implicita = ["1", "true"].contains(c.text(.default))
    }
    public static func deFacturi(_ l: [SerieOblio]) -> [SerieOblio] { let f = l.filter { $0.tip == "Factura" && !$0.nume.isEmpty }; return f.filter(\.implicita) + f.filter { !$0.implicita } }
}
/// Un produs din nomenclatorul Oblio. Serviciile au prețul pe ele, iar marfa îl are la fiecare gestiune. Prețul în altă monedă rămâne de completat.
public struct ProdusOblio: Decodable, Equatable, Sendable {
    public let nume: String, um: String, cod: String, pret: Int64
    private struct Pret: Decodable {
        let lei: Int64?
        enum CodingKeys: String, CodingKey { case price, currency }
        init(from d: any Decoder) throws {
            let c = try d.container(keyedBy: CodingKeys.self)
            if let b = c.bani(.price) { lei = FacturaOblio.lei.contains(c.text(.currency)) ? max(0, b.valoare) : 0 } else { lei = nil }
        }
    }
    enum CodingKeys: String, CodingKey { case name, code, measuringUnit, stock }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self), u = c.text(.measuringUnit)
        nume = c.text(.name); cod = c.text(.code); um = gol(u) ? "buc" : u
        pret = try Pret(from: d).lei ?? (try? c.decode([Pret].self, forKey: .stock))?.first?.lei ?? 0
    }
    public var bun: Bool { !gol(nume) }
}
extension ClientFactura: Decodable {
    enum CodingKeys: String, CodingKey { case cif, name, rc, state, city, address, country, email, phone }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        self.init(nume: c.text(.name), cif: c.text(.cif), rc: c.text(.rc), judet: c.text(.state), oras: c.text(.city), adresa: c.text(.address), tara: c.text(.country), email: c.text(.email), telefon: c.text(.phone))
    }
}

/// O factură pregătită. Numărul îl pune Oblio la emitere.
public struct FacturaNoua: Equatable, Sendable {
    public var client: ClientFactura, descriere: String, suma: Bani, emisa: Zi, scadenta: Zi, serie: String
    /// Oblio nu emite a doua oară aceeași cheie.
    public var cheie: String
    public init(client: ClientFactura, descriere: String, suma: Bani, emisa: Zi, scadenta: Zi, serie: String, cheie: String) { self.client = client; self.descriere = descriere; self.suma = suma; self.emisa = emisa; self.scadenta = scadenta; self.serie = serie; self.cheie = cheie }
    public var lipsa: String? {
        if let l = client.lipsa { return l }
        if gol(descriere) { return "Scrie pentru ce este factura." }
        if suma <= .zero { return "Scrie suma." }
        if scadenta < emisa { return "Data plății nu poate fi înaintea facturii." }
        return gol(serie) ? "Adaugă întâi o serie de facturi în Oblio, la Setări." : nil
    }
    /// Factura asta, dacă apare între cele emise. Se caută după o cerere rămasă fără răspuns, ca să nu fie emisă de două ori.
    public func regasita(_ facturi: [FacturaOblio], stiute: Set<String>) -> FacturaOblio? {
        facturi.first { !stiute.contains($0.id) && $0.activa && $0.serie == serie && $0.total == suma && $0.emisa == emisa && ReguliExtras.cheieNume($0.client) == ReguliExtras.cheieNume(client.nume) }
    }
    /// Corpul cererii de emitere.
    public func cerere(cif: String) -> some Encodable & Sendable { Cerere(cif: cif, f: self) }
    private struct Cerere: Encodable, Sendable {
        let cif: String, f: FacturaNoua
        struct K: CodingKey { let stringValue: String; var intValue: Int? { nil }; init(_ s: String) { stringValue = s }; init?(stringValue s: String) { stringValue = s }; init?(intValue: Int) { nil } }
        func encode(to e: any Encoder) throws {
            var c = e.container(keyedBy: K.self)
            for (k, v) in [("cif", cif), ("issueDate", f.emisa.iso), ("dueDate", f.scadenta.iso), ("seriesName", f.serie), ("language", "RO"), ("currency", "RON"), ("idempotencyKey", f.cheie)] { try c.encode(v, forKey: K(k)) }
            try c.encode(2, forKey: K("precision"))
            var x = c.nestedContainer(keyedBy: K.self, forKey: K("client"))
            for (k, v) in [("cif", f.client.cif), ("name", f.client.nume), ("rc", f.client.rc), ("state", f.client.judet), ("city", f.client.oras), ("address", f.client.adresa), ("country", f.client.tara), ("email", f.client.email), ("phone", f.client.telefon)] where !gol(v) { try x.encode(curat(v), forKey: K(k)) }
            if f.client.dupaCUI { try x.encode(1, forKey: K("autocomplete")) }
            var l = c.nestedUnkeyedContainer(forKey: K("products")), p = l.nestedContainer(keyedBy: K.self)
            for (k, v) in [("name", curat(f.descriere)), ("measuringUnit", "buc"), ("productType", "Serviciu")] { try p.encode(v, forKey: K(k)) }
            try p.encode(Double(f.suma.valoare) / 100, forKey: K("price"))
            for (k, v) in [("quantity", 1), ("vatIncluded", 1), ("save", 0)] { try p.encode(v, forKey: K(k)) }
        }
    }
}

public struct FacturaEmisa: Decodable, Equatable, Sendable {
    public let serie: String, numar: String, link: String?
    public init(_ f: FacturaOblio) { serie = f.serie; numar = f.numar; link = f.link }
    public var document: String { [serie, numar].filter { !$0.isEmpty }.joined(separator: " ") }
    enum CodingKeys: String, CodingKey { case seriesName, number, link }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        serie = c.text(.seriesName); numar = c.text(.number); link = FacturaOblio.linkBun(c.text(.link))
        guard !numar.isEmpty else { throw DecodingError.dataCorruptedError(forKey: .number, in: c, debugDescription: "fără număr") }
    }
}
/// Ce a răspuns Oblio la trimiterea în SPV.
public struct StareSPV: Decodable, Equatable, Sendable {
    public let trimisa: Bool, text: String
    enum CodingKeys: String, CodingKey { case code, text }
    public init(from d: any Decoder) throws { let c = try d.container(keyedBy: CodingKeys.self); trimisa = ["0", "1"].contains(c.text(.code)); text = c.text(.text) }
}
/// Motivul scris de Oblio când refuză o cerere.
public struct MotivOblio: Decodable, Sendable {
    public let text: String?
    enum CodingKeys: String, CodingKey { case statusMessage }
    public init(from d: any Decoder) throws {
        var afara = true, r = ""
        for x in (try d.container(keyedBy: CodingKeys.self)).text(.statusMessage) { if x == "<" { afara = false; r.append(" ") } else if x == ">", !afara { afara = true } else if afara { r.append(x) } }
        let t = String(r.split(whereSeparator: \.isWhitespace).joined(separator: " ").prefix(300))
        text = t.isEmpty ? nil : t
    }
}

/// Caută factura plătită printr-o încasare din extras: aceeași sumă și numărul facturii sau numele clientului.
enum PotrivireFacturi {
    static func gaseste(_ l: LinieExtras, _ facturi: [FacturaDeIncasat], folosite: Set<String>) -> FacturaDeIncasat? {
        guard l.suma > .zero else { return nil }
        let cuvinte = BonCitit.simplu(l.text).split { !$0.isLetter && !$0.isNumber }.map(String.init)
        let platitor = Set(ReguliExtras.cheieNume(l.partener).split(separator: " ").map(String.init))
        var bun: FacturaDeIncasat?, scor = 0
        for f in facturi where f.inLei && f.rest == l.suma && f.dinRegistru == nil && !folosite.contains(f.id) {
            if let e = f.emisa, e.numar - l.data.numar > 5 { continue }
            let s = (areNumar(cuvinte, f) ? 2 : 0) + (acelasiNume(platitor, f.client) ? 1 : 0)
            guard s > 0 else { continue }
            if let b = bun, s < scor || (s == scor && (b.emisa?.numar ?? 0, b.id) <= (f.emisa?.numar ?? 0, f.id)) { continue }
            bun = f; scor = s
        }
        return bun
    }
    private static func acelasiNume(_ a: Set<String>, _ client: String) -> Bool {
        let b = Set(ReguliExtras.cheieNume(client).split(separator: " ").map(String.init)), (mic, mare) = a.count <= b.count ? (a, b) : (b, a)
        return mic.reduce(0) { $0 + $1.count } >= 4 && mic.isSubset(of: mare)
    }
    private static let inainte: Set<String> = ["FACTURA", "FACT", "FACTURII", "FF", "FC", "INVOICE", "NR", "NUMARUL"]
    private static func areNumar(_ cuvinte: [String], _ f: FacturaDeIncasat) -> Bool {
        func fara0(_ s: some StringProtocol) -> String { String(s.drop { $0 == "0" }) }
        let serie = BonCitit.simplu(f.serie).filter { $0.isLetter || $0.isNumber }, n = fara0(f.numar.filter(\.isNumber))
        guard !n.isEmpty else { return false }
        return cuvinte.indices.contains { i in
            let c = cuvinte[i]
            if !serie.isEmpty, c.count > serie.count, c.hasPrefix(serie), fara0(c.dropFirst(serie.count)) == n { return true }
            guard fara0(c) == n else { return false }
            return n.count >= 4 || (i > 0 && (cuvinte[i - 1] == serie || inainte.contains(cuvinte[i - 1])))
        }
    }
}
