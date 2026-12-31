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
/** Pornește de la capăt ecranul curent, de exemplu după ieșirea din cont. */
fun uitaEcranul() { ecran = null; plecarePermisa = false }

private fun ecranul(r: String): Ecran {
    val p = r.split("/"); if (p[0] != "adauga") S.dinPrimita = null
    val id = p.getOrNull(1)
    // Administratorul fără evidență proprie vede doar conturile clienților.
    if (S.cont?.admin == true) { if (p[0] == "client") return ClientEcran(id.orEmpty()); if (p[0] == "admin" || S.evidenta == null) return AdminEcran() }
    return when (p[0]) {
        "registru" -> RegistruEcran(id?.toIntOrNull()); "taxe" -> TaxeEcran(); "termene" -> TermeneEcran()
        "adauga" -> AdaugaEcran(id?.toIntOrNull() ?: 0); "setari" -> SetariEcran(); "sterge" -> StergeEcran(); "oblio" -> OblioEcran(); "extras" -> ExtrasEcran(); "facturi" -> FacturiEcran(); "plati" -> PlatiEcran(); "factura" -> FacturaEcran(id.orEmpty()); "facturanoua" -> FacturaNouaEcran(); "doc" -> DocumentEcran(id.orEmpty()); "docnou" -> DocumentNouEcran(id); "facturare" -> FacturareEcran(); "primita" -> PrimitaEcran(id.orEmpty()); "spv" -> LegareAnafEcran(r.substringAfter("spv/").substringBeforeLast("/"), r.substringAfterLast("/")); "produse" -> ProduseEcran(); "produs" -> ProdusEcran(id.orEmpty()); "clienti" -> ClientiEcran(); "clientf" -> ClientFacturaEcran(id.orEmpty()); "abonament" -> AbonamentEcran()
        "termen" -> GhidTermen(id.orEmpty()); "inventar" -> InventarEcran(id?.toIntOrNull() ?: S.azi.an); "declaratie" -> DeclaratieEcran(id?.toIntOrNull() ?: S.an)
        "cumfac" -> CumFacEcran(); "subiect" -> SubiectEcran(id.orEmpty())
        else -> AcasaEcran()
    }
}
private fun citesteRuta() {
    val r = window.location.hash.removePrefix("#/").ifEmpty { "acasa" }
    if (r.startsWith("intra/")) { ruta = "acasa"; ecran = null; dinEmail = r; if (S.pornita) { dinEmail = null; intraDinEmail(r) }; return }
    if (r == ruta && ecran != null) return
    if (ecran?.schimbat == true && !plecarePermisa) {
        val tinta = r
        window.location.hash = "/$ruta"
        confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele") { gataEcran(tinta) }
        deseneaza(); return
    }
    plecarePermisa = false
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
        S.cont == null -> intrare()
        ruta.startsWith("telefon/") -> intrarePeTelefon(ruta.removePrefix("telefon/"))
        S.eroareCitire != null -> div("pornire") { gol("error_outline", "Evidența nu poate fi citită", "Datele tale sunt neatinse în cont. ${S.eroareCitire}") }
        // Întâi cardul, apoi 24 de ore gratuite. Dacă plata nu trece, contul stă închis până se plătește.
        S.abonare == StareAbonament.nou -> cardIntai()
        !S.acces && !(ruta == "sterge" && S.evidenta != null) -> contInchis()
        S.evidenta == null && (!S.cont!!.admin || ruta == "incepe") -> pornire()
        else -> principal()
    }
    if (S.lucreaza) div("lucru", "role" to "progressbar", "aria-label" to "Se lucrează")
    div("mesaj", "role" to "status", "aria-live" to "polite") { S.mesaj?.let { +it } }
    if (S.pornita) S.eroare?.let { x -> fereastra(Dialog(null, x, inchide = "Am înțeles"), "eroare") { S.eroare = null } } ?: S.dialog?.let { x -> fereastra(x, "dialog${x.hashCode()}") { S.dialog = null } }
}
fun Fel.logo() = e("svg", "logo", "viewBox" to "0 0 1024 1024", "role" to "img", "aria-label" to "ȚinCont") {
    e("rect", null, "width" to "1024", "height" to "1024", "rx" to "230", "fill" to "#2337e0")
    e("path", null, "d" to "M272 190H752Q792 190 792 230V366H608V684L560 634L512 684L464 634L416 684V366H232V230Q232 190 272 190Z", "fill" to "#fff"); e("path", null, "d" to "M452 746H588L540 866H436Z", "fill" to "#ff9447")
}
private fun Fel.fereastra(d: Dialog, cheie: String, inchide: () -> Unit) = e("dialog", if (d.continut != null) "lat" else null, cheie = cheie) {
    nod.aparut = { if (!it.hasAttribute("open")) it.asDynamic().showModal() }
    la("cancel") { it.preventDefault(); inchide() }
    if (d.titlu != null) t("h2", null, d.titlu)
    if (d.text != null) t("p", null, d.text)
    d.continut?.invoke(this)
    div("butoane") {
        buton(d.inchide, plin = d.buton == null) { inchide() }
        if (d.buton != null) e("button", if (d.periculos) "buton rosu" else "buton plin", "type" to "button") { +d.buton; apasa { inchide(); d.da() } }
    }
}

private fun Fel.principal() {
    val e = ecran ?: ecranul(ruta).also { ecran = it }
    val laFile = S.evidenta != null && file.any { it.ruta == ruta.substringBefore("/") }
    div("cadru" + if (laFile) "" else " adanc") {
        e("nav", "lateral", "aria-label" to "Meniu") {
            e("a", "marca", "href" to "#/acasa") { logo(); t("span", null, "ȚinCont") }
            if (S.evidenta != null) e("a", "adauga", "href" to if (S.acces) "#/adauga/0" else "#/abonament") { simbol("add"); t("span", null, "Adaugă") }
            if (S.evidenta != null) div("file") { for (f in filePC) e("a", if (f in file) null else "doar-pc", "href" to "#/${f.ruta}", "aria-current" to if (ruta.substringBefore("/").let { r -> r == f.ruta || f == facturi && r in deFacturi }) "page" else null) { simbol(f.simbol); t("span", null, f.nume) } }
            div("jos") {
                if (S.cont!!.admin) e("a", null, "href" to "#/admin", "aria-current" to if (e is AdminEcran || e is ClientEcran) "page" else null) { simbol("shield"); t("span", null, "Administrare") }
                if (S.evidenta != null) e("a", null, "href" to "#/cumfac", "aria-current" to if (ruta == "cumfac") "page" else null) { simbol("help_outline"); t("span", null, "Cum fac?") }
                if (S.evidenta != null) e("a", null, "href" to "#/setari", "aria-current" to if (ruta == "setari") "page" else null) { simbol("settings"); t("span", null, "Setări") }
                e("button", null, "type" to "button") { simbol(if (Tema.eIntunecata) "light_mode" else "dark_mode"); t("span", null, if (Tema.eIntunecata) "Tema luminoasă" else "Tema întunecată"); apasa { Tema.alege(if (Tema.eIntunecata) "luminoasa" else "intunecata") } }
                t("small", null, S.cont!!.email)
            }
        }
        e("main", if (e is AcasaEcran) "acasa" else null) {
            if (e !is AcasaEcran) e("header") {
                e.inapoi?.let { r -> if (e.cuRenunta) e("a", "renunta", "href" to "#/$r") { +"Renunță" } else e("a", "rotund", "href" to "#/$r", "aria-label" to "Înapoi", "title" to "Înapoi") { simbol("arrow_back") } }
                t("h1", null, e.titlu)
                div("actiuni") { with(e) { actiuni() } }
            }
            div("continut", cheie = ruta) { with(e) { continut() } }
        }
    }
}

fun porneste() {
    S.lucru.launch {
        try { S.improspateaza() } catch (e: Throwable) { if (e !is Refuz || e.cod != 401) { console.error(e); S.eroare = e.mesaj; deseneaza(); return@launch } }
        S.pornita = true; deseneaza()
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
    porneste(); deseneaza()
}
