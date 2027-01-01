package ro.evidentapfa.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ro.evidentapfa.core.Operatiune
import ro.evidentapfa.core.StareAbonament

class Aplicatie : Application() { val depozit by lazy { Depozit.dePeTelefon(this) } }
val LocalDepozit = staticCompositionLocalOf<Depozit> { error("fără depozit") }
/** De chemat înainte de a deschide camera sau alegerea unui fișier, ca întoarcerea să nu ceară deblocarea. */
val LocalIesire = staticCompositionLocalOf<() -> Unit> { {} }


class MainActivity : FragmentActivity() {
    private val depozit get() = (application as Aplicatie).depozit
    private var blocat by mutableStateOf(false)
    /** Până la prima deblocare datele nici nu se desenează. */
    private var aFostDeblocat by mutableStateOf(false)
    private var mesaj by mutableStateOf<String?>(null)
    private var eroareDocument by mutableStateOf<String?>(null)
    private var cere = false
    private var iesirePermisa = 0L

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge(); Aspect.citeste(this)
        blocat = depozit.evidenta?.blocare == true
        // Aplicația poate rămâne deschisă, la vedere, peste miezul nopții.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(30_000); depozit.actualizeazaZiua() } } }
        if (s == null) { Export.curata(this); primeste(intent) }   // după o repornire la mijlocul unei poze, fișierul ei încă trebuie
        setContent {
            val inchis = eIntunecat()
            LaunchedEffect(inchis) { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !inchis; isAppearanceLightNavigationBars = !inchis } }
            Tema(inchis) {
                CompositionLocalProvider(LocalDepozit provides depozit, LocalIesire provides { iesirePermisa = SystemClock.elapsedRealtime() + 180_000 }) {
                    val blocare = depozit.evidenta?.blocare == true
                    LaunchedEffect(blocare) { ascundeInLista(blocare) }
                    if (!blocat || aFostDeblocat) Radacina() else Box(Modifier.fillMaxSize().background(Cobalt))
                    if (blocat) Dialog({ moveTaskToBack(true) }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { Blocat(mesaj) { deblocheaza() } }
                    eroareDocument?.let { Mesaj(it, "Documentul nu s-a deschis", "OK") { eroareDocument = null } }
                }
            }
        }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); primeste(i) }

    /** Ascunde sumele în lista de aplicații recente. Fără blocare, capturile de ecran rămân permise. */
    private fun ascundeInLista(da: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!da)
        else if (da) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    override fun onStop() {
        super.onStop()
        if (depozit.evidenta?.blocare == true && !isChangingConfigurations && SystemClock.elapsedRealtime() > iesirePermisa) {
            blocat = true; mesaj = null
            findViewById<View>(android.R.id.content).visibility = View.INVISIBLE   // nimic vizibil în prima clipă de la întoarcere
        }
    }
    override fun onResume() {
        super.onResume()
        iesirePermisa = 0
        depozit.actualizeazaZiua()
        if (blocat && depozit.evidenta?.blocare != true) deblocat()
        if (blocat) deblocheaza() else verifica()
    }
    private fun verifica() {
        lifecycleScope.launch { depozit.cont.sincronizeaza(depozit); depozit.curataCopiile(); if (depozit.cont.acces) depozit.verificaOblio() }
        lifecycleScope.launch { Actualizare.verifica() }
    }
    private fun deblocat() { blocat = false; aFostDeblocat = true; mesaj = null; findViewById<View>(android.R.id.content).visibility = View.VISIBLE }
    private fun deblocheaza() {
        if (cere) return
        cere = true
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { cere = false; deblocat(); verifica() }
            override fun onAuthenticationError(cod: Int, text: CharSequence) {
                cere = false
                mesaj = if (cod == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL || cod == BiometricPrompt.ERROR_NO_BIOMETRICS) "Setează un cod de blocare pe telefon ca să poți debloca." else "Nu s-a deblocat. Încearcă din nou."
            }
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("ȚinCont").setSubtitle("Deblochezi evidența").setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
    }
    private fun primeste(i: Intent?) {
        i ?: return
        if (i.data?.scheme == "tincont") return   // întoarcerea de la plată: onResume citește starea contului
        if (i.action == Intent.ACTION_VIEW && i.data?.scheme == "https") { if (i.data?.path == "/deschide/abonament" && depozit.cont.acces) depozit.ecranCerut = "abonament"; return }
        val u: Uri = when (i.action) { Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java); Intent.ACTION_VIEW -> i.data; else -> null } ?: return
        // Doar fișiere oferite de altă aplicație; o cale directă ar putea arăta spre datele noastre.
        if (u.scheme != "content" || u.authority?.startsWith(packageName) == true) { eroareDocument = "Documentul nu poate fi deschis."; return }
        try { depozit.primit = Atasament.pregateste(this, citesteOcteti(u)) } catch (e: Exception) { eroareDocument = e.mesaj }
    }
}

@Composable fun Blocat(mesaj: String?, deblocheaza: () -> Unit) = Column(Modifier.fillMaxSize().background(Cobalt).safeDrawingPadding().padding(24.dp)) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Logo(92.dp); T("Datele tale sunt încuiate", Modifier.semantics { heading() }, 34, 850, Color.White, 1.08, -.04, TextAlign.Center)
        T(mesaj ?: "Se deschid cu fața, amprenta sau codul telefonului.", marime = 17, c = Color.White, aliniat = TextAlign.Center)
    }
    Buton("Deblochează", Icons.Outlined.Lock, 'a', Modifier.fillMaxWidth(), inalt = 56.dp, marime = 17, apasa = deblocheaza)
}
@Composable fun Logo(s: Dp = 84.dp, m: Modifier = Modifier) = Image(painterResource(R.drawable.logo), null, m.size(s).clip(RoundedCornerShape(s * .25f)).background(Cerneala))

/** Aplicația, așa cum o vede un client. Totul stă în memorie și dispare la ieșire. */
@Composable fun Previzualizare(vedere: org.json.JSONObject, inchide: () -> Unit) {
    val d = remember(vedere) { Depozit.caClientul(vedere) }
    Dialog(inchide, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false, dismissOnBackPress = false)) {
        Column(Modifier.fillMaxSize().background(cul.fond)) {
            Row(Modifier.fillMaxWidth().background(Portocaliu).statusBarsPadding().padding(16.dp, 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                T("Așa vede ${d.cont.stare?.email}. Datele sunt de exemplu.", Modifier.weight(1f), 14, 600, Cerneala)
                Buton("Ieși", null, 'a', inalt = 44.dp, marime = 15, apasa = inchide)
            }
            Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } }
        }
    }
}

@Composable fun Radacina() {
    val d = LocalDepozit.current
    var incepe by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    when {
        d.eroareCitire != null -> Box(Modifier.fillMaxSize().background(cul.fond)) { Box(Modifier.safeDrawingPadding(), Alignment.Center) { Gol(Icons.Outlined.ErrorOutline, "Evidența nu poate fi citită", "Fișierul a rămas neatins pe telefon. Nu dezinstala aplicația. ${d.eroareCitire}") } }
        !d.cont.conectat -> Intrare()
        // Întâi cardul, apoi 24 de ore gratuite. Dacă plata nu trece, contul stă închis până se plătește.
        d.cont.abonare == StareAbonament.nou -> CardIntai()
        !d.cont.acces -> ContInchis()
        d.evidenta == null && d.cont.stare?.admin == true && !incepe -> AdminRadacina { incepe = true }
        d.evidenta == null -> Pornire()
        else -> Principal()
    }
    // Pleacă în cont la scurt timp după ultima schimbare.
    LaunchedEffect(d.cont.schimbari) { if (d.cont.schimbari > 0) { delay(1_500); d.cont.sincronizeaza(d) } }
    ConflictDialog()
    d.copiiSterse?.let { Mesaj(it, "Registrul e curat") { d.copiiSterse = null } }
}

private class Fila(val ruta: String, val nume: String, val simbol: ImageVector)
private val file = listOf(Fila("acasa", "Acasă", Icons.Outlined.Home), Fila("registru", "Registru", Icons.AutoMirrored.Outlined.List), Fila("facturi", "Facturi", Icons.Outlined.Description), Fila("taxe", "Taxe", Icons.Outlined.Percent))
private val NavHostController.gata get() = currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
/** Deschide sau închide un ecran o singură dată, chiar dacă butonul e apăsat de două ori repede. */
fun NavHostController.du(ruta: String) { if (gata) navigate(ruta) }
fun NavHostController.inapoi() { if (gata) popBackStack() }
/** Trece la unul din ecranele din bara de jos. Fiecare își ține minte locul. */
fun NavHostController.fila(ruta: String) = navigate(ruta) { popUpTo(graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
/** Sare dintr-o legătură la un ecran din bara de jos. Ecranul de unde pleacă se închide, iar cel cerut se deschide curat, nu unde rămăsese. */
fun NavHostController.sari(ruta: String) { popBackStack(graph.findStartDestination().id, false); clearBackStack(ruta); fila(ruta) }
/** Detaliile unei operațiuni, în Registru, la luna ei. */
fun NavHostController.laOperatiune(d: Depozit, o: Operatiune) { d.arata(o); sari("registru") }
fun NavHostController.laFacturi(d: Depozit, fila: String, filtru: String = "") { d.filaFacturi = fila; d.filtruFacturi = filtru; sari("facturi") }

@Composable private fun BaraDeJos(ruta: String?, plus: () -> Unit, alege: (String) -> Unit) = Column(Modifier.fillMaxWidth().background(cul.card)) {
    HorizontalDivider(color = cul.linie)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).selectableGroup()) {
        @Composable fun RowScope.fila(f: Fila) { val a = f.ruta == ruta || f.ruta == "facturi" && ruta == "facturare"; val c = if (a) cul.prim else cul.stins
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).selectable(a, role = Role.Tab) { alege(f.ruta) }.padding(top = 9.dp, bottom = 7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) { Icon(f.simbol, null, Modifier.size(25.dp), c); T(f.nume, marime = 12, gros = if (a) 750 else 600, c = c, randuri = 1) } }
        fila(file[0]); fila(file[1])
        // Butonul iese puțin peste bară, ca în desen.
        Box(Modifier.weight(1f), Alignment.TopCenter) { val card = cul.card; val umbra = Cobalt.copy(alpha = .4f)
            Box(Modifier.offset(y = (-18).dp).size(58.dp).drawBehind { drawRoundRect(card, androidx.compose.ui.geometry.Offset(-5.dp.toPx(), -5.dp.toPx()), androidx.compose.ui.geometry.Size(size.width + 10.dp.toPx(), size.height + 10.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(24.dp.toPx())) }.shadow(10.dp, RoundedCornerShape(19.dp), ambientColor = umbra, spotColor = umbra).clip(RoundedCornerShape(19.dp)).background(Cobalt).clickable(role = Role.Button, onClick = plus).semantics { contentDescription = "Adaugă" }, Alignment.Center) { Icon(Icons.Outlined.Add, null, Modifier.size(30.dp), Color.White) } }
        fila(file[2]); fila(file[3])
    }
}
/** Ce poți adăuga, din orice ecran. */
@Composable private fun Plus(inchide: () -> Unit, du: (String) -> Unit) = Foaie(inchide) {
    H2("Ce adaugi?")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Portocaliu).clickable(role = Role.Button) { du("adauga/0?fel=foto") }.padding(20.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Patrat(Icons.Outlined.PhotoCamera, s = 56.dp, fond = Color.White, c = Cerneala); Column { T("Fotografiază un bon", marime = 20, gros = 800, c = Cerneala, strans = -.025, rand = 1.25); T("Se completează singur", c = Cerneala) } }
    @Composable fun RowScope.bucata(i: ImageVector, t: String, r: String) = Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(cul.card2).clickable(role = Role.Button) { du(r) }.padding(16.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp)) { Patrat(i, s = 46.dp, fond = cul.card, c = cul.prim); T(t, gros = 750) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { bucata(Icons.AutoMirrored.Outlined.NoteAdd, "Factură nouă", "docnou/0"); bucata(Icons.Outlined.Download, "Încasare", "adauga/0?fel=incasare") }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { bucata(Icons.Outlined.Payments, "Plată", "adauga/0?fel=plata"); bucata(Icons.Outlined.AccountBalance, "Extras bancar", "extras") }
    }
}

@Composable fun Principal(nav: NavHostController = rememberNavController()) {
    val d = LocalDepozit.current
    val ruta = nav.currentBackStackEntryAsState().value?.destination?.route
    val laFile = file.any { it.ruta == ruta } || ruta == null; val cuBara = laFile || ruta == "facturare"
    var plus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Documentul primit se deschide imediat ce nu mai e altă adăugare în curs.
    LaunchedEffect(d.primit, laFile) { if (d.primit != null && laFile) { plus = false; nav.navigate("adauga/0?fel=plata") } }
    LaunchedEffect(d.ecranCerut, laFile) { d.ecranCerut?.let { e -> if (laFile) nav.navigate(e); if (laFile || ruta == e) d.ecranCerut = null } }
    // Documentele noi se citesc pe rând, pe ascuns, după ce s-a liniștit sincronizarea. Fiecare o singură dată.
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(d.versiuneDocumente) { delay(2_000); d.citiri.citeste(context, d) }
    if (plus) Plus({ plus = false }) { r -> plus = false; nav.navigate(if (d.cont.acces) r else "abonament") }
    Scaffold(containerColor = cul.fond, contentColor = cul.text, contentWindowInsets = WindowInsets(0), bottomBar = { if (cuBara) BaraDeJos(ruta, { plus = true }) { r -> if (r == "registru" && ruta == r) d.lunaDeAcum() else if (ruta != "facturare") nav.fila(r) else if (r != "facturi" || !nav.popBackStack("facturi", false)) nav.sari(r) } }) { p ->
        NavHost(nav, "acasa", Modifier.padding(p).consumeWindowInsets(p)) {
            fun id(e: androidx.navigation.NavBackStackEntry, k: String = "id") = e.arguments?.getString(k).orEmpty()
            composable("acasa") { Acasa(nav) }
            composable("registru") { RegistruEcran(nav) }
            composable("facturi") { FacturiEcran(nav) }
            composable("taxe") { TaxeEcran(nav) }
            composable("cautare") { CautareEcran(nav) }
            composable("verificare") { VerificareEcran(nav) }
            composable("termene") { TermeneEcran(nav) }
            composable("adauga/{id}?fel={fel}") { AdaugaEcran(nav, id(it).toIntOrNull() ?: 0, id(it, "fel")) }
            composable("setari") { SetariEcran(nav) }
            composable("activitate") { ActivitateEcran(nav) }
            composable("situatie") { SituatieEcran(nav) }
            composable("dispozitive") { DispozitiveEcran(nav) }
            composable("sterge") { StergeTotEcran(nav) }
            composable("oblio") { OblioEcran(nav) }
            composable("extras") { ExtrasEcran(nav) }
            composable("factura/{id}") { FacturaEcran(nav, id(it)) }
            composable("facturanoua") { FacturaNouaEcran(nav) }
            composable("primita/{id}") { PrimitaEcran(nav, id(it)) }
            composable("doc/{id}") { DocumentEcran(nav, id(it)) }
            composable("docnou/{din}") { DocumentNouEcran(nav, id(it, "din").takeIf { x -> x != "0" }) }
            composable("facturare") { FacturareEcran(nav) }
            composable("datefactura") { DateFacturaEcran(nav) }
            composable("model") { ModelEcran(nav) }
            composable("spv") { SpvEcran(nav) }
            composable("produse") { ProduseEcran(nav) }
            composable("produs/{id}") { ProdusEcran(nav, id(it)) }
            composable("clienti") { ClientiEcran(nav) }
            composable("clientf/{id}") { ClientFacturaEcran(nav, id(it)) }
            composable("abonament") { AbonamentEcran(nav) }
            composable("admin") { AdminEcran(nav) }
            composable("client/{id}") { ClientEcran(nav, id(it)) }
            composable("termen/{cheie}") { GhidTermen(nav, id(it, "cheie")) }
            composable("inventar/{an}") { InventarEcran(nav, id(it, "an").toInt()) }
            composable("declaratie/{an}") { DeclaratieEcran(nav, id(it, "an").toInt()) }
            composable("cumfac") { CumFacEcran(nav) }
            composable("subiect/{id}") { SubiectEcran(nav, id(it)) }
        }
    }
}
