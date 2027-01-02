import SwiftUI
import StoreKit
import EvidentaCore

/// Abonamentul din App Store. Telefonul doar cumpără și trimite dovada semnată de Apple; accesul îl dă serverul, același pe toate dispozitivele.
@MainActor @Observable
final class Abonament {
    static let produse = ["ro.evidentapfa.pro.anual", "ro.evidentapfa.pro.lunar"]
    /// Un abonament de vânzare, cu prețul, durata și perioada gratuită spuse de App Store.
    struct Plan: Identifiable {
        let produs: Product, durata: Durata
        /// Doar dacă omul mai are dreptul la ea.
        let gratuit: Durata?
        var id: String { produs.id }
    }
    /// `nil` cât se încarcă; gol când App Store nu răspunde.
    private(set) var planuri: [Plan]?
    private(set) var lucreaza = false
    @ObservationIgnored private var seVerifica = false
    /// S-a pornit o plată pe care serverul încă nu a confirmat-o.
    @ObservationIgnored private var neconfirmata: Bool {
        get { UserDefaults.standard.bool(forKey: "plata-neconfirmata") }
        set { UserDefaults.standard.set(newValue, forKey: "plata-neconfirmata") }
    }

    func incarca() async {
        var l: [Plan] = []
        for p in (try? await Product.products(for: Self.produse)) ?? [] {
            guard let s = p.subscription else { continue }
            var gratuit: Durata?
            if let o = s.introductoryOffer, o.paymentMode == .freeTrial, await s.isEligibleForIntroOffer { gratuit = Durata(o.period, ori: o.periodCount) }
            l.append(Plan(produs: p, durata: Durata(s.subscriptionPeriod), gratuit: gratuit))
        }
        planuri = l.sorted { $0.produs.price > $1.produs.price }
    }
    func reincarca() async { planuri = nil; await incarca() }

    /// Cumpără. Întoarce ce e de spus omului, dacă e ceva; contul deschis se vede singur.
    func cumpara(_ p: Plan, _ cont: Cont, _ plateste: PurchaseAction) async throws -> String? {
        guard !lucreaza else { return nil }
        lucreaza = true; defer { lucreaza = false }
        // Întâi starea de acum: cine are deja abonament, făcut pe alt dispozitiv, nu plătește încă o dată.
        try await cont.improspateaza()
        guard let s = cont.stare, s.admin != true, !s.abonat else { return nil }
        guard let id = s.id.flatMap(UUID.init(uuidString:)) else { throw EroareCont("Serverul a trimis un răspuns neașteptat. Încearcă mai târziu.") }
        neconfirmata = true
        let r: Product.PurchaseResult
        do { r = try await plateste(p.produs, options: [.appAccountToken(id)]) }
        catch StoreKitError.userCancelled { neconfirmata = false; return nil }
        catch { throw EroareCont("App Store nu a putut face plata. Încearcă din nou.") }
        switch r {
        case .success(let v):
            do { try await confirma(v, cont) } catch let e as RefuzServer where e.cod < 500 { throw e } catch let e as EroareCont { throw e }
            catch { return "Apple a confirmat abonamentul, dar serverul nostru nu răspunde. Nu plăti din nou: contul se deschide singur când răspunde." }
            neconfirmata = false; return nil
        case .pending: return "Plata așteaptă o aprobare. După ea, contul se deschide singur."
        case .userCancelled: neconfirmata = false; return nil
        @unknown default: return nil
        }
    }
    /// Abonamentul care există deja: pe alt dispozitiv sau pe contul Apple de pe telefon.
    func restaureaza(_ cont: Cont) async throws {
        guard !lucreaza else { return }
        lucreaza = true; defer { lucreaza = false }
        try await cont.improspateaza()
        guard cont.stare?.abonat == false else { return }
        do { try await AppStore.sync() } catch StoreKitError.userCancelled { return } catch { throw EroareCont("App Store nu răspunde acum. Încearcă din nou.") }
        let l = await Self.aleNoastre(StoreKit.Transaction.currentEntitlements)
        guard !l.isEmpty else { throw EroareCont("Nu am găsit un abonament activ pe contul Apple de pe telefon.") }
        for v in l { try await confirma(v, cont) }
        guard cont.stare?.abonat == true else { throw EroareCont("Abonamentul găsit nu mai este activ.") }
    }

    /// Serverul verifică dovada; abia după ce o primește, cumpărarea se închide și pe telefon. Altfel Apple ne-o dă din nou.
    private func confirma(_ v: VerificationResult<StoreKit.Transaction>, _ cont: Cont) async throws {
        guard case .verified(let t) = v else { throw EroareCont("App Store nu a confirmat plata. Încearcă din nou.") }
        try await cont.trimiteApple(v.jwsRepresentation)
        await t.finish()
    }
    private static func aleNoastre(_ s: StoreKit.Transaction.Transactions) async -> [VerificationResult<StoreKit.Transaction>] {
        var l: [VerificationResult<StoreKit.Transaction>] = []
        for await v in s { if case .verified(let t) = v, produse.contains(t.productID) { l.append(v) } }
        return l
    }

    /// App Store se întreabă doar când e nevoie: fără cont Apple pe telefon, iOS ar cere autentificarea la fiecare deschidere.
    func areTreaba(_ cont: Cont) -> Bool {
        guard cont.pornit, !cont.previzualizare, let s = cont.stare, s.admin != true else { return false }
        return !cont.acces || s.dinApple || neconfirmata
    }
    /// Trimite ce nu a confirmat încă serverul și, cât contul e închis, abonamentul de pe contul Apple.
    func verifica(_ cont: Cont) async {
        guard areTreaba(cont), !lucreaza, !seVerifica else { return }
        seVerifica = true; defer { seVerifica = false }
        var ramase = false
        for v in await Self.aleNoastre(StoreKit.Transaction.unfinished) { do { try await confirma(v, cont) } catch { ramase = true } }
        if !cont.acces { for v in await Self.aleNoastre(StoreKit.Transaction.currentEntitlements) { try? await confirma(v, cont) } }
        if !ramase, cont.acces { neconfirmata = false }
    }
    /// Cât e deschisă aplicația: reînnoiri, aprobări și cumpărări făcute în altă parte.
    func asculta(_ cont: Cont) async {
        guard areTreaba(cont) else { return }
        await verifica(cont)
        for await v in StoreKit.Transaction.updates { if case .verified(let t) = v, Self.produse.contains(t.productID) { try? await confirma(v, cont) } }
    }
    /// Starea de acum, întrebată la Apple prin server: după foaia Apple sau o plată reparată.
    func reciteste(_ cont: Cont) async throws { try await cont.recitesteApple(cont.stare?.dinApple == true ? await Self.ceaMaiNoua() : nil) }
    /// Ultima cumpărare a unui abonament de-al nostru. Cât plata nu trece, ea nu mai e printre cele active.
    private static func ceaMaiNoua() async -> String? {
        var l = await aleNoastre(StoreKit.Transaction.currentEntitlements)
        if l.isEmpty { for p in produse { if let v = await StoreKit.Transaction.latest(for: p), case .verified = v { l.append(v) } } }
        return l.max { $0.unsafePayloadValue.purchaseDate < $1.unsafePayloadValue.purchaseDate }?.jwsRepresentation
    }
    /// Cumpărarea de acum, pentru cererea de bani înapoi la Apple.
    static func ceaDeAcum() async -> StoreKit.Transaction.ID? {
        for v in await aleNoastre(StoreKit.Transaction.currentEntitlements) { if case .verified(let t) = v { return t.id } }
        return nil
    }
}

extension Durata {
    init(_ p: Product.SubscriptionPeriod, ori: Int = 1) {
        let n = p.value * max(1, ori)
        switch p.unit { case .week: self = .saptamani(n); case .month: self = .luni(n); case .year: self = .ani(n); case .day: self = .zile(n); @unknown default: self = .zile(n) }
    }
}

/// Ce cuprinde abonamentul.
struct CeCuprinde: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(["Registrul, taxele și termenele, explicate pas cu pas", "Facturi cu seriile și sigla ta", "Bonurile și extrasul bancar, citite automat", "Același cont pe toate dispozitivele"], id: \.self) { t in
                Label { Text(t) } icon: { Image(systemName: "checkmark").foregroundStyle(Color.portocaliu) }
            }
        }.foregroundStyle(.white)
    }
}

/// Alegerea și plata abonamentului, aceeași peste tot: cont nou, cont închis și setări.
struct Cumparare: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.purchase) private var plateste
    @State private var ales: String?
    @State private var mesaj: String?
    @State private var eroare: String?
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(Abonare.pentruCine).font(.subheadline).foregroundStyle(Color.stins).accessibilityIdentifier("pentru-cine")
            if let l = abonament.planuri {
                if let p = l.first(where: { $0.id == ales }) ?? l.first { oferta(l, p) } else { faraMagazin }
            } else { ProgressView().frame(maxWidth: .infinity, minHeight: 120) }
            if let mesaj { Label(mesaj, systemImage: "info.circle").font(.subheadline).foregroundStyle(Color.scris).accessibilityIdentifier("mesaj-plata") }
            Button("Restaurează abonamentul") { fa { try await abonament.restaureaza(depozit.cont); return nil } }.buttonStyle(StilButon(.text))
            ViewThatFits { HStack(spacing: 18) { legaturi }; VStack(spacing: 0) { legaturi } }.buttonStyle(.plain).font(.subheadline.weight(.semibold)).foregroundStyle(Color.accent).frame(maxWidth: .infinity)
        }
        .disabled(abonament.lucreaza)
        .alerta("Nu a mers", $eroare)
        .task { await abonament.incarca() }
    }
    @ViewBuilder private func oferta(_ l: [Abonament.Plan], _ p: Abonament.Plan) -> some View {
        ForEach(l) { x in
            Optiune(titlu: Abonare.mare(x.durata.text), detaliu: detaliu(x), suma: x.produs.displayPrice, ales: x.id == p.id) { ales = x.id }.accessibilityIdentifier("plan-\(x.id)")
        }
        ButonPlin(p.gratuit == nil ? "Abonează-te" : "Începe gratuit", merge: abonament.lucreaza, id: "cumpara") { fa { try await abonament.cumpara(p, depozit.cont, plateste) } }
        Text(Abonare.conditii(p.produs.displayPrice, p.durata, gratuit: p.gratuit)).font(.subheadline).foregroundStyle(Color.scris).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("conditii")
    }
    private func detaliu(_ x: Abonament.Plan) -> String {
        if let n = x.durata.lunile { return "\((x.produs.price / Decimal(n)).formatted(x.produs.priceFormatStyle)) pe lună" }
        return "Se reînnoiește \(x.durata.reinnoire)"
    }
    private var faraMagazin: some View {
        VStack(spacing: 10) {
            Text("App Store nu răspunde acum. Verifică internetul și încearcă din nou.").foregroundStyle(Color.scris).frame(maxWidth: .infinity, alignment: .leading)
            ButonPlin("Încearcă din nou", "arrow.clockwise", fel: .contur) { Task { await abonament.reincarca() } }
        }
    }
    @ViewBuilder private var legaturi: some View {
        Link("Termeni", destination: Adrese.termeni).frame(minHeight: 44)
        Link("Confidențialitate", destination: Adrese.confidentialitate).frame(minHeight: 44)
        Link("Licența Apple", destination: Adrese.licentaApple).frame(minHeight: 44)
    }
    private func fa(_ f: @escaping @MainActor () async throws -> String?) {
        mesaj = nil
        Task { do { mesaj = try await f() } catch { eroare = error.mesajCont } }
    }
}
