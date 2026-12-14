package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Propuesta #21: el entrenador ajusta las calorías según lo que de verdad se entrena. */
class AjusteActividadTest {
    private val hoy = LocalDate.of(2026, 12, 14)
    private val perfil = Perfil(pesoKg = 80.0, diasEjercicio = 3)
    private val desdeHace = hoy.minusDays(60)

    /** [porSemana] días activos en cada una de las últimas 4 semanas. */
    private fun activos(porSemana: Int) = (0 until 4).flatMap { s -> (1..porSemana).map { hoy.minusDays((s * 7 + it).toLong()) } }.toSet()

    @Test
    fun entrenaMasDeLoDeclaradoSubeLasCalorias() {
        val p = Ajuste.porActividad(perfil, activos(5), desdeHace, hoy)
        assertNotNull(p)
        assertEquals(5, p!!.diasNuevos)
        assertEquals(5.0, p.diasReales, 0.01)
        assertTrue(p.kcalNueva > p.kcalActual)
    }

    @Test
    fun entrenaMenosBajaLasCalorias() {
        val p = Ajuste.porActividad(perfil.copy(diasEjercicio = 5), activos(2), desdeHace, hoy)
        assertEquals(2, p!!.diasNuevos)
        assertTrue(p.kcalNueva < p.kcalActual)
    }

    @Test
    fun diferenciaPequenaOPocoUsoNoPropone() {
        assertNull(Ajuste.porActividad(perfil, activos(4), desdeHace, hoy)) // 1 día de diferencia
        assertNull(Ajuste.porActividad(perfil, activos(6), hoy.minusDays(10), hoy)) // menos de 3 semanas de uso
        assertNull(Ajuste.porActividad(perfil.copy(kcalManual = 2000), activos(6), desdeHace, hoy))
    }
}
