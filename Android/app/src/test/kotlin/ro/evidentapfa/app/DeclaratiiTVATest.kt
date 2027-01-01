package ro.evidentapfa.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import ro.evidentapfa.core.*

/** D301 și D390: ce se ține minte din factură la adăugare și ce vede omul când declară. Nicio cerere nu iese din calculator. */
@RunWith(RobolectricTestRunner::class)
class DeclaratiiTVATest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val s = Macheta.server(); private val ia = ClientBNR.ia; private val bucati = CititorBon.bucati
    private var cursuri: (String) -> String? = { null }
    @Before fun fals() { ClientBNR.ia = { cursuri(it) } }
    @After fun opreste() { s.opreste(); ClientBNR.ia = ia; CititorBon.bucati = bucati }
    private fun porneste(e: Evidenta = Macheta.evidenta): Depozit { val d = Depozit(e, Macheta.azi, null, null, Macheta.cont(s)); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); return d }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun deruleaza(t: String) { r.waitUntil("nu e în listă: $t", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isSuccess }; r.waitForIdle() }
    private fun nuE(t: String) = assertTrue("nu trebuia să apară: $t", runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isFailure)
    private fun apasa(t: String) { val n = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled(); r.waitUntil("nu se poate apăsa: $t", 15_000) { r.onAllNodes(n).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes(n).onLast().performClick(); r.waitForIdle() }
    private fun atinge(t: String) { r.waitUntil("nu e în listă: $t", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t) and hasClickAction()) }.isSuccess }; apasa(t) }
    private fun camp(t: String) = hasSetTextAction() and hasText(t, substring = true)
    private fun scrie(c: String, t: String) { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(camp(c)); r.onNode(camp(c)).performTextReplacement(t); r.waitForIdle() }
    private val copiat get() = (r.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!.getItemAt(0).text.toString()
    private fun pornit(): Intent = shadowOf(r.activity.application).nextStartedActivity
    private fun strain(d: Depozit, doc: String) = d.evidenta!!.registru.operatiuni.single { it.document == doc }

    /** O factură din Irlanda, cum o vede cititorul de text. */
    private val factura = listOf("Exemplu Ireland, Limited", "IE VAT IE1234567AB", "Invoice number AB12CD34-0007", "Date of issue December 16, 2026", "Subtotal €100.00", "Total excluding tax €100.00", "VAT - Romania (21% on €100.00) €21.00", "Total €121.00", "Amount due €121.00")
    private fun BNR(u: String) = if ("years" in u) """<Body><Cube date="2026-12-15"><Rate currency="EUR">5.1000</Rate></Cube><Cube date="2026-12-16"><Rate currency="EUR">5.2000</Rate></Cube></Body>""" else null
    private fun cuFactura(l: List<String> = factura): Depozit { CititorBon.bucati = { _, _ -> l.mapIndexed { i, t -> Fragment(t, .1, i * .05, .02) } }; val d = porneste(); r.runOnIdle { d.primit = Macheta.PDF }; astept("Plată nouă"); astept("Bon citit"); return d }

    @Test fun facturaCititaTineMinteValutaSiTVAul() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("TVA pe factură, EUR"); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("21,00"); assertTrue(are("Dacă scrie VAT sau Tax pe factură. Altfel lasă gol.")); deruleaza("cursul BNR din 15 dec, înseamnă 617,10 lei"); nuE("nu seamănă"); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals(Bani(61_710), o.suma); assertEquals("cursul dinaintea zilei facturii, nu cel din ziua ei", Valuta(Bani(12_100), "EUR", 51_000), o.valuta); assertEquals(Bani(10_710), o.tvaFactura); assertEquals(Origine.ue, o.origine)
    }
    @Test fun sumaLuataDeBancaNuSchimbaFactura() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("înseamnă 617,10 lei"); scrie("Suma, lei", "630,00"); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals(Bani(63_000), o.suma); assertEquals(Valuta(Bani(12_100), "EUR", 51_000), o.valuta); assertEquals(Bani(10_934), o.tvaFactura); assertEquals(Bani(10_000), d.evidenta!!.declaratiaTVA(2026, 12).randuri.single { it.document == o.document }.faraTVA!!.suma)
    }
    /** Totalul a fost citit greșit sau s-a plătit altceva: valuta nu mai e de încredere, iar omul află. */
    @Test fun sumaPreaDiferitaLasaValutaDeoparte() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("înseamnă 617,10 lei"); scrie("Suma, lei", "1.234,00"); deruleaza("Suma în lei nu seamănă cu cea de pe factură"); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertNull(o.valuta); assertEquals(Bani(10_710), o.tvaFactura)
    }
    @Test fun faraCursRamaneSumaInLei() {
        val d = cuFactura(); deruleaza("Nu am putut lua cursul BNR"); scrie("Suma, lei", "605,00"); apasa("Salvează plata"); val o = strain(d, "AB12CD34-0007"); assertNull(o.valuta); assertEquals(Bani(10_500), o.tvaFactura)
    }
    @Test fun furnizorulDinRomaniaNuAreRandulNou() {
        val d = cuFactura(listOf("Hârtie Exact SRL", "CIF RO1590082", "Factura nr. HX 55", "Data facturii 12.12.2026", "TVA 21% 21,00", "Total de plata 121,00 lei")); deruleaza("Furnizor din"); nuE("TVA pe factură"); apasa("Salvează plata"); strain(d, "HX 55").let { assertNull(it.tvaFactura); assertNull(it.valuta) }
    }
    @Test fun plataVecheSeCorecteaza() {
        val d = porneste(); fun modifica(doc: String) { r.runOnIdle { d.arata(strain(d, doc)) }; apasa("Registru"); apasa("Modifică"); deruleaza("TVA pe factură") }
        modifica("IE 77120"); scrie("TVA pe factură, lei", "400"); apasa("Salvează"); astept("TVA-ul de pe factură trebuie să fie mai mic decât suma plătită."); apasa("OK"); scrie("TVA pe factură, lei", "65,95"); apasa("Salvează"); astept("Registru"); assertEquals(Bani(6_595), strain(d, "IE 77120").tvaFactura)
        modifica("IE 77120"); r.onNode(camp("TVA pe factură, lei")).assertTextContains("65,95"); scrie("TVA pe factură, lei", ""); apasa("Salvează"); astept("Registru"); assertNull(strain(d, "IE 77120").tvaFactura)
    }
    @Test fun modificareaPastreazaFactura() {
        val d = porneste(Macheta.cuStraini); val o = strain(d, "INV-2026-000118"); r.runOnIdle { d.arata(o) }; apasa("Registru"); apasa("Modifică"); deruleaza("TVA pe factură, EUR"); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("21,00"); deruleaza("Pe factură sunt 121,00 EUR, la cursul BNR 5,1000."); scrie("Număr", "INV-9"); apasa("Salvează"); astept("Registru")
        assertEquals(o.copy(document = "INV-9"), d.evidenta!!.registru.cu(o.id))
    }

    private fun declaratie(d: Depozit, t: String) { apasa("Taxe"); atinge("Termene"); deruleaza(t); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick(); r.waitForIdle() }
    private val D301 = "D301, TVA pentru servicii externe"
    @Test fun d301DinvaloriInCasute() {
        val d = porneste(Macheta.cuStraini); declaratie(d, D301); val x = d.evidenta!!.declaratiaTVA(2026, 12); assertTrue(x.areTVA); astept(x.textSuma); assertTrue(are("până pe 25 ianuarie")); assertTrue(are("TVA pentru ce ai cumpărat din străinătate.")); assertTrue(are("Suma exactă o întrebi la ANAF."))
        deruleaza("INV-2026-000118. Secțiunea 4 și 4.1"); deruleaza("US-7731. Secțiunea 4"); nuE("Curs valutar"); atinge("Exemplu Ireland, Limited"); deruleaza("Plătești o singură dată.")
        for ((n, v) in listOf("Număr document" to "INV-2026-000118", "Data document" to "16/12/2026", "Valoare în valută" to "121,00", "Tip valută" to "EUR", "Curs valutar" to "5,1000", "Bază de impozitare" to "617", "TVA datorat" to "129,57")) { deruleaza(n); r.onNode(hasText(n) and hasClickAction()).performClick(); r.waitForIdle(); assertEquals(n, v, copiat) }
        atinge("Fără TVA-ul ei"); deruleaza("Bază de impozitare"); r.onNode(hasText("Bază de impozitare") and hasClickAction()).performClick(); assertEquals("510", copiat)
    }
    @Test fun d301Ajutoarele() {
        val d = porneste(Macheta.cuStraini); declaratie(d, D301); atinge("Factura are deja TVA"); atinge("Copiază întrebarea pentru ANAF"); assertEquals(d.evidenta!!.intrebareANAF(2026, 12), copiat); deruleaza("Copiat")
        val m = "Copiază mesajul pentru Nor Albastru Inc., US-7731"; atinge(m); assertTrue(copiat, copiat.startsWith("Hello,") && "US-7731" in copiat)
        shadowOf(r.activity.application).clearNextStartedActivities(); atinge("Nu ai cod special de TVA?"); deruleaza("bifează căsuța 3"); atinge("Formularul 700"); assertEquals("${s.adresa}/formular/700", pornit().dataString); atinge("Formularul 301"); assertEquals("${s.adresa}/formular/301", pornit().dataString)
        atinge("Trimite-mi pe email"); @Suppress("DEPRECATION") val i = pornit().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!; assertEquals("Formularul 301, decembrie 2026", i.getStringExtra(Intent.EXTRA_SUBJECT)); assertArrayEquals(arrayOf("ana@exemplu.ro"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
        val t = i.getStringExtra(Intent.EXTRA_TEXT)!!; for (x in listOf("De plătit între", "până pe 25 ianuarie 2027", "INV-2026-000118. Secțiunea 4 și 4.1", "Curs valutar: 4,5012", "Fără TVA-ul furnizorului:", "Bază de impozitare: 510", "1. Fă-o de pe calculator.", "${s.adresa}/formular/301", "${s.adresa}/formular/700", "https://www.e-guvernare.ro")) assertTrue("lipsește: $x\n$t", x in t); assertFalse("din aplicație" in t)
    }
    /** Fără furnizori din UE și fără TVA pe factură, cartelele în plus nu apar. */
    @Test fun d301DoarCeTrebuie() {
        val e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 12, 20), "US-1", "Nor Albastru Inc.", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.afaraUE).first
        val d = porneste(e); declaratie(d, D301); astept("92,40 lei"); deruleaza("Tip valută"); assertTrue("o singură factură e deja deschisă", are("RON")); for (x in listOf("Factura are deja TVA", "Nu ai cod special", "Suma exactă", "4.1", "Fără TVA-ul ei", "Nu e clar")) nuE(x)
    }
    @Test fun d390AdunaPeFurnizor() {
        val e = Macheta.cuStraini.plata(Zi(2026, 12, 22), "INV-2026-000140", "Exemplu Ireland, Limited", Bani(5_100), Mod.banca, Categorie.software, origine = Origine.ue, valuta = Valuta(Bani(1_000), "EUR", 51_000)).first
        val d = porneste(e); declaratie(d, "D390, achiziții din UE"); astept("Nu plătești nimic"); nuE("Nor Albastru Inc."); deruleaza("2 facturi"); atinge("Exemplu Ireland, Limited"); deruleaza("Codul de TVA al furnizorului"); assertTrue(are("de pe factură")); deruleaza("Bază de impozitare"); r.onNode(hasText("Bază de impozitare") and hasClickAction()).performClick(); assertEquals("668", copiat)
        atinge("Fără TVA-ul ei"); deruleaza("Bază de impozitare"); r.onNode(hasText("Bază de impozitare") and hasClickAction()).performClick(); assertEquals("561", copiat); nuE("Factura are deja TVA"); atinge("Nu ai cod special de TVA?"); deruleaza("întreabă ANAF dacă depui D390")
    }
    @Test fun linkulDinGhidDuceLaPDF() { val d = porneste(); atingeGhid(); shadowOf(r.activity.application).clearNextStartedActivities(); atinge("Formularul 390 la ANAF"); assertEquals("${s.adresa}/formular/390", pornit().dataString); assertEquals("https://static.anaf.ro/static/10/Anaf/Declaratii_R/390.html", Cont(null, "").formular("390")); assertNotNull(d) }
    private fun atingeGhid() { apasa("Taxe"); atinge("Termene"); atinge("Cum fac?"); atinge("Cumpăr din străinătate") }

    @Test fun tvaulDePeFactura() {
        fun tva(total: Long, vararg l: String) = TvaFactura.dinLinii(l.toList(), Bani(total))?.valoare
        assertEquals(2100L, TvaFactura.dinLinii(factura, Bani(12_100))?.valoare); assertEquals(105L, tva(605, "VAT - Romania (21% on €5.00) €1.05", "Total €6.05"))
        assertEquals("rând de tabel cu baza, TVA și total", 1900L, tva(11_900, "VAT 19% 100.00 19.00 119.00")); assertEquals("suma dedesubt", 2100L, tva(12_100, "VAT (21%)", "€21.00")); assertEquals("în chitanță", 2100L, tva(12_100, "Total €121.00", "Includes VAT of €21.00")); assertEquals(160L, tva(2_160, "Sales tax $1.60"))
        assertEquals("două cote, cu totalul lor", 2600L, tva(22_600, "VAT 19% 19.00", "VAT 7% 7.00", "Total VAT 26.00")); assertNull("două cote, fără total", tva(22_600, "VAT 19% 19.00", "VAT 7% 7.00"))
        for (x in listOf("VAT 0% 0.00", "VAT number IE 1234567AB", "VAT 21.00%", "Total incl. VAT 121.00", "Hosting incl. VAT 12.10", "Total excl. VAT 10.00", "Reverse charge, VAT to be paid by the recipient", "Taxi 12.00")) assertNull(x, tva(12_100, x, "Total 121.00")); assertNull(TvaFactura.dinLinii(factura, null))
        assertEquals("rândurile se refac din bucăți", Bani(2100), TvaFactura.dinFragmente(listOf(Fragment("21.00", .8, .502, .02), Fragment("VAT 21%", .1, .5, .02), Fragment("Total 121.00", .1, .6, .02)), Bani(12_100)))
    }
}
