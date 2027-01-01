package ro.evidentapfa.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import ro.evidentapfa.core.*

fun operatiuni(n: Int) = if (n == 1) "o operațiune" else if (n % 100 in 1..19 || n == 0) "$n operațiuni" else "$n de operațiuni"

@Composable fun RegistruEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val index = d.lunaRegistru
    val an = index / 12
    val l = index % 12 + 1
    val r = e.registru
    val ops = remember(e, index) { r.cronologic(an, l).reversed() }
    val t = remember(e, index) { r.totaluri(an, l) }; val dublate = remember(e) { e.dublate }
    val inchisa = r.esteInchisa(an, l)
    var fel by rememberSaveable { mutableIntStateOf(0) }
    var meniu by remember { mutableStateOf(false) }
    var inchide by remember { mutableStateOf(false) }; var deschide by remember { mutableStateOf(false) }
    if (inchide) InchideLuna(e, an, l, { inchide = false }) { inchide = false; erori.incearca { d.modifica { it.inchideLuna(an, l) } } }
    if (deschide) Confirma("Deschizi luna ${Zi.luni[l - 1]} $an din nou?", e.atentieDeschidere(an, l, d.azi).orEmpty(), "Deschide luna", false, { deschide = false }) { if (erori.incearca { d.modifica { it.redeschideLuna(an, l) } }) c.spune("Luna ${Zi.luni[l - 1]} $an e deschisă") }
    FisaOperatiunii(nav, d.deAratat, erori) { d.deAratat = null }
    // Operațiunea salvată sau căutată: lista derulează până la ea, iar rândul se luminează o clipă, după ce se închide fișa.
    val lista = rememberLazyListState(); val langa = remember { BringIntoViewRequester() }; val lumina = remember { Animatable(0f) }; val cautata = d.deEvidentiat
    LaunchedEffect(cautata, index) { val o = cautata?.let(r::cu)
        try { if (o != null && o.data.an * 12 + o.data.luna - 1 == index) {
            if (fel == (if (o.fel.esteIncasare) 2 else 1)) fel = 0   // filtrul ales înainte ar ascunde-o
            withFrameNanos { }
            lista.scrollToItem((if (inchisa) 3 else 2) + ops.map { it.data }.distinct().indexOf(o.data).coerceAtLeast(0)); withFrameNanos { }; langa.bringIntoView()
            snapshotFlow { d.deAratat }.first { it == null }
            lumina.snapTo(1f); delay(1_200); lumina.animateTo(0f, tween(700))
        } } finally { if (d.deEvidentiat == cautata) d.deEvidentiat = null }
    }

    Ecran("Registru", act = {
        IB(Icons.Outlined.Search, "Caută") { nav.du("cautare") }
        Box { IB(Icons.Outlined.MoreVert, "Acțiuni") { meniu = true }
            DropdownMenu(meniu, { meniu = false }, shape = RoundedCornerShape(18.dp)) {
                @Composable fun rand(t: String, i: ImageVector, f: () -> Unit) = DropdownMenuItem({ T(t, gros = 550) }, { meniu = false; f() }, leadingIcon = { Icon(i, null, tint = cul.prim) })
                rand("Verifică registrul", Icons.AutoMirrored.Outlined.FactCheck) { nav.du("verificare") }
                rand("Importă extrasul bancar", Icons.Outlined.AccountBalance) { nav.du(if (d.cont.acces) "extras" else "abonament") }
                rand("Importă din Oblio", Icons.Outlined.Download) { nav.du(if (d.cont.acces) "oblio" else "abonament") }
                if (ops.isNotEmpty()) {
                    rand("Registrul lunii (PDF)", Icons.Outlined.PictureAsPdf) { erori.incearca { Export.trimite(c, Export.registru(c, e, an, l)) } }
                    rand("Exportă luna (CSV)", Icons.Outlined.TableChart) { erori.incearca { Export.trimite(c, Export.csv(c, e, an, l)) } }
                }
                // În luna de acum se mai adaugă, iar după închidere nu ar mai fi nicio zi bună.
                if (inchisa) rand("Deschide luna din nou", Icons.Outlined.LockOpen) { deschide = true } else if (e.sePoateInchide(an, l, d.azi)) rand("Închide luna", Icons.Outlined.Lock) { inchide = true }
            } }
    }, sus = {
        Row(Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IB(Icons.Outlined.ChevronLeft, "Luna precedentă") { d.lunaRegistru-- }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) { T("${mareLa(Zi.luni[l - 1])} $an", marime = 18, gros = 800, rand = 1.25, aliniat = TextAlign.Center); T(if (inchisa) "lună închisă" else "lună deschisă", marime = 13.5, c = cul.stins, rand = 1.25) }
            IB(Icons.Outlined.ChevronRight, "Luna următoare") { d.lunaRegistru++ }
        }
    }, lista = lista) {
        val inc = ops.filter { it.fel.esteIncasare }; val pl = ops.filter { !it.fel.esteIncasare }; val dedus = pl.totalDe { it.dedusDirect }
        item { Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            Bloc("Încasări", t.incasari.suma, 25, operatiuni(inc.size), Cobalt, Color.White, Modifier.weight(1f).fillMaxHeight())
            Bloc("Plăți", t.plati.suma, 25, if (e.regim(an) == Regim.norma || pl.isEmpty()) operatiuni(pl.size) else "se scad ${dedus.text}", cul.card2, cul.text, Modifier.weight(1f).fillMaxHeight())
        } }
        // Luna poate fi goală doar pentru că ce ai scris e în alta.
        if (ops.isEmpty()) { val u = r.operatiuni.maxOfOrNull { it.data }
            item { Gol(Icons.Outlined.Inbox, "Nimic în această lună", if (u == null) "Adaugă prima încasare sau plată cu butonul de jos ori pune extrasul bancar." else "Ultimele operațiuni sunt în ${u.numeLuna} ${u.an}.") }
            if (u != null) item { ButonLat("Vezi ${u.numeLuna} ${u.an}", Icons.Outlined.CalendarMonth) { d.lunaRegistru = u.an * 12 + u.luna - 1; fel = 0 } }; return@Ecran }
        item { Segmente(fel, listOf(0 to "Toate", 1 to "Încasări", 2 to "Plăți")) { fel = it } }
        if (inchisa) item { Nota("Luna e închisă. Corectezi prin stornare sau o deschizi din nou, de la Acțiuni.", Icons.Outlined.Lock) }
        val v = if (fel == 1) inc else if (fel == 2) pl else ops
        if (v.isEmpty()) { item { Gol(Icons.Outlined.Inbox, if (fel == 1) "Nicio încasare în această lună" else "Nicio plată în această lună", "") }; item { ButonLat("Vezi toate") { fel = 0 } } }
        for ((z, zi) in v.groupBy { it.data }) item(z.iso) { Column {
            T((if (z == d.azi) "Azi" else ziuaSaptamanii(z)) + ", ${z.zi} ${z.numeLuna}", Modifier.padding(6.dp, 4.dp, 6.dp, 8.dp).semantics { heading() }, 14, 700, cul.stins)
            val pal = cul.pal
            Cart { for (o in zi) RandOperatiune(o, e, d.areDocument(o.id), dublata = o.id in dublate, m = if (o.id == cautata) Modifier.bringIntoViewRequester(langa).drawBehind { drawRect(pal, alpha = lumina.value) } else Modifier) { d.deAratat = o.id } }
        } }
    }
}

/** Un rând din registru. Atingerea deschide fișa operațiunii. */
@Composable fun RandOperatiune(o: Operatiune, e: Evidenta, areDocument: Boolean, detaliuLung: String? = null, dublata: Boolean = false, m: Modifier = Modifier, apasa: () -> Unit) { val stornata = e.registru.esteStornata(o.id); val plus = o.fel.esteIncasare == (o.suma > Bani.zero)
    val lipsa = e.lipsesteFactura(o) { areDocument }; val d301 = e.stareD301(o, LocalDepozit.current.azi)
    Rand(o.explicatie, detaliuLung ?: o.document.let { x -> val y = pescurt(o, e.regim(o.data.an)); if (y.isEmpty()) x else "$x, $y" }, (if (plus) "+" else "−") + o.suma.abs.text, m, ico = { Patrat(if (o.fel.esteIncasare) Icons.Outlined.Download else Icons.Outlined.Payments, if (o.fel.esteIncasare) 0 else 2, 40.dp) }, plus = plus, taiat = stornata, eticheta = "Vezi detaliile",
        sub2 = if (lipsa || d301 != null || stornata || dublata) ({ Etichete { if (stornata) Et("Stornată"); if (dublata) Et("Pare pusă de două ori", 'o'); when (d301) { is StareD301.Pana -> Et("D301 până pe ${d301.zi.zi} ${d301.zi.lunaScurta}", 'a'); StareD301.Trecut -> Et("D301: termenul a trecut", 'o'); StareD301.Depusa -> Et("D301 depusă"); null -> Unit }; if (lipsa) Et("Lipsește factura", 'o') } }) else null, apasa = apasa)
}
/** Categoria în câteva litere, cât încape pe rând. */
private val Categorie.scurta get() = when (this) { Categorie.servicii -> "servicii"; Categorie.materiale -> "materiale"; Categorie.software -> "software"; Categorie.telefon -> "telefon"; Categorie.auto -> "combustibil"; Categorie.deplasari -> "transport"; Categorie.comisioane -> "comision"; Categorie.taxePlatite -> "taxe"; Categorie.altele -> "altele"; else -> nume.lowercase() }
/** La normă nu se scade nimic, deci nici nu se pomenește. */
private fun pescurt(o: Operatiune, regim: Regim) = if (regim == Regim.norma && !o.fel.esteIncasare) o.categorie?.scurta ?: "plată" else when (val f = o.fel) {
    FelOperatiune.Venit -> ""
    FelOperatiune.IncasareNeimpozabila -> "nu e venit"
    FelOperatiune.PlataNedeductibila -> (o.categorie?.scurta?.let { "$it, " } ?: "") + if (o.categorie == Categorie.echipament) "se amortizează" else "nu se scade"
    is FelOperatiune.Cheltuiala -> (o.categorie?.scurta ?: "cheltuială") + when (val y = f.deducere) { Deducere.Integral -> ""; Deducere.ProtocolLimitat -> ", cu limită pe an"; Deducere.AutoMixt -> ", se scade jumătate"; is Deducere.ParteActivitate -> ", se scad ${y.procent}%" }
}

/** Fișa unei operațiuni, peste ecranul pe care e omul, cu tot ce se poate face din ea. */
@Composable fun FisaOperatiunii(nav: NavHostController, id: Int?, erori: Erori, inchide: () -> Unit) {
    val d = LocalDepozit.current; val e = d.evidenta ?: return; val c = LocalContext.current
    var deStornat by remember { mutableStateOf<Operatiune?>(null) }
    var deSters by remember { mutableStateOf<Operatiune?>(null) }
    deStornat?.let { o -> Confirma("Stornezi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se adaugă o înregistrare cu minus, la data de azi.", "Stornează", renunta = { deStornat = null }) { inchide(); erori.incearca { d.modifica { it.storneaza(o.id, d.azi, "corecție") } } } }
    deSters?.let { o -> Confirma("Ștergi operațiunea?", "${o.explicatie}, ${o.suma.text} lei. Se șterge și documentul atașat.", "Șterge", renunta = { deSters = null }) { inchide(); erori.incearca { d.sterge(o.id) } } }
    // Documentul ales pentru plata din fața ochilor se pune direct la ea.
    var pentru by rememberSaveable { mutableIntStateOf(0) }
    val culege = rememberCulege(erori) { b -> d.evidenta?.registru?.cu(pentru)?.let { d.ataseaza(c, it, b) } }
    if (id != null) { val o = e.registru.cu(id); if (o == null) SideEffect(inchide) else Fisa(o, e, culege, { pentru = o.id }, inchide, { inchide(); nav.navigate("adauga/${o.id}") }, { deStornat = o }, { deSters = o }) { f -> erori.incearca { Export.deschide(c, f) } } }
}
/** Fișa unei operațiuni: ce e, ce lipsește și ce se poate face cu ea. */
@Composable private fun Fisa(o: Operatiune, e: Evidenta, culege: Culege, tineMinte: () -> Unit, inchide: () -> Unit, modifica: () -> Unit, storneaza: () -> Unit, sterge: () -> Unit, vezi: (java.io.File) -> Unit) {
    val d = LocalDepozit.current; val r = e.registru; val stornata = r.esteStornata(o.id); val doc = d.document(o.id); val inc = o.fel.esteIncasare
    Foaie(inchide) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            T(o.explicatie, Modifier.semantics { heading() }, 19, 700, aliniat = TextAlign.Center, taiat = stornata)
            T("${if (inc) "Încasare" else "Plată"} ${if (o.mod == Mod.banca) "prin bancă" else "în numerar"}, ${o.data.text}", c = cul.stins, aliniat = TextAlign.Center)
            SumaMare(if (inc) o.suma else -o.suma, 46, if (inc == (o.suma > Bani.zero)) cul.prim else cul.text, Modifier.padding(top = 10.dp))
        }
        if (doc == null && d.areDocument(o.id)) Nota("Documentul e în cont. Coboară pe telefon când ai internet.")
        else if (doc == null && !inc && !stornata && o.storneaza == null && d.cont.documenteNestiute) Nota("Nu știm încă dacă plata are document în cont. Aflăm când ai internet.")
        else if (doc == null && !inc && !stornata && o.storneaza == null) { val lipsa = e.lipsesteFactura(o) { false }
            if (!lipsa) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.card2).padding(16.dp)) { T("Nu are document", marime = 17, gros = 700); T("Pune poza sau PDF-ul bonului ori al facturii, ca să poți dovedi plata.", Modifier.padding(top = 3.dp, bottom = 13.dp), 14.5, c = cul.stins)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Fotografiază", Icons.Outlined.PhotoCamera, 's', Modifier.weight(1.3f), margini = 8.dp) { tineMinte(); culege.scaneaza() }; Buton("Fișier", Icons.Outlined.AttachFile, 's', Modifier.weight(1f), margini = 8.dp) { tineMinte(); culege.fisier() } } }
            else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.atentF).padding(16.dp)) { T("Lipsește factura", marime = 17, gros = 700, c = cul.atent); T(if (e.regim(o.data.an) == Regim.norma) "Pune poza sau PDF-ul bonului ori al facturii, ca să poți dovedi plata." else "Fără ea, plata nu e cheltuială.", Modifier.padding(top = 3.dp, bottom = 13.dp), 14.5, c = cul.atent)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Fotografiază", Icons.Outlined.PhotoCamera, 'o', Modifier.weight(1.3f), margini = 8.dp) { tineMinte(); culege.scaneaza() }; Buton("Fișier", Icons.Outlined.AttachFile, 'a', Modifier.weight(1f), margini = 8.dp) { tineMinte(); culege.fisier() } } }
        }
        Cart {
            Pereche("Număr", o.document)
            Pereche(if (inc) "Fel" else "Categorie", if (o.fel == FelOperatiune.Venit) "Venit din activitate" else if (inc) "Nu e venit" else o.categorie?.nume ?: "Plată")
            if (!inc) Pereche("Se scade", if (e.regim(o.data.an) == Regim.norma) "Nu, la normă de venit" else when (val y = o.fel) { is FelOperatiune.Cheltuiala -> if (y.deducere == Deducere.ProtocolLimitat) "În limita de protocol a anului" else "${o.dedusDirect.text} lei"; else -> if (o.categorie == Categorie.echipament) "Treptat, prin amortizare" else "Nu se scade" })
            if (o.origine != Origine.romania) Pereche("Furnizor din", ORIGINI.first { it.first == o.origine }.second)
            o.dataFactura?.let { Pereche(TexteTVA.DATA_FACTURII, it.text) }
            o.termenD301?.takeIf { !stornata }?.let { t -> Pereche("D301", if (e.stareD301(o, d.azi) == StareD301.Depusa) "Depusă" else if (t < d.azi) "termenul a fost ${t.text}" else "până pe ${t.text}") }
            if (stornata) Pereche("Stare", "Stornată") else if (r.esteInchisa(o.data.an, o.data.luna)) Pereche("Luna", "Închisă")
        }
        if (doc != null) ButonLat("Vezi documentul", Icons.Outlined.AttachFile) { vezi(doc) }
        val poate = r.sePoateModifica(o.id); val storn = o.storneaza == null && !stornata; val pSterge = r.sePoateSterge(o.id)
        if (poate || storn || pSterge) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
            if (poate) Buton("Modifică", Icons.Outlined.Edit, 's', Modifier.weight(1f).fillMaxHeight(), margini = 8.dp, apasa = modifica)
            if (storn) Buton("Stornează", Icons.AutoMirrored.Outlined.Undo, 's', Modifier.weight(1f).fillMaxHeight(), margini = 8.dp, apasa = storneaza)
            if (pSterge) { if (!poate && !storn) Buton("Șterge", Icons.Outlined.Delete, 'r', Modifier.weight(1f), apasa = sterge) else Box(Modifier.width(52.dp).heightIn(min = 52.dp).fillMaxHeight().clip(RoundedCornerShape(15.dp)).background(cul.card).border(1.dp, cul.linie, RoundedCornerShape(15.dp)).clickable(role = Role.Button, onClick = sterge).semantics { contentDescription = "Șterge" }, Alignment.Center) { Icon(Icons.Outlined.Delete, null, Modifier.size(22.dp), cul.rosu) } }
        }
    }
}

/** Plățile care trebuie dovedite cu un document. Comisioanele, taxele, amenzile și retragerile se văd în extras. */
private val Operatiune.cereDocument get() = !fel.esteIncasare && storneaza == null && categorie !in setOf(Categorie.comisioane, Categorie.taxePlatite, Categorie.retragere, Categorie.amenzi)
/** Înainte de închidere se vede dacă luna e în regulă. Nimic nu oprește omul, dar știe ce lasă în urmă. */
@Composable private fun InchideLuna(e: Evidenta, an: Int, l: Int, inchide: () -> Unit, da: () -> Unit) {
    val d = LocalDepozit.current; val r = e.registru; val ops = r.cronologic(an, l)
    var cauta by remember { mutableStateOf(d.facturiNestiute) }; LaunchedEffect(Unit) { if (cauta) try { d.aduFacturile() } finally { cauta = false } }
    // Cele despre care ai spus că e bine așa nu se mai cer, dar nici nu se spune că au document.
    val (bune, lipsa) = ops.filter { it.cereDocument && !r.esteStornata(it.id) && !d.areDocument(it.id) }.partition { e.eVerificat("document-${it.id}") }; val fara = lipsa.size; val net = d.netrimise.count { it.emisa.an == an && it.emisa.luna == l }; val ban = ops.any { it.sursa?.startsWith("banca:") == true }
    Foaie(inchide) {
        Patrat(Icons.Outlined.Lock, s = 54.dp); H2("Închizi luna ${Zi.luni[l - 1]} $an?", "Nu mai adaugi și nu mai schimbi nimic în ea sau în lunile dinainte, doar stornezi. Dacă ai uitat ceva, o deschizi din nou din același meniu.")
        Column(verticalArrangement = Arrangement.spacedBy(13.dp)) { @Composable fun v(bun: Boolean, t: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (bun) Icons.Outlined.CheckCircle else Icons.Outlined.Warning, null, Modifier.size(24.dp), if (bun) cul.verde else cul.atent); T(t, Modifier.weight(1f)) }
            v(fara == 0, if (fara > 0 && d.cont.documenteNestiute) "Nu am putut verifica documentele. Încearcă cu internet." else if (fara == 1) "O plată nu are document" else if (fara > 1) "${cate(fara, "plăți")} nu au document" else if (bune.isEmpty()) "Fiecare plată are document" else "Plățile fără document le-ai verificat")
            // Cât lista nu a venit, zero înseamnă doar că nu știm.
            if (net == 0 && (cauta || d.facturiNestiute)) v(false, if (cauta) "Verific facturile" else "Nu am putut verifica facturile. Încearcă cu internet.") else v(net == 0, if (net == 0) "Nicio factură netrimisă în SPV" else if (net == 1) "O factură nu e trimisă în SPV" else "${cate(net, "facturi")} nu sunt trimise în SPV"); v(ban, if (ban) "Extrasul bancar e adus" else "Nu ai adus extrasul bancar pe luna asta") }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) { Buton("Mai aștept", m = Modifier.weight(1f), apasa = inchide); Buton("Închide luna", fel = 'p', m = Modifier.weight(1f), apasa = da) }
    }
}
