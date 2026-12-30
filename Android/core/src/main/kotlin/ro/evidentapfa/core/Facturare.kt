package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

// Facturarea din ȚinCont: ce trimite și ce primește serverul. Aceleași nume și aceleași reguli ca în Facturare.swift.
// Sumele sunt în bani, cantitățile în miimi. Numerele, PDF-ul și fișierul e-Factura le face serverul.

private val citire = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/** Furnizorul (denumire) sau clientul (nume) de pe factură. */
@Serializable data class ParteFactura(
    val denumire: String = "", val nume: String = "", val cui: String = "", val regCom: String = "", val adresa: String = "", val oras: String = "", val judet: String = "", val tara: String = "RO",
    val email: String = "", val telefon: String = "", val iban: String = "", val banca: String = "", val id: String? = null, val atentie: String? = null,
) {
    val detaliu get() = listOf(cui.takeIf { it.isNotEmpty() }?.let { "CUI $it" }.orEmpty(), oras).filter { it.isNotEmpty() }.joinToString(", ")
    fun json() = Json.encodeToString(this)
    companion object { fun dinJson(j: String) = citire.decodeFromString<ParteFactura>(j) }
}
@Serializable data class SerieFacturare(val serie: String, val tip: String, val urmator: Int, val cifre: Int, val implicita: Boolean = false, val inchisa: Boolean = false, val text: String = "")
@Serializable data class NumeCheie(val cheie: String, val nume: String)
@Serializable data class Facturare(
    val gata: Boolean = false, val emitent: ParteFactura = ParteFactura(), val model: String = "clasic", val culoare: String = "#2337e0", val mentiuni: String = "", val scadentaZile: Int = 10, val stoc: Boolean = false, val um: String = "buc",
    val sigla: String? = null, val serii: List<SerieFacturare> = emptyList(), val modele: List<NumeCheie> = emptyList(), val culori: List<String> = emptyList(), val judete: Map<String, String> = emptyMap(), val trimite: Boolean = false,
    /** Ziua din România, spusă de server: telefonul poate fi pe alt fus orar. */ val azi: String? = null,
) {
    fun ziua(telefon: Zi) = azi?.let(Zi::iso) ?: telefon
    fun seriiDe(tip: String) = serii.filter { it.tip == tip && !it.inchisa }
    fun json() = buildJsonObject { put("emitent", Json.encodeToJsonElement(ParteFactura.serializer(), emitent)); put("model", model); put("culoare", culoare); put("mentiuni", mentiuni); put("scadentaZile", scadentaZile); put("stoc", stoc); put("um", um) }.toString()
    /** Ce lipsește ca să se poată emite; null dacă e tot. */
    val lipsa: String? get() = when {
        emitent.denumire.isBlank() -> "Scrie numele tău de pe factură."
        !cifValid(emitent.cui) -> "CUI-ul tău nu este corect. Verifică cifrele."
        emitent.adresa.isBlank() || emitent.oras.isBlank() || emitent.judet.isBlank() -> "Scrie adresa ta: strada, localitatea și județul."
        else -> null
    }
    companion object {
        fun dinJson(j: String) = citire.decodeFromString<Facturare>(j)
        val TARI = listOf("RO" to "România", "AT" to "Austria", "BE" to "Belgia", "BG" to "Bulgaria", "CH" to "Elveția", "CY" to "Cipru", "CZ" to "Cehia", "DE" to "Germania", "DK" to "Danemarca", "ES" to "Spania", "FR" to "Franța", "GB" to "Marea Britanie", "GR" to "Grecia", "HU" to "Ungaria", "IE" to "Irlanda", "IT" to "Italia", "LU" to "Luxemburg", "MD" to "Moldova", "NL" to "Olanda", "PL" to "Polonia", "PT" to "Portugalia", "SE" to "Suedia", "US" to "Statele Unite")
    }
}
@Serializable data class ProdusFacturare(val id: String? = null, val nume: String = "", val um: String = "buc", val pret: Long = 0, val cod: String = "", val stoc: Boolean = false, val cantitate: Long = 0) {
    fun json() = Json.encodeToString(this)
    companion object { fun lista(j: String) = citire.parseToJsonElement(j).jsonObject.getValue("produse").jsonArray.map { citire.decodeFromJsonElement(serializer(), it) } }
}
@Serializable data class MiscareStoc(val id: String, val zi: String, val cant: Long, val pret: Long? = null, val nota: String = "", val document: String? = null) {
    companion object { fun lista(j: String) = citire.parseToJsonElement(j).jsonObject.getValue("miscari").jsonArray.map { citire.decodeFromJsonElement(serializer(), it) } }
}

/** Cantități în miimi: 1,5 = 1500. */
object Cantitate {
    fun text(m: Long): String {
        val a = kotlin.math.abs(m); val z = (a % 1000).toString().padStart(3, '0').trimEnd('0')
        return (if (m < 0) "-" else "") + (a / 1000).toString().reversed().chunked(3).joinToString(".").reversed() + if (z.isEmpty()) "" else ",$z"
    }
    fun citeste(t: String): Long? {
        val x = t.filterNot { it.isWhitespace() }.replace('.', ','); val p = x.split(',')
        if (p.size > 2 || p[0].isEmpty() || p[0].length > 7 || !x.all { it in '0'..'9' || it == ',' }) return null
        val z = p.getOrElse(1) { "" }; if (z.length > 3) return null
        return (p[0].toLong() * 1000 + z.padEnd(3, '0').toLong()).takeIf { it > 0 }
    }
}
@Serializable data class LinieFactura(val nume: String, val um: String = "buc", val cant: Long, val pret: Long, val produs: String? = null, /** Pusă de server pe documentele emise. */ val valoare: Long? = null) {
    val suma get() = valoare?.let(::Bani) ?: Bani(pret).ori(cant, 1000)
}
fun List<LinieFactura>.totalFactura() = totalDe { it.suma }

/** Un document înainte de emitere. */
data class DocumentNou(
    val tip: String, val client: ParteFactura, val linii: List<LinieFactura>, val emisa: Zi, val scadenta: Zi, val serie: String?, val moneda: String = "RON", val curs: String = "", val mentiuni: String = "", val model: String? = null,
    val dinProforma: String? = null, val pesteStoc: Boolean = false, /** Serverul nu emite de două ori aceeași cheie. */ val cheie: String,
) {
    val lipsa: String? get() = when {
        client.nume.isBlank() -> "Scrie numele clientului."
        client.cui.isNotBlank() && client.tara == "RO" && !(client.cui.length == 13 && client.cui.all { it in '0'..'9' }) && !cifValid(client.cui) -> "CUI-ul clientului nu este corect. Verifică cifrele."
        linii.isEmpty() -> "Adaugă cel puțin un produs sau serviciu."
        linii.any { it.nume.isBlank() } -> "Scrie ce vinzi, pe fiecare rând."
        linii.totalFactura() <= Bani.zero -> "Scrie prețul."
        scadenta < emisa -> "Data plății nu poate fi înaintea facturii."
        else -> null
    }
    fun json(ciorna: Boolean = false) = buildJsonObject {
        put("tip", tip); put("client", Json.encodeToJsonElement(ParteFactura.serializer(), client)); put("emisa", emisa.iso); put("scadenta", scadenta.iso); serie?.let { put("serie", it) }; put("moneda", moneda)
        putJsonArray("linii") { for (l in linii) addJsonObject { put("nume", l.nume.trim()); put("um", l.um); put("cant", l.cant); put("pret", l.pret); l.produs?.let { put("produs", it) } } }
        curs.replace(',', '.').toDoubleOrNull()?.let { put("curs", it) }; put("mentiuni", mentiuni); model?.let { put("model", it) }
        if (!ciorna) { dinProforma?.let { put("dinProforma", it) }; put("pesteStoc", pesteStoc); put("cheie", cheie) }
    }.toString()
}

@Serializable data class TrimisFactura(val la: Long, val catre: String)
@Serializable data class DocumentFactura(
    val id: String, val tip: String, val serie: String, val numar: String, val document: String, val emisa: String, val scadenta: String? = null, val client: String, val total: Long, val moneda: String = "RON", val rest: Long = 0, val stare: String, val trimisa: TrimisFactura? = null,
    /** A ajuns la ANAF; null dacă documentul nu merge în e-Factura. */ val spv: Boolean? = null,
) {
    val numeTip get() = NUME[tip] ?: tip
    val suma get() = Bani(total).text + if (moneda == "RON") " lei" else " $moneda"
    fun eticheta(azi: Zi): String? = when (stare) {
        "platita" -> "Încasată"; "partial" -> "Încasată parțial"; "stornata" -> "Stornată"; "facturata" -> "Are factură"; "intarziata" -> scadenta?.let(Zi::iso)?.let { val z = azi.numar - it.numar; if (z == 1) "Întârzie o zi" else "Întârzie $z zile" } ?: "Întârziată"; else -> if (spv == false) "De încărcat la ANAF" else null
    }
    companion object {
        val NUME = mapOf("factura" to "Factură", "proforma" to "Proformă", "storno" to "Storno", "chitanta" to "Chitanță")
        /** Documentele și de unde continuă lista; null la capăt. */
        fun lista(j: String): Pair<List<DocumentFactura>, String?> = citire.parseToJsonElement(j).jsonObject.let { o -> o.getValue("facturi").jsonArray.map { citire.decodeFromJsonElement(serializer(), it) } to (o["dupa"] as? JsonPrimitive)?.contentOrNull }
    }
}
@Serializable data class PlataFactura(val data: String, val suma: Long, val tip: String, val document: String, val chitanta: String? = null)
@Serializable data class ContinutFactura(val furnizor: ParteFactura, val client: ParteFactura, val linii: List<LinieFactura> = emptyList(), val mentiuni: String = "", val pentru: String? = null, val referinta: String? = null, val curs: String? = null, val totalLei: Long? = null)
@Serializable data class DetaliiFactura(val continut: ContinutFactura, val incasari: List<PlataFactura> = emptyList(), val stornata: String? = null, val facturata: String? = null, val lipsaXml: String? = null) {
    companion object { fun dinJson(j: String) = citire.decodeFromString<DocumentFactura>(j) to citire.decodeFromString<DetaliiFactura>(j) }
}

/** Mutarea din Oblio: clienții de acolo, gata de trimis la server. */
object MutareOblio {
    fun clienti(l: List<ClientFactura>) = buildJsonObject { putJsonArray("clienti") { for (c in l) addJsonObject { put("nume", c.nume); put("cui", c.cif); put("regCom", c.rc); put("judet", c.judet); put("oras", c.oras); put("adresa", c.adresa); put("email", c.email); put("telefon", c.telefon) } } }.toString()
}
