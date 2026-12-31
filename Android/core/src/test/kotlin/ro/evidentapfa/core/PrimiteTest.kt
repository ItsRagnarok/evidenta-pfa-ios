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
}
