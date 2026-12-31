import SwiftUI
import EvidentaCore

enum Fila: Hashable { case acasa, registru, adauga, facturi, taxe }
/// Părțile filei Facturi.
enum ParteFacturi: Hashable { case emise, primite, plati }
/// Ce filtru e pus la facturile emise.
enum FiltruFacturi: String, CaseIterable, Identifiable {
    case toate, deIncasat, netrimise, incasate, proforme, chitante
    var id: String { rawValue }
    var nume: String { switch self { case .toate: "Toate"; case .deIncasat: "De încasat"; case .netrimise: "Netrimise"; case .incasate: "Încasate"; case .proforme: "Proforme"; case .chitante: "Chitanțe" } }
    /// Felul documentelor cerut de la server.
    var tip: String { switch self { case .proforme: "proforma"; case .chitante: "chitanta"; default: "factura" } }
}

/// De unde pornește o factură nouă.
struct PornireFactura {
    var dinProforma: String?
    var client: ParteFactura?
    /// Încasarea din bancă pentru care se face factura.
    var dinBanca: Operatiune?
}
enum Foaie: Identifiable {
    case plus, adauga(plata: Bool, foto: Bool), document(Data), extras, oblio, cautare, setari, facturaOblio
    case factura(PornireFactura)
    var id: String {
        switch self { case .plus: "plus"; case .adauga: "adauga"; case .document: "document"; case .extras: "extras"; case .oblio: "oblio"; case .cautare: "cautare"; case .setari: "setari"; case .facturaOblio: "factura-oblio"; case .factura: "factura" }
    }
}

/// Pe unde umblă omul prin aplicație: fila de jos și foaia deschisă peste ea.
@MainActor @Observable final class Drum {
    var fila = Fila.acasa
    var foaie: Foaie?
    var parte = ParteFacturi.emise
    var filtru = FiltruFacturi.toate
    /// Luna cerută din alt ecran, ca an * 12 + luna - 1.
    var luna: Int?
    @ObservationIgnored private var dupa: (() -> Void)?

    /// Face ceva după ce se închide foaia de acum: două foi nu se pot deschide una peste alta din același loc.
    func apoi(_ f: @escaping () -> Void) { if foaie == nil { f() } else { dupa = f; foaie = nil } }
    func inchisa() { let f = dupa; dupa = nil; f?() }
    func mergi(_ f: Fila) { foaie = nil; fila = f }
    func facturi(_ p: ParteFacturi, _ f: FiltruFacturi = .toate) { parte = p; filtru = f; mergi(.facturi) }
    func registru(_ an: Int, _ l: Int) { luna = an * 12 + l - 1; mergi(.registru) }
    /// Factura nouă se face aici, în Oblio sau, dacă nu e pornit nimic, începe cu alegerea.
    func facturaNoua(_ d: Depozit, _ a: Abonament, _ p: PornireFactura = .init()) {
        apoi {
            guard a.acces else { a.arataOferta = true; return }
            if d.facturare?.gata == true { self.foaie = .factura(p) }
            else if d.facturare != nil || !d.cont.pornit, (try? d.contOblio()) != nil { self.foaie = .facturaOblio }
            else { self.facturi(.emise) }
        }
    }
    func cuAcces(_ a: Abonament, _ f: Foaie) { apoi { a.cuAcces { self.foaie = f } } }
}

/// Fișierele făcute pentru a fi văzute sau trimise. Stau într-un singur loc, protejate, și se șterg la pornire și la ieșirea din cont.
enum Temporare {
    private static var dosar: URL { .temporaryDirectory.appending(path: "tincont") }
    static func loc(_ nume: String) throws -> URL {
        try FileManager.default.createDirectory(at: dosar, withIntermediateDirectories: true)
        return dosar.appending(path: nume)
    }
    static func scrie(_ nume: String, _ d: Data) throws -> URL {
        let u = try loc(nume)
        try d.write(to: u, options: [.atomic, .completeFileProtection])
        return u
    }
    static func goleste() {
        let fm = FileManager.default
        try? fm.removeItem(at: dosar)
        // Ce au lăsat versiunile dinainte direct în dosarul temporar.
        for u in (try? fm.contentsOfDirectory(at: .temporaryDirectory, includingPropertiesForKeys: nil)) ?? [] where ["pdf", "xml", "zip", "csv", "json"].contains(u.pathExtension.lowercased()) { try? fm.removeItem(at: u) }
    }
}
