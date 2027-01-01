import UIKit
import Observation
import EvidentaCore

/// Ce scrie pe documentele plăților, citit pe telefon și ținut minte, ca verificarea registrului să nu le ia de la capăt.
/// Fișierul stă lângă registru, protejat la fel, și se șterge odată cu el.
@MainActor @Observable
final class Citite {
    /// Doar ce folosește verificarea; numele și restul textului nu se păstrează.
    struct Bon: Codable, Sendable {
        let data: Zi?, platita: Zi?, total: Bani?, moneda: String, ziuaPlatiiLipseste: Bool, peCNP: Bool
        init(_ b: BonCitit) { data = b.data; platita = b.platita; total = b.total; moneda = b.moneda; ziuaPlatiiLipseste = b.ziuaPlatiiLipseste; peCNP = b.peCNP }
        var citit: BonCitit {
            var b = BonCitit(linii: [])
            b.data = data; b.platita = platita; b.total = total; b.moneda = moneda; b.ziuaPlatiiLipseste = ziuaPlatiiLipseste; b.peCNP = peCNP
            return b
        }
        /// Fără nicio dată și fără sumă nu e nimic de comparat.
        var gol: Bool { data == nil && platita == nil && total == nil }
    }
    /// Mărimea și ora fișierului spun repede că e același; amprenta hotărăște când diferă.
    struct Semn: Codable, Equatable, Sendable { let marime: Int, schimbat: Double }
    struct Rand: Codable, Sendable { var semn: Semn; let amprenta: String, bon: Bon }
    private struct Fisier: Codable { let cititor: Int, randuri: [Int: Rand] }
    /// Crește când citirea documentelor se schimbă, ca ele să se citească din nou.
    private static let cititor = 1

    private(set) var bonuri: [Int: BonCitit] = [:]
    /// Crește la fiecare schimbare din `bonuri`.
    private(set) var versiune = 0
    private(set) var lucreaza = false
    /// Câte s-au citit din cele noi, la trecerea de acum.
    private(set) var facute = 0
    private(set) var total = 0
    /// Documente care nu s-au putut deschide acum; data viitoare se încearcă din nou.
    private var nedeschise: Set<Int> = []
    /// Documentele din care nu s-a înțeles nimic.
    var necitite: Int { _ = versiune; return nedeschise.union(randuri.filter { $0.value.bon.gol }.keys).count }

    @ObservationIgnored private var randuri: [Int: Rand] = [:]
    @ObservationIgnored private let fisier: URL?
    @ObservationIgnored private var curent: Task<Void, Never>?
    /// Crește la golire: ce se citea pentru registrul dinainte se aruncă.
    @ObservationIgnored private var sesiune = 0

    init(fisier: URL?) {
        self.fisier = fisier
        guard let fisier, let d = try? Data(contentsOf: fisier), let f = try? JSONDecoder().decode(Fisier.self, from: d), f.cititor == Self.cititor else { return }
        randuri = f.randuri; bonuri = f.randuri.mapValues(\.bon.citit)
    }

    /// Citește documentele noi, unul câte unul. Cât merge o trecere, a doua o așteaptă și ia doar ce a apărut între timp.
    func citeste(_ d: Depozit, siNecitite: Bool = false) async {
        let inainte = curent, t = Task(priority: .utility) { await inainte?.value; await self.ruleaza(d, siNecitite) }
        curent = t; await t.value
    }
    private func ruleaza(_ d: Depozit, _ siNecitite: Bool) async {
        guard let r = d.evidenta?.registru else { return }
        let s = sesiune, stornate = Set(r.operatiuni.compactMap(\.storneaza))
        let documente = r.operatiuni.filter { !$0.fel.esteIncasare && $0.storneaza == nil && !stornate.contains($0.id) }.compactMap { o in d.pozaBon(o.id).map { (id: o.id, loc: $0) } }
        lucreaza = true; facute = 0; total = 0; nedeschise = []
        defer { if s == sesiune { lucreaza = false } }
        let ids = Set(documente.map(\.id)), plecate = randuri.keys.filter { !ids.contains($0) }
        if !plecate.isEmpty { for id in plecate { scoate(id) }; scrie() }
        let gasite = await Self.noi(documente, siNecitite ? randuri.filter { !$0.value.bon.gol } : randuri)
        guard s == sesiune else { return }
        // Cât s-a căutat, un document s-a putut schimba; atunci rândul lui a fost scos și nu se pune la loc.
        for (id, x) in gasite.laFel where randuri[id] != nil { randuri[id] = x }
        if !gasite.laFel.isEmpty { scrie() }
        total = gasite.noi.count
        for (id, loc) in gasite.noi {
            // În fundal iOS nu lasă citirea pozelor; restul se citesc la întoarcerea în aplicație.
            guard UIApplication.shared.applicationState != .background else { return }
            let x = await Self.citeste(loc), acum = Self.semn(loc)
            guard s == sesiune else { return }
            if let x, x.bon.gol, UIApplication.shared.applicationState == .background { return }
            if let x, x.semn == acum { randuri[id] = x; bonuri[id] = x.bon.citit; scrie() } else if x == nil, acum != nil { nedeschise.insert(id) }
            versiune += 1; facute += 1
        }
    }
    /// Documentul s-a schimbat sau a dispărut: ce știam despre el nu mai e valabil.
    func uita(_ id: Int) { guard randuri[id] != nil else { return }; scoate(id); scrie() }
    private func scoate(_ id: Int) { randuri[id] = nil; bonuri[id] = nil; versiune += 1 }
    func goleste() throws {
        sesiune += 1; randuri = [:]; bonuri = [:]; nedeschise = []; lucreaza = false; versiune += 1
        if let fisier, FileManager.default.fileExists(atPath: fisier.path) { try FileManager.default.removeItem(at: fisier) }
    }
    /// Dacă nu se poate scrie, documentele se citesc din nou la pornirea următoare.
    private func scrie() {
        guard let fisier, let d = try? JSONEncoder().encode(Fisier(cititor: Self.cititor, randuri: randuri)) else { return }
        try? d.write(to: fisier, options: [.atomic, .completeFileProtection])
    }

    // MARK: În afara ecranului
    private nonisolated static func semn(_ u: URL) -> Semn? {
        guard let a = try? FileManager.default.attributesOfItem(atPath: u.path), let m = (a[.size] as? NSNumber)?.intValue, let z = a[.modificationDate] as? Date else { return nil }
        return Semn(marime: m, schimbat: z.timeIntervalSinceReferenceDate)
    }
    /// Ce e de citit, plus documentele puse din nou la fel, cărora li s-a schimbat doar ora.
    @concurrent private static func noi(_ l: [(id: Int, loc: URL)], _ stiute: [Int: Rand]) async -> (noi: [(Int, URL)], laFel: [Int: Rand]) {
        var noi: [(Int, URL)] = [], laFel: [Int: Rand] = [:]
        for (id, loc) in l {
            guard var x = stiute[id] else { noi.append((id, loc)); continue }
            guard let s = semn(loc), s != x.semn else { continue }
            if (try? Data(contentsOf: loc))?.amprenta == x.amprenta { x.semn = s; laFel[id] = x } else { noi.append((id, loc)) }
        }
        return (noi, laFel)
    }
    @concurrent private static func citeste(_ u: URL) async -> Rand? {
        guard let s = semn(u), let d = try? Data(contentsOf: u) else { return nil }
        return Rand(semn: s, amprenta: d.amprenta, bon: Bon(await CititorBon.citeste(d)))
    }
}

extension Depozit {
    /// Documentele noi se citesc singure, fără să țină ecranul pe loc.
    func citesteInFundal() { Task(priority: .utility) { await citite.citeste(self) } }
    /// Greșelile de văzut, în afară de facturile lipsă, care au rândul lor pe Acasă.
    var deVerificat: Int { probleme.filter { $0.fel != .faraDocument }.count }

    /// Face reparația aleasă. Lunile închise se deschid din nou, cum a spus `atentie`.
    func repara(_ r: Reparatie) throws {
        guard case .sterge(let id) = r else { try modifica { try $0.repara(r) }; return }
        // Documentul nu se pierde odată cu dublura: dacă cealaltă nu are, îi rămâne ei.
        if let m = mostenitoarea(id), let d = try document(id) { try ataseaza(d, la: m.id) }
        try sterge(id, redeschide: true)
    }
    /// Cealaltă operațiune, aceeași ca `id`, care nu are document și îl primește pe al ei.
    func mostenitoarea(_ id: Int) -> Operatiune? {
        guard pozaBon(id) != nil, let r = evidenta?.registru, let o = r.operatiuni.first(where: { $0.id == id }),
              let d = r.dublura(plata: !o.fel.esteIncasare, document: o.document, nume: o.explicatie, suma: o.suma, data: o.data, fara: id), d.fel != .altaSuma, stareDocument(d.operatiune.id) == .lipsa else { return nil }
        return d.operatiune
    }
}
