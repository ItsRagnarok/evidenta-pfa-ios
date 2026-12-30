import SwiftUI
import EvidentaCore

/// O situație din viața unei activități independente, explicată: când, ce faci, la ce să fii atent, de unde știm.
struct Subiect: Identifiable, Hashable {
    let id: String, titlu: String, simbol: String, cand: String, pasi: [String]
    var atentie: String?
    let sursa: String
    var linkuri: [LinkGhid] = []
    var doarReal = false
    func contine(_ t: String) -> Bool { t.isEmpty || ([titlu, cand, atentie ?? ""] + pasi).contains { $0.localizedStandardContains(t) } }
}
struct LinkGhid: Hashable { let titlu: String, adresa: String }
struct GrupaGhid: Identifiable { let titlu: String, subiecte: [Subiect]; var id: String { titlu } }

enum CumFac {
    private static let spv = LinkGhid(titlu: "Spațiul Privat Virtual (SPV)", adresa: "https://spv.anaf.ro")
    private static func formular(_ n: String) -> LinkGhid { LinkGhid(titlu: "Formularul \(n) la ANAF", adresa: "https://static.anaf.ro/static/10/Anaf/Declaratii_R/\(n).html") }

    static let grupe: [GrupaGhid] = [
        GrupaGhid(titlu: "Zi de zi", subiecte: [
            Subiect(id: "inceput", titlu: "Abia am început", simbol: "flag", cand: "În primele zile după ce primești certificatul de înregistrare.", pasi: [
                "Fă-ți cont în SPV, pe CNP. De acolo depui Declarația unică și primești mesajele ANAF.",
                "Ia o semnătură electronică și înregistreaz-o la ANAF. Îți trebuie pentru e-Factura și pentru declarațiile pe CUI.",
                "Deschide un cont bancar separat pentru activitate. Legea nu te obligă, dar îți ține registrul curat.",
                "Pornește facturarea din Acasă, Facturile tale: seria, sigla și modelul. Dacă ai deja Oblio, îl poți lega.",
                "Dacă încasezi numerar sau card direct de la persoane fizice, verifică dacă activitatea ta cere casă de marcat.",
                "Fă inventarul de început: banii și bunurile pe care le aduci în activitate."],
                sursa: "ANAF, ghidul pentru activități independente; OMFP 170/2015; OUG 28/1999", linkuri: [spv]),
            Subiect(id: "lunar", titlu: "Ce fac în fiecare lună", simbol: "calendar.badge.checkmark", cand: "O dată pe lună, în primele zile ale lunii următoare. Durează câteva minute.", pasi: [
                "Importă extrasul bancar al lunii și confirmă categoriile.",
                "Vezi în Facturi cine nu a plătit și confirmă încasările.",
                "Atașează facturile lipsă. Plățile fără factură au un semn portocaliu în Registru.",
                "Dacă ai plătit furnizori din străinătate, depune D301, și D390 pentru cei din UE, până pe 25.",
                "Compară soldul din registru cu extrasul de cont.",
                "Închide luna din Registru, cele trei puncte. După aceea corectezi doar prin stornare."],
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
            Subiect(id: "strain", titlu: "Cumpăr din străinătate", simbol: "globe.europe.africa", cand: "Declari și plătești până pe 25 a lunii următoare.", pasi: [
                "Furnizor din UE: ceri codul special de TVA prin formularul 700, înainte de prima achiziție. Nu te face plătitor de TVA.",
                "Dai codul furnizorului, ca să primești factura fără TVA.",
                "Depui D301, plătești 21% TVA și depui D390.",
                "Furnizor din afara UE, de exemplu SUA: depui doar D301, pe CUI, și plătești 21% TVA.",
                "În aplicație alege „Furnizor din: UE” sau „Afara UE”. Termenele și sumele apar singure."],
                atentie: "Contează unde e firma de pe factură, nu codul de TVA afișat. Un cod care începe cu EU aparține unei firme din afara UE.",
                sursa: "ANAF, decontul special D301; Codul fiscal, art. 307 și 317", linkuri: [formular("700"), formular("301"), formular("390")]),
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
                "Schimbă apoi sistemul și în aplicație, din Setări."],
                sursa: "ANAF, ghidul pentru activități independente; Codul fiscal, art. 69"),
        ]),
        GrupaGhid(titlu: "Situații speciale", subiecte: [
            Subiect(id: "tva", titlu: "Mă apropii de plafonul de TVA", simbol: "gauge.with.needle", cand: "Cel târziu în ziua în care facturile din an trec de 395.000 lei.", pasi: [
                "Urmărește „Prag TVA” din Taxe. Aplicația socotește încasările, dar plafonul se calculează după facturile emise. Serviciile medicale scutite de TVA nu intră în el.",
                "În ziua depășirii depui formularul 700 în SPV și ceri înregistrarea în scopuri de TVA.",
                "Factura care trece plafonul se emite deja cu TVA, pe toată suma.",
                "De atunci depui deconturi de TVA. Aplicația nu le face încă, deci îți trebuie un program care le are."],
                atentie: "Dacă întârzii, ANAF te poate înregistra din oficiu și îți calculează TVA de la data depășirii.",
                sursa: "Codul fiscal, art. 310 și 316; OG 22/2025", linkuri: [formular("700"), spv]),
            Subiect(id: "greseala", titlu: "Am greșit ceva", simbol: "arrow.uturn.backward", cand: "Imediat ce observi.", pasi: [
                "În registru, luna deschisă: apeși pe operațiune și o corectezi.",
                "În registru, luna închisă: o stornezi și o scrii din nou, corect.",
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
    @Environment(Depozit.self) private var depozit
    @State private var cauta = ""
    var body: some View {
        let real = depozit.evidenta?.profil.regim != .norma
        List {
            ForEach(CumFac.grupe) { g in
                let s = g.subiecte.filter { (real || !$0.doarReal) && $0.contine(cauta) }
                if !s.isEmpty { Section(g.titlu) { ForEach(s) { x in NavigationLink { SubiectView(subiect: x) } label: { Label(x.titlu, systemImage: x.simbol) } } } }
            }
        }
        .searchable(text: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Caută, de exemplu factură")
        .navigationTitle("Cum fac?").navigationBarTitleDisplayMode(.inline)
    }
}

struct SubiectView: View {
    let subiect: Subiect
    var body: some View {
        List {
            Section("Când") { Text(subiect.cand) }
            Section("Ce faci") { PasiView(pasi: subiect.pasi) }
            if let a = subiect.atentie { Section("Atenție") { Text(a) } }
            if !subiect.linkuri.isEmpty { Section("Unde") { ForEach(subiect.linkuri, id: \.self) { l in Link(l.titlu, destination: URL(string: l.adresa)!) } } }
            Section { } footer: { Text("Sursa: \(subiect.sursa).") }
        }
        .navigationTitle(subiect.titlu).navigationBarTitleDisplayMode(.inline)
    }
}

struct PasiView: View {
    let pasi: [String]
    var body: some View {
        ForEach(Array(pasi.enumerated()), id: \.offset) { i, p in
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text("\(i + 1)").font(.headline).foregroundStyle(Color.accentColor).frame(minWidth: 18)
                Text(p)
            }.accessibilityElement(children: .combine)
        }
    }
}

/// Ce are de făcut utilizatorul acum, dedus din datele lui.
struct DeFacut: View {
    let evidenta: Evidenta
    @Environment(Depozit.self) private var depozit
    @Environment(Abonament.self) private var abonament
    @State private var facturi = false

    var body: some View {
        let e = evidenta, azi = depozit.azi
        let faraFactura = e.registru.operatiuni.filter { $0.cereFactura && !e.registru.esteStornata($0.id) && depozit.pozaBon($0.id) == nil }.count
        let luna = azi.zi >= 5 ? e.lunaDeInchis(azi: azi) : nil
        let brut = e.situatie(an: azi.an).venitBrut, prag = Praguri.tva.procent(80)
        if !depozit.netrimise.isEmpty || faraFactura > 0 || luna != nil || brut >= prag {
            VStack(alignment: .leading, spacing: 10) {
                Text("De făcut").font(.title3.bold())
                if let f = depozit.netrimise.first {
                    let n = depozit.netrimise.count
                    randFactura(n == 1 ? "Trimite factura \(f.document) în e-Factura" : "Trimite \(n) facturi în e-Factura",
                         f.termen < azi ? "Termenul a trecut pe \(f.termen.zi) \(f.termen.numeLuna)" : "Până pe \(f.termen.zi) \(f.termen.numeLuna)", f.termen.numar - azi.numar <= 2)
                }
                if brut >= prag { rand("tva", brut >= Praguri.tva ? "Ai trecut de plafonul de TVA" : "Te apropii de plafonul de TVA", "\(brut.lei) din \(Praguri.tva.lei) lei", "gauge.with.needle", brut >= Praguri.tva) }
                if faraFactura > 0 { rand("cheltuieli", faraFactura == 1 ? "O plată nu are factură" : "Plăți fără factură: \(faraFactura)", "Atașeaz-o din Registru, altfel nu e cheltuială", "doc.badge.ellipsis", false) }
                if let luna { rand("lunar", "Închide luna \(Zi.luni[luna.luna - 1])", "După ce ai verificat-o, din Registru", "lock", false) }
            }.padding(.horizontal, 20)
        }
    }
    private func rand(_ id: String, _ t: String, _ d: String, _ s: String, _ urgent: Bool) -> some View {
        NavigationLink { if let x = CumFac.subiect(id) { SubiectView(subiect: x) } } label: { desen(t, d, s, urgent) }.buttonStyle(.plain).accessibilityIdentifier("defacut-\(id)")
    }
    /// Facturile netrimise vin din Oblio, deci se trimit de aici.
    private func randFactura(_ t: String, _ d: String, _ urgent: Bool) -> some View {
        Button { abonament.cuAcces { facturi = true } } label: { desen(t, d, "paperplane", urgent) }.buttonStyle(.plain).accessibilityIdentifier("defacut-efactura").sheet(isPresented: $facturi) { FacturiView() }
    }
    private func desen(_ t: String, _ d: String, _ s: String, _ urgent: Bool) -> some View {
        HStack(spacing: 14) {
            Image(systemName: s).font(.title3).foregroundStyle(Color.cerneala).frame(width: 44, height: 44).background(urgent ? Color.portocaliu : .pal, in: .rect(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 2) { Text(t).font(.headline); Text(d).font(.subheadline).foregroundStyle(.secondary) }
            Spacer(minLength: 4); Image(systemName: "chevron.right").foregroundStyle(.tertiary)
        }.contentShape(.rect)
    }
}
