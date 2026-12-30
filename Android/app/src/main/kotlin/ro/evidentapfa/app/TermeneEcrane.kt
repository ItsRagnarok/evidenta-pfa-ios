package ro.evidentapfa.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

@Composable fun RandTermen(t: Termen, azi: Zi, gata: Boolean, m: Modifier = Modifier, apasa: () -> Unit) {
    val zile = t.data.numar - azi.numar
    Row(m.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = apasa).padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Patrat(if (zile <= 14 && !gata) Portocaliu else Pal, 64.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${t.data.zi}", fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold); Text(t.data.lunaScurta, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) } }
        Column(Modifier.weight(1f)) {
            Text(t.fel.titlu, fontWeight = FontWeight.SemiBold)
            Text(if (gata) "Făcut" else t.fel.detaliu + when { zile < 0 -> ". Termen trecut."; zile == 0 -> ". Azi."; zile == 1 -> ". Mâine."; zile <= 14 -> ". Peste $zile zile."; else -> "." }, color = if (gata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(if (gata) Icons.Outlined.CheckCircle else Icons.Outlined.ChevronRight, null, tint = if (gata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun TermeneEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val t = d.termeneViitoare(e)
    var stare by rememberSaveable { mutableStateOf<String?>(null) }
    fun programeaza() { stare = if (d.cont.previzualizare) "Asta e doar o previzualizare." else Amintiri.programeaza(c, t.filter { !e.esteGata(it) }) }
    val permisiune = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { programeaza() }
    Ecran("Termene") {
        grup(subsol = "Apasă pe un termen ca să vezi ce ai de făcut, pas cu pas.") { for (x in t) RandTermen(x, d.azi, e.esteGata(x), Modifier.padding(horizontal = 12.dp)) { nav.du("termen/${x.cheie}") } }
        grup(subsol = "Facturi, numerar, cheltuieli, plafon TVA, închiderea activității: când, ce și unde.") { RandText("Cum fac?", Icons.AutoMirrored.Outlined.HelpOutline, sageata = true) { nav.du("cumfac") } }
        grup(subsol = stare ?: "Primești câte o notificare cu 7 zile și cu o zi înainte.") { RandText("Amintește-mi", Icons.Outlined.Notifications) { if (Build.VERSION.SDK_INT >= 33) permisiune.launch(Manifest.permission.POST_NOTIFICATIONS) else programeaza() } }
        item { Nota("Lista e pentru neplătitori de TVA, fără angajați. Termenul pentru e-Factura apare pe Acasă, dacă ești conectat la Oblio legat la SPV.") }
    }
}

/** Un termen, explicat: ce faci, unde, cu ce sume. */
@Composable fun GhidTermen(nav: NavHostController, cheie: String) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val t = remember(cheie) { d.termeneViitoare(e).firstOrNull { it.cheie == cheie } } ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val an = t.anulVenitului
    val (la, ll) = t.lunaDeclarata
    Ecran(t.fel.scurt, { nav.inapoi() }) {
        grup {
            Column(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(6.dp)) {
                Text("Până pe ${t.data.text}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(t.explicatie)
            }
            Comutator("Am făcut asta", e.esteGata(t)) { g -> erori.incearca { d.modifica { it.bifeaza(t, g) } } }
        }
        when (t.fel) {
            Termen.Fel.d212 -> e.taxe(an)?.let { x -> grup("Sumele tale, estimate") {
                RandSuma("Sănătate (CASS)", (x.cass + x.diferentaCASS).text); RandSuma("Pensie (CAS)", x.cas.text); RandSuma("Impozit pe venit", x.impozit.text); RandSuma("De plătit", "${x.total.text} lei", tare = true)
                RandText("Valorile pentru formular", Icons.Outlined.Description, sageata = true) { nav.du("declaratie/$an") }
            } }
            Termen.Fel.d301, Termen.Fel.d390 -> { val a = e.achizitiiExterne(la, ll, t.fel == Termen.Fel.d390); val baza = a.totalDe { it.suma }
                grup("Sumele tale, orientativ", "Calculate din ce ai plătit. În declarație treci suma de pe factură, la cursul BNR din ziua facturii, aceeași în D301 și în D390.") {
                    for (o in a) RandSuma(o.explicatie, o.suma.text, "${o.data.zi} ${o.data.lunaScurta}, ${o.document}")
                    RandSuma("Total cumpărat", baza.text, tare = true)
                    if (t.fel == Termen.Fel.d301) RandSuma("TVA de plătit, ${Praguri.cotaTVA}%", "${baza.procent(Praguri.cotaTVA).rotunjitLaLeu.text} lei", tare = true)
                } }
            Termen.Fel.inventar -> grup(subsol = "Durează câteva minute. Ai nevoie de extrasul de cont din 31 decembrie.") { RandText("Completează și fă PDF-ul", Icons.Outlined.EditNote, sageata = true) { nav.du("inventar/$an") } }
            Termen.Fel.evidentaFiscala -> grup("Registrul pe $an") {
                for (r in e.randuriEvidentaFiscala(an)) RandSuma(r.text, r.valoare.text, tare = r.total)
                RandText("Fă PDF-ul", Icons.Outlined.PictureAsPdf) { erori.incearca { Export.trimite(c, Export.evidentaFiscala(c, e, an, d.azi)) } }
            }
            Termen.Fel.d204 -> grup("Sumele tale") { RandSuma("Venitul net al întreprinderii", e.situatie(an).venitNet.text); RandSuma("Partea ta, ${e.cota}%", e.venitNetPropriu(an).text, tare = true) }
        }
        grup("Ce faci, pas cu pas") { Pasi(t.pasi(e)) }
        if (t.linkuri.isNotEmpty()) grup("Unde") { Linkuri(t.linkuri, erori) }
        t.nota?.let { item { Nota(it) } }
    }
}
@Composable private fun Linkuri(l: List<LinkGhid>, erori: Erori) { val c = LocalContext.current; for (x in l) RandText(x.titlu, Icons.Outlined.OpenInBrowser) { erori.incearca { Export.pagina(c, x.adresa) } } }

@Composable fun CumFacEcran(nav: NavHostController) {
    val real = LocalDepozit.current.evidenta?.profil?.regim != Regim.norma
    var cauta by rememberSaveable { mutableStateOf("") }
    Ecran("Cum fac?", { nav.inapoi() }) {
        item { OutlinedTextField(cauta, { cauta = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp), placeholder = { Text("Caută, de exemplu factură") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (cauta.isNotEmpty()) IconButton({ cauta = "" }) { Icon(Icons.Outlined.Close, "Șterge căutarea") } }) }
        val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        for ((t, s) in g) grup(t) { for (x in s) RandText(x.titlu, x.simbol, sageata = true) { nav.du("subiect/${x.id}") } }
        if (g.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
    }
}
@Composable fun SubiectEcran(nav: NavHostController, id: String) {
    val s = CumFac.subiect(id) ?: return
    val erori = rememberErori()
    Ecran(s.titlu, { nav.inapoi() }) {
        grup("Când") { Text(s.cand, Modifier.padding(16.dp, 8.dp)) }
        grup("Ce faci") { Pasi(s.pasi) }
        s.atentie?.let { x -> grup("Atenție") { Text(x, Modifier.padding(16.dp, 8.dp)) } }
        if (s.linkuri.isNotEmpty()) grup("Unde") { Linkuri(s.linkuri, erori) }
        item { Nota("Sursa: ${s.sursa}.") }
    }
}

@Composable fun InventarEcran(nav: NavHostController, an: Int) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val i = remember { e.inventar(an) }
    fun t(b: Bani) = if (b > Bani.zero) b.text else ""
    var banca by rememberSaveable { mutableStateOf(t(i.banca)) }
    var numerar by rememberSaveable { mutableStateOf(t(i.numerar)) }
    var creante by rememberSaveable { mutableStateOf(t(i.creante)) }
    var datorii by rememberSaveable { mutableStateOf(t(i.datorii)) }
    val bunuri = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver({ it.flatMap { (a, b) -> listOf(a, b) } }, { l -> l.chunked(2).map { it[0] to it[1] }.toMutableStateList() })) { i.bunuri.map { it.nume to t(it.valoare) }.toMutableStateList() }
    Ecran("Inventar $an", { nav.inapoi() }) {
        val sold = e.soldDinRegistru(Zi(an, 12, 31))
        grup("Bani la 31 decembrie $an", "Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală.") { CampBani("Sold în bancă, lei", banca) { banca = it }; CampBani("Numerar, lei", numerar) { numerar = it } }
        grup("Facturi nerezolvate", "De încasat: emise și neplătite de clienți. De plătit: primite și neachitate de tine.") { CampBani("De încasat, lei", creante) { creante = it }; CampBani("De plătit, lei", datorii) { datorii = it } }
        grup("Bunuri folosite în activitate", "Cele de peste 5.000 lei, trecute la Echipament, apar singure în document.") {
            bunuri.forEachIndexed { k, (n, v) -> key(k) {
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { CampText("Ce este, de exemplu imprimantă", n) { bunuri[k] = it to v } }; IconButton({ bunuri.removeAt(k) }) { Icon(Icons.Outlined.Delete, "Șterge bunul") } }
                CampBani("Valoare, lei", v) { bunuri[k] = n to it }
            } }
            RandText("Adaugă un bun", Icons.Outlined.Add) { bunuri += "" to "" }
        }
        item { ButonMare("Salvează și fă PDF-ul") { erori.incearca {
            fun b(s: String) = if (s.isEmpty()) Bani.zero else Bani.citeste(s) ?: throw EroareCuMesaj("Suma „$s” nu este scrisă corect.")
            d.modifica { it.cuInventar(Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { x -> x.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) }), an) }
            Export.trimite(c, Export.inventar(c, d.evidenta!!, an))
        } } }
    }
}
