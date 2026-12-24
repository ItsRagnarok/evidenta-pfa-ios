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

struct ExtrasView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var propuneri: [PropunereExtras] = []
    @State private var alese: Set<String> = []
    @State private var alege = false
    @State private var modificata: String?
    @State private var eroare: String?

    private var noi: [Int] { propuneri.indices.filter { propuneri[$0].sePoateAlege && propuneri[$0].stare == .noua } }
    private var restul: [Int] { propuneri.indices.filter { propuneri[$0].stare != .noua } }

    var body: some View {
        NavigationStack {
            List {
                if propuneri.isEmpty { inceput } else {
                    let sigure = noi.filter { propuneri[$0].sigura }, neclare = noi.filter { !propuneri[$0].sigura }
                    if !sigure.isEmpty { Section { ForEach(sigure, id: \.self) { rand($0) } } header: { Text("Recunoscute") } footer: { Text("Apasă pe o linie ca să schimbi categoria. Bifa din stânga alege ce intră în registru.") } }
                    if !neclare.isEmpty { Section { ForEach(neclare, id: \.self) { rand($0) } } header: { Text("Spune ce sunt") } footer: { Text("Alege o dată categoria. Data viitoare, pentru același partener, o pun singură.") } }
                    if !restul.isEmpty { Section { ForEach(restul, id: \.self) { rand($0) } } header: { Text("Deja în registru sau de verificat") } }
                }
            }
            .navigationTitle("Extras bancar").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } }
                if !propuneri.isEmpty { ToolbarItem(placement: .confirmationAction) { Button("Importă \(alese.count)") { importa() }.disabled(alese.isEmpty).accessibilityIdentifier("importa-extras") } }
            }
            .fileImporter(isPresented: $alege, allowedContentTypes: [.commaSeparatedText, .xml, .plainText, .text, .data]) { r in
                do { try citeste(r.get()) } catch { eroare = error.localizedDescription }
            }
            .sheet(item: Binding(get: { modificata.flatMap { m in propuneri.first { $0.id == m } } }, set: { modificata = $0?.id })) { p in
                if let i = propuneri.firstIndex(where: { $0.id == p.id }) { ModificaLinie(propunere: $propuneri[i]) { alese.insert(p.id); modificata = nil }.presentationDetents([.medium, .large]) }
            }
            .alert("Extras bancar", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
        }
        .interactiveDismissDisabled(!propuneri.isEmpty)
        #if DEBUG
        .onAppear { if ProcessInfo.processInfo.arguments.contains("-extras-demo"), propuneri.isEmpty { try? pregateste(Self.demo) } }
        #endif
    }

    @ViewBuilder private var inceput: some View {
        Section { Button("Alege fișierul", systemImage: "doc.badge.plus") { alege = true } } footer: { Text("Merge cu extrase CSV, CAMT.053 (XML) și MT940. Le descarci din internet banking, de la Extrase sau Export. Fișierul se citește pe telefon și nu pleacă nicăieri.") }
        Section("Cum funcționează") {
            Label("Aplicația pune singură categoria la plățile pe care le recunoaște", systemImage: "wand.and.stars")
            Label("Ce ai deja din Oblio sau scris de mână nu se dublează", systemImage: "checkmark.shield")
            Label("Nimic nu intră în registru fără confirmarea ta", systemImage: "hand.tap")
        }
    }

    private func rand(_ i: Int) -> some View {
        let p = propuneri[i], ales = alese.contains(p.id)
        return HStack(alignment: .firstTextBaseline, spacing: 12) {
            Button { if ales { alese.remove(p.id) } else if p.estePlata && p.categorie == .altele && !p.sigura { modificata = p.id } else { alese.insert(p.id) } } label: {
                Image(systemName: ales ? "checkmark.circle.fill" : p.sePoateAlege ? "circle" : "minus.circle").font(.title3).foregroundStyle(p.sePoateAlege ? Color.accentColor : .secondary)
            }.buttonStyle(.borderless).disabled(!p.sePoateAlege).accessibilityLabel(ales ? "Nu importa \(p.nume)" : "Importă \(p.nume)")
            VStack(alignment: .leading, spacing: 3) {
                Text(p.nume).lineLimit(2)
                Text("\(p.linie.data.zi) \(p.linie.data.lunaScurta), \(nota(p))").font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            Text((p.estePlata ? "−" : "+") + Bani(abs(p.linie.suma.valoare)).text).fontWeight(.semibold).monospacedDigit().foregroundStyle(p.estePlata ? .primary : Color.accentColor)
        }
        .contentShape(.rect).onTapGesture { if p.sePoateAlege { modificata = p.id } }
        .accessibilityAction(named: "Schimbă") { if p.sePoateAlege { modificata = p.id } }
    }
    private func nota(_ p: PropunereExtras) -> String {
        switch p.stare {
        case .noua: p.estePlata ? (p.categorie == .altele && !p.sigura ? "alege categoria" : p.categorie.nume) : (p.esteVenit ? "venit" : "bani puși de tine")
        case .inRegistru: "deja importată"
        case .seamana: "pare să fie deja în registru"
        case .lunaInchisa: "luna este închisă"
        case .valuta(let m): "în \(m), adaug-o manual în lei"
        }
    }

    private func citeste(_ u: URL) throws {
        let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
        let d = try Data(contentsOf: u)
        guard d.count <= 20_000_000, !d.estePDF else { throw EroareExtras.formatNecunoscut }
        // Unele bănci folosesc încă setul de caractere vechi al Windows.
        guard let t = String(data: d, encoding: .utf8) ?? String(data: d, encoding: .windowsCP1250) else { throw EroareExtras.formatNecunoscut }
        try pregateste(t)
    }
    private func pregateste(_ t: String) throws {
        guard let e = depozit.evidenta else { return }
        propuneri = ReguliExtras.propuneri(try ExtrasBancar.citeste(t), evidenta: e)
        alese = Set(propuneri.filter { $0.stare == .noua && $0.sigura }.map(\.id))
    }
    private func importa() {
        do { try depozit.modifica { try $0.importaExtras(propuneri.filter { alese.contains($0.id) }) }; inchide() } catch { eroare = error.localizedDescription }
    }

    #if DEBUG
    static let demo = "Data tranzacției;Beneficiar;Descriere;Debit;Credit;Referință\n22.12.2026;Studio Nord SRL;Factura MD-0048;;6.500,00;R1\n18.12.2026;;Comision administrare cont;15,00;;R2\n16.12.2026;Orange Romania;Factura telefon;64,90;;R3\n14.12.2026;Atelier Lemn SRL;Rafturi birou;420,00;;R4\n"
    #endif
}

private struct ModificaLinie: View {
    @Binding var propunere: PropunereExtras
    let gata: () -> Void
    var body: some View {
        NavigationStack {
            Form {
                Section { RandSuma(titlu: propunere.nume, suma: Bani(abs(propunere.linie.suma.valoare)).text, detaliu: propunere.linie.detalii.isEmpty ? nil : propunere.linie.detalii, tare: true) }
                if propunere.estePlata {
                    Section {
                        Picker("Categorie", selection: $propunere.categorie) { ForEach(Categorie.allCases, id: \.self) { Text($0.nume).tag($0) } }
                        if propunere.categorie.cereProcent { Stepper("Pentru activitate: \(propunere.procent)%", value: $propunere.procent, in: 0...100, step: 5) }
                        Picker("Furnizor din", selection: $propunere.origine) { Text("România").tag(Origine.romania); Text("UE").tag(Origine.ue); Text("Afara UE").tag(Origine.afaraUE) }
                    } footer: { Text(propunere.categorie.explicatie(suma: Bani(abs(propunere.linie.suma.valoare)))) }
                } else {
                    Section { Toggle("Este venit din activitate", isOn: $propunere.esteVenit) } footer: { Text("Oprește pentru bani puși de tine sau împrumuturi.") }
                }
            }
            .navigationTitle("Ce este?").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Gata") { gata() } } }
        }
    }
}
