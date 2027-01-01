package ro.evidentapfa.core

import kotlin.test.*

/** Ce a găsit controlul de la sfârșit de an. Aceleași teste sunt în Swift, în ReparatiiTests. */
class ReparatiiTest {
    private val azi = Zi(2027, 1, 1)
    private fun gol(f: Forma = Forma.pfa, r: Regim = Regim.real) = Evidenta(nume = "Ana Marin PFA", profil = Profil(f, r))
    private fun Evidenta.cu(z: Zi, d: String, n: String, s: Long, c: Categorie = Categorie.servicii, sursa: String? = null) = plata(z, d, n, Bani(s), Mod.banca, c, sursa = sursa)
    private fun Evidenta.venit(s: Long, z: Zi = Zi(2026, 5, 5)) = incasare(z, "F1", "Client", Bani.lei(s), Mod.banca).first
    private fun Evidenta.copie() = Evidenta.dinJson(json())

    /** „Sunt două plăți” ține și după ce luna se redeschide, și după ce cele două ajung în aceeași zi. */
    @Test fun douaPlatiConfirmate() {
        var e = gol(); repeat(2) { e = e.cu(Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000).first }
        assertEquals(listOf(2), e.copiiDeSters { false }.map { it.id }); val p = e.verifica(azi)[0]; assertEquals(listOf("Șterge copia", "Sunt două plăți"), p.butoane.map { it.text }); e = e.repara(p.butoane[1].ce)
        assertTrue(e.dublate.isEmpty()); assertTrue(e.copiiDeSters { false }.isEmpty()); assertTrue(e.copiiDeSters { it == 2 }.isEmpty()); assertTrue(e.verifica(azi).isEmpty())
        // A treia e tot o copie și se șterge numai ea.
        assertEquals(listOf(3), e.cu(Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000).first.copiiDeSters { false }.map { it.id })
        var (r, b) = gol().cu(Zi(2026, 3, 5), "R 1", "Rate SRL", 1_000).first.cu(Zi(2026, 4, 5), "R 1", "Rate SRL", 1_000)
        assertEquals(listOf("repetata-1-2"), r.verifica(azi).map { it.cheie }); r = r.repara(Reparatie.Bine("repetata-1-2")).repara(Reparatie.Muta(b, Zi(2026, 3, 5))); assertTrue(r.copiiDeSters { false }.isEmpty())
    }
    /** La modificare nu se poate spune că nu se mai adaugă. Omul confirmă și rămân amândouă, oricare ar fi cea modificată. */
    @Test fun modificataLaFel() {
        val (x, a) = gol().cu(Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000); var e = x.cu(Zi(2026, 3, 5), "B 200", "Parcare SRL", 1_000).first
        val d = e.registru.dublura(true, "B 200", "Parcare SRL", Bani(1_000), Zi(2026, 3, 5), a)!!
        assertEquals("Ai deja plata B 200, de 10,00 lei, din 5 martie 2026. Dacă salvezi așa, rămân două la fel și se socotesc amândouă.", d.textLaModificare); assertEquals("Sunt două plăți", d.butonDoua)
        e = e.suntDoua(a); assertTrue(e.copiiDeSters { false }.isEmpty()); assertTrue(e.dublate.isEmpty())
    }
    /** Plata din extras și factura ei fotografiată apoi: se întreabă la adăugare, iar cea scăpată o găsește verificarea. */
    @Test fun plataDinExtras() {
        var (e, b) = gol().cu(Zi(2026, 12, 12), "Extras 12.2026", "PROIECTE EXEMPLU", 1_974, sursa = "banca:1")
        fun d(n: String, s: Long, z: Zi, v: Valuta? = null, are: Boolean = false) = e.registru.dinExtras(n, Bani(s), z, v) { are }?.operatiune?.id
        val nume = "Proiecte Exemplu SRL"; val zi = Zi(2026, 12, 12)
        assertEquals(b, d(nume, 1_974, zi)); assertEquals(b, d("Alt nume", 1_974, Zi(2026, 11, 11))); assertEquals(b, d(nume, 1_974, Zi(2026, 12, 17)))
        assertNull(d(nume, 1_974, Zi(2026, 11, 10))); assertNull(d(nume, 1_974, Zi(2026, 12, 18))); assertNull(d(nume, 1_975, zi)); assertNull(d(nume, 1_974, zi, are = true))
        // În valută, cursul băncii e altul: numele trebuie să fie același.
        val v = Valuta(Bani(380), "EUR", 51_000); assertEquals(b, d("Proiecte Exemplu Ltd", 1_938, zi, v)); assertNull(d("Alt nume", 1_938, zi, v))
        val x = e.registru.dinExtras("", Bani(1_974), azi.plus(-20)) { false }!!; assertEquals("E plata din extras?", x.titlu); assertEquals("Ai deja în registru o plată din extras: PROIECTE EXEMPLU, 19,74 lei, din 12 decembrie 2026, fără factură. Dacă e aceeași, pun factura la ea, ca să nu se socotească de două ori.", x.text)
        // Cu numele la fel e prima, chiar dacă alta e mai aproape.
        assertEquals(b, e.cu(Zi(2026, 12, 5), "Extras 12.2026", "ALTCINEVA", 1_974, sursa = "banca:2").first.registru.dinExtras(nume, Bani(1_974), Zi(2026, 12, 4)) { false }?.operatiune?.id)
        val p = e.puneFactura(b, "FF-431000", nume); val o = p.registru.operatiuni[0]
        assertEquals(listOf("FF-431000", nume, "banca:1"), listOf(o.document, o.explicatie, o.sursa)); assertEquals(zi, o.data); assertEquals(Categorie.servicii, o.categorie); assertFalse(o.cereFactura); assertEquals(Bani(1_974), p.situatie(2026).cheltuieliDeductibile)

        // Pusă a doua oară: rămâne cea cu factura, cu ziua și cheia din bancă.
        val (y, s) = e.cu(Zi(2026, 12, 10), "FF-431000", nume, 1_974); e = y; val l = e.verifica(azi, areDocument = { it == s }); assertEquals(listOf("extras-$b-$s"), l.map { it.cheie })
        assertEquals("Proiecte Exemplu SRL, FF-431000, 19,74 lei, din 10 decembrie 2026. Din extras: PROIECTE EXEMPLU, 19,74 lei, din 12 decembrie 2026. Dacă e aceeași plată, se socotește de două ori.", l[0].text); assertEquals(listOf("E aceeași, șterge-o pe cea din extras", "Sunt două plăți"), l[0].butoane.map { it.text })
        // Documentul pus doar la cea din extras nu se pierde.
        assertTrue(e.verifica(azi, areDocument = { it == b }).none { it.fel == Problema.Fel.dinExtras })
        var f = e.inchideLuna(2026, 12); assertNotNull(f.atentie(l[0].butoane[0].ce, azi)); f = f.repara(l[0].butoane[0].ce); val u = f.registru.operatiuni
        assertEquals(listOf(s), u.map { it.id }); assertEquals(zi, u[0].data); assertEquals("banca:1", u[0].sursa); assertEquals("FF-431000", u[0].document); assertEquals(Bani(1_974), f.situatie(2026).cheltuieliDeductibile); assertTrue(f.verifica(azi).isEmpty())
        assertEquals(listOf("document-$b"), e.repara(l[0].butoane[1].ce).verifica(azi, areDocument = { it == s }).map { it.cheie })
    }
    /** „E bine așa” la „Lipsește factura” ține peste tot. Plățile vechi fără factură rămân în listă până le rezolvă omul. */
    @Test fun faraFactura() {
        var e = gol(); listOf(Zi(2025, 11, 3), Zi(2026, 12, 3)).forEachIndexed { n, z -> e = e.cu(z, "Extras 11.2025", "Exemplu $n", 1_000L + n, sursa = "banca:$n").first }
        fun lipsa() = e.registru.operatiuni.filter { o -> e.lipsesteFactura(o) { false } }.map { it.id }
        fun x() = FacturiSiPlati(e.registru, emptyList(), emptyList(), azi, { e.eVerificat("document-$it") }) { false }
        fun lista() = x().platiFara.map { it.id }.sorted()
        assertEquals(listOf(1, 2), lipsa()); assertEquals(listOf(1, 2), lista()); e = e.repara(Reparatie.Bine("document-1")); assertEquals(listOf(2), lipsa()); assertEquals(listOf(2), lista())
        e = e.repara(Reparatie.Bine("document-2")); assertTrue(x().totulSePotriveste)
    }
    /** Trecerea la sistem real din 2027 nu atinge anul 2026, care se declară abia în mai. */
    @Test fun impozitareaPeAni() {
        var e = gol(Forma.pfa, Regim.norma).copy(norme = mapOf(2026 to Bani.lei(52_000))).venit(100_000); assertEquals(Bani.lei(22_550), e.taxe(2026)?.total)
        val n = Regim.norma; val r = Regim.real; fun Evidenta.ani(vararg a: Int) = a.map { regim(it) }
        e = e.cuRegimul(r, 2027); assertEquals(Bani.lei(22_550), e.taxe(2026)?.total); assertEquals(listOf(n, n, r, r), e.ani(2025, 2026, 2027, 2028)); assertEquals(r, e.profil.regim)
        assertEquals(1, e.randuriEvidentaFiscala(2026).size); assertTrue(e.termene(2026).none { it.fel == Termen.Fel.inventar }); assertTrue(e.termene(2027).any { it.fel == Termen.Fel.inventar })
        assertEquals(2027 to n, e.trecere); e.copie().let { assertEquals(Bani.lei(22_550), it.taxe(2026)?.total); assertEquals(r, it.regim(2027)); assertEquals(e, it) }
        // Se mută doar anul trecerii, înainte sau înapoi.
        val m = e.cuRegimul(r, 2026); assertEquals(listOf(n, r), m.ani(2025, 2026)); assertEquals(listOf(n, n, n, r), m.cuRegimul(r, 2028).ani(2025, 2026, 2027, 2028))
        // Răzgândit, sau ales greșit de la început.
        e.cuRegimul(n, 2027).let { assertNull(it.trecere); assertEquals(n, it.regim(2028)) }; e.cuRegimul(r, null).let { assertNull(it.trecere); assertEquals(r, it.regim(2026)) }
        assertEquals(listOf(n, r, r, n), e.cuRegimul(n, 2029).ani(2026, 2027, 2028, 2029))
        // O evidență veche nu are istoricul și se citește ca înainte.
        assertFalse("regimPana" in gol().json()); assertEquals(r, gol().copie().regim(2020))
    }
    /** Inventarul pe anul încheiat se face în ianuarie, deci rămâne până la Declarația unică. */
    @Test fun inventarulDupaAnulNou() {
        var e = gol(); fun chei(z: Zi) = e.termeneDeAratat(z).map { it.cheie }.filter { it.startsWith("inventar") }
        val doua = listOf("inventar-2026-12-31", "inventar-2027-12-31")
        assertEquals(doua.drop(1), chei(azi), "fără nimic în 2026 nu e nimic de inventariat"); e = e.venit(100)
        assertEquals(doua, chei(azi)); assertEquals(doua, chei(Zi(2027, 5, 25))); assertEquals(doua.drop(1), chei(Zi(2027, 5, 26)))
        e = e.bifeaza(e.termeneDeAratat(azi)[0], true); assertEquals(doua.drop(1), chei(azi))
    }
    @Test fun anulDeDeclarat() {
        assertEquals(2027, gol().anDeDeclarat(azi)); val e = gol().venit(100)
        assertEquals(listOf(2026, 2026, 2027, 2026), listOf(azi, Zi(2027, 5, 25), Zi(2027, 5, 26), Zi(2026, 12, 31)).map { e.anDeDeclarat(it) })
        assertEquals(2027, e.bifeaza(Termen(Termen.Fel.d212, Zi(2027, 5, 25)), true).anDeDeclarat(azi))
    }
    @Test fun ceRamaneLaIF() {
        val e = gol(Forma.`if`).cuCota(50).venit(200_000); assertEquals(Bani.lei(40_870), e.taxe(2026)?.total); assertEquals(Bani.lei(59_130), e.ramas(2026))
        val p = gol().venit(120_000); assertEquals(p.situatie(2026).venitNet - p.taxe(2026)!!.total, p.ramas(2026))
    }
    @Test fun stareaD301() {
        val (e, id) = gol().plata(Zi(2026, 12, 19), "SW-1", "Exemplu Ltd", Bani.lei(100), Mod.banca, Categorie.software, origine = Origine.ue); val o = e.registru.operatiuni[0]
        assertEquals<StareD301?>(StareD301.Pana(Zi(2027, 1, 25)), e.stareD301(o, azi)); assertEquals<StareD301?>(StareD301.Trecut, e.stareD301(o, Zi(2027, 1, 26))); assertNull(e.stareD301(o, Zi(2027, 12, 1)))
        assertEquals<StareD301?>(StareD301.Depusa, e.bifeaza(Termen(Termen.Fel.d301, Zi(2027, 1, 25)), true).stareD301(o, Zi(2027, 12, 1))); assertNull(e.storneaza(id, azi, "x").stareD301(o, azi))
    }
    /** Luna de acum nu se închide, iar una închisă se deschide din nou. */
    @Test fun lunaSeDeschideDinNou() {
        var e = gol().cu(Zi(2026, 12, 5), "B 1", "Exemplu", 100).first; assertTrue(e.sePoateInchide(2026, 12, azi)); assertFalse(e.sePoateInchide(2027, 1, azi)); assertFalse(e.sePoateInchide(2027, 2, azi))
        e = e.inchideLuna(2027, 1); assertFalse(e.sePoateInchide(2026, 12, azi)); assertFailsWith<EroareRegistru> { e.venit(1, azi) }
        assertEquals("Luna ianuarie 2027 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini.", e.atentieDeschidere(2027, 1, azi))
        e = e.redeschideLuna(2027, 1).venit(1, azi); assertTrue(e.registru.esteInchisa(2026, 12))
        assertTrue("Dacă ai depus deja declarația pe 2025" in e.atentieDeschidere(2025, 12, azi)!!)
    }
}
