/// Ce se ține minte din factura unui furnizor din străinătate, la adăugarea sau la corectarea plății.
public struct FacturaStraina: Equatable, Sendable {
    public let valuta: Valuta?
    /// În lei, cum se dă mai departe la `plata` și `modificaPlata`.
    public let tvaFactura: Bani?
    /// Ce îi spui omului sub formular.
    public let avertisment: String?
    init(_ valuta: Valuta?, _ tvaFactura: Bani?, _ avertisment: String? = nil) { self.valuta = valuta; self.tvaFactura = tvaFactura; self.avertisment = avertisment }

    /// Ziua până la care se caută cursul pentru D301: cea dinaintea facturii sau a plății, care a fost prima (norme, pct. 35). Suma din registru rămâne la cursul din ziua plății.
    public static func ziuaCursului(dataFacturii: Zi, dataPlatii: Zi) -> Zi { min(dataFacturii, dataPlatii).plus(-1) }

    /// Data facturii, cât omul nu a scris-o el. `veche` e plata care se corectează: o factură citită, cu valută, rămâne la ziua ei; altfel urmează `dataPlatii`.
    public static func dataFacturii(veche: Operatiune?, dataPlatii: Zi) -> Zi { veche?.dataFactura ?? (veche?.valuta != nil ? veche?.data : nil) ?? dataPlatii }

    /// `suma` e în lei, cea din registru; `sumaFacturii` și `tva` sunt în `moneda` facturii. Fără sumă în valută, `tva` e în lei.
    /// `curs` e cel din `ziuaCursului`, `nil` dacă nu a venit sau dacă ziua nu s-a schimbat. `veche` e plata care se corectează.
    /// Un TVA prea mare ajunge la registru, care îl refuză.
    public static func din(suma: Bani, sumaFacturii: Bani?, moneda: String, curs: CursBNR?, tva: Bani?, ziuaCursului: Zi, veche: Operatiune? = nil) -> FacturaStraina {
        let t = tva.flatMap { $0 > .zero ? $0 : nil }
        guard let s = sumaFacturii, s > .zero, moneda != "RON" else { return FacturaStraina(nil, t) }
        func cu(_ c: CursBNR) -> Valuta? { let v = Valuta(suma: s, moneda: moneda, curs: c.curs, unitati: c.unitati); return v.eBuna ? v : nil }
        // În formular intră doar cursul BNR. Dacă nu a venit, la corectare rămâne cel vechi.
        let nou = curs.flatMap { $0.oficial ? cu($0) : nil }, v = nou ?? veche?.valuta.flatMap { $0.eBuna && $0.suma == s && $0.moneda == moneda ? $0 : nil }
        let orientativ = v ?? curs.flatMap(cu), seamana = suma <= .zero || orientativ?.seamanaCu(suma) != false
        // Partea TVA-ului din plată e cea de pe factură, oricât a luat banca. Dacă suma e cu totul alta, TVA-ul se trece în lei cu cursul facturii.
        let lei = t.map { t in t >= s ? max(t, suma) : seamana ? t.ori(suma.valoare, din: s.valoare) : Valuta(suma: t, moneda: moneda, curs: orientativ!.curs, unitati: orientativ!.unitati).inLei }
        let avertisment: String? = if !seamana { TexteTVA.nuSeamana } else if v == nil { TexteTVA.faraCurs }
            else if nou == nil, let veche, ziuaCursului != Self.ziuaCursului(dataFacturii: veche.ziuaFacturii, dataPlatii: veche.data) { TexteTVA.cursVechi } else { nil }
        return FacturaStraina(seamana ? v : nil, lei, avertisment)
    }
}
