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
}
