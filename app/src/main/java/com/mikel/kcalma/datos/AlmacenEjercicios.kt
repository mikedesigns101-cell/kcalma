package com.mikel.kcalma.datos

import android.content.Context
import com.mikel.kcalma.dominio.Ejercicio
import com.mikel.kcalma.dominio.EjerciciosPropios
import com.mikel.kcalma.dominio.Ejercicios
import org.json.JSONArray

/**
 * Ejercicios propios y de la comunidad, en sus propias SharedPreferences (fichero `ejercicios`).
 * Cada cambio vuelve a poner la lista en [Ejercicios], así que se ven al momento en la biblioteca y en el editor de rutinas.
 */
class AlmacenEjercicios private constructor(contexto: Context) {
    private val p = contexto.applicationContext.getSharedPreferences("ejercicios", Context.MODE_PRIVATE)

    @Synchronized fun propios(): List<Ejercicio> =
        EjerciciosPropios.listaDeJson(runCatching { JSONArray(p.getString("propios", "[]")) }.getOrNull(), EjerciciosPropios.PREFIJO_PROPIO, 1000)

    @Synchronized fun comunidad(): List<Ejercicio> =
        EjerciciosPropios.listaDeJson(runCatching { JSONArray(p.getString("comunidad", "[]")) }.getOrNull(), EjerciciosPropios.PREFIJO_COMUNIDAD)

    /** Pone en [Ejercicios] lo guardado. Se llama al arrancar y tras cada cambio. */
    @Synchronized fun cargar() { Ejercicios.ponerExtra(propios() + comunidad().filter { it.id !in ocultos() }) }

    @Synchronized fun guardar(e: Ejercicio) {
        if (!e.propio || !EjerciciosPropios.valido(e)) return
        val l = propios().filter { it.id != e.id } + e
        p.edit().putString("propios", EjerciciosPropios.listaAJson(l).toString()).apply()
        cargar()
    }

    @Synchronized fun borrar(id: String) {
        p.edit().putString("propios", EjerciciosPropios.listaAJson(propios().filter { it.id != id }).toString()).apply()
        cargar()
    }

    /** Sustituye la lista de la comunidad por la recién bajada. */
    @Synchronized fun reemplazarComunidad(lista: List<Ejercicio>) {
        p.edit().putString("comunidad", EjerciciosPropios.listaAJson(lista).toString()).apply()
        cargar()
    }

    /** Ids de la comunidad que este usuario ha denunciado: se quedan fuera de su móvil. */
    private fun ocultos(): Set<String> = p.getStringSet("ocultos", emptySet()) ?: emptySet()

    @Synchronized fun ocultar(id: String) {
        p.edit().putStringSet("ocultos", ocultos() + id).apply()
        cargar()
    }

    fun yaEnviado(id: String) = id in (p.getStringSet("enviados", emptySet()) ?: emptySet())

    @Synchronized fun marcarEnviado(id: String) {
        p.edit().putStringSet("enviados", (p.getStringSet("enviados", emptySet()) ?: emptySet()) + id).apply()
    }

    /** Para la copia de seguridad: solo los propios. */
    fun exportar(): JSONArray = EjerciciosPropios.listaAJson(propios())

    /** Suma los de la copia a los que ya hay (mismo id = el de la copia). Importar dos veces deja lo mismo. */
    @Synchronized fun importar(a: JSONArray?) {
        val nuevos = EjerciciosPropios.listaDeJson(a, EjerciciosPropios.PREFIJO_PROPIO, 1000)
        if (nuevos.isEmpty()) return
        val l = propios().filter { x -> nuevos.none { it.id == x.id } } + nuevos
        p.edit().putString("propios", EjerciciosPropios.listaAJson(l).toString()).apply()
        cargar()
    }

    companion object {
        @Volatile private var uno: AlmacenEjercicios? = null
        fun de(contexto: Context): AlmacenEjercicios = uno ?: synchronized(this) { uno ?: AlmacenEjercicios(contexto).also { uno = it } }
    }
}
