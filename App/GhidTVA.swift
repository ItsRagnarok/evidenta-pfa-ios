import SwiftUI
import EvidentaCore

/// D301 și D390: cât plătești, ce scrii în formular și cum trimiți. Tot ce scrie aici vine din motor, ca pe Android și în browser.
struct GhidTVA: View {
    let termen: Termen, fisa: FisaTVA
    /// Plata deschisă din „Corectează plata”.
    @Binding var corecteaza: Operatiune?
    @Binding var eroare: String?
    @Environment(Depozit.self) private var depozit
    @State private var copiat: String?
    /// Ce e deschis. Stă aici, nu în rând, ca derularea să nu uite.
    @State private var deschise: Set<String> = []
    @ScaledMetric(relativeTo: .title) private var scara: CGFloat = 1

    var body: some View {
        Section { cartela }
        Group {
            Section(TexteTVA.ceScrii) { ForEach(fisa.randuri) { rand($0) } }
            PasiBifati(cheie: termen.cheie, pasi: fisa.pasi, titlu: "Cum depui", eroare: $eroare)
            Section {
                // Plata se face și de pe telefon, iar lista e o pagină obișnuită. Formularul ANAF nu merge aici, deci linkurile lui pleacă doar în text.
                if fisa.titluSuma != nil { Link(destination: URL(string: TexteTVA.coduriIBAN)!) { Rand("Coduri IBAN", "Contul de TVA al trezoreriei tale", simbol: "building.columns", sageata: true) }.accessibilityIdentifier("coduri-iban") }
                ShareLink(item: fisa.rezumat(adresa: CumFac.adresaFormular), subject: Text(fisa.subiect)) { Rand("Trimite-mi pe email", "Valorile, pașii și linkurile, pentru calculator", simbol: "paperplane", sageata: true) }.accessibilityIdentifier("trimite-email")
            }
            Section { ForEach(fisa.cartele) { pliata($0) } }
        }.listRowBackground(Color.card)
    }

    // MARK: Cât plătești
    private var cartela: some View {
        VStack(alignment: .leading, spacing: 3) {
            // După termen antetul nu mai încape în bara de sus.
            if termen.data < depozit.azi { Text(fisa.antet).font(.subheadline.weight(.semibold)).padding(.bottom, 5) }
            if let t = fisa.titluSuma { Text(t).font(.headline) }
            Text(fisa.suma).font(.system(size: 32 * min(scara, 1.3), weight: .heavy)).monospacedDigit().minimumScaleFactor(0.6)
            Text(fisa.termen).font(.body.weight(.semibold))
            Text(fisa.explicatie).font(.subheadline).padding(.top, 5)
            if let t = fisa.atentie { Text(t).font(.subheadline.weight(.semibold)) }
        }
        .foregroundStyle(Color.cerneala).frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 8).listRowBackground(Color.portocaliu)
        .accessibilityElement(children: .combine).accessibilityIdentifier("de-platit")
    }

    // MARK: Ce scrii în formular
    private func este(_ k: String) -> Binding<Bool> { Binding(get: { deschise.contains(k) }, set: { if $0 { deschise.insert(k) } else { deschise.remove(k) } }) }

    private func rand(_ r: RandFisa) -> some View {
        RandPliat(r.titlu, r.detaliu, suma: r.suma, sumaJos: !r.deAles.isEmpty && r.tvaInBaza == nil, id: r.cheie, deschis: este(r.cheie)) {
            if !r.deAles.isEmpty { alegere(r) }
            if let t = r.explicatie { Text(t).font(.subheadline).foregroundStyle(Color.stins) }
            ForEach(r.casute) { c in
                if c.seCopiaza { RandCopiat(c.nume, c.valoare, c.explicatie, cheie: "\(r.cheie)-\(c.nume)", $copiat) }
                else { RandSuma(titlu: c.nume, suma: c.valoare, detaliu: c.explicatie, stinsa: true) }
            }
            if let o = r.deCorectat.flatMap({ id in depozit.evidenta?.registru.operatiuni.first { $0.id == id } }) {
                Button("Corectează plata", systemImage: "pencil") { corecteaza = o }.fontWeight(.semibold).accessibilityIdentifier("corecteaza-plata")
            }
        }
    }
    /// Cât omul nu a ales, niciuna dintre variante nu e apăsată.
    private func alegere(_ r: RandFisa) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if r.tvaInBaza == nil { Text(TexteTVA.alege).font(.subheadline).foregroundStyle(Color.scris) }
            Picker("Suma din formular", selection: Binding<Bool?>(get: { r.tvaInBaza }, set: { if let x = $0 { alege(r, x) } })) {
                Text(TexteTVA.toataFactura).tag(Bool?.some(true)); Text(TexteTVA.faraTVA).tag(Bool?.some(false))
            }.pickerStyle(.segmented)
        }
    }
    private func alege(_ r: RandFisa, _ inBaza: Bool) {
        // Sumele se schimbă, deci ce era copiat nu mai e bun.
        copiat = nil
        do { try depozit.modifica { try $0.alegeTVA(r.deAles, inBaza: inBaza) } } catch { eroare = error.localizedDescription }
    }

    // MARK: Doar când e cazul tău
    private func pliata(_ c: CartelaPliata) -> some View {
        RandPliat(c.titlu, id: c.cheie, deschis: este(c.cheie)) {
            Text(c.text).foregroundStyle(Color.scris)
            ForEach(Array(c.pasi.enumerated()), id: \.offset) { i, p in Pas(nr: i + 1, titlu: p.titlu, detaliu: p.detaliu) }
            ForEach(c.mesaje) { m in
                let k = "\(c.cheie)-\(m.id)"
                Button { UIPasteboard.general.string = m.text; copiat = k } label: { Rand(m.buton, m.subButon, simbol: "doc.on.doc") { if copiat == k { Chip("Copiat", .bine) } } }.accessibilityIdentifier(m.buton)
            }
        }
    }
}
