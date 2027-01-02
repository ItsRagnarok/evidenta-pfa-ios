import SwiftUI
import StoreKit
import QuickLook
import EvidentaCore

/// Sus culoarea și ce e de spus, jos foaia cu ce e de făcut. Intrarea, pașii, abonamentul și contul închis arată la fel.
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

/// Intrarea în cont, cu un cod primit pe email. Fără parolă, deci nimeni nu își pierde datele pentru că a uitat-o.
struct Intrare: View {
    @Environment(\.depozit) private var depozit
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var email = ""
    @State private var cod = ""
    @State private var trimis = false
    @State private var exemplu = false

    var body: some View {
        Group {
            if let s = depozit.cont.strain { AltCont(strain: s) } else if trimis { verifica } else { alege }
        }
        .onDisappear { depozit.deSpus = nil }
        .alerta("Nu ai intrat în cont", $eroare)
        .fullScreenCover(isPresented: $exemplu) { VeziExemplu() }
    }
    private var alege: some View {
        Usa {
            Marca(); TitluUsa("Îți ții singur evidența.").foregroundStyle(.white); Exemplu100()
        } jos: {
            if let m = depozit.deSpus { Label(m, systemImage: "info.circle").foregroundStyle(Color.atentie).padding(16).frame(maxWidth: .infinity, alignment: .leading).background(Color.atentiePal, in: .rect(cornerRadius: 16)) }
            VStack(alignment: .leading, spacing: 6) {
                Text("Emailul tău").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
                TextField("nume@exemplu.ro", text: $email).keyboardType(.emailAddress).textContentType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled().submitLabel(.go).onSubmit { if areEmail { fa { try await trimite() } } }
                    .caseta().accessibilityLabel("Emailul tău").accessibilityIdentifier("Emailul tău")
            }
            ButonPlin("Continuă cu emailul", merge: lucreaza) { fa { try await trimite() } }.disabled(!areEmail)
            Text("Fără parolă. Contul se face singur la prima intrare, iar registrul și documentele se salvează criptat în el. Continuând, accepți Termenii.").font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity).multilineTextAlignment(.center)
            if depozit.evidenta != nil, depozit.cont.proprietar == nil { Text("Ce ai deja pe acest telefon rămâne și se salvează în contul tău.").font(.subheadline.weight(.semibold)).foregroundStyle(Color.scris) }
            Button("Vezi cu date de exemplu") { exemplu = true }.buttonStyle(StilButon(.text))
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
    static let ajutor = URL(string: "https://tincont.electrofield.ro/ajutor")!
    static let licentaApple = URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/")!
    static let email = "contact-tincont@electrofield.ro"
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
/// Abonamentul contului, același pe toate dispozitivele. Cel din App Store se schimbă la Apple; cel făcut în altă parte se poate opri de aici.
struct AbonamentContView: View {
    @Environment(\.depozit) private var depozit
    @State private var lucreaza = false
    @State private var retrage = false
    @State private var opreste = false
    @State private var laApple = false
    @State private var cumparare: StoreKit.Transaction.ID?
    @State private var baniInapoi = false
    @State private var eroare: String?

    var body: some View {
        List {
            if let s = depozit.cont.stare {
                switch s.abonare {
                case .activ: activ(s)
                case .proba: proba(s)
                default: if s.picataLaApple { plataPicata(s) } else { oferta(s) }
                }
            }
        }
        .fondulListei().navigationTitle("Abonament").navigationBarTitleDisplayMode(.inline)
        .alerta("Nu a mers", $eroare)
        .modifier(AbonamenteApple(deschis: $laApple))
        .refundRequestSheet(for: cumparare ?? 0, isPresented: $baniInapoi) { _ in Task { try? await depozit.cont.improspateaza() } }
        .confirmationDialog("Te retragi din contract?", isPresented: $retrage, titleVisibility: .visible) {
            Button("Retrage-mă", role: .destructive) { fa { try await depozit.cont.retrage() } }
        } message: { Text("Abonamentul se oprește acum, contul se închide și primești banii înapoi. Se poate în primele 14 zile. Datele rămân în cont și le poți descărca.") }
        .task(id: depozit.cont.stare?.dinApple) { cumparare = depozit.cont.stare?.dinApple == true ? await Abonament.ceaDeAcum() : nil }
    }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }

    private func sus(_ titlu: String, _ mare: String, _ jos: String) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 6) {
                Text(titlu).font(.headline)
                Text(mare).font(.title.weight(.heavy)).fixedSize(horizontal: false, vertical: true)
                Text(jos).font(.subheadline).padding(.top, 8)
            }.foregroundStyle(.white).padding(.vertical, 10).accessibilityElement(children: .combine)
        }.listRowBackground(Color.cobalt)
    }
    @ViewBuilder private func activ(_ s: StareCont) -> some View {
        sus("Abonament \(s.anual ? "anual" : "lunar"), \(s.seOpreste ? "oprit" : "activ")", "până pe \(ziua(s.platitPana))", s.seOpreste ? "Nu se mai reînnoiește. Până atunci ai acces la tot." : "Se reînnoiește singur")
        if s.dinApple { deLaApple(s) } else {
            Section {
                if !s.seOpreste { oprirea("Oprește reînnoirea", "Nu se mai ia niciun ban. Folosești aplicația până pe \(ziua(s.accesPana)), iar datele rămân în cont.") }
                Button("Retrage-te din contract", systemImage: "arrow.uturn.backward") { retrage = true }.buttonStyle(StilButon(.text)).disabled(lucreaza)
            } footer: { Text("În primele 14 zile te poți retrage și primești toți banii înapoi.") }.listRowBackground(Color.clear).listRowSeparator(.hidden)
        }
    }
    @ViewBuilder private func proba(_ s: StareCont) -> some View {
        let cand = candva(s.seTaxeaza ?? 0)
        sus(s.seOpreste ? "Abonament oprit" : "Perioada gratuită", "gratuit până \(cand)", s.seOpreste ? "Nu se ia niciun ban, iar contul se închide atunci." : "După aceea se plătește abonamentul pe \(s.anual ? "un an" : "o lună").")
        if s.dinApple { deLaApple(s) } else if !s.seOpreste {
            Section { oprirea("Oprește, nu vreau să plătesc", "Nu se ia niciun ban. Folosești aplicația până \(cand), iar datele rămân în cont.") }.listRowBackground(Color.clear)
        }
    }
    private func deLaApple(_ s: StareCont) -> some View {
        Section {
            Button { laApple = true } label: { Rand(s.seOpreste ? "Repornește abonamentul" : "Schimbă sau oprește abonamentul", "În Abonamente, la Apple", simbol: "creditcard", sageata: true) }.buttonStyle(.plain).accessibilityIdentifier("abonamente-apple")
            if cumparare != nil, s.abonare == .activ { Button { baniInapoi = true } label: { Rand("Cere banii înapoi", "Cererea o rezolvă Apple", simbol: "arrow.uturn.backward", nuanta: .neutru, sageata: true) }.buttonStyle(.plain) }
        } footer: { Text("Plata, reînnoirea și banii înapoi sunt la Apple.") }.listRowBackground(Color.card)
    }
    private func oprirea(_ titlu: String, _ urmare: String) -> some View {
        Button { opreste = true } label: { Label(titlu, systemImage: "pause.circle").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur)).listRowInsets(EdgeInsets()).disabled(lucreaza).accessibilityLabel(titlu)
            .confirmationDialog("Oprești reînnoirea?", isPresented: $opreste, titleVisibility: .visible) { Button("Oprește", role: .destructive) { fa { try await depozit.cont.opresteReinnoirea() } } } message: { Text(urmare) }
    }
    /// Zile date de noi peste o plată picată la Apple: cât Apple mai încearcă, nu se cumpără încă o dată.
    private func plataPicata(_ s: StareCont) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 4) { Text("Plata din App Store nu a trecut").fontWeight(.bold); Text("Apple mai încearcă. Verifică acolo cardul sau oprește abonamentul.") }.foregroundStyle(Color.atentie).padding(.vertical, 4).accessibilityElement(children: .combine)
            Button("Repară plata la Apple", systemImage: "creditcard") { laApple = true }.fontWeight(.semibold).accessibilityIdentifier("repara-apple")
        } footer: { if s.abonare == .gratuit { Text("Ai acces gratuit, \(ramas(s.accesPana)).") } }.listRowBackground(Color.atentiePal)
    }
    @ViewBuilder private func oferta(_ s: StareCont) -> some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                if s.abonare == .gratuit { Text("Perioada gratuită: \(ramas(s.accesPana))").font(.title3.bold()).foregroundStyle(.white) }
                CeCuprinde()
            }.padding(.vertical, 8)
        }.listRowBackground(Color.cobalt)
        Section { Cumparare().listRowInsets(EdgeInsets()) }.listRowBackground(Color.clear)
    }
}
/// Foaia Apple unde abonamentul se schimbă, se oprește sau își repară plata. La închidere, starea se cere din nou de la Apple; schimbarea poate ajunge la ei cu o clipă întârziere, deci mai întrebăm o dată.
struct AbonamenteApple: ViewModifier {
    @Binding var deschis: Bool
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    func body(content: Content) -> some View {
        content.manageSubscriptionsSheet(isPresented: $deschis).onChange(of: deschis) { _, d in if !d { citeste() } }
    }
    private func citeste() {
        Task {
            let inainte = depozit.cont.stare; try? await abonament.reciteste(depozit.cont)
            if depozit.cont.stare == inainte { try? await Task.sleep(for: .seconds(3)); try? await abonament.reciteste(depozit.cont) }
        }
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

/// Contul fără abonament. Datele rămân: se pot lua, se pot șterge, iar abonamentul îl deschide.
struct FaraAcces: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @State private var lucreaza = false
    @State private var laApple = false
    @State private var eroare: String?
    var body: some View {
        if let s = depozit.cont.stare {
            Usa(fond: s.abonare == .nou ? .cobalt : .portocaliu) {
                if s.abonare == .nou { TitluUsa("Un singur abonament, cu tot inclus.").foregroundStyle(.white); CeCuprinde() }
                else {
                    Image(systemName: "lock").font(.system(size: 42, weight: .semibold)).accessibilityHidden(true).padding(.top, 20)
                    TitluUsa("Contul este închis", Abonare.motiv(s.abonare) + (depozit.evidenta == nil ? "" : " Datele tale sunt toate aici.")).foregroundStyle(Color.cerneala)
                }
            } jos: {
                if s.abonare == .picata, s.dinApple { ButonPlin("Repară plata la Apple", "creditcard") { laApple = true } }
                if s.abonare == .deVerificat || s.abonare == .picata && s.dinApple { ButonPlin("Verifică din nou", "arrow.clockwise", fel: s.dinApple && s.abonare == .picata ? .contur : .plin, merge: lucreaza) { verifica() } }
                else { Cumparare() }
                Iesiri().padding(.top, 24)
            }
            .alerta("Nu a mers", $eroare).modifier(AbonamenteApple(deschis: $laApple))
        }
    }
    private func verifica() {
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await abonament.reciteste(depozit.cont); if !depozit.cont.acces { throw EroareCont("Plata nu a ajuns încă. Încearcă peste câteva secunde.") } } catch { eroare = error.mesajCont } }
    }
}

/// Ce se poate face oricând, și fără abonament: copia datelor, facturile emise, ieșirea și ștergerea contului.
struct Iesiri: View {
    @Environment(\.depozit) private var depozit
    @State private var lucreaza = false
    @State private var sterge = false
    @State private var pierde = false
    @State private var facturile = false
    @State private var eroare: String?
    var body: some View {
        VStack(spacing: 4) {
            if let e = depozit.evidenta { LinkExport("Exportă o copie a datelor", e, .copie(azi: depozit.azi)).buttonStyle(StilButon(.text)) }
            if depozit.facturare?.gata == true { legatura("Facturile emise", "doc.text") { facturile = true } }
            legatura("Ieși din cont", "rectangle.portrait.and.arrow.right") { fa { if try await depozit.pregatesteIesirea() { try await depozit.iesiDinCont() } else { pierde = true } } }
            legatura("Șterge contul", "trash") { sterge = true }
            Text(depozit.cont.stare?.email ?? "").adresa().font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity)
        }
        .disabled(lucreaza).alerta("Nu a mers", $eroare)
        .sheet(isPresented: $sterge) { NavigationStack { StergeTotView() } }
        .background { Color.clear.sheet(isPresented: $facturile) { NavigationStack { FacturiDeSalvat(cuInchide: true) } } }
        .task { if depozit.facturare == nil { try? await depozit.iaFacturare() } }
        .background { Color.clear.sheet(isPresented: $pierde) { IesireCuPierdere { fa { try await depozit.iesiDinCont() } } } }
    }
    private func legatura(_ t: String, _ s: String, _ f: @escaping () -> Void) -> some View { Button(t, systemImage: s, action: f).buttonStyle(StilButon(.text)) }
    private func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !lucreaza else { return }
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}

/// Facturile făcute aici, doar de citit și de salvat: se ajunge la ele și cu contul închis sau înainte de ștergere.
struct FacturiDeSalvat: View {
    var cuInchide = false
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var l = Lucru()
    @State private var documente: [DocumentFactura]?
    @State private var dupa: String?
    @State private var pdf: URL?
    var body: some View {
        List {
            Section {
                if let toate = documente {
                    if toate.isEmpty { Text("Nicio factură încă").foregroundStyle(Color.stins) }
                    ForEach(toate) { x in Button { deschide(x) } label: { RandEmisa(x: x, azi: depozit.azi) }.buttonStyle(.plain).disabled(l.merge).accessibilityIdentifier("salveaza-\(x.document)") }
                    if dupa != nil { Button("Arată mai multe", systemImage: "plus") { l.fa { try await ia() } }.disabled(l.merge) }
                } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() } }
                else { Button("Încearcă din nou") { l.fa { try await ia() } } }
            } footer: { Text("Apasă pe o factură ca să vezi PDF-ul. De acolo îl salvezi sau îl trimiți.") }.listRowBackground(Color.card)
        }
        .fondulListei().navigationTitle("Facturile emise").navigationBarTitleDisplayMode(.inline)
        .toolbar { if cuInchide { ToolbarItem(placement: .cancellationAction) { Button("Închide", role: .cancel) { inchide() } } } }
        .modifier(Mesaje(l: l)).quickLookPreview($pdf)
        .task { if documente == nil { l.fa { try await ia() } } }
    }
    /// Toate felurile, și chitanțele și proformele.
    private func ia() async throws {
        let r: DocumentFactura.Lista = try await depozit.cont.api("GET", "/facturi" + (dupa.map { "?dupa=" + ($0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "") } ?? ""))
        documente = (documente ?? []) + r.facturi; dupa = r.dupa
    }
    private func deschide(_ x: DocumentFactura) { l.fa { pdf = try Temporare.scrie("\(x.serie)-\(x.numar).pdf", try await depozit.cont.fisier("GET", "/facturi/\(x.id)/pdf")) } }
}

/// Aplicația cu date inventate, de văzut fără cont. Totul stă în memorie și dispare la ieșire.
struct VeziExemplu: View {
    @State private var depozit = Depozit.exemplu()
    @Environment(\.dismiss) private var inchide
    private static let inchisa = Color(red: 0.14, green: 0.09, blue: 0)
    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Date de exemplu. Nimic nu se salvează.").font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, alignment: .leading)
                Button { inchide() } label: { Text("Ieși").foregroundStyle(.white) }.buttonStyle(.borderedProminent).tint(Self.inchisa).accessibilityIdentifier("iesi-exemplu")
            }
            .foregroundStyle(Self.inchisa).padding(.horizontal, 16).padding(.vertical, 6).background(Color(red: 1, green: 0.69, blue: 0.125).ignoresSafeArea(edges: .top))
            Principal().frame(maxHeight: .infinity)
        }
        .environment(\.depozit, depozit)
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
        case .faraAcces: "Contul nu are abonament"
        case .oprit: "Nu s-a putut salva în cont. Apasă ca să încerci din nou."
        }
    }
    private func iese() { iesire { if try await depozit.pregatesteIesirea() { inchideFoaia(); try await depozit.iesiDinCont() } else { pierde = true } } }
    private func iesire(_ f: @escaping @MainActor () async throws -> Void) {
        lucreaza = true
        Task { defer { lucreaza = false }; do { try await f() } catch { eroare = error.mesajCont } }
    }
}
