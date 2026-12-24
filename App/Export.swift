import SwiftUI
import UniformTypeIdentifiers
import EvidentaCore

/// Un fișier de trimis sau printat. Se creează abia când utilizatorul îl cere, nu la fiecare desenare a ecranului.
struct FisierExport: Transferable, Sendable {
    enum Fel: Sendable, Equatable { case registruPDF(an: Int, luna: Int), registruCSV(an: Int, luna: Int), evidentaFiscala(an: Int, azi: Zi), copie(azi: Zi) }
    let evidenta: Evidenta
    let fel: Fel

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .pdf) { try $0.trimite() }.exportingCondition { $0.tip == .pdf }
        FileRepresentation(exportedContentType: .commaSeparatedText) { try $0.trimite() }.exportingCondition { $0.tip == .commaSeparatedText }
        FileRepresentation(exportedContentType: .json) { try $0.trimite() }.exportingCondition { $0.tip == .json }
    }
    private var tip: UTType {
        switch fel {
        case .registruPDF, .evidentaFiscala: .pdf
        case .registruCSV: .commaSeparatedText
        case .copie: .json
        }
    }
    private func trimite() throws -> SentTransferredFile {
        guard let u = try creeaza() else { throw CocoaError(.fileWriteUnknown) }
        return SentTransferredFile(u)
    }
    func creeaza() throws -> URL? {
        func scrie(_ d: Data, _ nume: String) throws -> URL {
            let u = URL.temporaryDirectory.appending(path: nume)
            try d.write(to: u, options: [.atomic, .completeFileProtection])
            return u
        }
        switch fel {
        case .registruPDF(let an, let l): return DocumentPDF.registru(evidenta, an: an, luna: l)
        case .evidentaFiscala(let an, let azi): return DocumentPDF.evidentaFiscala(evidenta, an: an, azi: azi)
        case .registruCSV(let an, let l): return try scrie(Data(("\u{FEFF}" + evidenta.registru.csv(an: an, luna: l)).utf8), "registru-\(an)-\(l < 10 ? "0" : "")\(l).csv")
        case .copie(let azi): return try scrie(JSONEncoder().encode(evidenta), "evidenta-\(azi.iso).json")
        }
    }
}

struct LinkExport: View {
    let titlu: String, fisier: FisierExport
    init(_ titlu: String, _ evidenta: Evidenta, _ fel: FisierExport.Fel) { self.titlu = titlu; fisier = FisierExport(evidenta: evidenta, fel: fel) }
    var body: some View { ShareLink(titlu, item: fisier, preview: SharePreview(titlu)) }
}
