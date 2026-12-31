import SwiftUI
import UniformTypeIdentifiers
import EvidentaCore

struct SetariView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @AppStorage("tema") private var tema = ""
    @State private var ciorna: Evidenta?
    @State private var norma = ""
    @State private var salarii = ""
    @State private var sumaPierdere = ""
    @State private var anPierdere = 0
    @State private var alegeFisier = false
    @State private var oferta = false
    @Environment(Abonament.self) private var abonament
    @State private var deRestaurat: Evidenta?
    @State private var eroare: String?
    @State private var cui = ""
    @State private var cauta = false
    @State private var luate = false

    private func iaFirma(_ b: Binding<Evidenta>) {
        cauta = true
        Task {
            defer { cauta = false }
            do {
                let g = try await depozit.cont.cautaFirma(cui)
                guard g.potrivit else { throw EroareCont(g.mesaj ?? "") }
                b.wrappedValue.pune(g); cui = g.cui; luate = true
            } catch { eroare = error.mesajCont }
        }
    }
    var body: some View {
        NavigationStack {
            Form {
                SectiuneCont()
                if let b = Binding($ciorna) {
                    Section("Activitate") {
                        TextField("Nume", text: b.nume)
                        if depozit.cont.stare != nil {
                            TextField("CUI", text: $cui).keyboardType(.numberPad).onAppear { if cui.isEmpty { cui = b.wrappedValue.firma?.cui ?? "" } }
                            Button { iaFirma(b) } label: {
                                VStack(alignment: .leading, spacing: 2) { Text("Ia datele de la ANAF"); Text(luate ? "Datele sunt luate. Apasă Salvează." : b.wrappedValue.firma.flatMap { $0.cui == cui ? $0.adresa : nil } ?? "Completează numele, forma și adresa").font(.footnote).foregroundStyle(.secondary) }
                            }.disabled(cauta || cui.filter(\.isNumber).count < 2)
                        }
                        Picker("Formă", selection: Binding { b.wrappedValue.profil.forma } set: { f in
                            b.wrappedValue.profil.forma = f
                            if !f.poateNorma { b.wrappedValue.profil.regim = .real }
                        }) { ForEach(Forma.allCases, id: \.self) { Text($0.nume).tag($0) } }
                        if b.wrappedValue.profil.forma.seImparte { Stepper("Partea ta din venit: \(b.wrappedValue.cota)%", value: b.cota, in: 1...100) }
                        if b.wrappedValue.profil.forma.poateNorma { Picker("Impozitare", selection: b.profil.regim) { Text("Sistem real").tag(Regim.real); Text("Normă de venit").tag(Regim.norma) } }
                        if b.wrappedValue.profil.regim == .norma {
                            CampBani(titlu: "Norma pe \(String(depozit.an)), lei", text: $norma)
                            Text("Scrie norma finală, după reduceri. De exemplu, dacă ești și salariat cu normă întreagă, se reduce la jumătate.").font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    Section {
                        Toggle("Pensionar", isOn: b.persoana.pensionar)
                        Toggle("Elev sau student, sub 26 de ani", isOn: b.persoana.elevSauStudent)
                        Toggle("Sistem propriu de pensii", isOn: b.persoana.sistemPropriuDePensii)
                        Toggle("CASS plătit din chirii, dividende sau dobânzi", isOn: b.persoana.cassPasivLaMinim)
                    } header: { Text("Situația ta") } footer: { Text("Ultima opțiune: pornește-o dacă plătești CASS și pentru venituri din chirii, dividende sau dobânzi de cel puțin 6 salarii minime pe an.") }
                    salariu(b)
                    if b.wrappedValue.profil.regim == .real { pierderi(b) }
                    if abonament.seVinde, !abonament.dinCont {
                        Section("Abonament") {
                            if abonament.activ { LabeledContent("ȚinCont Pro", value: "Activ"); Link("Gestionează abonamentul", destination: URL(string: "https://apps.apple.com/account/subscriptions")!) }
                            else { Button("Vezi ȚinCont Pro") { oferta = true } }
                        }
                    }
                    Section { Picker("Tema", selection: $tema) { Text("Automată").tag(""); Text("Luminoasă").tag("luminoasa"); Text("Întunecată").tag("intunecata") }.pickerStyle(.segmented) } header: { Text("Cum arată") } footer: { Text("Automată înseamnă ca restul telefonului.") }
                    Section("Siguranță") { Toggle("Blochează cu Face ID", isOn: b.blocare) }
                    Section {
                        if let e = depozit.evidenta { LinkExport("Exportă o copie", e, .copie(azi: depozit.azi)) }
                        Button("Restaurează dintr-o copie") { alegeFisier = true }
                    } header: { Text("Copie de siguranță") } footer: { Text("Copia conține registrul și setările, fără pozele bonurilor. Păstreaz-o într-un loc sigur, pentru că nu este criptată.") }
                    Section {
                        NavigationLink { StergeTotView() } label: { Text(depozit.cont.stare == nil ? "Șterge toate datele" : "Șterge contul și toate datele").foregroundStyle(.red) }
                    } footer: { Text("ȚinCont, versiunea \(Self.versiune)").accessibilityIdentifier("versiune") }
                }
            }
            .navigationTitle("Setări").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { inchide() } }
                ToolbarItem(placement: .confirmationAction) { Button("Salvează") { salveaza() } }
            }
            .fileImporter(isPresented: $alegeFisier, allowedContentTypes: [.json]) { r in
                do {
                    let u = try r.get(); let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
                    deRestaurat = try JSONDecoder().decode(Evidenta.self, from: Data(contentsOf: u))
                } catch { eroare = "Fișierul nu este o copie validă." }
            }
            .confirmationDialog("Înlocuiești evidența de pe telefon?", isPresented: Binding(get: { deRestaurat != nil }, set: { if !$0 { deRestaurat = nil } }), titleVisibility: .visible, presenting: deRestaurat) { e in
                Button("Înlocuiește", role: .destructive) { do { try depozit.inlocuieste(e); inchide() } catch { eroare = error.localizedDescription } }
            } message: { e in Text("Copia are \(e.registru.operatiuni.count) operațiuni. Evidența actuală are \(depozit.evidenta?.registru.operatiuni.count ?? 0) și se pierde dacă nu ai exportat-o.") }
            .alertaEroare($eroare)
            .sheet(isPresented: $oferta) { OfertaView() }
        }
        .onAppear {
            guard ciorna == nil, let e = depozit.evidenta else { return }
            ciorna = e; anPierdere = depozit.an - 1; norma = e.norme[depozit.an]?.text ?? ""; let t = e.salarii(an: depozit.an); salarii = t > .zero ? t.text : ""
        }
    }
    private static var versiune: String {
        let i = Bundle.main.infoDictionary
        return "\(i?["CFBundleShortVersionString"] as? String ?? "?"), build \(i?["CFBundleVersion"] as? String ?? "?")"
    }

    private func pierderi(_ b: Binding<Evidenta>) -> some View {
        Section {
            ForEach(b.wrappedValue.pierderi, id: \.an) { p in
                RandSuma(titlu: "Pierdere din \(p.an)", suma: p.suma.text)
                    .swipeActions { Button("Șterge", role: .destructive) { b.wrappedValue.pierderi.removeAll { $0.an == p.an } } }
            }
            Picker("Anul", selection: $anPierdere) { ForEach(1...5, id: \.self) { Text(String(depozit.an - $0)).tag(depozit.an - $0) } }
            CampBani(titlu: "Pierdere, lei", text: $sumaPierdere)
            Button("Adaugă pierderea", systemImage: "plus") {
                guard let s = Bani(text: sumaPierdere), s > .zero else { return }
                b.wrappedValue.pierderi.removeAll { $0.an == anPierdere }
                b.wrappedValue.pierderi.append(Pierdere(an: anPierdere, suma: s)); sumaPierdere = ""
            }.disabled((Bani(text: sumaPierdere) ?? .zero) <= .zero)
        } header: { Text("Pierderi din anii trecuți") } footer: { Text("Din declarațiile unice depuse, ce nu ai folosit încă. Se scad 5 ani la rând, cel mult 70% din venitul net al anului.") }
    }

    @ViewBuilder private func salariu(_ b: Binding<Evidenta>) -> some View {
        let an = depozit.an, lista = b.wrappedValue.angajari
        ForEach(lista) { a in
            Section {
                AngajareCampuri(angajare: Binding(
                    get: { b.wrappedValue.angajari.first { $0.id == a.id } ?? a },
                    set: { n in if let i = b.wrappedValue.angajari.firstIndex(where: { $0.id == a.id }) { b.wrappedValue.angajari[i] = n } }), azi: depozit.azi)
                Button("Șterge locul de muncă", role: .destructive) { b.wrappedValue.angajari.removeAll { $0.id == a.id } }
            } header: { Text("Salariu") }
        }
        Section {
            if lista.isEmpty { CampBani(titlu: "Salarii brute, lei", text: $salarii) }
            Button(lista.isEmpty ? "Calculează din salariul pe lună" : "Adaugă alt loc de muncă", systemImage: "plus") {
                b.wrappedValue.angajari.append(Angajare(id: (lista.map(\.id).max() ?? 0) + 1, lunar: .zero, de: Zi(an, 1, 1), pana: min(depozit.azi, Zi(an, 12, 31))))
            }
        } footer: { Text(rezumatSalariu(lista.isEmpty ? Bani(text: salarii) ?? .zero : b.wrappedValue.salarii(an: an), an)) }
    }
    private func rezumatSalariu(_ t: Bani, _ an: Int) -> String {
        guard let prag = ReguliFiscale.pentru(an)?.salarii(6) else { return "" }
        if t == .zero { return "Dacă în \(String(an)) ai avut salarii brute de cel puțin \(prag.lei) lei, nu plătești completarea până la CASS minimă pentru activitate." }
        return "În \(String(an)): circa \(t.lei) lei. " + (t >= prag
            ? "Ești peste pragul de \(prag.lei) lei, deci nu plătești completarea până la CASS minimă."
            : "Ești sub pragul de \(prag.lei) lei, deci completarea până la CASS minimă rămâne. Verifică dacă ai trecut brutul.")
    }

    private func salveaza() {
        guard var c = ciorna else { return }
        guard salarii.isEmpty || Bani(text: salarii) != nil else { eroare = "Suma salariilor nu este corectă."; return }
        if c.angajari.isEmpty { c.puneSalarii(Bani(text: salarii) ?? .zero, an: depozit.an) }
        guard c.angajari.allSatisfy({ $0.lunar > .zero }) else { eroare = "Scrie salariul pe lună sau șterge locul de muncă."; return }
        guard c.angajari.allSatisfy({ ($0.pana ?? $0.de) >= $0.de }) else { eroare = "Ultima zi lucrată este înainte de angajare."; return }
        if c.profil.regim == .norma {
            guard let n = Bani(text: norma), n > .zero else { eroare = "Scrie norma de venit, în lei."; return }
            c.norme[depozit.an] = n
        }
        do { try depozit.inlocuieste(c); inchide() } catch { eroare = error.localizedDescription }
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
        Text("Aproximativ, brut. Dacă știi doar cât primeai în mână, scrie suma aceea: brutul a fost și mai mare.").font(.footnote).foregroundStyle(.secondary)
        DatePicker("Angajat din", selection: Binding(get: { angajare.de.date }, set: { angajare.de = Zi($0) }), displayedComponents: .date)
        Toggle("Încă lucrez acolo", isOn: Binding(get: { angajare.pana == nil }, set: { angajare.pana = $0 ? nil : azi }))
        if let p = angajare.pana {
            DatePicker("Ultima zi lucrată", selection: Binding(get: { p.date }, set: { angajare.pana = Zi($0) }), displayedComponents: .date)
        }
    }
}

struct StergeTotView: View {
    @Environment(Depozit.self) private var depozit
    @State private var inteles = false
    @State private var lucreaza = false
    @State private var eroare: String?
    private func sterge() {
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await depozit.cont.stergeCont(); try depozit.stergeTot() } catch { eroare = "Ștergerea nu s-a terminat. \(error.mesajCont)" } }
    }
    var body: some View {
        Form {
            Section(depozit.cont.stare == nil ? "Se șterg de pe telefon" : "Se șterg de pe telefon și din cont") {
                Label("Registrul, cu \(depozit.evidenta?.registru.operatiuni.count ?? 0) operațiuni", systemImage: "list.bullet")
                Label("Documentele și pozele atașate", systemImage: "paperclip")
                if depozit.facturare?.gata == true { Label("Facturile făcute aici, clienții și produsele. Salvează întâi PDF-urile.", systemImage: "doc.text") }
                Label("Contul Oblio salvat în aplicație", systemImage: "key")
                Label("Profilul, setările și notificările", systemImage: "gearshape")
                if let s = depozit.cont.stare { Label("Contul \(s.email), iar abonamentul se oprește", systemImage: "person.crop.circle") }
            }
            Section { if let e = depozit.evidenta { LinkExport("Exportă întâi o copie", e, .copie(azi: depozit.azi)) } } footer: { Text("Copia are registrul și setările, fără documentele atașate. Actele contabile trebuie păstrate mai mulți ani, chiar dacă nu mai folosești aplicația.") }
            Section {
                Toggle("Am înțeles că nu se mai pot recupera", isOn: $inteles)
                Button("Șterge tot", role: .destructive) { sterge() }.disabled(!inteles || lucreaza)
            } footer: { Text("Facturile din contul tău Oblio nu sunt atinse.") }
        }
        .navigationTitle("Șterge toate datele").navigationBarTitleDisplayMode(.inline)
        .alert("Nu s-a șters tot", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
    }
}
