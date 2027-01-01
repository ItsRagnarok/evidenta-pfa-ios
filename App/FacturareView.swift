import SwiftUI
import PhotosUI
import QuickLook
import EvidentaCore

// MARK: Pentru facturi

/// Ce se pune o dată și se folosește la fiecare factură.
struct FacturareView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var clienti: Int?
    @State private var produse: [ProdusFacturare]?
    var body: some View {
        List {
            if let f = depozit.facturare, f.gata {
                Group { liste(f); setari(f); laFiecare(f) }.listRowBackground(Color.card)
            } else if let f = depozit.facturare, !f.gata { Section { NavigationLink { DateFacturareView() } label: { Rand("Pornește facturarea", "Datele tale, seria și gata", simbol: "doc.badge.plus", nuanta: .urgent) } }.listRowBackground(Color.card) }
            else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { reia() } }.listRowBackground(Color.card) }
        }
        .fondulListei().navigationTitle("Pentru facturi").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l)).onAppear { reia() }
    }
    private func reia() {
        l.fa {
            try await depozit.iaFacturare(); guard depozit.facturare?.gata == true else { return }
            let c: ListaClienti = try await depozit.cont.api("GET", "/facturare/clienti"), p: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse")
            clienti = c.clienti.count; produse = p.produse
        }
    }
    private func liste(_ f: Facturare) -> some View {
        Section {
            NavigationLink { ClientiView() } label: { Rand("Clienți", clienti.map { $0 == 0 ? "Se țin minte singuri" : $0 == 1 ? "Unul, cu date gata puse" : "\($0), cu date gata puse" }, simbol: "person.crop.circle") }.accessibilityIdentifier("Clienți")
            NavigationLink { ProduseView() } label: { Rand(f.stoc ? "Produse și stoc" : "Produse și servicii", descriere(f), simbol: "cart") }.accessibilityIdentifier("Produse și servicii")
            if (try? depozit.contOblio()) != nil { Button { l.fa { try await aduClientii() } } label: { Rand("Adu clienții din Oblio", "Cu o apăsare", simbol: "arrow.down.to.line", sageata: true) }.buttonStyle(.plain).disabled(l.merge) }
        }
    }
    private func descriere(_ f: Facturare) -> String? {
        guard let p = produse else { return nil }
        let gata = f.stoc ? p.filter { $0.stoc && ($0.cantitate ?? 0) <= 3000 }.count : 0
        return (p.isEmpty ? "Se țin minte singure" : p.count == 1 ? "Unul" : "\(p.count)") + (gata == 0 ? "" : gata == 1 ? ", unul se termină" : ", \(gata) se termină")
    }
    private func setari(_ f: Facturare) -> some View {
        Section {
            NavigationLink { AspectFacturaView() } label: { Rand("Cum arată factura", (f.modele.first { $0.cheie == f.model }?.nume ?? "") + (f.sigla == nil ? ", fără siglă" : ", cu siglă"), simbol: "eye") }.accessibilityIdentifier("Cum arată factura")
            NavigationLink { DateFacturareView() } label: { Rand("Datele tale și seriile", f.seriiDe("factura").first.map { "Urmează \($0.text)" } ?? "Adaugă o serie", simbol: "gearshape") }.accessibilityIdentifier("Datele tale și seriile")
            if let a = f.anaf, a.disponibil {
                let alt = a.legat && a.cui != f.emitent.cui
                NavigationLink { SPVView() } label: { Rand("SPV, e-Factura", a.legat ? alt ? "Conectat pe alt CUI" : "Conectat" : a.expirat ? "Legătura a expirat" : "Neconectat", simbol: "checkmark.shield", nuanta: a.legat && !alt ? .bine : .urgent) }.accessibilityIdentifier("SPV, e-Factura")
            }
        }
    }
    private func laFiecare(_ f: Facturare) -> some View {
        Section("La fiecare factură") {
            if let a = f.anaf, a.disponibil {
                comutator("Trimite singură în SPV", a.legat ? "La câteva minute după emitere" : "După ce conectezi SPV", f.trimiteSPV ?? true) { v in schimba { $0.trimiteSPV = v } }.disabled(!a.legat || l.merge)
            }
            comutator("Țin și stocul", "Scade la fiecare factură și se întoarce la storno", f.stoc) { v in schimba { $0.stoc = v } }.disabled(l.merge)
        }
    }
    private func comutator(_ t: String, _ d: String, _ v: Bool, _ pune: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { v }, set: { pune($0) })) { VStack(alignment: .leading, spacing: 2) { Text(t).fontWeight(.semibold).foregroundStyle(Color.scris); Text(d).font(.subheadline).foregroundStyle(Color.stins) } }.tint(Color.cobalt).accessibilityIdentifier(t)
    }
    private func schimba(_ f: @escaping (inout Facturare) -> Void) {
        guard var x = depozit.facturare else { return }
        f(&x); let nou = x
        l.fa { _ = try await depozit.cont.fisier("PUT", "/facturare", corp: nou); try await depozit.iaFacturare() }
    }
    private func aduClientii() async throws {
        struct Aduse: Decodable { let aduse: Int }
        guard let c = try depozit.contOblio() else { return }
        let o = ClientOblio.curent; let toti: [ClientFactura]
        do { let t = try await o.autentifica(email: c.email, cheie: c.cheie); toti = try await o.clienti(token: t, cif: c.firma.cif) } catch { throw EroareCont(mesajOblio(error)) }
        var n = 0
        for i in stride(from: 0, to: toti.count, by: 500) { let r: Aduse = try await depozit.cont.api("POST", "/facturare/import", corp: MutareOblio(Array(toti[i..<min(i + 500, toti.count)]))); n += r.aduse }
        l.mesaj = numarat(n, "Un client adus din Oblio", "clienți aduși din Oblio")
        let r: ListaClienti = try await depozit.cont.api("GET", "/facturare/clienti"); clienti = r.clienti.count
    }
}

// MARK: Datele tale și seriile

/// Datele de pe factură, seriile și termenul de plată. Tot de aici pornește facturarea.
struct DateFacturareView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var f: Facturare?
    @State private var initial: Facturare?
    @State private var serie = "TC"
    @State private var nr = "1"
    @State private var tipNou: String?
    @State private var serieNoua = ""
    @State private var numarNou = "1"
    @State private var aleasa: SerieFacturare?
    @State private var renunta = false

    var body: some View {
        Form {
            if let x = f, let b = Binding($f) {
                Group {
                    emitent(b, x)
                    if x.seriiDe("factura").isEmpty { primaSerie } else { serii(x) }
                    Section("La fiecare factură") {
                        Stepper("Termen de plată: \(zile(x.scadentaZile))", value: b.scadentaZile, in: 0...365, step: 5); CampRand("Mențiuni", b.mentiuni, indiciu: "Apar jos, pe factură")
                        if !x.gata { Toggle("Țin și stocul", isOn: b.stoc).tint(Color.cobalt) }
                    }
                }.listRowBackground(Color.card)
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } }.listRowBackground(Color.card) }
        }
        .fondulListei().scrollDismissesKeyboard(.interactively)
        .navigationTitle("Datele tale și seriile").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if f != initial { renunta = true } else { inapoi() } }.disabled(l.merge) } }
        .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inapoi() } } message: { Text("Ce ai completat nu se salvează.") }
        .modifier(Mesaje(l: l, faraInapoi: true))
        .baraJos { ButonPlin(f?.gata == false ? "Gata, pot factura" : "Salvează", "checkmark", merge: l.merge) { salveaza() }.disabled(f == nil) }
        .interactiveDismissDisabled(f != initial || l.merge)
        .onAppear { if f == nil { l.fa { try await ia() } } }
        .background { Color.clear.alert(aleasa?.serie ?? "", isPresented: Binding(get: { aleasa != nil }, set: { if !$0 { aleasa = nil } }), presenting: aleasa) { s in
            Button(s.implicita ? "Scoate seria" : "Alege-o", role: s.implicita ? .destructive : nil) { l.fa { try await puneSerie(s.tip, s.serie, s.urmator, implicita: !s.implicita, inchisa: s.implicita); try await dupaServer() } }; Button("Renunță", role: .cancel) {}
        } message: { s in Text(s.implicita ? "Seria aceasta se alege singură la documentele noi. O poți scoate; documentele emise rămân." : "O faci seria care se alege singură?") } }
    }
    private func ia() async throws {
        try await depozit.iaFacturare(); guard var x = depozit.facturare else { return }
        if !x.gata {
            let e = depozit.evidenta?.firma; var p = ParteFactura(); p.cui = e?.cui ?? ""; p.denumire = e?.denumire ?? depozit.evidenta?.nume ?? ""; p.regCom = e?.regCom ?? ""; p.email = depozit.cont.stare?.email ?? ""
            if cifValid(p.cui), let a = try? await depozit.laAnaf(p.cui) { Self.pune(a, &p) }
            x.emitent = p
        }
        f = x; initial = x
    }
    private static func pune(_ a: ParteFactura, _ p: inout ParteFactura) { p.denumire = a.nume; p.regCom = a.regCom; p.adresa = a.adresa; p.oras = a.oras; p.judet = a.judet }
    private func dupaServer() async throws { try await depozit.iaFacturare(); guard let n = depozit.facturare else { return }; f?.serii = n.serii; initial?.serii = n.serii }
    private struct DeSerie: Encodable { let tip: String, serie: String, urmator: Int, implicita: Bool, inchisa: Bool }
    private func puneSerie(_ tip: String, _ s: String, _ n: Int, implicita: Bool = false, inchisa: Bool = false) async throws { _ = try await depozit.cont.fisier("PUT", "/facturare/serie", corp: DeSerie(tip: tip, serie: s, urmator: n, implicita: implicita, inchisa: inchisa)) }
    private func salveaza() {
        guard let x = f else { return }
        if let m = x.lipsa { l.eroare = m; return }
        let prima = x.seriiDe("factura").isEmpty, n = Int(nr) ?? 0, b = serie.trimmingCharacters(in: .whitespaces).uppercased()
        if prima, b.isEmpty || n < 1 { l.eroare = "Scrie seria și de la ce număr pornești."; return }
        l.fa {
            _ = try await depozit.cont.fisier("PUT", "/facturare", corp: x)
            if prima {
                try await puneSerie("factura", b, n)
                if !x.serii.contains(where: { $0.tip == "proforma" }) { try await puneSerie("proforma", "\(b.prefix(9))P", 1) }
                if !x.serii.contains(where: { $0.tip == "chitanta" }) { try await puneSerie("chitanta", "\(b.prefix(9))C", 1) }
            }
            try await depozit.iaFacturare(); try await depozit.reiaProprii(); initial = f; inapoi()
        }
    }
    private func emitent(_ b: Binding<Facturare>, _ x: Facturare) -> some View {
        Section("Pe factură") {
            Pereche {
                CampRand("CUI", b.emitent.cui, .numberPad)
                Button { l.fa { let a = try await depozit.laAnaf(x.emitent.cui); if var p = f?.emitent { Self.pune(a, &p); f?.emitent = p } } } label: { Label("De la ANAF", systemImage: "arrow.down.to.line") }.buttonStyle(StilButon(.contur, intins: false)).disabled(!cifValid(x.emitent.cui) || l.merge).accessibilityLabel("Ia datele de la ANAF")
            }
            CampuriParte(p: b.emitent, f: x, fel: .emitent)
            CampRand("Registrul Comerțului", b.emitent.regCom); CampRand("IBAN", b.emitent.iban, .asciiCapable); CampRand("Banca", b.emitent.banca)
        }
    }
    private var primaSerie: some View {
        Section { CampRand("Seria", $serie); CampRand("Pornește de la numărul", $nr, .numberPad) } header: { Text("Seria facturilor") } footer: { Text("Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") }
    }
    private static let feluri = [(tip: "factura", nume: "Facturi"), (tip: "proforma", nume: "Proforme"), (tip: "chitanta", nume: "Chitanțe")]
    private func serii(_ x: Facturare) -> some View {
        Section {
            ForEach(Self.feluri, id: \.tip) { k in ForEach(x.seriiDe(k.tip)) { s in rand(s, k.nume) } }
            if let t = tipNou {
                Picker("Pentru", selection: Binding(get: { t }, set: { tipNou = $0 })) { ForEach(Self.feluri, id: \.tip) { Text($0.nume).tag($0.tip) } }
                CampRand("Seria", $serieNoua); CampRand("Pornește de la numărul", $numarNou, .numberPad)
                Button("Adaugă seria", systemImage: "checkmark") { l.fa { try await puneSerie(t, serieNoua, Int(numarNou) ?? 1); tipNou = nil; try await dupaServer() } }.disabled(serieNoua.isEmpty || Int(numarNou) == nil || l.merge)
            } else { Button("Adaugă o serie", systemImage: "plus") { tipNou = "factura"; serieNoua = ""; numarNou = "1" }.fontWeight(.semibold).accessibilityIdentifier("serie-noua") }
        } header: { Text("Serii") } footer: { Text("Cele cu bifă se aleg singure la documentele noi.") }
    }
    private func rand(_ s: SerieFacturare, _ pentru: String) -> some View {
        Button { aleasa = s } label: {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) { Text(s.serie).font(.body.weight(.bold)).foregroundStyle(Color.scris); Text(pentru).font(.subheadline).foregroundStyle(Color.stins) }
                Spacer(minLength: 6); Chip("Urmează \(s.text)", .pal); Image(systemName: s.implicita ? "checkmark.circle.fill" : "circle").foregroundStyle(Color.accent).accessibilityLabel(s.implicita ? "Se alege singură" : "Nu se alege singură")
            }.contentShape(.rect).accessibilityElement(children: .combine)
        }.buttonStyle(.plain).disabled(l.merge)
    }
}

// MARK: Cum arată factura

/// Sigla, micșorată și pusă pe alb: PDF-ul primește doar JPEG.
private func siglaJpeg(_ d: Data) throws -> Data {
    guard let i = UIImage(data: d), i.size.width > 0, i.size.height > 0 else { throw EroareCont("Poza nu se poate citi. Încearcă alta.") }
    let k = min(1, 600 / max(i.size.width, i.size.height)), m = CGSize(width: max(1, (i.size.width * k).rounded(.down)), height: max(1, (i.size.height * k).rounded(.down))), o = UIGraphicsImageRendererFormat()
    o.scale = 1; o.opaque = true
    return UIGraphicsImageRenderer(size: m, format: o).jpegData(withCompressionQuality: 0.9) { c in UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: m)); i.draw(in: CGRect(origin: .zero, size: m)) }
}
struct AspectFacturaView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var model = ""
    @State private var culoare = ""
    @State private var foaie: Data?
    @State private var eroare: String?
    @State private var sigla: UIImage?
    @State private var alege = false
    @State private var poza: PhotosPickerItem?
    @State private var mare: URL?
    @State private var renunta = false
    /// Sigla se salvează pe loc, deci nu intră aici.
    private var schimbat: Bool { !model.isEmpty && (model != depozit.facturare?.model || culoare != depozit.facturare?.culoare) }
    private struct Proba: Encodable { struct Stil: Encodable { let model: String, culoare: String }; let linii: [LinieFactura], emitent: ParteFactura, stil: Stil }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                AlegeAspectul(foaie: foaie, eroare: eroare, modele: depozit.facturare?.modele ?? [], culori: depozit.facturare?.culori ?? [], model: $model, culoare: $culoare)
                Cartela { siglaTa }
            }.padding(16)
        }
        .background(Color.fond).navigationTitle("Cum arată factura").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .primaryAction) { Button("Vezi mare", systemImage: "arrow.up.left.and.arrow.down.right") { if let foaie { mare = try? Temporare.scrie("previzualizare.pdf", foaie) } }.disabled(foaie == nil) } }
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if schimbat { renunta = true } else { inapoi() } }.disabled(l.merge) } }
        .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inapoi() } } message: { Text("Facturile rămân cu aspectul de acum.") }
        .interactiveDismissDisabled(schimbat || l.merge)
        .modifier(Mesaje(l: l, faraInapoi: true))
        .baraJos { ButonPlin("Salvează", "checkmark", merge: l.merge) { salveaza() } }
        .quickLookPreview($mare)
        .photosPicker(isPresented: $alege, selection: $poza, matching: .images)
        .onChange(of: poza) { puneSigla() }
        .onAppear { if model.isEmpty, let f = depozit.facturare { model = f.model; culoare = f.culoare; if f.sigla != nil { l.fa { try await iaSigla() } } } }
        .task(id: "\(model)\(culoare)\(depozit.facturare?.sigla ?? "")") { await deseneaza() }
    }
    private var siglaTa: some View {
        HStack(spacing: 13) {
            if let s = sigla { Image(uiImage: s).resizable().scaledToFit().frame(width: 60, height: 44).padding(4).background(.white, in: .rect(cornerRadius: 8)).accessibilityLabel("Sigla de pe factură") } else { Patrat(simbol: "camera") }
            VStack(alignment: .leading, spacing: 2) { Text("Sigla ta").fontWeight(.semibold).foregroundStyle(Color.scris); Text("Se pune sus, pe factură").font(.subheadline).foregroundStyle(Color.stins) }
            Spacer(minLength: 4)
            if sigla != nil { ButonSimbol("Scoate sigla", "trash") { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/sigla"); sigla = nil; try await depozit.iaFacturare() } }.foregroundStyle(Color.rosu) }
            Button(sigla == nil ? "Alege" : "Schimbă") { alege = true }.font(.body.weight(.bold)).foregroundStyle(Color.accent).frame(minHeight: 44).accessibilityLabel(sigla == nil ? "Pune sigla" : "Schimbă sigla")
        }.padding(.horizontal, 18).padding(.vertical, 12).disabled(l.merge)
    }
    private func iaSigla() async throws { sigla = UIImage(data: try await depozit.cont.fisier("GET", "/facturare/sigla")) }
    private func puneSigla() {
        guard let p = poza else { return }
        poza = nil
        l.fa { guard let d = try await p.loadTransferable(type: Data.self) else { throw EroareCont("Poza nu se poate citi. Încearcă alta.") }; try await depozit.cont.trimiteSigla(siglaJpeg(d)); try await depozit.iaFacturare(); try await iaSigla() }
    }
    private func deseneaza() async {
        guard !model.isEmpty, let f = depozit.facturare else { return }
        let p = Proba(linii: [LinieFactura(nume: "Un serviciu de-al tău", pret: 120_000), LinieFactura(nume: "Un produs", cant: 2000, pret: 4500)], emitent: f.emitent, stil: .init(model: model, culoare: culoare))
        do { let d = try await depozit.cont.fisier("POST", "/facturi/pdf", corp: p); if !Task.isCancelled { foaie = d; eroare = nil } } catch { if !Task.isCancelled, !(error is CancellationError) { eroare = error.mesajCont } }
    }
    private func salveaza() {
        guard var x = depozit.facturare else { return }
        x.model = model; x.culoare = culoare; let nou = x
        l.fa { _ = try await depozit.cont.fisier("PUT", "/facturare", corp: nou); try await depozit.iaFacturare(); inapoi() }
    }
}

// MARK: SPV

/// Conectarea se face o dată, de pe calculator: acolo e semnătura electronică.
struct SPVView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var dezleaga = false
    private static let adresa = URL(string: "https://tincont.electrofield.ro/app/#/facturare")!
    var body: some View {
        let a = depozit.facturare?.anaf, legat = a?.legat == true, alt = legat && a?.cui != depozit.facturare?.emitent.cui
        List {
            if legat, !alt { conectat(a) } else { neconectat(a, alt) }
        }
        .fondulListei().navigationTitle(legat && !alt ? "SPV, e-Factura" : "Conectează SPV").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l)).refreshable { try? await depozit.iaFacturare() }
        .confirmationDialog("Deconectezi SPV?", isPresented: $dezleaga, titleVisibility: .visible) { Button("Deconectează", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/spv"); try await depozit.iaFacturare() } } } message: { Text("Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.") }
    }
    private func pana(_ a: LegaturaAnaf?) -> String { "Legătura e pentru CUI \(a?.cui ?? "")" + (a?.pana.map { ", până pe \(Zi(Date(timeIntervalSince1970: TimeInterval($0))).text). Se prelungește singură." } ?? ".") }
    @ViewBuilder private func conectat(_ a: LegaturaAnaf?) -> some View {
        Section {
            Rand("SPV e conectat", pana(a), simbol: "checkmark.shield", nuanta: .bine)
            Button("Deconectează SPV", systemImage: "link", role: .destructive) { dezleaga = true }.disabled(l.merge)
        } footer: { Text("Facturile tale pleacă singure la ANAF, iar cele de la furnizori vin la Facturi, Primite.") }.listRowBackground(Color.card)
    }
    @ViewBuilder private func neconectat(_ a: LegaturaAnaf?, _ alt: Bool) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 8) {
                Image(systemName: "checkmark.shield").font(.system(size: 40, weight: .semibold)).foregroundStyle(Color.portocaliu).accessibilityHidden(true)
                Text("O faci o dată, de pe calculator").font(.title2.weight(.heavy))
                Text("Semnătura electronică e acolo. După aceea, facturile pleacă și vin singure, și pe telefon.")
            }.foregroundStyle(.white).padding(.vertical, 10)
        }.listRowBackground(Color.cobalt)
        if alt { Section { Text("\(pana(a)) Pe facturi ai alt CUI, deci nu pleacă în SPV. Conectează din nou.").foregroundStyle(Color.atentie) }.listRowBackground(Color.atentiePal) }
        else if a?.expirat == true { Section { Text("Legătura a expirat. Conectează din nou.").foregroundStyle(Color.atentie) }.listRowBackground(Color.atentiePal) }
        Section {
            VStack(alignment: .leading, spacing: 15) {
                Pas(nr: 1, titlu: "Deschide ȚinCont pe calculator", detaliu: "tincont.electrofield.ro, cu același cont")
                Pas(nr: 2, titlu: "Mergi la Facturi, apoi Setările facturilor", detaliu: "Apeși Conectează SPV")
                Pas(nr: 3, titlu: "Alegi semnătura și scrii codul", detaliu: "Durează un minut")
            }.padding(.vertical, 6)
        }.listRowBackground(Color.card)
        Section {
            ShareLink(item: Self.adresa) { Label("Trimite-mi adresa pe calculator", systemImage: "paperplane") }.buttonStyle(StilButon(.plin)).listRowInsets(EdgeInsets())
            ButonPlin("Copiază adresa", "doc.on.doc", fel: .contur) { UIPasteboard.general.string = Self.adresa.absoluteString; l.mesaj = "Adresa e copiată" }.listRowInsets(EdgeInsets(top: 10, leading: 0, bottom: 0, trailing: 0))
        } footer: { Text("Certificatul nu ajunge la noi. ANAF ne dă doar permisiunea, pe care o poți retrage oricând.") }.listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}
