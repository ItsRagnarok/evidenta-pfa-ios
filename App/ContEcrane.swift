import SwiftUI
import AuthenticationServices
import EvidentaCore

/// Sus culoarea și ce e de spus, jos foaia cu ce e de făcut. Intrarea, cardul, pașii și contul închis arată la fel.
struct Usa<S: View, J: View>: View {
    private let fond: Color, sus: S, jos: J
    init(fond: Color = .cobalt, @ViewBuilder sus: () -> S, @ViewBuilder jos: () -> J) { self.fond = fond; self.sus = sus(); self.jos = jos() }
    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 14) { sus }.padding(.horizontal, 24).padding(.top, 16).padding(.bottom, 26).frame(maxWidth: .infinity, alignment: .leading).background(fond)
                VStack(alignment: .leading, spacing: 14) { jos }.padding(24).frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.card, in: UnevenRoundedRectangle(topLeadingRadius: 28, topTrailingRadius: 28))
                    .background(alignment: .top) { fond.frame(height: 60) }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .background { VStack(spacing: 0) { fond; Color.card }.ignoresSafeArea() }
    }
}
struct Marca: View {
    var body: some View {
        HStack(spacing: 12) { Image("Logo").resizable().frame(width: 40, height: 40).clipShape(.rect(cornerRadius: 10)).accessibilityHidden(true); Text("ȚinCont").font(.title3.weight(.heavy)).foregroundStyle(.white) }
    }
}
struct TitluUsa: View {
    let text: String
    var detaliu: String?
    init(_ text: String, _ detaliu: String? = nil) { self.text = text; self.detaliu = detaliu }
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(text).font(.system(.largeTitle, weight: .heavy)).tracking(-1).accessibilityAddTraits(.isHeader)
            if let detaliu { Text(detaliu) }
        }.fixedSize(horizontal: false, vertical: true)
    }
}
extension View {
    /// Câmpul cu contur de pe foile de intrare.
    func caseta(inalta: CGFloat = 54) -> some View { padding(.horizontal, 15).frame(minHeight: inalta).foregroundStyle(Color.scris).background(Color.card, in: .rect(cornerRadius: 14)).overlay { RoundedRectangle(cornerRadius: 14).strokeBorder(Color.linie, lineWidth: 1.5) } }
}

/// Intrarea în cont, cu un cod primit pe email sau cu Google. Fără parolă, deci nimeni nu își pierde datele pentru că a uitat-o.
struct Intrare: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.webAuthenticationSession) private var fereastra
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var email = ""
    @State private var cod = ""
    @State private var trimis = false
    @State private var google: String?

    var body: some View {
        Group {
            if let s = depozit.cont.strain { AltCont(strain: s) } else if trimis { verifica } else { alege }
        }
        .task { google = await depozit.cont.clientGoogle() }
        .onDisappear { depozit.deSpus = nil }
        .alerta("Nu ai intrat în cont", $eroare)
    }
    private var alege: some View {
        Usa {
            Marca(); TitluUsa("Îți ții singur evidența.").foregroundStyle(.white); Exemplu100()
        } jos: {
            if let m = depozit.deSpus { Label(m, systemImage: "info.circle").foregroundStyle(Color.atentie).padding(16).frame(maxWidth: .infinity, alignment: .leading).background(Color.atentiePal, in: .rect(cornerRadius: 16)) }
            if let google {
                ButonPlin("Continuă cu Google", "g.circle", fel: .contur, merge: lucreaza) { cuGoogle(google) }
                HStack(spacing: 14) { Linie(); Text("sau").font(.subheadline).foregroundStyle(Color.stins); Linie() }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("Emailul tău").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
                TextField("nume@exemplu.ro", text: $email).keyboardType(.emailAddress).textContentType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled().submitLabel(.go).onSubmit { if areEmail { fa { try await trimite() } } }
                    .caseta().accessibilityLabel("Emailul tău").accessibilityIdentifier("Emailul tău")
            }
            ButonPlin("Continuă cu emailul", merge: lucreaza) { fa { try await trimite() } }.disabled(!areEmail)
            Text("24 de ore gratuite. Fără parolă. Contul se face singur la prima intrare.").font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity).multilineTextAlignment(.center)
            if depozit.evidenta != nil, depozit.cont.proprietar == nil { Text("Ce ai deja pe acest telefon rămâne și se salvează în contul tău.").font(.subheadline.weight(.semibold)).foregroundStyle(Color.scris) }
            HStack(spacing: 24) { Link("Confidențialitate", destination: Adrese.confidentialitate); Link("Termeni", destination: Adrese.termeni) }.font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 44)
        }
    }
    private var verifica: some View {
        Usa {
            Marca(); TitluUsa("Aproape gata.").foregroundStyle(.white)
        } jos: {
            VStack(alignment: .leading, spacing: 6) {
                Text("Verifică emailul").font(.title.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                Text("Ți-am trimis un mesaj la \(Text(email.trimmingCharacters(in: .whitespaces)).bold()). Scrie aici codul din el.").foregroundStyle(Color.stins)
            }
            CasuteCod(cod: $cod) { intra() }
            ButonPlin("Intră", merge: lucreaza) { intra() }.disabled(cod.count != 6)
            Text("Nu îl vezi? Caută și în Spam. Codul e bun 10 minute.").font(.subheadline).foregroundStyle(Color.stins)
            HStack {
                Button("Trimite alt cod") { fa { try await trimite() } }.buttonStyle(StilButon(.text))
                Button("Schimbă adresa") { trimis = false; cod = "" }.buttonStyle(StilButon(.text))
            }.disabled(lucreaza)
        }
    }

    private var areEmail: Bool { email.contains("@") && email.split(separator: "@").last?.contains(".") == true }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { if !(error is CancellationError) { eroare = error.mesajCont } } }
    }
    private func trimite() async throws { try await depozit.cont.trimiteCod(email); cod = ""; trimis = true }
    private func intra() {
        fa {
            do { try await depozit.cont.intra(email: email, cod: cod, dispozitiv: UIDevice.current.model, areEvidenta: depozit.evidenta != nil) } catch { cod = ""; throw error }
            if depozit.cont.strain != nil { trimis = false; cod = "" }
            await depozit.cont.sincronizeaza(depozit)
        }
    }
    private func cuGoogle(_ client: String) {
        fa {
            guard let b = try await bilet(client) else { return }
            try await depozit.cont.intra(bilet: b, dispozitiv: UIDevice.current.model, areEvidenta: depozit.evidenta != nil)
            await depozit.cont.sincronizeaza(depozit)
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

/// Cum se împart 100 de lei la un PFA obișnuit. Cifrele ies din același calcul ca taxele din aplicație.
private struct Exemplu100: View {
    private static let brut = Bani.lei(160_401), chelt = Bani(3_136_520)
    var body: some View {
        let taxe = ReguliFiscale.pentru(2026).map { CalculTaxe.sistemReal(net: Self.brut - Self.chelt, reguli: $0).total } ?? .zero
        VStack(alignment: .leading, spacing: 10) {
            ImpartitPeLat(parte: 0.48) {
                parte(Self.brut - Self.chelt - taxe, "îți rămân", 26, .cerneala, .white)
                ImpartitPeLat(parte: 0.55) { parte(taxe, "taxe", 20, .portocaliu, .cerneala); parte(Self.chelt, "cheltuieli", 17, .pal, .cerneala) }
            }.clipShape(.rect(cornerRadius: 18))
            Text("Din 100 de lei încasați. Exemplu: un PFA la sistem real, cu \(Self.brut.lei) lei într-un an.").font(.footnote).foregroundStyle(.white)
        }
    }
    private func parte(_ b: Bani, _ t: String, _ m: CGFloat, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 1) { Spacer(minLength: 20); Text(b.ori(10_000, din: Self.brut.valoare).text).font(.system(size: m, weight: .heavy)).monospacedDigit(); Text(t).font(.footnote.weight(.bold)) }
            .lineLimit(1).minimumScaleFactor(0.6).padding(12).frame(maxWidth: .infinity, minHeight: 108, maxHeight: .infinity, alignment: .bottomLeading).foregroundStyle(c).background(fond).accessibilityElement(children: .combine)
    }
}

/// Codul de 6 cifre. E un singur câmp al sistemului, ca iOS să propună codul din mesaj; căsuțele doar îl arată.
private struct CasuteCod: View {
    @Binding var cod: String
    let gata: () -> Void
    @FocusState private var scrie: Bool
    var body: some View {
        TextField("", text: $cod).keyboardType(.numberPad).textContentType(.oneTimeCode).focused($scrie)
            .foregroundStyle(.clear).tint(.clear).frame(maxWidth: .infinity, minHeight: 64)
            .accessibilityLabel("Codul din email").accessibilityIdentifier("Codul din email")
            .background {
                HStack(spacing: 8) {
                    ForEach(0..<6, id: \.self) { i in
                        Text(cifra(i)).font(.title.weight(.heavy)).monospacedDigit().foregroundStyle(Color.scris).frame(maxWidth: .infinity, minHeight: 64)
                            .overlay { RoundedRectangle(cornerRadius: 14).strokeBorder(scrie && i == min(cod.count, 5) ? Color.accent : Color.linie, lineWidth: scrie && i == min(cod.count, 5) ? 2.5 : 1.5) }
                    }
                }.accessibilityHidden(true)
            }
            .contentShape(.rect).onTapGesture { scrie = true }.onAppear { scrie = true }
            .onChange(of: cod) { _, n in
                let c = String(n.filter { "0"..."9" ~= $0 }.prefix(6))
                if c != n { cod = c } else if c.count == 6 { gata() }
            }
    }
    private func cifra(_ i: Int) -> String { i < cod.count ? String(Array(cod)[i]) : "" }
}

/// S-a intrat într-un cont, dar registrul de pe telefon e din altul. Nimic nu se mută și nu se șterge până nu alege omul.
private struct AltCont: View {
    let strain: Cont.Strain
    @Environment(\.depozit) private var depozit
    @State private var sterge = false
    @State private var eroare: String?
    var body: some View {
        Usa {
            Marca(); TitluUsa("O secundă.").foregroundStyle(.white)
        } jos: {
            Text(strain.refacut ? "Contul acesta e nou" : "Intri în contul acesta?").font(.title.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
            HStack(spacing: 14) { Initiala(nume: strain.email, latura: 46); Text(strain.email).adresa().fontWeight(.semibold).foregroundStyle(Color.scris) }.padding(16).frame(maxWidth: .infinity, alignment: .leading).background(Color.card2, in: .rect(cornerRadius: 18))
            Text(strain.refacut ? "Adresa e aceeași, dar contul a fost șters și făcut din nou. Registrul de pe telefon, cu \(numar), e din contul vechi. Tu alegi ce se întâmplă cu el."
                 : "Pe telefon e registrul contului \(strain.proprietar). Ca să nu se amestece, se șterge de pe telefonul acesta și rămâne în contul lui." + (nesalvat ? " Pe telefon ai însă schimbări care nu au ajuns în cont. Ele se pierd." : "")).foregroundStyle(Color.stins)
            if strain.refacut { ButonPlin("Pune registrul în contul acesta") { fa { try depozit.cont.continuaIntrarea(goleste: nil) } } }
            if ultimaCopie, let e = depozit.evidenta {
                LinkExport("Exportă întâi o copie", e, .copie(azi: depozit.azi)).buttonStyle(StilButon(.text))
                Text("Copia are registrul și setările, fără documentele atașate.").font(.footnote).foregroundStyle(Color.stins)
            }
            ButonPlin("Șterge de pe telefon și intră", fel: strain.refacut ? .contur : .plin) { sterge = true }
            ButonPlin("Nu, intru cu altă adresă", fel: .contur) { Task { await depozit.cont.renuntaLaIntrare() } }
        }
        .confirmationDialog("Ștergi registrul de pe telefon?", isPresented: $sterge, titleVisibility: .visible) {
            Button("Șterge și continuă", role: .destructive) { fa { try depozit.cont.continuaIntrarea { try depozit.stergeTot() } } }
        } message: { Text(intrebarea) }
        .alerta("Nu ai intrat în cont", $eroare)
    }
    private var numar: String { numarat(depozit.evidenta?.registru.operatiuni.count ?? 0, "o operațiune", "operațiuni") }
    private var nesalvat: Bool { depozit.cont.ramasNesalvat }
    /// Ce e pe telefon nu mai e, tot, în alt loc.
    private var ultimaCopie: Bool { strain.refacut || nesalvat }
    private var intrebarea: String {
        strain.refacut ? "Contul vechi nu mai există, deci pe telefon e ultima copie. Se șterg definitiv: \(numar), cu documentele lor."
            : nesalvat ? "Pe telefon ai schimbări care nu au ajuns în cont. Ele se șterg definitiv. Restul rămâne în contul \(strain.proprietar)."
            : "Se șterg doar de pe telefonul acesta: \(numar), cu documentele lor. Rămân în contul \(strain.proprietar)."
    }
    private func fa(_ f: () throws -> Void) { do { try f(); Task { await depozit.cont.sincronizeaza(depozit) } } catch { eroare = error.mesajCont } }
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
    @Environment(\.depozit) private var depozit
    @State private var eroare: String?
    func body(content: Content) -> some View {
        content
            .alert("Ai două variante ale evidenței", isPresented: .constant(depozit.cont.conflict != nil), presenting: depozit.cont.conflict) { _ in
                Button("Păstrează de pe telefon") { alege(true) }
                Button("Ia din cont") { alege(false) }
            } message: { x in Text("Pe telefon: \(descrie(depozit.evidenta)).\nÎn cont: \(descrie(x)).\n\nRămâne una singură. Dacă ai adăugat ceva doar în cealaltă, adaugi din nou după aceea." + (depozit.cont.textPierdute(depozit).map { "\n\n" + $0 } ?? "")) }
            .alertaEroare($eroare)
    }
    private func alege(_ t: Bool) { Task { do { try await depozit.cont.alege(depozit, dePeTelefon: t) } catch { eroare = error.mesajCont } } }
    private func descrie(_ e: Evidenta?) -> String {
        let o = e?.registru.operatiuni ?? []
        return numarat(o.count, "o operațiune", "operațiuni") + (o.map(\.data).max().map { ", ultima din \($0.text)" } ?? "")
    }
}

func ramas(_ pana: Int64) -> String {
    let m = max(0, pana - Int64(Date().timeIntervalSince1970)) / 60
    return "încă " + (m >= 2 * 1440 ? zile(Int((m + 720) / 1440)) : m >= 120 ? numarat(Int(m / 60), "o oră", "ore") : numarat(Int(m), "un minut", "minute"))
}
func ziua(_ s: Int64) -> String { Zi(Date(timeIntervalSince1970: TimeInterval(s))).text }

/// Abonamentul contului, ca foaie deschisă din anunțuri.
struct AbonamentFoaie: View {
    @Environment(\.dismiss) private var inchide
    var body: some View { NavigationStack { AbonamentContView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } } } }
}
/// Abonamentul contului, plătit pe pagina Stripe: același pe toate dispozitivele.
struct AbonamentContView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.openURL) private var deschide
    @Environment(\.scenePhase) private var faza
    @State private var anual = true
    @State private var lucreaza = false
    @State private var retrage = false
    @State private var opreste = false
    @State private var eroare: String?
    @State private var plati: PlatiCont?
    @State private var platiPicate = false

    var body: some View {
        List {
            if let s = depozit.cont.stare { switch s.abonare { case .activ: activ(s); case .proba: proba(s); default: oferta(s) } }
        }
        .fondulListei().navigationTitle("Abonament").navigationBarTitleDisplayMode(.inline)
        .alerta("Nu a mers", $eroare)
        .confirmationDialog("Te retragi din contract?", isPresented: $retrage, titleVisibility: .visible) {
            Button("Retrage-mă", role: .destructive) { fa { try await depozit.cont.retrage() } }
        } message: { Text("Abonamentul se oprește acum, contul se închide și primești banii înapoi pe cardul cu care ai plătit. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.") }
        // La întoarcerea din pagina de plată.
        .onChange(of: faza) { _, f in if f == .active { Task { try? await depozit.cont.improspateaza() } } }
        .task { await iaPlatile() }
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
    private func iaPlatile() async {
        guard let s = depozit.cont.stare, s.admin != true, s.abonare == .activ || s.abonare == .proba, !depozit.cont.previzualizare else { return }
        platiPicate = false
        do { plati = try await depozit.cont.plati() } catch { platiPicate = true }
    }
    private func portal() { fa { deschide(try await depozit.cont.adresaPortal()) } }

    private func sus(_ titlu: String, _ mare: String, _ jos: String, _ suma: String?) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                Text(titlu).font(.headline)
                Text(mare).font(.title.weight(.heavy)).fixedSize(horizontal: false, vertical: true)
                HStack(alignment: .firstTextBaseline) { Text(jos).font(.subheadline); Spacer(minLength: 8); if let suma { Text(suma).font(.title3.weight(.heavy)).monospacedDigit() } }.padding(.top, 8)
            }.foregroundStyle(.white).padding(.vertical, 10).accessibilityElement(children: .combine)
        }.listRowBackground(Color.cobalt)
    }
    @ViewBuilder private func activ(_ s: StareCont) -> some View {
        sus("Abonament \(s.anual ? "anual" : "lunar"), \(s.seOpreste ? "oprit" : "activ")", "până pe \(ziua(s.accesPana))", s.seOpreste ? "Nu se mai reînnoiește. Până atunci ai acces la tot." : "Se reînnoiește singur", Abonare.pret(anual: s.anual))
        cardul
        platile("Nicio plată încă.")
        Section {
            if s.seOpreste { ButonPlin("Repornește reînnoirea", "arrow.clockwise", merge: lucreaza) { fa { try await depozit.cont.opreste(false) } }.listRowInsets(EdgeInsets()) }
            else {
                Button { opreste = true } label: { Label("Oprește reînnoirea", systemImage: "pause.circle").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur)).listRowInsets(EdgeInsets()).disabled(lucreaza)
                    .confirmationDialog("Oprești reînnoirea?", isPresented: $opreste, titleVisibility: .visible) { Button("Oprește", role: .destructive) { fa { try await depozit.cont.opreste(true) } } }
                    message: { Text("Nu se mai ia niciun ban. Folosești aplicația până pe \(ziua(s.accesPana)), iar datele rămân în cont.") }
            }
            Button("Retrage-te din contract", systemImage: "arrow.uturn.backward") { retrage = true }.buttonStyle(StilButon(.text)).disabled(lucreaza)
        } footer: { Text("În primele 14 zile te poți retrage și primești toți banii înapoi.") }.listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
    private var cardul: some View {
        Section { Button { portal() } label: { Rand(plati?.card.isEmpty == false ? plati!.card : "Cardul și facturile", "Se schimbă pe pagina Stripe", simbol: "creditcard", sageata: true) }.buttonStyle(.plain).disabled(lucreaza).accessibilityIdentifier("cardul") }.listRowBackground(Color.card)
    }
    private func platile(_ gol: String) -> some View {
        Section("Plățile tale") {
            if let p = plati {
                if p.plati.isEmpty { Text(gol).foregroundStyle(Color.stins) }
                ForEach(Array(p.plati.enumerated()), id: \.offset) { _, y in
                    if let h = y.chitanta, let u = URL(string: h) { Link(destination: u) { Rand(y.data, y.ce + ", vezi chitanța", simbol: "doc.richtext", suma: y.suma) } }
                    else { Rand(y.data, y.ce, simbol: "checkmark", nuanta: .neutru, suma: y.suma) }
                }
            } else if platiPicate { Button("Plățile nu au venit. Încearcă din nou") { Task { await iaPlatile() } } }
            else if depozit.cont.previzualizare { Text(gol).foregroundStyle(Color.stins) }
            else { ProgressView().frame(maxWidth: .infinity) }
        }.listRowBackground(Color.card)
    }
    @ViewBuilder private func proba(_ s: StareCont) -> some View {
        let cand = candva(s.seTaxeaza ?? 0)
        sus(s.seOpreste ? "Abonament oprit" : "Cele 24 de ore gratuite", "gratuit până \(cand)", s.seOpreste ? "Nu se ia niciun ban, iar contul se închide atunci." : "După aceea se plătesc \(Abonare.pret(anual: s.anual)) pentru \(s.anual ? "un an" : "o lună").", nil)
        cardul
        platile("Încă nu ai plătit nimic.")
        Section {
            if s.seOpreste { ButonPlin("Continuă cu abonamentul", merge: lucreaza) { fa { try await depozit.cont.opreste(false) } }.listRowInsets(EdgeInsets()) }
            else {
                Button { opreste = true } label: { Label("Oprește, nu vreau să plătesc", systemImage: "pause.circle").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur)).listRowInsets(EdgeInsets()).disabled(lucreaza).accessibilityLabel("Oprește, nu vreau să plătesc")
                    .confirmationDialog("Oprești abonamentul?", isPresented: $opreste, titleVisibility: .visible) { Button("Oprește", role: .destructive) { fa { try await depozit.cont.opreste(true) } } }
                    message: { Text("Nu se ia niciun ban. Folosești aplicația până \(cand), iar datele rămân în cont.") }
            }
        } footer: { if !s.seOpreste { Text("Dacă oprești acum, nu se ia niciun ban. Folosești aplicația până la sfârșitul celor 24 de ore, iar datele rămân în cont.") } }.listRowBackground(Color.clear)
    }
    @ViewBuilder private func oferta(_ s: StareCont) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                Text("Perioada gratuită: \(ramas(s.accesPana))").font(.title3.bold())
                ForEach(["Registrul, taxele și termenele, explicate pas cu pas", "Facturi cu seriile și sigla ta, plus cele din Oblio", "Extrasul bancar, pus pe categorii", "Bonuri și facturi citite automat", "Același cont pe telefon și în browser"], id: \.self) { t in
                    Label { Text(t) } icon: { Image(systemName: "checkmark").foregroundStyle(Color.portocaliu) }
                }
            }.foregroundStyle(.white).padding(.vertical, 8)
        }.listRowBackground(Color.cobalt)
        Section { Planuri(anual: $anual).listRowInsets(EdgeInsets(top: 5, leading: 0, bottom: 5, trailing: 0)) }.listRowBackground(Color.clear).listRowSeparator(.hidden)
        Section {
            ButonPlin("Continuă la plată", merge: lucreaza) { fa { try await depozit.deschidePlata(anual: anual) } }.listRowInsets(EdgeInsets())
            Button("Am plătit, verifică din nou") { fa { try await depozit.cont.improspateaza() } }.buttonStyle(StilButon(.text)).disabled(lucreaza)
        } footer: { Text("Plata se face pe pagina Stripe, în siguranță. Se reînnoiește singur și îl oprești oricând. Dacă nu continui, contul se închide la sfârșitul perioadei gratuite, iar datele rămân păstrate.") }.listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}

private struct Planuri: View {
    @Binding var anual: Bool
    var body: some View {
        plan("Un an", Abonare.anDetaliu, true)
        plan("O lună", "Fără obligații", false)
    }
    private func plan(_ t: String, _ sub: String, _ a: Bool) -> some View {
        Optiune(titlu: t, detaliu: sub, suma: Abonare.pret(anual: a), ales: anual == a) { anual = a }.accessibilityIdentifier(a ? "plan-an" : "plan-luna")
    }
}
/// O alegere dintr-o listă: cerc pentru una singură, pătrat când pot fi mai multe.
struct Optiune: View {
    let titlu: String, detaliu: String
    var suma: String?
    var multe = false
    let ales: Bool, actiune: () -> Void
    var body: some View {
        Button(action: actiune) {
            HStack(spacing: 14) {
                Image(systemName: multe ? (ales ? "checkmark.square.fill" : "square") : ales ? "largecircle.fill.circle" : "circle").font(.title2).foregroundStyle(ales ? Color.accent : Color.stins)
                VStack(alignment: .leading, spacing: 2) { Text(titlu).font(.body.weight(.bold)).foregroundStyle(Color.scris); Text(detaliu).font(.subheadline).foregroundStyle(Color.stins) }.multilineTextAlignment(.leading)
                Spacer(minLength: 6)
                if let suma { Text(suma).font(.headline.weight(.heavy)).monospacedDigit().foregroundStyle(Color.scris).lineLimit(1).layoutPriority(1) }
            }
            .padding(16).frame(minHeight: 72).background(Color.card, in: .rect(cornerRadius: 18))
            .overlay { RoundedRectangle(cornerRadius: 18).strokeBorder(ales ? Color.accent : Color.linie, lineWidth: ales ? 2.5 : 1.5) }
            .contentShape(.rect).accessibilityElement(children: .combine)
        }.buttonStyle(.plain).accessibilityAddTraits(ales ? .isSelected : [])
    }
}

func candva(_ s: Int64) -> String {
    let d = Date(timeIntervalSince1970: TimeInterval(s)), c = Calendar.current.dateComponents([.hour, .minute], from: d)
    return Abonare.candva(Zi(d), ora: c.hour ?? 0, minut: c.minute ?? 0, azi: Zi(Date()))
}
extension Depozit {
    /// Se poate ieși fără să se piardă nimic? Dacă nu, întreabă `IesireCuPierdere`.
    /// Când telefonul fusese deja scos din cont, ecranul se schimbă singur, deci motivul se spune acolo.
    func pregatesteIesirea() async throws -> Bool {
        do { return try await cont.pregatesteIesirea(self) } catch { if !cont.conectat { deSpus = error.mesajCont }; throw error }
    }
    /// Golește telefonul, apoi uită contul. În ordinea asta, registrul nu rămâne niciodată fără stăpân.
    func iesiDinCont() async throws { try await cont.iesi { try stergeTot() } }
}

/// Pe telefon e ceva ce contul închis nu mai primește. Ieșirea îl șterge, deci se spune pe față și se oferă întâi copia.
struct IesireCuPierdere: View {
    let iesi: () -> Void
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Pe telefon ai schimbări care nu au ajuns în cont").font(.title2.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                        Text("Contul nu are abonament, deci nu le mai primește. Dacă ieși acum, se șterg definitiv de pe telefon.").foregroundStyle(Color.stins)
                    }.padding(.vertical, 4)
                }.listRowBackground(Color.clear)
                if let e = depozit.evidenta {
                    Section { LinkExport("Exportă întâi o copie", e, .copie(azi: depozit.azi)) } footer: { Text("Copia are registrul și setările, cu \(numarat(e.registru.operatiuni.count, "o operațiune", "operațiuni")). Documentele atașate nu intră în ea.") }.listRowBackground(Color.card)
                }
            }
            .fondulListei().navigationTitle("Ieși din cont?").navigationBarTitleDisplayMode(.inline)
            .baraJos {
                ButonPlin("Rămân", fel: .contur) { inchide() }
                ButonPlin("Ieși și șterge", fel: .rosu) { inchide(); iesi() }
            }
        }.presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
    }
}

/// Ce au în comun ecranele de plată: o cerere odată, mesajul de eroare și starea citită la întoarcerea din browser.
private struct Plata: ViewModifier {
    @Environment(\.depozit) private var depozit
    @Environment(\.scenePhase) private var faza
    @Binding var eroare: String?
    func body(content: Content) -> some View {
        content
            .alerta("Nu a mers", $eroare)
            .onChange(of: faza) { _, f in if f == .active { Task { try? await depozit.cont.improspateaza() } } }
    }
}

/// Contul nou alege abonamentul și pune cardul. Azi plătește 0 lei, iar după 24 de ore se ia suma aleasă.
struct CardIntai: View {
    @Environment(\.depozit) private var depozit
    @State private var anual = true
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var pierde = false
    var body: some View {
        Usa {
            TitluUsa("Azi plătești 0 lei.").foregroundStyle(.white)
            pas(.white, "Azi", "Folosești tot, 24 de ore", "0 lei")
            pas(.portocaliu, Abonare.mare(candva(Int64(Date().timeIntervalSince1970) + 86_400)), "Se ia abonamentul, dacă nu oprești", Abonare.pret(anual: anual))
            pas(.pal, "În 14 zile de la plată", "Te poți retrage, cu banii înapoi", nil)
        } jos: {
            Text("Ce urmează după?").font(.title.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
            Planuri(anual: $anual)
            ButonPlin("Începe gratuit", merge: lucreaza) { fa { try await depozit.deschidePlata(anual: anual) } }
            Label("Cardul se pune pe pagina Stripe. Noi nu îl vedem. Dacă oprești din aplicație înainte, nu plătești nimic.", systemImage: "lock").font(.footnote).foregroundStyle(Color.stins)
            Button("Am pus cardul, verifică din nou") { fa { try await depozit.cont.improspateaza(); if !depozit.cont.acces { throw EroareCont("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } } }.buttonStyle(StilButon(.text))
            if let e = depozit.evidenta { LinkExport("Exportă o copie a datelor", e, .copie(azi: depozit.azi)).buttonStyle(StilButon(.text)) }
            HStack { Link("Termeni", destination: Adrese.termeni).buttonStyle(StilButon(.text)); Button("Ieși din cont") { fa { if try await depozit.pregatesteIesirea() { try await depozit.iesiDinCont() } else { pierde = true } } }.buttonStyle(StilButon(.text)) }
            Text(depozit.cont.stare?.email ?? "").font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity)
        }.disabled(lucreaza).modifier(Plata(eroare: $eroare))
        .sheet(isPresented: $pierde) { IesireCuPierdere { fa { try await depozit.iesiDinCont() } } }
    }
    private func pas(_ c: Color, _ t: String, _ s: String, _ lei: String?) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 14) {
            Circle().fill(c).frame(width: 14, height: 14).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 1) { Text(t).fontWeight(.bold); Text(s).font(.subheadline) }
            Spacer(minLength: 8); if let lei { Text(lei).font(.title3.weight(.heavy)).monospacedDigit() }
        }.foregroundStyle(.white).accessibilityElement(children: .combine)
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}

/// Contul închis: datele rămân, se pot exporta, iar plata îl redeschide.
struct ContInchis: View {
    @Environment(\.depozit) private var depozit
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var sterge = false
    @State private var pierde = false
    var body: some View {
        if let s = depozit.cont.stare {
            Usa(fond: .portocaliu) {
                Image(systemName: "lock").font(.system(size: 42, weight: .semibold)).accessibilityHidden(true).padding(.top, 20)
                TitluUsa("Contul este închis", Abonare.motiv(s.abonare, anual: s.anual) + " Datele tale sunt toate aici.").foregroundStyle(Color.cerneala)
            } jos: {
                if s.abonare == .deVerificat { ButonPlin("Verifică din nou", "arrow.clockwise", merge: lucreaza) { verifica() } }
                else {
                    ButonPlin(text(s.anual), merge: lucreaza) { plateste(s.anual) }
                    ButonPlin(text(!s.anual), fel: .contur) { plateste(!s.anual) }
                    legatura("Am plătit, verifică din nou", "arrow.clockwise") { verifica() }
                }
                Spacer(minLength: 60)
                if let e = depozit.evidenta {
                    LinkExport("Exportă o copie a datelor", e, .copie(azi: depozit.azi)).buttonStyle(StilButon(.text))
                    legatura("Șterge contul", "trash") { sterge = true }
                }
                legatura("Ieși din cont", "rectangle.portrait.and.arrow.right") { fa { if try await depozit.pregatesteIesirea() { try await depozit.iesiDinCont() } else { pierde = true } } }
                Text(s.email).adresa().font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity)
            }
            .disabled(lucreaza).modifier(Plata(eroare: $eroare))
            .sheet(isPresented: $sterge) { NavigationStack { StergeTotView() } }
            .background { Color.clear.sheet(isPresented: $pierde) { IesireCuPierdere { fa { try await depozit.iesiDinCont() } } } }
        }
    }
    private func legatura(_ t: String, _ s: String, _ f: @escaping () -> Void) -> some View { Button(t, systemImage: s, action: f).buttonStyle(StilButon(.text)) }
    private func text(_ a: Bool) -> String { "Plătește \(Abonare.pret(anual: a)) \(a ? "pe an" : "pe lună")" }
    private func plateste(_ a: Bool) { fa { try await depozit.deschidePlata(anual: a) } }
    private func verifica() { fa { try await depozit.cont.improspateaza(); if !depozit.cont.acces { throw EroareCont("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } } }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}

/// Contul, la sfârșitul setărilor: ce e salvat, ieșirea și ștergerea.
struct SectiuneCont: View {
    let inchideFoaia: () -> Void
    @Environment(\.depozit) private var depozit
    @State private var iesi = false
    @State private var pierde = false
    @State private var lucreaza = false
    @State private var eroare: String?
    var body: some View {
        Section {
            if let s = depozit.cont.stare {
                Button { Task { await depozit.cont.sincronizeaza(depozit) } } label: {
                    VStack(alignment: .leading, spacing: 2) { Text(s.email).adresa().font(.body.weight(.semibold)).foregroundStyle(Color.scris); Text(starea).font(.subheadline).foregroundStyle(Color.stins).accessibilityIdentifier("stare-cont") }.frame(maxWidth: .infinity, alignment: .leading).contentShape(.rect)
                }
                Link(destination: URL(string: "https://tincont.electrofield.ro/app/")!) { Rand("Deschide în browser", "Același cont, pe calculator", simbol: "globe", nuanta: .neutru, sageata: true) }
                Button { iesi = true } label: { Rand("Ieși din cont", "Datele rămân în cont", simbol: "rectangle.portrait.and.arrow.right", nuanta: .neutru, sageata: true) }.buttonStyle(.plain).disabled(lucreaza).accessibilityIdentifier("Ieși din cont")
                    .confirmationDialog("Ieși din cont?", isPresented: $iesi, titleVisibility: .visible) { Button("Ieși", role: .destructive) { iese() } }
                    message: { Text(depozit.cont.nesalvat ? "Pe telefon ai schimbări care nu au ajuns în cont. Încercăm întâi să le trimitem. " + (depozit.cont.acces ? "Fără internet nu te putem scoate." : "Dacă nu se poate, te întrebăm înainte să se șteargă ceva.") : "Datele se șterg de pe acest telefon și rămân în contul tău. Le găsești când intri din nou.") }
                    .alerta("Nu ai ieșit din cont", $eroare)
                    .background { Color.clear.sheet(isPresented: $pierde) { IesireCuPierdere { inchideFoaia(); iesire { try await depozit.iesiDinCont() } } } }
            }
            NavigationLink { StergeTotView() } label: { Rand(depozit.cont.stare == nil ? "Șterge toate datele" : "Șterge contul", simbol: "trash", nuanta: .neutru, rosu: true) }.accessibilityIdentifier("sterge-tot")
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
    private func iese() { iesire { if try await depozit.pregatesteIesirea() { inchideFoaia(); try await depozit.iesiDinCont() } else { pierde = true } } }
    private func iesire(_ f: @escaping @MainActor () async throws -> Void) {
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}
