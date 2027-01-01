import SwiftUI
import Charts
import EvidentaCore

/// Panoul și conturile clienților. Textele, cifrele și acțiunile vin de la server; registrul clienților nu se vede aici.
struct AdminView: View {
    /// Doar pentru administratorul care nu are evidența lui: pornește una.
    var incepe: (() -> Void)?
    @Environment(\.depozit) private var depozit
    @State private var cauta = ""
    @State private var stare = ""
    @State private var perioada = "30"
    @State private var laClienti = false
    @State private var exemplu = false
    @State private var date: Administrare?
    @State private var conturi: [Administrare.Client] = []
    @State private var lucreaza = false
    @State private var eroare: String?
    @State private var pierde = false

    private var toti: Int { date?.filtre.first?.n ?? 0 }
    var body: some View {
        List {
            if let date {
                if exemplu { anunt("Date de exemplu. Nu sunt clienții tăi.", "Arată datele mele") { exemplu = false } }
                else {
                    Picker("Ce vezi", selection: $laClienti) { Text("Panou").tag(false); Text("Clienți, \(toti)").tag(true) }
                        .pickerStyle(.segmented).listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
                }
                if laClienti, !exemplu { clienti(date).listRowBackground(Color.card) } else { panou(date) }
            } else if lucreaza { ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear) }
            if let incepe {
                Section { Button("Fac și evidența mea", systemImage: "square.and.pencil", action: incepe); Button("Ieși din cont", systemImage: "rectangle.portrait.and.arrow.right") { iesi() } }
                header: { Text("Contul tău") } footer: { Text("\(depozit.cont.stare?.email ?? ""). Contul de administrator nu plătește.") }.listRowBackground(Color.card)
            }
        }
        .fondulListei().listSectionSpacing(14)
        .navigationTitle("Administrare").navigationBarTitleDisplayMode(incepe == nil ? .inline : .large)
        .refreshable { await ia() }
        .task(id: [cauta, stare, perioada, exemplu ? "1" : ""]) {
            if date != nil { guard (try? await Task.sleep(for: .seconds(0.3))) != nil else { return } }
            await ia()
        }
        .alerta("Nu a mers", $eroare)
        .sheet(isPresented: $pierde) { IesireCuPierdere { Task { do { try await depozit.iesiDinCont() } catch { eroare = error.mesajCont } } } }
    }
    private func anunt(_ t: String, _ b: String, _ f: @escaping () -> Void) -> some View {
        Section { VStack(alignment: .leading, spacing: 10) {
            Text(t).fontWeight(.semibold).foregroundStyle(Color.cerneala)
            Button(b, action: f).buttonStyle(.borderedProminent).tint(Color.cobalt)
        }.padding(.vertical, 4).listRowBackground(Color.pal) }
    }
    @ViewBuilder private func panou(_ date: Administrare) -> some View {
        if toti == 0, !exemplu { anunt("Graficele se umplu de la primul client.", "Vezi cu date de exemplu") { exemplu = true } }
        Section {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible())], spacing: 10) {
                ForEach(Array(date.cifre.enumerated()), id: \.offset) { i, c in cifra(c, i == 0) }
            }.listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
        }
        if let p = date.perioade {
            Section { Picker("Perioada", selection: $perioada) { ForEach(p) { Text($0.nume).tag($0.cheie) } }.pickerStyle(.segmented).listRowInsets(EdgeInsets()).listRowBackground(Color.clear) }
        }
        ForEach(date.grafice ?? []) { g in Section { GraficView(g: g).padding(.vertical, 6) } }.listRowBackground(Color.card)
        if let l = date.intamplari, !l.isEmpty { intamplarile(l) }
    }
    private func cifra(_ c: Administrare.Cifra, _ tare: Bool) -> some View {
        let picate = c.nume.localizedCaseInsensitiveContains("picate") && c.valoare != "0"
        return VStack(alignment: .leading, spacing: 2) {
            Text(c.nume).font(.subheadline.weight(.bold)); Text(c.valoare).font(.title2.weight(.heavy)).monospacedDigit().minimumScaleFactor(0.7).lineLimit(1)
            if let d = c.detaliu { Text(d).font(.footnote) }
            Spacer(minLength: 0)
        }
        .foregroundStyle(tare ? .white : picate ? Color.cerneala : Color.scris).padding(16).frame(maxWidth: .infinity, minHeight: 104, alignment: .topLeading)
        .background(tare ? Color.cobalt : picate ? Color.portocaliu : Color.palid, in: .rect(cornerRadius: 20)).accessibilityElement(children: .combine)
    }
    private func intamplarile(_ l: [Administrare.Intamplare]) -> some View {
        Section("Ultimele întâmplări") {
            ForEach(Array(l.enumerated()), id: \.offset) { _, x in
                let eticheta = HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 2) { Text(x.nume).font(.body.weight(.semibold)).foregroundStyle(Color.scris); Text(x.cand).font(.subheadline).foregroundStyle(Color.stins) }
                    Spacer(minLength: 6); Chip(x.ce, x.fel == "v" ? .bine : x.fel == "a" ? .atentie : .pal)
                }.accessibilityElement(children: .combine)
                if let id = x.id { NavigationLink { ClientView(id: id, email: x.nume) { Task { await ia() } } } label: { eticheta } } else { eticheta }
            }
        }.listRowBackground(Color.card)
    }
    @ViewBuilder private func clienti(_ date: Administrare) -> some View {
        Section { Label { TextField("Caută după email", text: $cauta).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled() } icon: { Image(systemName: "magnifyingglass").foregroundStyle(Color.stins) } }
        Section { Filtre(toate: date.filtre.filter { $0.n > 0 || $0.cheie == stare || $0.cheie.isEmpty }.map { (id: $0.cheie, nume: $0.n > 0 ? "\($0.nume), \($0.n)" : $0.nume) }, ales: $stare).listRowBackground(Color.clear).listRowInsets(EdgeInsets()) }
        Section {
            if conturi.isEmpty { Text(cauta.isEmpty && stare.isEmpty ? "Aici apar clienții, pe măsură ce își fac cont." : "Niciun cont. Schimbă căutarea sau filtrul.").foregroundStyle(Color.stins) }
            ForEach(conturi) { c in
                NavigationLink { ClientView(id: c.id, email: c.email) { Task { await ia() } } } label: {
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) { Text(c.email).adresa().font(.body.weight(.semibold)).foregroundStyle(Color.scris); Text(c.detaliu).font(.subheadline).foregroundStyle(Color.stins) }
                        Spacer(minLength: 6); Chip(c.stareText, c.stare == "activ" ? .bine : c.stare == "picata" ? .urgent : ["proba", "gratuit"].contains(c.stare) ? .pal : .neutru)
                    }.accessibilityElement(children: .combine)
                }
            }
            if conturi.count < date.total { Button("Arată mai multe, \(conturi.count) din \(date.total)") { Task { await ia(maiMult: true) } }.disabled(lucreaza) }
        }
    }
    private func ia(maiMult: Bool = false) async {
        lucreaza = true; defer { lucreaza = false }
        do {
            let r = try await depozit.cont.administrare(cauta: cauta, stare: stare, de: maiMult ? conturi.count : 0, perioada: perioada, exemplu: exemplu)
            date = r; conturi = maiMult ? conturi + r.conturi : r.conturi
        } catch { if !Task.isCancelled { eroare = error.mesajCont } }
    }
    private func iesi() { Task { do { if try await depozit.pregatesteIesirea() { try await depozit.iesiDinCont() } else { pierde = true } } catch { eroare = error.mesajCont } } }
}

/// Un grafic cu coloane sau cu bare. Atingerea unei coloane îi arată suma sus, în locul totalului.
private struct GraficView: View {
    let g: Administrare.Grafic
    @State private var atins: Int?
    private let serie = Color.grafic, sina = Color.card2
    private var maxim: Double { g.puncte.map(\.valoare).max() ?? 0 }
    private var ales: Administrare.Grafic.Punct? { atins.flatMap { g.puncte.indices.contains($0) ? g.puncte[$0] : nil } }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(g.titlu).font(.headline.weight(.bold)).foregroundStyle(Color.scris)
            Text(ales?.text ?? g.total).font(.title2.weight(.heavy)).monospacedDigit()
            Text(ales?.nume ?? g.detaliu).font(.footnote).foregroundStyle(Color.stins)
            if g.tip == "bare" { bare } else { coloane }
            if let t = g.gol { Text(t).font(.footnote).foregroundStyle(Color.stins).padding(.top, 6) }
        }
    }
    /// Coloanele rămân subțiri și când sunt puține.
    private var jumatate: Double { g.puncte.count > 20 ? 0.4 : g.puncte.count > 10 ? 0.33 : 0.22 }
    private var bare: some View {
        VStack(spacing: 12) {
            ForEach(Array(g.puncte.enumerated()), id: \.offset) { _, p in
                VStack(spacing: 5) {
                    HStack { Text(p.nume); Spacer(); Text(p.text).fontWeight(.semibold).monospacedDigit() }.font(.subheadline)
                    GeometryReader { z in
                        ZStack(alignment: .leading) {
                            RoundedRectangle(cornerRadius: 4).fill(sina)
                            if maxim > 0, p.valoare > 0 { UnevenRoundedRectangle(bottomTrailingRadius: 4, topTrailingRadius: 4).fill(serie).frame(width: z.size.width * p.valoare / maxim) }
                        }
                    }.frame(height: 10)
                }.accessibilityElement(children: .combine)
            }
        }.padding(.top, 12)
    }
    private var coloane: some View {
        VStack(spacing: 4) {
            Text(g.gol == nil ? g.puncte.first { $0.valoare == maxim }?.text ?? "" : " ").font(.caption).foregroundStyle(Color.stins).frame(maxWidth: .infinity, alignment: .trailing)
            Chart {
                ForEach(Array(g.puncte.enumerated()), id: \.offset) { i, p in
                    RectangleMark(xStart: .value("De la", Double(i) - jumatate), xEnd: .value("Până la", Double(i) + jumatate), yStart: .value("Bază", 0.0), yEnd: .value(g.titlu, max(0, p.valoare)))
                        .foregroundStyle(serie.opacity(atins == nil || atins == i ? 1 : 0.45)).clipShape(UnevenRoundedRectangle(topLeadingRadius: 4, topTrailingRadius: 4))
                        .accessibilityLabel(p.nume).accessibilityValue(p.text)
                }
                RuleMark(y: .value("Bază", 0.0)).lineStyle(StrokeStyle(lineWidth: 1)).foregroundStyle(Color(.separator)).accessibilityHidden(true)
                RuleMark(y: .value("Vârf", maxim > 0 ? maxim : 1)).lineStyle(StrokeStyle(lineWidth: 1)).foregroundStyle(Color(.separator)).accessibilityHidden(true)
            }
            .chartXScale(domain: -0.5...(Double(g.puncte.count) - 0.5)).chartYScale(domain: 0...(maxim > 0 ? maxim : 1)).chartXAxis(.hidden).chartYAxis(.hidden)
            .chartOverlay { c in
                GeometryReader { z in
                    Rectangle().fill(.clear).contentShape(.rect).onTapGesture { l in
                        guard g.gol == nil, let f = c.plotFrame, let x = c.value(atX: l.x - z[f].minX, as: Double.self) else { return }
                        let i = min(max(Int(x.rounded()), 0), g.puncte.count - 1); atins = atins == i ? nil : i
                    }
                }
            }
            .frame(height: 130).accessibilityIdentifier("grafic-\(g.cheie)")
            HStack { if let a = g.puncte.first, let z = g.puncte.last { Text(a.nume); Spacer(); Text(g.puncte[g.puncte.count / 2].nume); Spacer(); Text(z.nume) } }.font(.caption).foregroundStyle(Color.stins).accessibilityHidden(true)
        }.padding(.top, 8)
    }
}

/// Contul unui client: abonamentul, plățile și ce poți face cu el.
struct ClientView: View {
    let id: String, email: String
    let schimbat: () -> Void
    @Environment(\.depozit) private var depozit
    @Environment(\.dismiss) private var inchide
    @State private var date: ContClient?
    @State private var actiune: ContClient.Actiune?
    @State private var lucreaza = false
    @State private var mesaj: String?
    @State private var eroare: String?
    @State private var zile = ""
    @State private var vedere: Vedere?
    private struct Vedere: Identifiable { let id = UUID(), stare: StareCont }

    var body: some View {
        List {
            Section { Text(email).font(.headline).textSelection(.enabled) }.listRowBackground(Color.card)
            if let date { Group { continut(date) }.listRowBackground(Color.card)
            } else if eroare == nil { ProgressView().frame(maxWidth: .infinity).listRowBackground(Color.clear) }
        }
        .fondulListei().navigationTitle("Client").navigationBarTitleDisplayMode(.inline)
        .task { await ia() }
        .fullScreenCover(item: $vedere) { v in Previzualizare(stare: v.stare) }
        .alert(actiune.map { "\($0.nume)?" } ?? "", isPresented: Binding(get: { actiune != nil }, set: { if !$0 { actiune = nil } }), presenting: actiune) { a in
            Button(a.nume, role: a.periculos ? .destructive : nil) { fa(a) }
            Button("Renunță", role: .cancel) {}
        } message: { Text($0.intrebare) }
        .alert(mesaj ?? "", isPresented: Binding(get: { mesaj != nil }, set: { if !$0 { mesaj = nil } })) { Button("OK", role: .cancel) { if date == nil { inchide() } } }
        .alerta("Nu a mers", $eroare)
    }
    @ViewBuilder private func continut(_ date: ContClient) -> some View {
        Section("Cont") { ForEach(date.randuri) { LabeledContent($0.nume, value: $0.valoare) } }
        if let z = date.zile { zileGratuite(z).disabled(lucreaza) }
        if let v = date.vedere {
            Section { Button { vedere = Vedere(stare: v) } label: { Rand("Vezi ca el", "Cu date de exemplu", simbol: "eye", sageata: true) }.buttonStyle(.plain).accessibilityIdentifier("Vezi ca el") } footer: { Text("Se deschide aplicația exact cum e la el acum, cu date de exemplu în loc de registrul lui.") }
        }
        let actiuni = date.actiuni.filter { date.zile == nil || !$0.cheie.hasPrefix("gratuit") }
        if !actiuni.isEmpty {
            Section { ForEach(actiuni) { a in Button { actiune = a } label: { Rand(a.nume, simbol: simbol(a.cheie), nuanta: .neutru, sageata: true, rosu: a.periculos) }.buttonStyle(.plain).accessibilityIdentifier(a.nume) } }
            header: { Text("Ce poți face") } footer: { Text("Registrul și documentele clientului nu se văd aici.") }
                .disabled(lucreaza)
        }
        Section {
            if date.plati.isEmpty { Text("Nicio plată încă").foregroundStyle(Color.stins) }
            ForEach(Array(date.plati.enumerated()), id: \.offset) { _, p in RandSuma(titlu: p.nume, suma: p.valoare, detaliu: p.detaliu) }
        } header: { Text("Plăți") } footer: { if let n = date.nota { Text(n) } }
    }
    private func zileGratuite(_ z: ContClient.Zile) -> some View {
        Section {
            HStack(spacing: 8) { ForEach([1, 2, 3, 7, 30], id: \.self) { n in
                let ales = zile == String(n)
                Button { zile = String(n) } label: { Text(String(n)).font(.body.weight(.bold)).frame(maxWidth: .infinity, minHeight: 44).foregroundStyle(ales ? Color.white : Color.scris).background(ales ? Color.cobalt : Color.card2, in: .rect(cornerRadius: 13)).contentShape(.rect) }
                    .buttonStyle(.borderless).accessibilityLabel(numarat(n, "O zi", "zile")).accessibilityAddTraits(ales ? .isSelected : [])
            } }
            LabeledContent("Câte zile, de acum") { TextField("0", text: $zile).keyboardType(.numberPad).multilineTextAlignment(.trailing).accessibilityIdentifier("zile-gratuite") }
            ButonPlin("Salvează zilele", "calendar.badge.checkmark") { if let n = Int(zile) { trimite("gratuit-\(n)") } }.disabled(!(Int(zile).map { (z.min...z.max).contains($0) } ?? false)).padding(.vertical, 4)
        } header: { Text("Zile gratuite, de acum") } footer: { Text(z.text) }
    }
    private func ia() async { do { let d = try await depozit.cont.client(id); date = d; zile = d.zile.map { "\($0.acum)" } ?? "" } catch { if !Task.isCancelled { eroare = error.mesajCont } } }
    private func fa(_ a: ContClient.Actiune) { trimite(a.cheie) }
    private func trimite(_ cheie: String) {
        lucreaza = true
        Task {
            defer { lucreaza = false }
            do {
                let m = try await depozit.cont.administreaza(id, cheie)
                // După ștergere nu mai e ce arăta: mesajul, apoi înapoi la listă.
                if cheie == "sterge" { date = nil } else { await ia() }
                mesaj = m; schimbat()
            } catch { eroare = error.mesajCont }
        }
    }
    private func simbol(_ c: String) -> String {
        switch c.split(separator: "-").first { case "gratuit": "gift"; case "opreste": "pause.circle"; case "reia": "arrow.clockwise"; case "inchide": "lock"; case "banii": "arrow.uturn.backward"; case "deconecteaza": "rectangle.portrait.and.arrow.right"; default: "trash" }
    }
}

/// Aplicația, așa cum o vede un client. Totul stă în memorie și dispare la ieșire.
struct Previzualizare: View {
    @State private var depozit: Depozit
    @State private var abonament = Abonament()
    @Environment(\.dismiss) private var inchide
    init(stare: StareCont) { _depozit = State(initialValue: .caClientul(stare)) }
    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Așa vede \(depozit.cont.stare?.email ?? "clientul"). Datele sunt de exemplu.").font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, alignment: .leading)
                Button { inchide() } label: { Text("Ieși").foregroundStyle(.white) }.buttonStyle(.borderedProminent).tint(Color(red: 0.14, green: 0.09, blue: 0)).accessibilityIdentifier("iesi-previzualizare")
            }
            .foregroundStyle(Color(red: 0.14, green: 0.09, blue: 0)).padding(.horizontal, 16).padding(.vertical, 6).background(Color(red: 1, green: 0.69, blue: 0.125).ignoresSafeArea(edges: .top))
            Group {
                if depozit.cont.stare?.abonare == .nou { CardIntai() } else if !depozit.cont.acces { ContInchis() } else { Principal() }
            }
            .frame(maxHeight: .infinity)
        }
        .environment(\.depozit, depozit).environment(\.abonament, abonament).onAppear { abonament.cont = depozit.cont }
    }
}
