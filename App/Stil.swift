import SwiftUI
import EvidentaCore

extension Color {
    static let cobalt = Color(red: 0.137, green: 0.216, blue: 0.878)
    static let portocaliu = Color(red: 1, green: 0.58, blue: 0.278)
    static let pal = Color(red: 0.875, green: 0.894, blue: 1)
    static let cerneala = Color(red: 0.067, green: 0.075, blue: 0.169)
}

extension Bani {
    /// Fără zecimale, pentru cifrele mari.
    var lei: String { String(rotunjitLaLeu.text.dropLast(3)) }
}

struct RandSuma: View {
    let titlu: String, suma: String
    var detaliu: String?
    var tare = false
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text(titlu).fontWeight(tare ? .bold : .regular)
                if let detaliu { Text(detaliu).font(.footnote).foregroundStyle(.secondary) }
            }
            Spacer(minLength: 12)
            Text(suma).fontWeight(tare ? .bold : .semibold).monospacedDigit()
        }
        .accessibilityElement(children: .combine)
    }
}

struct Avertisment: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Label(text, systemImage: "exclamationmark.circle").font(.footnote).foregroundStyle(.secondary) }
}

extension View {
    func alertaEroare(_ e: Binding<String?>) -> some View {
        alert("Nu s-a salvat", isPresented: Binding(get: { e.wrappedValue != nil }, set: { if !$0 { e.wrappedValue = nil } })) {
            Button("OK", role: .cancel) {}
        } message: { Text(e.wrappedValue ?? "") }
    }
}

struct CampBani: View {
    let titlu: String
    @Binding var text: String
    var body: some View {
        LabeledContent(titlu) {
            TextField("0,00", text: $text).keyboardType(.decimalPad).multilineTextAlignment(.trailing).monospacedDigit()
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }
    }
}
