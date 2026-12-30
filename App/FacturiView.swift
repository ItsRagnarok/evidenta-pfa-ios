import SwiftUI
import EvidentaCore

func zile(_ n: Int) -> String { n == 1 ? "o zi" : (1...19).contains(n % 100) ? "\(n) zile" : "\(n) de zile" }

/// Lista deschisă din Acasă sau din Registru.
struct FacturiView: View {
    @Environment(\.dismiss) private var inchide
    @Environment(Depozit.self) private var depozit
    var body: some View { NavigationStack { Group { if depozit.cont.pornit { ToateFacturile() } else { FacturiLista() } }.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } } } }
}

struct Chip: View {
    let text: String
    var fond = Color.portocaliu
    init(_ text: String, _ fond: Color = .portocaliu) { self.text = text; self.fond = fond }
    var body: some View { Text(text).font(.caption.bold()).foregroundStyle(Color.cerneala).padding(.horizontal, 8).padding(.vertical, 3).background(fond, in: .rect(cornerRadius: 7)) }
}

private struct FaraOblio: View {
    @State private var leaga = false
    let gata: () -> Void
    var body: some View {
        Section { Button("Leagă Oblio") { leaga = true }.sheet(isPresented: $leaga, onDismiss: gata) { OblioView() } } header: { Text("Leagă întâi Oblio") } footer: { Text("Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată.") }
    }
}

struct FacturiLista: View {
    @Environment(Depozit.self) private var depozit
    @State private var lucreaza = false
    @State private var legat = true
    @State private var eroare: String?
    var body: some View {
        List {
            if depozit.facturi == nil {
                if !legat { FaraOblio { reia() } } else if lucreaza { HStack { Spacer(); ProgressView(); Spacer() } } else { Section { Button("Încearcă din nou") { reia() } } footer: { Text("Facturile nu au venit din Oblio.") } }
            } else { lista }
        }
        .navigationTitle("Facturi").navigationBarTitleDisplayMode(.inline)
        .toolbar { if depozit.facturi != nil { ToolbarItem(placement: .primaryAction) { Button("Actualizează", systemImage: "arrow.clockwise") { reia() }.disabled(lucreaza) } } }
        .alert("Oblio", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
        .onAppear { if depozit.facturi == nil { reia() } }
    }
    @ViewBuilder private var lista: some View {
        let l = depozit.deIncasat
        if l.isEmpty { Section { Label("Nimic de încasat", systemImage: "checkmark.circle") } footer: { Text("Toate facturile tale din Oblio sunt plătite.") } }
        else {
            Section { RandSuma(titlu: "De încasat", suma: "\(FacturaDeIncasat.totalLei(l).text) lei", detaliu: l.count == 1 ? "O factură emisă, neplătită încă" : "\(l.count) facturi emise, neplătite încă", tare: true) }
            Section { ForEach(l) { f in NavigationLink { FacturaView(id: f.id) } label: { rand(f) }.accessibilityIdentifier("factura-\(f.id)") } }
        }
        Section { NavigationLink("Factură nouă") { FacturaNouaView() }.fontWeight(.semibold).foregroundStyle(Color.accentColor) }
    }
    private func rand(_ f: FacturaDeIncasat) -> some View { RandDeIncasat(f: f, azi: depozit.azi) }
    private func reia() {
        guard !lucreaza else { return }
        do { legat = try depozit.contOblio() != nil } catch { eroare = mesajOblio(error); return }
        guard legat else { return }
        lucreaza = true
        Task { do { try await depozit.reiaFacturi() } catch { eroare = mesajOblio(error) }; lucreaza = false }
    }
}
/// Rândul unei facturi neplătite din Oblio.
struct RandDeIncasat: View {
    let f: FacturaDeIncasat, azi: Zi
    var body: some View {
        let z = f.intarziere(azi)
        return HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(f.client)
                Text(f.document + (f.scadenta.map { ", scadentă pe \($0.zi) \($0.lunaScurta)" + ($0.an == azi.an ? "" : " \($0.an)") } ?? "")).font(.footnote).foregroundStyle(.secondary)
                if f.dinRegistru != nil { Chip("Plătită, de marcat în Oblio", .pal) }
                else if z > 0 { Chip("Întârziată \(zile(z))") }
                else if f.inSPV == false { Chip("Netrimisă în SPV") }
                else if f.inSPV == true { Chip("În SPV", .pal) }
            }
            Spacer(minLength: 8)
            Text(f.rest.text + (f.inLei ? "" : " \(f.moneda)")).fontWeight(.semibold).monospacedDigit()
        }
    }
}

struct FacturaView: View {
    let id: String
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var data = Date()
    @State private var mod = Mod.banca
    @State private var suma = ""
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var pregatita = false

    var body: some View {
        let f = depozit.deIncasat.first { $0.id == id }, o = depozit.facturi?.first { $0.id == id }
        Form {
            if let f { neplatita(f) }
            else if let o {
                Section { LabeledContent("Client", value: o.client); LabeledContent("Stare", value: "Plătită"); if o.inSPV == false { trimite(o.serie, o.numar) } }
            } else { Text("Factura nu mai e în listă.").foregroundStyle(.secondary) }
        }
        .navigationTitle(o?.document ?? "Factură").navigationBarTitleDisplayMode(.inline).navigationBarBackButtonHidden(lucreaza).interactiveDismissDisabled(lucreaza)
        .alert("Factură", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
        .onAppear { if !pregatita { pregatita = true; data = depozit.azi.date; suma = f?.rest.text ?? "" } }
    }
    @ViewBuilder private func neplatita(_ f: FacturaDeIncasat) -> some View {
        let z = f.intarziere(depozit.azi)
        Section {
            LabeledContent("Client", value: f.client)
            LabeledContent(f.rest == f.total ? "De plată" : "Rest din \(f.total.text)", value: "\(f.rest.text) \(f.inLei ? "lei" : f.moneda)")
            if let e = f.emisa { LabeledContent("Emisă", value: scris(e)) }
            if let s = f.scadenta { LabeledContent("De plătit până la", value: scris(s)) }
            if z > 0 { LabeledContent("Întârzie", value: zile(z)) }
            if let l = f.link, let u = URL(string: l) { Link(destination: u) { Label("Deschide factura", systemImage: "safari") } }
            if f.inSPV == false { trimite(f.serie, f.numar) }
            if f.dinRegistru == nil { ShareLink(item: f.mesaj(nume: depozit.evidenta?.nume ?? "")) { Label("Trimite un mesaj de reamintire", systemImage: "square.and.arrow.up") } }
        }
        if let r = f.dinRegistru {
            Section { buton("Marchează în Oblio") { marcheaza(IncasareOblio(serie: f.serie, numar: f.numar, data: r.data, suma: r.suma, mod: r.mod, document: f.document)) } } footer: { Text("Plata de \(r.suma.text) lei din \(scris(r.data)) e deja în registru. Mai trebuie marcată în Oblio.") }
        } else if !f.inLei {
            Section { Avertisment("Factura e în \(f.moneda). Când se plătește, adaugă încasarea din Registru, în lei la cursul BNR, și marcheaz-o în Oblio.") }
        } else {
            Section {
                DatePicker("Data plății", selection: $data, in: ...depozit.azi.date, displayedComponents: .date)
                CampBani(titlu: "Suma, lei", text: $suma)
                Picker("Cum s-a plătit", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }.pickerStyle(.segmented)
                buton("Trece încasarea") { incaseaza(f) }
            } header: { Text("A fost plătită") } footer: { Text("Intră în registru ca venit și se marchează încasată în Oblio.") }
        }
        Section { Avertisment("O factură greșită se corectează sau se stornează din Oblio.") }
    }
    private func scris(_ z: Zi) -> String { "\(z.zi) \(z.numeLuna) \(z.an)" }
    private func buton(_ t: String, _ f: @escaping () -> Void) -> some View { Button(action: f) { HStack { Text(t).fontWeight(.semibold); if lucreaza { Spacer(); ProgressView() } } }.disabled(lucreaza) }
    private func trimite(_ serie: String, _ numar: String) -> some View {
        Button { lucreaza = true; Task {
            do {
                if let c = try depozit.contOblio() {
                    let client = ClientOblio.curent, s = try await client.trimiteSPV(token: client.autentifica(email: c.email, cheie: c.cheie), cif: c.firma.cif, serie: serie, numar: numar)
                    try? await depozit.reiaFacturi()
                    if !s.trimisa { eroare = "Factura nu a ajuns în SPV. \(s.text)" }
                }
            } catch { eroare = mesajOblio(error) }
            lucreaza = false
        } } label: { Label("Trimite în SPV", systemImage: "paperplane") }.disabled(lucreaza)
    }
    private func incaseaza(_ f: FacturaDeIncasat) {
        guard let s = Bani(text: suma), s > .zero else { eroare = "Scrie suma primită."; return }
        guard s <= f.rest else { eroare = "Suma e mai mare decât restul de plată, \(f.rest.text) lei."; return }
        let z = Zi(data), m = mod
        do { _ = try depozit.modifica { try $0.incasare(data: z, document: f.document, explicatie: f.client.isEmpty ? "Client" : f.client, suma: s, mod: m) } } catch { eroare = error.localizedDescription; return }
        marcheaza(IncasareOblio(serie: f.serie, numar: f.numar, data: z, suma: s, mod: m, document: f.document))
    }
    private func marcheaza(_ i: IncasareOblio) {
        lucreaza = true
        Task { let m = await depozit.marcheaza([i]); lucreaza = false; if let m { eroare = m } else { inapoi() } }
    }
}

struct FacturaNouaView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var serii: [SerieOblio]?
    @State private var clienti: [ClientFactura] = []
    @State private var client = ClientFactura(nume: "", nou: true)
    @State private var descriere = ""
    @State private var suma = ""
    @State private var scadenta = Date()
    @State private var serie = ""
    @State private var spv = true
    @State private var cheie = UUID().uuidString
    /// Trimisă, dar fără răspuns: până nu aflăm dacă s-a emis, nu se schimbă nimic la ea.
    @State private var asteapta: FacturaNoua?
    @State private var stiute: Set<String> = []
    @State private var deConfirmat: FacturaNoua?
    @State private var gata: String?
    @State private var eroare: String?
    @State private var lucreaza = false

    var body: some View {
        Form {
            if let n = asteapta { verificare(n) }
            else if let s = serii { formular(s) }
            else if lucreaza { HStack { Spacer(); ProgressView(); Spacer() } }
            else { Button("Încearcă din nou") { incarca() } }
        }
        .navigationTitle("Factură nouă").navigationBarTitleDisplayMode(.inline).navigationBarBackButtonHidden(lucreaza).interactiveDismissDisabled(lucreaza || !descriere.isEmpty)
        .onAppear { if serii == nil { scadenta = depozit.azi.plus(15).date; incarca() } }
        .alert("Emiți factura?", isPresented: Binding(get: { deConfirmat != nil }, set: { if !$0 { deConfirmat = nil } }), presenting: deConfirmat) { n in
            Button("Emite") { emite(n) }; Button("Renunță", role: .cancel) {}
        } message: { n in Text("\(n.client.nume), \(n.suma.text) lei. După emitere se corectează doar prin stornare, din Oblio.") }
        .background { Color.clear.alert("Factură", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") } }
        .background { Color.clear.alert("Factură", isPresented: Binding(get: { gata != nil }, set: { if !$0 { gata = nil } })) { Button("Gata") { inapoi() } } message: { Text(gata ?? "") } }
    }
    @ViewBuilder private func verificare(_ n: FacturaNoua) -> some View {
        Section { Avertisment("Oblio nu a răspuns, deci nu știm dacă factura s-a emis. Verifică: dacă există deja, o arătăm, iar dacă nu, se emite acum. Nu iese de două ori.") }
        Section { LabeledContent("Client", value: n.client.nume); LabeledContent("Pentru ce", value: n.descriere); LabeledContent("Suma", value: "\(n.suma.text) lei") }
        Section { Button("Verifică factura") { emite(n) }.fontWeight(.semibold).disabled(lucreaza) }
    }
    @ViewBuilder private func formular(_ s: [SerieOblio]) -> some View {
        Section("Client") {
            if !client.nou {
                LabeledContent(client.cif.isEmpty ? "Din Oblio" : client.cif, value: client.nume)
                Button("Alege alt client") { client = ClientFactura(nume: "", nou: true) }
            } else {
                TextField("Numele clientului", text: $client.nume).accessibilityIdentifier("nume-client")
                ForEach(gasiti, id: \.self) { x in
                    Button { client = x } label: { VStack(alignment: .leading, spacing: 2) { Text(x.nume).foregroundStyle(Color.primary); Text([x.cif, x.oras].filter { !$0.isEmpty }.joined(separator: ", ")).font(.footnote).foregroundStyle(.secondary) } }.accessibilityIdentifier("client-\(x.nume)")
                }
                if client.nume.count >= 2 {
                    TextField("CUI, dacă e firmă", text: $client.cif).textInputAutocapitalization(.characters).autocorrectionDisabled()
                    if client.cif.isEmpty { TextField("Județ", text: $client.judet); TextField("Localitate", text: $client.oras); TextField("Adresă", text: $client.adresa) }
                }
            }
        }
        Section("Factura") {
            TextField("Pentru ce", text: $descriere).accessibilityIdentifier("pentru-ce")
            CampBani(titlu: "Suma, lei", text: $suma)
            DatePicker("De plătit până la", selection: $scadenta, in: depozit.azi.date..., displayedComponents: .date)
            if s.count > 1 { Picker("Seria", selection: $serie) { ForEach(s, id: \.nume) { Text("\($0.nume) \($0.urmatorul)").tag($0.nume) } } }
            else if let x = s.first { LabeledContent("Numărul, pus de Oblio", value: "\(x.nume) \(x.urmatorul)") }
            Toggle("Trimite și în SPV", isOn: $spv)
        }
        Section {
            Button { pregateste() } label: { HStack { Text("Emite factura").fontWeight(.semibold); if lucreaza { Spacer(); ProgressView() } } }.disabled(lucreaza).accessibilityIdentifier("emite")
        } footer: { Text("Se emite în contul tău Oblio, cu datele firmei de acolo. Venitul intră în registru abia când e plătită.") }
    }
    private var gasiti: [ClientFactura] {
        func simplu(_ s: String) -> String { s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "ro_RO")) }
        let c = simplu(client.nume.trimmingCharacters(in: .whitespaces))
        guard c.count >= 2 || clienti.count <= 5 else { return [] }
        return Array(clienti.filter { c.isEmpty || simplu($0.nume).contains(c) || simplu($0.cif).contains(c) }.prefix(5))
    }
    private func pregateste() {
        let n = FacturaNoua(client: client, descriere: descriere, suma: Bani(text: suma) ?? .zero, emisa: depozit.azi, scadenta: Zi(scadenta), serie: serie, cheie: cheie)
        if let l = n.lipsa { eroare = l } else { deConfirmat = n }
    }
    private func incarca() {
        lucreaza = true
        Task {
            do {
                guard let c = try depozit.contOblio() else { throw EroareOblio.refuz("Leagă întâi contul Oblio, din Registru.") }
                let o = ClientOblio.curent, t = try await o.autentifica(email: c.email, cheie: c.cheie)
                let s = try await o.serii(token: t, cif: c.firma.cif)
                clienti = try await o.clienti(token: t, cif: c.firma.cif).sorted { $0.nume.localizedCaseInsensitiveCompare($1.nume) == .orderedAscending }
                serie = s.first?.nume ?? ""; serii = s
            } catch { eroare = mesajOblio(error) }
            lucreaza = false
        }
    }
    private func emite(_ n: FacturaNoua) {
        lucreaza = true
        Task {
            do { try await trimite(n) } catch { eroare = mesajOblio(error) }
            lucreaza = false
        }
    }
    private func trimite(_ n: FacturaNoua) async throws {
        guard let c = try depozit.contOblio() else { throw EroareOblio.refuz("Contul Oblio nu mai e legat.") }
        try await depozit.reiaFacturi()
        let facturi = depozit.facturi ?? [], o = ClientOblio.curent
        var e: FacturaEmisa?
        if asteapta != nil { e = n.regasita(facturi, stiute: stiute).map { FacturaEmisa($0) } } else { stiute = Set(facturi.map(\.id)) }
        let t = try await o.autentifica(email: c.email, cheie: c.cheie)
        if e == nil {
            do { e = try await o.emite(token: t, cif: c.firma.cif, n) }
            catch EroareOblio.refuz(let m) { asteapta = nil; cheie = UUID().uuidString; throw EroareOblio.refuz(m) }
            catch { asteapta = n; throw EroareOblio.refuz("Oblio nu a răspuns. Apasă Verifică factura ca să aflăm dacă s-a emis.") }
        }
        guard let e else { return }
        cheie = UUID().uuidString
        var problema: String?
        if spv { do { let s = try await o.trimiteSPV(token: t, cif: c.firma.cif, serie: e.serie, numar: e.numar); if !s.trimisa { problema = s.text } } catch { problema = mesajOblio(error) } }
        try? await depozit.reiaFacturi()
        if let problema { gata = "Factura \(e.document) e emisă, dar nu a ajuns în SPV. \(problema) O poți trimite din factura ei." } else { gata = "Factura \(e.document) e emisă" + (spv ? " și trimisă în SPV." : ".") }
    }
}
