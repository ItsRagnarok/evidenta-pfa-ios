import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import EvidentaCore

private struct ValutaCitita: Equatable { let suma: Bani, moneda: String }

struct AdaugaView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
    @Environment(Abonament.self) private var abonament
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
    /// Ce a completat aplicația singură, ca un document nou să nu șteargă ce ai scris tu.
    @State private var sumaAuto = ""
    @State private var documentAuto = ""
    @State private var explicatieAuto = ""
    @State private var confirmaStergere = false
    private let primit: Data?
    /// Factura din SPV din care se face plata; `primit` e PDF-ul ei.
    private let factura: FacturaPrimita?
    /// Operațiunea modificată; `nil` când se adaugă una nouă.
    private let veche: Operatiune?

    init(primit: Data? = nil, modifica veche: Operatiune? = nil) { self.primit = primit; self.veche = veche; factura = nil }
    init(factura: FacturaPrimita, pdf: Data, modifica veche: Operatiune?) { self.factura = factura; primit = pdf; self.veche = veche }
    @State private var aleasa: PhotosPickerItem?
    @State private var camera = false
    @State private var citeste = false
    @State private var citit = false
    @State private var eroare: String?

    private var bani: Bani { Bani(text: suma) ?? .zero }

    var body: some View {
        NavigationStack {
            Form {
                Picker("Tip", selection: $plata) { Text("Încasare").tag(false); Text("Plată").tag(true) }.pickerStyle(.segmented).listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                if plata {
                    Section {
                        if Scaner.disponibil { Button("Scanează bonul", systemImage: "camera.viewfinder") { camera = true } }
                        Button("Alege un document (PDF)", systemImage: "doc") { alegeFisier = true }
                        PhotosPicker(selection: $aleasa, matching: .images) { Label("Alege o poză", systemImage: "photo") }
                        if citeste { HStack { ProgressView(); Text("Citesc documentul…") } }
                        else if poza != nil { Label(citit ? "Document atașat. Verifică datele de mai jos." : abonament.acces ? "Document atașat. Nu am putut citi suma, scrie-o tu." : "Document atașat. Scrie datele de mai jos.", systemImage: "paperclip") }
                        if poza != nil && !abonament.acces { Button("Citește-l automat, cu ȚinCont Pro", systemImage: "wand.and.stars") { oferta = true } }
                        else if let veche, depozit.pozaBon(veche.id) != nil { Label("Are document atașat. Dacă alegi altul, îl înlocuiește.", systemImage: "paperclip") }
                    }
                }
                Section {
                    CampBani(titlu: "Suma, lei", text: $suma)
                    DatePicker("Data", selection: $data, in: ...depozit.azi.date, displayedComponents: .date)
                    TextField("Factură sau bon, număr", text: $document).accessibilityIdentifier("document")
                    TextField(plata ? "Furnizor" : "Client", text: $explicatie).accessibilityIdentifier("explicatie")
                    Picker("Plătit prin", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }
                } footer: {
                    VStack(alignment: .leading, spacing: 6) {
                        if factura != nil, veche == nil { Text("La Data pune ziua în care ai plătit factura.") }
                        if let cursInfo { Text(cursInfo).accessibilityIdentifier("curs") }
                        if dublura { Text("Ai deja în registru o operațiune cu numărul \(document).").foregroundStyle(.orange) }
                    }
                }
                if plata { deducere } else {
                    Section { Toggle("Este venit din activitate", isOn: $esteVenit) } footer: { Text("Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.") }
                }
                if veche != nil {
                    Section { Button("Șterge operațiunea", role: .destructive) { confirmaStergere = true } } footer: { Text("După ce închizi luna, corectezi doar prin stornare.") }
                }
            }
            .navigationTitle(veche != nil ? (plata ? "Modifică plata" : "Modifică încasarea") : plata ? "Plată nouă" : "Încasare nouă").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { inchide() } }
                ToolbarItem(placement: .confirmationAction) { Button("Salvează") { salveaza() }.disabled(bani <= .zero || document.isEmpty || explicatie.isEmpty || citeste) }
            }
            .fullScreenCover(isPresented: $camera) { Scaner { d in camera = false; if let d { proceseaza(d) } }.ignoresSafeArea() }
            .onChange(of: aleasa) { _, p in
                guard let p else { return }
                Task {
                    if let d = try? await p.loadTransferable(type: Data.self), let j = Atasament.pregateste(d) { proceseaza(j) }
                    else { eroare = "Poza nu a putut fi deschisă." }
                }
            }
            .fileImporter(isPresented: $alegeFisier, allowedContentTypes: [.pdf, .image]) { r in
                do { proceseaza(try Atasament.dinFisier(r.get())) } catch { eroare = error.localizedDescription }
            }
            .sheet(isPresented: $oferta) { OfertaView() }
            .onChange(of: abonament.acces) { _, a in if a, let poza { proceseaza(poza) } }
            .onChange(of: data) { if valuta != nil { Task { await converteste() } } }
            .confirmationDialog("Ștergi operațiunea?", isPresented: $confirmaStergere, titleVisibility: .visible) {
                Button("Șterge", role: .destructive) { sterge() }
            } message: { Text("Se șterge și documentul atașat. Nu se poate recupera.") }
            .alertaEroare($eroare)
        }
        .onAppear {
            guard !pornit else { return }
            pornit = true; data = depozit.azi.date
            if let veche { incarca(veche) }
            if let factura { dinFactura(factura); return }
            if veche != nil { return }
            var d = primit
            #if DEBUG
            d = d ?? FacturaDemo.ceruta
            #endif
            if let d { plata = true; proceseaza(d) }
        }
        .interactiveDismissDisabled(schimbat)
    }

    @ViewBuilder private var deducere: some View {
        Section {
            Picker("Categorie", selection: $categorie) { ForEach(Categorie.allCases, id: \.self) { Text($0.nume).tag($0) } }
            if categorie.cereProcent { Stepper("Pentru activitate: \(procent)%", value: $procent, in: 0...100, step: 5) }
            if categorie == .auto { Toggle("Doar pentru activitate, cu foi de parcurs", isOn: $autoExclusiv) }
            if categorie == .echipament && bani >= Praguri.mijlocFix { Stepper("Amortizare: \(luni) luni", value: $luni, in: 12...240, step: 12) }
            if bani > .zero, let d = dedus { RandSuma(titlu: "Se scad acum", suma: "\(d.text) lei", tare: true) }
        } footer: { Text(categorie.explicatie(suma: bani)) }
        Section {
            Picker("Furnizor din", selection: $origine) { Text("România").tag(Origine.romania); Text("UE").tag(Origine.ue); Text("Afara UE").tag(Origine.afaraUE) }
        } footer: {
            if origine != .romania { Text("Pentru servicii din străinătate depui D301\(origine == .ue ? " și D390, iar codul special de TVA îl ceri înainte de achiziție" : "") până pe 25 a lunii următoare.") }
        }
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

    /// Datele vin exact din e-Factura, deci documentul nu se mai citește.
    private func dinFactura(_ f: FacturaPrimita) {
        plata = true; poza = primit; citit = true; document = f.numar; documentAuto = f.numar; explicatie = f.nume; explicatieAuto = f.nume
        guard veche == nil else { return }
        if f.moneda == "RON" { suma = Bani(f.total).text; sumaAuto = suma } else { valuta = ValutaCitita(suma: Bani(f.total), moneda: f.moneda); Task { await converteste() } }
    }
    private func proceseaza(_ d: Data) {
        poza = d
        // Fără abonament documentul se atașează, dar datele le scrie utilizatorul.
        guard abonament.acces else { return }
        citeste = true
        Task {
            let b = await CititorBon.citeste(d)
            citeste = false; citit = b.total != nil
            if let f = b.furnizor, explicatie.isEmpty || explicatie == explicatieAuto { explicatie = f; explicatieAuto = f }
            if let n = b.numar, document.isEmpty || document == documentAuto { document = n; documentAuto = n }
            // La modificare păstrăm data și suma deja verificate.
            if veche == nil, let z = b.data, z <= depozit.azi { data = z.date }
            if let o = b.origine { origine = o; if categorie == .servicii { categorie = .software } }
            valuta = nil; cursInfo = nil
            guard let t = b.total else { return }
            if b.moneda == "RON" { if suma.isEmpty || suma == sumaAuto { suma = t.text; sumaAuto = t.text } }
            else { valuta = ValutaCitita(suma: t, moneda: b.moneda); await converteste() }
        }
    }

    private var schimbat: Bool {
        guard let veche else { return !suma.isEmpty || poza != nil }
        return poza != nil || bani != veche.suma || document != veche.document || explicatie != veche.explicatie || Zi(data) != veche.data
    }

    private func incarca(_ o: Operatiune) {
        plata = !o.fel.esteIncasare; suma = o.suma.text; data = o.data.date; mod = o.mod
        // Un document atașat acum poate corecta numărul și numele.
        document = o.document; documentAuto = o.document; explicatie = o.explicatie; explicatieAuto = o.explicatie
        esteVenit = o.fel != .incasareNeimpozabila; origine = o.origine
        guard plata else { return }
        categorie = o.categorie ?? .altele
        if case .cheltuiala(.parteActivitate(let p)) = o.fel { procent = p }
        autoExclusiv = categorie == .auto && o.fel == .cheltuiala(.integral)
        luni = depozit.evidenta?.mijloaceFixe.first { $0.operatiune == o.id }?.luni ?? 36
    }

    private func sterge() {
        guard let veche else { return }
        do { try depozit.sterge(veche.id); inchide() } catch { eroare = error.localizedDescription }
    }

    private var dublura: Bool {
        guard !document.isEmpty, let r = depozit.evidenta?.registru else { return false }
        return r.operatiuni.contains { $0.id != veche?.id && $0.document == document && $0.storneaza == nil && !r.esteStornata($0.id) }
    }

    /// Transformă suma din valută la cursul BNR din ziua plății. Nu atinge o sumă scrisă de tine.
    private func converteste() async {
        guard let v = valuta else { return }
        let z = Zi(data)
        let c = await ClientBNR.curs(v.moneda, la: z)
        guard valuta == v, Zi(data) == z else { return }
        guard let c else { cursInfo = "Factura este de \(v.suma.text) \(v.moneda). Nu am putut lua cursul BNR. Scrie suma în lei luată de bancă."; return }
        let lei = c.inLei(v.suma)
        if suma.isEmpty || suma == sumaAuto { suma = lei.text; sumaAuto = lei.text }
        cursInfo = "\(v.suma.text) \(v.moneda) × \(c.text), cursul \(c.oficial ? "BNR" : "BCE (aproximativ, BNR nu răspunde)") din \(c.data.zi) \(c.data.lunaScurta), înseamnă \(lei.text) lei. Dacă ai plătit cu un card în lei, scrie suma luată de bancă."
    }

    private func salveaza() {
        do {
            let z = Zi(data)
            let p = categorie.cereProcent ? procent : 100
            let id = try depozit.modifica { (e: inout Evidenta) throws -> Int in
                if let id = veche?.id {
                    if plata { try e.modificaPlata(id, data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, categorie: categorie, procent: p, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni) }
                    else { try e.modificaIncasare(id, data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, esteVenit: esteVenit) }
                    return id
                }
                return plata ? try e.plata(data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, categorie: categorie, procent: p, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni)
                      : try e.incasare(data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, esteVenit: esteVenit)
            }
            if plata, let poza {
                do { try depozit.salveazaPoza(poza, id: id) }
                catch { self.poza = nil; suma = ""; eroare = "Plata a fost salvată în registru, dar documentul nu. Păstrează originalul."; return }
            }
            if plata, let factura {
                struct Stare: Encodable { let stare = "folosita" }
                let c = depozit.cont; Task { let _: FacturaPrimita? = try? await c.api("POST", "/primite/\(factura.id)", corp: Stare()) }
            }
            inchide()
        } catch { eroare = error.localizedDescription }
    }
}
