/// O mișcare din extrasul bancar. Suma e negativă la plăți.
public struct LinieExtras: Equatable, Sendable {
    public var data: Zi, suma: Bani, moneda: String, partener: String, detalii: String, referinta: String
    public var text: String { [partener, detalii].filter { !$0.isEmpty }.joined(separator: " ") }
}

public enum EroareExtras: Error, Equatable { case formatNecunoscut, faraMiscari }

/// Citește extrase CAMT.053 (XML), MT940 și CSV, oricare ar fi banca.
public enum ExtrasBancar {
    public static func citeste(_ text: String) throws(EroareExtras) -> [LinieExtras] {
        let l: [LinieExtras]
        if !elemente(text[...], "Ntry").isEmpty { l = camt(text[...]) }
        else if text.contains(":61:") { l = mt940(text) }
        else { l = try csv(text) }
        guard !l.isEmpty else { throw .faraMiscari }
        return l
    }

    // MARK: CAMT.053

    /// Conținutul elementelor cu numele dat, indiferent de prefixul de namespace.
    static func elemente(_ x: Substring, _ nume: String) -> [(atribute: Substring, corp: Substring)] {
        var r: [(Substring, Substring)] = [], i = x.startIndex
        while let a = x[i...].firstIndex(of: "<") {
            guard let b = x[a...].firstIndex(of: ">") else { break }
            let eticheta = x[x.index(after: a)..<b], plin = eticheta.prefix { !$0.isWhitespace && $0 != "/" }
            i = x.index(after: b)
            guard plin == nume || plin.hasSuffix(":" + nume), eticheta.last != "/",
                  let sfarsit = x[i...].firstRange(of: "</\(plin)>") else { continue }
            r.append((eticheta.dropFirst(plin.count), x[i..<sfarsit.lowerBound]))
            i = sfarsit.upperBound
        }
        return r
    }
    private static func primul(_ x: Substring?, _ cale: String...) -> Substring? { cale.reduce(x) { t, n in t.flatMap { elemente($0, n).first?.corp } } }
    private static func curat(_ s: Substring?) -> String {
        var r = String(s ?? "")
        for (a, b) in [("&lt;", "<"), ("&gt;", ">"), ("&quot;", "\""), ("&apos;", "'"), ("&amp;", "&")] { r = r.split(separator: a, omittingEmptySubsequences: false).joined(separator: b) }
        return r.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }
    private static func camt(_ x: Substring) -> [LinieExtras] {
        elemente(x, "Ntry").compactMap { _, n in
            guard !curat(primul(n, "Sts")).contains("PDNG"), let amt = elemente(n, "Amt").first, let s = Bani(text: curat(amt.corp)),
                  let d = Zi(iso: curat(primul(n, "BookgDt", "Dt") ?? primul(n, "BookgDt", "DtTm") ?? primul(n, "ValDt", "Dt"))) else { return nil }
            let plata = curat(primul(n, "CdtDbtInd")) == "DBIT"
            let parte = primul(n, "RltdPties", plata ? "Cdtr" : "Dbtr")
            let scop = elemente(n, "Ustrd").map { curat($0.corp) } + [curat(primul(n, "AddtlNtryInf"))]
            return LinieExtras(data: d, suma: plata ? -s : s, moneda: amt.atribute.split(separator: "\"").dropFirst().first.map(String.init) ?? "RON",
                               partener: curat(primul(parte, "Nm")), detalii: scop.filter { !$0.isEmpty }.joined(separator: " "),
                               referinta: curat(primul(n, "AcctSvcrRef") ?? primul(n, "NtryRef")))
        }
    }

    // MARK: MT940

    private static func mt940(_ text: String) -> [LinieExtras] {
        var campuri: [(String, String)] = []
        for l in text.split(whereSeparator: \.isNewline) {
            if l.first == ":", let f = l.dropFirst().firstIndex(of: ":"), l.distance(from: l.startIndex, to: f) <= 4 {
                campuri.append((String(l[l.index(after: l.startIndex)..<f]), String(l[l.index(after: f)...])))
            } else if !campuri.isEmpty, l.first != "-" { campuri[campuri.count - 1].1 += (campuri.last!.0 == "86" ? "\n" : "") + l }
        }
        var r: [LinieExtras] = [], moneda = "RON"
        for (c, v) in campuri {
            switch c {
            case "60F", "60M": if v.count >= 10 { moneda = String(v.dropFirst(7).prefix(3)) }
            case "61":
                let z = v.prefix(6)
                guard z.count == 6, let a = Int(z.prefix(2)), let l = Int(z.dropFirst(2).prefix(2)), let d = Int(z.suffix(2)), (1...12).contains(l), d >= 1, d <= Zi.zileInLuna(2000 + a, l) else { continue }
                var rest = v.dropFirst(6)
                if rest.prefix(4).allSatisfy(\.isNumber) { rest = rest.dropFirst(4) }
                // RC și RD sunt anulări, deci cu semn schimbat.
                let semn = rest.prefix { $0.isLetter }, plata = semn.hasPrefix("D") || semn.hasPrefix("RC")
                rest = rest.dropFirst(semn.count)
                let cifre = rest.prefix { $0.isNumber || $0 == "," }
                guard let s = Bani(text: String(cifre)) else { continue }
                let dupa = rest.dropFirst(cifre.count + 4), ref = dupa.firstRange(of: "//").map { dupa[$0.upperBound...] } ?? dupa
                r.append(LinieExtras(data: Zi(2000 + a, l, d), suma: plata ? -s : s, moneda: moneda, partener: "", detalii: "", referinta: curat(ref)))
            case "86":
                guard !r.isEmpty, r[r.count - 1].detalii.isEmpty else { continue }
                let i = r.count - 1
                if v.contains("?2") || v.contains("?3") {
                    var nume = "", scop = ""
                    for p in v.split(separator: "\n").joined().split(separator: "?").dropFirst() {
                        guard let cod = Int(p.prefix(2)) else { continue }
                        if (32...33).contains(cod) { nume += p.dropFirst(2) } else if (20...29).contains(cod) || (60...63).contains(cod) { scop += p.dropFirst(2) }
                    }
                    r[i].partener = curat(nume[...]); r[i].detalii = curat(scop[...])
                } else { r[i].detalii = curat(v[...]) }
            default: break
            }
        }
        return r
    }

    // MARK: CSV

    static func randuriCSV(_ t: String, _ separator: Character) -> [[String]] {
        var randuri: [[String]] = [], rand: [String] = [], camp = "", ghilimele = false, i = t.startIndex
        func inchide() { rand.append(curat(camp[...])); camp = "" }
        while i < t.endIndex {
            let c = t[i], urm = t.index(after: i)
            if ghilimele {
                if c == "\"" { if urm < t.endIndex, t[urm] == "\"" { camp.append(c); i = t.index(after: urm); continue }; ghilimele = false } else { camp.append(c) }
            } else if c == "\"" { ghilimele = true }
            else if c == separator { inchide() }
            else if c.isNewline { inchide(); randuri.append(rand); rand = [] }
            else { camp.append(c) }
            i = urm
        }
        if !camp.isEmpty || !rand.isEmpty { inchide(); randuri.append(rand) }
        return randuri
    }

    private struct Coloane {
        var data: Int?, debit: Int?, credit: Int?, suma: Int?, sens: Int?, moneda: Int?, partener: Int?, detalii: Int?, referinta: Int?, stare: Int?, comision: Int?
        var valide: Bool { data != nil && (suma != nil || (debit != nil && credit != nil)) }
        init(_ cap: [String]) {
            let c = cap.map { BonCitit.simplu($0).split { !$0.isLetter && !$0.isNumber && $0 != "/" }.joined(separator: " ") }
            // Potrivire exactă întâi, apoi după început, în ordinea preferinței.
            func gaseste(_ nume: String...) -> Int? {
                for n in nume { if let i = c.firstIndex(of: n) { return i } }
                for n in nume { if let i = c.firstIndex(where: { $0.hasPrefix(n + " ") }) { return i } }
                return nil
            }
            data = gaseste("DATA TRANZACTIEI", "DATA TRANZACTIE", "DATA OPERATIUNII", "COMPLETED DATE", "DATA FINALIZARII", "DATA INREGISTRARII", "DATA PROCESARII", "DATA CONTABILA", "BOOKING DATE", "TRANSACTION DATE", "DATA", "DATE")
            sens = gaseste("DEBIT/CREDIT", "D/C", "SENS", "CREDIT/DEBIT")
            debit = gaseste("DEBIT", "SUMA DEBIT", "PLATI", "VALOARE DEBIT"); credit = gaseste("CREDIT", "SUMA CREDIT", "INCASARI", "VALOARE CREDIT")
            suma = gaseste("SUMA", "AMOUNT", "SUMA TRANZACTIEI", "SUMA TRANZACTIE", "VALOARE", "VALOAREA")
            moneda = gaseste("MONEDA", "VALUTA", "CURRENCY", "DEVIZA")
            partener = gaseste("NUME PARTENER", "PARTENER", "BENEFICIAR/ORDONATOR", "NUME BENEFICIAR/ORDONATOR", "NUME BENEFICIAR", "BENEFICIAR", "CONTRAPARTIDA", "NUME CONTRAPARTIDA", "COUNTERPARTY", "NUME", "PAYEE")
            detalii = gaseste("DESCRIERE", "DETALII TRANZACTIE", "DETALII", "EXPLICATII", "DESCRIPTION", "DETAILS", "REFERINTA PLATII")
            referinta = gaseste("REFERINTA", "REFERINTA TRANZACTIEI", "NR REFERINTA", "NUMAR REFERINTA", "REFERENCE", "TRANSACTION ID", "ID TRANZACTIE", "ID")
            stare = gaseste("STATE", "STARE", "STATUS"); comision = gaseste("FEE", "COMISION")
        }
    }
    /// Sumă cu semn, în oricare scriere: -1.234,56 / 1,234.56 / 1 234,56 RON.
    static func suma(_ s: String) -> Bani? {
        let minus = s.contains("-") || s.contains("−") || (s.first == "(" && s.last == ")")
        guard let b = Bani(text: String(s.filter { ($0.isASCII && $0.isNumber) || $0 == "," || $0 == "." })) else { return nil }
        return minus ? -b : b
    }
    private static func csv(_ text: String) throws(EroareExtras) -> [LinieExtras] {
        for separator in [";", ",", "\t", "|"] as [Character] {
            let r = randuriCSV(text.first == "\u{FEFF}" ? String(text.dropFirst()) : text, separator)
            // Multe bănci pun înaintea tabelului numele, IBAN-ul și perioada.
            guard let k = r.prefix(40).firstIndex(where: { $0.count >= 3 && Coloane($0).valide }) else { continue }
            let c = Coloane(r[k])
            var l: [LinieExtras] = []
            for x in r[(k + 1)...] {
                func v(_ i: Int?) -> String { i.flatMap { $0 < x.count ? x[$0] : nil } ?? "" }
                guard let d = BonCitit.data(BonCitit.simplu(v(c.data))) else { continue }
                let stare = BonCitit.simplu(v(c.stare))
                if ["PENDING", "DECLINED", "REVERTED", "FAILED", "IN ASTEPTARE", "RESPINS"].contains(where: stare.contains) { continue }
                var s: Bani
                if let dt = c.debit, let ct = c.credit {
                    let deb = suma(v(dt)) ?? .zero, cre = suma(v(ct)) ?? .zero
                    s = Bani(abs(cre.valoare)) - Bani(abs(deb.valoare))
                } else {
                    guard let a = suma(v(c.suma)) else { continue }
                    s = a
                    if c.sens != nil, BonCitit.simplu(v(c.sens)).hasPrefix("D") { s = Bani(-abs(a.valoare)) }
                }
                let m = v(c.moneda).isEmpty ? "RON" : v(c.moneda).uppercased()
                if s != .zero { l.append(LinieExtras(data: d, suma: s, moneda: m, partener: v(c.partener), detalii: v(c.detalii), referinta: v(c.referinta))) }
                // Unele bănci trec comisionul pe același rând cu plata.
                if c.debit == nil, let f = suma(v(c.comision)), f != .zero {
                    l.append(LinieExtras(data: d, suma: Bani(-abs(f.valoare)), moneda: m, partener: "", detalii: "Comision bancar", referinta: v(c.referinta)))
                }
            }
            return l
        }
        throw .formatNecunoscut
    }
}

/// O mișcare din extras, cu ce credem că este. Utilizatorul confirmă sau schimbă.
public struct PropunereExtras: Identifiable, Equatable, Sendable {
    public enum Stare: Equatable, Sendable { case noua, inRegistru, seamana, lunaInchisa, valuta(String) }
    public let id: String, linie: LinieExtras
    public let stare: Stare
    public var categorie: Categorie, origine: Origine, esteVenit: Bool
    /// Partea folosită în activitate, la categoriile care o cer.
    public var procent = 100
    /// Știm ce e (regulă clară sau același partener ca data trecută), deci poate fi bifată din start.
    public let sigura: Bool
    /// Factura din Oblio plătită prin încasarea asta.
    public var factura: FacturaDeIncasat?
    /// Intră în registru cu numărul facturii și se marchează încasată în Oblio.
    public var seLeaga: Bool { factura.map { !estePlata && esteVenit && linie.suma <= $0.rest } ?? false }
    public var estePlata: Bool { linie.suma < .zero }
    public var sePoateAlege: Bool { stare == .noua || stare == .seamana }
    public var nume: String { linie.partener.isEmpty ? (linie.detalii.isEmpty ? "Fără detalii" : String(linie.detalii.prefix(60))) : linie.partener }
}

public enum ReguliExtras {
    private static let cunoscute: [(Categorie, Origine, [String])] = [
        (.taxePlatite, .romania, ["TREZORER", "ANAF", "BUGETUL DE STAT", "CONTUL UNIC", "GHISEUL"]),
        (.comisioane, .romania, ["COMISION", "TAXA ADMINISTRARE", "ADMINISTRARE CONT", "ABONAMENT CONT", "COST SMS"]),
        (.retragere, .romania, ["RETRAGERE NUMERAR", "RETRAGERE ATM", "ATM", "CASH WITHDRAWAL"]),
        (.auto, .romania, ["OMV", "PETROM", "LUKOIL", "ROMPETROL", "MOL ROMANIA", "SOCAR"]),
        (.telefon, .romania, ["ORANGE", "VODAFONE", "DIGI", "RCS RDS", "RCS & RDS", "TELEKOM"]),
        (.utilitati, .romania, ["ELECTRICA", "ENGIE", "E.ON", "HIDROELECTRICA", "PPC ENERGIE"]),
        (.publicitate, .ue, ["GOOGLE ADS", "FACEBK", "META PLATFORMS", "FACEBOOK"]),
        (.software, .ue, ["ANTHROPIC", "CLAUDE.AI", "OPENAI", "GOOGLE WORKSPACE", "GOOGLE CLOUD", "ADOBE", "MICROSOFT"]),
        (.software, .afaraUE, ["GITHUB", "VERCEL", "SUPABASE"]),
        (.software, .romania, ["OBLIO", "SMARTBILL"]),
        (.deplasari, .romania, ["CFR CALATORI", "TAROM", "STB", "METROREX"]),
    ]

    static func potrivire(_ text: String) -> (Categorie, Origine)? {
        let cuvinte = " " + BonCitit.simplu(text).split { !$0.isLetter && !$0.isNumber && $0 != "." && $0 != "&" }.joined(separator: " ")
        // La început de cuvânt, ca „ATM” să nu se potrivească în interiorul altuia.
        return cunoscute.first { r in r.2.contains { cuvinte.contains(" " + $0) } }.map { ($0.0, $0.1) }
    }
    static func cheieNume(_ s: String) -> String {
        BonCitit.simplu(s).split { !$0.isLetter && !$0.isNumber }.map(String.init)
            .filter { !["SRL", "SA", "PFA", "II", "IF", "S", "R", "L", "A", "SC", "LTD", "LIMITED"].contains($0) }.joined(separator: " ")
    }

    public static func propuneri(_ linii: [LinieExtras], evidenta e: Evidenta, deIncasat: [FacturaDeIncasat] = []) -> [PropunereExtras] {
        var platite = Set<String>()
        let ops = e.registru.operatiuni.filter { $0.storneaza == nil && !e.registru.esteStornata($0.id) }
        let titular = Set(cheieNume(e.nume).split(separator: " "))
        var folosite = Set<Int>(), aparitii: [String: Int] = [:]
        let cuId = linii.sorted { ($0.data, $0.text, $0.suma) < ($1.data, $1.text, $1.suma) }.map { l in
            let baza = "banca:\(l.data.iso):\(l.suma.valoare):" + (l.referinta.isEmpty ? amprenta(l.text) : amprenta(l.referinta))
            aparitii[baza, default: 0] += 1
            return (aparitii[baza]! == 1 ? baza : "\(baza)#\(aparitii[baza]!)", l)
        }
        let actuale = Set(cuId.map(\.0)), scriseDeMana = ops.filter { $0.sursa == nil }.map { ($0, numarul($0.document), cheieNume($0.explicatie)) }
        return cuId.map { id, l in
            let plata = l.suma < .zero, suma = Bani(abs(l.suma.valoare)), nume = cheieNume(l.partener.isEmpty ? l.detalii : l.partener)
            /// Scrisă deja de mână, cu ziua facturii, iar banca a plătit-o mai târziu.
            func scrisa() -> Operatiune? {
                let parti = cuvinte(l.detalii + " " + l.referinta)
                return scriseDeMana.filter { o, nr, cine in
                    let z = l.data.numar - o.data.numar
                    guard o.fel.esteIncasare != plata, o.suma == suma, !folosite.contains(o.id) else { return false }
                    return nr.map { abs(z) <= 366 && parti.contains($0) } == true || plata && (-5...31).contains(z) && nume.count >= 3 && cine == nume
                }.map(\.0).min { abs($0.data.numar - l.data.numar) < abs($1.data.numar - l.data.numar) }
            }

            let stare: PropunereExtras.Stare
            if let o = ops.first(where: { $0.sursa == id }) { folosite.insert(o.id); stare = .inRegistru }
            else if !["RON", "LEI"].contains(l.moneda) { stare = .valuta(l.moneda) }
            else if e.registru.esteInchisa(an: l.data.an, luna: l.data.luna) { stare = .lunaInchisa }
            else if let o = scrisa() ?? ops.filter({ $0.fel.esteIncasare != plata && $0.suma == suma && !folosite.contains($0.id) && !actuale.contains($0.sursa ?? "") && abs($0.data.numar - l.data.numar) <= 5 })
                .min(by: { abs($0.data.numar - l.data.numar) < abs($1.data.numar - l.data.numar) }) { folosite.insert(o.id); stare = .seamana }
            else { stare = .noua }

            // Ce a ales utilizatorul data trecută pentru același partener bate orice regulă.
            let trecut = nume.count < 3 ? nil : ops.last { $0.fel.esteIncasare != plata && cheieNume($0.explicatie) == nume }
            let propriu = titular.count >= 2 && titular.isSubset(of: Set(cheieNume(l.partener).split(separator: " ")))
            var p = PropunereExtras(id: id, linie: l, stare: stare, categorie: .altele, origine: .romania, esteVenit: true, sigura: false)
            if stare == .noua, let f = PotrivireFacturi.gaseste(l, deIncasat, folosite: platite) {
                platite.insert(f.id); p = .init(id: id, linie: l, stare: stare, categorie: .altele, origine: .romania, esteVenit: true, sigura: true); p.factura = f
            }
            else if let o = trecut {
                p = .init(id: id, linie: l, stare: stare, categorie: o.categorie ?? .altele, origine: o.origine, esteVenit: o.fel != .incasareNeimpozabila, sigura: true)
                if case .cheltuiala(.parteActivitate(let x)) = o.fel { p.procent = x }
            }
            else if propriu { p = .init(id: id, linie: l, stare: stare, categorie: .retragere, origine: .romania, esteVenit: false, sigura: true) }
            else if plata, let (c, o) = potrivire(l.text) { p = .init(id: id, linie: l, stare: stare, categorie: c, origine: o, esteVenit: true, sigura: true) }
            return p
        }
    }

    /// Numărul unui document, doar litere și cifre; `nil` dacă e prea scurt ca să îl recunoști într-un text.
    private static func numarul(_ document: String) -> String? { let n = BonCitit.simplu(document).filter { $0.isLetter || $0.isNumber }; return n.count >= 3 && n.contains(where: \.isNumber) ? n : nil }
    /// Cuvintele unui text, singure și lipite câte două sau trei: „factura FF 77” îl are și pe „FF77”.
    private static func cuvinte(_ s: String) -> Set<String> {
        let b = BonCitit.simplu(s).split { !$0.isLetter && !$0.isNumber }
        return Set(b.indices.flatMap { i in (1...3).filter { i + $0 <= b.count }.map { b[i..<i + $0].joined() } })
    }
    /// FNV-1a: aceeași valoare la fiecare rulare, spre deosebire de Hasher.
    static func amprenta(_ s: String) -> String {
        String(BonCitit.simplu(s).utf8.reduce(UInt64(0xcbf29ce484222325)) { ($0 ^ UInt64($1)) &* 0x100000001b3 }, radix: 36)
    }
}

extension Evidenta {
    /// Scrie în registru mișcările alese. Dacă una nu se poate scrie, evidența rămâne neschimbată.
    public mutating func importaExtras(_ alese: [PropunereExtras]) throws(EroareRegistru) {
        var e = self
        for p in alese where p.sePoateAlege {
            guard !e.registru.operatiuni.contains(where: { $0.sursa == p.id && !e.registru.esteStornata($0.id) }) else { continue }
            let l = p.linie, doc = "Extras \(l.data.luna < 10 ? "0" : "")\(l.data.luna).\(l.data.an)", suma = Bani(abs(l.suma.valoare))
            if p.estePlata { try e.plata(data: l.data, document: doc, explicatie: p.nume, suma: suma, mod: .banca, categorie: p.categorie, procent: p.categorie.cereProcent ? p.procent : 100, origine: p.origine, sursa: p.id) }
            else if p.seLeaga, let f = p.factura { try e.incasare(data: l.data, document: f.document, explicatie: f.client.isEmpty ? p.nume : f.client, suma: suma, mod: .banca, esteVenit: true, sursa: p.id) }
            else { try e.incasare(data: l.data, document: doc, explicatie: p.nume, suma: suma, mod: .banca, esteVenit: p.esteVenit, sursa: p.id) }
        }
        self = e
    }
}

extension Operatiune {
    /// Plată adusă din extras, pentru care trebuie și factura ca să fie cheltuială.
    public var cereFactura: Bool {
        guard !fel.esteIncasare, storneaza == nil, sursa?.hasPrefix("banca:") == true, document.hasPrefix("Extras ") else { return false }
        return ![.comisioane, .taxePlatite, .retragere, .amenzi].contains(categorie)
    }
}
