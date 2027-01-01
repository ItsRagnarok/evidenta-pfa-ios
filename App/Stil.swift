import SwiftUI
import EvidentaCore

extension Color {
    // La fel ziua și noaptea.
    static let cobalt = Color(red: 0.137, green: 0.216, blue: 0.878)
    static let portocaliu = Color(red: 1, green: 0.58, blue: 0.278)
    static let pal = Color(red: 0.875, green: 0.894, blue: 1)
    static let cerneala = Color(red: 0.067, green: 0.075, blue: 0.169)
    // După aspectul telefonului: întâi luminos, apoi întunecat.
    static let fond = tema(0xf3f4fa, 0x15172b)
    static let card = tema(0xffffff, 0x1f2240)
    static let card2 = tema(0xeceef7, 0x2b2f52)
    static let linie = tema(0xe0e3ef, 0x343860)
    static let scris = tema(0x11132b, 0xf4f5ff)
    static let stins = tema(0x5b5e77, 0xb1b5d6)
    static let accent = tema(0x2337e0, 0xaab4ff)
    static let palid = tema(0xdfe4ff, 0x2f3670)
    static let rosu = tema(0xc40d1e, 0xff8f8f)
    static let verde = tema(0x0b6b3a, 0x7be3a6)
    static let verdePal = tema(0xdcf3e5, 0x173d2c)
    static let atentie = tema(0x8a4200, 0xffc08f)
    static let atentiePal = tema(0xffe6d3, 0x4a2c17)
    static let grafic = tema(0x2337e0, 0x8f9cff)
    static let serie2 = tema(0x9aa6f7, 0x66719f)

    private static func tema(_ zi: UInt32, _ noapte: UInt32) -> Color {
        Color(uiColor: UIColor { t in t.userInterfaceStyle == .dark ? UIColor(rgb: noapte) : UIColor(rgb: zi) })
    }
    init(hex: String) { self.init(uiColor: UIColor(rgb: UInt32(hex.dropFirst(), radix: 16) ?? 0)) }
}
extension UIColor {
    convenience init(rgb v: UInt32) { self.init(red: CGFloat(v >> 16 & 255) / 255, green: CGFloat(v >> 8 & 255) / 255, blue: CGFloat(v & 255) / 255, alpha: 1) }
}

extension Bani {
    /// Fără zecimale, pentru cifrele mari.
    var lei: String { String(rotunjitLaLeu.text.dropLast(3)) }
    var fara: Bani { Bani(abs(valoare)) }
}
func mareLa(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }

/// Sumă mare cu banii scriși mai mic: nimic nu se rotunjește pe ecran.
struct SumaMare: View {
    let suma: Bani, marime: CGFloat
    var moneda = "lei"
    var semn = ""
    /// Crește cu textul mărit din telefon, dar nu cât să nu mai încapă.
    @ScaledMetric(relativeTo: .title2) private var scara: CGFloat = 1
    var body: some View {
        let p = suma.text.split(separator: ","), m = marime * min(scara, 1.3)
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text(semn + String(p[0])).font(.system(size: m, weight: .heavy)).tracking(-m * 0.035)
            Text("," + String(p[1])).font(.system(size: max(12, m * 0.45), weight: .heavy))
            Text(" " + moneda).font(.system(size: max(12, m * (marime > 40 ? 0.36 : 0.45)), weight: .bold))
        }
        .lineLimit(1).minimumScaleFactor(0.5).monospacedDigit()
        .accessibilityElement(children: .ignore).accessibilityLabel(semn + suma.text + " " + moneda).accessibilityAddTraits(.isStaticText)
    }
}

/// Buton doar cu simbol, cu toată zona de 44 de puncte apăsabilă, nu doar desenul.
struct ButonSimbol: View {
    let titlu: String, simbol: String, actiune: () -> Void
    init(_ titlu: String, _ simbol: String, _ actiune: @escaping () -> Void) { self.titlu = titlu; self.simbol = simbol; self.actiune = actiune }
    var body: some View {
        Button(action: actiune) { Image(systemName: simbol).font(.headline).frame(width: 44, height: 44).contentShape(.rect) }.accessibilityLabel(titlu)
    }
}

struct RandSuma: View {
    let titlu: String, suma: String
    var detaliu: String?
    var tare = false
    /// Valoarea nu e de scris sau de copiat, deci e mai ștearsă decât numele.
    var stinsa = false
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text(titlu).fontWeight(tare ? .bold : .regular)
                if let detaliu { Text(detaliu).font(.footnote).foregroundStyle(Color.stins) }
            }
            Spacer(minLength: 12)
            Text(suma).fontWeight(tare ? .bold : .semibold).monospacedDigit().foregroundStyle(stinsa ? Color.stins : .scris).multilineTextAlignment(.trailing)
        }
        .accessibilityElement(children: .combine)
    }
}

struct Avertisment: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Label(text, systemImage: "info.circle").font(.footnote).foregroundStyle(Color.stins).frame(maxWidth: .infinity, alignment: .leading) }
}

extension View {
    func alertaEroare(_ e: Binding<String?>) -> some View { alerta("Nu s-a salvat", e) }
    /// Un mesaj cu un singur buton. Aceeași formă peste tot.
    func alerta(_ titlu: String, _ e: Binding<String?>) -> some View {
        alert(titlu, isPresented: Binding(get: { e.wrappedValue != nil }, set: { if !$0 { e.wrappedValue = nil } })) {
            Button("OK", role: .cancel) {}
        } message: { Text(e.wrappedValue ?? "") }
    }
}

// MARK: Butoane

/// Butoanele aplicației: 52 de puncte înălțime, colțuri de 15.
struct StilButon: ButtonStyle {
    enum Fel { case plin, portocaliu, contur, alb, rosu, text }
    let fel: Fel
    var intins = true
    init(_ fel: Fel = .plin, intins: Bool = true) { self.fel = fel; self.intins = intins }
    @Environment(\.isEnabled) private var activ
    func makeBody(configuration c: Configuration) -> some View {
        c.label.font(.body.weight(.bold)).multilineTextAlignment(.center)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .frame(maxWidth: intins ? .infinity : nil, minHeight: fel == .text ? 44 : 52)
            .foregroundStyle(culoare).background(fundal, in: .rect(cornerRadius: 15))
            .overlay { if fel == .contur { RoundedRectangle(cornerRadius: 15).strokeBorder(Color.linie) } }
            .contentShape(.rect(cornerRadius: 15))
            .opacity(!activ ? 0.45 : c.isPressed ? 0.7 : 1)
    }
    private var culoare: Color {
        switch fel {
        case .plin: .white
        case .portocaliu, .alb: .cerneala
        case .contur: .scris
        case .rosu: .white
        case .text: .accent
        }
    }
    private var fundal: Color {
        switch fel {
        case .plin: .cobalt
        case .portocaliu: .portocaliu
        case .contur: .card
        case .alb: .white
        case .rosu: Color(hex: "#c40d1e")
        case .text: .clear
        }
    }
}

/// Un buton care arată că lucrează cât așteaptă serverul.
struct ButonPlin: View {
    let titlu: String, simbol: String?, fel: StilButon.Fel, merge: Bool, id: String?, actiune: () -> Void
    init(_ titlu: String, _ simbol: String? = nil, fel: StilButon.Fel = .plin, merge: Bool = false, id: String? = nil, _ actiune: @escaping () -> Void) { self.titlu = titlu; self.id = id; self.simbol = simbol; self.fel = fel; self.merge = merge; self.actiune = actiune }
    var body: some View {
        Button(action: actiune) {
            if merge { ProgressView().tint(fel == .plin || fel == .rosu ? Color.white : Color.scris) }
            else if let simbol { Label(titlu, systemImage: simbol) }
            else { Text(titlu) }
        }
        .buttonStyle(StilButon(fel)).disabled(merge).accessibilityLabel(titlu).accessibilityIdentifier(id ?? titlu)
    }
}

extension View {
    /// Fondul aplicației sub o listă sau un formular al sistemului.
    func fondulListei() -> some View { scrollContentBackground(.hidden).background(Color.fond).headerProminence(.increased).contentMargins(.top, 8, for: .scrollContent) }
    /// O adresă de email stă pe un rând: se scurtează la mijloc, nu se rupe cu cratimă.
    func adresa() -> some View { lineLimit(1).truncationMode(.middle).minimumScaleFactor(0.8) }
    /// Acțiunea principală, jos, la degetul mare. Stă deasupra tastaturii, iar bara de file se dă la o parte.
    func baraJos<C: View>(@ViewBuilder _ continut: () -> C) -> some View {
        safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 0) {
                Rectangle().fill(Color.linie).frame(height: 1)
                HStack(spacing: 10) { continut() }.padding(.horizontal, 16).padding(.vertical, 12)
            }
            .background(Color.card.ignoresSafeArea(edges: .bottom))
        }.toolbar(.hidden, for: .tabBar)
    }
    /// Cartela: fondul, conturul și colțurile comune.
    func cartela() -> some View {
        frame(maxWidth: .infinity, alignment: .leading).background(Color.card).clipShape(.rect(cornerRadius: 20))
            .overlay { RoundedRectangle(cornerRadius: 20).strokeBorder(Color.linie) }
    }
}

// MARK: Piese

struct Cartela<C: View>: View {
    private let continut: C
    init(@ViewBuilder _ continut: () -> C) { self.continut = continut() }
    var body: some View { VStack(alignment: .leading, spacing: 0) { continut }.cartela() }
}
struct Linie: View { var body: some View { Rectangle().fill(Color.linie).frame(height: 1).accessibilityHidden(true) } }

struct TitluCartela<D: View>: View {
    private let titlu: String, dreapta: D
    init(_ titlu: String, @ViewBuilder _ dreapta: () -> D) { self.titlu = titlu; self.dreapta = dreapta() }
    var body: some View {
        HStack(spacing: 10) {
            Text(titlu).font(.headline.weight(.bold)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
            Spacer(minLength: 8)
            dreapta
        }.padding(.horizontal, 18).padding(.top, 15).padding(.bottom, 10)
    }
}
extension TitluCartela where D == EmptyView { init(_ titlu: String) { self.init(titlu) { EmptyView() } } }

/// Titlul unei secțiuni din listă, cu ceva în dreapta.
struct CapSectiune<D: View>: View {
    private let titlu: String, dreapta: D
    init(_ titlu: String, @ViewBuilder _ dreapta: () -> D) { self.titlu = titlu; self.dreapta = dreapta() }
    var body: some View { HStack(spacing: 10) { Text(titlu); Spacer(minLength: 8); dreapta }.textCase(nil) }
}

/// Culoarea unei etichete sau a unui pătrat cu simbol.
enum Nuanta {
    case urgent, pal, neutru, bine, atentie, plin
    var fond: Color { switch self { case .urgent: .portocaliu; case .pal: .palid; case .neutru: .card2; case .bine: .verdePal; case .atentie: .atentiePal; case .plin: .cobalt } }
    var scris: Color { switch self { case .urgent: .cerneala; case .pal, .neutru: Color.scris; case .bine: .verde; case .atentie: Color.atentie; case .plin: .white } }
}
/// Etichetele stau una lângă alta; dacă nu încap pe rând, una sub alta, ca niciuna să nu se rupă.
struct Etichete<C: View>: View {
    private let continut: C
    init(@ViewBuilder _ continut: () -> C) { self.continut = continut() }
    var body: some View { ViewThatFits(in: .horizontal) { HStack(spacing: 6) { continut }.lineLimit(1); VStack(alignment: .leading, spacing: 4) { continut } } }
}
struct Chip: View {
    let text: String, nuanta: Nuanta
    init(_ text: String, _ nuanta: Nuanta = .urgent) { self.text = text; self.nuanta = nuanta }
    var body: some View { Text(text).font(.caption.weight(.bold)).foregroundStyle(nuanta.scris).padding(.horizontal, 9).padding(.vertical, 3).background(nuanta.fond, in: .rect(cornerRadius: 8)) }
}
struct Patrat: View {
    let simbol: String
    var nuanta = Nuanta.pal
    var latura: CGFloat = 44
    var body: some View { Image(systemName: simbol).font(.system(size: latura * 0.42, weight: .semibold)).foregroundStyle(nuanta.scris).frame(width: latura, height: latura).background(nuanta.fond, in: .rect(cornerRadius: latura * 0.29)).accessibilityHidden(true) }
}
struct Initiala: View {
    let nume: String
    var latura: CGFloat = 44
    var fond = Color.portocaliu, scris = Color.cerneala
    var body: some View { Text(nume.trimmingCharacters(in: .whitespaces).prefix(1).uppercased()).font(.system(size: latura * 0.42, weight: .heavy)).foregroundStyle(scris).frame(width: latura, height: latura).background(fond, in: .circle).accessibilityHidden(true) }
}

/// Rândul obișnuit: simbol, nume cu detaliu, etichete, sumă și săgeată.
struct Rand<E: View>: View {
    let titlu: String
    var detaliu: String?
    var simbol: String?
    var nuanta = Nuanta.pal
    var suma: String?
    var culoareSuma = Color.scris
    var sageata = false
    var rosu = false
    let etichete: E
    var body: some View {
        HStack(spacing: 13) {
            if let simbol { Patrat(simbol: simbol, nuanta: nuanta) }
            VStack(alignment: .leading, spacing: 2) {
                Text(titlu).font(.body.weight(.semibold)).foregroundStyle(rosu ? Color.rosu : Color.scris)
                if let detaliu, !detaliu.isEmpty { Text(detaliu).font(.subheadline).foregroundStyle(Color.stins) }
                etichete
            }.multilineTextAlignment(.leading)
            Spacer(minLength: 8)
            if let suma { Text(suma).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(culoareSuma).lineLimit(1).layoutPriority(1) }
            if sageata { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true) }
        }
        .contentShape(.rect).accessibilityElement(children: .combine)
    }
}
extension Rand {
    init(_ titlu: String, _ detaliu: String? = nil, simbol: String? = nil, nuanta: Nuanta = .pal, suma: String? = nil, culoareSuma: Color = .scris, sageata: Bool = false, rosu: Bool = false, @ViewBuilder etichete: () -> E) {
        self.titlu = titlu; self.detaliu = detaliu; self.simbol = simbol; self.nuanta = nuanta; self.suma = suma; self.culoareSuma = culoareSuma; self.sageata = sageata; self.rosu = rosu; self.etichete = etichete()
    }
}
extension Rand where E == EmptyView {
    init(_ titlu: String, _ detaliu: String? = nil, simbol: String? = nil, nuanta: Nuanta = .pal, suma: String? = nil, culoareSuma: Color = .scris, sageata: Bool = false, rosu: Bool = false) {
        self.init(titlu, detaliu, simbol: simbol, nuanta: nuanta, suma: suma, culoareSuma: culoareSuma, sageata: sageata, rosu: rosu) { EmptyView() }
    }
}
extension View {
    /// Un rând pus într-o cartelă, cu linia de deasupra.
    func randCartela(linie: Bool = true) -> some View {
        padding(.horizontal, 18).padding(.vertical, 11).frame(minHeight: 60).overlay(alignment: .top) { if linie { Linie() } }
    }
}

struct Bara: View {
    let parte: Double
    var culoare = Color.grafic
    var body: some View {
        GeometryReader { z in
            ZStack(alignment: .leading) { Capsule().fill(Color.card2); Capsule().fill(culoare).frame(width: max(0, z.size.width * min(1, max(0, parte)))) }
        }.frame(height: 10).accessibilityHidden(true)
    }
}
struct RandPrag: View {
    let titlu: String, procent: String, detaliu: String, parte: Double
    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            HStack(alignment: .firstTextBaseline) { Text(titlu).font(.body.weight(.semibold)); Spacer(); Text(procent).font(.body.weight(.heavy)).monospacedDigit() }.foregroundStyle(Color.scris)
            Bara(parte: parte, culoare: parte > 0.8 && parte < 1 ? .portocaliu : .grafic)
            Text(detaliu).font(.footnote).foregroundStyle(Color.stins)
        }.accessibilityElement(children: .combine)
    }
}

/// Două lucruri unul lângă altul; cu textul foarte mare, unul sub altul.
struct Pereche<C: View>: View {
    @Environment(\.dynamicTypeSize) private var marime
    private let continut: C
    init(@ViewBuilder _ continut: () -> C) { self.continut = continut() }
    var body: some View {
        let a = marime.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 10)) : AnyLayout(HStackLayout(alignment: .top, spacing: 14))
        a { continut }
    }
}
/// Împarte lățimea după bani: prima parte primește `parte` din ea. Înălțimea e a celei mai înalte.
struct ImpartitPeLat: Layout {
    let parte: CGFloat
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let w = proposal.width.flatMap { $0.isFinite ? $0 : nil } ?? 360
        let h = subviews.enumerated().map { i, s in s.sizeThatFits(ProposedViewSize(width: latime(i, w), height: nil)).height }.max() ?? 0
        // Umple înălțimea primită, dar nu cere loc nesfârșit când e întrebată cât ar vrea.
        return CGSize(width: w, height: max(h, proposal.height.flatMap { $0.isFinite ? $0 : nil } ?? 0))
    }
    func placeSubviews(in r: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = r.minX
        for (i, s) in subviews.enumerated() {
            let w = latime(i, r.width)
            s.place(at: CGPoint(x: x, y: r.minY), anchor: .topLeading, proposal: ProposedViewSize(width: w, height: r.height)); x += w
        }
    }
    private func latime(_ i: Int, _ w: CGFloat) -> CGFloat { i == 0 ? w * parte : w * (1 - parte) }
}

/// Pas numerotat; cel făcut are bifă.
struct Pas: View {
    let nr: Int, titlu: String
    var detaliu: String?
    var gata = false
    var body: some View {
        HStack(alignment: .top, spacing: 13) {
            ZStack {
                Circle().fill(gata ? Color.cobalt : Color.card2)
                if gata { Image(systemName: "checkmark").font(.footnote.weight(.bold)).foregroundStyle(.white) } else { Text(String(nr)).font(.footnote.weight(.bold)).foregroundStyle(Color.stins) }
            }.frame(width: 28, height: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(titlu).font(.body.weight(.semibold)).foregroundStyle(Color.scris)
                if let detaliu, !detaliu.isEmpty { Text(detaliu).font(.subheadline).foregroundStyle(Color.stins) }
            }.padding(.top, 2)
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine).accessibilityValue(gata ? "făcut" : "")
    }
}
/// O bifă de apăsat, cu numele ei. Toată lățimea răspunde.
struct Bifa: View {
    let titlu: String
    var detaliu: String?
    let ales: Bool, actiune: () -> Void
    var body: some View {
        Button(action: actiune) {
            HStack(alignment: .top, spacing: 14) {
                Image(systemName: ales ? "checkmark.square.fill" : "square").font(.title2).foregroundStyle(ales ? Color.accent : Color.stins)
                VStack(alignment: .leading, spacing: 2) {
                    Text(titlu).fontWeight(detaliu == nil ? .regular : .semibold).foregroundStyle(Color.scris)
                    if let detaliu { Text(detaliu).font(.subheadline).foregroundStyle(Color.stins) }
                }.multilineTextAlignment(.leading).padding(.top, 2)
                Spacer(minLength: 0)
            }.frame(minHeight: 44).contentShape(.rect)
        }.buttonStyle(.plain).accessibilityAddTraits(ales ? .isSelected : [])
    }
}

/// Un rând de listă care se deschide pe loc și arată rândurile de sub el.
struct RandPliat<C: View>: View {
    let titlu: String, detaliu: String?, suma: String?, id: String
    /// O sumă lungă, „între X și Y lei”, stă sub nume, ca să nu îl înghesuie.
    let sumaJos: Bool
    @Binding var deschis: Bool
    private let continut: C
    init(_ titlu: String, _ detaliu: String? = nil, suma: String? = nil, sumaJos: Bool = false, id: String, deschis: Binding<Bool>, @ViewBuilder _ continut: () -> C) { self.titlu = titlu; self.detaliu = detaliu; self.suma = suma; self.sumaJos = sumaJos; self.id = id; _deschis = deschis; self.continut = continut() }
    @ViewBuilder var body: some View {
        Button { withAnimation { deschis.toggle() } } label: {
            HStack(spacing: 10) {
                Rand(titlu, detaliu, suma: sumaJos ? nil : suma) { if sumaJos, let suma { Text(suma).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(Color.scris) } }
                Image(systemName: "chevron.right").font(.footnote.weight(.bold)).foregroundStyle(Color.accent).rotationEffect(.degrees(deschis ? 90 : 0)).accessibilityHidden(true)
            }.frame(minHeight: 44).contentShape(.rect)
        }.accessibilityValue(deschis ? "deschis" : "închis").accessibilityIdentifier(id)
        if deschis { continut }
    }
}
/// O valoare de pus într-un formular: atingi rândul și e copiată.
struct RandCopiat: View {
    let titlu: String, valoare: String, detaliu: String?, cheie: String
    @Binding var copiat: String?
    init(_ titlu: String, _ valoare: String, _ detaliu: String? = nil, cheie: String, _ copiat: Binding<String?>) { self.titlu = titlu; self.valoare = valoare; self.detaliu = detaliu; self.cheie = cheie; _copiat = copiat }
    var body: some View {
        let acum = copiat == cheie
        Button { UIPasteboard.general.string = valoare; copiat = cheie } label: {
            HStack(spacing: 14) {
                RandSuma(titlu: titlu, suma: valoare, detaliu: detaliu)
                if acum { Chip("Copiat", .bine) } else { Image(systemName: "doc.on.doc").foregroundStyle(Color.accent).frame(width: 24).accessibilityHidden(true) }
            }.foregroundStyle(Color.scris).frame(minHeight: 36).contentShape(.rect)
        }.accessibilityHint("Copiază valoarea").accessibilityIdentifier("copiaza-\(titlu)")
    }
}

/// Filtrele puse pe un rând care se trage cu degetul.
struct Filtre<I: Hashable>: View {
    let toate: [(id: I, nume: String)]
    @Binding var ales: I
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(toate, id: \.id) { x in
                    let acesta = x.id == ales
                    Button { ales = x.id } label: {
                        Text(x.nume).font(.subheadline.weight(.bold)).foregroundStyle(acesta ? Color.white : Color.scris).padding(.horizontal, 15).frame(minHeight: 44).background(acesta ? Color.cobalt : Color.card, in: .rect(cornerRadius: 13))
                            .overlay { if !acesta { RoundedRectangle(cornerRadius: 13).strokeBorder(Color.linie) } }.contentShape(.rect)
                    }.buttonStyle(.borderless).accessibilityAddTraits(acesta ? .isSelected : [])
                }
            }
        }.scrollClipDisabled()
    }
}

// MARK: Câmpuri

/// Numele mic deasupra, conținutul dedesubt. Pentru alegeri și date.
struct Camp<C: View>: View {
    private let titlu: String, continut: C
    init(_ titlu: String, @ViewBuilder _ continut: () -> C) { self.titlu = titlu; self.continut = continut() }
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(titlu).font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
            continut.frame(maxWidth: .infinity, minHeight: 30, alignment: .leading)
        }.padding(.vertical, 2)
    }
}
extension View {
    /// La atingere se selectează tot numărul, ca cifra nouă să îl înlocuiască pe cel vechi, nu să se lipească de el.
    func selecteazaTot() -> some View {
        onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { n in
            guard let c = n.object as? UITextField, c.keyboardType == .numberPad || c.keyboardType == .decimalPad else { return }
            // După ce iOS a pus cursorul unde ai atins.
            DispatchQueue.main.async { c.selectedTextRange = c.textRange(from: c.beginningOfDocument, to: c.endOfDocument) }
        }
    }
}
/// Un câmp de text cu numele lui deasupra.
struct CampRand: View {
    let titlu: String
    @Binding var text: String
    var tastatura = UIKeyboardType.default
    var indiciu = ""
    @FocusState private var scrie: Bool
    init(_ titlu: String, _ text: Binding<String>, _ tastatura: UIKeyboardType = .default, indiciu: String = "") { self.titlu = titlu; _text = text; self.tastatura = tastatura; self.indiciu = indiciu }
    var body: some View {
        Camp(titlu) {
            TextField(indiciu, text: $text).keyboardType(tastatura).textInputAutocapitalization(tastatura == .emailAddress ? .never : .sentences).autocorrectionDisabled()
                .font(.body.weight(.medium)).focused($scrie).selecteazaTot()
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }.contentShape(.rect).onTapGesture { scrie = true }
    }
}
/// O sumă completată: la atingere se selectează toată, ca să scrii direct peste ea.
struct CampBani: View {
    let titlu: String
    @Binding var text: String
    @FocusState private var scrie: Bool
    init(titlu: String, text: Binding<String>) { self.titlu = titlu; _text = text }
    var body: some View {
        Camp(titlu) {
            TextField("0,00", text: $text).keyboardType(.decimalPad).font(.body.weight(.medium)).monospacedDigit().focused($scrie).selecteazaTot()
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }.contentShape(.rect).onTapGesture { scrie = true }
    }
}
/// Suma cea mai importantă de pe ecran, scrisă mare, la mijloc.
struct CampSuma: View {
    let titlu: String
    @Binding var text: String
    var culoare = Color.scris
    @ScaledMetric(relativeTo: .largeTitle) private var marime: CGFloat = 54
    var body: some View {
        VStack(spacing: 2) {
            Text(titlu).font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true)
            TextField("0,00", text: $text).keyboardType(.decimalPad).font(.system(size: min(marime, 72), weight: .heavy)).monospacedDigit().multilineTextAlignment(.center)
                .foregroundStyle(culoare).minimumScaleFactor(0.5).selecteazaTot()
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }.frame(maxWidth: .infinity)
    }
}
