package com.mikel.kcalma.dominio

/** Músculos del mapa del cuerpo. El nombre de la constante se guarda: no cambiarlo. */
enum class Musculo(val nombre: String) {
    PECHO("Pecho"), HOMBRO("Hombros"), BICEPS("Bíceps"), TRICEPS("Tríceps"), ANTEBRAZO("Antebrazo"),
    ABDOMEN("Abdomen"), OBLICUOS("Oblicuos"), CUADRICEPS("Cuádriceps"), ADUCTORES("Aductores"), GEMELOS("Gemelos"),
    TRAPECIO("Trapecio"), DORSAL("Espalda"), LUMBAR("Lumbar"), GLUTEO("Glúteos"), ISQUIOS("Isquios"),
}

enum class Material(val nombre: String) {
    BARRA("Barra"), MANCUERNAS("Mancuernas"), MAQUINA("Máquina"), POLEA("Polea"), KETTLEBELL("Kettlebell"), CUERPO("Peso corporal"),
}

/** Movimiento base de la figura animada: varios ejercicios comparten el mismo. */
enum class Patron {
    SWING, BISAGRA, SENTADILLA, GOBLET, ZANCADA, PRESS_BANCA, PRESS_VERTICAL, REMO, DOMINADA, JALON, CURL, TRICEPS,
    FLEXION, PLANCHA, CRUNCH, PUENTE, GEMELO, CURL_PIERNA, CLEAN, SNATCH, THRUSTER,
    ELEVACION, FONDOS, EXTENSION_PIERNA, ESCALADOR, SALTO,
    /** Cardio sin material (0.11). */
    TIJERA, PASO_TIJERA, RODILLAS, MARCHA, PATADA_GLUTEO, BOXEO, LATERAL,
    /** La pesa rodea la cabeza (0.13). */
    HALO,
    /** Solo de las rutinas de movilidad. */
    GATO, ROT_TORACICA, SENTADO, SENT_PROFUNDA, CIRCULO_BRAZOS, INCLINACION, PIERNA_BALANCEO, TOBILLO, ROT_SUELO,
}

/** Sección de la pestaña Entreno. */
enum class Seccion(val nombre: String) { GIMNASIO("Gimnasio"), KETTLEBELL("Kettlebell"), CASA("Casa") }

/** Cómo se hace una rutina: series con descanso, o por tiempo (cada minuto / máximas rondas / intervalos). */
enum class Formato(val nombre: String) { SERIES("Series"), EMOM("EMOM"), AMRAP("AMRAP"), INTERVALOS("Intervalos"), COMPLEJO("Complex") }

data class Ejercicio(
    /** Id estable: el historial lo usa para siempre. No cambiarlo nunca. */
    val id: String,
    val nombre: String,
    val material: Material,
    val patron: Patron,
    val principales: Set<Musculo>,
    val secundarios: Set<Musculo> = emptySet(),
    val pasos: List<Pair<String, String>> = emptyList(),
    val error: String = "",
    /** Cuánto sube el peso al progresar (kg). 0 = sin peso: se progresa en repeticiones. */
    val salto: Double = 2.5,
    /** Repeticiones por lado (zancadas, remo a una mano…). */
    val porLado: Boolean = false,
    /** Isométrico (plancha, colgarse…): las «repeticiones» de sus series son segundos. */
    val porTiempo: Boolean = false,
) {
    val conPeso get() = material != Material.CUERPO

    /** Creado por el usuario en este móvil (id «u_…»). Se puede editar y borrar. */
    val propio get() = id.startsWith(EjerciciosPropios.PREFIJO_PROPIO)

    /** Llegado de la comunidad (id «c_…»). No se edita; si está mal, se avisa. */
    val deComunidad get() = id.startsWith(EjerciciosPropios.PREFIJO_COMUNIDAD)

    /** Texto de un valor de serie: «45 s» si es por tiempo, «45» si son repeticiones. */
    fun valor(n: Int) = if (porTiempo) "$n s" else "$n"

    /** Rango de un bloque: «8–10» o «30–60 s»; un solo número si coinciden. */
    fun rango(min: Int, max: Int) = (if (min == max) "$min" else "$min–$max") + if (porTiempo) " s" else ""

    /** Lo máximo que se deja poner en un bloque (repeticiones o segundos). */
    val topeReps get() = if (porTiempo) 300 else 50
}

/** Un ejercicio dentro de una rutina. En EMOM/AMRAP, [repsMin] son las repeticiones de cada vuelta. */
data class BloqueRutina(
    val ejercicio: String,
    val series: Int = 3,
    val repsMin: Int = 8,
    val repsMax: Int = 10,
    val descanso: Int = 120,
)

data class Rutina(
    /** "p_…" las que vienen hechas; las del usuario, un número. */
    val id: String,
    val nombre: String,
    val seccion: Seccion,
    val bloques: List<BloqueRutina>,
    val formato: Formato = Formato.SERIES,
    /** EMOM/AMRAP: minutos totales. */
    val minutos: Int = 0,
    /** Días de la semana (1 = lunes … 7 = domingo). */
    val dias: Set<Int> = emptySet(),
    val descripcion: String = "",
    /** INTERVALOS: segundos de trabajo y de descanso de cada ronda, y número de rondas. COMPLEJO: rondas y descanso entre ellas. */
    val trabajo: Int = 20,
    val pausa: Int = 10,
    val rondas: Int = 8,
    /** Solo en pantalla, no se guarda: segundos por repetición respecto a la estimación base (calibrado con tus sesiones). */
    val ritmo: Double = 1.0,
    /** Solo en pantalla: una de las hechas ajustada a tu nivel y tu tiempo (no es una copia editada por el usuario). */
    val escalada: Boolean = false,
) {
    val predefinida get() = id.startsWith("p_")

    fun musculos(): Pair<Set<Musculo>, Set<Musculo>> {
        val ej = bloques.mapNotNull { Ejercicios.porId(it.ejercicio) }
        val p = ej.flatMap { it.principales }.toSet()
        return p to (ej.flatMap { it.secundarios }.toSet() - p)
    }

    /** Segundos de ejercicio de verdad, sin descansos (en EMOM y AMRAP, todo el tiempo cuenta). */
    fun segundosTrabajo(): Int = when (formato) {
        Formato.SERIES -> bloques.sumOf { b -> b.series * Tiempos.segundosSerie(Ejercicios.porId(b.ejercicio), (b.repsMin + b.repsMax) / 2, ritmo) }
        Formato.INTERVALOS -> rondas * trabajo
        Formato.COMPLEJO -> rondas * bloques.sumOf { b -> Tiempos.segundosSerie(Ejercicios.porId(b.ejercicio), b.repsMin, ritmo) }
        else -> minutos * 60
    }

    /** Segundos con los descansos entre series (o entre rondas); el último descanso no cuenta. */
    fun segundosTotales(): Int = when (formato) {
        Formato.SERIES -> segundosTrabajo() + bloques.sumOf { it.series * it.descanso } - (bloques.lastOrNull()?.descanso ?: 0)
        Formato.INTERVALOS -> (duracionIntervalos() / 1000).toInt()
        Formato.COMPLEJO -> segundosTrabajo() + (rondas - 1).coerceAtLeast(0) * pausa
        else -> minutos * 60
    }

    /** Minutos de ejercicio de verdad, sin descansos. */
    fun minutosEjercicio(): Int = (segundosTrabajo() + 59) / 60

    /** Minutos en total, con descansos. */
    fun minutosTotales(): Int = (segundosTotales() + 59) / 60

    /** Minutos en total (con descansos). */
    fun duracion(): Int = minutosTotales()

    /** Intervalos: milisegundos totales, con [PREPARACION] al principio y sin descanso tras la última ronda. */
    fun duracionIntervalos(): Long = PREPARACION + rondas * trabajo * 1000L + (rondas - 1).coerceAtLeast(0) * pausa * 1000L

    /** Intervalos: en qué punto está la sesión a los [ms] de empezar. */
    fun fase(ms: Long): Fase {
        if (ms < PREPARACION) return Fase(-1, Fase.Tipo.PREPARA, PREPARACION - ms, PREPARACION)
        if (ms >= duracionIntervalos()) return Fase(rondas, Fase.Tipo.FIN, 0, 1)
        val ciclo = (trabajo + pausa) * 1000L
        val t = ms - PREPARACION
        val ronda = (t / ciclo).toInt()
        val dentro = t % ciclo
        return if (dentro < trabajo * 1000L) Fase(ronda, Fase.Tipo.TRABAJA, trabajo * 1000L - dentro, trabajo * 1000L)
        else Fase(ronda, Fase.Tipo.DESCANSA, ciclo - dentro, pausa * 1000L)
    }

    companion object { const val PREPARACION = 5_000L }

    val totalSeries get() = bloques.sumOf { it.series }
}

/** Punto de una sesión de intervalos. [ronda] empieza en 0; [queda] y [largo] en milisegundos. */
data class Fase(val ronda: Int, val tipo: Tipo, val queda: Long, val largo: Long) {
    enum class Tipo { PREPARA, TRABAJA, DESCANSA, FIN }
    /** Rondas cuyo trabajo ya ha terminado. */
    val cerradas get() = when (tipo) { Tipo.PREPARA -> 0; Tipo.TRABAJA, Tipo.FIN -> ronda; Tipo.DESCANSA -> ronda + 1 }
}

/** Una serie apuntada. [fin] de la sesión = millis; 0 si no ha terminado. */
data class Serie(val ejercicio: String, val orden: Int, val kg: Double, val reps: Int, val hecha: Boolean = true)

data class Sesion(
    val id: Long,
    val rutinaId: String,
    val nombre: String,
    val inicio: Long,
    val fin: Long,
    val series: List<Serie>,
) {
    val terminada get() = fin > 0
}

/** Series de la última sesión terminada en la que se hizo [ej] (sin contar la sesión [sin]). Las de intervalos (reps 0) no cuentan. */
fun List<Sesion>.ultimasSeries(ej: String, sin: Long = -1): List<Serie> =
    firstOrNull { it.id != sin && it.terminada && it.series.any { s -> s.ejercicio == ej && s.hecha && s.reps > 0 } }
        ?.series?.filter { it.ejercicio == ej && it.hecha && it.reps > 0 } ?: emptyList()

/** Todas las series hechas de [ej] antes (sin la sesión [sin]). */
fun List<Sesion>.historial(ej: String, sin: Long = -1): List<Serie> =
    filter { it.id != sin }.flatMap { s -> s.series.filter { it.ejercicio == ej && it.hecha } }

/** Kilos totales movidos (kg × reps). */
fun Sesion.volumen(): Double = series.filter { it.hecha }.sumOf { it.kg * it.reps }
