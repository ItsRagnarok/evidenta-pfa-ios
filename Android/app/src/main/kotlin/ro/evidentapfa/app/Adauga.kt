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

/** Cu ce a pornit formularul: la asta se întoarce ce a completat aplicația singură dintr-un document înlocuit, și față de asta se vede ce ai schimbat. */
internal data class Inceput(val suma: String = "", val document: String = "", val explicatie: String = "", val data: Zi = Zi.azi(), val dataFacturii: Zi? = null, val origine: Origine = Origine.romania, val categorie: Categorie = Categorie.servicii, val procent: Int = 100, val autoExclusiv: Boolean = false, val luni: Int = 36, val mod: Mod = Mod.banca, val esteVenit: Boolean = true)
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
    /** Pe document, cumpărătorul e trecut cu CNP. */
    var peCNP by mutableStateOf(false)
    /** Ce a ieșit din trecerea în lei; lipsește cât cursul nu a fost cerut până la capăt. */
    var curs by mutableStateOf<String?>(null)
    /** Suma de pe factură și moneda ei, când nu e în lei. */
    var valuta by mutableStateOf<Pair<Bani, String>?>(null)
    /** Cursul dinaintea facturii, pentru D301; null până vine de la BNR. Suma din registru are cursul din ziua plății. */
    var cursTVA by mutableStateOf<CursBNR?>(null); var iaCursul by mutableStateOf(false); var cerereCurs = 0
    /** Ziua de pe factura din străinătate, scrisă de om sau citită; null cât o dă regula din motor. */
    var dataFacturii by mutableStateOf<Zi?>(null)
    /** TVA-ul pus de furnizorul din străinătate, în moneda facturii. */
    var tva by mutableStateOf("")
    /** Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu. */
    var sumaAuto = ""; var documentAuto = ""; var explicatieAuto = ""; var tvaAuto = ""; var tvaVechi = ""; var facturiiAuto: Zi? = null; var dataAuto: Zi? = null; var origineAuto: Origine? = null; var categorieAuto: Categorie? = null
    /** Omul a ales el ziua, deci nu se mai mută odată cu ziua de azi. */ var dataAleasa = false
    /** Omul a ales el categoria, deci o înlocuiește pe cea pusă la extras. */ var categorieAleasa = false
    var inceput = Inceput(); fun tineInceputul() { inceput = Inceput(suma, document, explicatie, data, dataFacturii, origine, categorie, procent, autoExclusiv, luni, mod, esteVenit) }
    var pornit = false
    /** Plata care se corectează; null la una nouă. */
    var veche: Operatiune? = null
    /** Factura din SPV din care se face plata. */
    var primita by mutableStateOf<FacturaPrimita?>(null)
    /** Factura neplătită care pare plătită cu încasarea asta, aleasă de om. */
    var factura by mutableStateOf<FacturaDeIncasat?>(null)
    val bani get() = Bani.citeste(suma) ?: Bani.zero
    val strain get() = plata && origine != Origine.romania
    /** Produsele din străinătate nu intră în D301, deci la ele nu se cere nimic de pe factură. */
    val cuFactura get() = strain && !categorie.eProdus
    /** Factura care se marchează la salvare. În registru intră cu numărul ei, ca aceiași bani să nu se mai ceară o dată. */
    val deMarcat get() = factura?.takeIf { !plata && esteVenit && veche == null && it.rest == bani }
    /** Ce a schimbat omul la o operațiune nouă. Dacă e încasare sau plată se alege cu o apăsare, deci nu e ceva de pierdut. */
    val nouaAtinsa get() = suma.isNotEmpty() || document.isNotBlank() || explicatie.isNotBlank() || dataAleasa || mod != inceput.mod || if (plata) origine != inceput.origine || categorie != inceput.categorie || procent != inceput.procent || autoExclusiv != inceput.autoExclusiv || luni != inceput.luni || tva.isNotEmpty() || dataFacturii != inceput.dataFacturii else esteVenit != inceput.esteVenit
    val numeleDatei get() = if (plata) "Data plății" else "Data"
    /** Data propusă e cea a facturii, nu a plății: omul trebuie să o verifice. */
    var dataDeVerificat by mutableStateOf<Zi?>(null)
    val ziuaFacturii get() = dataFacturii ?: FacturaStraina.dataFacturii(veche, data)
    val ziuaCursului get() = FacturaStraina.ziuaCursului(ziuaFacturii, data)
    /** Ce se ține minte din factura unui furnizor din străinătate; null la cei din România. */
    fun straina(suma: Bani = bani) = if (!strain) null else FacturaStraina.din(suma, valuta?.first, valuta?.second ?: "RON", cursTVA, if (cuFactura) Bani.citeste(tva) else null, ziuaCursului, veche)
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
internal fun Depozit.ataseaza(c: android.content.Context, o: Operatiune, b: ByteArray) { salveazaDocument(b, o.id); c.spune(if (o.cereFactura) "Factura e atașată" else "Documentul e atașat") }

/** Taxele anului dacă s-ar mai scădea o sumă. Doar la sistem real. */
fun taxeleCu(e: Evidenta, an: Int, inPlus: Bani): Bani? { val r = ReguliFiscale.pentru(an) ?: return null; if (e.regim(an) != Regim.real) return null
    return CalculTaxe.sistemReal((e.situatie(an).venitNet - inPlus).procent(e.cota), r, e.pierderi, e.persoana.copy(salarii = e.salarii(an))).total }
/** Cât se scade acum dintr-o plată; null la protocol, care se socotește pe tot anul. */
private fun Formular.dedus() = when (val x = categorie.fel(bani, procent, autoExclusiv)) { is FelOperatiune.Cheltuiala -> when (val y = x.deducere) { Deducere.Integral -> bani; Deducere.AutoMixt -> bani.procent(50); is Deducere.ParteActivitate -> bani.procent(y.procent); Deducere.ProtocolLimitat -> null }; else -> Bani.zero }

/** Cât se scade și cu cât scad taxele anului, înainte de a salva. */
@Composable private fun Efect(f: Formular, e: Evidenta, noua: Boolean) { if (f.bani <= Bani.zero) return
    val dedus = f.dedus(); val real = e.regim(f.data.an) == Regim.real; val bun = real && dedus != Bani.zero; val c = if (bun) cul.verde else cul.stins
    val castig = if (noua && real && dedus != null && dedus > Bani.zero) e.taxe(f.data.an)?.let { a -> taxeleCu(e, f.data.an, dedus)?.let { a.total - it } } else null
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (bun) cul.verdeF else cul.card2).padding(18.dp, 15.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Icon(if (bun) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(26.dp), c)
        Column(Modifier.weight(1f)) { T(if (!real) "La normă, cheltuielile nu scad taxele" else if (dedus == null) "Se scade în limita de protocol" else if (dedus == Bani.zero) "Nu se scade acum" else "Se scad ${dedus.text} lei", gros = 700, c = if (bun) c else cul.text, rand = 1.3); T(if (real) f.categorie.explicatie(f.bani) else "Taxele se plătesc din normă. Plata rămâne în registru, cu documentul ei.", marime = 14, c = c, rand = 1.35) }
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
    /** Ce nu a mers după ce operațiunea s-a salvat deja și unde mergem după ce omul citește. */
    var ramas by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var trimite by remember { mutableStateOf(false) }

    /** Trece suma din valută în lei la cursul BNR din ziua plății și ia, pentru D301, cursul dinaintea facturii. Nu atinge o sumă scrisă de tine. */
    suspend fun converteste() {
        val v = f.valuta ?: return
        val z = f.data; val zt = f.ziuaCursului; val strain = f.strain; val n = ++f.cerereCurs
        f.curs = null; f.cursTVA = null; f.iaCursul = true
        // Cererile merg mai departe, dar omul nu le așteaptă la nesfârșit pe un internet prost.
        val a = lucru.async { ClientBNR.curs(v.second, z) }; val b = if (strain) lucru.async { ClientBNR.curs(v.second, zt) } else null
        try { withTimeoutOrNull(20_000) { a.join(); b?.join() } } finally { if (n == f.cerereCurs) f.iaCursul = false }
        if (n != f.cerereCurs || f.valuta != v || f.data != z || f.ziuaCursului != zt) return
        val curs = if (a.isCompleted) a.await() else null
        f.cursTVA = if (b?.isCompleted == true) b.await() else null; f.curs = if (curs == null && veche != null) TexteTVA.peFactura(v.first, v.second) else TexteTVA.conversie(v.first, v.second, curs)
        val lei = curs?.inLei(v.first)?.text ?: return
        if (f.suma.isEmpty() || f.suma == f.sumaAuto) { f.suma = lei; f.sumaAuto = lei }
    }
    fun reiaCursul() { if (f.valuta != null) lucru.launch { converteste() } }
    fun proceseaza(x: ByteArray) {
        f.poza = x; f.citeste = true; f.peCNP = false
        lucru.launch {
            val citit = try { CititorBon.citeste(c, x) } catch (y: CancellationException) { throw y } catch (y: Exception) { android.util.Log.w("EvidentaPFA", "citirea documentului", y); null }
            val b = citit ?: BonCitit()
            f.citeste = false; f.citit = b.total != null; f.peCNP = b.peCNP
            // Ce a venit singur din documentul dinainte pleacă odată cu el, și când cel nou nu are așa ceva. Ce ai scris tu rămâne.
            val i = f.inceput
            (b.furnizor ?: i.explicatie.takeIf { f.explicatie == f.explicatieAuto })?.let { if (f.explicatie.isEmpty() || f.explicatie == f.explicatieAuto) { f.explicatie = it; f.explicatieAuto = it } }
            (b.numar ?: i.document.takeIf { f.document == f.documentAuto })?.let { if (f.document.isEmpty() || f.document == f.documentAuto) { f.document = it; f.documentAuto = it } }
            // La modificare păstrăm data deja verificată.
            if (veche == null && !f.dataAleasa) { val z = (b.platita ?: b.data)?.takeIf { it <= d.azi }; f.dataDeVerificat = z?.takeIf { b.ziuaPlatiiLipseste }; if (z != null) f.data = z else if (f.data == f.dataAuto) f.data = i.data; f.dataAuto = z }
            if (f.dataFacturii == f.facturiiAuto) { f.dataFacturii = b.data?.takeIf { it <= d.azi } ?: i.dataFacturii; f.facturiiAuto = f.dataFacturii }
            val o = b.origine
            if (o != null) { f.origine = o; f.origineAuto = o; if (f.categorie == Categorie.servicii && !f.categorieAleasa) { f.categorie = Categorie.software; f.categorieAuto = f.categorie } }
            else { if (f.origine == f.origineAuto) f.origine = i.origine; if (f.categorie == f.categorieAuto) f.categorie = i.categorie; f.origineAuto = null; f.categorieAuto = null }
            // La modificare, un document necitit nu șterge ce se știa despre factură.
            val t = b.total; if (t == null && veche != null) { converteste(); return@launch }
            val inainte = f.valuta?.second; f.valuta = if (t == null || b.moneda == "RON") null else t to b.moneda; f.cursTVA = null; f.curs = null; f.cerereCurs++
            // La modificare, un document fără rând de TVA nu șterge TVA-ul salvat, cât moneda e aceeași.
            if (inainte != f.valuta?.second || (b.tva != null || veche == null) && (f.tva.isEmpty() || f.tva == f.tvaAuto)) { f.tva = b.tva?.text.orEmpty(); f.tvaAuto = f.tva }
            if (f.suma == f.sumaAuto) { f.suma = if (t == null) i.suma else ""; f.sumaAuto = f.suma }
            if (t == null) return@launch
            if (f.valuta == null) { if (f.suma.isEmpty()) { f.suma = t.text; f.sumaAuto = t.text } } else converteste()
        }
    }
    val culege = rememberCulege(erori, ::proceseaza)

    LaunchedEffect(Unit) {
        if (f.pornit) { if (f.valuta != null && f.curs == null) converteste(); return@LaunchedEffect }   // ecranul s-a rotit cât venea cursul
        f.pornit = true; f.data = d.azi; f.veche = veche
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
                if (v != null) { f.valuta = (v.suma to v.moneda).also { f.curs = TexteTVA.peFactura(it.first, it.second) } }
                f.dataFacturii = veche.dataFactura; f.tva = (if (v == null) veche.tvaFactura else veche.tvaInValuta)?.text.orEmpty(); f.tvaVechi = f.tva; f.tvaAuto = f.tva
            }
        }
        f.dataAleasa = false; f.tineInceputul()
        if (veche == null && d.dinPrimita?.third != id) d.primit?.let { d.primit = null; f.plata = true; proceseaza(it) }
        val dinPrimita = d.dinPrimita?.takeIf { it.third == id }; d.dinPrimita = null
        if (veche == null && dinPrimita == null && f.poza == null) { f.plata = fel in setOf("plata", "foto"); if (fel == "foto") culege.scaneaza() }
        dinPrimita?.let { (x, b) ->
            f.primita = x; f.plata = true; if (veche == null) d.categoriePrimita?.let { (k, p) -> f.categorie = k; f.procent = p }; d.categoriePrimita = null; f.poza = b; f.citit = true; f.document = x.numar; f.documentAuto = x.numar; f.explicatie = x.nume; f.explicatieAuto = x.nume; if (f.dataFacturii == null) { f.dataFacturii = Zi.iso(x.emisa); f.facturiiAuto = f.dataFacturii }
            if (veche == null && x.moneda == "RON") { f.suma = x.plata.text; f.sumaAuto = f.suma }; if (veche == null) f.tineInceputul()
            if (veche == null && x.moneda != "RON") { f.valuta = x.plata to x.moneda; converteste() }
        }
    }

    // Formularul lăsat deschis peste noapte ține pasul cu ziua, cât omul nu a ales alta.
    LaunchedEffect(d.azi) { if (f.pornit && veche == null && !f.dataAleasa && f.dataAuto == null && f.data == f.inceput.data && f.data != d.azi) { f.data = d.azi; f.inceput = f.inceput.copy(data = d.azi); reiaCursul() } }
    val schimbat = f.poza != null || if (veche == null) f.nouaAtinsa else f.bani != veche.suma || f.document != veche.document || f.explicatie != veche.explicatie || f.data != veche.data || f.strain && f.ziuaFacturii != veche.ziuaFacturii || f.mod != veche.mod || f.origine != veche.origine || f.tva != f.tvaVechi || if (f.plata) f.categorie != (veche.categorie ?: Categorie.altele) || veche.fel.esteIncasare || f.inceput.let { i -> f.categorie.cereProcent && f.procent != i.procent || f.categorie == Categorie.auto && f.autoExclusiv != i.autoExclusiv || f.categorie == Categorie.echipament && f.bani >= Praguri.mijlocFix && f.luni != i.luni } else f.esteVenit != (veche.fel == FelOperatiune.Venit)
    BackHandler(schimbat && !renunta || trimite) { if (!trimite) renunta = true }
    if (renunta) Confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele", renunta = { renunta = false }) { nav.popBackStack() }
    if (sterge && veche != null) Confirma("Ștergi operațiunea?", "Se șterge și documentul atașat. Nu se poate recupera.", "Șterge", renunta = { sterge = false }) { if (erori.incearca { d.sterge(veche.id) }) nav.popBackStack() }

    // Cu factura aleasă de om se știe deja ce plată e: două rate egale nu sunt copii.
    val dublura = if (f.deMarcat != null) null else e.registru.dublura(f.plata, f.document, f.explicatie, f.bani, f.data, veche?.id, f.valuta.takeIf { f.strain })
        // Despre cele două omul a spus deja că sunt chiar două.
        ?.takeUnless { x -> veche != null && x.fel == Dublura.Fel.identica && listOf(veche.id, x.operatiune.id).any { e.eVerificat("copie-$it") } }
    // Banii sunt deja în registru, din extras, și își așteaptă factura. O altă tranșă a aceleiași facturi e doar de știut, deci nu îi ascunde.
    val dinExtras = if (veche == null && f.mod == Mod.banca && f.bani > Bani.zero && (f.plata || f.esteVenit)) e.registru.dinExtras(f.explicatie, f.bani, f.data, f.straina()?.valuta, f.plata, d::areDocument) else null
    val seamana = if (dublura != null && dublura.fel != Dublura.Fel.altaSuma) dublura else dinExtras ?: dublura
    /** Omul a spus că e altă plată decât cea cu același număr, deci verificarea nu mai întreabă de ele. */ var altaPlata by remember { mutableStateOf(false) }
    var dublata by remember { mutableStateOf<Dublura?>(null) }; var deMutat by remember { mutableStateOf<Dublura?>(null) }; val intreaba = remember { mutableStateOf<Intrebare?>(null) }; Intreaba(intreaba)
    /** Operațiunea e în registru. Urmează documentul, semnul de pe factura din SPV și cel de pe factura emisă, apoi [apoi]. */
    fun incheie(id: Int, facuta: String, cuDocument: Boolean = true, apoi: () -> Unit) { val o = d.evidenta?.registru?.cu(id)
        val x = f.poza; var necaz: String? = null
        if (f.plata && cuDocument && x != null) try { d.salveazaDocument(x, id) } catch (_: Exception) { necaz = "Plata a fost $facuta, dar documentul nu s-a salvat. Păstrează originalul." }
        // Plata e salvată pe telefon; semnul „la cheltuieli” se pune pe server, fără să țină ecranul pe loc.
        f.primita?.takeIf { f.plata }?.let { pr -> kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { try { d.cont.api("POST", "/primite/${pr.id}", corp("stare" to "folosita")) } catch (_: java.io.IOException) { } } }
        // Încasarea e în registru; acum se trece și pe factura ei. Dacă nu merge, omul află, iar plata așteaptă pe factură.
        val fa = f.deMarcat
        if (fa != null && o != null) { val n = d.laFel(fa.id, o.data, o.suma); lucru.launch { trimite = true; val m = withContext(NonCancellable) { d.marcheaza(listOf(IncasareOblio(fa.serie, fa.numar, o.data, o.suma, o.mod, f.document.trim())), n) }
            withContext(kotlinx.coroutines.Dispatchers.Main) { if (m == null) apoi() else { f.factura = null; f.suma = ""; f.document = ""; f.explicatie = ""; ramas = m to apoi; trimite = false } } } }
        else if (necaz != null) { f.poza = null; f.suma = ""; ramas = necaz to apoi }   // formularul se golește, ca plata să nu intre încă o dată
        else apoi()
    }
    /** [altaDecat]: operațiunea din extras despre care omul a spus că e alta. */
    fun salveaza(oricum: Boolean = false, altaDecat: Int? = null) {
        // La modificare se întreabă doar când ar ieși două la fel: altfel una s-ar șterge apoi singură, ca o copie.
        if (!oricum) altaPlata = false
        if (!oricum && seamana != null && (seamana.fel == Dublura.Fel.identica || veche == null && seamana.fel != Dublura.Fel.altaSuma)) { dublata = seamana; return }
        intreaba.cuLuna(d, f.data, if (f.plata) "Plata e într-o lună închisă" else "Încasarea e într-o lună închisă", "Deschide luna și salvează") { inainte ->
            val p = if (f.categorie.cereProcent) f.procent else 100; val fa = f.deMarcat
            var nou = veche?.id ?: 0
            if (erori.incearca {
                if (f.cuFactura && f.tva.isNotBlank() && Bani.citeste(f.tva) == null) throw EroareCuMesaj(TexteTVA.TVA_GRESIT)
                val s = f.straina(); val zf = if (f.cuFactura) f.ziuaFacturii else null
                d.modifica { v -> val x = inainte(v)
                    val (r, i) = when {
                        veche != null && f.plata -> x.modificaPlata(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni, s?.valuta, s?.tvaFactura, zf) to veche.id
                        veche != null -> x.modificaIncasare(veche.id, f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit) to veche.id
                        f.plata -> x.plata(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.categorie, p, f.autoExclusiv, f.origine, f.luni, valuta = s?.valuta, tvaFactura = s?.tvaFactura, dataFactura = zf)
                        fa != null -> x.incasareDinFactura(f.data, fa.document, f.explicatie.trim(), f.bani, f.mod, null)
                        else -> x.incasare(f.data, f.document.trim(), f.explicatie.trim(), f.bani, f.mod, f.esteVenit)
                    }
                    nou = i; (if (altaDecat != null) r.altaDecatInExtras(altaDecat, i) else r).let { if (altaPlata) it.altaPlata(i) else if (oricum && veche != null) it.suntDoua(i) else it }
                }
            }) {
                d.evidentiaza(nou)   // registrul se deschide unde se vede ce s-a salvat
                // O operațiune nouă se vede imediat în registru. La modificare și la facturile din SPV rămâi unde erai.
                incheie(nou, "salvată în registru") { if (veche == null && f.primita == null) nav.sari("registru") else nav.popBackStack() }
            }
        }
    }
    /** Operațiunea adusă din extras ia numărul, numele și documentul. Ziua și suma din bancă rămân. Categoria se schimbă doar dacă omul a ales acum alta. */
    fun puneFactura(o: Operatiune) = intreaba.cuLuna(d, o.data, if (f.plata) "Plata e într-o lună închisă" else "Încasarea e într-o lună închisă", "Deschide luna și pune factura") { inainte ->
        val nr = f.deMarcat?.document ?: f.document.trim(); val or = if (f.plata) f.origine else Origine.romania
        if (erori.incearca {
            if (f.cuFactura && f.tva.isNotBlank() && Bani.citeste(f.tva) == null) throw EroareCuMesaj(TexteTVA.TVA_GRESIT)
            val s = f.straina(o.suma); val zf = if (f.cuFactura) f.ziuaFacturii else null
            d.modifica { v -> val x = inainte(v)
                (if (f.plata && (f.categorieAleasa || o.categorie == null || o.categorie == Categorie.altele)) x.modificaPlata(o.id, o.data, nr, f.explicatie.trim(), o.suma, o.mod, f.categorie, if (f.categorie.cereProcent) f.procent else 100, f.autoExclusiv, or, f.luni, s?.valuta, s?.tvaFactura, zf)
                else x.puneFactura(o.id, nr, f.explicatie.trim(), or, s?.valuta, s?.tvaFactura, zf)).let { if (altaPlata) it.altaPlata(o.id) else it } }
        }) incheie(o.id, "găsită") { c.spune("Factura e pusă la ${if (f.plata) "plata" else "încasarea"} din ${o.data.text}"); d.evidenta?.registru?.cu(o.id)?.let { nav.laOperatiune(d, it) } }
    }
    /** Plata era deja în registru, cu altă zi: se mută pe ziua de acum, primește documentul dacă nu are unul și i se deschide fișa. */
    fun muta(x: Dublura) { val o = x.operatiune; val faraDocument = !d.areDocument(o.id); if (erori.incearca { d.repara(Reparatie.Muta(o.id, f.data)) }) incheie(o.id, "mutată", faraDocument) { d.evidenta?.registru?.cu(o.id)?.let { nav.laOperatiune(d, it) } } }
    dublata?.let { x -> val o = x.operatiune; val buton = x.butonMuta(f.data)
        // Ziua din bancă e cea bună, oricare ar fi cea de pe document. Dacă pe el scrie doar data facturii, nici atunci nu se știe că e ziua plății.
        val doarFactura = o.sursa != null || f.dataDeVerificat == f.data
        // Dacă e chiar în ziua asta și diferă doar numele, nu e nimic de mutat.
        val mutare = if (x.fel == Dublura.Fel.altaZi && o.data != f.data && o.sursa == null) buton to { if (e.atentie(Reparatie.Muta(o.id, f.data), d.azi) != null) deMutat = x else muta(x) } else null
        val pune = if (f.plata && f.poza != null && !d.areDocument(o.id) && (doarFactura || o.data == f.data)) Dublura.BUTON_PUNE to { incheie(o.id, "găsită") { nav.laOperatiune(d, o) } } else null
        val arata = "Arată-mi-o" to { nav.laOperatiune(d, o) }
        // Dacă e altă plată, ea poate fi venit deja prin extras.
        val alta = if (x.fel == Dublura.Fel.altaZi) x.butonAlta to { altaPlata = true; if (dinExtras != null) dublata = dinExtras else salveaza(true) } else null
        if (x.fel == Dublura.Fel.dinExtras) Alegere(x.titlu, x.text, listOf(Dublura.BUTON_PUNE to { puneFactura(o) }, arata, x.butonAlta to { salveaza(true, o.id) })) { dublata = null }
        else if (veche != null) Alegere(x.titlu, x.textLaModificare, listOf(x.butonDoua to { salveaza(true) })) { dublata = null }
        else Alegere(x.titlu, x.text, if (doarFactura) listOfNotNull(pune, arata, mutare, alta) else listOfNotNull(pune, mutare, arata, alta)) { dublata = null } }
    deMutat?.let { x -> Confirma(if (f.plata) "Muți plata?" else "Muți încasarea?", e.atentie(Reparatie.Muta(x.operatiune.id, f.data), d.azi).orEmpty(), x.butonMuta(f.data), false, { deMutat = null }) { muta(x) } }
    ramas?.let { (m, apoi) -> Mesaj(m) { ramas = null; apoi() } }

    if (alegeDocument) Foaie({ alegeDocument = false }) { H2("Documentul plății"); Cart { @Composable fun r(t: String, s: String, i: androidx.compose.ui.graphics.vector.ImageVector, g: () -> Unit) = Rand(t, s, ico = { Patrat(i, s = 40.dp) }, sageata = true) { alegeDocument = false; g() }
        r("Fotografiază", "Bonul se îndreaptă singur", Icons.Outlined.PhotoCamera, culege.scaneaza); r("Din fișiere", "PDF sau poză", Icons.Outlined.Folder, culege.fisier); r("Din poze", "O poză făcută deja", Icons.Outlined.Image, culege.poza) } }

    val gata = f.bani > Bani.zero && f.document.isNotBlank() && f.explicatie.isNotBlank() && !f.citeste && !f.iaCursul && !trimite
    Ecran(if (veche != null) (if (f.plata) "Modifică plata" else "Modifică încasarea") else if (f.plata) "Plată nouă" else "Încasare nouă", { if (trimite) Unit else if (schimbat) renunta = true else nav.inapoi() },
        jos = { Buton(if (veche != null) "Salvează" else if (f.plata) "Salvează plata" else "Salvează încasarea", Icons.Outlined.Check, 'p', Modifier.weight(1f), gata, trimite) { salveaza() } }) {
        item { Segmente(f.plata, listOf(false to "Încasare", true to "Plată")) { f.plata = it } }
        if (f.plata) item {
            val are = f.poza != null || veche != null && d.document(veche.id) != null
            if (f.citeste || are) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Foita(52.dp, 66.dp)
                if (f.citeste) { T("Citesc documentul…", Modifier.weight(1f), gros = 700); CircularProgressIndicator(Modifier.padding(end = 10.dp).size(24.dp), cul.prim, 2.5.dp) }
                else { Column(Modifier.weight(1f)) { T(if (f.poza == null) "Are document" else if (f.citit) "Bon citit" else "Document atașat", gros = 700); T(if (f.poza == null) "Dacă alegi altul, îl înlocuiește" else if (f.citit) "Verifică datele de mai jos" else "Nu am putut citi suma, scrie-o tu", marime = 14) }; Buton("Schimbă", null, 'a', inalt = 44.dp, marime = 14.5, margini = 15.dp) { alegeDocument = true } }
            } else Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).clickable(role = Role.Button) { alegeDocument = true }.padding(14.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Patrat(Icons.Outlined.PhotoCamera, s = 46.dp, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T("Pune bonul sau factura", gros = 700); T("Poză sau PDF. Se completează singur.", marime = 14) }; Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp)) }
        }
        if (f.plata && f.peCNP) item { Atentie("Factura e pe CNP, nu pe activitate. Cere-i furnizorului una cu CUI-ul tău.") }
        item { SumaCamp("Suma, lei", f.suma, if (f.plata) cul.text else cul.prim) { f.suma = it } }
        // La produse nu se trece nimic în D301, deci nici valuta nu contează.
        val avertisment = if (f.cuFactura && !f.iaCursul && f.bani > Bani.zero) f.straina()?.avertisment else null
        if (avertisment == TexteTVA.NU_SEAMANA) item { Atentie(avertisment) }
        if (!f.plata && veche == null && f.esteVenit) { val x = f.deMarcat ?: d.deIncasat.filter { it.dinRegistru == null && it.inLei && it.rest == f.bani && f.bani > Bani.zero }.let { l -> l.firstOrNull { it.client.simplificat == f.explicatie.trim().simplificat } ?: l.firstOrNull() }
            if (x != null) item { val da = f.deMarcat?.id == x.id
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).toggleable(da, role = Role.Checkbox) { v -> f.factura = if (v) x else null; if (v) { f.document = x.document; f.explicatie = x.client } else { if (f.document == x.document) f.document = ""; if (f.explicatie == x.client) f.explicatie = "" } }.padding(16.dp, 14.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
                    Patrat(Icons.Outlined.Description, s = 46.dp, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T(if (da) "Plătește factura ${x.document}" else "Pare plata facturii ${x.document}", gros = 700, rand = 1.3); T(if (!da) "${x.client}, aceeași sumă. Apasă dacă e ea." else "${x.client}. Factura se marchează plătită" + if (f.document.trim() == x.document) "." else ", iar în registru intră cu numărul ei.", marime = 14) }; Icon(if (da) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, Modifier.size(26.dp), cul.prim) } } }
        cart {
            Campuri {
                Doua({ m -> CampData(f.numeleDatei, f.data, d.azi, m) { f.data = it; f.dataAleasa = true; reiaCursul() } }, 1.15f) { m -> CampText("Număr", f.document, m = m, sugestie = "de pe document") { f.document = it; f.factura?.let { x -> if (x.document != it.trim() && d.deIncasat.any { y -> y.document == it.trim() }) f.factura = null } } }   // numărul altei facturi înseamnă că o plătește pe aceea
                CampText(if (f.plata) "Furnizor" else "Client", f.explicatie, KeyboardOptions(KeyboardCapitalization.Words)) { f.explicatie = it }
                if (f.plata) { Alegere("Categorie", f.categorie, Categorie.entries.map { it to it.nume }) { f.categorie = it; f.categorieAuto = null; f.categorieAleasa = true }; Alegere("Furnizor din", f.origine, ORIGINI) { val inainte = f.strain; f.origine = it; f.origineAuto = null; if (!inainte && f.strain) reiaCursul() }
                    if (f.cuFactura) { CampData(TexteTVA.DATA_FACTURII, f.ziuaFacturii, d.azi) { f.dataFacturii = it; reiaCursul() }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { CampBani(TexteTVA.campTVA(f.valuta?.second), f.tva) { f.tva = it }; T(TexteTVA.SUB_TVA, marime = 13.5, c = cul.stins) } } }
            }
            // La normă taxele nu depind de cheltuieli, deci nu se cere cât e pentru activitate.
            val scade = f.plata && e.regim(f.data.an) == Regim.real
            if (scade && f.categorie.cereProcent) Pas("Pentru activitate: ${f.procent}%", f.procent, 0..100, 5) { f.procent = it }
            if (scade && f.categorie == Categorie.auto) Comutator("Doar pentru activitate, cu foi de parcurs", f.autoExclusiv) { f.autoExclusiv = it }
            if (scade && f.categorie == Categorie.echipament && f.bani >= Praguri.mijlocFix) Pas("Amortizare: ${cate(f.luni, "luni")}", f.luni, 12..240, 12) { f.luni = it }
            if (!f.plata) Comutator("Este venit din activitate", f.esteVenit, "Oprește pentru bani puși de tine") { f.esteVenit = it }
        }
        item { Segmente(f.mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { f.mod = it } }
        for (x in listOfNotNull(if (f.primita != null && veche == null) "La ${f.numeleDatei} pune ziua în care ai plătit factura." else null, if (f.iaCursul) "Iau cursul BNR…" else f.curs, avertisment.takeIf { it != TexteTVA.NU_SEAMANA })) item { Nota(x) }
        if (f.plata && f.primita == null && f.dataDeVerificat == f.data) item { Atentie(TexteTVA.ZIUA_PLATII) }
        seamana?.let { x -> item { Atentie(if (veche == null) x.text else x.textLaModificare) } }
        if (f.plata) { item { Efect(f, e, veche == null) }
            TexteTVA.nota(if (f.strain) f.origine else Origine.romania, f.categorie, minOf(f.ziuaFacturii, f.data), d.azi)?.let { item { Nota(it) } } }
        else if (!f.esteVenit) item { Nota("Intră în registru, dar nu se impozitează.") }
        if (veche != null) { item { ButonLat("Șterge operațiunea", Icons.Outlined.Delete, 'r') { sterge = true } }; item { Nota("După ce închizi luna, corectezi prin stornare sau o deschizi din nou.") } }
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
