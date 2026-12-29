package ro.evidentapfa.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

val Termen.Fel.titlu get() = when (this) {
    Termen.Fel.d212 -> "Declarația unică și plata"; Termen.Fel.inventar -> "Inventar la final de an"; Termen.Fel.evidentaFiscala -> "Registrul de evidență fiscală"
    Termen.Fel.d301 -> "D301, TVA pentru servicii externe"; Termen.Fel.d390 -> "D390, achiziții din UE"; Termen.Fel.d204 -> "D204, împărțirea venitului în IF"
}
private val Termen.Fel.scurt get() = when (this) { Termen.Fel.d212 -> "Declarația unică"; Termen.Fel.inventar -> "Inventar"; Termen.Fel.evidentaFiscala -> "Evidență fiscală"; Termen.Fel.d301 -> "D301"; Termen.Fel.d390 -> "D390"; Termen.Fel.d204 -> "D204" }
private val Termen.Fel.detaliu get() = when (this) {
    Termen.Fel.d212 -> "Depui în SPV și plătești CAS, CASS și impozitul"; Termen.Fel.inventar -> "Confirmă soldurile și bunurile activității"; Termen.Fel.evidentaFiscala -> "Completat până la Declarația unică"
    Termen.Fel.d301 -> "Ai plătit un furnizor din străinătate"; Termen.Fel.d390 -> "Ai plătit un furnizor din UE"; Termen.Fel.d204 -> "O depune întreprinderea familială"
}

@Composable fun RandTermen(t: Termen, azi: Zi, gata: Boolean, m: Modifier = Modifier, apasa: () -> Unit) {
    val zile = t.data.numar - azi.numar
    Row(m.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = apasa).padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Patrat(if (zile <= 14 && !gata) Portocaliu else Pal, 64.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${t.data.zi}", fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold); Text(t.data.lunaScurta, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) } }
        Column(Modifier.weight(1f)) {
            Text(t.fel.titlu, fontWeight = FontWeight.SemiBold)
            Text(if (gata) "Făcut" else t.fel.detaliu + when { zile < 0 -> ". Termen trecut."; zile == 0 -> ". Azi."; zile == 1 -> ". Mâine."; zile <= 14 -> ". Peste $zile zile."; else -> "." }, color = if (gata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Icon(if (gata) Icons.Outlined.CheckCircle else Icons.Outlined.ChevronRight, null, tint = if (gata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun TermeneEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val t = d.termeneViitoare(e)
    var stare by rememberSaveable { mutableStateOf<String?>(null) }
    fun programeaza() { stare = Amintiri.programeaza(c, t.filter { !e.esteGata(it) }) }
    val permisiune = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { programeaza() }
    Ecran("Termene") {
        grup(subsol = "Apasă pe un termen ca să vezi ce ai de făcut, pas cu pas.") { for (x in t) RandTermen(x, d.azi, e.esteGata(x), Modifier.padding(horizontal = 12.dp)) { nav.du("termen/${x.cheie}") } }
        grup(subsol = "Facturi, numerar, cheltuieli, plafon TVA, închiderea activității: când, ce și unde.") { RandText("Cum fac?", Icons.AutoMirrored.Outlined.HelpOutline, sageata = true) { nav.du("cumfac") } }
        grup(subsol = stare ?: "Primești câte o notificare cu 7 zile și cu o zi înainte.") { RandText("Amintește-mi", Icons.Outlined.Notifications) { if (Build.VERSION.SDK_INT >= 33) permisiune.launch(Manifest.permission.POST_NOTIFICATIONS) else programeaza() } }
        item { Nota("Lista e pentru neplătitori de TVA, fără angajați. Termenul pentru e-Factura apare pe Acasă, dacă ești conectat la Oblio legat la SPV.") }
    }
}

/** Un termen, explicat: ce faci, unde, cu ce sume. */
@Composable fun GhidTermen(nav: NavHostController, cheie: String) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val t = remember(cheie) { d.termeneViitoare(e).firstOrNull { it.cheie == cheie } } ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val an = if (t.fel == Termen.Fel.inventar) t.data.an else t.data.an - 1
    val (la, ll) = t.lunaDeclarata
    val luna = "${Zi.luni[ll - 1]} $la"
    Ecran(t.fel.scurt, { nav.inapoi() }) {
        grup {
            Column(Modifier.padding(16.dp, 8.dp), Arrangement.spacedBy(6.dp)) {
                Text("Până pe ${t.data.text}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(when (t.fel) {
                    Termen.Fel.inventar -> "Scrii ce are activitatea ta la 31 decembrie: bani, bunuri, facturi neîncasate și neplătite. Semnezi documentul și îl păstrezi. Nu se trimite la ANAF."
                    Termen.Fel.evidentaFiscala -> "Un tabel cu totalul veniturilor și al cheltuielilor pe an. Aplicația îl face singură. Îl păstrezi, nu se trimite la ANAF."
                    Termen.Fel.d212 -> "Declari cât ai câștigat și plătești impozitul, CAS și CASS. Se depune gratuit, online, din contul tău SPV."
                    Termen.Fel.d301 -> "Declari și plătești TVA pentru serviciile cumpărate din străinătate în $luna."
                    Termen.Fel.d390 -> "Raportezi firmele din UE de la care ai cumpărat servicii în $luna. Nu plătești nimic pentru ea, merge împreună cu D301."
                    Termen.Fel.d204 -> "Declari venitul întreprinderii familiale și cum se împarte între membri."
                })
            }
            Comutator("Am făcut asta", e.esteGata(t)) { g -> erori.incearca { d.modifica { it.bifeaza(t, g) } } }
        }
        when (t.fel) {
            Termen.Fel.d212 -> e.taxe(an)?.let { x -> grup("Sumele tale, estimate") {
                RandSuma("Sănătate (CASS)", (x.cass + x.diferentaCASS).text); RandSuma("Pensie (CAS)", x.cas.text); RandSuma("Impozit pe venit", x.impozit.text); RandSuma("De plătit", "${x.total.text} lei", tare = true)
                RandText("Valorile pentru formular", Icons.Outlined.Description, sageata = true) { nav.du("declaratie/$an") }
            } }
            Termen.Fel.d301, Termen.Fel.d390 -> { val a = e.achizitiiExterne(la, ll, t.fel == Termen.Fel.d390); val baza = a.totalDe { it.suma }
                grup("Sumele tale, orientativ", "Calculate din ce ai plătit. În declarație treci suma de pe factură, la cursul BNR din ziua facturii, aceeași în D301 și în D390.") {
                    for (o in a) RandSuma(o.explicatie, o.suma.text, "${o.data.zi} ${o.data.lunaScurta}, ${o.document}")
                    RandSuma("Total cumpărat", baza.text, tare = true)
                    if (t.fel == Termen.Fel.d301) RandSuma("TVA de plătit, ${Praguri.cotaTVA}%", "${baza.procent(Praguri.cotaTVA).rotunjitLaLeu.text} lei", tare = true)
                } }
            Termen.Fel.inventar -> grup(subsol = "Durează câteva minute. Ai nevoie de extrasul de cont din 31 decembrie.") { RandText("Completează și fă PDF-ul", Icons.Outlined.EditNote, sageata = true) { nav.du("inventar/$an") } }
            Termen.Fel.evidentaFiscala -> grup("Registrul pe $an") {
                for (r in e.randuriEvidentaFiscala(an)) RandSuma(r.text, r.valoare.text, tare = r.total)
                RandText("Fă PDF-ul", Icons.Outlined.PictureAsPdf) { erori.incearca { Export.trimite(c, Export.evidentaFiscala(c, e, an, d.azi)) } }
            }
            Termen.Fel.d204 -> grup("Sumele tale") { RandSuma("Venitul net al întreprinderii", e.situatie(an).venitNet.text); RandSuma("Partea ta, ${e.cota}%", e.venitNetPropriu(an).text, tare = true) }
        }
        grup("Ce faci, pas cu pas") { Pasi(pasi(t.fel, e, an)) }
        val linkuri = when (t.fel) {
            Termen.Fel.inventar, Termen.Fel.evidentaFiscala -> emptyList()
            Termen.Fel.d212 -> listOf(CumFac.spv, LinkGhid("Plata pe ghiseul.ro", "https://www.ghiseul.ro"))
            Termen.Fel.d301 -> listOf(CumFac.formular("301"), CumFac.formular("700"), CumFac.spv); Termen.Fel.d390 -> listOf(CumFac.formular("390"), CumFac.spv); Termen.Fel.d204 -> listOf(CumFac.spv)
        }
        if (linkuri.isNotEmpty()) grup("Unde") { Linkuri(linkuri, erori) }
        when (t.fel) {
            Termen.Fel.d301, Termen.Fel.d390 -> item { Nota("Dacă furnizorul a pus deja TVA pe factură, obligația ta rămâne, după regula generală din ghidul ANAF. Trece-ți codul special în contul de client, ca următoarele facturi să vină fără TVA, și cere-i furnizorului să le corecteze pe cele vechi. Dacă nu acceptă, întreabă ANAF cum procedezi, înainte de termen.") }
            Termen.Fel.d212 -> item { Nota("Sumele sunt estimări. Formularul pentru $an se publică la începutul lui ${an + 1} și poate arăta puțin diferit.") }
            else -> Unit
        }
    }
}
@Composable private fun Linkuri(l: List<LinkGhid>, erori: Erori) { val c = LocalContext.current; for (x in l) RandText(x.titlu, Icons.Outlined.OpenInBrowser) { erori.incearca { Export.pagina(c, x.adresa) } } }

private fun pasi(f: Termen.Fel, e: Evidenta, an: Int): List<String> = when (f) {
    Termen.Fel.inventar -> listOf(
        "Pe 31 decembrie sau imediat după, descarcă extrasul de cont al activității și notează soldul.", "Notează banii în numerar ai activității, dacă ai.",
        "Fă lista bunurilor cumpărate pe activitate și încă folosite, de exemplu imprimanta sau telefonul. Bunurile personale nu intră.", "Notează facturile emise și neîncasate, apoi pe cele primite și neplătite.",
        "Completează sumele mai sus și fă PDF-ul. Conține decizia, procesul-verbal și Registrul-inventar.", "Printează-l, semnează-l și păstrează-l cu extrasul de cont, cel puțin 5 ani.")
    Termen.Fel.evidentaFiscala -> listOf("Verifică în Registru că ai trecut toate încasările și plățile din $an.", "Fă PDF-ul de mai sus, înainte să depui Declarația unică.", "Compară totalurile cu Declarația unică. Trebuie să fie aceleași.", "Păstrează-l pe hârtie sau electronic. Îl arăți doar dacă ți-l cere ANAF.")
    Termen.Fel.d212 -> listOfNotNull(
        "Dacă nu ai cont SPV, fă-l pe CNP, pe anaf.ro, la Spațiul Privat Virtual. Nu îl lăsa pe ultima zi.", "Intră în SPV și alege „Depunere declarație unică și alte formulare SPV-PF”.",
        "Alege venituri din activități independente${if (e.profil.regim == Regim.real) ", sistem real" else ", normă de venit"} și copiază valorile din „Valorile pentru formular”.",
        if (ReguliFiscale.pentru(an)?.let { e.salarii(an) >= it.salarii(6) } == true) "La CASS, bifează că ai avut venituri din salarii de cel puțin 6 salarii minime. Altfel ți se cere și completarea până la minim." else null,
        "Compară totalul calculat de formular cu cel din aplicație. Dacă diferă cu mai mult de câțiva lei, nu trimite până nu afli de ce.",
        "Trimite declarația, apoi descarcă recipisa din Mesaje. Declarația e depusă doar dacă recipisa nu are erori.", "Plătește suma până la termen, de exemplu pe ghiseul.ro, cu cardul, și păstrează dovada.")
    Termen.Fel.d301 -> listOf(
        "Ai nevoie de semnătură electronică înregistrată la ANAF. Dacă nu ai, o iei online de la un furnizor autorizat și o înregistrezi la ANAF, o singură dată.",
        "Pentru furnizori din UE îți trebuie codul special de TVA. Îl ceri prin formularul 700, art. 317. Nu te face plătitor de TVA. Pentru furnizori din afara UE folosești CUI-ul.",
        "Descarcă formularul 301 și deschide-l în Adobe Reader, pe calculator. În browser apare o pagină goală.",
        "Completează luna și, la secțiunea 4.1, fiecare factură: numărul, suma în valută, cursul și baza în lei. TVA iese ${Praguri.cotaTVA}%.",
        "Apasă pe validare, semnează PDF-ul și trimite-l prin SPV sau e-guvernare.ro.", "Descarcă recipisa și verifică să nu aibă erori.",
        "Plătește TVA în contul de TVA al administrației tale financiare, nu în contul unic. IBAN-ul e pe anaf.ro, la conturi de trezorerie.")
    Termen.Fel.d390 -> listOf("Depune-o odată cu D301, pentru aceeași lună, pe codul special de TVA.", "Descarcă formularul 390 și deschide-l în Adobe Reader.",
        "Adaugă fiecare furnizor din UE: țara, codul lui de TVA de pe factură și suma în lei, la tipul „S”, servicii cumpărate.", "Validează, semnează și trimite-o prin SPV sau e-guvernare.ro. Păstrează recipisa.")
    Termen.Fel.d204 -> listOf("O depune membrul desemnat, în numele întreprinderii familiale.", "Trece venitul net pe an și partea fiecărui membru, după acordul de constituire.", "Fiecare membru își declară apoi partea în Declarația unică.", "Pune procentul tău în Setări. Aplicația calculează apoi taxele doar pentru partea ta.")
}

@Composable fun CumFacEcran(nav: NavHostController) {
    val real = LocalDepozit.current.evidenta?.profil?.regim != Regim.norma
    var cauta by rememberSaveable { mutableStateOf("") }
    Ecran("Cum fac?", { nav.inapoi() }) {
        item { OutlinedTextField(cauta, { cauta = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp), placeholder = { Text("Caută, de exemplu factură") }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, trailingIcon = { if (cauta.isNotEmpty()) IconButton({ cauta = "" }) { Icon(Icons.Outlined.Close, "Șterge căutarea") } }) }
        val g = CumFac.grupe.map { it.titlu to it.subiecte.filter { x -> (real || !x.doarReal) && x.contine(cauta) } }.filter { it.second.isNotEmpty() }
        for ((t, s) in g) grup(t) { for (x in s) RandText(x.titlu, x.simbol, sageata = true) { nav.du("subiect/${x.id}") } }
        if (g.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt cuvânt, de exemplu factură sau TVA.") }
    }
}
@Composable fun SubiectEcran(nav: NavHostController, id: String) {
    val s = CumFac.subiect(id) ?: return
    val erori = rememberErori()
    Ecran(s.titlu, { nav.inapoi() }) {
        grup("Când") { Text(s.cand, Modifier.padding(16.dp, 8.dp)) }
        grup("Ce faci") { Pasi(s.pasi) }
        if (s.atentie != null) grup("Atenție") { Text(s.atentie, Modifier.padding(16.dp, 8.dp)) }
        if (s.linkuri.isNotEmpty()) grup("Unde") { Linkuri(s.linkuri, erori) }
        item { Nota("Sursa: ${s.sursa}.") }
    }
}

@Composable fun InventarEcran(nav: NavHostController, an: Int) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val i = remember { e.inventar(an) }
    fun t(b: Bani) = if (b > Bani.zero) b.text else ""
    var banca by rememberSaveable { mutableStateOf(t(i.banca)) }
    var numerar by rememberSaveable { mutableStateOf(t(i.numerar)) }
    var creante by rememberSaveable { mutableStateOf(t(i.creante)) }
    var datorii by rememberSaveable { mutableStateOf(t(i.datorii)) }
    val bunuri = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver({ it.flatMap { (a, b) -> listOf(a, b) } }, { l -> l.chunked(2).map { it[0] to it[1] }.toMutableStateList() })) { i.bunuri.map { it.nume to t(it.valoare) }.toMutableStateList() }
    Ecran("Inventar $an", { nav.inapoi() }) {
        val sold = e.soldDinRegistru(Zi(an, 12, 31))
        grup("Bani la 31 decembrie $an", "Din registru ies ${sold.banca.text} lei în bancă și ${sold.numerar.text} lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală.") { CampBani("Sold în bancă, lei", banca) { banca = it }; CampBani("Numerar, lei", numerar) { numerar = it } }
        grup("Facturi nerezolvate", "De încasat: emise și neplătite de clienți. De plătit: primite și neachitate de tine.") { CampBani("De încasat, lei", creante) { creante = it }; CampBani("De plătit, lei", datorii) { datorii = it } }
        grup("Bunuri folosite în activitate", "Cele de peste 5.000 lei, trecute la Echipament, apar singure în document.") {
            bunuri.forEachIndexed { k, (n, v) -> key(k) {
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { CampText("Ce este, de exemplu imprimantă", n) { bunuri[k] = it to v } }; IconButton({ bunuri.removeAt(k) }) { Icon(Icons.Outlined.Delete, "Șterge bunul") } }
                CampBani("Valoare, lei", v) { bunuri[k] = n to it }
            } }
            RandText("Adaugă un bun", Icons.Outlined.Add) { bunuri += "" to "" }
        }
        item { ButonMare("Salvează și fă PDF-ul") { erori.incearca {
            fun b(s: String) = if (s.isEmpty()) Bani.zero else Bani.citeste(s) ?: throw EroareCuMesaj("Suma „$s” nu este scrisă corect.")
            d.modifica { it.cuInventar(Inventar(b(banca), b(numerar), b(creante), b(datorii), bunuri.filter { x -> x.first.isNotBlank() }.mapIndexed { k, (n, v) -> Inventar.Bun(k + 1, n.trim(), b(v)) }), an) }
            Export.trimite(c, Export.inventar(c, d.evidenta!!, an))
        } } }
    }
}
