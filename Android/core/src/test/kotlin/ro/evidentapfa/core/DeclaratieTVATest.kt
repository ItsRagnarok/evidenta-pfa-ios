package ro.evidentapfa.core

import kotlinx.serialization.json.Json
import kotlin.test.*

/** Aceleași cazuri ca DeclaratieTVATests din Swift. Furnizori și cursuri inventate. */
class DeclaratieTVATest {
    private val gol = Evidenta(nume = "Ana Exemplu PFA", profil = Profil(Forma.pfa, Regim.real))
    private val irlanda = Valuta(Bani(5_400), "EUR", 51_000); private val sua = Valuta(Bani(2_000), "USD", 44_000)
    private fun Evidenta.ia(zi: Int, doc: String, suma: Long, o: Origine, v: Valuta? = null, tva: Long? = null, nume: String = "Exemplu Ltd") =
        plata(Zi(2026, 12, zi), doc, nume, Bani(suma), Mod.banca, Categorie.software, origine = o, valuta = v, tvaFactura = tva?.let(::Bani))
    private fun eroare(f: EroareRegistru.Fel, x: () -> Unit) = assertEquals(f, assertFailsWith<EroareRegistru> { x() }.fel)

    @Test fun exempluANAF() {
        val e = gol.ia(10, "FACT-IE-001", 27_540, Origine.ue, irlanda).first.ia(15, "INV-US-002", 8_800, Origine.afaraUE, sua).first.ia(16, "RO-1", 99_900, Origine.romania).first
        val d = e.declaratiaTVA(2026, 12)
        assertEquals(listOf("4 și 4.1", "4"), d.randuri.map { it.sectiuni }); assertEquals(listOf(275L, 88).map(Bani::lei), d.randuri.map { it.baza }); assertEquals(listOf(5_775L, 1_848), d.randuri.map { it.tva.valoare })
        assertEquals(Bani(7_623), d.dePlatit); assertEquals("76,23 lei", d.textSuma); assertNull(d.minim); assertNull(d.maxim); assertEquals(listOf("FACT-IE-001"), d.randuriUE.map { it.document })
        assertEquals(listOf("Număr document" to "FACT-IE-001", "Data document" to "10/12/2026", "Valoare în valută" to "54,00", "Tip valută" to "EUR", "Curs valutar" to "5,1000", "Bază de impozitare" to "275", "TVA datorat" to "57,75"), d.randuri[0].casuteAlese.map { it.nume to it.valoare })
        assertNull(e.intrebareANAF(2026, 12)); assertNull(e.mesajFurnizor(d.randuri[0])); assertTrue(e.declaratiaTVA(2026, 11).randuri.isEmpty()); assertEquals("0 lei", e.declaratiaTVA(2026, 11).textSuma)
    }
    @Test fun rotunjiri() {
        fun baza(suma: Long, v: Valuta?) = gol.ia(1, "A", suma, Origine.ue, v).first.declaratiaTVA(2026, 12).randuri.single()
        // 1,00 × 5,4950 = 5,495: o singură rotunjire, la 5 lei, nu întâi la ban și apoi la 6.
        assertEquals(Bani.lei(5), baza(550, Valuta(Bani(100), "EUR", 54_950)).baza); assertEquals(Bani.lei(6), baza(550, Valuta(Bani(100), "EUR", 55_000)).baza)
        baza(12_350, null).let { assertEquals("RON", it.moneda); assertEquals("1,0000", it.textCurs); assertEquals(Bani(12_350), it.suma); assertEquals(Bani.lei(124), it.baza); assertEquals(Bani(2_604), it.tva) }
        // Forintul e cotat la 100 de unități: în formular se trece suma în lei.
        baza(13_456, Valuta(Bani(1_000_000), "HUF", 13_456, 100)).let { assertEquals("RON", it.moneda); assertEquals(Bani(13_456), it.suma); assertEquals(Bani.lei(135), it.baza) }
        assertEquals("1234,50", baza(123_450, null).casuteAlese[2].valoare)
    }
    @Test fun facturaCuTVA() {
        // 121 EUR, din care 21 EUR TVA, la 5,1000.
        val e = gol.copy(firma = Firma("12345674", "ANA EXEMPLU PFA")).ia(10, "F-1", 61_710, Origine.ue, Valuta(Bani(12_100), "EUR", 51_000), 10_710).first.ia(12, "F-2", 10_000, Origine.afaraUE, null, 1_000, "Sample Inc").first
        val d = e.declaratiaTVA(2026, 12); val (a, b) = d.randuri
        assertEquals(ValoriTVA(Bani(10_000), Bani.lei(510), Bani(10_710)), a.faraTVA); assertEquals(Bani.lei(617), a.baza); assertEquals(Bani(12_957), a.tva); assertEquals(Bani(2_100), a.tvaInValuta); assertNull(b.tvaInValuta)
        assertEquals(ValoriTVA(Bani(9_000), Bani.lei(90), Bani(1_890)), b.faraTVA); assertEquals(Bani(2_100), b.tva)
        assertEquals(Bani(12_600), d.minim); assertEquals(Bani(15_057), d.maxim); assertEquals(d.maxim, d.dePlatit); assertEquals("între 126 și 150,57 lei", d.textSuma)
        assertEquals(listOf("100,00", "EUR", "5,1000", "510", "107,10"), a.casute(true).drop(2).map { it.valoare }); assertEquals("121,00", a.casute(false)[2].valoare)
        assertEquals("""
            Bună ziua,

            Activitatea mea (PFA) nu este înregistrată în scopuri de TVA. În decembrie 2026 am cumpărat servicii din străinătate, iar pe factură era deja TVA:
            - Exemplu Ltd, din UE: factura F-1 din 10 decembrie 2026, 121,00 EUR, din care TVA 21,00 EUR
            - Sample Inc, din afara UE: factura F-2 din 12 decembrie 2026

            Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?
            Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.

            Vă mulțumesc,
            ANA EXEMPLU PFA, CUI 12345674
        """.trimIndent(), e.intrebareANAF(2026, 12))
        assertEquals("""
            Hello,

            Invoice F-1, dated 2026-12-10, includes 21.00 EUR of VAT.
            I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).
            Please send me a corrected invoice without VAT and refund the VAT I paid.

            My EU VAT number: [scrie aici codul tău special de TVA]

            Thank you,
            ANA EXEMPLU PFA
        """.trimIndent(), e.mesajFurnizor(a))
        assertTrue("My Romanian tax number: 12345674" in e.mesajFurnizor(b)!!); assertTrue("Invoice F-2, dated 2026-12-12, includes VAT." in e.mesajFurnizor(b)!!)
    }
    @Test fun adaugareModificareStornare() {
        var (e, id) = gol.ia(10, "F-1", 61_710, Origine.ue, irlanda, 10_710)
        // Nu schimbă cheltuiala: din registru se scade tot ce s-a plătit.
        assertEquals(Bani(61_710), e.situatie(2026).cheltuieliDeductibile)
        fun m(o: Origine, v: Valuta?, t: Long?) = e.modificaPlata(id, Zi(2026, 12, 10), "F-1", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = o, valuta = v, tvaFactura = t?.let(::Bani))
        e = m(Origine.ue, sua, 0); e.registru.cu(id)!!.let { assertEquals(sua, it.valuta); assertNull(it.tvaFactura) }
        for (t in listOf(61_710L, -1)) eroare(EroareRegistru.Fel.tvaInvalid) { m(Origine.ue, null, t) }; eroare(EroareRegistru.Fel.sumaInvalida) { m(Origine.ue, Valuta(Bani(1), "EUR", 0), null) }
        m(Origine.romania, sua, 99_999).registru.cu(id)!!.let { assertNull(it.valuta); assertNull(it.tvaFactura) }
        e = m(Origine.ue, irlanda, 500).storneaza(id, Zi(2026, 12, 20), "x"); e.registru.cu(id + 1)!!.let { assertNull(it.valuta); assertNull(it.tvaFactura) }
        assertTrue(e.declaratiaTVA(2026, 12).randuri.isEmpty())
    }
    private fun Evidenta.strain(data: Zi, factura: Zi?, doc: String = "F-1", o: Origine = Origine.ue, c: Categorie = Categorie.software, v: Valuta? = null, tva: Long? = null, nume: String = "Exemplu Ltd", suma: Long = 61_710) =
        plata(data, doc, nume, Bani(suma), Mod.banca, c, origine = o, valuta = v, tvaFactura = tva?.let(::Bani), dataFactura = factura)
    @Test fun dataFacturii() {
        // Factura din 30 decembrie, plătită pe 3 ianuarie: se declară în decembrie, cu termen pe 25 ianuarie.
        var (e, id) = gol.strain(Zi(2027, 1, 3), Zi(2026, 12, 30)); val o = e.registru.cu(id)!!
        assertEquals(Zi(2026, 12, 30), o.ziuaTVA); assertEquals(Zi(2027, 1, 25), o.termenD301); assertEquals("30/12/2026", e.declaratiaTVA(2026, 12).randuri.single().casuteAlese[1].valoare); assertTrue(e.declaratiaTVA(2027, 1).randuri.isEmpty())
        fun tva(an: Int) = e.termene(an).filter { it.pasiTVA != null }.map { it.cheie }
        assertEquals(listOf("d301-2027-01-25", "d390-2027-01-25"), tva(2026)); assertTrue(tva(2027).isEmpty()); assertEquals(Bani(61_710), e.situatie(2027).cheltuieliDeductibile)
        // Plătită înainte de factură: contează plata, dar în formular se scrie data de pe factură.
        e = gol.strain(Zi(2026, 11, 28), Zi(2026, 12, 2)).first; assertEquals("02/12/2026", e.declaratiaTVA(2026, 11).randuri.single().casuteAlese[1].valoare); assertEquals(listOf("d301-2026-12-28", "d390-2026-12-28"), tva(2026))
        // Nu se ține când e chiar ziua plății sau la un furnizor din România; stornarea nu o ia.
        assertNull(gol.strain(Zi(2026, 12, 2), Zi(2026, 12, 2)).first.registru.operatiuni[0].dataFactura); assertNull(gol.strain(Zi(2026, 12, 2), Zi(2026, 11, 2), o = Origine.romania).first.registru.operatiuni[0].dataFactura)
        assertNull(gol.strain(Zi(2026, 12, 2), Zi(2026, 11, 2)).first.storneaza(1, Zi(2026, 12, 3), "x").registru.cu(2)!!.dataFactura)
        e = gol.strain(Zi(2026, 12, 2), Zi(2026, 11, 2)).first; fun m(z: Zi?) = e.modificaPlata(1, Zi(2026, 12, 2), "F-1", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, dataFactura = z).registru.operatiuni[0].dataFactura
        assertEquals(Zi(2026, 10, 1), m(Zi(2026, 10, 1))); assertNull(m(null))
    }
    @Test fun produseleNuIntra() {
        for (c in listOf(Categorie.echipament, Categorie.materiale)) { val e = gol.strain(Zi(2026, 12, 2), null, c = c).first; assertTrue(e.declaratiaTVA(2026, 12).randuri.isEmpty()); assertNull(e.registru.operatiuni[0].termenD301); assertTrue(e.termene(2026).none { it.pasiTVA != null }) }
        assertEquals(2, Categorie.entries.count { it.eProdus }); assertNotNull(gol.strain(Zi(2026, 12, 2), null, c = Categorie.servicii).first.registru.operatiuni[0].termenD301)
    }
    @Test fun alegereaSeTineMinte() {
        val eur = Valuta(Bani(12_100), "EUR", 51_000); var e = gol.strain(Zi(2026, 12, 10), null, v = eur, tva = 10_710).first.strain(Zi(2026, 12, 12), null, "F-2", v = eur, tva = 10_710).first.strain(Zi(2026, 12, 13), null, "F-3", Origine.afaraUE).first
        fun d() = e.declaratiaTVA(2026, 12)
        assertEquals("între 343,77 și 388,71 lei", d().textSuma); assertEquals("între 107,10 și 129,57 lei", d().randuri[0].textTVA); assertEquals(listOf(true, true, false, true, true, false, false), d().randuri[0].casuteAlese.map { it.seCopiaza }); assertEquals("alege mai sus", d().randuri[0].casuteAlese[2].valoare)
        assertEquals("între 1020 și 1234 lei", d().furnizoriUE.single().textBaza.replace(".", ""))
        e = e.alegeTVA(listOf(1), false); assertEquals("între 343,77 și 366,24 lei", d().textSuma); assertEquals("107,10 lei", d().randuri[0].textTVA); assertEquals("510", d().randuri[0].casuteAlese[5].valoare); assertNull(d().furnizoriUE.single().tvaInBaza)
        // După închiderea lunii se poate alege: nicio sumă din registru nu se schimbă.
        e = e.inchideLuna(2026, 12).alegeTVA(listOf(2), true); d().let { assertEquals("366,24 lei", it.textSuma); assertNull(it.minim); assertNull(it.maxim); assertTrue(it.areTVA); assertEquals(Bani.lei(1_127), it.furnizoriUE.single().baza); assertEquals("1127", it.furnizoriUE.single().casuteAlese.last().valoare) }
        assertEquals(e, Evidenta.dinJson(e.json())); assertEquals("între 343,77 și 388,71 lei", e.alegeTVA(listOf(1, 2), null).declaratiaTVA(2026, 12).textSuma)
        for (x in listOf(3, 9)) eroare(EroareRegistru.Fel.operatiuneInexistenta) { e.alegeTVA(listOf(1, x), true) }
        // Corectarea plății păstrează alegerea, cât factura are TVA.
        e = gol.strain(Zi(2026, 12, 10), null, v = eur, tva = 10_710).first.alegeTVA(listOf(1), false); fun m(t: Long?) = e.modificaPlata(1, Zi(2026, 12, 10), "F-9", "Exemplu Ltd", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, valuta = eur, tvaFactura = t?.let(::Bani)).registru.operatiuni[0].tvaInBaza
        assertEquals(false, m(5_000)); assertNull(m(null)); assertNull(e.storneaza(1, Zi(2026, 12, 11), "x").registru.cu(2)!!.tvaInBaza)
    }
    @Test fun grupareaPeFurnizor() {
        val e = gol.ia(1, "A", 10_000, Origine.ue, nume = "Exemplu Ltd").first.ia(2, "B", 20_000, Origine.ue, nume = " EXEMPLU  LTD ").first.ia(3, "C", 5_000, Origine.ue, nume = "Școala Țării").first.ia(4, "D", 5_000, Origine.ue, nume = "Scoala Tarii").first.ia(5, "E", 7_000, Origine.afaraUE).first
        assertEquals(listOf("Exemplu Ltd" to 300L, "Școala Țării" to 100L), e.declaratiaTVA(2026, 12).furnizoriUE.map { it.nume to it.baza.valoare / 100 })
    }
    /** În mesaje apare suma scrisă pe factură, și la monedele mici, unde din lei nu iese la fel. */
    @Test fun sumaDinMesajE_CeaDePeFactura() {
        for ((s, t, m, c, u) in listOf(listOf(1_000_000L, 212_598, "HUF", 13_456L, 100L), listOf(12_100L, 2_100, "CZK", 2_093L, 1L), listOf(12_100L, 2_100, "EUR", 51_000L, 1L))) {
            val v = Valuta(Bani(s as Long), m as String, c as Long, u as Long); val tva = Bani((t as Number).toLong()); val lei = v.inLei; val f = FacturaStraina.din(lei, v.suma, m, CursBNR(Zi(2026, 12, 9), c, u), tva, Zi(2026, 12, 9))
            val e = gol.plata(Zi(2026, 12, 10), "F-1", "Exemplu Ltd", lei, Mod.banca, Categorie.software, origine = Origine.ue, valuta = f.valuta, tvaFactura = f.tvaFactura).first; val r = e.declaratiaTVA(2026, 12).randuri.single()
            assertEquals(tva, r.tvaInValuta); assertTrue("includes ${tva.valoare / 100}.${"${tva.valoare % 100}".padStart(2, '0')} $m of VAT" in e.mesajFurnizor(r)!!, e.mesajFurnizor(r)); assertTrue("${v.suma.text} $m, din care TVA ${tva.text} $m" in e.intrebareANAF(2026, 12)!!); assertEquals(if (u == 1L) m else "RON", r.moneda)
        }
    }
    private fun operatiune(extra: String = "") = """{"id":1,"data":{"an":2026,"luna":12,"zi":10},"document":"F-1","explicatie":"Exemplu Ltd","suma":{"valoare":61710},"mod":"banca","fel":{"cheltuiala":{"_0":{"integral":{}}}},"categorie":"software","origine":"ue"$extra}"""
    private fun fisier(extra: String = "") = """{"versiune":1,"nume":"Ana","profil":{"forma":"pfa","regim":"real"},"persoana":{"salarii":{"valoare":0},"pensionar":false,"elev":false,"sistemPropriuDePensii":false,"cassPasivLaMinim":false,"alteVenituriIndependente":{"valoare":0}},"norme":{},"pierderi":[],"registru":{"operatiuni":[${operatiune(extra)}]},"mijloaceFixe":[],"blocare":false}"""
    @Test fun fisierVechiNeschimbat() { val e = Evidenta.dinJson(fisier()); assertNull(e.registru.operatiuni[0].valuta); assertEquals(Json.parseToJsonElement(fisier()), Json.parseToJsonElement(e.json())) }
    @Test fun fisierNouNeschimbat() {
        val s = fisier(""","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":1},"tvaFactura":{"valoare":10710},"dataFactura":{"an":2026,"luna":11,"zi":30},"tvaInBaza":false"""); val e = Evidenta.dinJson(s)
        assertEquals(Valuta(Bani(12_100), "EUR", 51_000), e.registru.operatiuni[0].valuta); assertEquals(Bani(10_710), e.registru.operatiuni[0].tvaFactura); assertEquals(Zi(2026, 11, 30), e.registru.operatiuni[0].dataFactura); assertEquals(false, e.registru.operatiuni[0].tvaInBaza); assertEquals(Json.parseToJsonElement(s), Json.parseToJsonElement(e.json()))
        // Valori fără sens într-un fișier: se citește, iar declarația folosește suma în lei.
        Evidenta.dinJson(fisier(""","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":0},"tvaFactura":{"valoare":99999}""")).declaratiaTVA(2026, 12).randuri.single().let { assertEquals("RON", it.moneda); assertNull(it.faraTVA) }
    }
}
