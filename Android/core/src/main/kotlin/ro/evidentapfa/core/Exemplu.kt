package ro.evidentapfa.core

/** O evidență inventată, pentru previzualizarea din administrare. Nu are nicio legătură cu un client. */
object Exemplu {
    fun evidenta(azi: Zi): Evidenta {
        var e = Evidenta(nume = "Ana Marin PFA", profil = Profil(Forma.pfa, Regim.real))
        for (l in 1..azi.luna) {
            val a = Zi(azi.an, l, 5); val b = Zi(azi.an, l, 12)
            if (a <= azi) e = e.plata(a, "CH-$l", "Chirie birou", Bani(120_000), Mod.banca, Categorie.chirie).first
            if (b <= azi) e = e.incasare(b, "EX-${10 + l}", "Studio Nord SRL", Bani(1_200_000), Mod.banca).first
        }
        return e
    }
}
