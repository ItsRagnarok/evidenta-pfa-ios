import SwiftUI
import AuthenticationServices
import EvidentaCore

/// Intrarea în cont, cu un cod primit pe email sau cu Google. Fără parolă, deci nimeni nu își pierde datele pentru că a uitat-o.
struct Intrare: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.webAuthenticationSession) private var fereastra
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var email = ""
    @State private var cod = ""
    @State private var trimis = false
    @State private var google: String?
    /// Ce facem după ce omul acceptă să șteargă de pe telefon datele altui cont.
    @State private var altCont: (@MainActor () async throws -> Void)?
    @FocusState private var scrie: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Image("Logo").resizable().frame(width: 84, height: 84).clipShape(.rect(cornerRadius: 19)).overlay(RoundedRectangle(cornerRadius: 19).stroke(.white.opacity(0.4))).accessibilityHidden(true)
                if trimis { scrieCodul } else { alege }
            }
            .frame(maxWidth: .infinity, alignment: .leading).padding(20).padding(.top, 24)
        }
        .scrollDismissesKeyboard(.interactively)
        .foregroundStyle(.white).background(Color.cobalt.ignoresSafeArea())
        .task { google = await depozit.cont.clientGoogle() }
        .alert("Nu ai intrat în cont", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
        .confirmationDialog("Intri cu alt cont?", isPresented: Binding(get: { altCont != nil }, set: { if !$0 { altCont = nil } }), titleVisibility: .visible) {
            Button("Șterge și continuă", role: .destructive) { if let f = altCont { fa { try depozit.cont.uita(); try depozit.stergeTot(); try await f() } } }
        } message: { Text("Pe telefon sunt datele contului \(depozit.cont.proprietar ?? ""). Ca să nu se amestece, ele se șterg de pe acest telefon și rămân în contul lor. Ce nu apucase să se salveze în cont se pierde.") }
    }
    @ViewBuilder private var alege: some View {
        titlu("ȚinCont", "Îți ții singur evidența, iar aplicația îți spune ce ai de făcut.")
        if let google {
            buton("Continuă cu Google") { cuGoogle(google) }
            Text("sau").frame(maxWidth: .infinity)
        }
        camp("Emailul tău", $email).keyboardType(.emailAddress).textContentType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled().submitLabel(.go).onSubmit { if areEmail { cuEmail() } }
        buton("Continuă cu emailul", activ: areEmail) { cuEmail() }
        Text("Fără parolă. Contul se face singur la prima intrare.")
        Text("Primele 24 de ore sunt gratuite: pui cardul, dar plătești 0 lei și poți opri oricând.")
        if depozit.evidenta != nil, depozit.cont.proprietar == nil { Text("Ce ai deja pe acest telefon rămâne și se salvează în contul tău.").fontWeight(.semibold) }
        HStack(spacing: 24) { Link("Confidențialitate", destination: Adrese.confidentialitate); Link("Termeni", destination: Adrese.termeni) }.underline().frame(minHeight: 44)
    }
    @ViewBuilder private var scrieCodul: some View {
        titlu("Scrie codul", "Ți-am trimis un email la \(email), cu un cod de 6 cifre. Este bun 10 minute.")
        camp("Codul din email", $cod).keyboardType(.numberPad).textContentType(.oneTimeCode).focused($scrie).onAppear { scrie = true }
            .onChange(of: cod) { _, n in
                let c = String(n.filter { "0"..."9" ~= $0 }.prefix(6))
                if c != n { cod = c } else if c.count == 6 { intra() }
            }
        buton("Intră", activ: cod.count == 6) { intra() }
        Text("Nu îl vezi? Caută și în Spam.")
        HStack(spacing: 24) { Button("Trimite alt cod") { fa { try await trimite() } }; Button("Schimbă emailul") { trimis = false; cod = "" } }.underline().frame(minHeight: 44).disabled(lucreaza)
    }
    @ViewBuilder private func titlu(_ t: String, _ s: String) -> some View {
        Text(t).font(.system(.largeTitle, weight: .heavy)).accessibilityAddTraits(.isHeader)
        Text(s).font(.title3)
    }
    private func camp(_ t: String, _ v: Binding<String>) -> some View {
        TextField(t, text: v, prompt: Text(t).foregroundStyle(Color.cerneala.opacity(0.6))).font(.body).foregroundStyle(Color.cerneala).tint(Color.cobalt).padding(.horizontal, 16).frame(minHeight: 54).background(.white, in: .rect(cornerRadius: 16)).environment(\.colorScheme, .light)
    }
    private func buton(_ t: String, activ: Bool = true, _ f: @escaping () -> Void) -> some View {
        Button(action: f) { Group { if lucreaza { ProgressView().tint(Color.cobalt) } else { Text(t).font(.headline) } }.frame(maxWidth: .infinity, minHeight: 54).contentShape(.rect) }
            .foregroundStyle(Color.cerneala).background(.white.opacity(activ ? 1 : 0.45), in: .rect(cornerRadius: 16)).disabled(lucreaza || !activ)
    }

    private var areEmail: Bool { email.contains("@") && email.split(separator: "@").last?.contains(".") == true }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
    private func trimite() async throws { try await depozit.cont.trimiteCod(email); cod = ""; trimis = true }
    private func cuEmail() { if depozit.evidenta != nil, !depozit.cont.esteAlLui(email) { altCont = { try await trimite() } } else { fa { try await trimite() } } }
    private func intra() {
        fa {
            do { try await depozit.cont.intra(email: email, cod: cod, dispozitiv: UIDevice.current.model, areEvidenta: depozit.evidenta != nil) } catch { cod = ""; throw error }
            await depozit.cont.sincronizeaza(depozit)
        }
    }
    private func cuGoogle(_ client: String) {
        fa {
            guard let b = try await bilet(client) else { return }
            @MainActor func gata() async throws { try await depozit.cont.intra(bilet: b, dispozitiv: UIDevice.current.model, areEvidenta: depozit.evidenta != nil); await depozit.cont.sincronizeaza(depozit) }
            if depozit.evidenta != nil, let e = Cont.email(dinBilet: b), !depozit.cont.esteAlLui(e) { altCont = { try await gata() } } else { try await gata() }
        }
    }
    /// nil dacă omul a închis fereastra Google.
    private func bilet(_ client: String) async throws -> String? {
        if let b = try await Probe.bilet() { return b }
        let unic = UUID().uuidString
        do {
            let u = try await fereastra.authenticate(using: IntrareGoogle.adresa(client: client, unic: unic), callbackURLScheme: IntrareGoogle.schema)
            guard let b = IntrareGoogle.bilet(din: u, unic: unic) else { throw EroareCont("Google nu a confirmat intrarea. Încearcă din nou sau intră cu emailul.") }
            return b
        } catch let e as ASWebAuthenticationSessionError where e.code == .canceledLogin { return nil }
    }
}

enum Adrese {
    static let confidentialitate = URL(string: "https://tincont.electrofield.ro/confidentialitate")!
    static let termeni = URL(string: "https://tincont.electrofield.ro/termeni")!
}
extension Error {
    /// Mesajul de arătat omului pentru o eroare de rețea sau de cont.
    var mesajCont: String { self is URLError ? "Nu ai internet sau serverul nu răspunde." : localizedDescription }
}

/// Evidența s-a schimbat pe două dispozitive fără internet: alege omul, nu aplicația.
struct AlegeVarianta: ViewModifier {
    @Environment(Depozit.self) private var depozit
    @State private var eroare: String?
    func body(content: Content) -> some View {
        content
            .alert("Ai două variante ale evidenței", isPresented: .constant(depozit.cont.conflict != nil), presenting: depozit.cont.conflict) { _ in
                Button("Păstrează de pe telefon") { alege(true) }
                Button("Ia din cont") { alege(false) }
            } message: { x in Text("Pe telefon: \(descrie(depozit.evidenta)).\nÎn cont: \(descrie(x)).\n\nRămâne una singură. Dacă ai adăugat ceva doar în cealaltă, adaugi din nou după aceea.") }
            .alertaEroare($eroare)
    }
    private func alege(_ t: Bool) { Task { do { try await depozit.cont.alege(depozit, dePeTelefon: t) } catch { eroare = error.mesajCont } } }
    private func descrie(_ e: Evidenta?) -> String {
        let o = e?.registru.operatiuni ?? []
        return "\(o.count) operațiuni" + (o.map(\.data).max().map { ", ultima din \($0.text)" } ?? "")
    }
}

func ramas(_ pana: Int64) -> String {
    let m = max(0, pana - Int64(Date().timeIntervalSince1970)) / 60
    return m >= 2 * 1440 ? "încă \((m + 720) / 1440) zile" : m >= 120 ? "încă \(m / 60) ore" : "încă \(m) minute"
}
func ziua(_ s: Int64) -> String { Zi(Date(timeIntervalSince1970: TimeInterval(s))).text }

/// Abonamentul contului, plătit pe pagina Stripe: același pe toate dispozitivele.
struct AbonamentContView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @Environment(\.openURL) private var deschide
    @Environment(\.scenePhase) private var faza
    @State private var anual = true
    @State private var lucreaza = false
    @State private var retrage = false
    @State private var opreste = false
    @State private var eroare: String?

    var body: some View {
        NavigationStack {
            Form {
                if let s = depozit.cont.stare { switch s.abonare { case .activ: activ(s); case .proba: proba(s); default: oferta(s) } }
            }
            .navigationTitle("Abonament").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } }
            .alert("Nu a mers", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
            .confirmationDialog("Te retragi din contract?", isPresented: $retrage, titleVisibility: .visible) {
                Button("Retrage-mă", role: .destructive) { fa { try await depozit.cont.retrage() } }
            } message: { Text("Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.") }
        }
        // La întoarcerea din pagina de plată.
        .onChange(of: faza) { _, f in if f == .active { Task { try? await depozit.cont.improspateaza() } } }
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
    @ViewBuilder private func activ(_ s: StareCont) -> some View {
        Section { RandSuma(titlu: "ȚinCont", suma: Abonare.pret(anual: s.anual), detaliu: "Activ până pe \(ziua(s.accesPana))", tare: true) }
        footer: { Text(s.seOpreste ? "Abonamentul nu se mai reînnoiește. Până atunci ai acces la tot." : "Se reînnoiește singur. Îl oprești oricând.") }
        Section {
            Button("Gestionează abonamentul", systemImage: "creditcard") { fa { deschide(try await depozit.cont.adresaPortal()) } }
            Button("Retrage-te din contract", systemImage: "arrow.uturn.backward", role: .destructive) { retrage = true }
        } footer: { Text("Cardul, facturile și oprirea sunt pe pagina Stripe. Retragerea se poate în primele 14 zile, cu banii înapoi.") }.disabled(lucreaza)
    }
    @ViewBuilder private func proba(_ s: StareCont) -> some View {
        let cand = candva(s.seTaxeaza ?? 0)
        Section {
            VStack(alignment: .leading, spacing: 8) {
                Text("Gratuit până \(cand)").font(.title3.bold())
                Text(s.seOpreste ? "Ai oprit abonamentul. Nu se ia niciun ban, iar contul se închide atunci." : "După aceea se plătesc \(Abonare.pret(anual: s.anual)) pentru \(s.anual ? "un an" : "o lună").")
            }.foregroundStyle(.white).padding(.vertical, 8).listRowBackground(Color.cobalt)
        }
        if s.seOpreste { Section { Button("Continuă cu abonamentul") { fa { try await depozit.cont.opreste(false) } }.fontWeight(.semibold) }.disabled(lucreaza) }
        Section { Button("Cardul și facturile", systemImage: "creditcard") { fa { deschide(try await depozit.cont.adresaPortal()) } } } footer: { Text("Pe pagina Stripe.") }.disabled(lucreaza)
        if !s.seOpreste {
            Section {
                Button("Oprește, nu vreau să plătesc", role: .destructive) { opreste = true }
                    .confirmationDialog("Oprești abonamentul?", isPresented: $opreste, titleVisibility: .visible) { Button("Oprește", role: .destructive) { fa { try await depozit.cont.opreste(true) } } }
                    message: { Text("Nu se ia niciun ban. Folosești aplicația până \(cand), iar datele rămân în cont.") }
            } footer: { Text("Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont.") }.disabled(lucreaza)
        }
    }
    @ViewBuilder private func oferta(_ s: StareCont) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                Text("Perioada gratuită: \(ramas(s.accesPana))").font(.title3.bold())
                ForEach(["Registrul, taxele și termenele, explicate pas cu pas", "Facturile din Oblio, legate de bancă", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont pe telefon și în browser"], id: \.self) { t in
                    Label { Text(t) } icon: { Image(systemName: "checkmark").foregroundStyle(Color.portocaliu) }
                }
            }.foregroundStyle(.white).padding(.vertical, 8).listRowBackground(Color.cobalt)
        }
        Section { Planuri(anual: $anual) }
        Section {
            Button { fa { try await depozit.deschidePlata(anual: anual) } } label: {
                Group { if lucreaza { ProgressView() } else { Text("Continuă la plată").font(.headline) } }.frame(maxWidth: .infinity, minHeight: 40)
            }.buttonStyle(.borderedProminent).listRowInsets(EdgeInsets()).listRowBackground(Color.clear).disabled(lucreaza)
        } footer: { Text("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.") }
        Section { Button("Am plătit, verifică din nou") { fa { try await depozit.cont.improspateaza() } }.disabled(lucreaza) }
    }
}

private struct Planuri: View {
    @Binding var anual: Bool
    var body: some View {
        plan("Un an", Abonare.anDetaliu, true)
        plan("O lună", "Fără obligații", false)
    }
    private func plan(_ t: String, _ sub: String, _ a: Bool) -> some View {
        Button { anual = a } label: {
            HStack {
                Image(systemName: anual == a ? "largecircle.fill.circle" : "circle").foregroundStyle(Color.accentColor).font(.title3)
                RandSuma(titlu: t, suma: Abonare.pret(anual: a), detaliu: sub, tare: true)
            }.contentShape(.rect)
        }.buttonStyle(.plain).accessibilityAddTraits(anual == a ? .isSelected : []).accessibilityIdentifier(a ? "plan-an" : "plan-luna")
    }
}

func candva(_ s: Int64) -> String {
    let d = Date(timeIntervalSince1970: TimeInterval(s)), c = Calendar.current.dateComponents([.hour, .minute], from: d)
    return Abonare.candva(Zi(d), ora: c.hour ?? 0, minut: c.minute ?? 0, azi: Zi(Date()))
}
extension Depozit {
    /// Scoate telefonul din cont, după ce tot ce e nou a ajuns acolo. Golirea telefonului o face apelantul.
    func pregatesteIesirea() async throws {
        if cont.previzualizare { throw EroareCont("Asta e doar o previzualizare. Apasă Ieși, sus.") }
        await cont.sincronizeaza(self)
        if cont.nesalvat, cont.acces { throw EroareCont("Modificările nu au ajuns în cont. Verifică internetul și încearcă din nou.") }
        try await cont.iesi()
    }
}

/// Ce au în comun ecranele de plată: o cerere odată, mesajul de eroare și starea citită la întoarcerea din browser.
private struct Plata: ViewModifier {
    @Environment(Depozit.self) private var depozit
    @Environment(\.scenePhase) private var faza
    @Binding var eroare: String?
    func body(content: Content) -> some View {
        content
            .alert("Nu a mers", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
            .onChange(of: faza) { _, f in if f == .active { Task { try? await depozit.cont.improspateaza() } } }
    }
}

/// Contul nou alege abonamentul și pune cardul. Azi plătește 0 lei, iar după 24 de ore se ia suma aleasă.
struct CardIntai: View {
    @Environment(Depozit.self) private var depozit
    @State private var anual = true
    @State private var lucreaza = false
    @State private var eroare: String?
    var body: some View {
        NavigationStack {
            Form {
                Section { Text("Ai 24 de ore gratuite, cu tot inclus. Alege ce urmează după ele.").listRowBackground(Color.clear).listRowInsets(EdgeInsets()) }
                Section { Planuri(anual: $anual) }
                Section {
                    pas(.cobalt, "Azi", "Folosești tot", "0 lei")
                    pas(.portocaliu, Abonare.mare(candva(Int64(Date().timeIntervalSince1970) + 86_400)), "Începe abonamentul, dacă nu îl oprești până atunci", Abonare.pret(anual: anual))
                }
                Section {
                    Button { fa { try await depozit.deschidePlata(anual: anual) } } label: { Group { if lucreaza { ProgressView() } else { Text("Începe cele 24 de ore gratuite").font(.headline) } }.frame(maxWidth: .infinity, minHeight: 40) }
                        .buttonStyle(.borderedProminent).listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                } footer: { Text(Abonare.explicatie) }
                Section {
                    Button("Am pus cardul, verifică din nou") { fa { try await depozit.cont.improspateaza(); if !depozit.cont.acces { throw EroareCont("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } } }
                    Link("Termeni", destination: Adrese.termeni)
                    Button("Ieși din cont") { fa { try await depozit.pregatesteIesirea(); try depozit.stergeTot() } }
                } footer: { Text(depozit.cont.stare?.email ?? "") }
            }.disabled(lucreaza).navigationTitle("Încearcă gratuit")
        }.modifier(Plata(eroare: $eroare))
    }
    private func pas(_ c: Color, _ t: String, _ s: String, _ lei: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) { Circle().fill(c).frame(width: 14, height: 14); RandSuma(titlu: t, suma: lei, detaliu: s, tare: true) }
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}

/// Contul închis: datele rămân, se pot exporta, iar plata îl redeschide.
struct ContInchis: View {
    @Environment(Depozit.self) private var depozit
    @State private var lucreaza = false
    @State private var eroare: String?
    var body: some View {
        NavigationStack {
            if let s = depozit.cont.stare {
                Form {
                    Section {
                        VStack(spacing: 12) {
                            Image(systemName: "lock.fill").font(.largeTitle).foregroundStyle(Color.cerneala).frame(width: 76, height: 76).background(Color.portocaliu, in: .circle)
                            Text("Contul este închis").font(.title.bold()).accessibilityAddTraits(.isHeader)
                            Text(Abonare.motiv(s.abonare, anual: s.anual)).foregroundStyle(.secondary).multilineTextAlignment(.center)
                        }.frame(maxWidth: .infinity).listRowBackground(Color.clear)
                    }
                    if s.abonare == .deVerificat { Section { Button("Verifică din nou") { verifica() }.fontWeight(.semibold) } }
                    else {
                        Section {
                            Button { plateste(s.anual) } label: { Group { if lucreaza { ProgressView() } else { Text(text(s.anual)).font(.headline) } }.frame(maxWidth: .infinity, minHeight: 40) }.buttonStyle(.borderedProminent).listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                        }
                        Section { Button(text(!s.anual)) { plateste(!s.anual) }; Button("Am plătit, verifică din nou") { verifica() } }
                    }
                    Section {
                        if let e = depozit.evidenta { LinkExport("Exportă o copie a datelor", e, .copie(azi: depozit.azi)); NavigationLink("Șterge contul") { StergeTotView() } }
                        Button("Ieși din cont") { fa { try await depozit.pregatesteIesirea(); try depozit.stergeTot() } }
                    } footer: { Text("Datele tale sunt păstrate în siguranță. \(s.email)") }
                }.disabled(lucreaza)
            }
        }.modifier(Plata(eroare: $eroare))
    }
    private func text(_ a: Bool) -> String { "Plătește \(Abonare.pret(anual: a)) \(a ? "pe an" : "pe lună")" }
    private func plateste(_ a: Bool) { fa { try await depozit.deschidePlata(anual: a) } }
    private func verifica() { fa { try await depozit.cont.improspateaza(); if !depozit.cont.acces { throw EroareCont("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } } }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}

/// Contul, în Setări.
struct SectiuneCont: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var iesi = false
    @State private var abonament = false
    @State private var lucreaza = false
    @State private var eroare: String?
    var body: some View {
        if let s = depozit.cont.stare {
            Section("Contul tău") {
                Button { Task { await depozit.cont.sincronizeaza(depozit) } } label: {
                    VStack(alignment: .leading, spacing: 2) { Text(s.email).foregroundStyle(Color.primary); Text(starea).font(.footnote).foregroundStyle(.secondary).accessibilityIdentifier("stare-cont") }.frame(maxWidth: .infinity, alignment: .leading).contentShape(.rect)
                }
                if s.admin == true { NavigationLink("Administrare") { AdminView() } } else {
                    Button { abonament = true } label: { LabeledContent("Abonament", value: s.abonare == .activ ? "Activ până pe \(ziua(s.accesPana))" : s.abonare == .proba ? "Gratuit până \(candva(s.seTaxeaza ?? 0))" : "Gratuit, \(ramas(s.accesPana))") }.foregroundStyle(Color.primary)
                        // Pe rândul lui, nu pe secțiune: altfel s-ar deschide câte o fereastră pentru fiecare rând.
                        .sheet(isPresented: $abonament) { AbonamentContView() }
                }
                Link("Deschide în browser", destination: URL(string: "https://tincont.electrofield.ro/app/")!)
                Button("Ieși din cont") { iesi = true }.disabled(lucreaza)
                    .confirmationDialog("Ieși din cont?", isPresented: $iesi, titleVisibility: .visible) { Button("Ieși", role: .destructive) { iese() } }
                    message: { Text(depozit.cont.nesalvat ? "Ultimele modificări nu au ajuns încă în cont. Conectează-te la internet înainte, altfel nu te pot scoate." : "Datele se șterg de pe acest telefon și rămân în contul tău. Le găsești când intri din nou.") }
                    .alert("Nu ai ieșit din cont", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
            }
        }
    }
    private var starea: String {
        switch depozit.cont.sincron {
        case .salvat: depozit.cont.nesalvat ? "Se salvează în cont…" : "Toate datele sunt salvate în cont"
        case .seSalveaza: "Se salvează în cont…"
        case .faraInternet: "Fără internet. Se salvează când revine."
        case .conflict: "Alege ce variantă rămâne"
        case .faraAcces: "Contul este închis până la plată"
        case .oprit: "Nu s-a putut salva în cont. Apasă ca să încerci din nou."
        }
    }
    private func iese() {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do {
                try await depozit.pregatesteIesirea(); inchide(); try depozit.stergeTot()
            } catch { eroare = error.mesajCont }
        }
    }
}
