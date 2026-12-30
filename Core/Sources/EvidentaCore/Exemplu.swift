import Foundation

/// O evidență inventată, pentru previzualizarea din administrare. Nu are nicio legătură cu un client.
public enum Exemplu {
    public static func evidenta(_ azi: Zi) -> Evidenta {
        var e = Evidenta(nume: "Ana Marin PFA", profil: Profil(forma: .pfa, regim: .real))
        for l in 1...azi.luna {
            let a = Zi(azi.an, l, 5), b = Zi(azi.an, l, 12)
            if a <= azi { _ = try? e.plata(data: a, document: "CH-\(l)", explicatie: "Chirie birou", suma: Bani(120_000), mod: .banca, categorie: .chirie) }
            if b <= azi { _ = try? e.incasare(data: b, document: "EX-\(10 + l)", explicatie: "Studio Nord SRL", suma: Bani(1_200_000), mod: .banca) }
        }
        return e
    }
}
