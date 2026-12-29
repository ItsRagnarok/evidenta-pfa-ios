package ro.evidentapfa.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import ro.evidentapfa.core.simplificat

/** O situație din viața unui PFA, II sau IF, explicată: când, ce faci, la ce să fii atent, de unde știm. */
class Subiect(val id: String, val titlu: String, val simbol: ImageVector, val cand: String, val pasi: List<String>, val atentie: String? = null, val sursa: String, val linkuri: List<LinkGhid> = emptyList(), val doarReal: Boolean = false) {
    fun contine(t: String) = t.isBlank() || (listOf(titlu, cand, atentie.orEmpty()) + pasi).any { t.trim().simplificat in it.simplificat }
}
class LinkGhid(val titlu: String, val adresa: String)
class GrupaGhid(val titlu: String, val subiecte: List<Subiect>)

object CumFac {
    val spv = LinkGhid("Spațiul Privat Virtual (SPV)", "https://spv.anaf.ro")
    fun formular(n: String) = LinkGhid("Formularul $n la ANAF", "https://static.anaf.ro/static/10/Anaf/Declaratii_R/$n.html")

    val grupe = listOf(
        GrupaGhid(titlu = "Zi de zi", subiecte = listOf(
            Subiect(id = "inceput", titlu = "Abia am început", simbol = Icons.Outlined.Flag, cand = "În primele zile după ce primești certificatul de înregistrare.", pasi = listOf(
                "Fă-ți cont în SPV, pe CNP. De acolo depui Declarația unică și primești mesajele ANAF.",
                "Ia o semnătură electronică și înregistreaz-o la ANAF. Îți trebuie pentru e-Factura și pentru declarațiile pe CUI.",
                "Deschide un cont bancar separat pentru activitate. Legea nu te obligă, dar îți ține registrul curat.",
                "Alege un program de facturare, de exemplu Oblio, și leagă-l la SPV pentru e-Factura.",
                "Dacă încasezi numerar sau card direct de la persoane fizice, verifică dacă activitatea ta cere casă de marcat.",
                "Fă inventarul de început: banii și bunurile pe care le aduci în activitate."),
                sursa = "ANAF, ghidul pentru activități independente; OMFP 170/2015; OUG 28/1999", linkuri = listOf(spv)),
            Subiect(id = "lunar", titlu = "Ce fac în fiecare lună", simbol = Icons.Outlined.EventAvailable, cand = "O dată pe lună, în primele zile ale lunii următoare. Durează câteva minute.", pasi = listOf(
                "Importă extrasul bancar al lunii și confirmă categoriile.",
                "Confirmă încasările din Oblio.",
                "Atașează facturile lipsă. Plățile fără factură au un semn portocaliu în Registru.",
                "Dacă ai plătit furnizori din străinătate, depune D301, și D390 pentru cei din UE, până pe 25.",
                "Compară soldul din registru cu extrasul de cont.",
                "Închide luna din Registru, cele trei puncte. După aceea corectezi doar prin stornare."),
                sursa = "OMFP 170/2015, registrul-jurnal de încasări și plăți"),
            Subiect(id = "factura", titlu = "Emit o factură", simbol = Icons.Outlined.Description, cand = "Când livrezi sau prestezi, cel târziu pe 15 a lunii următoare. Pentru avansuri, la fel, după încasare.", pasi = listOf(
                "Emite factura cu serie și număr în ordine, fără goluri.",
                "Trece datele tale și ale clientului, ce ai vândut, cantitatea și prețul.",
                "Fiind neplătitor de TVA, nu adaugi TVA. Mulți trec mențiunea „neplătitor de TVA, art. 310 Cod fiscal”.",
                "Trimite-o în e-Factura în 5 zile lucrătoare.",
                "Trece-o ca venit abia când intră banii, nu când o emiți. Din Oblio vine singură."),
                atentie = "Factura neîncasată nu e venit. La 31 decembrie o treci însă în inventar, la „De încasat”.",
                sursa = "Codul fiscal, art. 319 și art. 68"),
            Subiect(id = "efactura", titlu = "Trimit în e-Factura", simbol = Icons.AutoMirrored.Outlined.Send, cand = "În 5 zile lucrătoare de la emitere. Ziua emiterii nu se numără.", pasi = listOf(
                "Leagă programul de facturare la SPV, cu semnătura electronică. O faci o singură dată.",
                "Trimite fiecare factură emisă, către firme și către persoane fizice.",
                "La persoane fizice care nu îți dau CNP-ul, se trec 13 zerouri.",
                "Verifică să apară ca validată. Dacă e respinsă, corecteaz-o și retrimite-o.",
                "Dacă ești conectat la Oblio, aplicația îți arată pe Acasă facturile netrimise și termenul lor."),
                atentie = "Obligația e a ta, chiar dacă folosești un program. Pentru întârziere se dau amenzi.",
                sursa = "OUG 120/2021, modificată prin OUG 138/2024 și OUG 89/2025", linkuri = listOf(spv)),
            Subiect(id = "numerar", titlu = "Încasez sau plătesc numerar", simbol = Icons.Outlined.Payments, cand = "La fiecare încasare sau plată cash.", pasi = listOf(
                "De la o firmă sau de la alt PFA poți încasa cel mult 5.000 lei pe zi.",
                "Unui furnizor îi poți plăti cel mult 5.000 lei pe zi, iar tuturor la un loc cel mult 10.000 lei pe zi.",
                "Restul îl plătești prin bancă sau cu cardul.",
                "Dă chitanță sau bon și trece suma în registru ca „Numerar”."),
                atentie = "Nu împărți o factură mai mare ca să încapă în plafon. E interzis și se amendează. Plafoanele se pot schimba, verifică înainte de o sumă mare.",
                sursa = "Legea 70/2015"),
        )),
        GrupaGhid(titlu = "Cheltuieli", subiecte = listOf(
            Subiect(id = "cheltuieli", titlu = "Ce pot trece la cheltuieli", simbol = Icons.Outlined.ShoppingCart, cand = "La fiecare plată.", pasi = listOf(
                "Trebuie să fie pentru activitate, nu pentru tine.",
                "Trebuie să ai factură sau bon cu CUI-ul tău. Extrasul bancar singur nu ajunge, în afară de comisioane.",
                "Trebuie să fie plătită în anul respectiv.",
                "Adaug-o ca plată și atașează documentul. Aplicația îți spune cât se scade și de ce.",
                "Nu se scad: amenzile, banii luați pentru tine, impozitul și contribuțiile tale."),
                sursa = "Codul fiscal, art. 68", doarReal = true),
            Subiect(id = "mixt", titlu = "Mașină, telefon, chirie folosite și personal", simbol = Icons.Outlined.DirectionsCar, cand = "Când folosești același lucru și în activitate, și acasă.", pasi = listOf(
                "Mașina: se scade jumătate din combustibil, reparații și asigurare.",
                "Pentru 100% trebuie să o folosești doar în activitate și să ții foi de parcurs.",
                "Telefon, internet, utilități, chirie: alege un procent corect pentru muncă și păstrează-l tot anul.",
                "Notează cum ai ales procentul, de exemplu o cameră din patru."),
                sursa = "Codul fiscal, art. 68 alin. (5) și (7)", doarReal = true),
            Subiect(id = "echipament", titlu = "Cumpăr laptop, utilaj, mobilier", simbol = Icons.Outlined.Computer, cand = "Când plătești un bun pe care îl folosești mai mult de un an.", pasi = listOf(
                "Sub 5.000 lei: îl scazi tot când îl plătești.",
                "De la 5.000 lei: îl scazi treptat, prin amortizare. Alege categoria „Echipament” și numărul de luni.",
                "Durata o iei din catalogul oficial, HG 2139/2004. La calculatoare e de 2 până la 4 ani.",
                "Aplicația calculează singură partea fiecărui an și trece bunul în inventar."),
                sursa = "Codul fiscal, art. 28; OUG 8/2026; HG 2139/2004", doarReal = true),
            Subiect(id = "strain", titlu = "Cumpăr din străinătate", simbol = Icons.Outlined.Public, cand = "Declari și plătești până pe 25 a lunii următoare.", pasi = listOf(
                "Furnizor din UE: ceri codul special de TVA prin formularul 700, înainte de prima achiziție. Nu te face plătitor de TVA.",
                "Dai codul furnizorului, ca să primești factura fără TVA.",
                "Depui D301, plătești 21% TVA și depui D390.",
                "Furnizor din afara UE, de exemplu SUA: depui doar D301, pe CUI, și plătești 21% TVA.",
                "În aplicație alege „Furnizor din: UE” sau „Afara UE”. Termenele și sumele apar singure."),
                atentie = "Contează unde e firma de pe factură, nu codul de TVA afișat. Un cod care începe cu EU aparține unei firme din afara UE.",
                sursa = "ANAF, decontul special D301; Codul fiscal, art. 307 și 317", linkuri = listOf(formular("700"), formular("301"), formular("390"))),
        )),
        GrupaGhid(titlu = "O dată pe an", subiecte = listOf(
            Subiect(id = "final", titlu = "La final de an", simbol = Icons.Outlined.Inventory2, cand = "Între 31 decembrie și 25 mai.", pasi = listOf(
                "31 decembrie: faci inventarul. Aplicația îți dă documentul de semnat.",
                "Ianuarie: imporți extrasul din decembrie și închizi luna.",
                "Înainte de Declarația unică: faci registrul de evidență fiscală, din Termene.",
                "Până pe 25 mai: depui Declarația unică și plătești.",
                "Exporți registrele în PDF și le păstrezi cu actele anului."),
                sursa = "OMFP 170/2015; OMFP 3254/2017; Codul fiscal, art. 122", doarReal = true),
            Subiect(id = "regim", titlu = "Trec de la normă la sistem real sau invers", simbol = Icons.Outlined.SwapHoriz, cand = "Prin Declarația unică, până pe 25 mai.", pasi = listOf(
                "Compară: la real plătești din câștig, la normă o sumă fixă. Dacă ai cheltuieli mari sau câștigi puțin, realul poate fi mai ieftin.",
                "Alege sistemul în Declarația unică. Opțiunea pentru sistem real ține 2 ani și se prelungește singură.",
                "Ca să revii la normă, bifezi asta în declarație după cei 2 ani.",
                "Dacă ai încasat peste 25.000 euro într-un an, anul următor treci obligatoriu la sistem real.",
                "Schimbă apoi sistemul și în aplicație, din Setări."),
                sursa = "ANAF, ghidul pentru activități independente; Codul fiscal, art. 69"),
        )),
        GrupaGhid(titlu = "Situații speciale", subiecte = listOf(
            Subiect(id = "tva", titlu = "Mă apropii de plafonul de TVA", simbol = Icons.Outlined.Speed, cand = "Cel târziu în ziua în care facturile din an trec de 395.000 lei.", pasi = listOf(
                "Urmărește „Prag TVA” din Taxe. Aplicația socotește încasările, dar plafonul se calculează după facturile emise.",
                "În ziua depășirii depui formularul 700 în SPV și ceri înregistrarea în scopuri de TVA.",
                "Factura care trece plafonul se emite deja cu TVA, pe toată suma.",
                "De atunci depui deconturi de TVA. Aplicația nu le face încă, deci îți trebuie un program care le are."),
                atentie = "Dacă întârzii, ANAF te poate înregistra din oficiu și îți calculează TVA de la data depășirii.",
                sursa = "Codul fiscal, art. 310 și 316; OG 22/2025", linkuri = listOf(formular("700"), spv)),
            Subiect(id = "greseala", titlu = "Am greșit ceva", simbol = Icons.AutoMirrored.Outlined.Undo, cand = "Imediat ce observi.", pasi = listOf(
                "În registru, luna deschisă: apeși pe operațiune și o corectezi.",
                "În registru, luna închisă: o stornezi și o scrii din nou, corect.",
                "Factură greșită: emiți o factură de stornare și una corectă, apoi le trimiți în e-Factura.",
                "Declarație greșită: depui aceeași declarație din nou, bifând „rectificativă”, cu toate sumele corecte.",
                "Dacă iese mai mult de plată, plătești imediat diferența. Dobânzile cresc cu fiecare zi."),
                sursa = "OMFP 170/2015; Codul de procedură fiscală, art. 105"),
            Subiect(id = "inchid", titlu = "Fac pauză sau închid activitatea", simbol = Icons.Outlined.PauseCircle, cand = "Înainte să te oprești.", pasi = listOf(
                "Pauză: ceri suspendarea la Registrul Comerțului. PFA-ul rămâne înregistrat.",
                "Închidere: încasezi și plătești ce e în curs, apoi verifici în SPV să nu ai datorii.",
                "Faci inventarul de închidere.",
                "Ceri radierea la Registrul Comerțului. Nu se plătește taxă.",
                "Depui Declarația unică pentru anul respectiv. Cel mai sigur e în 30 de zile de la radiere, și oricum până pe 25 mai anul următor.",
                "Păstrezi actele și după închidere."),
                atentie = "Banii încasați după închidere, pentru facturi mai vechi, sunt tot venit și se declară.",
                sursa = "ANAF, ghidul pentru activități independente; ONRC; OMFP 170/2015", linkuri = listOf(LinkGhid(titlu = "Registrul Comerțului", adresa = "https://www.onrc.ro"), spv)),
            Subiect(id = "control", titlu = "Ce acte păstrez și dacă vine un control", simbol = Icons.Outlined.Folder, cand = "Tot timpul. Actele se păstrează 5 ani, socotiți de la 1 iulie a anului următor.", pasi = listOf(
                "Facturile emise și primite, bonurile, chitanțele, extrasele și contractele.",
                "Registrul de încasări și plăți, registrul-inventar și registrul de evidență fiscală.",
                "Declarațiile depuse și recipisele lor.",
                "La control: deschizi luna cerută, trimiți registrul în PDF și documentul atașat fiecărei plăți.",
                "Citește ce scrie în procesul-verbal înainte să semnezi. Poți trece observațiile tale."),
                sursa = "OMFP 170/2015; OMF 1447/2023"),
        )),
    )
    fun subiect(id: String) = grupe.flatMap { it.subiecte }.firstOrNull { it.id == id }
}
