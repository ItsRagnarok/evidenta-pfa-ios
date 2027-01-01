package ro.evidentapfa.core

import kotlinx.serialization.json.Json
import kotlin.test.*

/** Aceleași cazuri sunt verificate și în Swift, în FacturiOblioTests. */
class FacturiOblioTest {
    private val azi = Zi(2026, 12, 30)
    private val gol = Evidenta(nume = "Ana Marin", profil = Profil(Forma.pfa, Regim.real))
    private fun lei(l: Long) = Bani.lei(l)
    private val NELEGAT = """{"text":"Neconfigurat","sent":false,"code":-1}"""
    private fun f(id: Int, client: String, total: String, collects: String = "[]", emisa: String = "2026-12-01", scadenta: String = "2026-12-18", moneda: String = "RON", spv: String = NELEGAT) =
        """{"id":"$id","draft":"0","canceled":"0","seriesName":"AM","number":"00$id","currency":"$moneda","issueDate":"$emisa","dueDate":"$scadenta","total":"$total","link":"https://www.oblio.eu/f/$id","einvoiceStatus":$spv,"client":{"name":"$client"},"collects":$collects}"""
    private fun c(d: String, v: String) = """[{"issueDate":"$d","type":"Ordin de plata","number":"1","value":$v}]"""
    private fun citeste(vararg x: String) = FacturaOblio.lista("""{"data":[${x.joinToString(",")}]}""")
    private fun deIncasat(x: List<FacturaOblio>, e: Evidenta = gol) = FacturaDeIncasat.gaseste(x, e.registru)
    private fun l(d: Zi, s: Long, p: String, t: String = "") = LinieExtras(d, Bani(s), "RON", p, t, "R${d.zi}")

    @Test fun produseleDinOblio() {
        val p = RaspunsuriOblio.produse("""{"data":[{"name":"Montare","code":"M1","measuringUnit":"ora","price":"119.00","currency":"RON"},{"name":"Birou","measuringUnit":"","stock":[{"quantity":2,"price":200.5,"currency":"RON"}]},{"name":"Extern","price":"50","currency":"EUR"},{"name":"Gol"},{"name":" "}]}""")
        assertEquals(listOf("Montare ora 11900 M1", "Birou buc 20050 ", "Extern buc 0 ", "Gol buc 0 "), p.map { "${it.nume} ${it.um} ${it.pret} ${it.cod}" })
        val b = MutareOblio.bucati(List(501) { ClientFactura("C$it") }, p, true); assertEquals(2, b.size); assertTrue("\"oblio\":false" in b[0]); assertTrue("\"oblio\":true" in b[1]); assertEquals(1, MutareOblio.bucati(emptyList(), emptyList(), true).size)
        assertEquals("Din Oblio: 21 de clienți și un produs", MutareOblio.spune(21, 1)); assertEquals("Totul din Oblio era deja aici", MutareOblio.spune(0, 0))
    }
    /** La început de an, încasările din decembrie marcate târziu se anunță și ele. */
    @Test fun aniiDinOblio() {
        assertEquals(2026..2027, ImportOblio.aniDeAnuntat(Zi(2027, 1, 1))); assertEquals(2027..2027, ImportOblio.aniDeAnuntat(Zi(2027, 5, 26))); assertEquals(2025..2027, ImportOblio.ani(Zi(2027, 1, 1)))
    }
    @Test fun deIncasat() {
        val x = deIncasat(citeste(f(14, "Studio Nord SRL", "5200.0000"), f(15, "Atelier Brad", "4000", c("2026-12-20", "1000.55"), scadenta = "2027-01-05"), f(16, "Platita", "100", c("2026-12-20", "100")),
            f(17, "Stornata", "900"), f(18, "Stornata", "-900.0000", emisa = "2026-12-05"), f(19, "Gmbh", "70", scadenta = "2026-12-29", moneda = "EUR")))
        assertEquals(listOf("AM 0014", "AM 0019", "AM 0015"), x.map { it.document }); assertEquals(listOf(lei(5200), lei(70), Bani(299_945)), x.map { it.rest })
        assertEquals(listOf(12, 1, 0), x.map { it.intarziere(azi) }); assertEquals(Bani(819_945), FacturaDeIncasat.totalLei(x)); assertNull(x[0].inSPV)
        assertEquals("Bună ziua,\n\nVă reamintesc de factura AM 0014 din 1 decembrie 2026, cu suma de plată de 5.200,00 lei, scadentă pe 18 decembrie 2026.\nO găsiți aici: https://www.oblio.eu/f/14\n\nDacă ați plătit-o deja, vă rog să ignorați mesajul.\n\nMulțumesc,\nAna Marin", x[0].mesaj("Ana Marin"))
        assertTrue("cu un rest de plată de 2.999,45 lei" in x[2].mesaj("A"))
        assertEquals(false, citeste(f(1, "a", "1", spv = """{"text":"Netrimisa","sent":false,"code":-1}"""))[0].inSPV); assertNull(FacturaOblio.linkBun("https://www.oblio.eu.rau.ro/x")); assertNull(FacturaOblio.linkBun("javascript:alert(1)"))
    }
    @Test fun potrivireCuBanca() {
        val x = deIncasat(citeste(f(14, "Studio Nord SRL", "5200"), f(15, "Atelier Brad", "4000"), f(16, "Casa Lemn", "4000"), f(7, "Alt Client", "300"), f(21, "Doi", "250"), f(22, "Doi", "250", emisa = "2026-12-02")))
        fun p(vararg l: LinieExtras) = ReguliExtras.propuneri(l.toList(), gol, x).map { it.factura?.document }
        val z = Zi(2026, 12, 20)
        assertEquals(listOf<String?>("AM 0014"), p(l(z, 520_000, "STUDIO NORD S.R.L.")))
        assertEquals(listOf<String?>("AM 0016"), p(l(z, 400_000, "Ion Pop", "plata factura AM 16"))); assertEquals(listOf<String?>("AM 0015"), p(l(z, 400_000, "Ion Pop", "CV AM0015")))
        for (g in listOf(l(z, 400_000, "Ion Pop", "plata"), l(z, 400_001, "Atelier Brad"), l(z, -400_000, "Atelier Brad"), l(z, 30_000, "Ion Pop", "chirie 7"), l(Zi(2026, 11, 20), 520_000, "Studio Nord"))) assertEquals(listOf(null), p(g))
        assertEquals(listOf<String?>("AM 007"), p(l(z, 30_000, "Ion Pop", "factura 7")))
        assertEquals(listOf<String?>(null, null), p(l(z, 25_000, "Doi SRL Impex"), l(Zi(2026, 12, 21), 25_000, "Doi Impex")))
    }
    @Test fun nuSeDubleaza() {
        val inainte = citeste(f(14, "Studio Nord SRL", "5200"), f(15, "Atelier Brad", "4000"))
        val p = ReguliExtras.propuneri(listOf(l(Zi(2026, 12, 20), 520_000, "Studio Nord"), l(Zi(2026, 12, 21), 400_000, "Necunoscut")), gol, deIncasat(inainte))
        assertEquals(listOf(true, false), p.map { it.seLeaga }); val e = gol.importaExtras(p).importaExtras(p)
        assertEquals(listOf("AM 0014", "Extras 12.2026"), e.registru.operatiuni.map { it.document }); assertEquals("Studio Nord SRL", e.registru.operatiuni[0].explicatie)
        assertEquals(listOf("cif=1&seriesName=AM&number=0014&collect[type]=Ordin de plata&collect[documentNumber]=R20&collect[value]=5200.00&collect[issueDate]=2026-12-20"), IncasareOblio.din(p).map { it.campuri("1").joinToString("&") { (a, b) -> "$a=$b" } })
        // Până se marchează în Oblio, factura spune că plata e deja în registru și nu se mai așteaptă.
        val d = deIncasat(inainte, e); assertEquals(listOf(lei(5200), null), d.map { it.dinRegistru?.suma }); assertEquals(lei(4000), FacturaDeIncasat.totalLei(d))
        // O plată doar parțială lasă restul de încasat.
        d.first().let { x -> val p = x.copy(dinRegistru = x.dinRegistru!!.copy(suma = lei(1200))); assertEquals(lei(4000), p.deLuat); assertEquals(lei(8000), FacturaDeIncasat.totalLei(listOf(p, d[1]))) }
        // După marcare, importul din Oblio o recunoaște; cea fără factură rămâne de verificat, nu nouă.
        val dupa = citeste(f(14, "Studio Nord SRL", "5200", c("2026-12-20", "5200")), f(15, "Atelier Brad", "4000", c("2026-12-21", "4000")))
        assertEquals(listOf(PropunereImport.Stare.importata, PropunereImport.Stare.posibilDublu), ImportOblio.din(dupa, e.registru, 2026, azi).propuneri.map { it.stare }); assertEquals(emptyList(), deIncasat(dupa, e))
        val i = IncasareOblio("AM", "0014", Zi(2026, 12, 20), lei(5200), Mod.banca, "")
        assertEquals(listOf("sePoate", "dejaMarcata", "lipsa", "platita"), listOf(inainte, dupa, emptyList(), citeste(f(14, "x", "5200", c("2026-12-19", "1")))).map { i.verifica(it).name })
    }
    /** Două rate egale în aceeași zi: cât factura are una singură, cealaltă e de trecut pe ea, nu de încasat încă o dată. */
    @Test fun douaRateEgale() {
        val z = Zi(2026, 12, 20); fun Evidenta.rata(sursa: String? = null) = incasare(z, "AM 0014", "X", lei(100), Mod.banca, sursa = sursa).first
        fun cu(n: Int, e: Evidenta) = deIncasat(citeste(f(14, "X", "300", List(n) { """{"issueDate":"2026-12-20","type":"Ordin de plata","number":"1","value":100}""" }.joinToString(",", "[", "]"))), e)[0]
        val e = gol.rata().rata()
        assertEquals(listOf(lei(100), lei(100), null), (0..2).map { cu(it, e).dinRegistru?.suma }); assertEquals(listOf(lei(200), lei(100), lei(100)), (0..2).map { cu(it, e).deLuat })
        assertEquals(2, e.registru.incasariLaFel("AM 0014", z, lei(100))); assertNull(cu(1, e.storneaza(1, Zi(2026, 12, 21), "x")).dinRegistru)
        // Cea adusă din Oblio e pe factură; cea scrisă de mână, la fel, încă nu.
        assertNotNull(cu(1, gol.rata("oblio:14:x").rata()).dinRegistru)
    }
    @Test fun facturaNoua() {
        val n = FacturaNoua(ClientFactura(" Studio Nord ", "RO12345674", nou = true), "Design, decembrie", Bani(500_050), Zi(2026, 12, 30), Zi(2027, 1, 14), "AM", "k1")
        assertNull(n.lipsa)
        assertEquals(Json.parseToJsonElement("""{"cif":"1","client":{"autocomplete":1,"cif":"RO12345674","name":"Studio Nord"},"currency":"RON","dueDate":"2027-01-14","idempotencyKey":"k1","issueDate":"2026-12-30","language":"RO","precision":2,"products":[{"measuringUnit":"buc","name":"Design, decembrie","price":5000.5,"productType":"Serviciu","quantity":1,"save":0,"vatIncluded":1}],"seriesName":"AM"}"""), Json.parseToJsonElement(n.json("1")))
        val x = citeste(f(9, "Studio Nord", "5000.5", emisa = "2026-12-30")); assertEquals("9", n.regasita(x, emptySet())?.id); assertNull(n.regasita(x, setOf("9")))
        assertEquals("CUI-ul nu este corect. Verifică cifrele.", n.copy(client = n.client.copy(cif = "RO12345675")).lipsa); assertEquals("Pentru o persoană fizică trebuie județul, localitatea și adresa.", n.copy(client = n.client.copy(cif = "")).lipsa)
        val v = n.copy(client = ClientFactura("Ion")); assertNull(v.lipsa); assertNotNull(v.copy(scadenta = Zi(2026, 12, 29)).lipsa); assertEquals("Scrie suma.", v.copy(suma = Bani.zero).lipsa)
        assertEquals(listOf("AM", "B"), RaspunsuriOblio.serii("""{"data":[{"type":"Proforma","name":"PR","default":true},{"type":"Factura","name":"B","next":"3","default":false},{"type":"Factura","name":"AM","next":"0017","default":true}]}""").map { it.nume })
        assertTrue(RaspunsuriOblio.spv("""{"data":{"text":"ok","sent":true,"code":0}}""").trimisa); assertFalse(RaspunsuriOblio.spv("""{"data":{"text":"Are erori","sent":true,"code":2}}""").trimisa)
        assertEquals("Seria AM nu exista", RaspunsuriOblio.motiv("""{"statusMessage":"Seria <b>AM</b>  nu exista"}""")); assertNull(RaspunsuriOblio.motiv("<html>"))
    }
}
