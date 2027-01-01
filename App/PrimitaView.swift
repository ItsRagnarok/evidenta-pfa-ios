import SwiftUI
import QuickLook
import EvidentaCore

/// O factură de la un furnizor: se vede și se trece la cheltuieli, la plata ei sau ca plată nouă.
struct PrimitaView: View {
    let id: String
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.drum) private var drum
    @State private var l = Lucru()
    @State private var f: FacturaPrimita?
    @State private var plata: Trecere?
    @State private var oferta = false
    @State private var pdf: URL?
    @State private var original: DeTrimis?
    @State private var categorie = Categorie.servicii
    private struct Trecere: Identifiable { let id = UUID(), factura: FacturaPrimita, pdf: Data, veche: Operatiune?, categorie: Categorie? }
    private struct Stare: Encodable { let stare: String }

    var body: some View {
        let trecuta = f.flatMap { x in depozit.evidenta.flatMap { x.inRegistru($0.registru) } }
        List {
            if let x = f {
                Section { capul(x, trecuta != nil) }.listRowBackground(Color.clear)
                Group {
                    if let o = trecuta { laCheltuieli(x, o) } else if x.stare == "noua", x.seCheltuie { platitaDeja(x) }
                    if let t = x.lamurire { Section { Label { Text(t).font(.subheadline) } icon: { Image(systemName: "info.circle") } } }
                    linii(x)
                    if x.stare == "noua", x.seCheltuie, trecuta == nil { Section { Picker("Categorie", selection: $categorie) { ForEach(Categorie.allCases, id: \.self) { Text($0.nume).tag($0) } } } footer: { Text(categorie.explicatie(suma: x.plata)) } }
                    documentul(x, trecuta != nil)
                }.listRowBackground(Color.card)
            } else if l.merge { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
            else { Section { Button("Încearcă din nou") { l.fa { try await ia() } } } footer: { Text("Factura nu s-a deschis.") }.listRowBackground(Color.card) }
        }
        .fondulListei()
        .navigationTitle(f?.nume ?? "Factură primită").navigationSubtitle(f.map { "\($0.numar), emisă pe \(ziuaDin($0.emisa))" } ?? "").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l))
        .modifier(BaraPrimita(arata: f?.stare == "noua" && f?.seCheltuie == true && trecuta == nil, merge: l.merge) { if let x = f { trece(x, nil) } })
        .toolbar(.hidden, for: .tabBar)
        .quickLookPreview($pdf)
        .task { l.fa { try await ia() } }
        .sheet(item: $plata, onDismiss: { drum.inchisa(); l.fa { try await ia() } }) { t in AdaugaView(factura: t.factura, pdf: t.pdf, modifica: t.veche, categorie: t.categorie) }
        .background { Color.clear.sheet(isPresented: $oferta) { OfertaView() } }
        .background { Color.clear.sheet(item: $original) { FoaieTrimitere(adresa: $0.adresa).presentationDetents([.medium, .large]) } }
    }
    private func capul(_ x: FacturaPrimita, _ trecuta: Bool) -> some View {
        VStack(spacing: 4) {
            SumaMare(suma: Bani(x.total).fara, marime: 52, moneda: x.moneda == "RON" ? "lei" : x.moneda, semn: x.total < 0 ? "−" : "").foregroundStyle(Color.scris)
            if let s = x.scadenta { Text("De plătit până pe \(ziuaDin(s))").foregroundStyle(Color.stins) }
            Chip(x.eticheta(depozit.azi, eInRegistru: trecuta), x.stare == "noua" && x.seCheltuie && !trecuta ? .urgent : .pal).padding(.top, 4)
        }.frame(maxWidth: .infinity).accessibilityElement(children: .combine)
    }
    private func linii(_ x: FacturaPrimita) -> some View {
        Section("Ce ai cumpărat") {
            ForEach(Array((x.linii ?? []).enumerated()), id: \.offset) { _, y in RandSuma(titlu: y.nume.isEmpty ? "Fără denumire" : y.nume, suma: Bani(y.valoare).text, detaliu: "\(Cantitate.text(y.cant)) \(y.um) × \(Bani(y.pret).text)".replacingOccurrences(of: "  ", with: " ")) }
            if let t = x.tva, t != 0 { RandSuma(titlu: "TVA din total", suma: Bani(t).text, detaliu: "Nu îl deduci, deci intră tot la cheltuieli") }
            if x.seCheltuie, x.plata.valoare != x.total { RandSuma(titlu: "De plătit acum", suma: x.plata.text, detaliu: "Fără avansul plătit deja", tare: true) }
            if let c = x.furnizor.cui, !c.isEmpty { LabeledContent("CUI", value: c) }
            if let a = x.furnizor.adresa, !a.isEmpty { LabeledContent("Adresa", value: a) }
            if x.original != false { LabeledContent("Sigiliul ANAF", value: "Păstrat") }
        }
    }
    private func documentul(_ x: FacturaPrimita, _ trecuta: Bool) -> some View {
        Section {
            if x.tip != "necitita" { rand("Deschide PDF", nil, "doc.richtext") { l.fa { pdf = try Temporare.scrie("Primita-\(id).pdf", try await depozit.cont.fisier("GET", "/primite/\(id)/pdf")) } } }
            if x.original == false { Text("Originalul e prea mare ca să îl păstrăm. Îl iei din SPV, în primele 60 de zile.").foregroundStyle(Color.stins) }
            else { rand("Originalul cu sigiliul ANAF", "Îl salvezi sau îl trimiți", "checkmark.seal") { l.fa { original = DeTrimis(adresa: try Temporare.scrie("Primita-\(id)-ANAF.zip", try await depozit.cont.fisier("GET", "/primite/\(id)/arhiva"))) } } }
            if !trecuta {
                if x.stare == "folosita" { rand("Nu e la cheltuieli, pune-o la noi", nil, "arrow.uturn.backward") { pune("noua") } }
                else if x.stare == "ascunsa" { rand("Arată din nou în listă", nil, "eye") { pune("noua") } }
                else { rand("Ascunde din listă", "Dacă nu e pentru activitate", "eye.slash") { pune("ascunsa") } }
            }
        } footer: { if let p = x.pana { Text("Se păstrează până pe \(ziuaDin(p)).") } }
    }
    private func rand(_ t: String, _ d: String?, _ s: String, _ fa: @escaping () -> Void) -> some View { Button(action: fa) { Rand(t, d, simbol: s, sageata: true) }.buttonStyle(.plain).disabled(l.merge).accessibilityIdentifier(t) }
    /// Plata e deja în registru; se vede care e și se mai poate trece o rată.
    private func laCheltuieli(_ x: FacturaPrimita, _ o: Operatiune) -> some View {
        Section {
            Rand("E la cheltuieli", "\(o.explicatie), \(o.data.text)", simbol: "checkmark.circle", nuanta: .bine, suma: o.suma.text)
            Button("Trece încă o plată", systemImage: "plus") { trece(x, nil) }.disabled(l.merge)
        } footer: { Text("Dacă o plătești în rate, treci și plata următoare.") }
    }
    @ViewBuilder private func platitaDeja(_ x: FacturaPrimita) -> some View {
        let p = depozit.evidenta.map { e in x.platiPotrivite(e.registru) { depozit.areDocument($0) } } ?? []
        if !p.isEmpty {
            Section { ForEach(p) { o in Button { trece(x, o) } label: { Rand(o.explicatie, "\(o.data.text), \(o.suma.text) lei", simbol: "banknote", sageata: true) }.buttonStyle(.plain).accessibilityIdentifier("plata-\(o.explicatie)") }.disabled(l.merge) }
            header: { Text("Ai plătit-o deja?") } footer: { Text("Au aceeași sumă și nu au factură. Alege plata și factura se atașează la ea.") }
        }
    }
    private func ia() async throws {
        let y: FacturaPrimita = try await depozit.cont.api("GET", "/primite/\(id)")
        // Ce categorie a avut ultima plată către același furnizor.
        if f == nil, let c = depozit.evidenta?.registru.operatiuni.last(where: { !$0.fel.esteIncasare && simplu($0.explicatie) == simplu(y.nume) })?.categorie { categorie = c }
        f = y
        // Plata poate fi salvată fără ca semnul să fi ajuns la server; atunci îl punem acum.
        if y.stare == "noua", let r = depozit.evidenta?.registru, y.inRegistru(r) != nil { f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: "folosita")) }
    }
    private func pune(_ s: String) { l.fa { f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: s)) } }
    private func trece(_ x: FacturaPrimita, _ o: Operatiune?) {
        guard abonament.acces else { oferta = true; return }
        l.fa {
            let b = try await depozit.cont.fisier("GET", "/primite/\(id)/pdf")
            // Într-o lună închisă registrul nu se mai schimbă; factura se poate atașa oricum.
            if let o, depozit.evidenta?.registru.sePoateModifica(o.id) != true { try depozit.salveazaPoza(b, id: o.id); f = try await depozit.cont.api("POST", "/primite/\(id)", corp: Stare(stare: "folosita")); l.mesaj = "Factura e atașată plății" }
            else { plata = Trecere(factura: x, pdf: b, veche: o, categorie: o == nil ? categorie : nil) }
        }
    }
}
private struct BaraPrimita: ViewModifier {
    let arata: Bool, merge: Bool, trece: () -> Void
    func body(content: Content) -> some View { if arata { content.baraJos { ButonPlin("Trece la cheltuieli", "checkmark", merge: merge, trece) } } else { content } }
}
