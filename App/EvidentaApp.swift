import SwiftUI
import EvidentaCore

@main
struct EvidentaApp: App {
    @State private var depozit = Depozit.laPornire()
    var body: some Scene {
        WindowGroup { Radacina().environment(depozit) }
    }
}

struct Radacina: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.scenePhase) private var faza
    @State private var deblocat = false
    @State private var eroareDocument: String?

    var body: some View {
        Group {
            if let e = depozit.eroareCitire {
                ContentUnavailableView("Evidența nu poate fi citită", systemImage: "exclamationmark.triangle",
                    description: Text("Fișierul a rămas neatins pe telefon. Nu șterge aplicația. \(e)"))
            } else if let ev = depozit.evidenta {
                if ev.blocare && !deblocat { Blocat { deblocat = true } } else { Principal() }
            } else {
                Pornire()
            }
        }
        .onOpenURL { u in
            // Fișierul primit este o copie în Inbox; după citire nu mai avem nevoie de ea.
            defer { if u.path.contains("/Inbox/") { try? FileManager.default.removeItem(at: u) } }
            do { depozit.primit = try Atasament.dinFisier(u) } catch { eroareDocument = error.localizedDescription }
        }
        .alertaEroare($eroareDocument)
        .overlay { if faza != .active && depozit.evidenta?.blocare == true { Rectangle().fill(.background).ignoresSafeArea() } }
        .onChange(of: faza) { _, f in if f == .background { deblocat = false } }
    }
}

struct Principal: View {
    @Environment(Depozit.self) private var depozit
    @State private var cerere: Cerere?
    private struct Cerere: Identifiable { let id = UUID(); var document: Data? }
    var body: some View {
        TabView {
            Tab("Acasă", systemImage: "house") { Acasa() }
            Tab("Registru", systemImage: "list.bullet") { RegistruView() }
            Tab("Taxe", systemImage: "percent") { TaxeView() }
            Tab("Termene", systemImage: "calendar") { TermeneView() }
        }
        .tabViewBottomAccessory {
            Button { cerere = Cerere() } label: {
                Label("Adaugă încasare sau plată", systemImage: "plus").font(.headline).frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("adauga")
        }
        .sheet(item: $cerere, onDismiss: preia) { AdaugaView(primit: $0.document) }
        .onAppear(perform: preia)
        .onChange(of: depozit.primit) { preia() }
    }

    /// Deschide documentul primit imediat ce nu mai e altă fereastră de adăugare.
    private func preia() {
        guard cerere == nil, let d = depozit.primit else { return }
        depozit.primit = nil; cerere = Cerere(document: d)
    }
}
