import Foundation

/// O operațiune din registru care seamănă cu cea care se adaugă acum.
public struct Dublura: Equatable, Sendable {
    public enum Fel: Sendable {
        /// Aceeași factură, sumă și zi: nu se mai adaugă.
        case identica
        /// Aceeași factură și sumă, în altă zi: poate fi a doua rată, deci hotărăște omul.
        case altaZi
        /// Același număr și nume, altă sumă: o altă tranșă, doar de știut.
        case altaSuma
    }
    public let operatiune: Operatiune, fel: Fel
    private var ce: String { operatiune.fel.esteIncasare ? "încasarea" : "plata" }
    private var zi: String { "\(operatiune.data.zi) \(Zi.lunile[operatiune.data.luna - 1]) \(operatiune.data.an)" }
    public var titlu: String { fel == .identica ? "O ai deja în registru" : "E aceeași factură?" }
    public var text: String {
        "Ai deja \(ce) \(operatiune.document), de \(operatiune.suma.text) lei, din \(zi)." + (fel == .identica ? " Nu o mai adaug, ca să nu se socotească de două ori." : "")
    }
    /// Plata există, dar cu altă zi: de obicei a fost pusă cu data facturii.
    public func butonMuta(_ z: Zi) -> String { "Mut-o pe \(z.zi) \(Zi.lunile[z.luna - 1]) \(z.an)" }
    public var butonAlta: String { operatiune.fel.esteIncasare ? "E altă încasare" : "E altă plată" }
}

extension Registru {
    /// Litere și cifre, fără spații și semne: „FF-431893” și „ff 431893” sunt același număr.
    private static func cheie(_ s: String) -> String { BonCitit.simplu(s).filter { $0.isLetter || $0.isNumber } }
    private static func acelasiNume(_ a: String, _ b: String) -> Bool { a == b || min(a.count, b.count) >= 4 && (a.hasPrefix(b) || b.hasPrefix(a)) }
    /// Fără stornări și fără cele stornate.
    var vii: [Operatiune] { let s = Set(operatiuni.compactMap(\.storneaza)); return operatiuni.filter { $0.storneaza == nil && !s.contains($0.id) } }

    /// Cea mai apropiată operațiune cu același număr; `fara` e cea care se modifică acum.
    public func dublura(plata: Bool, document: String, nume: String, suma: Bani, data: Zi, fara id: Int? = nil) -> Dublura? {
        let d = Self.cheie(document), n = Self.cheie(nume); if !d.contains(where: \.isNumber) { return nil }
        var gasit: Dublura?
        for o in vii where o.id != id && o.fel.esteIncasare != plata && Self.cheie(o.document) == d {
            let numele = Self.acelasiNume(Self.cheie(o.explicatie), n)
            if o.suma == suma, o.data == data, numele { return Dublura(operatiune: o, fel: .identica) }
            if o.suma == suma, numele || o.data == data { gasit = Dublura(operatiune: o, fel: .altaZi) }
            else if numele, gasit?.fel != .altaZi { gasit = Dublura(operatiune: o, fel: .altaSuma) }
        }
        return gasit
    }
    private struct Cheie: Hashable { let intrare: Bool, document: String, nume: String, suma: Int64, zi: Int }
    /// Grupurile cu același număr, nume, sumă și zi, în ordinea în care au fost puse. Cele aduse din bancă sau din Oblio au regula lor și pot semăna cu adevărat, deci nu se socotesc copii.
    private var repetate: [[Operatiune]] {
        var g: [Cheie: [Operatiune]] = [:]
        for o in vii { let d = Self.cheie(o.document); if d.contains(where: \.isNumber) { g[Cheie(intrare: o.fel.esteIncasare, document: d, nume: Self.cheie(o.explicatie), suma: o.suma.valoare, zi: o.data.numar), default: []].append(o) } }
        return g.values.filter { x in x.count > 1 && x.contains { $0.sursa == nil } }.sorted { $0[0].id < $1[0].id }
    }
    /// Copiile care rămân de văzut de om, de exemplu dintr-o lună închisă. Prima nu e printre ele.
    public var dublate: Set<Int> { Set(repetate.flatMap { x in x.filter { $0.sursa == nil }.dropFirst(x.contains { $0.sursa != nil } ? 0 : 1).map(\.id) }) }
    /// Aceeași factură și sumă, în două zile: poate fi plătită în rate sau pusă a doua oară cu altă zi. Dacă amândouă vin din bancă, sunt chiar două.
    var perechiInZileDiferite: [(Operatiune, Operatiune)] {
        var r: [(Operatiune, Operatiune)] = [], g: [String: [Operatiune]] = [:]
        for o in vii { let d = Self.cheie(o.document); if d.contains(where: \.isNumber) { g["\(o.fel.esteIncasare)-\(d)-\(o.suma.valoare)", default: []].append(o) } }
        for x in g.values where x.count > 1 {
            let l = x.sorted { ($0.data, $0.id) < ($1.data, $1.id) }
            for i in l.indices.dropFirst() { if let a = l[..<i].last(where: { Self.acelasiNume(Self.cheie($0.explicatie), Self.cheie(l[i].explicatie)) }), a.data != l[i].data, a.sursa == nil || l[i].sursa == nil { r.append((a, l[i])) } }
        }
        return r.sorted { $0.1.id < $1.1.id }
    }
    /// Copiile care se șterg singure. Rămâne cea venită din bancă, altfel prima care are document, altfel prima. Nu se pierde niciun document și nu se umblă în lunile închise.
    public func copiiDeSters(areDocument: (Int) -> Bool) -> [Operatiune] { copii(areDocument, verificat: { _ in false }) }
    fileprivate func copii(_ areDocument: (Int) -> Bool, verificat: (Int) -> Bool) -> [Operatiune] {
        repetate.filter { x in !x.contains { verificat($0.id) } }.flatMap { x -> [Operatiune] in
            let ramane = x.first { $0.sursa != nil } ?? x.first { areDocument($0.id) } ?? x[0]
            if !areDocument(ramane.id), x.contains(where: { areDocument($0.id) }) { return [] }
            return x.filter { $0.id != ramane.id && $0.sursa == nil && sePoateSterge($0.id) }
        }
    }
    /// Ce a făcut aplicația singură, pe scurt.
    public static func textCopii(_ l: [Operatiune]) -> String {
        var v: [String] = []; for o in l { let t = "\(o.document), \(o.explicatie)"; if !v.contains(t) { v.append(t) } }
        let care = v.prefix(3).joined(separator: "; ") + (v.count > 3 ? " și altele" : "")
        return "Am șters \(numarat(l.count, "o copie", "copii")) din registru: \(care). A rămas câte una singură."
    }
}
extension Evidenta {
    /// Copiile care se șterg singure, fără cele despre care omul a spus că nu sunt copii: altfel s-ar șterge când luna lor se deschide din nou.
    public func copiiDeSters(areDocument: (Int) -> Bool) -> [Operatiune] { registru.copii(areDocument, verificat: { eVerificat("copie-\($0)") }) }
}
