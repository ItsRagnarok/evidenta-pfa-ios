package ro.evidentapfa.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.AtomicFile
import androidx.core.util.writeBytes
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import ro.evidentapfa.core.*
import java.io.File

/** Ține evidența în memorie și o scrie pe telefon la fiecare modificare. dosar = null: doar în memorie, pentru teste. */
class Depozit(evidenta: Evidenta?, azi: Zi, private val dosar: File?, private val seif: Seif?, val cont: Cont = Cont(null, ""), val oblio: ClientOblio = ClientOblio(), seifCitiri: Seif? = null) {
    var evidenta by mutableStateOf(evidenta); private set
    var eroareCitire by mutableStateOf<String?>(null); private set
    var azi by mutableStateOf(azi); private set
    var an by mutableIntStateOf(azi.an)
    /** Document trimis din altă aplicație, care așteaptă să fie adăugat ca plată. */
    var primit by mutableStateOf<ByteArray?>(null)
    /** Factura primită pe care omul o trece la cheltuieli, cu PDF-ul ei. O ia ecranul de adăugare, o singură dată. */
    var dinPrimita: Triple<FacturaPrimita, ByteArray, Int>? = null
    /** Categoria și procentul alese pe factura primită. */ var categoriePrimita: Pair<Categorie, Int>? = null
    /** Ce nu a mers după emiterea unei facturi. Se spune pe ecranul ei, ca omul să știe că factura există. */ var dupaEmitere by mutableStateOf<String?>(null)
    /** Încasarea din bancă pentru care se face factura și clientul ales dinainte. Le ia ecranul facturii noi, o singură dată. */
    var pentruIncasare: Operatiune? = null; var pentruClient: ParteFactura? = null
    /** Fila deschisă în Facturi: emise, primite sau plati. */
    var filaFacturi by mutableStateOf("emise")
    /** Filtrul facturilor emise. Îl alege și rândul „Trimite în SPV” de pe Acasă. */ var filtruFacturi by mutableStateOf("")
    /** Luna din Registru, ca an * 12 + luna - 1, și operațiunea ale cărei detalii se arată. */
    var lunaRegistru by mutableIntStateOf(azi.an * 12 + azi.luna - 1); var deAratat by mutableStateOf<Int?>(null)
    /** Operațiunea la care se derulează registrul și care se luminează o clipă. */
    var deEvidentiat by mutableStateOf<Int?>(null)
    /** „Registru” apăsat când ești deja acolo: înapoi la luna de acum. */
    fun lunaDeAcum() { lunaRegistru = azi.an * 12 + azi.luna - 1 }
    /** Duce registrul la operațiune, fără să-i deschidă fișa. */
    fun evidentiaza(id: Int) { val o = evidenta?.registru?.cu(id) ?: return; lunaRegistru = o.data.an * 12 + o.data.luna - 1; deEvidentiat = id }
    /** Face un import și duce registrul la cea mai nouă operațiune adusă, oricare ar fi luna de azi. Întoarce ce s-a adus, de spus omului; null dacă erau toate deja acolo. */
    fun adu(una: String, multe: String, f: (Evidenta) -> Evidenta): String? { val inainte = evidenta?.registru?.operatiuni.orEmpty().map { it.id }.toSet(); modifica(f)
        val noi = evidenta?.registru?.operatiuni.orEmpty().filter { it.id !in inainte }; val ultima = noi.maxWithOrNull(compareBy({ it.data }, { it.id })) ?: return null
        evidentiaza(ultima.id); return "Am adăugat ${if (noi.size == 1) una else cate(noi.size, multe)}, ${interval(noi.minOf { it.data }, ultima.data)}" }
    fun arata(o: Operatiune) { evidentiaza(o.id); deAratat = o.id }
    /** Ecranul cerut de butonul dintr-un email. */
    var ecranCerut by mutableStateOf<String?>(null)

    private val fisier = dosar?.let { AtomicFile(File(it, "evidenta.json")) }

    private fun cereAcces() {
        check(eroareCitire == null) { "Fișierul vechi nu poate fi citit." }
        if (!cont.acces) throw EroareCuMesaj("Contul este închis până la plată. Datele tale rămân în cont.")
    }
    /** Salvează întâi pe disc; dacă scrierea eșuează, evidența din memorie rămâne cea veche. */
    fun inlocuieste(noua: Evidenta) {
        cereAcces()
        fisier?.writeBytes(noua.json().encodeToByteArray())
        evidenta = noua
        cont.schimbat()
    }
    /** Evidența venită din cont: se scrie pe telefon, dar nu pleacă înapoi. */
    fun dinCont(noua: Evidenta) { fisier?.writeBytes(noua.json().encodeToByteArray()); eroareCitire = null; evidenta = noua }
    fun modifica(f: (Evidenta) -> Evidenta) = inlocuieste(f(checkNotNull(evidenta).dupaDocumente(documentePeTelefon + cont.documenteleDinCont)))
    /** O copie pusă în locul evidenței. Documentele nu sunt în ea: rămân la operațiunile care sunt aceleași. Un număr care e acum al altei operațiuni pierde documentul celei vechi, și aici, și în cont. */
    fun restaureaza(copie: Evidenta) { val veche = evidenta; inlocuieste((veche?.let(copie::inLocul) ?: copie).dupaDocumente(documentePeTelefon))
        for (o in veche?.registru?.operatiuni.orEmpty()) { val x = copie.registru.cu(o.id); if (x == null) { if (areDocument(o.id)) cont.documentSchimbat(o.id) } else if (!x.eAceeasiCu(o)) { stergeDocumentul(o.id); cont.documentSchimbat(o.id) } } }
    /** Registrul a venit din cont, de pe alt dispozitiv. Un număr care e acum al altei operațiuni, de exemplu după o copie restaurată acolo, nu păstrează documentul celei vechi, altfel ar pleca înapoi în cont. O operațiune corectată păstrează cel puțin două din zi, număr, nume și sumă. Întoarce numerele lor. */
    fun desparteDocumentele(veche: Evidenta): List<Int> = veche.registru.operatiuni.filter { o -> evidenta?.registru?.cu(o.id)?.let { x -> x.fel.esteIncasare != o.fel.esteIncasare || listOf(x.data == o.data, x.document == o.document, x.explicatie == o.explicatie, x.suma == o.suma).count { it } < 2 } == true }.map { it.id }.onEach(::stergeDocumentul)
    /** Operațiunile cu document care nu mai sunt în copie: documentele lor nu se mai văd după restaurare. */
    fun documenteFaraLoc(copie: Evidenta) = evidenta?.registru?.operatiuni.orEmpty().count { o -> areDocument(o.id) && copie.registru.cu(o.id)?.eAceeasiCu(o) != true }
    private fun Operatiune.eAceeasiCu(o: Operatiune) = fel.esteIncasare == o.fel.esteIncasare && (document == o.document && (suma == o.suma || explicatie == o.explicatie) || suma == o.suma && data == o.data && explicatie == o.explicatie)

    // Documente atașate
    /** Un document rămas fără operațiune își ține și el numărul, ca să nu ajungă la una nouă. */
    private val documentePeTelefon get() = bonuri?.list().orEmpty().mapNotNull { it.substringBefore('.').toIntOrNull() }.toSet()
    private val bonuri get() = dosar?.let { File(it, "bonuri") }
    /** Crește la fiecare document adăugat sau șters, ca listele să se redeseneze. */
    var versiuneDocumente by mutableIntStateOf(0); private set
    fun document(id: Int): File? { versiuneDocumente; return bonuri?.let { d -> listOf("jpg", "pdf").map { File(d, "$id.$it") }.firstOrNull { it.exists() } } }
    fun areDocument(id: Int) = document(id) != null || cont.documentInCont(id)
    fun salveazaDocument(d: ByteArray, id: Int) { documentDinCont(d, id); cont.documentSchimbat(id) }
    fun documentDinCont(d: ByteArray, id: Int) {
        val dir = bonuri ?: return
        dir.mkdirs()
        val (tip, altul) = if (d.estePDF) "pdf" to "jpg" else "jpg" to "pdf"
        AtomicFile(File(dir, "$id.$tip")).writeBytes(d)
        File(dir, "$id.$altul").delete()
        citiri.uita(id); versiuneDocumente++
    }
    /** Șterge operațiunea și documentul ei, în ordinea asta: dacă salvarea eșuează, nu se pierde nimic. */
    fun sterge(id: Int, cum: (Evidenta) -> Evidenta = { it.sterge(id) }) {
        modifica(cum)
        if (document(id) != null) cont.documentSchimbat(id)
        stergeDocumentul(id)
    }
    private fun stergeDocumentul(id: Int) { bonuri?.let { d -> listOf("jpg", "pdf").forEach { File(d, "$id.$it").delete() } }; citiri.uita(id); versiuneDocumente++ }

    // Verificarea registrului
    val citiri = Citiri(seifCitiri)
    /** Plățile ale căror documente se citesc: fără stornări și fără cele stornate. */
    private val platiDeVerificat get() = evidenta?.registru?.operatiuni.orEmpty().let { l -> val s = l.mapNotNull { it.storneaza }.toSet(); l.filter { !it.fel.esteIncasare && it.storneaza == null && it.id !in s }.map { it.id } }
    val platiCuDocument get() = platiDeVerificat.filter { document(it) != null }
    /** Documentul lor e în cont, dar nu a coborât încă pe telefon. */
    val platiDoarInCont get() = platiDeVerificat.filter { document(it) == null && cont.documentInCont(it) }
    /** Ce e de văzut în registru, din toți anii. Se reface singur când se schimbă registrul, un document sau ce s-a citit din el. */
    // „this”: fără el s-ar citi parametrii cu care a pornit clasa, nu starea de acum.
    val probleme: List<Problema> by derivedStateOf { this.evidenta?.verifica(this.azi, citiri.bune, ::areDocument).orEmpty() }
    /** Aceeași operațiune, rămasă în registru fără document, dacă cea ștearsă are unul pe telefon. */
    fun primesteDocumentul(sters: Int): Int? { val r = evidenta?.registru ?: return null; val o = r.cu(sters) ?: return null; if (document(sters) == null) return null
        return r.dublura(!o.fel.esteIncasare, o.document, o.explicatie, o.suma, o.data, sters, o.valuta?.takeIf { it.eBuna }?.let { it.suma to it.moneda })?.takeIf { it.fel != Dublura.Fel.altaSuma }?.operatiune?.id?.takeIf { !areDocument(it) } }
    /** Face ce a ales omul. La ștergere, luna închisă se deschide și documentul pleacă odată cu operațiunea, dacă cea rămasă îl are pe al ei. */
    fun repara(r: Reparatie) {
        cereAcces(); if (r !is Reparatie.Sterge) return modifica { it.repara(r) }
        val la = primesteDocumentul(r.id); val b = la?.let { document(r.id)?.readBytes() }
        sterge(r.id) { it.repara(r) }
        if (la != null && b != null) salveazaDocument(b, la)
    }
    /** Ce a șters singură din copii; se spune omului o dată. */
    var copiiSterse by mutableStateOf<String?>(null)
    /** Aceeași operațiune pusă de mai multe ori se socotește de mai multe ori, deci rămâne una singură. Se face doar cu registrul la zi din cont. */
    fun curataCopiile() { if (!cont.acces || cont.previzualizare || cont.conflict != null) return
        val sterse = mutableListOf<Operatiune>(); for (o in evidenta?.copiiDeSters(::areDocument).orEmpty()) { try { sterge(o.id) } catch (_: Exception) { break }; sterse += o }
        if (sterse.isNotEmpty()) copiiSterse = textCopii(sterse) }
    /** Șterge documentele de pe telefon, fără cele ale operațiunilor [raman]. */
    fun stergeDocumentele(raman: Set<Int> = emptySet()) { if (raman.isEmpty()) { bonuri?.deleteRecursively(); citiri.sterge() } else bonuri?.listFiles().orEmpty().forEach { f -> val id = f.name.substringBefore('.').toIntOrNull(); if (id !in raman) { f.delete(); id?.let(citiri::uita) } }; versiuneDocumente++ }

    /** Aplicația poate rămâne deschisă în fundal zile la rând. */
    fun actualizeazaZiua() {
        val z = Zi.azi()
        if (dosar == null || azi == z) return
        if (an == azi.an) an = z.an
        if (lunaRegistru == azi.an * 12 + azi.luna - 1) lunaRegistru = z.an * 12 + z.luna - 1
        azi = z
    }

    // Oblio, verificat singur la deschidere
    private var contInMemorie: ContOblio? = null   // doar în teste, unde nu există seif
    fun contOblio(): ContOblio? = if (seif == null) contInMemorie else seif.citeste()?.let(ContOblio::dinJson)
    fun puneContOblio(c: ContOblio?) { if (c == null) { seif?.sterge(); uitaOblio() } else seif?.salveaza(c.json()); contInMemorie = c }
    /** Facturile din Oblio, așa cum au venit ultima oară; null până la prima citire. */
    var facturi by mutableStateOf<List<FacturaOblio>?>(null); private set
    /** Facturile făcute în ȚinCont, în aceeași formă ca cele din Oblio; null până la prima citire. */
    var proprii by mutableStateOf<List<FacturaOblio>?>(null); private set
    var facturare by mutableStateOf<Facturare?>(null)
    /** Listele din Facturi, ca să nu clipească la fiecare intrare: documentele emise, pe tip, cu locul de unde continuă, și facturile primite. */
    val emise = androidx.compose.runtime.mutableStateMapOf<String, Pair<List<DocumentFactura>, String?>>(); var primite by mutableStateOf<List<FacturaPrimita>?>(null)
    suspend fun iaEmise(tip: String, maiMult: Boolean = false) { val v = emise[tip].takeIf { maiMult }; val (l, dupa) = DocumentFactura.lista(cont.api("GET", "/facturi?tip=$tip" + (v?.second?.let { "&dupa=${java.net.URLEncoder.encode(it, "UTF-8")}" } ?: ""))); emise[tip] = v?.first.orEmpty() + l to dupa }
    /** Toate facturile emise, cel mult ultima mie: din ele se adună cât i s-a facturat fiecărui client, iar fără [tip], și proformele, și chitanțele, se caută. [vine] primește ce s-a strâns după fiecare pagină și dacă sunt toate. */
    suspend fun toateEmise(tip: String? = "factura", vine: (List<DocumentFactura>, Boolean) -> Unit = { _, _ -> }): List<DocumentFactura> { val l = mutableListOf<DocumentFactura>(); var dupa: String? = null
        if (facturare?.gata == true) do { val q = listOfNotNull(tip?.let { "tip=$it" }, dupa?.let { "dupa=${java.net.URLEncoder.encode(it, "UTF-8")}" }); val (x, y) = DocumentFactura.lista(cont.api("GET", "/facturi" + if (q.isEmpty()) "" else "?" + q.joinToString("&"))); l += x; dupa = y.takeIf { x.isNotEmpty() }; vine(l.toList(), dupa == null) } while (dupa != null && l.size < 1_000)
        return l }
    suspend fun iaPrimite() { val l = mutableListOf<FacturaPrimita>(); var dupa: String? = null
        if (facturare?.gata == true && facturare?.anaf?.disponibil == true) do { val x = FacturaPrimita.lista(cont.api("GET", "/primite" + (dupa?.let { "?dupa=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""))); l += x.facturi; dupa = x.dupa } while (dupa != null && x.facturi.isNotEmpty() && l.size < 1_000)
        primite = l }
    suspend fun clientii() = kotlinx.serialization.json.Json.parseToJsonElement(cont.api("GET", "/facturare/clienti")).jsonObject.getValue("clienti").jsonArray.map { ParteFactura.dinJson(it.toString()) }
    val deIncasat get() = (facturi.orEmpty() + proprii.orEmpty()).let { f -> evidenta?.let { FacturaDeIncasat.gaseste(f, it.registru) } }.orEmpty()
    suspend fun iaFacturare() { facturare = if (cont.areFacturare && !cont.previzualizare) Facturare.dinJson(cont.api("GET", "/facturare")) else Facturare() }
    suspend fun reiaProprii() { if (facturare?.gata != true) { proprii = emptyList(); netrimiseAici = emptyList(); return }; val t = cont.api("GET", "/facturi/lista"); proprii = FacturaOblio.lista(t); netrimiseAici = FacturaNetrimisa.gaseste(FacturaOblio.netrimise(t), azi) }
    private fun uitaOblio() { noiOblio = null; facturi = null; netrimiseOblio = emptyList(); ultimaVerificare = 0 }
    /** Facturile, dacă nu au venit încă. Fără internet rămâne cum era. */
    suspend fun aduFacturile() {
        if (proprii == null) try { iaFacturare(); reiaProprii() } catch (_: java.io.IOException) { }
        if (facturi == null) try { reiaFacturi() } catch (_: java.io.IOException) { }
    }
    /** Omul are facturi aici sau în Oblio, dar lista lor nu a venit: nu știm dacă vreuna e netrimisă. */
    val facturiNestiute get() = cont.areFacturare && !cont.previzualizare && proprii == null || facturi == null && runCatching { contOblio() }.getOrNull() != null
    suspend fun reiaFacturi() {
        val c = contOblio() ?: return
        primeste(facturiOblio(c, azi.an))
    }
    /** Crește când se golește telefonul: ce a cerut înainte de la Oblio nu mai are voie să apară. */
    private var golit = 0
    private fun primeste(f: List<FacturaOblio>) {
        facturi = f; ultimaVerificare = System.currentTimeMillis()
        netrimiseOblio = FacturaNetrimisa.gaseste(f, azi)
        noiOblio = ImportOblio.din(f, (evidenta ?: return).registru, ImportOblio.aniDeAnuntat(azi), azi).takeIf { it.noi.isNotEmpty() }
    }
    /** Clienții și produsele din Oblio, puse în lista de facturare. Ce există deja nu se rescrie. Întoarce câți clienți și câte produse au intrat. */
    suspend fun aduDinOblio(odata: Boolean = false): Pair<Int, Int> {
        val c = contOblio() ?: return 0 to 0; val g = golit; val t = oblio.autentifica(c.email, c.cheie); val l = oblio.clienti(t, c.firma.cif); val p = oblio.produse(t, c.firma.cif)
        if (g != golit) throw Cont.RaspunsTarziu()
        var n = 0 to 0; for (b in MutareOblio.bucati(l, p, odata)) { val (x, y) = MutareOblio.aduse(cont.api("POST", "/facturare/import", b)); n = n.first + x to n.second + y }
        facturare = facturare?.copy(oblioAdus = true); return n
    }
    private var aduceDinOblio = false
    /** Prima oară vin singure, fără să deranjeze dacă nu merge; rămâne butonul din Setările facturilor. */
    suspend fun aduOdataDinOblio() {
        if (aduceDinOblio || !cont.areFacturare || !cont.acces || cont.previzualizare || runCatching { contOblio() }.getOrNull() == null) return
        aduceDinOblio = true
        try { if (facturare == null) iaFacturare(); facturare?.let { if (it.gata && !it.oblioAdus) aduDinOblio(true) } } catch (_: java.io.IOException) { } finally { aduceDinOblio = false }
    }
    /** Câte încasări la fel, din aceeași zi, are deja factura: a doua rată egală nu e o repetare. */
    fun laFel(id: String, z: Zi, suma: Bani) = (facturi.orEmpty() + proprii.orEmpty()).firstOrNull { it.id == id }?.laFel(z, suma) ?: 0
    /** Câte la fel are registrul; cea de acum e printre ele. */
    private fun laFel(i: IncasareOblio) = evidenta?.registru?.incasariLaFel(listOf(i.serie, i.numar).filter { it.isNotEmpty() }.joinToString(" "), i.data, i.suma) ?: 0
    /** Încasarea e deja în registru; aici ajunge și pe factură, dacă ea nu le are deja pe toate cele la fel din registru. */
    private suspend fun treceAici(i: IncasareOblio) { val f = proprii.orEmpty().first { it.serie == i.serie && it.numar == i.numar }; val j = cont.api("GET", "/facturi/${f.id.removePrefix("tc-")}"); val x = try { DetaliiFactura.dinJson(j).second } catch (_: Exception) { throw EroareCuMesaj("Serverul a trimis un răspuns neașteptat. Încearcă mai târziu.") }
        if (x.laFel(i.data, i.suma) >= maxOf(1, laFel(i))) return
        // Serverul primește 30 de caractere, deci un număr lung se scurtează ca să încapă și „plata 2”.
        val nr = i.document.trim().ifEmpty { "Banca" }.take(30); fun liber(n: String) = x.documentLiber(n, i.data, i.suma)
        cont.api("POST", "/facturi/incasare", i.copy(document = liber(nr).takeIf { it.length <= 30 } ?: liber(nr.take(20))).json()) }
    /** Încasările sunt deja în registru; aici se marchează și în Oblio. Întoarce ce nu a mers, ca omul să știe. [stiute]: câte la fel avea factura când omul a cerut-o. */
    suspend fun marcheaza(toate: List<IncasareOblio>, stiute: Int = 0): String? {
        if (toate.isEmpty()) return null
        val picate = mutableListOf<Pair<IncasareOblio, String>>()
        val (aici, l) = toate.partition { i -> proprii.orEmpty().any { it.serie == i.serie && it.numar == i.numar } }
        for (i in aici) try { treceAici(i) } catch (e: java.io.IOException) { picate += i to e.mesaj }
        if (aici.isNotEmpty()) try { reiaProprii() } catch (_: java.io.IOException) { }
        if (l.isNotEmpty()) try {
            val c = contOblio() ?: throw EroareCuMesaj("Contul Oblio nu mai e legat.")
            val t = oblio.autentifica(c.email, c.cheie)
            for (i in l) try { oblio.incaseaza(t, c.firma.cif, i, maxOf(stiute, laFel(i) - 1)) } catch (e: java.io.IOException) { picate += i to e.mesaj }
        } catch (e: java.io.IOException) { picate.removeAll { it.first in l }; picate += l.map { it to e.mesaj } }
        if (l.isNotEmpty()) try { reiaFacturi() } catch (_: java.io.IOException) { }
        return if (picate.isEmpty()) null else "Încasarea e în registru, dar pe factură nu s-a marcat: ${picate.joinToString { "${it.first.serie} ${it.first.numar}" }}. ${picate[0].second} Încearcă din nou din Facturi."
    }
    /** Încasări noi găsite în Oblio, de confirmat. Nimic nu intră în registru de aici. */
    var noiOblio by mutableStateOf<ImportOblio?>(null)
    /** Facturi emise în Oblio care nu au ajuns în e-Factura. */
    private var netrimiseOblio by mutableStateOf<List<FacturaNetrimisa>>(emptyList())
    private var netrimiseAici by mutableStateOf<List<FacturaNetrimisa>>(emptyList())
    val netrimise get() = (netrimiseOblio + netrimiseAici).sortedBy { it.termen }
    private var ultimaVerificare = 0L

    suspend fun verificaOblio() {
        if (evidenta == null || System.currentTimeMillis() - ultimaVerificare < 3_600_000) return
        if (cont.areFacturare && proprii == null) try { iaFacturare(); reiaProprii() } catch (_: java.io.IOException) { }
        // Fără cont conectat sau fără internet nu deranjăm: importul manual arată eroarea.
        val c = runCatching { contOblio() }.getOrNull() ?: return
        ultimaVerificare = System.currentTimeMillis()
        try {
            primeste(facturiOblio(c, azi.an))
        } catch (e: Exception) {
            ultimaVerificare = 0
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        aduOdataDinOblio()
    }
    suspend fun facturiOblio(c: ContOblio, an: Int): List<FacturaOblio> { val g = golit; return oblio.facturi(oblio.autentifica(c.email, c.cheie), c.firma.cif, Zi(an - 2, 1, 1), azi).also { if (g != golit) throw Cont.RaspunsTarziu() } }

    /** Scoate telefonul din cont, după ce tot ce e nou a ajuns acolo. */
    class Nesalvate(m: String) : EroareCuMesaj(m)
    /** Ce e doar pe telefon și s-ar pierde la ieșire, spus pe înțelesul omului; null dacă totul e în cont. */
    private val ceSePierde: String? get() { if (!cont.nesalvat) return null; val mari = cont.documenteRefuzate.keys.mapNotNull { evidenta?.registru?.cu(it)?.let { o -> "${o.document} (${o.explicatie})" } }
        return "Pe telefon ai schimbări care nu au ajuns în cont. " + (if (mari.isNotEmpty()) "Contul nu a primit documentele de la: ${mari.joinToString()}. " else if (!cont.acces) "Contul nu e activ, deci nu se pot salva acolo. " else "Verifică internetul și încearcă din nou. ") + "Dacă ieși acum, se șterg de pe telefon și nu se mai pot recupera." }
    /** [pierde]: omul a văzut ce nu e în cont și a ales să iasă oricum. */
    suspend fun iesiDinCont(c: Context, pierde: Boolean = false) {
        if (cont.previzualizare) throw EroareCuMesaj("Asta e doar o previzualizare. Apasă Ieși, sus.")
        cont.sincronizeaza(this)
        // Se verifică după sincronizare. Dacă sesiunea tocmai a expirat, registrul rămâne pe telefon până la următoarea intrare.
        if (cont.nesalvat && !cont.conectat) throw EroareCuMesaj("Sesiunea a expirat, iar pe telefon ai schimbări care nu au ajuns în cont. Intră din nou ca să se salveze.")
        if (cont.documenteOprite && evidenta?.registru?.operatiuni.orEmpty().any { document(it.id) != null }) throw EroareCuMesaj("Documentele atașate sunt doar pe acest telefon, deci nu te scot din cont ca să nu le pierzi.")
        if (!pierde) ceSePierde?.let { throw Nesalvate(it) }
        cont.iesi { golesteTelefonul(c) }; IntrareGoogle.uita(c)
    }
    suspend fun stergeTot(c: Context?) = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { cont.stergeCont { golesteTelefonul(c) }; c?.let { IntrareGoogle.uita(it) }; Unit }

    /** Golește telefonul. Dacă ceva nu se poate șterge, se oprește și registrul rămâne. */
    fun golesteTelefonul(context: Context?) {
        bonuri?.let { check(!it.exists() || it.deleteRecursively()) { "Documentele nu au putut fi șterse." } }
        seif?.sterge(); citiri.sterge()
        fisier?.let { it.delete(); check(!it.baseFile.exists()) { "Registrul nu a putut fi șters." } }
        context?.takeIf { !cont.previzualizare }?.let { Export.curata(it); Amintiri.anuleaza(it) }
        golit++; primit = null; dinPrimita = null; categoriePrimita = null; dupaEmitere = null; pentruIncasare = null; pentruClient = null; ecranCerut = null; deAratat = null; deEvidentiat = null; filaFacturi = "emise"; filtruFacturi = ""; lunaRegistru = azi.an * 12 + azi.luna - 1; uitaOblio(); proprii = null; netrimiseAici = emptyList(); facturare = null; emise.clear(); primite = null; an = azi.an; versiuneDocumente++; evidenta = null
    }

    companion object {
        /** Aplicația unui client, cu date inventate, doar în memorie. Nu atinge nimic din ce e pe telefon. */
        fun caClientul(j: org.json.JSONObject): Depozit { val azi = Zi.azi().let { if (it.zi < 12) it.plus(-it.zi) else it }   /* la început de lună exemplul ar fi gol */; return Depozit(Exemplu.evidenta(azi), azi, null, null, Cont.caClientul(j)) }
        fun dePeTelefon(c: Context): Depozit {
            val d = Depozit(null, Zi.azi(), c.filesDir, Seif(c, "oblio"), Cont(c), seifCitiri = Seif(c, "citiri"))
            val f = AtomicFile(File(c.filesDir, "evidenta.json"))
            if (f.baseFile.exists() || File(c.filesDir, "evidenta.json.bak").exists())
                try { d.evidenta = Evidenta.dinJson(f.readFully().decodeToString()) } catch (e: Exception) { d.eroareCitire = e.message ?: e.javaClass.simpleName }
            return d
        }
    }
}

/** „1–31 decembrie 2026”, „3 noiembrie – 22 decembrie 2026”. */
internal fun interval(a: Zi, b: Zi) = if (a == b) a.text else if (a.an == b.an && a.luna == b.luna) "${a.zi}–${b.text}" else (if (a.an == b.an) "${a.zi} ${a.numeLuna}" else a.text) + " – " + b.text
/** Câte încasări egale are factura în ziua dată. */
internal fun FacturaOblio.laFel(z: Zi, suma: Bani) = incasari.orEmpty().count { it.data == z && it.valoare == suma }
internal fun DetaliiFactura.laFel(z: Zi, suma: Bani) = incasari.count { it.data == z.iso && it.suma == suma.valoare }
/** Serverul ia aceeași zi, sumă și document drept aceeași plată trimisă din nou. A doua rată egală are deci alt document. */
internal fun DetaliiFactura.documentLiber(document: String, z: Zi, suma: Bani): String { val puse = incasari.filter { it.data == z.iso && it.suma == suma.valoare }.map { it.document }; return generateSequence(1) { it + 1 }.map { if (it == 1) document else "$document, plata $it" }.first { it !in puse } }
/** Trecută dintr-o factură, deci omul știe că e o plată a ei: două rate egale nu sunt copii și nu se mai întreabă de ele. [alta]: încasarea din extras despre care a spus că e alta. */
internal fun Evidenta.incasareDinFactura(z: Zi, document: String, client: String, suma: Bani, mod: Mod, alta: Int?): Pair<Evidenta, Int> =
    incasare(z, document, client, suma, mod).let { (r, i) -> r.altaPlata(i).suntDoua(i).let { if (alta != null) it.altaDecatInExtras(alta, i) else it } to i }
/** Vreunul din anii de acum e la sistem real? Întrebările despre cheltuieli ajută doar atunci. */
internal fun Evidenta.areReal(azi: Zi) = (azi.an - 1..azi.an).any { regim(it) == Regim.real }

val ByteArray.estePDF get() = size > 4 && decodeToString(0, 4) == "%PDF"

/** Mesajul de arătat utilizatorului pentru orice eroare. */
val Throwable.mesaj: String get() = when (this) {
    is java.net.UnknownHostException -> "Nu ai internet sau serverul nu răspunde."
    is java.io.IOException -> message?.takeIf { this is EroareCuMesaj } ?: "Conexiunea sau fișierul nu a mers. Încearcă din nou."
    else -> message ?: "Ceva nu a mers. Încearcă din nou."
}
open class EroareCuMesaj(m: String) : java.io.IOException(m)

fun Context.citesteOcteti(u: Uri): ByteArray = contentResolver.openInputStream(u)?.use { f ->
    // Oprește citirea la 30 MB, oricât ar pretinde sursa că are.
    val b = java.io.ByteArrayOutputStream()
    val t = ByteArray(65_536)
    while (true) { val n = f.read(t); if (n < 0) break; b.write(t, 0, n); if (b.size() > 30_000_000) throw EroareCuMesaj("Fișierul e prea mare. Maximul este 30 MB.") }
    b.toByteArray()
} ?: throw EroareCuMesaj("Fișierul nu poate fi deschis.")
