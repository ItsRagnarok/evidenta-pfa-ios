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
        return PragTaxe(titlu: "Prag TVA", parte: max(0, Double(b.valoare) / Double(Praguri.tva.valoare)), detaliu: b < Praguri.tva
            ? "Nu plătești TVA. Ai încasat \(intreg(b)) lei în \(an). Treci la TVA când facturile dintr-un an ajung la \(intreg(Praguri.tva)) lei."
            : "Ai încasat \(intreg(b)) lei în \(an), peste \(intreg(Praguri.tva)) lei. Trebuie să te înregistrezi în scopuri de TVA.")
    }
    /// Anii care se pot alege: cel de acum, cel dinainte și cei din registru, cel mult ultimii trei.
    public func ani(azi: Zi) -> [Int] {
        Set(registru.operatiuni.map(\.data.an).filter { $0 < azi.an } + [azi.an - 1, azi.an]).sorted().suffix(3)
    }
    /// Pragurile CAS și CASS ale anului, față de câștigul de până acum. Gol dacă nu avem regulile sau norma.
    public func praguriTaxe(an: Int) -> [PragTaxe] {
        let real = regim(an: an) == .real
        guard let r = ReguliFiscale.pentru(an), let suma = real ? venitNetPropriu(an: an) : norme[an] else { return [] }
        // Fără câștig aici nu se datorează nimic aici, ca în calculul taxelor.
        let total = suma > .zero ? suma + persoana.alteVenituriIndependente : .zero
        func prag(_ titlu: String, _ n: Int64, _ detaliu: String) -> PragTaxe { PragTaxe(titlu: titlu, parte: min(1, max(0, Double(total.valoare) / Double(r.salarii(n).valoare))), detaliu: detaliu) }
        func lei(_ n: Int64) -> String { intreg(r.salarii(n)) }
        func cas(_ n: Int64) -> String { intreg(r.salarii(n).procent(25)) }
        let cat = real ? "Ai câștigat net \(intreg(total)) lei" : "Norma ta e \(intreg(total)) lei"
        var l: [PragTaxe] = []
        if !persoana.pensionar, !persoana.sistemPropriuDePensii {
            if total < r.salarii(12) { l.append(prag("Pensie, CAS", 12, "Nu plătești acum. \(cat). De la \(lei(12)) lei plătești \(cas(12)) lei pe an.")) }
            else if total < r.salarii(24) { l.append(prag("Pensie, CAS", 24, "Plătești \(cas(12)) lei pe an. \(cat). De la \(lei(24)) lei plătești \(cas(24)) lei.")) }
            else { l.append(prag("Pensie, CAS", 24, "Plătești \(cas(24)) lei pe an. Nu mai crește, oricât câștigi.")) }
        }
        // Cine are salariu, pensie sau e elev plătește doar cei 10%, fără completarea până la minim (CF art. 174 alin. (7)).
        let scutit: String? = salarii(an: an) >= r.salarii(6) ? "fiindcă ai avut și salariu" : persoana.pensionar ? "fiindcă ești pensionar" : persoana.elevSauStudent ? "fiindcă ești elev sau student" : persoana.cassPasivLaMinim ? "fiindcă o plătești deja la alte venituri" : nil
        let minim = intreg(r.salarii(6).procent(10)), zece = "Plătești 10% din \(real ? "câștig" : "normă"): \(intreg(total.procent(10))) lei."
        if total < r.salarii(6), scutit == nil {
            l.append(prag("Sănătate, CASS", 6, total > .zero ? "Plătești minimul, \(minim) lei pe an. \(cat). Crește abia după \(lei(6)) lei." : "Nu plătești cât nu ai câștig. De la primul leu plătești cel puțin \(minim) lei pe an."))
        } else if total < r.salarii(r.plafonCASS) {
            l.append(prag("Sănătate, CASS", r.plafonCASS, zece + (total < r.salarii(6) ? " Nu trebuie să completezi până la minimul de \(minim) lei, \(scutit ?? "")." : " Nu mai crește după \(lei(r.plafonCASS)) lei.")))
        } else { l.append(prag("Sănătate, CASS", r.plafonCASS, "Plătești \(intreg(r.salarii(r.plafonCASS).procent(10))) lei pe an. Nu mai crește, oricât câștigi.")) }
        return l
    }
    /// Taxele anului dacă s-ar mai scădea o sumă. Doar la sistem real.
    public func taxeleCu(an: Int, inPlus: Bani) -> Bani? {
        guard regim(an: an) == .real, let reguli = ReguliFiscale.pentru(an) else { return nil }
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
