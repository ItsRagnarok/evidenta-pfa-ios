package ro.evidentapfa.core

import kotlinx.serialization.Serializable

/** Parametrii fiscali ai unui an de venit. Pragurile folosesc salariul minim de la 1 ianuarie (CF art. 135^1). */
data class ReguliFiscale(val an: Int, val salariuMinim: Bani, val plafonCASS: Long, val bonificatieProcent: Long, val provizorii: Boolean) {
    fun salarii(n: Long) = Bani(salariuMinim.valoare * n)
    companion object {
        fun pentru(an: Int): ReguliFiscale? = when (an) {
            2025 -> ReguliFiscale(2025, Bani.lei(4_050), 60, 3, false)
            2026 -> ReguliFiscale(2026, Bani.lei(4_050), 72, 0, false)
            2027 -> ReguliFiscale(2027, Bani.lei(4_325), 72, 0, true)
            else -> null
        }
    }
}

@Serializable
data class SituatiePersonala(
    /** Alte venituri din activități independente (alt PFA, contracte sportive…), cu CASS separat. */
    val alteVenituriIndependente: Bani = Bani.zero,
    val salarii: Bani = Bani.zero,
    val pensionar: Boolean = false,
    /** Asigurat într-un sistem propriu de pensii (de exemplu avocați): nu datorează CAS. */
    val sistemPropriuDePensii: Boolean = false,
    /** CASS datorată deja la cel puțin 6 salarii pentru chirii, dividende etc. */
    val cassPasivLaMinim: Boolean = false,
    /** Elev sau student până în 26 de ani: nu completează CASS până la minim (CF art. 154 alin. (1), art. 174 alin. (7)). */
    val elev: Boolean? = null,
) { val elevSauStudent get() = elev ?: false }

/** Un loc de muncă, cu salariul aproximativ pe lună. Contează la CASS minimă (CF art. 174 alin. (7)). */
@Serializable
data class Angajare(val id: Int = 0, val lunar: Bani, val de: Zi, /** Ultima zi lucrată; null dacă lucrează încă acolo. */ val pana: Zi? = null) {
    /** Cât s-a câștigat în anul dat. Lunile începute se socotesc pe zile. */
    fun total(an: Int): Bani {
        val sfarsit = minOf(pana ?: Zi(an, 12, 31), Zi(an, 12, 31))
        val inceput = maxOf(de, Zi(an, 1, 1))
        if (inceput > sfarsit) return Bani.zero
        return (inceput.luna..sfarsit.luna).totalDe { l ->
            val zile = Zi.zileInLuna(an, l)
            val a = if (l == inceput.luna) inceput.zi else 1
            val b = if (l == sfarsit.luna) sfarsit.zi else zile
            lunar.ori((b - a + 1).toLong(), zile.toLong())
        }
    }
}

@Serializable data class Pierdere(val an: Int, val suma: Bani)

data class RezultatTaxe(
    val bazaCAS: Bani = Bani.zero, val cas: Bani = Bani.zero, val bazaCASS: Bani = Bani.zero, val cass: Bani = Bani.zero,
    /** Diferența până la CASS minimă; se plătește, dar nu se scade la impozit (CF art. 118). */
    val diferentaCASS: Bani = Bani.zero,
    val pierdereFolosita: Bani = Bani.zero, val venitImpozabil: Bani = Bani.zero, val impozit: Bani = Bani.zero, val bonificatie: Bani = Bani.zero,
    val pierderiRamase: List<Pierdere> = emptyList(),
) { val total get() = cas + cass + diferentaCASS + impozit - bonificatie }

object CalculTaxe {
    /** Sistem real: net = venit brut − cheltuieli deductibile; poate fi negativ. */
    fun sistemReal(net: Bani, reguli: ReguliFiscale, pierderi: List<Pierdere> = emptyList(), persoana: SituatiePersonala = SituatiePersonala(), cuBonificatie: Boolean = false): RezultatTaxe {
        // Pierderile se reportează 5 ani consecutivi, cele mai vechi primele, în limita a 70% din net.
        val valabile = pierderi.filter { it.an < reguli.an && it.an >= reguli.an - 5 }.sortedBy { it.an }
        if (net <= Bani.zero) return RezultatTaxe(pierderiRamase = if (net < Bani.zero) valabile + Pierdere(reguli.an, -net) else valabile)
        val c = contributii(net, persoana, reguli)

        var limita = net.procent(70)
        var folosita = Bani.zero
        val ramase = valabile.mapNotNull { p ->
            val folosit = minOf(p.suma, limita)
            limita -= folosit
            folosita += folosit
            if (p.suma > folosit) Pierdere(p.an, p.suma - folosit) else null
        }
        val total = net + persoana.alteVenituriIndependente
        val casDedus = c.cas.ori(net.valoare, total.valoare).rotunjitLaLeu
        return impozit(c.copy(pierdereFolosita = folosita, pierderiRamase = ramase, venitImpozabil = maxOf(Bani.zero, net - folosita - casDedus - c.cass)), reguli, cuBonificatie)
    }

    /** Normă de venit: norma deja ajustată cu coeficienți și perioadă. CAS și CASS nu se scad (CF art. 69^2). */
    fun norma(ajustata: Bani, reguli: ReguliFiscale, persoana: SituatiePersonala = SituatiePersonala(), cuBonificatie: Boolean = false): RezultatTaxe =
        if (ajustata <= Bani.zero) RezultatTaxe() else impozit(contributii(ajustata, persoana, reguli).copy(venitImpozabil = ajustata), reguli, cuBonificatie)

    private fun impozit(r: RezultatTaxe, reguli: ReguliFiscale, bonus: Boolean): RezultatTaxe {
        val i = r.venitImpozabil.procent(10).rotunjitLaLeu
        return r.copy(impozit = i, bonificatie = if (bonus) i.procent(reguli.bonificatieProcent).rotunjitLaLeu else Bani.zero)
    }

    private fun contributii(baza: Bani, p: SituatiePersonala, reguli: ReguliFiscale): RezultatTaxe {
        val total = baza + p.alteVenituriIndependente
        val bazaCAS = when {
            p.pensionar || p.sistemPropriuDePensii -> Bani.zero
            total >= reguli.salarii(24) -> reguli.salarii(24)
            total >= reguli.salarii(12) -> reguli.salarii(12)
            else -> Bani.zero
        }
        // La mai multe activități, plafonul se aplică pe total și partea acestei activități e proporțională.
        val bazaCASS = minOf(total, reguli.salarii(reguli.plafonCASS)).ori(baza.valoare, total.valoare)
        val minim = reguli.salarii(6)
        // Scădere din minimul întreg, ca rotunjirea să nu mute totalul cu un leu.
        val diferenta = if (total < minim && p.salarii < minim && !p.pensionar && !p.cassPasivLaMinim && !p.elevSauStudent)
            minim.procent(10).rotunjitLaLeu - total.procent(10).rotunjitLaLeu else Bani.zero
        return RezultatTaxe(bazaCAS = bazaCAS, cas = bazaCAS.procent(25).rotunjitLaLeu, bazaCASS = bazaCASS, cass = bazaCASS.procent(10).rotunjitLaLeu, diferentaCASS = diferenta)
    }
}
