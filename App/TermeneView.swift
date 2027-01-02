import SwiftUI
import UserNotifications
import EvidentaCore

extension Termen.Fel {
    var titlu: String {
        switch self {
        case .d212: "Declarația unică și plata"
        case .inventar: "Inventar la final de an"
        case .evidentaFiscala: "Registrul de evidență fiscală"
        case .d301: TexteTVA.d301
        case .d390: TexteTVA.d390
        case .d204: "D204, împărțirea venitului"
        }
    }
    var detaliu: String {
        switch self {
        case .d212: "Depui în SPV și plătești CAS, CASS și impozitul"
        case .inventar: "Confirmă soldurile și bunurile activității"
        case .evidentaFiscala: "Completat până la Declarația unică"
        // La ele vorbește motorul: cât e de plătit.
        case .d301, .d390: ""
        case .d204: "O depune întreprinderea familială sau asocierea"
        }
    }
}
extension Termen {
    /// Anul de venit la care se referă termenul.
    var anulVenitului: Int { fel == .inventar ? data.an : data.an - 1 }
    /// Numele termenului cu anul lui: în ianuarie sunt în listă și cel pe anul încheiat, și cel pe anul care începe. D301 și D390 își spun luna sub nume.
    var titlu: String {
        switch fel { case .d212: "Declarația unică pe \(anulVenitului)"; case .inventar: "Inventar pe \(anulVenitului)"; case .evidentaFiscala, .d204: "\(fel.titlu) pe \(anulVenitului)"; case .d301, .d390: fel.titlu }
    }
    /// La fel, cât încape în bara de sus.
    var titluScurt: String { pasiTVA == nil ? "\(fel.scurt) pe \(anulVenitului)" : fel.scurt }
    /// Ce e de spus lângă nume, cu suma când o știm.
    func detaliu(_ e: Evidenta) -> String {
        switch fel {
        case .d212: return e.taxe(an: data.an - 1).map { $0.total > .zero ? "\($0.total.text) lei, prin SPV" : "Se depune prin SPV" } ?? fel.detaliu
        default: return e.detaliuTVA(self) ?? fel.detaliu
        }
    }
}
extension Termen {
    /// Inventarul se face cu extrasul din 31 decembrie, deci după ziua lui nu e întârziat, ci abia de făcut.
    func catMaiEste(_ azi: Zi) -> String { let z = data.numar - azi.numar; return fel == .inventar && z < 0 ? "de făcut" : catMaiE(z) }
}
func catMaiE(_ z: Int) -> String { z < 0 ? "a trecut" : z == 0 ? "azi" : z == 1 ? "mâine" : zile(z) }

/// Ziua din calendar, ca o filă mică.
struct FilaZi: View {
    let zi: Zi, urgent: Bool
    var body: some View {
        VStack(spacing: -1) { Text(String(zi.zi)).font(.system(size: 20, weight: .heavy)); Text(zi.lunaScurta).font(.system(size: 12, weight: .semibold)) }
            .foregroundStyle(urgent ? Color.cerneala : Color.scris).frame(width: 50, height: 50).background(urgent ? Color.portocaliu : Color.palid, in: .rect(cornerRadius: 14))
    }
}
struct RandTermen: View {
    let termen: Termen, azi: Zi, evidenta: Evidenta
    var gata = false
    var sageata = false
    var body: some View {
        let z = termen.data.numar - azi.numar
        HStack(spacing: 14) {
            if gata { Patrat(simbol: "checkmark", nuanta: .neutru, latura: 50) } else { FilaZi(zi: termen.data, urgent: z <= 14) }
            VStack(alignment: .leading, spacing: 2) {
                Text(termen.titlu).font(.body.weight(.semibold)).foregroundStyle(Color.scris)
                Text(gata ? "Făcut" : sageata && z < 2 ? "\(mareLa(termen.catMaiEste(azi))). \(termen.detaliu(evidenta))" : termen.detaliu(evidenta)).font(.subheadline).foregroundStyle(Color.stins)
            }.multilineTextAlignment(.leading)
            Spacer(minLength: 6)
            if sageata { Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.stins).accessibilityHidden(true) }
            else if !gata, z <= 60 { Chip(termen.catMaiEste(azi), z <= 3 ? .urgent : z <= 14 ? .atentie : .neutru) }
        }.contentShape(.rect).accessibilityElement(children: .combine)
    }
}

struct TermeneView: View {
    @Environment(\.depozit) private var depozit
    @State private var stare: String?
    var body: some View {
        if let e = depozit.evidenta {
            let toate = depozit.termene, gata = toate.filter { e.esteGata($0) }
            List {
                Group {
                    ForEach(grupe(e)) { g in Section(g.titlu) { ForEach(g.randuri) { r in rand(r, e) } } }
                    if !gata.isEmpty { Section("Făcute") { ForEach(gata, id: \.cheie) { x in NavigationLink { GhidTermen(termen: x) } label: { RandTermen(termen: x, azi: depozit.azi, evidenta: e, gata: true) } } } }
                    Section { NavigationLink { CumFacView() } label: { Rand("Cum fac?", "Facturi, numerar, cheltuieli, TVA", simbol: "questionmark.circle") }.accessibilityIdentifier("cum-fac") }
                    Section { Button("Amintește-mi", systemImage: "bell") { aminteste(toate.filter { !e.esteGata($0) }) } } footer: { Text(stare ?? "Primești câte o notificare cu 7 zile și cu o zi înainte. Lista e pentru neplătitori de TVA, fără angajați.") }
                }.listRowBackground(Color.card)
            }
            .fondulListei().navigationTitle("Termene").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .primaryAction) { Button("Amintește-mi termenele", systemImage: "bell.badge") { aminteste(toate.filter { !e.esteGata($0) }) } } }
        }
    }
    private func aminteste(_ t: [Termen]) { Task { stare = depozit.cont.previzualizare ? "Aici sunt doar date de exemplu." : await Amintiri.programeaza(t) } }

    private struct LinieTermen: Identifiable { let id: String, data: Zi, termen: Termen?, factura: FacturaNetrimisa? }
    private struct Grupa: Identifiable { let titlu: String, randuri: [LinieTermen]; var id: String { titlu } }
    /// Ce arde acum, ce e luna aceasta și cea viitoare, apoi restul. Facturile netrimise au și ele termen.
    private func grupe(_ e: Evidenta) -> [Grupa] {
        let azi = depozit.azi
        let l = (depozit.termene.filter { !e.esteGata($0) }.map { LinieTermen(id: $0.cheie, data: $0.data, termen: $0, factura: nil) } + depozit.netrimise.map { LinieTermen(id: "f" + $0.id, data: $0.termen, termen: nil, factura: $0) }).sorted { ($0.data.numar, $0.id) < ($1.data.numar, $1.id) }
        let acum = l.filter { $0.data.numar - azi.numar <= 3 }, rest = l.filter { $0.data.numar - azi.numar > 3 }
        func luna(_ z: Zi) -> Int { z.an * 12 + z.luna }
        let curand = rest.filter { luna($0.data) == luna(azi) }, viitoare = rest.filter { luna($0.data) == luna(azi) + 1 }, incolo = rest.filter { luna($0.data) > luna(azi) + 1 }
        return [Grupa(titlu: "Acum", randuri: acum), Grupa(titlu: "Luna aceasta", randuri: curand), Grupa(titlu: "În \(Zi.luni[azi.luna % 12])", randuri: viitoare), Grupa(titlu: "Mai încolo", randuri: incolo)].filter { !$0.randuri.isEmpty }
    }
    @ViewBuilder private func rand(_ r: LinieTermen, _ e: Evidenta) -> some View {
        if let t = r.termen { NavigationLink { GhidTermen(termen: t) } label: { RandTermen(termen: t, azi: depozit.azi, evidenta: e) } }
        else if let f = r.factura {
            let z = f.termen.numar - depozit.azi.numar
            NavigationLink { FacturaDeschisa(id: f.id) } label: {
                HStack(spacing: 14) {
                    FilaZi(zi: f.termen, urgent: z <= 14)
                    VStack(alignment: .leading, spacing: 2) { Text("\(f.document) în e-Factura").font(.body.weight(.semibold)).foregroundStyle(Color.scris); Text(f.client).font(.subheadline).foregroundStyle(Color.stins) }
                    Spacer(minLength: 6); Chip(catMaiE(z), z <= 3 ? .urgent : .atentie)
                }.accessibilityElement(children: .combine)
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
                m.title = x.titlu; m.body = zile == 1 ? "Termenul este mâine." : "Mai sunt 7 zile, până pe \(x.data.text)."; m.sound = .default
                let tr = UNCalendarNotificationTrigger(dateMatching: DateComponents(year: z.an, month: z.luna, day: z.zi, hour: 9), repeats: false)
                if (try? await c.add(UNNotificationRequest(identifier: "\(x.fel.rawValue)-\(x.data.iso)-\(zile)", content: m, trigger: tr))) != nil { n += 1 }
            }
        }
        return "Am programat \(numarat(n, "o notificare", "notificări")). Apasă din nou dacă se schimbă lista."
    }
}
