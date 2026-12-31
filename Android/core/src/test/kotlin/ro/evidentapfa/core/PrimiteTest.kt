package ro.evidentapfa.core

import kotlin.test.*

class PrimiteTest {
    private val l = FacturaPrimita.lista("""{"primite":[{"id":"3000000001","tip":"factura","numar":"HX 4471","emisa":"2026-12-20","scadenta":"2027-01-19","moneda":"RON","total":121000,"tva":21000,"platit":0,"furnizor":{"nume":"Hârtie SRL","cui":"RO10000008","adresa":"Str. 1","tara":"RO"},"client":{"nume":"Marin Ana PFA"},"note":"","stare":"noua","pana":"2027-12-30"},{"id":"3000000002","tip":"credit","numar":"S 1","emisa":"2026-12-21","scadenta":null,"moneda":"EUR","total":-5000,"tva":0,"furnizor":{"nume":" ","cui":"","adresa":"","tara":"DE"},"note":"","stare":"noua","pana":"2027-12-30"}],"dupa":"2026-12-20|3000000001","verificate":1,"noi":2}""")
    @Test fun seCitesteLista() {
        val (a, b) = l.facturi; assertEquals("2026-12-20|3000000001", l.dupa); assertEquals(2, l.noi); assertEquals("1.210,00 lei", a.suma); assertEquals("-50,00 EUR", b.suma); assertEquals("Furnizor fără nume", b.nume); assertTrue(b.eStorno)
        assertEquals("Nouă", a.eticheta(Zi(2027, 1, 19))); assertEquals("Termen depășit", a.eticheta(Zi(2027, 1, 20))); assertEquals("La cheltuieli", a.copy(stare = "folosita").eticheta(Zi(2027, 2, 1))); assertEquals("Ascunsă", a.copy(stare = "ascunsa").eticheta(Zi(2027, 1, 1))); assertEquals("Storno", b.eticheta(Zi(2027, 1, 1)))
    }
    @Test fun isiGasestePlata() {
        val a = l.facturi[0]; var r = Registru(); fun plata(z: Zi, bani: Long): Int { val (n, i) = r.adauga(z, "Extras $bani", "X", Bani(bani), Mod.banca, FelOperatiune.Cheltuiala(Deducere.Integral)); r = n; return i }
        val departe = plata(Zi(2026, 12, 1), 121_000); val aproape = plata(Zi(2026, 12, 22), 121_000); plata(Zi(2026, 12, 21), 120_999); plata(Zi(2026, 11, 10), 121_000); val cuAct = plata(Zi(2026, 12, 20), 121_000)
        r = r.adauga(Zi(2026, 12, 20), "F 1", "Client", Bani(121_000), Mod.banca, FelOperatiune.Venit).first
        assertEquals(listOf(aproape, departe), a.platiPotrivite(r) { it == cuAct }.map { it.id }); assertTrue(a.copy(moneda = "EUR").platiPotrivite(r) { false }.isEmpty()); assertTrue(a.copy(tip = "credit").platiPotrivite(r) { false }.isEmpty())
    }
    @Test fun stieCeEDejaTrecut() {
        val a = l.facturi[0].copy(dePlata = 81_000); fun cu(doc: String, bani: Long, nume: String) = Registru().adauga(Zi(2026, 12, 22), doc, nume, Bani(bani), Mod.banca, FelOperatiune.Cheltuiala(Deducere.Integral)).first
        for ((r, da) in listOf(cu("hx-4471", 81_000, "X") to true, cu("HX 4471", 121_000, "X") to true, cu("HX4471", 5_000, "HÂRTIE  SRL") to true, cu("HX 4471", 5_000, "X") to false, cu("HX 447", 81_000, "Hârtie SRL") to false)) assertEquals(da, a.inRegistru(r) != null)
        assertEquals(1, a.platiPotrivite(cu("Extras", 81_000, "X")) { false }.size); assertTrue(a.platiPotrivite(cu("Extras", 121_000, "X")) { false }.isEmpty()); assertEquals("La cheltuieli", a.eticheta(Zi(2027, 1, 1), true))
        for (t in listOf("autofactura", "necitita", "credit")) { val x = a.copy(tip = t); assertFalse(x.seCheltuie); assertNotNull(x.lamurire); assertNull(x.inRegistru(cu("HX 4471", 81_000, "X"))) }; assertNull(a.lamurire); assertEquals(Bani(121_000), l.facturi[0].plata)
    }
    @Test fun facturiSiPlatiFataInFata() {
        var r = Registru(); val azi = Zi(2026, 12, 31)
        fun scrie(z: Zi, doc: String, bani: Long, fel: FelOperatiune, sursa: String?, c: Categorie? = null): Int { val (n, i) = r.adauga(z, doc, "X", Bani(bani), Mod.banca, fel, c, sursa = sursa); r = n; return i }
        val chelt = FelOperatiune.Cheltuiala(Deducere.Integral)
        val venit = scrie(Zi(2026, 12, 3), "Extras 12.2026", 50_000, FelOperatiune.Venit, "banca:1"); scrie(Zi(2026, 12, 3), "TC 0001", 60_000, FelOperatiune.Venit, "banca:2"); scrie(Zi(2026, 12, 4), "Extras 12.2026", 70_000, FelOperatiune.IncasareNeimpozabila, "banca:3")
        scrie(Zi(2026, 12, 4), "Extras 12.2026", 80_000, FelOperatiune.Venit, null); scrie(Zi(2025, 12, 29), "Extras 12.2025", 90_000, FelOperatiune.Venit, "banca:4"); val margine = scrie(Zi(2025, 12, 30), "Extras 12.2025", 100, FelOperatiune.Venit, "banca:5")
        val veche = scrie(Zi(2026, 12, 5), "Extras 12.2026", 1_000, chelt, "banca:6", Categorie.altele); val noua = scrie(Zi(2026, 12, 22), "Extras 12.2026", 121_000, chelt, "banca:7", Categorie.altele)
        val cuAct = scrie(Zi(2026, 12, 23), "Extras 12.2026", 2_000, chelt, "banca:8", Categorie.altele); scrie(Zi(2026, 12, 23), "Extras 12.2026", 300, chelt, "banca:9", Categorie.comisioane)
        val stornata = scrie(Zi(2026, 12, 24), "Extras 12.2026", 4_000, chelt, "banca:10", Categorie.altele); r = r.storneaza(stornata, Zi(2026, 12, 25), "greșit").first
        fun f(id: String, scadenta: Zi?, rest: Long, trecuta: Operatiune? = null, moneda: String = "RON") = FacturaDeIncasat(id, "TC", id, "Client", Zi(2026, 12, 1), scadenta, Bani(rest), Bani(rest), moneda, null, null, trecuta)
        val a = l.facturi[0]; val x = FacturiSiPlati(r, listOf(f("1", null, 100), f("2", Zi(2027, 1, 5), 200), f("3", Zi(2026, 12, 30), 300), f("4", Zi(2026, 12, 1), 400), f("5", Zi(2026, 11, 1), 500, r.operatiuni[0]), f("6", Zi(2027, 1, 9), 600, moneda = "EUR")),
            listOf(a, a.copy(id = "b", numar = "B 2", total = 5_000, scadenta = null), a.copy(id = "c", stare = "folosita"), a.copy(id = "d", stare = "ascunsa"), a.copy(id = "e", tip = "credit"), a.copy(id = "g", numar = "TC-0001", total = 60_000), a.copy(id = "h", dePlata = 0), a.copy(id = "i", numar = "I 9", moneda = "EUR")), azi) { it == cuAct }
        assertEquals(listOf("4", "3", "2", "6", "1"), x.dePrimit.map { it.id }); assertEquals(Bani(1_000), x.totalDePrimit)
        assertEquals(listOf("b", a.id, "g", "i"), x.dePlatit.map { it.id }); assertEquals(setOf(a.id), x.parPlatite); assertEquals(Bani(65_000), x.totalDePlatit)
        assertEquals(listOf(venit, margine), x.incasariFara.map { it.id }); assertEquals(Bani(50_100), x.totalIncasariFara); assertEquals(listOf(noua, veche), x.platiFara.map { it.id }); assertEquals(Bani(122_000), x.totalPlatiFara)
        assertFalse(x.totulSePotriveste); assertTrue(FacturiSiPlati(Registru(), emptyList(), listOf(a.copy(stare = "folosita")), azi) { false }.totulSePotriveste)
    }
}
