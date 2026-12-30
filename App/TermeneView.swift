import SwiftUI
import UserNotifications
import EvidentaCore

extension Termen.Fel {
    var titlu: String {
        switch self {
        case .d212: "Declarația unică și plata"
        case .inventar: "Inventar la final de an"
        case .evidentaFiscala: "Registrul de evidență fiscală"
        case .d301: "D301, TVA pentru servicii externe"
        case .d390: "D390, achiziții din UE"
        case .d204: "D204, împărțirea venitului în IF"
        }
    }
    var detaliu: String {
        switch self {
        case .d212: "Depui în SPV și plătești CAS, CASS și impozitul"
        case .inventar: "Confirmă soldurile și bunurile activității"
        case .evidentaFiscala: "Completat până la Declarația unică"
        case .d301: "Ai plătit un furnizor din străinătate"
        case .d390: "Ai plătit un furnizor din UE"
        case .d204: "O depune întreprinderea familială"
        }
    }
}

struct RandTermen: View {
    let termen: Termen, azi: Zi
    var gata = false
    var body: some View {
        let zile = termen.data.numar - azi.numar, aproape = zile <= 14
        HStack(spacing: 14) {
            VStack(spacing: 0) { Text("\(termen.data.zi)").font(.title.weight(.heavy)); Text(termen.data.lunaScurta).font(.footnote.weight(.semibold)) }
                .foregroundStyle(Color.cerneala).frame(width: 66, height: 64).background(aproape && !gata ? Color.portocaliu : .pal, in: .rect(cornerRadius: 16))
            VStack(alignment: .leading, spacing: 3) {
                Text(termen.fel.titlu).font(.headline)
                if gata { Label("Făcut", systemImage: "checkmark.circle.fill").font(.subheadline).foregroundStyle(.green) }
                else { Text(termen.fel.detaliu + (zile < 0 ? ". Termen trecut." : zile == 0 ? ". Azi." : zile == 1 ? ". Mâine." : aproape ? ". Peste \(zile) zile." : ".")).font(.subheadline).foregroundStyle(.secondary) }
            }
        }.accessibilityElement(children: .combine)
    }
}

struct TermeneView: View {
    @Environment(Depozit.self) private var depozit
    @State private var stare: String?
    var body: some View {
        if let e = depozit.evidenta {
            let t = (e.termene(anVenit: depozit.azi.an - 1) + e.termene(anVenit: depozit.azi.an)).filter { $0.data >= depozit.azi }.sorted { $0.data < $1.data }
            NavigationStack {
                List {
                    Section {
                        ForEach(t, id: \.cheie) { x in NavigationLink { GhidTermen(termen: x) } label: { RandTermen(termen: x, azi: depozit.azi, gata: e.esteGata(x)) } }
                    } footer: { Text("Apasă pe un termen ca să vezi ce ai de făcut, pas cu pas.") }
                    Section { NavigationLink { CumFacView() } label: { Label("Cum fac?", systemImage: "questionmark.circle").font(.headline) } } footer: { Text("Facturi, numerar, cheltuieli, plafon TVA, închiderea activității: când, ce și unde.") }
                    Section { Button("Amintește-mi", systemImage: "bell") { Task { stare = depozit.cont.previzualizare ? "Asta e doar o previzualizare." : await Amintiri.programeaza(t.filter { !e.esteGata($0) }) } } } footer: { Text(stare ?? "Primești câte o notificare cu 7 zile și cu o zi înainte.") }
                    Section { } footer: { Text("Lista e pentru neplătitori de TVA, fără angajați. Termenul pentru e-Factura apare pe Acasă, dacă ești conectat la Oblio legat la SPV.") }
                }.navigationTitle("Termene")
            }
        }
    }
}

enum Amintiri {
    static func programeaza(_ t: [Termen]) async -> String {
        let c = UNUserNotificationCenter.current()
        guard (try? await c.requestAuthorization(options: [.alert, .sound])) == true else { return "Notificările sunt oprite. Le pornești din Setările telefonului." }
        c.removeAllPendingNotificationRequests()
        var n = 0
        for x in t.prefix(30) {
            for zile in [7, 1] where x.data.plus(-zile) > Zi.azi {
                let z = x.data.plus(-zile), m = UNMutableNotificationContent()
                m.title = x.fel.titlu; m.body = zile == 1 ? "Termenul este mâine." : "Mai sunt 7 zile, până pe \(x.data.text)."; m.sound = .default
                let tr = UNCalendarNotificationTrigger(dateMatching: DateComponents(year: z.an, month: z.luna, day: z.zi, hour: 9), repeats: false)
                if (try? await c.add(UNNotificationRequest(identifier: "\(x.fel.rawValue)-\(x.data.iso)-\(zile)", content: m, trigger: tr))) != nil { n += 1 }
            }
        }
        return "Am programat \(n) notificări. Apasă din nou dacă se schimbă lista."
    }
}
