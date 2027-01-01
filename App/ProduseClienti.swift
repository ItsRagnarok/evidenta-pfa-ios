import SwiftUI
import EvidentaCore

struct ProduseView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var p: [ProdusFacturare]?
    @State private var cauta = ""
    var body: some View {
        List {
            if let p {
                let c = simplu(cauta)
                if p.isEmpty { Section { Text("Niciun produs încă").foregroundStyle(Color.stins) } footer: { Text("Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") }.listRowBackground(Color.card) }
                Section { ForEach(p.filter { contine($0.nume, c) || contine($0.cod, c) }) { y in NavigationLink { ProdusView(id: y.id) } label: { rand(y) } } }.listRowBackground(Color.card)
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
        }
        .fondulListei().navigationTitle(depozit.facturare?.stoc == true ? "Produse și stoc" : "Produse și servicii").navigationBarTitleDisplayMode(.inline).searchable(text: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Nume sau cod")
        .toolbar { ToolbarItem(placement: .primaryAction) { NavigationLink { ProdusView(id: nil) } label: { Label("Adaugă un produs", systemImage: "plus") } } }
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { let r: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse"); p = r.produse } }
    }
    private func rand(_ y: ProdusFacturare) -> some View {
        let stoc = y.stoc && depozit.facturare?.stoc == true, n = y.cantitate ?? 0
        return Rand(y.nume, stoc ? "\(Cantitate.text(n)) \(y.um) în stoc" : y.um, suma: Bani(y.pret).text) { if stoc, n <= 3000 { Chip(n <= 0 ? "Terminat" : "Se termină").padding(.top, 3) } }
    }
}
struct ProdusView: View {
    let id: String?
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var p = ProdusFacturare()
    @State private var nume = ""
    @State private var pret = ""
    @State private var miscari: [MiscareStoc] = []
    @State private var intra = true
    @State private var cant = ""
    @State private var cost = ""
    @State private var zi = Date()
    @State private var cheie = UUID().uuidString
    @State private var gata = false
    @State private var sterge = false
    private var cuStoc: Bool { depozit.facturare?.stoc == true }
    var body: some View {
        Form {
            if id != nil, cuStoc, p.stoc { inStoc }
            Group {
                Section {
                    CampRand("Nume", $p.nume)
                    Pereche { CampBani(titlu: "Preț, lei", text: $pret); CampRand("Unitatea", $p.um) }
                    CampRand("Cod", $p.cod)
                    if cuStoc { Toggle(isOn: $p.stoc) { VStack(alignment: .leading, spacing: 2) { Text("Are stoc").fontWeight(.semibold); Text("Scade la fiecare factură").font(.subheadline).foregroundStyle(Color.stins) } }.tint(Color.cobalt).accessibilityIdentifier("Are stoc") }
                }
                if id != nil, cuStoc, p.stoc { stoc }
                if id != nil { Section { Button("Șterge produsul", systemImage: "trash", role: .destructive) { sterge = true }.disabled(l.merge) } }
            }.listRowBackground(Color.card)
        }
        .fondulListei().scrollDismissesKeyboard(.interactively).navigationTitle(id == nil ? "Produs nou" : nume).navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l))
        .baraJos { ButonPlin("Salvează", "checkmark", merge: l.merge) { salveaza() }.disabled(p.nume.isEmpty) }
        .onAppear { if !gata { gata = true; zi = depozit.azi.date; l.fa { try await ia() } } }
        .confirmationDialog("Ștergi \(nume)?", isPresented: $sterge, titleVisibility: .visible) { Button("Șterge", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/produs/\(id ?? "")"); inapoi() } } } message: { Text("Dispare din listă. Facturile emise rămân la fel.") }
    }
    /// Cât mai e, cu plus și minus: o bucată intră sau iese cu o apăsare. Pentru mai multe e mișcarea de mai jos.
    private var inStoc: some View {
        Section {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) { Text("În stoc").font(.headline); Text("\(Cantitate.text(p.cantitate ?? 0)) \(p.um)").font(.system(.largeTitle, weight: .heavy)).monospacedDigit().minimumScaleFactor(0.6).lineLimit(1) }.accessibilityElement(children: .combine)
                Spacer(minLength: 6)
                Button { muta(-1000, nil) } label: { Image(systemName: "minus").font(.title3.weight(.bold)).foregroundStyle(.white).frame(width: 54, height: 54).background(.white.opacity(0.2), in: .rect(cornerRadius: 16)) }.accessibilityLabel("Scoate una")
                Button { muta(1000, nil) } label: { Image(systemName: "plus").font(.title3.weight(.bold)).foregroundStyle(Color.cobalt).frame(width: 54, height: 54).background(.white, in: .rect(cornerRadius: 16)) }.accessibilityLabel("Adaugă una")
            }.foregroundStyle(.white).padding(.vertical, 8).buttonStyle(.borderless).disabled(l.merge)
        }.listRowBackground(Color.cobalt)
    }
    @ViewBuilder private var stoc: some View {
        Section("Mișcare nouă") {
            Picker("Felul mișcării", selection: $intra) { Text("A intrat").tag(true); Text("A ieșit").tag(false) }.pickerStyle(.segmented)
            CampRand("Câte", $cant, .decimalPad); if intra { CampBani(titlu: "Cât a costat bucata, lei", text: $cost) }
            DatePicker("Data", selection: $zi, in: ...depozit.azi.date, displayedComponents: .date)
            Button(intra ? "Adaugă în stoc" : "Scoate din stoc", systemImage: "checkmark") { misca() }.disabled(Cantitate.citeste(cant) == nil || l.merge)
        }
        if !miscari.isEmpty { Section("Mișcări") { ForEach(miscari) { m in RandSuma(titlu: ziuaDin(m.zi), suma: (m.cant > 0 ? "+" : "") + Cantitate.text(m.cant), detaliu: m.document ?? m.pret.map { "Intrare, \(Bani($0).text) bucata" } ?? (m.cant > 0 ? "Intrare" : "Ieșire")) } } }
    }
    private func ia() async throws {
        if depozit.facturare == nil { try await depozit.iaFacturare() }
        guard let id else { p.um = depozit.facturare?.um ?? "buc"; return }
        let r: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse")
        guard let x = r.produse.first(where: { $0.id == id }) else { throw EroareCont("Produsul nu mai există.") }
        p = x; nume = x.nume; pret = pretScris(x.pret); try await istoric()
    }
    private func istoric() async throws { guard cuStoc, let id else { return }; let r: MiscareStoc.Lista = try await depozit.cont.api("GET", "/facturare/miscari/\(id)"); miscari = r.miscari }
    private func salveaza() {
        var x = p; if pret.isEmpty { x.pret = 0 } else if let b = Bani(text: pret) { x.pret = b.valoare } else { l.eroare = "Prețul nu este corect."; return }
        l.fa { _ = try await depozit.cont.fisier("PUT", "/facturare/produs", corp: x); inapoi() }
    }
    private struct Miscare: Encodable { let produs: String, cant: Int64, zi: String, cheie: String, pret: Int64? }
    private struct Ramas: Decodable { let cantitate: Int64 }
    private func misca() { if let n = Cantitate.citeste(cant) { muta(intra ? n : -n, intra ? Bani(text: cost)?.valoare : nil) } }
    private func muta(_ n: Int64, _ pret: Int64?) {
        guard let id else { return }
        let m = Miscare(produs: id, cant: n, zi: Zi(zi).iso, cheie: cheie, pret: pret)
        l.fa { let r: Ramas = try await depozit.cont.api("POST", "/facturare/miscare", corp: m); cheie = UUID().uuidString; cant = ""; p.cantitate = r.cantitate; try await istoric() }
    }
}

// MARK: Clienți

struct ClientiView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var p: [ParteFactura]?
    @State private var facturi: [String: [DocumentFactura]] = [:]
    @State private var cauta = ""
    var body: some View {
        List {
            if let p {
                let c = simplu(cauta)
                if p.isEmpty { Section { Text("Niciun client încă").foregroundStyle(Color.stins) }.listRowBackground(Color.card) }
                Section { ForEach(p.filter { contine($0.nume, c) || contine($0.cui, c) || contine($0.oras, c) }, id: \.id) { y in NavigationLink { ClientFacturaView(client: y, facturi: facturi[Self.cheia(y.cui, y.nume)] ?? []) } label: { rand(y) } } } footer: { Text("Cei facturați se țin minte singuri.") }.listRowBackground(Color.card)
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
        }
        .fondulListei().navigationTitle("Clienți").navigationBarTitleDisplayMode(.inline).searchable(text: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Nume, CUI sau oraș")
        .toolbar { ToolbarItem(placement: .primaryAction) { NavigationLink { ClientFacturaView(client: ParteFactura()) } label: { Label("Client nou", systemImage: "plus") } } }
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { try await ia() } }
    }
    static func cheia(_ cui: String, _ nume: String) -> String { let c = cui.uppercased().replacingOccurrences(of: "RO", with: "").trimmingCharacters(in: .whitespaces); return c.isEmpty ? simplu(nume) : c }
    /// Cât i s-a facturat fiecăruia se adună din facturile emise, cel mult ultima mie.
    private func ia() async throws {
        let r: ListaClienti = try await depozit.cont.api("GET", "/facturare/clienti"); p = r.clienti
        var f: [DocumentFactura] = [], d: String?
        repeat {
            let x: DocumentFactura.Lista = try await depozit.cont.api("GET", "/facturi?tip=factura" + (d.map { "&dupa=" + ($0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "") } ?? ""))
            f += x.facturi; d = x.facturi.isEmpty ? nil : x.dupa
        } while d != nil && f.count < 1_000
        facturi = Dictionary(grouping: f) { Self.cheia($0.cui ?? "", $0.client) }
    }
    private func rand(_ y: ParteFactura) -> some View {
        let f = facturi[Self.cheia(y.cui, y.nume)] ?? [], n = f.filter { $0.tip == "factura" }.count, rest = f.dePlata, valuta = f.dePlataInValuta
        return HStack(spacing: 13) {
            Initiala(nume: y.nume, fond: .palid, scris: .scris)
            VStack(alignment: .leading, spacing: 2) { Text(y.nume).font(.body.weight(.semibold)).foregroundStyle(Color.scris); Text([y.oras.isEmpty ? y.detaliu : y.oras, n == 0 ? "" : numarat(n, "o factură", "facturi")].filter { !$0.isEmpty }.joined(separator: ", ")).font(.subheadline).foregroundStyle(Color.stins) }
            Spacer(minLength: 6)
            if n > 0 {
                VStack(alignment: .trailing, spacing: 1) {
                    ForEach((rest > .zero || valuta.isEmpty ? [rest.text] : []) + valuta, id: \.self) { Text($0).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(Color.scris) }
                    Text(rest > .zero || !valuta.isEmpty ? "de plată" : "la zi").font(.footnote).foregroundStyle(Color.stins)
                }
            }
        }.contentShape(.rect).accessibilityElement(children: .combine)
    }
}

struct ClientFacturaView: View {
    @State var client: ParteFactura
    var facturi: [DocumentFactura] = []
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var sterge = false
    private var nou: Bool { client.id == nil }
    var body: some View {
        Form {
            if !facturi.isEmpty { bani }
            Group {
                if !nou { Section { Button { drum.facturaNoua(depozit, abonament, PornireFactura(client: client)) } label: { Rand("Factură nouă pentru el", "Cu datele de aici", simbol: "doc.badge.plus", sageata: true) }.buttonStyle(.plain) } }
                Section {
                    Pereche {
                        CampRand("CUI", $client.cui, .asciiCapable)
                        Button { l.fa { iaDeLaAnaf(try await depozit.laAnaf(client.cui)) } } label: { Label("De la ANAF", systemImage: "arrow.down.to.line") }.buttonStyle(StilButon(.contur, intins: false)).disabled(!cifValid(client.cui) || l.merge).accessibilityLabel("Ia datele de la ANAF")
                    }
                    CampuriParte(p: $client, f: depozit.facturare ?? .goala, fel: .client)
                    CampRand("Registrul Comerțului", $client.regCom)
                } footer: { if let a = client.atentie { Text(a) } }
            }.listRowBackground(Color.card)
        }
        .fondulListei().scrollDismissesKeyboard(.interactively).navigationTitle(nou ? "Client nou" : client.nume).navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l))
        .baraJos {
            if !nou { Button(role: .destructive) { sterge = true } label: { Label("Șterge", systemImage: "trash").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur, intins: false)).disabled(l.merge) }
            ButonPlin("Salvează", "checkmark", merge: l.merge) { l.fa { _ = try await depozit.cont.fisier("PUT", "/facturare/client", corp: client); inapoi() } }.disabled(client.nume.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        .confirmationDialog("Ștergi \(client.nume)?", isPresented: $sterge, titleVisibility: .visible) { Button("Șterge", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/client/\(client.id ?? "")"); inapoi() } } } message: { Text("Dispare din listă. Facturile emise rămân la fel.") }
    }
    private var bani: some View {
        Section {
            ImpartitPeLat(parte: 0.5) { parte("Facturat", facturi.facturat, .card2, .scris); parte("De plată", facturi.dePlata, .cobalt, .white) }.clipShape(.rect(cornerRadius: 20))
        } footer: { if !facturi.dePlataInValuta.isEmpty { Text("În altă monedă, de plată: \(facturi.dePlataInValuta.joined(separator: ", ")).").font(.subheadline.weight(.semibold)).foregroundStyle(Color.scris) } }
        .listRowBackground(Color.clear).listRowInsets(EdgeInsets())
    }
    private func parte(_ t: String, _ b: Bani, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 4) { Text(t).font(.subheadline.weight(.bold)); SumaMare(suma: b, marime: 25) }.padding(16).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading).foregroundStyle(c).background(fond).accessibilityElement(children: .combine)
    }
    private func iaDeLaAnaf(_ a: ParteFactura) { let y = a.cuJudetBun; client.nume = y.nume; client.regCom = y.regCom; client.adresa = y.adresa; client.oras = y.oras; client.judet = y.judet; client.tara = "RO" }
}
