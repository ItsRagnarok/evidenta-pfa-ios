package ro.evidentapfa.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import ro.evidentapfa.core.*
import java.io.ByteArrayOutputStream
import java.io.File

/** Ce nu se poate verifica decât pe un Android adevărat: citirea documentelor, criptarea, PDF-urile și aplicația întreagă. */
@RunWith(AndroidJUnit4::class)
class TelefonTest {
    @get:Rule val r = createEmptyComposeRule()
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private fun poza(nume: String) { r.waitForIdle(); Thread.sleep(600); val b = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(); File(c.getExternalFilesDir(null), "$nume.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** Factură fictivă, cu așezarea în pagină a facturilor Stripe. */
    private fun factura(): ByteArray {
        val d = PdfDocument(); val p = d.startPage(PdfDocument.PageInfo.Builder(595, 770, 1).create())
        fun t(s: String, x: Float, y: Float, m: Float = 9f, gros: Boolean = false) = p.canvas.drawText(s, x, y + m, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = m; typeface = if (gros) Typeface.DEFAULT_BOLD else Typeface.DEFAULT })
        t("Invoice", 30f, 30f, 18f, true)
        listOf("Invoice number" to "AB12CD34-0007", "Date of issue" to "December 21, 2026", "Date due" to "December 21, 2026").forEachIndexed { i, (a, b) -> t(a, 30f, 70f + i * 13, 9f, true); t(b, 110f, 70f + i * 13) }
        listOf("Exemplu Ireland, Limited", "Strada Exemplu 6", "Dublin", "Ireland", "IE VAT IE1234567AB").forEachIndexed { i, s -> t(s, 30f, 125f + i * 13, 9f, i == 0) }
        listOf("Bill to", "Ana Marin", "Oradea", "Romania", "RO TIN 12345674").forEachIndexed { i, s -> t(s, 245f, 125f + i * 13, 9f, i == 0) }
        t("€6.05 due December 21, 2026", 30f, 210f, 14f, true)
        listOf("Subtotal" to "€5.00", "Total excluding tax" to "€5.00", "VAT - Romania (21% on €5.00)" to "€1.05", "Total" to "€6.05", "Amount due" to "€6.05").forEachIndexed { i, (a, b) -> t(a, 300f, 320f + i * 15); t(b, 530f, 320f + i * 15) }
        d.finishPage(p); return ByteArrayOutputStream().also { d.writeTo(it); d.close() }.toByteArray()
    }
    @Test fun citesteFacturaPDF() = runBlocking {
        val x = CititorBon.citeste(c, Atasament.pregateste(c, factura())); val b = x.bon; assertEquals(Bani(105), x.tva)
        assertEquals(Bani(605), b.total); assertEquals("EUR", b.moneda); assertEquals(Zi(2026, 12, 21), b.data); assertEquals("AB12CD34-0007", b.numar); assertEquals(Origine.ue, b.origine); assertTrue(b.furnizor!!.startsWith("Exemplu Ireland"))
    }
    @Test fun citesteBonulDinPoza() = runBlocking {
        val b = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }; val k = Canvas(b)
        listOf("PETROL VEST SRL", "CIF: RO1590082", "MOTORINA        280,00", "TOTAL LEI       280,00", "DATA: 17-12-2026").forEachIndexed { i, s -> k.drawText(s, 60f, 160f + i * 90, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f; typeface = Typeface.MONOSPACE }) }
        val x = CititorBon.citeste(c, Atasament.pregateste(c, ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())).bon
        assertEquals(Bani.lei(280), x.total); assertEquals(Zi(2026, 12, 17), x.data); assertEquals("RO1590082", x.cif)
    }
    @Test fun documentStricatEsteRefuzat() { for (d in listOf("nu e poză", "%PDF-1.4 stricat")) assertThrows(EroareCuMesaj::class.java) { Atasament.pregateste(c, d.encodeToByteArray()) } }
    @Test fun seifulCripteaza() {
        val s = Seif(c, "proba"); s.salveaza("secret-foarte-secret"); assertEquals("secret-foarte-secret", Seif(c, "proba").citeste())
        assertFalse(File(c.noBackupFilesDir, "proba.sigur").readBytes().decodeToString().contains("secret")); s.sterge(); assertNull(s.citeste())
    }
    @Test fun documentelePDFSeFac() {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
        repeat(60) { e = e.incasare(Zi(2026, 12, it % 28 + 1), "MD-$it", "Client cu nume lung și diacritice ășțîâ numărul $it", Bani(123_456), Mod.banca).first }
        for (f in listOf(Export.registru(c, e, 2026, 12), Export.inventar(c, e, 2026), Export.evidentaFiscala(c, e, 2026, Zi(2027, 1, 5)))) Atasament.cuPDF(c, f.readBytes()) { p ->
            assertTrue(p.pageCount in (if ("registru-" in f.name) 2..9 else 1..3))
            p.openPage(0).use { x -> val b = Bitmap.createBitmap(x.width * 2, x.height * 2, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); x.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); File(c.getExternalFilesDir(null), "${f.nameWithoutExtension}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
    /** Butoanele din emailuri pornesc aplicația, iar varianta din browser rămâne în browser. */
    @Test fun legaturileDinEmailuri() {
        fun aleNoastre(u: String) = c.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_ALL).any { it.activityInfo.packageName == c.packageName }
        val s = "https://tincont.electrofield.ro"
        assertTrue(aleNoastre("$s/deschide")); assertTrue(aleNoastre("$s/deschide/abonament")); assertTrue(aleNoastre("tincont://gata"))
        for (x in listOf("", "/app/", "/app/#/intra/a/1", "/descarca", "/gata", "/confidentialitate")) assertFalse(x, aleNoastre(s + x))
    }
    /** Aplicația întreagă, de la prima deschidere: profil, încasare, repornire, date păstrate pe telefon. */
    @Test fun aplicatiaDeLaZero() {
        val d = (c as Aplicatie).depozit
        ActivityScenario.launch(MainActivity::class.java).use {
            fun jos(t: String) = r.onNodeWithText(t).performScrollTo().performClick()
            poza("a1-start"); r.onNode(hasSetTextAction()).performTextInput("Ion Test PFA"); jos("Continuă"); r.waitForIdle(); jos("Începe")
            r.waitUntil(5_000) { d.evidenta != null }; r.waitForIdle(); poza("a1b-prima-zi"); r.onNodeWithContentDescription("Adaugă").performClick(); r.waitUntil(5_000) { r.onAllNodesWithText("Ce adaugi?").fetchSemanticsNodes().isNotEmpty() }; poza("a2a-plus"); r.onNode(hasText("Încasare") and hasClickAction()).performClick()
            r.waitUntil(5_000) { r.onAllNodesWithText("Încasare nouă").fetchSemanticsNodes().isNotEmpty() }; r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("1500,75"); r.onNode(hasSetTextAction() and hasText("Număr")).performTextInput("F-1"); r.onNode(hasSetTextAction() and hasText("Client")).performTextInput("Client SRL"); poza("a2-adauga")
            r.onNodeWithText("Salvează încasarea").performClick(); r.waitUntil(5_000) { d.evidenta!!.registru.operatiuni.size == 1 }; poza("a3-acasa"); r.onNode(hasText("Registru") and hasClickAction()).performClick(); r.waitForIdle(); poza("a4-registru"); r.onNodeWithText("Client SRL").performClick(); r.waitForIdle(); poza("a5-fisa"); r.onNodeWithText("Venit din activitate").assertExists()
        }
        assertEquals(Bani(150_075), Depozit.dePeTelefon(c).evidenta!!.registru.operatiuni.single().suma)
    }
}
