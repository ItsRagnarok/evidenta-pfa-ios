package web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.*
import org.w3c.dom.events.KeyboardEvent
import org.w3c.files.Blob
import org.w3c.files.File
import ro.evidentapfa.core.*

/** Un ecran și ce ține minte cât e deschis. */
abstract class Ecran {
    abstract val titlu: String
    open val inapoi: String? = null
    /** Are date nesalvate, deci plecarea se confirmă. */
    open val schimbat get() = false
    /** Se completează și se salvează: în stânga sus scrie „Renunță”, ca pe iPhone. */
    open val cuRenunta get() = false
    open fun Fel.actiuni() {}
    /** Pe telefon: rândul de sub titlu și bara lipită jos, cu butonul principal. */
    open val subTel: String? get() = null
    open val areJos get() = false
    open fun Fel.jos() {}
    /** Pe calculator: rândul de sub titlu, butoanele din dreapta și conținutul, dacă diferă de cele de pe telefon. */
    open val sub: String? get() = null
    open val inapoiPc: String? get() = inapoi
    open fun Fel.actiuniPc() { actiuni() }
    open fun Fel.continutPc() { div("ca-pe-telefon") { continut() } }
    /** A trecut miezul nopții cu ecranul deschis: o dată pe care omul nu a atins-o devine cea de azi. */
    open fun ziNoua(veche: Zi, noua: Zi) {}
    /** Ecranul cu listă și detalii primește ruta fără să se deschidă din nou. */
    open fun primeste(r: String) = false
    abstract fun Fel.continut()
}

class Dialog(val titlu: String?, val text: String? = null, val buton: String? = null, val periculos: Boolean = false, val inchide: String = "Renunță", val da: () -> Unit = {}, /** Pe telefon urcă de jos și nu are butoanele obișnuite. */ val foaie: String? = null, /** Mai multe drumuri, unul sub altul; primul e cel obișnuit. */ val drumuri: List<Pair<String, () -> Unit>> = emptyList(), val continut: (Fel.() -> Unit)? = null)
fun confirma(titlu: String, text: String, buton: String, periculos: Boolean = true, da: () -> Unit) { S.dialog = Dialog(titlu, text, buton, periculos, da = da) }

fun Fel.grup(titlu: String? = null, subsol: String? = null, f: (Fel.() -> Unit)? = null) = e("section", "grup") {
    if (titlu != null) t("h2", null, titlu)
    if (f != null) div("card", f = f)
    if (!subsol.isNullOrEmpty()) for (x in subsol.split("\n").filter { it.isNotBlank() }) t("p", "subsol", x)
}
fun Fel.randSuma(text: String, suma: String, detaliu: String? = null, tare: Boolean = false, simbol: String? = null, apasa: (() -> Unit)? = null) = e(if (apasa == null) "div" else "button", "rand" + if (tare) " tare" else "", *(if (apasa == null) emptyArray() else arrayOf("type" to "button"))) {
    div("text") { t("span", null, text); if (detaliu != null) t("small", null, detaliu) }
    t("span", "suma", suma)
    if (simbol != null) simbol(simbol, "s mic")
    if (apasa != null) apasa(apasa)
}
fun Fel.randText(text: String, simbol: String, detaliu: String? = null, sageata: Boolean = false, rosu: Boolean = false, activ: Boolean = true, apasa: (() -> Unit)? = null) = e(if (apasa == null) "div" else "button", "rand" + if (rosu) " rosu" else "", *(if (apasa == null) emptyArray() else arrayOf("type" to "button", "disabled" to if (activ) null else ""))) {
    simbol(simbol)
    div("text") { t("span", null, text); if (detaliu != null) t("small", null, detaliu) }
    if (sageata) simbol("chevron_right", "s mic sters")
    if (apasa != null) apasa(apasa)
}
fun Fel.comutator(text: String, pornit: Boolean, schimba: (Boolean) -> Unit) = e("label", "rand comutator") {
    t("span", "text", text)
    e("input", null, "type" to "checkbox", "role" to "switch") { nod.bifat = pornit; la("change") { schimba((it.target as HTMLInputElement).checked) } }
}
fun Fel.pas(text: String, v: Int, interval: IntRange, pas: Int = 1, schimba: (Int) -> Unit) = div("rand") {
    t("span", "text", text)
    div("pas") {
        for ((semn, n, nume) in listOf(Triple("−", v - pas, "Scade"), Triple("+", v + pas, "Crește"))) e("button", null, "type" to "button", "aria-label" to "$nume, $text", "disabled" to if (n in interval) null else "") { +semn; apasa { schimba(n) } }
    }
}
fun <T> Fel.alegere(titlu: String, ales: T, optiuni: List<Pair<T, String>>, schimba: (T) -> Unit) = e("label", "camp") {
    t("span", null, titlu)
    e("select") {
        for ((i, o) in optiuni.withIndex()) e("option", null, "value" to "$i") { +o.second }
        nod.valoare = "${optiuni.indexOfFirst { it.first == ales }}"
        la("change") { schimba(optiuni[(it.target as HTMLSelectElement).value.toInt()].first) }
    }
}
fun Fel.campText(titlu: String, v: String, tip: String = "text", vararg a: Pair<String, String?>, schimba: (String) -> Unit) = e("label", "camp") {
    t("span", null, titlu)
    e("input", null, "type" to tip, "autocomplete" to "off", *a) { nod.valoare = v; la("input") { schimba((it.target as HTMLInputElement).value) }; if (a.any { it.first == "inputmode" }) la("focus") { (it.target as HTMLInputElement).select() } }
}
fun Fel.campBani(titlu: String, v: String, schimba: (String) -> Unit) = campText(titlu, v, "text", "inputmode" to "decimal", "class" to "bani", schimba = schimba)
/** O dată care nu se poate folosi rămâne scrisă cât omul e în câmp, ca să o poată termina sau corecta. Când iese din el, revine cea dinainte și i se spune de ce. */
object DataRefuzata {
    private var titlu: String? = null; private var ramane: Zi? = null; private var text = ""; private var scrie = false
    fun uita() { titlu = null }
    /** Ecranul nu salvează cu o dată care nu e cea scrisă în câmp. */
    fun verifica() { if (titlu != null) { val t = text + if (scrie) " Alege altă zi." else ""; if (!scrie) uita(); throw EroareCuMesaj(t) } }
    internal fun e(t: String, v: Zi) = titlu == t && ramane == v
    internal fun seScrie(t: String, v: Zi) = e(t, v) && scrie
    internal fun motiv(t: String, v: Zi) = if (e(t, v) && (!scrie || text.startsWith("Ziua"))) text else null
    internal fun refuza(t: String, v: Zi, x: String, maxim: Zi?) { titlu = t; ramane = v; scrie = true
        val z = Zi.iso(x); text = if (z != null && maxim != null && z > maxim) "Ziua de ${z.text} e după ${if (maxim == S.azi) "azi" else maxim.text}." else "Data nu e întreagă sau e prea veche." }
    internal fun iese(t: String, v: Zi) { if (seScrie(t, v)) { scrie = false; text += " A rămas ${v.text}." } }
}
fun Fel.campData(titlu: String, v: Zi, maxim: Zi? = null, schimba: (Zi) -> Unit) = e("label", "camp") {
    t("span", null, titlu); val motiv = DataRefuzata.motiv(titlu, v)
    e("input", null, "type" to "date", "autocomplete" to "off", "max" to maxim?.iso, "min" to "2015-01-01", "required" to "", "aria-invalid" to if (motiv != null) "true" else null) {
        if (!DataRefuzata.seScrie(titlu, v)) nod.valoare = v.iso
        la("input") { val x = (it.target as HTMLInputElement).value; val z = Zi.iso(x)?.takeIf { d -> d.an >= 2015 && (maxim == null || d <= maxim) }
            if (z == null) DataRefuzata.refuza(titlu, v, x, maxim) else { DataRefuzata.uita(); schimba(z) } }
        la("blur") { DataRefuzata.iese(titlu, v) }
    }
    if (motiv != null) e("small", "data-rea", "role" to "alert") { +motiv }
}
fun <T> Fel.segmente(ales: T, optiuni: List<Pair<T, String>>, nume: String, schimba: (T) -> Unit) = div("segmente", "role" to "radiogroup", "aria-label" to nume) {
    for ((v, text) in optiuni) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${v == ales}") { +text; apasa { schimba(v) } }
}
fun Fel.nota(text: String) = e("p", "nota") { simbol("info", "s mic"); t("span", null, text) }
fun Fel.pasi(l: List<String>) = e("ol", "pasi") { for (x in l) t("li", null, x) }
fun Fel.gol(simbol: String, titlu: String, text: String) = div("gol") { simbol(simbol); t("h2", null, titlu); if (text.isNotEmpty()) t("p", null, text) }
/** Cum arată aplicația pe calculatorul sau telefonul acesta: "" urmează sistemul. */
object Tema {
    val ACUM get() = document.documentElement.asDynamic().dataset.tema as? String ?: ""
    val eIntunecata get() = ACUM == "intunecata" || ACUM.isEmpty() && window.matchMedia("(prefers-color-scheme: dark)").matches
    fun alege(t: String) { val h = document.documentElement!!; if (t.isEmpty()) h.removeAttribute("data-tema") else h.setAttribute("data-tema", t); try { if (t.isEmpty()) window.localStorage.removeItem("tema") else window.localStorage.setItem("tema", t) } catch (_: Throwable) { }; deseneaza() }
}
/** telefon: pe calculator același buton e sus, lângă titlu. */
fun Fel.butonMare(text: String, activ: Boolean = true, telefon: Boolean = false, apasa: () -> Unit) = e("button", if (telefon) "mare doar-telefon" else "mare", "type" to "button", "disabled" to if (activ && !S.lucreaza) null else "") { +(if (S.lucreaza) "Lucrez…" else text); apasa(apasa) }
fun Fel.buton(text: String, simbol: String? = null, activ: Boolean = true, plin: Boolean = false, apasa: () -> Unit) = e("button", if (plin) "buton plin" else "buton", "type" to "button", "disabled" to if (activ && !S.lucreaza) null else "") { if (simbol != null) simbol(simbol); t("span", null, text); apasa(apasa) }
fun Fel.linkuri(l: List<LinkGhid>) { for (x in l) e("a", "rand", "href" to x.adresa, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new"); t("span", "text", x.titlu) } }
fun Fel.sumaMare(b: Bani, clasa: String) = e("b", "sumamare $clasa") { val (l, z) = b.text.split(','); +l; t("i", null, ",$z lei") }

/** Buton care deschide alegerea unui fișier. */
fun Fel.alegeFisier(text: String, simbol: String, accept: String, camera: Boolean = false, detaliu: String? = null, f: (File) -> Unit) = e("label", "rand fisier") {
    simbol(simbol); div("text") { t("span", null, text); if (detaliu != null) t("small", null, detaliu) }
    e("input", null, "type" to "file", "accept" to accept, "capture" to if (camera) "environment" else null) {
        la("change") { val i = it.target as HTMLInputElement; val x = i.files?.item(0); if (x != null) { if (x.size.toDouble() > 30_000_000) S.eroare = "Fișierul e prea mare. Maximul este 30 MB." else f(x) }; i.value = "" }
    }
}

/** Meniul cu acțiuni. Se închide la apăsarea în afara lui sau cu Escape. */
fun Fel.meniu(nume: String, f: Fel.() -> Unit) = e("details", "meniu") {
    e("summary", "rotund", "aria-label" to nume, "title" to nume) { simbol("more_vert") }
    div("lista", f = f)
    nod.aparut = { el -> document.addEventListener("click", { x -> if (el.hasAttribute("open") && !(el.querySelector("summary")!!.contains(x.target as? Node))) el.removeAttribute("open") }) }
    la("keydown") { if ((it as KeyboardEvent).key == "Escape") (it.currentTarget as Element).removeAttribute("open") }
}

object Export {
    fun descarca(nume: String, tip: String, text: String) = descarca(nume, Blob(arrayOf(text), org.w3c.files.BlobPropertyBag(type = tip)))
    private fun descarca(nume: String, b: Blob) {
        val u = org.w3c.dom.url.URL.createObjectURL(b)
        val a = document.createElement("a") as HTMLAnchorElement
        a.href = u; a.download = nume; a.click()
        window.setTimeout({ org.w3c.dom.url.URL.revokeObjectURL(u) }, 60_000)
    }
    fun csv(e: Evidenta, an: Int, luna: Int) = descarca("registru-$an-${luna.toString().padStart(2, '0')}.csv", "text/csv", "\uFEFF" + e.registru.csv(an, luna))
    fun copie(e: Evidenta) = descarca("evidenta-${S.azi.iso}.json", "application/json", e.json())
    /** Termenele ca fișier de calendar, cu amintire cu 7 zile și cu o zi înainte. */
    fun calendar(l: List<Termen>) {
        fun x(z: Zi) = z.iso.replace("-", "")
        fun c(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;")
        val alarma = { t: String, s: String -> listOf("BEGIN:VALARM", "ACTION:DISPLAY", "DESCRIPTION:${c(s)}", "TRIGGER:-$t", "END:VALARM") }
        descarca("termene-tincont.ics", "text/calendar", (listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//TinCont//RO") + l.filter { it.data >= S.azi }.flatMap { t ->
            listOf("BEGIN:VEVENT", "UID:${t.cheie}@tincont", "DTSTAMP:${x(S.azi)}T000000Z", "DTSTART;VALUE=DATE:${x(t.data)}", "DTEND;VALUE=DATE:${x(t.data.plus(1))}", "SUMMARY:${c("ȚinCont: ${t.titlu}")}", "DESCRIPTION:${c(t.fel.detaliu)}") + alarma("P6DT15H", t.titlu) + alarma("PT15H", t.titlu) + "END:VEVENT"
        } + "END:VCALENDAR").joinToString("\r\n") + "\r\n")
    }
    /** Deschide un document din cont într-o filă nouă. Fila se deschide pe loc, altfel browserul o blochează. */
    fun document(id: Int) {
        val w = window.open("", "_blank")
        S.fa { try { val u = org.w3c.dom.url.URL.createObjectURL(S.document(id)); if (w == null) throw EroareCuMesaj("Browserul a blocat fila nouă. Permite ferestrele pentru acest site.") else w.location.href = u } catch (e: Throwable) { w?.close(); throw e } }
    }

    /** Documentele de semnat, în format A4. Din fereastra de printare se salvează și ca PDF. */
    private fun tipareste(nume: String, culcat: Boolean = false, f: Fel.() -> Unit) {
        val vechi = document.title
        document.getElementById("tipar")?.let { it.parentNode!!.removeChild(it) }
        val n = Nod("div", null).also { it.atribute["id"] = "tipar"; Fel(it).apply { t("style", null, "@page{size:A4 ${if (culcat) "landscape" else "portrait"};margin:16mm}") ; f() } }
        document.body!!.appendChild(elementDin(n))
        document.title = nume
        window.setTimeout({ window.print(); document.title = vechi }, 60)
    }
    private fun Fel.semnatura() = t("p", "semnatura", "Nume și semnătură titular: ______________________________")
    private fun Fel.tabel(cap: List<String>, sume: Int, r: List<Pair<List<String>, Boolean>>) = e("table") {
        e("thead") { e("tr") { cap.forEachIndexed { i, c -> t("th", if (i >= sume) "d" else null, c) } } }
        e("tbody") { for ((v, total) in r) e("tr", if (total) "total" else null) { v.forEachIndexed { i, c -> t("td", if (i >= sume) "d" else null, c) } } }
    }
    private fun Fel.randuri(denumire: String, valoare: String, r: List<RandDocument>) = tabel(listOf("Nr. crt.", denumire, valoare), 2, r.mapIndexed { i, x -> listOf("${i + 1}", x.text, x.valoare.text) to x.total })
    fun inventar(e: Evidenta, an: Int) = tipareste("inventar-$an") {
        val zi = "31.12.$an"
        t("h1", null, "Decizie de inventariere"); t("p", null, e.antet); t("p", null, "Data: $zi")
        t("p", null, "Subsemnatul/Subsemnata, titular al ${e.nume}, decid inventarierea elementelor de natura activelor și datoriilor activității la data de $zi, potrivit OMFP nr. 170/2015 și OMFP nr. 2.861/2009.")
        t("p", null, "Inventarierea se face de către titular, prin numărare și prin verificarea extrasului de cont și a facturilor."); semnatura()
        t("h1", null, "Proces-verbal privind rezultatele inventarierii"); t("p", null, e.antet); t("p", null, "Inventarierea dispusă prin decizia din $zi a fost făcută de titular la data de $zi.")
        t("p", null, "Elementele constatate sunt cele din Registrul-inventar alăturat. Plusuri, minusuri sau bunuri depreciate: ______________________________"); semnatura()
        t("h1", "pagina", "Registrul-inventar"); t("p", null, "${e.antet}, la data de $zi. Cod 14-1-2/b")
        randuri("Denumirea elementelor inventariate", "Valoarea de inventar (lei)", e.randuriInventar(an)); semnatura()
    }
    fun registru(e: Evidenta, an: Int, luna: Int) = tipareste("registru-$an-${luna.toString().padStart(2, '0')}", true) {
        val tt = e.registru.totaluri(an, luna)
        t("h1", null, "Registrul-jurnal de încasări și plăți"); t("p", null, "${e.antet}, ${Zi.luni[luna - 1]} $an. Cod 14-1-1/b")
        tabel(listOf("Nr. crt.", "Data", "Document", "Explicații", "Încasări numerar", "Încasări bancă", "Plăți numerar", "Plăți bancă"), 4, e.registru.cronologic(an, luna).mapIndexed { n, o ->
            val s = MutableList(4) { "" }
            s[(if (o.fel.esteIncasare) 0 else 2) + (if (o.mod == Mod.numerar) 0 else 1)] = o.suma.text
            (listOf("${n + 1}", o.data.iso, o.document, o.explicatie) + s) to false
        } + (listOf("", "", "", "Total", tt.incasari.numerar.text, tt.incasari.banca.text, tt.plati.numerar.text, tt.plati.banca.text) to true)); semnatura()
    }
    fun evidentaFiscala(e: Evidenta, an: Int) = tipareste("evidenta-fiscala-$an") {
        t("h1", null, "Registrul de evidență fiscală"); t("p", null, "${e.antet}, anul $an")
        t("p", null, "Venituri din activități independente, ${if (e.regim(an) == Regim.real) "sistem real" else "normă de venit"}. Sursa: ${e.nume}.")
        randuri("Elemente de calcul pentru stabilirea venitului net anual/pierderii nete anuale", "Valoare (lei)", e.randuriEvidentaFiscala(an)); t("p", null, "Întocmit la ${S.azi.text}."); semnatura()
    }
}
fun copiaza(eticheta: String, text: String) { window.navigator.clipboard.writeText(text).then({ S.spune("$eticheta: copiat") }, { S.eroare = "Browserul nu a permis copierea. Valoarea este $text."; deseneaza() }) }
val Subiect.simbolul get() = mapOf("inceput" to "flag", "lunar" to "event_available", "factura" to "description", "efactura" to "send", "numerar" to "payments", "cheltuieli" to "shopping_cart", "mixt" to "directions_car", "echipament" to "computer", "strain" to "public",
    "final" to "inventory_2", "regim" to "swap_horiz", "tva" to "speed", "greseala" to "undo", "inchid" to "pause_circle", "control" to "folder")[id] ?: "help_outline"
fun ziua(s: Long): String { val d = kotlin.js.Date(s * 1000.0); return Zi(d.getFullYear(), d.getMonth() + 1, d.getDate()).text }
/** Ora și ziua de pe ceasul omului, nu neapărat cele din România. */
fun candva(s: Long): String { val d = kotlin.js.Date(s * 1000.0); return Abonare.candva(Zi(d.getFullYear(), d.getMonth() + 1, d.getDate()), d.getHours(), d.getMinutes(), kotlin.js.Date().let { Zi(it.getFullYear(), it.getMonth() + 1, it.getDate()) }) }
fun ramas(pana: Long): String { val m = (pana - acum()).coerceAtLeast(0) / 60; return if (m >= 2 * 1440) "încă ${(m + 720) / 1440} zile" else if (m >= 120) "încă ${m / 60} ore" else "încă $m minute" }
