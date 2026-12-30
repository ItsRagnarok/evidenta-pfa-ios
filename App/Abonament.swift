import SwiftUI
import StoreKit
import EvidentaCore

/// Abonamentul din App Store. Registrul scris de mână, taxele, termenele și exportul rămân gratuite,
/// ca nimeni să nu piardă accesul la propriile date.
@MainActor @Observable
final class Abonament {
    static let produse = ["ro.evidentapfa.pro.lunar", "ro.evidentapfa.pro.anual"]

    private(set) var activ = false
    /// Adevărat doar în versiunea instalată din App Store sau TestFlight. La instalarea directă nu există magazin, deci totul e deschis.
    private(set) var seVinde = Abonament.dinMagazin
    var arataOferta = false
    /// Când există cont, accesul vine din el: perioada gratuită sau abonamentul plătit, pe orice dispozitiv.
    @ObservationIgnored weak var cont: Cont?
    var acces: Bool { if let cont, cont.pornit { return cont.acces || activ }; return activ || !seVinde }
    /// Oferta din App Store doar când nu e cont; altfel, abonamentul contului.
    var dinCont: Bool { cont?.pornit == true }

    /// Instalările directe (Sideloadly, Xcode) au în pachet un profil de instalare; cele din App Store și TestFlight nu.
    /// Nu întrebăm StoreKit: fără cont Apple pe telefon, ar cere autentificare la fiecare deschidere.
    private static var dinMagazin: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision") == nil
        #endif
    }

    func porneste() async {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-abonament") { seVinde = true; return }
        #endif
        guard seVinde else { return }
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
    @State private var produse: [Product]?
    @State private var mesaj: String?

    var body: some View {
        Group {
            if let produse, !produse.isEmpty {
                SubscriptionStoreView(subscriptions: produse) { prezentare.containerBackground(Color.cobalt, for: .subscriptionStore) }
                    .storeButton(.visible, for: .restorePurchases, .cancellation)
                    .subscriptionStorePolicyDestination(url: Self.termeni, for: .termsOfService)
                    .subscriptionStorePolicyDestination(url: Self.confidentialitate, for: .privacyPolicy)
                    .onInAppPurchaseCompletion { _, _ in await reverifica() }
            } else { faraMagazin }
        }
        .task { await incarca() }
    }

    private static let termeni = URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!
    private static let confidentialitate = Adrese.confidentialitate

    private var prezentare: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image("Logo").resizable().frame(width: 72, height: 72).clipShape(.rect(cornerRadius: 16)).overlay(RoundedRectangle(cornerRadius: 16).stroke(.white.opacity(0.5))).accessibilityHidden(true)
            Text("ȚinCont Pro").font(.largeTitle.weight(.heavy))
            rand("Încasările vin singure din Oblio", "arrow.down.circle")
            rand("Extrasul bancar, pus pe categorii", "building.columns")
            rand("Bonuri și facturi PDF citite automat", "doc.text.viewfinder")
            Text("Registrul scris de mână, taxele, termenele și exportul rămân gratuite.").font(.subheadline).fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(.white).padding(24).frame(maxWidth: .infinity, alignment: .leading)
    }
    private func rand(_ t: String, _ i: String) -> some View { Label(t, systemImage: i).font(.headline) }

    /// Cât se încarcă sau când App Store nu răspunde, oferta tot se vede și se poate închide.
    private var faraMagazin: some View {
        VStack(spacing: 18) {
            HStack { Spacer(); ButonSimbol("Închide", "xmark") { inchide() } }
            prezentare
            Spacer()
            if produse == nil { ProgressView().tint(.white) } else {
                Text(mesaj ?? "App Store nu răspunde acum. Verifică internetul și încearcă din nou.").multilineTextAlignment(.center)
                Button { Task { produse = nil; mesaj = nil; await incarca() } } label: { Text("Încearcă din nou").font(.headline).frame(maxWidth: .infinity, minHeight: 50) }
                    .foregroundStyle(Color.cerneala).background(.white, in: .rect(cornerRadius: 16))
                Button { Task { do { try await AppStore.sync(); await reverifica(); if !abonament.activ { mesaj = "Nu am găsit un abonament activ pe acest cont Apple." } } catch { mesaj = "Nu am putut verifica abonamentul." } } } label: { Text("Am deja abonament").frame(maxWidth: .infinity, minHeight: 44).contentShape(.rect) }
            }
        }
        .foregroundStyle(.white).padding(16).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.cobalt.ignoresSafeArea())
    }

    private func incarca() async {
        guard produse == nil else { return }
        produse = ((try? await Product.products(for: Abonament.produse)) ?? []).sorted { $0.price < $1.price }
    }
    private func reverifica() async { await abonament.verifica(); if abonament.activ { inchide() } }
}
