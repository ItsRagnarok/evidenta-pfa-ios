package ro.evidentapfa.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast
import ro.evidentapfa.core.*
import java.io.File

/** Greșelile găsite pe iPhone și în browser, căutate și aici: aceeași purtare și aceleași texte pe toate trei. */
@RunWith(RobolectricTestRunner::class)
class ParitateTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val bucati = CititorBon.bucati; private val s = Macheta.server(); @After fun opreste() { CititorBon.bucati = bucati; s.opreste() }
    private var azi = Zi(2027, 1, 1); private val ctx = ContextFals("paritate"); private var inchis by mutableStateOf(false)
    private var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun p(z: Zi, d: String, n: String, b: Long, sursa: String? = null, c: Categorie = Categorie.servicii, o: Origine = Origine.romania): Int { val (x, i) = e.plata(z, d, n, Bani(b), Mod.banca, c, sursa = sursa, origine = o); e = x; return i }
    private fun i(z: Zi, d: String, n: String, b: Long, sursa: String? = null): Int { val (x, i) = e.incasare(z, d, n, Bani(b), Mod.banca, sursa = sursa); e = x; return i }
    private fun depozit(cont: Cont = Cont(null, ""), oblio: ClientOblio = ClientOblio()) = Depozit(e, azi, ctx.filesDir, null, cont, oblio, seifCitiri = SeifFals(ctx))
    private fun cuFacturi(oblio: ClientOblio = ClientOblio()) = depozit(Macheta.cont(s), oblio).also { runBlocking { it.iaFacturare(); it.reiaProprii(); it.iaEmise("factura"); it.iaPrimite() } }
    private fun arata(d: Depozit): Depozit { r.setContent { Tema(inchis) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); return d }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun nod(t: String) = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()
    private fun sePoate(t: String) = r.onAllNodes(nod(t)).fetchSemanticsNodes().isNotEmpty()
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { sePoate(t) }; r.onAllNodes(nod(t)).onLast().performClick(); r.waitForIdle() }
    private fun lista(t: String) { r.waitUntil("nu e în listă: $t", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isSuccess }; r.waitForIdle() }
    private fun inLista(t: String) = are(t) || runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isSuccess
    private fun sus() { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0); r.waitForIdle() }
    private fun scrie(c: String, t: String) { val m = hasSetTextAction() and hasText(c); runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m) }; r.onAllNodes(m).onLast().performTextReplacement(t); r.waitForIdle() }
    private fun poza(nume: String) { for ((x, i) in listOf("" to false, "-intunecat" to true)) { inchis = i; r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "paritate/$nume$x.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }; inchis = false; r.waitForIdle() }
    private fun adauga(fel: String, nr: String, nume: String, suma: String) { apasa("Adaugă"); apasa(fel); scrie("Suma, lei", suma); scrie("Număr", nr); scrie(if (fel == "Plată") "Furnizor" else "Client", nume) }
    private fun cauta(t: String) { r.onNode(hasSetTextAction()).performTextReplacement(t); r.waitForIdle() }
    private fun citeste(vararg linii: String) = linii.mapIndexed { i, t -> Fragment(t, .1, i * .05, .02) }
    private fun spus() = ShadowToast.getTextOfLatestToast().orEmpty()
    private val ops get() = { d: Depozit -> d.evidenta!!.registru.operatiuni }

    // ---- plata și încasarea din extras

    @Test fun plataDinExtrasPrimesteFacturaEi() {
        val a = p(Zi(2026, 12, 10), "Extras 12.2026", "Papetaria Exemplu SRL", 12_100, "banca:1", Categorie.materiale); CititorBon.bucati = { _, _ -> citeste("FACTURĂ HX-5001", "Furnizor Papetaria Exemplu SRL", "Emisă la 2026-12-10", "Total 121,00 RON") }
        val d = arata(depozit()); r.runOnIdle { d.primit = "%PDF-hx".encodeToByteArray() }; astept("Bon citit"); lista("Ai deja în registru o plată din extras"); apasa("Salvează plata"); astept("E plata din extras?"); poza("01-din-extras"); assertEquals(1, ops(d).size)
        apasa("Pune factura la ea"); astept("Vezi documentul"); val o = ops(d).single(); assertEquals("HX-5001", o.document); assertEquals("banca:1", o.sursa); assertEquals(Zi(2026, 12, 10), o.data); assertEquals(Bani(12_100), o.suma); assertEquals("categoria aleasă la extras rămâne", Categorie.materiale, o.categorie); assertEquals("%PDF-hx", d.document(a)!!.readText()); assertTrue(d.probleme.isEmpty()); assertEquals("Factura e pusă la plata din 10 decembrie 2026", spus())
    }
    @Test fun altaPlataDecatCeaDinExtras() {
        p(Zi(2026, 12, 30), "Extras 12.2026", "Papetaria Exemplu SRL", 12_100, "banca:1"); val d = arata(depozit()); adauga("Plată", "HX 5001", "Papetaria Exemplu SRL", "121,00"); apasa("Salvează plata"); astept("E plata din extras?"); assertFalse("cu alt fel de răspuns nu se salvează nimic", ops(d).size > 1); apasa("E altă plată"); assertEquals(2, ops(d).size)
        assertTrue("verificarea nu mai întreabă de ele", d.probleme.none { it.fel == Problema.Fel.dinExtras })
    }
    @Test fun incasareaDinExtrasPrimesteNumarul() {
        i(Zi(2026, 12, 30), "Extras 12.2026", "Exemplu Client SRL", 100_000, "banca:1"); e = e.inchideLuna(2026, 12); val d = arata(depozit()); adauga("Încasare", "TC 0001", "Exemplu Client SRL", "1.000,00"); apasa("Salvează încasarea"); astept("E încasarea din extras?"); apasa("Pune factura la ea"); astept("Încasarea e într-o lună închisă"); assertTrue(are("O deschid din nou")); apasa("Deschide luna și pune factura"); astept("Venit din activitate")
        ops(d).single().let { assertEquals("TC 0001", it.document); assertEquals(Zi(2026, 12, 30), it.data); assertEquals("banca:1", it.sursa) }
    }

    // ---- lunile închise

    @Test fun plataUitataSePuneInLunaEi() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); e = e.inchideLuna(2026, 12); CititorBon.bucati = { _, _ -> citeste("BON FISCAL", "Magazin Exemplu SRL", "30.12.2026", "TOTAL LEI 60,00") }; val d = arata(depozit()); r.runOnIdle { d.primit = "%PDF-b".encodeToByteArray() }; astept("Bon citit"); scrie("Număr", "77"); apasa("Salvează plata"); astept("Plata e într-o lună închisă"); assertTrue(are("Luna decembrie 2026 e închisă. O deschid din nou")); poza("02-luna-inchisa"); assertEquals(1, ops(d).size)
        apasa("Renunță"); assertEquals(1, ops(d).size); assertTrue(d.evidenta!!.registru.esteInchisa(2026, 12)); apasa("Salvează plata"); apasa("Deschide luna și salvează"); assertEquals(Zi(2026, 12, 30), ops(d)[1].data); assertFalse(d.evidenta!!.registru.esteInchisa(2026, 12)); astept("Decembrie 2026")
    }
    @Test fun inchidereaFaraInternetNuSpuneCaToateSuntTrimise() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val mort = ServerFals().also { it.opreste() }; val d = arata(depozit(Cont(null, mort.adresa).apply { stare = Macheta.cont(s).stare })); r.runOnIdle { d.lunaRegistru = 2026 * 12 + 11 }; apasa("Registru"); apasa("Acțiuni"); apasa("Închide luna"); astept("Închizi luna decembrie 2026?"); astept("Nu am putut verifica facturile. Încearcă cu internet."); assertFalse(are("Nicio factură netrimisă")); assertTrue(are("O plată nu are document")); poza("03-inchide-fara-internet")
    }
    @Test fun inchidereaAduceFacturile() {
        e = Macheta.evidenta; azi = Zi(2027, 1, 1); val d = arata(depozit(Macheta.cont(s))); assertNull(d.proprii); r.runOnIdle { d.lunaRegistru = 2026 * 12 + 11 }; apasa("Registru"); apasa("Acțiuni"); apasa("Închide luna"); astept("O factură nu e trimisă în SPV")
    }

    // ---- încasarea din factură

    /** Factura AM 0038, ținută minte ca pe server: cât e de plată și ce plăți are. */
    private fun factura38(total: Long = 410_000): () -> List<JSONObject> { val puse = mutableListOf<JSONObject>()
        fun doc(): String { val j = JSONObject(Macheta.intreg(38)); j.put("total", total); j.put("rest", total - puse.sumOf { it.getLong("suma") }); j.put("incasari", org.json.JSONArray(puse)); return j.toString() }
        fun trece(c: ServerFals.Cerere): Pair<Int, Any> { val x = JSONObject(c.corp); if (puse.none { it.getString("data") == x.getString("data") && it.getLong("suma") == x.getLong("suma") && it.getString("document") == x.getString("document") }) puse += x; return 200 to doc() }
        s.raspunsuri["GET /facturi/f38"] = { 200 to doc() }; s.raspunsuri["POST /facturi/f38/incasare"] = ::trece
        s.raspunsuri["POST /facturi/incasare"] = { c -> val x = JSONObject(c.corp); trece(ServerFals.Cerere(c.ruta, "", JSONObject().put("data", x.getString("data")).put("suma", x.getString("valoare").replace(".", "").toLong()).put("tip", x.getString("tip")).put("document", x.getString("document")).toString().encodeToByteArray(), null, null)) }
        s.raspunsuri["GET /facturi/lista"] = { 200 to """{"netrimise":[],"data":[{"id":"tc-f38","seriesName":"AM","number":"0038","issueDate":"2026-12-30","dueDate":"2027-01-15","total":"${total / 100}.00","currency":"RON","canceled":"0","draft":"0","client":{"name":"Atelier Brad SRL"},"collects":[${puse.joinToString(",") { """{"issueDate":"${it.getString("data")}","type":"x","number":"1","value":"${it.getLong("suma") / 100}.00"}""" }}]}]}""" }
        return { puse.toList() } }
    private fun deschide38() { apasa("Facturi"); r.onAllNodes(hasText("AM 0038, 30 dec", substring = true) and hasClickAction()).onFirst().performClick(); astept("Unde a ajuns") }

    @Test fun baniiVenitiPrinExtrasIauNumarulFacturii() {
        val a = i(Zi(2026, 12, 31), "Extras 12.2026", "Atelier Brad SRL", 410_000, "banca:9"); val puse = factura38(); val d = arata(cuFacturi()); deschide38(); apasa("Trece încasarea"); astept("A plătit?"); apasa("Trece încasarea"); astept("E încasarea din extras?"); poza("04-incasarea-din-extras"); apasa("E încasarea din 31 decembrie 2026"); r.waitUntil(15_000) { puse().size == 1 }; r.waitForIdle()
        assertEquals("AM 0038", ops(d).single().document); assertEquals(a, ops(d).single().id); assertEquals("2026-12-31", puse().single().getString("data")); r.waitUntil(15_000) { spus() == "Încasarea din 31 decembrie 2026 are acum factura AM 0038" }
    }
    @Test fun douaRateEgaleInAceeasiZiRamanDoua() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val puse = factura38(20_000); val d = arata(cuFacturi()); deschide38()
        for (k in 1..2) { apasa("Trece încasarea"); astept("A plătit?"); scrie("Suma, lei", "100,00"); apasa("Trece încasarea"); r.waitUntil("rata $k", 15_000) { puse().size == k }; r.waitUntil(15_000) { !are("A plătit?") } }
        assertEquals(listOf("AM 0038", "AM 0038, plata 2"), puse().map { it.getString("document") }); assertEquals(2, ops(d).count { it.document == "AM 0038" }); r.runOnIdle { d.curataCopiile() }; assertEquals("niciuna nu se șterge ca o copie", 2, ops(d).count { it.document == "AM 0038" }); assertTrue(d.evidenta!!.dublate.isEmpty())
    }
    @Test fun refuzulServeruluiScoateIncasareaDinRegistru() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); e = e.inchideLuna(2026, 12); factura38(); s.pica("POST /facturi/f38/incasare", 409, "Pe factură mai sunt de plată 0,00 lei."); val d = arata(cuFacturi()); deschide38(); apasa("Trece încasarea"); astept("A plătit?"); apasa("Trece încasarea"); astept("Încasarea e într-o lună închisă"); apasa("Deschide luna și trece-o"); astept("mai sunt de plată 0,00"); assertEquals(1, ops(d).size); assertTrue("luna se închide la loc", d.evidenta!!.registru.esteInchisa(2026, 12))
    }
    @Test fun raspunsulPierdutNuLasaFacturaFaraVenit() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val puse = factura38(); val trece = s.raspunsuri["POST /facturi/f38/incasare"]!!; s.raspunsuri["POST /facturi/f38/incasare"] = { trece(it); 502 to "{}" }; val d = arata(cuFacturi()); deschide38(); apasa("Trece încasarea"); astept("A plătit?"); apasa("Trece încasarea"); r.waitUntil(15_000) { puse().size == 1 }; r.waitUntil(15_000) { !are("A plătit?") }; assertFalse(are("Nu a mers")); assertEquals(1, ops(d).count { it.document == "AM 0038" })
    }
    @Test fun numarulSchimbatNuRupeLegaturaCuFactura() {
        s.da("POST /facturi/incasare", "{}"); p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val d = arata(cuFacturi()); apasa("Adaugă"); apasa("Încasare"); scrie("Suma, lei", "4.100,00"); apasa("Pare plata facturii AM 0038"); astept("Plătește factura AM 0038"); scrie("Număr", "OP 12"); sus(); astept("iar în registru intră cu numărul ei."); poza("05-factura-legata"); apasa("Salvează încasarea"); r.waitUntil(15_000) { s.cereri.any { it.ruta == "POST /facturi/incasare" } }
        assertEquals("AM 0038", ops(d).last().document); assertEquals("OP 12", JSONObject(s.cereri.single { it.ruta == "POST /facturi/incasare" }.corp).getString("document"))
    }

    /** A doua rată egală e în registru, dar nu a ajuns pe factură: se trece pe ea, nu se încasează încă o dată. */
    @Test fun aDouaRataRamasaNumaiInRegistruAjungePeFactura() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val puse = factura38(20_000); val d = arata(cuFacturi()); deschide38(); apasa("Trece încasarea"); astept("A plătit?"); scrie("Suma, lei", "100,00"); apasa("Trece încasarea"); r.waitUntil(15_000) { puse().size == 1 && !are("A plătit?") }
        val doc = s.raspunsuri["GET /facturi/f38"]!!; s.raspunsuri["POST /facturi/f38/incasare"] = { s.pica("GET /facturi/f38", 502, "x"); 0 to "" }; apasa("Trece încasarea"); astept("A plătit?"); apasa("Trece încasarea"); astept("internetul a căzut înainte să aflu"); assertEquals(1, puse().size); assertEquals(2, ops(d).count { it.document == "AM 0038" })
        s.raspunsuri["GET /facturi/f38"] = doc; assertEquals("știe care nu e pe factură", Bani(10_000), d.deIncasat.single().dinRegistru?.suma); assertEquals(Bani.zero, d.deIncasat.single().deLuat)
        val z = d.deIncasat.single().dinRegistru!!.data; runBlocking { assertNull(d.marcheaza(listOf(IncasareOblio("AM", "0038", z, Bani(10_000), Mod.banca, "AM 0038")))) }; assertEquals(listOf("AM 0038", "AM 0038, plata 2"), puse().map { it.getString("document") }); assertTrue(d.deIncasat.isEmpty()); assertEquals(2, ops(d).count { it.document == "AM 0038" })
        runBlocking { d.marcheaza(listOf(IncasareOblio("AM", "0038", z, Bani(10_000), Mod.banca, "AM 0038"))) }; assertEquals("nu se trece a treia oară", 2, puse().size)
    }
    /** Prima plată a ajuns pe factură, dar nu s-a aflat. Următoarea, din același ecran, e altă încasare, nu o schimbă pe prima. */
    @Test fun urmatoareaRataNuOSchimbaPePrima() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val puse = factura38(30_000); val d = arata(cuFacturi()); val doc = s.raspunsuri["GET /facturi/f38"]!!; val trece = s.raspunsuri["POST /facturi/f38/incasare"]!!; deschide38()
        s.raspunsuri["POST /facturi/f38/incasare"] = { trece(it); s.pica("GET /facturi/f38", 502, "x"); 0 to "" }; apasa("Trece încasarea"); astept("A plătit?"); scrie("Suma, lei", "100,00"); apasa("Trece încasarea"); astept("internetul a căzut înainte să aflu"); apasa("OK"); s.raspunsuri["GET /facturi/f38"] = doc; s.raspunsuri["POST /facturi/f38/incasare"] = trece
        apasa("Trece încasarea"); astept("Factura s-a schimbat între timp"); apasa("OK"); scrie("Suma, lei", "200,00"); apasa("Trece încasarea"); r.waitUntil(15_000) { puse().size == 2 }; r.waitUntil(15_000) { !are("A plătit?") }; assertEquals(listOf(10_000L, 20_000L), ops(d).filter { it.document == "AM 0038" }.map { it.suma.valoare })
    }

    /** La fel în Oblio: o cerere repetată nu se trece de două ori, dar a doua rată egală da, cât mai încape pe factură. */
    @Test fun aDouaRataEgalaSeTreceSiInOblio() {
        fun puse(stiute: Int, total: Int): Int { var n = 0; val c = ClientOblio { q -> if (q.metoda == "PUT") { n++; Raspuns(200, "{}") } else Raspuns(200, """{"data":[{"id":"1","seriesName":"MD","number":"0053","issueDate":"2026-12-20","total":"$total","currency":"RON","canceled":"0","draft":"0","client":{"name":"X"},"collects":[{"issueDate":"2026-12-31","type":"Ordin de plata","number":"1","value":"100"}]}]}""") }
            runBlocking { c.incaseaza("t", "1", IncasareOblio("MD", "0053", Zi(2026, 12, 31), Bani(10_000), Mod.banca, "MD 0053"), stiute) }; return n }
        assertEquals(listOf(0, 1), listOf(puse(0, 200), puse(1, 200))); assertThrows(RefuzOblio::class.java) { puse(1, 150) }
    }

    // ---- ce a ales omul

    /** Ziua și categoria alese de om rămân, chiar dacă pe documentul pus după ele scrie altceva. */
    @Test fun documentulNuSchimbaZiuaAleasa() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); CititorBon.bucati = { _, _ -> citeste("FACTURĂ HX-5001", "Furnizor Papetaria Exemplu SRL", "Emisă la 2026-12-10", "Total 121,00 RON") }; azi = Zi(2027, 1, 5)
        val u = android.net.Uri.parse("content://test/factura"); val c = org.robolectric.Shadows.shadowOf(r.activity.contentResolver); val desen = android.graphics.Bitmap.createBitmap(40, 60, android.graphics.Bitmap.Config.ARGB_8888); val poza = java.io.ByteArrayOutputStream().also { desen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(); c.registerInputStreamSupplier(u) { poza.inputStream() }
        val reg = object : ActivityResultRegistry() { @Suppress("UNCHECKED_CAST") override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, u as O) } }; val prop = object : ActivityResultRegistryOwner { override val activityResultRegistry = reg }
        val d = depozit(); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d, LocalActivityResultRegistryOwner provides prop) { Radacina() } } }; r.waitForIdle(); apasa("Adaugă"); apasa("Plată")
        r.onNode(hasText("Data plății", substring = true) and hasClickAction()).performClick(); r.waitForIdle(); r.onAllNodes(hasText("2 ianuarie 2027", substring = true) and hasClickAction()).onFirst().performClick(); apasa("Alege"); apasa("Pune bonul sau factura"); apasa("Din fișiere"); astept("Bon citit"); apasa("Salvează plata")
        ops(d).last().let { assertEquals("HX-5001", it.document); assertEquals(Zi(2027, 1, 2), it.data) }
    }
    /** A doua rată a unei facturi, venită deja prin extras: după „E altă plată” se întreabă și de ea. */
    @Test fun dupaAltaPlataSeVedeSiCeaDinExtras() {
        p(Zi(2026, 11, 10), "FF 77", "Papetaria Exemplu SRL", 12_100); val b = p(Zi(2026, 12, 30), "Extras 12.2026", "Papetaria Exemplu SRL", 12_100, "banca:1"); val d = arata(depozit()); adauga("Plată", "FF 77", "Papetaria Exemplu SRL", "121,00"); apasa("Salvează plata"); astept("E aceeași factură?"); apasa("E altă plată"); astept("E plata din extras?"); assertEquals(2, ops(d).size)
        apasa("Pune factura la ea"); astept("Se scade"); assertEquals(2, ops(d).size); assertEquals("FF 77", ops(d).single { it.id == b }.document); assertTrue("verificarea nu mai întreabă de cele două rate", d.probleme.none { it.fel == Problema.Fel.repetata || it.fel == Problema.Fel.dinExtras })
    }
    /** Aceeași factură în euro, pusă de două ori: suma în lei diferă după curs, dar documentul tot trece la cea care rămâne. */
    @Test fun documentulFacturiiInEuroTreceLaCeaCareRamane() {
        fun eu(z: Zi, lei: Long) = e.plata(z, "INV-118", "Exemplu Ireland", Bani(lei), Mod.banca, Categorie.software, origine = Origine.ue, valuta = Valuta(Bani(12_100), "EUR", 51_000)).let { (x, i) -> e = x; i }
        val a = eu(Zi(2026, 12, 10), 61_710); val b = eu(Zi(2026, 12, 20), 61_650); val d = depozit(); d.documentDinCont("%PDF-inv".encodeToByteArray(), b); assertEquals(a, d.primesteDocumentul(b)); d.repara(Reparatie.Sterge(b)); assertEquals(a, ops(d).single().id); assertEquals("%PDF-inv", d.document(a)!!.readText())
    }

    // ---- facturile netrimise și căutarea

    /** Cele numărate pe Acasă se văd toate, și cea stornată, și cea de pe pagina a doua. */
    @Test fun netrimiseleDeAiciSeVadToate() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); fun f(id: String, n: Int, stare: String, spv: Boolean, anaf: String?) = """{"id":"$id","tip":"factura","serie":"TC","numar":"%04d","document":"TC %04d","emisa":"2026-12-28","client":"Client $n SRL","total":70150,"rest":0,"stare":"$stare","spv":$spv,"anaf":${anaf?.let { "\"$it\"" }}}""".format(n, n)
        s.da("GET /facturi?tip=factura", """{"facturi":[${f("v9", 9, "platita", true, "ok")},${f("v8", 8, "stornata", false, null)}],"dupa":"x|1"}"""); s.da("GET /facturi?tip=factura&dupa=x|1", """{"facturi":[${f("v7", 7, "platita", false, null)}],"dupa":null}""")
        s.da("GET /facturi/lista", """{"data":[],"netrimise":[${listOf(8, 7).joinToString(",") { """{"id":"tc-v$it","seriesName":"TC","number":"000$it","issueDate":"2026-12-28","canceled":"0","draft":"0","client":{"name":"Client $it SRL"},"einvoiceStatus":{"code":-1,"text":"Netrimisă","sent":false}}""" }}]}""")
        arata(cuFacturi()); r.onNodeWithText("Trimite 2 facturi în SPV").performScrollTo(); apasa("Trimite 2 facturi în SPV"); lista("TC 0008"); lista("TC 0007"); assertFalse(are("TC 0009"))
    }

    @Test fun netrimiseleDinOblioSeVadSiPlatite() {
        e = Demo.evidenta; azi = Demo.azi; val o = OblioDemo(); val d = depozit(Macheta.cont(s), ClientOblio { q -> o.raspunde(q).let { x -> Raspuns(x.cod, x.text.replace("\"sent\":true", "\"sent\":false")) } }); s.da("GET /facturare", """{"gata":false}"""); runBlocking { d.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))); d.iaFacturare(); d.reiaProprii(); d.reiaFacturi() }; arata(d)
        val n = d.netrimise.size; assertTrue(n > 1); r.onNodeWithText("Trimite $n facturi în SPV").performScrollTo(); apasa("Trimite $n facturi în SPV"); astept("Netrimise în SPV"); for (x in d.netrimise) lista(x.document); poza("06-netrimise-oblio"); sus(); apasa("Toate"); assertFalse(are("Netrimise în SPV"))
    }
    @Test fun cautareaIaToatePaginileSiSpuneAnul() {
        p(Zi(2026, 11, 3), "B 1", "Magazin SRL", 5_000); fun f(n: Int) = """{"id":"v$n","tip":"factura","serie":"TC","numar":"%04d","document":"TC %04d","emisa":"2026-02-03","client":"Client Vechi SRL","total":70150,"rest":0,"stare":"platita"}""".format(n, n)
        s.da("GET /facturi", """{"facturi":[${f(130)}],"dupa":"x|1|130|v130"}"""); s.da("GET /facturi?dupa=x|1|130|v130", """{"facturi":[${f(7)}],"dupa":null}"""); arata(depozit(Macheta.cont(s))); apasa("Caută"); astept("Mergi la"); cauta("TC 0007"); astept("TC 0007, Client Vechi SRL"); cauta("magazin"); astept("3 noiembrie 2026, B 1"); cauta("declarația")
        astept("Declarația unică pe 2026"); assertTrue(are("Declarația unică pe 2027")); poza("07-cautare"); apasa("Declarația unică pe 2026"); astept("Pentru anul 2026")
    }

    // ---- impozitarea pe ani

    @Test fun trecereaLaSistemRealNuSchimbaAnulDinainte() {
        e = e.copy(profil = Profil(Forma.pfa, Regim.norma), norme = mapOf(2026 to Bani.lei(52_000))); i(Zi(2026, 5, 3), "TC 1", "Exemplu Client SRL", 9_000_000); p(Zi(2026, 6, 3), "T 1", "Telefon SRL", 30_000, c = Categorie.telefon); val inainte = e.taxe(2026)!!.total; val d = arata(depozit())
        apasa("Setări"); apasa("Activitatea"); apasa("Impozitare"); apasa("Sistem real"); astept("Până în 2026 inclusiv rămâne normă de venit, iar taxele acelor ani nu se schimbă."); poza("08-impozitare-pe-ani"); apasa("Salvează"); val n = d.evidenta!!; assertEquals(Regim.norma, n.regim(2026)); assertEquals(Regim.real, n.regim(2027)); assertEquals(inainte, n.taxe(2026)!!.total); astept("PFA, sistem real")
        apasa("Înapoi"); apasa("2026"); astept("din plafonul de 25.000 euro"); apasa("2027"); assertFalse(are("din plafonul de 25.000 euro")); apasa("Taxe"); apasa("2026"); lista("Norma anului"); assertFalse(inLista("Ce-ar fi dacă")); sus(); apasa("2027"); lista("Ce-ar fi dacă")
        r.runOnIdle { d.lunaRegistru = 2026 * 12 + 5 }; apasa("Registru"); astept("T 1, telefon"); assertFalse(are("se scad")); apasa("Telefon SRL"); astept("Nu, la normă de venit")
    }
    @Test fun cineATrecutDejaSpuneDeCand() {
        e = e.copy(norme = mapOf(2026 to Bani.lei(52_000))); i(Zi(2026, 5, 3), "TC 1", "Exemplu Client SRL", 9_000_000); val d = arata(depozit()); apasa("Setări"); apasa("Activitatea"); astept("Toți anii se socotesc la sistem real."); apasa("Impozitare din anul"); apasa("2027"); apasa("Salvează"); assertEquals(Regim.norma, d.evidenta!!.regim(2026)); assertEquals(Regim.real, d.evidenta!!.regim(2027))
    }
    @Test fun laNormaFormularulNuCereCatSeScade() {
        e = e.copy(profil = Profil(Forma.pfa, Regim.norma), norme = mapOf(2026 to Bani.lei(52_000))).cuRegimul(Regim.real, 2027); p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); azi = Zi(2026, 12, 31); arata(depozit()); adauga("Plată", "T 2", "Telefon SRL", "300,00"); apasa("Categorie"); apasa("Telefon și internet"); assertFalse(inLista("Pentru activitate")); lista("La normă, cheltuielile nu scad taxele"); assertTrue(are("Taxele se plătesc din normă.")); assertFalse(inLista("Se scad")); poza("09-norma-formular")
    }
    @Test fun declaratiaFaraNormaDuceLaNormaAnuluiEi() {
        e = e.copy(profil = Profil(Forma.pfa, Regim.norma), norme = mapOf(2027 to Bani.lei(52_000))); p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val d = arata(depozit()); apasa("Caută"); cauta("declarația"); apasa("Declarația unică pe 2026"); astept("Lipsește norma pe 2026"); poza("10-declaratia-fara-norma"); apasa("Scrie norma"); astept("Norma pe 2026, lei"); scrie("Norma pe 2026, lei", "50.000"); apasa("Salvează"); assertEquals(Bani.lei(50_000), d.evidenta!!.norme[2026]); astept("Total de plată")
    }

    // ---- întreprinderea familială

    @Test fun acasaArataParteaOmului() {
        azi = Zi(2026, 12, 31); e = Evidenta(nume = "Marin Exemplu IF", profil = Profil(Forma.`if`, Regim.real)).cuCota(50); i(Zi(2026, 5, 3), "TC 1", "Exemplu Client SRL", 20_000_000); val d = arata(depozit()); val ramas = d.evidenta!!.ramas(2026); assertEquals(Bani(5_913_000), ramas)
        astept("Partea ta, 50%: 100.000,00 lei din venitul net"); assertTrue(are("59.130,00 lei")); assertTrue(are("partea ta din cheltuieli")); assertTrue(are("200.000,00 lei")); assertFalse(are("159.130,00")); poza("11-if-acasa")
    }

    // ---- importul, registrul și anii

    @Test fun dupaImportulDinOblioSeVedeCeAIntrat() {
        e = Evidenta(nume = "Ana Marin PFA", profil = e.profil); p(Zi(2026, 2, 1), "B 1", "Magazin SRL", 5_000); val d = depozit(oblio = Demo.oblio); runBlocking { d.puneContOblio(ContOblio("a", "cheie", FirmaOblio("1", "Demo"))) }; arata(d); apasa("Setări"); lista("Import din Oblio"); apasa("Import din Oblio"); apasa("Caută toate încasările"); astept("De importat"); val n = ops(d).size; r.onAllNodes(hasText("Importă ", substring = true) and hasClickAction()).onLast().performClick(); r.waitForIdle()
        val noi = ops(d).drop(n); assertTrue(noi.size > 1); astept("Decembrie 2026"); assertFalse(are("Nimic în această lună")); assertEquals("Am adăugat ${noi.size} încasări, ${noi.minOf { it.data }.zi}–${noi.maxOf { it.data }.text}", spus())
    }
    @Test fun dupaExtrasSeVedeCeAIntrat() {
        p(Zi(2026, 2, 1), "B 1", "Magazin SRL", 5_000); val u = android.net.Uri.parse("content://test/extras"); org.robolectric.Shadows.shadowOf(r.activity.contentResolver).registerInputStreamSupplier(u) { "Data;Partener;Detalii;Debit;Credit;Referinta\n23.12.2026;Orange Romania;factura;55,20;;R1\n31.12.2026;;Comision administrare cont;15,00;;R2\n".byteInputStream() }
        val reg = object : ActivityResultRegistry() { @Suppress("UNCHECKED_CAST") override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, u as O) } }; val prop = object : ActivityResultRegistryOwner { override val activityResultRegistry = reg }
        val d = depozit(); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d, LocalActivityResultRegistryOwner provides prop) { Radacina() } } }; r.waitForIdle(); apasa("Registru"); apasa("Acțiuni"); apasa("Importă extrasul bancar"); apasa("Alege fișierul"); apasa("Importă 2 mișcări"); astept("Decembrie 2026"); astept("Orange Romania"); assertEquals("Am adăugat 2 mișcări, 23–31 decembrie 2026", spus()); assertEquals(3, ops(d).size)
    }
    @Test fun documentulRamasFaraOperatiuneNuSeLipeste() {
        val a = p(Zi(2026, 12, 3), "B 1", "Unu SRL", 5_000); val d = depozit(); for (i in listOf(a, 7)) d.documentDinCont("%PDF-$i".encodeToByteArray(), i); d.modifica { it.plata(azi, "B 2", "Doi SRL", Bani(700), Mod.banca, Categorie.servicii).first }; assertEquals(8, ops(d).last().id); assertNull(d.document(8)); assertEquals(0, d.documenteFaraLoc(e)); assertEquals("omul află ce documente pierde", 1, d.documenteFaraLoc(Evidenta(nume = "Ana Marin PFA", profil = e.profil)))
    }
    @Test fun registrulGolSpuneUndeSuntOperatiunile() {
        i(Zi(2026, 12, 3), "TC 1", "Exemplu Client SRL", 5_000); val d = arata(depozit()); apasa("Registru"); astept("Ultimele operațiuni sunt în decembrie 2026."); poza("12-registru-gol"); apasa("Vezi decembrie 2026"); astept("Exemplu Client SRL"); apasa("Plăți"); astept("Nicio plată în această lună"); poza("12-registru-filtru"); apasa("Vezi toate"); astept("Exemplu Client SRL"); apasa("Luna precedentă")
        apasa("Registru"); astept("Ianuarie 2027"); assertEquals(2027 * 12, d.lunaRegistru)
    }
    @Test fun etichetaD301SpuneCumStai() {
        p(Zi(2026, 12, 10), "INV-1", "Exemplu Ireland Limited", 5_000, c = Categorie.software, o = Origine.ue); p(Zi(2026, 10, 10), "INV-0", "Exemplu Ireland Limited", 6_000, c = Categorie.software, o = Origine.ue); val d = arata(depozit()); r.runOnIdle { d.lunaRegistru = 2026 * 12 + 11 }; apasa("Registru"); astept("D301 până pe 25 ian"); val t = d.evidenta!!.termeneDeAratat(azi).first { it.fel == Termen.Fel.d301 && it.data > azi }; r.runOnIdle { d.modifica { it.bifeaza(t, true) } }; astept("D301 depusă"); assertFalse(are("D301 până pe")); poza("13-d301-depusa")
        apasa("Exemplu Ireland Limited"); astept("Depusă"); assertTrue("ziua are anul", are("10 decembrie 2026")); r.runOnIdle { d.deAratat = null; d.lunaRegistru = 2026 * 12 + 9 }; astept("D301: termenul a trecut")
    }
    @Test fun documenteleAnuluiIncheiatRaman() {
        azi = Zi(2027, 6, 10); p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val d = arata(depozit()); assertTrue(d.evidenta!!.termeneDeAratat(azi).none { it.anulVenitului == 2026 && it.fel in setOf(Termen.Fel.inventar, Termen.Fel.evidentaFiscala) }); apasa("Taxe"); apasa("2026"); lista("Documentele anului 2026"); lista("Registrul de evidență fiscală"); poza("14-documentele-anului"); apasa("Registrul de evidență fiscală"); astept("Fă PDF-ul"); apasa("Înapoi"); apasa("2026"); lista("Inventarul"); apasa("Inventarul"); astept("Completează și fă PDF-ul")
    }
    @Test fun inventarulEIntreCeleDeFacut() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); arata(depozit()); r.onNodeWithText("Fă inventarul pe 2026").performScrollTo(); poza("15-de-facut-inventar"); apasa("Fă inventarul pe 2026"); astept("Completează și fă PDF-ul"); apasa("Am făcut tot"); apasa("Înapoi"); assertFalse(are("Fă inventarul"))
    }

    // ---- ce se schimbă între timp

    @Test fun setarileScriuDoarCeAiSchimbatTu() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); val d = arata(depozit()); apasa("Setări"); apasa("Activitatea"); scrie("Nume", "Ana Exemplu PFA"); r.runOnIdle { d.modifica { it.copy(pierderi = listOf(Pierdere(2025, Bani.lei(5_000))), persoana = it.persoana.copy(pensionar = true)) } }; apasa("Salvează"); d.evidenta!!.let { assertEquals("Ana Exemplu PFA", it.nume); assertEquals(1, it.pierderi.size); assertTrue(it.persoana.pensionar) }
        apasa("Situația ta și salarii"); lista("Elev sau student sub 26 de ani"); apasa("Elev sau student sub 26 de ani"); r.runOnIdle { d.modifica { it.copy(persoana = it.persoana.copy(pensionar = false)).cuAngajari(listOf(Angajare(1, Bani.lei(5_000), Zi(2027, 1, 1), null))) } }; apasa("Salvează"); d.evidenta!!.let { assertTrue(it.persoana.elevSauStudent); assertFalse(it.persoana.pensionar); assertEquals(1, it.angajari.size) }
    }
    @Test fun formularulTinePasulCuZiua() {
        azi = Zi.azi().plus(-1); p(azi, "B 1", "Magazin SRL", 5_000); val d = arata(depozit()); apasa("Adaugă"); apasa("Plată"); r.runOnIdle { d.actualizeazaZiua() }; r.waitForIdle(); scrie("Suma, lei", "10,00"); scrie("Număr", "B 2"); scrie("Furnizor", "Magazin SRL"); apasa("Salvează plata"); assertEquals(Zi.azi(), ops(d).last().data)
    }
    @Test fun oriceAlegereIntreabaLaInapoi() {
        p(Zi(2026, 12, 3), "B 1", "Magazin SRL", 5_000); arata(depozit()); apasa("Adaugă"); apasa("Plată"); apasa("Înapoi"); assertFalse("nimic ales", are("Renunți la modificări?")); apasa("Adaugă"); apasa("Plată"); lista("Numerar"); apasa("Numerar"); apasa("Înapoi"); astept("Renunți la modificări?"); apasa("Renunță la ele")
    }
}
