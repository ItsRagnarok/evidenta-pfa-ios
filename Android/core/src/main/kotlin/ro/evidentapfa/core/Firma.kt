package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Datele oficiale ale activității, luate de la ANAF după CUI. Apar pe registrele tipărite. */
@Serializable data class Firma(val cui: String, val denumire: String, val regCom: String = "", val adresa: String = "", val caen: String = "", val deLa: String = "")

/** Ce a găsit serverul după CUI. Nepotrivit înseamnă că aplicația nu e pentru forma aceea, iar mesajul spune de ce. */
@Serializable data class FirmaGasita(val cui: String, val denumire: String, val nume: String, val forma: Forma? = null, val regCom: String = "", val adresa: String = "", val caen: String = "", val deLa: String = "", val potrivit: Boolean, val mesaj: String? = null) {
    val firma get() = Firma(cui, denumire, regCom, adresa, caen, deLa)
    /** Rândurile de arătat omului, fără cele goale. */
    val randuri get() = listOf("Forma" to forma?.nume.orEmpty(), "CUI" to cui, "Registrul Comerțului" to regCom, "Cod CAEN" to caen, "Adresa" to adresa).filter { it.second.isNotEmpty() }
    companion object { private val format = Json { ignoreUnknownKeys = true }; fun dinJson(s: String) = format.decodeFromString<FirmaGasita>(s) }
}
