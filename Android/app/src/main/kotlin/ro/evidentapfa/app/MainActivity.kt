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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
        if (s == null) primeste(intent)
        setContent {
            val inchis = eIntunecat()
            LaunchedEffect(inchis) { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !inchis; isAppearanceLightNavigationBars = !inchis } }
            Tema(inchis) {
                CompositionLocalProvider(LocalDepozit provides depozit, LocalIesire provides { iesirePermisa = SystemClock.elapsedRealtime() + 180_000 }) {
                    val blocare = depozit.evidenta?.blocare == true
                    LaunchedEffect(blocare) { ascundeInLista(blocare) }
                    if (!blocat || aFostDeblocat) Radacina() else Surface(Modifier.fillMaxSize()) {}
                    if (blocat) Dialog({ moveTaskToBack(true) }, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { Blocat(mesaj) { deblocheaza() } }
                    eroareDocument?.let { t -> AlertDialog({ eroareDocument = null }, { TextButton({ eroareDocument = null }) { Text("OK") } }, title = { Text("Documentul nu s-a deschis") }, text = { Text(t) }) }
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
        lifecycleScope.launch { depozit.cont.sincronizeaza(depozit); if (depozit.cont.acces) depozit.verificaOblio() }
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

@Composable fun Blocat(mesaj: String?, deblocheaza: () -> Unit) = Surface(Modifier.fillMaxSize()) {
    Column(Modifier.padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Logo(); Text("Evidența este blocată", style = MaterialTheme.typography.headlineSmall)
        if (mesaj != null) Text(mesaj, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Button(deblocheaza) { Text("Deblochează") }
    }
}
@Composable fun Logo(m: Modifier = Modifier) = Image(painterResource(R.drawable.logo), null, m.size(84.dp).clip(RoundedCornerShape(22.dp)).background(Cobalt))

/** Aplicația, așa cum o vede un client. Totul stă în memorie și dispare la ieșire. */
@Composable fun Previzualizare(vedere: org.json.JSONObject, inchide: () -> Unit) {
    val d = remember(vedere) { Depozit.caClientul(vedere) }
    Dialog(inchide, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false, dismissOnBackPress = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Row(Modifier.fillMaxWidth().background(Color(0xFFFFB020)).statusBarsPadding().padding(16.dp, 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Text("Așa vede ${d.cont.stare?.email}. Datele sunt de exemplu.", Modifier.weight(1f), Color(0xFF241800), style = MaterialTheme.typography.bodyMedium)
                Button(inchide, colors = ButtonDefaults.buttonColors(Color(0xFF241800), Color.White)) { Text("Ieși") }
            }
            Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } }
        }
    }
}

@Composable fun Radacina() {
    val d = LocalDepozit.current
    var incepe by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    when {
        d.eroareCitire != null -> Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding(), Alignment.Center) { Gol(Icons.Outlined.ErrorOutline, "Evidența nu poate fi citită", "Fișierul a rămas neatins pe telefon. Nu dezinstala aplicația. ${d.eroareCitire}") } }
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
}

private class Fila(val ruta: String, val nume: String, val simbol: ImageVector)
private val file = listOf(Fila("acasa", "Acasă", Icons.Outlined.Home), Fila("registru", "Registru", Icons.AutoMirrored.Outlined.List), Fila("taxe", "Taxe", Icons.Outlined.Percent), Fila("termene", "Termene", Icons.Outlined.CalendarMonth))
private val NavHostController.gata get() = currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
/** Deschide sau închide un ecran o singură dată, chiar dacă butonul e apăsat de două ori repede. */
fun NavHostController.du(ruta: String) { if (gata) navigate(ruta) }
fun NavHostController.inapoi() { if (gata) popBackStack() }

@Composable fun Principal(nav: NavHostController = rememberNavController()) {
    val d = LocalDepozit.current
    val ruta = nav.currentBackStackEntryAsState().value?.destination?.route
    val laFile = file.any { it.ruta == ruta } || ruta == null
    // Documentul primit se deschide imediat ce nu mai e altă adăugare în curs.
    LaunchedEffect(d.primit, laFile) { if (d.primit != null && laFile) nav.navigate("adauga/0") }
    LaunchedEffect(d.ecranCerut, laFile) { d.ecranCerut?.let { e -> if (laFile) nav.navigate(e); if (laFile || ruta == e) d.ecranCerut = null } }
    Scaffold(contentWindowInsets = WindowInsets(0), floatingActionButton = {
        if (laFile && ruta != "termene") ExtendedFloatingActionButton({ Text("Adaugă") }, { Icon(Icons.Outlined.Add, "Adaugă") }, { nav.du(if (d.cont.acces) "adauga/0" else "abonament") }, containerColor = Cobalt, contentColor = Color.White)
    }, bottomBar = {
        if (laFile) NavigationBar { for (f in file) NavigationBarItem(ruta == f.ruta, { nav.navigate(f.ruta) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } }, { Icon(f.simbol, null) }, label = { Text(f.nume) }) }
    }) { p ->
        NavHost(nav, "acasa", Modifier.padding(p).consumeWindowInsets(p)) {
            composable("acasa") { Acasa(nav) }
            composable("registru") { RegistruEcran(nav) }
            composable("taxe") { TaxeEcran(nav) }
            composable("termene") { TermeneEcran(nav) }
            composable("adauga/{id}") { AdaugaEcran(nav, it.arguments?.getString("id")?.toIntOrNull() ?: 0) }
            composable("setari") { SetariEcran(nav) }
            composable("sterge") { StergeTotEcran(nav) }
            composable("oblio") { OblioEcran(nav) }
            composable("extras") { ExtrasEcran(nav) }
            composable("facturi") { FacturiEcran(nav) }
            composable("plati") { PlatiEcran(nav) }
            composable("factura/{id}") { FacturaEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("facturanoua") { FacturaNouaEcran(nav) }
            composable("primita/{id}") { PrimitaEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("doc/{id}") { DocumentEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("docnou/{din}") { DocumentNouEcran(nav, it.arguments?.getString("din")?.takeIf { x -> x != "0" }) }
            composable("facturare") { FacturareEcran(nav) }
            composable("produse") { ProduseEcran(nav) }
            composable("produs/{id}") { ProdusEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("clienti") { ClientiEcran(nav) }
            composable("clientf/{id}") { ClientFacturaEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("abonament") { AbonamentEcran(nav) }
            composable("admin") { AdminEcran(nav) }
            composable("client/{id}") { ClientEcran(nav, it.arguments?.getString("id").orEmpty()) }
            composable("termen/{cheie}") { GhidTermen(nav, it.arguments?.getString("cheie").orEmpty()) }
            composable("inventar/{an}") { InventarEcran(nav, it.arguments!!.getString("an")!!.toInt()) }
            composable("declaratie/{an}") { DeclaratieEcran(nav, it.arguments!!.getString("an")!!.toInt()) }
            composable("cumfac") { CumFacEcran(nav) }
            composable("subiect/{id}") { SubiectEcran(nav, it.arguments?.getString("id").orEmpty()) }
        }
    }
}
