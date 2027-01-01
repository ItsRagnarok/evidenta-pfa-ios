/// Un text recunoscut pe poză; x și y cresc spre dreapta și în jos, raportate la dimensiunea imaginii.
public struct Fragment: Sendable {
    public let text: String, x: Double, y: Double, inaltime: Double
    public init(text: String, x: Double, y: Double, inaltime: Double) { self.text = text; self.x = x; self.y = y; self.inaltime = inaltime }
}

/// Propuneri citite de pe un bon sau o factură, în română ori engleză. Utilizatorul le confirmă pe fiecare.
public struct BonCitit: Equatable, Sendable {
    public var furnizor: String?, cif: String?, numar: String?, total: Bani?, data: Zi?
    /// Ziua plății, când scrie pe document: „Achitată la 2027-01-01”. Registrul se ține după ea, nu după data facturii.
    public var platita: Zi?
    /// Pe document scrie doar data facturii; ziua plății o știe omul.
    public var ziuaPlatiiLipseste = false
    /// Cumpărătorul e trecut cu CNP, nu cu CUI: factura e a persoanei, nu a activității.
    public var peCNP = false
    /// Moneda totalului; "RON" dacă pe document nu apare alta.
    public var moneda = "RON"
    public var origine: Origine?
    /// TVA-ul pus de furnizor, în moneda totalului; `nil` dacă nu e clar. Se folosește doar la furnizorii din străinătate.
    public var tva: Bani?

    public init(fragmente: [Fragment]) {
        var randuri: [[Fragment]] = []
        for f in fragmente.sorted(by: { $0.y < $1.y }) {
            if let u = randuri.last?.last, abs(u.y - f.y) < max(u.inaltime, f.inaltime) * 0.6 { randuri[randuri.count - 1].append(f) }
            else { randuri.append([f]) }
        }
        self.init(linii: randuri.map { $0.sorted { $0.x < $1.x }.map(\.text).joined(separator: " ") })
    }

    public init(linii: [String]) {
        let mari = linii.map(Self.simplu)
        furnizor = Self.furnizor(linii, mari)
        for l in mari where !l.contains("CLIENT") && !l.contains("CUMP") {
            if let c = l.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
                .first(where: { ($0.hasPrefix("RO") || l.contains("CIF") || l.contains("C.I.F") || l.contains("CUI") || l.contains("COD FISCAL")) && $0.count >= 6 && cifValid($0) }) {
                cif = c; break
            }
        }
        // Suma de plată e cea mai sigură; altfel primul total care nu e parțial.
        let dePlata = ["AMOUNT DUE", "AMOUNT PAID", "TOTAL DE PLATA", "TOTAL PLATA", "TOTAL DUE", "GRAND TOTAL"]
        let partial = ["TVA", "VAT", "SUBTOTAL", "SUB TOTAL", "SUB-TOTAL", "TOTAL TAXE", "TOTAL TAX", "EXCLUDING", "EXCL", "FARA", "WITHOUT"]
        let siguri = mari.indices.filter { i in dePlata.contains { mari[i].contains($0) } }
        let restul = mari.indices.filter { i in mari[i].contains("TOTAL") && !partial.contains { mari[i].contains($0) } }
        // „Total (incl. VAT)” e chiar totalul, nu TVA-ul, dar numai cu suma lângă el: singur, e capul unui tabel. „TOTAL TVA” e doar TVA-ul. Pe rând poate scrie și cât e TVA-ul, deci ia suma cea mai mare.
        let cuTVA = mari.indices.filter { i in
            let c = Self.litere(mari[i])
            return Self.sume(mari[i]).contains { $0 > .zero } && !Self.totalDeTVA(mari[i]) && c.contains("TOTAL") && c.contains { Self.cuvinteTVA.contains($0) } && (c.contains { Self.inclus.contains($0) } || mari[i].contains("CU TVA")) && !partial.contains { $0 != "TVA" && $0 != "VAT" && mari[i].contains($0) }
        }
        var unde = -1
        for i in siguri + restul {
            guard let (s, rand) = Self.suma(mari[i]).map({ ($0, i) }) ?? (i + 1 < mari.count ? Self.suma(mari[i + 1]).map { ($0, i + 1) } : nil) else { continue }
            total = s; moneda = Self.moneda(mari[rand]) ?? Self.moneda(mari[i]) ?? "RON"; unde = i; break
        }
        // Totalul obișnuit are întâietate. Cel cu TVA contează doar când lipsește sau când stă sub un total mai mic, fără TVA. „TVA inclus în total 21,00” e TVA-ul.
        if !siguri.contains(unde), let i = cuTVA.first(where: { i in
            guard let c = Self.litere(mari[i]).first, !Self.cuvinteTVA.contains(c), let s = Self.sume(mari[i]).max() else { return false }
            return total.map { i > unde && s > $0 } ?? true
        }) { total = Self.sume(mari[i]).max(); moneda = Self.moneda(mari[i]) ?? "RON" }
        numar = mari.lazy.compactMap(Self.numar).first ?? mari.lazy.compactMap(Self.numarDinTitlu).first
        // Data emiterii înaintea altor date (scadență, perioadă).
        let emitere = mari.filter { l in ["DATE OF ISSUE", "ISSUE DATE", "INVOICE DATE", "DATE PAID", "DATA EMITERII", "DATA FACTURII", "EMISA LA", "EMIS LA"].contains { l.contains($0) } }
        data = (emitere + mari).lazy.compactMap(Self.data).first
        platita = mari.indices.lazy.compactMap { Self.platitaLa(mari, $0) }.first
        ziuaPlatiiLipseste = data != nil && platita == nil && !mari.contains { l in ["BON FISCAL", "RECEIPT", "NUMERAR", "ORA:"].contains { l.contains($0) } }
        // Codul de sub „CNP” are 13 cifre; un al doilea CUI valid pe document e al cumpărătorului.
        let cuvinte = mari.flatMap { $0.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init) }
        peCNP = mari.contains { $0.contains("CNP") } && cuvinte.contains { $0.count == 13 && $0.allSatisfy { ("0"..."9").contains($0) } } && Set(cuvinte.filter { $0.count >= 6 && $0.count <= 12 && cifValid($0) && ($0.hasPrefix("RO") || $0 == cif) }.map { $0.hasPrefix("RO") ? String($0.dropFirst(2)) : $0 }).count <= 1
        origine = Self.origine(mari)
        tva = total.flatMap { Self.tva(mari, $0, moneda) }
    }

    private static func litere(_ l: String) -> [String] { l.split { !$0.isLetter }.map(String.init) }
    private static let cuvinteTVA: Set<String> = ["VAT", "TVA", "TAX", "TAXES", "MWST", "UST", "IVA", "BTW", "GST"]
    /// Cuvântul de taxă vine imediat după TOTAL: „TOTAL TVA INCLUS 21,00”.
    private static func totalDeTVA(_ l: String) -> Bool { l.split(separator: "TOTAL", omittingEmptySubsequences: false).dropFirst().contains { cuvinteTVA.contains(String($0.drop { $0.isWhitespace }.prefix { $0.isLetter })) } }
    private static let inclus: Set<String> = ["INCL", "INC", "INCLUDES", "INCLUDING", "INCLUDED", "INCLUSIVE", "INKL", "INCLUS"]
    /// Rânduri care pomenesc TVA-ul, dar au altă sumă sau un număr: baza, codul firmei, titlul facturii.
    private static let altceva: Set<String> = ["EXCL", "EXCLUDING", "EXCLUSIVE", "EX", "WITHOUT", "BEFORE", "FARA", "CU", "SUBTOTAL", "SUB", "TAXABLE", "BASE", "BAZA", "EXEMPT", "INVOICE", "DATE", "ID", "IDNR", "NUMBER", "NO", "NR", "REG", "REGISTRATION", "COD"]
    /// Sumele cu zecimale de pe un rând, de la dreapta la stânga, fără procente și fără baza din „21% on €100.00”.
    private static func sume(_ l: String) -> [Bani] {
        func cifra(_ c: Character) -> Bool { ("0"..."9").contains(c) }
        var r: [Bani] = [], i = l.startIndex
        while i < l.endIndex {
            guard cifra(l[i]) else { i = l.index(after: i); continue }
            let j = l[i...].firstIndex { !cifra($0) && $0 != "." && $0 != "," } ?? l.endIndex
            let t = String(l[i..<j].reversed().drop { $0 == "." || $0 == "," }.reversed())
            let inainte = String(l[..<i].reversed().drop { !$0.isLetter && !$0.isNumber }.reversed())
            if t.contains(where: { $0 == "." || $0 == "," }), l[j...].first(where: { !$0.isWhitespace }) != "%", !inainte.hasSuffix(" ON"), let b = Bani(text: t) { r.append(b) }
            i = j
        }
        return r.reversed()
    }
    /// Doar când e clar: o singură sumă, de cel mult 27% din preț, cea mai mare cotă din UE. Altfel o scrie omul.
    private static func tva(_ mari: [String], _ total: Bani, _ moneda: String) -> Bani? {
        for l in mari { let c = litere(l).joined(separator: " "); if c.contains("REVERSE CHARGE") || c.contains("TAXARE INVERSA") { return nil } }
        func buna(_ l: String) -> Bani? { sume(l).first { $0 > .zero && $0.valoare * 100 <= (total - $0).valoare * 27 + 100 } }
        let semn = ["EUR": "€", "GBP": "£", "USD": "$"][moneda]
        func altaMoneda(_ l: String) -> Bool { let m = Self.moneda(l); return m != nil && m != moneda && !litere(l).contains(moneda) && !(semn.map { l.contains($0) } ?? false) }
        var gasite: [(total: Bool, suma: Bani)] = []
        for i in mari.indices {
            let c = litere(mari[i])
            // „VAT included 21.00” și „Includes VAT of 21.00” spun TVA-ul; „Hosting incl. VAT 12.10” spune un preț.
            guard let k = c.firstIndex(where: { cuvinteTVA.contains($0) }), !c.contains(where: { altceva.contains($0) }), !c.contains(where: { inclus.contains($0) }) || k == 0 || (k == 1 && inclus.contains(c[0])) else { continue }
            // Uneori suma e singură, pe rândul de dedesubt.
            let l = sume(mari[i]).isEmpty && i + 1 < mari.count && mari[i + 1].filter(\.isLetter).count <= 3 ? mari[i + 1] : mari[i]
            if !altaMoneda(l), !altaMoneda(mari[i]), let b = buna(l) { gasite.append((c.contains("TOTAL"), b)) }
        }
        // Mai multe cote, fără un total al lor: mai bine nimic decât o sumă greșită.
        let t = gasite.filter(\.total), s = Set((t.isEmpty ? gasite : t).map(\.suma))
        return s.count == 1 ? s.first : nil
    }

    /// Majuscule fără diacritice.
    static func simplu(_ s: String) -> String {
        let d: [Character: Character] = ["Ă": "A", "Â": "A", "Î": "I", "Ș": "S", "Ş": "S", "Ț": "T", "Ţ": "T", "\u{A0}": " "]
        return String(s.uppercased().map { d[$0] ?? $0 })
    }
    private static func cuvinte(_ l: String) -> [String] { l.split(whereSeparator: { !$0.isLetter && !$0.isNumber && $0 != "." }).map(String.init) }

    private static func furnizor(_ linii: [String], _ mari: [String]) -> String? {
        let forme: Set<String> = ["SRL", "S.R.L", "S.R.L.", "SA", "S.A", "S.A.", "PFA", "LIMITED", "LTD", "LTD.", "INC", "INC.", "LLC", "GMBH", "B.V.", "BV", "SARL", "OU", "OÜ", "CORP", "CORP.", "PBC", "UAB"]
        let antet = ["BON FISCAL", "INVOICE", "FACTURA", "RECEIPT", "TAX INVOICE"]
        func curat(_ i: Int) -> String? {
            var l = linii[i]
            // Pe același rând poate începe coloana clientului.
            for semn in ["BILL TO", "BILLED TO", "CLIENT", "CUMPARATOR", "BENEFICIAR"] {
                if let r = mari[i].firstRange(of: semn) {
                    l = String(l.prefix(mari[i].distance(from: mari[i].startIndex, to: r.lowerBound)))
                }
            }
            for e in ["FURNIZOR", "VANZATOR", "PRESTATOR", "EMITENT"] where mari[i].drop(while: \.isWhitespace).hasPrefix(e) {
                l = String(l.drop(while: \.isWhitespace).dropFirst(e.count))
            }
            // După forma firmei începe altceva, de obicei numele clientului, din coloana de alături.
            let c = l.split(separator: " ")
            if let k = c.indices.first(where: { k in k + 1 < c.count && forme.contains(simplu(String(c[k])).trimmingCharacters(in: [",", ";"])) && c[..<k].joined().filter(\.isLetter).count >= 3 }) { l = c[...k].joined(separator: " ") }
            l = l.taiat
            return l.filter(\.isLetter).count >= 4 ? l : nil
        }
        let client = mari.firstIndex { l in ["CLIENT", "CUMPARATOR", "BENEFICIAR"].contains { l.hasPrefix($0) } } ?? mari.count
        for i in mari.indices where i < client && !forme.isDisjoint(with: cuvinte(mari[i])) { if let f = curat(i) { return f } }
        for i in mari.indices where !antet.contains(where: { mari[i].contains($0) }) && !mari[i].contains(".PDF") { if let f = curat(i) { return f } }
        return nil
    }

    private static func numar(_ l: String) -> String? {
        for eticheta in ["INVOICE NUMBER", "INVOICE NO", "INVOICE #", "RECEIPT NUMBER", "FACTURA NR", "FACTURA SERIA", "NR. FACTURA", "NR FACTURA", "NUMAR FACTURA", "SERIA", "BON FISCAL NR", "NR. BON", "NR BON"] {
            guard let r = l.firstRange(of: eticheta) else { continue }
            var parti: [String] = []
            for c in l[r.upperBound...].split(whereSeparator: { $0 == " " || $0 == ":" || $0 == "#" }).map(String.init) where !["NR", "NR.", ".", "NO", "NO.", "NUMAR", "SERIA", "SI"].contains(c) {
                if parti.count == 2 { break }
                parti.append(c)
                if c.contains(where: \.isNumber) { return parti.joined(separator: " ").count <= 30 && data(c) == nil ? parti.joined(separator: " ") : nil }
            }
        }
        return nil
    }

    /// „FACTURĂ FF-431893” sau „INVOICE #2211”: numărul stă chiar lângă titlu, fără „nr.”.
    private static func numarDinTitlu(_ l: String) -> String? {
        for titlu in ["FACTURA FISCALA", "FACTURA", "INVOICE"] {
            guard let r = l.firstRange(of: titlu) else { continue }
            let c = l[r.upperBound...].split(whereSeparator: { " :#".contains($0) }).map(String.init)
            func cifre(_ x: String) -> Int { x.filter { ("0"..."9").contains($0) }.count }
            guard let a = c.first else { continue }
            if cifre(a) >= 3, a.count <= 30, !a.contains(","), !a.contains("."), data(a) == nil { return a }
            if c.count > 1, a.count <= 4, a.allSatisfy(\.isLetter), !["FOR", "PE", "DIN", "LA", "DE", "TO", "OF", "FROM", "DATE", "AN", "DATA"].contains(a), !luni.contains(where: { $0.contains(String(a.prefix(3))) }), cifre(c[1]) >= 3, cifre(c[1]) == c[1].count { return a + " " + c[1] }
        }
        return nil
    }
    private static func platitaLa(_ mari: [String], _ i: Int) -> Zi? {
        let l = mari[i]
        for e in ["ACHITATA LA", "ACHITAT LA", "ACHITATA IN", "ACHITAT IN", "ACHITATA PE", "ACHITAT PE", "PLATITA LA", "PLATIT LA", "PLATITA IN", "PLATIT IN", "PLATITA PE", "PLATIT PE", "DATA PLATII", "DATA ACHITARII", "DATE PAID", "PAID ON", "PAYMENT DATE"] {
            guard let r = l.firstRange(of: e) else { continue }
            // „De achitat la” și „Neachitată la” spun termenul, nu plata.
            let c = l[..<r.lowerBound]
            if c.last?.isLetter == true || c.split(whereSeparator: { !$0.isLetter }).last.map({ ["DE", "NU"].contains($0) }) == true { continue }
            let rest = String(l[r.upperBound...])
            if let z = data(rest) { return z }
            if !rest.contains(where: \.isNumber), i + 1 < mari.count, mari[i + 1].filter(\.isLetter).count <= 9, let z = data(mari[i + 1]) { return z }
        }
        return nil
    }

    private static func moneda(_ l: String) -> String? {
        for (semn, cod) in [("€", "EUR"), ("£", "GBP"), ("$", "USD")] where l.contains(semn) { return cod }
        let c = Set(l.split(whereSeparator: { !$0.isLetter }).map(String.init))
        if !c.isDisjoint(with: ["RON", "LEI"]) { return "RON" }
        return ["EUR", "USD", "GBP", "CHF", "HUF", "PLN", "CZK", "SEK", "DKK", "NOK"].first { c.contains($0) } ?? (c.contains("EURO") ? "EUR" : nil)
    }

    private static func suma(_ l: String) -> Bani? {
        l.split(whereSeparator: { !$0.isNumber && $0 != "," && $0 != "." }).reversed().lazy.map(String.init)
            .filter { $0.contains(",") || $0.contains(".") }.compactMap { Bani(text: $0) }.first { $0 > .zero }
    }

    private static let luni = [["JAN", "IAN"], ["FEB"], ["MAR"], ["APR"], ["MAY", "MAI"], ["JUN", "IUN"], ["JUL", "IUL"], ["AUG"], ["SEP"], ["OCT"], ["NOV", "NOI"], ["DEC"]]
    private static let numeLuni: Set<String> = ["JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE", "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER",
                                                "IANUARIE", "FEBRUARIE", "MARTIE", "APRILIE", "MAI", "IUNIE", "IULIE", "SEPTEMBRIE", "OCTOMBRIE", "NOIEMBRIE", "DECEMBRIE", "SEPT", "NOI"]
    static func data(_ l: String) -> Zi? {
        func zi(_ a: Int, _ l: Int, _ z: Int) -> Zi? {
            (2015...2099).contains(a) && (1...12).contains(l) && z >= 1 && z <= Zi.zileInLuna(a, l) ? Zi(a, l, z) : nil
        }
        for cuvant in l.split(whereSeparator: { !$0.isNumber && !"./-".contains($0) }) {
            let p = cuvant.split(whereSeparator: { "./-".contains($0) })
            guard p.count == 3, let a = Int(p[0]), let b = Int(p[1]), let c = Int(p[2]) else { continue }
            if p[0].count == 4 { if let z = zi(a, b, c) { return z }; continue }
            let an = p[2].count == 2 ? 2000 + c : c
            // Ziua întâi, ca în România; luna întâi doar când altfel data nu există (12/23/2026).
            if let z = zi(an, b, a) ?? zi(an, a, b) { return z }
        }
        // December 23, 2026 / 23 decembrie 2026
        let c = l.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
        for (i, m) in c.enumerated() where m.count == 3 || numeLuni.contains(m) {
            guard let k = luni.firstIndex(where: { $0.contains(String(m.prefix(3))) }), i + 1 < c.count else { continue }
            if i > 0, let z = Int(c[i - 1]), let a = Int(c[i + 1]), let r = zi(a, k + 1, z) { return r }
            if i + 2 < c.count, let z = Int(c[i + 1]), let a = Int(c[i + 2]), let r = zi(a, k + 1, z) { return r }
        }
        return nil
    }

    private static func origine(_ mari: [String]) -> Origine? {
        let ue: Set<String> = ["AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "EL", "ES", "FI", "FR", "HR", "HU", "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PL", "PT", "SE", "SI", "SK"]
        // Doar partea furnizorului: pe factură apare și codul clientului.
        for l in mari where l.contains("VAT") || l.contains("TVA") || l.contains("TAX ID") {
            for c in cuvinte(l) where c.count >= 8 && c.dropFirst(2).filter(\.isNumber).count >= 6 {
                // EU + cifre = firmă din afara UE înregistrată la ghișeul unic.
                if c.hasPrefix("EU") { return .afaraUE }
                if ue.contains(String(c.prefix(2))) { return .ue }
            }
        }
        if mari.contains(where: { l in ["UNITED STATES", "UNITED KINGDOM", "SWITZERLAND"].contains { l.contains($0) } }) { return .afaraUE }
        return nil
    }
}

/// Cursul în zecimi de miime de leu pentru o unitate de valută.
public struct CursBNR: Equatable, Sendable {
    public let data: Zi, curs: Int64, unitati: Int64
    /// `false` când BNR nu a răspuns și folosim cursul apropiat al Băncii Centrale Europene.
    public private(set) var oficial = true

    /// Rezerva: XML-ul BCE dă cât valorează 1 euro în fiecare monedă.
    public init?(bce xml: String, moneda: String, pana zi: Zi) {
        func zecimi(_ s: Substring) -> Int64? {
            let p = s.split(separator: ".")
            guard (1...2).contains(p.count), let i = Int64(p[0]) else { return nil }
            let z = String((p.count == 2 ? String(p[1]) : "") + "0000").prefix(4)
            return Int64(z).map { i * 10_000 + $0 }
        }
        var gasit: CursBNR?
        for bucata in xml.split(separator: "<Cube time=", omittingEmptySubsequences: false).dropFirst() {
            guard let d = Zi(iso: String(bucata.dropFirst().prefix(10))), d <= zi, gasit.map({ d > $0.data }) ?? true else { continue }
            func rata(_ m: String) -> Int64? {
                if m == "EUR" { return 10_000 }
                let b = bucata.split(whereSeparator: { $0 == "'" || $0 == "\"" })
                guard let i = b.firstIndex(where: { $0 == m[...] }), i + 2 < b.endIndex else { return nil }
                return zecimi(b[i + 2])
            }
            guard let leu = rata("RON"), let v = rata(moneda), v > 0 else { continue }
            gasit = CursBNR(data: d, curs: Bani(leu).ori(10_000, din: v).valoare, unitati: 1)
        }
        guard var g = gasit, zi.numar - g.data.numar <= 10 else { return nil }
        g.oficial = false; self = g
    }

    /// Ultimul curs publicat până la `zi`, inclusiv, din XML-ul BNR (zilnic sau anual).
    public init?(xml: String, moneda: String, pana zi: Zi) {
        var gasit: CursBNR?
        for bucata in xml.split(separator: "<Cube date=\"", omittingEmptySubsequences: false).dropFirst() {
            guard let d = Zi(iso: String(bucata.prefix(10))), d <= zi, gasit.map({ d > $0.data }) ?? true,
                  let r = bucata.firstRange(of: "<Rate currency=\"\(moneda)\"") else { continue }
            let rest = bucata[r.upperBound...]
            guard let a = rest.firstIndex(of: ">"), let b = rest[a...].firstIndex(of: "<") else { continue }
            let atribute = rest[..<a].split(separator: "\""), cifre = rest[rest.index(after: a)..<b].split(separator: ".")
            guard cifre.count == 2, cifre[1].count == 4, let intreg = Int64(cifre[0]), let zec = Int64(cifre[1]) else { continue }
            gasit = CursBNR(data: d, curs: intreg * 10_000 + zec, unitati: atribute.count > 1 ? Int64(atribute[1]) ?? 1 : 1)
        }
        guard let gasit, gasit.unitati > 0, zi.numar - gasit.data.numar <= 10 else { return nil }
        self = gasit
    }
    private init(data: Zi, curs: Int64, unitati: Int64) { self.data = data; self.curs = curs; self.unitati = unitati }

    public func inLei(_ suma: Bani) -> Bani { suma.ori(curs, din: 10_000 * unitati) }
    public var text: String {
        let z = String(curs % 10_000)
        return "\(curs / 10_000)," + String(repeating: "0", count: 4 - z.count) + z
    }
}

private extension String {
    var taiat: String {
        String(drop { !$0.isLetter && !$0.isNumber }.reversed().drop { $0.isWhitespace || $0 == "," || $0 == ":" }.reversed())
    }
}
