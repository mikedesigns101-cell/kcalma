package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NivelTest {
    private fun hecha(id: String) = Serie(id, 0, 0.0, 10, true)
    private val torso = Rutinas.predefinidas.first { it.id == "p_torso" }

    @Test fun `segundos por serie`() {
        val sentadilla = Ejercicios.porId("sentadilla")!!
        assertEquals(30, Tiempos.segundosSerie(sentadilla, 10))
        assertEquals(60, Tiempos.segundosSerie(Ejercicios.porId("zancadas"), 10)) // por lado: el doble
        assertEquals(45, Tiempos.segundosSerie(Ejercicios.porId("plancha"), 45)) // isométrico: sus segundos
        assertEquals(45, Tiempos.segundosSerie(sentadilla, 10, 1.5))
        assertEquals(45, Tiempos.segundosSerie(Ejercicios.porId("plancha"), 45, 2.0)) // el ritmo no toca los isométricos
    }

    @Test fun `los isometricos estan marcados`() {
        listOf("plancha", "plancha_lateral", "colgado", "sentadilla_pared", "hollow", "superman").forEach {
            assertTrue(it, Ejercicios.porId(it)!!.porTiempo)
        }
        assertFalse(Ejercicios.porId("sentadilla")!!.porTiempo)
        assertEquals("30–60 s", Ejercicios.porId("plancha")!!.rango(30, 60))
        assertEquals("8–10", Ejercicios.porId("sentadilla")!!.rango(8, 10))
        assertEquals("45 s", Ejercicios.porId("plancha")!!.valor(45))
    }

    @Test fun `minutos de ejercicio y totales`() {
        val r = Rutina("x", "x", Seccion.CASA, listOf(BloqueRutina("sentadilla_libre", 4, 10, 10, 60), BloqueRutina("plancha", 2, 30, 30, 30)))
        assertEquals(4 * 30 + 2 * 30, r.segundosTrabajo())
        assertEquals(180 + 4 * 60 + 2 * 30 - 30, r.segundosTotales())
        assertEquals(3, r.minutosEjercicio())
        assertEquals(8, r.minutosTotales())
        assertTrue(r.minutosTotales() >= r.minutosEjercicio())
    }

    @Test fun `escalado llena los minutos de sesion con descansos`() {
        for (min in Tiempos.MINUTOS) {
            val e = Escalado.escalar(torso, Nivel.INTERMEDIO, min)
            assertTrue(e.escalada)
            // La sesión entera dura lo elegido, como mucho una serie con su descanso de diferencia
            assertTrue("$min -> ${e.segundosTotales()}", kotlin.math.abs(e.segundosTotales() - min * 60) <= 200)
            assertTrue(e.segundosTrabajo() < e.segundosTotales())
        }
        // 30 minutos de sesión son un entreno normal, no 50 series
        assertTrue(Escalado.escalar(torso, Nivel.INTERMEDIO, 30).totalSeries in 8..22)
        val a20 = Escalado.escalar(torso, Nivel.INTERMEDIO, 20)
        assertTrue(Escalado.escalar(torso, Nivel.INTERMEDIO, 45).totalSeries > a20.totalSeries)
    }

    @Test fun `el nivel cambia descansos y volumen`() {
        val p = Escalado.escalar(torso, Nivel.PRINCIPIANTE, 30)
        val a = Escalado.escalar(torso, Nivel.AVANZADO, 30)
        assertTrue(p.bloques[0].descanso > a.bloques[0].descanso)
        assertEquals(190, p.bloques[0].descanso) // 150 * 1,25 redondeado a 5
        assertTrue(p.minutosTotales() > p.minutosEjercicio())
        assertTrue(Escalado.escalar(torso, Nivel.PRINCIPIANTE, 60).totalSeries < Escalado.escalar(torso, Nivel.AVANZADO, 60).totalSeries)
    }

    @Test fun `escala rondas minutos e intervalos`() {
        val complex = Rutinas.predefinidas.first { it.id == "p_kb_complejo" }
        val c = Escalado.escalar(complex, Nivel.INTERMEDIO, 20)
        // La sesión entera (rondas y descansos) dura lo elegido, con margen de una ronda
        assertTrue("${c.rondas} ${c.segundosTotales()}", kotlin.math.abs(c.segundosTotales() - 1200) <= 200)
        val tabata = Rutinas.predefinidas.first { it.id == "p_kb_tabata" }
        // 20 s de trabajo y 10 de descanso: 20 minutos son 40 rondas, no 60
        assertEquals(40, Escalado.escalar(tabata, Nivel.INTERMEDIO, 20).rondas)
        assertEquals(45, Escalado.escalar(Rutinas.predefinidas.first { it.id == "p_kb_emom" }, Nivel.INTERMEDIO, 45).minutos)
        assertEquals(45, Escalado.escalar(Rutinas.predefinidas.first { it.id == "p_kb_amrap" }, Nivel.INTERMEDIO, 45).minutosEjercicio())
    }

    @Test fun `el escalado es estable`() {
        assertEquals(Escalado.escalar(torso, Nivel.INTERMEDIO, 30), Escalado.escalar(torso, Nivel.INTERMEDIO, 30))
    }

    private fun sesion(id: Long, ini: Long, dur: Long, n: Int, rutina: String = "p_casa_cuerpo") =
        Sesion(id, rutina, "x", ini, ini + dur * 1000, List(n) { Serie("sentadilla_libre", it, 0.0, 10, true) })

    @Test fun `calibracion con pocas sesiones deja la estimacion`() {
        assertEquals(1.0, Calibracion.ritmo(emptyList(), Rutinas.predefinidas), 0.0)
        assertEquals(1.0, Calibracion.ritmo(listOf(sesion(1, 0, 900, 5)), Rutinas.predefinidas), 0.0)
    }

    @Test fun `calibracion mide lo que tarda el usuario`() {
        // 5 series de 10 reps (30 s estimados cada una = 150 s) y 5 descansos de 60 s; la sesion dura 300 + 150 = 450 s
        val ss = (1L..4L).map { sesion(it, it * 100_000, 300 + 300, 5) }
        // trabajo real = 600 - 300 = 300 s frente a 150 estimados: ritmo 2,0
        assertEquals(2.0, Calibracion.ritmo(ss, Rutinas.predefinidas), 0.01)
    }

    @Test fun `subir de nivel con seis sesiones completas en tres semanas`() {
        val dia = 24L * 3600 * 1000
        val ahora = 100 * dia
        val r = Rutina("r", "r", Seccion.CASA, listOf(BloqueRutina("sentadilla_libre", 3, 10, 10, 60)))
        fun s(i: Int, hechas: Int, hace: Int) = Sesion(i.toLong(), "r", "r", ahora - hace * dia, ahora - hace * dia + 1000, List(hechas) { Serie("sentadilla_libre", it, 0.0, 10, true) })
        val seis = (1..6).map { s(it, 3, it * 3) }
        assertEquals(Nivel.AVANZADO, Subida.proponer(Nivel.INTERMEDIO, seis, listOf(r), ahora))
        assertNull(Subida.proponer(Nivel.AVANZADO, seis, listOf(r), ahora))
        assertNull(Subida.proponer(Nivel.INTERMEDIO, seis.dropLast(1), listOf(r), ahora)) // solo 5
        assertNull(Subida.proponer(Nivel.INTERMEDIO, seis.take(5) + s(9, 2, 4), listOf(r), ahora)) // una incompleta
        assertNull(Subida.proponer(Nivel.INTERMEDIO, seis.map { it.copy(inicio = it.inicio - 30 * dia, fin = it.fin - 30 * dia) }, listOf(r), ahora)) // fuera de 3 semanas
        assertNull(Subida.proponer(Nivel.INTERMEDIO, seis, listOf(r), ahora, descartada = ahora - dia)) // dijo «ahora no»
    }
}
