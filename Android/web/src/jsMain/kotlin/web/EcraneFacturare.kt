package web

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.w3c.dom.*
import org.w3c.files.Blob
import org.w3c.files.File
import ro.evidentapfa.core.*

private external fun encodeURIComponent(s: String): String
private suspend fun text(m: String, c: String, b: String? = null) = Server.brut(m, c, b).text().await()
private fun cheieNoua(): String = window.asDynamic().crypto.randomUUID().unsafeCast<String>()
private fun ziuaDin(iso: String?) = iso?.let(Zi::iso)?.text.orEmpty()
/** Prețul, așa cum se scrie într-un câmp. */
private fun pretScris(b: Long) = if (b == 0L) "" else Bani(b).text

/** Deschide un PDF într-o filă nouă. Fila se deschide pe loc, altfel browserul o blochează. */
private fun deschidePdf(ia: suspend () -> Blob) {
    val w = window.open("", "_blank")
    S.fa { try { val u = org.w3c.dom.url.URL.createObjectURL(ia()); if (w == null) throw EroareCuMesaj("Browserul a blocat fila nouă. Permite ferestrele pentru acest site.") else w.location.href = u } catch (e: Throwable) { w?.close(); throw e } }
}
/** Deschide fila ANAF și îi trimite fișierul. Browserul cere semnătura acolo; răspunsul rămâne în fila aceea. */
private fun trimiteDirect(ia: suspend () -> String, apoi: suspend () -> Unit = {}) {
    val nume = "anaf${kotlin.js.Date.now().toLong()}"; val w = window.open("", nume)
    S.fa {
        try {
            if (w == null) throw EroareCuMesaj("Browserul a blocat fila nouă. Permite ferestrele pentru acest site.")
            val r = Json.parseToJsonElement(ia()).jsonObject; val x = r.text("xml"); val i = x.indexOf('='); val f = document.createElement("form") as org.w3c.dom.HTMLFormElement; val c = document.createElement("textarea") as org.w3c.dom.HTMLTextAreaElement
            // Formularul de text scrie nume=valoare. Fișierul se taie la primul egal, deci ajunge la ANAF întreg.
            f.method = "post"; f.action = r.text("adresa"); f.enctype = "text/plain"; f.acceptCharset = "utf-8"; f.target = nume; c.name = x.substring(0, i); c.value = x.substring(i + 1); f.hidden = true; f.append(c); document.body!!.append(f); w.asDynamic().opener = null; f.submit(); f.remove()
        } catch (e: Throwable) { w?.close(); throw e }
        apoi()
    }
}
private suspend fun blob(m: String, c: String, b: String? = null, tip: String = "application/pdf") = Blob(arrayOf(Server.brut(m, c, b).arrayBuffer().await()), org.w3c.files.BlobPropertyBag(type = tip))
private suspend fun descarca(nume: String, b: Blob) { val u = org.w3c.dom.url.URL.createObjectURL(b); val a = document.createElement("a") as HTMLAnchorElement; a.href = u; a.download = nume; a.click(); window.setTimeout({ org.w3c.dom.url.URL.revokeObjectURL(u) }, 60_000) }

/** Toate facturile: cele făcute aici și cele neplătite din Oblio. */
class FacturiEcran : Ecran() {
    override val titlu = "Facturi"
    override val inapoi = "acasa"
    private var pornit = false
    private var tip = if (S.laPrimite) "primite" else "factura"
    private var documente: List<DocumentFactura>? = null
    private var primite: List<FacturaPrimita>? = null; private var ascunse = false
    private var dupa: String? = null
    private suspend fun ia(maiMult: Boolean = false) {
        if (!maiMult) { S.iaFacturare(); S.reiaProprii(); if (!S.previzualizare) pregateste() }
        if (S.facturare?.gata != true) return
        if (tip == "primite") { val x = FacturaPrimita.lista(text("GET", "/primite" + if (maiMult) "?dupa=${encodeURIComponent(dupa!!)}" else "")); primite = if (maiMult) primite.orEmpty() + x.facturi else x.facturi; dupa = x.dupa; return }
        val (l, d) = DocumentFactura.lista(text("GET", "/facturi?tip=$tip" + if (maiMult) "&dupa=${encodeURIComponent(dupa!!)}" else "")); documente = if (maiMult) documente.orEmpty() + l else l; dupa = d
    }
    override fun Fel.actiuni() { if (S.facturare?.gata == true) { e("a", "buton plin doar-pc", "href" to if (S.acces) "#/docnou" else "#/abonament") { simbol("add"); t("span", null, "Factură nouă") }; e("a", "rotund", "href" to "#/facturare", "aria-label" to "Setările facturilor", "title" to "Setările facturilor") { simbol("settings") } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; val oblio = S.firmaOblio != null
        if (f == null) { if (!S.lucreaza) gol("error_outline", "Facturile nu au venit", "Verifică internetul și deschide din nou."); return }
        fun Fel.spreplati() = grup { randText("Facturi și plăți", "compare_arrows", "Ce e plătit, ce nu și ce nu are factură", sageata = true) { du("plati") } }
        if (!f.gata && !oblio) {
            gol("description", "Fă facturile direct de aici", "Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura.")
            butonMare("Pornește facturarea") { du(if (S.acces) "facturare" else "abonament") }
            grup(null, "Dacă facturezi deja în Oblio și vrei să rămâi acolo, legi contul și le vezi aici.") { randText("Folosesc Oblio", "link_off", sageata = true) { du("oblio") } }
            spreplati(); return
        }
        val l = S.deIncasat
        if (l.isNotEmpty()) div("card oferta") { t("h2", null, "${FacturaDeIncasat.totalLei(l).text} lei de încasat"); e("p") { val z = l.count { it.intarziere(S.azi) > 0 }; t("span", null, (if (l.size == 1) "O factură neplătită" else "${l.size} facturi neplătite") + if (z == 0) "" else if (z == 1) ", una întârziată" else ", $z întârziate") } }
        spreplati()
        if (f.gata) {
            butonMare("Factură nouă", telefon = true) { du(if (S.acces) "docnou" else "abonament") }
            segmente(tip, listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe") + if (f.anaf.disponibil) listOf("primite" to "Primite") else emptyList(), "Ce documente") { tip = it; S.laPrimite = it == "primite"; documente = null; primite = null; S.fa { ia() } }
            if (tip == "primite") primitele(f)
            val d = documente
            if (d != null && d.isEmpty()) gol("inbox", if (tip == "factura") "Nicio factură încă" else if (tip == "proforma") "Nicio proformă încă" else "Nicio chitanță încă", if (tip == "chitanta") "Chitanța se face din factura plătită în numerar." else "Apasă Factură nouă. Durează sub un minut.")
            if (!d.isNullOrEmpty()) grup { for (x in d) randDocument(x); if (dupa != null) randText("Arată mai multe", "add", activ = !S.lucreaza) { S.fa { ia(true) } } }
        }
        if (oblio) {
            val o = l.filter { !it.id.startsWith("tc-") }
            grup(if (f.gata) "De încasat din Oblio" else null, if (f.gata) null else "Facturile noi se emit în Oblio.") {
                if (o.isEmpty()) randText("Toate facturile din Oblio sunt plătite", "check_circle")
                for (x in o) e("a", "rand", "href" to "#/factura/${x.id}", cheie = x.id) {
                    val z = x.intarziere(S.azi)
                    div("text") {
                        t("span", null, x.client); t("small", null, x.document + (x.scadenta?.let { ", scadentă pe ${scurta(it)}" } ?: ""))
                        if (x.dinRegistru != null) t("span", "eticheta pal", "Plătită, de marcat în Oblio") else if (z > 0) t("span", "eticheta", "Întârziată ${zile(z)}") else if (x.inSPV == false) t("span", "eticheta", "Netrimisă în SPV") else if (x.inSPV == true) t("span", "eticheta pal", "În SPV")
                    }
                    t("span", "suma", x.sumaText())
                }
            }
            if (!f.gata) { butonMare("Factură nouă în Oblio") { du(if (S.acces) "facturanoua" else "abonament") }; grup(null, "Cu o serie nouă, fără alt program. Clienții din Oblio se aduc cu o apăsare.") { randText("Facturează direct din ȚinCont", "auto_awesome", sageata = true) { du(if (S.acces) "facturare" else "abonament") } } }
        }
    }
    private fun Fel.primitele(f: Facturare) {
        val l = primite ?: return
        if (l.isEmpty() && !f.anaf.legat) { gol("inbox", "Facturile de la furnizori vin singure", "Conectezi o dată SPV și le vezi aici pe toate, timp de 12 luni. Le treci la cheltuieli dintr-o apăsare."); butonMare("Conectează SPV") { du("facturare") }; return }
        val v = if (ascunse) l else l.filter { it.stare != "ascunsa" }
        if (v.isEmpty()) gol("inbox", "Nicio factură primită încă", "Le căutăm singuri de câteva ori pe zi. ANAF le arată la câteva minute după ce le trimite furnizorul.")
        grup(null, "Le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.") {
            for (x in v) e("a", "rand", "href" to "#/primita/${x.id}", cheie = x.id) {
                val trecuta = S.evidenta?.registru?.let(x::inRegistru) != null
                div("text") { t("span", null, x.nume); t("small", null, x.numar + (Zi.iso(x.emisa)?.let { ", ${scurta(it)}" } ?: "")); t("span", if (x.stare == "noua" && x.seCheltuie && !trecuta) "eticheta" else "eticheta pal", x.eticheta(S.azi, trecuta)) }
                t("span", "suma", Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}")
            }
            if (dupa != null) randText("Arată mai multe", "add", activ = !S.lucreaza) { S.fa { ia(true) } }
            if (f.anaf.legat) randText("Caută acum în SPV", "refresh", activ = !S.lucreaza) { S.fa { val x = FacturaPrimita.lista(text("POST", "/primite")); primite = x.facturi; dupa = x.dupa; S.spune(if (x.noi == 0) "Nimic nou" else if (x.noi == 1) "A venit o factură" else "Au venit ${x.noi} facturi") } }
            if (l.any { it.stare == "ascunsa" }) comutator("Arată și cele ascunse", ascunse) { ascunse = it }
        }
    }
    private fun Fel.randDocument(x: DocumentFactura) = e("a", "rand", "href" to "#/doc/${x.id}", cheie = x.id) {
        div("text") {
            t("span", null, x.client); t("small", null, x.document + (if (x.tip == "storno") ", storno" else "") + ", " + (Zi.iso(x.emisa)?.let(::scurta) ?: ""))
            x.eticheta(S.azi)?.let { t("span", if (x.stare == "intarziata" || x.spv == false && x.stare in setOf("neplatita", "emisa")) "eticheta" else "eticheta pal", it) }
        }
        t("span", "suma", Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}")
    }
}

/** Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură. */
class PlatiEcran : Ecran() {
    override val titlu = "Facturi și plăți"
    override val inapoi = "facturi"
    private var pornit = false; private var primite: List<FacturaPrimita>? = null; private val toate = mutableSetOf<String>()
    private suspend fun ia() {
        S.iaFacturare(); S.reiaProprii(); val l = mutableListOf<FacturaPrimita>(); var dupa: String? = null
        if (S.facturare?.gata == true && S.facturare?.anaf?.disponibil == true) do { val x = FacturaPrimita.lista(text("GET", "/primite" + (dupa?.let { "?dupa=${encodeURIComponent(it)}" } ?: ""))); l += x.facturi; dupa = x.dupa } while (dupa != null && x.facturi.isNotEmpty() && l.size < 1_000)
        primite = l
    }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val e = S.evidenta ?: return; val p = primite
        if (p == null) { if (!S.lucreaza) { gol("error_outline", "Facturile nu au venit", "Verifică internetul și încearcă din nou."); butonMare("Încearcă din nou") { S.fa { ia() } } }; return }
        val x = FacturiSiPlati(e.registru, S.deIncasat, p, S.azi) { it in S.documente }
        if (x.totulSePotriveste) gol("check_circle", "Totul se potrivește", "Nicio factură neplătită și nicio mișcare fără factură în ultimele 12 luni.")
        parte("De primit de la clienți", x.totalDePrimit, x.dePrimit, "Când apar banii în extras, factura se marchează plătită.") { f ->
            val z = f.intarziere(S.azi); rand(if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}", f.client, f.document + (f.scadenta?.let { ", scadentă pe ${scurta(it)}" } ?: ""), if (z > 0) "Întârziată ${zile(z)}" else null, true, f.rest.text + if (f.inLei) "" else " ${f.moneda}")
        }
        parte("De plătit la furnizori", x.totalDePlatit, x.dePlatit, "Vin din SPV. După ce plătești, apasă factura și trece-o la cheltuieli.") { f ->
            val par = f.id in x.parPlatite; rand("primita/${f.id}", f.nume, f.numar + (f.scadenta?.let(Zi::iso)?.let { ", scadentă pe ${scurta(it)}" } ?: ""), if (par) "Pare plătită deja" else f.eticheta(S.azi).takeIf { it != "Nouă" }, !par, f.plata.text + if (f.moneda == "RON") "" else " ${f.moneda}")
        }
        parte("Bani intrați fără factură", x.totalIncasariFara, x.incasariFara, "Apasă încasarea și scrie numărul facturii sau al bonului. Dacă nu e venit din activitate, oprești asta tot acolo.") { o -> miscare(o, e.registru) }
        parte("Plăți fără factură", x.totalPlatiFara, x.platiFara, "Apasă plata și atașează factura. Fără ea nu e cheltuială.") { o -> miscare(o, e.registru) }
        grup(null, "Lista se face din facturi și din extrasul bancar. Cu cât extrasul e mai nou, cu atât e mai exactă.") { randText("Importă extrasul bancar", "account_balance", sageata = true) { du(if (S.acces) "extras" else "abonament") } }
    }
    private fun <T> Fel.parte(titlu: String, total: Bani, l: List<T>, subsol: String, rand: Fel.(T) -> Unit) {
        if (l.isEmpty()) return; val tot = titlu in toate || l.size <= 9
        grup("$titlu: ${total.text} lei", subsol) { for (x in if (tot) l else l.take(8)) rand(x); if (!tot) randText("Arată toate cele ${l.size}", "add") { toate += titlu } }
    }
    /** Din lunile închise se vede, dar nu se mai poate schimba. */
    private fun Fel.miscare(o: Operatiune, r: Registru) = rand(if (r.sePoateModifica(o.id)) "adauga/${o.id}" else null, o.explicatie, scurta(o.data), if (r.sePoateModifica(o.id)) null else "Lună închisă", false, o.suma.text)
    private fun Fel.rand(ruta: String?, nume: String, detaliu: String, eticheta: String?, tare: Boolean, suma: String) = e(if (ruta == null) "div" else "a", "rand", "href" to ruta?.let { "#/$it" }) {
        div("text") { t("span", null, nume); t("small", null, detaliu); if (eticheta != null) t("span", if (tare) "eticheta" else "eticheta pal", eticheta) }; t("span", "suma", suma)
    }
}

/** O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă. */
class PrimitaEcran(private val id: String) : Ecran() {
    override val titlu = "Factură primită"
    override val inapoi = "facturi"
    private var pornit = false; private var f: FacturaPrimita? = null
    private fun trece(x: FacturaPrimita, o: Operatiune?) = S.fa {
        val b = blob("GET", "/primite/$id/pdf")
        // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
        if (o != null && !S.evidenta!!.registru.sePoateModifica(o.id)) { S.trimiteDocument(o.id, b); f = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to "folosita").toString())); S.spune("Factura e atașată plății") }
        else { if (window.location.hash == "#/primita/$id") { S.dinPrimita = Triple(x, b, o?.id ?: 0); du("adauga/${o?.id ?: 0}") } }
    }
    private fun pune(stare: String) = S.fa { f = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to stare).toString())) }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere {
            var y = FacturaPrimita.dinJson(text("GET", "/primite/$id"))
            // Plata a fost salvată, dar semnul nu a ajuns atunci la server.
            if (y.stare == "noua" && S.evidenta?.registru?.let(y::inRegistru) != null) y = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to "folosita").toString()))
            f = y
        } }
        val x = f ?: return; val r = S.evidenta?.registru; val trecuta = r?.let(x::inRegistru)
        div("card oferta") { t("h2", null, x.suma); e("p") { t("span", null, "${x.nume}. ${x.eticheta(S.azi, trecuta != null)}") } }
        div("coloane") {
            div {
                grup {
                    randSuma("Număr", x.numar); fir("Emisă", ziuaDin(x.emisa)); x.scadenta?.let { fir("De plătit până la", ziuaDin(it)) }
                    if (x.seCheltuie && x.plata.valoare != x.total) randSuma("De plătit acum", x.plata.text, "Fără avansul plătit deja", tare = true)
                    if (x.furnizor.cui.isNotEmpty()) fir("CUI", x.furnizor.cui); if (x.furnizor.adresa.isNotEmpty()) fir("Adresa", x.furnizor.adresa)
                }
                if (x.linii.isNotEmpty()) grup("Ce ai cumpărat", if (x.tva != 0L) "Din total, TVA ${Bani(x.tva).text}. Nu îl deduci, deci intră tot la cheltuieli." else null) { for (l in x.linii) randSuma(l.nume.ifEmpty { "Fără denumire" }, Bani(l.valoare ?: 0).text, "${Cantitate.text(l.cant)} ${l.um} × ${Bani(l.pret).text}".replace("  ", " ")) }
            }
            div {
                if (trecuta != null) grup("E la cheltuieli", "Dacă o plătești în rate, treci și plata următoare.") {
                    randText(trecuta.explicatie, "check_circle", "${trecuta.data.text}, ${trecuta.suma.text} lei", sageata = r.sePoateModifica(trecuta.id)) { if (r.sePoateModifica(trecuta.id)) du("adauga/${trecuta.id}") }
                    randText("Trece încă o plată", "add", activ = !S.lucreaza) { if (S.acces) trece(x, null) else du("abonament") }
                } else if (x.stare == "noua" && x.seCheltuie) {
                    val p = r?.let { x.platiPotrivite(it) { y -> y in S.documente } }.orEmpty()
                    if (p.isNotEmpty()) grup("Ai plătit-o deja?", "Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea.") { for (o in p) randText(o.explicatie, "attach_file", "${o.data.text}, ${o.suma.text} lei", activ = !S.lucreaza) { if (S.acces) trece(x, o) else du("abonament") } }
                    butonMare(if (p.isEmpty()) "Trece la cheltuieli" else "Trece ca plată nouă") { if (S.acces) trece(x, null) else du("abonament") }
                    nota("Devine cheltuială în ziua în care o plătești, nu când o primești.")
                }
                x.lamurire?.let { nota(it) }
                grup("Documentul", x.pana?.let { "Se păstrează până pe ${ziuaDin(it)}." }) {
                    if (x.tip != "necitita") randText("Deschide PDF", "picture_as_pdf", activ = !S.lucreaza) { deschidePdf { blob("GET", "/primite/$id/pdf") } }
                    if (!x.original) randText("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.", "info")
                    else randText("Descarcă originalul cu sigiliul ANAF", "verified_user", activ = !S.lucreaza) { S.fa { descarca("Primita-${x.numar.replace(Regex("[^A-Za-z0-9.-]+"), "-")}-ANAF.zip", blob("GET", "/primite/$id/arhiva", tip = "application/zip")) } }
                }
                if (trecuta == null) grup {
                    if (x.stare == "folosita" && trecuta == null) randText("Nu e la cheltuieli, pune-o la noi", "undo", activ = !S.lucreaza) { pune("noua") }
                    else if (x.stare == "ascunsa") randText("Arată din nou în listă", "visibility", activ = !S.lucreaza) { pune("noua") }
                    else if (trecuta == null) randText("Ascunde din listă", "visibility_off", "Dacă nu e pentru activitatea ta", activ = !S.lucreaza) { pune("ascunsa") }
                }
            }
        }
    }
}

/** Un document emis: se vede, se trimite, se încasează sau se stornează. Nu se modifică. */
class DocumentEcran(private val id: String) : Ecran() {
    override val titlu get() = date?.first?.let { "${it.numeTip} ${it.document}" } ?: "Factură"
    override val inapoi = "facturi"
    private var pornit = false
    private var date: Pair<DocumentFactura, DetaliiFactura>? = null
    private var raspuns = ""; private var catre = ""; private var data = S.azi; private var suma = ""; private var lei = ""; private var mod = Mod.banca; private var chitanta = true; private var cheie = cheieNoua()
    private fun pune(j: String) { val x = DetaliiFactura.dinJson(j); date = x; catre = x.first.trimisa?.catre ?: x.second.continut.client.email; suma = Bani(x.first.rest).text; lei = ""; cheie = cheieNoua(); data = S.facturare?.ziua(S.azi) ?: S.azi }
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); pune(text("GET", "/facturi/$id")); vegheaza() }
    private var veghe: Job? = null
    /** Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori. */
    private fun vegheaza() { if (veghe?.isActive == true || !inLucru()) return; veghe = S.lucru.launch { for (i in 0 until 8) { delay(16_000); if (!deschis() || !inLucru()) return@launch; if (S.lucreaza) continue; try { val j = text("GET", "/facturi/$id"); if (S.lucreaza || !deschis()) continue; date = DetaliiFactura.dinJson(j); deseneaza(); if (date?.first?.anaf == "ok") S.reiaProprii() } catch (_: Throwable) { } } } }
    private fun inLucru() = date?.first?.anaf in setOf("trimite", "prelucrare")
    private fun deschis() = window.location.hash == "#/doc/$id"
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val (f, d) = date ?: return
        div("card oferta") { t("h2", null, f.suma); e("p") { t("span", null, listOfNotNull(f.client, f.eticheta(S.azi)).joinToString(". ")) } }
        grup {
            fir("Emisă", ziuaDin(f.emisa)); if (f.tip == "factura" && f.stare !in setOf("platita", "stornata")) f.scadenta?.let { fir("De plătit până la", ziuaDin(it)) }
            if (f.tip == "factura" && f.rest in 1 until f.total) fir("Rest de plată", Bani(f.rest).text + if (f.moneda == "RON") " lei" else " ${f.moneda}")
            d.continut.totalLei?.let { fir("În lei, la cursul BNR ${d.continut.curs}", "${Bani(it).text} lei") }; d.continut.pentru?.let { fir("Pentru", it) }; d.continut.referinta?.let { fir("Stornează", it) }
            for (l in d.continut.linii) randSuma(l.nume, l.suma.text, "${Cantitate.text(l.cant)} ${l.um} × ${Bani(l.pret).text}")
            d.stornata?.let { x -> randText("Vezi factura de storno", "undo", sageata = true) { du("doc/$x") } }; d.facturata?.let { x -> randText("Vezi factura făcută din ea", "description", sageata = true) { du("doc/$x") } }
        }
        if (f.tip == "proforma" && f.stare != "facturata") butonMare("Fă factura") { du(if (S.acces) "docnou/$id" else "abonament") }
        grup("Trimite", f.trimisa?.let { "Trimisă pe ${ziua(it.la)} la ${it.catre}." }) {
            randText("Deschide PDF", "picture_as_pdf") { deschidePdf { blob("GET", "/facturi/$id/pdf") } }
            if (jsTypeOf(window.navigator.asDynamic().canShare) == "function") randText("Trimite pe WhatsApp sau altundeva", "send") { S.fa { trimitePdf(f) } }
            if (S.facturare?.trimite == true) { campText("Emailul clientului", catre, "email") { catre = it }; randText(if (f.trimisa == null) "Trimite pe email" else "Trimite din nou pe email", "send", activ = '@' in catre && !S.lucreaza) { S.fa { val a = catre.trim(); pune(text("POST", "/facturi/$id/trimite", corp("catre" to a).toString())); S.spune("Emailul a plecat la $a") } } }
        }
        if (f.tip == "factura" && f.rest > 0) incasare(f)
        if (d.incasari.isNotEmpty()) grup("Plăți primite") { d.incasari.forEachIndexed { i, x -> randSuma(ziuaDin(x.data), Bani(x.suma).text, if (x.chitanta != null) "Chitanța ${x.document}" else if (x.tip == "Ordin de plata") "Prin bancă" else "Numerar", simbol = if (x.chitanta != null) "chevron_right" else "delete") {
            if (x.chitanta != null) du("doc/${x.chitanta}") else confirma("Scoți plata de pe factură?", "Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.", "Scoate plata") { S.fa { pune(text("DELETE", "/facturi/$id/incasare?i=$i")); S.reiaProprii() } }
        } } }
        if (f.tip in setOf("factura", "storno")) grup("e-Factura", d.lipsaXml ?: f.explicatieAnaf ?: if (S.facturare?.anaf?.legat == true) "Termenul e de 5 zile lucrătoare de la emitere." else "Fișierul se încarcă în Spațiul Privat Virtual, la RO e-Factura, în cel mult 5 zile lucrătoare de la emitere.") {
            f.stareAnaf?.let { randSuma("Stare", it) }
            if (f.sePoateTrimite && S.facturare?.anaf?.legat == true && d.lipsaXml == null) randText(if (f.anaf == null) "Trimite în SPV" else "Trimite din nou în SPV", "send", activ = !S.lucreaza) { S.fa { try { date = DetaliiFactura.dinJson(text("POST", "/facturi/$id/anaf")) } catch (e: Refuz) { if (e.cod != 401) { S.iaFacturare(); date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")) }; throw e }; S.reiaProprii(); vegheaza() } }
            if (f.anaf in setOf("trimite", "prelucrare")) randText("Verifică acum", "refresh", activ = !S.lucreaza) { S.fa { date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")); S.reiaProprii() } }
            if (f.anaf == "ok") randText("Descarcă factura cu sigiliul ANAF", "verified_user", activ = !S.lucreaza) { S.fa { descarca("${f.serie}-${f.numar}-ANAF.zip", blob("GET", "/facturi/$id/sigiliu", tip = "application/zip")) } }
            randText("Descarcă fișierul pentru ANAF", "download", activ = d.lipsaXml == null && !S.lucreaza) { S.fa { descarca("${f.serie}-${f.numar}.xml", blob("GET", "/facturi/$id/xml", tip = "application/xml")) } }
            val direct = S.facturare?.anaf?.let { it.direct && !it.legat } == true && d.lipsaXml == null && !peTelefon
            if (direct && f.spv == false && f.sePoateBifa) {
                randText(if (f.direct == null) "Trimite în SPV cu semnătura" else "Trimite din nou", "send", if (f.direct == null) "Direct la ANAF, din fereastra incognito, cu semnătura pornită." else "Doar dacă fila ANAF nu a arătat niciun răspuns.", activ = !S.lucreaza) { confirma("Trimiți ${f.document} în SPV?", (if (f.direct == null) "" else "Dacă ANAF a primit-o deja, ajunge de două ori. ") + "Se deschide ANAF și îți cere semnătura. Când apare răspunsul, apeși acolo Ctrl+A, apoi Ctrl+C, și îl lipești aici.", "Trimite", false) { trimiteDirect({ text("POST", "/facturi/$id/direct") }) { raspuns = ""; date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")) } } }
            }
            f.direct?.takeIf { direct || it.index != null }?.let { x ->
                x.index?.let { randSuma("Index ANAF", it) }
                if (x.stare == "ok") randText("Validată de ANAF", "verified_user") else {
                    if (x.index != null) linkuri(listOf(LinkGhid("Vezi dacă a validat-o", "https://webserviceapl.anaf.ro/prod/FCTEL/rest/stareMesaj?id_incarcare=${x.index}")))
                    campText("Lipește răspunsul ANAF", raspuns) { raspuns = it }; randText("Citește răspunsul", "check", activ = raspuns.isNotBlank() && !S.lucreaza) { S.fa { try { pune(text("POST", "/facturi/$id/raspuns", corp("text" to raspuns).toString())) } catch (e: Refuz) { date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")); throw e } finally { raspuns = "" }; S.reiaProprii(); S.spune(when { date!!.first.direct?.stare == "ok" -> "ANAF a validat factura"; date!!.first.spv == true -> "ANAF a primit factura"; else -> "ANAF a respins factura" }) } }
                }
            }
            if (!direct && f.spv == false && f.sePoateBifa && d.lipsaXml == null && !peTelefon) { linkuri(listOf(LinkGhid("Deschide pagina de încărcare din SPV", "https://spv.anaf.ro/spv/eFactura_v2/transmitere?language=ro"))); pasi(listOf("Descarcă fișierul de mai sus.", "În SPV, la Transmitere factură, lași UBL și alegi CUI-ul tău la CIF factură.", "Apeși Încarcă fișier, alegi ${f.serie}-${f.numar}.xml, apoi Transmitere XML factură.", "Te întorci aici și bifezi că ai încărcat-o.")) }
            f.spv?.takeIf { f.sePoateBifa }?.let { a -> comutator(if (f.anafManual) "E la ANAF, am verificat în SPV" else "Am încărcat-o la ANAF", a) { v -> S.fa { pune(text("POST", "/facturi/$id/spv", buildJsonObject { put("da", v) }.toString())); S.reiaProprii() } } } }
        if (f.tip == "factura" && f.stare != "stornata") grup(null, "O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.") { randText("Stornează factura", "undo", rosu = true, activ = !S.lucreaza) { confirma("Stornezi ${f.document}?", "Se emite o factură cu aceeași sumă, cu minus. " + (if (d.incasari.isNotEmpty()) "Dacă dai banii înapoi, treci plata și în registru." else "Nu mai apare la de încasat."), "Stornează") { S.fa { val x = DetaliiFactura.dinJson(text("POST", "/facturi/$id/storno", "{}")).first; S.reiaProprii(); S.spune("${x.document} e emisă"); gataEcran("doc/${x.id}") } } } }
    }
    private fun Fel.incasare(f: DocumentFactura) {
        val r = S.deIncasat.firstOrNull { it.id == "tc-$id" }?.dinRegistru; val inLei = f.moneda == "RON"
        if (r != null) { nota("Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru. Mai trebuie trecută pe factură."); butonMare("Trece plata pe factură") { S.fa { S.marcheaza(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document)); ia(); S.reiaProprii() } }; return }
        grup("A fost plătită", if (inLei) "Intră în registru ca venit." else "În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.") {
            campData("Data plății", data, S.azi) { data = it }; campBani(if (inLei) "Suma, lei" else "Suma, ${f.moneda}", suma) { suma = it }; if (!inLei) campBani("Suma în lei", lei) { lei = it }
            segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it }; if (mod == Mod.numerar && inLei) comutator("Fă și chitanța", chitanta) { chitanta = it }
        }
        butonMare("Trece încasarea") { if (!S.acces) du("abonament") else S.fa {
            val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită."); if (s.valoare > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${Bani(f.rest).text}.")
            val b = if (inLei) s else Bani.citeste(lei)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie și suma în lei.")
            // Întâi pe factură: aceeași plată trimisă din nou rămâne una singură, deci o reluare nu încurcă nimic.
            val c = mod == Mod.numerar && inLei && chitanta
            if (c) text("POST", "/facturi/$id/chitanta", buildJsonObject { put("suma", s.valoare); put("emisa", data.iso); put("cheie", cheie) }.toString())
            else text("POST", "/facturi/$id/incasare", buildJsonObject { put("data", data.iso); put("suma", s.valoare); put("tip", if (mod == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", f.document) }.toString())
            S.schimba { it.incasare(data, f.document, f.client, b, mod).first }; ia(); S.reiaProprii(); S.spune(if (c) "Chitanța e gata, iar încasarea e în registru" else "Încasarea e în registru")
        } }
    }
    private suspend fun trimitePdf(f: DocumentFactura) {
        val x: dynamic = js("({})"); x.files = arrayOf(File(arrayOf(blob("GET", "/facturi/$id/pdf")), "${f.serie}-${f.numar}.pdf", org.w3c.files.FilePropertyBag(type = "application/pdf"))); val n = window.navigator.asDynamic()
        if (n.canShare(x) != true) { descarca("${f.serie}-${f.numar}.pdf", blob("GET", "/facturi/$id/pdf")); return }
        try { n.share(x).unsafeCast<kotlin.js.Promise<Any?>>().await() } catch (e: Throwable) { if (e.asDynamic().name == "NotAllowedError") S.spune("PDF-ul e gata. Mai apasă o dată.") }
    }
}

private class LinieScrisa(var nume: String = "", var um: String = "buc", var cant: String = "1", var pret: String = "", var produs: String? = null) {
    val linie get() = LinieFactura(nume, um.ifBlank { "buc" }, Cantitate.citeste(cant) ?: 0, Bani.citeste(pret)?.valoare ?: 0, produs)
}
class DocumentNouEcran(private val dinProforma: String?) : Ecran() {
    override val titlu get() = if (tip == "proforma") "Proformă nouă" else "Factură nouă"
    override val inapoi = "facturi"
    override val cuRenunta get() = true
    private var pornit = false; private var gata = false
    private var clienti = emptyList<ParteFactura>(); private var produse = emptyList<ProdusFacturare>()
    private var tip = "factura"; private var client = ParteFactura(); private var ales = false; /** Clientul ales nu are adresa întreagă: rămân la vedere câmpurile, până alege altul. */ private var completeaza = false; private var linii = mutableListOf(LinieScrisa()); private var emisa = S.azi; private var scadenta = S.azi; private var serie: String? = null
    private var moneda = "RON"; private var curs = ""; private var cereCurs = false; private var mentiuni = ""; private var model = ""; private var cheie = cheieNoua(); private var cautat = ""
    override val schimbat get() = client.nume.isNotEmpty() || linii.any { it.nume.isNotEmpty() || it.pret.isNotEmpty() }
    private suspend fun ia() {
        if (S.facturare == null) S.iaFacturare(); val f = S.facturare!!; if (!f.gata) { gataEcran("facturare"); return }
        clienti = Json.parseToJsonElement(text("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }; produse = ProdusFacturare.lista(text("GET", "/facturare/produse"))
        S.iaFacturare(); emisa = S.facturare!!.ziua(S.azi); scadenta = emisa.plus(f.scadentaZile); mentiuni = f.mentiuni; model = f.model; linii[0].um = f.um; serie = f.seriiDe(tip).firstOrNull()?.serie
        if (dinProforma != null) { val (p, d) = DetaliiFactura.dinJson(text("GET", "/facturi/$dinProforma")); alege(d.continut.client); moneda = p.moneda; mentiuni = d.continut.mentiuni; linii = d.continut.linii.map { LinieScrisa(it.nume, it.um, Cantitate.text(it.cant), Bani(it.pret).text, it.produs) }.toMutableList() }
        gata = true
    }
    private fun alege(y: ParteFactura) { val x = y.cuJudetBun(); client = x; ales = true; completeaza = x.lipsaAdresei != null }
    private fun document(peste: Boolean = false) = DocumentNou(tip, client, linii.map { it.linie }, emisa, scadenta, serie, moneda, curs, mentiuni, model, dinProforma, peste, cheie)
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; if (!gata || f == null) return
        if (dinProforma == null) segmente(tip, listOf("factura" to "Factură", "proforma" to "Proformă"), "Ce faci") { tip = it; serie = f.seriiDe(it).firstOrNull()?.serie }
        div("coloane") { div { alegeClient(f) }; div { factura(f) } }
        for ((i, l) in linii.withIndex()) linie(i, l)
        grup { randText("Adaugă un rând", "add") { linii += LinieScrisa(um = f.um) } }
        val total = linii.map { it.linie }.totalFactura()
        div("card oferta") { t("h2", null, "Total ${total.text} ${if (moneda == "RON") "lei" else moneda}"); e("p") { t("span", null, "Neplătitor de TVA, deci fără TVA.") } }
        butonMare(if (tip == "proforma") "Emite proforma" else "Emite factura") { val n = document(); (n.lipsa ?: if (serie == null) "Adaugă întâi o serie, din Setările facturilor." else null)?.let { S.eroare = it; return@butonMare }
            if (linii.any { Cantitate.citeste(it.cant) == null }) { S.eroare = "Verifică numărul de bucăți."; return@butonMare }
            confirma(if (tip == "proforma") "Emiți proforma?" else "Emiți factura?", "${n.client.nume.trim()}, ${total.text} ${if (moneda == "RON") "lei" else moneda}. " + if (tip == "proforma") "Proforma e doar o ofertă, nu ajunge la ANAF." else "După emitere nu se mai schimbă; dacă e greșită, se stornează.", "Emite", false) { emite(n) } }
        grup { randText("Vezi cum arată", "visibility", activ = !S.lucreaza) { val n = document(); if (linii.any { it.nume.isBlank() || Cantitate.citeste(it.cant) == null }) { S.eroare = "Scrie întâi ce vinzi, pe fiecare rând." } else deschidePdf { blob("POST", "/facturi/pdf", n.json(true)) } } }
    }
    private fun Fel.alegeClient(f: Facturare) = grup("Client", client.atentie) {
        if (ales) { fir(client.detaliu.ifEmpty { "Client" }, client.nume); randText("Alege alt client", "swap_horiz") { client = ParteFactura(); ales = false; cautat = "" }; if (completeaza && tip == "factura") campParte(client, f, "") { client = it } else if (f.trimite) campText("Email", client.email, "email") { client = client.copy(email = it) }; return@grup }
        campText("Nume sau CUI", cautat) { cautat = it; val c = it.trim(); client = if (c.uppercase().removePrefix("RO").trim().let { x -> x.isNotEmpty() && x.all { y -> y in '0'..'9' } }) client.copy(cui = c, nume = "") else client.copy(nume = it, cui = "") }
        val c = cautat.trim().simplificat; if (c.length >= 2 || clienti.size <= 5) for (x in clienti.filter { c in it.nume.simplificat || c in it.cui.simplificat }.take(5)) randText(x.nume, "account_circle", x.detaliu.ifEmpty { null }) { alege(x) }
        if (client.cui.isNotEmpty()) randText("Ia datele de la ANAF", "download", "Numele și adresa se completează singure", activ = cifValid(client.cui) && !S.lucreaza) { S.fa { alege(ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to client.cui.uppercase().removePrefix("RO").trim()).toString()))) } }
        else if (client.nume.trim().length >= 2) { nota("Persoană fizică sau firmă din afara țării. Pentru o firmă din România scrie CUI-ul."); campParte(client, f, "") { client = it } }
    }
    private fun Fel.factura(f: Facturare) = grup(if (tip == "proforma") "Proforma" else "Factura") {
        val s = f.seriiDe(tip); if (s.size > 1) alegere("Seria și numărul", serie, s.map { it.serie to it.text }) { serie = it } else s.firstOrNull()?.let { randSuma("Numărul", it.text) } ?: randText("Adaugă o serie", "add", sageata = true) { du("facturare") }
        campData("Emisă pe", emisa, f.ziua(S.azi)) { emisa = it; if (scadenta < it) scadenta = it }; campData("De plătit până la", scadenta) { scadenta = it }
        alegere("Moneda", moneda, listOf("RON" to "Lei", "EUR" to "Euro", "USD" to "Dolari")) { moneda = it }; if (moneda != "RON" && cereCurs) campText("Cursul BNR", curs, "text", "inputmode" to "decimal", "placeholder" to "5,0000") { curs = it }
        alegere("Modelul", model, f.modele.map { it.cheie to it.nume }) { model = it }; campText("Mențiuni", mentiuni) { mentiuni = it }
    }
    private fun Fel.linie(i: Int, l: LinieScrisa) = grup(if (linii.size == 1) "Ce facturezi" else "Rândul ${i + 1}") {
        campText("Produs sau serviciu", l.nume) { l.nume = it; l.produs = null }
        val c = l.nume.trim().simplificat; if (l.produs == null) for (p in produse.filter { (c.length >= 2 && c in it.nume.simplificat || c.isEmpty() && produse.size <= 5) && it.nume != l.nume }.take(4)) randText(p.nume, "shopping_cart", "${Bani(p.pret).text} lei" + if (p.stoc && S.facturare!!.stoc) ", în stoc ${Cantitate.text(p.cantitate)} ${p.um}" else "") { l.nume = p.nume; l.um = p.um; l.pret = pretScris(p.pret); l.produs = p.id }
        div("trei") { campText("Bucăți sau ore", l.cant, "text", "inputmode" to "decimal") { l.cant = it }; campText("Unitatea", l.um, "text", "maxlength" to "10") { l.um = it }; campBani("Preț, ${if (moneda == "RON") "lei" else moneda}", l.pret) { l.pret = it } }
        if (linii.size > 1) { randSuma("Valoare", l.linie.suma.text); randText("Șterge rândul", "delete", rosu = true) { linii.removeAt(i) } }
    }
    private fun emite(n: DocumentNou): Unit = S.fa {
        try {
            val x = DetaliiFactura.dinJson(text("POST", "/facturi", n.json())).first; client = ParteFactura(); linii = mutableListOf(LinieScrisa()); S.iaFacturare(); S.reiaProprii(); S.spune("${x.document} e emisă"); gataEcran("doc/${x.id}")
        } catch (e: Refuz) {
            if (e.date?.get("cereCurs") != null) cereCurs = true
            val s = e.date?.get("lipsaStoc") as? JsonArray ?: throw e
            confirma("Nu ai destul în stoc", s.joinToString("\n") { it.jsonObject.let { y -> "${y.text("nume")}: ai ${Cantitate.text(y.text("ai").toLong())}, vinzi ${Cantitate.text(y.text("vrei").toLong())} ${y.text("um")}." }} + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.", "Emite oricum", false) { emite(n.copy(pesteStoc = true)) }
        }
    }
}
/** Datele unei părți: aceleași câmpuri la furnizor și la client. */
private fun Fel.campParte(p: ParteFactura, f: Facturare, nume: String, schimba: (ParteFactura) -> Unit) {
    if (nume == "denumire") campText("Numele de pe factură", p.denumire) { schimba(p.copy(denumire = it)) } else if (nume == "nume") campText("Nume", p.nume) { schimba(p.copy(nume = it)) }
    campText("Strada și numărul", p.adresa) { schimba(p.copy(adresa = it)) }; campText("Localitatea", p.oras, "text", "placeholder" to if (p.judet == "B") "Sector 1" else null) { schimba(p.copy(oras = it)) }
    if (p.tara == "RO") alegere("Județul", p.judet, listOf("" to "Alege") + f.judete.toList().sortedBy { it.second }) { schimba(p.copy(judet = it)) }
    if (nume != "denumire") alegere("Țara", p.tara, Facturare.TARI) { schimba(p.copy(tara = it, judet = "")) }; campText("Email", p.email, "email") { schimba(p.copy(email = it)) }; campText("Telefon", p.telefon, "tel") { schimba(p.copy(telefon = it)) }
}

/** Datele de pe factură, cum arată, seriile și gestiunea. */
class FacturareEcran : Ecran() {
    override val titlu get() = if (S.facturare?.gata == false) "Pornește facturarea" else "Setările facturilor"
    override val inapoi = "facturi"
    override val cuRenunta get() = true
    private var pornit = false; private var f: Facturare? = null; private var initial: Facturare? = null; private var nr = "1"; private var serie = "TC"
    private var serieNoua: String? = null; private var tipNou = "factura"; private var numarNou = "1"; private var sigla: String? = null
    override val schimbat get() = f != null && f != initial
    private suspend fun ia() {
        S.iaFacturare(); var x = S.facturare!!; pregateste()
        if (!x.gata) { val e = S.evidenta?.firma; var p = ParteFactura(cui = e?.cui.orEmpty(), denumire = e?.denumire ?: S.evidenta?.nume.orEmpty(), regCom = e?.regCom.orEmpty(), email = S.cont!!.email); if (cifValid(p.cui)) try { val a = ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to p.cui).toString())); p = p.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet) } catch (_: Throwable) { }; x = x.copy(emitent = p) }
        f = x; initial = x; if (x.sigla != null) iaSigla()
    }
    private suspend fun iaSigla() { sigla = org.w3c.dom.url.URL.createObjectURL(blob("GET", "/facturare/sigla", tip = "image/jpeg")) }
    override fun Fel.actiuni() { if (f != null) buton("Salvează") { salveaza() } }
    private fun salveaza() { val x = f ?: return; x.lipsa?.let { S.eroare = it; deseneaza(); return }
        val prima = S.facturare?.seriiDe("factura").isNullOrEmpty(); val n = nr.toIntOrNull(); if (prima && (serie.isBlank() || n == null || n < 1)) { S.eroare = "Scrie seria și de la ce număr pornești."; deseneaza(); return }
        S.fa { text("PUT", "/facturare", x.json()); if (prima) { val b = serie.trim().uppercase(); puneSerie("factura", b, n!!); if (x.serii.none { it.tip == "proforma" }) puneSerie("proforma", "${b.take(9)}P", 1); if (x.serii.none { it.tip == "chitanta" }) puneSerie("chitanta", "${b.take(9)}C", 1) }
            S.iaFacturare(); S.reiaProprii(); f = S.facturare; initial = f; S.spune("Salvat"); gataEcran("facturi") } }
    private suspend fun puneSerie(tip: String, s: String, n: Int, implicita: Boolean = false, inchisa: Boolean = false) = text("PUT", "/facturare/serie", buildJsonObject { put("tip", tip); put("serie", s); put("urmator", n); put("implicita", implicita); put("inchisa", inchisa) }.toString())
    private suspend fun dupaSerii() { S.iaFacturare(); f = f!!.copy(serii = S.facturare!!.serii); initial = initial!!.copy(serii = S.facturare!!.serii) }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val x = f ?: return; val e = x.emitent
        div("coloane") {
            div {
                grup("Datele tale") {
                    campText("CUI", e.cui, "text", "inputmode" to "numeric") { f = x.copy(emitent = e.copy(cui = it.trim())) }
                    randText("Ia datele de la ANAF", "download", activ = cifValid(e.cui) && !S.lucreaza) { S.fa { val a = ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to f!!.emitent.cui).toString())); f = f!!.copy(emitent = f!!.emitent.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet)) } }
                    campParte(e, x, "denumire") { f = x.copy(emitent = it) }; campText("Registrul Comerțului", e.regCom) { f = x.copy(emitent = e.copy(regCom = it)) }; campText("IBAN", e.iban) { f = x.copy(emitent = e.copy(iban = it)) }; campText("Banca", e.banca) { f = x.copy(emitent = e.copy(banca = it)) }
                }
                serii(x)
            }
            div {
                grup("Cum arată") {
                    div("modele", "role" to "radiogroup", "aria-label" to "Modelul facturii") { for (m in x.modele) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${m.cheie == x.model}") { e("img", null, "src" to "modele/${m.cheie}.png", "alt" to "", "loading" to "lazy"); t("span", null, m.nume); apasa { f = x.copy(model = m.cheie) } } }
                    div("culori", "role" to "radiogroup", "aria-label" to "Culoarea") { for (c in x.culori) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${c == x.culoare}", "aria-label" to "Culoarea $c", "style" to "background:$c") { apasa { f = x.copy(culoare = c) } } }
                    if (x.gata) { sigla?.let { s -> div("rand") { t("span", "text", "Sigla ta"); e("img", "sigla", "src" to s, "alt" to "Sigla de pe factură") } }
                        alegeFisier(if (sigla == null) "Pune sigla" else "Schimbă sigla", "photo_camera", "image/*") { s -> S.fa { Server.brut("PUT", "/facturare/sigla", siglaJpeg(s), "application/octet-stream"); S.iaFacturare(); f = f!!.copy(sigla = S.facturare!!.sigla); initial = initial!!.copy(sigla = S.facturare!!.sigla); iaSigla() } }
                        if (sigla != null) randText("Scoate sigla", "delete", rosu = true) { S.fa { text("DELETE", "/facturare/sigla"); sigla = null; f = f!!.copy(sigla = null); initial = initial!!.copy(sigla = null) } } }
                    randText("Vezi cum arată", "visibility", activ = !S.lucreaza) { deschidePdf { blob("POST", "/facturi/pdf", buildJsonObject { putJsonArray("linii") { for ((n, c, p) in listOf(Triple("Un serviciu de-al tău", 1000, 120000), Triple("Un produs", 2000, 4500))) addJsonObject { put("nume", n); put("cant", c); put("pret", p) } }; putJsonObject("emitent") { for ((k, v) in Json.parseToJsonElement(e.json()).jsonObject) put(k, v) }; putJsonObject("stil") { put("model", x.model); put("culoare", x.culoare) } }.toString()) } }
                }
                grup("La fiecare factură", if (x.gata) null else "Sigla o pui după ce salvezi.") { pas("Termen de plată: ${zile(x.scadentaZile)}", x.scadentaZile, 0..365, 5) { f = x.copy(scadentaZile = it) }; campText("Mențiuni", x.mentiuni) { f = x.copy(mentiuni = it) } }
                grup("Gestiune", "Dacă vinzi marfă: stocul scade la fiecare factură și se întoarce la storno.") { comutator("Țin și stocul", x.stoc) { f = x.copy(stoc = it) } }
                if (x.gata && x.anaf.disponibil) anaf(x)
                if (x.gata) grup("Listele tale") { randText("Produse și servicii", "shopping_cart", sageata = true) { du("produse") }; randText("Clienți", "account_circle", sageata = true) { du("clienti") }; if (S.firmaOblio != null) randText("Adu clienții din Oblio", "download", activ = !S.lucreaza) { S.fa { aduClientii() } } }
            }
        }
        if (!x.gata) butonMare("Gata, pot factura") { salveaza() }
    }
    private fun Fel.anaf(x: Facturare) = grup("SPV, e-Factura", if (x.anaf.legat) "Legătura e pentru CUI ${x.anaf.cui}" + (x.anaf.pana?.let { ", până pe ${ziua(it)}. Se prelungește singură." } ?: ".") else "Îți trebuie semnătura electronică înregistrată în SPV pentru activitatea ta. Te conectezi o singură dată, de pe calculatorul unde ai semnătura.") {
        val alt = x.anaf.legat && x.anaf.cui != S.facturare?.emitent?.cui; if (alt) nota("Pe facturi ai alt CUI, deci nu pleacă în SPV. Conectează din nou.")
        if (!x.anaf.legat || alt) { if (x.anaf.expirat) randText("Legătura a expirat", "warning"); if (peTelefon) { randText("Se face de pe calculator", "computer", "Acolo ai semnătura. Deschizi tincont.electrofield.ro cu același cont, la Facturi, apoi Setările facturilor."); randText("Copiază adresa", "content_copy") { copiaza("Adresa", "https://tincont.electrofield.ro/app/#/facturare") } } else randText("Conectează SPV", "verified_user", "Fă asta într-o fereastră incognito nouă. În cea obișnuită, SPV refuză des semnătura.", activ = !S.lucreaza) { if (schimbat) S.eroare = "Salvează întâi modificările." else S.fa { conecteazaSpv() } } }
        if (x.anaf.direct && !peTelefon && S.cont?.admin == true) randText("Trimite o factură de probă cu semnătura", "send", "Pe serverul de test al ANAF. Nu ajunge la nimeni.", activ = !S.lucreaza) { trimiteDirect({ text("POST", "/spv/proba-directa") }) }
        if (x.anaf.legat) {
            comutator("Trimite singură fiecare factură", x.trimiteSPV) { f = x.copy(trimiteSPV = it) }
            if (S.cont?.admin == true) randText("Trimite o factură de probă", "send", "Pe serverul de test al ANAF. Nu ajunge la nimeni.", activ = !S.lucreaza) { S.fa { S.dialog = Dialog("Proba cu ANAF", Json.parseToJsonElement(text("POST", "/spv/proba")).jsonObject.text("mesaj"), inchide = "Am înțeles") } }
            randText("Deconectează SPV", "link_off", rosu = true, activ = !S.lucreaza) { confirma("Deconectezi SPV?", "Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.", "Deconectează") { S.fa { text("DELETE", "/spv"); S.iaFacturare(); f = f!!.copy(anaf = S.facturare!!.anaf); initial = initial!!.copy(anaf = S.facturare!!.anaf) } } }
        }
    }
    private fun Fel.serii(x: Facturare) {
        if (x.seriiDe("factura").isEmpty()) { grup("Seria facturilor", "Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") { campText("Seria", serie, "text", "maxlength" to "10") { serie = it }; campText("Pornește de la numărul", nr, "text", "inputmode" to "numeric") { nr = it } }; return }
        for ((tip, nume) in listOf("factura" to "Serii de facturi", "proforma" to "Serii de proforme", "chitanta" to "Serii de chitanțe")) grup(nume) {
            for (s in x.seriiDe(tip)) randText(s.serie, if (s.implicita) "check_circle" else "radio_button_unchecked", "Urmează ${s.text}" + if (s.implicita) ". Se alege singură." else "") { S.dialog = Dialog(s.serie, if (s.implicita) "Seria aceasta se alege singură la documentele noi. O poți scoate; documentele emise rămân." else "O faci seria care se alege singură?", if (s.implicita) "Scoate seria" else "Alege-o", s.implicita) { S.fa { puneSerie(tip, s.serie, s.urmator, !s.implicita, s.implicita); dupaSerii() } } }
            if (serieNoua != null && tipNou == tip) { campText("Seria", serieNoua!!, "text", "maxlength" to "10") { serieNoua = it }; campText("Pornește de la numărul", numarNou, "text", "inputmode" to "numeric") { numarNou = it }; randText("Adaugă seria", "check", activ = serieNoua!!.isNotBlank() && numarNou.toIntOrNull() != null && !S.lucreaza) { S.fa { puneSerie(tip, serieNoua!!, numarNou.toInt()); serieNoua = null; numarNou = "1"; dupaSerii() } } }
            else randText("Adaugă o serie", "add") { tipNou = tip; serieNoua = ""; numarNou = "1" }
        }
    }
    private suspend fun aduClientii() { val c = mutableListOf<ClientFactura>(); while (c.size < 5_000) { val p = RaspunsuriOblio.clienti(text("GET", "/oblio/clienti?offset=${c.size}")); c += p; if (p.size < 250) break }; var n = 0; for (b in c.chunked(500)) n += Json.parseToJsonElement(text("POST", "/facturare/import", MutareOblio.clienti(b))).jsonObject.text("aduse").toInt(); S.spune(if (n == 1) "Un client adus din Oblio" else "$n clienți aduși din Oblio") }
}
private fun tine(cheie: String) = try { window.sessionStorage.getItem(cheie) } catch (_: Throwable) { null }
/** Trimite omul la conectare. Ora pornirii și varianta se țin minte în fila aceasta. */
private suspend fun conecteazaSpv(varianta: Int = 0) {
    val r = Json.parseToJsonElement(if (varianta == 0) text("POST", "/spv/leaga") else text("POST", "/spv/leaga", """{"varianta":$varianta}""")).jsonObject
    try { window.sessionStorage.setItem("spv", kotlin.js.Date.now().toString()); window.sessionStorage.setItem("spvVarianta", varianta.toString()); if (varianta > 0) window.sessionStorage.setItem("spvStare", r.text("stare")) else window.sessionStorage.removeItem("spvStare") } catch (_: Throwable) {}
    window.location.href = r.text("adresa")
}
/** Semnătura electronică stă pe calculator: de pe telefon sau tabletă conectarea la SPV nu are cum să reușească. */
private val peTelefon: Boolean get() { val n = window.navigator.asDynamic(); return Regex("Android|iPhone|iPad|iPod|Mobile").containsMatchIn(n.userAgent as String) || (n.platform == "MacIntel" && (n.maxTouchPoints as? Int ?: 0) > 1) }
/** Întoarcerea de la ANAF, după ce omul a ales semnătura. Codul e bun un minut, deci se folosește imediat. */
class LegareAnafEcran(private val cod: String, private val stare: String) : Ecran() {
    override val titlu = "Legătura cu SPV"
    override val inapoi = "facturare"
    private var pornit = false; private var gata = false
    /** Fără semnătură, ANAF refuză în 1-3 secunde. Cine alege semnătura și scrie codul nu termină sub 9. */
    private val varianta = tine("spvVarianta")?.toIntOrNull() ?: 0
    private val secunde = try { window.sessionStorage.getItem("spv")?.toDoubleOrNull()?.let { ((kotlin.js.Date.now() - it) / 1000).toInt() } } catch (_: Throwable) { null }
    private val cerut: Boolean? = secunde?.takeIf { it in 0..900 }?.let { it >= 9 }
    override fun Fel.continut() {
        // Codul se folosește o singură dată: la reîncărcarea paginii doar se arată cum a rămas.
        if (!pornit) { pornit = true; if (cod == "gata") S.laDeschidere { S.iaFacturare(); gata = S.facturare?.anaf?.legat == true } else if (cod != "refuzat") S.laDeschidere { S.facturare = Facturare.dinJson(text("POST", "/spv/gata", corp("cod" to decodeURIComponent(cod), "stare" to (if (stare == "-") tine("spvStare") ?: "-" else stare)).toString())); gata = true; window.history.replaceState(null, "", "#/spv/gata/-") } }
        if (gata) { try { window.sessionStorage.removeItem("spv") } catch (_: Throwable) {}; if (varianta > 0 && S.cont?.admin == true) nota("A mers varianta $varianta."); gol("verified_user", "SPV e conectat", if (S.facturare?.trimiteSPV == false) "Pe fiecare factură ai butonul Trimite în SPV. Dacă vrei să plece singure, pornești asta din Setările facturilor." else "De acum, fiecare factură pleacă singură în e-Factura, iar facturile de la furnizori vin singure la Facturi, Primite."); butonMare("Mergi la facturi") { du("facturi") } }
        else if (!S.lucreaza) {
            if (cod == "refuzat" && peTelefon) { gol("computer", "Conectarea la SPV se face de pe calculator", "Semnătura electronică e pe calculator, deci de pe telefon nu are cum să meargă. Intri acolo pe tincont.electrofield.ro cu același cont. După aceea facturile pleacă și de pe telefon."); butonMare("Înapoi la facturi") { du("facturi") }; return }
            if (cod == "refuzat") {
                gol("error_outline", "Nu te-ai putut conecta la SPV", if (stare == "access_denied" || stare == "-") (if (cerut == false) "Refuzul a venit după $secunde secunde, prea repede ca să fi semnat. Browserul nu a trimis semnătura." else if (cerut == true) "Refuzul a venit după $secunde secunde, deci semnătura a fost cerută. ANAF nu a acceptat-o." else "Se întâmplă din două motive. Le verifici pe rând.") else "ANAF a răspuns: $stare. Încearcă din nou, iar dacă se repetă, scrie-ne.")
                if (stare == "access_denied" || stare == "-") {
                    if (cerut != true) grup(if (cerut == false) "Ce faci" else "1. Semnătura nu a ajuns la ANAF", "Dacă browserul nu a găsit o dată semnătura, ține minte asta până repornește și nu ți-o mai cere. Repornirea păstrează filele obișnuite, dar închide ferestrele incognito.") { pasi(listOf("Pornește programul semnăturii și conectează-te în el.", "Într-o fereastră obișnuită scrie sus, la adresă, chrome://restart și apasă Enter. În Edge scrii edge://restart.", "Deschide o fereastră incognito nouă (Ctrl+Shift+N), intră direct în ȚinCont și conectează SPV.", "Trebuie să apară lista cu semnătura, apoi fereastra care cere codul sau PIN-ul. Dacă nu apar, semnătura nu e pornită.")) }
                    if (cerut != false) grup((if (cerut == true) "" else "2. ") + "ANAF nu a acceptat semnătura", "La ANAF, semnătura se înregistrează separat pentru tine ca persoană și separat pentru activitate. Prima ajunge ca să intri în SPV, dar nu și pentru facturi. Dacă aveai deja o semnătură înregistrată și ai schimbat-o, alege Reînnoire certificate digitale. Aprobarea poate dura câteva zile.") { pasi(listOf("Intră în SPV cu semnătura și deschide Factură electronică, Răspunsuri facturi. Dacă CUI-ul activității apare în listă, semnătura ta e bună și refuzul e la ANAF: le scrii din formularul de contact, la Asistență tehnică servicii informatice, OAUTH. Dacă nu apare, urmează pașii de mai jos.", "Ia documentul de confirmare a certificatului de la firma care ți-a dat semnătura. Trebuie să fie semnat și de tine, și de ea.", "Pe anaf.ro, la Spațiul Privat Virtual, apasă Creează un cont, apoi alege Persoane juridice sau alte entități, și pentru PFA. Încarci documentul și scrii CUI-ul activității.")); linkuri(listOf(LinkGhid("Scrie la ANAF", "https://www.anaf.ro/portal/asistenta-contribuabili/servicii-oferite-contribuabililor/formular-de-contact"), LinkGhid("Ghidul ANAF, cu poze", "https://static.anaf.ro/static/10/Anaf/Informatii_R/SPV/InregistrarePJ.pdf"), LinkGhid("Deschide SPV", "https://www.anaf.ro/spv"))) }
                }
            } else gol("error_outline", "Conectarea nu s-a terminat", "Pornește din nou conectarea, din Setările facturilor.")
            if (cod == "refuzat" && S.cont?.admin == true) grup("Doar pentru administrator", (if (varianta > 0) "Varianta $varianta nu a mers. " else "") + if (varianta < 4) "Aceeași conectare, cu cererea scrisă altfel. Le încerci pe rând, până merge una." else "Niciuna din cele 4 variante nu a mers.") { if (varianta < 4) randText("Încearcă varianta ${varianta + 1} din 4", "refresh", activ = !S.lucreaza) { S.fa { conecteazaSpv(varianta + 1) } } }
            butonMare("Încearcă din nou") { du("facturare") }
        }
    }
}
private external fun decodeURIComponent(s: String): String
/** Sigla, micșorată și pusă pe alb: PDF-ul primește doar JPEG. */
private suspend fun siglaJpeg(f: File): Blob {
    val i = try { window.asDynamic().createImageBitmap(f).unsafeCast<kotlin.js.Promise<dynamic>>().await() } catch (_: Throwable) { throw EroareCuMesaj("Poza nu se poate citi. Încearcă un fișier PNG sau JPG.") }
    val k = minOf(1.0, 600.0 / maxOf(i.width as Int, i.height as Int)); val c = document.createElement("canvas") as HTMLCanvasElement; c.width = maxOf(1, (i.width as Int * k).toInt()); c.height = maxOf(1, (i.height as Int * k).toInt()); val g = c.getContext("2d") as CanvasRenderingContext2D
    g.fillStyle = "#fff"; g.fillRect(0.0, 0.0, c.width.toDouble(), c.height.toDouble()); g.asDynamic().drawImage(i, 0, 0, c.width, c.height)
    return kotlin.js.Promise<Blob> { da, nu -> c.asDynamic().toBlob({ b: Blob? -> if (b == null) nu(EroareCuMesaj("Poza nu se poate citi.")) else da(b) }, "image/jpeg", 0.9) }.await()
}

class ProduseEcran : Ecran() {
    override val titlu = "Produse și servicii"
    override val inapoi = "facturare"
    private var pornit = false; private var l: List<ProdusFacturare>? = null; private var cauta = ""
    override fun Fel.actiuni() { e("a", "rotund", "href" to "#/produs/nou", "aria-label" to "Adaugă un produs", "title" to "Adaugă un produs") { simbol("add") } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { if (S.facturare == null) S.iaFacturare(); l = ProdusFacturare.lista(text("GET", "/facturare/produse")) } }
        val p = l ?: return; if (p.isEmpty()) { gol("shopping_cart", "Niciun produs încă", "Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc."); return }
        if (p.size > 8) grup { campText("Caută", cauta, "search") { cauta = it } }
        val c = cauta.trim().simplificat; grup { for (x in p.filter { c in it.nume.simplificat || c in it.cod.simplificat }) randSuma(x.nume, Bani(x.pret).text, if (x.stoc && S.facturare!!.stoc) "În stoc ${Cantitate.text(x.cantitate)} ${x.um}" else x.um, simbol = "chevron_right") { du("produs/${x.id}") } }
    }
}
class ProdusEcran(private val id: String) : Ecran() {
    override val titlu get() = if (id == "nou") "Produs nou" else p.nume.ifEmpty { "Produs" }
    override val inapoi = "produse"
    override val cuRenunta get() = true
    private var pornit = false; private var p = ProdusFacturare(); private var initial = p; private var pret = ""; private var miscari = emptyList<MiscareStoc>(); private var intra = true; private var cant = ""; private var cost = ""; private var zi = S.azi; private var cheie = cheieNoua()
    override val schimbat get() = p != initial || pret != pretScris(initial.pret)
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); if (id == "nou") { p = p.copy(um = S.facturare!!.um); initial = p; return }; p = ProdusFacturare.lista(text("GET", "/facturare/produse")).firstOrNull { it.id == id } ?: throw EroareCuMesaj("Produsul nu mai există."); initial = p; pret = pretScris(p.pret); if (S.facturare!!.stoc) miscari = MiscareStoc.lista(text("GET", "/facturare/miscari/$id")) }
    override fun Fel.actiuni() { buton("Salvează", activ = p.nume.isNotBlank()) { S.fa { text("PUT", "/facturare/produs", p.copy(pret = if (pret.isBlank()) 0 else Bani.citeste(pret)?.valoare ?: throw EroareCuMesaj("Prețul nu este corect.")).json()); gataEcran("produse") } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        grup { campText("Nume", p.nume) { p = p.copy(nume = it) }; campBani("Preț, lei", pret) { pret = it }; campText("Unitatea", p.um, "text", "maxlength" to "10") { p = p.copy(um = it) }; campText("Cod", p.cod) { p = p.copy(cod = it) }; if (S.facturare?.stoc == true) comutator("Are stoc", p.stoc) { p = p.copy(stoc = it) } }
        if (id == "nou" || S.facturare?.stoc != true || !p.stoc) { if (id != "nou") sterge(); return }
        div("card oferta") { t("h2", null, "${Cantitate.text(p.cantitate)} ${p.um} în stoc"); e("p") { t("span", null, "Vânzările se scad singure din facturi.") } }
        grup("Mișcare nouă") { segmente(intra, listOf(true to "A intrat", false to "A ieșit"), "Felul mișcării") { intra = it }; campText("Câte", cant, "text", "inputmode" to "decimal") { cant = it }; if (intra) campBani("Cât a costat bucata, lei", cost) { cost = it }; campData("Data", zi, S.azi) { zi = it }
            randText(if (intra) "Adaugă în stoc" else "Scoate din stoc", "check", activ = Cantitate.citeste(cant) != null && !S.lucreaza) { S.fa { val n = Cantitate.citeste(cant)!!; text("POST", "/facturare/miscare", buildJsonObject { put("produs", id); put("cant", if (intra) n else -n); put("zi", zi.iso); put("cheie", cheie); if (intra) Bani.citeste(cost)?.let { put("pret", it.valoare) } }.toString()); cheie = cheieNoua(); cant = ""; val x = p; ia(); p = x.copy(cantitate = p.cantitate) } } }
        if (miscari.isNotEmpty()) grup("Istoric") { for (m in miscari) randSuma(ziuaDin(m.zi), (if (m.cant > 0) "+" else "") + Cantitate.text(m.cant), m.document ?: m.pret?.let { "Cumpărat cu ${Bani(it).text} lei bucata" } ?: if (m.cant > 0) "Intrare" else "Ieșire") }
        sterge()
    }
    private fun Fel.sterge() = grup { randText("Șterge produsul", "delete", rosu = true) { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/produs/$id"); gataEcran("produse") } } } }
}
private suspend fun clientii() = Json.parseToJsonElement(text("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }
class ClientiEcran : Ecran() {
    override val titlu = "Clienți"
    override val inapoi = "facturare"
    private var pornit = false; private var l: List<ParteFactura>? = null; private var cauta = ""
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { l = clientii() } }
        val p = l ?: return; if (p.isEmpty()) { gol("account_circle", "Niciun client încă", "Clienții se țin minte singuri, de la prima factură."); return }
        if (p.size > 8) grup { campText("Caută", cauta, "search") { cauta = it } }
        val c = cauta.trim().simplificat; grup { for (x in p.filter { c in it.nume.simplificat || c in it.cui.simplificat }) randText(x.nume, "account_circle", x.detaliu.ifEmpty { null }, sageata = true) { du("clientf/${x.id}") } }
    }
}
class ClientFacturaEcran(private val id: String) : Ecran() {
    override val titlu get() = initial.nume.ifEmpty { "Client" }
    override val inapoi = "clienti"
    override val cuRenunta get() = true
    private var pornit = false; private var p = ParteFactura(); private var initial = p
    override val schimbat get() = p != initial
    override fun Fel.actiuni() { buton("Salvează", activ = p.nume.isNotBlank()) { S.fa { text("PUT", "/facturare/client", p.json()); gataEcran("clienti") } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { if (S.facturare == null) S.iaFacturare(); p = clientii().firstOrNull { it.id == id } ?: throw EroareCuMesaj("Clientul nu mai există."); initial = p } }
        val f = S.facturare; if (initial.id == null || f == null) return
        grup { campText("CUI", p.cui) { p = p.copy(cui = it.trim()) }; campText("Registrul Comerțului", p.regCom) { p = p.copy(regCom = it) }; campParte(p, f, "nume") { p = it } }
        grup { randText("Șterge clientul", "delete", rosu = true) { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/client/$id"); gataEcran("clienti") } } } }
    }
}
