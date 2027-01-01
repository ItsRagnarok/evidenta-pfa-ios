import SwiftUI
import EvidentaCore

/// Fila Facturi: ce ai emis, ce ai primit și banii lor, față în față.
struct FacturiView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.abonament) private var abonament
    @Environment(\.drum) private var drum
    @State private var l = Lucru()
    @State private var documente: [DocumentFactura]?
    @State private var dupa: String?
    @State private var luat = "factura"
    @State private var primite: [FacturaPrimita]?
    @State private var dupaPrimite: String?
    @State private var ascunse = false
    @State private var oblio = false
    @State private var leaga = false
    @State private var operatiune: Operatiune?
    /// La Plăți, ultima încercare de a lua facturile nu a mers; ce se vede din registru rămâne pe ecran.
    @State private var vechi = false

    private var f: Facturare? { depozit.facturare }
    private var cuPrimite: Bool { f?.gata == true && f?.anaf?.disponibil == true }

    var body: some View {
        @Bindable var d = drum
        NavigationStack {
            List {
                if !abonament.acces { inchis } else {
                    Section { Picker("Ce facturi", selection: $d.parte) { Text("Emise").tag(ParteFacturi.emise); if cuPrimite { Text(noi == 0 ? "Primite" : "Primite, \(String(noi))").tag(ParteFacturi.primite) }; Text("Plăți").tag(ParteFacturi.plati) }.pickerStyle(.segmented) }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                    continut
                }
            }
            .fondulListei().listSectionSpacing(14)
            .navigationTitle("Facturi").toolbarTitleDisplayMode(.inlineLarge)
            .toolbar { ToolbarItemGroup(placement: .topBarTrailing) { butoane } }
            .refreshable { do { try await ia(deNou: true); vechi = false } catch is URLError where drum.parte == .plati { vechi = true } catch { if !(error is CancellationError) { l.eroare = error.mesajCont } } }
            .sheet(isPresented: $leaga, onDismiss: { reia() }) { OblioView() }
            .background { Color.clear.sheet(item: $operatiune) { AdaugaView(modifica: $0) } }
            .modifier(Mesaje(l: l))
            // Pe listă, nu pe NavigationStack: așa se reia și la întoarcerea dintr-o factură sau din setări.
            .onAppear { reia() }
        }
        .onChange(of: drum.foaie == nil) { _, inchisa in if inchisa { reia() } }
        // Lista se ia când se termină ce era în lucru; o singură încercare pentru fiecare fel, ca o eroare să nu se repete la nesfârșit.
        .task(id: "\(drum.filtru.tip)\(l.merge)") { if drum.filtru.tip != luat, !l.merge { luat = drum.filtru.tip; documente = nil; l.fa { try await documentele() } } }
    }
    @ViewBuilder private var butoane: some View {
        switch drum.parte {
        case .emise:
            if f?.gata == true { NavigationLink { FacturareView() } label: { Label("Setările facturilor", systemImage: "gearshape") } }
            if f?.gata == true || oblio { Button("Factură nouă", systemImage: "plus") { drum.facturaNoua(depozit, abonament) } }
        case .primite: Button("Caută acum în SPV", systemImage: "arrow.clockwise") { cautaPrimite() }.disabled(l.merge || f?.anaf?.legat != true)
        case .plati: Button("Importă extrasul bancar", systemImage: "building.columns") { drum.cuAcces(abonament, .extras) }
        }
    }
    @ViewBuilder private var continut: some View {
        if f == nil, l.merge, drum.parte != .plati { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
        else if f == nil, drum.parte != .plati { Section { Button("Încearcă din nou") { reia() } } footer: { Text("Facturile nu au venit.") }.listRowBackground(Color.card) }
        else {
            switch drum.parte {
            case .emise: emise
            case .primite: if cuPrimite { PrimiteLista(l: l, primite: $primite, dupa: $dupaPrimite, ascunse: $ascunse, maiMulte: { l.fa { try await primitele(maiMult: true) } }, cauta: cautaPrimite) } else { emise }
            case .plati: PlatiLista(primite: f == nil ? nil : primite, toateVenite: dupaPrimite == nil, lucreaza: l.merge, vechi: vechi, dinNou: reia) { operatiune = $0 }
            }
        }
    }
    private var inchis: some View {
        ContentUnavailableView { Label("Facturile sunt în ȚinCont Pro", systemImage: "doc.text") } description: { Text("Registrul scris de mână, taxele, termenele și exportul rămân gratuite.") } actions: { Button("Vezi oferta") { abonament.arataOferta = true }.buttonStyle(StilButon(.plin, intins: false)) }.listRowBackground(Color.clear)
    }

    // MARK: Datele
    /// Plățile fără factură vin din registru, deci se văd și fără internet: acolo nu se deschide o eroare peste ele, ci se spune în pagină.
    private func reia() {
        guard abonament.acces else { return }
        l.fa { do { try await ia(); vechi = false } catch is URLError where drum.parte == .plati { vechi = true } }
    }
    private func ia(deNou: Bool = false) async throws {
        oblio = (try? depozit.contOblio()) != nil
        try await depozit.iaFacturare(); try await depozit.reiaProprii(); try await documentele()
        if cuPrimite { try await primitele() } else { primite = []; dupaPrimite = nil }
        if oblio, depozit.facturi == nil || deNou { do { try await depozit.reiaFacturi() } catch is CancellationError { throw CancellationError() } catch { throw EroareCont(mesajOblio(error)) } }
    }
    private func pagina(_ d: String?) -> String { d.map { $0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "" } ?? "" }
    private func documentele(maiMult: Bool = false) async throws {
        guard f?.gata == true else { return }
        let tip = drum.filtru.tip, r: DocumentFactura.Lista = try await depozit.cont.api("GET", "/facturi?tip=\(tip)" + (maiMult ? "&dupa=" + pagina(dupa) : ""))
        guard tip == drum.filtru.tip else { return }
        luat = tip; documente = maiMult ? (documente ?? []) + r.facturi : r.facturi; dupa = r.dupa
    }
    /// Pentru Plăți trebuie toate, deci paginile se iau la rând; lista are oricum cel mult 12 luni.
    private func primitele(maiMult: Bool = false) async throws {
        var t = maiMult ? primite ?? [] : [], d = maiMult ? dupaPrimite : nil
        repeat {
            let r: FacturaPrimita.Lista = try await depozit.cont.api("GET", "/primite" + (d == nil ? "" : "?dupa=" + pagina(d)))
            t += r.primite; d = r.primite.isEmpty ? nil : r.dupa
        } while d != nil && t.count < 1_000
        primite = t; dupaPrimite = d
    }
    private func cautaPrimite() {
        l.fa {
            let r: FacturaPrimita.Lista = try await depozit.cont.api("POST", "/primite"), n = r.noi ?? 0
            try await primitele(); l.mesaj = n == 0 ? "Nimic nou" : n == 1 ? "A venit o factură" : "Au venit " + numarat(n, "", "facturi")
        }
    }
    private var noi: Int { (primite ?? []).filter { x in x.stare == "noua" && x.seCheltuie && depozit.evidenta.map { x.inRegistru($0.registru) == nil } ?? true }.count }

    // MARK: Emise
    @ViewBuilder private var emise: some View {
        if f?.gata == true || oblio {
            DeIncasat(toate: depozit.deIncasat.filter { $0.deLuat > .zero }, azi: depozit.azi)
            if f?.gata == true { aleMele }
            if oblio { dinOblio }
        } else { pornire }
    }
    private var pornire: some View {
        Group {
            Section {
                VStack(spacing: 12) {
                    Patrat(simbol: "doc.text", latura: 60); Text("Fă facturile direct de aici").font(.title3.weight(.heavy)); Text("Cu seriile, sigla și culoarea ta. Încasările ajung singure în registru, iar extrasul bancar își găsește factura.").multilineTextAlignment(.center).foregroundStyle(Color.stins)
                }.foregroundStyle(Color.scris).frame(maxWidth: .infinity).padding(.vertical, 12)
                if depozit.cont.pornit { NavigationLink { DateFacturareView() } label: { Text("Pornește facturarea").fontWeight(.bold).foregroundStyle(Color.accent) }.accessibilityIdentifier("Pornește facturarea") }
            }
            Section { Button { leaga = true } label: { Rand("Folosesc Oblio", "Legi contul și le vezi aici", simbol: "link", sageata: true) }.buttonStyle(.plain).accessibilityIdentifier("Folosesc Oblio") } footer: { Text("Dacă facturezi deja în Oblio și vrei să rămâi acolo.") }
        }.listRowBackground(Color.card)
    }
    @ViewBuilder private var aleMele: some View {
        @Bindable var d = drum
        Section { Filtre(toate: FiltruFacturi.allCases.map { (id: $0, nume: $0.nume) }, ales: $d.filtru) }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
        Section {
            if let toate = documente {
                let v = toate.filter(potrivit)
                if v.isEmpty { Text(gol).foregroundStyle(Color.stins) }
                ForEach(v) { x in NavigationLink { DocumentView(id: x.id) } label: { RandEmisa(x: x, azi: depozit.azi) }.accessibilityIdentifier("doc-\(x.document)") }
                if dupa != nil { Button("Arată mai multe", systemImage: "plus") { l.fa { try await documentele(maiMult: true) } }.disabled(l.merge) }
            } else { HStack { Spacer(); ProgressView(); Spacer() } }
        }.listRowBackground(Color.card)
    }
    private func potrivit(_ x: DocumentFactura) -> Bool {
        switch drum.filtru {
        case .deIncasat: x.tip == "factura" && x.rest > 0 && x.stare != "stornata"
        case .netrimise: x.sePoateTrimite
        case .incasate: x.stare == "platita"
        default: true
        }
    }
    private var gol: String {
        switch drum.filtru {
        case .toate: "Nicio factură încă"
        case .proforme: "Nicio proformă încă"
        case .chitante: "Nicio chitanță încă. Se face din factura plătită în numerar."
        // Se caută doar în ce s-a încărcat, deci nu spunem nimic despre restul.
        case .deIncasat, .netrimise, .incasate: dupa == nil ? "Nicio factură aici" : "Nicio factură aici, printre cele încărcate. Apasă Arată mai multe."
        }
    }
    /// Facturile din Oblio care nu au ajuns în SPV, plătite sau nu: cele numărate pe Acasă.
    private var netrimiseOblio: some View {
        let n = depozit.netrimise.filter { !$0.id.hasPrefix("tc-") }
        return Section(f?.gata == true ? "Netrimise din Oblio" : "Netrimise în SPV") {
            if n.isEmpty { Label(depozit.facturi == nil ? "Facturile din Oblio nu au venit încă" : "Toate facturile din Oblio sunt trimise", systemImage: depozit.facturi == nil ? "clock" : "checkmark.circle") }
            ForEach(n) { x in
                NavigationLink { FacturaView(id: x.id) } label: {
                    Rand(x.client, x.document) { Chip(x.termen < depozit.azi ? "Termenul a trecut pe \(x.termen.scurt(depozit.azi))" : "De trimis până pe \(x.termen.scurt(depozit.azi))", x.termen < depozit.azi ? .urgent : .atentie).padding(.top, 3) }
                }.accessibilityIdentifier("netrimisa-\(x.id)")
            }
        }.listRowBackground(Color.card)
    }
    @ViewBuilder private var dinOblio: some View {
        // Cine are doar Oblio nu are filtrele facturilor făcute aici, dar tot poate avea facturi netrimise.
        if f?.gata != true, !depozit.netrimise.isEmpty || drum.filtru == .netrimise {
            Section { Filtre(toate: [FiltruFacturi.toate, .netrimise].map { (id: $0, nume: $0.nume) }, ales: Binding(get: { drum.filtru == .netrimise ? .netrimise : .toate }, set: { drum.filtru = $0 })) }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
        }
        if drum.filtru == .netrimise { netrimiseOblio } else { neplatiteOblio }
        if f?.gata != true, depozit.cont.pornit {
            Section { NavigationLink { DateFacturareView() } label: { Rand("Facturează direct din ȚinCont", "Clienții din Oblio se aduc cu o apăsare", simbol: "sparkles") } } footer: { Text("Cu o serie nouă, fără alt program.") }.listRowBackground(Color.card)
        }
    }
    private var neplatiteOblio: some View {
        let o = depozit.deIncasat.filter { !$0.id.hasPrefix("tc-") }
        return Section(f?.gata == true ? "De încasat din Oblio" : "Din Oblio") {
            if o.isEmpty { Label(depozit.facturi == nil ? "Facturile din Oblio nu au venit încă" : "Toate facturile din Oblio sunt plătite", systemImage: depozit.facturi == nil ? "clock" : "checkmark.circle") }
            ForEach(o) { x in NavigationLink { FacturaView(id: x.id) } label: { RandDeIncasat(f: x, azi: depozit.azi) }.accessibilityIdentifier("factura-\(x.id)") }
        }.listRowBackground(Color.card)
    }
}

/// Cât e de primit și cât din asta întârzie.
private struct DeIncasat: View {
    let toate: [FacturaDeIncasat], azi: Zi
    var body: some View {
        let tarzii = toate.filter { $0.intarziere(azi) > 0 }, n = toate.count
        Section {
            if tarzii.isEmpty { parte("De încasat", FacturaDeIncasat.totalLei(toate), n == 0 ? "Toate facturile sunt plătite" : numarat(n, "O factură", "facturi"), 34, .cobalt, .white).clipShape(.rect(cornerRadius: 20)) }
            else {
                ImpartitPeLat(parte: 0.6) {
                    parte("De încasat", FacturaDeIncasat.totalLei(toate), numarat(n, "O factură", "facturi"), 31, .cobalt, .white)
                    parte("Întârziate", FacturaDeIncasat.totalLei(tarzii), zile(tarzii.map { $0.intarziere(azi) }.max() ?? 0), 21, .portocaliu, .cerneala)
                }.clipShape(.rect(cornerRadius: 20))
            }
        }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
    }
    private func parte(_ t: String, _ b: Bani, _ d: String, _ m: CGFloat, _ fond: Color, _ c: Color) -> some View {
        VStack(alignment: .leading, spacing: 5) { Text(t).font(.subheadline.weight(.bold)); Spacer(minLength: 0); SumaMare(suma: b, marime: m); Text(d).font(.subheadline) }
            .padding(16).frame(maxWidth: .infinity, minHeight: 116, maxHeight: .infinity, alignment: .leading).foregroundStyle(c).background(fond).accessibilityElement(children: .combine)
    }
}

struct RandEmisa: View {
    let x: DocumentFactura, azi: Zi
    var body: some View {
        Rand(x.client, x.document + ", " + (Zi(iso: x.emisa)?.scurt(azi) ?? ""), suma: Bani(x.total).text + (x.moneda == "RON" ? "" : " \(x.moneda)")) {
            Etichete { if let s = spv, x.stare != "platita" || x.anaf == "nok" { Chip(s.0, s.1) }; if let p = plata { Chip(p.0, p.1) } }.padding(.top, 3)
        }
    }
    private var spv: (String, Nuanta)? {
        if x.stareAnaf != nil { return x.anaf == "ok" ? ("Validată", .bine) : x.anaf == "nok" ? ("Respinsă", .urgent) : ("În lucru la ANAF", .pal) }
        return x.spv == true ? ("Trimisă", .bine) : x.spv == false ? ("Netrimisă în SPV", .atentie) : nil
    }
    private var plata: (String, Nuanta)? {
        switch x.stare {
        case "platita": return ("Încasată", .pal)
        case "partial": return ("Încasată parțial", .pal)
        case "stornata": return ("Stornată", .neutru)
        case "facturata": return ("Are factură", .pal)
        case "intarziata": return (x.eticheta(azi) ?? "Întârziată", .urgent)
        default: return x.tip == "storno" ? ("Storno", .neutru) : x.tip == "factura" ? Zi(iso: x.scadenta ?? "").map { ("Până pe \($0.scurt(azi))", .neutru) } : nil
        }
    }
}

// MARK: Primite

/// Facturile de la furnizori, venite din e-Factura: întâi cele noi.
private struct PrimiteLista: View {
    let l: Lucru
    @Binding var primite: [FacturaPrimita]?
    @Binding var dupa: String?
    @Binding var ascunse: Bool
    let maiMulte: () -> Void, cauta: () -> Void
    @Environment(\.depozit) private var depozit
    var body: some View {
        let legat = depozit.facturare?.anaf?.legat == true
        if let t = primite {
            let v = ascunse ? t : t.filter { $0.stare != "ascunsa" }, noi = v.filter { noua($0) }, rest = v.filter { !noua($0) }
            Group {
                if v.isEmpty { Section { Text(legat ? "Nicio factură primită încă. Le căutăm singuri de câteva ori pe zi." : "Facturile de la furnizori vin singure aici după ce conectezi SPV.").foregroundStyle(Color.stins) } }
                if !noi.isEmpty { Section("Noi") { ForEach(noi) { rand($0) } } }
                if !rest.isEmpty { Section { ForEach(rest) { rand($0) } } }
                Section {
                    if dupa != nil { Button("Arată mai multe", systemImage: "plus", action: maiMulte).disabled(l.merge) }
                    if legat { Button("Caută acum în SPV", systemImage: "arrow.clockwise", action: cauta).disabled(l.merge) }
                    else { NavigationLink { SPVView() } label: { Rand("Conectează SPV", "O faci o dată, de pe calculator", simbol: "checkmark.shield", nuanta: .urgent) } }
                    if t.contains(where: { $0.stare == "ascunsa" }) { Toggle("Arată și cele ascunse", isOn: $ascunse).tint(Color.cobalt) }
                } footer: { Text("Vin singure din SPV și le păstrăm 12 luni. Cele trecute la cheltuieli rămân în registru și după aceea.") }
            }.listRowBackground(Color.card)
        } else { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
    }
    private func trecuta(_ x: FacturaPrimita) -> Bool { depozit.evidenta.map { x.inRegistru($0.registru) != nil } ?? false }
    private func noua(_ x: FacturaPrimita) -> Bool { x.stare == "noua" && x.seCheltuie && !trecuta(x) }
    private func rand(_ x: FacturaPrimita) -> some View {
        NavigationLink { PrimitaView(id: x.id) } label: {
            Rand(x.nume, x.numar + ", " + (Zi(iso: x.emisa)?.scurt(depozit.azi) ?? ""), suma: Bani(x.total).text + (x.moneda == "RON" ? "" : " \(x.moneda)")) { Chip(x.eticheta(depozit.azi, eInRegistru: trecuta(x)), noua(x) ? .urgent : .pal).padding(.top, 3) }
        }.accessibilityIdentifier("primita-\(x.numar)")
    }
}

// MARK: Plăți

/// Facturile și banii, față în față: ce ai de primit, ce ai de plătit și ce s-a mișcat prin bancă fără factură.
private struct PlatiLista: View {
    /// `nil` cât facturile de la server nu au venit: se vede doar ce știe registrul.
    let primite: [FacturaPrimita]?, toateVenite: Bool, lucreaza: Bool, vechi: Bool, dinNou: () -> Void
    /// Foaia o deschide lista, nu secțiunea: altfel s-ar deschide câte una pentru fiecare rând.
    let deschide: (Operatiune) -> Void
    @Environment(\.depozit) private var depozit
    @Environment(\.drum) private var drum
    @Environment(\.abonament) private var abonament
    @State private var toate: Set<String> = []
    var body: some View {
        if let e = depozit.evidenta {
            let x = FacturiSiPlati(registru: e.registru, facturi: depozit.deIncasat, primite: primite ?? [], azi: depozit.azi, bineAsa: { e.eVerificat("document-\($0)") }) { depozit.areDocument($0) }
            Group {
                if primite == nil {
                    if lucreaza { HStack { Spacer(); ProgressView(); Spacer() }.listRowBackground(Color.clear) }
                    else { Section { Button("Încearcă din nou", systemImage: "arrow.clockwise", action: dinNou) } header: { Text("Facturile nu au venit") } footer: { Text("Verifică internetul. Mai jos e doar ce se vede din registru.").accessibilityIdentifier("doar-din-registru") } }
                } else if vechi, !lucreaza { Section { Avertisment("Nu am putut actualiza facturile. Sunt cele de data trecută.").listRowBackground(Color.clear) } }
                if primite != nil, x.totulSePotriveste { Section { ContentUnavailableView("Totul se potrivește", systemImage: "checkmark.circle", description: Text("Nicio factură neplătită și nicio plată fără factură.")) } }
                parte("De primit", x.totalDePrimit, .cobalt, .white, x.dePrimit) { f in dePrimit(f) }
                parte("De plătit", x.totalDePlatit, .portocaliu, .cerneala, x.dePlatit) { f in dePlatit(f, x.parPlatite.contains(f.id)) }
                parte("Încasări fără factură", x.totalIncasariFara, .palid, .scris, x.incasariFara) { o in incasare(o) }
                parte("Plăți fără factură", x.totalPlatiFara, .palid, .scris, x.platiFara) { o in plata(o) }
                Section { Button { drum.cuAcces(abonament, .extras) } label: { Rand("Importă extrasul bancar", "CSV, XML sau MT940", simbol: "building.columns", sageata: true) }.buttonStyle(.plain) } footer: { Text("Lista se face din facturi și din extrasul bancar. Cu cât extrasul e mai nou, cu atât e mai exactă." + (toateVenite ? "" : " Sunt foarte multe facturi primite, deci se văd doar cele mai noi.")) }
            }.listRowBackground(Color.card)
        }
    }
    @ViewBuilder private func parte<T: Identifiable>(_ titlu: String, _ total: Bani, _ fond: Color, _ c: Color, _ lista: [T], @ViewBuilder _ rand: @escaping (T) -> some View) -> some View {
        if !lista.isEmpty {
            let tot = toate.contains(titlu) || lista.count <= 9
            Section {
                HStack(alignment: .firstTextBaseline) { Text(titlu).font(.headline.weight(.bold)); Spacer(minLength: 8); SumaMare(suma: total, marime: 23) }.foregroundStyle(c).padding(.vertical, 4).listRowBackground(fond).accessibilityElement(children: .combine)
                ForEach(tot ? lista : Array(lista.prefix(8))) { rand($0) }
                if !tot { Button("Arată toate cele \(String(lista.count))", systemImage: "plus") { toate.insert(titlu) } }
            }
        }
    }
    private func dePrimit(_ f: FacturaDeIncasat) -> some View {
        let z = f.intarziere(depozit.azi)
        return NavigationLink { FacturaDeschisa(id: f.id) } label: {
            Rand(f.client, f.document + (z > 0 ? "" : f.scadenta.map { ", până pe \($0.scurt(depozit.azi))" } ?? ""), suma: f.deLuat.text + (f.inLei ? "" : " \(f.moneda)")) { if z > 0 { Chip("Întârzie \(zile(z))").padding(.top, 3) } }
        }
    }
    private func dePlatit(_ f: FacturaPrimita, _ par: Bool) -> some View {
        let e = f.eticheta(depozit.azi)
        return NavigationLink { PrimitaView(id: f.id) } label: {
            Rand(f.nume, f.numar + (f.scadenta.flatMap { Zi(iso: $0) }.map { ", până pe \($0.scurt(depozit.azi))" } ?? ""), suma: f.plata.text + (f.moneda == "RON" ? "" : " \(f.moneda)")) { if par { Chip("Pare plătită deja", .pal).padding(.top, 3) } else if e != "Nouă" { Chip(e).padding(.top, 3) } }
        }
    }
    /// Din lunile închise se vede, dar nu se mai poate schimba.
    private func incasare(_ o: Operatiune) -> some View {
        let poate = depozit.evidenta?.registru.sePoateModifica(o.id) == true
        return VStack(alignment: .leading, spacing: 10) {
            miscare(o, o.data.scurt(depozit.azi), poate)
            if poate, depozit.facturare?.gata == true { Button("Fă factura", systemImage: "doc.badge.plus") { drum.facturaNoua(depozit, abonament, PornireFactura(dinBanca: o)) }.buttonStyle(StilButon(.contur, intins: false)).accessibilityIdentifier("fa-factura-\(o.id)") }
        }
    }
    private func plata(_ o: Operatiune) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            miscare(o, "\(o.data.scurt(depozit.azi)), \(o.document)", depozit.evidenta?.registru.sePoateModifica(o.id) == true)
            AtaseazaFactura(id: o.id, scurt: true)
        }
    }
    private func miscare(_ o: Operatiune, _ detaliu: String, _ poate: Bool) -> some View {
        Button { deschide(o) } label: { Rand(o.explicatie, detaliu, suma: o.suma.text) { if !poate { Chip("Lună închisă", .neutru).padding(.top, 3) } } }.buttonStyle(.borderless).disabled(!poate).accessibilityIdentifier("miscare-\(o.id)")
    }
}
