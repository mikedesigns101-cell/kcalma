package com.mikel.kcalma.datos

import android.content.Context
import com.mikel.kcalma.dominio.EstadoMov
import java.time.LocalDate

/**
 * Lo que se guarda de la movilidad, en sus propias SharedPreferences (fichero `movilidad`).
 * No toca el diario ni los entrenos: la movilidad no cuenta como entreno en Amigos.
 */
class AlmacenMovilidad(contexto: Context) {
    private val p = contexto.applicationContext.getSharedPreferences("movilidad", Context.MODE_PRIVATE)

    fun leer(): EstadoMov = EstadoMov(
        nivel = p.getInt("nivel", 1).coerceIn(1, 5),
        sesionesEnNivel = p.getInt("puntos", 0).coerceAtLeast(0),
        ultimaFecha = p.getString("ultima", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        racha = p.getInt("racha", 0).coerceAtLeast(0),
    )

    /** Días en que se hizo una sesión (los últimos 60), para marcar la semana. */
    fun dias(): Set<LocalDate> = (p.getString("dias", "") ?: "").split(',').mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    /** Para la copia de seguridad. */
    fun exportar(): org.json.JSONObject = org.json.JSONObject()
        .put("nivel", p.getInt("nivel", 1)).put("puntos", p.getInt("puntos", 0)).put("racha", p.getInt("racha", 0))
        .put("ultima", p.getString("ultima", null) ?: "").put("dias", p.getString("dias", "") ?: "")

    fun importar(o: org.json.JSONObject) {
        p.edit()
            .putInt("nivel", o.optInt("nivel", 1)).putInt("puntos", o.optInt("puntos", 0)).putInt("racha", o.optInt("racha", 0))
            .putString("ultima", o.optString("ultima").ifEmpty { null }).putString("dias", o.optString("dias", ""))
            .apply()
    }

    fun guardar(e: EstadoMov, hoy: LocalDate) {
        val dias = (dias() + hoy).sortedDescending().take(60)
        p.edit()
            .putInt("nivel", e.nivel).putInt("puntos", e.sesionesEnNivel).putInt("racha", e.racha)
            .putString("ultima", e.ultimaFecha?.toString())
            .putString("dias", dias.joinToString(","))
            .apply()
    }
}
