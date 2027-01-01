package ro.evidentapfa.app

import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Datele unui cont nu ajung niciodată în altul și nu rămân pe telefon după ieșire. */
@RunWith(RobolectricTestRunner::class)
class SigurantaTest {
    private val s = ServerFals(); @After fun opreste() = s.opreste()
    private val gol = Evidenta(nume = "Test", profil = Profil(Forma.pfa, Regim.real))
    private fun cont(id: String, email: String = "ana@exemplu.ro", revizie: Int = 0) = """{"id":"$id","email":"$email","accesPana":${Macheta.acum + 9_999},"proba":true,"abonament":false,"seOpreste":false,"stare":"activ","revizie":$revizie}"""
    private val ctx = ContextFals("siguranta"); private val proprietar get() = File(ctx.filesDir, "proprietar"); private val registru get() = File(ctx.filesDir, "evidenta.json")
    private val scrieri get() = s.cereri.filter { it.ruta.startsWith("PUT") || it.ruta.startsWith("DELETE") }
    /** Un telefon intrat în contul [id], cu registrul salvat. */
    private fun intrat(id: String = "cont-a"): Depozit { s.da("POST /intra", """{"token":"cheie-a","cont":${cont(id)}}"""); s.da("GET /cont", cont(id)); s.da("PUT /evidenta", """{"revizie":1}"""); s.da("GET /documente", """{"documente":[]}"""); s.da("POST /iesire", "{}")
        val d = Depozit(null, Demo.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))); runBlocking { d.cont.intra("ana@exemplu.ro", "123456", false) }; d.inlocuieste(gol.incasare(Demo.azi, "SECRET", "Client", Bani.lei(5), Mod.banca).first); runBlocking { d.cont.sincronizeaza(d) }; assertEquals(Cont.Sincron.salvat, d.cont.sincron); s.da("GET /cont", cont(id, revizie = 1)); return d }

    @Test fun fiecareCerereSpuneContul() { intrat(); val dupa = s.cereri.filter { it.ruta != "POST /intra" }; assertTrue(dupa.isNotEmpty()); assertTrue(dupa.all { it.cont == "cont-a" && it.cheie == "Bearer cheie-a" }); assertEquals("ana@exemplu.ro\ncont-a", proprietar.readText()) }

    /** Contul șters și făcut din nou cu aceeași adresă are alt număr: registrul vechi așteaptă alegerea omului. */
    @Test fun contRefacutCuAceeasiAdresa() {
        for (pastreaza in listOf(false, true)) {
            File(ctx.filesDir, "bonuri").deleteRecursively(); val d = intrat(); d.salveazaDocument(Macheta.PDF, 1); s.pica("GET /cont", 401, "Intră din nou."); runBlocking { d.cont.sincronizeaza(d) }; assertFalse(d.cont.conectat); s.cereri.clear()
            s.da("POST /intra", """{"token":"cheie-b","cont":${cont("cont-b")}}"""); s.da("GET /cont", cont("cont-b")); s.da("GET /evidenta", """{"date":null,"revizie":0}"""); s.raspunsuri["PUT /documente/1"] = { 200 to "{}" }
            runBlocking { d.cont.intra("ana@exemplu.ro", "123456", true) }; val a = d.cont.deAles; assertNotNull("trebuie întrebat omul", a); assertTrue(a!!.acelasiEmail)
            // Cheia nouă nu e încă folosită: nimic nu pleacă în contul nou, orice ar cere aplicația.
            runBlocking { d.cont.sincronizeaza(d) }; assertTrue(s.cereri.none { it.cheie == "Bearer cheie-b" }); assertTrue(scrieri.isEmpty()); assertEquals("cont-a", d.cont.idProprietar)
            d.cont.alegeRegistrul(pastreaza) { d.golesteTelefonul(ctx) }; runBlocking { d.cont.sincronizeaza(d) }; assertNull(d.cont.deAles); assertEquals("cont-b", d.cont.idProprietar)
            if (pastreaza) { assertTrue("SECRET" in s.cereri.last { it.ruta == "PUT /evidenta" }.corp); assertEquals("cont-b", s.cereri.last { it.ruta == "PUT /evidenta" }.cont); assertTrue(s.cereri.any { it.ruta == "PUT /documente/1" }) }
            else { assertNull(d.evidenta); assertFalse(registru.exists()); assertNull(d.document(1)); assertTrue(scrieri.isEmpty()) }
            d.golesteTelefonul(ctx); d.cont.uita()
        }
    }
    /** Google poate răspunde cu alt cont decât cel scris: registrul altcuiva nu se poate păstra. */
    @Test fun altContPrinGoogle() {
        val d = intrat(); s.cereri.clear(); s.da("POST /google", """{"token":"cheie-x","cont":${cont("cont-x", "ion@exemplu.ro")}}"""); runBlocking { d.cont.intraGoogle("ana@exemplu.ro", "bilet", true) }
        assertFalse(d.cont.deAles!!.acelasiEmail); assertThrows(IllegalStateException::class.java) { d.cont.alegeRegistrul(true) { } }; assertNotNull(d.evidenta); assertTrue(scrieri.isEmpty())
        runBlocking { d.cont.renuntaLaIntrare() }; assertNull(d.cont.deAles); assertEquals("Bearer cheie-x", s.cereri.last { it.ruta == "POST /iesire" }.cheie); assertNotNull(d.evidenta); assertEquals("cont-a", d.cont.idProprietar)
    }
    /** Și dacă serverul nu ar verifica antetul, un alt număr de cont oprește sincronizarea înainte de orice scriere. */
    @Test fun altNumarDeCont() { val d = intrat(); d.modifica { it.incasare(Demo.azi, "NOU", "Client", Bani.lei(7), Mod.banca).first }; s.cereri.clear(); s.da("GET /cont", cont("cont-b")); runBlocking { d.cont.sincronizeaza(d) }; assertTrue(scrieri.isEmpty()); assertTrue(d.cont.deAles!!.acelasiEmail); assertEquals("cont-a", d.cont.idProprietar); assertNotNull(d.evidenta) }
    /** 412 cu altCont: cheia de pe telefon e a altui cont. Nu se scrie nimic, se reia contul. */
    @Test fun raspunsPentruAltCont() {
        val d = intrat(); d.modifica { it.incasare(Demo.azi, "NOU", "Client", Bani.lei(7), Mod.banca).first }; s.cereri.clear()
        s.raspunsuri["GET /cont"] = { c -> if (c.cont != null && c.cont != "cont-b") 412 to """{"altCont":true,"eroare":"Alt cont."}""" else 200 to cont("cont-b", "ion@exemplu.ro") }
        runBlocking { d.cont.sincronizeaza(d) }; assertTrue(scrieri.isEmpty()); assertNotNull(d.cont.deAles); assertFalse(d.cont.deAles!!.acelasiEmail); assertEquals(listOf("SECRET", "NOU"), d.evidenta!!.registru.operatiuni.map { it.document }); assertEquals("cont-a", d.cont.idProprietar)
        assertThrows(Cont.AltContul::class.java) { runBlocking { val x = intratDinNou(); s.raspunsuri["POST /facturi"] = { 412 to """{"altCont":true}""" }; x.cont.api("POST", "/facturi", "{}") } }
    }
    private fun intratDinNou() = Macheta.cont(s).let { Depozit(gol, Demo.azi, null, null, it) }

    @Test fun iesireaStergeIntaiDatele() {
        val d = intrat(); d.salveazaDocument(Macheta.PDF, 1); s.raspunsuri["PUT /documente/1"] = { 200 to "{}" }; val export = File(ctx.cacheDir, "exporturi/registru.pdf").apply { parentFile!!.mkdirs(); writeText("secret") }
        // Dacă golirea nu merge, registrul rămâne al contului lui: nu se pierde proprietarul și nici cheia.
        assertThrows(IllegalStateException::class.java) { runBlocking { d.cont.iesi { error("nu se poate șterge") } } }; assertTrue(d.cont.conectat); assertEquals("cont-a", d.cont.idProprietar); assertTrue(proprietar.exists()); assertTrue(s.cereri.none { it.ruta == "POST /iesire" })
        runBlocking { d.cont.iesi { assertTrue("proprietarul se uită abia după date", proprietar.exists()); d.golesteTelefonul(ctx); assertTrue(proprietar.exists()) } }
        assertNull(d.evidenta); assertFalse(registru.exists()); assertFalse(File(ctx.filesDir, "bonuri").exists()); assertFalse(export.exists()); assertFalse(proprietar.exists()); assertFalse(d.cont.conectat); assertEquals("Bearer cheie-a", s.cereri.last { it.ruta == "POST /iesire" }.cheie)
        val x = Depozit(null, Demo.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))); assertNull(x.cont.proprietar); assertFalse(x.cont.conectat)
    }
    @Test fun raspunsulTarziuNuScrieNimic() {
        val d = intrat(); val aPlecat = CountDownLatch(1); val daDrumul = CountDownLatch(1); fun incet(corp: String) = { _: ServerFals.Cerere -> aPlecat.countDown(); daDrumul.await(10, TimeUnit.SECONDS); 200 to corp }
        s.raspunsuri["GET /facturare"] = incet(Macheta.facturare); s.raspunsuri["GET /primite"] = incet(Macheta.primite)
        runBlocking { val eroare = CompletableDeferred<Throwable?>(); val j = launch(Dispatchers.IO) { eroare.complete(runCatching { d.iaFacturare() }.exceptionOrNull()) }; withContext(Dispatchers.IO) { aPlecat.await(10, TimeUnit.SECONDS) }; d.cont.iesi { d.golesteTelefonul(ctx) }; daDrumul.countDown(); j.join(); assertTrue("${eroare.await()}", eroare.await() is Cont.RaspunsTarziu) }
        assertNull(d.facturare); assertNull(d.evidenta); assertFalse(registru.exists())
    }
    /** Sincronizarea prinsă la mijloc de ieșire nu aduce registrul înapoi pe telefon. */
    @Test fun sincronizareaIntarziataNuReadeceRegistrul() {
        val d = intrat(); s.da("GET /cont", cont("cont-a", revizie = 2)); val aPlecat = CountDownLatch(1); val daDrumul = CountDownLatch(1); val nou = JSONObject().put("date", gol.json()).put("revizie", 2).toString(); s.raspunsuri["GET /evidenta"] = { aPlecat.countDown(); daDrumul.await(10, TimeUnit.SECONDS); 200 to nou }
        runBlocking { val j = launch(Dispatchers.IO) { d.cont.sincronizeaza(d) }; withContext(Dispatchers.IO) { aPlecat.await(10, TimeUnit.SECONDS) }; d.cont.iesi { d.golesteTelefonul(ctx) }; daDrumul.countDown(); j.join() }
        assertNull(d.evidenta); assertFalse(registru.exists()); assertFalse(proprietar.exists())
    }
    /** Documentul fără operațiune rămâne în cont până îl șterge omul. Cel șters aici pleacă doar dacă registrul din cont e cel știut. */
    @Test fun documentulStersPleacaCuBaza() {
        val d = intrat(); s.da("GET /documente", """{"documente":[{"id":9,"amprenta":"x"}]}"""); s.raspunsuri["DELETE /documente/9"] = { 409 to """{"eroare":"Registrul s-a schimbat."}""" }; runBlocking { d.cont.sincronizeaza(d) }; assertTrue(s.cereri.none { it.ruta == "DELETE /documente/9" }); assertEquals(Cont.Sincron.salvat, d.cont.sincron)
        d.cont.documentSchimbat(9); runBlocking { d.cont.sincronizeaza(d) }; assertEquals("baza=1", s.cereri.last { it.ruta == "DELETE /documente/9" }.query); assertTrue("un refuz se mai încearcă", d.cont.nesalvat); s.da("DELETE /documente/9", "{}"); runBlocking { d.cont.sincronizeaza(d) }; assertFalse(d.cont.nesalvat); assertEquals(Cont.Sincron.salvat, d.cont.sincron)
    }
    @Test fun fisiereleTemporareSeSterg() {
        val f = listOf("exporturi/TC-1.pdf", "camera/bon.jpg", "citit123.pdf").map { File(ctx.cacheDir, it).apply { parentFile!!.mkdirs(); writeText("secret") } }; val alta = File(ctx.cacheDir, "altceva.txt").apply { writeText("x") }
        Export.curata(ctx); assertTrue(f.none { it.exists() }); assertTrue(alta.exists())
    }
}
