package ro.evidentapfa.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File
import java.net.URL

/** Aplicația și serverul adevărat, pornit pe calculator: conturi, sincronizare, separarea clienților. */
@RunWith(RobolectricTestRunner::class)
class ContTest {
    companion object {
        private lateinit var proces: Process
        private lateinit var server: String
        @BeforeClass @JvmStatic fun porneste() {
            proces = ProcessBuilder("node", "test/local.js").directory(File("../../Server")).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            server = "http://127.0.0.1:" + generateSequence { proces.inputStream.bufferedReader().readLine() }.first { it.startsWith("PORT ") }.drop(5)
        }
        @AfterClass @JvmStatic fun opreste() { proces.destroy() }
        private var n = 0
        private val PDF = "%PDF-1.4 document fictiv".encodeToByteArray()
    }
    /** Un telefon: dosarul și memoria lui, separate de ale celorlalte. */
    private inner class Telefon {
        val ctx = ContextFals("telefon${n++}")
        var d = deschide(); private set
        fun deschide(s: String = server): Depozit { val c = Cont(ctx, s, SeifFals(ctx)); val x = Depozit(null, Demo.azi, ctx.filesDir, null, c); File(ctx.filesDir, "evidenta.json").takeIf { it.exists() }?.let { x.dinCont(Evidenta.dinJson(it.readText())) }; return x }
        fun reporneste(s: String = server) { d = deschide(s) }
        fun intra(email: String) = runBlocking { d.cont.trimiteCod(email); d.cont.intra(email, org.json.JSONObject(URL("$server/test/email").readText()).getString("subject").take(6), d.evidenta != null); d.cont.sincronizeaza(d) }
        fun sincron() = runBlocking { d.cont.sincronizeaza(d); d.cont.sincron }
        fun venit(doc: String, s: Long = 100) { d.modifica { it.incasare(Demo.azi, doc, "Client", Bani.lei(s), Mod.banca).first } }
        val documente get() = d.evidenta?.registru?.operatiuni?.map { it.document }
    }
    private val gol get() = Evidenta(nume = "Test", profil = Profil(Forma.pfa, Regim.real))

    @Test fun telefonNouGasesteTotInCont() {
        val a = Telefon(); a.intra("nou@exemplu.ro"); assertNull(a.d.evidenta); assertTrue(a.d.cont.acces)
        a.d.inlocuieste(Demo.evidenta); a.d.salveazaDocument(PDF, 2); assertEquals(Cont.Sincron.salvat, a.sincron())
        val b = Telefon(); b.intra("NOU@exemplu.ro ")
        assertEquals(Demo.evidenta, b.d.evidenta); assertArrayEquals(PDF, b.d.document(2)!!.readBytes())
        // Și invers, inclusiv ștergerea documentului.
        b.venit("B1"); b.d.sterge(2); b.sincron(); a.sincron(); assertEquals(b.d.evidenta, a.d.evidenta); assertFalse(a.d.cont.nesalvat)
    }
    @Test fun clientiiNuSeAmesteca() {
        val a = Telefon(); a.intra("client.a@exemplu.ro"); a.d.inlocuieste(gol); a.venit("SECRET-A"); a.d.salveazaDocument(PDF, 1); a.sincron()
        val b = Telefon(); b.intra("client.b@exemplu.ro"); assertNull(b.d.evidenta); b.d.inlocuieste(gol); b.venit("B"); b.sincron()
        assertEquals(listOf("B"), b.documente); assertNull(b.d.document(1)); a.sincron(); assertEquals(listOf("SECRET-A"), a.documente)
        // Sesiunea lui A expiră și B încearcă să intre pe telefonul lui A: datele lui A nu ajung în contul lui B.
        URL("$server/test/iesiri").readText(); a.sincron(); assertFalse(a.d.cont.conectat); a.reporneste()
        assertFalse(a.d.cont.esteAlLui("client.b@exemplu.ro")); assertThrows(EroareCuMesaj::class.java) { a.intra("client.b@exemplu.ro") }
        a.d.golesteTelefonul(null); a.d.cont.uita(); a.intra("client.b@exemplu.ro"); assertEquals(listOf("B"), a.documente); assertNull(a.d.document(1))
        val c = Telefon(); c.intra("client.a@exemplu.ro"); assertEquals(listOf("SECRET-A"), c.documente)
    }
    @Test fun faraInternetNuSePierdeNimic() {
        val a = Telefon(); a.intra("offline@exemplu.ro"); a.d.inlocuieste(gol); a.sincron(); a.reporneste("http://127.0.0.1:1")
        a.venit("OFFLINE"); assertEquals(Cont.Sincron.faraInternet, a.sincron()); assertTrue(a.d.cont.conectat); assertTrue(a.d.cont.nesalvat)
        a.reporneste(); assertEquals(Cont.Sincron.salvat, a.sincron()); val b = Telefon(); b.intra("offline@exemplu.ro"); assertEquals(listOf("OFFLINE"), b.documente)
    }
    @Test fun sesiuneExpirataPastreazaCeENesalvat() {
        val a = Telefon(); a.intra("expirat@exemplu.ro"); a.d.inlocuieste(gol); a.sincron(); a.venit("NESALVAT"); URL("$server/test/iesiri").readText(); a.sincron(); assertFalse(a.d.cont.conectat)
        a.reporneste(); a.intra("expirat@exemplu.ro"); assertEquals(Cont.Sincron.salvat, a.d.cont.sincron); assertEquals(listOf("NESALVAT"), a.documente); assertFalse(a.d.cont.nesalvat)
    }
    @Test fun douaTelefoaneInAcelasiTimp() {
        fun pereche(mail: String): Pair<Telefon, Telefon> { val a = Telefon(); a.intra(mail); a.d.inlocuieste(gol); a.sincron(); val b = Telefon(); b.intra(mail); a.venit("A"); b.venit("B"); a.sincron(); assertEquals(Cont.Sincron.conflict, b.sincron()); assertEquals(listOf("B"), b.documente); assertNotNull(b.d.cont.conflict); return a to b }
        val (a, b) = pereche("conf1@exemplu.ro"); runBlocking { b.d.cont.alege(b.d, true) }; assertNull(b.d.cont.conflict); a.sincron(); assertEquals(listOf("B"), a.documente)
        val (_, y) = pereche("conf2@exemplu.ro"); runBlocking { y.d.cont.alege(y.d, false) }; assertEquals(listOf("A"), y.documente); assertEquals(Cont.Sincron.salvat, y.d.cont.sincron)
    }
    @Test fun dupaPerioadaGratuita() {
        val a = Telefon(); a.intra("gata@exemplu.ro"); a.d.inlocuieste(gol); a.venit("1"); a.sincron(); URL("$server/test/expira?email=gata@exemplu.ro").readText(); a.sincron()
        assertFalse(a.d.cont.acces); assertThrows(EroareCuMesaj::class.java) { a.venit("2") }; assertEquals(listOf("1"), a.documente)
        val b = Telefon(); b.intra("gata@exemplu.ro"); assertEquals(listOf("1"), b.documente)
    }
    @Test fun registrulDinainteaConturilorUrcaInCont() { val a = Telefon(); a.d.dinCont(Demo.evidenta); a.intra("vechi@exemplu.ro"); assertEquals(Cont.Sincron.salvat, a.d.cont.sincron); val b = Telefon(); b.intra("vechi@exemplu.ro"); assertEquals(Demo.evidenta, b.d.evidenta) }
    @Test fun stergereaContului() { val a = Telefon(); a.intra("sterge@exemplu.ro"); a.d.inlocuieste(gol); a.sincron(); runBlocking { a.d.stergeTot(null) }; assertFalse(a.d.cont.conectat); a.reporneste(); assertNull(a.d.evidenta); val b = Telefon(); b.intra("sterge@exemplu.ro"); assertNull(b.d.evidenta) }
    /** Pe serverul adevărat: un cont șters de pe alt telefon și făcut din nou cu aceeași adresă nu primește singur registrul vechi. */
    @Test fun contulRefacutNuPrimesteRegistrulVechi() {
        fun vechi(mail: String): Telefon { val a = Telefon(); a.intra(mail); a.d.inlocuieste(gol); a.venit("VECHI"); a.sincron(); val b = Telefon(); b.intra(mail); assertEquals(listOf("VECHI"), b.documente); runBlocking { b.d.stergeTot(null) }
            a.sincron(); assertFalse(a.d.cont.conectat); a.reporneste(); a.intra(mail); assertNotNull(a.d.cont.deAles); assertTrue(a.d.cont.deAles!!.acelasiEmail); assertEquals(listOf("VECHI"), a.documente); val c = Telefon(); c.intra(mail); assertNull("nimic nu a plecat singur", c.d.evidenta); return a }
        val a = vechi("refacut1@exemplu.ro"); a.d.cont.alegeRegistrul(true) { }; assertEquals(Cont.Sincron.salvat, a.sincron()); val c = Telefon(); c.intra("refacut1@exemplu.ro"); assertEquals(listOf("VECHI"), c.documente)
        val x = vechi("refacut2@exemplu.ro"); x.d.cont.alegeRegistrul(false) { x.d.golesteTelefonul(null) }; assertEquals(Cont.Sincron.salvat, x.sincron()); assertNull(x.d.evidenta); val y = Telefon(); y.intra("refacut2@exemplu.ro"); assertNull(y.d.evidenta)
    }
    @Test fun administrarea() = runBlocking {
        val x = Telefon(); x.intra("client.adm@exemplu.ro"); assertFalse(x.d.cont.stare!!.admin); assertThrows(EroareCuMesaj::class.java) { runBlocking { x.d.cont.administrare("", "", 0) } }
        val s = Telefon(); s.intra("sef@exemplu.ro"); assertTrue(s.d.cont.stare!!.admin); assertTrue(s.d.cont.acces); s.reporneste(); assertTrue("rămâne și după repornire", s.d.cont.stare!!.admin)
        val l = s.d.cont.administrare(" client.ADM ", "gratuit", 0); assertEquals(1, l.getInt("total")); val id = l.getJSONArray("conturi").getJSONObject(0).getString("id")
        assertTrue(s.d.cont.administreaza(id, "gratuit-30").startsWith("Acces gratuit până pe")); x.sincron(); assertTrue(x.d.cont.stare!!.accesPana > System.currentTimeMillis() / 1000 + 29 * 86400)
        s.d.cont.administreaza(id, "sterge"); assertEquals(0, s.d.cont.administrare("client.adm", "", 0).getInt("total"))
    }
    @Test fun codGresit() { val a = Telefon(); runBlocking { a.d.cont.trimiteCod("cod@exemplu.ro") }; assertThrows(EroareCuMesaj::class.java) { runBlocking { a.d.cont.intra("cod@exemplu.ro", "abc", false) } }; assertFalse(a.d.cont.conectat) }
}

/** Dosarul unui telefon, separat de ale celorlalte. */
class ContextFals(nume: String) : android.content.ContextWrapper(ApplicationProvider.getApplicationContext()) { private val dosar = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, nume).apply { deleteRecursively(); mkdirs() }
    override fun getFilesDir() = File(dosar, "f").apply { mkdirs() }; override fun getNoBackupFilesDir() = File(dosar, "n").apply { mkdirs() }; override fun getCacheDir() = File(dosar, "c").apply { mkdirs() } }
/** Android Keystore nu există pe calculator; restul stocării e cea reală. */
class SeifFals(c: Context) : Seif(c, "test") { private val f = File(c.noBackupFilesDir, "token"); override fun salveaza(text: String) = f.writeText(text); override fun citeste() = f.takeIf { it.exists() }?.readText(); override fun sterge() { f.delete() } }
