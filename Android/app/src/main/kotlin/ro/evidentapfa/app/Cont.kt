package ro.evidentapfa.app

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.AtomicFile
import androidx.core.util.writeBytes
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ro.evidentapfa.core.AppStore
import ro.evidentapfa.core.CumFac
import ro.evidentapfa.core.Evidenta
import ro.evidentapfa.core.StareAbonament
import java.io.File
import java.security.MessageDigest

data class StareCont(val email: String, val accesPana: Long, val proba: Boolean, val abonament: Boolean, val seOpreste: Boolean, val stare: String? = null, val anual: Boolean = true, val seTaxeaza: Long = 0, val admin: Boolean = false, /** Numărul contului pe server. Un cont șters și refăcut cu același email are altul. */ val id: String? = null, /** De unde e abonamentul: „apple”, „stripe” sau null. Lipsește la un server mai vechi. */ val sursa: String? = null) {
    /** Abonamentul e la Apple: butoanele de card, de oprire și chitanțele nu au ce căuta. */
    val apple get() = AppStore.tine(sursa, stare)
    /** Data arătată la un abonament activ. */
    val platitPana get() = AppStore.pana(apple, seTaxeaza, accesPana)
}

/**
 * Contul utilizatorului și copia evidenței din el. Telefonul lucrează mereu pe copia lui, și fără internet;
 * ce se schimbă pleacă în cont când se poate. Fără server configurat la compilare, aplicația rămâne doar pe telefon.
 */
class Cont(context: Context?, private val server: String = BuildConfig.SERVER, private val seif: Seif? = context?.let { Seif(it, "cont") }) {
    enum class Sincron { salvat, seSalveaza, faraInternet, conflict, oprit, faraAcces }

    private val meta = context?.let { AtomicFile(File(it.noBackupFilesDir, "cont.json")) }
    /** Al cui e registrul de pe telefon. Stă lângă registru, inclusiv în copia de siguranță, ca datele unui client să nu ajungă în contul altuia. */
    private val fisierProprietar = context?.let { AtomicFile(File(it.filesDir, "proprietar")) }
    var proprietar: String? = null; private set
    /** Numărul contului al cui e registrul; lipsește la registrele de dinaintea lui. */
    var idProprietar: String? = null; private set
    val pornit = server.isNotEmpty()
    var stare by mutableStateOf<StareCont?>(null); internal set
    var sincron by mutableStateOf(Sincron.seSalveaza); private set   // până la prima verificare nu spunem că totul e salvat
    /** Evidența din cont, când diferă și ea, și cea de pe telefon. Alege utilizatorul. */
    var conflict by mutableStateOf<Evidenta?>(null); private set
    /** Crește la fiecare schimbare locală; ecranul principal pornește sincronizarea după ea. */
    var schimbari by mutableIntStateOf(0); private set
    /** Serverul nu păstrează încă documente. */
    var documenteOprite by mutableStateOf(false); private set
    /** Documente pe care contul nu le primește, prea mari de obicei, cu motivul. Rămân pe telefon și nu țin restul pe loc. */
    val documenteRefuzate = androidx.compose.runtime.mutableStateMapOf<Int, String>()

    /** Starea unui client, arătată administratorului. Contul acesta nu are cheie și nu vorbește cu serverul. */
    internal var previzualizare = false; private set
    private var token: String? = null
    private var baza = 0
    /** Cel mai mare număr de operațiune din ultima variantă comună cu contul. Peste el, același număr poate însemna altă operațiune pe alt dispozitiv. */
    private var ultimaComuna = Int.MAX_VALUE
    /** Amprenta variantei trimise ultima oară, fără răspuns încă: dacă o găsim în cont, e a noastră, nu a altui dispozitiv. */
    private var trimisa: String? = null
    private var murdar = false
    private val documenteDeTrimis = mutableSetOf<Int>()
    private val documenteStiute = mutableMapOf<Int, String>()
    private var revizieConflict = 0
    private val lacat = Mutex()
    /** Crește la fiecare intrare și ieșire. Un răspuns cerut înainte și venit după nu mai are voie să scrie nimic. */
    var sesiune = 0; private set
    class RaspunsTarziu : EroareCuMesaj("Ai ieșit din cont între timp.")
    /** Cheia de pe telefon deschide alt cont decât cel pentru care s-a trimis cererea. Serverul nu a scris nimic. */
    class AltContul : EroareCuMesaj("Telefonul a trecut între timp pe alt cont. Nu s-a scris nimic. Încearcă din nou.")
    /** Intrarea a reușit, dar registrul de pe telefon e al altui cont. Așteaptă alegerea omului; până atunci nimic nu pleacă și nimic nu se șterge. */
    class DeAles internal constructor(internal val token: String, val stare: StareCont, /** Contul a fost șters și făcut din nou: registrul e tot al omului, deci îl poate păstra. */ val acelasiEmail: Boolean)
    var deAles by mutableStateOf<DeAles?>(null); private set

    val conectat get() = !pornit || stare != null
    val acces get() = !pornit || (stare?.accesPana ?: 0) > System.currentTimeMillis() / 1000

    /** Unde e contul cu plata; null fără cont, când aplicația e doar pe telefon. */
    val abonare get() = stare?.let { StareAbonament.din(it.stare, it.accesPana, it.abonament, System.currentTimeMillis() / 1000) }

    init {
        fisierProprietar?.takeIf { it.baseFile.exists() }?.readFully()?.decodeToString()?.lines()?.let { proprietar = it[0]; idProprietar = it.getOrNull(1)?.ifEmpty { null } }
        if (pornit && meta != null) try {
            token = seif?.citeste()
            if (meta.baseFile.exists()) JSONObject(meta.readFully().decodeToString()).let { j ->
                baza = j.getInt("baza"); ultimaComuna = j.optInt("ultimaComuna", Int.MAX_VALUE); trimisa = if (j.isNull("trimisa")) null else j.optString("trimisa"); murdar = j.getBoolean("murdar"); stare = if (token != null) citesteStare(j.getJSONObject("stare")) else null
                j.getJSONArray("deTrimis").let { a -> repeat(a.length()) { documenteDeTrimis += a.getInt(it) } }
                j.getJSONObject("stiute").let { s -> s.keys().forEach { documenteStiute[it.toInt()] = s.getString(it) } }
            }
        } catch (_: Exception) { token = null; stare = null }   // se cere din nou intrarea; evidența de pe telefon rămâne
    }
    companion object { fun caClientul(j: JSONObject) = Cont(null, "previzualizare", null).also { it.previzualizare = true; it.stare = it.citesteStare(j); it.sincron = Sincron.salvat } }
    private fun citesteStare(j: JSONObject) = StareCont(j.getString("email"), j.getLong("accesPana"), j.getBoolean("proba"), j.getBoolean("abonament"), j.getBoolean("seOpreste"), if (j.isNull("stare")) null else j.optString("stare"), j.optString("plan") != "lunar", j.optLong("seTaxeaza"), j.optBoolean("admin"), if (j.isNull("id")) null else j.optString("id"), if (j.isNull("sursa")) null else j.optString("sursa")).let { if (it.apple && it.seTaxeaza == 0L) it.copy(seTaxeaza = it.accesPana) else it }
    private fun tineMinte() {
        val s = stare ?: return
        meta?.writeBytes(JSONObject().put("baza", baza).put("ultimaComuna", ultimaComuna).put("trimisa", trimisa ?: JSONObject.NULL).put("murdar", murdar).put("deTrimis", JSONArray(documenteDeTrimis)).put("stiute", JSONObject(documenteStiute.mapKeys { "${it.key}" }))
            .put("stare", JSONObject().put("email", s.email).put("accesPana", s.accesPana).put("proba", s.proba).put("abonament", s.abonament).put("seOpreste", s.seOpreste).put("stare", s.stare ?: JSONObject.NULL).put("plan", if (s.anual) "anual" else "lunar").put("admin", s.admin).put("seTaxeaza", s.seTaxeaza).put("id", s.id ?: JSONObject.NULL).put("sursa", s.sursa ?: JSONObject.NULL)).toString().encodeToByteArray())
    }

    class Refuz(val cod: Int, m: String, val date: JSONObject) : EroareCuMesaj(m)
    private fun scrieProprietar(email: String, id: String?) { if (email == proprietar && id == idProprietar) return; proprietar = email; idProprietar = id; fisierProprietar?.writeBytes("$email\n${id.orEmpty()}".encodeToByteArray()) }
    /** Fiecare cerere spune pentru ce cont e; dacă cheia e a altuia, serverul o refuză fără să scrie. */
    private suspend fun brut(metoda: String, cale: String, corp: ByteArray?, tip: String = "application/json", cheie: String? = token, pentru: String? = stare?.id): ByteArray {
        if (previzualizare) throw EroareCuMesaj("Asta e doar o previzualizare, cu date de exemplu. Aici nu se plătește și nu se trimite nimic.")
        val s = sesiune
        val r = try { Retea.octeti("$server$cale", metoda, corp, tip, cheie?.let { "Bearer $it" }, pentru.takeIf { cheie != null }) } catch (e: java.io.IOException) { if (s != sesiune) throw RaspunsTarziu(); throw e }
        if (s != sesiune) throw RaspunsTarziu()
        if (r.first == 200) return r.second
        val j = try { JSONObject(r.second.decodeToString()) } catch (_: Exception) { JSONObject() }
        if (r.first == 412 && j.optBoolean("altCont")) { schimbari++; throw AltContul() }   // sincronizarea reia datele contului
        throw Refuz(r.first, j.optString("eroare").ifEmpty { "Serverul nu a putut răspunde acum. Încearcă mai târziu." }, j)
    }
    /** Un formular ANAF. Serverul duce direct la PDF; fără el, rămâne tabelul de la ANAF. */
    fun formular(n: String) = if (pornit && !previzualizare) "$server/formular/$n" else CumFac.formular(n).adresa
    /** Facturarea vorbește direct în JSON-ul motorului comun. */
    val areFacturare get() = pornit
    suspend fun api(metoda: String, cale: String, corp: String? = null) = brut(metoda, cale, corp?.encodeToByteArray()).decodeToString()
    suspend fun fisier(metoda: String, cale: String, corp: String? = null) = brut(metoda, cale, corp?.encodeToByteArray())
    suspend fun trimiteSigla(b: ByteArray) { brut("PUT", "/facturare/sigla", b, "application/octet-stream") }
    private suspend fun cere(metoda: String, cale: String, corp: JSONObject? = null) = JSONObject(brut(metoda, cale, corp?.toString()?.encodeToByteArray()).decodeToString())

    /** Înainte de intrare știm doar adresa. După ea hotărăște numărul contului. */
    fun esteAlLui(email: String) = proprietar == null || proprietar == email.trim().lowercase()
    /** Serverul poate trimite emailuri, deci se poate intra și fără Google. */
    suspend fun areEmail() = try { cere("GET", "/").optBoolean("email") } catch (_: java.io.IOException) { false }
    suspend fun trimiteCod(email: String) { cere("POST", "/cod", JSONObject().put("email", email.trim())) }
    /** Datele activității, de la ANAF. */
    suspend fun cautaFirma(cui: String) = ro.evidentapfa.core.FirmaGasita.dinJson(cere("POST", "/firma", JSONObject().put("cui", cui)).toString())

    // Administrarea, doar pentru adresa de administrator. Serverul verifică la fiecare cerere.
    private fun url(s: String) = java.net.URLEncoder.encode(s.trim(), "UTF-8")
    suspend fun administrare(cauta: String, stare: String, de: Int, perioada: String = "30", exemplu: Boolean = false) = cere("GET", "/admin?cauta=${url(cauta)}&stare=${url(stare)}&de=$de&perioada=$perioada" + if (exemplu) "&exemplu=1" else "")
    suspend fun client(id: String) = cere("GET", "/admin/cont?id=${url(id)}")
    suspend fun administreaza(id: String, actiune: String): String = cere("POST", "/admin/actiune", JSONObject().put("id", id).put("cheie", actiune)).getString("mesaj")
    private val dispozitiv get() = "${Build.MANUFACTURER} ${Build.MODEL}"
    suspend fun intra(email: String, cod: String, areEvidenta: Boolean) = intra("/intra", email, areEvidenta, JSONObject().put("email", email.trim()).put("cod", cod.trim()))
    suspend fun intraGoogle(email: String, bilet: String, areEvidenta: Boolean) = intra("/google", email, areEvidenta, JSONObject().put("bilet", bilet))
    private suspend fun intra(cale: String, email: String, areEvidenta: Boolean, corp: JSONObject) {
        // Verificarea stă aici, nu doar în ecran: registrul altui cont nu are voie să plece în contul acesta.
        if (areEvidenta && !esteAlLui(email)) throw EroareCuMesaj("Pe telefon sunt datele contului $proprietar.")
        deAles = null
        val r = cere("POST", cale, corp.put("dispozitiv", dispozitiv)); val c = r.getJSONObject("cont"); val s = citesteStare(c); val t = r.getString("token")
        // La Google, adresa contului poate fi alta decât cea de acum a omului; contează contul spus de server.
        val acelasiEmail = proprietar == s.email
        val alLui = when {
            !areEvidenta || proprietar == null -> true   // un registru fără proprietar, făcut înainte de conturi, devine al acestui cont
            idProprietar != null && s.id != null -> idProprietar == s.id
            // Registru dinaintea numerelor de cont: dacă serverul nu mai are nimic din ce a avut, contul a fost făcut din nou.
            else -> acelasiEmail && !(baza > 0 && c.optInt("revizie") == 0)
        }
        if (alLui) intrat(t, s, areEvidenta, deLaCapat = !areEvidenta || (if (idProprietar != null && s.id != null) idProprietar != s.id else !acelasiEmail)) else deAles = DeAles(t, s, acelasiEmail)
    }
    /** La reintrarea în același cont continuăm de unde am rămas. */
    private fun intrat(t: String, s: StareCont, areEvidenta: Boolean, deLaCapat: Boolean) {
        sesiune++; token = t.also { seif?.salveaza(it) }; inCont0 = null; conflict = null
        if (deLaCapat) { baza = 0; ultimaComuna = Int.MAX_VALUE; trimisa = null; documenteRefuzate.clear(); murdar = areEvidenta; documenteDeTrimis.clear(); documenteStiute.clear() }
        scrieProprietar(s.email, s.id); stare = s; deAles = null; tineMinte(); schimbari++
    }
    /** Omul a ales: registrul de pe telefon merge în contul nou sau se șterge de aici. [goleste] rulează înainte de orice altceva. */
    fun alegeRegistrul(pastreaza: Boolean, goleste: () -> Unit) {
        val a = deAles ?: return
        if (pastreaza) check(a.acelasiEmail) { "Registrul e al altui cont." } else goleste()
        intrat(a.token, a.stare, areEvidenta = pastreaza, deLaCapat = true)
    }
    suspend fun renuntaLaIntrare() { val a = deAles ?: return; deAles = null; withContext(NonCancellable) { try { brut("POST", "/iesire", null, cheie = a.token, pentru = null) } catch (_: java.io.IOException) { } } }

    fun schimbat() { if (pornit && token != null) { murdar = true; tineMinte(); schimbari++ } }
    fun documentSchimbat(id: Int) { if (pornit && token != null) { documenteDeTrimis += id; documenteRefuzate -= id; tineMinte(); schimbari++ } }

    suspend fun sincronizeaza(d: Depozit) {
        if (!pornit || token == null) return
        lacat.withLock {
            if (token == null) return   // cât a așteptat, omul a ieșit sau a șters contul
            sincron = Sincron.seSalveaza
            sincron = try {
                val c = cere("GET", "/cont")
                val acum = citesteStare(c); if (d.evidenta != null && acum.id != null && idProprietar != null && acum.id != idProprietar) throw AltContul()   // și când serverul nu verifică singur
                stare = acum; if (acum.id != null) scrieProprietar(acum.email, acum.id); tineMinte()
                if (!evidenta(d, c.getInt("revizie"))) Sincron.conflict
                else { documente(d); if (murdar || (documenteDeTrimis - documenteRefuzate.keys).isNotEmpty() && !documenteOprite) if (acces) Sincron.oprit else Sincron.faraAcces else Sincron.salvat }
            } catch (e: kotlinx.coroutines.CancellationException) { sincron = Sincron.oprit; throw e } catch (_: RaspunsTarziu) { Sincron.seSalveaza } catch (_: AltContul) { try { reiaContul(d) } catch (_: java.io.IOException) { }; Sincron.oprit } catch (e: Refuz) {
                when (e.cod) {
                    401 -> { sesiune++; token = null; stare = null; seif?.sterge(); Sincron.oprit }
                    402 -> Sincron.faraAcces
                    else -> Sincron.oprit
                }
            } catch (_: java.io.IOException) { Sincron.faraInternet }
        }
    }

    /** Cheia de pe telefon e a altui cont decât registrul. Nu se scrie nicăieri nimic: se află al cui e contul și alege omul. */
    private suspend fun reiaContul(d: Depozit) {
        val t = token ?: return; val s = citesteStare(JSONObject(brut("GET", "/cont", null, pentru = null).decodeToString()))
        if (s.id == idProprietar) { stare = s; tineMinte(); return }
        sesiune++; token = null; stare = null; seif?.sterge()
        if (d.evidenta == null) intrat(t, s, false, true) else deAles = DeAles(t, s, s.email == proprietar)
    }

    private suspend fun evidenta(d: Depozit, revizie: Int): Boolean {
        if (!murdar && revizie == baza) d.evidenta?.let { ultimaComuna = it.ultimulId }
        if (revizie != baza || (d.evidenta == null && revizie > 0)) {
            val r = cere("GET", "/evidenta")
            val dinCont = r.optString("date").takeIf { !r.isNull("date") }?.let(Evidenta::dinJson)
            val rev = r.getInt("revizie")
            when {
                dinCont == null -> { baza = 0; murdar = d.evidenta != null }
                !murdar || d.evidenta == null || d.evidenta == dinCont -> { if (d.evidenta != dinCont) { val veche = d.evidenta; d.dinCont(dinCont); veche?.let(d::desparteDocumentele)?.forEach { documenteDeTrimis -= it; documenteStiute -= it } }; baza = rev; ultimaComuna = dinCont.ultimulId; trimisa = null; murdar = false }
                // Chiar varianta trimisă de aici, al cărei răspuns s-a pierdut: nu e a altui dispozitiv, deci doar continuăm de la ea.
                trimisa != null && trimisa == amprenta(dinCont) -> { baza = rev; ultimaComuna = dinCont.ultimulId; trimisa = null }
                else -> { conflict = dinCont; revizieConflict = rev; return false }
            }
            tineMinte()
        }
        val e = d.evidenta
        if (murdar && e != null && acces) {
            // O schimbare nouă oprește sincronizarea în curs, dar nu și trimiterea deja pornită: serverul ar salva-o, iar noi nu am ști.
            try { withContext(NonCancellable) {
                trimisa = amprenta(e); tineMinte()
                baza = cere("PUT", "/evidenta", JSONObject().put("baza", baza).put("date", e.json())).getInt("revizie"); ultimaComuna = e.ultimulId; trimisa = null
                murdar = d.evidenta !== e   // dacă s-a schimbat între timp, mai pleacă o dată
                tineMinte()
            } } catch (x: Refuz) { if (x.cod == 409) return evidenta(d, x.date.optInt("revizie", -1)); throw x }
        }
        conflict = null
        return true
    }

    private val Evidenta.ultimulId get() = registru.operatiuni.maxOfOrNull { it.id } ?: 0
    /** Trece prin citire, ca să fie aceeași și pentru varianta venită înapoi din cont. */
    private fun amprenta(e: Evidenta) = sha(Evidenta.dinJson(e.json()).json().encodeToByteArray())
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private var inCont0 by mutableStateOf<Set<Int>?>(null)
    /** Plata are document în cont, chiar dacă încă nu a coborât pe telefon? Până nu știm, zicem că da, ca să nu îl înlocuim. */
    fun areDocument(id: Int) = inCont0?.let { id in it } ?: true
    /** Documentul e în cont, chiar dacă nu a coborât încă pe telefon. Cât nu știm, nu. */
    fun documentInCont(id: Int) = inCont0?.contains(id) == true
    internal val documenteleDinCont get() = inCont0.orEmpty()
    /** Încă nu am aflat ce documente sunt în cont, deci nu se poate spune că unei plăți îi lipsește. */
    val documenteNestiute get() = pornit && token != null && inCont0 == null
    private suspend fun documente(d: Depozit) {
        val ids = d.evidenta?.registru?.operatiuni?.map { it.id }?.toSet() ?: return
        val l = cere("GET", "/documente").getJSONArray("documente")
        val inCont = (0 until l.length()).associate { i -> l.getJSONObject(i).let { it.getInt("id") to it.getString("amprenta") } }
        documenteOprite = false; inCont0 = inCont.keys
        try {
            for (id in ids - inCont.keys) if (d.document(id) != null) documenteDeTrimis += id
            for (id in documenteDeTrimis.toList()) {
                val f = d.document(id)
                if (f != null && id in ids) { if (!acces || id in documenteRefuzate) continue; val b = f.readBytes()
                    try { brut("PUT", "/documente/$id", b, "application/octet-stream") } catch (e: Refuz) { if (e.cod != 413 && e.cod != 415) throw e; documenteRefuzate[id] = e.message.orEmpty(); continue }
                    documenteStiute[id] = sha(b) }
                else { documenteRefuzate -= id; if (id in inCont && !stergeDocument(id)) continue; documenteStiute -= id }
                documenteDeTrimis -= id; tineMinte()
            }
            for ((id, amprenta) in inCont) {
                // Un document fără operațiune, rămas după o copie restaurată în browser, se vede acolo la Copie de siguranță. Îl șterge omul, nu telefonul.
                if (id !in ids) continue
                val local = d.document(id)
                if (id in documenteDeTrimis || (local != null && documenteStiute[id] == amprenta)) continue
                if (local == null || sha(local.readBytes()) != amprenta) { val b = brut("GET", "/documente/$id", null); if (sha(b) != amprenta) continue; d.documentDinCont(b, id) }
                documenteStiute[id] = amprenta; tineMinte()
            }
        } catch (e: Refuz) { if (e.cod == 503) documenteOprite = true else throw e }
    }

    /** Documentul fără operațiune se șterge doar dacă evidența din cont e chiar cea știută aici; altfel poate fi al unei operațiuni noi, de pe alt telefon. */
    private suspend fun stergeDocument(id: Int) = try { brut("DELETE", "/documente/$id?baza=$baza", null); true } catch (e: Refuz) { if (e.cod != 409) throw e; false }

    /** Documentele puse pe telefon care nu se știe să fi ajuns în cont. */
    private fun doarPeTelefon(d: Depozit) = d.evidenta?.registru?.operatiuni.orEmpty().filter { d.document(it.id) != null && (it.id in documenteDeTrimis || it.id !in documenteStiute) }
    /** Aceeași operațiune și în varianta din cont. Un număr dat după despărțire poate fi al alteia acolo, deci atunci trebuie să fie la fel. */
    private fun Evidenta.oAreSi(o: ro.evidentapfa.core.Operatiune) = registru.cu(o.id).let { it != null && (it == o || ultimaComuna != Int.MAX_VALUE && o.id <= ultimaComuna) }
    /** Operațiunile care lipsesc din varianta din cont și al căror document e doar pe telefon: s-ar pierde la „Ia din cont”. */
    fun documentePierdute(d: Depozit) = conflict?.let { c -> doarPeTelefon(d).filter { !c.oAreSi(it) } }.orEmpty()

    /** Rezolvă conflictul: rămâne evidența de pe telefon sau cea din cont. Serverul ține oricum copii zilnice, 60 de zile. */
    suspend fun alege(d: Depozit, depeTelefon: Boolean) {
        lacat.withLock {
            val c = conflict ?: return
            if (depeTelefon) {
                // Același număr, dat pe amândouă dispozitivele după despărțire: documentul din cont e al operațiunii de acolo, nu al celei de aici.
                val aici = d.evidenta?.registru
                for (o in c.registru.operatiuni) if (o.id > ultimaComuna && aici?.cu(o.id).let { it != null && it != o } && d.document(o.id) == null) documenteDeTrimis += o.id
                baza = revizieConflict; murdar = true
            } else {
                // Documentele puse aici la operațiuni care sunt și în cont rămân și pleacă după ele; restul coboară din nou din cont.
                val raman = doarPeTelefon(d).filter { c.oAreSi(it) }.map { it.id }.toSet()
                d.dinCont(c); d.stergeDocumentele(raman); documenteDeTrimis.retainAll(raman); documenteRefuzate.keys.toList().forEach { if (it !in raman) documenteRefuzate.remove(it) }; documenteStiute.clear(); baza = revizieConflict; ultimaComuna = c.ultimulId; murdar = false }
            trimisa = null; conflict = null; tineMinte(); schimbari++
        }
        sincronizeaza(d)
    }

    /** Pe telefon e ceva ce nu a ajuns în cont. Rămâne adevărat și după ce sesiunea expiră. */
    val nesalvat get() = pornit && (murdar || documenteDeTrimis.isNotEmpty())
    /** 409: abonamentul s-a schimbat între timp, de exemplu a fost luat de pe iPhone. Ecranul se pune la zi, iar omul citește de ce. */
    private suspend fun cerePlata(cale: String, corp: JSONObject = JSONObject()) = try { cere("POST", cale, corp) } catch (e: Refuz) { if (e.cod == 409) try { improspateaza() } catch (_: java.io.IOException) { }; throw e }
    suspend fun adresaPlata(anual: Boolean): String = cerePlata("/plata", JSONObject().put("plan", if (anual) "anual" else "lunar")).getString("adresa")
    suspend fun adresaPortal(): String = cerePlata("/portal").getString("adresa")
    /** Oprește sau reia plata automată. */
    suspend fun opreste(da: Boolean) { stare = citesteStare(cerePlata(if (da) "/opreste" else "/reia")); tineMinte() }
    suspend fun retrage() { cerePlata("/retragere"); improspateaza() }
    suspend fun improspateaza() { stare = citesteStare(cere("GET", "/cont")); tineMinte() }
    /** Dispozitivele conectate la cont și plățile lui, așa cum le știe serverul. */
    suspend fun dispozitive() = cere("GET", "/dispozitive").getJSONArray("dispozitive").let { a -> List(a.length()) { a.getJSONObject(it) } }
    suspend fun iesirePesteTot() = cere("POST", "/iesire-peste-tot").getInt("iesite")
    suspend fun plati() = cere("GET", "/plati")
    /**
     * Întâi se golește telefonul, abia apoi se uită al cui era registrul: dacă ceva nu se poate șterge, datele rămân ale contului lor.
     * Serverul află la urmă, iar un răspuns întârziat nu mai are unde să scrie.
     */
    suspend fun iesi(goleste: () -> Unit) { val t = token; val id = stare?.id; goleste(); uita(); if (pornit && t != null) withContext(NonCancellable) { try { brut("POST", "/iesire", null, cheie = t, pentru = id) } catch (_: java.io.IOException) { } } }
    /**
     * Odată cerută, ștergerea merge până la capăt: contul dispare de pe server, deci și telefonul trebuie golit, chiar dacă ecranul s-a refăcut
     * între timp. Sincronizarea așteaptă, ca un 401 al ei să nu fure răspunsul.
     */
    suspend fun stergeCont(goleste: () -> Unit) = withContext(NonCancellable) { lacat.withLock {
        if (pornit && token != null) try { cere("DELETE", "/cont") } catch (e: java.io.IOException) {
            if (e is EroareCuMesaj) throw e
            // Răspunsul s-a pierdut. Dacă serverul nu mai știe cheia, contul chiar a fost șters.
            val sters = try { cere("GET", "/cont"); false } catch (x: Refuz) { x.cod == 401 } catch (_: java.io.IOException) { false }
            if (!sters) throw e
        }
        goleste(); uita()
    } }
    fun uita() { sesiune++; inCont0 = null; token = null; stare = null; deAles = null; baza = 0; ultimaComuna = Int.MAX_VALUE; trimisa = null; documenteRefuzate.clear(); murdar = false; documenteDeTrimis.clear(); documenteStiute.clear(); conflict = null; seif?.sterge(); meta?.delete(); fisierProprietar?.delete(); proprietar = null; idProprietar = null; sincron = Sincron.seSalveaza }
}
