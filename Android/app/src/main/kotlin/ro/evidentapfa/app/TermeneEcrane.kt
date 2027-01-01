package ro.evidentapfa.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

fun Evidenta.pasiFacuti(cheie: String, n: Int) = (0 until n).count { pasGata("$cheie#$it") }
private fun peste(z: Int) = when { z < 0 -> "a trecut"; z == 0 -> "azi"; z == 1 -> "mâine"; else -> zile(z) }
/** Inventarul se face după 31 decembrie, cu extrasul de atunci, deci ziua lui trecută nu înseamnă că ai întârziat. */
private fun Termen.cand(azi: Zi) = (data.numar - azi.numar).let { if (it < 0 && fel == Termen.Fel.inventar) "de făcut" else peste(it) }
/** Ce scrie sub numele termenului: suma, când o știm, altfel ce e de făcut. */
private fun Termen.peScurt(e: Evidenta) = when (fel) {
    Termen.Fel.d212 -> e.taxe(anulVenitului)?.let { "${it.total.text} lei, prin SPV" } ?: "Prin SPV"
    Termen.Fel.inventar -> "Confirmi soldurile și bunurile"; Termen.Fel.evidentaFiscala -> "Îl faci înainte de declarație"; else -> e.detaliuTVA(this) ?: fel.detaliu
}
@Composable fun RandTermen(t: Termen, d: Depozit, e: Evidenta, cuZile: Boolean = false, apasa: () -> Unit) { val z = t.data.numar - d.azi.numar
    Rand(t.titlu, (if (!cuZile && z <= 14) mareLa(if (z <= 1) t.cand(d.azi) else "peste ${zile(z)}") + ". " else "") + t.peScurt(e), ico = { PatratZi(t.data, z <= 3, if (cuZile) 50.dp else 46.dp) }, dr = if (cuZile && z <= 45) ({ Et(t.cand(d.azi), if (z <= 3) 'o' else if (z <= 14) 'a' else 'n') }) else null, sageata = !cuZile || z > 45, apasa = apasa) }

@Composable fun TermeneEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current; val erori = rememberErori()
    val (gata, t) = e.termeneDeAratat(d.azi).partition { e.esteGata(it) }
    var amintiri by remember { mutableStateOf(false) }; var stare by rememberSaveable { mutableStateOf<String?>(null) }
    fun programeaza() { stare = if (d.cont.previzualizare) "Asta e doar o previzualizare." else Amintiri.programeaza(c, t) }
    val permisiune = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { programeaza() }
    if (amintiri) Foaie({ amintiri = false }) { H2("Să nu uiți", "Cu 7 zile și cu o zi înainte de fiecare termen.")
        Cart {
            Rand("Amintește-mi pe telefon", stare ?: "Primești câte o notificare, la ora 9", ico = { Patrat(Icons.Outlined.Notifications) }) { if (Build.VERSION.SDK_INT >= 33) permisiune.launch(Manifest.permission.POST_NOTIFICATIONS) else programeaza() }
            Rand("Pune termenele în calendar", "Google Calendar, Samsung sau altul", ico = { Patrat(Icons.Outlined.Event) }, sageata = true) { amintiri = false; erori.incearca { Export.deschide(c, Export.calendar(c, t.filter { it.data >= d.azi }, d.azi)) } }
        } }
    Ecran("Termene", { nav.inapoi() }, act = { IB(Icons.Outlined.NotificationsActive, "Amintește-mi") { amintiri = true } }) {
        class R(val z: Zi, val rand: @Composable () -> Unit)
        val toate = (t.map { x -> R(x.data) { RandTermen(x, d, e, true) { nav.du("termen/${x.cheie}") } } } + d.netrimise.map { f -> R(f.termen) { val z = f.termen.numar - d.azi.numar; Rand("${f.document} în e-Factura", f.client, ico = { PatratZi(f.termen, z <= 3, 50.dp) }, dr = { Et(peste(z), if (z <= 3) 'o' else 'a') }) { nav.du(rutaFacturii(f.id)) } } }).sortedBy { it.z.numar }
        if (toate.isEmpty()) item { Gol(Icons.Outlined.CheckCircle, "Totul e făcut", "Următoarele termene apar aici.") }
        val acum = d.azi.an * 12 + d.azi.luna
        for ((k, l) in toate.groupBy { val i = it.z.an * 12 + it.z.luna; if (it.z.numar - d.azi.numar <= 3) "Acum" else if (i <= acum + 1) "În ${it.z.numeLuna}" else "Mai încolo" }) cart(k) { for (x in l) x.rand() }
        if (gata.isNotEmpty()) cart("Făcute") { for (x in gata) Rand(x.titlu, "până pe ${ziLunga(x.data, d.azi)}", ico = { Patrat(Icons.Outlined.Check, 2) }) { nav.du("termen/${x.cheie}") } }
        cart { Rand("Cum fac?", "Facturi, numerar, cheltuieli, TVA", ico = { Patrat(Icons.AutoMirrored.Outlined.HelpOutline) }, sageata = true) { nav.du("cumfac") } }
        item { Nota("Lista e pentru neplătitori de TVA, fără angajați.") }
    }
}

/** Pași care se bifează. Bifele stau în evidență, lângă termen, deci se văd și în browser. */
@Composable fun PasiBifati(cheie: String, l: List<String>, erori: Erori) { val d = LocalDepozit.current; val e = d.evidenta ?: return
    Column { l.forEachIndexed { i, x -> val k = "$cheie#$i"; val gata = e.pasGata(k)
        if (i > 0) androidx.compose.material3.HorizontalDivider(color = cul.linie)
        Row(Modifier.fillMaxWidth().toggleable(gata, role = Role.Checkbox) { v -> erori.incearca { d.modifica { it.bifeazaPas(k, v) } } }.padding(18.dp, 14.dp), Arrangement.spacedBy(14.dp)) { Bifa(gata)
            // Prima propoziție spune ce faci; restul, cum.
            val (ce, cum) = x.indexOf(". ").let { p -> if (p in 1..90) x.take(p) to x.drop(p + 2) else x.removeSuffix(".") to null }
            Column(Modifier.weight(1f).padding(top = 2.dp)) { T(ce, gros = 650, rand = 1.35, c = if (gata) cul.stins else Color.Unspecified); if (cum != null) T(cum, marime = 14.5, c = cul.stins, rand = 1.4) } } } } }

/** Un termen, explicat: ce faci, unde, cu ce sume. */
@Composable fun GhidTermen(nav: NavHostController, cheie: String) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    // Nu din lista de afișat: un termen trecut iese din ea imediat ce e bifat.
    // Din verificare se poate deschide și declarația unui an mai vechi.
    val t = remember(cheie) { val an = Zi.iso(cheie.substringAfter('-'))?.an ?: d.azi.an; (an - 1..an).flatMap { e.termene(it) }.firstOrNull { it.cheie == cheie } }
    val c = LocalContext.current
    val erori = rememberErori()
    if (t == null) { Ecran("Termen", { nav.inapoi() }) { item { Gol(Icons.Outlined.Event, "Termenul nu mai este în listă", "Vezi termenele care urmează în Termene.") } }; return }
    val an = t.anulVenitului
    val fisa = remember(e, t, d.azi) { e.fisaTVA(t, d.azi) }; val copiat = remember { mutableStateOf<String?>(null) }; val z = t.data.numar - d.azi.numar; val gata = e.esteGata(t); val p = t.pasi(e)
    Ecran(t.titlu, { nav.inapoi() }, fisa?.antet ?: if (z < 0 && t.fel == Termen.Fel.inventar) "La ${ziLunga(t.data, d.azi)}. Îl faci acum, cu extrasul de cont" else "Până pe ${ziLunga(t.data, d.azi)}, ${if (z < 0) "termenul a trecut" else if (z <= 1) peste(z) else "mai sunt ${zile(z)}"}", jos = {
        Buton(if (gata) "Făcut. Apasă ca să anulezi" else "Am făcut tot", Icons.Outlined.Check, if (gata) 's' else 'p', Modifier.weight(1f)) { erori.incearca { d.modifica { it.bifeaza(t, !gata) } } }
    }) {
        if (fisa != null) { declaratiaTVA(t, fisa, e, d, nav, c, erori, copiat); return@Ecran }
        item { T(t.explicatie, Modifier.padding(horizontal = 6.dp)) }
        fun pasi() = cart("Bifezi pe rând", act = { Et("${e.pasiFacuti(t.cheie, p.size)} din ${p.size}", 'b') }) { PasiBifati(t.cheie, p, erori) }
        // La acestea pașii vorbesc despre PDF-ul „de mai sus”, deci el stă deasupra lor.
        val susPDF = t.fel == Termen.Fel.inventar || t.fel == Termen.Fel.evidentaFiscala; if (!susPDF) pasi()
        when (t.fel) {
            Termen.Fel.d212 -> e.taxe(an)?.let { x -> cart("Sumele tale, estimate") {
                Pereche("Sănătate (CASS)", (x.cass + x.diferentaCASS).text); Pereche("Pensie (CAS)", x.cas.text); Pereche("Impozit pe venit", x.impozit.text); RandTotal("De plătit", "${x.total.text} lei")
                Rand("Valorile pentru formular", "De copiat, una câte una", ico = { Patrat(Icons.Outlined.Description, s = 40.dp) }, sageata = true) { nav.du("declaratie/$an") }
            } }
            Termen.Fel.d301, Termen.Fel.d390 -> Unit   // au ecranul lor, mai sus
            Termen.Fel.inventar -> cart { Rand("Completează și fă PDF-ul", "Durează câteva minute. Ai nevoie de extrasul de cont din 31 decembrie.", ico = { Patrat(Icons.Outlined.EditNote, 1) }, sageata = true) { nav.du("inventar/$an") } }
            Termen.Fel.evidentaFiscala -> cart("Registrul pe $an") {
                for (r in e.randuriEvidentaFiscala(an)) if (r.total) RandTotal(r.text, r.valoare.text) else Pereche(r.text, r.valoare.text)
                Rand("Fă PDF-ul", ico = { Patrat(Icons.Outlined.PictureAsPdf, s = 40.dp) }, sageata = true) { erori.incearca { Export.trimite(c, Export.evidentaFiscala(c, e, an, d.azi)) } }
            }
            Termen.Fel.d204 -> cart("Sumele tale") { Pereche("Venitul net al întreprinderii", e.situatie(an).venitNet.text); RandTotal("Partea ta, ${e.cota}%", e.venitNetPropriu(an).text) }
        }
        if (susPDF) pasi()
        if (t.linkuri.isNotEmpty()) cart { Linkuri(t.linkuri, erori) }
        t.nota?.let { item { Nota(it) } }
    }
}
@Composable private fun Linkuri(l: List<LinkGhid>, erori: Erori) { val c = LocalContext.current; for (x in l) Rand(x.titlu, ico = { Patrat(Icons.Outlined.OpenInNew, s = 40.dp) }, sageata = true) { erori.incearca { Export.pagina(c, x.adresa) } } }
/** Numărul formularului ANAF spre care duce un link; null dacă e altă pagină. Formularele se completează doar pe calculator. */
private val LinkGhid.formular get() = listOf("301", "390", "700").firstOrNull { CumFac.formular(it).adresa == adresa }

@Composable fun CumFacEcran(nav: NavHostController) {
    val real = LocalDepozit.current.let { it.evidenta?.areReal(it.azi) != false }
    var cauta by rememberSaveable { mutableStateOf("") }
    Ecran("Cum fac?", { nav.inapoi() }) {
        item { CampCauta("Caută, de exemplu motorină", cauta) { cauta = it } }
        val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        for ((t, s) in g) cart(t, cheie = t) { for (x in s) Rand(x.titlu, ico = { Patrat(x.simbol, s = 40.dp) }, sageata = true) { nav.du("subiect/${x.id}") } }
        if (g.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
    }
}
@Composable fun SubiectEcran(nav: NavHostController, id: String) {
    val s = CumFac.subiect(id) ?: return; val d = LocalDepozit.current; val c = LocalContext.current
    val erori = rememberErori()
    /** Ce poate face omul din aplicație, imediat după ce a citit. */
    val actiune: Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>? = when (id) {
        "efactura", "factura" -> Triple(if (id == "efactura" && d.netrimise.isNotEmpty()) "Vezi facturile netrimise" else "Vezi facturile", Icons.Outlined.Description) { nav.laFacturi(d, "emise") }
        "lunar" -> Triple("Deschide registrul", Icons.AutoMirrored.Outlined.List) { nav.sari("registru") }
        "cheltuieli", "mixt", "echipament", "numerar" -> Triple("Adaugă o plată", Icons.Outlined.Add) { nav.du(if (d.cont.acces) "adauga/0?fel=plata" else "abonament") }
        else -> null
    }
    Ecran("", { nav.inapoi() }, jos = actiune?.let { (t, i, f) -> { Buton(t, i, 'p', Modifier.weight(1f), apasa = f) } }) {
        item { Column(Modifier.padding(horizontal = 4.dp)) { Patrat(s.simbol, s = 58.dp, fond = Cobalt, c = Color.White); T(s.titlu, Modifier.padding(top = 16.dp).semantics { heading() }, 33, 850, strans = -.04, rand = 1.08); T(s.cand, Modifier.padding(top = 8.dp), 17, c = cul.stins) } }
        item { Column(Modifier.padding(4.dp, 6.dp, 4.dp, 0.dp), Arrangement.spacedBy(17.dp)) { s.pasi.forEachIndexed { i, p -> Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp)) { T("${i + 1}", Modifier.widthIn(min = 16.dp), 20, 700, cul.prim, 1.2); T(p, Modifier.weight(1f), 17, rand = 1.45) } } } }
        s.atentie?.let { item { Atentie(it) } }
        val pagini = s.linkuri.filter { it.formular == null }; val formulare = s.linkuri.mapNotNull { it.formular }
        if (pagini.isNotEmpty()) cart { Linkuri(pagini, erori) }
        if (formulare.isNotEmpty()) item { ButonLat("Trimite-mi pe email", Icons.AutoMirrored.Outlined.Send) { erori.incearca { Export.trimiteText(c, (listOf(s.titlu, "") + s.pasi.mapIndexed { i, p -> "${i + 1}. $p" } + listOfNotNull(s.atentie) + "" + formulare.map { "Formularul $it: ${d.cont.formular(it)}" }).joinToString("\n"), s.titlu, d.cont.stare?.email) } } }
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
    val initial = rememberSaveable { "$banca|$numerar|$creante|$datorii|${bunuri.toList()}" }
    val inchide = iesire(nav, "$banca|$numerar|$creante|$datorii|${bunuri.toList()}" != initial)
    var bun by remember { mutableStateOf<Int?>(null) }
    bun?.let { k -> bunuri.getOrNull(k)?.let { (n, v) -> Foaie({ bun = null; if (bunuri.getOrNull(k)?.first?.isBlank() == true) bunuri.removeAt(k) }, { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Șterge", Icons.Outlined.Delete, 'r', Modifier.weight(1f)) { bun = null; bunuri.removeAt(k) }; Buton("Gata", fel = 'p', m = Modifier.weight(1.5f), activ = n.isNotBlank()) { bun = null } } }) {
        H2("Un bun folosit în activitate"); CampText("Ce este, de exemplu imprimantă", n) { bunuri[k] = it to v }; CampBani("Valoare, lei", v) { bunuri[k] = n to it } } } }
    val sold = e.soldDinRegistru(Zi(an, 12, 31)); fun b0(s: String) = if (s.isBlank()) Bani.zero else Bani.citeste(s)
    val completat = banca.isNotBlank() || numerar.isNotBlank(); val potrivit = completat && b0(banca) == sold.banca && b0(numerar) == sold.numerar
    Ecran("Inventar $an", inchide, "Confirmi sumele, documentul se face singur", jos = { Buton("Salvează și fă PDF-ul", Icons.Outlined.PictureAsPdf, 'p', Modifier.weight(1f)) { erori.incearca {
        fun b(s: String) = if (s.isEmpty()) Bani.zero else Bani.citeste(s) ?: throw EroareCuMesaj("Suma „$s” nu este scrisă corect.")
        d.modifica { it.cuInventar(Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { x -> x.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) }), an) }
        Export.trimite(c, Export.inventar(c, d.evidenta!!, an)); nav.popBackStack()
    } } }) {
        cart("La 31 decembrie", linie = false) {
            Campuri(2.dp) { Doua({ m -> CampBani("Sold în bancă, lei", banca, m) { banca = it } }) { m -> CampBani("Numerar, lei", numerar, m) { numerar = it } }; Doua({ m -> CampBani("De încasat, lei", creante, m) { creante = it } }) { m -> CampBani("De plătit, lei", datorii, m) { datorii = it } } }
            Row(Modifier.fillMaxWidth().background(if (potrivit) cul.verdeF else cul.card2).padding(18.dp, 13.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(if (potrivit) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(22.dp), if (potrivit) cul.verde else cul.stins)
                if (potrivit) T("Se potrivește cu registrul", gros = 700, c = cul.verde) else T("Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. " + if (completat) "Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală." else "De încasat și de plătit sunt facturile neachitate la acea zi.", marime = 14, c = cul.stins) }
        }
        cart("Bunuri folosite în activitate") {
            // Cele de peste 5.000 lei, trecute la Echipament, vin din registru și nu se scriu aici.
            for (m in e.mijloaceFixe.filter { m -> m.pusInFunctiune.an <= an && m.operatiune?.let { !e.registru.esteStornata(it) } != false }) { val n = ((an - m.pusInFunctiune.an) * 12 + 12 - m.pusInFunctiune.luna).coerceIn(0, m.luni); Rand(m.denumire, "${ziLunga(m.pusInFunctiune, d.azi)}, scăzut $n din ${cate(m.luni, "luni")}", m.valoare.text) }
            bunuri.forEachIndexed { k, (n, v) -> Rand(n.ifBlank { "Bun nou" }, null, v.ifBlank { "0,00" }, sageata = true) { bun = k } }
            RandAdauga("Adaugă un bun") { bunuri += "" to ""; bun = bunuri.lastIndex }
        }
        item { Nota("Bunurile de peste 5.000 lei, trecute la Echipament, apar singure. Tu adaugi restul, de exemplu imprimanta sau biroul.") }
    }
}
