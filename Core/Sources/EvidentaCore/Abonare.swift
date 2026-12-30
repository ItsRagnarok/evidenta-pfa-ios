/// Unde e contul cu plata. Serverul spune starea; telefonul ține cont și de ora de acum, când nu are internet.
public enum StareAbonament: String, CaseIterable, Sendable {
    /// Cont nou: alege abonamentul și pune cardul.
    case nou
    /// Primele 24 de ore, cu cardul pus.
    case proba
    /// Perioada gratuită fără card, la conturile mai vechi.
    case gratuit
    case activ
    /// Banca nu a aprobat plata: contul e închis.
    case picata
    case incheiat
    /// A trecut termenul, dar nu am putut întreba serverul dacă plata s-a făcut.
    case deVerificat

    public var areAcces: Bool { self == .proba || self == .gratuit || self == .activ }
    public static func din(_ stare: String?, accesPana: Int64, abonament: Bool, acum: Int64) -> StareAbonament {
        var s = stare.flatMap(StareAbonament.init(rawValue:)) ?? (abonament ? .activ : .gratuit)   // server mai vechi
        if s == .deVerificat { s = abonament ? .activ : .gratuit }
        if accesPana > acum { return s.areAcces ? s : .gratuit }
        switch s { case .proba, .activ: return .deVerificat; case .gratuit: return .incheiat; default: return s }
    }
}

public enum Abonare {
    public static let luna = "29,99 lei", an = "249,99 lei", anDetaliu = "20,83 lei pe lună, cu 109,89 lei mai puțin"
    public static func pret(anual: Bool) -> String { anual ? an : luna }
    public static let explicatie = "Îți cerem cardul acum, dar azi nu se ia niciun ban. Dacă oprești din aplicație înainte, nu plătești nimic. Plata se face pe pagina Stripe, în siguranță."

    /// Anunțul de pe Acasă; `nil` când abonamentul e plătit și nu e nimic de spus.
    public static func anunt(_ s: StareAbonament, anual: Bool, seOpreste: Bool, ramas: String, candva: String) -> (titlu: String, text: String)? {
        switch s {
        case .proba: ("Gratuit \(ramas)", seOpreste ? "Ai oprit abonamentul. Nu se ia niciun ban." : "\(mare(candva)) se plătesc \(pret(anual: anual)). Vezi sau oprește.")
        case .gratuit: ("Perioada gratuită: \(ramas)", "Vezi abonamentul")
        default: nil
        }
    }
    /// De ce e închis contul.
    public static func motiv(_ s: StareAbonament, anual: Bool) -> String {
        switch s {
        case .picata: "Plata de \(pret(anual: anual)) nu a trecut. Se redeschide imediat ce plătești."
        case .deVerificat: "Nu știm încă dacă plata a trecut. Conectează-te la internet și verifică din nou."
        default: "Nu ai un abonament activ. Se redeschide imediat ce plătești."
        }
    }
    /// „azi”, „mâine” sau data, apoi ora.
    public static func candva(_ zi: Zi, ora: Int, minut: Int, azi: Zi) -> String {
        let d = zi.numar - azi.numar, luna = zi.lung.split(separator: " ")[1]
        return (d == 0 ? "azi" : d == 1 ? "mâine" : "pe \(zi.zi) \(luna)") + ", la \(ora):\(minut < 10 ? "0" : "")\(minut)"
    }
    public static func mare(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }
}
