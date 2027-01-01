package ro.evidentapfa.core

/** Cât mai e până la un prag de contribuții. parte: 0..1, pentru bară; procentul se taie, ca 100% să apară doar când pragul e atins. */
data class PragTaxe(val titlu: String, val parte: Double, val detaliu: String) { val procent get() = "${(parte * 100 + 1e-9).toInt()}%" }

/** Pragurile CAS și CASS ale anului, față de câștigul de până acum. Gol dacă nu avem regulile sau norma. */
fun Evidenta.praguriTaxe(an: Int): List<PragTaxe> {
    val r = ReguliFiscale.pentru(an) ?: return emptyList(); val real = profil.regim == Regim.real
    val baza = maxOf(Bani.zero, if (real) venitNetPropriu(an) else norme[an] ?: return emptyList())
    // Fără câștig aici nu se datorează nimic aici, ca în calculul taxelor.
    val total = if (baza > Bani.zero) baza + persoana.alteVenituriIndependente else baza
    fun prag(titlu: String, n: Long, detaliu: String) = PragTaxe(titlu, (total.valoare.toDouble() / r.salarii(n).valoare).coerceIn(0.0, 1.0), detaliu)
    val cat = if (real) "Ai câștigat net ${total.lei} lei" else "Norma ta e ${total.lei} lei"
    fun cas(n: Long) = r.salarii(n).procent(25).lei
    val pensie = when {
        persoana.pensionar || persoana.sistemPropriuDePensii -> null
        total < r.salarii(12) -> prag("Pensie, CAS", 12, "Nu plătești acum. $cat. De la ${r.salarii(12).lei} lei plătești ${cas(12)} lei pe an.")
        total < r.salarii(24) -> prag("Pensie, CAS", 24, "Plătești ${cas(12)} lei pe an. $cat. De la ${r.salarii(24).lei} lei plătești ${cas(24)} lei.")
        else -> prag("Pensie, CAS", 24, "Plătești ${cas(24)} lei pe an. Nu mai crește, oricât câștigi.")
    }
    // Cine are salariu, pensie sau e elev plătește doar cei 10%, fără completarea până la minim (CF art. 174 alin. (7)).
    val scutit = when { salarii(an) >= r.salarii(6) -> "fiindcă ai avut și salariu"; persoana.pensionar -> "fiindcă ești pensionar"; persoana.elevSauStudent -> "fiindcă ești elev sau student"; persoana.cassPasivLaMinim -> "fiindcă o plătești deja la alte venituri"; else -> null }
    val minim = r.salarii(6).procent(10).lei; val zece = "Plătești 10% din ${if (real) "câștig" else "normă"}: ${total.procent(10).rotunjitLaLeu.lei} lei."
    val sanatate = when {
        total < r.salarii(6) && scutit == null -> prag("Sănătate, CASS", 6, if (total > Bani.zero) "Plătești minimul, $minim lei pe an. $cat. Crește abia după ${r.salarii(6).lei} lei." else "Nu plătești cât nu ai câștig. De la primul leu plătești cel puțin $minim lei pe an.")
        total < r.salarii(r.plafonCASS) -> prag("Sănătate, CASS", r.plafonCASS, zece + if (total < r.salarii(6)) " Nu trebuie să completezi până la minimul de $minim lei, $scutit." else " Nu mai crește după ${r.salarii(r.plafonCASS).lei} lei.")
        else -> prag("Sănătate, CASS", r.plafonCASS, "Plătești ${r.salarii(r.plafonCASS).procent(10).lei} lei pe an. Nu mai crește, oricât câștigi.")
    }
    return listOfNotNull(pensie, sanatate)
}
/** Plafonul de TVA se socotește pe an calendaristic (CF art. 310 alin. 2), deci pornește de la zero la 1 ianuarie. Nu are limită sus, ca depășirea să se vadă. */
fun Evidenta.pragTVA(an: Int): PragTaxe { val b = situatie(an).venitBrut
    return PragTaxe("Prag TVA", maxOf(0.0, b.valoare.toDouble() / Praguri.tva.valoare), if (b < Praguri.tva) "Nu plătești TVA. Ai încasat ${b.lei} lei în $an. Treci la TVA când facturile dintr-un an ajung la ${Praguri.tva.lei} lei." else "Ai încasat ${b.lei} lei în $an, peste ${Praguri.tva.lei} lei. Trebuie să te înregistrezi în scopuri de TVA.") }
/** Anii care se pot alege: cel de acum, cel dinainte și cei din registru, cel mult ultimii trei. */
fun Evidenta.ani(azi: Zi) = (registru.operatiuni.map { it.data.an }.filter { it < azi.an } + (azi.an - 1) + azi.an).distinct().sorted().takeLast(3)
/** Tot ce a încasat activitatea, din toți anii din registru. */
val Evidenta.incasatTotal get() = registru.operatiuni.filter { it.fel == FelOperatiune.Venit }.totalDe { it.suma }
/** Rândul de sub suma anului, pe Acasă. */
fun Evidenta.textIncasari(an: Int): String { val t = incasatTotal; return if (t == situatie(an).venitBrut) "Taxele sunt o estimare." else "Toți anii la un loc: ${t.text} lei încasați. Taxele sunt o estimare." }
