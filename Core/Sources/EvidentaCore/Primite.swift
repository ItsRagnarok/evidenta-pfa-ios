import Foundation

/// O factură de la un furnizor, venită din e-Factura. Se vede 12 luni, până pe `pana`.
public struct FacturaPrimita: Codable, Identifiable, Equatable, Hashable, Sendable {
    public let id: String, tip: String, numar: String, emisa: String, scadenta: String?, moneda: String
    public let total: Int64, tva: Int64?
    public let furnizor: Furnizor
    public let note: String?
    /// noua, folosita (e la cheltuieli) sau ascunsa.
    public let stare: String
    public let pana: String?
    public let linii: [Linie]?
    public struct Furnizor: Codable, Equatable, Hashable, Sendable { public let nume: String, cui: String?, adresa: String?, tara: String? }
    public struct Linie: Codable, Equatable, Hashable, Sendable { public let nume: String, um: String, cant: Int64, pret: Int64, valoare: Int64 }
    public struct Lista: Codable, Sendable { public let primite: [FacturaPrimita], dupa: String?, noi: Int? }

    /// Furnizorul dă bani înapoi sau anulează o factură.
    public var eStorno: Bool { tip == "credit" }
    public var suma: String { Bani(total).text + (moneda == "RON" ? " lei" : " \(moneda)") }
    public var nume: String { furnizor.nume.trimmingCharacters(in: .whitespaces).isEmpty ? "Furnizor fără nume" : furnizor.nume }
    public func eticheta(_ azi: Zi) -> String? {
        if eStorno { return "Storno" }
        if stare == "folosita" { return "La cheltuieli" }
        if stare == "ascunsa" { return "Ascunsă" }
        if let s = scadenta.flatMap(Zi.init(iso:)), s < azi { return "Termen depășit" }
        return "Nouă"
    }
    /// Plățile din registru care par să fie chiar plata acestei facturi: aceeași sumă în lei, fără document atașat,
    /// de la o lună înainte de emitere (avans) la jumătate de an după. Cea mai apropiată ca zi e prima.
    public func platiPotrivite(_ r: Registru, cuDocument: (Int) -> Bool) -> [Operatiune] {
        guard let z = Zi(iso: emisa), moneda == "RON", !eStorno else { return [] }
        func departe(_ o: Operatiune) -> Int { abs(o.data.numar - z.numar) }
        return Array(r.operatiuni.filter { !$0.fel.esteIncasare && $0.storneaza == nil && !r.esteStornata($0.id) && $0.suma.valoare == total && (-31...183).contains($0.data.numar - z.numar) && !cuDocument($0.id) }
            .sorted { (departe($0), $0.id) < (departe($1), $1.id) }.prefix(3))
    }
}
