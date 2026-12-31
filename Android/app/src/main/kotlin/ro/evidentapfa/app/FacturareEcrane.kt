package ro.evidentapfa.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import ro.evidentapfa.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private fun cheieNoua() = UUID.randomUUID().toString()
private fun ziuaDin(iso: String?) = iso?.let(Zi::iso)?.text.orEmpty()
private fun pretScris(b: Long) = if (b == 0L) "" else Bani(b).text
fun corp(vararg c: Pair<String, String>) = buildJsonObject { for ((k, v) in c) put(k, v) }.toString()
private val CIFRE = KeyboardOptions(keyboardType = KeyboardType.Number); private val ZECIMALE = KeyboardOptions(keyboardType = KeyboardType.Decimal); private val EMAIL = KeyboardOptions(keyboardType = KeyboardType.Email)
fun Context.spune(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
private suspend fun fisier(c: Context, nume: String, b: ByteArray) = withContext(Dispatchers.IO) { File(File(c.cacheDir, "exporturi").apply { mkdirs() }, nume).apply { writeBytes(b) } }
private suspend fun Depozit.clientii() = Json.parseToJsonElement(cont.api("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }
/** O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă. */
@Composable fun PrimitaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); var f by remember { mutableStateOf<FacturaPrimita?>(null) }
    suspend fun pune(stare: String) { f = FacturaPrimita.dinJson(d.cont.api("POST", "/primite/$id", corp("stare" to stare))) }
    fun trece(x: FacturaPrimita, o: Operatiune?) { if (!d.cont.acces) nav.du("abonament") else l.fa {
        val b = d.cont.fisier("GET", "/primite/$id/pdf")
        // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
        if (o != null && d.evidenta?.registru?.sePoateModifica(o.id) != true) { d.salveazaDocument(b, o.id); pune("folosita"); context.spune("Factura e atașată plății") } else { d.dinPrimita = Triple(x, b, o?.id ?: 0); nav.navigate("adauga/${o?.id ?: 0}") }
    } }
    // Plata poate fi salvată fără ca semnul să fi ajuns la server; atunci îl punem acum.
    LaunchedEffect(id) { l.fa { val y = FacturaPrimita.dinJson(d.cont.api("GET", "/primite/$id")); f = y; if (y.stare == "noua" && d.evidenta?.registru?.let(y::inRegistru) != null) pune("folosita") } }
    Ecran("Factură primită", { if (!l.merge) nav.inapoi() }) {
        val x = f ?: run { item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { if (l.merge) CircularProgressIndicator() } }; return@Ecran }
        val r = d.evidenta?.registru; val trecuta = r?.let(x::inRegistru)
        item { Total(x.suma, "${x.nume}. ${x.eticheta(d.azi, trecuta != null)}") }
        grup {
            RandSuma("Număr", x.numar); Fir("Emisă", ziuaDin(x.emisa)); x.scadenta?.let { Fir("De plătit până la", ziuaDin(it)) }
            if (x.seCheltuie && x.plata.valoare != x.total) RandSuma("De plătit acum", x.plata.text, "Fără avansul plătit deja", tare = true)
            if (x.furnizor.cui.isNotEmpty()) Fir("CUI", x.furnizor.cui); if (x.furnizor.adresa.isNotEmpty()) Fir("Adresa", x.furnizor.adresa)
        }
        if (trecuta != null) grup("E la cheltuieli", "Dacă o plătești în rate, treci și plata următoare.") {
            RandText(trecuta.explicatie, Icons.Outlined.CheckCircle, "${trecuta.data.text}, ${trecuta.suma.text} lei", sageata = r.sePoateModifica(trecuta.id)) { if (r.sePoateModifica(trecuta.id)) nav.du("adauga/${trecuta.id}") }
            RandText("Trece încă o plată", Icons.Outlined.Add, activ = !l.merge) { trece(x, null) }
        } else if (x.stare == "noua" && x.seCheltuie) {
            val p = r?.let { x.platiPotrivite(it) { y -> d.document(y) != null || d.cont.areDocument(y) } }.orEmpty()
            if (p.isNotEmpty()) grup("Ai plătit-o deja?", "Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea.") { for (o in p) RandText(o.explicatie, Icons.Outlined.AttachFile, "${o.data.text}, ${o.suma.text} lei", activ = !l.merge) { trece(x, o) } }
            item { ButonMare(if (p.isEmpty()) "Trece la cheltuieli" else "Trece ca plată nouă") { trece(x, null) } }
            item { Text("Devine cheltuială în ziua în care o plătești, nu când o primești.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        }
        x.lamurire?.let { t -> item { Text(t, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) } }
        if (x.linii.isNotEmpty()) grup("Ce ai cumpărat", if (x.tva != 0L) "Din total, TVA ${Bani(x.tva).text}. Nu îl deduci, deci intră tot la cheltuieli." else null) { for (y in x.linii) RandSuma(y.nume.ifEmpty { "Fără denumire" }, Bani(y.valoare ?: 0).text, "${Cantitate.text(y.cant)} ${y.um} × ${Bani(y.pret).text}".replace("  ", " ")) }
        grup("Documentul", x.pana?.let { "Se păstrează până pe ${ziuaDin(it)}." }) {
            if (x.tip != "necitita") RandText("Vezi sau trimite PDF-ul", Icons.Outlined.PictureAsPdf, activ = !l.merge) { l.fa { Export.deschide(context, fisier(context, "Primita-$id.pdf", d.cont.fisier("GET", "/primite/$id/pdf"))) } }
            if (!x.original) RandText("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.", Icons.Outlined.Info)
            else RandText("Originalul cu sigiliul ANAF", Icons.Outlined.VerifiedUser, activ = !l.merge) { l.fa { Export.trimite(context, fisier(context, "Primita-$id-ANAF.zip", d.cont.fisier("GET", "/primite/$id/arhiva"))) } }
        }
        if (trecuta == null) grup {
            if (x.stare == "folosita") RandText("Nu e la cheltuieli, pune-o la noi", Icons.AutoMirrored.Outlined.Undo, activ = !l.merge) { l.fa { pune("noua") } }
            else if (x.stare == "ascunsa") RandText("Arată din nou în listă", Icons.Outlined.Visibility, activ = !l.merge) { l.fa { pune("noua") } }
            else RandText("Ascunde din listă", Icons.Outlined.VisibilityOff, "Dacă nu e pentru activitatea ta", activ = !l.merge) { l.fa { pune("ascunsa") } }
        }
    }
}
private suspend fun Depozit.laAnaf(cui: String) = ParteFactura.dinJson(cont.api("POST", "/facturare/cauta", corp("cui" to cui.uppercase().removePrefix("RO").trim())))
/** Întreabă înainte să plece dintr-un ecran cu date nesalvate. */
@Composable private fun iesire(nav: NavHostController, schimbat: Boolean): () -> Unit {
    var intreaba by remember { mutableStateOf(false) }; BackHandler(schimbat && !intreaba) { intreaba = true }
    if (intreaba) Confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele", renunta = { intreaba = false }) { nav.popBackStack() }
    return { if (schimbat) intreaba = true else nav.inapoi() }
}
@Composable private fun Total(titlu: String, detaliu: String) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cobalt).padding(20.dp), Arrangement.spacedBy(4.dp)) { Text(titlu, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text(detaliu, color = Color.White) }
private class Intrebare(val titlu: String, val text: String, val buton: String, val periculos: Boolean = true, val da: () -> Unit)
@Composable private fun Intreaba(x: MutableState<Intrebare?>) { x.value?.let { i -> Confirma(i.titlu, i.text, i.buton, i.periculos, renunta = { x.value = null }) { i.da() } } }

/** Un document emis: se vede, se trimite, se încasează sau se stornează. Nu se modifică. */
@Composable fun DocumentEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var date by remember { mutableStateOf<Pair<DocumentFactura, DetaliiFactura>?>(null) }
    var catre by remember { mutableStateOf("") }; var data by remember { mutableStateOf(d.azi) }; var suma by remember { mutableStateOf("") }; var lei by remember { mutableStateOf("") }; var mod by remember { mutableStateOf(Mod.banca) }; var chitanta by remember { mutableStateOf(true) }; var cheie by remember { mutableStateOf(cheieNoua()) }
    fun pune(j: String) { val x = DetaliiFactura.dinJson(j); date = x; catre = x.first.trimisa?.catre ?: x.second.continut.client.email; suma = Bani(x.first.rest).text; lei = ""; cheie = cheieNoua(); data = d.facturare?.ziua(d.azi) ?: d.azi }
    suspend fun ia() { if (d.facturare == null) d.iaFacturare(); pune(d.cont.api("GET", "/facturi/$id")) }
    LaunchedEffect(id) { l.fa { ia() } }
    // Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori. Ce a scris omul rămâne.
    val inLucru = date?.first?.anaf in setOf("trimite", "prelucrare"); val dupa = rememberCoroutineScope()
    LaunchedEffect(inLucru) { if (inLucru) repeat(8) { kotlinx.coroutines.delay(16_000); if (!l.merge) try { val j = d.cont.api("GET", "/facturi/$id"); if (!l.merge) { val x = DetaliiFactura.dinJson(j); if (x.first.anaf == "ok") dupa.launch { try { d.reiaProprii() } catch (_: java.io.IOException) { } }; date = x } } catch (_: java.io.IOException) { } } }
    Intreaba(intreaba)
    Ecran(date?.first?.let { "${it.numeTip} ${it.document}" } ?: "Factură", { if (!l.merge) nav.inapoi() }) {
        val (f, x) = date ?: run { item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { if (l.merge) CircularProgressIndicator() } }; return@Ecran }
        val valuta = if (f.moneda == "RON") "lei" else f.moneda
        item { Total(f.suma, listOfNotNull(f.client, f.eticheta(d.azi)).joinToString(". ")) }
        grup {
            Fir("Emisă", ziuaDin(f.emisa)); if (f.tip == "factura" && f.stare !in setOf("platita", "stornata")) f.scadenta?.let { Fir("De plătit până la", ziuaDin(it)) }
            if (f.tip == "factura" && f.rest in 1 until f.total) Fir("Rest de plată", "${Bani(f.rest).text} $valuta")
            x.continut.totalLei?.let { Fir("În lei, la cursul BNR ${x.continut.curs}", "${Bani(it).text} lei") }; x.continut.pentru?.let { Fir("Pentru", it) }; x.continut.referinta?.let { Fir("Stornează", it) }
            for (y in x.continut.linii) RandSuma(y.nume, y.suma.text, "${Cantitate.text(y.cant)} ${y.um} × ${Bani(y.pret).text}")
            x.stornata?.let { y -> RandText("Vezi factura de storno", Icons.AutoMirrored.Outlined.Undo, sageata = true) { nav.du("doc/$y") } }; x.facturata?.let { y -> RandText("Vezi factura făcută din ea", Icons.Outlined.Description, sageata = true) { nav.du("doc/$y") } }
        }
        if (f.tip == "proforma" && f.stare != "facturata") item { ButonMare("Fă factura") { nav.du(if (d.cont.acces) "docnou/$id" else "abonament") } }
        grup("Trimite", f.trimisa?.let { "Trimisă pe ${ziua(it.la)} la ${it.catre}." }) {
            RandText("Deschide PDF", Icons.Outlined.PictureAsPdf, activ = !l.merge) { l.fa { Export.deschide(context, fisier(context, "${f.serie}-${f.numar}.pdf", d.cont.fisier("GET", "/facturi/$id/pdf"))) } }
            RandText("Trimite pe WhatsApp sau altundeva", Icons.Outlined.Share, activ = !l.merge) { l.fa { Export.trimite(context, fisier(context, "${f.serie}-${f.numar}.pdf", d.cont.fisier("GET", "/facturi/$id/pdf"))) } }
            if (d.facturare?.trimite == true) { CampText("Emailul clientului", catre, EMAIL) { catre = it }; RandText(if (f.trimisa == null) "Trimite pe email" else "Trimite din nou pe email", Icons.AutoMirrored.Outlined.Send, activ = '@' in catre && !l.merge) { l.fa { val a = catre.trim(); pune(d.cont.api("POST", "/facturi/$id/trimite", corp("catre" to a))); context.spune("Emailul a plecat la $a") } } }
        }
        if (f.tip == "factura" && f.rest > 0) {
            val r = d.deIncasat.firstOrNull { it.id == "tc-$id" }?.dinRegistru; val inLei = f.moneda == "RON"
            if (r != null) { item { Nota("Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru. Mai trebuie trecută pe factură.") }; item { ButonMare("Trece plata pe factură", lucreaza = l.merge) { l.fa { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document)))?.let { throw EroareCuMesaj(it) }; ia() } } } }
            else {
                grup("A fost plătită", if (inLei) "Intră în registru ca venit." else "În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.") {
                    CampData("Data plății", data, d.azi) { data = it }; CampBani("Suma, $valuta", suma) { suma = it }; if (!inLei) CampBani("Suma în lei", lei) { lei = it }
                    Box(Modifier.padding(18.dp, 10.dp)) { Segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { mod = it } }; if (mod == Mod.numerar && inLei) Comutator("Fă și chitanța", chitanta) { chitanta = it }
                }
                item { ButonMare("Trece încasarea", lucreaza = l.merge) { if (!d.cont.acces) nav.du("abonament") else l.fa {
                    val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită."); if (s.valoare > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${Bani(f.rest).text}.")
                    val b = if (inLei) s else Bani.citeste(lei)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie și suma în lei.")
                    // Întâi pe factură: aceeași plată trimisă din nou rămâne una singură, deci o reluare nu încurcă nimic.
                    val c = mod == Mod.numerar && inLei && chitanta
                    withContext(NonCancellable) {
                        if (c) d.cont.api("POST", "/facturi/$id/chitanta", buildJsonObject { put("suma", s.valoare); put("emisa", data.iso); put("cheie", cheie) }.toString())
                        else d.cont.api("POST", "/facturi/$id/incasare", buildJsonObject { put("data", data.iso); put("suma", s.valoare); put("tip", if (mod == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", f.document) }.toString())
                        d.modifica { it.incasare(data, f.document, f.client, b, mod).first }
                    }
                    context.spune(if (c) "Chitanța e gata, iar încasarea e în registru" else "Încasarea e în registru"); ia(); d.reiaProprii()
                } } }
            }
        }
        if (x.incasari.isNotEmpty()) grup("Plăți primite") { x.incasari.forEachIndexed { i, y -> RandSuma(ziuaDin(y.data), Bani(y.suma).text, if (y.chitanta != null) "Chitanța ${y.document}" else if (y.tip == "Ordin de plata") "Prin bancă" else "Numerar", simbol = if (y.chitanta != null) Icons.Outlined.ChevronRight else Icons.Outlined.Delete) {
            if (y.chitanta != null) nav.du("doc/${y.chitanta}") else intreaba.value = Intrebare("Scoți plata de pe factură?", "Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.", "Scoate plata") { l.fa { pune(d.cont.api("DELETE", "/facturi/$id/incasare?i=$i")); d.reiaProprii() } }
        } } }
        if (f.tip in setOf("factura", "storno")) grup("e-Factura", x.lipsaXml ?: f.explicatieAnaf ?: if (d.facturare?.anaf?.legat == true) "Termenul e de 5 zile lucrătoare de la emitere." else "Fișierul se încarcă în Spațiul Privat Virtual, la RO e-Factura, în cel mult 5 zile lucrătoare de la emitere.") {
            f.stareAnaf?.let { RandSuma("Stare", it) }
            if (f.sePoateTrimite && d.facturare?.anaf?.legat == true && x.lipsaXml == null) RandText(if (f.anaf == null) "Trimite în SPV" else "Trimite din nou în SPV", Icons.AutoMirrored.Outlined.Send, activ = !l.merge) { l.fa { try { date = DetaliiFactura.dinJson(d.cont.api("POST", "/facturi/$id/anaf")) } catch (e: Cont.Refuz) { try { d.iaFacturare(); date = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$id")) } catch (_: java.io.IOException) { }; throw e }; d.reiaProprii() } }
            if (f.anaf in setOf("trimite", "prelucrare")) RandText("Verifică acum", Icons.Outlined.Refresh, activ = !l.merge) { l.fa { date = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$id")); d.reiaProprii() } }
            if (f.anaf == "ok") RandText("Factura cu sigiliul ANAF", Icons.Outlined.VerifiedUser, activ = !l.merge) { l.fa { Export.trimite(context, fisier(context, "${f.serie}-${f.numar}-ANAF.zip", d.cont.fisier("GET", "/facturi/$id/sigiliu"))) } }
            RandText("Fișierul pentru ANAF", Icons.Outlined.Download, activ = x.lipsaXml == null && !l.merge) { l.fa { Export.trimite(context, fisier(context, "${f.serie}-${f.numar}.xml", d.cont.fisier("GET", "/facturi/$id/xml"))) } }; f.spv?.takeIf { f.sePoateBifa }?.let { a -> Comutator(if (f.anafManual) "E la ANAF, am verificat în SPV" else "Am încărcat-o la ANAF", a) { v -> l.fa { pune(d.cont.api("POST", "/facturi/$id/spv", buildJsonObject { put("da", v) }.toString())); d.reiaProprii() } } } }
        if (f.tip == "factura" && f.stare != "stornata") grup(null, "O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.") { RandText("Stornează factura", Icons.AutoMirrored.Outlined.Undo, rosu = true, activ = !l.merge) { intreaba.value = Intrebare("Stornezi ${f.document}?", "Se emite o factură cu aceeași sumă, cu minus. " + if (x.incasari.isNotEmpty()) "Dacă dai banii înapoi, treci plata și în registru." else "Nu mai apare la de încasat.", "Stornează") { l.fa { val y = DetaliiFactura.dinJson(d.cont.api("POST", "/facturi/$id/storno", "{}")).first; d.reiaProprii(); context.spune("${y.document} e emisă"); nav.navigate("doc/${y.id}") { popUpTo("facturi") } } } } }
    }
}

private class LinieScrisa(nume: String = "", um: String = "buc", cant: String = "1", pret: String = "", produs: String? = null) {
    var nume by mutableStateOf(nume); var um by mutableStateOf(um); var cant by mutableStateOf(cant); var pret by mutableStateOf(pret); var produs by mutableStateOf(produs)
    val linie get() = LinieFactura(nume, um.ifBlank { "buc" }, Cantitate.citeste(cant) ?: 0, Bani.citeste(pret)?.valoare ?: 0, produs)
}
@Composable fun DocumentNouEcran(nav: NavHostController, dinProforma: String?) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var gata by remember { mutableStateOf(false) }; var clienti by remember { mutableStateOf(emptyList<ParteFactura>()) }; var produse by remember { mutableStateOf(emptyList<ProdusFacturare>()) }
    var tip by remember { mutableStateOf("factura") }; var client by remember { mutableStateOf(ParteFactura()) }; var ales by remember { mutableStateOf(false) }; var cautat by remember { mutableStateOf("") }; val linii = remember { mutableStateListOf(LinieScrisa()) }
    /** Clientul ales nu are adresa întreagă: rămân la vedere câmpurile, până alege altul. */ var completeaza by remember { mutableStateOf(false) }
    fun alege(y: ParteFactura) { val x = y.cuJudetBun(); client = x; ales = true; completeaza = x.lipsaAdresei != null }
    var emisa by remember { mutableStateOf(d.azi) }; var scadenta by remember { mutableStateOf(d.azi) }; var serie by remember { mutableStateOf<String?>(null) }; var moneda by remember { mutableStateOf("RON") }; var curs by remember { mutableStateOf("") }; var cereCurs by remember { mutableStateOf(false) }; var mentiuni by remember { mutableStateOf("") }; var model by remember { mutableStateOf("") }; val cheie = remember { cheieNoua() }
    LaunchedEffect(Unit) { l.fa {
        d.iaFacturare(); val f = d.facturare!!; if (!f.gata) { nav.navigate("facturare") { popUpTo("facturi") }; return@fa }
        clienti = d.clientii(); produse = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")); emisa = f.ziua(d.azi); scadenta = emisa.plus(f.scadentaZile); mentiuni = f.mentiuni; model = f.model; linii[0].um = f.um; serie = f.seriiDe(tip).firstOrNull()?.serie
        if (dinProforma != null) { val (p, x) = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$dinProforma")); alege(x.continut.client); moneda = p.moneda; mentiuni = x.continut.mentiuni; linii.clear(); linii.addAll(x.continut.linii.map { LinieScrisa(it.nume, it.um, Cantitate.text(it.cant), Bani(it.pret).text, it.produs) }) }
        gata = true
    } }
    fun document(peste: Boolean = false) = DocumentNou(tip, client, linii.map { it.linie }, emisa, scadenta, serie, moneda, curs, mentiuni, model, dinProforma, peste, cheie)
    fun emite(n: DocumentNou): Unit = l.fa {
        try { val x = DetaliiFactura.dinJson(withContext(NonCancellable) { d.cont.api("POST", "/facturi", n.json()) }).first; try { d.iaFacturare(); d.reiaProprii() } catch (_: java.io.IOException) { }; context.spune("${x.document} e emisă"); nav.navigate("doc/${x.id}") { popUpTo("facturi") } }
        catch (e: Cont.Refuz) {
            if (e.date.has("cereCurs")) cereCurs = true
            val s = e.date.optJSONArray("lipsaStoc") ?: throw e
            intreaba.value = Intrebare("Nu ai destul în stoc", (0 until s.length()).joinToString("\n") { s.getJSONObject(it).let { y -> "${y.getString("nume")}: ai ${Cantitate.text(y.getLong("ai"))}, vinzi ${Cantitate.text(y.getLong("vrei"))} ${y.getString("um")}." } } + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.", "Emite oricum", false) { emite(n.copy(pesteStoc = true)) }
        }
    }
    val inchide = iesire(nav, client.nume.isNotEmpty() && dinProforma == null || linii.any { it.nume.isNotEmpty() || it.pret.isNotEmpty() } && dinProforma == null)
    Intreaba(intreaba)
    Ecran(if (tip == "proforma") "Proformă nouă" else "Factură nouă", { if (!l.merge) inchide() }, inchide = true) {
        val f = d.facturare; if (!gata || f == null) { item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { if (l.merge) CircularProgressIndicator() } }; return@Ecran }
        if (dinProforma == null) item { Segmente(tip, listOf("factura" to "Factură", "proforma" to "Proformă")) { tip = it; serie = f.seriiDe(it).firstOrNull()?.serie } }
        grup("Client", client.atentie) {
            if (ales) { Fir(client.detaliu.ifEmpty { "Client" }, client.nume); RandText("Alege alt client", Icons.Outlined.SwapHoriz) { client = ParteFactura(); ales = false; cautat = "" }; if (completeaza && tip == "factura") CampParte(client, f, "") { client = it } else if (f.trimite) CampText("Email", client.email, EMAIL) { client = client.copy(email = it) } }
            else {
                CampText("Nume sau CUI", cautat) { t -> cautat = t; val c = t.trim(); client = if (c.uppercase().removePrefix("RO").trim().let { x -> x.isNotEmpty() && x.all { y -> y in '0'..'9' } }) client.copy(cui = c, nume = "") else client.copy(nume = t, cui = "") }
                val c = cautat.trim().simplificat; if (c.length >= 2 || clienti.size <= 5) for (x in clienti.filter { c in it.nume.simplificat || c in it.cui.simplificat }.take(5)) RandText(x.nume, Icons.Outlined.AccountCircle, x.detaliu.ifEmpty { null }) { alege(x) }
                if (client.cui.isNotEmpty()) RandText("Ia datele de la ANAF", Icons.Outlined.Download, "Numele și adresa se completează singure", activ = cifValid(client.cui) && !l.merge) { l.fa { alege(d.laAnaf(client.cui)) } }
                else if (client.nume.trim().length >= 2) CampParte(client, f, "") { client = it }
            }
        }
        grup(if (tip == "proforma") "Proforma" else "Factura") {
            val s = f.seriiDe(tip); if (s.size > 1) Alegere("Seria și numărul", serie, s.map { it.serie to it.text }) { serie = it } else s.firstOrNull()?.let { RandSuma("Numărul", it.text) } ?: RandText("Adaugă o serie", Icons.Outlined.Add, sageata = true) { nav.du("facturare") }
            CampData("Emisă pe", emisa, f.ziua(d.azi)) { emisa = it; if (scadenta < it) scadenta = it }; CampData("De plătit până la", scadenta) { scadenta = it }
            Alegere("Moneda", moneda, listOf("RON" to "Lei", "EUR" to "Euro", "USD" to "Dolari")) { moneda = it }; if (moneda != "RON" && cereCurs) CampText("Cursul BNR", curs, ZECIMALE) { curs = it }
            Alegere("Modelul", model, f.modele.map { it.cheie to it.nume }) { model = it }; CampText("Mențiuni", mentiuni) { mentiuni = it }
        }
        linii.forEachIndexed { i, x -> grup(if (linii.size == 1) "Ce facturezi" else "Rândul ${i + 1}") {
            CampText("Produs sau serviciu", x.nume) { x.nume = it; x.produs = null }
            val c = x.nume.trim().simplificat; if (x.produs == null) for (p in produse.filter { (c.length >= 2 && c in it.nume.simplificat || c.isEmpty() && produse.size <= 5) && it.nume != x.nume }.take(4)) RandText(p.nume, Icons.Outlined.ShoppingCart, "${Bani(p.pret).text} lei" + if (p.stoc && f.stoc) ", în stoc ${Cantitate.text(p.cantitate)} ${p.um}" else "") { x.nume = p.nume; x.um = p.um; x.pret = pretScris(p.pret); x.produs = p.id }
            CampText("Bucăți sau ore", x.cant, ZECIMALE) { x.cant = it }; CampText("Unitatea", x.um) { x.um = it.take(10) }; CampBani("Preț, ${if (moneda == "RON") "lei" else moneda}", x.pret) { x.pret = it }
            if (linii.size > 1) { RandSuma("Valoare", x.linie.suma.text); RandText("Șterge rândul", Icons.Outlined.Delete, rosu = true) { linii.removeAt(i) } }
        } }
        grup { RandText("Adaugă un rând", Icons.Outlined.Add) { linii += LinieScrisa(um = f.um) } }
        val total = linii.map { it.linie }.totalFactura(); val valuta = if (moneda == "RON") "lei" else moneda
        item { Total("Total ${total.text} $valuta", "Neplătitor de TVA, deci fără TVA.") }
        item { ButonMare(if (tip == "proforma") "Emite proforma" else "Emite factura", lucreaza = l.merge) { l.erori.incearca {
            val n = document(); (n.lipsa ?: if (serie == null) "Adaugă întâi o serie, din Setările facturilor." else if (linii.any { Cantitate.citeste(it.cant) == null }) "Verifică numărul de bucăți." else null)?.let { throw EroareCuMesaj(it) }
            intreaba.value = Intrebare(if (tip == "proforma") "Emiți proforma?" else "Emiți factura?", "${n.client.nume.trim()}, ${total.text} $valuta. " + if (tip == "proforma") "Proforma e doar o ofertă, nu ajunge la ANAF." else "După emitere nu se mai schimbă; dacă e greșită, se stornează.", "Emite", false) { emite(n) }
        } } }
        grup { RandText("Vezi cum arată", Icons.Outlined.Visibility, activ = !l.merge) { l.fa { if (linii.any { it.nume.isBlank() || Cantitate.citeste(it.cant) == null }) throw EroareCuMesaj("Scrie întâi ce vinzi, pe fiecare rând."); Export.deschide(context, fisier(context, "previzualizare.pdf", d.cont.fisier("POST", "/facturi/pdf", document().json(true)))) } } }
    }
}
/** Datele unei părți: aceleași câmpuri la furnizor și la client. */
@Composable private fun CampParte(p: ParteFactura, f: Facturare, nume: String, schimba: (ParteFactura) -> Unit) = Column {
    val linie: @Composable () -> Unit = { HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant) }
    if (nume == "denumire") { CampText("Numele de pe factură", p.denumire) { schimba(p.copy(denumire = it)) }; linie() } else if (nume == "nume") { CampText("Nume", p.nume) { schimba(p.copy(nume = it)) }; linie() }
    CampText("Strada și numărul", p.adresa) { schimba(p.copy(adresa = it)) }; linie(); CampText(if (p.judet == "B") "Sectorul" else "Localitatea", p.oras) { schimba(p.copy(oras = it)) }; linie()
    if (p.tara == "RO") { Alegere("Județul", p.judet, listOf("" to "Alege") + f.judete.toList().sortedBy { it.second }) { schimba(p.copy(judet = it)) }; linie() }
    if (nume != "denumire") { Alegere("Țara", p.tara, Facturare.TARI) { schimba(p.copy(tara = it, judet = "")) }; linie() }; CampText("Email", p.email, EMAIL) { schimba(p.copy(email = it)) }; linie(); CampText("Telefon", p.telefon, KeyboardOptions(keyboardType = KeyboardType.Phone)) { schimba(p.copy(telefon = it)) }
}

/** Sigla, micșorată și pusă pe alb: PDF-ul primește doar JPEG. */
fun siglaJpeg(b: ByteArray): ByteArray {
    val i = try { Atasament.imagine(b) } catch (_: Exception) { throw EroareCuMesaj("Poza nu se poate citi. Încearcă un fișier PNG sau JPG.") }
    val k = minOf(1f, 600f / maxOf(i.width, i.height)); val r = Bitmap.createBitmap(maxOf(1, (i.width * k).toInt()), maxOf(1, (i.height * k).toInt()), Bitmap.Config.ARGB_8888)
    Canvas(r).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(i, null, android.graphics.Rect(0, 0, r.width, r.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
    return ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}
private val IMAGINI = mapOf("clasic" to R.drawable.model_clasic, "modern" to R.drawable.model_modern, "lateral" to R.drawable.model_lateral, "minimal" to R.drawable.model_minimal, "compact" to R.drawable.model_compact)
/** Datele de pe factură, cum arată, seriile și gestiunea. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun FacturareEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }; val iesirea = LocalIesire.current
    var f by remember { mutableStateOf<Facturare?>(null) }; var initial by remember { mutableStateOf<Facturare?>(null) }; var serie by remember { mutableStateOf("TC") }; var nr by remember { mutableStateOf("1") }; var sigla by remember { mutableStateOf<Bitmap?>(null) }; var tipNou by remember { mutableStateOf<String?>(null) }; var serieNoua by remember { mutableStateOf("") }; var numarNou by remember { mutableStateOf("1") }
    val oblio = remember { runCatching { d.contOblio() }.getOrNull() }
    suspend fun iaSigla() { val b = d.cont.fisier("GET", "/facturare/sigla"); sigla = BitmapFactory.decodeByteArray(b, 0, b.size) }
    suspend fun puneSerie(tip: String, s: String, n: Int, implicita: Boolean = false, inchisa: Boolean = false) { d.cont.api("PUT", "/facturare/serie", buildJsonObject { put("tip", tip); put("serie", s); put("urmator", n); put("implicita", implicita); put("inchisa", inchisa) }.toString()) }
    suspend fun dupaServer() { d.iaFacturare(); val n = d.facturare!!; f = f!!.copy(serii = n.serii, sigla = n.sigla); initial = initial!!.copy(serii = n.serii, sigla = n.sigla) }
    LaunchedEffect(Unit) { l.fa {
        d.iaFacturare(); var x = d.facturare!!
        if (!x.gata) { val e = d.evidenta?.firma; var p = ParteFactura(cui = e?.cui.orEmpty(), denumire = e?.denumire ?: d.evidenta?.nume.orEmpty(), regCom = e?.regCom.orEmpty(), email = d.cont.stare?.email.orEmpty()); if (cifValid(p.cui)) try { val a = d.laAnaf(p.cui); p = p.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet) } catch (_: java.io.IOException) { }; x = x.copy(emitent = p) }
        f = x; initial = x; if (x.sigla != null) iaSigla()
    } }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) l.fa { val b = withContext(Dispatchers.IO) { siglaJpeg(context.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: throw EroareCuMesaj("Poza nu se poate citi.")) }; d.cont.trimiteSigla(b); dupaServer(); iaSigla() } }
    fun salveaza() { l.fa {
        val x = f ?: return@fa; x.lipsa?.let { throw EroareCuMesaj(it) }; val prima = x.seriiDe("factura").isEmpty(); val n = nr.toIntOrNull(); if (prima && (serie.isBlank() || n == null || n < 1)) throw EroareCuMesaj("Scrie seria și de la ce număr pornești.")
        d.cont.api("PUT", "/facturare", x.json()); if (prima) { val b = serie.trim().uppercase(); puneSerie("factura", b, n!!); if (x.serii.none { it.tip == "proforma" }) puneSerie("proforma", "${b.take(9)}P", 1); if (x.serii.none { it.tip == "chitanta" }) puneSerie("chitanta", "${b.take(9)}C", 1) }
        d.iaFacturare(); d.reiaProprii(); initial = f; context.spune("Salvat"); nav.popBackStack()
    } }
    val inchide = iesire(nav, f != initial)
    Intreaba(intreaba)
    Ecran(if (f?.gata == false) "Pornește facturarea" else "Setările facturilor", { if (!l.merge) inchide() }, inchide = true, actiuni = { if (f != null) Pastila("Salvează", !l.merge) { salveaza() } }) {
        val x = f ?: run { item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { if (l.merge) CircularProgressIndicator() } }; return@Ecran }; val e = x.emitent
        grup("Datele tale") {
            CampText("CUI", e.cui, CIFRE) { f = x.copy(emitent = e.copy(cui = it.trim())) }
            RandText("Ia datele de la ANAF", Icons.Outlined.Download, activ = cifValid(e.cui) && !l.merge) { l.fa { val a = d.laAnaf(e.cui); f = f!!.copy(emitent = f!!.emitent.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet)) } }
            CampParte(e, x, "denumire") { f = x.copy(emitent = it) }; CampText("Registrul Comerțului", e.regCom) { f = x.copy(emitent = e.copy(regCom = it)) }; CampText("IBAN", e.iban) { f = x.copy(emitent = e.copy(iban = it)) }; CampText("Banca", e.banca) { f = x.copy(emitent = e.copy(banca = it)) }
        }
        if (x.seriiDe("factura").isEmpty()) grup("Seria facturilor", "Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") { CampText("Seria", serie) { serie = it.take(10) }; CampText("Pornește de la numărul", nr, CIFRE) { nr = it } }
        else for ((tip, nume) in listOf("factura" to "Serii de facturi", "proforma" to "Serii de proforme", "chitanta" to "Serii de chitanțe")) grup(nume) {
            for (s in x.seriiDe(tip)) RandText(s.serie, if (s.implicita) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, "Urmează ${s.text}" + if (s.implicita) ". Se alege singură." else "", activ = !l.merge) { intreaba.value = Intrebare(s.serie, if (s.implicita) "Seria aceasta se alege singură la documentele noi. O poți scoate; documentele emise rămân." else "O faci seria care se alege singură?", if (s.implicita) "Scoate seria" else "Alege-o", s.implicita) { l.fa { puneSerie(tip, s.serie, s.urmator, !s.implicita, s.implicita); dupaServer() } } }
            if (tipNou == tip) { CampText("Seria", serieNoua) { serieNoua = it.take(10) }; CampText("Pornește de la numărul", numarNou, CIFRE) { numarNou = it }; RandText("Adaugă seria", Icons.Outlined.Check, activ = serieNoua.isNotBlank() && numarNou.toIntOrNull() != null && !l.merge) { l.fa { puneSerie(tip, serieNoua, numarNou.toInt()); tipNou = null; dupaServer() } } }
            else RandText("Adaugă o serie", Icons.Outlined.Add) { tipNou = tip; serieNoua = ""; numarNou = "1" }
        }
        grup("Cum arată", if (x.gata) null else "Sigla o pui după ce salvezi.") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp, 14.dp).selectableGroup(), Arrangement.spacedBy(10.dp)) { for (m in x.modele) { val a = m.cheie == x.model
                Column(Modifier.width(112.dp).clip(RoundedCornerShape(14.dp)).border(if (a) 3.dp else 0.dp, if (a) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp)).selectable(a, role = Role.RadioButton) { f = x.copy(model = m.cheie) }.padding(5.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { IMAGINI[m.cheie]?.let { Image(painterResource(it), null, Modifier.fillMaxWidth().aspectRatio(1 / 1.18f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop) }; Text(m.nume, fontWeight = if (a) FontWeight.Bold else null) } } }
            FlowRow(Modifier.padding(18.dp, 14.dp).selectableGroup(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp)) { for (c in x.culori) { val a = c == x.culoare; Box(Modifier.size(44.dp).border(if (a) 3.dp else 1.dp, if (a) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(6.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(c))).selectable(a, role = Role.RadioButton) { f = x.copy(culoare = c) }.semantics { contentDescription = "Culoarea $c" }) } }
            if (x.gata) { sigla?.let { s -> Row(Modifier.fillMaxWidth().padding(18.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Text("Sigla ta", Modifier.weight(1f)); Image(s.asImageBitmap(), "Sigla de pe factură", Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White).padding(4.dp).heightIn(max = 52.dp).widthIn(max = 140.dp)) } }
                RandText(if (sigla == null) "Pune sigla" else "Schimbă sigla", Icons.Outlined.Image, activ = !l.merge) { iesirea(); alege.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; if (sigla != null) RandText("Scoate sigla", Icons.Outlined.Delete, rosu = true, activ = !l.merge) { l.fa { d.cont.api("DELETE", "/facturare/sigla"); sigla = null; dupaServer() } } }
            RandText("Vezi cum arată", Icons.Outlined.Visibility, activ = !l.merge) { l.fa { Export.deschide(context, fisier(context, "previzualizare.pdf", d.cont.fisier("POST", "/facturi/pdf", buildJsonObject { putJsonArray("linii") { for ((n, c, p) in listOf(Triple("Un serviciu de-al tău", 1000, 120000), Triple("Un produs", 2000, 4500))) addJsonObject { put("nume", n); put("cant", c); put("pret", p) } }; put("emitent", Json.parseToJsonElement(e.json())); putJsonObject("stil") { put("model", x.model); put("culoare", x.culoare) } }.toString()))) } }
        }
        grup("La fiecare factură") { Pas("Termen de plată: ${zile(x.scadentaZile)}", x.scadentaZile, 0..365, 5) { f = x.copy(scadentaZile = it) }; CampText("Mențiuni", x.mentiuni) { f = x.copy(mentiuni = it) } }
        grup("Gestiune", "Dacă vinzi marfă: stocul scade la fiecare factură și se întoarce la storno.") { Comutator("Țin și stocul", x.stoc) { f = x.copy(stoc = it) } }
        if (x.gata && x.anaf.disponibil) grup("SPV, e-Factura", if (x.anaf.legat && x.anaf.cui != d.facturare?.emitent?.cui) "Legătura e pentru CUI ${x.anaf.cui}, dar pe facturi ai alt CUI, deci nu pleacă la ANAF. Conectează din nou SPV, de pe calculatorul unde ai semnătura." else if (x.anaf.legat) "Legătura e pentru CUI ${x.anaf.cui}" + (x.anaf.pana?.let { ", până pe ${ziua(it)}. Se prelungește singură." } ?: ".") else "Te conectezi o singură dată, de pe calculatorul unde ai semnătura electronică: intri pe tincont.electrofield.ro cu același cont, la Facturi, apoi Setările facturilor, și apeși Conectează SPV. După aceea facturile pleacă singure și de pe telefon.") {
            if (!x.anaf.legat) { RandText(if (x.anaf.expirat) "Legătura a expirat" else "SPV nu e conectat încă", Icons.Outlined.Info); RandText("Trimite-mi adresa pe calculator", Icons.Outlined.Share) { l.erori.incearca { Export.trimiteText(context, "https://tincont.electrofield.ro/app/#/facturare") } } }
            else {
                Comutator("Trimite singură fiecare factură", x.trimiteSPV) { f = x.copy(trimiteSPV = it) }
                RandText("Deconectează SPV", Icons.Outlined.LinkOff, rosu = true, activ = !l.merge) { intreaba.value = Intrebare("Deconectezi SPV?", "Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.", "Deconectează") { l.fa { d.cont.api("DELETE", "/spv"); d.iaFacturare(); f = f!!.copy(anaf = d.facturare!!.anaf); initial = initial!!.copy(anaf = d.facturare!!.anaf) } } }
            }
        }
        if (x.gata) grup("Listele tale") { RandText("Produse și servicii", Icons.Outlined.ShoppingCart, sageata = true) { nav.du("produse") }; RandText("Clienți", Icons.Outlined.AccountCircle, sageata = true) { nav.du("clienti") }
            if (oblio != null) RandText("Adu clienții din Oblio", Icons.Outlined.Download, activ = !l.merge) { l.fa { val t = d.oblio.autentifica(oblio.email, oblio.cheie); var n = 0; for (b in d.oblio.clienti(t, oblio.firma.cif).chunked(500)) n += Json.parseToJsonElement(d.cont.api("POST", "/facturare/import", MutareOblio.clienti(b))).jsonObject.getValue("aduse").jsonPrimitive.int; context.spune(if (n == 1) "Un client adus din Oblio" else "$n clienți aduși din Oblio") } } }
        else item { ButonMare("Gata, pot factura", lucreaza = l.merge) { salveaza() } }
    }
}

private fun LazyListScope.asteapta(l: Lucru) = item { Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { if (l.merge) CircularProgressIndicator() } }
@Composable fun ProduseEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); var p by remember { mutableStateOf<List<ProdusFacturare>?>(null) }; var cauta by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { l.fa { if (d.facturare == null) d.iaFacturare(); p = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")) } }
    Ecran("Produse și servicii", { nav.inapoi() }, actiuni = { IconButton({ nav.du("produs/nou") }) { Icon(Icons.Outlined.Add, "Adaugă un produs") } }) {
        val x = p ?: run { asteapta(l); return@Ecran }; if (x.isEmpty()) { item { Gol(Icons.Outlined.ShoppingCart, "Niciun produs încă", "Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") }; return@Ecran }
        if (x.size > 8) grup { CampText("Caută", cauta) { cauta = it } }
        val c = cauta.trim().simplificat; grup { for (y in x.filter { c in it.nume.simplificat || c in it.cod.simplificat }) RandSuma(y.nume, Bani(y.pret).text, if (y.stoc && d.facturare?.stoc == true) "În stoc ${Cantitate.text(y.cantitate)} ${y.um}" else y.um, simbol = Icons.Outlined.ChevronRight) { nav.du("produs/${y.id}") } }
    }
}
@Composable fun ProdusEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var p by remember { mutableStateOf(ProdusFacturare()) }; var initial by remember { mutableStateOf(p) }; var pret by remember { mutableStateOf("") }; var miscari by remember { mutableStateOf(emptyList<MiscareStoc>()) }
    var intra by remember { mutableStateOf(true) }; var cant by remember { mutableStateOf("") }; var cost by remember { mutableStateOf("") }; var zi by remember { mutableStateOf(d.azi) }; var cheie by remember { mutableStateOf(cheieNoua()) }
    suspend fun ia() { if (d.facturare == null) d.iaFacturare(); if (id == "nou") { p = p.copy(um = d.facturare!!.um); initial = p; return }; p = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")).firstOrNull { it.id == id } ?: throw EroareCuMesaj("Produsul nu mai există."); initial = p; pret = pretScris(p.pret); if (d.facturare!!.stoc) miscari = MiscareStoc.lista(d.cont.api("GET", "/facturare/miscari/$id")) }
    LaunchedEffect(Unit) { l.fa { ia() } }
    val inchide = iesire(nav, p != initial || pret != pretScris(initial.pret)); Intreaba(intreaba)
    Ecran(if (id == "nou") "Produs nou" else initial.nume.ifEmpty { "Produs" }, { if (!l.merge) inchide() }, inchide = true, actiuni = { Pastila("Salvează", p.nume.isNotBlank() && !l.merge) { l.fa { d.cont.api("PUT", "/facturare/produs", p.copy(pret = if (pret.isBlank()) 0 else Bani.citeste(pret)?.valoare ?: throw EroareCuMesaj("Prețul nu este corect.")).json()); nav.popBackStack() } } }) {
        grup { CampText("Nume", p.nume) { p = p.copy(nume = it) }; CampBani("Preț, lei", pret) { pret = it }; CampText("Unitatea", p.um) { p = p.copy(um = it.take(10)) }; CampText("Cod", p.cod) { p = p.copy(cod = it) }; if (d.facturare?.stoc == true) Comutator("Are stoc", p.stoc) { p = p.copy(stoc = it) } }
        if (id != "nou" && d.facturare?.stoc == true && p.stoc) {
            item { Total("${Cantitate.text(p.cantitate)} ${p.um} în stoc", "Vânzările se scad singure din facturi.") }
            grup("Mișcare nouă") { Box(Modifier.padding(18.dp, 10.dp)) { Segmente(intra, listOf(true to "A intrat", false to "A ieșit")) { intra = it } }; CampText("Câte", cant, ZECIMALE) { cant = it }; if (intra) CampBani("Cât a costat bucata, lei", cost) { cost = it }; CampData("Data", zi, d.azi) { zi = it }
                RandText(if (intra) "Adaugă în stoc" else "Scoate din stoc", Icons.Outlined.Check, activ = Cantitate.citeste(cant) != null && !l.merge) { l.fa { val n = Cantitate.citeste(cant)!!; d.cont.api("POST", "/facturare/miscare", buildJsonObject { put("produs", id); put("cant", if (intra) n else -n); put("zi", zi.iso); put("cheie", cheie); if (intra) Bani.citeste(cost)?.let { put("pret", it.valoare) } }.toString()); cheie = cheieNoua(); cant = ""; val x = p; val y = pret; ia(); p = x.copy(cantitate = p.cantitate); pret = y } } }
            if (miscari.isNotEmpty()) grup("Istoric") { for (m in miscari) RandSuma(ziuaDin(m.zi), (if (m.cant > 0) "+" else "") + Cantitate.text(m.cant), m.document ?: m.pret?.let { "Cumpărat cu ${Bani(it).text} lei bucata" } ?: if (m.cant > 0) "Intrare" else "Ieșire") }
        }
        if (id != "nou") grup { RandText("Șterge produsul", Icons.Outlined.Delete, rosu = true, activ = !l.merge) { intreaba.value = Intrebare("Ștergi ${initial.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { l.fa { d.cont.api("DELETE", "/facturare/produs/$id"); nav.popBackStack() } } } }
    }
}
@Composable fun ClientiEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); var p by remember { mutableStateOf<List<ParteFactura>?>(null) }; var cauta by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { l.fa { p = d.clientii() } }
    Ecran("Clienți", { nav.inapoi() }) {
        val x = p ?: run { asteapta(l); return@Ecran }; if (x.isEmpty()) { item { Gol(Icons.Outlined.AccountCircle, "Niciun client încă", "Clienții se țin minte singuri, de la prima factură.") }; return@Ecran }
        if (x.size > 8) grup { CampText("Caută", cauta) { cauta = it } }
        val c = cauta.trim().simplificat; grup { for (y in x.filter { c in it.nume.simplificat || c in it.cui.simplificat }) RandText(y.nume, Icons.Outlined.AccountCircle, y.detaliu.ifEmpty { null }, sageata = true) { nav.du("clientf/${y.id}") } }
    }
}
@Composable fun ClientFacturaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }; var p by remember { mutableStateOf(ParteFactura()) }; var initial by remember { mutableStateOf(p) }
    LaunchedEffect(Unit) { l.fa { if (d.facturare == null) d.iaFacturare(); p = d.clientii().firstOrNull { it.id == id } ?: throw EroareCuMesaj("Clientul nu mai există."); initial = p } }
    val inchide = iesire(nav, p != initial); Intreaba(intreaba)
    Ecran(initial.nume.ifEmpty { "Client" }, { if (!l.merge) inchide() }, inchide = true, actiuni = { Pastila("Salvează", p.nume.isNotBlank() && !l.merge) { l.fa { d.cont.api("PUT", "/facturare/client", p.json()); nav.popBackStack() } } }) {
        val f = d.facturare; if (initial.id == null || f == null) { asteapta(l); return@Ecran }
        grup { CampText("CUI", p.cui) { p = p.copy(cui = it.trim()) }; CampText("Registrul Comerțului", p.regCom) { p = p.copy(regCom = it) }; CampParte(p, f, "nume") { p = it } }
        grup { RandText("Șterge clientul", Icons.Outlined.Delete, rosu = true, activ = !l.merge) { intreaba.value = Intrebare("Ștergi ${initial.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { l.fa { d.cont.api("DELETE", "/facturare/client/$id"); nav.popBackStack() } } } }
    }
}
