package com.mikel.kcalma.dominio

import kotlin.random.Random

enum class Rareza(val nombre: String, val peso: Int) {
    COMUN("Común", 60), RARA("Rara", 28), EPICA("Épica", 10), LEGENDARIA("Legendaria", 2),
}

/** [icono] es el nombre de un `Ic` de la app; el dominio no depende de la interfaz. */
data class Insignia(val id: String, val nombre: String, val frase: String, val rareza: Rareza, val icono: String)

/** Resultado de abrir un sobre: la insignia y si ya se tenía (entonces se devuelven [Insignias.REPETIDA] puntos). */
data class Sobre(val insignia: Insignia, val repetida: Boolean)

/** Catálogo fijo de insignias y sorteo de los sobres. */
object Insignias {
    const val COSTE_SOBRE = 100
    const val REPETIDA = 25

    private fun i(id: String, nombre: String, frase: String, r: Rareza, icono: String) = Insignia(id, nombre, frase, r, icono)

    val todas: List<Insignia> = listOf(
        // Comunes
        i("primer_bocado", "Primer bocado", "Empezar el día apuntando.", Rareza.COMUN, "DESAYUNO"),
        i("fruta_del_dia", "Fruta del día", "Una pieza al día no sobra.", Rareza.COMUN, "FRUTA"),
        i("plato_verde", "Plato verde", "Verdura en el plato.", Rareza.COMUN, "ENSALADA"),
        i("huevo_duro", "Huevo duro", "Proteína sencilla y barata.", Rareza.COMUN, "HUEVO"),
        i("del_mar", "Del mar", "Pescado de vez en cuando.", Rareza.COMUN, "PESCADO"),
        i("cocina_propia", "Cocina propia", "Lo hecho en casa se controla mejor.", Rareza.COMUN, "SARTEN"),
        i("agua_primero", "Agua primero", "Un vaso antes de comer.", Rareza.COMUN, "VASO"),
        i("merienda_medida", "Merienda medida", "Sin pasarse a media tarde.", Rareza.COMUN, "MERIENDA"),
        i("mil_pasos", "Mil pasos más", "Cada paso suma.", Rareza.COMUN, "PASOS"),
        i("primera_serie", "Primera serie", "Lo difícil es empezar.", Rareza.COMUN, "PESA"),
        i("a_su_hora", "A su hora", "Comer con horarios.", Rareza.COMUN, "RELOJ"),
        i("dentro_objetivo", "Dentro del objetivo", "El día cuadra con el plan.", Rareza.COMUN, "DIANA"),
        i("receta_guardada", "Receta guardada", "Lo que funciona se repite.", Rareza.COMUN, "RECETA"),
        i("foto_al_plato", "Foto al plato", "Apuntar sin teclear.", Rareza.COMUN, "CAMARA"),
        // Raras
        i("kettlebell", "Kettlebell", "Fuerza con una sola mano.", Rareza.RARA, "KETTLEBELL"),
        i("medidas_al_dia", "Medidas al día", "Lo que no se mide no se ve.", Rareza.RARA, "REGLA"),
        i("bascula_amiga", "Báscula amiga", "Pesarse sin miedo.", Rareza.RARA, "PESO"),
        i("dia_de_energia", "Día de energía", "Entreno y comida en equilibrio.", Rareza.RARA, "RAYO"),
        i("cardio_en_zona", "Cardio en zona", "El corazón también entrena.", Rareza.RARA, "CORAZON"),
        i("etiqueta_leida", "Etiqueta leída", "Saber qué se come.", Rareza.RARA, "ESCANER"),
        i("cena_ligera", "Cena ligera", "Cerrar el día con calma.", Rareza.RARA, "CENA"),
        i("linea_en_bajada", "Línea en bajada", "El peso sigue el plan.", Rareza.RARA, "PROGRESO"),
        i("galeria_de_progreso", "Galería de progreso", "Las fotos cuentan lo que la báscula no.", Rareza.RARA, "GALERIA"),
        // Épicas
        i("racha_de_siete", "Racha de siete", "Una semana sin fallar.", Rareza.EPICA, "RACHA"),
        i("mes_redondo", "Mes redondo", "Treinta días de constancia.", Rareza.EPICA, "ESTRELLA"),
        i("cima", "Cima", "Más desnivel que ayer.", Rareza.EPICA, "SUBIR"),
        i("chispa", "Chispa", "Ideas nuevas en el plato.", Rareza.EPICA, "CHISPAS"),
        i("pesa_pesada", "Pesa pesada", "Récord personal.", Rareza.EPICA, "PESA"),
        // Legendarias
        i("constancia_de_acero", "Constancia de acero", "Meses cumpliendo, sin excusas.", Rareza.LEGENDARIA, "TROFEO"),
        i("kcalma", "Kcalma", "Calma, plan y hábito.", Rareza.LEGENDARIA, "HOY"),
    )

    fun de(id: String?): Insignia? = todas.firstOrNull { it.id == id }

    /** Rareza que toca con un número del 0 (incluido) al 100 (excluido). */
    fun rarezaPara(x: Double): Rareza {
        var acumulado = 0
        for (r in Rareza.entries) { acumulado += r.peso; if (x < acumulado) return r }
        return Rareza.COMUN
    }

    /** Sortea un sobre. [azar] se pasa de fuera para poder probarlo; en la app es un SecureRandom. */
    fun sortear(azar: Random, poseidas: Set<String>): Sobre {
        val rareza = rarezaPara(azar.nextDouble() * 100.0)
        val candidatas = todas.filter { it.rareza == rareza }
        val sacada = candidatas[azar.nextInt(candidatas.size)]
        return Sobre(sacada, sacada.id in poseidas)
    }
}
