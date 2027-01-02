import SwiftUI
import UniformTypeIdentifiers
import EvidentaCore

extension EroareExtras: @retroactive LocalizedError {
    public var errorDescription: String? {
        switch self {
        case .formatNecunoscut: "Nu recunosc fișierul. În aplicația sau pe site-ul băncii, exportă extrasul ca CSV, CAMT.053 (XML) sau MT940. PDF-ul nu se poate importa."
        case .faraMiscari: "Fișierul nu are nicio plată sau încasare."
        }
    }
}

/// Ce a intrat acum în registru dintr-un import, ca omul să vadă unde e.
struct Adus { let text: String, luna: Zi }
extension Depozit {
    /// Face importul și spune câte operațiuni au intrat și pe ce zile; `nil` dacă erau toate deja acolo.
    func adu(_ una: String, _ multe: String, _ f: (inout Evidenta) throws -> Void) throws -> Adus? {
        let inainte = Set(evidenta?.registru.operatiuni.map(\.id) ?? [])
        try modifica(f)
        let noi = (evidenta?.registru.operatiuni ?? []).filter { !inainte.contains($0.id) }.map(\.data)
        guard let a = noi.min(), let b = noi.max() else { return nil }
        return Adus(text: "Am adăugat \(numarat(noi.count, una, multe)), \(Zi.interval(a, b))", luna: b)
    }
}
extension Zi {
    /// „1–31 decembrie 2026”, „3 noiembrie – 22 decembrie 2026”.
    static func interval(_ a: Zi, _ b: Zi) -> String {
        if a == b { return a.text }
        if a.an == b.an, a.luna == b.luna { return "\(a.zi)–\(b.text)" }
        return (a.an == b.an ? "\(a.zi) \(a.numeLuna)" : a.text) + " – " + b.text
    }
}

struct ExtrasView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    @Environment(\.dismiss) private var inchide
    @State private var propuneri: [PropunereExtras] = []
    @State private var alese: Set<String> = []
    @State private var alege = false
    @State private var modificata: String?
    @State private var eroare: String?
    @State private var lucreaza = false
    @State private var ramas: String?
    @State private var adus: Adus?
    @State private var fisier = ""

    /// Mișcările noi despre care nu știm ce sunt, până alege omul.
    private func neclara(_ p: PropunereExtras) -> Bool { p.stare == .noua && !p.sigura && !p.seLeaga && !alese.contains(p.id) }

    var body: some View {
        NavigationStack {
            Group { if propuneri.isEmpty { inceput } else { lista } }
                .navigationTitle("Extras bancar").navigationSubtitle(propuneri.isEmpty ? "" : subtitlu).navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() }.disabled(lucreaza) } }
                .fileImporter(isPresented: $alege, allowedContentTypes: [.commaSeparatedText, .xml, .plainText, .text, .data]) { r in
                    do { let u = try r.get(); Task { do { try await citeste(u) } catch { eroare = error.localizedDescription } } } catch { eroare = error.localizedDescription }
                }
                .alerta("Extras bancar", $eroare)
                .background { Color.clear.alert("Mai e un pas", isPresented: Binding(get: { ramas != nil }, set: { if !$0 { ramas = nil } })) { Button("Am înțeles") { gata() } } message: { Text(ramas ?? "") } }
        }
        .sheet(item: Binding(get: { modificata.flatMap { m in propuneri.first { $0.id == m } } }, set: { modificata = $0?.id })) { p in
            if let i = propuneri.firstIndex(where: { $0.id == p.id }) { ModificaLinie(propunere: $propuneri[i], facturi: libere(p), laNorma: laNorma(p)) { alese.insert(p.id); modificata = nil }.presentationDetents([.fraction(0.7), .large]).presentationDragIndicator(.visible) }
        }
        .interactiveDismissDisabled(!propuneri.isEmpty)
        #if DEBUG
        .task { if ProcessInfo.processInfo.arguments.contains("-extras-demo"), propuneri.isEmpty { fisier = "extras-decembrie.csv"; try? await pregateste(Self.demo(depozit.azi, ProcessInfo.processInfo.arguments.contains("-oblio-auto"))) } }
        #endif
    }
    private var subtitlu: String {
        let z = propuneri.map(\.linie.data); guard let a = z.min(), let b = z.max() else { return fisier }
        return (fisier.isEmpty ? "" : fisier + ", ") + (a == b ? a.text : "\(a.zi) \(a.lunaScurta) – \(b.zi) \(b.lunaScurta)")
    }

    private var inceput: some View {
        List {
            Section { Button { alege = true } label: { Rand("Alege fișierul", "CSV, CAMT.053 (XML) sau MT940", simbol: "doc.badge.plus", nuanta: .urgent, sageata: true) } } footer: { Text("Îl descarci din internet banking, de la Extrase sau Export. Fișierul se citește pe telefon. În registru și în cont ajunge doar ce confirmi.") }.listRowBackground(Color.card)
            Section("Cum funcționează") {
                Label("Aplicația pune singură categoria la plățile pe care le recunoaște", systemImage: "wand.and.stars")
                Label("Ce ai deja din Oblio sau scris de mână nu se dublează", systemImage: "checkmark.shield")
                Label("Nimic nu intră în registru fără confirmarea ta", systemImage: "hand.tap")
            }.listRowBackground(Color.card)
        }.fondulListei()
    }
    private var lista: some View {
        let noi = propuneri.filter { $0.stare == .noua }, restul = propuneri.filter { $0.stare != .noua }
        // Rândurile rămân unde erau când le bifezi; doar numerele de sus se schimbă.
        let deAles = noi.filter { !$0.sigura && !$0.seLeaga }, stiute = noi.filter { $0.sigura || $0.seLeaga }
        return List {
            Section { Pereche { cifra(stiute.count, "recunoscute", .cobalt, .white); cifra(noi.filter(neclara).count, "au nevoie de tine", .portocaliu, .cerneala) } }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            Group {
                if !deAles.isEmpty { Section("Spune ce sunt") { ForEach(deAles) { rand($0) } } }
                if !stiute.isEmpty { Section("Recunoscute") { ForEach(stiute) { rand($0) } } }
                if !restul.isEmpty { Section("Deja în registru sau de verificat") { ForEach(restul) { rand($0) } } }
            }.listRowBackground(Color.card)
            Section { Avertisment("Alegi o dată. Data viitoare, pentru același partener, o pune singură. Facturile plătite se marchează singure.").listRowBackground(Color.clear) }
        }
        .fondulListei()
        .baraJos { ButonPlin("Importă " + numarat(alese.count, "o mișcare", "mișcări"), "checkmark", merge: lucreaza, id: "importa-extras") { importa() }.disabled(alese.isEmpty) }
    }
    private func cifra(_ n: Int, _ t: String, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) { Text(String(n)).font(.title.weight(.heavy)).monospacedDigit(); Text(t).font(.subheadline.weight(.semibold)) }
            .padding(14).frame(maxWidth: .infinity, alignment: .leading).foregroundStyle(c).background(fond, in: .rect(cornerRadius: 20)).accessibilityElement(children: .combine)
    }

    private func rand(_ p: PropunereExtras) -> some View {
        let ales = alese.contains(p.id)
        return HStack(spacing: 12) {
            Button { bifeaza(p, ales) } label: {
                Image(systemName: ales ? "checkmark.square.fill" : p.sePoateAlege ? "square" : "minus.square").font(.title2).foregroundStyle(p.sePoateAlege ? Color.accent : Color.stins).frame(width: 34, height: 44).contentShape(.rect)
            }.buttonStyle(.borderless).disabled(!p.sePoateAlege).accessibilityLabel(ales ? "Nu importa \(p.nume)" : "Importă \(p.nume)")
            Button { modificata = p.id } label: {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(p.nume).font(.body.weight(.semibold)).foregroundStyle(Color.scris).lineLimit(2)
                        Text("\(p.linie.data.zi) \(p.linie.data.lunaScurta)" + (p.linie.partener.isEmpty || p.linie.detalii.isEmpty ? "" : ", " + p.linie.detalii.prefix(40))).font(.subheadline).foregroundStyle(Color.stins).lineLimit(1)
                        nota(p)
                    }.multilineTextAlignment(.leading)
                    Spacer(minLength: 6)
                    Text((p.estePlata ? "−" : "+") + p.linie.suma.fara.text).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(p.estePlata ? Color.scris : Color.accent).lineLimit(1).layoutPriority(1)
                }.contentShape(.rect).accessibilityElement(children: .combine)
            }.buttonStyle(.borderless).disabled(!p.sePoateAlege)
        }
    }
    private func bifeaza(_ p: PropunereExtras, _ ales: Bool) {
        if ales { alese.remove(p.id) } else if p.estePlata, p.categorie == .altele, !p.sigura { modificata = p.id } else { alese.insert(p.id) }
    }
    @ViewBuilder private func nota(_ p: PropunereExtras) -> some View {
        switch p.stare {
        case .noua:
            if neclara(p) { HStack(spacing: 4) { Text(p.estePlata ? "Alege categoria" : "Alege ce este"); Image(systemName: "chevron.right").font(.caption.weight(.bold)) }.font(.subheadline.weight(.bold)).foregroundStyle(Color.atentie) }
            else if p.seLeaga { Chip("Plătește factura \(p.factura?.document ?? "")", .pal) }
            else { Chip(p.estePlata ? p.categorie.nume + (laNorma(p) ? "" : p.categorie == .auto ? ", 50%" : p.categorie.cereProcent && p.procent < 100 ? ", \(p.procent)%" : "") : p.esteVenit ? "Venit din activitate" : "Bani puși de tine", .neutru) }
        case .inRegistru: Chip("Deja importată", .neutru)
        case .seamana: Chip("Pare să fie deja în registru", .atentie)
        case .lunaInchisa: Chip("Luna este închisă", .neutru)
        case .valuta(let m): Chip("În \(m), adaug-o manual în lei", .neutru)
        }
    }

    private func laNorma(_ p: PropunereExtras) -> Bool { depozit.evidenta?.regim(an: p.linie.data.an) == .norma }
    /// Facturile care pot fi plătite prin încasarea asta și nu sunt legate de alta.
    private func libere(_ p: PropunereExtras) -> [FacturaDeIncasat] {
        depozit.deIncasat.filter { f in f.inLei && f.dinRegistru == nil && f.rest >= p.linie.suma && !propuneri.contains { $0.id != p.id && $0.factura?.id == f.id } }
    }
    private func citeste(_ u: URL) async throws {
        let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
        let d = try Data(contentsOf: u); fisier = u.lastPathComponent
        guard d.count <= 20_000_000, !d.estePDF else { throw EroareExtras.formatNecunoscut }
        // Unele bănci folosesc încă setul de caractere vechi al Windows.
        guard let t = String(data: d, encoding: .utf8) ?? String(data: d, encoding: .windowsCP1250) else { throw EroareExtras.formatNecunoscut }
        try await pregateste(t)
    }
    private func pregateste(_ t: String) async throws {
        let l = try ExtrasBancar.citeste(t)
        // Fără Oblio sau fără internet, extrasul merge ca înainte, doar că nu leagă facturile.
        await depozit.aduFacturile()
        guard let e = depozit.evidenta else { return }
        propuneri = ReguliExtras.propuneri(l, evidenta: e, deIncasat: depozit.deIncasat)
        alese = Set(propuneri.filter { $0.stare == .noua && $0.sigura }.map(\.id))
    }
    private func importa() {
        let a = propuneri.filter { alese.contains($0.id) }
        do { adus = try depozit.adu("o mișcare", "mișcări") { try $0.importaExtras(a) } } catch { eroare = error.localizedDescription; return }
        let l = IncasareOblio.din(a)
        guard !l.isEmpty else { gata(); return }
        lucreaza = true
        Task { let m = await depozit.marcheaza(l); lucreaza = false; if let m { ramas = m } else { gata() } }
    }
    /// Registrul se deschide pe luna celei mai noi mișcări, oricare ar fi luna de azi.
    private func gata() {
        if let a = adus { drum.registru(a.luna.an, a.luna.luna, spune: a.text) }
        inchide()
    }

    #if DEBUG
    /// Cu câteva zile înainte de azi, ca probele să nu țină de an.
    static func demo(_ azi: Zi, _ cuFactura: Bool) -> String {
        func z(_ n: Int) -> String { let d = azi.plus(-n); return "\(d.zi < 10 ? "0" : "")\(d.zi).\(d.luna < 10 ? "0" : "")\(d.luna).\(d.an)" }
        return "Data tranzacției;Beneficiar;Descriere;Debit;Credit;Referință\n\(z(1));Studio Nord SRL;Factura MD-0048;;6.500,00;R1\n\(z(5));;Comision administrare cont;15,00;;R2\n\(z(7));Orange Romania;Factura telefon;64,90;;R3\n\(z(9));Atelier Lemn SRL;Rafturi birou;420,00;;R4\n" + (cuFactura ? "\(z(2));Atelier Brad;plata;;3.000,00;R9\n" : "")
    }
    #endif
}

/// Ce este o mișcare din extras: categoria plății sau felul încasării.
private struct ModificaLinie: View {
    @Binding var propunere: PropunereExtras
    let facturi: [FacturaDeIncasat], laNorma: Bool
    let gata: () -> Void
    var body: some View {
        NavigationStack {
            List {
                Section { capul }.listRowBackground(Color.clear).listRowInsets(EdgeInsets(top: 4, leading: 4, bottom: 4, trailing: 4))
                if propunere.estePlata { plata } else { incasare }
            }
            .fondulListei().listSectionSpacing(12)
            .navigationTitle("Ce este?").navigationBarTitleDisplayMode(.inline)
            .baraJos { ButonPlin("Gata") { gata() } }
        }
    }
    private var capul: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) { Text(propunere.nume).font(.title3.weight(.heavy)).foregroundStyle(Color.scris); Text("\(propunere.linie.data.zi) \(propunere.linie.data.numeLuna)" + (propunere.linie.detalii.isEmpty ? "" : ", " + propunere.linie.detalii)).font(.subheadline).foregroundStyle(Color.stins) }
            Spacer(minLength: 10); SumaMare(suma: propunere.linie.suma.fara, marime: 24, semn: propunere.estePlata ? "−" : "+").foregroundStyle(Color.scris)
        }
    }
    @ViewBuilder private var plata: some View {
        if propunere.categorie.cereProcent, !laNorma { Section { Stepper("Pentru activitate: \(String(propunere.procent))%", value: $propunere.procent, in: 0...100, step: 5) }.listRowBackground(Color.card) }
        Section { ForEach(Categorie.allCases, id: \.self) { c in alegere(c.nume, efectul(c), c.simbol, propunere.categorie == c) { propunere.categorie = c }.accessibilityIdentifier("categorie-\(c.rawValue)") } } footer: { Text(laNorma ? "La normă, cheltuielile nu scad taxele." : propunere.categorie.explicatie(suma: propunere.linie.suma.fara)) }
        Section { Picker("Furnizor din", selection: $propunere.origine) { Text("România").tag(Origine.romania); Text("UE").tag(Origine.ue); Text("Afara UE").tag(Origine.afaraUE) } }.listRowBackground(Color.card)
    }
    @ViewBuilder private var incasare: some View {
        Section {
            alegere("Venit din activitate", "Intră la venituri și la taxe", "arrow.down.to.line", propunere.esteVenit) { propunere.esteVenit = true }
            alegere("Bani puși de tine", "Aport sau împrumut, nu se impozitează", "person.crop.circle", !propunere.esteVenit) { propunere.esteVenit = false }
        }
        if propunere.esteVenit, !facturi.isEmpty {
            Section {
                Picker("Factura plătită", selection: Binding(get: { propunere.factura?.id }, set: { v in propunere.factura = facturi.first { $0.id == v } })) {
                    Text("Niciuna").tag(String?.none)
                    ForEach(facturi) { f in Text("\(f.document), \(f.client), \(f.rest.text) lei").tag(String?.some(f.id)) }
                }
            } footer: { Text("Încasarea ia numărul facturii, iar factura se marchează plătită.") }.listRowBackground(Color.card)
        }
    }
    private func efectul(_ c: Categorie) -> String? {
        if laNorma { return nil }
        return switch c.fel(suma: propunere.linie.suma.fara) {
        case .cheltuiala(.autoMixt): "Se scade jumătate"
        case .cheltuiala(.protocolLimitat): "Se scade în limita de protocol"
        case .plataNedeductibila: c == .echipament ? "Se scade treptat, prin amortizare" : "Nu se scade"
        default: c.cereProcent ? "Alegi cât e pentru activitate" : "Se scade tot"
        }
    }
    private func alegere(_ t: String, _ d: String?, _ s: String, _ ales: Bool, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            HStack(spacing: 13) {
                Patrat(simbol: s, nuanta: ales ? .plin : .neutru, latura: 40)
                VStack(alignment: .leading, spacing: 2) { Text(t).font(.body.weight(.semibold)).foregroundStyle(Color.scris); if let d { Text(d).font(.subheadline).foregroundStyle(Color.stins) } }.multilineTextAlignment(.leading)
                Spacer(minLength: 4); if ales { Image(systemName: "checkmark.circle").font(.title2).foregroundStyle(Color.accent) }
            }.contentShape(.rect)
        }.buttonStyle(.plain).listRowBackground(ales ? Color.palid : Color.card).accessibilityAddTraits(ales ? .isSelected : [])
    }
}
extension Categorie {
    var simbol: String {
        switch self {
        case .servicii: "person.2"; case .materiale: "shippingbox"; case .software: "laptopcomputer"; case .publicitate: "megaphone"; case .chirie: "building.2"; case .telefon: "phone"; case .utilitati: "bolt"; case .auto: "car"; case .deplasari: "airplane"
        case .comisioane: "building.columns"; case .protocol_: "cup.and.saucer"; case .echipament: "desktopcomputer"; case .taxePlatite: "percent"; case .retragere: "person.crop.circle"; case .amenzi: "exclamationmark.triangle"; case .altele: "ellipsis.circle"
        }
    }
}
