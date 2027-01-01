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

private fun Fel.fileFacturi(ales: String) = fileLeg(ales, listOf("facturi" to "Emise") + (if (S.facturare?.gata == true && S.facturare?.anaf?.disponibil == true) listOf("primite" to "Primite") else emptyList()) + ("plati" to "Plăți"), "Facturi")

/** Toate facturile: cele făcute aici și cele neplătite din Oblio. */
class FacturiEcran(private val fix: String? = null, private var ales: String? = null, /** „netrimise”: deschis de pe Acasă, ca să se vadă chiar facturile care așteaptă. */ filtru: String? = null) : Ecran() {
    override val titlu get() = if (fix == "primite" && pc) "Facturi primite" else "Facturi"
    override val inapoi = "acasa"
    private var pornit = false
    private var tip = fix ?: "factura"
    private var documente: List<DocumentFactura>? = null
    private var primite: List<FacturaPrimita>? = null; private var ascunse = false
    private var dupa: String? = null
    private suspend fun ia(maiMult: Boolean = false) {
        if (!maiMult) { S.iaFacturare(); S.reiaProprii(); if (!S.previzualizare) pregateste() }
        if (S.facturare?.gata != true) return
        if (tip == "primite") { val x = FacturaPrimita.lista(text("GET", "/primite" + if (maiMult) "?dupa=${encodeURIComponent(dupa!!)}" else "")); primite = if (maiMult) primite.orEmpty() + x.facturi else x.facturi; dupa = x.dupa; return }
        val (l, d) = DocumentFactura.lista(text("GET", "/facturi?tip=$tip" + if (maiMult) "&dupa=${encodeURIComponent(dupa!!)}" else "")); documente = if (maiMult) documente.orEmpty() + l else l; dupa = d
        toateNetrimise()
    }
    /** Filtrele aleg din ce s-a încărcat. Pentru cele netrimise se iau și paginile mai vechi, până se văd toate cele numărate pe Acasă. */
    private suspend fun toateNetrimise() { while (stare == "netrimise" && dupa != null && documente.orEmpty().let { l -> l.size < 1_000 && S.netrimiseAici.any { n -> l.none { "tc-${it.id}" == n.id } } }) { val (l, d) = DocumentFactura.lista(text("GET", "/facturi?tip=factura&dupa=${encodeURIComponent(dupa!!)}")); documente = documente.orEmpty() + l; dupa = d } }
    private fun alegeStarea(s: String) { stare = s; if (s == "netrimise" && dupa != null) S.fa { toateNetrimise() } }
    override fun Fel.actiuni() { if (fix == "primite") { if (S.facturare?.anaf?.legat == true) ib("refresh", "Caută acum în SPV", activ = !S.lucreaza) { S.fa { cautaPrimite() } } }
        else { ib("settings", "Clienți, produse și setări", if (S.facturare?.gata == true || S.firmaOblio != null) "meniufacturi" else "facturare"); if (S.facturare?.gata == true) bt("Nouă", "add", "p", if (S.acces) "docnou" else "abonament", eticheta = "Factură nouă") else if (S.firmaOblio != null) bt("Nouă", "add", "p", if (S.acces) "facturanoua" else "abonament", eticheta = "Factură nouă în Oblio") } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; val oblio = S.firmaOblio != null
        if (f == null) { if (!S.lucreaza) cart { gol("error_outline", "Facturile nu au venit", "Verifică internetul și deschide din nou.") }; return }
        fileFacturi(if (fix == "primite") "primite" else "facturi")
        if (fix == "primite") { primiteTel(f); return }
        if (!f.gata && !oblio) { pornesteFacturarea(); return }
        val l = S.deIncasat; val tarzii = l.filter { it.intarziere(S.azi) > 0 }
        div("doua4") { cifra("De încasat", FacturaDeIncasat.totalLei(l), if (l.size == 1) "O factură" else "${l.size} facturi", "albastru"); if (tarzii.isNotEmpty()) cifra("Întârziate", FacturaDeIncasat.totalLei(tarzii), zile(tarzii.maxOf { it.intarziere(S.azi) }), "oranj") }
        if (f.gata) {
            cipuri(if (tip == "factura") stare else tip, listOf("" to "Toate", "deincasat" to "De încasat", "netrimise" to "Netrimise", "intarziate" to "Întârziate", "incasate" to "Încasate", "proforma" to "Proforme", "chitanta" to "Chitanțe"), "Ce documente") { k -> val t = if (k == "proforma" || k == "chitanta") k else "factura"; if (t != tip) { stare = if (t == "factura") k else ""; tip = t; documente = null; S.fa { ia() } } else alegeStarea(if (t == "factura") k else "") }
            val d = documente; val v = filtrate(d)
            if (d == null && S.lucreaza) cart { t("p", "liniste", "Se încarcă facturile…") }; if (d != null && v.isEmpty()) cart { golFacturi() }
            if (v.isNotEmpty()) cart { for (x in v) rt(x.client, x.document + (if (x.tip == "storno") ", storno" else "") + ", " + zi(x.emisa), Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}", "doc/${x.id}", cheie = x.id, jos = { if (tip == "factura") { spvEt(x); plataEt(x) } else x.eticheta(S.azi)?.let { et(it, "b") } })}
            // Filtrele aleg din ce s-a încărcat, deci butonul rămâne și când nu s-a găsit nimic.
            if (d != null && dupa != null) bt("Arată mai multe", "add", "g lat") { S.fa { ia(true) } }
        }
        if (oblio) { val o = l.filter { !it.id.startsWith("tc-") }
            if (!f.gata) filtruOblio()
            if (stare == "netrimise") netrimiseOblio(f) else cart(if (f.gata) "De încasat din Oblio" else "De încasat") { if (o.isEmpty()) t("p", "liniste", if (S.facturi == null) "Facturile din Oblio nu au venit încă." else "Toate facturile din Oblio sunt plătite."); for (x in o) { val z = x.intarziere(S.azi); rt(x.client, x.document + (x.scadenta?.let { ", scadentă pe ${scurta(it)}" } ?: ""), x.sumaText(), "factura/${x.id}", cheie = x.id, jos = { if (x.dinRegistru != null) et("Plătită, de marcat în Oblio", "b") else if (z > 0) et("Întârzie ${zile(z)}", "o"); if (x.inSPV == false) et("Netrimisă în SPV", "a") else if (x.inSPV == true) et("În SPV", "v") }) } }
            if (!f.gata) { nota("Facturile noi se emit în Oblio. Poți factura și direct din ȚinCont, cu o serie nouă, iar clienții din Oblio se aduc cu o apăsare."); bt("Facturează direct din ȚinCont", "auto_awesome", "s", if (S.acces) "facturare" else "abonament") } }
    }
    /** Cine are doar Oblio nu are filtrele facturilor făcute aici, dar tot poate avea facturi netrimise. */
    private fun Fel.filtruOblio() { if (S.netrimise.isNotEmpty() || stare == "netrimise") cipuri(stare, listOf("" to "Toate", "netrimise" to "Netrimise"), "Ce facturi") { stare = it } }
    /** Facturile din Oblio care nu au ajuns în SPV, plătite sau nu: cele numărate pe Acasă. */
    private fun Fel.netrimiseOblio(f: Facturare) = cart(if (f.gata) "Netrimise din Oblio" else "Netrimise în SPV") { val n = S.netrimise.filter { !it.id.startsWith("tc-") }
        if (n.isEmpty()) t("p", "liniste", if (S.facturi == null) "Facturile din Oblio nu au venit încă." else "Toate facturile din Oblio sunt trimise.")
        fun Fel.cand(x: FacturaNetrimisa) = if (x.termen < S.azi) et("Termenul a trecut pe ${scurta(x.termen)}", "o") else et("De trimis până pe ${scurta(x.termen)}", "a")
        if (pc && n.isNotEmpty()) tabel("Netrimise din Oblio", listOf(Col("Număr", 16), Col("Client", 34), Col("Emisă", 16), Col("SPV", 34))) { for (x in n) rd(x.id, apasa = { du("factura/${x.id}") }) { nume(x.document, null, "factura/${x.id}"); c(x.client, "tare"); c(scurta(x.emisa), "nw"); cel { cand(x) } } }
        else for (x in n) rt(x.client, x.document, href = "factura/${x.id}", sageata = true, cheie = x.id, jos = { cand(x) }) }
    private fun Fel.golFacturi() = gol("inbox", if (stare.isNotEmpty()) "Nicio factură aici" else if (tip == "factura") "Nicio factură încă" else if (tip == "proforma") "Nicio proformă încă" else "Nicio chitanță încă", if (stare.isNotEmpty()) (if (dupa != null) "Printre cele încărcate. Apasă Arată mai multe." else "Alege altă stare.") else if (tip == "chitanta") "Chitanța se face din factura plătită în numerar." else "Apasă Factură nouă. Durează sub un minut.")
    private fun filtrate(d: List<DocumentFactura>?) = d.orEmpty().filter { when (stare) { "" -> true; "deincasat" -> it.tip == "factura" && it.rest > 0 && it.stare != "stornata"; "intarziate" -> it.stare == "intarziata"; "incasate" -> it.stare == "platita"; else -> it.sePoateTrimite || S.netrimiseAici.any { n -> n.id == "tc-${it.id}" } } }
    private fun Fel.pornesteFacturarea() = div("trei2 porniri") {
        cart(null, "oranj") { e("span", "patrat") { simbol("description") }; t("h2", null, "Fă facturile direct de aici"); t("p", null, "Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura."); bt("Pornește facturarea", href = if (S.acces) "facturare" else "abonament") }
        cart { e("span", "patrat") { simbol("link_off") }; t("h2", null, "Folosesc Oblio"); t("p", null, "Dacă facturezi deja acolo și vrei să rămâi, legi contul și le vezi aici."); bt("Leagă Oblio", href = "oblio") }
        cart { e("span", "patrat") { simbol("compare_arrows") }; t("h2", null, "Facturi și plăți"); t("p", null, "Ce e plătit, ce nu și ce nu are factură."); bt("Vezi", href = "plati") }
    }
    private fun Fel.primiteTel(f: Facturare) {
        val l = primite ?: return
        if (l.isEmpty()) { cart { gol("inbox", if (f.anaf.legat) "Nicio factură primită încă" else "Facturile de la furnizori vin singure", if (f.anaf.legat) "Le căutăm singuri de câteva ori pe zi. ANAF le arată la câteva minute după ce le trimite furnizorul." else "Conectezi o dată SPV și le vezi aici pe toate, timp de 12 luni. Le treci la cheltuieli dintr-o apăsare."); if (!f.anaf.legat) div("mijloc") { bt("Conectează SPV", "verified_user", "p", "conectare") } }; return }
        val r = S.evidenta?.registru; fun trecuta(x: FacturaPrimita) = r?.let(x::inRegistru) != null
        val (noi, restul) = l.filter { it.stare != "ascunsa" || ascunse }.partition { it.stare == "noua" && it.seCheltuie && !trecuta(it) }
        fun Fel.rand(x: FacturaPrimita) = rt(x.nume, x.numar + ", " + zi(x.emisa), Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}", "primita/${x.id}", cheie = x.id, jos = { et(x.eticheta(S.azi, trecuta(x)), if (x in noi) "o" else if (x.stare == "ascunsa") "n" else "b") })
        if (noi.isNotEmpty()) cart("Noi") { for (x in noi) rand(x) }
        if (restul.isNotEmpty()) cart { for (x in restul) rand(x) }; if (noi.isEmpty() && restul.isEmpty()) cart { gol("inbox", "Nimic de văzut", "Toate sunt ascunse din listă.") }
        if (dupa != null) bt("Arată mai multe", "add", "g") { S.fa { ia(true) } }
        if (l.any { it.stare == "ascunsa" }) cart { comutator("Arată și cele ascunse", ascunse) { ascunse = it } }
        nota("Vin singure din SPV și le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.")
    }

    // ---- pe calculator
    override val sub get() = if (fix == "primite") "Vin singure din SPV, de la furnizorii tăi." else "Ce ai emis, ce a ajuns la ANAF și ce s-a plătit."
    override val inapoiPc: String? get() = null
    override fun primeste(r: String): Boolean { if (fix != "primite" || r != "primite" && !r.startsWith("primita/")) return false; ales = r.substringAfter("primita/", "").ifEmpty { ales }; return true }
    private var stare = if (fix == null && filtru == "netrimise") filtru else ""; private var detaliu: PrimitaEcran? = null
    override fun Fel.actiuniPc() {
        val f = S.facturare ?: return
        if (fix == "primite") { if (f.anaf.legat) bt("Caută acum", "refresh") { S.fa { cautaPrimite() } } }
        else if (f.gata) { bt("Proformă", "add", href = if (S.acces) "docnou" else "abonament") { S.tipNou = "proforma" }; bt("Factură nouă", "note_add", "p", if (S.acces) "docnou" else "abonament") }
        else if (S.firmaOblio != null) bt("Factură nouă în Oblio", "note_add", "p", if (S.acces) "facturanoua" else "abonament")
    }
    private suspend fun cautaPrimite() { val x = FacturaPrimita.lista(text("POST", "/primite")); primite = x.facturi; dupa = x.dupa; S.spune(if (x.noi == 0) "Nimic nou" else if (x.noi == 1) "A venit o factură" else "Au venit ${x.noi} facturi") }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; val oblio = S.firmaOblio != null
        if (f == null) { if (!S.lucreaza) cart { gol("error_outline", "Facturile nu au venit", "Verifică internetul și deschide din nou.") }; return }
        if (fix == "primite") { primitePc(f); return }
        if (!f.gata && !oblio) { pornesteFacturarea(); return }
        val l = S.deIncasat; val tarzii = l.filter { it.intarziere(S.azi) > 0 }; val luna = S.azi.iso.take(7); val d = documente
        div("cifre2") {
            cifra("De încasat", FacturaDeIncasat.totalLei(l), if (l.size == 1) "O factură" else "${l.size} facturi", "albastru")
            cifra("Întârziate", FacturaDeIncasat.totalLei(tarzii), if (tarzii.isEmpty()) "Nicio factură întârziată" else tarzii.maxBy { it.intarziere(S.azi) }.let { "${it.client}, ${zile(it.intarziere(S.azi))}" }, if (tarzii.isEmpty()) "pal" else "oranj")
            if (f.gata && tip == "factura" && d != null) d.filter { it.emisa.startsWith(luna) && it.moneda == "RON" }.let { x -> cifra("Facturat în ${Zi.luni[S.azi.luna - 1]}", Bani(x.sumOf { it.total }), if (x.size == 1) "O factură" else "${x.size} facturi", "gri") }
        }
        if (f.gata) {
            val v = filtrate(d)
            val a = v.firstOrNull { it.id == ales } ?: v.firstOrNull()
            doua2("lat-mic", {
                cart {
                    div("unelte") { segmente(tip, listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe"), "Ce documente") { tip = it; stare = ""; ales = null; documente = null; S.fa { ia() } }
                        if (tip == "factura") alegere("Stare", stare, listOf("" to "Toate stările", "deincasat" to "De încasat", "intarziate" to "Întârziate", "incasate" to "Încasate", "netrimise" to "Netrimise în SPV")) { alegeStarea(it) }.atribute["class"] = "camp ascunsa" }
                    if (d != null && v.isEmpty()) golFacturi()
                    if (v.isNotEmpty()) tabel("Documentele emise", if (tip == "factura") listOf(Col("Număr", 14), Col("Client", 25), Col("Emisă", 11), Col("Scadentă", 12), Col("SPV", 13), Col("Plată", 13), Col("Suma", 12, true)) else listOf(Col("Număr", 18), Col("Client", 38), Col("Emisă", 16), Col("Stare", 14), Col("Suma", 14, true))) {
                        for (x in v) rd(x.id, if (x.id == a?.id) "ales" else null, { ales = x.id }) {
                            nume(x.document, if (x.tip == "storno") "storno" else null) { ales = x.id }; c(x.client, "tare"); c(zi(x.emisa), "nw")
                            if (tip == "factura") { c(zi(x.scadenta), "nw"); cel { spvEt(x) }; cel { plataEt(x) } } else cel { x.eticheta(S.azi)?.let { et(it, "b") } }
                            cd(Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}", "g")
                        }
                    }
                    if (dupa != null) div("total2") { bt("Arată mai multe", "add", "g") { S.fa { ia(true) } } }
                }
            }, { if (a != null) scurt(a) })
        }
        if (oblio) { val o = l.filter { !it.id.startsWith("tc-") }
            if (!f.gata) filtruOblio()
            if (stare == "netrimise") netrimiseOblio(f) else cart(if (f.gata) "De încasat din Oblio" else "De încasat") { if (o.isEmpty()) t("p", "liniste", if (S.facturi == null) "Facturile din Oblio nu au venit încă." else "Toate facturile din Oblio sunt plătite.") else tabel("De încasat din Oblio", listOf(Col("Număr", 16), Col("Client", 34), Col("Scadentă", 16), Col("Stare", 20), Col("Suma", 14, true))) { for (x in o) { val z = x.intarziere(S.azi); rd(x.id, apasa = { du("factura/${x.id}") }) { nume(x.document, null, "factura/${x.id}"); c(x.client, "tare"); c(x.scadenta?.let(::scurta) ?: "", "nw"); cel { if (x.dinRegistru != null) et("Plătită, de marcat în Oblio", "b") else if (z > 0) et("Întârzie ${zile(z)}", "o") else if (x.inSPV == false) et("Netrimisă în SPV", "a") else if (x.inSPV == true) et("În SPV", "v") }; cd(x.sumaText(), "g") } } } }
            if (!f.gata) div("rand2b") { nota("Facturile noi se emit în Oblio. Poți factura și direct din ȚinCont, cu o serie nouă, iar clienții din Oblio se aduc cu o apăsare."); bt("Pornește facturarea", "auto_awesome", "s", if (S.acces) "facturare" else "abonament") }
        }
    }
    private fun zi(s: String?) = s?.let(Zi::iso)?.let { "${it.zi} ${it.lunaScurta}" + if (kotlin.math.abs(it.numar - S.azi.numar) > 300) " ${it.an}" else "" } ?: ""
    private fun Fel.spvEt(x: DocumentFactura) { val a = x.stareAnaf; if (a != null) et(when (x.anaf) { "ok" -> "Validată"; "nok" -> "Respinsă"; else -> "În lucru" }, when (x.anaf) { "ok" -> "v"; "nok" -> "o"; else -> "b" }) else if (x.spv == true) et("Trimisă", "v") else if (x.spv == false) et("Netrimisă", "a") }
    private fun Fel.plataEt(x: DocumentFactura) = when (x.stare) { "platita" -> et("Încasată", "b"); "partial" -> et("Parțial", "b"); "stornata" -> et("Stornată"); "intarziata" -> et(x.eticheta(S.azi) ?: "Întârziată", "o"); else -> if (x.tip == "storno") et("Storno") else et("De încasat") }
    /** Factura aleasă, pe scurt: unde a ajuns din patru pași și ce urmează. */
    private fun Fel.scurt(x: DocumentFactura) = cart(null, "fisa") {
        div("cap3") { div { t("h2", null, x.document); t("p", null, "${x.client}, emisă pe ${zi(x.emisa)}") }; ib("picture_as_pdf", "Deschide PDF", activ = !S.lucreaza) { deschidePdf { blob("GET", "/facturi/${x.id}/pdf") } } }
        div("suma3") { if (x.moneda == "RON") { if (x.total < 0) +"−"; sumaMare(Bani(x.total).abs, "m40") } else t("b", "sumamare m40", x.suma) }
        if (x.tip == "factura" || x.tip == "storno") { val termen = S.netrimise.firstOrNull { it.id == "tc-${x.id}" }?.termen
            val p = listOfNotNull(Triple("Emisă", zi(x.emisa), true), Triple("Trimisă pe email", x.trimisa?.let { ziua(it.la) } ?: "încă nu", x.trimisa != null), x.spv?.let { a -> Triple(if (x.anaf == "ok") "Validată de ANAF" else "Trimisă în SPV", if (a) "" else x.stareAnaf ?: termen?.let { "până pe ${it.zi} ${it.lunaScurta}" } ?: "", a) }, if (x.tip == "storno" || x.stare == "stornata") null else Triple("Încasată", if (x.stare == "platita") "" else if (x.rest in 1 until x.total) "mai sunt ${Bani(x.rest).text}" else x.scadenta?.let { "până pe ${zi(it)}" } ?: "", x.stare == "platita"))
            e("ol", "pasi3") { p.forEachIndexed { i, (n, d, ok) -> e("li", if (ok) "gata" else null) { e("span", "cerc") { if (ok) simbol("check") else +"${i + 1}" }; t("b", null, n); t("span", null, d) } } } }
        div("butoane2 plin2") {
            val trimite = x.spv == false && x.anaf !in setOf("trimite", "prelucrare", "detrimis"); if (trimite) bt(if (x.anaf == "nok") "Vezi de ce a respins-o ANAF" else "Trimite în SPV", "send", "p", "doc/${x.id}")
            if (x.tip == "factura" && x.rest > 0 && x.stare != "stornata") bt("Trece încasarea", "payments", if (trimite) "s" else "p", "doc/${x.id}"); if (x.tip == "proforma" && x.stare != "facturata") bt("Fă factura", "note_add", "p", if (S.acces) "docnou/${x.id}" else "abonament")
            bt("Deschide ${when (x.tip) { "proforma" -> "proforma"; "chitanta" -> "chitanța"; else -> "factura" }}", "open_in_new", "g", "doc/${x.id}")
        }
    }
    private var feluri = "toate"
    private fun Fel.primitePc(f: Facturare) {
        val l = primite ?: return
        if (l.isEmpty()) { cart { gol("inbox", if (f.anaf.legat) "Nicio factură primită încă" else "Facturile de la furnizori vin singure", if (f.anaf.legat) "Le căutăm singuri de câteva ori pe zi. ANAF le arată la câteva minute după ce le trimite furnizorul." else "Conectezi o dată SPV și le vezi aici pe toate, timp de 12 luni. Le treci la cheltuieli dintr-o apăsare."); if (!f.anaf.legat) div("mijloc") { bt("Conectează SPV", "verified_user", "p", "conectare") } }; return }
        val r = S.evidenta?.registru; fun trecuta(x: FacturaPrimita) = r?.let(x::inRegistru) != null
        val noi = l.filter { it.stare == "noua" && it.seCheltuie && !trecuta(it) }; val v = when (feluri) { "noi" -> noi; "ascunse" -> l.filter { it.stare == "ascunsa" }; else -> l.filter { it.stare != "ascunsa" } }
        val a = v.firstOrNull { it.id == ales } ?: v.firstOrNull(); if (a != null && detaliu?.id != a.id) detaliu = PrimitaEcran(a.id) { x -> primite = primite?.map { if (it.id == x.id) x.copy(linii = it.linii) else it } }
        doua2("lat-mic", {
            cart {
                div("unelte") { segmente(feluri, listOf("noi" to "Noi, ${noi.size}", "toate" to "Toate", "ascunse" to "Ascunse"), "Ce vezi") { feluri = it; ales = null } }
                if (v.isEmpty()) gol("inbox", if (feluri == "noi") "Nicio factură nouă" else "Nimic ascuns", if (feluri == "noi") "Toate sunt trecute la cheltuieli." else "Aici ajung cele pe care le ascunzi din listă.")
                else tabel("Facturi primite", listOf(Col("Furnizor", 34), Col("Factura", 18), Col("Emisă", 14), Col("Stare", 19), Col("Suma", 15, true))) { for (x in v) { val tr = trecuta(x); rd(x.id, if (x.id == a?.id) "ales" else null, { ales = x.id }) { nume(x.nume) { ales = x.id }; c(x.numar); c(zi(x.emisa), "nw"); cel { et(x.eticheta(S.azi, tr), if (x.stare == "noua" && x.seCheltuie && !tr) "o" else if (x.stare == "ascunsa") "n" else "b") }; cd(Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}", "g") } } }
                if (dupa != null) div("total2") { bt("Arată mai multe", "add", "g") { S.fa { ia(true) } } }
            }
            nota("Le păstrăm 12 luni. Dacă o treci la cheltuieli, rămâne în registru cât ai contul.")
        }, { detaliu?.takeIf { a != null }?.let { with(it) { fisa() } } })
    }
}

/** Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură. */
class PlatiEcran : Ecran() {
    override val titlu = "Facturi și plăți"
    override val inapoi = "facturi"
    private var pornit = false; private var primite: List<FacturaPrimita>? = null; private var picat = false; private val toate = mutableSetOf<String>()
    /** Ce e în registru se vede și când facturile nu vin: acolo nu se deschide o eroare peste listă, ci se spune în pagină. */
    private suspend fun ia() { picat = false; try { iaFacturile() } catch (e: Refuz) { if (e.cod == 401) throw e; picat = true } catch (e: EroareCuMesaj) { picat = true } }
    private suspend fun iaFacturile() {
        S.iaFacturare(); S.reiaProprii(); val l = mutableListOf<FacturaPrimita>(); var dupa: String? = null
        if (S.facturare?.gata == true && S.facturare?.anaf?.disponibil == true) do { val x = FacturaPrimita.lista(text("GET", "/primite" + (dupa?.let { "?dupa=${encodeURIComponent(it)}" } ?: ""))); l += x.facturi; dupa = x.dupa } while (dupa != null && x.facturi.isNotEmpty() && l.size < 1_000)
        primite = l
    }
    override fun Fel.actiuni() { ib("account_balance", "Extras bancar", if (S.acces) "extras" else "abonament") }
    override fun Fel.continut() { fileFacturi("plati"); continutPc() }

    // ---- pe calculator
    override val sub get() = "Fiecare factură cu banii ei. Ce nu are pereche e sus."
    override val inapoiPc: String? get() = null
    override fun Fel.actiuniPc() { bt("Extras bancar", "account_balance", "p", if (S.acces) "extras" else "abonament") }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val e = S.evidenta ?: return; val p = primite; val r = e.registru
        if (p == null && !picat) return
        if (p == null) div("atent venit5", "role" to "status") { simbol("warning"); div { t("b", null, "Facturile nu au venit"); t("span", null, "Verifică internetul. Mai jos e doar ce se vede din registru.") }; bt("Încearcă din nou", "refresh") { S.fa { ia() } } }
        val x = FacturiSiPlati(r, S.deIncasat, p.orEmpty(), S.azi, { e.eVerificat("document-$it") }) { it in S.documente }
        fun <T> Fel.coloana(t: String, total: Bani, d: String, clasa: String, l: List<T>, rand: Fel.(T) -> Unit) = e("section", "coloana $clasa") { div("sus3") { t("h2", null, t); sumaMare(total, "m30"); t("small", null, d) }
            val tot = t in toate || l.size <= 6; for (y in if (tot) l else l.take(5)) rand(y); if (!tot) div("total2") { bt("Arată toate cele ${l.size}", "add", "g") { toate += t } } }
        fun Fel.linie(ruta: String?, n: String, d: String, s: String, et: Pair<String, String>? = null, b: (Fel.() -> Unit)? = null) = div("linie") { div { if (ruta != null) e("a", null, "href" to "#/$ruta") { +n } else t("b", null, n); t("small", null, d); if (et != null) et(et.first, et.second); b?.invoke(this) }; t("b", "nr2", s) }
        fun cate(n: Int, una: String, multe: String) = if (n == 0) "Nimic de rezolvat" else if (n == 1) una else "$n $multe"
        div("coloane4") {
            if (p != null) coloana("De primit de la clienți", x.totalDePrimit, cate(x.dePrimit.size, "O factură emisă", "facturi emise"), "albastru", x.dePrimit) { f -> val z = f.intarziere(S.azi); linie(if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}", f.client, f.document + if (z > 0) "" else f.scadenta?.let { ", până pe ${scurta(it)}" } ?: "", f.sumaText(), if (z > 0) "Întârzie ${zile(z)}" to "o" else null) }
            if (p != null) coloana("De plătit la furnizori", x.totalDePlatit, cate(x.dePlatit.size, "O factură primită", "facturi primite"), "oranj", x.dePlatit) { f -> linie("primita/${f.id}", f.nume, f.numar + (f.scadenta?.let(Zi::iso)?.let { ", până pe ${scurta(it)}" } ?: ""), f.plata.text + if (f.moneda == "RON") "" else " ${f.moneda}", if (f.id in x.parPlatite) "Pare plătită deja" to "b" else f.eticheta(S.azi).takeIf { it != "Nouă" }?.let { it to "o" }) }
            coloana("Încasări fără factură", x.totalIncasariFara, if (x.incasariFara.isEmpty()) "Nimic de rezolvat" else "Scrie numărul facturii sau emite-o", "pal", x.incasariFara) { o -> val m = r.sePoateModifica(o.id); linie(if (m) "adauga/${o.id}" else null, o.explicatie, scurta(o.data), o.suma.text, if (m) null else "Lună închisă" to "n") { if (m && S.facturare?.gata == true) bt("Fă factura", "note_add", "s mic2", if (S.acces) "docnou" else "abonament") { S.pentruIncasare = o } } }
            coloana("Plăți fără factură", x.totalPlatiFara, if (x.platiFara.isEmpty()) "Nimic de rezolvat" else "Nu sunt cheltuieli până nu o pui", "pal", x.platiFara) { o -> linie(if (r.sePoateModifica(o.id)) "adauga/${o.id}" else null, o.explicatie, "${scurta(o.data)}, ${o.document}", o.suma.text) { e("label", "bt s mic2 fisier2") { simbol("attach_file"); t("span", null, "Pune factura"); e("input", null, "type" to "file", "accept" to "application/pdf,image/*", "aria-label" to "Pune factura pentru ${o.explicatie}") { la("change") { ev -> val i = ev.target as HTMLInputElement; i.files?.item(0)?.let { ataseaza(o.id, it) }; i.value = "" } } } } }
        }
        // Mișcările din bancă ale căror facturi sunt deja puse, cele mai noi întâi.
        val pot = r.operatiuni.filter { it.storneaza == null && !r.esteStornata(it.id) && S.azi.numar - it.data.numar <= 366 && if (it.fel == FelOperatiune.Venit) !it.document.startsWith("Extras ") && it.mod == Mod.banca else !it.fel.esteIncasare && it.id in S.documente }.sortedWith(compareByDescending<Operatiune> { it.data.numar }.thenByDescending { it.id })
        if (pot.isNotEmpty() && pc) cart("Potrivite", dreapta = { et("${pot.size} în ultimul an", "v") }) { tabel("Facturi potrivite cu banii", listOf(Col("Data", 12), Col("Partener", 32), Col("Document", 20), Col("Potrivire", 21), Col("Lei", 15, true))) { for (o in pot.take(12)) rd("p${o.id}", apasa = { du("registru/${o.data.an * 12 + o.data.luna - 1}/${o.id}") }) { c("${o.data.zi} ${o.data.lunaScurta}", "nw"); nume(o.explicatie, null, "registru/${o.data.an * 12 + o.data.luna - 1}/${o.id}"); c(o.document); cel { e("span", "potrivit") { simbol("check_circle"); +"Factură și bani" } }; cd((if (o.fel.esteIncasare) "" else "−") + o.suma.text, "g") } } }
    }
}

/** O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă. */
class PrimitaEcran(val id: String, private val peSchimbare: (FacturaPrimita) -> Unit = {}) : Ecran() {
    override val titlu get() = if (pc) "Factură primită" else f?.nume ?: "Factură primită"
    override val inapoi = "primite"
    private var pornit = false; private var f: FacturaPrimita? = null; private var picat = false
    private fun trece(x: FacturaPrimita, o: Operatiune?) = S.fa {
        val b = blob("GET", "/primite/$id/pdf")
        // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
        if (o != null && !S.evidenta!!.registru.sePoateModifica(o.id)) { S.trimiteDocument(o.id, b); f = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to "folosita").toString())); S.spune("Factura e atașată plății") }
        else { if (window.location.hash.let { it == "#/primita/$id" || pc && it.startsWith("#/primit") }) { S.dinPrimita = Triple(x, b, o?.id ?: 0); du("adauga/${o?.id ?: 0}") } }
    }
    private fun pune(stare: String) = S.fa { f = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to stare).toString())).also(peSchimbare) }
    /** Pe calculator stă în dreapta listei. */
    fun Fel.fisa() {
        porneste(); val x = f ?: run { cart(null, "fisa") { if (picat) div("picat") { t("p", null, "Factura nu s-a deschis."); bt("Încearcă din nou", "refresh") { picat = false; pornit = false } } else t("p", "liniste", "Se deschide factura…") }; return }; val r = S.evidenta?.registru; val trecuta = r?.let(x::inRegistru)
        cart(null, "fisa") {
            if (pc) div("cap3") { div { t("h2", null, x.nume); t("p", null, "${x.numar}, emisă pe ${ziuaDin(x.emisa)}") } }
            div("suma3") { if (x.moneda == "RON") { if (x.total < 0) +"−"; sumaMare(Bani(x.total).abs, "m40") } else t("b", "sumamare m40", x.suma) }
            if (x.seCheltuie && x.plata.valoare != x.total) t("p", null, "De plătit acum ${x.plata.text}, fără avansul plătit deja."); x.scadenta?.let { t("p", null, "De plătit până pe ${ziuaDin(it)}") }
            if (x.linii.isNotEmpty()) e("dl", "perechi") { for (l in x.linii) div { e("dt") { +l.nume.ifEmpty { "Fără denumire" }; t("small", null, "${Cantitate.text(l.cant)} ${l.um} × ${Bani(l.pret).text}".replace("  ", " ")) }; t("dd", null, Bani(l.valoare ?: 0).text) }; if (x.tva != 0L) div { e("dt") { +"TVA din total"; t("small", null, "Nu îl deduci, deci intră tot la cheltuieli") }; t("dd", null, Bani(x.tva).text) } }
            perechi(listOfNotNull(x.furnizor.cui.takeIf { it.isNotEmpty() }?.let { "CUI" to it }, x.furnizor.adresa.takeIf { it.isNotEmpty() }?.let { "Adresa" to it }, if (x.original) "Sigiliul ANAF" to "Păstrat" else null, x.pana?.let { "Se păstrează până pe" to ziuaDin(it) }))
            x.lamurire?.let { nota(it) }
            if (trecuta != null) div("facut") { simbol("check_circle"); div { t("b", null, "E la cheltuieli"); t("small", null, "${trecuta.explicatie}, ${trecuta.data.text}, ${trecuta.suma.text} lei") } }
            if (trecuta == null && x.stare == "noua" && x.seCheltuie) r?.let { x.platiPotrivite(it) { y -> y in S.documente } }.orEmpty().let { p -> if (p.isNotEmpty()) div("potriviri") { t("b", null, "Ai plătit-o deja?"); t("small", null, "Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea."); for (o in p) bt("${o.explicatie}, ${scurta(o.data)}", "attach_file") { if (S.acces) trece(x, o) else du("abonament") } } }
            div("butoane2 plin2") {
                if (pc && deTrecut) bt("Trece la cheltuieli", "check", "p") { if (S.acces) trece(x, null) else du("abonament") }
                if (trecuta != null) { if (r.sePoateModifica(trecuta.id)) bt("Vezi plata", "edit", "s", "adauga/${trecuta.id}"); bt("Trece încă o plată", "add") { if (S.acces) trece(x, null) else du("abonament") } }
                div("doi") {
                    if (x.tip != "necitita") bt("PDF", "picture_as_pdf") { deschidePdf { blob("GET", "/primite/$id/pdf") } }
                    if (x.original) bt("Original ANAF", "verified_user") { S.fa { descarca("Primita-${x.numar.replace(Regex("[^A-Za-z0-9.-]+"), "-")}-ANAF.zip", blob("GET", "/primite/$id/arhiva", tip = "application/zip")) } }
                    if (trecuta == null) { if (x.stare == "folosita") bt("Pune-o la noi", "undo") { pune("noua") } else if (x.stare == "ascunsa") bt("Arată din nou", "visibility") { pune("noua") } else bt("Ascunde", "visibility_off") { pune("ascunsa") } }
                }
            }
            if (!x.original) nota("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.")
        }
    }
    private fun porneste() {
        if (!pornit) { pornit = true; S.laDeschidere {
            var y = try { FacturaPrimita.dinJson(text("GET", "/primite/$id")) } catch (e: Throwable) { picat = true; throw e }
            // Plata a fost salvată, dar semnul nu a ajuns atunci la server.
            if (y.stare == "noua" && S.evidenta?.registru?.let(y::inRegistru) != null) y = FacturaPrimita.dinJson(text("POST", "/primite/$id", corp("stare" to "folosita").toString()))
            f = y; peSchimbare(y)
        } }
    }
    // ---- pe telefon
    private val deTrecut get() = f?.let { x -> x.stare == "noua" && x.seCheltuie && S.evidenta?.registru?.let(x::inRegistru) == null } == true
    override val subTel get() = f?.let { "${it.numar}, emisă pe ${ziuaDin(it.emisa)}" }
    override val areJos get() = deTrecut
    override fun Fel.jos() { f?.let { x -> bt("Trece la cheltuieli", "check", "p lat") { if (S.acces) trece(x, null) else du("abonament") } } }
    override fun Fel.continut() { fisa() }
}

/** Un document emis: se vede, se trimite, se încasează sau se stornează. Nu se modifică. */
class DocumentEcran(private val id: String) : Ecran() {
    override val titlu get() = date?.first?.let { "${it.numeTip} ${it.document}" } ?: "Factură"
    override val inapoi = "facturi"
    private var pornit = false
    private var date: Pair<DocumentFactura, DetaliiFactura>? = null
    private var raspuns = ""; private var catre = ""; private var data = S.azi; private var suma = ""; private var lei = ""; private var mod = Mod.banca; private var chitanta = true; private var cheie = cheieNoua()
    private fun pune(j: String) { val x = DetaliiFactura.dinJson(j); date = x; pusaPe?.let { (z, s, cate) -> if (x.second.laFel(z, s) > cate) { pusa.gata(); pusaPe = null } }; catre = x.first.trimisa?.catre ?: x.second.continut.client.email; suma = Bani(x.first.rest).text; lei = ""; cheie = cheieNoua(); data = S.facturare?.ziua(S.azi) ?: S.azi }
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); pune(text("GET", "/facturi/$id")); vegheaza() }
    private var veghe: Job? = null
    /** Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori. */
    private fun vegheaza() { if (veghe?.isActive == true || !inLucru()) return; veghe = S.lucru.launch { for (i in 0 until 8) { delay(16_000); if (!deschis() || !inLucru()) return@launch; if (S.lucreaza) continue; try { val j = text("GET", "/facturi/$id"); if (S.lucreaza || !deschis()) continue; date = DetaliiFactura.dinJson(j); deseneaza(); if (date?.first?.anaf == "ok") S.reiaProprii() } catch (_: Throwable) { } } } }
    private fun inLucru() = date?.first?.anaf in setOf("trimite", "prelucrare")
    private fun deschis() = window.location.hash == "#/doc/$id"

    // ---- pe calculator
    override val sub get() = date?.first?.let { listOfNotNull(it.client, it.suma, it.eticheta(S.azi)).joinToString(", ") }
    private var foaie: Blob? = null; private var foaieCeruta = false; private var foaieEroare: String? = null
    override fun Fel.actiuniPc() {
        val (f, d) = date ?: return
        bt("PDF", "picture_as_pdf") { deschidePdf { blob("GET", "/facturi/$id/pdf") } }
        if (f.tip in setOf("factura", "storno") && d.lipsaXml == null) bt("Fișierul pentru ANAF", "download") { S.fa { descarca("${f.serie}-${f.numar}.xml", blob("GET", "/facturi/$id/xml", tip = "application/xml")) } }
        if (f.tip == "proforma" && f.stare != "facturata") bt("Fă factura", "note_add", "p", if (S.acces) "docnou/$id" else "abonament")
        if (f.tip == "factura" && f.stare != "stornata") bt("Stornează", "undo", "r", eticheta = "Stornează factura") { cereStorno(f, d) }
    }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val (f, d) = date ?: return
        if (!foaieCeruta) { foaieCeruta = true; S.lucru.launch { try { foaie = blob("GET", "/facturi/$id/pdf") } catch (e: Throwable) { foaieEroare = e.mesaj }; deseneaza() } }
        doua2("lat-mare", { e("section", "masa") { val b = foaie; val pic = foaieEroare; if (pic != null) div("picat") { t("p", null, pic); bt("Încearcă din nou", "refresh") { foaieEroare = null; foaieCeruta = false } } else if (b == null) div("asteapta") { div("roata"); t("span", null, "Se deschide factura…") } else foaie(b, "pdf") } }, {
            if (f.tip in setOf("factura", "storno")) efactura(f, d)
            if (f.tip == "factura" && f.rest > 0) incasare(f)
            trimiteri(f)
            platite(d)
            val l = listOfNotNull(d.continut.referinta?.let { "Stornează" to it }, d.continut.pentru?.let { "Pentru" to it }, d.continut.totalLei?.let { "În lei, la cursul BNR ${d.continut.curs}" to "${Bani(it).text} lei" })
            if (l.isNotEmpty() || d.stornata != null || d.facturata != null) cart("Legături") { perechi(l); div("butoane2") { d.stornata?.let { bt("Vezi factura de storno", "undo", "s", "doc/$it") }; d.facturata?.let { bt("Vezi factura făcută din ea", "description", "s", "doc/$it") } } }
            if (f.tip == "factura" && f.stare != "stornata") nota("O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.")
        })
    }
    private fun cereStorno(f: DocumentFactura, d: DetaliiFactura) = confirma("Stornezi ${f.document}?", "Se emite o factură cu aceeași sumă, cu minus. " + (if (d.incasari.isNotEmpty()) "Dacă dai banii înapoi, treci plata și în registru." else "Nu mai apare la de încasat."), "Stornează") { S.fa { val x = DetaliiFactura.dinJson(text("POST", "/facturi/$id/storno", "{}")).first; S.reiaProprii(); S.spune("${x.document} e emisă"); gataEcran("doc/${x.id}") } }

    // ---- pe telefon
    private val sePlateste get() = date?.first?.let { it.tip == "factura" && it.rest > 0 } == true; private val seFace get() = date?.first?.let { it.tip == "proforma" && it.stare != "facturata" } == true
    private val dejaPlatita get() = S.deIncasat.firstOrNull { it.id == "tc-$id" }?.dinRegistru
    override val areJos get() = sePlateste || seFace
    override fun Fel.jos() { val f = date?.first ?: return; val r = dejaPlatita
        if (seFace) bt("Fă factura", "note_add", "p lat", if (S.acces) "docnou/$id" else "abonament")
        else if (r != null) bt("Trece plata pe factură", "payments", "p lat") { treceProprie(f, r) }
        else bt("Trece încasarea", "payments", "p lat") { if (!S.acces) du("abonament") else foaie("A plătit?", "${f.client}, ${f.document}") { date?.first?.let { x -> val inLei = x.moneda == "RON"
            if (x.rest < x.total) t("p", null, "Rest de plată ${Bani(x.rest).text} ${if (inLei) "lei" else x.moneda}."); campSuma(suma, if (inLei) "Suma, lei" else "Suma, ${x.moneda}") { suma = it }
            segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it }; div("campuri unu fara") { if (!inLei) campBani("Suma în lei", lei) { lei = it }; campData("Data plății", data, S.azi) { data = it } }
            if (mod == Mod.numerar && inLei) comutator("Fă și chitanța", chitanta) { chitanta = it }; if (!inLei) nota("În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.")
            bt("Trece încasarea", "check", "p lat", eticheta = "Trece încasarea în registru") { incaseaza(x, inLei) } } } } }
    private fun treceProprie(f: DocumentFactura, r: Operatiune) = S.fa { S.marcheaza(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document)); ia(); S.reiaProprii() }
    override fun ziNoua(veche: Zi, noua: Zi) { if (data == veche) data = noua }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val (f, d) = date ?: return; val a = S.facturare?.anaf; val lei = f.moneda == "RON"
        e("section", "bloc suma5") { div { t("b", null, f.client); if (lei) div("suma3") { if (f.total < 0) +"−"; sumaMare(Bani(f.total).abs, "m40") } else t("b", "sumamare m34", f.suma); t("span", null, if (f.tip == "factura" && f.stare !in setOf("platita", "stornata", "intarziata")) f.scadenta?.let { "De plătit până pe ${ziuaDin(it)}" } ?: f.eticheta(S.azi) ?: "" else (f.eticheta(S.azi) ?: f.numeTip) + if (f.stare == "intarziata") f.scadenta?.let { ", scadentă pe ${ziuaDin(it)}" } ?: "" else "") }
            e("button", "minifoaie", "type" to "button", "aria-label" to "Deschide PDF", "title" to "Deschide PDF") { t("i", null, ""); t("i", null, ""); t("i", null, ""); t("i", null, ""); apasa { deschidePdf { blob("GET", "/facturi/$id/pdf") } } } }
        dejaPlatita?.let { nota("Plata de ${it.suma.text} lei din ${it.data.text} e deja în registru. Mai trebuie trecută pe factură.") }
        if (f.tip == "factura") cart("Unde a ajuns") {
            pasi2(listOfNotNull(Triple("Emisă", ziuaDin(f.emisa), true), if (S.facturare?.trimite == true || f.trimisa != null) Triple("Trimisă pe email", f.trimisa?.let { "${it.catre}, ${ziua(it.la)}" } ?: "Încă nu", f.trimisa != null) else null,
                Triple("Trimisă în SPV", f.stareAnaf ?: if (f.spv == true) "Gata" else d.lipsaXml ?: S.netrimise.firstOrNull { it.id == "tc-$id" }?.let { "Până pe ${it.termen.text}" } ?: "În cel mult 5 zile lucrătoare", f.spv == true), Triple("Încasată", if (f.stare == "platita") "Toată suma" else if (f.stare == "stornata") "Nu mai e cazul, e stornată" else if (f.rest < f.total) "Mai sunt ${Bani(f.rest).text}" else "Când vin banii, o treci aici", f.stare == "platita")))
            if (a?.disponibil == true && !a.legat && f.spv != true) div("butoane2 plin2") { bt("Conectează SPV și pleacă singură", "verified_user", href = "conectare") } }
        cart { rt("Trimite PDF-ul", f.trimisa?.takeIf { f.tip != "factura" }?.let { "Trimis pe ${ziua(it.la)} la ${it.catre}" } ?: "WhatsApp, email sau altundeva", simbol = "send", sageata = true) { trimiteFoaie(f) }
            if (f.tip in setOf("factura", "storno")) rt("Fișierul pentru ANAF", d.lipsaXml ?: "Dacă o încarci singur în SPV", simbol = "download", sageata = d.lipsaXml == null, apasa = if (d.lipsaXml != null) null else ({ S.fa { descarca("${f.serie}-${f.numar}.xml", blob("GET", "/facturi/$id/xml", tip = "application/xml")) } }))
            if (f.tip == "factura" && f.stare != "stornata") rt("Stornează", "Dacă ai greșit ceva", simbol = "undo", fel = "n", rosu = true, sageata = true) { cereStorno(f, d) } }
        if (f.tip in setOf("factura", "storno")) efactura(f, d, true)
        cart("Pe factură") { e("dl", "perechi") { for (l in d.continut.linii) div { e("dt") { +l.nume; t("small", null, "${Cantitate.text(l.cant)} ${l.um} × ${Bani(l.pret).text}") }; t("dd", null, l.suma.text) }
            for ((x, y) in listOfNotNull(if (f.tip != "factura") "Emisă" to ziuaDin(f.emisa) else null, d.continut.referinta?.let { "Stornează" to it }, d.continut.pentru?.let { "Pentru" to it }, d.continut.totalLei?.let { "În lei, la cursul BNR ${d.continut.curs}" to "${Bani(it).text} lei" })) div { t("dt", null, x); t("dd", null, y) } }
            if (d.stornata != null || d.facturata != null) div("butoane2") { d.stornata?.let { bt("Vezi factura de storno", "undo", "s", "doc/$it") }; d.facturata?.let { bt("Vezi factura făcută din ea", "description", "s", "doc/$it") } } }
        platite(d)
    }
    private fun trimiteFoaie(f: DocumentFactura) = foaie("Trimite ${f.document}", f.client) {
        if (jsTypeOf(window.navigator.asDynamic().canShare) == "function") bt("WhatsApp sau altundeva", "send", "p lat") { S.fa { trimitePdf(f) } }
        bt("Deschide PDF", "picture_as_pdf", "s lat") { deschidePdf { blob("GET", "/facturi/$id/pdf") } }
        if (S.facturare?.trimite == true) { div("campuri unu fara") { campText("Emailul clientului", catre, "email") { catre = it } }; bt(if (date?.first?.trimisa == null) "Trimite pe email" else "Trimite din nou pe email", "send", "s lat", activ = '@' in catre) { trimiteEmail() } } }
    private fun trimiteEmail() = S.fa { val a = catre.trim(); pune(text("POST", "/facturi/$id/trimite", corp("catre" to a).toString())); inchideFoaia(); S.spune("Emailul a plecat la $a") }
    private fun Fel.trimiteri(f: DocumentFactura) { if (S.facturare?.trimite == true) cart("Trimite clientului") { div("campuri unu") { div("cu-buton") { campText("Emailul clientului", catre, "email") { catre = it }; bt(if (f.trimisa == null) "Trimite" else "Trimite din nou", "send", activ = '@' in catre) { trimiteEmail() } } }; f.trimisa?.let { t("p", "sub-camp", "Trimisă pe ${ziua(it.la)} la ${it.catre}.") } } }
    private fun Fel.platite(d: DetaliiFactura) { if (d.incasari.isNotEmpty()) grup("Plăți primite") { d.incasari.forEachIndexed { i, x -> randSuma(ziuaDin(x.data), Bani(x.suma).text, if (x.chitanta != null) "Chitanța ${x.document}" else if (x.tip == "Ordin de plata") "Prin bancă" else "Numerar", simbol = if (x.chitanta != null) "chevron_right" else "delete") {
            if (x.chitanta != null) du("doc/${x.chitanta}") else confirma("Scoți plata de pe factură?", "Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.", "Scoate plata") { S.fa { pune(text("DELETE", "/facturi/$id/incasare?i=$i")); S.reiaProprii() } }
        } } } }
    /** peFoaie: pe telefon, starea și fișierul stau deja în cartelele de deasupra. */
    private fun Fel.efactura(f: DocumentFactura, d: DetaliiFactura, peFoaie: Boolean = false) { grup("e-Factura, în SPV", d.lipsaXml ?: f.explicatieAnaf ?: if (S.facturare?.anaf?.legat == true) "Termenul e de 5 zile lucrătoare de la emitere." else "Fișierul se încarcă în Spațiul Privat Virtual, la RO e-Factura, în cel mult 5 zile lucrătoare de la emitere.") {
            if (!peFoaie) f.stareAnaf?.let { randSuma("Stare", it) }
            if (f.sePoateTrimite && S.facturare?.anaf?.legat == true && d.lipsaXml == null) randText(if (f.anaf == null) "Trimite în SPV" else "Trimite din nou în SPV", "send", activ = !S.lucreaza) { S.fa { try { date = DetaliiFactura.dinJson(text("POST", "/facturi/$id/anaf")) } catch (e: Refuz) { if (e.cod != 401) { S.iaFacturare(); date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")) }; throw e }; S.reiaProprii(); vegheaza() } }
            if (f.anaf in setOf("trimite", "prelucrare")) randText("Verifică acum", "refresh", activ = !S.lucreaza) { S.fa { date = DetaliiFactura.dinJson(text("GET", "/facturi/$id")); S.reiaProprii() } }
            if (f.anaf == "ok") randText("Descarcă factura cu sigiliul ANAF", "verified_user", activ = !S.lucreaza) { S.fa { descarca("${f.serie}-${f.numar}-ANAF.zip", blob("GET", "/facturi/$id/sigiliu", tip = "application/zip")) } }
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
            if (!direct && f.spv == false && f.sePoateBifa && d.lipsaXml == null && !peTelefon) { linkuri(listOf(LinkGhid("Deschide pagina de încărcare din SPV", "https://spv.anaf.ro/spv/eFactura_v2/transmitere?language=ro"))); pasi(listOf("Apasă sus Fișierul pentru ANAF.", "În SPV, la Transmitere factură, lași UBL și alegi CUI-ul tău la CIF factură.", "Apeși Încarcă fișier, alegi ${f.serie}-${f.numar}.xml, apoi Transmitere XML factură.", "Te întorci aici și bifezi că ai încărcat-o.")) }
            f.spv?.takeIf { f.sePoateBifa }?.let { a -> comutator(if (f.anafManual) "E la ANAF, am verificat în SPV" else "Am încărcat-o la ANAF", a) { v -> S.fa { pune(text("POST", "/facturi/$id/spv", buildJsonObject { put("da", v) }.toString())); S.reiaProprii() } } } } }
    private fun Fel.incasare(f: DocumentFactura) {
        val r = dejaPlatita; val inLei = f.moneda == "RON"
        if (r != null) { nota("Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru. Mai trebuie trecută pe factură."); bt("Trece plata pe factură", "payments", "p") { treceProprie(f, r) }; return }
        cart("A plătit?", dreapta = { f.scadenta?.let { et(if (f.stare == "intarziata") f.eticheta(S.azi)!! else "Până pe ${ziuaDin(it)}", if (f.stare == "intarziata") "o" else "n") } }) {
            if (f.rest < f.total) t("p", null, "Rest de plată ${Bani(f.rest).text} ${if (inLei) "lei" else f.moneda}."); div("campuri doi2") { campData("Data plății", data, S.azi) { data = it }; campBani(if (inLei) "Suma, lei" else "Suma, ${f.moneda}", suma) { suma = it }; if (!inLei) campBani("Suma în lei", lei) { lei = it }.atribute["class"] = "camp lat2c"
                segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it }; bt("Trece încasarea", "check", "p") { incaseaza(f, inLei) } }
            if (mod == Mod.numerar && inLei) comutator("Fă și chitanța", chitanta) { chitanta = it }; if (!inLei) nota("În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.") }
    }
    private fun incaseaza(f: DocumentFactura, inLei: Boolean) { if (!S.acces) du("abonament") else S.incearca {
        DataRefuzata.verifica()
        val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită."); if (s.valoare > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${Bani(f.rest).text}.")
        val b = if (inLei) s else Bani.citeste(lei)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie și suma în lei.")
        dinExtras(f.client, b, Zi.iso(f.emisa), mod, { o -> leaga(f, o, s) }) { alta -> trece(f, s, b, inLei, alta) }
    } }
    private val pusa = Pusa()
    /** Plata ei și câte la fel avea factura atunci: dacă are mai multe, a ajuns, iar următoarea e altă plată. */ private var pusaPe: Triple<Zi, Bani, Int>? = null
    private suspend fun peFactura(z: Zi, s: Bani, m: Mod, document: String) { text("POST", "/facturi/$id/incasare", buildJsonObject { put("data", z.iso); put("suma", s.valoare); put("tip", if (m == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", document) }.toString()) }
    /** Lista de plăți de pe ecran poate fi veche: alt telefon a trecut între timp aceeași plată. */
    private suspend fun proaspata(f: DocumentFactura): DetaliiFactura { val j = text("GET", "/facturi/$id"); val (n, d) = DetaliiFactura.dinJson(j); if (n.rest != f.rest || n.stare == "stornata") { pune(j); throw EroareCuMesaj("Factura s-a schimbat între timp. Uită-te la plățile ei și încearcă din nou.") }; return d }
    /**
     * Întâi în registru, apoi pe factură. Dacă serverul refuză plata, încasarea iese din registru; dacă doar nu răspunde, se vede pe factură ce a ajuns.
     * Invers, o lună închisă sau internetul picat ar lăsa factura plătită, iar venitul nicăieri.
     */
    private fun trece(f: DocumentFactura, s: Bani, b: Bani, inLei: Boolean, alta: Int?) { val z = data; val m = mod; val c = m == Mod.numerar && inLei && chitanta; val r0 = S.evidenta!!.registru
        val inchisePana = generateSequence(z.an * 12 + z.luna - 1) { it + 1 }.takeWhile { r0.esteInchisa(it / 12, it % 12 + 1) }.lastOrNull()
        cuLuna(z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o") { inainte ->
            val d = proaspata(f); val n = d.laFel(z, s); val doc = d.documentLiber(f.document, z, s); val r = S.evidenta!!.registru
            // O încasare la fel, care nu a mai ajuns pe factură data trecută, e chiar aceasta: nu se pune încă una, iar la un refuz rămâne.
            val deja = !pusa.eIn(r) && r.incasariLaFel(f.document, z, b) > n
            if (!deja) pusaPe = Triple(z, s, n)
            if (!deja) S.schimba { inainte(it).let { x -> pusa.pune(x) { y -> y.incasareDinFactura(z, f.document, f.client, b, m, alta) } ?: x.modificaIncasare(pusa.id, z, f.document, f.client, b, m, true) } }
            suspend fun scoate() { if (deja) return; S.sterge(pusa.id); pusa.gata(); if (inchisePana != null) S.schimba { it.inchideLuna(inchisePana / 12, inchisePana % 12 + 1) } }
            try { if (c) text("POST", "/facturi/$id/chitanta", buildJsonObject { put("suma", s.valoare); put("emisa", z.iso); put("cheie", cheie) }.toString()) else peFactura(z, s, m, doc) }
            catch (e: Throwable) { if (e is Refuz && !e.nesigur) { if (e.cod != 401) scoate(); throw e }; if (!e.nesigur) throw e
                delay(900)
                val x = try { DetaliiFactura.dinJson(text("GET", "/facturi/$id")).second } catch (_: EroareCuMesaj) { null } catch (_: Refuz) { null }
                if (x == null) throw EroareCuMesaj("Încasarea e în registru, dar internetul a căzut înainte să aflu dacă s-a trecut și pe factură. Deschide factura din nou când ai internet.")
                if (x.laFel(z, s) <= n) { scoate(); throw e } }
            pusa.gata(); dupaPlata(if (c) "Chitanța e gata, iar încasarea e în registru" else "Încasarea e în registru")
        } }
    /** Banii au venit deja prin extras: încasarea de acolo ia numărul facturii, iar plata se trece pe factură. */
    private fun leaga(f: DocumentFactura, o: Operatiune, s: Bani) = cuLuna(o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o") { inainte ->
        val d = proaspata(f); S.schimba { inainte(it).puneFactura(o.id, f.document, o.explicatie) }
        try { peFactura(o.data, s, o.mod, d.documentLiber(f.document, o.data, s)) } catch (e: Throwable) { if (e is Refuz && e.cod == 401 || e is CancellationException) throw e; throw EroareCuMesaj("Încasarea din registru are acum numărul facturii, dar plata nu s-a trecut pe factură. ${e.mesaj}") }
        dupaPlata("Încasarea din ${o.data.text} are acum factura ${f.document}")
    }
    /** Totul e deja salvat: dacă reîncărcarea nu merge, nu se cere nimic din nou. */
    private suspend fun dupaPlata(mesaj: String) { inchideFoaia(); S.spune(mesaj); try { ia(); S.reiaProprii() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { } }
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
    override fun ziNoua(veche: Zi, noua: Zi) { if (!schimbat && emisa == veche) { scadenta = noua.plus(scadenta.numar - emisa.numar); emisa = noua } }
    private suspend fun ia() {
        if (S.facturare == null) S.iaFacturare(); val f = S.facturare!!; if (!f.gata) { gataEcran("facturare"); return }
        clienti = Json.parseToJsonElement(text("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }; produse = ProdusFacturare.lista(text("GET", "/facturare/produse"))
        S.iaFacturare(); emisa = S.facturare!!.ziua(S.azi); scadenta = emisa.plus(f.scadentaZile); mentiuni = f.mentiuni; model = f.model; linii[0].um = f.um; serie = f.seriiDe(tip).firstOrNull()?.serie
        if (dinProforma != null) { val (p, d) = DetaliiFactura.dinJson(text("GET", "/facturi/$dinProforma")); alege(d.continut.client); moneda = p.moneda; mentiuni = d.continut.mentiuni; linii = d.continut.linii.map { LinieScrisa(it.nume, it.um, Cantitate.text(it.cant), Bani(it.pret).text, it.produs) }.toMutableList() }
        S.pentruClient?.let { c -> S.pentruClient = null; clienti.firstOrNull { it.id == c }?.let(::alege) }
        tipCerut?.let { tip = it; serie = f.seriiDe(it).firstOrNull()?.serie }; culoare = f.culoare
        bancaCeruta?.let { o -> dinBanca = o; val c = clienti.firstOrNull { it.nume.simplificat == o.explicatie.simplificat }; if (c != null) alege(c) else { cautat = o.explicatie; client = ParteFactura(nume = o.explicatie) }; linii[0].pret = o.suma.text; scadenta = emisa }
        gata = true
    }
    private var culoare: String? = null; private var dinBanca: Operatiune? = null
    /** Se iau când se deschide ecranul, ca să nu rămână pentru altă factură dacă încărcarea pică. */
    private val tipCerut = S.tipNou.also { S.tipNou = null }; private val bancaCeruta = S.pentruIncasare.also { S.pentruIncasare = null }
    private fun alege(y: ParteFactura) { val x = y.cuJudetBun(); client = x; ales = true; completeaza = x.lipsaAdresei != null; cereEmail = x.email.isBlank() }
    /** Hotărât când se alege clientul: câmpul rămâne la vedere cât se scrie în el. */
    private var cereEmail = false
    private fun document(peste: Boolean = false) = DocumentNou(tip, client, linii.map { it.linie }, emisa, scadenta, serie, moneda, curs, mentiuni, model, dinProforma, peste, cheie, culoare)

    // ---- pe calculator
    override val sub get() = "Scrii în stânga, vezi pe loc în dreapta."
    override fun Fel.actiuniPc() { val f = S.facturare; if (dinProforma == null && f != null) segmente(tip, listOf("factura" to "Factură", "proforma" to "Proformă"), "Ce faci") { tip = it; serie = f.seriiDe(it).firstOrNull()?.serie }; bt("Renunță", href = "facturi") }
    private var loc: Element? = null; private var desenata: String? = null; private var lucrare: Job? = null; private var prima = true; private var previzEroare: String? = null
    /** Foaia din dreapta e chiar PDF-ul pe care îl primește clientul. Se cere după o pauză scurtă în scris. */
    private fun previzualizeaza() {
        val n = document().copy(linii = linii.map { it.linie.copy(nume = it.nume.ifBlank { "Produs sau serviciu" }, cant = Cantitate.citeste(it.cant) ?: 1000) }).json(true); if (n == desenata || loc == null) return
        val acum = prima; prima = false; desenata = n; lucrare?.cancel()
        lucrare = S.lucru.launch { if (!acum) delay(700); var pic: String? = null
            // O cerere refuzată nu se repetă singură: urmează la prima schimbare din formular.
            try { val b = blob("POST", "/facturi/pdf", n); if (isActive) loc?.let { window.asDynamic().tincontArata(it, b, emptyArray<String>()) } } catch (e: Throwable) { if (!isActive) return@launch; if ((e as? Refuz)?.date?.get("cereCurs") != null) cereCurs = true; pic = e.mesaj }
            if (isActive && (pic != previzEroare || pic != null)) { previzEroare = pic; deseneaza() } }
    }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; if (!gata || f == null) return
        val total = linii.map { it.linie }.totalFactura(); val cur = if (moneda == "RON") "lei" else moneda
        doua2("factura2", {
            notaBanca(total)
            clientPc(f)
            cart("Ce facturezi", "linii") {
                tabel("Rândurile facturii", listOf(Col("Produs sau serviciu", 37), Col("Cant.", 12), Col("UM", 12), Col("Preț, $cur", 17), Col("Valoare", 16, true), Col("", 6))) { for ((i, l) in linii.withIndex()) rd("l$i") {
                    fun Fel.camp2(nume: String, v: String, clasa: String?, numere: Boolean, s: (String) -> Unit) = e("input", clasa, "type" to "text", "aria-label" to nume, "autocomplete" to "off", "inputmode" to if (numere) "decimal" else null, "list" to if (nume == "Produs sau serviciu") "produsele" else null) { nod.valoare = v; la("input") { s((it.target as HTMLInputElement).value) }; if (numere) la("focus") { (it.target as HTMLInputElement).select() } }
                    cel { camp2("Produs sau serviciu", l.nume, null, false) { v -> l.nume = v; val vechi = produse.firstOrNull { it.id != null && it.id == l.produs }; val p = produse.firstOrNull { it.nume == v }; val pusSingur = vechi != null && l.pret == pretScris(vechi.pret)
                        // Prețul scris de om nu se atinge.
                        if (p != null && (l.pret.isBlank() || pusSingur)) { l.um = p.um; l.pret = pretScris(p.pret) } else if (p == null && pusSingur) l.pret = ""; l.produs = p?.id }; produse.firstOrNull { it.id != null && it.id == l.produs && it.stoc && f.stoc }?.let { t("small", null, "În stoc ${Cantitate.text(it.cantitate)} ${it.um}") } }
                    cel { camp2("Bucăți sau ore", l.cant, "d", true) { l.cant = it } }; cel { camp2("Unitatea", l.um, null, false) { l.um = it } }; cel { camp2("Preț, $cur", l.pret, "d", true) { l.pret = it } }
                    cd(l.linie.suma.text, "g"); cel { if (linii.size > 1) ib("delete", "Șterge rândul") { linii.removeAt(i) } }
                } }
                e("datalist", null, "id" to "produsele") { for (p in produse) e("option", null, "value" to p.nume) { +"${Bani(p.pret).text} lei" } }
                div("subtabel") { bt("Adaugă un rând", "add", "g") { linii += LinieScrisa(um = f.um) } }
            }
            cart("Detalii") { div("campuri") {
                val s = f.seriiDe(tip); if (s.isEmpty()) bt("Adaugă o serie", "add", "s", "facturare") else alegere("Seria și numărul", serie, s.map { it.serie to it.text }) { serie = it }
                campData("Emisă pe", emisa, f.ziua(S.azi)) { emisa = it; if (scadenta < it) scadenta = it }; campData("De plătit până la", scadenta) { scadenta = it }
                alegere("Moneda", moneda, listOf("RON" to "Lei", "EUR" to "Euro", "USD" to "Dolari")) { moneda = it }; if (moneda != "RON" && cereCurs) campText("Cursul BNR", curs, "text", "inputmode" to "decimal", "placeholder" to "5,0000") { curs = it }
                campText("Mențiuni", mentiuni, "text", "placeholder" to "Apar jos, pe factură") { mentiuni = it }.atribute["class"] = "camp lat2c"
            } }
            div("baratotal") { div { t("b", null, "Total, fără TVA"); if (moneda == "RON") sumaMare(total, "m34") else t("b", "sumamare m34", "${total.text} $moneda") }; bt(if (tip == "proforma") "Emite proforma" else "Emite factura", "send", "o") { cereEmitere(f, total) } }
        }, {
            e("section", "masa") {
                div("unelte") { t("b", null, "Așa o vede clientul"); alegere("Modelul", model, f.modele.map { it.cheie to it.nume }) { model = it }.atribute["class"] = "camp ascunsa"
                    culorile(f.culori, culoare) { culoare = it } }
                previzEroare?.let { div("atent") { simbol("warning"); t("span", null, "Foaia de mai jos nu e la zi. $it") } }
                div("hartie", cheie = "previz") { nod.strain = true; nod.aparut = { el -> loc = el; desenata = null; prima = true; previzualizeaza() } }
            }
        })
        previzualizeaza()
    }
    private fun Fel.notaBanca(total: Bani) { dinBanca?.let { nota("Pentru încasarea de ${it.suma.text} lei din ${it.data.text}. " + if (tip != "factura" || moneda != "RON" || total < it.suma) "Nu se leagă de documentul acesta: trebuie o factură în lei, cel puțin cât încasarea." else if (total == it.suma) "După emitere, factura rămâne plătită și încasarea îi ia numărul." else "După emitere, factura rămâne încasată parțial și încasarea îi ia numărul.") } }
    private fun Fel.clientPc(f: Facturare) = cart("Client", dreapta = { if (ales) { client.id?.let { et("Client vechi", "b") }; bt("Alt client", "swap_horiz", "g") { client = ParteFactura(); ales = false; cautat = "" } } }) {
        client.atentie?.let { div("atent") { simbol("warning"); t("span", null, it) } }
        if (!ales) {
            div("campuri") { div("cu-buton lat2c") {
                campText("Nume sau CUI", cautat) { cautat = it; val c = it.trim(); client = if (c.uppercase().removePrefix("RO").trim().let { x -> x.isNotEmpty() && x.all { y -> y in '0'..'9' } }) client.copy(cui = c, nume = "") else client.copy(nume = it, cui = "") }
                if (client.cui.isNotEmpty()) bt("Ia datele de la ANAF", "download", "s", activ = cifValid(client.cui)) { S.fa { alege(ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to client.cui.uppercase().removePrefix("RO").trim()).toString()))) } }
            } }
            val c = cautat.trim().simplificat; val g = if (c.length >= 2 || clienti.size <= 5) clienti.filter { c in it.nume.simplificat || c in it.cui.simplificat }.take(5) else emptyList()
            if (g.isNotEmpty()) div("sugestii") { for (x in g) e("button", null, "type" to "button") { simbol("account_circle"); t("b", null, x.nume); t("small", null, x.detaliu); apasa { alege(x) } } }
            if (client.cui.isEmpty() && client.nume.trim().length >= 2 && g.none { it.nume.simplificat == c }) { nota("Persoană fizică sau firmă din afara țării. Pentru o firmă din România scrie CUI-ul."); div("campuri") { campParte(client, f, "") { client = it } } }
        } else { t("p", "numeclient", client.nume); div("campuri") { if (client.cui.isNotEmpty()) campText("CUI", client.cui, "text", "readonly" to "") { }; campParte(client, f, "") { client = it } } }
    }
    private fun cereEmitere(f: Facturare, total: Bani) {
        val n = document(); (n.lipsa ?: if (serie == null) "Adaugă întâi o serie, din Setările facturilor." else null)?.let { S.eroare = it; return }
        if (linii.any { Cantitate.citeste(it.cant) == null }) { S.eroare = "Verifică numărul de bucăți."; return }
        val nr = f.seriiDe(tip).firstOrNull { it.serie == serie }?.text.orEmpty(); var email = f.trimite && '@' in n.client.email
        S.dialog = Dialog("Emiți ${if (tip == "proforma") "proforma" else "factura"} $nr?", if (tip == "proforma") "Proforma e doar o ofertă, nu ajunge la ANAF." else "După emitere nu se mai schimbă. Dacă e greșită, o stornezi și faci alta.", "Emite", inchide = "Mai verific", da = { emite(n, email) }) {
            div("deemis") { div { t("b", null, n.client.nume.trim()); t("small", null, n.client.email.ifBlank { n.client.detaliu }) }; if (moneda == "RON") sumaMare(total, "m24") else t("b", "sumamare m24", "${total.text} $moneda") }
            if (f.trimite && '@' in n.client.email) e("label", "bifa") { e("input", null, "type" to "checkbox") { nod.bifat = email; la("change") { email = (it.target as HTMLInputElement).checked } }; t("span", null, "Trimite-i și PDF-ul pe email") }
        }
    }

    // ---- pe telefon: încape pe un ecran, iar fiecare rând își deschide foaia
    override val areJos get() = gata && S.facturare != null
    override fun Fel.jos() { val f = S.facturare ?: return; val total = linii.map { it.linie }.totalFactura(); div("baratotal") { div { t("b", null, "Total, fără TVA"); if (moneda == "RON") sumaMare(total, "m34") else t("b", "sumamare m34", "${total.text} $moneda") }; bt("Emite", "send", "o", eticheta = if (tip == "proforma") "Emite proforma" else "Emite factura") { cereEmitere(f, total) } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; if (!gata || f == null) return; val total = linii.map { it.linie }.totalFactura(); val cur = if (moneda == "RON") "lei" else moneda
        if (dinProforma == null) segmente(tip, listOf("factura" to "Factură", "proforma" to "Proformă"), "Ce faci") { tip = it; serie = f.seriiDe(it).firstOrNull()?.serie }
        notaBanca(total)
        if (!ales) clientPc(f) else cart {
            rt(client.nume, client.detaliu, stanga = { e("span", "bulina inchisa", "aria-hidden" to "true") { +client.nume.trim().take(1).uppercase() } }, dreapta = { bt("Schimbă", null, "g") { client = ParteFactura(); ales = false; cautat = "" } })
            client.atentie?.let { div("atent") { simbol("warning"); t("span", null, it) } }
            if (completeaza && tip == "factura") div("campuri") { campParte(client, f, "") { client = it } } else if (f.trimite && cereEmail) div("campuri unu") { campText("Email, ca să îi trimiți PDF-ul", client.email, "email") { client = client.copy(email = it) } }
            else if (f.trimite) rt(client.email, "Emailul la care primește PDF-ul", sageata = true) { foaie("Emailul clientului") { div("campuri unu fara") { campText("Email", client.email, "email") { client = client.copy(email = it) } }; bt("Gata", null, "p lat") { inchideFoaia() } } } }
        cart { linii.forEachIndexed { i, l -> rt(l.nume.ifBlank { "Ce facturezi?" }, if (l.nume.isBlank() && l.pret.isBlank()) "Apasă și scrie produsul, cantitatea și prețul" else "${l.cant} ${l.um} × ${l.pret.ifBlank { "0,00" }}", if (l.nume.isBlank() && l.pret.isBlank()) null else l.linie.suma.text, sageata = true, cheie = "l$i") { rand(l) } }
            bt("Adaugă un rând", "add", "g lat adaug") { val l = LinieScrisa(um = f.um); linii += l; rand(l) } }
        cart {
            val s = f.seriiDe(tip); val a = s.firstOrNull { it.serie == serie }
            if (a == null) rt("Adaugă o serie", "Fără serie nu se poate emite", href = "facturare", sageata = true) else rt(a.text, "Seria și numărul", sageata = s.size > 1, apasa = if (s.size < 2) null else ({ foaie("Seria și numărul") { for (x in f.seriiDe(tip)) alegereMare(x.text, null, x.serie == serie) { serie = x.serie; inchideFoaia() } } }))
            rt(scurta(emisa), "Emisă", dreapta = { div("dr2") { t("b", null, scurta(scadenta)); t("small", null, "De plătit până la") } }) { foaie("Datele facturii") { div("campuri doi2 fara") { campData("Emisă pe", emisa, f.ziua(S.azi)) { emisa = it; if (scadenta < it) scadenta = it }; campData("De plătit până la", scadenta) { scadenta = it } }; bt("Gata", null, "p lat") { inchideFoaia() } } }
            rt((if (moneda == "RON") "Lei" else moneda) + if (mentiuni.isBlank()) ", fără mențiuni" else ", cu mențiuni", "Moneda și mențiunile", sageata = true) { monedaFoaie() } }
        e("button", "vezi3", "type" to "button") { simbol("visibility"); t("b", null, "Vezi cum o primește clientul"); simbol("chevron_right", "s mic"); apasa { previz(f) } }
    }
    private fun monedaFoaie() = foaie("Moneda și mențiunile") { segmente(moneda, listOf("RON" to "Lei", "EUR" to "Euro", "USD" to "Dolari"), "Moneda") { moneda = it }; div("campuri unu fara") { if (moneda != "RON" && cereCurs) campText("Cursul BNR", curs, "text", "inputmode" to "decimal", "placeholder" to "5,0000") { curs = it }; campText("Mențiuni", mentiuni, "text", "placeholder" to "Apar jos, pe factură") { mentiuni = it } }; bt("Gata", null, "p lat") { inchideFoaia() } }
    /** Rândul facturii: numele, din cele folosite des sau scris, cantitatea și prețul. */
    private fun rand(l: LinieScrisa) = foaie("Ce facturezi") { val f = S.facturare!!; val cur = if (moneda == "RON") "lei" else moneda
        div("campuri unu fara") { campText("Produs sau serviciu", l.nume) { l.nume = it; l.produs = null } }
        val c = l.nume.trim().simplificat; val p = if (l.produs != null) emptyList() else produse.filter { (c.isEmpty() || c in it.nume.simplificat) && it.nume != l.nume }.take(5)
        if (p.isNotEmpty()) div("des") { t("small", null, if (c.isEmpty()) "Folosite des" else "Seamănă cu"); div { for (x in p) e("button", null, "type" to "button") { +x.nume; if (x.stoc && f.stoc) t("small", null, "${Cantitate.text(x.cantitate)} ${x.um} în stoc"); apasa { l.nume = x.nume; l.um = x.um; l.pret = pretScris(x.pret); l.produs = x.id } } } }
        div("trei4") { div("camp") { t("span", null, "Cantitate"); div("pas2") { fun muta(n: Long) { l.cant = Cantitate.text(((Cantitate.citeste(l.cant) ?: 1000) + n).coerceAtLeast(1000)) }
                e("button", null, "type" to "button", "aria-label" to "Scade cantitatea") { +"−"; apasa { muta(-1000) } }; e("input", null, "type" to "text", "inputmode" to "decimal", "aria-label" to "Bucăți sau ore", "autocomplete" to "off") { nod.valoare = l.cant; la("input") { l.cant = (it.target as HTMLInputElement).value }; la("focus") { (it.target as HTMLInputElement).select() } }; e("button", null, "type" to "button", "aria-label" to "Crește cantitatea") { +"+"; apasa { muta(1000) } } } }
            campText("Unitatea", l.um, "text", "maxlength" to "10") { l.um = it }; campBani("Preț, $cur", l.pret) { l.pret = it } }
        div("valoare4") { t("span", null, "Valoare"); if (moneda == "RON") sumaMare(l.linie.suma, "m30") else t("b", "sumamare m30", "${l.linie.suma.text} $moneda") }
        div("rand2c") { if (linii.size > 1) bt("Șterge", "delete", "r", eticheta = "Șterge rândul") { linii.remove(l); inchideFoaia() }; bt("Gata", null, "p") { if (linii.size > 1 && l.nume.isBlank() && l.pret.isBlank()) linii.remove(l); inchideFoaia() } }
    }
    private fun previz(f: Facturare) = foaie("Așa o vede clientul", clasa = "plina") {
        previzEroare?.let { div("atent") { simbol("warning"); t("span", null, "Foaia de mai jos nu e la zi. $it") } }
        div("hartie", cheie = "previz") { nod.strain = true; nod.aparut = { el -> loc = el; desenata = null; prima = true; previzualizeaza() } }
        segmente(model, f.modele.map { it.cheie to it.nume }, "Modelul") { model = it }; culorile(f.culori, culoare) { culoare = it }
        div("rand2c") { bt("Înapoi la factură", null, "s") { inchideFoaia() }; bt("Emite", "send", "p") { cereEmitere(f, linii.map { it.linie }.totalFactura()) } }
        previzualizeaza()
    }
    private fun emite(n: DocumentNou, email: Boolean = false): Unit = S.fa {
        try {
            val x = DetaliiFactura.dinJson(text("POST", "/facturi", n.json())).first; cheie = cheieNoua(); client = ParteFactura(); linii = mutableListOf(LinieScrisa()); var mesaj = "${x.document} e emisă"
            // De aici factura există. Un pas care nu merge se spune, dar omul ajunge oricum la ea, ca să nu o emită a doua oară.
            suspend fun incearca(ce: String?, f: suspend () -> Unit) = try { f(); true } catch (e: Throwable) { if (e is Refuz && e.cod == 401 || e is CancellationException) throw e; if (ce != null) S.eroare = "${x.document} e emisă, dar $ce ${e.mesaj}"; false }
            incearca(null) { S.iaFacturare() }
            // Banii erau deja în bancă: plata se trece pe factură, iar încasarea din registru îi ia numărul.
            dinBanca?.takeIf { x.tip == "factura" && x.moneda == "RON" && it.suma.valoare <= x.total }?.let { o -> dinBanca = null
                val a = incearca("plata nu s-a trecut pe ea.") { text("POST", "/facturi/${x.id}/incasare", buildJsonObject { put("data", o.data.iso); put("suma", o.suma.valoare); put("tip", if (o.mod == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", x.document) }.toString()) }
                val b = incearca("încasarea din registru nu i-a luat numărul.") { S.schimba { it.modificaIncasare(o.id, o.data, x.document, o.explicatie, o.suma, o.mod, true) } }
                if (a && b) mesaj += if (o.suma.valoare == x.total) " și plătită" else " și încasată parțial"
            }
            incearca(null) { S.reiaProprii() }
            if (email && incearca("emailul nu a plecat.") { text("POST", "/facturi/${x.id}/trimite", corp("catre" to n.client.email.trim()).toString()) }) mesaj += ". Emailul a plecat."
            S.spune(mesaj); gataEcran("doc/${x.id}")
        } catch (e: Refuz) {
            if (e.date?.get("cereCurs") != null) cereCurs = true
            val s = e.date?.get("lipsaStoc") as? JsonArray ?: throw e
            confirma("Nu ai destul în stoc", s.joinToString("\n") { it.jsonObject.let { y -> "${y.text("nume")}: ai ${Cantitate.text(y.text("ai").toLong())}, vinzi ${Cantitate.text(y.text("vrei").toLong())} ${y.text("um")}." }} + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.", "Emite oricum", false) { emite(n.copy(pesteStoc = true), email) }
        }
    }
}
private fun Fel.culorile(l: List<String>, aleasa: String?, f: (String) -> Unit) = div("culori", "role" to "radiogroup", "aria-label" to "Culoarea") { for (x in l) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${x == aleasa}", "aria-label" to "Culoarea $x", "style" to "background:$x") { apasa { f(x) } } }
fun Fel.alegereMare(titlu: String, sub: String?, ales: Boolean, simbol: String? = null, f: () -> Unit) = e("button", "alegere4", "type" to "button", "aria-pressed" to "$ales") { if (simbol != null) e("span", "patrat mic3") { simbol(simbol) }; div("text") { t("b", null, titlu); if (sub != null) t("small", null, sub) }; if (ales) simbol("check_circle"); apasa(f) }
/** Pe telefon, câmpurile cu text lung stau singure pe rând. */
private fun Nod.lung() { atribute["class"] = "camp lat2t" }
/** Datele unei părți: aceleași câmpuri la furnizor și la client. */
private fun Fel.campParte(p: ParteFactura, f: Facturare, nume: String, schimba: (ParteFactura) -> Unit) {
    if (nume == "denumire") campText("Numele de pe factură", p.denumire) { schimba(p.copy(denumire = it)) }.lung() else if (nume == "nume") campText("Nume", p.nume) { schimba(p.copy(nume = it)) }.lung()
    campText("Strada și numărul", p.adresa) { schimba(p.copy(adresa = it)) }.lung(); campText("Localitatea", p.oras, "text", "placeholder" to if (p.judet == "B") "Sector 1" else null) { schimba(p.copy(oras = it)) }
    if (p.tara == "RO") alegere("Județul", p.judet, listOf("" to "Alege") + f.judete.toList().sortedBy { it.second }) { schimba(p.copy(judet = it)) }
    if (nume != "denumire") alegere("Țara", p.tara, Facturare.TARI) { schimba(p.copy(tara = it, judet = "")) }; campText("Email", p.email, "email") { schimba(p.copy(email = it)) }.lung(); campText("Telefon", p.telefon, "tel") { schimba(p.copy(telefon = it)) }
}

internal suspend fun salveazaFacturare(f: Facturare) { text("PUT", "/facturare", f.json()); S.iaFacturare() }
/** Datele de pe factură, cum arată, seriile și gestiunea. */
class FacturareEcran(private val model: Boolean = false) : Ecran() {
    override val titlu get() = if (S.facturare?.gata == false) "Pornește facturarea" else if (model) "Cum arată factura" else if (pc) "Setările facturilor" else "Datele tale și seriile"
    override val inapoi get() = if (S.facturare?.gata == false) "facturi" else "meniufacturi"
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
    private fun salveaza() { val x = f ?: return; x.lipsa?.let { S.eroare = it; deseneaza(); return }
        val prima = S.facturare?.seriiDe("factura").isNullOrEmpty(); val n = nr.toIntOrNull(); if (prima && (serie.isBlank() || n == null || n < 1)) { S.eroare = "Scrie seria și de la ce număr pornești."; deseneaza(); return }
        S.fa { text("PUT", "/facturare", x.json()); if (prima) { val b = serie.trim().uppercase(); puneSerie("factura", b, n!!); if (x.serii.none { it.tip == "proforma" }) puneSerie("proforma", "${b.take(9)}P", 1); if (x.serii.none { it.tip == "chitanta" }) puneSerie("chitanta", "${b.take(9)}C", 1) }
            S.iaFacturare(); S.reiaProprii(); f = S.facturare; initial = f; S.spune("Salvat"); gataEcran(if (pc || prima) "facturi" else "meniufacturi") } }
    private suspend fun puneSerie(tip: String, s: String, n: Int, implicita: Boolean = false, inchisa: Boolean = false) = text("PUT", "/facturare/serie", buildJsonObject { put("tip", tip); put("serie", s); put("urmator", n); put("implicita", implicita); put("inchisa", inchisa) }.toString())
    private suspend fun dupaSerii() { S.iaFacturare(); f = f!!.copy(serii = S.facturare!!.serii); initial = initial!!.copy(serii = S.facturare!!.serii) }

    // ---- pe calculator
    override val sub get() = "Le pui o dată și se folosesc la fiecare factură."
    override val inapoiPc: String? get() = null
    override fun Fel.actiuniPc() { val x = f ?: return; if (x.gata && S.firmaOblio != null) bt("Adu clienții și produsele din Oblio", "download") { S.fa { aduClientii() } }; bt(if (x.gata) "Salvează" else "Gata, pot factura", "check", "p") { salveaza() } }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val x = f ?: return
        div("doua3") {
            div("col") {
                dateleTale(x)
                seriile(x)
            }
            div("col") {
                cart("Cum arată factura", dreapta = { bt("Vezi mare", "visibility", "g") { exemplu(x) } }) {
                    div("modele", "role" to "radiogroup", "aria-label" to "Modelul facturii") { for (m in x.modele) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${m.cheie == x.model}") { e("img", null, "src" to "modele/${m.cheie}.png", "alt" to "", "loading" to "lazy"); t("span", null, m.nume); apasa { f = x.copy(model = m.cheie) } } }
                    div("rand2b") { div("culori", "role" to "radiogroup", "aria-label" to "Culoarea") { for (c in x.culori) e("button", null, "type" to "button", "role" to "radio", "aria-checked" to "${c == x.culoare}", "aria-label" to "Culoarea $c", "style" to "background:$c") { apasa { f = x.copy(culoare = c) } } }
                        if (x.gata) { sigla?.let { e("img", "sigla", "src" to it, "alt" to "Sigla de pe factură") }; e("label", "bt s fisier2") { simbol("photo_camera"); t("span", null, if (sigla == null) "Pune sigla ta" else "Schimbă sigla"); e("input", null, "type" to "file", "accept" to "image/*") { la("change") { ev -> val i = ev.target as HTMLInputElement; i.files?.item(0)?.let(::puneSigla); i.value = "" } } }; if (sigla != null) ib("delete", "Scoate sigla") { scoateSigla() } } }
                }
                laFiecare(x)
                if (x.gata && x.anaf.disponibil) spvPc(x)
            }
        }
    }
    private fun Fel.dateleTale(x: Facturare) { val e = x.emitent
                cart("Datele tale") { div("campuri doi2") {
                    div("cu-buton") { campText("CUI", e.cui, "text", "inputmode" to "numeric") { f = x.copy(emitent = e.copy(cui = it.trim())) }; ib("download", "Ia datele de la ANAF", activ = cifValid(e.cui) && !S.lucreaza) { iaDeLaAnaf() } }
                    campText("Registrul Comerțului", e.regCom) { f = x.copy(emitent = e.copy(regCom = it)) }.lung(); campParte(e, x, "denumire") { f = x.copy(emitent = it) }
                    campText("IBAN", e.iban) { f = x.copy(emitent = e.copy(iban = it)) }.lung(); campText("Banca", e.banca) { f = x.copy(emitent = e.copy(banca = it)) }
                } }
    }
    private fun Fel.seriile(x: Facturare) =
                cart("Serii și numere") {
                    if (x.seriiDe("factura").isEmpty()) { div("campuri doi2") { campText("Seria", serie, "text", "maxlength" to "10") { serie = it }; campText("Pornește de la numărul", nr, "text", "inputmode" to "numeric") { nr = it } }; nota("Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") }
                    else {
                        if (!pc) { for ((tip, n) in FELURI) for (y in x.seriiDe(tip)) rt(y.serie, n + if (y.implicita) ", se alege singură" else "", dreapta = { et("Urmează ${y.text}", "b") }, sageata = true) { cereSerie(tip, y) } } else tabel("Serii", listOf(Col("Seria", 20), Col("Pentru", 24), Col("Urmează", 26), Col("", 30))) { for ((tip, n) in FELURI) for (s in x.seriiDe(tip)) rd(s.serie, apasa = { cereSerie(tip, s) }) { nume(s.serie) { cereSerie(tip, s) }; c(n); c(s.text, "nw"); cel { if (s.implicita) et("Se alege singură", "b") } } }
                        if (serieNoua != null) div("campuri") { alegere("Pentru", tipNou, FELURI) { tipNou = it }; campText("Seria", serieNoua!!, "text", "maxlength" to "10") { serieNoua = it }; campText("Pornește de la numărul", numarNou, "text", "inputmode" to "numeric") { numarNou = it }; bt("Adaugă seria", "check", activ = serieNoua!!.isNotBlank() && numarNou.toIntOrNull() != null) { S.fa { puneSerie(tipNou, serieNoua!!, numarNou.toInt()); serieNoua = null; numarNou = "1"; dupaSerii() } } }
                        else div("subtabel") { bt("Adaugă o serie", "add", "g") { serieNoua = ""; numarNou = "1" } }
                    }
                }
    private fun Fel.laFiecare(x: Facturare) =
                cart("La fiecare factură") { pas("Termen de plată: ${zile(x.scadentaZile)}", x.scadentaZile, 0..365, 5) { f = x.copy(scadentaZile = it) }; comutator("Țin și stocul. Scade singur la fiecare factură.", x.stoc) { f = x.copy(stoc = it) }; if (x.anaf.legat) comutator("Trimite singură fiecare factură în SPV", x.trimiteSPV) { f = x.copy(trimiteSPV = it) }; div("campuri") { campText("Mențiuni", x.mentiuni) { f = x.copy(mentiuni = it) }.atribute["class"] = "camp lat2c" }; if (!x.gata) nota("Sigla o pui după ce salvezi.") }
    private fun Fel.spvPc(x: Facturare) { val alt = x.anaf.legat && x.anaf.cui != S.facturare?.emitent?.cui
        cart("SPV, e-Factura", dreapta = { if (x.anaf.legat) et(if (alt) "Alt CUI" else "Conectat", if (alt) "a" else "v") else et(if (x.anaf.expirat) "A expirat" else "Neconectat", "a") }) {
            t("p", null, if (alt) "Pe facturi ai alt CUI, deci nu pleacă în SPV. Conectează din nou." else if (x.anaf.legat) "Legătura e pentru CUI ${x.anaf.cui}" + (x.anaf.pana?.let { ", până pe ${ziua(it)}. Se prelungește singură." } ?: ".") else "Cu semnătura electronică, o singură dată, ${if (pc) "de pe acest calculator" else "de pe calculator"}. După aceea facturile pleacă și vin singure.")
            div("butoane2") {
                if (!x.anaf.legat || alt) bt("Conectează SPV", "verified_user", if (pc) "p" else "s", "conectare")
                if (x.anaf.direct && S.cont?.admin == true) bt("Trimite o factură de probă cu semnătura", "send") { trimiteDirect({ text("POST", "/spv/proba-directa") }) }
                if (x.anaf.legat && S.cont?.admin == true) bt("Trimite o factură de probă", "send") { S.fa { S.dialog = Dialog("Proba cu ANAF", Json.parseToJsonElement(text("POST", "/spv/proba")).jsonObject.text("mesaj"), inchide = "Am înțeles") } }
                if (x.anaf.legat) bt("Deconectează SPV", "link_off", "r") { deconecteaza() }
            }
        } }
    private fun deconecteaza() = confirma("Deconectezi SPV?", "Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.", "Deconectează") { S.fa { text("DELETE", "/spv"); S.iaFacturare(); f = f!!.copy(anaf = S.facturare!!.anaf); initial = initial!!.copy(anaf = S.facturare!!.anaf) } }
    private fun iaDeLaAnaf() = S.fa { val a = ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to f!!.emitent.cui).toString())); f = f!!.copy(emitent = f!!.emitent.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet)) }
    private fun puneSigla(s: File) = S.fa { Server.brut("PUT", "/facturare/sigla", siglaJpeg(s), "application/octet-stream"); S.iaFacturare(); f = f!!.copy(sigla = S.facturare!!.sigla); initial = initial!!.copy(sigla = S.facturare!!.sigla); iaSigla() }
    private fun scoateSigla() = S.fa { text("DELETE", "/facturare/sigla"); sigla = null; f = f!!.copy(sigla = null); initial = initial!!.copy(sigla = null) }
    private fun exemplu(x: Facturare) = deschidePdf { pdfExemplu(x) }
    private suspend fun pdfExemplu(x: Facturare) = blob("POST", "/facturi/pdf", buildJsonObject { putJsonArray("linii") { for ((n, c, p) in listOf(Triple("Un serviciu de-al tău", 1000, 120000), Triple("Un produs", 2000, 4500))) addJsonObject { put("nume", n); put("cant", c); put("pret", p) } }; putJsonObject("emitent") { for ((k, v) in Json.parseToJsonElement(x.emitent.json()).jsonObject) put(k, v) }; putJsonObject("stil") { put("model", x.model); put("culoare", x.culoare) } }.toString())
    private fun cereSerie(tip: String, s: SerieFacturare) { S.dialog = Dialog(s.serie, if (s.implicita) "Seria aceasta se alege singură la documentele noi. O poți scoate; documentele emise rămân." else "O faci seria care se alege singură?", if (s.implicita) "Scoate seria" else "Alege-o", s.implicita) { S.fa { puneSerie(tip, s.serie, s.urmator, !s.implicita, s.implicita); dupaSerii() } } }

    // ---- pe telefon
    override val areJos get() = f != null
    override fun Fel.jos() { bt(if (f?.gata == true) "Salvează" else "Gata, pot factura", "check", "p lat") { salveaza() } }
    private var exempluPdf: Pair<String, Blob>? = null; private var exempluCerut: String? = null; private var exempluPicat = false
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val x = f ?: return
        if (!model || !x.gata) { dateleTale(x); seriile(x); laFiecare(x); if (x.gata && x.anaf.disponibil && (x.anaf.legat || S.cont?.admin == true)) spvPc(x); if (x.gata && S.firmaOblio != null) bt("Adu clienții și produsele din Oblio", "download") { S.fa { aduClientii() } }; return }
        // Foaia e un PDF adevărat, făcut de server cu modelul și culoarea alese.
        val k = "${x.model}${x.culoare}${x.sigla}"; if (exempluCerut != k) { exempluCerut = k; exempluPicat = false; S.lucru.launch { try { val b = pdfExemplu(x); if (exempluCerut == k) exempluPdf = k to b } catch (e: Throwable) { if (exempluCerut == k) exempluPicat = true; S.eroare = e.mesaj }; deseneaza() } }
        val p = exempluPdf; if (exempluPicat) div("picat") { t("p", null, "Factura nu s-a desenat."); bt("Încearcă din nou", "refresh") { exempluCerut = null } } else if (p == null) div("asteapta") { div("roata"); t("span", null, "Se desenează factura…") } else foaie(p.second, "ex${p.first}")
        segmente(x.model, x.modele.map { it.cheie to it.nume }, "Modelul facturii") { f = x.copy(model = it) }; culorile(x.culori, x.culoare) { f = x.copy(culoare = it) }
        cart { rt("Sigla ta", if (sigla == null) "Se pune sus, pe factură" else "E pusă pe factură", stanga = { val g = sigla; if (g == null) e("span", "patrat mic3") { simbol("photo_camera") } else e("img", "sigla", "src" to g, "alt" to "Sigla de pe factură") }, dreapta = { if (sigla != null) ib("delete", "Scoate sigla") { scoateSigla() }; bFisier(if (sigla == null) "Alege" else "Schimbă", "upload_file", "g doar-text", "image/*", f = ::puneSigla) }) }
    }
    private suspend fun aduClientii() { val (c, p) = aduDinOblio(); S.spune(MutareOblio.spune(c, p)) }
}
private val FELURI = listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe")
private fun tine(cheie: String) = try { window.sessionStorage.getItem(cheie) } catch (_: Throwable) { null }
/** Trimite omul la conectare. Ora pornirii și varianta se țin minte în fila aceasta. */
private suspend fun conecteazaSpv(varianta: Int = 0) {
    val r = Json.parseToJsonElement(if (varianta == 0) text("POST", "/spv/leaga") else text("POST", "/spv/leaga", """{"varianta":$varianta}""")).jsonObject
    try { window.sessionStorage.setItem("spv", kotlin.js.Date.now().toString()); window.sessionStorage.setItem("spvVarianta", varianta.toString()); if (varianta > 0) window.sessionStorage.setItem("spvStare", r.text("stare")) else window.sessionStorage.removeItem("spvStare") } catch (_: Throwable) {}
    window.location.href = r.text("adresa")
}
/** Semnătura electronică stă pe calculator: de pe telefon sau tabletă conectarea la SPV nu are cum să reușească. */
private val peTelefon: Boolean get() { val n = window.navigator.asDynamic(); return Regex("Android|iPhone|iPad|iPod|Mobile").containsMatchIn(n.userAgent as String) || (n.platform == "MacIntel" && (n.maxTouchPoints as? Int ?: 0) > 1) }
private const val ADRESA_SPV = "https://tincont.electrofield.ro/app/#/conectare"
/** Pe calculator, conectarea are ecranul ei, cu pașii în ordine. */
class ConectareEcran : Ecran() {
    override val titlu = "Conectează SPV"; override val inapoi get() = if (pc) "facturare" else "meniufacturi"; private var pornit = false
    override val sub get() = "Durează un minut, de pe calculatorul unde ai semnătura."
    override fun Fel.continut() {
        val a = S.facturare?.anaf; if (!peTelefon || a?.legat == true) { continutPc(); return }
        if (!pornit) { pornit = true; if (S.facturare == null) S.laDeschidere { S.iaFacturare() } }
        e("section", "bloc") { simbol("verified_user"); t("h2", null, "O faci o dată, de pe calculator"); t("p", null, "Semnătura electronică e acolo. După aceea, facturile pleacă și vin singure, și pe telefon.") }
        cart { pasi2(listOf(Triple("Deschide ȚinCont pe calculator", "tincont.electrofield.ro, cu același cont", false), Triple("Mergi la Facturi, Setările facturilor", "Apeși Conectează SPV", false), Triple("Alegi semnătura și scrii codul", "Durează un minut", false))) }
        bt("Trimite-mi linkul pe email", "send", "p", "mailto:${encodeURIComponent(S.cont!!.email)}?subject=${encodeURIComponent("ȚinCont, conectarea la SPV")}&body=${encodeURIComponent("Deschide pe calculator: $ADRESA_SPV")}")
        bt("Copiază adresa", "content_copy") { copiaza("Adresa", ADRESA_SPV) }
        nota("Certificatul nu ajunge la noi. ANAF ne dă doar permisiunea, pe care o poți retrage oricând.")
    }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; if (S.facturare == null) S.laDeschidere { S.iaFacturare() } }
        val f = S.facturare ?: return
        doua2("", {
            cart("Patru pași, o singură dată") { pasi2(listOf(Triple("Pornește programul semnăturii", "Simplifi Sign, certSIGN sau ce ai. Ține telefonul cu codul aproape.", false), Triple("Deschide o fereastră incognito", "Ctrl + Shift + N, apoi intră în ȚinCont. În fereastra obișnuită, browserul refuză des semnătura.", false), Triple("Alege certificatul și scrie codul", "ANAF așteaptă puțin, deci pregătește codul înainte.", false), Triple("Gata", "Te întorci singur aici și vezi confirmarea.", false))) }
        }, {
            e("section", "bloc") { simbol("verified_user"); t("h2", null, "Facturile pleacă și vin singure"); t("p", null, "Cele emise ajung în SPV în câteva minute. Cele de la furnizori apar la Primite, cu tot cu PDF."); if (peTelefon) t("p", null, if (f.anaf.legat) "E conectat pentru CUI ${f.anaf.cui}." else "Se face de pe calculator, acolo unde ai semnătura.") else bt("Conectează SPV", "verified_user", "o") { S.fa { conecteazaSpv() } } }
            cart { perechi(listOf("CUI" to f.emitent.cui, "Acum" to if (f.anaf.legat) "Conectat" else if (f.anaf.expirat) "Legătura a expirat" else "Neconectat", "Se prelungește" to "Singură")) }
            nota("Certificatul nu ajunge la noi. ANAF ne dă doar permisiunea, pe care o poți retrage oricând.")
        })
    }
}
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
            butonMare("Încearcă din nou") { du(if (pc) "facturare" else "conectare") }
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

class ProduseEcran(private var ales: String? = null) : Ecran() {
    override val titlu = "Produse și stoc"
    override val inapoi = "meniufacturi"

    // ---- pe calculator: lista în stânga, fișa în dreapta
    override val sub get() = "Ce facturezi se ține minte singur."
    override val inapoiPc: String? get() = null
    override fun primeste(r: String): Boolean { if (r != "produse" && !r.startsWith("produs/")) return false; ales = r.substringAfter("produs/", "").ifEmpty { null }; fisa = null; return true }
    private var fisa: ProdusEcran? = null
    override val schimbat get() = fisa?.schimbat == true
    override fun Fel.actiuniPc() { bt("Produs nou", "add", "p", "produs/nou") }
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); l = ProdusFacturare.lista(text("GET", "/facturare/produse")) }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val p = l ?: return; val stoc = S.facturare?.stoc == true
        if (p.isEmpty() && ales != "nou") { cart { gol("shopping_cart", "Niciun produs încă", "Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") }; return }
        val c = cauta.trim().simplificat; val v = p.filter { c in it.nume.simplificat || c in it.cod.simplificat }; val a = fisa?.takeIf { it.schimbat }?.id ?: if (ales == "nou") "nou" else (p.firstOrNull { it.id == ales } ?: v.firstOrNull())?.id
        if (a != null && fisa?.id != a) fisa = ProdusEcran(a) { ia(); ales = it; fisa = null; if (window.location.hash != "#/produse" && it == null) du("produse") }
        doua2("lat-mic", {
            cart { div("unelte") { cauta2("Nume sau cod", cauta) { cauta = it } }
                if (v.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume.") else tabel("Produse și servicii", listOf(Col("Produs sau serviciu", 40), Col("UM", 10), Col("Preț, lei", 16, true)) + if (stoc) listOf(Col("Stoc", 14, true), Col("Stare", 20)) else emptyList()) { for (x in v) rd(x.id, if (x.id == a) "ales" else null, { du("produs/${x.id}") }) { nume(x.nume, x.cod.ifEmpty { null }) { du("produs/${x.id}") }; c(x.um); cd(Bani(x.pret).text, "g"); if (stoc) { cd(if (x.stoc) Cantitate.text(x.cantitate) else ""); cel { if (!x.stoc) et("Fără stoc") else if (x.cantitate <= 0) et("Terminat", "o") else if (x.cantitate <= 3000) et("Se termină", "a") else et("În stoc", "v") } } } } }
        }, { fisa?.takeIf { a != null }?.let { with(it) { fisa2() } } })
    }

    private var pornit = false; private var l: List<ProdusFacturare>? = null; private var cauta = ""
    override fun Fel.actiuni() { ib("add", "Produs nou", "produs/nou") }
    override fun Fel.continut() {
        fisa?.takeIf { it.schimbat }?.let { with(it) { fisa2() }; return }
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val p = l ?: return; val stoc = S.facturare?.stoc == true; if (p.isEmpty()) { cart { gol("shopping_cart", "Niciun produs încă", "Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") }; return }
        cauta2("Nume sau cod", cauta) { cauta = it }; val c = cauta.trim().simplificat; val v = p.filter { c in it.nume.simplificat || c in it.cod.simplificat }
        cart { if (v.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume."); for (x in v) rt(x.nume, if (x.stoc && stoc) "${Cantitate.text(x.cantitate)} ${x.um} în stoc" else x.um, Bani(x.pret).text, "produs/${x.id}", cheie = x.id, jos = if (x.stoc && stoc && x.cantitate <= 3000) ({ et(if (x.cantitate <= 0) "Terminat" else "Se termină", "o") }) else null) }
    }
}
class ProdusEcran(val id: String, private val gataPc: (suspend (String?) -> Unit)? = null) : Ecran() {
    override val titlu get() = if (id == "nou") "Produs nou" else p.nume.ifEmpty { "Produs" }
    override val inapoi = "produse"
    override val cuRenunta get() = true
    private var pornit = false; private var p = ProdusFacturare(); private var initial = p; private var pret = ""; private var miscari = emptyList<MiscareStoc>(); private var intra = true; private var cant = ""; private var cost = ""; private var zi = S.azi; private var cheie = cheieNoua()
    override val schimbat get() = p != initial || pret != pretScris(initial.pret)
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); if (id == "nou") { p = p.copy(um = S.facturare!!.um); initial = p; return }; p = ProdusFacturare.lista(text("GET", "/facturare/produse")).firstOrNull { it.id == id } ?: throw EroareCuMesaj("Produsul nu mai există."); initial = p; pret = pretScris(p.pret); if (S.facturare!!.stoc) miscari = MiscareStoc.lista(text("GET", "/facturare/miscari/$id")) }
    fun Fel.fisa2() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        cart(if (id == "nou") "Produs nou" else initial.nume, "fisa", { if (id != "nou" && S.facturare?.stoc == true && p.stoc) et("${Cantitate.text(p.cantitate)} ${p.um}", "b") }) {
            div("campuri doi2") { campText("Nume", p.nume) { p = p.copy(nume = it) }.atribute["class"] = "camp lat2c"; campBani("Preț, lei", pret) { pret = it }; campText("Unitatea", p.um, "text", "maxlength" to "10") { p = p.copy(um = it) }; campText("Cod", p.cod) { p = p.copy(cod = it) }.atribute["class"] = "camp lat2c" }
            if (S.facturare?.stoc == true) comutator("Are stoc. Scade singur la fiecare factură.", p.stoc) { p = p.copy(stoc = it) }
            div("butoane2") { bt("Salvează", "check", "p", activ = p.nume.isNotBlank()) { S.fa { salveaza(); gataPc?.invoke(id.takeIf { it != "nou" }) } }; if (id != "nou") bt("Șterge", "delete", "r") { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/produs/$id"); gataPc?.invoke(null) } } } }
            if (id != "nou" && S.facturare?.stoc == true && initial.stoc) {
                div("miscare") { segmente(intra, listOf(true to "A intrat", false to "A ieșit"), "Felul mișcării") { intra = it }; div("campuri doi2") { campText("Câte", cant, "text", "inputmode" to "decimal") { cant = it }; if (intra) campBani("Cost bucata, lei", cost) { cost = it }; campData("Data", zi, S.azi) { zi = it }; bt(if (intra) "Pune în stoc" else "Scoate din stoc", "check", activ = Cantitate.citeste(cant) != null) { misca() } } }
                if (miscari.isNotEmpty()) e("dl", "perechi") { for (m in miscari.take(20)) div { e("dt") { +ziuaDin(m.zi); t("small", null, m.document ?: m.pret?.let { "cumpărat cu ${Bani(it).text} lei bucata" } ?: if (m.cant > 0) "intrare" else "ieșire") }; t("dd", null, (if (m.cant > 0) "+" else "") + Cantitate.text(m.cant)) } }
            }
        }
    }
    private suspend fun salveaza() { text("PUT", "/facturare/produs", p.copy(pret = if (pret.isBlank()) 0 else Bani.citeste(pret)?.valoare ?: throw EroareCuMesaj("Prețul nu este corect.")).json()) }
    private fun misca() = S.fa { val n = Cantitate.citeste(cant)!!; text("POST", "/facturare/miscare", buildJsonObject { put("produs", id); put("cant", if (intra) n else -n); put("zi", zi.iso); put("cheie", cheie); if (intra) Bani.citeste(cost)?.let { put("pret", it.valoare) } }.toString()); cheie = cheieNoua(); cant = ""; inchideFoaia(); if (gataPc != null && !schimbat) { gataPc(id); return@fa }; val x = p; val y = pret; ia(); p = x.copy(cantitate = p.cantitate); pret = y }
    // ---- pe telefon
    /** Fereastra lărgită cu ceva nesalvat păstrează ecranul acesta, deci și butoanele lui. */
    override fun Fel.actiuniPc() { if (areJos) jos() }
    override val areJos get() = id == "nou" && S.facturare != null || initial.id != null
    override fun Fel.jos() { if (id != "nou") bt("Șterge", "delete", "r") { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/produs/$id"); gataEcran("produse") } } }; bt("Salvează", "check", "p", activ = p.nume.isNotBlank()) { S.fa { salveaza(); gataEcran("produse") } } }
    private fun miscaFoaie(a: Boolean) { intra = a; foaie(if (a) "A intrat marfă" else "A ieșit marfă", p.nume) { div("campuri doi2 fara") { campText("Câte", cant, "text", "inputmode" to "decimal") { cant = it }; if (intra) campBani("Cost bucata, lei", cost) { cost = it }; campData("Data", zi, S.azi) { zi = it } }; bt(if (intra) "Pune în stoc" else "Scoate din stoc", "check", "p lat", activ = Cantitate.citeste(cant) != null) { misca() } } }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val f = S.facturare; if (f == null || id != "nou" && initial.id == null) return; val stoc = f.stoc && initial.stoc && id != "nou"
        if (stoc) e("section", "bloc stoc4") { div { t("b", null, "În stoc"); e("b", "sumamare m46") { +Cantitate.text(p.cantitate); t("i", null, " ${p.um}") } }; ib("remove", "A ieșit marfă") { miscaFoaie(false) }; ib("add", "A intrat marfă") { miscaFoaie(true) } }
        cart(null, "formular") { div("campuri doi2") { campText("Nume", p.nume) { p = p.copy(nume = it) }.atribute["class"] = "camp lat2c"; campBani("Preț, lei", pret) { pret = it }; campText("Unitatea", p.um, "text", "maxlength" to "10") { p = p.copy(um = it) }; campText("Cod, dacă ai", p.cod) { p = p.copy(cod = it) }.atribute["class"] = "camp lat2c" }
            if (f.stoc) comutator("Are stoc. Scade singur la fiecare factură.", p.stoc) { p = p.copy(stoc = it) } }
        if (stoc && miscari.isNotEmpty()) cart("Mișcări") { e("dl", "perechi") { for (m in miscari.take(40)) div { t("dt", null, "${ziuaDin(m.zi)}, " + (m.document ?: m.pret?.let { "cu ${Bani(it).text} bucata" } ?: if (m.cant > 0) "intrare" else "ieșire")); t("dd", null, (if (m.cant > 0) "+" else "") + Cantitate.text(m.cant)) } } }
    }
}
internal suspend fun listaProduselor() = ProdusFacturare.lista(text("GET", "/facturare/produse"))
/** Facturile emise, cel mult ultima mie: din ele se adună cât i s-a facturat fiecăruia. */
private suspend fun facturiEmise(): List<DocumentFactura> { val f = mutableListOf<DocumentFactura>(); var d: String? = null; if (S.facturare?.gata == true) do { val x = DocumentFactura.lista(text("GET", "/facturi?tip=factura" + (d?.let { "&dupa=${encodeURIComponent(it)}" } ?: ""))); f += x.first; d = x.second } while (d != null && f.size < 1_000); return f }
/** Ce e neplătit în euro sau dolari, de exemplu „1.000,00 EUR”; null dacă nu e nimic. */
private fun List<DocumentFactura>.inValuta() = filter { it.tip == "factura" && it.moneda != "RON" && it.stare != "stornata" && it.rest > 0 }.groupBy { it.moneda }.map { (m, l) -> "${Bani(l.sumOf { it.rest }).text} $m" }.joinToString(" + ").ifEmpty { null }
/** Clienții și produsele din Oblio, puse în lista de facturare. Ce există deja nu se rescrie. Întoarce câți clienți și câte produse au intrat. */
internal suspend fun aduDinOblio(odata: Boolean = false): Pair<Int, Int> {
    suspend fun <T> toate(cale: String, citeste: (String) -> List<T>): List<T> { val l = mutableListOf<T>(); var de = 0; while (de < 5_000) { val x = citeste(text("GET", "$cale?offset=$de")); l += x; if (x.size < 250) break; de += 250 }; return l }
    val c = toate("/oblio/clienti", RaspunsuriOblio::clienti); val p = toate("/oblio/produse", RaspunsuriOblio::produse); var n = 0 to 0
    for (b in MutareOblio.bucati(c, p, odata)) { val (x, y) = MutareOblio.aduse(text("POST", "/facturare/import", b)); n = n.first + x to n.second + y }
    S.facturare = S.facturare?.copy(oblioAdus = true); return n
}
private var aduceDinOblio = false
/** Prima oară vin singure, fără să deranjeze dacă nu merge; rămâne butonul din Setările facturilor. */
internal suspend fun aduOdataDinOblio() {
    if (aduceDinOblio || S.previzualizare || !S.acces) return
    aduceDinOblio = true
    try { if (S.facturare == null) S.iaFacturare(); if (S.facturare?.let { it.gata && !it.oblioAdus } == true) { if (S.firmaOblio == null) S.iaFirmaOblio(); if (S.firmaOblio != null) aduDinOblio(true) } }
    catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { } finally { aduceDinOblio = false }
}
internal suspend fun clientii() = Json.parseToJsonElement(text("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }
class ClientiEcran(private var ales: String? = null) : Ecran() {
    override val titlu = "Clienți"
    override val inapoi = "meniufacturi"

    // ---- pe calculator: lista în stânga, fișa în dreapta
    override val sub get() = l?.let { (if (it.size == 1) "Un client" else "${it.size} clienți") + ". Cei facturați se țin minte singuri." }
    override val inapoiPc: String? get() = null
    override fun primeste(r: String): Boolean { if (r != "clienti" && !r.startsWith("clientf/")) return false; ales = r.substringAfter("clientf/", "").ifEmpty { null }; fisa = null; return true }
    private var fisa: ClientFacturaEcran? = null; private var facturi = emptyList<DocumentFactura>()
    override val schimbat get() = fisa?.schimbat == true
    override fun Fel.actiuni() { ib("add", "Client nou", "clientf/nou") }
    override fun Fel.actiuniPc() { bt("Client nou", "add", "p", "clientf/nou") }
    /** Cât i s-a facturat fiecăruia se adună din facturile emise, cel mult ultima mie. */
    private suspend fun ia() { if (S.facturare == null) S.iaFacturare(); aduOdataDinOblio(); l = clientii(); facturi = facturiEmise() }
    private fun cheia(cui: String, nume: String) = cui.uppercase().removePrefix("RO").trim().ifEmpty { nume.simplificat }
    override fun Fel.continutPc() {
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val p = l ?: return; if (p.isEmpty() && ales != "nou") { cart { gol("account_circle", "Niciun client încă", "Clienții se țin minte singuri, de la prima factură.") }; return }
        val c = cauta.trim().simplificat; val v = p.filter { c in it.nume.simplificat || c in it.cui.simplificat || c in it.oras.simplificat }; val a = fisa?.takeIf { it.schimbat }?.id ?: if (ales == "nou") "nou" else (p.firstOrNull { it.id == ales } ?: v.firstOrNull())?.id
        val aleLui = facturi.groupBy { cheia(it.cui, it.client) }
        if (a != null && fisa?.id != a) fisa = ClientFacturaEcran(a) { ia(); ales = it; fisa = null; if (window.location.hash != "#/clienti" && it == null) du("clienti") }
        doua2("lat-mic", {
            cart { div("unelte") { cauta2("Nume, CUI sau oraș", cauta) { cauta = it } }
                if (v.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume.") else tabel("Clienții", listOf(Col("Client", 29), Col("CUI", 16), Col("Oraș", 16), Col("Facturi", 10, true), Col("Facturat, lei", 15, true), Col("De plată", 14, true))) { for (x in v) { val f = aleLui[cheia(x.cui, x.nume)].orEmpty(); rd(x.id, if (x.id == a) "ales" else null, { du("clientf/${x.id}") }) { nume(x.nume) { du("clientf/${x.id}") }; c(x.cui.ifEmpty { "Persoană" }); c(x.oras); cd("${f.count { it.tip == "factura" }}"); cd(Bani(f.filter { it.moneda == "RON" }.sumOf { it.total }).text); val rest = Bani(f.filter { it.moneda == "RON" && it.tip == "factura" && it.stare != "stornata" }.sumOf { it.rest }); cd(listOfNotNull(rest.text.takeIf { rest > Bani.zero || f.inValuta() == null }, f.inValuta()).joinToString(" + "), "g") } } } }
        }, { fisa?.takeIf { a != null }?.let { with(it) { fisa2() } } })
    }

    private var pornit = false; private var l: List<ParteFactura>? = null; private var cauta = ""
    override fun Fel.continut() {
        fisa?.takeIf { it.schimbat }?.let { with(it) { fisa2() }; return }
        if (!pornit) { pornit = true; S.laDeschidere { ia() } }
        val p = l ?: return; if (p.isEmpty()) { cart { gol("account_circle", "Niciun client încă", "Clienții se țin minte singuri, de la prima factură.") }; return }
        cauta2("Nume, CUI sau oraș", cauta) { cauta = it }; val c = cauta.trim().simplificat; val v = p.filter { c in it.nume.simplificat || c in it.cui.simplificat || c in it.oras.simplificat }; val aleLui = facturi.groupBy { cheia(it.cui, it.client) }
        cart { if (v.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume."); for (x in v) { val f = aleLui[cheia(x.cui, x.nume)].orEmpty().filter { it.tip == "factura" }; val rest = Bani(f.filter { it.moneda == "RON" && it.stare != "stornata" }.sumOf { it.rest }); val valuta = f.inValuta()
            rt(x.nume, listOf(x.oras.ifEmpty { x.cui }, if (f.isEmpty()) "" else if (f.size == 1) "o factură" else "${f.size} facturi").filter { it.isNotEmpty() }.joinToString(", "), href = "clientf/${x.id}", cheie = x.id, stanga = { e("span", "bulina pala", "aria-hidden" to "true") { +x.nume.trim().take(1).uppercase() } }, dreapta = { if (f.isNotEmpty()) div("dr2") { t("b", "nr2", if (rest > Bani.zero || valuta == null) rest.text else valuta); t("small", null, if (rest > Bani.zero || valuta != null) "de plată" else "la zi") } }) } }
        nota("Cei facturați se țin minte singuri.")
    }
}
class ClientFacturaEcran(val id: String, private val gataPc: (suspend (String?) -> Unit)? = null) : Ecran() {
    override val titlu get() = if (id == "nou") "Client nou" else initial.nume.ifEmpty { "Client" }
    override val inapoi = "clienti"
    override val cuRenunta get() = true
    private var pornit = false; private var p = ParteFactura(); private var initial = p
    override val schimbat get() = p != initial
    // ---- pe telefon
    /** Fereastra lărgită cu ceva nesalvat păstrează ecranul acesta, deci și butoanele lui. */
    override fun Fel.actiuniPc() { if (areJos) jos() }
    private var ale = emptyList<DocumentFactura>()
    override val areJos get() = id == "nou" && S.facturare != null || initial.id != null
    override fun Fel.jos() { if (id != "nou") bt("Șterge", "delete", "r") { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/client/$id"); gataEcran("clienti") } } }; bt("Salvează", "check", "p", activ = p.nume.isNotBlank()) { S.fa { text("PUT", "/facturare/client", p.json()); gataEcran("clienti") } } }
    fun Fel.fisa2() {
        if (!pornit) { pornit = true; S.laDeschidere { if (S.facturare == null) S.iaFacturare(); if (id != "nou") { p = clientii().firstOrNull { it.id == id } ?: throw EroareCuMesaj("Clientul nu mai există."); initial = p } } }
        val f = S.facturare; if (id != "nou" && initial.id == null || f == null) return
        cart(if (id == "nou") "Client nou" else initial.nume, "fisa") {
            div("campuri doi2") { div("cu-buton") { campText("CUI", p.cui) { p = p.copy(cui = it.trim()) }; ib("download", "Ia datele de la ANAF", activ = cifValid(p.cui) && !S.lucreaza) { iaAnaf() } }; campText("Registrul Comerțului", p.regCom) { p = p.copy(regCom = it) }; campParte(p, f, "nume") { p = it } }
            div("butoane2") { bt("Salvează", "check", "p", activ = p.nume.isNotBlank()) { S.fa { text("PUT", "/facturare/client", p.json()); gataPc?.invoke(id.takeIf { it != "nou" }) } }; if (id != "nou") bt("Șterge", "delete", "r") { confirma("Ștergi ${p.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { S.fa { text("DELETE", "/facturare/client/$id"); gataPc?.invoke(null) } } } }
        }
    }
    override fun Fel.continut() {
        if (!pornit) { pornit = true; S.laDeschidere { if (S.facturare == null) S.iaFacturare(); if (id != "nou") { p = clientii().firstOrNull { it.id == id } ?: throw EroareCuMesaj("Clientul nu mai există."); initial = p; val k = p.cui.uppercase().removePrefix("RO").trim()
            ale = facturiEmise().filter { if (k.isEmpty()) it.cui.isEmpty() && it.client.simplificat == p.nume.simplificat else it.cui.uppercase().removePrefix("RO").trim() == k } } } }
        val f = S.facturare; if (f == null || id != "nou" && initial.id == null) return
        if (id != "nou") { div("doua4 lipite") { val lei = ale.filter { it.moneda == "RON" }; cifra("Facturat", Bani(lei.sumOf { it.total }), if (ale.size == 1) "un document" else "${ale.size} documente", "gri"); cifra("De plată", Bani(lei.filter { it.tip == "factura" && it.stare != "stornata" }.sumOf { it.rest }), "în lei", "albastru") }; ale.inValuta()?.let { nota("Mai are de plată $it.") }; bt("Factură nouă pentru el", "note_add", "s", if (S.acces) "docnou" else "abonament") { S.pentruClient = id } }
        cart(null, "formular") { div("campuri doi2") { div("cu-buton lat2c") { campText("CUI", p.cui) { p = p.copy(cui = it.trim()) }; bt("De la ANAF", "download", activ = cifValid(p.cui), eticheta = "Ia datele de la ANAF") { iaAnaf() } }; campParte(p, f, "nume") { p = it }; campText("Registrul Comerțului", p.regCom) { p = p.copy(regCom = it) } } }
    }
    private fun iaAnaf() = S.fa { val a = ParteFactura.dinJson(text("POST", "/facturare/cauta", corp("cui" to p.cui.uppercase().removePrefix("RO").trim()).toString())).cuJudetBun(); p = p.copy(nume = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet, tara = "RO") }
}
