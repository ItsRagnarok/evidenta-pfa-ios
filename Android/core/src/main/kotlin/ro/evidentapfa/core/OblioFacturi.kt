package ro.evidentapfa.core

import kotlinx.serialization.json.*

/** O factură din Oblio care nu e plătită toată. */
data class FacturaDeIncasat(
    val id: String, val serie: String, val numar: String, val client: String, val emisa: Zi?, val scadenta: Zi?, val total: Bani, val rest: Bani, val moneda: String,
    val inSPV: Boolean?, val link: String?,
    /** Plata trecută deja în registru, dar nemarcată în Oblio. */ val dinRegistru: Operatiune? = null,
) {
    val document get() = listOf(serie, numar).filter { it.isNotEmpty() }.joinToString(" ")
    val inLei get() = moneda in FacturaOblio.LEI
    /** Cât mai e de primit, fără ce a intrat deja în registru. */
    val deLuat get() = maxOf(Bani.zero, rest - (dinRegistru?.suma ?: Bani.zero))
    /** Zile trecute de la scadență; 0 dacă mai are timp sau nu are scadență. */
    fun intarziere(azi: Zi) = scadenta?.let { maxOf(0, azi.numar - it.numar) } ?: 0

    /** Mesaj politicos pentru clientul care nu a plătit încă. */
    fun mesaj(nume: String) = listOfNotNull(
        "Bună ziua,", "",
        "Vă reamintesc de factura $document" + (emisa?.let { " din ${it.text}" } ?: "") + ", cu ${if (rest == total) "suma" else "un rest"} de plată de ${rest.text} ${if (inLei) "lei" else moneda}" + (scadenta?.let { ", scadentă pe ${it.text}" } ?: "") + ".",
        link?.let { "O găsiți aici: $it" }, "",
        "Dacă ați plătit-o deja, vă rog să ignorați mesajul.", "", "Mulțumesc,", nume,
    ).joinToString("\n")

    companion object {
        fun gaseste(facturi: List<FacturaOblio>, registru: Registru): List<FacturaDeIncasat> {
            val active = facturi.filter { it.activa && it.total != null && it.incasari != null }.distinctBy { it.id }
            val neplatite = active.filter { it.rest!! > Bani.zero && it.total!! > Bani.zero }.sortedWith(compareBy({ it.emisa?.numar ?: 0 }, { it.id })).toMutableList()
            // O factură stornată total rămâne neîncasată în Oblio; storno-ul ei are aceeași sumă, cu minus.
            for (s in active.filter { it.total!! < Bani.zero }.sortedWith(compareBy({ it.emisa?.numar ?: 0 }, { it.id })))
                neplatite.indexOfLast { it.client == s.client && it.moneda == s.moneda && it.total == -s.total!! && (it.emisa?.numar ?: 0) <= (s.emisa?.numar ?: Int.MAX_VALUE) }.takeIf { it >= 0 }?.let { neplatite.removeAt(it) }
            val platite = registru.operatiuni.filter { it.fel.esteIncasare && it.storneaza == null && !registru.esteStornata(it.id) && it.sursa?.startsWith("oblio:") != true }
            return neplatite.map { f ->
                // Două rate egale în aceeași zi sunt două: cât factura are mai puține decât registrul, una e nemarcată.
                val o = platite.firstOrNull { it.document == f.document && it.suma <= f.rest!! && f.incasari.orEmpty().count { i -> i.data == it.data && i.valoare == it.suma } < registru.incasariLaFel(f.document, it.data, it.suma) }
                FacturaDeIncasat(f.id, f.serie, f.numar, f.client, f.emisa, f.scadenta, f.total!!, f.rest!!, f.moneda.ifEmpty { "RON" }, f.inSPV, f.link, o.takeIf { f.moneda in FacturaOblio.LEI })
            }.sortedWith(compareBy({ (it.scadenta ?: it.emisa)?.numar ?: 0 }, { it.id }))
        }
        /** Cât mai e de primit, în lei. Ce a intrat deja în registru nu se mai așteaptă. */
        fun totalLei(l: List<FacturaDeIncasat>) = l.filter { it.inLei }.totalDe { it.deLuat }
    }
}

/** O încasare de marcat în Oblio. */
data class IncasareOblio(val serie: String, val numar: String, val data: Zi, val suma: Bani, val mod: Mod, val document: String) {
    private val tip get() = if (mod == Mod.numerar) "Alta incasare numerar" else "Ordin de plata"
    fun campuri(cif: String) = listOf("cif" to cif, "seriesName" to serie, "number" to numar, "collect[type]" to tip, "collect[documentNumber]" to document.ifBlank { "Banca" }.take(30), "collect[value]" to zecimal(suma), "collect[issueDate]" to data.iso)
    fun json() = buildJsonObject { put("serie", serie); put("numar", numar); put("tip", tip); put("document", document.ifBlank { "Banca" }.take(30)); put("valoare", zecimal(suma)); put("data", data.iso) }.toString()

    enum class Verificare { sePoate, dejaMarcata, platita, lipsa }
    /** Se verifică în Oblio chiar înainte de marcare, ca o cerere repetată să nu încaseze de două ori. */
    fun verifica(facturi: List<FacturaOblio>): Verificare {
        val f = facturi.firstOrNull { it.serie == serie && it.numar == numar && it.activa } ?: return Verificare.lipsa
        return if (f.areIncasare(data, suma)) Verificare.dejaMarcata else if ((f.rest ?: return Verificare.lipsa) < suma) Verificare.platita else Verificare.sePoate
    }
    companion object {
        /** 1234.50: cu punct și fără mii, cum cere Oblio. */
        internal fun zecimal(b: Bani) = "${b.valoare / 100}.${(b.valoare % 100).toString().padStart(2, '0')}"
        /** Încasările din extras legate de facturi. */
        fun din(alese: List<PropunereExtras>) = alese.mapNotNull { p -> p.factura?.takeIf { p.seLeaga }?.let { IncasareOblio(it.serie, it.numar, p.linie.data, p.linie.suma, Mod.banca, p.linie.referinta) } }
    }
}

data class ClientFactura(
    val nume: String, val cif: String = "", val rc: String = "", val judet: String = "", val oras: String = "", val adresa: String = "", val tara: String = "", val email: String = "", val telefon: String = "",
    /** Scris acum de om, nu luat din Oblio. */ val nou: Boolean = false,
) {
    /** Firmă românească nouă: Oblio îi completează singur adresa după CUI. */
    private val dupaCUI get() = nou && cif.isNotBlank() && !esteCNP
    private val esteCNP get() = cif.trim().length == 13 && cif.trim().all { it in '0'..'9' }
    internal fun json() = buildJsonObject {
        for ((k, v) in listOf("cif" to cif, "name" to nume, "rc" to rc, "state" to judet, "city" to oras, "address" to adresa, "country" to tara, "email" to email, "phone" to telefon)) if (v.isNotBlank()) put(k, v.trim())
        if (dupaCUI) put("autocomplete", 1)
    }
    /** Ce mai lipsește ca factura să fie bună; null dacă e tot. */
    val lipsa: String? get() = when {
        nume.isBlank() -> "Scrie numele clientului."
        nou && cif.isNotBlank() && !esteCNP && !cifValid(cif) -> "CUI-ul nu este corect. Verifică cifrele."
        nou && !dupaCUI && (judet.isBlank() || oras.isBlank() || adresa.isBlank()) -> "Pentru o persoană fizică trebuie județul, localitatea și adresa."
        else -> null
    }
}

data class SerieOblio(val nume: String, val urmatorul: String, val implicita: Boolean)

/** O factură pregătită. Numărul îl pune Oblio la emitere. */
data class FacturaNoua(val client: ClientFactura, val descriere: String, val suma: Bani, val emisa: Zi, val scadenta: Zi, val serie: String, /** Oblio nu emite a doua oară aceeași cheie. */ val cheie: String) {
    val lipsa: String? get() = client.lipsa ?: when {
        descriere.isBlank() -> "Scrie pentru ce este factura."
        suma <= Bani.zero -> "Scrie suma."
        scadenta < emisa -> "Data plății nu poate fi înaintea facturii."
        serie.isBlank() -> "Adaugă întâi o serie de facturi în Oblio, la Setări."
        else -> null
    }
    fun json(cif: String) = buildJsonObject {
        put("cif", cif); put("client", client.json()); put("issueDate", emisa.iso); put("dueDate", scadenta.iso); put("seriesName", serie); put("language", "RO"); put("precision", 2); put("currency", "RON")
        putJsonArray("products") { addJsonObject { put("name", descriere.trim()); put("price", suma.valoare / 100.0); put("measuringUnit", "buc"); put("quantity", 1); put("vatIncluded", 1); put("productType", "Serviciu"); put("save", 0) } }
        put("idempotencyKey", cheie)
    }.toString()
    /** Factura asta, dacă apare între cele emise. Se caută după o cerere rămasă fără răspuns, ca să nu fie emisă de două ori. */
    fun regasita(facturi: List<FacturaOblio>, stiute: Set<String>) = facturi.firstOrNull { it.id !in stiute && it.activa && it.serie == serie && it.total == suma && it.emisa == emisa && ReguliExtras.cheieNume(it.client) == ReguliExtras.cheieNume(client.nume) }
}

data class FacturaEmisa(val serie: String, val numar: String, val link: String?) { val document get() = "$serie $numar".trim() }
/** Ce a răspuns Oblio la trimiterea în SPV. */
data class StareSPV(val trimisa: Boolean, val text: String)

object RaspunsuriOblio {
    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
    private fun radacina(json: String) = Json.parseToJsonElement(json).jsonObject
    fun serii(json: String) = radacina(json).getValue("data").jsonArray.map { it.jsonObject }.filter { it.text("type") == "Factura" && it.text("name").isNotEmpty() }
        .map { SerieOblio(it.text("name"), it.text("next"), it.text("default") in setOf("1", "true")) }.sortedByDescending { it.implicita }
    fun clienti(json: String) = radacina(json).getValue("data").jsonArray.map { it.jsonObject }.filter { it.text("name").isNotBlank() }
        .map { ClientFactura(it.text("name"), it.text("cif"), it.text("rc"), it.text("state"), it.text("city"), it.text("address"), it.text("country"), it.text("email"), it.text("phone")) }
    /** Serviciile au prețul pe ele, iar marfa îl are la fiecare gestiune. Prețul în altă monedă rămâne de completat. */
    fun produse(json: String) = radacina(json).getValue("data").jsonArray.map { it.jsonObject }.filter { it.text("name").isNotBlank() }.map { o ->
        val p = if (o.text("price").isNotEmpty()) o else o["stock"]?.let { it as? JsonArray }?.firstOrNull()?.let { it as? JsonObject } ?: o
        ProdusFacturare(nume = o.text("name"), um = o.text("measuringUnit").ifBlank { "buc" }, cod = o.text("code"), pret = if (p.text("currency") in FacturaOblio.LEI) p.text("price").toDoubleOrNull()?.takeIf { it > 0 && it < 1e9 }?.let { kotlin.math.round(it * 100).toLong() } ?: 0 else 0)
    }
    fun emisa(json: String) = radacina(json).getValue("data").jsonObject.let { FacturaEmisa(it.text("seriesName"), it.text("number").also { n -> require(n.isNotEmpty()) { "fără număr" } }, FacturaOblio.linkBun(it.text("link"))) }
    fun spv(json: String) = radacina(json).getValue("data").jsonObject.let { StareSPV(it.text("code") in setOf("0", "1"), it.text("text")) }
    /** Motivul scris de Oblio când refuză o cerere. */
    fun motiv(json: String): String? = try { radacina(json).text("statusMessage").replace(Regex("<[^>]*>"), " ").bucati { it.isWhitespace() }.joinToString(" ").take(300).ifEmpty { null } } catch (_: Exception) { null }
}

/** Caută factura plătită printr-o încasare din extras: aceeași sumă și numărul facturii sau numele clientului. */
internal object PotrivireFacturi {
    fun gaseste(l: LinieExtras, facturi: List<FacturaDeIncasat>, folosite: Set<String>): FacturaDeIncasat? {
        if (l.suma <= Bani.zero) return null
        val cuvinte = simplu(l.text).bucati { !it.isLetterOrDigit() }
        val platitor = ReguliExtras.cheieNume(l.partener).split(' ').filter { it.isNotEmpty() }.toSet()
        return facturi.filter { it.inLei && it.rest == l.suma && it.dinRegistru == null && it.id !in folosite && (it.emisa == null || it.emisa.numar - l.data.numar <= 5) }
            .map { it to (if (areNumar(cuvinte, it)) 2 else 0) + (if (acelasiNume(platitor, it.client)) 1 else 0) }.filter { it.second > 0 }
            .sortedWith(compareBy({ -it.second }, { it.first.emisa?.numar ?: 0 }, { it.first.id })).firstOrNull()?.first
    }
    private fun acelasiNume(a: Set<String>, client: String): Boolean {
        val b = ReguliExtras.cheieNume(client).split(' ').filter { it.isNotEmpty() }.toSet()
        val mic = if (a.size <= b.size) a else b
        return mic.sumOf { it.length } >= 4 && (if (a.size <= b.size) b else a).containsAll(mic)
    }
    private val inainte = setOf("FACTURA", "FACT", "FACTURII", "FF", "FC", "INVOICE", "NR", "NUMARUL")
    private fun areNumar(cuvinte: List<String>, f: FacturaDeIncasat): Boolean {
        val serie = simplu(f.serie).filter { it.isLetterOrDigit() }
        val n = f.numar.filter { it.isDigit() }.trimStart('0').ifEmpty { return false }
        return cuvinte.withIndex().any { (i, c) ->
            when {
                serie.isNotEmpty() && c.length > serie.length && c.startsWith(serie) && c.drop(serie.length).trimStart('0') == n -> true
                c.trimStart('0') != n -> false
                else -> n.length >= 4 || cuvinte.getOrNull(i - 1)?.let { it == serie || it in inainte } == true
            }
        }
    }
}
