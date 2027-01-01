package web

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.dom.*
import org.w3c.dom.events.KeyboardEvent
import org.w3c.files.Blob
import org.w3c.files.File
import ro.evidentapfa.core.*
import kotlin.js.Promise

// Piesele versiunii de calculator: tabele, cartele, detalii în dreapta. Logica ecranelor e aceeași cu cea de pe telefon.

/** Loc destul pentru tabel și detalii una lângă alta. */
val pc: Boolean get() = window.matchMedia("(min-width: 861px)").matches

fun Fel.cart(titlu: String? = null, clasa: String? = null, dreapta: (Fel.() -> Unit)? = null, f: Fel.() -> Unit) = e("section", "cart" + if (clasa != null) " $clasa" else "") {
    if (titlu != null) div("cap2") { t("h2", null, titlu); dreapta?.invoke(this) }
    f()
}
/** Lista sau formularul în stânga, detaliile în dreapta. Pe ferestre înguste, una sub alta. */
fun Fel.doua2(clasa: String = "", stanga: Fel.() -> Unit, dreapta: Fel.() -> Unit) = div("doua2 $clasa") { div("col", f = stanga); div("col", f = dreapta) }
class Col(val titlu: String, val lat: Int, val d: Boolean = false)
fun Fel.tabel(nume: String, cap: List<Col>, f: Fel.() -> Unit) = div("tabel") { e("table", null, "aria-label" to nume) {
    e("thead") { e("tr") { for (c in cap) e("th", if (c.d) "d" else null, "scope" to "col", "style" to "width:${c.lat}%") { +c.titlu } } }
    e("tbody", f = f)
} }
fun Fel.rd(cheie: String? = null, clasa: String? = null, apasa: (() -> Unit)? = null, f: Fel.() -> Unit) = e("tr", listOfNotNull(clasa, if (apasa != null) "ap" else null).joinToString(" ").ifEmpty { null }, cheie = cheie) {
    f(); if (apasa != null) la("click") { ev -> if ((ev.target as? Element)?.closest("a,button,input,select,label") == null) apasa() }
}
/** Numerele și codurile scurte nu se rup pe două rânduri. */
fun Fel.c(text: String, clasa: String? = null) = t("td", listOfNotNull(clasa, if (text.length <= 10 && clasa != "nw") "nw" else null).joinToString(" ").ifEmpty { null }, text)
fun Fel.cd(text: String, clasa: String = "") = t("td", "d $clasa", text)
fun Fel.cel(clasa: String? = null, f: Fel.() -> Unit) = e("td", clasa, f = f)
/** Celula care dă numele rândului: buton, ca să se poată alege și de la tastatură. */
fun Fel.nume(text: String, sub: String? = null, href: String? = null, apasa: (() -> Unit)? = null) = e("th", null, "scope" to "row") {
    if (href != null) e("a", "nr", "href" to "#/$href") { +text } else if (apasa != null) e("button", "nr", "type" to "button") { +text; apasa(apasa) } else t("span", null, text)
    if (sub != null) t("small", null, sub)
}
/** v bine, a atenție, o urgent, b ales, n neutru. */
fun Fel.et(text: String, fel: String = "n") = t("span", "et $fel", text)
fun Fel.cifra(titlu: String, suma: Bani, detaliu: String, clasa: String) = div("cifra $clasa") { t("span", null, titlu); sumaMare(suma, "m32"); t("small", null, detaliu) }
fun Fel.perechi(l: List<Pair<String, String>>) = e("dl", "perechi") { for ((a, b) in l) div { t("dt", null, a); t("dd", null, b) } }
fun Fel.bt(text: String, simbol: String? = null, fel: String = "s", href: String? = null, activ: Boolean = true, eticheta: String? = null, apasa: (() -> Unit)? = null) =
    e(if (href != null) "a" else "button", "bt $fel", "href" to href?.let { if (it.startsWith("/") || it.startsWith("http")) it else if (it.startsWith("mailto:")) it else "#/$it" }, "target" to if (href?.startsWith("http") == true) "_blank" else null, "rel" to if (href?.startsWith("http") == true) "noopener noreferrer" else null, "type" to if (href == null) "button" else null, "disabled" to if (href == null && (!activ || S.lucreaza)) "" else null, "aria-label" to eticheta) { if (simbol != null) simbol(simbol); t("span", null, text); if (apasa != null) apasa(apasa) }
fun Fel.ib(simbol: String, nume: String, href: String? = null, activ: Boolean = true, apasa: (() -> Unit)? = null) =
    e(if (href != null) "a" else "button", "ib", "href" to href?.let { "#/$it" }, "type" to if (href == null) "button" else null, "disabled" to if (activ) null else "", "aria-label" to nume, "title" to nume) { simbol(simbol); if (apasa != null) apasa(apasa) }
fun Fel.prag(titlu: String, parte: Double, procent: String, detaliu: String) = div("prag") {
    div { t("b", null, titlu); t("b", "nr2", procent) }; e("progress", if (parte > .8 && parte < 1) "aproape" else null, "max" to "1", "value" to "${parte.coerceIn(0.0, 1.0)}", "aria-label" to titlu); t("small", null, detaliu)
}
fun Fel.cauta2(text: String, v: String, schimba: (String) -> Unit) = e("label", "cauta2") { simbol("search"); e("input", null, "type" to "search", "placeholder" to text, "aria-label" to text, "autocomplete" to "off") { nod.valoare = v; la("input") { schimba((it.target as HTMLInputElement).value) } } }
/** Pași numerotați; cei făcuți au bifă. */
fun Fel.pasi2(l: List<Triple<String, String?, Boolean>>) = e("ol", "pasi2") { l.forEachIndexed { i, (t, d, gata) -> e("li", if (gata) "gata" else null) { e("span", "cerc") { if (gata) simbol("check") else +"${i + 1}" }; div { t("b", null, t); if (d != null) t("small", null, d) } } } }
/** Pași care se bifează. Bifele stau în evidență, lângă termen, deci se văd și pe alt calculator. */
fun Fel.pasiBifati(cheie: String, l: List<String>, /** Rândul mic de sub fiecare; atunci pasul e scris îngroșat. */ detalii: List<String>? = null) { val e = S.evidenta!!
    e("ol", "pasi2 bife") { l.forEachIndexed { i, x -> val k = "$cheie#$i"; val gata = e.pasGata(k); e("li", if (gata) "gata" else null) { e("label") {
        e("input", null, "type" to "checkbox", "disabled" to if (S.lucreaza) "" else null) { nod.bifat = gata; la("change") { ev -> val v = (ev.target as HTMLInputElement).checked; S.fa { S.schimba { it.bifeazaPas(k, v) } } } }; if (detalii == null) t("span", null, x) else e("span") { t("b", null, x); t("small", null, detalii[i]) }
    } } } } }
fun pasiFacuti(cheie: String, n: Int) = (0 until n).count { S.evidenta!!.pasGata("$cheie#$it") }
/** Un document desenat pe pagină: PDF sau poză. marcheaza: textele citite din el, puse pe galben. */
fun Fel.foaie(b: Blob, cheie: String, marcheaza: List<String> = emptyList()) = div("hartie", cheie = cheie) { nod.strain = true; nod.aparut = { el -> window.asDynamic().tincontArata(el, b, marcheaza.toTypedArray()) } }
/** Locul în care tragi un fișier. */
fun Fel.zona(titlu: String, text: String, buton: String, accept: String, clasa: String = "", f: (File) -> Unit) = div("zona $clasa") {
    la("dragover") { it.preventDefault(); (it.currentTarget as Element).classList.add("peste") }; la("dragleave") { (it.currentTarget as Element).classList.remove("peste") }
    la("drop") { ev -> ev.preventDefault(); (ev.currentTarget as Element).classList.remove("peste"); (ev.asDynamic().dataTransfer.files[0] as? File)?.let(f) }
    t("b", null, titlu); t("p", null, text); e("label", "bt o fisier2") { simbol("upload_file"); t("span", null, buton); e("input", null, "type" to "file", "accept" to accept, "aria-label" to buton) { la("change") { val i = it.target as HTMLInputElement; val x = i.files?.item(0); if (x != null) { if (x.size.toDouble() > 30_000_000) S.eroare = "Fișierul e prea mare. Maximul este 30 MB." else f(x) }; i.value = "" } } }
}
/** Pune un document la o operațiune care există deja. */
fun ataseaza(id: Int, f: File) = S.fa {
    val b = try { window.asDynamic().tincontPregateste(f).unsafeCast<Promise<Blob>>().await() } catch (_: Throwable) { throw EroareCuMesaj("Documentul nu poate fi deschis. Alege un PDF fără parolă sau o poză JPG ori PNG.") }
    if (b.size.toDouble() > 5_000_000) throw EroareCuMesaj("Documentul are peste 5 MB. Micșorează PDF-ul sau alege o poză a lui.")
    S.trimiteDocument(id, b); S.spune(if (S.evidenta?.registru?.cu(id)?.cereFactura == true) "Factura e atașată" else "Documentul e atașat")
}
private val ZILE = listOf("Duminică", "Luni", "Marți", "Miercuri", "Joi", "Vineri", "Sâmbătă")
fun ziuaSaptamanii(z: Zi) = ZILE[kotlin.js.Date(z.an, z.luna - 1, z.zi).getDay()]
fun mareLa(s: String) = s.replaceFirstChar { it.uppercase() }
/** La sistem real anul acesta sau anul trecut, pe care încă îl declară: îl privesc și cheltuielile. */
val Evidenta.areReal get() = (S.azi.an - 1..S.azi.an).any { regim(it) == Regim.real }
/** Taxele anului dacă s-ar mai scădea o sumă. Doar la sistem real. */
fun taxeleCu(e: Evidenta, an: Int, inPlus: Bani): Bani? { val r = ReguliFiscale.pentru(an) ?: return null; if (e.regim(an) != Regim.real) return null
    return CalculTaxe.sistemReal((e.situatie(an).venitNet - inPlus).procent(e.cota), r, e.pierderi, e.persoana.copy(salarii = e.salarii(an))).total }

private external fun encodeURIComponent(s: String): String
/** Căutarea din orice ecran, cu Ctrl K. */
object Cautare {
    var deschisa = false; private set
    private var text = ""; private var ales = 0
    private var facturi: List<DocumentFactura>? = null; private var clienti: List<ParteFactura>? = null
    private class R(val simbol: String, val titlu: String, val detaliu: String, val suma: String, val ruta: String)
    fun deschide() { if (S.evidenta == null || S.previzualizare) return; deschisa = true; text = ""; ales = 0; deseneaza()
        if (S.facturare?.gata != false) S.lucru.launch { ia(S.cont?.id, ++cerere) } }
    private suspend fun ia(cont: String?, eu: Int) { fun ale() = eu == cerere && S.cont?.id == cont && deschisa
        vin = true; toate = true
        try {
            if (S.facturare == null) S.iaFacturare(); if (S.facturare?.gata != true) return
            val c = clientii(); if (!ale()) return
            clienti = c; deseneaza()
            // Serverul dă câte o sută. Se iau și cele mai vechi, cel mult ultima mie, iar ce a venit se caută deja.
            val l = mutableListOf<DocumentFactura>(); var dupa: String? = null
            do {
                val (f, d) = DocumentFactura.lista(Server.brut("GET", "/facturi" + (dupa?.let { "?dupa=${encodeURIComponent(it)}" } ?: "")).text().await()); if (!ale()) return
                l += f; dupa = d; if (l.size > facturi.orEmpty().size) { facturi = l.toList(); deseneaza() }
            } while (dupa != null && f.isNotEmpty() && l.size < 1_000)
            facturi = l; toate = dupa == null
        } catch (_: Throwable) { if (ale()) toate = false } finally { if (eu == cerere) { vin = false; deseneaza() } }
    }
    /** Cât vin paginile mai vechi, și dacă au venit toate. */
    private var vin = false; private var toate = true; private var cerere = 0
    fun inchide() { deschisa = false; deseneaza() }
    /** La ieșirea din cont nu rămâne nimic din facturile și clienții lui. */
    fun uita() { cerere++; vin = false; deschisa = false; text = ""; ales = 0; facturi = null; clienti = null }
    private fun gasite(): List<Pair<String, List<R>>> {
        val c = text.trim().simplificat; if (c.length < 2) return listOf("Mergi la" to ECRANE.take(6))
        fun are(vararg s: String) = s.any { c in it.simplificat }
        /** Suma se găsește și scrisă fără punctul miilor. */
        fun scrise(b: Bani) = arrayOf(b.text, b.text.replace(".", ""))
        val e = S.evidenta ?: return emptyList()
        return listOf(
            "Facturi" to facturi.orEmpty().filter { are(it.document, it.client, *scrise(Bani(it.total))) }.take(4).map { R("description", "${it.document}, ${it.client}", it.eticheta(S.azi) ?: it.numeTip, Bani(it.total).text, "doc/${it.id}") } + S.deIncasat.filter { !it.id.startsWith("tc-") && are(it.document, it.client, *scrise(it.rest)) }.take(4).map { R("description", "${it.document}, ${it.client}", "De încasat, din Oblio", it.rest.text, "factura/${it.id}") },
            "Clienți" to clienti.orEmpty().filter { are(it.nume, it.cui, it.oras) }.take(3).map { R("account_circle", it.nume, it.detaliu, "", "clientf/${it.id}") },
            "Registru" to e.registru.operatiuni.asReversed().filter { are(it.explicatie, it.document, *scrise(it.suma)) }.take(4).map { R(if (it.fel.esteIncasare) "download" else "payments", it.explicatie, "${it.data.text}, ${it.document}", (if (it.fel.esteIncasare == (it.suma > Bani.zero)) "+" else "−") + it.suma.abs.text, "registru/${it.data.an * 12 + it.data.luna - 1}/${it.id}") },
            "Cum fac?" to CumFac.grupe.flatMap { it.subiecte }.filter { (e.areReal || !it.doarReal) && it.contine(text) }.take(3).map { R(it.simbolul, it.titlu, it.cand, "", "subiect/${it.id}") },
            "Mergi la" to ECRANE.filter { are(it.titlu, it.detaliu) }.take(4),
        ).filter { it.second.isNotEmpty() }
    }
    /** Se face la fiecare căutare: în ianuarie declarația care urmează e cea pe anul încheiat, iar anul ales în Taxe e și el la îndemână. */
    private val ECRANE get() = listOf(R("note_add", "Factură nouă", "", "", "docnou"), R("add", "Încasare sau plată", "", "", "adauga/0"), R("account_balance", "Extras bancar", "", "", "extras"), R("compare_arrows", "Facturi și plăți", "", "", "plati"), R("percent", "Taxe", "", "", "taxe"), *listOf(S.evidenta!!.anDeDeclarat(S.azi), S.an).distinct().map { R("description", "Declarația unică pe $it", "", "", "declaratie/$it") }.toTypedArray(), R("calendar_month", "Termene", "", "", "termene"), R("list", "Registru", "", "", "registru"), R("fact_check", "Verifică registrul", "Verificare: copii, zile, sume, documente", "", "verificare"), R("download", "Import din Oblio", "", "", "oblio"), R("settings", "Setările facturilor", "", "", "facturare"), R("settings", "Setări", "", "", "setari"), R("credit_card", "Abonament", "", "", "abonament"))
    fun Fel.fereastra() = e("dialog", "cautare", "aria-label" to "Căutare") {
        nod.aparut = { if (!it.hasAttribute("open")) it.asDynamic().showModal() }
        la("cancel") { it.preventDefault(); inchide() }; la("click") { if (inAfara(it)) inchide() }
        val g = gasite(); val tot = g.flatMap { it.second }; if (ales >= tot.size) ales = 0
        fun mergi(r: R) { inchide(); if (r.ruta.startsWith("registru/") && window.location.hash == "#/${r.ruta}") { gataEcran(r.ruta); return }; if (r.ruta in setOf("docnou", "adauga/0", "extras", "oblio") && !S.acces) du("abonament") else du(if (r.ruta == "docnou" && S.facturare?.gata == false && S.firmaOblio != null) "facturanoua" else r.ruta) }
        e("label") { simbol("search"); e("input", null, "type" to "text", "aria-label" to "Caută peste tot", "placeholder" to "Client, factură, sumă sau întrebare", "autocomplete" to "off") {
            nod.valoare = text; nod.aparut = { (it as HTMLInputElement).focus() }; la("input") { text = (it.target as HTMLInputElement).value; ales = 0 }
            la("keydown") { ev -> when ((ev as KeyboardEvent).key) { "ArrowDown" -> { ev.preventDefault(); if (tot.isNotEmpty()) ales = (ales + 1) % tot.size }; "ArrowUp" -> { ev.preventDefault(); if (tot.isNotEmpty()) ales = (ales + tot.size - 1) % tot.size }; "Enter" -> tot.getOrNull(ales)?.let { ev.preventDefault(); mergi(it) } } }
        }; t("kbd", null, "Esc"); e("button", "inchide5", "type" to "button") { +"Închide"; apasa { inchide() } } }
        div("rezultate") {
            var i = 0
            for ((t, l) in g) { t("h2", null, t); for (r in l) { val k = i++; e("button", if (k == ales) "ales" else null, "type" to "button") { simbol(r.simbol); div { t("b", null, r.titlu); if (r.detaliu.isNotEmpty()) t("small", null, r.detaliu) }; if (r.suma.isNotEmpty()) t("b", "nr2", r.suma); apasa { mergi(r) } } } }
            if (tot.isEmpty()) t("p", null, if (vin) "Caut și în facturile mai vechi…" else "Nimic găsit pentru „${text.trim()}”. Încearcă alt nume sau altă sumă." + if (toate) "" else " Facturile mai vechi nu au venit toate; le găsești în Facturi.")
        }
    }
    fun asculta() = document.addEventListener("keydown", { x -> val k = x as KeyboardEvent; if ((k.ctrlKey || k.metaKey) && k.key.lowercase() == "k" && S.pornita && S.acces && document.querySelector("dialog[open]") == null) { k.preventDefault(); deschide() } })
}
