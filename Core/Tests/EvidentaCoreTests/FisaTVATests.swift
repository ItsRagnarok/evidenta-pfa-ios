import XCTest
@testable import EvidentaCore

/// Aceleași cazuri ca FisaTVATest din Kotlin. Furnizori și cursuri inventate.
final class FisaTVATests: XCTestCase {
    private let eur = Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000)
    private func gol(_ f: Forma = .pfa) -> Evidenta { var e = Evidenta(nume: "Ana Exemplu PFA", profil: .init(forma: f, regim: .real)); e.firma = Firma(cui: "12345674", denumire: "ANA EXEMPLU PFA", regCom: "", adresa: "", caen: "", deLa: ""); return e }
    private func cuTVA(_ f: Forma = .pfa) throws -> Evidenta {
        var e = gol(f)
        try e.plata(data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, valuta: eur, tvaFactura: Bani(10_710))
        try e.plata(data: Zi(2026, 12, 15), document: "US-2", explicatie: "Sample Inc", suma: Bani(8_800), mod: .banca, categorie: .servicii, origine: .afaraUE, valuta: Valuta(suma: Bani(2_000), moneda: "USD", curs: 44_000))
        return e
    }
    private let d301 = Termen(fel: .d301, data: Zi(2027, 1, 25)), d390 = Termen(fel: .d390, data: Zi(2027, 1, 25)), azi = Zi(2026, 12, 31)
    private func adresa(_ n: String) -> String { "https://exemplu.ro/formular/\(n)" }

    func testFisa301() throws {
        let e = try cuTVA(), f = try XCTUnwrap(e.fisaTVA(d301, azi: azi))
        XCTAssertEqual([f.formular, f.luna, f.antet, f.titluSuma, f.suma, f.termen, f.explicatie, f.atentie], ["301", "decembrie 2026", "Pentru decembrie 2026. Mai sunt 25 de zile.", "De plătit", "între 125,58 și 148,05 lei", "până pe 25 ianuarie", "TVA pentru ce ai cumpărat din străinătate.", "Factura are deja TVA. Întreabă ANAF care sumă e bună."])
        let a = f.randuri[0], b = f.randuri[1]; XCTAssertEqual([a.titlu, a.detaliu, a.suma], ["Exemplu Ltd", "F-1. Secțiunea 4 și 4.1", "între 107,10 și 129,57 lei"]); XCTAssertEqual(a.deAles, [1]); XCTAssertNil(a.tvaInBaza); XCTAssertEqual(a.deCorectat, 1); XCTAssertNotNil(a.explicatie)
        XCTAssertEqual([b.titlu, b.detaliu, b.suma], ["Sample Inc", "US-2. Secțiunea 4", "18,48 lei"]); XCTAssertTrue(b.deAles.isEmpty); XCTAssertNil(b.explicatie); XCTAssertEqual(b.casute[4].explicatie, "Cursul BNR dinaintea zilei facturii, cum cere formularul.")
        XCTAssertEqual(f.cartele.map(\.cheie), ["semnatura", "cod", "tva"]); XCTAssertEqual(f.cartele[2].mesaje.map(\.buton), ["Copiază întrebarea pentru ANAF", "Copiază mesajul pentru furnizor"]); XCTAssertEqual(f.cartele[2].mesaje[1].subButon, "Trimite-l după ce ai codul special. Nu pune CUI-ul în loc.")
        XCTAssertEqual(f.cartele[2].mesaje[0].text, e.intrebareANAF(an: 2026, luna: 12)); XCTAssertTrue(f.cartele[1].text.hasPrefix("Nu aștepta codul.")); XCTAssertEqual(f.cartele[1].formular, "700"); XCTAssertEqual(f.cartele[2].text, "Legea spune suma fără TVA-ul furnizorului. Un ghid ANAF spune cu el. Întreabă ANAF din SPV. Dacă nu răspunde până la termen, alege una și depune. O poți corecta după.")
        XCTAssertEqual(f.rezumat(adresa: adresa), """
            D301, decembrie 2026
            De plătit între 125,58 și 148,05 lei, până pe 25 ianuarie 2027.
            Factura are deja TVA. Întreabă ANAF care sumă e bună.

            Ce scrii în formular

            Exemplu Ltd, F-1. Secțiunea 4 și 4.1
            Scrii aceleași valori și în 4, și în 4.1. Plătești o singură dată.
            Număr document: F-1
            Data document: 10/12/2026
            Tip valută: EUR
            Curs valutar: 5,1000
            Toată factura:
            Valoare în valută: 121,00
            Bază de impozitare: 617
            TVA datorat: 129,57
            Fără TVA-ul ei:
            Valoare în valută: 100,00
            Bază de impozitare: 510
            TVA datorat: 107,10

            Sample Inc, US-2. Secțiunea 4
            Număr document: US-2
            Data document: 15/12/2026
            Valoare în valută: 20,00
            Tip valută: USD
            Curs valutar: 4,4000
            Bază de impozitare: 88
            TVA datorat: 18,48

            Cum depui
            1. Fă-o de pe calculator. Îți trebuie semnătură electronică.
            2. Descarcă formularul și deschide-l în Adobe Reader. Pune luna decembrie 2026, CUI-ul fără RO, banca și IBAN-ul tău. Bifează că nu ești înregistrat în scopuri de TVA. Ai cod special de TVA? Pune-l în locul CUI-ului și bifează art. 317.
            3. Copiază valorile din «Ce scrii în formular». Validează, semnează și trimite pe e-guvernare.ro. Păstrează recipisa.
            4. Plătește prin bancă. În contul de TVA al trezoreriei tale. IBAN-ul e pe anaf.ro, la Coduri IBAN.

            Formularul 301: https://exemplu.ro/formular/301
            Trimiterea: https://www.e-guvernare.ro
            IBAN-ul pentru plată: https://www.anaf.ro/portal/asistenta-contribuabili/info-declarare-fiscala/coduri-iban
            Codul special de TVA, formularul 700: https://exemplu.ro/formular/700
            """)
        XCTAssertEqual(e.detaliuTVA(d301), "De plătit între 125,58 și 148,05 lei"); XCTAssertEqual(e.detaliuTVA(d390), "Nu plătești nimic"); XCTAssertEqual(d301.pasiTVA, f.pasi); XCTAssertEqual(d390.pasiTVA?.count, 4)
        for t in e.termene(anVenit: 2026) { XCTAssertEqual(e.fisaTVA(t, azi: azi) != nil, t.fel == .d301 || t.fel == .d390) }
    }
    func testFisaDupaAlegere() throws {
        var e = try cuTVA(); try e.alegeTVA([1], inBaza: false); let f = try XCTUnwrap(e.fisaTVA(d301, azi: Zi(2027, 1, 24)))
        XCTAssertEqual(f.suma, "125,58 lei"); XCTAssertNil(f.atentie); XCTAssertEqual(f.antet, "Pentru decembrie 2026. Mai e o zi."); XCTAssertEqual(f.randuri[0].tvaInBaza, false); XCTAssertEqual(f.randuri[0].suma, "107,10 lei"); XCTAssertEqual(f.randuri[0].deAles, [1])
        let t = f.rezumat(adresa: adresa); XCTAssertTrue(t.contains("De plătit 125,58 lei, până pe 25 ianuarie 2027.")); XCTAssertTrue(t.contains("Valoare în valută: 100,00\nTip valută: EUR")); XCTAssertFalse(t.contains("Toată factura") || t.contains("121,00")); XCTAssertTrue(f.cartele.contains { $0.cheie == "tva" })
        XCTAssertEqual(try cuTVA().fisaTVA(d301, azi: Zi(2027, 1, 25))?.antet, "Pentru decembrie 2026. Termenul e azi.")
    }
    func testDupaTermen() throws {
        let dupa = Zi(2027, 1, 26), a = try XCTUnwrap(cuTVA().fisaTVA(d301, azi: dupa)), b = try XCTUnwrap(cuTVA().fisaTVA(d390, azi: dupa))
        for f in [a, b] { XCTAssertEqual(f.antet, "Pentru decembrie 2026. Termenul a trecut. Depune cât mai repede.") }; XCTAssertEqual(a.termen, "termenul a fost 25 ianuarie"); XCTAssertEqual(b.termen, "Termenul a fost 25 ianuarie")
        XCTAssertTrue(a.rezumat(adresa: adresa).contains("De plătit între 125,58 și 148,05 lei, termenul a fost 25 ianuarie 2027.\n")); XCTAssertTrue(b.rezumat(adresa: adresa).contains("Nu plătești nimic. Termenul a fost 25 ianuarie 2027.\n"))
    }
    /// Factură din octombrie, plătită în decembrie: termenul a trecut, dar omul tot o găsește, prima.
    func testTermeneDeAratat() throws {
        let zi = Zi(2026, 12, 30); var e = gol(); try e.plata(data: Zi(2026, 12, 28), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, dataFactura: Zi(2026, 10, 20))
        func chei(_ z: Zi = Zi(2026, 12, 30)) -> [String] { e.termeneDeAratat(azi: z).map(\.cheie) }; let viitoare = (e.termene(anVenit: 2025) + e.termene(anVenit: 2026)).filter { $0.data >= zi }.sorted { $0.data < $1.data }.map(\.cheie), trecute = ["d301-2026-11-25", "d390-2026-11-25"]
        XCTAssertEqual(chei(), trecute + viitoare); XCTAssertEqual(viitoare.first, "inventar-2026-12-31"); XCTAssertEqual(e.fisaTVA(e.termeneDeAratat(azi: zi)[0], azi: zi)?.antet, "Pentru octombrie 2026. Termenul a trecut. Depune cât mai repede.")
        // 180 de zile, și peste An Nou. Celelalte termene trecute nu apar.
        XCTAssertEqual(Array(chei(Zi(2026, 11, 25).plus(180)).prefix(2)), trecute); XCTAssertFalse(chei(Zi(2026, 11, 25).plus(181)).contains { trecute.contains($0) }); XCTAssertEqual(chei(Zi(2027, 1, 5)).filter { $0.hasPrefix("inventar") }, ["inventar-2026-12-31", "inventar-2027-12-31"])
        // Ce e bifat și trecut pleacă; ce e bifat și urmează rămâne.
        e.bifeaza(e.termeneDeAratat(azi: zi)[0], gata: true); e.bifeaza(e.termene(anVenit: 2026).first { $0.fel == .inventar }!, gata: true); XCTAssertEqual(chei(), trecute.dropFirst() + viitoare)
    }
    /// Fără furnizori din UE și fără TVA pe factură rămân doar pașii și semnătura.
    func testDoarCeTrebuie() throws {
        var e = gol(); try e.plata(data: Zi(2026, 12, 20), document: "US-1", explicatie: "Sample Inc", suma: Bani(44_000), mod: .banca, categorie: .software, origine: .afaraUE); e.inchideLuna(an: 2026, luna: 12); let f = try XCTUnwrap(e.fisaTVA(d301, azi: azi))
        XCTAssertEqual(f.suma, "92,40 lei"); XCTAssertEqual(f.cartele.map(\.cheie), ["semnatura"]); XCTAssertNil(f.atentie); XCTAssertNil(f.randuri[0].casute[4].explicatie); XCTAssertNil(f.randuri[0].deCorectat); XCTAssertFalse(f.rezumat(adresa: adresa).contains("700"))
    }
    func testFisa390() throws {
        var e = try cuTVA(); try e.plata(data: Zi(2026, 12, 22), document: "F-3", explicatie: "EXEMPLU LTD", suma: Bani(5_100), mod: .banca, categorie: .software, origine: .ue, valuta: Valuta(suma: Bani(1_000), moneda: "EUR", curs: 51_000)); let f = try XCTUnwrap(e.fisaTVA(d390, azi: azi))
        XCTAssertEqual([f.titluSuma, f.suma, f.termen, f.explicatie], [nil, "Nu plătești nimic", "Depui până pe 25 ianuarie", "Spui la ANAF ce ai cumpărat din UE."]); XCTAssertEqual(f.randuri.count, 1); let r = f.randuri[0]; XCTAssertEqual([r.titlu, r.detaliu, r.suma], ["Exemplu Ltd", "2 facturi", "între 561 și 668 lei"]); XCTAssertEqual(r.deAles, [1]); XCTAssertNil(r.deCorectat)
        XCTAssertEqual(r.casute.map(\.nume), ["Tip operațiune", "Țara", "Codul de TVA al furnizorului", "Denumire", "Bază de impozitare"]); XCTAssertEqual(r.casute.map(\.valoare), ["S", "de pe factură", "de pe factură", "Exemplu Ltd", "alege mai sus"]); XCTAssertEqual(r.casute.map(\.seCopiaza), [true, false, false, true, false])
        XCTAssertEqual(f.cartele.map(\.cheie), ["semnatura", "cod"]); XCTAssertEqual(f.cartele[1].text, "Dacă nu aveai codul în decembrie, întreabă ANAF dacă depui D390."); XCTAssertEqual(f.atentie, "Factura are deja TVA. Întrebarea pentru ANAF e gata în D301."); XCTAssertEqual(f.pasi[2], PasFormular("Copiază valorile din «Ce scrii în formular»", "Codul de pe factură începe cu două litere, de exemplu IE. Ele sunt țara, restul e codul."))
        let t = f.rezumat(adresa: adresa); XCTAssertTrue(t.hasPrefix("D390, decembrie 2026\nNu plătești nimic. Depui până pe 25 ianuarie 2027.\n")); XCTAssertTrue(t.contains("Toată factura:\nBază de impozitare: 668\nFără TVA-ul ei:\nBază de impozitare: 561"))
        // Alegerea făcută în D301 se vede și aici.
        try e.alegeTVA([1], inBaza: true); let x = try XCTUnwrap(e.fisaTVA(d390, azi: azi)?.randuri.first); XCTAssertEqual(x.suma, "668 lei"); XCTAssertEqual(x.casute.last?.valoare, "668"); XCTAssertEqual(x.tvaInBaza, true)
    }
    /// Cartela portocalie numără doar facturile la care omul nu a ales încă.
    func testCateFacturiNealese() throws {
        var e = try cuTVA(); try e.plata(data: Zi(2026, 12, 16), document: "US-3", explicatie: "Sample Inc", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .afaraUE, valuta: eur, tvaFactura: Bani(10_710))
        func a(_ t: Termen) -> String? { e.fisaTVA(t, azi: azi)?.atentie }
        XCTAssertEqual(a(d301), "2 facturi au deja TVA. Întreabă ANAF care sume sunt bune."); XCTAssertEqual(a(d390), "Factura are deja TVA. Întrebarea pentru ANAF e gata în D301.")
        try e.alegeTVA([1], inBaza: true); XCTAssertEqual(a(d301), "Factura are deja TVA. Întreabă ANAF care sumă e bună."); XCTAssertNil(a(d390)); try e.alegeTVA([3], inBaza: false); XCTAssertNil(a(d301))
        XCTAssertEqual(TexteTVA.atentie(2, e301: false), "2 facturi au deja TVA. Întrebarea pentru ANAF e gata în D301."); XCTAssertEqual(TexteTVA.atentie(20, e301: true), "20 de facturi au deja TVA. Întreabă ANAF care sume sunt bune.")
    }
    func testFormularul700DupaForma() throws {
        for f in Forma.allCases { XCTAssertEqual(try cuTVA(f).fisaTVA(d301, azi: azi)?.cartele[1].pasi[1].detaliu.contains("alege 070."), f == .pfa || f == .ii || f == .if, f.nume) }
        XCTAssertEqual(try cuTVA(.cabinet).fisaTVA(d301, azi: azi)?.cartele[1].pasi[1].detaliu, "La declarația depusă inițial alege formularul cu care te-ai înregistrat la ANAF.")
    }
    func testBifeleVechiNuSePotrivesc() throws {
        let s = String(decoding: try JSONEncoder().encode(cuTVA()), as: UTF8.self).dropLast() + #","termeneBifate":["d301-2027-01-25#3","d212-2027-05-25#1","d301-2027-01-25"]}"#; var e = try JSONDecoder().decode(Evidenta.self, from: Data(s.utf8))
        XCTAssertFalse(e.pasGata("d301-2027-01-25#3")); XCTAssertTrue(e.pasGata("d212-2027-05-25#1")); XCTAssertTrue(e.esteGata(d301))
        e.bifeazaPas("d301-2027-01-25#3", gata: true); XCTAssertTrue(e.pasGata("d301-2027-01-25#3")); XCTAssertTrue(String(decoding: try JSONEncoder().encode(e), as: UTF8.self).contains("\"d301-2027-01-25#2.3\"")); e.bifeazaPas("d301-2027-01-25#3", gata: false); XCTAssertFalse(e.pasGata("d301-2027-01-25#3"))
    }
    func testNoteleDeLaAdaugare() {
        func n(_ o: Origine, _ c: Categorie = .software, _ z: Zi = Zi(2026, 12, 10)) -> String? { TexteTVA.nota(o, c, ziuaTVA: z, azi: azi) }
        XCTAssertNil(n(.romania)); XCTAssertEqual(n(.ue), "Până pe 25 ianuarie depui D301 și D390. Ce scrii în formular găsești în Termene."); XCTAssertEqual(n(.afaraUE), "Până pe 25 ianuarie depui D301. Ce scrii în formular găsești în Termene.")
        XCTAssertEqual(n(.ue, .echipament), "La produse din străinătate regula e alta, deci nu intră în D301."); XCTAssertEqual(n(.afaraUE, .software, Zi(2026, 6, 30)), "Termenul pentru D301 a trecut pe 27 iulie 2026. Depune cât mai repede.")
        XCTAssertEqual(TexteTVA.campTVA("EUR"), "TVA pe factură, EUR"); XCTAssertEqual(TexteTVA.campTVA(nil), "TVA pe factură, lei"); XCTAssertEqual(TexteTVA.campTVA("RON"), "TVA pe factură, lei")
        XCTAssertEqual(TexteTVA.peFactura(Bani(121_000), "EUR"), "Pe factură sunt 1.210,00 EUR."); XCTAssertEqual(TexteTVA.tvaGresit, "TVA-ul de pe factură nu e scris corect.")
        XCTAssertEqual(TexteTVA.conversie(Bani(12_100), "EUR", curs(51_000, 1, Zi(2026, 12, 10))), "121,00 EUR × 5,1000, cursul BNR din 10 dec, înseamnă 617,10 lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă.")
        XCTAssertTrue(TexteTVA.conversie(Bani(1_000_000), "HUF", curs(13_456, 100, Zi(2026, 12, 10))).hasPrefix("10.000,00 HUF × 1,3456 la 100, cursul BNR din 10 dec, înseamnă 134,56 lei.")); XCTAssertTrue(TexteTVA.conversie(Bani(100), "EUR", curs(51_000, oficial: false)).contains("cursul BCE (aproximativ, BNR nu răspunde) din 9 dec")); XCTAssertTrue(TexteTVA.conversie(Bani(100), "EUR", nil).contains("Nu am putut lua cursul BNR."))
    }
}

/// Ce se ține minte din factură la adăugare și la corectare. Aceleași cazuri ca FacturaStrainaTest din Kotlin.
final class FacturaStrainaTests: XCTestCase {
    private let zi = Zi(2026, 12, 9), eur = Valuta(suma: Bani(12_100), moneda: "EUR", curs: 51_000), bun = curs(51_000), bce = curs(51_000, oficial: false)
    private func f(_ suma: Int64, _ c: CursBNR?, tva: Int64? = 2_100, factura: Int64? = 12_100, moneda: String = "EUR", z: Zi = Zi(2026, 12, 9), veche: Operatiune? = nil) -> FacturaStraina {
        .din(suma: Bani(suma), sumaFacturii: factura.map { Bani($0) }, moneda: moneda, curs: c, tva: tva.map { Bani($0) }, ziuaCursului: z, veche: veche)
    }
    private func veche(_ v: Valuta? = nil) throws -> Operatiune { var e = Evidenta(nume: "Ana", profil: .init(forma: .pfa, regim: .real)); try e.plata(data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, valuta: v ?? eur); return e.registru.operatiuni[0] }

    func testZiuaCursului() { XCTAssertEqual(FacturaStraina.ziuaCursului(dataFacturii: Zi(2026, 12, 10), dataPlatii: Zi(2027, 1, 5)), zi); XCTAssertEqual(FacturaStraina.ziuaCursului(dataFacturii: Zi(2026, 12, 10), dataPlatii: Zi(2026, 12, 1)), Zi(2026, 11, 30)) }
    func testDataFacturiiLaCorectare() throws {
        let ianuarie = Zi(2027, 1, 5); func d(_ v: Operatiune?) -> Zi { FacturaStraina.dataFacturii(veche: v, dataPlatii: ianuarie) }
        func plata(_ v: Valuta?, _ z: Zi?) throws -> Operatiune { var e = Evidenta(nume: "Ana", profil: .init(forma: .pfa, regim: .real)); try e.plata(data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, valuta: v, dataFactura: z); return e.registru.operatiuni[0] }
        for v in [eur, nil] { XCTAssertEqual(d(try plata(v, Zi(2026, 10, 20))), Zi(2026, 10, 20)) }
        XCTAssertEqual(d(try plata(eur, nil)), Zi(2026, 12, 10)); XCTAssertEqual(d(try plata(nil, nil)), ianuarie); XCTAssertEqual(d(nil), ianuarie)
    }
    func testSumaSePotriveste() {
        XCTAssertEqual(f(61_710, bun), FacturaStraina(eur, Bani(10_710))); XCTAssertEqual(f(63_000, bun), FacturaStraina(eur, Bani(10_934)))
        // Exact 10% se mai ține: 617,10 + 61,71.
        XCTAssertEqual(f(67_881, bun).valuta, eur); XCTAssertNil(f(67_882, bun).valuta); XCTAssertEqual(f(55_539, bun).valuta, eur); XCTAssertNil(f(55_538, bun).valuta)
        XCTAssertEqual(f(61_710, bun, tva: nil), FacturaStraina(eur, nil)); XCTAssertEqual(f(61_710, bun, tva: 0), FacturaStraina(eur, nil)); XCTAssertNil(f(0, bun).avertisment)
    }
    /// 121 EUR citiți ca 1.210, suma în lei corectată de om: valuta nu se ține, iar D301 cere TVA pentru 617,10 lei.
    func testTotalCititGresit() throws {
        let x = f(61_710, bun, factura: 121_000); XCTAssertEqual(x, FacturaStraina(nil, Bani(10_710), TexteTVA.nuSeamana))
        var e = Evidenta(nume: "Ana", profil: .init(forma: .pfa, regim: .real)); try e.plata(data: Zi(2026, 12, 10), document: "F-1", explicatie: "Exemplu Ltd", suma: Bani(61_710), mod: .banca, categorie: .software, origine: .ue, valuta: x.valuta); XCTAssertEqual(e.declaratiaTVA(an: 2026, luna: 12).dePlatit, Bani(12_957))
        // O valută greșită salvată mai demult pleacă la prima corectare.
        XCTAssertNil(f(61_710, nil, factura: 121_000, veche: try veche(Valuta(suma: Bani(121_000), moneda: "EUR", curs: 51_000))).valuta)
    }
    func testFaraCursulBNR() throws {
        XCTAssertEqual(f(60_500, nil), FacturaStraina(nil, Bani(10_500), TexteTVA.faraCurs)); XCTAssertEqual(f(61_710, bce), FacturaStraina(nil, Bani(10_710), TexteTVA.faraCurs)); XCTAssertEqual(f(99_900, bce), FacturaStraina(nil, Bani(10_710), TexteTVA.nuSeamana))
        // La corectare rămâne valuta veche. Dacă ziua s-a schimbat, omul află.
        XCTAssertEqual(f(61_710, nil, veche: try veche()), FacturaStraina(eur, Bani(10_710))); for c in [nil, bce] { XCTAssertEqual(f(61_710, c, z: Zi(2026, 12, 2), veche: try veche()), FacturaStraina(eur, Bani(10_710), TexteTVA.cursVechi)) }
        XCTAssertEqual(f(61_710, curs(50_000, 1, Zi(2026, 12, 2)), z: Zi(2026, 12, 2), veche: try veche()).valuta, Valuta(suma: Bani(12_100), moneda: "EUR", curs: 50_000))
        // Altă factură sau altă monedă: cea veche nu mai e bună.
        XCTAssertNil(f(61_710, nil, factura: 12_000, veche: try veche()).valuta); XCTAssertNil(f(61_710, nil, moneda: "USD", veche: try veche()).valuta)
    }
    func testInLeiSiTVAPreaMare() {
        XCTAssertEqual(f(61_710, nil, factura: nil), FacturaStraina(nil, Bani(2_100))); XCTAssertEqual(f(12_100, nil, moneda: "RON"), FacturaStraina(nil, Bani(2_100)))
        for x in [f(61_710, bun, tva: 12_100), f(61_710, nil, tva: 99_999), f(5_000_000, bun, tva: 12_100)] { XCTAssertGreaterThanOrEqual(x.tvaFactura!, Bani(61_710)) }
        var e = Evidenta(nume: "Ana", profil: .init(forma: .pfa, regim: .real)); XCTAssertThrowsError(try e.plata(data: zi, document: "A", explicatie: "B", suma: Bani(5_000_000), mod: .banca, categorie: .software, origine: .ue, tvaFactura: f(5_000_000, bun, tva: 12_100).tvaFactura))
        XCTAssertEqual(f(13_456, curs(13_456, 100), tva: 212_600, factura: 1_000_000, moneda: "HUF"), FacturaStraina(Valuta(suma: Bani(1_000_000), moneda: "HUF", curs: 13_456, unitati: 100), Bani(2_861)))
    }
}
