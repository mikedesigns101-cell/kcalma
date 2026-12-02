package com.mikel.kcalma.dominio

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Nivel del usuario. [volumen] multiplica las series (y las repeticiones por vuelta en EMOM, AMRAP y complex);
 * [descanso] multiplica los descansos: el principiante descansa más, el avanzado menos.
 */
enum class Nivel(val nombre: String, val volumen: Double, val descanso: Double) {
    PRINCIPIANTE("Principiante", 0.75, 1.25),
    INTERMEDIO("Intermedio", 1.0, 1.0),
    AVANZADO("Avanzado", 1.25, 0.85);

    /** El nivel de arriba, o null si ya es el más alto. */
    val siguiente get() = entries.getOrNull(ordinal + 1)
}

/** Cuánto se tarda en hacer una serie (sin contar el descanso). */
object Tiempos {
    /** Segundos por repetición, controlando la bajada y la subida. */
    const val SEG_POR_REP = 3.0

    /** Minutos de ejercicio entre los que se elige. */
    val MINUTOS = listOf(20, 30, 45, 60)

    /**
     * Segundos que dura una serie de [reps] repeticiones (o de [reps] segundos si el ejercicio es por tiempo).
     * Por lado, se hace dos veces. [ritmo] ajusta las repeticiones a lo que tarda de verdad el usuario; los isométricos no cambian.
     */
    fun segundosSerie(ej: Ejercicio?, reps: Int, ritmo: Double = 1.0): Int {
        val lados = if (ej?.porLado == true) 2 else 1
        return if (ej?.porTiempo == true) reps * lados else (reps * SEG_POR_REP * ritmo * lados).roundToInt()
    }
}

/** Mide cuánto tarda de verdad el usuario por repetición, para que «20 min de ejercicio» sean 20 minutos. */
object Calibracion {
    private const val MIN_SESIONES = 3
    private const val MIN_SERIES = 4

    /**
     * Ritmo del usuario respecto a la estimación base (1,0 = 3 s por repetición). Las series no guardan su hora,
     * así que por sesión se resta de la duración total el descanso programado de cada serie hecha, y lo que queda se
     * compara con la estimación. Mediana de las últimas 10 sesiones de series; con menos de 3, la estimación base.
     */
    fun ritmo(sesiones: List<Sesion>, rutinas: List<Rutina>): Double {
        val razones = sesiones.filter { it.terminada }.take(10).mapNotNull { s ->
            val r = rutinas.firstOrNull { it.id == s.rutinaId && it.formato == Formato.SERIES } ?: return@mapNotNull null
            val hechas = s.series.filter { it.hecha && it.reps > 0 }
            if (hechas.size < MIN_SERIES) return@mapNotNull null
            val descansos = hechas.sumOf { sr -> r.bloques.firstOrNull { it.ejercicio == sr.ejercicio }?.descanso ?: 90 }
            val real = (s.fin - s.inicio) / 1000.0 - descansos
            val estimado = hechas.sumOf { sr -> Tiempos.segundosSerie(Ejercicios.porId(sr.ejercicio), sr.reps) }
            if (real <= 0 || estimado <= 0) null else (real / estimado).coerceIn(0.5, 3.0)
        }
        if (razones.size < MIN_SESIONES) return 1.0
        val orden = razones.sorted()
        val mediana = if (orden.size % 2 == 1) orden[orden.size / 2] else (orden[orden.size / 2 - 1] + orden[orden.size / 2]) / 2
        return mediana.coerceIn(0.7, 2.0)
    }
}

/**
 * Ajusta las rutinas hechas al nivel y a los minutos que elige el usuario. Las suyas no se tocan.
 * Los minutos son lo que dura la sesión de verdad, con descansos (decisión de Mikel, 02/12/2026): 30 minutos de esfuerzo
 * puro serían unas 75 series, o un tabata de 90 rondas.
 */
object Escalado {
    private fun cinco(x: Double) = ((x / 5).roundToInt() * 5).coerceAtLeast(0)

    fun escalar(base: Rutina, nivel: Nivel, minutos: Int, ritmo: Double = 1.0): Rutina {
        val r = base.copy(ritmo = ritmo, escalada = true)
        val meta = minutos * 60
        return when (base.formato) {
            Formato.SERIES -> escalarSeries(r, nivel, meta)
            Formato.COMPLEJO -> {
                val bloques = r.bloques.map { b -> b.copy(repsMin = vol(b.repsMin, nivel), repsMax = vol(b.repsMax, nivel)) }
                val ronda = bloques.sumOf { b -> Tiempos.segundosSerie(Ejercicios.porId(b.ejercicio), b.repsMin, ritmo) }.coerceAtLeast(1)
                val pausa = cinco(base.pausa * nivel.descanso)
                // Rondas con su descanso (sin descanso tras la última) hasta llenar la sesión
                r.copy(bloques = bloques, rondas = ((meta + pausa).toDouble() / (ronda + pausa)).roundToInt().coerceIn(1, 40), pausa = pausa)
            }
            Formato.INTERVALOS -> {
                val pausa = (base.pausa * nivel.descanso).roundToInt().coerceAtLeast(1)
                r.copy(rondas = ((meta + pausa).toDouble() / (base.trabajo.coerceAtLeast(1) + pausa)).roundToInt().coerceIn(1, 150), pausa = pausa)
            }
            else -> r.copy(minutos = minutos, bloques = r.bloques.map { b -> if (b.repsMin > 0) b.copy(repsMin = vol(b.repsMin, nivel), repsMax = vol(b.repsMax, nivel)) else b })
        }
    }

    private fun vol(n: Int, nivel: Nivel) = if (n <= 0) n else (n * nivel.volumen).roundToInt().coerceAtLeast(1)

    /** Parte del volumen y el descanso del nivel y añade o quita series, una a una, hasta que la sesión entera (con descansos) dure lo más cerca posible de [meta] segundos. */
    private fun escalarSeries(r: Rutina, nivel: Nivel, meta: Int): Rutina {
        val descanso = r.bloques.map { cinco(it.descanso * nivel.descanso) }
        val inicial = r.bloques.map { (it.series * nivel.volumen).roundToInt().coerceAtLeast(1) }
        val tope = inicial.map { n -> maxOf(n, (10 * nivel.volumen).roundToInt()) }
        // Cada serie cuesta lo que dura más su descanso
        val serie = r.bloques.mapIndexed { i, b -> Tiempos.segundosSerie(Ejercicios.porId(b.ejercicio), (b.repsMin + b.repsMax) / 2, r.ritmo).coerceAtLeast(1) + descanso[i] }
        val n = inicial.toMutableList()
        fun trabajo() = n.indices.sumOf { n[it] * serie[it] } - (descanso.lastOrNull() ?: 0)
        repeat(400) {
            val t = trabajo()
            val i = when {
                t < meta -> n.indices.filter { n[it] < tope[it] }.minWithOrNull(compareBy({ n[it].toDouble() / inicial[it] }, { it }))
                t > meta -> n.indices.filter { n[it] > 1 }.maxWithOrNull(compareBy({ n[it].toDouble() / inicial[it] }, { -it }))
                else -> null
            } ?: return@repeat
            val nuevo = if (t < meta) t + serie[i] else t - serie[i]
            if (abs(nuevo - meta) >= abs(t - meta)) return@repeat
            n[i] += if (t < meta) 1 else -1
        }
        return r.copy(bloques = r.bloques.mapIndexed { i, b -> b.copy(series = n[i], descanso = descanso[i]) })
    }
}

/** Propone subir de nivel cuando el usuario completa todo durante varias semanas. Nunca lo hace solo. */
object Subida {
    const val SESIONES = 6
    private const val SEMANAS_MS = 21L * 24 * 3600 * 1000

    /** Series hechas de la sesión >= las previstas (en los formatos por tiempo, basta con haber hecho algo). */
    fun completa(s: Sesion, rutinas: List<Rutina>): Boolean {
        val r = rutinas.firstOrNull { it.id == s.rutinaId } ?: return false
        val hechas = s.series.count { it.hecha }
        return if (r.formato == Formato.SERIES) hechas >= r.totalSeries && hechas > 0 else hechas > 0
    }

    /**
     * El nivel al que subir: si en las últimas 3 semanas (o desde que dijo «ahora no», [descartada] en millis)
     * completó todas las series de al menos 6 sesiones. null si no toca o ya está en el más alto.
     */
    fun proponer(nivel: Nivel, sesiones: List<Sesion>, rutinas: List<Rutina>, ahora: Long, descartada: Long = 0): Nivel? {
        val siguiente = nivel.siguiente ?: return null
        val desde = maxOf(ahora - SEMANAS_MS, descartada)
        val buenas = sesiones.count { it.terminada && it.inicio >= desde && it.inicio <= ahora && completa(it, rutinas) }
        return siguiente.takeIf { buenas >= SESIONES }
    }
}
