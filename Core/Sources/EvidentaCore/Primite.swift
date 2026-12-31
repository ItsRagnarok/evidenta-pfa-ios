import Foundation

/// O factură de la un furnizor, venită din e-Factura. Se vede 12 luni, până pe `pana`.
public struct FacturaPrimita: Codable, Identifiable, Equatable, Hashable, Sendable {
    public let id: String, tip: String, numar: String, emisa: String, scadenta: String?, moneda: String
    public let total: Int64, tva: Int64?
    /// Cât mai e de plătit acum, fără avansul achitat deja; lipsește la un server mai vechi.
    public let dePlata: Int64?
    /// Se poate lua fișierul original?
    public let original: Bool?
    public let furnizor: Furnizor
    public let note: String?
    /// noua, folosita (omul a trecut-o la cheltuieli) sau ascunsa.
    public let stare: String
    public let pana: String?
    public let linii: [Linie]?
    public struct Furnizor: Codable, Equatable, Hashable, Sendable { public let nume: String, cui: String?, adresa: String?, tara: String? }
    public struct Linie: Codable, Equatable, Hashable, Sendable { public let nume: String, um: String, cant: Int64, pret: Int64, valoare: Int64 }
    public struct Lista: Codable, Sendable { public let primite: [FacturaPrimita], dupa: String?, noi: Int? }

    /// Furnizorul dă bani înapoi sau anulează o factură.
    public var eStorno: Bool { tip == "credit" }
    /// Doar o factură pe care o plătești devine cheltuială.
    public var seCheltuie: Bool { tip == "factura" }
    public var plata: Bani { Bani(dePlata ?? total) }
    public var lamurire: String? {
        switch tip {
        case "credit": "Furnizorul a anulat o factură sau îți dă bani înapoi. Dacă factura ei e deja la cheltuieli, micșorează plata din Registru."
        case "autofactura": "E emisă în numele tău, deci e un venit, nu o cheltuială. Trece încasarea în registru când primești banii."
        case "necitita": "Fișierul are un format pe care aplicația nu îl citește. Descarcă originalul sau cere furnizorului un PDF, apoi trece plata din butonul Adaugă."
        default: nil
        }
    }
    private func cheie(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
    /// Plata din registru făcută cu factura aceasta: același număr și aceeași sumă sau același furnizor.
    public func inRegistru(_ r: Registru) -> Operatiune? {
        let n = cheie(numar); guard seCheltuie, !n.isEmpty else { return nil }
        return r.operatiuni.last { !$0.fel.esteIncasare && $0.storneaza == nil && !r.esteStornata($0.id) && cheie($0.document) == n && ($0.suma == plata || $0.suma.valoare == total || cheie($0.explicatie) == cheie(nume)) }
    }
    public var suma: String { Bani(total).text + (moneda == "RON" ? " lei" : " \(moneda)") }
    public var nume: String { furnizor.nume.trimmingCharacters(in: .whitespaces).isEmpty ? "Furnizor fără nume" : furnizor.nume }
    public func eticheta(_ azi: Zi, eInRegistru: Bool = false) -> String {
        if eStorno { return "Storno" }
        if tip == "autofactura" { return "Emisă în numele tău" }
        if tip == "necitita" { return "De citit" }
        if stare == "folosita" || eInRegistru { return "La cheltuieli" }
        if stare == "ascunsa" { return "Ascunsă" }
        if let s = scadenta.flatMap(Zi.init(iso:)), s < azi { return "Termen depășit" }
        return "Nouă"
    }
    /// Plățile din registru care par să fie chiar plata acestei facturi: aceeași sumă în lei, fără document atașat,
    /// de la o lună înainte de emitere (avans) la jumătate de an după. Cea mai apropiată ca zi e prima.
    public func platiPotrivite(_ r: Registru, cuDocument: (Int) -> Bool) -> [Operatiune] {
        guard let z = Zi(iso: emisa), moneda == "RON", seCheltuie else { return [] }
        func departe(_ o: Operatiune) -> Int { abs(o.data.numar - z.numar) }
        return Array(r.operatiuni.filter { !$0.fel.esteIncasare && $0.storneaza == nil && !r.esteStornata($0.id) && $0.suma == plata && (-31...183).contains($0.data.numar - z.numar) && !cuDocument($0.id) }
            .sorted { (departe($0), $0.id) < (departe($1), $1.id) }.prefix(3))
    }
}
