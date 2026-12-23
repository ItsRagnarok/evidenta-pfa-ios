import SwiftUI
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

/// Citește textul de pe bon direct pe telefon.
enum CititorBon {
    @concurrent static func citeste(_ d: Data) async -> BonCitit {
        let r = VNRecognizeTextRequest()
        r.recognitionLevel = .accurate
        r.usesLanguageCorrection = false
        if let ro = try? r.supportedRecognitionLanguages().first(where: { $0.hasPrefix("ro") }) { r.recognitionLanguages = [ro] }
        try? VNImageRequestHandler(data: d).perform([r])
        return BonCitit(fragmente: (r.results ?? []).compactMap { o in
            o.topCandidates(1).first.map { Fragment(text: $0.string, x: o.boundingBox.minX, y: 1 - o.boundingBox.midY, inaltime: o.boundingBox.height) }
        })
    }
}
