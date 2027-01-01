package ro.evidentapfa.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

@Serializable enum class Mod { numerar, banca }
@Serializable enum class Origine { romania, ue, afaraUE }

/** Regula de deducere, CF art. 68. */
sealed interface Deducere {
    data object Integral : Deducere
    data class ParteActivitate(val procent: Int) : Deducere
    data object AutoMixt : Deducere          // 50%
    data object ProtocolLimitat : Deducere   // în limita a 2%, calculată anual
}

@Serializable(with = FelSerializer::class)
sealed interface FelOperatiune {
    data object Venit : FelOperatiune
    /** Aport propriu, împrumut primit: intră în registru, dar nu e venit. */
    data object IncasareNeimpozabila : FelOperatiune
    data class Cheltuiala(val deducere: Deducere) : FelOperatiune
    /** Retragere personală, rată de credit, achiziție de mijloc fix: plată fără deducere directă. */
    data object PlataNedeductibila : FelOperatiune
    val esteIncasare get() = this == Venit || this == IncasareNeimpozabila
}

/** Același format ca aplicația de iPhone, ca o copie să se poată muta între telefoane. */
object FelSerializer : KSerializer<FelOperatiune> {
    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor
    private val gol = JsonObject(emptyMap())
    private fun caz(nume: String, corp: JsonObject = gol) = JsonObject(mapOf(nume to corp))
    override fun serialize(encoder: Encoder, value: FelOperatiune) = (encoder as JsonEncoder).encodeJsonElement(when (value) {
        FelOperatiune.Venit -> caz("venit")
        FelOperatiune.IncasareNeimpozabila -> caz("incasareNeimpozabila")
        FelOperatiune.PlataNedeductibila -> caz("plataNedeductibila")
        is FelOperatiune.Cheltuiala -> caz("cheltuiala", JsonObject(mapOf("_0" to when (val d = value.deducere) {
            Deducere.Integral -> caz("integral")
            Deducere.AutoMixt -> caz("autoMixt")
            Deducere.ProtocolLimitat -> caz("protocolLimitat")
            is Deducere.ParteActivitate -> caz("parteActivitate", buildJsonObject { put("procent", d.procent) })
        })))
    })
    override fun deserialize(decoder: Decoder): FelOperatiune {
        val (nume, corp) = (decoder as JsonDecoder).decodeJsonElement().jsonObject.entries.single()
        return when (nume) {
            "venit" -> FelOperatiune.Venit
            "incasareNeimpozabila" -> FelOperatiune.IncasareNeimpozabila
            "plataNedeductibila" -> FelOperatiune.PlataNedeductibila
            "cheltuiala" -> {
                val (d, c) = corp.jsonObject.getValue("_0").jsonObject.entries.single()
                FelOperatiune.Cheltuiala(when (d) {
                    "integral" -> Deducere.Integral
                    "autoMixt" -> Deducere.AutoMixt
                    "protocolLimitat" -> Deducere.ProtocolLimitat
                    "parteActivitate" -> Deducere.ParteActivitate(c.jsonObject.getValue("procent").jsonPrimitive.int)
                    else -> error("deducere necunoscută: $d")
                })
            }
            else -> error("operațiune necunoscută: $nume")
        }
    }
}

@Serializable
data class Operatiune(
    val id: Int, val data: Zi, val document: String, val explicatie: String,
    val suma: Bani,          // negativă doar la stornare
    val mod: Mod, val fel: FelOperatiune, val categorie: Categorie? = null,
    /** Serviciu cumpărat din străinătate (intră în D301 și, dacă e din UE, în D390). */
    val origine: Origine = Origine.romania,
    val storneaza: Int? = null,
    /** Cheia din aplicația de unde a fost importată. */
    val sursa: String? = null,
    /** Suma de pe factura din străinătate, în moneda ei, cu cursul. Lipsește la plățile vechi și la cele în lei. */
    val valuta: Valuta? = null,
    /** Cât din sumă, în lei, e TVA pus de furnizorul din străinătate. */
    val tvaFactura: Bani? = null,
    /** Data de pe factura din străinătate. Lipsește când e chiar ziua plății. */
    val dataFactura: Zi? = null,
    /** Ce treci în D301 când factura are deja TVA: true toată factura, false fără TVA-ul ei. Lipsește până alege omul. */
    val tvaInBaza: Boolean? = null,
) {
    val ziuaFacturii get() = dataFactura ?: data
    /** Ziua după care se iau luna și cursul din D301: factura sau plata, care a fost prima (Codul fiscal, art. 282). */
    val ziuaTVA get() = minOf(ziuaFacturii, data)
    /** Serviciu plătit unui furnizor din străinătate. Stornarea ei se vede din registru, nu de aici. */
    val intraInD301 get() = origine != Origine.romania && !fel.esteIncasare && storneaza == null && categorie?.eProdus != true
    /** Până când se depune D301 pentru ea; null dacă nu intră. */
    val termenD301 get() = if (intraInD301) Termene.tva(ziuaTVA) else null
    /** TVA-ul furnizorului în moneda facturii; null dacă nu știm moneda sau factura nu are TVA. */
    val tvaInValuta: Bani? get() {
        val v = valuta?.takeIf { it.eBuna } ?: return null; val t = tvaFactura?.takeIf { it > Bani.zero && it < suma } ?: return null
        // La monedele mici, un ban înseamnă mai mulți bani de-ai lor. Dacă o cotă întreagă dă exact TVA-ul în lei, suma ei e cea de pe factură.
        val x = v.suma.ori(t.valoare, suma.valoare)
        return (1..27).map { v.suma.ori(it.toLong(), 100L + it) }.filter { suma.ori(it.valoare, v.suma.valoare) == t }.minByOrNull { (it - x).abs } ?: x
    }
}

/** O sumă în altă monedă, doar cu întregi: suma în sutimi, cursul în zecimi de miime de leu pentru „unitati” de valută, ca la BNR. */
@Serializable
data class Valuta(val suma: Bani, val moneda: String, val curs: Long, val unitati: Long = 1) {
    val inLei get() = suma.ori(curs, 10_000 * unitati)
    /** Valorile au sens; cele dintr-un fișier stricat nu se folosesc. */
    /** Cel mult 10% diferență, cât poate face cursul băncii. Altfel ori factura a fost citită greșit, ori s-a plătit altceva. */
    fun seamanaCu(lei: Bani) = (lei - inLei).abs.valoare <= inLei.valoare / 10
    val eBuna get() = suma.valoare in 1..10_000_000_000_000 && curs in 1..1_000_000_000 && unitati in 1..10_000 && moneda.isNotBlank()
}

class EroareRegistru(val fel: Fel) : Exception(fel.mesaj) {
    enum class Fel(val mesaj: String) {
        sumaInvalida("Suma trebuie să fie mai mare decât zero."),
        documentLipsa("Scrie numărul facturii sau al bonului."),
        procentInvalid("Procentul trebuie să fie între 0 și 100."),
        lunaInchisa("Luna este închisă. Alege o dată dintr-o lună deschisă."),
        operatiuneInexistenta("Operațiunea nu mai există sau nu poate fi schimbată."),
        dejaStornata("Operațiunea este deja stornată."),
        areStornare("Operațiunea are o stornare. Șterge întâi stornarea."),
        tvaInvalid("TVA-ul de pe factură trebuie să fie mai mic decât suma plătită."),
    }
}

data class Total(val numerar: Bani = Bani.zero, val banca: Bani = Bani.zero) {
    val suma get() = numerar + banca
    fun adauga(b: Bani, m: Mod) = if (m == Mod.numerar) copy(numerar = numerar + b) else copy(banca = banca + b)
}
data class Totaluri(val incasari: Total, val plati: Total)

/**
 * Registrul-jurnal de încasări și plăți. Cât luna e deschisă, operațiunile se pot modifica sau șterge;
 * după închidere se corectează prin stornare sau deschizând luna din nou. Fiecare schimbare întoarce un registru nou.
 */
@Serializable
data class Registru(
    val operatiuni: List<Operatiune> = emptyList(),
    /** Ultima lună închisă, ca an * 12 + (luna - 1). */
    private val inchisPana: Int? = null,
    /** Cel mai mare număr folosit vreodată, ca un număr șters să nu fie dat altei operațiuni. */
    private val ultimulId: Int? = null,
) {
    private fun inchisa(z: Zi) = esteInchisa(z.an, z.luna)
    private fun eroare(f: EroareRegistru.Fel): Nothing = throw EroareRegistru(f)

    fun esteInchisa(an: Int, luna: Int) = inchisPana?.let { an * 12 + luna - 1 <= it } ?: false
    fun inchideLuna(an: Int, luna: Int) = copy(inchisPana = maxOf(inchisPana ?: 0, an * 12 + luna - 1))
    fun esteStornata(id: Int) = operatiuni.any { it.storneaza == id }
    fun cu(id: Int) = operatiuni.firstOrNull { it.id == id }

    fun adauga(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, fel: FelOperatiune, categorie: Categorie? = null, origine: Origine = Origine.romania, sursa: String? = null, valuta: Valuta? = null, tvaFactura: Bani? = null, dataFactura: Zi? = null): Pair<Registru, Int> {
        verifica(document, suma, fel)
        return scrie(Operatiune(0, data, document, explicatie, suma, mod, fel, categorie, origine, null, sursa).cuFactura(valuta, tvaFactura, dataFactura, null))
    }
    private fun verifica(document: String, suma: Bani, fel: FelOperatiune) {
        if (suma <= Bani.zero) eroare(EroareRegistru.Fel.sumaInvalida)
        if (document.isBlank()) eroare(EroareRegistru.Fel.documentLipsa)
        val d = (fel as? FelOperatiune.Cheltuiala)?.deducere
        if (d is Deducere.ParteActivitate && d.procent !in 0..100) eroare(EroareRegistru.Fel.procentInvalid)
    }
    /** Ce ține de factură se păstrează doar la ce vine din străinătate. Un TVA de zero e ca și cum nu ar fi. */
    private fun Operatiune.cuFactura(v: Valuta?, tva: Bani?, zi: Zi?, inBaza: Boolean?): Operatiune {
        if (origine == Origine.romania) return this
        if (v?.eBuna == false) eroare(EroareRegistru.Fel.sumaInvalida)
        if (tva != null && (tva < Bani.zero || tva >= suma)) eroare(EroareRegistru.Fel.tvaInvalid)
        val t = tva?.takeIf { it > Bani.zero }
        return copy(valuta = v, tvaFactura = t, dataFactura = zi?.takeIf { it != data }, tvaInBaza = inBaza.takeIf { t != null })
    }
    private fun scrie(o: Operatiune): Pair<Registru, Int> {
        if (inchisa(o.data)) eroare(EroareRegistru.Fel.lunaInchisa)
        val id = urmatorul()
        return copy(operatiuni = operatiuni + o.copy(id = id)) to id
    }
    private fun urmatorul() = maxOf(ultimulId ?: 0, operatiuni.maxOfOrNull { it.id } ?: 0) + 1

    internal fun cuNumereDupa(r: Registru) = copy(ultimulId = maxOf(urmatorul(), r.urmatorul()) - 1)
    internal fun cuNumereDupa(documente: Set<Int>) = documente.maxOrNull()?.takeIf { it >= urmatorul() }?.let { copy(ultimulId = it) } ?: this

    /** Se poate modifica: luna e deschisă și operațiunea nu ține de o stornare. */
    fun sePoateModifica(id: Int) = cu(id)?.let { it.storneaza == null && !inchisa(it.data) } == true && !esteStornata(id)
    /** Deschide din nou o lună închisă și pe cele de după ea, ca o greșeală să se poată corecta la locul ei. */
    fun redeschideLuna(an: Int, luna: Int) = if (esteInchisa(an, luna)) copy(inchisPana = an * 12 + luna - 2) else this
    /** Schimbă doar ziua. La facturile din străinătate, ziua veche era cea de pe factură, iar D301 se ține după ea. */
    fun mutaZiua(id: Int, z: Zi): Registru { val o = cu(id) ?: eroare(EroareRegistru.Fel.operatiuneInexistenta)
        return modifica(id, z, o.document, o.explicatie, o.suma, o.mod, o.fel, o.categorie, o.origine, o.valuta, o.tvaFactura, if (o.origine == Origine.romania) null else o.ziuaFacturii) }
    /** Se poate șterge și o stornare făcută din greșeală, cât luna e deschisă. */
    fun sePoateSterge(id: Int) = cu(id)?.let { !inchisa(it.data) } == true && !esteStornata(id)

    fun modifica(id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, fel: FelOperatiune, categorie: Categorie? = null, origine: Origine = Origine.romania, valuta: Valuta? = null, tvaFactura: Bani? = null, dataFactura: Zi? = null): Registru {
        verifica(document, suma, fel)
        val veche = cu(id)?.takeIf { it.storneaza == null } ?: eroare(EroareRegistru.Fel.operatiuneInexistenta)
        if (esteStornata(id)) eroare(EroareRegistru.Fel.areStornare)
        if (inchisa(veche.data) || inchisa(data)) eroare(EroareRegistru.Fel.lunaInchisa)
        val noua = Operatiune(id, data, document, explicatie, suma, mod, fel, categorie, origine, null, veche.sursa).cuFactura(valuta, tvaFactura, dataFactura, veche.tvaInBaza)
        return copy(operatiuni = operatiuni.map { if (it.id == id) noua else it })
    }
    /** Alegerea din D301. Nu schimbă nicio sumă din registru, deci se poate face și după închiderea lunii. null: încă nu a ales. */
    fun alegeTVA(ids: List<Int>, inBaza: Boolean?): Registru {
        if (ids.any { cu(it)?.tvaFactura == null }) eroare(EroareRegistru.Fel.operatiuneInexistenta)
        return copy(operatiuni = operatiuni.map { if (it.id in ids) it.copy(tvaInBaza = inBaza) else it })
    }
    /** Plata scrisă de mână și cea din extras sunt aceeași: rămâne cea scrisă, cu ziua, suma și cheia din bancă, ca extrasul să n-o mai aducă o dată. */
    internal fun uneste(banca: Int, scrisa: Int): Registru {
        val b = cu(banca) ?: eroare(EroareRegistru.Fel.operatiuneInexistenta); val s = cu(scrisa) ?: eroare(EroareRegistru.Fel.operatiuneInexistenta)
        if (inchisa(s.data)) eroare(EroareRegistru.Fel.lunaInchisa)
        val noua = s.copy(data = b.data, suma = b.suma, mod = b.mod, sursa = b.sursa, tvaFactura = s.tvaFactura?.ori(b.suma.valoare, s.suma.valoare), dataFactura = s.ziuaFacturii.takeIf { s.origine != Origine.romania && it != b.data })
        return sterge(banca).let { r -> r.copy(operatiuni = r.operatiuni.map { if (it.id == scrisa) noua else it }) }
    }
    fun sterge(id: Int): Registru {
        val o = cu(id) ?: eroare(EroareRegistru.Fel.operatiuneInexistenta)
        if (esteStornata(id)) eroare(EroareRegistru.Fel.areStornare)
        if (inchisa(o.data)) eroare(EroareRegistru.Fel.lunaInchisa)
        return copy(operatiuni = operatiuni.filter { it.id != id }, ultimulId = urmatorul() - 1)
    }
    /** Anulează o operațiune printr-o înregistrare cu minus, la data corecției. */
    fun storneaza(id: Int, data: Zi, motiv: String): Pair<Registru, Int> {
        val o = cu(id)?.takeIf { it.storneaza == null } ?: eroare(EroareRegistru.Fel.operatiuneInexistenta)
        if (esteStornata(id)) eroare(EroareRegistru.Fel.dejaStornata)
        return scrie(o.copy(data = data, explicatie = "Stornare nr. $id: $motiv", suma = -o.suma, storneaza = id, sursa = null, valuta = null, tvaFactura = null, dataFactura = null, tvaInBaza = null))
    }

    fun cronologic(an: Int, luna: Int? = null) = operatiuni.filter { it.data.an == an && (luna == null || it.data.luna == luna) }.sortedWith(compareBy({ it.data }, { it.id }))
    fun totaluri(an: Int, luna: Int? = null): Totaluri {
        var i = Total()
        var p = Total()
        for (o in cronologic(an, luna)) if (o.fel.esteIncasare) i = i.adauga(o.suma, o.mod) else p = p.adauga(o.suma, o.mod)
        return Totaluri(i, p)
    }

    /** Coloanele cerute de OMFP 170/2015 (cod 14-1-1/b), separate prin punct și virgulă. */
    fun csv(an: Int, luna: Int): String {
        // Un text care începe cu = + - @ ar fi executat ca formulă la deschiderea în Excel.
        fun c(s: String) = "\"" + (if (s.firstOrNull()?.let { it in "=+-@\t\r" } == true) "'$s" else s).replace("\"", "\"\"") + "\""
        val r = mutableListOf("Nr. crt.;Data;Document;Explicații;Încasări numerar;Încasări bancă;Plăți numerar;Plăți bancă")
        cronologic(an, luna).forEachIndexed { n, o ->
            val s = MutableList(4) { "" }
            s[(if (o.fel.esteIncasare) 0 else 2) + (if (o.mod == Mod.numerar) 0 else 1)] = o.suma.text
            r += "${n + 1};${o.data.iso};${c(o.document)};${c(o.explicatie)};" + s.joinToString(";")
        }
        val t = totaluri(an, luna)
        r += ";;;Total;${t.incasari.numerar.text};${t.incasari.banca.text};${t.plati.numerar.text};${t.plati.banca.text}"
        return r.joinToString("\r\n") + "\r\n"
    }
}

/** Mijloc fix cu amortizare liniară, începând cu luna următoare punerii în funcțiune. */
@Serializable
data class MijlocFix(val denumire: String, val valoare: Bani, val pusInFunctiune: Zi, val luni: Int, /** Plata din registru; dacă e stornată, nu se mai amortizează. */ val operatiune: Int? = null) {
    fun amortizare(an: Int): Bani {
        // Diferență de valori cumulate, ca suma tuturor anilor să dea exact valoarea de intrare.
        fun cumulat(a: Int) = valoare.ori(((a - pusInFunctiune.an) * 12 + 12 - pusInFunctiune.luna).coerceIn(0, luni).toLong(), luni.toLong())
        return cumulat(an) - cumulat(an - 1)
    }
}

class SituatieAnuala(registru: Registru, mijloaceFixe: List<MijlocFix>, an: Int) {
    val venitBrut: Bani
    val cheltuieliDeductibile: Bani
    /** Plăți care nu reduc venitul: nedeductibile, plus partea personală sau peste limită din celelalte. */
    val platiNescazute: Bani
    val protocolCheltuit: Bani
    val protocolDedus: Bani
    val amortizare: Bani
    val venitNet get() = venitBrut - cheltuieliDeductibile

    init {
        val ops = registru.cronologic(an)
        venitBrut = ops.filter { it.fel == FelOperatiune.Venit }.totalDe { it.suma }
        val directe = ops.totalDe { it.dedusDirect }
        protocolCheltuit = ops.filter { it.fel == FelOperatiune.Cheltuiala(Deducere.ProtocolLimitat) }.totalDe { it.suma }
        amortizare = mijloaceFixe.totalDe { it.amortizare(an) }
        protocolDedus = maxOf(Bani.zero, minOf(protocolCheltuit, (venitBrut - directe - amortizare).procent(2)))
        cheltuieliDeductibile = directe + amortizare + protocolDedus
        platiNescazute = ops.filter { !it.fel.esteIncasare }.totalDe { it.suma } - directe - protocolDedus
    }
}

/** Cât se scade din această plată la data ei; protocolul și amortizarea se calculează pe an. */
val Operatiune.dedusDirect: Bani get() = when (val d = (fel as? FelOperatiune.Cheltuiala)?.deducere) {
    Deducere.Integral -> suma
    is Deducere.ParteActivitate -> suma.procent(d.procent)
    Deducere.AutoMixt -> suma.procent(50)
    else -> Bani.zero
}
