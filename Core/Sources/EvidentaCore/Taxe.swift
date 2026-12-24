/// Parametrii fiscali ai unui an de venit. Pragurile folosesc salariul minim de la 1 ianuarie (CF art. 135^1).
public struct ReguliFiscale: Sendable, Equatable {
    public let an: Int
    public let salariuMinim: Bani
    public let plafonCASS: Int64           // în salarii minime
    public let bonificatieProcent: Int64   // reducere la impozit pentru depunere și plată devreme
    public let provizorii: Bool            // true cât timp valorile nu sunt confirmate din textul oficial

    public func salarii(_ n: Int64) -> Bani { Bani(salariuMinim.valoare * n) }

    public static func pentru(_ an: Int) -> ReguliFiscale? {
        switch an {
        case 2025: .init(an: 2025, salariuMinim: .lei(4_050), plafonCASS: 60, bonificatieProcent: 3, provizorii: false)
        case 2026: .init(an: 2026, salariuMinim: .lei(4_050), plafonCASS: 72, bonificatieProcent: 0, provizorii: false)
        case 2027: .init(an: 2027, salariuMinim: .lei(4_325), plafonCASS: 72, bonificatieProcent: 0, provizorii: true)
        default: nil
        }
    }
}

public struct SituatiePersonala: Codable, Equatable, Sendable {
    /// Alte venituri din activități independente (alt PFA, contracte sportive…), cu CASS separat.
    public var alteVenituriIndependente: Bani = .zero
    public var salarii: Bani = .zero
    public var pensionar = false
    /// Asigurat într-un sistem propriu de pensii (de exemplu avocați): nu datorează CAS.
    public var sistemPropriuDePensii = false
    /// CASS datorată deja la cel puțin 6 salarii pentru chirii, dividende etc.
    public var cassPasivLaMinim = false
    /// Elev sau student până în 26 de ani: nu completează CASS până la minim (CF art. 154 alin. (1), art. 174 alin. (7)).
    /// Opțional în fișier, ca evidențele mai vechi să se poată citi.
    private var elev: Bool?
    public var elevSauStudent: Bool { get { elev ?? false } set { elev = newValue } }
    public init() {}
}

/// Un loc de muncă, cu salariul aproximativ pe lună. Contează la CASS minimă (CF art. 174 alin. (7)).
public struct Angajare: Codable, Equatable, Identifiable, Sendable {
    public var id: Int
    public var lunar: Bani
    public var de: Zi
    /// Ultima zi lucrată; `nil` dacă lucrează încă acolo.
    public var pana: Zi?
    public init(id: Int = 0, lunar: Bani, de: Zi, pana: Zi?) { self.id = id; self.lunar = lunar; self.de = de; self.pana = pana }

    /// Cât s-a câștigat în anul dat. Lunile începute se socotesc pe zile.
    public func total(an: Int) -> Bani {
        let sfarsit = min(pana ?? Zi(an, 12, 31), Zi(an, 12, 31)), inceput = max(de, Zi(an, 1, 1))
        guard inceput <= sfarsit else { return .zero }
        return (inceput.luna...sfarsit.luna).reduce(.zero) { t, l in
            let zile = Zi.zileInLuna(an, l)
            let a = l == inceput.luna ? inceput.zi : 1, b = l == sfarsit.luna ? sfarsit.zi : zile
            return t + lunar.ori(Int64(b - a + 1), din: Int64(zile))
        }
    }
}

public struct Pierdere: Codable, Sendable, Equatable {
    public let an: Int
    public let suma: Bani
    public init(an: Int, suma: Bani) { self.an = an; self.suma = suma }
}

public struct RezultatTaxe: Sendable, Equatable {
    public var bazaCAS = Bani.zero, cas = Bani.zero
    public var bazaCASS = Bani.zero, cass = Bani.zero
    /// Diferența până la CASS minimă; se plătește, dar nu se scade la impozit (CF art. 118).
    public var diferentaCASS = Bani.zero
    public var pierdereFolosita = Bani.zero
    public var venitImpozabil = Bani.zero, impozit = Bani.zero, bonificatie = Bani.zero
    public var pierderiRamase: [Pierdere] = []
    public var total: Bani { cas + cass + diferentaCASS + impozit - bonificatie }
}

public enum CalculTaxe {
    /// Sistem real: `net` = venit brut − cheltuieli deductibile; poate fi negativ.
    public static func sistemReal(net: Bani, pierderi: [Pierdere] = [], persoana: SituatiePersonala = .init(),
                                  reguli: ReguliFiscale, cuBonificatie: Bool = false) -> RezultatTaxe {
        var r = RezultatTaxe()
        // Pierderile se reportează 5 ani consecutivi, cele mai vechi primele, în limita a 70% din net.
        var ramase = pierderi.filter { $0.an < reguli.an && $0.an >= reguli.an - 5 }.sorted { $0.an < $1.an }
        guard net > .zero else {
            if net < .zero { ramase.append(Pierdere(an: reguli.an, suma: -net)) }
            r.pierderiRamase = ramase
            return r
        }
        contributii(&r, baza: net, persoana, reguli)

        var limita = net.procent(70)
        ramase = ramase.compactMap { p in
            let folosit = min(p.suma, limita)
            limita -= folosit
            r.pierdereFolosita += folosit
            return p.suma > folosit ? Pierdere(an: p.an, suma: p.suma - folosit) : nil
        }
        r.pierderiRamase = ramase

        let recalculat = net - r.pierdereFolosita
        let total = net + persoana.alteVenituriIndependente
        let casDedus = r.cas.ori(net.valoare, din: total.valoare).rotunjitLaLeu
        r.venitImpozabil = max(.zero, recalculat - casDedus - r.cass)
        impozit(&r, reguli, cuBonificatie)
        return r
    }

    /// Normă de venit: norma deja ajustată cu coeficienți și perioadă. CAS și CASS nu se scad (CF art. 69^2).
    public static func norma(ajustata: Bani, persoana: SituatiePersonala = .init(),
                             reguli: ReguliFiscale, cuBonificatie: Bool = false) -> RezultatTaxe {
        var r = RezultatTaxe()
        guard ajustata > .zero else { return r }
        contributii(&r, baza: ajustata, persoana, reguli)
        r.venitImpozabil = ajustata
        impozit(&r, reguli, cuBonificatie)
        return r
    }

    private static func impozit(_ r: inout RezultatTaxe, _ reguli: ReguliFiscale, _ bonus: Bool) {
        r.impozit = r.venitImpozabil.procent(10).rotunjitLaLeu
        if bonus { r.bonificatie = r.impozit.procent(reguli.bonificatieProcent).rotunjitLaLeu }
    }

    private static func contributii(_ r: inout RezultatTaxe, baza: Bani, _ p: SituatiePersonala, _ reguli: ReguliFiscale) {
        let total = baza + p.alteVenituriIndependente
        if !p.pensionar && !p.sistemPropriuDePensii {
            r.bazaCAS = total >= reguli.salarii(24) ? reguli.salarii(24) : total >= reguli.salarii(12) ? reguli.salarii(12) : .zero
            r.cas = r.bazaCAS.procent(25).rotunjitLaLeu
        }
        // La mai multe activități, plafonul se aplică pe total și partea acestei activități e proporțională.
        let bazaTotala = min(total, reguli.salarii(reguli.plafonCASS))
        r.bazaCASS = bazaTotala.ori(baza.valoare, din: total.valoare)
        r.cass = r.bazaCASS.procent(10).rotunjitLaLeu
        let minim = reguli.salarii(6)
        if total < minim && p.salarii < minim && !p.pensionar && !p.cassPasivLaMinim && !p.elevSauStudent {
            // Scădere din minimul întreg, ca rotunjirea să nu mute totalul cu un leu.
            r.diferentaCASS = minim.procent(10).rotunjitLaLeu - total.procent(10).rotunjitLaLeu
        }
    }
}
