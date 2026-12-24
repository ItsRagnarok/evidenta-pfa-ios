/// Ce există la 31 decembrie și nu se vede în registrul de încasări și plăți. Restul vine din evidență.
public struct Inventar: Codable, Equatable, Sendable {
    public struct Bun: Codable, Equatable, Identifiable, Sendable {
        public var id: Int, nume: String, valoare: Bani
        public init(id: Int, nume: String, valoare: Bani) { self.id = id; self.nume = nume; self.valoare = valoare }
    }
    public var banca = Bani.zero, numerar = Bani.zero, creante = Bani.zero, datorii = Bani.zero
    public var bunuri: [Bun] = []
    public init() {}
}

public struct RandDocument: Equatable, Sendable {
    public let text: String, valoare: Bani, total: Bool
    init(_ t: String, _ v: Bani, total: Bool = false) { text = t; valoare = v; self.total = total }
}

extension Termen {
    public var cheie: String { "\(fel.rawValue)-\(data.iso)" }
    /// Luna pentru care se depune D301 sau D390: cea dinaintea termenului.
    public var lunaDeclarata: (an: Int, luna: Int) { data.luna == 1 ? (data.an - 1, 12) : (data.an, data.luna - 1) }
}

extension Evidenta {
    /// Rândurile Registrului-inventar (cod 14-1-2/b).
    public func randuriInventar(an: Int) -> [RandDocument] {
        let i = inventar(an: an)
        var r = mijloaceFixe.filter { m in m.pusInFunctiune.an <= an && !(m.operatiune.map { registru.esteStornata($0) } ?? false) }
            .map { RandDocument("Mijloc fix: \($0.denumire)", $0.valoare) }
        r += i.bunuri.filter { !$0.nume.isEmpty }.map { RandDocument("Obiect de inventar: \($0.nume)", $0.valoare) }
        r.append(RandDocument("Disponibil în contul bancar la 31 decembrie", i.banca))
        r.append(RandDocument("Numerar în casă la 31 decembrie", i.numerar))
        if i.creante > .zero { r.append(RandDocument("Creanțe: facturi emise și neîncasate", i.creante)) }
        if i.datorii > .zero { r.append(RandDocument("Datorii: facturi primite și neplătite", i.datorii)) }
        return r
    }

    /// Rândurile Registrului de evidență fiscală (OMFP 3254/2017). La normă se completează doar veniturile.
    public func randuriEvidentaFiscala(an: Int) -> [RandDocument] {
        let s = situatie(an: an)
        var r = [RandDocument("Venit brut din activități independente", s.venitBrut, total: true)]
        guard profil.regim == .real else { return r }
        for c in Categorie.allCases {
            let suma = registru.cronologic(an: an).filter { ($0.categorie ?? .altele) == c }.reduce(Bani.zero) { t, o in
                switch o.fel {
                case .cheltuiala(.integral): t + o.suma
                case .cheltuiala(.parteActivitate(let p)): t + o.suma.procent(Int64(p))
                case .cheltuiala(.autoMixt): t + o.suma.procent(50)
                default: t
                }
            }
            if suma != .zero { r.append(RandDocument(c.nume, suma)) }
        }
        if s.protocolDedus != .zero { r.append(RandDocument("Protocol, în limita a 2%", s.protocolDedus)) }
        if s.amortizare != .zero { r.append(RandDocument("Amortizarea mijloacelor fixe", s.amortizare)) }
        r.append(RandDocument("Total cheltuieli deductibile", s.cheltuieliDeductibile, total: true))
        r.append(RandDocument(s.venitNet < .zero ? "Pierdere netă anuală" : "Venit net anual", Bani(abs(s.venitNet.valoare)), total: true))
        return r
    }

    /// Serviciile din străinătate plătite într-o lună, fără cele stornate.
    public func achizitiiExterne(an: Int, luna: Int, doarUE: Bool = false) -> [Operatiune] {
        registru.cronologic(an: an, luna: luna).filter {
            !$0.fel.esteIncasare && $0.origine != .romania && (!doarUE || $0.origine == .ue) && $0.storneaza == nil && !registru.esteStornata($0.id)
        }
    }
    /// Cât ar trebui să fie în bancă și în casă după registru, de comparat cu extrasul.
    public func soldDinRegistru(pana zi: Zi) -> Total {
        var t = Total()
        for o in registru.operatiuni where o.data <= zi { t.adauga(o.fel.esteIncasare ? o.suma : -o.suma, o.mod) }
        return t
    }

    /// Prima lună cu operațiuni, încheiată și neînchisă încă.
    public func lunaDeInchis(azi: Zi) -> (an: Int, luna: Int)? {
        registru.operatiuni.filter { ($0.data.an, $0.data.luna) < (azi.an, azi.luna) && !registru.esteInchisa(an: $0.data.an, luna: $0.data.luna) }
            .map { ($0.data.an, $0.data.luna) }.min { $0 < $1 }
    }
}
