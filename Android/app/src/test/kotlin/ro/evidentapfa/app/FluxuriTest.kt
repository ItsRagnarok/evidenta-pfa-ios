package ro.evidentapfa.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File

/** Drumurile noi din designul aprobat, apăsate ca de om: butonul +, fișa din registru, factura din bancă, pașii bifați. */
@RunWith(RobolectricTestRunner::class)
class FluxuriTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val s = Macheta.server(); @After fun opreste() = s.opreste(); @Before fun desen() = Macheta.desenPDF()
    private fun porneste(e: Evidenta = Macheta.evidenta, dosar: File? = null): Depozit { val d = Depozit(e, Macheta.azi, dosar, null, Macheta.cont(s)).also { runBlocking { it.iaFacturare(); it.reiaProprii(); it.iaEmise("factura"); it.iaPrimite() } }
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); return d }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun nod(t: String) = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { r.onAllNodes(nod(t)).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes(nod(t)).onLast().performClick(); r.waitForIdle() }
    private fun deruleaza(t: String) { r.waitUntil("nu e în listă: $t", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isSuccess } }

    @Test fun butonulPlus() {
        porneste()
        for ((ce, unde) in listOf("Încasare" to "Încasare nouă", "Plată" to "Plată nouă", "Extras bancar" to "Alege fișierul", "Factură nouă" to "Nume sau CUI")) {
            apasa("Adaugă"); astept("Ce adaugi?"); assertTrue(are("Fotografiază un bon")); apasa(ce); astept(unde); assertFalse("foaia se închide", are("Ce adaugi?")); apasa("Înapoi"); astept("Cine îți e dator")
        }
        // Barele de jos sunt file adevărate pentru TalkBack.
        r.onNode(hasText("Acasă") and hasClickAction()).assertIsSelected(); apasa("Taxe"); r.onNode(hasText("Taxe") and hasClickAction()).assertIsSelected()
    }
    @Test fun fisaDinRegistru() {
        val ctx = ContextFals("fisa"); val d = porneste(dosar = ctx.filesDir); apasa("Registru"); deruleaza("Hârtie Exact SRL"); apasa("Hârtie Exact SRL"); astept("Lipsește factura"); assertTrue(are("Fără ea, plata nu e cheltuială.")); assertTrue(are("Fotografiază")); assertTrue(are("Fișier")); assertTrue(are("Materiale și marfă"))
        val o = d.evidenta!!.registru.operatiuni.single { it.explicatie == "Hârtie Exact SRL" }
        r.runOnIdle { d.salveazaDocument(Macheta.PDF, o.id) }; r.waitForIdle(); assertFalse("cu documentul pus, avertismentul dispare", are("Lipsește factura")); assertTrue(are("Vezi documentul"))
        val n = d.evidenta!!.registru.operatiuni.size; apasa("Stornează"); astept("Stornezi operațiunea?"); apasa("Stornează"); assertEquals(n + 1, d.evidenta!!.registru.operatiuni.size); assertTrue(d.evidenta!!.registru.esteStornata(o.id)); assertFalse("fișa se închide", are("Vezi documentul"))
        // O lună închisă: se vede, dar nu se mai modifică.
        apasa("Luna precedentă"); apasa("Luna precedentă"); astept("lună închisă"); apasa("Chirie birou"); astept("Închisă, se stornează"); assertTrue(r.onAllNodes(nod("Modifică")).fetchSemanticsNodes().isEmpty()); assertTrue(r.onAllNodes(nod("Șterge")).fetchSemanticsNodes().isEmpty()); assertTrue(are("Stornează"))
    }
    @Test fun incasareaTreceSiPeFactura() {
        s.da("POST /facturi/incasare", "{}"); val d = porneste(); apasa("Adaugă"); apasa("Încasare"); r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("4.100,00"); apasa("Pare plata facturii AM 0038"); apasa("Salvează încasarea"); r.waitUntil(15_000) { s.cereri.any { it.ruta == "POST /facturi/incasare" } }
        val o = d.evidenta!!.registru.operatiuni.last(); assertEquals(Bani(410_000), o.suma); assertEquals("AM 0038", o.document); assertEquals("Atelier Brad SRL", o.explicatie); JSONObject(s.cereri.last { it.ruta == "POST /facturi/incasare" }.corp).let { assertEquals("0038", it.getString("numar")); assertEquals("AM", it.getString("serie")) }
    }
    /** Banii au venit prin bancă, fără factură. */
    private fun facturaDinBanca(): Depozit {
        val d = porneste(); apasa("Facturi"); apasa("Plăți"); deruleaza("Încasări fără factură"); apasa("Fă factura"); astept("Pentru încasarea de 2.500,00 lei"); assertTrue(are("Client Nou SRL"))
        for ((c, t) in listOf("Strada și numărul" to "Str. 2", "Localitatea" to "Oradea")) { val m = hasSetTextAction() and hasText(c); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m); r.onNode(m).performTextInput(t) }
        apasa("Județul"); apasa("Bihor"); deruleaza("Scrie ce facturezi"); r.onNode(hasText("Scrie ce facturezi") and hasClickAction()).performClick(); r.waitForIdle(); r.onAllNodes(hasSetTextAction() and hasText("Produs sau serviciu")).onLast().performTextInput("Avans proiect"); apasa("Gata")
        s.da("GET /facturi/f39", Macheta.intreg(38).replace("\"f38\"", "\"f39\"").replace("0038", "0039").replace("Atelier Brad SRL", "Client Nou SRL").replace("410000", "250000")); s.raspunsuri["POST /facturi"] = { 200 to Macheta.intreg(38).replace("\"f38\"", "\"f39\"").replace("0038", "0039").replace("Atelier Brad SRL", "Client Nou SRL").replace("410000", "250000") }
        return d
    }
    @Test fun facturaDinBancaMerge() {
        val d = facturaDinBanca(); s.da("POST /facturi/f39/incasare", Macheta.intreg(38)); val n = d.evidenta!!.registru.operatiuni.size; apasa("Emite"); astept("Emiți factura AM 0039?"); apasa("Emite"); astept("Factura AM 0039"); assertFalse(are("e emisă, dar")); assertNull(d.dupaEmitere)
        val j = JSONObject(s.cereri.single { it.ruta == "POST /facturi/f39/incasare" }.corp); assertEquals(250_000, j.getInt("suma")); assertEquals("2026-12-18", j.getString("data")); assertEquals(n, d.evidenta!!.registru.operatiuni.size); assertEquals("AM 0039", d.evidenta!!.registru.operatiuni.single { it.explicatie == "Client Nou SRL" }.document)
    }
    /** Factura a ieșit, dar plata nu s-a mai trecut pe ea: omul ajunge la factură și află, nu o emite a doua oară. */
    @Test fun facturaDinBancaPicaDupaEmitere() {
        val d = facturaDinBanca(); s.pica("POST /facturi/f39/incasare", 500, "Serverul s-a oprit."); apasa("Emite"); astept("Emiți factura AM 0039?"); apasa("Emite"); astept("AM 0039 e emisă, dar: Plata nu s-a trecut pe ea. Serverul s-a oprit."); apasa("Am înțeles"); astept("Unde a ajuns"); assertTrue(are("Factura AM 0039")); assertFalse("ecranul de emitere s-a închis", are("Total, fără TVA"))
        assertEquals(1, s.cereri.count { it.ruta == "POST /facturi" }); assertEquals("AM 0039", d.evidenta!!.registru.operatiuni.single { it.explicatie == "Client Nou SRL" }.document)
        apasa("Înapoi"); assertFalse("înapoi nu duce la ciornă", are("Total, fără TVA"))
    }
    /** Serverul refuză emiterea: nimic nu s-a emis, ciorna rămâne pe ecran și reîncercarea are aceeași cheie. */
    @Test fun emitereaRefuzata() {
        val d = facturaDinBanca(); s.pica("POST /facturi", 500, "Încearcă din nou."); repeat(2) { apasa("Emite"); astept("Emiți factura AM 0039?"); apasa("Emite"); astept("Încearcă din nou."); apasa("OK") }; assertTrue(are("Total, fără TVA"))
        val chei = s.cereri.filter { it.ruta == "POST /facturi" }.map { JSONObject(it.corp).getString("cheie") }; assertEquals(2, chei.size); assertEquals(1, chei.toSet().size); assertEquals("Extras 18.12", d.evidenta!!.registru.operatiuni.single { it.explicatie == "Client Nou SRL" }.document)
    }
    @Test fun pasiiBifati() {
        val d = porneste(); apasa("Taxe"); apasa("Termene"); r.onNode(hasText("D301, TVA", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); deruleaza("Fă-o de pe calculator"); astept("0 din 4"); val t = d.evidenta!!.termeneDeAratat(d.azi).first { it.fel == Termen.Fel.d301 }
        r.onAllNodes(isToggleable()).onFirst().performClick(); r.waitForIdle(); astept("1 din 4"); assertTrue(d.evidenta!!.pasGata("${t.cheie}#0")); assertFalse("un pas nu înseamnă că e gata", d.evidenta!!.esteGata(t))
        // Rămân bifați după ce evidența se scrie și se citește.
        assertEquals(d.evidenta, Evidenta.dinJson(d.evidenta!!.json())); apasa("Înapoi"); r.onNode(hasText("D301, TVA", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); deruleaza("Fă-o de pe calculator"); r.onAllNodes(isToggleable()).onFirst().assertIsOn().performClick(); r.waitForIdle(); astept("0 din 4"); assertFalse(d.evidenta!!.pasGata("${t.cheie}#0"))
        apasa("Am făcut tot"); assertTrue(d.evidenta!!.esteGata(t))
    }
}
