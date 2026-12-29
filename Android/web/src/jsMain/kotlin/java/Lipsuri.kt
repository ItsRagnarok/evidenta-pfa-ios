@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER", "NOTHING_TO_INLINE")
package ro.evidentapfa.core

import java.util.Locale

// Funcțiile din Java pe care Kotlin nu le are în browser, doar în forma folosită de motor.
internal fun String.uppercase(l: Locale) = uppercase()
internal fun String.format(l: Locale, vararg a: Any): String {
    var i = 0
    return Regex("%(?:0(\\d))?d").replace(this) { m -> a[i++].toString().padStart(m.groupValues[1].toIntOrNull() ?: 0, '0') }
}
internal fun <K> MutableMap<K, Int>.merge(k: K, v: Int, f: (Int, Int) -> Int): Int? { val n = this[k]?.let { f(it, v) } ?: v; this[k] = n; return n }
internal object Math { fun round(d: Double): Long = kotlin.math.floor(d + 0.5).toLong() }
