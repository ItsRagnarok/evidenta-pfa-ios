import SwiftUI

/// Ce folosesc toate ecranele: registrul, abonamentul și drumul prin aplicație. Când VoiceOver citește un buton din bara de sus, iOS îi calculează numele în afara ecranului, unde ele lipsesc; cu o rezervă goală, aplicația nu se închide.
private struct CheieDepozit: EnvironmentKey { static var defaultValue: Depozit? { nil } }
private struct CheieAbonament: EnvironmentKey { static var defaultValue: Abonament? { nil } }
private struct CheieDrum: EnvironmentKey { static var defaultValue: Drum? { nil } }
@MainActor private enum Rezerva {
    static let depozit = Depozit(evidenta: nil, azi: .azi, fisier: nil), abonament = Abonament(), drum = Drum()
}
extension EnvironmentValues {
    var depozit: Depozit { get { self[CheieDepozit.self] ?? MainActor.assumeIsolated { Rezerva.depozit } } set { self[CheieDepozit.self] = newValue } }
    var abonament: Abonament { get { self[CheieAbonament.self] ?? MainActor.assumeIsolated { Rezerva.abonament } } set { self[CheieAbonament.self] = newValue } }
    var drum: Drum { get { self[CheieDrum.self] ?? MainActor.assumeIsolated { Rezerva.drum } } set { self[CheieDrum.self] = newValue } }
}
