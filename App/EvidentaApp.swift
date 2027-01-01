import SwiftUI
import EvidentaCore

@main
struct EvidentaApp: App {
    @State private var depozit = Depozit.laPornire()
    @State private var abonament = Abonament()
    /// Tema aleasă pe telefonul acesta; gol urmează telefonul.
    @AppStorage("tema") private var tema = ""
    var body: some Scene {
        WindowGroup { Radacina().environment(\.depozit, depozit).environment(\.abonament, abonament).onAppear { abonament.cont = depozit.cont }.task { await abonament.porneste() }.background { Aspect(stil: Self.aspectTest ?? (tema == "intunecata" ? .dark : tema == "luminoasa" ? .light : .unspecified)).frame(width: 0, height: 0).accessibilityHidden(true) } }
    }
}

extension EvidentaApp {
    /// Doar pentru capturi; altfel contează ce a ales omul sau telefonul.
    static var aspectTest: UIUserInterfaceStyle? {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-intunecat") ? .dark : nil
        #else
        nil
        #endif
    }
}

/// Tema aleasă se pune pe fereastră. `preferredColorScheme` ar hotărî și culoarea orei, iar pe antetul închis ora ar fi neagră.
private struct Aspect: UIViewRepresentable {
    let stil: UIUserInterfaceStyle
    final class Martor: UIView {
        var stil = UIUserInterfaceStyle.unspecified { didSet { window?.overrideUserInterfaceStyle = stil } }
        override func didMoveToWindow() { super.didMoveToWindow(); window?.overrideUserInterfaceStyle = stil }
    }
    func makeUIView(context: Context) -> Martor { let m = Martor(); m.stil = stil; return m }
    func updateUIView(_ m: Martor, context: Context) { if m.stil != stil { m.stil = stil } }
}

struct Radacina: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.scenePhase) private var faza
    @State private var paznic: Paznic?
    @State private var eroareDocument: String?
    @State private var incepe = false

    var body: some View {
        Group {
            if let e = depozit.eroareCitire {
                ContentUnavailableView("Evidența nu poate fi citită", systemImage: "exclamationmark.triangle",
                    description: Text("Fișierul a rămas neatins pe telefon. Nu șterge aplicația. \(e)"))
            } else if !depozit.cont.conectat {
                Intrare()
            } else if let s = depozit.cont.stare, s.abonare == .nou {
                // Întâi cardul, apoi 24 de ore gratuite. Dacă plata nu trece, contul stă închis până se plătește.
                CardIntai()
            } else if !depozit.cont.acces, !abonament.activ {
                ContInchis()
            } else if let ev = depozit.evidenta {
                // Înainte de prima deblocare nu desenăm nimic; după aceea ecranul rămâne viu sub blocare.
                if ev.blocare && paznic?.aFostDeblocat != true { Color.cobalt.ignoresSafeArea() } else { Principal() }
            } else if depozit.cont.stare?.admin == true, !incepe {
                NavigationStack { AdminView(incepe: { incepe = true }) }
            } else {
                Pornire()
            }
        }
        .modifier(AlegeVarianta())
        // Orice legătură web se deschide peste aplicație.
        .environment(\.openURL, OpenURLAction { u in guard u.scheme?.hasPrefix("http") == true else { return .systemAction }; Fereastra.deschide(u); return .handled })
        // Pleacă în cont la scurt timp după ultima schimbare.
        .task(id: depozit.cont.schimbari) {
            guard depozit.cont.schimbari > 0, (try? await Task.sleep(for: .seconds(1.5))) != nil else { return }
            await depozit.cont.sincronizeaza(depozit); depozit.citesteInFundal()
        }
        // Aplicația poate sta deschisă peste miezul nopții.
        .task { while (try? await Task.sleep(for: .seconds(30))) != nil { depozit.actualizeazaZiua() } }
        .onOpenURL { u in
            // Butonul „Înapoi în aplicație” de pe pagina de după plată.
            if u.scheme == "tincont" { Fereastra.inchide(); Task { try? await depozit.cont.improspateaza() }; return }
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
            if f == .active, paznic?.blocat == false { verifica() }
            if f == .background, depozit.cont.nesalvat { terminaInFundal() }
        }
        .onChange(of: paznic?.blocat) { _, b in if b == false { verifica() } }
    }

    private func verifica() { Task { await depozit.cont.sincronizeaza(depozit); depozit.curataCopiile(); depozit.citesteInFundal(); if abonament.acces { await depozit.verificaOblio() } } }
    /// iOS mai lasă câteva secunde ca ultima schimbare să ajungă în cont.
    private func terminaInFundal() {
        let t = UIApplication.shared.beginBackgroundTask()
        Task { await depozit.cont.sincronizeaza(depozit); UIApplication.shared.endBackgroundTask(t) }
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
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @State private var drum = Drum()
    var body: some View {
        // „Registru” apăsat când ești deja acolo duce înapoi la luna de azi.
        TabView(selection: Binding(get: { drum.fila }, set: { f in if f == .registru, drum.fila == .registru { drum.registruAzi() } else { drum.fila = f } })) {
            Tab("Acasă", systemImage: "house", value: Fila.acasa) { Acasa() }
            Tab("Registru", systemImage: "list.bullet", value: Fila.registru) { RegistruView() }
            // Nu e un ecran: apăsarea deschide foaia, iar fila rămâne cea dinainte.
            Tab("Adaugă", systemImage: "plus", value: Fila.adauga) { Color.fond.ignoresSafeArea() }
            Tab("Facturi", systemImage: "doc.text", value: Fila.facturi) { FacturiView() }
            Tab("Taxe", systemImage: "percent", value: Fila.taxe) { TaxeView() }
        }
        .onChange(of: drum.fila) { veche, noua in
            guard noua == .adauga else { return }
            drum.fila = veche
            if depozit.cont.acces { drum.foaie = .plus } else { abonament.arataOferta = true }
        }
        .sheet(item: $drum.foaie, onDismiss: { drum.inchisa(); preia() }) { FoaieView(foaie: $0) }
        .sheet(isPresented: Bindable(abonament).arataOferta) { if abonament.dinCont { AbonamentFoaie() } else { OfertaView() } }
        .alert("Registrul e curat", isPresented: Binding(get: { depozit.copiiSterse != nil }, set: { if !$0 { depozit.copiiSterse = nil } })) { Button("Am înțeles") {} } message: { Text(depozit.copiiSterse ?? "") }
        .onAppear(perform: preia)
        .onChange(of: depozit.primit) { preia() }
        .environment(\.drum, drum)
    }

    /// Deschide documentul primit imediat ce nu mai e altă fereastră de adăugare.
    private func preia() {
        guard drum.foaie == nil, let d = depozit.primit else { return }
        depozit.primit = nil; drum.foaie = .document(d)
    }
}

/// Ce se deschide peste file.
private struct FoaieView: View {
    let foaie: Foaie
    var body: some View {
        switch foaie {
        case .plus: CeAdaugi()
        case .adauga(let plata, let foto): AdaugaView(plata: plata, foto: foto)
        case .document(let d): AdaugaView(primit: d)
        case .extras: ExtrasView()
        case .oblio: OblioView()
        case .facturaOblio: NavigationStack { FacturaNouaView(cuInchide: true) }
        case .cautare: Cautare()
        case .setari: SetariView()
        case .factura(let p): NavigationStack { DocumentNouView(pornire: p) }
        case .operatiune(let id): OperatiuneView(id: id)
        }
    }
}
