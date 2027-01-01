import SwiftUI
import QuickLook
import PhotosUI
import UniformTypeIdentifiers
import EvidentaCore

struct IdOperatiune: Identifiable { let id: Int }

struct RegistruView: View {
    private enum Fel: Hashable { case toate, incasari, plati }
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.drum) private var drum
    @State private var luna = 0          // an * 12 + luna - 1; 0 = luna curentă
    @State private var fel = Fel.toate
    @State private var aleasa: IdOperatiune?
    @State private var modificata: Operatiune?
    @State private var deStornat: Operatiune?
    @State private var deSters: Operatiune?
    @State private var inchide = false
    @State private var deschide = false
    @State private var verifica = false
    @State private var spus = Lucru()
    /// Operațiunea abia salvată sau cerută din alt ecran: se derulează până la ea și rămâne colorată o clipă.
    @State private var aratata: Int?
    @State private var eroare: String?

    private var index: Int { luna == 0 ? depozit.azi.an * 12 + depozit.azi.luna - 1 : luna }
    private var an: Int { index / 12 }
    private var l: Int { index % 12 + 1 }

    var body: some View {
        if let e = depozit.evidenta {
            NavigationStack {
                ScrollViewReader { p in lista(e).task(id: aratata) { await arata(p) } }
                    .navigationTitle("Registru").toolbarTitleDisplayMode(.inlineLarge)
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) { Button("Caută", systemImage: "magnifyingglass") { drum.foaie = .cautare } }
                        ToolbarItem(placement: .topBarTrailing) { actiuni(e) }
                    }
                    .navigationDestination(isPresented: $verifica) { VerificareView() }
            }
            .sheet(item: $aleasa) { OperatiuneView(id: $0.id) }
            .onChange(of: drum.luna, initial: true) { _, n in if let n { luna = n; fel = .toate; drum.luna = nil } }
            .onChange(of: drum.deAratat, initial: true) { _, n in if let n { aratata = n; drum.deAratat = nil } }
            .onChange(of: drum.mesaj, initial: true) { _, n in if let n { spus.mesaj = n; drum.mesaj = nil } }
            .onChange(of: drum.laRegistru) { verifica = false }
            // „Registru” apăsat încă o dată sau ales din căutare: luna de azi.
            .onChange(of: drum.acum) { luna = 0; fel = .toate; verifica = false }
        }
    }
    /// A doua derulare prinde și cazul în care luna sau foaia de deasupra încă se schimbau. Culoarea așteaptă să se închidă fișa.
    private func arata(_ p: ScrollViewProxy) async {
        guard let id = aratata else { return }
        for pauza in [300, 600] {
            guard (try? await Task.sleep(for: .milliseconds(pauza))) != nil else { return }
            withAnimation { p.scrollTo(id, anchor: .center) }
        }
        while drum.foaie != nil { guard (try? await Task.sleep(for: .milliseconds(300))) != nil else { return } }
        if let o = depozit.evidenta?.registru.operatiuni.first(where: { $0.id == id }) { AccessibilityNotification.Announcement("\(o.explicatie), \(o.sumaCuSemn) lei, în registru").post() }
        guard (try? await Task.sleep(for: .seconds(2))) != nil else { return }
        withAnimation { aratata = nil }
    }
    private func lista(_ e: Evidenta) -> some View {
        let toate = e.registru.cronologic(an: an, luna: l), inchisa = e.registru.esteInchisa(an: an, luna: l), dublate = e.dublate
        let ops = Array(toate.filter { fel == .toate || $0.fel.esteIncasare == (fel == .incasari) }.reversed())
        return List {
            Section { capul(inchisa); totaluri(e, toate); alege }.listRowBackground(Color.clear).listRowSeparator(.hidden).listRowInsets(EdgeInsets(top: 5, leading: 0, bottom: 5, trailing: 0))
            ForEach(zile(ops)) { z in
                Section(titlul(z.zi)) { ForEach(z.operatiuni) { o in rand(o, e, dublate.contains(o.id)).listRowBackground(aratata == o.id ? Color.palid : Color.card).id(o.id) } }
            }
            if ops.isEmpty { gol(e, toate.isEmpty).listRowBackground(Color.clear) }
            else { Section { Avertisment(inchisa ? "Luna e închisă. Trage spre stânga ca să stornezi sau deschide-o din nou, de la Acțiuni." : "Trage spre stânga ca să ștergi sau să stornezi.").listRowBackground(Color.clear) } }
        }
        .fondulListei().headerProminence(.standard).listSectionSpacing(6)
        .confirmationDialog("Stornezi operațiunea?", isPresented: Binding(get: { deStornat != nil }, set: { if !$0 { deStornat = nil } }), titleVisibility: .visible, presenting: deStornat) { o in
            Button("Stornează", role: .destructive) { incearca { try depozit.storneaza(o) } }
        } message: { o in Text("\(o.explicatie), \(o.suma.text) lei. Se adaugă o înregistrare cu minus, la data de azi.") }
        .confirmationDialog("Ștergi operațiunea?", isPresented: Binding(get: { deSters != nil }, set: { if !$0 { deSters = nil } }), titleVisibility: .visible, presenting: deSters) { o in
            Button("Șterge definitiv", role: .destructive) { incearca { try depozit.sterge(o.id) } }
        } message: { o in Text("\(o.explicatie), \(o.suma.text) lei. Se șterge și documentul atașat.") }
        .sheet(item: $modificata) { AdaugaView(modifica: $0) }
        .background { Color.clear.sheet(isPresented: $inchide) { InchideLuna(an: an, luna: l) } }
        .background { Color.clear.alert("Deschizi luna \(numeLuna) din nou?", isPresented: $deschide) {
            Button("Deschide luna") { incearca { try depozit.modifica { $0.redeschideLuna(an: an, luna: l) }; spus.mesaj = "Luna \(numeLuna) e deschisă" } }
            Button("Renunță", role: .cancel) {}
        } message: { Text(e.atentieDeschidere(an: an, luna: l, azi: depozit.azi) ?? "") } }
        .modifier(Mesaje(l: spus))
        .alertaEroare($eroare)
    }

    private var numeLuna: String { "\(Zi.luni[l - 1]) \(String(an))" }
    /// Luna poate fi goală doar pentru că ai ales un filtru sau pentru că ce ai scris e în altă lună.
    private func gol(_ e: Evidenta, _ luna: Bool) -> some View {
        let ultima = e.registru.operatiuni.map(\.data).max()
        return ContentUnavailableView {
            Label(luna ? "Nimic în această lună" : fel == .plati ? "Nicio plată în această lună" : "Nicio încasare în această lună", systemImage: "tray")
        } description: {
            if luna { Text(ultima.map { "Ultimele operațiuni sunt în \($0.numeLuna) \(String($0.an))." } ?? "Adaugă prima încasare sau plată cu butonul de jos.") }
        } actions: {
            if !luna { Button("Vezi toate") { fel = .toate }.buttonStyle(StilButon(.contur, intins: false)) }
            else if let z = ultima { Button("Vezi \(z.numeLuna) \(String(z.an))") { self.luna = z.an * 12 + z.luna - 1; fel = .toate }.buttonStyle(StilButon(.contur, intins: false)) }
        }
    }

    // MARK: Sus
    private func capul(_ inchisa: Bool) -> some View {
        HStack {
            sageata("Luna precedentă", "chevron.left") { luna = index - 1 }
            Spacer()
            VStack(spacing: 1) { Text("\(mareLa(Zi.luni[l - 1])) \(String(an))").font(.headline.weight(.bold)).foregroundStyle(Color.scris); Text(inchisa ? "lună închisă" : "lună deschisă").font(.footnote).foregroundStyle(Color.stins) }.accessibilityElement(children: .combine)
            Spacer()
            sageata("Luna următoare", "chevron.right") { luna = index + 1 }
        }.buttonStyle(.borderless)
    }
    private func sageata(_ t: String, _ s: String, _ f: @escaping () -> Void) -> some View { ButonSimbol(t, s, f).foregroundStyle(Color.accent).background(Color.card, in: .rect(cornerRadius: 14)) }
    private func totaluri(_ e: Evidenta, _ ops: [Operatiune]) -> some View {
        let t = e.registru.totaluri(an: an, luna: l), n = ops.filter(\.fel.esteIncasare).count, plati = ops.filter { !$0.fel.esteIncasare }
        let scad = plati.reduce(Bani.zero) { $0 + $1.dedusDirect }
        return Pereche {
            total("Încasări", t.incasari.suma, numarat(n, "o operațiune", "operațiuni"), .cobalt, .white)
            total("Plăți", t.plati.suma, e.regim(an: an) == .norma ? numarat(plati.count, "o operațiune", "operațiuni") : "se scad \(scad.text)", .card2, .scris)
        }
    }
    private func total(_ t: String, _ b: Bani, _ d: String, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 3) { Text(t).font(.subheadline.weight(.bold)); SumaMare(suma: b, marime: 26); Text(d).font(.footnote) }
            .padding(16).frame(maxWidth: .infinity, alignment: .leading).foregroundStyle(c).background(fond, in: .rect(cornerRadius: 20)).accessibilityElement(children: .combine)
    }
    private var alege: some View {
        Picker("Ce vezi", selection: $fel) { Text("Toate").tag(Fel.toate); Text("Încasări").tag(Fel.incasari); Text("Plăți").tag(Fel.plati) }.pickerStyle(.segmented)
    }
    private func actiuni(_ e: Evidenta) -> some View {
        let gol = e.registru.cronologic(an: an, luna: l).isEmpty
        return Menu("Acțiuni", systemImage: "ellipsis") {
            Button("Importă extrasul bancar", systemImage: "building.columns") { drum.cuAcces(abonament, .extras) }
            Button("Importă din Oblio", systemImage: "square.and.arrow.down") { drum.cuAcces(abonament, .oblio) }
            Button("Facturi și plăți", systemImage: "arrow.left.arrow.right") { abonament.cuAcces { drum.facturi(.plati) } }
            Button("Verifică registrul", systemImage: "checklist") { verifica = true }
            if !gol {
                LinkExport("Registrul lunii (PDF)", e, .registruPDF(an: an, luna: l))
                LinkExport("Exportă luna (CSV)", e, .registruCSV(an: an, luna: l))
            }
            if e.registru.esteInchisa(an: an, luna: l) { Button("Deschide luna din nou", systemImage: "lock.open") { deschide = true } }
            else if e.sePoateInchide(an: an, luna: l, azi: depozit.azi) { Button("Închide luna", systemImage: "lock") { inchide = true } }
        }
    }

    // MARK: Rândurile
    private struct ZiCuOperatiuni: Identifiable { let zi: Zi, operatiuni: [Operatiune]; var id: Int { zi.numar } }
    private func zile(_ ops: [Operatiune]) -> [ZiCuOperatiuni] {
        var r: [ZiCuOperatiuni] = []
        for o in ops {
            if let z = r.last, z.zi == o.data { r[r.count - 1] = ZiCuOperatiuni(zi: z.zi, operatiuni: z.operatiuni + [o]) } else { r.append(ZiCuOperatiuni(zi: o.data, operatiuni: [o])) }
        }
        return r
    }
    private func titlul(_ z: Zi) -> String { (z == depozit.azi ? "Azi" : z.ziua) + ", \(z.zi) \(z.numeLuna)" }
    private func rand(_ o: Operatiune, _ e: Evidenta, _ dublata: Bool) -> some View {
        let r = e.registru, stornata = r.esteStornata(o.id)
        return Button { aleasa = IdOperatiune(id: o.id) } label: { RandOperatiune(o: o, stornata: stornata, document: depozit.stareDocument(o.id), dublata: dublata, lipsa: e.lipsesteFactura(o, areDocument: depozit.areDocument), d301: e.stareD301(o, azi: depozit.azi), regim: e.regim(an: o.data.an)) }
            .buttonStyle(.plain).accessibilityIdentifier("operatiune-\(o.id)")
            .swipeActions(allowsFullSwipe: false) {
                if r.sePoateSterge(o.id) { Button("Șterge") { deSters = o }.tint(.red) }
                if o.storneaza == nil, !stornata { Button("Stornează") { deStornat = o }.tint(.orange) }
                if r.sePoateModifica(o.id) { Button("Modifică") { modificata = o }.tint(Color.cobalt) }
            }
    }
    private func incearca(_ f: () throws -> Void) { do { try f() } catch { eroare = error.localizedDescription } }
}

extension Depozit {
    func storneaza(_ o: Operatiune) throws { try modifica { try $0.storneaza(o.id, data: azi, motiv: "corecție") } }
}
extension Operatiune {
    /// Intră bani? O stornare de plată aduce și ea bani înapoi.
    var plus: Bool { fel.esteIncasare == (suma > .zero) }
    var sumaCuSemn: String { (plus ? "+" : "−") + suma.fara.text }
    /// Documentul și ce fel de mișcare e, pe scurt. La normă nu se scade nimic, deci nu se pomenește.
    func peScurt(_ regim: Regim) -> String {
        if regim == .norma, !fel.esteIncasare { return document + ", " + numeCategorie }
        switch fel {
        case .venit: return document
        case .incasareNeimpozabila: return document + ", nu e venit"
        case .plataNedeductibila: return document + ", " + numeCategorie + (categorie == .echipament ? ", se amortizează" : ", nu se scade")
        case .cheltuiala(.integral): return document + ", " + numeCategorie
        case .cheltuiala(.protocolLimitat): return document + ", protocol"
        case .cheltuiala: return document + ", " + numeCategorie + ", se scad \(dedusDirect.text)"
        }
    }
    private var numeCategorie: String { let n = categorie?.nume ?? "plată"; return n.hasPrefix("CAS") ? n : n.prefix(1).lowercased() + n.dropFirst() }
}

struct RandOperatiune: View {
    let o: Operatiune, stornata: Bool, document: Depozit.StareDocument
    var dublata = false, lipsa = false
    var d301: Evidenta.StareD301?
    var regim = Regim.real
    var body: some View {
        HStack(spacing: 13) {
            Patrat(simbol: o.fel.esteIncasare ? "arrow.down.to.line" : "banknote", nuanta: o.fel.esteIncasare ? .pal : .neutru, latura: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(o.explicatie).font(.body.weight(.semibold)).strikethrough(stornata).foregroundStyle(Color.scris)
                HStack(spacing: 5) { Text(o.peScurt(regim)).font(.subheadline).foregroundStyle(Color.stins); if document == .aici || document == .inCont { Image(systemName: "paperclip").font(.caption).foregroundStyle(Color.stins).accessibilityLabel("are document") } }
                if dublata { Chip("Pare pusă de două ori").padding(.top, 3) }
                if lipsa { Chip("Lipsește factura").padding(.top, 3) }
                switch d301 {
                case .pana(let t): Chip("D301 până pe \(t.zi) \(t.lunaScurta)", .atentie).padding(.top, 3)
                case .trecut: Chip("D301: termenul a trecut").padding(.top, 3)
                case .depusa: Chip("D301 depusă", .neutru).padding(.top, 3)
                case nil: EmptyView()
                }
            }.multilineTextAlignment(.leading)
            Spacer(minLength: 8)
            Text(o.sumaCuSemn).font(.body.weight(.bold)).monospacedDigit().foregroundStyle(o.plus ? Color.accent : Color.scris).lineLimit(1).layoutPriority(1)
        }.contentShape(.rect).accessibilityElement(children: .combine)
    }
}

// MARK: O operațiune

/// Foaia care se deschide la apăsarea unui rând: ce e, ce lipsește și ce se poate face.
struct OperatiuneView: View {
    let id: Int
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var modifica: Operatiune?
    @State private var storneaza = false
    @State private var sterge = false
    @State private var deVazut: URL?
    @State private var eroare: String?
    var body: some View {
        NavigationStack {
            ScrollView {
                if let e = depozit.evidenta, let o = e.registru.operatiuni.first(where: { $0.id == id }) { continut(o, e) }
            }
            .scrollBounceBehavior(.basedOnSize).background(Color.fond)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Închide", systemImage: "xmark", role: .cancel) { inchide() } } }
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.fraction(0.75), .large]).presentationDragIndicator(.visible)
        .quickLookPreview($deVazut).alertaEroare($eroare)
        // Ștearsă din formular, nu mai are ce arăta.
        .sheet(item: $modifica, onDismiss: { if depozit.evidenta?.registru.operatiuni.contains(where: { $0.id == id }) != true { inchide() } }) { AdaugaView(modifica: $0) }
    }
    private func continut(_ o: Operatiune, _ e: Evidenta) -> some View {
        let stornata = e.registru.esteStornata(o.id), poza = depozit.pozaBon(o.id), document = depozit.stareDocument(o.id)
        return VStack(spacing: 16) {
            VStack(spacing: 3) {
                Text(o.explicatie).font(.title3.weight(.bold)).foregroundStyle(Color.scris).multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
                Text("\(o.fel.esteIncasare ? "Încasare" : "Plată") \(o.mod == .banca ? "prin bancă" : "în numerar"), \(o.data.text)").foregroundStyle(Color.stins)
                SumaMare(suma: o.suma.fara, marime: 46, semn: o.plus ? "" : "−").foregroundStyle(Color.scris).padding(.top, 4)
            }
            if document == .inCont { Avertisment("Documentul e în cont și nu a coborât încă pe telefon.") }
            // Documentul se poate pune la orice plată, și într-o lună închisă: registrul nu se schimbă.
            else if !o.fel.esteIncasare, o.storneaza == nil, !stornata {
                if e.lipsesteFactura(o, areDocument: depozit.areDocument) { LipsesteFactura(id: o.id, norma: e.regim(an: o.data.an) == .norma) }
                else if document == .lipsa { LipsesteFactura(id: o.id, ceruta: false) } else if document == .nestiut { Avertisment("Nu știm încă dacă plata are document în cont. Aflăm când ai internet.") }
            }
            VStack(spacing: 0) { ForEach(Array(detalii(o, e, stornata).enumerated()), id: \.offset) { i, r in perechea(r.0, r.1, i > 0) } }.cartela()
            if let poza { ButonPlin("Vezi documentul", "paperclip", fel: .contur) { deVazut = poza } }
            butoane(o, e, stornata)
        }.padding(20)
    }
    private func perechea(_ a: String, _ b: String, _ linie: Bool) -> some View {
        HStack(alignment: .firstTextBaseline) { Text(a).foregroundStyle(Color.stins); Spacer(minLength: 12); Text(b).fontWeight(.semibold).foregroundStyle(Color.scris).multilineTextAlignment(.trailing) }
            .padding(.horizontal, 18).padding(.vertical, 12).frame(minHeight: 48).overlay(alignment: .top) { if linie { Linie() } }.accessibilityElement(children: .combine)
    }
    private func detalii(_ o: Operatiune, _ e: Evidenta, _ stornata: Bool) -> [(String, String)] {
        var l = [("Număr", o.document)]
        if o.fel.esteIncasare { l.append(("Fel", o.fel == .venit ? "Venit" : "Nu e venit")) } else {
            l.append(("Categorie", o.categorie?.nume ?? "Plată"))
            l.append(("Se scade", scade(o, e.regim(an: o.data.an))))
            if o.origine != .romania { l.append(("Furnizor din", o.origine == .ue ? "UE" : "Afara UE")) }
            if let z = o.dataFactura { l.append((TexteTVA.dataFacturii, z.text)) }
            if let t = o.termenD301, !stornata {
                let s = e.stareD301(o, azi: depozit.azi)
                l.append(("D301", s == .depusa ? "Depusă" : t < depozit.azi ? "termenul a fost \(t.text)" : "până pe \(t.text)"))
            }
        }
        if stornata { l.append(("Stare", "Stornată")) }
        if e.registru.esteInchisa(an: o.data.an, luna: o.data.luna) { l.append(("Luna", "Închisă")) }
        return l
    }
    private func scade(_ o: Operatiune, _ regim: Regim) -> String {
        if regim == .norma { return "Nu, la normă de venit" }
        switch o.fel {
        case .cheltuiala(.protocolLimitat): return "În limita de protocol a anului"
        case .cheltuiala: return o.dedusDirect == o.suma ? "\(o.suma.text) lei, integral" : "\(o.dedusDirect.text) lei"
        default: return o.categorie == .echipament ? "Treptat, prin amortizare" : "Nu se scade"
        }
    }
    private func butoane(_ o: Operatiune, _ e: Evidenta, _ stornata: Bool) -> some View {
        Pereche {
            if e.registru.sePoateModifica(o.id) { ButonPlin("Modifică", "pencil", fel: .contur) { modifica = o } }
            if o.storneaza == nil, !stornata {
                ButonPlin("Stornează", "arrow.uturn.backward", fel: .contur) { storneaza = true }
                    .confirmationDialog("Stornezi operațiunea?", isPresented: $storneaza, titleVisibility: .visible) { Button("Stornează", role: .destructive) { fa { try depozit.storneaza(o); inchide() } } }
                    message: { Text("\(o.explicatie), \(o.suma.text) lei. Se adaugă o înregistrare cu minus, la data de azi.") }
            }
            if e.registru.sePoateSterge(o.id) {
                Button(role: .destructive) { sterge = true } label: { Image(systemName: "trash").foregroundStyle(Color.rosu) }.buttonStyle(StilButon(.contur, intins: false)).accessibilityLabel("Șterge")
                    .confirmationDialog("Ștergi operațiunea?", isPresented: $sterge, titleVisibility: .visible) { Button("Șterge definitiv", role: .destructive) { fa { try depozit.sterge(o.id); inchide() } } }
                    message: { Text("\(o.explicatie), \(o.suma.text) lei. Se șterge și documentul atașat.") }
            }
        }.lineLimit(1).minimumScaleFactor(0.75)
    }
    private func fa(_ f: () throws -> Void) { do { try f() } catch { eroare = error.localizedDescription } }
}

/// Plata fără document: se fotografiază sau se alege un fișier, fără să se deschidă toată plata.
struct LipsesteFactura: View {
    let id: Int
    /// La plata din extras factura se cere; la celelalte doar se poate pune.
    var ceruta = true
    /// La normă cheltuielile nu schimbă taxele, deci nici lipsa facturii.
    var norma = false
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(ceruta ? "Lipsește factura" : "Nu are document").font(.headline.weight(.bold)).foregroundStyle(ceruta ? Color.atentie : Color.scris)
            Text(ceruta && !norma ? "Fără ea, plata nu e cheltuială." : "Pune poza sau PDF-ul bonului ori al facturii, ca să poți dovedi plata.").font(.subheadline).foregroundStyle(ceruta ? Color.atentie : Color.stins)
            AtaseazaFactura(id: id, tare: ceruta).padding(.top, 6)
        }.padding(16).frame(maxWidth: .infinity, alignment: .leading).background(ceruta ? Color.atentiePal : Color.card2, in: .rect(cornerRadius: 20))
    }
}
/// Butoanele care pun un document la o plată din registru.
struct AtaseazaFactura: View {
    let id: Int
    var scurt = false, tare = true
    @Environment(\.depozit) private var depozit
    @State private var camera = false
    @State private var fisier = false
    @State private var galerie = false
    @State private var poza: PhotosPickerItem?
    @State private var eroare: String?
    @ViewBuilder private var butoane: some View {
        Button { if Scaner.disponibil { camera = true } else { galerie = true } } label: { Label(scurt ? "Fotografiază factura" : "Fotografiază", systemImage: "camera") }.buttonStyle(StilButon(scurt || !tare ? .contur : .portocaliu, intins: !scurt))
        Button { fisier = true } label: { if scurt { Image(systemName: "paperclip") } else { Label("Fișier", systemImage: "paperclip") } }.buttonStyle(StilButon(.contur, intins: !scurt)).accessibilityLabel("Alege un fișier")
    }
    var body: some View {
        // Unul lângă altul cât încap pe un rând; altfel unul sub altul, ca textul să nu se rupă.
        ViewThatFits(in: .horizontal) { HStack(spacing: 10) { butoane }.lineLimit(1); VStack(spacing: 10) { butoane } }
        .fullScreenCover(isPresented: $camera) { Scaner { d in camera = false; if let d { pune(d) } }.ignoresSafeArea() }
        .photosPicker(isPresented: $galerie, selection: $poza, matching: .images)
        .onChange(of: poza) { _, p in
            guard let p else { return }
            poza = nil
            Task { if let d = try? await p.loadTransferable(type: Data.self), let j = Atasament.pregateste(d) { pune(j) } else { eroare = "Poza nu a putut fi deschisă." } }
        }
        .fileImporter(isPresented: $fisier, allowedContentTypes: [.pdf, .image]) { r in do { pune(try Atasament.dinFisier(r.get())) } catch { eroare = error.localizedDescription } }
        .alertaEroare($eroare)
    }
    private func pune(_ d: Data) { do { try depozit.ataseaza(d, la: id) } catch { eroare = error.localizedDescription } }
}

// MARK: Închiderea lunii

/// Înainte de închidere se vede dacă luna e în regulă. Nimic nu oprește omul, dar știe ce lasă în urmă.
struct InchideLuna: View {
    let an: Int, luna: Int
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var cauta = false
    @State private var eroare: String?
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Patrat(simbol: "lock", latura: 54)
                Text("Închizi luna \(Zi.luni[luna - 1]) \(String(an))?").font(.title2.weight(.heavy)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                Text("Nu mai adaugi și nu mai schimbi nimic în ea sau în lunile dinainte, doar stornezi. Dacă ai uitat ceva, o deschizi din nou din același meniu.").foregroundStyle(Color.stins)
                ForEach(verificari, id: \.text) { v in
                    Label { Text(v.text).foregroundStyle(Color.scris) } icon: { Image(systemName: v.bun ? "checkmark.circle" : "exclamationmark.triangle").foregroundStyle(v.bun ? Color.verde : Color.atentie) }.accessibilityElement(children: .combine)
                }
                Pereche {
                    ButonPlin("Mai aștept", fel: .contur) { inchide() }
                    ButonPlin("Închide luna") { do { try depozit.modifica { $0.inchideLuna(an: an, luna: luna) }; inchide() } catch { eroare = error.localizedDescription } }
                }.padding(.top, 6)
            }.padding(20).padding(.top, 14)
        }
        .scrollBounceBehavior(.basedOnSize).background(Color.card.ignoresSafeArea())
        .presentationDetents([.height(440), .large]).presentationDragIndicator(.visible).alertaEroare($eroare)
        .task { if depozit.facturiNestiute { cauta = true; await depozit.aduFacturile(); cauta = false } }
    }
    private var verificari: [(bun: Bool, text: String)] {
        guard let e = depozit.evidenta else { return [] }
        let ops = e.registru.cronologic(an: an, luna: luna)
        let d = depozit.faraDocument(an: an, luna: luna)
        let net = depozit.netrimise.filter { $0.emisa.an == an && $0.emisa.luna == luna }.count
        let banca = ops.contains { $0.sursa?.hasPrefix("banca:") == true }
        return [d.lipsa > 0 ? (false, numarat(d.lipsa, "O plată nu are document", "plăți nu au document"))
                    : d.nestiute > 0 ? (false, "Nu am putut verifica documentele. Încearcă cu internet.")
                    : (true, d.verificate == 0 ? "Fiecare plată are document" : "Plățile fără document le-ai verificat"),
                // Cât lista nu a venit, zero înseamnă doar că nu știm.
                net == 0 && depozit.facturiNestiute ? (false, cauta ? "Verific facturile" : "Nu am putut verifica facturile. Încearcă cu internet.") : (net == 0, net == 0 ? "Nicio factură netrimisă în SPV" : numarat(net, "O factură nu e trimisă în SPV", "facturi nu sunt trimise în SPV")),
                (banca, banca ? "Extrasul bancar e adus" : "Nu ai adus extrasul bancar pe luna asta")]
    }
}
