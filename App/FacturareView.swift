import SwiftUI
import PhotosUI
import QuickLook
import EvidentaCore

private func ziuaDin(_ iso: String?) -> String { iso.flatMap { Zi(iso: $0) }?.text ?? "" }
private func pretScris(_ b: Int64) -> String { b == 0 ? "" : Bani(b).text }
private func simplu(_ s: String) -> String { s.trimmingCharacters(in: .whitespaces).folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "ro_RO")) }
private func contine(_ s: String, _ c: String) -> Bool { c.isEmpty || simplu(s).contains(c) }
/// Scrie fișierul într-un loc temporar, ca să poată fi văzut sau trimis.
private func fisier(_ nume: String, _ d: Data) throws -> URL { let u = URL.temporaryDirectory.appending(path: nume); try d.write(to: u, options: .atomic); return u }
private extension Color { init(hex: String) { let v = Int(hex.dropFirst(), radix: 16) ?? 0; self.init(red: Double(v >> 16 & 255) / 255, green: Double(v >> 8 & 255) / 255, blue: Double(v & 255) / 255) } }
private struct ListaDeClienti: Decodable { let clienti: [ParteFactura] }

/// Un rând cu numele în stânga și ce scrie omul în dreapta.
private struct CampRand: View {
    let titlu: String
    @Binding var text: String
    var tastatura = UIKeyboardType.default
    @Environment(\.dynamicTypeSize) private var marime
    init(_ titlu: String, _ text: Binding<String>, _ tastatura: UIKeyboardType = .default) { self.titlu = titlu; _text = text; self.tastatura = tastatura }
    var body: some View {
        let a = marime.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 14))
        a {
            Text(titlu).layoutPriority(1).accessibilityHidden(true)
            TextField("", text: $text).keyboardType(tastatura).multilineTextAlignment(.trailing).textInputAutocapitalization(tastatura == .emailAddress ? .never : .sentences).autocorrectionDisabled()
                // La numere se selectează tot, ca cifra nouă să o înlocuiască pe cea veche, nu să se lipească de ea.
                .onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { n in
                    guard let c = n.object as? UITextField, c.keyboardType == .numberPad || c.keyboardType == .decimalPad else { return }
                    DispatchQueue.main.async { c.selectedTextRange = c.textRange(from: c.beginningOfDocument, to: c.endOfDocument) }
                }
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }
    }
}
private struct CardTotal: View {
    let titlu: String, detaliu: String
    var body: some View {
        Section { VStack(alignment: .leading, spacing: 4) { Text(titlu).font(.title2.bold()).monospacedDigit(); Text(detaliu) }.foregroundStyle(.white).accessibilityElement(children: .combine).listRowBackground(Color.cobalt) }
    }
}

/// Ce au în comun ecranele de facturare: o cerere odată, eroarea arătată omului și mesajul de la sfârșit.
@MainActor @Observable private final class Lucru {
    var merge = false
    var eroare: String?
    var mesaj: String?
    func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !merge else { return }
        merge = true
        Task { do { try await f() } catch { if !(error is CancellationError) { eroare = error.mesajCont } }; merge = false }
    }
}
private struct Mesaje: ViewModifier {
    @Bindable var l: Lucru
    /// Ecranul are deja „Renunță” sau „Gata” în locul săgeții.
    var faraInapoi = false
    func body(content: Content) -> some View {
        content
            .navigationBarBackButtonHidden(faraInapoi || l.merge).interactiveDismissDisabled(l.merge)
            .background { Color.clear.alert("Nu a mers", isPresented: Binding(get: { l.eroare != nil }, set: { if !$0 { l.eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(l.eroare ?? "") } }
            .overlay(alignment: .bottom) {
                if let m = l.mesaj {
                    Text(m).font(.subheadline.weight(.semibold)).foregroundStyle(Color(.systemBackground)).padding(.horizontal, 18).padding(.vertical, 12).background(Color(.label), in: .rect(cornerRadius: 14)).padding(24)
                        .task(id: m) { AccessibilityNotification.Announcement(m).post(); try? await Task.sleep(for: .seconds(3.5)); if !Task.isCancelled { l.mesaj = nil } }
                }
            }
            .animation(.default, value: l.mesaj)
    }
}
private struct ButonLucru: View {
    let titlu: String, merge: Bool, actiune: () -> Void
    init(_ titlu: String, _ merge: Bool, _ actiune: @escaping () -> Void) { self.titlu = titlu; self.merge = merge; self.actiune = actiune }
    var body: some View { Button(action: actiune) { HStack { Spacer(); if merge { ProgressView() } else { Text(titlu).fontWeight(.semibold) }; Spacer() } }.disabled(merge).accessibilityLabel(titlu).accessibilityIdentifier(titlu) }
}

// MARK: Lista

/// Toate facturile: cele făcute aici și cele neplătite din Oblio.
struct ToateFacturile: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var tip = "factura"
    @State private var documente: [DocumentFactura]?
    @State private var dupa: String?
    @State private var primite: [FacturaPrimita]?
    @State private var ascunse = false
    @State private var luata = "factura"
    @State private var oblio = false
    @State private var leaga = false
    @State private var noua: Noua?
    private struct Noua: Identifiable { let id = UUID() }

    var body: some View {
        let f = depozit.facturare
        List {
            if let f, f.gata || oblio {
                deIncasat
                sprePlati
                if f.gata { proprii }
                if oblio { dinOblio(f.gata) }
            } else if f != nil {
                Section {
                    VStack(spacing: 10) { Image(systemName: "doc.text").font(.system(size: 44)).foregroundStyle(.secondary); Text("Fă facturile direct de aici").font(.headline); Text("Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura.").multilineTextAlignment(.center).foregroundStyle(.secondary) }.frame(maxWidth: .infinity).padding(.vertical, 12)
                    NavigationLink { FacturareSetari() } label: { Text("Pornește facturarea").fontWeight(.semibold).foregroundStyle(Color.accentColor) }
                }
                Section { Button("Folosesc Oblio", systemImage: "link") { leaga = true } } footer: { Text("Dacă facturezi deja în Oblio și vrei să rămâi acolo, legi contul și le vezi aici.") }
                sprePlati
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } } footer: { Text("Facturile nu au venit.") } }
        }
        .navigationTitle("Facturi").navigationBarTitleDisplayMode(.inline)
        .toolbar { if f?.gata == true { ToolbarItem(placement: .primaryAction) { NavigationLink { FacturareSetari() } label: { Label("Setările facturilor", systemImage: "gearshape") } } } }
        .refreshable { do { try await ia() } catch { l.eroare = error.mesajCont } }
        .sheet(isPresented: $leaga, onDismiss: { l.fa { try await ia() } }) { OblioView() }
        .sheet(item: $noua, onDismiss: { l.fa { try await ia() } }) { _ in NavigationStack { DocumentNouView(dinProforma: nil) } }
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { try await ia() } }
        // Lista se ia când se termină ce era în lucru; o singură încercare pentru fiecare filă, ca o eroare să nu se repete la nesfârșit.
        .task(id: "\(tip)\(l.merge)") { if tip != luata, !l.merge { luata = tip; l.fa { try await documentele() } } }
    }
    private func ia() async throws {
        oblio = (try? depozit.contOblio()) != nil
        try await depozit.iaFacturare(); try await depozit.reiaProprii(); try await documentele()
        if oblio, depozit.facturi == nil { do { try await depozit.reiaFacturi() } catch { throw EroareCont(mesajOblio(error)) } }
    }
    private func documentele(maiMult: Bool = false) async throws {
        guard depozit.facturare?.gata == true else { return }
        let d = maiMult ? "&dupa=" + (dupa?.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "") : ""
        if tip == "primite" { let r: FacturaPrimita.Lista = try await depozit.cont.api("GET", "/primite" + (maiMult ? "?" + d.dropFirst() : "")); primite = maiMult ? (primite ?? []) + r.primite : r.primite; dupa = r.dupa; return }
        let r: DocumentFactura.Lista = try await depozit.cont.api("GET", "/facturi?tip=\(tip)\(d)")
        documente = maiMult ? (documente ?? []) + r.facturi : r.facturi; dupa = r.dupa
    }
    private var sprePlati: some View { Section { NavigationLink { PlatiView() } label: { Label { VStack(alignment: .leading) { Text("Facturi și plăți"); Text("Ce e plătit, ce nu și ce nu are factură").font(.footnote).foregroundStyle(.secondary) } } icon: { Image(systemName: "arrow.left.arrow.right") } }.accessibilityIdentifier("spre-plati") } }
    @ViewBuilder private var deIncasat: some View {
        let x = depozit.deIncasat, z = x.filter { $0.intarziere(depozit.azi) > 0 }.count
        if !x.isEmpty { CardTotal(titlu: "\(FacturaDeIncasat.totalLei(x).text) lei de încasat", detaliu: (x.count == 1 ? "O factură neplătită" : "\(x.count) facturi neplătite") + (z == 0 ? "" : z == 1 ? ", una întârziată" : ", \(z) întârziate")) }
    }
    @ViewBuilder private var proprii: some View {
        Section { ButonLucru("Factură nouă", false) { noua = Noua() } }
        Section {
            Picker("Ce documente", selection: $tip) { Text("Facturi").tag("factura"); Text("Proforme").tag("proforma"); Text("Chitanțe").tag("chitanta"); if depozit.facturare?.anaf?.disponibil == true { Text("Primite").tag("primite") } }.pickerStyle(.segmented)
                .onChange(of: tip) { documente = nil; primite = nil }
            if tip == "primite" { primitele }
            else if let d = documente {
                if d.isEmpty { Text(tip == "chitanta" ? "Nicio chitanță încă. Se face din factura plătită în numerar." : tip == "proforma" ? "Nicio proformă încă" : "Nicio factură încă").foregroundStyle(.secondary) }
                ForEach(d) { x in NavigationLink { DocumentView(id: x.id) } label: { RandDocument(x: x, azi: depozit.azi) }.accessibilityIdentifier("doc-\(x.document)") }
                if dupa != nil { Button("Arată mai multe", systemImage: "plus") { l.fa { try await documentele(maiMult: true) } }.disabled(l.merge) }
            } else { HStack { Spacer(); ProgressView(); Spacer() } }
        } footer: { if tip == "primite" { Text("Le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.") } }
    }
    /// Facturile de la furnizori, venite din e-Factura.
    @ViewBuilder private var primitele: some View {
        let legat = depozit.facturare?.anaf?.legat == true
        if let t = primite {
            let v = ascunse ? t : t.filter { $0.stare != "ascunsa" }
            if v.isEmpty { Text(legat ? "Nicio factură primită încă. Le căutăm singuri de câteva ori pe zi." : "Facturile de la furnizori vin singure aici după ce conectezi SPV.").foregroundStyle(.secondary) }
            ForEach(v) { x in NavigationLink { PrimitaView(id: x.id) } label: { RandPrimita(x: x, azi: depozit.azi, trecuta: depozit.evidenta.map { e in x.inRegistru(e.registru) != nil } ?? false) }.accessibilityIdentifier("primita-\(x.numar)") }
            if dupa != nil { Button("Arată mai multe", systemImage: "plus") { l.fa { try await documentele(maiMult: true) } }.disabled(l.merge) }
            if legat { Button("Caută acum în SPV", systemImage: "arrow.clockwise") { l.fa { let r: FacturaPrimita.Lista = try await depozit.cont.api("POST", "/primite"); primite = r.primite; dupa = r.dupa; let n = r.noi ?? 0; l.mesaj = n == 0 ? "Nimic nou" : n == 1 ? "A venit o factură" : "Au venit \(n) facturi" } }.disabled(l.merge) }
            else { NavigationLink { FacturareSetari() } label: { Label("Conectează SPV", systemImage: "checkmark.seal") } }
            if t.contains(where: { $0.stare == "ascunsa" }) { Toggle("Arată și cele ascunse", isOn: $ascunse) }
        } else { HStack { Spacer(); ProgressView(); Spacer() } }
    }
    @ViewBuilder private func dinOblio(_ gata: Bool) -> some View {
        let o = depozit.deIncasat.filter { !$0.id.hasPrefix("tc-") }
        Section(gata ? "De încasat din Oblio" : "Din Oblio") {
            if o.isEmpty { Label("Toate facturile din Oblio sunt plătite", systemImage: "checkmark.circle") }
            ForEach(o) { f in NavigationLink { FacturaView(id: f.id) } label: { RandDeIncasat(f: f, azi: depozit.azi) } }
        }
        if !gata {
            Section { NavigationLink("Factură nouă în Oblio") { FacturaNouaView() }.fontWeight(.semibold).foregroundStyle(Color.accentColor) }
            Section { NavigationLink { FacturareSetari() } label: { Label("Facturează direct din ȚinCont", systemImage: "sparkles") } } footer: { Text("Cu o serie nouă, fără alt program. Clienții din Oblio se aduc cu o apăsare.") }
        }
    }
}
/// Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură.
struct PlatiView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var primite: [FacturaPrimita]?
    @State private var toate: Set<String> = []
    @Environment(Abonament.self) private var abonament
    @State private var operatiune: Operatiune?
    @State private var extras = false

    var body: some View {
        List {
            if let p = primite, let e = depozit.evidenta {
                let x = FacturiSiPlati(registru: e.registru, facturi: depozit.deIncasat, primite: p, azi: depozit.azi) { depozit.pozaBon($0) != nil || depozit.cont.areDocument($0) }
                if x.totulSePotriveste {
                    Section { VStack(spacing: 10) { Image(systemName: "checkmark.circle").font(.system(size: 44)).foregroundStyle(.secondary); Text("Totul se potrivește").font(.headline); Text("Nicio factură neplătită și nicio mișcare fără factură în ultimele 12 luni.").multilineTextAlignment(.center).foregroundStyle(.secondary) }.frame(maxWidth: .infinity).padding(.vertical, 12) }
                }
                parte("De primit de la clienți", x.totalDePrimit, x.dePrimit, "Când apar banii în extras, factura se marchează plătită.") { f in
                    let z = f.intarziere(depozit.azi)
                    NavigationLink { if f.id.hasPrefix("tc-") { DocumentView(id: String(f.id.dropFirst(3))) } else { FacturaView(id: f.id) } } label: { rand(f.client, f.document + (f.scadenta.map { ", scadentă pe \($0.text)" } ?? ""), f.rest.text + (f.inLei ? "" : " \(f.moneda)"), z > 0 ? "Întârziată \(zile(z))" : nil, true) }
                }
                parte("De plătit la furnizori", x.totalDePlatit, x.dePlatit, "Vin din SPV. După ce plătești, apasă factura și trece-o la cheltuieli.") { f in
                    let par = x.parPlatite.contains(f.id), t = f.eticheta(depozit.azi)
                    NavigationLink { PrimitaView(id: f.id) } label: { rand(f.nume, f.numar + (f.scadenta.map { ", scadentă pe " + ziuaDin($0) } ?? ""), f.plata.text + (f.moneda == "RON" ? "" : " \(f.moneda)"), par ? "Pare plătită deja" : t == "Nouă" ? nil : t, !par) }
                }
                parte("Bani intrați fără factură", x.totalIncasariFara, x.incasariFara, "Apasă încasarea și scrie numărul facturii sau al bonului. Dacă nu e venit din activitate, oprești asta tot acolo.") { o in miscare(o) }
                parte("Plăți fără factură", x.totalPlatiFara, x.platiFara, "Apasă plata și atașează factura. Fără ea nu e cheltuială.") { o in miscare(o) }
                Section { Button("Importă extrasul bancar", systemImage: "building.columns") { abonament.cuAcces { extras = true } } } footer: { Text("Lista se face din facturi și din extrasul bancar. Cu cât extrasul e mai nou, cu atât e mai exactă.") }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } } footer: { Text("Facturile nu au venit.") } }
        }
        .navigationTitle("Facturi și plăți").navigationBarTitleDisplayMode(.inline)
        .refreshable { do { try await ia() } catch { l.eroare = error.mesajCont } }
        .sheet(item: $operatiune) { AdaugaView(modifica: $0) }
        .sheet(isPresented: $extras) { ExtrasView() }
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { try await ia() } }
    }
    private func ia() async throws {
        try await depozit.iaFacturare(); try await depozit.reiaProprii(); var t: [FacturaPrimita] = [], dupa: String?
        if depozit.facturare?.gata == true, depozit.facturare?.anaf?.disponibil == true {
            repeat {
                let r: FacturaPrimita.Lista = try await depozit.cont.api("GET", "/primite" + (dupa.map { "?dupa=" + ($0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "") } ?? ""))
                t += r.primite; dupa = r.primite.isEmpty ? nil : r.dupa
            } while dupa != nil && t.count < 1_000
        }
        primite = t
    }
    @ViewBuilder private func parte<T: Identifiable>(_ titlu: String, _ total: Bani, _ lista: [T], _ subsol: String, @ViewBuilder _ rand: @escaping (T) -> some View) -> some View {
        if !lista.isEmpty {
            let tot = toate.contains(titlu) || lista.count <= 9
            Section { ForEach(tot ? lista : Array(lista.prefix(8))) { rand($0) }; if !tot { Button("Arată toate cele \(lista.count)", systemImage: "plus") { toate.insert(titlu) } } } header: { Text("\(titlu): \(total.text) lei") } footer: { Text(subsol) }
        }
    }
    /// Din lunile închise se vede, dar nu se mai poate schimba.
    private func miscare(_ o: Operatiune) -> some View {
        let poate = depozit.evidenta?.registru.sePoateModifica(o.id) == true
        return Button { operatiune = o } label: { rand(o.explicatie, o.data.text, o.suma.text, poate ? nil : "Lună închisă", false) }.buttonStyle(.plain).disabled(!poate).accessibilityIdentifier("miscare-\(o.id)")
    }
    private func rand(_ nume: String, _ detaliu: String, _ suma: String, _ eticheta: String?, _ tare: Bool) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) { Text(nume); Text(detaliu).font(.footnote).foregroundStyle(.secondary); if let e = eticheta { Chip(e, tare ? .portocaliu : .pal) } }
            Spacer(minLength: 8); Text(suma).fontWeight(.semibold).monospacedDigit()
        }.contentShape(.rect).accessibilityElement(children: .combine)
    }
}

private struct RandDocument: View {
    let x: DocumentFactura, azi: Zi
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(x.client)
                Text(x.document + (x.tip == "storno" ? ", storno, " : ", ") + ziuaDin(x.emisa)).font(.footnote).foregroundStyle(.secondary)
                if let e = x.eticheta(azi) { Chip(e, x.stare == "intarziata" || (x.spv == false && ["neplatita", "emisa"].contains(x.stare)) ? .portocaliu : .pal) }
            }
            Spacer(minLength: 8)
            Text(Bani(x.total).text + (x.moneda == "RON" ? "" : " \(x.moneda)")).fontWeight(.semibold).monospacedDigit()
        }.accessibilityElement(children: .combine)
    }
}

private struct RandPrimita: View {
    let x: FacturaPrimita, azi: Zi, trecuta: Bool
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(x.nume)
                Text(x.numar + ", " + ziuaDin(x.emisa)).font(.footnote).foregroundStyle(.secondary)
                Chip(x.eticheta(azi, eInRegistru: trecuta), x.stare == "noua" && x.seCheltuie && !trecuta ? .portocaliu : .pal)
            }
            Spacer(minLength: 8)
            Text(Bani(x.total).text + (x.moneda == "RON" ? "" : " \(x.moneda)")).fontWeight(.semibold).monospacedDigit()
        }.accessibilityElement(children: .combine)
    }
}

// MARK: O factură primită

/// O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă.
struct PrimitaView: View {
    let id: String
    @Environment(Depozit.self) private var depozit
    @Environment(Abonament.self) private var abonament
    @State private var l = Lucru()
    @State private var f: FacturaPrimita?
    @State private var plata: Trecere?
    @State private var oferta = false
    @State private var pdf: URL?
    @State private var original: URL?
    private struct Trecere: Identifiable { let id = UUID(), factura: FacturaPrimita, pdf: Data, veche: Operatiune? }
    private struct Stare: Encodable { let stare: String }

    var body: some View {
        List {
            if let x = f {
                let trecuta = depozit.evidenta.flatMap { e in x.inRegistru(e.registru) }
                CardTotal(titlu: x.suma, detaliu: x.nume + ". " + x.eticheta(depozit.azi, eInRegistru: trecuta != nil))
                Section {
                    LabeledContent("Număr", value: x.numar); LabeledContent("Emisă", value: ziuaDin(x.emisa))
                    if let s = x.scadenta { LabeledContent("De plătit până la", value: ziuaDin(s)) }
                    if x.seCheltuie, x.plata.valoare != x.total { RandSuma(titlu: "De plătit acum", suma: x.plata.text, detaliu: "Fără avansul plătit deja", tare: true) }
                    if let c = x.furnizor.cui, !c.isEmpty { LabeledContent("CUI", value: c) }
                    if let a = x.furnizor.adresa, !a.isEmpty { LabeledContent("Adresa", value: a) }
                }
                if let o = trecuta { laCheltuieli(x, o) } else if x.stare == "noua", x.seCheltuie { cheltuiala(x) }
                if let t = x.lamurire { Section { Label { Text(t).font(.subheadline) } icon: { Image(systemName: "info.circle") } } }
                if let n = x.linii, !n.isEmpty {
                    Section { ForEach(Array(n.enumerated()), id: \.offset) { _, y in RandSuma(titlu: y.nume.isEmpty ? "Fără denumire" : y.nume, suma: Bani(y.valoare).text, detaliu: "\(Cantitate.text(y.cant)) \(y.um) × \(Bani(y.pret).text)".replacingOccurrences(of: "  ", with: " ")) } } header: { Text("Ce ai cumpărat") } footer: { if let t = x.tva, t != 0 { Text("Din total, TVA \(Bani(t).text). Nu îl deduci, deci intră tot la cheltuieli.") } }
                }
                Section {
                    if x.tip != "necitita" { Button("Vezi sau trimite PDF-ul", systemImage: "doc.richtext") { l.fa { pdf = try fisier("Primita-\(id).pdf", try await depozit.cont.fisier("GET", "/primite/\(id)/pdf")) } }.disabled(l.merge) }
                    if x.original == false { Text("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.").foregroundStyle(.secondary) }
                    else if let u = original { ShareLink(item: u) { Label("Salvează sau trimite originalul", systemImage: "square.and.arrow.up") } }
                    else { Button("Originalul cu sigiliul ANAF", systemImage: "checkmark.seal") { l.fa { original = try fisier("Primita-\(id)-ANAF.zip", try await depozit.cont.fisier("GET", "/primite/\(id)/arhiva")) } }.disabled(l.merge) }
                } header: { Text("Documentul") } footer: { if let p = x.pana { Text("Se păstrează până pe \(ziuaDin(p)).") } }
                if trecuta == nil { Section {
                    if x.stare == "folosita" { Button("Nu e la cheltuieli, pune-o la noi", systemImage: "arrow.uturn.backward") { pune("noua") }.disabled(l.merge) }
                    else if x.stare == "ascunsa" { Button("Arată din nou în listă", systemImage: "eye") { pune("noua") }.disabled(l.merge) }
                    else { Button("Ascunde din listă", systemImage: "eye.slash") { pune("ascunsa") }.disabled(l.merge) }
                } footer: { if x.stare == "noua" { Text("Ascunde-o dacă nu e pentru activitatea ta.") } } }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
        }
        .navigationTitle("Factură primită").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l))
        .quickLookPreview($pdf)
        .task { l.fa { try await ia() } }
        .sheet(item: $plata, onDismiss: { l.fa { try await ia() } }) { t in AdaugaView(factura: t.factura, pdf: t.pdf, modifica: t.veche) }
        .sheet(isPresented: $oferta) { OfertaView() }
    }
    /// Plata e deja în registru; se vede care e și se mai poate trece o rată.
    private func laCheltuieli(_ x: FacturaPrimita, _ o: Operatiune) -> some View {
        Section {
            LabeledContent { Text("\(o.suma.text) lei") } label: { VStack(alignment: .leading, spacing: 2) { Text(o.explicatie); Text(o.data.text).font(.footnote).foregroundStyle(.secondary) } }
            Button("Trece încă o plată", systemImage: "plus") { trece(x, nil) }.disabled(l.merge)
        } header: { Text("E la cheltuieli") } footer: { Text("Dacă o plătești în rate, treci și plata următoare.") }
    }
    @ViewBuilder private func cheltuiala(_ x: FacturaPrimita) -> some View {
        let p = depozit.evidenta.map { e in x.platiPotrivite(e.registru) { depozit.pozaBon($0) != nil || depozit.cont.areDocument($0) } } ?? []
        if !p.isEmpty {
            Section {
                ForEach(p) { o in Button { trece(x, o) } label: { VStack(alignment: .leading, spacing: 2) { Text(o.explicatie); Text("\(o.data.text), \(o.suma.text) lei").font(.footnote).foregroundStyle(.secondary) } }.accessibilityIdentifier("plata-\(o.explicatie)") }.disabled(l.merge)
            } header: { Text("Ai plătit-o deja?") } footer: { Text("Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea.") }
        }
        Section { ButonLucru(p.isEmpty ? "Trece la cheltuieli" : "Trece ca plată nouă", l.merge) { trece(x, nil) } } footer: { Text("Devine cheltuială în ziua în care o plătești, nu când o primești.") }
    }
    private func ia() async throws {
        let y: FacturaPrimita = try await depozit.cont.api("GET", "/primite/\(id)"); f = y
        // Plata poate fi salvată fără ca semnul să fi ajuns la server; atunci îl punem acum.
        if y.stare == "noua", let r = depozit.evidenta?.registru, y.inRegistru(r) != nil { f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: "folosita")) }
    }
    private func pune(_ s: String) { l.fa { f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: s)) } }
    private func trece(_ x: FacturaPrimita, _ o: Operatiune?) {
        guard abonament.acces else { oferta = true; return }
        l.fa {
            let b = try await depozit.cont.fisier("GET", "/primite/\(id)/pdf")
            // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
            if let o, depozit.evidenta?.registru.sePoateModifica(o.id) != true { try depozit.salveazaPoza(b, id: o.id); f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: "folosita")); l.mesaj = "Factura e atașată plății" }
            else { plata = Trecere(factura: x, pdf: b, veche: o) }
        }
    }
}

// MARK: Un document emis

/// Se vede, se trimite, se încasează sau se stornează. Nu se modifică.
struct DocumentView: View {
    @State var id: String
    var faraInapoi = false
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var f: DocumentFactura?
    @State private var x: DetaliiFactura?
    @State private var catre = ""
    @State private var data = Date()
    @State private var suma = ""
    @State private var lei = ""
    @State private var mod = Mod.banca
    @State private var chitanta = true
    @State private var cheie = UUID().uuidString
    @State private var pdf: URL?
    @State private var xml: URL?
    @State private var sigiliu: URL?
    @State private var deScos: Int?
    @State private var storno = false
    @State private var factura = false

    var body: some View {
        Form {
            if let f, let x {
                CardTotal(titlu: f.suma, detaliu: [f.client, f.eticheta(depozit.azi) ?? ""].filter { !$0.isEmpty }.joined(separator: ". "))
                detalii(f, x)
                if f.tip == "proforma", f.stare != "facturata" { Section { ButonLucru("Fă factura", false) { factura = true } } }
                trimitere(f)
                if f.tip == "factura", f.rest > 0 { incasare(f) }
                if !x.incasari.isEmpty { plati(x) }
                if f.tip == "factura" || f.tip == "storno" { eFactura(f, x) }
                if f.tip == "factura", f.stare != "stornata" { Section { Button("Stornează factura", systemImage: "arrow.uturn.backward", role: .destructive) { storno = true }.disabled(l.merge) } footer: { Text("O factură emisă nu se schimbă și nu se șterge. Dacă e greșită, o stornezi și faci alta.") } }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
        }
        .navigationTitle(f.map { "\($0.numeTip) \($0.document)" } ?? "Factură").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l, faraInapoi: faraInapoi))
        .quickLookPreview($pdf)
        .task(id: id) { l.fa { try await ia() } }
        .task(id: inLucru) { await vegheaza() }
        .sheet(isPresented: $factura, onDismiss: { l.fa { try await ia() } }) { NavigationStack { DocumentNouView(dinProforma: id) } }
        .alert("Stornezi \(f?.document ?? "")?", isPresented: $storno) { Button("Stornează", role: .destructive) { storneaza() }; Button("Renunță", role: .cancel) {} } message: { Text("Se emite o factură cu aceeași sumă, cu minus. " + (x?.incasari.isEmpty == false ? "Dacă dai banii înapoi, treci plata și în registru." : "Nu mai apare la de încasat.")) }
        .background { Color.clear.alert("Scoți plata de pe factură?", isPresented: Binding(get: { deScos != nil }, set: { if !$0 { deScos = nil } }), presenting: deScos) { i in Button("Scoate plata", role: .destructive) { l.fa { pune(try await depozit.cont.fisier("DELETE", "/facturi/\(id)/incasare?i=\(i)")); try await depozit.reiaProprii() } }; Button("Renunță", role: .cancel) {} } message: { _ in Text("Factura redevine neplătită. Încasarea rămâne în registru, de unde o poți șterge separat.") } }
    }
    private func ia() async throws { if depozit.facturare == nil { try await depozit.iaFacturare() }; pune(try await depozit.cont.fisier("GET", "/facturi/\(id)")) }
    private func pune(_ d: Data) {
        guard let a = try? JSONDecoder().decode(DocumentFactura.self, from: d), let b = try? JSONDecoder().decode(DetaliiFactura.self, from: d) else { l.eroare = "Serverul a trimis un răspuns neașteptat. Încearcă mai târziu."; return }
        f = a; x = b; catre = a.trimisa?.catre ?? b.continut.client.email; suma = Bani(a.rest).text; lei = ""; cheie = UUID().uuidString; data = (depozit.facturare?.ziua(depozit.azi) ?? depozit.azi).date
        xml = nil; sigiliu = nil
    }
    /// Împrospătează documentul fără să atingă ce a scris omul.
    private func arata(_ d: Data) { if let a = try? JSONDecoder().decode(DocumentFactura.self, from: d), let b = try? JSONDecoder().decode(DetaliiFactura.self, from: d) { f = a; x = b } }
    /// Dacă serverul refuză, starea s-a putut schimba, deci se ia din nou înainte să apară motivul.
    private func trimiteAnaf() async throws {
        do { arata(try await depozit.cont.fisier("POST", "/facturi/\(id)/anaf")) }
        catch let e { try? await depozit.iaFacturare(); if let d = try? await depozit.cont.fisier("GET", "/facturi/\(id)") { arata(d) }; throw e }
    }
    private var inLucru: Bool { f?.anaf == "trimite" || f?.anaf == "prelucrare" }
    /// Cât ANAF verifică factura, ecranul se împrospătează singur, de câteva ori. Ce a scris omul rămâne.
    private func vegheaza() async {
        for _ in 0..<8 where inLucru {
            guard (try? await Task.sleep(for: .seconds(16))) != nil else { return }
            guard !l.merge, let j = try? await depozit.cont.fisier("GET", "/facturi/\(id)"), !l.merge, let a = try? JSONDecoder().decode(DocumentFactura.self, from: j), let b = try? JSONDecoder().decode(DetaliiFactura.self, from: j) else { continue }
            if a.anaf == "ok" { let d = depozit; Task { try? await d.reiaProprii() } }
            f = a; x = b
        }
    }
    @ViewBuilder private func detalii(_ f: DocumentFactura, _ x: DetaliiFactura) -> some View {
        Section {
            LabeledContent("Emisă", value: ziuaDin(f.emisa))
            if f.tip == "factura", f.stare != "platita", f.stare != "stornata", let s = f.scadenta { LabeledContent("De plătit până la", value: ziuaDin(s)) }
            if f.tip == "factura", f.rest > 0, f.rest < f.total { LabeledContent("Rest de plată", value: "\(Bani(f.rest).text) \(f.moneda == "RON" ? "lei" : f.moneda)") }
            if let t = x.continut.totalLei { LabeledContent("În lei, la cursul BNR \(x.continut.curs ?? "")", value: "\(Bani(t).text) lei") }
            if let p = x.continut.pentru { LabeledContent("Pentru", value: p) }
            if let r = x.continut.referinta { LabeledContent("Stornează", value: r) }
            ForEach(Array(x.continut.linii.enumerated()), id: \.offset) { _, y in RandSuma(titlu: y.nume, suma: y.suma.text, detaliu: "\(Cantitate.text(y.cant)) \(y.um) × \(Bani(y.pret).text)") }
            if let s = x.stornata { NavigationLink { DocumentView(id: s) } label: { Label("Vezi factura de storno", systemImage: "arrow.uturn.backward") } }
            if let s = x.facturata { NavigationLink { DocumentView(id: s) } label: { Label("Vezi factura făcută din ea", systemImage: "doc.text") } }
        }
    }
    private func trimitere(_ f: DocumentFactura) -> some View {
        Section {
            Button("Vezi sau trimite PDF-ul", systemImage: "doc.richtext") { l.fa { pdf = try fisier("\(f.serie)-\(f.numar).pdf", try await depozit.cont.fisier("GET", "/facturi/\(id)/pdf")) } }.disabled(l.merge)
            if depozit.facturare?.trimite == true {
                CampRand("Emailul clientului", $catre, .emailAddress)
                Button(f.trimisa == nil ? "Trimite pe email" : "Trimite din nou pe email", systemImage: "paperplane") { let a = catre.trimmingCharacters(in: .whitespaces); l.fa { pune(try await depozit.cont.fisier("POST", "/facturi/\(id)/trimite", corp: ["catre": a])); l.mesaj = "Emailul a plecat la \(a)" } }.disabled(!catre.contains("@") || l.merge)
            }
        } header: { Text("Trimite") } footer: { if let t = f.trimisa { Text("Trimisă pe \(Zi(Date(timeIntervalSince1970: TimeInterval(t.la))).text) la \(t.catre).") } }
    }
    @ViewBuilder private func incasare(_ f: DocumentFactura) -> some View {
        let inLei = f.moneda == "RON"
        if let r = depozit.deIncasat.first(where: { $0.id == "tc-\(id)" })?.dinRegistru {
            Section { ButonLucru("Trece plata pe factură", l.merge) { l.fa { if let m = await depozit.marcheaza([IncasareOblio(serie: f.serie, numar: f.numar, data: r.data, suma: r.suma, mod: r.mod, document: f.document)]) { throw EroareCont(m) }; try await ia() } } } footer: { Text("Plata de \(r.suma.text) lei din \(r.data.text) e deja în registru. Mai trebuie trecută pe factură.") }
        } else {
            Section {
                DatePicker("Data plății", selection: $data, in: ...max(depozit.azi.date, data), displayedComponents: .date)
                CampBani(titlu: inLei ? "Suma, lei" : "Suma, \(f.moneda)", text: $suma)
                if !inLei { CampBani(titlu: "Suma în lei", text: $lei) }
                Picker("Cum s-a plătit", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }.pickerStyle(.segmented)
                if mod == .numerar, inLei { Toggle("Fă și chitanța", isOn: $chitanta) }
                ButonLucru("Trece încasarea", l.merge) { incaseaza(f) }
            } header: { Text("A fost plătită") } footer: { Text(inLei ? "Intră în registru ca venit." : "În registru intră suma în lei, cât ți-a ajuns în cont sau la cursul BNR din ziua plății.") }
        }
    }
    private struct DeIncasat: Encodable { let data: String, suma: Int64, tip: String, document: String }
    private struct DeChitanta: Encodable { let suma: Int64, emisa: String, cheie: String }
    private func incaseaza(_ f: DocumentFactura) {
        guard let s = Bani(text: suma), s > .zero else { l.eroare = "Scrie suma primită."; return }
        guard s.valoare <= f.rest else { l.eroare = "Suma e mai mare decât restul de plată, \(Bani(f.rest).text)."; return }
        let inLei = f.moneda == "RON"
        guard let b = inLei ? s : Bani(text: lei), b > .zero else { l.eroare = "Scrie și suma în lei."; return }
        let z = Zi(data), m = mod, c = mod == .numerar && inLei && chitanta
        l.fa {
            // Întâi pe factură: aceeași plată trimisă din nou rămâne una singură, deci o reluare nu încurcă nimic.
            if c { _ = try await depozit.cont.fisier("POST", "/facturi/\(id)/chitanta", corp: DeChitanta(suma: s.valoare, emisa: z.iso, cheie: cheie)) }
            else { _ = try await depozit.cont.fisier("POST", "/facturi/\(id)/incasare", corp: DeIncasat(data: z.iso, suma: s.valoare, tip: m == .numerar ? "Alta incasare numerar" : "Ordin de plata", document: f.document)) }
            _ = try depozit.modifica { try $0.incasare(data: z, document: f.document, explicatie: f.client, suma: b, mod: m) }
            l.mesaj = c ? "Chitanța e gata, iar încasarea e în registru" : "Încasarea e în registru"
            try await ia(); try await depozit.reiaProprii()
        }
    }
    private func plati(_ x: DetaliiFactura) -> some View {
        Section("Plăți primite") {
            ForEach(Array(x.incasari.enumerated()), id: \.offset) { i, y in
                if let c = y.chitanta { NavigationLink { DocumentView(id: c) } label: { RandSuma(titlu: ziuaDin(y.data), suma: Bani(y.suma).text, detaliu: "Chitanța \(y.document)") } }
                else { HStack { RandSuma(titlu: ziuaDin(y.data), suma: Bani(y.suma).text, detaliu: y.tip == "Ordin de plata" ? "Prin bancă" : "Numerar"); ButonSimbol("Scoate plata", "trash") { deScos = i }.buttonStyle(.borderless).foregroundStyle(.red) } }
            }
        }
    }
    private func eFactura(_ f: DocumentFactura, _ x: DetaliiFactura) -> some View {
        Section {
            if let s = f.stareAnaf { LabeledContent("Stare", value: s) }
            if f.sePoateTrimite, depozit.facturare?.anaf?.legat == true, x.lipsaXml == nil { Button(f.anaf == nil ? "Trimite în SPV" : "Trimite din nou în SPV", systemImage: "paperplane") { l.fa { try await trimiteAnaf(); try await depozit.reiaProprii() } }.disabled(l.merge) }
            if inLucru { Button("Verifică acum", systemImage: "arrow.clockwise") { l.fa { arata(try await depozit.cont.fisier("GET", "/facturi/\(id)")); try await depozit.reiaProprii() } }.disabled(l.merge) }
            if f.anaf == "ok" {
                if let u = sigiliu { ShareLink(item: u) { Label("Salvează sau trimite sigiliul", systemImage: "square.and.arrow.up") } }
                else { Button("Factura cu sigiliul ANAF", systemImage: "checkmark.seal") { l.fa { sigiliu = try fisier("\(f.serie)-\(f.numar)-ANAF.zip", try await depozit.cont.fisier("GET", "/facturi/\(id)/sigiliu")) } }.disabled(l.merge) }
            }
            if let u = xml { ShareLink(item: u) { Label("Salvează sau trimite fișierul", systemImage: "square.and.arrow.up") } }
            else { Button("Pregătește fișierul pentru ANAF", systemImage: "arrow.down.doc") { l.fa { xml = try fisier("\(f.serie)-\(f.numar).xml", try await depozit.cont.fisier("GET", "/facturi/\(id)/xml")) } }.disabled(x.lipsaXml != nil || l.merge) }
            if let a = f.spv, f.sePoateBifa { Toggle(f.anafManual == true ? "E la ANAF, am verificat în SPV" : "Am încărcat-o la ANAF", isOn: Binding(get: { a }, set: { v in l.fa { pune(try await depozit.cont.fisier("POST", "/facturi/\(id)/spv", corp: ["da": v])); try await depozit.reiaProprii() } })).disabled(l.merge) }
        } header: { Text("e-Factura") } footer: { Text(x.lipsaXml ?? f.explicatieAnaf ?? (depozit.facturare?.anaf?.legat == true ? "Termenul e de 5 zile lucrătoare de la emitere." : "Fișierul se încarcă în Spațiul Privat Virtual, la RO e-Factura, în cel mult 5 zile lucrătoare de la emitere.")) }
    }
    private func storneaza() { l.fa { let y: DocumentFactura = try await depozit.cont.api("POST", "/facturi/\(id)/storno"); try await depozit.reiaProprii(); l.mesaj = "\(y.document) e emisă"; f = nil; x = nil; id = y.id; try await ia() } }
}

// MARK: Document nou

private struct LinieScrisa: Identifiable {
    let id = UUID()
    var nume = "", um = "buc", cant = "1", pret = "", produs: String?
    var linie: LinieFactura { LinieFactura(nume: nume, um: um.isEmpty ? "buc" : um, cant: Cantitate.citeste(cant) ?? 0, pret: Bani(text: pret)?.valoare ?? 0, produs: produs) }
}
struct DocumentNouView: View {
    let dinProforma: String?
    @Environment(Depozit.self) private var depozit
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
    @State private var linii = [LinieScrisa()]
    @State private var emisa = Date()
    @State private var scadenta = Date()
    @State private var serie = ""
    @State private var moneda = "RON"
    @State private var curs = ""
    @State private var cereCurs = false
    @State private var mentiuni = ""
    @State private var model = ""
    @State private var cheie = UUID().uuidString
    @State private var deEmis: DocumentNou?
    @State private var pesteStoc: PesteStoc?
    @State private var emis: Emis?
    @State private var pdf: URL?
    @State private var renunta = false
    private struct PesteStoc { let n: DocumentNou, text: String }
    private struct Emis: Hashable { let id: String }

    private var valuta: String { moneda == "RON" ? "lei" : moneda }
    private var total: Bani { linii.map(\.linie).totalFactura }
    private var schimbat: Bool { gata && emis == nil && dinProforma == nil && (!client.nume.isEmpty || linii.contains { !$0.nume.isEmpty || !$0.pret.isEmpty }) }

    var body: some View {
        Form {
            if gata, let f = depozit.facturare, f.gata {
                if dinProforma == nil { Section { Picker("Ce faci", selection: $tip) { Text("Factură").tag("factura"); Text("Proformă").tag("proforma") }.pickerStyle(.segmented).onChange(of: tip) { serie = f.seriiDe(tip).first?.serie ?? "" } } }
                alegeClient(f); date(f)
                ForEach($linii) { $x in linie($x, f) }
                Section { Button("Adaugă un rând", systemImage: "plus") { linii.append(LinieScrisa(um: f.um)) } }
                CardTotal(titlu: "Total \(total.text) \(valuta)", detaliu: "Neplătitor de TVA, deci fără TVA.")
                Section { ButonLucru(tip == "proforma" ? "Emite proforma" : "Emite factura", l.merge) { pregateste() } }
                Section { Button("Vezi cum arată", systemImage: "eye") { previzualizeaza() }.disabled(l.merge) }
            } else if gata { Section { NavigationLink("Pornește facturarea") { FacturareSetari() } } }
            else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
            else { Button("Încearcă din nou") { l.fa { try await ia() } } }
        }
        .navigationTitle(tip == "proforma" ? "Proformă nouă" : "Factură nouă").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if schimbat { renunta = true } else { inchide() } }.disabled(l.merge) } }
        .interactiveDismissDisabled(schimbat || l.merge)
        .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inchide() } } message: { Text("Ce ai completat nu se salvează.") }
        .modifier(Mesaje(l: l))
        .quickLookPreview($pdf)
        .onAppear { if !gata { l.fa { try await ia() } } }
        .background { Color.clear.alert(tip == "proforma" ? "Emiți proforma?" : "Emiți factura?", isPresented: Binding(get: { deEmis != nil }, set: { if !$0 { deEmis = nil } }), presenting: deEmis) { n in Button("Emite") { emite(n) }; Button("Renunță", role: .cancel) {} } message: { n in Text("\(n.client.nume), \(total.text) \(valuta). " + (tip == "proforma" ? "Proforma e doar o ofertă, nu ajunge la ANAF." : "După emitere nu se mai schimbă; dacă e greșită, se stornează.")) } }
        .background { Color.clear.alert("Nu ai destul în stoc", isPresented: Binding(get: { pesteStoc != nil }, set: { if !$0 { pesteStoc = nil } }), presenting: pesteStoc) { p in Button("Emite oricum") { var n = p.n; n.pesteStoc = true; emite(n) }; Button("Renunță", role: .cancel) {} } message: { p in Text(p.text) } }
        .navigationDestination(item: $emis) { e in DocumentView(id: e.id, faraInapoi: true).toolbar { ToolbarItem(placement: .confirmationAction) { Button("Gata") { inchide() } } } }
    }
    private func ia() async throws {
        try await depozit.iaFacturare(); guard let f = depozit.facturare, f.gata else { gata = true; return }
        let c: ListaDeClienti = try await depozit.cont.api("GET", "/facturare/clienti"), p: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse"); clienti = c.clienti; produse = p.produse
        let z = f.ziua(depozit.azi); emisa = z.date; scadenta = z.plus(f.scadentaZile).date; mentiuni = f.mentiuni; model = f.model; serie = f.seriiDe(tip).first?.serie ?? ""; linii = [LinieScrisa(um: f.um)]
        if let d = dinProforma {
            let b = try await depozit.cont.fisier("GET", "/facturi/\(d)"), a = try JSONDecoder().decode(DocumentFactura.self, from: b), x = try JSONDecoder().decode(DetaliiFactura.self, from: b)
            alege(x.continut.client); moneda = a.moneda; mentiuni = x.continut.mentiuni ?? ""; linii = x.continut.linii.map { LinieScrisa(nume: $0.nume, um: $0.um, cant: Cantitate.text($0.cant), pret: Bani($0.pret).text, produs: $0.produs) }
        }
        gata = true
    }
    private func alege(_ y: ParteFactura) { let x = y.cuJudetBun; client = x; ales = true; completeaza = x.lipsaAdresei != nil }
    private func alegeClient(_ f: Facturare) -> some View {
        Section {
            if ales {
                LabeledContent(client.detaliu.isEmpty ? "Client" : client.detaliu, value: client.nume)
                Button("Alege alt client", systemImage: "arrow.left.arrow.right") { client = ParteFactura(); ales = false; cautat = "" }
                if completeaza, tip == "factura" { CampuriParte(p: $client, f: f, fel: .fara) } else if f.trimite { CampRand("Email", $client.email, .emailAddress) }
            } else {
                CampRand("Nume sau CUI", $cautat).onChange(of: cautat) { cauta() }
                ForEach(gasiti, id: \.id) { x in Button { alege(x) } label: { VStack(alignment: .leading, spacing: 2) { Text(x.nume); if !x.detaliu.isEmpty { Text(x.detaliu).font(.footnote).foregroundStyle(.secondary) } } }.accessibilityIdentifier("client-\(x.nume)") }
                if !client.cui.isEmpty { Button("Ia datele de la ANAF", systemImage: "arrow.down.circle") { l.fa { alege(try await depozit.laAnaf(client.cui)) } }.disabled(!cifValid(client.cui) || l.merge) }
                else if client.nume.trimmingCharacters(in: .whitespaces).count >= 2 { CampuriParte(p: $client, f: f, fel: .fara) }
            }
        } header: { Text("Client") } footer: { if let a = client.atentie { Text(a) } else if !ales, client.cui.isEmpty, client.nume.count >= 2 { Text("Persoană fizică sau firmă din afara țării. Pentru o firmă din România scrie CUI-ul.") } }
    }
    private func cauta() {
        let c = cautat.trimmingCharacters(in: .whitespaces); var n = c.uppercased(); if n.hasPrefix("RO") { n.removeFirst(2) }; n = n.trimmingCharacters(in: .whitespaces)
        if !n.isEmpty, n.allSatisfy({ ("0"..."9").contains($0) }) { client.cui = c; client.nume = "" } else { client.nume = cautat; client.cui = "" }
    }
    private var gasiti: [ParteFactura] { let c = simplu(cautat); guard c.count >= 2 || clienti.count <= 5 else { return [] }; return Array(clienti.filter { contine($0.nume, c) || contine($0.cui, c) }.prefix(5)) }
    private func date(_ f: Facturare) -> some View {
        let s = f.seriiDe(tip)
        return Section(tip == "proforma" ? "Proforma" : "Factura") {
            if s.count > 1 { Picker("Seria și numărul", selection: $serie) { ForEach(s) { Text($0.text).tag($0.serie) } } }
            else if let x = s.first { LabeledContent("Numărul", value: x.text) } else { NavigationLink("Adaugă o serie") { FacturareSetari() } }
            DatePicker("Emisă pe", selection: $emisa, in: ...f.ziua(depozit.azi).date, displayedComponents: .date).onChange(of: emisa) { if scadenta < emisa { scadenta = emisa } }
            DatePicker("De plătit până la", selection: $scadenta, in: emisa..., displayedComponents: .date)
            Picker("Moneda", selection: $moneda) { Text("Lei").tag("RON"); Text("Euro").tag("EUR"); Text("Dolari").tag("USD") }
            if moneda != "RON", cereCurs { CampRand("Cursul BNR", $curs, .decimalPad) }
            Picker("Modelul", selection: $model) { ForEach(f.modele) { Text($0.nume).tag($0.cheie) } }
            CampRand("Mențiuni", $mentiuni)
        }
    }
    private func sugestii(_ x: LinieScrisa) -> [ProdusFacturare] {
        guard x.produs == nil else { return [] }
        let c = simplu(x.nume); return Array(produse.filter { (c.count >= 2 && contine($0.nume, c) || c.isEmpty && produse.count <= 5) && $0.nume != x.nume }.prefix(4))
    }
    private func linie(_ x: Binding<LinieScrisa>, _ f: Facturare) -> some View {
        let v = x.wrappedValue, nr = (linii.firstIndex { $0.id == v.id } ?? 0) + 1
        return Section(linii.count == 1 ? "Ce facturezi" : "Rândul \(nr)") {
            CampRand("Produs sau serviciu", Binding(get: { v.nume }, set: { n in if n != x.wrappedValue.nume { x.wrappedValue.nume = n; x.wrappedValue.produs = nil } }))
            ForEach(sugestii(v)) { p in
                Button { x.wrappedValue.nume = p.nume; x.wrappedValue.um = p.um; x.wrappedValue.pret = pretScris(p.pret); x.wrappedValue.produs = p.id } label: {
                    VStack(alignment: .leading, spacing: 2) { Text(p.nume); Text("\(Bani(p.pret).text) lei" + (p.stoc && f.stoc ? ", în stoc \(Cantitate.text(p.cantitate ?? 0)) \(p.um)" : "")).font(.footnote).foregroundStyle(.secondary) }
                }.accessibilityIdentifier("produs-\(p.nume)")
            }
            CampRand("Bucăți sau ore", x.cant, .decimalPad); CampRand("Unitatea", x.um); CampBani(titlu: "Preț, \(valuta)", text: x.pret)
            if linii.count > 1 { RandSuma(titlu: "Valoare", suma: v.linie.suma.text); Button("Șterge rândul", systemImage: "trash", role: .destructive) { linii.removeAll { $0.id == v.id } } }
        }
    }
    private func document() -> DocumentNou {
        var n = DocumentNou(tip: tip, client: client, linii: linii.map(\.linie), emisa: Zi(emisa), scadenta: Zi(scadenta), serie: serie.isEmpty ? nil : serie, cheie: cheie)
        n.moneda = moneda; n.curs = curs; n.mentiuni = mentiuni; n.model = model; n.dinProforma = dinProforma; return n
    }
    private func pregateste() {
        let n = document()
        if let m = n.lipsa { l.eroare = m } else if serie.isEmpty { l.eroare = "Adaugă întâi o serie, din Setările facturilor." } else if linii.contains(where: { Cantitate.citeste($0.cant) == nil }) { l.eroare = "Verifică numărul de bucăți." } else { deEmis = n }
    }
    private func previzualizeaza() {
        guard !linii.contains(where: { $0.nume.isEmpty || Cantitate.citeste($0.cant) == nil }) else { l.eroare = "Scrie întâi ce vinzi, pe fiecare rând."; return }
        let n = document(); l.fa { pdf = try fisier("previzualizare.pdf", try await depozit.cont.fisier("POST", "/facturi/pdf", corp: n)) }
    }
    private func emite(_ n: DocumentNou) {
        l.fa {
            do { let x: DocumentFactura = try await depozit.cont.api("POST", "/facturi", corp: n); do { try await depozit.iaFacturare(); try await depozit.reiaProprii() } catch {}; emis = Emis(id: x.id) }
            catch let e as RefuzServer {
                if e.cereCurs { cereCurs = true }
                guard !e.lipsaStoc.isEmpty else { throw e }
                pesteStoc = PesteStoc(n: n, text: e.lipsaStoc.map { "\($0.nume): ai \(Cantitate.text($0.ai)), vinzi \(Cantitate.text($0.vrei)) \($0.um)." }.joined(separator: "\n") + " Poți emite oricum, iar stocul rămâne cu minus până treci intrarea.")
            }
        }
    }
}
extension Depozit {
    /// Datele unei firme sau ale unei activități, de la ANAF.
    func laAnaf(_ cui: String) async throws -> ParteFactura { var c = cui.uppercased(); if c.hasPrefix("RO") { c.removeFirst(2) }; return try await cont.api("POST", "/facturare/cauta", corp: ["cui": c.trimmingCharacters(in: .whitespaces)]) }
}
/// Datele unei părți: aceleași câmpuri la furnizor și la client.
private struct CampuriParte: View {
    enum Fel { case emitent, client, fara }
    @Binding var p: ParteFactura
    let f: Facturare, fel: Fel
    var body: some View {
        if fel == .emitent { CampRand("Numele de pe factură", $p.denumire) } else if fel == .client { CampRand("Nume", $p.nume) }
        CampRand("Strada și numărul", $p.adresa); CampRand(p.judet == "B" ? "Sectorul" : "Localitatea", $p.oras)
        if p.tara == "RO" { Picker("Județul", selection: $p.judet) { Text("Alege").tag(""); ForEach(f.judete.sorted { $0.value.localizedCompare($1.value) == .orderedAscending }, id: \.key) { j in Text(j.value).tag(j.key) } } }
        if fel != .emitent { Picker("Țara", selection: $p.tara) { ForEach(Facturare.tari) { t in Text(t.nume).tag(t.cheie) } }.onChange(of: p.tara) { if p.tara != "RO" { p.judet = "" } } }
        CampRand("Email", $p.email, .emailAddress); CampRand("Telefon", $p.telefon, .phonePad)
    }
}

// MARK: Setări

/// Sigla, micșorată și pusă pe alb: PDF-ul primește doar JPEG.
private func siglaJpeg(_ d: Data) throws -> Data {
    guard let i = UIImage(data: d), i.size.width > 0, i.size.height > 0 else { throw EroareCont("Poza nu se poate citi. Încearcă alta.") }
    let k = min(1, 600 / max(i.size.width, i.size.height)), m = CGSize(width: max(1, (i.size.width * k).rounded(.down)), height: max(1, (i.size.height * k).rounded(.down))), o = UIGraphicsImageRendererFormat()
    o.scale = 1; o.opaque = true
    return UIGraphicsImageRenderer(size: m, format: o).jpegData(withCompressionQuality: 0.9) { c in UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: m)); i.draw(in: CGRect(origin: .zero, size: m)) }
}
/// Datele de pe factură, cum arată, seriile și gestiunea.
struct FacturareSetari: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var f: Facturare?
    @State private var initial: Facturare?
    @State private var serie = "TC"
    @State private var nr = "1"
    @State private var sigla: UIImage?
    @State private var poza: PhotosPickerItem?
    @State private var tipNou: String?
    @State private var serieNoua = ""
    @State private var numarNou = "1"
    @State private var aleasa: SerieFacturare?
    @State private var dezleaga = false
    @State private var pdf: URL?
    @State private var renunta = false

    var body: some View {
        Form {
            if let x = f, let b = Binding($f) {
                emitent(b, x)
                if x.seriiDe("factura").isEmpty { Section { CampRand("Seria", $serie); CampRand("Pornește de la numărul", $nr, .numberPad) } header: { Text("Seria facturilor") } footer: { Text("Ai mai emis facturi în alt program? Pune o serie nouă, ca numerele să nu se repete. Proformele și chitanțele primesc serii separate.") } }
                else { serii(x, "factura", "Serii de facturi"); serii(x, "proforma", "Serii de proforme"); serii(x, "chitanta", "Serii de chitanțe") }
                aspect(b, x)
                Section("La fiecare factură") { Stepper("Termen de plată: \(zile(x.scadentaZile))", value: b.scadentaZile, in: 0...365, step: 5); CampRand("Mențiuni", b.mentiuni) }
                Section { Toggle("Țin și stocul", isOn: b.stoc) } header: { Text("Gestiune") } footer: { Text("Dacă vinzi marfă: stocul scade la fiecare factură și se întoarce la storno.") }
                if x.gata, let a = x.anaf, a.disponibil { anaf(b, x, a) }
                if x.gata { liste } else { Section { ButonLucru("Gata, pot factura", l.merge) { salveaza() } } }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
            else { Button("Încearcă din nou") { l.fa { try await ia() } } }
        }
        .navigationTitle("Setări facturi").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if f != initial { renunta = true } else { inapoi() } }.disabled(l.merge) }
            ToolbarItem(placement: .confirmationAction) { Button("Salvează") { salveaza() }.disabled(f == nil || l.merge) }
        }
        .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inapoi() } } message: { Text("Ce ai completat nu se salvează.") }
        .modifier(Mesaje(l: l, faraInapoi: true))
        .interactiveDismissDisabled(f != initial || l.merge)
        .quickLookPreview($pdf)
        .onAppear { if f == nil { l.fa { try await ia() } } }
        .onChange(of: poza) { guard let p = poza else { return }; poza = nil; l.fa { guard let d = try await p.loadTransferable(type: Data.self) else { throw EroareCont("Poza nu se poate citi. Încearcă alta.") }; try await depozit.cont.trimiteSigla(siglaJpeg(d)); try await dupaServer(); try await iaSigla() } }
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
        f = x; initial = x; if x.sigla != nil { try await iaSigla() }
    }
    private static func pune(_ a: ParteFactura, _ p: inout ParteFactura) { p.denumire = a.nume; p.regCom = a.regCom; p.adresa = a.adresa; p.oras = a.oras; p.judet = a.judet }
    private func iaSigla() async throws { sigla = UIImage(data: try await depozit.cont.fisier("GET", "/facturare/sigla")) }
    private func dupaServer() async throws { try await depozit.iaFacturare(); guard let n = depozit.facturare else { return }; f?.serii = n.serii; f?.sigla = n.sigla; initial?.serii = n.serii; initial?.sigla = n.sigla }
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
        Section("Datele tale") {
            CampRand("CUI", b.emitent.cui, .numberPad)
            Button("Ia datele de la ANAF", systemImage: "arrow.down.circle") { l.fa { let a = try await depozit.laAnaf(x.emitent.cui); if var p = f?.emitent { Self.pune(a, &p); f?.emitent = p } } }.disabled(!cifValid(x.emitent.cui) || l.merge)
            CampuriParte(p: b.emitent, f: x, fel: .emitent)
            CampRand("Registrul Comerțului", b.emitent.regCom); CampRand("IBAN", b.emitent.iban, .asciiCapable); CampRand("Banca", b.emitent.banca)
        }
    }
    private func serii(_ x: Facturare, _ tip: String, _ nume: String) -> some View {
        Section(nume) {
            ForEach(x.seriiDe(tip)) { s in Button { aleasa = s } label: { Label { VStack(alignment: .leading, spacing: 2) { Text(s.serie); Text("Urmează \(s.text)" + (s.implicita ? ". Se alege singură." : "")).font(.footnote).foregroundStyle(.secondary) } } icon: { Image(systemName: s.implicita ? "checkmark.circle.fill" : "circle") } }.disabled(l.merge) }
            if tipNou == tip {
                CampRand("Seria", $serieNoua); CampRand("Pornește de la numărul", $numarNou, .numberPad)
                Button("Adaugă seria", systemImage: "checkmark") { l.fa { try await puneSerie(tip, serieNoua, Int(numarNou) ?? 1); tipNou = nil; try await dupaServer() } }.disabled(serieNoua.isEmpty || Int(numarNou) == nil || l.merge)
            } else { Button("Adaugă o serie", systemImage: "plus") { tipNou = tip; serieNoua = ""; numarNou = "1" }.accessibilityIdentifier("serie-noua-\(tip)") }
        }
    }
    private func aspect(_ b: Binding<Facturare>, _ x: Facturare) -> some View {
        Section {
            ScrollView(.horizontal, showsIndicators: false) { HStack(spacing: 10) { ForEach(x.modele) { m in modelul(m, m.cheie == x.model) { b.wrappedValue.model = m.cheie } } }.padding(.vertical, 6) }
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 44), spacing: 10)], spacing: 10) { ForEach(x.culori, id: \.self) { c in
                Button { b.wrappedValue.culoare = c } label: { Circle().fill(Color(hex: c)).padding(5).overlay(Circle().stroke(c == x.culoare ? Color.primary : Color(.separator), lineWidth: c == x.culoare ? 3 : 1)).frame(width: 44, height: 44) }
                    .buttonStyle(.plain).accessibilityLabel("Culoarea \(c)").accessibilityAddTraits(c == x.culoare ? .isSelected : [])
            } }.padding(.vertical, 6)
            if x.gata {
                if let s = sigla { LabeledContent("Sigla ta") { Image(uiImage: s).resizable().scaledToFit().frame(maxWidth: 140, maxHeight: 52).padding(4).background(.white, in: .rect(cornerRadius: 8)).accessibilityLabel("Sigla de pe factură") } }
                PhotosPicker(selection: $poza, matching: .images) { Label(sigla == nil ? "Pune sigla" : "Schimbă sigla", systemImage: "photo") }.disabled(l.merge)
                if sigla != nil { Button("Scoate sigla", systemImage: "trash", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/sigla"); sigla = nil; try await dupaServer() } }.disabled(l.merge) }
            }
            Button("Vezi cum arată", systemImage: "eye") { l.fa { pdf = try fisier("previzualizare.pdf", try await depozit.cont.fisier("POST", "/facturi/pdf", corp: Proba(linii: [LinieFactura(nume: "Un serviciu de-al tău", pret: 120_000), LinieFactura(nume: "Un produs", cant: 2000, pret: 4500)], emitent: x.emitent, stil: .init(model: x.model, culoare: x.culoare)))) } }.disabled(l.merge)
        } header: { Text("Cum arată") } footer: { if !x.gata { Text("Sigla o pui după ce salvezi.") } }
    }
    @ViewBuilder private func anaf(_ b: Binding<Facturare>, _ x: Facturare, _ a: LegaturaAnaf) -> some View {
        Section {
            if a.legat {
                Toggle("Trimite singură fiecare factură", isOn: Binding(get: { x.trimiteSPV ?? true }, set: { b.wrappedValue.trimiteSPV = $0 }))
                Button("Deconectează SPV", systemImage: "link", role: .destructive) { dezleaga = true }.disabled(l.merge)
                    .confirmationDialog("Deconectezi SPV?", isPresented: $dezleaga, titleVisibility: .visible) { Button("Deconectează", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/spv"); try await depozit.iaFacturare(); f?.anaf = depozit.facturare?.anaf; initial?.anaf = depozit.facturare?.anaf } } } message: { Text("Facturile nu mai pleacă singure. Cele trimise rămân la ANAF.") }
            } else {
                Label(a.expirat ? "Legătura a expirat" : "SPV nu e conectat încă", systemImage: "info.circle")
                ShareLink(item: URL(string: "https://tincont.electrofield.ro/app/#/facturare")!) { Label("Trimite-mi adresa pe calculator", systemImage: "square.and.arrow.up") }
            }
        } header: { Text("SPV, e-Factura") } footer: {
            Text(a.legat && a.cui != depozit.facturare?.emitent.cui ? "Legătura e pentru CUI \(a.cui ?? ""), dar pe facturi ai alt CUI, deci nu pleacă la ANAF. Conectează din nou SPV, de pe calculatorul unde ai semnătura." : a.legat ? "Legătura e pentru CUI \(a.cui ?? "")" + (a.pana.map { ", până pe \(Zi(Date(timeIntervalSince1970: TimeInterval($0))).text). Se prelungește singură." } ?? ".") : "Te conectezi o singură dată, de pe calculatorul unde ai semnătura electronică: intri pe tincont.electrofield.ro cu același cont, la Facturi, apoi Setările facturilor, și apeși Conectează SPV. După aceea facturile pleacă singure și de pe telefon.")
        }
    }
    private struct Proba: Encodable { struct Stil: Encodable { let model: String, culoare: String }; let linii: [LinieFactura], emitent: ParteFactura, stil: Stil }
    private func modelul(_ m: NumeCheie, _ ales: Bool, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            VStack(spacing: 6) { Image("Model-\(m.cheie)").resizable().scaledToFit().clipShape(.rect(cornerRadius: 9)).overlay(RoundedRectangle(cornerRadius: 9).stroke(Color(.separator))); Text(m.nume).font(.subheadline.weight(ales ? .bold : .regular)) }
                .frame(width: 104).padding(5).overlay(RoundedRectangle(cornerRadius: 13).stroke(ales ? Color.accentColor : .clear, lineWidth: 3))
        }.buttonStyle(.plain).accessibilityLabel(m.nume).accessibilityAddTraits(ales ? .isSelected : [])
    }
    private var liste: some View {
        Section("Listele tale") {
            NavigationLink { ProduseView() } label: { Label("Produse și servicii", systemImage: "cart") }
            NavigationLink { ClientiView() } label: { Label("Clienți", systemImage: "person.crop.circle") }
            if (try? depozit.contOblio()) != nil { Button("Adu clienții din Oblio", systemImage: "arrow.down.circle") { l.fa { try await aduClientii() } }.disabled(l.merge) }
        }
    }
    private func aduClientii() async throws {
        struct Aduse: Decodable { let aduse: Int }
        guard let c = try depozit.contOblio() else { return }
        let o = ClientOblio.curent; let toti: [ClientFactura]
        do { let t = try await o.autentifica(email: c.email, cheie: c.cheie); toti = try await o.clienti(token: t, cif: c.firma.cif) } catch { throw EroareCont(mesajOblio(error)) }
        var n = 0
        for i in stride(from: 0, to: toti.count, by: 500) { let r: Aduse = try await depozit.cont.api("POST", "/facturare/import", corp: MutareOblio(Array(toti[i..<min(i + 500, toti.count)]))); n += r.aduse }
        l.mesaj = n == 1 ? "Un client adus din Oblio" : "\(n) clienți aduși din Oblio"
    }
}

// MARK: Produse și clienți

struct ProduseView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var p: [ProdusFacturare]?
    @State private var cauta = ""
    var body: some View {
        List {
            if let p {
                let c = simplu(cauta)
                if p.isEmpty { Section { Text("Niciun produs încă").foregroundStyle(.secondary) } footer: { Text("Ce facturezi se ține minte singur. Poți adăuga și tu, cu preț și stoc.") } }
                ForEach(p.filter { contine($0.nume, c) || contine($0.cod, c) }) { y in NavigationLink { ProdusView(id: y.id) } label: { RandSuma(titlu: y.nume, suma: Bani(y.pret).text, detaliu: y.stoc && depozit.facturare?.stoc == true ? "În stoc \(Cantitate.text(y.cantitate ?? 0)) \(y.um)" : y.um) } }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
        }
        .navigationTitle("Produse și servicii").navigationBarTitleDisplayMode(.inline).searchable(text: $cauta, prompt: "Caută")
        .toolbar { ToolbarItem(placement: .primaryAction) { NavigationLink { ProdusView(id: nil) } label: { Label("Adaugă un produs", systemImage: "plus") } } }
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { let r: ProdusFacturare.Lista = try await depozit.cont.api("GET", "/facturare/produse"); p = r.produse } }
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
            Section { CampRand("Nume", $p.nume); CampBani(titlu: "Preț, lei", text: $pret); CampRand("Unitatea", $p.um); CampRand("Cod", $p.cod); if cuStoc { Toggle("Are stoc", isOn: $p.stoc) } }
            if id != nil, cuStoc, p.stoc { stoc }
            if id != nil { Section { Button("Șterge produsul", systemImage: "trash", role: .destructive) { sterge = true }.disabled(l.merge) } }
        }
        .navigationTitle(id == nil ? "Produs nou" : nume).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Salvează") { salveaza() }.disabled(p.nume.isEmpty || l.merge) } }
        .modifier(Mesaje(l: l))
        .onAppear { if !gata { gata = true; zi = depozit.azi.date; l.fa { try await ia() } } }
        .confirmationDialog("Ștergi \(nume)?", isPresented: $sterge, titleVisibility: .visible) { Button("Șterge", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/produs/\(id ?? "")"); inapoi() } } } message: { Text("Dispare din listă. Facturile emise rămân la fel.") }
    }
    @ViewBuilder private var stoc: some View {
        CardTotal(titlu: "\(Cantitate.text(p.cantitate ?? 0)) \(p.um) în stoc", detaliu: "Vânzările se scad singure din facturi.")
        Section("Mișcare nouă") {
            Picker("Felul mișcării", selection: $intra) { Text("A intrat").tag(true); Text("A ieșit").tag(false) }.pickerStyle(.segmented)
            CampRand("Câte", $cant, .decimalPad); if intra { CampBani(titlu: "Cât a costat bucata, lei", text: $cost) }
            DatePicker("Data", selection: $zi, in: ...depozit.azi.date, displayedComponents: .date)
            Button(intra ? "Adaugă în stoc" : "Scoate din stoc", systemImage: "checkmark") { misca() }.disabled(Cantitate.citeste(cant) == nil || l.merge)
        }
        if !miscari.isEmpty { Section("Istoric") { ForEach(miscari) { m in RandSuma(titlu: ziuaDin(m.zi), suma: (m.cant > 0 ? "+" : "") + Cantitate.text(m.cant), detaliu: m.document ?? m.pret.map { "Cumpărat cu \(Bani($0).text) lei bucata" } ?? (m.cant > 0 ? "Intrare" : "Ieșire")) } } }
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
    private func misca() {
        guard let n = Cantitate.citeste(cant), let id else { return }
        let m = Miscare(produs: id, cant: intra ? n : -n, zi: Zi(zi).iso, cheie: cheie, pret: intra ? Bani(text: cost)?.valoare : nil)
        l.fa { let r: Ramas = try await depozit.cont.api("POST", "/facturare/miscare", corp: m); cheie = UUID().uuidString; cant = ""; p.cantitate = r.cantitate; try await istoric() }
    }
}
struct ClientiView: View {
    @Environment(Depozit.self) private var depozit
    @State private var l = Lucru()
    @State private var p: [ParteFactura]?
    @State private var cauta = ""
    var body: some View {
        List {
            if let p {
                let c = simplu(cauta)
                if p.isEmpty { Section { Text("Niciun client încă").foregroundStyle(.secondary) } footer: { Text("Clienții se țin minte singuri, de la prima factură.") } }
                ForEach(p.filter { contine($0.nume, c) || contine($0.cui, c) }, id: \.id) { y in NavigationLink { ClientFacturaView(client: y) } label: { VStack(alignment: .leading, spacing: 2) { Text(y.nume); if !y.detaliu.isEmpty { Text(y.detaliu).font(.footnote).foregroundStyle(.secondary) } } } }
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
        }
        .navigationTitle("Clienți").navigationBarTitleDisplayMode(.inline).searchable(text: $cauta, prompt: "Caută")
        .modifier(Mesaje(l: l))
        .onAppear { l.fa { let r: ListaDeClienti = try await depozit.cont.api("GET", "/facturare/clienti"); p = r.clienti } }
    }
}
struct ClientFacturaView: View {
    @State var client: ParteFactura
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inapoi
    @State private var l = Lucru()
    @State private var sterge = false
    var body: some View {
        Form {
            Section { CampRand("CUI", $client.cui, .asciiCapable); CampRand("Registrul Comerțului", $client.regCom); CampuriParte(p: $client, f: depozit.facturare ?? .goala, fel: .client) }
            Section { Button("Șterge clientul", systemImage: "trash", role: .destructive) { sterge = true }.disabled(l.merge) }
        }
        .navigationTitle("Client").navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Salvează") { l.fa { _ = try await depozit.cont.fisier("PUT", "/facturare/client", corp: client); inapoi() } }.disabled(client.nume.isEmpty || l.merge) } }
        .modifier(Mesaje(l: l))
        .confirmationDialog("Ștergi \(client.nume)?", isPresented: $sterge, titleVisibility: .visible) { Button("Șterge", role: .destructive) { l.fa { _ = try await depozit.cont.fisier("DELETE", "/facturare/client/\(client.id ?? "")"); inapoi() } } } message: { Text("Dispare din listă. Facturile emise rămân la fel.") }
    }
}
