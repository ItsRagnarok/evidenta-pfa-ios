import SwiftUI
import EvidentaCore

/// Verificarea registrului pe toți anii: ce nu se potrivește cu documentele și cum se repară. Textele și butoanele vin din motor.
struct VerificareView: View {
    /// O reparație care se face abia după ce omul a citit ce urmează.
    private struct DeConfirmat { let titlu: String, buton: String, text: String, sterge: Bool, fa: () -> Void }
    private enum Deschisa: Identifiable {
        case fisa(Int), modifica(Operatiune)
        var id: String { switch self { case .fisa(let i): "fisa-\(i)"; case .modifica(let o): "modifica-\(o.id)" } }
    }
    @Environment(\.depozit) private var depozit
    @State private var l = Lucru()
    /// 0 = toți anii.
    @State private var anul = 0
    @State private var deConfirmat: DeConfirmat?
    @State private var deschisa: Deschisa?
    /// Ghidul declarației. Nu e legat de problema din listă, care dispare când o bifezi acolo.
    @State private var termen: Termen?
    @State private var ghid = false
    @State private var aduce = false
    @State private var gata = false

    private struct AnCuProbleme: Identifiable { let an: Int, probleme: [Problema]; var id: Int { an } }

    var body: some View {
        let toate = depozit.probleme, ani = Array(Set(toate.map(\.an))).sorted(by: >), ales = ani.contains(anul) ? anul : 0
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                stare(toate.count)
                if ani.count > 1 { Filtre(toate: [(id: 0, nume: "Toți")] + ani.map { (id: $0, nume: String($0)) }, ales: Binding(get: { ales }, set: { anul = $0 })) }
                ForEach(ani.filter { ales == 0 || $0 == ales }.map { a in AnCuProbleme(an: a, probleme: toate.filter { $0.an == a }) }) { g in
                    Text(String(g.an)).font(.title3.weight(.heavy)).foregroundStyle(Color.scris).padding(.horizontal, 4).padding(.top, 6).accessibilityAddTraits(.isHeader)
                    ForEach(g.probleme) { cartela($0) }
                }
            }.padding(16)
        }
        .background(Color.fond)
        .navigationTitle("Verificare").navigationBarTitleDisplayMode(.inline)
        .modifier(Mesaje(l: l))
        .background { intrebarea }
        .sheet(item: $deschisa, onDismiss: { depozit.citesteInFundal() }) { d in
            switch d { case .fisa(let id): OperatiuneView(id: id); case .modifica(let o): AdaugaView(modifica: o) }
        }
        .navigationDestination(isPresented: $ghid) { if let termen { GhidTermen(termen: termen) } }
        .task { await citeste() }
    }

    /// Întâi ce e pe telefon, apoi documentele care mai sunt doar în cont. Fără internet rămâne ce s-a putut citi.
    private func citeste() async {
        let prima = !gata
        await depozit.citite.citeste(depozit, siNecitite: prima)
        if prima, depozit.cont.pornit, !depozit.cont.previzualizare, !Task.isCancelled {
            aduce = true; await depozit.cont.sincronizeaza(depozit); aduce = false
            await depozit.citite.citeste(depozit)
        }
        if !Task.isCancelled { gata = true }
    }

    // MARK: Sus
    @ViewBuilder private func stare(_ n: Int) -> some View {
        let c = depozit.citite
        Cartela {
            VStack(alignment: .leading, spacing: 12) {
                if c.lucreaza, c.total > 0 {
                    Text("Citesc documentele, \(String(min(c.facute + 1, c.total))) din \(String(c.total))").font(.headline.weight(.bold)).foregroundStyle(Color.scris)
                    Bara(parte: Double(c.facute) / Double(c.total))
                } else if !gata {
                    HStack(spacing: 12) { ProgressView(); Text(aduce ? "Aduc documentele din cont" : "Verific registrul").font(.headline.weight(.bold)).foregroundStyle(Color.scris) }
                } else {
                    HStack(spacing: 13) {
                        Patrat(simbol: n == 0 ? "checkmark" : "exclamationmark.triangle", nuanta: n == 0 ? .bine : .atentie)
                        Text(n == 0 ? "Nimic de corectat" : numarat(n, "Un lucru de văzut", "lucruri de văzut")).font(.title3.weight(.heavy)).foregroundStyle(Color.scris)
                    }
                    if c.necitite > 0 { Text(numarat(c.necitite, "Un document nu s-a putut citi", "documente nu s-au putut citi") + ".").font(.subheadline).foregroundStyle(Color.stins) }
                    if doarInCont > 0 { Text(numarat(doarInCont, "Un document e doar în cont și nu a ajuns", "documente sunt doar în cont și nu au ajuns") + " încă pe telefon.").font(.subheadline).foregroundStyle(Color.stins) }
                }
            }.padding(18)
        }.accessibilityElement(children: .combine).accessibilityIdentifier("stare-verificare")
    }
    private var doarInCont: Int { (depozit.evidenta?.registru.operatiuni ?? []).filter { !$0.fel.esteIncasare && depozit.stareDocument($0.id) == .inCont }.count }

    // MARK: O problemă
    private func cartela(_ p: Problema) -> some View {
        Cartela {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 5) {
                    Text(p.titlu).font(.headline.weight(.bold)).foregroundStyle(Color.scris).accessibilityAddTraits(.isHeader)
                    Text(p.text).font(.subheadline).foregroundStyle(Color.stins).fixedSize(horizontal: false, vertical: true)
                }
                ForEach(Array(p.butoane.enumerated()), id: \.offset) { i, b in ButonPlin(b.text, fel: i == 0 ? .plin : .contur, id: "\(p.cheie)#\(i)") { apasa(p, b) } }
            }.padding(18)
        }
    }

    // MARK: Reparațiile
    private func apasa(_ p: Problema, _ b: Problema.Buton) {
        let atentie = depozit.evidenta?.atentie(b.ce, azi: depozit.azi)
        switch b.ce {
        case .sterge(let id):
            guard let o = operatiunea(id) else { return }
            deConfirmat = DeConfirmat(titlu: "Ștergi operațiunea?", buton: "Șterge definitiv", text: [deSters(o), atentie].compactMap(\.self).joined(separator: "\n\n"), sterge: true) { repara(b.ce, "Am șters-o") }
        case .muta(_, let z):
            let fa = { repara(b.ce, "Am mutat-o pe \(z.text)") }
            if let atentie { deConfirmat = DeConfirmat(titlu: "Muți operațiunea?", buton: b.text, text: atentie, sterge: false, fa: fa) } else { fa() }
        case .deschide(let id): deschide(id, p.fel)
        case .depusa: repara(b.ce, "Am notat că ai depus-o")
        case .bine: repara(b.ce, "Nu te mai întreb")
        case .termen(let t): termen = t; ghid = true
        }
    }
    private func operatiunea(_ id: Int) -> Operatiune? { depozit.evidenta?.registru.operatiuni.first { $0.id == id } }
    private func deSters(_ o: Operatiune) -> String {
        let document = depozit.mostenitoarea(o.id).map { " Documentul ei trece la cea din \($0.data.text)." } ?? (depozit.stareDocument(o.id) == .lipsa ? "" : " Se șterge și documentul atașat.")
        return "\(o.explicatie), \(o.document), \(o.suma.text) lei, din \(o.data.text)." + document
    }
    /// Suma și ziua se schimbă în formular; restul se vede în fișă, unde se pune și documentul. Dacă luna e închisă, formularul are nevoie de ea deschisă.
    private func deschide(_ id: Int, _ fel: Problema.Fel) {
        guard let o = operatiunea(id) else { return }
        guard fel == .suma || fel == .ziuaNesigura else { deschisa = .fisa(id); return }
        guard depozit.evidenta?.registru.esteInchisa(an: o.data.an, luna: o.data.luna) == true else { deschisa = .modifica(o); return }
        deConfirmat = DeConfirmat(titlu: "Deschizi luna din nou?", buton: "Deschide luna", text: depozit.evidenta?.atentie(.muta(id, o.data), azi: depozit.azi) ?? "", sterge: false) {
            do { try depozit.modifica { $0.redeschideLuna(an: o.data.an, luna: o.data.luna) }; deschisa = .modifica(o) } catch { l.eroare = error.localizedDescription }
        }
    }
    private func repara(_ r: Reparatie, _ spus: String) { do { try depozit.repara(r); l.mesaj = spus } catch { l.eroare = error.localizedDescription } }

    private var intrebarea: some View {
        Color.clear.alert(deConfirmat?.titlu ?? "", isPresented: Binding(get: { deConfirmat != nil }, set: { if !$0 { deConfirmat = nil } }), presenting: deConfirmat) { d in
            Button(d.buton, role: d.sterge ? .destructive : nil) { d.fa() }
            Button("Renunță", role: .cancel) {}
        } message: { Text($0.text) }
    }
}

/// Rândul care duce la verificare, din Taxe.
struct RandVerificare: View {
    var linie = true
    @Environment(\.depozit) private var depozit
    var body: some View {
        let n = depozit.probleme.count
        NavigationLink { VerificareView() } label: { Rand("Verifică registrul", n == 0 ? "Plăți puse de două ori, zile și sume greșite" : numarat(n, "Un lucru de văzut", "lucruri de văzut"), simbol: "checklist", nuanta: n == 0 ? .pal : .urgent, sageata: true).randCartela(linie: linie) }.buttonStyle(.plain).accessibilityIdentifier("Verifică registrul")
    }
}
