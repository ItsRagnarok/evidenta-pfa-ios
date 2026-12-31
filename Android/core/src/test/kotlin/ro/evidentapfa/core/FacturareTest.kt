package ro.evidentapfa.core

import kotlinx.serialization.json.*
import kotlin.test.*

/** Aceleași cazuri sunt verificate și în Swift, în FacturareTests. */
class FacturareTest {
    private val document = """{"id":"d-1","tip":"factura","serie":"TC","numar":"0014","document":"TC 0014","emisa":"2026-12-10","scadenta":"2026-12-20","client":"Studio Nord SRL","total":283750,"moneda":"RON","rest":83750,"stare":"intarziata","trimisa":{"la":1798648785,"catre":"a@exemplu.ro"},"continut":{"furnizor":{"denumire":"Marin Ana PFA","cui":"12345674"},"client":{"nume":"Studio Nord SRL","cui":"RO10000008","oras":"Cluj-Napoca","tara":"RO"},"linii":[{"nume":"Creare site","um":"serv","cant":1000,"pret":240000,"valoare":240000},{"nume":"Fotografii","um":"buc","cant":12500,"pret":3500,"valoare":43750}],"total":283750,"moneda":"RON","temei":"x","mentiuni":"","stil":{"model":"clasic"}},"incasari":[{"data":"2026-12-15","suma":200000,"tip":"Ordin de plata","document":"Banca"}],"stornata":null,"facturata":null,"lipsaXml":null}"""
    @Test fun cantitatile() {
        for ((t, m) in listOf("1" to 1000L, "1,5" to 1500L, "12.25" to 12250L, "0,001" to 1L, "1000" to 1_000_000L)) assertEquals(m, Cantitate.citeste(t), t)
        for (t in listOf("", "0", "a", "1,2345", "-1", ",5", "1,2,3", "12345678")) assertNull(Cantitate.citeste(t), t)
        for ((m, t) in listOf(1000L to "1", 1500L to "1,5", 1_234_050L to "1.234,05", -2000L to "-2", 0L to "0")) assertEquals(t, Cantitate.text(m))
    }
    @Test fun valorileCaPeServer() {
        for ((c, p, v) in listOf(Triple(12_500L, 3_500L, 43_750L), Triple(333L, 100L, 33L), Triple(335L, 100L, 34L), Triple(-335L, 100L, -34L), Triple(1L, 1L, 0L), Triple(10_000_000_000L, 99_999_999L, 999_999_990_000_000L))) assertEquals(Bani(v), LinieFactura("x", "buc", c, p).suma)
    }
    @Test fun documentulEmis() {
        val (f, d) = DetaliiFactura.dinJson(document)
        assertEquals("2.837,50 lei", f.suma); assertEquals("Întârzie 3 zile", f.eticheta(Zi(2026, 12, 23))); assertEquals("Întârzie o zi", f.eticheta(Zi(2026, 12, 21))); assertEquals("Factură", f.numeTip); assertEquals(Bani(283_750), d.continut.linii.totalFactura()); assertEquals("CUI RO10000008, Cluj-Napoca", d.continut.client.detaliu); assertEquals(200_000, d.incasari[0].suma); assertNull(d.stornata)
    }
    @Test fun documentulNou() {
        val n = DocumentNou("factura", ParteFactura(nume = "Studio Nord SRL", cui = "RO10000008", adresa = "Str. 1", oras = "Cluj-Napoca", judet = "CJ"), listOf(LinieFactura("Site", "serv", 1500, 200)), Zi(2026, 12, 23), Zi(2027, 1, 2), "TC", curs = "5,0123", cheie = "cheie-1")
        assertNull(n.lipsa); val j = Json.parseToJsonElement(n.json()).jsonObject; assertEquals("2027-01-02", j.getValue("scadenta").jsonPrimitive.content); assertEquals(5.0123, j.getValue("curs").jsonPrimitive.double); assertEquals(1500, j.getValue("linii").jsonArray[0].jsonObject.getValue("cant").jsonPrimitive.long); assertEquals("cheie-1", j.getValue("cheie").jsonPrimitive.content)
        for ((x, m) in listOf(n.copy(client = ParteFactura()) to "numele", n.copy(client = n.client.copy(cui = "10000009")) to "CUI", n.copy(client = n.client.copy(oras = " ")) to "adresa clientului", n.copy(client = n.client.copy(judet = "B", oras = "București")) to "sectorul", n.copy(linii = emptyList()) to "cel puțin", n.copy(linii = listOf(LinieFactura(" ", "", 1000, 1))) to "ce vinzi", n.copy(linii = listOf(LinieFactura("a", "", 1000, 0))) to "prețul", n.copy(scadenta = Zi(2026, 12, 1)) to "înaintea")) assertTrue(m in x.lipsa!!, m)
        assertNull(n.copy(client = ParteFactura(nume = "Ion", cui = "1900101410011", adresa = "Str. 1", oras = "Sector 1", judet = "B")).lipsa); assertNull(n.copy(client = ParteFactura(nume = "GmbH", cui = "DE123456789", tara = "DE")).lipsa)
    }
    @Test fun adresaPentruAnaf() {
        for ((j, o, a, bun) in listOf(Caz("B", "Sector 3", "Str. 1", true), Caz("B", "Sectorul 3", "Str. 1", true), Caz("B", "București 030167", "Str. 1", false), Caz("B", "București", "Str. 1, Sector 4", true), Caz("B", "București", "Str. 14", false), Caz("Caras Severin", "Resita", "Str. 2", false), Caz("CS", "Reșița", "Str. 2", true), Caz("", "Cluj", "Str. 1", false))) assertEquals(bun, ParteFactura(nume = "X", adresa = a, oras = o, judet = j).lipsaAdresei == null, "$j, $o, $a")
        assertNull(ParteFactura(nume = "X", tara = "DE").lipsaAdresei); assertEquals("", ParteFactura(judet = "Caras Severin").cuJudetBun().judet); assertEquals("CJ", ParteFactura(judet = "CJ").cuJudetBun().judet); assertEquals("Bayern", ParteFactura(tara = "DE", judet = "Bayern").cuJudetBun().judet)
    }
    private data class Caz(val j: String, val o: String, val a: String, val bun: Boolean)
    @Test fun drumulSpreAnaf() {
        fun cu(stare: String, spv: String, anaf: String, eroare: String = "null") = DetaliiFactura.dinJson(document.replace("\"stare\":\"intarziata\"", "\"stare\":\"$stare\",\"spv\":$spv,\"anaf\":$anaf,\"anafEroare\":$eroare")).first
        val azi = Zi(2026, 12, 23)
        assertEquals("De încărcat la ANAF", cu("neplatita", "false", "null").eticheta(azi)); assertNull(cu("neplatita", "true", "\"ok\"").eticheta(azi)); assertNull(cu("neplatita", "null", "null").eticheta(azi)); assertEquals("Respinsă de ANAF", cu("emisa", "false", "\"nok\"").eticheta(azi)); assertEquals("În lucru la ANAF", cu("neplatita", "false", "\"nesigur\"").eticheta(azi)); assertEquals("Încasată", cu("platita", "false", "null").eticheta(azi))
        assertEquals("ANAF a respins-o, deci nu e în e-Factura. Lipsește strada. Dacă greșeala e în factură, storneaz-o și fă alta; altfel, trimite-o din nou.", cu("neplatita", "false", "\"nok\"", "\"Lipsește strada.\"").explicatieAnaf); assertEquals("Pleacă singură în câteva minute.", cu("neplatita", "false", "\"detrimis\"").explicatieAnaf)
        assertEquals("ANAF e aglomerat.", cu("neplatita", "false", "\"detrimis\"", "\"ANAF e aglomerat.\"").explicatieAnaf); assertEquals("Alt CUI.", cu("neplatita", "false", "null", "\"Alt CUI.\"").explicatieAnaf); assertFalse(cu("neplatita", "false", "\"nesigur\"").sePoateBifa); val m = cu("neplatita", "false", "\"nesigur\"", "null,\"anafManual\":true"); assertTrue(m.sePoateBifa); assertTrue(m.explicatieAnaf!!.startsWith("ANAF nu ne-a spus")); assertFalse(cu("neplatita", "true", "\"ok\"").sePoateBifa)
        for ((a, da) in listOf("null" to true, "\"nok\"" to true, "\"detrimis\"" to true, "\"trimite\"" to false, "\"prelucrare\"" to false, "\"nesigur\"" to false)) assertEquals(da, cu("neplatita", "false", a).sePoateTrimite, a); assertFalse(cu("neplatita", "true", "\"ok\"").sePoateTrimite); assertFalse(cu("neplatita", "null", "null").sePoateTrimite)
    }
    @Test fun setarile() {
        val s = Facturare.dinJson("""{"gata":true,"emitent":{"denumire":"Marin Ana PFA","cui":"12345674","adresa":"Str. 1","oras":"Oradea","judet":"BH"},"model":"modern","culoare":"#0f766e","mentiuni":"","scadentaZile":15,"stoc":true,"um":"buc","sigla":null,"serii":[{"serie":"TC","tip":"factura","urmator":15,"cifre":4,"implicita":true,"inchisa":false,"text":"TC 0015"},{"serie":"V","tip":"factura","urmator":1,"cifre":4,"implicita":false,"inchisa":true,"text":"V 0001"}],"modele":[{"cheie":"clasic","nume":"Clasic"}],"culori":["#2337e0"],"judete":{"BH":"Bihor"},"trimite":true}""")
        assertFalse(s.anaf.disponibil); assertTrue(s.trimiteSPV); assertEquals(Zi(2026, 1, 1), s.ziua(Zi(2026, 1, 1))); assertEquals(Zi(2026, 12, 31), s.copy(azi = "2026-12-31").ziua(Zi(2026, 12, 30))); assertNull(s.lipsa); assertEquals(listOf("TC 0015"), s.seriiDe("factura").map { it.text }); assertTrue(s.seriiDe("chitanta").isEmpty()); assertNotNull(s.copy(emitent = s.emitent.copy(cui = "1")).lipsa); assertEquals("Marin Ana PFA", Json.parseToJsonElement(s.json()).jsonObject.getValue("emitent").jsonObject.getValue("denumire").jsonPrimitive.content)
    }
}
