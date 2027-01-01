package ro.evidentapfa.core

import kotlin.test.*

class DubluriTest {
    @Test fun dubluri() {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
        fun p(z: Zi, d: String, n: String, s: Long): Int { val (x, i) = e.plata(z, d, n, Bani(s), Mod.banca, Categorie.servicii); e = x; return i }
        val zi = Zi(2026, 12, 10); val alta = Zi(2027, 1, 1); val a = p(zi, "FF-431000", "Proiecte Exemplu SRL", 1_974)
        fun d(doc: String, n: String, s: Long, z: Zi, plata: Boolean = true, fara: Int? = null) = e.registru.dublura(plata, doc, n, Bani(s), z, fara)?.fel
        assertEquals(Dublura.Fel.identica, d("ff 431000", "Proiecte Exemplu SRL Ana Marin", 1_974, zi)); assertEquals(Dublura.Fel.altaZi, d("FF-431000", "Proiecte Exemplu SRL", 1_974, alta))
        assertEquals(Dublura.Fel.altaZi, d("FF-431000", "Alt Nume", 1_974, zi)); assertEquals(Dublura.Fel.altaSuma, d("FF-431000", "Proiecte Exemplu SRL", 5_000, zi))
        assertNull(d("FF-431000", "Alt Nume", 1_974, alta)); assertNull(d("FF-431001", "Proiecte Exemplu SRL", 1_974, zi)); assertNull(d("FF-431000", "Proiecte Exemplu SRL", 1_974, zi, plata = false)); assertNull(d("FF-431000", "Proiecte Exemplu SRL", 1_974, zi, fara = a)); assertNull(d("-", "Proiecte Exemplu SRL", 1_974, zi))
        assertEquals("Ai deja plata FF-431000, de 19,74 lei, din 10 decembrie 2026. Nu o mai adaug, ca să nu se socotească de două ori.", e.registru.dublura(true, "FF-431000", "Proiecte Exemplu SRL", Bani(1_974), zi)?.text)
        val b = p(zi, "FF 431000", "Proiecte Exemplu SRL", 1_974); val c = p(zi, "FF-431000", "Proiecte Exemplu SRL", 1_974); p(alta, "FF-431000", "Proiecte Exemplu SRL", 1_974)
        // Se șterg singure copiile; rămâne cea cu document, iar în luna închisă nu se umblă.
        fun copii(are: (Int) -> Boolean) = e.registru.copiiDeSters(are).map { it.id }
        assertEquals(listOf(b, c), copii { false }); assertEquals(listOf(a, c), copii { it == b }); assertEquals(listOf(b, c), copii { true })
        assertEquals("Am șters 2 copii din registru: FF 431000, Proiecte Exemplu SRL; FF-431000, Proiecte Exemplu SRL. A rămas câte una singură.", textCopii(e.registru.copiiDeSters { false }))
        e.registru.inchideLuna(2026, 12).let { assertEquals(0, it.copiiDeSters { false }.size); assertEquals(setOf(b, c), it.dublate) }
        // Două comisioane la fel, din extras, sunt chiar două.
        var x = e.registru; for (k in listOf("s1", "s2")) x = x.adauga(zi, "EX 12", "Comision", Bani(500), Mod.banca, FelOperatiune.Cheltuiala(Deducere.Integral), Categorie.altele, sursa = k).first; assertEquals(setOf(b, c), x.dublate); assertEquals(2, x.copiiDeSters { false }.size)
        assertEquals(setOf(b, c), e.registru.dublate); assertEquals(setOf(b), e.registru.storneaza(c, alta, "dublură").first.dublate)
    }

    /** Codul fiscal, art. 68 alin. (4) lit. b): cheltuiala e a anului în care a fost plătită, nu a celui de pe factură. D301 merge după data facturii. */
    @Test fun anulPlatii() {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
        e = e.incasare(Zi(2027, 1, 2), "AM 1", "Client", Bani(500_000), Mod.banca).first   // factură din decembrie, încasată în ianuarie
        e = e.plata(Zi(2027, 1, 1), "FF-431000", "Proiecte Exemplu SRL", Bani(10_000), Mod.banca, Categorie.servicii).first
        e = e.plata(Zi(2027, 1, 1), "IE-1", "Exemplu Limited", Bani(20_000), Mod.banca, Categorie.software, origine = Origine.ue, dataFactura = Zi(2026, 12, 10)).first
        assertEquals(Bani.zero, e.situatie(2026).venitNet); assertEquals(Bani(470_000), e.situatie(2027).venitNet)
        assertEquals(listOf("IE-1"), e.declaratiaTVA(2026, 12).randuri.map { it.document }); assertTrue(e.declaratiaTVA(2027, 1).randuri.isEmpty())
    }
}
