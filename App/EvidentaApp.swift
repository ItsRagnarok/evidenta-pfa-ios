import SwiftUI
import EvidentaCore

@main
struct EvidentaApp: App {
    @State private var depozit = Depozit.laPornire()
    @State private var abonament = Abonament()
    var body: some Scene {
        WindowGroup { Radacina().environment(depozit).environment(abonament).task { await abonament.porneste() }.preferredColorScheme(Self.aspectTest) }
    }
}

extension EvidentaApp {
    /// Doar pentru capturi; altfel aplicația urmează setarea telefonului.
    static var aspectTest: ColorScheme? {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-intunecat") ? .dark : nil
        #else
        nil
        #endif
    }
}

struct Radacina: View {
    @Environment(Depozit.self) private var depozit
    @Environment(Abonament.self) private var abonament
    @Environment(\.scenePhase) private var faza
    @State private var paznic: Paznic?
    @State private var eroareDocument: String?

    var body: some View {
        Group {
            if let e = depozit.eroareCitire {
                ContentUnavailableView("Evidența nu poate fi citită", systemImage: "exclamationmark.triangle",
                    description: Text("Fișierul a rămas neatins pe telefon. Nu șterge aplicația. \(e)"))
            } else if let ev = depozit.evidenta {
                // Înainte de prima deblocare nu desenăm nimic; după aceea ecranul rămâne viu sub blocare.
                if ev.blocare && paznic?.aFostDeblocat != true { Color(.systemBackground).ignoresSafeArea() } else { Principal() }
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
        .onChange(of: faza, initial: true) { _, f in
            if f == .active { depozit.actualizeazaZiua() }
            let activat = depozit.evidenta?.blocare == true
            if paznic == nil { paznic = Self.paznicNou(activat) }
            paznic?.faza(f, activat: activat)
            if f == .active, paznic?.blocat == false, abonament.acces { Task { await depozit.verificaOblio() } }
        }
        .onChange(of: paznic?.blocat) { _, b in if b == false, abonament.acces { Task { await depozit.verificaOblio() } } }
    }

    #if DEBUG
    private static var incercariTest = 0
    #endif
    private static func paznicNou(_ activat: Bool) -> Paznic {
        #if DEBUG
        // Pentru teste: prima încercare e refuzată, următoarele trec.
        if ProcessInfo.processInfo.arguments.contains("-blocat") {
            return Paznic(blocat: activat) { incercariTest += 1; return incercariTest > 1 }
        }
        #endif
        return Paznic(blocat: activat)
    }
}

struct Principal: View {
    @Environment(Depozit.self) private var depozit
    @State private var cerere: Cerere?
    @Environment(Abonament.self) private var abonament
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
        .sheet(isPresented: Bindable(abonament).arataOferta) { OfertaView() }
        .onAppear(perform: preia)
        .onChange(of: depozit.primit) { preia() }
    }

    /// Deschide documentul primit imediat ce nu mai e altă fereastră de adăugare.
    private func preia() {
        guard cerere == nil, let d = depozit.primit else { return }
        depozit.primit = nil; cerere = Cerere(document: d)
    }
}
