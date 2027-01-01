import SwiftUI
import EvidentaCore

struct Acasa: View {
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament

    var body: some View {
        if let e = depozit.evidenta {
            NavigationStack {
                if e.registru.operatiuni.isEmpty, depozit.netrimise.isEmpty, depozit.deIncasat.isEmpty { PrimaZi(evidenta: e) } else { plina(e) }
            }
        }
    }
    private func plina(_ e: Evidenta) -> some View {
        ScrollView {
            VStack(spacing: 0) {
                BaniiAnului(evidenta: e, an: depozit.an)
                VStack(alignment: .leading, spacing: 14) {
                    AnunturiAcasa()
                    DeFacut(evidenta: e)
                    CineEDator()
                    LunaDeLuna(evidenta: e, an: depozit.an)
                    PraguriAcasa(evidenta: e, an: depozit.an)
                    Urmeaza(evidenta: e)
                    Avertisment(e.textIncasari(an: depozit.an)).padding(.horizontal, 4)
                }.padding(16).background(Color.fond)
            }
        }
        // La tras în jos se vede tot cerneală, nu o dungă de alt fel.
        .background { VStack(spacing: 0) { Color.cerneala; Color.fond }.ignoresSafeArea() }
        .modifier(BaraAcasa(nume: e.nume, fond: .cerneala, azi: depozit.azi))
    }
}

/// Bara de sus a paginii Acasă: bulina deschide setările, lupa caută peste tot.
private struct BaraAcasa: ViewModifier {
    let nume: String, fond: Color, azi: Zi
    @Environment(Drum.self) private var drum
    func body(content: Content) -> some View {
        content
            .navigationTitle(nume).navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(fond, for: .navigationBar).toolbarBackgroundVisibility(.visible, for: .navigationBar).toolbarColorScheme(.dark, for: .navigationBar)
            .background { OraAlba().frame(width: 0, height: 0).accessibilityHidden(true) }
            .toolbar {
                // Data sub nume, în alb: subtitlul sistemului nu se citește pe fondul colorat.
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 1) { Text(nume).font(.headline).lineLimit(1); Text(azi.cuZiua).font(.caption).opacity(0.85) }.foregroundStyle(.white).accessibilityElement(children: .combine)
                }
                ToolbarItem(placement: .topBarLeading) {
                    Button { drum.foaie = .setari } label: { Initiala(nume: nume, latura: 36) }.accessibilityLabel("Setări")
                }.sharedBackgroundVisibility(.hidden)
                ToolbarItem(placement: .topBarTrailing) { Button("Caută", systemImage: "magnifyingglass") { drum.foaie = .cautare }.tint(.white) }
            }
    }
}
extension Zi {
    private static let zile = ["Luni", "Marți", "Miercuri", "Joi", "Vineri", "Sâmbătă", "Duminică"]
    var ziua: String { Zi.zile[ziuaSaptamanii - 1] }
    var cuZiua: String { "\(ziua), \(text)" }
    /// „12 ian”, cu anul doar când nu e cel de acum.
    func scurt(_ azi: Zi) -> String { "\(zi) \(lunaScurta)" + (an == azi.an || abs(numar - azi.numar) < 200 ? "" : " \(an)") }
}

/// Anul arătat pe Acasă și în Taxe.
struct AlegeAnul: View {
    let evidenta: Evidenta
    @Environment(Depozit.self) private var depozit
    var body: some View {
        @Bindable var d = depozit
        let ani = evidenta.ani(azi: d.azi)
        Picker("Anul", selection: $d.an) { ForEach(ani, id: \.self) { Text(String($0)).tag($0) } }.pickerStyle(.segmented).frame(width: ani.count > 2 ? 168 : 128)
    }
}

/// Ora și bateria rămân albe pe antetul închis, indiferent de tema telefonului. La plecarea de pe ecran, bara revine la ce era.
private struct OraAlba: UIViewControllerRepresentable {
    final class Martor: UIViewController {
        private var veche: UIBarStyle?
        override func viewWillAppear(_ animat: Bool) { super.viewWillAppear(animat); albeste() }
        override func viewDidAppear(_ animat: Bool) { super.viewDidAppear(animat); albeste() }
        override func viewWillDisappear(_ animat: Bool) {
            super.viewWillDisappear(animat)
            if let n = navigationController, let v = veche { n.navigationBar.barStyle = v; veche = nil; n.setNeedsStatusBarAppearanceUpdate() }
        }
        func albeste() {
            guard let n = navigationController, n.navigationBar.barStyle != .black else { return }
            veche = n.navigationBar.barStyle; n.navigationBar.barStyle = .black; n.setNeedsStatusBarAppearanceUpdate()
        }
    }
    func makeUIViewController(context: Context) -> Martor { let m = Martor(); m.view.isUserInteractionEnabled = false; m.view.backgroundColor = .clear; return m }
    func updateUIViewController(_ m: Martor, context: Context) { m.albeste() }
}

// MARK: Banii anului

/// Pătratul împărțit după bani: sus ce rămâne, jos taxele și cheltuielile.
private struct BaniiAnului: View {
    let evidenta: Evidenta, an: Int
    var body: some View {
        let s = evidenta.situatie(an: an), t = evidenta.taxe(an: an)
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    SumaMare(suma: s.venitBrut, marime: 33)
                    Text("încasați în \(String(an))").font(.subheadline.weight(.semibold)).foregroundStyle(Color(hex: "#c9cdf0"))
                }.foregroundStyle(.white).accessibilityElement(children: .combine)
                Spacer(minLength: 0)
                AlegeAnul(evidenta: evidenta).environment(\.colorScheme, .dark)
            }.padding(.horizontal, 4)
            if evidenta.profil.regim == .real { real(s, t?.total ?? .zero) } else { norma(s.venitBrut, t) }
        }
        .padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 18).frame(maxWidth: .infinity, alignment: .leading).background(Color.cerneala)
    }

    private func real(_ s: SituatieAnuala, _ taxe: Bani) -> some View {
        let ramas = s.venitNet - taxe, chelt = s.cheltuieliDeductibile
        // Înălțimile și lățimile sunt după bani, cu un minim ca textul să încapă.
        let total = Double(max(1, ramas.fara.valoare + taxe.valoare + chelt.valoare))
        let sus = min(230, max(140, 326 * Double(ramas.fara.valoare) / total)), jos = min(186, max(124, 326 - sus))
        let peLat = min(0.64, max(0.4, Double(taxe.valoare) / Double(max(1, taxe.valoare + chelt.valoare))))
        return VStack(spacing: 0) {
            Felie(suma: ramas, din: ramas < .zero ? .zero : s.venitBrut, text: ramas < .zero ? "minus după taxe" : "îți rămân după taxe", marime: 56, fond: .cobalt, scris: .white, inaltime: sus)
            ImpartitPeLat(parte: peLat) {
                Felie(suma: taxe, din: ramas < .zero ? .zero : s.venitBrut, text: "pui deoparte pentru taxe", marime: 31, fond: .portocaliu, scris: .cerneala, inaltime: jos)
                Felie(suma: chelt, din: ramas < .zero ? .zero : s.venitBrut, text: "cheltuieli deductibile", marime: 22, fond: .pal, scris: .cerneala, inaltime: jos)
            }
        }.clipShape(.rect(cornerRadius: 22))
    }

    /// La normă contează cât ai încasat față de plafon, iar taxele sunt o sumă fixă.
    private func norma(_ brut: Bani, _ t: RezultatTaxe?) -> some View {
        // Curs mediu estimat, până când BNR publică media anului.
        let plafon = Bani.lei(130_000), parte = max(0, Double(brut.valoare) / Double(plafon.valoare))
        return VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 10) {
                Text("\(String(Int((parte * 100).rounded())))% din plafonul de 25.000 euro").font(.title3.weight(.heavy))
                GeometryReader { z in ZStack(alignment: .leading) { Capsule().fill(.white.opacity(0.25)); Capsule().fill(Color.portocaliu).frame(width: z.size.width * min(1, parte)) } }.frame(height: 12).accessibilityHidden(true)
                Text("La un curs estimat de 5,20. Peste el treci la sistem real anul următor.").font(.subheadline)
            }.foregroundStyle(.white).padding(18).frame(maxWidth: .infinity, minHeight: 140, alignment: .bottomLeading).background(Color.cobalt).accessibilityElement(children: .combine)
            Group {
                if let t { Felie(suma: t.total, din: .zero, text: "taxe pe an, estimate", marime: 31, fond: .portocaliu, scris: .cerneala, inaltime: 110) }
                else { Text("Adaugă norma pe \(String(an)) din Setări, la Activitatea, ca să vezi taxele.").font(.subheadline.weight(.semibold)).foregroundStyle(Color.cerneala).padding(18).frame(maxWidth: .infinity, alignment: .leading).background(Color.portocaliu) }
            }
        }.clipShape(.rect(cornerRadius: 22))
    }
}

private struct Felie: View {
    let suma: Bani, din: Bani, text: String, marime: CGFloat, fond: Color, scris: Color, inaltime: Double
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if din > .zero { Text(procent).font(.footnote.weight(.bold)) }
            Spacer(minLength: 8)
            SumaMare(suma: suma, marime: marime)
            Text(text).font(.subheadline.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
        }
        .foregroundStyle(scris).padding(.horizontal, 16).padding(.vertical, 15)
        .frame(maxWidth: .infinity, minHeight: inaltime, maxHeight: .infinity, alignment: .leading).background(fond)
        .accessibilityElement(children: .combine)
    }
    private var procent: String {
        let p = (Double(suma.valoare) / Double(din.valoare) * 1000).rounded() / 10
        return String(p).replacingOccurrences(of: ".", with: ",") + "%"
    }
}

// MARK: Cartelele

/// Abonamentul și încasările noi din Oblio: apar doar când e ceva de spus.
private struct AnunturiAcasa: View {
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament
    var body: some View {
        if let s = depozit.cont.stare, let x = Abonare.anunt(s.abonare, anual: s.anual, seOpreste: s.seOpreste, ramas: ramas(s.abonare == .proba ? s.seTaxeaza ?? s.accesPana : s.accesPana), candva: candva(s.seTaxeaza ?? 0)) {
            anunt(x.titlu, x.text, "hourglass", "anunt-abonament") { abonament.arataOferta = true }
        }
        if let i = depozit.noiOblio {
            let noi = i.propuneri.filter { $0.stare == .noua }
            anunt(noi.count == 1 ? "O încasare nouă în Oblio" : "Încasări noi în Oblio: \(noi.count)", "\(noi.reduce(Bani.zero) { $0 + $1.suma }.text) lei. Verifică și adaugă.", "arrow.down.to.line", "anunt-oblio") { drum.cuAcces(abonament, .oblio) }
        }
    }
    private func anunt(_ titlu: String, _ text: String, _ simbol: String, _ id: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            Rand(titlu, text, simbol: simbol, nuanta: .plin, sageata: true).padding(16).background(Color.palid, in: .rect(cornerRadius: 20)).contentShape(.rect)
        }.buttonStyle(.plain).accessibilityIdentifier(id)
    }
}

/// Facturile neplătite, cele mai întârziate primele.
private struct CineEDator: View {
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament
    var body: some View {
        if depozit.facturi != nil || depozit.facturare?.gata == true { lista(depozit.deIncasat) }
        else if depozit.cont.pornit {
            Cartela {
                Button { abonament.cuAcces { drum.facturi(.emise) } } label: { Rand("Facturile tale", "Fă facturi cu seria, sigla și culoarea ta.", simbol: "doc.badge.plus", sageata: true).randCartela(linie: false) }.buttonStyle(.plain).accessibilityIdentifier("anunt-facturi")
            }
        }
    }
    private func lista(_ toate: [FacturaDeIncasat]) -> some View {
        let l = toate.filter { $0.deLuat > .zero }.sorted { ($0.intarziere(depozit.azi), $1.scadenta?.numar ?? .max) > ($1.intarziere(depozit.azi), $0.scadenta?.numar ?? .max) }
        return Cartela {
            TitluCartela("Cine îți e dator") { Button("Toate") { abonament.cuAcces { drum.facturi(.emise) } }.font(.subheadline.weight(.bold)).frame(minHeight: 30).accessibilityLabel("Toate facturile").accessibilityIdentifier("anunt-facturi") }
            if l.isEmpty { Text("Toate facturile sunt plătite.").foregroundStyle(Color.stins).randCartela() }
            ForEach(l.prefix(4)) { f in NavigationLink { FacturaDeschisa(id: f.id) } label: { rand(f) }.buttonStyle(.plain).accessibilityIdentifier("dator-\(f.id)") }
            if !l.isEmpty { RandSuma(titlu: l.count > 4 ? "De încasat, din " + numarat(l.count, "o factură", "facturi") : "De încasat", suma: FacturaDeIncasat.totalLei(l).text, tare: true).randCartela().accessibilityIdentifier("de-incasat") }
        }
    }
    private func rand(_ f: FacturaDeIncasat) -> some View {
        let z = f.intarziere(depozit.azi)
        return Rand(f.client, f.document + (z > 0 ? "" : f.scadenta.map { ", până pe \($0.scurt(depozit.azi))" } ?? ""), suma: f.deLuat.text + (f.inLei ? "" : " \(f.moneda)")) {
            if z > 0 { Chip("Întârzie \(zile(z))").padding(.top, 3) }
        }.randCartela()
    }
}

/// Încasat și cheltuit în fiecare lună. Apăsarea unei luni o deschide în registru.
private struct LunaDeLuna: View {
    let evidenta: Evidenta, an: Int
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    var body: some View {
        let l = evidenta.peLuni(an: an), m = Double(max(1, l.map { max($0.incasat.valoare, $0.cheltuit.valoare) }.max() ?? 1))
        Cartela {
            TitluCartela("Lună de lună") { HStack(spacing: 12) { legenda("încasat", .grafic); legenda("cheltuit", .serie2) }.accessibilityHidden(true) }
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(0..<12, id: \.self) { i in luna(i, l[i].incasat, l[i].cheltuit, m) }
            }.padding(.horizontal, 12).padding(.bottom, 12)
        }
    }
    private func legenda(_ t: String, _ c: Color) -> some View { HStack(spacing: 5) { RoundedRectangle(cornerRadius: 3).fill(c).frame(width: 10, height: 10); Text(t).font(.footnote).foregroundStyle(Color.stins) } }
    private func luna(_ i: Int, _ inc: Bani, _ ch: Bani, _ maxim: Double) -> some View {
        let acum = an == depozit.azi.an && i == depozit.azi.luna - 1
        func h(_ b: Bani) -> CGFloat { b <= .zero ? 2 : max(3, 96 * Double(b.valoare) / maxim) }
        return Button { drum.registru(an, i + 1) } label: {
            VStack(spacing: 8) {
                HStack(alignment: .bottom, spacing: 2) {
                    UnevenRoundedRectangle(topLeadingRadius: 4, topTrailingRadius: 4).fill(Color.grafic).frame(width: 11, height: h(inc))
                    UnevenRoundedRectangle(topLeadingRadius: 3, topTrailingRadius: 3).fill(Color.serie2).frame(width: 6, height: h(ch))
                }.frame(height: 96, alignment: .bottom)
                Text(Zi.luni[i].prefix(1).uppercased()).font(.system(size: 12, weight: acum ? .heavy : .semibold)).foregroundStyle(acum ? Color.scris : Color.stins)
            }.frame(maxWidth: .infinity).contentShape(.rect)
        }.buttonStyle(.plain).accessibilityLabel("\(Zi.luni[i]): \(inc.text) lei încasat, \(ch.text) lei cheltuit")
    }
}

private struct PraguriAcasa: View {
    let evidenta: Evidenta, an: Int
    var body: some View {
        Cartela {
            TitluCartela("Praguri pe \(String(an))")
            VStack(spacing: 16) { ForEach(evidenta.toatePragurile(an: an)) { x in RandPrag(titlu: x.titlu, procent: x.procent, detaliu: x.detaliu, parte: x.parte) } }.padding(.horizontal, 18).padding(.bottom, 16)
        }
    }
}
extension Evidenta {
    /// CAS, CASS și TVA. La normă, plafonul de 25.000 euro e deja sus, în pătrat.
    func toatePragurile(an: Int) -> [PragTaxe] { praguriTaxe(an: an) + [pragTVA(an: an)] }
}

private struct Urmeaza: View {
    let evidenta: Evidenta
    @Environment(Depozit.self) private var depozit
    var body: some View {
        let l = depozit.termene.filter { $0.fel != .evidentaFiscala && !evidenta.esteGata($0) }.prefix(2)
        Cartela {
            TitluCartela("Urmează") { NavigationLink { TermeneView() } label: { Text("Toate").font(.subheadline.weight(.bold)).foregroundStyle(Color.accent).frame(minHeight: 30) }.accessibilityLabel("Toate termenele").accessibilityIdentifier("toate-termenele") }
            ForEach(Array(l), id: \.cheie) { x in
                NavigationLink { GhidTermen(termen: x) } label: { RandTermen(termen: x, azi: depozit.azi, evidenta: evidenta, sageata: true).randCartela() }.buttonStyle(.plain)
            }
        }
    }
}

// MARK: Prima zi

/// Nimic în registru încă: cele patru porniri.
private struct PrimaZi: View {
    let evidenta: Evidenta
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament
    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Bine ai venit").font(.system(.largeTitle, weight: .heavy)).tracking(-1).accessibilityAddTraits(.isHeader)
                    Text("Pune prima încasare și vezi pe loc cât îți rămâne și cât pui deoparte pentru taxe.").font(.body)
                }.foregroundStyle(.white).padding(.horizontal, 20).padding(.top, 16).padding(.bottom, 28).frame(maxWidth: .infinity, alignment: .leading).background(Color.cobalt)
                VStack(alignment: .leading, spacing: 12) {
                    AnunturiAcasa()
                    pornire("Fotografiază un bon", "Suma și data se citesc singure", "camera", true) { drum.foaie = .adauga(plata: true, foto: true) }
                    pornire("Fă prima factură", "Clientul vine după CUI", "doc.badge.plus") { drum.facturaNoua(depozit, abonament) }
                    pornire("Scrie o încasare", "Durează câteva secunde", "plus") { drum.foaie = .adauga(plata: false, foto: false) }
                    pornire("Pune extrasul bancar", "CSV, XML sau MT940", "building.columns") { drum.cuAcces(abonament, .extras) }
                    Avertisment("Ai mai lucrat în Oblio? Încasările se aduc din Setări.").padding(.horizontal, 4)
                    Urmeaza(evidenta: evidenta)
                }.padding(16).background(Color.fond)
            }
        }
        .background { VStack(spacing: 0) { Color.cobalt; Color.fond }.ignoresSafeArea() }
        .modifier(BaraAcasa(nume: evidenta.nume, fond: .cobalt, azi: depozit.azi))
    }
    private func pornire(_ t: String, _ d: String, _ s: String, _ tare: Bool = false, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            HStack(spacing: 15) {
                Image(systemName: s).font(.title3.weight(.semibold)).foregroundStyle(tare ? Color.cerneala : Color.scris).frame(width: 52, height: 52).background(tare ? Color.white : Color.palid, in: .rect(cornerRadius: 15))
                VStack(alignment: .leading, spacing: 2) { Text(t).font(.headline.weight(.bold)); Text(d).font(.subheadline).opacity(0.8) }.multilineTextAlignment(.leading)
                Spacer(minLength: 4); Image(systemName: "chevron.right").font(.footnote.weight(.bold))
            }
            .foregroundStyle(tare ? Color.cerneala : Color.scris).padding(18).frame(minHeight: 88).background(tare ? Color.portocaliu : Color.card, in: .rect(cornerRadius: 20))
            .overlay { if !tare { RoundedRectangle(cornerRadius: 20).strokeBorder(Color.linie) } }.contentShape(.rect)
        }.buttonStyle(.plain)
    }
}

// MARK: Ce adaugi?

struct CeAdaugi: View {
    @Environment(Depozit.self) private var depozit
    @Environment(Drum.self) private var drum
    @Environment(Abonament.self) private var abonament
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Ce adaugi?").font(.title2.weight(.heavy)).accessibilityAddTraits(.isHeader)
                Button { deschide(.adauga(plata: true, foto: true)) } label: {
                    HStack(spacing: 16) {
                        Image(systemName: "camera").font(.title2.weight(.semibold)).frame(width: 56, height: 56).background(.white, in: .rect(cornerRadius: 16))
                        VStack(alignment: .leading, spacing: 2) { Text("Fotografiază un bon").font(.title3.weight(.heavy)); Text("Se completează singur") }.multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                    }.foregroundStyle(Color.cerneala).padding(20).background(Color.portocaliu, in: .rect(cornerRadius: 20)).contentShape(.rect)
                }.buttonStyle(.plain).accessibilityIdentifier("ce-foto")
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible())], spacing: 12) {
                    tigla("Factură nouă", "doc.badge.plus") { drum.facturaNoua(depozit, abonament) }
                    tigla("Încasare", "arrow.down.to.line") { deschide(.adauga(plata: false, foto: false)) }
                    tigla("Plată", "banknote") { deschide(.adauga(plata: true, foto: false)) }
                    tigla("Extras bancar", "building.columns") { drum.cuAcces(abonament, .extras) }
                }
            }.padding(20).padding(.top, 10)
        }
        .scrollBounceBehavior(.basedOnSize).background(Color.card.ignoresSafeArea())
        .presentationDetents([.height(470), .large]).presentationDragIndicator(.visible)
    }
    private func deschide(_ f: Foaie) { drum.apoi { drum.foaie = f } }
    private func tigla(_ t: String, _ s: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            VStack(alignment: .leading, spacing: 14) {
                Image(systemName: s).font(.title3.weight(.semibold)).foregroundStyle(Color.accent).frame(width: 46, height: 46).background(Color.card, in: .rect(cornerRadius: 14))
                Text(t).font(.body.weight(.bold)).foregroundStyle(Color.scris)
            }.padding(16).frame(maxWidth: .infinity, minHeight: 114, alignment: .leading).background(Color.card2, in: .rect(cornerRadius: 20)).contentShape(.rect)
        }.buttonStyle(.plain).accessibilityIdentifier("ce-\(t)")
    }
}
