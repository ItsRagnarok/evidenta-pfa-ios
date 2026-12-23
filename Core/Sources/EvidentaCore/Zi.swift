/// Dată calendaristică fără oră și fără fus orar.
public struct Zi: Hashable, Comparable, Codable, Sendable {
    public let an: Int, luna: Int, zi: Int
    public init(_ an: Int, _ luna: Int, _ zi: Int) {
        precondition((1...12).contains(luna) && zi >= 1 && zi <= Zi.zileInLuna(an, luna), "dată invalidă")
        self.an = an; self.luna = luna; self.zi = zi
    }
    /// AAAA-LL-ZZ, cu orice ar urma după dată.
    public init?(iso: String) {
        let p = iso.prefix(10).split(separator: "-", omittingEmptySubsequences: false)
        guard p.count == 3, p[0].count == 4, p[1].count == 2, p[2].count == 2, let a = Int(p[0]), let l = Int(p[1]), let z = Int(p[2]),
              a >= 1900, (1...12).contains(l), z >= 1, z <= Zi.zileInLuna(a, l) else { return nil }
        self.init(a, l, z)
    }
    public static func zileInLuna(_ an: Int, _ luna: Int) -> Int {
        switch luna {
        case 2: return (an % 4 == 0 && an % 100 != 0) || an % 400 == 0 ? 29 : 28
        case 4, 6, 9, 11: return 30
        default: return 31
        }
    }
    public static func < (a: Zi, b: Zi) -> Bool { a.numar < b.numar }

    /// Zile de la 1970-01-01.
    public var numar: Int {
        let y = luna <= 2 ? an - 1 : an
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (luna + (luna > 2 ? -3 : 9)) + 2) / 5 + zi - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }
    public init(numar: Int) {
        let z = numar + 719468
        let era = (z >= 0 ? z : z - 146096) / 146097
        let doe = z - era * 146097
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let m = mp < 10 ? mp + 3 : mp - 9
        self.init(yoe + era * 400 + (m <= 2 ? 1 : 0), m, doy - (153 * mp + 2) / 5 + 1)
    }
    public func plus(_ zile: Int) -> Zi { Zi(numar: numar + zile) }
    /// 1 = luni … 7 = duminică
    public var ziuaSaptamanii: Int { ((numar + 3) % 7 + 7) % 7 + 1 }

    /// Paștele ortodox (algoritmul Meeus, calendar iulian + 13 zile; valabil 1900–2099).
    public static func paste(_ an: Int) -> Zi {
        let d = (19 * (an % 19) + 15) % 30
        let e = (2 * (an % 4) + 4 * (an % 7) - d + 34) % 7
        let s = d + e + 114
        return Zi(an, s / 31, s % 31 + 1).plus(13)
    }
    /// Sărbători legale, Codul muncii art. 139.
    public var esteSarbatoare: Bool {
        let fixe: Set<Int> = [101, 102, 106, 107, 124, 501, 601, 815, 1130, 1201, 1225, 1226]
        if fixe.contains(luna * 100 + zi) { return true }
        return [-2, 0, 1, 49, 50].contains(numar - Zi.paste(an).numar)
    }
    public var esteLucratoare: Bool { ziuaSaptamanii < 6 && !esteSarbatoare }
    /// Termenul care cade într-o zi nelucrătoare se mută în următoarea zi lucrătoare (CPF art. 75).
    public var mutatInZiLucratoare: Zi { esteLucratoare ? self : plus(1).mutatInZiLucratoare }
    /// A n-a zi lucrătoare de după această dată (ziua însăși nu se numără).
    public func plusLucratoare(_ n: Int) -> Zi {
        var z = self, ramase = n
        while ramase > 0 { z = z.plus(1); if z.esteLucratoare { ramase -= 1 } }
        return z
    }
    public var iso: String { "\(an)-\(luna < 10 ? "0" : "")\(luna)-\(zi < 10 ? "0" : "")\(zi)" }
}
