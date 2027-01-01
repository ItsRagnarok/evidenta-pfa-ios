package ro.evidentapfa.app

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import ro.evidentapfa.core.*
import java.io.File
import java.util.UUID

internal fun cheieNoua() = UUID.randomUUID().toString()
internal fun ziuaDin(iso: String?) = iso?.let(Zi::iso)?.text.orEmpty()
internal fun pretScris(b: Long) = if (b == 0L) "" else Bani(b).text
fun corp(vararg c: Pair<String, String>) = buildJsonObject { for ((k, v) in c) put(k, v) }.toString()
internal val CIFRE = KeyboardOptions(keyboardType = KeyboardType.Number); internal val ZECIMALE = KeyboardOptions(keyboardType = KeyboardType.Decimal); internal val EMAIL = KeyboardOptions(keyboardType = KeyboardType.Email)
fun Context.spune(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
internal suspend fun fisier(c: Context, nume: String, b: ByteArray) = withContext(Dispatchers.IO) { File(File(c.cacheDir, "exporturi").apply { mkdirs() }, nume).apply { writeBytes(b) } }
internal suspend fun Depozit.laAnaf(cui: String) = ParteFactura.dinJson(cont.api("POST", "/facturare/cauta", corp("cui" to cui.uppercase().removePrefix("RO").trim())))
/** Întreabă înainte să plece dintr-un ecran cu date nesalvate. */
@Composable internal fun iesire(nav: NavHostController, schimbat: Boolean): () -> Unit {
    var intreaba by remember { mutableStateOf(false) }; BackHandler(schimbat && !intreaba) { intreaba = true }
    if (intreaba) Confirma("Renunți la modificări?", "Ce ai completat nu se salvează.", "Renunță la ele", renunta = { intreaba = false }) { nav.popBackStack() }
    return { if (schimbat) intreaba = true else nav.inapoi() }
}
internal class Intrebare(val titlu: String, val text: String, val buton: String, val periculos: Boolean = true, val da: () -> Unit)
/** Ce scriem în ziua [z] intră și într-o lună închisă, dar omul află întâi ce înseamnă. Luna se deschide odată cu salvarea, deci [f] primește ce trebuie făcut înainte. */
internal fun MutableState<Intrebare?>.cuLuna(d: Depozit, z: Zi, titlu: String, buton: String, f: ((Evidenta) -> Evidenta) -> Unit) { val e = d.evidenta ?: return
    if (!e.registru.esteInchisa(z.an, z.luna)) f { it } else value = Intrebare(titlu, e.atentieDeschidere(z.an, z.luna, d.azi).orEmpty(), buton, false) { f { it.redeschideLuna(z.an, z.luna) } } }
/** Banii unei facturi pot fi deja în registru, aduși din extras. Atunci încasarea de acolo ia numărul facturii, nu se pune încă una. [trece] primește încasarea despre care omul a spus că e alta. */
internal class DinBanca(val gasita: Dublura, val leaga: (Operatiune) -> Unit, val trece: (Int?) -> Unit)
internal fun MutableState<DinBanca?>.cauta(d: Depozit, client: String, suma: Bani, emisa: Zi?, mod: Mod, leaga: (Operatiune) -> Unit, trece: (Int?) -> Unit) { val x = if (mod == Mod.banca) d.evidenta?.registru?.incasareaFacturii(client, suma, emisa) else null
    if (x == null) trece(null) else value = DinBanca(x, leaga, trece) }
@Composable internal fun IntreabaBanca(x: MutableState<DinBanca?>) { x.value?.let { i -> val g = i.gasita; Alegere(g.titlu, g.text, listOf(g.butonE to { i.leaga(g.operatiune) }, g.butonAlta to { i.trece(g.operatiune.id) })) { x.value = null } } }
/** Ziua propusă în foaia „A plătit?” ține pasul cu ziua de azi, cât omul nu a ales alta. */
@Composable internal fun TineZiua(azi: Zi, data: MutableState<Zi>) { var veche by remember { mutableStateOf(azi) }; LaunchedEffect(azi) { if (azi != veche) { if (data.value == veche) data.value = azi; veche = azi } } }
/** Serverul nu a spus nici da, nici nu: cererea poate să fi fost făcută. */
private val java.io.IOException.nesigur get() = this !is EroareCuMesaj || this is Cont.Refuz && cod >= 500

@Composable internal fun Intreaba(x: MutableState<Intrebare?>) { x.value?.let { i -> Confirma(i.titlu, i.text, i.buton, i.periculos, renunta = { x.value = null }) { i.da() } } }

/** O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă. */
@Composable fun PrimitaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val e = d.evidenta ?: return
    var f by remember { mutableStateOf(d.primite?.firstOrNull { it.id == id }) }; var intreaga by remember { mutableStateOf(false) }
    // La același furnizor propunem categoria de data trecută.
    var categorie by remember { mutableStateOf<Categorie?>(null) }; var procent by remember { mutableIntStateOf(100) }
    fun primeste(y: FacturaPrimita) { f = y; intreaga = true; d.primite = d.primite?.map { if (it.id == y.id) y.copy(linii = it.linii) else it }
        if (categorie == null) { val o = e.registru.operatiuni.lastOrNull { !it.fel.esteIncasare && it.categorie != null && it.storneaza == null && it.explicatie.simplificat == y.nume.simplificat }; categorie = o?.categorie ?: Categorie.servicii; procent = ((o?.fel as? FelOperatiune.Cheltuiala)?.deducere as? Deducere.ParteActivitate)?.procent ?: 100 } }
    suspend fun pune(stare: String) { primeste(FacturaPrimita.dinJson(d.cont.api("POST", "/primite/$id", corp("stare" to stare)))) }
    fun trece(x: FacturaPrimita, o: Operatiune?) { if (!d.cont.acces) nav.du("abonament") else l.fa {
        val b = d.cont.fisier("GET", "/primite/$id/pdf")
        // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
        if (o != null && d.evidenta?.registru?.sePoateModifica(o.id) != true) { d.salveazaDocument(b, o.id); pune("folosita"); context.spune("Factura e atașată plății") } else { d.dinPrimita = Triple(x, b, o?.id ?: 0); d.categoriePrimita = categorie?.let { it to procent }; nav.navigate("adauga/${o?.id ?: 0}") }
    } }
    // Plata poate fi salvată fără ca semnul să fi ajuns la server; atunci îl punem acum.
    LaunchedEffect(id) { l.citeste { val y = FacturaPrimita.dinJson(d.cont.api("GET", "/primite/$id")); primeste(y); if (y.stare == "noua" && d.evidenta?.registru?.let(y::inRegistru) != null) pune("folosita") } }
    val x = f; val r = e.registru; val trecuta = x?.let { it.inRegistru(r) }; val potrivite = x?.takeIf { trecuta == null && it.stare == "noua" }?.platiPotrivite(r) { y -> d.document(y) != null || d.cont.areDocument(y) }.orEmpty()
    val deTrecut = x != null && trecuta == null && x.stare == "noua" && x.seCheltuie
    Ecran(x?.nume ?: "Factură primită", { if (!l.merge) nav.inapoi() }, x?.let { "${it.numar}, emisă pe ${Zi.iso(it.emisa)?.let { z -> ziLunga(z, d.azi) } ?: it.emisa}" }, jos = if (!deTrecut) null else ({ Buton(if (potrivite.isEmpty()) "Trece la cheltuieli" else "Trece ca plată nouă", Icons.Outlined.Check, 'p', Modifier.weight(1f), intreaga, l.merge) { trece(x!!, null) } })) {
        if (x == null) { if (l.incarca) item { Roata() }; return@Ecran }
        item { Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (x.moneda == "RON") SumaMare(Bani(x.total), 54) else NumarMare(Bani(x.total).text.replace("-", "−"), " ${x.moneda}", 46)
            val st = x.eticheta(d.azi, trecuta != null); if (x.seCheltuie && x.scadenta != null && trecuta == null) T("De plătit până pe ${Zi.iso(x.scadenta!!)?.let { ziLunga(it, d.azi) }}", Modifier.padding(top = 6.dp), c = cul.stins); if (st != "Nouă") Et(st, if (trecuta != null || x.stare == "folosita") 'v' else if (st == "Termen depășit") 'o' else 'n', Modifier.padding(top = 8.dp)) } }
        if (potrivite.isNotEmpty()) cart("Ai plătit-o deja?") { T("Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea.", Modifier.padding(18.dp, 12.dp), 14, c = cul.stins); for (o in potrivite) Rand(o.explicatie, o.data.text, o.suma.text, ico = { Patrat(Icons.Outlined.AttachFile, 1, 40.dp) }, sageata = true, activ = !l.merge) { trece(x, o) } }
        if (trecuta != null) cart("E la cheltuieli") {
            Rand(trecuta.explicatie, trecuta.data.text, trecuta.suma.text, ico = { Patrat(Icons.Outlined.CheckCircle, fond = cul.verdeF, c = cul.verde, s = 40.dp) }, sageata = true) { nav.laOperatiune(d, trecuta) }
            RandAdauga("Trece încă o plată", !l.merge && intreaga) { trece(x, null) }; }
        x.lamurire?.let { t -> item { Atentie(t, simbol = Icons.Outlined.Info) } }
        cart {
            for (y in x.linii) Pereche(y.nume.ifEmpty { "Fără denumire" } + if (y.cant == 1000L) "" else ", ${Cantitate.text(y.cant)} ${y.um} × ${Bani(y.pret).text}".replace("  ", " "), Bani(y.valoare ?: 0).text)
            if (x.tva != 0L) Pereche("TVA, intră tot la cheltuieli", Bani(x.tva).text)
            if (x.seCheltuie && x.plata.valoare != x.total) Pereche("De plătit acum, fără avans", x.plata.text)
            if (x.furnizor.cui.isNotEmpty()) Pereche("CUI", x.furnizor.cui); if (x.furnizor.adresa.isNotEmpty()) Pereche("Adresa", x.furnizor.adresa)
            if (x.original) Pereche("Sigiliul ANAF", "Păstrat"); x.pana?.let { Pereche("Se păstrează până pe", ziuaDin(it)) }
        }
        if (deTrecut) cart { Campuri { Alegere("Categorie", categorie ?: Categorie.servicii, Categorie.entries.map { it to it.nume }) { categorie = it } }; if (categorie?.cereProcent == true) Pas("Pentru activitate: $procent%", procent, 0..100, 5) { procent = it } }
        if (deTrecut) item { Nota("Devine cheltuială în ziua în care o plătești, nu când o primești.") }
        cart {
            if (x.tip != "necitita") Rand("Deschide PDF", ico = { Patrat(Icons.Outlined.PictureAsPdf, s = 40.dp) }, sageata = true, activ = !l.merge) { l.fa { Export.deschide(context, fisier(context, "Primita-$id.pdf", d.cont.fisier("GET", "/primite/$id/pdf"))) } }
            if (x.original) Rand("Originalul cu sigiliul ANAF", "Îl trimiți sau îl salvezi", ico = { Patrat(Icons.Outlined.VerifiedUser, s = 40.dp) }, sageata = true, activ = !l.merge) { l.fa { Export.trimite(context, fisier(context, "Primita-$id-ANAF.zip", d.cont.fisier("GET", "/primite/$id/arhiva"))) } }
            if (trecuta == null) { if (x.stare == "folosita") Rand("Nu e la cheltuieli, pune-o la noi", ico = { Patrat(Icons.AutoMirrored.Outlined.Undo, 2, 40.dp) }, activ = !l.merge) { l.fa { pune("noua") } }
                else if (x.stare == "ascunsa") Rand("Arată din nou în listă", ico = { Patrat(Icons.Outlined.Visibility, 2, 40.dp) }, activ = !l.merge) { l.fa { pune("noua") } }
                else Rand("Ascunde din listă", "Dacă nu e pentru activitate", ico = { Patrat(Icons.Outlined.VisibilityOff, 2, 40.dp) }, activ = !l.merge) { l.fa { pune("ascunsa") } } }
        }
        if (intreaga && !x.original) item { Nota("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.") }
    }
}

/** Un document emis: se vede, se trimite, se încasează sau se stornează. Nu se modifică. */
@Composable fun DocumentEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var date by remember { mutableStateOf<Pair<DocumentFactura, DetaliiFactura>?>(null) }
    var catre by remember { mutableStateOf("") }; val ziua = remember { mutableStateOf(d.azi) }; var data by ziua; TineZiua(d.azi, ziua); val dinBanca = remember { mutableStateOf<DinBanca?>(null) }; var suma by remember { mutableStateOf("") }; var lei by remember { mutableStateOf("") }; var mod by remember { mutableStateOf(Mod.banca) }; var chitanta by remember { mutableStateOf(true) }; var cheie by remember { mutableStateOf(cheieNoua()) }
    var platita by remember { mutableStateOf(false) }; var trimite by remember { mutableStateOf(false) }
    fun pune(j: String) { val x = DetaliiFactura.dinJson(j); date = x; catre = x.first.trimisa?.catre ?: x.second.continut.client.email; suma = Bani(x.first.rest).text; lei = ""; cheie = cheieNoua(); data = d.facturare?.ziua(d.azi) ?: d.azi }
    suspend fun ia() { if (d.facturare == null) d.iaFacturare(); pune(d.cont.api("GET", "/facturi/$id")) }
    LaunchedEffect(id) { l.citeste { ia() } }
    d.dupaEmitere?.let { Mesaj(it, "Factura e emisă") { d.dupaEmitere = null } }
    // Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori. Ce a scris omul rămâne.
    val inLucru = date?.first?.anaf in setOf("trimite", "prelucrare"); val dupa = rememberCoroutineScope()
    LaunchedEffect(inLucru) { if (inLucru) repeat(8) { delay(16_000); if (!l.merge) try { val j = d.cont.api("GET", "/facturi/$id"); if (!l.merge) { val x = DetaliiFactura.dinJson(j); if (x.first.anaf == "ok") dupa.launch { try { d.reiaProprii() } catch (_: java.io.IOException) { } }; date = x } } catch (_: java.io.IOException) { } } }
    Intreaba(intreaba); IntreabaBanca(dinBanca)
    val f = date?.first; val x = date?.second; val inLei = f?.moneda == "RON"; val valuta = if (inLei) "lei" else f?.moneda.orEmpty()
    fun pdf(apoi: (File) -> Unit) { val y = f ?: return; l.fa { apoi(fisier(context, "${y.serie}-${y.numar}.pdf", d.cont.fisier("GET", "/facturi/$id/pdf"))) } }
    /** Încasarea pusă acum în registru. Dacă nu s-a aflat ce a ajuns pe factură, o încercare nouă o schimbă pe ea, nu mai pune una. */
    var pusa by remember { mutableIntStateOf(0) }
    /** Plata ei și câte la fel avea factura atunci: dacă are mai multe, a ajuns, iar următoarea e altă plată. */ var pusaPe by remember { mutableStateOf<Triple<Zi, Bani, Int>?>(null) }
    suspend fun peFactura(z: Zi, s: Bani, m: Mod, document: String) { d.cont.api("POST", "/facturi/$id/incasare", buildJsonObject { put("data", z.iso); put("suma", s.valoare); put("tip", if (m == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", document) }.toString()) }
    /** Ce e pe ecran poate fi vechi: în alt loc s-a trecut între timp aceeași plată. */
    suspend fun proaspata(y: DocumentFactura): DetaliiFactura { val j = d.cont.api("GET", "/facturi/$id"); val (n, x) = DetaliiFactura.dinJson(j); if (n.rest != y.rest || n.stare == "stornata") { pusaPe?.let { (z, s, cate) -> if (x.laFel(z, s) > cate) pusa = 0 }; pune(j); throw EroareCuMesaj("Factura s-a schimbat între timp. Uită-te la plățile ei și încearcă din nou.") }; return x }
    /** Totul e deja salvat: dacă reîncărcarea nu merge, nu se cere nimic din nou. */
    suspend fun dupaPlata(z: Zi, mesaj: String) { pusa = 0; platita = false; d.lunaRegistru = z.an * 12 + z.luna - 1; context.spune(mesaj); try { ia(); d.reiaProprii() } catch (e: Cont.RaspunsTarziu) { throw e } catch (_: java.io.IOException) { } }
    /**
     * Întâi în registru, apoi pe factură. Dacă serverul refuză plata, încasarea iese din registru; dacă doar nu răspunde, se vede pe factură ce a ajuns.
     * Invers, un răspuns pierdut ar lăsa factura plătită, iar venitul nicăieri.
     */
    fun trece(y: DocumentFactura, s: Bani, b: Bani, alta: Int?) { val z = data; val m = mod; val c = m == Mod.numerar && inLei && chitanta; val r0 = d.evidenta?.registru ?: return
        val inchisePana = generateSequence(z.an * 12 + z.luna - 1) { it + 1 }.takeWhile { r0.esteInchisa(it / 12, it % 12 + 1) }.lastOrNull()
        intreaba.cuLuna(d, z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o") { inainte -> l.fa { withContext(NonCancellable) {
            val x = proaspata(y); val n = x.laFel(z, s); val doc = x.documentLiber(y.document, z, s); val r = d.evidenta?.registru
            val aici = r?.cu(pusa)?.let { it.document == y.document && it.fel == FelOperatiune.Venit } == true
            // O încasare la fel, care nu a mai ajuns pe factură data trecută, e chiar aceasta: nu se pune încă una, iar la un refuz rămâne.
            val deja = !aici && r != null && r.incasariLaFel(y.document, z, b) > n
            if (!deja) { d.modifica { v -> val w = inainte(v); if (aici) w.modificaIncasare(pusa, z, y.document, y.client, b, m, true) else w.incasareDinFactura(z, y.document, y.client, b, m, alta).let { (r, i) -> pusa = i; r } }; pusaPe = Triple(z, s, n) }
            fun scoate() { if (deja) return; d.sterge(pusa); pusa = 0; if (inchisePana != null) d.modifica { it.inchideLuna(inchisePana / 12, inchisePana % 12 + 1) } }
            try { if (c) d.cont.api("POST", "/facturi/$id/chitanta", buildJsonObject { put("suma", s.valoare); put("emisa", z.iso); put("cheie", cheie) }.toString()) else peFactura(z, s, m, doc) }
            catch (e: Cont.RaspunsTarziu) { throw e }
            catch (e: java.io.IOException) { if (!e.nesigur) { scoate(); throw e }
                delay(900)
                val acum = try { DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$id")).second } catch (e: Cont.RaspunsTarziu) { throw e } catch (_: java.io.IOException) { null } ?: throw EroareCuMesaj("Încasarea e în registru, dar internetul a căzut înainte să aflu dacă s-a trecut și pe factură. Deschide factura din nou când ai internet.")
                if (acum.laFel(z, s) <= n) { scoate(); throw e } }
            dupaPlata(z, if (c) "Chitanța e gata, iar încasarea e în registru" else "Încasarea e în registru")
        } } } }
    /** Banii au venit deja prin extras: încasarea de acolo ia numărul facturii, iar plata se trece pe factură. */
    fun leaga(y: DocumentFactura, o: Operatiune, s: Bani) = intreaba.cuLuna(d, o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o") { inainte -> l.fa { withContext(NonCancellable) {
        val x = proaspata(y); d.modifica { inainte(it).puneFactura(o.id, y.document, o.explicatie) }
        try { peFactura(o.data, s, o.mod, x.documentLiber(y.document, o.data, s)) } catch (e: Cont.RaspunsTarziu) { throw e } catch (e: java.io.IOException) { throw EroareCuMesaj("Încasarea din registru are acum numărul facturii, dar plata nu s-a trecut pe factură. ${e.mesaj}") }
        dupaPlata(o.data, "Încasarea din ${o.data.text} are acum factura ${y.document}")
    } } }
    if (platita && f != null) Foaie({ if (!l.merge) platita = false }) {
        H2("A plătit?", "${f.client}, ${f.document}"); SumaCamp("Suma, $valuta", suma) { suma = it }
        if (!inLei) CampBani("Suma în lei", lei) { lei = it }
        Segmente(mod, listOf(Mod.banca to "Bancă", Mod.numerar to "Numerar")) { mod = it }; CampData("Data plății", data, d.azi) { data = it }
        if (mod == Mod.numerar && inLei) Comutator("Fă și chitanța", chitanta, d.facturare?.seriiDe("chitanta")?.firstOrNull()?.text, margini = 0.dp) { chitanta = it }
        if (!inLei) Nota("În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.")
        ButonLat("Trece încasarea", Icons.Outlined.Check, 'p', lucreaza = l.merge) { l.erori.incearca {
            val s = Bani.citeste(suma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie suma primită."); if (s.valoare > f.rest) throw EroareCuMesaj("Suma e mai mare decât restul de plată, ${Bani(f.rest).text}.")
            val b = if (inLei) s else Bani.citeste(lei)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie și suma în lei.")
            dinBanca.cauta(d, f.client, b, Zi.iso(f.emisa), mod, { o -> leaga(f, o, s) }) { alta -> trece(f, s, b, alta) }
        } }
    }
    if (trimite && f != null) Foaie({ if (!l.merge) trimite = false }) {
        H2("Trimite ${f.document}", f.trimisa?.let { "Trimisă pe ${ziua(it.la)} la ${it.catre}." })
        Cart { Rand("WhatsApp sau altundeva", "Alegi tu aplicația", ico = { Patrat(Icons.Outlined.Share, s = 40.dp) }, sageata = true, activ = !l.merge) { trimite = false; pdf { Export.trimite(context, it) } }; Rand("Deschide PDF", "Îl vezi, îl salvezi sau îl printezi", ico = { Patrat(Icons.Outlined.PictureAsPdf, s = 40.dp) }, sageata = true, activ = !l.merge) { trimite = false; pdf { Export.deschide(context, it) } } }
        if (d.facturare?.trimite == true) { CampText("Emailul clientului", catre, EMAIL, sugestie = "nume@exemplu.ro") { catre = it }; ButonLat(if (f.trimisa == null) "Trimite pe email" else "Trimite din nou pe email", Icons.AutoMirrored.Outlined.Send, 'p', '@' in catre, l.merge) { l.fa { val a = catre.trim(); pune(d.cont.api("POST", "/facturi/$id/trimite", corp("catre" to a))); trimite = false; context.spune("Emailul a plecat la $a") } } }
    }
    val r = d.deIncasat.firstOrNull { it.id == "tc-$id" }?.dinRegistru
    Ecran(f?.let { "${if (it.tip == "factura") "Factura" else it.numeTip} ${it.document}" } ?: "Factură", { if (!l.merge) nav.inapoi() }, jos = if (f == null) null else if (f.tip == "proforma" && f.stare != "facturata") ({ Buton("Fă factura", Icons.AutoMirrored.Outlined.NoteAdd, 'p', Modifier.weight(1f)) { nav.du(if (d.cont.acces) "docnou/$id" else "abonament") } })
        else if (f.tip != "factura" || f.rest <= 0 || f.stare == "stornata") null
        else if (r != null) ({ Buton("Trece plata pe factură", Icons.Outlined.Check, 'p', Modifier.weight(1f), lucreaza = l.merge) { l.fa { d.marcheaza(listOf(IncasareOblio(f.serie, f.numar, r.data, r.suma, r.mod, f.document)))?.let { throw EroareCuMesaj(it) }; ia() } } })
        else ({ Buton("Trece încasarea", Icons.Outlined.Payments, 'p', Modifier.weight(1f), lucreaza = l.merge) { if (d.cont.acces) platita = true else nav.du("abonament") } })) {
        if (f == null || x == null) { if (l.incarca) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Factura nu s-a deschis", "Verifică internetul și încearcă din nou.") }; item { ButonLat("Încearcă din nou", Icons.Outlined.Refresh) { l.citeste { ia() } } } }; return@Ecran }
        val storn = f.stare == "stornata"; val scad = f.scadenta?.let(Zi::iso)
        item { CapFactura(f.client, Bani(f.total), if (inLei) null else f.moneda, if (f.tip != "factura") f.etichetaCorecta(d.azi) ?: "Emisă pe ${ziuaDin(f.emisa)}" else if (storn) "Stornată" else if (f.stare == "platita") "Încasată" else if (f.rest in 1 until f.total) "Rest de plată ${Bani(f.rest).text} $valuta" else if (f.stare == "intarziata") f.etichetaCorecta(d.azi)!! else scad?.let { "De plătit până pe ${ziLunga(it, d.azi)}" } ?: "Emisă pe ${ziuaDin(f.emisa)}") { pdf { Export.deschide(context, it) } } }
        if (r != null && f.rest > 0) item { Atentie("Mai trebuie trecută pe factură.", "Plata de ${r.suma.text} lei din ${r.data.text} e deja în registru.") }
        if (f.tip in setOf("factura", "storno")) { val legat = d.facturare?.anaf?.legat == true; val termen = d.netrimise.firstOrNull { it.id == "tc-$id" }?.termen
            cart("Unde a ajuns", linie = false) { Column {
                PasiFacuti(listOfNotNull(Triple("Emisă", Zi.iso(f.emisa)?.let { ziLunga(it, d.azi) }, true),
                    if (f.trimisa != null || d.facturare?.trimite == true) Triple("Trimisă pe email", f.trimisa?.let { "${it.catre}, pe ${ziua(it.la)}" } ?: "Încă nu", f.trimisa != null) else null,
                    f.spv?.let { a -> Triple(when (f.anaf) { "ok" -> "Validată de ANAF"; "nok" -> "Respinsă de ANAF"; else -> "Trimisă în SPV" }, if (f.stareAnaf != null && f.anaf !in setOf("ok", "nok")) f.stareAnaf else if (a) null else (termen?.let { (if (it < d.azi) "Termenul a trecut pe " else "Până pe ") + ziLunga(it, d.azi) + "." } ?: "În 5 zile lucrătoare de la emitere.") + if (legat) "" else " Se face cu semnătura, de pe calculator.", a) },
                    if (f.tip == "storno" || storn) null else Triple("Încasată", if (f.stare == "platita") null else if (f.rest in 1 until f.total) "Mai sunt ${Bani(f.rest).text} $valuta" else "Când vin banii, o treci aici", f.stare == "platita")))
                (x.lipsaXml ?: f.explicatieAnaf)?.let { T(it, Modifier.padding(18.dp, 0.dp, 18.dp, 14.dp), 14, c = if (f.anaf == "nok" || x.lipsaXml != null) cul.atent else cul.stins) }
                val poate = f.sePoateTrimite && legat && x.lipsaXml == null
                if (poate || f.anaf in setOf("trimite", "prelucrare") || !legat && f.spv == false && d.facturare?.anaf?.disponibil == true) Box(Modifier.padding(18.dp, 0.dp, 18.dp, 18.dp)) {
                    if (poate) ButonLat(if (f.anaf == null) "Trimite în SPV" else "Trimite din nou în SPV", Icons.AutoMirrored.Outlined.Send, 'p', lucreaza = l.merge) { l.fa { try { date = DetaliiFactura.dinJson(d.cont.api("POST", "/facturi/$id/anaf")) } catch (e: Cont.Refuz) { try { d.iaFacturare(); date = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$id")) } catch (_: java.io.IOException) { }; throw e }; d.reiaProprii() } }
                    else if (legat || f.anaf != null) ButonLat("Verifică acum", Icons.Outlined.Refresh, activ = !l.merge) { l.fa { date = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$id")); d.reiaProprii() } }
                    else ButonLat("Conectează SPV și pleacă singură", Icons.Outlined.VerifiedUser) { nav.du("spv") }
                }
            }
                f.spv?.takeIf { f.sePoateBifa }?.let { a -> Comutator(if (f.anafManual) "E la ANAF, am verificat în SPV" else "Am încărcat-o la ANAF", a, activ = !l.merge) { v -> l.fa { pune(d.cont.api("POST", "/facturi/$id/spv", buildJsonObject { put("da", v) }.toString())); d.reiaProprii() } } }
            } }
        cart {
            Rand("Trimite PDF-ul", if (d.facturare?.trimite == true) "WhatsApp, email sau altundeva" else "WhatsApp sau altundeva", ico = { Patrat(Icons.AutoMirrored.Outlined.Send, s = 40.dp) }, sageata = true, activ = !l.merge) { trimite = true }
            if (f.anaf == "ok") Rand("Factura cu sigiliul ANAF", "Dovada că e validată", ico = { Patrat(Icons.Outlined.VerifiedUser, s = 40.dp) }, sageata = true, activ = !l.merge) { l.fa { Export.trimite(context, fisier(context, "${f.serie}-${f.numar}-ANAF.zip", d.cont.fisier("GET", "/facturi/$id/sigiliu"))) } }
            if (f.tip in setOf("factura", "storno")) Rand("Fișierul pentru ANAF", "Dacă o încarci singur în SPV", ico = { Patrat(Icons.Outlined.Download, s = 40.dp) }, sageata = true, activ = x.lipsaXml == null && !l.merge) { l.fa { Export.trimite(context, fisier(context, "${f.serie}-${f.numar}.xml", d.cont.fisier("GET", "/facturi/$id/xml"))) } }
            x.stornata?.let { y -> Rand("Vezi factura de storno", ico = { Patrat(Icons.AutoMirrored.Outlined.Undo, s = 40.dp) }, sageata = true) { nav.du("doc/$y") } }; x.facturata?.let { y -> Rand("Vezi factura făcută din ea", ico = { Patrat(Icons.Outlined.Description, s = 40.dp) }, sageata = true) { nav.du("doc/$y") } }
            if (f.tip == "factura" && !storn) Rand("Stornează factura", "Dacă ai greșit ceva", ico = { Patrat(Icons.AutoMirrored.Outlined.Undo, 2, 40.dp) }, sageata = true, rosu = true, activ = !l.merge) { intreaba.value = Intrebare("Stornezi ${f.document}?", "Se emite o factură cu aceeași sumă, cu minus. " + if (x.incasari.isNotEmpty()) "Dacă dai banii înapoi, treci plata și în registru." else "Nu mai apare la de încasat.", "Stornează") { l.fa { val y = DetaliiFactura.dinJson(d.cont.api("POST", "/facturi/$id/storno", "{}")).first; try { d.reiaProprii() } catch (_: java.io.IOException) { }; context.spune("${y.document} e emisă"); nav.navigate("doc/${y.id}") { popUpTo("doc/{id}") { inclusive = true } } } } }
        }
        if (x.incasari.isNotEmpty()) cart("Plăți primite") { x.incasari.forEachIndexed { i, y -> Rand(ziuaDin(y.data), if (y.chitanta != null) "Chitanța ${y.document}" else if (y.tip == "Ordin de plata") "Prin bancă" else "Numerar", Bani(y.suma).text, ico = { Patrat(if (y.chitanta != null) Icons.Outlined.Description else Icons.Outlined.Payments, s = 40.dp) }, sageata = y.chitanta != null, activ = !l.merge, dr = if (y.chitanta == null) ({ Icon(Icons.Outlined.Delete, null, Modifier.size(20.dp), cul.stins) }) else null, eticheta = if (y.chitanta == null) "Scoate plata" else null) {
            if (y.chitanta != null) nav.du("doc/${y.chitanta}") else intreaba.value = Intrebare("Scoți plata de pe factură?", "Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.", "Scoate plata") { l.fa { pune(d.cont.api("DELETE", "/facturi/$id/incasare?i=$i")); d.reiaProprii() } }
        } } }
        cart(if (f.tip == "chitanta") "Pe chitanță" else "Pe factură") {
            for (y in x.continut.linii) Rand(y.nume, "${Cantitate.text(y.cant)} ${y.um} × ${Bani(y.pret).text}", y.suma.text.replace("-", "−"))
            Pereche("Emisă", ziuaDin(f.emisa)); if (f.tip == "factura") f.scadenta?.let { Pereche("De plătit până la", ziuaDin(it)) }
            x.continut.totalLei?.let { Pereche("În lei, la cursul BNR ${x.continut.curs}", "${Bani(it).text} lei") }; x.continut.pentru?.let { Pereche("Pentru", it) }; x.continut.referinta?.let { Pereche("Stornează", it) }
        }
        if (f.tip == "factura" && !storn) item { Nota("O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.") }
    }
}

internal class LinieScrisa(nume: String = "", um: String = "buc", cant: String = "1", pret: String = "", produs: String? = null) {
    var nume by mutableStateOf(nume); var um by mutableStateOf(um); var cant by mutableStateOf(cant); var pret by mutableStateOf(pret); var produs by mutableStateOf(produs)
    val linie get() = LinieFactura(nume, um.ifBlank { "buc" }, Cantitate.citeste(cant) ?: 0, Bani.citeste(pret)?.valoare ?: 0, produs)
}
/** Factura în lucru. Supraviețuiește rotirii ecranului și drumului până la setările facturilor. */
internal class Ciorna : androidx.lifecycle.ViewModel() {
    var gata by mutableStateOf(false); var clienti by mutableStateOf(emptyList<ParteFactura>()); var produse by mutableStateOf(emptyList<ProdusFacturare>())
    var tip by mutableStateOf("factura"); var client by mutableStateOf(ParteFactura()); var ales by mutableStateOf(false); var cautat by mutableStateOf(""); val linii = mutableStateListOf(LinieScrisa())
    /** Clientul ales nu are adresa întreagă: rămân la vedere câmpurile, până alege altul. */ var completeaza by mutableStateOf(false)
    var emisa by mutableStateOf(Zi.azi()); var scadenta by mutableStateOf(Zi.azi()); var serie by mutableStateOf<String?>(null); var moneda by mutableStateOf("RON"); var curs by mutableStateOf(""); var cereCurs by mutableStateOf(false); var mentiuni by mutableStateOf(""); var model by mutableStateOf(""); var culoare by mutableStateOf<String?>(null)
    var cheie = cheieNoua(); /** Încasarea din bancă pentru care se face factura. */ var dinBanca by mutableStateOf<Operatiune?>(null)
    /** Clientul ales nu avea email: câmpul rămâne la vedere și după ce se scrie în el. */ var cereEmail by mutableStateOf(false)
    /** Ce s-a cerut la deschidere. Se ia o singură dată, ca să nu ajungă pe altă factură. */ var luat = false; var bancaCeruta: Operatiune? = null; var clientCerut: ParteFactura? = null
    /** Se emite acum, chiar dacă ecranul a fost refăcut între timp, și factura ieșită, spre care se pleacă. */ var seEmite by mutableStateOf(false); var emisId by mutableStateOf<String?>(null)
    fun alege(y: ParteFactura) { val x = y.cuJudetBun(); client = x; ales = true; completeaza = x.lipsaAdresei != null; cereEmail = '@' !in x.email }
    fun document(dinProforma: String?, peste: Boolean = false) = DocumentNou(tip, client, linii.map { it.linie }, emisa, scadenta, serie, moneda, curs, mentiuni, model, dinProforma, peste, cheie, culoare)
    val total get() = linii.map { it.linie }.totalFactura(); val valuta get() = if (moneda == "RON") "lei" else moneda
}

@Composable fun DocumentNouEcran(nav: NavHostController, dinProforma: String?) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    val s = androidx.lifecycle.viewmodel.compose.viewModel<Ciorna>()
    var rand by remember { mutableStateOf<LinieScrisa?>(null) }; var previz by remember { mutableStateOf(false) }; var confirma by remember { mutableStateOf(false) }; var detalii by remember { mutableStateOf<String?>(null) }; var email by remember { mutableStateOf(true) }
    fun porneste() = l.citeste {
        if (!s.luat) { s.luat = true; s.bancaCeruta = d.pentruIncasare; s.clientCerut = d.pentruClient; d.pentruIncasare = null; d.pentruClient = null }
        d.iaFacturare(); val f = d.facturare!!
        // Fără facturare pornită aici, factura se face în Oblio, dacă e legat; altfel se pun întâi datele de pe factură.
        if (!f.gata) { nav.navigate(if (!d.cont.areFacturare || runCatching { d.contOblio() }.getOrNull() != null) "facturanoua" else "datefactura") { popUpTo("docnou/{din}") { inclusive = true } }; return@citeste }
        if (s.gata) { if (s.serie == null) s.serie = f.seriiDe(s.tip).firstOrNull()?.serie; return@citeste }
        s.clienti = d.clientii(); s.produse = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")); s.emisa = f.ziua(d.azi); s.scadenta = s.emisa.plus(f.scadentaZile); s.mentiuni = f.mentiuni; s.model = f.model; s.culoare = f.culoare; s.linii[0].um = f.um; s.serie = f.seriiDe(s.tip).firstOrNull()?.serie
        if (dinProforma != null) { val (p, x) = DetaliiFactura.dinJson(d.cont.api("GET", "/facturi/$dinProforma")); s.alege(x.continut.client); s.moneda = p.moneda; s.mentiuni = x.continut.mentiuni; s.linii.clear(); s.linii.addAll(x.continut.linii.map { LinieScrisa(it.nume, it.um, Cantitate.text(it.cant), Bani(it.pret).text, it.produs) }) }
        s.clientCerut?.let { s.alege(it) }
        s.bancaCeruta?.let { o -> s.dinBanca = o; val c = s.clienti.firstOrNull { it.nume.simplificat == o.explicatie.simplificat }; if (c != null) s.alege(c) else { s.cautat = o.explicatie; s.client = ParteFactura(nume = o.explicatie) }; s.linii[0].pret = o.suma.text; s.scadenta = s.emisa }
        s.gata = true
    }
    LaunchedEffect(Unit) { porneste() }
    LaunchedEffect(s.emisId) { s.emisId?.let { nav.navigate("doc/$it") { popUpTo("docnou/{din}") { inclusive = true } } } }
    fun emite(n: DocumentNou, cuEmail: Boolean): Unit = l.fa {
        if (s.seEmite || s.emisId != null) return@fa; s.seEmite = true
        try { withContext(NonCancellable) {
            val x = DetaliiFactura.dinJson(d.cont.api("POST", "/facturi", n.json())).first; val banca = s.dinBanca; s.dinBanca = null
            // De aici factura există. Un pas care nu merge se spune, dar omul ajunge oricum la ea, ca să nu o emită a doua oară.
            var mesaj = "${x.document} e emisă"; val necazuri = mutableListOf<String>()
            suspend fun incearca(ce: String?, f: suspend () -> Unit) = try { f(); true } catch (e: Cont.RaspunsTarziu) { throw e } catch (e: Exception) { if (ce != null) necazuri += "$ce ${e.mesaj}"; false }
            incearca(null) { d.iaFacturare() }
            // Banii erau deja în bancă: plata se trece pe factură, iar încasarea din registru îi ia numărul.
            if (banca != null && x.tip == "factura" && x.moneda == "RON" && banca.suma.valoare <= x.total) {
                val a = incearca("Plata nu s-a trecut pe ea.") { d.cont.api("POST", "/facturi/${x.id}/incasare", buildJsonObject { put("data", banca.data.iso); put("suma", banca.suma.valoare); put("tip", if (banca.mod == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"); put("document", x.document) }.toString()) }
                val b = incearca("Încasarea din registru nu i-a luat numărul.") { d.modifica { it.modificaIncasare(banca.id, banca.data, x.document, banca.explicatie, banca.suma, banca.mod, true) } }
                if (a && b) mesaj += if (banca.suma.valoare == x.total) " și plătită" else " și încasată parțial"
            }
            incearca(null) { d.reiaProprii() }
            if (cuEmail && incearca("Emailul nu a plecat.") { d.cont.api("POST", "/facturi/${x.id}/trimite", corp("catre" to n.client.email.trim())) }) mesaj += ". Emailul a plecat."
            if (necazuri.isNotEmpty()) d.dupaEmitere = "${x.document} e emisă, dar: " + necazuri.joinToString(" ") else context.spune(mesaj)
            s.emisId = x.id   // cheia rămâne aceeași: dacă se mai cere o dată, serverul întoarce tot factura asta
        } } catch (e: Cont.Refuz) {
            if (e.date.has("cereCurs")) s.cereCurs = true
            val st = e.date.optJSONArray("lipsaStoc") ?: throw e
            intreaba.value = Intrebare("Nu ai destul în stoc", (0 until st.length()).joinToString("\n") { st.getJSONObject(it).let { y -> "${y.getString("nume")}: ai ${Cantitate.text(y.getLong("ai"))}, vinzi ${Cantitate.text(y.getLong("vrei"))} ${y.getString("um")}." } } + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.", "Emite oricum", false) { emite(n.copy(pesteStoc = true), cuEmail) }
        } finally { s.seEmite = false }
    }
    val schimbat = s.gata && dinProforma == null && (s.client.nume.isNotEmpty() || s.linii.any { it.nume.isNotEmpty() || it.pret.isNotEmpty() }); val inchide = iesire(nav, schimbat && !previz)
    Intreaba(intreaba)
    val f = d.facturare; val proforma = s.tip == "proforma"; val nr = f?.seriiDe(s.tip)?.firstOrNull { it.serie == s.serie }?.text
    fun cere() { l.erori.incearca { val n = s.document(dinProforma); (n.lipsa ?: if (s.serie == null) "Adaugă întâi o serie, din Datele tale și seriile." else if (s.linii.any { Cantitate.citeste(it.cant) == null }) "Verifică numărul de bucăți." else null)?.let { throw EroareCuMesaj(it) }; email = f?.trimite == true && '@' in n.client.email; confirma = true } }
    if (confirma) Foaie({ confirma = false }) { val are = f?.trimite == true && '@' in s.client.email
        H2("Emiți ${if (proforma) "proforma" else "factura"} ${nr.orEmpty()}?".replace(" ?", "?"), if (proforma) "Proforma e doar o ofertă, nu ajunge la ANAF." else "După emitere nu se mai schimbă. Dacă e greșită, o stornezi și faci alta.")
        DeEmis(s.client.nume.trim(), s.client.email.ifBlank { s.client.detaliu }, s.total, s.moneda.takeIf { it != "RON" })
        if (are) Comutator("Trimite-i PDF-ul pe email", email, margini = 0.dp) { email = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Mai verific", m = Modifier.weight(1f)) { confirma = false }; Buton("Emite", Icons.Outlined.Check, 'p', Modifier.weight(1f)) { confirma = false; emite(s.document(dinProforma), are && email) } }
    }
    rand?.let { x -> RandFactura(x, s, f, { rand = null }) { s.linii.remove(x); if (s.linii.isEmpty()) s.linii += LinieScrisa(um = f?.um ?: "buc"); rand = null } }
    when (detalii) {
        "serie" -> Foaie({ detalii = null }) { H2("Seria și numărul"); for (x in f?.seriiDe(s.tip).orEmpty()) Optiune(x.text, if (x.implicita) "Se alege singură" else null, x.serie == s.serie) { s.serie = x.serie; detalii = null }; ButonLat("Adaugă o serie", Icons.Outlined.Add, 'g') { detalii = null; nav.du("datefactura") } }
        "moneda" -> Foaie({ detalii = null }, { ButonLat("Gata", fel = 'p') { detalii = null } }) { H2("Moneda și mențiunile"); Segmente(s.moneda, listOf("RON" to "Lei", "EUR" to "Euro", "USD" to "Dolari")) { s.moneda = it }
            if (s.moneda != "RON" && s.cereCurs) CampText("Cursul BNR", s.curs, ZECIMALE, sugestie = "5,0000") { s.curs = it }; CampText("Mențiuni", s.mentiuni, sugestie = "Apar jos, pe factură") { s.mentiuni = it } }
        "emisa" -> AlegeZiua(s.emisa, f?.ziua(d.azi), { detalii = null }) { s.emisa = it; if (s.scadenta < it) s.scadenta = it }
        "scadenta" -> AlegeZiua(s.scadenta, null, { detalii = null }) { s.scadenta = it }
    }
    if (previz && f != null) { BackHandler { previz = false }
        Ecran("Așa o vede clientul", { previz = false }, jos = { Buton("Înapoi la factură", m = Modifier.weight(1f)) { previz = false }; Buton("Emite", Icons.AutoMirrored.Outlined.Send, 'p', Modifier.weight(1f), lucreaza = l.merge || s.seEmite) { cere() } }) {
            item { FoaiePdf("/facturi/pdf", s.document(dinProforma).copy(linii = s.linii.map { it.linie.copy(nume = it.nume.ifBlank { "Produs sau serviciu" }, cant = Cantitate.citeste(it.cant) ?: 1000) }).json(true)) { if (it) s.cereCurs = true } }
            item { Modele(f, s.model) { s.model = it } }
            item { CulorileFacturii(f, s.culoare) { s.culoare = it } }
        }; return }
    Ecran(if (proforma) "Proformă nouă" else "Factură nouă", { if (!l.merge) inchide() }, act = { T("Renunță", Modifier.clip(RoundedCornerShape(10.dp)).clickable(!l.merge, role = Role.Button) { inchide() }.padding(6.dp, 12.dp), 15, 700, cul.prim) }, bara = if (!s.gata) null else ({ BaraTotal("Total, fără TVA", s.total, s.moneda.takeIf { it != "RON" }, "Emite", l.merge || s.seEmite || s.emisId != null) { cere() } })) {
        if (!s.gata || f == null) { if (l.incarca) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Factura nu a pornit", "Verifică internetul și încearcă din nou.") }; item { ButonLat("Încearcă din nou", Icons.Outlined.Refresh) { porneste() } } }; return@Ecran }
        if (dinProforma == null) item { Segmente(s.tip, listOf("factura" to "Factură", "proforma" to "Proformă")) { s.tip = it; s.serie = f.seriiDe(it).firstOrNull()?.serie } }
        s.dinBanca?.let { o -> item { Column { Nota("Pentru încasarea de ${o.suma.text} lei din ${o.data.text}. " + if (proforma || s.moneda != "RON" || s.total < o.suma) "Nu se leagă de documentul acesta: trebuie o factură în lei, cel puțin cât încasarea." else if (s.total == o.suma) "După emitere, factura rămâne plătită și încasarea îi ia numărul." else "După emitere, factura rămâne încasată parțial și încasarea îi ia numărul."); Buton("Nu e pentru ea", null, 'g', inalt = 44.dp, marime = 14.5) { s.dinBanca = null } } } }
        s.client.atentie?.let { item { Atentie(it) } }
        if (s.ales) cart { CardClient(s.client.nume, listOf(s.client.cui, s.client.oras).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Client" }) { s.client = ParteFactura(); s.ales = false; s.cautat = "" }
            if (s.completeaza && !proforma) Campuri { CampParte(s.client, f, "") { s.client = it } } else if (f.trimite && s.cereEmail) Campuri { CampText("Email, ca să i-o poți trimite", s.client.email, EMAIL, sugestie = "nume@exemplu.ro") { s.client = s.client.copy(email = it) } } }
        else cart("Client", linie = false) {
            Campuri(4.dp, 10.dp) { CampText("Nume sau CUI", s.cautat) { t -> s.cautat = t; val c = t.trim(); s.client = if (c.uppercase().removePrefix("RO").trim().let { x -> x.isNotEmpty() && x.all { y -> y in '0'..'9' } }) s.client.copy(cui = c, nume = "") else s.client.copy(nume = t, cui = "") }
                if (s.client.cui.isNotEmpty()) ButonLat("Ia datele de la ANAF", Icons.Outlined.Download, 'p', cifValid(s.client.cui), l.merge) { l.fa { s.alege(d.laAnaf(s.client.cui)) } } }
            val c = s.cautat.trim().simplificat; val g = if (c.length >= 2 || s.clienti.size <= 5) s.clienti.filter { c in it.nume.simplificat || c in it.cui.simplificat }.take(5) else emptyList()
            for (x in g) Rand(x.nume, x.detaliu, ico = { Litera(x.nume, 40.dp, cul.pal, cul.text) }) { s.alege(x) }
            if (s.client.cui.isEmpty() && s.client.nume.trim().length >= 2 && g.none { it.nume.simplificat == c }) Campuri { Nota("Persoană fizică sau firmă din afara țării. Pentru o firmă din România scrie CUI-ul."); CampParte(s.client, f, "") { s.client = it } }
        }
        cart {
            for (x in s.linii) if (x.nume.isBlank() && x.pret.isBlank()) Rand("Ce facturezi", "Alegi un produs sau scrii tu", ico = { Patrat(Icons.Outlined.ShoppingCart, 1, 40.dp) }, sageata = true) { rand = x }
                else Rand(x.nume.ifBlank { "Scrie ce facturezi" }, "${x.cant} ${x.um} × ${x.pret.ifBlank { "0,00" }}", x.linie.suma.text, sageata = true, rosu = x.nume.isBlank()) { rand = x }
            RandAdauga("Adaugă un rând") { val x = LinieScrisa(um = f.um); s.linii += x; rand = x }
        }
        cart {
            Rand(nr ?: "Adaugă o serie", "Seria și numărul", sageata = true, rosu = nr == null) { if (f.seriiDe(s.tip).isEmpty()) nav.du("datefactura") else detalii = "serie" }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                @Composable fun zi(z: Zi, t: String, capat: Boolean, m: Modifier, a: () -> Unit) = Column(m.fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Schimbă data", onClick = a).heightIn(min = 60.dp).padding(18.dp, 11.dp).semantics(mergeDescendants = true) { }, Arrangement.Center, if (capat) Alignment.End else Alignment.Start) { T(ziLunga(z, s.emisa), gros = 650, rand = 1.3); T(t, marime = 14, c = cul.stins, aliniat = if (capat) TextAlign.End else null, rand = 1.35) }
                zi(s.emisa, "Emisă", false, Modifier.weight(1f)) { detalii = "emisa" }; zi(s.scadenta, "De plătit până la", true, Modifier.weight(1.2f)) { detalii = "scadenta" }
            }
            Rand((if (s.moneda == "RON") "Lei" else if (s.moneda == "EUR") "Euro" else "Dolari") + if (s.mentiuni.isBlank()) ", fără mențiuni" else ", cu mențiuni", if (s.moneda != "RON" && s.cereCurs && s.curs.isBlank()) "Scrie cursul BNR" else "Moneda și mențiunile", sageata = true, rosu = s.moneda != "RON" && s.cereCurs && s.curs.isBlank()) { detalii = "moneda" }
        }
        item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).clickable(role = Role.Button) { previz = true }.heightIn(min = 52.dp).padding(16.dp, 13.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Visibility, null, Modifier.size(24.dp)); T("Vezi cum o primește clientul", Modifier.weight(1f), gros = 700); Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp)) } }
    }
}

/** Un rând din factură: ce, cât, cu ce preț. */
@Composable private fun RandFactura(x: LinieScrisa, s: Ciorna, f: Facturare?, inchide: () -> Unit, sterge: () -> Unit) = Foaie(inchide, { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Buton("Șterge", Icons.Outlined.Delete, 'r', Modifier.weight(1f), margini = 10.dp, apasa = sterge); Buton("Gata", fel = 'p', m = Modifier.weight(1.5f), apasa = inchide) } }) {
    H2("Ce facturezi"); CampText("Produs sau serviciu", x.nume) { x.nume = it; x.produs = null }
    val c = x.nume.trim().simplificat; val p = s.produse.filter { it.nume != x.nume && (c.length < 2 || x.produs != null || c in it.nume.simplificat) }.take(if (c.length >= 2 && x.produs == null) 4 else 6)
    if (p.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { T(if (c.length >= 2 && x.produs == null) "Din lista ta" else "Folosite des", marime = 13, gros = 600, c = cul.stins); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (y in p) Filtru(y.nume, false, true) { x.nume = y.nume; x.um = y.um; x.pret = pretScris(y.pret); x.produs = y.id } } }
    s.produse.firstOrNull { it.id != null && it.id == x.produs && it.stoc && f?.stoc == true }?.let { Nota("În stoc ${Cantitate.text(it.cantitate)} ${it.um}. Scade singur la emitere.", Icons.Outlined.Inventory2) }
    if (literaMare() || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) { Doua({ m -> CampCantitate("Cantitate", x.cant, m) { x.cant = it } }) { m -> CampUnitate(x.um, m) { x.um = it } }; CampBani("Preț, ${s.valuta}", x.pret) { x.pret = it } }
    else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) { CampCantitate("Cantitate", x.cant, Modifier.weight(1.3f)) { x.cant = it }; CampUnitate(x.um, Modifier.weight(1f)) { x.um = it }; CampBani("Preț, ${s.valuta}", x.pret, Modifier.weight(1.2f)) { x.pret = it } }
    Row(verticalAlignment = Alignment.CenterVertically) { T("Valoare", Modifier.weight(1f), c = cul.stins); if (s.moneda == "RON") SumaMare(x.linie.suma, 28) else NumarMare(x.linie.suma.text, " ${s.moneda}", 26) }
}
/** Unitatea: una din cele obișnuite sau scrisă de om. */
@Composable internal fun CampUnitate(um: String, m: Modifier = Modifier.fillMaxWidth(), schimba: (String) -> Unit) { var liber by remember { mutableStateOf(false) }; val stiute = listOf("buc", "oră", "zi", "lună", "set", "kg", "m", "mp", "km")
    if (liber) CampText("Unitatea", um, m = m) { schimba(it.take(10)) } else Alegere("Unitatea", um, ((if (um in stiute) emptyList() else listOf(um)) + stiute).map { it to it } + ("+" to "Alta…"), m) { if (it == "+") { liber = true; schimba("") } else schimba(it) } }

/** Chiar PDF-ul pe care îl primește clientul, desenat pe ecran. Se cere după o pauză scurtă, iar o cerere refuzată se reia abia la prima schimbare. */
@Composable internal fun FoaiePdf(cale: String, cerere: String, cereCurs: (Boolean) -> Unit = {}) { val d = LocalDepozit.current; val c = LocalContext.current
    var pagini by remember { mutableStateOf<List<Bitmap>>(emptyList()) }; var octeti by remember { mutableStateOf<ByteArray?>(null) }; var necaz by remember { mutableStateOf<String?>(null) }; var asteapta by remember { mutableStateOf(true) }; var prima by remember { mutableStateOf(true) }
    LaunchedEffect(cerere) { asteapta = true; if (!prima) delay(350); prima = false
        try { val b = d.cont.fisier("POST", cale, cerere); octeti = b; necaz = null; pagini = Atasament.pagini(c, b) } catch (e: CancellationException) { throw e } catch (e: Exception) { if ((e as? Cont.Refuz)?.date?.has("cereCurs") == true) cereCurs(true); necaz = if (octeti != null && e !is java.io.IOException) "Foaia nu se poate desena aici. O deschizi cu butonul de mai jos." else e.mesaj }
        asteapta = false }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        necaz?.let { Atentie((if (pagini.isEmpty()) "" else "Foaia de mai jos nu e la zi. ") + it) }
        Box(contentAlignment = Alignment.Center) {
            if (pagini.isEmpty()) Box(Modifier.fillMaxWidth().aspectRatio(1 / 1.3f).shadow(8.dp, RoundedCornerShape(8.dp)).background(Color.White, RoundedCornerShape(8.dp)))
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { for ((i, p) in pagini.withIndex()) Image(p.asImageBitmap(), "Factura, pagina ${i + 1}", Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.FillWidth) }
            if (asteapta) CircularProgressIndicator(Modifier.size(34.dp), Cobalt)
        }
        octeti?.let { b -> val l = rememberLucru(); Buton("Deschide PDF", Icons.Outlined.OpenInNew, 'g', Modifier.fillMaxWidth(), inalt = 44.dp, marime = 15) { l.fa { Export.deschide(c, fisier(c, "previzualizare.pdf", b)) } } }
    }
}
@Composable internal fun Modele(f: Facturare, ales: String, alege: (String) -> Unit) = if (f.modele.size <= 4) Segmente(ales, f.modele.map { it.cheie to it.nume }) { alege(it) } else Filtre(ales, f.modele.map { it.cheie to it.nume }, alege)
@Composable internal fun CulorileFacturii(f: Facturare, aleasa: String?, alege: (String) -> Unit) = Row(Modifier.fillMaxWidth().selectableGroup()) { for (c in f.culori) { val a = c == aleasa
    Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).selectable(a, role = Role.RadioButton) { alege(c) }.semantics { contentDescription = "Culoarea ${NUME_CULORI[c.lowercase()] ?: c}" }, Alignment.Center) { Box(Modifier.size(40.dp).border(if (a) 2.5.dp else 1.dp, if (a) cul.text else cul.linie, CircleShape).padding(5.dp).clip(CircleShape).background(Color(android.graphics.Color.parseColor(c)))) } } }
private val NUME_CULORI = mapOf("#2337e0" to "albastru", "#11132b" to "cerneală", "#0f766e" to "turcoaz", "#15803d" to "verde", "#b45309" to "ocru", "#b91c1c" to "roșu", "#7e22ce" to "mov", "#be185d" to "roz")

/** Datele unei părți: aceleași câmpuri la furnizor și la client. */
@Composable internal fun CampParte(p: ParteFactura, f: Facturare, nume: String, schimba: (ParteFactura) -> Unit) {
    if (nume == "denumire") CampText("Numele de pe factură", p.denumire) { schimba(p.copy(denumire = it)) } else if (nume == "nume") CampText("Nume", p.nume) { schimba(p.copy(nume = it)) }
    CampText("Strada și numărul", p.adresa) { schimba(p.copy(adresa = it)) }
    Doua({ m -> CampText(if (p.judet == "B") "Sectorul" else "Localitatea", p.oras, m = m) { schimba(p.copy(oras = it)) } }) { m -> if (p.tara == "RO") Alegere("Județul", p.judet, listOf("" to "Alege") + f.judete.toList().sortedBy { it.second }, m) { schimba(p.copy(judet = it)) } else Alegere("Țara", p.tara, Facturare.TARI, m) { schimba(p.copy(tara = it, judet = "")) } }
    if (nume != "denumire" && p.tara == "RO") Doua({ m -> Alegere("Țara", p.tara, Facturare.TARI, m) { schimba(p.copy(tara = it, judet = "")) } }) { m -> CampText("Telefon", p.telefon, KeyboardOptions(keyboardType = KeyboardType.Phone), m = m) { schimba(p.copy(telefon = it)) } } else CampText("Telefon", p.telefon, KeyboardOptions(keyboardType = KeyboardType.Phone)) { schimba(p.copy(telefon = it)) }
    CampText("Email", p.email, EMAIL) { schimba(p.copy(email = it)) }
}
