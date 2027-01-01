package ro.evidentapfa.app

import ro.evidentapfa.core.*

/** TVA-ul scris de furnizor pe factură, găsit în textul citit. E doar o propunere: omul o vede și o poate șterge. */
object TvaFactura {
    /** Rândurile se refac din bucăți la fel ca în BonCitit. */
    fun dinFragmente(l: List<Fragment>, total: Bani?): Bani? { val randuri = mutableListOf<MutableList<Fragment>>()
        for (f in l.sortedBy { it.y }) { val u = randuri.lastOrNull()?.last(); if (u != null && kotlin.math.abs(u.y - f.y) < maxOf(u.inaltime, f.inaltime) * 0.6) randuri.last() += f else randuri += mutableListOf(f) }
        return dinLinii(randuri.map { r -> r.sortedBy { it.x }.joinToString(" ") { it.text } }, total) }

    private val eTVA = Regex("\\b(VAT|TVA|TAX|TAXES|MWST|IVA|BTW)\\b")
    /** Rânduri care pomenesc TVA-ul, dar au altă sumă: totaluri cu sau fără el, baza, codul firmei. */
    private val altceva = Regex("\\b(INCL|INCLUSIVE|EXCL\\w*|WITHOUT|BEFORE|FARA|CU TVA|SUB ?-?TOTAL|TAXABLE|TAX INVOICE|AMOUNT DUE|AMOUNT PAID|TOTAL DUE|DE PLATA)\\b")
    private val totalTVA = Regex("\\bTOTAL (DE )?(VAT|TVA|TAX|TAXES|TAXE)\\b|\\b(VAT|TVA|TAX) TOTAL\\b")
    private val numar = Regex("\\d[\\d.,]*\\d")

    fun dinLinii(linii: List<String>, total: Bani?): Bani? {
        if (total == null) return null; val mari = linii.map { it.simplificat }
        /** TVA-ul e cel mult 28% din ce rămâne; așa nu se ia nici totalul, nici baza de pe același rând. */
        fun suma(l: String) = numar.findAll(l).toList().asReversed().filter { ('.' in it.value || ',' in it.value) && !l.drop(it.range.last + 1).trimStart().startsWith('%') }
            .mapNotNull { Bani.citeste(it.value) }.firstOrNull { it > Bani.zero && it.valoare * 100 <= (total - it).valoare * 28 }
        val gasite = mari.indices.filter { eTVA.containsMatchIn(mari[it]) && !altceva.containsMatchIn(mari[it]) }.mapNotNull { i ->
            // Suma poate fi singură pe rândul de dedesubt.
            val s = suma(mari[i]) ?: mari.getOrNull(i + 1)?.takeIf { x -> numar.findAll(mari[i]).none { '.' in it.value || ',' in it.value } && x.count(Char::isLetter) <= 3 }?.let(::suma)
            s?.let { totalTVA.containsMatchIn(mari[i]) to it } }
        // Mai multe cote, fără un total al lor: mai bine nimic decât o sumă greșită.
        return (gasite.filter { it.first }.ifEmpty { gasite }).map { it.second }.distinct().singleOrNull()
    }
}
