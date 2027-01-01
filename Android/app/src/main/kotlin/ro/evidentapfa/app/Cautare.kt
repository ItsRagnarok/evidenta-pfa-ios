package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

private class Gasit(val simbol: ImageVector, val titlu: String, val detaliu: String, val suma: String = "", val plus: Boolean = false, val urgent: Boolean = false, val mergi: () -> Unit)

/** Căutarea din tot ce are omul: facturi, clienți, registru, întrebări și ecrane. */
@Composable fun CautareEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val e = d.evidenta ?: return
    var text by rememberSaveable { mutableStateOf("") }; val focus = remember { FocusRequester() }
    var facturi by remember { mutableStateOf(emptyList<DocumentFactura>()) }; var clienti by remember { mutableStateOf(emptyList<ParteFactura>()) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    /** Cât vin paginile mai vechi, și dacă au venit toate. */ var vin by remember { mutableStateOf(false) }; var toate by remember { mutableStateOf(true) }
    // Fără internet se caută în ce e pe telefon.
    LaunchedEffect(Unit) { if (d.cont.areFacturare) try { if (d.facturare == null) d.iaFacturare(); if (d.facturare?.gata == true) { vin = true; toate = false; clienti = d.clientii(); d.toateEmise(null) { l, t -> facturi = l; toate = t } } } catch (_: java.io.IOException) { } finally { vin = false } }
    val c = text.trim().simplificat; fun are(vararg s: String) = s.any { c in it.simplificat }
    /** Suma se găsește și scrisă fără punctul miilor. */
    fun scrise(b: Bani) = arrayOf(b.text, b.text.replace(".", ""))
    fun du(r: String) = nav.du(if (d.cont.acces) r else "abonament")
    // În ianuarie declarația care urmează e cea pe anul încheiat, iar anul ales în Taxe e și el la îndemână.
    val declaratii = listOf(e.anDeDeclarat(d.azi), d.an).distinct().map { an -> Gasit(Icons.Outlined.Percent, "Declarația unică pe $an", "") { nav.du("declaratie/$an") } }.toTypedArray()
    val ecrane = listOf(Gasit(Icons.AutoMirrored.Outlined.NoteAdd, "Factură nouă", "") { du("docnou/0") }, Gasit(Icons.Outlined.Download, "Încasare nouă", "") { du("adauga/0?fel=incasare") }, Gasit(Icons.Outlined.Payments, "Plată nouă", "") { du("adauga/0?fel=plata") }, Gasit(Icons.Outlined.AccountBalance, "Extras bancar", "") { du("extras") }, *declaratii, Gasit(Icons.Outlined.CalendarMonth, "Termene", "") { nav.du("termene") },
        Gasit(Icons.AutoMirrored.Outlined.List, "Registru", "") { nav.sari("registru") }, Gasit(Icons.Outlined.CompareArrows, "Facturi și plăți", "") { nav.laFacturi(d, "plati") }, Gasit(Icons.Outlined.Percent, "Taxe", "") { nav.sari("taxe") }, Gasit(Icons.Outlined.Download, "Import din Oblio", "") { du("oblio") }, Gasit(Icons.Outlined.Description, "Clienți, produse și setările facturilor", "") { nav.du("facturare") }, Gasit(Icons.Outlined.Settings, "Setări", "") { nav.du("setari") }, Gasit(Icons.Outlined.CreditCard, "Abonament", "") { nav.du("abonament") }, Gasit(Icons.AutoMirrored.Outlined.FactCheck, "Verifică registrul", "") { nav.du("verificare") })
    val g: List<Pair<String, List<Gasit>>> = if (c.length < 2) listOf("Mergi la" to ecrane.take(6)) else { val cl = clienti.filter { are(it.nume, it.cui, it.oras) }.take(3)
        // Facturile din Oblio și cele neplătite se știu și fără server.
        val stiute = facturi.map { it.document }.toSet(); val dat = d.deIncasat.filter { it.document !in stiute && are(it.document, it.client, *scrise(it.rest)) }
        listOf("Facturi" to facturi.filter { are(it.document, it.client, *scrise(Bani(it.total))) }.take(4).map { x -> Gasit(Icons.Outlined.Description, "${x.document}, ${x.client}", x.etichetaCorecta(d.azi) ?: if (x.tip == "factura") "De încasat" + (x.scadenta?.let(Zi::iso)?.let { " până pe ${scurta(it, d.azi)}" } ?: "") else x.numeTip, Bani(x.total).text) { nav.du("doc/${x.id}") } } + dat.take(3).map { x -> Gasit(Icons.Outlined.Description, "${x.document}, ${x.client}", "De încasat", x.rest.text) { nav.du(rutaFacturii(x.id)) } },
            "Clienți" to cl.map { x -> Gasit(Icons.Outlined.AccountCircle, x.nume, x.detaliu) { nav.du("clientf/${x.id}") } },
            "Registru" to e.registru.operatiuni.asReversed().filter { are(it.explicatie, it.document, *scrise(it.suma)) }.take(5).map { o -> val p = o.fel.esteIncasare == (o.suma > Bani.zero); Gasit(if (o.fel.esteIncasare) Icons.Outlined.Download else Icons.Outlined.Payments, o.explicatie, "${o.data.text}, ${o.document}", (if (p) "+" else "−") + o.suma.abs.text, p) { nav.laOperatiune(d, o) } },
            "Ce poți face" to cl.take(1).map { x -> Gasit(Icons.AutoMirrored.Outlined.NoteAdd, "Factură nouă pentru ${x.nume}", "Cu datele lui deja puse", urgent = true) { d.pentruClient = x; du("docnou/0") } } + ecrane.filter { are(it.titlu) }.take(4),
            "Cum fac?" to CumFac.grupe.flatMap { it.subiecte }.filter { (e.areReal(d.azi) || !it.doarReal) && it.contine(text) }.take(3).map { x -> Gasit(x.simbol, x.titlu, x.cand) { nav.du("subiect/${x.id}") } }).filter { it.second.isNotEmpty() } }
    Column(Modifier.fillMaxSize().background(cul.fond).safeDrawingPadding()) {
        Row(Modifier.padding(16.dp, 8.dp, 12.dp, 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { CampCauta("Client, factură, sumă sau întrebare", text, Modifier.weight(1f).focusRequester(focus)) { text = it }; T("Închide", Modifier.clickable(role = Role.Button) { nav.inapoi() }.padding(6.dp, 14.dp), gros = 700, c = cul.prim) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
            for ((t, l) in g) item(t) { Column { T(t, Modifier.padding(4.dp, 14.dp, 4.dp, 8.dp).semantics { heading() }, 14, 700, cul.stins); Cart { for (x in l) Rand(x.titlu, x.detaliu.ifEmpty { null }, x.suma.ifEmpty { null }, ico = { Patrat(x.simbol, if (x.urgent) 1 else 0, 40.dp) }, sageata = x.suma.isEmpty(), plus = x.plus, apasa = x.mergi) } } }
            if (g.isEmpty()) item { if (vin) Gol(Icons.Outlined.Search, "Caut și în facturile mai vechi", "Durează câteva secunde.") else Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt nume, alt număr sau altă sumă." + if (toate) "" else " Facturile mai vechi nu au venit toate; le găsești în Facturi.") }
        }
    }
}
