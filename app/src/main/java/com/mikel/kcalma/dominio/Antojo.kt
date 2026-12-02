package com.mikel.kcalma.dominio

import kotlin.math.roundToInt

/** Qué apetece. */
enum class TipoAntojo(val nombre: String) {
    DULCE("Dulce"), SALADO("Salado"), PICAR("Picar sin parar"), DE_MAS("Comer de más"),
}

enum class IntensidadAntojo(val nombre: String) { POCO("Poco"), BASTANTE("Bastante"), MUCHO("Mucho") }

/**
 * «Tengo un antojo»: las acciones tienen base en la investigación sobre antojos (esperar, beber, saciar con proteína o fibra,
 * moverse, quitar la comida de la vista, comer despacio), pero no son consejo médico. Las cifras de «si te lo vas a comer
 * igualmente» las calcula este código con las kcal que quedan hoy; la IA solo redacta las acciones.
 */
object Antojo {

    /** Una acción: [titulo] corto y [texto] con el porqué en una frase. */
    data class Accion(val titulo: String, val texto: String)

    /** Alimento típico de un tipo de antojo, en [gramosUnidad] por unidad (una onza, un puñado…). */
    data class Opcion(
        val nombre: String,
        /** Qué se busca en el catálogo. */
        val consulta: String,
        val gramosUnidad: Double,
        /** Cómo se llama una unidad, en singular y plural («onza», «onzas»). */
        val unidad: String,
        val unidades: String,
        /** Cifras por 100 g si el catálogo no lo tiene. */
        val kcal100: Double, val proteinas100: Double, val hidratos100: Double, val grasas100: Double,
    ) {
        fun kcalUnidad(kcal100Real: Double = kcal100) = kcal100Real * gramosUnidad / 100

        /** Alimento con las cifras fijas de aquí, para cuando el catálogo no lo tiene. */
        fun alimento() = Alimento(
            nombre = nombre, generico = true, racion = "1 $unidad", racionG = gramosUnidad,
            kcal = kcal100, proteinas = proteinas100, hidratos = hidratos100, grasas = grasas100,
        )
    }

    private val CHOCOLATE = Opcion("Chocolate negro", "chocolate negro", 10.0, "onza", "onzas", 550.0, 8.0, 37.0, 40.0)
    private val FRESAS = Opcion("Fresas", "fresa", 100.0, "100 g", "100 g", 33.0, 0.7, 6.0, 0.3)
    private val FRUTOS_SECOS = Opcion("Frutos secos naturales", "almendra", 15.0, "puñado pequeño", "puñados pequeños", 600.0, 21.0, 6.0, 53.0)
    private val PALOMITAS = Opcion("Palomitas sin mantequilla", "palomitas", 15.0, "taza", "tazas", 375.0, 11.0, 65.0, 4.0)
    private val YOGUR = Opcion("Yogur proteico", "yogur proteínas", 125.0, "yogur", "yogures", 60.0, 10.0, 4.0, 0.5)
    private val MANZANA = Opcion("Manzana", "manzana", 150.0, "pieza", "piezas", 52.0, 0.3, 14.0, 0.2)
    private val ZANAHORIA = Opcion("Zanahoria", "zanahoria", 100.0, "100 g", "100 g", 41.0, 0.9, 10.0, 0.2)

    /** De la opción preferida a la más ligera. */
    fun opciones(tipo: TipoAntojo): List<Opcion> = when (tipo) {
        TipoAntojo.DULCE -> listOf(CHOCOLATE, FRESAS)
        TipoAntojo.SALADO -> listOf(FRUTOS_SECOS, PALOMITAS)
        TipoAntojo.PICAR -> listOf(YOGUR, MANZANA, ZANAHORIA)
        TipoAntojo.DE_MAS -> listOf(YOGUR, MANZANA, ZANAHORIA)
    }

    /** Unidades que se piden según lo fuerte que es el antojo. */
    fun unidadesDeseadas(i: IntensidadAntojo) = when (i) { IntensidadAntojo.POCO -> 1; IntensidadAntojo.BASTANTE -> 2; IntensidadAntojo.MUCHO -> 3 }

    /**
     * El catálogo solo vale si sus kcal se parecen a las de la opción (un «chocolate negro» de 120 kcal/100 g sería un error
     * de la base o un producto distinto).
     */
    fun catalogoValido(o: Opcion, kcal100Catalogo: Double) = kcal100Catalogo in o.kcal100 * 0.65..o.kcal100 * 1.35

    /** La ración propuesta. [kcalPasadas] > 0 si ni la ración más pequeña cabe. */
    data class Racion(
        val opcion: Opcion, val unidades: Int, val gramos: Double, val kcal: Int,
        val cabe: Boolean, val kcalPasadas: Int,
    ) {
        val etiqueta: String
            get() = if (opcion.unidad == "100 g") "${(gramos).roundToInt()} g de ${opcion.nombre.lowercase()}"
            else "$unidades ${if (unidades == 1) opcion.unidad else opcion.unidades} de ${opcion.nombre.lowercase()}"

        /** Para el botón «Apuntar …». */
        val etiquetaCorta: String
            get() = if (opcion.unidad == "100 g") "${(gramos).roundToInt()} g" else "$unidades ${if (unidades == 1) opcion.unidad else opcion.unidades}"
    }

    /**
     * Elige alimento y cantidad: la primera opción de la lista de ese tipo en la que quepa al menos una unidad en [restantes];
     * de esa, las unidades que pide la intensidad o, si no caben, las que quepan. Si en ninguna cabe una unidad, la unidad
     * de la opción más ligera, con [Racion.cabe] a false. [kcal100Real]: kcal por 100 g del catálogo por consulta.
     */
    fun racion(tipo: TipoAntojo, intensidad: IntensidadAntojo, restantes: Int, kcal100Real: Map<String, Double> = emptyMap()): Racion {
        val ops = opciones(tipo)
        fun k100(o: Opcion) = kcal100Real[o.consulta]?.takeIf { catalogoValido(o, it) } ?: o.kcal100
        val elegida = ops.firstOrNull { it.kcalUnidad(k100(it)) <= restantes }
        if (elegida == null) {
            val o = ops.minBy { it.kcalUnidad(k100(it)) }
            val k = o.kcalUnidad(k100(o)).roundToInt()
            return Racion(o, 1, o.gramosUnidad, k, false, k - restantes.coerceAtLeast(0))
        }
        val porUnidad = elegida.kcalUnidad(k100(elegida))
        val caben = (restantes / porUnidad).toInt().coerceAtLeast(1)
        val n = minOf(unidadesDeseadas(intensidad), caben)
        return Racion(elegida, n, elegida.gramosUnidad * n, (porUnidad * n).roundToInt(), true, 0)
    }

    /** Frase de «Si te lo vas a comer igualmente», con la verdad sobre lo que queda. */
    fun textoRacion(r: Racion, restantes: Int): String {
        val ya = if (restantes > 0) "Hoy te quedan ${"%,d".format(java.util.Locale.US, restantes).replace(',', '.')} kcal." else "Hoy ya has llegado a tu objetivo de kcal."
        return when {
            r.cabe -> "$ya ${r.etiqueta.replaceFirstChar { it.uppercase() }} (≈${r.kcal} kcal) caben sin problema. Sírvelo en un plato y guarda el resto."
            restantes > 0 -> "$ya Ni la ración más pequeña que te propongo, ${r.etiqueta} (≈${r.kcal} kcal), cabe del todo: te pasarías unas ${r.kcalPasadas} kcal. " +
                "Un día suelto no estropea tu semana; sírvelo en un plato y come despacio."
            else -> "$ya La ración más pequeña que te propongo es ${r.etiqueta} (≈${r.kcal} kcal) y sumaría esas kcal de más. " +
                "Un día suelto no estropea tu semana; sírvelo en un plato y come despacio."
        }
    }

    /** De noche (de 22 h a 5 h) el sueño y el estrés suelen estar detrás del antojo. */
    fun esNoche(hora: Int) = hora >= 22 || hora < 5

    private fun espera(i: IntensidadAntojo) = Accion(
        "Espera 10 minutos",
        when (i) {
            IntensidadAntojo.MUCHO -> "Dale hasta 15 minutos haciendo otra cosa. Nota el antojo sin pelearte con él: sube como una ola y suele bajar solo."
            else -> "Haz otra cosa 10 minutos. Los antojos suelen subir y bajar solos en ese rato, aunque ahora no lo parezca."
        },
    )
    private val AGUA = Accion("Bebe un vaso de agua, un café o un té", "A veces se confunde la sed con las ganas de picar, y algo caliente y sin azúcar entretiene.")
    private val PROTEINA = Accion("Come algo con proteína o fibra", "Un yogur proteico, queso fresco o una fruta sacian más que el dulce o el snack.")
    private val ANDAR = Accion("Sal a andar 5 minutos", "Moverte un poco y cambiar de sitio ayuda a que el antojo afloje.")
    private val VISTA = Accion("Aparta la comida de la vista", "Lo que no ves, lo pides menos. Guárdala en un armario o fuera de la cocina.")
    private val DESPACIO = Accion("Si comes, hazlo despacio y en un plato", "Servido en un plato, sentado y sin pantalla, se disfruta más y es más fácil parar.")
    private val SUENO = Accion("Piensa cómo has dormido", "Dormir poco o ir con estrés sube las ganas de picar, sobre todo de noche. Quizá hoy lo que toca es descansar.")

    /** Cuatro acciones fijas según el tipo, la intensidad y la hora; funcionan sin internet ni clave. */
    fun acciones(tipo: TipoAntojo, intensidad: IntensidadAntojo, hora: Int): List<Accion> {
        val base = when (tipo) {
            TipoAntojo.DULCE -> listOf(espera(intensidad), AGUA, PROTEINA, ANDAR)
            TipoAntojo.SALADO -> listOf(espera(intensidad), AGUA, VISTA, ANDAR)
            TipoAntojo.PICAR -> listOf(espera(intensidad), VISTA, PROTEINA, DESPACIO)
            TipoAntojo.DE_MAS -> listOf(espera(intensidad), AGUA, PROTEINA, DESPACIO)
        }
        // De noche el último hueco es para el sueño y el estrés
        return if (esNoche(hora)) base.dropLast(1) + SUENO else base
    }

    /** Frase de arranque de la respuesta. */
    fun intro(i: IntensidadAntojo) = when (i) {
        IntensidadAntojo.POCO -> "Esto se suele pasar con poco. Sin culpas, prueba esto:"
        IntensidadAntojo.BASTANTE -> "Los antojos le pasan a todo el mundo. Vamos a por ello sin culpas:"
        IntensidadAntojo.MUCHO -> "Un antojo fuerte es normal y no dice nada malo de ti. Vamos paso a paso, sin culpas:"
    }

    /** Lo que se le cuenta a la IA: solo datos calculados por la app. */
    fun peticion(
        tipo: TipoAntojo, intensidad: IntensidadAntojo, hora: Int, restantesKcal: Int, restantesProteina: Int,
        comidoHoy: String, objetivo: Objetivo,
    ) = buildString {
        appendLine("Tipo de antojo: ${tipo.nombre}. Intensidad: ${intensidad.nombre}.")
        appendLine("Hora local: ${hora}:00${if (esNoche(hora)) " (de noche)" else ""}.")
        appendLine("Objetivo: ${Entrenador.nombreObjetivo(objetivo)}.")
        appendLine("Kcal que quedan hoy: ${restantesKcal.coerceAtLeast(0)}. Proteína que queda hoy: ${restantesProteina.coerceAtLeast(0)} g.")
        append("Ya ha comido hoy: ${comidoHoy.ifBlank { "nada apuntado todavía" }}.")
    }

    /**
     * Acciones de la IA ya comprobadas: de 3 a 4, con título y texto de largo razonable. Null si no sirven y hay que usar las fijas.
     */
    fun validar(acciones: List<Accion>): List<Accion>? {
        val buenas = acciones.map { Accion(it.titulo.trim(), it.texto.trim()) }
            .filter { it.titulo.isNotEmpty() && it.titulo.length <= 60 && it.texto.isNotEmpty() && it.texto.length <= 260 }
            .take(4)
        return buenas.takeIf { it.size >= 3 }
    }
}
