package ro.evidentapfa.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.evidentapfa.core.*
import java.nio.ByteBuffer
import java.nio.charset.Charset

/** Un rând care se bifează. Bifa alege ce intră în registru, restul rândului deschide detaliile. */
@Composable private fun RandAles(nume: String, detaliu: String, suma: String, ales: Boolean, sePoate: Boolean, bifa: () -> Unit, apasa: (() -> Unit)?, jos: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.toggleable(ales, sePoate, Role.Checkbox) { bifa() }.padding(18.dp, 17.dp, 13.dp, 17.dp).semantics { contentDescription = "Alege $nume, $suma" }) { Bifa(ales, sePoate) }
    Row(Modifier.weight(1f).clickable(sePoate, role = Role.Button) { (apasa ?: bifa)() }.padding(0.dp, 11.dp, 18.dp, 11.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(nume, gros = 650, rand = 1.3, c = if (sePoate) Color.Unspecified else cul.stins); T(detaliu, marime = 14, c = cul.stins, rand = 1.35); if (jos != null) Box(Modifier.padding(top = 5.dp)) { jos() } }; Val(suma, suma.startsWith("+") && sePoate, !sePoate) }
}
private fun Context.numeFisier(u: Uri) = try { contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null }.orEmpty()

@Composable fun OblioEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val context = LocalContext.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var cont by remember { mutableStateOf<ContOblio?>(null) }
    var email by remember { mutableStateOf("") }
    var cheie by remember { mutableStateOf("") }
    var firme by remember { mutableStateOf<List<FirmaOblio>>(emptyList()) }
    var lucreaza by remember { mutableStateOf(false) }
    /** Anul ales; 0 înseamnă toți. */ var an by remember { mutableIntStateOf(0) }
    var gasite by remember { mutableStateOf(if (d.noiOblio != null) d.facturi else null) }
    fun citeste(f: List<FacturaOblio>, a: Int) = ImportOblio.din(f, d.evidenta!!.registru, if (a == 0) ImportOblio.ani(d.azi) else a..a, d.azi)
    // Deschis din anunț: se văd toate, dar bifate sunt doar cele anunțate.
    var rezultat by remember { mutableStateOf(d.noiOblio?.let { n -> d.facturi?.let { citeste(it, 0) } ?: n }) }
    var alese by remember { mutableStateOf(d.noiOblio?.noi?.map { it.id }?.toSet().orEmpty()) }
    var cautat by remember { mutableStateOf(d.noiOblio != null) }
    var deconecteaza by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { erori.incearca { cont = d.contOblio() } }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    fun tine(f: FirmaOblio) { val x = ContOblio(email.trim(), cheie.trim(), f); d.puneContOblio(x); cont = x; cheie = ""; firme = emptyList(); c.launch { runCatching { d.reiaFacturi() }; d.aduOdataDinOblio() } }
    if (deconecteaza) Confirma("Deconectezi Oblio?", "Cheia se șterge de pe telefon. Încasările importate rămân în registru.", "Deconectează", renunta = { deconecteaza = false }) { erori.incearca { d.puneContOblio(null); cont = null; rezultat = null; gasite = null; alese = emptySet() } }

    val x = cont; val r = rezultat
    fun cauta(y: ContOblio) = fa {
        rezultat = null; alese = emptySet(); gasite = null
        val f = d.facturiOblio(y, ImportOblio.ani(d.azi).first); gasite = f
        val z = citeste(f, an); rezultat = z; alese = z.noi.map { it.id }.toSet(); cautat = true
    }
    Ecran("Import din Oblio", { if (!lucreaza) nav.inapoi() }, act = { if (x != null && r != null) IB(Icons.Outlined.Refresh, "Caută din nou", !lucreaza) { cauta(x) } }, jos = if (x == null) null else if (r == null) ({ Buton(if (an == 0) "Caută toate încasările" else "Caută încasările din $an", Icons.Outlined.Search, 'p', Modifier.weight(1f), lucreaza = lucreaza) { cauta(x) } })
        else if (r.propuneri.isEmpty()) null else ({ Buton("Importă ${incasari(alese.size)}", Icons.Outlined.Check, 'p', Modifier.weight(1f), alese.isNotEmpty(), lucreaza) { erori.incearca { val adus = d.adu("o încasare", "încasări") { e -> e.importa(r.propuneri.filter { it.id in alese }) }; d.noiOblio = null; nav.dupaImport(context, adus) } } })) {
        if (x == null && firme.isEmpty()) {
            cart("Leagă contul Oblio", linie = false) { Campuri(2.dp) { T("Cheia este în Oblio, la Setări, Date Cont. Nu este parola ta.", marime = 14, c = cul.stins)
                CampText("Emailul din Oblio", email, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email)) { email = it }
                CampText("Cheia secretă API", cheie, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), true) { cheie = it }
                ButonLat("Conectează", Icons.Outlined.Link, 'p', email.isNotBlank() && cheie.isNotBlank(), lucreaza) { fa { val f = d.oblio.firme(d.oblio.autentifica(email.trim(), cheie.trim())); if (f.size == 1) tine(f[0]) else firme = f } } } }
            cart("Cum e protejată cheia") { Rand("Se păstrează criptat, doar pe acest telefon", ico = { Patrat(Icons.Outlined.PhonelinkLock, s = 40.dp) }); Rand("Pleacă numai către oblio.eu", "Nu și în contul tău ȚinCont", ico = { Patrat(Icons.Outlined.Shield, s = 40.dp) }); Rand("Nimic nu se emite și nu se schimbă în Oblio fără să apeși tu", ico = { Patrat(Icons.Outlined.TouchApp, s = 40.dp) }) }
            item { Nota("Cheia Oblio dă acces la tot contul, Oblio nu oferă una doar pentru citire. Dacă pierzi telefonul, resetează parola Oblio și cheia se schimbă.") }
            return@Ecran
        }
        if (x == null) { cart("Alege firma") { for (f in firme) Rand(f.company, f.cif, ico = { Patrat(Icons.Outlined.Business, s = 40.dp) }, sageata = true) { erori.incearca { tine(f) } } }; return@Ecran }
        item { Segmente(an, ImportOblio.ani(d.azi).map { it to "$it" } + (0 to "Toate")) { if (!lucreaza) { an = it; gasite?.let { f -> val z = citeste(f, it); rezultat = z; alese = z.noi.map { p -> p.id }.toSet() } } } }
        if (r != null) {
            if (r.propuneri.isEmpty()) item { Gol(Icons.Outlined.Inbox, "Nicio încasare găsită", if (r.faraDetalii) "Oblio nu a trimis nicio încasare. Verifică în Oblio dacă facturile sunt marcate ca încasate." else if (an == 0) "Nu ai încasări în ultimii trei ani." else "Nu există încasări pentru $an.") }
            else cart {
                for (p in r.propuneri) { val schimba = { alese = if (p.id in alese) alese - p.id else alese + p.id }
                    val nota = when (p.stare) {
                        PropunereImport.Stare.noua -> null; PropunereImport.Stare.importata -> "E deja în registru"; PropunereImport.Stare.posibilDublu -> "Seamănă cu una din registru. Verifică."; PropunereImport.Stare.stornata -> "Ai stornat-o în registru"
                        PropunereImport.Stare.lunaInchisa -> "Luna este închisă"; PropunereImport.Stare.valuta -> "În ${p.moneda}. Adaug-o manual, în lei."; PropunereImport.Stare.negativa -> "Sumă cu minus. Adaug-o manual."
                    }
                    RandAles(p.client, "${p.data.zi} ${p.data.lunaScurta}${if (p.data.an == d.azi.an) "" else " ${p.data.an}"}, ${p.document}, ${if (p.mod == Mod.numerar) "numerar" else "prin bancă"}", p.suma.text, p.id in alese, p.sePoateAlege, schimba, null, nota?.let { { Et(it, if (p.stare == PropunereImport.Stare.posibilDublu) 'a' else 'n') } }) }
                RandTotal("De importat", r.propuneri.filter { it.id in alese }.totalDe { it.suma }.text)
            }
            listOfNotNull(if (r.neincasate > 0) "Facturi neîncasate: ${r.neincasate}. Nu intră la venit până nu sunt plătite." else null, if (r.necitite > 0) "Încasări fără dată sau sumă corectă: ${r.necitite}. Adaugă-le manual." else null).forEach { t -> item { Nota(t) } }
        } else if (!cautat) item { Gol(Icons.Outlined.Download, if (an == 0) "Caută toate încasările" else "Caută încasările din $an", "Ce e deja în registru nu se dublează. Fiecare încasare intră în anul în care ai primit banii, nu la data facturii.") }
        cart { Rand("Oblio e conectat", "${x.firma.company}, CIF ${x.firma.cif}", ico = { Patrat(Icons.Outlined.VerifiedUser, fond = cul.verdeF, c = cul.verde) }); Rand("Facturile tale", "Cine nu a plătit și factură nouă", ico = { Patrat(Icons.Outlined.Description) }, sageata = true) { nav.laFacturi(d, "emise") }
            Box(Modifier.padding(18.dp, 12.dp, 18.dp, 16.dp)) { ButonLat("Deconectează", Icons.Outlined.LinkOff, 'r', !lucreaza) { deconecteaza = true } } }
        item { Nota("Vine doar ce ți s-a plătit, la data încasării. Autofacturile, alte încasări și cheltuielile le adaugi manual.") }
    }
}
/** Registrul se deschide pe luna celei mai noi operațiuni aduse, oricare ar fi luna de azi, și spune ce a intrat. */
private fun NavHostController.dupaImport(c: Context, adus: String?) { c.spune(adus ?: "Erau deja în registru"); if (adus != null && currentDestination != null) sari("registru") else popBackStack() }
private fun incasari(n: Int) = if (n == 1) "o încasare" else if (n % 100 in 1..19 || n == 0) "$n încasări" else "$n de încasări"
private fun miscari(n: Int) = if (n == 1) "o mișcare" else if (n % 100 in 1..19 || n == 0) "$n mișcări" else "$n de mișcări"
private val Categorie.simbol: ImageVector get() = when (this) { Categorie.servicii -> Icons.Outlined.Handshake; Categorie.materiale -> Icons.Outlined.Inventory2; Categorie.software -> Icons.Outlined.Cloud; Categorie.publicitate -> Icons.Outlined.Campaign; Categorie.chirie -> Icons.Outlined.Business; Categorie.telefon -> Icons.Outlined.PhoneAndroid; Categorie.utilitati -> Icons.Outlined.Lightbulb; Categorie.auto -> Icons.Outlined.DirectionsCar; Categorie.deplasari -> Icons.Outlined.Flight; Categorie.comisioane -> Icons.Outlined.AccountBalance
    Categorie.protocol_ -> Icons.Outlined.Restaurant; Categorie.echipament -> Icons.Outlined.Computer; Categorie.taxePlatite -> Icons.Outlined.Percent; Categorie.retragere -> Icons.Outlined.AccountCircle; Categorie.amenzi -> Icons.Outlined.Gavel; Categorie.altele -> Icons.Outlined.MoreHoriz }
/** Cele mai obișnuite întâi. */
private val ORDINE = listOf(Categorie.materiale, Categorie.servicii, Categorie.auto, Categorie.telefon, Categorie.retragere).let { it + Categorie.entries.filter { k -> k !in it } }
/** Cum se scade, în câteva cuvinte. */
private fun Categorie.pescurt(b: Bani) = when (this) { Categorie.telefon, Categorie.utilitati, Categorie.chirie, Categorie.software -> "Alegi cât e pentru activitate"; Categorie.auto -> "Se scade jumătate"; Categorie.protocol_ -> "Se scade în limita a 2% pe an"; Categorie.echipament -> if (b >= Praguri.mijlocFix) "Se scade treptat, prin amortizare" else "Se scade tot"; Categorie.taxePlatite, Categorie.amenzi, Categorie.retragere -> "Nu se scade"; else -> "Se scade tot" }

/** O variantă din foaia „Ce este”. */
@Composable private fun Varianta(i: ImageVector, t: String, s: String?, ales: Boolean, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (ales) cul.pal else cul.card2).then(if (ales) Modifier.border(2.5.dp, cul.prim, RoundedCornerShape(16.dp)) else Modifier).selectable(ales, role = Role.RadioButton, onClick = apasa).padding(14.dp, 11.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Patrat(i, s = 40.dp, fond = cul.card, c = cul.prim); Column(Modifier.weight(1f)) { T(t, gros = 700, rand = 1.3); if (s != null) T(s, marime = 13.5, c = if (ales) cul.text else cul.stins) }; if (ales) Icon(Icons.Outlined.CheckCircle, null, Modifier.size(24.dp), cul.prim) }

/** Extrasul citit și ce a ales omul. Rămân la rotirea telefonului, iar ce a pornit merge până la capăt. */
internal class ExtrasVM : androidx.lifecycle.ViewModel() {
    var propuneri by mutableStateOf<List<PropunereExtras>>(emptyList()); var alese by mutableStateOf<Set<String>>(emptySet()); var deschisa by mutableStateOf<String?>(null); var fisier by mutableStateOf("")
    var lucreaza by mutableStateOf(false); private set
    /** Mișcările sunt în registru; ce nu a mers pe facturi se spune înainte de plecare. */
    var importat by mutableStateOf(false); /** Ce a intrat, de spus în registru. */ var adus: String? = null; var ramas by mutableStateOf<String?>(null); val erori = Erori()
    fun fa(f: suspend () -> Unit) { if (lucreaza) return; lucreaza = true; viewModelScope.launch { try { erori.incearca { f() } } finally { lucreaza = false } } }
}
@Composable fun ExtrasEcran(nav: NavHostController, pornire: String? = null) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val iesire = LocalIesire.current
    val s = androidx.lifecycle.viewmodel.compose.viewModel<ExtrasVM>(); rememberErori(s.erori)
    val propuneri = s.propuneri; val alese = s.alese; val lucreaza = s.lucreaza
    BackHandler(lucreaza) { }
    suspend fun pregateste(t: String) {
        val l = ExtrasBancar.citeste(t)
        // Fără Oblio sau fără internet, extrasul merge ca înainte, doar că nu leagă facturile.
        if (d.proprii == null) try { d.iaFacturare(); d.reiaProprii() } catch (_: java.io.IOException) { }
        if (d.facturi == null) try { d.reiaFacturi() } catch (_: java.io.IOException) { }
        s.propuneri = ReguliExtras.propuneri(l, d.evidenta!!, d.deIncasat); s.alese = s.propuneri.filter { it.stare == PropunereExtras.Stare.noua && it.sigura }.map { it.id }.toSet()
    }
    LaunchedEffect(s.importat) { if (s.importat) nav.dupaImport(context, s.adus) }
    s.ramas?.let { m -> Mesaj(m) { s.ramas = null; nav.dupaImport(context, s.adus) } }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) s.fa {
            val b = context.citesteOcteti(u); s.fisier = context.numeFisier(u)
            if (b.estePDF) throw EroareExtras(true)
            // Unele bănci folosesc încă setul de caractere vechi al Windows.
            pregateste(try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString() } catch (_: java.nio.charset.CharacterCodingException) { String(b, Charset.forName("windows-1250")) })
        }
    }
    LaunchedEffect(Unit) { if (pornire != null && s.propuneri.isEmpty()) s.fa { pregateste(pornire) } }

    fun bifeaza(id: String, da: Boolean = true) { s.alese = if (da) s.alese + id else s.alese - id }
    propuneri.firstOrNull { it.id == s.deschisa }?.let { p ->
        fun pune(n: PropunereExtras) { s.propuneri = s.propuneri.map { if (it.id == p.id) n else it } }
        Foaie({ s.deschisa = null }, { ButonLat("Gata", fel = 'p') { bifeaza(p.id); s.deschisa = null } }) {
            H2(p.nume, "${ziLunga(p.linie.data, d.azi)}${p.linie.detalii.takeIf { it.isNotEmpty() }?.let { ", $it" } ?: ""}") { SumaMare(p.linie.suma, 24, semn = if (p.estePlata) "" else "+") }
            if (p.estePlata) { val norma = d.evidenta?.regim(p.linie.data.an) == Regim.norma
                if (norma) Nota("La normă, cheltuielile nu scad taxele.")
                if (!norma && p.categorie.cereProcent) Cart { Pas("Pentru activitate: ${p.procent}%", p.procent, 0..100, 5) { pune(p.copy(procent = it)) } }
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { for (k in ORDINE) Varianta(k.simbol, k.nume, if (norma) null else k.pescurt(p.linie.suma.abs), k == p.categorie && (p.id in alese || k != Categorie.altele || p.sigura)) { pune(p.copy(categorie = k)); bifeaza(p.id) } }
                Alegere("Furnizor din", p.origine, ORIGINI) { pune(p.copy(origine = it)) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    val f = d.deIncasat.filter { it.inLei && it.dinRegistru == null && it.rest >= p.linie.suma && propuneri.none { x -> x.id != p.id && x.factura?.id == it.id } }
                    for (y in f) Varianta(Icons.Outlined.Description, "Plata facturii ${y.document}", "${y.client}, ${y.rest.text} lei de plată", p.esteVenit && p.factura?.id == y.id) { pune(p.copy(esteVenit = true, factura = y)); bifeaza(p.id) }
                    Varianta(Icons.Outlined.Download, "Venit din activitate", if (f.isEmpty()) "Se impozitează" else "Fără factură legată", p.esteVenit && p.factura == null) { pune(p.copy(esteVenit = true, factura = null)); bifeaza(p.id) }
                    Varianta(Icons.Outlined.AccountCircle, "Bani puși de tine", "Împrumut sau bani proprii, nu se impozitează", !p.esteVenit) { pune(p.copy(esteVenit = false, factura = null)); bifeaza(p.id) }
                }
            }
        }
    }

    val zile = propuneri.map { it.linie.data }
    Ecran("Extras bancar", { if (!lucreaza) nav.inapoi() }, if (propuneri.isEmpty()) null else (if (s.fisier.isEmpty()) "" else "${s.fisier}, ") + "${scurta(zile.min(), d.azi)} – ${scurta(zile.max(), d.azi)}", jos = if (propuneri.isEmpty()) null else ({ Buton("Importă ${miscari(alese.size)}", Icons.Outlined.Check, 'p', Modifier.weight(1f), alese.isNotEmpty(), lucreaza) { s.fa {
        val a = s.propuneri.filter { it.id in s.alese }
        s.adus = d.adu("o mișcare", "mișcări") { e -> e.importaExtras(a) }
        // Odată trecută în registru, încasarea se marchează și pe factura ei, chiar dacă omul pleacă din aplicație.
        val m = withContext(NonCancellable) { d.marcheaza(IncasareOblio.din(a)) }
        if (m == null) s.importat = true else s.ramas = m
    } } })) {
        if (propuneri.isEmpty()) {
            item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cobalt).padding(22.dp, 24.dp), Arrangement.spacedBy(12.dp)) { Icon(Icons.Outlined.AccountBalance, null, Modifier.size(44.dp), Portocaliu); T("Pune extrasul și vezi totul așezat", marime = 26, gros = 850, c = Color.White, strans = -.035, rand = 1.1); T("CSV, CAMT.053 (XML) sau MT940. Le descarci din internet banking, de la Extrase sau Export. Fișierul se citește pe telefon și nu pleacă nicăieri.", c = Color.White)
                Buton("Alege fișierul", Icons.Outlined.UploadFile, 'a', Modifier.fillMaxWidth().padding(top = 6.dp), lucreaza = lucreaza) { iesire(); alege.launch(arrayOf("*/*")) } } }
            cart("Cum funcționează") { Rand("Categoria se pune singură", "La plățile pe care aplicația le recunoaște", ico = { Patrat(Icons.Outlined.AutoAwesome, s = 40.dp) }); Rand("Nimic de două ori", "Ce ai deja din Oblio sau scris de mână nu se dublează", ico = { Patrat(Icons.Outlined.VerifiedUser, s = 40.dp) }); Rand("Tu confirmi", "Nimic nu intră în registru fără bifa ta", ico = { Patrat(Icons.Outlined.TouchApp, s = 40.dp) }) }
            return@Ecran
        }
        val (noi, restul) = propuneri.partition { it.stare == PropunereExtras.Stare.noua }
        val (clare, neclare) = noi.partition { it.seLeaga || it.sigura }
        @Composable fun rand(p: PropunereExtras) { val lipsa = p in neclare && p.id !in alese && (!p.estePlata || p.categorie == Categorie.altele)
            RandAles(p.nume, "${p.linie.data.zi} ${p.linie.data.lunaScurta}" + (p.linie.detalii.takeIf { it.isNotEmpty() && it != p.nume }?.let { ", ${it.take(48).lowercase()}" } ?: ""), (if (p.estePlata) "−" else "+") + p.linie.suma.abs.text, p.id in alese, p.sePoateAlege, { if (p.id in s.alese) bifeaza(p.id, false) else if (p.estePlata && p.categorie == Categorie.altele) s.deschisa = p.id else bifeaza(p.id) }, { s.deschisa = p.id }) {
                if (lipsa) Row(verticalAlignment = Alignment.CenterVertically) { T(if (p.estePlata) "Alege categoria" else "Alege ce este", marime = 14, gros = 700, c = cul.atent); Icon(Icons.Outlined.ChevronRight, null, Modifier.size(17.dp), cul.atent) }
                else when (p.stare) {
                    PropunereExtras.Stare.noua -> if (p.seLeaga) Et("Plătește ${p.factura!!.document}", 'b') else Et(if (!p.estePlata) (if (p.esteVenit) "Venit" else "Bani puși de tine") else p.categorie.nume + if (d.evidenta?.regim(p.linie.data.an) == Regim.norma) "" else if (p.categorie == Categorie.auto) ", 50%" else if (p.categorie.cereProcent && p.procent < 100) ", ${p.procent}%" else "")
                    PropunereExtras.Stare.inRegistru -> Et("E deja în registru"); PropunereExtras.Stare.seamana -> Et("Pare să fie deja în registru", 'a'); PropunereExtras.Stare.lunaInchisa -> Et("Luna este închisă"); PropunereExtras.Stare.valuta -> Et("În ${p.linie.moneda}, adaug-o manual în lei")
                } } }
        val deTine = neclare.count { it.id !in alese }
        item { Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { @Composable fun b(n: Int, t: String, f: Color, c: Color) = Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(f).padding(15.dp, 13.dp).semantics(mergeDescendants = true) { }) { T("$n", marime = 26, gros = 800, c = c, rand = 1.1, strans = -.035); T(t, marime = 13.5, gros = 650, c = c) }
            b(clare.size, if (clare.size == 1) "recunoscută" else "recunoscute", Cobalt, Color.White); if (deTine > 0) b(deTine, if (deTine == 1) "are nevoie de tine" else "au nevoie de tine", Portocaliu, Cerneala) else b(alese.size, "intră în registru", cul.pal, cul.text) } }
        if (neclare.isNotEmpty()) cart("Spune ce sunt") { neclare.forEach { rand(it) } }
        if (clare.isNotEmpty()) cart("Recunoscute") { clare.forEach { rand(it) } }
        if (restul.isNotEmpty()) cart("Nu intră singure") { restul.forEach { rand(it) } }
        item { Nota("Alegi o dată. Data viitoare, pentru același partener, o pune singură. Apasă pe un rând ca să schimbi categoria.") }
    }
}
