package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MovilidadTest {
    private val d0 = LocalDate.of(2026, 12, 2)

    @Test fun `hay entre 25 y 30 movimientos con ids distintos y los 5 niveles en cada zona`() {
        assertTrue(Movilidad.todos.size in 25..30)
        assertEquals(Movilidad.todos.size, Movilidad.todos.map { it.id }.toSet().size)
        ZonaMov.entries.forEach { z -> assertEquals(setOf(1, 2, 3, 4, 5), Movilidad.todos.filter { it.zona == z }.map { it.nivel }.toSet()) }
    }

    @Test fun `la zona rota cada dia y vuelve a los cuatro`() {
        val zonas = (0..3).map { Movilidad.zonaDe(d0.plusDays(it.toLong())) }
        assertEquals(4, zonas.toSet().size)
        assertEquals(Movilidad.zonaDe(d0), Movilidad.zonaDe(d0.plusDays(4)))
    }

    @Test fun `cualquier dia y nivel da de 6 a 8 pasos y unos 5 minutos`() {
        for (dia in 0L..40L) for (n in 1..5) {
            val s = Movilidad.sesion(n, d0.plusDays(dia))
            assertTrue("pasos ${s.pasos.size}", s.pasos.size in 6..8)
            assertTrue("segundos ${s.segundos} nivel $n dia $dia", s.segundos in 270..330)
            assertEquals(s.pasos.size, s.pasos.map { it.mov.id }.toSet().size)
            assertTrue(s.pasos.all { it.mov.nivel <= n })
            assertTrue(s.pasos.count { it.mov.nivel == n - 1 } <= 1 || n - 1 < 1 || s.pasos.count { it.mov.nivel < n } >= 1)
        }
    }

    @Test fun `la sesion es de la zona del dia y del nivel actual`() {
        val s = Movilidad.sesion(3, d0)
        assertEquals(Movilidad.zonaDe(d0), s.zona)
        assertTrue(s.pasos.any { it.mov.zona == s.zona && it.mov.nivel == 3 })
        assertTrue(s.pasos.count { it.mov.nivel == 2 } <= 1)
        assertEquals(s.pasos.map { it.mov.nivel }.sorted(), s.pasos.map { it.mov.nivel })
    }

    @Test fun `el cambio de lado cae a mitad solo en los movimientos por lado`() {
        val s = Movilidad.sesion(2, d0.plusDays(1))
        s.pasos.forEach { if (it.mov.porLado) assertEquals(it.segundos / 2, it.cambioDeLado) else assertEquals(null, it.cambioDeLado) }
        assertTrue(Movilidad.todos.any { it.porLado })
    }

    @Test fun `facil suma 2 bien 1 y me ha costado 0`() {
        val e = EstadoMov()
        assertEquals(2, Movilidad.alTerminar(e, Valoracion.FACIL, d0).sesionesEnNivel)
        assertEquals(1, Movilidad.alTerminar(e, Valoracion.BIEN, d0).sesionesEnNivel)
        assertEquals(0, Movilidad.alTerminar(e, Valoracion.COSTADO, d0).sesionesEnNivel)
    }

    @Test fun `con 6 puntos sube de nivel y con me ha costado no sube`() {
        var e = EstadoMov(nivel = 1, sesionesEnNivel = 5)
        assertEquals(1, Movilidad.alTerminar(e, Valoracion.COSTADO, d0).nivel)
        e = Movilidad.alTerminar(e, Valoracion.BIEN, d0)
        assertEquals(2, e.nivel); assertEquals(0, e.sesionesEnNivel)
        e = Movilidad.alTerminar(EstadoMov(1, 5), Valoracion.FACIL, d0)
        assertEquals(2, e.nivel); assertEquals(1, e.sesionesEnNivel)
    }

    @Test fun `no pasa del nivel 5`() {
        val e = Movilidad.alTerminar(EstadoMov(5, 5, d0, 3), Valoracion.FACIL, d0.plusDays(1))
        assertEquals(5, e.nivel)
        assertTrue(e.sesionesEnNivel <= Movilidad.PUNTOS_SUBIR)
    }

    @Test fun `una semana sin hacerla baja un nivel y nunca por debajo de 1`() {
        val e = EstadoMov(3, 4, d0, 5)
        assertEquals(3, Movilidad.alEmpezar(e, d0.plusDays(6)).nivel)
        val b = Movilidad.alEmpezar(e, d0.plusDays(7))
        assertEquals(2, b.nivel); assertEquals(0, b.sesionesEnNivel)
        assertEquals(1, Movilidad.alEmpezar(EstadoMov(1, 3, d0), d0.plusDays(30)).nivel)
        assertEquals(EstadoMov(), Movilidad.alEmpezar(EstadoMov(), d0))
    }

    @Test fun `la racha cuenta dias seguidos y se rompe`() {
        var e = Movilidad.alTerminar(EstadoMov(), Valoracion.BIEN, d0)
        assertEquals(1, e.racha)
        e = Movilidad.alTerminar(e, Valoracion.BIEN, d0)
        assertEquals(1, e.racha)
        e = Movilidad.alTerminar(e, Valoracion.BIEN, d0.plusDays(1))
        assertEquals(2, e.racha)
        e = Movilidad.alTerminar(e, Valoracion.BIEN, d0.plusDays(3))
        assertEquals(1, e.racha)
        assertEquals(1, Movilidad.rachaActual(e, d0.plusDays(4)))
        assertEquals(0, Movilidad.rachaActual(e, d0.plusDays(5)))
        assertEquals(0, Movilidad.rachaActual(EstadoMov(), d0))
    }
}
