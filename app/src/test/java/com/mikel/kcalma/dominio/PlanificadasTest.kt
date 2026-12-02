package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanificadasTest {
    private val arroz = Alimento("Arroz", kcal = 100.0)
    private fun e(c: ComidaDia, g: Double, plan: Boolean) = Entrada(0, "2026-12-03", c, arroz, g, Unidad.GRAMOS, g, plan)

    @Test fun lasPlanificadasNoSuman() {
        val l = listOf(e(ComidaDia.COMIDA, 100.0, false), e(ComidaDia.CENA, 200.0, true))
        assertEquals(100, Planificadas.totalComido(l).kcalInt)
        assertEquals(200, Planificadas.totalPlanificado(l).kcalInt)
        assertEquals(1, Planificadas.confirmadas(l).size)
    }

    @Test fun confirmarlasLasHaceContar() {
        val l = listOf(e(ComidaDia.COMIDA, 100.0, true)).map { it.copy(planificada = false) }
        assertEquals(100, Planificadas.totalComido(l).kcalInt)
    }

    @Test fun fechaFuturaEsPlan() {
        assertTrue(Planificadas.esPlan("2026-12-03", "2026-12-02"))
        assertFalse(Planificadas.esPlan("2026-12-02", "2026-12-02"))
        assertFalse(Planificadas.esPlan("2026-12-01", "2026-12-02"))
        assertEquals("2027-01-01", Planificadas.manana(LocalDate.of(2026, 12, 31)))
    }

    @Test fun avisoSegunLoApuntado() {
        val c = ComidaDia.COMIDA
        assertEquals(AvisoComida.AVISAR, Planificadas.avisoDe(emptyList(), c))
        assertEquals(AvisoComida.AVISAR, Planificadas.avisoDe(listOf(e(ComidaDia.CENA, 1.0, false)), c))
        assertEquals(AvisoComida.CONFIRMAR, Planificadas.avisoDe(listOf(e(c, 1.0, true)), c))
        assertEquals(AvisoComida.NADA, Planificadas.avisoDe(listOf(e(c, 1.0, true), e(c, 1.0, false)), c))
        assertEquals(AvisoComida.NADA, Planificadas.avisoDe(listOf(e(c, 1.0, false)), c))
    }

    @Test fun hayPorConfirmar() {
        assertTrue(Planificadas.hayPorConfirmar(listOf(e(ComidaDia.CENA, 1.0, true)), ComidaDia.CENA))
        assertFalse(Planificadas.hayPorConfirmar(listOf(e(ComidaDia.CENA, 1.0, true)), ComidaDia.COMIDA))
    }
}
