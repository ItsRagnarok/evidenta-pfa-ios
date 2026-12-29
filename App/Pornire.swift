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

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 5) {
                ForEach(0..<3) { i in Capsule().fill(.white.opacity(i <= pas ? 1 : 0.3)).frame(height: 5) }
            }
            .accessibilityElement().accessibilityLabel("Pasul \(pas + 1) din 3")
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    switch pas {
                    case 0:
                        titlu("Ce formă ai?", "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
                        TextField("", text: $nume, prompt: Text("Numele activității").foregroundStyle(.gray))
                            .foregroundStyle(Color.cerneala).tint(.cobalt).padding(16)
                            .background(.white, in: .rect(cornerRadius: 16)).accessibilityIdentifier("nume")
                        ForEach(Forma.allCases, id: \.self) { f in
                            optiune(f.nume, f.explicatie, forma == f) { forma = f; if !f.poateNorma { regim = .real } }
                        }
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
                Button { continua() } label: { Text(pas < 2 ? "Continuă" : "Începe").font(.headline).frame(maxWidth: .infinity, minHeight: 54) }
                    .foregroundStyle(Color.cerneala).background(.white, in: .rect(cornerRadius: 16))
                    .opacity(gata ? 1 : 0.5).disabled(!gata)
            }
        }
        .padding(20).foregroundStyle(.white).background(Color.cobalt.ignoresSafeArea())
        .alertaEroare($eroare)
    }

    private var prag: Bani { ReguliFiscale.pentru(depozit.an)?.salarii(6) ?? .lei(24_300) }

    private var gata: Bool {
        switch pas {
        case 0: !nume.trimmingCharacters(in: .whitespaces).isEmpty
        case 1: regim == .real || (Bani(text: norma) ?? .zero) > .zero
        default: true
        }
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
        guard pas == 2 else { pas += 1; return }
        var e = Evidenta(nume: nume.trimmingCharacters(in: .whitespaces), profil: .init(forma: forma, regim: regim))
        if salariu { e.puneSalarii(prag, an: depozit.an) }
        e.persoana = persoana
        if regim == .norma { e.norme[depozit.an] = Bani(text: norma) }
        do { try depozit.inlocuieste(e) } catch { eroare = error.localizedDescription }
    }
}
