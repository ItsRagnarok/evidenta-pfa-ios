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
        /// Plata e deja adusă din extras, fără factură: cea de acum e, de obicei, chiar factura ei.
        case dinExtras
    }
    public let operatiune: Operatiune, fel: Fel
    private var ce: String { operatiune.fel.esteIncasare ? "încasarea" : "plata" }
    private var zi: String { "\(operatiune.data.zi) \(Zi.lunile[operatiune.data.luna - 1]) \(operatiune.data.an)" }
    public var titlu: String { switch fel { case .identica: "O ai deja în registru"; case .dinExtras: "E plata din extras?"; default: "E aceeași factură?" } }
    public var text: String {
        if fel == .dinExtras { return "Ai deja în registru o plată din extras: \(operatiune.explicatie), \(operatiune.suma.text) lei, din \(zi), fără factură. Dacă e aceeași, pun factura la ea, ca să nu se socotească de două ori." }
        return aiDeja + (fel == .identica ? " Nu o mai adaug, ca să nu se socotească de două ori." : "")
    }
    private var aiDeja: String { "Ai deja \(ce) \(operatiune.document), de \(operatiune.suma.text) lei, din \(zi)." }
    /// La modificare operațiunea există deja, deci nu se poate spune că nu se mai adaugă: omul hotărăște dacă sunt chiar două.
    public var textLaModificare: String { aiDeja + (fel == .identica ? " Dacă salvezi așa, rămân două la fel și se socotesc amândouă." : "") }
    /// Plata există, dar cu altă zi: de obicei a fost pusă cu data facturii.
    public func butonMuta(_ z: Zi) -> String { "Mut-o pe \(z.zi) \(Zi.lunile[z.luna - 1]) \(z.an)" }
    public var butonAlta: String { operatiune.fel.esteIncasare ? "E altă încasare" : "E altă plată" }
    public var butonDoua: String { Self.doua(operatiune) }
    public static let butonPune = "Pune factura la ea"
    static func doua(_ o: Operatiune) -> String { o.fel.esteIncasare ? "Sunt două încasări" : "Sunt două plăți" }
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
    private func repetate(_ fara: Set<Int>) -> [[Operatiune]] {
        var g: [Cheie: [Operatiune]] = [:]
        for o in vii where !fara.contains(o.id) { let d = Self.cheie(o.document); if d.contains(where: \.isNumber) { g[Cheie(intrare: o.fel.esteIncasare, document: d, nume: Self.cheie(o.explicatie), suma: o.suma.valoare, zi: o.data.numar), default: []].append(o) } }
        return g.values.filter { x in x.count > 1 && x.contains { $0.sursa == nil } }.sorted { $0[0].id < $1[0].id }
    }
    /// Copiile care rămân de văzut de om, de exemplu dintr-o lună închisă. Prima nu e printre ele.
    public var dublate: Set<Int> { dublate(fara: []) }
    /// `fara`: cele despre care omul a spus că sunt chiar două. Vezi `Evidenta.dublate`.
    func dublate(fara: Set<Int>) -> Set<Int> { Set(repetate(fara).flatMap { x in x.filter { $0.sursa == nil }.dropFirst(x.contains { $0.sursa != nil } ? 0 : 1).map(\.id) }) }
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
    public func copiiDeSters(fara: Set<Int> = [], areDocument: (Int) -> Bool) -> [Operatiune] {
        repetate(fara).flatMap { x -> [Operatiune] in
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

    // MARK: Plata din extras și factura ei
    /// Banii pleacă de obicei după factură, uneori cu câteva zile înainte. La o factură în valută suma din bancă diferă puțin, deci trebuie și numele.
    private static func potrivire(_ banca: Operatiune, _ nume: String, _ suma: Bani, _ data: Zi, _ v: Valuta?) -> (numele: Bool, zile: Int)? {
        let numele = acelasiNume(cheie(banca.explicatie), cheie(nume)), z = banca.data.numar - data.numar
        guard (-5...31).contains(z), banca.suma == suma || numele && v?.eBuna == true && v?.seamanaCu(banca.suma) == true else { return nil }
        return (numele, abs(z))
    }
    /// Plata din extras, fără factură, care pare să fie cea care se adaugă acum. Cu numele la fel e prima, apoi cea mai apropiată.
    public func dinExtras(nume: String, suma: Bani, data: Zi, valuta: Valuta? = nil, areDocument: (Int) -> Bool) -> Dublura? {
        vii.compactMap { o in o.cereFactura && !areDocument(o.id) ? Self.potrivire(o, nume, suma, data, valuta).map { (o, $0) } : nil }
            .min { ($0.1.numele ? 0 : 1, $0.1.zile, $0.0.id) < ($1.1.numele ? 0 : 1, $1.1.zile, $1.0.id) }.map { Dublura(operatiune: $0.0, fel: .dinExtras) }
    }
    /// Plățile care sunt și din extras, și scrise de mână. Fără același nume, doar dacă sunt la cel mult 5 zile. Fiecare intră într-o singură pereche.
    func perechiDinExtras(fara: Set<Int>, respinse: (Operatiune, Operatiune) -> Bool) -> [(banca: Operatiune, scrisa: Operatiune)] {
        let scrise = vii.filter { !$0.fel.esteIncasare && $0.sursa == nil && $0.mod == .banca && !fara.contains($0.id) }
        var l: [(Operatiune, Operatiune, Int, Int)] = []
        for b in vii where b.cereFactura {
            for s in scrise where !respinse(b, s) {
                guard let p = Self.potrivire(b, s.explicatie, s.suma, s.data, s.categorie == .echipament ? nil : s.valuta), p.numele || p.zile <= 5 else { continue }
                l.append((b, s, p.numele ? 0 : 1, p.zile))
            }
        }
        var luate = Set<Int>(), r: [(banca: Operatiune, scrisa: Operatiune)] = []
        for (b, s, _, _) in l.sorted(by: { ($0.2, $0.3, $0.0.id, $0.1.id) < ($1.2, $1.3, $1.0.id, $1.1.id) }) where !luate.contains(b.id) && !luate.contains(s.id) { luate.formUnion([b.id, s.id]); r.append((b, s)) }
        return r
    }
}

extension Evidenta {
    /// Cele despre care omul a spus „Sunt două plăți”: nu mai sunt copii, orice s-ar întâmpla cu luna sau cu documentele lor.
    private var confirmate: Set<Int> {
        var r = Set<Int>()
        for k in cheiVerificate {
            let p = k.split(separator: "-"), n = p.dropFirst().compactMap { Int($0) }
            if p.first == "copie", n.count == 1 { r.insert(n[0]) }
            // Au fost confirmate când aveau zile diferite; mutate pe aceeași zi, rămân tot două.
            if p.first == "repetata", n.count == 2 { r.insert(n[1]) }
        }
        return r
    }
    /// Copiile de văzut de om, fără cele confirmate de el.
    public var dublate: Set<Int> { registru.dublate(fara: confirmate) }
    /// Copiile care se șterg singure. Ce a confirmat omul nu se șterge niciodată.
    public func copiiDeSters(areDocument: (Int) -> Bool) -> [Operatiune] { registru.copiiDeSters(fara: confirmate, areDocument: areDocument) }
    /// Omul a spus că operațiunea nu e o copie.
    public mutating func suntDoua(_ id: Int) { marcheazaVerificat("copie-\(id)") }

    static func cheieExtras(_ banca: Int, _ scrisa: Int) -> String { "extras-\(banca)-\(scrisa)" }
    /// Omul a spus că plata scrisă acum nu e cea din extras.
    public mutating func altaDecatInExtras(_ banca: Int, _ scrisa: Int) { marcheazaVerificat(Self.cheieExtras(banca, scrisa)) }
    var perechiDinExtras: [(banca: Operatiune, scrisa: Operatiune)] { registru.perechiDinExtras(fara: dublate) { eVerificat(Self.cheieExtras($0.id, $1.id)) } }
    /// Plata adusă din extras nu are nici factură, nici document, iar omul nu a spus că e bine așa.
    public func lipsesteFactura(_ o: Operatiune, areDocument: (Int) -> Bool) -> Bool { o.cereFactura && !registru.esteStornata(o.id) && !eVerificat("document-\(o.id)") && !areDocument(o.id) }
}
