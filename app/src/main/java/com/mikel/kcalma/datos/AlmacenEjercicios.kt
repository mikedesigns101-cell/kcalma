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
    @Synchronized fun cargar() {
        val visibles = propios() + comunidad().filter { it.id !in ocultos() }
        val ids = visibles.map { it.id }.toSet()
        Ejercicios.ponerExtra(visibles, retenidos().filter { it.id !in ids })
    }

    /** Ejercicios de la comunidad que ya no están en la lista pero que este usuario usa en rutinas o sesiones: se resuelven por id, no se ven en la biblioteca. */
    @Synchronized fun retenidos(): List<Ejercicio> =
        EjerciciosPropios.listaDeJson(runCatching { JSONArray(p.getString("retenidos", "[]")) }.getOrNull(), EjerciciosPropios.PREFIJO_COMUNIDAD)

    private fun usados(): Set<String> = p.getStringSet("usados", emptySet()) ?: emptySet()

    /** Los ids de ejercicios que hay en rutinas y sesiones. Los de la comunidad entre ellos no se pierden aunque se retiren. */
    @Synchronized fun registrarUsados(ids: Set<String>) {
        // Solo suma: al arrancar las rutinas y las sesiones llegan por separado y una lista aún vacía no debe soltar nada
        val c = usados() + ids.filter { it.startsWith(EjerciciosPropios.PREFIJO_COMUNIDAD) }
        if (c == usados()) return
        p.edit().putStringSet("usados", c).apply()
        retener(c)
    }

    /** Guarda aparte los de [ids] que están en la lista de la comunidad (para que no desaparezcan si la lista cambia). */
    private fun retener(ids: Set<String>) {
        val guardados = retenidos()
        val nuevos = comunidad().filter { it.id in ids && guardados.none { g -> g.id == it.id } }
        val conservar = (guardados + nuevos).filter { it.id in ids }
        p.edit().putString("retenidos", EjerciciosPropios.listaAJson(conservar).toString()).apply()
        cargar()
    }

    @Synchronized fun guardar(e: Ejercicio) {
        if (!e.propio || !EjerciciosPropios.valido(e)) return
        val l = propios().filter { it.id != e.id } + e
        p.edit().putString("propios", EjerciciosPropios.listaAJson(l).toString()).apply()
        cargar()
    }

    @Synchronized fun borrar(id: String) {
        desencolar(id)
        p.edit().putString("propios", EjerciciosPropios.listaAJson(propios().filter { it.id != id }).toString()).apply()
        cargar()
    }

    /** Sustituye la lista de la comunidad por la recién bajada. */
    @Synchronized fun reemplazarComunidad(lista: List<Ejercicio>) {
        // Los que se usan y ya no vienen en la lista se guardan aparte antes de soltarlos
        val ids = lista.map { it.id }.toSet()
        val enUso = usados()
        val perdidos = comunidad().filter { it.id in enUso && it.id !in ids && retenidos().none { r -> r.id == it.id } }
        if (perdidos.isNotEmpty()) p.edit().putString("retenidos", EjerciciosPropios.listaAJson(retenidos() + perdidos).toString()).apply()
        p.edit().putString("comunidad", EjerciciosPropios.listaAJson(lista).toString()).apply()
        cargar()
    }

    /** Ids de la comunidad que este usuario ha denunciado: se quedan fuera de su móvil. */
    private fun ocultos(): Set<String> = p.getStringSet("ocultos", emptySet()) ?: emptySet()

    @Synchronized fun ocultar(id: String) {
        if (id in usados()) retener(usados())
        p.edit().putStringSet("ocultos", ocultos() + id).apply()
        cargar()
    }

    /** Ids de ejercicios propios pendientes de mandar a la comunidad (se reintenta al arrancar y al sincronizar). */
    fun pendientes(): Set<String> = p.getStringSet("pendientes", emptySet()) ?: emptySet()

    @Synchronized fun encolar(id: String) { p.edit().putStringSet("pendientes", pendientes() + id).apply() }

    @Synchronized fun desencolar(id: String) { p.edit().putStringSet("pendientes", pendientes() - id).apply() }

    fun yaEnviado(id: String) = id in (p.getStringSet("enviados", emptySet()) ?: emptySet())

    @Synchronized fun marcarEnviado(id: String) {
        p.edit().putStringSet("enviados", (p.getStringSet("enviados", emptySet()) ?: emptySet()) + id).apply()
    }

    /** Para la copia de seguridad: solo los propios. */
    fun exportar(): JSONArray = EjerciciosPropios.listaAJson(propios())

    /** Para la copia de seguridad: los de la comunidad que se usan en rutinas o sesiones, para que se restauren aunque se retiren. */
    @Synchronized fun exportarComunidadEnUso(): JSONArray {
        val enUso = usados()
        val l = (comunidad().filter { it.id in enUso } + retenidos()).distinctBy { it.id }
        return EjerciciosPropios.listaAJson(l)
    }

    /** Guarda los de la copia como retenidos (y como en uso); los que ya están en la lista de la comunidad no se duplican. */
    @Synchronized fun importarComunidadEnUso(a: JSONArray?) {
        val nuevos = EjerciciosPropios.listaDeJson(a, EjerciciosPropios.PREFIJO_COMUNIDAD)
        if (nuevos.isEmpty()) return
        p.edit().putStringSet("usados", usados() + nuevos.map { it.id }).apply()
        val l = (retenidos() + nuevos).distinctBy { it.id }
        p.edit().putString("retenidos", EjerciciosPropios.listaAJson(l).toString()).apply()
        cargar()
    }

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
