package ro.evidentapfa.core

/** Încasare adusă din extras, căreia nu i s-a găsit factura. Banii care nu sunt venit nu au nevoie de una. */
val Operatiune.cereFacturaEmisa get() = fel == FelOperatiune.Venit && storneaza == null && sursa?.startsWith("banca:") == true && document.startsWith("Extras ")

/** Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură.
 *  Încasările fără factură se văd 12 luni. Plățile fără factură rămân până le rezolvă omul, ca numărul de pe Acasă să fie al listei. */
class FacturiSiPlati(registru: Registru, facturi: List<FacturaDeIncasat>, primite: List<FacturaPrimita>, azi: Zi, bineAsa: (Int) -> Boolean = { false }, cuDocument: (Int) -> Boolean) {
    private val miscari = registru.operatiuni.filter { it.storneaza == null && !registru.esteStornata(it.id) }.sortedWith(compareByDescending<Operatiune> { it.data.numar }.thenByDescending { it.id })
    /** Cele mai întârziate sunt primele. Cele plătite deja, dar nemarcate în Oblio, nu mai sunt de primit. */
    val dePrimit = facturi.filter { it.deLuat > Bani.zero }.sortedWith(compareByDescending<FacturaDeIncasat> { it.intarziere(azi) }.thenBy { it.scadenta?.numar ?: Int.MAX_VALUE }.thenBy { it.id })
    val dePlatit = primite.filter { it.stare == "noua" && it.seCheltuie && it.plata > Bani.zero && it.inRegistru(registru) == null }.sortedWith(compareBy({ it.scadenta ?: it.emisa }, { it.id }))
    /** Facturile de la furnizori care par plătite deja: în registru e o plată cu aceeași sumă, fără factură. */
    val parPlatite = dePlatit.filter { it.platiPotrivite(registru, cuDocument).isNotEmpty() }.map { it.id }.toSet()
    val incasariFara = miscari.filter { it.cereFacturaEmisa && azi.numar - it.data.numar <= 366 }
    val platiFara = miscari.filter { it.cereFactura && !bineAsa(it.id) && !cuDocument(it.id) }
    val totalDePrimit = FacturaDeIncasat.totalLei(dePrimit)
    /** Doar în lei, fără cele care par plătite deja. */
    val totalDePlatit = dePlatit.filter { it.moneda == "RON" && it.id !in parPlatite }.totalDe { it.plata }
    val totalIncasariFara = incasariFara.totalDe { it.suma }
    val totalPlatiFara = platiFara.totalDe { it.suma }
    val totulSePotriveste = dePrimit.isEmpty() && dePlatit.isEmpty() && incasariFara.isEmpty() && platiFara.isEmpty()
}
