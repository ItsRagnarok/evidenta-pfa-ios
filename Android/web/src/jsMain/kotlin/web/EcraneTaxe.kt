package web

import kotlinx.browser.window
import org.w3c.dom.HTMLInputElement
import ro.evidentapfa.core.*

/** Cât mai e până la un termen. Inventarul se face cu extrasul din 31 decembrie, deci după ziua lui nu e întârziat, ci abia de făcut. */
private fun Termen.cand() = (data.numar - S.azi.numar).let { if (it < 0 && fel == Termen.Fel.inventar) "de făcut" else catMaiE(it) }
private fun catMaiE(z: Int) = if (z < 0) "a trecut" else if (z == 0) "azi" else if (z == 1) "mâine" else zile(z)
/** Nu se pot socoti taxele anului: lipsește norma sau nu avem regulile lui. Setările cer norma anului ales, deci se alege întâi anul acesta. */
private fun Fel.lipsescTaxele(an: Int) = cart { if (ReguliFiscale.pentru(an) == null) gol("percent", "Nu avem regulile pentru $an", "Apar aici după ce se publică.") else { gol("percent", "Lipsește norma pe $an", "Adaug-o din Setări, la Activitatea."); div("mijloc") { bt("Deschide Setările", "settings", "p") { S.an = an; du(if (pc) "setari" else "activitate") } } } }
/** Ce se păstrează cu actele unui an încheiat. La termene stau doar o vreme; aici rămân. */
private fun Fel.documenteleAnului(e: Evidenta, an: Int) { if (an >= S.azi.an || e.registru.operatiuni.none { it.data.an <= an }) return
    val l = e.termene(an).filter { it.fel == Termen.Fel.inventar || it.fel == Termen.Fel.evidentaFiscala }.sortedBy { it.data }
    cart("Documentele anului $an", "lista2") { for (x in l) { val g = e.esteGata(x); e("a", "termen", "href" to "#/termen/${x.cheie}") { div("zi") { simbol(if (g) "check" else if (x.fel == Termen.Fel.inventar) "inventory_2" else "table_chart") }; div("text") { t("b", null, if (x.fel == Termen.Fel.inventar) "Inventarul" else x.fel.titlu); t("span", null, if (g) "Făcut. Îl poți scoate oricând din nou" else "Îl faci PDF și îl păstrezi") }; simbol("chevron_right", "s sters") } } } }

class TaxeEcran : Ecran() {
    override val titlu = "Taxe"
    override fun Fel.actiuni() { segmente(S.an, S.ani.map { it to "$it" }, "Anul") { S.an = it } }

    // ---- pe calculator
    override val sub get() = "Fiecare taxă e rotunjită la leu. Verifică înainte să depui."
    private var inPlus = ""
    override fun Fel.actiuniPc() { segmente(S.an, S.ani.map { it to "$it" }, "Anul") { S.an = it }; bt("Declarația unică", "description", "p", "declaratie/${S.an}") }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val an = S.an; val s = e.situatie(an); val t = e.taxe(an); val r = ReguliFiscale.pentru(an); val real = e.regim(an) == Regim.real
        if (t == null || r == null) { lipsescTaxele(an); documenteleAnului(e, an); verificarea(e); return }
        val salarii = if (t.bazaCAS == r.salarii(24)) 24 else 12; val la100 = if (s.venitBrut > Bani.zero) kotlin.math.round(t.total.valoare * 100.0 / s.venitBrut.valoare).toInt() else 0
        e("section", "taxe2") {
            div { div { t("b", null, "Taxe estimate pe $an"); sumaMare(t.total, "m66") }; div { t("b", null, "De plătit până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}"); if (la100 in 1..99) t("span", null, "Pune deoparte $la100 ${if (la100 == 1) "leu" else if (la100 < 20) "lei" else "de lei"} din fiecare 100 încasați") } }
            div { fun Fel.felie(b: Bani, n: String, d: String, m: String) = div("felie", "style" to "flex-grow:${maxOf(1.0, b.valoare.toDouble() / 100)}") { t("b", null, n); div { sumaMare(b, m); t("small", null, d) } }
                felie(t.cas, "Pensie, CAS", if (t.cas > Bani.zero) "25% din $salarii salarii minime" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei", "m34")
                felie(t.cass + t.diferentaCASS, "Sănătate, CASS", if (t.diferentaCASS > Bani.zero) "Cu diferența de ${t.diferentaCASS.text} lei până la minim" else "10% din ${t.bazaCASS.text} lei", "m30"); felie(t.impozit, "Impozit pe venit", "10% din ${t.venitImpozabil.text} lei", "m26") }
        }
        div("trei2") {
            calculul(e, an, s, t)
            praguriTva(e, an, s)
            div("col") {
                verificarea(e); documenteleAnului(e, an)
                daca(e, an, t)
                salariu(an, t, r)
            }
        }
    }

    private fun Fel.verificarea(e: Evidenta) = cart("Înainte să depui", "lista2") { e("a", "termen", "href" to "#/verificare") { div("zi") { simbol("fact_check") }; div("text") { t("b", null, "Verifică registrul"); t("span", null, deVerificat(e)) }; simbol("chevron_right", "s sters") } }
    private fun Fel.calculul(e: Evidenta, an: Int, s: SituatieAnuala, t: RezultatTaxe) { val real = e.regim(an) == Regim.real
            cart("Cum iese calculul") { tabel("Calculul impozitului", listOf(Col("Pas", 62), Col("Lei", 38, true))) {
                fun Fel.r(n: String, b: Bani, tare: Boolean = false, minus: Boolean = false) = rd(n, if (tare) "tare2" else null) { nume(n); cd((if (minus && b > Bani.zero) "−" else "") + b.text, if (tare) "g" else "") }
                if (real) { r("Venit încasat", s.venitBrut); r("Cheltuieli scăzute", s.cheltuieliDeductibile, minus = true); r("Venit net", s.venitNet, true); if (e.cota < 100) r("Partea ta, ${e.cota}%", e.venitNetPropriu(an), true) } else r("Norma anului", e.norme[an] ?: Bani.zero, true)
                if (t.pierdereFolosita > Bani.zero) r("Pierdere din anii trecuți", t.pierdereFolosita, minus = true); if (real) { r("CAS", t.cas, minus = true); r("CASS", t.cass, minus = true) }
                r("Venit impozabil", t.venitImpozabil, true); r("Impozit, 10%", t.impozit, true); if (real && s.platiNescazute > Bani.zero) r("Plăți care nu se scad", s.platiNescazute)
            } }
    }
    private fun Fel.praguriTva(e: Evidenta, an: Int, s: SituatieAnuala) =
            cart("Praguri pe $an") { div("praguri") { for (x in e.praguriTaxe(an) + e.pragTVA(an)) prag(x.titlu, x.parte, x.procent, x.detaliu) } }
    private fun Fel.daca(e: Evidenta, an: Int, t: RezultatTaxe) {
                if (e.regim(an) == Regim.real) cart("Ce-ar fi dacă") { val b = Bani.citeste(inPlus)?.takeIf { it > Bani.zero } ?: Bani.lei(1_000); val n = taxeleCu(e, an, b)
                    div("campuri unu") { campText("Mai cheltui, lei", inPlus, "text", "inputmode" to "decimal", "placeholder" to "1.000") { inPlus = it } }; div("spre") { t("span", null, "Taxele scad cu circa"); sumaMare(if (n == null) Bani.zero else t.total - n, "m28") }; t("p", null, "O cheltuială pentru activitate, plătită în $an și cu factură. Cheltui ${b.text} lei ca să scazi taxele cu suma de mai sus, deci merită doar ce îți trebuie.") }
    }
    private fun Fel.salariu(an: Int, t: RezultatTaxe, r: ReguliFiscale) {
                if (t.diferentaCASS > Bani.zero) cart("Ai avut și salariu în $an?") { t("p", null, "Dacă ai avut salarii brute de cel puțin ${r.salarii(6).lei} lei, nu plătești diferența până la CASS minimă."); div("butoane2") { bt("Scrie salariul", "work", "s", if (pc) "setari" else "situatie") } }
                nota("Estimare după regulile din $an${if (r.provizorii) ", încă provizorii" else ""}.")
    }

    // ---- pe telefon
    override fun Fel.continut() {
        val e = S.evidenta!!; val an = S.an; val s = e.situatie(an); val t = e.taxe(an); val r = ReguliFiscale.pentru(an)
        fun Fel.termene() { rt("Termene", termeneNefacute(e).firstOrNull()?.let { if (it.data < S.azi && it.fel == Termen.Fel.inventar) return@let "Inventarul pe ${it.data.an} e de făcut"; "${if (it.data < S.azi) "Termen trecut:" else "Urmează"} ${it.titlu.let { n -> if (n[1].isDigit()) n else n.replaceFirstChar { c -> c.lowercase() } }}, ${scurta(it.data)}" } ?: "Totul e făcut", href = "termene", simbol = "event_available", fel = "o", sageata = true); rt("Verifică registrul", deVerificat(e), href = "verificare", simbol = "fact_check", sageata = true) }
        if (t == null || r == null) { lipsescTaxele(an); cart { termene() }; documenteleAnului(e, an); return }
        val salarii = if (t.bazaCAS == r.salarii(24)) 24 else 12; val la100 = if (s.venitBrut > Bani.zero) kotlin.math.round(t.total.valoare * 100.0 / s.venitBrut.valoare).toInt() else 0; val cass = t.cass + t.diferentaCASS
        e("section", "taxe4") {
            div("sus5") { t("b", null, "Taxe estimate pe $an"); sumaMare(t.total, "m56"); t("span", null, "De plătit până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}") }
            div("felie4 f1") { t("b", null, "Pensie, CAS"); sumaMare(t.cas, "m30"); t("small", null, if (t.cas > Bani.zero) "25% din $salarii salarii minime" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei") }
            div("felii4") { val p = if (cass + t.impozit > Bani.zero) (cass.valoare.toDouble() / (cass + t.impozit).valoare).coerceIn(.42, .58) else .5
                div("felie4 f2", "style" to "flex:$p 1 0") { t("b", null, "Sănătate, CASS"); sumaMare(cass, "m22"); t("small", null, if (t.diferentaCASS > Bani.zero) "Cu ${t.diferentaCASS.text} lei până la minim" else "10% din ${t.bazaCASS.text}") }
                div("felie4 f3", "style" to "flex:${1 - p} 1 0") { t("b", null, "Impozit"); sumaMare(t.impozit, "m22"); t("small", null, "10% din ${t.venitImpozabil.text}") } }
        }
        if (la100 in 1..99) e("p", "deoparte") { +"Pune deoparte "; t("b", null, "$la100 ${if (la100 == 1) "leu" else if (la100 < 20) "lei" else "de lei"}"); +" din fiecare 100 încasați." }
        cart { rt("Declarația unică", "Valorile de copiat, pas cu pas", href = "declaratie/$an", simbol = "description", sageata = true); termene() }; documenteleAnului(e, an)
        praguriTva(e, an, s); daca(e, an, t); calculul(e, an, s, t); salariu(an, t, r); nota("Fiecare taxă e rotunjită la leu. Verifică înainte să depui.")
    }
}

class DeclaratieEcran(private val an: Int) : Ecran() {
    override val titlu = "Declarația unică pe $an"
    override val inapoi = "taxe"

    // ---- pe calculator
    override val sub get() = if (S.evidenta!!.taxe(an) == null) null else "Ține fereastra lângă SPV și apasă pe o valoare ca să o copiezi."
    private var copiat: String? = null
    private val termen get() = S.evidenta!!.termene(an).firstOrNull { it.fel == Termen.Fel.d212 }
    override fun Fel.actiuniPc() { if (S.evidenta!!.taxe(an) == null) return; bt("Tipărește", "picture_as_pdf") { window.print() }; termen?.let { x -> val g = S.evidenta!!.esteGata(x); bt(if (g) "Depusă" else "Am depus-o", "check", if (g) "s" else "p") { S.fa { S.schimba { it.bifeaza(x, !g) } } } } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val t = e.taxe(an) ?: run { lipsescTaxele(an); return }; val s = e.situatie(an)
        doua2("lat-mic2", {
            deCopiat(e, s, t)
            nota("Denumirile pot fi altele în formularul pentru $an. Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe.")
        }, {
            val p = termen?.pasi(e).orEmpty(); if (p.isNotEmpty()) cart("Ce faci, pas cu pas", dreapta = { et("${pasiFacuti(termen!!.cheie, p.size)} din ${p.size}", "b") }) { pasiBifati(termen!!.cheie, p); div("butoane2") { bt("Deschide SPV", "open_in_new", "p", CumFac.spv.adresa); bt("ghiseul.ro", "open_in_new", "s", "https://www.ghiseul.ro") } }
            e("section", "bloc oranj") { t("b", null, "Total de plată"); sumaMare(t.total, "m40"); t("span", null, "până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}") }
        })
    }

    private fun Fel.copii(nume: String, l: List<Pair<String, Bani>>) = cart(nume, dreapta = { l.firstOrNull { it.first == copiat }?.let { et("Copiat: ${it.second.lei}", "v") } }) { if (!pc) { for ((n, b) in l) { val ia = { copiaza(n, "${b.rotunjitLaLeu.valoare / 100}"); copiat = n }; e("button", "rt copie" + if (n == copiat) " ales4" else "", "type" to "button", "aria-label" to "Copiază $n, ${b.lei} lei") { t("span", "text", n); t("b", "nr2", b.lei); simbol(if (n == copiat) "check" else "content_copy"); apasa(ia) } } } else tabel(nume, listOf(Col("Rândul din formular", 58), Col("Valoare, lei", 27, true), Col("", 15, true))) { for ((n, b) in l) { val ia = { copiaza(n, "${b.rotunjitLaLeu.valoare / 100}"); copiat = n }; rd(n, if (n == copiat) "ales" else null, ia) { nume(n); cd(b.lei, "g mare4"); cel("d") { ib(if (n == copiat) "check" else "content_copy", "Copiază $n") { ia() } } } } } }
    private fun Fel.deCopiat(e: Evidenta, s: SituatieAnuala, t: RezultatTaxe) { val real = e.regim(an) == Regim.real
            if (real) copii("Venit din activitate", listOf("Venit brut" to s.venitBrut, "Cheltuieli deductibile" to s.cheltuieliDeductibile, (if (s.venitNet < Bani.zero) "Pierdere" else "Venit net") to s.venitNet.abs) + if (e.cota < 100) listOf("Partea ta, ${e.cota}%" to e.venitNetPropriu(an).abs) else emptyList())
            copii("Contribuții și impozit", listOfNotNull("Bază CAS" to t.bazaCAS, "CAS" to t.cas, "Bază CASS" to t.bazaCASS, "CASS" to t.cass, if (t.diferentaCASS > Bani.zero) "Diferență CASS" to t.diferentaCASS else null, if (t.pierdereFolosita > Bani.zero) "Pierdere reportată" to t.pierdereFolosita else null, (if (real) "Venit impozabil" else "Normă ajustată") to t.venitImpozabil, "Impozit" to t.impozit))
    }

    // ---- pe telefon
    override val areJos get() = termen != null && S.evidenta!!.taxe(an) != null
    override fun Fel.jos() { val x = termen ?: return; val g = S.evidenta!!.esteGata(x); bt("SPV", "open_in_new", "s", CumFac.spv.adresa, eticheta = "Deschide SPV"); bt(if (g) "Depusă" else "Am depus-o", "check", if (g) "s" else "p") { S.fa { S.schimba { it.bifeaza(x, !g) } } } }
    override fun Fel.continut() {
        val e = S.evidenta!!; val t = e.taxe(an) ?: run { lipsescTaxele(an); return }; val s = e.situatie(an)
        e("section", "bloc oranj total4") { div { t("b", null, "Total de plată"); t("span", null, "până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}") }; sumaMare(t.total, "m34") }
        deCopiat(e, s, t); nota("Apasă pe o valoare ca să o copiezi. Denumirile pot fi altele în formularul pentru $an.")
        val p = termen?.pasi(e).orEmpty(); if (p.isNotEmpty()) cart("Ce faci", dreapta = { et("${pasiFacuti(termen!!.cheie, p.size)} din ${p.size}", "b") }) { pasiBifati(termen!!.cheie, p) }
        if (termen == null) bt("Deschide SPV", "open_in_new", "s", CumFac.spv.adresa)
        bt("Plătește pe ghiseul.ro", "open_in_new", "s", "https://www.ghiseul.ro")
    }
}

class TermeneEcran : Ecran() {
    override val titlu = "Termene"

    // ---- pe calculator
    override val sub get() = "Doar ce ți se aplică ție."
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val toate = e.termeneDeAratat(S.azi); val (gata, urmeaza) = toate.partition { e.esteGata(it) }
        class R(val cheie: String, val nume: String, val detaliu: String, val data: Zi, val ruta: String, val cand: String)
        val l = (urmeaza.map { R(it.cheie, it.titlu, e.detaliuTVA(it) ?: it.fel.detaliu, it.data, "termen/${it.cheie}", it.cand()) } + S.netrimise.map { R("f${it.id}", "${it.document} în e-Factura", it.client, it.termen, if (it.id.startsWith("tc-")) "doc/${it.id.removePrefix("tc-")}" else "factura/${it.id}", catMaiE(it.termen.numar - S.azi.numar)) }).sortedBy { it.data.numar }
        doua2("lat-mic", {
            cart { if (l.isEmpty()) gol("check_circle", "Totul e făcut", "Următoarele termene apar aici.") else tabel("Termenele tale", listOf(Col("Ce ai de făcut", 48), Col("Până pe", 19), Col("Mai sunt", 16), Col("", 17, true))) { for (x in l) { val z = x.data.numar - S.azi.numar; rd(x.cheie, if (z <= 3) "atent2" else null, { du(x.ruta) }) { nume(x.nume, x.detaliu, x.ruta); c(x.data.text, "nw"); cel { et(x.cand, if (z <= 3) "o" else if (z <= 30) "a" else "n") }; cel("d") { e("a", "leg", "href" to "#/${x.ruta}") { +"Cum fac"; simbol("chevron_right", "s mic") } } } } } }
            if (gata.isNotEmpty()) cart("Făcute") { tabel("Termene făcute", listOf(Col("Termen", 60), Col("Până pe", 40, true))) { for (x in gata) rd(x.cheie, apasa = { du("termen/${x.cheie}") }) { nume(x.titlu, null, "termen/${x.cheie}"); cd(x.data.text) } } }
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

    override val inapoi get() = if (pc) null else "acasa"
    override fun Fel.actiuni() { ib("event", "Pune termenele în calendar") { val e = S.evidenta!!; Export.calendar(e.termeneDeAratat(S.azi).filter { !e.esteGata(it) }) } }
    override fun Fel.continut() {
        val e = S.evidenta!!; val (gata, urmeaza) = e.termeneDeAratat(S.azi).partition { e.esteGata(it) }
        class R(val cheie: String, val nume: String, val detaliu: String, val data: Zi, val ruta: String, val cand: String)
        val l = (urmeaza.map { R(it.cheie, it.titlu, e.detaliuTVA(it) ?: it.fel.detaliu, it.data, "termen/${it.cheie}", it.cand()) } + S.netrimise.map { R("f${it.id}", "${it.document} în e-Factura", it.client, it.termen, if (it.id.startsWith("tc-")) "doc/${it.id.removePrefix("tc-")}" else "factura/${it.id}", catMaiE(it.termen.numar - S.azi.numar)) }).sortedBy { it.data.numar }
        val sfarsit = S.azi.let { val m = it.an * 12 + it.luna; Zi(m / 12, m % 12 + 1, Zi.zileInLuna(m / 12, m % 12 + 1)) }
        val (acum, rest) = l.partition { it.data.numar - S.azi.numar <= 3 }; val (luna, incolo) = rest.partition { it.data <= sfarsit }
        fun Fel.lista(t: String, x: List<R>) { if (x.isNotEmpty()) cart(t) { for (y in x) { val z = y.data.numar - S.azi.numar; rt(y.nume, y.detaliu, href = y.ruta, cheie = y.cheie, stanga = { ziPatrat(y.data, z <= 3) }, dreapta = { if (z <= 60) et(y.cand, if (z <= 3) "o" else if (z <= 14) "a" else "n") else simbol("chevron_right", "s mic sters") }) } } }
        if (l.isEmpty()) cart { gol("check_circle", "Totul e făcut", "Următoarele termene apar aici.") }
        lista("Acum", acum); lista("Până la sfârșitul lui ${Zi.luni[sfarsit.luna - 1]}", luna); lista("Mai încolo", incolo)
        if (gata.isNotEmpty()) cart("Făcute") { for (x in gata) rt(x.titlu, "până pe ${x.data.text}", href = "termen/${x.cheie}", simbol = "check", fel = "n", sageata = true) }
        cart { rt("Cum fac?", "Facturi, numerar, cheltuieli, TVA", href = "cumfac", simbol = "help_outline", sageata = true) }
        nota("Lista e pentru neplătitori de TVA, fără angajați.")
    }
}

/** Un termen, explicat: ce faci, unde, cu ce sume. */
class GhidTermen(private val cheie: String) : Ecran() {
    /** Nu din lista de arătat: o declarație cu termenul trecut iese din ea când o bifezi, dar ecranul rămâne. */
    private val t get() = S.evidenta!!.let { e -> val an = Zi.iso(cheie.takeLast(10))?.an ?: S.azi.an; e.termene(an - 1) + e.termene(an) }.firstOrNull { it.cheie == cheie }
    /** D301 și D390 au ecranul lor: suma, căsuțele de copiat, pașii. */
    private val tva = t?.takeIf { it.fel == Termen.Fel.d301 || it.fel == Termen.Fel.d390 }?.let(::FormularTVA)
    override val titlu get() = t?.let { if (pc) it.titlu else if (tva != null) it.fel.scurt else "${it.fel.scurt} pe ${it.anulVenitului}" } ?: "Termen"
    override val inapoi = "termene"

    // ---- pe calculator
    override val sub get() = t?.let { val z = it.data.numar - S.azi.numar; tva?.fisa?.antet ?: if (z < 0 && it.fel == Termen.Fel.inventar) "La ${it.data.text}. Îl faci acum, cu extrasul de cont." else "Până pe ${it.data.text}. " + if (z < 0) "Termenul a trecut." else if (z == 0) "Termenul e azi." else if (z == 1) "Mai e o zi." else "Mai sunt ${zile(z)}." }
    override fun Fel.actiuniPc() { val x = t ?: return; val g = S.evidenta!!.esteGata(x); bt(if (g) "Făcut" else "Am făcut tot", "check", if (g) "s" else "p") { S.fa { S.schimba { it.bifeaza(x, !g) } } } }
    override fun Fel.continutPc() {
        val e = S.evidenta!!; val t = t ?: run { cart { gol("event", "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene.") }; return }; val p = t.pasi(e)
        tva?.let { x -> val f = x.fisa; with(x) { doua2("lat-mic2", { suma(f); valorile(f) }, { pasii(f); cazuri(f) }) }; return }
        doua2("", { cart("Bifezi pe măsură ce faci", dreapta = { et("${pasiFacuti(t.cheie, p.size)} din ${p.size}", "b") }) { t("p", null, t.explicatie); pasiBifati(t.cheie, p) } }, { sumele(t, e); if (t.linkuri.isNotEmpty()) cart("Unde") { div("butoane2 plin2") { for (x in t.linkuri) e("a", "bt s", "href" to x.adresa, "target" to "_blank", "rel" to "noopener noreferrer") { simbol("open_in_new"); t("span", null, x.titlu) } } }; t.nota?.let { nota(it) } })
    }

    // ---- pe telefon
    override val subTel get() = sub
    override val areJos get() = t != null
    override fun Fel.jos() { val x = t ?: return; val g = S.evidenta!!.esteGata(x); bt(if (g) "Făcut" else "Am făcut tot", "check", if (g) "s lat" else "p lat") { S.fa { S.schimba { it.bifeaza(x, !g) } } } }
    override fun Fel.continut() {
        val e = S.evidenta!!; val t = t ?: run { cart { gol("event", "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene.") }; return }; val p = t.pasi(e)
        tva?.let { x -> val f = x.fisa; with(x) { suma(f); valorile(f); pasii(f); cazuri(f) }; return }
        t("p", "lamurire4", t.explicatie); cart("Bifezi pe rând", dreapta = { et("${pasiFacuti(t.cheie, p.size)} din ${p.size}", "b") }) { pasiBifati(t.cheie, p) }
        sumele(t, e); if (t.linkuri.isNotEmpty()) cart { for (x in t.linkuri) rt(x.titlu, href = x.adresa, simbol = "open_in_new", sageata = true) }; t.nota?.let { nota(it) }
    }
    private fun Fel.sumele(t: Termen, e: Evidenta) { val an = t.anulVenitului
                when (t.fel) {
                    Termen.Fel.d212 -> e.taxe(an)?.let { x -> grup("Sumele tale, estimate") {
                        randSuma("Sănătate (CASS)", (x.cass + x.diferentaCASS).text); randSuma("Pensie (CAS)", x.cas.text); randSuma("Impozit pe venit", x.impozit.text); randSuma("De plătit", "${x.total.text} lei", tare = true)
                        randText("Valorile pentru formular", "description", sageata = true) { du("declaratie/$an") }
                    } } ?: lipsescTaxele(an)
                    Termen.Fel.d301, Termen.Fel.d390 -> { }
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
        val real = S.evidenta!!.areReal; val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        val s = ales?.let(CumFac::subiect)?.takeIf { x -> cauta.isBlank() || g.any { x in it.second } } ?: g.firstOrNull()?.second?.first()
        div("intrebari") {
            cart(null, "cuprins") { div("unelte") { cauta2("Caută, de exemplu motorină", cauta) { cauta = it } }; for ((t, l) in g) { t("h3", null, t); for (x in l) e("a", null, "href" to "#/subiect/${x.id}", "aria-current" to if (x.id == s?.id) "true" else null) { +x.titlu } }; if (g.isEmpty()) gol("search_off", "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
            if (s != null) e("article", "cart raspuns", cheie = s.id) {
                div("cap4") { e("span", "patrat plin3") { simbol(s.simbolul) }; div { t("h2", null, s.titlu); t("p", null, s.cand) } }; e("ol") { for (x in s.pasi) t("li", null, x) }
                s.atentie?.let { div("atent") { simbol("warning"); t("span", null, it) } }
                div("butoane2") { s.fapta?.let { (t, i, r) -> bt(t, i, "p", r) }; for ((n, h, i) in legaturi(s.linkuri)) bt(n, i, "s", h) }
                t("small", null, "Sursa: ${s.sursa}.")
            }
        }
    }

    override val inapoi get() = if (pc) null else "acasa"
    override fun Fel.continut() {
        val real = S.evidenta!!.areReal; cauta2("Caută, de exemplu motorină", cauta) { cauta = it }
        val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        for ((t, l) in g) cart(t) { for (x in l) rt(x.titlu, href = "subiect/${x.id}", simbol = x.simbolul, sageata = true) }
        if (g.isEmpty()) cart { gol("search_off", "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
    }
}
/** De unde se face lucrul despre care e vorba. */
private val Subiect.fapta: Triple<String, String, String>? get() = when (id) { "efactura", "factura" -> Triple("Vezi facturile", "description", "facturi"); "lunar" -> Triple("Deschide registrul", "list", "registru"); "cheltuieli", "mixt", "echipament", "numerar" -> Triple("Adaugă o plată", "add", "adauga/0"); else -> null }
class SubiectEcran(id: String) : Ecran() {
    private val s = CumFac.subiect(id)
    override val titlu = if (pc) s?.titlu ?: "Cum fac?" else "Cum fac?"
    override val inapoi = "cumfac"
    override val areJos get() = s?.fapta != null
    override fun Fel.jos() { s?.fapta?.let { (t, i, r) -> bt(t, i, "p lat", r) { if (r == "adauga/0") S.felNou = true } } }
    override fun Fel.continut() {
        val s = s ?: return
        div("cap6") { e("span", "patrat plin3") { simbol(s.simbolul) }; t("h2", null, s.titlu); t("p", null, s.cand) }
        e("ol", "pasi4") { for (x in s.pasi) t("li", null, x) }; s.atentie?.let { div("atent") { simbol("warning"); t("span", null, it) } }
        legaturi(s.linkuri).let { l -> if (l.isNotEmpty()) cart { for ((n, h, i) in l) rt(n, href = h, simbol = i, sageata = true) } }
        s.linkuri.mapNotNull { it.formular }.let { l -> if (l.isNotEmpty()) trimiteEmail(s.titlu, (listOf(s.titlu, "") + s.pasi.mapIndexed { i, x -> "${i + 1}. $x" } + listOfNotNull(s.atentie) + "" + l.map { "Formularul $it: ${formularANAF(it)}" }).joinToString("\n")) }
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
        doua2("lat-mare", {
            soldurile(sold)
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

    private fun Fel.soldurile(sold: Total) { fun b(s: String) = Bani.citeste(s) ?: Bani.zero
        val bun = b(banca) == sold.banca && b(numerar) == sold.numerar
            cart("Bani la 31 decembrie") { div("campuri doi2") { campBani("Sold în bancă, lei", banca) { banca = it; atins = true }; campBani("Numerar, lei", numerar) { numerar = it; atins = true }; campBani("De încasat, lei", creante) { creante = it; atins = true }; campBani("De plătit, lei", datorii) { datorii = it; atins = true } }
                if (bun) div("facut") { simbol("check_circle"); div { t("b", null, "Se potrivește cu registrul") } } else div("atent") { simbol("info"); t("span", null, "Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală.") } }
    }

    // ---- pe telefon
    override val subTel get() = "Confirmi sumele, documentul se face singur"
    override val areJos get() = true
    override fun Fel.jos() { bt("Salvează și fă PDF-ul", "picture_as_pdf", "p lat") { salveaza() } }
    private fun bunFoaie(k: Int) = foaie("Bun folosit în activitate") { val (n, v) = bunuri.getOrNull(k) ?: return@foaie
        div("campuri unu fara") { campText("Ce este, de exemplu imprimantă", n) { bunuri[k] = it to bunuri[k].second; atins = true }; campBani("Valoare, lei", v) { bunuri[k] = bunuri[k].first to it; atins = true } }
        div("rand2c") { bt("Șterge", "delete", "r") { inchideFoaia(); bunuri.removeAt(k); atins = true }; bt("Gata", null, "p") { inchideFoaia(); if (bunuri[k].first.isBlank() && bunuri[k].second.isBlank()) bunuri.removeAt(k) } } }
    override fun Fel.continut() {
        soldurile(S.evidenta!!.soldDinRegistru(Zi(an, 12, 31)))
        cart("Bunuri folosite în activitate") { bunuri.forEachIndexed { k, (n, v) -> rt(n.ifBlank { "Fără nume" }, null, (Bani.citeste(v) ?: Bani.zero).text, sageata = true, cheie = "b$k") { bunFoaie(k) } }; bt("Adaugă un bun", "add", "g lat adaug") { bunuri += "" to ""; bunFoaie(bunuri.size - 1) } }
        nota("Bunurile de peste 5.000 lei, trecute la Echipament, apar singure în document.")
    }
}
