package ro.evidentapfa.app

import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Sincronizarea când ceva se întrerupe la mijloc: nimic nu se pierde și nu se cere omului să aleagă fără rost. */
@RunWith(RobolectricTestRunner::class)
class SincronTest {
    private val s = ServerFals(); @After fun opreste() = s.opreste(); private val c = ContFals(s)
    private val ctx = ContextFals("sincron"); private val gol = Evidenta(nume = "Test", profil = Profil(Forma.pfa, Regim.real)); private val pdf = "%PDF-1.4 fictiv".encodeToByteArray(); private val altPDF = "%PDF-1.4 altul".encodeToByteArray()
    private fun Evidenta.cu(doc: String, lei: Long = 1) = incasare(Demo.azi, doc, "Client", Bani.lei(lei), Mod.banca).first
    private fun telefon() = Depozit(null, Demo.azi, ctx.filesDir, null, Cont(ctx, s.adresa, SeifFals(ctx))).also { d -> File(ctx.filesDir, "evidenta.json").takeIf { it.exists() }?.let { d.dinCont(Evidenta.dinJson(it.readText())) } }
    private fun intrat() = telefon().also { d -> runBlocking { d.cont.intra("ana@exemplu.ro", "123456", false) }; d.inlocuieste(gol.cu("1")); sincron(d) }
    private fun sincron(d: Depozit) = runBlocking { d.cont.sincronizeaza(d); d.cont.sincron }
    private val Evidenta?.documente get() = this?.registru?.operatiuni?.map { it.document }

    // 13
    @Test fun aDouaSchimbareNuFaceDouaVariante() {
        val d = intrat(); d.modifica { it.cu("2") }; val salvat = CountDownLatch(1); val daDrumul = CountDownLatch(1); c.dupaSalvare = { salvat.countDown(); daDrumul.await(10, TimeUnit.SECONDS); 200 }
        // Ca în aplicație: schimbarea nouă oprește sincronizarea în curs și pornește alta.
        runBlocking { val j = launch(Dispatchers.IO) { d.cont.sincronizeaza(d) }; withContext(Dispatchers.IO) { salvat.await(10, TimeUnit.SECONDS) }; d.modifica { it.cu("3") }; j.cancel(); daDrumul.countDown(); j.join() }; c.dupaSalvare = { 200 }
        assertEquals(Cont.Sincron.salvat, sincron(d)); assertNull(d.cont.conflict); assertEquals(listOf("1", "2", "3"), c.evidenta.documente); assertEquals(listOf("1", "2", "3"), d.evidenta.documente)
    }
    @Test fun raspunsulPierdutNuFaceDouaVariante() {
        var d = intrat(); d.modifica { it.cu("2") }; c.dupaSalvare = { 502 }; sincron(d); c.dupaSalvare = { 200 }; d.modifica { it.cu("3") }; d = telefon()   // și după repornirea aplicației
        assertEquals(Cont.Sincron.salvat, sincron(d)); assertNull(d.cont.conflict); assertEquals(listOf("1", "2", "3"), c.evidenta.documente)
        // Varianta altui dispozitiv rămâne însă un conflict adevărat.
        c.date = c.evidenta!!.cu("BROWSER").json(); c.revizie++; d.modifica { it.cu("4") }; assertEquals(Cont.Sincron.conflict, sincron(d))
    }
    // 14
    @Test fun iesireaNuStergeCeNuEInCont() {
        val d = intrat(); d.modifica { it.cu("DOAR AICI") }; c.acces = false; assertThrows(EroareCuMesaj::class.java) { runBlocking { d.iesiDinCont(ctx) } }; assertEquals(listOf("1", "DOAR AICI"), d.evidenta.documente); assertTrue(d.cont.conectat)
    }
    @Test fun sesiuneaExpirataLaIesireNuStergeCeNuEInCont() {
        val d = intrat(); d.modifica { it.cu("DOAR AICI") }; s.pica("GET /cont", 401, "Intră din nou."); assertThrows(EroareCuMesaj::class.java) { runBlocking { d.iesiDinCont(ctx) } }; assertEquals(listOf("1", "DOAR AICI"), d.evidenta.documente); assertEquals("cont-a", d.cont.idProprietar)
        s.raspunsuri["GET /cont"] = { 200 to c.cont() }; runBlocking { d.cont.intra("ana@exemplu.ro", "123456", true) }; assertEquals(Cont.Sincron.salvat, sincron(d)); assertEquals(listOf("1", "DOAR AICI"), c.evidenta.documente)
    }
    // 15
    @Test fun documentulRefuzatNuTineRestulPeLoc() {
        val d = intrat(); d.modifica { it.cu("2").cu("3") }; d.salveazaDocument(pdf, 1); d.salveazaDocument(altPDF, 2); c.documente[3] = pdf; s.pica("PUT /documente/1", 413, "Documentul are peste 5 MB."); assertEquals(Cont.Sincron.salvat, sincron(d))
        assertArrayEquals(altPDF, c.documente[2]); assertArrayEquals(pdf, d.document(3)!!.readBytes()); val n = s.cereri.count { it.ruta == "PUT /documente/1" }; sincron(d); assertEquals("nu se trimite la nesfârșit", n, s.cereri.count { it.ruta == "PUT /documente/1" })
        // La ieșire se spune ce document se pierde, nu că lipsește internetul.
        val e = assertThrows(EroareCuMesaj::class.java) { runBlocking { d.iesiDinCont(ctx) } }; assertTrue(e.message, "1 (Client)" in e.message!! && "internet" !in e.message!!); assertNotNull(d.document(1))
        // Un document mai mic, pus în locul lui, pleacă.
        c.document(1); d.salveazaDocument(altPDF, 1); assertEquals(Cont.Sincron.salvat, sincron(d)); assertArrayEquals(altPDF, c.documente[1]); assertFalse(d.cont.nesalvat); runBlocking { d.iesiDinCont(ctx) }; assertNull(d.evidenta)
    }
    // 17
    @Test fun stergereaContuluiMergePanaLaCapat() {
        val d = intrat(); d.salveazaDocument(pdf, 1); sincron(d); val aPlecat = CountDownLatch(1); val daDrumul = CountDownLatch(1); s.raspunsuri["DELETE /cont"] = { s.pica("GET /cont", 401, "Intră din nou."); aPlecat.countDown(); daDrumul.await(10, TimeUnit.SECONDS); 200 to "{}" }
        // Ecranul se reface cât serverul șterge, iar aplicația revenită în față pornește și o sincronizare, care primește 401.
        runBlocking { val j = launch(Dispatchers.IO) { d.stergeTot(null) }; withContext(Dispatchers.IO) { aPlecat.await(10, TimeUnit.SECONDS) }; val k = launch(Dispatchers.IO) { d.cont.sincronizeaza(d) }; delay(300); j.cancel(); daDrumul.countDown(); j.join(); k.join() }
        assertNull(d.evidenta); assertFalse(File(ctx.filesDir, "evidenta.json").exists()); assertFalse(File(ctx.filesDir, "bonuri").exists()); assertFalse(File(ctx.filesDir, "proprietar").exists()); assertFalse(d.cont.conectat)
    }
    @Test fun stergereaCuRaspunsPierdut() {
        val d = intrat(); s.raspunsuri["DELETE /cont"] = { 0 to "" }; assertThrows(java.io.IOException::class.java) { runBlocking { d.stergeTot(null) } }; assertNotNull("contul există încă", d.evidenta); assertTrue(d.cont.conectat)
        s.raspunsuri["DELETE /cont"] = { s.pica("GET /cont", 401, "Intră din nou."); 0 to "" }; runBlocking { d.stergeTot(null) }; assertNull(d.evidenta); assertFalse(File(ctx.filesDir, "evidenta.json").exists())
    }
    // 18
    @Test fun pozeleScanateSeSterg() { val f = File(ctx.cacheDir, "mlkit_docscan_ui_client/123.jpg").apply { parentFile!!.mkdirs(); writeText("bon") }; Export.curata(ctx); assertFalse(f.exists()) }
    // 19
    @Test fun documentulAlteiOperatiuniNuSeLipeste() {
        val d = intrat(); d.modifica { it.cu("2") }; d.salveazaDocument(pdf, 1); sincron(d); File(ctx.filesDir, "bonuri/1.pdf").delete()   // al operațiunii vechi, comune: doar încă necoborât
        c.date = c.evidenta!!.cu("SOFTWARE").json(); c.revizie++; c.documente[3] = altPDF; d.modifica { it.cu("MOTORINĂ") }; assertEquals(Cont.Sincron.conflict, sincron(d)); runBlocking { d.cont.alege(d, true) }
        assertEquals(Cont.Sincron.salvat, sincron(d)); assertEquals(listOf("1", "2", "MOTORINĂ"), c.evidenta.documente); assertNull("factura din browser nu e a motorinei", d.document(3)); assertFalse(c.documente.containsKey(3)); assertArrayEquals(pdf, d.document(1)!!.readBytes())
    }
    private fun Evidenta.plati(doc: String, nume: String, zi: Int, lei: Long) = plata(Zi(2026, 2, zi), doc, nume, Bani.lei(lei), Mod.banca, Categorie.servicii).first
    /** Pe alt dispozitiv s-a restaurat o copie în care numărul e al altei plăți: documentul celei vechi nu pleacă înapoi din telefonul acesta. */
    @Test fun copiaRestaurataPeAltDispozitivNuLipesteDocumente() {
        val d = intrat(); d.modifica { it.plati("FF 2", "Doi SRL", 2, 20).plati("FF 3", "Trei SRL", 3, 30) }; d.salveazaDocument(pdf, 2); d.salveazaDocument(altPDF, 3); sincron(d); assertEquals(2, c.documente.size)
        c.date = gol.cu("1").plati("ALTA 9", "Alta Firma SRL", 9, 77).plati("FF 3", "Trei SRL", 3, 30).json(); c.revizie++; c.documente -= 2; assertEquals(Cont.Sincron.salvat, sincron(d)); assertNull("factura veche nu e a plății noi", d.document(2)); assertFalse(c.documente.containsKey(2)); assertArrayEquals(altPDF, d.document(3)!!.readBytes())
    }
    /** Documentele rămase după o restaurare făcută în browser se văd acolo; telefonul nu le șterge la prima sincronizare și nici nu dă numărul lor altei plăți. */
    @Test fun documenteleRamaseInContNuSeStergSingure() {
        val d = intrat(); c.documente[2] = pdf; assertEquals(Cont.Sincron.salvat, sincron(d)); assertArrayEquals(pdf, c.documente[2]); d.modifica { it.plati("FF 3", "Trei SRL", 3, 30) }; assertEquals(3, d.evidenta!!.registru.operatiuni.last().id); sincron(d); assertEquals(setOf(2), c.documente.keys.toSet())
        // La restaurarea făcută aici, cu avertisment, pleacă odată cu operațiunile lor.
        d.salveazaDocument(altPDF, 3); sincron(d); assertEquals(setOf(2, 3), c.documente.keys.toSet()); val copie = gol.cu("1"); assertEquals(1, d.documenteFaraLoc(copie)); d.restaureaza(copie); assertEquals(Cont.Sincron.salvat, sincron(d)); assertEquals(setOf(2), c.documente.keys.toSet())
    }
}
