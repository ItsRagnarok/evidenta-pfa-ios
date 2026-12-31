package ro.evidentapfa.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import ro.evidentapfa.core.*

@Composable fun SetariEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val iesire = LocalIesire.current
    val erori = rememberErori()
    val lucru = rememberCoroutineScope()
    val an = d.an
    var x by remember { mutableStateOf(e) }
    var norma by remember { mutableStateOf(e.norme[an]?.text.orEmpty()) }
    var salarii by remember { mutableStateOf(e.salarii(an).takeIf { it > Bani.zero }?.text.orEmpty()) }
    val lunare = remember { mutableStateMapOf<Int, String>().apply { e.angajari.forEach { put(it.id, it.lunar.text) } } }
    var anPierdere by remember { mutableIntStateOf(an - 1) }
    var pierdere by remember { mutableStateOf("") }
    var restaurata by remember { mutableStateOf<Evidenta?>(null) }
    var iesi by remember { mutableStateOf(false) }
    var cui by remember { mutableStateOf(e.firma?.cui.orEmpty()) }
    var cauta by remember { mutableStateOf(false) }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) try { restaurata = Evidenta.dinJson(c.citesteOcteti(u).decodeToString()) } catch (_: Exception) { erori.text = "Fișierul nu este o copie validă." } }
    restaurata?.let { r -> Confirma("Înlocuiești evidența?", "Copia are ${r.registru.operatiuni.size} operațiuni. Evidența actuală are ${e.registru.operatiuni.size} și se pierde dacă nu ai exportat-o.", "Înlocuiește", renunta = { restaurata = null }) { if (erori.incearca { d.inlocuieste(r) }) nav.popBackStack() } }
    if (iesi) Confirma("Ieși din cont?", if (d.cont.nesalvat) "Ultimele modificări nu au ajuns încă în cont. Conectează-te la internet înainte, altfel se pierd." else "Datele se șterg de pe acest telefon și rămân în contul tău. Le găsești când intri din nou.", "Ieși", renunta = { iesi = false }) {
        lucru.launch { erori.incearca { d.iesiDinCont(c) } }
    }
    fun salveaza() = erori.incearca {
        if (salarii.isNotEmpty() && Bani.citeste(salarii) == null) throw EroareCuMesaj("Suma salariilor nu este corectă.")
        var n = x.copy(nume = x.nume.trim().ifEmpty { throw EroareCuMesaj("Scrie numele activității.") }).cuAngajari(x.angajari.map { it.copy(lunar = Bani.citeste(lunare[it.id].orEmpty()) ?: Bani.zero) })
        if (n.angajari.isEmpty()) n = n.cuSalarii(Bani.citeste(salarii) ?: Bani.zero, an)
        if (n.angajari.any { it.lunar <= Bani.zero }) throw EroareCuMesaj("Scrie salariul pe lună sau șterge locul de muncă.")
        if (n.angajari.any { (it.pana ?: it.de) < it.de }) throw EroareCuMesaj("Ultima zi lucrată este înainte de angajare.")
        if (n.profil.regim == Regim.norma) n = n.copy(norme = n.norme + (an to (Bani.citeste(norma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie norma de venit, în lei."))))
        d.inlocuieste(n); nav.popBackStack()
    }

    Ecran("Setări", { nav.inapoi() }, inchide = true, actiuni = { Pastila("Salvează") { salveaza() } }) {
        d.cont.stare?.let { s -> grup("Contul tău", if (d.cont.documenteOprite) "Registrul este în cont. Documentele atașate rămân deocamdată doar pe acest telefon." else null) {
            RandText(s.email, Icons.Outlined.AccountCircle, when (d.cont.sincron) {
                Cont.Sincron.salvat -> "Toate datele sunt salvate în cont"; Cont.Sincron.seSalveaza -> "Se salvează în cont…"; Cont.Sincron.faraInternet -> "Fără internet. Se salvează când revine."
                Cont.Sincron.conflict -> "Alege ce variantă rămâne"; Cont.Sincron.faraAcces -> "Contul este închis până la plată"; Cont.Sincron.oprit -> "Nu s-a putut salva în cont. Apasă ca să încerci din nou."
            }, neutru = true) { lucru.launch { d.cont.sincronizeaza(d) } }
            if (s.admin) RandText("Administrare", Icons.Outlined.Shield, "Conturile, abonamentele și plățile clienților", sageata = true) { nav.du("admin") }
            else RandText("Abonament", Icons.Outlined.CreditCard, when (d.cont.abonare) { StareAbonament.activ -> "Activ până pe ${ziua(s.accesPana)}"; StareAbonament.proba -> "Gratuit până ${candva(s.seTaxeaza)}"; else -> "Perioada gratuită, ${ramas(s.accesPana)}" }, sageata = true) { nav.du("abonament") }
            RandText("Ieși din cont", Icons.AutoMirrored.Outlined.Logout) { iesi = true }
        } }
        grup("Activitate", if (x.profil.regim == Regim.norma) "Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate." else null) {
            CampText("Nume", x.nume) { x = x.copy(nume = it) }
            if (d.cont.pornit) {
                CampText("CUI", cui, androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) { cui = it.take(14) }
                RandText("Ia datele de la ANAF", Icons.Outlined.Download, x.firma?.takeIf { it.cui == cui }?.adresa ?: "Completează numele, forma și adresa", activ = !cauta && cui.count { it.isDigit() } >= 2) { cauta = true; lucru.launch {
                    erori.incearca { val g = d.cont.cautaFirma(cui); if (!g.potrivit) throw EroareCuMesaj(g.mesaj!!); x = x.cuFirma(g); cui = g.cui; android.widget.Toast.makeText(c, "Datele sunt luate. Apasă Salvează.", android.widget.Toast.LENGTH_LONG).show() }; cauta = false
                } }
            }
            Alegere("Formă", x.profil.forma, Forma.entries.map { it to it.nume }) { x = x.copy(profil = Profil(it, if (it.poateNorma) x.profil.regim else Regim.real)) }
            if (x.profil.forma.seImparte) Pas("Partea ta din venit: ${x.cota}%", x.cota, 1..100) { x = x.cuCota(it) }
            if (x.profil.forma.poateNorma) Alegere("Impozitare", x.profil.regim, listOf(Regim.real to "Sistem real", Regim.norma to "Normă de venit")) { x = x.copy(profil = x.profil.copy(regim = it)) }
            if (x.profil.regim == Regim.norma) CampBani("Norma pe $an, lei", norma) { norma = it }
        }
        grup("Situația ta", "Ultima opțiune: pornește-o dacă plătești CASS și pentru venituri din chirii, dividende sau dobânzi de cel puțin 6 salarii minime pe an.") {
            val p = x.persoana
            Comutator("Pensionar", p.pensionar) { x = x.copy(persoana = p.copy(pensionar = it)) }
            Comutator("Elev sau student, sub 26 de ani", p.elevSauStudent) { x = x.copy(persoana = p.copy(elev = it)) }
            Comutator("Sistem propriu de pensii", p.sistemPropriuDePensii) { x = x.copy(persoana = p.copy(sistemPropriuDePensii = it)) }
            Comutator("CASS plătit din chirii, dividende sau dobânzi", p.cassPasivLaMinim) { x = x.copy(persoana = p.copy(cassPasivLaMinim = it)) }
        }
        for (a in x.angajari) item(a.id) {
            fun pune(n: Angajare) { x = x.cuAngajari(x.angajari.map { if (it.id == a.id) n else it }) }
            Grup("Salariu", "Aproximativ, brut. Dacă știi doar cât primeai în mână, scrie suma aceea: brutul a fost și mai mare.") {
                CampBani("Salariu pe lună, lei", lunare[a.id].orEmpty()) { lunare[a.id] = it; pune(a.copy(lunar = Bani.citeste(it) ?: Bani.zero)) }
                CampData("Angajat din", a.de) { pune(a.copy(de = it)) }
                Comutator("Încă lucrez acolo", a.pana == null) { pune(a.copy(pana = if (it) null else d.azi)) }
                a.pana?.let { z -> CampData("Ultima zi lucrată", z) { pune(a.copy(pana = it)) } }
                RandText("Șterge locul de muncă", Icons.Outlined.Delete, rosu = true) { x = x.cuAngajari(x.angajari - a) }
            }
        }
        val total = if (x.angajari.isEmpty()) Bani.citeste(salarii) ?: Bani.zero else x.salarii(an)
        grup(if (x.angajari.isEmpty()) "Salariu" else null, ReguliFiscale.pentru(an)?.salarii(6)?.let { prag ->
            if (total == Bani.zero) "Dacă în $an ai avut salarii brute de cel puțin ${prag.lei} lei, nu plătești completarea până la CASS minimă pentru activitate."
            else "În $an: circa ${total.lei} lei. " + if (total >= prag) "Ești peste pragul de ${prag.lei} lei, deci nu plătești completarea până la CASS minimă." else "Ești sub pragul de ${prag.lei} lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul."
        }) {
            if (x.angajari.isEmpty()) CampBani("Salarii brute în $an, lei", salarii) { salarii = it }
            RandText(if (x.angajari.isEmpty()) "Calculează din salariul pe lună" else "Adaugă alt loc de muncă", Icons.Outlined.Add) { val id = (x.angajari.maxOfOrNull { it.id } ?: 0) + 1; lunare[id] = ""; x = x.cuAngajari(x.angajari + Angajare(id, Bani.zero, Zi(an, 1, 1), minOf(d.azi, Zi(an, 12, 31)))) }
        }
        if (x.profil.regim == Regim.real) grup("Pierderi din anii trecuți", "Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.") {
            for (p in x.pierderi.sortedBy { it.an }) RandSuma("Pierdere din ${p.an}", p.suma.text, "Apasă ca să o ștergi", simbol = Icons.Outlined.Delete) { x = x.copy(pierderi = x.pierderi - p) }
            Alegere("Anul", anPierdere, (1..5).map { an - it to "${an - it}" }) { anPierdere = it }
            CampBani("Pierdere, lei", pierdere) { pierdere = it }
            val s = Bani.citeste(pierdere)?.takeIf { it > Bani.zero }
            RandText("Adaugă pierderea", Icons.Outlined.Add, activ = s != null) { x = x.copy(pierderi = x.pierderi.filter { it.an != anPierdere } + Pierdere(anPierdere, s!!)); pierdere = "" }
        }
        grup("Cum arată", "Automată înseamnă ca restul telefonului.") { Box(Modifier.padding(16.dp, 10.dp)) { Segmente(Aspect.tema, listOf("" to "Automată", "luminoasa" to "Luminoasă", "intunecata" to "Întunecată")) { Aspect.alege(c, it) } } }
        grup("Siguranță", "Cere amprenta, fața sau codul telefonului la fiecare deschidere.") { Comutator("Blochează aplicația", x.blocare) { x = x.copy(blocare = it) } }
        grup("Copie de siguranță", "Copia conține registrul și setările, fără documentele atașate. Păstreaz-o într-un loc sigur, pentru că nu este criptată. Merge și în aplicația de iPhone.") {
            RandText("Exportă o copie", Icons.Outlined.Upload) { erori.incearca { Export.trimite(c, Export.copie(c, e, d.azi)) } }
            RandText("Restaurează dintr-o copie", Icons.Outlined.Restore) { iesire(); alege.launch(arrayOf("*/*")) }
        }
        grup(subsol = "ȚinCont, versiunea ${BuildConfig.VERSION_NAME}, build ${BuildConfig.VERSION_CODE}") { RandText(if (d.cont.pornit) "Șterge contul și toate datele" else "Șterge toate datele", Icons.Outlined.DeleteForever, rosu = true) { nav.du("sterge") } }
    }
}

@Composable fun StergeTotEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val erori = rememberErori()
    val lucru = rememberCoroutineScope()
    var inteles by remember { mutableStateOf(false) }
    var lucreaza by remember { mutableStateOf(false) }
    val cont = d.cont.stare != null
    Ecran(if (cont) "Șterge contul" else "Șterge toate datele", { nav.inapoi() }) {
        grup(if (cont) "Se șterg de pe telefon și din cont" else "Se șterg de pe telefon") {
            RandText("Registrul, cu ${e.registru.operatiuni.size} operațiuni", Icons.AutoMirrored.Outlined.ListAlt); RandText("Documentele și pozele atașate", Icons.Outlined.AttachFile); if (d.facturare?.gata == true) RandText("Facturile făcute aici, clienții și produsele", Icons.Outlined.Description, "Salvează întâi PDF-urile."); RandText("Conectarea la Oblio", Icons.Outlined.Key); RandText("Profilul, setările și notificările", Icons.Outlined.Settings)
            if (cont) RandText("Contul ${d.cont.stare?.email}, iar abonamentul se oprește", Icons.Outlined.AccountCircle)
        }
        grup(subsol = "Copia are registrul și setările, fără documentele atașate. Actele contabile trebuie păstrate mai mulți ani, chiar dacă nu mai folosești aplicația.") { RandText("Exportă întâi o copie", Icons.Outlined.Upload) { erori.incearca { Export.trimite(c, Export.copie(c, e, d.azi)) } } }
        grup(subsol = "Facturile din contul tău Oblio nu sunt atinse.") {
            Comutator("Am înțeles că nu se mai pot recupera", inteles) { inteles = it }
            RandText("Șterge tot", Icons.Outlined.DeleteForever, rosu = true, activ = inteles && !lucreaza) { lucreaza = true; lucru.launch { erori.incearca { d.cont.stergeCont(); IntrareGoogle.uita(c); d.golesteTelefonul(c) }; lucreaza = false } }
        }
    }
}
