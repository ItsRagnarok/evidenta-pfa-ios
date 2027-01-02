/// Unde e contul cu plata. Serverul spune starea; telefonul ține cont și de ora de acum, când nu are internet.
public enum StareAbonament: String, CaseIterable, Sendable {
    /// Cont nou: încă nu a ales abonamentul.
    case nou
    /// Abonament pornit, în perioada lui gratuită.
    case proba
    /// Acces gratuit, fără abonament.
    case gratuit
    case activ
    /// Plata nu a trecut: contul e închis.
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

/// Cât ține abonamentul sau perioada lui gratuită, cum o spune App Store.
public enum Durata: Equatable, Sendable {
    case zile(Int), saptamani(Int), luni(Int), ani(Int)
    public var text: String {
        switch self {
        case .zile(let n): numarat(n, "o zi", "zile")
        case .saptamani(let n): numarat(n, "o săptămână", "săptămâni")
        case .luni(let n): numarat(n, "o lună", "luni")
        case .ani(let n): numarat(n, "un an", "ani")
        }
    }
    /// „pe an”, „pe lună”, „la 3 luni”: după un preț.
    public var pe: String {
        switch self {
        case .zile(1): "pe zi"
        case .saptamani(1): "pe săptămână"
        case .luni(1): "pe lună"
        case .ani(1): "pe an"
        default: "la " + text
        }
    }
    /// „în fiecare lună”, „la 3 luni”: după „Se reînnoiește”, fără preț.
    public var reinnoire: String {
        switch self {
        case .zile(1): "în fiecare zi"
        case .saptamani(1): "în fiecare săptămână"
        case .luni(1): "în fiecare lună"
        case .ani(1): "în fiecare an"
        default: pe
        }
    }
    /// Câte luni are, dacă e mai lung de o lună: pentru cât vine pe lună.
    public var lunile: Int? {
        switch self { case .ani(let n): n * 12; case .luni(let n) where n > 1: n; default: nil }
    }
}

/// Textele despre abonament. Prețul și durata vin din App Store, niciodată scrise aici.
public enum Abonare {
    public static let pentruCine = "Pentru PFA, II, IF și cabinete fără TVA și fără angajați. Nu pentru SRL."
    /// Ce se plătește și când, sub planul ales. `gratuit`: perioada gratuită, doar dacă omul mai are dreptul la ea.
    public static func conditii(_ pret: String, _ d: Durata, gratuit: Durata?) -> String {
        (gratuit.map { "Gratuit \($0.text), apoi " } ?? "") + "\(pret) \(d.pe). Se reînnoiește singur. Îl oprești oricând din Abonamente, pe iPhone."
    }
    /// Anunțul de pe Acasă; `nil` când abonamentul e plătit și nu e nimic de spus.
    public static func anunt(_ s: StareAbonament, seOpreste: Bool, ramas: String, candva: String) -> (titlu: String, text: String)? {
        switch s {
        case .proba: ("Gratuit \(ramas)", seOpreste ? "Ai oprit abonamentul. Nu se ia niciun ban." : "\(mare(candva)) se plătește abonamentul. Vezi sau oprește.")
        case .gratuit: ("Perioada gratuită: \(ramas)", "Vezi abonamentul")
        default: nil
        }
    }
    /// De ce e închis contul.
    public static func motiv(_ s: StareAbonament) -> String {
        switch s {
        case .picata: "Plata nu a trecut. Se redeschide imediat ce plătești."
        case .deVerificat: "Nu știm încă dacă plata a trecut. Conectează-te la internet și verifică din nou."
        default: "Nu ai un abonament activ. Se redeschide imediat ce te abonezi."
        }
    }
    /// „azi”, „mâine” sau data, apoi ora.
    public static func candva(_ zi: Zi, ora: Int, minut: Int, azi: Zi) -> String {
        let d = zi.numar - azi.numar, luna = zi.lung.split(separator: " ")[1]
        return (d == 0 ? "azi" : d == 1 ? "mâine" : "pe \(zi.zi) \(luna)") + ", la \(ora):\(minut < 10 ? "0" : "")\(minut)"
    }
    public static func mare(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }
}
