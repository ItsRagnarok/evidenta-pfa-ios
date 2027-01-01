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
    /** TVA-ul pus de furnizor, în moneda totalului; null dacă nu e clar. Se folosește doar la furnizorii din străinătate. */
    val tva: Bani? = null,
    /** Ziua plății, când scrie pe document: „Achitată la 2027-01-01”. Registrul se ține după ea, nu după data facturii. */
    val platita: Zi? = null,
    /** Pe document scrie doar data facturii; ziua plății o știe omul. */
    val ziuaPlatiiLipseste: Boolean = false,
    /** Cumpărătorul e trecut cu CNP, nu cu CUI: factura e a persoanei, nu a activității. */
    val peCNP: Boolean = false,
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
            // „Total (incl. VAT)” e chiar totalul, nu TVA-ul, dar numai cu suma lângă el: singur, e capul unui tabel. „TOTAL TVA” e doar TVA-ul. Pe rând poate scrie și cât e TVA-ul, deci ia suma cea mai mare.
            val cuTVA = mari.indices.filter { i -> val c = litere(mari[i]); sume(mari[i]).any { it > Bani.zero } && !totalDeTVA(mari[i]) && "TOTAL" in c && c.any { it in cuvinteTVA } && (c.any { it in inclus } || "CU TVA" in mari[i]) && (partial - listOf("TVA", "VAT")).none { it in mari[i] } }
            val restul = mari.indices.filter { i -> "TOTAL" in mari[i] && partial.none { it in mari[i] } }
            var total: Bani? = null
            var moneda = "RON"
            var unde = -1
            for (i in siguri + restul) {
                val rand = listOf(i, i + 1).firstOrNull { it < mari.size && suma(mari[it]) != null } ?: continue
                total = suma(mari[rand])
                moneda = moneda(mari[rand]) ?: moneda(mari[i]) ?: "RON"
                unde = i
                break
            }
            // Totalul obișnuit are întâietate. Cel cu TVA contează doar când lipsește sau când stă sub un total mai mic, fără TVA. „TVA inclus în total 21,00” e TVA-ul.
            if (unde !in siguri) cuTVA.firstOrNull { i -> litere(mari[i]).first() !in cuvinteTVA && (total.let { it == null || i > unde && sume(mari[i]).max() > it }) }?.let { i -> total = sume(mari[i]).max(); moneda = moneda(mari[i]) ?: "RON" }
            // Data emiterii înaintea altor date (scadență, perioadă).
            val emitere = mari.filter { l -> listOf("DATE OF ISSUE", "ISSUE DATE", "INVOICE DATE", "DATE PAID", "DATA EMITERII", "DATA FACTURII", "EMISA LA", "EMIS LA").any { it in l } }
            val cuvinteDoc = mari.flatMap { l -> l.bucati { !it.isLetterOrDigit() } }
            val data = (emitere + mari).firstNotNullOfOrNull(::data); val platita = mari.indices.firstNotNullOfOrNull { platitaLa(mari, it) }
            return BonCitit(furnizor(linii, mari), cif, mari.firstNotNullOfOrNull(::numar) ?: mari.firstNotNullOfOrNull(::numarDinTitlu), total, data, moneda, origine(mari), total?.let { tva(mari, it, moneda) },
                platita, data != null && platita == null && mari.none { l -> listOf("BON FISCAL", "RECEIPT", "NUMERAR", "ORA:").any { it in l } },
                // Codul de sub „CNP” are 13 cifre; un al doilea CUI valid pe document e al cumpărătorului.
                mari.any { "CNP" in it } && cuvinteDoc.any { w -> w.length == 13 && w.all { it in '0'..'9' } } && cuvinteDoc.filter { it.length in 6..12 && cifValid(it) && (it.startsWith("RO") || it == cif) }.map { it.removePrefix("RO") }.toSet().size <= 1)
        }

        private fun litere(l: String) = l.bucati { !it.isLetter() }
        private val cuvinteTVA = setOf("VAT", "TVA", "TAX", "TAXES", "MWST", "UST", "IVA", "BTW", "GST")
        /** Cuvântul de taxă vine imediat după TOTAL: „TOTAL TVA INCLUS 21,00”. */
        private fun totalDeTVA(l: String) = l.split("TOTAL").drop(1).any { r -> r.trimStart().takeWhile { it.isLetter() } in cuvinteTVA }
        private val inclus = setOf("INCL", "INC", "INCLUDES", "INCLUDING", "INCLUDED", "INCLUSIVE", "INKL", "INCLUS")
        /** Rânduri care pomenesc TVA-ul, dar au altă sumă sau un număr: baza, codul firmei, titlul facturii. */
        private val altceva = setOf("EXCL", "EXCLUDING", "EXCLUSIVE", "EX", "WITHOUT", "BEFORE", "FARA", "CU", "SUBTOTAL", "SUB", "TAXABLE", "BASE", "BAZA", "EXEMPT", "INVOICE", "DATE", "ID", "IDNR", "NUMBER", "NO", "NR", "REG", "REGISTRATION", "COD")
        /** Sumele cu zecimale de pe un rând, de la dreapta la stânga, fără procente și fără baza din „21% on €100.00”. */
        private fun sume(l: String): List<Bani> {
            val r = mutableListOf<Bani>(); var i = 0
            while (i < l.length) {
                if (l[i] !in '0'..'9') { i++; continue }
                var j = i; while (j < l.length && (l[j] in '0'..'9' || l[j] == '.' || l[j] == ',')) j++
                val t = l.substring(i, j).trimEnd('.', ',')
                if (('.' in t || ',' in t) && !l.substring(j).trimStart().startsWith("%") && !l.take(i).trimEnd { !it.isLetterOrDigit() }.endsWith(" ON")) Bani.citeste(t)?.let { r += it }
                i = j
            }
            return r.reversed()
        }
        /** Doar când e clar: o singură sumă, de cel mult 27% din preț, cea mai mare cotă din UE. Altfel o scrie omul. */
        private fun tva(mari: List<String>, total: Bani, moneda: String): Bani? {
            if (mari.any { l -> val c = litere(l).joinToString(" "); "REVERSE CHARGE" in c || "TAXARE INVERSA" in c }) return null
            fun buna(l: String) = sume(l).firstOrNull { it > Bani.zero && it.valoare * 100 <= (total - it).valoare * 27 + 100 }
            val semne = mapOf("EUR" to "€", "GBP" to "£", "USD" to "$")
            fun altaMoneda(l: String) = moneda(l).let { it != null && it != moneda } && moneda !in litere(l) && semne[moneda]?.let { it in l } != true
            val gasite = mari.indices.mapNotNull { i ->
                val c = litere(mari[i]); val k = c.indexOfFirst { it in cuvinteTVA }
                // „VAT included 21.00” și „Includes VAT of 21.00” spun TVA-ul; „Hosting incl. VAT 12.10” spune un preț.
                if (k < 0 || c.any { it in altceva } || c.any { it in inclus } && k != 0 && !(k == 1 && c[0] in inclus)) return@mapNotNull null
                // Uneori suma e singură, pe rândul de dedesubt.
                val l = if (sume(mari[i]).isEmpty() && i + 1 < mari.size && mari[i + 1].count { it.isLetter() } <= 3) mari[i + 1] else mari[i]
                if (altaMoneda(l) || altaMoneda(mari[i])) null else buna(l)?.let { ("TOTAL" in c) to it }
            }
            // Mai multe cote, fără un total al lor: mai bine nimic decât o sumă greșită.
            return gasite.filter { it.first }.ifEmpty { gasite }.map { it.second }.distinct().singleOrNull()
        }

        private val forme = setOf("SRL", "S.R.L", "S.R.L.", "SA", "S.A", "S.A.", "PFA", "LIMITED", "LTD", "LTD.", "INC", "INC.", "LLC", "GMBH", "B.V.", "BV", "SARL", "OU", "OÜ", "CORP", "CORP.", "PBC", "UAB")
        private val antet = listOf("BON FISCAL", "INVOICE", "FACTURA", "RECEIPT", "TAX INVOICE")
        private fun furnizor(linii: List<String>, mari: List<String>): String? {
            fun curat(i: Int): String? {
                var l = linii[i]
                // Pe același rând poate începe coloana clientului.
                for (semn in listOf("BILL TO", "BILLED TO", "CLIENT", "CUMPARATOR", "BENEFICIAR")) { val p = mari[i].indexOf(semn); if (p >= 0) l = l.take(p) }
                for (e in listOf("FURNIZOR", "VANZATOR", "PRESTATOR", "EMITENT")) if (mari[i].trimStart().startsWith(e)) l = l.trimStart().drop(e.length)
                // După forma firmei începe altceva, de obicei numele clientului, din coloana de alături.
                val c = l.split(" ").filter { it.isNotEmpty() }
                val k = c.indices.firstOrNull { k -> k + 1 < c.size && simplu(c[k]).trim(',', ';') in forme && c.take(k).sumOf { x -> x.count { it.isLetter() } } >= 3 }
                if (k != null) l = c.take(k + 1).joinToString(" ")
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

        /** „FACTURĂ FF-431893” sau „INVOICE #2211”: numărul stă chiar lângă titlu, fără „nr.”. */
        private fun numarDinTitlu(l: String): String? {
            fun cifre(x: String) = x.count { it in '0'..'9' }
            for (titlu in listOf("FACTURA FISCALA", "FACTURA", "INVOICE")) {
                val p = l.indexOf(titlu); if (p < 0) continue
                val c = l.substring(p + titlu.length).bucati { it in " :#" }; val a = c.firstOrNull() ?: continue
                if (cifre(a) >= 3 && a.length <= 30 && ',' !in a && '.' !in a && data(a) == null) return a
                if (c.size > 1 && a.length <= 4 && a.all { it.isLetter() } && a !in setOf("FOR", "PE", "DIN", "LA", "DE", "TO", "OF", "FROM", "DATE", "AN", "DATA") && luni.none { a.take(3) in it } && cifre(c[1]) >= 3 && cifre(c[1]) == c[1].length) return a + " " + c[1]
            }
            return null
        }
        private val etichetePlata = listOf("ACHITATA LA", "ACHITAT LA", "ACHITATA IN", "ACHITAT IN", "ACHITATA PE", "ACHITAT PE", "PLATITA LA", "PLATIT LA", "PLATITA IN", "PLATIT IN", "PLATITA PE", "PLATIT PE", "DATA PLATII", "DATA ACHITARII", "DATE PAID", "PAID ON", "PAYMENT DATE")
        private fun platitaLa(mari: List<String>, i: Int): Zi? {
            val l = mari[i]
            for (e in etichetePlata) {
                val p = l.indexOf(e); if (p < 0) continue
                // „De achitat la” și „Neachitată la” spun termenul, nu plata.
                val c = l.take(p); if (c.lastOrNull()?.isLetter() == true || c.bucati { !it.isLetter() }.lastOrNull() in setOf("DE", "NU")) continue
                val rest = l.substring(p + e.length); data(rest)?.let { return it }
                if (rest.none { it.isDigit() } && i + 1 < mari.size && mari[i + 1].count { it.isLetter() } <= 9) data(mari[i + 1])?.let { return it }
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
