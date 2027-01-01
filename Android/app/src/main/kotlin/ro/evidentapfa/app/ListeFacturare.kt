package ro.evidentapfa.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import ro.evidentapfa.core.*
import java.io.ByteArrayOutputStream

/** Ce se pune o dată și se folosește la fiecare factură. */
@Composable fun FacturareEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); val context = LocalContext.current; val oblio = remember { runCatching { d.contOblio() }.getOrNull() }
    var clienti by remember { mutableStateOf<Int?>(null) }; var produse by remember { mutableStateOf<List<ProdusFacturare>?>(null) }
    LaunchedEffect(Unit) { l.citeste { d.iaFacturare(); if (d.facturare?.gata == true) { clienti = d.clientii().size; produse = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")) } } }
    fun pune(x: Facturare) = l.fa { d.cont.api("PUT", "/facturare", x.json()); d.iaFacturare() }
    Ecran("Pentru facturi", { if (!l.merge) nav.inapoi() }) {
        val f = d.facturare ?: run { item { if (l.incarca) Roata() else Gol(Icons.Outlined.ErrorOutline, "Setările nu au venit", "Verifică internetul și deschide din nou.") }; return@Ecran }
        if (!f.gata) { item { Gol(Icons.Outlined.Description, "Pui o dată datele tale", "CUI-ul, seria și sigla. După aceea o factură durează sub un minut.") }; item { ButonLat("Pornește facturarea", fel = 'p') { nav.du(if (d.cont.acces) "datefactura" else "abonament") } }; return@Ecran }
        cart {
            Rand("Clienți", clienti?.let { if (it == 0) "Se țin minte singuri, de la prima factură" else "$it, cu date gata puse" } ?: "Cu date gata puse", ico = { Patrat(Icons.Outlined.AccountCircle) }, sageata = true) { nav.du("clienti") }
            val gata = produse.orEmpty().count { f.stoc && it.stoc && it.cantitate <= 3_000 }
            Rand(if (f.stoc) "Produse și stoc" else "Produse și servicii", produse?.let { (if (it.isEmpty()) "Ce facturezi se ține minte singur" else "${it.size}") + if (gata == 0) (if (it.isEmpty()) "" else ", cu preț") else if (gata == 1) ", unul se termină" else ", $gata se termină" } ?: "Cu preț și unitate", ico = { Patrat(Icons.Outlined.ShoppingCart) }, sageata = true) { nav.du("produse") }
        }
        cart {
            Rand("Cum arată factura", listOfNotNull(f.modele.firstOrNull { it.cheie == f.model }?.nume, if (f.sigla != null) "cu siglă" else "fără siglă").joinToString(", "), ico = { Patrat(Icons.Outlined.Visibility) }, sageata = true) { nav.du("model") }
            Rand("Datele tale și seriile", f.seriiDe("factura").firstOrNull()?.let { "Urmează ${it.text}" } ?: "Adaugă o serie", ico = { Patrat(Icons.Outlined.Settings) }, sageata = true) { nav.du("datefactura") }
            if (f.anaf.disponibil) { val alt = f.anaf.legat && f.anaf.cui != f.emitent.cui; Rand("SPV, e-Factura", if (alt) "Legat pe alt CUI" else if (f.anaf.legat) "Conectat" else if (f.anaf.expirat) "Legătura a expirat" else "Neconectat", ico = { Patrat(Icons.Outlined.VerifiedUser, if (f.anaf.legat && !alt) 0 else 1) }, sageata = true) { nav.du("spv") } }
        }
        cart("La fiecare factură") {
            if (f.anaf.disponibil) Comutator("Trimite singură în SPV", f.anaf.legat && f.trimiteSPV, if (f.anaf.legat) "Pleacă imediat după emitere" else "După ce conectezi SPV", f.anaf.legat && !l.merge) { pune(f.copy(trimiteSPV = it)) }
            Comutator("Țin și stocul", f.stoc, "Scade la fiecare factură, se întoarce la storno", !l.merge) { pune(f.copy(stoc = it)) }
        }
        if (oblio != null) cart { Rand("Adu clienții din Oblio", "Numele, CUI-ul și adresa lor", ico = { Patrat(Icons.Outlined.Download) }, activ = !l.merge) { l.fa { val t = d.oblio.autentifica(oblio.email, oblio.cheie); var n = 0; for (b in d.oblio.clienti(t, oblio.firma.cif).chunked(500)) n += Json.parseToJsonElement(d.cont.api("POST", "/facturare/import", MutareOblio.clienti(b))).jsonObject.getValue("aduse").jsonPrimitive.int; clienti = d.clientii().size; context.spune(if (n == 1) "Un client adus din Oblio" else "${cate(n, "clienți")} aduși din Oblio") } } }
    }
}

/** Datele de pe factură, seriile și termenul de plată. La prima deschidere, de aici pornește facturarea. */
@Composable fun DateFacturaEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var f by remember { mutableStateOf<Facturare?>(null) }; var initial by remember { mutableStateOf<Facturare?>(null) }; var serie by remember { mutableStateOf("TC") }; var nr by remember { mutableStateOf("1") }; var tipNou by remember { mutableStateOf<String?>(null) }; var serieNoua by remember { mutableStateOf("") }; var numarNou by remember { mutableStateOf("1") }
    suspend fun puneSerie(tip: String, s: String, n: Int, implicita: Boolean = false, inchisa: Boolean = false) { d.cont.api("PUT", "/facturare/serie", buildJsonObject { put("tip", tip); put("serie", s); put("urmator", n); put("implicita", implicita); put("inchisa", inchisa) }.toString()) }
    suspend fun dupaServer() { d.iaFacturare(); val n = d.facturare!!; f = f!!.copy(serii = n.serii); initial = initial!!.copy(serii = n.serii) }
    LaunchedEffect(Unit) { l.citeste {
        d.iaFacturare(); var x = d.facturare!!
        if (!x.gata) { val e = d.evidenta?.firma; var p = ParteFactura(cui = e?.cui.orEmpty(), denumire = e?.denumire ?: d.evidenta?.nume.orEmpty(), regCom = e?.regCom.orEmpty(), email = d.cont.stare?.email.orEmpty()); if (cifValid(p.cui)) try { val a = d.laAnaf(p.cui); p = p.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet) } catch (_: java.io.IOException) { }; x = x.copy(emitent = p) }
        f = x; initial = x
    } }
    fun salveaza() { l.fa {
        val x = f ?: return@fa; x.lipsa?.let { throw EroareCuMesaj(it) }; val prima = x.seriiDe("factura").isEmpty(); val n = nr.toIntOrNull(); if (prima && (serie.isBlank() || n == null || n < 1)) throw EroareCuMesaj("Scrie seria și de la ce număr pornești.")
        // Modelul, culoarea și comutatoarele au ecranele lor: se păstrează cele de acum de pe server.
        val y = d.facturare?.takeIf { it.gata }?.copy(emitent = x.emitent, mentiuni = x.mentiuni, scadentaZile = x.scadentaZile, um = x.um) ?: x
        d.cont.api("PUT", "/facturare", y.json()); if (prima) { val b = serie.trim().uppercase(); puneSerie("factura", b, n!!); if (x.serii.none { it.tip == "proforma" }) puneSerie("proforma", "${b.take(9)}P", 1); if (x.serii.none { it.tip == "chitanta" }) puneSerie("chitanta", "${b.take(9)}C", 1) }
        d.iaFacturare(); d.reiaProprii(); initial = f; context.spune("Salvat"); nav.popBackStack()
    } }
    val inchide = iesire(nav, f != initial); val x = f; val prima = x?.gata == false
    Intreaba(intreaba)
    tipNou?.let { t -> Foaie({ tipNou = null }) { H2("Serie nouă"); Segmente(t, listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe")) { tipNou = it }
        Doua({ m -> CampText("Seria", serieNoua, m = m) { serieNoua = it.take(10) } }) { m -> CampText("Pornește de la numărul", numarNou, CIFRE, m = m) { numarNou = it } }
        ButonLat("Adaugă seria", Icons.Outlined.Check, 'p', serieNoua.isNotBlank() && numarNou.toIntOrNull() != null, l.merge) { l.fa { puneSerie(t, serieNoua, numarNou.toInt()); tipNou = null; dupaServer() } } } }
    Ecran(if (prima) "Pornește facturarea" else "Datele tale și seriile", { if (!l.merge) inchide() }, jos = if (x == null) null else ({ Buton(if (prima) "Gata, pot factura" else "Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1f), lucreaza = l.merge) { salveaza() } })) {
        if (x == null) { if (l.incarca) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Datele nu au venit", "Verifică internetul și deschide din nou.") } }; return@Ecran }; val e = x.emitent
        cart("Pe factură", linie = false) { Campuri(4.dp, 18.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) { CampText("CUI", e.cui, CIFRE, m = Modifier.weight(1f)) { f = x.copy(emitent = e.copy(cui = it.trim())) }; Buton("De la ANAF", Icons.Outlined.Download, inalt = 50.dp, marime = 15, margini = 14.dp, activ = cifValid(e.cui) && !l.merge) { l.fa { val a = d.laAnaf(e.cui); f = f!!.copy(emitent = f!!.emitent.copy(denumire = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet)) } } }
            CampParte(e, x, "denumire") { f = x.copy(emitent = it) }; CampText("IBAN", e.iban) { f = x.copy(emitent = e.copy(iban = it)) }
            CampText("Banca", e.banca) { f = x.copy(emitent = e.copy(banca = it)) }; CampText("Registrul Comerțului", e.regCom) { f = x.copy(emitent = e.copy(regCom = it)) }
        } }
        if (x.seriiDe("factura").isEmpty()) { cart("Seria facturilor", linie = false) { Campuri(4.dp, 18.dp) { Doua({ m -> CampText("Seria", serie, m = m) { serie = it.take(10) } }) { m -> CampText("Pornește de la numărul", nr, CIFRE, m = m) { nr = it } } } }; item { Nota("Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") } }
        else cart("Serii") {
            for ((tip, nume) in listOf("factura" to "Facturi", "proforma" to "Proforme", "chitanta" to "Chitanțe")) for (s in x.seriiDe(tip)) Rand(s.serie, if (s.implicita && x.seriiDe(tip).size > 1) "$nume, se alege singură" else nume, dr = { Et("Urmează ${s.text}", 'b') }, sageata = true, activ = !l.merge) { intreaba.value = Intrebare(s.serie, if (s.implicita) "Seria aceasta se alege singură la documentele noi. O poți scoate; documentele emise rămân." else "O faci seria care se alege singură?", if (s.implicita) "Scoate seria" else "Alege-o", s.implicita) { l.fa { puneSerie(tip, s.serie, s.urmator, !s.implicita, s.implicita); dupaServer() } } }
            RandAdauga("Adaugă o serie", !l.merge) { tipNou = "factura"; serieNoua = ""; numarNou = "1" }
        }
        cart("La fiecare factură") { Pas("Termen de plată: ${zile(x.scadentaZile)}", x.scadentaZile, 0..365, 5) { f = x.copy(scadentaZile = it) }; if (prima) Comutator("Țin și stocul", x.stoc, "Dacă vinzi marfă: scade la fiecare factură") { f = x.copy(stoc = it) }; Campuri(12.dp) { CampText("Mențiuni", x.mentiuni, sugestie = "Apar jos, pe factură") { f = x.copy(mentiuni = it) } } }
        if (prima) item { Nota("Modelul, culoarea și sigla le alegi după aceea, din rotița de la Facturi.") }
    }
}

/** Sigla, micșorată și pusă pe alb: PDF-ul primește doar JPEG. */
fun siglaJpeg(b: ByteArray): ByteArray {
    val i = try { Atasament.imagine(b) } catch (_: Exception) { throw EroareCuMesaj("Poza nu se poate citi. Încearcă un fișier PNG sau JPG.") }
    val k = minOf(1f, 600f / maxOf(i.width, i.height)); val r = Bitmap.createBitmap(maxOf(1, (i.width * k).toInt()), maxOf(1, (i.height * k).toInt()), Bitmap.Config.ARGB_8888)
    Canvas(r).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(i, null, android.graphics.Rect(0, 0, r.width, r.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
    return ByteArrayOutputStream().also { r.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}
/** Modelul, culoarea și sigla, văzute pe o factură adevărată, cu date de exemplu. */
@Composable fun ModelEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val context = LocalContext.current; val l = rememberLucru(); val iesirea = LocalIesire.current
    var f by remember { mutableStateOf<Facturare?>(null) }; var initial by remember { mutableStateOf<Facturare?>(null) }; var sigla by remember { mutableStateOf<Bitmap?>(null) }; var alegeSigla by remember { mutableStateOf(false) }; var versiune by remember { mutableIntStateOf(0) }
    suspend fun iaSigla() { val b = d.cont.fisier("GET", "/facturare/sigla"); sigla = BitmapFactory.decodeByteArray(b, 0, b.size) }
    LaunchedEffect(Unit) { l.citeste { d.iaFacturare(); f = d.facturare; initial = f; if (f?.sigla != null) iaSigla() } }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) l.fa { val b = withContext(Dispatchers.IO) { siglaJpeg(context.citesteOcteti(u)) }; d.cont.trimiteSigla(b); d.iaFacturare(); iaSigla(); versiune++ } }
    fun cere() { iesirea(); alege.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val inchide = iesire(nav, f != initial); val x = f
    if (alegeSigla) Foaie({ alegeSigla = false }) { H2("Sigla ta"); sigla?.let { s -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(18.dp), Alignment.Center) { Image(s.asImageBitmap(), "Sigla de pe factură", Modifier.heightIn(max = 90.dp).widthIn(max = 240.dp)) } }
        ButonLat("Alege altă poză", Icons.Outlined.Image, activ = !l.merge) { alegeSigla = false; cere() }; ButonLat("Scoate sigla", Icons.Outlined.Delete, 'r', !l.merge) { alegeSigla = false; l.fa { d.cont.api("DELETE", "/facturare/sigla"); sigla = null; d.iaFacturare(); versiune++ } } }
    Ecran("Cum arată factura", { if (!l.merge) inchide() }, jos = if (x == null) null else ({ Buton("Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1f), lucreaza = l.merge) { l.fa { d.cont.api("PUT", "/facturare", d.facturare!!.copy(model = x.model, culoare = x.culoare).json()); d.iaFacturare(); initial = f; context.spune("Salvat"); nav.popBackStack() } } })) {
        if (x == null) { if (l.incarca) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Modelele nu au venit", "Verifică internetul și deschide din nou.") } }; return@Ecran }
        item { key(versiune) { FoaiePdf("/facturi/pdf", buildJsonObject { putJsonArray("linii") { for ((n, c, p) in listOf(Triple("Un serviciu de-al tău", 1000, 120000), Triple("Un produs", 2000, 4500))) addJsonObject { put("nume", n); put("cant", c); put("pret", p) } }; put("emitent", Json.parseToJsonElement(x.emitent.json())); putJsonObject("stil") { put("model", x.model); put("culoare", x.culoare) } }.toString()) } }
        item { Modele(x, x.model) { f = x.copy(model = it) } }
        item { CulorileFacturii(x, x.culoare) { f = x.copy(culoare = it) } }
        cart { Rand("Sigla ta", "Se pune sus, pe factură", ico = { Patrat(Icons.Outlined.PhotoCamera) }, dr = { sigla?.let { Image(it.asImageBitmap(), null, Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White).padding(3.dp).heightIn(max = 38.dp).widthIn(max = 80.dp)) }; T(if (sigla == null) "Alege" else "Schimbă", gros = 700, c = cul.prim) }, activ = !l.merge) { if (sigla == null) cere() else alegeSigla = true } }
    }
}

/** Legătura cu SPV se face de pe calculator, unde e semnătura. De aici se vede starea și se poate opri. */
@Composable fun SpvEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); val context = LocalContext.current; val intreaba = remember { mutableStateOf<Intrebare?>(null) }; val adresa = "https://tincont.electrofield.ro/app/#/facturare"
    LaunchedEffect(Unit) { l.citeste { d.iaFacturare() } }; Intreaba(intreaba); val f = d.facturare; val a = f?.anaf; val alt = a?.legat == true && a.cui != f.emitent.cui
    Ecran(if (a?.legat == true) "SPV, e-Factura" else "Conectează SPV", { nav.inapoi() }) {
        if (f == null || a == null) { if (l.incarca) item { Roata() }; return@Ecran }
        item { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cobalt).padding(22.dp, 24.dp), Arrangement.spacedBy(12.dp)) { Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(46.dp), Portocaliu)
            T(if (alt) "Legat pe alt CUI" else if (a.legat) "SPV e conectat" else if (a.expirat) "Legătura a expirat" else "O faci o dată, de pe calculator", marime = 27, gros = 850, c = Color.White, strans = -.035, rand = 1.1)
            T(if (alt) "Legătura e pentru CUI ${a.cui}, dar pe facturi ai alt CUI, deci nu pleacă la ANAF. Conectează din nou SPV, de pe calculatorul unde ai semnătura." else if (a.legat) "Legătura e pentru CUI ${a.cui}" + (a.pana?.let { ", până pe ${ziua(it)}. Se prelungește singură." } ?: ".") else "Semnătura electronică e acolo. După aceea, facturile pleacă și vin singure, și pe telefon.", c = Color.White) } }
        if (!a.legat || alt) {
            cart { PasiFacuti(listOf(Triple("Deschide ȚinCont pe calculator", "tincont.electrofield.ro, cu același cont", false), Triple("Mergi la Setările facturilor", "Apeși Conectează SPV", false), Triple("Alegi semnătura și scrii codul", "Durează un minut", false))) }
            item { ButonLat("Trimite-mi linkul", Icons.AutoMirrored.Outlined.Send, 'p') { l.erori.incearca { Export.trimiteText(context, adresa) } } }
            item { ButonLat("Copiază adresa", Icons.Outlined.ContentCopy) { context.copiaza("Adresa", adresa) } }
            item { ButonLat("Am conectat, verifică", Icons.Outlined.Refresh, 'g', !l.incarca) { l.citeste { d.iaFacturare(); if (d.facturare?.anaf?.legat != true) throw EroareCuMesaj("SPV nu e conectat încă.") } } }
            item { Nota("Certificatul nu ajunge la noi. ANAF ne dă doar permisiunea, pe care o poți retrage oricând.") }
        }
        if (a.legat) { cart { Comutator("Trimite singură fiecare factură", f.trimiteSPV, "Pleacă imediat după emitere", !l.merge) { v -> l.fa { d.cont.api("PUT", "/facturare", f.copy(trimiteSPV = v).json()); d.iaFacturare() } } }
            item { ButonLat("Deconectează SPV", Icons.Outlined.LinkOff, 'r', !l.merge) { intreaba.value = Intrebare("Deconectezi SPV?", "Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.", "Deconectează") { l.fa { d.cont.api("DELETE", "/spv"); d.iaFacturare() } } } } }
    }
}

@Composable fun ProduseEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); var p by remember { mutableStateOf<List<ProdusFacturare>?>(null) }; var cauta by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { l.citeste { if (d.facturare == null) d.iaFacturare(); p = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")) } }; val stoc = d.facturare?.stoc == true
    Ecran(if (stoc) "Produse și stoc" else "Produse și servicii", { nav.inapoi() }, act = { IB(Icons.Outlined.Add, "Adaugă un produs") { nav.du("produs/nou") } }) {
        val x = p ?: run { if (l.incarca) item { Roata() }; return@Ecran }; if (x.isEmpty()) { item { Gol(Icons.Outlined.ShoppingCart, "Niciun produs încă", "Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") }; return@Ecran }
        item { CampCauta("Nume sau cod", cauta) { cauta = it } }
        val c = cauta.trim().simplificat; val v = x.filter { c in it.nume.simplificat || c in it.cod.simplificat }
        if (v.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt nume.") } else cart { for (y in v) Rand(y.nume, if (y.stoc && stoc) "${Cantitate.text(y.cantitate)} ${y.um} în stoc" else y.um, Bani(y.pret).text, sub2 = if (!y.stoc || !stoc || y.cantitate > 3_000) null else ({ if (y.cantitate <= 0) Et("Terminat", 'o') else Et("Se termină", 'o') })) { nav.du("produs/${y.id}") } }
    }
}
@Composable fun ProdusEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }
    var p by remember { mutableStateOf(ProdusFacturare()) }; var initial by remember { mutableStateOf(p) }; var pret by remember { mutableStateOf("") }; var miscari by remember { mutableStateOf(emptyList<MiscareStoc>()) }; var toate by remember { mutableStateOf(false) }
    /** Mișcarea în curs: true a intrat, false a ieșit. */ var misca by remember { mutableStateOf<Boolean?>(null) }; var cant by remember { mutableStateOf("") }; var cost by remember { mutableStateOf("") }; var zi by remember { mutableStateOf(d.azi) }; var cheie by remember { mutableStateOf(cheieNoua()) }
    suspend fun ia() { if (d.facturare == null) d.iaFacturare(); if (id == "nou") { p = p.copy(um = d.facturare!!.um); initial = p; return }; p = ProdusFacturare.lista(d.cont.api("GET", "/facturare/produse")).firstOrNull { it.id == id } ?: throw EroareCuMesaj("Produsul nu mai există."); initial = p; pret = pretScris(p.pret); if (d.facturare!!.stoc) miscari = MiscareStoc.lista(d.cont.api("GET", "/facturare/miscari/$id")) }
    LaunchedEffect(Unit) { l.citeste { ia() } }
    val inchide = iesire(nav, p != initial || pret != pretScris(initial.pret)); Intreaba(intreaba); val cuStoc = d.facturare?.stoc == true
    misca?.let { intra -> Foaie({ if (!l.merge) misca = null }) { H2(if (intra) "Ce a intrat" else "Ce a ieșit", initial.nume); Segmente(intra, listOf(true to "A intrat", false to "A ieșit")) { misca = it }
        Doua({ m -> CampText("Câte", cant, ZECIMALE, m = m) { cant = it } }) { m -> CampData("Data", zi, d.azi, m) { zi = it } }; if (intra) CampBani("Cât a costat bucata, lei", cost) { cost = it }
        ButonLat(if (intra) "Adaugă în stoc" else "Scoate din stoc", Icons.Outlined.Check, 'p', Cantitate.citeste(cant) != null, l.merge) { l.fa { val n = Cantitate.citeste(cant)!!; d.cont.api("POST", "/facturare/miscare", buildJsonObject { put("produs", id); put("cant", if (intra) n else -n); put("zi", zi.iso); put("cheie", cheie); if (intra) Bani.citeste(cost)?.let { put("pret", it.valoare) } }.toString()); cheie = cheieNoua(); cant = ""; misca = null; val x = p; val y = pret; ia(); p = x.copy(cantitate = p.cantitate); pret = y } } } }
    Ecran(if (id == "nou") "Produs nou" else initial.nume.ifEmpty { "Produs" }, { if (!l.merge) inchide() }, jos = {
        if (id != "nou") Buton("Șterge", Icons.Outlined.Delete, 'r', Modifier.weight(1f), !l.merge && initial.id != null) { intreaba.value = Intrebare("Ștergi ${initial.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { l.fa { d.cont.api("DELETE", "/facturare/produs/$id"); nav.popBackStack() } } }
        Buton("Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1.6f), p.nume.isNotBlank(), l.merge) { l.fa { d.cont.api("PUT", "/facturare/produs", p.copy(pret = if (pret.isBlank()) 0 else Bani.citeste(pret)?.valoare ?: throw EroareCuMesaj("Prețul nu este corect.")).json()); nav.popBackStack() } }
    }) {
        if (id != "nou" && initial.id == null) { if (l.incarca) item { Roata() }; return@Ecran }
        if (id != "nou" && cuStoc && initial.stoc) item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cobalt).padding(20.dp, 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { T("În stoc", gros = 650, c = Color.White); NumarMare(Cantitate.text(p.cantitate), " ${p.um}", 44, Color.White, Modifier.padding(top = 4.dp)) }
            @Composable fun b(i: androidx.compose.ui.graphics.vector.ImageVector, t: String, f: Color, c: Color, a: () -> Unit) = Box(Modifier.size(54.dp).clip(RoundedCornerShape(17.dp)).background(f).clickable(!l.merge, role = Role.Button, onClick = a).semantics { contentDescription = t }, Alignment.Center) { Icon(i, null, Modifier.size(26.dp), c) }
            b(Icons.Outlined.Remove, "A ieșit", Color(0x26FFFFFF), Color.White) { misca = false }; b(Icons.Outlined.Add, "A intrat", Color.White, Cobalt) { misca = true } } }
        cart { Campuri { CampText("Nume", p.nume) { p = p.copy(nume = it) }; Doua({ m -> CampBani("Preț, lei", pret, m) { pret = it } }) { m -> CampUnitate(p.um, m) { p = p.copy(um = it) } }; CampText("Cod", p.cod, sugestie = "dacă ai") { p = p.copy(cod = it) } }; if (cuStoc) Comutator("Are stoc", p.stoc, "Scade la fiecare factură") { p = p.copy(stoc = it) } }
        if (cuStoc && p.stoc && !initial.stoc) item { Nota("După ce salvezi, treci aici câte bucăți ai.") }
        if (miscari.isNotEmpty() && cuStoc) cart("Mișcări") { for (m in if (toate) miscari else miscari.take(30)) Pereche((Zi.iso(m.zi)?.let { scurta(it, d.azi) } ?: m.zi) + ", " + (m.document ?: m.pret?.let { "intrare, ${Bani(it).text} bucata" } ?: if (m.cant > 0) "intrare" else "ieșire"), (if (m.cant > 0) "+" else "−") + Cantitate.text(kotlin.math.abs(m.cant))); if (!toate && miscari.size > 30) RandAdauga("Arată toate mișcările") { toate = true } }
    }
}
private fun cheia(cui: String, nume: String) = cui.uppercase().removePrefix("RO").trim().ifEmpty { nume.simplificat }
private fun List<DocumentFactura>.alLui(x: ParteFactura) = cheia(x.cui, x.nume).let { k -> filter { cheia(it.cui, it.client) == k } }
/** Ce e neplătit în euro sau dolari, de exemplu „1.000,00 EUR”; null dacă nu e nimic. */
private val List<DocumentFactura>.inValuta get() = filter { it.tip == "factura" && it.moneda != "RON" && it.stare != "stornata" && it.rest > 0 }.groupBy { it.moneda }.map { (m, l) -> "${Bani(l.sumOf { it.rest }).text} $m" }.joinToString(" + ").ifEmpty { null }
private val List<DocumentFactura>.dePlata get() = Bani(filter { it.moneda == "RON" && it.tip == "factura" && it.stare != "stornata" }.sumOf { it.rest })
@Composable fun ClientiEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val l = rememberLucru(); var p by remember { mutableStateOf<List<ParteFactura>?>(null) }; var facturi by remember { mutableStateOf<List<DocumentFactura>?>(null) }; var cauta by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { l.citeste { if (d.facturare == null) d.iaFacturare(); p = d.clientii(); facturi = d.toateEmise() } }
    Ecran("Clienți", { nav.inapoi() }, act = { IB(Icons.Outlined.Add, "Client nou") { nav.du("clientf/nou") } }) {
        val x = p ?: run { if (l.incarca) item { Roata() }; return@Ecran }; if (x.isEmpty()) { item { Gol(Icons.Outlined.AccountCircle, "Niciun client încă", "Clienții se țin minte singuri, de la prima factură.") }; return@Ecran }
        item { CampCauta("Nume, CUI sau oraș", cauta) { cauta = it } }
        val c = cauta.trim().simplificat; val v = x.filter { c in it.nume.simplificat || c in it.cui.simplificat || c in it.oras.simplificat }.map { it to facturi?.alLui(it) }.sortedByDescending { it.second?.dePlata?.valoare ?: 0 }
        if (v.isEmpty()) item { Gol(Icons.Outlined.SearchOff, "Nimic găsit", "Încearcă alt nume.") } else cart { for ((y, f) in v) { val n = f?.count { it.tip == "factura" }; val r = f?.dePlata
            Rand(y.nume, listOf(y.oras, if (n == null) "" else if (n == 0) "nicio factură" else if (n == 1) "o factură" else cate(n, "facturi")).filter { it.isNotEmpty() }.joinToString(", "), ico = { Litera(y.nume, 44.dp, cul.pal, cul.text) }, dr = if (r == null) null else ({ Column(horizontalAlignment = Alignment.End) { val alta = f.inValuta; Val(if (r > Bani.zero || alta == null) r.text else alta); T(if (r > Bani.zero || alta != null) "de plată" else "la zi", marime = 13, c = cul.stins) } })) { nav.du("clientf/${y.id}") } } }
        item { Nota("Cei facturați se țin minte singuri.") }
    }
}
@Composable fun ClientFacturaEcran(nav: NavHostController, id: String) {
    val d = LocalDepozit.current; val l = rememberLucru(); val intreaba = remember { mutableStateOf<Intrebare?>(null) }; var p by remember { mutableStateOf(ParteFactura()) }; var initial by remember { mutableStateOf(p) }; var facturi by remember { mutableStateOf<List<DocumentFactura>?>(null) }
    LaunchedEffect(Unit) { l.citeste { if (d.facturare == null) d.iaFacturare(); if (id != "nou") { p = d.clientii().firstOrNull { it.id == id } ?: throw EroareCuMesaj("Clientul nu mai există."); initial = p; facturi = d.toateEmise().alLui(p) } } }
    val inchide = iesire(nav, p != initial); Intreaba(intreaba); val f = d.facturare; val gata = f != null && (id == "nou" || initial.id != null)
    Ecran(if (id == "nou") "Client nou" else initial.nume.ifEmpty { "Client" }, { if (!l.merge) inchide() }, jos = if (!gata) null else ({
        if (id != "nou") Buton("Șterge", Icons.Outlined.Delete, 'r', Modifier.weight(1f), !l.merge) { intreaba.value = Intrebare("Ștergi ${initial.nume}?", "Dispare din listă. Facturile emise rămân la fel.", "Șterge") { l.fa { d.cont.api("DELETE", "/facturare/client/$id"); nav.popBackStack() } } }
        Buton("Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1.6f), p.nume.isNotBlank(), l.merge) { l.fa { d.cont.api("PUT", "/facturare/client", p.json()); nav.popBackStack() } }
    })) {
        if (!gata || f == null) { if (l.incarca) item { Roata() }; return@Ecran }
        if (id != "nou") { facturi?.let { x -> item { Row(Modifier.height(IntrinsicSize.Min).clip(RoundedCornerShape(20.dp))) { Bloc("Facturat", Bani(x.filter { it.moneda == "RON" }.sumOf { it.total }), 23, null, cul.card2, cul.text, Modifier.weight(1f).fillMaxHeight(), 0.dp); Bloc("De plată", x.dePlata, 23, null, Cobalt, Color.White, Modifier.weight(1f).fillMaxHeight(), 0.dp) } }; x.inValuta?.let { item { Nota("Mai are de plată $it.") } } }
            item { ButonLat("Factură nouă pentru el", Icons.AutoMirrored.Outlined.NoteAdd, activ = p == initial) { d.pentruClient = initial; nav.du(if (d.cont.acces) "docnou/0" else "abonament") } } }
        cart { Campuri {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) { CampText("CUI", p.cui, m = Modifier.weight(1f), sugestie = "gol la persoane") { p = p.copy(cui = it.trim()) }; Buton("De la ANAF", Icons.Outlined.Download, inalt = 50.dp, marime = 15, margini = 14.dp, activ = cifValid(p.cui) && !l.merge) { l.fa { val a = d.laAnaf(p.cui).cuJudetBun(); p = p.copy(nume = a.nume, regCom = a.regCom, adresa = a.adresa, oras = a.oras, judet = a.judet, tara = "RO") } } }
            CampParte(p, f, "nume") { p = it }; CampText("Registrul Comerțului", p.regCom) { p = p.copy(regCom = it) } } }
        if (!facturi.isNullOrEmpty()) cart("Facturile lui") { for (x in facturi!!.take(6)) Rand(x.document, x.etichetaCorecta(d.azi) ?: "De încasat", Bani(x.total).text.replace("-", "−")) { nav.du("doc/${x.id}") } }
    }
}
