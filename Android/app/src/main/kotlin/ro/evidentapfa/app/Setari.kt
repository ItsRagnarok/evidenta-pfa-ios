package ro.evidentapfa.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import kotlinx.coroutines.launch
import org.json.JSONObject
import ro.evidentapfa.core.*

@Composable fun SetariEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val iesire = LocalIesire.current
    val erori = rememberErori()
    val lucru = rememberCoroutineScope()
    var restaurata by remember { mutableStateOf<Evidenta?>(null) }
    var iesi by remember { mutableStateOf(false) }; var copie by remember { mutableStateOf(false) }; var pleaca by remember { mutableStateOf(false) }
    val alege = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) try { restaurata = Evidenta.dinJson(c.citesteOcteti(u).decodeToString()) } catch (_: Exception) { erori.text = "Fișierul nu este o copie validă." } }
    restaurata?.let { r -> Confirma("Înlocuiești evidența?", "Copia are ${operatiuni(r.registru.operatiuni.size)}. Evidența actuală are ${e.registru.operatiuni.size} și se pierde dacă nu ai exportat-o." + d.documenteFaraLoc(r).let { n -> if (n == 0) "" else if (n == 1) " O operațiune cu document nu e în copie, deci documentul ei se pierde." else " ${cate(n, "operațiuni")} cu document nu sunt în copie, deci documentele lor se pierd." }, "Înlocuiește", renunta = { restaurata = null }) { if (erori.incearca { d.restaureaza(r) }) nav.popBackStack() } }
    val iesDinCont = rememberIesire { f -> pleaca = true; lucru.launch { erori.incearca { f() }; pleaca = false } }
    if (iesi) Confirma("Ieși din cont?", if (d.cont.nesalvat) "Întâi se salvează în cont ultimele modificări. Dacă nu se poate, te întrebăm înainte să se șteargă ceva." else "Datele se șterg de pe acest telefon și rămân în contul tău. Le găsești când intri din nou.", "Ieși", renunta = { iesi = false }, da = iesDinCont)
    if (copie) Foaie({ copie = false }) { H2("Copie de siguranță", "Are registrul și setările, fără documentele atașate. Nu e criptată, deci ține-o într-un loc sigur. Merge și în aplicația de iPhone.")
        Cart { Rand("Exportă o copie", "O trimiți sau o salvezi unde vrei", ico = { Patrat(Icons.Outlined.Upload) }, sageata = true) { copie = false; erori.incearca { Export.trimite(c, Export.copie(c, e, d.azi)) } }; Rand("Restaurează dintr-o copie", "Înlocuiește evidența de acum", ico = { Patrat(Icons.Outlined.Restore) }, sageata = true) { copie = false; iesire(); alege.launch(arrayOf("*/*")) } } }

    val s = d.cont.stare; val real = e.regim(d.azi.an) == Regim.real
    Ecran("Setări", { nav.inapoi() }) {
        item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Cerneala).clickable(s != null, role = Role.Button) { nav.du(if (s?.admin == true) "admin" else "abonament") }.padding(18.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Litera(e.nume, 54.dp)
            Column(Modifier.weight(1f)) { T(e.nume, marime = 18, gros = 700, c = Color.White, rand = 1.25); T(s?.email ?: "Doar pe acest telefon", marime = 14, c = PeCerneala) }
            if (s != null) T(if (s.admin) "Administrator" else when (d.cont.abonare) { StareAbonament.activ -> if (s.anual) "Anual" else "Lunar"; StareAbonament.proba -> if (s.apple) "Gratuit" else "24 de ore"; else -> "Gratuit" }, Modifier.clip(RoundedCornerShape(9.dp)).background(Cobalt).padding(10.dp, 5.dp), 13, 700, Color.White) } }
        if (s != null) cart {
            val stare = when (d.cont.sincron) {
                Cont.Sincron.salvat -> "Toate datele sunt salvate în cont"; Cont.Sincron.seSalveaza -> "Se salvează în cont…"; Cont.Sincron.faraInternet -> "Fără internet. Se salvează când revine."
                Cont.Sincron.conflict -> "Alege ce variantă rămâne"; Cont.Sincron.faraAcces -> "Contul este închis până la plată"; Cont.Sincron.oprit -> "Nu s-a putut salva în cont. Apasă ca să încerci din nou."
            }; val bun = d.cont.sincron == Cont.Sincron.salvat
            Rand(stare, if (d.cont.documenteOprite) "Documentele atașate rămân deocamdată doar pe acest telefon." else d.cont.documenteRefuzate.entries.firstOrNull()?.let { (id, m) -> "Doar pe telefon: documentul de la ${e.registru.cu(id)?.document ?: "o operațiune"}" + (if (d.cont.documenteRefuzate.size > 1) " și încă ${d.cont.documenteRefuzate.size - 1}" else "") + ". $m" }, ico = { Patrat(if (bun) Icons.Outlined.CloudDone else Icons.Outlined.CloudSync, fond = if (bun) cul.verdeF else cul.pal, c = if (bun) cul.verde else cul.text) }) { lucru.launch { d.cont.sincronizeaza(d) } }
            if (s.admin) Rand("Administrare", "Conturile, abonamentele și plățile clienților", ico = { Patrat(Icons.Outlined.Shield) }, sageata = true) { nav.du("admin") }
        }
        cart {
            Rand("Activitatea", "${e.profil.forma.nume}, ${if (real) "sistem real" else "normă de venit"}", ico = { Patrat(Icons.Outlined.Business) }, sageata = true) { nav.du("activitate") }
            Rand("Situația ta și salarii", listOfNotNull(if (e.salarii(d.an) > Bani.zero) "Salarii de ${e.salarii(d.an).lei} lei în ${d.an}" else null, if (e.persoana.pensionar) "pensionar" else null, if (e.persoana.elevSauStudent) "student" else null, if (e.persoana.sistemPropriuDePensii) "sistem propriu de pensii" else null).joinToString(", ").ifEmpty { "Nimic în plus" }.let(::mareLa), ico = { Patrat(Icons.Outlined.Work) }, sageata = true) { nav.du("situatie") }
            if (s != null && !s.admin) Rand("Abonament", when (d.cont.abonare) { StareAbonament.activ -> (if (s.apple) "Din App Store, activ" else "Activ") + " până pe ${ziua(s.platitPana)}"; StareAbonament.proba -> "Gratuit până ${candva(s.seTaxeaza)}"; else -> "Perioada gratuită, ${ramas(s.accesPana)}" }, ico = { Patrat(Icons.Outlined.CreditCard) }, sageata = true) { nav.du("abonament") }
        }
        cart {
            if (s != null) Rand("Dispozitive", "Unde e deschis contul tău", ico = { Patrat(Icons.Outlined.PhoneAndroid) }, sageata = true) { nav.du("dispozitive") }
            Comutator("Cere fața sau amprenta", e.blocare, "La fiecare deschidere. Merge și cu codul telefonului.") { v -> erori.incearca { d.modifica { it.copy(blocare = v) } } }
        }
        cart("Tema", linie = false) { Box(Modifier.padding(18.dp, 2.dp, 18.dp, 16.dp)) { Segmente(Aspect.tema, listOf("" to "Automată", "luminoasa" to "Luminoasă", "intunecata" to "Întunecată")) { Aspect.alege(c, it) } } }
        cart {
            Rand("Import din Oblio", "Încasările deja plătite", ico = { Patrat(Icons.Outlined.Download) }, sageata = true) { nav.du(if (d.cont.acces) "oblio" else "abonament") }
            Rand("Copie de siguranță", "Salvezi sau aduci înapoi", ico = { Patrat(Icons.Outlined.Restore) }, sageata = true) { copie = true }
            Rand("Cum fac?", "Răspunsuri pe scurt", ico = { Patrat(Icons.AutoMirrored.Outlined.HelpOutline) }, sageata = true) { nav.du("cumfac") }
        }
        cart {
            if (s != null) Rand("Ieși din cont", if (pleaca) "Se salvează tot, apoi se golește telefonul…" else "Datele rămân în cont", ico = { Patrat(Icons.AutoMirrored.Outlined.Logout, 2) }, sageata = true, activ = !pleaca) { iesi = true }
            Rand(if (d.cont.pornit) "Șterge contul" else "Șterge toate datele", ico = { Patrat(Icons.Outlined.Delete, 2) }, sageata = true, rosu = true) { nav.du("sterge") }
        }
        item { T("ȚinCont, versiunea ${BuildConfig.VERSION_NAME}, build ${BuildConfig.VERSION_CODE}", Modifier.padding(horizontal = 6.dp), 13, c = cul.stins) }
        item { T("Politica de confidențialitate", Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { erori.incearca { Export.pagina(c, CONFIDENTIALITATE) } }.padding(6.dp, 10.dp), 14, 600, cul.prim) }
    }
}

/** Ce a schimbat omul aici bate ce e acum în evidență; ce nu a atins rămâne cum e acum. */
private fun <T> ales(nou: T, vechi: T, acum: T) = if (nou != vechi) nou else acum
/** Ce activitate ai și cum ești impozitat. */
@Composable fun ActivitateEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val e = d.evidenta ?: return; val c = LocalContext.current; val an = d.an; val l = rememberLucru()
    // Cum era la deschidere: între timp poate veni altceva din cont, iar la salvare se scrie doar ce s-a schimbat aici.
    val intai = remember { e }; var x by remember { mutableStateOf(e) }; var norma by remember { mutableStateOf(e.norme[an]?.text.orEmpty()) }; val normaDe = remember { norma }; var cui by remember { mutableStateOf(e.firma?.cui.orEmpty()) }; var pierderi by remember { mutableStateOf(false) }
    /** Anul din care ține impozitarea aleasă; 0: a fost mereu așa. */
    val deCandDe = intai.trecere?.first ?: 0; var deCand by remember { mutableIntStateOf(deCandDe) }; val altaTrecere = x.profil.regim != intai.profil.regim || deCand != deCandDe
    /** O impozitare nouă începe anul acesta, dacă nu alege omul altfel. Anii dinainte rămân cum au fost. */
    fun regimul(r: Regim) { if (r == x.profil.regim) return; x = x.copy(profil = x.profil.copy(regim = r)); deCand = if (r == intai.profil.regim) deCandDe else d.azi.an }
    /** A trecut la sistem real înainte să se țină minte anul: norma scrisă arată că a fost la normă, deci poate spune acum de când. */
    val uitata = intai.trecere == null && intai.profil.regim == Regim.real && x.profil.regim == Regim.real && intai.norme.isNotEmpty()
    fun scrie(v: Evidenta): Evidenta { val scoase = intai.pierderi - x.pierderi.toSet(); val puse = x.pierderi - intai.pierderi.toSet()
        return v.copy(nume = ales(x.nume.trim(), intai.nume.trim(), v.nume), firma = ales(x.firma, intai.firma, v.firma), profil = Profil(ales(x.profil.forma, intai.profil.forma, v.profil.forma), v.profil.regim), pierderi = v.pierderi.filter { y -> y !in scoase && puse.none { it.an == y.an } } + puse)
            .let { if (!altaTrecere) it else (if (uitata && deCand > 0) it.cuRegimul(Regim.norma, null) else it).cuRegimul(x.profil.regim, deCand.takeIf { a -> a > 0 }) }.let { if (x.profil.forma.seImparte && x.cota != intai.cota) it.cuCota(x.cota) else it } }
    /** Anul arătat e la normă, după ce e ales aici? */
    val laNorma = scrie(e).regim(an) == Regim.norma
    val inchide = iesire(nav, x.nume != intai.nume || x.profil != intai.profil || altaTrecere || x.cota != intai.cota || x.firma != intai.firma || x.pierderi != intai.pierderi || norma != normaDe)
    fun salveaza() = l.erori.incearca {
        if (x.nume.isBlank()) throw EroareCuMesaj("Scrie numele activității.")
        val n = if (laNorma) Bani.citeste(norma)?.takeIf { it > Bani.zero } ?: throw EroareCuMesaj("Scrie norma de venit, în lei.") else null
        d.modifica { v -> scrie(v).let { if (n != null && norma != normaDe) it.copy(norme = it.norme + (an to n)) else it } }; nav.popBackStack()
    }
    if (pierderi) Foaie({ pierderi = false }) { var anul by remember { mutableIntStateOf(an - 1) }; var suma by remember { mutableStateOf("") }; val s = Bani.citeste(suma)?.takeIf { it > Bani.zero }
        H2("Pierderi din anii trecuți", "Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.")
        if (x.pierderi.isNotEmpty()) Cart { for (p in x.pierderi.sortedBy { it.an }) Rand("Pierdere din ${p.an}", "Apasă ca să o ștergi", p.suma.text, dr = { Icon(Icons.Outlined.Delete, null, Modifier.size(20.dp), cul.stins) }) { x = x.copy(pierderi = x.pierderi - p) } }
        Doua({ m -> Alegere("Anul", anul, (1..5).map { an - it to "${an - it}" }, m) { anul = it } }) { m -> CampBani("Pierdere, lei", suma, m) { suma = it } }
        ButonLat("Adaugă pierderea", Icons.Outlined.Add, 'p', s != null) { x = x.copy(pierderi = x.pierderi.filter { it.an != anul } + Pierdere(anul, s!!)); suma = ""; pierderi = false } }
    Ecran("Activitatea", { if (!l.merge) inchide() }, jos = { Buton("Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1f), !l.merge) { salveaza() } }) {
        cart {
            Campuri {
                if (d.cont.pornit) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) { CampText("CUI", cui, CIFRE, m = Modifier.weight(1f)) { cui = it.take(14) }; Buton("De la ANAF", Icons.Outlined.Download, inalt = 50.dp, marime = 15, margini = 14.dp, activ = cui.count { it.isDigit() } >= 2, lucreaza = l.merge) { l.fa { val g = d.cont.cautaFirma(cui); if (!g.potrivit) throw EroareCuMesaj(g.mesaj!!); val r = x.profil.regim; val y = x.cuFirma(g); x = y.copy(profil = y.profil.copy(regim = r)); regimul(y.profil.regim); cui = g.cui; c.spune("Datele sunt luate. Apasă Salvează.") } } }
                CampText("Nume", x.nume) { x = x.copy(nume = it) }
                Doua({ m -> Alegere("Forma", x.profil.forma, Forma.entries.map { it to it.nume }, m) { x = x.copy(profil = x.profil.copy(forma = it)); if (!it.poateNorma) regimul(Regim.real) } }) { m -> Alegere("Impozitare", x.profil.regim, listOf(Regim.real to "Sistem real") + if (x.profil.forma.poateNorma) listOf(Regim.norma to "Normă de venit") else emptyList(), m) { regimul(it) } }
                if (x.profil.regim != intai.profil.regim || intai.trecere != null || uitata) { val nume = if (x.profil.regim == Regim.real) "sistem real" else "normă de venit"; val inainte = if (x.profil.regim == Regim.real) "normă de venit" else "sistem real"
                    Alegere("Impozitare din anul", deCand, listOf(d.azi.an - 1, d.azi.an, d.azi.an + 1, deCand).filter { it > 0 }.distinct().sorted().map { it to "$it" } + (0 to "De la început")) { deCand = it }
                    T(if (deCand == 0) "Toți anii se socotesc la $nume." else "Până în ${deCand - 1} inclusiv rămâne $inainte, iar taxele acelor ani nu se schimbă.", marime = 14, c = cul.stins) }
                if (laNorma) CampBani("Norma pe $an, lei", norma) { norma = it }
            }
            if (x.profil.forma.seImparte) Pas("Partea ta din venit: ${x.cota}%", x.cota, 1..100) { x = x.cuCota(it) }
        }
        x.firma?.takeIf { it.cui == cui && it.adresa.isNotEmpty() }?.let { item { Nota(it.adresa, Icons.Outlined.Place) } }
        if (laNorma) item { Nota("Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate.") }
        else cart { Rand("Pierdere din anii trecuți", if (x.pierderi.isEmpty()) "Se scade 5 ani la rând" else x.pierderi.sortedBy { it.an }.joinToString(", ") { "${it.an}: ${it.suma.text}" }, ico = { Patrat(Icons.AutoMirrored.Outlined.Undo) }, dr = { T(if (x.pierderi.isEmpty()) "Adaugă" else "Schimbă", gros = 700, c = cul.prim) }) { pierderi = true } }
        item { Nota("Neplătitori de TVA, fără angajați.") }
    }
}

/** Ce mai ești în afara activității: schimbă contribuțiile minime. */
@Composable fun SituatieEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val e = d.evidenta ?: return; val an = d.an; val erori = rememberErori()
    val intai = remember { e }; var x by remember { mutableStateOf(e) }; var salarii by remember { mutableStateOf(e.salarii(an).takeIf { it > Bani.zero && e.angajari.isEmpty() }?.text.orEmpty()) }; val salariiDe = remember { salarii }
    val lunare = remember { mutableStateMapOf<Int, String>().apply { e.angajari.forEach { put(it.id, it.lunar.text) } } }
    val inchide = iesire(nav, x.angajari != intai.angajari || x.persoana != intai.persoana || salarii != salariiDe)
    fun salveaza() = erori.incearca {
        if (salarii.isNotEmpty() && Bani.citeste(salarii) == null) throw EroareCuMesaj("Suma salariilor nu este corectă.")
        val a = x.angajari.map { it.copy(lunar = Bani.citeste(lunare[it.id].orEmpty()) ?: Bani.zero) }
        if (a.any { it.lunar <= Bani.zero }) throw EroareCuMesaj("Scrie salariul pe lună sau șterge locul de muncă.")
        if (a.any { (it.pana ?: it.de) < it.de }) throw EroareCuMesaj("Ultima zi lucrată este înainte de angajare.")
        // Doar ce a schimbat omul aici, pus peste evidența de acum: ce a venit între timp din cont rămâne.
        d.modifica { v -> val p = x.persoana; val q = intai.persoana; val de = intai.angajari.associateBy { it.id }; val aici = a.associateBy { it.id }; var urmeaza = (v.angajari + intai.angajari).maxOfOrNull { it.id } ?: 0
            val locuri = v.angajari.filter { it.id !in de || it.id in aici }.map { y -> aici[y.id]?.takeIf { y.id in de && it != de[y.id] } ?: y } + a.filter { it.id !in de }.map { it.copy(id = ++urmeaza) }
            v.copy(persoana = v.persoana.copy(pensionar = ales(p.pensionar, q.pensionar, v.persoana.pensionar), elev = ales(p.elev, q.elev, v.persoana.elev), sistemPropriuDePensii = ales(p.sistemPropriuDePensii, q.sistemPropriuDePensii, v.persoana.sistemPropriuDePensii), cassPasivLaMinim = ales(p.cassPasivLaMinim, q.cassPasivLaMinim, v.persoana.cassPasivLaMinim)))
                .cuAngajari(locuri).let { if (locuri.isEmpty() && (salarii != salariiDe || de.isNotEmpty())) it.cuSalarii(Bani.citeste(salarii) ?: Bani.zero, an) else it } }; nav.popBackStack()
    }
    Ecran("Situația ta", inchide, jos = { Buton("Salvează", Icons.Outlined.Check, 'p', Modifier.weight(1f)) { salveaza() } }) {
        val total = if (x.angajari.isEmpty()) Bani.citeste(salarii) ?: Bani.zero else x.salarii(an); val prag = ReguliFiscale.pentru(an)?.salarii(6)
        item { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            @Composable fun concluzie() { if (prag == null) return; val peste = total >= prag; val f = if (peste) cul.verdeF else if (total == Bani.zero) cul.card2 else cul.atentF; val t = if (peste) cul.verde else if (total == Bani.zero) cul.stins else cul.atent
                T(if (total == Bani.zero) "Dacă în $an ai avut salarii brute de cel puțin ${prag.lei} lei, nu plătești completarea până la CASS minimă pentru activitate." else "În $an: circa ${total.lei} lei. " + if (peste) "Ești peste pragul de ${prag.lei} lei, deci nu plătești completarea până la CASS minimă." else "Ești sub pragul de ${prag.lei} lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul.", Modifier.fillMaxWidth().background(f).padding(18.dp, 13.dp), 14.5, c = t) }
            fun adauga() { val id = (x.angajari.maxOfOrNull { it.id } ?: 0) + 1; lunare[id] = ""; x = x.cuAngajari(x.angajari + Angajare(id, Bani.zero, Zi(an, 1, 1), minOf(d.azi, Zi(an, 12, 31)))) }
            if (x.angajari.isEmpty()) Cart("Salariul tău", linie = false) { Campuri(2.dp) { CampBani("Salarii brute în $an, lei", salarii) { salarii = it } }; concluzie(); RandAdauga("Calculează din salariul pe lună") { adauga() } }
            else { x.angajari.forEachIndexed { k, a -> key(a.id) { fun pune(n: Angajare) { x = x.cuAngajari(x.angajari.map { if (it.id == a.id) n else it }) }
                Cart(if (x.angajari.size == 1) "Salariul tău" else "Locul de muncă ${k + 1}", act = { Leg("Șterge") { x = x.cuAngajari(x.angajari.filter { it.id != a.id }) } }, linie = false) {
                    Campuri(2.dp) { CampBani("Salariu brut pe lună, lei", lunare[a.id].orEmpty()) { lunare[a.id] = it; pune(a.copy(lunar = Bani.citeste(it) ?: Bani.zero)) }; if (a.pana == null) CampData("De la", a.de) { pune(a.copy(de = it)) } else Doua({ m -> CampData("De la", a.de, m = m) { pune(a.copy(de = it)) } }) { m -> CampData("Până la", a.pana!!, m = m) { pune(a.copy(pana = it)) } } }
                    Comutator("Încă lucrez acolo", a.pana == null) { pune(a.copy(pana = if (it) null else d.azi)) }
                    if (k == x.angajari.lastIndex) concluzie()
                } } }
                ButonLat("Adaugă alt loc de muncă", Icons.Outlined.Add) { adauga() }; Nota("Aproximativ, brut. Dacă știi doar cât primeai în mână, scrie suma aceea: brutul a fost și mai mare.") }
        } }
        cart("Mai ești și…") { val p = x.persoana
            Comutator("Pensionar", p.pensionar, "Nu plătești CAS") { x = x.copy(persoana = p.copy(pensionar = it)) }
            Comutator("Elev sau student sub 26 de ani", p.elevSauStudent) { x = x.copy(persoana = p.copy(elev = it)) }
            Comutator("Sistem propriu de pensii", p.sistemPropriuDePensii, "De exemplu avocați") { x = x.copy(persoana = p.copy(sistemPropriuDePensii = it)) }
            Comutator("CASS plătit din chirii sau dividende", p.cassPasivLaMinim, "La cel puțin 6 salarii minime pe an") { x = x.copy(persoana = p.copy(cassPasivLaMinim = it)) }
        }
    }
}

/** Unde e deschis contul. Un telefon pierdut se scoate de aici. */
@Composable fun DispozitiveEcran(nav: NavHostController) {
    val d = LocalDepozit.current; val c = LocalContext.current; val l = rememberLucru(); var lista by remember { mutableStateOf<List<JSONObject>?>(null) }; var intreaba by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { l.citeste { lista = d.cont.dispozitive() } }
    if (intreaba) Confirma("Ieși de pe celelalte?", "Pe celelalte telefoane și browsere se cere din nou intrarea în cont. Aici rămâi conectat.", "Ieși", false, { intreaba = false }) { l.fa { val n = d.cont.iesirePesteTot(); c.spune(if (n == 0) "Nu era conectat niciun alt dispozitiv" else if (n == 1) "Un dispozitiv a fost deconectat" else "${cate(n, "dispozitive")} au fost deconectate"); lista = d.cont.dispozitive() } }
    Ecran("Dispozitive", { if (!l.merge) nav.inapoi() }) {
        val x = lista
        if (x == null) { if (l.incarca) item { Roata() } else { item { Gol(Icons.Outlined.ErrorOutline, "Lista nu a venit", "Verifică internetul și încearcă din nou.") }; item { ButonLat("Încearcă din nou", Icons.Outlined.Refresh) { l.citeste { lista = d.cont.dispozitive() } } } } }
        else {
            cart { for (y in x.sortedByDescending { it.optBoolean("acesta") }) { val aici = y.optBoolean("acesta"); val nume = y.optString("nume").ifEmpty { "Telefon" }; val pc = listOf("Windows", "Mac", "Linux").any { it in nume }
                val la = java.time.Instant.ofEpochSecond(y.optLong("folosita")).atZone(java.time.ZoneId.systemDefault()); val zi = Zi.din(la.toLocalDate())
                Rand(if (aici) "Telefonul acesta" else nume, if (aici) "$nume, acum" else if (zi == d.azi) "azi, %d:%02d".format(la.hour, la.minute) else ziLunga(zi, d.azi), ico = { Patrat(if (pc) Icons.Outlined.Computer else Icons.Outlined.PhoneAndroid, if (aici || d.azi.numar - zi.numar < 7) 0 else 2) }, dr = if (aici) ({ Et("aici", 'v') }) else null) } }
            if (x.size > 1) item { ButonLat("Ieși de pe celelalte", Icons.AutoMirrored.Outlined.Logout, lucreaza = l.merge) { intreaba = true } }
        }
        item { Nota("Dacă ai pierdut un telefon, îl scoți de aici. Tu rămâi conectat.") }
    }
}

@Composable fun StergeTotEcran(nav: NavHostController) {
    val d = LocalDepozit.current
    val e = d.evidenta ?: return
    val c = LocalContext.current
    val l = rememberLucru()
    var inteles by remember { mutableStateOf(false) }
    // Pe un cont închis nu știm încă dacă are facturi făcute aici. Fără răspuns, spunem oricum.
    LaunchedEffect(Unit) { if (d.facturare == null && d.cont.stare != null && !d.cont.previzualizare) try { d.iaFacturare() } catch (_: java.io.IOException) { } }
    val cont = d.cont.stare != null; val apple = d.cont.stare?.apple == true; val doc = e.registru.operatiuni.count { d.areDocument(it.id) }
    Ecran(if (cont) "Șterge contul" else "Șterge toate datele", { if (!l.merge) nav.inapoi() }, jos = { Buton("Renunță", m = Modifier.weight(1f), activ = !l.merge) { nav.inapoi() }; Buton("Șterge tot", Icons.Outlined.DeleteForever, 'x', Modifier.weight(1f), inteles, l.merge) { l.fa { d.stergeTot(c) } } }) {
        item { T(if (cont) "Se șterg definitiv, de peste tot" else "Se șterg definitiv de pe telefon", Modifier.padding(4.dp, 4.dp, 4.dp, 0.dp).semantics { heading() }, 26, 850, strans = -.035, rand = 1.12) }
        item { Column(Modifier.padding(4.dp), Arrangement.spacedBy(13.dp)) { @Composable fun li(i: ImageVector, t: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(i, null, Modifier.size(23.dp), cul.rosu); T(t, Modifier.weight(1f)) }
            li(Icons.AutoMirrored.Outlined.List, "registrul, cu ${operatiuni(e.registru.operatiuni.size)}"); li(Icons.Outlined.AttachFile, if (doc == 0) "documentele și pozele atașate" else if (doc == 1) "un document atașat" else "${cate(doc, "documente")} și poze atașate")
            if (d.facturare?.gata == true) li(Icons.Outlined.Description, "facturile făcute aici, clienții și produsele") else if (cont && d.facturare == null && !d.cont.previzualizare) li(Icons.Outlined.Description, "facturile făcute aici, dacă ai"); li(Icons.Outlined.Settings, "setările, notificările și legătura cu Oblio"); if (cont) { li(Icons.Outlined.AccountCircle, "contul ${d.cont.stare?.email}"); if (d.cont.stare?.admin != true && (!apple || d.cont.acces)) li(Icons.Outlined.CreditCard, if (apple) "accesul rămas din abonament" else "abonamentul, care se oprește pe loc") } } }
        if (apple && d.cont.stare?.seOpreste == false) item { Atentie(AppStore.STERGERE, AppStore.STERGERE_TITLU) }
        item { Atentie("Descarcă întâi o copie" + if (d.facturare?.gata == true) " și PDF-urile facturilor. Copia nu are documentele atașate." else ". Copia nu are documentele atașate.", "Actele contabile se păstrează mai mulți ani, chiar dacă nu mai folosești aplicația.", null) }
        item { ButonLat("Descarcă o copie", Icons.Outlined.Download) { l.erori.incearca { Export.trimite(c, Export.copie(c, e, d.azi)) } } }
        item { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(inteles, role = Role.Checkbox) { inteles = it }.heightIn(min = 48.dp).padding(4.dp, 6.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Bifa(inteles, rosu = true); T("Am înțeles că nu se mai pot recupera") } }
        item { Nota("Facturile din contul tău Oblio nu sunt atinse.") }
    }
}
