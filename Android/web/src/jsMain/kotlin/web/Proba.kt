package web

import kotlinx.serialization.json.*
import ro.evidentapfa.core.*

/** Pentru teste: aceleași rezultate ca în comparatie.json, calculate de motorul din browser. */
@JsExport fun probaMotor(json: String, an: Int): String {
    val e = Evidenta.dinJson(json)
    val s = e.situatie(an)
    return buildJsonObject {
        put("net", s.venitNet.valoare); put("nescazute", s.platiNescazute.valoare)
        e.taxe(an)?.let { t -> putJsonArray("taxe") { listOf(t.cas, t.cass, t.diferentaCASS, t.pierdereFolosita, t.venitImpozabil, t.impozit, t.total).forEach { add(it.valoare) } } }
        putJsonArray("termene") { e.termene(an).map { it.cheie }.sorted().forEach { add(it) } }
        put("csv", e.registru.csv(an, 6))
        putJsonArray("fiscal") { e.randuriEvidentaFiscala(an).forEach { add("${it.text}=${it.valoare.valoare}") } }
        putJsonArray("fise") { e.termene(an).mapNotNull { e.fisaTVA(it, Zi(an, 12, 24)) }.forEach { f -> add(f.antet + "\n" + f.rezumat { n -> n } + "\n" + f.cartele.flatMap { c -> c.mesaje.map { it.text } }.joinToString("\n")) } }
        put("laFel", Evidenta.dinJson(e.json()) == e)
    }.toString()
}
