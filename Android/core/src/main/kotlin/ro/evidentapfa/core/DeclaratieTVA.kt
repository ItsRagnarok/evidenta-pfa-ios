package ro.evidentapfa.core

// D301 și D390: ce se scrie în formular pentru serviciile cumpărate din străinătate într-o lună.
// Surse: Codul fiscal art. 282, 286, 290 și 307; normele la titlul VII, pct. 35 și 81; OPANAF 592/2016; structura D301 din 04.12.2026.

/** Cele trei sume ale unui rând: pe factură, baza rotunjită la leu și TVA-ul. */
data class ValoriTVA(val suma: Bani, val baza: Bani, val tva: Bani)

/** O căsuță din formular, cu valoarea scrisă cum o primește el. [seCopiaza] e fals când valoarea se ia din altă parte. */
data class Casuta(val nume: String, val valoare: String, val seCopiaza: Boolean = true, val explicatie: String? = null)

/** O factură din D301. [suma], [baza] și [tva] sunt pentru tot totalul ei. */
data class RandTVA(
    /** Numărul plății din registru. */
    val operatiune: Int,
    val furnizor: String, val document: String, /** Cea de pe factură. */ val data: Zi, val dinUE: Boolean,
    val moneda: String, /** În zecimi de miime de leu. */ val curs: Long,
    val suma: Bani, val baza: Bani, val tva: Bani,
    /** Aceleași valori fără TVA-ul pus de furnizor; null dacă factura nu are TVA. */
    val faraTVA: ValoriTVA?,
    /** Ce a ales omul: true toată factura, false fără TVA-ul ei, null încă nimic. */
    val tvaInBaza: Boolean? = null,
    /** Suma și TVA-ul scrise chiar pe factură, în moneda ei; null dacă nu le știm. */
    val valuta: Valuta? = null, val tvaInValuta: Bani? = null,
) {
    /** Secțiunile din formular. O factură din UE se trece în amândouă, dar se plătește o singură dată. */
    val sectiuni get() = if (dinUE) "4 și 4.1" else "4"
    val textCurs get() = "${curs / 10_000}," + (curs % 10_000).toString().padStart(4, '0')
    val total get() = ValoriTVA(suma, baza, tva)
    /** Factura are TVA, iar omul nu a ales încă ce sumă trece. */
    val nehotarat get() = faraTVA != null && tvaInBaza == null
    /** Valorile care intră în formular. Cât nu a ales, cele mari. */
    val ales get() = faraTVA?.takeIf { tvaInBaza == false } ?: total
    /** Cea mai mică și cea mai mare valoare posibilă; aceeași după ce a ales. */
    internal val minim get() = faraTVA?.takeIf { nehotarat } ?: ales
    /** „129,57 lei” sau „între 107,10 și 129,57 lei”. */
    val textTVA get() = interval(minim.tva, ales.tva)

    /** Căsuțele rândului pentru una dintre cele două sume, în ordinea din formular. */
    fun casute(faraTVAulFurnizorului: Boolean): List<Casuta> {
        val v = faraTVA?.takeIf { faraTVAulFurnizorului } ?: total
        fun doua(n: Int) = "$n".padStart(2, '0')
        return listOf(Casuta("Număr document", document), Casuta("Data document", "${doua(data.zi)}/${doua(data.luna)}/${data.an}"), Casuta("Valoare în valută", v.suma.cuZecimale(',')), Casuta("Tip valută", moneda),
            Casuta("Curs valutar", textCurs, explicatie = if (moneda == "RON") null else TexteTVA.CURS), Casuta("Bază de impozitare", "${v.baza.valoare / 100}"), Casuta("TVA datorat", v.tva.cuZecimale(',')))
    }
    /** Căsuțele după alegerea omului. Cât nu a ales, cele care depind de ea nu se pot copia. */
    val casuteAlese get() = if (nehotarat) deAles(casute(false), casute(true)) else casute(tvaInBaza == false)
}

/** Tot ce ai cumpărat într-o lună de la un furnizor din UE: un singur rând în D390. */
data class FurnizorUE(val nume: String, val randuri: List<RandTVA>) {
    val areTVA get() = randuri.any { it.faraTVA != null }
    val nehotarat get() = randuri.any { it.nehotarat }
    /** Alegerea comună facturilor lui cu TVA; null dacă nu e una singură. */
    val tvaInBaza get() = randuri.filter { it.faraTVA != null }.map { it.tvaInBaza }.distinct().singleOrNull()
    val baza get() = randuri.totalDe { it.ales.baza }
    /** „617 lei” sau „între 510 și 617 lei”. */
    val textBaza get() = interval(randuri.totalDe { it.minim.baza }, baza)

    /** Căsuțele din D390, dacă toate facturile încă nealese ar avea suma cerută. */
    fun casute(faraTVAulFurnizorului: Boolean) = casute(if (faraTVAulFurnizorului) randuri.totalDe { it.minim.baza } else baza)
    private fun casute(b: Bani) = listOf(Casuta("Tip operațiune", "S"), Casuta("Țara", "de pe factură", false), Casuta("Codul de TVA al furnizorului", "de pe factură", false), Casuta("Denumire", nume), Casuta("Bază de impozitare", "${b.valoare / 100}"))
    val casuteAlese get() = if (nehotarat) deAles(casute(false), casute(true)) else casute(baza)
}

data class DeclaratieTVA(val an: Int, val luna: Int, val randuri: List<RandTVA>) {
    /** TVA-ul de plătit, cât iese și în formular. Cât omul nu a ales la toate facturile cu TVA, cel mai mare. */
    val dePlatit get() = randuri.totalDe { it.ales.tva }
    val areTVA get() = randuri.any { it.faraTVA != null }
    val nehotarat get() = randuri.any { it.nehotarat }
    /** Când o factură are deja TVA, legea și ghidul ANAF nu spun la fel: minim fără TVA-ul furnizorului, maxim cu el. null după ce omul a ales. */
    val minim get() = if (nehotarat) randuri.totalDe { it.minim.tva } else null
    val maxim get() = if (nehotarat) dePlatit else null
    /** „150 lei” sau „între 127 și 150 lei”. */
    val textSuma get() = interval(minim ?: dePlatit, dePlatit)
    /** Doar furnizorii din UE, pentru D390. */
    val randuriUE get() = randuri.filter { it.dinUE }
    /** Câte unul pentru fiecare furnizor din UE, oricum i-ar fi scris numele: litere mari, diacritice, spații. */
    val furnizoriUE get() = randuriUE.groupBy { r -> r.furnizor.simplificat.filterNot { it.isWhitespace() } }.values.map { FurnizorUE(it[0].furnizor, it) }
}

/** Ce se declară pentru serviciile cumpărate din străinătate într-o lună, fără cele stornate. */
fun Evidenta.declaratiaTVA(an: Int, luna: Int) = DeclaratieTVA(an, luna, achizitiiExterne(an, luna).map { o ->
    // Formularul primește cursul pentru o singură unitate, cu 4 zecimale. La monedele cotate la 100 de unități se trece suma în lei.
    val v = o.valuta?.takeIf { it.eBuna }; val inValuta = v != null && v.unitati == 1L; val curs = if (inValuta) v.curs else 10_000L
    fun valori(s: Bani): ValoriTVA { val baza = Bani.lei(s.ori(curs, 1_000_000).valoare); return ValoriTVA(s, baza, baza.procent(Praguri.cotaTVA)) }
    val tot = valori(if (v == null) o.suma else if (inValuta) v.suma else v.inLei)
    val fara = if (v == null) o.tvaFactura?.takeIf { it > Bani.zero && it < o.suma }?.let { o.suma - it } else o.tvaInValuta?.let { v.suma - it }?.let { if (inValuta) it else v.copy(suma = it).inLei }
    RandTVA(o.id, o.explicatie, o.document, o.ziuaFacturii, o.origine == Origine.ue, if (inValuta) v.moneda else "RON", curs, tot.suma, tot.baza, tot.tva, fara?.let(::valori), if (fara == null) null else o.tvaInBaza, v, o.tvaInValuta)
})

/** Cât nu a ales omul, căsuțele care diferă arată asta în loc de o sumă care poate fi greșită. */
private fun deAles(a: List<Casuta>, b: List<Casuta>) = a.zip(b) { x, y -> if (x == y) x else Casuta(x.nume, "alege mai sus", false) }
private fun interval(a: Bani, b: Bani) = if (a == b) "${b.scurt} lei" else "între ${a.scurt} și ${b.scurt} lei"
/** 1234,50: fără puncte la mii, ca să se poată lipi într-un formular. */
internal fun Bani.cuZecimale(semn: Char) = "${valoare / 100}$semn" + (valoare % 100).toString().padStart(2, '0')
/** Fără „,00” la sumele întregi. */
internal val Bani.scurt get() = text.removeSuffix(",00")
