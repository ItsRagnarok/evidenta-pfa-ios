package ro.evidentapfa.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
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

data class ContOblio(val email: String, val cheie: String, val firma: FirmaOblio)

/** Ține contul Oblio criptat cu o cheie din Android Keystore, care nu poate ieși din telefon. Nu intră în copii de siguranță. */
class Seif(c: Context) {
    private val fisier = AtomicFile(File(c.noBackupFilesDir, "oblio"))
    private fun cheie(): SecretKey {
        (KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey("oblio", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("oblio", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun salveaza(c: ContOblio) {
        val j = JSONObject().put("email", c.email).put("cheie", c.cheie).put("cif", c.firma.cif).put("firma", c.firma.company).toString()
        val a = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, cheie()) }
        fisier.writeBytes(a.iv + a.doFinal(j.encodeToByteArray()))
    }
    fun citeste(): ContOblio? {
        if (!fisier.baseFile.exists()) return null
        val b = fisier.readFully()
        val a = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, cheie(), GCMParameterSpec(128, b, 0, 12)) }
        val j = try { JSONObject(a.doFinal(b, 12, b.size - 12).decodeToString()) } catch (_: java.security.GeneralSecurityException) { throw EroareCuMesaj("Telefonul nu mai poate citi cheia Oblio salvată. Conectează din nou contul.") }
        return ContOblio(j.getString("email"), j.getString("cheie"), FirmaOblio(j.getString("cif"), j.getString("firma")))
    }
    fun sterge() { fisier.delete() }
}

class Raspuns(val cod: Int, val text: String)
object Retea {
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

/** Vorbește direct cu Oblio, fără alt server: autentificare, lista firmelor și lista facturilor. */
class ClientOblio(private val trimite: suspend (url: String, post: String?, autorizare: String?) -> Raspuns = { u, p, a -> Retea.cere(u, p, autorizare = a) }) {
    private suspend fun <T> cere(url: String, post: String? = null, token: String? = null, citeste: (String) -> T): T {
        val r = trimite("https://www.oblio.eu/api/$url", post, token?.let { "Bearer $it" })
        when {
            r.cod == 200 -> Unit
            r.cod in setOf(401, 403) || (r.cod == 400 && post != null) -> throw EroareCuMesaj("Oblio nu a acceptat emailul sau cheia. Cheia se schimbă când îți resetezi parola Oblio.")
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
}

/** Ia cursul de la BNR. Trimite doar anul, nimic despre factură. */
object ClientBNR {
    suspend fun curs(moneda: String, zi: Zi): CursBNR? {
        suspend fun ia(u: String) = try { Retea.cere(u, urmeaza = true).takeIf { it.cod == 200 }?.text } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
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
