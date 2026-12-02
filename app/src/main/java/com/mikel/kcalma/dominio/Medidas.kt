package com.mikel.kcalma.dominio

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Partes del cuerpo que se miden, en cm. */
enum class Zona(val nombre: String) {
    CINTURA("Cintura"), CADERA("Cadera"), PECHO("Pecho"), BRAZO("Brazo"), MUSLO("Muslo");

    /** Nombre de la columna en la tabla `medidas`. */
    val columna get() = name.lowercase()
}

/** Las medidas de un día: solo las zonas que se midieron ese día. */
data class Medida(val id: Long, val fecha: String, val valores: Map<Zona, Double>)

/** Una foto de progreso guardada en el almacenamiento interno de la app. */
data class Foto(val id: Long, val fecha: String, val fichero: String)

object Medidas {
    /** Lado mayor de las fotos guardadas. */
    const val LADO_FOTO = 1600
    const val CALIDAD_JPEG = 85

    /** Un valor de cm escrito a mano («84,5»): entre 10 y 250 cm, si no, null. */
    fun parsear(texto: String): Double? =
        texto.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 10.0..250.0 }

    /** La serie de una zona por fecha (de la más antigua a la más reciente), solo los días en que se midió. */
    fun serie(medidas: List<Medida>, zona: Zona): List<Pair<String, Double>> =
        medidas.sortedBy { it.fecha }.mapNotNull { m -> m.valores[zona]?.let { m.fecha to it } }

    /** Cambio desde la primera medida (negativo = ha bajado); null si hay menos de dos. */
    fun cambio(medidas: List<Medida>, zona: Zona): Double? =
        serie(medidas, zona).let { s -> if (s.size < 2) null else s.last().second - s.first().second }

    fun ultima(medidas: List<Medida>, zona: Zona): Double? = serie(medidas, zona).lastOrNull()?.second

    /** «−3 cm», «+1,5 cm» o «=» (si el cambio es menor de medio milímetro). */
    fun textoCambio(d: Double): String {
        val r = (abs(d) * 10).roundToInt() / 10.0
        if (r == 0.0) return "="
        return (if (d < 0) "−" else "+") + decimal(r) + " cm"
    }

    /** Une lo ya guardado de un día con lo nuevo: lo nuevo gana, lo no medido se queda. */
    fun fusionar(guardado: Map<Zona, Double>, nuevo: Map<Zona, Double>): Map<Zona, Double> = guardado + nuevo

    /** Factor de reducción para que el lado mayor no pase de [LADO_FOTO]; 1 si ya cabe. */
    fun escalaFoto(ancho: Int, alto: Int): Float = (LADO_FOTO.toFloat() / max(ancho, alto)).coerceAtMost(1f)

    /** Potencia de 2 para decodificar sin gastar memoria, dejando el lado mayor por encima de [LADO_FOTO]. */
    fun muestreo(ancho: Int, alto: Int): Int {
        var m = 1
        while (max(ancho, alto) / (m * 2) >= LADO_FOTO) m *= 2
        return m
    }

    /** Qué foto queda tras tocar [id] con [elegidas] ya elegidas (máximo dos; la tercera sustituye a la más antigua elegida). */
    fun alternar(elegidas: List<Long>, id: Long): List<Long> = when {
        id in elegidas -> elegidas - id
        elegidas.size >= 2 -> listOf(elegidas.last(), id)
        else -> elegidas + id
    }

    /** Próximo aviso mensual: el día 1 a esa hora; si ya pasó este mes, el del mes siguiente. */
    fun proximoAvisoMensual(ahora: LocalDateTime, hora: Int, minuto: Int): LocalDateTime {
        val este = ahora.toLocalDate().withDayOfMonth(1).atTime(LocalTime.of(hora, minuto))
        return if (este.isAfter(ahora)) este else este.plusMonths(1)
    }

    /** Días entre dos fechas aaaa-mm-dd, para poner pie a las fotos. */
    fun diasEntre(a: String, b: String): Long = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(a), LocalDate.parse(b))
}
