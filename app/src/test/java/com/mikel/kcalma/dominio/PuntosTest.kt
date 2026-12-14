package com.mikel.kcalma.dominio

import com.mikel.kcalma.dominio.Puntos.Dia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PuntosTest {
    private val hoy = LocalDate.of(2026, 12, 14)

    @Test fun diaCompletoCerrado() {
        val d = Dia(comidas = 3, kcal = 2000.0, entrenos = 2, actividadSegundos = 1500, pesado = true, movilidad = true)
        assertEquals(10 + 15 + 20 + 15 + 5 + 5, Puntos.puntosDia(d, 2000, cerrado = true))
    }

    @Test fun objetivoSoloAlCerrarYConMargen() {
        assertEquals(10, Puntos.puntosDia(Dia(comidas = 2, kcal = 2000.0), 2000, cerrado = false))
        assertEquals(25, Puntos.puntosDia(Dia(comidas = 2, kcal = 2200.0), 2000, cerrado = true))
        assertEquals(10, Puntos.puntosDia(Dia(comidas = 2, kcal = 2201.0), 2000, cerrado = true))
        assertEquals(10, Puntos.puntosDia(Dia(comidas = 2, kcal = 1799.0), 2000, cerrado = true))
    }

    @Test fun unaComidaNoPuntuaYActividadCortaTampoco() {
        assertEquals(0, Puntos.puntosDia(Dia(comidas = 1, kcal = 5000.0, actividadSegundos = 1199), 2000, cerrado = true))
    }

    @Test fun rachaDa30CadaSieteDias() {
        val datos = { _: LocalDate -> Dia(comidas = 1, kcal = 100.0) }
        val t = Puntos.tramo(hoy.minusDays(14), hoy.minusDays(1), hoy, 0, 2000, datos)
        assertEquals(60, t.puntos)
        assertEquals(14, t.racha)
    }

    @Test fun diaSinApuntarRompeLaRacha() {
        val falla = hoy.minusDays(3)
        val datos = { d: LocalDate -> if (d == falla) Dia() else Dia(comidas = 1) }
        val t = Puntos.tramo(hoy.minusDays(6), hoy.minusDays(1), hoy, 0, 2000, datos)
        assertEquals(0, t.puntos)
        assertEquals(2, t.racha)
    }

    @Test fun hoySinApuntarNoRompeLaRacha() {
        val t = Puntos.tramo(hoy, hoy, hoy, 6, 2000) { Dia() }
        assertEquals(6, t.racha)
        val t2 = Puntos.tramo(hoy, hoy, hoy, 6, 2000) { Dia(comidas = 1) }
        assertEquals(7, t2.racha)
        assertEquals(30, t2.puntos)
    }

    @Test fun sinDiasNoHayPuntos() {
        val t = Puntos.tramo(hoy, hoy.minusDays(1), hoy, 3, 2000) { Dia(comidas = 5) }
        assertEquals(0, t.puntos)
        assertEquals(3, t.racha)
    }
}
