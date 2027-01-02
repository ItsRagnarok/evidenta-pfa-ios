package web

import org.w3c.dom.HTMLInputElement
import org.w3c.files.File
import ro.evidentapfa.core.*

// Piesele de telefon: rânduri de listă, foi care urcă de jos, file. Cartelele, butoanele și câmpurile sunt comune cu versiunea de calculator.

/** Un rând de listă. fel: „o” urgent, „n” stins, gol obișnuit. */
fun Fel.rt(titlu: String, sub: String? = null, suma: String? = null, href: String? = null, simbol: String? = null, fel: String = "", plus: Boolean = false, sageata: Boolean = false, rosu: Boolean = false, cheie: String? = null, stanga: (Fel.() -> Unit)? = null, dreapta: (Fel.() -> Unit)? = null, jos: (Fel.() -> Unit)? = null, apasa: (() -> Unit)? = null) =
    e(if (href != null) "a" else if (apasa != null) "button" else "div", "rt" + if (rosu) " rosu" else "", "href" to href?.let { if (it.startsWith("/") || it.startsWith("http")) it else "#/$it" }, "type" to if (href == null && apasa != null) "button" else null, "disabled" to if (href == null && apasa != null && S.lucreaza) "" else null, "target" to if (href?.startsWith("http") == true) "_blank" else null, "rel" to if (href?.startsWith("http") == true) "noopener noreferrer" else null, cheie = cheie) {
        stanga?.invoke(this); if (simbol != null) e("span", "patrat mic3 $fel") { simbol(simbol) }
        div("text") { t("b", null, titlu); if (!sub.isNullOrEmpty()) t("small", null, sub); if (jos != null) div("sub3", f = jos) }
        if (suma != null) t("b", "nr2" + if (plus) " plus" else "", suma); dreapta?.invoke(this)
        if (sageata) simbol("chevron_right", "s mic sters"); if (apasa != null) apasa(apasa)
    }
/** File cu adresa lor, ca „înapoi” din browser să meargă firesc. */
fun Fel.fileLeg(ales: String, l: List<Pair<String, String>>, nume: String) = e("nav", "segmente file3", "aria-label" to nume) { for ((h, t) in l) e("a", null, "href" to "#/$h", "aria-current" to if (h == ales) "page" else null) { +t } }
fun Fel.cipuri(ales: String, l: List<Pair<String, String>>, nume: String, f: (String) -> Unit) = div("filtre cipuri", "role" to "radiogroup", "aria-label" to nume) { for ((k, t) in l) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${k == ales}") { +t; apasa { f(k) } } }
/** Buton care deschide camera sau fișierele. */
fun Fel.bFisier(text: String, simbol: String, fel: String, accept: String, camera: Boolean = false, f: (File) -> Unit) = e("label", "bt $fel fisier2") { simbol(simbol); t("span", null, text)
    e("input", null, "type" to "file", "accept" to accept, "capture" to if (camera) "environment" else null, "aria-label" to text) { la("change") { val i = it.target as HTMLInputElement; val x = i.files?.item(0); if (x != null) { if (x.size.toDouble() > 30_000_000) S.eroare = "Fișierul e prea mare. Maximul este 30 MB." else f(x) }; i.value = "" } } }
/** O foaie care urcă de jos. Se închide atingând în afara ei sau când se schimbă ecranul. */
fun foaie(titlu: String?, text: String? = null, clasa: String = "", f: Fel.() -> Unit) { S.dialog = Dialog(titlu, text, foaie = "foaie3 $clasa", continut = f) }
fun inchideFoaia() { if (S.dialog?.foaie != null) S.dialog = null }
fun Fel.campSuma(v: String, titlu: String = "Suma, lei", schimba: (String) -> Unit) = campText(titlu, v, "text", "inputmode" to "decimal", "class" to "bani", "placeholder" to "0,00", schimba = schimba).also { it.atribute["class"] = "camp suma4" }
/** Atingerea din afara ferestrei, nu cea din marginea ei. */
fun inAfara(ev: org.w3c.dom.events.Event): Boolean { if (ev.target != ev.currentTarget) return false; val r = (ev.currentTarget as org.w3c.dom.Element).getBoundingClientRect(); val m = ev as org.w3c.dom.events.MouseEvent; return m.clientX < r.left || m.clientX > r.right || m.clientY < r.top || m.clientY > r.bottom }
/** De la 20 în sus, numărul cere „de”. */
fun numarat(n: Int, una: String, multe: String) = if (n == 1) una else if (n == 0 || n % 100 in 1..19) "$n $multe" else "$n de $multe"
/** „1–31 decembrie 2026”, „3 noiembrie – 22 decembrie 2026”. */
fun interval(a: Zi, b: Zi) = if (a == b) a.text else if (a.an == b.an && a.luna == b.luna) "${a.zi}–${b.text}" else (if (a.an == b.an) "${a.zi} ${a.numeLuna}" else a.text) + " – " + b.text
fun Fel.ziPatrat(z: Zi, urgent: Boolean) = e("span", "patrat zi3" + if (urgent) " o" else "") { t("b", null, "${z.zi}"); t("span", null, z.lunaScurta) }

/** Butonul din mijlocul barei de jos. */
fun ceAdaugi() { if (!S.acces) { du("abonament"); return }
    fun inchideSi(r: String) { inchideFoaia(); gataEcran(r) }
    foaie("Ce adaugi?") {
        e("label", "poza3 fisier2") { e("span", "patrat") { simbol("photo_camera") }; div { t("b", null, "Fotografiază un bon"); t("span", null, "Se completează singur") }
            e("input", null, "type" to "file", "accept" to "image/*", "capture" to "environment", "aria-label" to "Fotografiază un bon") { la("change") { val i = it.target as HTMLInputElement; i.files?.item(0)?.let { x -> S.bon = x; S.felNou = true; inchideSi("adauga/0") }; i.value = "" } } }
        div("patru") { fun Fel.a(i: String, t: String, f: () -> Unit) = e("button", null, "type" to "button") { e("span", "patrat mic3") { simbol(i) }; t("b", null, t); apasa(f) }
            val doarOblio = S.facturare?.gata == false && S.firmaOblio != null
            a("note_add", "Factură nouă") { inchideSi(if (doarOblio) "facturanoua" else "docnou") }; a("download", "Încasare") { S.felNou = false; inchideSi("adauga/0") }; a("payments", "Plată") { S.felNou = true; inchideSi("adauga/0") }; a("account_balance", "Extras bancar") { inchideSi("extras") } }
    } }

private val TABURI = listOf(Triple("acasa", "Acasă", "home"), Triple("registru", "Registru", "list"), Triple("+", "Adaugă", "add"), Triple("facturi", "Facturi", "description"), Triple("taxe", "Taxe", "percent"))
val RADACINI = setOf("acasa", "registru", "facturi", "primite", "plati", "taxe")
fun Fel.taburi(r: String) = e("nav", "taburi", "aria-label" to "Meniu") { for ((h, t, i) in TABURI) if (h == "+") e("button", null, "type" to "button", "aria-label" to "Adaugă") { simbol(i); apasa { ceAdaugi() } }
    else e("a", null, "href" to "#/$h", "aria-current" to if (h == r || h == "facturi" && r in setOf("primite", "plati")) "page" else null) { simbol(i); t("span", null, t) } }
fun Fel.telefon(e: Ecran, r: String) { val rad = S.evidenta != null && r in RADACINI
    div("birou tel" + if (rad) " cu-taburi" else "") {
        e("main", if (e is AcasaEcran) "acasa2" else null, cheie = "e${e.hashCode()}") {
            if (e !is AcasaEcran) e("header", if (rad) "rad" else null) {
                if (!rad) e.inapoi?.let { ib("arrow_back", if (e.cuRenunta) "Renunță" else "Înapoi", it) }
                div { t("h1", null, if (rad && r in setOf("primite", "plati")) "Facturi" else e.titlu); e.subTel?.let { t("p", null, it) } }
                div("act2") { with(e) { actiuni() } }
            }
            div("cont2") { with(e) { continut() } }
        }
        if (e.areJos) div("jostel") { with(e) { jos() } }
        if (rad) taburi(r)
    } }

/** Clienți, produse și setările facturilor, de pe telefon. */
class MeniuFacturiEcran : Ecran() {
    override val titlu = "Pentru facturi"; override val inapoi = "facturi"; private var pornit = false; private var nClienti: Int? = null; private var produse: List<ProdusFacturare>? = null
    private suspend fun numara() { nClienti = clientii().size; produse = listaProduselor() }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { if (S.facturare == null) S.iaFacturare(); if (S.facturare?.gata == true) { aduOdataDinOblio(); numara() } } }
        val f = S.facturare ?: return; val a = f.anaf
        if (f.gata) cart { rt("Clienți", nClienti?.let { if (it == 0) "Se țin minte singuri" else "$it, cu date gata puse" }, href = "clienti", simbol = "account_circle", sageata = true)
            rt("Produse și stoc", produse?.let { l -> val s = l.count { it.stoc && it.cantitate <= 3000 }; if (l.isEmpty()) "Se țin minte singure" else "${l.size}" + if (f.stoc && s > 0) (if (s == 1) ", unul se termină" else ", $s se termină") else "" }, href = "produse", simbol = "shopping_cart", sageata = true)
            if (S.firmaOblio != null) rt("Adu clienții și produsele din Oblio", "Doar ce nu ai deja aici", simbol = "download", sageata = true) { S.fa { val (c, p) = aduDinOblio(); numara(); S.spune(MutareOblio.spune(c, p)) } } }
        cart { if (f.gata) rt("Cum arată factura", f.modele.firstOrNull { it.cheie == f.model }?.nume + if (f.sigla != null) ", cu siglă" else "", href = "model", simbol = "visibility", sageata = true)
            rt("Datele tale și seriile", f.seriiDe("factura").firstOrNull()?.let { "Urmează ${it.text}" }, href = "facturare", simbol = "settings", sageata = true)
            if (f.gata && a.disponibil) rt("SPV, e-Factura", if (a.legat && a.cui == f.emitent.cui) "Conectat" else if (a.expirat) "Legătura a expirat" else "Neconectat", href = "conectare", simbol = "verified_user", fel = if (a.legat) "" else "o", sageata = true)
            rt("Oblio", if (S.firmaOblio != null) "Conectat" else "Dacă facturezi acolo", href = "oblio", simbol = "download", sageata = true) }
        if (f.gata) cart("La fiecare factură") { if (a.legat) comutator("Trimite singură în SPV", f.trimiteSPV) { v -> S.fa { salveazaFacturare(f.copy(trimiteSPV = v)) } }; comutator("Țin și stocul. Scade singur.", f.stoc) { v -> S.fa { salveazaFacturare(f.copy(stoc = v)) } } }
    }
    override fun Fel.continutPc() = continut()
}

/** Setările de pe telefon: câte un ecran pentru fiecare lucru. */
class MeniuSetariEcran : Ecran() {
    override val titlu = "Setări"; override val inapoi = "acasa"
    override fun Fel.continut() {
        val e = S.evidenta!!; val s = S.cont!!; val a = S.abonare; val p = e.persoana
        e("a", "eu3", "href" to if (s.admin) "#/admin" else "#/abonament") { t("span", "bulina", e.nume.trim().take(1).uppercase()); div { t("b", null, e.nume); t("small", null, s.email) }; et(if (s.admin) "Administrator" else if (a == StareAbonament.proba) (if (s.apple) "Gratuit" else "24h gratuit") else if (a == StareAbonament.activ) (if (s.anual) "Anual" else "Lunar") else "Gratuit", "p3") }
        cart {
            if (s.admin) rt("Administrare", "Conturile, abonamentele și plățile clienților", href = "admin", simbol = "shield", sageata = true)
            rt("Activitatea", "${e.profil.forma.nume}, ${if (e.regim(S.azi.an) == Regim.real) "sistem real" else "normă de venit"}", href = "activitate", simbol = "business", sageata = true)
            rt("Situația ta și salarii", listOfNotNull(if (e.angajari.isNotEmpty() || e.salarii(S.an) > Bani.zero) "Angajat" else null, if (p.pensionar) "Pensionar" else null, if (p.elevSauStudent) "Elev sau student" else null).joinToString(", ").ifEmpty { "Contează la CAS și CASS" }, href = "situatie", simbol = "work", sageata = true)
            if (!s.admin) rt("Abonament", if (a == StareAbonament.activ) (if (s.apple) "Din App Store, activ" else "Activ") + " până pe ${ziua(s.platitPana)}" else if (a == StareAbonament.proba) "Gratuit până ${candva(s.seTaxeaza)}" else "Perioada gratuită, ${ramas(s.accesPana)}", href = "abonament", simbol = "credit_card", sageata = true)
        }
        cart { rt("Dispozitive", "Unde ești conectat", href = "dispozitive", simbol = "phone_android", sageata = true); rt("Descarcă pentru Android", "Același cont, aceleași date", href = "/descarca", simbol = "download", sageata = true) }
        cart("Tema") { segmente(Tema.ACUM, listOf("" to "Automată", "luminoasa" to "Luminoasă", "intunecata" to "Întunecată"), "Tema") { Tema.alege(it) } }
        cart { rt("Import din Oblio", "Încasările deja plătite", href = if (S.acces) "oblio" else "abonament", simbol = "download", sageata = true); rt("Copie de siguranță", "Salvezi sau aduci înapoi", href = "copie", simbol = "restore", sageata = true); rt("Cum fac?", "Răspunsuri pe scurt", href = "cumfac", simbol = "help_outline", sageata = true) }
        cart { rt("Ieși din cont", "Datele rămân în cont", simbol = "logout", fel = "n", sageata = true) { cereIesirea() }; rt("Șterge contul", null, href = "sterge", simbol = "delete", fel = "n", sageata = true, rosu = true) }
    }
}
fun cereIesirea(nesalvat: Boolean = false) = confirma("Ieși din cont?", "Datele rămân în contul tău și le găsești când intri din nou." + if (nesalvat) " Setările nesalvate se pierd." else "", "Ieși", false) { S.fa { iesi() } }
