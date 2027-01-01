package ro.evidentapfa.app

import ro.evidentapfa.core.*

/** Date fictive, aceleași ca în testele de pe iPhone. */
object Demo {
    val azi = Zi(2026, 12, 23)
    val evidenta: Evidenta = run {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
        fun i(l: Int, z: Int, d: String, x: String, b: Long) { e = e.incasare(Zi(2026, l, z), d, x, Bani(b), Mod.banca).first }
        fun p(l: Int, z: Int, d: String, x: String, b: Long, c: Categorie, pr: Int = 100, o: Origine = Origine.romania) { e = e.plata(Zi(2026, l, z), d, x, Bani(b), Mod.banca, c, pr, origine = o).first }
        for (l in 1..11) {
            i(l, 12, "MD-00${10 + l}", "Studio Nord SRL", if (l == 1) 1_580_000 else 1_200_000); p(l, 8, "CH-$l", "Chirie birou", 120_000, Categorie.chirie); p(l, 20, "FC-$l", "Colaborator grafică", if (l == 1) 209_420 else 130_000, Categorie.servicii)
        }
        i(12, 3, "MD-0046", "Atelier Brad SRL", 350_000); p(12, 8, "CH-12", "Chirie birou", 120_000, Categorie.chirie); p(12, 11, "TEL-12", "Telefon", 8_900, Categorie.telefon, 60); i(12, 15, "MD-0047", "Casa Lină SRL", 420_000)
        p(12, 17, "BON-7", "Petrol Vest SRL", 28_000, Categorie.auto); p(12, 19, "SW-1", "Abonament software", 31_240, Categorie.software, 100, Origine.ue); i(12, 22, "MD-0048", "Studio Nord SRL", 650_000)
        e
    }
    /** Răspunsuri fictive, în formatul din documentația Oblio. */
    val oblio get() = OblioDemo().client
}
/** Ține minte ce se emite și ce se încasează, ca Oblio. */
class OblioDemo {
    val cereri = mutableListOf<String>()
    private val emise = mutableListOf<String>()
    private val incasate = mutableMapOf<String, String>()
    var pica = false
    val client = ClientOblio { raspunde(it) }
    fun raspunde(q: CerereOblio): Raspuns { return run {
        val u = q.url; val post = q.corp
        if (post != null && !u.endsWith("/token")) cereri += "${q.metoda} ${u.substringAfter("/api/")} ${java.net.URLDecoder.decode(post, "UTF-8")}"
        fun f(id: Int, client: String, c: String) = """{"id":"$id","draft":"0","canceled":"0","seriesName":"MD","number":"00$id","currency":"RON","issueDate":"2026-12-${if (id == 53) 18 else 10}","dueDate":"2026-12-${if (id == 53) 20 else 27}","total":"${mapOf(51 to "2450.5", 52 to "800", 48 to "6500", 53 to "3000", 54 to "1500")[id]}","link":"https://www.oblio.eu/f/$id","einvoiceStatus":{"text":"","sent":${id != 53},"code":0},"client":{"name":"$client"},"collects":[$c]}"""
        fun c(d: String, v: String, t: String) = """{"issueDate":"$d","type":"$t","number":"1","value":$v}"""
        when {
            u.endsWith("/authorize/token") -> if ("client_secret=cheie" in post.orEmpty()) Raspuns(200, """{"access_token":"demo"}""") else Raspuns(401, "{}")
            u.endsWith("/companies") -> Raspuns(200, """{"status":200,"data":[{"cif":"12345674","company":"Ana Marin PFA"}]}""")
            "/nomenclature/series" in u -> Raspuns(200, """{"data":[{"type":"Factura","name":"MD","next":"0055","default":true}]}""")
            "/nomenclature/products" in u -> Raspuns(200, """{"data":[{"name":"Montare mobilă","code":"M1","measuringUnit":"ora","price":"119.00","currency":"RON"}]}""")
            "/nomenclature/clients" in u -> Raspuns(200, """{"data":[{"cif":"RO12345674","name":"Studio Nord SRL","city":"Cluj-Napoca"}]}""")
            u.endsWith("/docs/invoice") -> {
                val x = org.json.JSONObject(post!!)
                emise += """{"id":"90","draft":"0","canceled":"0","seriesName":"MD","number":"0055","currency":"RON","issueDate":"${x.getString("issueDate")}","dueDate":"${x.getString("dueDate")}","total":"${x.getJSONArray("products").getJSONObject(0).getDouble("price")}","client":{"name":"${x.getJSONObject("client").getString("name")}"},"collects":[]}"""
                if (pica) { pica = false; throw java.io.IOException("fără răspuns") }
                Raspuns(200, """{"data":{"seriesName":"MD","number":"0055"}}""")
            }
            u.endsWith("/einvoice") -> Raspuns(200, """{"data":{"text":"ok","sent":true,"code":0}}""")
            u.endsWith("/collect") -> { incasate["53"] = c("2026-12-21", "3000", "Ordin de plata"); Raspuns(200, """{"data":{}}""") }
            else -> Raspuns(200, """{"status":200,"data":[${(listOf(f(51, "Librăria Cedru SRL", c("2026-12-18", "2450.5", "Ordin de plata")), f(52, "Pensiunea Mălin", c("2026-12-20", "800", "Chitanta")), f(48, "Studio Nord SRL", c("2026-12-22", "6500", "Ordin de plata")), f(53, "Atelier Brad SRL", incasate["53"].orEmpty())) + emise).filter { "number=" !in u || "\"number\":\"${u.substringAfter("number=").substringBefore("&")}\"" in it }.joinToString(",")}]}""")
        }
    } }
}
object DemoExtras {
    const val text = "Data tranzacției;Beneficiar;Descriere;Debit;Credit;Referință\n22.12.2026;Studio Nord SRL;Factura MD-0048;;6.500,00;R1\n18.12.2026;;Comision administrare cont;15,00;;R2\n16.12.2026;Orange Romania;Factura telefon;64,90;;R3\n14.12.2026;Atelier Lemn SRL;Rafturi birou;420,00;;R4\n"
}
