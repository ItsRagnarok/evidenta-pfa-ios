extension Operatiune {
    /// Încasare adusă din extras, căreia nu i s-a găsit factura. Banii care nu sunt venit nu au nevoie de una.
    public var cereFacturaEmisa: Bool { fel == .venit && storneaza == nil && sursa?.hasPrefix("banca:") == true && document.hasPrefix("Extras ") }
}

/// Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură.
/// Încasările fără factură se văd 12 luni. Plățile fără factură rămân până le rezolvă omul, ca numărul de pe Acasă să fie al listei.
public struct FacturiSiPlati: Sendable {
    /// Cele mai întârziate sunt primele. Cele plătite deja toate, dar nemarcate în Oblio, nu mai sunt de primit.
    public let dePrimit: [FacturaDeIncasat], dePlatit: [FacturaPrimita]
    /// Facturile de la furnizori care par plătite deja: în registru e o plată cu aceeași sumă, fără factură.
    public let parPlatite: Set<String>
    public let incasariFara, platiFara: [Operatiune]
    /// Cel de plătit e doar în lei, fără facturile care par plătite deja.
    public let totalDePrimit, totalDePlatit, totalIncasariFara, totalPlatiFara: Bani

    public init(registru: Registru, facturi: [FacturaDeIncasat], primite: [FacturaPrimita], azi: Zi, bineAsa: (Int) -> Bool = { _ in false }, cuDocument: (Int) -> Bool) {
        let miscari = registru.operatiuni.filter { $0.storneaza == nil && !registru.esteStornata($0.id) }.sorted { ($0.data.numar, $0.id) > ($1.data.numar, $1.id) }
        dePrimit = facturi.filter { $0.deLuat > .zero }.sorted { (-$0.intarziere(azi), $0.scadenta?.numar ?? .max, $0.id) < (-$1.intarziere(azi), $1.scadenta?.numar ?? .max, $1.id) }
        let plata = primite.filter { $0.stare == "noua" && $0.seCheltuie && $0.plata > .zero && $0.inRegistru(registru) == nil }.sorted { ($0.scadenta ?? $0.emisa, $0.id) < ($1.scadenta ?? $1.emisa, $1.id) }
        let par = Set(plata.filter { !$0.platiPotrivite(registru, cuDocument: cuDocument).isEmpty }.map(\.id))
        dePlatit = plata; parPlatite = par
        incasariFara = miscari.filter { $0.cereFacturaEmisa && azi.numar - $0.data.numar <= 366 }; platiFara = miscari.filter { $0.cereFactura && !bineAsa($0.id) && !cuDocument($0.id) }
        totalDePrimit = FacturaDeIncasat.totalLei(dePrimit)
        totalDePlatit = plata.filter { $0.moneda == "RON" && !par.contains($0.id) }.reduce(.zero) { $0 + $1.plata }
        totalIncasariFara = incasariFara.reduce(.zero) { $0 + $1.suma }; totalPlatiFara = platiFara.reduce(.zero) { $0 + $1.suma }
    }
    public var totulSePotriveste: Bool { dePrimit.isEmpty && dePlatit.isEmpty && incasariFara.isEmpty && platiFara.isEmpty }
}
