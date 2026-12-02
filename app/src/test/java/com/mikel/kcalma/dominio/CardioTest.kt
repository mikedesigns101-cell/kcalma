package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardioTest {
    private fun rutina(id: String) = Rutinas.predefinidas.first { it.id == id }

    @Test fun `las rutinas de hiit existen y son intervalos`() {
        val r = RutinasCardio.hiit
        assertEquals(listOf("p_hiit_expres", "p_hiit_tabata", "p_hiit_bajo_impacto"), r.map { it.id })
        r.forEach { assertTrue(it.id, it in Rutinas.predefinidas); assertEquals(Formato.INTERVALOS, it.formato) }
        assertEquals(40 to 20, rutina("p_hiit_expres").let { it.trabajo to it.pausa })
        assertEquals(20 to 10, rutina("p_hiit_tabata").let { it.trabajo to it.pausa })
        assertEquals(45 to 15, rutina("p_hiit_bajo_impacto").let { it.trabajo to it.pausa })
    }

    @Test fun `solo usan ejercicios que existen y con su figura`() {
        RutinasCardio.hiit.flatMap { it.bloques }.forEach { assertNotNull(it.ejercicio, Ejercicios.porId(it.ejercicio)) }
        EjerciciosCardio.lista.forEach { assertTrue(it.id, it.pasos.size >= 3 && it.error.isNotBlank()) }
        assertEquals(Ejercicios.todos.size, Ejercicios.todos.map { it.id }.toSet().size)
        EjerciciosCardio.ids.forEach { assertNotNull(it, Ejercicios.porId(it)) }
    }

    @Test fun `el cardio de bajo impacto no tiene saltos`() {
        rutina("p_hiit_bajo_impacto").bloques.forEach {
            val e = Ejercicios.porId(it.ejercicio)!!
            assertFalse(it.ejercicio, it.ejercicio in EjerciciosCardio.conSaltos)
            assertFalse(it.ejercicio, e.patron == Patron.SALTO)
        }
    }

    @Test fun `escalan bien a 15 20 y 30 minutos`() {
        for (id in RutinasCardio.hiit.map { it.id }) for (nivel in Nivel.entries) for (min in listOf(15, 20, 30)) {
            val e = Escalado.escalar(rutina(id), nivel, min)
            val real = e.segundosTotales() / 60.0
            assertTrue("$id $nivel $min: $real", kotlin.math.abs(real - min) <= (e.trabajo + e.pausa) / 60.0 + 1.0)
            assertTrue(e.rondas >= 1)
        }
        // 20 min de HIIT exprés (40/20): 20 rondas a nivel intermedio
        assertEquals(20, Escalado.escalar(rutina("p_hiit_expres"), Nivel.INTERMEDIO, 20).rondas)
    }

    @Test fun `es cardio solo si todos los ejercicios lo son`() {
        RutinasCardio.hiit.forEach { assertTrue(it.id, esCardio(it)) }
        assertFalse(esCardio(rutina("p_torso")))
        assertFalse(esCardio(rutina("p_kb_tabata")))
        assertFalse(esCardio(rutina("p_torso").copy(bloques = emptyList())))
        assertTrue(cuentaComoEntrenoCardio(rutina("p_hiit_tabata"), 20))
        assertFalse(cuentaComoEntrenoCardio(rutina("p_hiit_tabata"), 19))
    }
}
