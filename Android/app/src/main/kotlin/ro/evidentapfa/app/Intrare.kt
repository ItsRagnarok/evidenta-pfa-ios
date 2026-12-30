package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import kotlinx.coroutines.launch
import ro.evidentapfa.core.*
import java.time.Instant
import java.time.ZoneId

@Composable private fun CampAlb(t: String, v: String, k: KeyboardOptions, f: (String) -> Unit) = TextField(v, f, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t) }, shape = RoundedCornerShape(16.dp), keyboardOptions = k,
    colors = TextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, focusedTextColor = Cerneala, unfocusedTextColor = Cerneala, focusedLabelColor = Cobalt, unfocusedLabelColor = Color(0xFF50536B), cursorColor = Cobalt, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
@Composable private fun ButonAlb(t: String, activ: Boolean, lucreaza: Boolean = false, m: Modifier = Modifier.fillMaxWidth(), f: () -> Unit) = Button(f, m.heightIn(min = 54.dp), activ && !lucreaza, RoundedCornerShape(16.dp), ButtonDefaults.buttonColors(Color.White, Cerneala, Color.White.copy(alpha = .4f), Cerneala.copy(alpha = .6f))) {
    if (lucreaza) CircularProgressIndicator(Modifier.size(22.dp), Cobalt, 2.5.dp) else Text(t, style = MaterialTheme.typography.titleMedium)
}
@Composable private fun TitluAlb(t: String, s: String) = Column(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) { Text(t, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold); Text(s) }

/** Intrarea în cont, cu Google sau cu un cod primit pe email. Fără parolă, deci nimeni nu își pierde datele pentru că a uitat-o. */
@Composable fun Intrare(cuGoogle: Boolean = IntrareGoogle.pornita, cuCod: Boolean = BuildConfig.COD_EMAIL) {
    val d = LocalDepozit.current
    var cuEmail by rememberSaveable { mutableStateOf(cuCod) }
    LaunchedEffect(Unit) { if (!cuEmail && cuGoogle) cuEmail = d.cont.areEmail() }
    var email by rememberSaveable { mutableStateOf("") }
    var cod by rememberSaveable { mutableStateOf("") }
    var trimis by rememberSaveable { mutableStateOf(false) }
    var lucreaza by remember { mutableStateOf(false) }
    /** Ce facem după ce omul acceptă să șteargă de pe telefon datele altui cont. */
    var altCont by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    val erori = rememberErori()
    val c = rememberCoroutineScope()
    val context = LocalContext.current
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    fun intra() = fa { d.cont.intra(email, cod, d.evidenta != null); d.cont.sincronizeaza(d) }
    suspend fun trimite() { d.cont.trimiteCod(email); cod = ""; trimis = true }
    altCont?.let { f -> Confirma("Intri cu alt cont?", "Pe telefon sunt datele contului ${d.cont.proprietar}. Ca să nu se amestece, ele se șterg de pe acest telefon și rămân în contul lor. Ce nu apucase să se salveze în cont se pierde.", "Șterge și continuă", renunta = { altCont = null }) { fa { d.cont.uita(); d.golesteTelefonul(context); f() } } }
    BaraDeSusAlba()
    Surface(Modifier.fillMaxSize(), color = Cobalt, contentColor = Color.White) {
        Column(Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
            Logo(Modifier.border(1.dp, Color.White.copy(alpha = .4f), RoundedCornerShape(22.dp)))
            if (!trimis) {
                TitluAlb("ȚinCont", "Îți ții singur evidența, iar aplicația îți spune ce ai de făcut.")
                if (cuGoogle) ButonAlb("Continuă cu Google", true, lucreaza) { fa {
                    val (adresa, bilet) = IntrareGoogle.cere(context) ?: return@fa
                    suspend fun gata() { d.cont.intraGoogle(adresa, bilet, d.evidenta != null); d.cont.sincronizeaza(d) }
                    if (d.evidenta != null && !d.cont.esteAlLui(adresa)) altCont = { gata() } else gata()
                } }
                if (cuEmail || !cuGoogle) {
                    if (cuGoogle) Text("sau", Modifier.align(Alignment.CenterHorizontally))
                    CampAlb("Emailul tău", email, KeyboardOptions(keyboardType = KeyboardType.Email)) { email = it }
                    ButonAlb("Continuă cu emailul", '@' in email, lucreaza && !cuGoogle) { if (d.evidenta != null && !d.cont.esteAlLui(email)) altCont = { trimite() } else fa { trimite() } }
                }
                Text("Fără parolă. Contul se face singur la prima intrare.", style = MaterialTheme.typography.bodyMedium)
                Text("Primele 24 de ore sunt gratuite: pui cardul, dar plătești 0 lei și poți opri oricând. Datele se păstrează criptat în contul tău și le găsești pe orice telefon.", style = MaterialTheme.typography.bodyMedium)
                TextButton({ erori.incearca { Export.pagina(context, CONFIDENTIALITATE) } }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), contentPadding = PaddingValues(0.dp)) { Text("Politica de confidențialitate") }
            } else {
                TitluAlb("Scrie codul", "Ți-am trimis un email la ${email.trim()}, cu un cod de 6 cifre. Este bun 10 minute. Dacă nu îl vezi, caută și în Spam.")
                CampAlb("Codul din email", cod, KeyboardOptions(keyboardType = KeyboardType.NumberPassword)) { n -> cod = n.filter { it.isDigit() }.take(6); if (cod.length == 6 && !lucreaza) intra() }
                ButonAlb("Intră", cod.length == 6, lucreaza, f = ::intra)
                Row { for ((t, f) in listOf<Pair<String, () -> Unit>>("Trimite alt cod" to { fa { trimite() } }, "Schimbă emailul" to { trimis = false }))
                    TextButton(f, enabled = !lucreaza, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t) } }
            }
        }
    }
}
const val CONFIDENTIALITATE = "https://tincont.electrofield.ro/confidentialitate"

/** Evidența s-a schimbat pe două telefoane fără internet: alege omul, nu aplicația. */
@Composable fun ConflictDialog() {
    val d = LocalDepozit.current
    val x = d.cont.conflict ?: return
    val c = rememberCoroutineScope()
    var lucreaza by remember { mutableStateOf(false) }
    fun alege(t: Boolean) { lucreaza = true; c.launch { d.cont.alege(d, t); lucreaza = false } }
    fun descrie(e: Evidenta?) = "${e?.registru?.operatiuni?.size ?: 0} operațiuni" + (e?.registru?.operatiuni?.maxOfOrNull { it.data }?.let { ", ultima din ${it.text}" } ?: "")
    AlertDialog({}, { TextButton({ alege(true) }, enabled = !lucreaza) { Text("Păstrează de pe telefon") } }, dismissButton = { TextButton({ alege(false) }, enabled = !lucreaza) { Text("Ia din cont") } }, title = { Text("Ai două variante ale evidenței") },
        text = { Text("Pe telefon: ${descrie(d.evidenta)}.\nÎn cont: ${descrie(x)}.\n\nRămâne una singură. Dacă ai adăugat ceva doar în cealaltă, adaugi din nou după aceea.") })
}

fun candva(s: Long): String { val t = Instant.ofEpochSecond(s).atZone(ZoneId.systemDefault()); return Abonare.candva(Zi.din(t.toLocalDate()), t.hour, t.minute, Zi.din(java.time.LocalDate.now())) }

@Composable private fun Planuri(anual: Boolean, alege: (Boolean) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for ((t, sub, a) in listOf(Triple("Un an", Abonare.AN_DETALIU, true), Triple("O lună", "Fără obligații", false))) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(2.dp, if (anual == a) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).selectable(anual == a) { alege(a) }.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RadioButton(anual == a, null); Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Bold); Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }; Text(Abonare.pret(a), style = stilSuma(true))
    }
}
@Composable private fun ButonContur(t: String, activ: Boolean, culoare: Color = MaterialTheme.colorScheme.primary, f: () -> Unit) = OutlinedButton(f, Modifier.fillMaxWidth().heightIn(min = 52.dp), activ, RoundedCornerShape(16.dp), ButtonDefaults.outlinedButtonColors(contentColor = culoare), border = androidx.compose.foundation.BorderStroke(2.dp, culoare)) { Text(t, style = MaterialTheme.typography.titleMedium) }
@Composable private fun Iesire(lucreaza: Boolean, fa: (suspend () -> Unit) -> Unit) { val d = LocalDepozit.current; val c = LocalContext.current; TextButton({ fa { d.iesiDinCont(c) } }, enabled = !lucreaza) { Text("Ieși din cont (${d.cont.stare?.email.orEmpty()})") } }

/** Contul nou alege abonamentul și pune cardul. Azi plătește 0 lei, iar după 24 de ore se ia suma aleasă. */
@Composable fun CardIntai() {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var anual by rememberSaveable { mutableStateOf(true) }
    var lucreaza by remember { mutableStateOf(false) }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    @Composable fun pas(culoare: Color, t: String, s: String, lei: String) = Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 4.dp).size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(culoare)); Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Bold); Text(s, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }; Text(lei, style = stilSuma(true))
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
            Logo()
            TitluAlb("Încearcă gratuit", "Ai 24 de ore gratuite, cu tot inclus. Alege ce urmează după ele.")
            Planuri(anual) { anual = it }
            Grup { pas(Cobalt, "Azi", "Folosești tot", "0 lei"); pas(Portocaliu, candva(System.currentTimeMillis() / 1000 + 86_400).replaceFirstChar { it.uppercase() }, "Începe abonamentul, dacă nu îl oprești până atunci", Abonare.pret(anual)) }
            ButonMare("Începe cele 24 de ore gratuite", lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(anual)) } }
            Nota(Abonare.EXPLICATIE)
            TextButton({ fa { d.cont.improspateaza(); if (!d.cont.acces) throw EroareCuMesaj("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } }, enabled = !lucreaza) { Text("Am pus cardul, verifică din nou") }
            Iesire(lucreaza, ::fa)
        }
    }
}

/** Contul închis: datele rămân, se pot exporta, iar plata îl redeschide. */
@Composable fun ContInchis() {
    val nav = androidx.navigation.compose.rememberNavController()
    NavHost(nav, "inchis") { composable("inchis") { Inchis { nav.du("sterge") } }; composable("sterge") { StergeTotEcran(nav) } }
}
@Composable private fun Inchis(sterge: () -> Unit) {
    val d = LocalDepozit.current
    val s = d.cont.stare ?: return
    val st = d.cont.abonare ?: return
    val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var lucreaza by remember { mutableStateOf(false) }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    fun verifica() = fa { d.cont.improspateaza(); if (!d.cont.acces) throw EroareCuMesaj("Plata nu a ajuns încă. Încearcă peste câteva secunde.") }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Spacer(Modifier.height(32.dp))
            Patrat(Portocaliu, 76.dp) { Icon(Icons.Outlined.Lock, null, Modifier.size(36.dp)) }
            Text("Contul este închis", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text(Abonare.motiv(st, s.anual), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            if (st == StareAbonament.deVerificat) ButonMare("Verifică din nou", lucreaza = lucreaza) { verifica() }
            else {
                fun text(a: Boolean) = "Plătește ${Abonare.pret(a)} ${if (a) "pe an" else "pe lună"}"
                ButonMare(text(s.anual), lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(s.anual)) } }
                ButonContur(text(!s.anual), !lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(!s.anual)) } }
                TextButton({ verifica() }, enabled = !lucreaza) { Text("Am plătit, verifică din nou") }
            }
            Text("Datele tale sunt păstrate în siguranță.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            d.evidenta?.let { e -> TextButton({ erori.incearca { Export.trimite(context, Export.copie(context, e, d.azi)) } }) { Text("Exportă o copie a datelor") }; TextButton(sterge) { Text("Șterge contul") } }
            Iesire(lucreaza, ::fa)
        }
    }
}

@Composable fun AbonamentEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val s = d.cont.stare
    val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var anual by rememberSaveable { mutableStateOf(true) }
    var lucreaza by remember { mutableStateOf(false) }
    var retrage by remember { mutableStateOf(false) }
    var opreste by remember { mutableStateOf(false) }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    if (retrage) Confirma("Te retragi din contract?", "Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.", "Retrage-mă", renunta = { retrage = false }) { fa { d.cont.retrage() } }
    if (opreste && s != null) Confirma("Oprești abonamentul?", "Nu se ia niciun ban. Folosești aplicația până ${candva(s.seTaxeaza)}, iar datele rămân în cont.", "Oprește", renunta = { opreste = false }) { fa { d.cont.opreste(true) } }
    @Composable fun card(continut: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cobalt).padding(20.dp), Arrangement.spacedBy(12.dp), content = continut)
    Ecran("Abonament", { nav.inapoi() }) {
        if (s == null) return@Ecran
        when (d.cont.abonare) {
            StareAbonament.proba -> {
                item { card {
                    Text("Gratuit până ${candva(s.seTaxeaza)}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (s.seOpreste) "Ai oprit abonamentul. Nu se ia niciun ban, iar contul se închide atunci." else "După aceea se plătesc ${Abonare.pret(s.anual)} pentru ${if (s.anual) "un an" else "o lună"}.", color = Color.White)
                } }
                if (s.seOpreste) item { ButonMare("Continuă cu abonamentul", lucreaza = lucreaza) { fa { d.cont.opreste(false) } } }
                grup { RandText("Cardul și facturile", Icons.Outlined.CreditCard, "Pe pagina Stripe", activ = !lucreaza) { fa { Export.pagina(context, d.cont.adresaPortal()) } } }
                if (!s.seOpreste) {
                    item { ButonContur("Oprește, nu vreau să plătesc", !lucreaza, MaterialTheme.colorScheme.error) { opreste = true } }
                    item { Nota("Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont.") }
                }
            }
            StareAbonament.activ -> {
                grup(subsol = if (s.seOpreste) "Abonamentul nu se mai reînnoiește. Până atunci ai acces la tot." else "Se reînnoiește singur. Îl oprești oricând.") { RandSuma("ȚinCont", Abonare.pret(s.anual), "Activ până pe ${ziua(s.accesPana)}", tare = true) }
                grup {
                    RandText("Gestionează abonamentul", Icons.Outlined.CreditCard, "Cardul, facturile și oprirea, pe pagina Stripe", activ = !lucreaza) { fa { Export.pagina(context, d.cont.adresaPortal()) } }
                    RandText("Retrage-te din contract", Icons.AutoMirrored.Outlined.Undo, "În primele 14 zile, cu banii înapoi", activ = !lucreaza) { retrage = true }
                }
            }
            else -> {
                item { card {
                    Text("Perioada gratuită: ${ramas(s.accesPana)}", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    for (t in listOf("Registrul, taxele și termenele, explicate pas cu pas", "Facturile din Oblio, legate de bancă", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Datele în siguranță în contul tău, pe orice telefon"))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Outlined.Check, null, tint = Portocaliu); Text(t, color = Color.White) }
                } }
                item { Planuri(anual) { anual = it } }
                item { ButonMare("Continuă la plată", lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(anual)) } } }
                item { Nota("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.") }
                item { TextButton({ fa { d.cont.improspateaza() } }, enabled = !lucreaza) { Text("Am plătit, verifică din nou") } }
            }
        }
    }
}
fun ziua(s: Long) = Zi.din(Instant.ofEpochSecond(s).atZone(ZoneId.systemDefault()).toLocalDate()).text
fun ramas(pana: Long): String { val m = (pana - System.currentTimeMillis() / 1000).coerceAtLeast(0) / 60; return if (m >= 2 * 1440) "încă ${(m + 720) / 1440} zile" else if (m >= 120) "încă ${m / 60} ore" else "încă $m minute" }

/** Primii pași: ce formă ai, cum ești impozitat și ce altceva mai ești. */
@Composable fun Pornire() {
    val d = LocalDepozit.current
    var pas by rememberSaveable { mutableIntStateOf(0) }
    var nume by rememberSaveable { mutableStateOf("") }
    var forma by rememberSaveable { mutableStateOf(Forma.pfa) }
    var regim by rememberSaveable { mutableStateOf(Regim.real) }
    var norma by rememberSaveable { mutableStateOf("") }
    var salariu by rememberSaveable { mutableStateOf(false) }
    var pensionar by rememberSaveable { mutableStateOf(false) }
    var elev by rememberSaveable { mutableStateOf(false) }
    var propriu by rememberSaveable { mutableStateOf(false) }
    // Fără cont nu avem pe cine întreba, deci se completează de mână.
    var deMana by rememberSaveable { mutableStateOf(!d.cont.pornit) }
    var cui by rememberSaveable { mutableStateOf("") }
    var gasita by remember { mutableStateOf<FirmaGasita?>(null) }
    var lucreaza by remember { mutableStateOf(false) }
    val lucru = rememberCoroutineScope()
    val erori = rememberErori()
    fun alegeForma(f: Forma) { forma = f; if (!f.poateNorma) regim = Regim.real }
    val prag = ReguliFiscale.pentru(d.an)?.salarii(6) ?: Bani.lei(24_300)
    val gata = when (pas) { 0 -> if (deMana) nume.isNotBlank() else gasita?.potrivit ?: (cui.count { it.isDigit() } >= 2); 1 -> regim == Regim.real || (Bani.citeste(norma) ?: Bani.zero) > Bani.zero; else -> true }
    androidx.activity.compose.BackHandler(pas > 0) { pas-- }
    @Composable fun optiune(t: String, s: String, ales: Boolean, f: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (ales) Color.Black.copy(alpha = .28f) else Color.Transparent)
        .border(2.dp, Color.White.copy(alpha = if (ales) 1f else .4f), RoundedCornerShape(20.dp)).selectable(ales, onClick = f).padding(18.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(t, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text(s) }
        Icon(if (ales) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null)
    }
    BaraDeSusAlba()
    Surface(Modifier.fillMaxSize(), color = Cobalt, contentColor = Color.White) {
        Column(Modifier.safeDrawingPadding().padding(20.dp), Arrangement.spacedBy(18.dp)) {
            Row(Modifier.semantics { contentDescription = "Pasul ${pas + 1} din 3" }, Arrangement.spacedBy(5.dp)) { repeat(3) { Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = if (it <= pas) 1f else .3f))) } }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
                when (pas) {
                    0 -> if (!deMana) { val g = gasita
                        @Composable fun legatura(t: String, f: () -> Unit) = TextButton(f, enabled = !lucreaza, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), contentPadding = PaddingValues(0.dp)) { Text(t) }
                        if (g == null) {
                            TitluAlb("Care e CUI-ul tău?", "Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.")
                            CampAlb("CUI", cui, KeyboardOptions(keyboardType = KeyboardType.Number)) { cui = it.take(14) }
                            legatura("Completez singur") { deMana = true }
                        } else {
                            TitluAlb(if (g.potrivit) "Asta e activitatea ta?" else "Nu e pentru acest CUI", if (g.potrivit) "Datele sunt cele de la ANAF." else "Verifică dacă ai scris CUI-ul corect.")
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp), Arrangement.spacedBy(10.dp)) {
                                Text(g.nume, color = Cerneala, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                                for ((k, v) in g.randuri) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(k, Modifier.weight(.8f), Color(0xFF50536B), style = MaterialTheme.typography.bodyMedium); Text(v, Modifier.weight(1.4f), Cerneala, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold) }
                            }
                            g.mesaj?.let { Text(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Portocaliu).padding(16.dp), Cerneala, fontWeight = FontWeight.SemiBold) }
                            if (g.potrivit && g.forma == null) { Text("ANAF nu spune ce formă ai. Alege tu:"); for (f in Forma.entries) optiune(f.nume, f.explicatie, forma == f) { alegeForma(f) } }
                            // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
                            if (!g.potrivit && d.cont.abonare == StareAbonament.proba) {
                                if (d.cont.stare?.seOpreste == true) Text("Abonamentul este oprit. Nu se ia niciun ban.")
                                else { Text("Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic."); legatura("Oprește abonamentul") { lucreaza = true; lucru.launch { erori.incearca { d.cont.opreste(true) }; lucreaza = false } } }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { legatura("Alt CUI") { gasita = null; cui = "" }; if (g.potrivit) legatura("Completez singur") { deMana = true; nume = g.nume } }
                        }
                    } else {
                        TitluAlb("Ce formă ai?", "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                        CampAlb("Numele activității", nume, KeyboardOptions(KeyboardCapitalization.Words)) { nume = it }
                        for (f in Forma.entries) optiune(f.nume, f.explicatie, forma == f) { alegeForma(f) }
                        if (d.cont.pornit) TextButton({ deMana = false; gasita = null }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), contentPadding = PaddingValues(0.dp)) { Text("Caut după CUI") }
                    }
                    1 -> {
                        TitluAlb("Cum ești impozitat?", "Scrie în Declarația unică depusă anul acesta.")
                        optiune("Sistem real", "Plătești în funcție de ce încasezi și ce cheltuiești. Ții registrele complete.", regim == Regim.real) { regim = Regim.real }
                        if (!forma.poateNorma) Text("Profesiile liberale sunt impozitate doar în sistem real.") else optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate.", regim == Regim.norma) { regim = Regim.norma }
                        if (regim == Regim.norma) CampAlb("Norma ta pe ${d.an}, în lei", norma, KeyboardOptions(keyboardType = KeyboardType.Decimal)) { norma = it }
                    }
                    else -> {
                        TitluAlb("Mai ești și altceva?", "Schimbă contribuțiile minime. Poți sări peste.")
                        optiune("Angajat", "Ai salarii de cel puțin ${prag.lei} lei brut în ${d.an}", salariu) { salariu = !salariu }
                        optiune("Pensionar", "Nu datorezi CAS", pensionar) { pensionar = !pensionar }
                        optiune("Elev sau student", "Sub 26 de ani", elev) { elev = !elev }
                        optiune("Sistem propriu de pensii", "De exemplu avocat sau notar", propriu) { propriu = !propriu }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pas > 0) TextButton({ pas-- }, Modifier.heightIn(min = 54.dp), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text("Înapoi") }
                ButonAlb(if (pas == 0 && !deMana) (if (gasita == null) "Caută" else "Da, continuă") else if (pas < 2) "Continuă" else "Începe", gata, lucreaza, Modifier.weight(1f)) {
                    if (pas == 0 && !deMana && gasita == null) { lucreaza = true; lucru.launch { erori.incearca { gasita = d.cont.cautaFirma(cui).also { it.forma?.let(::alegeForma) } }; lucreaza = false } }
                    else if (pas < 2) pas++ else erori.incearca {
                        var e = Evidenta(nume = nume.trim(), profil = Profil(forma, regim), persoana = SituatiePersonala(pensionar = pensionar, elev = elev, sistemPropriuDePensii = propriu))
                        if (!deMana) gasita?.let { e = e.cuFirma(it.copy(forma = forma)) }
                        if (salariu) e = e.cuSalarii(prag, d.an)
                        if (regim == Regim.norma) e = e.copy(norme = mapOf(d.an to Bani.citeste(norma)!!))
                        d.inlocuieste(e)
                    }
                }
            }
        }
    }
}
