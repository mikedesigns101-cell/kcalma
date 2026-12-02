package com.mikel.kcalma.dominio

/** Rutinas de HIIT de cardio sin material (0.11). Intervalos que se escalan por nivel y minutos como el resto. */
object RutinasCardio {
    private fun b(id: String) = BloqueRutina(id, 1, 0, 0, 0)

    val hiit: List<Rutina> = listOf(
        Rutina(
            "p_hiit_expres", "HIIT exprés", Seccion.CASA,
            listOf(b("burpee"), b("jumping_jacks"), b("escaladores"), b("rodillas_altas"), b("sentadilla_salto"), b("skipping")),
            formato = Formato.INTERVALOS, trabajo = 40, pausa = 20, rondas = 15,
            descripcion = "Burpees, jumping jacks, escaladores",
        ),
        Rutina(
            "p_hiit_tabata", "Tabata cardio", Seccion.CASA,
            listOf(b("burpee"), b("patadas_gluteo"), b("saltos_laterales"), b("boxeo_sombra")),
            formato = Formato.INTERVALOS, trabajo = 20, pausa = 10, rondas = 16,
            descripcion = "20 s a tope · 10 s descanso",
        ),
        Rutina(
            "p_hiit_bajo_impacto", "Cardio de bajo impacto", Seccion.CASA,
            listOf(b("marcha_rapida"), b("paso_tijera"), b("boxeo_sombra"), b("paso_lateral"), b("escaladores")),
            formato = Formato.INTERVALOS, trabajo = 45, pausa = 15, rondas = 15,
            descripcion = "Sin saltos, cuida rodillas",
        ),
    )
}

/** La rutina es de HIIT / cardio: tiene ejercicios y todos son de cardio. Vale para las hechas y para las del usuario. */
fun esCardio(r: Rutina): Boolean = r.bloques.isNotEmpty() && r.bloques.all { it.ejercicio in EjerciciosCardio.ids }

/** Las rutinas de cardio con su sesión escalada a [minutos] reales o más (los de Amigos cuentan el HIIT de 20 min o más). */
fun cuentaComoEntrenoCardio(r: Rutina, minutosReales: Int): Boolean = esCardio(r) && minutosReales >= 20
