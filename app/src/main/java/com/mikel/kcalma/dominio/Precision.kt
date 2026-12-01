package com.mikel.kcalma.dominio

import kotlin.math.abs
import kotlin.math.max

/** Lo que propuso la IA para un alimento del plato, para comparar luego con lo que dejó el usuario. */
data class PropuestaIA(
    val busqueda: String,
    /** Nombre que dio la IA. */
    val nombreIA: String,
    /** Gramos que estimó la IA, sin ningún ajuste. */
    val gramosIA: Double,
    /** Clave del alimento que se enseñó al usuario ([Precision.clave]). */
    val claveMostrada: String,
    /** Gramos que se enseñaron al usuario (con el ajuste de la comunidad o las unidades ya aplicados). */
    val gramosMostrados: Double,
    /** Kcal por 100 g que estimó la IA (0 si no las dio). */
    val kcalIA100: Double,
)

/** Un alimento del plato al confirmar: la propuesta (si venía de la IA) y lo que ha quedado. */
data class ItemFinal(val propuesta: PropuestaIA?, val alimento: Alimento, val gramos: Double)

/** Una corrección del usuario, lista para enviar: sin foto ni datos personales. */
data class Correccion(
    val busqueda: String,
    val nombreIA: String,
    val gramosIA: Double,
    val nombreFinal: String,
    val codigoFinal: String?,
    val generico: Boolean,
    val gramosFinales: Double,
)

/** Lo que la comunidad ha corregido de forma clara para una búsqueda de la IA. */
data class CorreccionGlobal(
    val busqueda: String,
    val nombre: String,
    val codigo: String?,
    val generico: Boolean,
    val moviles: Int,
    /** Factor a aplicar a los gramos de la IA, o null si no hay uno fiable. */
    val factor: Double?,
)

/** Lógica pura para acertar más con la cámara: correcciones de los usuarios, unidades y avisos. */
object Precision {
    const val MIN_MOVILES = 3
    const val FACTOR_MIN = 0.6
    const val FACTOR_MAX = 1.6

    /** Identidad de un alimento: su código de barras o, si no tiene, su nombre normalizado. */
    fun clave(a: Alimento): String = a.codigoBarras?.takeIf { it.isNotBlank() } ?: normalizar(a.nombre)

    /** Las correcciones del plato: solo de lo que propuso la IA y el usuario cambió de alimento o de gramos. */
    fun cambios(items: List<ItemFinal>): List<Correccion> = items.mapNotNull { i ->
        val p = i.propuesta ?: return@mapNotNull null
        if (p.busqueda.isBlank() || p.gramosIA < 1 || i.gramos < 1) return@mapNotNull null
        val cambioAlimento = clave(i.alimento) != p.claveMostrada
        val cambioGramos = abs(i.gramos - p.gramosMostrados) > max(5.0, p.gramosMostrados * 0.05)
        if (!cambioAlimento && !cambioGramos) return@mapNotNull null
        Correccion(
            p.busqueda.trim().take(60), p.nombreIA.trim().take(80), p.gramosIA, i.alimento.nombre.trim().take(80),
            i.alimento.codigoBarras?.takeIf { it.matches(Regex("[0-9]{6,14}")) }, i.alimento.generico, i.gramos,
        )
    }

    /** La corrección de la comunidad para [busqueda], si hay y la respaldan al menos [MIN_MOVILES] móviles. */
    fun elegirCorreccion(globales: Map<String, CorreccionGlobal>, busqueda: String): CorreccionGlobal? =
        globales[normalizar(busqueda)]?.takeIf { it.moviles >= MIN_MOVILES }

    /** El factor de gramos, acotado; null si no es un número, o si es casi 1 (no merece la pena tocar nada). */
    fun factorSeguro(f: Double?): Double? {
        if (f == null || f.isNaN() || f.isInfinite()) return null
        val c = f.coerceIn(FACTOR_MIN, FACTOR_MAX)
        return c.takeIf { abs(c - 1.0) >= 0.03 }
    }

    /**
     * Gramos que se enseñan: si la IA contó piezas («2 huevos») y el alimento tiene ración, unidades × ración, siempre que no
     * se aleje mucho de lo que estimó la IA; si no, los gramos de la IA por el factor de la comunidad (si lo hay).
     */
    fun gramosEstimados(unidades: Double?, racion: Double?, gramosIA: Double, factor: Double?): Double {
        if (unidades != null && unidades > 0 && unidades <= 20 && racion != null && racion >= 5) {
            val g = unidades * racion
            if (g in 1.0..2000.0 && g >= gramosIA / 3 && g <= gramosIA * 3) return g
        }
        return (gramosIA * (factorSeguro(factor) ?: 1.0)).coerceIn(1.0, 2000.0)
    }

    /** True si las cifras del item son raras para lo que es y conviene que el usuario las mire. */
    fun revisar(kcal100Elegido: Double, kcal100IA: Double, kcalItem: Double, estimado: Boolean): Boolean {
        if (kcalItem > 1500) return true
        if (estimado || kcal100IA < 5 || kcal100Elegido < 0) return false
        val razon = (kcal100Elegido + 1) / (kcal100IA + 1)
        return abs(kcal100Elegido - kcal100IA) > 80 && (razon > 2.5 || razon < 0.4)
    }
}
