public enum Mod: String, Codable, Sendable { case numerar, banca }

public enum FelOperatiune: Codable, Sendable, Equatable {
    case venit
    /// Aport propriu, împrumut primit: intră în registru, dar nu e venit.
    case incasareNeimpozabila
    case cheltuiala(Deducere)
    /// Retragere personală, rată de credit, achiziție de mijloc fix: plată fără deducere directă.
    case plataNedeductibila
    public var esteIncasare: Bool { self == .venit || self == .incasareNeimpozabila }
}

/// Regula de deducere, CF art. 68.
public enum Deducere: Codable, Sendable, Equatable {
    case integral
    case parteActivitate(procent: Int)
    case autoMixt        // 50%
    case protocolLimitat        // în limita a 2%, calculată anual
}

public struct Operatiune: Codable, Sendable, Equatable, Identifiable {
    public let id: Int
    public let data: Zi
    public let document: String
    public let explicatie: String
    public let suma: Bani          // negativă doar la stornare
    public let mod: Mod
    public let fel: FelOperatiune
    public let categorie: Categorie?
    /// Serviciu cumpărat din străinătate (intră în D301 și, dacă e din UE, în D390).
    public let origine: Origine
    public let storneaza: Int?
    /// Cheia din aplicația de unde a fost importată.
    public let sursa: String?
}

public enum Origine: String, Codable, Sendable, CaseIterable { case romania, ue, afaraUE }

public enum EroareRegistru: Error, Equatable {
    case sumaInvalida, documentLipsa, procentInvalid, lunaInchisa, operatiuneInexistenta, dejaStornata
}

public struct Total: Equatable, Sendable {
    public var numerar = Bani.zero, banca = Bani.zero
    public var suma: Bani { numerar + banca }
    mutating func adauga(_ b: Bani, _ m: Mod) { if m == .numerar { numerar += b } else { banca += b } }
}

/// Registrul-jurnal de încasări și plăți. Operațiunile nu se modifică și nu se șterg; se corectează prin stornare.
public struct Registru: Codable, Sendable {
    public private(set) var operatiuni: [Operatiune] = []
    /// Ultima lună închisă, ca an * 12 + (luna - 1).
    private var inchisPana: Int?
    public init() {}

    public func esteInchisa(an: Int, luna: Int) -> Bool { inchisPana.map { an * 12 + luna - 1 <= $0 } ?? false }
    public mutating func inchideLuna(an: Int, luna: Int) { inchisPana = max(inchisPana ?? 0, an * 12 + luna - 1) }

    @discardableResult
    public mutating func adauga(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                fel: FelOperatiune, categorie: Categorie? = nil, origine: Origine = .romania, sursa: String? = nil) throws(EroareRegistru) -> Int {
        guard suma > .zero else { throw .sumaInvalida }
        guard document.contains(where: { !$0.isWhitespace }) else { throw .documentLipsa }
        if case .cheltuiala(.parteActivitate(let p)) = fel, !(0...100).contains(p) { throw .procentInvalid }
        return try scrie(data, document, explicatie, suma, mod, fel, categorie, origine, nil, sursa)
    }

    /// Anulează o operațiune printr-o înregistrare cu minus, la data corecției.
    @discardableResult
    public mutating func storneaza(_ id: Int, data: Zi, motiv: String) throws(EroareRegistru) -> Int {
        guard let o = operatiuni.first(where: { $0.id == id }), o.storneaza == nil else { throw .operatiuneInexistenta }
        guard !operatiuni.contains(where: { $0.storneaza == id }) else { throw .dejaStornata }
        return try scrie(data, o.document, "Stornare nr. \(id): \(motiv)", -o.suma, o.mod, o.fel, o.categorie, o.origine, id, nil)
    }

    private mutating func scrie(_ d: Zi, _ doc: String, _ e: String, _ s: Bani, _ m: Mod, _ f: FelOperatiune,
                                _ c: Categorie?, _ og: Origine, _ st: Int?, _ sursa: String?) throws(EroareRegistru) -> Int {
        guard !esteInchisa(an: d.an, luna: d.luna) else { throw .lunaInchisa }
        let id = operatiuni.count + 1
        operatiuni.append(Operatiune(id: id, data: d, document: doc, explicatie: e, suma: s, mod: m, fel: f, categorie: c, origine: og, storneaza: st, sursa: sursa))
        return id
    }

    public func esteStornata(_ id: Int) -> Bool { operatiuni.contains { $0.storneaza == id } }

    public func cronologic(an: Int, luna: Int? = nil) -> [Operatiune] {
        operatiuni.filter { $0.data.an == an && (luna == nil || $0.data.luna == luna) }
            .sorted { ($0.data, $0.id) < ($1.data, $1.id) }
    }
    public func totaluri(an: Int, luna: Int? = nil) -> (incasari: Total, plati: Total) {
        var i = Total(), p = Total()
        for o in cronologic(an: an, luna: luna) {
            if o.fel.esteIncasare { i.adauga(o.suma, o.mod) } else { p.adauga(o.suma, o.mod) }
        }
        return (i, p)
    }

    /// Coloanele cerute de OMFP 170/2015 (cod 14-1-1/b), separate prin punct și virgulă.
    public func csv(an: Int, luna: Int) -> String {
        func c(_ s: String) -> String {
            // Un text care începe cu = + - @ ar fi executat ca formulă la deschiderea în Excel.
            let t = s.first.map { "=+-@\t\r".contains($0) } == true ? "'" + s : s
            return "\"" + t.split(separator: "\"", omittingEmptySubsequences: false).joined(separator: "\"\"") + "\""
        }
        var r = ["Nr. crt.;Data;Document;Explicații;Încasări numerar;Încasări bancă;Plăți numerar;Plăți bancă"]
        for (n, o) in cronologic(an: an, luna: luna).enumerated() {
            var s = ["", "", "", ""]
            s[(o.fel.esteIncasare ? 0 : 2) + (o.mod == .numerar ? 0 : 1)] = o.suma.text
            r.append("\(n + 1);\(o.data.iso);\(c(o.document));\(c(o.explicatie));" + s.joined(separator: ";"))
        }
        let t = totaluri(an: an, luna: luna)
        r.append(";;;Total;\(t.incasari.numerar.text);\(t.incasari.banca.text);\(t.plati.numerar.text);\(t.plati.banca.text)")
        return r.joined(separator: "\r\n") + "\r\n"
    }
}

/// Mijloc fix cu amortizare liniară, începând cu luna următoare punerii în funcțiune.
public struct MijlocFix: Codable, Sendable {
    public let denumire: String, valoare: Bani, pusInFunctiune: Zi, luni: Int
    /// Plata din registru; dacă e stornată, mijlocul fix nu se mai amortizează.
    public let operatiune: Int?
    public init(denumire: String, valoare: Bani, pusInFunctiune: Zi, luni: Int, operatiune: Int? = nil) {
        precondition(luni > 0)
        self.denumire = denumire; self.valoare = valoare; self.pusInFunctiune = pusInFunctiune; self.luni = luni; self.operatiune = operatiune
    }
    public func amortizare(an: Int) -> Bani {
        // Diferență de valori cumulate, ca suma tuturor anilor să dea exact valoarea de intrare.
        func cumulat(_ sfarsitAn: Int) -> Bani {
            let trecute = (sfarsitAn - pusInFunctiune.an) * 12 + 12 - pusInFunctiune.luna
            return valoare.ori(Int64(min(max(trecute, 0), luni)), din: Int64(luni))
        }
        return cumulat(an) - cumulat(an - 1)
    }
}

public struct SituatieAnuala: Equatable, Sendable {
    public var venitBrut = Bani.zero, cheltuieliDeductibile = Bani.zero
    /// Plăți care nu reduc venitul: nedeductibile, plus partea personală sau peste limită din celelalte.
    public var platiNescazute = Bani.zero
    public var protocolCheltuit = Bani.zero, protocolDedus = Bani.zero, amortizare = Bani.zero
    public var venitNet: Bani { venitBrut - cheltuieliDeductibile }

    public init(_ registru: Registru, mijloaceFixe: [MijlocFix] = [], an: Int) {
        var plati = Bani.zero
        for o in registru.cronologic(an: an) {
            if !o.fel.esteIncasare { plati += o.suma }
            switch o.fel {
            case .venit: venitBrut += o.suma
            case .cheltuiala(.integral): cheltuieliDeductibile += o.suma
            case .cheltuiala(.parteActivitate(let p)): cheltuieliDeductibile += o.suma.procent(Int64(p))
            case .cheltuiala(.autoMixt): cheltuieliDeductibile += o.suma.procent(50)
            case .cheltuiala(.protocolLimitat): protocolCheltuit += o.suma
            case .incasareNeimpozabila, .plataNedeductibila: break
            }
        }
        amortizare = mijloaceFixe.reduce(.zero) { $0 + $1.amortizare(an: an) }
        cheltuieliDeductibile += amortizare
        protocolDedus = max(.zero, min(protocolCheltuit, (venitBrut - cheltuieliDeductibile).procent(2)))
        cheltuieliDeductibile += protocolDedus
        platiNescazute = plati - (cheltuieliDeductibile - amortizare)
    }
}
