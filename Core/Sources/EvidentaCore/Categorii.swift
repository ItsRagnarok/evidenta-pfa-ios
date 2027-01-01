public enum Categorie: String, Codable, Sendable, CaseIterable {
    case servicii, materiale, software, publicitate, chirie, telefon, utilitati, auto, deplasari, comisioane
    case protocol_, echipament, taxePlatite, retragere, amenzi, altele

    public var nume: String {
        switch self {
        case .servicii: "Servicii și colaboratori"
        case .materiale: "Materiale și marfă"
        case .software: "Software și abonamente"
        case .publicitate: "Publicitate"
        case .chirie: "Chirie"
        case .telefon: "Telefon și internet"
        case .utilitati: "Utilități"
        case .auto: "Combustibil și mașină"
        case .deplasari: "Transport și cazare"
        case .comisioane: "Comisioane bancare"
        case .protocol_: "Protocol"
        case .echipament: "Echipament"
        case .taxePlatite: "CAS, CASS și impozit plătite"
        case .retragere: "Retragere personală"
        case .amenzi: "Amenzi și penalități"
        case .altele: "Altă cheltuială"
        }
    }
    /// Categoriile folosite des și în scop personal cer partea din activitate.
    public var cereProcent: Bool { [.telefon, .utilitati, .chirie, .software].contains(self) }
    /// La produsele din străinătate TVA-ul are alte reguli (plafon de 10.000 euro, vamă), deci nu intră în D301 și D390.
    public var eProdus: Bool { self == .echipament || self == .materiale }

    public func fel(suma: Bani, procent: Int = 100, autoExclusiv: Bool = false) -> FelOperatiune {
        switch self {
        case .telefon, .utilitati, .chirie, .software: procent == 100 ? .cheltuiala(.integral) : .cheltuiala(.parteActivitate(procent: procent))
        case .auto: .cheltuiala(autoExclusiv ? .integral : .autoMixt)
        case .protocol_: .cheltuiala(.protocolLimitat)
        case .echipament: suma >= Praguri.mijlocFix ? .plataNedeductibila : .cheltuiala(.integral)
        case .taxePlatite, .retragere, .amenzi: .plataNedeductibila
        default: .cheltuiala(.integral)
        }
    }
    public func explicatie(suma: Bani) -> String {
        switch self {
        case .telefon, .utilitati, .chirie, .software: "Se scade doar partea folosită în activitate. Codul fiscal, art. 68."
        case .auto: "Dacă mașina e folosită și personal, se scade jumătate. Pentru 100% ai nevoie de foi de parcurs. Codul fiscal, art. 68."
        case .protocol_: "Se scade în limita a 2% pe an, calculată la final. Codul fiscal, art. 68."
        case .echipament: suma >= Praguri.mijlocFix
            ? "De la 5.000 lei se scade treptat, prin amortizare, din luna următoare."
            : "Sub 5.000 lei se scade integral când plătești."
        case .taxePlatite: "Nu intră la cheltuieli. CAS și CASS se scad separat, la calculul impozitului."
        case .retragere: "Banii luați pentru tine nu sunt o cheltuială a activității."
        case .amenzi: "Amenzile către autorități nu se scad. Codul fiscal, art. 68."
        default: "Se scade integral dacă e pentru activitate și ai document. Codul fiscal, art. 68."
        }
    }
}
