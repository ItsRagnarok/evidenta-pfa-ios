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
    /** Ce lipsește din adresă ca factura să poată merge în e-Factura; null dacă e completă sau clientul e din afara țării. */
    val lipsaAdresei get() = when {
        tara != "RO" -> null
        adresa.isBlank() || oras.isBlank() || judet !in JUDETE -> "Scrie adresa clientului: strada, localitatea și județul. O cere e-Factura."
        judet == "B" && !areSector -> "Scrie sectorul clientului, la localitate. De exemplu: Sector 3."
        else -> null
    }
    /** O cifră de la 1 la 6, singură, la localitate, sau „sector N” în adresă. La fel citește și serverul. */
    private val areSector get() = oras.indices.any { oras[it] in '1'..'6' && oras.getOrNull(it - 1)?.isDigit() != true && oras.getOrNull(it + 1)?.isDigit() != true } || Regex("sector(ul)?\\s*[1-6](\\D|$)", RegexOption.IGNORE_CASE).containsMatchIn(adresa)
    /** Un județ pe care nu îl cunoaștem se alege din nou din listă. */
    fun cuJudetBun() = if (tara == "RO" && judet !in JUDETE) copy(judet = "") else this
    fun json() = Json.encodeToString(this)
    companion object {
        private val JUDETE = "AB AR AG BC BH BN BT BV BR B BZ CS CL CJ CT CV DB DJ GL GR GJ HR HD IL IS IF MM MH MS NT OT PH SM SJ SB SV TR TM TL VS VL VN".split(' ').toSet()
        fun dinJson(j: String) = citire.decodeFromString<ParteFactura>(j)
    }
}
@Serializable data class SerieFacturare(val serie: String, val tip: String, val urmator: Int, val cifre: Int, val implicita: Boolean = false, val inchisa: Boolean = false, val text: String = "")
@Serializable data class NumeCheie(val cheie: String, val nume: String)
/** Legătura cu e-Factura. disponibil: serverul o are pornită pentru contul acesta. */
@Serializable data class LegaturaAnaf(val disponibil: Boolean = false, /** Se poate trimite din browser, cu semnătura, fără legătură. */ val direct: Boolean = false, val legat: Boolean = false, val expirat: Boolean = false, val pana: Long? = null,
    /** CUI-ul pentru care s-a făcut legătura. */ val cui: String? = null)
@Serializable data class Facturare(
    val gata: Boolean = false, val emitent: ParteFactura = ParteFactura(), val model: String = "clasic", val culoare: String = "#2337e0", val mentiuni: String = "", val scadentaZile: Int = 10, val stoc: Boolean = false, val um: String = "buc",
    val sigla: String? = null, val serii: List<SerieFacturare> = emptyList(), val modele: List<NumeCheie> = emptyList(), val culori: List<String> = emptyList(), val judete: Map<String, String> = emptyMap(), val trimite: Boolean = false,
    val trimiteSPV: Boolean = true, val anaf: LegaturaAnaf = LegaturaAnaf(),
    /** Ziua din România, spusă de server: telefonul poate fi pe alt fus orar. */ val azi: String? = null,
    /** Clienții și produsele din Oblio au fost aduse o dată; de acum vin doar la cerere. */ val oblioAdus: Boolean = false,
) {
    fun ziua(telefon: Zi) = azi?.let(Zi::iso) ?: telefon
    fun seriiDe(tip: String) = serii.filter { it.tip == tip && !it.inchisa }
    fun json() = buildJsonObject { put("emitent", Json.encodeToJsonElement(ParteFactura.serializer(), emitent)); put("model", model); put("culoare", culoare); put("mentiuni", mentiuni); put("scadentaZile", scadentaZile); put("stoc", stoc); put("um", um); put("trimiteSPV", trimiteSPV) }.toString()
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
    val dinProforma: String? = null, val pesteStoc: Boolean = false, /** Serverul nu emite de două ori aceeași cheie. */ val cheie: String, /** Doar pentru factura asta; lipsă înseamnă cea din setări. */ val culoare: String? = null,
) {
    val lipsa: String? get() = when {
        client.nume.isBlank() -> "Scrie numele clientului."
        client.cui.isNotBlank() && client.tara == "RO" && !(client.cui.length == 13 && client.cui.all { it in '0'..'9' }) && !cifValid(client.cui) -> "CUI-ul clientului nu este corect. Verifică cifrele."
        tip == "factura" && client.lipsaAdresei != null -> client.lipsaAdresei
        linii.isEmpty() -> "Adaugă cel puțin un produs sau serviciu."
        linii.any { it.nume.isBlank() } -> "Scrie ce vinzi, pe fiecare rând."
        linii.totalFactura() <= Bani.zero -> "Scrie prețul."
        scadenta < emisa -> "Data plății nu poate fi înaintea facturii."
        else -> null
    }
    fun json(ciorna: Boolean = false) = buildJsonObject {
        put("tip", tip); put("client", Json.encodeToJsonElement(ParteFactura.serializer(), client)); put("emisa", emisa.iso); put("scadenta", scadenta.iso); serie?.let { put("serie", it) }; put("moneda", moneda)
        putJsonArray("linii") { for (l in linii) addJsonObject { put("nume", l.nume.trim()); put("um", l.um); put("cant", l.cant); put("pret", l.pret); l.produs?.let { put("produs", it) } } }
        curs.replace(',', '.').toDoubleOrNull()?.let { put("curs", it) }; put("mentiuni", mentiuni); model?.let { put("model", it) }; culoare?.let { put("culoare", it) }
        if (!ciorna) { dinProforma?.let { put("dinProforma", it) }; put("pesteStoc", pesteStoc); put("cheie", cheie) }
    }.toString()
}

@Serializable data class TrimisFactura(val la: Long, val catre: String)
/** Trimisă de om cu semnătura lui. index: numărul dat de ANAF; lipsește până e lipit răspunsul. stare: ok după validare. */
@Serializable data class TrimisaDirect(val la: Long, val index: String? = null, val stare: String? = null)
@Serializable data class DocumentFactura(
    val id: String, val tip: String, val serie: String, val numar: String, val document: String, val emisa: String, val scadenta: String? = null, val client: String, val total: Long, val moneda: String = "RON", val rest: Long = 0, val stare: String, val trimisa: TrimisFactura? = null,
    /** A ajuns la ANAF; null dacă documentul nu merge în e-Factura. */ val spv: Boolean? = null,
    /** Drumul prin aplicație: detrimis, trimite, prelucrare, nesigur, ok, nok. */ val anaf: String? = null, val anafEroare: String? = null,
    /** Nu mai avem de unde afla răspunsul: omul se uită în SPV și bifează singur. */ val anafManual: Boolean = false, val direct: TrimisaDirect? = null, /** CUI-ul clientului; gol la persoane și la un server mai vechi. */ val cui: String = "",
) {
    val numeTip get() = NUME[tip] ?: tip
    val suma get() = Bani(total).text + if (moneda == "RON") " lei" else " $moneda"
    fun eticheta(azi: Zi): String? = when (stare) {
        "platita" -> "Încasată"; "partial" -> "Încasată parțial"; "stornata" -> "Stornată"; "facturata" -> "Are factură"; "neplatita", "emisa" -> stareAnaf?.takeIf { anaf != "ok" } ?: if (spv == false) "De încărcat în SPV" else null; "intarziata" -> scadenta?.let(Zi::iso)?.let { val z = azi.numar - it.numar; "Întârzie " + if (z == 1) "o zi" else if (z % 100 in 1..19) "$z zile" else "$z de zile" } ?: "Întârziată"; else -> null
    }
    /** Unde e factura pe drumul spre ANAF, pe scurt; null dacă nu a plecat din aplicație. */
    val stareAnaf get() = when (anaf) { "ok" -> "Validată de ANAF"; "nok" -> "Respinsă de ANAF"; "detrimis" -> "Pleacă în SPV"; "trimite", "prelucrare", "nesigur" -> "În lucru la ANAF"; else -> null }
    /** Ce înseamnă starea de acum și ce are omul de făcut. */
    val explicatieAnaf get() = when (anaf) {
        "ok" -> "ANAF a validat factura și a pus sigiliul. Firmele o văd în SPV; unei persoane fizice trimite-i tu PDF-ul."
        "nok" -> "ANAF a respins-o, deci nu e în e-Factura. " + (anafEroare?.let { "$it " } ?: "") + if (tip == "storno") "Trimite-l din nou sau încarcă tu fișierul în SPV, apoi bifează." else "Dacă greșeala e în factură, storneaz-o și fă alta; altfel, trimite-o din nou."
        "detrimis" -> anafEroare ?: "Pleacă singură în câteva minute."
        "trimite", "prelucrare", "nesigur" -> if (anafManual) (anafEroare ?: "ANAF nu ne-a spus dacă a primit-o.") + " Caut-o în SPV: dacă nu e acolo, încarcă tu fișierul de mai jos, apoi bifează."
        else if (anaf == "nesigur") "ANAF nu a confirmat primirea. Verificăm singuri dacă a ajuns, ca să nu plece de două ori."
        else "ANAF a primit-o și o verifică. De obicei durează câteva minute."
        else -> anafEroare
    }
    /** Se poate bifa că factura e la ANAF. */
    val sePoateBifa get() = spv != null && (anaf in setOf(null, "nok", "detrimis") || anafManual)
    /** Se poate apăsa Trimite în SPV. */
    val sePoateTrimite get() = spv == false && anaf in setOf(null, "nok", "detrimis")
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
    /** Clienții și produsele din Oblio, pe bucăți. Ce există deja nu se rescrie. [odata]: aduse singure, deci nici ce a șters omul nu revine. */
    fun bucati(clienti: List<ClientFactura>, produse: List<ProdusFacturare>, odata: Boolean): List<String> {
        val c = clienti.chunked(500); val p = produse.chunked(500)
        return (0 until maxOf(1, c.size, p.size)).map { i -> buildJsonObject {
            put("noi", true); put("odata", odata)
            // Semnul se pune abia cu ultima bucată: dacă se rupe pe drum, se reia.
            put("oblio", i == maxOf(1, c.size, p.size) - 1)
            put("clienti", Json.parseToJsonElement(clienti(c.getOrElse(i) { emptyList() })).jsonObject.getValue("clienti"))
            putJsonArray("produse") { for (x in p.getOrElse(i) { emptyList() }) addJsonObject { put("nume", x.nume); put("um", x.um); put("pret", x.pret); put("cod", x.cod) } }
        }.toString() }
    }
    /** Câți clienți și câte produse au intrat acum. */
    fun aduse(j: String) = citire.parseToJsonElement(j).jsonObject.let { (it["clienti"]?.jsonPrimitive?.intOrNull ?: 0) to (it["produse"]?.jsonPrimitive?.intOrNull ?: 0) }
    fun spune(clienti: Int, produse: Int): String {
        fun n(k: Int, una: String, multe: String) = if (k == 1) una else if (k % 100 in 1..19) "$k $multe" else "$k de $multe"
        return listOfNotNull(if (clienti > 0) n(clienti, "un client", "clienți") else null, if (produse > 0) n(produse, "un produs", "produse") else null).joinToString(" și ").ifEmpty { return "Totul din Oblio era deja aici" }.let { "Din Oblio: $it" }
    }
}
