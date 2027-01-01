package ro.evidentapfa.app

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import ro.evidentapfa.core.*
import java.io.File
import java.net.URL

/** Facturarea, apăsată ca de om, cu serverul adevărat pornit pe calculator. */
@RunWith(RobolectricTestRunner::class)
class FacturareEcraneTest {
    companion object {
        private lateinit var proces: Process
        private lateinit var server: String
        @BeforeClass @JvmStatic fun porneste() { proces = ProcessBuilder("node", "test/local.js").directory(File("../../Server")).redirectError(ProcessBuilder.Redirect.INHERIT).start(); server = "http://127.0.0.1:" + generateSequence { proces.inputStream.bufferedReader().readLine() }.first { it.startsWith("PORT ") }.drop(5) }
        @AfterClass @JvmStatic fun opreste() { proces.destroy() }
    }
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private fun poza(nume: String) { r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    private fun astept(t: String) = cuPoza { r.waitUntil("nu apare: $t", 15_000) { r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty() } }
    /** Așteaptă rândul și derulează până la el. */
    private fun pana(m: SemanticsMatcher) = cuPoza { r.waitUntil("nu apare: ${m.description}", 15_000) { runCatching { la(m) }.isSuccess } }
    private fun cuPoza(f: () -> Unit) = try { f() } catch (e: Throwable) { println("PE ECRAN: " + r.onAllNodes(SemanticsMatcher("text") { androidx.compose.ui.semantics.SemanticsProperties.Text in it.config }).fetchSemanticsNodes().map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() }); runCatching { poza("esec") }.onFailure { println("POZA $it") }; throw e }
    /** Derulează până la rând, chiar dacă încă nu e desenat. */
    private fun la(m: SemanticsMatcher) { r.waitForIdle(); if (r.onAllNodes(m).fetchSemanticsNodes().isEmpty()) r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m) else runCatching { r.onAllNodes(m).onFirst().performScrollTo() } }
    private fun apasa(t: String) { val m = hasText(t, substring = t.any { it.isDigit() } && t.length < 8) and hasClickAction() and isEnabled(); cuPoza { r.waitUntil("nu se poate apăsa: $t", 15_000) { runCatching { la(m) }.isSuccess } }; r.onAllNodes(m).onFirst().performClick() }
    /** Cât se încarcă ceva, ecranul nu se închide: se apasă până pleacă. */
    private fun inapoi(spre: String) {
        r.waitUntil(15_000) {
            val gata = r.onAllNodes(hasText(spre)).fetchSemanticsNodes().isNotEmpty()
            if (!gata) { runCatching { r.onAllNodesWithContentDescription("Înapoi").onLast().performClick() }; r.waitForIdle() }
            gata
        }
    }
    /** Cât ecranul dinainte încă se închide, atingerea nu face nimic: se apasă până se deschide cel cerut. */
    private fun mergi(t: String, spre: String) = cuPoza { r.waitUntil("nu se deschide: $spre", 15_000) { r.waitForIdle(); val gata = r.onAllNodes(hasText(spre, substring = true)).fetchSemanticsNodes().isNotEmpty(); if (!gata) runCatching { val m = hasText(t) and hasClickAction() and isEnabled(); la(m); r.onAllNodes(m).onFirst().performClick() }; gata } }
    private fun simbol(t: String) { r.waitUntil("nu apare butonul: $t", 15_000) { r.onAllNodes(hasContentDescription(t) and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes(hasContentDescription(t) and hasClickAction()).onLast().performClick() }
    private fun da(t: String) { r.waitForIdle(); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    private fun scrie(c: String, t: String) { val m = hasSetTextAction() and hasText(c); la(m); r.onAllNodes(m).onFirst().performTextReplacement(t) }

    @Test fun deLaSetariLaStorno() {
        Macheta.desenPDF()
        val c = Cont(null, server); runBlocking { c.trimiteCod("facturi.android@exemplu.ro"); c.intra("facturi.android@exemplu.ro", org.json.JSONObject(URL("$server/test/email").readText()).getString("subject").take(6), false) }
        val d = Depozit(Evidenta(nume = "Marin Ana PFA", profil = Profil(Forma.pfa, Regim.real)), Zi.azi(), null, null, c)
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
        apasa("Facturi"); astept("Fă facturile direct de aici"); poza("50-facturi-inceput"); apasa("Pornește facturarea"); astept("Pe factură")
        scrie("CUI", "12345674"); apasa("De la ANAF"); astept("Oradea"); scrie("IBAN", "RO49AAAA1B31007593840000"); pana(hasText("Seria facturilor")); scrie("Pornește de la numărul", "14"); poza("51-facturare-setari")
        apasa("Țin și stocul"); apasa("Gata, pot factura"); astept("Nicio factură încă")
        simbol("Clienți, produse și setări"); apasa("Cum arată factura"); apasa("Modern"); simbol("Culoarea turcoaz"); poza("52-facturare-aspect"); apasa("Salvează"); astept("La fiecare factură"); assertEquals("modern" to "#0f766e", runBlocking { Facturare.dinJson(c.api("GET", "/facturare")) }.let { it.model to it.culoare })
        // Un produs cu stoc
        mergi("Produse și stoc", "Niciun produs"); simbol("Adaugă un produs"); scrie("Nume", "Cană pictată"); scrie("Preț, lei", "45"); apasa("Are stoc"); apasa("Salvează"); astept("0 buc în stoc"); apasa("Cană pictată"); simbol("A intrat"); astept("Ce a intrat"); scrie("Câte", "10"); da("Adaugă în stoc"); astept("+10"); astept("10 buc"); poza("53-produs"); simbol("Înapoi"); astept("10 buc în stoc"); inapoi("Emise")
        // Factura
        apasa("Nouă"); astept("Nume sau CUI"); scrie("Nume sau CUI", "10000008"); apasa("Ia datele de la ANAF"); astept("EXEMPLU SRL"); apasa("Ce facturezi"); astept("Produs sau serviciu"); da("Cană pictată"); scrie("Cantitate", "3"); poza("54-rand"); da("Gata"); astept("3 buc × 45,00"); astept("135,00 lei"); poza("54-factura-noua"); apasa("Emite"); astept("Emiți factura TC 0014?"); da("Emite"); astept("Factura TC 0014"); astept("135,00 lei"); poza("55-factura-emisa")
        apasa("Trimite PDF-ul"); astept("WhatsApp sau altundeva"); da("Deschide PDF"); r.waitUntil(15_000) { File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "exporturi/TC-0014.pdf").let { it.exists() && it.readBytes().estePDF } }
        assertEquals(listOf("TC 0014"), d.netrimise.map { it.document }); apasa("Am încărcat-o la ANAF"); r.waitUntil(15_000) { d.netrimise.isEmpty() }
        // Numerar, cu chitanță: și în registru
        apasa("Trece încasarea"); astept("A plătit?"); da("Numerar"); astept("Fă și chitanța"); da("Trece încasarea"); pana(hasText("Chitanța TCC 0001", substring = true)); poza("56-incasata"); assertEquals(Bani(13_500), d.evidenta!!.registru.operatiuni.single().suma); assertEquals("TC 0014", d.evidenta!!.registru.operatiuni.single().document)
        // Prea mult pentru stoc, apoi storno
        inapoi("Emise"); astept("TC 0014"); astept("Încasată"); poza("57-lista"); apasa("Nouă"); astept("Nume sau CUI"); apasa("EXEMPLU SRL"); apasa("Ce facturezi"); astept("Produs sau serviciu"); da("Cană pictată"); scrie("Cantitate", "8"); da("Gata"); apasa("Emite"); astept("Emiți factura TC 0015?"); da("Emite"); astept("ai 7, vinzi 8 buc"); da("Emite oricum"); astept("Factura TC 0015"); r.waitUntil(15_000) { d.deIncasat.isNotEmpty() }; assertEquals(Bani(36_000), d.deIncasat.single().rest)
        apasa2("Stornează factura"); da("Stornează"); astept("Storno TC 0016"); astept("-360,00 lei"); r.waitUntil(15_000) { d.deIncasat.isEmpty() }; assertEquals(7_000L, ProdusFacturare.lista(runBlocking { c.api("GET", "/facturare/produse") }).single().cantitate)
        // Facturile de la furnizori, după ce contul e legat la ANAF din browser: una la plata din registru, alta ca plată nouă
        runBlocking { val stare = org.json.JSONObject(c.api("POST", "/spv/leaga")).getString("adresa").substringAfter("state="); c.api("POST", "/spv/gata", org.json.JSONObject(mapOf("cod" to "x", "stare" to stare)).toString()) }
        val plata = d.evidenta!!.plata(Zi.azi(), "Extras 7", "HARTIE EXACT", Bani(121_000), Mod.banca, Categorie.altele, 100, false, Origine.romania, 36); r.runOnUiThread { d.modifica { plata.first } }
        inapoi("Emise"); apasa("Actualizează"); r.waitUntil(15_000) { d.facturare?.anaf?.legat == true }; apasa("Primite"); simbol("Caută acum în SPV"); astept("Curent Nord SA"); poza("60-primite")
        // Facturi și plăți: ce e de plătit, ce pare plătit deja și ce a venit prin bancă fără factură
        val banca = ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit\n${Zi.azi().text2};CLIENT MISTERIOS SRL;transfer;;2.500,00\n"), d.evidenta!!).single(); r.runOnUiThread { d.modifica { it.importaExtras(listOf(banca)) } }
        apasa("Plăți"); astept("De plătit"); astept("184,37 lei"); pana(hasText("Pare plătită deja")); pana(hasText("Încasări fără factură")); astept("2.500,00 lei"); poza("60b-plati"); apasa2("CLIENT MISTERIOS SRL"); astept("Venit din activitate"); da("Modifică"); astept("Modifică încasarea"); simbol("Înapoi"); astept("lună deschisă"); apasa("Facturi"); apasa2("Primite"); astept("Curent Nord SA")
        apasa2("HX 4471"); astept("Ai plătit-o deja?"); poza("61-primita"); apasa2("HARTIE EXACT"); astept("Modifică plata"); r.onNode(hasSetTextAction() and hasText("HX 4471")).assertExists(); apasa("Salvează"); r.waitUntil(15_000) { d.evidenta!!.registru.cu(plata.second)!!.document == "HX 4471" }; assertEquals("Hârtie Exact SRL", d.evidenta!!.registru.cu(plata.second)!!.explicatie)
        inapoi("Emise"); apasa2("CN 88"); apasa("Trece la cheltuieli"); astept("Plată nouă"); r.onNode(hasSetTextAction() and hasText("184,37")).assertExists(); poza("62-cheltuiala"); apasa("Salvează plata"); r.waitUntil(15_000) { d.evidenta!!.registru.operatiuni.any { it.document == "CN 88" && it.suma == Bani(18_437) } }
        r.waitUntil(15_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); runBlocking { FacturaPrimita.lista(c.api("GET", "/primite")).facturi.count { it.stare == "folosita" } == 2 } }
        // Extrasul bancar își găsește factura făcută aici, iar plata se trece pe ea.
        runBlocking { c.api("POST", "/facturi", DocumentNou("factura", ParteFactura(nume = "Atelier Brad SRL", adresa = "Str. 1", oras = "Oradea", judet = "BH"), listOf(LinieFactura("Lucrare", "buc", 1000, 25_000)), Zi.azi(), Zi.azi(), "TC", cheie = "din-test-1").json()); d.reiaProprii() }
        val p = ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n${Zi.azi().text2};ATELIER BRAD SRL;TC 0017;;250,00;R1\n"), d.evidenta!!, d.deIncasat).single(); assertEquals("TC 0017", p.factura?.document)
        d.modifica { it.importaExtras(listOf(p)) }; assertNull(runBlocking { d.marcheaza(IncasareOblio.din(listOf(p))) }); assertTrue(d.deIncasat.isEmpty())
        // Încasarea venită prin bancă fără factură primește una: factura rămâne plătită, iar registrul nu are banii de două ori.
        val inainte = d.evidenta!!.registru.operatiuni.size; val deLa = d.evidenta!!.registru.operatiuni.single { it.explicatie.contains("MISTERIOS") }
        inapoi("Emise"); apasa("Plăți"); pana(hasText("Încasări fără factură")); apasa("Fă factura"); astept("Pentru încasarea de 2.500,00 lei"); scrie("Strada și numărul", "Str. 2"); scrie("Localitatea", "Oradea"); apasa("Județul"); da("Bihor"); apasa2("Scrie ce facturezi"); astept("Produs sau serviciu"); scrie("Produs sau serviciu", "Avans"); da("Gata"); astept("Total, fără TVA"); apasa("Emite"); astept("Emiți factura TC 0018?"); da("Emite"); astept("Factura TC 0018"); r.waitUntil(15_000) { d.evidenta!!.registru.cu(deLa.id)!!.document == "TC 0018" }; astept("Prin bancă"); poza("63-factura-din-banca")
        assertEquals(inainte, d.evidenta!!.registru.operatiuni.size); assertTrue(d.deIncasat.isEmpty()); assertEquals("platita", DocumentFactura.lista(runBlocking { c.api("GET", "/facturi?tip=factura") }).first.first { it.document == "TC 0018" }.stare)
    }
    /** Rândul care conține textul, oriunde ar fi în listă. */
    private fun apasa2(t: String) { val m = hasText(t, substring = true) and hasClickAction() and isEnabled(); cuPoza { r.waitUntil("nu se poate apăsa: $t", 15_000) { runCatching { la(m) }.isSuccess } }; r.onAllNodes(m).onFirst().performClick() }
    private val Zi.text2 get() = "%02d.%02d.%d".format(zi, luna, an)
}
