import SwiftUI
import StoreKit

/// Abonamentul din App Store. Registrul scris de mână, taxele, termenele și exportul rămân gratuite,
/// ca nimeni să nu piardă accesul la propriile date.
@MainActor @Observable
final class Abonament {
    static let produse = ["ro.evidentapfa.pro.lunar", "ro.evidentapfa.pro.anual"]

    private(set) var activ = false
    /// Adevărat doar în versiunea instalată din App Store sau TestFlight. La instalarea directă nu există magazin, deci totul e deschis.
    private(set) var seVinde = false
    var arataOferta = false
    var acces: Bool { activ || !seVinde }

    func porneste() async {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-abonament") { seVinde = true; return }
        #endif
        if case .verified(let t)? = try? await AppTransaction.shared { seVinde = t.environment != .xcode }
        await verifica()
        for await r in Transaction.updates {
            if case .verified(let t) = r { await t.finish() }
            await verifica()
        }
    }
    func verifica() async {
        var gasit = false
        for await r in Transaction.currentEntitlements {
            if case .verified(let t) = r, Self.produse.contains(t.productID), t.revocationDate == nil { gasit = true }
        }
        activ = gasit
    }
    /// Face acțiunea dacă are acces, altfel arată oferta.
    func cuAcces(_ f: () -> Void) { if acces { f() } else { arataOferta = true } }
}

struct OfertaView: View {
    @Environment(Abonament.self) private var abonament
    @Environment(\.dismiss) private var inchide
    var body: some View {
        SubscriptionStoreView(productIDs: Abonament.produse) {
            VStack(alignment: .leading, spacing: 14) {
                Image("Logo").resizable().frame(width: 72, height: 72).clipShape(.rect(cornerRadius: 16)).accessibilityHidden(true)
                Text("Evidența Pro").font(.largeTitle.weight(.heavy))
                rand("Încasările vin singure din Oblio", "arrow.down.circle")
                rand("Extrasul bancar, pus pe categorii", "building.columns")
                rand("Bonuri și facturi PDF citite automat", "doc.text.viewfinder")
                Text("Registrul scris de mână, taxele, termenele și exportul rămân gratuite.").font(.subheadline)
            }
            .foregroundStyle(.white).padding(24).frame(maxWidth: .infinity, alignment: .leading)
            .containerBackground(Color.cobalt, for: .subscriptionStore)
        }
        .storeButton(.visible, for: .restorePurchases, .cancellation)
        .subscriptionStorePolicyDestination(url: URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!, for: .termsOfService)
        .subscriptionStorePolicyDestination(url: URL(string: "https://github.com/ItsRagnarok/evidenta-pfa-ios/blob/main/CONFIDENTIALITATE.md")!, for: .privacyPolicy)
        .onInAppPurchaseCompletion { _, _ in await abonament.verifica(); if abonament.activ { inchide() } }
    }
    private func rand(_ t: String, _ i: String) -> some View { Label(t, systemImage: i).font(.headline) }
}
