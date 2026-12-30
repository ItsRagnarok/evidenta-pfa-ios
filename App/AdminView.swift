import SwiftUI
import EvidentaCore

/// Conturile clienților. Textele și acțiunile vin de la server; registrul clienților nu se vede aici.
struct AdminView: View {
    /// Doar pentru administratorul care nu are evidența lui: pornește una.
    var incepe: (() -> Void)?
    @Environment(Depozit.self) private var depozit
    @State private var cauta = ""
    @State private var stare = ""
    @State private var date: Administrare?
    @State private var conturi: [Administrare.Client] = []
    @State private var lucreaza = false
    @State private var eroare: String?

    var body: some View {
        List {
            if let date {
                Section { ForEach(date.cifre) { c in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(c.nume); Text(c.valoare).font(.title.bold()).monospacedDigit()
                        if let d = c.detaliu { Text(d).font(.footnote).opacity(0.85) }
                    }
                    .padding(.vertical, 4).frame(maxWidth: .infinity, alignment: .leading).accessibilityElement(children: .combine)
                    .foregroundStyle(c.id == date.cifre.first?.id ? .white : Color.cerneala).listRowBackground(c.id == date.cifre.first?.id ? Color.cobalt : Color.pal)
                } }
                Section { Picker("Arată", selection: $stare) { ForEach(date.filtre.filter { $0.n > 0 || $0.cheie == stare || $0.cheie.isEmpty }) { f in Text("\(f.nume), \(f.n)").tag(f.cheie) } } }
                Section {
                    if conturi.isEmpty { Text(cauta.isEmpty && stare.isEmpty ? "Aici apar clienții, pe măsură ce își fac cont." : "Niciun cont. Schimbă căutarea sau filtrul.").foregroundStyle(.secondary) }
                    ForEach(conturi) { c in
                        NavigationLink { ClientView(id: c.id, email: c.email) { Task { await ia() } } } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(c.email)
                                HStack(spacing: 8) { Eticheta(stare: c.stare, text: c.stareText); Text(c.detaliu).font(.footnote).foregroundStyle(.secondary) }
                            }
                        }
                    }
                    if conturi.count < date.total { Button("Arată mai multe, \(conturi.count) din \(date.total)") { Task { await ia(maiMult: true) } }.disabled(lucreaza) }
                }
            } else if lucreaza { ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear) }
            if let incepe {
                Section { Button("Fac și evidența mea", systemImage: "square.and.pencil", action: incepe); Button("Ieși din cont", systemImage: "rectangle.portrait.and.arrow.right") { iesi() } }
                header: { Text("Contul tău") } footer: { Text("\(depozit.cont.stare?.email ?? ""). Contul de administrator nu plătește.") }
            }
        }
        .navigationTitle("Administrare").navigationBarTitleDisplayMode(incepe == nil ? .inline : .large)
        .searchable(text: $cauta, placement: .navigationBarDrawer(displayMode: .always), prompt: "Caută după email").textInputAutocapitalization(.never).autocorrectionDisabled()
        .refreshable { await ia() }
        .task(id: cauta + "|" + stare) {
            if date != nil { guard (try? await Task.sleep(for: .seconds(0.35))) != nil else { return } }
            await ia()
        }
        .alert("Nu a mers", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
    }
    private func ia(maiMult: Bool = false) async {
        lucreaza = true; defer { lucreaza = false }
        do {
            let r = try await depozit.cont.administrare(cauta: cauta, stare: stare, de: maiMult ? conturi.count : 0)
            date = r; conturi = maiMult ? conturi + r.conturi : r.conturi
        } catch { if !Task.isCancelled { eroare = error.mesajCont } }
    }
    private func iesi() { Task { do { try await depozit.pregatesteIesirea(); try depozit.stergeTot() } catch { eroare = error.mesajCont } } }
}

private struct Eticheta: View {
    let stare: String, text: String
    var body: some View {
        let (fond, scris): (Color, Color) = switch stare { case "activ": (.cobalt, .white); case "picata": (.portocaliu, .cerneala); case "proba", "gratuit": (.pal, .cerneala); default: (Color(.systemGray5), .primary) }
        Text(text).font(.caption.bold()).padding(.horizontal, 8).padding(.vertical, 4).foregroundStyle(scris).background(fond, in: .rect(cornerRadius: 8))
    }
}

/// Contul unui client: abonamentul, plățile și ce poți face cu el.
struct ClientView: View {
    let id: String, email: String
    let schimbat: () -> Void
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var date: ContClient?
    @State private var actiune: ContClient.Actiune?
    @State private var lucreaza = false
    @State private var mesaj: String?
    @State private var eroare: String?

    var body: some View {
        List {
            Section { Text(email).font(.headline).textSelection(.enabled) }
            if let date {
                Section("Cont") { ForEach(date.randuri) { LabeledContent($0.nume, value: $0.valoare) } }
                if !date.actiuni.isEmpty {
                    Section { ForEach(date.actiuni) { a in Button(a.nume, systemImage: simbol(a.cheie), role: a.periculos ? .destructive : nil) { actiune = a } } }
                    header: { Text("Ce poți face") } footer: { Text("Registrul și documentele clientului nu se văd aici.") }
                        .disabled(lucreaza)
                }
                Section {
                    if date.plati.isEmpty { Text("Nicio plată încă").foregroundStyle(.secondary) }
                    ForEach(Array(date.plati.enumerated()), id: \.offset) { _, p in RandSuma(titlu: p.nume, suma: p.valoare, detaliu: p.detaliu) }
                } header: { Text("Plăți") } footer: { if let n = date.nota { Text(n) } }
            } else if eroare == nil { ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear) }
        }
        .navigationTitle("Client").navigationBarTitleDisplayMode(.inline)
        .task { await ia() }
        .alert(actiune.map { "\($0.nume)?" } ?? "", isPresented: Binding(get: { actiune != nil }, set: { if !$0 { actiune = nil } }), presenting: actiune) { a in
            Button(a.nume, role: a.periculos ? .destructive : nil) { fa(a) }
            Button("Renunță", role: .cancel) {}
        } message: { Text($0.intrebare) }
        .alert(mesaj ?? "", isPresented: Binding(get: { mesaj != nil }, set: { if !$0 { mesaj = nil } })) { Button("OK", role: .cancel) { if date == nil { inchide() } } }
        .alert("Nu a mers", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
    }
    private func ia() async { do { date = try await depozit.cont.client(id) } catch { if !Task.isCancelled { eroare = error.mesajCont } } }
    private func fa(_ a: ContClient.Actiune) {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do {
                let m = try await depozit.cont.administreaza(id, a.cheie)
                // După ștergere nu mai e ce arăta: mesajul, apoi înapoi la listă.
                if a.cheie == "sterge" { date = nil } else { await ia() }
                mesaj = m; schimbat()
            } catch { eroare = error.mesajCont }
        }
    }
    private func simbol(_ c: String) -> String {
        switch c.split(separator: "-").first { case "gratuit": "gift"; case "opreste": "pause.circle"; case "reia": "arrow.clockwise"; case "inchide": "lock"; case "banii": "arrow.uturn.backward"; case "deconecteaza": "rectangle.portrait.and.arrow.right"; default: "trash" }
    }
}
