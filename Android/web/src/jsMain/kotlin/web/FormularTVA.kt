package web

import kotlinx.browser.window
import ro.evidentapfa.core.*

// D301 și D390: ecranul doar arată ce dă motorul (FisaTVA).

private external fun encodeURIComponent(s: String): String
/** Formularul de la ANAF, ca descărcare. Serverul găsește versiunea de acum. */
fun formularANAF(n: String) = "${window.location.origin}/api/formular/$n"
val LinkGhid.formular get() = Regex("/Declaratii_R/(\\d{3})\\.html$").find(adresa)?.groupValues?.get(1)
/** Legăturile din explicații: titlu, adresă, simbol. Formularele se deschid doar pe calculator, deci pe telefon lipsesc. */
fun legaturi(l: List<LinkGhid>) = l.mapNotNull { x -> val n = x.formular; if (n == null) Triple(x.titlu, x.adresa, "open_in_new") else if (pc) Triple("Descarcă formularul $n", formularANAF(n), "download") else null }
/** Formularele se completează pe calculator, deci de pe telefon omul își trimite acolo pașii și linkurile. */
fun Fel.trimiteEmail(subiect: String, text: String) = bt("Trimite-mi pe email", "send", "p", "mailto:${encodeURIComponent(S.cont!!.email)}?subject=${encodeURIComponent(subiect)}&body=${encodeURIComponent(text.replace("\n", "\r\n"))}")

/** Un rând care se deschide la apăsare. */
fun Fel.plia(titlu: String, sub: String? = null, suma: String? = null, deschis: Boolean = false, simbol: String? = null, cheie: String? = null, f: Fel.() -> Unit) = e("details", "plia", "open" to if (deschis) "" else null, cheie = cheie) {
    e("summary") { if (simbol != null) e("span", "patrat mic3") { simbol(simbol) }; div("text") { t("b", null, titlu); if (sub != null) t("small", null, sub) }; if (suma != null) t("b", "nr2", suma); simbol("chevron_right", "s mic sters") }
    div("pliat", f = f)
}

class FormularTVA(private val t: Termen) {
    private var copiat: String? = null
    val fisa get() = S.evidenta!!.fisaTVA(t, S.azi)!!

    fun Fel.suma(x: FisaTVA) = e("section", "bloc oranj deplata") {
        x.titluSuma?.let { t("b", null, it) }; t("b", "sumamare m34", x.suma); t("span", null, x.termen); t("p", null, x.explicatie); x.atentie?.let { t("p", "atentie", it) }
    }

    fun Fel.valorile(x: FisaTVA) = cart("Ce scrii în formular", "valori3") {
        for (r in x.randuri) plia(r.titlu, r.detaliu, r.suma, deschis = x.randuri.size == 1, cheie = r.cheie) {
            r.explicatie?.let { t("p", null, it) }
            if (r.deAles.isNotEmpty()) { if (r.tvaInBaza == null) t("p", null, TexteTVA.ALEGE)
                segmente(r.tvaInBaza, listOf(true to TexteTVA.TOATA_FACTURA, false to TexteTVA.FARA_TVA), "Suma din formular") { v -> if (v != r.tvaInBaza) S.fa { S.schimba { it.alegeTVA(r.deAles, v) } } } }
            deCopiat(r)
            r.deCorectat?.let { bt("Corectează plata", "edit", "g", "adauga/$it") }
        }
    }
    private fun Fel.deCopiat(r: RandFisa) {
        fun ales(c: Casuta) = copiat == r.cheie + c.nume
        fun ia(c: Casuta) { copiaza(c.nume, c.valoare); copiat = r.cheie + c.nume }
        if (pc) tabel("Valorile pentru ${r.titlu}", listOf(Col("Căsuța din formular", 50), Col("Valoare", 36, true), Col("", 14, true))) { for (c in r.casute) {
            if (c.seCopiaza) rd(c.nume, if (ales(c)) "ales" else null, { ia(c) }) { nume(c.nume, c.explicatie); cd(c.valoare, "g mare4"); cel("d") { ib(if (ales(c)) "check" else "content_copy", "Copiază ${c.nume}") { ia(c) } } }
            else rd(c.nume) { nume(c.nume, c.explicatie); cd(c.valoare, "sters"); cel { } }
        } }
        else for (c in r.casute) { fun Fel.text() = div("text") { +c.nume; c.explicatie?.let { t("small", null, it) } }
            if (!c.seCopiaza) div("rt copie") { text(); t("span", "sters", c.valoare) }
            else e("button", "rt copie" + if (ales(c)) " ales4" else "", "type" to "button", "aria-label" to "Copiază ${c.nume}, ${c.valoare}") { text(); t("b", "nr2", c.valoare); simbol(if (ales(c)) "check" else "content_copy"); apasa { ia(c) } } }
    }

    /** Pe telefon omul își trimite totul pe calculator; pe calculator ia direct formularul. */
    fun Fel.pasii(x: FisaTVA) = cart("Cum depui", "depui", dreapta = { et("${pasiFacuti(t.cheie, x.pasi.size)} din ${x.pasi.size}", "b") }) { pasiBifati(t.cheie, x.pasi.map { it.titlu }, x.pasi.map { it.detaliu })
        if (!pc && x.formular == "301") rt("Coduri IBAN", "Contul de TVA al trezoreriei tale", href = TexteTVA.CODURI_IBAN, simbol = "account_balance", sageata = true)
        div("butoane2") {
            if (!pc) trimiteEmail(x.subiect, x.rezumat(::formularANAF))
            else { bt("Descarcă formularul ${x.formular}", "download", "p", formularANAF(x.formular)); bt("e-guvernare.ro", "open_in_new", "s", TexteTVA.GUVERNARE); if (x.formular == "301") bt("Coduri IBAN", "open_in_new", "s", TexteTVA.CODURI_IBAN) }
        } }

    fun Fel.cazuri(x: FisaTVA) = cart(null, "pliere") {
        for (c in x.cartele) plia(c.titlu, simbol = when (c.cheie) { "semnatura" -> "edit"; "cod" -> "help_outline"; else -> "info" }, cheie = c.cheie) {
            t("p", null, c.text); if (c.pasi.isNotEmpty()) pasi2(c.pasi.map { Triple(it.titlu, it.detaliu, false) })
            if (pc) c.formular?.let { div("butoane2") { bt("Descarcă formularul $it", "download", "s", formularANAF(it)) } }
            if (c.mesaje.isNotEmpty()) div("butoane2 plin2") { for (m in c.mesaje) { bt(m.buton, "content_copy") { copiaza(mareLa(m.buton.removePrefix("Copiază ")), m.text) }; m.subButon?.let { t("small", "sters", it) } } }
        }
    }
}
