package web

import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.fetch.RequestInit
import org.w3c.files.Blob
import ro.evidentapfa.core.*

open class EroareCuMesaj(m: String) : Exception(m)
/** Cererea a plecat, dar răspunsul nu a venit: poate a ajuns la server, poate nu. */
class FaraRaspuns : EroareCuMesaj("Nu ai internet sau serverul nu răspunde. Nu s-a pierdut nimic, încearcă din nou.")
class Refuz(val cod: Int, m: String, /** Ce a mai spus serverul, pe lângă mesaj. */ val date: JsonObject? = null) : Exception(m)
/** Serverul nu a spus nici da, nici nu: cererea poate să fi fost făcută. */
val Throwable.nesigur get() = this is FaraRaspuns || this is Refuz && cod >= 500
val Throwable.mesaj get() = if (this is EroareCuMesaj || this is Refuz || this is EroareRegistru || this is EroareExtras) message!! else "Ceva nu a mers. Încearcă din nou."

data class StareCont(val email: String, val accesPana: Long, val abonament: Boolean, val seOpreste: Boolean, val stare: String?, val anual: Boolean, val seTaxeaza: Long, val admin: Boolean = false, val id: String? = null, /** De unde e abonamentul: „apple”, „stripe” sau null. */ val sursa: String? = null) {
    /** Abonamentul e la Apple: butoanele de card, de oprire și chitanțele nu au ce căuta. */
    val apple get() = AppStore.tine(sursa, stare)
    /** Data arătată la un abonament activ. */
    val platitPana get() = AppStore.pana(apple, seTaxeaza, accesPana)
}
fun acum() = (kotlin.js.Date.now() / 1000).toLong()

/** Vorbește cu serverul prin adresa site-ului. Cheia contului stă într-un cookie pe care pagina nu îl poate citi. */
object Server {
    suspend fun brut(metoda: String, cale: String, corp: dynamic = null, tip: String = "application/json"): org.w3c.fetch.Response {
        if (S.previzualizare) throw EroareCuMesaj(PREVIZUALIZARE)
        val antete: dynamic = js("({})")
        antete["X-TinCont"] = "1"
        if (corp != null) antete["Content-Type"] = tip
        S.cont?.id?.let { antete["X-Cont"] = it }
        val r = try { window.fetch("/web$cale", RequestInit(method = metoda, headers = antete, body = corp, cache = "no-store".asDynamic())).await() } catch (_: Throwable) { throw FaraRaspuns() }
        if (r.ok) return r
        val j = try { Json.parseToJsonElement(r.text().await()).jsonObject } catch (_: Throwable) { null }; val m = j?.get("eroare")?.jsonPrimitive?.contentOrNull
        if (r.status == 401.toShort()) S.iesit()
        // În altă filă s-a intrat în alt cont. Tot ce e pe ecran aici e al celui dinainte, deci pagina o ia de la capăt.
        if (j?.get("altCont") != null) { reincarca("În acest browser ai intrat în alt cont."); awaitCancellation() }
        throw Refuz(r.status.toInt(), m ?: "Serverul nu a putut răspunde acum. Încearcă mai târziu.", j)
    }
    suspend fun cere(metoda: String, cale: String, corp: JsonObject? = null) = Json.parseToJsonElement(brut(metoda, cale, corp?.toString()).text().await()).jsonObject
}
fun JsonObject.text(k: String) = getValue(k).jsonPrimitive.content
fun corp(vararg c: Pair<String, String>) = JsonObject(c.associate { (k, v) -> k to JsonPrimitive(v) })

const val PREVIZUALIZARE = "Asta e doar o previzualizare, cu date de exemplu. Aici nu se plătește și nu se trimite nimic."

/** Starea aplicației. În browser nu rămâne nimic salvat: datele sunt în cont, iar aici doar cât e pagina deschisă. */
object S {
    val lucru = MainScope()
    /** Administratorul vede aplicația ca un client: starea contului e a clientului, datele sunt inventate și nimic nu pleacă de aici. */
    var previzualizare = false; private set
    fun arataCa(c: JsonObject) { previzualizare = true; uitaOblio(); proprii = null; netrimiseAici = emptyList(); facturare = null; documente = emptySet(); evidenta = Exemplu.evidenta(azi); an = azi.an; pune(c); uitaEcranul() }
    var pornita = false
    var cont: StareCont? = null
    var evidenta: Evidenta? = null
    var revizie = 0
    /** Operațiunile care au document în cont. */
    var documente = emptySet<Int>()
    /** Amprenta fiecărui document, ca unul citit deja să nu se mai citească o dată. */
    var amprente = emptyMap<Int, String>(); private set
    /** Operațiunea abia salvată: registrul derulează până la ea și o evidențiază. O ia registrul, o singură dată. */
    var salvata: Int? = null
    /** Factura primită pe care omul o trece la cheltuieli, cu PDF-ul ei și numărul plății (0 la una nouă). O ia ecranul plății aceleia, o singură dată. */
    /** Alese în foaia „Ce adaugi?”: bonul fotografiat și dacă e plată. Le ia ecranul de adăugare. */
    var bon: org.w3c.files.File? = null; var felNou: Boolean? = null; /** Clientul pentru care pornește o factură nouă. */ var pentruClient: String? = null
    /** Ce fel de document pornește „Document nou” și încasarea din bancă pentru care se emite. Se folosesc o singură dată. */
    var tipNou: String? = null; var pentruIncasare: Operatiune? = null
    var dinPrimita: Triple<FacturaPrimita, Blob, Int>? = null
    var azi = Zi.azi()
    var an = azi.an
    /** Pagina poate sta deschisă peste miezul nopții. Spune dacă s-a schimbat ziua; anul ales se mută și el dacă era cel curent. */
    fun treceZiua(): Boolean { val z = Zi.azi(); val v = azi; if (z == v) return false; azi = z; if (an == v.an) an = z.an; ziNoua(v, z); return true }
    val ani get() = evidenta?.ani(azi) ?: listOf(azi.an - 1, azi.an)
    var lucreaza = false
    var eroare: String? = null
    var eroareCitire: String? = null
    var dialog: Dialog? = null
    var mesaj: String? = null
    var firmaOblio: FirmaOblio? = null; set(v) { field = v; if (v != null) firmaStiuta = true }
    /** Am aflat dacă omul are Oblio legat. */ private var firmaStiuta = false
    /** Cât lista facturilor nu a venit, zero netrimise înseamnă doar că nu știm. */
    val facturiNestiute get() = !previzualizare && (proprii == null || !firmaStiuta || firmaOblio != null && facturi == null)
    suspend fun aduFacturile() { if (proprii == null) { iaFacturare(); reiaProprii() }; if (!firmaStiuta) iaFirmaOblio(); if (firmaOblio != null && facturi == null) reiaFacturi() }
    var noiOblio: ImportOblio? = null
    /** Facturile din Oblio, așa cum au venit ultima oară; null până la prima citire. */
    var facturi: List<FacturaOblio>? = null
    /** Facturile făcute în ȚinCont, în aceeași formă ca cele din Oblio; null până la prima citire. */
    var proprii: List<FacturaOblio>? = null
    var facturare: Facturare? = null
    val deIncasat get() = (facturi.orEmpty() + proprii.orEmpty()).let { f -> evidenta?.let { FacturaDeIncasat.gaseste(f, it.registru) } }.orEmpty()
    suspend fun iaFacturare() { if (previzualizare) { facturare = Facturare(); return }; facturare = Facturare.dinJson(Server.brut("GET", "/facturare").text().await()) }
    suspend fun reiaProprii() { if (facturare?.gata != true) { proprii = emptyList(); netrimiseAici = emptyList(); return }; val t = Server.brut("GET", "/facturi/lista").text().await(); proprii = FacturaOblio.lista(t); netrimiseAici = FacturaNetrimisa.gaseste(FacturaOblio.netrimise(t), azi) }
    var netrimiseOblio = emptyList<FacturaNetrimisa>()
    var netrimiseAici = emptyList<FacturaNetrimisa>()
    val netrimise get() = (netrimiseOblio + netrimiseAici).sortedBy { it.termen }
    private var ultimaOblio = 0L
    val acces get() = (cont?.accesPana ?: 0) > acum()
    val abonare get() = cont!!.let { StareAbonament.din(it.stare, it.accesPana, it.abonament, acum()) }

    /** Rulează ceva care durează. Cât lucrează, butoanele stau oprite; orice eroare se arată omului. */
    fun fa(f: suspend () -> Unit) {
        if (lucreaza) { if (incarca) laDeschidere(f); return }
        lucreaza = true; deseneaza()
        lucru.launch { try { f() } catch (e: Throwable) { if (e !is Refuz || e.cod != 401) { if (e.mesaj.startsWith("Ceva")) console.error(e); eroare = e.mesaj } } finally { lucreaza = false; deseneaza() } }
    }
    /** Ce încarcă un ecran când se deschide. Dacă ecranul dinainte încă lucrează, îi așteaptă rândul, altfel ar rămâne gol. */
    fun laDeschidere(f: suspend () -> Unit) { lucru.launch { while (lucreaza) delay(40); fa { incarca = true; try { f() } finally { incarca = false } } } }
    /** Lucrează doar o încărcare, nu ceva cerut de om: ce apasă el între timp așteaptă, nu se pierde. */
    private var incarca = false
    fun incearca(f: () -> Unit) { try { f() } catch (e: Throwable) { eroare = e.mesaj }; deseneaza() }
    /** Același mesaj spus de două ori la rând stă de fiecare dată cât trebuie. */
    private var alCatelea = 0
    fun spune(t: String) { mesaj = t; val n = ++alCatelea; deseneaza(); lucru.launch { delay(3_500); if (n == alCatelea) { mesaj = null; deseneaza() } } }

    fun iesit() { Cautare.uita(); Citiri.uita(); amprente = emptyMap(); salvata = null; dinPrimita = null; bon = null; felNou = null; pentruClient = null; tipNou = null; pentruIncasare = null; cont = null; evidenta = null; revizie = 0; documente = emptySet(); uitaOblio(); proprii = null; netrimiseAici = emptyList(); facturare = null; dialog = null; mesaj = null; an = azi.an; deseneaza() }

    fun pune(c: JsonObject) { cont = StareCont(c.text("email"), c.text("accesPana").toLong(), c.text("abonament") == "true", c.text("seOpreste") == "true", c["stare"]?.jsonPrimitive?.contentOrNull, c["plan"]?.jsonPrimitive?.contentOrNull != "lunar", c["seTaxeaza"]?.jsonPrimitive?.longOrNull ?: 0, c["admin"]?.jsonPrimitive?.booleanOrNull == true, c["id"]?.jsonPrimitive?.contentOrNull, c["sursa"]?.jsonPrimitive?.contentOrNull).let { if (it.apple && it.seTaxeaza == 0L) it.copy(seTaxeaza = it.accesPana) else it }; if (!previzualizare) anuntaFilele() }
    /** Ia contul și, dacă s-a schimbat pe alt dispozitiv, evidența nouă. */
    suspend fun improspateaza() {
        if (previzualizare) return
        treceZiua()
        val c = Server.cere("GET", "/cont")
        val r = c.text("revizie").toInt()
        val nou = cont == null || r != revizie; if (nou) { iaEvidenta(); iaDocumente() }
        pune(c)
        if (nou) curataCopiile()
    }
    private suspend fun iaEvidenta() {
        val r = Server.cere("GET", "/evidenta")
        val d = r["date"]?.jsonPrimitive?.contentOrNull
        val e = try { d?.let(Evidenta::dinJson) } catch (x: Throwable) { console.error(x); eroareCitire = "Evidența din cont a fost făcută cu o versiune mai nouă. Reîncarcă pagina."; null }
        if (d != null && e == null) return
        eroareCitire = null; evidenta = e; revizie = r.text("revizie").toInt()
    }
    suspend fun iaDocumente() { amprente = Server.cere("GET", "/documente").getValue("documente").jsonArray.associate { it.jsonObject.text("id").toInt() to it.jsonObject.text("amprenta") }; documente = amprente.keys; evidenta = evidenta?.dupaDocumente(documente) }

    /**
     * Schimbă evidența. E gata abia după ce a ajuns în cont. Dacă între timp s-a schimbat pe telefon,
     * ia varianta nouă și aplică schimbarea peste ea, deci nu se pierde nimic din ce s-a adăugat acolo.
     */
    suspend fun modifica(f: (Evidenta?) -> Evidenta) {
        if (eroareCitire != null) throw EroareCuMesaj(eroareCitire!!)
        if (!acces) throw EroareCuMesaj("Contul este închis până la plată. Datele tale rămân în cont.")
        if (previzualizare) { evidenta = f(evidenta); return }
        repeat(4) {
            val n = f(evidenta); val j = n.json()
            try {
                revizie = Server.cere("PUT", "/evidenta", buildJsonObject { put("baza", revizie); put("date", j) }).text("revizie").toInt()
                evidenta = n
                return
            } catch (e: FaraRaspuns) { if (aAjuns(n, j)) return; throw e
            } catch (e: Refuz) { if (e.nesigur && aAjuns(n, j)) return; if (e.cod != 409) throw e; iaEvidenta(); iaDocumente(); if (eroareCitire != null) throw EroareCuMesaj(eroareCitire!!) }
        }
        throw EroareCuMesaj("Evidența se schimbă chiar acum pe alt dispozitiv. Încearcă din nou.")
    }
    /** Răspunsul s-a pierdut. Dacă în cont e chiar ce am trimis, salvarea a reușit și omul nu o mai face o dată. */
    private suspend fun aAjuns(n: Evidenta, trimis: String): Boolean { for (i in 0..1) { delay(400L + 900 * i)
        val r = try { Server.cere("GET", "/evidenta") } catch (e: EroareCuMesaj) { continue } catch (e: Refuz) { if (e.cod == 401) throw e; continue }
        if (r["date"]?.jsonPrimitive?.contentOrNull != trimis) return false
        evidenta = n; revizie = r.text("revizie").toInt(); return true }
        return false }
    /** f poate rula de mai multe ori, pe evidența cea mai nouă, și după o încercare al cărei răspuns s-a pierdut. Ce adaugă trebuie să recunoască ce a pus deja: vezi Pusa. */
    suspend fun schimba(f: (Evidenta) -> Evidenta) = modifica { f(checkNotNull(it)) }

    suspend fun trimiteDocument(id: Int, b: Blob) { val r = Server.brut("PUT", "/documente/$id", b, "application/octet-stream").text().await(); amprente = amprente + (id to Json.parseToJsonElement(r).jsonObject.text("amprenta")); documente = documente + id }
    suspend fun document(id: Int): Blob {
        val b = Server.brut("GET", "/documente/$id").arrayBuffer().await()
        val pdf = Uint8Array(b, 0, minOf(4, b.byteLength)).let { it.length == 4 && it[0].toInt() == 0x25 && it[1].toInt() == 0x50 }
        return Blob(arrayOf(b), org.w3c.files.BlobPropertyBag(type = if (pdf) "application/pdf" else "image/jpeg"))
    }
    /** Aceeași operațiune pusă de mai multe ori se socotește de mai multe ori, deci rămâne una singură, iar omul află. */
    private suspend fun curataCopiile() { if (!acces || eroareCitire != null) return
        val sterse = mutableListOf<Operatiune>(); for (o in evidenta?.copiiDeSters { it in documente }.orEmpty()) { try { sterge(o.id) } catch (x: Throwable) { console.error(x); break }; sterse += o }
        if (sterse.isNotEmpty()) eroare = textCopii(sterse) }
    /** redeschide: din Verificare se corectează și o lună închisă, după ce omul a fost întrebat. Atunci documentul trece la cea care rămâne, dacă ea nu are. */
    suspend fun sterge(id: Int, redeschide: Boolean = false) {
        val la = if (redeschide) primesteDocumentul(id) else null; val b = la?.let { document(id) }
        schimba { if (redeschide) it.repara(Reparatie.Sterge(id)) else it.sterge(id) }
        // Dacă mutarea nu merge, documentul rămâne în cont și se vede la Copie de siguranță.
        if (la != null && b != null) trimiteDocument(la, b)
        if (id in documente) try { stergeDocument(id) } catch (_: Refuz) { }
    }
    /** Aceeași operațiune, rămasă în registru fără document, dacă cea ștearsă are unul. */
    fun primesteDocumentul(sters: Int): Int? { val r = evidenta?.registru ?: return null; val o = r.cu(sters) ?: return null; if (sters !in documente) return null
        return r.dublura(!o.fel.esteIncasare, o.document, o.explicatie, o.suma, o.data, sters, o.valuta?.takeIf { it.eBuna }?.let { it.suma to it.moneda })?.takeIf { it.fel != Dublura.Fel.altaSuma }?.operatiune?.id?.takeIf { it !in documente } }
    /** Face importul și spune câte operațiuni au intrat și pe ce zile, cu cea mai nouă dintre ele; null dacă erau toate deja acolo. */
    suspend fun adu(una: String, multe: String, f: (Evidenta) -> Evidenta): Pair<String, Operatiune>? {
        var inainte = emptySet<Int>(); schimba { v -> inainte = v.registru.operatiuni.map { it.id }.toSet(); f(v) }
        val noi = evidenta!!.registru.operatiuni.filter { it.id !in inainte }.ifEmpty { return null }
        return "Am adăugat ${numarat(noi.size, una, multe)}, ${interval(noi.minOf { it.data }, noi.maxOf { it.data })}" to noi.maxWithOrNull(compareBy({ it.data }, { it.id }))!!
    }
    suspend fun stergeDocument(id: Int) { documente = documente - id; amprente = amprente - id; Server.brut("DELETE", "/documente/$id") }

    // Oblio
    suspend fun iaFirmaOblio() { firmaOblio = Server.cere("GET", "/oblio")["firma"]?.let { it as? JsonObject }?.let { FirmaOblio(it.text("cif"), it.text("company")) }; firmaStiuta = true }
    suspend fun facturiOblio(an: Int): List<FacturaOblio> {
        val toate = mutableListOf<FacturaOblio>()
        while (true) {
            val t = Server.brut("GET", "/oblio/facturi?de=${Zi(an - 2, 1, 1).iso}&pana=${azi.iso}&offset=${toate.size}").text().await()
            val r = try { FacturaOblio.lista(t) } catch (_: Exception) { throw EroareCuMesaj("Oblio a trimis un răspuns pe care aplicația nu îl înțelege. Nu s-a importat nimic.") }
            toate += r
            if (r.size < 100) return toate
            if (toate.size >= 20_000) throw EroareCuMesaj("Sunt prea multe facturi în Oblio pentru un singur import.")
            delay(700)
        }
    }
    fun uitaOblio() { firmaOblio = null; firmaStiuta = false; noiOblio = null; facturi = null; netrimiseOblio = emptyList(); ultimaOblio = 0 }
    suspend fun reiaFacturi() {
        val f = facturiOblio(azi.an)
        facturi = f; ultimaOblio = acum()
        noiOblio = ImportOblio.din(f, (evidenta ?: return).registru, ImportOblio.aniDeAnuntat(azi), azi).takeIf { it.noi.isNotEmpty() }
        netrimiseOblio = FacturaNetrimisa.gaseste(f, azi)
    }
    /** Trece pe factură o încasare care e deja în registru. Se uită întâi dacă nu e și acolo. [stiute]: câte la fel, din aceeași zi, avea factura când omul a cerut-o, ca a doua rată egală să nu pară o repetare. */
    suspend fun marcheaza(i: IncasareOblio, stiute: Int = 0) {
        // Câte la fel are registrul; cea de acum e printre ele, deci factura poate avea cel mult una mai puțin.
        val inRegistru = evidenta?.registru?.incasariLaFel(listOf(i.serie, i.numar).filter { it.isNotEmpty() }.joinToString(" "), i.data, i.suma) ?: 0; val cate = maxOf(stiute, inRegistru - 1)
        proprii.orEmpty().firstOrNull { it.serie == i.serie && it.numar == i.numar }?.let { f ->
            val x = DetaliiFactura.dinJson(Server.brut("GET", "/facturi/${f.id.removePrefix("tc-")}").text().await()).second; if (x.laFel(i.data, i.suma) > cate) return
            // Serverul primește 30 de caractere, deci un număr lung se scurtează ca să încapă și „plata 2”.
            val nr = i.document.trim().ifEmpty { "Banca" }.take(30); fun liber(n: String) = x.documentLiber(n, i.data, i.suma)
            Server.brut("POST", "/facturi/incasare", i.copy(document = liber(nr).takeIf { it.length <= 30 } ?: liber(nr.take(20))).json()); return
        }
        val f = FacturaOblio.lista(Server.brut("GET", "/oblio/factura?serie=${encodeURIComponent(i.serie)}&numar=${encodeURIComponent(i.numar)}").text().await())
        when (i.verifica(f)) {
            IncasareOblio.Verificare.dejaMarcata -> { val x = f.first { it.serie == i.serie && it.numar == i.numar && it.activa }; if (x.laFel(i.data, i.suma) <= cate && (x.rest ?: Bani.zero) >= i.suma) Server.brut("PUT", "/oblio/incasare", i.json()) }
            IncasareOblio.Verificare.platita -> throw EroareCuMesaj("Factura ${i.serie} ${i.numar} are deja altă încasare în Oblio.")
            IncasareOblio.Verificare.lipsa -> throw EroareCuMesaj("Nu mai găsesc factura ${i.serie} ${i.numar} în Oblio.")
            IncasareOblio.Verificare.sePoate -> Server.brut("PUT", "/oblio/incasare", i.json())
        }
    }
    /** Încasările sunt deja în registru; aici se marchează și în Oblio. Ce nu merge rămâne de marcat din Facturi. */
    suspend fun marcheazaToate(l: List<IncasareOblio>, stiute: Int = 0) {
        if (l.isEmpty()) return
        val picate = l.mapNotNull { i -> try { marcheaza(i, stiute); null } catch (e: Throwable) { if (e is Refuz && e.cod == 401) throw e; i to e.mesaj } }
        try { reiaProprii(); if (firmaOblio != null) reiaFacturi() } catch (e: Refuz) { if (e.cod == 401) throw e } catch (_: EroareCuMesaj) { }
        if (picate.isNotEmpty()) eroare = "Încasarea e în registru, dar pe factură nu s-a marcat: ${picate.joinToString { "${it.first.serie} ${it.first.numar}" }}. ${picate[0].second} Încearcă din nou din Facturi."
    }
    fun pornesteOblio() { lucru.launch { verificaOblio() } }
    /** Încasări noi și facturi netrimise, găsite singure cel mult o dată pe oră. Fără succes nu deranjează. */
    suspend fun verificaOblio() {
        if (previzualizare || evidenta == null || !acces || acum() - ultimaOblio < 3_600) return
        ultimaOblio = acum()
        try {
            iaFacturare(); reiaProprii(); deseneaza()
            iaFirmaOblio(); if (firmaOblio == null) return
            reiaFacturi(); aduOdataDinOblio()
        } catch (_: Exception) { ultimaOblio = 0 }
        deseneaza()
    }
}

/** Câte încasări egale are factura în ziua dată. */
fun FacturaOblio.laFel(z: Zi, suma: Bani) = incasari.orEmpty().count { it.data == z && it.valoare == suma }
fun DetaliiFactura.laFel(z: Zi, suma: Bani) = incasari.count { it.data == z.iso && it.suma == suma.valoare }
/** Serverul ia aceeași zi, sumă și document drept aceeași plată trimisă din nou. A doua rată egală are deci alt document. */
fun DetaliiFactura.documentLiber(document: String, z: Zi, suma: Bani): String { val puse = incasari.filter { it.data == z.iso && it.suma == suma.valoare }.map { it.document }; return generateSequence(1) { it + 1 }.map { if (it == 1) document else "$document, plata $it" }.first { it !in puse } }

/** Operațiunea pe care o adaugă un ecran. Dacă prima încercare a ajuns în cont, dar răspunsul s-a pierdut, a doua o găsește acolo și nu o mai pune o dată. */
class Pusa {
    var id = 0; private set
    /** Tot ce s-a trimis până acum: omul poate schimba ceva între încercări, iar în cont poate fi oricare. */
    private val incercate = mutableListOf<Operatiune>()
    /** [din]: evidența de acum; [adauga] întoarce evidența nouă și numărul operațiunii. null dacă e deja acolo. */
    fun pune(din: Evidenta, adauga: (Evidenta) -> Pair<Evidenta, Int>): Evidenta? {
        incercate.firstOrNull { din.registru.cu(it.id) == it }?.let { id = it.id; return null }
        return adauga(din).let { (r, i) -> id = i; incercate += r.registru.cu(i)!!; r }
    }
    /** Ce a pus mai devreme e încă acolo, neschimbat de altcineva? */
    fun eIn(r: Registru) = incercate.any { r.cu(it.id) == it }
    /** S-a terminat cu bine: ce urmează e altă operațiune. */
    fun gata() { incercate.clear() }
}

private external fun encodeURIComponent(s: String): String

/** Golește tot și reîncarcă pagina, ca nimic din contul dinainte să nu rămână în memorie. Mesajul se arată după. */
fun reincarca(mesaj: String?) {
    S.iesit(); uitaEcranul(); try { if (mesaj != null) window.sessionStorage.setItem("mesaj", mesaj) } catch (_: Throwable) { }
    window.history.replaceState(null, "", "#/acasa"); window.location.reload()
}
fun mesajDupaReincarcare() { try { window.sessionStorage.getItem("mesaj")?.let { window.sessionStorage.removeItem("mesaj"); S.spune(it) } } catch (_: Throwable) { } }
/** Celelalte file află imediat că aici s-a schimbat contul. */
private val file: dynamic = try { js("globalThis.BroadcastChannel ? new BroadcastChannel('cont') : null") } catch (_: Throwable) { null }
private var anuntat: String? = null
private fun anuntaFilele() { val id = S.cont?.id; if (id != anuntat) { anuntat = id; file?.postMessage(id ?: "") } }
fun anuntaIesirea() { anuntat = null; file?.postMessage("") }
fun ascultaFilele() { file?.onmessage = { m: dynamic -> val id = m.data as? String; if (S.cont != null && !S.previzualizare && id != S.cont?.id) reincarca(if (id.isNullOrEmpty()) "Ai ieșit din cont în altă filă." else "În acest browser ai intrat în alt cont.") } }

/** Cursul oficial, luat prin site pentru că BNR nu răspunde direct paginilor web. Pleacă doar anul. */
suspend fun cursBNR(moneda: String, zi: Zi): CursBNR? {
    suspend fun ia(f: String) = try { Server.brut("GET", "/curs/$f").text().await() } catch (_: Exception) { null }
    for (f in listOf("zi", "${zi.an}", "${zi.an - 1}")) ia(f)?.let { CursBNR.bnr(it, moneda, zi) }?.let { return it }
    return ia("bce")?.let { CursBNR.bce(it, moneda, zi) }
}
