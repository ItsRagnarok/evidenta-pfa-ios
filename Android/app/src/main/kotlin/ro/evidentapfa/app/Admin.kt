package ro.evidentapfa.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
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

@Composable private fun Stare(cheie: String, text: String) {
    val (fond, scris) = when (cheie) { "activ" -> Cobalt to Color.White; "picata" -> Portocaliu to Cerneala; "proba", "gratuit" -> Color(0xFFDFE4FF) to Cerneala; else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant }
    Text(text, Modifier.clip(RoundedCornerShape(10.dp)).background(fond).padding(10.dp, 5.dp), scris, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
}

/** Un grafic cu coloane. Atingerea unei coloane îi arată suma sus, în locul totalului. */
@Composable private fun Grafic(g: JSONObject) {
    val p = g.lista("puncte"); val v = p.map { it.getDouble("valoare").coerceAtLeast(0.0).toFloat() }; val maxim = v.maxOrNull() ?: 0f; val gol = g.poate("gol")
    var atins by remember(g) { mutableStateOf<Int?>(null) }
    val ales = atins?.let { p.getOrNull(it) }; val inchis = MaterialTheme.colorScheme.background.luminance() < .5f
    val serie = if (inchis) Color(0xFF7384FF) else Cobalt; val sina = if (inchis) Color(0xFF2B3154) else Color(0xFFDFE4FF); val linie = MaterialTheme.colorScheme.outlineVariant; val sters = MaterialTheme.colorScheme.onSurfaceVariant; val fond = MaterialTheme.colorScheme.surfaceVariant
    Grup { Column(Modifier.padding(20.dp, 14.dp)) {
        Text(g.getString("titlu"), color = sters, style = MaterialTheme.typography.titleSmall); Text(ales?.getString("text") ?: g.getString("total"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold); Text(ales?.getString("nume") ?: g.getString("detaliu"), color = sters, style = MaterialTheme.typography.bodyMedium)
        if (g.getString("tip") == "bare") Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp)) { for ((k, x) in p.withIndex()) Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(5.dp)) {
            Row { Text(x.getString("nume"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(x.getString("text"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(4.dp)).background(sina)) { if (maxim > 0 && v[k] > 0) Box(Modifier.fillMaxWidth(v[k] / maxim).fillMaxHeight().clip(RoundedCornerShape(0.dp, 4.dp, 4.dp, 0.dp)).background(serie)) }
        } } else {
            Text(if (gol == null) p[v.indexOf(maxim)].getString("text") else "", Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 3.dp), sters, textAlign = androidx.compose.ui.text.style.TextAlign.End, style = MaterialTheme.typography.labelMedium)
            val citit = "${g.getString("titlu")}: " + p.joinToString("; ") { "${it.getString("nume")}, ${it.getString("text")}" }
            Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = citit }.pointerInput(g) { if (gol == null) detectTapGestures(onPress = { o -> atins = (o.x / size.width * p.size).toInt().coerceIn(0, p.size - 1) }) }) {
                val pas = size.width / p.size; val lat = minOf(pas - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(1f); val raza = minOf(4.dp.toPx(), lat / 2)
                atins?.let { drawRect(fond, androidx.compose.ui.geometry.Offset(it * pas, 0f), androidx.compose.ui.geometry.Size(pas, size.height)) }
                for (y in listOf(0f, size.height)) drawLine(linie, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
                if (maxim > 0) for ((k, x) in v.withIndex()) if (x > 0) { val h = x / maxim * size.height; val st = k * pas + (pas - lat) / 2; val r = androidx.compose.ui.geometry.CornerRadius(raza)
                    drawPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(st, size.height - h, st + lat, size.height, topLeftCornerRadius = r, topRightCornerRadius = r)) }, serie) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) { for (k in listOf(0, p.size / 2, p.size - 1)) Text(p[k].getString("nume"), color = sters, style = MaterialTheme.typography.labelMedium) }
        }
        if (gol != null) Text(gol, Modifier.padding(top = 10.dp), sters, style = MaterialTheme.typography.bodyMedium)
    } }
}
@Composable private fun Cifra(c: JSONObject, tare: Boolean, m: Modifier) = Column(m.clip(RoundedCornerShape(20.dp)).background(if (tare) Cobalt else Color(0xFFDFE4FF)).padding(16.dp, 14.dp)) {
    val scris = if (tare) Color.White else Cerneala
    Text(c.getString("nume"), color = scris, style = MaterialTheme.typography.bodyMedium); Text(c.getString("valoare"), color = scris, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold); c.poate("detaliu")?.let { Text(it, color = scris, style = MaterialTheme.typography.bodySmall) }
}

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
    Ecran("Administrare", if (incepe == null) ({ nav.inapoi() }) else null, actiuni = { IconButton({ lucru.launch { ia() } }, enabled = !lucreaza) { Icon(Icons.Outlined.Refresh, "Reîncarcă") } }) {
        val x = date
        if (x == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { if (lucreaza) CircularProgressIndicator() } } } else {
            val toti = x.lista("filtre").firstOrNull()?.getInt("n") ?: 0
            if (exemplu) item { Exemplu("Date de exemplu. Nu sunt clienții tăi.", "Arată datele mele") { exemplu = false } }
            else item { Segmente(laClienti, listOf(false to "Panou", true to "Clienți, $toti")) { laClienti = it } }
            if (!laClienti || exemplu) {
                if (toti == 0 && !exemplu) item { Exemplu("Graficele se umplu de la primul client.", "Vezi cu date de exemplu") { exemplu = true } }
                for ((i, r) in x.lista("cifre").chunked(2).withIndex()) item { Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { for ((k, c) in r.withIndex()) Cifra(c, i == 0 && k == 0, Modifier.weight(1f).fillMaxHeight()) } }
                if (x.has("perioade")) item { Segmente(perioada, x.lista("perioade").map { it.getString("cheie") to it.getString("nume") }) { perioada = it } }
                for (g in x.lista("grafice")) item(g.getString("cheie")) { Grafic(g) }
            } else {
                item { CampText("Caută după email", cauta, KeyboardOptions(keyboardType = KeyboardType.Email)) { cauta = it } }
                item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for (f in x.lista("filtre")) { val k = f.getString("cheie"); if (f.getInt("n") > 0 || k == stare || k.isEmpty()) FilterChip(k == stare, { stare = k }, { Text("${f.getString("nume")} ${f.getInt("n")}") }, Modifier.heightIn(min = 44.dp)) } } }
                if (conturi.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Niciun cont", if (cauta.isBlank() && stare.isEmpty()) "Aici apar clienții, pe măsură ce își fac cont." else "Schimbă căutarea sau filtrul.") }
                else grup { for (c in conturi) Row(Modifier.fillMaxWidth().clickable { nav.du("client/${c.getString("id")}") }.padding(18.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(c.getString("email")); Text(c.getString("detaliu"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                    Stare(c.getString("stare"), c.getString("stareText"))
                } }
                if (conturi.size < x.getInt("total")) grup { RandText("Arată mai multe", Icons.Outlined.Add, "${conturi.size} din ${x.getInt("total")}", activ = !lucreaza) { lucru.launch { ia(true) } } }
            }
        }
        if (incepe != null) grup("Contul tău") {
            RandText("Fac și evidența mea", Icons.Outlined.EditNote, "Contul de administrator nu plătește", sageata = true, apasa = incepe)
            RandText("Ieși din cont", Icons.AutoMirrored.Outlined.Logout, d.cont.stare?.email) { lucru.launch { erori.incearca { d.iesiDinCont(context) } } }
        }
    }
}
@Composable private fun Exemplu(text: String, buton: String, f: () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFFDFE4FF)).padding(16.dp), Arrangement.spacedBy(10.dp)) {
    Text(text, color = Cerneala, fontWeight = FontWeight.SemiBold); Button(f, Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(Cobalt, Color.White), shape = RoundedCornerShape(14.dp)) { Text(buton) }
}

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
            val m = d.cont.administreaza(id, a.getString("cheie")); android.widget.Toast.makeText(context, m, android.widget.Toast.LENGTH_LONG).show()
            if (a.getString("cheie") == "sterge") nav.popBackStack() else ia()
        }
        lucreaza = false
    } } }
    Ecran(date?.getString("email") ?: "Client", { nav.inapoi() }) {
        val x = date
        if (x == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { if (lucreaza) CircularProgressIndicator() } }; return@Ecran }
        grup("Cont") { for (r in x.lista("randuri")) RandSuma(r.getString("nume"), r.getString("valoare")) }
        x.optJSONObject("vedere")?.let { v -> grup(null, "Se deschide aplicația exact cum e la el acum, cu date de exemplu în loc de registrul lui.") { RandText("Vezi ca el", Icons.Outlined.Visibility) { vedere = v } } }
        x.optJSONObject("zile")?.let { z -> grup("Zile gratuite", z.getString("text")) {
            CampText("Câte zile, de acum", zile, androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) { t -> zile = t.filter { it in '0'..'9' }.take(4) }
            FlowRow(Modifier.padding(18.dp, 4.dp), Arrangement.spacedBy(8.dp)) { for (n in listOf(1, 2, 3, 7, 30)) FilterChip(zile == "$n", { zile = "$n" }, { Text(if (n == 1) "1 zi" else if (n < 20) "$n zile" else "$n de zile") }) }
            val n = zile.toIntOrNull()
            RandText("Salvează zilele", Icons.Outlined.EventAvailable, activ = !lucreaza && n != null && n in z.getInt("min")..z.getInt("max")) { lucreaza = true; lucru.launch { erori.incearca { val m = d.cont.administreaza(id, "gratuit-$n"); android.widget.Toast.makeText(context, m, android.widget.Toast.LENGTH_LONG).show(); ia() }; lucreaza = false } }
        } }
        val a = x.lista("actiuni").filter { !it.getString("cheie").startsWith("gratuit") || !x.has("zile") }
        if (a.isNotEmpty()) grup("Ce poți face", "Registrul și documentele clientului nu se văd aici.") { for (y in a) RandText(y.getString("nume"), simbol(y.getString("cheie")), rosu = y.getBoolean("periculos"), activ = !lucreaza) { actiune = y } }
        grup("Plăți", x.poate("nota")) { val p = x.lista("plati"); if (p.isEmpty()) RandText("Nicio plată încă", Icons.Outlined.Payments); for (r in p) RandSuma(r.getString("nume"), r.getString("valoare"), r.getString("detaliu")) }
    }
}
