/// Sumă în bani (1 leu = 100 bani). Doar întregi, ca să nu apară erori de virgulă mobilă.
public struct Bani: Hashable, Comparable, Codable, Sendable, AdditiveArithmetic {
    public var valoare: Int64
    public init(_ bani: Int64) { valoare = bani }
    public static func lei(_ lei: Int64) -> Bani { Bani(lei * 100) }
    public static let zero = Bani(0)

    public static func + (a: Bani, b: Bani) -> Bani { Bani(a.valoare + b.valoare) }
    public static func - (a: Bani, b: Bani) -> Bani { Bani(a.valoare - b.valoare) }
    public static func < (a: Bani, b: Bani) -> Bool { a.valoare < b.valoare }
    public static prefix func - (a: Bani) -> Bani { Bani(-a.valoare) }

    /// `self * numarator / numitor`, rotunjit la cel mai apropiat ban (jumătățile se depărtează de zero).
    public func ori(_ numarator: Int64, din numitor: Int64) -> Bani {
        precondition(numitor > 0)
        return Bani(Self.imparte(valoare, numarator, numitor))
    }
    public func procent(_ p: Int64) -> Bani { ori(p, din: 100) }
    /// Rotunjire la leu: 50 de bani și peste în sus.
    public var rotunjitLaLeu: Bani { Bani(Self.imparte(valoare, 1, 100) * 100) }

    private static func imparte(_ a: Int64, _ n: Int64, _ d: Int64) -> Int64 {
        let negativ = (a < 0) != (n < 0)
        let produs = a.magnitude.multipliedFullWidth(by: n.magnitude)
        let (cat, rest) = d.magnitude.dividingFullWidth(produs)
        let r = Int64(rest >= d.magnitude - rest ? cat + 1 : cat)
        return negativ ? -r : r
    }

    /// Format românesc: 1.234,50
    public var text: String {
        let m = valoare.magnitude
        var intreg = String(m / 100), grupe: [String] = []
        while intreg.count > 3 { grupe.insert(String(intreg.suffix(3)), at: 0); intreg.removeLast(3) }
        grupe.insert(intreg, at: 0)
        let b = m % 100
        return (valoare < 0 ? "-" : "") + grupe.joined(separator: ".") + "," + (b < 10 ? "0" : "") + String(b)
    }
}
