import SwiftUI
import EvidentaCore

func zile(_ n: Int) -> String { numarat(n, "o zi", "zile") }

/// O factură din listă, oriunde ar fi făcută: aici sau în Oblio.
struct FacturaDeschisa: View {
    let id: String
    var body: some View { if id.hasPrefix("tc-") { DocumentView(id: String(id.dropFirst(3))) } else { FacturaView(id: id) } }
}

private struct FaraOblio: View {
    @State private var leaga = false
    let gata: () -> Void
    var body: some View {
        Section { Button("Leagă Oblio") { leaga = true }.sheet(isPresented: $leaga, onDismiss: gata) { OblioView() } } header: { Text("Leagă întâi Oblio") } footer: { Text("Facturile se emit și se păstrează în contul tău Oblio. Îl legi o singură dată.") }
    }
}

struct FacturiLista: View {
    @Environment(\.depozit) private var depozit
    @State private var lucreaza = false
    @State private var legat = true
    @State private var eroare: String?
    var body: some View {
        List {
            Group {
                if depozit.facturi == nil {
                    if !legat { FaraOblio { reia() } } else if lucreaza { HStack { Spacer(); ProgressView(); Spacer() } } else { Section { Button("Încearcă din nou") { reia() } } footer: { Text("Facturile nu au venit din Oblio.") } }
                } else { lista }
            }.listRowBackground(Color.card)
        }
        .fondulListei().navigationTitle("Facturi din Oblio").navigationBarTitleDisplayMode(.inline)
        .toolbar { if depozit.facturi != nil { ToolbarItem(placement: .primaryAction) { Button("Actualizează", systemImage: "arrow.clockwise") { reia() }.disabled(lucreaza) } } }
        .alerta("Oblio", $eroare)
        .onAppear { if depozit.facturi == nil { reia() } }
    }
    @ViewBuilder private var lista: some View {
        let l = depozit.deIncasat.filter { !$0.id.hasPrefix("tc-") }
        if l.isEmpty { Section { Label("Nimic de încasat", systemImage: "checkmark.circle") } footer: { Text("Toate facturile tale din Oblio sunt plătite.") } }
        else {
            Section { RandSuma(titlu: "De încasat", suma: "\(FacturaDeIncasat.totalLei(l).text) lei", detaliu: numarat(l.count, "O factură emisă, neplătită încă", "facturi emise, neplătite încă"), tare: true) }
            Section { ForEach(l) { f in NavigationLink { FacturaView(id: f.id) } label: { rand(f) }.accessibilityIdentifier("factura-\(f.id)") } }
        }
        Section { NavigationLink("Factură nouă") { FacturaNouaView() }.fontWeight(.semibold).foregroundStyle(Color.accent) }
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
        Rand(f.client, f.document + (f.scadenta.map { ", până pe \($0.scurt(azi))" } ?? ""), suma: f.rest.text + (f.inLei ? "" : " \(f.moneda)")) {
            Etichete {
                if f.dinRegistru != nil { Chip(f.deLuat > .zero ? "Încasată parțial, de marcat în Oblio" : "Plătită, de marcat în Oblio", .pal) } else if z > 0 { Chip("Întârzie \(zile(z))") }
                if f.inSPV == false { Chip("Netrimisă în SPV", .atentie) } else if f.inSPV == true { Chip("În SPV", .bine) }
            }.padding(.top, 3)
        }
    }
}

struct FacturaView: View {
    let id: String
    @Environment(\.depozit) private var depozit
    @State private var data = Date()
    @State private var mod = Mod.banca
    @State private var suma = ""
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var eroareFoaie: String?

    @State private var incaseazaAcum = false
    @State private var intrebare: Intrebare?
    /// Ce nu a mers în Oblio; se spune după ce s-a închis foaia.
    @State private var ramas: String?

    var body: some View {
        let f = depozit.deIncasat.first { $0.id == id }, o = depozit.facturi?.first { $0.id == id }
        List {
            if let f { Capul(client: f.client, suma: f.rest, moneda: f.inLei ? "lei" : f.moneda, detaliu: detaliu(f)); Group { neplatita(f) }.listRowBackground(Color.card) }
            else if let o {
                Capul(client: o.client, suma: o.sumaTotala, moneda: o.valuta, detaliu: "Plătită")
                if o.inSPV == false { Section { trimite(o.serie, o.numar) }.listRowBackground(Color.card) }
            } else { Section { Text("Factura nu mai e în listă.").foregroundStyle(Color.stins) }.listRowBackground(Color.card) }
        }
        .fondulListei()
        .navigationTitle(o.map { "Factura \($0.document)" } ?? "Factură").navigationBarTitleDisplayMode(.inline).navigationBarBackButtonHidden(lucreaza).interactiveDismissDisabled(lucreaza)
        .alerta("Factură", $eroare)
        .modifier(BaraIncasare(titlu: f == nil || f?.inLei == false && f?.dinRegistru == nil ? nil : f?.dinRegistru == nil ? "Trece încasarea" : "Marchează în Oblio", merge: lucreaza) { if let f { apasa(f) } })
        .sheet(isPresented: $incaseazaAcum, onDismiss: { if let m = ramas { ramas = nil; eroare = m } }) { if let f { foaia(f) } }
        .toolbar(.hidden, for: .tabBar)
    }
    private func detaliu(_ f: FacturaDeIncasat) -> String {
        let z = f.intarziere(depozit.azi)
        return (z > 0 ? "Întârzie \(zile(z))" : f.scadenta.map { "De plătit până pe \($0.text)" } ?? "Neplătită") + (f.rest == f.total ? "" : ". Rest din \(f.total.text)")
    }
    private func apasa(_ f: FacturaDeIncasat) {
        if let r = f.dinRegistru { marcheaza(IncasareOblio(serie: f.serie, numar: f.numar, data: r.data, suma: r.suma, mod: r.mod, document: f.document)) } else {
            // De fiecare dată din nou: după o plată parțială, restul e altul.
            suma = f.rest.text; data = depozit.azi.date; eroareFoaie = nil; incaseazaAcum = true
        }
    }
    @ViewBuilder private func neplatita(_ f: FacturaDeIncasat) -> some View {
        Section("Unde a ajuns") {
            VStack(alignment: .leading, spacing: 14) {
                Pas(nr: 1, titlu: "Emisă", detaliu: f.emisa?.text ?? "în Oblio", gata: true)
                Pas(nr: 2, titlu: "Trimisă în SPV", detaliu: f.inSPV == true ? "Din Oblio" : f.inSPV == nil ? "Oblio nu ne-a spus" : depozit.netrimise.first { $0.id == f.id }.map { "Până pe \($0.termen.zi) \($0.termen.numeLuna)" } ?? "Încă nu", gata: f.inSPV == true)
                Pas(nr: 3, titlu: "Încasată", detaliu: f.dinRegistru.map { "Plata de \($0.suma.text) lei din \($0.data.text) e deja în registru. Mai trebuie marcată în Oblio." } ?? "Când vin banii, o treci aici", gata: false)
            }.padding(.vertical, 6)
            if f.inSPV == false { trimite(f.serie, f.numar) }
        }
        Section {
            if let l = f.link, let u = URL(string: l) { Link(destination: u) { Rand("Deschide factura", "În Oblio, ca PDF", simbol: "doc.richtext", sageata: true) } }
            if f.dinRegistru == nil { ShareLink(item: f.mesaj(nume: depozit.evidenta?.nume ?? "")) { Rand("Amintește-i clientului", "Un mesaj politicos, gata scris", simbol: "paperplane", sageata: true) }.accessibilityIdentifier("aminteste") }
        } footer: { Text(f.inLei || f.dinRegistru != nil ? "O factură greșită se corectează sau se stornează din Oblio." : "Factura e în \(f.moneda). Când se plătește, adaugă încasarea cu butonul Adaugă, în lei la cursul BNR, și marcheaz-o în Oblio.") }
    }
    private func foaia(_ f: FacturaDeIncasat) -> some View {
        FoaieIncasare(titlu: "\(f.client), \(f.document)", suma: $suma, data: $data, mod: $mod, azi: depozit.azi, merge: lucreaza, subsol: "Intră în registru ca venit și se marchează încasată în Oblio.", eroare: $eroareFoaie) { EmptyView() } trece: { incaseaza(f) }.intrebare($intrebare)
    }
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
        guard let s = Bani(text: suma), s > .zero else { eroareFoaie = "Scrie suma primită."; return }
        guard s <= f.rest else { eroareFoaie = "Suma e mai mare decât restul de plată, \(f.rest.text) lei."; return }
        depozit.dinExtras(f.client, s, f.emisa, mod, intreaba: { intrebare = $0 }, leaga: { o in
            depozit.cuLuna(o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o", intreaba: { intrebare = $0 }) { deschide in fa { try await depozit.leaga(o, de: f, redeschide: deschide) } }
        }) { alta in
            let z = Zi(data), m = mod
            depozit.cuLuna(z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o", intreaba: { intrebare = $0 }) { deschide in
                fa { try await depozit.incaseaza(f, BaniPrimiti(suma: s, lei: s, zi: z, mod: m, alta: alta, redeschide: deschide)) }
            }
        }
    }
    /// Foaia se închide când încasarea e în registru; ce nu a mers în Oblio se spune lângă factură.
    private func fa(_ f: @escaping @MainActor () async throws -> String?) {
        guard !lucreaza else { return }
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do { ramas = try await f(); incaseazaAcum = false } catch { eroareFoaie = error.localizedDescription }
        }
    }
    private func marcheaza(_ i: IncasareOblio) {
        lucreaza = true
        Task { let m = await depozit.marcheaza([i]); lucreaza = false; if let m { eroare = m } }
    }
}

/// Capul albastru al unei facturi: cine, cât și până când.
struct Capul: View {
    let client: String, suma: Bani
    var moneda = "lei"
    let detaliu: String
    var foaie: Color?
    var body: some View {
        Section {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) { Text(client).font(.headline); SumaMare(suma: suma.fara, marime: 38, moneda: moneda, semn: suma < .zero ? "−" : ""); Text(detaliu).font(.subheadline) }.accessibilityElement(children: .combine)
                Spacer(minLength: 0); if let foaie { FoaieMica(culoare: foaie) }
            }.foregroundStyle(.white).padding(.vertical, 8)
        }.listRowBackground(Color.cobalt)
    }
}
private struct BaraIncasare: ViewModifier {
    let titlu: String?, merge: Bool, actiune: () -> Void
    func body(content: Content) -> some View { if let titlu { content.baraJos { ButonPlin(titlu, "banknote", merge: merge, actiune) } } else { content } }
}
/// „A plătit?”: suma, cum și când. Aceeași foaie pentru facturile de aici și pentru cele din Oblio.
struct FoaieIncasare<E: View>: View {
    let titlu: String
    @Binding var suma: String
    @Binding var data: Date
    @Binding var mod: Mod
    let azi: Zi, merge: Bool, moneda: String, subsol: String
    @Binding var eroare: String?
    let inPlus: E, trece: () -> Void
    @Environment(\.dismiss) private var inchide
    init(titlu: String, suma: Binding<String>, data: Binding<Date>, mod: Binding<Mod>, azi: Zi, merge: Bool, moneda: String = "lei", subsol: String, eroare: Binding<String?>, @ViewBuilder inPlus: () -> E, trece: @escaping () -> Void) {
        self.titlu = titlu; _suma = suma; _data = data; _mod = mod; self.azi = azi; self.merge = merge; self.moneda = moneda; self.subsol = subsol; _eroare = eroare; self.inPlus = inPlus(); self.trece = trece
    }
    var body: some View {
        NavigationStack {
            Form {
                Section { CampSuma(titlu: "Suma, \(moneda)", text: $suma) }.listRowBackground(Color.clear)
                Section {
                    Picker("Cum s-a plătit", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }.pickerStyle(.segmented)
                    DatePicker("Data plății", selection: $data, in: ...max(azi.date, data), displayedComponents: .date)
                    inPlus
                } footer: { Text(subsol) }.listRowBackground(Color.card)
            }
            .fondulListei().scrollDismissesKeyboard(.interactively)
            .navigationTitle("A plătit?").navigationSubtitle(titlu).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", systemImage: "xmark", role: .cancel) { inchide() }.disabled(merge) } }
            .baraJos { ButonPlin("Trece încasarea", "checkmark", merge: merge, id: "trece", trece) }
            .alerta("Nu a mers", $eroare)
        }
        // A trecut miezul nopții cu foaia deschisă: o dată neatinsă devine cea de azi.
        .onChange(of: azi) { v, n in if Zi(data) == v { data = n.date } }
        .interactiveDismissDisabled(merge).presentationDetents([.fraction(0.7), .large]).presentationDragIndicator(.visible)
    }
}

struct FacturaNouaView: View {
    var cuInchide = false
    @Environment(\.depozit) private var depozit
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
        continut
            .fondulListei().toolbar { if cuInchide { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inapoi() }.disabled(lucreaza) } } }
            .navigationTitle("Factură nouă în Oblio").navigationBarTitleDisplayMode(.inline).navigationBarBackButtonHidden(lucreaza).interactiveDismissDisabled(lucreaza || !descriere.isEmpty)
            .onAppear { if serii == nil { scadenta = depozit.azi.plus(15).date; incarca() } }
            .background { intrebarea }
            .background { Color.clear.alerta("Factură", $eroare) }
            .background { Color.clear.alert("Factură", isPresented: arataGata) { Button("Gata") { inapoi() } } message: { Text(gata ?? "") } }
    }
    private var continut: some View {
        Form {
            Group {
                if let n = asteapta { verificare(n) }
                else if let s = serii { formular(s) }
                else if lucreaza { HStack { Spacer(); ProgressView(); Spacer() } }
                else { Button("Încearcă din nou") { incarca() } }
            }.listRowBackground(Color.card)
        }
    }
    private var arataGata: Binding<Bool> { Binding(get: { gata != nil }, set: { if !$0 { gata = nil } }) }
    private var arataConfirmarea: Binding<Bool> { Binding(get: { deConfirmat != nil }, set: { if !$0 { deConfirmat = nil } }) }
    private var intrebarea: some View {
        Color.clear.alert("Emiți factura?", isPresented: arataConfirmarea, presenting: deConfirmat) { n in
            Button("Emite") { emite(n) }; Button("Renunță", role: .cancel) {}
        } message: { n in Text("\(n.client.nume), \(n.suma.text) lei. După emitere se corectează doar prin stornare, din Oblio.") }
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
                    Button { client = x } label: { VStack(alignment: .leading, spacing: 2) { Text(x.nume).foregroundStyle(Color.scris); Text([x.cif, x.oras].filter { !$0.isEmpty }.joined(separator: ", ")).font(.footnote).foregroundStyle(Color.stins) } }.accessibilityIdentifier("client-\(x.nume)")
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
