package ro.evidentapfa.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Abonamentul luat de pe iPhone, văzut pe Android: se vede până când ține, dar de aici nu se plătește și nu se oprește. */
@RunWith(RobolectricTestRunner::class)
class AppleTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val s = ServerFals(); @After fun opreste() = s.opreste()
    private val acum get() = System.currentTimeMillis() / 1000
    private fun json(stare: String, pana: Long, sursa: String?, seOpreste: Boolean = false) = """{"id":"cont-a","email":"ana@exemplu.ro","accesPana":$pana,"proba":false,"abonament":${stare == "activ" || stare == "proba"},"seOpreste":$seOpreste,"stare":"$stare","plan":"lunar","seTaxeaza":0${sursa?.let { ",\"sursa\":\"$it\"" }.orEmpty()},"revizie":0}"""
    private fun cont(stare: String, pana: Long, sursa: String? = "apple", seOpreste: Boolean = false) = Cont(null, this.s.adresa).apply { this.stare = StareCont("ana@exemplu.ro", pana, false, pana > acum, seOpreste, stare, false, pana, id = "cont-a", sursa = sursa) }
    private fun arata(c: Cont) { val d = Depozit(Demo.evidenta, Demo.azi, null, null, c); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); d.takeIf { c.acces }?.let { r.runOnIdle { it.ecranCerut = "abonament" } }; r.waitForIdle() }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun poza(nume: String) { r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun faraStripe() { for (t in listOf("Stripe", "lei pe", "29,99", "249,99", "Plățile tale", "Cardul", "Retrage-te", "Oprește reînnoirea", "Oprește, nu vreau")) assertFalse(t, are(t)); assertTrue(s.cereri.none { it.ruta == "GET /plati" }) }

    @Test fun activ() { arata(cont("activ", acum + 30 * 86_400)); assertTrue(are("Abonament din App Store, activ")); assertTrue(are("până pe\n${ziua(acum + 30 * 86_400)}")); assertTrue(are("Îl oprești de pe iPhone, din Abonamente")); faraStripe(); poza("80-apple-activ") }
    @Test fun oprit() { arata(cont("activ", acum + 30 * 86_400, seOpreste = true)); assertTrue(are("Abonament din App Store, oprit")); assertTrue(are("Îl repornești de pe iPhone")); faraStripe() }
    @Test fun proba() { arata(cont("proba", acum + 2 * 86_400)); assertTrue(are("Zile gratuite din App Store")); assertTrue(are("După aceea Apple ia plata pentru o lună.")); faraStripe(); poza("81-apple-proba") }
    /** Pe Acasă, anunțul nu spune un preț pe care nu îl știm. */
    @Test fun anuntul() { val d = Depozit(Demo.evidenta, Demo.azi, null, null, cont("proba", acum + 2 * 86_400)); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); assertTrue(are("începe plata prin App Store")); assertFalse(are("se plătesc 29,99")) }
    @Test fun plataPicata() { arata(cont("picata", 0)); assertTrue(are("Plata din App Store nu a trecut.")); assertTrue(are("Verifică din nou")); assertFalse(are("Plătește")); assertTrue(are("Ca să plătești aici cu cardul")); poza("82-apple-picata") }
    /** Zile date de administrator peste plata picată: nici atunci nu se plătește a doua oară. */
    @Test fun picataCuZileGratuite() { arata(cont("gratuit", acum + 5 * 86_400)); assertTrue(are("Plata din App Store nu a trecut")); assertTrue(are("Ai acces gratuit, încă 5 zile.")); assertFalse(are("Continuă la plată")); faraStripe() }
    /** Răspunsul adevărat al serverului, același ca în probele lui. */
    @Test fun picataCuZileGratuiteDeLaServer() { val c = cont("picata", 0); s.da("GET /cont", File("../core/src/test/resources/raspuns-apple-gratuit.json").readText()); runBlocking { c.improspateaza() }; assertTrue(c.stare!!.apple); arata(c); assertTrue(are("Plata din App Store nu a trecut")); assertFalse(are("Continuă la plată")) }
    @Test fun stergereaCuPlataPicataSiZileGratuite() { sterge(cont("gratuit", acum + 5 * 86_400)); assertTrue(are("Apple ia banii în continuare")) }
    /** Zile gratuite peste un abonament lunar: se arată data plății de la Apple, nu cât ține accesul. */
    @Test fun dataPlatii() { val c = cont("activ", acum + 365 * 86_400); c.stare = c.stare!!.copy(seTaxeaza = acum + 30 * 86_400); arata(c); assertTrue(are("până pe\n${ziua(acum + 30 * 86_400)}")); assertFalse(are(ziua(acum + 365 * 86_400))) }
    /** Abonamentul de la Apple s-a terminat: se poate plăti aici, cu cardul. */
    @Test fun incheiat() { arata(cont("incheiat", 0)); assertTrue(are("Plătește 249,99 lei pe an")); assertTrue(are("Plătește 29,99 lei pe lună")) }
    private fun sterge(c: Cont) { val d = Depozit(Demo.evidenta, Demo.azi, null, null, c); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { StergeTotEcran(androidx.navigation.compose.rememberNavController()) } } }; r.waitForIdle() }
    @Test fun stergereaAvertizeaza() { sterge(cont("activ", acum + 30 * 86_400)); assertTrue(are("Abonamentul din App Store nu se oprește de aici")); assertTrue(are("Apple ia banii în continuare")); assertFalse(are("care se oprește pe loc")); poza("83-apple-sterge") }
    @Test fun stergereaCuUnulOprit() { sterge(cont("activ", acum + 30 * 86_400, seOpreste = true)); assertFalse(are("Apple ia banii")); assertFalse(are("care se oprește pe loc")) }
    @Test fun stergereaCuStripe() { sterge(cont("activ", acum + 30 * 86_400, "stripe")); assertTrue(are("abonamentul, care se oprește pe loc")); assertFalse(are("App Store")) }

    /** Pe contul închis nu s-au cerut încă facturile, dar ștergerea le ia și pe ele. */
    @Test fun stergereaSpuneDeFacturi() {
        s.pica("GET /facturare", 503, "Fără server."); val c = cont("incheiat", 0); sterge(c); assertTrue(are("facturile făcute aici, dacă ai")); assertFalse(are("clienții și produsele"))
    }
    @Test fun stergereaStieDeFacturi() { s.da("GET /facturare", Macheta.facturare); sterge(cont("incheiat", 0)); r.waitUntil(10_000) { are("facturile făcute aici, clienții și produsele") } }

    /** Telefonul nu știa încă de abonamentul de pe iPhone: omul citește de ce nu s-a putut, iar butoanele cardului dispar. */
    @Test fun refuzulPuneEcranulLaZi() {
        val pana = acum + 30 * 86_400; s.da("GET /plati", """{"card":"","plati":[]}"""); s.pica("POST /retragere", 409, "Abonamentul e din App Store. Îl oprești de pe iPhone, din Abonamente."); s.da("GET /cont", json("activ", pana, "apple"))
        arata(cont("activ", pana, null)); r.onAllNodes(hasText("Retrage-te din contract") and hasClickAction()).onFirst().performScrollTo().performClick(); r.waitForIdle(); r.onAllNodes(hasText("Retrage-mă") and hasClickAction()).onLast().performClick()
        r.waitUntil(10_000) { are("Abonamentul e din App Store.") && are("Abonament din App Store, activ") }; assertFalse(are("Retrage-te din contract")); poza("84-apple-409")
    }
    @Test fun toateRefuzurileAjungLaOm() {
        for (c in listOf("/plata", "/portal", "/opreste", "/reia", "/retragere")) s.pica("POST $c", 409, "Din App Store."); val c = cont("activ", acum + 9_999, null)
        for (f in listOf<suspend () -> Unit>({ c.adresaPlata(true) }, { c.adresaPortal() }, { c.opreste(true) }, { c.opreste(false) }, { c.retrage() })) { s.da("GET /cont", json("activ", acum + 9_999, "apple")); c.stare = c.stare!!.copy(sursa = null)
            assertEquals("Din App Store.", assertThrows(Cont.Refuz::class.java) { runBlocking { f() } }.message); assertEquals("apple", c.stare!!.sursa) }
        // Fără răspuns la împrospătare, rămâne mesajul serverului.
        s.pica("GET /cont", 503, "Alt mesaj."); assertEquals("Din App Store.", assertThrows(Cont.Refuz::class.java) { runBlocking { c.retrage() } }.message)
    }
    /** Serverul și fișierul mai vechi nu au câmpul. Cel nou rămâne și după repornirea aplicației. */
    @Test fun sursaSePastreaza() {
        val ctx = ContextFals("apple"); val pana = acum + 9_999; fun cont() = Cont(ctx, s.adresa, SeifFals(ctx))
        for ((x, apple) in listOf(null to false, "stripe" to false, "apple" to true)) { s.da("POST /intra", """{"token":"cheie","cont":${json("activ", pana, x)}}"""); runBlocking { cont().intra("ana@exemplu.ro", "123456", false) }; val c = cont(); assertEquals(x, c.stare!!.sursa); assertEquals(apple, c.stare!!.apple); assertEquals("data plății lipsește la Apple", if (apple) pana else 0L, c.stare!!.seTaxeaza) }
        val f = File(ctx.noBackupFilesDir, "cont.json"); f.writeText(org.json.JSONObject(f.readText()).also { it.getJSONObject("stare").remove("sursa") }.toString()); val c = cont(); assertNotNull(c.stare); assertNull(c.stare!!.sursa); assertFalse(c.stare!!.apple)
    }
}
