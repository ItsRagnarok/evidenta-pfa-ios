package ro.evidentapfa.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.lista(k: String) = optJSONArray(k).let { a: JSONArray? -> List(a?.length() ?: 0) { a!!.getJSONObject(it) } }
private fun JSONObject.poate(k: String) = optString(k).ifEmpty { null }

/** Administratorul fără evidență proprie vede direct conturile clienților. */
@Composable fun AdminRadacina(incepe: () -> Unit) {
    val nav = rememberNavController()
    NavHost(nav, "admin") { composable("admin") { AdminEcran(nav, incepe) }; composable("client/{id}") { ClientEcran(nav, it.arguments?.getString("id").orEmpty()) } }
}

@Composable private fun Stare(cheie: String, text: String) = Et(text, when (cheie) { "activ" -> 'v'; "picata" -> 'o'; "proba", "gratuit" -> 'b'; else -> 'n' })

/** Un grafic cu coloane sau bare. Atingerea unei coloane îi arată suma sus, în locul totalului. */
@Composable private fun Grafic(g: JSONObject) {
    val p = g.lista("puncte"); val v = p.map { it.getDouble("valoare").coerceAtLeast(0.0).toFloat() }; val maxim = v.maxOrNull() ?: 0f; val gol = g.poate("gol")
    var atins by remember(g) { mutableStateOf<Int?>(null) }
    val ales = atins?.let { p.getOrNull(it) }; val serie = cul.grafic; val linie = cul.linie; val fond = cul.card2
    Cart(g.getString("titlu"), linie = false) { Column(Modifier.padding(18.dp, 0.dp, 18.dp, 16.dp)) {
        T(ales?.getString("text") ?: g.getString("total"), marime = 27, gros = 800, strans = -.035, rand = 1.15); T(ales?.getString("nume") ?: g.getString("detaliu"), Modifier.padding(top = 4.dp), 14, c = cul.stins)
        if (g.getString("tip") == "bare") Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(15.dp)) { for ((k, x) in p.withIndex()) Column(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { T(x.getString("nume"), Modifier.weight(1f), gros = 650); T(x.getString("text"), gros = 700, cifre = true) }
            Bara(if (maxim > 0) (v[k] / maxim).toDouble() else 0.0, x.getString("nume"))
        } } else {
            val citit = "${g.getString("titlu")}: " + p.joinToString("; ") { "${it.getString("nume")}, ${it.getString("text")}" }
            Canvas(Modifier.fillMaxWidth().padding(top = 14.dp).height(110.dp).semantics { contentDescription = citit }.pointerInput(g) { if (gol == null) detectTapGestures(onPress = { o -> atins = (o.x / size.width * p.size).toInt().coerceIn(0, p.size - 1) }) }) {
                val pas = size.width / p.size; val lat = minOf(pas - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(1f); val raza = minOf(3.dp.toPx(), lat / 2)
                atins?.let { drawRect(fond, Offset(it * pas, 0f), Size(pas, size.height)) }
                drawLine(linie, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                if (maxim > 0) for ((k, x) in v.withIndex()) if (x > 0) { val h = x / maxim * size.height; val st = k * pas + (pas - lat) / 2; val r = CornerRadius(raza)
                    drawPath(Path().apply { addRoundRect(RoundRect(st, size.height - h, st + lat, size.height, topLeftCornerRadius = r, topRightCornerRadius = r)) }, serie) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 7.dp), Arrangement.SpaceBetween) { for (k in listOf(0, p.size / 2, p.size - 1)) T(p[k].getString("nume"), marime = 13, c = cul.stins) }
        }
        if (gol != null) T(gol, Modifier.padding(top = 10.dp), 14, c = cul.stins)
    } }
}
@Composable private fun Cifra(c: JSONObject, tare: Boolean, m: Modifier) { val urgent = "picat" in c.getString("nume").lowercase() && c.getString("valoare") != "0"; val f = if (tare) Cobalt else if (urgent) Portocaliu else cul.pal; val t = if (tare) Color.White else if (urgent) Cerneala else cul.text
    Column(m.clip(RoundedCornerShape(19.dp)).background(f).padding(16.dp, 14.dp).semantics(mergeDescendants = true) { }) { T(c.getString("nume"), marime = 14, gros = 650, c = t); val v = c.getString("valoare"); NumarMare(v.removeSuffix(" lei"), if (v.endsWith(" lei")) " lei" else "", 25, t, Modifier.padding(top = 6.dp, bottom = 4.dp)); c.poate("detaliu")?.let { T(it, marime = 13, c = t, rand = 1.3) } } }

/** Panoul și conturile clienților. Textele, cifrele și acțiunile vin de la server; registrul clienților nu se vede aici. */
@Composable fun AdminEcran(nav: NavHostController, incepe: (() -> Unit)? = null) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val lucru = rememberCoroutineScope()
    val erori = rememberErori()
    var cauta by rememberSaveable { mutableStateOf("") }
    var stare by rememberSaveable { mutableStateOf("") }
    var perioada by rememberSaveable { mutableStateOf("30") }
    var laClienti by rememberSaveable { mutableStateOf(false) }
    var exemplu by rememberSaveable { mutableStateOf(false) }
    val iesi = rememberIesire { f -> lucru.launch { erori.incearca { f() } } }
    var date by remember { mutableStateOf<JSONObject?>(null) }
    var conturi by remember { mutableStateOf(emptyList<JSONObject>()) }
    var lucreaza by remember { mutableStateOf(false) }
    suspend fun ia(maiMult: Boolean = false) {
        lucreaza = true
        erori.incearca { val r = d.cont.administrare(cauta, stare, if (maiMult) conturi.size else 0, perioada, exemplu); date = r; conturi = if (maiMult) conturi + r.lista("conturi") else r.lista("conturi") }
        lucreaza = false
    }
    LaunchedEffect(cauta) { if (date != null) { delay(350); ia() } }
    LaunchedEffect(stare, perioada, exemplu) { ia() }
    Ecran("Administrare", if (incepe == null) ({ nav.inapoi() }) else null, if (exemplu) "Datele sunt de exemplu" else null, act = { IB(Icons.Outlined.Refresh, "Reîncarcă", !lucreaza) { lucru.launch { ia() } } }) {
        val x = date
        if (x == null) { item { if (lucreaza) Roata() else Gol(Icons.Outlined.ErrorOutline, "Datele nu au venit", "Verifică internetul și apasă Reîncarcă.") } } else {
            val toti = x.lista("filtre").firstOrNull()?.getInt("n") ?: 0
            if (exemplu) item { Exemplu("Date de exemplu. Nu sunt clienții tăi.", "Arată datele mele") { exemplu = false } }
            else item { Segmente(laClienti, listOf(false to "Panou", true to "Clienți, $toti")) { laClienti = it } }
            if (!laClienti || exemplu) {
                if (toti == 0 && !exemplu) item { Exemplu("Graficele se umplu de la primul client.", "Vezi cu date de exemplu") { exemplu = true } }
                for ((i, r) in x.lista("cifre").chunked(2).withIndex()) item { Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { for ((k, c) in r.withIndex()) Cifra(c, i == 0 && k == 0, Modifier.weight(1f).fillMaxHeight()) } }
                if (x.has("perioade")) item { Segmente(perioada, x.lista("perioade").map { it.getString("cheie") to it.getString("nume") }) { perioada = it } }
                for (g in x.lista("grafice")) item(g.getString("cheie")) { Grafic(g) }
                val l = x.lista("intamplari"); if (l.isNotEmpty()) cart("Ultimele întâmplări") { for (y in l) { val id = y.poate("id"); Rand(y.getString("nume"), y.getString("cand"), dr = { Et(y.getString("ce"), y.getString("fel").first()) }, apasa = id?.let { { nav.du("client/$it") } }) } }
            } else {
                item { CampCauta("Caută după email", cauta) { cauta = it } }
                item { Filtre(stare, x.lista("filtre").filter { it.getInt("n") > 0 || it.getString("cheie") == stare || it.getString("cheie").isEmpty() }.map { it.getString("cheie") to "${it.getString("nume")} ${it.getInt("n")}" }) { stare = it } }
                if (conturi.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Niciun cont", if (cauta.isBlank() && stare.isEmpty()) "Aici apar clienții, pe măsură ce își fac cont." else "Schimbă căutarea sau filtrul.") }
                else cart { for (c in conturi) Rand(c.getString("email"), c.getString("detaliu"), dr = { Stare(c.getString("stare"), c.getString("stareText")) }) { nav.du("client/${c.getString("id")}") } }
                if (conturi.size < x.getInt("total")) item { ButonLat("Arată mai multe, ${conturi.size} din ${x.getInt("total")}", Icons.Outlined.Add, activ = !lucreaza) { lucru.launch { ia(true) } } }
            }
        }
        if (incepe != null) cart("Contul tău") {
            Rand("Fac și evidența mea", "Contul de administrator nu plătește", ico = { Patrat(Icons.Outlined.EditNote) }, sageata = true, apasa = incepe)
            Rand("Ieși din cont", d.cont.stare?.email, ico = { Patrat(Icons.AutoMirrored.Outlined.Logout, 2) }, sageata = true) { iesi() }
        }
    }
}
@Composable private fun Exemplu(text: String, buton: String, f: () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).padding(16.dp), Arrangement.spacedBy(12.dp)) { T(text, gros = 650); Buton(buton, fel = 'p', inalt = 46.dp, marime = 15, apasa = f) }

private fun simbol(cheie: String): ImageVector = when (cheie.substringBefore("-")) { "gratuit" -> Icons.Outlined.EventAvailable; "opreste" -> Icons.Outlined.PauseCircle; "reia" -> Icons.Outlined.Refresh; "inchide" -> Icons.Outlined.Lock; "banii" -> Icons.AutoMirrored.Outlined.Undo; "deconecteaza" -> Icons.AutoMirrored.Outlined.Logout; "sterge" -> Icons.Outlined.DeleteForever; else -> Icons.Outlined.Edit }

/** Contul unui client: abonamentul, plățile și ce poți face cu el. */
@Composable fun ClientEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current
    val lucru = rememberCoroutineScope()
    val erori = rememberErori()
    val context = LocalContext.current
    var date by remember { mutableStateOf<JSONObject?>(null) }
    var actiune by remember { mutableStateOf<JSONObject?>(null) }
    var lucreaza by remember { mutableStateOf(true) }
    var zile by remember { mutableStateOf("") }
    var vedere by remember { mutableStateOf<JSONObject?>(null) }
    suspend fun ia() { val x = d.cont.client(id); date = x; zile = x.optJSONObject("zile")?.getInt("acum")?.toString().orEmpty() }
    LaunchedEffect(id) { erori.incearca { ia() }; lucreaza = false }
    vedere?.let { Previzualizare(it) { vedere = null } }
    actiune?.let { a -> Confirma("${a.getString("nume")}?", a.getString("intrebare"), a.getString("nume"), a.getBoolean("periculos"), renunta = { actiune = null }) { lucreaza = true; lucru.launch {
        erori.incearca {
            val m = d.cont.administreaza(id, a.getString("cheie")); context.spune(m)
            if (a.getString("cheie") == "sterge") nav.popBackStack() else ia()
        }
        lucreaza = false
    } } }
    Ecran(date?.getString("email") ?: "Client", { nav.inapoi() }) {
        val x = date
        if (x == null) { item { if (lucreaza) Roata() else Gol(Icons.Outlined.ErrorOutline, "Contul nu s-a deschis", "Verifică internetul și deschide din nou.") }; return@Ecran }
        cart { for (r in x.lista("randuri")) Pereche(r.getString("nume"), r.getString("valoare")) }
        x.optJSONObject("zile")?.let { z -> cart("Zile gratuite, de acum", linie = false) { Column(Modifier.padding(18.dp, 2.dp, 18.dp, 18.dp), Arrangement.spacedBy(13.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(1, 2, 3, 7, 30)) Filtru(if (n == 1) "1 zi" else if (n < 20) "$n zile" else "$n de zile", zile == "$n", true) { zile = "$n" } }
            CampText("Sau alt număr de zile", zile, CIFRE) { t -> zile = t.filter { it in '0'..'9' }.take(4) }; T(z.getString("text"), marime = 14, c = cul.stins); val n = zile.toIntOrNull()
            ButonLat("Salvează zilele", Icons.Outlined.EventAvailable, 'p', !lucreaza && n != null && n in z.getInt("min")..z.getInt("max")) { lucreaza = true; lucru.launch { erori.incearca { val m = d.cont.administreaza(id, "gratuit-$n"); context.spune(m); ia() }; lucreaza = false } }
        } } }
        val a = x.lista("actiuni").filter { !it.getString("cheie").startsWith("gratuit") || !x.has("zile") }
        cart {
            x.optJSONObject("vedere")?.let { v -> Rand("Vezi ca el", "Aplicația lui, cu date de exemplu", ico = { Patrat(Icons.Outlined.Visibility, s = 40.dp) }, sageata = true) { vedere = v } }
            for (y in a) Rand(y.getString("nume"), ico = { Patrat(simbol(y.getString("cheie")), 2, 40.dp) }, sageata = true, rosu = y.getBoolean("periculos"), activ = !lucreaza) { actiune = y }
        }
        cart("Plăți") { val p = x.lista("plati"); if (p.isEmpty()) T("Nicio plată încă", Modifier.padding(18.dp, 14.dp), c = cul.stins); for (r in p) Rand(r.getString("nume"), r.getString("detaliu"), r.getString("valoare")) }
        x.poate("nota")?.let { item { Nota(it) } }
        item { Nota("Registrul și documentele lui nu se văd aici.") }
    }
}
