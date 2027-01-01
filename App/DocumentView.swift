import SwiftUI
import QuickLook
import EvidentaCore

/// Un document emis: se vede, se trimite, se încasează sau se stornează. Nu se modifică.
struct DocumentView: View {
    @State var id: String
    var faraInapoi = false
    /// Ce s-a întâmplat la emitere, spus aici, lângă factură.
    var mesaj: String?
    var eroare: String?
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @State private var l = Lucru()
    @State private var f: DocumentFactura?
    @State private var x: DetaliiFactura?
    @State private var pdf: URL?
    @State private var deTrimis: DeTrimis?
    @State private var deScos: Int?
    @State private var storno = false
    @State private var factura = false
    @State private var incaseaza = false
    /// Cum s-a terminat încasarea. Se spune abia după ce s-a închis foaia ei.
    @State private var incasat: Result<String, LangaFactura>?
    @State private var email = false
    @State private var spus = false

    var body: some View {
        List {
            if let f, let x {
                Capul(client: f.client, suma: Bani(f.total), moneda: f.moneda == "RON" ? "lei" : f.moneda, detaliu: detaliu(f), foaie: Color(hex: depozit.facturare?.culoare ?? "#ff9447"))
                Group {
                    if f.tip == "factura" || f.tip == "storno" { drumul(f, x) }
                    actiuni(f, x)
                    if !x.incasari.isEmpty { plati(x) }
                    continutul(f, x)
                }.listRowBackground(Color.card)
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } } footer: { Text("Factura nu s-a deschis.") }.listRowBackground(Color.card) }
        }
        .fondulListei()
        .navigationTitle(f.map { "\($0.numeTip) \($0.document)" } ?? "Factură").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l, faraInapoi: faraInapoi))
        .modifier(BaraDocument(titlu: titluJos, simbol: f?.tip == "proforma" ? "doc.badge.plus" : "banknote", merge: l.merge) { apasaJos() })
        .modifier(IntrebariDocument(document: f?.document ?? "", incasata: x?.incasari.isEmpty == false, storno: $storno, deScos: $deScos, storneaza: storneaza, scoate: scoate))
        .toolbar(.hidden, for: .tabBar)
        .quickLookPreview($pdf)
        .sheet(item: $deTrimis) { FoaieTrimitere(adresa: $0.adresa).presentationDetents([.medium, .large]) }
        .background { Color.clear.sheet(isPresented: $incaseaza, onDismiss: dupaIncasare) { if let f { Incaseaza(f: f) { incasat = $0 } } } }
        .background { Color.clear.sheet(isPresented: $email) { if let f, let x { TrimiteEmail(f: f, catre: f.trimisa?.catre ?? x.continut.client.email) { a in l.fa { pune(try await depozit.cont.fisier("POST", "/facturi/\(id)/trimite", corp: ["catre": a])); l.mesaj = "Emailul a plecat la \(a)" } } } } }
        .background { Color.clear.sheet(isPresented: $factura, onDismiss: { l.fa { try await ia() } }) { NavigationStack { DocumentNouView(pornire: PornireFactura(dinProforma: id)) } } }
        .task(id: id) { l.fa { try await ia() }; if !spus { spus = true; if let mesaj { l.mesaj = mesaj }; if let eroare { l.eroare = eroare } } }
        .task(id: inLucru) { await vegheaza() }
    }

    // MARK: Datele
    private func ia() async throws { if depozit.facturare == nil { try await depozit.iaFacturare() }; pune(try await depozit.cont.fisier("GET", "/facturi/\(id)")) }
    private func pune(_ d: Data) {
        guard let a = try? JSONDecoder().decode(DocumentFactura.self, from: d), let b = try? JSONDecoder().decode(DetaliiFactura.self, from: d) else { l.eroare = "Serverul a trimis un răspuns neașteptat. Încearcă mai târziu."; return }
        f = a; x = b
    }
    /// Dacă serverul refuză, starea s-a putut schimba, deci se ia din nou înainte să apară motivul.
    private func trimiteAnaf() async throws {
        do { pune(try await depozit.cont.fisier("POST", "/facturi/\(id)/anaf")) }
        catch let e { try? await depozit.iaFacturare(); if let d = try? await depozit.cont.fisier("GET", "/facturi/\(id)") { pune(d) }; throw e }
    }
    private var inLucru: Bool { f?.anaf == "trimite" || f?.anaf == "prelucrare" }
    /// Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori.
    private func vegheaza() async {
        for _ in 0..<8 where inLucru {
            guard (try? await Task.sleep(for: .seconds(16))) != nil else { return }
            guard !l.merge, let j = try? await depozit.cont.fisier("GET", "/facturi/\(id)"), !l.merge, let a = try? JSONDecoder().decode(DocumentFactura.self, from: j), let b = try? JSONDecoder().decode(DetaliiFactura.self, from: j) else { continue }
            if a.anaf == "ok" { let d = depozit; Task { try? await d.reiaProprii() } }
            f = a; x = b
        }
    }
    private func detaliu(_ f: DocumentFactura) -> String {
        switch f.stare {
        case "platita": return "Încasată"
        case "stornata": return "Stornată"
        case "facturata": return "Are factură"
        case "intarziata": return f.eticheta(depozit.azi) ?? "Întârziată"
        case "partial": return "Mai sunt de plată \(Bani(f.rest).text)"
        default: return f.tip == "factura" ? f.scadenta.map { "De plătit până pe \(ziuaDin($0))" } ?? "" : "Emisă pe \(ziuaDin(f.emisa))"
        }
    }

    // MARK: Unde a ajuns
    private func drumul(_ f: DocumentFactura, _ x: DetaliiFactura) -> some View {
        Section("Unde a ajuns") {
            VStack(alignment: .leading, spacing: 15) {
                Pas(nr: 1, titlu: "Emisă", detaliu: ziuaDin(f.emisa), gata: true)
                Pas(nr: 2, titlu: "Trimisă pe email", detaliu: f.trimisa.map { "\($0.catre), \(cand($0.la))" } ?? "Încă nu", gata: f.trimisa != nil)
                if f.spv != nil || f.stareAnaf != nil { Pas(nr: 3, titlu: f.anaf == "ok" ? "Validată de ANAF" : f.stareAnaf ?? "Trimisă în SPV", detaliu: spv(f, x), gata: f.spv == true) }
                if f.tip == "factura", f.stare != "stornata" { Pas(nr: f.spv == nil ? 3 : 4, titlu: "Încasată", detaliu: incasata(f), gata: f.stare == "platita") }
            }.padding(.vertical, 6)
            if f.sePoateTrimite, depozit.facturare?.anaf?.legat == true, x.lipsaXml == nil { ButonPlin(f.anaf == nil ? "Trimite în SPV" : "Trimite din nou în SPV", "paperplane", fel: .portocaliu, merge: l.merge) { l.fa { try await trimiteAnaf(); try await depozit.reiaProprii() } }.padding(.vertical, 4) }
            else if f.spv == false, let a = depozit.facturare?.anaf, a.disponibil, !a.legat { NavigationLink { SPVView() } label: { Rand("Conectează SPV și pleacă singură", simbol: "checkmark.shield") } }
            if inLucru { Button("Verifică acum", systemImage: "arrow.clockwise") { l.fa { pune(try await depozit.cont.fisier("GET", "/facturi/\(id)")); try await depozit.reiaProprii() } }.disabled(l.merge) }
            if let a = f.spv, f.sePoateBifa { Toggle(f.anafManual == true ? "E la ANAF, am verificat în SPV" : "Am încărcat-o la ANAF", isOn: Binding(get: { a }, set: { v in l.fa { pune(try await depozit.cont.fisier("POST", "/facturi/\(id)/spv", corp: ["da": v])); try await depozit.reiaProprii() } })).tint(Color.cobalt).disabled(l.merge) }
        }
    }
    private func spv(_ f: DocumentFactura, _ x: DetaliiFactura) -> String {
        if let m = x.lipsaXml ?? f.explicatieAnaf { return m }
        if f.spv == true { return "" }
        let pana = depozit.netrimise.first { $0.id == "tc-\(id)" }.map { "Până pe \($0.termen.zi) \($0.termen.numeLuna). " } ?? "În cel mult 5 zile lucrătoare de la emitere. "
        return pana + (depozit.facturare?.anaf?.legat == true ? "" : "Se face cu semnătura electronică, de pe calculator.")
    }
    private func incasata(_ f: DocumentFactura) -> String { f.stare == "platita" ? "" : f.rest > 0 && f.rest < f.total ? "Mai sunt \(Bani(f.rest).text) \(f.moneda == "RON" ? "lei" : f.moneda)" : inRegistru == nil ? "Când vin banii, o treci aici" : "Plata e deja în registru. Mai trebuie trecută pe factură." }
    private func cand(_ s: Int64) -> String {
        let d = Date(timeIntervalSince1970: TimeInterval(s)), z = Zi(d), c = Calendar.current.dateComponents([.hour, .minute], from: d), m = c.minute ?? 0
        return (z == depozit.azi ? "azi" : z == depozit.azi.plus(-1) ? "ieri" : z.scurt(depozit.azi)) + " la \(c.hour ?? 0):\(m < 10 ? "0" : "")\(m)"
    }

    // MARK: Ce se poate face
    private func fisier(_ nume: String, _ cale: String) async throws -> URL { try Temporare.scrie(nume, try await depozit.cont.fisier("GET", "/facturi/\(id)/\(cale)")) }
    private func actiuni(_ f: DocumentFactura, _ x: DetaliiFactura) -> some View {
        Section {
            actiune("Vezi PDF-ul", "Exact cum îl primește clientul", "doc.richtext") { l.fa { pdf = try await fisier("\(f.serie)-\(f.numar).pdf", "pdf") } }
            actiune("Trimite PDF-ul", "WhatsApp, email sau altundeva", "paperplane") { l.fa { deTrimis = DeTrimis(adresa: try await fisier("\(f.serie)-\(f.numar).pdf", "pdf")) } }
            if depozit.facturare?.trimite == true { actiune(f.trimisa == nil ? "Trimite pe email" : "Trimite din nou pe email", "Direct din ȚinCont, cu PDF-ul atașat", "envelope") { email = true } }
            if f.tip == "factura" || f.tip == "storno" {
                if x.lipsaXml == nil { actiune("Fișierul pentru ANAF", "Dacă îl încarci singur în SPV", "arrow.down.to.line") { l.fa { deTrimis = DeTrimis(adresa: try await fisier("\(f.serie)-\(f.numar).xml", "xml")) } } }
                if f.anaf == "ok" { actiune("Factura cu sigiliul ANAF", "Dovada că a fost validată", "checkmark.seal") { l.fa { deTrimis = DeTrimis(adresa: try await fisier("\(f.serie)-\(f.numar)-ANAF.zip", "sigiliu")) } } }
            }
            if let s = x.stornata { NavigationLink { DocumentView(id: s) } label: { Rand("Vezi factura de storno", simbol: "arrow.uturn.backward", nuanta: .neutru) } }
            if let s = x.facturata { NavigationLink { DocumentView(id: s) } label: { Rand("Vezi factura făcută din ea", simbol: "doc.text") } }
            if f.tip == "factura", f.stare != "stornata" { Button { storno = true } label: { Rand("Stornează", "Dacă ai greșit ceva", simbol: "arrow.uturn.backward", nuanta: .neutru, sageata: true, rosu: true) }.buttonStyle(.plain).disabled(l.merge).accessibilityIdentifier("Stornează factura") }
        } footer: { if f.tip == "factura", f.stare != "stornata" { Text("O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.") } }
    }
    private func actiune(_ t: String, _ d: String, _ s: String, _ fa: @escaping () -> Void) -> some View {
        Button(action: fa) { Rand(t, d, simbol: s, sageata: true) }.buttonStyle(.plain).disabled(l.merge).accessibilityIdentifier(t)
    }
    private func plati(_ x: DetaliiFactura) -> some View {
        Section("Plăți primite") {
            ForEach(Array(x.incasari.enumerated()), id: \.offset) { i, y in
                if let c = y.chitanta { NavigationLink { DocumentView(id: c) } label: { RandSuma(titlu: ziuaDin(y.data), suma: Bani(y.suma).text, detaliu: "Chitanța \(y.document)") } }
                else { HStack { RandSuma(titlu: ziuaDin(y.data), suma: Bani(y.suma).text, detaliu: y.tip == "Ordin de plata" ? "Prin bancă" : "Numerar"); ButonSimbol("Scoate plata", "trash") { deScos = i }.buttonStyle(.borderless).foregroundStyle(Color.rosu) } }
            }
        }
    }
    private func continutul(_ f: DocumentFactura, _ x: DetaliiFactura) -> some View {
        Section("Pe \(f.numeTip.lowercased())") {
            ForEach(Array(x.continut.linii.enumerated()), id: \.offset) { _, y in RandSuma(titlu: y.nume, suma: y.suma.text, detaliu: "\(Cantitate.text(y.cant)) \(y.um) × \(Bani(y.pret).text)") }
            LabeledContent("Emisă", value: ziuaDin(f.emisa))
            if f.tip == "factura", f.stare != "platita", f.stare != "stornata", let s = f.scadenta { LabeledContent("De plătit până la", value: ziuaDin(s)) }
            if let t = x.continut.totalLei { LabeledContent("În lei, la cursul BNR \(x.continut.curs ?? "")", value: "\(Bani(t).text) lei") }
            if let p = x.continut.pentru { LabeledContent("Pentru", value: p) }
            if let r = x.continut.referinta { LabeledContent("Stornează", value: r) }
        }
    }

    // MARK: Butonul de jos
    private var inRegistru: FacturaDeIncasat.PlataTrecuta? { depozit.deIncasat.first { $0.id == "tc-\(id)" }?.dinRegistru }
    private var titluJos: String? {
        guard let f else { return nil }
        if f.tip == "proforma", f.stare != "facturata" { return "Fă factura" }
        return f.tip == "factura" && f.rest > 0 && f.stare != "stornata" ? (inRegistru == nil ? "Trece încasarea" : "Trece plata pe factură") : nil
    }
    private func apasaJos() {
        guard let f else { return }
        guard abonament.acces else { abonament.arataOferta = true; return }
        if f.tip == "proforma" { factura = true }
        else if let r = inRegistru { l.fa { if let m = await depozit.marcheaza([IncasareOblio(serie: f.serie, numar: f.numar, data: r.data, suma: r.suma, mod: r.mod, document: f.document)]) { throw EroareCont(m) }; try await ia() } }
        else { incaseaza = true }
    }
    private func dupaIncasare() {
        guard let r = incasat else { return }
        incasat = nil
        // Totul e deja salvat: dacă reîncărcarea nu merge, nu se cere nimic din nou.
        l.fa { try? await ia(); try? await depozit.reiaProprii(); l.mesaj = try r.get() }
    }
    private func scoate(_ i: Int) { l.fa { pune(try await depozit.cont.fisier("DELETE", "/facturi/\(id)/incasare?i=\(i)")); try await depozit.reiaProprii() } }
    private func storneaza() { l.fa { let y: DocumentFactura = try await depozit.cont.api("POST", "/facturi/\(id)/storno"); try? await depozit.reiaProprii(); l.mesaj = "\(y.document) e emisă"; f = nil; x = nil; id = y.id; try await ia() } }
}

private struct BaraDocument: ViewModifier {
    let titlu: String?, simbol: String, merge: Bool, actiune: () -> Void
    func body(content: Content) -> some View { if let titlu { content.baraJos { ButonPlin(titlu, simbol, merge: merge, actiune) } } else { content } }
}
private struct IntrebariDocument: ViewModifier {
    let document: String, incasata: Bool
    @Binding var storno: Bool
    @Binding var deScos: Int?
    let storneaza: () -> Void, scoate: (Int) -> Void
    func body(content: Content) -> some View {
        content
            .alert("Stornezi \(document)?", isPresented: $storno) { Button("Stornează", role: .destructive, action: storneaza); Button("Renunță", role: .cancel) {} } message: { Text("Se emite o factură cu aceeași sumă, cu minus. " + (incasata ? "Dacă dai banii înapoi, treci plata și în registru." : "Nu mai apare la de încasat.")) }
            .background { Color.clear.alert("Scoți plata de pe factură?", isPresented: Binding(get: { deScos != nil }, set: { if !$0 { deScos = nil } }), presenting: deScos) { i in Button("Scoate plata", role: .destructive) { scoate(i) }; Button("Renunță", role: .cancel) {} } message: { _ in Text("Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.") } }
    }
}

// MARK: A plătit?

/// Încasarea unei facturi făcute aici. Ce se scrie și în ce ordine hotărăște `Depozit.incaseaza`.
private struct Incaseaza: View {
    let f: DocumentFactura
    let gata: (Result<String, LangaFactura>) -> Void
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var suma = ""
    @State private var lei = ""
    @State private var data = Date()
    @State private var mod = Mod.banca
    @State private var chitanta = true
    @State private var cheie = UUID().uuidString
    @State private var pregatita = false
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var intrebare: Intrebare?
    private var inLei: Bool { f.moneda == "RON" }
    var body: some View {
        FoaieIncasare(titlu: "\(f.client), \(f.document)", suma: $suma, data: $data, mod: $mod, azi: depozit.facturare?.ziua(depozit.azi) ?? depozit.azi, merge: lucreaza, moneda: inLei ? "lei" : f.moneda,
                      subsol: inLei ? "Intră în registru ca venit." : "În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.", eroare: $eroare) {
            if !inLei { CampBani(titlu: "Suma în lei", text: $lei) }
            if mod == .numerar, inLei {
                Toggle(isOn: $chitanta) { VStack(alignment: .leading, spacing: 2) { Text("Fă și chitanța").fontWeight(.semibold); if let s = depozit.facturare?.seriiDe("chitanta").first { Text(s.text).font(.subheadline).foregroundStyle(Color.stins) } } }.tint(Color.cobalt).accessibilityIdentifier("Fă și chitanța")
            }
        } trece: { trece() }
        .intrebare($intrebare)
        .onAppear { if !pregatita { pregatita = true; suma = Bani(f.rest).text; data = (depozit.facturare?.ziua(depozit.azi) ?? depozit.azi).date } }
    }
    private func trece() {
        guard let s = Bani(text: suma), s > .zero else { eroare = "Scrie suma primită."; return }
        guard s.valoare <= f.rest else { eroare = "Suma e mai mare decât restul de plată, \(Bani(f.rest).text)."; return }
        guard let b = inLei ? s : Bani(text: lei), b > .zero else { eroare = "Scrie și suma în lei."; return }
        depozit.dinExtras(f.client, b, Zi(iso: f.emisa), mod, intreaba: { intrebare = $0 }, leaga: { o in leaga(o, s) }) { alta in trece(s, b, alta) }
    }
    private func trece(_ s: Bani, _ b: Bani, _ alta: Int?) {
        let z = Zi(data), m = mod, c = mod == .numerar && inLei && chitanta ? cheie : nil
        depozit.cuLuna(z, "Încasarea e într-o lună închisă", "Deschide luna și trece-o", intreaba: { intrebare = $0 }) { deschide in
            fa(c == nil ? "Încasarea e în registru" : "Chitanța e gata, iar încasarea e în registru") { try await depozit.incaseaza(f, BaniPrimiti(suma: s, lei: b, zi: z, mod: m, chitanta: c, alta: alta, redeschide: deschide)) }
        }
    }
    /// Banii au venit deja prin extras: nu se mai pune încă o încasare.
    private func leaga(_ o: Operatiune, _ s: Bani) {
        depozit.cuLuna(o.data, "Încasarea e într-o lună închisă", "Deschide luna și leag-o", intreaba: { intrebare = $0 }) { deschide in
            fa("Încasarea din \(o.data.text) are acum factura \(f.document)") { try await depozit.leaga(o, de: f, suma: s, redeschide: deschide) }
        }
    }
    private func fa(_ mesaj: String, _ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do { try await f(); gata(.success(mesaj)); inchide() }
            catch let e as LangaFactura { gata(.failure(e)); inchide() }
            catch { if !(error is CancellationError) { eroare = error.mesajCont } }
        }
    }
}

private struct TrimiteEmail: View {
    let f: DocumentFactura
    @State var catre: String
    let trimite: (String) -> Void
    @Environment(\.dismiss) private var inchide
    var body: some View {
        NavigationStack {
            Form { Section { CampRand("Emailul clientului", $catre, .emailAddress) } footer: { Text("Pleacă din ȚinCont, cu PDF-ul atașat.") }.listRowBackground(Color.card) }
                .fondulListei().navigationTitle("Trimite \(f.document)").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", systemImage: "xmark", role: .cancel) { inchide() } } }
                .baraJos { ButonPlin("Trimite", "paperplane") { let a = catre.trimmingCharacters(in: .whitespaces); inchide(); trimite(a) }.disabled(!catre.contains("@")) }
        }.presentationDetents([.medium, .large])
    }
}
