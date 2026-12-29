package ro.evidentapfa.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** Fără magazin, nimeni nu actualizează aplicația singur: o dată pe zi ne uităm dacă există o versiune mai nouă. */
object Actualizare {
    var pagina by mutableStateOf<String?>(null); private set
    private var ultima = 0L
    fun maiNoua(json: String, versiune: Int): String? {
        val j = JSONObject(json)
        return j.optString("pagina").takeIf { j.optInt("versiune") > versiune && it.startsWith("https://tincont.electrofield.ro/") }
    }
    suspend fun verifica() {
        if (System.currentTimeMillis() - ultima < 24 * 3_600_000) return
        ultima = System.currentTimeMillis()
        try { Retea.cere("https://tincont.electrofield.ro/versiune.json").takeIf { it.cod == 200 }?.let { pagina = maiNoua(it.text, BuildConfig.VERSION_CODE) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { ultima = 0 }
    }
}
