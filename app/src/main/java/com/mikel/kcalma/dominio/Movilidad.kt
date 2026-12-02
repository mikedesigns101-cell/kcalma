package com.mikel.kcalma.dominio

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Zona del cuerpo que se trabaja cada día; rotan por día. */
enum class ZonaMov(val nombre: String) {
    CADERA("Cadera"), ESPALDA_HOMBROS("Espalda y hombros"), TOBILLOS_PIERNAS("Tobillos y piernas"), CUERPO_ENTERO("Cuerpo entero"),
}

/**
 * Un movimiento de movilidad. [segundos] es la duración de base; si [porLado], la mitad es para cada lado
 * (a mitad hay un aviso de "cambia de lado"). [patron] elige la figura animada.
 */
data class MovMovilidad(
    val id: String,
    val nombre: String,
    val zona: ZonaMov,
    val nivel: Int,
    val instruccion: String,
    val segundos: Int,
    val porLado: Boolean = false,
    val patron: Patron,
)

/** Un paso de la sesión de hoy: el movimiento y los segundos que dura hoy. */
data class PasoMov(val mov: MovMovilidad, val segundos: Int) {
    /** Segundo (desde el inicio del paso) en que toca cambiar de lado; null si no hay lado. */
    val cambioDeLado: Int? get() = if (mov.porLado) segundos / 2 else null
}

data class SesionMov(val zona: ZonaMov, val nivel: Int, val pasos: List<PasoMov>) {
    val segundos get() = pasos.sumOf { it.segundos }
}

/** Cómo ha ido la sesión: manda en cuántos puntos suma. */
enum class Valoracion(val nombre: String, val puntos: Int) { FACIL("Fácil", 2), BIEN("Bien", 1), COSTADO("Me ha costado", 0) }

/**
 * Lo que se guarda de la movilidad. [sesionesEnNivel] son los puntos acumulados en el nivel actual
 * (se necesitan [Movilidad.PUNTOS_SUBIR] para subir).
 */
data class EstadoMov(
    val nivel: Int = 1,
    val sesionesEnNivel: Int = 0,
    val ultimaFecha: LocalDate? = null,
    val racha: Int = 0,
)

object Movilidad {
    const val PUNTOS_SUBIR = 6
    const val NIVEL_MAX = 5
    const val DIAS_PARA_BAJAR = 7
    const val SEGUNDOS_SESION = 300

    private fun m(id: String, nombre: String, zona: ZonaMov, nivel: Int, seg: Int, patron: Patron, instruccion: String, porLado: Boolean = false) =
        MovMovilidad(id, nombre, zona, nivel, instruccion, seg, porLado, patron)

    private val C = ZonaMov.CADERA
    private val E = ZonaMov.ESPALDA_HOMBROS
    private val T = ZonaMov.TOBILLOS_PIERNAS
    private val Z = ZonaMov.CUERPO_ENTERO

    val todos: List<MovMovilidad> = listOf(
        // Cadera
        m("mv_cad_balanceo", "Balanceo de pierna", C, 1, 40, Patron.PIERNA_BALANCEO, "De pie, apoya una mano si hace falta. Balancea la pierna adelante y atrás, sin prisa.", true),
        m("mv_cad_circulos", "Círculos de cadera", C, 1, 40, Patron.INCLINACION, "De pie, manos en la cintura. Dibuja círculos grandes y lentos con la cadera."),
        m("mv_cad_zancada", "Zancada baja con apoyo", C, 2, 50, Patron.ZANCADA, "Un pie delante, rodilla de atrás en el suelo. Empuja la cadera hacia delante y respira.", true),
        m("mv_cad_9090", "Rotación de cadera 90/90", C, 3, 60, Patron.SENTADO, "Sentado, rodillas en ángulo recto. Gira despacio hacia un lado y al otro.", true),
        m("mv_cad_rodillas", "Rodillas al lado, tumbado", C, 4, 50, Patron.ROT_SUELO, "Tumbado boca arriba, pies en el suelo. Deja caer las rodillas juntas a un lado y luego al otro."),
        m("mv_cad_profunda", "Sentadilla profunda mantenida", C, 5, 60, Patron.SENT_PROFUNDA, "Baja todo lo que puedas con los talones apoyados. Codos dentro de las rodillas, espalda larga."),
        m("mv_cad_puente", "Puente con rodillas separadas", C, 5, 50, Patron.PUENTE, "Tumbado, pies apoyados. Sube la cadera apretando glúteos y baja sin prisa."),
        // Espalda y hombros
        m("mv_esp_hombros", "Círculos de hombros", E, 1, 40, Patron.CIRCULO_BRAZOS, "De pie, brazos sueltos. Sube los hombros, llévalos atrás y bájalos en círculos lentos."),
        m("mv_esp_lateral", "Inclinación lateral con brazos arriba", E, 1, 50, Patron.INCLINACION, "Brazos arriba, alarga el cuerpo y inclínate hacia un lado sin girar el pecho.", true),
        m("mv_esp_gato", "Gato-camello", E, 2, 50, Patron.GATO, "A cuatro apoyos. Redondea la espalda al soltar el aire y hunde el pecho al cogerlo."),
        m("mv_esp_toracica", "Apertura torácica", E, 3, 60, Patron.ROT_TORACICA, "A cuatro apoyos, una mano en la nuca. Abre el codo hacia el techo siguiéndolo con la mirada.", true),
        m("mv_esp_escapulas", "Flexión lenta de escápulas", E, 4, 45, Patron.FLEXION, "En posición de flexión, brazos rectos. Junta y separa los omóplatos sin doblar los codos."),
        m("mv_esp_rotacion", "Rotación de columna en el suelo", E, 5, 60, Patron.ROT_SUELO, "Tumbado de lado, brazos juntos delante. Abre el brazo de arriba hacia atrás y gira el pecho.", true),
        m("mv_esp_plancha", "Plancha con respiración", E, 5, 45, Patron.PLANCHA, "Sobre los antebrazos, cuerpo en línea. Respira hondo y empuja el suelo para separar los hombros."),
        // Tobillos y piernas
        m("mv_tob_circulos", "Círculos de tobillo", T, 1, 40, Patron.TOBILLO, "Levanta un pie y dibuja círculos con la punta, grandes y lentos.", true),
        m("mv_tob_talones", "Elevación lenta de talones", T, 1, 40, Patron.GEMELO, "De pie, sube a la punta de los pies en 3 segundos y baja en otros 3."),
        m("mv_tob_balanceo", "Balanceo de pierna adelante y atrás", T, 2, 50, Patron.PIERNA_BALANCEO, "Apoyado en una pared, balancea la pierna estirada con control, cada vez un poco más lejos.", true),
        m("mv_tob_bisagra", "Bisagra de cadera", T, 3, 50, Patron.BISAGRA, "Piernas casi rectas. Lleva la cadera atrás e inclina el tronco con la espalda larga."),
        m("mv_tob_zancada", "Zancada hacia atrás", T, 4, 50, Patron.ZANCADA, "Da un paso atrás y baja con control; empuja con el pie de delante para volver.", true),
        m("mv_tob_sentadilla", "Sentadilla lenta con pausa", T, 5, 50, Patron.SENTADILLA, "Baja en 4 segundos, haz una pausa abajo y sube sin rebotar."),
        m("mv_tob_puente", "Puente de glúteo mantenido", T, 5, 60, Patron.PUENTE, "Tumbado, sube la cadera y aguanta arriba apretando glúteos."),
        // Cuerpo entero
        m("mv_cue_alto", "Estiramiento alto", Z, 1, 40, Patron.ELEVACION, "Sube los brazos por encima de la cabeza, alárgate y baja sin prisa."),
        m("mv_cue_brazos", "Círculos de brazos grandes", Z, 1, 40, Patron.CIRCULO_BRAZOS, "Dibuja círculos amplios con los brazos, hacia delante y luego hacia atrás."),
        m("mv_cue_bisagra", "Bisagra y alcance", Z, 2, 50, Patron.BISAGRA, "Lleva la cadera atrás, baja las manos hacia las espinillas y sube alargando los brazos."),
        m("mv_cue_escalador", "Escalador lento", Z, 3, 45, Patron.ESCALADOR, "En posición de plancha, lleva una rodilla al pecho y cambia sin prisa."),
        m("mv_cue_gatas", "Respiración a gatas", Z, 4, 50, Patron.GATO, "A cuatro apoyos, respira hondo hacia la espalda y suelta el aire despacio."),
        m("mv_cue_profunda", "Sentadilla profunda con brazos arriba", Z, 5, 60, Patron.SENT_PROFUNDA, "Baja a sentadilla profunda y sube los brazos; vuelve a bajarlos al subir."),
        m("mv_cue_plancha", "Plancha larga", Z, 5, 45, Patron.PLANCHA, "Cuerpo en línea desde la cabeza a los talones. Respira sin soltar el abdomen."),
    )

    fun zonaDe(fecha: LocalDate): ZonaMov = ZonaMov.entries[Math.floorMod(fecha.toEpochDay(), ZonaMov.entries.size.toLong()).toInt()]

    /**
     * La sesión de [fecha] para [nivel]: 6 a 8 movimientos de la zona del día, del nivel actual (y como mucho uno
     * del anterior). Si la zona no tiene bastantes, se completa con los del mismo nivel de otras zonas y, después,
     * con los más suaves de la zona. Dura 300 s: se escoge el número de movimientos que más se acerca y se
     * reparte el tiempo. Los pasos van de menos a más difícil.
     */
    fun sesion(nivel: Int, fecha: LocalDate): SesionMov {
        val n = nivel.coerceIn(1, NIVEL_MAX)
        val zona = zonaDe(fecha)
        val semilla = Math.floorMod(fecha.toEpochDay(), 1000L).toInt()
        fun rota(l: List<MovMovilidad>) = if (l.isEmpty()) l else l.drop(semilla % l.size) + l.take(semilla % l.size)
        val deZona = todos.filter { it.zona == zona }
        val prioridad = LinkedHashSet<MovMovilidad>()
        prioridad += rota(deZona.filter { it.nivel == n })
        prioridad += rota(deZona.filter { it.nivel == n - 1 }).take(1)
        val siguientes = (1..3).map { ZonaMov.entries[(zona.ordinal + it) % 4] }
        siguientes.forEach { z -> prioridad += rota(todos.filter { it.zona == z && it.nivel == n }) }
        prioridad += deZona.filter { it.nivel < n }.sortedByDescending { it.nivel }
        prioridad += todos.filter { it.nivel < n }.sortedByDescending { it.nivel }
        val lista = prioridad.toList()
        val k = (6..8).filter { it <= lista.size }.minByOrNull { Math.abs(lista.take(it).sumOf { m -> m.segundos } - SEGUNDOS_SESION) } ?: lista.size
        val elegidos = lista.take(k).sortedBy { it.nivel }
        val base = elegidos.sumOf { it.segundos }
        val pasos = elegidos.map { PasoMov(it, ((it.segundos * SEGUNDOS_SESION.toDouble() / base) / 5).toInt().coerceAtLeast(2) * 5) }
        return SesionMov(zona, n, pasos)
    }

    /** Nivel con el que se empieza hoy: baja uno si han pasado [DIAS_PARA_BAJAR] días o más desde la última sesión. */
    fun alEmpezar(e: EstadoMov, hoy: LocalDate): EstadoMov {
        val u = e.ultimaFecha ?: return e
        return if (ChronoUnit.DAYS.between(u, hoy) >= DIAS_PARA_BAJAR && e.nivel > 1) e.copy(nivel = e.nivel - 1, sesionesEnNivel = 0) else e
    }

    /** Estado tras terminar una sesión. [e] es el que salió de [alEmpezar]. */
    fun alTerminar(e: EstadoMov, v: Valoracion, hoy: LocalDate): EstadoMov {
        var nivel = e.nivel
        var puntos = e.sesionesEnNivel + v.puntos
        if (v != Valoracion.COSTADO && nivel < NIVEL_MAX && puntos >= PUNTOS_SUBIR) { nivel++; puntos -= PUNTOS_SUBIR }
        if (nivel == NIVEL_MAX) puntos = puntos.coerceAtMost(PUNTOS_SUBIR)
        val u = e.ultimaFecha
        val racha = when {
            u == null -> 1
            u == hoy -> maxOf(e.racha, 1)
            u == hoy.minusDays(1) -> e.racha + 1
            else -> 1
        }
        return EstadoMov(nivel, puntos, hoy, racha)
    }

    /** Racha que se enseña hoy: si ayer no se hizo (ni hoy), se ha roto. */
    fun rachaActual(e: EstadoMov, hoy: LocalDate): Int {
        val u = e.ultimaFecha ?: return 0
        return if (u == hoy || u == hoy.minusDays(1)) e.racha else 0
    }
}
