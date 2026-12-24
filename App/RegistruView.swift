import SwiftUI
import QuickLook
import EvidentaCore

struct RegistruView: View {
    @Environment(Depozit.self) private var depozit
    @State private var luna = 0          // an * 12 + luna - 1; 0 = luna curentă
    @State private var deStornat: Operatiune?
    @State private var confirmaInchidere = false
    @Environment(Abonament.self) private var abonament
    @State private var oblio = false
    @State private var extras = false
    @State private var document: URL?
    @State private var modificata: Operatiune?
    @State private var deSters: Operatiune?
    @State private var eroare: String?

    private var index: Int { luna == 0 ? depozit.azi.an * 12 + depozit.azi.luna - 1 : luna }
    private var an: Int { index / 12 }
    private var l: Int { index % 12 + 1 }

    var body: some View {
        if let e = depozit.evidenta {
            let ops = e.registru.cronologic(an: an, luna: l), t = e.registru.totaluri(an: an, luna: l), inchisa = e.registru.esteInchisa(an: an, luna: l)
            NavigationStack {
                List {
                    Section {
                        HStack {
                            Button("Luna precedentă", systemImage: "chevron.left") { luna = index - 1 }
                            Spacer()
                            VStack { Text("\(Zi.luni[l - 1].capitalized) \(String(an))").font(.headline); Text(inchisa ? "lună închisă" : "lună deschisă").font(.footnote).foregroundStyle(.secondary) }
                            Spacer()
                            Button("Luna următoare", systemImage: "chevron.right") { luna = index + 1 }
                        }.labelStyle(.iconOnly).buttonStyle(.borderless).frame(minHeight: 44)
                        HStack(spacing: 10) {
                            total("Încasări", t.incasari.suma, .cobalt, .white); total("Plăți", t.plati.suma, .pal, .cerneala)
                        }.listRowSeparator(.hidden)
                    }
                    Section {
                        ForEach(ops.reversed()) { o in
                            randActiv(o, e)
                        }
                        if ops.isEmpty { ContentUnavailableView("Nimic în această lună", systemImage: "tray", description: Text("Adaugă prima încasare sau plată cu butonul de jos.")) }
                    } footer: { if !ops.isEmpty { Text(inchisa ? "Luna e închisă. Trage spre stânga ca să stornezi." : "Apasă pe o operațiune ca să o modifici. Trage spre stânga ca să o ștergi sau să o stornezi.") } }
                }
                .navigationTitle("Registru")
                .toolbar {
                    Menu("Acțiuni", systemImage: "ellipsis") {
                        Button("Importă extrasul bancar", systemImage: "building.columns") { abonament.cuAcces { extras = true } }
                        Button("Importă din Oblio", systemImage: "square.and.arrow.down") { abonament.cuAcces { oblio = true } }
                        if let u = DocumentPDF.registru(e, an: an, luna: l) { ShareLink("Registrul lunii (PDF)", item: u) }
                        if let u = fisierCSV(e) { ShareLink("Exportă luna (CSV)", item: u) }
                        if !inchisa { Button("Închide luna", systemImage: "lock") { confirmaInchidere = true } }
                    }
                }
                .confirmationDialog("Închizi luna \(Zi.luni[l - 1])?", isPresented: $confirmaInchidere, titleVisibility: .visible) {
                    Button("Închide luna") { incearca { $0.inchideLuna(an: an, luna: l) } }
                } message: { Text("Nu vei mai putea adăuga, modifica sau șterge operațiuni în ea sau în lunile dinainte. Nu se poate redeschide.") }
                .confirmationDialog("Stornezi operațiunea?", isPresented: Binding(get: { deStornat != nil }, set: { if !$0 { deStornat = nil } }), titleVisibility: .visible, presenting: deStornat) { o in
                    Button("Stornează", role: .destructive) { incearca { try $0.storneaza(o.id, data: depozit.azi, motiv: "corecție") } }
                } message: { o in Text("\(o.explicatie), \(o.suma.text) lei. Se adaugă o înregistrare cu minus, la data de azi.") }
                .confirmationDialog("Ștergi operațiunea?", isPresented: Binding(get: { deSters != nil }, set: { if !$0 { deSters = nil } }), titleVisibility: .visible, presenting: deSters) { o in
                    Button("Șterge definitiv", role: .destructive) { do { try depozit.sterge(o.id) } catch { eroare = error.localizedDescription } }
                } message: { o in Text("\(o.explicatie), \(o.suma.text) lei. Se șterge și documentul atașat.") }
                .sheet(item: $modificata) { AdaugaView(modifica: $0) }
                .alertaEroare($eroare)
                .sheet(isPresented: $oblio) { OblioView() }
                .sheet(isPresented: $extras) { ExtrasView() }
                .quickLookPreview($document)
            }
        }
    }

    private func randActiv(_ o: Operatiune, _ e: Evidenta) -> some View {
        let modificabila = e.registru.sePoateModifica(o.id)
        return rand(o, e)
            .contentShape(.rect)
            .onTapGesture { if modificabila { modificata = o } }
            .accessibilityAction(named: "Modifică") { if modificabila { modificata = o } }
            .swipeActions(allowsFullSwipe: false) {
                if e.registru.sePoateSterge(o.id) { Button("Șterge") { deSters = o }.tint(.red) }
                if o.storneaza == nil && !e.registru.esteStornata(o.id) { Button("Stornează") { deStornat = o }.tint(.orange) }
            }
    }

    private func incearca<T>(_ f: (inout Evidenta) throws -> T) { do { _ = try depozit.modifica(f) } catch { eroare = error.localizedDescription } }

    private func total(_ t: String, _ b: Bani, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading) { Text(t).font(.subheadline); Text(b.text).font(.title2.bold()).monospacedDigit().minimumScaleFactor(0.6).lineLimit(1) }
            .padding(12).frame(maxWidth: .infinity, alignment: .leading).foregroundStyle(c).background(fond, in: .rect(cornerRadius: 16))
            .accessibilityElement(children: .combine)
    }

    private func rand(_ o: Operatiune, _ e: Evidenta) -> some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 3) {
                Text(o.explicatie).strikethrough(e.registru.esteStornata(o.id))
                Text(detaliu(o)).font(.footnote).foregroundStyle(.secondary)
                if o.origine != .romania && o.storneaza == nil { Text("De declarat în D301").font(.caption.bold()).foregroundStyle(Color.cerneala).padding(.horizontal, 8).padding(.vertical, 3).background(Color.portocaliu.opacity(0.6), in: .rect(cornerRadius: 7)) }
            }
            Spacer(minLength: 10)
            if o.cereFactura && depozit.pozaBon(o.id) == nil && !e.registru.esteStornata(o.id) { Image(systemName: "doc.badge.ellipsis").foregroundStyle(.orange).accessibilityLabel("Lipsește factura") }
            if let u = depozit.pozaBon(o.id) { Button("Vezi documentul", systemImage: "paperclip") { document = u }.labelStyle(.iconOnly).buttonStyle(.borderless) }
            let plus = o.fel.esteIncasare == (o.suma > .zero)
            Text((plus ? "+" : "−") + Bani(abs(o.suma.valoare)).text).fontWeight(.semibold).monospacedDigit().foregroundStyle(plus ? Color.accentColor : .primary)
        }
    }

    private func detaliu(_ o: Operatiune) -> String {
        let d = "\(o.data.zi) \(o.data.lunaScurta), \(o.document)"
        switch o.fel {
        case .venit: return d
        case .incasareNeimpozabila: return d + ", nu e venit"
        case .plataNedeductibila: return d + (o.categorie == .echipament ? ", se amortizează" : ", nu se scade")
        case .cheltuiala(.integral): return d + ", se scade integral"
        case .cheltuiala(.parteActivitate(let p)): return d + ", se scad \(o.suma.procent(Int64(p)).text)"
        case .cheltuiala(.autoMixt): return d + ", se scad \(o.suma.procent(50).text)"
        case .cheltuiala(.protocolLimitat): return d + ", protocol"
        }
    }

    private func fisierCSV(_ e: Evidenta) -> URL? {
        let u = URL.temporaryDirectory.appending(path: "registru-\(an)-\(l < 10 ? "0" : "")\(l).csv")
        do { try Data(("\u{FEFF}" + e.registru.csv(an: an, luna: l)).utf8).write(to: u, options: [.atomic, .completeFileProtection]); return u } catch { return nil }
    }
}
