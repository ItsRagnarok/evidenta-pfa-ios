package ro.evidentapfa.app

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID

/** O licență semnată de serverul nostru după ce Stripe confirmă abonamentul. Se verifică pe telefon, și fără internet. */
data class DateLicenta(val telefon: String, val pana: Long, val cod: String, val seOpreste: Boolean) {
    companion object {
        /** null dacă semnătura nu e a serverului sau licența e pentru alt telefon. Formatul: date.semnătură, în base64url. */
        fun verifica(licenta: String, cheie: String, telefon: String): DateLicenta? = try {
            val (d, s) = licenta.split('.').also { require(it.size == 2) }
            val k = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(cheie, Base64.DEFAULT)))
            val bun = Signature.getInstance("SHA256withECDSA").run { initVerify(k); update(d.encodeToByteArray()); verify(der(Base64.decode(s, Base64.URL_SAFE))) }
            val j = JSONObject(Base64.decode(d, Base64.URL_SAFE).decodeToString())
            DateLicenta(j.getString("telefon"), j.getLong("pana"), j.getString("cod"), j.optBoolean("seOpreste")).takeIf { bun && it.telefon == telefon }
        } catch (_: Exception) { null }

        /** Serverul semnează în formatul web, r||s; Java cere DER. */
        private fun der(b: ByteArray): ByteArray {
            require(b.size == 64)
            fun intreg(x: ByteArray) = BigInteger(1, x).toByteArray().let { byteArrayOf(2, it.size.toByte()) + it }
            val c = intreg(b.copyOfRange(0, 32)) + intreg(b.copyOfRange(32, 64))
            return byteArrayOf(0x30, c.size.toByte()) + c
        }
    }
}

/** Abonamentul plătit prin Stripe. Fără server configurat la compilare, aplicația are totul deschis. */
class Licenta(context: Context?, private val server: String = BuildConfig.SERVER_LICENTE, private val cheie: String = BuildConfig.CHEIE_LICENTE,
              private val trimite: suspend (url: String, json: String) -> Raspuns = { u, j -> Retea.cere(u, j, "application/json") }) {
    private val dosar = context?.noBackupFilesDir
    val telefon: String = dosar?.let { d -> File(d, "telefon").run { if (!exists()) writeText(UUID.randomUUID().toString()); readText() } } ?: "test"
    private var text: String? = dosar?.let { File(it, "licenta") }?.takeIf { it.exists() }?.readText()
    var date by mutableStateOf(text?.let { DateLicenta.verifica(it, cheie, telefon) }); private set
    val seVinde = server.isNotEmpty()
    val activ get() = date?.let { it.pana > System.currentTimeMillis() / 1000 } == true
    val acces get() = !seVinde || activ
    private var ultima = 0L

    fun adresaPlata(anual: Boolean) = "$server/plata?plan=${if (anual) "anual" else "lunar"}&telefon=$telefon"

    /** Codul de pe pagina de după plată, din portalul Stripe sau din Setările altui telefon. */
    suspend fun activeaza(cod: String) = pune(cere("activare", JSONObject().put("cod", cod.trim()).put("telefon", telefon)))

    /** Ia o licență nouă înainte să expire cea veche. Fără internet, cea veche rămâne bună până la data ei. */
    suspend fun reimprospateaza() {
        val t = text ?: return
        if (!seVinde || System.currentTimeMillis() - ultima < 12 * 3_600_000) return
        ultima = System.currentTimeMillis()
        try { pune(cere("licenta", JSONObject().put("licenta", t))) } catch (e: Refuzata) { pune(null) } catch (e: java.io.IOException) { ultima = 0 }
    }
    /** Pagina Stripe unde schimbi cardul, vezi facturile sau oprești abonamentul. */
    suspend fun adresaPortal(): String = JSONObject(cere("portal", JSONObject().put("licenta", checkNotNull(text)), "adresa")).getString("adresa")
    /** Retragerea din contract în primele 14 zile: abonamentul se oprește și banii se întorc. */
    suspend fun retrage() { cere("retragere", JSONObject().put("licenta", checkNotNull(text)), "retras"); pune(null) }

    private fun pune(t: String?) {
        val d = t?.let { DateLicenta.verifica(it, cheie, telefon) ?: throw EroareCuMesaj("Răspunsul serverului nu a putut fi verificat.") }
        dosar?.let { File(it, "licenta") }?.let { if (t == null) it.delete() else it.writeText(t) }
        text = t; date = d
    }
    private class Refuzata(m: String) : EroareCuMesaj(m)
    private suspend fun cere(cale: String, j: JSONObject, camp: String = "licenta"): String {
        val r = trimite("$server/$cale", j.toString())
        val x = try { JSONObject(r.text) } catch (_: Exception) { throw EroareCuMesaj("Serverul de abonamente nu răspunde acum. Încearcă mai târziu.") }
        val mesaj = x.optString("eroare").ifEmpty { "Serverul de abonamente nu răspunde acum. Încearcă mai târziu." }
        if (r.cod in setOf(402, 404, 410)) throw Refuzata(mesaj)
        if (r.cod != 200) throw EroareCuMesaj(mesaj)
        return if (camp == "licenta") x.getString("licenta") else r.text
    }
}

/** Fără magazin, nimeni nu actualizează aplicația singur: o dată pe zi ne uităm dacă există o versiune mai nouă. */
object Actualizare {
    var pagina by mutableStateOf<String?>(null); private set
    private var ultima = 0L
    fun maiNoua(json: String, versiune: Int): String? {
        val j = JSONObject(json)
        val n = Regex("android-(\\d+)").matchEntire(j.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return j.optString("html_url").takeIf { n > versiune && it.startsWith("https://github.com/ItsRagnarok/evidenta-pfa-ios/") }
    }
    suspend fun verifica() {
        if (System.currentTimeMillis() - ultima < 24 * 3_600_000) return
        ultima = System.currentTimeMillis()
        try { Retea.cere("https://api.github.com/repos/ItsRagnarok/evidenta-pfa-ios/releases/latest").takeIf { it.cod == 200 }?.let { pagina = maiNoua(it.text, BuildConfig.VERSION_CODE) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { ultima = 0 }
    }
}
