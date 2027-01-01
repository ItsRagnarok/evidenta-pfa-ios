package web

import kotlinx.browser.window
import ro.evidentapfa.core.*

// D301 și D390 pe înțelesul omului: cât plătești, ce scrii în fiecare căsuță și cum depui.

private external fun encodeURIComponent(s: String): String
/** PDF-ul de la ANAF, direct. Serverul găsește versiunea de acum. */
fun formularANAF(n: String) = "${window.location.origin}/api/formular/$n"
/** Legăturile din explicații spre tabelul unui formular duc direct la PDF. */
val LinkGhid.spre get() = Regex("/Declaratii_R/(\\d{3})\\.html$").find(adresa)?.let { formularANAF(it.groupValues[1]) } ?: adresa
private val GUVERNARE = LinkGhid("e-guvernare.ro", "https://www.e-guvernare.ro")

/** Un rând care se deschide la apăsare. */
fun Fel.plia(titlu: String, sub: String? = null, suma: String? = null, deschis: Boolean = false, simbol: String? = null, cheie: String? = null, f: Fel.() -> Unit) = e("details", "plia", "open" to if (deschis) "" else null, cheie = cheie) {
    e("summary") { if (simbol != null) e("span", "patrat mic3") { simbol(simbol) }; div("text") { t("b", null, titlu); if (sub != null) t("small", null, sub) }; if (suma != null) t("b", "nr2", suma); simbol("chevron_right", "s mic sters") }
    div("pliat", f = f)
}

class FormularTVA(private val t: Termen) {
    private val e get() = S.evidenta!!
    private val la = t.lunaDeclarata
    private val ue = t.fel == Termen.Fel.d390
    private val nr = if (ue) "390" else "301"
    val pentru = "Pentru ${Zi.luni[la.second - 1]} ${la.first}"
    private val pana = "până pe ${t.data.zi} ${Zi.luni[t.data.luna - 1]}"
    private var copiat: String? = null
    /** Plățile la care omul a ales suma fără TVA-ul furnizorului. */
    private var fara = emptySet<Int>()
    private val d get() = e.declaratiaTVA(la.first, la.second)

    /** O factură în D301; în D390 tot ce ai luat de la un furnizor, la un loc. */
    private class Grup(val randuri: List<RandTVA>) { val r = randuri.first(); val areTVA = randuri.any { it.faraTVA != null }; val cheie = "r${r.operatiune}"
        fun baza(fara: Boolean) = randuri.totalDe { if (fara) it.faraTVA?.baza ?: it.baza else it.baza } }
    private fun grupe(d: DeclaratieTVA) = if (ue) d.randuriUE.groupBy { it.furnizor.simplificat.trim() }.values.map(::Grup) else d.randuri.map { Grup(listOf(it)) }
    private fun casute(g: Grup, f: Boolean) = if (!ue) g.r.casute(f).map { it.nume to it.valoare } else listOf("Tip" to "S", "Țara și codul de TVA" to DE_PE_FACTURA, "Denumire" to g.r.furnizor, "Bază impozabilă" to "${g.baza(f).valoare / 100}")

    fun Fel.suma() { val d = d; val g = grupe(d); val (mic, mare) = g.totalDe { it.baza(true) } to g.totalDe { it.baza(false) }
        e("section", "bloc oranj deplata") {
            t("b", null, if (ue) "De declarat" else "De plătit"); t("b", "sumamare m34", if (!ue) d.textSuma else if (mic == mare) "${mare.lei} lei" else "între ${mic.lei} și ${mare.lei} lei"); t("span", null, pana)
            t("p", null, if (ue) "Ce ai cumpărat din UE. Aici nu plătești nimic." else "TVA pentru ce ai cumpărat din străinătate.")
        } }

    fun Fel.valorile() = cart("Ce scrii în formular", "valori3") { val g = grupe(d)
        for (x in g) { val f = x.r.operatiune in fara
            plia(x.r.furnizor, if (ue) numarat(x.randuri.size, "O factură", "facturi") else "Secțiunea ${x.r.sectiuni}", if (ue) "${x.baza(f).lei} lei" else "${(if (f) x.r.faraTVA!!.tva else x.r.tva).text} lei", deschis = pc && g.size == 1, cheie = x.cheie) {
                if (!ue && x.r.dinUE) t("p", null, "Aceleași valori în 4 și în 4.1. Plătești o singură dată.")
                if (x.areTVA) { segmente(f, listOf(false to "Totalul facturii", true to "Fără TVA-ul ei"), "Suma din formular") { v -> fara = if (v) fara + x.r.operatiune else fara - x.r.operatiune }; if (ue) t("p", null, "Alege la fel ca în D301.") }
                deCopiat(x, casute(x, f))
                x.randuri.singleOrNull()?.takeIf { e.registru.sePoateModifica(it.operatiune) }?.let { bt("Corectează plata", "edit", "g", "adauga/${it.operatiune}") }
            }
        }
    }
    private fun Fel.deCopiat(g: Grup, l: List<Pair<String, String>>) { fun ia(n: String, v: String) { copiaza(n, v); copiat = g.cheie + n }
        if (!pc) for ((n, v) in l) { val ales = copiat == g.cheie + n
            if (v == DE_PE_FACTURA) div("rt copie") { t("span", "text", n); t("span", "sters", v) }
            else e("button", "rt copie" + if (ales) " ales4" else "", "type" to "button", "aria-label" to "Copiază $n, $v") { t("span", "text", n); t("b", "nr2", v); simbol(if (ales) "check" else "content_copy"); apasa { ia(n, v) } } }
        else tabel("Valorile pentru ${g.r.furnizor}", listOf(Col("Căsuța din formular", 50), Col("Valoare", 36, true), Col("", 14, true))) { for ((n, v) in l) { val ales = copiat == g.cheie + n
            if (v == DE_PE_FACTURA) rd(n) { nume(n); cd(v, "sters"); cel { } } else rd(n, if (ales) "ales" else null, { ia(n, v) }) { nume(n); cd(v, "g mare4"); cel("d") { ib(if (ales) "check" else "content_copy", "Copiază $n") { ia(n, v) } } } } }
    }

    /** Pe telefon omul își trimite totul pe calculator; pe calculator deschide direct formularul. */
    fun Fel.pasii() { val p = t.pasi(e)
        cart("Cum depui", "depui", dreapta = { et("${pasiFacuti(t.cheie, p.size)} din ${p.size}", "b") }) { pasiBifati(t.cheie, p)
            div("butoane2") {
                if (pc) { bt("Deschide formularul $nr", "open_in_new", "p", formularANAF(nr)); bt(GUVERNARE.titlu, "open_in_new", "s", GUVERNARE.adresa) }
                else { bt("Trimite-mi pe email", "send", "p", "mailto:${encodeURIComponent(S.cont!!.email)}?subject=${encodeURIComponent("D$nr, ${pentru.lowercase()}")}&body=${encodeURIComponent(rezumat().replace("\n", "\r\n"))}")
                    if (window.navigator.asDynamic().share != null) bt("Partajează", "share", "s") { val o: dynamic = js("({})"); o.title = "D$nr"; o.text = rezumat(); window.navigator.asDynamic().share(o).catch { _: dynamic -> } } }
            } } }

    fun Fel.cazuri() { val d = d
        if (d.randuriUE.isNotEmpty()) cart(null, "pliere") { plia("Nu ai cod special de TVA?", "Îl ceri cu formularul 700", simbol = "help_outline") {
            t("p", null, "Îți trebuie la cumpărături din UE. Nu te face plătitor de TVA. E valabil din ziua în care îl ceri."); pasi(PASI_700)
            div("butoane2") { bt("Deschide formularul 700", "open_in_new", "s", formularANAF("700")) } } }
        val cu = d.randuri.filter { it.faraTVA != null }; if (!ue && cu.isNotEmpty()) cart(null, "pliere") { plia("Factura are deja TVA", "Întreabă ANAF ce sumă treci", simbol = "info") {
            t.nota?.let { t("p", null, it) }
            div("butoane2 plin2") {
                bt("Copiază întrebarea pentru ANAF", "content_copy") { copiaza("Întrebarea", e.intrebareANAF(la.first, la.second)!!) }
                for (r in cu) bt(if (cu.size == 1) "Copiază mesajul pentru furnizor" else "Copiază mesajul pentru ${r.furnizor}", "content_copy") { copiaza("Mesajul", e.mesajFurnizor(r)!!) }
            }
            if (cu.any { it.dinUE }) t("p", null, "În mesajul pentru furnizor scrii tu codul special de TVA.") } }
    }

    /** Tot ce îi trebuie omului pe calculator, ca text. */
    fun rezumat(): String { val d = d; val g = grupe(d)
        return (listOf("D$nr, ${pentru.lowercase()}", if (ue) "De depus $pana. Nu plătești nimic." else "De plătit ${d.textSuma}, $pana.", "", "Formularul, de deschis în Adobe Reader:", formularANAF(nr), "Se trimite pe:", GUVERNARE.adresa) +
            g.flatMap { x -> listOf("", x.r.furnizor + if (ue) "" else ", secțiunea ${x.r.sectiuni}") + (if (x.areTVA) listOf("Cu totalul facturii:") else emptyList()) + casute(x, false).map { "${it.first}: ${it.second}" } +
                (if (x.areTVA) listOf("Sau fără TVA-ul ei:") + casute(x, true).filter { it !in casute(x, false) }.map { "${it.first}: ${it.second}" } else emptyList()) }).joinToString("\n") }

    private companion object {
        const val DE_PE_FACTURA = "de pe factură"
        // Surse: instrucțiunile formularului 700 din OPANAF 15/2026; Codul fiscal, art. 317.
        val PASI_700 = listOf(
            "Pe calculator, deschide formularul 700 în Adobe Reader.",
            "Alege „Declarație de mențiuni”. Ești la Registrul Comerțului? La declarația depusă inițial alege 070.",
            "La Secțiunea B, Subsecțiunea VI, bifează punctul 1 litera a), apoi căsuța 3 de la 1.23.1. Nu completa Subsecțiunea I.",
            "Lasă gol codul de TVA. Semnează și trimite pe e-guvernare.ro.")
    }
}

/**
 * TVA-ul pus de un furnizor din străinătate, citit din rândul „VAT” sau „Tax” al facturii, în moneda ei.
 * Doar când e clar: o singură sumă, de cel mult 27% din preț. Altfel îl scrie omul.
 */
fun tvaDePeFactura(fragmente: List<Fragment>, total: Bani): Bani? {
    val randuri = mutableListOf<MutableList<Fragment>>()
    for (f in fragmente.sortedBy { it.y }) { val u = randuri.lastOrNull()?.last(); if (u != null && kotlin.math.abs(u.y - f.y) < maxOf(u.inaltime, f.inaltime) * .6) randuri.last() += f else randuri += mutableListOf(f) }
    val eticheta = Regex("(^|[^A-Z])(VAT|TVA|GST|TAX|MWST|UST|IVA|BTW)([^A-Z]|$)"); val suma = Regex("\\d[\\d.,]*[.,]\\d{2}(?![\\d.,]|\\s*%)")
    val altceva = listOf("EXCL", "INCL", "WITHOUT", "BEFORE", "FARA", "SUBTOTAL", "SUB-TOTAL", "REVERSE", "TAX INVOICE", "TAX ID", "VAT ID", "VAT NO", "NUMBER", "REGISTRATION")
    val gasite = randuri.map { r -> r.sortedBy { it.x }.joinToString(" ") { it.text }.simplificat }.filter { l -> eticheta.containsMatchIn(l) && altceva.none { it in l } }
        .mapNotNull { l -> suma.findAll(l).lastOrNull()?.let { Bani.citeste(it.value) }?.let { ("TOTAL" in l) to it } }
        .filter { (_, t) -> t > Bani.zero && t < total && t.valoare * 100 <= (total - t).valoare * 27 + 100 }
    return (gasite.filter { it.first }.ifEmpty { gasite }).map { it.second }.distinct().singleOrNull()
}
