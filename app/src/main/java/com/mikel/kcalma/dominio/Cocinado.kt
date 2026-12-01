package com.mikel.kcalma.dominio

/**
 * Cómo se ha cocinado un alimento. Lo único que cambia son los gramos de aceite que se suman,
 * con reglas fijas por cada 100 g de alimento (aproximación; nunca lo calcula la IA).
 */
enum class Cocinado(val nombre: String, val aceitePor100: Double) {
    TAL_CUAL("Tal cual", 0.0), HERVIDO("Hervido", 0.0), PLANCHA("Plancha", 3.0), HORNO("Horno", 0.0), AIRFRYER("Airfryer", 1.0), FRITO("Frito", 8.0);

    /** Gramos de aceite que se suman a [gramos] de alimento, redondeados a medio gramo. */
    fun aceite(gramos: Double): Double = Math.round(gramos * aceitePor100 / 100 * 2) / 2.0

    /** El aceite como alimento aparte en el diario, para poder quitarlo o corregirlo. */
    fun alimentoAceite() = ACEITE.copy(nombre = "Aceite de oliva (${nombre.lowercase()})")

    companion object {
        /** Aceite de oliva genérico (BEDCA): 899 kcal y 99,9 g de grasa por 100 g. */
        val ACEITE = Alimento(nombre = "Aceite de oliva", generico = true, kcal = 899.0, grasas = 99.9, saturadas = 14.3)

        private val PALABRAS_COCINADO = listOf("frit", "plancha", "rebozad", "empanad", "saltead", "asad", "horno", "hervid", "cocid", "vapor", "airfryer")

        /** El cocinado que ya dice el nombre del alimento («Pollo, pechuga, plancha» → PLANCHA), o null si no dice ninguno. */
        fun delNombre(nombre: String): Cocinado? {
            val hechas = normalizar(nombre).split(Regex("[^a-z0-9]+")).filter { w -> PALABRAS_COCINADO.any { w.startsWith(it) } }
            return if (hechas.isEmpty()) null else de(hechas.joinToString(" ")).takeIf { it != TAL_CUAL }
        }

        /**
         * El cocinado con el que empieza un alimento reconocido. Si su nombre en la base ya dice que está frito,
         * a la plancha…, se marca así; sus datos ya lo cuentan y no se suma aceite ([aceitePara]).
         */
        fun paraAlimento(nombre: String, detectado: Cocinado): Cocinado = delNombre(nombre) ?: detectado

        /** Gramos de aceite a sumar a [gramos] de [alimento] hecho con [cocinado]: ninguno si el alimento ya viene cocinado. */
        fun aceitePara(cocinado: Cocinado, alimento: Alimento, gramos: Double): Double =
            if (delNombre(alimento.nombre) != null) 0.0 else cocinado.aceite(gramos)

        private val VACIAS = setOf("de", "del", "con", "sin", "la", "el", "y", "en", "a", "al", "crudo", "cruda", "fresco", "fresca", "entero", "entera")

        /** Palabras que identifican el alimento, sin las del cocinado ni las de relleno. */
        private fun palabras(nombre: String): List<String> = normalizar(nombre).split(Regex("[^a-z0-9]+"))
            .filter { w -> w.isNotEmpty() && w !in VACIAS && PALABRAS_COCINADO.none { w.startsWith(it) } }

        /**
         * La versión ya cocinada de [original] entre [genericos] («Huevo de gallina fresco» + FRITO → «Huevo de gallina, frito»).
         * Tiene que empezar por la misma palabra y ser genérico; gana la que comparte más palabras y, si empatan, la más corta.
         * Null si no hay (entonces se suma el aceite) o si [original] no es genérico.
         */
        fun variante(original: Alimento, objetivo: Cocinado, genericos: List<Alimento>): Alimento? {
            if (!original.generico || objetivo == TAL_CUAL) return null
            if (delNombre(original.nombre) == objetivo) return original
            val base = palabras(original.nombre)
            val primera = base.firstOrNull() ?: return null
            return genericos.asSequence()
                .filter { it.generico && it.nombre != original.nombre && delNombre(it.nombre) == objetivo }
                .map { it to palabras(it.nombre) }
                .filter { (_, p) -> p.firstOrNull() == primera }
                .sortedWith(compareByDescending<Pair<Alimento, List<String>>> { (_, p) -> p.count { it in base } }.thenBy { it.first.nombre.length })
                .firstOrNull()?.first
        }

        /**
         * El alimento que se apunta al elegir [objetivo]: su versión cocinada si la hay; si no, el original
         * (al que se suma el aceite). [variantes] son los genéricos donde buscar.
         */
        fun aplicar(original: Alimento, objetivo: Cocinado, variantes: List<Alimento>): Alimento =
            variante(original, objetivo, variantes) ?: original

        /** A partir de lo que dice la IA o una frase («a la plancha», «frito», «en airfryer»…). */
        fun de(texto: String?): Cocinado {
            val t = (texto ?: "").lowercase()
            return when {
                "airfryer" in t || "air fryer" in t || "freidora de aire" in t -> AIRFRYER
                "frit" in t || "rebozad" in t || "empanad" in t -> FRITO
                "plancha" in t || "sarten" in t || "sartén" in t || "saltead" in t -> PLANCHA
                "horno" in t || "asad" in t -> HORNO
                "hervid" in t || "cocid" in t || "vapor" in t -> HERVIDO
                else -> TAL_CUAL
            }
        }
    }
}
