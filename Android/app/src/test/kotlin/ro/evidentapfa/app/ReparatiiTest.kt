package ro.evidentapfa.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Greșelile găsite la verificarea ecranelor noi. Fiecare test pică fără reparația lui. */
@RunWith(RobolectricTestRunner::class)
class ReparatiiTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val s = Macheta.server(); @After fun opreste() = s.opreste(); @Before fun desen() = Macheta.desenPDF()
    private fun arata(d: Depozit) { r.activityRule.scenario.onActivity { a -> a.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } } }; r.waitForIdle() }
    private fun porneste(e: Evidenta = Macheta.evidenta, oblio: ClientOblio = ClientOblio(), pregateste: suspend (Depozit) -> Unit = { it.iaFacturare(); it.reiaProprii(); it.iaEmise("factura"); it.iaPrimite() }) = Depozit(e, Macheta.azi, null, null, Macheta.cont(s), oblio).also { runBlocking { pregateste(it) }; arata(it) }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun nod(t: String) = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { r.onAllNodes(nod(t)).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes(nod(t)).onLast().performClick(); r.waitForIdle() }
    private fun deruleaza(m: SemanticsMatcher) { r.waitUntil("nu e în listă: ${m.description}", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m) }.isSuccess } }
    private fun poza(nume: String) { r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    private fun camp(t: String) = hasSetTextAction() and hasText(t)
    private fun factura39(client: String) = Macheta.intreg(38).replace("\"f38\"", "\"f39\"").replace("0038", "0039").replace("Atelier Brad SRL", client)
    private fun scrieRand(pret: String = "100") { apasa("Ce facturezi"); r.onAllNodes(camp("Produs sau serviciu")).onLast().performTextInput("Avans"); r.onAllNodes(camp("Preț, lei")).onLast().performTextReplacement(pret); apasa("Gata") }

    // 1
    @Test fun emailulClientuluiSeScriePanaLaCapat() {
        s.da("POST /facturi", factura39("Casa Lemn SRL")); s.da("GET /facturi/f39", factura39("Casa Lemn SRL")); porneste(); apasa("Adaugă"); apasa("Factură nouă"); astept("Nume sau CUI"); apasa("Casa Lemn SRL")
        val e = camp("Email, ca să i-o poți trimite"); r.onNode(e).performTextInput("ana@"); r.waitForIdle(); r.onNode(e).performTextInput("exemplu.ro"); r.waitForIdle(); r.onNode(e).assertExists(); scrieRand(); apasa("Emite"); astept("Emiți factura AM 0039?"); apasa("Emite"); r.waitUntil(15_000) { s.cereri.any { it.ruta == "POST /facturi" } }
        assertEquals("ana@exemplu.ro", JSONObject(s.cereri.single { it.ruta == "POST /facturi" }.corp).getJSONObject("client").getString("email"))
    }
    // 2
    @Test fun dinCautareSeAjungeUndeTrebuie() {
        val d = porneste(); apasa("Registru"); apasa("Caută"); r.onNode(hasSetTextAction()).performTextInput("chirie"); r.waitForIdle(); deruleaza(hasText("8 noiembrie 2026, CH-11")); r.onNode(hasText("8 noiembrie 2026, CH-11") and hasClickAction()).performClick(); r.waitForIdle()
        astept("Noiembrie 2026"); astept("Se scade"); assertFalse("căutarea s-a închis", are("Client, factură, sumă sau întrebare") || are("Ce poți face")); assertEquals(2026 * 12 + 10, d.lunaRegistru)
    }
    @Test fun acasaNuRedeschideCautarea() { porneste(); apasa("Caută"); r.onNode(hasSetTextAction()).performTextInput("facturi și plăți"); r.waitForIdle(); apasa("Facturi și plăți"); astept("Încasări fără factură"); apasa("Acasă"); astept("Cine îți e dator"); assertFalse(are("Ce poți face")) }
    @Test fun toateDeschideListaNuFacturaVeche() {
        val d = porneste(Macheta.evidenta.plata(Zi(2026, 12, 29), "EE 99120", "Enel Energie", Bani(34_730), Mod.banca, Categorie.utilitati, 100).first); apasa("Facturi"); r.runOnIdle { d.filaFacturi = "primite" }; apasa("Enel Energie"); astept("E la cheltuieli"); r.onAllNodes(hasText("29 decembrie 2026", substring = true) and hasClickAction()).onLast().performClick(); r.waitForIdle(); astept("Decembrie 2026"); apasaInapoi()
        apasa("Acasă"); r.onNodeWithText("Cine îți e dator").performScrollTo(); r.onNode(hasText("Toate") and hasClickAction() and hasAnySibling(hasText("Cine îți e dator"))).performClick(); r.waitForIdle(); astept("Întârziate"); assertFalse(are("E la cheltuieli"))
    }
    private fun apasaInapoi() { r.runOnUiThread { r.activity.onBackPressedDispatcher }; org.robolectric.shadows.ShadowDialog.getLatestDialog()?.let { x -> r.runOnUiThread { x.onBackPressed() } }; r.waitForIdle() }
    // 3
    @Test fun rotireaInTimpulEmiteriiNuFaceDouaFacturi() {
        val aPlecat = CountDownLatch(1); val daDrumul = CountDownLatch(1); s.da("GET /facturi/f39", factura39("Ion Pop")); s.raspunsuri["POST /facturi"] = { aPlecat.countDown(); daDrumul.await(20, TimeUnit.SECONDS); 200 to factura39("Ion Pop") }
        val d = porneste(); apasa("Adaugă"); apasa("Factură nouă"); astept("Nume sau CUI"); apasa("Ion Pop"); scrieRand(); apasa("Emite"); astept("Emiți factura AM 0039?"); r.onAllNodes(nod("Emite")).onLast().performClick(); r.waitUntil(15_000) { aPlecat.count == 0L }
        r.activityRule.scenario.recreate(); arata(d); astept("Total, fără TVA"); assertTrue("cât se emite, nu se mai poate apăsa", r.onAllNodes(nod("Emite")).fetchSemanticsNodes().isEmpty()); daDrumul.countDown(); astept("Unde a ajuns"); assertFalse(are("Total, fără TVA")); assertEquals(1, s.cereri.count { it.ruta == "POST /facturi" })
    }
    // 4
    @Test fun faraOblioMergRestulFacturilor() {
        var cerute = 0; val d = porneste(oblio = ClientOblio { cerute++; throw java.io.IOException("Oblio nu răspunde") }) { it.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))) }; apasa("Facturi"); r.waitUntil(15_000) { cerute > 0 }; if (are("Nu a mers")) apasa("OK")
        r.runOnIdle { d.filaFacturi = "primite" }; astept("Enel Energie"); r.runOnIdle { d.filaFacturi = "plati" }; astept("Încasări fără factură")
    }
    @Test fun oblioNuSeCereLaFiecareIntrare() { val o = OblioDemo(); var cerute = 0; val d = porneste(oblio = ClientOblio { q -> if ("/docs/invoice/list" in q.url) cerute++; o.raspunde(q) }) { it.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))) }; apasa("Facturi"); r.waitUntil(15_000) { d.facturi != null && d.primite != null }; r.waitForIdle(); val n = cerute; assertTrue(n > 0); repeat(2) { val p = s.cereri.count { it.ruta == "GET /primite" }; apasa("Acasă"); apasa("Facturi"); r.waitUntil(15_000) { s.cereri.count { it.ruta == "GET /primite" } > p }; repeat(5) { Thread.sleep(60); r.waitForIdle() } }; assertEquals(n, cerute) }
    // 5
    @Test fun chitantaNouaAparePeLoc() {
        fun lista(x: String) = """{"facturi":[$x],"dupa":null}"""
        s.da("GET /facturi?tip=chitanta", lista("")); porneste(); apasa("Facturi"); r.onNode(hasText("Chitanțe") and hasClickAction()).performScrollTo(); apasa("Chitanțe"); astept("Nicio chitanță încă")
        r.onNode(hasText("Toate") and hasClickAction()).performScrollTo(); apasa("Toate"); astept("AM 0033"); s.da("GET /facturi?tip=chitanta", lista("""{"id":"c1","tip":"chitanta","serie":"CH","numar":"0012","document":"CH 0012","emisa":"2026-12-31","client":"Ion Pop","total":70150,"stare":"emisa"}""")); r.onNode(hasText("Chitanțe") and hasClickAction()).performScrollTo(); apasa("Chitanțe"); astept("CH 0012")
    }
    // 6
    @Test fun incasareaCerutaNuAjungePeAltaFactura() {
        val d = porneste(); apasa("Facturi"); apasa("Plăți"); deruleaza(hasText("Încasări fără factură")); s.pica("GET /facturare", 500, "Fără server."); apasa("Fă factura"); astept("Fără server."); apasa("OK"); astept("Factura nu a pornit"); assertNull("cererea nu rămâne să aștepte altă factură", d.pentruIncasare)
        s.da("GET /facturare", Macheta.facturare); apasa("Încearcă din nou"); astept("Pentru încasarea de 2.500,00 lei"); poza("71-pentru-incasare"); apasa("Nu e pentru ea"); assertFalse(are("Pentru încasarea de")); apasa("Înapoi"); if (are("Renunți la modificări?")) apasa("Renunță la ele")
        s.pica("GET /facturare", 500, "Fără server."); apasa("Fă factura"); astept("Fără server."); apasa("OK"); apasa("Înapoi"); s.da("GET /facturare", Macheta.facturare); apasa("Adaugă"); apasa("Factură nouă"); astept("Nume sau CUI"); assertFalse(are("Pentru încasarea de"))
    }
    // 7, 9
    private val firma = """{"cui":"12345674","denumire":"ANA MARIN PFA","nume":"Ana Marin PFA","forma":"pfa","regCom":"F2024000001057","adresa":"Str. Exemplu 1, Oradea","caen":"6210","deLa":"2024-05-01","potrivit":true}"""
    @Test fun rotireaLaPrimiiPasiNuPierdeActivitatea() {
        s.da("POST /firma", firma); val d = Depozit(null, Macheta.azi, null, null, Macheta.cont(s)); arata(d); r.onNode(hasSetTextAction()).performTextInput("12345674"); apasa("Caută"); astept("Găsită la ANAF"); r.onNodeWithText("Da, e activitatea mea").performScrollTo(); apasa("Da, e activitatea mea"); astept("Ce formă ai?")
        r.activityRule.scenario.recreate(); arata(d); astept("Scrii CUI-ul"); assertTrue(r.onAllNodes(nod("Continuă")).fetchSemanticsNodes().isEmpty()); apasa("Caută"); r.waitUntil(15_000) { r.onAllNodes(nod("Da, e activitatea mea")).fetchSemanticsNodes().isNotEmpty() }
        for (t in listOf("Da, e activitatea mea", "Continuă", "Începe")) { r.onNodeWithText(t).performScrollTo(); apasa(t) }; assertEquals("Ana Marin PFA", d.evidenta!!.nume); assertEquals("12345674", d.evidenta!!.firma!!.cui)
    }
    @Test fun cuiLipitCuRO() { s.da("POST /firma", firma); arata(Depozit(null, Macheta.azi, null, null, Macheta.cont(s))); for (x in listOf("RO12345674", "12345674 ")) { r.onNode(hasSetTextAction()).performTextReplacement(x); r.waitForIdle(); r.onNode(hasSetTextAction()).assertTextContains("12345674") }; apasa("Caută"); astept("Găsită la ANAF") }
    @Test fun normaTrebuieScrisa() {
        arata(Depozit(null, Macheta.azi, null, null)); r.onNode(hasSetTextAction()).performTextInput("Ion Test PFA"); r.onNodeWithText("Continuă").performScrollTo().performClick(); r.waitForIdle(); r.onNode(hasText("Normă de venit") and hasClickAction()).performScrollTo().performClick(); r.waitForIdle()
        fun incepe() = r.onNodeWithText("Începe").performScrollTo()
        incepe().assertIsNotEnabled(); r.onNode(hasSetTextAction()).performTextReplacement("0"); incepe().assertIsNotEnabled(); r.onNode(hasSetTextAction()).performTextReplacement("52000"); incepe().assertIsEnabled()
    }
    // 8
    @Test fun raspunsulLaIncasareSeTineMinteSiFaraGata() {
        val d = Depozit(Demo.evidenta, Demo.azi, null, null); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ExtrasEcran(rememberNavController(), "Data;Partener;Detalii;Debit;Credit;Referinta\n18.12.2026;Client Nou Doi SRL;avans proiect;;2.600,00;R2\n") } } }; astept("Alege ce este"); apasa("Client Nou Doi SRL"); astept("Bani puși de tine"); r.onNode(hasText("Venit din activitate") and hasClickAction()).performClick(); r.waitForIdle(); apasaInapoi()
        assertFalse(are("Alege ce este")); apasa("Importă o mișcare"); assertEquals(Bani(260_000), d.evidenta!!.registru.operatiuni.last().suma)
    }
    // 10
    @Test fun pasiiNuTrimitInLocGresit() {
        val d = porneste(); val t = d.evidenta!!.termeneDeAratat(d.azi).first { it.fel == Termen.Fel.inventar }; assertTrue(t.pasi(d.evidenta!!).none { "mai sus" in it || "mai jos" in it }); apasa("Taxe"); apasa("Termene"); apasa("Inventar pe 2026")
        fun sus(x: String) = r.onNodeWithText(x).fetchSemanticsNode().boundsInRoot.top
        assertTrue(sus("Completează și fă PDF-ul") < sus("Bifezi pe rând"))
    }
    @Test fun anulSeAlegeDePeAcasa() {
        val d = porneste(); astept("încasați în 2026"); apasa("2025"); astept("încasați în 2025"); assertEquals(2025, d.an); apasa("Taxe"); astept("2025"); apasa("2026"); apasa("Acasă"); astept("încasați în 2026")
    }
    /** Clienții și produsele din Oblio vin singure o dată; a doua oară, doar la cerere. */
    @Test fun clientiiSiProduseleVinDinOblio() {
        s.da("POST /facturare/import", """{"aduse":2,"clienti":1,"produse":1,"sarite":0}"""); val cont = ContOblio("a", "cheie", FirmaOblio("1", "Demo"))
        val d = porneste(oblio = Demo.oblio) { it.puneContOblio(cont); it.iaFacturare(); it.aduOdataDinOblio(); s.da("GET /facturare", Macheta.facturare.replaceFirst("{", "{\"oblioAdus\":true,")); it.iaFacturare(); it.aduOdataDinOblio() }
        val c = s.cereri.filter { it.ruta == "POST /facturare/import" }.map { it.corp }; assertEquals(1, c.size); assertTrue(c[0], "Studio Nord SRL" in c[0] && "Montare mobilă" in c[0] && "11900" in c[0] && "\"odata\":true" in c[0]); assertTrue(d.facturare!!.oblioAdus)
        apasa("Facturi"); apasa("Clienți, produse și setări"); deruleaza(hasText("Adu clienții și produsele din Oblio")); apasa("Adu clienții și produsele din Oblio"); r.waitUntil(15_000) { s.cereri.count { it.ruta == "POST /facturare/import" } == 2 }
        assertTrue("\"odata\":false" in s.cereri.last { it.ruta == "POST /facturare/import" }.corp)
    }
    // 12
    @Test fun istoriculStoculuiSeVedeTot() {
        s.da("GET /facturare/miscari/p1", """{"miscari":[${(40 downTo 1).joinToString(",") { """{"id":"m$it","zi":"2026-11-${"%02d".format(it % 28 + 1)}","cant":-1000,"document":"AM ${1000 + it}"}""" }}]}"""); porneste(); apasa("Facturi"); apasa("Clienți, produse și setări"); apasa("Produse și stoc"); apasa("Cană pictată"); astept("Mișcări"); deruleaza(hasText("Arată toate mișcările")); assertFalse(are("AM 1001")); apasa("Arată toate mișcările"); deruleaza(hasText("AM 1001", substring = true))
    }
    // 14
    @Test fun iesireaFaraAccesIntreabaInainte() {
        val ctx = ContextFals("inchis"); val c = ContFals(s); val d = Depozit(null, Macheta.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", false) }; d.inlocuieste(Macheta.evidenta); runBlocking { d.cont.sincronizeaza(d) }; d.modifica { it.incasare(Macheta.azi, "DOAR AICI", "Client", Bani.lei(5), Mod.banca).first }; c.acces = false; runBlocking { d.cont.sincronizeaza(d) }
        arata(d); astept("Contul este închis"); assertFalse("nu spunem că totul e păstrat", are("Datele tale sunt toate păstrate")); r.onNodeWithText("Ieși din cont").performScrollTo(); apasa("Ieși din cont"); r.waitUntil(15_000) { are("Pe telefon ai schimbări care nu au ajuns în cont") || d.evidenta == null }; assertNotNull(d.evidenta); assertTrue(are("Descarcă o copie")); poza("70-iesire-nesalvat")
        apasa("Rămân în cont"); assertNotNull(d.evidenta); r.onNodeWithText("Ieși din cont").performScrollTo(); apasa("Ieși din cont"); apasa("Ieși și pierde schimbările"); r.waitUntil(15_000) { d.evidenta == null }; assertFalse(File(ctx.filesDir, "evidenta.json").exists())
    }
    // 16
    @Test fun alegereaDintreDouaVariantePleacaPeLoc() {
        val ctx = ContextFals("conflict"); val c = ContFals(s); val d = Depozit(null, Macheta.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", false) }; d.inlocuieste(Macheta.evidenta); runBlocking { d.cont.sincronizeaza(d) }
        c.date = Macheta.evidenta.incasare(Macheta.azi, "DIN BROWSER", "X", Bani.lei(1), Mod.banca).first.json(); c.revizie++; d.modifica { it.incasare(Macheta.azi, "DE PE TELEFON", "Y", Bani.lei(2), Mod.banca).first }; runBlocking { d.cont.sincronizeaza(d) }; assertNotNull(d.cont.conflict)
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ConflictDialog() } } }; apasa("Păstrează de pe telefon"); r.waitUntil("alegerea nu a plecat în cont", 10_000) { c.evidenta!!.registru.operatiuni.last().document == "DE PE TELEFON" }; r.waitUntil(5_000) { d.cont.sincron == Cont.Sincron.salvat }
    }
    // Registrul se deschide pe luna operațiunii salvate.
    @Test fun registrulSeDeschidePeLunaSalvata() {
        val d = Depozit(Macheta.evidenta.copy(registru = Macheta.evidenta.registru), Macheta.azi, null, null); val o = d.evidenta!!.registru.operatiuni.first { it.document == "AM 0021" }; r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { AdaugaEcran(rememberNavController(), o.id) } } }; assertEquals(2026 * 12 + 11, d.lunaRegistru)
        r.onNode(camp("Suma, lei")).performTextReplacement("999"); runCatching { apasa("Salvează") }; r.waitUntil(5_000) { d.evidenta!!.registru.cu(o.id)!!.suma == Bani(99_900) }; assertEquals(2026 * 12 + 10, d.lunaRegistru)
    }
    @Test fun ultimeleIntamplari() {
        s.da("GET /admin", """{"cifre":[],"filtre":[{"cheie":"","nume":"Toate","n":2}],"conturi":[],"total":2,"perioade":[],"grafice":[],"intamplari":[{"id":"a-1","nume":"elena@exemplu.ro","ce":"Cont nou","fel":"b","cand":"Ieri, 19:22"},{"nume":"Plată primită","ce":"249,99 lei","fel":"v","cand":"Ieri, 21:05"}]}"""); s.da("GET /admin/cont", """{"id":"a-1","email":"elena@exemplu.ro","randuri":[],"actiuni":[],"plati":[]}""")
        arata(Depozit(null, Macheta.azi, null, null, Cont(null, s.adresa).apply { stare = StareCont("sef@exemplu.ro", Macheta.acum + 9_999, false, true, false, "activ", admin = true) })); astept("Ultimele întâmplări"); assertTrue(are("249,99 lei")); poza("72-intamplari"); assertTrue(are("Ieri, 21:05")); apasa("elena@exemplu.ro"); astept("Nicio plată încă")
    }
    @Test fun faraNormaTermeneleRamanLaIndemana() { porneste(Macheta.evidenta.copy(profil = Profil(Forma.pfa, Regim.norma))); apasa("Taxe"); astept("Lipsește norma pe 2026"); apasa("Termene"); astept("Declarația unică pe 2026") }
    /** Alt cont pe același telefon: se spune ce se pierde, doar dacă se pierde ceva. */
    @Test fun altContSpuneCeSePierde() {
        val ctx = ContextFals("altcont"); val c = ContFals(s); val d = Depozit(null, Macheta.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", false) }; d.inlocuieste(Macheta.evidenta); runBlocking { d.cont.sincronizeaza(d) }; assertNotNull(c.date); d.modifica { it.incasare(Macheta.azi, "DOAR AICI", "Client", Bani.lei(5), Mod.banca).first }
        s.pica("GET /cont", 401, "Intră din nou."); runBlocking { d.cont.sincronizeaza(d) }; r.activityRule.scenario.onActivity { a -> a.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Intrare(false, true) } } } }; r.onNode(hasSetTextAction()).performTextInput("ion@exemplu.ro"); r.onNodeWithText("Continuă cu emailul").performScrollTo(); apasa("Continuă cu emailul"); astept("Pe telefon ai schimbări care nu au ajuns în cont."); assertTrue(are("Descarcă o copie")); poza("73-alt-cont"); apasa("Renunță"); assertNotNull(d.evidenta); assertEquals("ana@exemplu.ro", d.cont.proprietar)
    }
}
