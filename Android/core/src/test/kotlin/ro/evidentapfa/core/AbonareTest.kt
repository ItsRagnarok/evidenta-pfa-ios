package ro.evidentapfa.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** Stările și orele sunt verificate și în Swift, în AbonareTests. Prețurile sunt doar aici: pe iPhone vin din App Store. */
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
    /** Răspunsul adevărat al serverului la o plată Apple picată, cu zile gratuite de la noi. Îl verifică și Server/test și AbonareTests. */
    @Test fun raspunsulServerului() {
        val j = Json.parseToJsonElement(javaClass.getResource("/raspuns-apple-gratuit.json")!!.readText()).jsonObject; fun t(n: String) = j[n]!!.jsonPrimitive.content
        assertTrue(AppStore.tine(t("sursa"), t("stare"))); assertEquals(StareAbonament.gratuit, StareAbonament.din(t("stare"), t("accesPana").toLong(), t("abonament") == "true", 1_798_100_000)); assertEquals("false", t("seOpreste"))
    }
    /** Abonamentul de pe iPhone: fără prețul nostru, fără plata cu cardul cât ține. */
    @Test fun dinAppStore() {
        assertEquals(listOf(true, true, true, false, true, false, false, false), listOf("apple" to "activ", "apple" to "proba", "apple" to "picata", "apple" to "incheiat", "apple" to "gratuit", "apple" to "nou", "stripe" to "activ", null to "activ").map { (s, x) -> AppStore.tine(s, x) })
        assertEquals("Mâine, la 14:20 începe plata prin App Store. Vezi cum îl oprești.", Abonare.anunt(StareAbonament.proba, true, false, "", "mâine, la 14:20", true)!!.second); assertEquals("Ai oprit abonamentul. Nu se ia niciun ban.", Abonare.anunt(StareAbonament.proba, true, true, "", "", true)!!.second)
        assertEquals("Plata din App Store nu a trecut. Contul se redeschide singur când trece.", Abonare.motiv(StareAbonament.picata, true, true)); assertEquals(Abonare.motiv(StareAbonament.incheiat, true), Abonare.motiv(StareAbonament.incheiat, true, true))
        assertEquals(listOf("Abonament din App Store, activ", "Abonament din App Store, oprit", "Zile gratuite din App Store", "Abonament oprit"), listOf(AppStore.titlu(false, false), AppStore.titlu(false, true), AppStore.titlu(true, false), AppStore.titlu(true, true)))
        assertEquals(listOf("Îl oprești de pe iPhone, din Abonamente", "Îl repornești de pe iPhone, din Abonamente"), listOf(AppStore.cum(false), AppStore.cum(true)))
        assertEquals(listOf(50L, 900L, 900L), listOf(AppStore.pana(true, 50, 900), AppStore.pana(true, 0, 900), AppStore.pana(false, 50, 900)), "data plății, nu cât ține accesul")
        val texte = listOf(true, false).flatMap { a -> listOf(true, false).flatMap { b -> listOf(true, false).map { c -> AppStore.urmeaza(a, b, c) } } } + AppStore.BANI + AppStore.STERGERE + AppStore.PICATA; assertTrue(texte.none { "lei" in it || "Stripe" in it })
    }
}
