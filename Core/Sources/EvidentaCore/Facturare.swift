import Foundation

// Facturarea din ȚinCont: ce trimite și ce primește serverul. Aceleași nume și aceleași reguli ca în Facturare.kt.
// Sumele sunt în bani, cantitățile în miimi. Numerele, PDF-ul și fișierul e-Factura le face serverul.

/// Furnizorul (denumire) sau clientul (nume) de pe factură.
public struct ParteFactura: Codable, Equatable, Sendable {
    public var denumire = "", nume = "", cui = "", regCom = "", adresa = "", oras = "", judet = "", tara = "RO", email = "", telefon = "", iban = "", banca = ""
    public var id: String?, atentie: String?
    public init() {}
    /// Ce lipsește din adresă ca factura să poată merge în e-Factura; nil dacă e completă sau clientul e din afara țării.
    public var lipsaAdresei: String? {
        if tara != "RO" { return nil }
        if adresa.gol || oras.gol || !Self.judete.contains(judet) { return "Scrie adresa clientului: strada, localitatea și județul. O cere e-Factura." }
        return judet == "B" && !areSector ? "Scrie sectorul clientului, la localitate. De exemplu: Sector 3." : nil
    }
    private static let judete = Set("AB AR AG BC BH BN BT BV BR B BZ CS CL CJ CT CV DB DJ GL GR GJ HR HD IL IS IF MM MH MS NT OT PH SM SJ SB SV TR TM TL VS VL VN".split(separator: " ").map(String.init))
    /// O cifră de la 1 la 6, singură, la localitate, sau „sector N” în adresă. La fel citește și serverul.
    private var areSector: Bool {
        let o = Array(oras)
        if o.indices.contains(where: { i in ("1"..."6").contains(o[i]) && !(i > 0 && o[i - 1].isNumber) && !(i + 1 < o.count && o[i + 1].isNumber) }) { return true }
        return adresa.range(of: #"sector(ul)?\s*[1-6](\D|$)"#, options: [.regularExpression, .caseInsensitive]) != nil
    }
    /// Un județ pe care nu îl cunoaștem se alege din nou din listă.
    public var cuJudetBun: ParteFactura { guard tara == "RO", !Self.judete.contains(judet) else { return self }; var p = self; p.judet = ""; return p }
    public init(nume: String, cui: String = "", oras: String = "") { self.nume = nume; self.cui = cui; self.oras = oras }
    enum Chei: String, CodingKey { case denumire, nume, cui, regCom, adresa, oras, judet, tara, email, telefon, iban, banca, id, atentie }
    public init(from d: any Decoder) throws {
        let c = try d.container(keyedBy: Chei.self); func t(_ k: Chei) throws -> String { try c.decodeIfPresent(String.self, forKey: k) ?? "" }
        denumire = try t(.denumire); nume = try t(.nume); cui = try t(.cui); regCom = try t(.regCom); adresa = try t(.adresa); oras = try t(.oras); judet = try t(.judet); email = try t(.email); telefon = try t(.telefon); iban = try t(.iban); banca = try t(.banca)
        let r = try t(.tara); tara = r.isEmpty ? "RO" : r; id = try c.decodeIfPresent(String.self, forKey: .id); atentie = try c.decodeIfPresent(String.self, forKey: .atentie)
    }
    public func encode(to e: any Encoder) throws {
        var c = e.container(keyedBy: Chei.self)
        for (k, v) in [(Chei.denumire, denumire), (.nume, nume), (.cui, cui), (.regCom, regCom), (.adresa, adresa), (.oras, oras), (.judet, judet), (.tara, tara), (.email, email), (.telefon, telefon), (.iban, iban), (.banca, banca)] { try c.encode(v, forKey: k) }
        try c.encodeIfPresent(id, forKey: .id)
    }
    public var detaliu: String { [cui.isEmpty ? "" : "CUI \(cui)", oras].filter { !$0.isEmpty }.joined(separator: ", ") }
}
public struct SerieFacturare: Codable, Equatable, Sendable, Identifiable {
    public var serie: String, tip: String, urmator: Int, cifre: Int, implicita: Bool, inchisa: Bool, text: String
    public var id: String { serie }
}
public struct NumeCheie: Codable, Equatable, Sendable, Identifiable { public let cheie: String, nume: String; public var id: String { cheie } }
/// Legătura cu e-Factura. disponibil: serverul o are pornită pentru contul acesta.
public struct LegaturaAnaf: Codable, Equatable, Sendable { public var disponibil: Bool, legat: Bool, expirat: Bool, pana: Int64?, cui: String? }
public struct Facturare: Codable, Equatable, Sendable {
    public var gata: Bool, emitent: ParteFactura, model: String, culoare: String, mentiuni: String, scadentaZile: Int, stoc: Bool, um: String
    public var sigla: String?, serii: [SerieFacturare], modele: [NumeCheie], culori: [String], judete: [String: String], trimite: Bool
    /// Ziua din România, spusă de server: telefonul poate fi pe alt fus orar.
    public var azi: String?
    /// Lipsesc la un server mai vechi.
    public var trimiteSPV: Bool?, anaf: LegaturaAnaf?
    /// Clienții și produsele din Oblio au fost aduse o dată; de acum vin doar la cerere.
    public var oblioAdus: Bool?
    public func ziua(_ telefon: Zi) -> Zi { azi.flatMap { Zi(iso: $0) } ?? telefon }
    public static let tari = [NumeCheie(cheie: "RO", nume: "România"), NumeCheie(cheie: "AT", nume: "Austria"), NumeCheie(cheie: "BE", nume: "Belgia"), NumeCheie(cheie: "BG", nume: "Bulgaria"), NumeCheie(cheie: "CH", nume: "Elveția"), NumeCheie(cheie: "CY", nume: "Cipru"), NumeCheie(cheie: "CZ", nume: "Cehia"), NumeCheie(cheie: "DE", nume: "Germania"), NumeCheie(cheie: "DK", nume: "Danemarca"), NumeCheie(cheie: "ES", nume: "Spania"), NumeCheie(cheie: "FR", nume: "Franța"), NumeCheie(cheie: "GB", nume: "Marea Britanie"), NumeCheie(cheie: "GR", nume: "Grecia"), NumeCheie(cheie: "HU", nume: "Ungaria"), NumeCheie(cheie: "IE", nume: "Irlanda"), NumeCheie(cheie: "IT", nume: "Italia"), NumeCheie(cheie: "LU", nume: "Luxemburg"), NumeCheie(cheie: "MD", nume: "Moldova"), NumeCheie(cheie: "NL", nume: "Olanda"), NumeCheie(cheie: "PL", nume: "Polonia"), NumeCheie(cheie: "PT", nume: "Portugalia"), NumeCheie(cheie: "SE", nume: "Suedia"), NumeCheie(cheie: "US", nume: "Statele Unite")]
    public func seriiDe(_ tip: String) -> [SerieFacturare] { serii.filter { $0.tip == tip && !$0.inchisa } }
    /// Înainte de prima citire și în previzualizare.
    public static var goala: Facturare { Facturare(gata: false, emitent: ParteFactura(), model: "clasic", culoare: "#2337e0", mentiuni: "", scadentaZile: 10, stoc: false, um: "buc", sigla: nil, serii: [], modele: [], culori: [], judete: [:], trimite: false, azi: nil, trimiteSPV: true, anaf: nil) }
    /// Ce lipsește ca să se poată emite; nil dacă e tot.
    public var lipsa: String? {
        if emitent.denumire.gol { return "Scrie numele tău de pe factură." }
        if !cifValid(emitent.cui) { return "CUI-ul tău nu este corect. Verifică cifrele." }
        return emitent.adresa.gol || emitent.oras.gol || emitent.judet.gol ? "Scrie adresa ta: strada, localitatea și județul." : nil
    }
}
public struct ProdusFacturare: Codable, Equatable, Sendable, Identifiable {
    public var id: String?, nume = "", um = "buc", pret: Int64 = 0, cod = "", stoc = false, cantitate: Int64?
    public init() {}
    public struct Lista: Decodable, Sendable { public let produse: [ProdusFacturare] }
}
public struct ListaClienti: Decodable, Sendable { public let clienti: [ParteFactura] }
public struct MiscareStoc: Decodable, Equatable, Sendable, Identifiable {
    public let id: String, zi: String, cant: Int64, pret: Int64?, nota: String?, document: String?
    public struct Lista: Decodable, Sendable { public let miscari: [MiscareStoc] }
}

/// Cantități în miimi: 1,5 = 1500.
public enum Cantitate {
    public static func text(_ m: Int64) -> String {
        let a = abs(m); var z = String(a % 1000); z = String(repeating: "0", count: 3 - z.count) + z; while z.hasSuffix("0") { z.removeLast() }
        var intreg = ""; for (i, c) in String(a / 1000).reversed().enumerated() { if i > 0, i % 3 == 0 { intreg.append(".") }; intreg.append(c) }
        return (m < 0 ? "-" : "") + String(intreg.reversed()) + (z.isEmpty ? "" : ",\(z)")
    }
    public static func citeste(_ t: String) -> Int64? {
        let x = t.filter { !$0.isWhitespace }.replacingOccurrences(of: ".", with: ","), p = x.split(separator: ",", omittingEmptySubsequences: false)
        guard (1...2).contains(p.count), !p[0].isEmpty, p[0].count <= 7, x.allSatisfy({ ("0"..."9").contains($0) || $0 == "," }) else { return nil }
        let z = p.count > 1 ? String(p[1]) : ""; guard z.count <= 3, let a = Int64(p[0]), let b = Int64(z + String(repeating: "0", count: 3 - z.count)) else { return nil }
        let r = a * 1000 + b; return r > 0 ? r : nil
    }
}
public struct LinieFactura: Codable, Equatable, Sendable {
    public var nume: String, um: String, cant: Int64, pret: Int64, produs: String?
    /// Pusă de server pe documentele emise.
    public var valoare: Int64?
    public init(nume: String = "", um: String = "buc", cant: Int64 = 1000, pret: Int64 = 0, produs: String? = nil) { self.nume = nume; self.um = um; self.cant = cant; self.pret = pret; self.produs = produs }
    public var suma: Bani { valoare.map { Bani($0) } ?? Bani(pret).ori(cant, din: 1000) }
}
extension [LinieFactura] { public var totalFactura: Bani { reduce(.zero) { $0 + $1.suma } } }

/// Un document înainte de emitere.
public struct DocumentNou: Encodable, Sendable {
    public var tip: String, client: ParteFactura, linii: [LinieFactura], emisa: Zi, scadenta: Zi, serie: String?, moneda = "RON", curs = "", mentiuni = "", model: String?, dinProforma: String?, pesteStoc = false
    /// Culoarea doar pentru documentul acesta; fără ea rămâne cea din setări.
    public var culoare: String?
    /// Serverul nu emite de două ori aceeași cheie.
    public var cheie: String
    public init(tip: String, client: ParteFactura, linii: [LinieFactura], emisa: Zi, scadenta: Zi, serie: String?, cheie: String) { self.tip = tip; self.client = client; self.linii = linii; self.emisa = emisa; self.scadenta = scadenta; self.serie = serie; self.cheie = cheie }
    public var lipsa: String? {
        if client.nume.gol { return "Scrie numele clientului." }
        if !client.cui.gol, client.tara == "RO", !(client.cui.count == 13 && client.cui.allSatisfy { ("0"..."9").contains($0) }), !cifValid(client.cui) { return "CUI-ul clientului nu este corect. Verifică cifrele." }
        if tip == "factura", let l = client.lipsaAdresei { return l }
        if linii.isEmpty { return "Adaugă cel puțin un produs sau serviciu." }
        if linii.contains(where: { $0.nume.gol }) { return "Scrie ce vinzi, pe fiecare rând." }
        if linii.totalFactura <= .zero { return "Scrie prețul." }
        return scadenta < emisa ? "Data plății nu poate fi înaintea facturii." : nil
    }
    private enum Chei: String, CodingKey { case tip, client, linii, emisa, scadenta, serie, moneda, curs, mentiuni, model, dinProforma, pesteStoc, cheie, culoare }
    public func encode(to e: any Encoder) throws {
        var c = e.container(keyedBy: Chei.self)
        try c.encode(tip, forKey: .tip); try c.encode(client, forKey: .client); try c.encode(linii, forKey: .linii); try c.encode(emisa.iso, forKey: .emisa); try c.encode(scadenta.iso, forKey: .scadenta); try c.encodeIfPresent(serie, forKey: .serie); try c.encode(moneda, forKey: .moneda)
        try c.encodeIfPresent(Double(curs.replacingOccurrences(of: ",", with: ".")), forKey: .curs); try c.encode(mentiuni, forKey: .mentiuni); try c.encodeIfPresent(model, forKey: .model); try c.encodeIfPresent(dinProforma, forKey: .dinProforma); try c.encode(pesteStoc, forKey: .pesteStoc); try c.encode(cheie, forKey: .cheie); try c.encodeIfPresent(culoare, forKey: .culoare)
    }
}

public struct DocumentFactura: Decodable, Equatable, Sendable, Identifiable, Hashable {
    public struct Trimis: Decodable, Equatable, Sendable, Hashable { public let la: Int64, catre: String }
    public let id: String, tip: String, serie: String, numar: String, document: String, emisa: String, scadenta: String?, client: String, total: Int64, moneda: String, rest: Int64, stare: String, trimisa: Trimis?
    /// A ajuns la ANAF; nil dacă documentul nu merge în e-Factura.
    public let spv: Bool?
    /// Drumul prin aplicație: detrimis, trimite, prelucrare, nesigur, ok, nok.
    public let anaf: String?, anafEroare: String?
    /// Nu mai avem de unde afla răspunsul: omul se uită în SPV și bifează singur.
    public let anafManual: Bool?
    /// CUI-ul clientului; gol la persoane, lipsește la un server mai vechi.
    public let cui: String?
    /// Se poate bifa că factura e la ANAF.
    public var sePoateBifa: Bool { spv != nil && ([nil, "nok", "detrimis"].contains(anaf) || anafManual == true) }
    /// Unde e factura pe drumul spre ANAF, pe scurt; nil dacă nu a plecat din aplicație.
    public var stareAnaf: String? {
        switch anaf { case "ok": "Validată de ANAF"; case "nok": "Respinsă de ANAF"; case "detrimis": "Pleacă în SPV"; case "trimite", "prelucrare", "nesigur": "În lucru la ANAF"; default: nil }
    }
    /// Ce înseamnă starea de acum și ce are omul de făcut.
    public var explicatieAnaf: String? {
        if anafManual == true { return (anafEroare ?? "ANAF nu ne-a spus dacă a primit-o.") + " Caut-o în SPV: dacă nu e acolo, încarcă tu fișierul de mai jos, apoi bifează." }
        switch anaf {
        case "ok": return "ANAF a validat factura și a pus sigiliul. Firmele o văd în SPV; unei persoane fizice trimite-i tu PDF-ul."
        case "nok": return "ANAF a respins-o, deci nu e în e-Factura. " + (anafEroare.map { $0 + " " } ?? "") + (tip == "storno" ? "Trimite-l din nou sau încarcă tu fișierul în SPV, apoi bifează." : "Dacă greșeala e în factură, storneaz-o și fă alta; altfel, trimite-o din nou.")
        case "detrimis": return anafEroare ?? "Pleacă singură în câteva minute."
        case "trimite", "prelucrare": return "ANAF a primit-o și o verifică. De obicei durează câteva minute."
        case "nesigur": return "ANAF nu a confirmat primirea. Verificăm singuri dacă a ajuns, ca să nu plece de două ori."
        default: return anafEroare
        }
    }
    /// Se poate apăsa Trimite în SPV.
    public var sePoateTrimite: Bool { spv == false && [nil, "nok", "detrimis"].contains(anaf) }
    public static let nume = ["factura": "Factură", "proforma": "Proformă", "storno": "Storno", "chitanta": "Chitanță"]
    public var numeTip: String { Self.nume[tip] ?? tip }
    public var suma: String { Bani(total).text + (moneda == "RON" ? " lei" : " \(moneda)") }
    public func eticheta(_ azi: Zi) -> String? {
        switch stare {
        case "platita": return "Încasată"; case "partial": return "Încasată parțial"; case "stornata": return "Stornată"; case "facturata": return "Are factură"
        case "neplatita", "emisa": return anaf != "ok" && stareAnaf != nil ? stareAnaf : spv == false ? "De încărcat în SPV" : nil
        case "intarziata": guard let s = scadenta.flatMap({ Zi(iso: $0) }) else { return "Întârziată" }; let z = azi.numar - s.numar; return "Întârzie " + numarat(z, "o zi", "zile")
        default: return nil
        }
    }
    /// Documentele și de unde continuă lista; nil la capăt.
    public struct Lista: Decodable, Sendable { public let facturi: [DocumentFactura], dupa: String? }
}
public struct PlataFactura: Codable, Equatable, Sendable { public let data: String, suma: Int64, tip: String, document: String, chitanta: String? }
public struct DetaliiFactura: Decodable, Sendable {
    public struct Continut: Decodable, Sendable { public let furnizor: ParteFactura, client: ParteFactura, linii: [LinieFactura], mentiuni: String?, pentru: String?, referinta: String?, curs: String?, totalLei: Int64? }
    public let continut: Continut, incasari: [PlataFactura], stornata: String?, facturata: String?, lipsaXml: String?
}
/// Mutarea din Oblio: clienții de acolo, gata de trimis la server.
public struct MutareOblio: Encodable, Sendable {
    public struct Produs: Encodable, Sendable { public let nume: String, um: String, pret: Int64, cod: String }
    /// Semnul `oblio` se pune abia cu ultima bucată: dacă se rupe pe drum, se reia. `odata`: aduse singure, deci nici ce a șters omul nu revine.
    public let clienti: [ParteFactura], produse: [Produs], noi = true, oblio: Bool, odata: Bool
    /// Clienții și produsele din Oblio, pe bucăți. Ce există deja nu se rescrie.
    public static func bucati(_ l: [ClientFactura], _ p: [ProdusOblio], odata: Bool) -> [MutareOblio] {
        let c = l.map { c in var p = ParteFactura(nume: c.nume, cui: c.cif, oras: c.oras); p.regCom = c.rc; p.judet = c.judet; p.adresa = c.adresa; p.email = c.email; p.telefon = c.telefon; return p }
        let q = p.filter(\.bun).map { Produs(nume: $0.nume, um: $0.um, pret: $0.pret, cod: $0.cod) }, n = max(1, (c.count + 499) / 500, (q.count + 499) / 500)
        return (0..<n).map { i in MutareOblio(clienti: Array(c.dropFirst(i * 500).prefix(500)), produse: Array(q.dropFirst(i * 500).prefix(500)), oblio: i == n - 1, odata: odata) }
    }
    /// Câți clienți și câte produse au intrat acum.
    public struct Aduse: Decodable, Sendable { public let clienti: Int, produse: Int }
    public static func spune(_ clienti: Int, _ produse: Int) -> String {
        let l = [clienti > 0 ? numarat(clienti, "un client", "clienți") : nil, produse > 0 ? numarat(produse, "un produs", "produse") : nil].compactMap(\.self)
        return l.isEmpty ? "Totul din Oblio era deja aici" : "Din Oblio: " + l.joined(separator: " și ")
    }
}
private extension String { var gol: Bool { allSatisfy(\.isWhitespace) } }

/// Numărul cu cuvântul lui: „o zi”, „19 zile”, „20 de zile”, „101 zile”.
public func numarat(_ n: Int, _ una: String, _ multe: String) -> String { n == 1 ? una : n == 0 || (1...19).contains(n % 100) ? "\(n) \(multe)" : "\(n) de \(multe)" }

extension [DocumentFactura] {
    private var neplatite: [DocumentFactura] { filter { $0.tip == "factura" && $0.stare != "stornata" && $0.rest > 0 } }
    public var facturat: Bani { Bani(filter { $0.moneda == "RON" }.reduce(0) { $0 + $1.total }) }
    public var dePlata: Bani { Bani(neplatite.filter { $0.moneda == "RON" }.reduce(0) { $0 + $1.rest }) }
    /// Ce e de plată în alte monede, câte o sumă pentru fiecare: „1.000,00 EUR”.
    public var dePlataInValuta: [String] {
        Dictionary(grouping: neplatite.filter { $0.moneda != "RON" }, by: \.moneda).sorted { $0.key < $1.key }.map { "\(Bani($0.value.reduce(0) { $0 + $1.rest }).text) \($0.key)" }
    }
}
