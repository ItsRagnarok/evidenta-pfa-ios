import SwiftUI
import QuickLook
import EvidentaCore

/// Un termen, explicat: ce faci, unde, cu ce sume. Pașii se bifează pe rând.
struct GhidTermen: View {
    let termen: Termen
    @Environment(Depozit.self) private var depozit
    @State private var eroare: String?

    var body: some View {
        if let e = depozit.evidenta {
            let gata = e.esteGata(termen), z = termen.data.numar - depozit.azi.numar
            List {
                Group {
                    Section { Text(peScurt).foregroundStyle(Color.scris) }
                    PasiBifati(cheie: termen.cheie, pasi: GhidTermen.pasi(termen, e), eroare: $eroare)
                    sume(e)
                    if !linkuri.isEmpty { Section { ForEach(linkuri, id: \.0) { l in Link(destination: URL(string: l.1)!) { Rand(l.0, simbol: "arrow.up.right.square", sageata: true) } } } header: { Text("Unde") } }
                }.listRowBackground(Color.card)
                if let nota { Section { Avertisment(nota).listRowBackground(Color.clear) } }
            }
            .fondulListei()
            .navigationTitle(termen.fel.scurt).navigationSubtitle("Până pe \(termen.data.text), \(z < 0 ? "a trecut" : z == 0 ? "azi" : z == 1 ? "mai e o zi" : "mai sunt \(zile(z))")").navigationBarTitleDisplayMode(.inline)
            .baraJos { ButonPlin(gata ? "Nu e făcut încă" : "Am făcut tot", gata ? "arrow.uturn.backward" : "checkmark", fel: gata ? .contur : .plin) { bifeaza(!gata) } }
            .alertaEroare($eroare)
        }
    }
    private func bifeaza(_ g: Bool) { do { try depozit.modifica { $0.bifeaza(termen, gata: g) } } catch { eroare = error.localizedDescription } }

    private var anVenit: Int { termen.fel == .inventar ? termen.data.an : termen.data.an - 1 }

    private var peScurt: String {
        switch termen.fel {
        case .inventar: "Scrii ce are activitatea ta la 31 decembrie: bani, bunuri, facturi neîncasate și neplătite. Semnezi documentul și îl păstrezi. Nu se trimite la ANAF."
        case .evidentaFiscala: "Un tabel cu totalul veniturilor și al cheltuielilor pe an. Aplicația îl face singură. Îl păstrezi, nu se trimite la ANAF."
        case .d212: "Declari cât ai câștigat și plătești impozitul, CAS și CASS. Se depune gratuit, online, din contul tău SPV."
        case .d301: "În \(luna) ai cumpărat servicii de la firme din străinătate. TVA-ul românesc pentru ele îl plătești tu, la ANAF, chiar dacă nu ești plătitor de TVA."
        case .d390: "Raportezi firmele din UE de la care ai cumpărat servicii în \(luna). Nu plătești nimic pentru ea, merge împreună cu D301."
        case .d204: "Declari venitul întreprinderii familiale sau al asocierii și cum se împarte între membri."
        }
    }
    private var luna: String { let l = termen.lunaDeclarata; return "\(Zi.luni[l.luna - 1]) \(l.an)" }

    // MARK: Sume
    @ViewBuilder private func sume(_ e: Evidenta) -> some View {
        switch termen.fel {
        case .d212:
            if let t = e.taxe(an: anVenit) {
                Section("Sumele tale, estimate") {
                    RandSuma(titlu: "Sănătate (CASS)", suma: (t.cass + t.diferentaCASS).text)
                    RandSuma(titlu: "Pensie (CAS)", suma: t.cas.text)
                    RandSuma(titlu: "Impozit pe venit", suma: t.impozit.text)
                    RandSuma(titlu: "De plătit", suma: "\(t.total.text) lei", tare: true)
                    NavigationLink("Valorile pentru formular") { DeclaratieView(an: anVenit) }
                }
            }
        case .d301, .d390:
            let l = termen.lunaDeclarata, a = e.achizitiiExterne(an: l.an, luna: l.luna, doarUE: termen.fel == .d390)
            let baza = a.reduce(Bani.zero) { $0 + $1.suma }
            Section {
                ForEach(a) { o in RandSuma(titlu: o.explicatie, suma: o.suma.text, detaliu: "\(o.data.zi) \(o.data.lunaScurta), \(o.document)") }
                RandSuma(titlu: "Total cumpărat", suma: baza.text, tare: true)
                if termen.fel == .d301 { RandSuma(titlu: "TVA de plătit, \(Praguri.cotaTVA)%", suma: "\(baza.procent(Praguri.cotaTVA).rotunjitLaLeu.text) lei", tare: true) }
            } header: { Text(termen.fel == .d301 ? "Valorile pentru D301" : "Valorile pentru D390") } footer: { Text("Calculate din ce ai plătit. În declarație treci suma de pe factură, la cursul BNR din ziua facturii, aceeași în D301 și în D390.") }
        case .inventar:
            Section { NavigationLink { InventarView(an: anVenit) } label: { Rand("Completează și fă PDF-ul", simbol: "square.and.pencil") }.accessibilityIdentifier("Completează și fă PDF-ul") } footer: { Text("Durează câteva minute. Ai nevoie de extrasul de cont din 31 decembrie.") }
        case .evidentaFiscala:
            Section {
                ForEach(Array(e.randuriEvidentaFiscala(an: anVenit).enumerated()), id: \.offset) { _, r in RandSuma(titlu: r.text, suma: r.valoare.text, tare: r.total) }
                LinkExport("Fă PDF-ul", e, .evidentaFiscala(an: anVenit, azi: depozit.azi))
            } header: { Text("Registrul pe \(String(anVenit))") }
        case .d204:
            Section("Sumele tale") {
                RandSuma(titlu: "Venitul net al întreprinderii", suma: e.situatie(an: anVenit).venitNet.text)
                RandSuma(titlu: "Partea ta, \(e.cota)%", suma: e.venitNetPropriu(an: anVenit).text, tare: true)
            }
        }
    }

    // MARK: Pași
    static func pasi(_ termen: Termen, _ e: Evidenta) -> [String] {
        let anVenit = termen.fel == .inventar ? termen.data.an : termen.data.an - 1
        switch termen.fel {
        case .inventar: return [
            "Pe 31 decembrie sau imediat după, descarcă extrasul de cont al activității și notează soldul.",
            "Notează banii în numerar ai activității, dacă ai.",
            "Fă lista bunurilor cumpărate pe activitate și încă folosite, de exemplu imprimanta sau telefonul. Bunurile personale nu intră.",
            "Notează facturile emise și neîncasate, apoi pe cele primite și neplătite.",
            "Completează sumele mai jos și fă PDF-ul. Conține decizia, procesul-verbal și Registrul-inventar.",
            "Printează-l, semnează-l și păstrează-l cu extrasul de cont, cel puțin 5 ani."]
        case .evidentaFiscala: return [
            "Verifică în Registru că ai trecut toate încasările și plățile din \(anVenit).",
            "Fă PDF-ul de mai jos, înainte să depui Declarația unică.",
            "Compară totalurile cu Declarația unică. Trebuie să fie aceleași.",
            "Păstrează-l pe hârtie sau electronic. Îl arăți doar dacă ți-l cere ANAF."]
        case .d212:
            var p = [
                "Dacă nu ai cont SPV, fă-l pe CNP, pe anaf.ro, la Spațiul Privat Virtual. Nu îl lăsa pe ultima zi.",
                "Intră în SPV și alege „Depunere declarație unică și alte formulare SPV-PF”.",
                "Alege venituri din activități independente\(e.profil.regim == .real ? ", sistem real" : ", normă de venit") și copiază valorile din „Valorile pentru formular”.",
            ]
            if let r = ReguliFiscale.pentru(anVenit), e.salarii(an: anVenit) >= r.salarii(6) { p.append("La CASS, bifează că ai avut venituri din salarii de cel puțin 6 salarii minime. Altfel ți se cere și completarea până la minim.") }
            return p + [
                "Compară totalul calculat de formular cu cel din aplicație. Dacă diferă cu mai mult de câțiva lei, nu trimite până nu afli de ce.",
                "Trimite declarația, apoi descarcă recipisa din Mesaje. Declarația e depusă doar dacă recipisa nu are erori.",
                "Plătește suma până la termen, de exemplu pe ghiseul.ro, cu cardul, și păstrează dovada."]
        case .d301: return [
            "Ai nevoie de semnătură electronică înregistrată la ANAF. Dacă nu ai, o iei online de la un furnizor autorizat și o înregistrezi la ANAF, o singură dată.",
            "Pentru furnizori din UE îți trebuie codul special de TVA. Îl ceri prin formularul 700, art. 317. Nu te face plătitor de TVA. Pentru furnizori din afara UE folosești CUI-ul.",
            "Descarcă formularul 301 și deschide-l în Adobe Reader, pe calculator. În browser apare o pagină goală.",
            "Completează luna și, la secțiunea 4.1, fiecare factură: numărul, suma în valută, cursul și baza în lei. TVA iese \(Praguri.cotaTVA)%.",
            "Apasă pe validare, semnează PDF-ul și trimite-l prin SPV sau e-guvernare.ro.",
            "Descarcă recipisa și verifică să nu aibă erori.",
            "Plătește TVA în contul de TVA al administrației tale financiare, nu în contul unic. IBAN-ul e pe anaf.ro, la conturi de trezorerie."]
        case .d390: return [
            "Depune-o odată cu D301, pentru aceeași lună, pe codul special de TVA.",
            "Descarcă formularul 390 și deschide-l în Adobe Reader.",
            "Adaugă fiecare furnizor din UE: țara, codul lui de TVA de pe factură și suma în lei, la tipul „S”, servicii cumpărate.",
            "Validează, semnează și trimite-o prin SPV sau e-guvernare.ro. Păstrează recipisa."]
        case .d204: return [
            "O depune membrul desemnat, în numele întreprinderii familiale sau al asocierii.",
            "Trece venitul net pe an și partea fiecărui membru, după acordul de constituire sau contractul de asociere.",
            "Fiecare membru își declară apoi partea în Declarația unică.",
            "Pune procentul tău în Setări. Aplicația calculează apoi taxele doar pentru partea ta."]
        }
    }

    private var linkuri: [(String, String)] {
        let spv = ("Spațiul Privat Virtual (SPV)", "https://spv.anaf.ro")
        func f(_ n: String) -> (String, String) { ("Formularul \(n) la ANAF", "https://static.anaf.ro/static/10/Anaf/Declaratii_R/\(n).html") }
        return switch termen.fel {
        case .inventar, .evidentaFiscala: []
        case .d212: [spv, ("Plata pe ghiseul.ro", "https://www.ghiseul.ro")]
        case .d301: [f("301"), f("700"), spv]
        case .d390: [f("390"), spv]
        case .d204: [spv]
        }
    }
    private var nota: String? {
        switch termen.fel {
        case .d301, .d390: "Dacă furnizorul a pus deja TVA pe factură, obligația ta rămâne, după regula generală din ghidul ANAF. Trece-ți codul special în contul de client, ca următoarele facturi să vină fără TVA, și cere-i furnizorului să le corecteze pe cele vechi. Dacă nu acceptă, întreabă ANAF cum procedezi, înainte de termen."
        case .d212: "Sumele sunt estimări. Formularul pentru \(anVenit) se publică la începutul lui \(anVenit + 1) și poate arăta puțin diferit."
        default: nil
        }
    }
}

extension Termen.Fel {
    var scurt: String {
        switch self {
        case .d212: "Declarația unică"
        case .inventar: "Inventar"
        case .evidentaFiscala: "Evidență fiscală"
        case .d301: "D301"
        case .d390: "D390"
        case .d204: "D204"
        }
    }
}

/// Pașii unui termen, cu bifă la fiecare. Bifele stau în evidență, deci se văd și pe calculator.
struct PasiBifati: View {
    let cheie: String, pasi: [String]
    @Binding var eroare: String?
    @Environment(Depozit.self) private var depozit
    var body: some View {
        let e = depozit.evidenta, facuti = pasi.indices.filter { e?.pasGata("\(cheie)#\($0)") == true }.count
        Section {
            ForEach(Array(pasi.enumerated()), id: \.offset) { i, p in
                let k = "\(cheie)#\(i)", gata = e?.pasGata(k) == true
                Bifa(titlu: p, ales: gata) { bifeaza(k, !gata) }.accessibilityIdentifier("pas-\(i)")
            }
        } header: { CapSectiune("Bifezi pe rând") { Chip("\(facuti) din \(pasi.count)", .pal) } }
    }
    private func bifeaza(_ k: String, _ g: Bool) { do { try depozit.modifica { $0.bifeazaPas(k, gata: g) } } catch { eroare = error.localizedDescription } }
}

struct InventarView: View {
    let an: Int
    @Environment(Depozit.self) private var depozit
    @State private var ciorna: Inventar?
    @State private var banca = ""
    @State private var numerar = ""
    @State private var creante = ""
    @State private var datorii = ""
    @State private var pdf: URL?
    @State private var vede: URL?
    @State private var eroare: String?

    var body: some View {
        Form {
            if let b = Binding($ciorna), let e = depozit.evidenta {
                Group {
                    bani(e)
                    bunuri(b, e)
                    if let pdf { Section { Button { vede = pdf } label: { Rand("Vezi documentul", simbol: "doc.richtext", sageata: true) }; ShareLink(item: pdf) { Label("Trimite sau printează", systemImage: "square.and.arrow.up") } } }
                }.listRowBackground(Color.card)
            }
        }
        .fondulListei().scrollDismissesKeyboard(.interactively)
        .navigationTitle("Inventar \(String(an))").navigationSubtitle("Confirmi sumele, documentul se face singur").navigationBarTitleDisplayMode(.inline)
        .baraJos { ButonPlin("Salvează și fă PDF-ul", "doc.richtext") { salveaza() } }
        .quickLookPreview($vede).alertaEroare($eroare)
        .onAppear(perform: porneste)
    }
    private func bani(_ e: Evidenta) -> some View {
        let sold = e.soldDinRegistru(pana: Zi(an, 12, 31)), b = Bani(text: banca) ?? .zero, n = Bani(text: numerar) ?? .zero
        let seIntalnesc = b == sold.banca && n == sold.numerar, gol = banca.isEmpty && numerar.isEmpty
        return Section {
            Pereche { CampBani(titlu: "Bancă, lei", text: $banca); CampBani(titlu: "Numerar, lei", text: $numerar) }
            Pereche { CampBani(titlu: "De încasat, lei", text: $creante); CampBani(titlu: "De plătit, lei", text: $datorii) }
            if seIntalnesc { Label("Se potrivește cu registrul", systemImage: "checkmark.circle").font(.body.weight(.semibold)).foregroundStyle(Color.verde).listRowBackground(Color.verdePal) }
            else if !gol { Label("Nu se potrivește cu registrul: acolo ies \(sold.banca.text) lei în bancă și \(sold.numerar.text) lei numerar.", systemImage: "exclamationmark.triangle").font(.subheadline).foregroundStyle(Color.atentie).listRowBackground(Color.atentiePal) }
        } header: { Text("La 31 decembrie") } footer: { Text("Din registru ies \(sold.banca.text) lei în bancă și \(sold.numerar.text) lei numerar. Scrie suma din extras. Dacă diferă, lipsește o operațiune din registru, de exemplu o retragere personală. De încasat: facturi emise și neplătite de clienți. De plătit: primite și neachitate de tine.") }
    }
    private func cumparate(_ e: Evidenta) -> [MijlocFix] { e.mijloaceFixe.filter { m in m.pusInFunctiune.an <= an && m.operatiune.map { !e.registru.esteStornata($0) } ?? true } }
    private func bunuri(_ b: Binding<Inventar>, _ e: Evidenta) -> some View {
        Section {
            // Două bunuri de la același magazin au același nume, deci numărul de ordine le deosebește.
            ForEach(Array(cumparate(e).enumerated()), id: \.offset) { _, m in
                let trecute = min(m.luni, max(0, (an - m.pusInFunctiune.an) * 12 + 12 - m.pusInFunctiune.luna))
                Rand(m.denumire, "\(m.pusInFunctiune.scurt(depozit.azi)), \(trecute) din \(numarat(m.luni, "o lună", "luni"))", suma: m.valoare.text)
            }
            ForEach(b.bunuri) { x in BunCampuri(bun: x) }.onDelete { b.wrappedValue.bunuri.remove(atOffsets: $0) }
            Button("Adaugă un bun", systemImage: "plus") { b.wrappedValue.bunuri.append(.init(id: (b.wrappedValue.bunuri.map(\.id).max() ?? 0) + 1, nume: "", valoare: .zero)) }.fontWeight(.semibold)
        } header: { Text("Bunuri folosite în activitate") } footer: { Text("Cele de peste 5.000 lei, trecute la Echipament, apar singure.") }
    }
    private func porneste() {
        guard ciorna == nil, let i = depozit.evidenta?.inventar(an: an) else { return }
        func t(_ x: Bani) -> String { x > .zero ? x.text : "" }
        ciorna = i; banca = t(i.banca); numerar = t(i.numerar); creante = t(i.creante); datorii = t(i.datorii)
    }
    private func salveaza() {
        guard var i = ciorna else { return }
        pdf = nil
        guard [banca, numerar, creante, datorii].allSatisfy({ $0.isEmpty || Bani(text: $0) != nil }) else { eroare = "O sumă nu este scrisă corect."; return }
        i.banca = Bani(text: banca) ?? .zero; i.numerar = Bani(text: numerar) ?? .zero
        i.creante = Bani(text: creante) ?? .zero; i.datorii = Bani(text: datorii) ?? .zero
        do {
            try depozit.modifica { $0.puneInventar(i, an: an) }
            ciorna = i
            if let e = depozit.evidenta { pdf = DocumentPDF.inventar(e, an: an) }
            if pdf == nil { eroare = "Datele s-au salvat, dar PDF-ul nu a putut fi creat." }
        } catch { eroare = error.localizedDescription }
    }
}

private struct BunCampuri: View {
    @Binding var bun: Inventar.Bun
    @State private var valoare = ""
    var body: some View {
        Pereche {
            CampRand("Ce este", $bun.nume, indiciu: "imprimantă")
            CampBani(titlu: "Valoare, lei", text: $valoare)
        }
        .onAppear { if valoare.isEmpty, bun.valoare > .zero { valoare = bun.valoare.text } }
        .onChange(of: valoare) { bun.valoare = Bani(text: valoare) ?? .zero }
    }
}

/// Documentele care se semnează și se păstrează, în format A4.
enum DocumentPDF {
    static func inventar(_ e: Evidenta, an: Int) -> URL? {
        let r = e.randuriInventar(an: an), zi = "31.12.\(an)"
        return scrie("inventar-\(an)") { p in
            p.titlu("Decizie de inventariere", e.antet)
            p.text("Data: \(zi)")
            p.text("Subsemnatul/Subsemnata, titular al \(e.nume), decid inventarierea elementelor de natura activelor și datoriilor activității la data de \(zi), potrivit OMFP nr. 170/2015 și OMFP nr. 2.861/2009.")
            p.text("Inventarierea se face de către titular, prin numărare și prin verificarea extrasului de cont și a facturilor.")
            p.semnatura()
            p.titlu("Proces-verbal privind rezultatele inventarierii", e.antet)
            p.text("Inventarierea dispusă prin decizia din \(zi) a fost făcută de titular la data de \(zi).")
            p.text("Elementele constatate sunt cele din Registrul-inventar alăturat. Plusuri, minusuri sau bunuri depreciate: ______________________________")
            p.semnatura()
            p.paginaNoua()
            p.titlu("Registrul-inventar", "\(e.antet), la data de \(zi). Cod 14-1-2/b")
            p.tabel(["Nr. crt.", "Denumirea elementelor inventariate", "Valoarea de inventar (lei)"], r)
            p.semnatura()
        }
    }
    /// Registrul-jurnal de încasări și plăți (cod 14-1-1/b), pe o lună.
    static func registru(_ e: Evidenta, an: Int, luna: Int) -> URL? {
        let ops = e.registru.cronologic(an: an, luna: luna), t = e.registru.totaluri(an: an, luna: luna)
        guard !ops.isEmpty else { return nil }
        return scrie("registru-\(an)-\(luna < 10 ? "0" : "")\(luna)", lat: true) { p in
            p.titlu("Registrul-jurnal de încasări și plăți", "\(e.antet), \(Zi.luni[luna - 1]) \(an). Cod 14-1-1/b")
            var r = ops.enumerated().map { n, o in
                var s = ["", "", "", ""]
                s[(o.fel.esteIncasare ? 0 : 2) + (o.mod == .numerar ? 0 : 1)] = o.suma.text
                return (["\(n + 1)", o.data.iso, o.document, o.explicatie] + s, false)
            }
            r.append((["", "", "", "Total", t.incasari.numerar.text, t.incasari.banca.text, t.plati.numerar.text, t.plati.banca.text], true))
            p.tabel(["Nr. crt.", "Data", "Document", "Explicații", "Încasări numerar", "Încasări bancă", "Plăți numerar", "Plăți bancă"], latimi: [40, 68, 120, 0, 74, 74, 74, 74], r, sume: 4)
            p.semnatura()
        }
    }
    static func evidentaFiscala(_ e: Evidenta, an: Int, azi: Zi) -> URL? {
        scrie("evidenta-fiscala-\(an)") { p in
            p.titlu("Registrul de evidență fiscală", "\(e.antet), anul \(an)")
            p.text("Venituri din activități independente, \(e.profil.regim == .real ? "sistem real" : "normă de venit"). Sursa: \(e.nume).")
            p.tabel(["Nr. crt.", "Elemente de calcul pentru stabilirea venitului net anual/pierderii nete anuale", "Valoare (lei)"], e.randuriEvidentaFiscala(an: an))
            p.text("Întocmit la \(azi.text).")
            p.semnatura()
        }
    }

    private static func scrie(_ nume: String, lat: Bool = false, _ f: (Pagina) -> Void) -> URL? {
        let a4 = lat ? CGRect(x: 0, y: 0, width: 842, height: 595) : CGRect(x: 0, y: 0, width: 595, height: 842)
        let d = UIGraphicsPDFRenderer(bounds: a4).pdfData { c in f(Pagina(c, a4)) }
        return try? Temporare.scrie("\(nume).pdf", d)
    }

    private final class Pagina {
        private let c: UIGraphicsPDFRendererContext, a4: CGRect, margine: CGFloat = 50
        private var y: CGFloat = 50
        private var jos: CGFloat { a4.height - margine }
        private var latime: CGFloat { a4.width - 2 * margine }
        init(_ c: UIGraphicsPDFRendererContext, _ a4: CGRect) { self.c = c; self.a4 = a4; c.beginPage() }

        func paginaNoua() { c.beginPage(); y = margine }
        private func loc(_ h: CGFloat) { if y + h > jos { paginaNoua() } }
        private func atribute(_ m: CGFloat, _ g: UIFont.Weight, _ a: NSTextAlignment = .left) -> [NSAttributedString.Key: Any] {
            let p = NSMutableParagraphStyle(); p.alignment = a
            return [.font: UIFont.systemFont(ofSize: m, weight: g), .paragraphStyle: p, .foregroundColor: UIColor.black]
        }
        private func inaltime(_ s: String, _ w: CGFloat, _ a: [NSAttributedString.Key: Any]) -> CGFloat {
            ceil((s as NSString).boundingRect(with: CGSize(width: w, height: .greatestFiniteMagnitude), options: .usesLineFragmentOrigin, attributes: a, context: nil).height)
        }
        private func paragraf(_ s: String, _ a: [NSAttributedString.Key: Any], dupa: CGFloat) {
            let h = inaltime(s, latime, a); loc(h)
            (s as NSString).draw(with: CGRect(x: margine, y: y, width: latime, height: h), options: .usesLineFragmentOrigin, attributes: a, context: nil)
            y += h + dupa
        }
        func titlu(_ t: String, _ s: String) { loc(80); paragraf(t, atribute(18, .bold), dupa: 4); paragraf(s, atribute(11, .regular), dupa: 16) }
        func text(_ s: String) { paragraf(s, atribute(11, .regular), dupa: 10) }
        func semnatura() { y += 14; loc(40); text("Nume și semnătură titular: ______________________________"); y += 26 }

        func tabel(_ cap: [String], _ randuri: [RandDocument]) {
            tabel(cap, latimi: [45, 0, 120], randuri.enumerated().map { (["\($0 + 1)", $1.text, $1.valoare.text], $1.total) }, sume: 2)
        }
        /// O coloană cu lățimea 0 ia tot spațiul rămas. De la coloana `sume` încolo textul e aliniat la dreapta.
        func tabel(_ cap: [String], latimi: [CGFloat], _ randuri: [([String], Bool)], sume: Int) {
            let rest = latime - latimi.reduce(0, +), w = latimi.map { $0 == 0 ? rest : $0 }
            func rand(_ v: [String], _ g: UIFont.Weight) {
                let h = zip(v, w).map { inaltime($0, $1 - 12, atribute(10.5, g)) }.max()! + 12
                loc(h)
                var x = margine
                for (i, s) in v.enumerated() {
                    let q = CGRect(x: x, y: y, width: w[i], height: h)
                    UIColor.gray.setStroke(); let b = UIBezierPath(rect: q); b.lineWidth = 0.6; b.stroke()
                    (s as NSString).draw(with: q.insetBy(dx: 6, dy: 6), options: .usesLineFragmentOrigin, attributes: atribute(10.5, g, i >= sume ? .right : .left), context: nil)
                    x += w[i]
                }
                y += h
            }
            rand(cap, .semibold)
            for (r, tare) in randuri { rand(r, tare ? .bold : .regular) }
            y += 18
        }
    }
}
