package ro.evidentapfa.app

import ro.evidentapfa.core.*
import java.util.concurrent.CopyOnWriteArrayList

/** Un server mic, cu răspunsuri fictive alese de test. Ține minte ce a primit și poate pica la comandă. */
class ServerFals {
    class Cerere(val ruta: String, val query: String, val brut: ByteArray, val cont: String?, val cheie: String?) { val corp by lazy { brut.decodeToString() } }
    val cereri = CopyOnWriteArrayList<Cerere>()
    val raspunsuri = java.util.concurrent.ConcurrentHashMap<String, (Cerere) -> Pair<Int, Any>>()
    private val s = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply { executor = java.util.concurrent.Executors.newCachedThreadPool(); createContext("/") { x ->
        val c = Cerere("${x.requestMethod} ${x.requestURI.path}", x.requestURI.query.orEmpty(), x.requestBody.readBytes(), x.requestHeaders.getFirst("X-Cont"), x.requestHeaders.getFirst("Authorization")); cereri += c
        val (cod, b) = try { (raspunsuri["${c.ruta}?${c.query}"] ?: raspunsuri[c.ruta])?.invoke(c) ?: (404 to """{"eroare":"Nu există ${c.ruta}"}""") } catch (e: Exception) { 500 to """{"eroare":"${e.message}"}""" }
        if (cod == 0) { x.close(); return@createContext }   // răspunsul se pierde pe drum
        val o = b as? ByteArray ?: b.toString().encodeToByteArray(); x.sendResponseHeaders(cod, if (o.isEmpty()) -1 else o.size.toLong()); x.responseBody.use { if (o.isNotEmpty()) it.write(o) }
    }; start() }
    val adresa = "http://127.0.0.1:${s.address.port}"
    fun da(ruta: String, corp: Any) { raspunsuri[ruta] = { 200 to corp } }
    fun pica(ruta: String, cod: Int, mesaj: String) { raspunsuri[ruta] = { cod to """{"eroare":"$mesaj"}""" } }
    fun opreste() = s.stop(0)
}

/** Partea serverului care ține evidența și documentele unui cont, cu revizii, ca serverul adevărat. */
class ContFals(private val s: ServerFals, val id: String = "cont-a", var acces: Boolean = true) {
    @Volatile var revizie = 0; @Volatile var date: String? = null; val documente = java.util.concurrent.ConcurrentHashMap<Int, ByteArray>()
    /** Rulează după ce serverul a salvat, înainte să răspundă; întoarce codul răspunsului. */ @Volatile var dupaSalvare: () -> Int = { 200 }
    fun cont() = """{"id":"$id","email":"ana@exemplu.ro","accesPana":${if (acces) Macheta.acum + 9_999 else 1},"proba":false,"abonament":${acces},"seOpreste":false,"stare":"${if (acces) "activ" else "picata"}","revizie":$revizie}"""
    private fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    fun document(n: Int) { s.raspunsuri["PUT /documente/$n"] = { c -> documente[n] = c.brut; 200 to "{}" }; s.raspunsuri["GET /documente/$n"] = { documente[n]?.let { 200 to it } ?: (404 to "{}") }
        s.raspunsuri["DELETE /documente/$n"] = { c -> if (c.query == "baza=$revizie") { documente -= n; 200 to "{}" } else 409 to """{"eroare":"Evidența s-a schimbat între timp."}""" } }
    init {
        s.raspunsuri["POST /intra"] = { 200 to """{"token":"cheie","cont":${cont()}}""" }; s.raspunsuri["GET /cont"] = { 200 to cont() }; s.da("POST /iesire", "{}")
        s.raspunsuri["GET /evidenta"] = { 200 to org.json.JSONObject().put("revizie", revizie).put("date", date ?: org.json.JSONObject.NULL).toString() }
        s.raspunsuri["PUT /evidenta"] = { c -> val j = org.json.JSONObject(c.corp); if (j.getInt("baza") != revizie) 409 to """{"eroare":"Alt dispozitiv a salvat.","revizie":$revizie}""" else { date = j.getString("date"); val r = ++revizie; dupaSalvare() to """{"revizie":$r}""" } }
        s.raspunsuri["GET /documente"] = { 200 to """{"documente":[${documente.entries.joinToString(",") { (n, b) -> """{"id":$n,"amprenta":"${sha(b)}"}""" }}]}""" }
        for (n in 1..60) document(n)
    }
    val evidenta get() = date?.let(Evidenta::dinJson)
}

/** Datele din macheta aprobată: aceeași activitate fictivă, aceleași sume pe cât se poate. */
object Macheta {
    val azi = Zi(2026, 12, 31)
    val evidenta: Evidenta = run {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real), firma = Firma("12345674", "ANA MARIN PFA", "F2024000001057", "Str. Exemplu 1, Oradea", "6210"))
        fun i(l: Int, z: Int, d: String, x: String, b: Long, s: String? = null) { e = e.incasare(Zi(2026, l, z), d, x, Bani(b), Mod.banca, sursa = s).first }
        fun p(l: Int, z: Int, d: String, x: String, b: Long, c: Categorie, pr: Int = 100, o: Origine = Origine.romania, s: String? = null) { e = e.plata(Zi(2026, l, z), d, x, Bani(b), Mod.banca, c, pr, origine = o, sursa = s).first }
        val inc = listOf(9800, 11200, 12450, 10900, 13600, 14250, 9300, 8700, 15900, 17400, 18600); val ch = listOf(1950, 2100, 2380, 1870, 2640, 3120, 1760, 1540, 2980, 3450, 3290)
        for (l in 1..11) { i(l, 12, "AM ${"%04d".format(l + 10)}", "Studio Nord SRL", inc[l - 1] * 100L); p(l, 8, "CH-$l", "Chirie birou", ch[l - 1] * 100L, Categorie.chirie) }
        e = e.copy(registru = (1..10).fold(e.registru) { r, l -> r.inchideLuna(2026, l) })
        i(12, 1, "AM 0032", "Casa Lemn SRL", 469_950); p(12, 5, "CH-12", "Chirie birou", 233_000, Categorie.chirie); i(12, 9, "AM 0033", "Atelier Brad SRL", 640_000); i(12, 12, "AM 0034", "Ion Pop", 70_150); p(12, 12, "Extras 12.12", "Hârtie Exact SRL", 121_000, Categorie.materiale, s = "banca:1")
        p(12, 15, "IE 77120", "Adobe Systems", 38_000, Categorie.software, o = Origine.ue); i(12, 18, "AM 0036", "Studio Nord SRL", 400_000); i(12, 18, "Extras 18.12", "Client Nou SRL", 250_000, "banca:2"); p(12, 19, "BON-77", "Omv Petrom", 31_000, Categorie.auto); p(12, 31, "ORG 5521", "Orange România", 5_520, Categorie.telefon)
        e
    }
    /** Trei furnizori din străinătate în decembrie; unul din UE și unul din afara ei au pus TVA pe factură. */
    val cuStraini: Evidenta by lazy { fun Evidenta.p(z: Int, d: String, x: String, b: Long, o: Origine, v: Valuta?, tva: Long?) = plata(Zi(2026, 12, z), d, x, Bani(b), Mod.banca, Categorie.software, origine = o, valuta = v, tvaFactura = tva?.let(::Bani)).first
        evidenta.p(16, "INV-2026-000118", "Exemplu Ireland, Limited", 61_710, Origine.ue, Valuta(Bani(12_100), "EUR", 51_000), 10_710).p(20, "US-7731", "Nor Albastru Inc.", 9_000, Origine.afaraUE, Valuta(Bani(2_000), "USD", 45_012), 1_500) }
    val acum get() = System.currentTimeMillis() / 1000
    fun cont(s: ServerFals) = Cont(null, s.adresa).apply { stare = StareCont("ana@exemplu.ro", acum + 73 * 86_400, false, true, false, "activ", true, acum + 73 * 86_400, id = "cont-a") }
    private fun doc(id: Int, client: String, emisa: String, scad: String, total: Long, rest: Long, stare: String, anaf: String?, cui: String = "") = """{"id":"f$id","tip":"factura","serie":"AM","numar":"00$id","document":"AM 00$id","emisa":"$emisa","scadenta":"$scad","client":"$client","cui":"$cui","total":$total,"moneda":"RON","rest":$rest,"stare":"$stare","trimisa":${if (id == 38) """{"la":1798633200,"catre":"a@exemplu.ro"}""" else "null"},"spv":${anaf != null},"anaf":${anaf?.let { "\"$it\"" }}}"""
    private val documente = listOf(doc(38, "Atelier Brad SRL", "2026-12-30", "2027-01-15", 410_000, 410_000, "emisa", null, "10000016"), doc(37, "Studio Nord SRL", "2026-12-28", "2027-01-12", 500_050, 500_050, "neplatita", "ok", "10000008"), doc(36, "Studio Nord SRL", "2026-12-11", "2026-12-26", 400_000, 0, "platita", "ok", "10000008"), doc(35, "Casa Lemn SRL", "2026-12-08", "2026-12-18", 320_000, 320_000, "intarziata", "ok"), doc(34, "Ion Pop", "2026-12-07", "2026-12-20", 70_150, 0, "platita", "ok"), doc(33, "Atelier Brad SRL", "2026-12-02", "2026-12-17", 640_000, 0, "platita", "ok", "10000016"))
    private fun lista(l: List<Triple<Int, String, String>>) = l.joinToString(",") { (id, client, rest) -> val d = documente.first { "\"f$id\"" in it }; val v = { k: String -> Regex("\"$k\":\"([^\"]*)\"").find(d)!!.groupValues[1] }; """{"id":"tc-f$id","seriesName":"AM","number":"00$id","issueDate":"${v("emisa")}","dueDate":"${v("scadenta")}","total":"$rest","currency":"RON","canceled":"0","draft":"0","client":{"name":"$client"},"collects":[]}""" }
    val facturare = """{"gata":true,"emitent":{"denumire":"Ana Marin PFA","cui":"12345674","adresa":"Str. Exemplu 1","oras":"Oradea","judet":"BH","iban":"RO49 AAAA 1B31 0075 9384 0000","email":"ana@exemplu.ro"},"model":"modern","culoare":"#2337e0","mentiuni":"","scadentaZile":15,"stoc":true,"um":"buc","sigla":null,"trimite":true,"trimiteSPV":true,"azi":"2026-12-31","serii":[{"serie":"AM","tip":"factura","urmator":39,"cifre":4,"implicita":true,"text":"AM 0039"},{"serie":"PF","tip":"proforma","urmator":4,"cifre":4,"implicita":true,"text":"PF 0004"},{"serie":"CH","tip":"chitanta","urmator":12,"cifre":4,"implicita":true,"text":"CH 0012"}],"modele":[{"cheie":"clasic","nume":"Clasic"},{"cheie":"modern","nume":"Modern"},{"cheie":"lateral","nume":"Lateral"},{"cheie":"minimal","nume":"Minimal"},{"cheie":"compact","nume":"Compact"}],"culori":["#2337e0","#11132b","#0f766e","#15803d","#b45309","#b91c1c","#7e22ce","#be185d"],"judete":{"BH":"Bihor","CJ":"Cluj","B":"București"},"anaf":{"disponibil":true,"legat":false}}"""
    val clienti = """{"clienti":[{"id":"c1","nume":"Studio Nord SRL","cui":"RO10000008","oras":"Cluj-Napoca","judet":"CJ","adresa":"Str. Atelierului 7","telefon":"0700 000 000","email":"a@exemplu.ro","regCom":"J2020000001057"},{"id":"c2","nume":"Atelier Brad SRL","cui":"RO10000016","oras":"Beiuș","judet":"BH","adresa":"Str. Lungă 2","email":"a@exemplu.ro"},{"id":"c3","nume":"Casa Lemn SRL","cui":"","oras":"Oradea","judet":"BH","adresa":"Str. Pinului 3"},{"id":"c4","nume":"Ion Pop","cui":"","oras":"Oradea","judet":"BH","adresa":"Str. Scurtă 1"}]}"""
    val produse = """{"produse":[{"id":"p1","nume":"Cană pictată","um":"buc","pret":4500,"stoc":true,"cantitate":18000},{"id":"p2","nume":"Felicitare","um":"buc","pret":1200,"stoc":true,"cantitate":3000},{"id":"p3","nume":"Consultanță","um":"oră","pret":15000},{"id":"p4","nume":"Design interior","um":"buc","pret":350000},{"id":"p5","nume":"Randare 3D","um":"buc","pret":15000}]}"""
    private fun primita(id: String, nume: String, nr: String, e: String, s: String, t: Long, stare: String) = """{"id":"$id","tip":"factura","numar":"$nr","emisa":"$e","scadenta":"$s","moneda":"RON","total":$t,"dePlata":$t,"tva":0,"furnizor":{"nume":"$nume","cui":"10000024"},"stare":"$stare","pana":"2027-12-28"}"""
    val primite = """{"dupa":null,"primite":[${listOf(primita("e1", "Enel Energie", "EE 99120", "2026-12-28", "2027-01-10", 34_730, "noua"), primita("e2", "Tipar Rapid SRL", "TR 0881", "2026-12-22", "2027-01-14", 50_000, "noua"), primita("e3", "Orange România", "ORG 5521", "2026-12-03", "2026-12-31", 5_520, "folosita"), primita("e4", "Mihai Dinu PFA", "F 22", "2026-12-01", "2026-12-10", 250_000, "folosita")).joinToString(",")}]}"""
    fun intreg(id: Int, plus: String = "") = documente.first { "\"f$id\"" in it }.dropLast(1) + ""","continut":{"furnizor":{"denumire":"Ana Marin PFA"},"client":{"nume":"Atelier Brad SRL","cui":"RO10000016","oras":"Beiuș","email":"a@exemplu.ro"},"linii":[{"nume":"Design interior, etapa 2","um":"buc","cant":1000,"pret":350000,"valoare":350000},{"nume":"Randări 3D","um":"buc","cant":4000,"pret":15000,"valoare":60000}]},"incasari":[]$plus}"""
    fun server() = ServerFals().apply {
        da("GET /facturare", facturare); da("GET /facturare/clienti", clienti); da("GET /facturare/produse", produse); da("GET /primite", primite); da("GET /facturi", """{"facturi":[${documente.joinToString(",")}],"dupa":null}"""); da("GET /facturi/f38", intreg(38)); da("GET /documente", """{"documente":[]}""")
        da("GET /facturi/lista", """{"netrimise":[{"id":"tc-f38","seriesName":"AM","number":"0038","issueDate":"2026-12-30","canceled":"0","draft":"0","client":{"name":"Atelier Brad SRL"},"einvoiceStatus":{"code":-1,"text":"Netrimisă","sent":false}}],"data":[${lista(listOf(Triple(35, "Casa Lemn SRL", "3200.00"), Triple(37, "Studio Nord SRL", "5000.50"), Triple(38, "Atelier Brad SRL", "4100.00")))}]}""")
        da("GET /primite/e1", primita("e1", "Enel Energie", "EE 99120", "2026-12-28", "2027-01-10", 34_730, "noua").dropLast(1).replace("\"tva\":0", "\"tva\":6028") + ""","linii":[{"nume":"Energie electrică","um":"","cant":1000,"pret":28702,"valoare":28702}]}""")
        da("GET /facturare/miscari/p1", """{"miscari":[{"id":"m3","zi":"2026-12-20","cant":10000,"pret":2100},{"id":"m2","zi":"2026-12-17","cant":-2000,"document":"AM 0034"},{"id":"m1","zi":"2026-12-01","cant":10000}]}""")
        da("GET /plati", """{"card":"Visa, se termină în 4242","plati":[{"data":"14 martie 2026","ce":"Abonament anual","suma":"249,99","chitanta":"https://pay.stripe.com/x"},{"data":"13 martie 2026","ce":"24 de ore gratuite","suma":"0,00","chitanta":null}]}""")
        da("GET /dispozitive", """{"dispozitive":[{"nume":"Pixel 9","folosita":${acum},"acesta":true},{"nume":"Chrome pe Windows","folosita":${acum - 3600},"acesta":false},{"nume":"Android","folosita":${acum - 20 * 86_400},"acesta":false}]}""")
        raspunsuri["POST /facturi/pdf"] = { 200 to PDF }
        raspunsuri["PUT /facturare"] = { 200 to facturare }
    }
    /** Factura desenată de serverul adevărat din datele machetei. */
    val PDF: ByteArray by lazy { Macheta::class.java.getResourceAsStream("/factura.pdf")!!.readBytes() }
    /** Pe calculator nu există desenatorul de PDF al telefonului: folosim pdftoppm sau, fără el, o foaie albă. */
    fun desenPDF() { Atasament.deseneaza = { _, d, latime -> val f = java.io.File.createTempFile("foaie", ".pdf"); f.writeBytes(d)
        val o = try { ProcessBuilder("pdftoppm", "-png", "-r", "130", "-singlefile", f.path, f.path).start().waitFor(); android.graphics.BitmapFactory.decodeFile("${f.path}.png") } catch (_: java.io.IOException) { null }
        listOf(o ?: android.graphics.Bitmap.createBitmap(latime, latime * 14 / 10, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }) } }
}
