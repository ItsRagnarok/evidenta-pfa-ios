package ro.evidentapfa.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ro.evidentapfa.core.*
import java.io.File

/** Starea formularului; supraviețuiește rotirii ecranului și deschiderii camerei. */
internal class Formular {
    var plata by mutableStateOf(false)
    var suma by mutableStateOf("")
    var document by mutableStateOf("")
    var explicatie by mutableStateOf("")
    var data by mutableStateOf(Zi.azi())
    var mod by mutableStateOf(Mod.banca)
    var esteVenit by mutableStateOf(true)
    var categorie by mutableStateOf(Categorie.servicii)
    var procent by mutableIntStateOf(100)
    var autoExclusiv by mutableStateOf(false)
    var luni by mutableIntStateOf(36)
    var origine by mutableStateOf(Origine.romania)
    var poza by mutableStateOf<ByteArray?>(null)
    var citeste by mutableStateOf(false)
    var citit by mutableStateOf(false)
    var curs by mutableStateOf<String?>(null)
    var valuta: Pair<Bani, String>? = null
    /** Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu. */
    var sumaAuto = ""; var documentAuto = ""; var explicatieAuto = ""
    var pornit = false
    /** Factura din SPV din care se face plata. */
    var primita by mutableStateOf<FacturaPrimita?>(null)
    val bani get() = Bani.citeste(suma) ?: Bani.zero
}

@Composable fun AdaugaEcran(nav: NavHostController, id: Int) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val veche = remember(id) { if (id > 0) e.registru.cu(id) else null }
    val c = LocalContext.current
    val iesire = LocalIesire.current
    val erori = rememberErori()
    val lucru = rememberCoroutineScope()
    val f = androidx.lifecycle.viewmodel.compose.viewModel<FormularVM>().f
    var sterge by remember { mutableStateOf(false) }
    var renunta by remember { mutableStateOf(false) }

    /** Transformă suma din valută la cursul BNR din ziua plății. Nu atinge o sumă scrisă de tine. */
    suspend fun converteste() {
        val v = f.valuta ?: return
        val z = f.data
        val curs = ClientBNR.curs(v.second, z)
        if (f.valuta != v || f.data != z) return
        if (curs == null) { f.curs = "Factura este de ${v.first.text} ${v.second}. Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă."; return }
        val lei = curs.inLei(v.first)
        if (f.suma.isEmpty() || f.suma == f.sumaAuto) { f.suma = lei.text; f.sumaAuto = lei.text }
        f.curs = "${v.first.text} ${v.second} × ${curs.text}, cursul ${if (curs.oficial) "BNR" else "BCE (aproximativ, BNR nu răspunde)"} din ${curs.data.zi} ${curs.data.lunaScurta}, înseamnă ${lei.text} lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
    }
    fun proceseaza(x: ByteArray) {
        f.poza = x; f.citeste = true
        lucru.launch {
            val b = try { CititorBon.citeste(c, x) } catch (y: CancellationException) { throw y } catch (y: Exception) { android.util.Log.w("EvidentaPFA", "citirea documentului", y); BonCitit() }
            f.citeste = false; f.citit = b.total != null
            b.furnizor?.let { if (f.explicatie.isEmpty() || f.explicatie == f.explicatieAuto) { f.explicatie = it; f.explicatieAuto = it } }
            b.numar?.let { if (f.document.isEmpty() || f.document == f.documentAuto) { f.document = it; f.documentAuto = it } }
            // La modificare păstrăm data deja verificată.
            b.data?.let { if (veche == null && it <= d.azi) f.data = it }
            b.origine?.let { f.origine = it; if (f.categorie == Categorie.servicii) f.categorie = Categorie.software }
            f.valuta = null; f.curs = null
            val t = b.total ?: return@launch
            if (b.moneda == "RON") { if (f.suma.isEmpty() || f.suma == f.sumaAuto) { f.suma = t.text; f.sumaAuto = t.text } } else { f.valuta = t to b.moneda; converteste() }
        }
    }
    fun dinUri(u: Uri?) { if (u != null) erori.incearca { proceseaza(Atasament.pregateste(c, c.citesteOcteti(u))) } }

    LaunchedEffect(Unit) {
        if (f.pornit) return@LaunchedEffect
        f.pornit = true; f.data = d.azi
        if (veche != null) {
            f.plata = !veche.fel.esteIncasare; f.suma = veche.suma.text; f.data = veche.data; f.mod = veche.mod
            f.document = veche.document; f.documentAuto = veche.document; f.explicatie = veche.explicatie; f.explicatieAuto = veche.explicatie
            f.esteVenit = veche.fel != FelOperatiune.IncasareNeimpozabila; f.origine = veche.origine
            if (f.plata) {
                f.categorie = veche.categorie ?: Categorie.altele
                val x = (veche.fel as? FelOperatiune.Cheltuiala)?.deducere
                if (x is Deducere.ParteActivitate) f.procent = x.procent
                f.autoExclusiv = f.categorie == Categorie.auto && x == Deducere.Integral
                f.luni = e.mijloaceFixe.firstOrNull { it.operatiune == veche.id }?.luni ?: 36
            }
        } else if (d.dinPrimita?.third != id) d.primit?.let { d.primit = null; f.plata = true; proceseaza(it) }
        val dinPrimita = d.dinPrimita?.takeIf { it.third == id }; d.dinPrimita = null
        dinPrimita?.let { (x, b) ->
            f.primita = x; f.plata = true; f.poza = b; f.citit = true; f.document = x.numar; f.documentAuto = x.numar; f.explicatie = x.nume; f.explicatieAuto = x.nume
            if (veche == null) { if (x.moneda == "RON") { f.suma = x.plata.text; f.sumaAuto = f.suma } else { f.valuta = x.plata to x.moneda; converteste() } }
        }
    }

    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::dinUri)
    val poza = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), ::dinUri)
    var fisierCamera by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> fisierCamera?.let { File(it) }?.let { x -> if (ok) erori.incearca { proceseaza(Atasament.pregateste(c, x.readBytes())) }; x.delete() } }
    val scaner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> dinUri(GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.firstOrNull()?.imageUri) }
    fun fotografiaza() {
        val x = File(File(c.cacheDir, "camera").apply { mkdirs() }, "bon.jpg"); fisierCamera = x.path
        erori.incearca { try { camera.launch(FileProvider.getUriForFile(c, "${c.packageName}.fisiere", x)) } catch (_: android.content.ActivityNotFoundException) { throw EroareCuMesaj("Telefonul nu are o aplicație de cameră.") } }
    }
    /** Scanerul Google îndreaptă bonul singur; pe telefoanele fără serviciile Google deschidem camera simplă. */
    fun scaneaza() {
        iesire()
        val a = c.activitate() ?: return fotografiaza()
        GmsDocumentScanning.getClient(GmsDocumentScannerOptions.Builder().setPageLimit(1).setGalleryImportAllowed(false).setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build())
            .getStartScanIntent(a).addOnSuccessListener { scaner.launch(IntentSenderRequest.Builder(it).build()) }.addOnFailureListener { fotografiaza() }
    }

    val schimbat = f.poza != null || if (veche == null) f.suma.isNotEmpty() else f.bani != veche.suma || f.document != veche.document || f.explicatie != veche.explicatie || f.data != veche.data
    BackHandler(schimbat && !renunta) { renunta = true }
    if (renunta) Confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele", renunta = { renunta = false }) { nav.popBackStack() }
    if (sterge && veche != null) Confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge", renunta = { sterge = false }) { if (erori.incearca { d.sterge(veche.id) }) nav.popBackStack() }

    fun salveaza() {
        val p = if (f.categorie.cereProcent) f.procent else 100
        var nou = veche?.id ?: 0
        if (!erori.incearca {
            d.modifica { x ->
                val (r, i) = when {
                    veche != null && f.plata -> x.modificaPlata(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni) to veche.id
                    veche != null -> x.modificaIncasare(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit) to veche.id
                    f.plata -> x.plata(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni)
                    else -> x.incasare(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit)
                }
                nou = i; r
            }
        }) return
        val x = f.poza
        if (f.plata && x != null) try { d.salveazaDocument(x, nou) } catch (_: Exception) { f.poza = null; f.suma = ""; erori.text = "Plata a fost salvată în registru, dar documentul nu. Păstrează originalul."; return }
        val pr = f.primita
        // Plata e salvată pe telefon; semnul „la cheltuieli” se pune pe server, fără să țină ecranul pe loc.
        if (pr != null && f.plata) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { try { d.cont.api("POST", "/primite/${pr.id}", corp("stare" to "folosita")) } catch (_: java.io.IOException) { } }
        nav.popBackStack()
    }
    val dublura = f.document.isNotEmpty() && e.registru.operatiuni.any { it.id != veche?.id && it.document == f.document && it.storneaza == null && !e.registru.esteStornata(it.id) }

    Ecran(if (veche != null) (if (f.plata) "Modifică plata" else "Modifică încasarea") else if (f.plata) "Plată nouă" else "Încasare nouă", { if (schimbat) renunta = true else nav.inapoi() }, true,
        { Pastila("Salvează", f.bani > Bani.zero && f.document.isNotBlank() && f.explicatie.isNotBlank() && !f.citeste, ::salveaza) }) {
        item { Segmente(f.plata, listOf(false to "Încasare", true to "Plată")) { f.plata = it } }
        if (f.plata) grup {
            RandText("Scanează bonul", Icons.Outlined.DocumentScanner) { scaneaza() }
            RandText("Alege un document (PDF)", Icons.Outlined.PictureAsPdf) { iesire(); pdf.launch(arrayOf("application/pdf", "image/*")) }
            RandText("Alege o poză", Icons.Outlined.Image) { iesire(); poza.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            if (f.citeste) Row(Modifier.padding(16.dp, 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp); Text("Citesc documentul…") }
            else if (f.poza != null) RandText(if (f.citit) "Document atașat. Verifică datele de mai jos." else "Document atașat. Nu am putut citi suma, scrie-o tu.", Icons.Outlined.AttachFile)
            else if (veche != null && d.document(veche.id) != null) RandText("Are document atașat. Dacă alegi altul, îl înlocuiește.", Icons.Outlined.AttachFile)
        }
        grup(subsol = listOfNotNull(if (f.primita != null && veche == null) "La Data pune ziua în care ai plătit factura." else null, f.curs, if (dublura) "Ai deja în registru o operațiune cu numărul ${f.document}." else null).joinToString("\n\n")) {
            CampBani("Suma, lei", f.suma) { f.suma = it }
            CampData("Data", f.data, d.azi) { f.data = it; if (f.valuta != null) lucru.launch { converteste() } }
            CampText("Factură sau bon, număr", f.document) { f.document = it }
            CampText(if (f.plata) "Furnizor" else "Client", f.explicatie) { f.explicatie = it }
            Box(Modifier.padding(16.dp, 8.dp)) { Segmente(f.mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { f.mod = it } }
        }
        if (f.plata) {
            grup(subsol = f.categorie.explicatie(f.bani)) {
                Alegere("Categorie", f.categorie, Categorie.entries.map { it to it.nume }) { f.categorie = it }
                if (f.categorie.cereProcent) Pas("Pentru activitate: ${f.procent}%", f.procent, 0..100, 5) { f.procent = it }
                if (f.categorie == Categorie.auto) Comutator("Doar pentru activitate, cu foi de parcurs", f.autoExclusiv) { f.autoExclusiv = it }
                if (f.categorie == Categorie.echipament && f.bani >= Praguri.mijlocFix) Pas("Amortizare: ${f.luni} luni", f.luni, 12..240, 12) { f.luni = it }
                val dedus = when (val x = f.categorie.fel(f.bani, f.procent, f.autoExclusiv)) {
                    FelOperatiune.PlataNedeductibila -> Bani.zero
                    is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> f.bani; Deducere.AutoMixt -> f.bani.procent(50); is Deducere.ParteActivitate -> f.bani.procent(y.procent); Deducere.ProtocolLimitat -> null }
                    else -> null
                }
                if (f.bani > Bani.zero && dedus != null) RandSuma("Se scad acum", "${dedus.text} lei", tare = true)
            }
            grup(subsol = if (f.origine == Origine.romania) null else "Pentru servicii din străinătate depui D301${if (f.origine == Origine.ue) " și D390, iar codul special de TVA îl ceri înainte de achiziție" else ""} până pe 25 a lunii următoare.") {
                Alegere("Furnizor din", f.origine, ORIGINI) { f.origine = it }
            }
        } else grup(subsol = "Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.") { Comutator("Este venit din activitate", f.esteVenit) { f.esteVenit = it } }
        if (veche != null) grup(subsol = "După ce închizi luna, corectezi doar prin stornare.") { RandText("Șterge operațiunea", Icons.Outlined.Delete, rosu = true) { sterge = true } }
    }
}
val ORIGINI = listOf(Origine.romania to "România", Origine.ue to "UE", Origine.afaraUE to "Afara UE")
internal class FormularVM : androidx.lifecycle.ViewModel() { val f = Formular() }
