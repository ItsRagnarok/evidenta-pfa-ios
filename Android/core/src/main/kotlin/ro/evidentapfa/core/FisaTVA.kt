package ro.evidentapfa.core

// D301 și D390 pe înțelesul omului. Ecranele de pe toate trei doar arată ce e aici; în Swift sunt aceleași texte.
// Surse: instrucțiunile D301 (OPANAF 592/2016) și D700 (OPANAF 15/2026); OPANAF 2213/2025 pentru semnătură; Codul fiscal, art. 286 și 317;
// structura D390 (OPANAF 705/2020): țara și codul furnizorului sunt câmpuri separate, codul „fără codul de țară”.

/** Un pas: fraza scurtă, scrisă îngroșat, și rândul mic de sub ea. */
data class PasFormular(val titlu: String, val detaliu: String) { val text get() = "$titlu. $detaliu" }
/** Un text gata de copiat. [subButon] e explicația de sub butonul lui. */
data class MesajTVA(val buton: String, val text: String, val subButon: String?)
/** O cartelă care se deschide la apăsare, doar când e cazul omului. */
data class CartelaPliata(val cheie: String, val titlu: String, val text: String, val pasi: List<PasFormular> = emptyList(), val mesaje: List<MesajTVA> = emptyList(),
    /** Numărul formularului ANAF de care e nevoie; linkul se arată doar pe calculator. */ val formular: String? = null)
/** O factură în D301 sau un furnizor în D390: rândul care se deschide și căsuțele lui. */
data class RandFisa(
    val cheie: String, val titlu: String, val detaliu: String, /** TVA-ul în D301, baza în D390. */ val suma: String, val explicatie: String?, val casute: List<Casuta>,
    /** Plățile pentru care se face alegerea „Toată factura / Fără TVA-ul ei”; gol dacă nu e de ales. Se dau la `alegeTVA`. */
    val deAles: List<Int>, /** Ce e ales acum; null dacă nimic. */ val tvaInBaza: Boolean?,
    /** Plata care se deschide din „Corectează plata”; null dacă sunt mai multe sau luna e închisă. */ val deCorectat: Int?,
    internal val variante: Pair<List<Casuta>, List<Casuta>>?,
)

/** Tot ce arată ecranul D301 sau D390. */
data class FisaTVA(
    /** 301 sau 390. */ val formular: String, val luna: String, val antet: String,
    /** „De plătit”; null la D390, unde nu se plătește. */ val titluSuma: String?, val suma: String, val termen: String, val explicatie: String,
    /** Ce are de lămurit cu ANAF înainte; null dacă nimic. */ val atentie: String?,
    val randuri: List<RandFisa>, val pasi: List<PasFormular>, val cartele: List<CartelaPliata>, /** Cu anul, pentru email. */ private val termenLung: String,
) {
    val subiect get() = "D$formular, $luna"
    /** Tot ce îi trebuie omului când trece pe calculator, ca text. [adresa] dă linkul unui formular după număr. */
    fun rezumat(adresa: (String) -> String): String = buildList {
        add(subiect); add(listOfNotNull(titluSuma, suma).joinToString(" ") + (if (titluSuma == null) ". " else ", ") + "$termenLung."); atentie?.let(::add)
        add(""); add(TexteTVA.CE_SCRII)
        for (r in randuri) {
            add(""); add("${r.titlu}, ${r.detaliu}"); r.explicatie?.let(::add); val v = r.variante
            if (v == null) addAll(r.casute.map { it.rand }) else { addAll(r.casute.filter { it in v.first }.map { it.rand }); add("${TexteTVA.TOATA_FACTURA}:"); addAll(v.first.filter { it !in r.casute }.map { it.rand }); add("${TexteTVA.FARA_TVA}:"); addAll(v.second.filter { it !in r.casute }.map { it.rand }) }
        }
        add(""); add("Cum depui"); pasi.forEachIndexed { i, p -> add("${i + 1}. ${p.text}") }
        add(""); add("Formularul $formular: ${adresa(formular)}"); add("Trimiterea: ${TexteTVA.GUVERNARE}"); if (formular == "301") add("IBAN-ul pentru plată: ${TexteTVA.CODURI_IBAN}")
        for (c in cartele) c.formular?.let { add("Codul special de TVA, formularul $it: ${adresa(it)}") }
    }.joinToString("\n")
    private val Casuta.rand get() = "$nume: $valoare"
}

object TexteTVA {
    const val D301 = "D301, TVA la cumpărături din străinătate"; const val D390 = "D390, cumpărături din UE"
    const val TOATA_FACTURA = "Toată factura"; const val FARA_TVA = "Fără TVA-ul ei"
    /** Deasupra celor două variante. */
    const val ALEGE = "Alege după ce îți răspunde ANAF."
    /** Titlul căsuțelor, pe ecran și în textul trimis pe email. */ const val CE_SCRII = "Ce scrii în formular"
    /** Cartela portocalie. [n] e câte facturi cu TVA nu au încă o alegere; null la zero. Întrebarea gata scrisă e doar în D301. */
    fun atentie(n: Int, e301: Boolean) = if (n == 0) null else (if (n == 1) "Factura are deja TVA." else "${cate(n, "facturi")} au deja TVA.") + " " +
        if (!e301) "Întrebarea pentru ANAF e gata în D301." else if (n == 1) "Întreabă ANAF care sumă e bună." else "Întreabă ANAF care sume sunt bune."
    const val CURS = "Cursul BNR dinaintea zilei facturii, cum cere formularul."
    const val GUVERNARE = "https://www.e-guvernare.ro"; /** Lista ANAF cu IBAN-urile trezoreriilor, pe județe. */ const val CODURI_IBAN = "https://www.anaf.ro/portal/asistenta-contribuabili/info-declarare-fiscala/coduri-iban"

    // Ecranul de adăugare a unei plăți.
    const val DATA_FACTURII = "Data facturii"; const val SUB_TVA = "Dacă scrie VAT sau Tax pe factură. Altfel lasă gol."
    /** Lângă ziua plății, când documentul spune doar când a fost emis. */ const val ZIUA_PLATII = "Aceasta e data facturii. Pune ziua în care ai plătit."
    const val NU_SEAMANA = "Suma în lei nu seamănă cu cea de pe factură. Dacă e bună, în D301 intră suma în lei."
    const val TVA_GRESIT = "TVA-ul de pe factură nu e scris corect."
    /** La corectarea unei plăți în valută. */
    fun peFactura(factura: Bani, moneda: String) = "Pe factură sunt ${factura.text} $moneda."
    const val FARA_CURS = "Nu am putut lua cursul BNR, deci în D301 intră suma în lei."
    const val CURS_VECHI = "Nu am putut lua cursul BNR pentru ziua nouă. În D301 rămâne cel vechi."
    fun campTVA(moneda: String?) = "TVA pe factură, ${moneda?.takeIf { it != "RON" } ?: "lei"}"
    /** Ce urmează după o plată către un furnizor din străinătate; null la cei din România. [ziuaTVA] e prima dintre ziua facturii și a plății. */
    fun nota(origine: Origine, categorie: Categorie, ziuaTVA: Zi, azi: Zi): String? {
        if (origine == Origine.romania) return null
        if (categorie.eProdus) return "La produse din străinătate regula e alta, deci nu intră în D301."
        val ce = if (origine == Origine.ue) "D301 și D390" else "D301"; val t = Termene.tva(ziuaTVA)
        return if (t < azi) "Termenul pentru $ce a trecut pe ${t.text}. Depune cât mai repede." else "Până pe ${t.zi} ${t.numeLuna} depui $ce. Ce scrii în formular găsești în Termene."
    }
    /** Cum a ieșit suma în lei propusă, la cursul din ziua plății. */
    fun conversie(factura: Bani, moneda: String, curs: CursBNR?) = if (curs == null) "Factura este de ${factura.text} $moneda. Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă."
        else "${factura.text} $moneda × ${curs.text}${if (curs.unitati == 1L) "" else " la ${curs.unitati}"}, cursul ${if (curs.oficial) "BNR" else "BCE (aproximativ, BNR nu răspunde)"} din ${curs.data.zi} ${curs.data.lunaScurta}, înseamnă ${curs.inLei(factura).text} lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
}

/** Pașii de depunere, aceiași la fiecare; null la celelalte termene. */
val Termen.pasiTVA: List<PasFormular>? get() { val (an, l) = lunaDeclarata; val luna = "${Zi.luni[l - 1]} $an"; return when (fel) {
    Termen.Fel.d301 -> listOf(
        PasFormular("Fă-o de pe calculator", "Îți trebuie semnătură electronică."),
        PasFormular("Descarcă formularul și deschide-l în Adobe Reader", "Pune luna $luna, CUI-ul fără RO, banca și IBAN-ul tău. Bifează că nu ești înregistrat în scopuri de TVA. Ai cod special de TVA? Pune-l în locul CUI-ului și bifează art. 317."),
        PasFormular("Copiază valorile din «${TexteTVA.CE_SCRII}»", "Validează, semnează și trimite pe e-guvernare.ro. Păstrează recipisa."),
        PasFormular("Plătește prin bancă", "În contul de TVA al trezoreriei tale. IBAN-ul e pe anaf.ro, la Coduri IBAN."))
    Termen.Fel.d390 -> listOf(
        PasFormular("Fă-o de pe calculator, odată cu D301", "Îți trebuie semnătură electronică."),
        PasFormular("Descarcă formularul și deschide-l în Adobe Reader", "Pune luna $luna și codul special de TVA."),
        PasFormular("Copiază valorile din «${TexteTVA.CE_SCRII}»", "Codul de pe factură începe cu două litere, de exemplu IE. Ele sunt țara, restul e codul."),
        PasFormular("Trimite pe e-guvernare.ro", "Întâi validează și semnează. Păstrează recipisa."))
    else -> null
} }

/** Ce se vede în lista de termene: cât e de plătit. null la celelalte termene. */
fun Evidenta.detaliuTVA(t: Termen): String? = when (t.fel) { Termen.Fel.d301 -> t.lunaDeclarata.let { (a, l) -> "De plătit ${declaratiaTVA(a, l).textSuma}" }; Termen.Fel.d390 -> "Nu plătești nimic"; else -> null }

/** Ecranul unui termen D301 sau D390; null la celelalte termene. */
fun Evidenta.fisaTVA(t: Termen, azi: Zi): FisaTVA? {
    val pasi = t.pasiTVA ?: return null; val e301 = t.fel == Termen.Fel.d301; val (an, l) = t.lunaDeclarata; val luna = "${Zi.luni[l - 1]} $an"; val d = declaratiaTVA(an, l); val z = t.data.numar - azi.numar; val trecut = z < 0
    val termen = if (e301) (if (trecut) "termenul a fost" else "până pe") else if (trecut) "Termenul a fost" else "Depui până pe"
    fun corectat(x: List<RandTVA>) = x.singleOrNull()?.operatiune?.takeIf(registru::sePoateModifica)
    return FisaTVA(if (e301) "301" else "390", luna, "Pentru $luna. " + if (trecut) "Termenul a trecut. Depune cât mai repede." else if (z == 0) "Termenul e azi." else if (z == 1) "Mai e o zi." else "Mai sunt ${cate(z, "zile")}.",
        if (e301) "De plătit" else null, if (e301) d.textSuma else "Nu plătești nimic", "$termen ${t.data.zi} ${t.data.numeLuna}", if (e301) "TVA pentru ce ai cumpărat din străinătate." else "Spui la ANAF ce ai cumpărat din UE.", TexteTVA.atentie((if (e301) d.randuri else d.randuriUE).count { it.nehotarat }, e301),
        if (e301) d.randuri.map { r -> RandFisa("f${r.operatiune}", r.furnizor, "${r.document}. Secțiunea ${r.sectiuni}", r.textTVA, if (r.dinUE) "Scrii aceleași valori și în 4, și în 4.1. Plătești o singură dată." else null, r.casuteAlese,
                listOfNotNull(r.operatiune.takeIf { r.faraTVA != null }), r.tvaInBaza, corectat(listOf(r)), if (r.nehotarat) r.casute(false) to r.casute(true) else null) }
            else d.furnizoriUE.map { f -> RandFisa("u${f.randuri[0].operatiune}", f.nume, if (f.randuri.size == 1) f.randuri[0].document else cate(f.randuri.size, "facturi"), f.textBaza, null, f.casuteAlese,
                f.randuri.filter { it.faraTVA != null }.map { it.operatiune }, f.tvaInBaza, corectat(f.randuri), if (f.nehotarat) f.casute(false) to f.casute(true) else null) },
        pasi, listOfNotNull(SEMNATURA, codSpecial(e301, Zi.luni[l - 1]).takeIf { d.randuriUE.isNotEmpty() }, if (e301 && d.areTVA) areTVA(d) else null), "$termen ${t.data.text}")
}

private val SEMNATURA = CartelaPliata("semnatura", "Nu ai semnătură electronică?", "O iei online de la un furnizor autorizat. O înregistrezi o dată la ANAF, cu formularul 150. Începe din timp.")

private fun Evidenta.codSpecial(e301: Boolean, luna: String) = CartelaPliata("cod", "Nu ai cod special de TVA?",
    if (e301) "Nu aștepta codul. D301 o depui și fără el, cu CUI-ul." else "Dacă nu aveai codul în $luna, întreabă ANAF dacă depui D390.",
    listOf(PasFormular("Descarcă formularul 700 și deschide-l în Adobe Reader", "Îl faci tot de pe calculator. Nu te face plătitor de TVA."),
        PasFormular("Alege „Declarație de mențiuni”", "La declarația depusă inițial alege ${if (profil.forma in setOf(Forma.pfa, Forma.ii, Forma.`if`)) "070" else "formularul cu care te-ai înregistrat la ANAF"}."),
        PasFormular("La Secțiunea B, Subsecțiunea VI, bifează punctul 1 litera a)", "Apoi căsuța 3 de la rândul 1.23.1. Codul îl lași gol. Nu completa Subsecțiunea I."),
        PasFormular("Semnează și trimite pe e-guvernare.ro", "Codul e valabil din ziua cererii.")), formular = "700")

private fun Evidenta.areTVA(d: DeclaratieTVA): CartelaPliata { val cu = d.randuri.filter { it.faraTVA != null }
    return CartelaPliata("tva", "Factura are deja TVA", "Legea spune suma fără TVA-ul furnizorului. Un ghid ANAF spune cu el. Întreabă ANAF din SPV. Dacă nu răspunde până la termen, alege una și depune. O poți corecta după.",
        mesaje = listOf(MesajTVA("Copiază întrebarea pentru ANAF", intrebareANAF(d), null)) + cu.map { r -> MesajTVA(if (cu.size == 1) "Copiază mesajul pentru furnizor" else "Copiază mesajul pentru ${r.furnizor}, ${r.document}", mesajFurnizor(r)!!, if (r.dinUE) "Trimite-l după ce ai codul special. Nu pune CUI-ul în loc." else null) })
}

/** Întrebarea pentru ANAF, gata de trimis prin SPV. null dacă nicio factură din lună nu are TVA. */
fun Evidenta.intrebareANAF(an: Int, luna: Int): String? = declaratiaTVA(an, luna).takeIf { it.areTVA }?.let(::intrebareANAF)
private fun Evidenta.intrebareANAF(d: DeclaratieTVA) =
    (listOf("Bună ziua,", "", "Activitatea mea (${profil.forma.nume}) nu este înregistrată în scopuri de TVA. În ${Zi.luni[d.luna - 1]} ${d.an} am cumpărat servicii din străinătate, iar pe factură era deja TVA:") +
        // Sumele sunt cele scrise pe factură. Dacă nu le știm, lipsesc: cele în lei nu se găsesc pe ea.
        d.randuri.filter { it.faraTVA != null }.map { r -> "- ${r.furnizor}, ${if (r.dinUE) "din UE" else "din afara UE"}: factura ${r.document} din ${r.data.text}" + r.tvaPeFactura { v, t -> ", ${v.suma.text} ${v.moneda}, din care TVA ${t.text} ${v.moneda}" }.orEmpty() } +
        listOf("", "Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?", "Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.", "", "Vă mulțumesc,", firma?.let { "${it.denumire}, CUI ${it.cui}" } ?: nume)).joinToString("\n")

/** Mesajul în engleză către furnizorul care a pus TVA pe factură. null dacă factura nu are TVA. */
fun Evidenta.mesajFurnizor(r: RandTVA): String? = if (r.faraTVA == null) null else
    listOf("Hello,", "", "Invoice ${r.document}, dated ${r.data.iso}, includes ${r.tvaPeFactura { v, t -> "${t.cuZecimale('.')} ${v.moneda} of VAT" } ?: "VAT"}.",
        "I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).", "Please send me a corrected invoice without VAT and refund the VAT I paid.", "",
        if (r.dinUE) "My EU VAT number: [scrie aici codul tău special de TVA]" else "My Romanian tax number: ${firma?.cui ?: "[scrie aici CUI-ul tău]"}", "", "Thank you,", firma?.denumire ?: nume).joinToString("\n")

private fun RandTVA.tvaPeFactura(f: (Valuta, Bani) -> String) = if (valuta != null && tvaInValuta != null) f(valuta, tvaInValuta) else null
private fun cate(n: Int, ce: String) = if (n == 0 || n % 100 in 1..19) "$n $ce" else "$n de $ce"
