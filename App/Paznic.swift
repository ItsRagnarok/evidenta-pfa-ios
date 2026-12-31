import SwiftUI
import LocalAuthentication

/// Blochează aplicația într-o fereastră separată, peste tot ce e deschis.
/// Ecranele de dedesubt rămân cum erau, deci nu se pierde ce scriai când ai ieșit.
@MainActor @Observable
final class Paznic {
    private(set) var mesaj: String?
    private(set) var lucreaza = false
    private(set) var blocat: Bool
    /// Adevărat după prima deblocare: până atunci datele nici nu se desenează.
    private(set) var aFostDeblocat: Bool
    @ObservationIgnored private var incercat = false
    @ObservationIgnored private var fereastra: UIWindow?
    @ObservationIgnored private weak var precedenta: UIWindow?
    @ObservationIgnored private let verifica: @MainActor () async throws -> Bool

    init(blocat: Bool, verifica: @escaping @MainActor () async throws -> Bool = Paznic.cuFaceID) {
        self.blocat = blocat; aFostDeblocat = !blocat; self.verifica = verifica
    }

    static func cuFaceID() async throws -> Bool { try await LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Deblochezi evidența.") }

    func faza(_ f: ScenePhase, activat: Bool) {
        guard activat else { blocat = false; aFostDeblocat = true; ascunde(); return }
        switch f {
        case .background: blocat = true; incercat = false; mesaj = nil; arata(cuTastatura: true)
        case .inactive: arata(cuTastatura: false)   // acoperă datele și în lista de aplicații
        case .active:
            guard blocat else { ascunde(); return }
            arata(cuTastatura: true)
            // O singură încercare automată la fiecare deschidere: fereastra Face ID face aplicația inactivă, apoi iar activă.
            if !incercat { incercat = true; Task { await cere() } }
        @unknown default: break
        }
    }
    func cere() async {
        guard !lucreaza else { return }
        lucreaza = true; mesaj = nil
        defer { lucreaza = false }
        do { if try await verifica() { blocat = false; aFostDeblocat = true; ascunde() } else { mesaj = "Nu s-a deblocat. Încearcă din nou." } }
        catch LAError.passcodeNotSet { mesaj = "Setează un cod de acces pe telefon ca să poți debloca." }
        catch { mesaj = "Nu s-a deblocat. Încearcă din nou." }
    }

    /// La o întrerupere scurtă doar acoperă; blocat, ia și tastatura de la ecranul de dedesubt.
    private func arata(cuTastatura: Bool) {
        if let w = fereastra { if cuTastatura { w.makeKey() }; return }
        guard let s = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        precedenta = s.keyWindow
        let w = UIWindow(windowScene: s)
        w.windowLevel = .alert + 1
        w.rootViewController = UIHostingController(rootView: Blocat(paznic: self))
        w.isHidden = false
        if cuTastatura { w.makeKey() }
        fereastra = w
    }
    private func ascunde() {
        guard let w = fereastra else { return }
        w.isHidden = true; fereastra = nil
        precedenta?.makeKey()
    }
}

struct Blocat: View {
    let paznic: Paznic
    var body: some View {
        VStack(spacing: 14) {
            Spacer()
            Image("Logo").resizable().frame(width: 92, height: 92).clipShape(.rect(cornerRadius: 22)).accessibilityHidden(true)
            if paznic.blocat {
                Text("Datele tale sunt încuiate").font(.title.weight(.heavy)).multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
                Text(paznic.mesaj ?? "Se deschid cu fața, amprenta sau codul telefonului.").multilineTextAlignment(.center)
            }
            Spacer()
            if paznic.blocat {
                Button { Task { await paznic.cere() } } label: { Label("Deblochează", systemImage: "lock") }.buttonStyle(StilButon(.alb)).disabled(paznic.lucreaza).accessibilityLabel("Deblochează")
            }
        }
        .foregroundStyle(.white).padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.cobalt.ignoresSafeArea())
    }
}
