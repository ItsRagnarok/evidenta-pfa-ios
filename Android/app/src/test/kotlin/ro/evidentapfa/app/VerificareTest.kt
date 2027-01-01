package ro.evidentapfa.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast
import ro.evidentapfa.core.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Verificarea registrului și drumul unei plăți de la adăugare până în registru, apăsate ca de om. */
@RunWith(RobolectricTestRunner::class)
class VerificareTest {
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val bucati = CititorBon.bucati; private val s = Macheta.server(); @After fun opreste() { CititorBon.bucati = bucati; s.opreste() }
    private val azi = Zi(2027, 1, 1); private val ctx = ContextFals("verificare"); private var inchis by mutableStateOf(false)
    private var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun p(z: Zi, d: String, n: String, s: Long, sursa: String? = null): Int { val (x, i) = e.plata(z, d, n, Bani(s), Mod.banca, Categorie.servicii, sursa = sursa); e = x; return i }

    /** Fiecare document fals are textul lui; „stricat” nu se poate citi. Cititorul ține minte ce a citit. */
    private val texte = mutableMapOf<String, List<String>>(); private val citite = CopyOnWriteArrayList<String>(); private var poarta: CompletableDeferred<Unit>? = null
    private fun doc(nume: String, vararg linii: String): ByteArray { texte[nume] = linii.toList(); return "%PDF-$nume".encodeToByteArray() }
    @Before fun cititor() { CititorBon.bucati = { _, b -> val n = b.decodeToString().removePrefix("%PDF-"); citite += n; poarta?.await(); texte[n].orEmpty().ifEmpty { throw java.io.IOException("stricat") }.mapIndexed { i, t -> Fragment(t, .1, i * .05, .02) } } }
    private val platitaInIanuarie get() = doc("ianuarie", "FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Furnizor Client", "Proiecte Exemplu SRL Ana Marin", "CUI RO1590082 CNP 1900101000000", "Total 19,74 RON")

    private fun depozit(cont: Cont = Cont(null, "")) = Depozit(e, azi, ctx.filesDir, null, cont, seifCitiri = SeifFals(ctx))
    private fun arata(d: Depozit): Depozit { r.setContent { Tema(inchis) { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }; r.waitForIdle(); return d }
    private fun are(t: String) = r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { are(t) }
    private fun nod(t: String) = (hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { r.onAllNodes(nod(t)).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes(nod(t)).onLast().performClick(); r.waitForIdle() }
    private fun lista(m: SemanticsMatcher) { r.waitUntil("nu e în listă: ${m.description}", 15_000) { runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m) }.isSuccess }; r.waitForIdle() }
    private fun deruleaza(t: String) = lista(hasText(t, substring = true))
    private fun atinge(t: String) { sus(); lista(nod(t)); r.onAllNodes(nod(t)).onFirst().performScrollTo().performClick(); r.waitForIdle(); r.mainClock.advanceTimeBy(500); r.waitForIdle() }
    private fun nuE(t: String) = assertTrue("nu trebuia să apară: $t", runCatching { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(t, substring = true)) }.isFailure)
    private fun sus() { r.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToIndex(0); r.waitForIdle() }
    private fun scrie(c: String, t: String) { val m = hasSetTextAction() and hasText(c); lista(m); r.onNode(m).performTextReplacement(t); r.waitForIdle() }
    private fun poza(nume: String) { for ((x, i) in listOf("" to false, "-intunecat" to true)) { inchis = i; r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume$x.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }; inchis = false; r.waitForIdle() }
    private fun deschide() { apasa("Registru"); apasa("Acțiuni"); apasa("Verifică registrul"); astept("Verificare") }
    private val mesaj get() = ShadowToast.getTextOfLatestToast()
    private fun Depozit.op(id: Int) = evidenta!!.registru.cu(id)

    /** Tot drumul: citește, arată pe ani, repară fiecare fel și rămâne pe ecran. */
    @Test fun verificaSiRepara() {
        val v1 = p(Zi(2025, 11, 3), "B 200", "Exemplu Hârtie SRL", 5_000); val v2 = p(Zi(2025, 11, 3), "B 200", "Exemplu Hârtie SRL", 5_000)
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); val b = p(Zi(2026, 10, 22), "C 301", "Exemplu Papetărie SRL", 12_100); val f = p(Zi(2026, 9, 2), "Extras 02.09", "Fără Document SRL", 3_000, "banca:1"); e = e.inchideLuna(2026, 6)
        val d = depozit(); d.documentDinCont(platitaInIanuarie, a); d.documentDinCont(doc("octombrie", "FACTURA nr. C 301", "Exemplu Papetărie SRL", "Data 22.10.2026", "Total de plată 121,50 lei"), b); d.documentDinCont(doc("stricat"), v2)
        val asteapta = CompletableDeferred<Unit>(); poarta = asteapta; arata(d)
        // Înainte de citire se văd doar greșelile din registru.
        astept("De verificat în registru: 2"); deschide(); astept("Citesc documentele, 1 din 3"); deruleaza("Pusă de două ori"); sus(); poza("80-verificare-citeste"); asteapta.complete(Unit); astept("6 lucruri de văzut"); astept("Un document nu s-a putut citi"); poza("81-verificare"); assertEquals(3, citite.size)
        // Cel mai nou an e primul, iar filtrul lasă doar anul ales.
        assertEquals(listOf(2026, 2025), d.probleme.map { it.an }.distinct()); apasa("2025"); astept("Pusă de două ori"); nuE("Ziua plății e alta"); poza("82-verificare-an"); apasa("Toți")

        // Mută: fără lună închisă și fără declarație depusă, pe loc.
        atinge("Mut-o pe 1 ianuarie 2027"); assertEquals(azi, d.op(a)!!.data); assertEquals("Am mutat-o pe 1 ianuarie 2027", mesaj); sus(); assertTrue("rămâne pe ecran", are("Verificare") && are("5 lucruri de văzut"))
        // Factura pe CNP și cea care lipsește se văd în fișă, peste același ecran.
        atinge("Vezi plata"); astept("Se scade"); assertTrue(are("Vezi documentul")); inchideFoaia(); atinge("E bine așa"); assertEquals("Nu te mai întreb", mesaj)
        // Suma: se modifică plata, apoi te întorci unde erai.
        atinge("Modifică plata"); astept("Modifică plata"); scrie("Suma, lei", "121,50"); apasa("Salvează"); astept("Verificare"); assertEquals(Bani(12_150), d.op(b)!!.suma); nuE("Suma e alta pe document")
        atinge("Pune documentul"); astept("Lipsește factura"); assertTrue(are("Fotografiază")); inchideFoaia(); assertNotNull(d.op(f))
        // Ștergerea cere mereu confirmare și spune de luna închisă și de declarație. Documentul rămâne la cea păstrată.
        atinge("Șterge copia"); astept("Ștergi plata?"); assertTrue(are("Luna noiembrie 2025 e închisă.")); assertTrue(are("depui una rectificativă")); assertTrue(are("Documentul ei trece la cea care rămâne.")); poza("83-verificare-sterge"); apasa("Renunță"); assertNotNull(d.op(v2)); atinge("Șterge copia"); apasa("Șterge"); r.mainClock.advanceTimeBy(500); r.waitForIdle()
        assertNull(d.op(v2)); assertNotNull(d.op(v1)); assertNull(d.document(v2)); assertEquals("%PDF-stricat", d.document(v1)!!.readText()); assertTrue(d.evidenta!!.registru.esteInchisa(2025, 10)); assertFalse(d.evidenta!!.registru.esteInchisa(2025, 11)); assertEquals("Am șters-o din registru", mesaj)
        // Declarația din 2025: ghidul se deschide și pentru un an mai vechi, apoi se bifează.
        atinge("Vezi ce depui"); astept("termenul a trecut"); apasa("Înapoi"); atinge("Am depus-o"); assertEquals("Am notat că ai depus-o", mesaj); atinge("E bine așa"); sus(); astept("Nimic de corectat"); poza("84-verificare-gata"); assertTrue(d.probleme.isEmpty())
        assertEquals("se citește la fel din fișier", d.evidenta, Evidenta.dinJson(d.evidenta!!.json())); apasa("Înapoi"); apasa("Acasă"); assertFalse(are("De verificat în registru"))
    }
    private fun inchideFoaia() { org.robolectric.shadows.ShadowDialog.getLatestDialog()!!.let { x -> r.runOnUiThread { x.onBackPressed() } }; r.waitUntil(15_000) { !are("Se scade") } }

    /** O declarație mai veche de doi ani nu e în lista de termene, dar ghidul ei există. */
    @Test fun declaratiaVecheAreGhid() { p(Zi(2023, 5, 2), "A 1", "Exemplu SRL", 5_000); arata(depozit()); deschide(); atinge("Vezi ce depui"); astept("Alege venituri din activități independente"); assertFalse(are("Termenul nu mai este în listă")) }
    /** Suma se schimbă doar cu luna deschisă; omul află înainte și ajunge direct la plată. */
    @Test fun lunaInchisaSeDeschideLaCerere() {
        val a = p(Zi(2026, 10, 22), "C 301", "Exemplu Papetărie SRL", 12_100); e = e.inchideLuna(2026, 11); val d = depozit(); d.documentDinCont(doc("x", "FACTURA nr. C 301", "Data 22.10.2026", "Total de plată 121,50 lei"), a); arata(d); deschide(); atinge("Modifică plata"); astept("Deschizi luna?"); assertTrue(are("Luna octombrie 2026 e închisă.")); apasa("Deschide luna"); scrie("Suma, lei", "121,50"); apasa("Salvează"); astept("Nimic de corectat"); assertEquals(Bani(12_150), d.op(a)!!.suma); assertTrue(d.evidenta!!.registru.esteInchisa(2026, 9))
    }
    @Test fun mutareaDinLunaInchisaIntreaba() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); e = e.inchideLuna(2026, 12); val d = depozit(); d.documentDinCont(platitaInIanuarie, a); arata(d); deschide(); atinge("Mut-o pe 1 ianuarie 2027"); astept("Muți plata?"); assertTrue(are("Luna decembrie 2026 e închisă.")); apasa("Renunță"); assertEquals(Zi(2026, 12, 10), d.op(a)!!.data); r.mainClock.advanceTimeBy(500); atinge("Mut-o pe 1 ianuarie 2027"); apasa("Mut-o"); assertEquals(azi, d.op(a)!!.data)
    }
    /** Cu abonamentul încheiat, repararea e refuzată ca orice altă modificare și nu atinge nimic. */
    @Test fun faraAbonamentNuSeRepara() {
        val a = p(Zi(2026, 5, 3), "B 200", "Exemplu Hârtie SRL", 5_000); val b = p(Zi(2026, 5, 3), "B 200", "Exemplu Hârtie SRL", 5_000); val d = depozit(Cont(null, s.adresa).apply { stare = StareCont("ana@exemplu.ro", 1, false, false, false, "picata") }); d.documentDinCont(doc("x", "y"), b); val inainte = d.evidenta
        for (x in listOf(Reparatie.Sterge(b), Reparatie.Muta(a, azi), Reparatie.Bine("x"))) assertEquals("Contul este închis până la plată. Datele tale rămân în cont.", assertThrows(EroareCuMesaj::class.java) { d.repara(x) }.message); assertEquals(inainte, d.evidenta); assertNotNull(d.document(b)); assertNull(d.document(a))
    }
    @Test fun intrarile() {
        p(Zi(2026, 2, 3), "B 200", "Exemplu Hârtie SRL", 5_000); p(Zi(2026, 5, 3), "B-200", "Exemplu Hârtie SRL", 5_000); p(Zi(2026, 6, 3), "Extras 03.06", "Fără Document SRL", 3_000, "banca:1"); arata(depozit())
        r.onNodeWithText("De verificat în registru: 1").performScrollTo(); assertTrue(are("Aceeași factură, în două zile")); assertTrue("plățile fără factură au rândul lor", are("O plată fără factură")); poza("85-acasa-de-verificat"); apasa("De verificat în registru: 1"); astept("2 lucruri de văzut"); apasa("Înapoi")
        apasa("Taxe"); atinge("Verifică registrul"); astept("2 lucruri de văzut"); apasa("Înapoi"); apasa("Acasă"); apasa("Caută"); r.onNode(hasSetTextAction()).performTextInput("verific"); r.waitForIdle(); apasa("Verifică registrul"); astept("2 lucruri de văzut")
    }

    /** În fundal, fiecare document o singură dată, și după repornire; unul schimbat se citește din nou. */
    @Test fun documenteleSeCitescOSinguraData() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); val b = p(Zi(2026, 10, 22), "C 301", "Exemplu Papetărie SRL", 12_100); val i = e.incasare(Zi(2026, 10, 1), "AM 1", "Client", Bani(100), Mod.banca).also { e = it.first }.second
        var d = depozit(); d.documentDinCont(platitaInIanuarie, a); d.documentDinCont(doc("stricat"), b); d.documentDinCont(doc("incasare", "x"), i); arata(d); astept("De verificat în registru: 2"); r.waitUntil(15_000) { d.citiri.progres == null && d.citiri.necitite == setOf(b) }; assertEquals(listOf("ianuarie", "stricat"), citite.toList())
        val inFundal = { x: Depozit -> runBlocking { x.citiri.citeste(ctx, x) } }
        d = depozit(); inFundal(d); assertEquals("după repornire nu se citește nimic", 2, citite.size); assertEquals(azi, d.citiri.bune[a]!!.platita); assertTrue(d.citiri.bune[a]!!.peCNP); assertEquals(Bani(1_974), d.citiri.bune[a]!!.total); assertEquals(setOf(b), d.citiri.necitite); assertEquals(2, d.probleme.count { it.operatiune == a })
        d.salveazaDocument(doc("nou", "FACTURA", "Data 10.12.2026", "TOTAL 19,74 lei"), a); assertNull("ce scria pe cel vechi nu mai contează", d.citiri.bune[a]); inFundal(d); assertEquals("nou", citite.last()); assertEquals(3, citite.size)
        // La deschiderea ecranului, cele necitite se mai încearcă o dată.
        runBlocking { repeat(2) { d.citiri.citeste(ctx, d, dinNou = true) } }; assertEquals(4, citite.size); assertEquals("stricat", citite.last())
        // Fișierul pleacă odată cu datele, chiar dacă tocmai se citea ceva.
        val f = File(ctx.noBackupFilesDir, "token"); assertTrue(f.exists()); assertFalse("nu se țin nume sau numere", "Proiecte" in f.readText() || "FF-431000" in f.readText())
        d.salveazaDocument(doc("tarziu", "FACTURA", "Data 10.12.2026", "TOTAL 19,74 lei"), a); CititorBon.bucati = { _, _ -> d.golesteTelefonul(null); listOf(Fragment("TOTAL 1,00 lei", .1, .1, .02)) }; inFundal(d); assertFalse(f.exists()); assertTrue(d.citiri.bune.isEmpty() && d.citiri.necitite.isEmpty()); assertNull(d.citiri.progres)
    }
    /** Documentul e doar în cont: ecranul îl aduce, apoi îl citește. */
    @Test fun documentulDinContSeAduce() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); val c = ContFals(s); val altul = ContextFals("verificare-cont"); val d = depozit(Cont(altul, s.adresa, SeifFals(altul))); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", true); d.cont.sincronizeaza(d) }
        c.documente[a] = platitaInIanuarie; s.pica("GET /documente/$a", 500, "Mai târziu."); runBlocking { d.cont.sincronizeaza(d) }; assertEquals(listOf(a), d.platiDoarInCont); arata(d); deschide(); astept("Un document nu s-a putut citi"); apasa("Înapoi")
        c.document(a); apasa("Acțiuni"); apasa("Verifică registrul"); astept("2 lucruri de văzut"); astept("Ziua plății e alta"); assertFalse(are("nu s-a putut citi")); assertNotNull(d.document(a))
    }

    // ---- drumul unei plăți

    private fun adauga(nr: String, nume: String, suma: String, pdf: ByteArray? = null, d: Depozit) { if (pdf == null) { apasa("Adaugă"); apasa("Plată"); scrie("Suma, lei", suma); scrie("Număr", nr); scrie("Furnizor", nume) } else { r.runOnIdle { d.primit = pdf }; astept("Bon citit") }; r.waitForIdle() }
    /** Plata era pusă cu data facturii. O mut, primește documentul și îi văd fișa. */
    @Test fun aceeasiFacturaSeMuta() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); val d = arata(depozit()); adauga("", "", "", platitaInIanuarie, d)
        deruleaza("Factura e pe CNP, nu pe activitate. Cere-i furnizorului una cu CUI-ul tău."); sus(); poza("86-pe-cnp"); apasa("Salvează plata"); astept("E aceeași factură?"); for (t in listOf("Mut-o pe 1 ianuarie 2027", "Arată-mi-o", "E altă plată", "Înapoi")) { assertTrue(t, are(t)) }; poza("87-aceeasi-factura")
        val loc = listOf("Mut-o pe 1 ianuarie 2027", "Arată-mi-o", "E altă plată").map { r.onAllNodes(nod(it)).onLast().fetchSemanticsNode().positionInRoot.y }; assertEquals(loc.sorted(), loc)
        apasa("Mut-o pe 1 ianuarie 2027"); astept("Se scade"); assertTrue("fișa are documentul", are("Vezi documentul")); assertEquals(1, d.evidenta!!.registru.operatiuni.size); assertEquals(azi, d.op(a)!!.data); assertEquals("%PDF-ianuarie", d.document(a)!!.readText()); poza("88-fisa-mutata"); inchideFoaia(); assertTrue(are("Ianuarie 2027"))
    }
    @Test fun mutareaNuInlocuiesteDocumentulSiIntreabaDeLuna() {
        val a = p(Zi(2026, 12, 10), "FF-431000", "Proiecte Exemplu SRL", 1_974); e = e.inchideLuna(2026, 12); val d = depozit(); d.documentDinCont(doc("vechi", "FACTURA", "TOTAL 19,74 lei"), a); arata(d); adauga("", "", "", platitaInIanuarie, d)
        apasa("Salvează plata"); apasa("Mut-o pe 1 ianuarie 2027"); astept("Muți plata?"); assertTrue(are("Luna decembrie 2026 e închisă.")); assertEquals(Zi(2026, 12, 10), d.op(a)!!.data); apasa("Mut-o pe 1 ianuarie 2027"); astept("Vezi documentul"); assertEquals(azi, d.op(a)!!.data); assertEquals("%PDF-vechi", d.document(a)!!.readText())
    }
    /** „Arată-mi-o” duce la fișa ei, în luna ei, iar după fișă rândul ei se vede. */
    @Test fun arataMiO() {
        for (i in 1..30) p(Zi(2026, 12, 1 + i % 28), "N $i", "Furnizor $i SRL", 1_000L + i); val a = p(Zi(2026, 12, 1), "FF-431000", "Proiecte Exemplu SRL", 1_974); val d = arata(depozit()); adauga("FF-431000", "Proiecte Exemplu SRL", "19,74", d = d)
        apasa("Salvează plata"); astept("E aceeași factură?"); apasa("Arată-mi-o"); astept("Se scade"); assertTrue(are("FF-431000")); inchideFoaia(); astept("Decembrie 2026"); r.onNode(nod2("Proiecte Exemplu SRL")).assertIsDisplayed(); assertEquals(31, d.evidenta!!.registru.operatiuni.size); assertNotNull(d.op(a))
    }
    private fun nod2(t: String) = hasText(t) and hasClickAction()
    @Test fun aceeasiZiNuAreCeMuta() {
        p(azi, "FF-431000", "Alt Nume SRL", 1_974); val d = arata(depozit()); adauga("FF-431000", "Proiecte Exemplu SRL", "19,74", d = d); apasa("Salvează plata"); astept("E aceeași factură?"); assertFalse(are("Mut-o pe")); apasa("E altă plată"); astept("Ianuarie 2027"); assertEquals(2, d.evidenta!!.registru.operatiuni.size)
    }
    /** Ce s-a salvat se vede, oricât de jos ar fi în lună și orice filtru era pus. */
    @Test fun plataSalvataSeVede() {
        for (i in 1..40) p(Zi(2026, 12, 5 + i % 20), "N $i", "Furnizor $i SRL", 1_000L + i); val d = arata(depozit()); apasa("Registru"); apasa("Luna precedentă"); apasa("Încasări"); astept("Nicio încasare"); adauga("", "", "", doc("bon", "Exemplu Carburanți SRL", "BON FISCAL NR 77", "DATA 02.12.2026", "TOTAL LEI 50,00"), d); apasa("Salvează plata"); astept("Decembrie 2026")
        r.onNode(nod2("Exemplu Carburanți SRL")).assertIsDisplayed(); poza("89-plata-salvata"); r.mainClock.advanceTimeBy(4_000); r.waitForIdle(); assertNull("se luminează o singură dată", d.deEvidentiat)
    }
    /** Filtrul pus înainte nu ascunde plata modificată. */
    @Test fun filtrulNuAscunde() {
        val a = p(Zi(2027, 1, 1), "N 1", "Furnizor Unu SRL", 1_000); val d = arata(depozit()); apasa("Registru"); apasa("Încasări"); astept("Nicio încasare"); r.runOnIdle { d.evidentiaza(a) }; r.waitForIdle(); r.onNode(nod2("Furnizor Unu SRL")).assertIsDisplayed()
    }
}
