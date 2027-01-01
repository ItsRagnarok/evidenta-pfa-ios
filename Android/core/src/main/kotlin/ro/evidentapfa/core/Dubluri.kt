package ro.evidentapfa.core

/** O operațiune din registru care seamănă cu cea care se adaugă acum. */
data class Dublura(val operatiune: Operatiune, val fel: Fel) {
    enum class Fel {
        /** Aceeași factură, sumă și zi: nu se mai adaugă. */ identica,
        /** Aceeași factură și sumă, în altă zi: poate fi a doua rată, deci hotărăște omul. */ altaZi,
        /** Același număr și nume, altă sumă: o altă tranșă, doar de știut. */ altaSuma,
        /** Plata sau încasarea e deja adusă din extras, fără factură: cea de acum e, de obicei, chiar ea. */ dinExtras
    }
    private val zi get() = operatiune.data.let { "${it.zi} ${Zi.luni[it.luna - 1]} ${it.an}" }
    val titlu get() = when (fel) { Fel.identica -> "O ai deja în registru"; Fel.dinExtras -> if (operatiune.fel.esteIncasare) "E încasarea din extras?" else "E plata din extras?"; else -> "E aceeași factură?" }
    val text: String get() = if (fel == Fel.dinExtras) "Ai deja în registru o ${if (operatiune.fel.esteIncasare) "încasare" else "plată"} din extras: ${operatiune.explicatie}, ${operatiune.suma.text} lei, din $zi, fără factură. Dacă e aceeași, pun ${if (operatiune.fel.esteIncasare) "numărul facturii" else "factura"} la ea, ca să nu se socotească de două ori."
        else aiDeja + if (fel == Fel.identica) " Nu o mai adaug, ca să nu se socotească de două ori." else ""
    private val aiDeja get() = "Ai deja ${if (operatiune.fel.esteIncasare) "încasarea" else "plata"} ${operatiune.document}, de ${operatiune.suma.text} lei, din $zi."
    /** La modificare operațiunea există deja, deci nu se poate spune că nu se mai adaugă: omul hotărăște dacă sunt chiar două. */
    val textLaModificare: String get() = aiDeja + if (fel == Fel.identica) " Dacă salvezi așa, rămân două la fel și se socotesc amândouă." else ""
    /** Plata există, dar cu altă zi: de obicei a fost pusă cu data facturii. */
    fun butonMuta(z: Zi) = "Mut-o pe ${z.zi} ${Zi.luni[z.luna - 1]} ${z.an}"
    val butonAlta get() = if (operatiune.fel.esteIncasare) "E altă încasare" else "E altă plată"
    val butonDoua get() = doua(operatiune)
    /** La o factură emisă: banii ei au venit deja prin extras. */
    val butonE get() = "E ${if (operatiune.fel.esteIncasare) "încasarea" else "plata"} din $zi"
    companion object { const val BUTON_PUNE = "Pune factura la ea"; internal fun doua(o: Operatiune) = if (o.fel.esteIncasare) "Sunt două încasări" else "Sunt două plăți" }
}

/** Litere și cifre, fără spații și semne: „FF-431893” și „ff 431893” sunt același număr. */
private fun cheie(s: String) = simplu(s).filter { it.isLetterOrDigit() }
private fun acelasiNume(a: String, b: String) = a == b || minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a))
/** O factură în altă monedă are altă sumă în lei în fiecare zi, după curs. Când știm suma de pe amândouă, se compară ea. */
private fun aceeasiSuma(o: Operatiune, suma: Bani, valuta: Pair<Bani, String>?): Boolean { val v = o.valuta?.takeIf { it.eBuna }
    return if (v != null && valuta != null) v.suma == valuta.first && v.moneda == valuta.second else o.suma == suma }
private val Operatiune.peFactura get() = valuta?.takeIf { it.eBuna }?.let { it.suma to it.moneda }
/** Fără stornări și fără cele stornate. */
internal val Registru.vii: List<Operatiune> get() { val s = operatiuni.mapNotNull { it.storneaza }.toSet(); return operatiuni.filter { it.storneaza == null && it.id !in s } }

/** Câte încasări egale, din aceeași zi, are registrul pentru o factură. Cât factura are mai puține, una încă nu e trecută pe ea. */
fun Registru.incasariLaFel(document: String, data: Zi, suma: Bani) = vii.count { it.fel.esteIncasare && it.document == document && it.data == data && it.suma == suma }

/** Cea mai apropiată operațiune cu același număr; [fara] e cea care se modifică acum, iar [valuta], suma și moneda de pe o factură din străinătate. */
fun Registru.dublura(plata: Boolean, document: String, nume: String, suma: Bani, data: Zi, fara: Int? = null, valuta: Pair<Bani, String>? = null): Dublura? {
    val d = cheie(document); val n = cheie(nume); if (d.none { it.isDigit() }) return null
    var gasit: Dublura? = null
    for (o in vii) if (o.id != fara && o.fel.esteIncasare != plata && cheie(o.document) == d) {
        val numele = acelasiNume(cheie(o.explicatie), n); val suma1 = aceeasiSuma(o, suma, valuta)
        if (suma1 && o.data == data && numele) return Dublura(o, Dublura.Fel.identica)
        if (suma1 && (numele || o.data == data)) gasit = Dublura(o, Dublura.Fel.altaZi)
        else if (numele && gasit?.fel != Dublura.Fel.altaZi) gasit = Dublura(o, Dublura.Fel.altaSuma)
    }
    return gasit
}
/** Grupurile cu același număr, nume, sumă și zi, în ordinea în care au fost puse. Cele aduse din bancă sau din Oblio au regula lor și pot semăna cu adevărat, deci nu se socotesc copii. */
private fun Registru.repetate(fara: Set<Int>) = vii.filter { o -> o.id !in fara && cheie(o.document).any { it.isDigit() } }.groupBy { listOf<Any>(it.fel.esteIncasare, cheie(it.document), cheie(it.explicatie), it.suma, it.data) }.values.filter { x -> x.size > 1 && x.any { it.sursa == null } }
/** Copiile care rămân de văzut de om, de exemplu dintr-o lună închisă. Prima nu e printre ele. */
val Registru.dublate: Set<Int> get() = dublate(emptySet())
/** [fara]: cele despre care omul a spus că sunt chiar două. Vezi Evidenta.dublate. */
internal fun Registru.dublate(fara: Set<Int>): Set<Int> = repetate(fara).flatMap { x -> x.filter { it.sursa == null }.drop(if (x.any { it.sursa != null }) 0 else 1).map { it.id } }.toSet()
/** Aceeași factură și sumă, în două zile: poate fi plătită în rate sau pusă a doua oară cu altă zi. Dacă amândouă vin din bancă, sunt chiar două. */
internal val Registru.perechiInZileDiferite: List<Pair<Operatiune, Operatiune>> get() = vii.filter { o -> cheie(o.document).any { it.isDigit() } }.groupBy { it.fel.esteIncasare to cheie(it.document) }.values.flatMap { x ->
    val l = x.sortedWith(compareBy({ it.data }, { it.id }))
    l.indices.drop(1).mapNotNull { i -> l.take(i).lastOrNull { aceeasiSuma(it, l[i].suma, l[i].peFactura) && acelasiNume(cheie(it.explicatie), cheie(l[i].explicatie)) }?.takeIf { a -> a.data != l[i].data && (a.sursa == null || l[i].sursa == null) }?.let { it to l[i] } }
}.sortedBy { it.second.id }
/** Copiile care se șterg singure. Rămâne cea venită din bancă, altfel prima care are document, altfel prima. Nu se pierde niciun document și nu se umblă în lunile închise. */
fun Registru.copiiDeSters(areDocument: (Int) -> Boolean): List<Operatiune> = copiiDeSters(emptySet(), areDocument)
internal fun Registru.copiiDeSters(fara: Set<Int>, areDocument: (Int) -> Boolean): List<Operatiune> = repetate(fara).flatMap { x ->
    val ramane = x.firstOrNull { it.sursa != null } ?: x.firstOrNull { areDocument(it.id) } ?: x[0]
    if (!areDocument(ramane.id) && x.any { areDocument(it.id) }) emptyList() else x.filter { it.id != ramane.id && it.sursa == null && sePoateSterge(it.id) }
}
/** Ce a făcut aplicația singură, pe scurt. */
fun textCopii(l: List<Operatiune>): String { val v = l.map { "${it.document}, ${it.explicatie}" }.distinct(); val n = l.size
    return "Am șters ${if (n == 1) "o copie" else if (n % 100 in 1..19) "$n copii" else "$n de copii"} din registru: ${v.take(3).joinToString("; ")}${if (v.size > 3) " și altele" else ""}. A rămas câte una singură." }

// Plata din extras și factura ei
private class Potrivire(val numele: Boolean, val zile: Int)
/** Banii pleacă de obicei după factură, uneori cu câteva zile înainte. La o factură în valută suma din bancă diferă puțin, deci trebuie și numele. */
private fun potrivire(banca: Operatiune, nume: String, suma: Bani, data: Zi, v: Valuta?): Potrivire? {
    val numele = acelasiNume(cheie(banca.explicatie), cheie(nume)); val z = banca.data.numar - data.numar
    return if (z in -5..31 && (banca.suma == suma || numele && v?.eBuna == true && v.seamanaCu(banca.suma))) Potrivire(numele, kotlin.math.abs(z)) else null
}
/** Plata din extras, fără factură, care pare să fie cea care se adaugă acum. Cu numele la fel e prima, apoi cea mai apropiată. La fel și pentru încasări, cu [plata] false. */
fun Registru.dinExtras(nume: String, suma: Bani, data: Zi, valuta: Valuta? = null, plata: Boolean = true, areDocument: (Int) -> Boolean): Dublura? =
    vii.filter { if (plata) it.cereFactura && !areDocument(it.id) else it.cereFacturaEmisa }.mapNotNull { o -> potrivire(o, nume, suma, data, valuta)?.let { o to it } }
        .minWithOrNull(compareBy({ !it.second.numele }, { it.second.zile }, { it.first.id }))?.let { Dublura(it.first, Dublura.Fel.dinExtras) }
/** Încasarea din extras, fără factură, care pare să plătească o factură emisă: aceeași sumă, cel mult cu o lună înainte de emitere. Cea de la același client e prima, apoi cea mai nouă. */
fun Registru.incasareaFacturii(client: String, suma: Bani, emisa: Zi?): Dublura? =
    vii.filter { it.cereFacturaEmisa && it.suma == suma && (emisa == null || it.data.numar - emisa.numar >= -31) }
        .minWithOrNull(compareBy({ !acelasiNume(cheie(it.explicatie), cheie(client)) }, { -it.data.numar }, { it.id }))?.let { Dublura(it, Dublura.Fel.dinExtras) }
/** O operațiune adusă din extras și una scrisă de mână sau trecută din factură, care par aceeași. */
internal data class DinExtras(val banca: Operatiune, val scrisa: Operatiune)
/** Plățile și încasările care sunt și din extras, și scrise de mână. Fără același nume, doar dacă sunt la cel mult 5 zile. Fiecare intră într-o singură pereche. */
internal fun Registru.perechiDinExtras(fara: Set<Int>, respinse: (Operatiune, Operatiune) -> Boolean): List<DinExtras> {
    val scrise = vii.filter { (!it.fel.esteIncasare || it.fel == FelOperatiune.Venit) && it.sursa == null && it.mod == Mod.banca && it.id !in fara }
    val l = vii.filter { it.cereFactura || it.cereFacturaEmisa }.flatMap { b -> scrise.filter { it.fel.esteIncasare == b.fel.esteIncasare && !respinse(b, it) }.mapNotNull { s ->
        potrivire(b, s.explicatie, s.suma, s.data, s.valuta.takeIf { s.categorie != Categorie.echipament })?.takeIf { it.numele || it.zile <= 5 }?.let { DinExtras(b, s) to it } } }
    val luate = mutableSetOf<Int>()
    return l.sortedWith(compareBy({ !it.second.numele }, { it.second.zile }, { it.first.banca.id }, { it.first.scrisa.id })).map { it.first }
        .filter { (b, s) -> (b.id !in luate && s.id !in luate).also { if (it) { luate += b.id; luate += s.id } } }
}

/** Cele despre care omul a spus „Sunt două plăți”: nu mai sunt copii, orice s-ar întâmpla cu luna sau cu documentele lor. */
private val Evidenta.confirmate: Set<Int> get() = cheiVerificate.mapNotNull { k -> val p = k.split("-"); val n = p.drop(1).mapNotNull { it.toIntOrNull() }
    // Cele „repetate” au fost confirmate când aveau zile diferite; mutate pe aceeași zi, rămân tot două.
    when { p[0] == "copie" && n.size == 1 -> n[0]; p[0] == "repetata" && n.size == 2 -> n[1]; else -> null } }.toSet()
/** Copiile de văzut de om, fără cele confirmate de el. */
val Evidenta.dublate: Set<Int> get() = registru.dublate(confirmate)
/** Copiile care se șterg singure. Ce a confirmat omul nu se șterge niciodată. */
fun Evidenta.copiiDeSters(areDocument: (Int) -> Boolean): List<Operatiune> = registru.copiiDeSters(confirmate, areDocument)
/** Omul a spus că operațiunea nu e o copie. */
fun Evidenta.suntDoua(id: Int) = marcheazaVerificat("copie-$id")

internal fun cheieExtras(banca: Int, scrisa: Int) = "extras-$banca-$scrisa"
/** Omul a spus că plata scrisă acum nu e cea din extras. */
fun Evidenta.altaDecatInExtras(banca: Int, scrisa: Int) = marcheazaVerificat(cheieExtras(banca, scrisa))
internal val Evidenta.perechiDinExtras: List<DinExtras> get() = registru.perechiDinExtras(dublate) { b, s -> eVerificat(cheieExtras(b.id, s.id)) }
internal fun cheieRepetata(a: Operatiune, b: Operatiune) = "repetata-${a.id}-${b.id}"
/** Omul a spus, la adăugare, că e altă plată decât cea cu același număr: verificarea nu mai întreabă de ele. */
fun Evidenta.altaPlata(id: Int): Evidenta = registru.perechiInZileDiferite.filter { (a, b) -> a.id == id || b.id == id }.fold(this) { e, (a, b) -> e.marcheazaVerificat(cheieRepetata(a, b)) }
/** Plata adusă din extras nu are nici factură, nici document, iar omul nu a spus că e bine așa. */
fun Evidenta.lipsesteFactura(o: Operatiune, areDocument: (Int) -> Boolean) = o.cereFactura && !registru.esteStornata(o.id) && !eVerificat("document-${o.id}") && !areDocument(o.id)
