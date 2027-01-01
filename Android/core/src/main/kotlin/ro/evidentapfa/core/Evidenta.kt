package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable enum class Regim { real, norma }
/** Formele care pot ține singure evidența, în partidă simplă (OMFP 170/2015). Societățile (SRL, SA) nu intră aici: Legea 82/1991, art. 10. */
@Serializable enum class Forma(val nume: String, val explicatie: String) {
    pfa("PFA", "Persoană fizică autorizată"), ii("II", "Întreprindere individuală"),
    `if`("IF", "Întreprindere familială. Partea ta din venit o pui apoi în Setări."),
    cabinet("Cabinet individual", "Profesie liberală: medic, avocat, psiholog, arhitect, notar sau altă profesie reglementată"),
    asociate("Cabinete asociate", "Asociere fără personalitate juridică. Partea ta din venit o pui apoi în Setări.");
    /** Venitul se împarte între membri, iar asocierea depune D204. */
    val seImparte get() = this == `if` || this == asociate
    /** Profesiile liberale nu pot fi impozitate la normă de venit (Codul fiscal, art. 69). */
    val poateNorma get() = this != cabinet && this != asociate
}
@Serializable data class Profil(val forma: Forma, val regim: Regim)

/** Ce există la 31 decembrie și nu se vede în registrul de încasări și plăți. Restul vine din evidență. */
@Serializable
data class Inventar(val banca: Bani = Bani.zero, val numerar: Bani = Bani.zero, val creante: Bani = Bani.zero, val datorii: Bani = Bani.zero, val bunuri: List<Bun> = emptyList()) {
    @Serializable data class Bun(val id: Int, val nume: String, val valoare: Bani)
}

data class RandDocument(val text: String, val valoare: Bani, val total: Boolean = false)

data class Termen(val fel: Fel, val data: Zi) {
    enum class Fel { d204, d212, d301, d390, evidentaFiscala, inventar }
    val cheie get() = "$fel-${data.iso}"
    /** Luna pentru care se depune D301 sau D390: cea dinaintea termenului. */
    val lunaDeclarata: Pair<Int, Int> get() = if (data.luna == 1) data.an - 1 to 12 else data.an to data.luna - 1
}

object Termene {
    /** 5 zile lucrătoare de la emitere, fără ziua emiterii. */
    fun eFactura(emisa: Zi) = emisa.plusLucratoare(5)

    /** D301 și D390 se depun până pe 25 a lunii următoare. */
    fun tva(z: Zi) = (if (z.luna == 12) Zi(z.an + 1, 1, 25) else Zi(z.an, z.luna + 1, 25)).mutatInZiLucratoare

    /** Declarația unică pentru venitul anului dat. */
    fun d212(an: Int) = Zi(an + 1, 5, 25).mutatInZiLucratoare

    /** Obligațiile pentru un an de venit, pentru un neplătitor de TVA fără angajați. */
    fun pentru(p: Profil, an: Int, /** ziua facturii sau a plății, din UE? */ achizitii: List<Pair<Zi, Boolean>> = emptyList()): List<Termen> {
        val d212 = d212(an)
        val t = mutableListOf(Termen(Termen.Fel.d212, d212), Termen(Termen.Fel.evidentaFiscala, d212))
        if (p.regim == Regim.real) {
            t += Termen(Termen.Fel.inventar, Zi(an, 12, 31))
            if (p.forma.seImparte) t += Termen(Termen.Fel.d204, Zi(an + 1, 2, Zi.zileInLuna(an + 1, 2)).mutatInZiLucratoare)
        }
        for (luna in 1..12) {
            val a = achizitii.filter { it.first.an == an && it.first.luna == luna }
            if (a.isEmpty()) continue
            val data = tva(Zi(an, luna, 1))
            t += Termen(Termen.Fel.d301, data)
            if (a.any { it.second }) t += Termen(Termen.Fel.d390, data)
        }
        return t.sortedWith(compareBy({ it.data }, { it.fel.name }))
    }
}

/** Cum stă D301 pentru o plată din străinătate. */
sealed interface StareD301 { data object Depusa : StareD301; data object Trecut : StareD301; data class Pana(val zi: Zi) : StareD301 }

/** Tot ce salvează aplicația, într-un singur document. Numele câmpurilor sunt cele din aplicația de iPhone. */
@Serializable
data class Evidenta(
    val versiune: Int = 1,
    val nume: String,
    val profil: Profil,
    val persoana: SituatiePersonala = SituatiePersonala(),
    /** Norma anuală ajustată, pe an de venit. */
    val norme: Map<Int, Bani> = emptyMap(),
    val pierderi: List<Pierdere> = emptyList(),
    val registru: Registru = Registru(),
    val mijloaceFixe: List<MijlocFix> = emptyList(),
    val blocare: Boolean = false,
    private val locuriDeMunca: List<Angajare>? = null,
    private val salariiPeAn: Map<Int, Bani>? = null,
    private val inventare: Map<Int, Inventar>? = null,
    private val termeneBifate: Set<String>? = null,
    private val cotaIF: Int? = null,
    private val verificate: Set<String>? = null,
    val firma: Firma? = null,
    /** Până în ce an inclusiv a ținut fiecare fel de impozitare dinainte. Anii de după ultimul au profil.regim. */
    private val regimPana: Map<Int, Regim>? = null,
) {
    /** Datele de la ANAF peste ce era scris de mână. Regimul rămâne cel ales, dacă forma îl permite. */
    fun cuFirma(g: FirmaGasita) = copy(nume = g.nume, profil = (g.forma ?: profil.forma).let { Profil(it, if (it.poateNorma) profil.regim else Regim.real) }, firma = g.firma)
    /** Cine ține registrul, pentru antetul documentelor tipărite. */
    val antet get() = firma?.let { listOf(it.denumire, "CUI ${it.cui}", it.adresa).filter(String::isNotEmpty).joinToString(", ") } ?: nume
    /** Partea ta din venitul întreprinderii familiale sau al asocierii, în procente. La celelalte e mereu 100. */
    val cota get() = if (profil.forma.seImparte) cotaIF ?: 100 else 100
    fun cuCota(c: Int) = copy(cotaIF = c.coerceIn(1, 100))
    fun venitNetPropriu(an: Int) = situatie(an).venitNet.procent(cota)

    fun inventar(an: Int) = inventare?.get(an) ?: Inventar()
    fun cuInventar(i: Inventar, an: Int) = copy(inventare = inventare.orEmpty() + (an to i))
    /** Un pas dintr-un termen, bifat separat. Stă lângă termenele bifate, cu numărul pasului la capăt: „cheie#0”. */
    fun pasGata(cheie: String) = termeneBifate?.contains(cheiePas(cheie)) ?: false
    fun bifeazaPas(cheie: String, gata: Boolean) = cheiePas(cheie).let { k -> copy(termeneBifate = if (gata) termeneBifate.orEmpty() + k else termeneBifate.orEmpty() - k) }
    /** Pașii D301 și D390 s-au schimbat, deci au chei noi: o bifă veche nu se potrivește altui pas. */
    private fun cheiePas(k: String) = if (k.startsWith("d301-") || k.startsWith("d390-")) k.replace("#", "#2.") else k
    fun esteGata(t: Termen) = termeneBifate?.contains(t.cheie) ?: false
    fun bifeaza(t: Termen, gata: Boolean) = copy(termeneBifate = if (gata) termeneBifate.orEmpty() + t.cheie else termeneBifate.orEmpty() - t.cheie)

    // Impozitarea, pe ani
    /** Cum e impozitat anul dat. Trecerea de la normă la sistem real sau invers nu schimbă anii dinainte. */
    fun regim(an: Int) = regimPana?.filterKeys { it >= an }?.minByOrNull { it.key }?.value ?: profil.regim
    fun profil(an: Int) = Profil(profil.forma, regim(an))
    /** Ultima trecere: din ce an e impozitarea de acum și cum era înainte. null dacă a fost mereu la fel. */
    val trecere: Pair<Int, Regim>? get() = regimPana?.maxByOrNull { it.key }?.let { it.key + 1 to it.value }
    /** Schimbă impozitarea începând cu anul [din]; fără el, pentru toți anii. Dacă felul rămâne același, se mută doar anul trecerii. */
    fun cuRegimul(nou: Regim, din: Int?): Evidenta {
        if (din == null) return copy(profil = profil.copy(regim = nou), regimPana = null)
        val t = trecere.takeIf { nou == profil.regim }; val inainte = t?.second ?: regim(din - 1)
        val p = regimPana.orEmpty().filterKeys { it < din && (t == null || it != t.first - 1) } + (din - 1 to inainte)
        return copy(profil = profil.copy(regim = nou), regimPana = p.takeUnless { x -> x.values.all { it == nou } })
    }

    val angajari get() = locuriDeMunca.orEmpty()
    fun cuAngajari(a: List<Angajare>) = copy(locuriDeMunca = a)
    /** Salariile din anul dat: din locurile de muncă sau, dacă nu sunt trecute, totalul scris de mână. */
    fun salarii(an: Int): Bani = if (angajari.isNotEmpty()) angajari.totalDe { it.total(an) }
        else salariiPeAn?.get(an) ?: if (an <= 2026) persoana.salarii else Bani.zero
    fun cuSalarii(b: Bani, an: Int) = copy(salariiPeAn = salariiPeAn.orEmpty() + (an to b))

    fun incasare(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, esteVenit: Boolean = true, sursa: String? = null): Pair<Evidenta, Int> =
        registru.adauga(data, document, explicatie, suma, mod, felIncasare(esteVenit), sursa = sursa).let { (r, id) -> copy(registru = r) to id }

    /** Importă încasările alese. Dacă una nu se poate scrie, evidența rămâne neschimbată. */
    fun importa(propuneri: List<PropunereImport>): Evidenta = propuneri.filter { it.sePoateAlege }.fold(this) { e, p ->
        if (e.areSursa(p.id)) e else e.incasare(p.data, p.document, p.client, p.suma, p.mod, sursa = p.id).first
    }
    internal fun areSursa(s: String) = registru.operatiuni.any { it.sursa == s && !registru.esteStornata(it.id) }
    private fun felIncasare(v: Boolean) = if (v) FelOperatiune.Venit else FelOperatiune.IncasareNeimpozabila

    fun plata(data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, categorie: Categorie, procent: Int = 100, autoExclusiv: Boolean = false, origine: Origine = Origine.romania, luniAmortizare: Int = 36, sursa: String? = null, valuta: Valuta? = null, tvaFactura: Bani? = null, dataFactura: Zi? = null): Pair<Evidenta, Int> {
        val (r, id) = registru.adauga(data, document, explicatie, suma, mod, categorie.fel(suma, procent, autoExclusiv), categorie, origine, sursa, valuta, tvaFactura, dataFactura)
        return copy(registru = r, mijloaceFixe = mijloaceFixe + amortizat(id, categorie, explicatie, suma, data, luniAmortizare)) to id
    }
    fun modificaIncasare(id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, esteVenit: Boolean) =
        copy(registru = registru.modifica(id, data, document, explicatie, suma, mod, felIncasare(esteVenit)), mijloaceFixe = faraMijloc(id))
    /** Valuta, TVA-ul și data facturii se dau și aici: fără ele, cele vechi se șterg. Alegerea pentru D301 rămâne. */
    fun modificaPlata(id: Int, data: Zi, document: String, explicatie: String, suma: Bani, mod: Mod, categorie: Categorie, procent: Int = 100, autoExclusiv: Boolean = false, origine: Origine = Origine.romania, luniAmortizare: Int = 36, valuta: Valuta? = null, tvaFactura: Bani? = null, dataFactura: Zi? = null) =
        copy(registru = registru.modifica(id, data, document, explicatie, suma, mod, categorie.fel(suma, procent, autoExclusiv), categorie, origine, valuta, tvaFactura, dataFactura),
            mijloaceFixe = faraMijloc(id) + amortizat(id, categorie, explicatie, suma, data, luniAmortizare))
    /** Ce sumă treci în D301 și D390 pentru facturile care au deja TVA. */
    fun alegeTVA(ids: List<Int>, inBaza: Boolean?) = copy(registru = registru.alegeTVA(ids, inBaza))
    fun sterge(id: Int) = copy(registru = registru.sterge(id), mijloaceFixe = faraMijloc(id))
    private fun faraMijloc(id: Int) = mijloaceFixe.filter { it.operatiune != id }
    private fun amortizat(id: Int, c: Categorie, denumire: String, suma: Bani, data: Zi, luni: Int) =
        if (c == Categorie.echipament && suma >= Praguri.mijlocFix) listOf(MijlocFix(denumire, suma, data, maxOf(1, luni), id)) else emptyList()
    fun storneaza(id: Int, data: Zi, motiv: String) = copy(registru = registru.storneaza(id, data, motiv).first)
    fun inchideLuna(an: Int, luna: Int) = copy(registru = registru.inchideLuna(an, luna))
    fun redeschideLuna(an: Int, luna: Int) = copy(registru = registru.redeschideLuna(an, luna))
    fun mutaZiua(id: Int, z: Zi) = copy(registru = registru.mutaZiua(id, z), mijloaceFixe = mijloaceFixe.map { if (it.operatiune == id) it.copy(pusInFunctiune = z) else it })
    /** Ce a spus omul că e bine, ca verificarea să nu mai întrebe. */
    fun eVerificat(cheie: String) = verificate?.contains(cheie) ?: false
    internal val cheiVerificate get() = verificate.orEmpty()
    fun marcheazaVerificat(cheie: String) = copy(verificate = verificate.orEmpty() + cheie)

    private val mijloaceActive get() = mijloaceFixe.filter { m -> m.operatiune?.let { !registru.esteStornata(it) } ?: true }
    fun situatie(an: Int) = SituatieAnuala(registru, mijloaceActive, an)

    /** null dacă nu avem regulile anului sau, la normă, lipsește norma. */
    fun taxe(an: Int): RezultatTaxe? {
        val reguli = ReguliFiscale.pentru(an) ?: return null
        val p = persoana.copy(salarii = salarii(an))
        return when (regim(an)) {
            Regim.real -> CalculTaxe.sistemReal(venitNetPropriu(an), reguli, pierderi, p)
            Regim.norma -> norme[an]?.let { CalculTaxe.norma(it, reguli, p) }
        }
    }
    /** Ce îți rămâne din anul dat, la sistem real: partea ta din venitul net, fără taxele tale. */
    fun ramas(an: Int) = venitNetPropriu(an) - (taxe(an)?.total ?: Bani.zero)
    fun termene(an: Int) = Termene.pentru(profil(an), an, deDeclarat.map { it.ziuaTVA to (it.origine == Origine.ue) })
    /** Ce arată listele de termene și Acasă: întâi cele trecute și nebifate, apoi tot ce urmează. D301 și D390 mai stau 180 de zile.
     *  Inventarul se face cu extrasul din 31 decembrie, deci după Anul Nou; rămâne până la Declarația unică a anului lui. */
    fun termeneDeAratat(azi: Zi): List<Termen> {
        val toate = (termene(azi.an - 1) + termene(azi.an)).sortedBy { it.data }
        fun inca(t: Termen) = if (t.fel == Termen.Fel.inventar) azi <= Termene.d212(t.data.an) && registru.operatiuni.any { it.data.an <= t.data.an } else t.pasiTVA != null && azi.numar - t.data.numar <= ZILE_TRECUTE
        return toate.filter { it.data < azi && !esteGata(it) && inca(it) } + toate.filter { it.data >= azi }
    }
    /** Anul pentru care se depune acum Declarația unică: cel încheiat, până la termen sau până o bifezi. */
    fun anDeDeclarat(azi: Zi): Int { val an = azi.an - 1; val t = Termen(Termen.Fel.d212, Termene.d212(an))
        return if (azi <= t.data && !esteGata(t) && registru.operatiuni.any { it.data.an == an }) an else azi.an }
    /** Cum stă D301 pentru o plată din străinătate. null dacă plata nu intră în D301, e stornată sau termenul a trecut de mult, când nu mai apare nici la termene. */
    fun stareD301(o: Operatiune, azi: Zi): StareD301? {
        val z = o.termenD301?.takeIf { !registru.esteStornata(o.id) } ?: return null
        return when { esteGata(Termen(Termen.Fel.d301, z)) -> StareD301.Depusa; z >= azi -> StareD301.Pana(z); azi.numar - z.numar <= ZILE_TRECUTE -> StareD301.Trecut; else -> null }
    }
    /** Se închide doar o lună încheiată: în cea de acum încă se adaugă, iar după închidere nu ar mai fi nicio zi bună. */
    fun sePoateInchide(an: Int, luna: Int, azi: Zi) = an * 12 + luna < azi.an * 12 + azi.luna && !registru.esteInchisa(an, luna)
    /** Factura pusă la plata adusă din extras: se schimbă doar ce scrie pe factură. Ziua și suma din bancă rămân. */
    fun puneFactura(id: Int, document: String, explicatie: String, origine: Origine = Origine.romania, valuta: Valuta? = null, tvaFactura: Bani? = null, dataFactura: Zi? = null): Evidenta {
        val o = registru.cu(id) ?: throw EroareRegistru(EroareRegistru.Fel.operatiuneInexistenta)
        return copy(registru = registru.modifica(id, o.data, document, explicatie, o.suma, o.mod, o.fel, o.categorie, origine, valuta, tvaFactura, dataFactura))
    }
    internal fun uneste(banca: Int, scrisa: Int): Evidenta { val r = registru.uneste(banca, scrisa); val z = r.cu(scrisa)!!.data
        return copy(registru = r, mijloaceFixe = faraMijloc(banca).map { if (it.operatiune == scrisa) it.copy(pusInFunctiune = z) else it }) }
    /** O copie pusă în locul evidenței de acum: numerele merg mai departe de la cel mai mare folosit, ca documentul unei operațiuni dispărute să nu ajungă la una nouă. */
    fun inLocul(e: Evidenta) = copy(registru = registru.cuNumereDupa(e.registru))
    /** Un document rămas fără operațiune își păstrează numărul, deci următoarea operațiune primește unul mai mare. */
    fun dupaDocumente(documente: Set<Int>) = copy(registru = registru.cuNumereDupa(documente))
    /** Serviciile din străinătate, fără cele stornate. */
    private val deDeclarat get() = registru.operatiuni.filter { it.intraInD301 && !registru.esteStornata(it.id) }

    /** Rândurile Registrului-inventar (cod 14-1-2/b). */
    fun randuriInventar(an: Int): List<RandDocument> {
        val i = inventar(an)
        return mijloaceActive.filter { it.pusInFunctiune.an <= an }.map { RandDocument("Mijloc fix: ${it.denumire}", it.valoare) } +
            i.bunuri.filter { it.nume.isNotEmpty() }.map { RandDocument("Obiect de inventar: ${it.nume}", it.valoare) } +
            RandDocument("Disponibil în contul bancar la 31 decembrie", i.banca) + RandDocument("Numerar în casă la 31 decembrie", i.numerar) +
            listOfNotNull(RandDocument("Creanțe: facturi emise și neîncasate", i.creante).takeIf { i.creante > Bani.zero }, RandDocument("Datorii: facturi primite și neplătite", i.datorii).takeIf { i.datorii > Bani.zero })
    }

    /** Rândurile Registrului de evidență fiscală (OMFP 3254/2017). La normă se completează doar veniturile. */
    fun randuriEvidentaFiscala(an: Int): List<RandDocument> {
        val s = situatie(an)
        val brut = RandDocument("Venit brut din activități independente", s.venitBrut, true)
        if (regim(an) != Regim.real) return listOf(brut)
        val ops = registru.cronologic(an)
        return listOf(brut) + Categorie.entries.mapNotNull { c ->
            ops.filter { (it.categorie ?: Categorie.altele) == c }.totalDe { it.dedusDirect }.takeIf { it != Bani.zero }?.let { RandDocument(c.nume, it) }
        } + listOfNotNull(
            RandDocument("Protocol, în limita a 2%", s.protocolDedus).takeIf { s.protocolDedus != Bani.zero },
            RandDocument("Amortizarea mijloacelor fixe", s.amortizare).takeIf { s.amortizare != Bani.zero },
            RandDocument("Total cheltuieli deductibile", s.cheltuieliDeductibile, true),
            RandDocument(if (s.venitNet < Bani.zero) "Pierdere netă anuală" else "Venit net anual", s.venitNet.abs, true))
    }

    /** Serviciile din străinătate care se declară pentru o lună, fără cele stornate. */
    fun achizitiiExterne(an: Int, luna: Int, doarUE: Boolean = false) = deDeclarat.filter { o -> o.ziuaTVA.let { it.an == an && it.luna == luna } && (!doarUE || o.origine == Origine.ue) }
        .sortedWith(compareBy({ it.ziuaFacturii }, { it.id }))
    /** Cât ar trebui să fie în bancă și în casă după registru, de comparat cu extrasul. */
    fun soldDinRegistru(pana: Zi) = registru.operatiuni.filter { it.data <= pana }.fold(Total()) { t, o -> t.adauga(if (o.fel.esteIncasare) o.suma else -o.suma, o.mod) }

    /** Prima lună cu operațiuni, încheiată și neînchisă încă. */
    fun lunaDeInchis(azi: Zi): Pair<Int, Int>? = registru.operatiuni.map { it.data.an to it.data.luna }
        .filter { (a, l) -> a * 12 + l < azi.an * 12 + azi.luna && !registru.esteInchisa(a, l) }.minByOrNull { (a, l) -> a * 12 + l }

    fun json() = format.encodeToString(serializer(), this)

    companion object {
        private const val ZILE_TRECUTE = 180
        private val format = Json { encodeDefaults = true; explicitNulls = false; ignoreUnknownKeys = true }
        fun dinJson(s: String): Evidenta = format.decodeFromString(serializer(), s)
    }
}
