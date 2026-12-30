package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Dată calendaristică fără oră și fără fus orar. */
@Serializable
data class Zi(val an: Int, val luna: Int, val zi: Int) : Comparable<Zi> {
    init { require(luna in 1..12 && zi >= 1 && zi <= zileInLuna(an, luna)) { "dată invalidă" } }

    val local: LocalDate get() = LocalDate.of(an, luna, zi)
    /** Zile de la 1970-01-01. */
    val numar: Int get() = local.toEpochDay().toInt()
    override fun compareTo(other: Zi) = numar.compareTo(other.numar)
    fun plus(zile: Int) = din(local.plusDays(zile.toLong()))
    fun zilePana(z: Zi) = ChronoUnit.DAYS.between(local, z.local).toInt()

    /** Sărbători legale, Codul muncii art. 139. */
    val esteSarbatoare: Boolean get() = (luna * 100 + zi) in fixe || (numar - paste(an).numar) in listOf(-2, 0, 1, 49, 50)
    val esteLucratoare: Boolean get() = local.dayOfWeek.value < 6 && !esteSarbatoare
    /** Termenul care cade într-o zi nelucrătoare se mută în următoarea zi lucrătoare (CPF art. 75). */
    val mutatInZiLucratoare: Zi get() = generateSequence(this) { it.plus(1) }.first { it.esteLucratoare }
    /** A n-a zi lucrătoare de după această dată (ziua însăși nu se numără). */
    fun plusLucratoare(n: Int): Zi {
        var z = this
        var ramase = n
        while (ramase > 0) { z = z.plus(1); if (z.esteLucratoare) ramase-- }
        return z
    }

    val iso get() = "%04d-%02d-%02d".format(java.util.Locale.ROOT, an, luna, zi)
    val numeLuna get() = luni[luna - 1]
    val lunaScurta get() = numeLuna.take(3)
    val text get() = "$zi $numeLuna $an"

    companion object {
        private val fixe = setOf(101, 102, 106, 107, 124, 501, 601, 815, 1130, 1201, 1225, 1226)
        val luni = listOf("ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie")
        fun din(d: LocalDate) = Zi(d.year, d.monthValue, d.dayOfMonth)
        /** Ziua din România, oriunde ar fi telefonul: termenele și facturile se țin după ea. */
        fun azi() = din(LocalDate.now(ZoneId.of("Europe/Bucharest")))
        fun zileInLuna(an: Int, luna: Int) = when (luna) {
            2 -> if ((an % 4 == 0 && an % 100 != 0) || an % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        fun sauNull(an: Int, luna: Int, zi: Int) = if (luna in 1..12 && zi >= 1 && zi <= zileInLuna(an, luna)) Zi(an, luna, zi) else null
        /** AAAA-LL-ZZ, cu orice ar urma după dată. */
        fun iso(s: String): Zi? {
            val p = s.take(10).split('-')
            if (p.size != 3 || p[0].length != 4 || p[1].length != 2 || p[2].length != 2) return null
            val (a, l, z) = p.map { it.toIntOrNull() ?: return null }
            return if (a >= 1900) sauNull(a, l, z) else null
        }
        /** Paștele ortodox (algoritmul Meeus, calendar iulian + 13 zile; valabil 1900–2099). */
        fun paste(an: Int): Zi {
            val d = (19 * (an % 19) + 15) % 30
            val e = (2 * (an % 4) + 4 * (an % 7) - d + 34) % 7
            val s = d + e + 114
            return Zi(an, s / 31, s % 31 + 1).plus(13)
        }
    }
}
