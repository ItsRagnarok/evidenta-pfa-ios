package ro.evidentapfa.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File

/** Ce a găsit un control separat al aplicației. Fiecare test spune cum e bine și pică fără reparația lui. */
@RunWith(RobolectricTestRunner::class)
class ControlTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val bucati = CititorBon.bucati; private val s = Macheta.server(); @After fun opreste() { CititorBon.bucati = bucati; s.opreste() }
    private val azi = Zi(2027, 1, 1); private val ctx = ContextFals("control"); private var inchis by mutableStateOf(false)
    private var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun p(z: Zi, d: String, n: String, s: Long, sursa: String? = null, c: Categorie = Categorie.servicii, pr: Int = 100): Int { val (x, i) = e.plata(z, d, n, Bani(s), Mod.banca, c, pr, sursa = sursa); e = x; return i }
    private fun depozit(cont: Cont = Cont(null, "")) = Depozit(e, azi, ctx.filesDir, null, cont, seifCitiri = SeifFals(ctx))
    private fun arata(d: Depozit): Depozit { r.setContent { Tema(inchis) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); return d }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun nod(t: String) = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()
    private fun sePoate(t: String) = r.onAllNodes(nod(t)).fetchSemanticsNodes().isNotEmpty()
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { sePoate(t) }; r.onAllNodes(nod(t)).onLast().performClick(); r.waitForIdle() }
    private fun lista(m: SemanticsMatcher) { r.waitUntil("nu e în listă: ${m.description}", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m) }.isSuccess }; r.waitForIdle() }
    private fun inLista(t: String) = are(t) || runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isSuccess
    private fun sus() { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0); r.waitForIdle() }
    private fun scrie(c: String, t: String) { val m = hasSetTextAction() and hasText(c); lista(m); r.onNode(m).performTextReplacement(t); r.waitForIdle() }
    private fun camp(t: String) = r.onNode(hasSetTextAction() and hasText(t, substring = true))
    private fun poza(nume: String) { for ((x, i) in listOf("" to false, "-intunecat" to true)) { inchis = i; r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "control/$nume$x.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }; inchis = false; r.waitForIdle() }
    private fun adauga(nr: String, nume: String, suma: String) { apasa("Adaugă"); apasa("Plată"); scrie("Suma, lei", suma); scrie("Număr", nr); scrie("Furnizor", nume) }
    private fun modifica(d: Depozit, id: Int) { r.runOnIdle { d.arata(d.evidenta!!.registru.cu(id)!!) }; apasa("Registru"); apasa("Modifică"); astept("Modifică plata") }
    private fun citeste(vararg linii: String) = linii.mapIndexed { i, t -> Fragment(t, .1, i * .05, .02) }
    private val ops get() = { d: Depozit -> d.evidenta!!.registru.operatiuni }

    // 1, 18
    @Test fun confirmateleRamanSiNuMaiAuEticheta() {
        p(Zi(2026, 10, 5), "N 1", "X SRL", 100); val a = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); val b = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); e = e.inchideLuna(2026, 12); val d = depozit(); for (i in listOf(a, b)) d.documentDinCont("%PDF-$i".encodeToByteArray(), i); arata(d)
        apasa("Registru"); apasa("Luna precedentă"); astept("Pare pusă de două ori"); r.runOnIdle { d.repara(Reparatie.Bine("copie-$b")); d.repara(Reparatie.Muta(1, Zi(2026, 10, 6))) }; r.waitForIdle(); assertFalse(d.evidenta!!.registru.esteInchisa(2026, 12))
        r.runOnIdle { d.curataCopiile() }; r.waitForIdle(); assertNull(d.copiiSterse); assertEquals(3, ops(d).size); for (i in listOf(a, b)) assertEquals("%PDF-$i", d.document(i)!!.readText()); assertFalse(are("Pare pusă de două ori"))
    }
    /** O plată modificată până iese la fel cu alta nu dispare singură: omul spune că sunt două. */
    @Test fun modificataLaFelIntreaba() {
        p(Zi(2027, 1, 1), "B 200", "Parcare SRL", 5_000); val b = p(Zi(2027, 1, 1), "B 201", "Parcare SRL", 5_000); val d = arata(depozit()); modifica(d, b); scrie("Număr", "B 200"); lista(hasText("rămân două la fel", substring = true)); apasa("Salvează"); astept("O ai deja în registru"); assertEquals("B 201", ops(d)[1].document)
        apasa("Sunt două plăți"); assertEquals("B 200", ops(d)[1].document); r.runOnIdle { d.curataCopiile() }; assertEquals(2, ops(d).size); assertTrue(d.probleme.isEmpty()); modifica(d, b); scrie("Suma, lei", "50,00"); assertFalse(inLista("rămân două la fel")); apasa("Salvează"); assertFalse("nu întreabă a doua oară", are("O ai deja în registru"))
    }
    // 2
    @Test fun incasareaPeFacturaCereLunaDeschisa() {
        s.raspunsuri["POST /facturi/f38/incasare"] = { s.raspunsuri["GET /facturi/f38"]!!.invoke(it) }; val ev = Macheta.evidenta.inchideLuna(2026, 12); val d = Depozit(ev, Macheta.azi, null, null, Macheta.cont(s)).also { runBlocking { it.iaFacturare(); it.reiaProprii(); it.iaEmise("factura"); it.iaPrimite() } }; arata(d); val n = ops(d).size
        fun peServer() = s.cereri.count { it.ruta.startsWith("POST /facturi/f38") }
        apasa("Facturi"); r.onAllNodes(hasText("AM 0038, 30 dec") and hasClickAction()).onFirst().performClick(); astept("Unde a ajuns"); apasa("Trece încasarea"); astept("A plătit?"); apasa("Trece încasarea"); astept("Încasarea e într-o lună închisă"); assertTrue(are("Luna decembrie 2026 e închisă. O deschid din nou")); poza("02-luna-inchisa"); assertEquals("nimic nu pleacă la server", 0, peServer()); assertEquals(n, ops(d).size); apasa("Renunță")
        apasa("Numerar"); apasa("Trece încasarea"); astept("Încasarea e într-o lună închisă"); assertEquals("nici chitanța", 0, peServer()); apasa("Renunță"); apasa("Bancă")
        apasa("Trece încasarea"); apasa("Deschide luna și trece-o"); r.waitUntil(15_000) { ops(d).size == n + 1 && peServer() == 1 }; assertEquals(Bani(410_000), ops(d).last().suma); assertFalse(d.evidenta!!.registru.esteInchisa(2026, 12))
    }
    // 3, 20
    @Test fun seInchidDoarLunileTerminateSiSeDeschidLaLoc() {
        p(Zi(2026, 11, 3), "B 199", "Parcare SRL", 4_000); p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); val d = arata(depozit()); apasa("Registru"); apasa("Acțiuni"); assertFalse("luna de acum", are("Închide luna")); apasa("Verifică registrul"); apasa("Înapoi")
        repeat(5) { apasa("Luna următoare") }; apasa("Acțiuni"); assertFalse("o lună viitoare", are("Închide luna")); apasa("Verifică registrul"); apasa("Înapoi"); repeat(6) { apasa("Luna precedentă") }; astept("Decembrie 2026")
        apasa("Acțiuni"); apasa("Închide luna"); astept("o deschizi din nou din același meniu"); poza("03-inchide"); apasa("Închide luna"); assertTrue(d.evidenta!!.registru.esteInchisa(2026, 12)); astept("Corectezi prin stornare sau o deschizi din nou"); apasa("Acțiuni"); assertFalse(are("Închide luna")); poza("03-meniu-inchisa")
        apasa("Deschide luna din nou"); astept("Deschizi luna decembrie 2026 din nou?"); assertTrue(are("Luna decembrie 2026 e închisă. O deschid din nou, cu cele de după ea")); poza("03-deschide"); apasa("Renunță"); assertTrue(d.evidenta!!.registru.esteInchisa(2026, 12)); apasa("Acțiuni"); apasa("Deschide luna din nou"); apasa("Deschide luna"); assertFalse(d.evidenta!!.registru.esteInchisa(2026, 12)); assertTrue(d.evidenta!!.registru.esteInchisa(2026, 11))
        adauga("N 5", "Magazin SRL", "10,00"); apasa("Salvează plata"); assertEquals(3, ops(d).size)
    }
    // 4, 15
    @Test fun inventarulAnuluiTrecutSiAniiDinTermene() {
        p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); val d = arata(depozit()); r.onNodeWithText("Inventar pe 2026").performScrollTo(); assertTrue(are("De făcut. Confirmi soldurile și bunurile")); poza("04-acasa"); apasa("Taxe"); lista(hasText("Inventar pe 2026, de făcut acum")); apasa("Termene")
        for (t in listOf("Declarația unică pe 2026", "Declarația unică pe 2027", "Registrul de evidență fiscală pe 2026", "Registrul de evidență fiscală pe 2027", "Inventar pe 2027")) lista(hasText(t)); sus(); assertFalse("nu e o întârziere", are("a trecut")); poza("04-termene")
        lista(nod("Inventar pe 2026")); apasa("Inventar pe 2026"); astept("La 31 decembrie. Îl faci acum, cu extrasul de cont"); poza("04-ghid"); apasa("Completează și fă PDF-ul"); astept("Inventar 2026"); apasa("Înapoi"); apasa("Am făcut tot"); apasa("Înapoi"); astept("Termene"); assertFalse(inLista("Inventar pe 2026")); assertTrue(d.evidenta!!.termeneDeAratat(azi).any { it.titlu == "Inventar pe 2027" })
    }
    // 5
    @Test fun extrasulNuBifeazaCeEScrisDeMana() {
        p(Zi(2026, 12, 20), "FF 77", "Hartie SRL", 12_345); val d = depozit(); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ExtrasEcran(rememberNavController(), "Data;Partener;Detalii;Debit;Credit;Referinta\n28.12.2026;Hartie SRL;plata factura FF 77;123,45;;R1\n29.12.2026;Orange Romania;factura;55,20;;R4\n") } } }
        astept("Nu intră singure"); lista(hasText("Pare să fie deja în registru")); apasa("Importă o mișcare"); r.waitUntil(15_000) { ops(d).size == 2 }; assertEquals(Bani(5_520), ops(d)[1].suma)
    }
    // 6
    @Test fun iaDinContPastreazaDocumentelePuseAici() {
        val a = p(Zi(2026, 12, 3), "B 1", "Unu SRL", 5_000); val b = p(Zi(2026, 12, 4), "B 2", "Doi SRL", 5_000); val c = ContFals(s); val altul = ContextFals("control-cont"); val d = depozit(Cont(altul, s.adresa, SeifFals(altul))); d.documentDinCont("%PDF-vechi".encodeToByteArray(), b); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", true); d.cont.sincronizeaza(d) }; assertEquals(setOf(b), c.documente.keys)
        d.salveazaDocument("%PDF-poza".encodeToByteArray(), a); d.modifica { it.plata(azi, "B 3", "Doar Aici SRL", Bani(100), Mod.banca, Categorie.servicii).first }; val x = ops(d).last().id; d.salveazaDocument("%PDF-aici".encodeToByteArray(), x)
        c.date = Evidenta.dinJson(c.date!!).plata(azi, "B 4", "Din Browser SRL", Bani(100), Mod.banca, Categorie.servicii).first.json(); c.revizie++; runBlocking { d.cont.sincronizeaza(d) }; assertEquals(listOf(x), d.cont.documentePierdute(d).map { it.id })
        arata(d); astept("Ai două variante"); assertTrue(are("Dacă iei din cont, se pierde și documentul pus doar pe telefon la: B 3 (Doar Aici SRL).")); poza("06-doua-variante"); apasa("Ia din cont"); r.waitUntil(15_000) { d.cont.sincron == Cont.Sincron.salvat && !d.cont.nesalvat }
        assertEquals(listOf("B 1", "B 2", "B 4"), ops(d).map { it.document }); assertEquals("%PDF-poza", d.document(a)!!.readText()); assertEquals("%PDF-poza", c.documente[a]!!.decodeToString()); assertEquals("%PDF-vechi", d.document(b)!!.readText()); assertNull("documentul altei operațiuni nu se lipește", d.document(x)); assertFalse(c.documente.containsKey(x))
    }
    // 7
    @Test fun facturaInEuroIntreabaDupaSumaDePeEa() {
        e = e.plata(Zi(2026, 12, 10), "INV-118", "Exemplu Ireland Limited", Bani(61_710), Mod.banca, Categorie.software, origine = Origine.ue, valuta = Valuta(Bani(12_100), "EUR", 51_000)).first
        CititorBon.bucati = { _, _ -> citeste("Invoice INV-118", "Exemplu Ireland Limited", "VAT IE1234567AB", "Date paid January 1, 2027", "Total €121.00") }; val d = arata(depozit()); r.runOnIdle { d.primit = "%PDF-x".encodeToByteArray() }; astept("Bon citit"); scrie("Suma, lei", "616,50"); r.waitUntil(30_000) { sePoate("Salvează plata") }; apasa("Salvează plata"); astept("E aceeași factură?"); assertEquals(1, ops(d).size); apasa("E altă plată"); assertEquals(2, ops(d).size); assertTrue("răspunsul se ține minte", d.probleme.isEmpty())
    }
    // 8
    @Test fun documentulSchimbatNuLasaNimicDinCelDinainte() {
        val bon = citeste("Exemplu Carburanti SRL", "CUI RO1590082", "TOTAL LEI 60,00"); var pagina = citeste("INVOICE 118", "Exemplu Ireland Limited", "VAT IE1234567A", "Date of issue 2026-12-30", "Date paid 2026-12-30", "Total 50,00 RON"); CititorBon.bucati = { _, _ -> pagina }
        val u = android.net.Uri.parse("content://test/b"); val o = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray(); org.robolectric.Shadows.shadowOf(r.activity.contentResolver).registerInputStreamSupplier(u) { o.inputStream() }
        val reg = object : ActivityResultRegistry() { @Suppress("UNCHECKED_CAST") override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, u as O) } }; val prop = object : ActivityResultRegistryOwner { override val activityResultRegistry = reg }
        p(azi, "x", "y", 1); val d = depozit(); r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d, LocalActivityResultRegistryOwner provides prop) { Radacina() } } }; r.runOnIdle { d.primit = "%PDF-x".encodeToByteArray() }; astept("Bon citit"); assertTrue(inLista("UE")); assertTrue(inLista("118"))
        fun schimba(x: List<Fragment>) { pagina = x; sus(); apasa("Schimbă"); apasa("Din poze"); r.waitUntil(15_000) { !are("Citesc documentul") }; r.waitForIdle() }
        schimba(bon); astept("60,00"); assertFalse("numărul altei facturi", inLista("118")); sus(); scrie("Număr", "77"); assertFalse(are("UE")); apasa("Salvează plata"); val x = ops(d).last(); assertEquals(Origine.romania, x.origine); assertEquals(Categorie.servicii, x.categorie); assertEquals("Exemplu Carburanti SRL", x.explicatie); assertEquals(azi, x.data); assertEquals(Bani(6_000), x.suma)
        // Ce scrie omul rămâne și peste un document care nu se poate citi; ce a venit singur, nu.
        r.runOnIdle { d.primit = "%PDF-y".encodeToByteArray() }; astept("Bon citit"); scrie("Număr", "78"); schimba(citeste("nimic")); astept("Nu am putut citi suma"); lista(hasSetTextAction() and hasText("78", substring = true)); sus(); assertFalse(are("60,00")); assertFalse(inLista("Exemplu Carburanti SRL"))
    }
    // 9
    @Test fun copiaRestaurataNuLipesteDocumenteStraine() {
        val a = p(Zi(2026, 12, 3), "B 1", "Unu SRL", 5_000); val copie = Evidenta.dinJson(e.json()); val b = p(Zi(2026, 12, 4), "B 2", "Doi SRL", 6_000); val d = depozit(); for (i in listOf(a, b)) d.documentDinCont("%PDF-$i".encodeToByteArray(), i)
        d.restaureaza(copie); var nou = 0; d.modifica { x -> x.plata(azi, "B 9", "Nou SRL", Bani(700), Mod.banca, Categorie.servicii).let { (y, i) -> nou = i; y } }; assertEquals(b + 1, nou); assertNull(d.document(nou)); assertEquals("%PDF-$a", d.document(a)!!.readText())
        // Copia altui telefon are, sub același număr, altă operațiune. Una doar corectată între timp își ține documentul.
        val (x, i) = Evidenta(nume = "Ana Marin PFA", profil = e.profil).plata(Zi(2026, 12, 3), "B 1", "Unu SRL", Bani(5_100), Mod.banca, Categorie.servicii); val alta = x.plata(Zi(2026, 5, 4), "Z 7", "Altcineva SRL", Bani(900), Mod.banca, Categorie.servicii).first.let { y -> y.plata(Zi(2026, 5, 5), "Z 8", "Altcineva SRL", Bani(900), Mod.banca, Categorie.servicii).first }; d.documentDinCont("%PDF-nou".encodeToByteArray(), nou)
        d.restaureaza(alta); assertEquals(a, i); assertEquals("%PDF-$a", d.document(a)!!.readText()); assertNull(d.document(nou))
    }
    // 10
    @Test fun plataDinBancaNuSeMutaPeDataFacturii() {
        val a = p(Zi(2027, 1, 1), "FF-431000", "Parcare SRL", 5_000, "banca:1"); CititorBon.bucati = { _, _ -> citeste("FACTURĂ FF-431000", "Furnizor Parcare SRL", "Emisă la 2026-12-20", "Total 50,00 RON") }; val d = arata(depozit()); r.runOnIdle { d.primit = "%PDF-x".encodeToByteArray() }; astept("Bon citit"); apasa("Salvează plata"); astept("E aceeași factură?"); assertFalse(are("Mut-o pe")); poza("10-pune-la-ea")
        apasa("Pune factura la ea"); astept("Vezi documentul"); assertEquals(azi, ops(d).single().data); assertEquals("%PDF-x", d.document(a)!!.readText()); assertEquals("banca:1", ops(d).single().sursa)
    }
    @Test fun facturaFaraZiuaPlatiiPropuneIntaiDocumentul() {
        p(Zi(2027, 1, 1), "FF-431000", "Parcare SRL", 5_000); CititorBon.bucati = { _, _ -> citeste("FACTURĂ FF-431000", "Furnizor Parcare SRL", "Emisă la 2026-12-20", "Total 50,00 RON") }; val d = arata(depozit()); r.runOnIdle { d.primit = "%PDF-x".encodeToByteArray() }; astept("Bon citit"); apasa("Salvează plata"); astept("E aceeași factură?")
        val loc = listOf("Pune factura la ea", "Arată-mi-o", "Mut-o pe 20 decembrie 2026", "E altă plată").map { r.onAllNodes(nod(it)).onLast().fetchSemanticsNode().positionInRoot.y }; assertEquals(loc.sorted(), loc); assertEquals(1, ops(d).size)
    }
    // 11
    @Test fun altaPlataNuMaiEIntrebata() {
        p(Zi(2026, 12, 3), "FF-431000", "Parcare SRL", 5_000); val d = arata(depozit()); adauga("FF-431000", "Parcare SRL", "50,00"); apasa("Salvează plata"); apasa("E altă plată"); assertEquals(2, ops(d).size); assertTrue(d.probleme.isEmpty()); apasa("Acasă"); assertFalse(are("De verificat în registru"))
    }
    // 12, 13, 17
    @Test fun platileFaraFacturaSuntAceleasiPesteTot() {
        p(Zi(2025, 12, 20), "Extras 12.2025", "Hârtie SRL", 5_000, "banca:1"); val b = p(Zi(2025, 12, 21), "Extras 12.2025", "Cartușe SRL", 6_000, "banca:2"); e = e.bifeaza(Termene.pentru(e.profil, 2025).first { it.fel == Termen.Fel.d212 }, true); val d = arata(depozit())
        r.onNodeWithText("Plăți fără factură: 2").performScrollTo(); apasa("Plăți fără factură: 2"); astept("Hârtie SRL"); assertTrue(are("Cartușe SRL")); assertFalse(are("Totul se potrivește")); poza("12-plati"); r.runOnIdle { d.repara(Reparatie.Bine("document-$b")) }; r.waitForIdle(); assertFalse(are("Cartușe SRL"))
        apasa("Acasă"); r.onNodeWithText("O plată fără factură").performScrollTo(); r.runOnIdle { d.repara(Reparatie.Bine("document-1")) }; r.waitForIdle(); assertFalse(are("O plată fără factură")); assertTrue(d.probleme.isEmpty()); apasa("Facturi"); astept("Totul se potrivește")
        r.runOnIdle { d.arata(ops(d)[0]) }; apasa("Registru"); astept("Nu are document"); assertFalse(are("Lipsește factura"))
    }
    @Test fun faraInternetSeVadPlatileDinRegistru() {
        p(Zi(2026, 12, 20), "Extras 12.2026", "Hârtie SRL", 5_000, "banca:1"); p(Zi(2026, 12, 21), "Extras 12.2026", "Cartușe SRL", 6_000, "banca:2"); val mort = ServerFals().also { it.opreste() }; arata(depozit(Cont(null, mort.adresa).apply { stare = Macheta.cont(s).stare })); r.onNodeWithText("Plăți fără factură: 2").performScrollTo(); apasa("Plăți fără factură: 2"); astept("Facturile nu au venit"); assertFalse(are("Nu a mers"))
        assertTrue(are("Hârtie SRL") && are("Cartușe SRL")); assertFalse(are("Totul se potrivește")); poza("13-fara-internet"); apasa("Încearcă din nou"); astept("Nu a mers"); apasa("OK"); assertTrue(are("Hârtie SRL")); apasa("Emise"); astept("Facturile nu au venit"); assertFalse(are("Hârtie SRL"))
    }
    // 14
    @Test fun inchidereaSpuneDeDocumenteSiOricePlataPrimesteUnul() {
        val a = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); p(Zi(2026, 12, 4), "EX 1", "Comision", 500, c = Categorie.comisioane); val d = arata(depozit()); apasa("Registru"); apasa("Luna precedentă"); apasa("Acțiuni"); apasa("Închide luna"); astept("O plată nu are document"); assertFalse(are("Fiecare plată are")); poza("14-inchide"); apasa("Închide luna")
        apasa("Parcare SRL"); astept("Nu are document"); assertTrue(sePoate("Fotografiază") && sePoate("Fișier")); poza("14-fisa-inchisa"); r.runOnIdle { d.ataseaza(ctx, ops(d)[0], "%PDF-x".encodeToByteArray()) }; r.waitForIdle(); astept("Vezi documentul"); assertFalse(are("Nu are document")); assertNotNull(d.document(a))
    }
    @Test fun inchidereaSpuneCandToateAuDocument() {
        val a = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); val b = p(Zi(2026, 12, 4), "Extras 12.2026", "Hârtie SRL", 500, "banca:1"); val d = depozit(); d.documentDinCont("%PDF-a".encodeToByteArray(), a); arata(d); apasa("Registru"); apasa("Luna precedentă"); apasa("Acțiuni"); apasa("Închide luna"); astept("O plată nu are document"); r.runOnIdle { d.repara(Reparatie.Bine("document-$b")) }; astept("Plățile fără document le-ai verificat"); r.runOnIdle { d.documentDinCont("%PDF-b".encodeToByteArray(), b) }; astept("Fiecare plată are document")
    }
    // 16
    @Test fun extrasulRamaneLaRotire() {
        val d = depozit(); var text: String? = "Data;Partener;Detalii;Debit;Credit;Referinta\n28.12.2026;Hartie SRL;plata;123,45;;R1\n29.12.2026;Orange Romania;factura;55,20;;R4\n"; fun arataExtras() { r.activityRule.scenario.onActivity { a -> a.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { ExtrasEcran(rememberNavController(), text) } } } }; r.waitForIdle() }
        arataExtras(); astept("Spune ce sunt"); apasa("Hartie SRL"); astept("Materiale și marfă"); r.onNode(hasText("Materiale și marfă") and hasClickAction()).performClick(); text = null; r.activityRule.scenario.recreate(); arataExtras(); astept("Ce este".takeIf { are(it) } ?: "Hartie SRL"); if (sePoate("Gata")) apasa("Gata"); astept("Importă 2 mișcări"); apasa("Importă 2 mișcări"); r.waitUntil(15_000) { ops(d).size == 2 }; assertEquals(Categorie.materiale, ops(d).first { it.explicatie == "Hartie SRL" }.categorie)
    }
    // 19
    @Test fun modificarileMiciIntreabaLaInapoi() {
        val a = p(Zi(2027, 1, 1), "T 1", "Telefon SRL", 5_000, c = Categorie.telefon, pr = 50); val d = arata(depozit()); modifica(d, a); apasa("Înapoi"); assertFalse("nimic schimbat", are("Renunți la modificări?")); modifica(d, a); repeat(4) { lista(nod("Mai mult")); apasa("Mai mult") }; astept("Pentru activitate: 70%"); apasa("Înapoi"); astept("Renunți la modificări?"); apasa("Renunță la ele"); apasa("Acasă")
        apasa("Adaugă"); apasa("Plată"); scrie("Număr", "FF 1"); apasa("Înapoi"); astept("Renunți la modificări?"); apasa("Renunță la ele"); assertEquals(1, ops(d).size)
    }
}
