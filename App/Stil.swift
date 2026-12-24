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

/// Sumă mare cu banii scriși mai mic: nimic nu se rotunjește pe ecran.
struct SumaMare: View {
    let suma: Bani, marime: CGFloat
    var body: some View {
        let p = suma.text.split(separator: ",")
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text(String(p[0])).font(.system(size: marime, weight: .heavy)).tracking(-marime * 0.03)
            Text("," + String(p[1])).font(.system(size: max(17, marime * 0.45), weight: .heavy))
            Text(" lei").font(.system(size: max(17, marime * 0.36), weight: .semibold))
        }
        .lineLimit(1).minimumScaleFactor(0.5).monospacedDigit()
        .accessibilityElement(children: .ignore).accessibilityLabel(suma.text + " lei").accessibilityAddTraits(.isStaticText)
    }
}

/// Buton doar cu simbol, cu toată zona de 44 de puncte apăsabilă, nu doar desenul.
struct ButonSimbol: View {
    let titlu: String, simbol: String, actiune: () -> Void
    init(_ titlu: String, _ simbol: String, _ actiune: @escaping () -> Void) { self.titlu = titlu; self.simbol = simbol; self.actiune = actiune }
    var body: some View {
        Button(action: actiune) { Image(systemName: simbol).font(.headline).frame(width: 44, height: 44).contentShape(.rect) }.accessibilityLabel(titlu)
    }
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

/// O sumă completată: la atingere se selectează toată, ca să scrii direct peste ea.
struct CampBani: View {
    let titlu: String
    @Binding var text: String
    var body: some View {
        LabeledContent(titlu) {
            TextField("0,00", text: $text).keyboardType(.decimalPad).multilineTextAlignment(.trailing).monospacedDigit()
                .onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { n in
                    guard let c = n.object as? UITextField, c.keyboardType == .decimalPad else { return }
                    // După ce iOS a pus cursorul unde ai atins.
                    DispatchQueue.main.async { c.selectedTextRange = c.textRange(from: c.beginningOfDocument, to: c.endOfDocument) }
                }
                .accessibilityLabel(titlu).accessibilityIdentifier(titlu)
        }
    }
}
