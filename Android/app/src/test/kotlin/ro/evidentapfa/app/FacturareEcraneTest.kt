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
    private fun poza(nume: String) { r.waitForIdle(); val f = File(System.getProperty("capturi")!!, "$nume.png"); f.parentFile!!.mkdirs(); f.outputStream().use { r.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    private fun astept(t: String) = r.waitUntil(15_000) { r.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    /** Derulează până la rând, chiar dacă încă nu e desenat. */
    private fun la(m: SemanticsMatcher) { r.waitForIdle(); if (r.onAllNodes(m).fetchSemanticsNodes().isEmpty()) r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m) else runCatching { r.onAllNodes(m).onFirst().performScrollTo() } }
    private fun apasa(t: String) { val m = hasText(t, substring = t.any { it.isDigit() } && t.length < 8) and hasClickAction() and isEnabled(); r.waitUntil(15_000) { runCatching { la(m) }.isSuccess }; r.onAllNodes(m).onFirst().performClick() }
    /** Cât se încarcă ceva, ecranul nu se închide: se apasă până pleacă. */
    private fun inapoi(spre: String) {
        r.waitUntil(15_000) {
            val gata = r.onAllNodes(hasText(spre, substring = true)).fetchSemanticsNodes().isNotEmpty()
            if (!gata) { runCatching { r.onAllNodesWithContentDescription("Înapoi").onLast().performClick() }; r.waitForIdle() }
            gata
        }
    }
    private fun da(t: String) { r.waitForIdle(); r.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick() }
    private fun scrie(c: String, t: String) { val m = hasSetTextAction() and hasText(c); la(m); r.onAllNodes(m).onFirst().performTextReplacement(t) }

    @Test fun deLaSetariLaStorno() {
        val c = Cont(null, server); runBlocking { c.trimiteCod("facturi.android@exemplu.ro"); c.intra("facturi.android@exemplu.ro", org.json.JSONObject(URL("$server/test/email").readText()).getString("subject").take(6), false) }
        val d = Depozit(Evidenta(nume = "Marin Ana PFA", profil = Profil(Forma.pfa, Regim.real)), Zi.azi(), null, null, c)
        r.setContent { Tema { CompositionLocalProvider(LocalDepozit provides d) { Radacina() } } }
        apasa("Facturile tale"); astept("Fă facturile direct de aici"); poza("50-facturi-inceput"); apasa("Pornește facturarea"); astept("Datele tale")
        scrie("CUI", "12345674"); apasa("Ia datele de la ANAF"); astept("Oradea"); scrie("IBAN", "RO49AAAA1B31007593840000"); la(hasText("Seria facturilor")); scrie("Pornește de la numărul", "14"); poza("51-facturare-setari")
        apasa("Modern"); r.onNodeWithContentDescription("Culoarea #0f766e").performClick(); poza("52-facturare-aspect"); apasa("Țin și stocul"); apasa("Gata, pot factura"); astept("Nicio factură încă")
        // Un produs cu stoc
        r.onNodeWithContentDescription("Setările facturilor").performClick(); apasa("Produse și servicii"); astept("Niciun produs"); r.onNodeWithContentDescription("Adaugă un produs").performClick(); scrie("Nume", "Cană pictată"); scrie("Preț, lei", "45"); apasa("Are stoc"); apasa("Salvează"); astept("În stoc 0 buc"); apasa("Cană pictată"); astept("0 buc în stoc"); scrie("Câte", "10"); apasa("Adaugă în stoc"); astept("10 buc în stoc"); poza("53-produs"); apasa("Renunță"); astept("În stoc 10 buc"); inapoi("Datele tale"); apasa("Renunță"); astept("Nicio factură încă")
        // Factura
        apasa("Factură nouă"); astept("Nume sau CUI"); scrie("Nume sau CUI", "10000008"); apasa("Ia datele de la ANAF"); astept("EXEMPLU SRL"); apasa("Cană pictată"); scrie("Bucăți sau ore", "3"); poza("54-factura-noua"); la(hasText("Total 135,00 lei")); apasa("Emite factura"); da("Emite"); astept("Factură TC 0014"); astept("135,00 lei"); poza("55-factura-emisa")
        apasa("Deschide PDF"); r.waitUntil(15_000) { File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "exporturi/TC-0014.pdf").let { it.exists() && it.readBytes().estePDF } }
        assertEquals(listOf("TC 0014"), d.netrimise.map { it.document }); apasa("Am încărcat-o la ANAF"); r.waitUntil(15_000) { d.netrimise.isEmpty() }
        // Numerar, cu chitanță: și în registru
        apasa("Numerar"); apasa("Trece încasarea"); astept("Încasată"); la(hasText("Chitanța TCC 0001")); poza("56-incasata"); assertEquals(Bani(13_500), d.evidenta!!.registru.operatiuni.single().suma); assertEquals("TC 0014", d.evidenta!!.registru.operatiuni.single().document)
        // Prea mult pentru stoc, apoi storno
        inapoi("Proforme"); astept("TC 0014"); poza("57-lista"); apasa("Factură nouă"); astept("Nume sau CUI"); apasa("EXEMPLU SRL"); apasa("Cană pictată"); scrie("Bucăți sau ore", "8"); apasa("Emite factura"); da("Emite"); astept("ai 7, vinzi 8 buc"); da("Emite oricum"); astept("Factură TC 0015"); assertEquals(Bani(36_000), d.deIncasat.single().rest)
        apasa("Stornează factura"); da("Stornează"); astept("Storno TC 0016"); astept("-360,00 lei"); r.waitUntil(15_000) { d.deIncasat.isEmpty() }; assertEquals(7_000L, ProdusFacturare.lista(runBlocking { c.api("GET", "/facturare/produse") }).single().cantitate)
        // Facturile de la furnizori, după ce contul e legat la ANAF din browser: una la plata din registru, alta ca plată nouă
        runBlocking { val stare = org.json.JSONObject(c.api("POST", "/spv/leaga")).getString("adresa").substringAfter("state="); c.api("POST", "/spv/gata", org.json.JSONObject(mapOf("cod" to "x", "stare" to stare)).toString()) }
        val plata = d.evidenta!!.plata(Zi.azi(), "Extras 7", "HARTIE EXACT", Bani(121_000), Mod.banca, Categorie.altele, 100, false, Origine.romania, 36); r.runOnUiThread { d.modifica { plata.first } }
        inapoi("Proforme"); r.onNodeWithContentDescription("Actualizează").performClick(); r.waitUntil(15_000) { d.facturare?.anaf?.legat == true }; apasa("Primite"); apasa("Caută acum în SPV"); astept("Curent Nord SA"); poza("60-primite")
        // Facturi și plăți: ce e de plătit, ce pare plătit deja și ce a venit prin bancă fără factură
        val banca = ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit\n${Zi.azi().text2};CLIENT MISTERIOS SRL;transfer;;2.500,00\n"), d.evidenta!!).single(); r.runOnUiThread { d.modifica { it.importaExtras(listOf(banca)) } }
        apasa("Facturi și plăți"); astept("De plătit la furnizori: 184,37 lei"); la(hasText("Pare plătită deja")); la(hasText("Bani intrați fără factură: 2.500,00 lei")); poza("60b-plati"); apasa("CLIENT MISTERIOS SRL"); astept("Modifică încasarea"); apasa("Renunță"); astept("Bani intrați fără factură"); inapoi("Proforme"); apasa("Primite"); astept("Curent Nord SA")
        apasa("HX 4471"); astept("Ai plătit-o deja?"); poza("61-primita"); apasa("HARTIE EXACT"); astept("Modifică plata"); r.onNode(hasSetTextAction() and hasText("HX 4471")).assertExists(); apasa("Salvează"); r.waitUntil(15_000) { d.evidenta!!.registru.cu(plata.second)!!.document == "HX 4471" }; assertEquals("Hârtie Exact SRL", d.evidenta!!.registru.cu(plata.second)!!.explicatie)
        inapoi("Proforme"); apasa("CN 88"); apasa("Trece la cheltuieli"); astept("Plată nouă"); r.onNode(hasSetTextAction() and hasText("184,37")).assertExists(); poza("62-cheltuiala"); apasa("Salvează"); r.waitUntil(15_000) { d.evidenta!!.registru.operatiuni.any { it.document == "CN 88" && it.suma == Bani(18_437) } }
        r.waitUntil(15_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); runBlocking { FacturaPrimita.lista(c.api("GET", "/primite")).facturi.count { it.stare == "folosita" } == 2 } }
        // Extrasul bancar își găsește factura făcută aici, iar plata se trece pe ea.
        runBlocking { c.api("POST", "/facturi", DocumentNou("factura", ParteFactura(nume = "Atelier Brad SRL", adresa = "Str. 1", oras = "Oradea", judet = "BH"), listOf(LinieFactura("Lucrare", "buc", 1000, 25_000)), Zi.azi(), Zi.azi(), "TC", cheie = "din-test-1").json()); d.reiaProprii() }
        val p = ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n${Zi.azi().text2};ATELIER BRAD SRL;TC 0017;;250,00;R1\n"), d.evidenta!!, d.deIncasat).single(); assertEquals("TC 0017", p.factura?.document)
        d.modifica { it.importaExtras(listOf(p)) }; assertNull(runBlocking { d.marcheaza(IncasareOblio.din(listOf(p))) }); assertTrue(d.deIncasat.isEmpty())
    }
    private val Zi.text2 get() = "%02d.%02d.%d".format(zi, luna, an)
}
