package ro.evidentapfa.core

import java.util.Locale

/** Un text recunoscut pe poză; x și y cresc spre dreapta și în jos, raportate la dimensiunea imaginii. */
data class Fragment(val text: String, val x: Double, val y: Double, val inaltime: Double)

/** Majuscule fără diacritice. */
internal fun simplu(s: String): String = s.uppercase(Locale.ROOT).map {
    when (it) { 'Ă', 'Â' -> 'A'; 'Î' -> 'I'; 'Ș', 'Ş' -> 'S'; 'Ț', 'Ţ' -> 'T'; '\u00A0' -> ' '; else -> it }
}.joinToString("")
internal inline fun String.bucati(desparte: (Char) -> Boolean): List<String> {
    val r = mutableListOf<String>()
    val b = StringBuilder()
    for (c in this) if (desparte(c)) { if (b.isNotEmpty()) r += b.toString(); b.clear() } else b.append(c)
    if (b.isNotEmpty()) r += b.toString()
    return r
}
private fun cuvinte(l: String) = l.bucati { !it.isLetterOrDigit() && it != '.' }

/** Propuneri citite de pe un bon sau o factură, în română ori engleză. Utilizatorul le confirmă pe fiecare. */
data class BonCitit(
    val furnizor: String? = null, val cif: String? = null, val numar: String? = null, val total: Bani? = null, val data: Zi? = null,
    /** Moneda totalului; "RON" dacă pe document nu apare alta. */
    val moneda: String = "RON",
    val origine: Origine? = null,
) {
    companion object {
        fun dinFragmente(fragmente: List<Fragment>): BonCitit {
            val randuri = mutableListOf<MutableList<Fragment>>()
            for (f in fragmente.sortedBy { it.y }) {
                val u = randuri.lastOrNull()?.last()
                if (u != null && kotlin.math.abs(u.y - f.y) < maxOf(u.inaltime, f.inaltime) * 0.6) randuri.last() += f else randuri += mutableListOf(f)
            }
            return dinLinii(randuri.map { r -> r.sortedBy { it.x }.joinToString(" ") { it.text } })
        }

        fun dinLinii(linii: List<String>): BonCitit {
            val mari = linii.map(::simplu)
            val cif = mari.filter { "CLIENT" !in it && "CUMP" !in it }.firstNotNullOfOrNull { l ->
                l.bucati { !it.isLetterOrDigit() }.firstOrNull { (it.startsWith("RO") || listOf("CIF", "C.I.F", "CUI", "COD FISCAL").any(l::contains)) && it.length >= 6 && cifValid(it) }
            }
            // Suma de plată e cea mai sigură; altfel primul total care nu e parțial.
            val dePlata = listOf("AMOUNT DUE", "AMOUNT PAID", "TOTAL DE PLATA", "TOTAL PLATA", "TOTAL DUE", "GRAND TOTAL")
            val partial = listOf("TVA", "VAT", "SUBTOTAL", "SUB TOTAL", "SUB-TOTAL", "TOTAL TAXE", "TOTAL TAX", "EXCLUDING", "EXCL", "FARA", "WITHOUT")
            val siguri = mari.indices.filter { i -> dePlata.any { it in mari[i] } }
            val restul = mari.indices.filter { i -> "TOTAL" in mari[i] && partial.none { it in mari[i] } }
            var total: Bani? = null
            var moneda = "RON"
            for (i in siguri + restul) {
                val rand = listOf(i, i + 1).firstOrNull { it < mari.size && suma(mari[it]) != null } ?: continue
                total = suma(mari[rand])
                moneda = moneda(mari[rand]) ?: moneda(mari[i]) ?: "RON"
                break
            }
            // Data emiterii înaintea altor date (scadență, perioadă).
            val emitere = mari.filter { l -> listOf("DATE OF ISSUE", "ISSUE DATE", "INVOICE DATE", "DATE PAID", "DATA EMITERII", "DATA FACTURII").any { it in l } }
            return BonCitit(furnizor(linii, mari), cif, mari.firstNotNullOfOrNull(::numar), total, (emitere + mari).firstNotNullOfOrNull(::data), moneda, origine(mari))
        }

        private val forme = setOf("SRL", "S.R.L", "S.R.L.", "SA", "S.A", "S.A.", "PFA", "LIMITED", "LTD", "LTD.", "INC", "INC.", "LLC", "GMBH", "B.V.", "BV", "SARL", "OU", "OÜ", "CORP", "CORP.", "PBC", "UAB")
        private val antet = listOf("BON FISCAL", "INVOICE", "FACTURA", "RECEIPT", "TAX INVOICE")
        private fun furnizor(linii: List<String>, mari: List<String>): String? {
            fun curat(i: Int): String? {
                var l = linii[i]
                // Pe același rând poate începe coloana clientului.
                for (semn in listOf("BILL TO", "BILLED TO", "CLIENT", "CUMPARATOR", "BENEFICIAR")) { val p = mari[i].indexOf(semn); if (p >= 0) l = l.take(p) }
                for (e in listOf("FURNIZOR", "VANZATOR", "PRESTATOR", "EMITENT")) if (mari[i].trimStart().startsWith(e)) l = l.trimStart().drop(e.length)
                l = l.dropWhile { !it.isLetterOrDigit() }.dropLastWhile { it.isWhitespace() || it == ',' || it == ':' }
                return l.takeIf { t -> t.count { it.isLetter() } >= 4 }
            }
            val client = mari.indexOfFirst { l -> listOf("CLIENT", "CUMPARATOR", "BENEFICIAR").any(l::startsWith) }.let { if (it < 0) mari.size else it }
            for (i in 0 until client) if (cuvinte(mari[i]).any { it in forme }) curat(i)?.let { return it }
            for (i in mari.indices) if (antet.none { it in mari[i] } && ".PDF" !in mari[i]) curat(i)?.let { return it }
            return null
        }

        private val etichete = listOf("INVOICE NUMBER", "INVOICE NO", "INVOICE #", "RECEIPT NUMBER", "FACTURA NR", "FACTURA SERIA", "NR. FACTURA", "NR FACTURA", "NUMAR FACTURA", "SERIA", "BON FISCAL NR", "NR. BON", "NR BON")
        private fun numar(l: String): String? {
            for (e in etichete) {
                val p = l.indexOf(e)
                if (p < 0) continue
                val parti = mutableListOf<String>()
                for (c in l.substring(p + e.length).bucati { it == ' ' || it == ':' || it == '#' }) {
                    if (c in setOf("NR", "NR.", ".", "NO", "NO.", "NUMAR", "SERIA", "SI")) continue
                    if (parti.size == 2) break
                    parti += c
                    if (c.any { it.isDigit() }) return parti.joinToString(" ").takeIf { it.length <= 30 && data(c) == null }
                }
            }
            return null
        }

        private fun moneda(l: String): String? {
            for ((semn, cod) in listOf('€' to "EUR", '£' to "GBP", '$' to "USD")) if (semn in l) return cod
            val c = l.bucati { !it.isLetter() }.toSet()
            if ("RON" in c || "LEI" in c) return "RON"
            return listOf("EUR", "USD", "GBP", "CHF", "HUF", "PLN", "CZK", "SEK", "DKK", "NOK").firstOrNull { it in c } ?: if ("EURO" in c) "EUR" else null
        }
        private fun suma(l: String): Bani? = l.bucati { !it.isDigit() && it != ',' && it != '.' }.reversed()
            .filter { ',' in it || '.' in it }.firstNotNullOfOrNull { t -> Bani.citeste(t)?.takeIf { it > Bani.zero } }

        private val luni = listOf(listOf("JAN", "IAN"), listOf("FEB"), listOf("MAR"), listOf("APR"), listOf("MAY", "MAI"), listOf("JUN", "IUN"), listOf("JUL", "IUL"), listOf("AUG"), listOf("SEP"), listOf("OCT"), listOf("NOV", "NOI"), listOf("DEC"))
        private val numeLuni = setOf("JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE", "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER",
            "IANUARIE", "FEBRUARIE", "MARTIE", "APRILIE", "MAI", "IUNIE", "IULIE", "SEPTEMBRIE", "OCTOMBRIE", "NOIEMBRIE", "DECEMBRIE", "SEPT", "NOI")
        internal fun data(l: String): Zi? {
            fun zi(a: Int, l: Int, z: Int) = if (a in 2015..2099) Zi.sauNull(a, l, z) else null
            for (cuvant in l.bucati { !it.isDigit() && it !in "./-" }) {
                val p = cuvant.bucati { it in "./-" }
                if (p.size != 3) continue
                val (a, b, c) = p.map { it.toIntOrNull() ?: -1 }
                if (a < 0 || b < 0 || c < 0) continue
                if (p[0].length == 4) { zi(a, b, c)?.let { return it }; continue }
                val an = if (p[2].length == 2) 2000 + c else c
                // Ziua întâi, ca în România; luna întâi doar când altfel data nu există (12/23/2026).
                (zi(an, b, a) ?: zi(an, a, b))?.let { return it }
            }
            // December 23, 2026 / 23 decembrie 2026
            val c = l.bucati { !it.isLetterOrDigit() }
            for ((i, m) in c.withIndex()) {
                if (m.length != 3 && m !in numeLuni) continue
                val k = luni.indexOfFirst { m.take(3) in it }
                if (k < 0) continue
                val dupa = c.getOrNull(i + 1)?.toIntOrNull() ?: continue
                c.getOrNull(i - 1)?.toIntOrNull()?.let { z -> zi(dupa, k + 1, z)?.let { return it } }
                c.getOrNull(i + 2)?.toIntOrNull()?.let { a -> zi(a, k + 1, dupa)?.let { return it } }
            }
            return null
        }

        private val ue = setOf("AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "EL", "ES", "FI", "FR", "HR", "HU", "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PL", "PT", "SE", "SI", "SK")
        private fun origine(mari: List<String>): Origine? {
            // Doar partea furnizorului: pe factură apare și codul clientului.
            for (l in mari) if ("VAT" in l || "TVA" in l || "TAX ID" in l) for (c in cuvinte(l)) {
                if (c.length < 8 || c.drop(2).count { it.isDigit() } < 6) continue
                // EU + cifre = firmă din afara UE înregistrată la ghișeul unic.
                if (c.startsWith("EU")) return Origine.afaraUE
                if (c.take(2) in ue) return Origine.ue
            }
            return if (mari.any { l -> listOf("UNITED STATES", "UNITED KINGDOM", "SWITZERLAND").any { it in l } }) Origine.afaraUE else null
        }
    }
}

/** Cursul în zecimi de miime de leu pentru o unitate de valută. oficial = false când folosim cursul apropiat al BCE. */
data class CursBNR(val data: Zi, val curs: Long, val unitati: Long, val oficial: Boolean = true) {
    fun inLei(suma: Bani) = suma.ori(curs, 10_000 * unitati)
    val text get() = "${curs / 10_000}," + (curs % 10_000).toString().padStart(4, '0')

    companion object {
        /** Ultimul curs publicat până la zi, inclusiv, din XML-ul BNR (zilnic sau anual). */
        fun bnr(xml: String, moneda: String, pana: Zi): CursBNR? = ultimul(xml.split("<Cube date=\"").drop(1).mapNotNull { b ->
            val d = Zi.iso(b) ?: return@mapNotNull null
            val m = Regex("<Rate currency=\"$moneda\"(?: multiplier=\"(\\d+)\")?>(\\d+)\\.(\\d{4})<").find(b) ?: return@mapNotNull null
            CursBNR(d, m.groupValues[2].toLong() * 10_000 + m.groupValues[3].toLong(), m.groupValues[1].toLongOrNull() ?: 1)
        }, pana)

        /** Rezerva: XML-ul BCE dă cât valorează 1 euro în fiecare monedă. */
        fun bce(xml: String, moneda: String, pana: Zi): CursBNR? = ultimul(xml.split("<Cube time=").drop(1).mapNotNull { b ->
            val d = Zi.iso(b.drop(1)) ?: return@mapNotNull null
            fun rata(m: String): Long? = if (m == "EUR") 10_000 else Regex("currency=['\"]$m['\"] rate=['\"](\\d+)(?:\\.(\\d+))?['\"]").find(b)?.let { it.groupValues[1].toLong() * 10_000 + it.groupValues[2].padEnd(4, '0').take(4).toLong() }
            val leu = rata("RON") ?: return@mapNotNull null
            val v = rata(moneda)?.takeIf { it > 0 } ?: return@mapNotNull null
            CursBNR(d, Bani(leu).ori(10_000, v).valoare, 1, false)
        }, pana)

        private fun ultimul(c: List<CursBNR>, pana: Zi) = c.filter { it.data <= pana }.maxByOrNull { it.data }?.takeIf { pana.numar - it.data.numar <= 10 && it.unitati > 0 }
    }
}

/** Majuscule fără diacritice, pentru căutare. */
val String.simplificat get() = simplu(this)
