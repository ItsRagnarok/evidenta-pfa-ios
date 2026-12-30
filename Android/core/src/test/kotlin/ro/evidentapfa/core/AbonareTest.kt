package ro.evidentapfa.core

import kotlin.test.*

/** Aceleași cazuri sunt verificate și în Swift, în AbonareTests. */
class AbonareTest {
    private fun s(stare: String?, pana: Long, abonament: Boolean = false) = StareAbonament.din(stare, pana, abonament, 100).name
    @Test fun starea() {
        assertEquals(listOf("nou", "proba", "activ", "gratuit", "picata", "incheiat"), listOf(s("nou", 0), s("proba", 200), s("activ", 200), s("gratuit", 200), s("picata", 0), s("incheiat", 50)))
        assertEquals(listOf("deVerificat", "deVerificat", "incheiat"), listOf(s("proba", 100), s("activ", 50), s("gratuit", 50)), "a trecut timpul, fără internet")
        assertEquals(listOf("activ", "gratuit", "incheiat", "gratuit"), listOf(s(null, 200, true), s(null, 200), s(null, 50), s("altceva", 200)), "server mai vechi")
        assertEquals(listOf("proba", "gratuit", "activ"), StareAbonament.entries.filter { it.areAcces }.map { it.name })
    }
    @Test fun textele() {
        val azi = Zi(2026, 12, 30)
        assertEquals(listOf("azi, la 9:05", "mâine, la 14:20", "pe 2 ianuarie, la 0:00"), listOf(Abonare.candva(azi, 9, 5, azi), Abonare.candva(Zi(2026, 12, 31), 14, 20, azi), Abonare.candva(Zi(2027, 1, 2), 0, 0, azi)))
        assertEquals("Gratuit încă 23 ore" to "Mâine, la 14:20 se plătesc 249,99 lei. Vezi sau oprește.", Abonare.anunt(StareAbonament.proba, true, false, "încă 23 ore", "mâine, la 14:20"))
        assertEquals("Ai oprit abonamentul. Nu se ia niciun ban.", Abonare.anunt(StareAbonament.proba, false, true, "", "")!!.second); assertNull(Abonare.anunt(StareAbonament.activ, true, false, "", ""))
        assertEquals("Plata de 29,99 lei nu a trecut. Se redeschide imediat ce plătești.", Abonare.motiv(StareAbonament.picata, false))
    }
}
