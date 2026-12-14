package com.mikel.kcalma.dominio

import com.mikel.kcalma.ui.componentes.Ic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class InsigniasTest {
    @Test fun catalogoCoherente() {
        assertEquals(Insignias.todas.size, Insignias.todas.map { it.id }.toSet().size)
        assertTrue(Insignias.todas.size in 28..32)
        Rareza.entries.forEach { r -> assertTrue(r.name, Insignias.todas.any { it.rareza == r }) }
        Insignias.todas.forEach { assertTrue(it.id, Ic.entries.any { ic -> ic.name == it.icono }) }
        assertEquals(100, Rareza.entries.sumOf { it.peso })
    }

    @Test fun rarezaSegunLosUmbrales() {
        assertEquals(Rareza.COMUN, Insignias.rarezaPara(0.0))
        assertEquals(Rareza.COMUN, Insignias.rarezaPara(59.99))
        assertEquals(Rareza.RARA, Insignias.rarezaPara(60.0))
        assertEquals(Rareza.RARA, Insignias.rarezaPara(87.99))
        assertEquals(Rareza.EPICA, Insignias.rarezaPara(88.0))
        assertEquals(Rareza.EPICA, Insignias.rarezaPara(97.99))
        assertEquals(Rareza.LEGENDARIA, Insignias.rarezaPara(98.0))
        assertEquals(Rareza.LEGENDARIA, Insignias.rarezaPara(99.99))
    }

    @Test fun distribucionCercaDeLoPrevisto() {
        val azar = Random(42)
        val n = 20_000
        val cuenta = Rareza.entries.associateWith { 0 }.toMutableMap()
        repeat(n) { val s = Insignias.sortear(azar, emptySet()); cuenta[s.insignia.rareza] = cuenta[s.insignia.rareza]!! + 1 }
        Rareza.entries.forEach { r ->
            val real = cuenta[r]!! * 100.0 / n
            assertEquals(r.name, r.peso.toDouble(), real, 1.5)
        }
    }

    @Test fun repetidaSeMarca() {
        val primera = Insignias.sortear(Random(7), emptySet())
        assertFalse(primera.repetida)
        val segunda = Insignias.sortear(Random(7), setOf(primera.insignia.id))
        assertEquals(primera.insignia, segunda.insignia)
        assertTrue(segunda.repetida)
    }

    @Test fun mismoAzarMismoResultado() {
        assertEquals(Insignias.sortear(Random(1), emptySet()), Insignias.sortear(Random(1), emptySet()))
    }
}
