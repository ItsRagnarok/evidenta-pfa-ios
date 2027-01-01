package ro.evidentapfa.core

import kotlin.test.*

/** Banii veniți prin extras și factura lor, ratele egale și numerele după o copie restaurată. Aceleași teste sunt în Swift, în IncasariDinExtrasTests. */
class IncasariDinExtrasTest {
    private val azi = Zi(2027, 1, 1)
    private val banca = Zi(2026, 12, 11)
    private fun gol() = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun Evidenta.venit(z: Zi, d: String, n: String, s: Long, sursa: String? = null, m: Mod = Mod.banca) = incasare(z, d, n, Bani.lei(s), m, sursa = sursa)

    @Test fun incasareaFacturii() {
        val (e, b) = gol().venit(banca, "Extras 12.2026", "EXEMPLU SRL", 1_000, "banca:1")
        fun g(x: Evidenta, c: String, s: Long, z: Zi?) = x.registru.incasareaFacturii(c, Bani.lei(s), z)?.operatiune?.id
        assertEquals(b, g(e, "Exemplu SRL", 1_000, Zi(2026, 12, 1))); assertEquals(b, g(e, "Alt nume", 1_000, null)); assertEquals(b, g(e, "Exemplu SRL", 1_000, Zi(2027, 1, 11)))
        assertNull(g(e, "Exemplu SRL", 1_000, Zi(2027, 1, 12)), "banii nu vin cu mai mult de o lună înainte de factură"); assertNull(g(e, "Exemplu SRL", 999, null))
        // Cea de la același client e prima, chiar dacă alta e mai nouă.
        val (d, _) = e.venit(Zi(2026, 12, 20), "Extras 12.2026", "ALTUL SRL", 1_000, "banca:2"); assertEquals(b, g(d, "Exemplu SRL", 1_000, null)); assertEquals(2, g(d, "Necunoscut", 1_000, null))
        val x = e.registru.incasareaFacturii("Exemplu SRL", Bani.lei(1_000), null)!!
        assertEquals("E încasarea din extras?", x.titlu); assertEquals("E încasarea din 11 decembrie 2026", x.butonE); assertEquals("E altă încasare", x.butonAlta)
        assertEquals("Ai deja în registru o încasare din extras: EXEMPLU SRL, 1.000,00 lei, din 11 decembrie 2026, fără factură. Dacă e aceeași, pun numărul facturii la ea, ca să nu se socotească de două ori.", x.text)
        // Primește numărul facturii și rămâne a băncii: extrasul nu o mai aduce o dată, iar altă factură nu o mai cere.
        val p = e.puneFactura(b, "TC 0001", "Exemplu SRL"); val o = p.registru.operatiuni.single()
        assertEquals(listOf("TC 0001", "Exemplu SRL", "banca:1"), listOf(o.document, o.explicatie, o.sursa)); assertEquals(FelOperatiune.Venit, o.fel); assertEquals(banca, o.data); assertEquals(Bani.lei(1_000), p.situatie(2026).venitBrut); assertNull(g(p, "Exemplu SRL", 1_000, null))
    }
    /** Scrisă de mână după ce a venit prin extras: se întreabă la adăugare, iar cea scăpată o găsește verificarea. */
    @Test fun incasareDeDouaOri() {
        val (e, b) = gol().venit(banca, "Extras 12.2026", "EXEMPLU SRL", 1_000, "banca:1")
        fun d(n: String, z: Zi, plata: Boolean = false) = e.registru.dinExtras(n, Bani.lei(1_000), z, plata = plata) { false }?.operatiune?.id
        assertEquals(b, d("Exemplu SRL", banca)); assertEquals(b, d("Altul", Zi(2026, 12, 1))); assertNull(d("Exemplu SRL", Zi(2026, 12, 17))); assertNull(d("Exemplu SRL", banca, plata = true))
        val (x, s) = e.venit(azi.plus(-20), "TC 0001", "Exemplu SRL", 1_000); val l = x.verifica(azi)
        assertEquals(listOf("extras-$b-$s"), l.map { it.cheie }); assertTrue("Dacă e aceeași încasare, se socotește de două ori." in l[0].text); assertEquals(listOf("E aceeași, șterge-o pe cea din extras", "Sunt două încasări"), l[0].butoane.map { it.text })
        val u = x.repara(l[0].butoane[0].ce); assertEquals(Bani.lei(1_000), u.situatie(2026).venitBrut); assertEquals(listOf("TC 0001", "banca:1"), u.registru.operatiuni.single().let { listOf(it.document, it.sursa) }); assertTrue(u.verifica(azi).isEmpty())
        assertTrue(x.altaDecatInExtras(b, s).verifica(azi).isEmpty())
        // O plată nu e perechea unei încasări, iar numerarul nu trece prin bancă.
        assertTrue(e.plata(banca, "B 1", "Exemplu SRL", Bani.lei(1_000), Mod.banca, Categorie.servicii).first.verifica(azi).isEmpty()); assertTrue(e.venit(banca, "TC 0001", "Exemplu SRL", 1_000, m = Mod.numerar).first.verifica(azi).isEmpty())
    }
    /** Două rate egale, în aceeași zi sau în zile diferite, trecute din factură: rămân două și nu se mai întreabă nimic. */
    @Test fun rateEgale() {
        for (z in listOf(azi, azi.plus(1))) {
            var (e, _) = gol().venit(azi, "TC 0001", "Exemplu SRL", 100); val (x, i) = e.venit(z, "TC 0001", "Exemplu SRL", 100); e = x.altaPlata(i).suntDoua(i)
            assertTrue(e.copiiDeSters { false }.isEmpty()); assertTrue(e.dublate.isEmpty()); assertTrue(e.verifica(azi.plus(1)).isEmpty()); assertEquals(Bani.lei(200), Evidenta.dinJson(e.json()).situatie(2027).venitBrut)
        }
    }
    /** După o copie restaurată, o operațiune nouă nu primește numărul, deci nici documentul, uneia dispărute. */
    @Test fun numereDupaCopie() {
        val copie = gol().venit(azi, "F 1", "Unu", 10).first; val acum = copie.venit(azi, "F 2", "Doi", 20).first.venit(azi, "F 3", "Trei", 30).first.sterge(3)
        fun nou(e: Evidenta) = e.venit(azi, "F 9", "Nou", 5).second
        assertEquals(2, nou(copie)); assertEquals(4, nou(copie.inLocul(acum))); assertEquals(copie.registru.operatiuni, copie.inLocul(acum).registru.operatiuni)
        assertEquals(8, nou(copie.dupaDocumente(setOf(1, 7)))); assertEquals(2, nou(copie.dupaDocumente(setOf(1)))); assertEquals(copie, copie.dupaDocumente(emptySet())); assertEquals(4, nou(acum.dupaDocumente(setOf(3))))
    }
}
