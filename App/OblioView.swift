import SwiftUI
import EvidentaCore

struct OblioView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @Environment(\.scenePhase) private var faza
    @State private var cont: ContOblio?
    @State private var email = ""
    @State private var cheie = ""
    @State private var firme: [FirmaOblio] = []
    @State private var lucreaza = false
    @State private var rezultat: ImportOblio?
    @State private var alese: Set<String> = []
    @State private var deconectare = false
    @State private var eroare: String?

    private let client = ClientOblio.curent

    var body: some View {
        NavigationStack {
            Form {
                if let cont { conectat(cont) } else if !firme.isEmpty { alegeFirma } else { conectare }
            }
            .navigationTitle("Import din Oblio").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } }
                if rezultat != nil {
                    ToolbarItem(placement: .confirmationAction) { Button("Importă \(alese.count)") { importa() }.disabled(alese.isEmpty || lucreaza).accessibilityIdentifier("importa") }
                }
            }
            .alert("Oblio", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
            .confirmationDialog("Deconectezi Oblio?", isPresented: $deconectare, titleVisibility: .visible) {
                Button("Deconectează", role: .destructive) { deconecteaza() }
            } message: { Text("Cheia se șterge de pe telefon. Încasările importate rămân în registru.") }
        }
        .overlay { if faza != .active { Rectangle().fill(.background).ignoresSafeArea() } }
        .task {
            // Deschis din anunțul de pe Acasă: lista e deja gata.
            if let i = depozit.noiOblio { rezultat = i; alese = Set(i.propuneri.filter { $0.stare == .noua }.map(\.id)) }
            if demo, rezultat != nil { cont = ContOblio(email: "", cheie: "", firma: .init(cif: "1", company: "Ana Marin PFA")) }
            guard cont == nil, !demo else { return }
            do { cont = try SeifOblio.citeste() } catch { eroare = error.localizedDescription }
        }
    }

    private var demo: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-demo")
        #else
        false
        #endif
    }

    @ViewBuilder private var conectare: some View {
        Section {
            TextField("Emailul din Oblio", text: $email).textContentType(.username).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled().accessibilityIdentifier("oblio-email")
            SecureField("Cheia secretă API", text: $cheie).textInputAutocapitalization(.never).autocorrectionDisabled().accessibilityIdentifier("oblio-cheie")
            Button { ruleaza { try await conecteaza() } } label: { HStack { Text("Conectează"); if lucreaza { Spacer(); ProgressView() } } }
                .disabled(email.isEmpty || cheie.isEmpty || lucreaza)
        } footer: { Text("Cheia este în Oblio, la Setări, Date Cont. Nu este parola ta.") }
        Section("Cum e protejată cheia") {
            Label("Se păstrează criptat, doar pe acest telefon", systemImage: "lock.iphone")
            Label("Pleacă numai către oblio.eu, fără alt server", systemImage: "arrow.right.circle")
            Label("Aplicația doar citește facturile, nu le modifică", systemImage: "eye")
        }
        Section { Avertisment("Cheia Oblio dă acces la tot contul, Oblio nu oferă una doar pentru citire. Dacă pierzi telefonul, resetează parola Oblio și cheia se schimbă.") }
    }

    private var alegeFirma: some View {
        Section("Alege firma") {
            ForEach(firme, id: \.self) { f in
                Button { ruleaza { try salveaza(f) } } label: { VStack(alignment: .leading) { Text(f.company); Text(f.cif).font(.footnote).foregroundStyle(.secondary) } }.foregroundStyle(.primary)
            }
        }
    }

    @ViewBuilder private func conectat(_ c: ContOblio) -> some View {
        Section {
            LabeledContent("Firma", value: c.firma.company)
            Button { ruleaza { try await cauta(c) } } label: { HStack { Text("Caută încasările din \(String(depozit.an))"); if lucreaza { Spacer(); ProgressView() } } }.disabled(lucreaza)
            Button("Deconectează", role: .destructive) { deconectare = true }.disabled(lucreaza)
        } footer: { Text("Caută în facturile emise din \(String(depozit.an - 2)) încoace. Venitul se trece la data încasării, nu la data facturii.") }
        if let r = rezultat {
            if r.faraDetalii { Section { Avertisment("Oblio nu a trimis nicio încasare pentru aceste facturi. Verifică în Oblio dacă sunt marcate ca încasate.") } }
            Section {
                ForEach(r.propuneri) { p in rand(p) }
                if r.propuneri.isEmpty { Text("Nicio încasare găsită pentru \(String(depozit.an)).").foregroundStyle(.secondary) }
            } header: { if !r.propuneri.isEmpty { Text("Încasări găsite") } } footer: {
                VStack(alignment: .leading, spacing: 6) {
                    if r.neincasate > 0 { Text("Facturi neîncasate: \(r.neincasate). Nu intră la venit până nu sunt plătite.") }
                    if r.necitite > 0 { Text("Încasări fără dată sau sumă corectă: \(r.necitite). Adaugă-le manual.") }
                }
            }
        }
        Section { Avertisment("Aici apar doar facturile emise de tine în Oblio. Facturile emise de clienți în numele tău (autofacturi), alte încasări și cheltuielile le adaugi manual.") }
    }

    private func rand(_ p: PropunereImport) -> some View {
        Button { if alese.contains(p.id) { alese.remove(p.id) } else { alese.insert(p.id) } } label: {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Image(systemName: alese.contains(p.id) ? "checkmark.circle.fill" : p.sePoateAlege ? "circle" : "minus.circle")
                    .foregroundStyle(p.sePoateAlege ? Color.accentColor : .secondary)
                VStack(alignment: .leading, spacing: 3) {
                    Text(p.client)
                    Text("\(p.data.zi) \(p.data.lunaScurta), \(p.document), \(p.mod == .numerar ? "numerar" : "bancă")").font(.footnote).foregroundStyle(.secondary)
                    if let n = nota(p.stare) { Text(n).font(.footnote.weight(.semibold)).foregroundStyle(.secondary) }
                }
                Spacer(minLength: 8)
                Text(p.suma.text).fontWeight(.semibold).monospacedDigit()
            }.contentShape(.rect)
        }
        .buttonStyle(.plain).disabled(!p.sePoateAlege).accessibilityAddTraits(alese.contains(p.id) ? .isSelected : [])
    }
    private func nota(_ s: PropunereImport.Stare) -> String? {
        switch s {
        case .noua: nil
        case .importata: "Deja în registru"
        case .posibilDublu: "Seamănă cu una din registru. Verifică înainte."
        case .stornata: "Ai stornat-o în registru"
        case .lunaInchisa: "Luna este închisă"
        case .valuta(let m): "În \(m). Adaug-o manual, în lei la cursul BNR."
        case .negativa: "Sumă cu minus. Verific-o și adaug-o manual."
        }
    }

    private func ruleaza(_ f: @escaping () async throws -> Void) {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do { try await f() }
            catch let e as URLError { eroare = e.code == .notConnectedToInternet ? "Nu ai internet." : "Nu m-am putut conecta la Oblio. Încearcă din nou." }
            catch { eroare = error.localizedDescription }
        }
    }
    private func conecteaza() async throws {
        email = email.trimmingCharacters(in: .whitespacesAndNewlines); cheie = cheie.trimmingCharacters(in: .whitespacesAndNewlines)
        let gasite = try await client.firme(token: client.autentifica(email: email, cheie: cheie))
        if gasite.count == 1 { try salveaza(gasite[0]) } else { firme = gasite }
    }
    private func salveaza(_ f: FirmaOblio) throws {
        let c = ContOblio(email: email, cheie: cheie, firma: f)
        if !demo { try SeifOblio.salveaza(c) }
        cont = c; cheie = ""; firme = []
    }
    private func cauta(_ c: ContOblio) async throws {
        let an = depozit.an
        rezultat = nil; alese = []
        let t = try await client.autentifica(email: c.email, cheie: c.cheie)
        let f = try await client.facturi(token: t, cif: c.firma.cif, de: Zi(an - 2, 1, 1), pana: depozit.azi)
        guard let e = depozit.evidenta else { return }
        let r = ImportOblio(f, registru: e.registru, an: an, azi: depozit.azi)
        rezultat = r; alese = Set(r.propuneri.filter { $0.stare == .noua }.map(\.id))
    }
    private func importa() {
        guard let r = rezultat else { return }
        do { try depozit.modifica { try $0.importa(r.propuneri.filter { alese.contains($0.id) }) }; depozit.oblioVazut(); inchide() }
        catch { eroare = error.localizedDescription }
    }
    private func deconecteaza() {
        do { if !demo { try SeifOblio.sterge() }; depozit.oblioVazut(); cont = nil; rezultat = nil; alese = []; email = ""; cheie = "" }
        catch { eroare = error.localizedDescription }
    }
}
