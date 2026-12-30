package web

import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private fun encodeURIComponent(s: String): String = js("encodeURIComponent(s)").unsafeCast<String>()
private fun JsonObject.lista(k: String) = this[k]?.jsonArray?.map { it.jsonObject }.orEmpty()
private fun JsonObject.poate(k: String) = this[k]?.jsonPrimitive?.contentOrNull

// Rămân la întoarcerea din contul unui client.
private var cauta = ""
private var stareAleasa = ""

/** Conturile clienților. Textele și acțiunile vin de la server; registrul clienților nu se vede aici. */
class AdminEcran : Ecran() {
    override val titlu = "Administrare"
    override val inapoi get() = if (S.evidenta != null) "setari" else null
    private var date: JsonObject? = null
    private var conturi = emptyList<JsonObject>()
    private var pornit = false
    private var cautare: Job? = null
    private suspend fun ia(maiMult: Boolean = false) {
        val r = Server.cere("GET", "/admin?cauta=${encodeURIComponent(cauta.trim())}&stare=$stareAleasa&de=${if (maiMult) conturi.size else 0}")
        date = r; conturi = if (maiMult) conturi + r.lista("conturi") else r.lista("conturi")
    }
    override fun Fel.actiuni() { e("button", "rotund", "type" to "button", "aria-label" to "Reîncarcă", "title" to "Reîncarcă") { simbol("refresh"); apasa { S.fa { ia() } } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.lucru.launch { S.fa { ia() } } }
        val d = date ?: return
        div("cifre") { for (c in d.lista("cifre")) div { t("span", null, c.text("nume")); t("b", null, c.text("valoare")); c.poate("detaliu")?.let { t("small", null, it) } } }
        div("cauta") { simbol("search"); e("input", null, "type" to "search", "placeholder" to "Caută după email", "aria-label" to "Caută după email", "autocomplete" to "off") { nod.valoare = cauta; la("input") {
            cauta = (it.target as org.w3c.dom.HTMLInputElement).value; cautare?.cancel()
            cautare = S.lucru.launch { delay(350); try { ia() } catch (e: Refuz) { S.eroare = e.mesaj } catch (e: EroareCuMesaj) { S.eroare = e.mesaj }; deseneaza() }
        } } }
        div("filtre", "role" to "radiogroup", "aria-label" to "Starea contului") { for (f in d.lista("filtre")) if (f.text("n") != "0" || f.text("cheie") == stareAleasa || f.text("cheie") == "")
            e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${f.text("cheie") == stareAleasa}") { +"${f.text("nume")} ${f.text("n")}"; apasa { stareAleasa = f.text("cheie"); S.fa { ia() } } } }
        if (conturi.isEmpty()) gol("search_off", "Niciun cont", if (cauta.isBlank() && stareAleasa == "") "Aici apar clienții, pe măsură ce își fac cont." else "Schimbă căutarea sau filtrul.")
        else grup { for (c in conturi) e("a", "rand", "href" to "#/client/${c.text("id")}") { div("text") { t("span", null, c.text("email")); t("small", null, c.text("detaliu")) }; t("span", "eticheta ${c.text("stare")}", c.text("stareText")); simbol("chevron_right", "s mic sters") } }
        if (conturi.size < d.text("total").toInt()) grup { randText("Arată mai multe", "add", "${conturi.size} din ${d.text("total")}", activ = !S.lucreaza) { S.fa { ia(true) } } }
        if (S.evidenta == null) grup("Contul tău") { randText("Fac și evidența mea", "edit_note", "Contul de administrator nu plătește", sageata = true) { du("incepe") }; randText("Ieși din cont", "logout", S.cont!!.email) { S.fa { iesi() } } }
    }
}

/** Contul unui client: abonamentul, plățile și ce poți face cu el. */
class ClientEcran(private val id: String) : Ecran() {
    override val titlu get() = date?.text("email") ?: "Client"
    override val inapoi = "admin"
    private var date: JsonObject? = null
    private var pornit = false
    private suspend fun ia() { date = Server.cere("GET", "/admin/cont?id=${encodeURIComponent(id)}") }
    private fun fa(a: JsonObject) = confirma("${a.text("nume")}?", a.text("intrebare"), a.text("nume"), a.text("periculos") == "true") { S.fa {
        val r = Server.cere("POST", "/admin/actiune", corp("id" to id, "cheie" to a.text("cheie")))
        S.spune(r.text("mesaj")); if (a.text("cheie") == "sterge") gataEcran("admin") else ia()
    } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.lucru.launch { S.fa { ia() } } }
        val d = date ?: return
        div("coloane") {
            div {
                grup("Cont") { for (r in d.lista("randuri")) randSuma(r.text("nume"), r.text("valoare")) }
                grup("Plăți", d.poate("nota")) { val p = d.lista("plati"); if (p.isEmpty()) randText("Nicio plată încă", "payments"); for (r in p) randSuma(r.text("nume"), r.text("valoare"), r.text("detaliu")) }
            }
            div { val a = d.lista("actiuni"); if (a.isNotEmpty()) grup("Ce poți face", "Registrul și documentele clientului nu se văd aici.") { for (x in a) randText(x.text("nume"), SIMBOLURI[x.text("cheie").substringBefore("-")] ?: "edit", rosu = x.text("periculos") == "true", activ = !S.lucreaza) { fa(x) } } }
        }
    }
    private companion object { val SIMBOLURI = mapOf("gratuit" to "event_available", "opreste" to "pause_circle", "reia" to "refresh", "inchide" to "lock", "banii" to "undo", "deconecteaza" to "logout", "sterge" to "delete_forever") }
}
