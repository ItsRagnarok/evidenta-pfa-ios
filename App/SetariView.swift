import SwiftUI
import UniformTypeIdentifiers
import EvidentaCore

/// Setările, împărțite pe ecrane mici. Fiecare își salvează singur partea lui.
struct SetariView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    @Environment(\.dismiss) private var inchide
    @AppStorage("tema") private var tema = ""
    @State private var dispozitive: Int?
    @State private var eroare: String?

    var body: some View {
        NavigationStack {
            List {
                if let e = depozit.evidenta {
                    Section { capul(e) }.listRowBackground(Color.cerneala)
                    Group {
                        activitatea(e)
                        siguranta(e)
                        Section { Picker("Tema", selection: $tema) { Text("Automată").tag(""); Text("Luminoasă").tag("luminoasa"); Text("Întunecată").tag("intunecata") }.pickerStyle(.segmented) } header: { Text("Tema") } footer: { Text("Automată înseamnă ca restul telefonului.") }
                        unelte
                    }.listRowBackground(Color.card)
                }
                ajutor.listRowBackground(Color.card)
                if !depozit.cont.previzualizare { SectiuneCont(inchideFoaia: { inchide() }).listRowBackground(Color.card) }
                Section { } footer: { Text("ȚinCont, versiunea \(Self.versiune). Este un program independent: nu e făcut și nici aprobat de ANAF.").accessibilityIdentifier("versiune") }
            }
            .fondulListei().navigationTitle("Setări").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } }
            .alertaEroare($eroare)
        }
        .task { if depozit.cont.pornit, !depozit.cont.previzualizare { dispozitive = try? await depozit.cont.dispozitive().count } }
    }
    private func capul(_ e: Evidenta) -> some View {
        HStack(spacing: 14) {
            Initiala(nume: e.nume, latura: 54)
            VStack(alignment: .leading, spacing: 3) {
                Text(e.nume).font(.headline.weight(.bold)).foregroundStyle(.white)
                if let s = depozit.cont.stare { Text(s.email).adresa().font(.subheadline).foregroundStyle(Color(hex: "#c9cdf0")) }
            }
            Spacer(minLength: 6)
            if let s = depozit.cont.stare, s.admin != true, !depozit.cont.previzualizare { Chip(s.abonare == .activ ? s.anual ? "Anual" : "Lunar" : "Gratuit", .plin) }
        }.padding(.vertical, 6).accessibilityElement(children: .combine)
    }
    private func activitatea(_ e: Evidenta) -> some View {
        Section {
            NavigationLink { ActivitateView() } label: { Rand("Activitatea", "\(e.profil.forma.nume), \(e.regim(an: depozit.azi.an) == .real ? "sistem real" : "normă de venit")", simbol: "building.2") }.accessibilityIdentifier("Activitatea")
            NavigationLink { SituatieView() } label: { Rand("Situația ta și salarii", situatia(e), simbol: "briefcase") }.accessibilityIdentifier("Situația ta")
            if let s = depozit.cont.stare, s.admin != true, !depozit.cont.previzualizare {
                NavigationLink { AbonamentContView() } label: { Rand("Abonament", abonamentul(s), simbol: "creditcard") }.accessibilityIdentifier("Abonament")
            }
        }
    }
    private func abonamentul(_ s: StareCont) -> String {
        switch s.abonare {
        case .activ: "\(s.seOpreste ? "Oprit, ai acces" : "Activ") până pe \(ziua(s.platitPana))"
        case .proba: "Gratuit până \(candva(s.seTaxeaza ?? 0))"
        case .gratuit: s.picataLaApple ? "Plata din App Store nu a trecut" : "Gratuit, \(ramas(s.accesPana))"
        default: "Nu e activ"
        }
    }
    private func situatia(_ e: Evidenta) -> String {
        let p = e.persoana, l = [e.salarii(an: depozit.an) > .zero ? "Angajat" : nil, p.pensionar ? "Pensionar" : nil, p.elevSauStudent ? "Student" : nil, p.sistemPropriuDePensii ? "Sistem propriu de pensii" : nil].compactMap { $0 }
        return l.isEmpty ? "Doar activitatea aceasta" : l.joined(separator: ", ")
    }
    private func siguranta(_ e: Evidenta) -> some View {
        Section {
            if depozit.cont.stare != nil, !depozit.cont.previzualizare { NavigationLink { DispozitiveView() } label: { Rand("Dispozitive", dispozitive.map { $0 == 1 ? "Doar telefonul acesta" : "\($0) conectate" } ?? "Unde ești conectat", simbol: "iphone") }.accessibilityIdentifier("Dispozitive") }
            Toggle(isOn: Binding(get: { e.blocare }, set: { v in do { try depozit.modifica { $0.blocare = v } } catch { eroare = error.localizedDescription } })) {
                VStack(alignment: .leading, spacing: 2) { Text("Blochează cu Face ID").fontWeight(.semibold); Text("Sau cu amprenta ori codul telefonului, la fiecare deschidere").font(.subheadline).foregroundStyle(Color.stins) }
            }.tint(Color.cobalt).accessibilityIdentifier("Blochează cu Face ID")
        }
    }
    private var unelte: some View {
        Section {
            Button { drum.deschide(.oblio) } label: { Rand("Import din Oblio", "Încasările deja plătite", simbol: "square.and.arrow.down", sageata: true) }.buttonStyle(.plain)
            NavigationLink { CopieView() } label: { Rand("Copie de siguranță", "Salvezi sau aduci înapoi", simbol: "clock.arrow.circlepath") }
            NavigationLink { CumFacView() } label: { Rand("Cum fac?", "Răspunsuri pe scurt", simbol: "questionmark.circle") }
        }
    }
    private var ajutor: some View {
        Section {
            Link(destination: Adrese.ajutor) { Rand("Ajutor", "Întrebări și răspunsuri", simbol: "lifepreserver", nuanta: .neutru, sageata: true) }.accessibilityIdentifier("Ajutor")
            Link(destination: URL(string: "mailto:" + Adrese.email)!) { Rand("Scrie-ne", Adrese.email, simbol: "envelope", nuanta: .neutru, sageata: true) }.accessibilityIdentifier("Scrie-ne")
            Link(destination: Adrese.confidentialitate) { Rand("Confidențialitate", simbol: "hand.raised", nuanta: .neutru, sageata: true) }.accessibilityIdentifier("Confidențialitate")
            Link(destination: Adrese.termeni) { Rand("Termeni", simbol: "doc.plaintext", nuanta: .neutru, sageata: true) }.accessibilityIdentifier("Termeni")
        }
    }
    private static var versiune: String {
        let i = Bundle.main.infoDictionary
        return "\(i?["CFBundleShortVersionString"] as? String ?? "?"), build \(i?["CFBundleVersion"] as? String ?? "?")"
    }
}

/// Un ecran cu o parte din evidență: se lucrează pe o copie, iar butonul de jos o scrie.
private struct Salvare: ViewModifier {
    let schimbat: Bool, salveaza: () -> Void
    func body(content: Content) -> some View {
        content
            .fondulListei().scrollDismissesKeyboard(.interactively).navigationBarTitleDisplayMode(.inline)
            .baraJos { ButonPlin("Salvează", "checkmark", salveaza) }
            .modifier(Renuntare(schimbat: schimbat))
    }
}
/// Cât e ceva nesalvat, înapoi se merge doar după ce omul spune că renunță.
struct Renuntare: ViewModifier {
    let schimbat: Bool
    @Environment(\.dismiss) private var inapoi
    @State private var renunta = false
    func body(content: Content) -> some View {
        content
            .navigationBarBackButtonHidden(schimbat).interactiveDismissDisabled(schimbat)
            .toolbar { if schimbat { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { renunta = true } } } }
            .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inapoi() } } message: { Text("Ce ai completat nu se salvează.") }
    }
}

// MARK: Activitatea

/// Cât sunt setările deschise, evidența se poate schimba de pe alt dispozitiv. Se scrie doar ce a schimbat omul aici, față de `i`, cu care s-a deschis ecranul.
extension Evidenta {
    private static func ales<T: Equatable>(_ nou: T, _ vechi: T, _ acum: T) -> T { nou != vechi ? nou : acum }
    /// Trecerea de la normă la sistem real făcută înainte să se țină minte anul: norma scrisă arată că a fost la normă, deci se poate spune acum de când.
    static func trecereUitata(_ n: Evidenta, _ i: Evidenta) -> Bool { i.trecere == nil && i.profil.regim == .real && n.profil.regim == .real && !i.norme.isEmpty }
    /// `deCand`: din ce an ține impozitarea aleasă; 0 = a fost mereu așa.
    mutating func preiaActivitatea(_ n: Evidenta, fata i: Evidenta, deCand: Int) {
        nume = Self.ales(n.nume, i.nume, nume); firma = Self.ales(n.firma, i.firma, firma); profil.forma = Self.ales(n.profil.forma, i.profil.forma, profil.forma)
        let scoase = i.pierderi.filter { !n.pierderi.contains($0) }, puse = n.pierderi.filter { !i.pierderi.contains($0) }
        pierderi = pierderi.filter { p in !scoase.contains(p) && !puse.contains { $0.an == p.an } } + puse
        if n.profil.regim != i.profil.regim || deCand != (i.trecere?.din ?? 0) {
            if Self.trecereUitata(n, i), deCand > 0 { schimbaRegimul(.norma, din: nil) }
            schimbaRegimul(n.profil.regim, din: deCand == 0 ? nil : deCand)
        }
        if n.cota != i.cota, n.profil.forma.seImparte { cota = n.cota }
    }
    mutating func preiaSituatia(_ n: Evidenta, fata i: Evidenta) {
        for k in [\SituatiePersonala.pensionar, \.elevSauStudent, \.sistemPropriuDePensii, \.cassPasivLaMinim] where n.persoana[keyPath: k] != i.persoana[keyPath: k] { persoana[keyPath: k] = n.persoana[keyPath: k] }
        func loc(_ l: [Angajare], _ id: Int) -> Angajare? { l.first { $0.id == id } }
        var l = angajari.filter { a in loc(i.angajari, a.id) == nil || loc(n.angajari, a.id) != nil }
            .map { a in if let v = loc(i.angajari, a.id), let x = loc(n.angajari, a.id), x != v { return x }; return a }
        var urmeaza = (angajari + i.angajari).map(\.id).max() ?? 0
        for var x in n.angajari where loc(i.angajari, x.id) == nil { urmeaza += 1; x.id = urmeaza; l.append(x) }
        if l != angajari { angajari = l }
    }
}

struct ActivitateView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var ciorna: Evidenta?
    /// Evidența cu care s-a deschis ecranul.
    @State private var inceput: Evidenta?
    /// Anul din care se aplică impozitarea aleasă; 0 = a fost mereu așa.
    @State private var deCand = 0
    @State private var norma = ""
    @State private var normaVeche = ""
    @State private var cui = ""
    @State private var cauta = false
    @State private var luate = false
    @State private var sumaPierdere = ""
    @State private var anPierdere = 0
    @State private var eroare: String?

    var body: some View {
        Form {
            if let b = Binding($ciorna) {
                Group {
                    date(b)
                    if laNorma {
                        Section { CampBani(titlu: "Norma pe \(String(depozit.an)), lei", text: $norma) } footer: { Text("Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate.") }
                    } else { pierderi(b) }
                }.listRowBackground(Color.card)
                Section { Avertisment("Neplătitori de TVA, fără angajați.").listRowBackground(Color.clear) }
            }
        }
        .modifier(Salvare(schimbat: schimbat, salveaza: salveaza))
        .navigationTitle("Activitatea").alertaEroare($eroare).onAppear(perform: porneste)
    }
    private var schimbat: Bool {
        guard let c = ciorna, let e = inceput else { return false }
        return luate || altaTrecere(e) || c.nume != e.nume || c.profil != e.profil || c.cota != e.cota || c.pierderi != e.pierderi || norma != normaVeche
    }
    private func altaTrecere(_ e: Evidenta) -> Bool { ciorna?.profil.regim != e.profil.regim || deCand != (e.trecere?.din ?? 0) }
    /// Partea scrisă aici, pusă peste evidența de acum. Anii dinaintea trecerii rămân cum erau.
    private func scrie(_ e: inout Evidenta) { if let c = ciorna, let i = inceput { e.preiaActivitatea(c, fata: i, deCand: deCand) } }
    /// Anul arătat în aplicație e la normă, după ce e ales aici?
    private var laNorma: Bool { guard var e = depozit.evidenta else { return false }; scrie(&e); return e.regim(an: depozit.an) == .norma }
    /// O impozitare nouă se aplică, dacă nu spune omul altfel, din anul acesta.
    private func regimul(_ r: Regim) {
        guard ciorna?.profil.regim != r else { return }
        ciorna?.profil.regim = r; deCand = r == inceput?.profil.regim ? inceput?.trecere?.din ?? 0 : depozit.azi.an
    }
    @ViewBuilder private func trecerea(_ c: Evidenta) -> some View {
        if let e = inceput, c.profil.regim != e.profil.regim || e.trecere != nil || Evidenta.trecereUitata(c, e) {
            let an = depozit.azi.an, ani = Set([an - 1, an, an + 1] + (deCand == 0 ? [] : [deCand])).sorted(), inainte = c.profil.regim == .real ? "normă de venit" : "sistem real"
            Picker("Impozitare din anul", selection: $deCand) { ForEach(ani, id: \.self) { Text(String($0)).tag($0) }; Text("De la început").tag(0) }.accessibilityIdentifier("impozitare-din")
            Text(deCand == 0 ? "Toți anii se socotesc la \(c.profil.regim == .real ? "sistem real" : "normă de venit")." : "Până în \(String(deCand - 1)) inclusiv rămâne \(inainte), iar taxele acelor ani nu se schimbă.").font(.footnote).foregroundStyle(Color.stins)
        }
    }
    private func date(_ b: Binding<Evidenta>) -> some View {
        Section {
            if depozit.cont.stare != nil {
                Pereche {
                    CampRand("CUI", $cui, .numberPad)
                    Button { iaFirma(b) } label: { if cauta { ProgressView() } else { Label("De la ANAF", systemImage: "arrow.down.to.line") } }.buttonStyle(StilButon(.contur, intins: false)).disabled(cauta || cui.filter(\.isNumber).count < 2).accessibilityLabel("Ia datele de la ANAF")
                }
            }
            CampRand("Nume", b.nume)
            Picker("Forma", selection: Binding { b.wrappedValue.profil.forma } set: { f in
                b.wrappedValue.profil.forma = f
                if !f.poateNorma { regimul(.real) }
            }) { ForEach(Forma.allCases, id: \.self) { Text($0.nume).tag($0) } }
            if b.wrappedValue.profil.forma.seImparte { Stepper("Partea ta din venit: \(String(b.wrappedValue.cota))%", value: b.cota, in: 1...100) }
            if b.wrappedValue.profil.forma.poateNorma { Picker("Impozitare", selection: Binding { b.wrappedValue.profil.regim } set: { regimul($0) }) { Text("Sistem real").tag(Regim.real); Text("Normă de venit").tag(Regim.norma) } }
            trecerea(b.wrappedValue)
        } footer: { Text(luate ? "Datele sunt luate de la ANAF. Apasă Salvează." : b.wrappedValue.firma.flatMap { $0.cui == cui ? $0.adresa : nil } ?? "") }
    }
    private func pierderi(_ b: Binding<Evidenta>) -> some View {
        Section {
            ForEach(b.wrappedValue.pierderi, id: \.an) { p in
                RandSuma(titlu: "Pierdere din \(p.an)", suma: p.suma.text)
                    .swipeActions { Button("Șterge", role: .destructive) { b.wrappedValue.pierderi.removeAll { $0.an == p.an } } }
            }
            Picker("Anul", selection: $anPierdere) { ForEach(1...5, id: \.self) { Text(String(depozit.an - $0)).tag(depozit.an - $0) } }
            CampBani(titlu: "Pierdere, lei", text: $sumaPierdere)
            Button("Adaugă pierderea", systemImage: "plus") { adaugaPierdere(b) }.disabled((Bani(text: sumaPierdere) ?? .zero) <= .zero)
        } header: { Text("Pierdere din anii trecuți") } footer: { Text("Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.") }
    }
    private func adaugaPierdere(_ b: Binding<Evidenta>) {
        guard let s = Bani(text: sumaPierdere), s > .zero else { return }
        b.wrappedValue.pierderi.removeAll { $0.an == anPierdere }
        b.wrappedValue.pierderi.append(Pierdere(an: anPierdere, suma: s)); sumaPierdere = ""
    }
    private func porneste() {
        guard ciorna == nil, let e = depozit.evidenta else { return }
        ciorna = e; inceput = e; deCand = e.trecere?.din ?? 0; anPierdere = depozit.an - 1; norma = e.norme[depozit.an]?.text ?? ""; normaVeche = norma; cui = e.firma?.cui ?? ""
    }
    private func iaFirma(_ b: Binding<Evidenta>) {
        cauta = true
        Task {
            defer { cauta = false }
            do {
                let g = try await depozit.cont.cautaFirma(cui)
                guard g.potrivit else { throw EroareCont(g.mesaj ?? "") }
                // Forma găsită poate schimba și impozitarea, iar anul se alege la fel ca de mână.
                let r = b.wrappedValue.profil.regim
                b.wrappedValue.pune(g); cui = g.cui; luate = true
                if b.wrappedValue.profil.regim != r { b.wrappedValue.profil.regim = r; regimul(.real) }
            } catch { eroare = error.mesajCont }
        }
    }
    private func salveaza() {
        guard let c = ciorna else { return }
        // Suma scrisă, dar neadăugată, nu se pierde pe tăcute.
        guard sumaPierdere.isEmpty || laNorma else { eroare = "Apasă Adaugă pierderea sau golește suma."; return }
        guard !c.nume.trimmingCharacters(in: .whitespaces).isEmpty else { eroare = "Scrie numele activității."; return }
        let n = Bani(text: norma), an = depozit.an, cuNorma = laNorma
        if cuNorma { guard let n, n > .zero else { eroare = "Scrie norma de venit, în lei."; return } }
        do {
            // Se scrie doar partea de aici, peste evidența de acum.
            try depozit.modifica { e in
                scrie(&e)
                if cuNorma, norma != normaVeche, let n { e.norme[an] = n }
            }
            inchide()
        } catch { eroare = error.localizedDescription }
    }
}

// MARK: Situația ta

struct SituatieView: View {
    var cuInchide = false
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var ciorna: Evidenta?
    @State private var inceput: Evidenta?
    @State private var salarii = ""
    @State private var salariiVechi = ""
    @State private var eroare: String?

    var body: some View {
        Form {
            if let b = Binding($ciorna) {
                Group { salariu(b); persoana(b) }.listRowBackground(Color.card)
            }
        }
        .modifier(Salvare(schimbat: schimbat, salveaza: salveaza))
        .toolbar { if cuInchide, !schimbat { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } } }
        .navigationTitle("Situația ta").alertaEroare($eroare).onAppear(perform: porneste)
    }
    private var schimbat: Bool {
        guard let c = ciorna, let e = inceput else { return false }
        return c.persoana != e.persoana || c.angajari != e.angajari || salarii != salariiVechi
    }
    private func persoana(_ b: Binding<Evidenta>) -> some View {
        Section("Mai ești și…") {
            comutator("Pensionar", "Nu plătești CAS", b.persoana.pensionar)
            comutator("Elev sau student, sub 26 de ani", nil, b.persoana.elevSauStudent)
            comutator("Sistem propriu de pensii", "De exemplu avocați", b.persoana.sistemPropriuDePensii)
            comutator("CASS plătit din chirii, dividende sau dobânzi", "De cel puțin 6 salarii minime pe an", b.persoana.cassPasivLaMinim)
        }
    }
    private func comutator(_ t: String, _ d: String?, _ v: Binding<Bool>) -> some View {
        Toggle(isOn: v) { VStack(alignment: .leading, spacing: 2) { Text(t).fontWeight(.semibold).foregroundStyle(Color.scris); if let d { Text(d).font(.subheadline).foregroundStyle(Color.stins) } } }.tint(Color.cobalt).accessibilityIdentifier(t)
    }
    @ViewBuilder private func salariu(_ b: Binding<Evidenta>) -> some View {
        let an = depozit.an, lista = b.wrappedValue.angajari
        ForEach(lista) { a in
            Section(lista.count == 1 ? "Salariul tău" : "Salariul \(String((lista.firstIndex { $0.id == a.id } ?? 0) + 1))") {
                AngajareCampuri(angajare: Binding(
                    get: { b.wrappedValue.angajari.first { $0.id == a.id } ?? a },
                    set: { n in if let i = b.wrappedValue.angajari.firstIndex(where: { $0.id == a.id }) { b.wrappedValue.angajari[i] = n } }), azi: depozit.azi)
                Button("Șterge locul de muncă", role: .destructive) { b.wrappedValue.angajari.removeAll { $0.id == a.id } }
            }
        }
        Section {
            if lista.isEmpty { CampBani(titlu: "Salarii brute în \(String(an)), lei", text: $salarii) }
            Button(lista.isEmpty ? "Calculează din salariul pe lună" : "Adaugă alt loc de muncă", systemImage: "plus") {
                b.wrappedValue.angajari.append(Angajare(id: (lista.map(\.id).max() ?? 0) + 1, lunar: .zero, de: Zi(an, 1, 1), pana: min(depozit.azi, Zi(an, 12, 31))))
            }
            rezumat(lista.isEmpty ? Bani(text: salarii) ?? .zero : b.wrappedValue.salarii(an: an), an)
        } header: { if lista.isEmpty { Text("Salariul tău") } }
    }
    @ViewBuilder private func rezumat(_ t: Bani, _ an: Int) -> some View {
        if let prag = ReguliFiscale.pentru(an)?.salarii(6) {
            let bine = t >= prag
            Text(t == .zero ? "Dacă în \(String(an)) ai avut salarii brute de cel puțin \(prag.lei) lei, nu plătești completarea până la CASS minimă pentru activitate."
                 : "Circa \(t.lei) lei în \(String(an)). " + (bine ? "Ești peste pragul de \(prag.lei) lei, deci nu completezi la CASS minimă." : "Ești sub pragul de \(prag.lei) lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul."))
                .font(.subheadline).foregroundStyle(bine ? Color.verde : t == .zero ? Color.stins : Color.atentie).listRowBackground(bine ? Color.verdePal : t == .zero ? Color.card : Color.atentiePal)
        }
    }
    private func porneste() {
        guard ciorna == nil, let e = depozit.evidenta else { return }
        ciorna = e; inceput = e; let t = e.salarii(an: depozit.an); salarii = t > .zero ? t.text : ""; salariiVechi = salarii
    }
    private func salveaza() {
        guard let c = ciorna, let i = inceput else { return }
        guard salarii.isEmpty || Bani(text: salarii) != nil else { eroare = "Suma salariilor nu este corectă."; return }
        guard c.angajari.allSatisfy({ $0.lunar > .zero }) else { eroare = "Scrie salariul pe lună sau șterge locul de muncă."; return }
        guard c.angajari.allSatisfy({ ($0.pana ?? $0.de) >= $0.de }) else { eroare = "Ultima zi lucrată este înainte de angajare."; return }
        let an = depozit.an, s = Bani(text: salarii) ?? .zero
        do {
            try depozit.modifica { e in
                e.preiaSituatia(c, fata: i)
                if e.angajari.isEmpty, salarii != salariiVechi || !i.angajari.isEmpty { e.puneSalarii(s, an: an) }
            }
            inchide()
        } catch { eroare = error.localizedDescription }
    }
}

private struct AngajareCampuri: View {
    @Binding var angajare: Angajare
    let azi: Zi
    @State private var lunar = ""
    var body: some View {
        CampBani(titlu: "Salariu pe lună, lei", text: $lunar)
            .onAppear { if lunar.isEmpty, angajare.lunar > .zero { lunar = angajare.lunar.text } }
            .onChange(of: lunar) { angajare.lunar = Bani(text: lunar) ?? .zero }
        Text("Aproximativ, brut. Dacă știi doar cât primeai în mână, scrie suma aceea: brutul a fost și mai mare.").font(.footnote).foregroundStyle(Color.stins)
        DatePicker("Angajat din", selection: Binding(get: { angajare.de.date }, set: { angajare.de = Zi($0) }), displayedComponents: .date)
        Toggle("Încă lucrez acolo", isOn: Binding(get: { angajare.pana == nil }, set: { angajare.pana = $0 ? nil : azi })).tint(Color.cobalt)
        if let p = angajare.pana {
            DatePicker("Ultima zi lucrată", selection: Binding(get: { p.date }, set: { angajare.pana = Zi($0) }), displayedComponents: .date)
        }
    }
}

// MARK: Dispozitive

/// Unde e deschis contul. Dacă s-a pierdut un telefon, de aici se scoate.
struct DispozitiveView: View {
    @Environment(\.depozit) private var depozit
    @State private var lista: [Dispozitiv]?
    @State private var intreaba = false
    @State private var lucreaza = false
    @State private var mesaj: String?
    @State private var eroare: String?
    var body: some View {
        List {
            Section {
                if let l = lista { ForEach(Array(l.enumerated()), id: \.offset) { _, d in rand(d) } }
                else if eroare == nil { ProgressView().frame(maxWidth: .infinity) }
                else { Button("Încearcă din nou") { eroare = nil; Task { await ia() } } }
            }.listRowBackground(Color.card)
            Section {
                ButonPlin("Ieși de pe celelalte", "rectangle.portrait.and.arrow.right", fel: .contur, merge: lucreaza) { intreaba = true }.disabled((lista?.count ?? 0) < 2)
                    .listRowInsets(EdgeInsets())
            } footer: { Text(mesaj ?? "Dacă ai pierdut un telefon, apasă mai sus. Aici rămâi conectat.") }.listRowBackground(Color.clear)
        }
        .fondulListei().navigationTitle("Dispozitive").navigationBarTitleDisplayMode(.inline)
        .refreshable { await ia() }.task { await ia() }
        .alerta("Nu a mers", $eroare)
        .confirmationDialog("Ieși de pe celelalte?", isPresented: $intreaba, titleVisibility: .visible) { Button("Ieși de pe ele", role: .destructive) { iese() } } message: { Text("Pe celelalte telefoane și browsere se cere din nou intrarea în cont. Aici rămâi conectat.") }
    }
    private func rand(_ d: Dispozitiv) -> some View {
        let n = d.nume ?? "Telefon", pc = ["Windows", "Mac", "Linux", "Chrome", "Firefox", "Edge", "Safari", "Browser"].contains { n.contains($0) } && !n.contains("iPhone") && !n.contains("Android")
        return Rand(d.acesta ? "Telefonul acesta" : n, d.acesta ? "acum" : folosit(d.folosita), simbol: pc ? "laptopcomputer" : "iphone", nuanta: d.acesta ? .pal : .neutru) { if d.acesta { Chip("aici", .bine).padding(.top, 2) } }
    }
    private func folosit(_ s: Int64) -> String { let z = Zi(Date(timeIntervalSince1970: TimeInterval(s))); return z == depozit.azi ? "azi" : z == depozit.azi.plus(-1) ? "ieri" : z.text }
    private func ia() async { do { lista = try await depozit.cont.dispozitive() } catch { if !(error is CancellationError) { eroare = error.mesajCont } } }
    private func iese() {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do { let n = try await depozit.cont.iesiDePeCelelalte(); mesaj = n == 0 ? "Nu era conectat niciun alt dispozitiv." : numarat(n, "Un dispozitiv a fost deconectat.", "dispozitive au fost deconectate."); await ia() } catch { eroare = error.mesajCont }
        }
    }
}

// MARK: Copia de siguranță

struct CopieView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var alegeFisier = false
    @State private var deRestaurat: Evidenta?
    @State private var eroare: String?
    var body: some View {
        List {
            Section { if let e = depozit.evidenta { LinkExport("Exportă o copie", e, .copie(azi: depozit.azi)) } } header: { Text("Salvezi") } footer: { Text("Copia conține registrul și setările, fără pozele bonurilor. Păstreaz-o într-un loc sigur, pentru că nu este criptată.") }.listRowBackground(Color.card)
            Section { Button("Restaurează dintr-o copie", systemImage: "arrow.up.doc") { alegeFisier = true } } header: { Text("Aduci înapoi") } footer: { Text("Copia înlocuiește tot registrul de acum.") }.listRowBackground(Color.card)
        }
        .fondulListei().navigationTitle("Copie de siguranță").navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $alegeFisier, allowedContentTypes: [.json]) { r in
            do {
                let u = try r.get(); let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
                deRestaurat = try JSONDecoder().decode(Evidenta.self, from: Data(contentsOf: u))
            } catch { eroare = "Fișierul nu este o copie validă." }
        }
        .confirmationDialog("Înlocuiești evidența de pe telefon?", isPresented: Binding(get: { deRestaurat != nil }, set: { if !$0 { deRestaurat = nil } }), titleVisibility: .visible, presenting: deRestaurat) { e in
            Button("Înlocuiește", role: .destructive) { do { try depozit.restaureaza(e); inchide() } catch { eroare = error.localizedDescription } }
        } message: { e in Text("Copia are \(numarat(e.registru.operatiuni.count, "o operațiune", "operațiuni")). Evidența actuală are \(String(depozit.evidenta?.registru.operatiuni.count ?? 0)) și se pierde dacă nu ai exportat-o." + faraLoc(e)) }
        .alertaEroare($eroare)
    }
    /// Documentele nu sunt în copie, deci se văd doar cele ale operațiunilor care sunt și în ea.
    private func faraLoc(_ e: Evidenta) -> String { let n = depozit.documenteFaraLoc(e); return n == 0 ? "" : " " + numarat(n, "O operațiune cu document nu e în copie, deci documentul ei se pierde.", "operațiuni cu document nu sunt în copie, deci documentele lor se pierd.") }
}

// MARK: Ștergerea

struct StergeTotView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var inteles = false
    @State private var laApple = false
    @State private var lucreaza = false
    @State private var eroare: String?
    private var platit: Bool { depozit.cont.stare?.poateLuaBani == true }
    /// Facturile făcute aici se șterg și ele. Pe un cont închis nu se știa de ele până acum, deci dacă serverul nu răspunde spunem oricum.
    private var facturi: String? {
        guard depozit.cont.stare != nil, !depozit.cont.previzualizare else { return nil }
        guard let f = depozit.facturare else { return "facturile făcute aici, dacă ai" }
        return f.gata ? "facturile făcute aici, clienții și produsele. Salvează întâi PDF-urile." : nil
    }
    private func sterge() {
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await depozit.cont.stergeCont { try depozit.stergeTot() } } catch { eroare = "Ștergerea nu s-a terminat. \(error.mesajCont)" } }
    }
    var body: some View {
        let cuCont = depozit.cont.stare != nil
        List {
            Section {
                VStack(alignment: .leading, spacing: 14) {
                    Text(cuCont ? "Se șterg definitiv, de peste tot" : "Se șterg definitiv de pe telefon").font(.title2.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                    ce("registrul, cu \(numarat(depozit.evidenta?.registru.operatiuni.count ?? 0, "o operațiune", "operațiuni"))", "list.bullet")
                    ce("documentele și pozele atașate", "paperclip")
                    if let facturi { ce(facturi, "doc.text") }
                    ce("contul Oblio salvat în aplicație; facturile din Oblio nu sunt atinse", "key")
                    ce("setările și notificările", "gearshape")
                    if let s = depozit.cont.stare { ce("contul \(s.email)" + (platit && !s.dinApple ? ", iar abonamentul se oprește pe loc" : ""), "person.crop.circle") }
                }.padding(.vertical, 4)
            }.listRowBackground(Color.clear)
            if platit, let s = depozit.cont.stare, s.dinApple, !s.seOpreste {
                Section {
                    VStack(alignment: .leading, spacing: 4) { Text("Abonamentul de la Apple nu se oprește singur.").fontWeight(.bold); Text("Oprește-l întâi, altfel Apple ia bani și după ștergere.") }.foregroundStyle(Color.atentie).padding(.vertical, 4).accessibilityElement(children: .combine)
                    Button("Oprește abonamentul", systemImage: "creditcard") { laApple = true }.fontWeight(.semibold).accessibilityIdentifier("opreste-apple")
                }.listRowBackground(Color.atentiePal)
            }
            Section {
                VStack(alignment: .leading, spacing: 4) { Text("Actele contabile se păstrează 5 ani.").fontWeight(.bold); Text("Descarcă întâi o copie. Are registrul și setările, fără documentele atașate.") }.foregroundStyle(Color.atentie).padding(.vertical, 4)
            }.listRowBackground(Color.atentiePal)
            Section {
                if let e = depozit.evidenta { LinkExport("Exportă întâi o copie", e, .copie(azi: depozit.azi)) }
                if depozit.facturare?.gata == true { NavigationLink("Salvează PDF-urile facturilor") { FacturiDeSalvat() }.accessibilityIdentifier("facturi-de-salvat") }
            }.listRowBackground(Color.card)
            Section { Toggle("Am înțeles că nu se mai pot recupera", isOn: $inteles).tint(Color.cobalt) }.listRowBackground(Color.card)
        }
        .fondulListei().navigationTitle(cuCont ? "Șterge contul" : "Șterge toate datele").navigationBarTitleDisplayMode(.inline)
        .baraJos {
            ButonPlin("Renunță", fel: .contur) { inapoi() }
            ButonPlin("Șterge tot", "trash", fel: .rosu, merge: lucreaza) { sterge() }.disabled(!inteles)
        }
        .alerta("Nu s-a șters tot", $eroare)
        .task { if depozit.facturare == nil { try? await depozit.iaFacturare() } }
        .modifier(AbonamenteApple(deschis: $laApple))
    }
    private func ce(_ t: String, _ s: String) -> some View { Label { Text(t).foregroundStyle(Color.scris) } icon: { Image(systemName: s).foregroundStyle(Color.rosu) } }
}
