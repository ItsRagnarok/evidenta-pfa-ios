import SwiftUI
import EvidentaCore

struct OblioView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @Environment(\.scenePhase) private var faza
    @Environment(\.drum) private var drum
    @State private var cont: ContOblio?
    @State private var email = ""
    @State private var cheie = ""
    @State private var firme: [FirmaOblio] = []
    @State private var lucreaza = false
    @State private var rezultat: ImportOblio?
    /// Anul ales; 0 înseamnă toți.
    @State private var an = 0
    @State private var gasiteInOblio: [FacturaOblio]?
    @State private var alese: Set<String> = []
    @State private var deconectare = false
    @State private var eroare: String?

    private let client = ClientOblio.curent

    var body: some View {
        NavigationStack {
            Form {
                if let cont { conectat(cont) } else { Group { if !firme.isEmpty { alegeFirma } else { conectare } }.listRowBackground(Color.card) }
            }
            .fondulListei()
            .navigationTitle("Import din Oblio").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } }
                if let cont { ToolbarItem(placement: .primaryAction) { Button("Caută din nou", systemImage: "arrow.clockwise") { ruleaza { try await cauta(cont) } }.disabled(lucreaza) } }
            }
            .modifier(BaraImport(arata: rezultat?.propuneri.isEmpty == false, cate: alese.count, lucreaza: lucreaza) { importa() })
            .alerta("Oblio", $eroare)
            .confirmationDialog("Deconectezi Oblio?", isPresented: $deconectare, titleVisibility: .visible) {
                Button("Deconectează", role: .destructive) { deconecteaza() }
            } message: { Text("Cheia se șterge de pe telefon. Încasările importate rămân în registru.") }
        }
        .overlay { if faza != .active { Rectangle().fill(.background).ignoresSafeArea() } }
        .task {
            // Deschis din anunțul de pe Acasă: lista e deja gata.
            if let i = depozit.noiOblio {
                rezultat = i; alese = Set(i.propuneri.filter { $0.stare == .noua }.map(\.id))
                // Se văd toate, dar bifate sunt doar cele anunțate.
                if let f = depozit.facturi, !demo { gasiteInOblio = f; rezultat = citeste(f) }
            }
            if demo, rezultat != nil { cont = ContOblio(email: "", cheie: "", firma: .init(cif: "1", company: "Ana Marin PFA")) }
            guard cont == nil, !demo else { return }
            do { cont = try depozit.contOblio() } catch { eroare = error.localizedDescription }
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
            ButonPlin("Conectează", merge: lucreaza) { ruleaza { try await conecteaza() } }.disabled(email.isEmpty || cheie.isEmpty).padding(.vertical, 4)
        } footer: { Text("Cheia este în Oblio, la Setări, Date Cont. Nu este parola ta.") }
        Section("Cum e protejată cheia") {
            Label("Se păstrează criptat, doar pe acest telefon", systemImage: "lock.iphone")
            Label("Pleacă numai către oblio.eu, fără alt server", systemImage: "arrow.right.circle")
            Label("Nimic nu se emite și nu se schimbă în Oblio fără să apeși tu", systemImage: "hand.tap")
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
            Picker("Anul", selection: $an) { ForEach(Array(ImportOblio.ani(depozit.azi)), id: \.self) { Text(String($0)).tag($0) }; Text("Toate").tag(0) }.pickerStyle(.segmented).disabled(lucreaza)
                .onChange(of: an) { if let f = gasiteInOblio { arata(f) } }
        }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
        if let r = rezultat { gasite(r).listRowBackground(Color.card) }
        else {
            Section { ButonPlin(an == 0 ? "Caută toate încasările" : "Caută încasările din \(String(an))", "magnifyingglass", merge: lucreaza) { ruleaza { try await cauta(c) } }.padding(.vertical, 4) } footer: { Text("Ce e deja în registru nu se dublează. Fiecare încasare intră în anul în care ai primit banii, nu la data facturii.") }.listRowBackground(Color.card)
        }
        Section {
            Rand("Oblio e conectat", c.firma.company + (c.firma.cif.isEmpty ? "" : ", CIF \(c.firma.cif)"), simbol: "checkmark.shield", nuanta: .bine)
            NavigationLink { FacturiLista() } label: { Rand("Facturile din Oblio", "Cine nu a plătit încă", simbol: "doc.text") }
            Button("Deconectează", systemImage: "link", role: .destructive) { deconectare = true }.disabled(lucreaza)
        }.listRowBackground(Color.card)
        Section { Avertisment("Vine doar ce ți s-a plătit, la data încasării. Aici apar doar facturile emise de tine în Oblio. Autofacturile, alte încasări și cheltuielile le adaugi manual.").listRowBackground(Color.clear) }
    }
    private func gasite(_ r: ImportOblio) -> some View {
        let total = r.propuneri.filter { alese.contains($0.id) }.reduce(Bani.zero) { $0 + $1.suma }
        return Section {
            if r.faraDetalii { Avertisment("Oblio nu a trimis nicio încasare pentru aceste facturi. Verifică în Oblio dacă sunt marcate ca încasate.") }
            ForEach(r.propuneri) { p in rand(p) }
            if r.propuneri.isEmpty { Text(an == 0 ? "Nicio încasare găsită." : "Nicio încasare găsită pentru \(String(an)).").foregroundStyle(Color.stins) } else { RandSuma(titlu: "De importat", suma: total.text, tare: true) }
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                if r.neincasate > 0 { Text("Facturi neîncasate: \(String(r.neincasate)). Nu intră la venit până nu sunt plătite.") }
                if r.necitite > 0 { Text("Încasări fără dată sau sumă corectă: \(String(r.necitite)). Adaugă-le manual.") }
            }
        }
    }

    private func rand(_ p: PropunereImport) -> some View {
        let ales = alese.contains(p.id)
        return Button { if ales { alese.remove(p.id) } else { alese.insert(p.id) } } label: {
            HStack(spacing: 13) {
                Image(systemName: ales ? "checkmark.square.fill" : p.sePoateAlege ? "square" : "minus.square").font(.title2).foregroundStyle(p.sePoateAlege ? Color.accent : Color.stins)
                VStack(alignment: .leading, spacing: 3) {
                    Text(p.client).font(.body.weight(.semibold)).foregroundStyle(Color.scris)
                    Text("\(p.data.zi) \(p.data.lunaScurta)\(p.data.an == depozit.azi.an ? "" : " \(p.data.an)"), \(p.document), \(p.mod == .numerar ? "numerar" : "prin bancă")").font(.subheadline).foregroundStyle(Color.stins)
                    if let n = nota(p.stare) { Chip(n, .neutru) }
                }.multilineTextAlignment(.leading)
                Spacer(minLength: 8)
                Text(p.suma.text).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(p.sePoateAlege ? Color.scris : Color.stins).lineLimit(1).layoutPriority(1)
            }.contentShape(.rect).accessibilityElement(children: .combine)
        }
        .buttonStyle(.plain).disabled(!p.sePoateAlege).accessibilityAddTraits(ales ? .isSelected : [])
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
            catch { eroare = mesajOblio(error) }
        }
    }
    private func conecteaza() async throws {
        email = email.trimmingCharacters(in: .whitespacesAndNewlines); cheie = cheie.trimmingCharacters(in: .whitespacesAndNewlines)
        let gasite = try await client.firme(token: client.autentifica(email: email, cheie: cheie))
        if gasite.count == 1 { try salveaza(gasite[0]) } else { firme = gasite }
    }
    private func salveaza(_ f: FirmaOblio) throws {
        let c = ContOblio(email: email, cheie: cheie, firma: f)
        try depozit.puneContOblio(c)
        cont = c; cheie = ""; firme = []
        Task { try? await depozit.reiaFacturi(); await depozit.aduOdataDinOblio() }
    }
    private func cauta(_ c: ContOblio) async throws {
        rezultat = nil; alese = []; gasiteInOblio = nil
        let t = try await client.autentifica(email: c.email, cheie: c.cheie)
        let f = try await client.facturi(token: t, cif: c.firma.cif, de: Zi(ImportOblio.ani(depozit.azi).lowerBound - 2, 1, 1), pana: depozit.azi)
        guard depozit.evidenta != nil else { return }
        depozit.primesteFacturi(FacturaOblio.recente(f, azi: depozit.azi)); gasiteInOblio = f; arata(f)
    }
    private func citeste(_ f: [FacturaOblio]) -> ImportOblio { ImportOblio(f, registru: depozit.evidenta?.registru ?? Registru(), ani: an == 0 ? ImportOblio.ani(depozit.azi) : an...an, azi: depozit.azi) }
    private func arata(_ f: [FacturaOblio]) { let r = citeste(f); rezultat = r; alese = Set(r.propuneri.filter { $0.stare == .noua }.map(\.id)) }
    private func importa() {
        guard let r = rezultat else { return }
        do {
            let a = try depozit.adu("o încasare", "încasări") { try $0.importa(r.propuneri.filter { alese.contains($0.id) }) }
            depozit.oblioVazut()
            if let a { drum.registru(a.luna.an, a.luna.luna, spune: a.text) }
            inchide()
        }
        catch { eroare = error.localizedDescription }
    }
    private func deconecteaza() {
        do { try depozit.puneContOblio(nil); cont = nil; rezultat = nil; gasiteInOblio = nil; alese = []; email = ""; cheie = "" }
        catch { eroare = error.localizedDescription }
    }
}

private struct BaraImport: ViewModifier {
    let arata: Bool, cate: Int, lucreaza: Bool, importa: () -> Void
    func body(content: Content) -> some View {
        if arata { content.baraJos { ButonPlin("Importă " + numarat(cate, "o încasare", "încasări"), "checkmark", merge: lucreaza, id: "importa", importa).disabled(cate == 0) } } else { content }
    }
}
