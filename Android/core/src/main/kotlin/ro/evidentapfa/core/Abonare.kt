package ro.evidentapfa.core

/** Unde e contul cu plata. Serverul spune starea; telefonul ține cont și de ora de acum, când nu are internet. */
enum class StareAbonament {
    /** Cont nou: alege abonamentul și pune cardul. */ nou,
    /** Primele 24 de ore, cu cardul pus. */ proba,
    /** Perioada gratuită fără card, la conturile mai vechi. */ gratuit,
    activ,
    /** Banca nu a aprobat plata: contul e închis. */ picata,
    incheiat,
    /** A trecut termenul, dar nu am putut întreba serverul dacă plata s-a făcut. */ deVerificat;

    val areAcces get() = this == proba || this == gratuit || this == activ
    companion object {
        fun din(stare: String?, accesPana: Long, abonament: Boolean, acum: Long): StareAbonament {
            val s = entries.firstOrNull { it.name == stare && it != deVerificat } ?: if (abonament) activ else gratuit   // server mai vechi
            return if (accesPana > acum) (if (s.areAcces) s else gratuit) else when (s) { proba, activ -> deVerificat; gratuit -> incheiat; else -> s }
        }
    }
}

object Abonare {
    const val LUNA = "29,99 lei"; const val AN = "249,99 lei"; const val AN_DETALIU = "20,83 lei pe lună, cu 109,89 lei mai puțin"
    fun pret(anual: Boolean) = if (anual) AN else LUNA
    const val EXPLICATIE = "Îți cerem cardul acum, dar azi nu se ia niciun ban. Dacă oprești din aplicație înainte, nu plătești nimic. Plata se face pe pagina Stripe, în siguranță."

    /** Anunțul de pe Acasă; null când abonamentul e plătit și nu e nimic de spus. */
    fun anunt(s: StareAbonament, anual: Boolean, seOpreste: Boolean, ramas: String, candva: String): Pair<String, String>? = when (s) {
        StareAbonament.proba -> "Gratuit $ramas" to if (seOpreste) "Ai oprit abonamentul. Nu se ia niciun ban." else "${candva.replaceFirstChar { it.uppercase() }} se plătesc ${pret(anual)}. Vezi sau oprește."
        StareAbonament.gratuit -> "Perioada gratuită: $ramas" to "Vezi abonamentul"
        else -> null
    }
    /** De ce e închis contul. */
    fun motiv(s: StareAbonament, anual: Boolean) = when (s) {
        StareAbonament.picata -> "Plata de ${pret(anual)} nu a trecut. Se redeschide imediat ce plătești."
        StareAbonament.deVerificat -> "Nu știm încă dacă plata a trecut. Conectează-te la internet și verifică din nou."
        else -> "Nu ai un abonament activ. Se redeschide imediat ce plătești."
    }
    /** „azi”, „mâine” sau data, apoi ora. */
    fun candva(zi: Zi, ora: Int, minut: Int, azi: Zi) = (when (zi.numar - azi.numar) { 0 -> "azi"; 1 -> "mâine"; else -> "pe ${zi.zi} ${zi.numeLuna}" }) + ", la $ora:${minut.toString().padStart(2, '0')}"
}
