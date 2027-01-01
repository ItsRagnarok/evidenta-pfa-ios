import SwiftUI
import EvidentaCore

// MARK: O întrebare înainte de salvare

/// O întrebare cu drumurile ei. Ce urmează pornește după ce fereastra s-a închis, ca următoarea întrebare să aibă loc.
struct Intrebare {
    struct Cale { let nume: String, fa: @MainActor () -> Void; init(_ nume: String, _ fa: @escaping @MainActor () -> Void) { self.nume = nume; self.fa = fa } }
    let titlu: String, text: String, cai: [Cale]
    var renunta = "Înapoi"
}
extension View {
    func intrebare(_ i: Binding<Intrebare?>) -> some View {
        background {
            Color.clear.alert(i.wrappedValue?.titlu ?? "", isPresented: Binding(get: { i.wrappedValue != nil }, set: { if !$0 { i.wrappedValue = nil } }), presenting: i.wrappedValue) { x in
                ForEach(Array(x.cai.enumerated()), id: \.offset) { _, c in Button(c.nume) { Task { try? await Task.sleep(for: .milliseconds(350)); c.fa() } } }
                Button(x.renunta, role: .cancel) {}
            } message: { Text($0.text) }
        }
    }
}

// MARK: Banii primiți pe o factură

/// Banii primiți pe o factură, așa cum i-a scris omul.
struct BaniPrimiti {
    /// Suma în moneda facturii și în lei.
    let suma: Bani, lei: Bani, zi: Zi, mod: Mod
    /// Cheia chitanței care se face odată cu încasarea.
    var chitanta: String?
    /// Încasarea din extras despre care a spus că e alta.
    var alta: Int?
    /// Luna e închisă, iar omul a spus să se deschidă din nou.
    var redeschide = false
}
/// Ce s-a întâmplat nu se mai repară din foaia încasării: se închide și se spune lângă factură.
struct LangaFactura: LocalizedError { let mesaj: String; init(_ m: String) { mesaj = m }; var errorDescription: String? { mesaj } }

extension Evidenta {
    /// Trecută dintr-o factură, deci omul știe că e o plată a ei: două rate egale nu sunt copii și nu se mai întreabă de ele.
    mutating func incasareDinFactura(_ document: String, _ client: String, _ p: BaniPrimiti) throws -> Int {
        if p.redeschide { redeschideLuna(an: p.zi.an, luna: p.zi.luna) }
        let id = try incasare(data: p.zi, document: document, explicatie: client.isEmpty ? "Client" : client, suma: p.lei, mod: p.mod)
        altaPlata(id); suntDoua(id); if let alta = p.alta { altaDecatInExtras(alta, id) }
        return id
    }
}

extension Depozit {
    /// Ce scriem în ziua `z` intră și într-o lună închisă, dar omul află întâi ce înseamnă. Luna se deschide odată cu salvarea, deci `f` primește `true`.
    func cuLuna(_ z: Zi, _ titlu: String, _ buton: String, intreaba: (Intrebare) -> Void, _ f: @escaping @MainActor (Bool) -> Void) {
        guard let e = evidenta, e.registru.esteInchisa(an: z.an, luna: z.luna) else { f(false); return }
        intreaba(Intrebare(titlu: titlu, text: e.atentieDeschidere(an: z.an, luna: z.luna, azi: azi) ?? "", cai: [.init(buton) { f(true) }], renunta: "Renunță"))
    }
    /// Banii unei facturi pot fi deja în registru, aduși din extras. Atunci încasarea de acolo ia numărul facturii, nu se pune încă una.
    func dinExtras(_ client: String, _ suma: Bani, _ emisa: Zi?, _ mod: Mod, intreaba: (Intrebare) -> Void, leaga: @escaping @MainActor (Operatiune) -> Void, trece: @escaping @MainActor (Int?) -> Void) {
        guard mod == .banca, let d = evidenta?.registru.incasareaFacturii(client: client, suma: suma, emisa: emisa) else { trece(nil); return }
        intreaba(Intrebare(titlu: d.titlu, text: d.text, cai: [.init(d.butonE) { leaga(d.operatiune) }, .init(d.butonAlta) { trece(d.operatiune.id) }]))
    }

    // MARK: Facturile făcute aici
    private struct DeIncasat: Encodable { let data: String, suma: Int64, tip: String, document: String }
    private struct DeChitanta: Encodable { let suma: Int64, emisa: String, cheie: String }
    private func cate(_ x: DetaliiFactura, _ z: Zi, _ s: Bani) -> Int { x.incasari.filter { $0.data == z.iso && $0.suma == s.valoare }.count }
    /// Serverul ia aceeași zi, sumă și document drept aceeași plată trimisă din nou. A doua rată egală are deci alt document.
    private func documentul(_ document: String, _ x: DetaliiFactura, _ z: Zi, _ s: Bani) -> String {
        let l = Set(x.incasari.filter { $0.data == z.iso && $0.suma == s.valoare }.map(\.document))
        var n = 1, d = document
        while l.contains(d) { n += 1; d = "\(document), plata \(n)" }
        return d
    }
    /// Încasarea e deja în registru; aici ajunge și pe factură, dacă ea nu le are deja pe toate cele la fel din registru.
    func treceAici(_ i: IncasareOblio) async throws {
        guard let id = proprii?.first(where: { $0.serie == i.serie && $0.numar == i.numar })?.id.dropFirst(3) else { throw EroareCont("Factura nu mai e în listă.") }
        let (f, x) = try await detalii(String(id))
        guard cate(x, i.data, i.suma) < max(1, evidenta?.registru.incasariLaFel(f.document, i.data, i.suma) ?? 0) else { return }
        let d = i.document.trimmingCharacters(in: .whitespaces)
        try await peFactura(f.id, i.data, i.suma, i.mod, documentul(d.isEmpty ? "Banca" : String(d.prefix(28)), x, i.data, i.suma))
    }
    private func peFactura(_ id: String, _ z: Zi, _ s: Bani, _ m: Mod, _ document: String) async throws {
        _ = try await cont.fisier("POST", "/facturi/\(id)/incasare", corp: DeIncasat(data: z.iso, suma: s.valoare, tip: m == .numerar ? "Alta incasare numerar" : "Ordin de plata", document: document))
    }
    private func detalii(_ id: String) async throws -> (DocumentFactura, DetaliiFactura) {
        let d = try await cont.fisier("GET", "/facturi/\(id)")
        do { return (try JSONDecoder().decode(DocumentFactura.self, from: d), try JSONDecoder().decode(DetaliiFactura.self, from: d)) } catch { throw EroareCont("Serverul a trimis un răspuns neașteptat. Încearcă mai târziu.") }
    }
    /// Lista de plăți de pe ecran poate fi veche: alt dispozitiv a trecut între timp aceeași plată.
    private func proaspata(_ f: DocumentFactura) async throws -> DetaliiFactura {
        let (n, x) = try await detalii(f.id)
        guard n.rest == f.rest, n.stare != "stornata" else { throw LangaFactura("Factura s-a schimbat între timp. Uită-te la plățile ei și încearcă din nou.") }
        return x
    }
    /// Întâi în registru, apoi pe factură. Dacă serverul refuză plata, încasarea iese din registru; dacă doar nu răspunde, se vede pe factură ce a ajuns.
    /// Invers, o lună închisă sau internetul picat ar lăsa factura plătită, iar venitul nicăieri.
    func incaseaza(_ f: DocumentFactura, _ p: BaniPrimiti) async throws {
        let x = try await proaspata(f), n = cate(x, p.zi, p.suma), document = documentul(f.document, x, p.zi, p.suma), pana = inchisePana(p.zi)
        // O încasare la fel, care nu a mai ajuns pe factură data trecută, e chiar aceasta: nu se pune încă una, iar la un refuz rămâne.
        let deja = (evidenta?.registru.incasariLaFel(f.document, p.zi, p.lei) ?? 0) > n
        let id = deja ? 0 : try modifica { try $0.incasareDinFactura(f.document, f.client, p) }
        func scoate() throws { if !deja { try modifica { try $0.sterge(id); if let pana { $0.inchideLuna(an: pana.an, luna: pana.luna) } } } }
        do {
            if let cheie = p.chitanta { _ = try await cont.fisier("POST", "/facturi/\(f.id)/chitanta", corp: DeChitanta(suma: p.suma.valoare, emisa: p.zi.iso, cheie: cheie)) }
            else { try await peFactura(f.id, p.zi, p.suma, p.mod, document) }
        } catch let e as RefuzServer where e.cod < 500 { if e.cod != 401 { try scoate() }; throw e }
        catch is CancellationError { throw CancellationError() }
        catch {
            try? await Task.sleep(for: .milliseconds(900))
            guard let (_, d) = try? await detalii(f.id) else { throw LangaFactura("Încasarea e în registru, dar internetul a căzut înainte să aflu dacă s-a trecut și pe factură. Deschide factura din nou când ai internet.") }
            if cate(d, p.zi, p.suma) <= n { try scoate(); throw error }
        }
    }
    /// Ultima lună închisă dintre cele care se deschid odată cu luna zilei `z`.
    private func inchisePana(_ z: Zi) -> Zi? {
        guard let r = evidenta?.registru else { return nil }
        var i = z.an * 12 + z.luna - 1, ultima: Zi?
        while r.esteInchisa(an: i / 12, luna: i % 12 + 1) { ultima = Zi(i / 12, i % 12 + 1, 1); i += 1 }
        return ultima
    }
    /// Încasarea adusă din extras ia numărul facturii.
    private func puneNumarul(_ document: String, la o: Operatiune, redeschide: Bool) throws {
        try modifica { if redeschide { $0.redeschideLuna(an: o.data.an, luna: o.data.luna) }; try $0.puneFactura(la: o.id, document: document, explicatie: o.explicatie) }
    }
    /// Banii au venit deja prin extras: încasarea de acolo ia numărul facturii, iar plata se trece pe factură.
    func leaga(_ o: Operatiune, de f: DocumentFactura, suma: Bani, redeschide: Bool) async throws {
        let x = try await proaspata(f)
        try puneNumarul(f.document, la: o, redeschide: redeschide)
        do { try await peFactura(f.id, o.data, suma, o.mod, documentul(f.document, x, o.data, suma)) }
        catch is CancellationError { throw CancellationError() }
        catch { throw LangaFactura("Încasarea din registru are acum numărul facturii, dar plata nu s-a trecut pe factură. \(error.mesajCont)") }
    }

    // MARK: Facturile din Oblio
    /// Câte încasări la fel, din aceeași zi, avea deja factura: a doua rată egală nu e o repetare.
    private func stiute(_ f: FacturaDeIncasat, _ z: Zi, _ s: Bani) -> Int { facturi?.first { $0.id == f.id }?.laFel(z, s) ?? 0 }
    /// Întoarce ce nu a mers pe factură; în registru încasarea e deja.
    func incaseaza(_ f: FacturaDeIncasat, _ p: BaniPrimiti) async throws -> String? {
        let n = stiute(f, p.zi, p.suma); _ = try modifica { try $0.incasareDinFactura(f.document, f.client, p) }
        return await marcheaza([IncasareOblio(serie: f.serie, numar: f.numar, data: p.zi, suma: p.suma, mod: p.mod, document: f.document)], stiute: n)
    }
    func leaga(_ o: Operatiune, de f: FacturaDeIncasat, redeschide: Bool) async throws -> String? {
        let n = stiute(f, o.data, o.suma); try puneNumarul(f.document, la: o, redeschide: redeschide)
        return await marcheaza([IncasareOblio(serie: f.serie, numar: f.numar, data: o.data, suma: o.suma, mod: o.mod, document: f.document)], stiute: n)
    }
}
