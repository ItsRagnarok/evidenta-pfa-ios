package web

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.*
import org.w3c.files.Blob
import org.w3c.files.File
import ro.evidentapfa.core.*
import kotlin.js.Promise

/** Ce e de făcut, pe scurt: întâi declarațiile cu termenul trecut, apoi ce urmează. */
fun termeneNefacute(e: Evidenta) = e.termeneDeAratat(S.azi).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }
private fun Fel.urmeaza(e: Evidenta) { val l = termeneNefacute(e).take(3); cart(if (l.any { it.data < S.azi }) "Termene" else "Urmează", "lista2", { e("a", "leg", "href" to "#/termene") { +"Toate" } }) { for (y in l) randTermen(y, false) } }

fun Fel.randTermen(t: Termen, gata: Boolean) = e("a", "termen", "href" to "#/termen/${t.cheie}") {
    val zile = t.data.numar - S.azi.numar
    div("zi" + if (zile <= 14 && !gata) " aproape" else "") { t("b", null, "${t.data.zi}"); t("span", null, t.data.lunaScurta) }
    div("text") {
        t("b", null, t.titlu)
        t("span", if (gata) "facut" else null, if (gata) "Făcut" else (S.evidenta!!.detaliuTVA(t) ?: t.fel.detaliu) + when { zile < 0 -> if (t.fel == Termen.Fel.inventar) ". De făcut." else ". Termen trecut."; zile == 0 -> ". Azi."; zile == 1 -> ". Mâine."; zile <= 14 -> ". Peste $zile zile."; else -> "." })
    }
    simbol(if (gata) "check_circle" else "chevron_right", if (gata) "s facut" else "s sters")
}

class AcasaEcran : Ecran() {
    override val titlu = "Acasă"
    private fun Fel.anunt(ruta: String, t: String, s: String, i: String) = e("a", "anunt", "href" to "#/$ruta") { simbol(i); div("text") { t("b", null, t); t("span", null, s) }; simbol("chevron_right", "s mic") }
    /** Pe telefon: antetul închis cu suma împărțită după bani, apoi cartelele. */
    override fun Fel.continut() {
        val e = S.evidenta!!; val s = e.situatie(S.an); val x = e.taxe(S.an); val taxe = x?.total ?: Bani.zero; val real = e.regim(S.an) == Regim.real; val brut = s.venitBrut; val brutMeu = parteaDin(e, brut)
        if (primaZi) {
            e("section", "inceput") { div { logo(); t("b", null, "ȚinCont"); ib("settings", "Setări", "setari") }; t("h1", null, "Bine ai venit, ${e.nume}"); t("p", null, "Pune prima încasare și vezi pe loc cât îți rămâne și cât pui deoparte pentru taxe.") }
            anunturi()
            div("porniri3") {
                fun Fel.p(i: String, t: String, d: String, f: () -> Unit) = e("button", "cart pornire3", "type" to "button") { e("span", "patrat") { simbol(i) }; div { t("b", null, t); t("span", null, d) }; simbol("chevron_right"); apasa { if (S.acces) f() else du("abonament") } }
                e("label", "poza3 fisier2") { e("span", "patrat") { simbol("photo_camera") }; div { t("b", null, "Fotografiază un bon"); t("span", null, "Suma și data se citesc singure") }; simbol("chevron_right"); e("input", null, "type" to "file", "accept" to "image/*", "capture" to "environment", "aria-label" to "Fotografiază un bon") { la("change") { val i = it.target as HTMLInputElement; i.files?.item(0)?.let { f -> S.bon = f; S.felNou = true; du("adauga/0") }; i.value = "" } } }
                p("note_add", "Fă prima factură", "Clientul vine după CUI") { du("facturi") }; p("add", "Scrie o încasare", "Durează câteva secunde") { S.felNou = false; du("adauga/0") }; p("account_balance", "Pune extrasul bancar", "CSV, XML sau MT940") { du("extras") }
            }
            div("rand2b") { nota("Ai mai lucrat în Oblio? Încasările se aduc de aici."); bt("Adu din Oblio", "download", "g", if (S.acces) "oblio" else "abonament") }
            return
        }
        fun la100(b: Bani) = if (brutMeu <= Bani.zero || e.venitNetPropriu(S.an) < taxe) "" else "${(kotlin.math.round(b.valoare.toDouble() / brutMeu.valoare * 1000) / 10).toString().replace('.', ',')}%"
        e("section", "antet3") {
            div { e("a", "bulina", "href" to "#/setari", "aria-label" to "Setări, contul tău") { +e.nume.trim().take(1).uppercase() }; div { t("h1", null, e.nume); t("span", null, "${ziuaSaptamanii(S.azi)}, ${S.azi.zi} ${S.azi.numeLuna}") }
                ib("search", "Caută") { Cautare.deschide() } }
            div("sus4") { div { sumaMare(brut, "m33"); t("span", null, "încasați în ${S.an}") }; segmente(S.an, S.ani.map { it to "$it" }, "Anul") { S.an = it } }
            parteaTa(e, brut)?.let { t("b", "partea5", it) }
            if (real) { val r = e.ramas(S.an); val chelt = brutMeu - e.venitNetPropriu(S.an); val jos = taxe + chelt
                // Suprafața fiecărei bucăți e pe măsura banilor, cu un minim ca textul să încapă.
                val parte = if (brutMeu > Bani.zero) (r.valoare.toDouble() / brutMeu.valoare).coerceIn(.40, .68) else .5; val st = if (jos > Bani.zero) (taxe.valoare.toDouble() / jos.valoare).coerceIn(.44, .62) else .56
                div("patrat3") {
                    div("parte ramas", "style" to "height:${(326 * parte).toInt()}px") { t("span", null, la100(r)); div { sumaMare(r, "m56"); t("b", null, if (r < Bani.zero) "minus după taxe" else "îți rămân după taxe") } }
                    div(null, "style" to "height:${(326 * (1 - parte)).toInt()}px") {
                        div("parte taxe", "style" to "flex:$st 1 0") { t("span", null, la100(taxe)); div { sumaMare(taxe, "m31"); t("b", null, if (x == null) "taxe, când apar regulile anului" else "pui deoparte pentru taxe") } }
                        div("parte cheltuieli", "style" to "flex:${1 - st} 1 0") { t("span", null, la100(chelt)); div { sumaMare(chelt, "m22"); t("b", null, numeCheltuieli(e)) } }
                    }
                }
            } else {
                val parte = brut.valoare.toDouble() / Bani.lei(130_000).valoare
                div("patrat3 norma3") { div("parte ramas") { e("progress", null, "max" to "1", "value" to "${parte.coerceIn(0.0, 1.0)}", "aria-label" to "Plafonul de 25.000 euro"); t("p", null, "${kotlin.math.round(parte * 100).toInt()}% din plafonul de 25.000 euro, la un curs estimat de 5,20. Peste el treci la sistem real anul următor.") }; div("parte taxe") { if (x != null) div { sumaMare(taxe, "m31"); t("b", null, "taxe pe an, estimate") } else t("b", null, "Adaugă norma pe ${S.an} din Setări ca să vezi taxele.") } }
            }
            t("small", null, e.textIncasari(S.an))
        }
        anunturi()
        if (cateDeFacut(e) > 0) cart("De făcut", "lista2", { et("${cateDeFacut(e)}", "o") }) { deFacut(e, true) }
        dator(); peLuni(e); pragurile(e, brut, real)
        urmeaza(e)
    }
    /** La IF și la cabinete asociate taxele sunt doar pe partea ta, deci și restul pătratului: partea ta din încasări și din cheltuieli. */
    private fun parteaDin(e: Evidenta, b: Bani) = if (e.cota < 100) b.procent(e.cota) else b
    private fun parteaTa(e: Evidenta, brut: Bani) = if (e.cota == 100) null else "Partea ta, ${e.cota}%: " + if (e.regim(S.an) == Regim.real) "${e.venitNetPropriu(S.an).text} lei din venitul net" else "${parteaDin(e, brut).text} lei din încasări"
    private fun numeCheltuieli(e: Evidenta) = if (e.cota < 100) "partea ta din cheltuieli" else "cheltuieli deductibile"
    private fun Fel.dator() { if (S.facturi == null && S.facturare?.gata != true) { cart("Facturile tale") { div("invitatie") { t("p", null, "Fă facturile de aici: încasările intră singure în registru, iar tu vezi cine nu a plătit."); bt("Pornește facturarea", "note_add", "p", "facturi") } }; return }
        val l = S.deIncasat.filter { it.deLuat > Bani.zero }.sortedByDescending { it.intarziere(S.azi) }
        cart("Cine îți e dator", dreapta = { e("a", "leg", "href" to "#/facturi") { +"Toate" } }) { if (l.isEmpty()) t("p", "liniste", "Toate facturile sunt plătite.")
            for (y in l.take(4)) { val z = y.intarziere(S.azi); rt(y.client, y.document + if (z > 0) "" else y.scadenta?.let { ", până pe ${scurta(it)}" } ?: "", y.sumaText(), if (y.id.startsWith("tc-")) "doc/${y.id.removePrefix("tc-")}" else "factura/${y.id}", cheie = y.id, jos = if (z > 0) ({ et("Întârzie ${zile(z)}", "o") }) else null) }
            if (l.isNotEmpty()) div("total2") { t("span", null, if (l.size > 4) "De încasat, din ${l.size} facturi" else "De încasat"); t("b", "nr2", FacturaDeIncasat.totalLei(l).text) } } }
    private fun Fel.pragurile(e: Evidenta, brut: Bani, real: Boolean) = cart(if (pc) "Cât mai e până la praguri, pe ${S.an}" else "Praguri pe ${S.an}") { div("praguri") {
        for (y in e.praguriTaxe(S.an) + e.pragTVA(S.an)) prag(y.titlu, y.parte, y.procent, y.detaliu)
        if (!real && pc) { val n = brut.valoare.toDouble() / Bani.lei(130_000).valoare; prag("Plafon normă, 25.000 euro", n, "${kotlin.math.round(n * 100).toInt()}%", "La un curs estimat de 5,20. Peste el treci la sistem real anul următor.") }
    } }

    // ---- pe calculator
    override val sub get() = "${ziuaSaptamanii(S.azi)}, ${S.azi.text}"
    /** Nimic în registru și nicio factură: urarea și cele trei porniri, fără titlu deasupra. */
    val primaZi get() = S.evidenta?.registru?.operatiuni?.isEmpty() == true && S.netrimise.isEmpty() && S.deIncasat.isEmpty()
    private var luna: Int? = null
    override fun Fel.actiuniPc() { segmente(S.an, S.ani.map { it to "$it" }, "Anul") { S.an = it; luna = null } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val s = e.situatie(S.an); val x = e.taxe(S.an); val taxe = x?.total ?: Bani.zero
        if (primaZi) { primaZi(e); return }
        anunturi()
        val real = e.regim(S.an) == Regim.real; val brut = s.venitBrut; val brutMeu = parteaDin(e, brut); val ramas = if (real) e.ramas(S.an) else brutMeu - taxe
        fun la100(b: Bani) = if (brutMeu <= Bani.zero || ramas < Bani.zero) "" else "${(kotlin.math.round(b.valoare.toDouble() / brutMeu.valoare * 1000) / 10).toString().replace('.', ',')}%"
        fun Fel.parte(b: Bani, l: String, c: String) = div("parte $c", "style" to "flex-grow:${maxOf(1.0, b.valoare.toDouble() / 100)}") { t("span", null, la100(b)); div { sumaMare(b, c); t("b", null, l) } }
        e("section", "impartit") {
            div { sumaMare(brut, "m40"); t("b", null, "încasați de firmă în ${S.an}"); t("span", null, e.textIncasari(S.an)); parteaTa(e, brut)?.let { t("b", "partea5", it) } }
            div { parte(ramas, if (ramas < Bani.zero) "minus după taxe" else "îți rămân după taxe", "ramas"); parte(taxe, if (x == null) (if (ReguliFiscale.pentru(S.an) == null) "taxe, când apar regulile anului" else "taxe, după ce adaugi norma din Setări") else "pui deoparte pentru taxe", "taxe"); if (real) parte(brutMeu - e.venitNetPropriu(S.an), numeCheltuieli(e), "cheltuieli") }
        }
        doua2("lat-mic egale", { peLuni(e) }, { cart("De făcut", "lista2", { val n = cateDeFacut(e); if (n > 0) et("$n", "o") }) { deFacut(e, true); if (cateDeFacut(e) == 0) t("p", "liniste", if (termeneNefacute(e).any { it.data < S.azi }) "Ai un termen trecut. Îl vezi mai jos, la Termene." else "Nimic acum. Totul e la zi.") } })
        div("trei2") {
            pragurile(e, brut, real)
            if (S.facturi != null || S.facturare?.gata == true) S.deIncasat.filter { it.deLuat > Bani.zero }.sortedByDescending { it.intarziere(S.azi) }.let { l -> cart("Cine îți e dator", null, { e("a", "leg", "href" to "#/facturi") { +"Toate" } }) {
                if (l.isEmpty()) t("p", "liniste", "Toate facturile sunt plătite.") else {
                    tabel("Facturi de încasat", listOf(Col("Client", 47), Col("Scadentă", 27), Col("Lei", 26, true))) { for (y in l.take(4)) { val h = if (y.id.startsWith("tc-")) "doc/${y.id.removePrefix("tc-")}" else "factura/${y.id}"; val z = y.intarziere(S.azi); rd(y.id, apasa = { du(h) }) { nume(y.client, y.document, h); cel { if (z > 0) et(zile(z), "o") else et(y.scadenta?.let(::scurta) ?: "fără dată") }; cd(y.sumaText(), "g") } } }
                    div("total2") { t("span", null, if (l.size > 4) "De încasat, din ${l.size} facturi" else "De încasat"); t("b", "nr2", FacturaDeIncasat.totalLei(l).text) }
                }
            } } else cart("Facturile tale") { div("invitatie") { t("p", null, "Fă facturile de aici: încasările intră singure în registru, iar tu vezi cine nu a plătit."); bt("Pornește facturarea", "note_add", "p", "facturi") } }
            urmeaza(e)
        }
    }
    /** Venitul și cheltuielile fiecărei luni. Coloana de sub maus își spune sumele, iar apăsarea deschide luna. */
    private fun Fel.peLuni(e: Evidenta) {
        val v = LongArray(12); val p = LongArray(12)
        for (o in e.registru.cronologic(S.an)) { if (o.fel == FelOperatiune.Venit) v[o.data.luna - 1] += o.suma.valoare else if (o.fel is FelOperatiune.Cheltuiala) p[o.data.luna - 1] += o.suma.valoare }
        val m = maxOf(1L, v.maxOrNull()!!, p.maxOrNull()!!); val k = luna
        cart("Lună de lună", "luni", { if (k != null) t("span", "spus", "${Zi.luni[k]}: ${Bani(v[k]).text} încasat, ${Bani(p[k]).text} cheltuit") else { t("span", "leg1", "încasat"); t("span", "leg2", "cheltuit") } }) {
            div("bare2") { la("pointerleave") { luna = null }; for (i in 0 until 12) e("a", if (S.an == S.azi.an && i == S.azi.luna - 1) "acum" else null, "href" to "#/registru/${S.an * 12 + i}", "aria-label" to "${Zi.luni[i]}: ${Bani(v[i]).text} lei încasat, ${Bani(p[i]).text} lei cheltuit") {
                la("pointerenter") { luna = i }; div { e("i", null, "style" to "height:${maxOf(0L, v[i]) * 100.0 / m}%"); e("i", null, "style" to "height:${maxOf(0L, p[i]) * 100.0 / m}%") }; t("span", null, Zi.luni[i].take(3))
            } }
        }
    }
    private fun Fel.primaZi(e: Evidenta) {
        anunturi()
        e("section", "salut") { div { t("h1", null, "Bine ai venit, ${e.nume}"); t("p", null, "Pune prima încasare și vezi pe loc cât îți rămâne și cât pui deoparte pentru taxe.") }; sumaMare(Bani.zero, "m74") }
        div("trei2 porniri") {
            fun Fel.pornire(i: String, t: String, d: String, b: String, h: String, c: String = "") = cart(null, c) { e("span", "patrat") { simbol(i) }; t("h2", null, t); t("p", null, d); bt(b, href = h) }
            pornire("account_balance", "Pune extrasul bancar", "Din internet banking, în format CSV, XML sau MT940. Recunoaștem singuri aproape tot.", "Alege extrasul", "extras", "oranj"); pornire("note_add", "Fă prima factură", "Clientul se completează singur după CUI.", "Pornește facturarea", "facturi"); pornire("add", "Scrie de mână", "O încasare sau o plată, în câteva secunde.", "Adaugă o operațiune", "adauga/0")
        }
        div("rand2b") { nota("Ai mai lucrat în altă parte? Adu încasările din Oblio sau restaurează o copie, din Setări."); bt("Import din Oblio", "download", "g", "oblio") }
        urmeaza(e)
    }
    private fun Fel.anunturi() {
        val x = S.cont!!; val a = Abonare.anunt(S.abonare, x.anual, x.seOpreste, ramas(if (S.abonare == StareAbonament.proba) x.seTaxeaza else x.accesPana), candva(x.seTaxeaza), x.apple); val o = S.noiOblio
        if (a == null && o == null) return
        div("anunturi") { a?.let { (t, d) -> anunt("abonament", t, d, "hourglass_top") }; o?.let { i -> anunt("oblio", if (i.noi.size == 1) "O încasare nouă în Oblio" else "Încasări noi în Oblio: ${i.noi.size}", "${i.noi.totalDe { it.suma }.text} lei. Verifică și adaugă.", "download") } }
    }
    /** Plățile din bancă fără factură, aceleași ca în „Facturi și plăți”. */
    private fun faraFactura(e: Evidenta) = e.registru.operatiuni.filter { o -> e.lipsesteFactura(o) { it in S.documente } }
    /** Inventarul se face după 31 decembrie, deci rămâne de făcut și în anul nou. */
    private fun inventarTrecut(e: Evidenta) = termeneNefacute(e).firstOrNull { it.fel == Termen.Fel.inventar && it.data < S.azi }
    private fun cateDeFacut(e: Evidenta): Int { val b = e.situatie(S.azi.an).venitBrut; return listOf(S.netrimise.isNotEmpty(), b >= Praguri.tva.procent(80), faraFactura(e).isNotEmpty(), inventarTrecut(e) != null, probleme(e, false).isNotEmpty(), S.azi.zi >= 5 && e.lunaDeInchis(S.azi) != null).count { it } }
    /** Ce are de făcut utilizatorul acum, dedus din datele lui. */
    private fun Fel.deFacut(e: Evidenta, faraTitlu: Boolean = false) {
        val azi = S.azi
        val faraFactura = faraFactura(e); val inventar = inventarTrecut(e)
        val luna = if (azi.zi >= 5) e.lunaDeInchis(azi) else null
        val brut = e.situatie(azi.an).venitBrut
        val tva = brut >= Praguri.tva.procent(80)
        val deVazut = probleme(e, false)
        if (S.netrimise.isEmpty() && faraFactura.isEmpty() && deVazut.isEmpty() && luna == null && inventar == null && !tva) return
        fun Fel.rand(id: String, t: String, s: String, i: String, urgent: Boolean, ruta: String = "subiect/$id") = e("a", "termen", "href" to "#/$ruta") { div("zi" + if (urgent) " aproape" else "") { simbol(i) }; div("text") { t("b", null, t); t("span", null, s) }; simbol("chevron_right", "s sters") }
        e("section", if (faraTitlu) "fara" else null) {
            if (!faraTitlu) t("h2", null, "De făcut")
            S.netrimise.firstOrNull()?.let { f -> rand("efactura", if (S.netrimise.size == 1) "Trimite ${f.document} în SPV" else "Trimite ${numarat(S.netrimise.size, "", "facturi")} în SPV", (if (f.termen < azi) "Termenul a trecut pe " else "Până pe ") + "${f.termen.zi} ${f.termen.numeLuna}", "send", f.termen.numar - azi.numar <= 2, if (S.netrimise.size > 1) "facturi/netrimise" else if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}") }
            if (tva) rand("tva", if (brut >= Praguri.tva) "Ai trecut de plafonul de TVA" else "Te apropii de plafonul de TVA", "${brut.lei} din ${Praguri.tva.lei} lei", "speed", brut >= Praguri.tva)
            faraFactura.firstOrNull()?.let { o -> if (faraFactura.size == 1) rand("cheltuieli", "O plată fără factură", "${o.explicatie}, ${o.suma.text} lei", "note_add", false, fisa(o)) else rand("cheltuieli", "Plăți fără factură: ${faraFactura.size}", if (e.regim(faraFactura[0].data.an) == Regim.norma) "Pune facturile, ca să poți dovedi plățile" else "Fără factură nu sunt cheltuieli", "note_add", false, "plati") }
            if (deVazut.isNotEmpty()) rand("verificare", "De verificat în registru: ${deVazut.size}", if (deVazut.size == 1) deVazut[0].titlu else "Le rezolvi pe rând", "fact_check", false, "verificare")
            if (inventar != null) rand("final", "Fă inventarul pe ${inventar.data.an}", "Cu extrasul din 31 decembrie. Îl păstrezi, nu se trimite.", "inventory_2", false, "termen/${inventar.cheie}")
            if (luna != null) rand("lunar", "Închide luna ${Zi.luni[luna.second - 1]}", "După ce ai verificat-o", "lock", false, "registru/${luna.first * 12 + luna.second - 1}")
        }
    }
}

/** Plățile care trebuie dovedite cu un document. Comisioanele, taxele, amenzile și retragerile se văd în extras. */
private val Operatiune.cereDocument get() = !fel.esteIncasare && storneaza == null && categorie !in setOf(Categorie.comisioane, Categorie.taxePlatite, Categorie.retragere, Categorie.amenzi)

class RegistruEcran(luna: Int?, private var ales: Int? = null) : Ecran() {
    override val titlu = "Registru"
    private var index = luna ?: (S.azi.an * 12 + S.azi.luna - 1)
    private val an get() = index / 12
    private val l get() = index % 12 + 1
    private var cauta = ""
    /** Abia salvată, deci evidențiată o clipă. */
    private var abia = S.salvata.also { S.salvata = null }
    private val eNoua = abia != null
    /** Rândul până la care se derulează o dată, la deschidere. */
    private var tinta = abia ?: ales
    init { if (eNoua) { ales = abia; S.lucru.launch { delay(2_600); abia = null; deseneaza() } } }
    private fun Nod.derulat(id: Int): Nod { if (id == tinta) aparut = { tinta = null; it.asDynamic().scrollIntoView(js("({block:'center'})")) }; return this }
    override fun Fel.actiuni() {
        val e = S.evidenta!!; val gol = e.registru.cronologic(an, l).isEmpty(); val (a, m) = an to l; ib("search", "Caută") { Cautare.deschide() }
        meniu("Acțiuni") {
            e("a", null, "href" to "#/verificare") { simbol("fact_check"); +"Verifică registrul" }; e("a", null, "href" to if (S.acces) "#/extras" else "#/abonament") { simbol("account_balance"); +"Importă extrasul bancar" }; e("a", null, "href" to if (S.acces) "#/oblio" else "#/abonament") { simbol("download"); +"Importă din Oblio" }
            if (!gol) { e("button", null, "type" to "button") { simbol("picture_as_pdf"); +"Registrul lunii (PDF)"; apasa { Export.registru(e, a, m) } }; e("button", null, "type" to "button") { simbol("table_chart"); +"Exportă luna (CSV)"; apasa { Export.csv(e, a, m) } } }
            if (e.sePoateInchide(a, m, S.azi)) e("button", null, "type" to "button") { simbol("lock"); +"Închide luna"; apasa { inchide(a, m) } }
            if (e.registru.esteInchisa(a, m)) e("button", null, "type" to "button") { simbol("lock_open"); +"Deschide luna din nou"; apasa { redeschide(a, m) } }
        }
    }
    /** Pe telefon operațiunile stau pe zile, iar detaliile urcă de jos. */
    private var deschisa = false
    override fun Fel.continut() {
        val e = S.evidenta!!; val r = e.registru; val tt = r.totaluri(an, l); val ops = r.cronologic(an, l).reversed(); val pl = ops.filter { !it.fel.esteIncasare }; val dedus = pl.totalDe { it.dedusDirect }; val inchisa = r.esteInchisa(an, l)
        if (!deschisa) { deschisa = true; if (!eNoua) ops.firstOrNull { it.id == ales }?.let { arata(it.id) } }
        div("luna3") { ib("chevron_left", "Luna precedentă") { muta(-1) }; div { t("b", null, "${mareLa(Zi.luni[l - 1])} $an"); t("small", null, if (inchisa) "lună închisă" else "lună deschisă") }; ib("chevron_right", "Luna următoare") { muta(1) } }
        div("doua4") { cifra("Încasări", tt.incasari.suma, numarat(ops.size - pl.size, "o operațiune", "operațiuni"), "albastru"); cifra("Plăți", tt.plati.suma, if (e.regim(an) == Regim.norma || pl.isEmpty()) numarat(pl.size, "o operațiune", "operațiuni") else "se scad ${dedus.text}", "gri") }
        if (ops.isEmpty()) { lunaGoala(e, "de jos"); return }
        segmente(fel, listOf(0 to "Toate", 1 to "Încasări", 2 to "Plăți"), "Ce vezi") { fel = it }
        if (ops.size > 12) cauta2("Caută în lună", cauta) { cauta = it }
        val c = cauta.trim().simplificat; val lista = (if (fel == 1) ops - pl.toSet() else if (fel == 2) pl else ops).filter { c.isEmpty() || c in it.explicatie.simplificat || c in it.document.simplificat || c in it.suma.text }
        if (lista.isEmpty()) cart { nimicAici(c.isEmpty()) }
        val dublate = deLamurit(e)
        for ((z, x) in lista.groupBy { it.data }) e("section", "zi4", cheie = z.iso) {
            t("h2", null, (if (z == S.azi) "Azi" else ziuaSaptamanii(z)) + ", ${z.zi} ${z.numeLuna}")
            cart { for (o in x) { val st = r.esteStornata(o.id); val plus = o.fel.esteIncasare == (o.suma > Bani.zero); val lipsa = e.lipsesteFactura(o) { it in S.documente }; val d301 = e.stareD301(o, S.azi)
                rt(o.explicatie, listOf(o.document, detaliu(o, e)).filter { it.isNotEmpty() }.joinToString(", "), (if (plus) "+" else "−") + o.suma.abs.text, simbol = if (o.fel.esteIncasare) "download" else "payments", fel = if (o.fel.esteIncasare) "" else "n", plus = plus, cheie = "${o.id}",
                    jos = if (lipsa || d301 != null || st || o.id in dublate) ({ if (st) et("Stornată"); if (o.id in dublate) et("Pare pusă de două ori", "o"); if (lipsa) et("Lipsește factura", "o"); if (d301 != null) et(despre301(d301), when (d301) { is StareD301.Pana -> "a"; StareD301.Trecut -> "o"; StareD301.Depusa -> "n" }) }) else null) { arata(o.id) }.derulat(o.id).also { if (o.id == abia) it.atribute["class"] = "rt abia" } } }
        }
        if (inchisa) nota("Luna e închisă. Corectezi prin stornare sau o deschizi din nou, de la Acțiuni.")
    }
    /** Luna poate fi goală doar pentru că operațiunile sunt în alta. */
    private fun Fel.lunaGoala(e: Evidenta, unde: String) = cart { val u = e.registru.operatiuni.maxOfOrNull { it.data }
        gol("inbox", "Nimic în această lună", if (u == null) "Adaugă prima încasare sau plată cu butonul $unde ori pune extrasul bancar." else "Ultimele operațiuni sunt în ${u.numeLuna} ${u.an}.")
        if (u != null) div("mijloc") { bt("Vezi ${u.numeLuna} ${u.an}") { muta(u.an * 12 + u.luna - 1 - index) } } }
    /** Ce ai ales sus sau ce ai scris la căutare ascunde tot. */
    private fun Fel.nimicAici(filtru: Boolean) { if (!filtru) { gol("search_off", "Nimic găsit", "Încearcă alt nume sau altă sumă."); return }
        gol("inbox", if (fel == 2) "Nicio plată în această lună" else "Nicio încasare în această lună", ""); div("mijloc") { bt("Vezi toate") { fel = 0 } } }
    /** Copiile despre care omul nu a spus încă nimic. */
    private fun deLamurit(e: Evidenta) = e.dublate
    private fun despre301(s: StareD301) = when (s) { is StareD301.Pana -> "D301 până pe ${s.zi.zi} ${s.zi.lunaScurta}"; StareD301.Trecut -> "D301: termenul a trecut"; StareD301.Depusa -> "D301 depusă" }
    private fun categoria(o: Operatiune) = (o.categorie?.nume ?: "Plată").let { if (it.startsWith("CAS")) it else it.replaceFirstChar { c -> c.lowercase() } }
    /** La normă nu se scade nimic, deci nu se pomenește. */
    private fun detaliu(o: Operatiune, e: Evidenta) = if (!o.fel.esteIncasare && e.regim(o.data.an) == Regim.norma) categoria(o) else when (val f = o.fel) { FelOperatiune.Venit -> ""; FelOperatiune.IncasareNeimpozabila -> "nu e venit"; FelOperatiune.PlataNedeductibila -> categoria(o) + if (o.categorie == Categorie.echipament) ", se amortizează" else ", nu se scade"
        is FelOperatiune.Cheltuiala -> categoria(o) + when (val y = f.deducere) { Deducere.Integral -> ""; Deducere.AutoMixt -> ", se scade jumătate"; is Deducere.ParteActivitate -> ", se scade ${y.procent}%"; Deducere.ProtocolLimitat -> ", în limită" } }
    /** Foaia cu detaliile. Citește operațiunea la fiecare desenare, deci arată mereu starea ei de acum. */
    private fun arata(id: Int) = foaie(null) {
        val r = S.evidenta!!.registru; val o = r.operatiuni.firstOrNull { it.id == id } ?: return@foaie; val st = r.esteStornata(o.id); val doc = o.id in S.documente; val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
        div("cap5") { t("h2", null, o.explicatie); t("p", null, "${if (o.fel.esteIncasare) "Încasare" else "Plată"} ${if (o.mod == Mod.banca) "prin bancă" else "în numerar"}, ${o.data.text}"); div("suma3") { +(if (plus) "" else "−"); sumaMare(o.suma.abs, "m46") } }
        val lipsa = lipsaDocument(o, st); if (lipsa != null) div(if (lipsa) "lipsa3" else "lipsa3 doar5") { t("b", null, if (lipsa) "Lipsește factura" else "Nu are document"); t("p", null, if (lipsa && S.evidenta!!.regim(o.data.an) != Regim.norma) "Fără ea, plata nu e cheltuială." else "Pune poza sau PDF-ul bonului ori al facturii, ca să poți dovedi plata."); div { bFisier("Fotografiază", "photo_camera", if (lipsa) "o" else "s", "image/*", true) { ataseaza(o.id, it) }; bFisier("Fișier", "attach_file", "s", "application/pdf,image/*") { ataseaza(o.id, it) } } }
        cart { perechiOp(o, st) }
        div("butoane3") {
            if (doc) bt("Vezi documentul", "attach_file") { Export.document(o.id) }
            if (r.sePoateModifica(o.id)) bt("Modifică", "edit") { inchideFoaia(); du("adauga/${o.id}") }
            if (o.storneaza == null && !st) bt("Stornează", "undo") { cereStornare(o) }
            if (r.sePoateSterge(o.id)) bt("Șterge", "delete", "r") { cereStergere(o) }
        }
    }
    /** true: plata din bancă își așteaptă factura. false: nu are document, dar se poate pune, și după „E bine așa” sau în luna închisă. null: nu e cazul. */
    private fun lipsaDocument(o: Operatiune, st: Boolean) = if (o.id in S.documente || o.fel.esteIncasare || o.storneaza != null || st) null else S.evidenta!!.lipsesteFactura(o) { it in S.documente }
    private fun cereStornare(o: Operatiune) = confirma("Stornezi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se adaugă o înregistrare cu minus, la data de azi.", "Stornează") { S.fa { S.schimba { it.storneaza(o.id, S.azi, "corecție") } } }
    private fun cereStergere(o: Operatiune) = confirma("Ștergi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se șterge și documentul atașat.", "Șterge") { S.fa { S.sterge(o.id); ales = null } }

    // ---- pe calculator
    private var fel = 0
    override val sub get() = if (S.evidenta!!.registru.esteInchisa(an, l)) "Lună închisă. Corectezi prin stornare sau o deschizi din nou." else "Lună deschisă. Detaliile apar în dreapta."
    private fun muta(n: Int) { index += n; ales = null; cauta = ""; schimbaAdresa("registru/$index") }
    override fun Fel.actiuniPc() {
        val e = S.evidenta!!; val gol = e.registru.cronologic(an, l).isEmpty(); val (a, m) = an to l
        div("luna2") { ib("chevron_left", "Luna precedentă") { muta(-1) }; t("b", null, "${mareLa(Zi.luni[l - 1])} $an"); ib("chevron_right", "Luna următoare") { muta(1) } }
        bt("Extras bancar", "account_balance", href = if (S.acces) "extras" else "abonament"); if (!gol) bt("PDF", "picture_as_pdf") { Export.registru(e, a, m) }
        if (e.sePoateInchide(a, m, S.azi)) bt("Închide luna", "lock") { inchide(a, m) } else if (e.registru.esteInchisa(a, m)) bt("Deschide luna din nou", "lock_open") { redeschide(a, m) }
        meniu("Acțiuni") { e("a", null, "href" to "#/verificare") { simbol("fact_check"); +"Verifică registrul" }; e("a", null, "href" to if (S.acces) "#/oblio" else "#/abonament") { simbol("download"); +"Importă din Oblio" }; if (!gol) e("button", null, "type" to "button") { simbol("table_chart"); +"Exportă luna (CSV)"; apasa { Export.csv(e, a, m) } } }
    }
    private fun redeschide(a: Int, m: Int) = confirma("Deschizi luna ${Zi.luni[m - 1]} $a din nou?", S.evidenta!!.atentieDeschidere(a, m, S.azi).orEmpty(), "Deschide luna", false) { S.fa { S.schimba { it.redeschideLuna(a, m) }; S.spune("Luna ${Zi.luni[m - 1]} $a e deschisă") } }
    /** Înainte de închidere se vede dacă luna e în regulă. Nimic nu oprește omul, dar știe ce lasă în urmă. */
    private fun inchide(a: Int, m: Int) {
        val e = S.evidenta!!; val r = e.registru
        // Cele despre care ai spus că e bine așa nu se mai cer, dar nici nu se spune că au document.
        val (bune, lipsa) = r.cronologic(a, m).filter { it.cereDocument && !r.esteStornata(it.id) && it.id !in S.documente }.partition { e.eVerificat("document-${it.id}") }; val fara = lipsa.size
        var cauta = S.facturiNestiute; if (cauta) S.lucru.launch { try { S.aduFacturile() } catch (x: Throwable) { console.warn("facturi neverificate", x) } finally { cauta = false; deseneaza() } }
        val ban = r.cronologic(a, m).any { it.sursa?.startsWith("banca:") == true }
        S.dialog = Dialog("Închizi luna ${Zi.luni[m - 1]} $a?", "Nu mai adaugi și nu mai schimbi nimic în ea sau în lunile dinainte, doar stornezi. Dacă ai uitat ceva, o deschizi din nou tot de aici.", "Închide luna", inchide = "Mai aștept", da = { S.fa { S.schimba { it.inchideLuna(a, m) }; S.spune("Luna este închisă") } }) {
            e("ul", "verificari") { fun Fel.v(bun: Boolean, t: String) = e("li", if (bun) "bine" else "rau") { simbol(if (bun) "check_circle" else "warning"); t("span", null, t) }
                // Cât lista nu a venit, zero înseamnă doar că nu știm.
                val net = S.netrimise.count { it.emisa.an == a && it.emisa.luna == m }; val nestiut = net == 0 && S.facturiNestiute
                v(fara == 0, if (fara == 1) "O plată nu are document" else if (fara > 1) "${numarat(fara, "", "plăți")} nu au document" else if (bune.isEmpty()) "Fiecare plată are document" else "Plățile fără document le-ai verificat")
                v(net == 0 && !nestiut, if (nestiut) (if (cauta) "Verific facturile…" else "Nu am putut verifica facturile. Încearcă cu internet.") else if (net == 0) "Nicio factură netrimisă în SPV" else if (net == 1) "O factură nu e trimisă în SPV" else "${numarat(net, "", "facturi")} nu sunt trimise în SPV"); v(ban, if (ban) "Extrasul bancar e adus" else "Nu ai adus extrasul bancar pe luna asta") }
        }
    }
    override fun Fel.continutPc() {
        deschisa = true   // la îngustarea ferestrei nu urcă singură foaia rândului ales aici
        val e = S.evidenta!!; val r = e.registru; val tt = r.totaluri(an, l); val ops = r.cronologic(an, l).reversed()
        val inc = ops.filter { it.fel.esteIncasare }; val pl = ops.filter { !it.fel.esteIncasare }; val dedus = pl.totalDe { it.dedusDirect }; fun cate(n: Int) = if (n == 1) "o operațiune" else "$n operațiuni"
        div("cifre2") { cifra("Încasări", tt.incasari.suma, cate(inc.size), "albastru"); cifra("Plăți", tt.plati.suma, cate(pl.size), "pal"); if (e.regim(an) == Regim.norma) cifra("Se scad la taxe", Bani.zero, "La normă, plățile nu schimbă taxele", "gri") else cifra("Se scad la taxe", dedus, (tt.plati.suma - dedus).let { if (it == Bani.zero) "Toate plățile, integral" else "${it.text} lei nu se scad acum" }, "gri") }
        if (ops.isEmpty()) { lunaGoala(e, "de sus"); return }
        val c = cauta.trim().simplificat; val lista = (if (fel == 1) inc else if (fel == 2) pl else ops).filter { c.isEmpty() || c in it.explicatie.simplificat || c in it.document.simplificat || c in it.suma.text }
        val o = ops.firstOrNull { it.id == ales } ?: ops.firstOrNull { x -> e.lipsesteFactura(x) { it in S.documente } } ?: ops.first()
        val dublate = deLamurit(e)
        doua2("", {
            cart {
                div("unelte") { segmente(fel, listOf(0 to "Toate", 1 to "Încasări", 2 to "Plăți"), "Ce vezi") { fel = it }; cauta2("Caută în lună", cauta) { cauta = it } }
                if (lista.isEmpty()) nimicAici(c.isEmpty()) else tabel("Registrul lunii ${Zi.luni[l - 1]}", listOf(Col("Data", 10), Col("Partener", 26), Col("Document", 14), Col("Categorie", 20), Col("Mod", 10), Col("Act", 6), Col("Suma, lei", 14, true))) {
                    for (x in lista) { val st = r.esteStornata(x.id); val plus = x.fel.esteIncasare == (x.suma > Bani.zero); rd("${x.id}", listOfNotNull(if (x.id == o.id) "ales" else null, if (st) "taiat2" else null, if (x.id == abia) "abia" else null).joinToString(" "), { ales = x.id }) {
                        c("${x.data.zi} ${x.data.lunaScurta}", "nw"); nume(x.explicatie, if (x.id in dublate) "Pare pusă de două ori" else e.stareD301(x, S.azi)?.let(::despre301)) { ales = x.id }; c(x.document); c(felul(x, e), "sters"); c(if (x.mod == Mod.banca) "Bancă" else "Numerar")
                        cel { if (x.id in S.documente) ib("attach_file", "Vezi documentul") { Export.document(x.id) } else if (e.lipsesteFactura(x) { it in S.documente }) e("span", "lipsa2", "title" to "Lipsește factura") { simbol("warning"); t("span", "ascuns", "Lipsește factura") } }
                        cd((if (plus) "+" else "−") + x.suma.abs.text, if (plus) "g plus" else "g")
                    }.also { if (eNoua || !subTabel) it.derulat(x.id) } }
                }
                if (lista.isNotEmpty()) div("total2") { t("span", null, cate(lista.size)); val s = lista.totalDe { if (it.fel.esteIncasare) it.suma else -it.suma }; t("b", "nr2", (if (s > Bani.zero) "+" else if (s < Bani.zero) "−" else "") + s.abs.text) }
            }
        }, { detalii(o, r).also { if (!eNoua && subTabel) it.derulat(o.id) } })
    }
    /** Pe ferestre înguste fișa stă sub tabel, deci acolo se derulează când e cerută chiar ea. */
    private val subTabel get() = window.matchMedia("(max-width: 1180px)").matches
    private fun felul(o: Operatiune, e: Evidenta) = when (val f = o.fel) { FelOperatiune.Venit -> "Venit"; FelOperatiune.IncasareNeimpozabila -> "Nu e venit"; else -> (o.categorie?.nume ?: "Plată") + if (e.regim(o.data.an) == Regim.norma) "" else ((f as? FelOperatiune.Cheltuiala)?.deducere?.let { if (it is Deducere.ParteActivitate) ", ${it.procent}%" else if (it == Deducere.AutoMixt) ", 50%" else "" } ?: "") }
    private fun Fel.perechiOp(o: Operatiune, st: Boolean) = perechi(listOfNotNull("Document" to o.document, (if (o.fel.esteIncasare) "Fel" else "Categorie") to felul(o, S.evidenta!!), if (o.fel.esteIncasare) null else "Se scade" to if (S.evidenta!!.regim(o.data.an) == Regim.norma) "Nu, la normă de venit" else when (val y = o.fel) { is FelOperatiune.Cheltuiala -> if (y.deducere == Deducere.ProtocolLimitat) "În limita de protocol a anului" else if (o.dedusDirect == o.suma) "${o.suma.text} lei, integral" else "${o.dedusDirect.text} lei"; else -> if (o.categorie == Categorie.echipament) "Treptat, prin amortizare" else "Nu se scade" }, if (o.fel.esteIncasare) null else "Furnizor din" to ORIGINI.first { it.first == o.origine }.second, o.termenD301?.takeIf { !st }?.let { z -> "D301" to if (S.evidenta!!.stareD301(o, S.azi) == StareD301.Depusa) "Depusă" else if (z < S.azi) "termenul a fost ${z.text}" else "până pe ${z.text}" }, if (st) "Stare" to "Stornată" else null))
    private fun Fel.detalii(o: Operatiune, r: Registru) = cart(null, "fisa") {
        val st = r.esteStornata(o.id); val doc = o.id in S.documente; val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
        div("cap3") { div { t("h2", null, o.explicatie); t("p", null, "${if (o.fel.esteIncasare) "Încasare" else "Plată"} ${if (o.mod == Mod.banca) "prin bancă" else "în numerar"}, ${o.data.text}") } }
        div("suma3") { +(if (plus) "" else "−"); sumaMare(o.suma.abs, "m40") }
        lipsaDocument(o, st)?.let { lipsa -> zona(if (lipsa) "Lipsește factura" else "Nu are document", if (lipsa && S.evidenta!!.regim(o.data.an) != Regim.norma) "Trage aici PDF-ul sau poza. Fără ea, plata nu e cheltuială." else "Trage aici poza sau PDF-ul bonului ori al facturii, ca să poți dovedi plata.", "Alege fișierul", "application/pdf,image/*", if (lipsa) "urgent" else "") { ataseaza(o.id, it) } }
        perechiOp(o, st)
        div("butoane2") {
            if (doc) bt("Vezi documentul", "attach_file") { Export.document(o.id) }
            if (r.sePoateModifica(o.id)) bt("Modifică", "edit", href = "adauga/${o.id}")
            if (o.storneaza == null && !st) bt("Stornează", "undo") { cereStornare(o) }
            if (r.sePoateSterge(o.id)) bt("Șterge", "delete", "r") { cereStergere(o) }
        }
    }
}

val ORIGINI = listOf(Origine.romania to "România", Origine.ue to "UE", Origine.afaraUE to "Afara UE")

class AdaugaEcran(private val id: Int, /** S-a ajuns aici din Verificare, deci acolo se și întoarce. */ private val dinVerificare: Boolean = false) : Ecran() {
    override val cuRenunta get() = true
    private val primita = S.dinPrimita?.takeIf { it.third == id }.also { S.dinPrimita = null }
    private val veche = if (id > 0) S.evidenta?.registru?.cu(id)?.takeIf { S.evidenta!!.registru.sePoateModifica(id) } else null
    private var plata = if (veche != null) !veche.fel.esteIncasare else S.felNou == true
    private var suma = veche?.suma?.text ?: ""
    private var document = veche?.document ?: ""
    private var explicatie = veche?.explicatie ?: ""
    private var data = veche?.data ?: S.azi
    private var mod = veche?.mod ?: Mod.banca
    private var esteVenit = veche?.fel != FelOperatiune.IncasareNeimpozabila
    private var categorie = if (veche == null) Categorie.servicii else veche.categorie ?: Categorie.altele
    /** Aleasă de om, deci o înlocuiește pe cea pusă la extras. */ private var categorieAleasa = false
    private val deducere = (veche?.fel as? FelOperatiune.Cheltuiala)?.deducere
    private var procent = (deducere as? Deducere.ParteActivitate)?.procent ?: 100
    private var autoExclusiv = categorie == Categorie.auto && deducere == Deducere.Integral
    private var luni = S.evidenta?.mijloaceFixe?.firstOrNull { it.operatiune == id && id > 0 }?.luni ?: 36
    private var origine = veche?.origine ?: Origine.romania
    private var fisier: Blob? = null
    private var citeste = false
    private var citit = false
    private var cuvinte = emptyList<String>(); private var desen = 0; private var vechiDoc: Blob? = null; private var cerutDoc = false
    private var curs: String? = null
    /** Suma de pe factură, în moneda ei. */
    private var valuta: Pair<Bani, String>? = veche?.valuta?.takeIf { it.eBuna }?.let { it.suma to it.moneda }
    /** Data facturii din străinătate, scrisă de om sau citită din document; până atunci o dă motorul. */
    private var dataFactura: Zi? = null
    private val ziuaFacturii get() = dataFactura ?: FacturaStraina.dataFacturii(veche, data)
    /** Data propusă e cea a facturii, nu a plății: omul trebuie să o verifice. */ private var dataDeVerificat: Zi? = null
    private var dataAtinsa = false; private var dataScrisa = false; private var dataFacturiiScrisa = false
    /** Cursul pentru D301 și pentru ce a fost căutat. Cât nu s-a schimbat nimic la o plată veche, nu se caută altul. */
    private var cursD301: CursBNR? = null; private var cautat = deCautat()
    private fun deCautat() = valuta?.let { it to FacturaStraina.ziuaCursului(ziuaFacturii, data) }
    /** TVA-ul pus de furnizorul din străinătate, în moneda facturii. */
    private var tva = (if (valuta == null) veche?.tvaFactura else veche?.tvaInValuta)?.text ?: ""
    private var tvaAuto = tva
    /** Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu. */
    private var sumaAuto = ""; private var documentAuto = document; private var explicatieAuto = explicatie
    private var dataAuto: Zi? = null; private var origineAuto: Origine? = null; private var categorieAuto: Categorie? = null
    private val bani get() = Bani.citeste(suma) ?: Bani.zero
    private val inapoiLa = if (dinVerificare) "verificare" else "registru/${data.an * 12 + data.luna - 1}"
    /** Documentul ales acum are cumpărătorul cu CNP. */ private var peCNP = false

    override val titlu get() = if (veche != null) (if (plata) "Modifică plata" else "Modifică încasarea") else if (plata) "Plată nouă" else "Încasare nouă"
    override val inapoi get() = if (veche == null) "acasa" else inapoiLa
    /** Tot ce se salvează, pe scurt. Felul unei operațiuni noi se alege cu o apăsare, deci nu e ceva de pierdut. */
    private fun ceScrie() = listOf(if (veche == null) null else plata, if (bani > Bani.zero) bani else suma.trim(), document.trim(), explicatie.trim(), if (dataAtinsa || veche != null) data else null, mod, esteVenit, categorie, procent, autoExclusiv, luni, origine)
    private val laInceput = ceScrie()
    override val schimbat get() = fisier != null || ceScrie() != laInceput || tva != tvaAuto || dataFacturiiScrisa
    override fun ziNoua(veche: Zi, noua: Zi) { if (this.veche == null && !dataAtinsa && data == veche) { data = noua; if (valuta != null) S.lucru.launch { converteste() } } }
    init { primita?.let { (f, b) ->
        plata = true; fisier = b; citit = true; document = f.numar; explicatie = f.nume; documentAuto = document; explicatieAuto = explicatie; dataFactura = Zi.iso(f.emisa)?.takeIf { it <= S.azi }
        if (veche == null) { if (f.moneda == "RON") { suma = f.plata.text; sumaAuto = suma } else { valuta = f.plata to f.moneda; S.lucru.launch { converteste() } } }
    } }
    /** Cu ce a pornit formularul: la asta se întoarce ce a completat aplicația singură dintr-un document înlocuit. */
    private class Inceput(val suma: String, val document: String, val explicatie: String, val dataFactura: Zi?, val origine: Origine, val categorie: Categorie, val valuta: Pair<Bani, String>?)
    private val inceput = Inceput(suma, document, explicatie, dataFactura, origine, categorie, valuta)
    init { S.felNou = null; if (veche == null && primita == null) S.bon?.let { plata = true; proceseaza(it) }; S.bon = null }
    private val gata get() = bani > Bani.zero && document.isNotBlank() && explicatie.isNotBlank() && !citeste


    /** Transformă suma din valută la cursul BNR din ziua plății. Nu atinge o sumă scrisă de om. Apoi ia și cursul pentru D301. */
    private suspend fun converteste() {
        val v = valuta ?: return
        val z = data
        val c = cursBNR(v.second, z)
        if (valuta != v || data != z) return
        if (c != null && (suma.isEmpty() || suma == sumaAuto)) { suma = c.inLei(v.first).text; sumaAuto = suma }
        curs = TexteTVA.conversie(v.first, v.second, c)
        deseneaza()
        cursulFacturii()
    }
    /** dinNou: la salvare se mai încearcă o dată, dacă BNR nu a răspuns. */
    private suspend fun cursulFacturii(dinNou: Boolean = false) {
        val x = deCautat() ?: return
        if (x == cautat && (!dinNou || cursD301?.oficial == true)) return
        val c = if (veche?.valuta?.let { it.suma to it.moneda } == x.first && FacturaStraina.ziuaCursului(veche.ziuaFacturii, veche.data) == x.second) null else cursBNR(x.first.second, x.second)
        if (deCautat() == x) { cursD301 = c; cautat = x; deseneaza() }
    }
    private val dinAfara get() = plata && origine != Origine.romania
    /** Serviciu din străinătate. La produse nu se cere TVA-ul și data facturii, dar suma în moneda ei se ține minte: după ea se vede dacă factura e pusă a doua oară. */
    private val strain get() = dinAfara && !categorie.eProdus
    /** Ce se ține minte din factură: valuta, TVA-ul în lei și ce trebuie să afle omul. */
    private fun factura(suma: Bani = bani) = FacturaStraina.din(suma, valuta?.first, valuta?.second ?: "RON", cursD301.takeIf { cautat == deCautat() }, Bani.citeste(tva), FacturaStraina.ziuaCursului(ziuaFacturii, data), veche)
    private val avertisment get() = if (strain && valuta != null && cautat == deCautat()) factura().avertisment else null
    private fun proceseaza(f: File) {
        citeste = true; deseneaza()
        S.lucru.launch {
            try {
                val x = window.asDynamic().tincontPregateste(f).unsafeCast<Promise<dynamic>>().await()
                // Dacă nu se poate folosi, rămâne cel dinainte, cu ce s-a citit din el.
                if (x.unsafeCast<Blob>().size.toDouble() > 5_000_000) throw EroareCuMesaj("Documentul are peste 5 MB. Micșorează PDF-ul sau alege o poză a lui.")
                fisier = x.unsafeCast<Blob>(); desen++; cuvinte = emptyList(); citit = false; peCNP = false
                deseneaza()
                val b = try { citesteBon(fisier!!) } catch (e: Throwable) { console.error(e); BonCitit() }
                peCNP = b.peCNP
                val tvaVazut = b.tva?.takeIf { (b.origine ?: origine) != Origine.romania }?.text
                citit = b.total != null; cuvinte = listOfNotNull(tvaVazut, tvaVazut?.replace(".", "")?.replace(",", "."), b.numar, b.total?.text, b.total?.text?.replace(".", ""), b.total?.text?.replace(".", "")?.replace(",", "."), b.furnizor, b.data?.let { "${"${it.zi}".padStart(2, '0')}.${"${it.luna}".padStart(2, '0')}.${it.an}" }); desen++
                // Ce a venit singur din documentul dinainte pleacă odată cu el, și când cel nou nu are așa ceva. Ce ai scris tu rămâne.
                val i = inceput
                if (explicatie.isEmpty() || explicatie == explicatieAuto) { explicatie = b.furnizor ?: i.explicatie; explicatieAuto = explicatie }
                if (document.isEmpty() || document == documentAuto) { document = b.numar ?: i.document; documentAuto = document }
                // La modificare păstrăm data deja verificată.
                if (veche == null && !dataScrisa) { val z = (b.platita ?: b.data)?.takeIf { it <= S.azi }
                    if (z != null) { data = z; dataAtinsa = true } else if (data == dataAuto) { data = S.azi; dataAtinsa = false }
                    dataDeVerificat = z?.takeIf { b.ziuaPlatiiLipseste }; dataAuto = z }
                if (!dataFacturiiScrisa && veche?.dataFactura == null) dataFactura = b.data?.takeIf { it <= S.azi } ?: i.dataFactura
                val o = b.origine
                if (o != null) { origine = o; origineAuto = o; if (categorie == Categorie.servicii && !categorieAleasa) { categorie = Categorie.software; categorieAuto = categorie } }
                else { if (origine == origineAuto) origine = i.origine; if (categorie == categorieAuto) categorie = i.categorie; origineAuto = null; categorieAuto = null }
                // La modificare, un document fără total nu schimbă moneda. TVA-ul pus deja rămâne dacă moneda e aceeași și documentul nu are rândul.
                val moneda = valuta?.second; val ramane = veche != null && (b.total == null || moneda == b.moneda.takeIf { it != "RON" }); citeste = false
                if (veche == null || b.total != null) { valuta = if (b.total == null) i.valuta else null; curs = null; if (suma == sumaAuto) { suma = if (b.total == null) i.suma else ""; sumaAuto = suma } }
                if (tva.isEmpty() || tva == tvaAuto) { val x = b.tva?.text ?: if (ramane) tva else ""; tvaAuto = x; tva = x }
                b.total?.let { t -> if (b.moneda == "RON") { if (suma.isEmpty() || suma == sumaAuto) { suma = t.text; sumaAuto = t.text } } else valuta = t to b.moneda }
                if (valuta != null && (veche == null || b.total != null)) { deseneaza(); converteste() }
            } catch (e: Throwable) { S.eroare = if (e is EroareCuMesaj) e.message else "Documentul nu poate fi deschis. Alege un PDF fără parolă sau o poză JPG ori PNG, de cel mult 30 MB." } finally { citeste = false; deseneaza() }
        }
    }
    private fun salveaza(maiAdaug: Boolean = false) {
        try { DataRefuzata.verifica() } catch (e: EroareCuMesaj) { S.eroare = e.mesaj; deseneaza(); return }
        val e = S.evidenta!!; val d = potrivita(e); val o = d?.operatiune
        // La modificare sunt deja două; dacă ajung la fel, omul spune dacă sunt chiar două, altfel una s-ar șterge singură ca o copie.
        if (veche != null) { if (d?.fel != Dublura.Fel.identica || listOf(veche.id, o!!.id).any { e.eVerificat("copie-$it") }) scrie(false) else S.dialog = Dialog(d.titlu, d.textLaModificare, inchide = "Înapoi", drumuri = listOf(d.butonDoua to { scrie(false, doua = true) })); return }
        when (d?.fel) {
            // Banii au venit sau au plecat deja prin extras: primesc factura, nu se mai pun o dată.
            Dublura.Fel.dinExtras -> eDinExtras(d, maiAdaug)
            Dublura.Fel.identica, Dublura.Fel.altaZi -> { val alta = d.fel == Dublura.Fel.altaZi
                // Ziua din bancă e cea bună, oricare ar fi cea de pe document. Dacă pe el scrie doar data facturii, nici atunci nu se știe că e ziua plății.
                val doarFactura = o!!.sursa != null || plata && dataDeVerificat == data
                // Pe aceeași zi nu e nimic de mutat: numele scris e altul.
                val muta = if (alta && o.data != data && o.sursa == null) d.butonMuta(data) to { mutaPe(o) } else null
                val pune = if (plata && fisier != null && o.id !in S.documente && (doarFactura || o.data == data)) Dublura.BUTON_PUNE to { puneDocumentul(o) } else null
                val arata = "Arată-mi-o" to { gataEcran(fisa(o)) }
                // A doua rată a aceleiași facturi poate fi venită deja prin extras: se întreabă și de ea.
                val eAlta = if (alta) d.butonAlta to { val b = dinExtras(e); if (b != null) eDinExtras(b, maiAdaug, true) else scrie(maiAdaug, true) } else null
                S.dialog = Dialog(d.titlu, d.text, inchide = "Înapoi", drumuri = if (doarFactura) listOfNotNull(pune, arata, muta, eAlta) else listOfNotNull(pune, muta, arata, eAlta)) }
            else -> scrie(maiAdaug)
        }
    }
    /** [alta]: omul a spus deja că nu e cea cu același număr. */
    private fun eDinExtras(d: Dublura, maiAdaug: Boolean, alta: Boolean = false) { val o = d.operatiune; S.dialog = Dialog(d.titlu, d.text, inchide = "Înapoi", drumuri = listOf(Dublura.BUTON_PUNE to { puneFactura(o, alta) }, "Arată-mi-o" to { gataEcran(fisa(o)) }, d.butonAlta to { scrie(maiAdaug, alta, altaDecat = o.id) })) }
    /** Operațiunea adusă din extras ia numărul, numele și documentul. Ziua și suma din bancă rămân. Categoria se schimbă doar dacă omul a ales acum alta. */
    private fun puneFactura(o: Operatiune, altaPlata: Boolean = false) = cuLuna(o.data, if (plata) "Plata e într-o lună închisă" else "Încasarea e într-o lună închisă", "Deschide luna și pune factura") { inainte ->
        if (strain && tva.isNotBlank() && Bani.citeste(tva) == null) throw EroareCuMesaj(TexteTVA.TVA_GRESIT); if (dinAfara) cursulFacturii(true)
        val f301 = if (dinAfara) factura(o.suma) else null; val tva301 = f301?.tvaFactura.takeIf { strain }; val zf = if (strain) ziuaFacturii else null; val or = if (plata) origine else Origine.romania; val alta = plata && (categorieAleasa || o.categorie == null || o.categorie == Categorie.altele)
        S.schimba { v -> val x = inainte(v)
            (if (alta) x.modificaPlata(o.id, o.data, document.trim(), explicatie.trim(), o.suma, o.mod, categorie, if (categorie.cereProcent) procent else 100, autoExclusiv, or, luni, f301?.valuta, tva301, zf)
            else x.puneFactura(o.id, document.trim(), explicatie.trim(), or, f301?.valuta, tva301, zf)).let { if (altaPlata) it.altaPlata(o.id) else it } }
        if (trimite(o.id) && plata) folosita()
        if (S.eroare == null) S.spune("Factura e pusă la ${if (plata) "plata" else "încasarea"} din ${o.data.text}")
        gataEcran(fisa(o))
    }
    /** Plata e deja în registru, cu numărul ei, și îi lipsește doar documentul. Se pune și dacă luna e închisă. */
    private fun puneDocumentul(o: Operatiune) = S.fa { if (trimite(o.id, "Documentul nu s-a atașat la plată.")) { folosita(); S.spune("Factura e pusă la plata din ${o.data.text}") }; gataEcran(fisa(o)) }
    /** Plata era deja în registru, cu altă zi: se mută ea, primește documentul dacă nu are, apoi i se deschide fișa. */
    private fun mutaPe(o: Operatiune) { val z = data
        mutaZiua(o.id, z) { val are = o.id in S.documente
            if ((are || trimite(o.id, "Plata s-a mutat pe ${z.text}, dar documentul nu s-a atașat.")) && plata) folosita()
            if (S.eroare == null) S.spune("Am mutat-o pe ${z.text}" + if (!are && o.id in S.documente) ", cu documentul atașat" else "")
            gataEcran(fisa(o.copy(data = z)))
        }
    }
    /** Pune documentul la plata deja salvată. false dacă nu a mers; omul află de ce. */
    private suspend fun trimite(nou: Int, necaz: String = "Plata a fost salvată în registru, dar documentul nu."): Boolean { val f = fisier; if (!plata || f == null) return true
        return try { S.trimiteDocument(nou, f); true } catch (e: Throwable) { if (e is Refuz && e.cod == 401) throw e; S.eroare = "$necaz ${e.mesaj} Îl poți atașa din nou din Registru."; false } }
    private suspend fun folosita() { primita?.let { (f) -> try { Server.cere("POST", "/primite/${f.id}", corp("stare" to "folosita")) } catch (_: Throwable) { /* Plata e salvată; semnul se pune la următoarea deschidere a facturii. */ } } }
    private val pusa = Pusa()
    private fun scrie(maiAdaug: Boolean, /** Cea despre care omul tocmai a spus că e altă plată. */ alta: Boolean = false, /** Cele două la fel sunt chiar două. */ doua: Boolean = false, /** Operațiunea din extras despre care a spus că e alta. */ altaDecat: Int? = null) = cuLuna(data, if (plata) "Plata e într-o lună închisă" else "Încasarea e într-o lună închisă", "Deschide luna și salvează") { inainte ->
        val p = if (categorie.cereProcent) procent else 100
        var nou = veche?.id ?: 0
        if (strain && tva.isNotBlank() && Bani.citeste(tva) == null) throw EroareCuMesaj(TexteTVA.TVA_GRESIT)
        val vazut = avertisment; if (dinAfara) cursulFacturii(true)
        val f301 = if (dinAfara) factura() else null; val tva301 = f301?.tvaFactura.takeIf { strain }; val zf = if (strain) ziuaFacturii else null
        S.schimba { v -> val x = inainte(v)
            fun schimba(id: Int) = if (plata) x.modificaPlata(id, data, document.trim(), explicatie.trim(), bani, mod, categorie, p, autoExclusiv, origine, luni, f301?.valuta, tva301, zf) else x.modificaIncasare(id, data, document.trim(), explicatie.trim(), bani, mod, esteVenit)
            if (veche != null) schimba(veche.id).let { if (doua) it.suntDoua(veche.id) else it }
            // Prima încercare a ajuns în cont, dar răspunsul s-a pierdut: se schimbă aceea, nu se pune încă una.
            else pusa.pune(x) { y -> (if (plata) y.plata(data, document.trim(), explicatie.trim(), bani, mod, categorie, p, autoExclusiv, origine, luni, valuta = f301?.valuta, tvaFactura = tva301, dataFactura = zf) else y.incasare(data, document.trim(), explicatie.trim(), bani, mod, esteVenit)).let { (r, i) -> (if (alta) r.altaPlata(i) else r).let { if (altaDecat != null) it.altaDecatInExtras(altaDecat, i) else it } to i } } ?: schimba(pusa.id)
        }
        if (veche == null) nou = pusa.id
        val bun = trimite(nou); if (bun && plata) folosita()
        if (bun) S.spune(listOfNotNull("Salvat în cont", avertisment.takeIf { it != vazut }).joinToString(". "))
        if (maiAdaug && S.eroare == null) { S.felNou = plata; gataEcran("adauga/0") } else if (dinVerificare) gataEcran("verificare") else { S.salvata = nou; gataEcran("registru/${data.an * 12 + data.luna - 1}") }
    }

    private fun Fel.campuriStrain() { if (!strain) return
        campData(TexteTVA.DATA_FACTURII, ziuaFacturii, S.azi) { dataFactura = it; dataFacturiiScrisa = true; S.lucru.launch { cursulFacturii() } }.atribute["class"] = if (pc) "camp" else "camp lat2c"
        div("cu-sub") { campBani(TexteTVA.campTVA(valuta?.second), tva) { tva = it }; t("small", null, TexteTVA.SUB_TVA) } }
    /** Câmpul sumei și, lipit de el, avertismentul că nu se potrivește cu factura. */
    private fun Fel.cuAvertisment(f: Fel.() -> Unit) = div("sub-suma lat2c") { f(); avertisment?.takeIf { it == TexteTVA.NU_SEAMANA }?.let { div("atent", "role" to "status") { simbol("warning"); t("span", null, it) } } }
    private fun Fel.cuCNP() { if (plata && peCNP) div("atent cnp", "role" to "status") { simbol("warning"); t("span", null, "Factura e pe CNP, nu pe activitate. Cere-i furnizorului una cu CUI-ul tău.".faraRupere) } }
    private fun Fel.campZi() = campData(if (plata) "Data plății" else "Data", data, S.azi) { data = it; dataScrisa = true; dataAtinsa = true; if (valuta != null) S.lucru.launch { converteste() } }
    private fun dublura(e: Evidenta) = e.registru.dublura(plata, document, explicatie, bani, data, veche?.id, valuta.takeIf { dinAfara })
    /** Banii sunt deja în registru, din extras, și își așteaptă factura. */
    private fun dinExtras(e: Evidenta) = if (veche == null && mod == Mod.banca && bani > Bani.zero && (plata || esteVenit)) e.registru.dinExtras(explicatie, bani, data, if (dinAfara) factura().valuta else null, plata) { it in S.documente } else null
    /** O altă tranșă a aceleiași facturi e doar de știut, deci nu ascunde banii veniți prin extras. */
    private fun potrivita(e: Evidenta): Dublura? { val d = dublura(e); return if (d == null || d.fel == Dublura.Fel.altaSuma) dinExtras(e) ?: d else d }
    private fun Fel.note(venit: String, dublura: Dublura?) { for (x in listOfNotNull(if (!plata) venit else null, if (primita != null && veche == null) "La Data plății pune ziua în care ai plătit factura." else if (plata && dataDeVerificat == data) TexteTVA.ZIUA_PLATII else null, avertisment?.takeIf { it != TexteTVA.NU_SEAMANA }, curs ?: if (veche != null && plata) valuta?.let { (s, m) -> TexteTVA.peFactura(s, m) } else null, if (veche == null) dublura?.text else dublura?.textLaModificare, if (plata) TexteTVA.nota(origine, categorie, minOf(ziuaFacturii, data), S.azi) else null)) nota(x) }

    // ---- pe calculator
    override val sub get() = if (plata) "Pui factura în dreapta, iar câmpurile se completează singure." else "Intră în registru la data la care ai primit banii."
    override val inapoiPc get() = inapoiLa
    override fun Fel.actiuniPc() { bt("Renunță", href = inapoiLa); if (veche == null) bt("Salvează și mai adaugă", activ = gata) { salveaza(true) }; bt("Salvează", "check", "p", activ = gata) { salveaza() } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!
        if (id > 0 && veche == null) { cart { gol("error_outline", "Operațiunea nu se poate modifica", "Luna este închisă sau operațiunea nu mai există. O lună închisă se deschide din nou din Registru.") }; return }
        val dublura = potrivita(e)
        doua2("lat-mare", {
            cart(null, "formular") {
                segmente(plata, listOf(false to "Încasare", true to "Plată"), "Tip") { plata = it }
                cuCNP()
                div("campuri") {
                    cuAvertisment { campBani("Suma, lei", suma) { suma = it }.atribute["class"] = "camp mare3" }
                    campZi(); campText("Număr", document) { document = it }; campText(if (plata) "Furnizor" else "Client", explicatie) { explicatie = it }
                    if (plata) { alegere("Furnizor din", origine, ORIGINI) { origine = it; origineAuto = null }; alegere("Categorie", categorie, Categorie.entries.map { it to it.nume }) { categorie = it; categorieAleasa = true; categorieAuto = null }; campuriStrain() }
                    div("camp") { t("span", null, if (plata) "Cum ai plătit" else "Cum ai primit banii"); segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it } }
                }
                catePentruActivitate(e)
                if (!plata) comutator("Este venit din activitate", esteVenit) { esteVenit = it }
                note("Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.", dublura)
            }
            if (plata) efect(e)
            if (veche != null) div("rand2b") { nota("După ce închizi luna, corectezi prin stornare sau o deschizi din nou din Registru."); bt("Șterge operațiunea", "delete", "r") { confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge") { S.fa { S.sterge(veche.id); gataEcran(inapoiLa) } } } }
        }, {
            val f = facturaPotrivita
            if (f != null) cart(null, "sfat") { t("h2", null, "Pare plata facturii ${f.document}"); t("p", null, "${f.client}, aceeași sumă. Dacă o treci din factură, ea rămâne plătită, iar banii intră o singură dată."); bt("Deschide factura", "description", "s", if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}") }
            else if (!plata) cart(null, "sfat") { t("h2", null, "Încasarea vine dintr-o factură?"); t("p", null, "Din factura ei o treci cu o apăsare: numărul, clientul și suma sunt deja acolo, iar factura rămâne plătită."); bt("Vezi facturile neplătite", "description", "s", "facturi") }
            else e("section", "masa") {
                val f = fisier; val v = vechiDoc
                if (f == null && veche != null && veche.id in S.documente && !cerutDoc) { cerutDoc = true; S.lucru.launch { try { vechiDoc = S.document(veche.id); desen++; deseneaza() } catch (_: Throwable) { } } }
                if (citeste) div("asteapta") { div("roata"); t("span", null, "Citesc documentul…") }
                if (f == null && v == null) zona("Trage aici factura sau bonul", "PDF sau poză. Se citește în browserul tău, iar câmpurile se completează singure.", "Alege factura sau bonul", "application/pdf,image/*", "inalta", ::proceseaza)
                else {
                    div("unelte") { simbol("description"); t("b", null, if (f == null) "Documentul atașat" else if (citeste) "Document nou" else if (citit) "Citit. Verifică datele." else "Nu am putut citi suma, scrie-o tu."); e("label", "bt s fisier2") { simbol("upload_file"); t("span", null, "Altul"); e("input", null, "type" to "file", "accept" to "application/pdf,image/*", "aria-label" to "Alege alt document") { la("change") { val i = it.target as HTMLInputElement; i.files?.item(0)?.let(::proceseaza); i.value = "" } } } }
                    foaie((f ?: v)!!, "d$desen", if (f != null) cuvinte else emptyList()); if (f != null && cuvinte.isNotEmpty()) t("p", "subfoaie", "Galben: ce a citit ȚinCont singur. Verifică înainte să salvezi.")
                }
            }
        })
    }
    /** La normă taxele nu depind de cheltuieli, deci nu se cere cât e pentru activitate. */
    private fun Fel.catePentruActivitate(e: Evidenta) { if (!plata || e.regim(data.an) == Regim.norma) return
        if (categorie.cereProcent) pas("Pentru activitate: $procent%", procent, 0..100, 5) { procent = it }
        if (categorie == Categorie.auto) comutator("Doar pentru activitate, cu foi de parcurs", autoExclusiv) { autoExclusiv = it }
        if (categorie == Categorie.echipament && bani >= Praguri.mijlocFix) pas("Amortizare: ${numarat(luni, "o lună", "luni")}", luni, 12..240, 12) { luni = it } }
    /** O factură neplătită cu exact suma scrisă. */
    private val facturaPotrivita get() = if (plata || veche != null || bani <= Bani.zero) null else S.deIncasat.firstOrNull { it.inLei && it.dinRegistru == null && it.rest == bani }
    /** Cât se scade și cu cât scad taxele anului, înainte de a salva. */
    private fun Fel.efect(e: Evidenta) {
        if (e.regim(data.an) == Regim.norma) { cart(null, "efect") { e("span", "patrat gri") { simbol("info") }; div { t("b", null, "La normă, cheltuielile nu scad taxele"); t("p", null, "Taxele se plătesc din normă. Plata rămâne în registru, cu documentul ei.") } }; return }
        val dedus = when (val x = categorie.fel(bani, procent, autoExclusiv)) { FelOperatiune.PlataNedeductibila -> Bani.zero; is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> bani; Deducere.AutoMixt -> bani.procent(50); is Deducere.ParteActivitate -> bani.procent(y.procent); Deducere.ProtocolLimitat -> null }; else -> null }
        val castig = if (veche == null && dedus != null && dedus > Bani.zero) e.taxe(data.an)?.let { a -> taxeleCu(e, data.an, dedus)?.let { a.total - it } } else null
        cart(null, "efect") { e("span", "patrat " + if (dedus == Bani.zero) "gri" else "verde") { simbol(if (dedus == Bani.zero) "info" else "check_circle") }
            div { t("b", null, if (bani <= Bani.zero) "Cât se scade" else if (dedus == null) "Se scade în limita de protocol" else if (dedus == Bani.zero) "Nu se scade acum" else "Se scad ${dedus.text} lei"); t("p", null, categorie.explicatie(bani)) }
            if (castig != null && castig > Bani.zero) div("dr") { t("small", null, "Taxe mai mici cu circa"); sumaMare(castig, "m24") } }
    }

    // ---- pe telefon
    override val areJos get() = !(id > 0 && veche == null)
    override fun Fel.jos() { bt(if (S.lucreaza) "Lucrez…" else if (plata) "Salvează plata" else "Salvează încasarea", "check", "p lat", activ = gata) { salveaza() } }
    override fun Fel.continut() {
        val e = S.evidenta!!
        if (id > 0 && veche == null) { cart { gol("error_outline", "Operațiunea nu se poate modifica", "Luna este închisă sau operațiunea nu mai există. O lună închisă se deschide din nou din Registru.") }; return }
        val dublura = potrivita(e)
        segmente(plata, listOf(false to "Încasare", true to "Plată"), "Tip") { plata = it }
        if (plata) { val are = fisier != null || veche != null && veche.id in S.documente
            if (citeste) div("bon3") { div("roata"); div { t("b", null, "Citesc documentul…"); t("span", null, "Durează câteva secunde") } }
            else if (are) div("bon3") { e("span", "patrat") { simbol("description") }; div { t("b", null, if (fisier == null) "Document atașat" else if (citit) "Document atașat și citit" else "Document atașat"); t("span", null, if (fisier == null) "Rămâne la plata aceasta" else if (citit) "Verifică datele de mai jos" else "Nu am putut citi suma, scrie-o tu") }; bFisier("Schimbă", "refresh", "s", "application/pdf,image/*", f = ::proceseaza) }
            else div("butoane3") { bFisier("Fotografiază bonul", "photo_camera", "o", "image/*", true, ::proceseaza); bFisier("Alege factura", "upload_file", "s", "application/pdf,image/*", f = ::proceseaza) } }
        cuCNP()
        cuAvertisment { campSuma(suma) { suma = it } }
        facturaPotrivita?.let { f -> e("a", "bon3", "href" to if (f.id.startsWith("tc-")) "#/doc/${f.id.removePrefix("tc-")}" else "#/factura/${f.id}") { e("span", "patrat") { simbol("description") }; div { t("b", null, "Pare plata facturii ${f.document}"); t("span", null, "${f.client}, aceeași sumă. Trece-o din factură.") }; simbol("chevron_right") } }
        cart(null, "formular") { div("campuri") {
                campZi(); campText("Număr", document) { document = it }; campText(if (plata) "Furnizor" else "Client", explicatie) { explicatie = it }.atribute["class"] = "camp lat2c"
                if (plata) { alegere("Categorie", categorie, Categorie.entries.map { it to it.nume }) { categorie = it; categorieAleasa = true; categorieAuto = null }.atribute["class"] = "camp lat2c"; alegere("Furnizor din", origine, ORIGINI) { origine = it; origineAuto = null }.atribute["class"] = "camp lat2c"; campuriStrain() } }
            catePentruActivitate(e)
            if (!plata) comutator("Este venit din activitate", esteVenit) { esteVenit = it } }
        segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it }
        if (plata) efect(e)
        note("Oprește „Este venit” pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.", dublura)
        if (veche != null) { bt("Șterge operațiunea", "delete", "r") { confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge") { S.fa { S.sterge(veche.id); gataEcran(inapoiLa) } } }; nota("După ce închizi luna, corectezi prin stornare sau o deschizi din nou din Registru.") }
    }
}
