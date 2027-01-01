package ro.evidentapfa.core

/** Ce se poate face cu o greșeală găsită. */
sealed interface Reparatie {
    data class Sterge(val id: Int) : Reparatie
    data class Muta(val id: Int, val zi: Zi) : Reparatie
    data class Deschide(val id: Int) : Reparatie
    data class LaTermen(val termen: Termen) : Reparatie
    data class Depusa(val termen: Termen) : Reparatie
    data class Bine(val cheie: String) : Reparatie
}
/** O greșeală sau o nelămurire din registru, din orice an. */
data class Problema(val fel: Fel, val cheie: String, val an: Int, val operatiune: Int?, val titlu: String, val text: String, val butoane: List<Buton>) {
    enum class Fel { copie, repetata, dinExtras, ziuaPlatii, suma, peCNP, ziuaNesigura, declaratie, faraDocument }
    data class Buton(val text: String, val ce: Reparatie)
}

private val Zi.faraAn get() = "$zi ${Zi.luni[luna - 1]}"
private val Zi.intreaga get() = "$faraAn $an"

/** Trece prin toți anii. [citite] sunt documentele atașate, citite din nou; fără ele se văd doar greșelile din registru. */
fun Evidenta.verifica(azi: Zi, citite: Map<Int, BonCitit> = emptyMap(), areDocument: (Int) -> Boolean = { true }): List<Problema> {
    val r = mutableListOf<Problema>(); val vii = registru.vii; val copii = dublate
    fun ce(o: Operatiune) = "${o.explicatie}, ${o.document}, ${o.suma.text} lei, din ${o.data.intreaga}."
    fun pune(f: Problema.Fel, k: String, o: Operatiune, titlu: String, text: String, vararg b: Problema.Buton) { if (!eVerificat(k)) r += Problema(f, k, o.data.an, o.id, titlu, text, b.toList()) }
    fun b(t: String, x: Reparatie) = Problema.Buton(t, x)
    val bine = "E bine așa"
    for (o in vii) if (o.id in copii) { val k = "copie-${o.id}"
        pune(Problema.Fel.copie, k, o, "Pusă de două ori", ce(o) + " Se socotește de două ori.", b("Șterge copia", Reparatie.Sterge(o.id)), b(Dublura.doua(o), Reparatie.Bine(k))) }
    for ((a, c) in registru.perechiInZileDiferite) if (a.id !in copii && c.id !in copii) {
        val k = cheieRepetata(a, c); val cuAn = a.data.an != c.data.an; fun z(o: Operatiune) = if (cuAn) o.data.intreaga else o.data.faraAn
        pune(Problema.Fel.repetata, k, c, "Aceeași factură, în două zile", "${c.explicatie}, ${c.document}, ${c.suma.text} lei, pe ${a.data.intreaga} și pe ${c.data.intreaga}.",
            b("Șterge-o pe cea din ${z(a)}", Reparatie.Sterge(a.id)), b("Șterge-o pe cea din ${z(c)}", Reparatie.Sterge(c.id)), b(Dublura.doua(c), Reparatie.Bine(k))) }
    // Documentul pus doar la plata din extras s-ar pierde odată cu ea, deci atunci nu se propune ștergerea ei.
    val dinExtras = mutableSetOf<Int>()
    for ((a, s) in perechiDinExtras) if (!areDocument(a.id) || areDocument(s.id)) { val k = cheieExtras(a.id, s.id); dinExtras += a.id
        pune(Problema.Fel.dinExtras, k, s, "Pusă și din extras, și de mână", ce(s) + " Din extras: ${a.explicatie}, ${a.suma.text} lei, din ${a.data.intreaga}. Dacă e aceeași ${if (s.fel.esteIncasare) "încasare" else "plată"}, se socotește de două ori.",
            b("E aceeași, șterge-o pe cea din extras", Reparatie.Sterge(a.id)), b(Dublura.doua(s), Reparatie.Bine(k))) }
    for (o in vii) if (!o.fel.esteIncasare && o.id !in copii) {
        // Ziua din extrasul bancar e cea bună, orice ar scrie pe document.
        val dinBanca = o.sursa != null
        citite[o.id]?.let { c ->
            val z = c.platita
            if (!dinBanca && z != null && z != o.data && z <= azi) { val k = "ziua-${o.id}-${o.data.iso}-${z.iso}"
                pune(Problema.Fel.ziuaPlatii, k, o, "Ziua plății e alta", ce(o) + " Pe document scrie că ai plătit pe ${z.intreaga}." + if (z.an != o.data.an) " Se scade în ${z.an}, nu în ${o.data.an}." else "",
                    b("Mut-o pe ${z.intreaga}", Reparatie.Muta(o.id, z)), b(bine, Reparatie.Bine(k)))
            } else if (!dinBanca && c.ziuaPlatiiLipseste && c.data == o.data && o.data.luna == 12) { val k = "nesigura-${o.id}-${o.data.iso}"
                pune(Problema.Fel.ziuaNesigura, k, o, "În ce zi ai plătit?", ce(o) + " Aceasta e data facturii. Dacă ai plătit-o în ianuarie, se scade în ${o.data.an + 1}.",
                    b("Am plătit atunci", Reparatie.Bine(k)), b("Schimbă ziua", Reparatie.Deschide(o.id))) }
            val t = c.total
            if (c.moneda == "RON" && o.valuta == null && o.origine == Origine.romania && t != null && t > Bani.zero && t != o.suma) { val k = "suma-${o.id}-${o.suma.valoare}-${t.valoare}"
                pune(Problema.Fel.suma, k, o, "Suma e alta pe document", ce(o) + " Pe document citesc ${t.text} lei.", b("Modifică plata", Reparatie.Deschide(o.id)), b(bine, Reparatie.Bine(k))) }
            if (c.peCNP) { val k = "cnp-${o.id}"
                pune(Problema.Fel.peCNP, k, o, "Factura e pe CNP", ce(o) + " E făcută pe numele tău, nu pe activitate. ANAF poate să nu accepte cheltuiala. Cere-i furnizorului una cu CUI-ul tău.", b("Vezi plata", Reparatie.Deschide(o.id)), b(bine, Reparatie.Bine(k))) }
        }
        if (lipsesteFactura(o, areDocument) && o.id !in dinExtras) { val k = "document-${o.id}"
            pune(Problema.Fel.faraDocument, k, o, "Lipsește factura", ce(o) + " Fără document, cheltuiala nu se poate dovedi.", b("Pune documentul", Reparatie.Deschide(o.id)), b(bine, Reparatie.Bine(k))) }
    }
    for (an in vii.map { it.data.an }.distinct().sorted()) if (an < azi.an) {
        val t = Termene.pentru(profil, an).first { it.fel == Termen.Fel.d212 }; if (t.data >= azi || esteGata(t)) continue
        r += Problema(Problema.Fel.declaratie, "d212-$an", an, null, "Ai depus declarația pe $an?", "Termenul a fost ${t.data.intreaga}.", listOf(b("Am depus-o", Reparatie.Depusa(t)), b("Vezi ce depui", Reparatie.LaTermen(t))))
    }
    return r.sortedWith(compareByDescending<Problema> { it.an }.thenBy { it.fel.ordinal }.thenBy { it.cheie })
}

/** Lunile pe care le atinge o reparație. */
private fun Evidenta.atinse(r: Reparatie): List<Zi> = when (r) { is Reparatie.Sterge -> listOfNotNull(registru.cu(r.id)?.data, perecheaScrisa(r.id)?.data); is Reparatie.Muta -> listOfNotNull(registru.cu(r.id)?.data, r.zi); else -> emptyList() }
/** Plata scrisă de mână care e aceeași cu cea din extras, dacă [id] e din extras. */
private fun Evidenta.perecheaScrisa(id: Int) = perechiDinExtras.firstOrNull { it.banca.id == id }?.scrisa
/** Ce trebuie să știe omul înainte de reparație; null dacă nimic. */
fun Evidenta.atentie(r: Reparatie, azi: Zi): String? = atentie(atinse(r), azi)
/** Ce trebuie să știe înainte să deschidă din nou o lună închisă. */
fun Evidenta.atentieDeschidere(an: Int, luna: Int, azi: Zi): String? = atentie(listOf(Zi(an, luna, 1)), azi)
private fun Evidenta.atentie(l: List<Zi>, azi: Zi): String? {
    val t = mutableListOf<String>()
    l.filter { registru.esteInchisa(it.an, it.luna) }.minOrNull()?.let { z -> t += "Luna ${Zi.luni[z.luna - 1]} ${z.an} e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini." }
    val ani = l.map { it.an }.distinct().sorted().filter { an -> Termene.pentru(profil, an).any { it.fel == Termen.Fel.d212 && (it.data < azi || esteGata(it)) } }
    if (ani.isNotEmpty()) t += "Dacă ai depus deja declarația pe ${ani.joinToString(" și ")}, depui una rectificativă, fiindcă sumele se schimbă."
    return t.joinToString(" ").ifEmpty { null }
}
fun Evidenta.repara(r: Reparatie): Evidenta {
    val e = atinse(r).filter { registru.esteInchisa(it.an, it.luna) }.minOrNull()?.let { redeschideLuna(it.an, it.luna) } ?: this
    return when (r) { /* Din bancă rămân ziua, suma și cheia, ca extrasul să n-o aducă din nou. */ is Reparatie.Sterge -> e.perecheaScrisa(r.id)?.let { e.uneste(r.id, it.id) } ?: e.sterge(r.id); is Reparatie.Muta -> e.mutaZiua(r.id, r.zi); is Reparatie.Depusa -> e.bifeaza(r.termen, true); is Reparatie.Bine -> e.marcheazaVerificat(r.cheie); is Reparatie.Deschide, is Reparatie.LaTermen -> e }
}
