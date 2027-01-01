package ro.evidentapfa.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ro.evidentapfa.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Un document gata de atașat: PDF neschimbat sau imagine transformată în JPEG. */
object Atasament {
    private fun necitibil(): Nothing = throw EroareCuMesaj("Documentul nu poate fi deschis. Alege un PDF fără parolă sau o poză.")
    /** Cât primește contul pentru un document. */
    const val MAXIM = 5_000_000
    fun pregateste(c: Context, d: ByteArray): ByteArray {
        if (d.estePDF && d.size > MAXIM) throw EroareCuMesaj("Documentul are peste 5 MB. Micșorează PDF-ul sau alege o poză a lui.")
        return try {
            if (d.estePDF) { if (cuPDF(c, d) { it.pageCount } < 1) necitibil(); d }
            else imagine(d).let { b -> micsorata(b) }
        } catch (_: Exception) { necitibil() }
    }
    /** Poza se comprimă până încape în cont, la nevoie din ce în ce mai tare. */
    internal fun micsorata(b: Bitmap, maxim: Int = MAXIM): ByteArray { var r = ByteArray(0)
        for ((latura, calitate) in listOf(2_200 to 80, 2_200 to 60, 1_600 to 60, 1_200 to 50)) { r = ByteArrayOutputStream().also { b.scaledLa(latura).compress(Bitmap.CompressFormat.JPEG, calitate, it) }.toByteArray(); if (r.size <= maxim) break }
        return r }

    private fun Bitmap.scaledLa(m: Int): Bitmap { val k = m.toFloat() / maxOf(width, height); return if (k >= 1) this else Bitmap.createScaledBitmap(this, (width * k).toInt().coerceAtLeast(1), (height * k).toInt().coerceAtLeast(1), true) }
    /** ImageDecoder întoarce poza în poziția în care a fost făcută. */
    fun imagine(d: ByteArray): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(d))) { x, info, _ ->
        x.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = 3_000f / maxOf(info.size.width, info.size.height)
        if (k < 1) x.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
    }
    /** Paginile unui PDF, desenate pentru ecran. */
    suspend fun pagini(c: Context, d: ByteArray, latime: Int = 1_100): List<Bitmap> = withContext(Dispatchers.Default) { deseneaza(c, d, latime) }
    /** Se schimbă doar în teste, unde nu există desenatorul de PDF al telefonului. */
    internal var deseneaza: (Context, ByteArray, Int) -> List<Bitmap> = { c, d, latime -> cuPDF(c, d) { r -> (0 until minOf(r.pageCount, 6)).map { i -> r.openPage(i).use { p -> Bitmap.createBitmap(latime, (latime.toFloat() * p.height / p.width).toInt(), Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } } }
    fun <T> cuPDF(c: Context, d: ByteArray, f: (PdfRenderer) -> T): T {
        val t = File.createTempFile("citit", ".pdf", c.cacheDir)
        try { t.writeBytes(d); return ParcelFileDescriptor.open(t, ParcelFileDescriptor.MODE_READ_ONLY).use { p -> PdfRenderer(p).use(f) } } finally { t.delete() }
    }
}

/** Citește textul din document direct pe telefon. */
object CititorBon {
    /** [tva]: cât din total e TVA pus de furnizor, în moneda documentului. */
    class Citit(val bon: BonCitit, val tva: Bani?)
    suspend fun citeste(c: Context, d: ByteArray): Citit = bucati(c, d).let { l -> val b = BonCitit.dinFragmente(l); Citit(b, TvaFactura.dinFragmente(l, b.total)) }
    /** Se schimbă doar în teste, unde nu există cititorul de text al telefonului. */
    internal var bucati: suspend (Context, ByteArray) -> List<Fragment> = ::dinDocument
    private suspend fun dinDocument(c: Context, d: ByteArray): List<Fragment> = withContext(Dispatchers.Default) {
        val pagini = if (!d.estePDF) listOf(Atasament.imagine(d)) else Atasament.cuPDF(c, d) { r ->
            (0 until minOf(r.pageCount, 5)).map { i -> r.openPage(i).use { p ->
                val k = minOf(3f, 3_000f / maxOf(p.width, p.height))
                Bitmap.createBitmap((p.width * k).toInt(), (p.height * k).toInt(), Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) }
            } }
        }
        pagini.flatMapIndexed { i, b -> fragmente(b).map { it.copy(y = it.y + i) } }
    }
    private suspend fun fragmente(b: Bitmap): List<Fragment> = suspendCancellableCoroutine { k ->
        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        r.process(InputImage.fromBitmap(b, 0)).addOnSuccessListener { t ->
            k.resume(t.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { Fragment(l.text, it.left.toDouble() / b.width, it.exactCenterY().toDouble() / b.height, it.height().toDouble() / b.height) } })
        }.addOnFailureListener { k.resumeWithException(it) }.addOnCompleteListener { r.close() }
    }
}

/** Fișierele pe care utilizatorul le trimite, salvează sau printează. */
object Export {
    private fun fisier(c: Context, nume: String) = File(File(c.cacheDir, "exporturi").apply { mkdirs() }, nume)
    /** PDF-urile, exporturile și pozele făcute pe drum, inclusiv cele păstrate de scanerul Google. Se șterg la fiecare pornire și la ieșirea din cont. */
    fun curata(c: Context) { for (d in listOf("exporturi", "camera", "mlkit_docscan_ui_client")) File(c.cacheDir, d).deleteRecursively(); c.cacheDir.listFiles { f -> f.name.startsWith("citit") && f.extension == "pdf" }?.forEach { it.delete() } }
    fun csv(c: Context, e: Evidenta, an: Int, luna: Int) = fisier(c, "registru-%d-%02d.csv".format(an, luna)).apply { writeText("\uFEFF" + e.registru.csv(an, luna)) }
    fun copie(c: Context, e: Evidenta, azi: Zi) = fisier(c, "evidenta-${azi.iso}.json").apply { writeText(e.json()) }

    private fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, "${c.packageName}.fisiere", f)
    private fun tip(f: File) = when (f.extension) { "pdf" -> "application/pdf"; "csv" -> "text/csv"; "json" -> "application/json"; "xml" -> "application/xml"; "zip" -> "application/zip"; "ics" -> "text/calendar"; else -> "image/jpeg" }
    fun trimite(c: Context, f: File) {
        val i = Intent(Intent.ACTION_SEND).setType(tip(f)).putExtra(Intent.EXTRA_STREAM, uri(c, f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri(f.name, uri(c, f))
        c.startActivity(Intent.createChooser(i, f.name))
    }
    fun deschide(c: Context, f: File) = try {
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(c, f), tip(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) { trimite(c, f) }
    /** Termenele, ca fișier pentru orice calendar, cu amintire cu 7 zile și cu o zi înainte. */
    fun calendar(c: Context, l: List<Termen>, azi: Zi): File {
        fun x(z: Zi) = z.iso.replace("-", "")
        fun t(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;")
        fun alarma(cand: String, s: String) = listOf("BEGIN:VALARM", "ACTION:DISPLAY", "DESCRIPTION:${t(s)}", "TRIGGER:-$cand", "END:VALARM")
        return fisier(c, "termene-tincont.ics").apply { writeText((listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//TinCont//RO") + l.flatMap { y ->
            listOf("BEGIN:VEVENT", "UID:${y.cheie}@tincont", "DTSTAMP:${x(azi)}T000000Z", "DTSTART;VALUE=DATE:${x(y.data)}", "DTEND;VALUE=DATE:${x(y.data.plus(1))}", "SUMMARY:${t("ȚinCont: ${y.fel.titlu}")}", "DESCRIPTION:${t(y.fel.detaliu)}") + alarma("P6DT15H", y.fel.titlu) + alarma("PT15H", y.fel.titlu) + "END:VEVENT"
        } + "END:VCALENDAR").joinToString("\r\n") + "\r\n") }
    }
    /** Un text pe care omul și-l trimite lui însuși; aplicația de email îl găsește gata adresat. */
    fun trimiteText(c: Context, text: String, subiect: String? = null, email: String? = null) = c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).apply { if (subiect != null) putExtra(Intent.EXTRA_SUBJECT, subiect); if (email != null) putExtra(Intent.EXTRA_EMAIL, arrayOf(email)) }, null))
    private val BROWSERE = listOf("com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "com.microsoft.emmx", "com.brave.browser")
    /** Pagina se deschide peste aplicație, în browserul ales de om. Dacă nu a ales unul, telefonul nu mai întreabă cu care. */
    fun pagina(c: Context, adresa: String) = try { CustomTabsIntent.Builder().setShowTitle(true).build().apply { CustomTabsClient.getPackageName(c, BROWSERE)?.let { intent.setPackage(it) } }.launchUrl(c, Uri.parse(adresa)) } catch (_: ActivityNotFoundException) { throw EroareCuMesaj("Telefonul nu are un browser.") }

    // Documentele care se semnează și se păstrează, în format A4
    fun inventar(c: Context, e: Evidenta, an: Int): File = scrie(c, "inventar-$an") { p ->
        val zi = "31.12.$an"
        p.titlu("Decizie de inventariere", e.antet)
        p.text("Data: $zi")
        p.text("Subsemnatul/Subsemnata, titular al ${e.nume}, decid inventarierea elementelor de natura activelor și datoriilor activității la data de $zi, potrivit OMFP nr. 170/2015 și OMFP nr. 2.861/2009.")
        p.text("Inventarierea se face de către titular, prin numărare și prin verificarea extrasului de cont și a facturilor.")
        p.semnatura()
        p.titlu("Proces-verbal privind rezultatele inventarierii", e.antet)
        p.text("Inventarierea dispusă prin decizia din $zi a fost făcută de titular la data de $zi.")
        p.text("Elementele constatate sunt cele din Registrul-inventar alăturat. Plusuri, minusuri sau bunuri depreciate: ______________________________")
        p.semnatura()
        p.paginaNoua()
        p.titlu("Registrul-inventar", "${e.antet}, la data de $zi. Cod 14-1-2/b")
        p.randuri("Denumirea elementelor inventariate", "Valoarea de inventar (lei)", e.randuriInventar(an))
        p.semnatura()
    }
    /** Registrul-jurnal de încasări și plăți (cod 14-1-1/b), pe o lună. */
    fun registru(c: Context, e: Evidenta, an: Int, luna: Int): File = scrie(c, "registru-%d-%02d".format(an, luna), 842, 595) { p ->
        val t = e.registru.totaluri(an, luna)
        p.titlu("Registrul-jurnal de încasări și plăți", "${e.antet}, ${Zi.luni[luna - 1]} $an. Cod 14-1-1/b")
        p.tabel(listOf("Nr. crt.", "Data", "Document", "Explicații", "Încasări numerar", "Încasări bancă", "Plăți numerar", "Plăți bancă"), listOf(40, 68, 120, 0, 74, 74, 74, 74), e.registru.cronologic(an, luna).mapIndexed { n, o ->
            val s = MutableList(4) { "" }
            s[(if (o.fel.esteIncasare) 0 else 2) + (if (o.mod == Mod.numerar) 0 else 1)] = o.suma.text
            (listOf("${n + 1}", o.data.iso, o.document, o.explicatie) + s) to false
        } + (listOf("", "", "", "Total", t.incasari.numerar.text, t.incasari.banca.text, t.plati.numerar.text, t.plati.banca.text) to true), 4)
        p.semnatura()
    }
    fun evidentaFiscala(c: Context, e: Evidenta, an: Int, azi: Zi): File = scrie(c, "evidenta-fiscala-$an") { p ->
        p.titlu("Registrul de evidență fiscală", "${e.antet}, anul $an")
        p.text("Venituri din activități independente, ${if (e.profil.regim == Regim.real) "sistem real" else "normă de venit"}. Sursa: ${e.nume}.")
        p.randuri("Elemente de calcul pentru stabilirea venitului net anual/pierderii nete anuale", "Valoare (lei)", e.randuriEvidentaFiscala(an))
        p.text("Întocmit la ${azi.text}.")
        p.semnatura()
    }

    private fun scrie(c: Context, nume: String, latime: Int = 595, inaltime: Int = 842, f: (Pagina) -> Unit): File {
        val d = PdfDocument()
        try { Pagina(d, latime, inaltime).also(f).gata(); return fisier(c, "$nume.pdf").apply { outputStream().use(d::writeTo) } } finally { d.close() }
    }

    private class Pagina(private val d: PdfDocument, private val w: Int, private val h: Int) {
        private var n = 0
        private var p = incepe()
        private var y = MARGINE
        private val latime get() = w - 2 * MARGINE
        private fun incepe() = d.startPage(PdfDocument.PageInfo.Builder(w, h, ++n).create())
        fun gata() = d.finishPage(p)
        fun paginaNoua() { gata(); p = incepe(); y = MARGINE }
        private fun loc(x: Float) { if (y + x > h - MARGINE) paginaNoua() }
        private fun asezat(s: String, marime: Float, gros: Boolean, lat: Float, dreapta: Boolean = false): StaticLayout {
            val v = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = marime; color = Color.BLACK; typeface = if (gros) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            return StaticLayout.Builder.obtain(s, 0, s.length, v, lat.toInt()).setAlignment(if (dreapta) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL).build()
        }
        private fun deseneaza(l: StaticLayout, x: Float, sus: Float) { p.canvas.save(); p.canvas.translate(x, sus); l.draw(p.canvas); p.canvas.restore() }
        private fun paragraf(s: String, marime: Float, gros: Boolean, dupa: Float) { val l = asezat(s, marime, gros, latime); loc(l.height.toFloat()); deseneaza(l, MARGINE, y); y += l.height + dupa }
        fun titlu(t: String, s: String) { loc(80f); paragraf(t, 18f, true, 4f); paragraf(s, 11f, false, 16f) }
        fun text(s: String) = paragraf(s, 11f, false, 10f)
        fun semnatura() { y += 14; loc(40f); text("Nume și semnătură titular: ______________________________"); y += 26 }
        fun randuri(denumire: String, valoare: String, r: List<RandDocument>) = tabel(listOf("Nr. crt.", denumire, valoare), listOf(45, 0, 120), r.mapIndexed { i, x -> listOf("${i + 1}", x.text, x.valoare.text) to x.total }, 2)
        /** O coloană cu lățimea 0 ia tot spațiul rămas. De la coloana `sume` încolo textul e aliniat la dreapta. */
        fun tabel(cap: List<String>, latimi: List<Int>, randuri: List<Pair<List<String>, Boolean>>, sume: Int) {
            val lat = latimi.map { if (it == 0) latime - latimi.sum() else it.toFloat() }
            val linie = Paint().apply { style = Paint.Style.STROKE; strokeWidth = .6f; color = Color.GRAY }
            for ((v, gros) in listOf(cap to true) + randuri) {
                val l = v.mapIndexed { i, s -> asezat(s, 10.5f, gros, lat[i] - 12, i >= sume) }
                val sus = l.maxOf { it.height } + 12f
                loc(sus)
                var x = MARGINE
                l.forEachIndexed { i, s -> p.canvas.drawRect(x, y, x + lat[i], y + sus, linie); deseneaza(s, x + 6, y + 6); x += lat[i] }
                y += sus
            }
            y += 18
        }
        private companion object { const val MARGINE = 50f }
    }
}
