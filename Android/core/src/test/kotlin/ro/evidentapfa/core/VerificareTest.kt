package ro.evidentapfa.core

import kotlin.test.*

class VerificareTest {
    private var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real)); private val azi = Zi(2027, 1, 1)
    private fun p(z: Zi, d: String, n: String, s: Long, o: Origine = Origine.romania, c: Categorie = Categorie.servicii): Int { val (x, i) = e.plata(z, d, n, Bani(s), Mod.banca, c, origine = o); e = x; return i }
    private fun bon(vararg l: String) = BonCitit.dinLinii(l.toList())

    @Test fun ziuaPlatiiDinDocument() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974)
        val c = bon("FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Furnizor Client", "Proiecte Exemplu SRL Ana Marin", "CUI RO1590082 CNP 1900101000000", "Total 19,74 RON")
        assertTrue(c.peCNP); assertFalse(bon("Proiecte Exemplu SRL", "CUI RO1590082", "Client Ana Marin PFA", "CUI RO14399840 CNP 1900101000000").peCNP); assertFalse(bon("Proiecte Exemplu SRL", "CUI RO1590082", "CNP:").peCNP)
        val l = e.verifica(azi, mapOf(a to c)); assertEquals(listOf(Problema.Fel.ziuaPlatii, Problema.Fel.peCNP), l.map { it.fel })
        assertEquals("Proiecte Exemplu SRL, FF-431000, 19,74 lei, din 10 decembrie 2026. Pe document scrie că ai plătit pe 1 ianuarie 2027. Se scade în 2027, nu în 2026.", l[0].text); assertEquals(listOf("Mut-o pe 1 ianuarie 2027", "E bine așa"), l[0].butoane.map { it.text })
        assertNull(e.atentie(l[0].butoane[0].ce, azi)); e = e.repara(l[0].butoane[0].ce).repara(l[1].butoane[1].ce)
        assertEquals(azi, e.registru.operatiuni[0].data); assertEquals(Bani.zero, e.situatie(2026).venitNet); assertEquals(Bani(-1_974), e.situatie(2027).venitNet); assertTrue(e.verifica(azi, mapOf(a to c)).isEmpty())
    }
    @Test fun lunaInchisaSiDeclaratia() {
        val a = p(Zi(2025, 12, 20), "A 100", "Exemplu Echipamente SRL", 600_000, c = Categorie.echipament); val b = p(Zi(2025, 11, 3), "B 200", "Exemplu Hartie SRL", 5_000); val b2 = p(Zi(2026, 2, 3), "B-200", "Exemplu Hartie SRL", 5_000)
        e = e.inchideLuna(2026, 6); val d = Zi(2026, 1, 5)
        assertEquals(listOf("repetata-$b-$b2", "d212-2025"), e.verifica(azi).map { it.cheie })
        assertEquals("Luna decembrie 2025 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini. Dacă ai depus deja declarația pe 2025, depui una rectificativă, fiindcă sumele se schimbă.", e.atentie(Reparatie.Muta(a, d), azi))
        e = e.repara(Reparatie.Muta(a, d)); assertEquals(d, e.mijloaceFixe[0].pusInFunctiune); assertTrue(e.registru.esteInchisa(2025, 11)); assertFalse(e.registru.esteInchisa(2025, 12))
        val l = e.verifica(azi); e = e.repara(l[0].butoane[0].ce); assertNull(e.registru.cu(b)); e = e.repara(l[1].butoane[0].ce); assertTrue(e.verifica(azi).isEmpty())
        // Un fișier vechi, fără bifele de verificare, se citește; cel nou le ține minte.
        assertTrue(Evidenta.dinJson(e.marcheazaVerificat("x").json()).eVerificat("x"))
    }
    /** „Sunt două plăți” rămâne valabil și după ce luna se deschide din nou: a doua nu se șterge singură. */
    @Test fun douaPlatiLaFel() {
        val a = p(Zi(2026, 10, 5), "D 400", "Exemplu Chirii SRL", 90_000); val b = p(Zi(2026, 10, 5), "D 400", "Exemplu Chirii SRL", 90_000); e = e.inchideLuna(2026, 10)
        val l = e.verifica(azi); assertEquals(listOf("copie-$b"), l.map { it.cheie }); assertEquals("Sunt două plăți", l[0].butoane[1].text); val spus = e.repara(l[0].butoane[1].ce)
        assertTrue(spus.verifica(azi).isEmpty()); assertTrue(spus.redeschideLuna(2026, 10).copiiDeSters { false }.isEmpty()); assertTrue(spus.redeschideLuna(2026, 10).copiiDeSters { it == b }.isEmpty())
        assertEquals(listOf(b), e.redeschideLuna(2026, 10).copiiDeSters { false }.map { it.id }); assertEquals(listOf(a), e.redeschideLuna(2026, 10).copiiDeSters { it == b }.map { it.id }); assertTrue(e.copiiDeSters { false }.isEmpty())
    }
    @Test fun deVerificat() {
        val a = p(Zi(2026, 12, 22), "C 300", "Exemplu Papetarie SRL", 12_100); val s = p(Zi(2026, 12, 21), "IE-1", "Exemplu Limited", 20_000, Origine.ue, Categorie.software); val n = p(Zi(2026, 10, 22), "C 301", "Exemplu Papetarie SRL", 12_100)
        val c = bon("FACTURA nr. C 300", "Exemplu Papetarie SRL", "Data 22.12.2026", "Total de plată 121,50 lei")
        assertEquals(listOf("suma-$a-12100-12150", "nesigura-$a-2026-12-22", "nesigura-$s-2026-12-21"), e.verifica(azi, mapOf(a to c, s to bon("Invoice IE-1", "Date of issue December 21, 2026", "Total €40.00"), n to bon("FACTURA", "Data 22.10.2026", "TOTAL 121,00 lei"))).map { it.cheie })
        // Mutarea unei facturi din străinătate ține data facturii pentru D301.
        e = e.repara(Reparatie.Muta(s, azi)); assertEquals(Zi(2026, 12, 21), e.registru.cu(s)!!.dataFactura); assertEquals(1, e.declaratiaTVA(2026, 12).randuri.size)
        assertEquals("Mut-o pe 1 ianuarie 2027", e.registru.dublura(true, "C 300", "Exemplu Papetarie SRL", Bani(12_100), azi)?.butonMuta(azi))
    }
}
