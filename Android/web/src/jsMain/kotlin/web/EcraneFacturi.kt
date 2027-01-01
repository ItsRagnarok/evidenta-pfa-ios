package web

import kotlinx.browser.window
import kotlinx.coroutines.await
import ro.evidentapfa.core.*

fun zile(n: Int) = if (n == 1) "o zi" else if (n % 100 in 1..19) "$n zile" else "$n de zile"
fun scurta(z: Zi) = "${z.zi} ${z.lunaScurta}" + if (z.an == S.azi.an) "" else " ${z.an}"
fun Fel.fir(titlu: String, valoare: String) = div("rand") { div("text") { t("small", null, titlu); t("span", null, valoare) } }
fun FacturaDeIncasat.sumaText() = deLuat.text + if (inLei) "" else " $moneda"

/** Banii unei facturi pot fi deja în registru, aduși din extras. Atunci încasarea de acolo ia numărul facturii, nu se pune încă una. */
fun dinExtras(client: String, suma: Bani, emisa: Zi?, mod: Mod, leaga: (Operatiune) -> Unit, trece: (/** Cea despre care a spus că e alta. */ Int?) -> Unit) {
    val d = if (mod == Mod.banca) S.evidenta!!.registru.incasareaFacturii(client, suma, emisa) else null
    if (d == null) trece(null) else S.dialog = Dialog(d.titlu, d.text, inchide = "Înapoi", drumuri = listOf(d.butonE to { leaga(d.operatiune) }, d.butonAlta to { trece(d.operatiune.id) }))
}
/** Trecută dintr-o factură, deci omul știe că e o plată a ei: două rate egale nu sunt copii și nu se mai întreabă de ele. */
fun Evidenta.incasareDinFactura(z: Zi, document: String, client: String, suma: Bani, mod: Mod, alta: Int?): Pair<Evidenta, Int> =
    incasare(z, document, client, suma, mod).let { (r, i) -> r.altaPlata(i).suntDoua(i).let { if (alta != null) it.altaDecatInExtras(alta, i) else it } to i }

/** Fără cont Oblio legat, ecranele de facturi trimit la conectare. */
private fun Fel.faraOblio() { gol("description", "Leagă întâi Oblio", "Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată."); butonMare("Leagă Oblio") { du("oblio") } }
suspend fun pregateste() { if (S.firmaOblio == null) S.iaFirmaOblio(); if (S.firmaOblio != null && S.facturi == null) S.reiaFacturi() }

class FacturaEcran(private val id: String) : Ecran() {
    override val titlu get() = factura?.document ?: "Factură"
    override val inapoi = "facturi"
    private val factura get() = S.deIncasat.firstOrNull { it.id == id }
    private var pornit = false
    private var data = S.azi; private var mod = Mod.banca; private var suma: String? = null; private val pusa = Pusa()
    override fun ziNoua(veche: Zi, noua: Zi) { if (data == veche) data = noua }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; if (S.facturi == null) S.laDeschidere { pregateste() } }
        val f = factura
        if (f == null) {
            val o = S.facturi?.firstOrNull { it.id == id }
            if (o != null) { grup { fir("Client", o.client); fir("Stare", "Plătită") ; if (o.inSPV == false) trimite(o.serie, o.numar) } } else if (!S.lucreaza) { if (S.firmaOblio == null) faraOblio() else gol("search_off", "Factura nu mai e în listă", "Întoarce-te la Facturi și actualizează.") }
            return
        }
        val z = f.intarziere(S.azi)
        grup {
            fir("Client", f.client); fir(if (f.rest == f.total) "De plată" else "Rest de plată din ${f.total.text}", f.rest.text + if (f.inLei) " lei" else " ${f.moneda}")
            f.emisa?.let { fir("Emisă", it.text) }; f.scadenta?.let { fir("De plătit până la", it.text + if (z > 0) ", întârzie ${zile(z)}" else "") }
            f.link?.let { u -> e("a", "rand", "href" to u, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new"); t("span", "text", "Deschide factura") } }
            if (f.inSPV == false) trimite(f.serie, f.numar)
            if (f.dinRegistru == null) randText("Trimite un mesaj de reamintire", "send") { reaminteste(f) }
        }
        val r = f.dinRegistru
        if (r != null) { nota("Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru. Mai trebuie marcată în Oblio."); butonMare("Marchează în Oblio") { S.fa { S.marcheaza(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document)); S.reiaFacturi(); S.spune("Factura e încasată și în Oblio"); gataEcran("facturi") } } }
        else if (!f.inLei) nota("Factura e în ${f.moneda}. Când se plătește, adaugă încasarea din Registru, în lei la cursul BNR, și marcheaz-o în Oblio.")
        else {
            grup("A fost plătită", "Intră în registru ca venit și se marchează încasată în Oblio.") {
                campData("Data plății", data, S.azi) { data = it }
                campBani("Suma, lei", suma ?: f.rest.text) { suma = it }
                div("camp") { segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it } }
            }
            butonMare("Trece încasarea") { if (!S.acces) du("abonament") else S.incearca {
                DataRefuzata.verifica()
                val s = Bani.citeste(suma ?: f.rest.text)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită.")
                if (s > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${f.rest.text} lei.")
                dinExtras(f.client, s, f.emisa, mod, { o -> leaga(f, o) }) { alta -> trece(f, s, alta) }
            } }
        }
        nota("O factură greșită se corectează sau se stornează din Oblio.")
    }
    /** Câte încasări la fel, din aceeași zi, avea deja factura: a doua rată egală nu e o repetare. */
    private fun stiute(f: FacturaDeIncasat, z: Zi, s: Bani) = S.facturi.orEmpty().firstOrNull { it.id == f.id }?.laFel(z, s) ?: 0
    private fun trece(f: FacturaDeIncasat, s: Bani, alta: Int?) { val z = data; val n = stiute(f, z, s); cuLuna(z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o") { inainte ->
        S.schimba { inainte(it).let { x -> pusa.pune(x) { y -> y.incasareDinFactura(z, f.document, f.client.ifEmpty { "Client" }, s, mod, alta) } ?: x.modificaIncasare(pusa.id, z, f.document, f.client.ifEmpty { "Client" }, s, mod, true) } }
        S.marcheazaToate(listOf(IncasareOblio(f.serie, f.numar, z, s, mod, f.document)), n)
        pusa.gata(); if (S.eroare == null) { S.spune("Încasarea e în registru și în Oblio"); gataEcran("facturi") }
    } }
    private fun leaga(f: FacturaDeIncasat, o: Operatiune) = cuLuna(o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o") { inainte ->
        val n = stiute(f, o.data, o.suma); S.schimba { inainte(it).puneFactura(o.id, f.document, o.explicatie) }
        S.marcheazaToate(listOf(IncasareOblio(f.serie, f.numar, o.data, o.suma, o.mod, f.document)), n)
        if (S.eroare == null) { S.spune("Încasarea din ${o.data.text} are acum factura ${f.document}"); gataEcran("facturi") }
    }
    private fun Fel.trimite(serie: String, numar: String) = randText("Trimite în SPV", "send", activ = !S.lucreaza) { S.fa { val s = trimiteSPV(serie, numar); S.reiaFacturi(); if (s.trimisa) S.spune("Factura a plecat în SPV") else throw EroareCuMesaj("Factura nu a ajuns în SPV. ${s.text}") } }
    private fun reaminteste(f: FacturaDeIncasat) {
        val m = f.mesaj(S.evidenta!!.nume); val n = window.navigator.asDynamic()
        if (jsTypeOf(n.share) == "function") { val d = js("({})"); d.text = m; n.share(d).then({}, {}) } else copiaza("Mesajul", m)
    }
}
private suspend fun trimiteSPV(serie: String, numar: String) = RaspunsuriOblio.spv(Server.brut("POST", "/oblio/spv", corp("serie" to serie, "numar" to numar).toString()).text().await())

class FacturaNouaEcran : Ecran() {
    override val titlu = "Factură nouă"
    override val inapoi = "facturi"
    private var pornit = false
    private var serii: List<SerieOblio>? = null
    private var clienti = emptyList<ClientFactura>()
    private var client = ClientFactura("", nou = true)
    private var descriere = ""; private var suma = ""; private var scadenta = S.azi.plus(15); private var serie = ""; private var spv = true
    private var cheie = cheieNoua()
    /** Trimisă, dar fără răspuns: până nu aflăm dacă s-a emis, nu se schimbă nimic la ea. */
    private var asteapta: FacturaNoua? = null
    private var stiute = emptySet<String>()
    private fun cheieNoua(): String = window.asDynamic().crypto.randomUUID().unsafeCast<String>()
    override val schimbat get() = client.nume.isNotEmpty() || descriere.isNotEmpty() || suma.isNotEmpty()
    private fun incarca() = S.fa {
        pregateste(); if (S.firmaOblio == null) return@fa
        val s = RaspunsuriOblio.serii(Server.brut("GET", "/oblio/serii").text().await())
        val c = mutableListOf<ClientFactura>()
        while (c.size < 5_000) { val p = RaspunsuriOblio.clienti(Server.brut("GET", "/oblio/clienti?offset=${c.size}").text().await()); c += p; if (p.size < 250) break }
        clienti = c.sortedBy { it.nume.lowercase() }; serie = s.firstOrNull()?.nume.orEmpty(); serii = s
    }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; incarca() }
        val s = serii
        if (s == null) { if (S.firmaOblio == null && !S.lucreaza) faraOblio() else if (!S.lucreaza) butonMare("Încearcă din nou") { incarca() }; return }
        asteapta?.let { n ->
            nota("Oblio nu a răspuns, deci nu știm dacă factura s-a emis. Verifică: dacă există deja, o arătăm, iar dacă nu, se emite acum. Nu iese de două ori.")
            grup { fir("Client", n.client.nume); fir("Pentru ce", n.descriere); fir("Suma", "${n.suma.text} lei") }
            butonMare("Verifică factura") { emite(n) }
            return
        }
        grup("Client") {
            if (!client.nou) { fir(client.cif.ifEmpty { "Din Oblio" }, client.nume); randText("Alege alt client", "swap_horiz") { client = ClientFactura("", nou = true) } }
            else {
                campText("Numele clientului", client.nume) { client = client.copy(nume = it) }
                val c = client.nume.trim().simplificat
                if (c.length >= 2 || clienti.size <= 5) for (x in clienti.filter { c in it.nume.simplificat || c in it.cif.simplificat }.take(5)) randText(x.nume, "account_circle", listOf(x.cif, x.oras).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }) { client = x }
                if (c.length >= 2) {
                    campText("CUI, dacă e firmă", client.cif) { client = client.copy(cif = it) }
                    if (client.cif.isBlank()) { campText("Județ", client.judet) { client = client.copy(judet = it) }; campText("Localitate", client.oras) { client = client.copy(oras = it) }; campText("Adresă", client.adresa) { client = client.copy(adresa = it) } }
                }
            }
        }
        grup("Factura") {
            campText("Pentru ce", descriere) { descriere = it }
            campBani("Suma, lei", suma) { suma = it }
            campData("De plătit până la", scadenta) { scadenta = it }
            if (s.size > 1) alegere("Seria", serie, s.map { it.nume to "${it.nume} ${it.urmatorul}".trim() }) { serie = it } else s.firstOrNull()?.let { fir("Numărul, pus de Oblio", "${it.nume} ${it.urmatorul}".trim()) }
            comutator("Trimite și în SPV", spv) { spv = it }
        }
        butonMare("Emite factura") {
            val n = FacturaNoua(client, descriere, Bani.citeste(suma) ?: Bani.zero, S.azi, scadenta, serie, cheie)
            n.lipsa?.let { S.eroare = it; deseneaza(); return@butonMare }
            confirma("Emiți factura?", "${n.client.nume.trim()}, ${n.suma.text} lei. După emitere se corectează doar prin stornare, din Oblio.", "Emite", false) { emite(n) }
        }
        nota("Se emite în contul tău Oblio, cu datele firmei de acolo. Venitul intră în registru abia când e plătită.")
    }
    private fun emite(n: FacturaNoua) = S.fa {
        S.reiaFacturi()
        val gasita = if (asteapta != null) n.regasita(S.facturi!!, stiute)?.let { FacturaEmisa(it.serie, it.numar, it.link) } else { stiute = S.facturi!!.map { it.id }.toSet(); null }
        val e = gasita ?: try { RaspunsuriOblio.emisa(Server.brut("POST", "/oblio/factura", n.json("")).text().await()) } catch (x: Throwable) {
            if (x is Refuz && x.cod in 400..499) { asteapta = null; cheie = cheieNoua(); throw x }
            asteapta = n; throw EroareCuMesaj("Oblio nu a răspuns. Apasă Verifică factura ca să aflăm dacă s-a emis.")
        }
        asteapta = null; cheie = cheieNoua(); client = ClientFactura("", nou = true); descriere = ""; suma = ""
        val problema = if (!spv) null else try { trimiteSPV(e.serie, e.numar).let { if (it.trimisa) null else it.text } } catch (x: Throwable) { x.mesaj }
        try { S.reiaFacturi() } catch (_: Throwable) { }
        if (problema != null) S.eroare = "Factura ${e.document} e emisă, dar nu a ajuns în SPV. $problema O poți trimite din factura ei." else S.spune("Factura ${e.document} e emisă")
        gataEcran("facturi")
    }
}
