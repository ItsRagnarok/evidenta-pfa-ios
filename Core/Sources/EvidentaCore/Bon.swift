/// Un text recunoscut pe poză; x și y cresc spre dreapta și în jos, raportate la dimensiunea imaginii.
public struct Fragment: Sendable {
    public let text: String, x: Double, y: Double, inaltime: Double
    public init(text: String, x: Double, y: Double, inaltime: Double) { self.text = text; self.x = x; self.y = y; self.inaltime = inaltime }
}

/// Propuneri citite de pe un bon. Utilizatorul le confirmă pe fiecare.
public struct BonCitit: Equatable, Sendable {
    public var furnizor: String?, cif: String?, total: Bani?, data: Zi?

    public init(fragmente: [Fragment]) {
        var randuri: [[Fragment]] = []
        for f in fragmente.sorted(by: { $0.y < $1.y }) {
            if let u = randuri.last?.last, abs(u.y - f.y) < max(u.inaltime, f.inaltime) * 0.6 { randuri[randuri.count - 1].append(f) }
            else { randuri.append([f]) }
        }
        self.init(linii: randuri.map { $0.sorted { $0.x < $1.x }.map(\.text).joined(separator: " ") })
    }

    public init(linii: [String]) {
        let mari = linii.map { $0.uppercased() }
        furnizor = linii.first { l in l.filter(\.isLetter).count >= 4 && !l.uppercased().contains("BON FISCAL") }?.trimmed
        for l in mari where !l.contains("CLIENT") && !l.contains("CUMP") {
            if let c = l.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
                .first(where: { ($0.hasPrefix("RO") || l.contains("CIF") || l.contains("C.I.F") || l.contains("CUI") || l.contains("COD FISCAL")) && $0.count >= 6 && cifValid($0) }) {
                cif = c; break
            }
        }
        for (i, l) in mari.enumerated() where l.contains("TOTAL") && !l.contains("TVA") && !l.contains("SUBTOTAL") && !l.contains("TOTAL TAXE") {
            if let s = Self.suma(l) ?? (i + 1 < mari.count ? Self.suma(mari[i + 1]) : nil) { total = s; break }
        }
        data = mari.lazy.compactMap(Self.data).first
    }

    private static func suma(_ l: String) -> Bani? {
        l.split(separator: " ").reversed().lazy.map(String.init)
            .filter { $0.contains(",") || $0.contains(".") }.compactMap { Bani(text: $0) }.first { $0 > .zero }
    }
    private static func data(_ l: String) -> Zi? {
        for cuvant in l.split(whereSeparator: { !$0.isNumber && !"./-".contains($0) }) {
            let p = cuvant.split(whereSeparator: { "./-".contains($0) })
            guard p.count == 3, let a = Int(p[0]), let b = Int(p[1]), let c = Int(p[2]) else { continue }
            let (an, luna, zi) = p[0].count == 4 ? (a, b, c) : (p[2].count == 2 ? 2000 + c : c, b, a)
            if (2015...2099).contains(an), (1...12).contains(luna), zi >= 1, zi <= Zi.zileInLuna(an, luna) { return Zi(an, luna, zi) }
        }
        return nil
    }
}

private extension String {
    var trimmed: String {
        String(drop { $0.isWhitespace }.reversed().drop { $0.isWhitespace }.reversed())
    }
}
