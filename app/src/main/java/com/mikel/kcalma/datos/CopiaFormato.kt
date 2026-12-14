package com.mikel.kcalma.datos

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

/**
 * Forma del archivo de copia, sin tocar Android: se puede probar con tests unitarios.
 *
 * Formato 1: perfil, diario (con medidas) y entreno.
 * Formato 2: además actividades con GPS, movilidad y grupo de Amigos. Sigue leyendo el 1.
 * Nunca lleva la clave de Gemini ni las fotos de progreso.
 */
object CopiaFormato {
    const val ACTUAL = 2

    fun armar(
        version: String, ahora: Long, perfil: JSONObject, diario: JSONObject, entreno: JSONObject,
        actividades: JSONObject, movilidad: JSONObject, amigos: JSONObject,
    ): JSONObject = JSONObject()
        .put("app", "kcalma").put("formato", ACTUAL).put("version", version).put("creada", ahora)
        .put("perfil", perfil).put("diario", diario).put("entreno", entreno)
        .put("actividades", actividades).put("movilidad", movilidad).put("amigos", amigos)

    /** El JSON del archivo, o null si no es una copia de Kcalma (o está rota). */
    fun leer(texto: String): JSONObject? {
        val o = runCatching { JSONObject(texto) }.getOrNull() ?: return null
        if (o.optString("app") != "kcalma") return null
        if (o.optJSONObject("perfil") == null || o.optJSONObject("diario") == null) return null
        return o
    }

    fun formato(o: JSONObject): Int = o.optInt("formato", 1)

    // ---- Tablas SQLite <-> JSON (las usa Actividades) ----

    fun filas(c: Cursor): JSONArray {
        val filas = JSONArray()
        while (c.moveToNext()) {
            val f = JSONObject()
            for (i in 0 until c.columnCount) when (c.getType(i)) {
                Cursor.FIELD_TYPE_INTEGER -> f.put(c.getColumnName(i), c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> f.put(c.getColumnName(i), c.getDouble(i))
                Cursor.FIELD_TYPE_STRING -> f.put(c.getColumnName(i), c.getString(i))
                else -> {}
            }
            filas.put(f)
        }
        return filas
    }

    fun insertar(bd: SQLiteDatabase, tabla: String, filas: JSONArray?) {
        if (filas == null) return
        for (i in 0 until filas.length()) {
            val f = filas.getJSONObject(i)
            val v = ContentValues()
            f.keys().forEach { k ->
                when (val x = f.get(k)) {
                    is Int -> v.put(k, x.toLong()); is Long -> v.put(k, x)
                    is Number -> v.put(k, x.toDouble())
                    else -> v.put(k, x.toString())
                }
            }
            bd.insert(tabla, null, v)
        }
    }
}
