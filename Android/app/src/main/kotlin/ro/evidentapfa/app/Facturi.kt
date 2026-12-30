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

@Composable private fun Fir(titlu: String, valoare: String) = Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) { Text(titlu, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall); Text(valoare) }
private fun LazyListScope.faraOblio(nav: NavHostController) {
    item { Gol(Icons.Outlined.Description, "Leagă întâi Oblio", "Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată.") }
    item { ButonMare("Leagă Oblio") { nav.du("oblio") } }
}

/** Ce lucrează pe rând cu Oblio: o singură cerere odată și fără plecare din ecran la jumătatea ei. */
private class Lucru(val erori: Erori, private val porneste: (suspend () -> Unit) -> Unit) { var merge by mutableStateOf(false); fun fa(f: suspend () -> Unit) { if (!merge) { merge = true; porneste { try { erori.incearca { f() } } finally { merge = false } } } } }
@Composable private fun rememberLucru(): Lucru { val c = rememberCoroutineScope(); val e = rememberErori(); val l = remember { Lucru(e) { f -> c.launch { f() } } }; BackHandler(l.merge) { }; return l }

@Composable fun FacturiEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val l = rememberLucru()
    val legat = remember { runCatching { d.contOblio() }.getOrNull() != null }
    LaunchedEffect(Unit) { if (legat && d.facturi == null) l.fa { d.reiaFacturi() } }
    Ecran("Facturi", { if (!l.merge) nav.inapoi() }, actiuni = { if (legat) IconButton({ l.fa { d.reiaFacturi() } }, enabled = !l.merge) { Icon(Icons.Outlined.Refresh, "Actualizează") } }) {
        if (d.facturi == null) {
            if (!legat) faraOblio(nav) else if (l.merge) item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() } } else item { Gol(Icons.Outlined.ErrorOutline, "Facturile nu au venit", "Apasă Actualizează ca să încerci din nou.") }
            return@Ecran
        }
        val f = d.deIncasat
        if (f.isEmpty()) item { Gol(Icons.Outlined.CheckCircle, "Nimic de încasat", "Toate facturile tale din Oblio sunt plătite.") }
        else {
            grup { RandSuma("De încasat", "${FacturaDeIncasat.totalLei(f).text} lei", if (f.size == 1) "O factură emisă, neplătită încă" else "${f.size} facturi emise, neplătite încă", tare = true) }
            grup {
                for (x in f) Row(Modifier.fillMaxWidth().clickable { nav.du("factura/${x.id}") }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val z = x.intarziere(d.azi)
                    Column(Modifier.weight(1f)) {
                        Text(x.client, maxLines = 2)
                        Text(x.document + (x.scadenta?.let { ", scadentă pe ${it.zi} ${it.lunaScurta}" + if (it.an == d.azi.an) "" else " ${it.an}" } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        when { x.dinRegistru != null -> Eticheta("Plătită, de marcat în Oblio", Pal); z > 0 -> Eticheta("Întârziată ${zile(z)}"); x.inSPV == false -> Eticheta("Netrimisă în SPV"); x.inSPV == true -> Eticheta("În SPV", Pal) }
                    }
                    Spacer(Modifier.width(8.dp)); Text(x.rest.text + if (x.inLei) "" else " ${x.moneda}", style = stilSuma())
                }
            }
        }
        item { ButonMare("Factură nouă", lucreaza = l.merge) { nav.du(if (d.cont.acces) "facturanoua" else "abonament") } }
    }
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
