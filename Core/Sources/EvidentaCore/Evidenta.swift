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
    // Opționale, ca evidențele salvate de versiunile mai vechi să se poată citi.
    private var locuriDeMunca: [Angajare]?
    private var salariiPeAn: [Int: Bani]?
    private var inventare: [Int: Inventar]?
    private var termeneBifate: Set<String>?
    private var cotaIF: Int?
    private var verificate: Set<String>?
    public var firma: Firma?

    /// Partea ta din venitul întreprinderii familiale, în procente. La PFA și II e mereu 100.
    public var cota: Int {
        get { profil.forma.seImparte ? cotaIF ?? 100 : 100 }
        set { cotaIF = min(100, max(1, newValue)) }
    }
    public func venitNetPropriu(an: Int) -> Bani { situatie(an: an).venitNet.procent(Int64(cota)) }

    public func inventar(an: Int) -> Inventar { inventare?[an] ?? Inventar() }
    public mutating func puneInventar(_ i: Inventar, an: Int) { inventare = inventare ?? [:]; inventare?[an] = i }
    public func esteGata(_ t: Termen) -> Bool { termeneBifate?.contains(t.cheie) ?? false }
    public mutating func bifeaza(_ t: Termen, gata: Bool) {
        termeneBifate = termeneBifate ?? []
        if gata { termeneBifate?.insert(t.cheie) } else { termeneBifate?.remove(t.cheie) }
    }

    /// Un pas dintr-un termen, bifat separat. Stă lângă termenele bifate, cu numărul pasului la capăt: „cheie#0”. La fel ca în Kotlin.
    public func pasGata(_ cheie: String) -> Bool { termeneBifate?.contains(Self.cheiePas(cheie)) ?? false }
    /// Pașii D301 și D390 s-au schimbat, deci au chei noi: o bifă veche nu se potrivește altui pas.
    private static func cheiePas(_ k: String) -> String { k.hasPrefix("d301-") || k.hasPrefix("d390-") ? k.split(separator: "#", omittingEmptySubsequences: false).joined(separator: "#2.") : k }
    public mutating func bifeazaPas(_ cheie: String, gata: Bool) {
        let cheie = Self.cheiePas(cheie)
        termeneBifate = termeneBifate ?? []
        if gata { termeneBifate?.insert(cheie) } else { termeneBifate?.remove(cheie) }
    }
    /// Bifele sunt o mulțime, iar ordinea lor în fișier se schimbă de la o scriere la alta, deci se compară separat.
    func fel() -> (bife: Set<String>, rest: Evidenta) { var e = self; e.termeneBifate = nil; e.verificate = nil; return ((termeneBifate ?? []).union((verificate ?? []).map { "v|" + $0 }), e) }

    /// Ce a spus omul că e bine, ca verificarea să nu mai întrebe.
    public func eVerificat(_ cheie: String) -> Bool { verificate?.contains(cheie) ?? false }
    var cheiVerificate: Set<String> { verificate ?? [] }
    public mutating func marcheazaVerificat(_ cheie: String) { verificate = (verificate ?? []).union([cheie]) }
    public mutating func redeschideLuna(an: Int, luna: Int) { registru.redeschideLuna(an: an, luna: luna) }
    public mutating func mutaZiua(_ id: Int, _ z: Zi) throws(EroareRegistru) {
        try registru.mutaZiua(id, z)
        mijloaceFixe = mijloaceFixe.map { $0.operatiune == id ? MijlocFix(denumire: $0.denumire, valoare: $0.valoare, pusInFunctiune: z, luni: $0.luni, operatiune: id) : $0 }
    }

    public var angajari: [Angajare] {
        get { locuriDeMunca ?? [] }
        set { locuriDeMunca = newValue }
    }
    /// Salariile din anul dat: din locurile de muncă sau, dacă nu sunt trecute, totalul scris de mână.
    public func salarii(an: Int) -> Bani {
        if !angajari.isEmpty { return angajari.reduce(.zero) { $0 + $1.total(an: an) } }
        // Versiunile vechi salvau un singur total, scris pentru 2026 sau înainte.
        return salariiPeAn?[an] ?? (an <= 2026 ? persoana.salarii : .zero)
    }
    public mutating func puneSalarii(_ b: Bani, an: Int) {
        salariiPeAn = salariiPeAn ?? [:]
        salariiPeAn?[an] = b
    }

    public init(nume: String, profil: Profil) { self.nume = nume; self.profil = profil }

    @discardableResult
    public mutating func incasare(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                  esteVenit: Bool = true, sursa: String? = nil) throws(EroareRegistru) -> Int {
        try registru.adauga(data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                            fel: esteVenit ? .venit : .incasareNeimpozabila, sursa: sursa)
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
                               luniAmortizare: Int = 36, sursa: String? = nil,
                               valuta: Valuta? = nil, tvaFactura: Bani? = nil, dataFactura: Zi? = nil) throws(EroareRegistru) -> Int {
        let id = try registru.adauga(data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                                     fel: categorie.fel(suma: suma, procent: procent, autoExclusiv: autoExclusiv),
                                     categorie: categorie, origine: origine, sursa: sursa, valuta: valuta, tvaFactura: tvaFactura, dataFactura: dataFactura)
        amortizeaza(id, categorie, explicatie, suma, data, luniAmortizare)
        return id
    }
    public mutating func modificaIncasare(_ id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod,
                                          esteVenit: Bool) throws(EroareRegistru) {
        try registru.modifica(id, data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                              fel: esteVenit ? .venit : .incasareNeimpozabila)
        mijloaceFixe.removeAll { $0.operatiune == id }
    }
    /// Valuta, TVA-ul și data facturii se dau și aici: fără ele, cele vechi se șterg. Alegerea pentru D301 rămâne.
    public mutating func modificaPlata(_ id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, categorie: Categorie,
                                       procent: Int = 100, autoExclusiv: Bool = false, origine: Origine = .romania,
                                       luniAmortizare: Int = 36, valuta: Valuta? = nil, tvaFactura: Bani? = nil, dataFactura: Zi? = nil) throws(EroareRegistru) {
        try registru.modifica(id, data: data, document: document, explicatie: explicatie, suma: suma, mod: mod,
                              fel: categorie.fel(suma: suma, procent: procent, autoExclusiv: autoExclusiv), categorie: categorie, origine: origine,
                              valuta: valuta, tvaFactura: tvaFactura, dataFactura: dataFactura)
        mijloaceFixe.removeAll { $0.operatiune == id }
        amortizeaza(id, categorie, explicatie, suma, data, luniAmortizare)
    }
    /// Ce sumă treci în D301 și D390 pentru facturile care au deja TVA.
    public mutating func alegeTVA(_ ids: [Int], inBaza: Bool?) throws(EroareRegistru) { try registru.alegeTVA(ids, inBaza: inBaza) }
    public mutating func sterge(_ id: Int) throws(EroareRegistru) {
        try registru.sterge(id)
        mijloaceFixe.removeAll { $0.operatiune == id }
    }
    private mutating func amortizeaza(_ id: Int, _ c: Categorie, _ denumire: String, _ suma: Bani, _ data: Zi, _ luni: Int) {
        guard c == .echipament, suma >= Praguri.mijlocFix else { return }
        mijloaceFixe.append(MijlocFix(denumire: denumire, valoare: suma, pusInFunctiune: data, luni: max(1, luni), operatiune: id))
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
        var persoana = persoana
        persoana.salarii = salarii(an: an)
        switch profil.regim {
        case .real: return CalculTaxe.sistemReal(net: venitNetPropriu(an: an), pierderi: pierderi, persoana: persoana, reguli: reguli)
        case .norma: return norme[an].map { CalculTaxe.norma(ajustata: $0, persoana: persoana, reguli: reguli) }
        }
    }
    public func termene(anVenit an: Int) -> [Termen] {
        Termene.pentru(profil, anVenit: an, achizitii: deDeclarat.map { AchizitieExterna(data: $0.ziuaTVA, dinUE: $0.origine == .ue) })
    }
    /// Ce arată listele de termene și Acasă: întâi cele trecute și nebifate, apoi tot ce urmează. D301 și D390 mai stau 180 de zile.
    /// Inventarul se face cu extrasul din 31 decembrie, deci după Anul Nou; rămâne până la Declarația unică a anului lui.
    public func termeneDeAratat(azi: Zi) -> [Termen] {
        let toate = (termene(anVenit: azi.an - 1) + termene(anVenit: azi.an)).sorted { $0.data < $1.data }
        func inca(_ t: Termen) -> Bool {
            if t.fel == .inventar { return azi <= Termene.d212(t.data.an) && registru.operatiuni.contains { $0.data.an <= t.data.an } }
            return t.pasiTVA != nil && azi.numar - t.data.numar <= Self.zileTrecute
        }
        return toate.filter { $0.data < azi && !esteGata($0) && inca($0) } + toate.filter { $0.data >= azi }
    }
    private static let zileTrecute = 180
    /// Se închide doar o lună încheiată: în cea de acum încă se adaugă, iar după închidere nu ar mai fi nicio zi bună.
    public func sePoateInchide(an: Int, luna: Int, azi: Zi) -> Bool { (an, luna) < (azi.an, azi.luna) && !registru.esteInchisa(an: an, luna: luna) }
    /// O copie pusă în locul evidenței de acum: numerele merg mai departe de la cel mai mare folosit, ca documentul unei operațiuni dispărute să nu ajungă la una nouă.
    public mutating func puneInLocul(_ e: Evidenta) { registru.numereDupa(e.registru) }
    /// Serviciile din străinătate, fără cele stornate.
    var deDeclarat: [Operatiune] { registru.operatiuni.filter { $0.intraInD301 && !registru.esteStornata($0.id) } }
}
