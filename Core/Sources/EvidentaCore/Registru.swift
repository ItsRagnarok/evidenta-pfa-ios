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
    /// Suma de pe factura din străinătate, în moneda ei, cu cursul. Lipsește la plățile vechi și la cele în lei.
    public let valuta: Valuta?
    /// Cât din sumă, în lei, e TVA pus de furnizorul din străinătate.
    public let tvaFactura: Bani?
    /// Data de pe factura din străinătate. Lipsește când e chiar ziua plății.
    public let dataFactura: Zi?
    /// Ce treci în D301 când factura are deja TVA: `true` toată factura, `false` fără TVA-ul ei. Lipsește până alege omul.
    public internal(set) var tvaInBaza: Bool?
}

extension Operatiune {
    public var ziuaFacturii: Zi { dataFactura ?? data }
    /// Ziua după care se iau luna și cursul din D301: factura sau plata, care a fost prima (Codul fiscal, art. 282).
    public var ziuaTVA: Zi { min(ziuaFacturii, data) }
    /// Serviciu plătit unui furnizor din străinătate. Stornarea ei se vede din registru, nu de aici.
    public var intraInD301: Bool { origine != .romania && !fel.esteIncasare && storneaza == nil && categorie?.eProdus != true }
    /// Până când se depune D301 pentru ea; `nil` dacă nu intră.
    public var termenD301: Zi? { intraInD301 ? Termene.tva(ziuaTVA) : nil }
    /// TVA-ul furnizorului în moneda facturii; `nil` dacă nu știm moneda sau factura nu are TVA.
    public var tvaInValuta: Bani? {
        guard let v = valuta, v.eBuna, let t = tvaFactura, t > .zero, t < suma else { return nil }
        // La monedele mici, un ban înseamnă mai mulți bani de-ai lor. Dacă o cotă întreagă dă exact TVA-ul în lei, suma ei e cea de pe factură.
        let x = v.suma.ori(t.valoare, din: suma.valoare)
        return (1...27).map { v.suma.ori($0, din: 100 + $0) }.filter { suma.ori($0.valoare, din: v.suma.valoare) == t }.min { abs(($0 - x).valoare) < abs(($1 - x).valoare) } ?? x
    }
}

/// O sumă în altă monedă, doar cu întregi: suma în sutimi, cursul în zecimi de miime de leu pentru `unitati` de valută, ca la BNR.
public struct Valuta: Codable, Sendable, Equatable {
    public let suma: Bani, moneda: String, curs: Int64, unitati: Int64
    public init(suma: Bani, moneda: String, curs: Int64, unitati: Int64 = 1) { self.suma = suma; self.moneda = moneda; self.curs = curs; self.unitati = unitati }
    public var inLei: Bani { suma.ori(curs, din: 10_000 * unitati) }
    /// Cel mult 10% diferență, cât poate face cursul băncii. Altfel ori factura a fost citită greșit, ori s-a plătit altceva.
    public func seamanaCu(_ lei: Bani) -> Bool { abs((lei - inLei).valoare) <= inLei.valoare / 10 }
    /// Valorile au sens; cele dintr-un fișier stricat nu se folosesc.
    public var eBuna: Bool { (1...10_000_000_000_000).contains(suma.valoare) && (1...1_000_000_000).contains(curs) && (1...10_000).contains(unitati) && moneda.contains { !$0.isWhitespace } }
}

extension Operatiune {
    /// Cât se scade direct din plată. Protocolul se calculează pe an, iar amortizarea pe luni, deci aici nu apar.
    public var dedusDirect: Bani {
        switch fel {
        case .cheltuiala(.integral): suma
        case .cheltuiala(.parteActivitate(let p)): suma.procent(Int64(p))
        case .cheltuiala(.autoMixt): suma.procent(50)
        default: .zero
        }
    }
}

public enum Origine: String, Codable, Sendable, CaseIterable { case romania, ue, afaraUE }

public enum EroareRegistru: Error, Equatable {
    case sumaInvalida, documentLipsa, procentInvalid, lunaInchisa, operatiuneInexistenta, dejaStornata, areStornare, tvaInvalid
}

public struct Total: Equatable, Sendable {
    public var numerar = Bani.zero, banca = Bani.zero
    public var suma: Bani { numerar + banca }
    mutating func adauga(_ b: Bani, _ m: Mod) { if m == .numerar { numerar += b } else { banca += b } }
}

/// Registrul-jurnal de încasări și plăți. Cât luna e deschisă, operațiunile se pot modifica sau șterge;
/// după închidere se corectează prin stornare sau deschizând luna din nou.
public struct Registru: Codable, Sendable {
    public private(set) var operatiuni: [Operatiune] = []
    /// Ultima lună închisă, ca an * 12 + (luna - 1).
    private var inchisPana: Int?
    /// Cel mai mare număr folosit vreodată, ca un număr șters să nu fie dat altei operațiuni.
    private var ultimulId: Int?
    public init() {}

    public func esteInchisa(an: Int, luna: Int) -> Bool { inchisPana.map { an * 12 + luna - 1 <= $0 } ?? false }
    public mutating func inchideLuna(an: Int, luna: Int) { inchisPana = max(inchisPana ?? 0, an * 12 + luna - 1) }

    @discardableResult
    public mutating func adauga(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                fel: FelOperatiune, categorie: Categorie? = nil, origine: Origine = .romania, sursa: String? = nil,
                                valuta: Valuta? = nil, tvaFactura: Bani? = nil, dataFactura: Zi? = nil) throws(EroareRegistru) -> Int {
        try Self.verifica(document, suma, fel)
        let f = try Self.factura(origine, suma, valuta, tvaFactura)
        return try scrie(data, document, explicatie, suma, mod, fel, categorie, origine, nil, sursa, f.valuta, f.tva, origine == .romania ? nil : dataFactura)
    }

    /// Valuta și TVA-ul furnizorului se țin doar la ce vine din străinătate. Un TVA de zero e ca și cum nu ar fi.
    private static func factura(_ o: Origine, _ suma: Bani, _ v: Valuta?, _ tva: Bani?) throws(EroareRegistru) -> (valuta: Valuta?, tva: Bani?) {
        guard o != .romania else { return (nil, nil) }
        if let v, !v.eBuna { throw .sumaInvalida }
        if let tva, tva < .zero || tva >= suma { throw .tvaInvalid }
        return (v, tva == .zero ? nil : tva)
    }

    private static func verifica(_ document: String, _ suma: Bani, _ fel: FelOperatiune) throws(EroareRegistru) {
        guard suma > .zero else { throw .sumaInvalida }
        guard document.contains(where: { !$0.isWhitespace }) else { throw .documentLipsa }
        if case .cheltuiala(.parteActivitate(let p)) = fel, !(0...100).contains(p) { throw .procentInvalid }
    }

    mutating func numereDupa(_ r: Registru) { ultimulId = ([ultimulId ?? 0, r.ultimulId ?? 0] + (operatiuni + r.operatiuni).map(\.id)).max() }
    mutating func numereDupa(_ documente: Set<Int>) { if let m = documente.max(), m > max(ultimulId ?? 0, operatiuni.map(\.id).max() ?? 0) { ultimulId = m } }

    /// Se poate modifica: luna e deschisă și operațiunea nu ține de o stornare.
    public func sePoateModifica(_ id: Int) -> Bool {
        operatiuni.contains { $0.id == id && $0.storneaza == nil && !esteInchisa(an: $0.data.an, luna: $0.data.luna) } && !esteStornata(id)
    }
    /// Se poate șterge și o stornare făcută din greșeală, cât luna e deschisă.
    public func sePoateSterge(_ id: Int) -> Bool {
        operatiuni.contains { $0.id == id && !esteInchisa(an: $0.data.an, luna: $0.data.luna) } && !esteStornata(id)
    }

    public mutating func modifica(_ id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                  fel: FelOperatiune, categorie: Categorie? = nil, origine: Origine = .romania,
                                  valuta: Valuta? = nil, tvaFactura: Bani? = nil, dataFactura: Zi? = nil) throws(EroareRegistru) {
        try Self.verifica(document, suma, fel)
        guard let i = operatiuni.firstIndex(where: { $0.id == id && $0.storneaza == nil }) else { throw .operatiuneInexistenta }
        guard !esteStornata(id) else { throw .areStornare }
        let veche = operatiuni[i]
        guard !esteInchisa(an: veche.data.an, luna: veche.data.luna), !esteInchisa(an: data.an, luna: data.luna) else { throw .lunaInchisa }
        let f = try Self.factura(origine, suma, valuta, tvaFactura)
        operatiuni[i] = Operatiune(id: id, data: data, document: document, explicatie: explicatie, suma: suma, mod: mod, fel: fel,
                                   categorie: categorie, origine: origine, storneaza: nil, sursa: veche.sursa, valuta: f.valuta, tvaFactura: f.tva,
                                   dataFactura: origine == .romania || dataFactura == data ? nil : dataFactura, tvaInBaza: f.tva == nil ? nil : veche.tvaInBaza)
    }
    /// Alegerea din D301. Nu schimbă nicio sumă din registru, deci se poate face și după închiderea lunii. `nil`: încă nu a ales.
    public mutating func alegeTVA(_ ids: [Int], inBaza: Bool?) throws(EroareRegistru) {
        for id in ids where !operatiuni.contains(where: { $0.id == id && $0.tvaFactura != nil }) { throw .operatiuneInexistenta }
        for i in operatiuni.indices where ids.contains(operatiuni[i].id) { operatiuni[i].tvaInBaza = inBaza }
    }
    /// Deschide din nou o lună închisă și pe cele de după ea, ca o greșeală să se poată corecta la locul ei.
    public mutating func redeschideLuna(an: Int, luna: Int) { if esteInchisa(an: an, luna: luna) { inchisPana = an * 12 + luna - 2 } }
    /// Schimbă doar ziua. La facturile din străinătate, ziua veche era cea de pe factură, iar D301 se ține după ea.
    public mutating func mutaZiua(_ id: Int, _ z: Zi) throws(EroareRegistru) {
        guard let o = operatiuni.first(where: { $0.id == id }) else { throw .operatiuneInexistenta }
        try modifica(id, data: z, document: o.document, explicatie: o.explicatie, suma: o.suma, mod: o.mod, fel: o.fel, categorie: o.categorie, origine: o.origine,
                     valuta: o.valuta, tvaFactura: o.tvaFactura, dataFactura: o.origine == .romania ? nil : o.ziuaFacturii)
    }
    /// Plata scrisă de mână și cea din extras sunt aceeași: rămâne cea scrisă, cu ziua, suma și cheia din bancă, ca extrasul să n-o mai aducă o dată.
    mutating func uneste(_ banca: Int, in scrisa: Int) throws(EroareRegistru) {
        guard let b = operatiuni.first(where: { $0.id == banca }), let i = operatiuni.firstIndex(where: { $0.id == scrisa }) else { throw .operatiuneInexistenta }
        let s = operatiuni[i]
        guard !esteInchisa(an: s.data.an, luna: s.data.luna) else { throw .lunaInchisa }
        try sterge(banca)
        operatiuni[operatiuni.firstIndex { $0.id == scrisa }!] = Operatiune(id: s.id, data: b.data, document: s.document, explicatie: s.explicatie, suma: b.suma, mod: b.mod, fel: s.fel, categorie: s.categorie, origine: s.origine, storneaza: nil, sursa: b.sursa,
            valuta: s.valuta, tvaFactura: s.tvaFactura.map { $0.ori(b.suma.valoare, din: s.suma.valoare) }, dataFactura: s.origine == .romania || s.ziuaFacturii == b.data ? nil : s.ziuaFacturii, tvaInBaza: s.tvaInBaza)
    }
    public mutating func sterge(_ id: Int) throws(EroareRegistru) {
        guard let i = operatiuni.firstIndex(where: { $0.id == id }) else { throw .operatiuneInexistenta }
        guard !esteStornata(id) else { throw .areStornare }
        guard !esteInchisa(an: operatiuni[i].data.an, luna: operatiuni[i].data.luna) else { throw .lunaInchisa }
        ultimulId = max(ultimulId ?? 0, operatiuni.map(\.id).max() ?? 0)
        operatiuni.remove(at: i)
    }

    /// Anulează o operațiune printr-o înregistrare cu minus, la data corecției.
    @discardableResult
    public mutating func storneaza(_ id: Int, data: Zi, motiv: String) throws(EroareRegistru) -> Int {
        guard let o = operatiuni.first(where: { $0.id == id }), o.storneaza == nil else { throw .operatiuneInexistenta }
        guard !operatiuni.contains(where: { $0.storneaza == id }) else { throw .dejaStornata }
        return try scrie(data, o.document, "Stornare nr. \(id): \(motiv)", -o.suma, o.mod, o.fel, o.categorie, o.origine, id, nil)
    }

    private mutating func scrie(_ d: Zi, _ doc: String, _ e: String, _ s: Bani, _ m: Mod, _ f: FelOperatiune,
                                _ c: Categorie?, _ og: Origine, _ st: Int?, _ sursa: String?,
                                _ v: Valuta? = nil, _ tva: Bani? = nil, _ zf: Zi? = nil) throws(EroareRegistru) -> Int {
        guard !esteInchisa(an: d.an, luna: d.luna) else { throw .lunaInchisa }
        let id = max(ultimulId ?? 0, operatiuni.map(\.id).max() ?? 0) + 1
        operatiuni.append(Operatiune(id: id, data: d, document: doc, explicatie: e, suma: s, mod: m, fel: f, categorie: c, origine: og, storneaza: st, sursa: sursa, valuta: v, tvaFactura: tva,
                                     dataFactura: zf == d ? nil : zf, tvaInBaza: nil))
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
