package ro.evidentapfa.core

/** Ce se ține minte din factura unui furnizor din străinătate, la adăugarea sau la corectarea plății. */
data class FacturaStraina(val valuta: Valuta?, /** În lei, cum se dă mai departe la `plata` și `modificaPlata`. */ val tvaFactura: Bani?, /** Ce îi spui omului sub formular. */ val avertisment: String? = null) {
    companion object {
        /** Ziua până la care se caută cursul pentru D301: cea dinaintea facturii sau a plății, care a fost prima (norme, pct. 35). Suma din registru rămâne la cursul din ziua plății. */
        fun ziuaCursului(dataFacturii: Zi, dataPlatii: Zi) = minOf(dataFacturii, dataPlatii).plus(-1)

        /** Data facturii, cât omul nu a scris-o el. [veche] e plata care se corectează: o factură citită, cu valută, rămâne la ziua ei; altfel urmează [dataPlatii]. */
        fun dataFacturii(veche: Operatiune?, dataPlatii: Zi) = veche?.dataFactura ?: veche?.takeIf { it.valuta != null }?.data ?: dataPlatii

        /**
         * [suma] e în lei, cea din registru; [sumaFacturii] și [tva] sunt în [moneda] facturii. Fără sumă în valută, [tva] e în lei.
         * [curs] e cel din [ziuaCursului], null dacă nu a venit sau dacă ziua nu s-a schimbat. [veche] e plata care se corectează.
         * Un TVA prea mare ajunge la registru, care îl refuză.
         */
        fun din(suma: Bani, sumaFacturii: Bani?, moneda: String, curs: CursBNR?, tva: Bani?, ziuaCursului: Zi, veche: Operatiune? = null): FacturaStraina {
            val t = tva?.takeIf { it > Bani.zero }; val s = sumaFacturii?.takeIf { it > Bani.zero }
            if (s == null || moneda == "RON") return FacturaStraina(null, t)
            fun cu(c: CursBNR) = Valuta(s, moneda, c.curs, c.unitati).takeIf { it.eBuna }
            // În formular intră doar cursul BNR. Dacă nu a venit, la corectare rămâne cel vechi.
            val nou = curs?.takeIf { it.oficial }?.let(::cu); val v = nou ?: veche?.valuta?.takeIf { it.eBuna && it.suma == s && it.moneda == moneda }
            val orientativ = v ?: curs?.let(::cu); val seamana = suma <= Bani.zero || orientativ?.seamanaCu(suma) != false
            // Partea TVA-ului din plată e cea de pe factură, oricât a luat banca. Dacă suma e cu totul alta, TVA-ul se trece în lei cu cursul facturii.
            val lei = t?.let { if (it >= s) maxOf(it, suma) else if (seamana) it.ori(suma.valoare, s.valoare) else orientativ.copy(suma = it).inLei }
            return FacturaStraina(v.takeIf { seamana }, lei, when {
                !seamana -> TexteTVA.NU_SEAMANA
                v == null -> TexteTVA.FARA_CURS
                nou == null && veche != null && ziuaCursului != ziuaCursului(veche.ziuaFacturii, veche.data) -> TexteTVA.CURS_VECHI
                else -> null
            })
        }
    }
}
