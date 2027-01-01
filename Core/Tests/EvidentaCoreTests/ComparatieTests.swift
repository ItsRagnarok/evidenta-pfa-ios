import XCTest
@testable import EvidentaCore

/// Scrie evidențe la întâmplare cu rezultatele lor, ca motorul Android să fie comparat cu acesta la ban.
/// Rulează doar când e setată variabila COMPARATIE cu fișierul de ieșire.
final class ComparatieTests: XCTestCase {
    private struct Caz: Encodable { let evidenta: Evidenta, an: Int, net: Int64, nescazute: Int64, taxe: [Int64]?, termene: [String], csv: String, fiscal: [String], tva: [String], fise: [String] }
    private struct G: RandomNumberGenerator { var s: UInt64; mutating func next() -> UInt64 { s &+= 0x9E3779B97F4A7C15; var z = s; z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9; z = (z ^ (z >> 27)) &* 0x94D049BB133111EB; return z ^ (z >> 31) } }

    /// Tot ce arată declarația lunii, pe un singur rând.
    private func tva(_ e: Evidenta, _ an: Int, _ luna: Int) -> String {
        let d = e.declaratiaTVA(an: an, luna: luna)
        return (d.randuri.map { r in (r.casute(faraTVAulFurnizorului: false) + r.casute(faraTVAulFurnizorului: true) + r.casuteAlese).map(\.valoare).joined(separator: "|") + "|\(r.textTVA)|\(r.sectiuni)|\(r.furnizor)|\(e.mesajFurnizor(r) ?? "-")" }
            + ["\(d.dePlatit.valoare) \(d.minim?.valoare ?? -1) \(d.maxim?.valoare ?? -1) \(d.textSuma)", e.intrebareANAF(an: an, luna: luna) ?? "-"]).joined(separator: "\n")
    }

    func testScrieCazuri() throws {
        guard let cale = ProcessInfo.processInfo.environment["COMPARATIE"] else { throw XCTSkip("fără COMPARATIE") }
        var g = G(s: 2026), cazuri: [Caz] = []
        for n in 0..<150 {
            var e = Evidenta(nume: "Test Șț PFA", profil: .init(forma: Forma.allCases.randomElement(using: &g)!, regim: Bool.random(using: &g) || Bool.random(using: &g) ? .real : .norma))
            let an = Int.random(in: 2025...2027, using: &g), zi = { (g: inout G) in Zi(an, Int.random(in: 1...12, using: &g), Int.random(in: 1...28, using: &g)) }
            let marime: Int64 = [300_000, 2_000_000, 9_000_000].randomElement(using: &g)!
            for i in 0..<Int.random(in: 0...9, using: &g) { try e.incasare(data: zi(&g), document: "F\(i)", explicatie: "Client \(i)", suma: Bani(.random(in: 1...marime, using: &g)), mod: Bool.random(using: &g) ? .banca : .numerar, esteVenit: Int.random(in: 0...5, using: &g) > 0) }
            for i in 0..<Int.random(in: 0...9, using: &g) {
                let suma = Int64.random(in: 1...900_000, using: &g), v = Bool.random(using: &g) ? Valuta(suma: Bani(.random(in: 1...900_000, using: &g)), moneda: ["EUR", "USD", "HUF"].randomElement(using: &g)!, curs: .random(in: 1...70_000, using: &g), unitati: Int.random(in: 0...4, using: &g) == 0 ? 100 : 1) : nil
                let id = try e.plata(data: zi(&g), document: "C\(i)", explicatie: "Furnizor \(i / 2)", suma: Bani(suma), mod: Bool.random(using: &g) ? .banca : .numerar, categorie: Categorie.allCases.randomElement(using: &g)!,
                                     procent: .random(in: 0...100, using: &g), autoExclusiv: Bool.random(using: &g), origine: Origine.allCases.randomElement(using: &g)!, luniAmortizare: .random(in: 12...60, using: &g), valuta: v, tvaFactura: Bool.random(using: &g) ? Bani(.random(in: 0..<suma, using: &g)) : nil, dataFactura: Bool.random(using: &g) ? zi(&g) : nil)
                if e.registru.operatiuni.last?.tvaFactura != nil { try e.alegeTVA([id], inBaza: [nil, true, false].randomElement(using: &g)!) }
                if Int.random(in: 0...6, using: &g) == 0 { try e.storneaza(id, data: Zi(an, 12, 30), motiv: "test") }
            }
            if Bool.random(using: &g) { e.persoana.alteVenituriIndependente = Bani(.random(in: 0...6_000_000, using: &g)) }
            e.persoana.pensionar = Int.random(in: 0...7, using: &g) == 0; e.persoana.elevSauStudent = Int.random(in: 0...7, using: &g) == 0
            e.persoana.cassPasivLaMinim = Int.random(in: 0...7, using: &g) == 0; e.persoana.sistemPropriuDePensii = Int.random(in: 0...7, using: &g) == 0
            if Bool.random(using: &g) { e.pierderi = (1...3).map { Pierdere(an: an - $0 * 2, suma: Bani(.random(in: 1...2_000_000, using: &g))) } }
            if Bool.random(using: &g) { e.angajari = [Angajare(id: 1, lunar: Bani(.random(in: 100_000...900_000, using: &g)), de: zi(&g), pana: Bool.random(using: &g) ? zi(&g) : nil)] }
            e.norme[an] = Bani(.random(in: 1...15_000_000, using: &g)); e.cota = .random(in: 1...100, using: &g)
            if Bool.random(using: &g) { e.inchideLuna(an: an, luna: .random(in: 1...12, using: &g)) }
            // Trecerea de anul viitor nu schimbă nimic în anul acesta; cea de anul acesta, da.
            if n % 4 == 0, e.profil.forma.poateNorma { e.schimbaRegimul(e.profil.regim == .real ? .norma : .real, din: n % 8 == 0 ? an : an + 1) }
            let s = e.situatie(an: an), t = e.taxe(an: an)
            cazuri.append(Caz(evidenta: e, an: an, net: s.venitNet.valoare, nescazute: s.platiNescazute.valoare,
                              taxe: t.map { [$0.cas, $0.cass, $0.diferentaCASS, $0.pierdereFolosita, $0.venitImpozabil, $0.impozit, $0.total].map(\.valoare) },
                              termene: e.termene(anVenit: an).map(\.cheie), csv: e.registru.csv(an: an, luna: 6), fiscal: e.randuriEvidentaFiscala(an: an).map { "\($0.text)=\($0.valoare.valoare)" }, tva: (1...12).map { tva(e, an, $0) },
                              fise: e.termene(anVenit: an).compactMap { e.fisaTVA($0, azi: Zi(an, 12, 24)) }.map { f in "\(f.antet)\n\(f.rezumat { $0 })\n" + f.cartele.flatMap(\.mesaje).map(\.text).joined(separator: "\n") }))
        }
        let c = JSONEncoder(); c.outputFormatting = .sortedKeys
        try c.encode(cazuri).write(to: URL(fileURLWithPath: cale))
    }
}
