package web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.*
import org.w3c.dom.events.Event

/** Un element de pe ecran, descris ca date. La fiecare schimbare ecranul se descrie din nou și se modifică doar ce diferă. */
class Nod(val tip: String, val cheie: String?) {
    val atribute = linkedMapOf<String, String>()
    val ascultatori = linkedMapOf<String, (Event) -> Unit>()
    val copii = mutableListOf<Any>()
    var valoare: String? = null
    var bifat: Boolean? = null
    /** Rulează o dată, după ce elementul apare pe pagină. Un element străin își ține singur conținutul. */
    var aparut: ((HTMLElement) -> Unit)? = null
    var strain = false
    var el: Node? = null
}

/** Cuvintele cu cratimă care, rupte la capăt de rând, se citesc greșit. Doar la afișare: în email, în linkuri și la copiere rămâne cratima obișnuită. */
private val CU_CRATIMA = listOf("e-guvernare.ro", "deschide-l", "IBAN-ul")
private val String.nerupt get() = if ('-' !in this) this else CU_CRATIMA.fold(this) { s, x -> s.replace(x, x.replace('-', '\u2011')) }

/** „CUI-ul” rămâne pe un singur rând; în restul textelor nu e cazul. */
val String.faraRupere get() = replace("CUI-ul", "CUI\u2011ul")

@DslMarker annotation class Descriere
@Descriere class Fel(val nod: Nod) {
    operator fun String.unaryPlus() { nod.copii += nerupt }
    fun e(tip: String, clasa: String? = null, vararg a: Pair<String, String?>, cheie: String? = null, f: Fel.() -> Unit = {}): Nod {
        val n = Nod(tip, cheie)
        if (clasa != null) n.atribute["class"] = clasa
        for ((k, v) in a) if (v != null) n.atribute[k] = v
        Fel(n).f()
        nod.copii += n
        return n
    }
    fun div(clasa: String? = null, vararg a: Pair<String, String?>, cheie: String? = null, f: Fel.() -> Unit = {}) = e("div", clasa, *a, cheie = cheie, f = f)
    fun t(tip: String, clasa: String?, text: String) = e(tip, clasa) { +text }
    fun la(eveniment: String, f: (Event) -> Unit) { nod.ascultatori[eveniment] = f }
    fun apasa(f: () -> Unit) = la("click") { f() }
    fun simbol(nume: String, clasa: String = "s") = e("svg", clasa, "viewBox" to "0 0 24 24", "aria-hidden" to "true") { e("path", null, "d" to simboluri.getValue(nume)) }
}

private const val SVG = "http://www.w3.org/2000/svg"
fun elementDin(n: Nod): Element = creeaza(n, false)
private fun creeaza(n: Nod, svg: Boolean): Element {
    val s = svg || n.tip == "svg"
    val el = if (s) document.createElementNS(SVG, n.tip) else document.createElement(n.tip)
    n.el = el
    for ((k, v) in n.atribute) el.setAttribute(k, v)
    for (k in n.ascultatori.keys) asculta(el, k)
    if (!n.strain) for (c in n.copii) el.appendChild(if (c is Nod) creeaza(c, s) else document.createTextNode(c as String))
    n.valoare?.let { el.asDynamic().value = it }
    n.bifat?.let { el.asDynamic().checked = it }
    el.asDynamic().nod = n
    n.aparut?.let { f -> deRulat += { f(el as HTMLElement) } }
    return el
}
private val deRulat = mutableListOf<() -> Unit>()
private fun asculta(el: Element, k: String) = el.addEventListener(k, { ev ->
    (el.asDynamic().nod as Nod).ascultatori[k]?.let { f -> f(ev); deseneaza() }
})
private fun potriveste(el: Element, v: Nod, n: Nod) {
    n.el = el
    for (k in v.atribute.keys) if (k !in n.atribute) el.removeAttribute(k)
    for ((k, x) in n.atribute) if (v.atribute[k] != x) el.setAttribute(k, x)
    for (k in n.ascultatori.keys) if (k !in v.ascultatori) asculta(el, k)
    el.asDynamic().nod = n
    if (n.strain) return
    for (i in 0 until maxOf(v.copii.size, n.copii.size)) {
        val a = v.copii.getOrNull(i)
        val b = n.copii.getOrNull(i)
        val copil = el.childNodes.item(minOf(i, n.copii.size))
        when {
            b == null -> el.removeChild(copil!!)
            a == null -> el.appendChild(if (b is Nod) creeaza(b, el.namespaceURI == SVG) else document.createTextNode(b as String))
            a is Nod && b is Nod && a.tip == b.tip && a.cheie == b.cheie && a.strain == b.strain -> potriveste(copil as Element, a, b)
            a is String && b is String -> if (a != b) copil!!.nodeValue = b
            else -> el.replaceChild(if (b is Nod) creeaza(b, el.namespaceURI == SVG) else document.createTextNode(b as String), copil!!)
        }
    }
    n.valoare?.let { if (el.asDynamic().value != it) el.asDynamic().value = it }
    n.bifat?.let { if (el.asDynamic().checked != it) el.asDynamic().checked = it }
}

private var vechi: Nod? = null
private var cerut = false
/** Redesenează o singură dată, după toate schimbările din același moment. */
fun deseneaza() {
    if (cerut) return
    cerut = true
    window.asDynamic().queueMicrotask {
        cerut = false
        val r = document.getElementById("app")!!
        val n = Nod("div", null).also { it.atribute["id"] = "app"; Fel(it).pagina() }
        val v = vechi
        vechi = n
        potriveste(r, v ?: Nod("div", null), n)
        while (deRulat.isNotEmpty()) deRulat.removeAt(0)()
        Unit
    }
}
