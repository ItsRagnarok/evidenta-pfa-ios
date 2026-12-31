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
        Usa {
            HStack(spacing: 6) { ForEach(0..<3) { i in Capsule().fill(i <= pas ? Color.portocaliu : .white.opacity(0.3)).frame(height: 6) } }
                .accessibilityElement().accessibilityLabel("Pasul \(String(pas + 1)) din 3")
            titlu.foregroundStyle(.white)
        } jos: {
            switch pas { case 0 where dupaCUI: cautarea; case 0: numele; case 1: formele; default: impozitul }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { jos }
        .alertaEroare($eroare)
    }
    private var titlu: TitluUsa {
        switch pas {
        case 0 where dupaCUI: gasita?.potrivit == false ? TitluUsa("Nu e pentru acest CUI", "Verifică dacă ai scris CUI-ul corect.") : TitluUsa("Scrii CUI-ul, restul vine singur.")
        case 0: TitluUsa("Cum se numește activitatea?", "Pentru cei care își țin singuri evidența: neplătitori de TVA, fără angajați.")
        case 1: TitluUsa("Ce formă ai?", gasita?.forma != nil ? "Am ales după ANAF. Schimbă doar dacă nu e corect." : gasita != nil ? "ANAF nu spune ce formă ai. Alege tu." : "Scrie pe certificatul de înregistrare.")
        default: TitluUsa("Cum ești impozitat?", "Scrie în ultima Declarație unică.")
        }
    }
    private var jos: some View {
        VStack(spacing: 4) {
            HStack(spacing: 10) {
                if pas > 0 { Button("Înapoi") { pas -= 1 }.buttonStyle(StilButon(.contur, intins: false)) }
                ButonPlin(eticheta, merge: lucreaza) { continua() }.disabled(!gata)
            }
            if pas == 0, depozit.cont.stare != nil {
                if dupaCUI { if gasita?.potrivit != false { legatura("Completez singur") { deMana = true; if let gasita { nume = gasita.nume } } } }
                else { legatura("Caut după CUI") { deMana = false; gasita = nil } }
            }
        }.padding(.horizontal, 24).padding(.vertical, 10).background(Color.card.ignoresSafeArea(edges: .bottom))
    }

    // MARK: Pașii
    @ViewBuilder private var cautarea: some View {
        Text("CUI").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
        Pereche {
            TextField("12345678", text: $cui).keyboardType(.numberPad).font(.title2.weight(.heavy)).monospacedDigit().caseta(inalta: 56).accessibilityLabel("CUI").accessibilityIdentifier("cui")
                .onChange(of: cui) { if let g = gasita, g.cui != cui.filter(\.isNumber) { gasita = nil } }
            if gasita != nil { Button("Alt CUI") { gasita = nil; cui = "" }.buttonStyle(StilButon(.contur, intins: false)).disabled(lucreaza) }
        }
        if let gasita { arata(gasita) } else { Text("Luăm de la ANAF numele, forma și adresa. Tu nu mai scrii nimic.").font(.subheadline).foregroundStyle(Color.stins) }
    }
    @ViewBuilder private var numele: some View {
        Text("Numele activității").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
        TextField("Ana Marin PFA", text: $nume).font(.body.weight(.semibold)).caseta(inalta: 56).accessibilityLabel("Numele activității").accessibilityIdentifier("nume")
        Text("Apare pe registru și pe documentele tale.").font(.subheadline).foregroundStyle(Color.stins)
    }
    private var formele: some View {
        ForEach(Forma.allCases, id: \.self) { f in Optiune(titlu: f.nume, detaliu: f.explicatie, ales: forma == f) { alege(f) } }
    }
    @ViewBuilder private var impozitul: some View {
        Optiune(titlu: "Sistem real", detaliu: "Plătești din cât rămâne după cheltuieli", ales: regim == .real) { regim = .real }
        if forma.poateNorma { Optiune(titlu: "Normă de venit", detaliu: "Plătești o sumă fixă, stabilită de ANAF pe județ și activitate", ales: regim == .norma) { regim = .norma } }
        else { Text("Profesiile liberale sunt impozitate doar în sistem real.").font(.subheadline).foregroundStyle(Color.stins) }
        if regim == .norma {
            Text("Norma ta pe \(String(depozit.an)), în lei").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
            TextField("0,00", text: $norma).keyboardType(.decimalPad).font(.body.weight(.semibold)).caseta().accessibilityLabel("Norma ta pe \(String(depozit.an)), în lei").accessibilityIdentifier("norma")
        }
        Text("Mai ești și…").font(.headline.weight(.bold)).foregroundStyle(Color.scris).padding(.top, 6).accessibilityAddTraits(.isHeader)
        Optiune(titlu: "Angajat", detaliu: "Ai salarii de cel puțin \(prag.lei) lei brut în \(depozit.an)", multe: true, ales: salariu) { salariu.toggle() }
        Optiune(titlu: "Pensionar", detaliu: "Nu plătești CAS", multe: true, ales: persoana.pensionar) { persoana.pensionar.toggle() }
        Optiune(titlu: "Elev sau student", detaliu: "Sub 26 de ani", multe: true, ales: persoana.elevSauStudent) { persoana.elevSauStudent.toggle() }
        Optiune(titlu: "Sistem propriu de pensii", detaliu: "De exemplu avocat sau notar", multe: true, ales: persoana.sistemPropriuDePensii) { persoana.sistemPropriuDePensii.toggle() }
    }

    private var prag: Bani { ReguliFiscale.pentru(depozit.an)?.salarii(6) ?? .lei(24_300) }

    private var gata: Bool {
        switch pas {
        case 0 where dupaCUI: gasita?.potrivit ?? (cui.filter(\.isNumber).count >= 2)
        case 0: !nume.trimmingCharacters(in: .whitespaces).isEmpty
        case 1: true
        default: regim == .real || (Bani(text: norma) ?? .zero) > .zero
        }
    }
    private var dupaCUI: Bool { !deMana && depozit.cont.stare != nil }
    private var eticheta: String { pas == 0 && dupaCUI ? (gasita == nil ? "Caută" : "Da, e activitatea mea") : pas < 2 ? "Continuă" : "Începe" }
    private func alege(_ f: Forma) { forma = f; if !f.poateNorma { regim = .real } }
    private func legatura(_ t: String, _ f: @escaping () -> Void) -> some View { Button(t, action: f).buttonStyle(StilButon(.text)).disabled(lucreaza) }
    private func arata(_ g: FirmaGasita) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 0) {
                VStack(alignment: .leading, spacing: 2) { Text(g.nume).font(.title3.weight(.heavy)); Text("Găsită la ANAF").font(.subheadline) }.foregroundStyle(Color.scris).padding(18).frame(maxWidth: .infinity, alignment: .leading).background(Color.palid)
                ForEach(g.randuri, id: \.nume) { x in
                    HStack(alignment: .firstTextBaseline, spacing: 12) { Text(x.nume).foregroundStyle(Color.stins); Spacer(minLength: 8); Text(x.valoare).fontWeight(.semibold).foregroundStyle(Color.scris).multilineTextAlignment(.trailing) }
                        .padding(.horizontal, 18).padding(.vertical, 12).overlay(alignment: .top) { Linie() }.accessibilityElement(children: .combine)
                }
            }.cartela()
            if let m = g.mesaj { Text(m).fontWeight(.semibold).foregroundStyle(Color.cerneala).padding(16).frame(maxWidth: .infinity, alignment: .leading).background(Color.portocaliu, in: .rect(cornerRadius: 16)) }
            // Încă nu are evidență, deci nu ajunge la ecranul de abonament: oprirea e aici.
            if !g.potrivit, let s = depozit.cont.stare, s.abonare == .proba {
                if s.seOpreste { Text("Abonamentul este oprit. Nu se ia niciun ban.").foregroundStyle(Color.stins) } else {
                    Text("Dacă nu ai altă activitate, oprește abonamentul acum și nu plătești nimic.").foregroundStyle(Color.stins)
                    ButonPlin("Oprește abonamentul", fel: .contur, merge: lucreaza) { lucreaza = true; Task { defer { lucreaza = false }; do { try await depozit.cont.opreste(true) } catch { eroare = error.mesajCont } } }
                }
            }
        }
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
