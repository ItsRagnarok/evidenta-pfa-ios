package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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

/** Conturile clienților. Textele și acțiunile vin de la server; registrul clienților nu se vede aici. */
@Composable fun AdminEcran(nav: NavHostController, incepe: (() -> Unit)? = null) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val lucru = rememberCoroutineScope()
    val erori = rememberErori()
    var cauta by rememberSaveable { mutableStateOf("") }
    var stare by rememberSaveable { mutableStateOf("") }
    var date by remember { mutableStateOf<JSONObject?>(null) }
    var conturi by remember { mutableStateOf(emptyList<JSONObject>()) }
    var lucreaza by remember { mutableStateOf(false) }
    suspend fun ia(maiMult: Boolean = false) {
        lucreaza = true
        erori.incearca { val r = d.cont.administrare(cauta, stare, if (maiMult) conturi.size else 0); date = r; conturi = if (maiMult) conturi + r.lista("conturi") else r.lista("conturi") }
        lucreaza = false
    }
    LaunchedEffect(cauta, stare) { if (date != null) delay(350); ia() }
    Ecran("Administrare", if (incepe == null) ({ nav.inapoi() }) else null, actiuni = { IconButton({ lucru.launch { ia() } }, enabled = !lucreaza) { Icon(Icons.Outlined.Refresh, "Reîncarcă") } }) {
        val x = date
        if (x == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { if (lucreaza) CircularProgressIndicator() } } } else {
            for ((i, c) in x.lista("cifre").withIndex()) item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (i == 0) Cobalt else Color(0xFFDFE4FF)).padding(20.dp, 16.dp)) {
                val scris = if (i == 0) Color.White else Cerneala
                Text(c.getString("nume"), color = scris); Text(c.getString("valoare"), color = scris, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold); c.poate("detaliu")?.let { Text(it, color = scris, style = MaterialTheme.typography.bodyMedium) }
            } }
            item { CampText("Caută după email", cauta, KeyboardOptions(keyboardType = KeyboardType.Email)) { cauta = it } }
            item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for (f in x.lista("filtre")) { val k = f.getString("cheie"); if (f.getInt("n") > 0 || k == stare || k.isEmpty()) FilterChip(k == stare, { stare = k }, { Text("${f.getString("nume")} ${f.getInt("n")}") }, Modifier.heightIn(min = 44.dp)) } } }
            if (conturi.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Niciun cont", if (cauta.isBlank() && stare.isEmpty()) "Aici apar clienții, pe măsură ce își fac cont." else "Schimbă căutarea sau filtrul.") }
            else grup { for (c in conturi) Row(Modifier.fillMaxWidth().clickable { nav.du("client/${c.getString("id")}") }.padding(18.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(c.getString("email")); Text(c.getString("detaliu"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                Stare(c.getString("stare"), c.getString("stareText"))
            } }
            if (conturi.size < x.getInt("total")) grup { RandText("Arată mai multe", Icons.Outlined.Add, "${conturi.size} din ${x.getInt("total")}", activ = !lucreaza) { lucru.launch { ia(true) } } }
        }
        if (incepe != null) grup("Contul tău") {
            RandText("Fac și evidența mea", Icons.Outlined.EditNote, "Contul de administrator nu plătește", sageata = true, apasa = incepe)
            RandText("Ieși din cont", Icons.AutoMirrored.Outlined.Logout, d.cont.stare?.email) { lucru.launch { erori.incearca { d.iesiDinCont(context) } } }
        }
    }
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
    LaunchedEffect(id) { erori.incearca { date = d.cont.client(id) }; lucreaza = false }
    actiune?.let { a -> Confirma("${a.getString("nume")}?", a.getString("intrebare"), a.getString("nume"), a.getBoolean("periculos"), renunta = { actiune = null }) { lucreaza = true; lucru.launch {
        erori.incearca {
            val m = d.cont.administreaza(id, a.getString("cheie")); android.widget.Toast.makeText(context, m, android.widget.Toast.LENGTH_LONG).show()
            if (a.getString("cheie") == "sterge") nav.popBackStack() else date = d.cont.client(id)
        }
        lucreaza = false
    } } }
    Ecran(date?.getString("email") ?: "Client", { nav.inapoi() }) {
        val x = date
        if (x == null) { item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { if (lucreaza) CircularProgressIndicator() } }; return@Ecran }
        grup("Cont") { for (r in x.lista("randuri")) RandSuma(r.getString("nume"), r.getString("valoare")) }
        val a = x.lista("actiuni")
        if (a.isNotEmpty()) grup("Ce poți face", "Registrul și documentele clientului nu se văd aici.") { for (y in a) RandText(y.getString("nume"), simbol(y.getString("cheie")), rosu = y.getBoolean("periculos"), activ = !lucreaza) { actiune = y } }
        grup("Plăți", x.poate("nota")) { val p = x.lista("plati"); if (p.isEmpty()) RandText("Nicio plată încă", Icons.Outlined.Payments); for (r in p) RandSuma(r.getString("nume"), r.getString("valoare"), r.getString("detaliu")) }
    }
}
