@file:Suppress("PackageDirectoryMismatch")
package java.time

import kotlin.js.Date

class DayOfWeek(val value: Int)
/** Partea din LocalDate folosită de motor. Ține doar numărul zilei, deci fusul orar nu contează. */
class LocalDate private constructor(private val zi: Long) {
    private val d by lazy { Date(zi * 86_400_000.0) }
    val year get() = d.getUTCFullYear()
    val monthValue get() = d.getUTCMonth() + 1
    val dayOfMonth get() = d.getUTCDate()
    /** 1970-01-01 a fost joi. */
    val dayOfWeek get() = DayOfWeek((zi + 3).mod(7) + 1)
    fun toEpochDay() = zi
    fun plusDays(n: Long) = LocalDate(zi + n)
    companion object {
        fun of(an: Int, luna: Int, zi: Int) = LocalDate((Date.UTC(an, luna - 1, zi) / 86_400_000).toLong())
        fun now(): LocalDate { val a = Date(); return of(a.getFullYear(), a.getMonth() + 1, a.getDate()) }
    }
}
