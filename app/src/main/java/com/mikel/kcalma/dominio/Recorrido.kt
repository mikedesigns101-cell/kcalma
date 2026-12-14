package com.mikel.kcalma.dominio

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Caminar, correr o ir en bici con GPS (D86-D88). [maxMs]: velocidad por encima de la cual un salto entre dos puntos
 * es un error del GPS. [zancada]: largo del paso como fracción de la altura (para no contar dos veces los pasos, D87).
 */
enum class TipoRecorrido(
    val nombre: String, val enCurso: String, val titulo: String, val emoji: String,
    val maxMs: Double, val porRitmo: Boolean, val zancada: Double,
) {
    CAMINAR("Caminar", "Caminando", "Caminata", "🚶", 4.0, true, 0.415),
    CORRER("Correr", "Corriendo", "Carrera", "🏃", 9.0, true, 0.65),
    BICI("Bici", "En bici", "Salida en bici", "🚴", 25.0, false, 0.0);

    companion object {
        fun de(nombre: String?): TipoRecorrido = entries.firstOrNull { it.name == nombre } ?: CAMINAR
    }
}

/** Un punto del GPS. [t] en milisegundos. [segmento] cambia al seguir tras una pausa: entre segmentos no se suma distancia ni tiempo. */
data class PuntoGps(val t: Long, val lat: Double, val lon: Double, val alt: Double?, val precision: Float, val segmento: Int = 0)

/** Un km del recorrido (el último puede ser más corto). */
data class Tramo(val km: Int, val metros: Double, val segundos: Long)

/**
 * Una actividad guardada. [segundos]: tiempo en movimiento acumulado hasta la última pausa;
 * [reanudado]: cuándo se siguió por última vez (null = en pausa o terminada).
 */
data class Recorrido(
    val id: Long, val tipo: TipoRecorrido, val inicio: Long, val fin: Long?,
    val segundos: Long, val metros: Double, val desnivel: Double, val kcal: Int, val esfuerzo: Int,
    val reanudado: Long? = null, val segmento: Int = 0,
) {
    val enCurso get() = fin == null
    val enPausa get() = fin == null && reanudado == null

    /** Tiempo en movimiento contando el tramo actual si no está en pausa. */
    fun segundosA(ahora: Long): Long = segundos + (reanudado?.let { ((ahora - it) / 1000).coerceAtLeast(0) } ?: 0)
}

object Recorridos {
    /** Peor precisión aceptada (metros). */
    const val PRECISION_MAX = 25f
    /** Por debajo de esta distancia el punto es el GPS temblando con el móvil quieto. */
    const val MOVIMIENTO_MIN = 3.0
    /** Correr o bici de al menos estos minutos cuentan como entreno en Amigos (D87). */
    const val MINUTOS_ENTRENO = 20

    private const val RADIO = 6_371_008.8

    /** Distancia en metros entre dos puntos (haversine). */
    fun metros(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val f1 = Math.toRadians(lat1)
        val f2 = Math.toRadians(lat2)
        val df = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val h = sin(df / 2) * sin(df / 2) + cos(f1) * cos(f2) * sin(dl / 2) * sin(dl / 2)
        return 2 * RADIO * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun metros(a: PuntoGps, b: PuntoGps) = metros(a.lat, a.lon, b.lat, b.lon)

    /** Distancia total, sin unir los segmentos separados por una pausa. */
    fun distancia(puntos: List<PuntoGps>): Double =
        puntos.zipWithNext().filter { (a, b) -> a.segmento == b.segmento }.sumOf { (a, b) -> metros(a, b) }

    /**
     * Si un punto nuevo vale: precisión de 25 m o mejor, que se haya movido algo y sin saltos imposibles
     * para el tipo de actividad (más rápido que [TipoRecorrido.maxMs] desde el último punto bueno).
     */
    fun aceptar(nuevo: PuntoGps, ultimo: PuntoGps?, tipo: TipoRecorrido): Boolean {
        if (nuevo.precision > PRECISION_MAX || nuevo.precision <= 0f) return false
        if (ultimo == null || ultimo.segmento != nuevo.segmento) return true
        val dt = (nuevo.t - ultimo.t) / 1000.0
        if (dt <= 0) return false
        val d = metros(ultimo, nuevo)
        if (d < MOVIMIENTO_MIN) return false
        return d / dt <= tipo.maxMs
    }

    /** Media móvil centrada: la altitud del GPS salta varios metros de un punto a otro. */
    fun suavizar(valores: List<Double>, ventana: Int = 5): List<Double> {
        if (valores.size < 3) return valores
        val r = ventana / 2
        return valores.indices.map { i ->
            val desde = (i - r).coerceAtLeast(0)
            val hasta = (i + r).coerceAtMost(valores.lastIndex)
            valores.subList(desde, hasta + 1).average()
        }
    }

    /**
     * Desnivel positivo en metros: altitudes suavizadas y solo se cuentan subidas de [umbral] metros o más
     * desde el último punto bajo (así el ruido de ±3 m no suma).
     */
    fun desnivel(altitudes: List<Double>, umbral: Double = 3.0): Double {
        val s = suavizar(altitudes)
        if (s.isEmpty()) return 0.0
        var ref = s.first()
        var total = 0.0
        for (a in s.drop(1)) {
            if (a - ref >= umbral) { total += a - ref; ref = a } else if (a < ref) ref = a
        }
        return total
    }

    fun desnivel(puntos: List<PuntoGps>): Double = desnivel(puntos.mapNotNull { it.alt })

    /** Segundos por km; null si aún no hay distancia para calcularlo. */
    fun ritmo(metros: Double, segundos: Long): Long? =
        if (metros < 20 || segundos <= 0) null else (segundos / (metros / 1000.0)).roundToLong()

    fun kmh(metros: Double, segundos: Long): Double = if (segundos <= 0) 0.0 else metros / segundos * 3.6

    /** Tiempo de cada km (interpolando el momento en que se cruza cada km). El último tramo, si tiene 50 m o más. */
    fun tramos(puntos: List<PuntoGps>): List<Tramo> {
        val out = mutableListOf<Tramo>()
        var dTramo = 0.0
        var tTramo = 0.0
        for ((a, b) in puntos.zipWithNext()) {
            if (a.segmento != b.segmento) continue
            var d = metros(a, b)
            var t = (b.t - a.t) / 1000.0
            while (dTramo + d >= 1000.0 && d > 0) {
                val falta = 1000.0 - dTramo
                val tParte = t * falta / d
                out += Tramo(out.size + 1, 1000.0, (tTramo + tParte).roundToLong())
                d -= falta; t -= tParte
                dTramo = 0.0; tTramo = 0.0
            }
            dTramo += d; tTramo += t
        }
        if (dTramo >= 50) out += Tramo(out.size + 1, dTramo, tTramo.roundToLong())
        return out
    }

    // ---------- Calorías y esfuerzo ----------

    // MET del Compendium of Physical Activities (2011) según la velocidad en km/h; entre dos valores se interpola
    private val metCaminar = listOf(2.0 to 2.0, 3.2 to 2.8, 4.0 to 3.0, 4.8 to 3.5, 5.6 to 4.3, 6.4 to 5.0, 7.2 to 7.0, 8.0 to 8.3)
    private val metCorrer = listOf(
        6.4 to 6.0, 8.0 to 8.3, 9.7 to 9.8, 10.8 to 10.5, 11.3 to 11.0, 12.1 to 11.8, 12.9 to 12.3,
        14.5 to 12.8, 16.1 to 14.5, 17.7 to 16.0, 19.3 to 19.0,
    )
    private val metBici = listOf(10.0 to 4.0, 17.5 to 6.8, 20.5 to 8.0, 23.5 to 10.0, 27.5 to 12.0, 32.0 to 15.8)

    private fun interpolar(tabla: List<Pair<Double, Double>>, x: Double): Double {
        if (x <= tabla.first().first) return tabla.first().second
        if (x >= tabla.last().first) return tabla.last().second
        val i = tabla.indexOfFirst { it.first >= x }
        val (x0, y0) = tabla[i - 1]
        val (x1, y1) = tabla[i]
        return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
    }

    /** MET según el tipo y la velocidad media (km/h). */
    fun met(tipo: TipoRecorrido, kmh: Double): Double = when (tipo) {
        TipoRecorrido.CAMINAR -> interpolar(metCaminar, kmh)
        TipoRecorrido.CORRER -> interpolar(metCorrer, kmh)
        TipoRecorrido.BICI -> interpolar(metBici, kmh)
    }

    /**
     * Calorías de subir [desnivel] metros. Caminar y correr: componente vertical de las ecuaciones del ACSM
     * (1,8 y 0,9 ml de O₂ por kg y metro subido; 5 kcal por litro). Bici: m·g·h con un 25 % de rendimiento.
     */
    fun kcalSubida(tipo: TipoRecorrido, desnivel: Double, pesoKg: Double): Double = when (tipo) {
        TipoRecorrido.CAMINAR -> 1.8 * desnivel * pesoKg / 1000 * 5
        TipoRecorrido.CORRER -> 0.9 * desnivel * pesoKg / 1000 * 5
        TipoRecorrido.BICI -> pesoKg * 9.81 * desnivel / (0.25 * 4184)
    }

    /**
     * kcal netas = (MET − 1) × peso × horas, más lo que cuesta el desnivel. Se resta 1 MET (estar en reposo) porque
     * el gasto del día ya cuenta el metabolismo basal: si no, una caminata larga se contaba de más (propuesta #19).
     */
    fun kcal(tipo: TipoRecorrido, metros: Double, segundos: Long, desnivel: Double, pesoKg: Double): Int {
        if (segundos <= 0) return 0
        val horas = segundos / 3600.0
        return ((met(tipo, kmh(metros, segundos)) - 1.0).coerceAtLeast(0.0) * pesoKg * horas + kcalSubida(tipo, desnivel, pesoKg)).roundToInt()
    }

    /**
     * Esfuerzo de 1 a 10 a partir del MET medio (calorías ÷ peso ÷ horas, que ya incluye el desnivel) y la duración:
     * raíz de los MET·minuto entre 10. Una caminata enérgica de 50 min da 5; correr una hora a 10 km/h, 8.
     */
    fun esfuerzo(kcal: Int, segundos: Long, pesoKg: Double): Int {
        if (segundos <= 0 || pesoKg <= 0) return 1
        val minutos = segundos / 60.0
        val metMedio = kcal / pesoKg / (segundos / 3600.0) + 1.0 // las kcal son netas: se suma el MET de reposo
        return sqrt(metMedio * minutos / 10).roundToInt().coerceIn(1, 10)
    }

    fun nombreEsfuerzo(e: Int): String = when {
        e <= 3 -> "Suave"
        e <= 6 -> "Moderado"
        else -> "Intenso"
    }

    // ---------- Integración con Hoy y Amigos (D87) ----------

    /** Pasos que da al caminar o correr esa distancia (por la altura del perfil). En bici, ninguno. */
    fun pasosEstimados(tipo: TipoRecorrido, metros: Double, alturaCm: Int): Long {
        if (tipo.zancada <= 0 || alturaCm <= 0) return 0
        return (metros / (alturaCm / 100.0 * tipo.zancada)).roundToLong()
    }

    /**
     * Ejercicio que se suma a lo que se puede comer hoy: las kcal de las actividades y, aparte, el extra por pasos
     * ([Actividad.suma]) calculado sin los pasos que ya se dieron caminando o corriendo en esas actividades.
     */
    fun ejercicioDelDia(perfil: Perfil, pasosHoy: Long?, deHoy: List<Recorrido>): Int {
        val pasosEnActividades = deHoy.sumOf { pasosEstimados(it.tipo, it.metros, perfil.alturaCm) }
        val porPasos = pasosHoy?.let { Actividad.suma(perfil, (it - pasosEnActividades).coerceAtLeast(0)) } ?: 0
        return porPasos + deHoy.sumOf { it.kcal }
    }

    /** Correr y bici de [MINUTOS_ENTRENO] minutos o más cuentan como entreno en Amigos; caminar no (ya cuenta en pasos). */
    fun cuentaComoEntreno(r: Recorrido): Boolean =
        !r.enCurso && r.tipo != TipoRecorrido.CAMINAR && r.segundos >= MINUTOS_ENTRENO * 60

    fun fecha(millis: Long, zona: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(millis).atZone(zona).toLocalDate()

    fun fechasEntreno(lista: List<Recorrido>, zona: ZoneId = ZoneId.systemDefault()): List<LocalDate> =
        lista.filter { cuentaComoEntreno(it) }.map { fecha(it.inicio, zona) }

    // ---------- Textos ----------

    /** "4,86" */
    fun km(metros: Double): String = String.format(java.util.Locale.US, "%.2f", metros / 1000).replace('.', ',')

    /** "52:30" o "1:02:30" */
    fun tiempo(segundos: Long): String {
        val s = segundos.coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        val ss = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%d:%02d".format(m, ss)
    }

    /** "10:48" (min/km) o "–:––" sin datos. */
    fun ritmoTexto(segPorKm: Long?): String = if (segPorKm == null || segPorKm > 99 * 60) "–:––" else "%d:%02d".format(segPorKm / 60, segPorKm % 60)

    /** "18,4" (km/h) */
    fun velocidadTexto(kmh: Double): String = String.format(java.util.Locale.US, "%.1f", kmh).replace('.', ',')

    /** Ritmo o velocidad según el tipo, con su unidad: ("10:48", "min/km") o ("18,4", "km/h"). */
    fun marcha(tipo: TipoRecorrido, metros: Double, segundos: Long): Pair<String, String> =
        if (tipo.porRitmo) ritmoTexto(ritmo(metros, segundos)) to "min/km" else velocidadTexto(kmh(metros, segundos)) to "km/h"
}
