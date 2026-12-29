package ro.evidentapfa.core

import kotlinx.serialization.Serializable
import java.math.BigInteger

/** Sumă în bani (1 leu = 100 bani). Doar întregi, ca să nu apară erori de virgulă mobilă. */
@Serializable
data class Bani(val valoare: Long) : Comparable<Bani> {
    operator fun plus(b: Bani) = Bani(valoare + b.valoare)
    operator fun minus(b: Bani) = Bani(valoare - b.valoare)
    operator fun unaryMinus() = Bani(-valoare)
    override fun compareTo(other: Bani) = valoare.compareTo(other.valoare)
    val abs get() = Bani(kotlin.math.abs(valoare))

    /** this × numarator / numitor, rotunjit la cel mai apropiat ban (jumătățile se depărtează de zero). */
    fun ori(numarator: Long, numitor: Long): Bani {
        require(numitor > 0)
        return Bani(imparte(valoare, numarator, numitor))
    }
    fun procent(p: Long) = ori(p, 100)
    fun procent(p: Int) = ori(p.toLong(), 100)
    /** Rotunjire la leu: 50 de bani și peste în sus. */
    val rotunjitLaLeu get() = Bani(imparte(valoare, 1, 100) * 100)

    /** Format românesc: 1.234,50 */
    val text: String get() {
        val m = kotlin.math.abs(valoare)
        val intreg = (m / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (valoare < 0) "-" else "") + intreg + "," + (m % 100).toString().padStart(2, '0')
    }
    /** Fără zecimale. */
    val lei: String get() = rotunjitLaLeu.text.dropLast(3)

    companion object {
        val zero = Bani(0)
        fun lei(l: Long) = Bani(l * 100)

        private fun imparte(a: Long, n: Long, d: Long): Long {
            val produs = BigInteger.valueOf(a).multiply(BigInteger.valueOf(n))
            val (cat, rest) = produs.abs().divideAndRemainder(BigInteger.valueOf(d))
            val r = if (rest.shiftLeft(1) >= BigInteger.valueOf(d)) cat + BigInteger.ONE else cat
            return (if (produs.signum() < 0) r.negate() else r).toLong()
        }

        /** Citește sume scrise de mână sau de pe bon: 1.234,50 / 1234.5 / 280. */
        fun citeste(text: String): Bani? {
            val t = text.filterNot { it.isWhitespace() }
            if (t.isEmpty() || !t.all { it in '0'..'9' || it == ',' || it == '.' }) return null
            var intreg = t
            var zecimale = ""
            val i = t.indexOfLast { it == ',' || it == '.' }
            if (i >= 0) {
                val dupa = t.substring(i + 1)
                // Trei cifre după un punct înseamnă mii: 1.234
                if (dupa.length <= 2 || t[i] == ',') { intreg = t.substring(0, i); zecimale = dupa }
            }
            if (zecimale.length > 2) return null
            val grupe = intreg.split(',', '.')
            if (grupe[0].isEmpty()) return null
            if (grupe.size > 1 && (grupe[0].length > 3 || grupe.drop(1).any { it.length != 3 })) return null
            val lei = grupe.joinToString("").toLongOrNull() ?: return null
            if (lei >= 1_000_000_000) return null
            return Bani(lei * 100 + zecimale.padEnd(2, '0').toLong())
        }
    }
}

fun Iterable<Bani>.total() = fold(Bani.zero) { a, b -> a + b }
inline fun <T> Iterable<T>.totalDe(f: (T) -> Bani) = fold(Bani.zero) { a, b -> a + f(b) }
