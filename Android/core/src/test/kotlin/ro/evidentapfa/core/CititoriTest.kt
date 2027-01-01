package ro.evidentapfa.core

import kotlin.test.*

class BonTest {
    private fun b(vararg l: String) = BonCitit.dinLinii(l.toList())
    @Test fun bon() {
        val b = b("PETROL VEST SRL", "CIF: RO1590082", "MOTORINA 280,00", "SUBTOTAL 281,00", "TOTAL TVA 48,60", "TOTAL LEI 280,00", "CIF CLIENT: 14399840", "DATA: 17-12-2026 ORA: 10:22")
        assertEquals(BonCitit("PETROL VEST SRL", "RO1590082", null, lei(280), Zi(2026, 12, 17), tva = Bani(4_860)), b); assertNull(b("ceva", "99-99-2026").data)
        val f = BonCitit.dinFragmente(listOf(Fragment("1.045,20", .8, .502, .02), Fragment("TOTAL", .1, .5, .02), Fragment("Magazin SRL", .3, .1, .02)))
        assertEquals(Bani(104_520), f.total); assertEquals("Magazin SRL", f.furnizor)
    }
    @Test fun facturaInEngleza() {
        val b = b("23:05 5G", "X Invoice-AB12CD34-0007.pdf", "Invoice AI", "Invoice number AB12CD34-0007", "Date of issue November 23, 2026", "Date due December 1, 2026", "Exemplu Ireland, Limited Bill to", "6th Floor, Example House Ana",
            "Ireland ana@exemplu.ro", "support@exemplu.com RO TIN 12345674", "IE VAT IE1234567AB", "€6.05 due November 23, 2026", "Description Qty Unit price Tax Amount", "Prepaid usage 1 €5.00 21% €5.00", "Subtotal €5.00", "Total excluding tax €5.00",
            "VAT - Romania (21% on €5.00) €1.05", "Total €6.05", "Amount due €6.05")
        assertEquals(listOf<Any?>("Exemplu Ireland, Limited", "AB12CD34-0007", Bani(605), "EUR", Zi(2026, 11, 23), Origine.ue, Bani(105)), listOf(b.furnizor, b.numar, b.total, b.moneda, b.data, b.origine, b.tva))
    }
    /** Aceleași rânduri ca în FacturaTests din Swift. */
    @Test fun tvaulDePeFactura() {
        fun tva(vararg l: String) = b("Exemplu Ltd", *l).tva?.valoare
        for ((l, t) in listOf(
            listOf("VAT - Romania (21% on €100.00) €21.00", "Total €121.00") to 2_100L, listOf("MwSt. 19% 19,00 EUR", "Total 119,00 EUR") to 1_900L, listOf("19% USt 19,00", "Total 119,00 EUR") to 1_900L, listOf("IVA 22% 22,00", "Total 122,00 EUR") to 2_200L,
            listOf("BTW 21% 21,00", "Total 121,00 EUR") to 2_100L, listOf("GST 10.00", "Total 110.00 USD") to 1_000L, listOf("Sales tax $1.60", "Total $21.60") to 160L, listOf("Taxes 8.00", "Total $108.00") to 800L, listOf("TVA 21% 21,00", "Total 121,00") to 2_100L,
            listOf("Net 100.00 VAT 21.00", "Total 121.00 EUR") to 2_100L, listOf("VAT 19% 100.00 19.00 119.00", "Total 119.00 EUR") to 1_900L, listOf("VAT (21%)", "€21.00", "Total €121.00") to 2_100L,
            listOf("VAT included 21.00", "Total €121.00") to 2_100L, listOf("Total €121.00", "Includes VAT of €21.00") to 2_100L, listOf("VAT 27% 27.00", "Total 127.00 EUR") to 2_700L,
            listOf("VAT 19% 19.00", "VAT 7% 7.00", "Total VAT 26.00", "Total 226.00 EUR") to 2_600L, listOf("VAT €21.00 (RON 107.10)", "Total €121.00") to 2_100L)) assertEquals(t, tva(*l.toTypedArray()), "$l")
        for (l in listOf("VAT 0% 0.00", "VAT number IE 1234567.10", "VAT 21.00%", "VAT 21%", "Total excl. VAT 10.00", "Hosting incl. VAT 12.10", "Tax invoice 20.10", "Tax date 16.12.2026", "Taxi 12.00", "VAT 28.00", "VAT RON 20.00", "VAT 19% 19.00\nVAT 7% 7.00", "VAT 21.00\nReverse charge", "Reverse-charge: VAT 21.00"))
            assertNull(tva(*l.split("\n").toTypedArray(), "Total €121.00"), l)
        assertNull(tva("VAT 21.00"))
    }
    @Test fun totalulCuTVA() {
        for ((l, t) in listOf(
            // Totalul obișnuit are întâietate, ca înainte.
            listOf("TOTAL LEI 121,00", "TVA INCLUS IN TOTAL 21,00") to 12100L, listOf("Total EUR 121.00", "VAT included in total EUR 21.00") to 12100L, listOf("Total \$121.00", "Total includes VAT of \$21.00") to 12100L, listOf("Total amount 119.00", "Total amount includes 19% VAT: 19.00") to 11900L, listOf("Total cu TVA 21% 121,00", "Total cu TVA 11% 111,00", "TOTAL 232,00 lei") to 23200L, listOf("Total cu TVA 1.210,00", "Avans incasat 210,00", "TOTAL 1.000,00 lei") to 100000L, listOf("Total cu TVA 60,50", "Total cu TVA 60,50", "TOTAL 121,00 lei") to 12100L, listOf("TOTAL cu TVA 99,95", "Rotunjire 0,05", "TOTAL 100,00") to 10000L,
            listOf("Total (incl. VAT) €121.00") to 12_100L, listOf("Total 100,00", "MwSt 19,00", "Total inkl. MwSt 119,00 EUR") to 11_900L, listOf("TOTAL (TVA inclus) 121,00") to 12_100L, listOf("Total cu TVA 121,00") to 12_100L, listOf("Total €121.00 (incl. 21.00% VAT €21.00)") to 12_100L, listOf("Total incl. VAT", "€121.00") to null,
            listOf("Subtotal incl. VAT 50.00", "Total 60.00") to 6_000L, listOf("Total excl. VAT 100.00", "Total 121.00") to 12_100L, listOf("Total VAT 21.00", "Total 121.00") to 12_100L, listOf("Total incl. VAT 121.00", "Amount due 21.00") to 2_100L,
            // Un cap de tabel nu e total, iar „TOTAL TVA” e doar TVA-ul.
            listOf("Denumire Cant Pret Total cu TVA", "Gazduire web 1 60,50", "Domeniu 1 60,50", "TOTAL 121,00 lei") to 12_100L, listOf("Description Qty Total (incl. VAT)", "Hosting 1 €60.50", "Backup 1 €60.50", "Total €121.00") to 12_100L,
            listOf("TOTAL LEI 121,00", "TOTAL TVA INCLUS 21,00") to 12_100L, listOf("TOTAL TVA INCLUS 21,00") to null)) assertEquals(t, b(*l.toTypedArray()).total?.valoare, "$l")
    }
    @Test fun facturaSUA() {
        val b = b("Receipt", "Receipt number 2211-9988", "Date paid Dec 3, 2026", "Example Labs, LLC", "United States", "EU372000000", "Amount paid $1,210.00")
        assertEquals(BonCitit("Example Labs, LLC", null, "2211-9988", lei(1_210), Zi(2026, 12, 3), "USD", Origine.afaraUE, platita = Zi(2026, 12, 3)), b)
    }
    @Test fun facturaRomaneasca() {
        val b = b("FACTURĂ", "Seria FF nr. 428031", "Data emiterii: 16.12.2026", "Furnizor: Găzduire Exemplu SRL", "CIF: RO1590082", "Client: Ana Marin PFA", "CIF: 14399840", "Subtotal 103,38", "Total TVA 21,71", "Total de plată 125,09 lei")
        assertEquals(listOf<Any?>("FF 428031", Bani(12_509), "RON", Zi(2026, 12, 16), "RO1590082", null), listOf(b.numar, b.total, b.moneda, b.data, b.cif, b.origine)); assertContains(b.furnizor!!, "Găzduire Exemplu SRL")
    }
    /** Registrul se ține după ziua plății, nu după data facturii. */
    @Test fun ziuaPlatii() {
        val b = b("FACTURĂ FF-431000", "Emisă la 2026-12-10", "Achitată la 2027-01-01", "Scadentă la 2026-12-25", "Furnizor Client", "Proiecte Exemplu SRL Ana Marin", "CUI RO1590082 CNP 0000000000000", "Total 19,74 RON")
        assertEquals(listOf<Any?>("FF-431000", Bani(1_974), Zi(2026, 12, 10), Zi(2027, 1, 1), "Proiecte Exemplu SRL", false), listOf(b.numar, b.total, b.data, b.platita, b.furnizor, b.ziuaPlatiiLipseste))
        for ((t, z) in listOf("De achitat la 25.12.2026" to null, "Neachitată la 25.12.2026" to null, "Date paid December 3, 2026" to Zi(2026, 12, 3), "Plătit pe 3 ianuarie 2027" to Zi(2027, 1, 3))) assertEquals(z, b("Exemplu Ltd", t).platita, t)
        assertEquals(Zi(2026, 12, 3), b("Data plății", "03.12.2026").platita); assertTrue(b("FACTURA", "Data 03.12.2026").ziuaPlatiiLipseste); assertFalse(b("BON FISCAL", "03.12.2026").ziuaPlatiiLipseste)
        for ((t, n) in listOf("Factură FF 431000" to "FF 431000", "Factura fiscală #2211" to "2211", "Factura din 2026" to null, "Invoice June 2026" to null, "Factura 10.12.2026" to null, "Factura pe 12 luni" to null, "Invoice AI" to null)) assertEquals(n, b(t).numar, t)
    }
    @Test fun date() {
        for ((t, z) in listOf("23 decembrie 2026" to Zi(2026, 12, 23), "12/23/2026" to Zi(2026, 12, 23), "03/04/2026" to Zi(2026, 4, 3), "5 Noi 2026" to Zi(2026, 11, 5), "2026-01-09" to Zi(2026, 1, 9))) assertEquals(z, b(t).data, t)
        for (t in listOf("Marina 12 2026", "February 30, 2026", "Total 12 2026")) assertNull(b(t).data, t)
    }
    @Test fun curs() {
        val x = """<Body><Cube date="2026-12-18"><Rate currency="EUR">5.3000</Rate><Rate currency="HUF" multiplier="100">1.4576</Rate></Cube><Cube date="2026-12-21"><Rate currency="EUR">5.3493</Rate></Cube></Body>"""
        val v = CursBNR.bnr(x, "EUR", Zi(2026, 12, 20))!!   // duminică: cursul de vineri
        assertEquals(Zi(2026, 12, 18), v.data); assertEquals("5,3000", v.text)
        assertEquals(Bani(3_236), CursBNR.bnr(x, "EUR", Zi(2026, 12, 23))?.inLei(Bani(605))); assertEquals(Bani(1_458), CursBNR.bnr(x, "HUF", Zi(2026, 12, 18))?.inLei(lei(1_000)))
        for ((m, z) in listOf("EUR" to Zi(2026, 12, 17), "USD" to Zi(2026, 12, 23), "EUR" to Zi(2027, 2, 1))) assertNull(CursBNR.bnr(x, m, z))
        assertNull(CursBNR.bnr("<html>eroare</html>", "EUR", Zi(2026, 12, 23)))
        val y = "<Cube><Cube time='2026-12-22'><Cube currency='USD' rate='1.1700'/><Cube currency='HUF' rate='388.1'/><Cube currency='RON' rate='5.3489'/></Cube><Cube time='2026-12-21'><Cube currency='RON' rate='5.3000'/></Cube></Cube>"
        CursBNR.bce(y, "EUR", Zi(2026, 12, 23))!!.let { assertEquals("5,3489", it.text); assertFalse(it.oficial); assertEquals(Zi(2026, 12, 22), it.data) }
        assertEquals("4,5717", CursBNR.bce(y, "USD", Zi(2026, 12, 23))?.text); assertEquals("5,3000", CursBNR.bce(y, "EUR", Zi(2026, 12, 21))?.text); assertNull(CursBNR.bce("<html>", "EUR", Zi(2026, 12, 23))); assertNull(CursBNR.bce(y, "XXX", Zi(2026, 12, 23)))
    }
}

class ExtrasTest {
    private val ev = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun l(z: Zi, s: Long, p: String, d: String = "", r: String = "", m: String = "RON") = LinieExtras(z, Bani(s), m, p, d, r)
    private fun sume(x: String) = ExtrasBancar.citeste(x).map { it.suma }

    @Test fun camt() {
        val x = """<?xml version="1.0"?><ns:Document xmlns:ns="urn"><ns:Stmt><ns:Bal><ns:Amt Ccy="RON">999.00</ns:Amt></ns:Bal>
        <ns:Ntry><ns:NtryRef>1</ns:NtryRef><ns:Amt Ccy="RON">1250.5</ns:Amt><ns:CdtDbtInd>CRDT</ns:CdtDbtInd><ns:Sts>BOOK</ns:Sts><ns:BookgDt><ns:Dt>2026-12-03</ns:Dt></ns:BookgDt>
        <ns:NtryDtls><ns:TxDtls><ns:RltdPties><ns:Dbtr><ns:Nm>Popa &amp; Fiii SRL</ns:Nm></ns:Dbtr><ns:Cdtr><ns:Nm>Ana Marin PFA</ns:Nm></ns:Cdtr></ns:RltdPties><ns:RmtInf><ns:Ustrd>Factura MD-1</ns:Ustrd></ns:RmtInf></ns:TxDtls></ns:NtryDtls></ns:Ntry>
        <ns:Ntry><ns:Amt Ccy="RON">10.00</ns:Amt><ns:CdtDbtInd>DBIT</ns:CdtDbtInd><ns:Sts><ns:Cd>BOOK</ns:Cd></ns:Sts><ns:BookgDt><ns:DtTm>2026-12-04T10:00:00</ns:DtTm></ns:BookgDt><ns:AcctSvcrRef>R2</ns:AcctSvcrRef><ns:AddtlNtryInf>Comision plata</ns:AddtlNtryInf></ns:Ntry>
        <ns:Ntry><ns:Amt Ccy="RON">7.00</ns:Amt><ns:CdtDbtInd>DBIT</ns:CdtDbtInd><ns:Sts>PDNG</ns:Sts><ns:BookgDt><ns:Dt>2026-12-05</ns:Dt></ns:BookgDt></ns:Ntry></ns:Stmt></ns:Document>"""
        assertEquals(listOf(l(Zi(2026, 12, 3), 125_050, "Popa & Fiii SRL", "Factura MD-1", "1"), l(Zi(2026, 12, 4), -1_000, "", "Comision plata", "R2")), ExtrasBancar.citeste(x))
    }
    @Test fun mt940() {
        val x = ":20:START\r\n:60F:C261201RON1000,00\r\n:61:2612031203D125,09NTRFNONREF//B1\r\n:86:020?00Plata?20Factura 428?21031?32GAZDUIRE EXEMPLU?33 SRL\r\n:61:261204C2000,NTRFX//B2\r\n:86:Incasare client\r\n continuare\r\n:61:2612051205RC5,00NTRF//B3\r\n:62F:C261205RON1,00\r\n-"
        assertEquals(listOf(l(Zi(2026, 12, 3), -12_509, "GAZDUIRE EXEMPLU SRL", "Factura 428031", "B1"), l(Zi(2026, 12, 4), 200_000, "", "Incasare client continuare", "B2"), l(Zi(2026, 12, 5), -500, "", "", "B3")), ExtrasBancar.citeste(x))
    }
    @Test fun csv() {
        val a = ExtrasBancar.citeste("\uFEFFExtras de cont;;;\r\nIBAN;RO00;;\r\nData tranzacție;Descriere;Debit;Credit;Referință\r\n03.12.2026;\"Plată; \"\"OMV\"\" Cluj\";1.234,56;;A1\r\n04/12/2026;Încasare;;2.000,00;A2\r\nTotal;;1;2;\r\n")
        assertEquals(listOf(l(Zi(2026, 12, 3), -123_456, "", "Plată; \"OMV\" Cluj", "A1"), l(Zi(2026, 12, 4), 200_000, "", "Încasare", "A2")), a)
        val b = ExtrasBancar.citeste("Type,Started Date,Completed Date,Description,Amount,Fee,Currency,State\nCARD_PAYMENT,2026-12-01 10:00:00,2026-12-02 09:00:00,Anthropic,-32.36,0.50,RON,COMPLETED\nCARD_PAYMENT,2026-12-03 10:00:00,,X,-1.00,0.00,RON,PENDING\nTOPUP,2026-12-04 10:00:00,2026-12-04 10:00:00,Client,\"1,500.00\",0.00,EUR,COMPLETED\n")
        assertEquals(listOf(-3_236L, -50, 150_000).map(::Bani), b.map { it.suma }); assertEquals(Zi(2026, 12, 2), b[0].data); assertEquals("EUR", b[2].moneda)
        assertEquals(listOf(-10L, 20).map(::lei), sume("Data;Suma;D/C;Detalii\n01.12.2026;10,00;D;a\n01.12.2026;20,00;C;b\n"))
        assertTrue(assertFailsWith<EroareExtras> { sume("ceva\nfără tabel") }.formatNecunoscut); assertFalse(assertFailsWith<EroareExtras> { sume("Data;Debit;Credit\n") }.formatNecunoscut); assertFails { sume("") }
    }
    @Test fun propuneri() {
        val e = ev.incasare(Zi(2026, 12, 1), "MD-1", "Studio Nord SRL", lei(500), Mod.banca).first.plata(Zi(2026, 11, 1), "x", "Birou Exemplu S.R.L.", lei(77), Mod.banca, Categorie.chirie).first
        val p = ReguliExtras.propuneri(listOf(l(Zi(2026, 12, 3), 50_000, "Studio Nord"), l(Zi(2026, 12, 3), -1_000, "", "Comision administrare"), l(Zi(2026, 12, 4), -8_000, "BIROU EXEMPLU SRL"), l(Zi(2026, 12, 5), -90_000, "Marin Ana", "transfer"),
            l(Zi(2026, 12, 6), -3_236, "ANTHROPIC* CLAUDE"), l(Zi(2026, 12, 7), -4_500, "Magazin Oarecare"), l(Zi(2026, 12, 8), -100, "X", m = "EUR"), l(Zi(2026, 12, 9), 10_000, "Marin Ana"), l(Zi(2026, 12, 10), -100, "Statmarket")), e)
        val n = PropunereExtras.Stare.noua
        assertEquals(listOf(n, PropunereExtras.Stare.seamana, n, n, n, n, PropunereExtras.Stare.valuta, n, n), p.map { it.stare })
        assertEquals(listOf(Categorie.comisioane, Categorie.altele, Categorie.chirie, Categorie.retragere, Categorie.software, Categorie.altele, Categorie.altele, Categorie.retragere, Categorie.altele), p.map { it.categorie })
        assertEquals(listOf(true, true, true, true, true, false, false, true, false), p.map { it.sigura }); assertEquals(Origine.ue, p[4].origine); assertFalse(p[7].esteVenit)
        // Partea folosită în activitate se ține minte.
        val o = ev.plata(Zi(2026, 11, 1), "x", "Orange Romania", lei(100), Mod.banca, Categorie.telefon, 60).first
        assertEquals(lei(120), o.importaExtras(ReguliExtras.propuneri(listOf(l(Zi(2026, 12, 1), -10_000, "ORANGE ROMANIA SA")), o)).situatie(2026).cheltuieliDeductibile)
    }
    @Test fun importDeDouaOri() {
        val linii = listOf(l(Zi(2026, 12, 3), -1_000, "A"), l(Zi(2026, 12, 3), -1_000, "A"), l(Zi(2026, 12, 4), 5_000, "B"))
        val p = ReguliExtras.propuneri(linii, ev)
        assertEquals(3, p.map { it.id }.toSet().size)
        var e = ev.importaExtras(p).importaExtras(p)
        assertEquals(3, e.registru.operatiuni.size); assertEquals(lei(30), e.situatie(2026).venitNet)
        assertTrue(ReguliExtras.propuneri(linii, e).all { it.stare == PropunereExtras.Stare.inRegistru })
        e.registru.operatiuni.let { assertTrue(it[0].cereFactura); assertEquals("Extras 12.2026", it[0].document); assertFalse(it[2].cereFactura) }
        // Același extras în alt format, cu altă referință: nu se dublează pe ascuns.
        assertTrue(ReguliExtras.propuneri(linii.map { it.copy(referinta = "alta${it.suma.valoare}") }, e).all { it.stare == PropunereExtras.Stare.seamana })
        e = e.incasare(Zi(2026, 12, 20), "F", "C", lei(9), Mod.banca).first.inchideLuna(2026, 11)
        assertEquals(listOf(PropunereExtras.Stare.lunaInchisa, PropunereExtras.Stare.seamana), ReguliExtras.propuneri(listOf(l(Zi(2026, 11, 2), -1, "Z"), l(Zi(2026, 12, 22), 900, "C")), e).map { it.stare })
    }
}

class OblioTest {
    private val gol = Evidenta(nume = "T", profil = Profil(Forma.pfa, Regim.real))
    private fun f(id: Int, nr: String, collects: String, extra: String = "") = """{"id":"$id","draft":"0","canceled":"0","seriesName":"FCT","number":"$nr","currency":"RON","total":"51.2700","client":{"name":"Client $id"}$extra${if (collects.isEmpty()) "" else ",\"collects\":$collects"}}"""
    private fun c(d: String, v: String, t: String = "Ordin de plata") = """{"issueDate":"$d","type":"$t","number":"OP 1","value":$v}"""
    private fun citeste(vararg f: String) = FacturaOblio.lista("""{"status":200,"statusMessage":"Success","data":[${f.joinToString(",")}]}""")
    private fun imp(x: List<FacturaOblio>, r: Registru = Registru()) = ImportOblio.din(x, r, 2026, Zi(2026, 12, 23))
    private fun ImportOblio.stari() = propuneri.map { it.stare }
    private val S = PropunereImport.Stare.noua

    @Test fun incasariPartiale() {
        val i = imp(citeste(f(1, "0126", "[${c("2026-03-02", "428.4")},${c("2026-02-01 10:00:00", "\"51.2700\"", "Chitanta")}]"), f(2, "0127", "[]")))
        assertEquals(listOf(5_127L, 42_840).map(::Bani), i.propuneri.map { it.suma }); assertEquals(listOf(Mod.numerar, Mod.banca), i.propuneri.map { it.mod }); assertEquals("FCT 0126", i.propuneri[0].document)
        assertEquals(1, i.neincasate); assertFalse(i.faraDetalii); assertEquals(Mod.banca, ImportOblio.mod("Bon fiscal card")); assertEquals(Mod.numerar, ImportOblio.mod("Bon fiscal"))
        assertEquals(listOf(lei(20)), imp(citeste(f(1, "1", "[${c("2025-12-31", "10")},${c("2026-01-01", "20")},${c("2026-12-24", "30")}]"))).propuneri.map { it.suma })
    }
    @Test fun nuImportaDeDouaOri() {
        val x = citeste(f(1, "1", "[${c("2026-03-02", "100")},${c("2026-03-02", "100")}]"))
        val p = imp(x).propuneri
        val e = gol.importa(p).importa(p)
        assertEquals(lei(200), e.situatie(2026).venitBrut); assertTrue(imp(x, Evidenta.dinJson(e.json()).registru).stari().all { it == PropunereImport.Stare.importata })
        assertEquals(listOf(PropunereImport.Stare.stornata, PropunereImport.Stare.importata), imp(x, e.storneaza(1, Zi(2026, 4, 1), "x").registru).stari())
    }
    @Test fun posibilDublu() {
        val x = citeste(f(1, "1", "[${c("2026-03-02", "100")}]"))
        assertEquals(listOf(PropunereImport.Stare.posibilDublu), imp(x, gol.incasare(Zi(2026, 3, 4), "x", "", lei(100), Mod.banca).first.registru).stari())
        // Modificată în Oblio după import; altă factură cu aceeași sumă rămâne nouă.
        val g = gol.importa(imp(x).propuneri).registru
        assertEquals(listOf(S, PropunereImport.Stare.posibilDublu), imp(citeste(f(1, "1", "[${c("2026-03-09", "100")}]"), f(2, "2", "[${c("2026-03-02", "100")}]")), g).stari())
        // A doua rată egală nu e dublură.
        assertEquals(listOf(PropunereImport.Stare.importata, S), imp(citeste(f(1, "1", "[${c("2026-03-02", "100")},${c("2026-04-02", "100")}]")), g).stari())
        // Două rate egale în aceeași zi, una scrisă de mână: a doua încă se poate alege.
        val w = citeste(f(1, "1", "[${c("2026-03-02", "100")},${c("2026-03-02", "100")}]")); fun Evidenta.rata() = incasare(Zi(2026, 3, 2), "FCT 1", "Client 1", lei(100), Mod.banca).first
        assertEquals(listOf(PropunereImport.Stare.importata, PropunereImport.Stare.posibilDublu), imp(w, gol.rata().registru).stari()); assertEquals(listOf(PropunereImport.Stare.importata, PropunereImport.Stare.importata), imp(w, gol.rata().rata().registru).stari())
    }
    @Test fun excluse() {
        val e = gol.inchideLuna(2026, 1)
        val i = imp(citeste(f(1, "1", "[${c("2026-01-05", "10")},${c("2026-02-05", "-10")},${c("0000-00-00", "10")}]"), f(2, "2", "{\"3\":${c("2026-02-05", "10")}}").replace("RON", "EUR"), f(3, "3", "[${c("2026-02-05", "10")}]").replace("\"canceled\":\"0\"", "\"canceled\":1")), e.registru)
        assertEquals(listOf(PropunereImport.Stare.lunaInchisa, PropunereImport.Stare.negativa, PropunereImport.Stare.valuta), i.stari()); assertEquals(1, i.necitite); assertEquals(e, e.importa(i.propuneri))
        assertTrue(imp(citeste(f(1, "1", ""))).faraDetalii); assertFails { citeste(f(1, "1", "\"?\"")) }; assertFails { citeste("{\"altceva\":1}") }
    }
    @Test fun eFacturaNetrimisa() {
        fun s(d: String, sent: String, cod: String) = ",\"issueDate\":\"$d\",\"einvoiceStatus\":{\"sent\":$sent,\"code\":$cod}"
        val n = FacturaNetrimisa.gaseste(citeste(f(1, "1", "[]", s("2026-12-18", "false", "0")), f(2, "2", "[]", s("2026-12-18", "true", "1")), f(3, "3", "[]", s("2026-12-18", "false", "-1")), f(4, "4", "[]"), f(5, "5", "[]", s("2026-09-01", "false", "0"))), Zi(2026, 12, 23))
        // Emisă vineri 18 decembrie; 25 și 26 sunt sărbători legale: termenul e luni, 28 decembrie.
        assertEquals(listOf("FCT 1" to Zi(2026, 12, 28)), n.map { it.document to it.termen })
    }
    @Test fun etichetaFurnizor() = assertEquals("Hartie Exact SRL", BonCitit.dinLinii(listOf("FACTURA seria HX nr. 4471", "Furnizor: Hartie Exact SRL", "TOTAL DE PLATA 1.210,00 lei")).furnizor)
}
