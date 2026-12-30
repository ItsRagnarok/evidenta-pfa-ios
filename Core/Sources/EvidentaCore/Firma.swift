import Foundation

/// Datele oficiale ale activității, luate de la ANAF după CUI. Apar pe registrele tipărite.
public struct Firma: Codable, Equatable, Sendable {
    public var cui: String, denumire: String, regCom: String, adresa: String, caen: String, deLa: String
}

/// Ce a găsit serverul după CUI. Nepotrivit înseamnă că aplicația nu e pentru forma aceea, iar mesajul spune de ce.
public struct FirmaGasita: Decodable, Equatable, Sendable {
    public let cui: String, denumire: String, nume: String, forma: Forma?, regCom: String, adresa: String, caen: String, deLa: String, potrivit: Bool, mesaj: String?
    public var firma: Firma { Firma(cui: cui, denumire: denumire, regCom: regCom, adresa: adresa, caen: caen, deLa: deLa) }
    /// Rândurile de arătat omului, fără cele goale.
    public var randuri: [(nume: String, valoare: String)] {
        [("Forma", forma?.nume ?? ""), ("CUI", cui), ("Registrul Comerțului", regCom), ("Cod CAEN", caen), ("Adresa", adresa)].filter { !$0.1.isEmpty }.map { (nume: $0.0, valoare: $0.1) }
    }
}

extension Evidenta {
    /// Datele de la ANAF peste ce era scris de mână. Regimul rămâne cel ales, dacă forma îl permite.
    public mutating func pune(_ g: FirmaGasita) {
        nume = g.nume; firma = g.firma
        if let f = g.forma { profil.forma = f; if !f.poateNorma { profil.regim = .real } }
    }
    /// Cine ține registrul, pentru antetul documentelor tipărite.
    public var antet: String { firma.map { [$0.denumire, "CUI \($0.cui)", $0.adresa].filter { !$0.isEmpty }.joined(separator: ", ") } ?? nume }
}
