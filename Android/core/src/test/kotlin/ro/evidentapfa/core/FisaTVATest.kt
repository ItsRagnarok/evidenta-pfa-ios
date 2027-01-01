package ro.evidentapfa.core

import kotlin.test.*

/** Aceleași cazuri ca FisaTVATests din Swift. Furnizori și cursuri inventate. */
class FisaTVATest {
    private val eur = Valuta(Bani(12_100), "EUR", 51_000)
    private fun gol(f: Forma = Forma.pfa) = Evidenta(nume = "Ana Exemplu PFA", profil = Profil(f, Regim.real), firma = Firma("12345674", "ANA EXEMPLU PFA"))
    private fun cuTVA(f: Forma = Forma.pfa) = gol(f).plata(Zi(2026, 12, 10), "F-1", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, valuta = eur, tvaFactura = Bani(10_710)).first
        .plata(Zi(2026, 12, 15), "US-2", "Sample Inc", Bani(8_800), Mod.banca, Categorie.servicii, origine = Origine.afaraUE, valuta = Valuta(Bani(2_000), "USD", 44_000)).first
    private val d301 = Termen(Termen.Fel.d301, Zi(2027, 1, 25)); private val d390 = Termen(Termen.Fel.d390, Zi(2027, 1, 25)); private val azi = Zi(2026, 12, 31)
    private fun adresa(n: String) = "https://exemplu.ro/formular/$n"

    @Test fun fisa301() {
        val e = cuTVA(); val f = e.fisaTVA(d301, azi)!!
        assertEquals(listOf("301", "decembrie 2026", "Pentru decembrie 2026. Mai sunt 25 de zile.", "De plătit", "între 125,58 și 148,05 lei", "până pe 25 ianuarie", "TVA pentru ce ai cumpărat din străinătate.", "Factura are deja TVA. Întreabă ANAF care sumă e bună."), listOf(f.formular, f.luna, f.antet, f.titluSuma, f.suma, f.termen, f.explicatie, f.atentie))
        val (a, b) = f.randuri; assertEquals(listOf("Exemplu Ltd", "F-1. Secțiunea 4 și 4.1", "între 107,10 și 129,57 lei"), listOf(a.titlu, a.detaliu, a.suma)); assertEquals(listOf(1), a.deAles); assertNull(a.tvaInBaza); assertEquals(1, a.deCorectat); assertNotNull(a.explicatie)
        assertEquals(listOf("Sample Inc", "US-2. Secțiunea 4", "18,48 lei"), listOf(b.titlu, b.detaliu, b.suma)); assertTrue(b.deAles.isEmpty()); assertNull(b.explicatie); assertEquals("Cursul BNR dinaintea zilei facturii, cum cere formularul.", b.casute[4].explicatie)
        assertEquals(listOf("semnatura", "cod", "tva"), f.cartele.map { it.cheie }); assertEquals(listOf("Copiază întrebarea pentru ANAF", "Copiază mesajul pentru furnizor"), f.cartele[2].mesaje.map { it.buton }); assertEquals("Trimite-l după ce ai codul special. Nu pune CUI-ul în loc.", f.cartele[2].mesaje[1].subButon)
        assertEquals(e.intrebareANAF(2026, 12), f.cartele[2].mesaje[0].text); assertTrue(f.cartele[1].text.startsWith("Nu aștepta codul.")); assertEquals("700", f.cartele[1].formular); assertEquals("Legea spune suma fără TVA-ul furnizorului. Un ghid ANAF spune cu el. Întreabă ANAF din SPV. Dacă nu răspunde până la termen, alege una și depune. O poți corecta după.", f.cartele[2].text)
        assertEquals("""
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
        """.trimIndent(), f.rezumat(::adresa))
        assertEquals("De plătit între 125,58 și 148,05 lei", e.detaliuTVA(d301)); assertEquals("Nu plătești nimic", e.detaliuTVA(d390)); assertEquals(f.pasi.map { it.text }, d301.pasi(e)); assertEquals(4, d390.pasi(e).size)
        for (t in e.termene(2026)) assertEquals(t.fel == Termen.Fel.d301 || t.fel == Termen.Fel.d390, e.fisaTVA(t, azi) != null)
    }
    @Test fun fisaDupaAlegere() {
        val f = cuTVA().alegeTVA(listOf(1), false).fisaTVA(d301, Zi(2027, 1, 24))!!
        assertEquals("125,58 lei", f.suma); assertNull(f.atentie); assertEquals("Pentru decembrie 2026. Mai e o zi.", f.antet); assertEquals(false, f.randuri[0].tvaInBaza); assertEquals("107,10 lei", f.randuri[0].suma); assertEquals(listOf(1), f.randuri[0].deAles)
        val t = f.rezumat(::adresa); assertTrue("De plătit 125,58 lei, până pe 25 ianuarie 2027." in t); assertTrue("Valoare în valută: 100,00\nTip valută: EUR" in t); assertFalse("Toată factura" in t || "121,00" in t); assertTrue(f.cartele.any { it.cheie == "tva" })
        assertEquals("Pentru decembrie 2026. Termenul e azi.", cuTVA().fisaTVA(d301, Zi(2027, 1, 25))!!.antet)
    }
    @Test fun dupaTermen() {
        val dupa = Zi(2027, 1, 26); val a = cuTVA().fisaTVA(d301, dupa)!!; val b = cuTVA().fisaTVA(d390, dupa)!!
        for (f in listOf(a, b)) assertEquals("Pentru decembrie 2026. Termenul a trecut. Depune cât mai repede.", f.antet); assertEquals("termenul a fost 25 ianuarie", a.termen); assertEquals("Termenul a fost 25 ianuarie", b.termen)
        assertTrue("De plătit între 125,58 și 148,05 lei, termenul a fost 25 ianuarie 2027.\n" in a.rezumat(::adresa)); assertTrue("Nu plătești nimic. Termenul a fost 25 ianuarie 2027.\n" in b.rezumat(::adresa))
    }
    /** Factură din octombrie, plătită în decembrie: termenul a trecut, dar omul tot o găsește, prima. */
    @Test fun termeneDeAratat() {
        val zi = Zi(2026, 12, 30); var e = gol().plata(Zi(2026, 12, 28), "F-1", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, dataFactura = Zi(2026, 10, 20)).first
        fun chei(z: Zi = zi) = e.termeneDeAratat(z).map { it.cheie }
        val viitoare = (e.termene(2025) + e.termene(2026)).filter { it.data >= zi }.sortedBy { it.data }.map { it.cheie }; val trecute = listOf("d301-2026-11-25", "d390-2026-11-25")
        assertEquals(trecute + viitoare, chei()); assertEquals("inventar-2026-12-31", viitoare.first()); assertEquals("Pentru octombrie 2026. Termenul a trecut. Depune cât mai repede.", e.fisaTVA(e.termeneDeAratat(zi)[0], zi)!!.antet)
        // 180 de zile, și peste An Nou. Celelalte termene trecute nu apar.
        assertEquals(trecute, chei(Zi(2026, 11, 25).plus(180)).take(2)); assertTrue(chei(Zi(2026, 11, 25).plus(181)).none { it in trecute }); assertEquals(listOf("inventar-2026-12-31", "inventar-2027-12-31"), chei(Zi(2027, 1, 5)).filter { it.startsWith("inventar") })
        // Ce e bifat și trecut pleacă; ce e bifat și urmează rămâne.
        e = e.bifeaza(e.termeneDeAratat(zi)[0], true).let { x -> x.bifeaza(x.termene(2026).first { it.fel == Termen.Fel.inventar }, true) }; assertEquals(trecute.drop(1) + viitoare, chei())
    }
    /** Fără furnizori din UE și fără TVA pe factură rămân doar pașii și semnătura. */
    @Test fun doarCeTrebuie() {
        val e = gol().plata(Zi(2026, 12, 20), "US-1", "Sample Inc", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.afaraUE).first.inchideLuna(2026, 12); val f = e.fisaTVA(d301, azi)!!
        assertEquals("92,40 lei", f.suma); assertEquals(listOf("semnatura"), f.cartele.map { it.cheie }); assertNull(f.atentie); assertNull(f.randuri[0].casute[4].explicatie); assertNull(f.randuri[0].deCorectat); assertFalse("700" in f.rezumat(::adresa))
    }
    @Test fun fisa390() {
        val e = cuTVA().plata(Zi(2026, 12, 22), "F-3", "EXEMPLU LTD", Bani(5_100), Mod.banca, Categorie.software, origine = Origine.ue, valuta = Valuta(Bani(1_000), "EUR", 51_000)).first; val f = e.fisaTVA(d390, azi)!!
        assertEquals(listOf(null, "Nu plătești nimic", "Depui până pe 25 ianuarie", "Spui la ANAF ce ai cumpărat din UE."), listOf(f.titluSuma, f.suma, f.termen, f.explicatie)); val r = f.randuri.single(); assertEquals(listOf("Exemplu Ltd", "2 facturi", "între 561 și 668 lei"), listOf(r.titlu, r.detaliu, r.suma)); assertEquals(listOf(1), r.deAles); assertNull(r.deCorectat)
        assertEquals(listOf("Tip operațiune" to "S", "Țara" to "de pe factură", "Codul de TVA al furnizorului" to "de pe factură", "Denumire" to "Exemplu Ltd", "Bază de impozitare" to "alege mai sus"), r.casute.map { it.nume to it.valoare }); assertEquals(listOf(true, false, false, true, false), r.casute.map { it.seCopiaza })
        assertEquals(listOf("semnatura", "cod"), f.cartele.map { it.cheie }); assertEquals("Dacă nu aveai codul în decembrie, întreabă ANAF dacă depui D390.", f.cartele[1].text); assertEquals("Factura are deja TVA. Întrebarea pentru ANAF e gata în D301.", f.atentie); assertEquals(PasFormular("Copiază valorile din «Ce scrii în formular»", "Codul de pe factură începe cu două litere, de exemplu IE. Ele sunt țara, restul e codul."), f.pasi[2])
        val t = f.rezumat(::adresa); assertTrue(t.startsWith("D390, decembrie 2026\nNu plătești nimic. Depui până pe 25 ianuarie 2027.\n")); assertTrue("Toată factura:\nBază de impozitare: 668\nFără TVA-ul ei:\nBază de impozitare: 561" in t)
        // Alegerea făcută în D301 se vede și aici.
        e.alegeTVA(listOf(1), true).fisaTVA(d390, azi)!!.randuri.single().let { assertEquals("668 lei", it.suma); assertEquals("668", it.casute.last().valoare); assertEquals(true, it.tvaInBaza) }
    }
    /** Cartela portocalie numără doar facturile la care omul nu a ales încă. */
    @Test fun cateFacturiNealese() {
        val e = cuTVA().plata(Zi(2026, 12, 16), "US-3", "Sample Inc", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.afaraUE, valuta = eur, tvaFactura = Bani(10_710)).first
        fun a(x: Evidenta, t: Termen) = x.fisaTVA(t, azi)!!.atentie
        assertEquals("2 facturi au deja TVA. Întreabă ANAF care sume sunt bune.", a(e, d301)); assertEquals("Factura are deja TVA. Întrebarea pentru ANAF e gata în D301.", a(e, d390))
        val f = e.alegeTVA(listOf(1), true); assertEquals("Factura are deja TVA. Întreabă ANAF care sumă e bună.", a(f, d301)); assertNull(a(f, d390)); assertNull(a(f.alegeTVA(listOf(3), false), d301))
        assertEquals("2 facturi au deja TVA. Întrebarea pentru ANAF e gata în D301.", TexteTVA.atentie(2, false)); assertEquals("20 de facturi au deja TVA. Întreabă ANAF care sume sunt bune.", TexteTVA.atentie(20, true))
    }
    @Test fun formularul700DupaForma() {
        for (f in Forma.entries) assertEquals(f == Forma.pfa || f == Forma.ii || f == Forma.`if`, "alege 070." in cuTVA(f).fisaTVA(d301, azi)!!.cartele[1].pasi[1].detaliu, f.nume)
        assertEquals("La declarația depusă inițial alege formularul cu care te-ai înregistrat la ANAF.", cuTVA(Forma.cabinet).fisaTVA(d301, azi)!!.cartele[1].pasi[1].detaliu)
    }
    @Test fun bifeleVechiNuSePotrivesc() {
        val s = cuTVA().json().let { it.dropLast(1) + ""","termeneBifate":["d301-2027-01-25#3","d212-2027-05-25#1","d301-2027-01-25"]}""" }; var e = Evidenta.dinJson(s)
        assertFalse(e.pasGata("d301-2027-01-25#3")); assertTrue(e.pasGata("d212-2027-05-25#1")); assertTrue(e.esteGata(d301))
        e = e.bifeazaPas("d301-2027-01-25#3", true); assertTrue(e.pasGata("d301-2027-01-25#3")); assertTrue("\"d301-2027-01-25#2.3\"" in e.json()); assertFalse(e.bifeazaPas("d301-2027-01-25#3", false).pasGata("d301-2027-01-25#3"))
    }
    @Test fun noteleDeLaAdaugare() {
        fun n(o: Origine, c: Categorie = Categorie.software, z: Zi = Zi(2026, 12, 10)) = TexteTVA.nota(o, c, z, azi)
        assertNull(n(Origine.romania)); assertEquals("Până pe 25 ianuarie depui D301 și D390. Ce scrii în formular găsești în Termene.", n(Origine.ue)); assertEquals("Până pe 25 ianuarie depui D301. Ce scrii în formular găsești în Termene.", n(Origine.afaraUE))
        assertEquals("La produse din străinătate regula e alta, deci nu intră în D301.", n(Origine.ue, Categorie.echipament)); assertEquals("Termenul pentru D301 a trecut pe 27 iulie 2026. Depune cât mai repede.", n(Origine.afaraUE, z = Zi(2026, 6, 30)))
        assertEquals("TVA pe factură, EUR", TexteTVA.campTVA("EUR")); assertEquals("TVA pe factură, lei", TexteTVA.campTVA(null)); assertEquals("TVA pe factură, lei", TexteTVA.campTVA("RON"))
        assertEquals("Pe factură sunt 1.210,00 EUR.", TexteTVA.peFactura(Bani(121_000), "EUR")); assertEquals("TVA-ul de pe factură nu e scris corect.", TexteTVA.TVA_GRESIT)
        assertEquals("121,00 EUR × 5,1000, cursul BNR din 10 dec, înseamnă 617,10 lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă.", TexteTVA.conversie(Bani(12_100), "EUR", CursBNR(Zi(2026, 12, 10), 51_000, 1)))
        assertTrue("10.000,00 HUF × 1,3456 la 100, cursul BCE (aproximativ, BNR nu răspunde) din 10 dec, înseamnă 134,56 lei." in TexteTVA.conversie(Bani(1_000_000), "HUF", CursBNR(Zi(2026, 12, 10), 13_456, 100, false))); assertTrue("Nu am putut lua cursul BNR." in TexteTVA.conversie(Bani(100), "EUR", null))
    }
}

/** Ce se ține minte din factură la adăugare și la corectare. Aceleași cazuri ca FacturaStrainaTests din Swift. */
class FacturaStrainaTest {
    private val zi = Zi(2026, 12, 9); private val curs = CursBNR(zi, 51_000, 1); private val eur = Valuta(Bani(12_100), "EUR", 51_000)
    private fun f(suma: Long, c: CursBNR? = curs, tva: Long? = 2_100, factura: Long? = 12_100, moneda: String = "EUR", z: Zi = zi, veche: Operatiune? = null) = FacturaStraina.din(Bani(suma), factura?.let(::Bani), moneda, c, tva?.let(::Bani), z, veche)
    private fun veche(suma: Long = 61_710, v: Valuta? = eur) = Evidenta(nume = "Ana", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 12, 10), "F-1", "Exemplu Ltd", Bani(suma), Mod.banca, Categorie.software, origine = Origine.ue, valuta = v).first.registru.operatiuni[0]

    @Test fun ziuaCursului() { assertEquals(zi, FacturaStraina.ziuaCursului(Zi(2026, 12, 10), Zi(2027, 1, 5))); assertEquals(Zi(2026, 11, 30), FacturaStraina.ziuaCursului(Zi(2026, 12, 10), Zi(2026, 12, 1))) }
    @Test fun dataFacturiiLaCorectare() {
        val ianuarie = Zi(2027, 1, 5); fun d(v: Operatiune?) = FacturaStraina.dataFacturii(v, ianuarie)
        assertEquals(Zi(2026, 10, 20), d(veche().copy(dataFactura = Zi(2026, 10, 20)))); assertEquals(Zi(2026, 10, 20), d(veche(v = null).copy(dataFactura = Zi(2026, 10, 20))))
        assertEquals(Zi(2026, 12, 10), d(veche())); assertEquals(ianuarie, d(veche(v = null))); assertEquals(ianuarie, d(null))
    }
    @Test fun sumaSePotriveste() {
        assertEquals(FacturaStraina(eur, Bani(10_710)), f(61_710)); assertEquals(FacturaStraina(eur, Bani(10_934)), f(63_000))
        // Exact 10% se mai ține: 617,10 + 61,71.
        assertEquals(eur, f(67_881).valuta); assertNull(f(67_882).valuta); assertEquals(eur, f(55_539).valuta); assertNull(f(55_538).valuta)
        assertEquals(FacturaStraina(eur, null), f(61_710, tva = null)); assertEquals(FacturaStraina(eur, null), f(61_710, tva = 0)); assertNull(f(0).avertisment)
    }
    /** 121 EUR citiți ca 1.210, suma în lei corectată de om: valuta nu se ține, iar D301 cere TVA pentru 617,10 lei. */
    @Test fun totalCititGresit() {
        val x = f(61_710, factura = 121_000); assertEquals(FacturaStraina(null, Bani(10_710), TexteTVA.NU_SEAMANA), x)
        val e = Evidenta(nume = "Ana", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 12, 10), "F-1", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, valuta = x.valuta).first; assertEquals(Bani(12_957), e.declaratiaTVA(2026, 12).dePlatit)
        // O valută greșită salvată mai demult pleacă la prima corectare.
        assertNull(f(61_710, null, factura = 121_000, veche = veche(v = Valuta(Bani(121_000), "EUR", 51_000))).valuta)
    }
    @Test fun faraCursulBNR() {
        assertEquals(FacturaStraina(null, Bani(10_500), TexteTVA.FARA_CURS), f(60_500, null)); val bce = CursBNR(zi, 51_000, 1, false); assertEquals(FacturaStraina(null, Bani(10_710), TexteTVA.FARA_CURS), f(61_710, bce)); assertEquals(FacturaStraina(null, Bani(10_710), TexteTVA.NU_SEAMANA), f(99_900, bce))
        // La corectare rămâne valuta veche. Dacă ziua s-a schimbat, omul află.
        assertEquals(FacturaStraina(eur, Bani(10_710)), f(61_710, null, veche = veche())); for (c in listOf(null, bce)) assertEquals(FacturaStraina(eur, Bani(10_710), TexteTVA.CURS_VECHI), f(61_710, c, z = Zi(2026, 12, 2), veche = veche()))
        assertEquals(Valuta(Bani(12_100), "EUR", 50_000), f(61_710, CursBNR(Zi(2026, 12, 2), 50_000, 1), z = Zi(2026, 12, 2), veche = veche()).valuta)
        // Altă factură sau altă monedă: cea veche nu mai e bună.
        assertNull(f(61_710, null, factura = 12_000, veche = veche()).valuta); assertNull(f(61_710, null, moneda = "USD", veche = veche()).valuta)
    }
    @Test fun inLeiSiTVAPreaMare() {
        assertEquals(FacturaStraina(null, Bani(2_100)), f(61_710, null, factura = null)); assertEquals(FacturaStraina(null, Bani(2_100)), f(12_100, null, moneda = "RON"))
        for (x in listOf(f(61_710, tva = 12_100), f(61_710, null, tva = 99_999), f(5_000_000, tva = 12_100))) assertTrue(x.tvaFactura!! >= Bani(61_710))
        assertFailsWith<EroareRegistru> { Evidenta(nume = "Ana", profil = Profil(Forma.pfa, Regim.real)).plata(zi, "A", "B", Bani(5_000_000), Mod.banca, Categorie.software, origine = Origine.ue, tvaFactura = f(5_000_000, tva = 12_100).tvaFactura) }
        assertEquals(FacturaStraina(Valuta(Bani(1_000_000), "HUF", 13_456, 100), Bani(2_861)), f(13_456, CursBNR(zi, 13_456, 100), 212_600, 1_000_000, "HUF"))
    }
}
