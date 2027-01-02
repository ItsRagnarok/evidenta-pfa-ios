package web

import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private fun encodeURIComponent(s: String): String = js("encodeURIComponent(s)").unsafeCast<String>()
private fun JsonObject.lista(k: String) = this[k]?.jsonArray?.map { it.jsonObject }.orEmpty()
private fun JsonObject.poate(k: String) = this[k]?.jsonPrimitive?.contentOrNull

// Rămân la întoarcerea din contul unui client.
private var cauta = ""
private var stareAleasa = ""
private var laClienti = false
private var perioada = "30"

/** Panoul și conturile clienților. Textele, cifrele și acțiunile vin de la server; registrul clienților nu se vede aici. */
class AdminEcran(private val listaPc: Boolean = false, private var ales: String? = null) : Ecran() {
    override val titlu get() = if (!pc) "Administrare" else if (listaPc) "Clienți" else "Panou"

    // ---- pe calculator
    override val sub get() = if (listaPc) "Abonamentele și accesul fiecăruia. Registrul și documentele nu se văd aici." else if (exemplu) "Cum merge ȚinCont. Datele sunt de exemplu." else "Cum merge ȚinCont."
    override val inapoiPc: String? get() = null
    override fun primeste(r: String): Boolean { if (!listaPc || r != "clienti-admin" && !r.startsWith("client/")) return false; ales = r.substringAfter("client/", "").ifEmpty { ales }; return true }
    private var fisa: ClientEcran? = null
    override fun Fel.actiuniPc() {
        val d = date
        if (!listaPc && d != null) segmente(perioada, d.lista("perioade").map { it.text("cheie") to it.text("nume") }, "Perioada") { perioada = it; atins = null; S.fa { ia() } }
        if (exemplu) bt("Arată datele mele", null, "p") { exemplu = false; S.fa { ia() } }
        ib("refresh", "Reîncarcă") { S.fa { ia() } }
    }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; if (listaPc) exemplu = false; S.laDeschidere { ia() } }
        val d = date ?: return
        if (listaPc) clientiPc(d) else {
            if (d.lista("filtre").firstOrNull()?.text("n") == "0" && !exemplu) div("exemplu") { simbol("info"); t("span", null, "Graficele se umplu de la primul client."); bt("Vezi cu date de exemplu", null, "p") { exemplu = true; S.fa { ia() } } }
            cifrele(d)
            div("grafice") { for (g in d.lista("grafice")) grafic(g) }
            intamplarile(d)
        }
        if (S.evidenta == null) cart("Contul tău") { div("butoane2") { bt("Fac și evidența mea", "edit_note", "p", "incepe"); bt("Ieși din cont", "logout") { S.fa { iesi() } } } }
    }
    private fun Fel.clientiPc(d: JsonObject) {
        val a = conturi.firstOrNull { it.text("id") == ales }?.text("id") ?: ales ?: conturi.firstOrNull()?.text("id"); if (a != null && fisa?.id != a) fisa = ClientEcran(a, { ia() }) { ia(); ales = null; fisa = null; if (window.location.hash != "#/clienti-admin") du("clienti-admin") }
        doua2("lat-mic", {
            cart { div("unelte") { cauta2("Caută după email", cauta, ::cauta) }
                filtrele(d)
                if (conturi.isEmpty()) niciunul()
                else tabel("Clienții", listOf(Col("Client", 34), Col("Stare", 22), Col("Din", 15), Col("Până pe", 15), Col("Lei", 14, true))) { for (c in conturi) { val x = c.text("id"); rd(x, if (x == a) "ales" else null, { du("client/$x") }) { nume(c.text("email")) { du("client/$x") }; cel { stare(c) }; c(c.poate("din") ?: "", "nw"); c(c.poate("pana") ?: "", "nw"); cd(c.poate("suma") ?: "", "g") } } }
                if (conturi.size < d.text("total").toInt()) div("total2") { bt("Arată mai multe", "add", "g") { S.fa { ia(true) } }; t("span", null, "${conturi.size} din ${d.text("total")}") } }
        }, { fisa?.takeIf { a != null }?.let { with(it) { fisa2() } } })
    }

    override val inapoi get() = if (S.evidenta != null) "setari" else null
    private var date: JsonObject? = null
    private var conturi = emptyList<JsonObject>()
    private var pornit = false
    private var exemplu = false
    private var cautare: Job? = null
    /** Graficul și coloana pe care stă degetul sau mausul. */
    private var atins: Pair<String, Int>? = null
    private suspend fun ia(maiMult: Boolean = false) {
        val r = Server.cere("GET", "/admin?cauta=${encodeURIComponent(cauta.trim())}&stare=$stareAleasa&perioada=$perioada&de=${if (maiMult) conturi.size else 0}" + if (exemplu) "&exemplu=1" else "")
        date = r; conturi = if (maiMult) conturi + r.lista("conturi") else r.lista("conturi")
    }
    override val subTel get() = if (exemplu) "Datele sunt de exemplu" else null
    override fun Fel.actiuni() { ib("refresh", "Reîncarcă") { S.fa { ia() } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val d = date ?: return
        val toti = d.lista("filtre").firstOrNull()?.text("n") ?: "0"
        if (exemplu) div("exemplu") { simbol("info"); t("span", null, "Date de exemplu. Nu sunt clienții tăi."); bt("Arată datele mele", null, "p") { exemplu = false; S.fa { ia() } } }
        else segmente(laClienti, listOf(false to "Panou", true to "Clienți, $toti"), "Ce vezi") { laClienti = it; deseneaza() }
        if (laClienti && !exemplu) clienti(d) else panou(d, toti == "0")
        if (S.evidenta == null) cart("Contul tău") { rt("Fac și evidența mea", "Contul de administrator nu plătește", href = "incepe", simbol = "edit_note", sageata = true); rt("Ieși din cont", S.cont!!.email, simbol = "logout", fel = "n", sageata = true) { S.fa { iesi() } } }
    }
    private fun Fel.panou(d: JsonObject, gol: Boolean) {
        if (gol && !exemplu) div("exemplu") { simbol("info"); t("span", null, "Graficele se umplu de la primul client."); bt("Vezi cu date de exemplu", null, "p") { exemplu = true; S.fa { ia() } } }
        cifrele(d)
        segmente(perioada, d.lista("perioade").map { it.text("cheie") to it.text("nume") }, "Perioada") { perioada = it; atins = null; S.fa { ia() } }
        div("grafice") { for (g in d.lista("grafice")) grafic(g) }; intamplarile(d)
    }
    private fun Fel.cifrele(d: JsonObject) =
            div("cifre2") { d.lista("cifre").forEachIndexed { i, c -> div("cifra " + if (i == 0) "albastru" else if (i == 3 && c.text("valoare") != "0") "oranj" else "pal") { t("span", null, c.text("nume")); t("b", "sumamare m34", c.text("valoare")); c.poate("detaliu")?.let { t("small", null, it) } } } }
    private fun Fel.intamplarile(d: JsonObject) { val l = d.lista("intamplari"); if (l.isNotEmpty()) cart("Ultimele întâmplări", dreapta = if (pc) ({ e("a", "leg", "href" to "#/clienti-admin") { +"Toți clienții" } }) else null) {
        if (!pc) for (x in l) rt(x.text("nume"), x.text("cand"), href = x.poate("id")?.let { "client/$it" }, dreapta = { et(x.text("ce"), x.text("fel")) })
        else tabel("Ultimele întâmplări", listOf(Col("Client", 42), Col("Ce s-a întâmplat", 34), Col("Când", 24))) { for (x in l) { val h = x.poate("id")?.let { "client/$it" }; rd(apasa = h?.let { { du(it) } }) { nume(x.text("nume"), null, h); cel { et(x.text("ce"), x.text("fel")) }; c(x.text("cand"), "nw") } } } } }
    private fun Fel.grafic(g: JsonObject) = e("section", "grafic", cheie = g.text("cheie")) {
        val p = g.lista("puncte"); val v = p.map { maxOf(0.0, it.text("valoare").toDouble()) }; val maxim = v.maxOrNull() ?: 0.0
        val ales = atins?.takeIf { it.first == g.text("cheie") }?.let { p.getOrNull(it.second) }
        t("h2", null, g.text("titlu")); t("b", null, ales?.text("text") ?: g.text("total")); t("small", null, ales?.text("nume") ?: g.text("detaliu"))
        val fara = g.poate("gol")
        if (g.text("tip") == "bare") div("bare") { for ((k, x) in p.withIndex()) div { t("span", null, x.text("nume")); div("sina") { e("i", null, "style" to "width:${if (maxim > 0) v[k] / maxim * 100 else 0.0}%") }; t("span", "suma", x.text("text")) } }
        else {
            div("plot", "role" to "img", "aria-label" to "${g.text("titlu")}: ${p.joinToString("; ") { "${it.text("nume")}, ${it.text("text")}" }}") {
                if (fara == null) t("span", "varf", p[v.indexOf(maxim)].text("text"))
                div("coloanele") {
                    for ((k, x) in v.withIndex()) e("i", if (atins?.second == k && ales != null) "ales" else null) { e("i", null, "style" to "height:${if (maxim > 0) x / maxim * 100 else 0.0}%") }
                    fun muta(ev: org.w3c.dom.events.Event) { val el = ev.currentTarget as org.w3c.dom.Element; val r = el.getBoundingClientRect(); val k = ((ev.asDynamic().clientX as Double - r.left) / r.width * p.size).toInt().coerceIn(0, p.size - 1); if (atins != g.text("cheie") to k) { atins = g.text("cheie") to k; deseneaza() } }
                    if (fara == null) { la("pointermove", ::muta); la("pointerdown", ::muta); la("pointerleave") { if (it.asDynamic().pointerType == "mouse") { atins = null; deseneaza() } } }
                }
            }
            div("capete") { for (k in listOf(0, p.size / 2, p.size - 1)) t("small", null, p[k].text("nume")) }
        }
        if (fara != null) t("p", "gol2", fara)
    }
    private fun Fel.filtrele(d: JsonObject) = cipuri(stareAleasa, d.lista("filtre").filter { it.text("n") != "0" || it.text("cheie") == stareAleasa || it.text("cheie") == "" }.map { it.text("cheie") to "${it.text("nume")} ${it.text("n")}" }, "Starea contului") { stareAleasa = it; S.fa { ia() } }
    private fun cauta(v: String) { cauta = v; cautare?.cancel(); cautare = S.lucru.launch { delay(350); try { ia() } catch (e: Refuz) { S.eroare = e.mesaj } catch (e: EroareCuMesaj) { S.eroare = e.mesaj }; deseneaza() } }
    private fun Fel.stare(c: JsonObject) = et(c.text("stareText"), when (c.text("stare")) { "activ" -> "v"; "picata" -> "o"; "proba", "gratuit" -> "b"; else -> "n" })
    private fun Fel.niciunul() = gol("search_off", "Niciun cont", if (cauta.isBlank() && stareAleasa == "") "Aici apar clienții, pe măsură ce își fac cont." else "Schimbă căutarea sau filtrul.")
    private fun Fel.clienti(d: JsonObject) {
        cauta2("Caută după email", cauta, ::cauta); filtrele(d)
        cart { if (conturi.isEmpty()) niciunul(); for (c in conturi) rt(c.text("email"), c.poate("din")?.let { "Din $it" } ?: c.text("detaliu"), href = "client/${c.text("id")}", cheie = c.text("id"), dreapta = { stare(c) })
            if (conturi.size < d.text("total").toInt()) div("total2") { bt("Arată mai multe", "add", "g") { S.fa { ia(true) } }; t("span", null, "${conturi.size} din ${d.text("total")}") } }
    }
}

/** Contul unui client: abonamentul, plățile și ce poți face cu el. */
class ClientEcran(val id: String, private val schimbata: suspend () -> Unit = {}, private val sters: suspend () -> Unit = {}) : Ecran() {
    override val titlu get() = date?.text("email") ?: "Client"
    override val inapoi = "admin"
    private var date: JsonObject? = null
    private var pornit = false
    private var zile = ""
    private suspend fun ia() { date = Server.cere("GET", "/admin/cont?id=${encodeURIComponent(id)}"); zile = (date!!["zile"] as? JsonObject)?.text("acum") ?: "" }
    fun Fel.fisa2() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val d = date ?: return
        cart(null, "fisa") {
            div("cap3") { div { t("h2", null, d.text("email")); t("p", null, d.text("stareText")) } }
            perechi(d.lista("randuri").filter { it.text("nume") != "Stare" }.map { it.text("nume") to it.text("valoare") })
            (d["zile"] as? JsonObject)?.let { zileGratuite(it) }
            div("butoane2") { (d["vedere"] as? JsonObject)?.let { v -> bt("Vezi ca el", "visibility") { S.arataCa(v); du("acasa"); deseneaza() } }
                for (x in d.lista("actiuni").filter { !it.text("cheie").startsWith("gratuit") || d["zile"] == null }) bt(x.text("nume"), SIMBOLURI[x.text("cheie").substringBefore("-")] ?: "edit", if (x.text("periculos") == "true") "r" else "s") { fa(x) } }
        }
        platile(d)
    }
    private fun Fel.zileGratuite(z: JsonObject) = cart("Zile gratuite, de acum", "zile4") { t("p", null, z.text("text"))
        div("campuri unu") { campText("Câte zile, de acum", zile, "text", "inputmode" to "numeric", "maxlength" to "4") { zile = it.filter { c -> c in '0'..'9' } } }
        div("filtre") { for (n in listOf(1, 2, 3, 7, 30)) e("button", null, "type" to "button", "aria-pressed" to "${zile == "$n"}") { +if (n == 1) "1 zi" else if (n < 20) "$n zile" else "$n de zile"; apasa { zile = "$n"; deseneaza() } } }
        val n = zile.toIntOrNull(); val bun = n != null && n in z.text("min").toInt()..z.text("max").toInt()
        div("butoane2 plin2") { bt("Salvează zilele", "event_available", "p", activ = bun) { S.fa { val r = Server.cere("POST", "/admin/actiune", corp("id" to id, "cheie" to "gratuit-$n")); ia(); schimbata(); S.spune(r.text("mesaj")) } } }
    }
    private fun fa(a: JsonObject) = confirma("${a.text("nume")}?", a.text("intrebare"), a.text("nume"), a.text("periculos") == "true") { S.fa {
        val r = Server.cere("POST", "/admin/actiune", corp("id" to id, "cheie" to a.text("cheie")))
        S.spune(r.text("mesaj")); if (a.text("cheie") == "sterge") { if (pc) sters() else gataEcran("admin") } else { ia(); schimbata() }
    } }
    override val subTel get() = date?.text("stareText")
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val d = date ?: return
        cart { perechi(d.lista("randuri").map { it.text("nume") to it.text("valoare") }) }; (d["zile"] as? JsonObject)?.let { zileGratuite(it) }
        cart { (d["vedere"] as? JsonObject)?.let { v -> rt("Vezi ca el", "Cu date de exemplu", simbol = "visibility", sageata = true) { S.arataCa(v); du("acasa"); deseneaza() } }
            for (x in d.lista("actiuni").filter { !it.text("cheie").startsWith("gratuit") || d["zile"] == null }) rt(x.text("nume"), simbol = SIMBOLURI[x.text("cheie").substringBefore("-")] ?: "edit", fel = "n", sageata = true, rosu = x.text("periculos") == "true") { fa(x) } }
        platile(d); nota("Registrul și documentele lui nu se văd aici.")
    }
    private fun Fel.platile(d: JsonObject) = cart("Plăți") { val p = d.lista("plati"); val n = d.poate("nota"); if (p.isEmpty()) t("p", "liniste", n ?: "Nicio plată încă.") else e("dl", "perechi") { for (r in p) div { e("dt") { +r.text("nume"); t("small", null, r.text("detaliu")) }; t("dd", null, r.text("valoare")) } }; if (n != null && p.isNotEmpty()) nota(n) }
    private companion object { val SIMBOLURI = mapOf("gratuit" to "event_available", "opreste" to "pause_circle", "reia" to "refresh", "inchide" to "lock", "banii" to "undo", "deconecteaza" to "logout", "sterge" to "delete_forever") }
}
