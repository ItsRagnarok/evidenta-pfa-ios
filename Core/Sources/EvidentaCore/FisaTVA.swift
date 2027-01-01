// D301 și D390 pe înțelesul omului. Ecranele de pe toate trei doar arată ce e aici; în Kotlin sunt aceleași texte.
// Surse: instrucțiunile D301 (OPANAF 592/2016) și D700 (OPANAF 15/2026); OPANAF 2213/2025 pentru semnătură; Codul fiscal, art. 286 și 317;
// structura D390 (OPANAF 705/2020): țara și codul furnizorului sunt câmpuri separate, codul „fără codul de țară”.

/// Un pas: fraza scurtă, scrisă îngroșat, și rândul mic de sub ea.
public struct PasFormular: Equatable, Sendable, Identifiable {
    public let titlu: String, detaliu: String
    public var id: String { titlu }
    public var text: String { "\(titlu). \(detaliu)" }
    init(_ titlu: String, _ detaliu: String) { self.titlu = titlu; self.detaliu = detaliu }
}
/// Un text gata de copiat. `subButon` e explicația de sub butonul lui.
public struct MesajTVA: Equatable, Sendable, Identifiable { public let buton: String, text: String, subButon: String?; public var id: String { buton } }
/// O cartelă care se deschide la apăsare, doar când e cazul omului.
public struct CartelaPliata: Equatable, Sendable, Identifiable {
    public let cheie: String, titlu: String, text: String
    public var pasi: [PasFormular] = [], mesaje: [MesajTVA] = []
    /// Numărul formularului ANAF de care e nevoie; linkul se arată doar pe calculator.
    public var formular: String?
    public var id: String { cheie }
}
/// O factură în D301 sau un furnizor în D390: rândul care se deschide și căsuțele lui.
public struct RandFisa: Equatable, Sendable, Identifiable {
    public let cheie: String, titlu: String, detaliu: String
    /// TVA-ul în D301, baza în D390.
    public let suma: String
    public let explicatie: String?, casute: [Casuta]
    /// Plățile pentru care se face alegerea „Toată factura / Fără TVA-ul ei”; gol dacă nu e de ales. Se dau la `alegeTVA`.
    public let deAles: [Int]
    /// Ce e ales acum; `nil` dacă nimic.
    public let tvaInBaza: Bool?
    /// Plata care se deschide din „Corectează plata”; `nil` dacă sunt mai multe sau luna e închisă.
    public let deCorectat: Int?
    /// Cele două feluri de căsuțe, cât omul nu a ales.
    let toata: [Casuta]?, fara: [Casuta]?
    public var id: String { cheie }
}

/// Tot ce arată ecranul D301 sau D390.
public struct FisaTVA: Equatable, Sendable {
    /// 301 sau 390.
    public let formular: String
    public let luna: String, antet: String
    /// „De plătit”; `nil` la D390, unde nu se plătește.
    public let titluSuma: String?
    public let suma: String, termen: String, explicatie: String
    /// Ce are de lămurit cu ANAF înainte; `nil` dacă nimic.
    public let atentie: String?
    public let randuri: [RandFisa], pasi: [PasFormular], cartele: [CartelaPliata]
    /// Cu anul, pentru email.
    let termenLung: String

    public var subiect: String { "D\(formular), \(luna)" }
    /// Tot ce îi trebuie omului când trece pe calculator, ca text. `adresa` dă linkul unui formular după număr.
    public func rezumat(adresa: (String) -> String) -> String {
        var t = [subiect]
        func scrie(_ c: [Casuta]) { for x in c { t.append("\(x.nume): \(x.valoare)") } }
        if let titluSuma { t.append("\(titluSuma) \(suma), \(termenLung).") } else { t.append("\(suma). \(termenLung).") }
        if let atentie { t.append(atentie) }
        t.append(""); t.append(TexteTVA.ceScrii)
        for r in randuri {
            t.append(""); t.append("\(r.titlu), \(r.detaliu)")
            if let x = r.explicatie { t.append(x) }
            guard let toata = r.toata, let fara = r.fara else { scrie(r.casute); continue }
            scrie(r.casute.filter { toata.contains($0) })
            t.append("\(TexteTVA.toataFactura):"); scrie(toata.filter { !r.casute.contains($0) })
            t.append("\(TexteTVA.faraTVA):"); scrie(fara.filter { !r.casute.contains($0) })
        }
        t.append(""); t.append("Cum depui")
        for (i, p) in pasi.enumerated() { t.append("\(i + 1). \(p.text)") }
        t.append(""); t.append("Formularul \(formular): \(adresa(formular))"); t.append("Trimiterea: \(TexteTVA.guvernare)")
        if formular == "301" { t.append("IBAN-ul pentru plată: \(TexteTVA.coduriIBAN)") }
        for n in cartele.compactMap(\.formular) { t.append("Codul special de TVA, formularul \(n): \(adresa(n))") }
        return t.joined(separator: "\n")
    }
}

public enum TexteTVA {
    public static let d301 = "D301, TVA la cumpărături din străinătate", d390 = "D390, cumpărături din UE"
    public static let toataFactura = "Toată factura", faraTVA = "Fără TVA-ul ei"
    /// Deasupra celor două variante.
    public static let alege = "Alege după ce îți răspunde ANAF."
    /// Titlul căsuțelor, pe ecran și în textul trimis pe email.
    public static let ceScrii = "Ce scrii în formular"
    /// Cartela portocalie. `n` e câte facturi cu TVA nu au încă o alegere; `nil` la zero. Întrebarea gata scrisă e doar în D301.
    public static func atentie(_ n: Int, e301: Bool) -> String? {
        if n == 0 { return nil }
        return (n == 1 ? "Factura are deja TVA." : "\(numarat(n, "", "facturi")) au deja TVA.") + " " + (!e301 ? "Întrebarea pentru ANAF e gata în D301." : n == 1 ? "Întreabă ANAF care sumă e bună." : "Întreabă ANAF care sume sunt bune.")
    }
    public static let curs = "Cursul BNR dinaintea zilei facturii, cum cere formularul."
    public static let guvernare = "https://www.e-guvernare.ro"
    /// Lista ANAF cu IBAN-urile trezoreriilor, pe județe.
    public static let coduriIBAN = "https://www.anaf.ro/portal/asistenta-contribuabili/info-declarare-fiscala/coduri-iban"

    // Ecranul de adăugare a unei plăți.
    public static let dataFacturii = "Data facturii", subTVA = "Dacă scrie VAT sau Tax pe factură. Altfel lasă gol."
    /// Lângă ziua plății, când documentul spune doar când a fost emis.
    public static let ziuaPlatii = "Aceasta e data facturii. Pune ziua în care ai plătit."
    public static let nuSeamana = "Suma în lei nu seamănă cu cea de pe factură. Dacă e bună, în D301 intră suma în lei."
    public static let tvaGresit = "TVA-ul de pe factură nu e scris corect."
    /// La corectarea unei plăți în valută.
    public static func peFactura(_ factura: Bani, _ moneda: String) -> String { "Pe factură sunt \(factura.text) \(moneda)." }
    public static let faraCurs = "Nu am putut lua cursul BNR, deci în D301 intră suma în lei."
    public static let cursVechi = "Nu am putut lua cursul BNR pentru ziua nouă. În D301 rămâne cel vechi."
    public static func campTVA(_ moneda: String?) -> String { "TVA pe factură, \(moneda.flatMap { $0 == "RON" ? nil : $0 } ?? "lei")" }
    /// Ce urmează după o plată către un furnizor din străinătate; `nil` la cei din România. `ziuaTVA` e prima dintre ziua facturii și a plății.
    public static func nota(_ origine: Origine, _ categorie: Categorie, ziuaTVA: Zi, azi: Zi) -> String? {
        if origine == .romania { return nil }
        if categorie.eProdus { return "La produse din străinătate regula e alta, deci nu intră în D301." }
        let ce = origine == .ue ? "D301 și D390" : "D301", t = Termene.tva(ziuaTVA)
        return t < azi ? "Termenul pentru \(ce) a trecut pe \(t.lung). Depune cât mai repede." : "Până pe \(t.zi) \(Zi.lunile[t.luna - 1]) depui \(ce). Ce scrii în formular găsești în Termene."
    }
    /// Cum a ieșit suma în lei propusă, la cursul din ziua plății.
    public static func conversie(_ factura: Bani, _ moneda: String, _ curs: CursBNR?) -> String {
        guard let c = curs else { return "Factura este de \(factura.text) \(moneda). Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă." }
        return "\(factura.text) \(moneda) × \(c.text)\(c.unitati == 1 ? "" : " la \(c.unitati)"), cursul \(c.oficial ? "BNR" : "BCE (aproximativ, BNR nu răspunde)") din \(c.data.zi) \(Zi.lunile[c.data.luna - 1].prefix(3)), înseamnă \(c.inLei(factura).text) lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
    }
}

extension Termen {
    private var numeLunaDeclarata: String { Zi.lunile[lunaDeclarata.luna - 1] }
    /// Pașii de depunere, aceiași la fiecare; `nil` la celelalte termene.
    public var pasiTVA: [PasFormular]? {
        let luna = "\(numeLunaDeclarata) \(lunaDeclarata.an)"
        switch fel {
        case .d301: return [
            PasFormular("Fă-o de pe calculator", "Îți trebuie semnătură electronică."),
            PasFormular("Descarcă formularul și deschide-l în Adobe Reader", "Pune luna \(luna), CUI-ul fără RO, banca și IBAN-ul tău. Bifează că nu ești înregistrat în scopuri de TVA. Ai cod special de TVA? Pune-l în locul CUI-ului și bifează art. 317."),
            PasFormular("Copiază valorile din «\(TexteTVA.ceScrii)»", "Validează, semnează și trimite pe e-guvernare.ro. Păstrează recipisa."),
            PasFormular("Plătește prin bancă", "În contul de TVA al trezoreriei tale. IBAN-ul e pe anaf.ro, la Coduri IBAN.")]
        case .d390: return [
            PasFormular("Fă-o de pe calculator, odată cu D301", "Îți trebuie semnătură electronică."),
            PasFormular("Descarcă formularul și deschide-l în Adobe Reader", "Pune luna \(luna) și codul special de TVA."),
            PasFormular("Copiază valorile din «\(TexteTVA.ceScrii)»", "Codul de pe factură începe cu două litere, de exemplu IE. Ele sunt țara, restul e codul."),
            PasFormular("Trimite pe e-guvernare.ro", "Întâi validează și semnează. Păstrează recipisa.")]
        default: return nil
        }
    }
}

extension Evidenta {
    /// Ce se vede în lista de termene: cât e de plătit. `nil` la celelalte termene.
    public func detaliuTVA(_ t: Termen) -> String? {
        switch t.fel { case .d301: let l = t.lunaDeclarata; return "De plătit \(declaratiaTVA(an: l.an, luna: l.luna).textSuma)"; case .d390: return "Nu plătești nimic"; default: return nil }
    }

    /// Ecranul unui termen D301 sau D390; `nil` la celelalte termene.
    public func fisaTVA(_ t: Termen, azi: Zi) -> FisaTVA? {
        guard let pasi = t.pasiTVA else { return nil }
        let e301 = t.fel == .d301, l = t.lunaDeclarata, numeLuna = Zi.lunile[l.luna - 1], luna = "\(numeLuna) \(l.an)", d = declaratiaTVA(an: l.an, luna: l.luna), z = t.data.numar - azi.numar, trecut = z < 0
        let termen = e301 ? (trecut ? "termenul a fost" : "până pe") : trecut ? "Termenul a fost" : "Depui până pe"
        func corectat(_ x: [RandTVA]) -> Int? { x.count == 1 && registru.sePoateModifica(x[0].operatiune) ? x[0].operatiune : nil }
        let randuri = e301 ? d.randuri.map { r in
            RandFisa(cheie: "f\(r.operatiune)", titlu: r.furnizor, detaliu: "\(r.document). Secțiunea \(r.sectiuni)", suma: r.textTVA, explicatie: r.dinUE ? "Scrii aceleași valori și în 4, și în 4.1. Plătești o singură dată." : nil, casute: r.casuteAlese,
                     deAles: r.faraTVA != nil ? [r.operatiune] : [], tvaInBaza: r.tvaInBaza, deCorectat: corectat([r]), toata: r.nehotarat ? r.casute(faraTVAulFurnizorului: false) : nil, fara: r.nehotarat ? r.casute(faraTVAulFurnizorului: true) : nil)
        } : d.furnizoriUE.map { f in
            RandFisa(cheie: "u\(f.id)", titlu: f.nume, detaliu: f.randuri.count == 1 ? f.randuri[0].document : numarat(f.randuri.count, "", "facturi"), suma: f.textBaza, explicatie: nil, casute: f.casuteAlese,
                     deAles: f.randuri.filter { $0.faraTVA != nil }.map(\.operatiune), tvaInBaza: f.tvaInBaza, deCorectat: corectat(f.randuri), toata: f.nehotarat ? f.casute(faraTVAulFurnizorului: false) : nil, fara: f.nehotarat ? f.casute(faraTVAulFurnizorului: true) : nil)
        }
        var cartele = [CartelaPliata(cheie: "semnatura", titlu: "Nu ai semnătură electronică?", text: "O iei online de la un furnizor autorizat. O înregistrezi o dată la ANAF, cu formularul 150. Începe din timp.")]
        if !d.randuriUE.isEmpty { cartele.append(codSpecial(e301, numeLuna)) }
        if e301, d.areTVA { cartele.append(areTVA(d)) }
        return FisaTVA(formular: e301 ? "301" : "390", luna: luna, antet: "Pentru \(luna). " + (trecut ? "Termenul a trecut. Depune cât mai repede." : z == 0 ? "Termenul e azi." : z == 1 ? "Mai e o zi." : "Mai sunt \(numarat(z, "", "zile"))."),
                       titluSuma: e301 ? "De plătit" : nil, suma: e301 ? d.textSuma : "Nu plătești nimic", termen: "\(termen) \(t.data.zi) \(Zi.lunile[t.data.luna - 1])", explicatie: e301 ? "TVA pentru ce ai cumpărat din străinătate." : "Spui la ANAF ce ai cumpărat din UE.",
                       atentie: TexteTVA.atentie((e301 ? d.randuri : d.randuriUE).filter(\.nehotarat).count, e301: e301), randuri: randuri, pasi: pasi, cartele: cartele, termenLung: "\(termen) \(t.data.lung)")
    }

    private func codSpecial(_ e301: Bool, _ luna: String) -> CartelaPliata {
        CartelaPliata(cheie: "cod", titlu: "Nu ai cod special de TVA?", text: e301 ? "Nu aștepta codul. D301 o depui și fără el, cu CUI-ul." : "Dacă nu aveai codul în \(luna), întreabă ANAF dacă depui D390.", pasi: [
            PasFormular("Descarcă formularul 700 și deschide-l în Adobe Reader", "Îl faci tot de pe calculator. Nu te face plătitor de TVA."),
            PasFormular("Alege „Declarație de mențiuni”", "La declarația depusă inițial alege \([.pfa, .ii, .if].contains(profil.forma) ? "070" : "formularul cu care te-ai înregistrat la ANAF")."),
            PasFormular("La Secțiunea B, Subsecțiunea VI, bifează punctul 1 litera a)", "Apoi căsuța 3 de la rândul 1.23.1. Codul îl lași gol. Nu completa Subsecțiunea I."),
            PasFormular("Semnează și trimite pe e-guvernare.ro", "Codul e valabil din ziua cererii.")], formular: "700")
    }
    private func areTVA(_ d: DeclaratieTVA) -> CartelaPliata {
        let cu = d.randuri.filter { $0.faraTVA != nil }
        return CartelaPliata(cheie: "tva", titlu: "Factura are deja TVA", text: "Legea spune suma fără TVA-ul furnizorului. Un ghid ANAF spune cu el. Întreabă ANAF din SPV. Dacă nu răspunde până la termen, alege una și depune. O poți corecta după.",
            mesaje: [MesajTVA(buton: "Copiază întrebarea pentru ANAF", text: intrebareANAF(d), subButon: nil)] + cu.map { r in
                MesajTVA(buton: cu.count == 1 ? "Copiază mesajul pentru furnizor" : "Copiază mesajul pentru \(r.furnizor), \(r.document)", text: mesajFurnizor(r)!, subButon: r.dinUE ? "Trimite-l după ce ai codul special. Nu pune CUI-ul în loc." : nil)
            })
    }

    /// Întrebarea pentru ANAF, gata de trimis prin SPV. `nil` dacă nicio factură din lună nu are TVA.
    public func intrebareANAF(an: Int, luna: Int) -> String? { let d = declaratiaTVA(an: an, luna: luna); return d.areTVA ? intrebareANAF(d) : nil }
    private func intrebareANAF(_ d: DeclaratieTVA) -> String {
        var t = ["Bună ziua,", "", "Activitatea mea (\(profil.forma.nume)) nu este înregistrată în scopuri de TVA. În \(Zi.lunile[d.luna - 1]) \(d.an) am cumpărat servicii din străinătate, iar pe factură era deja TVA:"]
        for r in d.randuri where r.faraTVA != nil {
            // Sumele sunt cele scrise pe factură. Dacă nu le știm, lipsesc: cele în lei nu se găsesc pe ea.
            let sume = r.tvaPeFactura { ", \($0.suma.text) \($0.moneda), din care TVA \($1.text) \($0.moneda)" } ?? ""
            t.append("- \(r.furnizor), \(r.dinUE ? "din UE" : "din afara UE"): factura \(r.document) din \(r.data.lung)\(sume)")
        }
        t += ["", "Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?", "Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.", "", "Vă mulțumesc,"]
        t.append(firma.map { "\($0.denumire), CUI \($0.cui)" } ?? nume)
        return t.joined(separator: "\n")
    }

    /// Mesajul în engleză către furnizorul care a pus TVA pe factură. `nil` dacă factura nu are TVA.
    public func mesajFurnizor(_ r: RandTVA) -> String? {
        guard r.faraTVA != nil else { return nil }
        return ["Hello,", "", "Invoice \(r.document), dated \(r.data.iso), includes \(r.tvaPeFactura { "\($1.cuZecimale(".")) \($0.moneda) of VAT" } ?? "VAT").",
                "I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).", "Please send me a corrected invoice without VAT and refund the VAT I paid.", "",
                r.dinUE ? "My EU VAT number: [scrie aici codul tău special de TVA]" : "My Romanian tax number: \(firma?.cui ?? "[scrie aici CUI-ul tău]")", "", "Thank you,", firma?.denumire ?? nume].joined(separator: "\n")
    }
}

private extension RandTVA {
    func tvaPeFactura(_ f: (Valuta, Bani) -> String) -> String? { if let valuta, let tvaInValuta { f(valuta, tvaInValuta) } else { nil } }
}
