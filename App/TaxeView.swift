import SwiftUI
import EvidentaCore

struct TaxeView: View {
    @Environment(Depozit.self) private var depozit
    var body: some View {
        @Bindable var d = depozit
        if let e = depozit.evidenta {
            let s = e.situatie(an: d.an), t = e.taxe(an: d.an), reguli = ReguliFiscale.pentru(d.an)
            NavigationStack {
                List {
                    if let t, let reguli {
                        Section {
                            VStack(alignment: .leading, spacing: 6) {
                                Text("Taxe estimate pe \(String(d.an))").font(.headline)
                                HStack(alignment: .firstTextBaseline, spacing: 6) { Text(t.total.lei).font(.system(size: 58, weight: .heavy)).tracking(-2).minimumScaleFactor(0.5).lineLimit(1).monospacedDigit(); Text("lei").font(.title2.weight(.semibold)) }
                                Text("de plătit până pe \(Zi(d.an + 1, 5, 25).mutatInZiLucratoare.text)")
                            }.padding(.vertical, 8).foregroundStyle(Color.cerneala).listRowBackground(Color.portocaliu)
                        }
                        Section {
                            RandSuma(titlu: "Pensie (CAS)", suma: t.cas.lei, detaliu: cas(t, e, reguli))
                            RandSuma(titlu: "Sănătate (CASS)", suma: t.cass.lei, detaliu: "10% din \(t.bazaCASS.lei) lei")
                            if t.diferentaCASS > .zero { RandSuma(titlu: "Diferență până la CASS minimă", suma: t.diferentaCASS.lei, detaliu: "Minimul este 10% din 6 salarii minime") }
                            RandSuma(titlu: "Impozit pe venit", suma: t.impozit.lei, detaliu: "10% din \(t.venitImpozabil.lei) lei" + (e.profil.regim == .real ? ", după CAS și CASS" : ""))
                        }
                        Section { NavigationLink("Declarația unică") { DeclaratieView(s: s, t: t, regim: e.profil.regim, an: d.an) } }
                        Section {
                            let p = Double(s.venitBrut.valoare) / Double(Praguri.tva.valoare)
                            VStack(alignment: .leading, spacing: 8) {
                                RandSuma(titlu: "Prag TVA", suma: "\(Int((p * 100).rounded()))%", detaliu: "\(s.venitBrut.lei) din \(Praguri.tva.lei) lei, după încasări")
                                ProgressView(value: min(1, max(0, p))).tint(p > 0.8 ? .portocaliu : .accentColor)
                            }
                        } footer: { Text("Estimare după regulile din \(String(d.an))\(reguli.provizorii ? ", încă provizorii" : ""). Verifică înainte să depui.") }
                    } else {
                        ContentUnavailableView(reguli == nil ? "Nu avem regulile pentru \(String(d.an))" : "Lipsește norma pe \(String(d.an))", systemImage: "percent", description: Text(reguli == nil ? "Actualizează aplicația când apar." : "Adaug-o din Acasă, Setări."))
                    }
                }
                .navigationTitle("Taxe")
                .toolbar {
                    Menu(String(d.an)) { Picker("Anul", selection: $d.an) { ForEach([d.azi.an - 1, d.azi.an], id: \.self) { Text(String($0)).tag($0) } } }
                }
            }
        }
    }
    private func cas(_ t: RezultatTaxe, _ e: Evidenta, _ r: ReguliFiscale) -> String {
        if t.cas > .zero { return "25% din \(t.bazaCAS == r.salarii(24) ? 24 : 12) salarii minime, \(t.bazaCAS.lei) lei" }
        return e.persoana.pensionar || e.persoana.sistemPropriuDePensii ? "Nu datorezi CAS" : "Nu datorezi sub \(r.salarii(12).lei) lei"
    }
}

struct DeclaratieView: View {
    let s: SituatieAnuala, t: RezultatTaxe, regim: Regim, an: Int
    @State private var copiat: String?
    var body: some View {
        List {
            if regim == .real {
                Section("Venit din activitate") { rand("Venit brut", s.venitBrut); rand("Cheltuieli deductibile", s.cheltuieliDeductibile); rand(s.venitNet < .zero ? "Pierdere" : "Venit net", Bani(abs(s.venitNet.valoare))) }
            }
            Section("Contribuții și impozit") {
                rand("Bază CAS", t.bazaCAS); rand("CAS", t.cas); rand("Bază CASS", t.bazaCASS); rand("CASS", t.cass)
                if t.diferentaCASS > .zero { rand("Diferență CASS", t.diferentaCASS) }
                if t.pierdereFolosita > .zero { rand("Pierdere reportată", t.pierdereFolosita) }
                rand(regim == .real ? "Venit impozabil" : "Normă ajustată", t.venitImpozabil); rand("Impozit", t.impozit)
            }
            Section { Link("Deschide SPV", destination: URL(string: "https://www.anaf.ro")!) } footer: { Text("Copiază valorile în formularul ANAF. Denumirile pot fi altele în formularul pentru \(String(an)). Verifică fiecare sumă înainte să depui.") }
        }
        .navigationTitle("Declarația unică").navigationBarTitleDisplayMode(.inline)
    }
    private func rand(_ l: String, _ b: Bani) -> some View {
        Button {
            UIPasteboard.general.string = String(b.rotunjitLaLeu.valoare / 100); copiat = l
        } label: {
            HStack { RandSuma(titlu: l, suma: b.lei); Image(systemName: copiat == l ? "checkmark" : "doc.on.doc").foregroundStyle(Color.accentColor).frame(width: 24) }
        }.foregroundStyle(.primary).accessibilityHint("Copiază suma")
    }
}
