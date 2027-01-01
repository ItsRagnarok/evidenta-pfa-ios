package ro.evidentapfa.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ro.evidentapfa.core.*
import java.util.UUID

fun zile(n: Int) = if (n == 1) "o zi" else cate(n, "zile")
/** „3 facturi”, dar „25 de facturi”. */
fun cate(n: Int, ce: String) = if (n % 100 in 1..19 || n == 0) "$n $ce" else "$n de $ce"
/** Eticheta facturii, cu „de” unde trebuie: „Întârzie 25 de zile”. */
fun DocumentFactura.etichetaCorecta(azi: Zi) = eticheta(azi)?.replace(Regex("(\\d+) zile")) { cate(it.groupValues[1].toInt(), "zile") }
fun scurta(z: Zi, azi: Zi) = "${z.zi} ${z.lunaScurta}" + if (z.an == azi.an || kotlin.math.abs(z.numar - azi.numar) < 200) "" else " ${z.an}"
private fun LazyListScope.faraOblio(nav: NavHostController) {
    item { Gol(Icons.Outlined.Description, "Leagă întâi Oblio", "Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată.") }
    item { ButonLat("Leagă Oblio", fel = 'p') { nav.du("oblio") } }
}

/** Ce lucrează pe rând cu serverul: o singură cerere odată. Cât se schimbă ceva, omul nu pleacă din ecran la jumătate; cât doar se încarcă, poate. */
class Lucru(val erori: Erori, private val scop: CoroutineScope) {
    var merge by mutableStateOf(false); private set
    var incarca by mutableStateOf(false); private set
    private val rand = Mutex()
    fun fa(f: suspend () -> Unit) { if (merge) return; merge = true; scop.launch { try { rand.withLock { erori.incearca { f() } } } finally { merge = false } } }
    fun citeste(f: suspend () -> Unit) { incarca = true; scop.launch { try { rand.withLock { erori.incearca { f() } } } finally { incarca = false } } }
}
@Composable fun rememberLucru(): Lucru { val c = rememberCoroutineScope(); val e = rememberErori(); val l = remember { Lucru(e, c) }; BackHandler(l.merge) { }; return l }

/** Facturile: cele emise, cele primite de la furnizori și ce e plătit sau nu. */
@Composable fun FacturiEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); val e = d.evidenta ?: return; val context = LocalContext.current
    val oblio = remember { runCatching { d.contOblio() }.getOrNull() != null }
    val filtru = d.filtruFacturi; val tip = if (filtru == "proforma" || filtru == "chitanta") filtru else "factura"
    // Întâi ale noastre. Oblio la urmă și, la fiecare intrare, doar dacă nu avem încă facturile: dacă nu răspunde, restul merge.
    suspend fun ia(tot: Boolean) { if (d.cont.areFacturare) { d.iaFacturare(); d.reiaProprii(); if (d.facturare?.gata == true) d.iaEmise(tip) } else d.facturare = Facturare(); d.iaPrimite(); if (oblio && (tot || d.facturi == null)) d.reiaFacturi() }
    // Plățile și încasările fără factură vin din registru, deci se văd și fără internet: acolo nu se deschide o eroare peste ele, ci se spune în pagină.
    var vechi by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { l.citeste { try { ia(false) } catch (x: java.io.IOException) { if (d.filaFacturi != "plati") throw x; vechi = true } } }
    // Lista de alt fel se vede imediat, dar se și împrospătează: între timp poate a ieșit o chitanță sau o proformă.
    var tipLuat by remember { mutableStateOf(tip) }; LaunchedEffect(tip) { if (tip != tipLuat) { tipLuat = tip; if (d.facturare?.gata == true) l.citeste { d.iaEmise(tip) } } }
    // Filtrele aleg din ce s-a încărcat. Pentru cele netrimise se iau și paginile mai vechi, până se văd toate cele numărate pe Acasă.
    val venite = d.emise["factura"]; val maiSunt = filtru == "netrimise" && venite?.second != null && venite.first.size < 1_000 && d.netrimise.any { n -> n.id.startsWith("tc-") && venite.first.none { "tc-${it.id}" == n.id } }
    LaunchedEffect(maiSunt, venite?.first?.size) { if (maiSunt) l.citeste { d.iaEmise("factura", true) } }
    val f = d.facturare; val gata = f?.gata == true; val fila = if (d.filaFacturi == "primite" && f != null && !f.anaf.disponibil) "emise" else d.filaFacturi
    var pentru by rememberSaveable { mutableIntStateOf(0) }
    val culege = rememberCulege(l.erori) { b -> d.evidenta?.registru?.cu(pentru)?.let { d.ataseaza(context, it, b) } }
    fun nouTip() = if (!d.cont.acces) "abonament" else if (!gata && oblio) "facturanoua" else "docnou/0"
    val noi = d.primite.orEmpty().count { it.stare == "noua" && it.seCheltuie && it.inRegistru(e.registru) == null }
    Ecran("Facturi", act = {
        if (fila == "emise") { if (gata) IB(Icons.Outlined.Settings, "Clienți, produse și setări") { nav.du("facturare") }; if (gata || oblio) Buton("Nouă", Icons.Outlined.Add, 'p', inalt = 44.dp, marime = 15, margini = 14.dp) { nav.du(nouTip()) } }
        else if (fila == "primite") { if (f?.anaf?.legat == true) IB(Icons.Outlined.Refresh, "Caută acum în SPV", !l.merge) { l.fa { val y = FacturaPrimita.lista(d.cont.api("POST", "/primite")); d.iaPrimite(); context.spune(if (y.noi == 0) "Nimic nou" else if (y.noi == 1) "A venit o factură" else "Au venit ${cate(y.noi, "facturi")}") } } }
        else IB(Icons.Outlined.AccountBalance, "Extras bancar") { nav.du(if (d.cont.acces) "extras" else "abonament") }
    }) {
        item("file") { Segmente(fila, listOfNotNull("emise" to "Emise", if (f?.anaf?.disponibil != false) "primite" to if (noi > 0) "Primite, $noi" else "Primite" else null, "plati" to "Plăți")) { d.filaFacturi = it } }
        val lipsesc = f == null || oblio && !gata && d.facturi == null
        if (fila == "plati") platile(nav, d, e, !lipsesc && d.primite != null, l, vechi, { l.citeste { ia(true); vechi = false } }) { o -> pentru = o.id; culege.scaneaza() }
        else if (lipsesc || fila == "primite" && d.primite == null) { if (l.incarca || l.merge) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Facturile nu au venit", "Verifică internetul și încearcă din nou.") }; item { ButonLat("Încearcă din nou", Icons.Outlined.Refresh) { l.citeste { ia(true) } } } } }
        else if (fila == "primite") primitele(nav, d, e)
        else emisele(nav, d, f!!, oblio, filtru, tip, l) { d.filtruFacturi = it }
        if (!lipsesc) item { ButonLat(if (l.incarca) "Se actualizează…" else "Actualizează", Icons.Outlined.Refresh, 'g', !l.incarca && !l.merge) { l.citeste { ia(true); vechi = false } } }
    }
}

@Composable private fun EtSpv(x: DocumentFactura) { if (x.stareAnaf != null) Et(when (x.anaf) { "ok" -> "Validată"; "nok" -> "Respinsă de ANAF"; "detrimis" -> "Pleacă în SPV"; else -> "În lucru la ANAF" }, when (x.anaf) { "ok" -> 'v'; "nok" -> 'o'; else -> 'b' }) else if (x.spv == true) Et("Trimisă în SPV", 'v') else if (x.spv == false && x.stare != "stornata") Et("Netrimisă în SPV", 'a') }
@Composable private fun EtPlata(x: DocumentFactura, azi: Zi) = when (x.stare) { "platita" -> Et("Încasată", 'b'); "partial" -> Et("Încasată parțial", 'b'); "stornata" -> Et("Stornată"); "facturata" -> Et("Are factură", 'b'); "intarziata" -> Et(x.etichetaCorecta(azi) ?: "Întârziată", 'o'); else -> if (x.tip == "storno") Et("Storno") else if (x.tip == "factura") Et(x.scadenta?.let(Zi::iso)?.let { "Până pe ${scurta(it, azi)}" } ?: "De încasat") else Unit }

private fun LazyListScope.emisele(nav: NavHostController, d: Depozit, f: Facturare, oblio: Boolean, filtru: String, tip: String, l: Lucru, alege: (String) -> Unit) {
    if (!f.gata && !oblio) {
        if (!d.cont.areFacturare) { faraOblio(nav); return }
        item { Gol(Icons.Outlined.Description, "Fă facturile direct de aici", "Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura.") }
        item { ButonLat("Pornește facturarea", fel = 'p') { nav.du(if (d.cont.acces) "datefactura" else "abonament") } }
        cart { Rand("Folosesc Oblio", "Legi contul și vezi facturile aici", ico = { Patrat(Icons.Outlined.Link) }, sageata = true) { nav.du("oblio") } }
        return
    }
    val x = d.deIncasat; val tarzii = x.filter { it.deLuat > Bani.zero && it.intarziere(d.azi) > 0 }
    item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).height(IntrinsicSize.Min)) {
        Bloc("De încasat", FacturaDeIncasat.totalLei(x), 32, if (x.isEmpty()) "Toate sunt plătite" else if (x.size == 1) "O factură" else cate(x.size, "facturi"), Cobalt, Color.White, Modifier.weight(if (tarzii.isEmpty()) 60f else 63f).fillMaxHeight().clickable(f.gata) { alege("deincasat") }, 0.dp, 7.dp)
        Bloc("Întârziate", FacturaDeIncasat.totalLei(tarzii), 22, if (tarzii.isEmpty()) "Nicio factură" else if (tarzii.size == 1) zile(tarzii[0].intarziere(d.azi)) else cate(tarzii.size, "facturi"), if (tarzii.isEmpty()) Pal else Portocaliu, Cerneala, Modifier.weight(if (tarzii.isEmpty()) 40f else 37f).fillMaxHeight().clickable(f.gata) { alege("intarziate") }, 0.dp, 14.dp)
    } }
    if (f.gata) {
        item { Filtre(filtru, listOf("" to "Toate", "deincasat" to "De încasat", "netrimise" to "Netrimise", "incasate" to "Încasate", "intarziate" to "Întârziate", "proforma" to "Proforme", "chitanta" to "Chitanțe"), alege) }
        val y = d.emise[tip]
        if (y == null) item { if (l.incarca) Roata() } else {
            val v = y.first.filter { when (filtru) { "deincasat" -> it.tip == "factura" && it.rest > 0 && it.stare != "stornata"; "intarziate" -> it.stare == "intarziata"; "incasate" -> it.stare == "platita"; "netrimise" -> it.sePoateTrimite || d.netrimise.any { n -> n.id == "tc-${it.id}" }; else -> true } }
            if (v.isEmpty()) item { Gol(Icons.Outlined.Inbox, if (filtru.isNotEmpty() && tip == "factura") "Nicio factură aici" else if (tip == "factura") "Nicio factură încă" else if (tip == "proforma") "Nicio proformă încă" else "Nicio chitanță încă", if (filtru.isNotEmpty() && tip == "factura") "Alege alt filtru." else if (tip == "chitanta") "Chitanța se face din factura plătită în numerar." else "Apasă Nouă. Durează sub un minut.") }
            else cart { for (z in v) Rand(z.client, z.document + (if (z.tip == "storno") ", storno" else "") + (Zi.iso(z.emisa)?.let { ", ${scurta(it, d.azi)}" } ?: ""), Bani(z.total).text.replace("-", "−") + if (z.moneda == "RON") "" else " ${z.moneda}", sub2 = { Etichete { if (z.stare != "platita" || z.anaf != "ok" && z.spv != true) EtSpv(z); EtPlata(z, d.azi) } }) { nav.du("doc/${z.id}") } }
            if (y.second != null) item { ButonLat("Arată și cele mai vechi", Icons.Outlined.Add, activ = !l.incarca) { l.citeste { d.iaEmise(tip, true) } } }
        }
    }
    // Cine are doar Oblio nu are filtrele facturilor făcute aici, dar tot poate avea facturi netrimise.
    if (oblio && !f.gata && (d.netrimise.isNotEmpty() || filtru == "netrimise")) item { Filtre(if (filtru == "netrimise") filtru else "", listOf("" to "Toate", "netrimise" to "Netrimise"), alege) }
    if (oblio) {
        val o = x.filter { !it.id.startsWith("tc-") }
        // Plătite sau nu: cele numărate pe Acasă.
        if (filtru == "netrimise") { val n = d.netrimise.filter { !it.id.startsWith("tc-") }; cart(if (f.gata) "Netrimise din Oblio" else "Netrimise în SPV") {
            if (n.isEmpty()) Rand(if (d.facturi == null) "Facturile din Oblio nu au venit încă" else "Toate facturile din Oblio sunt trimise", ico = { Patrat(if (d.facturi == null) Icons.Outlined.Schedule else Icons.Outlined.CheckCircle, s = 40.dp) })
            for (y in n) Rand(y.client, y.document, sageata = true, sub2 = { if (y.termen < d.azi) Et("Termenul a trecut pe ${scurta(y.termen, d.azi)}", 'o') else Et("De trimis până pe ${scurta(y.termen, d.azi)}", 'a') }) { nav.du("factura/${y.id}") } } }
        else cart(if (f.gata) "De încasat din Oblio" else "De încasat") {
            if (o.isEmpty()) Rand(if (d.facturi == null) "Facturile din Oblio nu au venit încă" else "Toate facturile din Oblio sunt plătite", ico = { Patrat(if (d.facturi == null) Icons.Outlined.Schedule else Icons.Outlined.CheckCircle, s = 40.dp) })
            for (y in o) { val z = y.intarziere(d.azi)
                Rand(y.client, y.document + (y.scadenta?.let { ", până pe ${scurta(it, d.azi)}" } ?: ""), y.rest.text + if (y.inLei) "" else " ${y.moneda}", sub2 = { Etichete { if (y.dinRegistru != null) Et("Plătită, de marcat în Oblio", 'b') else if (z > 0) Et("Întârzie ${zile(z)}", 'o'); if (y.inSPV == false) Et("Netrimisă în SPV", 'a') else if (y.inSPV == true) Et("În SPV", 'v') } }) { nav.du("factura/${y.id}") } }
        }
        if (!f.gata && d.cont.areFacturare) cart { Rand("Facturează direct din ȚinCont", "Cu o serie nouă, fără alt program. Clienții din Oblio se aduc cu o apăsare.", ico = { Patrat(Icons.Outlined.AutoAwesome) }, sageata = true) { nav.du(if (d.cont.acces) "datefactura" else "abonament") } }
    }
}

/** Facturile de la furnizori, venite din e-Factura. */
private fun LazyListScope.primitele(nav: NavHostController, d: Depozit, e: Evidenta) { val lista = d.primite.orEmpty(); val f = d.facturare
    if (f?.gata != true) { item { Gol(Icons.Outlined.Inbox, "Facturile de la furnizori vin singure", "Pornești facturarea și conectezi o dată SPV, apoi le vezi aici pe toate.") }; item { ButonLat("Pornește facturarea", fel = 'p') { nav.du(if (d.cont.acces) "datefactura" else "abonament") } }; return }
    if (lista.isEmpty() && !f.anaf.legat) { item { Gol(Icons.Outlined.Inbox, "Facturile de la furnizori vin singure", "Conectezi o dată SPV și le vezi aici pe toate, timp de 12 luni. Le treci la cheltuieli dintr-o apăsare.") }; item { ButonLat("Conectează SPV", Icons.Outlined.VerifiedUser, 'p') { nav.du("spv") } }; return }
    fun trecuta(x: FacturaPrimita) = x.inRegistru(e.registru) != null
    val (ascunse, vazute) = lista.partition { it.stare == "ascunsa" }; val (noi, restul) = vazute.partition { it.stare == "noua" && it.seCheltuie && !trecuta(it) }
    if (vazute.isEmpty()) item { Gol(Icons.Outlined.Inbox, "Nicio factură primită încă", "Le căutăm singuri de câteva ori pe zi. ANAF le arată la câteva minute după ce le trimite furnizorul.") }
    @Composable fun rand(x: FacturaPrimita) { val t = x.eticheta(d.azi, trecuta(x)); Rand(x.nume, x.numar + (Zi.iso(x.emisa)?.let { ", ${scurta(it, d.azi)}" } ?: ""), Bani(x.total).text.replace("-", "−") + if (x.moneda == "RON") "" else " ${x.moneda}", sub2 = { Et(t, if (x.stare == "noua" && x.seCheltuie && !trecuta(x)) 'o' else if (x.stare == "ascunsa") 'n' else 'b') }) { nav.du("primita/${x.id}") } }
    if (noi.isNotEmpty()) cart("Noi", linie = false) { for (x in noi) rand(x) }
    if (restul.isNotEmpty()) cart { for (x in restul) rand(x) }
    if (ascunse.isNotEmpty()) item { var arata by rememberSaveable { mutableStateOf(false) }; Cart { Comutator("Arată și cele ascunse", arata, "${ascunse.size} ascunse din listă") { arata = it }; if (arata) for (x in ascunse) rand(x) } }
    item { Nota("Vin singure din SPV și le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.") }
}

/** Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură. */
private fun LazyListScope.platile(nav: NavHostController, d: Depozit, e: Evidenta, /** Au venit și facturile de la server. */ complet: Boolean, l: Lucru, vechi: Boolean, dinNou: () -> Unit, fotografiaza: (Operatiune) -> Unit) {
    val r = e.registru; val x = FacturiSiPlati(r, d.deIncasat, d.primite.orEmpty(), d.azi, { e.eVerificat("document-$it") }, d::areDocument)
    if (!complet) { if (l.incarca || l.merge) item { Roata() } else item { Atentie("Verifică internetul. Mai jos e doar ce se vede din registru.", "Facturile nu au venit") { ButonLat("Încearcă din nou", Icons.Outlined.Refresh, apasa = dinNou) } } }
    else if (vechi && !l.incarca) item { Nota("Nu am putut actualiza facturile. Sunt cele de data trecută.") }
    if (complet && x.totulSePotriveste) item { Gol(Icons.Outlined.CheckCircle, "Totul se potrivește", "Nicio factură neplătită și nicio mișcare fără factură.") }
    fun <T> parte(titlu: String, total: Bani, l: List<T>, fond: Color?, rand: @Composable (T) -> Unit) { if (l.isEmpty()) return
        item(titlu) { var toate by rememberSaveable { mutableStateOf(false) }; val f = fond ?: cul.pal; val c = if (fond == Cobalt) Color.White else if (fond != null) Cerneala else cul.text
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cul.card).contur(22.dp)) {
                Row(Modifier.fillMaxWidth().background(f).padding(18.dp, 11.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { T(titlu, Modifier.weight(1f), 16, 750, c); SumaMare(total, 23, c) }
                Randuri(false) { for (y in if (toate || l.size <= 7) l else l.take(6)) rand(y); if (!toate && l.size > 7) RandAdauga("Arată toate cele ${l.size}") { toate = true } }
            } } }
    @Composable fun mic(t: String, i: androidx.compose.ui.graphics.vector.ImageVector, f: () -> Unit) = Buton(t, i, 's', Modifier.padding(top = 2.dp), inalt = 44.dp, marime = 14, margini = 12.dp, apasa = f)
    parte("De primit", x.totalDePrimit, x.dePrimit, Cobalt) { f -> val z = f.intarziere(d.azi); Rand(f.client, f.document + if (z > 0) "" else f.scadenta?.let { ", până pe ${scurta(it, d.azi)}" } ?: "", f.deLuat.text + if (f.inLei) "" else " ${f.moneda}", sub2 = if (z > 0) ({ Et("Întârzie ${zile(z)}", 'o') }) else null) { nav.du(rutaFacturii(f.id)) } }
    parte("De plătit", x.totalDePlatit, x.dePlatit, Portocaliu) { f -> val par = f.id in x.parPlatite; val et = if (par) "Pare plătită deja" else f.eticheta(d.azi).takeIf { it != "Nouă" }
        Rand(f.nume, f.numar + (f.scadenta?.let(Zi::iso)?.let { ", până pe ${scurta(it, d.azi)}" } ?: ""), f.plata.text + if (f.moneda == "RON") "" else " ${f.moneda}", sub2 = et?.let { { Et(it, if (par) 'b' else 'o') } }) { nav.du("primita/${f.id}") } }
    // Din lunile închise se vede, dar nu se mai poate schimba.
    parte("Încasări fără factură", x.totalIncasariFara, x.incasariFara, null) { o -> val m = r.sePoateModifica(o.id); Rand(o.explicatie, scurta(o.data, d.azi), o.suma.text, sub2 = if (!m) ({ Et("Lună închisă") }) else if (d.facturare?.gata == true) ({ mic("Fă factura", Icons.AutoMirrored.Outlined.NoteAdd) { if (d.cont.acces) { d.pentruIncasare = o; nav.du("docnou/0") } else nav.du("abonament") } }) else null) { nav.laOperatiune(d, o) } }
    parte("Plăți fără factură", x.totalPlatiFara, x.platiFara, null) { o -> Rand(o.explicatie, "${scurta(o.data, d.azi)}, ${o.document}", o.suma.text, sub2 = { mic("Fotografiază factura", Icons.Outlined.PhotoCamera) { fotografiaza(o) } }) { nav.laOperatiune(d, o) } }
    item { Nota("Lista se face din facturi și din extrasul bancar. Cu cât extrasul e mai nou, cu atât e mai exactă.") }
    if (x.incasariFara.isNotEmpty()) item { Nota("La o încasare fără factură poți scrie și numărul bonului sau spui că nu e venit: apasă pe ea, apoi Modifică.") }
}

// ---- facturile din Oblio

@Composable fun FacturaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val l = rememberLucru()
    val ziua = remember { mutableStateOf(d.azi) }; var data by ziua; TineZiua(d.azi, ziua)
    val intreaba = remember { mutableStateOf<Intrebare?>(null) }; val dinBanca = remember { mutableStateOf<DinBanca?>(null) }; Intreaba(intreaba); IntreabaBanca(dinBanca)
    var mod by remember { mutableStateOf(Mod.banca) }
    var suma by remember { mutableStateOf(d.deIncasat.firstOrNull { it.id == id }?.rest?.text.orEmpty()) }
    var ramas by remember { mutableStateOf<String?>(null) }
    var gata by remember { mutableStateOf(false) }
    var platita by remember { mutableStateOf(false) }
    ramas?.let { m -> Mesaj(m) { ramas = null } }
    val f = d.deIncasat.firstOrNull { it.id == id }
    val o = d.facturi?.firstOrNull { it.id == id }
    fun trimite(serie: String, numar: String) = l.fa {
        val c = d.contOblio() ?: return@fa
        val s = d.oblio.trimiteSPV(d.oblio.autentifica(c.email, c.cheie), c.firma.cif, serie, numar); d.reiaFacturi()
        if (!s.trimisa) throw EroareCuMesaj("Factura nu a ajuns în SPV. ${s.text}")
    }
    LaunchedEffect(gata) { if (gata) nav.popBackStack() }
    val r = f?.dinRegistru
    suspend fun marcheaza(f: FacturaDeIncasat, z: Zi, s: Bani, m: Mod, stiute: Int) { platita = false; d.lunaRegistru = z.an * 12 + z.luna - 1; val x = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, z, s, m, f.document)), stiute) }; if (x == null) gata = true else ramas = x }
    fun trece(f: FacturaDeIncasat, s: Bani, alta: Int?) { val z = data; val m = mod; val n = d.laFel(f.id, z, s); intreaba.cuLuna(d, z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o") { inainte -> l.fa {
        d.modifica { inainte(it).incasareDinFactura(z, f.document, f.client.ifEmpty { "Client" }, s, m, alta).first }; marcheaza(f, z, s, m, n) } } }
    /** Banii au venit deja prin extras: încasarea de acolo ia numărul facturii. */
    fun leaga(f: FacturaDeIncasat, o: Operatiune) { val n = d.laFel(f.id, o.data, o.suma); intreaba.cuLuna(d, o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o") { inainte -> l.fa {
        d.modifica { inainte(it).puneFactura(o.id, f.document, o.explicatie) }; marcheaza(f, o.data, o.suma, o.mod, n) } } }
    if (platita && f != null) Foaie({ if (!l.merge) platita = false }) {
        H2("A plătit?", "${f.client}, ${f.document}"); SumaCamp("Suma, lei", suma) { suma = it }
        Segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { mod = it }; CampData("Data plății", data, d.azi) { data = it }
        Nota("Intră în registru ca venit și se marchează încasată în Oblio.")
        ButonLat("Trece încasarea", Icons.Outlined.Check, 'p', lucreaza = l.merge) { l.erori.incearca {
            val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită.")
            if (s > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${f.rest.text} lei.")
            dinBanca.cauta(d, f.client, s, f.emisa, mod, { o -> leaga(f, o) }) { alta -> trece(f, s, alta) }
        } }
    }
    Ecran("Factura ${o?.document.orEmpty()}".trim(), { if (!l.merge) nav.inapoi() }, "Din Oblio", jos = if (f == null || r == null && !f.inLei) null else ({
        if (r != null) Buton("Marchează în Oblio", Icons.Outlined.Check, 'p', Modifier.weight(1f), lucreaza = l.merge) { l.fa { val m = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document))) }; if (m == null) gata = true else ramas = m } }
        else Buton("Trece încasarea", Icons.Outlined.Payments, 'p', Modifier.weight(1f), lucreaza = l.merge) { if (d.cont.acces) platita = true else nav.du("abonament") }
    })) {
        if (f == null) {
            if (o != null) { cart { Pereche("Client", o.client); Pereche("Stare", "Plătită"); if (o.inSPV == false) Rand("Trimite în SPV", ico = { Patrat(Icons.AutoMirrored.Outlined.Send, 1, 40.dp) }, sageata = true, activ = !l.merge) { trimite(o.serie, o.numar) } } }
            else item { Gol(Icons.Outlined.SearchOff, "Factura nu mai e în listă", "Întoarce-te la Facturi și actualizează.") }
            return@Ecran
        }
        val z = f.intarziere(d.azi)
        item { CapFactura(f.client, f.rest, if (f.inLei) null else f.moneda, listOfNotNull(if (f.rest == f.total) null else "Rest din ${f.total.text}", f.scadenta?.let { if (z > 0) "Întârzie ${zile(z)}" else "De plătit până pe ${ziLunga(it, d.azi)}" }).joinToString(". "), f.link?.let { u -> { l.erori.incearca { Export.pagina(context, u) } } }) }
        cart("Unde a ajuns", linie = false) { PasiFacuti(listOfNotNull(Triple("Emisă", f.emisa?.let { ziLunga(it, d.azi) }, true), f.inSPV?.let { Triple("Trimisă în SPV", if (it) null else d.netrimise.firstOrNull { x -> x.id == id }?.termen?.let { y -> "Până pe ${ziLunga(y, d.azi)}" }, it) }, Triple("Încasată", if (r != null) "Plata de ${r.suma.text} lei din ${r.data.text} e în registru. Mai trebuie marcată în Oblio." else "Când vin banii, o treci aici", false))) }
        cart {
            if (f.inSPV == false) Rand("Trimite în SPV", "Pleacă prin contul tău Oblio", ico = { Patrat(Icons.AutoMirrored.Outlined.Send, 1, 40.dp) }, sageata = true, activ = !l.merge) { trimite(f.serie, f.numar) }
            f.link?.let { u -> Rand("Deschide factura", "Pe pagina ei din Oblio", ico = { Patrat(Icons.Outlined.OpenInBrowser, s = 40.dp) }, sageata = true) { l.erori.incearca { Export.pagina(context, u) } } }
            if (r == null) Rand("Trimite un mesaj de reamintire", "WhatsApp, email sau altundeva", ico = { Patrat(Icons.Outlined.Share, s = 40.dp) }, sageata = true) { l.erori.incearca { Export.trimiteText(context, f.mesaj(d.evidenta!!.nume)) } }
        }
        if (r == null && !f.inLei) item { Nota("Factura e în ${f.moneda}. Când se plătește, adaugă încasarea din Registru, în lei la cursul BNR, și marcheaz-o în Oblio.") }
        item { Nota("O factură greșită se corectează sau se stornează din Oblio.") }
    }
}
/** Capul unei facturi: clientul, suma și foița care deschide PDF-ul. */
@Composable fun CapFactura(client: String, suma: Bani, moneda: String?, detaliu: String, pdf: (() -> Unit)?) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cobalt).padding(20.dp, 18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { T(client, gros = 700, c = Color.White); if (moneda == null) SumaMare(suma, 38, Color.White, Modifier.padding(top = 7.dp, bottom = 5.dp)) else NumarMare(suma.text.replace("-", "−"), " $moneda", 34, Color.White, Modifier.padding(top = 7.dp, bottom = 5.dp)); if (detaliu.isNotEmpty()) T(detaliu, marime = 14, c = Color.White) }
    if (pdf != null) Box(Modifier.clip(RoundedCornerShape(7.dp)).clickable(onClickLabel = "Deschide PDF-ul", role = Role.Button, onClick = pdf).semantics { this[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription] = listOf("Deschide PDF-ul") }) { Foita(66.dp, 88.dp, true) }
}

@Composable fun FacturaNouaEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val l = rememberLucru()
    val cont = remember { runCatching { d.contOblio() }.getOrNull() }
    var serii by remember { mutableStateOf<List<SerieOblio>?>(null) }
    var clienti by remember { mutableStateOf<List<ClientFactura>>(emptyList()) }
    var client by remember { mutableStateOf(ClientFactura("", nou = true)) }
    var descriere by remember { mutableStateOf("") }
    var suma by remember { mutableStateOf("") }
    var scadenta by remember { mutableStateOf(d.azi.plus(15)) }
    var serie by remember { mutableStateOf("") }
    var spv by remember { mutableStateOf(true) }
    var cheie by remember { mutableStateOf(UUID.randomUUID().toString()) }
    /** Trimisă, dar fără răspuns: până nu aflăm dacă s-a emis, nu se schimbă nimic la ea. */
    var asteapta by remember { mutableStateOf<FacturaNoua?>(null) }
    var stiute by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirma by remember { mutableStateOf<FacturaNoua?>(null) }
    var gata by remember { mutableStateOf<String?>(null) }

    fun incarca() = l.citeste {
        val c = cont ?: return@citeste
        val t = d.oblio.autentifica(c.email, c.cheie)
        val s = d.oblio.serii(t, c.firma.cif)
        clienti = d.oblio.clienti(t, c.firma.cif).sortedBy { it.nume.lowercase() }
        serie = s.firstOrNull()?.nume.orEmpty(); serii = s
    }
    fun emite(n: FacturaNoua) = l.fa { withContext(NonCancellable) {
        val c = cont ?: return@withContext
        d.reiaFacturi()
        val gasita = if (asteapta != null) n.regasita(d.facturi!!, stiute)?.let { FacturaEmisa(it.serie, it.numar, it.link) } else { stiute = d.facturi!!.map { it.id }.toSet(); null }
        val t = d.oblio.autentifica(c.email, c.cheie)
        val e = gasita ?: try { d.oblio.emite(t, c.firma.cif, n) } catch (x: java.io.IOException) {
            if (x is RefuzOblio) { asteapta = null; cheie = UUID.randomUUID().toString(); throw x }
            asteapta = n; throw EroareCuMesaj("Oblio nu a răspuns. Apasă Verifică factura ca să aflăm dacă s-a emis.")
        }
        asteapta = null; cheie = UUID.randomUUID().toString()
        val problema = if (!spv) null else try { d.oblio.trimiteSPV(t, c.firma.cif, e.serie, e.numar).let { if (it.trimisa) null else it.text } } catch (x: java.io.IOException) { x.mesaj }
        try { d.reiaFacturi() } catch (_: java.io.IOException) { }
        gata = if (problema == null) "Factura ${e.document} e emisă" + if (spv) " și trimisă în SPV." else "." else "Factura ${e.document} e emisă, dar nu a ajuns în SPV. $problema O poți trimite din factura ei."
    } }
    LaunchedEffect(Unit) { incarca() }
    confirma?.let { n -> Foaie({ confirma = null }) {
        H2("Emiți factura?", "După emitere se corectează doar prin stornare, din Oblio."); DeEmis(n.client.nume.trim(), n.client.cif, n.suma)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Mai verific", m = Modifier.weight(1f)) { confirma = null }; Buton("Emite", Icons.Outlined.Check, 'p', Modifier.weight(1f)) { confirma = null; emite(n) } }
    } }
    gata?.let { m -> Mesaj(m, buton = "Gata") { gata = null; nav.popBackStack() } }

    val s = serii; val a = asteapta
    Ecran("Factură nouă", { if (!l.merge) nav.inapoi() }, "În contul tău Oblio", bara = if (s == null || a != null) null else ({
        BaraTotal("Total", Bani.citeste(suma) ?: Bani.zero, null, "Emite factura", l.merge) { val n = FacturaNoua(client, descriere, Bani.citeste(suma) ?: Bani.zero, d.azi, scadenta, serie, cheie); l.erori.incearca { n.lipsa?.let { throw EroareCuMesaj(it) }; confirma = n } }
    })) {
        if (s == null) { if (cont == null) faraOblio(nav) else if (l.incarca) item { Roata() } else item { ButonLat("Încearcă din nou", Icons.Outlined.Refresh) { incarca() } }; return@Ecran }
        if (a != null) {
            item { Atentie("Verifică: dacă există deja, o arătăm, iar dacă nu, se emite acum. Nu iese de două ori.", "Oblio nu a răspuns, deci nu știm dacă factura s-a emis.") }
            cart { Pereche("Client", a.client.nume); Pereche("Pentru ce", a.descriere); Pereche("Suma", "${a.suma.text} lei") }
            item { ButonLat("Verifică factura", fel = 'p', lucreaza = l.merge) { emite(a) } }
            return@Ecran
        }
        cart("Client", linie = false) {
            if (!client.nou) CardClient(client.nume, client.cif.ifEmpty { "Din Oblio" }) { client = ClientFactura("", nou = true) }
            else {
                Campuri(4.dp, 8.dp) { CampText("Numele clientului", client.nume) { client = client.copy(nume = it) } }
                val c = client.nume.trim().simplificat
                if (c.length >= 2 || clienti.size <= 5) for (x in clienti.filter { c in it.nume.simplificat || c in it.cif.simplificat }.take(5)) Rand(x.nume, listOf(x.cif, x.oras).filter { it.isNotEmpty() }.joinToString(", "), ico = { Litera(x.nume, 40.dp, cul.pal, cul.text) }) { client = x }
                if (c.length >= 2) Campuri(12.dp) {
                    CampText("CUI, dacă e firmă", client.cif, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii)) { client = client.copy(cif = it) }
                    if (client.cif.isBlank()) { Doua({ m -> CampText("Județ", client.judet, m = m) { client = client.copy(judet = it) } }) { m -> CampText("Localitate", client.oras, m = m) { client = client.copy(oras = it) } }; CampText("Adresă", client.adresa) { client = client.copy(adresa = it) } }
                }
            }
        }
        cart("Factura", linie = false) {
            Campuri(4.dp) {
                CampText("Pentru ce", descriere) { descriere = it }
                Doua({ m -> CampBani("Suma, lei", suma, m) { suma = it } }) { m -> CampData("De plătit până la", scadenta, m = m) { scadenta = it } }
                if (s.size > 1) Alegere("Seria", serie, s.map { it.nume to "${it.nume} ${it.urmatorul}".trim() }) { serie = it }
            }
            if (s.size == 1) Pereche("Numărul, pus de Oblio", "${s[0].nume} ${s[0].urmatorul}".trim())
            Comutator("Trimite și în SPV", spv) { spv = it }
        }
        item { Nota("Se emite în contul tău Oblio, cu datele firmei de acolo. Venitul intră în registru abia când e plătită.") }
    }
}
/** Bara albastră de jos, cu totalul și emiterea. */
@Composable fun BaraTotal(titlu: String, total: Bani, moneda: String?, buton: String, lucreaza: Boolean, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Cobalt).padding(18.dp, 14.dp, 18.dp, 16.dp).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { T(titlu, marime = 13.5, gros = 650, c = Color.White); if (moneda == null) SumaMare(total, 31, Color.White, Modifier.padding(top = 3.dp)) else NumarMare(total.text, " $moneda", 29, Color.White, Modifier.padding(top = 3.dp)) }
    Buton(buton, Icons.AutoMirrored.Outlined.Send, 'o', lucreaza = lucreaza, margini = 22.dp, apasa = apasa)
}
@Composable fun DeEmis(client: String, detaliu: String, suma: Bani, moneda: String? = null) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cul.card2).padding(18.dp, 16.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(client, gros = 700); if (detaliu.isNotEmpty()) T(detaliu, marime = 14, c = cul.stins) }; if (moneda == null) SumaMare(suma, 25) else NumarMare(suma.text, " $moneda", 24) }
@Composable fun CardClient(nume: String, detaliu: String, schimba: () -> Unit) = Row(Modifier.fillMaxWidth().padding(16.dp, 14.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Litera(nume, 48.dp, Cerneala, Color.White); Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { T(nume, marime = 17, gros = 700, rand = 1.3); T(detaliu, marime = 14, c = cul.stins) }; T("Schimbă", Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Alege alt client", onClick = schimba).padding(4.dp, 12.dp), 15, 700, cul.prim) }
