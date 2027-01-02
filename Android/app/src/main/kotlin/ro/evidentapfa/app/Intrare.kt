package ro.evidentapfa.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import kotlinx.coroutines.launch
import org.json.JSONObject
import ro.evidentapfa.core.*
import java.time.Instant
import java.time.ZoneId

/** Ușa aplicației: partea colorată de sus și foaia albă cu ce are omul de făcut. [jos] rămâne lipit de margine când e loc. */
@Composable private fun Usa(sus: @Composable ColumnScope.() -> Unit, fond: Color = Cobalt, jos: (@Composable ColumnScope.() -> Unit)? = null, continut: @Composable ColumnScope.() -> Unit) { BaraDeSus(fond == Cobalt)
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush(fond))) { val h = constraints.maxHeight
        // Foaia albă ajunge până jos când are loc și crește oricât când nu are, de exemplu la text mărit.
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) { androidx.compose.ui.layout.Layout({
            Column(Modifier.fillMaxWidth().background(fond).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(24.dp, 0.dp, 24.dp, 14.dp), content = sus)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(cul.card).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(24.dp, 24.dp, 24.dp, 20.dp), Arrangement.spacedBy(15.dp)) { continut(); if (jos != null) { Spacer(Modifier.weight(1f)); jos() } }
            Box(Modifier.background(fond))   // în spatele colțurilor rotunde
        }) { m, c -> val a = m[0].measure(c.copy(minHeight = 0)); val b = m[1].measure(c.copy(minHeight = (h - a.height).coerceAtLeast(0))); val f = m[2].measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, a.height + 30.dp.roundToPx())); layout(c.maxWidth, a.height + b.height) { f.place(0, 0); a.place(0, 0); b.place(0, a.height) } } }
    } }
/** Culoarea de sus continuă la tragere în jos, iar cea a foii la tragere în sus. */
@Composable private fun Brush(fond: Color) = androidx.compose.ui.graphics.Brush.verticalGradient(0f to fond, .5f to fond, .5f to cul.card, 1f to cul.card)
@Composable private fun Marca() = Row(Modifier.padding(0.dp, 10.dp, 0.dp, 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Logo(40.dp); T("ȚinCont", marime = 20, gros = 800, c = Color.White, strans = -.02) }
@Composable private fun Lozinca(t: String, marime: Int = 40, m: Modifier = Modifier) = T(t, m.semantics { heading() }, marime, 850, Color.White, 1.06, -.045)
@Composable private fun TitluUsa(t: String, s: String? = null) = Column { T(t, Modifier.semantics { heading() }, 28, 850, strans = -.035, rand = 1.1); if (s != null) T(s, Modifier.padding(top = 6.dp), c = cul.stins) }
@Composable private fun ButonUsa(t: String, fel: Char = 'p', activ: Boolean = true, lucreaza: Boolean = false, simbol: androidx.compose.ui.graphics.vector.ImageVector? = null, m: Modifier = Modifier.fillMaxWidth(), f: () -> Unit) = Buton(t, simbol, fel, m, activ, lucreaza, 56.dp, 17, apasa = f)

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
    altCont?.let { f -> Foaie({ altCont = null }) {
        H2("Intri cu alt cont?", "Pe telefon sunt datele contului ${d.cont.proprietar}. Ca să nu se amestece, ele se șterg de pe acest telefon și rămân în contul lor.")
        if (d.cont.nesalvat) Atentie("Se pierd dacă intri cu alt cont. Intră întâi cu ${d.cont.proprietar} ca să se salveze sau descarcă o copie.", "Pe telefon ai schimbări care nu au ajuns în cont.")
        d.evidenta?.let { e -> ButonLat("Descarcă o copie", Icons.Outlined.Download) { erori.incearca { Export.trimite(context, Export.copie(context, e, d.azi)) } } }
        ButonLat("Renunță", fel = 'p') { altCont = null }; ButonLat("Șterge și continuă", fel = 'r') { altCont = null; fa { d.golesteTelefonul(context); d.cont.uita(); f() } }
    } }
    // A intrat, dar registrul de pe telefon e al altui cont: nu pleacă nicăieri până nu alege omul.
    d.cont.deAles?.let { a -> AlCuiERegistrul(a, d.cont.proprietar.orEmpty(), d.evidenta, lucreaza, { pastreaza -> fa { d.cont.alegeRegistrul(pastreaza) { d.golesteTelefonul(context) }; d.cont.sincronizeaza(d) } }) { trimis = false; cod = ""; fa { d.cont.renuntaLaIntrare() } }; return }
    BackHandler(trimis && !lucreaza) { trimis = false }

    if (trimis) { Usa({ Marca(); Lozinca("Aproape gata.", m = Modifier.padding(bottom = 16.dp)) }) {
        TitluUsa("Verifică emailul", "Ți-am trimis un mesaj la ${email.trim()}. Scrie codul de 6 cifre din el.")
        CampCod(cod) { n -> cod = n; if (cod.length == 6 && !lucreaza) intra() }
        ButonUsa("Intră", activ = cod.length == 6, lucreaza = lucreaza, f = ::intra)
        T("Nu îl vezi? Caută și în Spam. Codul e bun 10 minute.", marime = 15, c = cul.stins)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Schimbă adresa", fel = 'g', m = Modifier.weight(1f), activ = !lucreaza, margini = 6.dp) { trimis = false }; Buton("Trimite alt cod", fel = 'g', m = Modifier.weight(1f), activ = !lucreaza, margini = 6.dp) { fa { trimite() } } }
    }; return }
    Usa({
        val mic = 14 / (androidx.compose.ui.platform.LocalDensity.current.fontScale / 1.1f).coerceAtLeast(1f)
        Marca(); Lozinca("Îți ții singur evidența.")
        Row(Modifier.padding(top = 20.dp, bottom = 14.dp).fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(20.dp)).semantics(mergeDescendants = true) { }) {
            @Composable fun parte(n: String, t: String, m: Int, f: Color, c: Color, w: Float) = Column(Modifier.weight(w).fillMaxHeight().heightIn(min = 112.dp).background(f).padding(if (w > 40) 14.dp else 10.dp, 14.dp), Arrangement.Bottom) { NumarMare(n, "", m, c, spus = "$n lei"); T(t, marime = mic, gros = 650, c = c, rand = 1.25) }
            parte("51,50", "îți rămân", 30, Cerneala, Color.White, 47f); parte("28,90", "taxe", 21, Portocaliu, Cerneala, 27f); parte("19,60", "cheltuieli", 18, Pal, Cerneala, 27f)
        }
        T("Exemplu: din 100 de lei încasați, la un PFA cu 160.401 lei pe an.", Modifier.padding(bottom = 12.dp), 14, c = Color.White)
    }, jos = { T("Politica de confidențialitate", Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { erori.incearca { Export.pagina(context, CONFIDENTIALITATE) } }.padding(12.dp, 12.dp), 14, 600, cul.prim) }) {
        if (cuGoogle) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(15.dp)).background(cul.card).border(1.5.dp, cul.linie, RoundedCornerShape(15.dp)).clickable(!lucreaza, role = Role.Button) { fa {
            val (adresa, bilet) = IntrareGoogle.cere(context) ?: return@fa
            suspend fun gata() { d.cont.intraGoogle(adresa, bilet, d.evidenta != null); d.cont.sincronizeaza(d) }
            if (d.evidenta != null && !d.cont.esteAlLui(adresa)) altCont = { gata() } else gata()
        } }.padding(16.dp, 8.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (lucreaza) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), cul.prim, 2.5.dp) else Image(painterResource(R.drawable.google), null, Modifier.size(20.dp)); T("Continuă cu Google", marime = 17, gros = 700) }
        if (cuEmail || !cuGoogle) {
            if (cuGoogle) Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { HorizontalDivider(Modifier.weight(1f), color = cul.linie); T("sau", marime = 15, c = cul.stins); HorizontalDivider(Modifier.weight(1f), color = cul.linie) }
            CampText("Emailul tău", email, EMAIL, m = Modifier.fillMaxWidth().semantics { contentType = androidx.compose.ui.autofill.ContentType.EmailAddress }, sugestie = "nume@exemplu.ro", inalt = 56.dp, marime = 17) { email = it }
            ButonUsa("Continuă cu emailul", activ = '@' in email, lucreaza = lucreaza && !cuGoogle) { if (d.evidenta != null && !d.cont.esteAlLui(email)) altCont = { trimite() } else fa { trimite() } }
        }
        T("24 de ore gratuite. Fără parolă. Contul se face singur la prima intrare.", Modifier.fillMaxWidth(), 14, c = cul.stins, aliniat = TextAlign.Center)
    }
}
const val CONFIDENTIALITATE = "https://tincont.electrofield.ro/confidentialitate"

/** Șase căsuțe, un singur câmp: codul se poate și lipi sau completa singur. */
@Composable private fun CampCod(cod: String, schimba: (String) -> Unit) { val focus = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BasicTextField(androidx.compose.ui.text.input.TextFieldValue(cod, androidx.compose.ui.text.TextRange(cod.length)), { n -> schimba(n.text.filter { it.isDigit() }.take(6)) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Codul din email"; contentType = androidx.compose.ui.autofill.ContentType.SmsOtpCode }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.Transparent), textStyle = androidx.compose.ui.text.TextStyle(Color.Transparent), decorationBox = { camp ->
        Box { Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.spacedBy(8.dp)) { for (i in 0..5) { val acum = i == cod.length; Box(Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(cul.card).border(if (acum) 2.5.dp else 1.5.dp, if (acum) cul.prim else cul.linie, RoundedCornerShape(14.dp)), Alignment.Center) { T(cod.getOrNull(i)?.toString().orEmpty(), marime = 28, gros = 800) } } }; Box(Modifier.size(1.dp)) { camp() } }
    }) }
/** Contul în care s-a intrat nu e cel al registrului de pe telefon. Nimic nu se urcă și nimic nu se șterge fără un da. */
@Composable private fun AlCuiERegistrul(a: Cont.DeAles, proprietar: String, e: Evidenta?, lucreaza: Boolean, alege: (Boolean) -> Unit, renunta: () -> Unit) { BackHandler { if (!lucreaza) renunta() }; var sigur by remember { mutableStateOf(false) }
    if (sigur) Confirma("Ștergi registrul de pe telefon?", if (a.acelasiEmail) "Contul cel vechi a fost șters, deci registrul de aici nu mai e nicăieri altundeva. Nu se poate recupera." else "Se șterge de pe acest telefon și rămâne în contul lui, $proprietar. Ce nu apucase să se salveze acolo se pierde.", "Șterge și continuă", renunta = { sigur = false }) { alege(false) }
    Usa({ Marca(); Lozinca("O secundă.", m = Modifier.padding(bottom = 16.dp)) }, jos = {
        if (a.acelasiEmail) ButonUsa("Da, pune-l în contul acesta", activ = !lucreaza, lucreaza = lucreaza) { alege(true) }
        ButonUsa(if (a.acelasiEmail) "Nu, începe gol" else "Șterge-l de pe telefon și continuă", if (a.acelasiEmail) 's' else 'p', !lucreaza) { sigur = true }
        if (e != null) { val c = LocalContext.current; val erori = rememberErori(); Buton("Descarcă o copie a registrului", Icons.Outlined.Download, 'g', Modifier.fillMaxWidth(), inalt = 48.dp) { erori.incearca { Export.trimite(c, Export.copie(c, e, Zi.azi())) } } }
        Buton("Intru cu altă adresă", fel = 'g', m = Modifier.fillMaxWidth(), activ = !lucreaza, apasa = renunta)
    }) {
        TitluUsa(if (a.acelasiEmail) "Păstrezi registrul de pe telefon?" else "Registrul e al altui cont")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cul.card2).padding(18.dp, 16.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Litera(a.stare.email, 46.dp); Column(Modifier.weight(1f)) { T(a.stare.email, marime = 17, gros = 700); T(if (a.acelasiEmail) "Cont nou, făcut cu aceeași adresă" else "Contul în care intri", marime = 14, c = cul.stins) } }
        T((if (a.acelasiEmail) "Contul dinainte cu adresa asta a fost șters și făcut din nou. Pe telefon a rămas registrul de atunci" else "Pe telefon e registrul contului $proprietar") + ", cu ${operatiuni(e?.registru?.operatiuni?.size ?: 0)}. " + if (a.acelasiEmail) "Îl pui în contul nou sau începi gol?" else "Nu se amestecă: ca să continui, se șterge de pe telefonul acesta.", c = cul.stins)
    } }

/** Evidența s-a schimbat pe două telefoane fără internet: alege omul, nu aplicația. */
@Composable fun ConflictDialog() {
    val d = LocalDepozit.current
    // Scopul stă deasupra ieșirii: altfel, când dialogul se închide, s-ar opri și sincronizarea pornită de alegere.
    val c = rememberCoroutineScope()
    var lucreaza by remember { mutableStateOf(false) }
    val x = d.cont.conflict ?: return
    fun alege(t: Boolean) { lucreaza = true; c.launch { try { d.cont.alege(d, t) } finally { lucreaza = false } } }
    @Composable fun variant(t: String, e: Evidenta?, i: androidx.compose.ui.graphics.vector.ImageVector) = Rand(t, operatiuni(e?.registru?.operatiuni?.size ?: 0) + (e?.registru?.operatiuni?.maxOfOrNull { it.data }?.let { ", ultima din ${it.text}" } ?: ""), ico = { Patrat(i, s = 40.dp) })
    val pierdute = d.cont.documentePierdute(d).map { "${it.document} (${it.explicatie})" }
    androidx.compose.ui.window.Dialog({}) { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cul.card).verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) { H2("Ai două variante ale evidenței", "Rămâne una singură. Dacă ai adăugat ceva doar în cealaltă, adaugi din nou după aceea.")
        Cart { variant("Pe telefon", d.evidenta, Icons.Outlined.PhoneAndroid); variant("În cont", x, Icons.Outlined.Cloud) }
        if (pierdute.isNotEmpty()) Nota("Dacă iei din cont, se ${if (pierdute.size == 1) "pierde și documentul pus" else "pierd și documentele puse"} doar pe telefon la: ${pierdute.take(3).joinToString()}${if (pierdute.size > 3) " și încă ${pierdute.size - 3}" else ""}.", Icons.Outlined.Warning)
        ButonLat("Păstrează de pe telefon", fel = 'p', activ = !lucreaza) { alege(true) }; ButonLat("Ia din cont", activ = !lucreaza) { alege(false) } } }
}

fun candva(s: Long): String { val t = Instant.ofEpochSecond(s).atZone(ZoneId.systemDefault()); return Abonare.candva(Zi.din(t.toLocalDate()), t.hour, t.minute, Zi.din(java.time.LocalDate.now())) }


@Composable private fun Planuri(anual: Boolean, alege: (Boolean) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
    for ((t, sub, a) in listOf(Triple("Un an", "20,83 lei pe lună", true), Triple("O lună", "Fără obligații", false))) Optiune(t, sub, anual == a, dr = { NumarMare(Abonare.pret(a).removeSuffix(" lei"), " lei", 22, spus = Abonare.pret(a)) }) { alege(a) }
}
/** Ieșirea din cont, din orice ecran. Dacă pe telefon e ceva ce nu a ajuns în cont, se oprește, spune ce se pierde și oferă o copie. */
@Composable internal fun rememberIesire(fa: (suspend () -> Unit) -> Unit): () -> Unit {
    val d = LocalDepozit.current; val c = LocalContext.current; val erori = rememberErori(); var ramase by remember { mutableStateOf<String?>(null) }
    fun iesi(pierde: Boolean) = fa { try { d.iesiDinCont(c, pierde) } catch (x: Depozit.Nesalvate) { ramase = x.message } }
    ramase?.let { m -> Foaie({ ramase = null }) {
        H2("Nu tot e salvat în cont", m)
        d.evidenta?.let { e -> ButonLat("Descarcă o copie", Icons.Outlined.Download) { erori.incearca { Export.trimite(c, Export.copie(c, e, d.azi)) } }; Nota("Copia are registrul și setările, fără documentele atașate. O poți aduce înapoi din Setări.") }
        ButonLat("Rămân în cont", fel = 'p') { ramase = null }; ButonLat("Ieși și pierde schimbările", Icons.AutoMirrored.Outlined.Logout, 'r') { ramase = null; iesi(true) }
    } }
    return { iesi(false) }
}
@Composable private fun Iesire(lucreaza: Boolean, fa: (suspend () -> Unit) -> Unit) { val d = LocalDepozit.current; val iesi = rememberIesire(fa); Buton("Ieși din cont", Icons.AutoMirrored.Outlined.Logout, 'g', Modifier.fillMaxWidth(), !lucreaza, inalt = 48.dp, apasa = iesi); T(d.cont.stare?.email.orEmpty(), Modifier.fillMaxWidth(), 13.5, c = cul.stins, aliniat = TextAlign.Center) }

/** Contul nou alege abonamentul și pune cardul. Azi plătește 0 lei, iar după 24 de ore se ia suma aleasă. */
@Composable fun CardIntai() {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var anual by rememberSaveable { mutableStateOf(true) }
    var lucreaza by remember { mutableStateOf(false) }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    @Composable fun pas(culoare: Color, t: String, s: String, lei: String) = Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(top = 2.dp).size(22.dp).background(Color(0x33FFFFFF), CircleShape), Alignment.Center) { Box(Modifier.size(14.dp).background(culoare, CircleShape)) }
        Column(Modifier.weight(1f)) { T(t, marime = 17, gros = 700, c = Color.White, rand = 1.35); T(s, marime = 14.5, c = Color.White, rand = 1.35) }; if (lei.isNotEmpty()) T(lei, marime = 21, gros = 800, c = Color.White, strans = -.035, rand = 1.15)
    }
    Usa({
        Lozinca("Azi plătești\n0 lei.", 44, Modifier.padding(top = 14.dp))
        Column(Modifier.padding(top = 20.dp, bottom = 16.dp), Arrangement.spacedBy(17.dp)) { pas(Color.White, "Azi", "Folosești tot, 24 de ore", "0 lei"); pas(Portocaliu, mareLa(candva(System.currentTimeMillis() / 1000 + 86_400)), "Se ia abonamentul, dacă nu oprești până atunci", Abonare.pret(anual)); pas(Pal, "În 14 zile de la plată", "Te poți retrage, cu banii înapoi", "") }
    }, jos = { Iesire(lucreaza, ::fa) }) {
        TitluUsa("Ce urmează după?")
        Planuri(anual) { anual = it }
        ButonUsa("Începe gratuit", lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(anual)) } }
        Nota("Cardul se pune pe pagina Stripe. Noi nu îl vedem. Azi nu se ia niciun ban, iar dacă oprești din aplicație înainte, nu plătești nimic.", Icons.Outlined.Lock)
        Buton("Am pus cardul, verifică din nou", Icons.Outlined.Refresh, 'g', Modifier.fillMaxWidth(), !lucreaza, inalt = 48.dp) { fa { d.cont.improspateaza(); if (!d.cont.acces) throw EroareCuMesaj("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } }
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
    Usa({ Icon(Icons.Outlined.Lock, null, Modifier.padding(top = 36.dp).size(50.dp), Cerneala); T("Contul este închis", Modifier.padding(vertical = 16.dp).semantics { heading() }, 40, 850, Cerneala, 1.06, -.045); T(Abonare.motiv(st, s.anual, s.apple) + if (d.cont.nesalvat) " Datele din cont sunt păstrate, dar ultimele schimbări sunt doar pe telefonul acesta." else " Datele tale sunt toate păstrate.", Modifier.padding(bottom = 16.dp), 17, c = Cerneala) }, Portocaliu, jos = {
        d.evidenta?.let { e -> Buton("Descarcă o copie a datelor", Icons.Outlined.Download, 'g', Modifier.fillMaxWidth(), inalt = 48.dp) { erori.incearca { Export.trimite(context, Export.copie(context, e, d.azi)) } }; Buton("Șterge contul", Icons.Outlined.Delete, 'g', Modifier.fillMaxWidth(), inalt = 48.dp, apasa = sterge) }
        Iesire(lucreaza, ::fa)
    }) {
        if (st == StareAbonament.deVerificat || s.apple) { if (st == StareAbonament.picata) Nota(AppStore.PICATA); ButonUsa("Verifică din nou", lucreaza = lucreaza) { verifica() } }
        else {
            fun text(a: Boolean) = "Plătește ${Abonare.pret(a)} ${if (a) "pe an" else "pe lună"}"
            ButonUsa(text(s.anual), lucreaza = lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(s.anual)) } }
            ButonUsa(text(!s.anual), 's', !lucreaza) { fa { Export.pagina(context, d.cont.adresaPlata(!s.anual)) } }
            Buton("Am plătit, verifică din nou", Icons.Outlined.Refresh, 'g', Modifier.fillMaxWidth(), !lucreaza) { verifica() }
        }
    }
}

@Composable fun AbonamentEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val s = d.cont.stare
    val context = LocalContext.current
    val l = rememberLucru(); val lucreaza = l.merge
    var anual by rememberSaveable { mutableStateOf(true) }
    var retrage by remember { mutableStateOf(false) }
    var opreste by remember { mutableStateOf(false) }
    var plati by remember { mutableStateOf<List<JSONObject>?>(null) }; var card by remember { mutableStateOf("") }; var picate by remember { mutableStateOf<String?>(null) }; var iar by remember { mutableIntStateOf(0) }
    val st = d.cont.abonare; val are = st == StareAbonament.activ || st == StareAbonament.proba
    // Plățile și cardul vin de la Stripe, prin server. Fără ele, restul ecranului merge la fel.
    val apple = s?.apple == true
    LaunchedEffect(are, apple, iar) { if (are && !apple && !d.cont.previzualizare) try { picate = null; val r = d.cont.plati(); plati = r.getJSONArray("plati").let { a -> List(a.length()) { a.getJSONObject(it) } }; card = r.optString("card") } catch (_: Cont.RaspunsTarziu) { } catch (e: java.io.IOException) { picate = e.mesaj } }
    if (retrage) Confirma("Te retragi din contract?", "Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.", "Retrage-mă", renunta = { retrage = false }) { l.fa { d.cont.retrage() } }
    if (opreste && s != null) Confirma("Oprești abonamentul?", "Nu se ia niciun ban. Folosești aplicația până ${candva(s.seTaxeaza)}, iar datele rămân în cont.", "Oprește", renunta = { opreste = false }) { l.fa { d.cont.opreste(true) } }
    fun portal() = l.fa { Export.pagina(context, d.cont.adresaPortal()) }
    Ecran("Abonament", { nav.inapoi() }) {
        if (s == null) { item { Gol(Icons.Outlined.CreditCard, "Fără cont", "Aplicația merge doar pe telefonul acesta.") }; return@Ecran }
        if (are) { val proba = st == StareAbonament.proba
            item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cobalt).padding(22.dp)) {
                T(if (apple) AppStore.titlu(proba, s.seOpreste) else if (proba) (if (s.seOpreste) "Abonament oprit" else "Cele 24 de ore gratuite") else "Abonament ${if (s.anual) "anual" else "lunar"}, " + if (s.seOpreste) "oprit" else "activ", gros = 650, c = Color.White)
                T(if (proba) "Gratuit până ${candva(s.seTaxeaza)}" else "până pe\n${ziua(s.platitPana)}", Modifier.padding(top = 8.dp, bottom = 18.dp), 33, 850, Color.White, 1.08, -.04)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { T(if (apple) AppStore.urmeaza(proba, s.seOpreste, s.anual) else if (proba) (if (s.seOpreste) "Nu se ia niciun ban, iar contul se închide atunci." else "După aceea se plătesc ${Abonare.pret(s.anual)} pentru ${if (s.anual) "un an" else "o lună"}.") else if (s.seOpreste) "Nu se mai reînnoiește. Până atunci ai acces la tot." else "Se reînnoiește singur", Modifier.weight(1f), 14.5, c = Color.White); if (!proba && !apple) NumarMare(Abonare.pret(s.anual).substringBefore(','), ",99 lei", 26, Color.White, spus = Abonare.pret(s.anual)) }
            } }
            if (apple) { cart { Rand(AppStore.cum(s.seOpreste), AppStore.UNDE, ico = { Patrat(Icons.Outlined.PhoneIphone) }) }; item { Nota(AppStore.BANI) }; return@Ecran }
            cart { Rand(card.ifEmpty { "Cardul și facturile" }, "Se schimbă pe pagina Stripe", ico = { Patrat(Icons.Outlined.CreditCard) }, sageata = true, activ = !lucreaza) { portal() } }
            if (proba) { if (s.seOpreste) item { ButonLat("Continuă cu abonamentul", Icons.Outlined.Refresh, 'p', lucreaza = lucreaza) { l.fa { d.cont.opreste(false) } } } else item { ButonLat("Oprește, nu vreau să plătesc", Icons.Outlined.PauseCircle, 'r', !lucreaza) { opreste = true } } }
            cart("Plățile tale") { val p = plati; val pic = picate
                if (d.cont.previzualizare || p?.isEmpty() == true) T(if (proba) "Încă nu ai plătit nimic." else "Nicio plată încă.", Modifier.padding(18.dp, 14.dp), c = cul.stins)
                else if (pic != null) Rand("Plățile nu au venit", "$pic Apasă ca să încerci din nou.", ico = { Patrat(Icons.Outlined.Refresh, 2, 40.dp) }) { iar++ }
                else if (p == null) T("Se încarcă plățile…", Modifier.padding(18.dp, 14.dp), c = cul.stins)
                else for (x in p) { val h = if (x.isNull("chitanta")) null else x.optString("chitanta"); Rand(x.optString("data"), x.optString("ce"), x.optString("suma"), ico = { Patrat(if (h != null) Icons.Outlined.PictureAsPdf else Icons.Outlined.Check, if (h != null) 0 else 2, 40.dp) }, eticheta = "Deschide chitanța", apasa = h?.let { { l.erori.incearca { Export.pagina(context, it) } } }) } }
            if (!proba) { item { ButonLat(if (s.seOpreste) "Repornește reînnoirea" else "Oprește reînnoirea", if (s.seOpreste) Icons.Outlined.Refresh else Icons.Outlined.PauseCircle, if (s.seOpreste) 'p' else 'r', !lucreaza) { portal() } }
                item { ButonLat("Retrage-te din contract", fel = 'g', activ = !lucreaza) { retrage = true } }; item { Nota("În primele 14 zile te poți retrage și primești toți banii înapoi. Oprirea se face pe pagina Stripe.") } }
            else item { Nota(if (s.seOpreste) "Poți porni abonamentul oricând până atunci." else "Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont.") }
            return@Ecran }
        // Zile date de noi peste o plată picată la Apple: cât Apple încearcă din nou, aici nu se mai plătește o dată.
        if (apple) { item { Atentie(AppStore.PICATA, "Plata din App Store nu a trecut") }; item { Nota("Ai acces gratuit, ${ramas(s.accesPana)}.") }; return@Ecran }
        item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cobalt).padding(22.dp), Arrangement.spacedBy(12.dp)) {
            T("Perioada gratuită: ${ramas(s.accesPana)}", marime = 25, gros = 850, c = Color.White, rand = 1.12, strans = -.03)
            for (t in listOf("Registrul, taxele și termenele, explicate pas cu pas", "Facturi cu seriile și sigla ta, plus cele din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont în browser și pe telefon"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Outlined.Check, null, Modifier.size(22.dp), Portocaliu); T(t, Modifier.weight(1f), c = Color.White) }
        } }
        item { Planuri(anual) { anual = it } }
        item { ButonLat("Continuă la plată", fel = 'p', lucreaza = lucreaza) { l.fa { Export.pagina(context, d.cont.adresaPlata(anual)) } } }
        item { Nota("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.") }
        item { ButonLat("Am plătit, verifică din nou", Icons.Outlined.Refresh, 'g', !lucreaza) { l.fa { d.cont.improspateaza() } } }
    }
}
fun ziua(s: Long) = Zi.din(Instant.ofEpochSecond(s).atZone(ZoneId.systemDefault()).toLocalDate()).text
fun ramas(pana: Long): String { val m = (pana - System.currentTimeMillis() / 1000).coerceAtLeast(0) / 60; return if (m >= 2 * 1440) "încă ${cate(((m + 720) / 1440).toInt(), "zile")}" else if (m >= 120) "încă ${cate((m / 60).toInt(), "ore")}" else "încă ${cate(m.toInt(), "minute")}" }

/** Primii pași: ce activitate ai, ce formă, cum ești impozitat și ce altceva mai ești. */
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
    val lucru = rememberCoroutineScope(); val context = LocalContext.current
    val erori = rememberErori()
    fun fa(f: suspend () -> Unit) { lucreaza = true; lucru.launch { erori.incearca { f() }; lucreaza = false } }
    fun alegeForma(f: Forma) { forma = f; if (!f.poateNorma) regim = Regim.real }
    val prag = ReguliFiscale.pentru(d.an)?.salarii(6) ?: Bani.lei(24_300)
    // Cine completează de mână pornește direct de la formă; cel găsit la ANAF o are deja aleasă.
    // Datele găsite nu supraviețuiesc refacerii ecranului: fără ele se caută din nou, ca să nu se salveze o evidență fără nume.
    val g = gasita; val p = if (deMana && pas == 0) 1 else if (!deMana && g == null) 0 else pas
    val inapoi: (() -> Unit)? = if (p == 2) ({ pas = 1 }) else if (p == 1 && (d.cont.pornit)) ({ pas = 0; deMana = false }) else null
    BackHandler(inapoi != null && !lucreaza) { inapoi?.invoke() }
    @Composable fun Trepte() = Row(Modifier.padding(0.dp, 14.dp, 0.dp, 24.dp).semantics { contentDescription = "Pasul ${p + 1} din 3" }, Arrangement.spacedBy(6.dp)) { repeat(3) { Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (it <= p) Portocaliu else Color(0x40FFFFFF))) } }
    @Composable fun Josul(t: String, activ: Boolean, f: () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (inapoi != null) ButonUsa("Înapoi", 's', !lucreaza, m = Modifier, f = inapoi); ButonUsa(t, activ = activ, lucreaza = lucreaza, m = Modifier.weight(1f), f = f) }
    val iesi = rememberIesire(::fa)
    @Composable fun Pleaca() { if (d.cont.stare != null) Buton("Ieși din cont", fel = 'g', m = Modifier.fillMaxWidth(), activ = !lucreaza, inalt = 48.dp, marime = 14.5, apasa = iesi) }
    when (p) {
        0 -> Usa({ Trepte(); Lozinca("Scrii CUI-ul,\nrestul vine singur.", 34, Modifier.padding(bottom = 16.dp)) }, jos = {
            if (g?.potrivit == true) ButonUsa("Da, e activitatea mea", activ = !lucreaza) { deMana = false; pas = 1 }
            if (g == null || g.potrivit) Buton("Completez singur", fel = 'g', m = Modifier.fillMaxWidth(), activ = !lucreaza, inalt = 48.dp) { nume = g?.nume ?: nume; deMana = true; pas = 1 }
            Pleaca()
        }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) { CampText("CUI", cui, CIFRE, m = Modifier.weight(1f), inalt = 58.dp, marime = 23, gros = 800) { cui = it.take(14); gasita = null }; Buton("Caută", Icons.Outlined.Search, if (g == null) 'p' else 's', activ = cui.count { it.isDigit() } >= 2, lucreaza = lucreaza, inalt = 58.dp) { fa { pas = 0; gasita = d.cont.cautaFirma(cui).also { it.forma?.let(::alegeForma) } } } }
            if (g == null) T("Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.", marime = 15, c = cul.stins)
            else {
                Cart { Column(Modifier.fillMaxWidth().background(if (g.potrivit) cul.pal else cul.card2).padding(18.dp, 16.dp)) { T(g.nume, Modifier.semantics { heading() }, 21, 800, strans = -.03, rand = 1.2); T(if (g.potrivit) "Găsită la ANAF" else "Nu e pentru acest CUI", marime = 14.5) }; for ((k, v) in g.randuri) if (k != "CUI") Pereche(k, v) }
                g.mesaj?.let { Atentie(it) }
                // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
                if (!g.potrivit && d.cont.abonare == StareAbonament.proba) {
                    if (d.cont.stare?.seOpreste == true) Nota("Abonamentul este oprit. Nu se ia niciun ban.")
                    else if (d.cont.stare?.apple == true) Nota("Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic. ${AppStore.cum(false)}: ${AppStore.UNDE}.")
                    else { T("Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic.", c = cul.stins); ButonLat("Oprește abonamentul", Icons.Outlined.PauseCircle, 'r', !lucreaza) { fa { d.cont.opreste(true) } } }
                }
            }
        }
        1 -> Usa({ Trepte(); Lozinca("Ce formă ai?", 34); T(if (deMana) "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați." else if (g?.forma == null) "ANAF nu spune ce formă ai. Alege tu." else "Am ales după ANAF. Schimbă doar dacă nu e corect.", Modifier.padding(top = 6.dp, bottom = 14.dp), c = Color.White) }, jos = { Josul("Continuă", !deMana || nume.isNotBlank()) { pas = 2 }; if (inapoi == null) Pleaca() }) {
            if (deMana) CampText("Numele activității", nume, KeyboardOptions(KeyboardCapitalization.Words), inalt = 56.dp, marime = 17, sugestie = "de exemplu Ana Marin PFA") { nume = it }
            for (f in Forma.entries) Optiune(f.nume, f.explicatie, forma == f) { alegeForma(f) }
        }
        else -> Usa({ Trepte(); Lozinca("Cum ești impozitat?", 34); T("Scrie în ultima Declarație unică.", Modifier.padding(top = 6.dp, bottom = 14.dp), c = Color.White) }, jos = { Josul("Începe", regim == Regim.real || (Bani.citeste(norma) ?: Bani.zero) > Bani.zero) { erori.incearca {
            var e = Evidenta(nume = nume.trim(), profil = Profil(forma, regim), persoana = SituatiePersonala(pensionar = pensionar, elev = elev, sistemPropriuDePensii = propriu))
            if (!deMana) gasita?.let { e = e.cuFirma(it.copy(forma = forma)) }
            if (salariu) e = e.cuSalarii(prag, d.an)
            if (regim == Regim.norma) e = e.copy(norme = mapOf(d.an to Bani.citeste(norma)!!))
            d.inlocuieste(e)
        } } }) {
            Optiune("Sistem real", "Plătești din cât rămâne după cheltuieli", regim == Regim.real) { regim = Regim.real }
            if (!forma.poateNorma) Nota("Profesiile liberale sunt impozitate doar în sistem real.") else Optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate", regim == Regim.norma) { regim = Regim.norma }
            if (regim == Regim.norma) CampBani("Norma ta pe ${d.an}, în lei", norma) { norma = it }
            T("Mai ești și…", Modifier.padding(top = 6.dp).semantics { heading() }, 17, 750)
            Optiune("Angajat", "Cu salarii de cel puțin ${prag.lei} lei brut în ${d.an}", salariu, true) { salariu = !salariu }
            Optiune("Pensionar", "Nu plătești CAS", pensionar, true) { pensionar = !pensionar }
            Optiune("Elev sau student", "Sub 26 de ani", elev, true) { elev = !elev }
            Optiune("Sistem propriu de pensii", "De exemplu avocat sau notar", propriu, true) { propriu = !propriu }
        }
    }
}
