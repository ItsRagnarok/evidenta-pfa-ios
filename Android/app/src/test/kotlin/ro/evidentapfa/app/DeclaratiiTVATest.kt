package ro.evidentapfa.app

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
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
import java.io.ByteArrayOutputStream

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

    /** Alege o zi din decembrie 2026 în calendarul unui câmp. */
    private fun alegeZiua(camp: String, zi: Int) { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(camp, substring = true) and hasClickAction()); r.onNode(hasText(camp, substring = true) and hasClickAction()).performClick(); r.waitForIdle(); r.onAllNodes(hasText(", $zi decembrie 2026", substring = true) and hasClickAction()).onFirst().performClick(); apasa("Alege"); r.waitForIdle() }

    @Test fun facturaCititaTineMinteValutaSiTVAul() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("Data facturii"); deruleaza("TVA pe factură, EUR"); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("21,00"); assertTrue(are(TexteTVA.SUB_TVA)); deruleaza("cursul BNR din 16 dec, înseamnă 629,20 lei"); nuE("nu seamănă"); deruleaza("Până pe 25 ianuarie depui D301 și D390. Ce scrii în formular găsești în Termene."); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals("suma din registru, la cursul din ziua plății", Bani(62_920), o.suma); assertEquals("în D301, cursul dinaintea zilei facturii", Valuta(Bani(12_100), "EUR", 51_000), o.valuta); assertEquals(Bani(2_100), o.tvaInValuta); assertEquals(Origine.ue, o.origine); assertNull("aceeași zi nu se scrie de două ori", o.dataFactura)
    }
    /** Plătită mai târziu: registrul merge după plată, D301 după factură. */
    @Test fun dataFacturiiRamaneCandSchimbiPlata() {
        cursuri = ::BNR; val d = cuFactura(); alegeZiua("Data plății", 30); deruleaza("TVA pe factură, EUR"); deruleaza("Nu am putut lua cursul BNR"); cursuri = { u -> BNR(u)?.replace("</Body>", """<Cube date="2026-12-29"><Rate currency="EUR">5.3000</Rate></Cube></Body>""") }; alegeZiua("Data plății", 29); deruleaza("din 29 dec, înseamnă 641,30 lei"); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals(Zi(2026, 12, 29), o.data); assertEquals(Zi(2026, 12, 16), o.dataFactura); assertEquals(Bani(64_130), o.suma); assertEquals(51_000L, o.valuta!!.curs); assertEquals(Zi(2026, 12, 16), d.evidenta!!.declaratiaTVA(2026, 12).randuri.single { it.document == o.document }.data)
    }
    @Test fun sumaLuataDeBancaNuSchimbaFactura() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("înseamnă 629,20 lei"); scrie("Suma, lei", "630,00"); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals(Bani(63_000), o.suma); assertEquals(Valuta(Bani(12_100), "EUR", 51_000), o.valuta); assertEquals(Bani(10_934), o.tvaFactura); assertEquals(Bani(10_000), d.evidenta!!.declaratiaTVA(2026, 12).randuri.single { it.document == o.document }.faraTVA!!.suma)
    }
    /** Totalul a fost citit greșit sau s-a plătit altceva: valuta nu mai e de încredere, iar omul află. */
    @Test fun sumaPreaDiferitaLasaValutaDeoparte() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("înseamnă 629,20 lei"); scrie("Suma, lei", "1.234,00"); deruleaza(TexteTVA.NU_SEAMANA); assertTrue("stă sub sumă, deasupra datelor", sus(TexteTVA.NU_SEAMANA) < sus("Data plății")); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertNull(o.valuta); assertEquals("TVA-ul în lei, la cursul facturii", Bani(10_710), o.tvaFactura)
    }
    private fun sus(t: String) = r.onAllNodes(hasText(t, substring = true)).onFirst().fetchSemanticsNode().positionInRoot.y
    @Test fun faraCursRamaneSumaInLei() {
        val d = cuFactura(); deruleaza("Nu am putut lua cursul BNR"); scrie("Suma, lei", "605,00"); deruleaza(TexteTVA.FARA_CURS); apasa("Salvează plata"); val o = strain(d, "AB12CD34-0007"); assertNull(o.valuta); assertEquals(Bani(10_500), o.tvaFactura)
    }
    /** La produse nu se depune nimic, iar omul vede de ce. */
    @Test fun produsulNuIntraInD301() {
        cursuri = ::BNR; val d = cuFactura(); alegeCategoria("Echipament"); deruleaza("La produse din străinătate regula e alta, deci nu intră în D301."); nuE("depui D301"); scrie("Suma, lei", "1.234,00"); for (x in listOf("nu seamănă", "Data plății", "Data facturii", "TVA pe factură")) nuE(x); apasa("Salvează plata")
        val o = strain(d, "AB12CD34-0007"); assertEquals(Categorie.echipament, o.categorie); assertNull(o.tvaFactura); assertNull(o.dataFactura); assertTrue(d.evidenta!!.declaratiaTVA(2026, 12).randuri.none { it.document == o.document })
    }
    /** Ce nu se vede nu oprește salvarea, dar nici nu se pierde dacă omul se răzgândește. */
    @Test fun laProduseCampurileAscunseNuSeVerifica() {
        cursuri = ::BNR; val d = cuFactura(); deruleaza("înseamnă 629,20 lei"); alegeZiua("Data facturii", 10); scrie("TVA pe factură, EUR", "1,2,3"); apasa("Salvează plata"); astept(TexteTVA.TVA_GRESIT); apasa("OK"); alegeCategoria("Materiale și marfă"); nuE("TVA pe factură"); alegeCategoria("Software și abonamente"); deruleaza("10.12.2026"); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("1,2,3")
        alegeCategoria("Materiale și marfă"); apasa("Salvează plata"); astept("Acasă"); strain(d, "AB12CD34-0007").let { assertEquals(Categorie.materiale, it.categorie); assertNull(it.tvaFactura); assertNull(it.dataFactura) }
    }
    private fun alegeCategoria(t: String) { deruleaza("Categorie"); r.onNode(hasText("Categorie", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); apasa(t) }
    @Test fun furnizorulDinRomaniaNuAreRandulNou() {
        val d = cuFactura(listOf("Hârtie Exact SRL", "CIF RO1590082", "Factura nr. HX 55", "Data facturii 12.12.2026", "TVA 21% 21,00", "Total de plata 121,00 lei")); deruleaza("Furnizor din"); nuE("TVA pe factură"); nuE("Data facturii"); apasa("Salvează plata"); strain(d, "HX 55").let { assertNull(it.tvaFactura); assertNull(it.valuta); assertNull(it.dataFactura) }
    }
    private fun modifica(d: Depozit, doc: String) { r.runOnIdle { d.arata(strain(d, doc)) }; apasa("Registru"); apasa("Modifică"); deruleaza("TVA pe factură") }
    @Test fun plataVecheSeCorecteaza() {
        val d = porneste()
        modifica(d, "IE 77120"); scrie("TVA pe factură, lei", "400"); apasa("Salvează"); astept("TVA-ul de pe factură trebuie să fie mai mic decât suma plătită."); apasa("OK"); scrie("TVA pe factură, lei", "65,95"); alegeZiua("Data facturii", 2); apasa("Salvează"); astept("Registru"); strain(d, "IE 77120").let { assertEquals(Bani(6_595), it.tvaFactura); assertEquals(Zi(2026, 12, 2), it.dataFactura) }
        modifica(d, "IE 77120"); r.onNode(camp("TVA pe factură, lei")).assertTextContains("65,95"); scrie("TVA pe factură, lei", ""); apasa("Salvează"); astept("Registru"); strain(d, "IE 77120").let { assertNull(it.tvaFactura); assertEquals(Zi(2026, 12, 2), it.dataFactura) }
    }
    @Test fun modificareaPastreazaFactura() {
        val d = porneste(Macheta.cuStraini); val o = strain(d, "INV-2026-000118"); r.runOnIdle { d.modifica { it.alegeTVA(listOf(o.id), false) } }; modifica(d, o.document); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("21,00"); deruleaza("Pe factură sunt 121,00 EUR."); scrie("Număr", "INV-9"); apasa("Salvează"); astept("Registru")
        assertEquals(o.copy(document = "INV-9", tvaInBaza = false), d.evidenta!!.registru.cu(o.id))
    }
    /** BNR nu răspunde la schimbarea datei: valuta de pe factură nu se pierde. */
    @Test fun faraCursLaModificareRamaneValutaVeche() {
        val d = porneste(Macheta.cuStraini); val o = strain(d, "INV-2026-000118"); modifica(d, o.document); alegeZiua("Data facturii", 10); deruleaza(TexteTVA.CURS_VECHI); nuE("Scrie suma în lei"); apasa("Salvează"); astept("Registru"); assertEquals(o.copy(dataFactura = Zi(2026, 12, 10)), d.evidenta!!.registru.cu(o.id))
    }
    /** Factura citită are ziua ei: dacă omul corectează doar ziua plății, D301 rămâne pe luna facturii. */
    @Test fun ziuaPlatiiCorectataLasaFacturaCitita() {
        val d = porneste(Macheta.cuStraini); val o = strain(d, "INV-2026-000118"); modifica(d, o.document); alegeZiua("Data plății", 28); deruleaza("16.12.2026"); apasa("Salvează"); astept("Registru"); assertEquals(o.copy(data = Zi(2026, 12, 28), dataFactura = Zi(2026, 12, 16)), d.evidenta!!.registru.cu(o.id))
    }
    /** La o plată scrisă de mână nu știm altă zi a facturii, deci ea merge după plată. */
    @Test fun ziuaPlatiiCorectataFaraValutaDuceSiFactura() {
        val e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 11, 5), "US-1", "Nor Albastru Inc.", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.afaraUE).first
        val d = porneste(e); modifica(d, "US-1"); r.onNode(hasText("Data plății", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); apasaLunaUrmatoare(); r.onAllNodes(hasText(", 5 decembrie 2026", substring = true) and hasClickAction()).onFirst().performClick(); apasa("Alege"); apasa("Salvează"); astept("Registru")
        val o = strain(d, "US-1"); assertEquals(Zi(2026, 12, 5), o.data); assertNull(o.dataFactura); assertEquals(Zi(2027, 1, 25), o.termenD301)
    }
    private fun apasaLunaUrmatoare() { r.onAllNodes(hasContentDescription("luna următoare", substring = true, ignoreCase = true) and hasClickAction()).onLast().performClick(); r.waitForIdle() }
    /** O poză din care nu s-a citit rândul de TVA nu șterge TVA-ul salvat. */
    @Test fun documentulFaraTVANuStergeTVAulSalvat() {
        cursuri = ::BNR; CititorBon.bucati = { _, _ -> factura.filter { "VAT -" !in it }.mapIndexed { i, t -> Fragment(t, .1, i * .05, .02) } }
        val d = porneste(Macheta.cuStraini); val o = strain(d, "INV-2026-000118"); modifica(d, o.document); r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0)
        val u = Uri.parse("content://proba/factura.png"); val poza = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(); shadowOf(r.activity.contentResolver).registerInputStream(u, poza.inputStream()); apasa("Pune bonul sau factura"); apasa("Din fișiere")
        r.runOnIdle { r.activity.activityResultRegistry.dispatchResult(shadowOf(r.activity).nextStartedActivityForResult.requestCode, Activity.RESULT_OK, Intent().setData(u)) }; astept("Bon citit"); deruleaza("TVA pe factură, EUR"); r.onNode(camp("TVA pe factură, EUR")).assertTextContains("21,00"); apasa("Salvează"); astept("Registru"); assertEquals(Bani(2_100), d.evidenta!!.registru.cu(o.id)!!.tvaInValuta)
    }

    /** O factură din octombrie, plătită în decembrie: termenul a trecut, dar omul mai are de unde lua valorile. */
    @Test fun termenulTrecutRamanePanaEBifat() {
        val e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 12, 28), "IE-20", "Exemplu Ireland, Limited", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.ue, dataFactura = Zi(2026, 10, 20)).first
        val d = porneste(e); assertTrue("pe Acasă", are("Urmează") && are("A trecut. De plătit 92,40 lei")); apasa("Taxe"); deruleaza("D301: termenul a trecut"); atinge("Termene"); astept("a trecut"); assertTrue("cele trecute sunt primele", sus(TexteTVA.D301) < sus("Inventar") && are(TexteTVA.D390))
        apasa(TexteTVA.D301); astept("Pentru octombrie 2026. Termenul a trecut. Depune cât mai repede."); assertTrue(are("termenul a fost 25 noiembrie")); deruleaza("TVA datorat"); apasa("Am făcut tot"); astept("Făcut. Apasă ca să anulezi"); assertTrue("ecranul rămâne deschis", are("octombrie 2026"))
        apasa("Înapoi"); astept(TexteTVA.D390); assertFalse("bifat, iese din listă", are(TexteTVA.D301))
    }

    private fun declaratie(d: Depozit, t: String) { apasa("Taxe"); atinge("Termene"); deruleaza(t); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick(); r.waitForIdle() }
    private fun copiaza(n: String): String { deruleaza(n); r.onNode(hasText(n) and hasClickAction()).performClick(); r.waitForIdle(); return copiat }
    private fun Depozit.fisa(f: Termen.Fel) = evidenta!!.let { e -> e.fisaTVA(e.termeneDeAratat(azi).first { it.fel == f }, azi)!! }
    @Test fun d301DinvaloriInCasute() {
        val d = porneste(Macheta.cuStraini); val f = d.fisa(Termen.Fel.d301); declaratie(d, TexteTVA.D301); astept("Pentru decembrie 2026. Mai sunt 25 de zile."); astept("între"); for (x in listOf(f.suma, "până pe 25 ianuarie", "TVA pentru ce ai cumpărat din străinătate.", "2 facturi au deja TVA. Întreabă ANAF care sume sunt bune.")) assertTrue(x, are(x))
        deruleaza("INV-2026-000118. Secțiunea 4 și 4.1"); deruleaza("între 107,10 și 129,57 lei"); deruleaza("US-7731. Secțiunea 4"); nuE("Curs valutar"); atinge("Exemplu Ireland, Limited"); deruleaza("Plătești o singură dată."); deruleaza(TexteTVA.CURS)
        // Cât nu a ales, suma care poate fi greșită nu se copiază.
        deruleaza(TexteTVA.ALEGE); r.onNode(hasText(TexteTVA.TOATA_FACTURA)).assertIsNotSelected(); r.onNode(hasText(TexteTVA.FARA_TVA)).assertIsNotSelected(); deruleaza("alege mai sus"); r.onAllNodes(hasText("TVA datorat") and hasClickAction()).assertCountEquals(0); atinge(TexteTVA.TOATA_FACTURA); nuE(TexteTVA.ALEGE); nuE("alege mai sus"); deruleaza("Factura are deja TVA. Întreabă ANAF care sumă e bună.")
        for ((n, v) in listOf("Număr document" to "INV-2026-000118", "Data document" to "16/12/2026", "Valoare în valută" to "121,00", "Tip valută" to "EUR", "Curs valutar" to "5,1000", "Bază de impozitare" to "617", "TVA datorat" to "129,57")) assertEquals(n, v, copiaza(n))
        atinge(TexteTVA.FARA_TVA); assertEquals("510", copiaza("Bază de impozitare")); assertEquals(false, strain(d, "INV-2026-000118").tvaInBaza); assertEquals("se citește la fel din fișier", d.evidenta, Evidenta.dinJson(d.evidenta!!.json()))
    }
    /** După ce alege la toate, suma e una singură: în cartelă, în Termene și în D390. */
    @Test fun alegereaDaSumaExacta() {
        val d = porneste(Macheta.cuStraini); declaratie(d, TexteTVA.D301); astept("între"); r.runOnIdle { d.modifica { e -> e.alegeTVA(e.registru.operatiuni.filter { it.tvaFactura != null }.map { it.id }, false) } }; r.waitForIdle()
        val f = d.fisa(Termen.Fel.d301); assertFalse("între" in f.suma); astept(f.suma); nuE("Întreabă ANAF care"); atinge("Exemplu Ireland, Limited"); deruleaza(TexteTVA.FARA_TVA); r.onNode(hasText(TexteTVA.FARA_TVA)).assertIsSelected(); apasa("Înapoi"); astept("De plătit ${f.suma}"); deruleaza("Nu plătești nimic"); atinge(TexteTVA.D390); deruleaza("510 lei"); nuE("Întrebarea pentru ANAF")
    }
    @Test fun corecteazaPlata() { val d = porneste(Macheta.cuStraini); declaratie(d, TexteTVA.D301); atinge("Exemplu Ireland, Limited"); atinge("Corectează plata"); astept("Modifică plata"); deruleaza("TVA pe factură, EUR"); scrie("TVA pe factură, EUR", ""); apasa("Salvează"); astept("Pentru decembrie 2026"); deruleaza("129,57 lei"); assertNull(strain(d, "INV-2026-000118").tvaFactura) }
    @Test fun d301Ajutoarele() {
        val d = porneste(Macheta.cuStraini); val f = d.fisa(Termen.Fel.d301); declaratie(d, TexteTVA.D301); atinge("Factura are deja TVA"); deruleaza("alege una și depune"); atinge("Copiază întrebarea pentru ANAF"); assertEquals(d.evidenta!!.intrebareANAF(2026, 12), copiat); deruleaza("Copiat"); deruleaza("Trimite-l după ce ai codul special. Nu pune CUI-ul în loc.")
        val m = "Copiază mesajul pentru Nor Albastru Inc., US-7731"; atinge(m); assertTrue(copiat, copiat.startsWith("Hello,") && "US-7731" in copiat && "3.33 USD" in copiat)
        atinge("Nu ai semnătură electronică?"); deruleaza("formularul 150"); atinge("Nu ai cod special de TVA?"); deruleaza("Nu aștepta codul."); deruleaza("alege 070"); deruleaza("Ai cod special de TVA? Pune-l în locul CUI-ului și bifează art. 317."); deruleaza("«Ce scrii în formular»"); for (x in listOf("Formularul 301", "Formularul 700", "pentru calculator")) nuE(x)
        shadowOf(r.activity.application).clearNextStartedActivities(); atinge("Coduri IBAN"); assertEquals(TexteTVA.CODURI_IBAN, pornit().dataString)
        atinge("Trimite-mi pe email"); @Suppress("DEPRECATION") val i = pornit().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!; assertEquals("D301, decembrie 2026", i.getStringExtra(Intent.EXTRA_SUBJECT)); assertArrayEquals(arrayOf("ana@exemplu.ro"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
        val t = i.getStringExtra(Intent.EXTRA_TEXT)!!; assertEquals(f.rezumat(d.cont::formular), t); for (x in listOf("De plătit între", "${s.adresa}/formular/301", "${s.adresa}/formular/700", "https://www.e-guvernare.ro")) assertTrue("lipsește: $x\n$t", x in t)
    }
    /** Fără furnizori din UE și fără TVA pe factură, cartelele în plus nu apar. */
    @Test fun d301DoarCeTrebuie() {
        val e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real)).plata(Zi(2026, 12, 20), "US-1", "Nor Albastru Inc.", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.afaraUE).first
        val d = porneste(e); declaratie(d, TexteTVA.D301); astept("92,40 lei"); deruleaza("Tip valută"); assertTrue("o singură factură e deja deschisă", are("RON")); for (x in listOf("Factura are deja TVA", "Nu ai cod special", "4.1", TexteTVA.FARA_TVA, TexteTVA.CURS)) nuE(x); deruleaza("Nu ai semnătură electronică?")
    }
    @Test fun d390AdunaPeFurnizor() {
        val e = Macheta.cuStraini.plata(Zi(2026, 12, 22), "INV-2026-000140", "EXEMPLU IRELAND,  Limited", Bani(5_100), Mod.banca, Categorie.software, origine = Origine.ue, valuta = Valuta(Bani(1_000), "EUR", 51_000)).first
        val d = porneste(e); declaratie(d, TexteTVA.D390); astept("Nu plătești nimic"); assertTrue(are("Depui până pe 25 ianuarie")); assertTrue(are("Factura are deja TVA. Întrebarea pentru ANAF e gata în D301.")); nuE("Nor Albastru Inc."); deruleaza("2 facturi"); deruleaza("între 561 și 668 lei"); atinge("Exemplu Ireland, Limited"); nuE("Corectează plata"); deruleaza("Codul de TVA al furnizorului"); assertTrue(are("de pe factură")); assertEquals("Exemplu Ireland, Limited", copiaza("Denumire"))
        atinge(TexteTVA.TOATA_FACTURA); assertEquals("668", copiaza("Bază de impozitare")); atinge(TexteTVA.FARA_TVA); assertEquals("561", copiaza("Bază de impozitare")); nuE("Factura are deja TVA"); nuE("Coduri IBAN"); atinge("Nu ai cod special de TVA?"); deruleaza("Dacă nu aveai codul în decembrie, întreabă ANAF dacă depui D390.")
    }
    /** Formularele nu se completează pe telefon, deci din ghid pleacă pe email. */
    @Test fun ghidulTrimiteFormularele() {
        val d = porneste(); apasa("Taxe"); atinge("Termene"); atinge("Cum fac?"); atinge("Cumpăr din străinătate"); nuE("Formularul 390 la ANAF"); shadowOf(r.activity.application).clearNextStartedActivities(); atinge("Trimite-mi pe email"); @Suppress("DEPRECATION") val t = pornit().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!; for (n in listOf("301", "390", "700")) assertTrue(t, "${s.adresa}/formular/$n" in t)
        assertEquals("https://static.anaf.ro/static/10/Anaf/Declaratii_R/390.html", Cont(null, "").formular("390")); assertNotNull(d)
    }
}
