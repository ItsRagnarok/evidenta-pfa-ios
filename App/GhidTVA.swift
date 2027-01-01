import SwiftUI
import EvidentaCore

/// D301 și D390: cât plătești, ce scrii în formular și cum trimiți. Atât.
struct GhidTVA: View {
    let termen: Termen, evidenta: Evidenta
    @Binding var eroare: String?
    @State private var copiat: String?
    /// Ce e deschis și facturile la care s-a ales suma fără TVA. Stau aici, nu în rând, ca derularea să nu le uite.
    @State private var deschise: Set<String> = []
    @State private var faraTVA: Set<String> = []
    @ScaledMetric(relativeTo: .title) private var scara: CGFloat = 1

    private var e301: Bool { termen.fel == .d301 }
    private var numar: String { e301 ? "301" : "390" }
    private var luna: String { let l = termen.lunaDeclarata; return "\(Zi.luni[l.luna - 1]) \(l.an)" }
    private var pana: String { "până pe \(termen.data.zi) \(termen.data.numeLuna)" }

    var body: some View {
        let l = termen.lunaDeclarata, d = evidenta.declaratiaTVA(an: l.an, luna: l.luna)
        Section { cartela(d) }
        Group {
            Section {
                if e301 { ForEach(d.randuri) { factura($0) } } else { ForEach(FurnizorUE.din(d)) { furnizor($0) } }
            } header: { Text("Ce scrii în formular") } footer: {
                if !e301 { Text("Aceeași bază ca în D301.") } else if !d.randuriUE.isEmpty { Text("Din UE: aceleași valori în ambele secțiuni. Plătești o singură dată.") }
            }
            PasiBifati(cheie: termen.cheie, pasi: GhidTermen.pasi(termen, evidenta), titlu: "Cum depui", eroare: $eroare)
            Section {
                ShareLink(item: rezumat(d), subject: Text("D\(numar) pentru \(luna)")) { Rand("Trimite-mi valorile", "Pe email, ca să continui pe calculator", simbol: "paperplane", sageata: true) }.accessibilityIdentifier("trimite-valorile")
                formular(numar)
            }
            if !d.randuriUE.isEmpty { codSpecial }
            if e301, d.areTVA { areTVA(d, l.an, l.luna) }
        }.listRowBackground(Color.card)
    }

    // MARK: Cât plătești
    private func cartela(_ d: DeclaratieTVA) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            if e301 { Text("De plătit").font(.headline) }
            Text(e301 ? d.textSuma : "Nu plătești nimic").font(.system(size: 32 * min(scara, 1.3), weight: .heavy)).monospacedDigit().minimumScaleFactor(0.6)
            Text(e301 ? pana : "O depui \(pana)").font(.body.weight(.semibold))
            Text(e301 ? "TVA pentru ce ai cumpărat din străinătate." : "Spui ANAF de la ce firme din UE ai cumpărat.").font(.subheadline).padding(.top, 5)
            if e301, d.areTVA { Text("Ai deja TVA pe factură. Întreabă ANAF care sumă e bună.").font(.subheadline.weight(.semibold)) }
        }
        .foregroundStyle(Color.cerneala).frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 8).listRowBackground(Color.portocaliu)
        .accessibilityElement(children: .combine).accessibilityIdentifier("de-platit")
    }

    // MARK: Ce scrii în formular
    private func este(_ s: Binding<Set<String>>, _ k: String) -> Binding<Bool> { Binding(get: { s.wrappedValue.contains(k) }, set: { if $0 { s.wrappedValue.insert(k) } else { s.wrappedValue.remove(k) } }) }

    private func factura(_ r: RandTVA) -> some View {
        let k = "factura-\(r.id)"
        return RandPliat(r.furnizor, "Secțiunea \(r.sectiuni), din \(r.data.zi) \(r.data.lunaScurta)", suma: "\(r.suma.text) \(r.moneda == "RON" ? "lei" : r.moneda)", id: k, deschis: este($deschise, k)) {
            if r.faraTVA != nil { alegere(k) }
            ForEach(r.casute(faraTVAulFurnizorului: faraTVA.contains(k)), id: \.nume) { c in RandCopiat(c.nume, c.valoare, cheie: "\(k)-\(c.nume)", $copiat) }
        }
    }
    /// În D390 un furnizor apare o singură dată pe lună, cu tot ce ai cumpărat de la el.
    private func furnizor(_ f: FurnizorUE) -> some View {
        let k = "furnizor-\(f.nume)"
        return RandPliat(f.nume, numarat(f.facturi, "O factură", "facturi"), suma: "\(f.baza.lei) lei", id: k, deschis: este($deschise, k)) {
            if f.fara != f.baza { alegere(k) }
            RandSuma(titlu: "Tip operațiune", suma: "S").foregroundStyle(Color.scris)
            RandSuma(titlu: "Țara și codul lui de TVA", suma: "de pe factură").foregroundStyle(Color.scris)
            RandCopiat("Bază de impozitare", f.text(faraTVA.contains(k)), cheie: "\(k)-baza", $copiat)
        }
    }
    private func alegere(_ k: String) -> some View {
        Picker("Suma", selection: este($faraTVA, k)) { Text("Cu TVA-ul lui").tag(false); Text("Fără TVA-ul lui").tag(true) }.pickerStyle(.segmented)
    }
    private func formular(_ n: String) -> some View {
        Link(destination: URL(string: CumFac.adresaFormular(n))!) { Rand("Formularul \(n)", "De la ANAF, se deschide pe calculator", simbol: "arrow.up.right.square", sageata: true) }.accessibilityIdentifier("formular-\(n)")
    }

    // MARK: Codul special de TVA
    private var codSpecial: some View {
        Section {
            RandPliat("Nu ai cod special de TVA?", "Îți trebuie când cumperi din UE", id: "cod-special", deschis: este($deschise, "cod-special")) {
                ForEach(Array(pasiCod.enumerated()), id: \.offset) { i, p in Pas(nr: i + 1, titlu: p) }
                formular("700")
            }
        }
    }
    private var pasiCod: [String] {
        let registru = [.pfa, .ii, .if].contains(evidenta.profil.forma)
        return ["Îl ceri prin formularul 700, pe calculator. Nu te face plătitor de TVA.",
                "Alege „Declarație de mențiuni”. La declarația depusă inițial alege \(registru ? "070" : "formularul cu care te-ai înregistrat la ANAF").",
                "La Secțiunea B, Subsecțiunea VI, alege punctul 1 litera a, apoi căsuța 3 de la rândul 1.23.1. Codul îl lași gol.",
                "Nu completa Subsecțiunea I. Semnează și trimite pe e-guvernare.ro. Codul e valabil din ziua cererii."]
    }

    // MARK: Factura cu TVA
    private func areTVA(_ d: DeclaratieTVA, _ an: Int, _ luna: Int) -> some View {
        let cu = d.randuri.filter { $0.faraTVA != nil }
        return Section {
            RandPliat("Factura are deja TVA", "Ce întrebi și ce îi scrii furnizorului", id: "are-tva", deschis: este($deschise, "are-tva")) {
                Text("Legea spune suma fără TVA-ul furnizorului. Un ghid ANAF spune cu el. De aceea vezi două sume.").foregroundStyle(Color.scris)
                mesaj("Copiază întrebarea pentru ANAF", "O trimiți din contul tău SPV", "anaf", evidenta.intrebareANAF(an: an, luna: luna))
                ForEach(cu) { r in
                    mesaj("Copiază mesajul pentru \(cu.count == 1 ? "furnizor" : "\(r.furnizor), \(r.document)")", r.dinUE ? "În engleză. Scrie în el codul tău special." : "În engleză, gata de trimis", "furnizor-\(r.id)", evidenta.mesajFurnizor(r))
                }
            }
        }
    }
    @ViewBuilder private func mesaj(_ titlu: String, _ detaliu: String, _ k: String, _ text: String?) -> some View {
        if let text {
            Button { UIPasteboard.general.string = text; copiat = "mesaj-\(k)" } label: { Rand(titlu, detaliu, simbol: "doc.on.doc") { if copiat == "mesaj-\(k)" { Chip("Copiat", .bine) } } }.accessibilityIdentifier("mesaj-\(k)")
        }
    }

    // MARK: Pentru calculator
    /// Tot ce îi trebuie omului când trece pe calculator, ca text simplu.
    private func rezumat(_ d: DeclaratieTVA) -> String {
        var t = ["D\(numar) pentru \(luna)", e301 ? "De plătit: \(d.textSuma), \(pana)" : "Nu plătești nimic. O depui \(pana)."]
        if e301 {
            for r in d.randuri {
                t += ["", "\(r.furnizor), secțiunea \(r.sectiuni)"] + r.casute().map { "\($0.nume): \($0.valoare)" }
                if r.faraTVA != nil { let c = r.casute(faraTVAulFurnizorului: true); t.append("Fără TVA-ul furnizorului: \([2, 5, 6].map { "\(c[$0].nume) \(c[$0].valoare)" }.joined(separator: "; "))") }
            }
        } else {
            for f in FurnizorUE.din(d) { t += ["", f.nume, "Tip operațiune: S", "Țara și codul lui de TVA: de pe factură", "Bază de impozitare: \(f.text(false))"] + (f.fara != f.baza ? ["Fără TVA-ul furnizorului: \(f.text(true))"] : []) }
        }
        t += ["", "Cum depui"] + GhidTermen.pasi(termen, evidenta).enumerated().map { "\($0 + 1). \($1)" }
        return (t + ["", "Formularul \(numar): \(CumFac.adresaFormular(numar))", "Trimiterea: https://www.e-guvernare.ro"]).joined(separator: "\n")
    }
}

/// Ce ai cumpărat într-o lună de la un furnizor din UE, pentru D390.
private struct FurnizorUE: Identifiable {
    let nume: String
    var facturi = 0, baza = Bani.zero, fara = Bani.zero
    var id: String { nume }
    func text(_ faraTVA: Bool) -> String { String((faraTVA ? fara : baza).valoare / 100) }
    static func din(_ d: DeclaratieTVA) -> [FurnizorUE] {
        var l: [FurnizorUE] = []
        for r in d.randuriUE {
            let i = l.firstIndex { $0.nume == r.furnizor } ?? { l.append(FurnizorUE(nume: r.furnizor)); return l.count - 1 }()
            l[i].facturi += 1; l[i].baza += r.baza; l[i].fara += r.faraTVA?.baza ?? r.baza
        }
        return l
    }
}
