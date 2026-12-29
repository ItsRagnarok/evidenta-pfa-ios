package ro.evidentapfa.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import ro.evidentapfa.core.*
import java.nio.ByteBuffer
import java.nio.charset.Charset

@Composable private fun RandAles(nume: String, detaliu: String, nota: String?, suma: String, ales: Boolean, sePoate: Boolean, bifa: () -> Unit, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(sePoate, onClick = apasa).padding(end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Checkbox(ales, { bifa() }, Modifier.padding(4.dp), sePoate)
    Column(Modifier.weight(1f)) { Text(nume, maxLines = 2); for (t in listOfNotNull(detaliu, nota)) Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    Spacer(Modifier.width(8.dp)); Text(suma, style = stilSuma())
}

@Composable fun OblioEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val c = rememberCoroutineScope()
    val erori = rememberErori()
    var cont by remember { mutableStateOf<ContOblio?>(null) }
    var email by remember { mutableStateOf("") }
    var cheie by remember { mutableStateOf("") }
    var firme by remember { mutableStateOf<List<FirmaOblio>>(emptyList()) }
    var lucreaza by remember { mutableStateOf(false) }
    var rezultat by remember { mutableStateOf(d.noiOblio) }
    var alese by remember { mutableStateOf(d.noiOblio?.noi?.map { it.id }?.toSet().orEmpty()) }
    var deconecteaza by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { erori.incearca { cont = d.contOblio() } }
    fun fa(f: suspend () -> Unit) { lucreaza = true; c.launch { erori.incearca { f() }; lucreaza = false } }
    fun tine(f: FirmaOblio) { val x = ContOblio(email.trim(), cheie.trim(), f); d.puneContOblio(x); cont = x; cheie = ""; firme = emptyList() }
    if (deconecteaza) Confirma("Deconectezi Oblio?", "Cheia se șterge de pe telefon. Încasările importate rămân în registru.", "Deconectează", renunta = { deconecteaza = false }) { erori.incearca { d.puneContOblio(null); d.noiOblio = null; cont = null; rezultat = null; alese = emptySet() } }

    Ecran("Import din Oblio", { nav.inapoi() }, actiuni = {
        rezultat?.takeIf { cont != null }?.let { r -> TextButton({ if (erori.incearca { d.modifica { e -> e.importa(r.propuneri.filter { it.id in alese }) } }) { d.noiOblio = null; nav.popBackStack() } }, enabled = alese.isNotEmpty() && !lucreaza) { Text("Importă ${alese.size}") } }
    }) {
        val x = cont
        if (x == null && firme.isEmpty()) {
            grup(subsol = "Cheia este în Oblio, la Setări, Date Cont. Nu este parola ta.") {
                CampText("Emailul din Oblio", email, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email)) { email = it }
                CampText("Cheia secretă API", cheie, KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), true) { cheie = it }
                Box(Modifier.padding(16.dp, 8.dp)) { ButonMare("Conectează", email.isNotBlank() && cheie.isNotBlank(), lucreaza) { fa { val f = d.oblio.firme(d.oblio.autentifica(email.trim(), cheie.trim())); if (f.size == 1) tine(f[0]) else firme = f } } }
            }
            grup("Cum e protejată cheia") {
                RandText("Se păstrează criptat, doar pe acest telefon", Icons.Outlined.PhonelinkLock); RandText("Pleacă numai către oblio.eu, nu și în contul tău Evidența PFA", Icons.Outlined.Shield); RandText("Aplicația doar citește facturile, nu le modifică", Icons.Outlined.Visibility)
            }
            item { Nota("Cheia Oblio dă acces la tot contul, Oblio nu oferă una doar pentru citire. Dacă pierzi telefonul, resetează parola Oblio și cheia se schimbă.") }
            return@Ecran
        }
        if (x == null) { grup("Alege firma") { for (f in firme) RandText(f.company, Icons.Outlined.Business, f.cif) { erori.incearca { tine(f) } } }; return@Ecran }
        grup(subsol = "Caută în facturile emise din ${d.an - 2} încoace. Venitul se trece la data încasării, nu la data facturii.") {
            RandText(x.firma.company, Icons.Outlined.Business, "CIF ${x.firma.cif}")
            Box(Modifier.padding(16.dp, 8.dp)) { ButonMare("Caută încasările din ${d.an}", lucreaza = lucreaza) { fa {
                rezultat = null; alese = emptySet()
                val r = ImportOblio.din(d.facturiOblio(x, d.an), d.evidenta!!.registru, d.an, d.azi)
                rezultat = r; alese = r.noi.map { it.id }.toSet()
            } } }
            RandText("Deconectează", Icons.Outlined.LinkOff, rosu = true, activ = !lucreaza) { deconecteaza = true }
        }
        rezultat?.let { r ->
            if (r.faraDetalii) item { Nota("Oblio nu a trimis nicio încasare pentru aceste facturi. Verifică în Oblio dacă sunt marcate ca încasate.") }
            if (r.propuneri.isEmpty()) item { Gol(Icons.Outlined.Inbox, "Nicio încasare găsită", "Nu există încasări pentru ${d.an}.") }
            else grup("Încasări găsite", listOfNotNull(if (r.neincasate > 0) "Facturi neîncasate: ${r.neincasate}. Nu intră la venit până nu sunt plătite." else null, if (r.necitite > 0) "Încasări fără dată sau sumă corectă: ${r.necitite}. Adaugă-le manual." else null).joinToString("\n")) {
                for (p in r.propuneri) {
                    val schimba = { alese = if (p.id in alese) alese - p.id else alese + p.id }
                    RandAles(p.client, "${p.data.zi} ${p.data.lunaScurta}, ${p.document}, ${if (p.mod == Mod.numerar) "numerar" else "bancă"}", when (p.stare) {
                        PropunereImport.Stare.noua -> null; PropunereImport.Stare.importata -> "Deja în registru"; PropunereImport.Stare.posibilDublu -> "Seamănă cu una din registru. Verifică înainte."; PropunereImport.Stare.stornata -> "Ai stornat-o în registru"
                        PropunereImport.Stare.lunaInchisa -> "Luna este închisă"; PropunereImport.Stare.valuta -> "În ${p.moneda}. Adaug-o manual, în lei la cursul BNR."; PropunereImport.Stare.negativa -> "Sumă cu minus. Verific-o și adaug-o manual."
                    }, p.suma.text, p.id in alese, p.sePoateAlege, schimba, schimba)
                }
            }
        }
        item { Nota("Aici apar doar facturile emise de tine în Oblio. Facturile emise de clienți în numele tău (autofacturi), alte încasări și cheltuielile le adaugi manual.") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ExtrasEcran(nav: NavHostController, pornire: String? = null) {
    val d = LocalDepozit.current
    val context = LocalContext.current
    val iesire = LocalIesire.current
    val erori = rememberErori()
    var propuneri by remember { mutableStateOf<List<PropunereExtras>>(emptyList()) }
    var alese by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deschisa by remember { mutableStateOf<String?>(null) }
    fun pregateste(t: String) { propuneri = ReguliExtras.propuneri(ExtrasBancar.citeste(t), d.evidenta!!); alese = propuneri.filter { it.stare == PropunereExtras.Stare.noua && it.sigura }.map { it.id }.toSet() }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) erori.incearca {
            val b = context.citesteOcteti(u)
            if (b.estePDF) throw EroareExtras(true)
            // Unele bănci folosesc încă setul de caractere vechi al Windows.
            pregateste(try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString() } catch (_: java.nio.charset.CharacterCodingException) { String(b, Charset.forName("windows-1250")) })
        }
    }
    LaunchedEffect(Unit) { if (pornire != null) erori.incearca { pregateste(pornire) } }

    propuneri.firstOrNull { it.id == deschisa }?.let { p ->
        fun pune(n: PropunereExtras) { propuneri = propuneri.map { if (it.id == p.id) n else it } }
        ModalBottomSheet({ deschisa = null }) {
            Column(Modifier.padding(16.dp, 0.dp, 16.dp, 32.dp), Arrangement.spacedBy(16.dp)) {
                Grup { RandSuma(p.nume, p.linie.suma.abs.text, p.linie.detalii.ifEmpty { null }, tare = true) }
                if (p.estePlata) Grup(subsol = p.categorie.explicatie(p.linie.suma.abs)) {
                    Alegere("Categorie", p.categorie, Categorie.entries.map { it to it.nume }) { pune(p.copy(categorie = it)) }
                    if (p.categorie.cereProcent) Pas("Pentru activitate: ${p.procent}%", p.procent, 0..100, 5) { pune(p.copy(procent = it)) }
                    Alegere("Furnizor din", p.origine, ORIGINI) { pune(p.copy(origine = it)) }
                } else Grup(subsol = "Oprește pentru bani puși de tine sau împrumuturi.") { Comutator("Este venit din activitate", p.esteVenit) { pune(p.copy(esteVenit = it)) } }
                ButonMare("Gata") { alese = alese + p.id; deschisa = null }
            }
        }
    }

    Ecran("Extras bancar", { nav.inapoi() }, actiuni = {
        if (propuneri.isNotEmpty()) TextButton({ if (erori.incearca { d.modifica { e -> e.importaExtras(propuneri.filter { it.id in alese }) } }) nav.popBackStack() }, enabled = alese.isNotEmpty()) { Text("Importă ${alese.size}") }
    }) {
        if (propuneri.isEmpty()) {
            grup(subsol = "Merge cu extrase CSV, CAMT.053 (XML) și MT940. Le descarci din internet banking, de la Extrase sau Export. Fișierul se citește pe telefon și nu pleacă nicăieri.") { RandText("Alege fișierul", Icons.Outlined.UploadFile) { iesire(); alege.launch(arrayOf("*/*")) } }
            grup("Cum funcționează") { RandText("Aplicația pune singură categoria la plățile pe care le recunoaște", Icons.Outlined.AutoAwesome); RandText("Ce ai deja din Oblio sau scris de mână nu se dublează", Icons.Outlined.VerifiedUser); RandText("Nimic nu intră în registru fără confirmarea ta", Icons.Outlined.TouchApp) }
            return@Ecran
        }
        @Composable fun rand(p: PropunereExtras) = RandAles(p.nume, "${p.linie.data.zi} ${p.linie.data.lunaScurta}, " + when (p.stare) {
            PropunereExtras.Stare.noua -> if (!p.estePlata) (if (p.esteVenit) "venit" else "bani puși de tine") else if (p.categorie == Categorie.altele && p.id !in alese) "alege categoria" else p.categorie.nume
            PropunereExtras.Stare.inRegistru -> "deja importată"; PropunereExtras.Stare.seamana -> "pare să fie deja în registru"; PropunereExtras.Stare.lunaInchisa -> "luna este închisă"; PropunereExtras.Stare.valuta -> "în ${p.linie.moneda}, adaug-o manual în lei"
        }, null, (if (p.estePlata) "−" else "+") + p.linie.suma.abs.text, p.id in alese, p.sePoateAlege, { if (p.id in alese) alese = alese - p.id else if (p.estePlata && p.categorie == Categorie.altele) deschisa = p.id else alese = alese + p.id }) { deschisa = p.id }
        val (noi, restul) = propuneri.partition { it.stare == PropunereExtras.Stare.noua }
        val (sigure, neclare) = noi.partition { it.sigura }
        if (sigure.isNotEmpty()) grup("Recunoscute", "Apasă pe o linie ca să schimbi categoria. Bifa alege ce intră în registru.") { sigure.forEach { rand(it) } }
        if (neclare.isNotEmpty()) grup("Spune ce sunt", "Alege o dată categoria. Data viitoare, pentru același partener, o pun singură.") { neclare.forEach { rand(it) } }
        if (restul.isNotEmpty()) grup("Deja în registru sau de verificat") { restul.forEach { rand(it) } }
    }
}
