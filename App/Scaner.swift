import SwiftUI
import PDFKit
import Vision
import VisionKit
import EvidentaCore

struct Scaner: UIViewControllerRepresentable {
    static var disponibil: Bool { VNDocumentCameraViewController.isSupported }
    let gata: (Data?) -> Void
    func makeCoordinator() -> Coordonator { Coordonator(gata) }
    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let v = VNDocumentCameraViewController(); v.delegate = context.coordinator; return v
    }
    func updateUIViewController(_ v: VNDocumentCameraViewController, context: Context) {}

    @MainActor final class Coordonator: NSObject, @preconcurrency VNDocumentCameraViewControllerDelegate {
        let gata: (Data?) -> Void
        init(_ g: @escaping (Data?) -> Void) { gata = g }
        func documentCameraViewController(_ c: VNDocumentCameraViewController, didFinishWith s: VNDocumentCameraScan) {
            gata(s.pageCount > 0 ? s.imageOfPage(at: 0).jpegData(compressionQuality: 0.8) : nil)
        }
        func documentCameraViewControllerDidCancel(_ c: VNDocumentCameraViewController) { gata(nil) }
        func documentCameraViewController(_ c: VNDocumentCameraViewController, didFailWithError e: any Error) { gata(nil) }
    }
}

extension Data {
    var estePDF: Bool { starts(with: Data("%PDF".utf8)) }
}

/// Un document gata de atașat: PDF neschimbat sau imagine transformată în JPEG.
enum Atasament {
    static func pregateste(_ d: Data) -> Data? {
        guard d.count <= 30_000_000 else { return nil }
        if d.estePDF { return PDFDocument(data: d).map { !$0.isLocked && $0.pageCount > 0 } == true ? d : nil }
        return UIImage(data: d)?.jpegData(compressionQuality: 0.8)
    }
    static func dinFisier(_ u: URL) throws -> Data {
        let acces = u.startAccessingSecurityScopedResource(); defer { if acces { u.stopAccessingSecurityScopedResource() } }
        guard let d = pregateste(try Data(contentsOf: u)) else { throw EroareDocument.necitibil }
        return d
    }
}

enum EroareDocument: LocalizedError {
    case necitibil
    var errorDescription: String? { "Documentul nu poate fi deschis. Alege un PDF fără parolă sau o poză, de cel mult 30 MB." }
}

/// Citește textul din document direct pe telefon.
enum CititorBon {
    @concurrent static func citeste(_ d: Data) async -> BonCitit { BonCitit(fragmente: fragmente(d)) }
    private static func fragmente(_ d: Data) -> [Fragment] {
        guard d.estePDF else { return dinImagine(d) }
        guard let doc = PDFDocument(data: d) else { return [] }
        var f: [Fragment] = []
        for i in 0..<min(doc.pageCount, 5) {
            guard let p = doc.page(at: i) else { continue }
            let c = p.bounds(for: .mediaBox)
            guard c.width > 0, c.height > 0 else { continue }
            for s in p.selection(for: c)?.selectionsByLine() ?? [] {
                guard let t = s.string, !t.isEmpty else { continue }
                let r = s.bounds(for: p)
                f.append(Fragment(text: t, x: (r.minX - c.minX) / c.width, y: Double(i) + 1 - (r.midY - c.minY) / c.height, inaltime: r.height / c.height))
            }
        }
        // PDF scanat, fără text: îl citim ca pe o poză.
        if f.reduce(0, { $0 + $1.text.filter(\.isLetter).count }) < 20, let j = primaPagina(doc) { f = dinImagine(j) }
        return f
    }

    static func primaPagina(_ doc: PDFDocument) -> Data? {
        guard let p = doc.page(at: 0) else { return nil }
        let c = p.bounds(for: .mediaBox)
        guard c.width > 0, c.height > 0 else { return nil }
        let k = min(3, 3_000 / max(c.width, c.height))
        let m = CGSize(width: c.width * k, height: c.height * k), f = UIGraphicsImageRendererFormat()
        f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: m, format: f).jpegData(withCompressionQuality: 0.9) { x in
            UIColor.white.setFill(); x.fill(CGRect(origin: .zero, size: m))
            x.cgContext.translateBy(x: 0, y: m.height); x.cgContext.scaleBy(x: k, y: -k)
            p.draw(with: .mediaBox, to: x.cgContext)
        }
    }

    private static func dinImagine(_ d: Data) -> [Fragment] {
        let r = VNRecognizeTextRequest()
        r.recognitionLevel = .accurate
        r.usesLanguageCorrection = false
        let limbi = (try? r.supportedRecognitionLanguages()) ?? []
        let alese = ["ro", "en"].compactMap { l in limbi.first { $0.hasPrefix(l) } }
        if !alese.isEmpty { r.recognitionLanguages = alese }
        try? VNImageRequestHandler(data: d).perform([r])
        return (r.results ?? []).compactMap { o in
            o.topCandidates(1).first.map { Fragment(text: $0.string, x: o.boundingBox.minX, y: 1 - o.boundingBox.midY, inaltime: o.boundingBox.height) }
        }
    }
}

/// Ia cursul de la BNR. Trimite doar anul, nimic despre factură.
enum ClientBNR {
    static func curs(_ moneda: String, la zi: Zi) async -> CursBNR? {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-demo") {
            return CursBNR(xml: "<Cube date=\"2026-12-18\"><Rate currency=\"EUR\">5.3000</Rate></Cube><Cube date=\"2026-12-21\"><Rate currency=\"EUR\">5.3493</Rate></Cube>", moneda: moneda, pana: zi)
        }
        #endif
        // Fișierul zilei e mic; cel anual acoperă plățile mai vechi.
        for f in ["nbrfxrates.xml", "files/xml/years/nbrfxrates\(zi.an).xml", "files/xml/years/nbrfxrates\(zi.an - 1).xml"] {
            var r = URLRequest(url: URL(string: "https://curs.bnr.ro/\(f)")!); r.timeoutInterval = 15
            // BNR răspunde uneori cu o pagină de eroare; a doua încercare trece de obicei.
            for incercare in 0..<2 {
                if incercare > 0 { try? await Task.sleep(for: .seconds(1)) }
                guard let (d, h) = try? await URLSession.shared.data(for: r), (h as? HTTPURLResponse)?.statusCode == 200 else { continue }
                let x = String(decoding: d, as: UTF8.self)
                if let c = CursBNR(xml: x, moneda: moneda, pana: zi) { return c }
                if x.contains("<Cube") { break }   // fișier bun, dar fără ziua căutată
            }
        }
        var r = URLRequest(url: URL(string: "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist-90d.xml")!); r.timeoutInterval = 15
        guard let (d, _) = try? await URLSession.shared.data(for: r) else { return nil }
        return CursBNR(bce: String(decoding: d, as: UTF8.self), moneda: moneda, pana: zi)
    }
}

#if DEBUG
/// Factură fictivă, cu așezarea în pagină a facturilor Stripe, pentru teste.
enum FacturaDemo {
    static var pdf: Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 770)).pdfData { c in
            c.beginPage()
            func t(_ s: String, _ x: CGFloat, _ y: CGFloat, _ m: CGFloat = 9, _ b: Bool = false) {
                (s as NSString).draw(at: CGPoint(x: x, y: y), withAttributes: [.font: UIFont.systemFont(ofSize: m, weight: b ? .bold : .regular)])
            }
            t("Invoice", 30, 30, 18, true)
            for (i, r) in [("Invoice number", "AB12CD34-0007"), ("Date of issue", "December 21, 2026"), ("Date due", "December 21, 2026")].enumerated() { t(r.0, 30, 70 + CGFloat(i) * 13, 9, true); t(r.1, 110, 70 + CGFloat(i) * 13) }
            for (i, s) in ["Exemplu Ireland, Limited", "Strada Exemplu 6", "Dublin", "Ireland", "IE VAT IE1234567AB"].enumerated() { t(s, 30, 125 + CGFloat(i) * 13, 9, i == 0) }
            for (i, s) in ["Bill to", "Ana Marin", "Oradea", "Romania", "RO TIN 12345674"].enumerated() { t(s, 245, 125 + CGFloat(i) * 13, 9, i == 0) }
            t("€6.05 due December 21, 2026", 30, 210, 14, true)
            for (i, r) in [("Subtotal", "€5.00"), ("Total excluding tax", "€5.00"), ("VAT - Romania (21% on €5.00)", "€1.05"), ("Total", "€6.05"), ("Amount due", "€6.05")].enumerated() { t(r.0, 300, 320 + CGFloat(i) * 15); t(r.1, 530, 320 + CGFloat(i) * 15) }
        }
    }
    /// O factură cu rânduri simple, fiecare dedesubtul celuilalt.
    private static func simpla(_ l: [String]) -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 770)).pdfData { c in
            c.beginPage()
            for (i, s) in l.enumerated() { (s as NSString).draw(at: CGPoint(x: 40, y: 50 + CGFloat(i) * 26), withAttributes: [.font: UIFont.systemFont(ofSize: 12, weight: .regular)]) }
        }
    }
    /// Factura din decembrie, plătită în ianuarie și făcută pe CNP.
    static var achitata: Data { simpla(["FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Proiecte Exemplu SRL", "CUI RO1590082", "Client Ana Marin", "CNP 1900101000000", "Servicii de tipar 19,74", "Total 19,74 RON"]) }
    /// Bonul pus cu „Schimbă” în locul primei facturi, la probe.
    static let randuriBon = ["Carburant Exemplu SRL", "CUI RO1590082", "BON FISCAL", "Motorina 20,00 x 7,50", "TOTAL LEI 150,00", "Nr. bon 4821", "Data 20-12-2026"]
    static var aDoua: Data? { ProcessInfo.processInfo.arguments.contains("-al-doilea-document") ? simpla(randuriBon) : nil }
    /// O pagină albă, din care nu se citește nimic.
    static var goala: Data { simpla([]) }
    static var ceruta: Data? {
        let a = ProcessInfo.processInfo.arguments
        if a.contains("-factura-achitata") { return achitata }
        if a.contains("-factura-pdf") { return pdf }
        if a.contains("-factura-poza") { return PDFDocument(data: pdf).flatMap(CititorBon.primaPagina) }
        return nil
    }
}
#endif
