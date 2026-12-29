@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")
package java.math

private fun dinText(s: String): dynamic = js("BigInt(s)")
private fun inmulteste(a: dynamic, b: dynamic): dynamic = js("a * b")
private fun cat(a: dynamic, b: dynamic): dynamic = js("a / b")
private fun rest(a: dynamic, b: dynamic): dynamic = js("a % b")
private fun aduna(a: dynamic, b: dynamic): dynamic = js("a + b")
private fun minus(a: dynamic): dynamic = js("-a")
private fun mic(a: dynamic, b: dynamic): Boolean = js("a < b")
private fun text(a: dynamic): String = js("a.toString()")

/** Partea din BigInteger folosită de motor, peste BigInt din browser. */
class BigInteger private constructor(private val v: dynamic) : Comparable<BigInteger> {
    fun multiply(b: BigInteger) = BigInteger(inmulteste(v, b.v))
    fun divideAndRemainder(b: BigInteger) = arrayOf(BigInteger(cat(v, b.v)), BigInteger(rest(v, b.v)))
    fun shiftLeft(n: Int): BigInteger { var r: dynamic = v; repeat(n) { r = aduna(r, r) }; return BigInteger(r) }
    fun negate() = BigInteger(minus(v))
    fun signum() = compareTo(ZERO)
    fun abs() = if (signum() < 0) negate() else this
    fun toLong() = text(v).toLong()
    operator fun plus(b: BigInteger) = BigInteger(aduna(v, b.v))
    override fun compareTo(other: BigInteger) = if (mic(v, other.v)) -1 else if (mic(other.v, v)) 1 else 0
    companion object {
        fun valueOf(l: Long) = BigInteger(dinText(l.toString()))
        val ZERO = valueOf(0)
        val ONE = valueOf(1)
    }
}
