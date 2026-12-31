package ro.evidentapfa.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.evidentapfa.core.*
import java.util.UUID

fun zile(n: Int) = if (n == 1) "o zi" else if (n % 100 in 1..19) "$n zile" else "$n de zile"

@Composable fun Fir(titlu: String, valoare: String) = Column(Modifier.fillMaxWidth().padding(18.dp, 8.dp)) { Text(titlu, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall); Text(valoare) }
private fun LazyListScope.faraOblio(nav: NavHostController) {
    item { Gol(Icons.Outlined.Description, "Leagă întâi Oblio", "Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată.") }
    item { ButonMare("Leagă Oblio") { nav.du("oblio") } }
}

/** Ce lucrează pe rând cu Oblio: o singură cerere odată și fără plecare din ecran la jumătatea ei. */
class Lucru(val erori: Erori, private val porneste: (suspend () -> Unit) -> Unit) { var merge by mutableStateOf(false); fun fa(f: suspend () -> Unit) { if (!merge) { merge = true; porneste { try { erori.incearca { f() } } finally { merge = false } } } } }
@Composable fun rememberLucru(): Lucru { val c = rememberCoroutineScope(); val e = rememberErori(); val l = remember { Lucru(e) { f -> c.launch { f() } } }; BackHandler(l.merge) { }; return l }

/** Toate facturile: cele făcute aici și cele neplătite din Oblio. */
@Composable fun FacturiEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val l = rememberLucru()
    val oblio = remember { runCatching { d.contOblio() }.getOrNull() != null }
    var tip by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("factura") }
    var documente by remember { mutableStateOf<List<DocumentFactura>?>(null) }
    var dupa by remember { mutableStateOf<String?>(null) }
    var primite by remember { mutableStateOf<List<FacturaPrimita>?>(null) }; var ascunse by remember { mutableStateOf(false) }
    suspend fun documentele(maiMult: Boolean = false) {
        if (d.facturare?.gata != true) return
        if (tip == "primite") { val x = FacturaPrimita.lista(d.cont.api("GET", "/primite" + if (maiMult) "?dupa=${java.net.URLEncoder.encode(dupa!!, "UTF-8")}" else "")); primite = if (maiMult) primite.orEmpty() + x.facturi else x.facturi; dupa = x.dupa; return }
        val (x, y) = DocumentFactura.lista(d.cont.api("GET", "/facturi?tip=$tip" + if (maiMult) "&dupa=${java.net.URLEncoder.encode(dupa!!, "UTF-8")}" else "")); documente = if (maiMult) documente.orEmpty() + x else x; dupa = y
    }
    suspend fun ia() { d.iaFacturare(); d.reiaProprii(); documentele(); if (oblio) d.reiaFacturi() }
    LaunchedEffect(Unit) { l.fa { if (d.cont.areFacturare) { d.iaFacturare(); d.reiaProprii(); documentele() } else d.facturare = Facturare(); if (oblio && d.facturi == null) d.reiaFacturi() } }
    // Lista se ia când se termină ce era în lucru; o singură încercare pentru fiecare filă, ca o eroare să nu se repete la nesfârșit.
    var luata by remember { mutableStateOf(tip) }
    LaunchedEffect(tip, l.merge) { if (tip != luata && !l.merge) { luata = tip; l.fa { documentele() } } }
    val f = d.facturare; val gata = f?.gata == true; val context = LocalContext.current
    Ecran("Facturi", { if (!l.merge) nav.inapoi() }, actiuni = { if (gata) IconButton({ nav.du("facturare") }) { Icon(Icons.Outlined.Settings, "Setările facturilor") }; if (gata || oblio) IconButton({ l.fa { ia() } }, enabled = !l.merge) { Icon(Icons.Outlined.Refresh, "Actualizează") } }) {
        if (f == null || oblio && !gata && d.facturi == null) {
            if (l.merge) item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } } else item { Gol(Icons.Outlined.ErrorOutline, "Facturile nu au venit", "Apasă Actualizează ca să încerci din nou.") }
            return@Ecran
        }
        if (!gata && !oblio) {
            if (!d.cont.areFacturare) { faraOblio(nav); return@Ecran }
            item { Gol(Icons.Outlined.Description, "Fă facturile direct de aici", "Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura.") }
            item { ButonMare("Pornește facturarea") { nav.du(if (d.cont.acces) "facturare" else "abonament") } }
            grup(null, "Dacă facturezi deja în Oblio și vrei să rămâi acolo, legi contul și le vezi aici.") { RandText("Folosesc Oblio", Icons.Outlined.Link, sageata = true) { nav.du("oblio") } }
            grup { RandText("Facturi și plăți", Icons.Outlined.CompareArrows, "Ce e plătit, ce nu și ce nu are factură", sageata = true) { nav.du("plati") } }
            return@Ecran
        }
        val x = d.deIncasat
        if (x.isNotEmpty()) grup { val z = x.count { it.intarziere(d.azi) > 0 }; RandSuma("De încasat", "${FacturaDeIncasat.totalLei(x).text} lei", (if (x.size == 1) "O factură neplătită" else "${x.size} facturi neplătite") + if (z == 0) "" else if (z == 1) ", una întârziată" else ", $z întârziate", tare = true) }
        grup { RandText("Facturi și plăți", Icons.Outlined.CompareArrows, "Ce e plătit, ce nu și ce nu are factură", sageata = true) { nav.du("plati") } }
        if (gata) {
            item { ButonMare("Factură nouă") { nav.du(if (d.cont.acces) "docnou/0" else "abonament") } }
            item { Segmente(tip, listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe") + if (f?.anaf?.disponibil == true) listOf("primite" to "Primite") else emptyList()) { tip = it; documente = null; primite = null } }
            if (tip == "primite") primitele(nav, d, l, primite, dupa, ascunse, { ascunse = it }, { l.fa { documentele(true) } }) { l.fa { val y = FacturaPrimita.lista(d.cont.api("POST", "/primite")); primite = y.facturi; dupa = y.dupa; context.spune(if (y.noi == 0) "Nimic nou" else if (y.noi == 1) "A venit o factură" else "Au venit ${y.noi} facturi") } }
            val y = documente
            if (y != null && y.isEmpty()) item { Gol(Icons.Outlined.Inbox, if (tip == "factura") "Nicio factură încă" else if (tip == "proforma") "Nicio proformă încă" else "Nicio chitanță încă", if (tip == "chitanta") "Chitanța se face din factura plătită în numerar." else "Apasă Factură nouă. Durează sub un minut.") }
            if (!y.isNullOrEmpty()) grup {
                for (z in y) RandFactura(z.client, z.document + (if (z.tip == "storno") ", storno" else "") + ", " + (Zi.iso(z.emisa)?.let { scurta(it, d.azi) } ?: ""), Bani(z.total).text + if (z.moneda == "RON") "" else " ${z.moneda}", z.eticheta(d.azi), z.stare == "intarziata" || z.spv == false && z.stare in setOf("neplatita", "emisa")) { nav.du("doc/${z.id}") }
                if (dupa != null) RandText("Arată mai multe", Icons.Outlined.Add, activ = !l.merge) { l.fa { documentele(true) } }
            }
        }
        if (oblio) {
            val o = x.filter { !it.id.startsWith("tc-") }
            if (o.isEmpty()) { if (gata) grup("De încasat din Oblio") { RandText("Toate facturile din Oblio sunt plătite", Icons.Outlined.CheckCircle) } else item { Gol(Icons.Outlined.CheckCircle, "Nimic de încasat", "Toate facturile tale din Oblio sunt plătite.") } }
            else grup(if (gata) "De încasat din Oblio" else null) { for (y in o) {
                val z = y.intarziere(d.azi); val pal = y.dinRegistru != null || z == 0 && y.inSPV == true
                RandFactura(y.client, y.document + (y.scadenta?.let { ", scadentă pe ${scurta(it, d.azi)}" } ?: ""), y.rest.text + if (y.inLei) "" else " ${y.moneda}", if (y.dinRegistru != null) "Plătită, de marcat în Oblio" else if (z > 0) "Întârziată ${zile(z)}" else if (y.inSPV == false) "Netrimisă în SPV" else if (y.inSPV == true) "În SPV" else null, !pal) { nav.du("factura/${y.id}") }
            } }
            if (!gata) { item { ButonMare("Factură nouă", lucreaza = l.merge) { nav.du(if (d.cont.acces) "facturanoua" else "abonament") } }; if (d.cont.areFacturare) grup(null, "Cu o serie nouă, fără alt program. Clienții din Oblio se aduc cu o apăsare.") { RandText("Facturează direct din ȚinCont", Icons.Outlined.AutoAwesome, sageata = true) { nav.du(if (d.cont.acces) "facturare" else "abonament") } } }
        }
    }
}
/** Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură. */
@Composable fun PlatiEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); val e = d.evidenta ?: return
    var primite by remember { mutableStateOf<List<FacturaPrimita>?>(null) }; var toate by remember { mutableStateOf(setOf<String>()) }
    suspend fun ia() {
        val y = mutableListOf<FacturaPrimita>(); var dupa: String? = null
        if (d.cont.areFacturare) {
            d.iaFacturare(); d.reiaProprii()
            if (d.facturare?.gata == true && d.facturare?.anaf?.disponibil == true) do { val x = FacturaPrimita.lista(d.cont.api("GET", "/primite" + (dupa?.let { "?dupa=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""))); y += x.facturi; dupa = x.dupa } while (dupa != null && x.facturi.isNotEmpty() && y.size < 1_000)
        }
        primite = y
    }
    LaunchedEffect(Unit) { l.fa { ia() } }
    Ecran("Facturi și plăți", { if (!l.merge) nav.inapoi() }, actiuni = { IconButton({ l.fa { ia() } }, enabled = !l.merge) { Icon(Icons.Outlined.Refresh, "Actualizează") } }) {
        val p = primite
        if (p == null) { if (l.merge) item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } } else item { Gol(Icons.Outlined.ErrorOutline, "Facturile nu au venit", "Apasă Actualizează ca să încerci din nou.") }; return@Ecran }
        val x = FacturiSiPlati(e.registru, d.deIncasat, p, d.azi) { d.document(it) != null || d.cont.areDocument(it) }
        if (x.totulSePotriveste) item { Gol(Icons.Outlined.CheckCircle, "Totul se potrivește", "Nicio factură neplătită și nicio mișcare fără factură în ultimele 12 luni.") }
        fun <T> parte(titlu: String, total: Bani, lista: List<T>, subsol: String, rand: @Composable (T) -> Unit) {
            if (lista.isEmpty()) return; val tot = titlu in toate || lista.size <= 9
            grup("$titlu: ${total.text} lei", subsol) { for (y in if (tot) lista else lista.take(8)) rand(y); if (!tot) RandText("Arată toate cele ${lista.size}", Icons.Outlined.Add) { toate = toate + titlu } }
        }
        // Din lunile închise se vede, dar nu se mai poate schimba.
        val miscare: @Composable (Operatiune) -> Unit = { o -> val poate = e.registru.sePoateModifica(o.id); RandFactura(o.explicatie, scurta(o.data, d.azi), o.suma.text, if (poate) null else "Lună închisă", false, poate) { nav.du("adauga/${o.id}") } }
        parte("De primit de la clienți", x.totalDePrimit, x.dePrimit, "Când apar banii în extras, factura se marchează plătită.") { f ->
            val z = f.intarziere(d.azi); RandFactura(f.client, f.document + (f.scadenta?.let { ", scadentă pe ${scurta(it, d.azi)}" } ?: ""), f.rest.text + if (f.inLei) "" else " ${f.moneda}", if (z > 0) "Întârziată ${zile(z)}" else null, true) { nav.du(if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}") }
        }
        parte("De plătit la furnizori", x.totalDePlatit, x.dePlatit, "Vin din SPV. După ce plătești, apasă factura și trece-o la cheltuieli.") { f ->
            val par = f.id in x.parPlatite; RandFactura(f.nume, f.numar + (f.scadenta?.let(Zi::iso)?.let { ", scadentă pe ${scurta(it, d.azi)}" } ?: ""), f.plata.text + if (f.moneda == "RON") "" else " ${f.moneda}", if (par) "Pare plătită deja" else f.eticheta(d.azi).takeIf { it != "Nouă" }, !par) { nav.du("primita/${f.id}") }
        }
        parte("Bani intrați fără factură", x.totalIncasariFara, x.incasariFara, "Apasă încasarea și scrie numărul facturii sau al bonului. Dacă nu e venit din activitate, oprești asta tot acolo.") { o -> miscare(o) }
        parte("Plăți fără factură", x.totalPlatiFara, x.platiFara, "Apasă plata și atașează factura. Fără ea nu e cheltuială.") { o -> miscare(o) }
        grup(null, "Lista se face din facturi și din extrasul bancar. Cu cât extrasul e mai nou, cu atât e mai exactă.") { RandText("Importă extrasul bancar", Icons.Outlined.AccountBalance, sageata = true) { nav.du(if (d.cont.acces) "extras" else "abonament") } }
    }
}
/** Facturile de la furnizori, venite din e-Factura. */
private fun LazyListScope.primitele(nav: NavHostController, d: Depozit, l: Lucru, lista: List<FacturaPrimita>?, dupa: String?, ascunse: Boolean, arata: (Boolean) -> Unit, maiMulte: () -> Unit, cauta: () -> Unit) {
    val legat = d.facturare?.anaf?.legat == true; if (lista == null) return
    if (lista.isEmpty() && !legat) { item { Gol(Icons.Outlined.Inbox, "Facturile de la furnizori vin singure", "Conectezi o dată SPV și le vezi aici pe toate, timp de 12 luni. Le treci la cheltuieli dintr-o apăsare.") }; item { ButonMare("Conectează SPV") { nav.du("facturare") } }; return }
    val v = if (ascunse) lista else lista.filter { it.stare != "ascunsa" }
    if (v.isEmpty()) item { Gol(Icons.Outlined.Inbox, "Nicio factură primită încă", "Le căutăm singuri de câteva ori pe zi. ANAF le arată la câteva minute după ce le trimite furnizorul.") }
    grup(null, "Le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.") {
        for (x in v) { val trecuta = d.evidenta?.registru?.let(x::inRegistru) != null; RandFactura(x.nume, x.numar + (Zi.iso(x.emisa)?.let { ", " + scurta(it, d.azi) } ?: ""), Bani(x.total).text + if (x.moneda == "RON") "" else " ${x.moneda}", x.eticheta(d.azi, trecuta), x.stare == "noua" && x.seCheltuie && !trecuta) { nav.du("primita/${x.id}") } }
        if (dupa != null) RandText("Arată mai multe", Icons.Outlined.Add, activ = !l.merge, apasa = maiMulte)
        if (legat) RandText("Caută acum în SPV", Icons.Outlined.Refresh, activ = !l.merge, apasa = cauta)
        if (lista.any { it.stare == "ascunsa" }) Comutator("Arată și cele ascunse", ascunse, arata)
    }
}
fun scurta(z: Zi, azi: Zi) = "${z.zi} ${z.lunaScurta}" + if (z.an == azi.an) "" else " ${z.an}"
@Composable private fun RandFactura(client: String, detaliu: String, suma: String, eticheta: String?, tare: Boolean, activ: Boolean = true, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(activ, onClick = apasa).padding(18.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(client, maxLines = 2); Text(detaliu, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall); if (eticheta != null) if (tare) Eticheta(eticheta) else Eticheta(eticheta, Pal) }
    Spacer(Modifier.width(8.dp)); Text(suma, style = stilSuma())
}

@Composable fun FacturaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val l = rememberLucru()
    var data by remember { mutableStateOf(d.azi) }
    var mod by remember { mutableStateOf(Mod.banca) }
    var suma by remember { mutableStateOf(d.deIncasat.firstOrNull { it.id == id }?.rest?.text.orEmpty()) }
    var ramas by remember { mutableStateOf<String?>(null) }
    var gata by remember { mutableStateOf(false) }
    ramas?.let { m -> AlertDialog({ ramas = null }, { TextButton({ ramas = null }) { Text("Am înțeles") } }, text = { Text(m) }) }
    val f = d.deIncasat.firstOrNull { it.id == id }
    val o = d.facturi?.firstOrNull { it.id == id }
    @Composable fun trimite(serie: String, numar: String) = RandText("Trimite în SPV", Icons.AutoMirrored.Outlined.Send, activ = !l.merge) { l.fa {
        val c = d.contOblio() ?: return@fa
        val s = d.oblio.trimiteSPV(d.oblio.autentifica(c.email, c.cheie), c.firma.cif, serie, numar); d.reiaFacturi()
        if (!s.trimisa) throw EroareCuMesaj("Factura nu a ajuns în SPV. ${s.text}")
    } }
    LaunchedEffect(gata) { if (gata) nav.popBackStack() }
    Ecran(o?.document?.ifEmpty { null } ?: "Factură", { if (!l.merge) nav.inapoi() }) {
        if (f == null) {
            if (o != null) grup { Fir("Client", o.client); Fir("Stare", "Plătită"); if (o.inSPV == false) trimite(o.serie, o.numar) }
            else item { Gol(Icons.Outlined.SearchOff, "Factura nu mai e în listă", "Întoarce-te la Facturi și actualizează.") }
            return@Ecran
        }
        val z = f.intarziere(d.azi)
        grup {
            Fir("Client", f.client); Fir(if (f.rest == f.total) "De plată" else "Rest de plată din ${f.total.text}", "${f.rest.text} ${if (f.inLei) "lei" else f.moneda}")
            f.emisa?.let { Fir("Emisă", it.text) }; f.scadenta?.let { Fir("De plătit până la", it.text + if (z > 0) ", întârzie ${zile(z)}" else "") }
            f.link?.let { u -> RandText("Deschide factura", Icons.Outlined.OpenInBrowser) { l.erori.incearca { Export.pagina(context, u) } } }
            if (f.inSPV == false) trimite(f.serie, f.numar)
            if (f.dinRegistru == null) RandText("Trimite un mesaj de reamintire", Icons.Outlined.Share) { l.erori.incearca { Export.trimiteText(context, f.mesaj(d.evidenta!!.nume)) } }
        }
        val r = f.dinRegistru
        if (r != null) {
            item { Nota("Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru. Mai trebuie marcată în Oblio.") }
            item { ButonMare("Marchează în Oblio", lucreaza = l.merge) { l.fa { val m = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document))) }; if (m == null) gata = true else ramas = m } } }
        } else if (!f.inLei) item { Nota("Factura e în ${f.moneda}. Când se plătește, adaugă încasarea din Registru, în lei la cursul BNR, și marcheaz-o în Oblio.") }
        else {
            grup("A fost plătită", "Intră în registru ca venit și se marchează încasată în Oblio.") {
                CampData("Data plății", data, d.azi) { data = it }
                CampBani("Suma, lei", suma) { suma = it }
                Box(Modifier.padding(16.dp, 8.dp)) { Segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { mod = it } }
            }
            item { ButonMare("Trece încasarea", lucreaza = l.merge) { if (!d.cont.acces) nav.du("abonament") else l.fa {
                val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită.")
                if (s > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${f.rest.text} lei.")
                d.modifica { it.incasare(data, f.document, f.client.ifEmpty { "Client" }, s, mod).first }
                val m = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, data, s, mod, f.document))) }
                if (m == null) gata = true else ramas = m
            } } }
        }
        item { Nota("O factură greșită se corectează sau se stornează din Oblio.") }
    }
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

    fun incarca() = l.fa {
        val c = cont ?: return@fa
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
    confirma?.let { n -> Confirma("Emiți factura?", "${n.client.nume.trim()}, ${n.suma.text} lei. După emitere se corectează doar prin stornare, din Oblio.", "Emite", false, { confirma = null }) { emite(n) } }
    gata?.let { m -> AlertDialog({ gata = null; nav.popBackStack() }, { TextButton({ gata = null; nav.popBackStack() }) { Text("Gata") } }, text = { Text(m) }) }

    Ecran("Factură nouă", { if (!l.merge) nav.inapoi() }) {
        val s = serii
        if (s == null) {
            if (cont == null) faraOblio(nav) else if (l.merge) item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } } else item { ButonMare("Încearcă din nou") { incarca() } }
            return@Ecran
        }
        asteapta?.let { n ->
            item { Nota("Oblio nu a răspuns, deci nu știm dacă factura s-a emis. Verifică: dacă există deja, o arătăm, iar dacă nu, se emite acum. Nu iese de două ori.") }
            grup { Fir("Client", n.client.nume); Fir("Pentru ce", n.descriere); Fir("Suma", "${n.suma.text} lei") }
            item { ButonMare("Verifică factura", lucreaza = l.merge) { emite(n) } }
            return@Ecran
        }
        grup("Client") {
            if (!client.nou) { Fir(client.cif.ifEmpty { "Din Oblio" }, client.nume); RandText("Alege alt client", Icons.Outlined.SwapHoriz) { client = ClientFactura("", nou = true) } }
            else {
                CampText("Numele clientului", client.nume) { client = client.copy(nume = it) }
                val c = client.nume.trim().simplificat
                if (c.length >= 2 || clienti.size <= 5) for (x in clienti.filter { c in it.nume.simplificat || c in it.cif.simplificat }.take(5)) RandText(x.nume, Icons.Outlined.AccountCircle, listOf(x.cif, x.oras).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }) { client = x }
                if (c.length >= 2) {
                    CampText("CUI, dacă e firmă", client.cif, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii)) { client = client.copy(cif = it) }
                    if (client.cif.isBlank()) { CampText("Județ", client.judet) { client = client.copy(judet = it) }; CampText("Localitate", client.oras) { client = client.copy(oras = it) }; CampText("Adresă", client.adresa) { client = client.copy(adresa = it) } }
                }
            }
        }
        grup("Factura") {
            CampText("Pentru ce", descriere) { descriere = it }
            CampBani("Suma, lei", suma) { suma = it }
            CampData("De plătit până la", scadenta) { scadenta = it }
            if (s.size > 1) Alegere("Seria", serie, s.map { it.nume to "${it.nume} ${it.urmatorul}".trim() }) { serie = it } else s.firstOrNull()?.let { Fir("Numărul, pus de Oblio", "${it.nume} ${it.urmatorul}".trim()) }
            Comutator("Trimite și în SPV", spv) { spv = it }
        }
        item { ButonMare("Emite factura", lucreaza = l.merge) { val n = FacturaNoua(client, descriere, Bani.citeste(suma) ?: Bani.zero, d.azi, scadenta, serie, cheie); l.erori.incearca { n.lipsa?.let { throw EroareCuMesaj(it) }; confirma = n } } }
        item { Nota("Se emite în contul tău Oblio, cu datele firmei de acolo. Venitul intră în registru abia când e plătită.") }
    }
}
