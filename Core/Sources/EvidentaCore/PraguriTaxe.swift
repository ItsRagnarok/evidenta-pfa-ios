/// Cât mai e până la un prag de contribuții. `parte`: 0...1, pentru bară; procentul se taie, ca 100% să apară doar când pragul e atins.
public struct PragTaxe: Equatable, Sendable, Identifiable {
    public let titlu: String, parte: Double, detaliu: String
    public var id: String { titlu }
    public var procent: String { "\(Int(parte * 100 + 1e-9))%" }
}

/// Suma în lei întregi, fără bani.
private func intreg(_ b: Bani) -> String { String(b.rotunjitLaLeu.text.dropLast(3)) }

extension Evidenta {
    /// Plafonul de TVA se socotește pe an calendaristic (CF art. 310 alin. 2), deci pornește de la zero la 1 ianuarie. Nu are limită sus, ca depășirea să se vadă.
    public func pragTVA(an: Int) -> PragTaxe {
        let b = situatie(an: an).venitBrut
        return PragTaxe(titlu: "Prag TVA", parte: max(0, Double(b.valoare) / Double(Praguri.tva.valoare)), detaliu: "\(intreg(b)) din \(intreg(Praguri.tva)) lei încasați în \(an). Legea numără facturile emise de la 1 ianuarie. Peste prag treci la TVA.")
    }
    /// Anii care se pot alege: cel de acum, cel dinainte și cei din registru, cel mult ultimii trei.
    public func ani(azi: Zi) -> [Int] {
        Set(registru.operatiuni.map(\.data.an).filter { $0 < azi.an } + [azi.an - 1, azi.an]).sorted().suffix(3)
    }
    /// Pragurile CAS și CASS ale anului, față de câștigul de până acum. Gol dacă nu avem regulile sau norma.
    public func praguriTaxe(an: Int) -> [PragTaxe] {
        let real = profil.regim == .real
        guard let r = ReguliFiscale.pentru(an), let suma = real ? venitNetPropriu(an: an) : norme[an] else { return [] }
        // Fără câștig aici nu se datorează nimic aici, ca în calculul taxelor.
        let total = suma > .zero ? suma + persoana.alteVenituriIndependente : .zero
        func prag(_ titlu: String, _ n: Int64, _ apoi: String) -> PragTaxe {
            PragTaxe(titlu: titlu, parte: min(1, max(0, Double(total.valoare) / Double(r.salarii(n).valoare))), detaliu: "\(intreg(total)) din \(intreg(r.salarii(n))) lei \(real ? "câștig net" : "normă"). \(apoi)")
        }
        func cas(_ n: Int64) -> String { intreg(r.salarii(n).procent(25)) }
        var l: [PragTaxe] = []
        if !persoana.pensionar, !persoana.sistemPropriuDePensii {
            if total < r.salarii(12) { l.append(prag("Prag CAS", 12, "De acolo plătești pensie, \(cas(12)) lei pe an.")) }
            else { l.append(prag("Al doilea prag CAS", 24, total < r.salarii(24) ? "De acolo pensia crește la \(cas(24)) lei pe an." : "L-ai atins. Pensia nu mai crește.")) }
        }
        let scutit = salarii(an: an) >= r.salarii(6) || persoana.pensionar || persoana.cassPasivLaMinim || persoana.elevSauStudent
        if total < r.salarii(6) { l.append(prag("Prag CASS minimă", 6, "CASS o plătești de la primul leu. " + (scutit ? "Sub prag nu ai de completat." : "Sub prag completezi până la \(intreg(r.salarii(6).procent(10))) lei."))) }
        else { l.append(prag("Plafon CASS", r.plafonCASS, total < r.salarii(r.plafonCASS) ? "Peste el, CASS nu mai crește." : "L-ai atins. CASS nu mai crește.")) }
        return l
    }
    /// Taxele anului dacă s-ar mai scădea o sumă. Doar la sistem real.
    public func taxeleCu(an: Int, inPlus: Bani) -> Bani? {
        guard profil.regim == .real, let reguli = ReguliFiscale.pentru(an) else { return nil }
        var p = persoana; p.salarii = salarii(an: an)
        return CalculTaxe.sistemReal(net: (situatie(an: an).venitNet - inPlus).procent(Int64(cota)), pierderi: pierderi, persoana: p, reguli: reguli).total
    }
    /// Cât s-a încasat și cât s-a cheltuit în fiecare lună, din ianuarie în decembrie.
    public func peLuni(an: Int) -> [(incasat: Bani, cheltuit: Bani)] {
        var l = Array(repeating: (incasat: Bani.zero, cheltuit: Bani.zero), count: 12)
        for o in registru.cronologic(an: an) {
            if o.fel == .venit { l[o.data.luna - 1].incasat += o.suma } else if case .cheltuiala = o.fel { l[o.data.luna - 1].cheltuit += o.suma }
        }
        return l
    }
    /// Tot ce a încasat activitatea, din toți anii din registru.
    public var incasatTotal: Bani { registru.operatiuni.reduce(.zero) { $1.fel == .venit ? $0 + $1.suma : $0 } }
    /// Rândul de sub suma anului, pe Acasă.
    public func textIncasari(an: Int) -> String {
        let t = incasatTotal
        return t == situatie(an: an).venitBrut ? "Taxele sunt o estimare." : "Toți anii la un loc: \(t.text) lei încasați. Taxele sunt o estimare."
    }
}
