package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class FirmaOblio(val cif: String, val company: String)

/** Răspunsurile Oblio folosite la import. API-ul amestecă numere și texte pentru aceleași câmpuri. */
class FacturaOblio private constructor(o: JsonObject) {
    class Incasare(o: JsonObject) { val data = Zi.iso(o.text("issueDate")); val tip = o.text("type"); val numar = o.text("number"); val valoare = o.bani("value") }
    val id = o.text("id").also { require(it.isNotEmpty()) { "factură fără id" } }
    val serie = o.text("seriesName")
    val numar = o.text("number")
    val moneda = o.text("currency").uppercase()
    val activa = o.text("canceled") !in da && o.text("draft") !in da
    val emisa = Zi.iso(o.text("issueDate"))
    val scadenta = Zi.iso(o.text("dueDate"))
    val total = o.bani("total")
    val link = linkBun(o.text("link"))
    /** Trimisă în SPV din Oblio; null dacă Oblio nu e legat la SPV, deci nu știm. */
    val inSPV: Boolean? = (o["einvoiceStatus"] as? JsonObject)?.let { s ->
        val nelegat = s.text("text").let { it.isEmpty() || "neconfigurat" in it.lowercase() }
        if (s.text("code").isEmpty() || (s.text("code") == "-1" && nelegat)) null else s.text("code") != "-1" && s.text("sent") in da
    }
    val client = (o["client"] as? JsonObject)?.text("name") ?: ""
    /** null când Oblio nu a trimis deloc lista de încasări. */
    val incasari: List<Incasare>? = when (val c = o["collects"]) {
        null, JsonNull -> null
        is JsonArray -> c.map { Incasare(it.jsonObject) }
        // PHP trimite o listă cu goluri ca obiect cu chei numerice.
        is JsonObject -> c.entries.sortedBy { it.key.toIntOrNull() ?: 0 }.map { Incasare(it.value.jsonObject) }
        else -> error("încasări necitibile")
    }
    /** Cât a rămas de plată; null dacă Oblio nu a trimis suma sau încasările. */
    val rest: Bani? get() = total?.let { t -> incasari?.let { l -> t - l.mapNotNull { it.valoare }.total() } }
    fun areIncasare(data: Zi, suma: Bani) = incasari.orEmpty().any { it.data == data && it.valoare == suma }
    val document get() = listOf(serie, numar).filter { it.isNotEmpty() }.joinToString(" ")

    companion object {
        private val da = setOf("1", "true")
        internal val LEI = setOf("RON", "LEI", "")
        /** Deschidem doar adrese de la Oblio. */
        internal fun linkBun(s: String) = s.takeIf { it.startsWith("https://www.oblio.eu/") && it.none { c -> c.isWhitespace() || c == '"' || c == '<' } }
        private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
        private fun JsonObject.bani(k: String): Bani? = text(k).toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) < 1e12 }?.let { Bani(Math.round(kotlin.math.abs(it) * 100) * (if (it < 0) -1 else 1)) }
        private fun date(json: String) = Json.parseToJsonElement(json).jsonObject.getValue("data").jsonArray
        fun lista(json: String) = date(json).map { FacturaOblio(it.jsonObject) }
        /** Facturile făcute în ȚinCont care nu sunt încă la ANAF. */
        fun netrimise(json: String) = (Json.parseToJsonElement(json).jsonObject["netrimise"] as? JsonArray).orEmpty().map { FacturaOblio(it.jsonObject) }
        fun firme(json: String) = date(json).map { FirmaOblio(it.jsonObject.text("cif"), it.jsonObject.text("company")) }
        fun token(json: String) = Json.parseToJsonElement(json).jsonObject.getValue("access_token").jsonPrimitive.content
    }
}

/** O factură emisă care nu a ajuns încă în RO e-Factura. */
data class FacturaNetrimisa(val id: String, val document: String, val client: String, val emisa: Zi, val termen: Zi) {
    companion object {
        /** Facturile din ultimele 60 de zile; cele mai vechi au altă problemă decât termenul. */
        fun gaseste(facturi: List<FacturaOblio>, azi: Zi) = facturi.mapNotNull { f ->
            f.emisa?.takeIf { f.activa && f.inSPV == false && it <= azi && azi.numar - it.numar <= 60 }?.let { FacturaNetrimisa(f.id, f.document, f.client, it, Termene.eFactura(it)) }
        }.sortedWith(compareBy({ it.termen }, { it.id }))
    }
}

/** O încasare din Oblio, pregătită pentru registru. Utilizatorul alege ce se importă. */
data class PropunereImport(
    /** Cheia salvată în registru, ca să nu importăm de două ori. */ val id: String,
    val data: Zi, val document: String, val client: String, val suma: Bani, val mod: Mod, val tip: String, val stare: Stare, val moneda: String,
) {
    enum class Stare { noua, posibilDublu, stornata, importata, lunaInchisa, valuta, negativa }
    val sePoateAlege get() = stare in setOf(Stare.noua, Stare.posibilDublu, Stare.stornata)
}

data class ImportOblio(
    val propuneri: List<PropunereImport>,
    /** Facturi fără nicio încasare: nu intră la venit până nu sunt plătite. */ val neincasate: Int,
    /** Încasări fără dată sau sumă corectă. */ val necitite: Int,
    /** Oblio nu a trimis lista de încasări pentru nicio factură. */ val faraDetalii: Boolean,
) {
    val noi get() = propuneri.filter { it.stare == PropunereImport.Stare.noua }

    companion object {
        fun din(facturi: List<FacturaOblio>, registru: Registru, an: Int, azi: Zi) = din(facturi, registru, an..an, azi)
        /** Anii pe care îi poate alege omul la import: cel de acum și doi înapoi. */
        fun ani(azi: Zi) = azi.an - 2..azi.an
        /** Ce se anunță singur pe Acasă. Până la termenul Declarației unice, anul dinainte e încă în lucru. */
        fun aniDeAnuntat(azi: Zi) = (if (azi <= Zi(azi.an, 5, 25)) azi.an - 1 else azi.an)..azi.an
        fun din(facturi: List<FacturaOblio>, registru: Registru, ani: IntRange, azi: Zi): ImportOblio {
            val active = facturi.filter { it.activa }
            val p = mutableListOf<PropunereImport>()
            var neincasate = 0
            var necitite = 0
            val potrivite = mutableMapOf<List<Any>, Int>()
            for (f in active.distinctBy { it.id }) {
                val incasari = f.incasari.orEmpty()
                if (incasari.isEmpty()) { neincasate++; continue }
                val aparitii = mutableMapOf<String, Int>()
                val chei = incasari.map { i ->
                    val baza = "oblio:${f.id}:${i.data?.iso ?: ""}:${i.tip}:${i.numar}:${i.valoare?.valoare ?: 0}"
                    val n = aparitii.merge(baza, 1, Int::plus)!!
                    if (n == 1) baza else "$baza#$n"
                }
                for ((i, cheie) in incasari.zip(chei)) {
                    if (i.data == null || i.valoare == null || i.valoare == Bani.zero) { necitite++; continue }
                    if (i.data.an !in ani || i.data > azi) continue
                    // Două rate egale în aceeași zi cer două încasări în registru, nu una.
                    val la = listOf<Any>(f.document, i.data, i.valoare); val stare = stare(cheie, chei, f, i.data, i.valoare, registru, potrivite[la] ?: 0)
                    if (stare == PropunereImport.Stare.importata && registru.operatiuni.none { it.sursa == cheie }) potrivite[la] = (potrivite[la] ?: 0) + 1
                    p += PropunereImport(cheie, i.data, f.document.ifEmpty { "Oblio ${f.id}" }, f.client.ifEmpty { "Client" }, i.valoare, mod(i.tip), i.tip, stare, f.moneda)
                }
            }
            return ImportOblio(p.sortedWith(compareBy({ it.data }, { it.id })), neincasate, necitite, active.isNotEmpty() && active.all { it.incasari == null })
        }

        internal fun mod(tip: String) = if (tip.lowercase() in setOf("chitanta", "chitanță", "bon fiscal", "alta incasare numerar")) Mod.numerar else Mod.banca

        private fun stare(cheie: String, chei: List<String>, f: FacturaOblio, data: Zi, suma: Bani, r: Registru, potrivite: Int): PropunereImport.Stare {
            val aceeasi = r.operatiuni.filter { it.sursa == cheie && it.storneaza == null }
            return when {
                aceeasi.any { !r.esteStornata(it.id) } -> PropunereImport.Stare.importata
                // Trecută din extras sau de mână cu numărul facturii, apoi marcată în Oblio: e aceeași încasare.
                r.operatiuni.count { o -> o.fel.esteIncasare && o.storneaza == null && !r.esteStornata(o.id) && o.sursa?.startsWith("oblio:") != true && o.suma == suma && o.data == data && o.document == f.document && f.document.isNotEmpty() } > potrivite -> PropunereImport.Stare.importata
                f.moneda !in FacturaOblio.LEI -> PropunereImport.Stare.valuta
                suma < Bani.zero -> PropunereImport.Stare.negativa
                r.esteInchisa(data.an, data.luna) -> PropunereImport.Stare.lunaInchisa
                aceeasi.isNotEmpty() -> PropunereImport.Stare.stornata
                r.operatiuni.any { o ->
                    o.fel.esteIncasare && o.storneaza == null && o.suma == suma && !r.esteStornata(o.id) &&
                        // Scrisă de mână sau luată din extras: același document sau o dată apropiată. Importată și modificată apoi în Oblio: cheia veche nu mai există.
                        (if (o.sursa?.startsWith("oblio:") == true) o.sursa.startsWith("oblio:${f.id}:") && o.sursa !in chei else o.document == f.document || kotlin.math.abs(o.data.numar - data.numar) <= if (o.sursa == null) 3 else 5)
                } -> PropunereImport.Stare.posibilDublu
                else -> PropunereImport.Stare.noua
            }
        }
    }
}
