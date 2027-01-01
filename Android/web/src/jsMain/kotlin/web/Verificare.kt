package web

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.w3c.files.Blob
import ro.evidentapfa.core.*
import kotlin.js.Promise

/** Citește un document în browser. Un document fără niciun text e ca unul care nu se poate citi. */
suspend fun citesteBon(b: Blob): BonCitit {
    val l = window.asDynamic().tincontCiteste(b).unsafeCast<Promise<Array<dynamic>>>().await()
    return BonCitit.dinFragmente(l.map { Fragment(it.text as String, it.x as Double, it.y as Double, it.inaltime as Double) })
}

/** Documentele plăților, citite din nou pentru verificare. Se citesc doar când se deschide ecranul și se țin minte doar cât e pagina deschisă. */
object Citiri {
    private val citite = mutableMapOf<Int, Pair<String?, BonCitit>>()
    /** Ieșirea din cont schimbă numărul, iar o citire începută înainte se oprește. */
    private var rand = 0
    var merge = false; private set
    var total = 0; private set
    var facute = 0; private set
    var necitite = 0; private set
    val bune: Map<Int, BonCitit> get() = citite.filter { (id, c) -> S.amprente[id] == c.first }.mapValues { it.value.second }
    fun uita() { rand++; citite.clear(); merge = false; total = 0; facute = 0; necitite = 0 }
    fun porneste() {
        if (merge || S.previzualizare || S.evidenta == null) return
        val eu = rand; merge = true; total = 0; facute = 0; necitite = 0; deseneaza()
        S.lucru.launch {
            try {
                // Un document pus de pe telefon nu schimbă evidența, deci lista se ia din nou. Fără internet rămâne cea știută.
                try { S.iaDocumente() } catch (_: Throwable) { }
                if (eu != rand) return@launch
                val r = S.evidenta!!.registru
                val l = r.operatiuni.filter { !it.fel.esteIncasare && it.storneaza == null && it.id in S.documente && !r.esteStornata(it.id) && citite[it.id]?.first.let { a -> a == null || a != S.amprente[it.id] } }.sortedByDescending { it.data }.map { it.id }
                total = l.size; deseneaza()
                for (id in l) {
                    val a = S.amprente[id]
                    // Un document stricat sau o citire care nu se mai termină nu le oprește pe celelalte.
                    val b = try { withTimeout(180_000) { citesteBon(S.document(id)) }.takeIf { it != BonCitit() } } catch (x: Throwable) { console.warn("document necitit", x); null }
                    if (eu != rand) return@launch
                    if (b == null) necitite++ else citite[id] = a to b
                    facute++; deseneaza()
                }
            } finally { if (eu == rand) { merge = false; deseneaza() } }
        }
    }
}

/** Ce a găsit motorul. Plățile fără document au deja rândul lor pe Acasă. */
fun probleme(e: Evidenta, cuDocumente: Boolean = true) = e.verifica(S.azi, Citiri.bune) { it in S.documente }.filter { cuDocumente || it.fel != Problema.Fel.faraDocument }
private fun deVazut(n: Int) = if (n == 0) "Nimic de corectat" else numarat(n, "Un lucru de văzut", "lucruri de văzut")
fun deVerificat(e: Evidenta) = probleme(e).size.let { if (it == 0) "Plăți puse de două ori, zile și sume greșite" else deVazut(it) }
/** Ce scriem în ziua [z] intră și într-o lună închisă, dar omul află întâi ce înseamnă. Luna se deschide din nou odată cu salvarea, deci [f] primește ce trebuie făcut înainte. */
fun cuLuna(z: Zi, titlu: String, buton: String, f: suspend ((Evidenta) -> Evidenta) -> Unit) {
    if (!S.evidenta!!.registru.esteInchisa(z.an, z.luna)) S.fa { f { it } }
    else confirma(titlu, S.evidenta!!.atentieDeschidere(z.an, z.luna, S.azi).orEmpty(), buton, false) { S.fa { f { it.redeschideLuna(z.an, z.luna) } } }
}

/** Adresa fișei unei operațiuni: luna ei, cu detaliile deschise. */
fun fisa(o: Operatiune) = "registru/${o.data.an * 12 + o.data.luna - 1}/${o.id}"
/** Mută ziua. Întreabă doar dacă se deschide o lună închisă sau dacă declarația anului a fost depusă. */
fun mutaZiua(id: Int, z: Zi, dupa: suspend () -> Unit) {
    val r = Reparatie.Muta(id, z); val a = S.evidenta!!.atentie(r, S.azi); val f: suspend () -> Unit = { S.schimba { it.repara(r) }; dupa() }
    if (a == null) S.fa(f) else confirma(if (S.evidenta!!.registru.cu(id)?.fel?.esteIncasare == true) "Muți încasarea?" else "Muți plata?", a, "Mut-o pe ${z.text}", false) { S.fa(f) }
}

class VerificareEcran : Ecran() {
    override val titlu = "Verificare"
    override val inapoi = "registru"
    override val sub get() = "Copii, zile, sume și documente, pe toți anii."
    private var an = ""
    init { Citiri.porneste() }

    override fun Fel.continutPc() = continut()
    override fun Fel.continut() {
        val toate = probleme(S.evidenta!!); stare(toate.size)
        val ani = toate.map { it.an }.distinct(); if (ani.none { "$it" == an }) an = ""
        if (ani.size > 1) cipuri(an, listOf("" to "Toți") + ani.map { "$it" to "$it" }, "Anul") { an = it }
        for (a in ani) if (an.isEmpty() || an == "$a") e("section", "anul5", cheie = "an$a") { t("h2", null, "$a"); div("probleme") { for (p in toate) if (p.an == a) problema(p) } }
    }
    private fun Fel.stare(n: Int) = cart(null, "stare5") {
        val m = Citiri.merge; val u = Citiri.necitite; val c = Citiri.bune.size
        div { if (m) div("roata") else e("span", "patrat " + if (n == 0) "verde" else "o") { simbol(if (n == 0) "check_circle" else "fact_check") }
            div("text") {
                t("h2", null, if (!m) deVazut(n) else if (Citiri.total == 0) "Citesc documentele" else "Citesc documentele, ${minOf(Citiri.facute + 1, Citiri.total)} din ${Citiri.total}")
                if (m) { if (n > 0) t("p", null, "Până acum: ${deVazut(n).replaceFirstChar { it.lowercase() }}") } else { if (c > 0) t("p", null, numarat(c, "Un document citit", "documente citite")); if (u > 0) t("p", "atent5", if (u == 1) "Un document nu s-a putut citi" else "${numarat(u, "", "documente")} nu s-au putut citi") }
            }
            if (!m && u > 0) bt("Mai încearcă", "refresh") { Citiri.porneste() } }
        if (m) e("progress", null, "max" to "${maxOf(1, Citiri.total)}", "value" to "${Citiri.facute}", "aria-label" to "Documente citite")
        // Cititorul de ecran aude rezultatul o dată, nu fiecare document.
        e("span", "ascuns", "role" to "status") { +(if (m) "" else deVazut(n)) }
    }
    private fun Fel.problema(p: Problema) = e("article", "cart problema", "aria-label" to p.titlu, cheie = p.cheie) {
        t("h3", null, p.titlu); t("p", null, p.text.faraRupere)
        div("stiva") { p.butoane.forEachIndexed { i, b -> bt(b.text, null, if (i == 0) "p" else "s") { fa(p, b.ce) } } }
    }
    private fun fa(p: Problema, r: Reparatie) {
        val e = S.evidenta!!; fun op(id: Int) = e.registru.cu(id)
        when (r) {
            is Reparatie.Sterge -> { val o = op(r.id) ?: return
                confirma("Ștergi ${if (o.fel.esteIncasare) "încasarea" else "plata"} din ${o.data.text}?", listOfNotNull("${o.explicatie}, ${o.document}, ${o.suma.text} lei.", if (o.id !in S.documente) null else S.primesteDocumentul(o.id)?.let(::op)?.let { "Documentul ei trece la cea din ${it.data.text}." } ?: "Se șterge și documentul atașat.", e.atentie(r, S.azi)).joinToString(" "), "Șterge") { S.fa { S.sterge(r.id, redeschide = true); S.spune("Am șters-o din registru") } } }
            is Reparatie.Muta -> mutaZiua(r.id, r.zi) { S.spune("Am mutat-o pe ${r.zi.text}") }
            is Reparatie.Deschide -> deschide(p, op(r.id) ?: return)
            is Reparatie.LaTermen -> du("termen/${r.termen.cheie}")
            is Reparatie.Depusa -> S.fa { S.schimba { it.repara(r) }; S.spune("Am notat că ai depus-o") }
            is Reparatie.Bine -> S.fa { S.schimba { it.repara(r) }; S.spune("Nu te mai întreb") }
        }
    }
    /** Ziua și suma se schimbă în modificare, iar documentul se pune din fișă. Dacă luna e închisă, omul e întrebat înainte să se deschidă din nou. */
    private fun deschide(p: Problema, o: Operatiune) {
        val r = S.evidenta!!.registru; val modifica = "adauga/${o.id}/verificare"
        if (p.fel != Problema.Fel.suma && p.fel != Problema.Fel.ziuaNesigura) du(fisa(o))
        else if (r.sePoateModifica(o.id)) du(modifica)
        else confirma("Deschizi luna din nou?", S.evidenta!!.atentie(Reparatie.Muta(o.id, o.data), S.azi) ?: "", "Deschide luna", false) { S.fa { S.schimba { it.redeschideLuna(o.data.an, o.data.luna) }; du(modifica) } }
    }
}
