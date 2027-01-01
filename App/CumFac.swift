import SwiftUI
import EvidentaCore

/// O situație din viața unei activități independente, explicată: când, ce faci, la ce să fii atent, de unde știm.
struct Subiect: Identifiable, Hashable {
    let id: String, titlu: String, simbol: String, cand: String, pasi: [String]
    var atentie: String?
    let sursa: String
    var linkuri: [LinkGhid] = []
    /// Formularele ANAF de care e nevoie. Se deschid doar pe calculator, deci pleacă pe email.
    var formulare: [String] = []
    var doarReal = false
    /// Pașii și formularele, ca text de trimis pe calculator.
    var rezumat: String { ([titlu, ""] + pasi.enumerated().map { "\($0 + 1). \($1)" } + [atentie, ""].compactMap { $0 } + formulare.map { "Formularul \($0): \(CumFac.adresaFormular($0))" }).joined(separator: "\n") }
    func contine(_ t: String) -> Bool { t.isEmpty || ([titlu, cand, atentie ?? ""] + pasi).contains { $0.localizedStandardContains(t) } }
}
struct LinkGhid: Hashable { let titlu: String, adresa: String }
struct GrupaGhid: Identifiable { let titlu: String, subiecte: [Subiect]; var id: String { titlu } }

enum CumFac {
    private static let spv = LinkGhid(titlu: "Spațiul Privat Virtual (SPV)", adresa: "https://spv.anaf.ro")

    /// Serverul dă direct PDF-ul de acum al formularului ANAF. Se deschide doar pe calculator, deci adresa pleacă pe email, nu e link în aplicație.
    static func adresaFormular(_ n: String) -> String { "https://tincont.electrofield.ro/api/formular/\(n)" }

    static let grupe: [GrupaGhid] = [
        GrupaGhid(titlu: "Zi de zi", subiecte: [
            Subiect(id: "inceput", titlu: "Abia am început", simbol: "flag", cand: "În primele zile după ce primești certificatul de înregistrare.", pasi: [
                "Fă-ți cont în SPV, pe CNP. De acolo depui Declarația unică și primești mesajele ANAF.",
                "Ia o semnătură electronică și înregistreaz-o la ANAF. Îți trebuie pentru e-Factura și pentru declarațiile pe CUI.",
                "Deschide un cont bancar separat pentru activitate. Legea nu te obligă, dar îți ține registrul curat.",
                "Pornește facturarea din Facturi: seria, sigla și modelul. Dacă ai deja Oblio, îl poți lega.",
                "Dacă încasezi numerar sau card direct de la persoane fizice, verifică dacă activitatea ta cere casă de marcat.",
                "Fă inventarul de început: banii și bunurile pe care le aduci în activitate."],
                sursa: "ANAF, ghidul pentru activități independente; OMFP 170/2015; OUG 28/1999", linkuri: [spv]),
            Subiect(id: "lunar", titlu: "Ce fac în fiecare lună", simbol: "calendar.badge.checkmark", cand: "O dată pe lună, în primele zile ale lunii următoare. Durează câteva minute.", pasi: [
                "Importă extrasul bancar al lunii și confirmă categoriile.",
                "Vezi în Facturi cine nu a plătit și confirmă încasările.",
                "Atașează facturile lipsă. Plățile fără factură au un semn portocaliu în Registru.",
                "Dacă ai plătit furnizori din străinătate, depune D301, și D390 pentru cei din UE, până pe 25.",
                "Compară soldul din registru cu extrasul de cont.",
                "Închide luna din Registru, cele trei puncte. După aceea corectezi prin stornare sau deschizi luna din nou, tot de acolo."],
                sursa: "OMFP 170/2015, registrul-jurnal de încasări și plăți"),
            Subiect(id: "factura", titlu: "Emit o factură", simbol: "doc.text", cand: "Când livrezi sau prestezi, cel târziu pe 15 a lunii următoare. Pentru avansuri, la fel, după încasare.", pasi: [
                "Emite factura cu serie și număr în ordine, fără goluri.",
                "Trece datele tale și ale clientului, ce ai vândut, cantitatea și prețul.",
                "Fiind neplătitor de TVA, nu adaugi TVA. Mulți trec mențiunea „neplătitor de TVA, art. 310 Cod fiscal”.",
                "Trimite-o în e-Factura în 5 zile lucrătoare.",
                "Trece-o ca venit abia când intră banii, nu când o emiți. Din Facturi intră singură în registru."],
                atentie: "Factura neîncasată nu e venit. La 31 decembrie o treci însă în inventar, la „De încasat”.",
                sursa: "Codul fiscal, art. 319 și art. 68"),
            Subiect(id: "efactura", titlu: "Trimit în e-Factura", simbol: "paperplane", cand: "În 5 zile lucrătoare de la emitere. Ziua emiterii nu se numără.", pasi: [
                "În factura ta, la e-Factura, iei fișierul pentru ANAF. Intri în SPV cu semnătura electronică, alegi RO e-Factura, Trimitere factură, și îl încarci.",
                "Trimite fiecare factură emisă, către firme și către persoane fizice.",
                "La persoane fizice care nu îți dau CNP-ul, se trec 13 zerouri.",
                "Verifică să apară ca validată. Dacă e respinsă, corecteaz-o și retrimite-o.",
                "Bifează în factură că ai încărcat-o. Pe Acasă vezi mereu ce a rămas de trimis și până când. Facturile din Oblio le trimiți direct din aplicație."],
                atentie: "Obligația e a ta, chiar dacă folosești un program. Pentru întârziere se dau amenzi.",
                sursa: "OUG 120/2021, modificată prin OUG 138/2024 și OUG 89/2025", linkuri: [spv]),
            Subiect(id: "numerar", titlu: "Încasez sau plătesc numerar", simbol: "banknote", cand: "La fiecare încasare sau plată cash.", pasi: [
                "De la o firmă, un PFA sau un cabinet poți încasa cel mult 5.000 lei pe zi.",
                "Unui furnizor îi poți plăti cel mult 5.000 lei pe zi, iar tuturor la un loc cel mult 10.000 lei pe zi.",
                "Restul îl plătești prin bancă sau cu cardul.",
                "Dă chitanță sau bon și trece suma în registru ca „Numerar”."],
                atentie: "Nu împărți o factură mai mare ca să încapă în plafon. E interzis și se amendează. Plafoanele se pot schimba, verifică înainte de o sumă mare.",
                sursa: "Legea 70/2015"),
        ]),
        GrupaGhid(titlu: "Cheltuieli", subiecte: [
            Subiect(id: "cheltuieli", titlu: "Ce pot trece la cheltuieli", simbol: "cart", cand: "La fiecare plată.", pasi: [
                "Trebuie să fie pentru activitate, nu pentru tine.",
                "Trebuie să ai factură sau bon cu CUI-ul tău. Extrasul bancar singur nu ajunge, în afară de comisioane.",
                "Trebuie să fie plătită în anul respectiv.",
                "Adaug-o ca plată și atașează documentul. Aplicația îți spune cât se scade și de ce.",
                "Nu se scad: amenzile, banii luați pentru tine, impozitul și contribuțiile tale."],
                sursa: "Codul fiscal, art. 68", doarReal: true),
            Subiect(id: "mixt", titlu: "Mașină, telefon, chirie folosite și personal", simbol: "car", cand: "Când folosești același lucru și în activitate, și acasă.", pasi: [
                "Mașina: se scade jumătate din combustibil, reparații și asigurare.",
                "Pentru 100% trebuie să o folosești doar în activitate și să ții foi de parcurs.",
                "Telefon, internet, utilități, chirie: alege un procent corect pentru muncă și păstrează-l tot anul.",
                "Notează cum ai ales procentul, de exemplu o cameră din patru."],
                sursa: "Codul fiscal, art. 68 alin. (5) și (7)", doarReal: true),
            Subiect(id: "echipament", titlu: "Cumpăr laptop, utilaj, mobilier", simbol: "desktopcomputer", cand: "Când plătești un bun pe care îl folosești mai mult de un an.", pasi: [
                "Sub 5.000 lei: îl scazi tot când îl plătești.",
                "De la 5.000 lei: îl scazi treptat, prin amortizare. Alege categoria „Echipament” și numărul de luni.",
                "Durata o iei din catalogul oficial, HG 2139/2004. La calculatoare e de 2 până la 4 ani.",
                "Aplicația calculează singură partea fiecărui an și trece bunul în inventar."],
                sursa: "Codul fiscal, art. 28; OUG 8/2026; HG 2139/2004", doarReal: true),
            Subiect(id: "strain", titlu: "Cumpăr din străinătate", simbol: "globe.europe.africa", cand: "La servicii și abonamente. Declari și plătești până pe 25 a lunii următoare.", pasi: [
                "Furnizor din UE: cere codul special de TVA cu formularul 700, înainte să cumperi. Ai cumpărat deja? Depui D301 și fără el.",
                "Dai codul furnizorului, ca să primești factura fără TVA.",
                "Depui D301, plătești 21% TVA și depui D390.",
                "Furnizor din afara UE, de exemplu SUA: depui doar D301, pe CUI, și plătești 21% TVA.",
                "În aplicație alege „Furnizor din: UE” sau „Afara UE”. Termenele și sumele apar singure. La produse regula e alta, deci nu apar."],
                atentie: "Contează unde e firma de pe factură, nu codul de TVA afișat. Un cod care începe cu EU aparține unei firme din afara UE.",
                sursa: "ANAF, formularul D301; Codul fiscal, art. 307 și 317", formulare: ["700", "301", "390"]),
        ]),
        GrupaGhid(titlu: "O dată pe an", subiecte: [
            Subiect(id: "final", titlu: "La final de an", simbol: "archivebox", cand: "Între 31 decembrie și 25 mai.", pasi: [
                "31 decembrie: faci inventarul. Aplicația îți dă documentul de semnat.",
                "Ianuarie: imporți extrasul din decembrie și închizi luna.",
                "Înainte de Declarația unică: faci registrul de evidență fiscală, din Termene.",
                "Până pe 25 mai: depui Declarația unică și plătești.",
                "Exporți registrele în PDF și le păstrezi cu actele anului."],
                sursa: "OMFP 170/2015; OMFP 3254/2017; Codul fiscal, art. 122", doarReal: true),
            Subiect(id: "regim", titlu: "Trec de la normă la sistem real sau invers", simbol: "arrow.left.arrow.right", cand: "Prin Declarația unică, până pe 25 mai.", pasi: [
                "Compară: la real plătești din câștig, la normă o sumă fixă. Dacă ai cheltuieli mari sau câștigi puțin, realul poate fi mai ieftin.",
                "Alege sistemul în Declarația unică. Opțiunea pentru sistem real ține 2 ani și se prelungește singură.",
                "Ca să revii la normă, bifezi asta în declarație după cei 2 ani.",
                "Dacă ai încasat peste 25.000 euro într-un an, anul următor treci obligatoriu la sistem real.",
                "Schimbă apoi sistemul și în aplicație, din Setări, și alege din ce an. Anii dinainte rămân cum erau."],
                sursa: "ANAF, ghidul pentru activități independente; Codul fiscal, art. 69"),
        ]),
        GrupaGhid(titlu: "Situații speciale", subiecte: [
            Subiect(id: "tva", titlu: "Mă apropii de plafonul de TVA", simbol: "gauge.with.needle", cand: "Cel târziu în ziua în care facturile din an trec de 395.000 lei.", pasi: [
                "Urmărește „Prag TVA” din Taxe. Aplicația socotește încasările, dar plafonul se calculează după facturile emise. Serviciile medicale scutite de TVA nu intră în el.",
                "În ziua depășirii depui formularul 700 în SPV și ceri înregistrarea în scopuri de TVA.",
                "Factura care trece plafonul se emite deja cu TVA, pe toată suma.",
                "De atunci depui deconturi de TVA. Aplicația nu le face încă, deci îți trebuie un program care le are."],
                atentie: "Dacă întârzii, ANAF te poate înregistra din oficiu și îți calculează TVA de la data depășirii.",
                sursa: "Codul fiscal, art. 310 și 316; OG 22/2025", linkuri: [spv], formulare: ["700"]),
            Subiect(id: "greseala", titlu: "Am greșit ceva", simbol: "arrow.uturn.backward", cand: "Imediat ce observi.", pasi: [
                "În registru, luna deschisă: apeși pe operațiune și o corectezi.",
                "În registru, luna închisă: o stornezi și o scrii din nou, corect, sau deschizi luna din nou, de la Acțiuni.",
                "Factură greșită: emiți o factură de stornare și una corectă, apoi le trimiți în e-Factura.",
                "Declarație greșită: depui aceeași declarație din nou, bifând „rectificativă”, cu toate sumele corecte.",
                "Dacă iese mai mult de plată, plătești imediat diferența. Dobânzile cresc cu fiecare zi."],
                sursa: "OMFP 170/2015; Codul de procedură fiscală, art. 105"),
            Subiect(id: "inchid", titlu: "Fac pauză sau închid activitatea", simbol: "pause.circle", cand: "Înainte să te oprești.", pasi: [
                "Pauză: ceri suspendarea la Registrul Comerțului sau, la profesii liberale, la ordinul tău profesional. Activitatea rămâne înregistrată.",
                "Închidere: încasezi și plătești ce e în curs, apoi verifici în SPV să nu ai datorii.",
                "Faci inventarul de închidere.",
                "Ceri radierea la Registrul Comerțului, fără taxă. La profesii liberale, o ceri la ordinul tău profesional și apoi anunți ANAF.",
                "Depui Declarația unică pentru anul respectiv. Cel mai sigur e în 30 de zile de la radiere, și oricum până pe 25 mai anul următor.",
                "Păstrezi actele și după închidere."],
                atentie: "Banii încasați după închidere, pentru facturi mai vechi, sunt tot venit și se declară.",
                sursa: "ANAF, ghidul pentru activități independente; ONRC; OMFP 170/2015", linkuri: [LinkGhid(titlu: "Registrul Comerțului", adresa: "https://www.onrc.ro"), spv]),
            Subiect(id: "control", titlu: "Ce acte păstrez și dacă vine un control", simbol: "folder", cand: "Tot timpul. Actele se păstrează 5 ani, socotiți de la 1 iulie a anului următor.", pasi: [
                "Facturile emise și primite, bonurile, chitanțele, extrasele și contractele.",
                "Registrul de încasări și plăți, registrul-inventar și registrul de evidență fiscală.",
                "Declarațiile depuse și recipisele lor.",
                "La control: deschizi luna cerută, trimiți registrul în PDF și documentul atașat fiecărei plăți.",
                "Citește ce scrie în procesul-verbal înainte să semnezi. Poți trece observațiile tale."],
                sursa: "OMFP 170/2015; OMF 1447/2023"),
        ]),
    ]
    static func subiect(_ id: String) -> Subiect? { grupe.flatMap(\.subiecte).first { $0.id == id } }
}

struct CumFacView: View {
    @Environment(\.depozit) private var depozit
    @State private var cauta = ""
    var body: some View {
        let real = depozit.evidenta?.regim(an: depozit.azi.an) != .norma
        let g = CumFac.grupe.map { GrupaGhid(titlu: $0.titlu, subiecte: $0.subiecte.filter { (real || !$0.doarReal) && $0.contine(cauta) }) }.filter { !$0.subiecte.isEmpty }
        List {
            ForEach(g) { x in
                Section(x.titlu) { ForEach(x.subiecte) { s in NavigationLink { SubiectView(subiect: s) } label: { Rand(s.titlu, simbol: s.simbol) } } }.listRowBackground(Color.card)
            }
        }
        .fondulListei()
        .overlay { if g.isEmpty { ContentUnavailableView("Nimic găsit", systemImage: "magnifyingglass", description: Text("Încearcă alt cuvânt, de exemplu factură sau TVA.")) } }
        .searchable(text: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Caută, de exemplu factură")
        .navigationTitle("Cum fac?").navigationBarTitleDisplayMode(.inline)
    }
}

struct SubiectView: View {
    let subiect: Subiect
    @Environment(\.drum) private var drum
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Patrat(simbol: subiect.simbol, nuanta: .plin, latura: 58)
                VStack(alignment: .leading, spacing: 6) {
                    Text(subiect.titlu).font(.title.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                    Text(subiect.cand).foregroundStyle(Color.stins)
                }
                PasiView(pasi: subiect.pasi)
                if let a = subiect.atentie {
                    HStack(alignment: .top, spacing: 13) { Image(systemName: "exclamationmark.triangle.fill").accessibilityHidden(true); Text(a) }
                        .foregroundStyle(Color.atentie).padding(18).frame(maxWidth: .infinity, alignment: .leading).background(Color.atentiePal, in: .rect(cornerRadius: 18)).accessibilityElement(children: .combine)
                }
                ForEach(subiect.linkuri, id: \.self) { l in Link(destination: URL(string: l.adresa)!) { Label(l.titlu, systemImage: "arrow.up.right.square") }.buttonStyle(StilButon(.contur)) }
                if !subiect.formulare.isEmpty { ShareLink(item: subiect.rezumat, subject: Text(subiect.titlu)) { Label("Trimite-mi pe email", systemImage: "paperplane") }.buttonStyle(StilButon(.contur)).accessibilityIdentifier("trimite-email") }
                Avertisment("Sursa: \(subiect.sursa).")
            }.padding(20)
        }
        .background(Color.fond).navigationTitle(subiect.titlu).navigationBarTitleDisplayMode(.inline)
        .modifier(ActiuneSubiect(actiune: actiune))
    }
    /// Butonul de jos duce unde se face lucrul explicat.
    private var actiune: ActiuneSubiect.Actiune? {
        switch subiect.id {
        case "efactura": .init(titlu: "Vezi facturile netrimise", simbol: "doc.text") { abonament.cuAcces { drum.facturi(.emise, .netrimise) } }
        case "factura": .init(titlu: "Vezi facturile", simbol: "doc.text") { abonament.cuAcces { drum.facturi(.emise) } }
        case "lunar": .init(titlu: "Deschide registrul", simbol: "list.bullet") { drum.mergi(.registru) }
        case "cheltuieli", "mixt", "echipament", "numerar": .init(titlu: "Adaugă o plată", simbol: "plus") { drum.apoi { drum.foaie = .adauga(plata: true, foto: false) } }
        default: nil
        }
    }
}
private struct ActiuneSubiect: ViewModifier {
    struct Actiune { let titlu: String, simbol: String, fa: () -> Void }
    let actiune: Actiune?
    func body(content: Content) -> some View {
        if let a = actiune { content.baraJos { ButonPlin(a.titlu, a.simbol, a.fa) } } else { content }
    }
}

struct PasiView: View {
    let pasi: [String]
    var body: some View {
        ForEach(Array(pasi.enumerated()), id: \.offset) { i, p in
            HStack(alignment: .firstTextBaseline, spacing: 14) {
                Text(String(i + 1)).font(.title3.weight(.heavy)).foregroundStyle(Color.accent).frame(minWidth: 20, alignment: .leading)
                Text(p).foregroundStyle(Color.scris)
            }.accessibilityElement(children: .combine)
        }
    }
}

/// Ce are de făcut utilizatorul acum, dedus din datele lui.
struct DeFacut: View {
    let evidenta: Evidenta
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.drum) private var drum
    @State private var operatiune: IdOperatiune?
    @State private var verifica = false

    var body: some View {
        let e = evidenta, azi = depozit.azi, fara = depozit.faraFactura, gresite = depozit.deVerificat
        let luna = azi.zi >= 5 ? e.lunaDeInchis(azi: azi) : nil
        let brut = e.situatie(an: azi.an).venitBrut, tva = brut >= Praguri.tva.procent(80)
        let inventar = depozit.termene.first { $0.fel == .inventar && $0.data < azi && !e.esteGata($0) }
        let trecut = depozit.termene.contains { $0.data < azi && !e.esteGata($0) }
        let cate = [inventar != nil, !depozit.netrimise.isEmpty, tva, gresite > 0, !fara.isEmpty, luna != nil].filter { $0 }.count
        Cartela {
            TitluCartela("De făcut") { if cate > 0 { Chip(String(cate)) } }
            if cate == 0 { Text(trecut ? "Ai un termen trecut. Îl vezi mai jos, la Urmează." : "Nimic acum. Totul e la zi.").foregroundStyle(Color.stins).randCartela() }
            if let f = depozit.netrimise.first { netrimise(f, azi) }
            if tva, let s = CumFac.subiect("tva") {
                NavigationLink { SubiectView(subiect: s) } label: { desen(brut >= Praguri.tva ? "Ai trecut de plafonul de TVA" : "Te apropii de plafonul de TVA", "\(brut.lei) din \(Praguri.tva.lei) lei", s.simbol, brut >= Praguri.tva) }.buttonStyle(.plain).accessibilityIdentifier("defacut-tva")
            }
            if gresite > 0 {
                Button { verifica = true } label: { desen("De verificat în registru", numarat(gresite, "Un lucru de văzut", "lucruri de văzut"), "checklist", false) }.buttonStyle(.plain).accessibilityIdentifier("defacut-verificare")
            }
            if let o = fara.first { faraFactura(o, fara.count) }
            if let t = inventar {
                NavigationLink { GhidTermen(termen: t) } label: { desen("Fă inventarul pe \(t.data.an)", "Cu extrasul din 31 decembrie. Îl păstrezi, nu se trimite.", "archivebox", false) }.buttonStyle(.plain).accessibilityIdentifier("defacut-inventar")
            }
            if let luna {
                Button { drum.registru(luna.an, luna.luna) } label: { desen("Închide luna \(Zi.luni[luna.luna - 1]) \(luna.an)", "După ce ai verificat-o", "lock", false) }.buttonStyle(.plain).accessibilityIdentifier("defacut-lunar")
            }
        }
        .sheet(item: $operatiune) { OperatiuneView(id: $0.id) }
        // Nu e legat de rând: după ultima reparație rândul dispare, iar ecranul rămâne.
        .navigationDestination(isPresented: $verifica) { VerificareView() }
    }
    /// O singură factură se deschide direct; mai multe, în lista celor netrimise.
    @ViewBuilder private func netrimise(_ f: FacturaNetrimisa, _ azi: Zi) -> some View {
        let n = depozit.netrimise.count, urgent = f.termen.numar - azi.numar <= 2
        let cand = f.termen < azi ? "Termenul a trecut pe \(f.termen.zi) \(f.termen.numeLuna)" : "Până pe \(f.termen.zi) \(f.termen.numeLuna)"
        if n == 1 { NavigationLink { FacturaDeschisa(id: f.id) } label: { desen("Trimite \(f.document) în SPV", cand, "paperplane", urgent) }.buttonStyle(.plain).accessibilityIdentifier("defacut-efactura") }
        else { Button { abonament.cuAcces { drum.facturi(.emise, .netrimise) } } label: { desen("Trimite \(numarat(n, "o factură", "facturi")) în SPV", cand, "paperplane", urgent) }.buttonStyle(.plain).accessibilityIdentifier("defacut-efactura") }
    }
    private func faraFactura(_ o: Operatiune, _ n: Int) -> some View {
        Button { if n == 1 { operatiune = IdOperatiune(id: o.id) } else { abonament.cuAcces { drum.facturi(.plati) } } } label: {
            desen(n == 1 ? "O plată fără factură" : "Plăți fără factură: \(n)", n == 1 ? "\(o.explicatie), \(o.suma.text) lei" : evidenta.regim(an: o.data.an) == .norma ? "Pune facturile, ca să poți dovedi plățile" : "Fără factură nu sunt cheltuieli", "doc.badge.plus", false)
        }.buttonStyle(.plain).accessibilityIdentifier("defacut-cheltuieli")
    }
    private func desen(_ t: String, _ d: String, _ s: String, _ urgent: Bool) -> some View { Rand(t, d, simbol: s, nuanta: urgent ? .urgent : .pal, sageata: true).randCartela() }
}
