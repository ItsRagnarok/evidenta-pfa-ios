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
        .overlay { if faza != .active && depozit.evidenta?.blocare == true { Rectangle().fill(.background).ignoresSafeArea() } }
        .onChange(of: faza) { _, f in if f == .background { deblocat = false } }
    }
}

struct Principal: View {
    @State private var adauga = false
    var body: some View {
        TabView {
            Tab("Acasă", systemImage: "house") { Acasa() }
            Tab("Registru", systemImage: "list.bullet") { RegistruView() }
            Tab("Taxe", systemImage: "percent") { TaxeView() }
            Tab("Termene", systemImage: "calendar") { TermeneView() }
        }
        .tabViewBottomAccessory {
            Button { adauga = true } label: {
                Label("Adaugă încasare sau plată", systemImage: "plus").font(.headline).frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("adauga")
        }
        .sheet(isPresented: $adauga) { AdaugaView() }
    }
}
