package ro.evidentapfa.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.AtomicFile
import androidx.core.util.writeBytes
import ro.evidentapfa.core.*
import java.io.File

/** Ține evidența în memorie și o scrie pe telefon la fiecare modificare. dosar = null: doar în memorie, pentru teste. */
class Depozit(evidenta: Evidenta?, azi: Zi, private val dosar: File?, private val seif: Seif?, val cont: Cont = Cont(null, ""), val oblio: ClientOblio = ClientOblio()) {
    var evidenta by mutableStateOf(evidenta); private set
    var eroareCitire by mutableStateOf<String?>(null); private set
    var azi by mutableStateOf(azi); private set
    var an by mutableIntStateOf(azi.an)
    /** Document trimis din altă aplicație, care așteaptă să fie adăugat ca plată. */
    var primit by mutableStateOf<ByteArray?>(null)
    /** Factura primită pe care omul o trece la cheltuieli, cu PDF-ul ei. O ia ecranul de adăugare, o singură dată. */
    var dinPrimita: Triple<FacturaPrimita, ByteArray, Int>? = null
    /** Ecranul cerut de butonul dintr-un email. */
    var ecranCerut by mutableStateOf<String?>(null)

    private val fisier = dosar?.let { AtomicFile(File(it, "evidenta.json")) }

    /** Salvează întâi pe disc; dacă scrierea eșuează, evidența din memorie rămâne cea veche. */
    fun inlocuieste(noua: Evidenta) {
        check(eroareCitire == null) { "Fișierul vechi nu poate fi citit." }
        if (!cont.acces) throw EroareCuMesaj("Contul este închis până la plată. Datele tale rămân în cont.")
        fisier?.writeBytes(noua.json().encodeToByteArray())
        evidenta = noua
        cont.schimbat()
    }
    /** Evidența venită din cont: se scrie pe telefon, dar nu pleacă înapoi. */
    fun dinCont(noua: Evidenta) { fisier?.writeBytes(noua.json().encodeToByteArray()); eroareCitire = null; evidenta = noua }
    fun modifica(f: (Evidenta) -> Evidenta) = inlocuieste(f(checkNotNull(evidenta)))

    // Documente atașate
    private val bonuri get() = dosar?.let { File(it, "bonuri") }
    /** Crește la fiecare document adăugat sau șters, ca listele să se redeseneze. */
    private var versiuneDocumente by mutableIntStateOf(0)
    fun document(id: Int): File? { versiuneDocumente; return bonuri?.let { d -> listOf("jpg", "pdf").map { File(d, "$id.$it") }.firstOrNull { it.exists() } } }
    fun salveazaDocument(d: ByteArray, id: Int) { documentDinCont(d, id); cont.documentSchimbat(id) }
    fun documentDinCont(d: ByteArray, id: Int) {
        val dir = bonuri ?: return
        dir.mkdirs()
        val (tip, altul) = if (d.estePDF) "pdf" to "jpg" else "jpg" to "pdf"
        AtomicFile(File(dir, "$id.$tip")).writeBytes(d)
        File(dir, "$id.$altul").delete()
        versiuneDocumente++
    }
    /** Șterge operațiunea și documentul ei, în ordinea asta: dacă salvarea eșuează, nu se pierde nimic. */
    fun sterge(id: Int) {
        modifica { it.sterge(id) }
        if (document(id) != null) cont.documentSchimbat(id)
        bonuri?.let { d -> listOf("jpg", "pdf").forEach { File(d, "$id.$it").delete() } }
        versiuneDocumente++
    }
    fun stergeDocumentele() { bonuri?.deleteRecursively(); versiuneDocumente++ }

    /** Aplicația poate rămâne deschisă în fundal zile la rând. */
    fun actualizeazaZiua() {
        val z = Zi.azi()
        if (dosar == null || azi == z) return
        if (an == azi.an) an = z.an
        azi = z
    }

    // Oblio, verificat singur la deschidere
    private var contInMemorie: ContOblio? = null   // doar în teste, unde nu există seif
    fun contOblio(): ContOblio? = if (seif == null) contInMemorie else seif.citeste()?.let(ContOblio::dinJson)
    fun puneContOblio(c: ContOblio?) { if (c == null) { seif?.sterge(); uitaOblio() } else seif?.salveaza(c.json()); contInMemorie = c }
    /** Facturile din Oblio, așa cum au venit ultima oară; null până la prima citire. */
    var facturi by mutableStateOf<List<FacturaOblio>?>(null); private set
    /** Facturile făcute în ȚinCont, în aceeași formă ca cele din Oblio; null până la prima citire. */
    var proprii by mutableStateOf<List<FacturaOblio>?>(null); private set
    var facturare by mutableStateOf<Facturare?>(null)
    val deIncasat get() = (facturi.orEmpty() + proprii.orEmpty()).let { f -> evidenta?.let { FacturaDeIncasat.gaseste(f, it.registru) } }.orEmpty()
    suspend fun iaFacturare() { facturare = if (cont.areFacturare && !cont.previzualizare) Facturare.dinJson(cont.api("GET", "/facturare")) else Facturare() }
    suspend fun reiaProprii() { if (facturare?.gata != true) { proprii = emptyList(); netrimiseAici = emptyList(); return }; val t = cont.api("GET", "/facturi/lista"); proprii = FacturaOblio.lista(t); netrimiseAici = FacturaNetrimisa.gaseste(FacturaOblio.netrimise(t), azi) }
    private fun uitaOblio() { noiOblio = null; facturi = null; netrimiseOblio = emptyList(); ultimaVerificare = 0 }
    suspend fun reiaFacturi() {
        val c = contOblio() ?: return
        primeste(facturiOblio(c, azi.an))
    }
    private fun primeste(f: List<FacturaOblio>) {
        facturi = f; ultimaVerificare = System.currentTimeMillis()
        netrimiseOblio = FacturaNetrimisa.gaseste(f, azi)
        noiOblio = ImportOblio.din(f, (evidenta ?: return).registru, azi.an, azi).takeIf { it.noi.isNotEmpty() }
    }
    /** Încasările sunt deja în registru; aici se marchează și în Oblio. Întoarce ce nu a mers, ca omul să știe. */
    suspend fun marcheaza(toate: List<IncasareOblio>): String? {
        if (toate.isEmpty()) return null
        val picate = mutableListOf<Pair<IncasareOblio, String>>()
        val (aici, l) = toate.partition { i -> proprii.orEmpty().any { it.serie == i.serie && it.numar == i.numar } }
        for (i in aici) try { cont.api("POST", "/facturi/incasare", i.json()) } catch (e: java.io.IOException) { picate += i to e.mesaj }
        if (aici.isNotEmpty()) try { reiaProprii() } catch (_: java.io.IOException) { }
        if (l.isNotEmpty()) try {
            val c = contOblio() ?: throw EroareCuMesaj("Contul Oblio nu mai e legat.")
            val t = oblio.autentifica(c.email, c.cheie)
            for (i in l) try { oblio.incaseaza(t, c.firma.cif, i) } catch (e: java.io.IOException) { picate += i to e.mesaj }
        } catch (e: java.io.IOException) { picate.removeAll { it.first in l }; picate += l.map { it to e.mesaj } }
        if (l.isNotEmpty()) try { reiaFacturi() } catch (_: java.io.IOException) { }
        return if (picate.isEmpty()) null else "Încasarea e în registru, dar pe factură nu s-a marcat: ${picate.joinToString { "${it.first.serie} ${it.first.numar}" }}. ${picate[0].second} Încearcă din nou din Facturi."
    }
    /** Încasări noi găsite în Oblio, de confirmat. Nimic nu intră în registru de aici. */
    var noiOblio by mutableStateOf<ImportOblio?>(null)
    /** Facturi emise în Oblio care nu au ajuns în e-Factura. */
    private var netrimiseOblio by mutableStateOf<List<FacturaNetrimisa>>(emptyList())
    private var netrimiseAici by mutableStateOf<List<FacturaNetrimisa>>(emptyList())
    val netrimise get() = (netrimiseOblio + netrimiseAici).sortedBy { it.termen }
    private var ultimaVerificare = 0L

    suspend fun verificaOblio() {
        if (evidenta == null || System.currentTimeMillis() - ultimaVerificare < 3_600_000) return
        if (cont.areFacturare && proprii == null) try { iaFacturare(); reiaProprii() } catch (_: java.io.IOException) { }
        // Fără cont conectat sau fără internet nu deranjăm: importul manual arată eroarea.
        val c = runCatching { contOblio() }.getOrNull() ?: return
        ultimaVerificare = System.currentTimeMillis()
        try {
            primeste(facturiOblio(c, azi.an))
        } catch (e: Exception) {
            ultimaVerificare = 0
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }
    suspend fun facturiOblio(c: ContOblio, an: Int) = oblio.facturi(oblio.autentifica(c.email, c.cheie), c.firma.cif, Zi(an - 2, 1, 1), azi)

    /** Scoate telefonul din cont, după ce tot ce e nou a ajuns acolo. */
    suspend fun iesiDinCont(c: Context) {
        if (cont.previzualizare) throw EroareCuMesaj("Asta e doar o previzualizare. Apasă Ieși, sus.")
        cont.sincronizeaza(this)
        if (cont.nesalvat && !cont.documenteOprite && cont.acces) throw EroareCuMesaj("Modificările nu au ajuns în cont. Verifică internetul și încearcă din nou.")
        if (cont.documenteOprite && evidenta?.registru?.operatiuni.orEmpty().any { document(it.id) != null }) throw EroareCuMesaj("Documentele atașate sunt doar pe acest telefon, deci nu te scot din cont ca să nu le pierzi.")
        cont.iesi(); IntrareGoogle.uita(c); golesteTelefonul(c)
    }

    /** Golește telefonul. Dacă ceva nu se poate șterge, se oprește și registrul rămâne. */
    fun golesteTelefonul(context: Context?) {
        bonuri?.let { check(!it.exists() || it.deleteRecursively()) { "Documentele nu au putut fi șterse." } }
        seif?.sterge()
        fisier?.let { it.delete(); check(!it.baseFile.exists()) { "Registrul nu a putut fi șters." } }
        context?.takeIf { !cont.previzualizare }?.let { File(it.cacheDir, "exporturi").deleteRecursively(); Amintiri.anuleaza(it) }
        primit = null; uitaOblio(); proprii = null; netrimiseAici = emptyList(); facturare = null; an = azi.an; versiuneDocumente++; evidenta = null
    }

    companion object {
        /** Aplicația unui client, cu date inventate, doar în memorie. Nu atinge nimic din ce e pe telefon. */
        fun caClientul(j: org.json.JSONObject): Depozit { val azi = Zi.azi(); return Depozit(Exemplu.evidenta(azi), azi, null, null, Cont.caClientul(j)) }
        fun dePeTelefon(c: Context): Depozit {
            val d = Depozit(null, Zi.azi(), c.filesDir, Seif(c, "oblio"), Cont(c))
            val f = AtomicFile(File(c.filesDir, "evidenta.json"))
            if (f.baseFile.exists() || File(c.filesDir, "evidenta.json.bak").exists())
                try { d.evidenta = Evidenta.dinJson(f.readFully().decodeToString()) } catch (e: Exception) { d.eroareCitire = e.message ?: e.javaClass.simpleName }
            return d
        }
    }
}

val ByteArray.estePDF get() = size > 4 && decodeToString(0, 4) == "%PDF"

/** Mesajul de arătat utilizatorului pentru orice eroare. */
val Throwable.mesaj: String get() = when (this) {
    is java.net.UnknownHostException -> "Nu ai internet sau serverul nu răspunde."
    is java.io.IOException -> message?.takeIf { this is EroareCuMesaj } ?: "Conexiunea sau fișierul nu a mers. Încearcă din nou."
    else -> message ?: "Ceva nu a mers. Încearcă din nou."
}
open class EroareCuMesaj(m: String) : java.io.IOException(m)

fun Context.citesteOcteti(u: Uri): ByteArray = contentResolver.openInputStream(u)?.use { f ->
    // Oprește citirea la 30 MB, oricât ar pretinde sursa că are.
    val b = java.io.ByteArrayOutputStream()
    val t = ByteArray(65_536)
    while (true) { val n = f.read(t); if (n < 0) break; b.write(t, 0, n); if (b.size() > 30_000_000) throw EroareCuMesaj("Fișierul e prea mare. Maximul este 30 MB.") }
    b.toByteArray()
} ?: throw EroareCuMesaj("Fișierul nu poate fi deschis.")
