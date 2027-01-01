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
        assertEquals(listOf("Număr document" to "FACT-IE-001", "Data document" to "10/12/2026", "Valoare în valută" to "54,00", "Tip valută" to "EUR", "Curs valutar" to "5,1000", "Bază de impozitare" to "275", "TVA datorat" to "57,75"), d.randuri[0].casute())
        assertNull(e.intrebareANAF(2026, 12)); assertNull(e.mesajFurnizor(d.randuri[0])); assertTrue(e.declaratiaTVA(2026, 11).randuri.isEmpty()); assertEquals("0 lei", e.declaratiaTVA(2026, 11).textSuma)
    }
    @Test fun rotunjiri() {
        fun baza(suma: Long, v: Valuta?) = gol.ia(1, "A", suma, Origine.ue, v).first.declaratiaTVA(2026, 12).randuri.single()
        // 1,00 × 5,4950 = 5,495: o singură rotunjire, la 5 lei, nu întâi la ban și apoi la 6.
        assertEquals(Bani.lei(5), baza(550, Valuta(Bani(100), "EUR", 54_950)).baza); assertEquals(Bani.lei(6), baza(550, Valuta(Bani(100), "EUR", 55_000)).baza)
        baza(12_350, null).let { assertEquals("RON", it.moneda); assertEquals("1,0000", it.textCurs); assertEquals(Bani(12_350), it.suma); assertEquals(Bani.lei(124), it.baza); assertEquals(Bani(2_604), it.tva) }
        // Forintul e cotat la 100 de unități: în formular se trece suma în lei.
        baza(13_456, Valuta(Bani(1_000_000), "HUF", 13_456, 100)).let { assertEquals("RON", it.moneda); assertEquals(Bani(13_456), it.suma); assertEquals(Bani.lei(135), it.baza) }
        assertEquals("1234,50", baza(123_450, null).casute()[2].second)
    }
    @Test fun facturaCuTVA() {
        // 121 EUR, din care 21 EUR TVA, la 5,1000.
        val e = gol.copy(firma = Firma("12345674", "ANA EXEMPLU PFA")).ia(10, "F-1", 61_710, Origine.ue, Valuta(Bani(12_100), "EUR", 51_000), 10_710).first.ia(12, "F-2", 10_000, Origine.afaraUE, null, 1_000, "Sample Inc").first
        val d = e.declaratiaTVA(2026, 12); val (a, b) = d.randuri
        assertEquals(ValoriTVA(Bani(10_000), Bani.lei(510), Bani(10_710)), a.faraTVA); assertEquals(Bani.lei(617), a.baza); assertEquals(Bani(12_957), a.tva); assertEquals(Bani(2_100), a.tvaFurnizor)
        assertEquals(ValoriTVA(Bani(9_000), Bani.lei(90), Bani(1_890)), b.faraTVA); assertEquals(Bani(2_100), b.tva)
        assertEquals(Bani(12_600), d.minim); assertEquals(Bani(15_057), d.maxim); assertEquals(d.maxim, d.dePlatit); assertEquals("între 126 și 150,57 lei", d.textSuma)
        assertEquals(listOf("100,00", "EUR", "5,1000", "510", "107,10"), a.casute(faraTVAulFurnizorului = true).drop(2).map { it.second }); assertEquals("121,00", a.casute()[2].second)
        assertEquals("""
            Bună ziua,

            Activitatea mea (PFA) nu este înregistrată în scopuri de TVA. În decembrie 2026 am cumpărat servicii din străinătate, iar pe factură era deja TVA:
            - Exemplu Ltd, din UE: factura F-1 din 10 decembrie 2026, 121,00 EUR, din care TVA 21,00 EUR
            - Sample Inc, din afara UE: factura F-2 din 12 decembrie 2026, 100,00 RON, din care TVA 10,00 RON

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
        assertTrue("My Romanian tax number: 12345674" in e.mesajFurnizor(b)!!)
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
    private fun operatiune(extra: String = "") = """{"id":1,"data":{"an":2026,"luna":12,"zi":10},"document":"F-1","explicatie":"Exemplu Ltd","suma":{"valoare":61710},"mod":"banca","fel":{"cheltuiala":{"_0":{"integral":{}}}},"categorie":"software","origine":"ue"$extra}"""
    private fun fisier(extra: String = "") = """{"versiune":1,"nume":"Ana","profil":{"forma":"pfa","regim":"real"},"persoana":{"salarii":{"valoare":0},"pensionar":false,"elev":false,"sistemPropriuDePensii":false,"cassPasivLaMinim":false,"alteVenituriIndependente":{"valoare":0}},"norme":{},"pierderi":[],"registru":{"operatiuni":[${operatiune(extra)}]},"mijloaceFixe":[],"blocare":false}"""
    @Test fun fisierVechiNeschimbat() { val e = Evidenta.dinJson(fisier()); assertNull(e.registru.operatiuni[0].valuta); assertEquals(Json.parseToJsonElement(fisier()), Json.parseToJsonElement(e.json())) }
    @Test fun fisierNouNeschimbat() {
        val s = fisier(""","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":1},"tvaFactura":{"valoare":10710}"""); val e = Evidenta.dinJson(s)
        assertEquals(Valuta(Bani(12_100), "EUR", 51_000), e.registru.operatiuni[0].valuta); assertEquals(Bani(10_710), e.registru.operatiuni[0].tvaFactura); assertEquals(Json.parseToJsonElement(s), Json.parseToJsonElement(e.json()))
        // Valori fără sens într-un fișier: se citește, iar declarația folosește suma în lei.
        Evidenta.dinJson(fisier(""","valuta":{"suma":{"valoare":12100},"moneda":"EUR","curs":51000,"unitati":0},"tvaFactura":{"valoare":99999}""")).declaratiaTVA(2026, 12).randuri.single().let { assertEquals("RON", it.moneda); assertNull(it.faraTVA) }
    }
}
