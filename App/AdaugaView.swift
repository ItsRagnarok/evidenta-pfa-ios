import SwiftUI
import PhotosUI
import EvidentaCore

struct AdaugaView: View {
    @Environment(Depozit.self) private var depozit
    @Environment(\.dismiss) private var inchide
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
                        PhotosPicker(selection: $aleasa, matching: .images) { Label("Alege o poză", systemImage: "photo") }
                        if citeste { HStack { ProgressView(); Text("Citesc bonul…") } }
                        else if poza != nil { Label(citit ? "Bon atașat. Verifică datele de mai jos." : "Bon atașat. Nu am putut citi datele, scrie-le tu.", systemImage: "paperclip") }
                    }
                }
                Section {
                    CampBani(titlu: "Suma, lei", text: $suma)
                    DatePicker("Data", selection: $data, in: ...depozit.azi.date, displayedComponents: .date)
                    TextField("Factură sau bon, număr", text: $document).accessibilityIdentifier("document")
                    TextField(plata ? "Furnizor" : "Client", text: $explicatie).accessibilityIdentifier("explicatie")
                    Picker("Plătit prin", selection: $mod) { Text("Bancă").tag(Mod.banca); Text("Numerar").tag(Mod.numerar) }
                }
                if plata { deducere } else {
                    Section { Toggle("Este venit din activitate", isOn: $esteVenit) } footer: { Text("Oprește pentru bani puși de tine sau împrumuturi. Intră în registru, dar nu se impozitează.") }
                }
            }
            .navigationTitle(plata ? "Plată nouă" : "Încasare nouă").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Renunță", role: .cancel) { inchide() } }
                ToolbarItem(placement: .confirmationAction) { Button("Salvează") { salveaza() }.disabled(bani <= .zero || document.isEmpty || explicatie.isEmpty || citeste) }
            }
            .fullScreenCover(isPresented: $camera) { Scaner { d in camera = false; if let d { proceseaza(d) } }.ignoresSafeArea() }
            .onChange(of: aleasa) { _, p in
                guard let p else { return }
                Task {
                    if let d = try? await p.loadTransferable(type: Data.self), let j = UIImage(data: d)?.jpegData(compressionQuality: 0.8) { proceseaza(j) }
                    else { eroare = "Poza nu a putut fi deschisă." }
                }
            }
            .alertaEroare($eroare)
        }
        .onAppear { data = depozit.azi.date }
        .interactiveDismissDisabled(!suma.isEmpty || poza != nil)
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

    private func proceseaza(_ d: Data) {
        poza = d; citeste = true
        Task {
            let b = await CititorBon.citeste(d)
            citeste = false; citit = b.total != nil
            if let t = b.total, suma.isEmpty { suma = t.text }
            if let f = b.furnizor, explicatie.isEmpty { explicatie = f }
            if let z = b.data, z <= depozit.azi { data = z.date }
        }
    }

    private func salveaza() {
        do {
            let z = Zi(data)
            let id = try depozit.modifica { e in
                plata ? try e.plata(data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, categorie: categorie, procent: categorie.cereProcent ? procent : 100, autoExclusiv: autoExclusiv, origine: origine, luniAmortizare: luni)
                      : try e.incasare(data: z, document: document, explicatie: explicatie, suma: bani, mod: mod, esteVenit: esteVenit)
            }
            if plata, let poza {
                do { try depozit.salveazaPoza(poza, id: id) }
                catch { self.poza = nil; suma = ""; eroare = "Plata a fost salvată în registru, dar poza bonului nu. Păstrează bonul pe hârtie."; return }
            }
            inchide()
        } catch { eroare = error.localizedDescription }
    }
}
