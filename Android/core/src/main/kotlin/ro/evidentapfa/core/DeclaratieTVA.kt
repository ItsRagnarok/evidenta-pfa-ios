package ro.evidentapfa.core

// D301 și D390: ce se scrie în formular pentru serviciile cumpărate din străinătate într-o lună.
// Surse: Codul fiscal art. 286, 290 și 307; normele la titlul VII, pct. 35 și 81; OPANAF 592/2016; structura D301 din 04.12.2026.

/** Cele trei sume ale unui rând: pe factură, baza rotunjită la leu și TVA-ul. */
data class ValoriTVA(val suma: Bani, val baza: Bani, val tva: Bani)

/** O factură din D301, cu valorile pentru tot totalul ei. */
data class RandTVA(
    /** Numărul plății din registru. */
    val operatiune: Int,
    val furnizor: String, val document: String, val data: Zi, val dinUE: Boolean,
    val moneda: String, /** În zecimi de miime de leu. */ val curs: Long,
    val suma: Bani, val baza: Bani, val tva: Bani,
    /** Aceleași valori fără TVA-ul pus de furnizor; null dacă factura nu are TVA. */
    val faraTVA: ValoriTVA?,
) {
    /** Secțiunile din formular. O factură din UE se trece în amândouă, dar se plătește o singură dată. */
    val sectiuni get() = if (dinUE) "4 și 4.1" else "4"
    val textCurs get() = "${curs / 10_000}," + (curs % 10_000).toString().padStart(4, '0')
    /** TVA-ul de pe factură, în moneda ei. */
    val tvaFurnizor get() = faraTVA?.let { suma - it.suma }

    /** Căsuțele rândului, în ordinea din formular și scrise cum le primește el: virgulă la zecimale, fără puncte la mii. */
    fun casute(faraTVAulFurnizorului: Boolean = false): List<Pair<String, String>> {
        val v = faraTVA?.takeIf { faraTVAulFurnizorului } ?: ValoriTVA(suma, baza, tva)
        fun doua(n: Int) = "$n".padStart(2, '0')
        return listOf("Număr document" to document, "Data document" to "${doua(data.zi)}/${doua(data.luna)}/${data.an}", "Valoare în valută" to v.suma.cuZecimale(','), "Tip valută" to moneda,
            "Curs valutar" to textCurs, "Bază de impozitare" to "${v.baza.valoare / 100}", "TVA datorat" to v.tva.cuZecimale(','))
    }
}

data class DeclaratieTVA(val an: Int, val luna: Int, val randuri: List<RandTVA>) {
    /** TVA-ul pe totalul facturilor, cât iese și în formular. */
    val dePlatit get() = randuri.totalDe { it.tva }
    val areTVA get() = randuri.any { it.faraTVA != null }
    /** Când o factură are deja TVA, legea și ghidul ANAF nu spun la fel: minim fără TVA-ul furnizorului, maxim cu el. Altfel null. */
    val minim get() = if (areTVA) randuri.totalDe { it.faraTVA?.tva ?: it.tva } else null
    val maxim get() = if (areTVA) dePlatit else null
    /** „150 lei” sau „între 127 și 150 lei”. */
    val textSuma: String get() { val m = minim ?: dePlatit; return if (m == dePlatit) "${dePlatit.scurt} lei" else "între ${m.scurt} și ${dePlatit.scurt} lei" }
    /** Doar furnizorii din UE, pentru D390. */
    val randuriUE get() = randuri.filter { it.dinUE }
}

/** Ce se declară pentru serviciile cumpărate din străinătate într-o lună, fără cele stornate. */
fun Evidenta.declaratiaTVA(an: Int, luna: Int) = DeclaratieTVA(an, luna, achizitiiExterne(an, luna).map { o ->
    // Formularul primește cursul pentru o singură unitate, cu 4 zecimale. La monedele cotate la 100 de unități se trece suma în lei.
    val v = o.valuta?.takeIf { it.eBuna }; val (suma, moneda, curs) = if (v == null) Triple(o.suma, "RON", 10_000L) else if (v.unitati != 1L) Triple(v.inLei, "RON", 10_000L) else Triple(v.suma, v.moneda, v.curs)
    fun valori(s: Bani): ValoriTVA { val baza = Bani.lei(s.ori(curs, 1_000_000).valoare); return ValoriTVA(s, baza, baza.procent(Praguri.cotaTVA)) }
    val tot = valori(suma)
    RandTVA(o.id, o.explicatie, o.document, o.data, o.origine == Origine.ue, moneda, curs, tot.suma, tot.baza, tot.tva,
        o.tvaFactura?.takeIf { it > Bani.zero && it < o.suma }?.let { valori(suma.ori((o.suma - it).valoare, o.suma.valoare)) })
})

/** Întrebarea pentru ANAF, gata de trimis prin SPV. null dacă nicio factură din lună nu are TVA. */
fun Evidenta.intrebareANAF(an: Int, luna: Int): String? {
    val r = declaratiaTVA(an, luna).randuri.filter { it.faraTVA != null }; if (r.isEmpty()) return null
    return (listOf("Bună ziua,", "", "Activitatea mea (${profil.forma.nume}) nu este înregistrată în scopuri de TVA. În ${Zi.luni[luna - 1]} $an am cumpărat servicii din străinătate, iar pe factură era deja TVA:") +
        r.map { "- ${it.furnizor}, ${if (it.dinUE) "din UE" else "din afara UE"}: factura ${it.document} din ${it.data.text}, ${it.suma.text} ${it.moneda}, din care TVA ${it.tvaFurnizor!!.text} ${it.moneda}" } +
        listOf("", "Ce bază de impozitare trec în formularul 301: suma fără TVA-ul furnizorului sau totalul facturii?", "Din art. 286 din Codul fiscal înțeleg suma fără TVA. Ghidul ANAF Argeș despre înregistrarea în scopuri de TVA spune totalul.", "", "Vă mulțumesc,", semnatura)).joinToString("\n")
}

/** Mesajul în engleză către furnizorul care a pus TVA pe factură. null dacă factura nu are TVA. */
fun Evidenta.mesajFurnizor(r: RandTVA): String? {
    val tva = r.tvaFurnizor ?: return null
    return listOf("Hello,", "", "Invoice ${r.document}, dated ${r.data.iso}, includes ${tva.cuZecimale('.')} ${r.moneda} of VAT.",
        "I bought this service for my business in Romania, so I pay the VAT myself, in Romania (reverse charge).", "Please send me a corrected invoice without VAT and refund the VAT I paid.", "",
        if (r.dinUE) "My EU VAT number: [scrie aici codul tău special de TVA]" else "My Romanian tax number: ${firma?.cui ?: "[scrie aici CUI-ul tău]"}", "", "Thank you,", firma?.denumire ?: nume).joinToString("\n")
}

private val Evidenta.semnatura get() = firma?.let { "${it.denumire}, CUI ${it.cui}" } ?: nume
/** 1234,50: fără puncte la mii, ca să se poată lipi într-un formular. */
private fun Bani.cuZecimale(semn: Char) = "${valoare / 100}$semn" + (valoare % 100).toString().padStart(2, '0')
/** Fără „,00” la sumele întregi. */
private val Bani.scurt get() = text.removeSuffix(",00")
