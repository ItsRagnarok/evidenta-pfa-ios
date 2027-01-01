package ro.evidentapfa.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import ro.evidentapfa.core.*

// D301 și D390, pe înțelesul omului: cât plătește, ce scrie în formular, cum îl depune.

/** O căsuță din formular. Cele fără [seCopiaza] spun de unde se ia valoarea. */
private class Casuta(val nume: String, val valoare: String, val seCopiaza: Boolean = true)
/** Ce se scrie pentru o factură (D301) sau un furnizor (D390). [fara]: aceleași căsuțe fără TVA-ul furnizorului, când factura are. */
private class DeScris(val cheie: String, val titlu: String, val detaliu: String, val lamurire: String?, val casute: List<Casuta>, val fara: List<Casuta>?)

private fun DeclaratieTVA.deScris301() = randuri.map { r -> fun c(fara: Boolean) = r.casute(fara).map { (n, v) -> Casuta(n, v) }
    DeScris("f${r.operatiune}", r.furnizor, "${r.document}. Secțiunea ${r.sectiuni}", if (r.dinUE) "Scrii aceleași valori în secțiunea 4 și în 4.1. Plătești o singură dată." else null, c(false), if (r.faraTVA != null) c(true) else null) }
/** În D390 fiecare furnizor apare o dată, cu toate facturile lui din lună. */
private fun DeclaratieTVA.deScris390() = randuriUE.groupBy { it.furnizor.trim().simplificat }.map { (k, l) ->
    fun c(baza: Bani) = listOf(Casuta("Tip operațiune", "S"), Casuta("Țara", "de pe factură", false), Casuta("Codul de TVA al furnizorului", "de pe factură", false), Casuta("Denumire", l[0].furnizor), Casuta("Bază de impozitare", "${baza.valoare / 100}"))
    DeScris("u$k", l[0].furnizor, if (l.size == 1) l[0].document else cate(l.size, "facturi"), null, c(l.totalDe { it.baza }), if (l.any { it.faraTVA != null }) c(l.totalDe { it.faraTVA?.baza ?: it.baza }) else null) }

private const val INTREABA_SUMA = "Nu e clar ce sumă treci. Întreabă ANAF, apoi alege."
/** Codul special de TVA, art. 317: OPANAF 15/2026, formularul 700, Secțiunea B, Subsecțiunea VI. */
private val PASI_D700 = listOf("Deschide formularul 700 pe calculator, în Adobe Reader. Alege „Declarație de mențiuni”, iar la declarația inițială 070.", "În Secțiunea B, Subsecțiunea VI, bifează pct. 1 lit. a). La rândul 1.23.1 bifează căsuța 3.",
    "Lasă gol locul pentru cod. Nu completa Subsecțiunea I, aceea te face plătitor de TVA.", "Semnează și trimite pe e-guvernare.ro. Codul e bun de la data cererii.")

/** Tot ce trebuie ca omul să continue pe calculator. */
private fun rezumat(t: Termen, e: Evidenta, x: DeclaratieTVA, l: List<DeScris>, cont: Cont): Pair<String, String> { val n = t.fel.scurt.drop(1); val titlu = "Formularul $n, ${Zi.luni[x.luna - 1]} ${x.an}"
    return titlu to buildList {
        add(titlu); add((if (t.fel == Termen.Fel.d301) "De plătit ${x.textSuma}, " else "Nu plătești nimic. Depui ") + "până pe ${t.data.text}.")
        for (r in l) { add(""); add("${r.titlu}, ${r.detaliu}"); r.lamurire?.let(::add); if (r.fara != null) { add(INTREABA_SUMA); add("Toată factura:") }; r.casute.forEach { add("${it.nume}: ${it.valoare}") }
            if (r.fara != null) { add("Fără TVA-ul furnizorului:"); r.fara.filter { f -> r.casute.none { it.nume == f.nume && it.valoare == f.valoare } }.forEach { add("${it.nume}: ${it.valoare}") } } }
        add(""); add("Cum depui"); t.pasi(e).forEachIndexed { i, p -> add("${i + 1}. ${p.replace("din aplicație", "de mai sus")}") }
        add(""); add("Formularul $n: ${cont.formular(n)}"); add("Trimiterea: https://www.e-guvernare.ro"); if (x.randuriUE.isNotEmpty()) add("Codul special de TVA, formularul 700: ${cont.formular("700")}")
    }.joinToString("\n") }

/** Un rând care se deschide și arată ce e sub el. */
@Composable private fun Pliat(titlu: String, sub: String? = null, deschisLaInceput: Boolean = false, ico: (@Composable () -> Unit)? = null, continut: @Composable () -> Unit) { var deschis by rememberSaveable { mutableStateOf(deschisLaInceput) }
    Column { Rand(titlu, sub, m = Modifier.semantics { stateDescription = if (deschis) "Deschis" else "Închis" }, ico = ico, dr = { Icon(if (deschis) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(24.dp), cul.stins) }, eticheta = if (deschis) "Închide" else "Deschide") { deschis = !deschis }; if (deschis) continut() } }
@Composable private fun Explicatie(t: String) = T(t, Modifier.padding(18.dp, 2.dp, 18.dp, 12.dp), 14.5, c = cul.stins)

/** Conținutul ecranului pentru D301 și D390. Antetul și butonul de jos sunt ale oricărui termen. */
internal fun LazyListScope.declaratiaTVA(t: Termen, e: Evidenta, d: Depozit, c: Context, erori: Erori, copiat: MutableState<String?>) {
    val (an, luna) = t.lunaDeclarata; val x = e.declaratiaTVA(an, luna); val e301 = t.fel == Termen.Fel.d301; val nr = t.fel.scurt.drop(1)
    val l = if (e301) x.deScris301() else x.deScris390(); val pasi = t.pasi(e); val cuTVA = x.randuri.filter { it.faraTVA != null }
    fun pune(cheie: String, nume: String, text: String) { c.copiaza(nume, text); copiat.value = cheie }
    fun deschide(n: String) { erori.incearca { Export.pagina(c, d.cont.formular(n)) } }
    item("suma") { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Portocaliu).padding(20.dp, 18.dp, 20.dp, 17.dp).semantics(mergeDescendants = true) { }) {
        if (e301) { T("De plătit", gros = 700, c = Cerneala); val s = x.textSuma.removeSuffix(" lei"); NumarMare(s, " lei", if (x.areTVA) 36 else 50, Cerneala, Modifier.padding(vertical = 8.dp)) } else NumarMare("Nu plătești nimic", "", 34, Cerneala, Modifier.padding(bottom = 8.dp))
        T("${if (e301) "până" else "Depui până"} pe ${ziLunga(t.data, d.azi)}", gros = 700, c = Cerneala); T(if (e301) "TVA pentru ce ai cumpărat din străinătate." else "Spui la ANAF ce ai cumpărat din UE.", Modifier.padding(top = 3.dp), 15, c = Cerneala)
        if (e301 && x.areTVA) T("Suma exactă o întrebi la ANAF. Vezi „Factura are deja TVA”.", Modifier.padding(top = 3.dp), 15, c = Cerneala)
    } }
    cart("Ce scrii în formular", cheie = "valori") { for (r in l) key(r.cheie) { Pliat(r.titlu, r.detaliu, l.size == 1) { var fara by rememberSaveable { mutableStateOf(false) }
        Column { r.lamurire?.let { Explicatie(it) }
            if (r.fara != null) Column(Modifier.padding(18.dp, 2.dp, 18.dp, 14.dp), Arrangement.spacedBy(10.dp)) { T(INTREABA_SUMA, marime = 14.5, c = cul.stins); Segmente(fara, listOf(false to "Toată factura", true to "Fără TVA-ul ei")) { fara = it; copiat.value = null } }
            for (k in if (fara && r.fara != null) r.fara else r.casute) { HorizontalDivider(color = cul.linie); val cheie = "${r.cheie}#${k.nume}"; if (k.seCopiaza) RandCopiat(k.nume, k.valoare, copiat.value == cheie) { pune(cheie, k.nume, k.valoare) } else Pereche(k.nume, k.valoare) } } } } }
    cart("Cum depui", act = { Et("${e.pasiFacuti(t.cheie, pasi.size)} din ${pasi.size}", 'b') }, cheie = "pasi") { PasiBifati(t.cheie, pasi, erori)
        Rand("Formularul $nr", "PDF de la ANAF, pentru calculator", ico = { Patrat(Icons.Outlined.PictureAsPdf, s = 40.dp) }, sageata = true) { deschide(nr) } }
    item("trimite") { ButonLat("Trimite-mi pe email", Icons.AutoMirrored.Outlined.Send, 'p') { erori.incearca { val (titlu, text) = rezumat(t, e, x, l, d.cont); Export.trimiteText(c, text, titlu, d.cont.stare?.email) } } }
    if (x.randuriUE.isNotEmpty()) cart(cheie = "cod") { Pliat("Nu ai cod special de TVA?", ico = { Patrat(Icons.AutoMirrored.Outlined.HelpOutline, s = 40.dp) }) { Column {
        Explicatie("Îți trebuie ca să cumperi din UE. Nu te face plătitor de TVA." + if (e301) "" else " Dacă nu îl aveai în ${Zi.luni[luna - 1]}, întreabă ANAF dacă depui D390 pe luna asta.")
        PasiFacuti(PASI_D700.map { p -> val i = p.indexOf(". ").takeIf { it > 0 && !p.startsWith("În Secțiunea") } ?: (p.length - 1); Triple(p.take(i + 1), p.drop(i + 2).ifEmpty { null }, false) })
        HorizontalDivider(color = cul.linie); Rand("Formularul 700", "PDF de la ANAF, pentru calculator", ico = { Patrat(Icons.Outlined.PictureAsPdf, s = 40.dp) }, sageata = true) { deschide("700") } } } }
    if (e301 && cuTVA.isNotEmpty()) cart(cheie = "tva") { Pliat("Factura are deja TVA", ico = { Patrat(Icons.Outlined.Description, s = 40.dp) }) { Column(Modifier.padding(18.dp, 2.dp, 18.dp, 18.dp), Arrangement.spacedBy(12.dp)) {
        @Composable fun buton(cheie: String, text: String, nume: String, ce: String) { val gata = copiat.value == cheie; ButonLat(if (gata) "Copiat" else text, if (gata) Icons.Outlined.Check else Icons.Outlined.ContentCopy) { pune(cheie, nume, ce) } }
        t.nota?.let { T(it, marime = 14.5, c = cul.stins) }
        e.intrebareANAF(an, luna)?.let { buton("intrebare", "Copiază întrebarea pentru ANAF", "Întrebarea", it) }
        for (r in cuTVA) e.mesajFurnizor(r)?.let { buton("mesaj${r.operatiune}", if (cuTVA.size == 1) "Copiază mesajul pentru furnizor" else "Copiază mesajul pentru ${r.furnizor}, ${r.document}", "Mesajul", it) }
        if (cuTVA.any { it.dinUE }) T("În mesaj completezi codul tău special de TVA.", marime = 14.5, c = cul.stins) } } }
}
