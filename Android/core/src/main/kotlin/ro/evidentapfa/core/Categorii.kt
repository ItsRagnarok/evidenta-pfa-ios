package ro.evidentapfa.core

import kotlinx.serialization.Serializable

@Serializable
enum class Categorie(val nume: String) {
    servicii("Servicii și colaboratori"), materiale("Materiale și marfă"), software("Software și abonamente"), publicitate("Publicitate"),
    chirie("Chirie"), telefon("Telefon și internet"), utilitati("Utilități"), auto("Combustibil și mașină"), deplasari("Transport și cazare"),
    comisioane("Comisioane bancare"), protocol_("Protocol"), echipament("Echipament"), taxePlatite("CAS, CASS și impozit plătite"),
    retragere("Retragere personală"), amenzi("Amenzi și penalități"), altele("Altă cheltuială");

    /** Categoriile folosite des și în scop personal cer partea din activitate. */
    val cereProcent get() = this in setOf(telefon, utilitati, chirie, software)
    /** La produsele din străinătate TVA-ul are alte reguli (plafon de 10.000 euro, vamă), deci nu intră în D301 și D390. */
    val eProdus get() = this == echipament || this == materiale

    fun fel(suma: Bani, procent: Int = 100, autoExclusiv: Boolean = false): FelOperatiune = when (this) {
        telefon, utilitati, chirie, software -> FelOperatiune.Cheltuiala(if (procent == 100) Deducere.Integral else Deducere.ParteActivitate(procent))
        auto -> FelOperatiune.Cheltuiala(if (autoExclusiv) Deducere.Integral else Deducere.AutoMixt)
        protocol_ -> FelOperatiune.Cheltuiala(Deducere.ProtocolLimitat)
        echipament -> if (suma >= Praguri.mijlocFix) FelOperatiune.PlataNedeductibila else FelOperatiune.Cheltuiala(Deducere.Integral)
        taxePlatite, retragere, amenzi -> FelOperatiune.PlataNedeductibila
        else -> FelOperatiune.Cheltuiala(Deducere.Integral)
    }

    fun explicatie(suma: Bani) = when (this) {
        telefon, utilitati, chirie, software -> "Se scade doar partea folosită în activitate. Codul fiscal, art. 68."
        auto -> "Dacă mașina e folosită și personal, se scade jumătate. Pentru 100% ai nevoie de foi de parcurs. Codul fiscal, art. 68."
        protocol_ -> "Se scade în limita a 2% pe an, calculată la final. Codul fiscal, art. 68."
        echipament -> if (suma >= Praguri.mijlocFix) "De la 5.000 lei se scade treptat, prin amortizare, din luna următoare." else "Sub 5.000 lei se scade integral când plătești."
        taxePlatite -> "Nu intră la cheltuieli. CAS și CASS se scad separat, la calculul impozitului."
        retragere -> "Banii luați pentru tine nu sunt o cheltuială a activității."
        amenzi -> "Amenzile către autorități nu se scad. Codul fiscal, art. 68."
        else -> "Se scade integral dacă e pentru activitate și ai document. Codul fiscal, art. 68."
    }
}

object Praguri {
    /** De la această valoare, bunurile folosite peste un an se amortizează (din 2026). */
    val mijlocFix = Bani.lei(5_000)
    /** Plafonul de scutire de TVA, CF art. 310. */
    val tva = Bani.lei(395_000)
    /** Cota standard din august 2025, folosită la serviciile cumpărate din străinătate. */
    const val cotaTVA = 21
}

/** Cifra de control a unui CUI/CIF românesc. */
fun cifValid(text: String): Boolean {
    val s = text.uppercase().filterNot { it.isWhitespace() }.removePrefix("RO")
    if (s.length !in 2..10 || !s.all { it in '0'..'9' }) return false
    val suma = s.dropLast(1).reversed().zip("235712357").sumOf { (a, b) -> a.digitToInt() * b.digitToInt() }
    return suma * 10 % 11 % 10 == s.last().digitToInt()
}
