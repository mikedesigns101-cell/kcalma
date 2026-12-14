package com.mikel.kcalma.dominio

import java.time.LocalDate
import kotlin.math.abs

/**
 * Puntos por hacer las cosas bien. Lógica pura: se calculan día a día a partir de lo que ya guarda la app,
 * solo desde la fecha en que se instaló esta versión. Los días cerrados (hasta ayer) los fija [tramo];
 * hoy cuenta en vivo.
 */
object Puntos {
    const val DOS_COMIDAS = 10
    const val EN_OBJETIVO = 15
    const val ENTRENO = 20
    const val ACTIVIDAD = 15
    const val PESARSE = 5
    const val MOVILIDAD = 5
    const val RACHA = 30
    /** Puntos de partida: el primer sobre es gratis. */
    const val BIENVENIDA = 100
    const val DIAS_RACHA = 7
    const val MARGEN_OBJETIVO = 0.10
    const val MIN_ACTIVIDAD_SEGUNDOS = 20 * 60L

    /** Lo hecho en un día. [actividadSegundos]: lo que duró la actividad con GPS más larga. */
    data class Dia(
        val comidas: Int = 0,
        val kcal: Double = 0.0,
        val entrenos: Int = 0,
        val actividadSegundos: Long = 0,
        val pesado: Boolean = false,
        val movilidad: Boolean = false,
    ) {
        val apuntado get() = comidas >= 1
    }

    /** Puntos de un día sin contar la racha. El objetivo de kcal solo puntúa en días cerrados. */
    fun puntosDia(d: Dia, objetivoKcal: Int, cerrado: Boolean): Int {
        var p = 0
        if (d.comidas >= 2) p += DOS_COMIDAS
        if (cerrado && objetivoKcal > 0 && d.apuntado && abs(d.kcal - objetivoKcal) <= objetivoKcal * MARGEN_OBJETIVO) p += EN_OBJETIVO
        if (d.entrenos >= 1) p += ENTRENO
        if (d.actividadSegundos >= MIN_ACTIVIDAD_SEGUNDOS) p += ACTIVIDAD
        if (d.pesado) p += PESARSE
        if (d.movilidad) p += MOVILIDAD
        return p
    }

    /** Puntos ganados entre [desde] y [hasta] (ambos incluidos) y la racha de días apuntados al final. */
    data class Tramo(val puntos: Int, val racha: Int)

    /**
     * [rachaInicial]: racha con la que se llega a [desde]. Un [hoy] aún sin apuntar no rompe la racha.
     * Cada [DIAS_RACHA] días seguidos apuntando dan [RACHA] puntos.
     */
    fun tramo(desde: LocalDate, hasta: LocalDate, hoy: LocalDate, rachaInicial: Int, objetivoKcal: Int, datos: (LocalDate) -> Dia): Tramo {
        var total = 0
        var racha = rachaInicial
        var d = desde
        while (!d.isAfter(hasta)) {
            val dia = datos(d)
            total += puntosDia(dia, objetivoKcal, cerrado = d.isBefore(hoy))
            if (dia.apuntado) {
                racha++
                if (racha % DIAS_RACHA == 0) total += RACHA
            } else if (d != hoy) racha = 0
            d = d.plusDays(1)
        }
        return Tramo(total, racha)
    }
}
