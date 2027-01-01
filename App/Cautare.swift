import SwiftUI
import EvidentaCore

/// Caută peste tot: facturi, clienți, registru, întrebări și locuri din aplicație.
struct Cautare: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    @Environment(\.abonament) private var abonament
    @Environment(\.dismiss) private var inchide
    @State private var text = ""
    @State private var cauta = true
    /// Se iau la deschidere și dispar odată cu foaia, deci nu rămân după ieșirea din cont.
    @State private var facturi: [DocumentFactura] = []
    @State private var clienti: [ParteFactura] = []
    /// Cât vin paginile mai vechi, și dacă au venit toate.
    @State private var vin = false
    @State private var toate = true
    @State private var operatiune: IdOperatiune?

    private var c: String { simplu(text) }
    private func are(_ s: String...) -> Bool { s.contains { simplu($0).contains(c) } }
    /// Suma se găsește și scrisă fără punctul de la mii.
    private func areSuma(_ b: Bani) -> Bool { are(b.text, b.text.replacingOccurrences(of: ".", with: "")) }

    var body: some View {
        NavigationStack {
            List {
                if c.count < 2 { loc(Array(Loc.allCases.prefix(6))) } else { rezultate }
            }
            .fondulListei().headerProminence(.standard).listSectionSpacing(8)
            .searchable(text: $text, isPresented: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Client, factură, sumă sau întrebare")
            .autocorrectionDisabled()
            .navigationTitle("Caută").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } }
        }
        .sheet(item: $operatiune) { OperatiuneView(id: $0.id) }
        .task { await ia() }
    }
    @ViewBuilder private var rezultate: some View {
        let f = facturi.filter { are($0.document, $0.client) || areSuma(Bani($0.total)) }.prefix(5), o = oblio, k = clienti.filter { are($0.nume, $0.cui, $0.oras) }.prefix(4)
        let r = (depozit.evidenta?.registru.operatiuni ?? []).reversed().filter { are($0.explicatie, $0.document) || areSuma($0.suma) }.prefix(6)
        let s = intrebari, l = Loc.allCases.filter { are($0.nume) }.prefix(4)
        Group {
            if !f.isEmpty || !o.isEmpty {
                Section("Facturi") {
                    ForEach(f) { x in NavigationLink { DocumentView(id: x.id) } label: { Rand("\(x.document), \(x.client)", x.eticheta(depozit.azi) ?? x.numeTip, simbol: "doc.text", suma: Bani(x.total).text) } }
                    ForEach(o) { x in NavigationLink { FacturaDeschisa(id: x.id) } label: { Rand("\(x.document), \(x.client)", "De încasat, din Oblio", simbol: "doc.text", suma: x.rest.text) } }
                }
            }
            if !k.isEmpty { Section("Clienți") { ForEach(k, id: \.id) { x in NavigationLink { ClientFacturaView(client: x) } label: { Rand(x.nume, x.detaliu, simbol: "person.crop.circle") } } } }
            if !r.isEmpty { Section("Registru") { ForEach(r) { x in Button { operatiune = IdOperatiune(id: x.id) } label: { Rand(x.explicatie, "\(x.data.text), \(x.document)", simbol: x.fel.esteIncasare ? "arrow.down.to.line" : "banknote", nuanta: x.fel.esteIncasare ? .pal : .neutru, suma: x.sumaCuSemn, culoareSuma: x.plus ? .accent : .scris) }.buttonStyle(.plain) } } }
            if let x = k.first {
                Section("Ce poți face") { Button { drum.facturaNoua(depozit, abonament, PornireFactura(client: x)) } label: { Rand("Factură nouă pentru \(x.nume)", "Cu datele lui deja puse", simbol: "doc.badge.plus", nuanta: .urgent, sageata: true) }.buttonStyle(.plain) }
            }
            if !s.isEmpty { Section("Cum fac?") { ForEach(s) { x in NavigationLink { SubiectView(subiect: x) } label: { Rand(x.titlu, simbol: x.simbol) } } } }
        }.listRowBackground(Color.card)
        if !l.isEmpty { loc(Array(l)) }
        if f.isEmpty, o.isEmpty, k.isEmpty, r.isEmpty, s.isEmpty, l.isEmpty {
            if vin { ContentUnavailableView("Caut și în facturile mai vechi", systemImage: "magnifyingglass").listRowBackground(Color.clear) }
            else { ContentUnavailableView("Nimic găsit", systemImage: "magnifyingglass", description: Text("Încearcă alt nume sau altă sumă." + (toate ? "" : " Facturile mai vechi nu au venit toate; le găsești în Facturi."))).listRowBackground(Color.clear) }
        }
    }
    private var oblio: [FacturaDeIncasat] { Array(depozit.deIncasat.filter { !$0.id.hasPrefix("tc-") && (are($0.document, $0.client) || areSuma($0.rest)) }.prefix(4)) }
    private var intrebari: [Subiect] {
        let real = depozit.evidenta?.regim(an: depozit.azi.an) != .norma
        return Array(CumFac.grupe.flatMap(\.subiecte).filter { (real || !$0.doarReal) && $0.contine(text.trimmingCharacters(in: .whitespaces)) }.prefix(3))
    }

    private enum Loc: String, CaseIterable, Identifiable {
        case facturaNoua, incasare, plata, extras, plati, declaratie, termene, taxe, registru, verificare, oblio, setariFacturi, setari, cumFac
        var id: String { rawValue }
        var nume: String {
            switch self { case .facturaNoua: "Factură nouă"; case .incasare: "Încasare nouă"; case .plata: "Plată nouă"; case .extras: "Extras bancar"; case .plati: "Facturi și plăți"; case .declaratie: "Declarația unică"; case .termene: "Termene"; case .taxe: "Taxe"; case .registru: "Registru"; case .verificare: "Verifică registrul"; case .oblio: "Import din Oblio"; case .setariFacturi: "Setările facturilor"; case .setari: "Setări"; case .cumFac: "Cum fac?" }
        }
        var simbol: String {
            switch self { case .facturaNoua: "doc.badge.plus"; case .incasare: "arrow.down.to.line"; case .plata: "banknote"; case .extras: "building.columns"; case .plati: "arrow.left.arrow.right"; case .declaratie: "doc.text"; case .termene: "calendar"; case .taxe: "percent"; case .registru: "list.bullet"; case .verificare: "checklist"; case .oblio: "square.and.arrow.down"; case .setariFacturi, .setari: "gearshape"; case .cumFac: "questionmark.circle" }
        }
    }
    private func loc(_ l: [Loc]) -> some View {
        Section("Mergi la") { ForEach(l) { x in intra(x) } }.listRowBackground(Color.card)
    }
    @ViewBuilder private func intra(_ x: Loc) -> some View {
        let eticheta = Rand(x.nume, simbol: x.simbol)
        // În ianuarie declarația de depus e cea pe anul încheiat, iar anul ales în Taxe e și el la îndemână.
        let azi = depozit.evidenta?.anDeDeclarat(azi: depozit.azi) ?? depozit.an
        switch x {
        case .declaratie: ForEach(azi == depozit.an ? [azi] : [azi, depozit.an], id: \.self) { an in NavigationLink { DeclaratieView(an: an) } label: { Rand("\(x.nume) pe \(String(an))", simbol: x.simbol) } }
        case .termene: NavigationLink { TermeneView() } label: { eticheta }
        case .verificare: NavigationLink { VerificareView() } label: { eticheta }
        case .cumFac: NavigationLink { CumFacView() } label: { eticheta }
        case .setariFacturi: NavigationLink { FacturareView() } label: { eticheta }
        default: Button { mergi(x) } label: { eticheta }.buttonStyle(.plain)
        }
    }
    private func mergi(_ x: Loc) {
        switch x {
        case .facturaNoua: drum.facturaNoua(depozit, abonament)
        case .incasare: drum.apoi { drum.foaie = .adauga(plata: false, foto: false) }
        case .plata: drum.apoi { drum.foaie = .adauga(plata: true, foto: false) }
        case .extras: drum.cuAcces(abonament, .extras)
        case .oblio: drum.cuAcces(abonament, .oblio)
        case .plati: drum.facturi(.plati)
        case .taxe: drum.mergi(.taxe)
        case .registru: drum.registruAzi()
        case .setari: drum.apoi { drum.foaie = .setari }
        default: break
        }
    }
    private func ia() async {
        if depozit.cont.pornit, depozit.facturare == nil { try? await depozit.iaFacturare() }
        guard depozit.facturare?.gata == true else { return }
        vin = true
        if let l: ListaClienti = try? await depozit.cont.api("GET", "/facturare/clienti") { clienti = l.clienti }
        do { toate = try await depozit.toateFacturile { facturi = $0 } } catch { toate = false }
        vin = false
    }
}
func simplu(_ s: String) -> String { s.trimmingCharacters(in: .whitespaces).folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "ro_RO")) }
