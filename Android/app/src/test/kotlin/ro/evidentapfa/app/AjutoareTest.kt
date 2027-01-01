package ro.evidentapfa.app

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ro.evidentapfa.core.Zi

@RunWith(RobolectricTestRunner::class)
class AjutoareTest {
    @Test fun numaralulCuDe() {
        for ((n, t) in listOf(0 to "0 facturi", 3 to "3 facturi", 19 to "19 facturi", 20 to "20 de facturi", 25 to "25 de facturi", 100 to "100 de facturi", 101 to "101 facturi", 119 to "119 facturi", 120 to "120 de facturi")) assertEquals(t, cate(n, "facturi"))
        val f = ro.evidentapfa.core.DocumentFactura.lista("""{"facturi":[{"id":"a","tip":"factura","serie":"AM","numar":"1","document":"AM 1","emisa":"2026-11-01","scadenta":"2026-12-06","client":"X","total":1,"stare":"intarziata"}],"dupa":null}""").first[0]; assertEquals("Întârzie 25 de zile", f.etichetaCorecta(Zi(2026, 12, 31))); assertEquals("Întârzie 5 zile", f.etichetaCorecta(Zi(2026, 12, 11))); assertEquals("Întârzie o zi", f.etichetaCorecta(Zi(2026, 12, 7)))
        assertEquals("încă 40 de minute", ramas(System.currentTimeMillis() / 1000 + 40 * 60 + 30)); assertEquals("încă 25 de ore", ramas(System.currentTimeMillis() / 1000 + 25 * 3600 + 60))
    }
    @Test fun documentulPreaMareSeRefuza() {
        val e = assertThrows(EroareCuMesaj::class.java) { Atasament.pregateste(ContextFals("mare"), "%PDF-1.4".encodeToByteArray() + ByteArray(Atasament.MAXIM)) }; assertTrue(e.message!!.startsWith("Documentul are peste 5 MB."))
        // O poză se comprimă din ce în ce mai tare, până încape.
        val b = Bitmap.createBitmap(2_400, 1_600, Bitmap.Config.ARGB_8888); val x = java.util.Random(1); for (i in 0 until 2_400 step 4) for (j in 0 until 1_600 step 4) b.setPixel(i, j, x.nextInt() or 0xFF000000.toInt())
        val mare = Atasament.micsorata(b); val mica = Atasament.micsorata(b, mare.size / 2); assertTrue(mare.size <= Atasament.MAXIM); assertTrue("${mica.size} din ${mare.size}", mica.size <= mare.size / 2)
    }
}
