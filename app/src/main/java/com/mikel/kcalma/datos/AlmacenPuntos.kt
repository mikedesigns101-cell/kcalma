package com.mikel.kcalma.datos

import android.content.Context
import com.mikel.kcalma.dominio.Entrenador
import com.mikel.kcalma.dominio.Insignias
import com.mikel.kcalma.dominio.Pesada
import com.mikel.kcalma.dominio.Puntos
import com.mikel.kcalma.dominio.Recorrido
import com.mikel.kcalma.dominio.Recorridos
import com.mikel.kcalma.dominio.Sesion
import com.mikel.kcalma.dominio.Sobre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.time.LocalDate
import kotlin.random.asKotlinRandom

/**
 * Puntos, gasto y colección de insignias, en sus propias SharedPreferences (fichero `puntos`).
 * Los días ya cerrados se fijan en [base] para que no se pierdan si los datos de origen se recortan (la movilidad guarda 60 días).
 */
class AlmacenPuntos(contexto: Context) {
    private val p = contexto.applicationContext.getSharedPreferences("puntos", Context.MODE_PRIVATE)

    /** Todo lo de los puntos (saldo, colección, insignia llevada) para la copia de la cuenta. */
    fun exportar(): org.json.JSONObject = org.json.JSONObject().apply {
        p.all.forEach { (k, v) -> put(k, org.json.JSONObject().put("t", v?.javaClass?.simpleName ?: "").put("v", v.toString())) }
    }

    fun importar(o: org.json.JSONObject) {
        val e = p.edit().clear()
        o.keys().forEach { k ->
            val x = o.getJSONObject(k); val v = x.getString("v")
            when (x.getString("t")) {
                "Integer" -> e.putInt(k, v.toInt()); "Long" -> e.putLong(k, v.toLong())
                "Boolean" -> e.putBoolean(k, v.toBoolean()); "Float" -> e.putFloat(k, v.toFloat())
                "HashSet", "LinkedHashSet" -> e.putStringSet(k, v.trim('[', ']').split(", ").filter { it.isNotEmpty() }.toSet())
                else -> e.putString(k, v)
            }
        }
        e.apply()
    }

    /** Día en que se empezó a contar; antes de eso no hay puntos. Se fija la primera vez que se pregunta. */
    private fun inicio(hoy: LocalDate): LocalDate =
        p.getString("inicio", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: hoy.also { p.edit().putString("inicio", it.toString()).apply() }

    /** Puntos ganados hasta [hoy] (sin restar lo gastado). */
    suspend fun ganados(
        diario: Diario, sesiones: List<Sesion>, recorridos: List<Recorrido>, pesos: List<Pesada>,
        movilidad: Set<LocalDate>, objetivoKcal: Int, hoy: LocalDate = LocalDate.now(),
    ): Int = withContext(Dispatchers.IO) {
        val inicio = inicio(hoy)
        val ayer = hoy.minusDays(1)
        var cerrado = p.getString("cerrado", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: inicio.minusDays(1)
        // Sobre de bienvenida: se empieza con lo justo para abrir el primero
        var base = p.getInt("base", Puntos.BIENVENIDA)
        var racha = p.getInt("racha", 0)
        val desde = cerrado.plusDays(1)
        if (desde.isAfter(hoy)) return@withContext base
        val comidas = diario.resumenDesde(desde.toString())
        val entrenos = sesiones.filter { it.terminada }.groupingBy { Entrenador.fecha(it.inicio) }.eachCount()
        val actividad = recorridos.filter { it.fin != null }.groupBy { Recorridos.fecha(it.inicio) }.mapValues { (_, l) -> l.maxOf { it.segundos } }
        val pesados = pesos.map { it.fecha }.toSet()
        val datos = { d: LocalDate ->
            val c = comidas[d.toString()]
            Puntos.Dia(
                comidas = c?.first ?: 0, kcal = c?.second ?: 0.0, entrenos = entrenos[d] ?: 0,
                actividadSegundos = actividad[d] ?: 0, pesado = d.toString() in pesados, movilidad = d in movilidad,
            )
        }
        if (cerrado.isBefore(ayer)) {
            val t = Puntos.tramo(desde, ayer, hoy, racha, objetivoKcal, datos)
            base += t.puntos; racha = t.racha; cerrado = ayer
            p.edit().putInt("base", base).putInt("racha", racha).putString("cerrado", cerrado.toString()).apply()
        }
        base + Puntos.tramo(cerrado.plusDays(1), hoy, hoy, racha, objetivoKcal, datos).puntos
    }

    /** Lo gastado en sobres, ya descontadas las devoluciones por repetidas. */
    val gastado: Int get() = p.getInt("gastado", 0)

    /** Ids de las insignias conseguidas. */
    val coleccion: Set<String> get() = (p.getString("coleccion", "") ?: "").split(',').filter { it.isNotBlank() }.toSet()

    /** La insignia que se lleva junto al apodo en Amigos, si está en la colección. */
    var llevada: String?
        get() = p.getString("llevada", null)?.takeIf { it in coleccion }
        set(v) { p.edit().apply { if (v == null) remove("llevada") else putString("llevada", v) }.apply() }

    /** Abre un sobre si el [saldo] llega; null si no. Guarda el gasto y la insignia. */
    fun abrirSobre(saldo: Int): Sobre? {
        if (saldo < Insignias.COSTE_SOBRE) return null
        val sobre = Insignias.sortear(SecureRandom().asKotlinRandom(), coleccion)
        p.edit()
            .putInt("gastado", gastado + Insignias.COSTE_SOBRE - if (sobre.repetida) Insignias.REPETIDA else 0)
            .putString("coleccion", (coleccion + sobre.insignia.id).joinToString(","))
            .apply()
        return sobre
    }
}
