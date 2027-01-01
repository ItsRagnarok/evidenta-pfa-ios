package ro.evidentapfa.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ro.evidentapfa.core.*
import java.io.File

/** Aceleași ecrane pe un telefon îngust, cu literele mărite la 1,3. */
class LitereMariTest : MachetaTest() { override val litere get() = 1.3f; override val latime get() = 360 }

/** Fiecare ecran din macheta aprobată, cu datele ei, pe luminos și pe întunecat: capturi de pus lângă desen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
open class MachetaTest {
    protected open val litere get() = 1f; protected open val latime get() = 390
    @get:Rule val r = createAndroidComposeRule<ComponentActivity>()
    private val s = Macheta.server(); @After fun opreste() = s.opreste(); @Before fun desen() = Macheta.desenPDF()
    private var inchis by mutableStateOf(false)
    private fun poza(nume: String) { for ((x, i) in if (litere == 1f) listOf("" to false, "-intunecat" to true) else listOf("-mare" to false)) { inchis = i; r.waitForIdle()
        val f = File(System.getProperty("capturi")!!, "macheta/$nume$x.png"); f.parentFile!!.mkdirs(); f.outputStream().use { totul(r).compress(Bitmap.CompressFormat.PNG, 100, it) } }; inchis = false; r.waitForIdle() }
    private fun arata(h: Int = 844, d: Depozit = depozit(), continut: @Composable () -> Unit = { Radacina() }): Depozit { if (h != 844 || litere != 1f) { RuntimeEnvironment.setQualifiers("w${latime}dp-h${h}dp-xhdpi"); RuntimeEnvironment.setFontScale(litere); r.activityRule.scenario.recreate() }
        r.setContent { Tema(inchis) { CompositionLocalProvider(LocalDepozit provides d) { continut() } } }; r.waitForIdle(); return d }
    private fun depozit(e: Evidenta? = Macheta.evidenta) = Depozit(e, Macheta.azi, null, null, Macheta.cont(s)).also { runBlocking { it.iaFacturare(); it.reiaProprii(); it.iaEmise("factura"); it.iaPrimite() } }
    private fun astept(t: String) = r.waitUntil("nu apare: $t", 15_000) { r.onAllNodes(hasText(t, substring = true) or hasContentDescription(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    private fun apasa(t: String) { r.waitUntil("nu se poate apăsa: $t", 15_000) { r.onAllNodes((hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; r.onAllNodes((hasText(t) or hasContentDescription(t)) and hasClickAction() and isEnabled()).onFirst().performClick(); r.waitForIdle() }
    private fun du(t: String) { r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(t)); apasa(t) }

    @Test fun acasa() { arata(1919); astept("Cine îți e dator"); poza("Main"); apasa("Adaugă"); astept("Ce adaugi?"); poza("Plus") }
    @Test fun acasaGoala() { s.da("GET /facturi/lista", """{"data":[],"netrimise":[]}"""); arata(847, depozit(Macheta.evidenta.copy(registru = Registru()))); astept("Bine ai venit"); poza("AcasaGoala") }
    @Test fun registru() { arata(1160); apasa("Registru"); astept("Hârtie Exact SRL"); poza("Registru"); apasa("Hârtie Exact SRL"); astept("Lipsește factura"); poza("Operatiune") }
    @Test fun inchideLuna() { arata(); apasa("Registru"); apasa("Luna precedentă"); apasa("Acțiuni"); apasa("Închide luna"); astept("Închizi luna noiembrie?"); poza("InchideLuna") }
    @Test fun verificare() { val e = Macheta.evidenta.redeschideLuna(2025, 10).plata(Zi(2025, 11, 3), "B 200", "Hârtie Exact SRL", Bani(5_000), Mod.banca, Categorie.materiale).first.plata(Zi(2026, 2, 3), "B-200", "Hârtie Exact SRL", Bani(5_000), Mod.banca, Categorie.materiale).first
        arata(if (litere == 1f) 1100 else 1500, depozit(e)); apasa("Registru"); apasa("Acțiuni"); apasa("Verifică registrul"); astept("de văzut"); poza("Verificare") }
    @Test fun cautare() { arata(); apasa("Caută"); r.onNode(hasSetTextAction()).performTextInput("atelier"); astept("Factură nouă pentru"); poza("Cautare") }
    @Test fun plata() { arata(934); apasa("Adaugă"); apasa("Plată"); r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("1.210,00"); r.onNode(hasSetTextAction() and hasText("Număr")).performTextInput("HX 4471"); r.onNode(hasSetTextAction() and hasText("Furnizor")).performTextInput("Hârtie Exact SRL"); poza("Adauga") }
    @Test fun incasare() { arata(); apasa("Adaugă"); apasa("Încasare"); r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextInput("4.100,00"); astept("Pare plata facturii AM 0038"); r.onNode(hasText("Pare plata facturii AM 0038")).performClick(); poza("Incasare") }
    private val extras = "Data;Partener;Detalii;Debit;Credit;Referinta\n19.12.2026;Papetaria Mea SRL;plată POS;100,00;;R1\n18.12.2026;Client Nou Doi SRL;avans proiect;;2.600,00;R2\n23.12.2026;CASA LEMN SRL;AM 0035;;3.200,00;R3\n22.12.2026;Orange Romania;factura;55,20;;R4\n21.12.2026;OMV PETROM;card;310,00;;R5\n"
    @Test fun extras() { arata(916) { ExtrasEcran(androidx.navigation.compose.rememberNavController(), extras) }; astept("Spune ce sunt"); poza("Extras"); apasa("Papetaria Mea SRL"); astept("Materiale și marfă"); apasa("Materiale și marfă"); poza("ExtrasAlege") }
    @Test fun extrasGol() { arata { ExtrasEcran(androidx.navigation.compose.rememberNavController()) }; astept("Alege fișierul"); poza("ExtrasGol") }
    @Test fun oblio() { val d = Depozit(Demo.evidenta, Demo.azi, null, null, oblio = Demo.oblio).also { it.puneContOblio(ContOblio("a", "cheie", FirmaOblio("12345674", "Ana Marin PFA"))) }; arata(844, d) { OblioEcran(androidx.navigation.compose.rememberNavController()) }; apasa("Caută toate încasările"); astept("De importat"); poza("OblioImport") }
    @Test fun facturi() { arata(995); apasa("Facturi"); astept("Netrimisă în SPV"); poza("Facturi"); apasa("Primite, 2"); astept("Vin singure din SPV"); poza("Primite"); apasa("Plăți"); astept("Încasări fără factură"); poza("FacturiPlati") }
    @Test fun primita() { arata(); apasa("Facturi"); apasa("Primite, 2"); apasa("Enel Energie"); astept("Sigiliul ANAF"); poza("Primita") }
    @Test fun factura() { arata(956); apasa("Facturi"); r.onAllNodes(hasText("AM 0038, 30 dec") and hasClickAction()).onFirst().performClick(); astept("Unde a ajuns"); val lista = r.onAllNodes(hasScrollToNodeAction()).onFirst(); r.waitUntil(15_000) { runCatching { lista.performScrollToNode(hasText("Randări 3D", substring = true)) }.isSuccess }; lista.performScrollToIndex(0); poza("Factura"); apasa("Trece încasarea"); apasa("Numerar"); poza("Incaseaza") }
    @Test fun facturaNoua() { arata(); apasa("Facturi"); apasa("Nouă"); astept("Nume sau CUI"); apasa("Atelier Brad SRL"); apasa("Ce facturezi"); apasa("Design interior"); poza("Rand"); apasa("Gata"); du("Adaugă un rând"); apasa("Randare 3D"); r.onNode(hasSetTextAction() and hasText("Cantitate")).performTextReplacement("4"); apasa("Gata"); poza("FacturaNoua")
        du("Vezi cum o primește clientul"); astept("pagina 1"); poza("Previzualizare"); apasa("Emite"); astept("Emiți factura AM 0039?"); poza("Confirma") }
    @Test fun setariFacturi() { arata(); apasa("Facturi"); apasa("Clienți, produse și setări"); astept("4, cu date gata puse"); poza("Facturare"); apasa("Clienți"); astept("de plată"); poza("Clienti"); apasa("Studio Nord SRL"); astept("Facturat"); poza("Client") }
    @Test fun produse() { arata(); apasa("Facturi"); apasa("Clienți, produse și setări"); apasa("Produse și stoc"); astept("Se termină"); poza("Produse"); apasa("Cană pictată"); astept("Mișcări"); poza("Produs"); apasa("A intrat"); astept("Ce a intrat"); poza("ProdusMiscare") }
    @Test fun dateFactura() { arata(1090); apasa("Facturi"); apasa("Clienți, produse și setări"); apasa("Datele tale și seriile"); astept("Urmează CH 0012"); poza("SetariFacturi") }
    @Test fun modelSiSpv() { arata(); apasa("Facturi"); apasa("Clienți, produse și setări"); apasa("Cum arată factura"); astept("Culoarea roz"); astept("pagina 1"); poza("Model"); apasa("Înapoi"); apasa("SPV, e-Factura"); astept("O faci o dată"); poza("SPV") }
    @Test fun taxe() { arata(1761); apasa("Taxe"); r.onNode(hasSetTextAction()).performTextInput("5.000,00"); poza("Taxe") }
    @Test fun declaratie() { val d = arata(1305); r.runOnIdle { val t = d.evidenta!!.termeneDeAratat(d.azi).first { it.fel == Termen.Fel.d212 }; d.modifica { it.bifeazaPas("${t.cheie}#0", true).bifeazaPas("${t.cheie}#1", true) } }; apasa("Taxe"); du("Declarația unică"); apasa("CAS"); poza("Declaratie") }
    @Test fun termene() { val d = arata(1059); r.runOnIdle { d.modifica { e -> e.bifeaza(e.termeneDeAratat(d.azi).first { it.fel == Termen.Fel.evidentaFiscala }, true) } }; apasa("Taxe"); apasa("Termene"); astept("Mai încolo"); poza("Termene"); apasa(TexteTVA.D301); r.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Fă-o de pe calculator")); r.onAllNodes(isToggleable()).onFirst().performClick(); poza("Termen") }
    private fun strain(h: Int, ce: String) { arata(h, depozit(Macheta.cuStraini)); apasa("Taxe"); apasa("Termene"); apasa(ce) }
    @Test fun d301() { strain(if (litere == 1f) 3500 else 4700, TexteTVA.D301); astept("Cum depui"); apasa("Exemplu Ireland, Limited"); apasa("Curs valutar"); for (x in listOf("Nu ai semnătură electronică?", "Nu ai cod special de TVA?", "Factura are deja TVA", "Copiază întrebarea pentru ANAF")) apasa(x); poza("D301") }
    /** Omul a aflat de la ANAF și a ales: o singură sumă peste tot. */
    @Test fun d301Ales() { val e = Macheta.cuStraini.let { e -> e.alegeTVA(e.registru.operatiuni.filter { it.tvaFactura != null }.map { it.id }, false) }; arata(if (litere == 1f) 1750 else 2300, depozit(e)); apasa("Taxe"); apasa("Termene"); poza("TermeneAles"); apasa(TexteTVA.D301); astept("Cum depui"); apasa("Nor Albastru Inc."); poza("D301ales") }
    @Test fun d390() { strain(if (litere == 1f) 2050 else 2700, TexteTVA.D390); astept("Nu plătești nimic"); apasa("Exemplu Ireland, Limited"); apasa("Nu ai cod special de TVA?"); poza("D390") }
    @Test fun termeneCuStraini() { arata(900, depozit(Macheta.cuStraini)); apasa("Taxe"); apasa("Termene"); astept("De plătit între"); poza("TermeneStraini"); apasa(TexteTVA.D301); poza("D301sus") }
    /** O factură din octombrie, plătită în decembrie. */
    @Test fun termenTrecut() { val e = Macheta.cuStraini.plata(Zi(2026, 12, 28), "IE-20", "Exemplu Ireland, Limited", Bani(44_000), Mod.banca, Categorie.software, origine = Origine.ue, dataFactura = Zi(2026, 10, 20)).first
        arata(1100, depozit(e)); apasa("Taxe"); apasa("Termene"); astept("a trecut"); poza("TermeneTrecute"); apasa(TexteTVA.D301); astept("Depune cât mai repede."); poza("D301trecut") }
    @Test fun plataDinStrainatate() { val d = arata(if (litere == 1f) 1400 else 1700, depozit(Macheta.cuStraini)); apasa("Registru"); r.runOnIdle { d.arata(d.evidenta!!.registru.operatiuni.single { it.document == "INV-2026-000118" }) }; apasa("Modifică"); astept("TVA pe factură, EUR"); poza("AdaugaStrain")
        apasa("Categorie"); apasa("Echipament"); r.onNode(hasSetTextAction() and hasText("Suma, lei")).performTextReplacement("900,00"); poza("AdaugaProdus"); apasa("Categorie"); apasa("Software și abonamente"); poza("AdaugaDiferit") }
    @Test fun ghidulStrain() { arata(1100); apasa("Setări"); du("Cum fac?"); du("Cumpăr din străinătate"); poza("SubiectStrain") }
    @Test fun inventar() { arata(); apasa("Taxe"); apasa("Termene"); apasa("Inventar la final de an"); du("Completează și fă PDF-ul"); val x = Macheta.evidenta.soldDinRegistru(Macheta.azi); r.onNode(hasSetTextAction() and hasText("Sold în bancă, lei")).performTextInput(x.banca.text); poza("Inventar") }
    @Test fun cumFac() { arata(1043); apasa("Setări"); du("Cum fac?"); poza("CumFac"); apasa("Trimit în e-Factura"); poza("Subiect") }
    @Test fun setari() { arata(1056); apasa("Setări"); poza("Setari"); apasa("Activitatea"); poza("Activitate"); apasa("Înapoi"); apasa("Situația ta și salarii"); apasa("Calculează din salariul pe lună"); r.onNode(hasSetTextAction()).performTextInput("5.283,00"); poza("Situatie") }
    @Test fun contul() { arata(); apasa("Setări"); du("Dispozitive"); astept("Chrome pe Windows"); poza("Dispozitive"); apasa("Înapoi"); du("Abonament"); astept("Visa"); poza("Abonament"); apasa("Înapoi"); du("Șterge contul"); poza("StergeCont") }
    private fun neintrat() = Depozit(null, Macheta.azi, null, null, Cont(null, s.adresa))
    @Test fun intrare() { s.da("POST /cod", "{}"); arata(d = neintrat()) { Intrare(true, true) }; poza("Intrare"); r.onNode(hasSetTextAction()).performTextInput("ana@exemplu.ro"); du2("Continuă cu emailul"); astept("Verifică emailul"); r.onNode(hasSetTextAction()).performTextInput("482"); poza("Verifica") }
    private fun du2(t: String) { r.onNode(hasText(t) and hasClickAction()).performScrollTo(); apasa(t) }
    @Test fun altCont() { s.da("POST /cod", "{}"); s.da("POST /intra", """{"token":"t","cont":{"id":"cont-nou","email":"ana@exemplu.ro","accesPana":${Macheta.acum + 9999},"proba":true,"abonament":false,"seOpreste":false,"stare":"gratuit","revizie":0}}""")
        val ctx = ContextFals("macheta"); File(ctx.filesDir, "proprietar").writeText("ana@exemplu.ro\ncont-vechi"); val d = Depozit(Macheta.evidenta, Macheta.azi, null, null, Cont(ctx, s.adresa, SeifFals(ctx))); arata(d = d) { Intrare(false, true) }; r.onNode(hasSetTextAction()).performTextInput("ana@exemplu.ro"); du2("Continuă cu emailul"); astept("Verifică emailul"); r.onNode(hasSetTextAction()).performTextInput("482135"); astept("Păstrezi registrul de pe telefon?"); poza("AltCont") }
    private fun stare(x: String, pana: Long = 0) = Cont(null, s.adresa).apply { stare = StareCont("ana@exemplu.ro", pana, false, false, false, x, true, Macheta.acum + 86_000, id = "cont-a") }
    @Test fun card() { arata(d = Depozit(null, Macheta.azi, null, null, stare("nou"))); poza("Card") }
    @Test fun contInchis() { arata(d = Depozit(Macheta.evidenta, Macheta.azi, null, null, stare("picata"))); poza("ContInchis") }
    @Test fun pasii() { s.da("POST /firma", """{"cui":"12345674","denumire":"ANA MARIN PFA","nume":"Ana Marin PFA","forma":"pfa","regCom":"F2024000001057","adresa":"Str. Exemplu 1, Oradea","caen":"6210","deLa":"2024-05-01","potrivit":true}""")
        arata(d = Depozit(null, Macheta.azi, null, null, stare("activ", Macheta.acum + 9999))); r.onNode(hasSetTextAction()).performTextInput("12345674"); apasa("Caută"); astept("Găsită la ANAF"); poza("PasCUI"); du2("Da, e activitatea mea"); poza("PasForma"); du2("Continuă"); du2("Angajat"); poza("PasImpozit") }
    @Test fun blocat() { arata { Blocat(null) { } }; poza("Blocat") }
}
/** Tot ecranul: aplicația și, peste ea, foile sau ferestrele deschise, cu umbra lor. */
internal fun totul(r: androidx.compose.ui.test.junit4.ComposeTestRule): Bitmap { val a = r.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap(); val o = Bitmap.createBitmap(a.width, a.height, Bitmap.Config.ARGB_8888); val k = android.graphics.Canvas(o); k.drawBitmap(a, 0f, 0f, null)
    for (x in org.robolectric.shadows.ShadowDialog.getShownDialogs().filter { it.isShowing }) { val v = x.window!!.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val h = android.os.HandlerThread("copie").apply { start() }; val gata = java.util.concurrent.CountDownLatch(1)
        android.view.PixelCopy.request(x.window!!, b, { gata.countDown() }, android.os.Handler(h.looper)); org.robolectric.Shadows.shadowOf(h.looper).idle(); gata.await(3, java.util.concurrent.TimeUnit.SECONDS); h.quit()
        if (v.width < o.width) k.drawColor(0x80000000.toInt()); k.drawBitmap(b, (o.width - v.width) / 2f, (o.height - v.height) / 2f, null) }; return o }
