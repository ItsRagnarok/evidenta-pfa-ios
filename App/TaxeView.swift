import SwiftUI
import EvidentaCore

struct TaxeView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    @State private var situatie = false
    var body: some View {
        @Bindable var d = depozit
        if let e = depozit.evidenta {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        if let t = e.taxe(an: d.an), let r = ReguliFiscale.pentru(d.an) { continut(e, t, r, d.an) } else { LipsescTaxele(an: d.an).padding(.top, 60); DocumenteleAnului(evidenta: e, an: d.an); Cartela { RandVerificare(linie: false) } }
                    }.padding(16)
                }
                .background(Color.fond).scrollDismissesKeyboard(.interactively)
                .navigationTitle("Taxe").toolbarTitleDisplayMode(.inlineLarge)
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        AlegeAnul(evidenta: e)
                    }
                }
                .sheet(isPresented: $situatie) { NavigationStack { SituatieView(cuInchide: true) } }
            }
        }
    }
    @ViewBuilder private func continut(_ e: Evidenta, _ t: RezultatTaxe, _ r: ReguliFiscale, _ an: Int) -> some View {
        let s = e.situatie(an: an)
        TaxelePeFelii(evidenta: e, taxe: t, reguli: r, an: an)
        if let p = laSuta(t, s) { Text("Pune deoparte \(Text("\(p) \(p == 1 ? "leu" : p < 20 ? "lei" : "de lei")").bold()) din fiecare 100 încasați.").foregroundStyle(Color.scris).padding(.horizontal, 6) }
        if t.diferentaCASS > .zero { salariu(r, an) }
        Cartela {
            NavigationLink { DeclaratieView(an: an) } label: { Rand("Declarația unică", "Valorile de copiat, pas cu pas", simbol: "doc.text", sageata: true).randCartela(linie: false) }.buttonStyle(.plain).accessibilityIdentifier("Declarația unică")
            NavigationLink { TermeneView() } label: { Rand("Termene", urmatorul(e), simbol: "calendar", nuanta: urgent(e) ? .urgent : .pal, sageata: true).randCartela() }.buttonStyle(.plain).accessibilityIdentifier("Termene")
            RandVerificare()
        }
        DocumenteleAnului(evidenta: e, an: an)
        Cartela {
            TitluCartela("Praguri pe \(String(an))")
            VStack(spacing: 16) { ForEach(e.toatePragurile(an: an)) { x in RandPrag(titlu: x.titlu, procent: x.procent, detaliu: x.detaliu, parte: x.parte) } }.padding(.horizontal, 18).padding(.bottom, 16)
        }
        if e.regim(an: an) == .real { CeArFiDaca(evidenta: e, taxe: t, an: an) }
        CumIeseCalculul(evidenta: e, situatie: s, taxe: t, an: an)
        Avertisment("Fiecare taxă e rotunjită la leu. Estimare după regulile din \(String(an))\(r.provizorii ? ", încă provizorii" : ""). Verifică înainte să depui.").padding(.horizontal, 6)
    }
    private func laSuta(_ t: RezultatTaxe, _ s: SituatieAnuala) -> Int? {
        guard s.venitBrut > .zero else { return nil }
        let p = Int((Double(t.total.valoare) * 100 / Double(s.venitBrut.valoare)).rounded()); return (1...99).contains(p) ? p : nil
    }
    private func deFacut(_ e: Evidenta) -> Termen? { depozit.termene.first { !e.esteGata($0) } }
    private func urgent(_ e: Evidenta) -> Bool { deFacut(e).map { $0.data.numar - depozit.azi.numar <= 14 } ?? false }
    private func urmatorul(_ e: Evidenta) -> String {
        guard let x = deFacut(e) else { return "Toate sunt făcute" }
        let z = x.data.numar - depozit.azi.numar
        if z < 0 { return x.fel == .inventar ? "Inventarul pe \(x.data.an) e de făcut" : "\(x.fel.scurt): termenul a trecut" }
        return "Următorul e \(z == 0 ? "azi" : z == 1 ? "mâine" : "peste \(zile(z))"), \(x.fel.scurt)"
    }
    private func salariu(_ r: ReguliFiscale, _ an: Int) -> some View {
        Cartela {
            VStack(alignment: .leading, spacing: 10) {
                Text("Ai avut și salariu în \(String(an))?").font(.headline.weight(.bold)).foregroundStyle(Color.scris)
                Text("Dacă ai avut salarii brute de cel puțin \(r.salarii(6).lei) lei, nu plătești diferența până la CASS minimă.").font(.subheadline).foregroundStyle(Color.stins)
                ButonPlin("Scrie salariul", "briefcase", fel: .contur) { situatie = true }
            }.padding(18)
        }
    }
}

/// Nu se pot socoti taxele anului: lipsește norma sau nu avem regulile lui.
private struct LipsescTaxele: View {
    let an: Int
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    var body: some View {
        let reguli = ReguliFiscale.pentru(an) != nil
        ContentUnavailableView {
            Label(reguli ? "Lipsește norma pe \(String(an))" : "Nu avem regulile pentru \(String(an))", systemImage: "percent")
        } description: { Text(reguli ? "Adaug-o din Setări, la Activitatea." : "Actualizează aplicația când apar.") } actions: {
            // Setările cer norma anului ales, deci se alege întâi anul acesta.
            if reguli { Button("Deschide Setările") { depozit.an = an; drum.apoi { drum.foaie = .setari } }.buttonStyle(StilButon(.plin, intins: false)) }
        }
    }
}
/// Ce se păstrează cu actele unui an încheiat. La termene stau doar o vreme; aici rămân.
private struct DocumenteleAnului: View {
    let evidenta: Evidenta, an: Int
    @Environment(\.depozit) private var depozit
    var body: some View {
        let t = an < depozit.azi.an ? evidenta.termene(anVenit: an).filter { $0.fel == .inventar || $0.fel == .evidentaFiscala }.sorted { $0.data < $1.data } : []
        if !t.isEmpty {
            Cartela {
                TitluCartela("Documentele anului \(String(an))")
                ForEach(t, id: \.cheie) { x in
                    let gata = evidenta.esteGata(x)
                    NavigationLink { GhidTermen(termen: x) } label: { Rand(x.fel == .inventar ? "Inventarul" : x.fel.titlu, gata ? "Făcut. Îl poți scoate oricând din nou" : "Îl faci PDF și îl păstrezi", simbol: x.fel == .inventar ? "archivebox" : "tablecells", nuanta: gata ? .bine : .pal, sageata: true).randCartela() }.buttonStyle(.plain).accessibilityIdentifier("document-\(x.cheie)")
                }
            }
        }
    }
}

/// Totalul și cele trei taxe, împărțite după cât e fiecare.
private struct TaxelePeFelii: View {
    let evidenta: Evidenta, taxe: RezultatTaxe, reguli: ReguliFiscale, an: Int
    var body: some View {
        let cass = taxe.cass + taxe.diferentaCASS
        let peLat = min(0.62, max(0.42, Double(cass.valoare) / Double(max(1, cass.valoare + taxe.impozit.valoare))))
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Taxe estimate pe \(String(an))").font(.headline)
                SumaMare(suma: taxe.total, marime: 52)
                Text("De plătit până pe \(Zi(an + 1, 5, 25).mutatInZiLucratoare.text)").font(.subheadline)
            }.padding(20).frame(maxWidth: .infinity, alignment: .leading).background(Color.portocaliu)
            felie("Pensie, CAS", taxe.cas, 28, cas, Color(hex: "#ffe6d3"))
            ImpartitPeLat(parte: peLat) {
                felie("Sănătate, CASS", cass, 21, taxe.diferentaCASS > .zero ? "Cu diferența de \(taxe.diferentaCASS.text) lei până la minim" : "10% din \(taxe.bazaCASS.text)", Color(hex: "#ffd1ae"))
                felie("Impozit", taxe.impozit, 21, "10% din \(taxe.venitImpozabil.text)", Color(hex: "#ffb985"))
            }
        }.foregroundStyle(Color.cerneala).clipShape(.rect(cornerRadius: 22))
    }
    private func felie(_ t: String, _ b: Bani, _ m: CGFloat, _ d: String, _ fond: Color) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(t).font(.subheadline.weight(.bold)); SumaMare(suma: b, marime: m); Text(d).font(.footnote).fixedSize(horizontal: false, vertical: true)
        }.padding(16).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading).background(fond).accessibilityElement(children: .combine)
    }
    private var cas: String {
        if taxe.cas > .zero { return "25% din \(taxe.bazaCAS == reguli.salarii(24) ? "24 de" : "12") salarii minime" }
        return evidenta.persoana.pensionar || evidenta.persoana.sistemPropriuDePensii ? "Nu datorezi CAS" : "Nu datorezi sub \(reguli.salarii(12).lei) lei"
    }
}

/// Cât scad taxele dacă mai cheltui ceva pentru activitate.
private struct CeArFiDaca: View {
    let evidenta: Evidenta, taxe: RezultatTaxe, an: Int
    @State private var inPlus = ""
    var body: some View {
        let b = Bani(text: inPlus) ?? .zero, scad = evidenta.taxeleCu(an: an, inPlus: b).map { taxe.total - $0 } ?? .zero
        Cartela {
            TitluCartela("Ce-ar fi dacă")
            VStack(alignment: .leading, spacing: 12) {
                CampBani(titlu: "Mai cheltui, lei", text: $inPlus).padding(.horizontal, 14).padding(.vertical, 6).overlay { RoundedRectangle(cornerRadius: 13).strokeBorder(Color.linie) }
                HStack(alignment: .firstTextBaseline) { Text("Taxele scad cu circa").foregroundStyle(Color.scris); Spacer(minLength: 8); SumaMare(suma: scad, marime: 28).foregroundStyle(Color.accent) }.accessibilityElement(children: .combine)
                Text("O cheltuială pentru activitate, plătită în \(String(an)) și cu factură. Merită doar ce îți trebuie: cheltui mai mult decât scad taxele.").font(.footnote).foregroundStyle(Color.stins)
            }.padding(.horizontal, 18).padding(.bottom, 16)
        }
    }
}

private struct CumIeseCalculul: View {
    let evidenta: Evidenta, situatie: SituatieAnuala, taxe: RezultatTaxe, an: Int
    private struct R: Identifiable { let id: String, suma: Bani; var tare = false, minus = false, detaliu: String? }
    var body: some View {
        Cartela {
            TitluCartela("Cum iese calculul")
            ForEach(randuri) { r in
                RandSuma(titlu: r.id, suma: (r.minus && r.suma > .zero ? "−" : "") + r.suma.text, detaliu: r.detaliu, tare: r.tare).foregroundStyle(Color.scris).randCartela().background(r.tare ? Color.card2 : Color.clear)
            }
        }
    }
    private var randuri: [R] {
        let e = evidenta, s = situatie, t = taxe, real = e.regim(an: an) == .real
        var l: [R] = []
        if real {
            l += [R(id: "Venit încasat", suma: s.venitBrut), R(id: "Cheltuieli scăzute", suma: s.cheltuieliDeductibile, minus: true), R(id: "Venit net", suma: s.venitNet, tare: true)]
            if e.cota < 100 { l.append(R(id: "Partea ta, \(e.cota)%", suma: e.venitNetPropriu(an: an), tare: true)) }
        } else { l.append(R(id: "Norma anului", suma: e.norme[an] ?? .zero, tare: true)) }
        if t.pierdereFolosita > .zero { l.append(R(id: "Pierdere din anii trecuți", suma: t.pierdereFolosita, minus: true)) }
        if real { l += [R(id: "CAS", suma: t.cas, minus: true), R(id: "CASS", suma: t.cass, minus: true)] }
        l += [R(id: "Venit impozabil", suma: t.venitImpozabil, tare: true), R(id: "Impozit, 10%", suma: t.impozit, tare: true)]
        if t.diferentaCASS > .zero, let r = ReguliFiscale.pentru(an) { l.append(R(id: "Diferență până la CASS minimă", suma: t.diferentaCASS, detaliu: "Sănătatea are un minim de \(r.salarii(6).procent(10).text) lei pe an")) }
        else if let r = ReguliFiscale.pentru(an), t.bazaCASS < r.salarii(6), e.salarii(an: an) >= r.salarii(6) { l.append(R(id: "Completare la CASS minimă", suma: .zero, detaliu: "Nu o datorezi: ai avut salarii de circa \(e.salarii(an: an).lei) lei")) }
        if s.platiNescazute > .zero, real { l.append(R(id: "Plăți care nu se scad", suma: s.platiNescazute, detaliu: "Vezi motivul la fiecare plată, în Registru")) }
        return l
    }
}

struct DeclaratieView: View {
    let an: Int
    @Environment(\.depozit) private var depozit
    @State private var copiat: String?
    @State private var eroare: String?
    var body: some View {
        if let e = depozit.evidenta, let t = e.taxe(an: an) {
            let s = e.situatie(an: an), real = e.regim(an: an) == .real, termen = depozit.termene.first { $0.fel == .d212 && $0.data.an == an + 1 }
            List {
                Section { total(t.total) }
                Group {
                    if real { valori("Venit din activitate", [("Venit brut", s.venitBrut), ("Cheltuieli deductibile", s.cheltuieliDeductibile), (s.venitNet < .zero ? "Pierdere" : "Venit net", s.venitNet.fara)] + (e.cota < 100 ? [("Partea ta, \(e.cota)%", e.venitNetPropriu(an: an).fara)] : [])) }
                    valori("Contribuții și impozit", contributii(t, real))
                    if let x = termen { PasiBifati(cheie: x.cheie, pasi: GhidTermen.pasi(x, e), eroare: $eroare) }
                }.listRowBackground(Color.card)
                Section { Avertisment("Apasă pe o valoare ca să o copiezi. Denumirile pot fi altele în formularul pentru \(String(an)). Sumele sunt rotunjite la leu aici; cele exacte sunt în Taxe.").listRowBackground(Color.clear) }
            }
            .fondulListei().navigationTitle("Declarația unică").navigationSubtitle("Pentru \(String(an))").navigationBarTitleDisplayMode(.inline)
            .baraJos {
                Link(destination: URL(string: "https://spv.anaf.ro")!) { Label("SPV", systemImage: "arrow.up.right.square") }.buttonStyle(StilButon(.contur)).frame(maxWidth: termen == nil ? .infinity : 130)
                if let x = termen { let g = e.esteGata(x); ButonPlin(g ? "Depusă" : "Am depus-o", "checkmark", fel: g ? .contur : .plin) { bifeaza(x, !g) } }
            }
            .alertaEroare($eroare)
        } else {
            LipsescTaxele(an: an).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.fond)
                .navigationTitle("Declarația unică").navigationSubtitle("Pentru \(String(an))").navigationBarTitleDisplayMode(.inline)
        }
    }
    private func total(_ b: Bani) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) { Text("Total de plată").font(.headline); Text("până pe \(Zi(an + 1, 5, 25).mutatInZiLucratoare.text)").font(.subheadline) }
            Spacer(minLength: 6); SumaMare(suma: b, marime: 32)
        }.foregroundStyle(Color.cerneala).padding(.vertical, 8).listRowBackground(Color.portocaliu).accessibilityElement(children: .combine)
    }
    private func contributii(_ t: RezultatTaxe, _ real: Bool) -> [(String, Bani)] {
        var l = [("Bază CAS", t.bazaCAS), ("CAS", t.cas), ("Bază CASS", t.bazaCASS), ("CASS", t.cass)]
        if t.diferentaCASS > .zero { l.append(("Diferență CASS", t.diferentaCASS)) }
        if t.pierdereFolosita > .zero { l.append(("Pierdere reportată", t.pierdereFolosita)) }
        return l + [(real ? "Venit impozabil" : "Normă ajustată", t.venitImpozabil), ("Impozit", t.impozit)]
    }
    private func valori(_ titlu: String, _ l: [(String, Bani)]) -> some View {
        Section {
            ForEach(l, id: \.0) { n, b in
                Button { UIPasteboard.general.string = String(b.rotunjitLaLeu.valoare / 100); copiat = n } label: {
                    HStack(spacing: 14) { RandSuma(titlu: n, suma: b.lei, tare: false).font(.body); Image(systemName: copiat == n ? "checkmark" : "doc.on.doc").foregroundStyle(Color.accent).frame(width: 24) }.foregroundStyle(Color.scris).frame(minHeight: 36)
                }.listRowBackground(copiat == n ? Color.palid : Color.card).accessibilityHint("Copiază suma")
            }
        } header: { CapSectiune(titlu) { if l.contains(where: { $0.0 == copiat }) { Chip("Copiat", .bine) } } }
    }
    private func bifeaza(_ x: Termen, _ g: Bool) { do { try depozit.modifica { $0.bifeaza(x, gata: g) } } catch { eroare = error.localizedDescription } }
}
