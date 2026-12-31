package web

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.dom.*
import org.w3c.files.Blob
import org.w3c.files.File
import ro.evidentapfa.core.*
import kotlin.js.Promise

fun termeneViitoare(e: Evidenta) = (e.termene(S.azi.an - 1) + e.termene(S.azi.an)).filter { it.data >= S.azi }.sortedBy { it.data }

fun Fel.randTermen(t: Termen, gata: Boolean) = e("a", "termen", "href" to "#/termen/${t.cheie}") {
    val zile = t.data.numar - S.azi.numar
    div("zi" + if (zile <= 14 && !gata) " aproape" else "") { t("b", null, "${t.data.zi}"); t("span", null, t.data.lunaScurta) }
    div("text") {
        t("b", null, t.fel.titlu)
        t("span", if (gata) "facut" else null, if (gata) "Făcut" else t.fel.detaliu + when { zile < 0 -> ". Termen trecut."; zile == 0 -> ". Azi."; zile == 1 -> ". Mâine."; zile <= 14 -> ". Peste $zile zile."; else -> "." })
    }
    simbol(if (gata) "check_circle" else "chevron_right", if (gata) "s facut" else "s sters")
}

class AcasaEcran : Ecran() {
    override val titlu = "Acasă"
    private fun Fel.banda(b: Bani, l: String, c: String) = div("banda $c") { sumaMare(b, c); t("span", null, l) }
    private fun Fel.anunt(ruta: String, t: String, s: String, i: String) = e("a", "anunt", "href" to "#/$ruta") { simbol(i); div("text") { t("b", null, t); t("span", null, s) }; simbol("chevron_right", "s mic") }
    override fun Fel.continut() {
        val e = S.evidenta!!
        val s = e.situatie(S.an)
        val t = e.taxe(S.an)
        div("bani") {
            div("banda sus") { t("h1", null, "${e.nume}, ${S.an}"); e("a", "rotund", "href" to "#/setari", "aria-label" to "Setări", "title" to "Setări") { simbol("settings") } }
            if (e.profil.regim == Regim.real) {
                val taxe = t?.total ?: Bani.zero
                val r = s.venitNet - taxe
                banda(r, if (r < Bani.zero) "minus după taxe" else "îți rămân după taxe", "ramas"); banda(taxe, "pui deoparte pentru taxe", "taxe"); banda(s.cheltuieliDeductibile, "cheltuieli deductibile", "cheltuieli"); banda(s.venitBrut, "încasați de firmă în ${S.an}", "incasat")
                t("p", "subsol", e.textIncasari(S.an))
            } else {
                // Curs mediu estimat, până când BNR publică media anului.
                val parte = s.venitBrut.valoare.toDouble() / Bani.lei(130_000).valoare
                banda(s.venitBrut, "încasați în ${S.an}", "ramas")
                div("banda plafon") { e("progress", null, "max" to "1", "value" to "${parte.coerceIn(0.0, 1.0)}", "aria-label" to "Plafonul de 25.000 euro"); t("p", null, "${kotlin.math.round(parte * 100).toInt()}% din plafonul de 25.000 euro, la un curs estimat de 5,20. Peste el treci la sistem real anul următor.") }
                if (t != null) randSuma("Taxe pe an, estimate", "${t.total.text} lei", tare = true) else nota("Adaugă norma pe ${S.an} din Setări ca să vezi taxele.")
                t("p", "subsol", e.textIncasari(S.an))
            }
        }
        div("langa") {
            S.cont!!.let { x -> Abonare.anunt(S.abonare, x.anual, x.seOpreste, ramas(if (S.abonare == StareAbonament.proba) x.seTaxeaza else x.accesPana), candva(x.seTaxeaza)) }?.let { (t, d) -> anunt("abonament", t, d, "hourglass_top") }
            S.noiOblio?.let { i -> anunt("oblio", if (i.noi.size == 1) "O încasare nouă în Oblio" else "Încasări noi în Oblio: ${i.noi.size}", "${i.noi.totalDe { it.suma }.text} lei. Verifică și adaugă.", "download") }
            if (S.facturi != null || S.facturare?.gata == true) S.deIncasat.let { l ->
                val x = l.filter { it.dinRegistru == null }.maxByOrNull { it.intarziere(S.azi) }?.takeIf { it.intarziere(S.azi) > 0 }
                anunt("facturi", if (l.isEmpty()) "Facturile tale" else "De încasat: ${FacturaDeIncasat.totalLei(l).text} lei", if (x != null) "${x.client} întârzie ${zile(x.intarziere(S.azi))}" else if (l.isEmpty()) "Toate sunt plătite. Emite una nouă." else if (l.size == 1) "O factură neplătită încă" else "${l.size} facturi neplătite încă", "description")
            }
            if (e.registru.operatiuni.isEmpty()) e("section") {
                t("h2", null, "Începe de aici")
                anunt("extras", "Importă extrasul bancar", "Din internet banking, în format CSV, XML sau MT940.", "account_balance"); anunt("oblio", "Adu încasările din Oblio", "Legi contul o singură dată.", "download"); anunt("adauga/0", "Adaugă o încasare sau o plată", "Sau alege un bon ori o factură și se completează singură.", "add")
            }
            deFacut(e)
            e("section") {
                t("h2", null, "Urmează")
                for (x in termeneViitoare(e).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }.take(3)) randTermen(x, false)
            }
        }
    }

    // ---- pe calculator
    override val sub get() = "${ziuaSaptamanii(S.azi)}, ${S.azi.text}"
    /** Nimic în registru și nicio factură: urarea și cele trei porniri, fără titlu deasupra. */
    val primaZi get() = S.evidenta?.registru?.operatiuni?.isEmpty() == true && S.netrimise.isEmpty() && S.deIncasat.isEmpty()
    private var luna: Int? = null
    override fun Fel.actiuniPc() { segmente(S.an, listOf(S.azi.an - 1, S.azi.an).map { it to "$it" }, "Anul") { S.an = it; luna = null } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val s = e.situatie(S.an); val x = e.taxe(S.an); val taxe = x?.total ?: Bani.zero
        if (primaZi) { primaZi(e); return }
        anunturi(faraFacturi = true)
        val real = e.profil.regim == Regim.real; val brut = s.venitBrut; val ramas = (if (real) s.venitNet else brut) - taxe
        fun la100(b: Bani) = if (brut <= Bani.zero) "" else "${(kotlin.math.round(b.valoare.toDouble() / brut.valoare * 1000) / 10).toString().replace('.', ',')}%"
        fun Fel.parte(b: Bani, l: String, c: String) = div("parte $c", "style" to "flex-grow:${maxOf(1.0, b.valoare.toDouble() / 100)}") { t("span", null, la100(b)); div { sumaMare(b, c); t("b", null, l) } }
        e("section", "impartit") {
            div { sumaMare(brut, "m40"); t("b", null, "încasați de firmă în ${S.an}"); t("span", null, e.textIncasari(S.an)) }
            div { parte(ramas, if (ramas < Bani.zero) "minus după taxe" else "îți rămân după taxe", "ramas"); parte(taxe, if (x == null) "taxe, după ce adaugi norma din Setări" else "pui deoparte pentru taxe", "taxe"); if (real) parte(s.cheltuieliDeductibile, "cheltuieli deductibile", "cheltuieli") }
        }
        doua2("lat-mic egale", { peLuni(e) }, { cart("De făcut", "lista2", { val n = cateDeFacut(e); if (n > 0) et("$n", "o") }) { deFacut(e, true); if (cateDeFacut(e) == 0) t("p", "liniste", "Nimic acum. Totul e la zi.") } })
        div("trei2") {
            cart("Cât mai e până la praguri") { div("praguri") {
                for (y in e.praguriTaxe(S.an)) prag(y.titlu, y.parte, y.procent, y.detaliu)
                val p = brut.valoare.toDouble() / Praguri.tva.valoare; prag("Prag TVA", p, "${kotlin.math.round(p * 100).toInt()}%", "${brut.lei} din ${Praguri.tva.lei} lei încasați")
                if (!real) { val n = brut.valoare.toDouble() / Bani.lei(130_000).valoare; prag("Plafon normă, 25.000 euro", n, "${kotlin.math.round(n * 100).toInt()}%", "La un curs estimat de 5,20. Peste el treci la sistem real anul următor.") }
            } }
            if (S.facturi != null || S.facturare?.gata == true) S.deIncasat.filter { it.dinRegistru == null }.sortedByDescending { it.intarziere(S.azi) }.let { l -> cart("Cine îți e dator", null, { e("a", "leg", "href" to "#/facturi") { +"Toate" } }) {
                if (l.isEmpty()) t("p", "liniste", "Toate facturile sunt plătite.") else {
                    tabel("Facturi de încasat", listOf(Col("Client", 47), Col("Scadentă", 27), Col("Lei", 26, true))) { for (y in l.take(4)) { val h = if (y.id.startsWith("tc-")) "doc/${y.id.removePrefix("tc-")}" else "factura/${y.id}"; val z = y.intarziere(S.azi); rd(y.id, apasa = { du(h) }) { nume(y.client, y.document, h); cel { if (z > 0) et(zile(z), "o") else et(y.scadenta?.let(::scurta) ?: "fără dată") }; cd(y.sumaText(), "g") } } }
                    div("total2") { t("span", null, if (l.size > 4) "De încasat, din ${l.size} facturi" else "De încasat"); t("b", "nr2", FacturaDeIncasat.totalLei(l).text) }
                }
            } } else cart("Facturile tale") { div("invitatie") { t("p", null, "Fă facturile de aici: încasările intră singure în registru, iar tu vezi cine nu a plătit."); bt("Pornește facturarea", "note_add", "p", "facturi") } }
            cart("Urmează", "lista2", { e("a", "leg", "href" to "#/termene") { +"Toate" } }) { for (y in termeneViitoare(e).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }.take(3)) randTermen(y, false) }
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
        anunturi(faraFacturi = true)
        e("section", "salut") { div { t("h1", null, "Bine ai venit, ${e.nume}"); t("p", null, "Pune prima încasare și vezi pe loc cât îți rămâne și cât pui deoparte pentru taxe.") }; sumaMare(Bani.zero, "m74") }
        div("trei2 porniri") {
            fun Fel.pornire(i: String, t: String, d: String, b: String, h: String, c: String = "") = cart(null, c) { e("span", "patrat") { simbol(i) }; t("h2", null, t); t("p", null, d); bt(b, href = h) }
            pornire("account_balance", "Pune extrasul bancar", "Din internet banking, în format CSV, XML sau MT940. Recunoaștem singuri aproape tot.", "Alege extrasul", "extras", "oranj"); pornire("note_add", "Fă prima factură", "Clientul se completează singur după CUI.", "Pornește facturarea", "facturi"); pornire("add", "Scrie de mână", "O încasare sau o plată, în câteva secunde.", "Adaugă o operațiune", "adauga/0")
        }
        div("rand2b") { nota("Ai mai lucrat în altă parte? Adu încasările din Oblio sau restaurează o copie, din Setări."); bt("Import din Oblio", "download", "g", "oblio") }
        cart("Urmează", "lista2", { e("a", "leg", "href" to "#/termene") { +"Toate" } }) { for (y in termeneViitoare(e).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }.take(3)) randTermen(y, false) }
    }
    private fun Fel.anunturi(faraFacturi: Boolean) {
        val x = S.cont!!; val a = Abonare.anunt(S.abonare, x.anual, x.seOpreste, ramas(if (S.abonare == StareAbonament.proba) x.seTaxeaza else x.accesPana), candva(x.seTaxeaza)); val o = S.noiOblio
        if (a == null && o == null) return
        div("anunturi") { a?.let { (t, d) -> anunt("abonament", t, d, "hourglass_top") }; o?.let { i -> anunt("oblio", if (i.noi.size == 1) "O încasare nouă în Oblio" else "Încasări noi în Oblio: ${i.noi.size}", "${i.noi.totalDe { it.suma }.text} lei. Verifică și adaugă.", "download") } }
    }
    private fun cateDeFacut(e: Evidenta): Int { val b = e.situatie(S.azi.an).venitBrut; return listOf(S.netrimise.isNotEmpty(), b >= Praguri.tva.procent(80), e.registru.operatiuni.any { it.cereFactura && !e.registru.esteStornata(it.id) && it.id !in S.documente }, S.azi.zi >= 5 && e.lunaDeInchis(S.azi) != null).count { it } }
    /** Ce are de făcut utilizatorul acum, dedus din datele lui. */
    private fun Fel.deFacut(e: Evidenta, faraTitlu: Boolean = false) {
        val azi = S.azi
        val faraFactura = e.registru.operatiuni.count { it.cereFactura && !e.registru.esteStornata(it.id) && it.id !in S.documente }
        val luna = if (azi.zi >= 5) e.lunaDeInchis(azi) else null
        val brut = e.situatie(azi.an).venitBrut
        val tva = brut >= Praguri.tva.procent(80)
        if (S.netrimise.isEmpty() && faraFactura == 0 && luna == null && !tva) return
        fun Fel.rand(id: String, t: String, s: String, i: String, urgent: Boolean, ruta: String = "subiect/$id") = e("a", "termen", "href" to "#/$ruta") { div("zi" + if (urgent) " aproape" else "") { simbol(i) }; div("text") { t("b", null, t); t("span", null, s) }; simbol("chevron_right", "s sters") }
        e("section", if (faraTitlu) "fara" else null) {
            if (!faraTitlu) t("h2", null, "De făcut")
            S.netrimise.firstOrNull()?.let { f -> rand("efactura", if (S.netrimise.size == 1) "Trimite factura ${f.document} în e-Factura" else "Trimite ${S.netrimise.size} facturi în e-Factura", (if (f.termen < azi) "Termenul a trecut pe " else "Până pe ") + "${f.termen.zi} ${f.termen.numeLuna}", "send", f.termen.numar - azi.numar <= 2, if (S.netrimise.size > 1) "facturi" else if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}") }
            if (tva) rand("tva", if (brut >= Praguri.tva) "Ai trecut de plafonul de TVA" else "Te apropii de plafonul de TVA", "${brut.lei} din ${Praguri.tva.lei} lei", "speed", brut >= Praguri.tva)
            if (faraFactura > 0) rand("cheltuieli", if (faraFactura == 1) "O plată nu are factură" else "Plăți fără factură: $faraFactura", "Vezi care sunt. Fără factură nu sunt cheltuială.", "note_add", false, "plati")
            if (luna != null) rand("lunar", "Închide luna ${Zi.luni[luna.second - 1]}", "După ce ai verificat-o, din Registru", "lock", false, if (pc) "registru/${luna.first * 12 + luna.second - 1}" else "subiect/lunar")
        }
    }
}

class RegistruEcran(luna: Int?, private var ales: Int? = null) : Ecran() {
    override val titlu = "Registru"
    private var index = luna ?: (S.azi.an * 12 + S.azi.luna - 1)
    private val an get() = index / 12
    private val l get() = index % 12 + 1
    private var cauta = ""
    override fun Fel.actiuni() {
        val e = S.evidenta!!
        val ops = e.registru.cronologic(an, l)
        e("a", "buton doar-pc", "href" to if (S.acces) "#/extras" else "#/abonament") { simbol("account_balance"); t("span", null, "Extras bancar") }
        if (ops.isNotEmpty()) e("button", "buton doar-pc", "type" to "button") { simbol("picture_as_pdf"); t("span", null, "PDF"); apasa { Export.registru(e, an, l) } }
        meniu("Acțiuni") {
            e("a", null, "href" to if (S.acces) "#/extras" else "#/abonament") { simbol("account_balance"); +"Importă extrasul bancar" }
            e("a", null, "href" to if (S.acces) "#/oblio" else "#/abonament") { simbol("download"); +"Importă din Oblio" }
            e("a", null, "href" to if (S.acces) "#/facturi" else "#/abonament") { simbol("description"); +"Facturi" }
            fun act(i: String, t: String, f: () -> Unit) = e("button", null, "type" to "button") { simbol(i); +t; apasa(f) }
            if (ops.isNotEmpty()) { act("picture_as_pdf", "Registrul lunii (PDF)") { Export.registru(e, an, l) }; act("table_chart", "Exportă luna (CSV)") { Export.csv(e, an, l) } }
            if (!e.registru.esteInchisa(an, l)) { val (a, m) = an to l; act("lock", "Închide luna") { confirma("Închizi luna ${Zi.luni[m - 1]}?", "Nu vei mai putea adăuga, modifica sau șterge operațiuni în ea sau în lunile dinainte. Nu se poate redeschide.", "Închide luna", false) { S.fa { S.schimba { it.inchideLuna(a, m) }; S.spune("Luna este închisă") } } } }
        }
    }
    override fun Fel.continut() {
        val e = S.evidenta!!
        val r = e.registru
        val inchisa = r.esteInchisa(an, l)
        val t = r.totaluri(an, l)
        val ops = r.cronologic(an, l).reversed()
        div("luna") {
            e("button", "rotund", "type" to "button", "aria-label" to "Luna precedentă") { simbol("chevron_left"); apasa { index-- } }
            div { t("b", null, "${Zi.luni[l - 1].replaceFirstChar { it.uppercase() }} $an"); t("small", null, if (inchisa) "lună închisă" else "lună deschisă") }
            e("button", "rotund", "type" to "button", "aria-label" to "Luna următoare") { simbol("chevron_right"); apasa { index++ } }
        }
        div("totaluri") { div("incasari") { t("span", null, "Încasări"); t("b", null, t.incasari.suma.text) }; div { t("span", null, "Plăți"); t("b", null, t.plati.suma.text) } }
        if (ops.isEmpty()) { gol("inbox", "Nimic în această lună", "Adaugă prima încasare sau plată cu butonul Adaugă."); return }
        if (ops.size > 12) div("cauta") { simbol("search"); e("input", null, "type" to "search", "placeholder" to "Caută în lună: nume, document, sumă", "aria-label" to "Caută în lună") { nod.valoare = cauta; la("input") { cauta = (it.target as HTMLInputElement).value } } }
        val c = cauta.trim().simplificat
        val vazute = if (c.isEmpty()) ops else ops.filter { c in it.explicatie.simplificat || c in it.document.simplificat || c in it.suma.text }
        t("p", "subsol", if (inchisa) "Luna e închisă. Corectezi doar prin stornare." else "Apasă pe o operațiune ca să o modifici.")
        if (vazute.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume sau altă sumă.") else div("card operatiuni") { for (o in vazute) rand(o, r) }
    }

    // ---- pe calculator
    private var fel = 0
    override val sub get() = if (S.evidenta!!.registru.esteInchisa(an, l)) "Lună închisă. Corectezi doar prin stornare." else "Lună deschisă. Detaliile apar în dreapta."
    private fun muta(n: Int) { index += n; ales = null; cauta = "" }
    override fun Fel.actiuniPc() {
        val e = S.evidenta!!; val gol = e.registru.cronologic(an, l).isEmpty(); val (a, m) = an to l
        div("luna2") { ib("chevron_left", "Luna precedentă") { muta(-1) }; t("b", null, "${mareLa(Zi.luni[l - 1])} $an"); ib("chevron_right", "Luna următoare") { muta(1) } }
        bt("Extras bancar", "account_balance", href = if (S.acces) "extras" else "abonament"); if (!gol) bt("PDF", "picture_as_pdf") { Export.registru(e, a, m) }
        if (!e.registru.esteInchisa(a, m)) bt("Închide luna", "lock") { inchide(a, m) }
        meniu("Acțiuni") { e("a", null, "href" to if (S.acces) "#/oblio" else "#/abonament") { simbol("download"); +"Importă din Oblio" }; if (!gol) e("button", null, "type" to "button") { simbol("table_chart"); +"Exportă luna (CSV)"; apasa { Export.csv(e, a, m) } } }
    }
    /** Înainte de închidere se vede dacă luna e în regulă. Nimic nu oprește omul, dar știe ce lasă în urmă. */
    private fun inchide(a: Int, m: Int) {
        val r = S.evidenta!!.registru; val fara = r.cronologic(a, m).count { it.cereFactura && !r.esteStornata(it.id) && it.id !in S.documente }; val net = S.netrimise.count { it.emisa.an == a && it.emisa.luna == m }; val ban = r.cronologic(a, m).any { it.sursa?.startsWith("banca:") == true }
        S.dialog = Dialog("Închizi luna ${Zi.luni[m - 1]}?", "Nu vei mai putea adăuga, modifica sau șterge operațiuni în ea sau în lunile dinainte. Nu se poate redeschide.", "Închide luna", inchide = "Mai aștept", da = { S.fa { S.schimba { it.inchideLuna(a, m) }; S.spune("Luna este închisă") } }) {
            e("ul", "verificari") { fun Fel.v(bun: Boolean, t: String) = e("li", if (bun) "bine" else "rau") { simbol(if (bun) "check_circle" else "warning"); t("span", null, t) }
                v(fara == 0, if (fara == 0) "Fiecare plată are factură" else if (fara == 1) "O plată nu are factură" else "$fara plăți nu au factură"); v(net == 0, if (net == 0) "Nicio factură netrimisă în SPV" else if (net == 1) "O factură nu e trimisă în SPV" else "$net facturi nu sunt trimise în SPV"); v(ban, if (ban) "Extrasul bancar e adus" else "Nu ai adus extrasul bancar pe luna asta") }
        }
    }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val r = e.registru; val tt = r.totaluri(an, l); val ops = r.cronologic(an, l).reversed()
        val inc = ops.filter { it.fel.esteIncasare }; val pl = ops.filter { !it.fel.esteIncasare }; val dedus = pl.totalDe { it.dedusDirect }; fun cate(n: Int) = if (n == 1) "o operațiune" else "$n operațiuni"
        div("cifre2") { cifra("Încasări", tt.incasari.suma, cate(inc.size), "albastru"); cifra("Plăți", tt.plati.suma, cate(pl.size), "pal"); if (e.profil.regim == Regim.norma) cifra("Se scad la taxe", Bani.zero, "La normă, plățile nu schimbă taxele", "gri") else cifra("Se scad la taxe", dedus, (tt.plati.suma - dedus).let { if (it == Bani.zero) "Toate plățile, integral" else "${it.text} lei nu se scad acum" }, "gri") }
        if (ops.isEmpty()) { cart { gol("inbox", "Nimic în această lună", "Adaugă o încasare sau o plată din butonul de sus ori pune extrasul bancar.") }; return }
        val c = cauta.trim().simplificat; val lista = (if (fel == 1) inc else if (fel == 2) pl else ops).filter { c.isEmpty() || c in it.explicatie.simplificat || c in it.document.simplificat || c in it.suma.text }
        val o = ops.firstOrNull { it.id == ales } ?: ops.firstOrNull { it.cereFactura && !r.esteStornata(it.id) && it.id !in S.documente } ?: ops.first()
        doua2("", {
            cart {
                div("unelte") { segmente(fel, listOf(0 to "Toate", 1 to "Încasări", 2 to "Plăți"), "Ce vezi") { fel = it }; cauta2("Caută în lună", cauta) { cauta = it } }
                if (lista.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt nume sau altă sumă.") else tabel("Registrul lunii ${Zi.luni[l - 1]}", listOf(Col("Data", 10), Col("Partener", 26), Col("Document", 14), Col("Categorie", 20), Col("Mod", 10), Col("Act", 6), Col("Suma, lei", 14, true))) {
                    for (x in lista) { val st = r.esteStornata(x.id); val plus = x.fel.esteIncasare == (x.suma > Bani.zero); rd("${x.id}", listOfNotNull(if (x.id == o.id) "ales" else null, if (st) "taiat2" else null).joinToString(" "), { ales = x.id }) {
                        c("${x.data.zi} ${x.data.lunaScurta}", "nw"); nume(x.explicatie, if (x.origine != Origine.romania && x.storneaza == null) "De declarat în D301" else null) { ales = x.id }; c(x.document); c(felul(x), "sters"); c(if (x.mod == Mod.banca) "Bancă" else "Numerar")
                        cel { if (x.id in S.documente) ib("attach_file", "Vezi documentul") { Export.document(x.id) } else if (x.cereFactura && !st) e("span", "lipsa2", "title" to "Lipsește factura") { simbol("warning"); t("span", "ascuns", "Lipsește factura") } }
                        cd((if (plus) "+" else "−") + x.suma.abs.text, if (plus) "g plus" else "g")
                    } }
                }
                if (lista.isNotEmpty()) div("total2") { t("span", null, cate(lista.size)); val s = lista.totalDe { if (it.fel.esteIncasare) it.suma else -it.suma }; t("b", "nr2", (if (s > Bani.zero) "+" else if (s < Bani.zero) "−" else "") + s.abs.text) }
            }
        }, { detalii(o, r) })
    }
    private fun felul(o: Operatiune) = when (val f = o.fel) { FelOperatiune.Venit -> "Venit"; FelOperatiune.IncasareNeimpozabila -> "Nu e venit"; else -> (o.categorie?.nume ?: "Plată") + ((f as? FelOperatiune.Cheltuiala)?.deducere?.let { if (it is Deducere.ParteActivitate) ", ${it.procent}%" else if (it == Deducere.AutoMixt) ", 50%" else "" } ?: "") }
    private fun Fel.detalii(o: Operatiune, r: Registru) = cart(null, "fisa") {
        val st = r.esteStornata(o.id); val doc = o.id in S.documente; val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
        div("cap3") { div { t("h2", null, o.explicatie); t("p", null, "${if (o.fel.esteIncasare) "Încasare" else "Plată"} ${if (o.mod == Mod.banca) "prin bancă" else "în numerar"}, ${o.data.text}") } }
        div("suma3") { +(if (plus) "" else "−"); sumaMare(o.suma.abs, "m40") }
        if (!doc && o.cereFactura && !st) zona("Lipsește factura", "Trage aici PDF-ul sau poza. Fără ea, plata nu e cheltuială.", "Alege fișierul", "application/pdf,image/*", "urgent") { ataseaza(o.id, it) }
        perechi(listOfNotNull("Document" to o.document, "Categorie" to felul(o), if (o.fel.esteIncasare) null else "Se scade" to if (S.evidenta!!.profil.regim == Regim.norma) "Nu, la normă de venit" else when (val y = o.fel) { is FelOperatiune.Cheltuiala -> if (y.deducere == Deducere.ProtocolLimitat) "În limita de protocol a anului" else if (o.dedusDirect == o.suma) "${o.suma.text} lei, integral" else "${o.dedusDirect.text} lei"; else -> if (o.categorie == Categorie.echipament) "Treptat, prin amortizare" else "Nu se scade" }, if (o.fel.esteIncasare) null else "Furnizor din" to ORIGINI.first { it.first == o.origine }.second, if (st) "Stare" to "Stornată" else null))
        div("butoane2") {
            if (doc) bt("Vezi documentul", "attach_file") { Export.document(o.id) }
            if (r.sePoateModifica(o.id)) bt("Modifică", "edit", href = "adauga/${o.id}")
            if (o.storneaza == null && !st) bt("Stornează", "undo") { confirma("Stornezi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se adaugă o înregistrare cu minus, la data de azi.", "Stornează") { S.fa { S.schimba { it.storneaza(o.id, S.azi, "corecție") } } } }
            if (r.sePoateSterge(o.id)) bt("Șterge", "delete", "r") { confirma("Ștergi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se șterge și documentul atașat.", "Șterge") { S.fa { S.sterge(o.id); ales = null } } }
        }
    }

    private fun Fel.rand(o: Operatiune, r: Registru) = div("operatiune", cheie = "${o.id}") {
        val stornata = r.esteStornata(o.id)
        val sePoate = r.sePoateModifica(o.id)
        val doc = o.id in S.documente
        e(if (sePoate) "a" else "div", "text", "href" to if (sePoate) "#/adauga/${o.id}" else null) {
            t("span", if (stornata) "taiat" else null, o.explicatie); t("small", null, detaliu(o))
            if (o.origine != Origine.romania && o.storneaza == null) t("span", "eticheta", "De declarat în D301")
        }
        if (doc) e("button", "rotund", "type" to "button", "aria-label" to "Vezi documentul", "title" to "Vezi documentul") { simbol("attach_file"); apasa { Export.document(o.id) } }
        else if (o.cereFactura && !stornata) e("span", "lipsa", "title" to "Lipsește factura") { simbol("warning"); t("span", "ascuns", "Lipsește factura") }
        val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
        t("span", if (plus) "suma plus" else "suma", (if (plus) "+" else "−") + o.suma.abs.text)
        meniu("Acțiuni pentru ${o.explicatie}") {
            if (sePoate) e("a", null, "href" to "#/adauga/${o.id}") { simbol("edit"); +"Modifică" }
            if (o.storneaza == null && !stornata) e("button", null, "type" to "button") { simbol("undo"); +"Stornează"; apasa { confirma("Stornezi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se adaugă o înregistrare cu minus, la data de azi.", "Stornează") { S.fa { S.schimba { it.storneaza(o.id, S.azi, "corecție") } } } } }
            if (r.sePoateSterge(o.id)) e("button", "rosu", "type" to "button") { simbol("delete"); +"Șterge"; apasa { confirma("Ștergi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se șterge și documentul atașat.", "Șterge") { S.fa { S.sterge(o.id) } } } }
            if (stornata) t("span", null, "Este stornată")
        }
    }
    private fun detaliu(o: Operatiune) = "${o.data.zi} ${o.data.lunaScurta}, ${o.document}" + when (val f = o.fel) {
        FelOperatiune.Venit -> ""; FelOperatiune.IncasareNeimpozabila -> ", nu e venit"
        FelOperatiune.PlataNedeductibila -> if (o.categorie == Categorie.echipament) ", se amortizează" else ", nu se scade"
        is FelOperatiune.Cheltuiala -> when (f.deducere) { Deducere.Integral -> ", se scade integral"; Deducere.ProtocolLimitat -> ", protocol"; else -> ", se scad ${o.dedusDirect.text}" }
    }
}

val ORIGINI = listOf(Origine.romania to "România", Origine.ue to "UE", Origine.afaraUE to "Afara UE")

class AdaugaEcran(private val id: Int) : Ecran() {
    override val cuRenunta get() = true
    private val primita = S.dinPrimita?.takeIf { it.third == id }.also { S.dinPrimita = null }
    private val veche = if (id > 0) S.evidenta?.registru?.cu(id)?.takeIf { S.evidenta!!.registru.sePoateModifica(id) } else null
    private var plata = veche?.fel?.esteIncasare == false
    private var suma = veche?.suma?.text ?: ""
    private var document = veche?.document ?: ""
    private var explicatie = veche?.explicatie ?: ""
    private var data = veche?.data ?: S.azi
    private var mod = veche?.mod ?: Mod.banca
    private var esteVenit = veche?.fel != FelOperatiune.IncasareNeimpozabila
    private var categorie = if (veche == null) Categorie.servicii else veche.categorie ?: Categorie.altele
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
    private var valuta: Pair<Bani, String>? = null
    /** Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu. */
    private var sumaAuto = ""; private var documentAuto = document; private var explicatieAuto = explicatie
    private val bani get() = Bani.citeste(suma) ?: Bani.zero
    private val inapoiLa = "registru/${data.an * 12 + data.luna - 1}"

    override val titlu get() = if (veche != null) (if (plata) "Modifică plata" else "Modifică încasarea") else if (plata) "Plată nouă" else "Încasare nouă"
    override val inapoi get() = if (veche == null) "acasa" else inapoiLa
    override val schimbat get() = fisier != null || if (veche == null) suma.isNotEmpty() else bani != veche.suma || document != veche.document || explicatie != veche.explicatie || data != veche.data
    init { primita?.let { (f, b) ->
        plata = true; fisier = b; citit = true; document = f.numar; explicatie = f.nume; documentAuto = document; explicatieAuto = explicatie
        if (veche == null) { if (f.moneda == "RON") { suma = f.plata.text; sumaAuto = suma } else { valuta = f.plata to f.moneda; S.lucru.launch { converteste() } } }
    } }
    private val gata get() = bani > Bani.zero && document.isNotBlank() && explicatie.isNotBlank() && !citeste
    override fun Fel.actiuni() { buton("Salvează", activ = gata, plin = true) { salveaza() } }

    /** Transformă suma din valută la cursul BNR din ziua plății. Nu atinge o sumă scrisă de om. */
    private suspend fun converteste() {
        val v = valuta ?: return
        val z = data
        val c = cursBNR(v.second, z)
        if (valuta != v || data != z) return
        if (c == null) curs = "Factura este de ${v.first.text} ${v.second}. Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă."
        else {
            val lei = c.inLei(v.first)
            if (suma.isEmpty() || suma == sumaAuto) { suma = lei.text; sumaAuto = lei.text }
            curs = "${v.first.text} ${v.second} × ${c.text}, cursul ${if (c.oficial) "BNR" else "BCE (aproximativ, BNR nu răspunde)"} din ${c.data.zi} ${c.data.lunaScurta}, înseamnă ${lei.text} lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
        }
        deseneaza()
    }
    private fun proceseaza(f: File) {
        citeste = true; citit = false; deseneaza()
        S.lucru.launch {
            try {
                val x = window.asDynamic().tincontPregateste(f).unsafeCast<Promise<dynamic>>().await()
                fisier = x.unsafeCast<Blob>(); desen++; cuvinte = emptyList()
                if (fisier!!.size.toDouble() > 5_000_000) { fisier = null; throw EroareCuMesaj("Documentul are peste 5 MB. Micșorează PDF-ul sau alege o poză a lui.") }
                deseneaza()
                val b = try {
                    val l = window.asDynamic().tincontCiteste(x).unsafeCast<Promise<Array<dynamic>>>().await()
                    BonCitit.dinFragmente(l.map { Fragment(it.text as String, it.x as Double, it.y as Double, it.inaltime as Double) })
                } catch (e: Throwable) { console.error(e); BonCitit() }
                citit = b.total != null; cuvinte = listOfNotNull(b.numar, b.total?.text, b.total?.text?.replace(".", ""), b.total?.text?.replace(".", "")?.replace(",", "."), b.furnizor, b.data?.let { "${"${it.zi}".padStart(2, '0')}.${"${it.luna}".padStart(2, '0')}.${it.an}" }); desen++
                b.furnizor?.let { if (explicatie.isEmpty() || explicatie == explicatieAuto) { explicatie = it; explicatieAuto = it } }
                b.numar?.let { if (document.isEmpty() || document == documentAuto) { document = it; documentAuto = it } }
                b.data?.let { if (veche == null && it <= S.azi) data = it }   // la modificare păstrăm data deja verificată
                b.origine?.let { origine = it; if (categorie == Categorie.servicii) categorie = Categorie.software }
                valuta = null; curs = null; citeste = false
                b.total?.let { t -> if (b.moneda == "RON") { if (suma.isEmpty() || suma == sumaAuto) { suma = t.text; sumaAuto = t.text } } else { valuta = t to b.moneda; deseneaza(); converteste() } }
            } catch (e: Throwable) { S.eroare = if (e is EroareCuMesaj) e.message else "Documentul nu poate fi deschis. Alege un PDF fără parolă sau o poză JPG ori PNG, de cel mult 30 MB." } finally { citeste = false; deseneaza() }
        }
    }
    private fun salveaza(maiAdaug: Boolean = false) = S.fa {
        val p = if (categorie.cereProcent) procent else 100
        var nou = veche?.id ?: 0
        S.schimba { x ->
            when {
                veche != null && plata -> x.modificaPlata(veche.id, data, document.trim(), explicatie.trim(), bani, mod, categorie, p, autoExclusiv, origine, luni)
                veche != null -> x.modificaIncasare(veche.id, data, document.trim(), explicatie.trim(), bani, mod, esteVenit)
                else -> (if (plata) x.plata(data, document.trim(), explicatie.trim(), bani, mod, categorie, p, autoExclusiv, origine, luni) else x.incasare(data, document.trim(), explicatie.trim(), bani, mod, esteVenit)).let { (r, i) -> nou = i; r }
            }
        }
        var bun = true
        val f = fisier
        if (plata && f != null) try { S.trimiteDocument(nou, f) } catch (e: Throwable) { if (e is Refuz && e.cod == 401) throw e; bun = false; S.eroare = "Plata a fost salvată în registru, dar documentul nu. ${e.mesaj} Îl poți atașa din nou din Registru." }
        if (bun && plata) primita?.let { (f) -> try { Server.cere("POST", "/primite/${f.id}", corp("stare" to "folosita")) } catch (_: Throwable) { /* Plata e salvată; semnul se pune la următoarea deschidere a facturii. */ } }
        if (bun) S.spune("Salvat în cont")
        gataEcran(if (maiAdaug && S.eroare == null) "adauga/0" else "registru/${data.an * 12 + data.luna - 1}")
    }

    // ---- pe calculator
    override val sub get() = if (plata) "Pui factura în dreapta, iar câmpurile se completează singure." else "Intră în registru la data la care ai primit banii."
    override val inapoiPc get() = inapoiLa
    override fun Fel.actiuniPc() { bt("Renunță", href = inapoiLa); if (veche == null) bt("Salvează și mai adaugă", activ = gata) { salveaza(true) }; bt("Salvează", "check", "p", activ = gata) { salveaza() } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!
        if (id > 0 && veche == null) { cart { gol("error_outline", "Operațiunea nu se poate modifica", "Luna este închisă sau operațiunea nu mai există.") }; return }
        val dublura = document.isNotEmpty() && e.registru.operatiuni.any { it.id != veche?.id && it.document == document && it.storneaza == null && !e.registru.esteStornata(it.id) }
        doua2("lat-mare", {
            cart(null, "formular") {
                segmente(plata, listOf(false to "Încasare", true to "Plată"), "Tip") { plata = it }
                div("campuri") {
                    campBani("Suma, lei", suma) { suma = it }.atribute["class"] = "camp mare3"
                    campData("Data", data, S.azi) { data = it; if (valuta != null) S.lucru.launch { converteste() } }; campText("Factură sau bon, număr", document) { document = it }; campText(if (plata) "Furnizor" else "Client", explicatie) { explicatie = it }
                    if (plata) { alegere("Furnizor din", origine, ORIGINI) { origine = it }; alegere("Categorie", categorie, Categorie.entries.map { it to it.nume }) { categorie = it } }
                    div("camp") { t("span", null, if (plata) "Cum ai plătit" else "Cum ai primit banii"); segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it } }
                }
                if (plata && categorie.cereProcent) pas("Pentru activitate: $procent%", procent, 0..100, 5) { procent = it }
                if (plata && categorie == Categorie.auto) comutator("Doar pentru activitate, cu foi de parcurs", autoExclusiv) { autoExclusiv = it }
                if (plata && categorie == Categorie.echipament && bani >= Praguri.mijlocFix) pas("Amortizare: $luni luni", luni, 12..240, 12) { luni = it }
                if (!plata) comutator("Este venit din activitate", esteVenit) { esteVenit = it }
                for (x in listOfNotNull(if (!plata) "Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează." else null, if (primita != null && veche == null) "La Data pune ziua în care ai plătit factura." else null, curs, if (dublura) "Ai deja în registru o operațiune cu numărul $document." else null, if (!plata || origine == Origine.romania) null else "Pentru servicii din străinătate depui D301${if (origine == Origine.ue) " și D390, iar codul special de TVA îl ceri înainte de achiziție" else ""} până pe 25 a lunii următoare.")) nota(x)
            }
            if (plata) efect(e)
            if (veche != null) div("rand2b") { nota("După ce închizi luna, corectezi doar prin stornare."); bt("Șterge operațiunea", "delete", "r") { confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge") { S.fa { S.sterge(veche.id); gataEcran(inapoiLa) } } } }
        }, {
            if (!plata) cart(null, "sfat") { t("h2", null, "Încasarea vine dintr-o factură?"); t("p", null, "Din factura ei o treci cu o apăsare: numărul, clientul și suma sunt deja acolo, iar factura rămâne plătită."); bt("Vezi facturile neplătite", "description", "s", "facturi") }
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
    /** Cât se scade și cu cât scad taxele anului, înainte de a salva. */
    private fun Fel.efect(e: Evidenta) {
        val dedus = when (val x = categorie.fel(bani, procent, autoExclusiv)) { FelOperatiune.PlataNedeductibila -> Bani.zero; is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> bani; Deducere.AutoMixt -> bani.procent(50); is Deducere.ParteActivitate -> bani.procent(y.procent); Deducere.ProtocolLimitat -> null }; else -> null }
        val castig = if (veche == null && dedus != null && dedus > Bani.zero) e.taxe(data.an)?.let { a -> taxeleCu(e, data.an, dedus)?.let { a.total - it } } else null
        cart(null, "efect") { e("span", "patrat " + if (dedus == Bani.zero) "gri" else "verde") { simbol(if (dedus == Bani.zero) "info" else "check_circle") }
            div { t("b", null, if (bani <= Bani.zero) "Cât se scade" else if (dedus == null) "Se scade în limita de protocol" else if (dedus == Bani.zero) "Nu se scade acum" else "Se scad ${dedus.text} lei"); t("p", null, categorie.explicatie(bani)) }
            if (castig != null && castig > Bani.zero) div("dr") { t("small", null, "Taxe mai mici cu circa"); sumaMare(castig, "m24") } }
    }

    override fun Fel.continut() {
        val e = S.evidenta!!
        if (id > 0 && veche == null) { gol("error_outline", "Operațiunea nu se poate modifica", "Luna este închisă sau operațiunea nu mai există."); return }
        segmente(plata, listOf(false to "Încasare", true to "Plată"), "Tip") { plata = it }
        div("coloane") {
            div {
                if (plata) e("section", "grup") {
                    div("card trage") {
                        la("dragover") { it.preventDefault() }
                        la("drop") { ev -> ev.preventDefault(); (ev.asDynamic().dataTransfer.files[0] as? File)?.let(::proceseaza) }
                        alegeFisier("Alege factura sau bonul", "upload_file", "application/pdf,image/*", detaliu = "PDF sau poză. O poți și trage aici. Se citește în browser.", f = ::proceseaza)
                        if (window.matchMedia("(pointer: coarse)").matches) alegeFisier("Fotografiază bonul", "photo_camera", "image/*", true, f = ::proceseaza)
                        if (citeste) div("rand") { div("roata"); t("span", "text", "Citesc documentul…") }
                        else if (fisier != null) randText(if (citit) "Document atașat. Verifică datele de mai jos." else "Document atașat. Nu am putut citi suma, scrie-o tu.", "attach_file")
                        else if (veche != null && veche.id in S.documente) randText("Are document atașat. Dacă alegi altul, îl înlocuiește.", "attach_file") { Export.document(veche.id) }
                    }
                }
                val dublura = document.isNotEmpty() && e.registru.operatiuni.any { it.id != veche?.id && it.document == document && it.storneaza == null && !e.registru.esteStornata(it.id) }
                grup(subsol = listOfNotNull(if (primita != null && veche == null) "La Data pune ziua în care ai plătit factura." else null, curs, if (dublura) "Ai deja în registru o operațiune cu numărul $document." else null).joinToString("\n")) {
                    campBani("Suma, lei", suma) { suma = it }
                    campData("Data", data, S.azi) { data = it; if (valuta != null) S.lucru.launch { converteste() } }
                    campText("Factură sau bon, număr", document) { document = it }
                    campText(if (plata) "Furnizor" else "Client", explicatie) { explicatie = it }
                    div("camp") { segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar"), "Cum s-a plătit") { mod = it } }
                }
            }
            div {
                if (plata) {
                    grup(subsol = categorie.explicatie(bani)) {
                        alegere("Categorie", categorie, Categorie.entries.map { it to it.nume }) { categorie = it }
                        if (categorie.cereProcent) pas("Pentru activitate: $procent%", procent, 0..100, 5) { procent = it }
                        if (categorie == Categorie.auto) comutator("Doar pentru activitate, cu foi de parcurs", autoExclusiv) { autoExclusiv = it }
                        if (categorie == Categorie.echipament && bani >= Praguri.mijlocFix) pas("Amortizare: $luni luni", luni, 12..240, 12) { luni = it }
                        val dedus = when (val x = categorie.fel(bani, procent, autoExclusiv)) {
                            FelOperatiune.PlataNedeductibila -> Bani.zero
                            is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> bani; Deducere.AutoMixt -> bani.procent(50); is Deducere.ParteActivitate -> bani.procent(y.procent); Deducere.ProtocolLimitat -> null }
                            else -> null
                        }
                        if (bani > Bani.zero && dedus != null) randSuma("Se scad acum", "${dedus.text} lei", tare = true)
                    }
                    grup(subsol = if (origine == Origine.romania) null else "Pentru servicii din străinătate depui D301${if (origine == Origine.ue) " și D390, iar codul special de TVA îl ceri înainte de achiziție" else ""} până pe 25 a lunii următoare.") { alegere("Furnizor din", origine, ORIGINI) { origine = it } }
                } else grup(subsol = "Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.") { comutator("Este venit din activitate", esteVenit) { esteVenit = it } }
                butonMare("Salvează", gata, telefon = true) { salveaza() }
                if (veche != null) grup(subsol = "După ce închizi luna, corectezi doar prin stornare.") { randText("Șterge operațiunea", "delete", rosu = true) { confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge") { S.fa { S.sterge(veche.id); gataEcran(inapoiLa) } } } }
            }
        }
    }
}
