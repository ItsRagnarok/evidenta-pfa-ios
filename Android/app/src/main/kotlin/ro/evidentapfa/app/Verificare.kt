package ro.evidentapfa.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ro.evidentapfa.core.*
import java.security.MessageDigest

/**
 * Ce scrie pe documentele plăților. Fiecare document se citește o singură dată: rezultatul stă criptat pe telefon, după numărul
 * operațiunii și amprenta documentului, și se șterge odată cu registrul. Se ține doar ce îi trebuie verificării. Totul se scrie de pe firul principal.
 */
class Citiri(private val seif: Seif?) {
    private class Una(val amprenta: String, /** null: documentul nu s-a putut citi. */ val bon: BonCitit?)
    private var tinute: MutableMap<Int, Una>? = null
    var bune by mutableStateOf<Map<Int, BonCitit>>(emptyMap()); private set
    var necitite by mutableStateOf<Set<Int>>(emptySet()); private set
    /** Al câtelea document se citește acum și câte sunt; null când nu se citește nimic. */
    var progres by mutableStateOf<Pair<Int, Int>?>(null); private set
    private val lacat = Mutex()
    private var inLucru: Int? = null
    /** Cele care nu s-au putut citi se mai încearcă o dată cât e pornită aplicația, când omul deschide verificarea. */
    private val incercate = mutableSetOf<Int>()

    private fun cere(id: Int, dinNou: Boolean) = id !in bune && (id !in necitite || dinNou && id !in incercate)
    fun areDeCitit(ids: List<Int>) = ids.any { cere(it, true) }

    suspend fun citeste(c: Context, d: Depozit, dinNou: Boolean = false): Unit = lacat.withLock {
        tinute?.let { t -> val r = d.evidenta?.registru; if (t.keys.removeAll { r?.cu(it) == null }) scrie() }
        val ids = d.platiCuDocument.filter { cere(it, dinNou) }
        if (ids.isEmpty()) return
        if (tinute == null) { val t = withContext(Dispatchers.IO) { dinFisier() }; if (tinute == null) tinute = t }
        try {
            ids.forEachIndexed { i, id ->
                progres = i + 1 to ids.size; inLucru = id
                val f = d.document(id) ?: return@forEachIndexed
                val citit = withContext(Dispatchers.IO) { try { f.readBytes().let { it to amprenta(it) } } catch (_: java.io.IOException) { null } }
                val stiut = citit?.let { (_, a) -> tinute?.get(id)?.takeIf { it.amprenta == a && (it.bon != null || !dinNou || id in incercate) } }
                val una = stiut ?: citit?.let { (b, a) -> Una(a, unul(c, b)) }
                // Între timp documentul a fost schimbat sau șters, ori omul a ieșit din cont: ce s-a citit nu mai e al lui.
                if (inLucru != id) return@forEachIndexed
                if (stiut == null) { incercate += id; if (una != null) { tinute?.put(id, una); scrie() }; if (inLucru != id) return@forEachIndexed }
                val bon = una?.bon
                if (bon != null) { bune = bune + (id to bon); necitite = necitite - id } else necitite = necitite + id
            }
        } finally { progres = null; inLucru = null }
    }
    /** Un document stricat sau prea mare nu are voie să oprească nici verificarea, nici aplicația. */
    private suspend fun unul(c: Context, b: ByteArray): BonCitit? = try { withContext(Dispatchers.Default) { CititorBon.citeste(c, b) }.takeIf { it != BonCitit() } } catch (e: CancellationException) { throw e } catch (e: Throwable) { android.util.Log.w("EvidentaPFA", "citirea documentului", e); null }

    /** Documentul operațiunii s-a schimbat sau a dispărut. */
    fun uita(id: Int) { bune = bune - id; necitite = necitite - id; incercate -= id; if (inLucru == id) inLucru = null }
    fun sterge() { tinute = mutableMapOf(); bune = emptyMap(); necitite = emptySet(); incercate.clear(); inLucru = null; seif?.sterge() }

    private fun amprenta(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private suspend fun scrie() {
        val t = tinute ?: return; val s = seif ?: return; val text = JSONObject().put("cititor", CITITOR).put("documente", JSONObject(t.entries.associate { (id, x) -> "$id" to json(x) })).toString()
        withContext(Dispatchers.IO) { try { s.salveaza(text) } catch (e: Exception) { android.util.Log.w("EvidentaPFA", "salvarea citirilor", e) } }
        if (tinute !== t) s.sterge()   // s-a ieșit din cont cât se scria
    }
    private fun dinFisier(): MutableMap<Int, Una> = try {
        val j = JSONObject(seif?.citeste() ?: "{}"); val t = mutableMapOf<Int, Una>()
        if (j.optInt("cititor") == CITITOR) j.getJSONObject("documente").let { x -> for (k in x.keys()) t[k.toInt()] = una(x.getJSONObject(k)) }
        t
    } catch (_: Exception) { mutableMapOf() }   // se citesc din nou

    private fun json(x: Una) = JSONObject().put("amprenta", x.amprenta).apply { x.bon?.let { b -> put("moneda", b.moneda); put("lipseste", b.ziuaPlatiiLipseste); put("cnp", b.peCNP); b.total?.let { put("total", it.valoare) }; b.data?.let { put("data", it.iso) }; b.platita?.let { put("platita", it.iso) } } }
    private fun una(j: JSONObject): Una { fun zi(k: String) = if (j.has(k)) Zi.iso(j.getString(k)) else null
        return Una(j.getString("amprenta"), if (!j.has("moneda")) null else BonCitit(total = if (j.has("total")) Bani(j.getLong("total")) else null, data = zi("data"), moneda = j.getString("moneda"), platita = zi("platita"), ziuaPlatiiLipseste = j.getBoolean("lipseste"), peCNP = j.getBoolean("cnp"))) }
    private companion object { /** Crește când cititorul învață ceva nou, ca documentele să se citească din nou. */ const val CITITOR = 1 }
}

/** „3 lucruri de văzut”. */
fun deVazut(n: Int) = if (n == 1) "Un lucru de văzut" else "${cate(n, "lucruri")} de văzut"
private fun necitite(n: Int) = if (n == 1) "Un document nu s-a putut citi" else "${cate(n, "documente")} nu s-au putut citi"

/** Tot registrul, din toți anii, pus lângă documentele lui. Fiecare greșeală are butoanele care o repară. */
@Composable fun VerificareEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val e = d.evidenta ?: return; val c = LocalContext.current; val erori = rememberErori(); val citiri = d.citiri
    var gata by remember { mutableStateOf(!citiri.areDeCitit(d.platiCuDocument) && d.platiDoarInCont.isEmpty()) }
    LaunchedEffect(Unit) { try {
        citiri.citeste(c.applicationContext, d, dinNou = true)
        // Ce e doar în cont coboară cu sincronizarea obișnuită. Fără internet, rămâne necitit.
        if (d.platiDoarInCont.isNotEmpty()) { d.cont.sincronizeaza(d); citiri.citeste(c.applicationContext, d, dinNou = true) }
    } finally { gata = true } }

    val toate = d.probleme; val ani = toate.map { it.an }.distinct()
    var ales by rememberSaveable { mutableIntStateOf(0) }; val an = if (ales in ani) ales else 0
    var fisa by rememberSaveable { mutableStateOf<Int?>(null) }
    var deConfirmat by remember { mutableStateOf<Reparatie?>(null) }; var deDeschis by remember { mutableStateOf<Operatiune?>(null) }
    // După o reparație lista urcă sub deget: a doua atingere a aceluiași buton nu are voie să nimerească altă problemă.
    var ocupat by remember { mutableStateOf(false) }; if (ocupat) LaunchedEffect(Unit) { delay(400); ocupat = false }

    fun fa(x: Reparatie) { if (erori.incearca { d.repara(x) }) { ocupat = true; c.spune(when (x) { is Reparatie.Sterge -> "Am șters-o din registru"; is Reparatie.Muta -> "Am mutat-o pe ${x.zi.text}"; is Reparatie.Depusa -> "Am notat că ai depus-o"; else -> "Nu te mai întreb" }) } }
    fun deschide(p: Problema, o: Operatiune) { val inchisa = e.registru.esteInchisa(o.data.an, o.data.luna)
        // Documentul se pune din fișă, oricum ar fi luna. Ce se schimbă la plată cere luna deschisă.
        if (p.fel == Problema.Fel.faraDocument || p.fel == Problema.Fel.peCNP) fisa = o.id else if (inchisa) deDeschis = o else nav.du("adauga/${o.id}") }
    fun apasa(p: Problema, x: Reparatie) { if (ocupat) return
        when (x) {
            is Reparatie.Sterge -> deConfirmat = x
            is Reparatie.Muta -> if (e.atentie(x, d.azi) != null) deConfirmat = x else fa(x)
            is Reparatie.Deschide -> e.registru.cu(x.id)?.let { deschide(p, it) }
            is Reparatie.LaTermen -> nav.du("termen/${x.termen.cheie}")
            is Reparatie.Depusa, is Reparatie.Bine -> fa(x)
        } }
    deConfirmat?.let { x -> val o = e.registru.cu((x as? Reparatie.Sterge)?.id ?: (x as Reparatie.Muta).id); val renunta = { deConfirmat = null }; val atentie = e.atentie(x, d.azi)
        if (o == null) SideEffect(renunta)
        else if (x is Reparatie.Muta) Confirma(if (o.fel.esteIncasare) "Muți încasarea?" else "Muți plata?", atentie.orEmpty(), "Mut-o", false, renunta) { fa(x) }
        else Confirma(if (o.fel.esteIncasare) "Ștergi încasarea?" else "Ștergi plata?", listOfNotNull("${o.explicatie}, ${o.document}, ${o.suma.text} lei, din ${o.data.text}.", if (!d.areDocument(o.id)) null else if (d.primesteDocumentul(o.id) != null) "Documentul ei trece la cea care rămâne." else "Se șterge și documentul atașat.", atentie).joinToString(" "), "Șterge", renunta = renunta) { fa(x) } }
    deDeschis?.let { o -> Confirma("Deschizi luna?", e.atentie(Reparatie.Muta(o.id, o.data), d.azi).orEmpty(), "Deschide luna", false, { deDeschis = null }) { if (erori.incearca { d.modifica { it.redeschideLuna(o.data.an, o.data.luna) } }) nav.du("adauga/${o.id}") } }
    FisaOperatiunii(nav, fisa, erori) { fisa = null }

    Ecran("Verificare", { nav.inapoi() }) {
        item("sus") { Rezultat(citiri.progres, gata, toate.size, citiri.necitite.size + d.platiDoarInCont.size) }
        if (ani.size > 1) item("ani") { Filtre(an, listOf(0 to "Toți") + ani.map { it to "$it" }) { ales = it } }
        for ((a, l) in toate.filter { an == 0 || it.an == an }.groupBy { it.an }) {
            if (ani.size > 1) item("an-$a") { T("$a", Modifier.padding(6.dp, 6.dp, 6.dp, 0.dp).semantics { heading() }, 19, 800, strans = -.02) }
            for (p in l) item(p.cheie) { CartProblema(p) { apasa(p, it) } }
        }
    }
}

/** Cât s-a citit, apoi ce a ieșit. */
@Composable private fun Rezultat(progres: Pair<Int, Int>?, gata: Boolean, n: Int, necitite: Int) {
    if (progres != null || !gata) { val t = "Citesc documentele" + (progres?.let { (i, din) -> ", $i din $din" } ?: "")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.pal).padding(18.dp, 16.dp), Arrangement.spacedBy(12.dp)) { T(t, gros = 700); Bara(progres?.let { (i, din) -> i.toDouble() / din } ?: 0.0, "Documente citite") }
        return }
    val bun = n == 0; val f = if (bun) cul.verdeF else cul.atentF; val c = if (bun) cul.verde else cul.atent
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(f).padding(18.dp, 16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Icon(if (bun) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(26.dp), c)
        Column(Modifier.weight(1f)) { T(if (bun) "Nimic de corectat" else deVazut(n), marime = 17, gros = 700, c = c, rand = 1.3); if (necitite > 0) T(necitite(necitite), marime = 14, c = c, rand = 1.35) }
    }
}
@Composable private fun CartProblema(p: Problema, apasa: (Reparatie) -> Unit) = Cart { Column(Modifier.padding(18.dp, 16.dp), Arrangement.spacedBy(14.dp)) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { T(p.titlu, Modifier.semantics { heading() }, 17, 750, strans = -.015, rand = 1.3); T(p.text, marime = 15, c = cul.stins) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { p.butoane.forEachIndexed { i, b -> ButonLat(b.text, fel = if (i == 0) 'p' else 's') { apasa(b.ce) } } }
} }
