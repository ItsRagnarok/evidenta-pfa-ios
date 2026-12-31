package ro.evidentapfa.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

@Composable fun TaxeEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val s = e.situatie(d.an)
    val t = e.taxe(d.an)
    val r = ReguliFiscale.pentru(d.an)
    var ani by remember { mutableStateOf(false) }
    Ecran("Taxe", actiuni = {
        TextButton({ ani = true }) { Text("${d.an}"); Icon(Icons.Outlined.ArrowDropDown, "Alege anul") }
        DropdownMenu(ani, { ani = false }) { for (a in listOf(d.azi.an - 1, d.azi.an)) DropdownMenuItem({ Text("$a") }, { d.an = a; ani = false }) }
    }, locJos = 96.dp) {
        if (t == null || r == null) { item { if (r == null) Gol(Icons.Outlined.Percent, "Nu avem regulile pentru ${d.an}", "Actualizează aplicația când apar.") else Gol(Icons.Outlined.Percent, "Lipsește norma pe ${d.an}", "Adaug-o din Acasă, Setări.") }; return@Ecran }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Portocaliu).padding(18.dp), Arrangement.spacedBy(4.dp)) {
                Text("Taxe estimate pe ${d.an}", color = Cerneala, fontWeight = FontWeight.SemiBold); SumaMare(t.total, 50, Cerneala)
                Text("de plătit până pe ${Zi(d.an + 1, 5, 25).mutatInZiLucratoare.text}", color = Cerneala)
            }
        }
        if (e.profil.regim == Regim.real) grup("Din ce se calculează") {
            RandSuma("Venit încasat", s.venitBrut.text); RandSuma("Cheltuieli scăzute", s.cheltuieliDeductibile.text); RandSuma("Venit net", s.venitNet.text, tare = true)
            if (e.cota < 100) RandSuma("Partea ta, ${e.cota}%", e.venitNetPropriu(d.an).text, tare = true)
            if (s.platiNescazute > Bani.zero) RandSuma("Plăți care nu se scad", s.platiNescazute.text, "Vezi motivul la fiecare plată, în Registru")
        }
        grup("Ce plătești") {
            RandSuma("Pensie (CAS)", t.cas.text, if (t.cas > Bani.zero) "25% din ${if (t.bazaCAS == r.salarii(24)) 24 else 12} salarii minime, ${t.bazaCAS.lei} lei" else if (e.persoana.pensionar || e.persoana.sistemPropriuDePensii) "Nu datorezi CAS" else "Nu datorezi sub ${r.salarii(12).lei} lei")
            RandSuma("Sănătate (CASS)", t.cass.text, "10% din ${t.bazaCASS.text} lei")
            if (t.diferentaCASS > Bani.zero) {
                RandSuma("Diferență până la CASS minimă", t.diferentaCASS.text, "Sănătatea are un minim de ${r.salarii(6).procent(10).text} lei pe an")
                RandText("Ai avut și salariu în ${d.an}?", Icons.Outlined.Work, sageata = true) { nav.du("setari") }
            } else if (t.bazaCASS < r.salarii(6) && e.salarii(d.an) >= r.salarii(6)) RandSuma("Completare la CASS minimă", "0,00", "Nu o datorezi: ai avut salarii de circa ${e.salarii(d.an).lei} lei")
            if (t.pierdereFolosita > Bani.zero) RandSuma("Pierdere scăzută din anii trecuți", t.pierdereFolosita.text)
            RandSuma("Impozit pe venit", t.impozit.text, "10% din ${t.venitImpozabil.text} lei" + if (e.profil.regim == Regim.real) ", după CAS și CASS" else "")
        }
        grup { RandText("Declarația unică", Icons.Outlined.Description, "Valorile de copiat în formularul ANAF", sageata = true) { nav.du("declaratie/${d.an}") } }
        val p = s.venitBrut.valoare.toFloat() / Praguri.tva.valoare
        grup(subsol = "Fiecare taxă e rotunjită la leu. Estimare după regulile din ${d.an}${if (r.provizorii) ", încă provizorii" else ""}. Verifică înainte să depui.") {
            for (x in e.praguriTaxe(d.an)) { RandSuma(x.titlu, x.procent, x.detaliu); LinearProgressIndicator({ x.parte.toFloat() }, Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp), if (x.parte > .8 && x.parte < 1) Portocaliu else MaterialTheme.colorScheme.primary) }
            RandSuma("Prag TVA", "${Math.round(p * 100)}%", "${s.venitBrut.lei} din ${Praguri.tva.lei} lei, după încasări")
            LinearProgressIndicator({ p.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(16.dp, 4.dp, 16.dp, 12.dp), if (p > .8f) Portocaliu else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable fun DeclaratieEcran(nav: NavHostController, an: Int) {
    val d = LocalDepozit.current
    val c = LocalContext.current
    val e = d.evidenta ?: return
    val t = e.taxe(an) ?: return
    val s = e.situatie(an)
    val real = e.profil.regim == Regim.real
    val erori = rememberErori()
    @Composable fun rand(l: String, b: Bani) = RandSuma(l, b.lei, simbol = Icons.Outlined.ContentCopy) {
        (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(l, "${b.rotunjitLaLeu.valoare / 100}"))
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(c, "$l: copiat", Toast.LENGTH_SHORT).show()
    }
    Ecran("Declarația unică", { nav.inapoi() }) {
        if (real) grup("Venit din activitate") { rand("Venit brut", s.venitBrut); rand("Cheltuieli deductibile", s.cheltuieliDeductibile); rand(if (s.venitNet < Bani.zero) "Pierdere" else "Venit net", s.venitNet.abs) }
        grup("Contribuții și impozit") {
            rand("Bază CAS", t.bazaCAS); rand("CAS", t.cas); rand("Bază CASS", t.bazaCASS); rand("CASS", t.cass)
            if (t.diferentaCASS > Bani.zero) rand("Diferență CASS", t.diferentaCASS)
            if (t.pierdereFolosita > Bani.zero) rand("Pierdere reportată", t.pierdereFolosita)
            rand(if (real) "Venit impozabil" else "Normă ajustată", t.venitImpozabil); rand("Impozit", t.impozit)
        }
        grup(subsol = "Apasă pe o valoare ca să o copiezi. Denumirile pot fi altele în formularul pentru $an. Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe. Verifică înainte să depui.") {
            RandText("Deschide SPV", Icons.Outlined.OpenInBrowser) { erori.incearca { Export.pagina(c, CumFac.spv.adresa) } }
        }
    }
}
