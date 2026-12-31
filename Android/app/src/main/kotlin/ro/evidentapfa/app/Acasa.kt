package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

@Composable fun Acasa(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val s = e.situatie(d.an)
    val t = e.taxe(d.an)
    val c = LocalContext.current
    BaraDeSusAlba()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 96.dp), Arrangement.spacedBy(20.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Cobalt).statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${e.nume}, ${d.an}", Modifier.weight(1f).semantics { heading() }, Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton({ nav.du("setari") }) { Icon(Icons.Outlined.Settings, "Setări", tint = Color.White) }
            }
            if (e.profil.regim == Regim.real) {
                val taxe = t?.total ?: Bani.zero
                val ramas = s.venitNet - taxe
                Banda(ramas, if (ramas < Bani.zero) "minus după taxe" else "îți rămân după taxe", 64, Cobalt, Color.White, 190.dp)
                Banda(taxe, "pui deoparte pentru taxe", 42, Portocaliu, Cerneala, 124.dp)
                Banda(s.cheltuieliDeductibile, "cheltuieli deductibile", 30, Pal, Cerneala, 92.dp)
                Banda(s.venitBrut, "încasați de firmă în ${d.an}", 42, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, 124.dp)
            } else {
                // Curs mediu estimat, până când BNR publică media anului.
                val parte = s.venitBrut.valoare.toFloat() / Bani.lei(130_000).valoare
                Banda(s.venitBrut, "încasați în ${d.an}", 60, Cobalt, Color.White, 170.dp)
                Column(Modifier.background(Cobalt).padding(20.dp), Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator({ parte.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(10.dp), Portocaliu, Color.White.copy(alpha = .25f))
                    Text("${Math.round(parte * 100)}% din plafonul de 25.000 euro, la un curs estimat de 5,20. Peste el treci la sistem real anul următor.", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text(e.textIncasari(d.an), Modifier.padding(horizontal = 20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        if (e.profil.regim == Regim.real) Unit
        else if (t != null) RandSuma("Taxe pe an, estimate", "${t.total.text} lei", tare = true)
        else Nota("Adaugă norma pe ${d.an} din Setări ca să vezi taxele.")

        d.cont.stare?.let { x -> Abonare.anunt(d.cont.abonare!!, x.anual, x.seOpreste, ramas(if (d.cont.abonare == StareAbonament.proba) x.seTaxeaza else x.accesPana), candva(x.seTaxeaza)) }?.let { (t, s) -> Anunt(t, s, Icons.Outlined.HourglassTop) { nav.du("abonament") } }
        Actualizare.pagina?.let { u -> Anunt("Există o versiune nouă", "Descarc-o și instaleaz-o peste aceasta. Datele rămân.", Icons.Outlined.SystemUpdate) { runCatching { Export.pagina(c, u) } } }
        d.noiOblio?.let { i -> Anunt(if (i.noi.size == 1) "O încasare nouă în Oblio" else "Încasări noi în Oblio: ${i.noi.size}", "${i.noi.totalDe { it.suma }.text} lei. Verifică și adaugă.", Icons.Outlined.Download) { nav.du("oblio") } }
        if (d.facturi == null && d.facturare?.gata != true) { if (d.cont.areFacturare) Anunt("Facturile tale", "Fă facturi cu seria, sigla și culoarea ta.", Icons.Outlined.Description) { nav.du("facturi") } }
        else {
            val l = d.deIncasat
            val x = l.filter { it.dinRegistru == null }.maxByOrNull { it.intarziere(d.azi) }?.takeIf { it.intarziere(d.azi) > 0 }
            Anunt(if (l.isEmpty()) "Facturile tale" else "De încasat: ${FacturaDeIncasat.totalLei(l).text} lei", if (x != null) "${x.client} întârzie ${zile(x.intarziere(d.azi))}" else if (l.isEmpty()) "Toate sunt plătite. Emite una nouă." else if (l.size == 1) "O factură neplătită încă" else "${l.size} facturi neplătite încă", Icons.Outlined.Description) { nav.du("facturi") }
        }
        DeFacut(nav, e)
        Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) {
            Titlu("Urmează")
            for (x in d.termeneViitoare(e).filter { it.fel != Termen.Fel.evidentaFiscala && !e.esteGata(it) }.take(2)) RandTermen(x, d.azi, false) { nav.du("termen/${x.cheie}") }
        }
    }
}
fun Depozit.termeneViitoare(e: Evidenta) = (e.termene(azi.an - 1) + e.termene(azi.an)).filter { it.data >= azi }.sortedBy { it.data }

@Composable private fun Titlu(t: String) = Text(t, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
@Composable private fun Banda(b: Bani, l: String, marime: Int, fond: Color, text: Color, h: Dp) = Column(Modifier.fillMaxWidth().background(fond).heightIn(min = h).padding(20.dp, 14.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp, Alignment.Bottom)) {
    SumaMare(b, marime, text); Text(l, color = text, fontWeight = FontWeight.Medium)
}
@Composable private fun Anunt(t: String, s: String, i: ImageVector, f: () -> Unit) = Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Pal).clickable(onClick = f).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(i, null, tint = Cerneala)
    Column(Modifier.weight(1f)) { Text(t, color = Cerneala, fontWeight = FontWeight.SemiBold); Text(s, color = Cerneala, style = MaterialTheme.typography.bodyMedium) }
    Icon(Icons.Outlined.ChevronRight, null, tint = Cerneala)
}

/** Ce are de făcut utilizatorul acum, dedus din datele lui. */
@Composable private fun DeFacut(nav: NavHostController, e: Evidenta) {
    val d = LocalDepozit.current
    val azi = d.azi
    val faraFactura = e.registru.operatiuni.count { it.cereFactura && !e.registru.esteStornata(it.id) && d.document(it.id) == null }
    val luna = if (azi.zi >= 5) e.lunaDeInchis(azi) else null
    val brut = e.situatie(azi.an).venitBrut
    val tva = brut >= Praguri.tva.procent(80)
    if (d.netrimise.isEmpty() && faraFactura == 0 && luna == null && !tva) return
    @Composable fun rand(id: String, t: String, s: String, i: ImageVector, urgent: Boolean, ruta: String = "subiect/$id") = Row(Modifier.clip(RoundedCornerShape(16.dp)).clickable { nav.du(ruta) }.padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Patrat(if (urgent) Portocaliu else Pal, 48.dp) { Icon(i, null) }
        Column(Modifier.weight(1f)) { Text(t, fontWeight = FontWeight.SemiBold); Text(s, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp)) {
        Titlu("De făcut")
        d.netrimise.firstOrNull()?.let { f ->
            rand("efactura", if (d.netrimise.size == 1) "Trimite factura ${f.document} în e-Factura" else "Trimite ${d.netrimise.size} facturi în e-Factura",
                (if (f.termen < azi) "Termenul a trecut pe " else "Până pe ") + "${f.termen.zi} ${f.termen.numeLuna}", Icons.AutoMirrored.Outlined.Send, f.termen.numar - azi.numar <= 2, if (d.netrimise.size > 1) "facturi" else if (f.id.startsWith("tc-")) "doc/${f.id.removePrefix("tc-")}" else "factura/${f.id}")
        }
        if (tva) rand("tva", if (brut >= Praguri.tva) "Ai trecut de plafonul de TVA" else "Te apropii de plafonul de TVA", "${brut.lei} din ${Praguri.tva.lei} lei", Icons.Outlined.Speed, brut >= Praguri.tva)
        if (faraFactura > 0) rand("cheltuieli", if (faraFactura == 1) "O plată nu are factură" else "Plăți fără factură: $faraFactura", "Vezi care sunt. Fără factură nu sunt cheltuială.", Icons.AutoMirrored.Outlined.NoteAdd, false, "plati")
        if (luna != null) rand("lunar", "Închide luna ${Zi.luni[luna.second - 1]}", "După ce ai verificat-o, din Registru", Icons.Outlined.Lock, false)
    }
}
