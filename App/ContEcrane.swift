import SwiftUI
import EvidentaCore

/// Intrarea în cont, cu Google, prin pagina ȚinCont. Fără parolă, deci nimeni nu își pierde datele pentru că a uitat-o.
struct Intrare: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.openURL) private var deschide
    @State private var lucreaza = false
    @State private var eroare: String?
    /// Codul de folosit după ce omul acceptă să șteargă de pe telefon datele altui cont.
    @State private var altCont: (cod: String, secret: String)?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Image("Logo").resizable().frame(width: 84, height: 84).clipShape(.rect(cornerRadius: 19)).overlay(RoundedRectangle(cornerRadius: 19).stroke(.white.opacity(0.4))).accessibilityHidden(true)
                Text("ȚinCont").font(.system(.largeTitle, weight: .heavy)).accessibilityAddTraits(.isHeader)
                Text("Îți ții singur evidența, iar aplicația îți spune ce ai de făcut.").font(.title3)
                Button { intra() } label: {
                    Group { if lucreaza { ProgressView().tint(Color.cobalt) } else { Text("Continuă cu Google").font(.headline) } }.frame(maxWidth: .infinity, minHeight: 54)
                }
                .foregroundStyle(Color.cerneala).background(.white, in: .rect(cornerRadius: 16)).disabled(lucreaza)
                Text("Se deschide pagina ȚinCont în browser. Intri acolo, apoi te întorci singur aici.")
                Text("Prima dată o încerci gratuit, fără card. Folosești același cont și aceleași date pe orice telefon și în browser, la tincont.electrofield.ro.")
                if depozit.evidenta != nil, depozit.cont.proprietar == nil { Text("Ce ai deja pe acest telefon rămâne și se salvează în contul tău.").fontWeight(.semibold) }
                HStack(spacing: 24) { Link("Confidențialitate", destination: Adrese.confidentialitate); Link("Termeni", destination: Adrese.termeni) }.underline().frame(minHeight: 44)
            }
            .frame(maxWidth: .infinity, alignment: .leading).padding(20).padding(.top, 40)
        }
        .foregroundStyle(.white).background(Color.cobalt.ignoresSafeArea())
        .onChange(of: depozit.intoarcere, initial: true) { _, u in if let u { depozit.intoarcere = nil; fa { try await primeste(u) } } }
        .alert("Nu ai intrat în cont", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
        .confirmationDialog("Intri cu alt cont?", isPresented: Binding(get: { altCont != nil }, set: { if !$0 { altCont = nil } }), titleVisibility: .visible, presenting: altCont) { x in
            Button("Șterge și continuă", role: .destructive) { fa { try depozit.cont.uita(); try depozit.stergeTot(); try await gata(x) } }
        } message: { _ in Text("Pe telefon sunt datele contului \(depozit.cont.proprietar ?? ""). Ca să nu se amestece, ele se șterg de pe acest telefon și rămân în contul lor. Ce nu apucase să se salveze în cont se pierde.") }
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
    private func intra() {
        #if DEBUG
        if IntrareBrowser.argument("-server") != nil { fa { if let u = try await IntrareBrowser.deProba() { try await primeste(u) } }; return }
        #endif
        deschide(IntrareBrowser.adresa())
    }
    private func primeste(_ u: URL) async throws {
        guard let x = IntrareBrowser.cod(din: u) else { throw EroareCont("Intrarea nu a pornit din această aplicație. Apasă din nou „Continuă cu Google”.") }
        if depozit.evidenta != nil, let e = Cont.email(dinCod: x.cod), !depozit.cont.esteAlLui(e) { altCont = x } else { try await gata(x) }
    }
    private func gata(_ x: (cod: String, secret: String)) async throws {
        try await depozit.cont.intra(cod: x.cod, secret: x.secret, dispozitiv: UIDevice.current.model, areEvidenta: depozit.evidenta != nil)
        IntrareBrowser.terminata()
        await depozit.cont.sincronizeaza(depozit)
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
    return m >= 2 * 1440 ? "încă \(m / 1440) zile" : m >= 120 ? "încă \(m / 60) ore" : "încă \(m) minute"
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
    @State private var eroare: String?

    var body: some View {
        NavigationStack {
            Form {
                if let s = depozit.cont.stare { if s.abonament { activ(s) } else { oferta(s) } }
            }
            .navigationTitle("Abonament").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } }
            .alert("Nu a mers", isPresented: Binding(get: { eroare != nil }, set: { if !$0 { eroare = nil } })) { Button("OK", role: .cancel) {} } message: { Text(eroare ?? "") }
            .confirmationDialog("Te retragi din contract?", isPresented: $retrage, titleVisibility: .visible) {
                Button("Retrage-mă", role: .destructive) { fa { try await depozit.cont.retrage() } }
            } message: { Text("Abonamentul se oprește acum și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.") }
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
        Section { RandSuma(titlu: "ȚinCont", suma: "Activ", detaliu: "Până pe \(ziua(s.accesPana))", tare: true) }
        footer: { Text(s.seOpreste ? "Abonamentul nu se mai reînnoiește. Până atunci ai acces la tot." : "Se reînnoiește singur. Îl oprești oricând.") }
        Section {
            Button("Gestionează abonamentul", systemImage: "creditcard") { fa { deschide(try await depozit.cont.adresaPortal()) } }
            Button("Retrage-te din contract", systemImage: "arrow.uturn.backward", role: .destructive) { retrage = true }
        } footer: { Text("Cardul, facturile și oprirea sunt pe pagina Stripe. Retragerea se poate în primele 14 zile, cu banii înapoi.") }.disabled(lucreaza)
    }
    @ViewBuilder private func oferta(_ s: StareCont) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                Text(depozit.cont.acces ? "Perioada gratuită: \(ramas(s.accesPana))" : "Perioada gratuită s-a încheiat").font(.title3.bold())
                ForEach(["Registrul, taxele și termenele, explicate pas cu pas", "Încasările vin singure din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont pe telefon și în browser"], id: \.self) { t in
                    Label { Text(t) } icon: { Image(systemName: "checkmark").foregroundStyle(Color.portocaliu) }
                }
            }.foregroundStyle(.white).padding(.vertical, 8).listRowBackground(Color.cobalt)
        }
        Section {
            plan("Un an", "249,99 lei", "20,83 lei pe lună, cu 109,89 lei mai puțin", true)
            plan("O lună", "29,99 lei", "Fără obligații", false)
        }
        Section {
            Button { fa { deschide(try await depozit.cont.adresaPlata(anual: anual)) } } label: {
                Group { if lucreaza { ProgressView() } else { Text("Continuă la plată").font(.headline) } }.frame(maxWidth: .infinity, minHeight: 40)
            }.buttonStyle(.borderedProminent).listRowInsets(EdgeInsets()).listRowBackground(Color.clear).disabled(lucreaza)
        } footer: { Text("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, datele rămân în cont: le vezi și le exporți, dar nu mai poți adăuga.") }
        Section { Button("Am plătit, verifică din nou") { fa { try await depozit.cont.improspateaza() } }.disabled(lucreaza) }
    }
    private func plan(_ t: String, _ pret: String, _ sub: String, _ a: Bool) -> some View {
        Button { anual = a } label: {
            HStack {
                Image(systemName: anual == a ? "largecircle.fill.circle" : "circle").foregroundStyle(Color.accentColor).font(.title3)
                RandSuma(titlu: t, suma: pret, detaliu: sub, tare: true)
            }.contentShape(.rect)
        }.buttonStyle(.plain).accessibilityAddTraits(anual == a ? .isSelected : [])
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
                Button { abonament = true } label: { LabeledContent("Abonament", value: s.abonament ? "Activ până pe \(ziua(s.accesPana))" : depozit.cont.acces ? "Gratuit, \(ramas(s.accesPana))" : "S-a încheiat") }.foregroundStyle(Color.primary)
                    // Pe rândul lui, nu pe secțiune: altfel s-ar deschide câte o fereastră pentru fiecare rând.
                    .sheet(isPresented: $abonament) { AbonamentContView() }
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
        case .faraAcces: "Doar citire, până alegi un abonament"
        case .oprit: "Nu s-a putut salva în cont. Apasă ca să încerci din nou."
        }
    }
    private func iese() {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do {
                await depozit.cont.sincronizeaza(depozit)
                if depozit.cont.nesalvat, depozit.cont.acces { throw EroareCont("Modificările nu au ajuns în cont. Verifică internetul și încearcă din nou.") }
                try await depozit.cont.iesi(); inchide(); try depozit.stergeTot()
            } catch { eroare = error.mesajCont }
        }
    }
}
