import SwiftUI
import EvidentaCore

struct Acasa: View {
    @Environment(Depozit.self) private var depozit
    @State private var setari = false
    @State private var oblio = false
    @State private var facturi = false
    @Environment(Abonament.self) private var abonament

    var body: some View {
        if let e = depozit.evidenta {
            let s = e.situatie(an: depozit.an), t = e.taxe(an: depozit.an)
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 20) {
                        if e.profil.regim == .real { real(s, t?.total ?? .zero) } else { norma(e, s.venitBrut, t) }
                        if let s = depozit.cont.stare { anuntAbonament(s) }
                        if let i = depozit.noiOblio { anuntOblio(i) }
                        if depozit.facturi != nil || depozit.facturare?.gata == true { anuntFacturi(depozit.deIncasat) }
                        else if depozit.cont.pornit { anunt("Facturile tale", "Fă facturi cu seria, sigla și culoarea ta.", "anunt-facturi") { abonament.cuAcces { facturi = true } } }
                        DeFacut(evidenta: e)
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Urmează").font(.title3.bold())
                            ForEach(Array(urmatoarele(e).prefix(2)), id: \.cheie) { x in NavigationLink { GhidTermen(termen: x) } label: { RandTermen(termen: x, azi: depozit.azi) }.buttonStyle(.plain) }
                        }.padding(.horizontal, 20)
                    }.padding(.bottom, 20)
                }
                .ignoresSafeArea(edges: .top)
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) { Button("Setări", systemImage: "gearshape") { setari = true } }
                }
                .sheet(isPresented: $setari) { SetariView() }
                .sheet(isPresented: $oblio) { OblioView() }
                .sheet(isPresented: $facturi) { FacturiView() }
            }
        }
    }

    private func anuntOblio(_ i: ImportOblio) -> some View {
        let noi = i.propuneri.filter { $0.stare == .noua }
        return anunt(noi.count == 1 ? "O încasare nouă în Oblio" : "Încasări noi în Oblio: \(noi.count)", "\(noi.reduce(Bani.zero) { $0 + $1.suma }.text) lei. Verifică și adaugă.", "anunt-oblio") { abonament.cuAcces { oblio = true } }
    }
    private func anuntFacturi(_ l: [FacturaDeIncasat]) -> some View {
        let tarzie = l.filter { $0.dinRegistru == nil && $0.intarziere(depozit.azi) > 0 }.max { $0.intarziere(depozit.azi) < $1.intarziere(depozit.azi) }
        let titlu = l.isEmpty ? "Facturile tale" : "De încasat: \(FacturaDeIncasat.totalLei(l).text) lei"
        let text = tarzie.map { "\($0.client) întârzie \(zile($0.intarziere(depozit.azi)))" } ?? (l.isEmpty ? "Toate sunt plătite. Emite una nouă." : l.count == 1 ? "O factură neplătită încă" : "\(l.count) facturi neplătite încă")
        return anunt(titlu, text, "anunt-facturi") { abonament.cuAcces { facturi = true } }
    }
    @ViewBuilder private func anuntAbonament(_ s: StareCont) -> some View {
        if let x = Abonare.anunt(s.abonare, anual: s.anual, seOpreste: s.seOpreste, ramas: ramas(s.abonare == .proba ? s.seTaxeaza ?? s.accesPana : s.accesPana), candva: candva(s.seTaxeaza ?? 0)) { anunt(x.titlu, x.text, "anunt-abonament") { abonament.arataOferta = true } }
    }
    private func anunt(_ titlu: String, _ text: String, _ id: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            HStack {
                VStack(alignment: .leading, spacing: 3) { Text(titlu).font(.headline); Text(text).font(.subheadline) }
                Spacer(); Image(systemName: "chevron.right").font(.headline)
            }
            .foregroundStyle(Color.cerneala).padding(16).background(Color.pal, in: .rect(cornerRadius: 18)).contentShape(.rect)
        }
        .buttonStyle(.plain).padding(.horizontal, 20).accessibilityIdentifier(id)
    }

    private func urmatoarele(_ e: Evidenta) -> [Termen] {
        (e.termene(anVenit: depozit.azi.an - 1) + e.termene(anVenit: depozit.azi.an)).filter { $0.data >= depozit.azi && $0.fel != .evidentaFiscala && !e.esteGata($0) }.sorted { $0.data < $1.data }
    }

    @ViewBuilder private func real(_ s: SituatieAnuala, _ taxe: Bani) -> some View {
        let ramas = s.venitNet - taxe
        VStack(spacing: 0) {
            banda(ramas, ramas < .zero ? "minus după taxe" : "îți rămân după taxe", 70, .cobalt, .white, 300, sus: true)
            banda(taxe, "pui deoparte pentru taxe", 42, .portocaliu, .cerneala, 124)
            banda(s.cheltuieliDeductibile, "cheltuieli deductibile", 30, .pal, .cerneala, 88)
            banda(s.venitBrut, "încasați de firmă în \(String(depozit.an))", 42, Color(.secondarySystemBackground), .primary, 124)
        }
        subBenzi
    }

    private func banda(_ b: Bani, _ l: String, _ marime: CGFloat, _ fond: Color, _ text: Color, _ h: CGFloat, sus: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            if sus { Text("\(depozit.evidenta?.nume ?? ""), \(String(depozit.an))").font(.title3.bold()).padding(.top, 116); Spacer(minLength: 12) }
            SumaMare(suma: b, marime: marime)
            Text(l).fontWeight(.medium)
        }
        .monospacedDigit().foregroundStyle(text)
        .padding(.horizontal, 20).padding(.vertical, 14)
        .frame(maxWidth: .infinity, minHeight: h, alignment: .bottomLeading).background(fond)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private func norma(_ e: Evidenta, _ brut: Bani, _ t: RezultatTaxe?) -> some View {
        // Curs mediu estimat, până când BNR publică media anului.
        let plafon = Bani.lei(130_000), parte = min(1, Double(brut.valoare) / Double(plafon.valoare))
        VStack(spacing: 0) {
            banda(brut, "încasați în \(String(depozit.an))", 64, .cobalt, .white, 260, sus: true)
            VStack(alignment: .leading, spacing: 8) {
                ProgressView(value: parte).tint(.portocaliu).scaleEffect(y: 3).padding(.vertical, 6)
                Text("\(Int((parte * 100).rounded()))% din plafonul de 25.000 euro, la un curs estimat de 5,20. Peste el treci la sistem real anul următor.").font(.subheadline)
            }.padding(20).foregroundStyle(.white).background(Color.cobalt)
        }
        VStack(spacing: 12) {
            if let t { RandSuma(titlu: "Taxe pe an, estimate", suma: "\(t.total.text) lei", tare: true) }
            else { Avertisment("Adaugă norma pe \(String(depozit.an)) din Setări ca să vezi taxele.") }
        }.padding(.horizontal, 20)
        subBenzi
    }
    private var subBenzi: some View { Text(depozit.evidenta?.textIncasari(an: depozit.an) ?? "").font(.subheadline).foregroundStyle(.secondary).padding(.horizontal, 20) }
}
