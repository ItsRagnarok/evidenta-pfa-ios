package ro.evidentapfa.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.core.util.writeBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ro.evidentapfa.core.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ContOblio(val email: String, val cheie: String, val firma: FirmaOblio) {
    fun json() = JSONObject().put("email", email).put("cheie", cheie).put("cif", firma.cif).put("firma", firma.company).toString()
    companion object { fun dinJson(s: String) = JSONObject(s).let { ContOblio(it.getString("email"), it.getString("cheie"), FirmaOblio(it.getString("cif"), it.getString("firma"))) } }
}

/** Ține un secret criptat cu o cheie din Android Keystore, care nu poate ieși din telefon. Nu intră în copii de siguranță. */
open class Seif(c: Context, private val nume: String) {
    private val fisier = AtomicFile(File(c.noBackupFilesDir, "$nume.sigur"))
    private fun cheie(): SecretKey {
        (KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(nume, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(nume, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    open fun salveaza(text: String) {
        val a = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, cheie()) }
        fisier.writeBytes(a.iv + a.doFinal(text.encodeToByteArray()))
    }
    open fun citeste(): String? {
        if (!fisier.baseFile.exists()) return null
        val b = fisier.readFully()
        val a = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, cheie(), GCMParameterSpec(128, b, 0, 12)) }
        return try { a.doFinal(b, 12, b.size - 12).decodeToString() } catch (_: java.security.GeneralSecurityException) { throw EroareCuMesaj("Telefonul nu mai poate citi datele de conectare salvate. Conectează din nou contul.") }
    }
    open fun sterge() { fisier.delete() }
}

class Raspuns(val cod: Int, val text: String)
object Retea {
    suspend fun octeti(url: String, metoda: String, corp: ByteArray?, tip: String, autorizare: String?, cont: String? = null): Pair<Int, ByteArray> = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metoda; c.instanceFollowRedirects = false; c.connectTimeout = 15_000; c.readTimeout = 60_000; c.useCaches = false
            autorizare?.let { c.setRequestProperty("Authorization", it) }; cont?.let { c.setRequestProperty("X-Cont", it) }
            if (corp != null) { c.doOutput = true; c.setFixedLengthStreamingMode(corp.size); c.setRequestProperty("Content-Type", tip); c.outputStream.use { it.write(corp) } }
            val cod = c.responseCode
            cod to ((if (cod < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
        } finally { c.disconnect() }
    }
    /** Nu urmează redirecționări: una ar putea trimite cheia la altă adresă. */
    suspend fun cere(url: String, post: String? = null, tip: String = "application/x-www-form-urlencoded", autorizare: String? = null, urmeaza: Boolean = false): Raspuns = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = urmeaza; c.connectTimeout = 15_000; c.readTimeout = 30_000; c.useCaches = false
            autorizare?.let { c.setRequestProperty("Authorization", it) }
            if (post != null) { c.doOutput = true; c.setRequestProperty("Content-Type", tip); c.outputStream.use { it.write(post.encodeToByteArray()) } }
            val cod = c.responseCode
            Raspuns(cod, (if (cod < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally { c.disconnect() }
    }
    fun formular(vararg c: Pair<String, String>) = c.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8") }
}

class CerereOblio(val metoda: String, val url: String, val corp: String?, val tip: String, val autorizare: String?)
/** Oblio a înțeles cererea și a refuzat-o, deci sigur nu a făcut nimic. */
class RefuzOblio(m: String) : EroareCuMesaj(m)

/** Vorbește direct cu Oblio, fără alt server. */
class ClientOblio(private val trimite: suspend (CerereOblio) -> Raspuns = { c -> Retea.octeti(c.url, c.metoda, c.corp?.encodeToByteArray(), c.tip, c.autorizare).let { (cod, b) -> Raspuns(cod, b.decodeToString()) } }) {
    private suspend fun <T> cere(url: String, post: String? = null, token: String? = null, metoda: String = if (post == null) "GET" else "POST", tip: String = "application/x-www-form-urlencoded", citeste: (String) -> T): T {
        val r = trimite(CerereOblio(metoda, "https://www.oblio.eu/api/$url", post, tip, token?.let { "Bearer $it" }))
        when {
            r.cod == 200 -> Unit
            r.cod in setOf(401, 403) || (r.cod == 400 && token == null) -> throw EroareCuMesaj("Oblio nu a acceptat emailul sau cheia. Cheia se schimbă când îți resetezi parola Oblio.")
            // La emitere și încasare, Oblio spune ce nu e bine: seria, clientul, factura deja încasată.
            r.cod in 400..499 && r.cod != 429 && post != null -> throw RefuzOblio(RaspunsuriOblio.motiv(r.text)?.let { "Oblio a refuzat: $it" } ?: "Oblio a refuzat cererea. Verifică datele.")
            r.cod == 429 -> throw EroareCuMesaj("Prea multe cereri către Oblio. Încearcă din nou peste un minut.")
            else -> throw EroareCuMesaj("Oblio nu a putut răspunde acum (cod ${r.cod}). Încearcă mai târziu.")
        }
        return try { citeste(r.text) } catch (_: Exception) { throw EroareCuMesaj("Oblio a trimis un răspuns pe care aplicația nu îl înțelege. Nu s-a importat nimic.") }
    }
    suspend fun autentifica(email: String, cheie: String) = cere("authorize/token", Retea.formular("client_id" to email, "client_secret" to cheie), citeste = FacturaOblio::token)
    suspend fun firme(token: String) = cere("nomenclature/companies", token = token, citeste = FacturaOblio::firme).ifEmpty { throw EroareCuMesaj("Contul Oblio nu are nicio firmă.") }
    /** Facturile emise între cele două date, cu încasările lor. */
    suspend fun facturi(token: String, cif: String, de: Zi, pana: Zi): List<FacturaOblio> {
        val toate = mutableListOf<FacturaOblio>()
        while (true) {
            val r = cere("docs/invoice/list?" + Retea.formular("cif" to cif, "issuedAfter" to de.iso, "issuedBefore" to pana.iso, "draft" to "0", "canceled" to "0", "withCollects" to "1", "withEinvoiceStatus" to "1",
                "orderBy" to "id", "orderDir" to "ASC", "limitPerPage" to "100", "offset" to "${toate.size}"), token = token, citeste = FacturaOblio::lista)
            toate += r
            if (r.size < 100) return toate
            if (toate.size >= 20_000) throw EroareCuMesaj("Sunt prea multe facturi în Oblio pentru un singur import.")
            delay(400)   // limita Oblio: 30 de cereri la 10 secunde
        }
    }
    suspend fun serii(token: String, cif: String) = cere("nomenclature/series?" + Retea.formular("cif" to cif), token = token, citeste = RaspunsuriOblio::serii)
    suspend fun produse(token: String, cif: String): List<ProdusFacturare> {
        val toate = mutableListOf<ProdusFacturare>(); var de = 0
        while (de < 5_000) { val r = cere("nomenclature/products?" + Retea.formular("cif" to cif, "offset" to "$de"), token = token, citeste = RaspunsuriOblio::produse); toate += r; if (r.size < 250) break; de += 250; delay(400) }
        return toate
    }
    suspend fun clienti(token: String, cif: String): List<ClientFactura> {
        val toti = mutableListOf<ClientFactura>()
        while (toti.size < 5_000) { val r = cere("nomenclature/clients?" + Retea.formular("cif" to cif, "offset" to "${toti.size}"), token = token, citeste = RaspunsuriOblio::clienti); toti += r; if (r.size < 250) break; delay(400) }
        return toti
    }
    suspend fun emite(token: String, cif: String, f: FacturaNoua) = cere("docs/invoice", f.json(cif), token, tip = "application/json", citeste = RaspunsuriOblio::emisa)
    suspend fun trimiteSPV(token: String, cif: String, serie: String, numar: String) = cere("docs/einvoice", Retea.formular("cif" to cif, "seriesName" to serie, "number" to numar), token, citeste = RaspunsuriOblio::spv)
    /** Marchează încasarea. Se uită întâi dacă nu e deja acolo. [stiute]: câte la fel, din aceeași zi, avea factura când omul a cerut-o, ca a doua rată egală să nu pară o repetare. */
    suspend fun incaseaza(token: String, cif: String, i: IncasareOblio, stiute: Int = 0) {
        val f = cere("docs/invoice/list?" + Retea.formular("cif" to cif, "seriesName" to i.serie, "number" to i.numar, "draft" to "0", "canceled" to "0", "withCollects" to "1"), token = token, citeste = FacturaOblio::lista)
        suspend fun pune() = cere("docs/invoice/collect", Retea.formular(*i.campuri(cif).toTypedArray()), token, "PUT") { }
        when (i.verifica(f)) {
            IncasareOblio.Verificare.dejaMarcata -> { val x = f.first { it.serie == i.serie && it.numar == i.numar && it.activa }; if (x.laFel(i.data, i.suma) <= stiute) { if ((x.rest ?: Bani.zero) < i.suma) throw RefuzOblio("Factura ${i.serie} ${i.numar} are deja altă încasare în Oblio."); pune() } }
            IncasareOblio.Verificare.platita -> throw RefuzOblio("Factura ${i.serie} ${i.numar} are deja altă încasare în Oblio.")
            IncasareOblio.Verificare.lipsa -> throw RefuzOblio("Nu mai găsesc factura ${i.serie} ${i.numar} în Oblio.")
            IncasareOblio.Verificare.sePoate -> pune()
        }
    }
}

/** Ia cursul de la BNR. Trimite doar anul, nimic despre factură. */
object ClientBNR {
    /** Textul de la o adresă sau null. Se schimbă doar în teste, ca să nu plece nicio cerere. */
    internal var ia: suspend (String) -> String? = { u -> try { Retea.cere(u, urmeaza = true).takeIf { it.cod == 200 }?.text } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }
    suspend fun curs(moneda: String, zi: Zi): CursBNR? {
        // Fișierul zilei e mic; cel anual acoperă plățile mai vechi.
        for (f in listOf("nbrfxrates.xml", "files/xml/years/nbrfxrates${zi.an}.xml", "files/xml/years/nbrfxrates${zi.an - 1}.xml")) for (incercare in 0..1) {
            // BNR răspunde uneori cu o pagină de eroare; a doua încercare trece de obicei.
            if (incercare > 0) delay(1_000)
            val x = ia("https://curs.bnr.ro/$f") ?: continue
            CursBNR.bnr(x, moneda, zi)?.let { return it }
            if ("<Cube" in x) break   // fișier bun, dar fără ziua căutată
        }
        return ia("https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml")?.let { CursBNR.bce(it, moneda, zi) }
    }
}
