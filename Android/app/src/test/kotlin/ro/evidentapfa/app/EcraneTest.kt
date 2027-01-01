package ro.evidentapfa.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
class EcraneTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private fun porneste(e: Evidenta? = Demo.evidenta, inchis: Boolean = false, pregateste: (Depozit) -> Unit = {}): Depozit {
        val d = Depozit(e, Demo.azi, null, null, oblio = Demo.oblio).also(pregateste)
        r.setContent { Tema(inchis) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
        return d
    }
    private fun poza(nume: String) { r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun apasa(t: String) = r.onAllNodes(hasText(t) and hasClickAction()).onFirst().performClick()
    private fun simbol(t: String) = r.onAllNodesWithContentDescription(t).onFirst().performClick()
    /** Butonul din foaia deschisă deasupra ecranului. */
    private fun foaie(t: String) { r.waitForIdle(); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    private fun exista(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).onFirst().assertExists()
    private fun deruleaza(t: String) = r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t, substring = true))

    @Test fun acasa() {
        porneste { runBlocking { it.noiOblio = ImportOblio.din(it.oblio.facturi("x", "1", Demo.azi, Demo.azi), it.evidenta!!.registru, 2026, Demo.azi) } }
        val t = Demo.evidenta.taxe(2026)!!.total
        exista("${t.text} lei"); exista("${(Demo.evidenta.situatie(2026).venitNet - t).text} lei"); exista("Închide luna ianuarie"); exista("Încasări noi în Oblio: 2")
        poza("01-acasa")
        r.onNodeWithText("Urmează").performScrollTo(); poza("02-acasa-jos")
        r.onNodeWithText("Închide luna ianuarie 2026").performScrollTo().performClick(); r.waitForIdle(); exista("Ianuarie 2026"); exista("15.800,00")
    }
    @Test fun intunecat() { porneste(inchis = true); poza("04-intunecat-acasa"); apasa("Registru"); poza("05-intunecat-registru"); apasa("Taxe"); poza("07-intunecat-taxe"); apasa("Termene"); poza("06-intunecat-termene") }
    @Test fun registruSiModificare() {
        val d = porneste(); apasa("Registru"); exista("14.200,00"); exista("D301 până pe 25 ian"); poza("08-registru")
        r.onAllNodesWithText("Petrol Vest SRL").onFirst().performClick(); exista("Se scade"); exista("140,00 lei"); exista("Combustibil și mașină"); poza("09-fisa"); apasa("Modifică"); exista("Modifică plata"); poza("09-modifica"); deruleaza("Se scad 140,00 lei"); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(0)
        r.onNode(hasSetTextAction() and hasText("280,00")).performClick().performTextReplacement("300,50"); apasa("Salvează"); r.waitForIdle()
        assertEquals(Bani(30_050), d.evidenta!!.registru.operatiuni.first { it.document == "BON-7" }.suma); exista("Registru")
        deruleaza("Petrol Vest SRL"); r.onAllNodesWithText("Petrol Vest SRL").onFirst().performClick(); r.waitForIdle(); exista("300,50"); simbol("Șterge"); exista("Ștergi operațiunea?"); poza("10-sterge"); r.onAllNodes(hasText("Șterge") and hasClickAction()).onLast().performClick(); r.waitForIdle()
        assertTrue(d.evidenta!!.registru.operatiuni.none { it.document == "BON-7" })
        simbol("Luna precedentă"); exista("Noiembrie 2026"); simbol("Acțiuni"); apasa("Închide luna"); exista("Închizi luna noiembrie 2026?"); r.onAllNodes(hasText("Închide luna") and hasClickAction()).onLast().performClick(); r.waitForIdle()
        assertTrue(d.evidenta!!.registru.esteInchisa(2026, 11)); exista("lună închisă")
    }
    @Test fun adaugaIncasare() {
        val d = porneste(); val n = d.evidenta!!.registru.operatiuni.size
        simbol("Adaugă"); apasa("Încasare"); r.waitForIdle(); r.onNodeWithText("Salvează încasarea").assertIsNotEnabled()
        r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("1.234,56"); r.onNode(hasSetTextAction() and hasText("Număr")).performTextInput("MD-99"); r.onNode(hasSetTextAction() and hasText("Client")).performTextInput("Client Nou SRL"); poza("11-incasare")
        apasa("Salvează încasarea"); r.waitForIdle()
        r.onNodeWithText("lună deschisă", substring = true).assertExists()   // registrul se deschide singur, cu ce s-a salvat
        assertEquals(n + 1, d.evidenta!!.registru.operatiuni.size); assertEquals(Bani(123_456), d.evidenta!!.registru.operatiuni.last().suma)
    }
    /** Aceeași factură, a doua oară: nu se mai adaugă, iar omul o vede pe prima. */
    @Test fun dublura() {
        val d = porneste(); val n = d.evidenta!!.registru.operatiuni.size
        fun adauga() { simbol("Adaugă"); apasa("Încasare"); r.waitForIdle(); for ((c, t) in listOf("Suma, lei" to "1.234,56", "Număr" to "MD-99", "Client" to "Client Nou SRL")) r.onNode(hasSetTextAction() and hasText(c)).performTextInput(t); apasa("Salvează încasarea"); r.waitForIdle() }
        adauga(); assertEquals(n + 1, d.evidenta!!.registru.operatiuni.size)
        adauga(); r.onNodeWithText("O ai deja în registru").assertExists(); poza("11b-dublura"); apasa("Arată-mi-o"); r.waitForIdle()
        assertEquals(n + 1, d.evidenta!!.registru.operatiuni.size); r.onNodeWithText("Venit din activitate").assertExists()
    }
    /** Copiile se șterg singure, iar omul află. */
    @Test fun copiiSterse() {
        val d = porneste(); val n = d.evidenta!!.registru.operatiuni.size
        r.runOnIdle { repeat(3) { d.modifica { x -> x.incasare(d.azi, "MD-99", "Client Nou SRL", Bani(123_456), Mod.banca).first } }; d.curataCopiile() }; r.waitForIdle()
        assertEquals(n + 1, d.evidenta!!.registru.operatiuni.size); r.onNodeWithText("Am șters 2 copii din registru: MD-99, Client Nou SRL. A rămas câte una singură.").assertExists(); poza("11c-copii")
    }
    @Test fun adaugaPlata() {
        val d = porneste(); simbol("Adaugă"); apasa("Plată"); r.waitForIdle()
        r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("7200"); deruleaza("Categorie"); r.onNodeWithText("Categorie").performClick(); r.onNodeWithText("Echipament").performScrollTo().performClick(); deruleaza("De la 5.000 lei se scade treptat"); deruleaza("Amortizare: 36 de luni"); poza("12-plata")
        simbol("Înapoi"); exista("Renunți la modificări?"); apasa("Renunță la ele"); r.waitForIdle(); assertEquals(Demo.evidenta, d.evidenta)
    }
    @Test fun taxeSiDeclaratie() { porneste(); apasa("Taxe"); exista("${Demo.evidenta.taxe(2026)!!.total.text} lei"); poza("13-taxe"); deruleaza("Declarația unică"); apasa("Declarația unică"); exista("Bază CASS"); poza("14-declaratie") }
    @Test fun termeneSiGhiduri() {
        val d = porneste(); apasa("Taxe"); apasa("Termene"); poza("15-termene"); r.onNode(hasText("D301, TVA", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); poza("16-d301"); exista("65,52 lei"); deruleaza("TVA datorat"); exista("65,52"); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(0)
        apasa("Am făcut tot"); r.waitForIdle(); assertTrue(d.evidenta!!.termene(2026).any { it.fel == Termen.Fel.d301 && d.evidenta!!.esteGata(it) })
        simbol("Înapoi"); deruleaza("Cum fac?"); apasa("Cum fac?"); r.waitForIdle(); apasa("Ce fac în fiecare lună"); exista("Importă extrasul bancar al lunii"); poza("03-subiect"); simbol("Înapoi"); r.waitForIdle(); poza("17-cum-fac"); r.onNode(hasSetTextAction()).performTextInput("strainatate"); r.waitForIdle(); exista("Cumpăr din străinătate"); r.onAllNodesWithText("Abia am început").assertCountEquals(0)
    }
    @Test fun inventar() { porneste(); apasa("Taxe"); apasa("Termene"); r.waitForIdle(); r.onNode(hasText("Inventar pe 2026") and hasClickAction()).performClick(); apasa("Completează și fă PDF-ul"); exista("Sold în bancă"); poza("18-inventar") }
    @Test fun setari() {
        val d = porneste(); simbol("Setări"); poza("19-setari"); apasa("Situația ta și salarii"); r.waitForIdle(); r.onNode(hasSetTextAction() and hasText("Salarii brute", substring = true)).performTextInput("60000"); deruleaza("Pensionar"); r.onNode(hasText("Pensionar") and isToggleable()).performClick(); apasa("Salvează"); r.waitForIdle()
        assertEquals(Bani.lei(60_000), d.evidenta!!.salarii(2026)); assertTrue(d.evidenta!!.persoana.pensionar)
    }
    @Test fun stergeTot() { val d = porneste(); simbol("Setări"); deruleaza("Șterge toate datele"); apasa("Șterge toate datele"); r.onNode(hasText("Șterge tot") and hasClickAction()).assertIsNotEnabled(); apasa("Am înțeles că nu se mai pot recupera"); apasa("Șterge tot"); r.waitForIdle(); assertNull(d.evidenta); r.onNode(hasSetTextAction()).assertExists(); exista("Continuă") }
    @Test fun pornire() {
        val d = porneste(null); poza("20-pornire"); r.onNodeWithText("Continuă").assertIsNotEnabled(); r.onNode(hasSetTextAction()).performTextInput("Ion Test II"); r.onNode(hasText("II") and hasClickAction()).performScrollTo().performClick(); r.onNodeWithText("Continuă").performScrollTo(); apasa("Continuă"); r.waitForIdle(); r.onNode(hasText("Angajat") and hasClickAction()).performScrollTo().performClick(); poza("21-pornire-3"); r.onNodeWithText("Începe").performScrollTo(); apasa("Începe"); r.waitForIdle()
        assertEquals(Profil(Forma.ii, Regim.real), d.evidenta!!.profil); assertEquals(Bani.lei(24_300), d.evidenta!!.salarii(2026)); exista("Bine ai venit"); exista("Ion Test II")
    }
    @Test fun oblio() {
        val d = porneste { runBlocking { it.noiOblio = ImportOblio.din(it.oblio.facturi("x", "1", Demo.azi, Demo.azi), it.evidenta!!.registru, 2026, Demo.azi) } }
        r.onNodeWithText("Încasări noi în Oblio: 2").performScrollTo().performClick(); poza("22-oblio-conectare")
        r.onNode(hasSetTextAction() and hasText("Emailul din Oblio")).performTextInput("a@b.ro"); r.onNode(hasSetTextAction() and hasText("Cheia secretă API")).performTextInput("gresita"); apasa("Conectează"); r.waitForIdle(); exista("Oblio nu a acceptat"); apasa("OK")
        r.onNode(hasSetTextAction() and hasText("Cheia secretă API")).performTextReplacement("cheie"); apasa("Conectează"); r.waitForIdle(); simbol("Caută din nou"); r.waitForIdle(); poza("23-oblio"); apasa("2025"); r.waitForIdle(); exista("Nu există încasări pentru 2025."); apasa("Toate"); r.waitForIdle(); apasa("Importă 2 încasări"); r.waitForIdle()
        assertEquals(2, d.evidenta!!.registru.operatiuni.count { it.sursa?.startsWith("oblio:") == true })
    }
    private fun cuFacturi(o: OblioDemo, plus: (Depozit) -> Unit = {}): Depozit {
        val d = Depozit(Demo.evidenta, Demo.azi, null, null, oblio = o.client).also { it.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))); runBlocking { it.reiaFacturi() }; plus(it) }
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
        return d
    }
    @Test fun facturiNeplatite() {
        val o = OblioDemo(); val d = cuFacturi(o)
        r.onNodeWithText("Cine îți e dator").performScrollTo(); exista("De încasat"); exista("3.000,00"); exista("Întârzie 3 zile"); poza("30-acasa-facturi"); r.onNode(hasText("Toate") and hasClickAction() and hasAnySibling(hasText("Cine îți e dator"))).performClick(); r.waitForIdle(); exista("Întârzie 3 zile"); exista("3.000,00 lei"); poza("31-facturi")
        r.onAllNodesWithText("Atelier Brad SRL").onFirst().performClick(); r.waitForIdle(); exista("Trimite un mesaj de reamintire"); poza("32-factura"); apasa("Trece încasarea"); r.waitForIdle()
        r.onNode(hasSetTextAction() and hasText("3.000,00")).performTextReplacement("9000"); foaie("Trece încasarea"); r.waitForIdle(); exista("Suma e mai mare"); apasa("OK")
        r.onNode(hasSetTextAction() and hasText("9000")).performTextReplacement("3000"); foaie("Trece încasarea"); r.waitForIdle()
        assertEquals(Bani.lei(3000), d.evidenta!!.registru.operatiuni.last().suma); assertEquals("MD 0053", d.evidenta!!.registru.operatiuni.last().document); assertTrue(o.cereri.single().startsWith("PUT docs/invoice/collect cif=1&seriesName=MD&number=0053&collect[type]=Ordin de plata")); exista("Toate sunt plătite")
    }
    @Test fun facturaNoua() {
        val o = OblioDemo(); val d = cuFacturi(o); apasa("Facturi"); r.waitForIdle(); apasa("Nouă"); r.waitForIdle(); apasa("Studio Nord SRL"); exista("Schimbă")
        r.onNode(hasSetTextAction() and hasText("Pentru ce")).performTextInput("Design"); apasa("Emite factura"); exista("Scrie suma."); apasa("OK"); r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("1.500,50"); poza("33-factura-noua")
        // Oblio emite, dar răspunsul se pierde: factura se regăsește, nu se emite din nou.
        o.pica = true; apasa("Emite factura"); exista("Emiți factura?"); foaie("Emite"); r.waitForIdle(); exista("Oblio nu a răspuns. Apasă"); apasa("OK"); apasa("Verifică factura"); r.waitForIdle(); exista("Factura MD 0055 e emisă și trimisă în SPV."); poza("34-emisa"); apasa("Gata"); r.waitForIdle()
        assertEquals(1, o.cereri.count { it.startsWith("POST docs/invoice ") }); assertTrue("\"price\":1500.5" in o.cereri[0]); assertTrue(o.cereri[1].startsWith("POST docs/einvoice cif=1&seriesName=MD&number=0055")); assertEquals(Bani(450_050), FacturaDeIncasat.totalLei(d.deIncasat)); exista("4.500,50 lei")
    }
    @Test fun extrasLegatDeFactura() {
        val o = OblioDemo(); val d = Depozit(Demo.evidenta, Demo.azi, null, null, oblio = o.client).also { it.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))) }
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ExtrasEcran(rememberNavController(), DemoExtras.text + "21.12.2026;Atelier Brad;plata;;3.000,00;R9\n") } } }; r.waitForIdle()
        deruleaza("Plătește MD 0053"); poza("35-extras-factura"); apasa("Importă 3 mișcări"); r.waitForIdle()
        assertTrue(d.evidenta!!.registru.operatiuni.any { it.document == "MD 0053" && it.sursa!!.startsWith("banca:") }); assertTrue("collect[documentNumber]=R9&collect[value]=3000.00&collect[issueDate]=2026-12-21" in o.cereri.single()); assertTrue(d.deIncasat.isEmpty())
    }
    @Test fun extras() {
        val d = Depozit(Demo.evidenta, Demo.azi, null, null)
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ExtrasEcran(rememberNavController(), DemoExtras.text) } } }
        exista("Alege categoria"); poza("24-extras"); deruleaza("Pare să fie deja în registru"); deruleaza("Recunoscute"); deruleaza("Atelier Lemn SRL"); r.onNodeWithText("Atelier Lemn SRL").performClick(); r.waitForIdle(); poza("25-ce-este")
        r.onNode(hasText("Materiale și marfă") and hasClickAction()).performClick(); apasa("Gata"); r.waitForIdle(); exista("Importă 3 mișcări")
    }
    private fun cuCont(s: StareCont?, e: Evidenta? = Demo.evidenta): Depozit { val d = Depozit(e, Demo.azi, null, null, Cont(null, "http://127.0.0.1:1").apply { stare = s }); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; return d }
    private val acum get() = System.currentTimeMillis() / 1000
    @Test fun intrare() { cuCont(null, null); poza("27-intrare"); r.onNodeWithText("Continuă cu emailul").assertIsNotEnabled(); r.onNode(hasSetTextAction()).performTextInput("ana@exemplu.ro"); r.onNodeWithText("Continuă cu emailul").assertIsEnabled() }
    @Test fun intrareGoogle() { val d = Depozit(null, Demo.azi, null, null, Cont(null, "http://127.0.0.1:1")); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Intrare(cuGoogle = true, cuCod = false) } } }; r.onNodeWithText("Continuă cu Google").assertIsEnabled(); r.onAllNodesWithText("Continuă cu emailul").assertCountEquals(0); poza("31-intrare-google") }
    @Test fun perioadaGratuita() { cuCont(StareCont("ana@exemplu.ro", acum + 20 * 3600 + 60, true, false, false)); exista("Perioada gratuită: încă 20 de ore"); r.onNodeWithText("Perioada gratuită: încă 20 de ore").performScrollTo().performClick(); exista("249,99 lei"); exista("29,99 lei"); poza("28-abonament"); simbol("Înapoi"); simbol("Setări"); exista("ana@exemplu.ro"); poza("29-setari-cont") }
private fun stareCont(stare: String, pana: Long, seOpreste: Boolean = false, anual: Boolean = true) = StareCont("ana@exemplu.ro", pana, false, stare == "proba" || stare == "activ", seOpreste, stare, anual, acum + 86_000)
    @Test fun dupaPerioadaGratuita() { val d = cuCont(StareCont("ana@exemplu.ro", acum - 60, true, false, false)); exista("Contul este închis"); r.onAllNodesWithText("Registru").assertCountEquals(0); assertThrows(EroareCuMesaj::class.java) { d.modifica { it } } }
    @Test fun cardIntai() { cuCont(stareCont("nou", 0), null); exista("Azi plătești"); exista("0 lei"); exista("Mâine, la"); r.onAllNodesWithText("Ce formă ai?").assertCountEquals(0); poza("36-card-intai"); apasa("O lună"); r.onAllNodesWithText("29,99 lei", substring = true).assertCountEquals(1); r.onAllNodes(hasContentDescription("29,99 lei", substring = true) or hasText("29,99", substring = true)).assertCountEquals(2); r.onNodeWithText("Începe gratuit").performScrollTo().assertIsEnabled() }
    @Test fun probaCuCard() { cuCont(stareCont("proba", acum + 89_000)); exista("se plătesc 249,99 lei. Vezi sau oprește."); r.onNode(hasText("Gratuit încă", substring = true)).performScrollTo().performClick(); r.waitForIdle(); exista("Gratuit până"); exista("După aceea se plătesc 249,99 lei pentru un an."); poza("37-proba"); apasa("Oprește, nu vreau să plătesc"); exista("Oprești abonamentul?"); poza("38-opreste") }
    @Test fun plataPicata() { cuCont(stareCont("picata", 0, anual = false)); exista("Plata de 29,99 lei nu a trecut."); exista("Plătește 29,99 lei pe lună"); exista("Plătește 249,99 lei pe an"); r.onAllNodesWithText("Studio Nord SRL").assertCountEquals(0); poza("39-inchis"); r.onNodeWithText("Șterge contul").performScrollTo().performClick(); r.waitForIdle(); exista("Am înțeles că nu se mai pot recupera") }
    @Test fun faraInternetDupaTermen() { cuCont(stareCont("proba", acum - 5)); exista("Nu știm încă dacă plata a trecut"); exista("Verifică din nou") }
    @Test fun administrare() {
        val cereri = java.util.concurrent.CopyOnWriteArrayList<String>()
        val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x ->
            val corp = x.requestBody.readBytes().decodeToString(); cereri += "${x.requestMethod} ${x.requestURI} $corp"
            val b = when (x.requestURI.path) {
                "/admin" -> if ("exemplu=1" in x.requestURI.query) PANOU else """{"cifre":[{"nume":"Venit pe lună","valoare":"50,82 lei","detaliu":"1 pe lună, 1 pe an. Înainte de comisioane și taxe."},{"nume":"Conturi noi în 7 zile","valoare":"2"}],"filtre":[{"cheie":"","nume":"Toate","n":2},{"cheie":"activ","nume":"Abonat","n":1},{"cheie":"picata","nume":"Plată picată","n":1},{"cheie":"nou","nume":"Fără card","n":0}],"conturi":[{"id":"a-1","email":"maria@exemplu.ro","stare":"activ","stareText":"Abonat","detaliu":"Din 29 decembrie 2026"},{"id":"a-2","email":"ion@exemplu.ro","stare":"picata","stareText":"Plată picată","detaliu":"Din 28 decembrie 2026"}],"total":2,"perioade":[{"cheie":"7","nume":"7 zile"},{"cheie":"30","nume":"30 de zile"}],"grafice":[{"cheie":"incasari","tip":"coloane","titlu":"Încasări","total":"0,00 lei","detaliu":"În ultimele 30 de zile","gol":"Prima încasare apare aici.","puncte":[{"nume":"29 dec.","valoare":0,"text":"0,00 lei"},{"nume":"30 dec.","valoare":0,"text":"0,00 lei"}]}]}"""
                "/admin/cont" -> """{"id":"a-1","email":"maria@exemplu.ro","stare":"activ","stareText":"Abonat","zile":{"acum":7,"min":0,"max":3650,"text":"Acum e gratuit până pe 6 ianuarie."},"vedere":{"email":"maria@exemplu.ro","accesPana":4102444800,"proba":false,"abonament":false,"seOpreste":false,"stare":"gratuit","plan":null,"seTaxeaza":0,"revizie":0},"randuri":[{"nume":"Stare","valoare":"Abonat"},{"nume":"Abonament","valoare":"249,99 lei, pe an"}],"actiuni":[{"cheie":"opreste","nume":"Oprește reînnoirea","intrebare":"Nu se mai iau bani.","periculos":false},{"cheie":"sterge","nume":"Șterge contul","intrebare":"Nu se pot recupera.","periculos":true}],"plati":[{"nume":"30 decembrie 2026","valoare":"249,99 lei","detaliu":"plătit"}]}"""
                else -> """{"mesaj":"Abonamentul nu se mai reînnoiește."}"""
            }.encodeToByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) }
        }; start() }
        try {
            fun astept(t: String) = r.waitUntil("nu apare: $t", 10_000) { r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            val d = Depozit(null, Demo.azi, null, null, Cont(null, "http://127.0.0.1:${s.address.port}").apply { stare = StareCont("sef@exemplu.ro", acum + 9e8.toLong(), false, true, false, "activ", admin = true) })
            r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
            astept("50,82 lei"); poza("37a-panou-gol"); apasa("Clienți, 2"); astept("maria@exemplu.ro"); r.onAllNodesWithText("Fără card 0").assertCountEquals(0); r.onAllNodesWithText("Ce formă ai?").assertCountEquals(0); poza("37-administrare"); apasa("maria@exemplu.ro"); astept("249,99 lei, pe an"); poza("38-client")
            apasa("Oprește reînnoirea"); exista("Nu se mai iau bani."); r.onAllNodes(hasText("Oprește reînnoirea") and hasClickAction()).onLast().performClick(); r.waitUntil(10_000) { cereri.any { it.startsWith("POST /admin/actiune") && "opreste" in it && "a-1" in it } }
            r.waitUntil(10_000) { r.onAllNodes(hasText("Salvează zilele") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; apasa("3 zile"); poza("38b-zile"); apasa("Salvează zilele"); r.waitUntil(10_000) { cereri.any { "gratuit-3" in it } }; r.waitForIdle()
            // Aplicația clientului, cu date inventate. O plată adăugată acolo nu ajunge nicăieri.
            apasa("Vezi ca el"); astept("Așa vede maria@exemplu.ro"); astept("după taxe"); val n = cereri.size; apasa("Registru"); astept("Studio Nord SRL"); assertEquals(n, cereri.size); assertNull(d.evidenta); apasa("Ieși"); r.waitForIdle(); r.onAllNodesWithText("Așa vede", substring = true).assertCountEquals(0)
            simbol("Înapoi"); astept("Fac și evidența mea"); apasa("Fac și evidența mea"); astept("Scrii CUI-ul")
        } finally { s.stop(0) }
    }
    private val PANOU by lazy { ProcessBuilder("node", "--input-type=module", "-e", "import('./src/panou.js').then(({panou,exemplu})=>{const t=1798648785;console.log(JSON.stringify({...panou(exemplu(t),t,30,{activ:'Abonat',proba:'În cele 24 de ore',picata:'Plată picată',gratuit:'Acces gratuit',nou:'Fără card',incheiat:'Închis'}),exemplu:true,filtre:[],conturi:[],total:0}))})").directory(File("../../Server")).start().inputStream.bufferedReader().readText() }
    @Test fun pornireDupaCUI() {
        val cereri = java.util.concurrent.CopyOnWriteArrayList<String>()
        val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x -> val corp = x.requestBody.readBytes().decodeToString(); cereri += corp
            val b = (if ("10000008" in corp) """{"cui":"10000008","denumire":"EXEMPLU SRL","nume":"Exemplu Srl","forma":null,"regCom":"J2020000001057","adresa":"JUD. BIHOR","caen":"6210","deLa":"2020-01-01","potrivit":false,"mesaj":"Acest CUI este al unei firme. ȚinCont este pentru PFA, II, IF și cabinete, nu pentru SRL."}"""
                else """{"cui":"12345674","denumire":"MARIN ANA CABINET MEDICAL","nume":"Marin Ana Cabinet Medical","forma":"cabinet","regCom":"","adresa":"JUD. BIHOR, MUN. ORADEA, STR. EXEMPLU, NR.1","caen":"8621","deLa":"2024-05-01","potrivit":true}""").encodeToByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }; start() }
        try {
            fun astept(t: String) = r.waitUntil("nu apare: $t", 10_000) { r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            val d = Depozit(null, Demo.azi, null, null, Cont(null, "http://127.0.0.1:${s.address.port}").apply { stare = StareCont("ana@exemplu.ro", acum + 86_400, false, true, false, "activ") })
            r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
            exista("Scrii CUI-ul"); r.onNodeWithText("Caută").assertIsNotEnabled(); poza("40-cui"); r.onNode(hasSetTextAction()).performTextInput("10000008"); apasa("Caută"); astept("nu pentru SRL"); r.onAllNodesWithText("Da, e activitatea mea").assertCountEquals(0); r.onAllNodesWithText("Completez singur").assertCountEquals(0); poza("40a-srl")
            r.onNode(hasSetTextAction()).performTextReplacement("12345674"); apasa("Caută"); astept("Marin Ana Cabinet Medical"); exista("JUD. BIHOR, MUN. ORADEA"); poza("40b-gasit"); r.onNodeWithText("Da, e activitatea mea").performScrollTo(); apasa("Da, e activitatea mea"); r.onNodeWithText("Continuă").performScrollTo(); apasa("Continuă"); exista("doar în sistem real"); r.onNodeWithText("Începe").performScrollTo(); apasa("Începe"); r.waitUntil(10_000) { d.evidenta != null }
            val e = d.evidenta!!; assertEquals("Marin Ana Cabinet Medical", e.nume); assertEquals(Forma.cabinet, e.profil.forma); assertEquals("12345674", e.firma!!.cui); assertEquals("MARIN ANA CABINET MEDICAL, CUI 12345674, JUD. BIHOR, MUN. ORADEA, STR. EXEMPLU, NR.1", e.antet); assertEquals(e, Evidenta.dinJson(e.json()))
        } finally { s.stop(0) }
    }
    @Test fun panouPlin() {
        val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { createContext("/") { x -> val b = (if ("exemplu=1" in x.requestURI.query) PANOU else PANOU.replace(",\"exemplu\":true", "")).encodeToByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }; start() }
        try {
            fun astept(t: String) = r.waitUntil("nu apare: $t", 10_000) { r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            val d = Depozit(null, Demo.azi, null, null, Cont(null, "http://127.0.0.1:${s.address.port}").apply { stare = StareCont("sef@exemplu.ro", acum + 9e8.toLong(), false, true, false, "activ", admin = true) })
            r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
            astept("Vezi cu date de exemplu"); apasa("Vezi cu date de exemplu"); astept("Date de exemplu. Nu sunt clienții tăi."); poza("39-panou"); deruleaza("Clienți noi"); val c = r.onNode(hasContentDescription("Clienți noi:", substring = true)); c.performTouchInput { down(center); up() }; r.waitUntil(10_000) { r.onAllNodes(hasText("16 dec.")).fetchSemanticsNodes().size >= 2 }; poza("39a-panou-atins"); deruleaza("Unde sunt clienții"); poza("39b-panou-jos")
            r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(0); apasa("Arată datele mele"); astept("Vezi cu date de exemplu")
        } finally { s.stop(0) }
    }
    @Test fun butonulDinEmailDeschideAbonamentul() { val d = cuCont(StareCont("ana@exemplu.ro", acum + 30 * 86400, false, true, false)); r.runOnIdle { d.ecranCerut = "abonament" }; r.waitForIdle(); exista("Retrage-te din contract"); r.runOnIdle { assertNull(d.ecranCerut) } }
    @Test fun abonat() { cuCont(StareCont("ana@exemplu.ro", acum + 30 * 86400, false, true, false)); simbol("Setări"); apasa("Abonament"); exista("Retrage-te din contract"); poza("30-abonat") }
    @Test fun norma() { porneste(Demo.evidenta.copy(profil = Profil(Forma.pfa, Regim.norma), norme = mapOf(2026 to Bani.lei(52_000)))); exista("22.550,00 lei"); exista("din plafonul de 25.000 euro"); poza("26-norma") }
    @Test fun versiuneNoua() {
        val u = "https://tincont.electrofield.ro/descarca"; fun v(n: Int, p: String) = """{"versiune":$n,"pagina":"$p"}"""
        assertEquals(u, Actualizare.maiNoua(v(9, u), 8)); assertNull(Actualizare.maiNoua(v(9, u), 9)); assertNull(Actualizare.maiNoua("{}", 1)); assertNull(Actualizare.maiNoua(v(9, "https://altundeva.ro/x"), 1))
    }
}
