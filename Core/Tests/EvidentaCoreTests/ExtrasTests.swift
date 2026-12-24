import XCTest
@testable import EvidentaCore

final class ExtrasTests: XCTestCase {
    private var ev: Evidenta { Evidenta(nume: "Ana Marin PFA", profil: .init(forma: .pfa, regim: .real)) }

    func testCAMT() throws {
        let x = """
        <?xml version="1.0"?><ns:Document xmlns:ns="urn"><ns:Stmt><ns:Bal><ns:Amt Ccy="RON">999.00</ns:Amt></ns:Bal>
        <ns:Ntry><ns:NtryRef>1</ns:NtryRef><ns:Amt Ccy="RON">1250.5</ns:Amt><ns:CdtDbtInd>CRDT</ns:CdtDbtInd><ns:Sts>BOOK</ns:Sts><ns:BookgDt><ns:Dt>2026-12-03</ns:Dt></ns:BookgDt>
        <ns:NtryDtls><ns:TxDtls><ns:RltdPties><ns:Dbtr><ns:Nm>Popa &amp; Fiii SRL</ns:Nm></ns:Dbtr><ns:Cdtr><ns:Nm>Ana Marin PFA</ns:Nm></ns:Cdtr></ns:RltdPties><ns:RmtInf><ns:Ustrd>Factura MD-1</ns:Ustrd></ns:RmtInf></ns:TxDtls></ns:NtryDtls></ns:Ntry>
        <ns:Ntry><ns:Amt Ccy="RON">10.00</ns:Amt><ns:CdtDbtInd>DBIT</ns:CdtDbtInd><ns:Sts><ns:Cd>BOOK</ns:Cd></ns:Sts><ns:BookgDt><ns:DtTm>2026-12-04T10:00:00</ns:DtTm></ns:BookgDt><ns:AcctSvcrRef>R2</ns:AcctSvcrRef><ns:AddtlNtryInf>Comision plata</ns:AddtlNtryInf></ns:Ntry>
        <ns:Ntry><ns:Amt Ccy="RON">7.00</ns:Amt><ns:CdtDbtInd>DBIT</ns:CdtDbtInd><ns:Sts>PDNG</ns:Sts><ns:BookgDt><ns:Dt>2026-12-05</ns:Dt></ns:BookgDt></ns:Ntry></ns:Stmt></ns:Document>
        """
        let l = try ExtrasBancar.citeste(x)
        XCTAssertEqual(l.map(\.suma), [Bani(125_050), .lei(-10)]); XCTAssertEqual(l[0].partener, "Popa & Fiii SRL"); XCTAssertEqual(l[0].detalii, "Factura MD-1")
        XCTAssertEqual(l[1].data, Zi(2026, 12, 4)); XCTAssertEqual(l[1].referinta, "R2"); XCTAssertEqual(l[0].moneda, "RON")
    }
    func testMT940() throws {
        let x = ":20:START\r\n:60F:C261201RON1000,00\r\n:61:2612031203D125,09NTRFNONREF//B1\r\n:86:020?00Plata?20Factura 428?21031?32GAZDUIRE EXEMPLU?33 SRL\r\n:61:261204C2000,NTRFX//B2\r\n:86:Incasare client\r\n continuare\r\n:61:2612051205RC5,00NTRF//B3\r\n:62F:C261205RON1,00\r\n-"
        let l = try ExtrasBancar.citeste(x)
        XCTAssertEqual(l.map(\.suma), [Bani(-12_509), .lei(2_000), .lei(-5)]); XCTAssertEqual(l[0].partener, "GAZDUIRE EXEMPLU SRL")
        XCTAssertEqual(l[0].detalii, "Factura 428031"); XCTAssertEqual(l[1].detalii, "Incasare client continuare"); XCTAssertEqual(l[0].referinta, "B1")
    }
    func testCSVCuAntetDeBanca() throws {
        let x = "\u{FEFF}Extras de cont;;;\r\nIBAN;RO00;;\r\nData tranzacție;Descriere;Debit;Credit;Referință\r\n03.12.2026;\"Plată; \"\"OMV\"\" Cluj\";1.234,56;;A1\r\n04/12/2026;Încasare;;2.000,00;A2\r\nTotal;;1;2;\r\n"
        let l = try ExtrasBancar.citeste(x)
        XCTAssertEqual(l.map(\.suma), [Bani(-123_456), .lei(2_000)]); XCTAssertEqual(l[0].detalii, "Plată; \"OMV\" Cluj"); XCTAssertEqual(l[1].data, Zi(2026, 12, 4))
    }
    func testCSVInEngleza() throws {
        let x = "Type,Started Date,Completed Date,Description,Amount,Fee,Currency,State\nCARD_PAYMENT,2026-12-01 10:00:00,2026-12-02 09:00:00,Anthropic,-32.36,0.50,RON,COMPLETED\nCARD_PAYMENT,2026-12-03 10:00:00,,X,-1.00,0.00,RON,PENDING\nTOPUP,2026-12-04 10:00:00,2026-12-04 10:00:00,Client,\"1,500.00\",0.00,EUR,COMPLETED\n"
        let l = try ExtrasBancar.citeste(x)
        XCTAssertEqual(l.map(\.suma), [Bani(-3_236), Bani(-50), .lei(1_500)]); XCTAssertEqual(l[0].data, Zi(2026, 12, 2)); XCTAssertEqual(l[2].moneda, "EUR")
        XCTAssertEqual(try ExtrasBancar.citeste("Data;Suma;D/C;Detalii\n01.12.2026;10,00;D;a\n01.12.2026;20,00;C;b\n").map(\.suma), [.lei(-10), .lei(20)])
    }
    func testErori() {
        XCTAssertThrowsError(try ExtrasBancar.citeste("ceva\nfără tabel")) { XCTAssertEqual($0 as? EroareExtras, .formatNecunoscut) }
        XCTAssertThrowsError(try ExtrasBancar.citeste("Data;Debit;Credit\n")) { XCTAssertEqual($0 as? EroareExtras, .faraMiscari) }
        XCTAssertThrowsError(try ExtrasBancar.citeste(""))
    }
    private func l(_ z: Zi, _ s: Int64, _ p: String, _ d: String = "", _ r: String = "", _ m: String = "RON") -> LinieExtras { .init(data: z, suma: Bani(s), moneda: m, partener: p, detalii: d, referinta: r) }

    func testPropuneri() throws {
        var e = ev
        try e.incasare(data: Zi(2026, 12, 1), document: "MD-1", explicatie: "Studio Nord SRL", suma: .lei(500), mod: .banca)
        try e.plata(data: Zi(2026, 11, 1), document: "x", explicatie: "Birou Exemplu S.R.L.", suma: .lei(77), mod: .banca, categorie: .chirie)
        let p = ReguliExtras.propuneri([
            l(Zi(2026, 12, 3), 50_000, "Studio Nord"), l(Zi(2026, 12, 3), -1_000, "", "Comision administrare"), l(Zi(2026, 12, 4), -8_000, "BIROU EXEMPLU SRL"),
            l(Zi(2026, 12, 5), -90_000, "Marin Ana", "transfer"), l(Zi(2026, 12, 6), -3_236, "ANTHROPIC* CLAUDE"), l(Zi(2026, 12, 7), -4_500, "Magazin Oarecare"),
            l(Zi(2026, 12, 8), -100, "X", "", "", "EUR"), l(Zi(2026, 12, 9), 10_000, "Marin Ana"), l(Zi(2026, 12, 10), -100, "Statmarket"),
        ], evidenta: e)
        XCTAssertEqual(p.map(\.stare), [.noua, .seamana, .noua, .noua, .noua, .noua, .valuta("EUR"), .noua, .noua])
        XCTAssertEqual(p.map(\.categorie), [.comisioane, .altele, .chirie, .retragere, .software, .altele, .altele, .retragere, .altele])
        XCTAssertEqual(p.map(\.sigura), [true, true, true, true, true, false, false, true, false])
        XCTAssertEqual(p[4].origine, .ue); XCTAssertFalse(p[7].esteVenit)
    }
    func testProcentulSeTineMinte() throws {
        var e = ev
        try e.plata(data: Zi(2026, 11, 1), document: "x", explicatie: "Orange Romania", suma: .lei(100), mod: .banca, categorie: .telefon, procent: 60)
        try e.importaExtras(ReguliExtras.propuneri([l(Zi(2026, 12, 1), -10_000, "ORANGE ROMANIA SA")], evidenta: e))
        XCTAssertEqual(e.situatie(an: 2026).cheltuieliDeductibile, .lei(120))
    }
    func testImportDeDouaOri() throws {
        var e = ev
        let linii = [l(Zi(2026, 12, 3), -1_000, "A"), l(Zi(2026, 12, 3), -1_000, "A"), l(Zi(2026, 12, 4), 5_000, "B")]
        let p = ReguliExtras.propuneri(linii, evidenta: e); XCTAssertEqual(Set(p.map(\.id)).count, 3)
        try e.importaExtras(p); try e.importaExtras(p)
        XCTAssertEqual(e.registru.operatiuni.count, 3); XCTAssertEqual(e.situatie(an: 2026).venitNet, .lei(30))
        XCTAssertTrue(ReguliExtras.propuneri(linii, evidenta: e).allSatisfy { $0.stare == .inRegistru })
        XCTAssertTrue(e.registru.operatiuni[0].cereFactura); XCTAssertEqual(e.registru.operatiuni[0].document, "Extras 12.2026"); XCTAssertFalse(e.registru.operatiuni[2].cereFactura)
        // Același extras în alt format, cu altă referință: nu se dublează pe ascuns.
        let alt = linii.map { x in var y = x; y.referinta = "alta\(x.suma.valoare)"; return y }
        XCTAssertEqual(ReguliExtras.propuneri(alt, evidenta: e).map(\.stare), [.seamana, .seamana, .seamana])
        try e.incasare(data: Zi(2026, 12, 20), document: "F", explicatie: "C", suma: .lei(9), mod: .banca); e.inchideLuna(an: 2026, luna: 11)
        XCTAssertEqual(ReguliExtras.propuneri([l(Zi(2026, 11, 2), -1, "Z"), l(Zi(2026, 12, 22), 900, "C")], evidenta: e).map(\.stare), [.lunaInchisa, .seamana])
    }
}
