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
                if (cuCod || !cuGoogle) {
                    if (cuGoogle) Text("sau cu un cod pe email", Modifier.align(Alignment.CenterHorizontally))
                    CampAlb("Emailul tău", email, KeyboardOptions(keyboardType = KeyboardType.Email)) { email = it }
                    ButonAlb("Trimite-mi codul", '@' in email, lucreaza && !cuGoogle) { if (d.evidenta != null && !d.cont.esteAlLui(email)) altCont = { trimite() } else fa { trimite() } }
                }
                Text("Prima dată o încerci gratuit, fără card. Datele se păstrează criptat în contul tău și le găsești pe orice telefon.", style = MaterialTheme.typography.bodyMedium)
                TextButton({ erori.incearca { Export.pagina(context, CONFIDENTIALITATE) } }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White), contentPadding = PaddingValues(0.dp)) { Text("Politica de confidențialitate") }
            } else {
                TitluAlb("Scrie codul", "L-am trimis la ${email.trim()}. Este bun 10 minute. Dacă nu îl vezi, caută și în Spam.")
                CampAlb("Codul din email", cod, KeyboardOptions(keyboardType = KeyboardType.NumberPassword)) { n -> cod = n.filter { it.isDigit() }.take(6); if (cod.length == 6 && !lucreaza) intra() }
                ButonAlb("Intră", cod.length == 6, lucreaza, f = ::intra)
                Row { for ((t, f) in listOf<Pair<String, () -> Unit>>("Trimite alt cod" to { fa { trimite() } }, "Schimbă emailul" to { trimis = false }))
                    TextButton(f, enabled = !lucreaza, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t) } }
            }
        }
    }
}
const val CONFIDENTIALITATE = "https://github.com/ItsRagnarok/evidenta-pfa-ios/blob/main/CONFIDENTIALITATE.md"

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

@Composable fun AbonamentEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val s = d.cont.stare
    val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var anual by rememberSaveable { mutableStateOf(true) }
    var lucreaza by remember { mutableStateOf(false) }
    var retrage by remember { mutableStateOf(false) }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    if (retrage) Confirma("Te retragi din contract?", "Abonamentul se oprește acum și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.", "Retrage-mă", renunta = { retrage = false }) { fa { d.cont.retrage() } }
    Ecran("Abonament", { nav.inapoi() }) {
        if (s == null) return@Ecran
        if (s.abonament) {
            grup(subsol = if (s.seOpreste) "Abonamentul nu se mai reînnoiește. Până atunci ai acces la tot." else "Se reînnoiește singur. Îl oprești oricând.") { RandSuma("ȚinCont", "Activ", "Până pe ${ziua(s.accesPana)}", tare = true) }
            grup {
                RandText("Gestionează abonamentul", Icons.Outlined.CreditCard, "Cardul, facturile și oprirea, pe pagina Stripe", activ = !lucreaza) { fa { Export.pagina(context, d.cont.adresaPortal()) } }
                RandText("Retrage-te din contract", Icons.AutoMirrored.Outlined.Undo, "În primele 14 zile, cu banii înapoi", activ = !lucreaza) { retrage = true }
            }
            return@Ecran
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cobalt).padding(20.dp), Arrangement.spacedBy(12.dp)) {
                Text(if (d.cont.acces) "Perioada gratuită: ${ramas(s.accesPana)}" else "Perioada gratuită s-a încheiat", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                for (t in listOf("Registrul, taxele și termenele, explicate pas cu pas", "Încasările vin singure din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Datele în siguranță în contul tău, pe orice telefon"))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Outlined.Check, null, tint = Portocaliu); Text(t, color = Color.White) }
            }
        }
        item {
            @Composable fun plan(t: String, p: String, sub: String, a: Boolean) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(2.dp, if (anual == a) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).selectable(anual == a) { anual = a }.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                RadioButton(anual == a, null); Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.Bold); Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }; Text(p, style = stilSuma(true))
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { plan("Un an", Preturi.AN, Preturi.AN_DETALIU, true); plan("O lună", Preturi.LUNA, "Fără obligații", false) }
        }
        item { ButonMare("Continuă la plată", lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(anual)) } } }
        item { Nota("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, datele rămân în cont: le vezi și le exporți, dar nu mai poți adăuga.") }
        item { TextButton({ fa { d.cont.improspateaza() } }, enabled = !lucreaza) { Text("Am plătit, verifică din nou") } }
    }
}
object Preturi { const val LUNA = "29,99 lei"; const val AN = "249,99 lei"; const val AN_DETALIU = "20,83 lei pe lună, cu 109,89 lei mai puțin" }
fun ziua(s: Long) = Zi.din(Instant.ofEpochSecond(s).atZone(ZoneId.systemDefault()).toLocalDate()).text
fun ramas(pana: Long): String { val m = (pana - System.currentTimeMillis() / 1000).coerceAtLeast(0) / 60; return if (m >= 2 * 1440) "încă ${m / 1440} zile" else if (m >= 120) "încă ${m / 60} ore" else "încă $m minute" }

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
    val erori = rememberErori()
    val prag = ReguliFiscale.pentru(d.an)?.salarii(6) ?: Bani.lei(24_300)
    val gata = when (pas) { 0 -> nume.isNotBlank(); 1 -> regim == Regim.real || (Bani.citeste(norma) ?: Bani.zero) > Bani.zero; else -> true }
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
                    0 -> {
                        TitluAlb("Ce formă ai?", "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                        CampAlb("Numele, de exemplu Ana Marin PFA", nume, KeyboardOptions(KeyboardCapitalization.Words)) { nume = it }
                        optiune("PFA", "Persoană fizică autorizată", forma == Forma.pfa) { forma = Forma.pfa }
                        optiune("II", "Întreprindere individuală", forma == Forma.ii) { forma = Forma.ii }
                        optiune("IF", "Întreprindere familială. Partea ta din venit o pui apoi în Setări.", forma == Forma.`if`) { forma = Forma.`if` }
                    }
                    1 -> {
                        TitluAlb("Cum ești impozitat?", "Scrie în Declarația unică depusă anul acesta.")
                        optiune("Sistem real", "Plătești în funcție de ce încasezi și ce cheltuiești. Ții registrele complete.", regim == Regim.real) { regim = Regim.real }
                        optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate.", regim == Regim.norma) { regim = Regim.norma }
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
                ButonAlb(if (pas < 2) "Continuă" else "Începe", gata, m = Modifier.weight(1f)) {
                    if (pas < 2) pas++ else erori.incearca {
                        var e = Evidenta(nume = nume.trim(), profil = Profil(forma, regim), persoana = SituatiePersonala(pensionar = pensionar, elev = elev, sistemPropriuDePensii = propriu))
                        if (salariu) e = e.cuSalarii(prag, d.an)
                        if (regim == Regim.norma) e = e.copy(norme = mapOf(d.an to Bani.citeste(norma)!!))
                        d.inlocuieste(e)
                    }
                }
            }
        }
    }
}
