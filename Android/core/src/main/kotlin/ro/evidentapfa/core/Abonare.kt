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
    fun anunt(s: StareAbonament, anual: Boolean, seOpreste: Boolean, ramas: String, candva: String, apple: Boolean = false): Pair<String, String>? = when (s) {
        StareAbonament.proba -> "Gratuit $ramas" to if (seOpreste) "Ai oprit abonamentul. Nu se ia niciun ban." else if (apple) "${candva.replaceFirstChar { it.uppercase() }} începe plata prin App Store. Vezi cum îl oprești." else "${candva.replaceFirstChar { it.uppercase() }} se plătesc ${pret(anual)}. Vezi sau oprește."
        StareAbonament.gratuit -> "Perioada gratuită: $ramas" to "Vezi abonamentul"
        else -> null
    }
    /** De ce e închis contul. */
    fun motiv(s: StareAbonament, anual: Boolean, apple: Boolean = false) = when (s) {
        StareAbonament.picata -> if (apple) "Plata din App Store nu a trecut. Contul se redeschide singur când trece." else "Plata de ${pret(anual)} nu a trecut. Se redeschide imediat ce plătești."
        StareAbonament.deVerificat -> "Nu știm încă dacă plata a trecut. Conectează-te la internet și verifică din nou."
        else -> "Nu ai un abonament activ. Se redeschide imediat ce plătești."
    }
    /** „azi”, „mâine” sau data, apoi ora. */
    fun candva(zi: Zi, ora: Int, minut: Int, azi: Zi) = (when (zi.numar - azi.numar) { 0 -> "azi"; 1 -> "mâine"; else -> "pe ${zi.zi} ${zi.numeLuna}" }) + ", la $ora:${minut.toString().padStart(2, '0')}"
}

/** Abonamentul luat de pe iPhone. Îl ține Apple: de aici nu se plătește, nu se oprește și nu se dau banii înapoi. Prețul e cel din App Store, deci nu îl scriem noi. */
object AppStore {
    /** [sursa] vine de la server: „apple”, „stripe” sau nimic. Unul încheiat nu mai ține pe loc plata cu cardul. „gratuit” de la Apple înseamnă zile date de noi peste o plată picată, pe care Apple încă o încearcă. */
    fun tine(sursa: String?, stare: String?) = sursa == "apple" && stare !in setOf("incheiat", "nou")
    /** Până când se arată abonamentul activ. La Apple e data plății următoare: accesul poate ține mai mult, din zilele date de noi. */
    fun pana(apple: Boolean, seTaxeaza: Long, accesPana: Long) = if (apple && seTaxeaza > 0) seTaxeaza else accesPana
    fun titlu(proba: Boolean, seOpreste: Boolean) = if (proba) (if (seOpreste) "Abonament oprit" else "Zile gratuite din App Store") else "Abonament din App Store, " + if (seOpreste) "oprit" else "activ"
    fun urmeaza(proba: Boolean, seOpreste: Boolean, anual: Boolean) = if (proba) (if (seOpreste) "Nu se ia niciun ban, iar contul se închide atunci." else "După aceea Apple ia plata pentru ${if (anual) "un an" else "o lună"}.")
        else if (seOpreste) "Nu se mai reînnoiește. Până atunci ai acces la tot." else "Se reînnoiește singur, ${if (anual) "în fiecare an" else "în fiecare lună"}."
    fun cum(seOpreste: Boolean) = if (seOpreste) "Îl repornești de pe iPhone, din Abonamente" else "Îl oprești de pe iPhone, din Abonamente"
    const val UNDE = "Configurări, numele tău, Abonamente"
    const val BANI = "Chitanțele vin de la Apple, pe email. Tot la Apple ceri și banii înapoi."
    const val PICATA = "Vezi plata pe iPhone: $UNDE. Ca să plătești aici cu cardul, oprește întâi abonamentul acolo."
    /** La ștergerea contului. Serverul nostru nu poate opri un abonament de la Apple. */
    const val STERGERE_TITLU = "Abonamentul din App Store nu se oprește de aici"
    const val STERGERE = "Apple ia banii în continuare până îl oprești tu. Oprește-l întâi, de pe iPhone: $UNDE."
}
