package web

import kotlinx.browser.window
import org.w3c.dom.HTMLInputElement
import ro.evidentapfa.core.*

class TaxeEcran : Ecran() {
    override val titlu = "Taxe"
    override fun Fel.actiuni() { e("select", "an", "aria-label" to "Anul") { val ani = listOf(S.azi.an - 1, S.azi.an); for (a in ani) e("option", null, "value" to "$a") { +"$a" }; nod.valoare = "${S.an}"; la("change") { S.an = it.target.asDynamic().value.toString().toInt() } } }
    override fun Fel.continut() {
        val e = S.evidenta!!
        val an = S.an
        val s = e.situatie(an)
        val t = e.taxe(an)
        val r = ReguliFiscale.pentru(an)
        if (t == null || r == null) { if (r == null) gol("percent", "Nu avem regulile pentru $an", "Apar aici după ce se publică.") else gol("percent", "Lipsește norma pe $an", "Adaug-o din Setări."); return }
        div("card taxemari") { t("b", null, "Taxe estimate pe $an"); sumaMare(t.total, "taxe"); t("span", null, "de plătit până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}") }
        div("coloane") {
            div {
                grup("Ce plătești") {
                    randSuma("Pensie (CAS)", t.cas.text, if (t.cas > Bani.zero) "25% din ${if (t.bazaCAS == r.salarii(24)) 24 else 12} salarii minime, ${t.bazaCAS.lei} lei" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei")
                    randSuma("Sănătate (CASS)", t.cass.text, "10% din ${t.bazaCASS.text} lei")
                    if (t.diferentaCASS > Bani.zero) {
                        randSuma("Diferență până la CASS minimă", t.diferentaCASS.text, "Sănătatea are un minim de ${r.salarii(6).procent(10).text} lei pe an")
                        randText("Ai avut și salariu în $an?", "work", sageata = true) { du("setari") }
                    } else if (t.bazaCASS < r.salarii(6) && e.salarii(an) >= r.salarii(6)) randSuma("Completare la CASS minimă", "0,00", "Nu o datorezi: ai avut salarii de circa ${e.salarii(an).lei} lei")
                    if (t.pierdereFolosita > Bani.zero) randSuma("Pierdere scăzută din anii trecuți", t.pierdereFolosita.text)
                    randSuma("Impozit pe venit", t.impozit.text, "10% din ${t.venitImpozabil.text} lei" + if (e.profil.regim == Regim.real) ", după CAS și CASS" else "")
                }
                grup { randText("Declarația unică", "description", "Valorile de copiat în formularul ANAF", sageata = true) { du("declaratie/$an") } }
            }
            div {
                if (e.profil.regim == Regim.real) grup("Din ce se calculează") {
                    randSuma("Venit încasat", s.venitBrut.text); randSuma("Cheltuieli scăzute", s.cheltuieliDeductibile.text); randSuma("Venit net", s.venitNet.text, tare = true)
                    if (e.cota < 100) randSuma("Partea ta, ${e.cota}%", e.venitNetPropriu(an).text, tare = true)
                    if (s.platiNescazute > Bani.zero) randSuma("Plăți care nu se scad", s.platiNescazute.text, "Vezi motivul la fiecare plată, în Registru")
                }
                val p = s.venitBrut.valoare.toDouble() / Praguri.tva.valoare
                grup(subsol = "Fiecare taxă e rotunjită la leu. Estimare după regulile din $an${if (r.provizorii) ", încă provizorii" else ""}. Verifică înainte să depui.") {
                    for (x in e.praguriTaxe(an)) { randSuma(x.titlu, x.procent, x.detaliu); div("rand") { e("progress", if (x.parte > .8 && x.parte < 1) "aproape" else null, "max" to "1", "value" to "${x.parte}", "aria-label" to x.titlu) } }
                    randSuma("Prag TVA", "${kotlin.math.round(p * 100).toInt()}%", "${s.venitBrut.lei} din ${Praguri.tva.lei} lei, după încasări")
                    div("rand") { e("progress", if (p > .8) "aproape" else null, "max" to "1", "value" to "${p.coerceIn(0.0, 1.0)}", "aria-label" to "Prag TVA") }
                }
            }
        }
    }
}

class DeclaratieEcran(private val an: Int) : Ecran() {
    override val titlu = "Declarația unică"
    override val inapoi = "taxe"
    override fun Fel.continut() {
        val e = S.evidenta!!
        val t = e.taxe(an) ?: return
        val s = e.situatie(an)
        val real = e.profil.regim == Regim.real
        fun Fel.rand(l: String, b: Bani) = randSuma(l, b.lei, simbol = "content_copy") { copiaza(l, "${b.rotunjitLaLeu.valoare / 100}") }
        if (real) grup("Venit din activitate") { rand("Venit brut", s.venitBrut); rand("Cheltuieli deductibile", s.cheltuieliDeductibile); rand(if (s.venitNet < Bani.zero) "Pierdere" else "Venit net", s.venitNet.abs) }
        grup("Contribuții și impozit") {
            rand("Bază CAS", t.bazaCAS); rand("CAS", t.cas); rand("Bază CASS", t.bazaCASS); rand("CASS", t.cass)
            if (t.diferentaCASS > Bani.zero) rand("Diferență CASS", t.diferentaCASS)
            if (t.pierdereFolosita > Bani.zero) rand("Pierdere reportată", t.pierdereFolosita)
            rand(if (real) "Venit impozabil" else "Normă ajustată", t.venitImpozabil); rand("Impozit", t.impozit)
        }
        grup(subsol = "Apasă pe o valoare ca să o copiezi. Denumirile pot fi altele în formularul pentru $an. Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe. Verifică înainte să depui.") { linkuri(listOf(CumFac.spv)) }
    }
}

class TermeneEcran : Ecran() {
    override val titlu = "Termene"
    override fun Fel.continut() {
        val e = S.evidenta!!
        val t = termeneViitoare(e)
        grup(subsol = "Apasă pe un termen ca să vezi ce ai de făcut, pas cu pas.") { for (x in t) randTermen(x, e.esteGata(x)) }
        grup(subsol = "Facturi, numerar, cheltuieli, plafon TVA, închiderea activității: când, ce și unde.") { randText("Cum fac?", "help_outline", sageata = true) { du("cumfac") } }
        grup(subsol = "Un fișier pentru Google Calendar, Apple Calendar sau Outlook, cu amintire cu 7 zile și cu o zi înainte.") { randText("Pune termenele în calendar", "event") { Export.calendar(t.filter { !e.esteGata(it) }) } }
        nota("Lista e pentru neplătitori de TVA, fără angajați. Termenul pentru e-Factura apare pe Acasă, dacă ești conectat la Oblio legat la SPV.")
    }
}

/** Un termen, explicat: ce faci, unde, cu ce sume. */
class GhidTermen(private val cheie: String) : Ecran() {
    private val t get() = termeneViitoare(S.evidenta!!).firstOrNull { it.cheie == cheie }
    override val titlu get() = t?.fel?.scurt ?: "Termen"
    override val inapoi = "termene"
    override fun Fel.continut() {
        val e = S.evidenta!!
        val t = t ?: run { gol("event", "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene."); return }
        val an = t.anulVenitului
        val (la, ll) = t.lunaDeclarata
        grup { div("explicatie") { t("b", null, "Până pe ${t.data.text}"); t("p", null, t.explicatie) }; comutator("Am făcut asta", e.esteGata(t)) { g -> S.fa { S.schimba { it.bifeaza(t, g) } } } }
        div("coloane") {
            div { grup("Ce faci, pas cu pas") { pasi(t.pasi(e)) }; if (t.linkuri.isNotEmpty()) grup("Unde") { linkuri(t.linkuri) } }
            div {
                when (t.fel) {
                    Termen.Fel.d212 -> e.taxe(an)?.let { x -> grup("Sumele tale, estimate") {
                        randSuma("Sănătate (CASS)", (x.cass + x.diferentaCASS).text); randSuma("Pensie (CAS)", x.cas.text); randSuma("Impozit pe venit", x.impozit.text); randSuma("De plătit", "${x.total.text} lei", tare = true)
                        randText("Valorile pentru formular", "description", sageata = true) { du("declaratie/$an") }
                    } }
                    Termen.Fel.d301, Termen.Fel.d390 -> { val a = e.achizitiiExterne(la, ll, t.fel == Termen.Fel.d390); val baza = a.totalDe { it.suma }
                        grup("Sumele tale, orientativ", "Calculate din ce ai plătit. În declarație treci suma de pe factură, la cursul BNR din ziua facturii, aceeași în D301 și în D390.") {
                            for (o in a) randSuma(o.explicatie, o.suma.text, "${o.data.zi} ${o.data.lunaScurta}, ${o.document}")
                            randSuma("Total cumpărat", baza.text, tare = true)
                            if (t.fel == Termen.Fel.d301) randSuma("TVA de plătit, ${Praguri.cotaTVA}%", "${baza.procent(Praguri.cotaTVA).rotunjitLaLeu.text} lei", tare = true)
                        } }
                    Termen.Fel.inventar -> grup(subsol = "Durează câteva minute. Ai nevoie de extrasul de cont din 31 decembrie.") { randText("Completează și fă PDF-ul", "edit_note", sageata = true) { du("inventar/$an") } }
                    Termen.Fel.evidentaFiscala -> grup("Registrul pe $an") { for (r in e.randuriEvidentaFiscala(an)) randSuma(r.text, r.valoare.text, tare = r.total); randText("Fă PDF-ul", "picture_as_pdf") { Export.evidentaFiscala(e, an) } }
                    Termen.Fel.d204 -> grup("Sumele tale") { randSuma("Venitul net al întreprinderii", e.situatie(an).venitNet.text); randSuma("Partea ta, ${e.cota}%", e.venitNetPropriu(an).text, tare = true) }
                }
                t.nota?.let { nota(it) }
            }
        }
    }
}

class CumFacEcran : Ecran() {
    override val titlu = "Cum fac?"
    private var cauta = ""
    override fun Fel.continut() {
        val real = S.evidenta!!.profil.regim != Regim.norma
        div("cauta") { simbol("search"); e("input", null, "type" to "search", "placeholder" to "Caută, de exemplu factură", "aria-label" to "Caută") { nod.valoare = cauta; la("input") { cauta = (it.target as HTMLInputElement).value } } }
        val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        div("coloane") { for ((t, s) in g) grup(t) { for (x in s) randText(x.titlu, x.simbolul, sageata = true) { du("subiect/${x.id}") } } }
        if (g.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.")
    }
}
class SubiectEcran(id: String) : Ecran() {
    private val s = CumFac.subiect(id)
    override val titlu = s?.titlu ?: "Cum fac?"
    override val inapoi = "cumfac"
    override fun Fel.continut() {
        val s = s ?: return
        grup("Când") { div("explicatie") { t("p", null, s.cand) } }
        grup("Ce faci") { pasi(s.pasi) }
        s.atentie?.let { x -> grup("Atenție") { div("explicatie") { t("p", null, x) } } }
        if (s.linkuri.isNotEmpty()) grup("Unde") { linkuri(s.linkuri) }
        nota("Sursa: ${s.sursa}.")
    }
}

class InventarEcran(private val an: Int) : Ecran() {
    override val titlu = "Inventar $an"
    override val inapoi = "termene"
    private fun t(b: Bani) = if (b > Bani.zero) b.text else ""
    private val i = S.evidenta!!.inventar(an)
    private var banca = t(i.banca); private var numerar = t(i.numerar); private var creante = t(i.creante); private var datorii = t(i.datorii)
    private val bunuri = i.bunuri.map { it.nume to t(it.valoare) }.toMutableList()
    private var atins = false
    override val schimbat get() = atins
    override fun Fel.continut() {
        val sold = S.evidenta!!.soldDinRegistru(Zi(an, 12, 31))
        grup("Bani la 31 decembrie $an", "Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală.") { campBani("Sold în bancă, lei", banca) { banca = it; atins = true }; campBani("Numerar, lei", numerar) { numerar = it; atins = true } }
        grup("Facturi nerezolvate", "De încasat: emise și neplătite de clienți. De plătit: primite și neachitate de tine.") { campBani("De încasat, lei", creante) { creante = it; atins = true }; campBani("De plătit, lei", datorii) { datorii = it; atins = true } }
        grup("Bunuri folosite în activitate", "Cele de peste 5.000 lei, trecute la Echipament, apar singure în document.") {
            bunuri.forEachIndexed { k, (n, v) -> div("bun") {
                campText("Ce este, de exemplu imprimantă", n) { bunuri[k] = it to bunuri[k].second; atins = true }; campBani("Valoare, lei", v) { bunuri[k] = bunuri[k].first to it; atins = true }
                e("button", "rotund", "type" to "button", "aria-label" to "Șterge bunul") { simbol("delete"); apasa { bunuri.removeAt(k); atins = true } }
            } }
            randText("Adaugă un bun", "add") { bunuri += "" to "" }
        }
        butonMare("Salvează și fă PDF-ul") { S.fa {
            fun b(s: String) = if (s.isBlank()) Bani.zero else Bani.citeste(s) ?: throw EroareCuMesaj("Suma „$s” nu este scrisă corect.")
            val x = Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { it.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) })
            S.schimba { it.cuInventar(x, an) }
            atins = false; Export.inventar(S.evidenta!!, an)
        } }
    }
}
