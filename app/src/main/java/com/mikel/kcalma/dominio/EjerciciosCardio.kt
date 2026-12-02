package com.mikel.kcalma.dominio

import com.mikel.kcalma.dominio.Material.CUERPO
import com.mikel.kcalma.dominio.Musculo.ABDOMEN
import com.mikel.kcalma.dominio.Musculo.CUADRICEPS
import com.mikel.kcalma.dominio.Musculo.GEMELOS
import com.mikel.kcalma.dominio.Musculo.GLUTEO
import com.mikel.kcalma.dominio.Musculo.HOMBRO
import com.mikel.kcalma.dominio.Musculo.ISQUIOS
import com.mikel.kcalma.dominio.Musculo.OBLICUOS
import com.mikel.kcalma.dominio.Musculo.ADUCTORES
import com.mikel.kcalma.dominio.Musculo.TRICEPS

/**
 * Ejercicios de cardio sin material (0.11), para el HIIT. Los ids son para siempre: el historial los guarda.
 * Los que ya existían (burpee, saltos de tijera, rodillas altas, escaladores, sentadilla con salto) se reutilizan.
 * Pasos: «inicio en negrita|resto;…».
 */
internal object EjerciciosCardio {
    private fun e(
        id: String, nombre: String, p: Patron, prin: Set<Musculo>, sec: Set<Musculo>,
        pasos: String, error: String, porLado: Boolean = false,
    ) = Ejercicio(
        id, nombre, CUERPO, p, prin, sec,
        pasos.split(";").map { it.trim() }.filter { it.isNotEmpty() }.map { it.substringBefore("|") to it.substringAfter("|", "") },
        error, salto = 0.0, porLado = porLado,
    )

    val lista: List<Ejercicio> = listOf(
        e("skipping", "Skipping", Patron.RODILLAS, setOf(CUADRICEPS, GEMELOS), setOf(ABDOMEN),
            "De pie, con el tronco recto;Trota en el sitio|subiendo las rodillas a media altura;Brazos sueltos y pasos rápidos", "Caer sobre los talones."),
        e("patadas_gluteo", "Patadas al glúteo", Patron.PATADA_GLUTEO, setOf(ISQUIOS), setOf(GLUTEO, GEMELOS),
            "De pie, con el tronco recto;Trota llevando los talones|hacia los glúteos;Rodillas apuntando al suelo", "Echar el tronco hacia delante."),
        e("boxeo_sombra", "Boxeo de sombra", Patron.BOXEO, setOf(HOMBRO, ABDOMEN), setOf(TRICEPS, OBLICUOS),
            "Pies separados y rodillas flexionadas;Lanza puñetazos rápidos|girando algo la cadera;Vuelve la mano a la guardia", "Estirar el codo del todo y bloquearlo."),
        e("saltos_laterales", "Saltos laterales", Patron.LATERAL, setOf(CUADRICEPS, GLUTEO), setOf(ADUCTORES, GEMELOS),
            "Rodillas algo dobladas;Salta de lado a una pierna|y cae con la otra;Cae suave y cambia de lado", "Caer con la rodilla hacia dentro.", porLado = true),
        e("marcha_rapida", "Marcha rápida en el sitio", Patron.MARCHA, setOf(CUADRICEPS), setOf(ABDOMEN, GEMELOS),
            "De pie, con el tronco recto;Marcha subiendo las rodillas|sin saltar;Mueve los brazos al ritmo", "Encorvarse al subir la rodilla."),
        e("paso_tijera", "Tijera sin salto", Patron.PASO_TIJERA, setOf(HOMBRO), setOf(GEMELOS, ADUCTORES),
            "De pie, pies juntos;Da un paso al lado|y sube los brazos;Vuelve y cambia de lado", "Encoger los hombros al subir los brazos."),
        e("paso_lateral", "Paso lateral con sentadilla", Patron.LATERAL, setOf(CUADRICEPS, GLUTEO), setOf(ADUCTORES),
            "Pies juntos, rodillas algo dobladas;Da un paso largo al lado|y baja a media sentadilla;Junta los pies y repite al otro lado", "Dejar que la rodilla se vaya hacia dentro."),
    )

    /** Ejercicios de cardio (los nuevos y los que ya había): una rutina hecha solo con estos cuenta como cardio. */
    val ids: Set<String> = setOf(
        "burpee", "jumping_jacks", "escaladores", "rodillas_altas", "sentadilla_salto", "comba",
        "skipping", "patadas_gluteo", "boxeo_sombra", "saltos_laterales", "marcha_rapida", "paso_tijera", "paso_lateral",
    )

    /** Los que tienen saltos o impacto en las rodillas: no entran en el cardio de bajo impacto. */
    val conSaltos: Set<String> = setOf(
        "burpee", "jumping_jacks", "sentadilla_salto", "comba", "skipping", "patadas_gluteo", "saltos_laterales", "rodillas_altas",
        "zancada_salto", "salto_caja", "kb_sentadilla_salto",
    )
}
