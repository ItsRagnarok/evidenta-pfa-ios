import Foundation
import EvidentaCore

/// TVA-ul pus de un furnizor străin, citit de pe factura lui. Dacă nu e sigur, câmpul rămâne gol: îl scrie omul.
enum TVACitit {
    /// Textele de pe același rând al paginii, unul după altul, grupate ca în `BonCitit`.
    static func linii(_ f: [Fragment]) -> [String] {
        var r: [[Fragment]] = []
        for x in f.sorted(by: { $0.y < $1.y }) {
            if let u = r.last?.last, abs(u.y - x.y) < max(u.inaltime, x.inaltime) * 0.6 { r[r.count - 1].append(x) } else { r.append([x]) }
        }
        return r.map { $0.sorted { $0.x < $1.x }.map(\.text).joined(separator: " ") }
    }

    /// Suma de pe rândul „VAT”, „TVA” sau „Tax”, în moneda totalului.
    static func gaseste(_ linii: [String], total: Bani, moneda: String) -> Bani? {
        let mari = linii.map { $0.uppercased().replacingOccurrences(of: "Ă", with: "A") }
        var gasite: [Bani] = []
        for (i, l) in mari.enumerated() {
            let c = Set(cuvinte(l))
            guard !c.isDisjoint(with: ["VAT", "TVA", "TAX"]), c.isDisjoint(with: altceva) else { continue }
            var rand = l, s = sume(l)
            // Uneori suma e singură, pe rândul următor.
            if s.isEmpty, i + 1 < mari.count, mari[i + 1].filter(\.isLetter).count <= 3 { rand = mari[i + 1]; s = sume(rand) }
            guard let v = s.last, v > .zero, (self.moneda(rand) ?? self.moneda(l) ?? moneda) == moneda else { continue }
            // Cea mai mare cotă din Europa e 27%, deci TVA-ul nu trece de un sfert din total.
            guard v.valoare * 4 <= total.valoare else { continue }
            if c.contains("TOTAL") { return v }
            if !gasite.contains(v) { gasite.append(v) }
        }
        return gasite.count == 1 ? gasite[0] : nil
    }
    /// Rânduri care au cuvântul, dar altă sumă: totalul cu sau fără TVA, codul de TVA, titlul facturii.
    private static let altceva: Set<String> = ["EXCL", "EXCLUDING", "EXCLUSIVE", "EX", "WITHOUT", "BEFORE", "FARA", "CU", "INC", "INCL", "INCLUDING", "INCLUDED", "INCLUSIVE", "SUBTOTAL", "NET", "ID", "NUMBER", "INVOICE", "BASE", "BAZA", "TAXABLE"]
    private static func cuvinte(_ l: String) -> [String] { l.split { !$0.isLetter }.map(String.init) }
    /// Sumele cu zecimale de pe rând, fără procente.
    private static func sume(_ l: String) -> [Bani] {
        l.matches(of: #/[0-9][0-9.,]*/#).compactMap { m in
            let s = m.output.reversed().drop { $0 == "." || $0 == "," }.reversed()
            guard s.contains(where: { $0 == "." || $0 == "," }), l[m.range.upperBound...].first(where: { !$0.isWhitespace }) != "%" else { return nil }
            return Bani(text: String(s))
        }
    }
    private static func moneda(_ l: String) -> String? {
        for (semn, cod) in [("€", "EUR"), ("£", "GBP"), ("$", "USD")] where l.contains(semn) { return cod }
        let c = Set(cuvinte(l))
        return c.contains("LEI") ? "RON" : ["RON", "EUR", "USD", "GBP", "CHF", "HUF", "PLN", "CZK", "SEK", "DKK", "NOK"].first { c.contains($0) }
    }
}
