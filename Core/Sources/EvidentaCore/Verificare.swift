import Foundation

/// Ce se poate face cu o greșeală găsită.
public enum Reparatie: Equatable, Sendable {
    case sterge(Int), muta(Int, Zi), deschide(Int), termen(Termen), depusa(Termen), bine(String)
}
/// O greșeală sau o nelămurire din registru, din orice an.
public struct Problema: Equatable, Sendable, Identifiable {
    public enum Fel: Int, Sendable { case copie, repetata, dinExtras, ziuaPlatii, suma, peCNP, ziuaNesigura, declaratie, faraDocument }
    public struct Buton: Equatable, Sendable { public let text: String, ce: Reparatie }
    public let fel: Fel, cheie: String, an: Int, operatiune: Int?, titlu: String, text: String, butoane: [Buton]
    public var id: String { cheie }
}

private extension Zi { var intreaga: String { "\(zi) \(Zi.lunile[luna - 1]) \(an)" }; var faraAn: String { "\(zi) \(Zi.lunile[luna - 1])" } }

extension Evidenta {
    /// Trece prin toți anii. `citite` sunt documentele atașate, citite din nou; fără ele se văd doar greșelile din registru.
    public func verifica(azi: Zi, citite: [Int: BonCitit] = [:], areDocument: (Int) -> Bool = { _ in true }) -> [Problema] {
        var r: [Problema] = []
        let vii = registru.vii, copii = dublate
        func ce(_ o: Operatiune) -> String { "\(o.explicatie), \(o.document), \(o.suma.text) lei, din \(o.data.intreaga)." }
        func pune(_ f: Problema.Fel, _ k: String, _ o: Operatiune, _ titlu: String, _ text: String, _ b: [Problema.Buton]) {
            if !eVerificat(k) { r.append(Problema(fel: f, cheie: k, an: o.data.an, operatiune: o.id, titlu: titlu, text: text, butoane: b)) }
        }
        let bine = "E bine așa"
        for o in vii where copii.contains(o.id) {
            let k = "copie-\(o.id)"
            pune(.copie, k, o, "Pusă de două ori", ce(o) + " Se socotește de două ori.", [.init(text: "Șterge copia", ce: .sterge(o.id)), .init(text: Dublura.doua(o), ce: .bine(k))])
        }
        for (a, b) in registru.perechiInZileDiferite where !copii.contains(a.id) && !copii.contains(b.id) {
            let k = Self.cheieRepetata(a, b), cuAn = a.data.an != b.data.an
            pune(.repetata, k, b, "Aceeași factură, în două zile", "\(b.explicatie), \(b.document), \(b.suma.text) lei, pe \(a.data.intreaga) și pe \(b.data.intreaga).",
                 [.init(text: "Șterge-o pe cea din \(cuAn ? a.data.intreaga : a.data.faraAn)", ce: .sterge(a.id)), .init(text: "Șterge-o pe cea din \(cuAn ? b.data.intreaga : b.data.faraAn)", ce: .sterge(b.id)), .init(text: Dublura.doua(b), ce: .bine(k))])
        }
        // Documentul pus doar la plata din extras s-ar pierde odată cu ea, deci atunci nu se propune ștergerea ei.
        var dinExtras = Set<Int>()
        for (b, s) in perechiDinExtras where !areDocument(b.id) || areDocument(s.id) {
            let k = Self.cheieExtras(b.id, s.id); dinExtras.insert(b.id)
            pune(.dinExtras, k, s, "Pusă și din extras, și de mână", ce(s) + " Din extras: \(b.explicatie), \(b.suma.text) lei, din \(b.data.intreaga). Dacă e aceeași \(s.fel.esteIncasare ? "încasare" : "plată"), se socotește de două ori.",
                 [.init(text: "E aceeași, șterge-o pe cea din extras", ce: .sterge(b.id)), .init(text: Dublura.doua(s), ce: .bine(k))])
        }
        for o in vii where !o.fel.esteIncasare && !copii.contains(o.id) {
            // Ziua din extrasul bancar e cea bună, orice ar scrie pe document.
            let dinBanca = o.sursa != nil
            if let c = citite[o.id] {
                if !dinBanca, let z = c.platita, z != o.data, z <= azi {
                    let k = "ziua-\(o.id)-\(o.data.iso)-\(z.iso)"
                    pune(.ziuaPlatii, k, o, "Ziua plății e alta", ce(o) + " Pe document scrie că ai plătit pe \(z.intreaga)." + (z.an != o.data.an ? " Se scade în \(z.an), nu în \(o.data.an)." : ""),
                         [.init(text: "Mut-o pe \(z.intreaga)", ce: .muta(o.id, z)), .init(text: bine, ce: .bine(k))])
                } else if !dinBanca, c.ziuaPlatiiLipseste, c.data == o.data, o.data.luna == 12 {
                    let k = "nesigura-\(o.id)-\(o.data.iso)"
                    pune(.ziuaNesigura, k, o, "În ce zi ai plătit?", ce(o) + " Aceasta e data facturii. Dacă ai plătit-o în ianuarie, se scade în \(o.data.an + 1).",
                         [.init(text: "Am plătit atunci", ce: .bine(k)), .init(text: "Schimbă ziua", ce: .deschide(o.id))])
                }
                if c.moneda == "RON", o.valuta == nil, o.origine == .romania, let t = c.total, t > .zero, t != o.suma {
                    let k = "suma-\(o.id)-\(o.suma.valoare)-\(t.valoare)"
                    pune(.suma, k, o, "Suma e alta pe document", ce(o) + " Pe document citesc \(t.text) lei.", [.init(text: "Modifică plata", ce: .deschide(o.id)), .init(text: bine, ce: .bine(k))])
                }
                if c.peCNP {
                    let k = "cnp-\(o.id)"
                    pune(.peCNP, k, o, "Factura e pe CNP", ce(o) + " E făcută pe numele tău, nu pe activitate. ANAF poate să nu accepte cheltuiala. Cere-i furnizorului una cu CUI-ul tău.", [.init(text: "Vezi plata", ce: .deschide(o.id)), .init(text: bine, ce: .bine(k))])
                }
            }
            if lipsesteFactura(o, areDocument: areDocument), !dinExtras.contains(o.id) {
                let k = "document-\(o.id)"
                pune(.faraDocument, k, o, "Lipsește factura", ce(o) + " Fără document, cheltuiala nu se poate dovedi.", [.init(text: "Pune documentul", ce: .deschide(o.id)), .init(text: bine, ce: .bine(k))])
            }
        }
        for an in Set(vii.map(\.data.an)).sorted() where an < azi.an {
            guard let t = Termene.pentru(profil, anVenit: an).first(where: { $0.fel == .d212 }), t.data < azi, !esteGata(t) else { continue }
            r.append(Problema(fel: .declaratie, cheie: "d212-\(an)", an: an, operatiune: nil, titlu: "Ai depus declarația pe \(an)?", text: "Termenul a fost \(t.data.intreaga).", butoane: [.init(text: "Am depus-o", ce: .depusa(t)), .init(text: "Vezi ce depui", ce: .termen(t))]))
        }
        return r.sorted { ($1.an, $0.fel.rawValue, $0.cheie) < ($0.an, $1.fel.rawValue, $1.cheie) }
    }

    /// Lunile pe care le atinge o reparație.
    private func atinse(_ r: Reparatie) -> [Zi] {
        switch r {
        case .sterge(let id): registru.operatiuni.filter { $0.id == id || $0.id == perecheaScrisa(id) }.map(\.data)
        case .muta(let id, let z): registru.operatiuni.filter { $0.id == id }.map(\.data) + [z]
        default: []
        }
    }
    /// Plata scrisă de mână care e aceeași cu cea din extras, dacă `id` e din extras.
    private func perecheaScrisa(_ id: Int) -> Int? { perechiDinExtras.first { $0.banca.id == id }?.scrisa.id }
    /// Ce trebuie să știe omul înainte de reparație; `nil` dacă nimic.
    public func atentie(_ r: Reparatie, azi: Zi) -> String? { atentie(luni: atinse(r), azi: azi) }
    /// Ce trebuie să știe înainte să deschidă din nou o lună închisă.
    public func atentieDeschidere(an: Int, luna: Int, azi: Zi) -> String? { atentie(luni: [Zi(an, luna, 1)], azi: azi) }
    private func atentie(luni l: [Zi], azi: Zi) -> String? {
        var t: [String] = []
        if let z = l.filter({ registru.esteInchisa(an: $0.an, luna: $0.luna) }).min() { t.append("Luna \(Zi.lunile[z.luna - 1]) \(z.an) e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini.") }
        let ani = Set(l.map(\.an)).filter { an in Termene.pentru(profil, anVenit: an).contains { $0.fel == .d212 && ($0.data < azi || esteGata($0)) } }.sorted()
        if !ani.isEmpty { t.append("Dacă ai depus deja declarația pe \(ani.map(String.init).joined(separator: " și ")), depui una rectificativă, fiindcă sumele se schimbă.") }
        return t.isEmpty ? nil : t.joined(separator: " ")
    }
    public mutating func repara(_ r: Reparatie) throws(EroareRegistru) {
        if let z = atinse(r).filter({ registru.esteInchisa(an: $0.an, luna: $0.luna) }).min() { redeschideLuna(an: z.an, luna: z.luna) }
        switch r {
        // Din bancă rămân ziua, suma și cheia, ca extrasul să n-o aducă din nou.
        case .sterge(let id): if let s = perecheaScrisa(id) { try uneste(id, in: s) } else { try sterge(id) }
        case .muta(let id, let z): try mutaZiua(id, z)
        case .depusa(let t): bifeaza(t, gata: true)
        case .bine(let k): marcheazaVerificat(k)
        case .deschide, .termen: break
        }
    }
}
