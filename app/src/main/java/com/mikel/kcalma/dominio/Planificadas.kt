package com.mikel.kcalma.dominio

import java.time.LocalDate

/** Qué hace un recordatorio de comida según lo que haya apuntado hoy en ella. */
enum class AvisoComida { AVISAR, CONFIRMAR, NADA }

/**
 * Lógica de «Planificar mañana»: las entradas planificadas se apuntan de antemano y no cuentan
 * en nada (totales, rachas, amigos, ajuste, competición) hasta que se confirman.
 */
object Planificadas {
    fun confirmadas(l: List<Entrada>): List<Entrada> = l.filter { !it.planificada }

    fun soloPlanificadas(l: List<Entrada>): List<Entrada> = l.filter { it.planificada }

    /** Totales de lo que de verdad se ha comido: las planificadas no suman. */
    fun totalComido(l: List<Entrada>): Nutrientes = confirmadas(l).fold(Nutrientes()) { s, e -> s + e.nutrientes }

    fun totalPlanificado(l: List<Entrada>): Nutrientes = soloPlanificadas(l).fold(Nutrientes()) { s, e -> s + e.nutrientes }

    /** Lo apuntado para una fecha futura es plan; lo de hoy o de antes, comido. Las fechas ISO se ordenan como texto. */
    fun esPlan(fecha: String, hoy: String = LocalDate.now().toString()): Boolean = fecha > hoy

    /** Mañana en formato aaaa-mm-dd. */
    fun manana(hoy: LocalDate = LocalDate.now()): String = hoy.plusDays(1).toString()

    /** Hay algo planificado en [comida] pendiente de confirmar. */
    fun hayPorConfirmar(l: List<Entrada>, comida: ComidaDia): Boolean = l.any { it.planificada && it.comida == comida }

    /**
     * Decisión del recordatorio de [comida]: nada si ya hay algo confirmado; «confirmar» si solo hay
     * planificadas; avisar de apuntarla si no hay nada.
     */
    fun avisoDe(delDia: List<Entrada>, comida: ComidaDia): AvisoComida {
        val deEsa = delDia.filter { it.comida == comida }
        return when {
            deEsa.any { !it.planificada } -> AvisoComida.NADA
            deEsa.any { it.planificada } -> AvisoComida.CONFIRMAR
            else -> AvisoComida.AVISAR
        }
    }
}
