import SwiftUI
import EvidentaCore

struct Pornire: View {
    @Environment(Depozit.self) private var depozit
    @State private var pas = 0
    @State private var nume = ""
    @State private var forma = Forma.pfa
    @State private var regim = Regim.real
    @State private var norma = ""
    @State private var persoana = SituatiePersonala()
    @State private var salariu = false
    @State private var eroare: String?
    /// Fără cont nu avem pe cine întreba, deci se completează de mână.
    @State private var deMana = false
    @State private var cui = ""
    @State private var gasita: FirmaGasita?
    @State private var lucreaza = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 5) {
                ForEach(0..<3) { i in Capsule().fill(.white.opacity(i <= pas ? 1 : 0.3)).frame(height: 5) }
            }
            .accessibilityElement().accessibilityLabel("Pasul \(pas + 1) din 3")
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    switch pas {
                    case 0 where dupaCUI:
                        if let gasita { arata(gasita) } else {
                            titlu("Care e CUI-ul tău?", "Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.")
                            TextField("", text: $cui, prompt: Text("CUI").foregroundStyle(.gray)).keyboardType(.numberPad)
                                .foregroundStyle(Color.cerneala).tint(.cobalt).padding(16).background(.white, in: .rect(cornerRadius: 16)).accessibilityIdentifier("cui")
                            legatura("Completez singur") { deMana = true }
                        }
                    case 0:
                        titlu("Ce formă ai?", "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                        TextField("", text: $nume, prompt: Text("Numele activității").foregroundStyle(.gray))
                            .foregroundStyle(Color.cerneala).tint(.cobalt).padding(16)
                            .background(.white, in: .rect(cornerRadius: 16)).accessibilityIdentifier("nume")
                        ForEach(Forma.allCases, id: \.self) { f in
                            optiune(f.nume, f.explicatie, forma == f) { alege(f) }
                        }
                        if depozit.cont.stare != nil { legatura("Caut după CUI") { deMana = false; gasita = nil } }
                    case 1:
                        titlu("Cum ești impozitat?", "Scrie în Declarația unică depusă anul acesta.")
                        optiune("Sistem real", "Plătești în funcție de ce încasezi și ce cheltuiești. Ții registrele complete.", regim == .real) { regim = .real }
                        if forma.poateNorma {
                            optiune("Normă de venit", "Plătești la o sumă fixă pe an, stabilită pe județ și activitate.", regim == .norma) { regim = .norma }
                        } else { Text("Profesiile liberale sunt impozitate doar în sistem real.") }
                        if regim == .norma {
                            TextField("", text: $norma, prompt: Text("Norma ta pe \(String(depozit.an)), în lei").foregroundStyle(.gray)).keyboardType(.decimalPad)
                                .foregroundStyle(Color.cerneala).tint(.cobalt).padding(16).background(.white, in: .rect(cornerRadius: 16))
                        }
                    default:
                        titlu("Mai ești și altceva?", "Schimbă contribuțiile minime. Poți sări peste.")
                        optiune("Angajat", "Ai salarii de cel puțin \(prag.lei) lei brut în \(String(depozit.an))", salariu) { salariu.toggle() }
                        optiune("Pensionar", "Nu datorezi CAS", persoana.pensionar) { persoana.pensionar.toggle() }
                        optiune("Elev sau student", "Sub 26 de ani", persoana.elevSauStudent) { persoana.elevSauStudent.toggle() }
                        optiune("Sistem propriu de pensii", "De exemplu avocat sau notar", persoana.sistemPropriuDePensii) { persoana.sistemPropriuDePensii.toggle() }
                    }
                }
            }
            .scrollIndicators(.hidden).scrollDismissesKeyboard(.interactively)
            HStack {
                if pas > 0 { Button("Înapoi") { pas -= 1 }.frame(minWidth: 90, minHeight: 54) }
                Button { continua() } label: { Group { if lucreaza { ProgressView().tint(Color.cobalt) } else { Text(eticheta).font(.headline) } }.frame(maxWidth: .infinity, minHeight: 54) }
                    .foregroundStyle(Color.cerneala).background(.white, in: .rect(cornerRadius: 16))
                    .opacity(gata ? 1 : 0.5).disabled(!gata || lucreaza)
            }
        }
        .padding(20).foregroundStyle(.white).background(Color.cobalt.ignoresSafeArea())
        .alertaEroare($eroare)
    }

    private var prag: Bani { ReguliFiscale.pentru(depozit.an)?.salarii(6) ?? .lei(24_300) }

    private var gata: Bool {
        switch pas {
        case 0 where dupaCUI: gasita?.potrivit ?? (cui.filter(\.isNumber).count >= 2)
        case 0: !nume.trimmingCharacters(in: .whitespaces).isEmpty
        case 1: regim == .real || (Bani(text: norma) ?? .zero) > .zero
        default: true
        }
    }
    private var dupaCUI: Bool { !deMana && depozit.cont.stare != nil }
    private var eticheta: String { pas == 0 && dupaCUI ? (gasita == nil ? "Caută" : "Da, continuă") : pas < 2 ? "Continuă" : "Începe" }
    private func alege(_ f: Forma) { forma = f; if !f.poateNorma { regim = .real } }
    private func legatura(_ t: String, _ f: @escaping () -> Void) -> some View { Button(t, action: f).underline().frame(minHeight: 44).disabled(lucreaza) }
    @ViewBuilder private func arata(_ g: FirmaGasita) -> some View {
        titlu(g.potrivit ? "Asta e activitatea ta?" : "Nu e pentru acest CUI", g.potrivit ? "Datele sunt cele de la ANAF." : "Verifică dacă ai scris CUI-ul corect.")
        VStack(alignment: .leading, spacing: 10) {
            Text(g.nume).font(.title3.weight(.heavy))
            ForEach(g.randuri, id: \.nume) { x in
                HStack(alignment: .firstTextBaseline, spacing: 12) { Text(x.nume).foregroundStyle(Color.cerneala.opacity(0.7)).frame(width: 110, alignment: .leading); Text(x.valoare).fontWeight(.semibold) }.font(.subheadline).accessibilityElement(children: .combine)
            }
        }
        .foregroundStyle(Color.cerneala).padding(18).frame(maxWidth: .infinity, alignment: .leading).background(.white, in: .rect(cornerRadius: 20))
        if let m = g.mesaj {
            Text(m).fontWeight(.semibold).foregroundStyle(Color.cerneala).padding(16).frame(maxWidth: .infinity, alignment: .leading).background(Color.portocaliu, in: .rect(cornerRadius: 16))
        }
        if g.potrivit, g.forma == nil {
            Text("ANAF nu spune ce formă ai. Alege tu:")
            ForEach(Forma.allCases, id: \.self) { f in optiune(f.nume, f.explicatie, forma == f) { alege(f) } }
        }
        // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
        if !g.potrivit, let s = depozit.cont.stare, s.abonare == .proba {
            if s.seOpreste { Text("Abonamentul este oprit. Nu se ia niciun ban.") } else {
                Text("Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic.")
                legatura("Oprește abonamentul") { lucreaza = true; Task { defer { lucreaza = false }; do { try await depozit.cont.opreste(true) } catch { eroare = error.mesajCont } } }
            }
        }
        HStack(spacing: 24) { legatura("Alt CUI") { gasita = nil; cui = "" }; if g.potrivit { legatura("Completez singur") { deMana = true; nume = g.nume } } }
    }
    private func titlu(_ t: String, _ s: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(t).font(.system(.largeTitle, weight: .heavy)).accessibilityAddTraits(.isHeader)
            Text(s).foregroundStyle(.white.opacity(0.9))
        }.padding(.bottom, 6)
    }
    private func optiune(_ t: String, _ d: String, _ ales: Bool, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 4) { Text(t).font(.title3.bold()); Text(d).multilineTextAlignment(.leading).foregroundStyle(.white.opacity(0.9)) }
                Spacer()
                Image(systemName: ales ? "checkmark.circle.fill" : "circle").font(.title2)
            }
            .padding(18)
            .background(ales ? Color.black.opacity(0.28) : .clear, in: .rect(cornerRadius: 20))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(.white.opacity(ales ? 1 : 0.4), lineWidth: 2))
            .contentShape(.rect)
        }
        .buttonStyle(.plain).accessibilityAddTraits(ales ? .isSelected : [])
    }
    private func continua() {
        if pas == 0, dupaCUI, gasita == nil {
            lucreaza = true
            Task { defer { lucreaza = false }; do { let g = try await depozit.cont.cautaFirma(cui); if let f = g.forma { alege(f) }; gasita = g } catch { eroare = error.mesajCont } }
            return
        }
        guard pas == 2 else { pas += 1; return }
        var e = Evidenta(nume: nume.trimmingCharacters(in: .whitespaces), profil: .init(forma: forma, regim: regim))
        if dupaCUI, let gasita { e.pune(gasita); e.profil = .init(forma: forma, regim: regim) }
        if salariu { e.puneSalarii(prag, an: depozit.an) }
        e.persoana = persoana
        if regim == .norma { e.norme[depozit.an] = Bani(text: norma) }
        do { try depozit.inlocuieste(e) } catch { eroare = error.localizedDescription }
    }
}
