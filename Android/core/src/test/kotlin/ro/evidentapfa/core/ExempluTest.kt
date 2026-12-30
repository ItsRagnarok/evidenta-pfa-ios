package ro.evidentapfa.core

import kotlin.test.*

class ExempluTest {
    @Test fun aceleasiSumeInOriceZi() {
        for ((z, n, v) in listOf(Triple(Zi(2026, 1, 1), 0, 0L), Triple(Zi(2026, 1, 5), 1, 0L), Triple(Zi(2026, 3, 12), 6, 3_600_000L), Triple(Zi(2026, 12, 31), 24, 14_400_000L))) {
            val o = Exemplu.evidenta(z).registru.operatiuni
            assertEquals(n, o.size); assertEquals(Bani(v), o.filter { it.fel.esteIncasare }.totalDe { it.suma }); assertTrue(o.all { it.data <= z })
        }
    }
}
