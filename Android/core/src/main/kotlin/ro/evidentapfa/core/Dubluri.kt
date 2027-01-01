package ro.evidentapfa.core

/** O operațiune din registru care seamănă cu cea care se adaugă acum. */
data class Dublura(val operatiune: Operatiune, val fel: Fel) {
    enum class Fel {
        /** Aceeași factură, sumă și zi: nu se mai adaugă. */ identica,
        /** Aceeași factură și sumă, în altă zi: poate fi a doua rată, deci hotărăște omul. */ altaZi,
        /** Același număr și nume, altă sumă: o altă tranșă, doar de știut. */ altaSuma
    }
    val titlu get() = if (fel == Fel.identica) "O ai deja în registru" else "E aceeași factură?"
    val text: String get() { val z = operatiune.data
        return "Ai deja ${if (operatiune.fel.esteIncasare) "încasarea" else "plata"} ${operatiune.document}, de ${operatiune.suma.text} lei, din ${z.zi} ${Zi.luni[z.luna - 1]} ${z.an}." + if (fel == Fel.identica) " Nu o mai adaug, ca să nu se socotească de două ori." else "" }
    /** Plata există, dar cu altă zi: de obicei a fost pusă cu data facturii. */
    fun butonMuta(z: Zi) = "Mut-o pe ${z.zi} ${Zi.luni[z.luna - 1]} ${z.an}"
    val butonAlta get() = if (operatiune.fel.esteIncasare) "E altă încasare" else "E altă plată"
}

/** Litere și cifre, fără spații și semne: „FF-431893” și „ff 431893” sunt același număr. */
private fun cheie(s: String) = simplu(s).filter { it.isLetterOrDigit() }
private fun acelasiNume(a: String, b: String) = a == b || minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))
/** Fără stornări și fără cele stornate. */
internal val Registru.vii: List<Operatiune> get() { val s = operatiuni.mapNotNull { it.storneaza }.toSet(); return operatiuni.filter { it.storneaza == null && it.id !in s } }

/** Cea mai apropiată operațiune cu același număr; [fara] e cea care se modifică acum. */
fun Registru.dublura(plata: Boolean, document: String, nume: String, suma: Bani, data: Zi, fara: Int? = null): Dublura? {
    val d = cheie(document); val n = cheie(nume); if (d.none { it.isDigit() }) return null
    var gasit: Dublura? = null
    for (o in vii) if (o.id != fara && o.fel.esteIncasare != plata && cheie(o.document) == d) {
        val numele = acelasiNume(cheie(o.explicatie), n)
        if (o.suma == suma && o.data == data && numele) return Dublura(o, Dublura.Fel.identica)
        if (o.suma == suma && (numele || o.data == data)) gasit = Dublura(o, Dublura.Fel.altaZi)
        else if (numele && gasit?.fel != Dublura.Fel.altaZi) gasit = Dublura(o, Dublura.Fel.altaSuma)
    }
    return gasit
}
/** Grupurile cu același număr, nume, sumă și zi, în ordinea în care au fost puse. Cele aduse din bancă sau din Oblio au regula lor și pot semăna cu adevărat, deci nu se socotesc copii. */
private val Registru.repetate get() = vii.filter { o -> cheie(o.document).any { it.isDigit() } }.groupBy { listOf<Any>(it.fel.esteIncasare, cheie(it.document), cheie(it.explicatie), it.suma, it.data) }.values.filter { x -> x.size > 1 && x.any { it.sursa == null } }
/** Copiile care rămân de văzut de om, de exemplu dintr-o lună închisă. Prima nu e printre ele. */
val Registru.dublate: Set<Int> get() = repetate.flatMap { x -> x.filter { it.sursa == null }.drop(if (x.any { it.sursa != null }) 0 else 1).map { it.id } }.toSet()
/** Aceeași factură și sumă, în două zile: poate fi plătită în rate sau pusă a doua oară cu altă zi. Dacă amândouă vin din bancă, sunt chiar două. */
internal val Registru.perechiInZileDiferite: List<Pair<Operatiune, Operatiune>> get() = vii.filter { o -> cheie(o.document).any { it.isDigit() } }.groupBy { Triple(it.fel.esteIncasare, cheie(it.document), it.suma) }.values.flatMap { x ->
    val l = x.sortedWith(compareBy({ it.data }, { it.id }))
    l.indices.drop(1).mapNotNull { i -> l.take(i).lastOrNull { acelasiNume(cheie(it.explicatie), cheie(l[i].explicatie)) }?.takeIf { a -> a.data != l[i].data && (a.sursa == null || l[i].sursa == null) }?.let { it to l[i] } }
}.sortedBy { it.second.id }
/** Copiile care se șterg singure. Rămâne cea venită din bancă, altfel prima care are document, altfel prima. Nu se pierde niciun document și nu se umblă în lunile închise. */
fun Registru.copiiDeSters(areDocument: (Int) -> Boolean): List<Operatiune> = repetate.copiiDeSters(this, areDocument)
/** La fel, dar fără cele despre care omul a spus că nu sunt copii: altfel s-ar șterge singure când luna lor se deschide din nou. */
fun Evidenta.copiiDeSters(areDocument: (Int) -> Boolean): List<Operatiune> = registru.repetate.filter { x -> x.none { eVerificat("copie-${it.id}") } }.copiiDeSters(registru, areDocument)
private fun List<List<Operatiune>>.copiiDeSters(r: Registru, areDocument: (Int) -> Boolean) = flatMap { x ->
    val ramane = x.firstOrNull { it.sursa != null } ?: x.firstOrNull { areDocument(it.id) } ?: x[0]
    if (!areDocument(ramane.id) && x.any { areDocument(it.id) }) emptyList() else x.filter { it.id != ramane.id && it.sursa == null && r.sePoateSterge(it.id) }
}
/** Ce a făcut aplicația singură, pe scurt. */
fun textCopii(l: List<Operatiune>): String { val v = l.map { "${it.document}, ${it.explicatie}" }.distinct(); val n = l.size
    return "Am șters ${if (n == 1) "o copie" else if (n % 100 in 1..19) "$n copii" else "$n de copii"} din registru: ${v.take(3).joinToString("; ")}${if (v.size > 3) " și altele" else ""}. A rămas câte una singură." }
