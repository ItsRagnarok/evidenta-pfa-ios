package web

import kotlinx.browser.window
import org.w3c.dom.HTMLInputElement
import ro.evidentapfa.core.*

class TaxeEcran : Ecran() {
    override val titlu = "Taxe"
    override fun Fel.actiuni() { e("select", "an", "aria-label" to "Anul") { val ani = listOf(S.azi.an - 1, S.azi.an); for (a in ani) e("option", null, "value" to "$a") { +"$a" }; nod.valoare = "${S.an}"; la("change") { S.an = it.target.asDynamic().value.toString().toInt() } } }

    // ---- pe calculator
    override val sub get() = "Fiecare taxă e rotunjită la leu. Verifică înainte să depui."
    private var inPlus = ""
    override fun Fel.actiuniPc() { segmente(S.an, listOf(S.azi.an - 1, S.azi.an).map { it to "$it" }, "Anul") { S.an = it }; bt("Declarația unică", "description", "p", "declaratie/${S.an}") }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val an = S.an; val s = e.situatie(an); val t = e.taxe(an); val r = ReguliFiscale.pentru(an); val real = e.profil.regim == Regim.real
        if (t == null || r == null) { cart { if (r == null) gol("percent", "Nu avem regulile pentru $an", "Apar aici după ce se publică.") else { gol("percent", "Lipsește norma pe $an", "Adaug-o din Setări."); div("mijloc") { bt("Deschide Setările", "settings", "p", "setari") } } }; return }
        val salarii = if (t.bazaCAS == r.salarii(24)) 24 else 12; val la100 = if (s.venitBrut > Bani.zero) kotlin.math.round(t.total.valoare * 100.0 / s.venitBrut.valoare).toInt() else 0
        e("section", "taxe2") {
            div { div { t("b", null, "Taxe estimate pe $an"); sumaMare(t.total, "m66") }; div { t("b", null, "De plătit până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}"); if (la100 in 1..99) t("span", null, "Pune deoparte $la100 ${if (la100 == 1) "leu" else if (la100 < 20) "lei" else "de lei"} din fiecare 100 încasați") } }
            div { fun Fel.felie(b: Bani, n: String, d: String, m: String) = div("felie", "style" to "flex-grow:${maxOf(1.0, b.valoare.toDouble() / 100)}") { t("b", null, n); div { sumaMare(b, m); t("small", null, d) } }
                felie(t.cas, "Pensie, CAS", if (t.cas > Bani.zero) "25% din $salarii salarii minime" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei", "m34")
                felie(t.cass + t.diferentaCASS, "Sănătate, CASS", if (t.diferentaCASS > Bani.zero) "Cu diferența de ${t.diferentaCASS.text} lei până la minim" else "10% din ${t.bazaCASS.text} lei", "m30"); felie(t.impozit, "Impozit pe venit", "10% din ${t.venitImpozabil.text} lei", "m26") }
        }
        div("trei2") {
            cart("Cum iese calculul") { tabel("Calculul impozitului", listOf(Col("Pas", 62), Col("Lei", 38, true))) {
                fun Fel.r(n: String, b: Bani, tare: Boolean = false, minus: Boolean = false) = rd(n, if (tare) "tare2" else null) { nume(n); cd((if (minus && b > Bani.zero) "−" else "") + b.text, if (tare) "g" else "") }
                if (real) { r("Venit încasat", s.venitBrut); r("Cheltuieli scăzute", s.cheltuieliDeductibile, minus = true); r("Venit net", s.venitNet, true); if (e.cota < 100) r("Partea ta, ${e.cota}%", e.venitNetPropriu(an), true) } else r("Norma anului", e.norme[an] ?: Bani.zero, true)
                if (t.pierdereFolosita > Bani.zero) r("Pierdere din anii trecuți", t.pierdereFolosita, minus = true); if (real) { r("CAS", t.cas, minus = true); r("CASS", t.cass, minus = true) }
                r("Venit impozabil", t.venitImpozabil, true); r("Impozit, 10%", t.impozit, true); if (s.platiNescazute > Bani.zero) r("Plăți care nu se scad", s.platiNescazute)
            } }
            cart("Praguri") { div("praguri") { for (x in e.praguriTaxe(an)) prag(x.titlu, x.parte, x.procent, x.detaliu); val p = s.venitBrut.valoare.toDouble() / Praguri.tva.valoare; prag("Prag TVA", p, "${kotlin.math.round(p * 100).toInt()}%", "${s.venitBrut.lei} din ${Praguri.tva.lei} lei încasați. Peste el treci la TVA.") } }
            div("col") {
                if (real) cart("Ce-ar fi dacă") { val b = Bani.citeste(inPlus)?.takeIf { it > Bani.zero } ?: Bani.lei(1_000); val n = taxeleCu(e, an, b)
                    div("campuri unu") { campText("Mai cheltui, lei", inPlus, "text", "inputmode" to "decimal", "placeholder" to "1.000") { inPlus = it } }; div("spre") { t("span", null, "Taxele scad cu circa"); sumaMare(if (n == null) Bani.zero else t.total - n, "m28") }; t("p", null, "O cheltuială pentru activitate, plătită în $an și cu factură. Cheltui ${b.text} lei ca să scazi taxele cu suma de mai sus, deci merită doar ce îți trebuie.") }
                if (t.diferentaCASS > Bani.zero) cart("Ai avut și salariu în $an?") { t("p", null, "Dacă ai avut salarii brute de cel puțin ${r.salarii(6).lei} lei, nu plătești diferența până la CASS minimă."); div("butoane2") { bt("Scrie salariul", "work", "s", "setari") } }
                nota("Estimare după regulile din $an${if (r.provizorii) ", încă provizorii" else ""}.")
            }
        }
    }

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

    // ---- pe calculator
    override val sub get() = "Ține fereastra lângă SPV și apasă pe o valoare ca să o copiezi."
    private var copiat: String? = null
    private val termen get() = termeneViitoare(S.evidenta!!).firstOrNull { it.fel == Termen.Fel.d212 && it.anulVenitului == an }
    override fun Fel.actiuniPc() { bt("Tipărește", "picture_as_pdf") { window.print() }; termen?.let { x -> val g = S.evidenta!!.esteGata(x); bt(if (g) "Depusă" else "Am depus-o", "check", if (g) "s" else "p") { S.fa { S.schimba { it.bifeaza(x, !g) } } } } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val t = e.taxe(an) ?: run { cart { gol("percent", "Nu avem încă sumele pe $an", "Verifică norma în Setări.") }; return }; val s = e.situatie(an); val real = e.profil.regim == Regim.real
        fun Fel.copii(nume: String, l: List<Pair<String, Bani>>) = cart(nume, dreapta = { l.firstOrNull { it.first == copiat }?.let { et("Copiat: ${it.second.lei}", "v") } }) { tabel(nume, listOf(Col("Rândul din formular", 58), Col("Valoare, lei", 27, true), Col("", 15, true))) { for ((n, b) in l) { val ia = { copiaza(n, "${b.rotunjitLaLeu.valoare / 100}"); copiat = n }; rd(n, if (n == copiat) "ales" else null, ia) { nume(n); cd(b.lei, "g mare4"); cel("d") { ib(if (n == copiat) "check" else "content_copy", "Copiază $n") { ia() } } } } } }
        doua2("lat-mic2", {
            if (real) copii("Venit din activitate", listOf("Venit brut" to s.venitBrut, "Cheltuieli deductibile" to s.cheltuieliDeductibile, (if (s.venitNet < Bani.zero) "Pierdere" else "Venit net") to s.venitNet.abs))
            copii("Contribuții și impozit", listOfNotNull("Bază CAS" to t.bazaCAS, "CAS" to t.cas, "Bază CASS" to t.bazaCASS, "CASS" to t.cass, if (t.diferentaCASS > Bani.zero) "Diferență CASS" to t.diferentaCASS else null, if (t.pierdereFolosita > Bani.zero) "Pierdere reportată" to t.pierdereFolosita else null, (if (real) "Venit impozabil" else "Normă ajustată") to t.venitImpozabil, "Impozit" to t.impozit))
            nota("Denumirile pot fi altele în formularul pentru $an. Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe.")
        }, {
            val p = termen?.pasi(e).orEmpty(); if (p.isNotEmpty()) cart("Ce faci, pas cu pas", dreapta = { et("${pasiFacuti(termen!!.cheie, p.size)} din ${p.size}", "b") }) { pasiBifati(termen!!.cheie, p); div("butoane2") { bt("Deschide SPV", "open_in_new", "p", CumFac.spv.adresa); bt("ghiseul.ro", "open_in_new", "s", "https://www.ghiseul.ro") } }
            e("section", "bloc oranj") { t("b", null, "Total de plată"); sumaMare(t.total, "m40"); t("span", null, "până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}") }
        })
    }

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

    // ---- pe calculator
    override val sub get() = "Doar ce ți se aplică ție."
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val toate = termeneViitoare(e); val (gata, urmeaza) = toate.partition { e.esteGata(it) }
        class R(val cheie: String, val nume: String, val detaliu: String, val data: Zi, val ruta: String)
        val l = (urmeaza.map { R(it.cheie, it.fel.titlu, it.fel.detaliu, it.data, "termen/${it.cheie}") } + S.netrimise.map { R("f${it.id}", "${it.document} în e-Factura", it.client, it.termen, if (it.id.startsWith("tc-")) "doc/${it.id.removePrefix("tc-")}" else "factura/${it.id}") }).sortedBy { it.data.numar }
        doua2("lat-mic", {
            cart { if (l.isEmpty()) gol("check_circle", "Totul e făcut", "Următoarele termene apar aici.") else tabel("Termenele tale", listOf(Col("Ce ai de făcut", 48), Col("Până pe", 19), Col("Mai sunt", 16), Col("", 17, true))) { for (x in l) { val z = x.data.numar - S.azi.numar; rd(x.cheie, if (z <= 3) "atent2" else null, { du(x.ruta) }) { nume(x.nume, x.detaliu, x.ruta); c(x.data.text, "nw"); cel { et(if (z < 0) "a trecut" else if (z == 0) "azi" else if (z == 1) "mâine" else zile(z), if (z <= 3) "o" else if (z <= 30) "a" else "n") }; cel("d") { e("a", "leg", "href" to "#/${x.ruta}") { +"Cum fac"; simbol("chevron_right", "s mic") } } } } } }
            if (gata.isNotEmpty()) cart("Făcute") { tabel("Termene făcute", listOf(Col("Termen", 60), Col("Până pe", 40, true))) { for (x in gata) rd(x.cheie, apasa = { du("termen/${x.cheie}") }) { nume(x.fel.titlu, null, "termen/${x.cheie}"); cd(x.data.text) } } }
            nota("Lista e pentru neplătitori de TVA, fără angajați.")
        }, {
            for (k in 0..1) { val i = S.azi.an * 12 + S.azi.luna - 1 + k; luna(i / 12, i % 12 + 1, l.map { it.data }.toSet()) }
            bt("Pune termenele în calendar", "event", "s lat") { Export.calendar(urmeaza) }
        })
    }
    private fun Fel.luna(an: Int, l: Int, ev: Set<Zi>) = cart("${mareLa(Zi.luni[l - 1])} $an") { div("calendar", "role" to "img", "aria-label" to (ev.filter { it.an == an && it.luna == l }.sortedBy { it.zi }.joinToString(", ") { it.text }.ifEmpty { "Niciun termen" })) {
        for (x in listOf("L", "Ma", "Mi", "J", "V", "S", "D")) t("small", null, x); repeat((kotlin.js.Date(an, l - 1, 1).getDay() + 6) % 7) { t("i", null, "") }
        for (z in 1..Zi.zileInLuna(an, l)) { val d = Zi(an, l, z); t("span", listOfNotNull(if (d in ev) (if (d.numar - S.azi.numar <= 3) "urgent" else "termen") else null, if (d == S.azi) "azi" else null).joinToString(" ").ifEmpty { null }, "$z") }
    } }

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
    override val titlu get() = t?.let { if (pc) it.fel.titlu else it.fel.scurt } ?: "Termen"
    override val inapoi = "termene"

    // ---- pe calculator
    override val sub get() = t?.let { val z = it.data.numar - S.azi.numar; "Până pe ${it.data.text}. " + if (z < 0) "Termenul a trecut." else if (z == 0) "Termenul e azi." else if (z == 1) "Mai e o zi." else "Mai sunt ${zile(z)}." }
    override fun Fel.actiuniPc() { val x = t ?: return; val g = S.evidenta!!.esteGata(x); bt(if (g) "Făcut" else "Am făcut tot", "check", if (g) "s" else "p") { S.fa { S.schimba { it.bifeaza(x, !g) } } } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val t = t ?: run { cart { gol("event", "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene.") }; return }; val p = t.pasi(e)
        doua2("", { cart("Bifezi pe măsură ce faci", dreapta = { et("${pasiFacuti(t.cheie, p.size)} din ${p.size}", "b") }) { t("p", null, t.explicatie); pasiBifati(t.cheie, p) } }, { sumele(t, e); if (t.linkuri.isNotEmpty()) cart("Unde") { div("butoane2 plin2") { for (x in t.linkuri) e("a", "bt s", "href" to x.adresa, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new"); t("span", null, x.titlu) } } }; t.nota?.let { nota(it) } })
    }

    override fun Fel.continut() {
        val e = S.evidenta!!
        val t = t ?: run { gol("event", "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene."); return }
        grup { div("explicatie") { t("b", null, "Până pe ${t.data.text}"); t("p", null, t.explicatie) }; comutator("Am făcut asta", e.esteGata(t)) { g -> S.fa { S.schimba { it.bifeaza(t, g) } } } }
        div("coloane") {
            div { grup("Ce faci, pas cu pas") { pasi(t.pasi(e)) }; if (t.linkuri.isNotEmpty()) grup("Unde") { linkuri(t.linkuri) } }
            div {
                sumele(t, e)
                t.nota?.let { nota(it) }
            }
        }
    }
    private fun Fel.sumele(t: Termen, e: Evidenta) { val an = t.anulVenitului; val (la, ll) = t.lunaDeclarata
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
    }
}

class CumFacEcran(private var ales: String? = null) : Ecran() {
    override val titlu = "Cum fac?"
    private var cauta = ""

    // ---- pe calculator
    override val sub get() = "Întrebările în stânga, răspunsul în dreapta."
    override val inapoiPc: String? get() = null
    override fun primeste(r: String): Boolean { if (r != "cumfac" && !r.startsWith("subiect/")) return false; ales = r.substringAfter("subiect/", "").ifEmpty { ales }; return true }
    override fun Fel.continutPc() {
        val real = S.evidenta!!.profil.regim != Regim.norma; val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        val s = ales?.let(CumFac::subiect)?.takeIf { x -> cauta.isBlank() || g.any { x in it.second } } ?: g.firstOrNull()?.second?.first()
        div("intrebari") {
            cart(null, "cuprins") { div("unelte") { cauta2("Caută, de exemplu motorină", cauta) { cauta = it } }; for ((t, l) in g) { t("h3", null, t); for (x in l) e("a", null, "href" to "#/subiect/${x.id}", "aria-current" to if (x.id == s?.id) "true" else null) { +x.titlu } }; if (g.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
            if (s != null) e("article", "cart raspuns", cheie = s.id) {
                div("cap4") { e("span", "patrat plin3") { simbol(s.simbolul) }; div { t("h2", null, s.titlu); t("p", null, s.cand) } }; e("ol") { for (x in s.pasi) t("li", null, x) }
                s.atentie?.let { div("atent") { simbol("warning"); t("span", null, it) } }
                div("butoane2") { when (s.id) { "efactura", "factura" -> bt("Vezi facturile", "description", "p", "facturi"); "lunar" -> bt("Deschide registrul", "list", "p", "registru"); "cheltuieli", "mixt", "echipament", "numerar" -> bt("Adaugă o plată", "add", "p", "adauga/0"); else -> {} }; for (x in s.linkuri) e("a", "bt s", "href" to x.adresa, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new"); t("span", null, x.titlu) } }
                t("small", null, "Sursa: ${s.sursa}.")
            }
        }
    }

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

    // ---- pe calculator
    override val sub get() = "Confirmi sumele, iar documentul se face singur."
    override fun Fel.actiuniPc() { bt("Salvează și fă PDF-ul", "picture_as_pdf", "p") { salveaza() } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val sold = e.soldDinRegistru(Zi(an, 12, 31)); fun b(s: String) = Bani.citeste(s) ?: Bani.zero
        val doc = e.cuInventar(Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { it.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) }), an).randuriInventar(an)
        val bun = b(banca) == sold.banca && b(numerar) == sold.numerar
        doua2("lat-mare", {
            cart("Bani la 31 decembrie") { div("campuri doi2") { campBani("Sold în bancă, lei", banca) { banca = it; atins = true }; campBani("Numerar, lei", numerar) { numerar = it; atins = true }; campBani("De încasat, lei", creante) { creante = it; atins = true }; campBani("De plătit, lei", datorii) { datorii = it; atins = true } }
                if (bun) div("facut") { simbol("check_circle"); div { t("b", null, "Se potrivește cu registrul") } } else div("atent") { simbol("info"); t("span", null, "Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală.") } }
            cart("Bunuri folosite în activitate", "linii") {
                if (bunuri.isNotEmpty()) tabel("Bunuri folosite în activitate", listOf(Col("Bunul", 60), Col("Valoare, lei", 30), Col("", 10))) {
                    bunuri.forEachIndexed { k, (n, v) -> rd("b$k") { fun Fel.camp2(t: String, x: String, d: Boolean, s: (String) -> Unit) = e("input", if (d) "d" else null, "type" to "text", "aria-label" to t, "autocomplete" to "off", "inputmode" to if (d) "decimal" else null, "placeholder" to if (d) "0,00" else "De exemplu imprimantă") { nod.valoare = x; la("input") { s((it.target as HTMLInputElement).value); atins = true } }
                        cel { camp2("Ce este, de exemplu imprimantă", n, false) { bunuri[k] = it to bunuri[k].second } }; cel { camp2("Valoare, lei", v, true) { bunuri[k] = bunuri[k].first to it } }; cel { ib("delete", "Șterge bunul") { bunuri.removeAt(k); atins = true } } } }
                }
                div("subtabel") { bt("Adaugă un bun", "add", "g") { bunuri += "" to "" } }
            }
            nota("Bunurile de peste 5.000 lei, trecute la Echipament, apar singure în document.")
        }, { e("section", "masa") { div("document") {
            t("p", null, listOfNotNull(e.nume, e.firma?.cui?.let { "CUI $it" }).joinToString(", ")); t("h3", null, "Registrul-inventar, 31.12.$an")
            e("dl", "perechi") { for (r in doc) e("div", if (r.total) "tare" else null) { t("dt", null, r.text); t("dd", null, r.valoare.text) } }
            t("p", "semn", "Data ____________   Semnătura ____________")
        } } })
    }
    private fun salveaza() = S.fa {
        fun b(s: String) = if (s.isBlank()) Bani.zero else Bani.citeste(s) ?: throw EroareCuMesaj("Suma „$s” nu este scrisă corect.")
        val x = Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { it.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) })
        S.schimba { it.cuInventar(x, an) }
        atins = false; Export.inventar(S.evidenta!!, an)
    }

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
        butonMare("Salvează și fă PDF-ul") { salveaza() }
    }
}
