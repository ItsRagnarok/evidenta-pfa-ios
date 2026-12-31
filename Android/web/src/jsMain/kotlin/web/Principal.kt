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
    val p = r.split("/"); if (p[0] != "adauga") S.dinPrimita = null; if (p[0] != "docnou") { S.tipNou = null; S.pentruIncasare = null }
    val id = p.getOrNull(1)
    // Administratorul fără evidență proprie vede doar conturile clienților.
    if (S.cont?.admin == true) { if (p[0] == "client") return if (pc) AdminEcran(true, id) else ClientEcran(id.orEmpty()); if (p[0] == "clienti-admin") return AdminEcran(true); if (p[0] == "admin" || S.evidenta == null) return AdminEcran() }
    return when (p[0]) {
        "registru" -> RegistruEcran(id?.toIntOrNull(), p.getOrNull(2)?.toIntOrNull()); "taxe" -> TaxeEcran(); "termene" -> TermeneEcran()
        "adauga" -> AdaugaEcran(id?.toIntOrNull() ?: 0); "setari" -> SetariEcran(); "sterge" -> StergeEcran(); "oblio" -> OblioEcran(); "extras" -> ExtrasEcran(); "facturi" -> FacturiEcran(); "primite" -> FacturiEcran("primite"); "conectare" -> ConectareEcran(); "plati" -> PlatiEcran(); "factura" -> FacturaEcran(id.orEmpty()); "facturanoua" -> FacturaNouaEcran(); "doc" -> DocumentEcran(id.orEmpty()); "docnou" -> DocumentNouEcran(id); "facturare" -> FacturareEcran(); "primita" -> if (pc) FacturiEcran("primite", id) else PrimitaEcran(id.orEmpty()); "spv" -> LegareAnafEcran(r.substringAfter("spv/").substringBeforeLast("/"), r.substringAfterLast("/")); "produse" -> ProduseEcran(); "produs" -> if (pc) ProduseEcran(id) else ProdusEcran(id.orEmpty()); "clienti" -> ClientiEcran(); "clientf" -> if (pc) ClientiEcran(id) else ClientFacturaEcran(id.orEmpty()); "abonament" -> AbonamentEcran()
        "termen" -> GhidTermen(id.orEmpty()); "inventar" -> InventarEcran(id?.toIntOrNull() ?: S.azi.an); "declaratie" -> DeclaratieEcran(id?.toIntOrNull() ?: S.an)
        "cumfac" -> CumFacEcran(); "subiect" -> if (pc) CumFacEcran(id) else SubiectEcran(id.orEmpty())
        else -> AcasaEcran()
    }
}
private fun citesteRuta() {
    val r = window.location.hash.removePrefix("#/").ifEmpty { "acasa" }
    if (r.startsWith("intra/")) { ruta = "acasa"; ecran = null; dinEmail = r; if (S.pornita) { dinEmail = null; intraDinEmail(r) }; return }
    if (r == ruta && ecran != null) return
    // Pe calculator, alegerea altui rând din aceeași listă schimbă doar detaliile din dreapta.
    if (pc && ecran?.schimbat != true && ecran?.primeste(r) == true) { ruta = r; deseneaza(); return }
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
        S.cont == null -> usa({ usaIntrare() }) { intrare() }
        S.eroareCitire != null -> div("pornire") { gol("error_outline", "Evidența nu poate fi citită", "Datele tale sunt neatinse în cont. ${S.eroareCitire}") }
        // Întâi cardul, apoi 24 de ore gratuite. Dacă plata nu trece, contul stă închis până se plătește.
        S.abonare == StareAbonament.nou -> usa({ usaCard() }) { cardIntai() }
        !S.acces && !(ruta == "sterge" && S.evidenta != null) -> if (pc) contInchisPc() else contInchis()
        S.evidenta == null && (!S.cont!!.admin || ruta == "incepe") -> usa({ usaPasi() }) { pornire() }
        else -> if (pc) principalPc() else principal()
    }
    if (Cautare.deschisa && S.evidenta != null) with(Cautare) { fereastra() }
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
                    leg(f.nume, f.simbol, f.ruta, r == f.ruta || f == facturi && inFacturi || f.ruta == "registru" && r in setOf("adauga", "extras", "oblio") || f.ruta == "taxe" && r == "declaratie" || f.ruta == "termene" && r in setOf("termen", "inventar"))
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
    Cautare.asculta(); var eraPc = pc; fun clasa() { document.documentElement!!.classList.toggle("pc", pc) }; clasa()
    window.addEventListener("resize", { if (pc != eraPc) { eraPc = pc; clasa()
        // Listele au altă așezare și alte date pe calculator: se deschid din nou, dacă nu e nimic nesalvat în ele.
        if (ecran?.schimbat != true && ecran.let { it is FacturiEcran || it is ClientiEcran || it is ProduseEcran || it is CumFacEcran || it is AdminEcran || it is ProdusEcran || it is ClientFacturaEcran || it is PrimitaEcran || it is SubiectEcran || it is ClientEcran }) ecran = null
        deseneaza() } })
    porneste(); deseneaza()
}
