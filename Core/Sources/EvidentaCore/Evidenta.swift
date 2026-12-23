/// Tot ce salvează aplicația, într-un singur document.
public struct Evidenta: Codable, Sendable {
    public private(set) var versiune = 1
    public var nume: String
    public var profil: Profil
    public var persoana = SituatiePersonala()
    /// Norma anuală ajustată, pe an de venit.
    public var norme: [Int: Bani] = [:]
    public var pierderi: [Pierdere] = []
    public private(set) var registru = Registru()
    public private(set) var mijloaceFixe: [MijlocFix] = []
    public var blocare = false

    public init(nume: String, profil: Profil) { self.nume = nume; self.profil = profil }

    @discardableResult
    public mutating func incasare(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                  esteVenit: Bool = true) throws(EroareRegistru) -> Int {
        try registru.adauga(data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                            fel: esteVenit ? .venit : .incasareNeimpozabila)
    }
    /// Importă încasările alese. Dacă una nu se poate scrie, evidența rămâne neschimbată.
    public mutating func importa(_ propuneri: [PropunereImport]) throws(EroareRegistru) {
        var r = registru
        for p in propuneri where p.sePoateAlege {
            guard !r.operatiuni.contains(where: { $0.sursa == p.id && !r.esteStornata($0.id) }) else { continue }
            try r.adauga(data: p.data, document: p.document, explicatie: p.client, suma: p.suma, mod: p.mod, fel: .venit, sursa: p.id)
        }
        registru = r
    }
    @discardableResult
    public mutating func plata(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, categorie: Categorie,
                               procent: Int = 100, autoExclusiv: Bool = false, origine: Origine = .romania,
                               luniAmortizare: Int = 36) throws(EroareRegistru) -> Int {
        let id = try registru.adauga(data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                                     fel: categorie.fel(suma: suma, procent: procent, autoExclusiv: autoExclusiv),
                                     categorie: categorie, origine: origine)
        if categorie == .echipament, suma >= Praguri.mijlocFix {
            mijloaceFixe.append(MijlocFix(denumire: explicatie, valoare: suma, pusInFunctiune: data, luni: max(1, luniAmortizare), operatiune: id))
        }
        return id
    }
    @discardableResult
    public mutating func storneaza(_ id: Int, data: Zi, motiv: String) throws(EroareRegistru) -> Int {
        try registru.storneaza(id, data: data, motiv: motiv)
    }
    public mutating func inchideLuna(an: Int, luna: Int) { registru.inchideLuna(an: an, luna: luna) }

    public func situatie(an: Int) -> SituatieAnuala {
        SituatieAnuala(registru, mijloaceFixe: mijloaceFixe.filter { m in m.operatiune.map { !registru.esteStornata($0) } ?? true }, an: an)
    }
    /// `nil` dacă nu avem regulile anului sau, la normă, lipsește norma.
    public func taxe(an: Int) -> RezultatTaxe? {
        guard let reguli = ReguliFiscale.pentru(an) else { return nil }
        switch profil.regim {
        case .real: return CalculTaxe.sistemReal(net: situatie(an: an).venitNet, pierderi: pierderi, persoana: persoana, reguli: reguli)
        case .norma: return norme[an].map { CalculTaxe.norma(ajustata: $0, persoana: persoana, reguli: reguli) }
        }
    }
    public func termene(anVenit an: Int) -> [Termen] {
        let a = registru.cronologic(an: an).filter { $0.origine != .romania && $0.storneaza == nil && !registru.esteStornata($0.id) }
        return Termene.pentru(profil, anVenit: an, achizitii: a.map { AchizitieExterna(data: $0.data, dinUE: $0.origine == .ue) })
    }
}
