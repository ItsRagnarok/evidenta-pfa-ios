package ro.evidentapfa.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.navigation.NavHostController
import ro.evidentapfa.core.*

// D301 și D390, pe înțelesul omului. Sumele și textele vin gata făcute din motor (FisaTVA); aici doar se arată.

/** Un rând care se deschide și arată ce e sub el. */
@Composable private fun Pliat(titlu: String, sub: String? = null, suma: String? = null, deschisLaInceput: Boolean = false, ico: (@Composable () -> Unit)? = null, continut: @Composable () -> Unit) { var deschis by rememberSaveable { mutableStateOf(deschisLaInceput) }
    Column { Rand(titlu, sub, m = Modifier.semantics { stateDescription = if (deschis) "Deschis" else "Închis" }, ico = ico, dr = { Icon(if (deschis) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(24.dp), cul.stins) },
        // Suma poate fi „între X și Y lei”, deci are rândul ei.
        sub2 = suma?.let { { T(it, gros = 750, cifre = true) } }, eticheta = if (deschis) "Închide" else "Deschide") { deschis = !deschis }; if (deschis) continut() } }
@Composable private fun Explicatie(t: String, jos: Int = 12) = T(t, Modifier.padding(18.dp, 2.dp, 18.dp, jos.dp), 14.5, c = cul.stins)

/** Conținutul ecranului pentru D301 și D390. Antetul și butonul de jos sunt ale oricărui termen. */
internal fun LazyListScope.declaratiaTVA(t: Termen, x: FisaTVA, e: Evidenta, d: Depozit, nav: NavHostController, c: Context, erori: Erori, copiat: MutableState<String?>) {
    fun pune(cheie: String, nume: String, text: String) { c.copiaza(nume, text); copiat.value = cheie }
    item("suma") { Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Portocaliu).padding(20.dp, 18.dp, 20.dp, 17.dp).semantics(mergeDescendants = true) { }) {
        val lei = x.suma.endsWith(" lei"); val numar = x.suma.removeSuffix(" lei"); x.titluSuma?.let { T(it, gros = 700, c = Cerneala) }
        NumarMare(numar, if (lei) " lei" else "", if (!lei) 34 else if (' ' in numar) 36 else 50, Cerneala, Modifier.padding(top = if (x.titluSuma == null) 0.dp else 8.dp, bottom = 8.dp))
        T(x.termen, gros = 700, c = Cerneala); for (r in listOfNotNull(x.explicatie, x.atentie)) T(r, Modifier.padding(top = 3.dp), 15, c = Cerneala)
    } }
    cart("Ce scrii în formular", cheie = "valori") { for (r in x.randuri) key(r.cheie) { Pliat(r.titlu, r.detaliu, r.suma, x.randuri.size == 1) { Column {
        r.explicatie?.let { Explicatie(it) }
        if (r.deAles.isNotEmpty()) Column(Modifier.padding(18.dp, 2.dp, 18.dp, 14.dp), Arrangement.spacedBy(10.dp)) { T(TexteTVA.ALEGE, marime = 14.5, c = cul.stins)
            Segmente(r.tvaInBaza, listOf<Pair<Boolean?, String>>(true to TexteTVA.TOATA_FACTURA, false to TexteTVA.FARA_TVA)) { v -> copiat.value = null; erori.incearca { d.modifica { it.alegeTVA(r.deAles, v) } } } }
        for (k in r.casute) { HorizontalDivider(color = cul.linie); val cheie = "${r.cheie}#${k.nume}"; if (k.seCopiaza) RandCopiat(k.nume, k.valoare, copiat.value == cheie, k.explicatie) { pune(cheie, k.nume, k.valoare) } else Pereche(k.nume, k.valoare) }
        r.deCorectat?.let { id -> HorizontalDivider(color = cul.linie); Box(Modifier.padding(10.dp, 4.dp, 10.dp, 8.dp)) { Buton("Corectează plata", Icons.Outlined.Edit, 'g', Modifier.fillMaxWidth()) { nav.du("adauga/$id") } } }
    } } } }
    cart("Cum depui", act = { Et("${e.pasiFacuti(t.cheie, x.pasi.size)} din ${x.pasi.size}", 'b') }, cheie = "pasi") { PasiBifati(t.cheie, x.pasi.map { it.text }, erori)
        if (x.titluSuma != null) Rand("Coduri IBAN", "Contul de TVA al trezoreriei tale", ico = { Patrat(Icons.Outlined.AccountBalance, s = 40.dp) }, sageata = true) { erori.incearca { Export.pagina(c, TexteTVA.CODURI_IBAN) } } }
    // Formularele merg doar pe calculator, deci linkurile lor pleacă pe email, nu se deschid aici.
    item("trimite") { ButonLat("Trimite-mi pe email", Icons.AutoMirrored.Outlined.Send, 'p') { erori.incearca { Export.trimiteText(c, x.rezumat(d.cont::formular), x.subiect, d.cont.stare?.email) } } }
    for (k in x.cartele) cart(cheie = k.cheie) { Pliat(k.titlu, ico = { Patrat(when (k.cheie) { "semnatura" -> Icons.Outlined.Draw; "cod" -> Icons.Outlined.Badge; else -> Icons.Outlined.Description }, s = 40.dp) }) { Column {
        Explicatie(k.text, if (k.pasi.isEmpty()) 18 else 4)
        if (k.pasi.isNotEmpty()) PasiFacuti(k.pasi.map { Triple(it.titlu, it.detaliu, false) })
        k.incheiere?.let { Explicatie(it, 18) }
        if (k.mesaje.isNotEmpty()) Column(Modifier.padding(18.dp, 0.dp, 18.dp, 18.dp), Arrangement.spacedBy(12.dp)) { k.mesaje.forEachIndexed { i, m -> val cheie = "mesaj$i"; val gata = copiat.value == cheie
            ButonLat(if (gata) "Copiat" else m.buton, if (gata) Icons.Outlined.Check else Icons.Outlined.ContentCopy) { pune(cheie, "Mesajul", m.text) }; m.subButon?.let { T(it, marime = 14, c = cul.stins) } } }
    } } }
}
