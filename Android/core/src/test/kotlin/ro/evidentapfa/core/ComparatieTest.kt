package ro.evidentapfa.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** Evidențe scrise de aplicația de iPhone, cu rezultatele ei. Android trebuie să dea aceleași sume, la ban. */
class ComparatieTest {
    private fun tva(e: Evidenta, an: Int, luna: Int): String { val d = e.declaratiaTVA(an, luna)
        return (d.randuri.map { r -> (r.casute(false) + r.casute(true) + r.casuteAlese).joinToString("|") { it.valoare } + "|${r.textTVA}" + "|${r.sectiuni}|${r.furnizor}|${e.mesajFurnizor(r) ?: "-"}" } +
            listOf("${d.dePlatit.valoare} ${d.minim?.valoare ?: -1} ${d.maxim?.valoare ?: -1} ${d.textSuma}", e.intrebareANAF(an, luna) ?: "-")).joinToString("\n")
    }
    @Test fun laFelCaPeIPhone() {
        val cazuri = Json.parseToJsonElement(javaClass.getResource("/comparatie.json")!!.readText()).jsonArray
        assertEquals(150, cazuri.size)
        cazuri.forEachIndexed { n, x ->
            val c = x.jsonObject
            fun lista(k: String) = c.getValue(k).jsonArray.map { it.jsonPrimitive.content }
            val e = Evidenta.dinJson(c.getValue("evidenta").toString())
            val an = c.getValue("an").jsonPrimitive.int
            val s = e.situatie(an)
            assertEquals(c.getValue("net").jsonPrimitive.long, s.venitNet.valoare, "net $n"); assertEquals(c.getValue("nescazute").jsonPrimitive.long, s.platiNescazute.valoare, "nescăzute $n")
            assertEquals(c["taxe"]?.jsonArray?.map { it.jsonPrimitive.long }, e.taxe(an)?.let { t -> listOf(t.cas, t.cass, t.diferentaCASS, t.pierdereFolosita, t.venitImpozabil, t.impozit, t.total).map { it.valoare } }, "taxe $n")
            assertEquals(lista("termene").sorted(), e.termene(an).map { it.cheie }.sorted(), "termene $n"); assertEquals(c.getValue("csv").jsonPrimitive.content, e.registru.csv(an, 6), "csv $n")
            assertEquals(lista("fiscal"), e.randuriEvidentaFiscala(an).map { "${it.text}=${it.valoare.valoare}" }, "fiscal $n")
            assertEquals(lista("tva"), (1..12).map { tva(e, an, it) }, "tva $n")
            assertEquals(lista("fise"), e.termene(an).mapNotNull { e.fisaTVA(it, Zi(an, 12, 24)) }.map { f -> f.antet + "\n" + f.rezumat { n -> n } + "\n" + f.cartele.flatMap { k -> k.mesaje.map { it.text } }.joinToString("\n") }, "fișe $n")
            // Ce scriem noi se citește la fel și are aceleași câmpuri obligatorii ca pe iPhone.
            assertEquals(e, Evidenta.dinJson(e.json())); assertTrue(Json.parseToJsonElement(e.json()).jsonObject.keys.containsAll(c.getValue("evidenta").jsonObject.keys))
            fun registru(x: JsonElement) = x.jsonObject.getValue("registru")
            assertEquals(registru(c.getValue("evidenta")), registru(Json.parseToJsonElement(e.json())), "registru $n")
        }
    }
}
