package ro.evidentapfa.core

/** O mișcare din extrasul bancar. Suma e negativă la plăți. */
data class LinieExtras(val data: Zi, val suma: Bani, val moneda: String, val partener: String, val detalii: String, val referinta: String) {
    val text get() = listOf(partener, detalii).filter { it.isNotEmpty() }.joinToString(" ")
}

class EroareExtras(val formatNecunoscut: Boolean) : Exception(if (formatNecunoscut)
    "Nu recunosc fișierul. În aplicația sau pe site-ul băncii, exportă extrasul ca CSV, CAMT.053 (XML) sau MT940. PDF-ul nu se poate importa." else "Fișierul nu are nicio plată sau încasare.")

/** Citește extrase CAMT.053 (XML), MT940 și CSV, oricare ar fi banca. */
object ExtrasBancar {
    fun citeste(text: String): List<LinieExtras> {
        val l = when {
            elemente(text, "Ntry").isNotEmpty() -> camt(text)
            ":61:" in text -> mt940(text)
            else -> csv(text)
        }
        if (l.isEmpty()) throw EroareExtras(false)
        return l
    }

    // CAMT.053
    private class Element(val atribute: String, val corp: String)
    /** Conținutul elementelor cu numele dat, indiferent de prefixul de namespace. */
    private fun elemente(x: String, nume: String): List<Element> {
        val r = mutableListOf<Element>()
        var i = 0
        while (true) {
            val a = x.indexOf('<', i).takeIf { it >= 0 } ?: break
            val b = x.indexOf('>', a).takeIf { it >= 0 } ?: break
            val eticheta = x.substring(a + 1, b)
            val plin = eticheta.takeWhile { !it.isWhitespace() && it != '/' }
            i = b + 1
            if ((plin != nume && !plin.endsWith(":$nume")) || eticheta.endsWith('/')) continue
            val s = x.indexOf("</$plin>", i).takeIf { it >= 0 } ?: continue
            r += Element(eticheta.drop(plin.length), x.substring(i, s))
            i = s + plin.length + 3
        }
        return r
    }
    private fun primul(x: String?, vararg cale: String): String? = cale.fold(x) { t, n -> t?.let { elemente(it, n).firstOrNull()?.corp } }
    private fun curat(s: String?): String = (s ?: "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").bucati { it.isWhitespace() }.joinToString(" ")
    private fun camt(x: String): List<LinieExtras> = elemente(x, "Ntry").mapNotNull { e ->
        val n = e.corp
        if ("PDNG" in curat(primul(n, "Sts"))) return@mapNotNull null
        val amt = elemente(n, "Amt").firstOrNull() ?: return@mapNotNull null
        val s = Bani.citeste(curat(amt.corp)) ?: return@mapNotNull null
        val d = Zi.iso(curat(primul(n, "BookgDt", "Dt") ?: primul(n, "BookgDt", "DtTm") ?: primul(n, "ValDt", "Dt"))) ?: return@mapNotNull null
        val plata = curat(primul(n, "CdtDbtInd")) == "DBIT"
        val scop = elemente(n, "Ustrd").map { curat(it.corp) } + curat(primul(n, "AddtlNtryInf"))
        LinieExtras(d, if (plata) -s else s, amt.atribute.split('"').getOrNull(1) ?: "RON", curat(primul(primul(n, "RltdPties", if (plata) "Cdtr" else "Dbtr"), "Nm")),
            scop.filter { it.isNotEmpty() }.joinToString(" "), curat(primul(n, "AcctSvcrRef") ?: primul(n, "NtryRef")))
    }

    // MT940
    private fun mt940(text: String): List<LinieExtras> {
        val campuri = mutableListOf<Pair<String, String>>()
        for (l in text.lines().filter { it.isNotEmpty() }) {
            val f = if (l[0] == ':') l.indexOf(':', 1) else -1
            if (f in 1..4) campuri += l.substring(1, f) to l.substring(f + 1)
            else if (campuri.isNotEmpty() && l[0] != '-') campuri[campuri.lastIndex] = campuri.last().let { (c, v) -> c to v + (if (c == "86") "\n" else "") + l }
        }
        val r = mutableListOf<LinieExtras>()
        var moneda = "RON"
        for ((c, v) in campuri) when (c) {
            "60F", "60M" -> if (v.length >= 10) moneda = v.drop(7).take(3)
            "61" -> {
                val z = v.take(6).takeIf { it.length == 6 && it.all(Char::isDigit) } ?: continue
                val d = Zi.sauNull(2000 + z.take(2).toInt(), z.substring(2, 4).toInt(), z.drop(4).toInt()) ?: continue
                var rest = v.drop(6)
                if (rest.take(4).all { it.isDigit() }) rest = rest.drop(4)
                // RC și RD sunt anulări, deci cu semn schimbat.
                val semn = rest.takeWhile { it.isLetter() }
                val plata = semn.startsWith("D") || semn.startsWith("RC")
                rest = rest.drop(semn.length)
                val cifre = rest.takeWhile { it.isDigit() || it == ',' }
                val s = Bani.citeste(cifre) ?: continue
                val dupa = rest.drop(cifre.length + 4)
                r += LinieExtras(d, if (plata) -s else s, moneda, "", "", curat(dupa.substringAfter("//", dupa)))
            }
            "86" -> {
                val u = r.lastOrNull()?.takeIf { it.detalii.isEmpty() } ?: continue
                r[r.lastIndex] = if ("?2" in v || "?3" in v) {
                    var nume = ""
                    var scop = ""
                    for (p in v.replace("\n", "").split('?').drop(1)) {
                        val cod = p.take(2).toIntOrNull() ?: continue
                        if (cod in 32..33) nume += p.drop(2) else if (cod in 20..29 || cod in 60..63) scop += p.drop(2)
                    }
                    u.copy(partener = curat(nume), detalii = curat(scop))
                } else u.copy(detalii = curat(v))
            }
        }
        return r
    }

    // CSV
    private fun randuriCSV(t: String, separator: Char): List<List<String>> {
        val randuri = mutableListOf<List<String>>()
        var rand = mutableListOf<String>()
        val camp = StringBuilder()
        var ghilimele = false
        var i = 0
        fun inchide() { rand += curat(camp.toString()); camp.clear() }
        while (i < t.length) {
            val c = t[i]
            if (ghilimele) {
                if (c == '"') { if (t.getOrNull(i + 1) == '"') { camp.append(c); i++ } else ghilimele = false } else camp.append(c)
            } else when (c) {
                '"' -> ghilimele = true
                separator -> inchide()
                '\n' -> { inchide(); randuri += rand; rand = mutableListOf() }
                '\r' -> Unit
                else -> camp.append(c)
            }
            i++
        }
        if (camp.isNotEmpty() || rand.isNotEmpty()) { inchide(); randuri += rand }
        return randuri
    }

    private class Coloane(cap: List<String>) {
        private val c = cap.map { s -> simplu(s).bucati { !it.isLetterOrDigit() && it != '/' }.joinToString(" ") }
        // Potrivire exactă întâi, apoi după început, în ordinea preferinței.
        private fun gaseste(vararg nume: String): Int? = nume.map { c.indexOf(it) }.firstOrNull { it >= 0 } ?: nume.map { n -> c.indexOfFirst { it.startsWith("$n ") } }.firstOrNull { it >= 0 }
        val data = gaseste("DATA TRANZACTIEI", "DATA TRANZACTIE", "DATA OPERATIUNII", "COMPLETED DATE", "DATA FINALIZARII", "DATA INREGISTRARII", "DATA PROCESARII", "DATA CONTABILA", "BOOKING DATE", "TRANSACTION DATE", "DATA", "DATE")
        val sens = gaseste("DEBIT/CREDIT", "D/C", "SENS", "CREDIT/DEBIT")
        val debit = gaseste("DEBIT", "SUMA DEBIT", "PLATI", "VALOARE DEBIT")
        val credit = gaseste("CREDIT", "SUMA CREDIT", "INCASARI", "VALOARE CREDIT")
        val suma = gaseste("SUMA", "AMOUNT", "SUMA TRANZACTIEI", "SUMA TRANZACTIE", "VALOARE", "VALOAREA")
        val moneda = gaseste("MONEDA", "VALUTA", "CURRENCY", "DEVIZA")
        val partener = gaseste("NUME PARTENER", "PARTENER", "BENEFICIAR/ORDONATOR", "NUME BENEFICIAR/ORDONATOR", "NUME BENEFICIAR", "BENEFICIAR", "CONTRAPARTIDA", "NUME CONTRAPARTIDA", "COUNTERPARTY", "NUME", "PAYEE")
        val detalii = gaseste("DESCRIERE", "DETALII TRANZACTIE", "DETALII", "EXPLICATII", "DESCRIPTION", "DETAILS", "REFERINTA PLATII")
        val referinta = gaseste("REFERINTA", "REFERINTA TRANZACTIEI", "NR REFERINTA", "NUMAR REFERINTA", "REFERENCE", "TRANSACTION ID", "ID TRANZACTIE", "ID")
        val stare = gaseste("STATE", "STARE", "STATUS")
        val comision = gaseste("FEE", "COMISION")
        val valide get() = data != null && (suma != null || (debit != null && credit != null))
    }
    /** Sumă cu semn, în oricare scriere: -1.234,56 / 1,234.56 / 1 234,56 RON. */
    private fun suma(s: String): Bani? {
        val minus = '-' in s || '−' in s || (s.startsWith("(") && s.endsWith(")"))
        val b = Bani.citeste(s.filter { it in '0'..'9' || it == ',' || it == '.' }) ?: return null
        return if (minus) -b else b
    }
    private fun csv(text: String): List<LinieExtras> {
        for (separator in charArrayOf(';', ',', '\t', '|')) {
            val r = randuriCSV(text.removePrefix("\uFEFF"), separator)
            // Multe bănci pun înaintea tabelului numele, IBAN-ul și perioada.
            val k = r.take(40).indexOfFirst { it.size >= 3 && Coloane(it).valide }
            if (k < 0) continue
            val c = Coloane(r[k])
            val l = mutableListOf<LinieExtras>()
            for (x in r.drop(k + 1)) {
                fun v(i: Int?) = i?.let { x.getOrNull(it) } ?: ""
                val d = BonCitit.data(simplu(v(c.data))) ?: continue
                val stare = simplu(v(c.stare))
                if (listOf("PENDING", "DECLINED", "REVERTED", "FAILED", "IN ASTEPTARE", "RESPINS").any { it in stare }) continue
                val s = if (c.debit != null && c.credit != null) (suma(v(c.credit)) ?: Bani.zero).abs - (suma(v(c.debit)) ?: Bani.zero).abs else {
                    val a = suma(v(c.suma)) ?: continue
                    if (c.sens != null && simplu(v(c.sens)).startsWith("D")) -a.abs else a
                }
                val m = v(c.moneda).ifEmpty { "RON" }.uppercase()
                if (s != Bani.zero) l += LinieExtras(d, s, m, v(c.partener), v(c.detalii), v(c.referinta))
                // Unele bănci trec comisionul pe același rând cu plata.
                if (c.debit == null) suma(v(c.comision))?.takeIf { it != Bani.zero }?.let { l += LinieExtras(d, -it.abs, m, "", "Comision bancar", v(c.referinta)) }
            }
            return l
        }
        throw EroareExtras(true)
    }
}

/** O mișcare din extras, cu ce credem că este. Utilizatorul confirmă sau schimbă. */
data class PropunereExtras(
    val id: String, val linie: LinieExtras, val stare: Stare, val categorie: Categorie = Categorie.altele, val origine: Origine = Origine.romania, val esteVenit: Boolean = true,
    /** Știm ce e (regulă clară sau același partener ca data trecută), deci poate fi bifată din start. */
    val sigura: Boolean = false,
    /** Partea folosită în activitate, la categoriile care o cer. */
    val procent: Int = 100,
    /** Factura din Oblio plătită prin încasarea asta. */
    val factura: FacturaDeIncasat? = null,
) {
    /** Intră în registru cu numărul facturii și se marchează încasată în Oblio. */
    val seLeaga get() = factura != null && !estePlata && esteVenit && linie.suma <= factura.rest
    enum class Stare { noua, inRegistru, seamana, lunaInchisa, valuta }
    val estePlata get() = linie.suma < Bani.zero
    val sePoateAlege get() = stare == Stare.noua || stare == Stare.seamana
    val nume get() = linie.partener.ifEmpty { linie.detalii.take(60).ifEmpty { "Fără detalii" } }
}

object ReguliExtras {
    private class Regula(val categorie: Categorie, val origine: Origine, vararg val semne: String)
    private val cunoscute = listOf(
        Regula(Categorie.taxePlatite, Origine.romania, "TREZORER", "ANAF", "BUGETUL DE STAT", "CONTUL UNIC", "GHISEUL"),
        Regula(Categorie.comisioane, Origine.romania, "COMISION", "TAXA ADMINISTRARE", "ADMINISTRARE CONT", "ABONAMENT CONT", "COST SMS"),
        Regula(Categorie.retragere, Origine.romania, "RETRAGERE NUMERAR", "RETRAGERE ATM", "ATM", "CASH WITHDRAWAL"),
        Regula(Categorie.auto, Origine.romania, "OMV", "PETROM", "LUKOIL", "ROMPETROL", "MOL ROMANIA", "SOCAR"),
        Regula(Categorie.telefon, Origine.romania, "ORANGE", "VODAFONE", "DIGI", "RCS RDS", "RCS & RDS", "TELEKOM"),
        Regula(Categorie.utilitati, Origine.romania, "ELECTRICA", "ENGIE", "E.ON", "HIDROELECTRICA", "PPC ENERGIE"),
        Regula(Categorie.publicitate, Origine.ue, "GOOGLE ADS", "FACEBK", "META PLATFORMS", "FACEBOOK"),
        Regula(Categorie.software, Origine.ue, "ANTHROPIC", "CLAUDE.AI", "OPENAI", "GOOGLE WORKSPACE", "GOOGLE CLOUD", "ADOBE", "MICROSOFT"),
        Regula(Categorie.software, Origine.afaraUE, "GITHUB", "VERCEL", "SUPABASE"),
        Regula(Categorie.software, Origine.romania, "OBLIO", "SMARTBILL"),
        Regula(Categorie.deplasari, Origine.romania, "CFR CALATORI", "TAROM", "STB", "METROREX"),
    )
    private fun potrivire(text: String): Regula? {
        val cuvinte = " " + simplu(text).bucati { !it.isLetterOrDigit() && it != '.' && it != '&' }.joinToString(" ")
        // La început de cuvânt, ca „ATM” să nu se potrivească în interiorul altuia.
        return cunoscute.firstOrNull { r -> r.semne.any { " $it" in cuvinte } }
    }
    private val formeJuridice = setOf("SRL", "SA", "PFA", "II", "IF", "S", "R", "L", "A", "SC", "LTD", "LIMITED")
    internal fun cheieNume(s: String) = simplu(s).bucati { !it.isLetterOrDigit() }.filter { it !in formeJuridice }.joinToString(" ")

    fun propuneri(linii: List<LinieExtras>, e: Evidenta, deIncasat: List<FacturaDeIncasat> = emptyList()): List<PropunereExtras> {
        val platite = mutableSetOf<String>()
        val ops = e.registru.operatiuni.filter { it.storneaza == null && !e.registru.esteStornata(it.id) }
        val titular = cheieNume(e.nume).split(' ').filter { it.isNotEmpty() }.toSet()
        val folosite = mutableSetOf<Int>()
        val aparitii = mutableMapOf<String, Int>()
        val cuId = linii.sortedWith(compareBy({ it.data }, { it.text }, { it.suma })).map { l ->
            val baza = "banca:${l.data.iso}:${l.suma.valoare}:" + amprenta(l.referinta.ifEmpty { l.text })
            val n = aparitii.merge(baza, 1, Int::plus)!!
            (if (n == 1) baza else "$baza#$n") to l
        }
        val actuale = cuId.map { it.first }.toSet(); val scriseDeMana = ops.filter { it.sursa == null }.map { Triple(it, numarul(it.document), cheieNume(it.explicatie)) }
        return cuId.map { (id, l) ->
            val plata = l.suma < Bani.zero
            val nume = cheieNume(l.partener.ifEmpty { l.detalii })
            /** Scrisă deja de mână, cu ziua facturii, iar banca a plătit-o mai târziu. */
            val scrisa = { val parti = cuvinte(l.detalii + " " + l.referinta)
                scriseDeMana.filter { (o, nr, cine) -> val z = l.data.numar - o.data.numar; o.fel.esteIncasare != plata && o.suma == l.suma.abs && o.id !in folosite &&
                    (nr != null && kotlin.math.abs(z) <= 366 && nr in parti || plata && z in -5..31 && nume.length >= 3 && cine == nume) }.minByOrNull { kotlin.math.abs(it.first.data.numar - l.data.numar) }?.first }
            val asemanatoare = { ops.filter { it.fel.esteIncasare != plata && it.suma == l.suma.abs && it.id !in folosite && it.sursa !in actuale && kotlin.math.abs(it.data.numar - l.data.numar) <= 5 }.minByOrNull { kotlin.math.abs(it.data.numar - l.data.numar) } }
            val existenta = ops.firstOrNull { it.sursa == id }
            val stare = when {
                existenta != null -> { folosite += existenta.id; PropunereExtras.Stare.inRegistru }
                l.moneda != "RON" && l.moneda != "LEI" -> PropunereExtras.Stare.valuta
                e.registru.esteInchisa(l.data.an, l.data.luna) -> PropunereExtras.Stare.lunaInchisa
                else -> (scrisa() ?: asemanatoare())?.let { folosite += it.id; PropunereExtras.Stare.seamana } ?: PropunereExtras.Stare.noua
            }
            // Ce a ales utilizatorul data trecută pentru același partener bate orice regulă.
            val trecut = if (nume.length < 3) null else ops.lastOrNull { it.fel.esteIncasare != plata && cheieNume(it.explicatie) == nume }
            val propriu = titular.size >= 2 && cheieNume(l.partener).split(' ').toSet().containsAll(titular)
            val p = PropunereExtras(id, l, stare)
            val regula = if (plata) potrivire(l.text) else null
            val factura = if (stare == PropunereExtras.Stare.noua) PotrivireFacturi.gaseste(l, deIncasat, platite) else null
            when {
                factura != null -> { platite += factura.id; p.copy(sigura = true, factura = factura) }
                trecut != null -> p.copy(categorie = trecut.categorie ?: Categorie.altele, origine = trecut.origine, esteVenit = trecut.fel != FelOperatiune.IncasareNeimpozabila, sigura = true,
                    procent = ((trecut.fel as? FelOperatiune.Cheltuiala)?.deducere as? Deducere.ParteActivitate)?.procent ?: 100)
                propriu -> p.copy(categorie = Categorie.retragere, esteVenit = false, sigura = true)
                regula != null -> p.copy(categorie = regula.categorie, origine = regula.origine, sigura = true)
                else -> p
            }
        }
    }

    /** Numărul unui document, doar litere și cifre; null dacă e prea scurt ca să îl recunoști într-un text. */
    private fun numarul(document: String) = simplu(document).filter { it.isLetterOrDigit() }.takeIf { n -> n.length >= 3 && n.any { it.isDigit() } }
    /** Cuvintele unui text, singure și lipite câte două sau trei: „factura FF 77” îl are și pe „FF77”. */
    private fun cuvinte(s: String): Set<String> { val b = simplu(s).bucati { !it.isLetterOrDigit() }; return b.indices.flatMap { i -> (1..3).filter { i + it <= b.size }.map { b.subList(i, i + it).joinToString("") } }.toSet() }
    /** FNV-1a: aceeași cheie ca pe iPhone. */
    internal fun amprenta(s: String): String = simplu(s).encodeToByteArray().fold(0xcbf29ce484222325uL) { h, b -> (h xor b.toUByte().toULong()) * 0x100000001b3uL }.toString(36)
}

/** Scrie în registru mișcările alese. Dacă una nu se poate scrie, evidența rămâne neschimbată. */
fun Evidenta.importaExtras(alese: List<PropunereExtras>): Evidenta = alese.filter { it.sePoateAlege }.fold(this) { e, p ->
    if (e.areSursa(p.id)) return@fold e
    val l = p.linie
    val doc = "Extras %02d.%d".format(java.util.Locale.ROOT, l.data.luna, l.data.an)
    if (p.estePlata) e.plata(l.data, doc, p.nume, l.suma.abs, Mod.banca, p.categorie, if (p.categorie.cereProcent) p.procent else 100, origine = p.origine, sursa = p.id).first
    else if (p.seLeaga) e.incasare(l.data, p.factura!!.document, p.factura.client.ifEmpty { p.nume }, l.suma, Mod.banca, true, p.id).first
    else e.incasare(l.data, doc, p.nume, l.suma.abs, Mod.banca, p.esteVenit, p.id).first
}

/** Plată adusă din extras, pentru care trebuie și factura ca să fie cheltuială. */
val Operatiune.cereFactura get() = !fel.esteIncasare && storneaza == null && sursa?.startsWith("banca:") == true && document.startsWith("Extras ") &&
    categorie !in setOf(Categorie.comisioane, Categorie.taxePlatite, Categorie.retragere, Categorie.amenzi)
