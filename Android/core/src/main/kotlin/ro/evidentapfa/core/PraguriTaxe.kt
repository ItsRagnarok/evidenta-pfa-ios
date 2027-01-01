package ro.evidentapfa.core

/** Cât mai e până la un prag de contribuții. parte: 0..1, pentru bară; procentul se taie, ca 100% să apară doar când pragul e atins. */
data class PragTaxe(val titlu: String, val parte: Double, val detaliu: String) { val procent get() = "${(parte * 100 + 1e-9).toInt()}%" }

/** Pragurile CAS și CASS ale anului, față de câștigul de până acum. Gol dacă nu avem regulile sau norma. */
fun Evidenta.praguriTaxe(an: Int): List<PragTaxe> {
    val r = ReguliFiscale.pentru(an) ?: return emptyList(); val real = profil.regim == Regim.real
    val baza = maxOf(Bani.zero, if (real) venitNetPropriu(an) else norme[an] ?: return emptyList())
    // Fără câștig aici nu se datorează nimic aici, ca în calculul taxelor.
    val total = if (baza > Bani.zero) baza + persoana.alteVenituriIndependente else baza
    fun prag(titlu: String, n: Long, apoi: String) = PragTaxe(titlu, (total.valoare.toDouble() / r.salarii(n).valoare).coerceIn(0.0, 1.0), "${total.lei} din ${r.salarii(n).lei} lei ${if (real) "câștig net" else "normă"}. $apoi")
    fun cas(n: Long) = r.salarii(n).procent(25).lei
    val pensie = when {
        persoana.pensionar || persoana.sistemPropriuDePensii -> null
        total < r.salarii(12) -> prag("Prag CAS", 12, "De acolo plătești pensie, ${cas(12)} lei pe an.")
        total < r.salarii(24) -> prag("Al doilea prag CAS", 24, "De acolo pensia crește la ${cas(24)} lei pe an.")
        else -> prag("Al doilea prag CAS", 24, "L-ai atins. Pensia nu mai crește.")
    }
    val scutit = salarii(an) >= r.salarii(6) || persoana.pensionar || persoana.cassPasivLaMinim || persoana.elevSauStudent
    val sanatate = when {
        total < r.salarii(6) -> prag("Prag CASS minimă", 6, "CASS o plătești de la primul leu. " + if (scutit) "Sub prag nu ai de completat." else "Sub prag completezi până la ${r.salarii(6).procent(10).lei} lei.")
        total < r.salarii(r.plafonCASS) -> prag("Plafon CASS", r.plafonCASS, "Peste el, CASS nu mai crește.")
        else -> prag("Plafon CASS", r.plafonCASS, "L-ai atins. CASS nu mai crește.")
    }
    return listOfNotNull(pensie, sanatate)
}
/** Plafonul de TVA se socotește pe an calendaristic (CF art. 310 alin. 2), deci pornește de la zero la 1 ianuarie. Nu are limită sus, ca depășirea să se vadă. */
fun Evidenta.pragTVA(an: Int): PragTaxe { val b = situatie(an).venitBrut
    return PragTaxe("Prag TVA", maxOf(0.0, b.valoare.toDouble() / Praguri.tva.valoare), "${b.lei} din ${Praguri.tva.lei} lei încasați în $an. Legea numără facturile emise de la 1 ianuarie. Peste prag treci la TVA.") }
/** Anii care se pot alege: cel de acum, cel dinainte și cei din registru, cel mult ultimii trei. */
fun Evidenta.ani(azi: Zi) = (registru.operatiuni.map { it.data.an }.filter { it < azi.an } + (azi.an - 1) + azi.an).distinct().sorted().takeLast(3)
/** Tot ce a încasat activitatea, din toți anii din registru. */
val Evidenta.incasatTotal get() = registru.operatiuni.filter { it.fel == FelOperatiune.Venit }.totalDe { it.suma }
/** Rândul de sub suma anului, pe Acasă. */
fun Evidenta.textIncasari(an: Int): String { val t = incasatTotal; return if (t == situatie(an).venitBrut) "Taxele sunt o estimare." else "Toți anii la un loc: ${t.text} lei încasați. Taxele sunt o estimare." }
