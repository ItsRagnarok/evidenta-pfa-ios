package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

private val ZILE = listOf("Luni", "Marți", "Miercuri", "Joi", "Vineri", "Sâmbătă", "Duminică")
fun ziuaSaptamanii(z: Zi) = ZILE[z.local.dayOfWeek.value - 1]
fun mareLa(s: String) = s.replaceFirstChar { it.uppercase() }
/** „31 decembrie”, cu anul doar când e altul. */
fun ziLunga(z: Zi, azi: Zi) = "${z.zi} ${z.numeLuna}" + if (z.an == azi.an || kotlin.math.abs(z.numar - azi.numar) < 200) "" else " ${z.an}"
fun rutaFacturii(id: String) = if (id.startsWith("tc-")) "doc/${id.removePrefix("tc-")}" else "factura/$id"

@Composable fun Acasa(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val s = e.situatie(d.an); val t = e.taxe(d.an)
    // Nimic în registru și nicio factură: în locul cifrelor, de unde se poate porni.
    if (e.registru.operatiuni.isEmpty() && d.netrimise.isEmpty() && d.deIncasat.isEmpty()) { PrimaZi(nav, e); return }
    BaraDeSus()
    Column(Modifier.fillMaxSize().background(cul.fond).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Cerneala).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(16.dp, 0.dp, 16.dp, 18.dp)) {
            Row(Modifier.padding(2.dp, 8.dp, 0.dp, 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.clip(CircleShape).clickable(role = Role.Button) { nav.du("setari") }.clearAndSetSemantics { contentDescription = "Setări"; role = Role.Button; onClick { nav.du("setari"); true } }) { Litera(e.nume, 46.dp) }
                Column(Modifier.weight(1f)) { T(e.nume, Modifier.semantics { heading() }, 21, 800, Color.White, 1.15, -.025, randuri = 2); T("${ziuaSaptamanii(d.azi)}, ${d.azi.text}", marime = 14, c = PeCerneala) }
                IB(Icons.Outlined.Search, "Caută", fond = Color(0x1AFFFFFF), c = Color.White, contur = false) { nav.du("cautare") }
            }
            if (e.regim(d.an) == Regim.real) {
                // La IF și la cabinete asociate taxele sunt doar pe partea ta, deci și restul pătratului: partea ta din încasări și din cheltuieli.
                val parte = e.cota < 100; val net = e.venitNetPropriu(d.an); val brut = if (parte) s.venitBrut.procent(e.cota) else s.venitBrut
                Incasati(e, s.venitBrut, d.an); ParteaTa(e, "${net.text} lei din venitul net")
                Impartit(brut, e.ramas(d.an), t?.total ?: Bani.zero, brut - net, t != null, parte)
            } else {
                // Curs mediu estimat, până când BNR publică media anului.
                val parte = s.venitBrut.valoare.toDouble() / Bani.lei(130_000).valoare
                Incasati(e, s.venitBrut, d.an); ParteaTa(e, "${s.venitBrut.procent(e.cota).text} lei din încasări")
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cobalt).padding(18.dp, 16.dp)) {
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x40FFFFFF))) { Box(Modifier.fillMaxWidth(parte.coerceIn(0.0, 1.0).toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Portocaliu)) }
                    T("${Math.round(parte * 100)}% din plafonul de 25.000 euro, la un curs estimat de 5,20. Peste el treci la sistem real anul următor.", Modifier.padding(top = 10.dp), 14, c = Color.White)
                }
            }
            T(e.textIncasari(d.an), Modifier.padding(4.dp, 12.dp, 4.dp, 0.dp), 13.5, c = PeCerneala)
        }
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 28.dp), Arrangement.spacedBy(14.dp)) {
            if (e.regim(d.an) == Regim.norma) { if (t != null) Cart { Rand("Taxe pe an, estimate", null, "${t.total.text} lei", ico = { Patrat(Icons.Outlined.Percent) }) { nav.sari("taxe") } } else Cart { Rand("Adaugă norma pe ${d.an}", "Fără ea nu putem socoti taxele", ico = { Patrat(Icons.Outlined.Percent, 1) }, sageata = true) { nav.du("activitate") } } }
            Anunturi(nav)
            DeFacut(nav, e)
            Datori(nav)
            LunaDeLuna(nav, e)
            Praguri(e)
            Urmeaza(nav, e)
        }
    }
}
@Composable private fun Incasati(e: Evidenta, b: Bani, an: Int) = Row(Modifier.fillMaxWidth().padding(4.dp, 0.dp, 0.dp, 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { SumaMare(b, 33, Color.White); T("încasați în $an", Modifier.padding(top = 2.dp), 15, 600, PeCerneala) }
    AlegeAnul(e, inchis = true)
}
/** La întreprinderea familială și la cabinete asociate. */
@Composable private fun ParteaTa(e: Evidenta, t: String) { if (e.cota < 100) T("Partea ta, ${e.cota}%: $t", Modifier.padding(4.dp, 0.dp, 4.dp, 12.dp), 15, 650, PeCerneala) }
/** Anul arătat pe Acasă și în Taxe. */
@Composable fun AlegeAnul(e: Evidenta, inchis: Boolean = false) { val d = LocalDepozit.current; val ani = e.ani(d.azi)
    Segmente(d.an, ani.map { it to "$it" }, Modifier.width(if (ani.size > 2) 186.dp else 136.dp), inchis) { d.an = it } }

/** Banii încasați, împărțiți ca suprafață: sus ce rămâne, jos taxele și cheltuielile. Fiecare bucată păstrează loc pentru textul ei. */
@Composable private fun Impartit(brut: Bani, ramas: Bani, taxe: Bani, chelt: Bani, cuTaxe: Boolean, parteaTa: Boolean) {
    // La început de an, taxele minime pot trece de încasări: atunci procentele nu spun nimic.
    fun la100(b: Bani) = if (brut <= Bani.zero || ramas < Bani.zero) "" else "${(Math.round(b.valoare * 1000.0 / brut.valoare) / 10.0).toString().replace('.', ',')}%"
    val sus = if (brut <= Bani.zero) .52f else (ramas.valoare.toFloat() / brut.valoare).coerceIn(.42f, .6f); val jos = taxe + chelt
    val st = if (jos <= Bani.zero) .5f else (taxe.valoare.toFloat() / jos.valoare).coerceIn(.4f, .6f)
    @Composable fun parte(b: Bani, l: String, marime: Int, f: Color, c: Color, h: Dp, m: Modifier) = Column(m.background(f).heightIn(min = h).padding(if (marime < 40) 15.dp else 18.dp, 15.dp).semantics(mergeDescendants = true) { }, Arrangement.SpaceBetween) { T(la100(b), marime = 13, gros = 750, c = c); Column(Modifier.padding(top = 8.dp)) { SumaMare(b, marime, c); T(l, Modifier.padding(top = 4.dp), 14.5, 650, c, 1.25) } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))) {
        parte(ramas, if (ramas < Bani.zero) "minus după taxe" else "îți rămân după taxe", 56, Cobalt, Color.White, 326.dp * sus, Modifier.fillMaxWidth())
        Row(Modifier.height(IntrinsicSize.Min)) {
            parte(taxe, if (cuTaxe) "pui deoparte pentru taxe" else "taxe, când apar regulile anului", if (st >= .5f) 31 else 25, Portocaliu, Cerneala, 326.dp * (1 - sus), Modifier.weight(st).fillMaxHeight())
            parte(chelt, if (parteaTa) "partea ta din cheltuieli" else "cheltuieli deductibile", if (st > .5f) 22 else 27, Pal, Cerneala, 326.dp * (1 - sus), Modifier.weight(1 - st).fillMaxHeight())
        }
    }
}

@Composable private fun Anunturi(nav: NavHostController) { val d = LocalDepozit.current; val c = LocalContext.current
    @Composable fun anunt(t: String, s: String, i: ImageVector, f: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).clickable(role = Role.Button, onClick = f).padding(16.dp, 14.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Patrat(i, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T(t, gros = 700, rand = 1.3); T(s, marime = 14, rand = 1.35) }; Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp)) }
    d.cont.stare?.let { x -> Abonare.anunt(d.cont.abonare!!, x.anual, x.seOpreste, ramas(if (d.cont.abonare == StareAbonament.proba) x.seTaxeaza else x.accesPana), candva(x.seTaxeaza), x.apple) }?.let { (t, s) -> anunt(t, s, Icons.Outlined.HourglassTop) { nav.du("abonament") } }
    Actualizare.pagina?.let { u -> anunt("Există o versiune nouă", "Descarc-o și instaleaz-o peste aceasta. Datele rămân.", Icons.Outlined.SystemUpdate) { runCatching { Export.pagina(c, u) } } }
    d.noiOblio?.let { i -> anunt(if (i.noi.size == 1) "O încasare nouă în Oblio" else "Încasări noi în Oblio: ${i.noi.size}", "${i.noi.totalDe { it.suma }.text} lei. Verifică și adaugă.", Icons.Outlined.Download) { nav.du("oblio") } }
}

/** Ce are de făcut utilizatorul acum, dedus din datele lui. */
@Composable private fun DeFacut(nav: NavHostController, e: Evidenta) {
    val d = LocalDepozit.current; val azi = d.azi
    val fara = e.registru.operatiuni.filter { e.lipsesteFactura(it, d::areDocument) }
    val luna = if (azi.zi >= 5) e.lunaDeInchis(azi) else null
    val brut = e.situatie(azi.an).venitBrut; val tva = brut >= Praguri.tva.procent(80); val net = d.netrimise
    val gresite = d.probleme.filter { it.fel != Problema.Fel.faraDocument }   // plățile fără factură au rândul lor
    // Inventarul se face după 31 decembrie, deci rămâne de făcut și în anul nou.
    val inventar = e.termeneDeAratat(azi).firstOrNull { it.fel == Termen.Fel.inventar && it.data < azi && !e.esteGata(it) }
    val n = listOf(net.isNotEmpty(), tva, gresite.isNotEmpty(), fara.isNotEmpty(), inventar != null, luna != null).count { it }; if (n == 0) return
    Cart("De făcut", act = { Et("$n", 'o') }) {
        net.firstOrNull()?.let { f -> Rand(if (net.size == 1) "Trimite ${f.document} în SPV" else "Trimite ${cate(net.size, "facturi")} în SPV", (if (f.termen < azi) "Termenul a trecut pe " else "Până pe ") + "${f.termen.zi} ${f.termen.numeLuna}", ico = { Patrat(Icons.AutoMirrored.Outlined.Send, 1) }, sageata = true) { if (net.size == 1) nav.du(rutaFacturii(f.id)) else nav.laFacturi(d, "emise", "netrimise") } }
        if (tva) Rand(if (brut >= Praguri.tva) "Ai trecut de plafonul de TVA" else "Te apropii de plafonul de TVA", "${brut.lei} din ${Praguri.tva.lei} lei", ico = { Patrat(Icons.Outlined.Speed, if (brut >= Praguri.tva) 1 else 0) }, sageata = true) { nav.du("subiect/tva") }
        if (gresite.isNotEmpty()) Rand("De verificat în registru: ${gresite.size}", if (gresite.size == 1) gresite[0].titlu else "Le rezolvi pe rând", ico = { Patrat(Icons.AutoMirrored.Outlined.FactCheck) }, sageata = true) { nav.du("verificare") }
        if (fara.isNotEmpty()) Rand(if (fara.size == 1) "O plată fără factură" else "Plăți fără factură: ${fara.size}", if (fara.size == 1) "${fara[0].explicatie}, ${fara[0].suma.text} lei" else if (e.regim(fara[0].data.an) == Regim.norma) "Pune facturile, ca să poți dovedi plățile" else "Fără factură nu sunt cheltuieli", ico = { Patrat(Icons.AutoMirrored.Outlined.NoteAdd) }, sageata = true) { if (fara.size == 1) nav.laOperatiune(d, fara[0]) else nav.laFacturi(d, "plati") }
        inventar?.let { Rand("Fă inventarul pe ${it.data.an}", "Cu extrasul din 31 decembrie. Îl păstrezi, nu se trimite.", ico = { Patrat(Icons.Outlined.Inventory2) }, sageata = true) { nav.du("termen/${it.cheie}") } }
        luna?.let { (a, l) -> Rand("Închide luna ${Zi.luni[l - 1]} $a", "După ce ai verificat-o", ico = { Patrat(Icons.Outlined.Lock) }, sageata = true) { d.lunaRegistru = a * 12 + l - 1; nav.sari("registru") } }
    }
}

@Composable private fun Datori(nav: NavHostController) { val d = LocalDepozit.current
    if (d.facturi == null && d.facturare?.gata != true) { if (d.cont.areFacturare) Cart { Rand("Facturile tale", "Fă facturi cu seria, sigla și culoarea ta", ico = { Patrat(Icons.Outlined.Description) }, sageata = true) { nav.laFacturi(d, "emise") } }; return }
    val l = d.deIncasat.filter { it.deLuat > Bani.zero }.sortedByDescending { it.intarziere(d.azi) }; val toate = d.deIncasat
    Cart("Cine îți e dator", act = { Leg("Toate") { nav.laFacturi(d, "emise") } }) {
        if (toate.isEmpty()) T("Toate facturile sunt plătite.", Modifier.padding(18.dp, 16.dp), c = cul.stins)
        for (x in l.take(4)) { val z = x.intarziere(d.azi); Rand(x.client, x.document + if (z > 0) "" else x.scadenta?.let { ", până pe ${scurta(it, d.azi)}" } ?: "", x.deLuat.text + if (x.inLei) "" else " ${x.moneda}", sub2 = if (z > 0) ({ Et("Întârzie ${zile(z)}", 'o') }) else null) { nav.du(rutaFacturii(x.id)) } }
        if (toate.size > l.size) Rand("Plătite deja, de marcat: ${toate.size - l.size}", "Banii sunt în registru, factura nu știe încă", sageata = true) { nav.laFacturi(d, "emise") }
        if (toate.isNotEmpty()) RandTotal(if (l.size > 4) "De încasat, din ${cate(l.size, "facturi")}" else "De încasat", "${FacturaDeIncasat.totalLei(toate).text}")
    }
}

/** Venitul și cheltuielile fiecărei luni. Atingerea unei luni îi spune sumele; a doua oară o deschide în Registru. */
@Composable private fun LunaDeLuna(nav: NavHostController, e: Evidenta) { val d = LocalDepozit.current; var luna by remember(d.an) { mutableStateOf<Int?>(null) }
    val (v, p) = remember(e, d.an) { val v = LongArray(12); val p = LongArray(12); for (o in e.registru.cronologic(d.an)) { if (o.fel == FelOperatiune.Venit) v[o.data.luna - 1] += o.suma.valoare else if (o.fel is FelOperatiune.Cheltuiala) p[o.data.luna - 1] += o.suma.valoare }; v to p }
    val m = maxOf(1L, v.max(), p.max()); val k = luna
    @Composable fun leg(c: Color, t: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c)); T(t, marime = 13, c = cul.stins) }
    Cart("Lună de lună", act = { leg(cul.grafic, "încasat"); leg(cul.serie2, "cheltuit") }, linie = false) { Column {
        Row(Modifier.fillMaxWidth().padding(14.dp, 6.dp, 14.dp, if (k == null) 16.dp else 8.dp)) { for (i in 0..11) { val acum = d.an == d.azi.an && i == d.azi.luna - 1
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (i == k) cul.card2 else Color.Transparent).selectable(i == k) { if (i == k) { d.lunaRegistru = d.an * 12 + i; nav.sari("registru") } else luna = i }.semantics { contentDescription = "${Zi.luni[i]}: ${Bani(v[i]).text} lei încasat, ${Bani(p[i]).text} lei cheltuit" }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                @Composable fun bara(x: Long, l: Dp, c: Color) = Box(Modifier.width(l).height(if (x <= 0) 0.dp else maxOf(2.dp, 96.dp * (x.toFloat() / m))).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(c))
                Row(Modifier.height(100.dp).padding(top = 4.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) { bara(v[i], 11.dp, cul.grafic); bara(p[i], 6.dp, cul.serie2) }
                T(Zi.luni[i].take(1).uppercase(), Modifier.clearAndSetSemantics { }, 12.5, if (acum) 800 else 600, if (acum) cul.text else cul.stins)
            } } }
        if (k != null) Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { d.lunaRegistru = d.an * 12 + k; nav.sari("registru") }.padding(18.dp, 8.dp, 18.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) { T("${mareLa(Zi.luni[k])}: ${Bani(v[k]).text} încasat, ${Bani(p[k]).text} cheltuit", Modifier.weight(1f), 14, 650); Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), cul.stins) }
    } }
}
@Composable private fun Praguri(e: Evidenta) { val d = LocalDepozit.current
    Cart("Praguri pe ${d.an}", linie = false) { Column(Modifier.padding(18.dp, 4.dp, 18.dp, 20.dp), Arrangement.spacedBy(17.dp)) { for (x in e.praguriTaxe(d.an) + e.pragTVA(d.an)) Prag(x.titlu, x.parte, x.procent, x.detaliu) } }
}
@Composable private fun Urmeaza(nav: NavHostController, e: Evidenta) { val d = LocalDepozit.current
    Cart("Urmează", act = { Leg("Toate") { nav.du("termene") } }) { for (x in e.termeneDeAratat(d.azi).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }.take(3)) RandTermen(x, d, e) { nav.du("termen/${x.cheie}") } }
}

/** Prima deschidere: încă nu e nimic de arătat, deci spunem de unde se începe. */
@Composable private fun PrimaZi(nav: NavHostController, e: Evidenta) { val d = LocalDepozit.current; BaraDeSus()
    Column(Modifier.fillMaxSize().background(cul.fond).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Cobalt).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(20.dp, 0.dp, 20.dp, 28.dp)) {
            Row(Modifier.padding(0.dp, 8.dp, 0.dp, 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Logo(40.dp); T("ȚinCont", Modifier.weight(1f), 19, 700, Color.White); IB(Icons.Outlined.Settings, "Setări", fond = Color(0x26FFFFFF), c = Color.White, contur = false) { nav.du("setari") } }
            T("Bine ai venit,\n${e.nume}", Modifier.semantics { heading() }, if (e.nume.length > 16) 34 else 42, 850, Color.White, 1.06, -.045)
            T("Pune prima încasare și vezi pe loc cât îți rămâne și cât pui deoparte pentru taxe.", Modifier.padding(top = 12.dp), 17, c = Color.White)
        }
        Column(Modifier.padding(16.dp, 16.dp, 16.dp, 28.dp), Arrangement.spacedBy(12.dp)) {
            @Composable fun pornire(i: ImageVector, t: String, s: String, r: String, o: Boolean = false) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (o) Portocaliu else cul.card).then(if (o) Modifier else Modifier.contur()).clickable(role = Role.Button) { nav.du(if (d.cont.acces) r else "abonament") }.padding(18.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(15.dp), Alignment.CenterVertically) {
                if (o) Patrat(i, s = 52.dp, fond = Color.White, c = Cerneala) else Patrat(i, s = 52.dp); val c = if (o) Cerneala else cul.text
                Column(Modifier.weight(1f)) { T(t, marime = 18, gros = 800, c = c, strans = -.02, rand = 1.3); T(s, marime = 14.5, c = if (o) c else cul.stins) }; Icon(Icons.Outlined.ChevronRight, null, Modifier.size(22.dp), c) }
            Anunturi(nav)
            pornire(Icons.Outlined.PhotoCamera, "Fotografiază un bon", "Suma și data se citesc singure", "adauga/0?fel=foto", true); pornire(Icons.AutoMirrored.Outlined.NoteAdd, "Fă prima factură", "Clientul vine după CUI", "docnou/0")
            pornire(Icons.Outlined.Add, "Scrie o încasare", "Durează câteva secunde", "adauga/0?fel=incasare"); pornire(Icons.Outlined.AccountBalance, "Pune extrasul bancar", "CSV, XML sau MT940", "extras")
            Nota("Ai mai lucrat în Oblio? Încasările se aduc din Setări.")
            Urmeaza(nav, e)
        }
    }
}
@Composable fun Modifier.contur(r: Dp = 20.dp) = border(1.dp, cul.linie, RoundedCornerShape(r))
