package web

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.w3c.dom.*
import ro.evidentapfa.core.*

private class Fila(val ruta: String, val nume: String, val simbol: String)
private val file = listOf(Fila("acasa", "Acasă", "home"), Fila("registru", "Registru", "list"), Fila("taxe", "Taxe", "percent"), Fila("termene", "Termene", "calendar_month"))

/** Pe calculator încap și facturile în meniu; pe telefon se deschid de pe Acasă. */
private val facturi = Fila("facturi", "Facturi", "description")
private val filePC = file.take(2) + facturi + file.drop(2)
private val deFacturi = setOf("plati", "doc", "docnou", "primita", "factura", "facturanoua", "facturare", "clienti", "clientf", "produse", "produs", "spv")

private var ruta = ""
private var ecran: Ecran? = null
private var plecarePermisa = false
/** Butonul din email, apăsat înainte ca pagina să fie gata. */
private var dinEmail: String? = null
fun du(r: String) { window.location.hash = "/$r" }
/** Pleacă fără să mai întrebe, după ce s-a salvat. */
fun gataEcran(r: String) { plecarePermisa = true; if (r == ruta) { plecarePermisa = false; ecran = ecranul(r); deseneaza() } else du(r) }
/** Adresa urmează ce e pe ecran, fără să-l deschidă din nou: înapoi și meniul duc unde trebuie. */
fun schimbaAdresa(r: String) { ruta = r; window.history.replaceState(null, "", "#/$r") }
/** S-a schimbat ziua cu ecranul deschis. */
fun ziNoua(veche: Zi, noua: Zi) { ecran?.ziNoua(veche, noua) }
/** Pornește de la capăt ecranul curent, de exemplu după ieșirea din cont. */
fun uitaEcranul() { ecran = null; plecarePermisa = false }

private fun ecranul(r: String): Ecran {
    DataRefuzata.uita()
    val p = r.split("/"); if (p[0] != "adauga") S.dinPrimita = null; if (p[0] != "docnou") { S.tipNou = null; S.pentruIncasare = null; S.pentruClient = null }
    val id = p.getOrNull(1)
    // Administratorul fără evidență proprie vede doar conturile clienților.
    if (S.cont?.admin == true) { if (p[0] == "client") return if (pc) AdminEcran(true, id) else ClientEcran(id.orEmpty()); if (p[0] == "clienti-admin") return AdminEcran(true); if (p[0] == "admin" || S.evidenta == null) return AdminEcran() }
    return when (p[0]) {
        "registru" -> RegistruEcran(id?.toIntOrNull(), p.getOrNull(2)?.toIntOrNull()); "taxe" -> TaxeEcran(); "termene" -> TermeneEcran()
        "verificare" -> VerificareEcran(); "adauga" -> AdaugaEcran(id?.toIntOrNull() ?: 0, p.getOrNull(2) == "verificare"); "setari" -> if (pc) SetariEcran() else MeniuSetariEcran(); "activitate", "situatie", "dispozitive", "copie" -> SetariEcran(p[0]); "meniufacturi" -> if (pc) FacturareEcran() else MeniuFacturiEcran(); "model" -> FacturareEcran(!pc); "sterge" -> StergeEcran(); "oblio" -> OblioEcran(); "extras" -> ExtrasEcran(); "facturi" -> FacturiEcran(filtru = id); "primite" -> FacturiEcran("primite"); "conectare" -> ConectareEcran(); "plati" -> PlatiEcran(); "factura" -> FacturaEcran(id.orEmpty()); "facturanoua" -> FacturaNouaEcran(); "doc" -> DocumentEcran(id.orEmpty()); "docnou" -> DocumentNouEcran(id); "facturare" -> FacturareEcran(); "primita" -> if (pc) FacturiEcran("primite", id) else PrimitaEcran(id.orEmpty()); "spv" -> LegareAnafEcran(r.substringAfter("spv/").substringBeforeLast("/"), r.substringAfterLast("/")); "produse" -> ProduseEcran(); "produs" -> if (pc) ProduseEcran(id) else ProdusEcran(id.orEmpty()); "clienti" -> ClientiEcran(); "clientf" -> if (pc) ClientiEcran(id) else ClientFacturaEcran(id.orEmpty()); "abonament" -> AbonamentEcran()
        "termen" -> GhidTermen(id.orEmpty()); "inventar" -> InventarEcran(id?.toIntOrNull() ?: S.azi.an); "declaratie" -> DeclaratieEcran(id?.toIntOrNull() ?: S.an)
        "cumfac" -> CumFacEcran(); "subiect" -> if (pc) CumFacEcran(id) else SubiectEcran(id.orEmpty())
        else -> AcasaEcran()
    }
}
private fun citesteRuta() {
    val r = window.location.hash.removePrefix("#/").ifEmpty { "acasa" }; if (S.treceZiua()) deseneaza()
    if (r.startsWith("intra/")) { ruta = "acasa"; ecran = null; dinEmail = r; if (S.pornita) { dinEmail = null; intraDinEmail(r) }; return }
    if (r == ruta && ecran != null) return
    // Pe calculator, alegerea altui rând din aceeași listă schimbă doar detaliile din dreapta.
    if (pc && ecran?.schimbat != true && ecran?.primeste(r) == true) { ruta = r; inchideFoaia(); deseneaza(); return }
    if (ecran?.schimbat == true && !plecarePermisa) {
        val tinta = r
        window.location.hash = "/$ruta"
        confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele") { gataEcran(tinta) }
        deseneaza(); return
    }
    plecarePermisa = false; inchideFoaia()
    ruta = r; ecran = null
    if (S.evidenta != null) window.scrollTo(0.0, 0.0)
    deseneaza()
}

/** Reîncărcarea aduce sigur înapoi datele administratorului: în previzualizare nu s-a scris nimic nicăieri. */
private fun iesiDinPrevizualizare() { window.location.reload() }

fun Fel.pagina() {
    if (S.previzualizare) div("previz") { simbol("visibility", "s mic"); t("span", null, "Așa vede ${S.cont?.email}. Datele sunt de exemplu."); e("button", null, "type" to "button") { +"Ieși"; apasa { iesiDinPrevizualizare() } } }
    when {
        !S.pornita -> div("pornire") { logo(); if (S.eroare != null) { t("p", null, S.eroare!!); buton("Încearcă din nou", plin = true) { S.eroare = null; porneste() } } else t("p", null, "Se deschide evidența ta…") }
        S.cont == null -> usa({ usaIntrare() }) { intrare() }
        S.eroareCitire != null -> div("pornire") { gol("error_outline", "Evidența nu poate fi citită", "Datele tale sunt neatinse în cont. ${S.eroareCitire}") }
        // Întâi cardul, apoi 24 de ore gratuite. Dacă plata nu trece, contul stă închis până se plătește.
        S.abonare == StareAbonament.nou -> usa({ usaCard() }) { cardIntai() }
        !S.acces && !(ruta == "sterge" && S.evidenta != null) -> contInchis()
        S.evidenta == null && (!S.cont!!.admin || ruta == "incepe") -> usa({ usaPasi() }) { pornire() }
        else -> if (pc) principalPc() else telefon(ecran ?: ecranul(ruta).also { ecran = it }, ruta.substringBefore("/"))
    }
    div("mesaj", "role" to "status", "aria-live" to "polite") { S.mesaj?.let { +it } }
    if (S.pornita) S.eroare?.let { x -> fereastra(Dialog(null, x, inchide = "Am înțeles"), "eroare") { S.eroare = null } } ?: S.dialog?.let { x -> fereastra(x, "dialog${x.hashCode()}") { S.dialog = null } }
    if (Cautare.deschisa && S.evidenta != null) with(Cautare) { fereastra() }
    // Ultimul: apare și dispare des, iar ferestrele de dinaintea lui nu trebuie desenate din nou.
    if (S.lucreaza) div("lucru", "role" to "progressbar", "aria-label" to "Se lucrează")
}
fun Fel.logo() = e("svg", "logo", "viewBox" to "0 0 1024 1024", "role" to "img", "aria-label" to "ȚinCont") {
    e("rect", null, "width" to "1024", "height" to "1024", "rx" to "230", "fill" to "#2337e0")
    e("path", null, "d" to "M272 190H752Q792 190 792 230V366H608V684L560 634L512 684L464 634L416 684V366H232V230Q232 190 272 190Z", "fill" to "#fff"); e("path", null, "d" to "M452 746H588L540 866H436Z", "fill" to "#ff9447")
}
private fun Fel.fereastra(d: Dialog, cheie: String, inchide: () -> Unit) = e("dialog", d.foaie ?: if (d.continut != null) "lat" else null, "aria-label" to (d.titlu ?: if (d.foaie != null) "Detalii" else null), "tabindex" to "-1", cheie = cheie) {
    // Pe telefon foaia nu pune singură degetul pe primul câmp: tastatura ar acoperi-o.
    nod.aparut = { if (!it.hasAttribute("open")) { it.asDynamic().showModal(); if (d.foaie != null) it.asDynamic().focus() } }
    // Renunțarea la cameră sau la fișiere trimite și ea „cancel”, dar de la câmpul ei. Atingerea în foaie, între rânduri, nu o închide.
    la("cancel") { if (it.target == it.currentTarget) { it.preventDefault(); inchide() } }; if (d.foaie != null) la("click") { if (inAfara(it)) inchide() }
    if (d.foaie != null && "plina" !in d.foaie) e("button", "inchide6", "type" to "button", "aria-label" to "Închide") { simbol("close"); apasa(inchide) }
    if (d.titlu != null) t("h2", null, d.titlu)
    if (d.text != null) t("p", null, d.text)
    d.continut?.invoke(this)
    // Foaia stă peste mesajul obișnuit, deci ce s-a făcut se spune deasupra ei.
    if (d.foaie != null) div("mesaj", "role" to "status") { S.mesaj?.let { +it } }
    if (d.drumuri.isNotEmpty()) div("stiva") { d.drumuri.forEachIndexed { i, (n, f) -> bt(n, null, if (i == 0) "p" else "s") { inchide(); f() } }; bt(d.inchide, null, "g", apasa = inchide) }
    else if (d.foaie == null) div("butoane") {
        buton(d.inchide, plin = d.buton == null) { inchide() }
        if (d.buton != null) e("button", if (d.periculos) "buton rosu" else "buton plin", "type" to "button") { +d.buton; apasa { inchide(); d.da() } }
    }
}

/** Submeniul facturilor. „factura” și celelalte rute ale lui țin aprins rândul potrivit. */
private val FACTURI = listOf(Triple("Emise", "facturi", setOf("facturi", "doc", "docnou", "factura", "facturanoua")), Triple("Facturi și plăți", "plati", setOf("plati")), Triple("Primite", "primite", setOf("primite", "primita")), Triple("Clienți", "clienti", setOf("clienti", "clientf")), Triple("Produse și stoc", "produse", setOf("produse", "produs")), Triple("Setările facturilor", "facturare", setOf("facturare", "conectare", "spv")))
private fun Fel.principalPc() {
    val e = ecran ?: ecranul(ruta).also { ecran = it }; val r = ruta.substringBefore("/"); val c = S.cont!!
    div("birou") {
        e("nav", "lat2", "aria-label" to "Meniu") {
            fun Fel.leg(t: String, i: String?, h: String, ales: Boolean, clasa: String? = null) = e("a", clasa, "href" to "#/$h", "aria-current" to if (ales) "page" else null) { if (i != null) simbol(i); t("span", null, t) }
            e("a", "marca2", "href" to "#/acasa") { logo(); t("span", null, "ȚinCont") }
            if (S.evidenta != null) {
                val inFacturi = r in deFacturi || r == "facturi" || r in setOf("primite", "conectare"); val gata = S.facturare?.gata == true
                for (f in filePC) {
                    leg(f.nume, f.simbol, f.ruta, r == f.ruta || f == facturi && inFacturi || f.ruta == "registru" && r in setOf("adauga", "extras", "oblio", "verificare") || f.ruta == "taxe" && r == "declaratie" || f.ruta == "termene" && r in setOf("termen", "inventar"))
                    if (f == facturi && inFacturi) div("submeniu") { for ((t, h, l) in FACTURI) if (gata || h in setOf("facturi", "plati", "facturare")) if (h != "primite" || S.facturare?.anaf?.disponibil == true) leg(t, null, h, r in l) }
                }
            }
            div("gol3")
            if (c.admin) { val a = e is AdminEcran; leg("Administrare", "shield", "admin", a); if (a) div("submeniu") { leg("Panou", null, "admin", r == "admin" || r != "clienti-admin" && r != "client"); leg("Clienți", null, "clienti-admin", r == "clienti-admin" || r == "client") } }
            if (S.evidenta != null) { leg("Cum fac?", "help_outline", "cumfac", r in setOf("cumfac", "subiect")); leg("Setări", "settings", "setari", r in setOf("setari", "abonament", "sterge")) }
            div("om") { t("span", "bulina", (S.evidenta?.nume ?: c.email).trim().take(1).uppercase()); div { t("b", null, S.evidenta?.nume ?: "Administrator"); t("small", null, c.email) } }
        }
        div("corp") {
            div("sus2") {
                if (S.evidenta != null) e("button", "cauta3", "type" to "button") { simbol("search"); t("span", null, "Caută client, factură, sumă sau întrebare"); t("kbd", null, "Ctrl K"); apasa { if (S.acces) Cautare.deschide() } }
                div("gol3"); ib(if (Tema.eIntunecata) "light_mode" else "dark_mode", if (Tema.eIntunecata) "Tema luminoasă" else "Tema întunecată") { Tema.alege(if (Tema.eIntunecata) "luminoasa" else "intunecata") }
                if (S.evidenta != null) { bt("Încasare sau plată", "add", href = if (S.acces) "adauga/0" else "abonament"); if (S.facturare == null || S.facturare?.gata == true || S.firmaOblio != null) bt("Factură nouă", "note_add", "p", if (!S.acces) "abonament" else if (S.facturare?.gata == false && S.firmaOblio != null) "facturanoua" else "docnou") }
            }
            e("main", null, cheie = "e${e.hashCode()}") {
                if (e !is AcasaEcran || !e.primaZi) e("header") {
                    e.inapoiPc?.let { ib("arrow_back", if (e.cuRenunta) "Renunță" else "Înapoi", it) }
                    div { t("h1", null, e.titlu); e.sub?.let { t("p", null, it) } }
                    div("act2") { with(e) { actiuniPc() } }
                }
                div("cont2") { with(e) { continutPc() } }
            }
        }
    }
}

fun porneste() {
    S.lucru.launch {
        try { S.improspateaza() } catch (e: Throwable) { if (e !is Refuz || e.cod != 401) { console.error(e); S.eroare = e.mesaj; deseneaza(); return@launch } }
        S.pornita = true; mesajDupaReincarcare(); ascultaFilele(); deseneaza()
        dinEmail?.let { dinEmail = null; intraDinEmail(it) }
        S.verificaOblio()
    }
}
fun main() {
    if (jsTypeOf(js("globalThis.document")) == "undefined") return   // în teste rulează doar motorul
    citesteRuta()
    window.addEventListener("hashchange", { citesteRuta() })
    window.addEventListener("beforeunload", { if (ecran?.schimbat == true && S.cont != null && !S.previzualizare) { it.preventDefault(); it.asDynamic().returnValue = "" } })
    // La întoarcerea în filă poate exista ceva nou de pe telefon sau un abonament abia plătit.
    document.addEventListener("visibilitychange", {
        if (document.asDynamic().visibilityState == "visible" && S.pornita && !S.lucreaza) S.lucru.launch { try { S.improspateaza(); deseneaza(); S.verificaOblio() } catch (_: Throwable) { deseneaza() } }
    })
    window.setInterval({ if (S.treceZiua()) deseneaza() }, 30_000)
    Cautare.asculta(); var eraPc = pc; fun clasa() { document.documentElement!!.classList.toggle("pc", pc) }; clasa()
    window.addEventListener("resize", { if (pc != eraPc) { eraPc = pc; clasa()
        // Listele au altă așezare și alte date pe calculator: se deschid din nou, dacă nu e nimic nesalvat în ele.
        if (ecran?.schimbat != true && ecran.let { it is FacturiEcran || it is ClientiEcran || it is ProduseEcran || it is CumFacEcran || it is AdminEcran || it is ProdusEcran || it is ClientFacturaEcran || it is PrimitaEcran || it is SubiectEcran || it is ClientEcran || it is SetariEcran || it is MeniuSetariEcran || it is MeniuFacturiEcran || it is FacturareEcran }) ecran = null
        deseneaza() } })
    porneste(); deseneaza()
}
