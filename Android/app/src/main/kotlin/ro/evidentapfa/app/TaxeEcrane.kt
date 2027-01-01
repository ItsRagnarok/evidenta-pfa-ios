package ro.evidentapfa.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

fun Context.copiaza(nume: String, text: String) { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(nume, text)); if (android.os.Build.VERSION.SDK_INT < 33) spune("$nume: copiat") }
/** O valoare pentru formular: se atinge și e copiată. */
@Composable fun RandCopiat(nume: String, valoare: String, copiat: Boolean, explicatie: String? = null, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().background(if (copiat) cul.pal else Color.Transparent).clickable(onClickLabel = "Copiază", role = Role.Button, onClick = apasa).heightIn(min = 56.dp).padding(18.dp, 8.dp).semantics(mergeDescendants = true) { if (copiat) stateDescription = "Copiat" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Layout({ T(nume); T(valoare, marime = 18, gros = 700, rand = 1.25, aliniat = TextAlign.End, cifre = true) }) { m, c ->
        // Numele are loc măcar pentru cel mai lung cuvânt al lui; valoarea ia restul cât îi trebuie.
        val loc = 12.dp.roundToPx(); val v = m[1].measure(Constraints(maxWidth = maxOf(c.maxWidth / 3, c.maxWidth - loc - m[0].minIntrinsicWidth(Constraints.Infinity)))); val n = m[0].measure(Constraints(maxWidth = maxOf(0, c.maxWidth - loc - v.width))); val h = maxOf(v.height, n.height)
        layout(c.maxWidth, h) { n.place(0, (h - n.height) / 2); v.place(c.maxWidth - v.width, (h - v.height) / 2) } }
        if (explicatie != null) T(explicatie, Modifier.padding(top = 2.dp), 14, c = cul.stins) }
    Icon(if (copiat) Icons.Outlined.Check else Icons.Outlined.ContentCopy, null, Modifier.padding(start = 8.dp).size(21.dp), cul.prim) }
/** „29 de lei”, scris corect. */
fun leiIntregi(n: Int) = if (n == 1) "un leu" else if (n % 100 in 1..19) "$n lei" else "$n de lei"

@Composable fun TaxeEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val an = d.an; val s = e.situatie(an); val t = e.taxe(an); val r = ReguliFiscale.pentru(an); val real = e.regim(an) == Regim.real
    var inPlus by rememberSaveable { mutableStateOf("") }
    Ecran("Taxe", act = { AlegeAnul(e) }) {
        val urm = e.termeneDeAratat(d.azi).firstOrNull { !e.esteGata(it) }
        @Composable fun Termene() = Rand("Termene", urm?.let { val z = it.data.numar - d.azi.numar; if (z < 0) (if (it.fel == Termen.Fel.inventar) "${it.titlu}, de făcut acum" else "${it.fel.scurt}: termenul a trecut") else "Următorul e ${if (z == 0) "azi" else if (z == 1) "mâine" else "peste ${zile(z)}"}: ${it.fel.scurt}" } ?: "Totul e făcut", ico = { Patrat(Icons.Outlined.CalendarMonth, if (urm != null && urm.data.numar - d.azi.numar <= 3) 1 else 0) }, sageata = true) { nav.du("termene") }
        @Composable fun Verificare() { val n = d.probleme.size; Rand("Verifică registrul", if (n == 0) "Dubluri, zile de plată și sume greșite" else deVazut(n), ico = { Patrat(Icons.AutoMirrored.Outlined.FactCheck) }, sageata = true) { nav.du("verificare") } }
        if (t == null || r == null) { item { if (r == null) Gol(Icons.Outlined.Percent, "Nu avem regulile pentru $an", "Actualizează aplicația când apar.") else Gol(Icons.Outlined.Percent, "Lipsește norma pe $an", "Fără ea nu putem socoti taxele.") }; if (r != null) item { ButonLat("Scrie norma", Icons.Outlined.Edit, 'p') { nav.du("activitate") } }; documenteleAnului(nav, d, e, an); cart { Termene(); Verificare() }; return@Ecran }
        val salarii = if (t.bazaCAS == r.salarii(24)) 24 else 12; val la100 = if (s.venitBrut > Bani.zero) Math.round(t.total.valoare * 100.0 / s.venitBrut.valoare).toInt() else 0
        item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Portocaliu)) {
            Column(Modifier.padding(20.dp, 18.dp, 20.dp, 16.dp).semantics(mergeDescendants = true) { }) { T("Taxe estimate pe $an", gros = 700, c = Cerneala); SumaMare(t.total, 50, Cerneala, Modifier.padding(vertical = 8.dp)); T("De plătit până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}", marime = 15, c = Cerneala) }
            @Composable fun felie(n: String, b: Bani, x: String, f: Color, marime: Int, m: Modifier) = Column(m.background(f).padding(16.dp, 14.dp).semantics(mergeDescendants = true) { }) { T(n, marime = 14.5, gros = 700, c = Cerneala); SumaMare(b, marime, Cerneala, Modifier.padding(top = 6.dp, bottom = 3.dp)); T(x, marime = 13, c = Cerneala) }
            felie("Pensie, CAS", t.cas, if (t.cas > Bani.zero) "25% din ${if (salarii == 24) "24 de" else "12"} salarii minime" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei", Color(0xFFFFE6D3), 27, Modifier.fillMaxWidth())
            Row(Modifier.height(IntrinsicSize.Min)) {
                felie("Sănătate, CASS", t.cass + t.diferentaCASS, if (t.diferentaCASS > Bani.zero) "Cu ${t.diferentaCASS.text} până la minim" else "10% din ${t.bazaCASS.text}", Color(0xFFFFD3AE), 21, Modifier.weight(58f).fillMaxHeight())
                felie("Impozit", t.impozit, "10% din ${t.venitImpozabil.text}", Color(0xFFFFBD87), 19, Modifier.weight(42f).fillMaxHeight())
            }
        } }
        if (la100 in 1..99) item { androidx.compose.material3.Text(androidx.compose.ui.text.buildAnnotatedString { append("Pune deoparte "); pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append(leiIntregi(la100)); pop(); append(" din fiecare 100 încasați.") }, Modifier.padding(horizontal = 6.dp)) }
        cart {
            Rand("Declarația unică", "Valorile de copiat, pas cu pas", ico = { Patrat(Icons.Outlined.Description) }, sageata = true) { nav.du("declaratie/$an") }
            Termene()
            Verificare()
        }
        documenteleAnului(nav, d, e, an)
        if (t.diferentaCASS > Bani.zero) cart { Rand("Ai avut și salariu în $an?", "De la ${r.salarii(6).lei} lei brut pe an nu plătești diferența până la CASS minimă, de ${t.diferentaCASS.text} lei.", ico = { Patrat(Icons.Outlined.Work) }, sageata = true) { nav.du("situatie") } }
        else if (t.bazaCASS < r.salarii(6) && e.salarii(an) >= r.salarii(6)) item { Nota("Nu datorezi completarea la CASS minimă: ai avut salarii de circa ${e.salarii(an).lei} lei.") }
        cart("Praguri pe $an", linie = false) { Column(Modifier.padding(18.dp, 4.dp, 18.dp, 20.dp), Arrangement.spacedBy(17.dp)) {
            for (x in e.praguriTaxe(an) + e.pragTVA(an)) Prag(x.titlu, x.parte, x.procent, x.detaliu)
        } }
        if (real) cart("Ce-ar fi dacă", linie = false) { val b = Bani.citeste(inPlus)?.takeIf { it > Bani.zero } ?: Bani.lei(1_000); val n = taxeleCu(e, an, b)
            Column(Modifier.padding(18.dp, 2.dp, 18.dp, 18.dp), Arrangement.spacedBy(12.dp)) { CampText("Mai cheltui, lei", inPlus, ZECIMALE, sugestie = "1.000,00") { inPlus = it }
                Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) { T("Taxele scad cu circa", Modifier.weight(1f)); SumaMare(if (n == null) Bani.zero else t.total - n, 27, cul.prim) }
                T("O cheltuială pentru activitate, plătită în $an și cu factură. Merită doar ce îți trebuie.", marime = 13.5, c = cul.stins) } }
        cart("Cum iese calculul") {
            @Composable fun r(n: String, b: Bani, tare: Boolean = false, minus: Boolean = false) = Row(Modifier.fillMaxWidth().background(if (tare) cul.card2 else Color.Transparent).padding(18.dp, 12.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp)) { T(n, Modifier.weight(1f), gros = if (tare) 750 else 400); T((if (minus && b > Bani.zero || b < Bani.zero) "−" else "") + b.abs.text, gros = if (tare) 750 else 400, cifre = true) }
            if (real) { r("Venit încasat", s.venitBrut); r("Cheltuieli scăzute", s.cheltuieliDeductibile, minus = true); r("Venit net", s.venitNet, true); if (e.cota < 100) r("Partea ta, ${e.cota}%", e.venitNetPropriu(an), true) } else r("Norma anului", e.norme[an] ?: Bani.zero, true)
            if (t.pierdereFolosita > Bani.zero) r("Pierdere din anii trecuți", t.pierdereFolosita, minus = true); if (real) { r("CAS", t.cas, minus = true); r("CASS", t.cass, minus = true) }
            r("Venit impozabil", t.venitImpozabil, true); r("Impozit, 10%", t.impozit, true)
        }
        if (real && s.platiNescazute > Bani.zero) item { Nota("Plăți care nu se scad: ${s.platiNescazute.text} lei. Motivul e la fiecare plată, în Registru.") }
        item { Nota("Fiecare taxă e rotunjită la leu. Estimare după regulile din $an${if (r.provizorii) ", încă provizorii" else ""}. Verifică înainte să depui.") }
    }
}

/** Ce se păstrează cu actele unui an încheiat. La termene stau doar o vreme; aici rămân. */
private fun LazyListScope.documenteleAnului(nav: NavHostController, d: Depozit, e: Evidenta, an: Int) { if (an >= d.azi.an) return
    val l = e.termene(an).filter { it.fel == Termen.Fel.inventar || it.fel == Termen.Fel.evidentaFiscala }.sortedBy { it.data }
    cart("Documentele anului $an") { for (x in l) { val gata = e.esteGata(x); val inv = x.fel == Termen.Fel.inventar
        Rand(if (inv) "Inventarul" else "Registrul de evidență fiscală", if (gata) "Făcut. Îl poți scoate oricând din nou" else "Îl faci PDF și îl păstrezi", ico = { Patrat(if (gata) Icons.Outlined.Check else if (inv) Icons.Outlined.Inventory2 else Icons.Outlined.TableChart, fond = if (gata) cul.verdeF else cul.pal, c = if (gata) cul.verde else cul.text) }, sageata = true) { nav.du("termen/${x.cheie}") } } } }

@Composable fun DeclaratieEcran(nav: NavHostController, an: Int) {
    val d = LocalDepozit.current
    val c = LocalContext.current
    val e = d.evidenta ?: return
    val t = e.taxe(an); val s = e.situatie(an)
    val real = e.regim(an) == Regim.real
    val erori = rememberErori(); var copiat by remember { mutableStateOf<String?>(null) }
    val termen = remember(e, an) { e.termeneDeAratat(d.azi).firstOrNull { it.fel == Termen.Fel.d212 && it.anulVenitului == an } }
    Ecran("Declarația unică", { nav.inapoi() }, "Pentru anul $an", jos = {
        Buton("SPV", Icons.Outlined.OpenInNew, m = Modifier.weight(if (termen == null) 1f else .7f)) { erori.incearca { Export.pagina(c, CumFac.spv.adresa) } }
        termen?.let { x -> val g = e.esteGata(x); Buton(if (g) "Depusă" else "Am depus-o", Icons.Outlined.Check, if (g) 's' else 'p', Modifier.weight(1f)) { erori.incearca { d.modifica { it.bifeaza(x, !g) } } } }
    }) {
        // „Scrie norma” o cere pe cea a anului ales, deci se alege întâi anul acesta.
        if (t == null) { val reguli = ReguliFiscale.pentru(an) != null; item { Gol(Icons.Outlined.Percent, if (reguli) "Lipsește norma pe $an" else "Nu avem regulile pentru $an", if (reguli) "Fără ea nu putem socoti taxele." else "Actualizează aplicația când apar.") }; if (reguli) item { ButonLat("Scrie norma", Icons.Outlined.Edit, 'p') { d.an = an; nav.du("activitate") } }; return@Ecran }
        item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Portocaliu).padding(20.dp, 16.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T("Total de plată", gros = 700, c = Cerneala); T("până pe ${Zi(an + 1, 5, 25).mutatInZiLucratoare.text}", marime = 14, c = Cerneala) }; SumaMare(t.total, 31, Cerneala) } }
        fun valori(titlu: String, l: List<Pair<String, Bani>>) = cart(titlu, act = { if (l.any { it.first == copiat }) Et("Copiat", 'v') }) { for ((n, b) in l) RandCopiat(n, b.lei, n == copiat) { c.copiaza(n, "${b.rotunjitLaLeu.valoare / 100}"); copiat = n } }
        if (real) valori("Venit din activitate", listOf("Venit brut" to s.venitBrut, "Cheltuieli deductibile" to s.cheltuieliDeductibile, (if (s.venitNet < Bani.zero) "Pierdere" else "Venit net") to s.venitNet.abs) + if (e.cota < 100) listOf("Partea ta, ${e.cota}%" to e.venitNetPropriu(an).abs) else emptyList())
        valori("Contribuții și impozit", listOfNotNull("Bază CAS" to t.bazaCAS, "CAS" to t.cas, "Bază CASS" to t.bazaCASS, "CASS" to t.cass, if (t.diferentaCASS > Bani.zero) "Diferență CASS" to t.diferentaCASS else null, if (t.pierdereFolosita > Bani.zero) "Pierdere reportată" to t.pierdereFolosita else null, (if (real) "Venit impozabil" else "Normă ajustată") to t.venitImpozabil, "Impozit" to t.impozit))
        if (termen != null) { val p = termen.pasi(e); cart("Ce faci", act = { Et("${e.pasiFacuti(termen.cheie, p.size)} din ${p.size}", 'b') }) { PasiBifati(termen.cheie, p, erori) } }
        item { Nota("Denumirile pot fi altele în formularul pentru $an. Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe. Verifică înainte să depui.") }
        item { ButonLat("Plătește pe ghiseul.ro", Icons.Outlined.CreditCard) { erori.incearca { Export.pagina(c, "https://www.ghiseul.ro") } } }
    }
}
