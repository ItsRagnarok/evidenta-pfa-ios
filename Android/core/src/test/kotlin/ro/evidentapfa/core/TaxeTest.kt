package ro.evidentapfa.core

import kotlin.test.*

internal fun lei(n: Long) = Bani.lei(n)
internal fun eroare(f: EroareRegistru.Fel, b: () -> Unit) = assertEquals(f, assertFailsWith<EroareRegistru> { b() }.fel)

class TaxeTest {
    private val r25 = ReguliFiscale.pentru(2025)!!
    private val r26 = ReguliFiscale.pentru(2026)!!
    private val r27 = ReguliFiscale.pentru(2027)!!
    private fun real(net: Long, r: ReguliFiscale = r26, pierderi: List<Pierdere> = emptyList(), p: SituatiePersonala = SituatiePersonala(), bonus: Boolean = false) = CalculTaxe.sistemReal(lei(net), r, pierderi, p, bonus)
    private fun verifica(t: RezultatTaxe, cas: Long, cass: Long, diferenta: Long = 0, impozit: Long) = assertEquals(listOf(cas, cass, diferenta, impozit).map(::lei), listOf(t.cas, t.cass, t.diferentaCASS, t.impozit))

    // Exemplele ANAF Cluj, aprilie 2026 (venituri 2025).
    @Test fun anafCluj() {
        val a = real(57_000, r25, p = SituatiePersonala(cassPasivLaMinim = true), bonus = true)
        verifica(a, 12_150, 5_700, impozit = 3_915)
        assertEquals(lei(39_150), a.venitImpozabil); assertEquals(lei(117), a.bonificatie)
        verifica(CalculTaxe.norma(lei(42_150), r25), 0, 4_215, impozit = 4_215)
        val c = real(42_000, r25, p = SituatiePersonala(alteVenituriIndependente = lei(45_000)))
        verifica(c, 12_150, 4_200, impozit = 3_193); assertEquals(lei(31_934), c.venitImpozabil)
    }
    // „Declarația unică, activități independente”, DGRFP Ploiești, venituri 2025.
    @Test fun anafPloiesti() {
        verifica(CalculTaxe.norma(lei(23_000), r25, SituatiePersonala(salarii = lei(60_000))), 0, 2_300, impozit = 2_300)
        verifica(real(10_000, r25, p = SituatiePersonala(pensionar = true)), 0, 1_000, impozit = 900)
        verifica(real(20_500, r25, p = SituatiePersonala(elev = true)), 0, 2_050, impozit = 1_845)
        verifica(real(50_000, r25, p = SituatiePersonala(elev = true)), 12_150, 5_000, impozit = 3_285)
        verifica(real(70_000, r25, listOf(Pierdere(2024, lei(5_000)))), 12_150, 7_000, impozit = 4_585)
        verifica(real(17_000, r25, p = SituatiePersonala(cassPasivLaMinim = true)), 0, 1_700, impozit = 1_530)
        verifica(real(17_000, r25), 0, 1_700, 730, 1_530)
    }
    // Calculate manual, 2026.
    @Test fun praguri() {
        real(120_000).let { assertEquals(lei(83_700), it.venitImpozabil); assertEquals(lei(44_670), it.total) }
        assertEquals(lei(3_330), real(10_000).total)
        assertEquals(lei(1_900), real(10_000, p = SituatiePersonala(salarii = lei(24_300))).total)
        assertEquals(lei(3_330), real(10_000, p = SituatiePersonala(salarii = lei(24_299))).total)
        real(400_000).let { assertEquals(lei(29_160), it.cass); assertEquals(lei(34_654), it.impozit) }
        fun cas(b: Bani) = CalculTaxe.sistemReal(b, r26).cas
        assertEquals(listOf(0L, 12_150, 12_150, 24_300).map(::lei), listOf(lei(48_600) - Bani(1), lei(48_600), lei(97_200) - Bani(1), lei(97_200)).map(::cas))
    }
    @Test fun pierderi() {
        real(20_000, r27, listOf(Pierdere(2025, lei(5_000)))).let { assertEquals(lei(595), it.diferentaCASS); assertEquals(lei(1_300), it.impozit) }
        val l = real(10_000, pierderi = listOf(Pierdere(2020, lei(9_000)), Pierdere(2024, lei(6_000)), Pierdere(2022, lei(3_000))))
        assertEquals(lei(7_000), l.pierdereFolosita); assertEquals(listOf(Pierdere(2024, lei(2_000))), l.pierderiRamase)
        real(-4_000).let { assertEquals(Bani.zero, it.total); assertEquals(listOf(Pierdere(2026, lei(4_000))), it.pierderiRamase) }
    }
    @Test fun norma() {
        assertEquals(lei(23_355), CalculTaxe.norma(lei(51_900), r27).total); assertEquals(lei(22_550), CalculTaxe.norma(lei(52_000), r26).total)
    }
    @Test fun cassMinimaNuSeMutaDinRotunjire() {
        for (b in 1L until 2_430_000 step 7_777) CalculTaxe.sistemReal(Bani(b), r26).let { assertEquals(lei(2_430), it.cass + it.diferentaCASS, "$b") }
    }
    @Test fun bani() {
        assertEquals("1.234.567,50", Bani(123_456_750).text); assertEquals("-0,05", Bani(-5).text)
        assertEquals(listOf(2L, 1, -2).map(::lei), listOf(150L, 149, -150).map { Bani(it).rotunjitLaLeu })
        for ((t, b) in listOf("1.234,50" to 123_450L, "1234.5" to 123_450L, "280" to 28_000L, "1.234" to 123_400L, "0,05" to 5L, "1.234.567,8" to 123_456_780L, "12," to 1_200L)) assertEquals(Bani(b), Bani.citeste(t), t)
        for (t in listOf("", "abc", "1,2345", "12.34.5", "-5", ",5", "1..2")) assertNull(Bani.citeste(t), t)
    }
}

class TermeneTest {
    @Test fun calendar() {
        assertEquals(3, Zi(2026, 12, 23).local.dayOfWeek.value)
        assertEquals(listOf(Zi(2025, 4, 20), Zi(2026, 4, 12), Zi(2027, 5, 2)), (2025..2027).map(Zi::paste))
        assertEquals(Zi(2026, 12, 30), Termene.eFactura(Zi(2026, 12, 22)))
        assertEquals(listOf(25, 25, 25, 26, 25, 25, 26, 25, 27, 25, 25, 27), (1..12).map { Zi(2027, it, 25).mutatInZiLucratoare.zi })
        assertEquals(Zi(2027, 5, 4), Zi(2027, 4, 30).mutatInZiLucratoare)
        assertNull(Zi.iso("2026-02-30")); assertNull(Zi.iso("")); assertEquals(Zi(2026, 2, 28), Zi.iso("2026-02-28T00:00"))
    }
    @Test fun obligatii() {
        val t = Termene.pentru(Profil(Forma.pfa, Regim.real), 2026, listOf(Zi(2026, 12, 19) to true))
        assertEquals(listOf(Termen.Fel.inventar, Termen.Fel.d301, Termen.Fel.d390, Termen.Fel.d212, Termen.Fel.evidentaFiscala), t.map { it.fel })
        assertEquals(listOf(Zi(2026, 12, 31), Zi(2027, 1, 25), Zi(2027, 1, 25), Zi(2027, 5, 25), Zi(2027, 5, 25)), t.map { it.data })
        assertEquals(2, Termene.pentru(Profil(Forma.ii, Regim.norma), 2026).size)
        assertTrue(Termene.pentru(Profil(Forma.pfa, Regim.real), 2026, listOf(Zi(2026, 2, 1) to false)).none { it.fel == Termen.Fel.d390 })
        assertTrue(Termene.pentru(Profil(Forma.`if`, Regim.real), 2026).any { it.fel == Termen.Fel.d204 })
        assertTrue(cifValid("RO 1590082")); assertFalse(cifValid("1590083")); assertFalse(cifValid("abc"))
    }

    /** Un cabinet are aceleași taxe ca un PFA în sistem real; cabinetele asociate împart venitul și depun D204, ca întreprinderea familială. */
    @Test fun profesiiLiberale() {
        fun e(f: Forma) = Evidenta(nume = "T", profil = Profil(f, Regim.real)).incasare(Zi(2026, 3, 1), "F1", "Client", Bani.lei(120_000), Mod.banca).first
        assertEquals(e(Forma.pfa).taxe(2026), e(Forma.cabinet).taxe(2026)); assertEquals(e(Forma.pfa).termene(2026), e(Forma.cabinet).termene(2026))
        assertEquals(e(Forma.`if`).cuCota(40).taxe(2026), e(Forma.asociate).cuCota(40).taxe(2026)); assertTrue(e(Forma.asociate).termene(2026).any { it.fel == Termen.Fel.d204 })
        assertEquals(listOf(Forma.cabinet, Forma.asociate), Forma.entries.filter { !it.poateNorma })
        val c = e(Forma.asociate).cuCota(40); assertEquals(c, Evidenta.dinJson(c.json()))
    }
}
