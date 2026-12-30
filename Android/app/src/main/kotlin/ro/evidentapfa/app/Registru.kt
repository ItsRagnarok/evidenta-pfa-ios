package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

@Composable fun RegistruEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    var index by rememberSaveable { mutableIntStateOf(d.azi.an * 12 + d.azi.luna - 1) }
    val an = index / 12
    val l = index % 12 + 1
    val ops = remember(e, index) { e.registru.cronologic(an, l).reversed() }
    val t = remember(e, index) { e.registru.totaluri(an, l) }
    val inchisa = e.registru.esteInchisa(an, l)
    var meniu by remember { mutableStateOf(false) }
    var inchide by remember { mutableStateOf(false) }
    var deStornat by remember { mutableStateOf<Operatiune?>(null) }
    var deSters by remember { mutableStateOf<Operatiune?>(null) }
    if (inchide) Confirma("Închizi luna ${Zi.luni[l - 1]}?", "Nu vei mai putea adăuga, modifica sau șterge operațiuni în ea sau în lunile dinainte. Nu se poate redeschide.", "Închide luna", false, { inchide = false }) { erori.incearca { d.modifica { it.inchideLuna(an, l) } } }
    deStornat?.let { o -> Confirma("Stornezi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se adaugă o înregistrare cu minus, la data de azi.", "Stornează", renunta = { deStornat = null }) { erori.incearca { d.modifica { it.storneaza(o.id, d.azi, "corecție") } } } }
    deSters?.let { o -> Confirma("Ștergi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se șterge și documentul atașat.", "Șterge", renunta = { deSters = null }) { erori.incearca { d.sterge(o.id) } } }

    Ecran("Registru", actiuni = {
        IconButton({ meniu = true }) { Icon(Icons.Outlined.MoreVert, "Acțiuni") }
        DropdownMenu(meniu, { meniu = false }) {
            @Composable fun rand(t: String, i: androidx.compose.ui.graphics.vector.ImageVector, f: () -> Unit) = DropdownMenuItem({ Text(t) }, { meniu = false; f() }, leadingIcon = { Icon(i, null) })
            rand("Importă extrasul bancar", Icons.Outlined.AccountBalance) { nav.du(if (d.cont.acces) "extras" else "abonament") }
            rand("Importă din Oblio", Icons.Outlined.Download) { nav.du(if (d.cont.acces) "oblio" else "abonament") }
            rand("Facturi", Icons.Outlined.Description) { nav.du(if (d.cont.acces) "facturi" else "abonament") }
            if (ops.isNotEmpty()) {
                rand("Registrul lunii (PDF)", Icons.Outlined.PictureAsPdf) { erori.incearca { Export.trimite(c, Export.registru(c, e, an, l)) } }
                rand("Exportă luna (CSV)", Icons.Outlined.TableChart) { erori.incearca { Export.trimite(c, Export.csv(c, e, an, l)) } }
            }
            if (!inchisa) rand("Închide luna", Icons.Outlined.Lock) { inchide = true }
        }
    }, locJos = 96.dp) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ index-- }) { Icon(Icons.Outlined.ChevronLeft, "Luna precedentă") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text("${Zi.luni[l - 1].replaceFirstChar(Char::uppercase)} $an", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text(if (inchisa) "lună închisă" else "lună deschisă", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    IconButton({ index++ }) { Icon(Icons.Outlined.ChevronRight, "Luna următoare") }
                }
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { Totalul("Încasări", t.incasari.suma, Cobalt, Color.White, Modifier.weight(1f)); Totalul("Plăți", t.plati.suma, Pal, Cerneala, Modifier.weight(1f)) }
            }
        }
        if (ops.isEmpty()) { item { Gol(Icons.Outlined.Inbox, "Nimic în această lună", "Adaugă prima încasare sau plată cu butonul de jos.") }; return@Ecran }
        item { Text(if (inchisa) "Luna e închisă. Corectezi doar prin stornare." else "Apasă pe o operațiune ca să o modifici.", Modifier.padding(horizontal = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        item {
            Surface(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), MaterialTheme.colorScheme.surfaceContainer) {
                Column { ops.forEachIndexed { i, o ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                    Rand(o, e, { nav.du("adauga/${o.id}") }, { deStornat = o }, { deSters = o }) { f -> erori.incearca { Export.deschide(c, f) } }
                } }
            }
        }
    }
}

@Composable private fun Totalul(t: String, b: Bani, fond: Color, c: Color, m: Modifier) = Column(m.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(fond).padding(14.dp).semantics(mergeDescendants = true) {}) {
    Text(t, color = c, style = MaterialTheme.typography.bodyMedium)
    Text(b.text, color = c, style = (if (b.text.length > 10) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable private fun Rand(o: Operatiune, e: Evidenta, modifica: () -> Unit, storneaza: () -> Unit, sterge: () -> Unit, vezi: (java.io.File) -> Unit) {
    val d = LocalDepozit.current
    val r = e.registru
    val stornata = r.esteStornata(o.id)
    val doc = d.document(o.id)
    val sePoate = r.sePoateModifica(o.id)
    var meniu by remember { mutableStateOf(false) }
    Row(Modifier.clickable(sePoate, onClickLabel = "Modifică", onClick = modifica).padding(start = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(o.explicatie, textDecoration = if (stornata) TextDecoration.LineThrough else null)
            Text(detaliu(o), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (o.origine != Origine.romania && o.storneaza == null) Eticheta("De declarat în D301")
        }
        if (doc != null) IconButton({ vezi(doc) }) { Icon(Icons.Outlined.AttachFile, "Vezi documentul") }
        else if (o.cereFactura && !stornata) Icon(Icons.Outlined.Warning, "Lipsește factura", Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.tertiary)
        val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
        Text((if (plus) "+" else "−") + o.suma.abs.text, color = if (plus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = stilSuma())
        Box {
            IconButton({ meniu = true }) { Icon(Icons.Outlined.MoreVert, "Acțiuni pentru ${o.explicatie}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(meniu, { meniu = false }) {
                if (sePoate) DropdownMenuItem({ Text("Modifică") }, { meniu = false; modifica() })
                if (o.storneaza == null && !stornata) DropdownMenuItem({ Text("Stornează") }, { meniu = false; storneaza() })
                if (r.sePoateSterge(o.id)) DropdownMenuItem({ Text("Șterge", color = MaterialTheme.colorScheme.error) }, { meniu = false; sterge() })
                if (stornata) DropdownMenuItem({ Text("Este stornată") }, { meniu = false }, enabled = false)
            }
        }
    }
}
private fun detaliu(o: Operatiune) = "${o.data.zi} ${o.data.lunaScurta}, ${o.document}" + when (val f = o.fel) {
    FelOperatiune.Venit -> ""
    FelOperatiune.IncasareNeimpozabila -> ", nu e venit"
    FelOperatiune.PlataNedeductibila -> if (o.categorie == Categorie.echipament) ", se amortizează" else ", nu se scade"
    is FelOperatiune.Cheltuiala -> when (f.deducere) { Deducere.Integral -> ", se scade integral"; Deducere.ProtocolLimitat -> ", protocol"; else -> ", se scad ${o.dedusDirect.text}" }
}
