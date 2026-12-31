package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

private val citirePrimite = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/** O factură de la un furnizor, venită din e-Factura. Se vede 12 luni, până pe [pana]. */
@Serializable data class FacturaPrimita(
    val id: String, val tip: String = "factura", val numar: String, val emisa: String, val scadenta: String? = null, val moneda: String = "RON", val total: Long, val tva: Long = 0,
    /** Cât mai e de plătit acum, fără avansul achitat deja; lipsește la un server mai vechi. */ val dePlata: Long? = null, /** Se poate lua fișierul original? */ val original: Boolean = true,
    val furnizor: ParteFactura = ParteFactura(), val note: String = "", /** noua, folosita (omul a trecut-o la cheltuieli) sau ascunsa. */ val stare: String = "noua", val pana: String? = null, val linii: List<LinieFactura> = emptyList(),
) {
    /** Furnizorul dă bani înapoi sau anulează o factură. */
    val eStorno get() = tip == "credit"
    /** Doar o factură pe care o plătești devine cheltuială. */
    val seCheltuie get() = tip == "factura"
    val plata get() = Bani(dePlata ?: total)
    val lamurire get() = when (tip) {
        "credit" -> "Furnizorul a anulat o factură sau îți dă bani înapoi. Dacă factura ei e deja la cheltuieli, micșorează plata din Registru."
        "autofactura" -> "E emisă în numele tău, deci e un venit, nu o cheltuială. Trece încasarea în registru când primești banii."
        "necitita" -> "Fișierul are un format pe care aplicația nu îl citește. Descarcă originalul sau cere furnizorului un PDF, apoi trece plata din butonul Adaugă."
        else -> null
    }
    private fun cheie(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    /** Plata din registru făcută cu factura aceasta: același număr și aceeași sumă sau același furnizor. */
    fun inRegistru(r: Registru): Operatiune? = cheie(numar).takeIf { seCheltuie && it.isNotEmpty() }?.let { n -> r.operatiuni.lastOrNull { !it.fel.esteIncasare && it.storneaza == null && !r.esteStornata(it.id) && cheie(it.document) == n && (it.suma == plata || it.suma.valoare == total || cheie(it.explicatie) == cheie(nume)) } }
    val suma get() = Bani(total).text + if (moneda == "RON") " lei" else " $moneda"
    val nume get() = furnizor.nume.ifBlank { "Furnizor fără nume" }
    fun eticheta(azi: Zi, eInRegistru: Boolean = false): String = when {
        eStorno -> "Storno"; tip == "autofactura" -> "Emisă în numele tău"; tip == "necitita" -> "De citit"; stare == "folosita" || eInRegistru -> "La cheltuieli"; stare == "ascunsa" -> "Ascunsă"
        scadenta?.let(Zi::iso)?.let { it < azi } == true -> "Termen depășit"; else -> "Nouă"
    }
    /**
     * Plățile din registru care par să fie chiar plata acestei facturi: aceeași sumă în lei, fără document atașat,
     * de la o lună înainte de emitere (avans) la jumătate de an după. Cea mai apropiată ca zi e prima.
     */
    fun platiPotrivite(r: Registru, cuDocument: (Int) -> Boolean): List<Operatiune> {
        val z = Zi.iso(emisa) ?: return emptyList(); if (moneda != "RON" || !seCheltuie) return emptyList()
        return r.operatiuni.filter { !it.fel.esteIncasare && it.storneaza == null && !r.esteStornata(it.id) && it.suma == plata && it.data.numar - z.numar in -31..183 && !cuDocument(it.id) }
            .sortedWith(compareBy({ kotlin.math.abs(it.data.numar - z.numar) }, { it.id })).take(3)
    }
    class Lista(val facturi: List<FacturaPrimita>, val dupa: String?, val noi: Int)
    companion object {
        fun lista(j: String) = citirePrimite.parseToJsonElement(j).jsonObject.let { o -> Lista(o.getValue("primite").jsonArray.map { citirePrimite.decodeFromJsonElement(serializer(), it) }, (o["dupa"] as? JsonPrimitive)?.contentOrNull, (o["noi"] as? JsonPrimitive)?.intOrNull ?: 0) }
        fun dinJson(j: String) = citirePrimite.decodeFromString(serializer(), j)
    }
}
