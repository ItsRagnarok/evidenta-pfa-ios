package ro.evidentapfa.core

import kotlin.test.*

/** Ce a găsit controlul ecranelor Android în motor. Aceleași teste sunt în Swift, în ControlTests. */
class ControlTest {
    private val azi = Zi(2027, 1, 1)
    private var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
    private fun p(z: Zi, d: String, n: String, s: Long, sursa: String? = null, v: Valuta? = null): Int { val (x, i) = e.plata(z, d, n, Bani(s), Mod.banca, Categorie.software, origine = if (v == null) Origine.romania else Origine.ue, sursa = sursa, valuta = v); e = x; return i }

    /** „Sunt două plăți” ține și după ce luna se redeschide; o a treia e tot o copie. */
    @Test fun confirmateleNuSeSterg() {
        val a = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); val b = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); e = e.inchideLuna(2026, 12)
        assertEquals(setOf(b), e.dublate); e = e.repara(Reparatie.Bine("copie-$b")).redeschideLuna(2026, 10)
        assertTrue(e.copiiDeSters { false }.isEmpty()); assertTrue(e.copiiDeSters { it == b }.isEmpty()); assertTrue(e.dublate.isEmpty()); assertTrue(e.verifica(azi).isEmpty()); assertNotNull(e.registru.cu(a))
        val c = p(Zi(2026, 12, 3), "B 200", "Parcare SRL", 5_000); assertEquals(listOf(c), e.copiiDeSters { false }.map { it.id })
    }
    /** „E altă plată”, spus la adăugare, ajunge: verificarea nu mai întreabă, nici după ce cele două ajung în aceeași zi. */
    @Test fun altaPlataNuSeMaiIntreaba() {
        p(Zi(2026, 11, 3), "FF-431000", "Parcare SRL", 5_000); p(Zi(2027, 1, 1), "FF-431000", "Parcare SRL", 5_000); val c = p(Zi(2026, 12, 3), "FF-431000", "Parcare SRL", 5_000)
        assertEquals(2, e.verifica(azi).size); e = e.altaPlata(c); assertTrue(e.verifica(azi).isEmpty()); e = e.repara(Reparatie.Muta(c, Zi(2026, 11, 3))); assertTrue(e.copiiDeSters { false }.isEmpty())
    }
    /** Aceeași factură în euro, pusă în altă zi, are alt curs și altă sumă în lei. */
    @Test fun facturaInEuroPusaDeDouaOri() {
        fun v(curs: Long, s: Long = 12_100, m: String = "EUR") = Valuta(Bani(s), m, curs)
        val n = "Exemplu Ireland Limited"; val a = p(Zi(2026, 12, 10), "INV-118", n, 61_710, v = v(51_000))
        fun d(lei: Long, z: Zi, x: Pair<Bani, String>?) = e.registru.dublura(true, "INV 118", n, Bani(lei), z, valuta = x)?.fel
        assertEquals(Dublura.Fel.altaZi, d(61_650, azi, Bani(12_100) to "EUR")); assertEquals(Dublura.Fel.identica, d(61_650, Zi(2026, 12, 10), Bani(12_100) to "EUR"))
        // Altă sumă pe factură sau altă monedă: altă tranșă, chiar dacă în lei iese la fel.
        assertEquals(Dublura.Fel.altaSuma, d(61_710, azi, Bani(12_000) to "EUR")); assertEquals(Dublura.Fel.altaSuma, d(61_710, azi, Bani(12_100) to "USD")); assertEquals(Dublura.Fel.altaZi, d(61_710, azi, null)); assertEquals(Dublura.Fel.altaSuma, d(61_650, azi, null))
        val b = p(azi, "INV-118", n, 61_650, v = v(50_950)); p(Zi(2026, 11, 2), "INV-118", n, 61_710, v = v(50_000, 12_342)); assertEquals(listOf("repetata-$a-$b"), e.verifica(Zi(2027, 1, 2)).map { it.cheie })
    }
    /** Plata scrisă cu ziua facturii, plătită din bancă mai târziu, nu se bifează singură. */
    @Test fun extrasulDupaScrisDeMana() {
        fun stare(x: Evidenta, z: String, partener: String, detalii: String, suma: String = "123,45;") = ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n$z;$partener;$detalii;$suma;R1\n"), x).single().stare
        val noua = PropunereExtras.Stare.noua; val seamana = PropunereExtras.Stare.seamana; p(Zi(2026, 11, 20), "FF 77", "Hartie SRL", 12_345)
        // După numele partenerului, până la o lună; după numărul facturii din detalii, oricând în cursul anului.
        for ((z, partener, detalii) in listOf(Triple("28.11.2026", "Hartie S.R.L.", "plata"), Triple("21.12.2026", "HARTIE", "plata"), Triple("30.12.2026", "Alt Nume", "plata factura FF 77"), Triple("30.12.2026", "Alt Nume", "fact.ff77/20.11"), Triple("22.11.2026", "Alt Nume", "orice"))) assertEquals(seamana, stare(e, z, partener, detalii), "$z $detalii")
        for ((z, partener, detalii) in listOf(Triple("22.12.2026", "Hartie SRL", "plata"), Triple("30.12.2026", "Alt Nume", "factura FF 771"), Triple("28.11.2026", "Alt Nume", "card"))) assertEquals(noua, stare(e, z, partener, detalii), "$z $detalii")
        assertEquals(noua, stare(e, "28.11.2026", "Hartie SRL", "FF 77", "123,46;")); assertEquals(noua, stare(e, "28.11.2026", "Hartie SRL", "FF 77", ";123,45"))
        // Cea adusă din bancă luna trecută e alta, iar două mișcări nu se leagă de aceeași plată.
        val banca = e.copy(registru = Registru()).plata(Zi(2026, 11, 20), "Extras 11.2026", "Chirie SRL", Bani(12_345), Mod.banca, Categorie.chirie, sursa = "banca:x").first; assertEquals(noua, stare(banca, "15.12.2026", "Chirie SRL", "chirie"))
        assertEquals(listOf(seamana, noua), ReguliExtras.propuneri(ExtrasBancar.citeste("Data;Partener;Detalii;Debit;Credit;Referinta\n28.11.2026;Hartie SRL;a;123,45;;R1\n10.12.2026;Hartie SRL;b;123,45;;R2\n"), e).map { it.stare })
        // Clientul care plătește aceeași sumă în fiecare lună nu e o dublură.
        val client = e.incasare(Zi(2026, 11, 20), "AM 1", "Studio Nord SRL", Bani(50_000), Mod.banca).first; assertEquals(noua, stare(client, "18.12.2026", "Studio Nord SRL", "luna decembrie", ";500,00")); assertEquals(seamana, stare(client, "18.12.2026", "Studio Nord SRL", "factura AM 1", ";500,00"))
    }
    @Test fun inventarulSiLunile() {
        fun chei(z: Zi) = e.termeneDeAratat(z).map { it.cheie }.filter { it.startsWith("inventar") }
        val doua = listOf("inventar-2026-12-31", "inventar-2027-12-31")
        assertEquals(doua.drop(1), chei(azi), "fără nimic în 2026 nu e nimic de inventariat"); p(Zi(2026, 12, 3), "B 1", "Unu SRL", 100); assertEquals(doua, chei(azi)); assertEquals(doua, chei(Zi(2027, 5, 25))); assertEquals(doua.drop(1), chei(Zi(2027, 5, 26)))
        e = e.bifeaza(e.termeneDeAratat(azi)[0], true); assertEquals(doua.drop(1), chei(azi))
        assertTrue(e.sePoateInchide(2026, 12, azi)); assertFalse(e.sePoateInchide(2027, 1, azi)); assertFalse(e.sePoateInchide(2027, 6, azi)); e = e.inchideLuna(2026, 12); assertFalse(e.sePoateInchide(2026, 12, azi))
        assertEquals("Luna decembrie 2026 e închisă. O deschid din nou, cu cele de după ea, iar tu le închizi la loc când termini.", e.atentieDeschidere(2026, 12, azi)); assertNull(e.atentieDeschidere(2027, 1, azi))
    }
    /** Numărul de pe Acasă, lista din Plăți și verificarea vorbesc despre aceleași plăți. */
    @Test fun faraFactura() {
        val a = p(Zi(2025, 11, 3), "Extras 11.2025", "Unu SRL", 1_000, "banca:1"); val b = p(Zi(2026, 12, 3), "Extras 12.2026", "Doi SRL", 1_001, "banca:2")
        fun lipsa() = e.registru.operatiuni.filter { o -> e.lipsesteFactura(o) { false } }.map { it.id }
        fun lista() = FacturiSiPlati(e.registru, emptyList(), emptyList(), azi, { e.eVerificat("document-$it") }) { false }
        assertEquals(listOf(a, b), lipsa()); assertEquals(listOf(b, a), lista().platiFara.map { it.id }); e = e.repara(Reparatie.Bine("document-$a")); assertEquals(listOf(b), lipsa()); assertEquals(listOf(b), lista().platiFara.map { it.id })
        e = e.repara(Reparatie.Bine("document-$b")); assertTrue(lista().totulSePotriveste); assertTrue(e.verifica(azi).none { it.fel == Problema.Fel.faraDocument })
    }
    /** O copie mai veche, restaurată: următoarea operațiune nu primește numărul uneia dispărute. */
    @Test fun numerelePeCopie() {
        p(Zi(2026, 12, 3), "B 1", "Unu SRL", 100); val copie = Evidenta.dinJson(e.json()); p(Zi(2026, 12, 4), "B 2", "Doi SRL", 100); val c = p(Zi(2026, 12, 5), "B 3", "Trei SRL", 100); e = copie.inLocul(e.sterge(c))
        assertEquals(1, e.registru.operatiuni.size); e = Evidenta.dinJson(e.json()); assertEquals(c + 1, p(azi, "B 9", "Nou SRL", 100)); assertEquals(c + 2, copie.inLocul(e).plata(azi, "x1", "y", Bani(1), Mod.banca, Categorie.servicii).second)
    }
}
