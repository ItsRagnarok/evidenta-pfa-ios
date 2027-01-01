import SwiftUI
import QuickLook
import EvidentaCore

struct LinieScrisa: Identifiable, Equatable {
    let id = UUID()
    var nume = "", um = "buc", cant = "1", pret = "", produs: String?
    var linie: LinieFactura { LinieFactura(nume: nume, um: um.isEmpty ? "buc" : um, cant: Cantitate.citeste(cant) ?? 0, pret: Bani(text: pret)?.valoare ?? 0, produs: produs) }
}

/// Factură sau proformă nouă: clientul, rândurile, detaliile, apoi emiterea.
struct DocumentNouView: View {
    let pornire: PornireFactura
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var l = Lucru()
    @State private var gata = false
    @State private var clienti: [ParteFactura] = []
    @State private var produse: [ProdusFacturare] = []
    @State private var tip = "factura"
    @State private var client = ParteFactura()
    @State private var ales = false
    /// Clientul ales nu are adresa întreagă: rămân la vedere câmpurile, până alege altul.
    @State private var completeaza = false
    @State private var cautat = ""
    @State private var linii: [LinieScrisa] = []
    @State private var deScris: LinieScrisa?
    @State private var emisa = Date()
    @State private var scadenta = Date()
    @State private var serie = ""
    @State private var moneda = "RON"
    @State private var curs = ""
    @State private var cereCurs = false
    @State private var mentiuni = ""
    @State private var model = ""
    @State private var culoare = ""
    @State private var cheie = UUID().uuidString
    @State private var dinBanca: Operatiune?
    @State private var deEmis: DeEmis?
    /// Confirmarea dată în foaie; emiterea pornește după ce foaia s-a închis.
    @State private var confirmat: (DocumentNou, Bool)?
    @State private var pesteStoc: PesteStoc?
    @State private var emis: Emis?
    @State private var previzualizare = false
    @State private var emiteDupa = false
    @State private var renunta = false
    private struct PesteStoc { let n: DocumentNou, email: Bool, text: String }
    private struct Emis: Hashable { let id: String, mesaj: String, eroare: String? }
    private struct DeEmis: Identifiable {
        let id = UUID()
        let document: DocumentNou, numar: String
    }

    private var valuta: String { moneda == "RON" ? "lei" : moneda }
    private var total: Bani { linii.map(\.linie).totalFactura }
    private var schimbat: Bool { gata && emis == nil && pornire.dinProforma == nil && (!client.nume.isEmpty || !linii.isEmpty) }

    var body: some View {
        List {
            if gata, let f = depozit.facturare, f.gata { formular(f) }
            else if gata { Section { NavigationLink("Pornește facturarea") { DateFacturareView() } }.listRowBackground(Color.card) }
            else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } }.listRowBackground(Color.card) }
        }
        .fondulListei().listSectionSpacing(14).scrollDismissesKeyboard(.interactively)
        .navigationTitle(tip == "proforma" ? "Proformă nouă" : "Factură nouă").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if schimbat { renunta = true } else { inchide() } }.disabled(l.merge) } }
        .modifier(Mesaje(l: l))
        .modifier(BaraTotal(arata: gata && depozit.facturare?.gata == true, total: total, moneda: valuta, titlu: "Emite", merge: l.merge) { pregateste() })
        .interactiveDismissDisabled(schimbat || l.merge)
        .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inchide() } } message: { Text("Ce ai completat nu se salvează.") }
        .onAppear {
            // La întoarcerea din setări, seria adăugată acolo se alege singură.
            if !gata { l.fa { try await ia() } } else if let s = depozit.facturare?.seriiDe(tip), !s.contains(where: { $0.serie == serie }) { serie = s.first?.serie ?? "" }
        }
        // A trecut miezul nopții cu factura neîncepută: se face pe ziua de azi.
        .onChange(of: depozit.azi) { v, n in if gata, !schimbat, Zi(emisa) == v { let zile = Zi(scadenta).numar - v.numar; emisa = n.date; scadenta = n.plus(zile).date } }
        .background { foi }
        .navigationDestination(item: $emis) { e in DocumentView(id: e.id, faraInapoi: true, mesaj: e.mesaj, eroare: e.eroare).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Gata") { inchide() } } } }
    }
    /// Foile și întrebările, fiecare pe locul ei, ca să nu se încurce una pe alta.
    @ViewBuilder private var foi: some View {
        Color.clear.sheet(item: $deScris) { x in
            RandFactura(rand: x, produse: produse, cuStoc: depozit.facturare?.stoc == true, moneda: valuta, vechi: linii.contains { $0.id == x.id }) { r in pune(r) } sterge: { linii.removeAll { $0.id == x.id } }
        }
        Color.clear.sheet(item: $deEmis, onDismiss: { if let (n, email) = confirmat { confirmat = nil; emite(n, email) } }) { e in
            ConfirmaEmiterea(document: e.document, numar: e.numar, total: total, moneda: valuta, poateEmail: depozit.facturare?.trimite == true) { email in confirmat = (e.document, email) }
        }
        Color.clear.sheet(isPresented: $previzualizare, onDismiss: { if emiteDupa { emiteDupa = false; pregateste() } }) {
            PrevizualizareFactura(document: ciorna(), modele: depozit.facturare?.modele ?? [], culori: depozit.facturare?.culori ?? [], model: $model, culoare: $culoare) { emiteDupa = true }
        }
        Color.clear.alert("Nu ai destul în stoc", isPresented: Binding(get: { pesteStoc != nil }, set: { if !$0 { pesteStoc = nil } }), presenting: pesteStoc) { p in
            Button("Emite oricum") { var n = p.n; n.pesteStoc = true; emite(n, p.email) }; Button("Renunță", role: .cancel) {}
        } message: { p in Text(p.text) }
    }
    @ViewBuilder private func formular(_ f: Facturare) -> some View {
        if pornire.dinProforma == nil {
            Section { Picker("Ce faci", selection: $tip) { Text("Factură").tag("factura"); Text("Proformă").tag("proforma") }.pickerStyle(.segmented).onChange(of: tip) { serie = f.seriiDe(tip).first?.serie ?? "" } }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
        }
        if let o = dinBanca { Section { Avertisment(pentruIncasare(o)) }.listRowBackground(Color.palid) }
        Group { alegeClient(f); randurile(f); detalii(f) }.listRowBackground(Color.card)
        Section { Button { vezi() } label: { HStack(spacing: 12) { Image(systemName: "eye").font(.title3); Text("Vezi cum o primește clientul").fontWeight(.bold); Spacer(); Image(systemName: "chevron.right").font(.footnote.weight(.bold)) }.foregroundStyle(Color.scris).contentShape(.rect) }.buttonStyle(.plain).disabled(l.merge).accessibilityIdentifier("previzualizare") }.listRowBackground(Color.palid)
    }
    private func pentruIncasare(_ o: Operatiune) -> String {
        "Pentru încasarea de \(o.suma.text) lei din \(o.data.text). " + (tip != "factura" || moneda != "RON" || total < o.suma ? "Nu se leagă de documentul acesta: trebuie o factură în lei, cel puțin cât încasarea."
            : total == o.suma ? "După emitere, factura rămâne plătită și încasarea îi ia numărul." : "După emitere, factura rămâne încasată parțial și încasarea îi ia numărul.")
    }

    // MARK: Datele
    private func ia() async throws {
        try await depozit.iaFacturare(); guard let f = depozit.facturare, f.gata else { gata = true; return }
        let c: ListaClienti = try await depozit.cont.api("GET", "/facturare/clienti"), p: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse"); clienti = c.clienti; produse = p.produse
        let z = f.ziua(depozit.azi); emisa = z.date; scadenta = z.plus(f.scadentaZile).date; mentiuni = f.mentiuni; model = f.model; culoare = f.culoare; serie = f.seriiDe(tip).first?.serie ?? ""
        if let d = pornire.dinProforma {
            let b = try await depozit.cont.fisier("GET", "/facturi/\(d)"), a = try JSONDecoder().decode(DocumentFactura.self, from: b), x = try JSONDecoder().decode(DetaliiFactura.self, from: b)
            alege(x.continut.client); moneda = a.moneda; mentiuni = x.continut.mentiuni ?? ""; linii = x.continut.linii.map { LinieScrisa(nume: $0.nume, um: $0.um, cant: Cantitate.text($0.cant), pret: Bani($0.pret).text, produs: $0.produs) }
        }
        if let c = pornire.client { alege(c) }
        if let o = pornire.dinBanca {
            dinBanca = o; scadenta = emisa; linii = [LinieScrisa(um: f.um, pret: o.suma.text)]
            if let c = clienti.first(where: { simplu($0.nume) == simplu(o.explicatie) }) { alege(c) } else { cautat = o.explicatie; client = ParteFactura(nume: o.explicatie) }
        }
        gata = true
    }

    // MARK: Clientul
    private func alege(_ y: ParteFactura) { let x = y.cuJudetBun; client = x; ales = true; completeaza = x.lipsaAdresei != nil }
    private func alegeClient(_ f: Facturare) -> some View {
        Section {
            if ales {
                HStack(spacing: 13) {
                    Initiala(nume: client.nume, latura: 46, fond: .cerneala, scris: .white)
                    VStack(alignment: .leading, spacing: 2) { Text(client.nume).font(.body.weight(.bold)).foregroundStyle(Color.scris); if !client.detaliu.isEmpty { Text(client.detaliu).font(.subheadline).foregroundStyle(Color.stins) } }.accessibilityElement(children: .combine)
                    Spacer(minLength: 6)
                    Button("Schimbă") { client = ParteFactura(); ales = false; cautat = "" }.font(.subheadline.weight(.bold)).buttonStyle(.borderless).accessibilityLabel("Alege alt client")
                }
                if completeaza, tip == "factura" { CampuriParte(p: $client, f: f, fel: .fara) } else if f.trimite { CampRand("Email", $client.email, .emailAddress) }
            } else {
                CampRand("Nume sau CUI", $cautat, indiciu: "Client").onChange(of: cautat) { cauta() }
                ForEach(gasiti, id: \.id) { x in Button { alege(x) } label: { Rand(x.nume, x.detaliu, simbol: "person.crop.circle") }.buttonStyle(.plain).accessibilityIdentifier("client-\(x.nume)") }
                if !client.cui.isEmpty { ButonPlin("Ia datele de la ANAF", "arrow.down.to.line", fel: .contur, merge: l.merge) { l.fa { alege(try await depozit.laAnaf(client.cui)) } }.disabled(!cifValid(client.cui)).padding(.vertical, 4) }
                else if client.nume.trimmingCharacters(in: .whitespaces).count >= 2 { CampuriParte(p: $client, f: f, fel: .fara) }
            }
        } footer: { if let a = client.atentie { Text(a) } else if !ales, client.cui.isEmpty, client.nume.count >= 2 { Text("Persoană fizică sau firmă din afara țării. Pentru o firmă din România scrie CUI-ul.") } }
    }
    private func cauta() {
        let c = cautat.trimmingCharacters(in: .whitespaces); var n = c.uppercased(); if n.hasPrefix("RO") { n.removeFirst(2) }; n = n.trimmingCharacters(in: .whitespaces)
        if !n.isEmpty, n.allSatisfy({ ("0"..."9").contains($0) }) { client.cui = c; client.nume = "" } else { client.nume = cautat; client.cui = "" }
    }
    private var gasiti: [ParteFactura] { let c = simplu(cautat); guard c.count >= 2 || clienti.count <= 5 else { return [] }; return Array(clienti.filter { contine($0.nume, c) || contine($0.cui, c) }.prefix(5)) }

    // MARK: Rândurile
    private func randurile(_ f: Facturare) -> some View {
        Section {
            ForEach(linii) { x in
                Button { deScris = x } label: { Rand(x.nume.isEmpty ? "Scrie ce facturezi" : x.nume, "\(x.cant) \(x.um) × \(x.pret.isEmpty ? "0,00" : x.pret)", suma: x.linie.suma.text, sageata: true) }.buttonStyle(.plain).accessibilityIdentifier("rand-\(x.nume)")
                    .swipeActions { Button("Șterge", role: .destructive) { linii.removeAll { $0.id == x.id } } }
            }
            Button { deScris = LinieScrisa(um: f.um) } label: { Label("Adaugă un rând", systemImage: "plus").fontWeight(.bold).frame(maxWidth: .infinity, minHeight: 40) }.accessibilityIdentifier("Adaugă un rând")
        } header: { Text("Ce facturezi") }
    }
    private func pune(_ r: LinieScrisa) { if let i = linii.firstIndex(where: { $0.id == r.id }) { linii[i] = r } else { linii.append(r) } }

    // MARK: Detaliile
    private func detalii(_ f: Facturare) -> some View {
        let s = f.seriiDe(tip)
        return Section {
            if s.count > 1 { Picker("Seria și numărul", selection: $serie) { ForEach(s) { Text($0.text).tag($0.serie) } } }
            else if let x = s.first { LabeledContent("Seria și numărul", value: x.text) } else { NavigationLink("Adaugă o serie") { DateFacturareView() } }
            DatePicker("Emisă", selection: $emisa, in: ...f.ziua(depozit.azi).date, displayedComponents: .date).onChange(of: emisa) { if scadenta < emisa { scadenta = emisa } }
            DatePicker("De plătit până la", selection: $scadenta, in: emisa..., displayedComponents: .date)
            Picker("Moneda", selection: $moneda) { Text("Lei").tag("RON"); Text("Euro").tag("EUR"); Text("Dolari").tag("USD") }
            if moneda != "RON", cereCurs { CampRand("Cursul BNR", $curs, .decimalPad, indiciu: "5,0000") }
            CampRand("Mențiuni", $mentiuni, indiciu: "Apar jos, pe factură")
        }
    }

    // MARK: Emiterea
    private func document() -> DocumentNou {
        var n = DocumentNou(tip: tip, client: client, linii: linii.map(\.linie), emisa: Zi(emisa), scadenta: Zi(scadenta), serie: serie.isEmpty ? nil : serie, cheie: cheie)
        n.moneda = moneda; n.curs = curs; n.mentiuni = mentiuni; n.model = model; n.culoare = culoare.isEmpty ? nil : culoare; n.dinProforma = pornire.dinProforma; return n
    }
    /// Pentru previzualizare merge și un document neterminat.
    private func ciorna() -> DocumentNou {
        var n = document()
        n.linii = linii.isEmpty ? [LinieFactura(nume: "Produs sau serviciu", pret: 0)] : linii.map { x in var y = x.linie; if y.nume.trimmingCharacters(in: .whitespaces).isEmpty { y.nume = "Produs sau serviciu" }; if y.cant == 0 { y.cant = 1000 }; return y }
        return n
    }
    private func vezi() { previzualizare = true }
    private func pregateste() {
        let n = document()
        if let m = n.lipsa { l.eroare = m } else if serie.isEmpty { l.eroare = "Adaugă întâi o serie, din Setările facturilor." } else if linii.contains(where: { Cantitate.citeste($0.cant) == nil }) { l.eroare = "Verifică numărul de bucăți." }
        else { deEmis = DeEmis(document: n, numar: depozit.facturare?.seriiDe(tip).first { $0.serie == serie }?.text ?? "") }
    }
    private struct DeIncasat: Encodable { let data: String, suma: Int64, tip: String, document: String }
    private func emite(_ n: DocumentNou, _ email: Bool) {
        l.fa {
            let x: DocumentFactura
            do { x = try await depozit.cont.api("POST", "/facturi", corp: n) }
            catch let e as RefuzServer {
                if e.cereCurs { cereCurs = true }
                guard !e.lipsaStoc.isEmpty else { throw e }
                pesteStoc = PesteStoc(n: n, email: email, text: e.lipsaStoc.map { "\($0.nume): ai \(Cantitate.text($0.ai)), vinzi \(Cantitate.text($0.vrei)) \($0.um)." }.joined(separator: "\n") + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.")
                return
            }
            // De aici factura există. Un pas care nu merge se spune, dar omul ajunge oricum la ea, ca să nu o emită a doua oară.
            cheie = UUID().uuidString
            var mesaj = "\(x.document) e emisă", picate: [String] = []
            try? await depozit.iaFacturare()
            if let o = dinBanca, x.tip == "factura", x.moneda == "RON", o.suma.valoare <= x.total {
                dinBanca = nil
                picate += await leaga(o, x)
                if picate.isEmpty { mesaj += o.suma.valoare == x.total ? " și plătită" : " și încasată parțial" }
            }
            try? await depozit.reiaProprii()
            if email { do { _ = try await depozit.cont.fisier("POST", "/facturi/\(x.id)/trimite", corp: ["catre": n.client.email.trimmingCharacters(in: .whitespaces)]); mesaj += ". Emailul a plecat." } catch { picate.append("emailul nu a plecat. \(error.mesajCont)") } }
            emis = Emis(id: x.id, mesaj: mesaj, eroare: picate.isEmpty ? nil : "\(x.document) e emisă, dar \(picate.joined(separator: " De asemenea, "))")
        }
    }
    /// Banii erau deja în bancă: plata se trece pe factură, iar încasarea din registru îi ia numărul. Întoarce ce nu a mers.
    private func leaga(_ o: Operatiune, _ x: DocumentFactura) async -> [String] {
        var picate: [String] = []
        do { _ = try await depozit.cont.fisier("POST", "/facturi/\(x.id)/incasare", corp: DeIncasat(data: o.data.iso, suma: o.suma.valoare, tip: o.mod == .numerar ? "Alta incasare numerar" : "Ordin de plata", document: x.document)) }
        catch { picate.append("plata nu s-a trecut pe ea. \(error.mesajCont)") }
        do { try depozit.modifica { try $0.modificaIncasare(o.id, data: o.data, document: x.document, explicatie: o.explicatie, suma: o.suma, mod: o.mod, esteVenit: true) } }
        catch { picate.append("încasarea din registru nu i-a luat numărul. \(error.localizedDescription)") }
        return picate
    }
}

/// Bara albastră de jos: totalul și emiterea.
private struct BaraTotal: ViewModifier {
    let arata: Bool, total: Bani, moneda: String, titlu: String, merge: Bool, emite: () -> Void
    func body(content: Content) -> some View {
        if arata {
            content.safeAreaInset(edge: .bottom, spacing: 0) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) { Text("Total, fără TVA").font(.footnote.weight(.semibold)); SumaMare(suma: total, marime: 32, moneda: moneda) }.foregroundStyle(.white).accessibilityElement(children: .combine)
                    Spacer(minLength: 8)
                    Button(action: emite) { if merge { ProgressView().tint(Color.cerneala) } else { Label(titlu, systemImage: "paperplane") } }.buttonStyle(StilButon(.portocaliu, intins: false)).disabled(merge).accessibilityLabel(titlu).accessibilityIdentifier("emite")
                }.padding(.horizontal, 18).padding(.vertical, 14).background { UnevenRoundedRectangle(topLeadingRadius: 24, topTrailingRadius: 24).fill(Color.cobalt).ignoresSafeArea(edges: .bottom) }
            }
        } else { content }
    }
}

// MARK: Un rând

/// Ce se facturează: numele, cât și cu ce preț. Ce s-a mai facturat vine cu o apăsare.
private struct RandFactura: View {
    @State var rand: LinieScrisa
    let produse: [ProdusFacturare], cuStoc: Bool, moneda: String, vechi: Bool
    let gata: (LinieScrisa) -> Void, sterge: () -> Void
    @Environment(\.dismiss) private var inchide
    @State private var eroare: String?
    @State private var initial: LinieScrisa?
    @State private var renunta = false
    /// Prețul pus de aplicație din listă, nu scris de om.
    @State private var pretPus: String?
    private var schimbat: Bool { initial != nil && rand != initial }
    private static let unitati = ["buc", "ore", "zile", "luni", "serv", "set", "kg", "m", "m²", "km", "l"]
    var body: some View {
        NavigationStack {
            Form {
                Group {
                    Section { CampRand("Produs sau serviciu", nume); sugestii } footer: { if let p = produse.first(where: { $0.id != nil && $0.id == rand.produs }), p.stoc, cuStoc { Text("În stoc \(Cantitate.text(p.cantitate ?? 0)) \(p.um)") } }
                    Section {
                        HStack(spacing: 10) {
                            pas("minus", "Mai puțin", -1000)
                            CampRand("Bucăți sau ore", $rand.cant, .decimalPad)
                            pas("plus", "Mai mult", 1000)
                        }
                        HStack { CampRand("Unitatea", $rand.um); Menu { ForEach(Self.unitati, id: \.self) { u in Button(u) { rand.um = u } } } label: { Image(systemName: "chevron.up.chevron.down").frame(width: 44, height: 44) }.accessibilityLabel("Alege unitatea") }
                        CampBani(titlu: "Preț, \(moneda)", text: $rand.pret)
                    }
                    Section { HStack(alignment: .firstTextBaseline) { Text("Valoare").foregroundStyle(Color.stins); Spacer(); SumaMare(suma: rand.linie.suma, marime: 28, moneda: moneda).foregroundStyle(Color.scris) }.accessibilityElement(children: .combine) }
                }.listRowBackground(Color.card)
            }
            .fondulListei().listSectionSpacing(12).scrollDismissesKeyboard(.interactively)
            .navigationTitle("Ce facturezi").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", systemImage: "xmark", role: .cancel) { if schimbat { renunta = true } else { inchide() } } } }
            .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inchide() } } message: { Text("Ce ai completat nu se salvează.") }
            .interactiveDismissDisabled(schimbat)
            .onAppear { if initial == nil { initial = rand; pretPus = produse.first { $0.id != nil && $0.id == rand.produs }.map { pretScris($0.pret) } } }
            .baraJos {
                if vechi { Button(role: .destructive) { sterge(); inchide() } label: { Label("Șterge", systemImage: "trash").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur, intins: false)).accessibilityIdentifier("Șterge rândul") }
                ButonPlin("Gata") { termina() }
            }
            .alerta("Verifică rândul", $eroare)
        }.presentationDetents([.fraction(0.8), .large]).presentationDragIndicator(.visible)
    }
    /// Numele schimbat de mână nu mai e produsul din listă.
    private var nume: Binding<String> { Binding(get: { rand.nume }, set: { n in if n != rand.nume { rand.nume = n; rand.produs = nil } }) }
    @ViewBuilder private var sugestii: some View {
        let c = simplu(rand.nume), l = Array(produse.filter { p in p.id != rand.produs && (c.isEmpty || rand.produs != nil || contine(p.nume, c)) && p.nume != rand.nume }.prefix(6))
        if !l.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text("Folosite des").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) { ForEach(l) { p in Button { alege(p) } label: { Text(p.nume).font(.subheadline.weight(.bold)).foregroundStyle(Color.scris).padding(.horizontal, 14).frame(minHeight: 44).background(Color.card2, in: .rect(cornerRadius: 13)) }.buttonStyle(.borderless).accessibilityIdentifier("produs-\(p.nume)") } }
                }.scrollClipDisabled()
            }.padding(.vertical, 4)
        }
    }
    /// Prețul scris de om nu se atinge; se pune doar cel gol sau cel venit de la alt produs, chiar dacă numele s-a schimbat între timp.
    private func alege(_ p: ProdusFacturare) {
        if rand.pret.isEmpty || rand.pret == pretPus { rand.pret = pretScris(p.pret); pretPus = rand.pret }
        rand.nume = p.nume; rand.um = p.um; rand.produs = p.id
    }
    private func pas(_ s: String, _ t: String, _ cu: Int64) -> some View {
        ButonSimbol(t, s) { let n = (Cantitate.citeste(rand.cant) ?? 0) + cu; if n > 0 { rand.cant = Cantitate.text(n).replacingOccurrences(of: ".", with: "") } }.buttonStyle(.borderless).foregroundStyle(Color.accent).background(Color.card2, in: .rect(cornerRadius: 13))
    }
    private func termina() {
        if rand.nume.trimmingCharacters(in: .whitespaces).isEmpty { eroare = "Scrie ce facturezi." }
        else if Cantitate.citeste(rand.cant) == nil { eroare = "Verifică numărul de bucăți." }
        else if Bani(text: rand.pret) == nil { eroare = "Scrie prețul." }
        else { gata(rand); inchide() }
    }
}

// MARK: Confirmarea

private struct ConfirmaEmiterea: View {
    let document: DocumentNou, numar: String, total: Bani, moneda: String, poateEmail: Bool
    let emite: (Bool) -> Void
    @Environment(\.dismiss) private var inchide
    @State private var email = true
    var body: some View {
        let proforma = document.tip == "proforma", adresa = document.client.email.trimmingCharacters(in: .whitespaces), cuEmail = poateEmail && adresa.contains("@")
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Emiți \(proforma ? "proforma" : "factura") \(numar)?").font(.title2.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                Text(proforma ? "Proforma e doar o ofertă, nu ajunge la ANAF." : "După emitere nu se mai schimbă. Dacă e greșită, o stornezi și faci alta.").foregroundStyle(Color.stins)
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) { Text(document.client.nume).font(.body.weight(.bold)); Text(adresa.isEmpty ? document.client.detaliu : adresa).font(.subheadline).foregroundStyle(Color.stins) }
                    Spacer(minLength: 6); SumaMare(suma: total, marime: 26, moneda: moneda)
                }.foregroundStyle(Color.scris).padding(18).background(Color.card2, in: .rect(cornerRadius: 20)).accessibilityElement(children: .combine)
                if cuEmail { Toggle("Trimite-i PDF-ul pe email", isOn: $email).fontWeight(.semibold).foregroundStyle(Color.scris).tint(Color.cobalt) }
                HStack(spacing: 10) {
                    ButonPlin("Mai verific", fel: .contur) { inchide() }
                    ButonPlin("Emite", "checkmark", id: "confirma-emiterea") { emite(cuEmail && email); inchide() }
                }.padding(.top, 4)
            }.padding(20).padding(.top, 14)
        }
        .scrollBounceBehavior(.basedOnSize).background(Color.card.ignoresSafeArea()).presentationDetents([.height(400), .large]).presentationDragIndicator(.visible)
    }
}

// MARK: Așa o vede clientul

/// PDF-ul adevărat, făcut de server din ce e scris acum, cu modelul și culoarea alese aici.
private struct PrevizualizareFactura: View {
    let document: DocumentNou, modele: [NumeCheie], culori: [String]
    @Binding var model: String
    @Binding var culoare: String
    let emite: () -> Void
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var foaie: Data?
    @State private var eroare: String?
    @State private var mare: URL?
    var body: some View {
        NavigationStack {
            ScrollView { AlegeAspectul(foaie: foaie, eroare: eroare, modele: modele, culori: culori, model: $model, culoare: $culoare).padding(16) }
                .background(Color.fond).navigationTitle("Așa o vede clientul").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Închide", systemImage: "xmark", role: .cancel) { inchide() } }
                    ToolbarItem(placement: .primaryAction) { Button("Vezi mare", systemImage: "arrow.up.left.and.arrow.down.right") { if let foaie { mare = try? Temporare.scrie("previzualizare.pdf", foaie) } }.disabled(foaie == nil) }
                }
                .baraJos {
                    ButonPlin("Înapoi la factură", fel: .contur) { inchide() }
                    ButonPlin("Emite", "paperplane", id: "emite-din-previzualizare") { emite(); inchide() }
                }
        }
        .quickLookPreview($mare)
        // O cerere refuzată nu se repetă singură: urmează la prima schimbare.
        .task(id: model + culoare) {
            var n = document; n.model = model; n.culoare = culoare.isEmpty ? nil : culoare
            do { let d = try await depozit.cont.fisier("POST", "/facturi/pdf", corp: n); if !Task.isCancelled { foaie = d; eroare = nil } } catch { if !Task.isCancelled, !(error is CancellationError) { eroare = error.mesajCont } }
        }
    }
}
