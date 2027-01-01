package ro.evidentapfa.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    /** Suma de pe factură și moneda ei, când nu e în lei. */
    var valuta by mutableStateOf<Pair<Bani, String>?>(null)
    /** Cursul cu care s-a trecut în lei; lipsește până vine de la BNR. */
    var cursul by mutableStateOf<CursBNR?>(null); var iaCursul by mutableStateOf(false); var cerereCurs = 0
    /** TVA-ul pus de furnizorul din străinătate, în moneda facturii. */
    var tva by mutableStateOf("")
    /** Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu. */
    var sumaAuto = ""; var documentAuto = ""; var explicatieAuto = ""; var tvaAuto = ""; var tvaVechi = ""
    var pornit = false
    /** Factura din SPV din care se face plata. */
    var primita by mutableStateOf<FacturaPrimita?>(null)
    /** Factura neplătită care pare plătită cu încasarea asta, aleasă de om. */
    var factura by mutableStateOf<FacturaDeIncasat?>(null)
    val bani get() = Bani.citeste(suma) ?: Bani.zero
    /** Ce intră în D301 din factură. Cursul BCE e doar aproape de cel BNR, deci nu se trece în declarație. */
    private val dePeFactura get() = valuta?.let { (s, m) -> cursul?.takeIf { it.oficial }?.let { Valuta(s, m, it.curs, it.unitati) } }?.takeIf { it.eBuna }
    /** Suma în lei e cea de pe factură, cu diferența pe care o poate face cursul băncii. Altfel ori factura a fost citită greșit, ori s-a plătit altceva. */
    private fun Valuta.sePotriveste() = (inLei - bani).abs.valoare * 10 <= inLei.valoare
    val difera get() = bani > Bani.zero && dePeFactura?.sePotriveste() == false
    fun valutaDeSalvat(veche: Operatiune?) = dePeFactura?.takeIf { it.sePotriveste() || it == veche?.valuta && bani == veche.suma }
    /** TVA-ul furnizorului în lei. Partea lui din plată e cea de pe factură, oricât a luat banca. */
    fun tvaDeSalvat(veche: Operatiune?): Bani? { if (tva.isBlank()) return null
        if (veche != null && tva == tvaVechi && bani == veche.suma && valuta == veche.valuta?.let { it.suma to it.moneda }) return veche.tvaFactura
        val t = Bani.citeste(tva) ?: throw EroareCuMesaj("TVA-ul de pe factură nu e scris corect."); val (s, _) = valuta ?: return t
        if (t >= s) throw EroareRegistru(EroareRegistru.Fel.tvaInvalid)
        return dePeFactura?.takeIf { !it.sePotriveste() }?.copy(suma = t)?.inLei ?: t.ori(bani.valoare, s.valoare) }
}

/** De unde vine un document: scanat, din fișiere sau din poze. Întoarcerea din ele nu cere deblocarea. */
internal class Culege(val scaneaza: () -> Unit, val fisier: () -> Unit, val poza: () -> Unit)
@Composable internal fun rememberCulege(erori: Erori, primeste: (ByteArray) -> Unit): Culege {
    val c = LocalContext.current; val iesire = LocalIesire.current; val acum by rememberUpdatedState(primeste)
    fun dinUri(u: Uri?) { if (u != null) erori.incearca { acum(Atasament.pregateste(c, c.citesteOcteti(u))) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), ::dinUri)
    val poza = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), ::dinUri)
    var fisierCamera by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> fisierCamera?.let { File(it) }?.let { x -> if (ok) erori.incearca { acum(Atasament.pregateste(c, x.readBytes())) }; x.delete() } }
    val scaner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> var scanat: Uri? = null; dinUri(GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.firstOrNull()?.imageUri?.also { scanat = it }); scanat?.takeIf { it.scheme == "file" }?.path?.let { File(it).delete() } }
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
    return Culege(::scaneaza, { iesire(); pdf.launch(arrayOf("application/pdf", "image/*")) }, { iesire(); poza.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
}
/** Pune un document la o operațiune care există deja. */
internal fun Depozit.ataseaza(c: android.content.Context, o: Operatiune, b: ByteArray) { salveazaDocument(b, o.id); c.spune("Factura e atașată") }

/** Taxele anului dacă s-ar mai scădea o sumă. Doar la sistem real. */
fun taxeleCu(e: Evidenta, an: Int, inPlus: Bani): Bani? { val r = ReguliFiscale.pentru(an) ?: return null; if (e.profil.regim != Regim.real) return null
    return CalculTaxe.sistemReal((e.situatie(an).venitNet - inPlus).procent(e.cota), r, e.pierderi, e.persoana.copy(salarii = e.salarii(an))).total }
/** Cât se scade acum dintr-o plată; null la protocol, care se socotește pe tot anul. */
private fun Formular.dedus() = when (val x = categorie.fel(bani, procent, autoExclusiv)) { is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> bani; Deducere.AutoMixt -> bani.procent(50); is Deducere.ParteActivitate -> bani.procent(y.procent); Deducere.ProtocolLimitat -> null }; else -> Bani.zero }

/** Cât se scade și cu cât scad taxele anului, înainte de a salva. */
@Composable private fun Efect(f: Formular, e: Evidenta, noua: Boolean) { if (f.bani <= Bani.zero) return
    val dedus = f.dedus(); val real = e.profil.regim == Regim.real; val bun = real && dedus != Bani.zero; val c = if (bun) cul.verde else cul.stins
    val castig = if (noua && real && dedus != null && dedus > Bani.zero) e.taxe(f.data.an)?.let { a -> taxeleCu(e, f.data.an, dedus)?.let { a.total - it } } else null
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (bun) cul.verdeF else cul.card2).padding(18.dp, 15.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Icon(if (bun) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(26.dp), c)
        Column(Modifier.weight(1f)) { T(if (!real) "La normă, plățile nu schimbă taxele" else if (dedus == null) "Se scade în limita de protocol" else if (dedus == Bani.zero) "Nu se scade acum" else "Se scad ${dedus.text} lei", gros = 700, c = if (bun) c else cul.text, rand = 1.3); if (real) T(f.categorie.explicatie(f.bani), marime = 14, c = c, rand = 1.35) }
        if (castig != null && castig > Bani.zero) Column(horizontalAlignment = Alignment.End) { T("taxe mai mici", marime = 13, c = c); SumaMare(castig, 21, c) }
    } }

@Composable fun AdaugaEcran(nav: NavHostController, id: Int, fel: String = "") {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val veche = remember(id) { if (id > 0) e.registru.cu(id) else null }
    val c = LocalContext.current
    val erori = rememberErori()
    val lucru = rememberCoroutineScope()
    val f = androidx.lifecycle.viewmodel.compose.viewModel<FormularVM>().f
    var sterge by remember { mutableStateOf(false) }
    var renunta by remember { mutableStateOf(false) }
    var alegeDocument by remember { mutableStateOf(false) }
    var ramas by remember { mutableStateOf<String?>(null) }
    var trimite by remember { mutableStateOf(false) }

    /** Transformă suma din valută la ultimul curs BNR dinaintea zilei, cel cerut și în D301. Nu atinge o sumă scrisă de tine. */
    suspend fun converteste() {
        val v = f.valuta ?: return
        val z = f.data; val n = ++f.cerereCurs
        f.cursul = null; f.iaCursul = true
        // Cererea merge mai departe, dar omul nu o așteaptă la nesfârșit pe un internet prost.
        val curs = try { val x = lucru.async { ClientBNR.curs(v.second, z.plus(-1)) }; withTimeoutOrNull(20_000) { x.await() } } finally { if (n == f.cerereCurs) f.iaCursul = false }
        if (n != f.cerereCurs || f.valuta != v || f.data != z) return
        f.cursul = curs
        if (curs == null) { f.curs = "Factura este de ${v.first.text} ${v.second}. Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă."; return }
        val lei = curs.inLei(v.first)
        if (f.suma.isEmpty() || f.suma == f.sumaAuto) { f.suma = lei.text; f.sumaAuto = lei.text }
        f.curs = "${v.first.text} ${v.second} × ${curs.text}, cursul ${if (curs.oficial) "BNR" else "BCE (aproximativ, BNR nu răspunde)"} din ${curs.data.zi} ${curs.data.lunaScurta}, înseamnă ${lei.text} lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
    }
    fun proceseaza(x: ByteArray) {
        f.poza = x; f.citeste = true
        lucru.launch {
            val citit = try { CititorBon.citeste(c, x) } catch (y: CancellationException) { throw y } catch (y: Exception) { android.util.Log.w("EvidentaPFA", "citirea documentului", y); null }
            val b = citit?.bon ?: BonCitit()
            f.citeste = false; f.citit = b.total != null
            b.furnizor?.let { if (f.explicatie.isEmpty() || f.explicatie == f.explicatieAuto) { f.explicatie = it; f.explicatieAuto = it } }
            b.numar?.let { if (f.document.isEmpty() || f.document == f.documentAuto) { f.document = it; f.documentAuto = it } }
            // La modificare păstrăm data deja verificată.
            b.data?.let { if (veche == null && it <= d.azi) f.data = it }
            b.origine?.let { f.origine = it; if (f.categorie == Categorie.servicii) f.categorie = Categorie.software }
            // La modificare, un document necitit nu șterge ce se știa despre factură.
            val t = b.total; if (t == null && veche != null) return@launch
            val inainte = f.valuta?.second; f.valuta = if (t == null || b.moneda == "RON") null else t to b.moneda; f.cursul = null; f.curs = null; f.cerereCurs++
            if (f.tva.isEmpty() || f.tva == f.tvaAuto || inainte != f.valuta?.second) { f.tva = citit?.tva?.text.orEmpty(); f.tvaAuto = f.tva }
            if (t == null) return@launch
            if (f.valuta == null) { if (f.suma.isEmpty() || f.suma == f.sumaAuto) { f.suma = t.text; f.sumaAuto = t.text } } else converteste()
        }
    }
    val culege = rememberCulege(erori, ::proceseaza)

    LaunchedEffect(Unit) {
        if (f.pornit) { if (f.valuta != null && f.cursul == null) converteste(); return@LaunchedEffect }   // ecranul s-a rotit cât venea cursul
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
                val v = veche.valuta?.takeIf { it.eBuna }
                if (v != null) { f.valuta = v.suma to v.moneda; f.cursul = CursBNR(veche.data.plus(-1), v.curs, v.unitati).also { f.curs = "Pe factură sunt ${v.suma.text} ${v.moneda}, la cursul BNR ${it.text}." } }
                f.tva = veche.tvaFactura?.let { x -> if (v == null) x else x.ori(v.suma.valoare, veche.suma.valoare) }?.text.orEmpty(); f.tvaVechi = f.tva; f.tvaAuto = f.tva
            }
        } else if (d.dinPrimita?.third != id) d.primit?.let { d.primit = null; f.plata = true; proceseaza(it) }
        val dinPrimita = d.dinPrimita?.takeIf { it.third == id }; d.dinPrimita = null
        if (veche == null && dinPrimita == null && f.poza == null) { f.plata = fel in setOf("plata", "foto"); if (fel == "foto") culege.scaneaza() }
        dinPrimita?.let { (x, b) ->
            f.primita = x; f.plata = true; if (veche == null) d.categoriePrimita?.let { (k, p) -> f.categorie = k; f.procent = p }; d.categoriePrimita = null; f.poza = b; f.citit = true; f.document = x.numar; f.documentAuto = x.numar; f.explicatie = x.nume; f.explicatieAuto = x.nume
            if (veche == null) { if (x.moneda == "RON") { f.suma = x.plata.text; f.sumaAuto = f.suma } else { f.valuta = x.plata to x.moneda; converteste() } }
        }
    }

    val schimbat = f.poza != null || if (veche == null) f.suma.isNotEmpty() else f.bani != veche.suma || f.document != veche.document || f.explicatie != veche.explicatie || f.data != veche.data || f.mod != veche.mod || f.origine != veche.origine || f.tva != f.tvaVechi || if (f.plata) f.categorie != (veche.categorie ?: Categorie.altele) || veche.fel.esteIncasare else f.esteVenit != (veche.fel == FelOperatiune.Venit)
    BackHandler(schimbat && !renunta || trimite) { if (!trimite) renunta = true }
    if (renunta) Confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele", renunta = { renunta = false }) { nav.popBackStack() }
    if (sterge && veche != null) Confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge", renunta = { sterge = false }) { if (erori.incearca { d.sterge(veche.id) }) nav.popBackStack() }

    fun salveaza() {
        val p = if (f.categorie.cereProcent) f.procent else 100; val strain = f.origine != Origine.romania
        var nou = veche?.id ?: 0
        if (!erori.incearca {
            d.modifica { x ->
                val (r, i) = when {
                    veche != null && f.plata -> x.modificaPlata(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni, f.valutaDeSalvat(veche), if (strain) f.tvaDeSalvat(veche) else null) to veche.id
                    veche != null -> x.modificaIncasare(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit) to veche.id
                    f.plata -> x.plata(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni, valuta = f.valutaDeSalvat(null), tvaFactura = if (strain) f.tvaDeSalvat(null) else null)
                    else -> x.incasare(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit)
                }
                nou = i; r
            }
        }) return
        d.lunaRegistru = f.data.an * 12 + f.data.luna - 1   // registrul se deschide unde se vede ce s-a salvat
        val x = f.poza
        if (f.plata && x != null) try { d.salveazaDocument(x, nou) } catch (_: Exception) { f.poza = null; f.suma = ""; erori.text = "Plata a fost salvată în registru, dar documentul nu. Păstrează originalul."; return }
        val pr = f.primita
        // Plata e salvată pe telefon; semnul „la cheltuieli” se pune pe server, fără să țină ecranul pe loc.
        if (pr != null && f.plata) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { try { d.cont.api("POST", "/primite/${pr.id}", corp("stare" to "folosita")) } catch (_: java.io.IOException) { } }
        // Încasarea e în registru; acum se trece și pe factura ei. Dacă nu merge, omul află, iar plata așteaptă pe factură.
        val fa = f.factura
        if (!f.plata && fa != null && f.esteVenit && f.bani <= fa.rest && f.document.trim() == fa.document) lucru.launch { trimite = true; val m = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(fa.serie, fa.numar, f.data, f.bani, f.mod, fa.document))) }; if (m == null) nav.popBackStack() else { f.suma = ""; f.document = ""; f.explicatie = ""; ramas = m; trimite = false } }
        else nav.popBackStack()
    }
    ramas?.let { m -> Mesaj(m) { ramas = null; nav.popBackStack() } }
    val dublura = f.document.isNotEmpty() && e.registru.operatiuni.any { it.id != veche?.id && it.document == f.document && it.storneaza == null && !e.registru.esteStornata(it.id) }

    if (alegeDocument) Foaie({ alegeDocument = false }) { H2("Documentul plății"); Cart { @Composable fun r(t: String, s: String, i: androidx.compose.ui.graphics.vector.ImageVector, g: () -> Unit) = Rand(t, s, ico = { Patrat(i, s = 40.dp) }, sageata = true) { alegeDocument = false; g() }
        r("Fotografiază", "Bonul se îndreaptă singur", Icons.Outlined.PhotoCamera, culege.scaneaza); r("Din fișiere", "PDF sau poză", Icons.Outlined.Folder, culege.fisier); r("Din poze", "O poză făcută deja", Icons.Outlined.Image, culege.poza) } }

    val gata = f.bani > Bani.zero && f.document.isNotBlank() && f.explicatie.isNotBlank() && !f.citeste && !f.iaCursul && !trimite
    Ecran(if (veche != null) (if (f.plata) "Modifică plata" else "Modifică încasarea") else if (f.plata) "Plată nouă" else "Încasare nouă", { if (trimite) Unit else if (schimbat) renunta = true else nav.inapoi() },
        jos = { Buton(if (veche != null) "Salvează" else if (f.plata) "Salvează plata" else "Salvează încasarea", Icons.Outlined.Check, 'p', Modifier.weight(1f), gata, trimite, apasa = ::salveaza) }) {
        item { Segmente(f.plata, listOf(false to "Încasare", true to "Plată")) { f.plata = it } }
        if (f.plata) item {
            val are = f.poza != null || veche != null && d.document(veche.id) != null
            if (f.citeste || are) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Foita(52.dp, 66.dp)
                if (f.citeste) { T("Citesc documentul…", Modifier.weight(1f), gros = 700); CircularProgressIndicator(Modifier.padding(end = 10.dp).size(24.dp), cul.prim, 2.5.dp) }
                else { Column(Modifier.weight(1f)) { T(if (f.poza == null) "Are document" else if (f.citit) "Bon citit" else "Document atașat", gros = 700); T(if (f.poza == null) "Dacă alegi altul, îl înlocuiește" else if (f.citit) "Verifică datele de mai jos" else "Nu am putut citi suma, scrie-o tu", marime = 14) }; Buton("Schimbă", null, 'a', inalt = 44.dp, marime = 14.5, margini = 15.dp) { alegeDocument = true } }
            } else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).clickable(role = Role.Button) { alegeDocument = true }.padding(14.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Patrat(Icons.Outlined.PhotoCamera, s = 46.dp, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T("Pune bonul sau factura", gros = 700); T("Poză sau PDF. Se completează singur.", marime = 14) }; Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp)) }
        }
        item { SumaCamp("Suma, lei", f.suma, if (f.plata) cul.text else cul.prim) { f.suma = it } }
        if (!f.plata && veche == null) { val x = f.factura?.takeIf { it.rest == f.bani } ?: d.deIncasat.filter { it.dinRegistru == null && it.inLei && it.rest == f.bani && f.bani > Bani.zero }.let { l -> l.firstOrNull { it.client.simplificat == f.explicatie.trim().simplificat } ?: l.firstOrNull() }
            if (x != null) item { val da = f.factura?.id == x.id
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).toggleable(da, role = Role.Checkbox) { v -> f.factura = if (v) x else null; if (v) { f.document = x.document; f.explicatie = x.client } else { f.document = ""; f.explicatie = "" } }.padding(16.dp, 14.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                    Patrat(Icons.Outlined.Description, s = 46.dp, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T(if (da) "Plata facturii ${x.document}" else "Pare plata facturii ${x.document}", gros = 700, rand = 1.3); T(if (da) "${x.client}. Factura rămâne plătită." else "${x.client}, aceeași sumă. Apasă dacă e ea.", marime = 14) }; Icon(if (da) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(26.dp), cul.prim) } } }
        cart {
            Campuri {
                Doua({ m -> CampData("Data", f.data, d.azi, m) { f.data = it; if (f.valuta != null) lucru.launch { converteste() } } }) { m -> CampText("Număr", f.document, m = m, sugestie = "de pe document") { f.document = it } }
                CampText(if (f.plata) "Furnizor" else "Client", f.explicatie, KeyboardOptions(KeyboardCapitalization.Words)) { f.explicatie = it }
                if (f.plata) { Alegere("Categorie", f.categorie, Categorie.entries.map { it to it.nume }) { f.categorie = it }; Alegere("Furnizor din", f.origine, ORIGINI) { f.origine = it }
                    if (f.origine != Origine.romania) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { CampBani("TVA pe factură, ${f.valuta?.second ?: "lei"}", f.tva) { f.tva = it }; T("Dacă scrie VAT sau Tax pe factură. Altfel lasă gol.", marime = 13.5, c = cul.stins) } }
            }
            if (f.plata && f.categorie.cereProcent) Pas("Pentru activitate: ${f.procent}%", f.procent, 0..100, 5) { f.procent = it }
            if (f.plata && f.categorie == Categorie.auto) Comutator("Doar pentru activitate, cu foi de parcurs", f.autoExclusiv) { f.autoExclusiv = it }
            if (f.plata && f.categorie == Categorie.echipament && f.bani >= Praguri.mijlocFix) Pas("Amortizare: ${cate(f.luni, "luni")}", f.luni, 12..240, 12) { f.luni = it }
            if (!f.plata) Comutator("Este venit din activitate", f.esteVenit, "Oprește pentru bani puși de tine") { f.esteVenit = it }
        }
        item { Segmente(f.mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { f.mod = it } }
        for (x in listOfNotNull(if (f.primita != null && veche == null) "La Data pune ziua în care ai plătit factura." else null, if (f.iaCursul) "Iau cursul BNR…" else f.curs, if (f.plata && f.origine != Origine.romania && f.difera) "Suma în lei nu seamănă cu cea de pe factură. Dacă e bună, în D301 intră suma în lei." else null)) item { Nota(x) }
        if (dublura) item { Atentie("Ai deja în registru o operațiune cu numărul ${f.document}.") }
        if (f.plata) { item { Efect(f, e, veche == null) }
            if (f.origine != Origine.romania) item { Nota("Pentru servicii din străinătate depui D301${if (f.origine == Origine.ue) " și D390, iar codul special de TVA îl ceri înainte de achiziție" else ""} până pe 25 a lunii următoare.") } }
        else if (!f.esteVenit) item { Nota("Intră în registru, dar nu se impozitează.") }
        if (veche != null) { item { ButonLat("Șterge operațiunea", Icons.Outlined.Delete, 'r') { sterge = true } }; item { Nota("După ce închizi luna, corectezi doar prin stornare.") } }
    }
}
/** Un document desenat mic: bon, factură. */
@Composable fun Foita(l: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, cap: Boolean = false) = Column(Modifier.size(l, h).clip(RoundedCornerShape(7.dp)).background(Color.White)) {
    @Composable fun linie(w: Float, g: Int, c: Color) = Box(Modifier.fillMaxWidth(w).height(g.dp).background(c, RoundedCornerShape(2.dp)))
    if (cap) Box(Modifier.fillMaxWidth().height(22.dp).background(Portocaliu))
    Column(Modifier.padding(7.dp).fillMaxSize(), Arrangement.spacedBy(4.dp)) { if (!cap) linie(.7f, 4, Cerneala); linie(1f, 3, PeCerneala); linie(1f, 3, PeCerneala); linie(.75f, 3, PeCerneala); Spacer(Modifier.weight(1f)); linie(1f, if (cap) 9 else 6, if (cap) Pal else Portocaliu) }
}
val ORIGINI = listOf(Origine.romania to "România", Origine.ue to "UE", Origine.afaraUE to "Afara UE")
internal class FormularVM : androidx.lifecycle.ViewModel() { val f = Formular() }
