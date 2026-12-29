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

class EroareCuMesaj(m: String) : Exception(m)
class Refuz(val cod: Int, m: String) : Exception(m)
val Throwable.mesaj get() = if (this is EroareCuMesaj || this is Refuz || this is EroareRegistru || this is EroareExtras) message!! else "Ceva nu a mers. Încearcă din nou."

data class StareCont(val email: String, val accesPana: Long, val abonament: Boolean, val seOpreste: Boolean)
fun acum() = (kotlin.js.Date.now() / 1000).toLong()

/** Vorbește cu serverul prin adresa site-ului. Cheia contului stă într-un cookie pe care pagina nu îl poate citi. */
object Server {
    suspend fun brut(metoda: String, cale: String, corp: dynamic = null, tip: String = "application/json"): org.w3c.fetch.Response {
        val antete: dynamic = js("({})")
        antete["X-TinCont"] = "1"
        if (corp != null) antete["Content-Type"] = tip
        val r = try { window.fetch("/web$cale", RequestInit(method = metoda, headers = antete, body = corp, cache = "no-store".asDynamic())).await() } catch (_: Throwable) { throw EroareCuMesaj("Nu ai internet sau serverul nu răspunde. Nu s-a pierdut nimic, încearcă din nou.") }
        if (r.ok) return r
        val m = try { Json.parseToJsonElement(r.text().await()).jsonObject["eroare"]?.jsonPrimitive?.content } catch (_: Throwable) { null }
        if (r.status == 401.toShort()) S.iesit()
        throw Refuz(r.status.toInt(), m ?: "Serverul nu a putut răspunde acum. Încearcă mai târziu.")
    }
    suspend fun cere(metoda: String, cale: String, corp: JsonObject? = null) = Json.parseToJsonElement(brut(metoda, cale, corp?.toString()).text().await()).jsonObject
}
fun JsonObject.text(k: String) = getValue(k).jsonPrimitive.content
fun corp(vararg c: Pair<String, String>) = JsonObject(c.associate { (k, v) -> k to JsonPrimitive(v) })

/** Starea aplicației. În browser nu rămâne nimic salvat: datele sunt în cont, iar aici doar cât e pagina deschisă. */
object S {
    val lucru = MainScope()
    var pornita = false
    var cont: StareCont? = null
    var evidenta: Evidenta? = null
    var revizie = 0
    /** Operațiunile care au document în cont. */
    var documente = emptySet<Int>()
    var azi = Zi.azi()
    var an = azi.an
    var lucreaza = false
    var eroare: String? = null
    var eroareCitire: String? = null
    var dialog: Dialog? = null
    var mesaj: String? = null
    var firmaOblio: FirmaOblio? = null
    var noiOblio: ImportOblio? = null
    var netrimise = emptyList<FacturaNetrimisa>()
    private var ultimaOblio = 0L
    val acces get() = (cont?.accesPana ?: 0) > acum()

    /** Rulează ceva care durează. Cât lucrează, butoanele stau oprite; orice eroare se arată omului. */
    fun fa(f: suspend () -> Unit) {
        if (lucreaza) return
        lucreaza = true; deseneaza()
        lucru.launch { try { f() } catch (e: Throwable) { if (e !is Refuz || e.cod != 401) { if (e.mesaj.startsWith("Ceva")) console.error(e); eroare = e.mesaj } } finally { lucreaza = false; deseneaza() } }
    }
    fun incearca(f: () -> Unit) { try { f() } catch (e: Throwable) { eroare = e.mesaj }; deseneaza() }
    fun spune(t: String) { mesaj = t; deseneaza(); lucru.launch { delay(3_500); if (mesaj == t) { mesaj = null; deseneaza() } } }

    fun iesit() { cont = null; evidenta = null; revizie = 0; documente = emptySet(); firmaOblio = null; noiOblio = null; netrimise = emptyList(); ultimaOblio = 0; dialog = null; mesaj = null; an = azi.an; deseneaza() }

    private fun pune(c: JsonObject) { cont = StareCont(c.text("email"), c.text("accesPana").toLong(), c.text("abonament") == "true", c.text("seOpreste") == "true") }
    /** Ia contul și, dacă s-a schimbat pe alt dispozitiv, evidența nouă. */
    suspend fun improspateaza() {
        azi = Zi.azi()
        val c = Server.cere("GET", "/cont")
        val r = c.text("revizie").toInt()
        if (cont == null || r != revizie) { iaEvidenta(); iaDocumente() }
        pune(c)
    }
    private suspend fun iaEvidenta() {
        val r = Server.cere("GET", "/evidenta")
        val d = r["date"]?.jsonPrimitive?.contentOrNull
        val e = try { d?.let(Evidenta::dinJson) } catch (x: Throwable) { console.error(x); eroareCitire = "Evidența din cont a fost făcută cu o versiune mai nouă. Reîncarcă pagina."; null }
        if (d != null && e == null) return
        eroareCitire = null; evidenta = e; revizie = r.text("revizie").toInt()
    }
    suspend fun iaDocumente() { documente = Server.cere("GET", "/documente").getValue("documente").jsonArray.map { it.jsonObject.text("id").toInt() }.toSet() }

    /**
     * Schimbă evidența. E gata abia după ce a ajuns în cont. Dacă între timp s-a schimbat pe telefon,
     * ia varianta nouă și aplică schimbarea peste ea, deci nu se pierde nimic din ce s-a adăugat acolo.
     */
    suspend fun modifica(f: (Evidenta?) -> Evidenta) {
        if (eroareCitire != null) throw EroareCuMesaj(eroareCitire!!)
        if (!acces) throw EroareCuMesaj("Perioada gratuită sau abonamentul s-a încheiat. Datele rămân în cont; ca să adaugi sau să modifici, alege un abonament din Acasă.")
        repeat(4) {
            val n = f(evidenta)
            try {
                revizie = Server.cere("PUT", "/evidenta", buildJsonObject { put("baza", revizie); put("date", n.json()) }).text("revizie").toInt()
                evidenta = n
                return
            } catch (e: Refuz) { if (e.cod != 409) throw e; iaEvidenta(); iaDocumente(); if (eroareCitire != null) throw EroareCuMesaj(eroareCitire!!) }
        }
        throw EroareCuMesaj("Evidența se schimbă chiar acum pe alt dispozitiv. Încearcă din nou.")
    }
    suspend fun schimba(f: (Evidenta) -> Evidenta) = modifica { f(checkNotNull(it)) }

    suspend fun trimiteDocument(id: Int, b: Blob) { Server.brut("PUT", "/documente/$id", b, "application/octet-stream"); documente = documente + id }
    suspend fun document(id: Int): Blob {
        val b = Server.brut("GET", "/documente/$id").arrayBuffer().await()
        val pdf = Uint8Array(b, 0, minOf(4, b.byteLength)).let { it.length == 4 && it[0].toInt() == 0x25 && it[1].toInt() == 0x50 }
        return Blob(arrayOf(b), org.w3c.files.BlobPropertyBag(type = if (pdf) "application/pdf" else "image/jpeg"))
    }
    suspend fun sterge(id: Int) {
        schimba { it.sterge(id) }
        if (id in documente) { documente = documente - id; try { Server.brut("DELETE", "/documente/$id") } catch (_: Refuz) { } }
    }

    // Oblio
    suspend fun iaFirmaOblio() { firmaOblio = Server.cere("GET", "/oblio")["firma"]?.let { it as? JsonObject }?.let { FirmaOblio(it.text("cif"), it.text("company")) } }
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
    fun pornesteOblio() { lucru.launch { verificaOblio() } }
    /** Încasări noi și facturi netrimise, găsite singure cel mult o dată pe oră. Fără succes nu deranjează. */
    suspend fun verificaOblio() {
        if (evidenta == null || !acces || acum() - ultimaOblio < 3_600) return
        ultimaOblio = acum()
        try {
            iaFirmaOblio(); if (firmaOblio == null) return
            val f = facturiOblio(azi.an)
            noiOblio = ImportOblio.din(f, (evidenta ?: return).registru, azi.an, azi).takeIf { it.noi.isNotEmpty() }
            netrimise = FacturaNetrimisa.gaseste(f, azi)
        } catch (_: Exception) { ultimaOblio = 0 }
        deseneaza()
    }
}

/** Cursul oficial, luat prin site pentru că BNR nu răspunde direct paginilor web. Pleacă doar anul. */
suspend fun cursBNR(moneda: String, zi: Zi): CursBNR? {
    suspend fun ia(f: String) = try { Server.brut("GET", "/curs/$f").text().await() } catch (_: Exception) { null }
    for (f in listOf("zi", "${zi.an}", "${zi.an - 1}")) ia(f)?.let { CursBNR.bnr(it, moneda, zi) }?.let { return it }
    return ia("bce")?.let { CursBNR.bce(it, moneda, zi) }
}
