// D301 și D390: ce se scrie în formular pentru serviciile cumpărate din străinătate într-o lună.
// Surse: Codul fiscal art. 286, 290 și 307; normele la titlul VII, pct. 35 și 81; OPANAF 592/2016; structura D301 din 04.12.2026.

/// Cele trei sume ale unui rând: pe factură, baza rotunjită la leu și TVA-ul.
public struct ValoriTVA: Equatable, Sendable { public let suma: Bani, baza: Bani, tva: Bani }

/// O factură din D301, cu valorile pentru tot totalul ei.
public struct RandTVA: Equatable, Sendable, Identifiable {
    /// Numărul plății din registru.
    public let operatiune: Int
    public let furnizor: String, document: String, data: Zi, dinUE: Bool
    public let moneda: String
    /// În zecimi de miime de leu.
    public let curs: Int64
    public let suma: Bani, baza: Bani, tva: Bani
    /// Aceleași valori fără TVA-ul pus de furnizor; `nil` dacă factura nu are TVA.
    public let faraTVA: ValoriTVA?

    public var id: Int { operatiune }
    /// Secțiunile din formular. O factură din UE se trece în amândouă, dar se plătește o singură dată.
    public var sectiuni: String { dinUE ? "4 și 4.1" : "4" }
    public var textCurs: String { "\(curs / 10_000)," + cifre(curs % 10_000, 4) }
    /// TVA-ul de pe factură, în moneda ei.
    public var tvaFurnizor: Bani? { faraTVA.map { suma - $0.suma } }

    /// Căsuțele rândului, în ordinea din formular și scrise cum le primește el: virgulă la zecimale, fără puncte la mii.
    public func casute(faraTVAulFurnizorului: Bool = false) -> [(nume: String, valoare: String)] {
        let v = (faraTVAulFurnizorului ? faraTVA : nil) ?? ValoriTVA(suma: suma, baza: baza, tva: tva)
        return [("Număr document", document), ("Data document", "\(cifre(Int64(data.zi), 2))/\(cifre(Int64(data.luna), 2))/\(data.an)"), ("Valoare în valută", v.suma.cuZecimale(",")), ("Tip valută", moneda),
                ("Curs valutar", textCurs), ("Bază de impozitare", "\(v.baza.valoare / 100)"), ("TVA datorat", v.tva.cuZecimale(","))]
    }
}

public struct DeclaratieTVA: Equatable, Sendable {
    public let an: Int, luna: Int, randuri: [RandTVA]
    /// TVA-ul pe totalul facturilor, cât iese și în formular.
    public var dePlatit: Bani { randuri.reduce(.zero) { $0 + $1.tva } }
    public var areTVA: Bool { randuri.contains { $0.faraTVA != nil } }
    /// Când o factură are deja TVA, legea și ghidul ANAF nu spun la fel: minim fără TVA-ul furnizorului, maxim cu el. Altfel `nil`.
    public var minim: Bani? { areTVA ? randuri.reduce(.zero) { $0 + ($1.faraTVA?.tva ?? $1.tva) } : nil }
    public var maxim: Bani? { areTVA ? dePlatit : nil }
    /// „150 lei” sau „între 127 și 150 lei”.
    public var textSuma: String { let m = minim ?? dePlatit; return m == dePlatit ? "\(dePlatit.scurt) lei" : "între \(m.scurt) și \(dePlatit.scurt) lei" }
    /// Doar furnizorii din UE, pentru D390.
    public var randuriUE: [RandTVA] { randuri.filter(\.dinUE) }
}

extension Evidenta {
    /// Ce se declară pentru serviciile cumpărate din străinătate într-o lună, fără cele stornate.
    public func declaratiaTVA(an: Int, luna: Int) -> DeclaratieTVA {
        DeclaratieTVA(an: an, luna: luna, randuri: achizitiiExterne(an: an, luna: luna).map { o in
            // Formularul primește cursul pentru o singură unitate, cu 4 zecimale. La monedele cotate la 100 de unități se trece suma în lei.
            let v = o.valuta.flatMap { $0.eBuna ? $0 : nil }
            let (suma, moneda, curs): (Bani, String, Int64) = v.map { $0.unitati != 1 ? ($0.inLei, "RON", 10_000) : ($0.suma, $0.moneda, $0.curs) } ?? (o.suma, "RON", 10_000)
            func valori(_ s: Bani) -> ValoriTVA { let baza = Bani.lei(s.ori(curs, din: 1_000_000).valoare); return ValoriTVA(suma: s, baza: baza, tva: baza.procent(Praguri.cotaTVA)) }
            let tot = valori(suma), tva = o.tvaFactura.flatMap { $0 > .zero && $0 < o.suma ? $0 : nil }
            return RandTVA(operatiune: o.id, furnizor: o.explicatie, document: o.document, data: o.data, dinUE: o.origine == .ue, moneda: moneda, curs: curs, suma: tot.suma, baza: tot.baza, tva: tot.tva,
                           faraTVA: tva.map { valori(suma.ori((o.suma - $0).valoare, din: o.suma.valoare)) })
        })
    }

    /// Întrebarea pentru ANAF, gata de trimis prin SPV. `nil` dacă nicio factură din lună nu are TVA.
    public func intrebareANAF(an: Int, luna: Int) -> String? {
        let r = declaratiaTVA(an: an, luna: luna).randuri.filter { $0.faraTVA != nil }
        guard !r.isEmpty else { return nil }
        return (["Bună ziua,", "", "Activitatea mea (\(profil.forma.nume)) nu este înregistrată în scopuri de TVA. În \(Zi.lunile[luna - 1]) \(an) am cumpărat servicii din străinătate, iar pe factură era deja TVA:"]
            + r.map { "- \($0.furnizor), \($0.dinUE ? "din UE" : "din afara UE"): factura \($0.document) din \($0.data.lung), \($0.suma.text) \($0.moneda), din care TVA \($0.tvaFurnizor!.text) \($0.moneda)" }
            + ["", "Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?", "Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.", "", "Vă mulțumesc,", semnatura]).joined(separator: "\n")
    }

    /// Mesajul în engleză către furnizorul care a pus TVA pe factură. `nil` dacă factura nu are TVA.
    public func mesajFurnizor(_ r: RandTVA) -> String? {
        guard let tva = r.tvaFurnizor else { return nil }
        return ["Hello,", "", "Invoice \(r.document), dated \(r.data.iso), includes \(tva.cuZecimale(".")) \(r.moneda) of VAT.",
                "I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).", "Please send me a corrected invoice without VAT and refund the VAT I paid.", "",
                r.dinUE ? "My EU VAT number: [scrie aici codul tău special de TVA]" : "My Romanian tax number: \(firma?.cui ?? "[scrie aici CUI-ul tău]")", "", "Thank you,", firma?.denumire ?? nume].joined(separator: "\n")
    }
    private var semnatura: String { firma.map { "\($0.denumire), CUI \($0.cui)" } ?? nume }
}

private func cifre(_ n: Int64, _ cate: Int) -> String { let s = String(n); return String(repeating: "0", count: max(0, cate - s.count)) + s }
private extension Bani {
    /// 1234,50: fără puncte la mii, ca să se poată lipi într-un formular.
    func cuZecimale(_ semn: String) -> String { "\(valoare / 100)\(semn)" + cifre(valoare % 100, 2) }
    /// Fără „,00” la sumele întregi.
    var scurt: String { text.hasSuffix(",00") ? String(text.dropLast(3)) : text }
}
