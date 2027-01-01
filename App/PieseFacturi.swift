import SwiftUI
import PDFKit
import EvidentaCore

func ziuaDin(_ iso: String?) -> String { iso.flatMap { Zi(iso: $0) }?.text ?? "" }
func pretScris(_ b: Int64) -> String { b == 0 ? "" : Bani(b).text }
func contine(_ s: String, _ c: String) -> Bool { c.isEmpty || simplu(s).contains(c) }

/// Ce au în comun ecranele de facturare: o cerere odată, eroarea arătată omului și mesajul de la sfârșit.
@MainActor @Observable final class Lucru {
    var merge = false
    var eroare: String?
    var mesaj: String?
    func fa(_ f: @escaping @MainActor () async throws -> Void) {
        guard !merge else { return }
        merge = true
        Task { do { try await f() } catch { if !(error is CancellationError) { eroare = error.mesajCont } }; merge = false }
    }
}
struct Mesaje: ViewModifier {
    @Bindable var l: Lucru
    /// Ecranul are deja „Renunță” sau „Gata” în locul săgeții.
    var faraInapoi = false
    func body(content: Content) -> some View {
        content
            .navigationBarBackButtonHidden(faraInapoi || l.merge).interactiveDismissDisabled(l.merge)
            .background { Color.clear.alerta("Nu a mers", $l.eroare) }
            .overlay(alignment: .bottom) {
                if let m = l.mesaj {
                    Text(m).font(.subheadline.weight(.semibold)).foregroundStyle(Color(.systemBackground)).padding(.horizontal, 18).padding(.vertical, 12).background(Color(.label), in: .rect(cornerRadius: 14)).padding(24)
                        .task(id: m) { AccessibilityNotification.Announcement(m).post(); try? await Task.sleep(for: .seconds(3.5)); if !Task.isCancelled { l.mesaj = nil } }
                }
            }
            .animation(.default, value: l.mesaj)
    }
}
extension Depozit {
    /// Facturile făcute aici, pagină cu pagină, cel mult ultima mie. `vine` primește ce s-a strâns după fiecare pagină. Întoarce `false` dacă au mai rămas.
    func toateFacturile(_ vine: ([DocumentFactura]) -> Void) async throws -> Bool {
        var f: [DocumentFactura] = [], d: String?
        repeat {
            let x: DocumentFactura.Lista = try await cont.api("GET", "/facturi?tip=factura" + (d.map { "&dupa=" + ($0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "") } ?? ""))
            f += x.facturi; d = x.facturi.isEmpty ? nil : x.dupa; vine(f)
        } while d != nil && f.count < 1_000
        return d == nil
    }
    /// Datele unei firme sau ale unei activități, de la ANAF.
    func laAnaf(_ cui: String) async throws -> ParteFactura { var c = cui.uppercased(); if c.hasPrefix("RO") { c.removeFirst(2) }; return try await cont.api("POST", "/facturare/cauta", corp: ["cui": c.trimmingCharacters(in: .whitespaces)]) }
}
/// Datele unei părți: aceleași câmpuri la furnizor și la client.
struct CampuriParte: View {
    enum Fel { case emitent, client, fara }
    @Binding var p: ParteFactura
    let f: Facturare, fel: Fel
    var body: some View {
        if fel == .emitent { CampRand("Numele de pe factură", $p.denumire) } else if fel == .client { CampRand("Nume", $p.nume) }
        CampRand("Strada și numărul", $p.adresa); CampRand(p.judet == "B" ? "Sectorul" : "Localitatea", $p.oras)
        if p.tara == "RO" { Picker("Județul", selection: $p.judet) { Text("Alege").tag(""); ForEach(f.judete.sorted { $0.value.localizedCompare($1.value) == .orderedAscending }, id: \.key) { j in Text(j.value).tag(j.key) } } }
        if fel != .emitent { Picker("Țara", selection: $p.tara) { ForEach(Facturare.tari) { t in Text(t.nume).tag(t.cheie) } }.onChange(of: p.tara) { if p.tara != "RO" { p.judet = "" } } }
        CampRand("Email", $p.email, .emailAddress); CampRand("Telefon", $p.telefon, .phonePad)
    }
}


/// Un fișier gata făcut, de trimis prin WhatsApp, email sau orice altă aplicație.
struct DeTrimis: Identifiable {
    let id = UUID()
    let adresa: URL
}
struct FoaieTrimitere: UIViewControllerRepresentable {
    let adresa: URL
    func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: [adresa], applicationActivities: nil) }
    func updateUIViewController(_ v: UIActivityViewController, context: Context) {}
}

/// PDF-ul adevărat, desenat pe loc. Nu prinde degetul, ca pagina de sub el să se poată derula; mărit se vede separat.
struct FoaiePDF: UIViewRepresentable {
    let date: Data
    func makeUIView(context: Context) -> PDFView {
        let v = PDFView(); v.autoScales = true; v.displayMode = .singlePageContinuous; v.backgroundColor = .clear; v.isUserInteractionEnabled = false; v.document = PDFDocument(data: date); return v
    }
    func updateUIView(_ v: PDFView, context: Context) {
        guard context.coordinator.date != date else { return }
        context.coordinator.date = date; v.document = PDFDocument(data: date); v.autoScales = true
    }
    func makeCoordinator() -> Tinut { Tinut(date) }
    @MainActor final class Tinut { var date: Data; init(_ d: Data) { date = d } }
}
/// Foaia, modelul și culoarea: la fel la o factură anume și în setări.
struct AlegeAspectul: View {
    let foaie: Data?, eroare: String?, modele: [NumeCheie], culori: [String]
    @Binding var model: String
    @Binding var culoare: String
    var body: some View {
        VStack(spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 10).fill(.white)
                if let foaie { FoaiePDF(date: foaie).clipShape(.rect(cornerRadius: 10)).accessibilityLabel("Factura, așa cum o vede clientul") } else if eroare == nil { ProgressView().tint(Color.cobalt) }
            }.aspectRatio(0.707, contentMode: .fit).shadow(color: .black.opacity(0.12), radius: 14, y: 6)
            if let eroare { Label(eroare, systemImage: "exclamationmark.triangle").font(.subheadline).foregroundStyle(Color.atentie).padding(14).frame(maxWidth: .infinity, alignment: .leading).background(Color.atentiePal, in: .rect(cornerRadius: 14)) }
            Filtre(toate: modele.map { (id: $0.cheie, nume: $0.nume) }, ales: $model)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 48), spacing: 8)], spacing: 8) { ForEach(culori, id: \.self) { c in bulina(c) } }
        }
    }
    private func bulina(_ c: String) -> some View {
        let aceasta = c == culoare
        return Button { culoare = c } label: { Circle().fill(Color(hex: c)).padding(5).overlay { Circle().strokeBorder(aceasta ? Color.scris : Color.linie, lineWidth: aceasta ? 3 : 1) }.frame(width: 46, height: 46) }
            .buttonStyle(.borderless).accessibilityLabel("Culoarea \(c)").accessibilityAddTraits(aceasta ? .isSelected : [])
    }
}
