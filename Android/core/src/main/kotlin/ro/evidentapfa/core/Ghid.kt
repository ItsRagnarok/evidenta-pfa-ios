package ro.evidentapfa.core

// Explicațiile din aplicație, aceleași pe Android și în browser.

val Termen.Fel.titlu get() = when (this) {
    Termen.Fel.d212 -> "Declarația unică și plata"; Termen.Fel.inventar -> "Inventar la final de an"; Termen.Fel.evidentaFiscala -> "Registrul de evidență fiscală"
    Termen.Fel.d301 -> "D301, TVA pentru servicii externe"; Termen.Fel.d390 -> "D390, achiziții din UE"; Termen.Fel.d204 -> "D204, împărțirea venitului"
}
val Termen.Fel.scurt get() = when (this) { Termen.Fel.d212 -> "Declarația unică"; Termen.Fel.inventar -> "Inventar"; Termen.Fel.evidentaFiscala -> "Evidență fiscală"; Termen.Fel.d301 -> "D301"; Termen.Fel.d390 -> "D390"; Termen.Fel.d204 -> "D204" }
val Termen.Fel.detaliu get() = when (this) {
    Termen.Fel.d212 -> "Depui în SPV și plătești CAS, CASS și impozitul"; Termen.Fel.inventar -> "Confirmă soldurile și bunurile activității"; Termen.Fel.evidentaFiscala -> "Completat până la Declarația unică"
    Termen.Fel.d301 -> "Ai plătit un furnizor din străinătate"; Termen.Fel.d390 -> "Ai plătit un furnizor din UE"; Termen.Fel.d204 -> "O depune întreprinderea familială sau asocierea"
}

/** Anul de venit la care se referă termenul. */
val Termen.anulVenitului get() = if (fel == Termen.Fel.inventar) data.an else data.an - 1
val Termen.explicatie: String get() {
    val luna = lunaDeclarata.let { (a, l) -> "${Zi.luni[l - 1]} $a" }
    return when (fel) {
        Termen.Fel.inventar -> "Scrii ce are activitatea ta la 31 decembrie: bani, bunuri, facturi neîncasate și neplătite. Semnezi documentul și îl păstrezi. Nu se trimite la ANAF."
        Termen.Fel.evidentaFiscala -> "Un tabel cu totalul veniturilor și al cheltuielilor pe an. Aplicația îl face singură. Îl păstrezi, nu se trimite la ANAF."
        Termen.Fel.d212 -> "Declari cât ai câștigat și plătești impozitul, CAS și CASS. Se depune gratuit, online, din contul tău SPV."
        Termen.Fel.d301 -> "În $luna ai cumpărat servicii de la firme din străinătate. TVA-ul românesc pentru ele îl plătești tu, la ANAF, chiar dacă nu ești plătitor de TVA."
        Termen.Fel.d390 -> "Raportezi firmele din UE de la care ai cumpărat servicii în $luna. Nu plătești nimic pentru ea, merge împreună cu D301."
        Termen.Fel.d204 -> "Declari venitul întreprinderii familiale sau al asocierii și cum se împarte între membri."
}
}
/** Ce are de făcut omul, în ordine. */
fun Termen.pasi(e: Evidenta): List<String> {
    val an = anulVenitului
    return when (fel) {
    Termen.Fel.inventar -> listOf(
        "Pe 31 decembrie sau imediat după, descarcă extrasul de cont al activității și notează soldul.", "Notează banii în numerar ai activității, dacă ai.",
        "Fă lista bunurilor cumpărate pe activitate și încă folosite, de exemplu imprimanta sau telefonul. Bunurile personale nu intră.", "Notează facturile emise și neîncasate, apoi pe cele primite și neplătite.",
        "Completează sumele și fă PDF-ul. Conține decizia, procesul-verbal și Registrul-inventar.", "Printează-l, semnează-l și păstrează-l cu extrasul de cont, cel puțin 5 ani.")
    Termen.Fel.evidentaFiscala -> listOf("Verifică în Registru că ai trecut toate încasările și plățile din $an.", "Fă PDF-ul registrului, înainte să depui Declarația unică.", "Compară totalurile cu Declarația unică. Trebuie să fie aceleași.", "Păstrează-l pe hârtie sau electronic. Îl arăți doar dacă ți-l cere ANAF.")
    Termen.Fel.d212 -> listOfNotNull(
        "Dacă nu ai cont SPV, fă-l pe CNP, pe anaf.ro, la Spațiul Privat Virtual. Nu îl lăsa pe ultima zi.", "Intră în SPV și alege „Depunere declarație unică și alte formulare SPV-PF”.",
        "Alege venituri din activități independente${if (e.profil.regim == Regim.real) ", sistem real" else ", normă de venit"} și copiază valorile din „Valorile pentru formular”.",
        if (ReguliFiscale.pentru(an)?.let { e.salarii(an) >= it.salarii(6) } == true) "La CASS, bifează că ai avut venituri din salarii de cel puțin 6 salarii minime. Altfel ți se cere și completarea până la minim." else null,
        "Compară totalul calculat de formular cu cel din aplicație. Dacă diferă cu mai mult de câțiva lei, nu trimite până nu afli de ce.",
        "Trimite declarația, apoi descarcă recipisa din Mesaje. Declarația e depusă doar dacă recipisa nu are erori.", "Plătește suma până la termen, de exemplu pe ghiseul.ro, cu cardul, și păstrează dovada.")
    Termen.Fel.d301 -> listOf(
        "Ai nevoie de semnătură electronică înregistrată la ANAF. Dacă nu ai, o iei online de la un furnizor autorizat și o înregistrezi la ANAF, o singură dată.",
        "Pentru furnizori din UE îți trebuie codul special de TVA. Îl ceri prin formularul 700, art. 317. Nu te face plătitor de TVA. Pentru furnizori din afara UE folosești CUI-ul.",
        "Descarcă formularul 301 și deschide-l în Adobe Reader, pe calculator. În browser apare o pagină goală.",
        "Completează luna și, la secțiunea 4.1, fiecare factură: numărul, suma în valută, cursul și baza în lei. TVA iese ${Praguri.cotaTVA}%.",
        "Apasă pe validare, semnează PDF-ul și trimite-l prin SPV sau e-guvernare.ro.", "Descarcă recipisa și verifică să nu aibă erori.",
        "Plătește TVA în contul de TVA al administrației tale financiare, nu în contul unic. IBAN-ul e pe anaf.ro, la conturi de trezorerie.")
    Termen.Fel.d390 -> listOf("Depune-o odată cu D301, pentru aceeași lună, pe codul special de TVA.", "Descarcă formularul 390 și deschide-l în Adobe Reader.",
        "Adaugă fiecare furnizor din UE: țara, codul lui de TVA de pe factură și suma în lei, la tipul „S”, servicii cumpărate.", "Validează, semnează și trimite-o prin SPV sau e-guvernare.ro. Păstrează recipisa.")
    Termen.Fel.d204 -> listOf("O depune membrul desemnat, în numele întreprinderii familiale sau al asocierii.", "Trece venitul net pe an și partea fiecărui membru, după acordul de constituire sau contractul de asociere.", "Fiecare membru își declară apoi partea în Declarația unică.", "Pune procentul tău în Setări. Aplicația calculează apoi taxele doar pentru partea ta.")
}
}
val Termen.linkuri: List<LinkGhid> get() = when (fel) {
    Termen.Fel.inventar, Termen.Fel.evidentaFiscala -> emptyList()
    Termen.Fel.d212 -> listOf(CumFac.spv, LinkGhid("Plata pe ghiseul.ro", "https://www.ghiseul.ro"))
    Termen.Fel.d301 -> listOf(CumFac.formular("301"), CumFac.formular("700"), CumFac.spv); Termen.Fel.d390 -> listOf(CumFac.formular("390"), CumFac.spv); Termen.Fel.d204 -> listOf(CumFac.spv)
}
val Termen.nota: String? get() { val an = anulVenitului; return when (fel) {
    Termen.Fel.d301, Termen.Fel.d390 -> "Dacă furnizorul a pus deja TVA pe factură, obligația ta rămâne, după regula generală din ghidul ANAF. Trece-ți codul special în contul de client, ca următoarele facturi să vină fără TVA, și cere-i furnizorului să le corecteze pe cele vechi. Dacă nu acceptă, întreabă ANAF cum procedezi, înainte de termen."
    Termen.Fel.d212 -> "Sumele sunt estimări. Formularul pentru $an se publică la începutul lui ${an + 1} și poate arăta puțin diferit."
    else -> null
} }

/** O situație din viața unei activități independente, explicată: când, ce faci, la ce să fii atent, de unde știm. */
class Subiect(val id: String, val titlu: String, val cand: String, val pasi: List<String>, val atentie: String? = null, val sursa: String, val linkuri: List<LinkGhid> = emptyList(), val doarReal: Boolean = false) {
    fun contine(t: String) = t.isBlank() || (listOf(titlu, cand, atentie.orEmpty()) + pasi).any { t.trim().simplificat in it.simplificat }
}
class LinkGhid(val titlu: String, val adresa: String)
class GrupaGhid(val titlu: String, val subiecte: List<Subiect>)

object CumFac {
    val spv = LinkGhid("Spațiul Privat Virtual (SPV)", "https://spv.anaf.ro")
    fun formular(n: String) = LinkGhid("Formularul $n la ANAF", "https://static.anaf.ro/static/10/Anaf/Declaratii_R/$n.html")

    val grupe = listOf(
        GrupaGhid(titlu = "Zi de zi", subiecte = listOf(
            Subiect(id = "inceput", titlu = "Abia am început", cand = "În primele zile după ce primești certificatul de înregistrare.", pasi = listOf(
                "Fă-ți cont în SPV, pe CNP. De acolo depui Declarația unică și primești mesajele ANAF.",
                "Ia o semnătură electronică și înregistreaz-o la ANAF. Îți trebuie pentru e-Factura și pentru declarațiile pe CUI.",
                "Deschide un cont bancar separat pentru activitate. Legea nu te obligă, dar îți ține registrul curat.",
                "Pornește facturarea din Acasă, Facturile tale: seria, sigla și modelul. Dacă ai deja Oblio, îl poți lega.",
                "Dacă încasezi numerar sau card direct de la persoane fizice, verifică dacă activitatea ta cere casă de marcat.",
                "Fă inventarul de început: banii și bunurile pe care le aduci în activitate."),
                sursa = "ANAF, ghidul pentru activități independente; OMFP 170/2015; OUG 28/1999", linkuri = listOf(spv)),
            Subiect(id = "lunar", titlu = "Ce fac în fiecare lună", cand = "O dată pe lună, în primele zile ale lunii următoare. Durează câteva minute.", pasi = listOf(
                "Importă extrasul bancar al lunii și confirmă categoriile.",
                "Vezi în Facturi cine nu a plătit și confirmă încasările.",
                "Atașează facturile lipsă. Plățile fără factură au un semn portocaliu în Registru.",
                "Dacă ai plătit furnizori din străinătate, depune D301, și D390 pentru cei din UE, până pe 25.",
                "Compară soldul din registru cu extrasul de cont.",
                "Închide luna din Registru, cele trei puncte. După aceea corectezi doar prin stornare."),
                sursa = "OMFP 170/2015, registrul-jurnal de încasări și plăți"),
            Subiect(id = "factura", titlu = "Emit o factură", cand = "Când livrezi sau prestezi, cel târziu pe 15 a lunii următoare. Pentru avansuri, la fel, după încasare.", pasi = listOf(
                "Emite factura cu serie și număr în ordine, fără goluri.",
                "Trece datele tale și ale clientului, ce ai vândut, cantitatea și prețul.",
                "Fiind neplătitor de TVA, nu adaugi TVA. Mulți trec mențiunea „neplătitor de TVA, art. 310 Cod fiscal”.",
                "Trimite-o în e-Factura în 5 zile lucrătoare.",
                "Trece-o ca venit abia când intră banii, nu când o emiți. Din Facturi intră singură în registru."),
                atentie = "Factura neîncasată nu e venit. La 31 decembrie o treci însă în inventar, la „De încasat”.",
                sursa = "Codul fiscal, art. 319 și art. 68"),
            Subiect(id = "efactura", titlu = "Trimit în e-Factura", cand = "În 5 zile lucrătoare de la emitere. Ziua emiterii nu se numără.", pasi = listOf(
                "În factura ta, la e-Factura, iei fișierul pentru ANAF. Intri în SPV cu semnătura electronică, alegi RO e-Factura, Trimitere factură, și îl încarci.",
                "Trimite fiecare factură emisă, către firme și către persoane fizice.",
                "La persoane fizice care nu îți dau CNP-ul, se trec 13 zerouri.",
                "Verifică să apară ca validată. Dacă e respinsă, corecteaz-o și retrimite-o.",
                "Bifează în factură că ai încărcat-o. Pe Acasă vezi mereu ce a rămas de trimis și până când. Facturile din Oblio le trimiți direct din aplicație."),
                atentie = "Obligația e a ta, chiar dacă folosești un program. Pentru întârziere se dau amenzi.",
                sursa = "OUG 120/2021, modificată prin OUG 138/2024 și OUG 89/2025", linkuri = listOf(spv)),
            Subiect(id = "numerar", titlu = "Încasez sau plătesc numerar", cand = "La fiecare încasare sau plată cash.", pasi = listOf(
                "De la o firmă, un PFA sau un cabinet poți încasa cel mult 5.000 lei pe zi.",
                "Unui furnizor îi poți plăti cel mult 5.000 lei pe zi, iar tuturor la un loc cel mult 10.000 lei pe zi.",
                "Restul îl plătești prin bancă sau cu cardul.",
                "Dă chitanță sau bon și trece suma în registru ca „Numerar”."),
                atentie = "Nu împărți o factură mai mare ca să încapă în plafon. E interzis și se amendează. Plafoanele se pot schimba, verifică înainte de o sumă mare.",
                sursa = "Legea 70/2015"),
        )),
        GrupaGhid(titlu = "Cheltuieli", subiecte = listOf(
            Subiect(id = "cheltuieli", titlu = "Ce pot trece la cheltuieli", cand = "La fiecare plată.", pasi = listOf(
                "Trebuie să fie pentru activitate, nu pentru tine.",
                "Trebuie să ai factură sau bon cu CUI-ul tău. Extrasul bancar singur nu ajunge, în afară de comisioane.",
                "Trebuie să fie plătită în anul respectiv.",
                "Adaug-o ca plată și atașează documentul. Aplicația îți spune cât se scade și de ce.",
                "Nu se scad: amenzile, banii luați pentru tine, impozitul și contribuțiile tale."),
                sursa = "Codul fiscal, art. 68", doarReal = true),
            Subiect(id = "mixt", titlu = "Mașină, telefon, chirie folosite și personal", cand = "Când folosești același lucru și în activitate, și acasă.", pasi = listOf(
                "Mașina: se scade jumătate din combustibil, reparații și asigurare.",
                "Pentru 100% trebuie să o folosești doar în activitate și să ții foi de parcurs.",
                "Telefon, internet, utilități, chirie: alege un procent corect pentru muncă și păstrează-l tot anul.",
                "Notează cum ai ales procentul, de exemplu o cameră din patru."),
                sursa = "Codul fiscal, art. 68 alin. (5) și (7)", doarReal = true),
            Subiect(id = "echipament", titlu = "Cumpăr laptop, utilaj, mobilier", cand = "Când plătești un bun pe care îl folosești mai mult de un an.", pasi = listOf(
                "Sub 5.000 lei: îl scazi tot când îl plătești.",
                "De la 5.000 lei: îl scazi treptat, prin amortizare. Alege categoria „Echipament” și numărul de luni.",
                "Durata o iei din catalogul oficial, HG 2139/2004. La calculatoare e de 2 până la 4 ani.",
                "Aplicația calculează singură partea fiecărui an și trece bunul în inventar."),
                sursa = "Codul fiscal, art. 28; OUG 8/2026; HG 2139/2004", doarReal = true),
            Subiect(id = "strain", titlu = "Cumpăr din străinătate", cand = "Declari și plătești până pe 25 a lunii următoare.", pasi = listOf(
                "Furnizor din UE: ceri codul special de TVA prin formularul 700, înainte de prima achiziție. Nu te face plătitor de TVA.",
                "Dai codul furnizorului, ca să primești factura fără TVA.",
                "Depui D301, plătești 21% TVA și depui D390.",
                "Furnizor din afara UE, de exemplu SUA: depui doar D301, pe CUI, și plătești 21% TVA.",
                "În aplicație alege „Furnizor din: UE” sau „Afara UE”. Termenele și sumele apar singure."),
                atentie = "Contează unde e firma de pe factură, nu codul de TVA afișat. Un cod care începe cu EU aparține unei firme din afara UE.",
                sursa = "ANAF, decontul special D301; Codul fiscal, art. 307 și 317", linkuri = listOf(formular("700"), formular("301"), formular("390"))),
        )),
        GrupaGhid(titlu = "O dată pe an", subiecte = listOf(
            Subiect(id = "final", titlu = "La final de an", cand = "Între 31 decembrie și 25 mai.", pasi = listOf(
                "31 decembrie: faci inventarul. Aplicația îți dă documentul de semnat.",
                "Ianuarie: imporți extrasul din decembrie și închizi luna.",
                "Înainte de Declarația unică: faci registrul de evidență fiscală, din Termene.",
                "Până pe 25 mai: depui Declarația unică și plătești.",
                "Exporți registrele în PDF și le păstrezi cu actele anului."),
                sursa = "OMFP 170/2015; OMFP 3254/2017; Codul fiscal, art. 122", doarReal = true),
            Subiect(id = "regim", titlu = "Trec de la normă la sistem real sau invers", cand = "Prin Declarația unică, până pe 25 mai.", pasi = listOf(
                "Compară: la real plătești din câștig, la normă o sumă fixă. Dacă ai cheltuieli mari sau câștigi puțin, realul poate fi mai ieftin.",
                "Alege sistemul în Declarația unică. Opțiunea pentru sistem real ține 2 ani și se prelungește singură.",
                "Ca să revii la normă, bifezi asta în declarație după cei 2 ani.",
                "Dacă ai încasat peste 25.000 euro într-un an, anul următor treci obligatoriu la sistem real.",
                "Schimbă apoi sistemul și în aplicație, din Setări."),
                sursa = "ANAF, ghidul pentru activități independente; Codul fiscal, art. 69"),
        )),
        GrupaGhid(titlu = "Situații speciale", subiecte = listOf(
            Subiect(id = "tva", titlu = "Mă apropii de plafonul de TVA", cand = "Cel târziu în ziua în care facturile din an trec de 395.000 lei.", pasi = listOf(
                "Urmărește „Prag TVA” din Taxe. Aplicația socotește încasările, dar plafonul se calculează după facturile emise. Serviciile medicale scutite de TVA nu intră în el.",
                "În ziua depășirii depui formularul 700 în SPV și ceri înregistrarea în scopuri de TVA.",
                "Factura care trece plafonul se emite deja cu TVA, pe toată suma.",
                "De atunci depui deconturi de TVA. Aplicația nu le face încă, deci îți trebuie un program care le are."),
                atentie = "Dacă întârzii, ANAF te poate înregistra din oficiu și îți calculează TVA de la data depășirii.",
                sursa = "Codul fiscal, art. 310 și 316; OG 22/2025", linkuri = listOf(formular("700"), spv)),
            Subiect(id = "greseala", titlu = "Am greșit ceva", cand = "Imediat ce observi.", pasi = listOf(
                "În registru, luna deschisă: apeși pe operațiune și o corectezi.",
                "În registru, luna închisă: o stornezi și o scrii din nou, corect.",
                "Factură greșită: emiți o factură de stornare și una corectă, apoi le trimiți în e-Factura.",
                "Declarație greșită: depui aceeași declarație din nou, bifând „rectificativă”, cu toate sumele corecte.",
                "Dacă iese mai mult de plată, plătești imediat diferența. Dobânzile cresc cu fiecare zi."),
                sursa = "OMFP 170/2015; Codul de procedură fiscală, art. 105"),
            Subiect(id = "inchid", titlu = "Fac pauză sau închid activitatea", cand = "Înainte să te oprești.", pasi = listOf(
                "Pauză: ceri suspendarea la Registrul Comerțului sau, la profesii liberale, la ordinul tău profesional. Activitatea rămâne înregistrată.",
                "Închidere: încasezi și plătești ce e în curs, apoi verifici în SPV să nu ai datorii.",
                "Faci inventarul de închidere.",
                "Ceri radierea la Registrul Comerțului, fără taxă. La profesii liberale, o ceri la ordinul tău profesional și apoi anunți ANAF.",
                "Depui Declarația unică pentru anul respectiv. Cel mai sigur e în 30 de zile de la radiere, și oricum până pe 25 mai anul următor.",
                "Păstrezi actele și după închidere."),
                atentie = "Banii încasați după închidere, pentru facturi mai vechi, sunt tot venit și se declară.",
                sursa = "ANAF, ghidul pentru activități independente; ONRC; OMFP 170/2015", linkuri = listOf(LinkGhid(titlu = "Registrul Comerțului", adresa = "https://www.onrc.ro"), spv)),
            Subiect(id = "control", titlu = "Ce acte păstrez și dacă vine un control", cand = "Tot timpul. Actele se păstrează 5 ani, socotiți de la 1 iulie a anului următor.", pasi = listOf(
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
