// D301 și D390: ce se scrie în formular pentru serviciile cumpărate din străinătate într-o lună.
// Surse: Codul fiscal art. 282, 286, 290 și 307; normele la titlul VII, pct. 35 și 81; OPANAF 592/2016; structura D301 din 04.12.2026.

/// Cele trei sume ale unui rând: pe factură, baza rotunjită la leu și TVA-ul.
public struct ValoriTVA: Equatable, Sendable { public let suma: Bani, baza: Bani, tva: Bani }

/// O căsuță din formular, cu valoarea scrisă cum o primește el.
public struct Casuta: Equatable, Sendable, Identifiable {
    public let nume: String, valoare: String
    /// Fals când valoarea se ia din altă parte.
    public let seCopiaza: Bool
    public let explicatie: String?
    public var id: String { nume }
    init(_ nume: String, _ valoare: String, seCopiaza: Bool = true, explicatie: String? = nil) { self.nume = nume; self.valoare = valoare; self.seCopiaza = seCopiaza; self.explicatie = explicatie }
}

/// O factură din D301. `suma`, `baza` și `tva` sunt pentru tot totalul ei.
public struct RandTVA: Equatable, Sendable, Identifiable {
    /// Numărul plății din registru.
    public let operatiune: Int
    public let furnizor: String, document: String
    /// Cea de pe factură.
    public let data: Zi
    public let dinUE: Bool
    public let moneda: String
    /// În zecimi de miime de leu.
    public let curs: Int64
    public let suma: Bani, baza: Bani, tva: Bani
    /// Aceleași valori fără TVA-ul pus de furnizor; `nil` dacă factura nu are TVA.
    public let faraTVA: ValoriTVA?
    /// Ce a ales omul: `true` toată factura, `false` fără TVA-ul ei, `nil` încă nimic.
    public let tvaInBaza: Bool?
    /// Suma și TVA-ul scrise chiar pe factură, în moneda ei; `nil` dacă nu le știm.
    public let valuta: Valuta?, tvaInValuta: Bani?

    public var id: Int { operatiune }
    /// Secțiunile din formular. O factură din UE se trece în amândouă, dar se plătește o singură dată.
    public var sectiuni: String { dinUE ? "4 și 4.1" : "4" }
    public var textCurs: String { "\(curs / 10_000)," + cifre(curs % 10_000, 4) }
    public var total: ValoriTVA { ValoriTVA(suma: suma, baza: baza, tva: tva) }
    /// Factura are TVA, iar omul nu a ales încă ce sumă trece.
    public var nehotarat: Bool { faraTVA != nil && tvaInBaza == nil }
    /// Valorile care intră în formular. Cât nu a ales, cele mari.
    public var ales: ValoriTVA { (tvaInBaza == false ? faraTVA : nil) ?? total }
    /// Cea mai mică și cea mai mare valoare posibilă; aceeași după ce a ales.
    var minim: ValoriTVA { (nehotarat ? faraTVA : nil) ?? ales }
    /// „129,57 lei” sau „între 107,10 și 129,57 lei”.
    public var textTVA: String { interval(minim.tva, ales.tva) }

    /// Căsuțele rândului pentru una dintre cele două sume, în ordinea din formular.
    public func casute(faraTVAulFurnizorului: Bool) -> [Casuta] {
        let v = (faraTVAulFurnizorului ? faraTVA : nil) ?? total
        return [Casuta("Număr document", document), Casuta("Data document", "\(cifre(Int64(data.zi), 2))/\(cifre(Int64(data.luna), 2))/\(data.an)"), Casuta("Valoare în valută", v.suma.cuZecimale(",")), Casuta("Tip valută", moneda),
                Casuta("Curs valutar", textCurs, explicatie: moneda == "RON" ? nil : TexteTVA.curs), Casuta("Bază de impozitare", "\(v.baza.valoare / 100)"), Casuta("TVA datorat", v.tva.cuZecimale(","))]
    }
    /// Căsuțele după alegerea omului. Cât nu a ales, cele care depind de ea nu se pot copia.
    public var casuteAlese: [Casuta] { nehotarat ? deAles(casute(faraTVAulFurnizorului: false), casute(faraTVAulFurnizorului: true)) : casute(faraTVAulFurnizorului: tvaInBaza == false) }
}

/// Tot ce ai cumpărat într-o lună de la un furnizor din UE: un singur rând în D390.
public struct FurnizorUE: Equatable, Sendable, Identifiable {
    public let nume: String, randuri: [RandTVA]
    public var id: Int { randuri[0].operatiune }
    public var areTVA: Bool { randuri.contains { $0.faraTVA != nil } }
    public var nehotarat: Bool { randuri.contains(where: \.nehotarat) }
    /// Alegerea comună facturilor lui cu TVA; `nil` dacă nu e una singură.
    public var tvaInBaza: Bool? { let a = Set(randuri.filter { $0.faraTVA != nil }.map(\.tvaInBaza)); return a.count == 1 ? a.first! : nil }
    public var baza: Bani { randuri.reduce(.zero) { $0 + $1.ales.baza } }
    private var bazaMica: Bani { randuri.reduce(.zero) { $0 + $1.minim.baza } }
    /// „617 lei” sau „între 510 și 617 lei”.
    public var textBaza: String { interval(bazaMica, baza) }

    /// Căsuțele din D390, dacă toate facturile încă nealese ar avea suma cerută.
    public func casute(faraTVAulFurnizorului: Bool) -> [Casuta] { casute(faraTVAulFurnizorului ? bazaMica : baza) }
    private func casute(_ b: Bani) -> [Casuta] {
        [Casuta("Tip operațiune", "S"), Casuta("Țara", "de pe factură", seCopiaza: false), Casuta("Codul de TVA al furnizorului", "de pe factură", seCopiaza: false), Casuta("Denumire", nume), Casuta("Bază de impozitare", "\(b.valoare / 100)")]
    }
    public var casuteAlese: [Casuta] { nehotarat ? deAles(casute(baza), casute(bazaMica)) : casute(baza) }
}

public struct DeclaratieTVA: Equatable, Sendable {
    public let an: Int, luna: Int, randuri: [RandTVA]
    /// TVA-ul de plătit, cât iese și în formular. Cât omul nu a ales la toate facturile cu TVA, cel mai mare.
    public var dePlatit: Bani { randuri.reduce(.zero) { $0 + $1.ales.tva } }
    public var areTVA: Bool { randuri.contains { $0.faraTVA != nil } }
    public var nehotarat: Bool { randuri.contains(where: \.nehotarat) }
    /// Când o factură are deja TVA, legea și ghidul ANAF nu spun la fel: minim fără TVA-ul furnizorului, maxim cu el. `nil` după ce omul a ales.
    public var minim: Bani? { nehotarat ? randuri.reduce(.zero) { $0 + $1.minim.tva } : nil }
    public var maxim: Bani? { nehotarat ? dePlatit : nil }
    /// „150 lei” sau „între 127 și 150 lei”.
    public var textSuma: String { interval(minim ?? dePlatit, dePlatit) }
    /// Doar furnizorii din UE, pentru D390.
    public var randuriUE: [RandTVA] { randuri.filter(\.dinUE) }
    /// Câte unul pentru fiecare furnizor din UE, oricum i-ar fi scris numele: litere mari, diacritice, spații.
    public var furnizoriUE: [FurnizorUE] {
        var ordine: [String] = [], grupe: [String: [RandTVA]] = [:]
        for r in randuriUE { let k = BonCitit.simplu(r.furnizor).filter { !$0.isWhitespace }; if grupe[k] == nil { ordine.append(k) }; grupe[k, default: []].append(r) }
        return ordine.map { FurnizorUE(nume: grupe[$0]![0].furnizor, randuri: grupe[$0]!) }
    }
}

extension Evidenta {
    /// Ce se declară pentru serviciile cumpărate din străinătate într-o lună, fără cele stornate.
    public func declaratiaTVA(an: Int, luna: Int) -> DeclaratieTVA {
        DeclaratieTVA(an: an, luna: luna, randuri: achizitiiExterne(an: an, luna: luna).map { o in
            // Formularul primește cursul pentru o singură unitate, cu 4 zecimale. La monedele cotate la 100 de unități se trece suma în lei.
            let v = o.valuta.flatMap { $0.eBuna ? $0 : nil }, inValuta = v?.unitati == 1 ? v : nil, curs = inValuta?.curs ?? 10_000
            func valori(_ s: Bani) -> ValoriTVA { let baza = Bani.lei(s.ori(curs, din: 1_000_000).valoare); return ValoriTVA(suma: s, baza: baza, tva: baza.procent(Praguri.cotaTVA)) }
            let tot = valori(inValuta?.suma ?? v?.inLei ?? o.suma)
            var fara: Bani?
            if let v, let t = o.tvaInValuta { let s = v.suma - t; fara = inValuta != nil ? s : Valuta(suma: s, moneda: v.moneda, curs: v.curs, unitati: v.unitati).inLei }
            else if v == nil, let t = o.tvaFactura, t > .zero, t < o.suma { fara = o.suma - t }
            return RandTVA(operatiune: o.id, furnizor: o.explicatie, document: o.document, data: o.ziuaFacturii, dinUE: o.origine == .ue, moneda: inValuta?.moneda ?? "RON", curs: curs, suma: tot.suma, baza: tot.baza, tva: tot.tva,
                           faraTVA: fara.map(valori), tvaInBaza: fara == nil ? nil : o.tvaInBaza, valuta: v, tvaInValuta: o.tvaInValuta)
        })
    }
}

/// Cât nu a ales omul, căsuțele care diferă arată asta în loc de o sumă care poate fi greșită.
private func deAles(_ a: [Casuta], _ b: [Casuta]) -> [Casuta] { zip(a, b).map { $0 == $1 ? $0 : Casuta($0.nume, "alege mai sus", seCopiaza: false) } }
private func interval(_ a: Bani, _ b: Bani) -> String { a == b ? "\(b.scurt) lei" : "între \(a.scurt) și \(b.scurt) lei" }
private func cifre(_ n: Int64, _ cate: Int) -> String { let s = String(n); return String(repeating: "0", count: max(0, cate - s.count)) + s }
extension Bani {
    /// 1234,50: fără puncte la mii, ca să se poată lipi într-un formular.
    func cuZecimale(_ semn: String) -> String { "\(valoare / 100)\(semn)" + cifre(valoare % 100, 2) }
    /// Fără „,00” la sumele întregi.
    var scurt: String { text.hasSuffix(",00") ? String(text.dropLast(3)) : text }
}
