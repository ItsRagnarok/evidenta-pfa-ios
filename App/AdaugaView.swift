import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import EvidentaCore

private struct ValutaCitita: Equatable { let suma: Bani, moneda: String }
/// Cu ce a pornit formularul: la asta se întoarce ce a completat aplicația singură dintr-un document înlocuit, și față de asta se vede ce ai schimbat.
private struct Inceput {
    var suma = "", document = "", explicatie = "", data = Zi.azi, dataFactura: Zi?
    var mod = Mod.banca, esteVenit = true, categorie = Categorie.servicii, origine = Origine.romania, procent = 100, autoExclusiv = false, luni = 36
}

struct AdaugaView: View {
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @Environment(\.abonament) private var abonament
    @Environment(\.drum) private var drum
    @State private var oferta = false
    @State private var plata = false
    @State private var suma = ""
    @State private var document = ""
    @State private var explicatie = ""
    @State private var data = Date()
    @State private var mod = Mod.banca
    @State private var esteVenit = true
    @State private var categorie = Categorie.servicii
    @State private var procent = 100
    @State private var autoExclusiv = false
    @State private var luni = 36
    @State private var origine = Origine.romania
    @State private var poza: Data?
    @State private var alegeFisier = false
    @State private var pornit = false
    @State private var valuta: ValutaCitita?
    @State private var cursInfo: String?
    /// Cursul pentru D301, cel dinaintea zilei facturii. Suma cheltuielii rămâne la cursul din ziua plății.
    @State private var cursD301: CursBNR?
    /// Zilele pentru care s-au cerut cursurile și câte cereri sunt încă pe drum.
    @State private var cursLa: [Zi]?
    @State private var cereri = 0
    /// Data facturii din străinătate, citită sau scrisă acum; cât lipsește, o dă motorul.
    @State private var dataFactura: Zi?
    /// TVA-ul furnizorului, în moneda facturii.
    @State private var tva = ""
    /// Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu.
    @State private var sumaAuto = ""
    @State private var documentAuto = ""
    @State private var explicatieAuto = ""
    @State private var tvaAuto = ""
    @State private var dataFacturaAuto: Zi?
    @State private var dataAuto: Zi?
    @State private var origineAuto: Origine?
    @State private var categorieAuto: Categorie?
    @State private var inceput = Inceput()
    /// Un document pus acum, nu cel cu care s-a deschis formularul.
    @State private var documentNou = false
    @State private var renunta = false
    @State private var confirmaStergere = false
    /// Data propusă e cea a facturii, nu a plății: omul trebuie să o verifice.
    @State private var dataDeVerificat: Zi?
    /// Seamănă cu una din registru sau e într-o lună închisă; se întreabă la salvare.
    @State private var intrebare: Intrebare?
    /// Omul a spus că operațiunea rămâne la fel cu alta, fiindcă sunt chiar două.
    @State private var suntDoua = false
    /// Omul a spus că e altă plată decât cea cu același număr, deci verificarea nu mai întreabă de ele.
    @State private var altaPlata = false
    /// Plata din extras despre care omul a spus că e alta.
    @State private var altaDin: Int?
    /// Categoria a ales-o omul, deci o înlocuiește pe cea de la extras.
    @State private var categorieAleasa = false
    /// Factura citită acum e pe CNP, deci cheltuiala s-ar putea să nu fie acceptată.
    @State private var peCNP = false
    /// Factura pe care omul a spus că o plătește încasarea aceasta.
    @State private var legata: FacturaDeIncasat?
    @State private var lucreaza = false
    @State private var ramas: String?
    private let primit: Data?
    /// Factura din SPV din care se face plata; `primit` e PDF-ul ei.
    private let factura: FacturaPrimita?
    /// Operațiunea modificată; `nil` când se adaugă una nouă.
    private let veche: Operatiune?
    /// Cum se deschide: pe plată și direct cu camera.
    private let pornestePlata: Bool, cuCamera: Bool

    init(primit: Data? = nil, modifica veche: Operatiune? = nil, plata: Bool = false, foto: Bool = false) { self.primit = primit; self.veche = veche; factura = nil; pornestePlata = plata; cuCamera = foto }
    init(factura: FacturaPrimita, pdf: Data, modifica veche: Operatiune?, categorie: Categorie? = nil) { self.factura = factura; primit = pdf; self.veche = veche; pornestePlata = true; cuCamera = false; if let categorie { _categorie = State(initialValue: categorie) } }
    @State private var aleasa: PhotosPickerItem?
    @State private var galerie = false
    @State private var camera = false
    @State private var citeste = false
    @State private var citit = false
    @State private var eroare: String?

    private var bani: Bani { Bani(text: suma) ?? .zero }

    var body: some View {
        NavigationStack {
            formular
                .navigationTitle(veche != nil ? (plata ? "Modifică plata" : "Modifică încasarea") : plata ? "Plată nouă" : "Încasare nouă").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { if schimbat { renunta = true } else { inchide() } }.disabled(lucreaza) } }
                .confirmationDialog("Renunți la modificări?", isPresented: $renunta, titleVisibility: .visible) { Button("Renunță la ele", role: .destructive) { inchide() } } message: { Text("Ce ai completat nu se salvează.") }
                .baraJos { ButonPlin(plata ? "Salvează plata" : "Salvează încasarea", "checkmark", merge: lucreaza, id: "salveaza") { salveaza() }.disabled(bani <= .zero || document.isEmpty || explicatie.isEmpty || citeste) }
                .modifier(AlegeDocument(camera: $camera, galerie: $galerie, fisier: $alegeFisier, aleasa: $aleasa, gata: proceseaza) { eroare = $0 })
        }
        .onAppear(perform: porneste)
        .sheet(isPresented: $oferta) { OfertaView() }
        .onChange(of: abonament.acces) { _, a in if a, let poza { proceseaza(poza) } }
        .onChange(of: zileCurs) { _, z in if valuta != nil, cursLa != z { Task { await converteste() } } }
        .onChange(of: suma) { if let f = legata, f.rest != bani { legata = nil } }
        // Numărul altei facturi înseamnă că o plătește pe aceea. Orice alt număr e al plății, iar factura rămâne legată.
        .onChange(of: document) { _, d in if let f = legata, f.document != d, depozit.deIncasat.contains(where: { $0.document == d }) { legata = nil } }
        // A trecut miezul nopții cu formularul deschis: o dată neatinsă devine cea de azi.
        .onChange(of: depozit.azi) { v, n in if veche == nil, dataAuto == nil, Zi(data) == v { data = n.date; inceput.data = n } }
        .interactiveDismissDisabled(schimbat || lucreaza)
    }
    private var formular: some View {
        Form {
            Section { Picker("Tip", selection: $plata) { Text("Încasare").tag(false); Text("Plată").tag(true) }.pickerStyle(.segmented) }.listRowBackground(Color.clear).listRowInsets(EdgeInsets())
            if plata { documentul }
            Section { CampSuma(titlu: "Suma, lei", text: $suma, culoare: plata ? .scris : .accent) } footer: {
                VStack(alignment: .leading, spacing: 6) {
                    if let a = avertisment { Text(a).foregroundStyle(Color.atentie).accessibilityIdentifier("avertisment-curs") }
                    if let cursInfo { Text(cursInfo).accessibilityIdentifier("curs") }
                }
            }.listRowBackground(Color.clear)
            if !plata, let f = potrivita { sugestie(f) }
            campuri
            if plata { deducere; efect } else {
                Section { Toggle(isOn: $esteVenit) { VStack(alignment: .leading, spacing: 2) { Text("Este venit din activitate").fontWeight(.semibold); Text("Oprește pentru bani puși de tine sau împrumuturi").font(.footnote).foregroundStyle(Color.stins) } }.tint(Color.cobalt).accessibilityIdentifier("Este venit din activitate") }.listRowBackground(Color.card)
            }
            if veche != nil {
                Section { Button("Șterge operațiunea", role: .destructive) { confirmaStergere = true } } footer: { Text("După ce închizi luna, corectezi prin stornare sau o deschizi din nou.") }.listRowBackground(Color.card)
            }
        }
        .fondulListei().listSectionSpacing(12).scrollDismissesKeyboard(.interactively)
        .confirmationDialog("Ștergi operațiunea?", isPresented: $confirmaStergere, titleVisibility: .visible) {
            Button("Șterge", role: .destructive) { sterge() }
        } message: { Text("Se șterge și documentul atașat. Nu se poate recupera.") }
        .alertaEroare($eroare)
        .intrebare($intrebare)
        .background { Color.clear.alert("Mai e un pas", isPresented: Binding(get: { ramas != nil }, set: { if !$0 { ramas = nil } })) { Button("Am înțeles") { inchide() } } message: { Text(ramas ?? "") } }
    }

    // MARK: Documentul
    @ViewBuilder private var documentul: some View {
        let stare = veche.map { depozit.stareDocument($0.id) } ?? .lipsa, are = poza != nil || stare != .lipsa
        Section {
            if citeste || are {
                HStack(spacing: 14) {
                    if citeste { ProgressView().frame(width: 52, height: 60) } else { FoaieMica() }
                    VStack(alignment: .leading, spacing: 2) { Text(citeste ? "Citesc documentul…" : poza == nil ? (stare == .aici ? "Are document atașat" : stare == .inCont ? "Are document în cont" : "Poate are document în cont") : citit ? "Document atașat" : "Document atașat, necitit").font(.body.weight(.bold)); Text(starea).font(.subheadline) }
                    Spacer(minLength: 4)
                    if !citeste { Menu("Schimbă") { surse }.font(.subheadline.weight(.bold)).padding(.horizontal, 14).frame(minHeight: 44).background(Color.card, in: .rect(cornerRadius: 13)) }
                }.foregroundStyle(Color.scris).listRowBackground(Color.palid)
                if poza != nil, !abonament.acces { Button("Citește-l automat, cu ȚinCont Pro", systemImage: "wand.and.stars") { oferta = true }.listRowBackground(Color.card) }
            } else { surse.listRowBackground(Color.card) }
        } footer: { if peCNP { Text("Factura e pe CNP, nu pe activitate. Cere-i furnizorului una cu CUI-ul tău.").foregroundStyle(Color.atentie).accessibilityIdentifier("pe-cnp") } else if !are, !citeste { Text("Suma, data și furnizorul se citesc singure, pe telefonul tău.") } }
    }
    @ViewBuilder private var surse: some View {
        if Scaner.disponibil { Button("Scanează bonul", systemImage: "camera.viewfinder") { camera = true } }
        Button("Alege un document (PDF)", systemImage: "doc") {
            #if DEBUG
            if let d = FacturaDemo.aDoua { proceseaza(d); return }
            #endif
            alegeFisier = true
        }
        Button("Alege o poză", systemImage: "photo") { galerie = true }
    }
    private var starea: String { poza == nil ? "Dacă alegi altul, îl înlocuiește" : citit ? "Verifică datele de mai jos" : abonament.acces ? "Nu am putut citi suma, scrie-o tu" : "Scrie datele de mai jos" }

    // MARK: Câmpurile
    private var campuri: some View {
        Section {
            Pereche {
                Camp(plata ? "Data plății" : "Data") { DatePicker(plata ? "Data plății" : "Data", selection: $data, in: ...depozit.azi.date, displayedComponents: .date).labelsHidden().accessibilityIdentifier("data-platii") }
                Camp("Număr") { TextField("Factură sau bon", text: $document).font(.body.weight(.medium)).autocorrectionDisabled().accessibilityLabel("Număr").accessibilityIdentifier("document") }
            }
            Camp(plata ? "Furnizor" : "Client") { TextField("Numele", text: $explicatie).font(.body.weight(.medium)).autocorrectionDisabled().accessibilityLabel(plata ? "Furnizor" : "Client").accessibilityIdentifier("explicatie") }
            if plata { Picker("Categorie", selection: Binding(get: { categorie }, set: { categorie = $0; categorieAleasa = true; categorieAuto = nil })) { ForEach(Categorie.allCases, id: \.self) { Text($0.nume).tag($0) } } }
            Picker("Plătit prin", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }.pickerStyle(.segmented)
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                if factura != nil, veche == nil { Text("La Data plății pune ziua în care ai plătit factura.") }
                else if plata, let z = dataDeVerificat, z == Zi(data) { Text(TexteTVA.ziuaPlatii).foregroundStyle(Color.atentie).accessibilityIdentifier("verifica-data") }
                if let d = gasita { Text(veche == nil ? d.text : d.textLaModificare).foregroundStyle(Color.atentie).accessibilityIdentifier("dublura") }
            }
        }.listRowBackground(Color.card)
    }

    // MARK: Factura plătită
    /// O factură neplătită cu exact suma scrisă. Se leagă doar dacă omul apasă pe ea.
    private var potrivita: FacturaDeIncasat? {
        guard veche == nil, esteVenit, bani > .zero else { return nil }
        if let legata { return legata }
        return depozit.deIncasat.first { $0.inLei && $0.dinRegistru == nil && $0.rest == bani }
    }
    /// Factura care se marchează la salvare. În registru intră cu numărul ei, ca aceiași bani să nu se mai ceară o dată.
    private var deMarcat: FacturaDeIncasat? { plata ? nil : legata == nil ? nil : potrivita }
    private var numar: String { deMarcat?.document ?? document }
    private func sugestie(_ f: FacturaDeIncasat) -> some View {
        Section {
            Button { if legata == nil { legata = f; document = f.document; explicatie = f.client } else { legata = nil } } label: {
                HStack(spacing: 13) {
                    Patrat(simbol: "doc.text", nuanta: .plin)
                    VStack(alignment: .leading, spacing: 2) { Text(legata == nil ? "Pare plata facturii \(f.document)" : "Plătește factura \(f.document)").fontWeight(.bold); Text(legata == nil ? "\(f.client), aceeași sumă. Apasă dacă e ea." : "\(f.client). Factura se marchează plătită" + (document == f.document ? "." : ", iar în registru intră cu numărul ei.")).font(.subheadline) }.multilineTextAlignment(.leading)
                    Spacer(minLength: 4); Image(systemName: legata == nil ? "circle" : "checkmark.circle.fill").font(.title2).foregroundStyle(Color.accent)
                }.foregroundStyle(Color.scris).contentShape(.rect)
            }.buttonStyle(.plain).accessibilityIdentifier("factura-potrivita").accessibilityAddTraits(legata == nil ? [] : .isSelected)
        }.listRowBackground(Color.palid)
    }

    // MARK: Cât se scade
    private var deducere: some View {
        Section {
            // La normă taxele nu depind de cheltuieli, deci nu se cere cât e pentru activitate.
            if !laNorma {
                if categorie.cereProcent { Stepper("Pentru activitate: \(String(procent))%", value: $procent, in: 0...100, step: 5) }
                if categorie == .auto { Toggle("Doar pentru activitate, cu foi de parcurs", isOn: $autoExclusiv).tint(Color.cobalt) }
                if categorie == .echipament && bani >= Praguri.mijlocFix { Stepper("Amortizare: \(numarat(luni, "o lună", "luni"))", value: $luni, in: 12...240, step: 12) }
            }
            Picker("Furnizor din", selection: Binding(get: { origine }, set: { origine = $0; origineAuto = nil })) { Text("România").tag(Origine.romania); Text("UE").tag(Origine.ue); Text("Afara UE").tag(Origine.afaraUE) }
            if intraInD301 {
                Camp(TexteTVA.dataFacturii) { DatePicker(TexteTVA.dataFacturii, selection: Binding(get: { ziuaFacturii.date }, set: { dataFactura = Zi($0) }), in: ...depozit.azi.date, displayedComponents: .date).labelsHidden().accessibilityIdentifier("data-facturii") }
                VStack(alignment: .leading, spacing: 2) {
                    CampBani(titlu: TexteTVA.campTVA(valuta?.moneda), text: $tva)
                    Text(TexteTVA.subTVA).font(.footnote).foregroundStyle(Color.stins)
                }
            }
        } footer: {
            if let t = TexteTVA.nota(origine, categorie, ziuaTVA: min(ziuaFacturii, Zi(data)), azi: depozit.azi) { Text(t).accessibilityIdentifier("nota-strain") }
        }.listRowBackground(Color.card)
    }
    private var laNorma: Bool { depozit.evidenta?.regim(an: Zi(data).an) == .norma }
    /// Cât se scade și cu cât scad taxele anului, înainte de a salva.
    private var efect: some View {
        let d = dedus, nimic = d == .zero || bani <= .zero || laNorma
        return Section {
            HStack(alignment: .top, spacing: 13) {
                Image(systemName: nimic ? "info.circle" : "checkmark.circle").font(.title2).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(laNorma ? "La normă, cheltuielile nu scad taxele" : bani <= .zero ? "Cât se scade" : d == nil ? "Se scade în limita de protocol" : nimic ? "Nu se scade acum" : "Se scad \((d ?? .zero).text) lei").font(.body.weight(.bold)).accessibilityIdentifier("se-scad")
                    Text(laNorma ? "Taxele se plătesc din normă. Plata rămâne în registru, cu documentul ei." : categorie.explicatie(suma: bani)).font(.subheadline)
                }
                Spacer(minLength: 4)
                if let c = castig { VStack(alignment: .trailing, spacing: 1) { Text("taxe mai mici cu circa").font(.caption).multilineTextAlignment(.trailing); SumaMare(suma: c, marime: 22) }.accessibilityElement(children: .combine).accessibilityIdentifier("castig") }
            }.foregroundStyle(nimic ? Color.scris : Color.verde)
        }.listRowBackground(nimic ? Color.card2 : Color.verdePal)
    }
    private var dedus: Bani? {
        switch categorie.fel(suma: bani, procent: procent, autoExclusiv: autoExclusiv) {
        case .cheltuiala(.integral): bani
        case .cheltuiala(.parteActivitate(let p)): bani.procent(Int64(p))
        case .cheltuiala(.autoMixt): bani.procent(50)
        case .plataNedeductibila: .zero
        default: nil
        }
    }
    private var castig: Bani? {
        guard veche == nil, let e = depozit.evidenta, let d = dedus, d > .zero, let acum = e.taxe(an: Zi(data).an)?.total, let apoi = e.taxeleCu(an: Zi(data).an, inPlus: d), acum > apoi else { return nil }
        return acum - apoi
    }

    private func porneste() {
        guard !pornit else { return }
        pornit = true; data = depozit.azi.date; plata = pornestePlata
        if let veche { incarca(veche) }
        tineInceputul()
        if let factura { dinFactura(factura); tineInceputul(); return }
        if veche != nil { return }
        var d = primit
        #if DEBUG
        d = d ?? FacturaDemo.ceruta
        #endif
        if let d { plata = true; proceseaza(d) } else if cuCamera, Scaner.disponibil { camera = true }
    }
    /// Datele vin exact din e-Factura, deci documentul nu se mai citește.
    private func dinFactura(_ f: FacturaPrimita) {
        plata = true; poza = primit; citit = true; document = f.numar; documentAuto = f.numar; explicatie = f.nume; explicatieAuto = f.nume
        dataFactura = Zi(iso: f.emisa) ?? dataFactura; dataFacturaAuto = dataFactura
        guard veche == nil else { return }
        if f.moneda == "RON" { suma = f.plata.text; sumaAuto = suma } else { valuta = ValutaCitita(suma: f.plata, moneda: f.moneda); Task { await converteste() } }
    }
    private func tineInceputul() { inceput = Inceput(suma: suma, document: document, explicatie: explicatie, data: Zi(data), dataFactura: dataFactura, mod: mod, esteVenit: esteVenit, categorie: categorie, origine: origine, procent: procent, autoExclusiv: autoExclusiv, luni: luni) }
    private func proceseaza(_ d: Data) {
        poza = d; peCNP = false; documentNou = true
        // Fără abonament documentul se atașează, dar datele le scrie utilizatorul.
        guard abonament.acces else { return }
        citeste = true
        Task {
            let b = await CititorBon.citeste(d)
            citeste = false; citit = b.total != nil; peCNP = b.peCNP
            // Ce a venit singur din documentul dinainte pleacă odată cu el, și când cel nou nu are așa ceva. Ce ai scris tu rămâne.
            let i = inceput
            if explicatie.isEmpty || explicatie == explicatieAuto, let f = b.furnizor ?? (explicatie.isEmpty ? nil : i.explicatie) { explicatie = f; explicatieAuto = f }
            if document.isEmpty || document == documentAuto, let n = b.numar ?? (document.isEmpty ? nil : i.document) { document = n; documentAuto = n }
            let citita = b.data.flatMap { $0 <= depozit.azi ? $0 : nil }
            if veche?.dataFactura == nil, dataFactura == dataFacturaAuto { dataFactura = citita ?? i.dataFactura; dataFacturaAuto = dataFactura }
            // La modificare păstrăm data și suma deja verificate.
            if veche == nil {
                let z = (b.platita ?? b.data).flatMap { $0 <= depozit.azi ? $0 : nil }
                dataDeVerificat = b.ziuaPlatiiLipseste ? z : nil
                // Ziua aleasă de tine nu se schimbă după document.
                let aleasa = Zi(data) != i.data && Zi(data) != dataAuto
                if aleasa {} else if let z { data = z.date } else if let v = dataAuto, v == Zi(data) { data = i.data.date }
                dataAuto = z
            }
            if let o = b.origine { origine = o; origineAuto = o; if categorie == .servicii { categorie = .software; categorieAuto = .software } }
            else {
                if origine == origineAuto { origine = i.origine }
                if categorie == categorieAuto { categorie = i.categorie }
                origineAuto = nil; categorieAuto = nil
            }
            // Un document necitit nu șterge valuta și TVA-ul unei plăți deja salvate.
            guard let t = b.total else {
                if veche == nil { uitaValuta(); if tva == tvaAuto { tva = ""; tvaAuto = "" }; if suma == sumaAuto { suma = i.suma; sumaAuto = suma } }
                return
            }
            if tva.isEmpty || tva == tvaAuto, b.tva != nil || veche == nil || b.moneda != valuta?.moneda ?? "RON" { tva = b.tva?.text ?? ""; tvaAuto = tva }
            uitaValuta()
            if b.moneda == "RON" { if suma.isEmpty || suma == sumaAuto { suma = t.text; sumaAuto = t.text } }
            else { if suma == sumaAuto { suma = ""; sumaAuto = "" }; valuta = ValutaCitita(suma: t, moneda: b.moneda); await converteste() }
        }
    }

    /// E ceva de pierdut la „Renunță”? Ce a completat aplicația singură se vede din document.
    private var schimbat: Bool {
        let i = inceput
        if documentNou || mod != i.mod || Zi(data) != i.data && Zi(data) != dataAuto { return true }
        if plata ? categorie != i.categorie && categorie != categorieAuto || origine != i.origine && origine != origineAuto || tva != tvaAuto : esteVenit != i.esteVenit { return true }
        if plata, categorie.cereProcent && procent != i.procent || categorie == .auto && autoExclusiv != i.autoExclusiv || categorie == .echipament && bani >= Praguri.mijlocFix && luni != i.luni { return true }
        if document != documentAuto || explicatie != explicatieAuto || dataFactura != dataFacturaAuto { return true }
        return veche.map { plata == $0.fel.esteIncasare || bani != $0.suma } ?? (suma != sumaAuto)
    }

    private func incarca(_ o: Operatiune) {
        plata = !o.fel.esteIncasare; suma = o.suma.text; data = o.data.date; mod = o.mod
        // Un document atașat acum poate corecta numărul și numele.
        document = o.document; documentAuto = o.document; explicatie = o.explicatie; explicatieAuto = o.explicatie
        esteVenit = o.fel != .incasareNeimpozabila; origine = o.origine
        guard plata else { return }
        if let v = o.valuta, v.eBuna { valuta = ValutaCitita(suma: v.suma, moneda: v.moneda); cursLa = [o.data, FacturaStraina.ziuaCursului(dataFacturii: o.ziuaFacturii, dataPlatii: o.data)]; cursInfo = TexteTVA.peFactura(v.suma, v.moneda) }
        if let t = o.tvaInValuta ?? o.tvaFactura { tva = t.text; tvaAuto = tva }
        categorie = o.categorie ?? .altele
        if case .cheltuiala(.parteActivitate(let p)) = o.fel { procent = p }
        autoExclusiv = categorie == .auto && o.fel == .cheltuiala(.integral)
        luni = depozit.evidenta?.mijloaceFixe.first { $0.operatiune == o.id }?.luni ?? 36
    }

    private func sterge() {
        guard let veche else { return }
        do { try depozit.sterge(veche.id); inchide() } catch { eroare = error.localizedDescription }
    }

    private var dublura: Dublura? {
        // O factură în valută are altă sumă în lei în fiecare zi, deci se compară suma de pe ea.
        let strain = origine == .romania ? nil : valuta.map { (suma: $0.suma, moneda: $0.moneda) }
        guard let e = depozit.evidenta, let d = e.registru.dublura(plata: plata, document: numar, nume: explicatie, suma: bani, data: Zi(data), fara: veche?.id, valuta: strain) else { return nil }
        // Despre cele două omul a spus deja că sunt chiar două.
        if let veche, d.fel == .identica, [veche.id, d.operatiune.id].contains(where: { e.eVerificat("copie-\($0)") }) { return nil }
        return d
    }
    /// Operațiunea nouă pare să fie una adusă din extras, care își așteaptă factura.
    private var dinExtras: Dublura? {
        guard veche == nil, mod == .banca, bani > .zero, plata || esteVenit, let r = depozit.evidenta?.registru else { return nil }
        let d = r.dinExtras(nume: explicatie, suma: bani, data: Zi(data), valuta: strain?.valuta, plata: plata) { depozit.areDocument($0) }
        return d?.operatiune.id == altaDin ? nil : d
    }
    /// O altă tranșă a aceleiași facturi e doar de știut, deci nu ascunde banii veniți prin extras.
    private var gasita: Dublura? { let d = dublura; return d == nil || d?.fel == .altaSuma ? dinExtras ?? d : d }

    private func uitaValuta() { valuta = nil; cursInfo = nil; cursD301 = nil; cursLa = nil }

    // MARK: Factura din străinătate
    private var ziuaFacturii: Zi { dataFactura ?? FacturaStraina.dataFacturii(veche: veche, dataPlatii: Zi(data)) }
    /// Produsele au altă regulă, deci la ele nu se cere nimic pentru D301.
    private var intraInD301: Bool { plata && origine != .romania && !categorie.eProdus }
    /// Ziua plății, pentru suma din registru, și ziua cursului din D301.
    private var zileCurs: [Zi] { [Zi(data), FacturaStraina.ziuaCursului(dataFacturii: ziuaFacturii, dataPlatii: Zi(data))] }
    /// Ce se ține minte pentru D301. Regulile sunt în motor, aceleași pe toate trei.
    private var strain: FacturaStraina? {
        guard plata, origine != .romania else { return nil }
        return FacturaStraina.din(suma: bani, sumaFacturii: valuta?.suma, moneda: valuta?.moneda ?? "RON", curs: cursD301, tva: Bani(text: tva), ziuaCursului: zileCurs[1], veche: veche)
    }
    /// La produse câmpurile nu se văd, deci nici nu se salvează. Rămân scrise aici, dacă schimbi categoria înapoi.
    private var tvaDeSalvat: Bani? { intraInD301 ? strain?.tvaFactura : nil }
    private var dataDeSalvat: Zi? { intraInD301 ? ziuaFacturii : nil }
    private var avertisment: String? { intraInD301 && cereri == 0 && bani > .zero ? strain?.avertisment : nil }

    /// Transformă suma din valută la cursul BNR din ziua plății. Nu atinge o sumă scrisă de tine.
    private func converteste() async {
        guard let v = valuta else { return }
        let z = zileCurs
        cursLa = z; cursD301 = nil; cereri += 1; defer { cereri -= 1 }
        async let dinainte = ClientBNR.curs(v.moneda, la: z[1])
        let c = await ClientBNR.curs(v.moneda, la: z[0]), f = await dinainte
        guard valuta == v, zileCurs == z else { return }
        cursD301 = f; cursInfo = TexteTVA.conversie(v.suma, v.moneda, c)
        if let c, suma.isEmpty || suma == sumaAuto { suma = c.inLei(v.suma).text; sumaAuto = suma }
    }

    /// Cât cursul e pe drum, mai așteaptă puțin, ca plata să nu se salveze fără el.
    private func salveaza(oricum: Bool = false) {
        if !oricum { suntDoua = false; altaPlata = false }
        if !oricum, let d = gasita, d.fel == .identica || d.fel == .dinExtras || veche == nil && d.fel == .altaZi { intreaba(d); return }
        if intraInD301, !tva.isEmpty, Bani(text: tva) == nil { eroare = TexteTVA.tvaGresit; return }
        depozit.cuLuna(Zi(data), lunaInchisa, "Deschide luna și salvează", intreaba: { intrebare = $0 }) { deschide in dupaCurs { scrieInRegistru(deschide) } }
    }
    private var lunaInchisa: String { plata ? "Plata e într-o lună închisă" : "Încasarea e într-o lună închisă" }
    private func dupaCurs(_ f: @escaping () -> Void) {
        guard plata, origine != .romania, cereri > 0 else { f(); return }
        lucreaza = true
        Task { for _ in 0..<40 where cereri > 0 { try? await Task.sleep(for: .milliseconds(200)) }; lucreaza = false; f() }
    }
    private func scrieInRegistru(_ deschide: Bool) {
        do {
            let z = Zi(data)
            let p = categorie.cereProcent ? procent : 100
            let id = try depozit.modifica { (e: inout Evidenta) throws -> Int in
                if deschide { e.redeschideLuna(an: z.an, luna: z.luna) }
                if let veche {
                    let id = veche.id
                    if plata { try e.modificaPlata(id, data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, categorie: categorie, procent: p, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni, valuta: strain?.valuta, tvaFactura: tvaDeSalvat, dataFactura: dataDeSalvat) }
                    else { try e.modificaIncasare(id, data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, esteVenit: esteVenit) }
                    if suntDoua { e.suntDoua(id) }
                    return id
                }
                let id = plata ? try e.plata(data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, categorie: categorie, procent: p, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni, valuta: strain?.valuta, tvaFactura: tvaDeSalvat, dataFactura: dataDeSalvat)
                      : try e.incasare(data: z, document: numar, explicatie: explicatie, suma: bani, mod: mod, esteVenit: esteVenit)
                if altaPlata { e.altaPlata(id) }; if suntDoua { e.suntDoua(id) }
                if let altaDin { e.altaDecatInExtras(altaDin, id) }
                return id
            }
            // Registrul se deschide unde se vede ce s-a salvat, chiar dacă nu e luna de azi.
            drum.luna = z.an * 12 + z.luna - 1
            if plata, let poza {
                do { try depozit.salveazaPoza(poza, id: id) }
                catch { self.poza = nil; suma = ""; eroare = "Plata a fost salvată în registru, dar documentul nu. Păstrează originalul."; return }
            }
            if plata { facturaFolosita() }
            // Încasarea e în registru; mai trebuie trecută și pe factură.
            if let f = deMarcat { marcheaza(f, z, bani, mod) { gata(z, id) }; return }
            gata(z, id)
        } catch { eroare = error.localizedDescription }
    }
    private func marcheaza(_ f: FacturaDeIncasat, _ z: Zi, _ s: Bani, _ m: Mod, _ apoi: @escaping @MainActor () -> Void) {
        lucreaza = true
        let i = IncasareOblio(serie: f.serie, numar: f.numar, data: z, suma: s, mod: m, document: document)
        Task { let r = await depozit.marcheaza([i]); lucreaza = false; if let r { ramas = r } else { apoi() } }
    }
    /// O operațiune nouă se vede imediat în registru. La modificare și la facturile din SPV rămâi unde erai.
    private func gata(_ z: Zi, _ id: Int) {
        #if DEBUG
        // Pentru probe: foaia se închide peste ecranul de dinainte.
        if ProcessInfo.processInfo.arguments.contains("-ramane") { inchide(); return }
        #endif
        if veche == nil, factura == nil { drum.registru(z.an, z.luna, arata: id) }; inchide()
    }
    /// Factura din SPV nu mai apare la „de trecut”.
    private func facturaFolosita() {
        guard let factura else { return }
        struct Stare: Encodable { let stare = "folosita" }
        let c = depozit.cont; Task { let _: FacturaPrimita? = try? await c.api("POST", "/primite/\(factura.id)", corp: Stare()) }
    }

    // MARK: E deja în registru
    private func intreaba(_ d: Dublura) {
        typealias Cale = Intrebare.Cale
        let o = d.operatiune, z = Zi(data)
        if veche != nil { intrebare = Intrebare(titlu: d.titlu, text: d.textLaModificare, cai: [Cale(d.butonDoua) { suntDoua = true; salveaza(oricum: true) }]); return }
        let arata = Cale("Arată-mi-o") { arataFisa(o.id, o.data) }
        // Factura aleasă mai are de plată exact atât, deci cea din registru e altă rată a ei, din aceeași zi.
        if d.fel == .identica, deMarcat != nil { intrebare = Intrebare(titlu: d.titlu, text: d.textLaModificare, cai: [arata, Cale(d.butonDoua) { suntDoua = true; salveaza(oricum: true) }]); return }
        if d.fel == .dinExtras {
            intrebare = Intrebare(titlu: d.titlu, text: d.text, cai: [Cale(Dublura.butonPune) { puneFactura(la: o) }, arata, Cale(d.butonAlta) { altaDin = o.id; salveaza(oricum: true) }]); return
        }
        // Dacă e altă plată, ea poate fi venit deja prin extras.
        // Ziua din bancă e cea bună, oricare ar fi cea de pe document. Dacă pe el scrie doar data facturii, nici atunci nu se știe că e ziua plății.
        let doarFactura = o.sursa != nil || dataDeVerificat == z
        let mutare = d.fel == .altaZi && o.data != z && o.sursa == nil ? Cale(d.butonMuta(z)) { muta(o) } : nil
        let pune = plata && poza != nil && !depozit.areDocument(o.id) && (doarFactura || o.data == z) ? Cale(Dublura.butonPune) { ataseaza(la: o) } : nil
        let alta = d.fel == .altaZi ? Cale(d.butonAlta) { altaPlata = true; if let b = dinExtras { intreaba(b) } else { salveaza(oricum: true) } } : nil
        let atentie = mutare == nil ? nil : depozit.evidenta?.atentie(.muta(o.id, z), azi: depozit.azi).map { "\n\nDacă o muți: " + $0 }
        intrebare = Intrebare(titlu: d.titlu, text: d.text + (atentie ?? ""), cai: (doarFactura ? [pune, arata, mutare, alta] : [pune, mutare, arata, alta]).compactMap(\.self))
    }
    /// Plata era pusă cu altă zi: se mută pe cea bună și primește documentul, dacă nu are.
    private func muta(_ o: Operatiune) {
        let z = Zi(data)
        do { try depozit.repara(.muta(o.id, z)) } catch { eroare = error.localizedDescription; return }
        if plata, let poza, !depozit.areDocument(o.id) {
            do { try depozit.ataseaza(poza, la: o.id) } catch { eroare = "Plata s-a mutat pe \(z.text), dar documentul nu s-a atașat. Păstrează originalul."; return }
        }
        if plata { facturaFolosita() }
        arataFisa(o.id, z)
    }
    /// Plata e deja în registru, cu numărul și ziua ei: îi lipsea doar documentul.
    private func ataseaza(la o: Operatiune) {
        guard let poza else { return }
        do { try depozit.ataseaza(poza, la: o.id) } catch { eroare = error.localizedDescription; return }
        facturaFolosita(); arataFisa(o.id, o.data)
    }
    /// Operațiunea adusă din extras ia numărul, numele și documentul. Ziua și suma din bancă rămân, iar categoria aleasă la extras se schimbă doar dacă ai ales acum alta.
    private func puneFactura(la o: Operatiune) {
        if intraInD301, !tva.isEmpty, Bani(text: tva) == nil { eroare = TexteTVA.tvaGresit; return }
        depozit.cuLuna(o.data, lunaInchisa, "Deschide luna și pune factura", intreaba: { intrebare = $0 }) { deschide in dupaCurs { puneFactura(la: o, deschide) } }
    }
    private func puneFactura(la o: Operatiune, _ deschide: Bool) {
        do {
            let p = categorie.cereProcent ? procent : 100, tva = tvaDeSalvat?.ori(o.suma.valoare, din: bani.valoare), zi = intraInD301 ? dataFactura : nil, strain = strain?.valuta, origine = plata ? origine : .romania
            try depozit.modifica { e in
                if deschide { e.redeschideLuna(an: o.data.an, luna: o.data.luna) }
                if plata, categorieAleasa || o.categorie == nil || o.categorie == .altele { try e.modificaPlata(o.id, data: o.data, document: document, explicatie: explicatie, suma: o.suma, mod: o.mod, categorie: categorie, procent: p, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni, valuta: strain, tvaFactura: tva, dataFactura: zi) }
                else { try e.puneFactura(la: o.id, document: numar, explicatie: explicatie, origine: origine, valuta: strain, tvaFactura: tva, dataFactura: zi) }
                if altaPlata { e.altaPlata(o.id) }
            }
        } catch { eroare = error.localizedDescription; return }
        if plata, let poza { do { try depozit.ataseaza(poza, la: o.id) } catch { eroare = "Factura e trecută la plata din extras, dar documentul nu s-a atașat. Păstrează originalul."; return } }
        if plata { facturaFolosita() }
        guard let f = deMarcat else { arataFisa(o.id, o.data); return }
        marcheaza(f, o.data, o.suma, o.mod) { arataFisa(o.id, o.data) }
    }
    /// Fișa se deschide abia după ce se închide foaia aceasta, fie că e a aplicației, fie a facturii din SPV.
    private func arataFisa(_ id: Int, _ z: Zi) {
        let d = drum, f = { d.fisa(id, z) }
        if d.foaie != nil { d.apoi(f) } else { d.dupaInchidere(f); inchide() }
    }
}

/// De unde vine documentul: camera, pozele sau fișierele telefonului.
private struct AlegeDocument: ViewModifier {
    @Binding var camera: Bool
    @Binding var galerie: Bool
    @Binding var fisier: Bool
    @Binding var aleasa: PhotosPickerItem?
    let gata: (Data) -> Void, eroare: (String) -> Void
    init(camera: Binding<Bool>, galerie: Binding<Bool>, fisier: Binding<Bool>, aleasa: Binding<PhotosPickerItem?>, gata: @escaping (Data) -> Void, _ eroare: @escaping (String) -> Void) {
        _camera = camera; _galerie = galerie; _fisier = fisier; _aleasa = aleasa; self.gata = gata; self.eroare = eroare
    }
    func body(content: Content) -> some View {
        content
            .fullScreenCover(isPresented: $camera) { Scaner { d in camera = false; if let d { gata(d) } }.ignoresSafeArea() }
            .photosPicker(isPresented: $galerie, selection: $aleasa, matching: .images)
            .onChange(of: aleasa) { _, p in
                guard let p else { return }
                aleasa = nil
                Task { if let d = try? await p.loadTransferable(type: Data.self), let j = Atasament.pregateste(d) { gata(j) } else { eroare("Poza nu a putut fi deschisă.") } }
            }
            .fileImporter(isPresented: $fisier, allowedContentTypes: [.pdf, .image]) { r in
                do { gata(try Atasament.dinFisier(r.get())) } catch { eroare(error.localizedDescription) }
            }
    }
}
/// O foaie desenată mic, ca semn că există un document.
struct FoaieMica: View {
    var culoare = Color.portocaliu
    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            RoundedRectangle(cornerRadius: 2).fill(Color.cerneala).frame(width: 28, height: 4)
            ForEach(0..<3, id: \.self) { i in RoundedRectangle(cornerRadius: 2).fill(Color(hex: "#c9d0ff")).frame(width: i == 2 ? 30 : 38, height: 3) }
            Spacer(minLength: 0)
            RoundedRectangle(cornerRadius: 2).fill(culoare).frame(width: 38, height: 6)
        }.padding(7).frame(width: 52, height: 64).background(.white, in: .rect(cornerRadius: 7)).accessibilityHidden(true)
    }
}
