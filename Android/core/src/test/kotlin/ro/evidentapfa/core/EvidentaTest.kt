package ro.evidentapfa.core

import kotlin.test.*

class EvidentaTest {
    private val gol = Evidenta(nume = "Test", profil = Profil(Forma.pfa, Regim.real))
    private fun Evidenta.copie() = Evidenta.dinJson(json())
    private fun Evidenta.venit(z: Zi, d: String, s: Bani) = incasare(z, d, "", s, Mod.banca).first
    private fun Evidenta.cheltuit(z: Zi, d: String, s: Bani, c: Categorie, og: Origine = Origine.romania, p: Int = 100, m: Mod = Mod.banca, e: String = "") = plata(z, d, e, s, m, c, p, origine = og).first

    @Test fun totaluriSiDeduceri() {
        var r = Registru()
        fun a(z: Int, d: String, b: Long, f: FelOperatiune) { r = r.adauga(Zi(2026, 12, z), d, d, Bani(b), Mod.banca, f).first }
        a(22, "MD-0048", 650_000, FelOperatiune.Venit); a(19, "SW-1", 31_240, FelOperatiune.Cheltuiala(Deducere.Integral)); a(17, "BON-7", 28_000, FelOperatiune.Cheltuiala(Deducere.AutoMixt))
        a(15, "MD-0047", 420_000, FelOperatiune.Venit); a(11, "TEL-12", 8_900, FelOperatiune.Cheltuiala(Deducere.ParteActivitate(60))); a(8, "CH-12", 120_000, FelOperatiune.Cheltuiala(Deducere.Integral)); a(3, "MD-0046", 350_000, FelOperatiune.Venit)
        val t = r.totaluri(2026, 12)
        assertEquals("14.200,00", t.incasari.banca.text); assertEquals("1.881,40", t.plati.suma.text)
        assertEquals("1.705,80", SituatieAnuala(r, emptyList(), 2026).cheltuieliDeductibile.text)
        assertEquals(listOf(3, 8, 11, 15, 17, 19, 22), r.cronologic(2026).map { it.data.zi })
        r = r.inchideLuna(2026, 12)
        eroare(EroareRegistru.Fel.lunaInchisa) { a(2, "X", 100, FelOperatiune.Venit) }
        r = r.storneaza(1, Zi(2027, 1, 5), "sumă greșită").first
        assertEquals(lei(-6_500), r.totaluri(2027).incasari.suma)
        eroare(EroareRegistru.Fel.dejaStornata) { r.storneaza(1, Zi(2027, 1, 6), "") }
    }
    @Test fun praguriSiIncasari() {
        fun p(net: String, e: Evidenta = gol) = e.venit(Zi(2026, 3, 2), "F1", Bani.citeste(net)!!).praguriTaxe(2026).map { "${it.titlu} ${it.procent}" }
        assertEquals(listOf("Pensie, CAS 35%", "Sănătate, CASS 70%"), p("17127,41")); assertEquals(listOf("Pensie, CAS 99%", "Sănătate, CASS 16%"), p("48599,99")); assertEquals(listOf("Pensie, CAS 50%", "Sănătate, CASS 16%"), p("48600"))
        assertEquals(listOf("Pensie, CAS 100%", "Sănătate, CASS 33%"), p("97200")); assertEquals(listOf("Pensie, CAS 100%", "Sănătate, CASS 100%"), p("300000")); assertEquals(listOf("Sănătate, CASS 3%"), p("10000", gol.copy(persoana = SituatiePersonala(pensionar = true))))
        val (cas, cass) = gol.venit(Zi(2026, 3, 2), "F1", Bani(1_712_741)).praguriTaxe(2026); assertEquals("Nu plătești acum. Ai câștigat net 17.127 lei. De la 48.600 lei plătești 12.150 lei pe an.", cas.detaliu); assertEquals("Plătești minimul, 2.430 lei pe an. Ai câștigat net 17.127 lei. Crește abia după 24.300 lei.", cass.detaliu)
        assertEquals(listOf("Pensie, CAS 0%", "Sănătate, CASS 0%"), gol.praguriTaxe(2026).map { "${it.titlu} ${it.procent}" }); assertTrue(gol.praguriTaxe(2031).isEmpty())
        // Cu salariu destul de mare în an, rămân doar cei 10%, fără completare.
        fun d(net: String, e: Evidenta = gol) = e.venit(Zi(2026, 3, 2), "F1", Bani.citeste(net)!!).praguriTaxe(2026).map { it.detaliu }
        assertEquals("Plătești 10% din câștig: 1.713 lei. Nu trebuie să completezi până la minimul de 2.430 lei, fiindcă ai avut și salariu.", d("17127,41", gol.cuSalarii(lei(24_300), 2026))[1])
        assertEquals(listOf("Plătești 12.150 lei pe an. Ai câștigat net 48.600 lei. De la 97.200 lei plătești 24.300 lei.", "Plătești 10% din câștig: 4.860 lei. Nu mai crește după 291.600 lei."), d("48600")); assertEquals(listOf("Plătești 24.300 lei pe an. Nu mai crește, oricât câștigi.", "Plătești 29.160 lei pe an. Nu mai crește, oricât câștigi."), d("300000"))
        val e = gol.venit(Zi(2025, 5, 5), "A", lei(100)).venit(Zi(2026, 5, 5), "B", lei(250)); assertEquals(lei(350), e.incasatTotal); assertEquals("Toți anii la un loc: 350,00 lei încasați. Taxele sunt o estimare.", e.textIncasari(2026)); assertEquals("Taxele sunt o estimare.", gol.venit(Zi(2026, 5, 5), "B", lei(250)).textIncasari(2026))
    }
    /** CF art. 310 alin. (2): plafonul de TVA e pe an calendaristic, nu pe ultimele 12 luni. */
    @Test fun pragulDeTvaEPeAn() {
        val e = gol.venit(Zi(2026, 12, 31), "A", Bani.citeste("394999,99")!!).venit(Zi(2027, 1, 1), "B", lei(3950)); val (v, n) = e.pragTVA(2026) to e.pragTVA(2027)
        assertEquals("99%", v.procent); assertEquals("1%", n.procent); assertTrue(n.detaliu.startsWith("Nu plătești TVA. Ai încasat 3.950 lei în 2027.")); assertEquals("0%", e.pragTVA(2028).procent); assertEquals("200%", gol.venit(Zi(2026, 5, 5), "C", lei(790_000)).pragTVA(2026).procent)
    }
    /** La 1 ianuarie, anul încheiat rămâne la o apăsare distanță. */
    @Test fun aniiDeAles() {
        val azi = Zi(2027, 1, 1); assertEquals(listOf(2026, 2027), gol.ani(azi)); assertEquals(listOf(2026, 2027), gol.venit(Zi(2026, 5, 5), "B", lei(250)).ani(azi))
        val doi = gol.venit(Zi(2025, 5, 5), "A", lei(100)).venit(Zi(2026, 5, 5), "B", lei(250)); assertEquals(listOf(2025, 2026, 2027), doi.ani(azi)); assertEquals(listOf(2026, 2027, 2028), doi.ani(Zi(2028, 2, 1)))
    }
    @Test fun validari() {
        fun a(d: String, s: Bani, f: FelOperatiune = FelOperatiune.Venit) = Registru().adauga(Zi(2026, 1, 9), d, "", s, Mod.banca, f)
        eroare(EroareRegistru.Fel.documentLipsa) { a(" ", lei(1)) }; eroare(EroareRegistru.Fel.sumaInvalida) { a("A", Bani.zero) }
        eroare(EroareRegistru.Fel.procentInvalid) { a("A", lei(1), FelOperatiune.Cheltuiala(Deducere.ParteActivitate(101))) }
    }
    @Test fun aportProtocolAmortizare() {
        val r = Registru().adauga(Zi(2026, 3, 2), "A", "", lei(100_000), Mod.banca, FelOperatiune.Venit).first
            .adauga(Zi(2026, 3, 2), "B", "", lei(2_000), Mod.banca, FelOperatiune.IncasareNeimpozabila).first
            .adauga(Zi(2026, 3, 3), "C", "", lei(3_000), Mod.banca, FelOperatiune.Cheltuiala(Deducere.ProtocolLimitat)).first
        val m = MijlocFix("Laptop", lei(7_000), Zi(2026, 3, 10), 36)
        val s = SituatieAnuala(r, listOf(m), 2026)
        assertEquals(listOf(100_000L, 1_750, 1_965).map(::lei), listOf(s.venitBrut, s.amortizare, s.protocolDedus))
        assertEquals(lei(7_000), (2025..2031).totalDe { m.amortizare(it) })
    }
    @Test fun csv() {
        val l = Registru().adauga(Zi(2026, 1, 9), "F;1", "=SUM(\"x\")", Bani(123_450), Mod.numerar, FelOperatiune.Venit).first.csv(2026, 1).split("\r\n")
        assertEquals("1;2026-01-09;\"F;1\";\"'=SUM(\"\"x\"\")\";1.234,50;;;", l[1]); assertEquals(";;;Total;1.234,50;0,00;0,00;0,00", l[2])
    }
    @Test fun echipamentSiStornare() {
        var (e, id) = gol.venit(Zi(2026, 1, 5), "F1", lei(50_000)).plata(Zi(2026, 6, 5), "L1", "Laptop", lei(7_200), Mod.banca, Categorie.echipament)
        assertEquals(lei(1_200), e.situatie(2026).cheltuieliDeductibile)
        e = e.storneaza(id, Zi(2026, 6, 6), "retur")
        assertEquals(Bani.zero, e.situatie(2026).cheltuieliDeductibile)
        e = e.cheltuit(Zi(2026, 7, 5), "M", Bani(499_999), Categorie.echipament)
        assertEquals(Bani(499_999), e.situatie(2026).cheltuieliDeductibile); assertEquals(1, e.mijloaceFixe.size)
    }
    @Test fun salvareSiTermene() {
        val (e, id) = gol.copy(profil = Profil(Forma.ii, Regim.norma), norme = mapOf(2026 to lei(52_000))).plata(Zi(2026, 5, 5), "S", "Abonament", lei(100), Mod.banca, Categorie.software, origine = Origine.ue).let { it.first.inchideLuna(2026, 5) to it.second }
        val d = e.copie()
        assertEquals(e, d); assertEquals(lei(22_550), d.taxe(2026)?.total)
        assertTrue(d.registru.esteInchisa(2026, 5)); assertFalse(d.registru.esteInchisa(2026, 6)); assertNull(d.taxe(2025)); assertNull(d.taxe(2030))
        assertTrue(d.termene(2026).any { it.fel == Termen.Fel.d390 }); assertTrue(e.storneaza(id, Zi(2026, 6, 1), "x").termene(2026).none { it.fel == Termen.Fel.d301 })
    }
    @Test fun subMinimCuBani() {
        var e = gol.venit(Zi(2026, 11, 5), "F1", Bani(1_234_567))
        assertEquals(lei(3_541), e.taxe(2026)?.total)        // 2.430 + 10% × (12.345,67 − 1.235)
        e = e.cheltuit(Zi(2026, 11, 6), "C1", Bani(34_567), Categorie.software).cheltuit(Zi(2026, 11, 7), "C2", Bani(10_050), Categorie.auto).cheltuit(Zi(2026, 11, 8), "C3", lei(500), Categorie.retragere)
        assertEquals(Bani(1_194_975), e.situatie(2026).venitNet); assertEquals(Bani(55_025), e.situatie(2026).platiNescazute)
        assertEquals(listOf(1_195L, 1_075, 3_505).map(::lei), e.taxe(2026)!!.let { listOf(it.cass, it.impozit, it.total) })
    }
    @Test fun modificaSiSterge() {
        var (e, p) = gol.venit(Zi(2026, 5, 1), "F1", lei(1_000)).plata(Zi(2026, 5, 2), "None", "B", lei(100), Mod.banca, Categorie.software, origine = Origine.ue)
        e = e.modificaPlata(p, Zi(2026, 6, 2), "F9", "C", lei(200), Mod.numerar, Categorie.software, 50)
        e.registru.cu(p)!!.let { assertEquals("F9", it.document); assertEquals(Zi(2026, 6, 2), it.data); assertEquals(Origine.romania, it.origine) }
        assertEquals(lei(100), e.situatie(2026).cheltuieliDeductibile)
        eroare(EroareRegistru.Fel.documentLipsa) { e.modificaPlata(p, Zi(2026, 6, 2), " ", "", lei(1), Mod.banca, Categorie.altele) }
        e = e.sterge(p)
        // Numărul șters nu se refolosește, nici după salvare și citire.
        assertEquals(p + 1, e.copie().incasare(Zi(2026, 7, 1), "F2", "", lei(1), Mod.banca).second)
        eroare(EroareRegistru.Fel.operatiuneInexistenta) { e.sterge(99) }
    }
    @Test fun lunaInchisaSiStornarea() {
        var (e, a) = gol.incasare(Zi(2026, 5, 1), "F1", "A", lei(10), Mod.banca)
        val b = a + 1
        e = e.venit(Zi(2026, 6, 1), "F2", lei(20)).storneaza(b, Zi(2026, 6, 2), "x")
        assertFalse(e.registru.sePoateModifica(b)); assertFalse(e.registru.sePoateSterge(b)); assertFalse(e.registru.sePoateModifica(b + 1))
        eroare(EroareRegistru.Fel.areStornare) { e.sterge(b) }
        e = e.sterge(b + 1).inchideLuna(2026, 5)
        assertTrue(e.registru.sePoateModifica(b)); assertEquals(lei(30), e.situatie(2026).venitBrut); assertFalse(e.registru.sePoateModifica(a))
        eroare(EroareRegistru.Fel.lunaInchisa) { e.sterge(a) }
        // Nici mutată într-o lună închisă.
        eroare(EroareRegistru.Fel.lunaInchisa) { e.modificaIncasare(b, Zi(2026, 5, 9), "F2", "", lei(20), Mod.banca, true) }
    }
    @Test fun modificaEchipament() {
        var (e, id) = gol.plata(Zi(2026, 6, 5), "L", "Laptop", lei(7_200), Mod.banca, Categorie.echipament)
        e = e.modificaPlata(id, Zi(2026, 6, 5), "L", "Laptop", lei(7_200), Mod.banca, Categorie.echipament, luniAmortizare = 24)
        assertEquals(1, e.mijloaceFixe.size); assertEquals(lei(1_800), e.situatie(2026).cheltuieliDeductibile)
        e = e.modificaPlata(id, Zi(2026, 6, 5), "L", "Laptop", lei(4_000), Mod.banca, Categorie.echipament)
        assertTrue(e.mijloaceFixe.isEmpty()); assertEquals(lei(4_000), e.situatie(2026).cheltuieliDeductibile)
    }
    @Test fun angajari() {
        val a = Angajare(0, lei(5_000), Zi(2020, 3, 1), Zi(2026, 8, 31))
        assertEquals(listOf(40_000L, 60_000, 0, 0, 50_000).map(::lei), listOf(2026, 2025, 2027, 2019, 2020).map(a::total))
        fun t(de: Zi, pana: Zi?) = Angajare(0, lei(3_000), de, pana).total(2026)
        assertEquals(listOf(1_500L, 6_000, 0).map(::lei), listOf(t(Zi(2026, 4, 16), Zi(2026, 4, 30)), t(Zi(2026, 11, 1), null), t(Zi(2026, 5, 9), Zi(2026, 5, 1))))
        val e = gol.venit(Zi(2026, 11, 5), "F1", lei(10_000)).venit(Zi(2027, 2, 5), "F2", lei(10_000))
        fun dif(x: Evidenta, an: Int) = x.taxe(an)!!.diferentaCASS
        assertEquals(lei(1_430), dif(e, 2026))
        e.cuAngajari(listOf(Angajare(0, lei(5_000), Zi(2024, 1, 1), Zi(2026, 10, 31)))).let { assertEquals(lei(1_900), it.taxe(2026)!!.total); assertEquals(lei(1_595), dif(it, 2027)) }
        assertEquals(lei(1_430), dif(e.cuAngajari(listOf(Angajare(0, lei(4_050), Zi(2026, 1, 1), Zi(2026, 6, 29)))), 2026))
        e.cuSalarii(lei(24_300), 2026).let { assertEquals(Bani.zero, dif(it, 2026)); assertNotEquals(Bani.zero, dif(it, 2027)) }
        gol.copy(persoana = SituatiePersonala(salarii = lei(60_000))).copie().let { assertEquals(lei(60_000), it.salarii(2026)); assertEquals(Bani.zero, it.salarii(2027)) }
    }
    @Test fun documenteSiTermeneBifate() {
        var e = gol.venit(Zi(2026, 12, 1), "F1", lei(20_000)).cheltuit(Zi(2026, 12, 2), "A", lei(100), Categorie.software, Origine.ue, 60).cheltuit(Zi(2026, 12, 3), "B", lei(50), Categorie.software, Origine.afaraUE, m = Mod.numerar)
            .cheltuit(Zi(2026, 6, 3), "C", lei(7_200), Categorie.echipament, e = "Laptop").cheltuit(Zi(2026, 12, 4), "D", lei(300), Categorie.protocol_).cheltuit(Zi(2026, 12, 5), "E", lei(9), Categorie.software, Origine.ue)
        e = e.storneaza(6, Zi(2026, 12, 6), "x")
        val ref = e.randuriEvidentaFiscala(2026)
        val s = e.situatie(2026)
        assertEquals(s.cheltuieliDeductibile, ref.filter { !it.total }.totalDe { it.valoare }); assertEquals(s.venitNet, ref.last().valoare); assertEquals(lei(20_000), ref.first().valoare)
        assertEquals(lei(110), ref.first { it.text == Categorie.software.nume }.valoare)
        assertEquals(listOf("A", "B"), e.achizitiiExterne(2026, 12).map { it.document }); assertEquals(listOf("A"), e.achizitiiExterne(2026, 12, true).map { it.document })
        assertEquals(Total(lei(-50), lei(12_400)), e.soldDinRegistru(Zi(2026, 12, 31)))
        val i = Inventar(banca = lei(12_400), creante = lei(5), bunuri = listOf(Inventar.Bun(1, "Imprimantă", lei(900)), Inventar.Bun(2, "", Bani.zero)))
        e = e.cuInventar(i, 2026)
        assertEquals(listOf(7_200L, 900, 12_400, 0, 5).map(::lei), e.randuriInventar(2026).map { it.valoare }); assertEquals(2, e.randuriInventar(2025).size)
        val t = e.termene(2026).first { it.fel == Termen.Fel.d301 }
        assertEquals(2026 to 12, t.lunaDeclarata)
        val d = e.bifeaza(t, true).copie()
        assertTrue(d.esteGata(t)); assertEquals(i, d.inventar(2026)); assertFalse(d.bifeaza(t, false).esteGata(t))
    }
    @Test fun intreprindereFamiliala() {
        val e = gol.copy(profil = Profil(Forma.`if`, Regim.real)).venit(Zi(2026, 3, 1), "F", lei(100_000))
        assertEquals(lei(24_300), e.taxe(2026)?.cas)
        val c = e.cuCota(40).copie()
        // 40.000 lei: sub 12 salarii, deci fără CAS; CASS 4.000; impozit 3.600.
        assertEquals(lei(40_000), c.venitNetPropriu(2026)); assertEquals(lei(7_600), c.taxe(2026)?.total)
        assertEquals(100, c.copy(profil = Profil(Forma.pfa, Regim.real)).cota)
    }
    @Test fun lunaDeInchis() {
        assertNull(gol.lunaDeInchis(Zi(2027, 1, 2)))
        val e = gol.venit(Zi(2026, 12, 1), "F", lei(1)).venit(Zi(2026, 10, 1), "F", lei(1))
        assertEquals(2026 to 10, e.lunaDeInchis(Zi(2026, 12, 9)))
        e.inchideLuna(2026, 10).let { assertNull(it.lunaDeInchis(Zi(2026, 12, 9))); assertEquals(2026 to 12, it.lunaDeInchis(Zi(2027, 1, 1))) }
    }
}
