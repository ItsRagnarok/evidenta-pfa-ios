public enum Regim: String, Codable, CaseIterable, Sendable { case real, norma }
/// Formele care pot ține singure evidența, în partidă simplă (OMFP 170/2015). Societățile (SRL, SA) nu intră aici: Legea 82/1991, art. 10.
public enum Forma: String, Codable, CaseIterable, Sendable {
    case pfa, ii, `if`, cabinet, asociate
    public var nume: String {
        switch self { case .pfa: "PFA"; case .ii: "II"; case .if: "IF"; case .cabinet: "Cabinet individual"; case .asociate: "Cabinete asociate" }
    }
    public var explicatie: String {
        switch self {
        case .pfa: "Persoană fizică autorizată"
        case .ii: "Întreprindere individuală"
        case .if: "Întreprindere familială. Partea ta din venit o pui apoi în Setări."
        case .cabinet: "Profesie liberală: medic, avocat, psiholog, arhitect, notar sau altă profesie reglementată"
        case .asociate: "Asociere fără personalitate juridică. Partea ta din venit o pui apoi în Setări."
        }
    }
    /// Venitul se împarte între membri, iar asocierea depune D204.
    public var seImparte: Bool { self == .if || self == .asociate }
    /// Profesiile liberale nu pot fi impozitate la normă de venit (Codul fiscal, art. 69).
    public var poateNorma: Bool { self != .cabinet && self != .asociate }
}

public struct Profil: Codable, Equatable, Sendable {
    public var forma: Forma, regim: Regim
    public init(forma: Forma, regim: Regim) { self.forma = forma; self.regim = regim }
}

/// Servicii cumpărate din afara României de cineva care nu e plătitor de TVA.
public struct AchizitieExterna: Codable, Sendable {
    public let data: Zi, dinUE: Bool
    public init(data: Zi, dinUE: Bool) { self.data = data; self.dinUE = dinUE }
}

public struct Termen: Equatable, Sendable {
    public enum Fel: String, Sendable { case d212, inventar, evidentaFiscala, d301, d390, d204 }
    public let fel: Fel, data: Zi
}

public enum Termene {
    /// 5 zile lucrătoare de la emitere, fără ziua emiterii.
    public static func eFactura(emisa: Zi) -> Zi { emisa.plusLucratoare(5) }

    /// D301 și D390 se depun până pe 25 a lunii următoare.
    public static func tva(_ z: Zi) -> Zi { (z.luna == 12 ? Zi(z.an + 1, 1, 25) : Zi(z.an, z.luna + 1, 25)).mutatInZiLucratoare }

    /// Declarația unică pentru venitul anului dat.
    public static func d212(_ an: Int) -> Zi { Zi(an + 1, 5, 25).mutatInZiLucratoare }

    /// Obligațiile pentru un an de venit, pentru un neplătitor de TVA fără angajați.
    public static func pentru(_ p: Profil, anVenit an: Int, achizitii: [AchizitieExterna] = []) -> [Termen] {
        let d212 = d212(an)
        var t = [Termen(fel: .d212, data: d212), Termen(fel: .evidentaFiscala, data: d212)]
        if p.regim == .real {
            t.append(Termen(fel: .inventar, data: Zi(an, 12, 31)))
            if p.forma.seImparte { t.append(Termen(fel: .d204, data: Zi(an + 1, 2, Zi.zileInLuna(an + 1, 2)).mutatInZiLucratoare)) }
        }
        for luna in 1...12 {
            let a = achizitii.filter { $0.data.an == an && $0.data.luna == luna }
            guard !a.isEmpty else { continue }
            let data = tva(Zi(an, luna, 1))
            t.append(Termen(fel: .d301, data: data))
            if a.contains(where: \.dinUE) { t.append(Termen(fel: .d390, data: data)) }
        }
        return t.sorted { ($0.data, $0.fel.rawValue) < ($1.data, $1.fel.rawValue) }
    }
}

public enum Praguri {
    /// De la această valoare, bunurile folosite peste un an se amortizează (din 2026).
    public static let mijlocFix = Bani.lei(5_000)
    /// Plafonul de scutire de TVA, CF art. 310.
    public static let tva = Bani.lei(395_000)
    /// Cota standard din august 2025, folosită la serviciile cumpărate din străinătate.
    public static let cotaTVA: Int64 = 21
}

/// Cifra de control a unui CUI/CIF românesc.
public func cifValid(_ text: String) -> Bool {
    var s = text.uppercased().filter { !$0.isWhitespace }
    if s.hasPrefix("RO") { s.removeFirst(2) }
    guard (2...10).contains(s.count), s.allSatisfy({ $0.isASCII && $0.isNumber }) else { return false }
    let c = s.compactMap(\.wholeNumberValue)
    let suma = zip(c.dropLast().reversed(), [2, 3, 5, 7, 1, 2, 3, 5, 7]).reduce(0) { $0 + $1.0 * $1.1 }
    return suma * 10 % 11 % 10 == c.last
}
