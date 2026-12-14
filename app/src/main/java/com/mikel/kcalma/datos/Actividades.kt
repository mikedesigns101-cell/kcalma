package com.mikel.kcalma.datos

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mikel.kcalma.dominio.PuntoGps
import com.mikel.kcalma.dominio.Recorrido
import com.mikel.kcalma.dominio.Recorridos
import com.mikel.kcalma.dominio.TipoRecorrido
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Caminatas, carreras y salidas en bici (actividades.db). Cada punto del GPS se guarda al llegar, así que una
 * actividad en curso sobrevive a que Android cierre la app. Los recorridos se guardan solo en el móvil (D88).
 */
class Actividades private constructor(contexto: Context) : SQLiteOpenHelper(contexto, "actividades.db", null, 2) {
    companion object {
        @Volatile private var instancia: Actividades? = null

        /** Una sola instancia para la app y el servicio del GPS. */
        fun de(contexto: Context): Actividades =
            instancia ?: synchronized(this) { instancia ?: Actividades(contexto.applicationContext).also { instancia = it } }
    }

    private val cambios = MutableStateFlow(0)
    private fun avisar() { cambios.value++ }

    override fun onCreate(bd: SQLiteDatabase) {
        bd.execSQL(
            "CREATE TABLE actividades (id INTEGER PRIMARY KEY, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fin INTEGER, " +
                "segundos INTEGER NOT NULL DEFAULT 0, metros REAL NOT NULL DEFAULT 0, desnivel REAL NOT NULL DEFAULT 0, " +
                "kcal INTEGER NOT NULL DEFAULT 0, esfuerzo INTEGER NOT NULL DEFAULT 0, reanudado INTEGER, segmento INTEGER NOT NULL DEFAULT 0)"
        )
        bd.execSQL(
            "CREATE TABLE puntos (id INTEGER PRIMARY KEY, actividad INTEGER NOT NULL, t INTEGER NOT NULL, lat REAL NOT NULL, " +
                "lon REAL NOT NULL, alt REAL, precision REAL NOT NULL, segmento INTEGER NOT NULL DEFAULT 0)"
        )
        bd.execSQL("CREATE INDEX idx_puntos_actividad ON puntos(actividad, t)")
    }

    override fun onUpgrade(bd: SQLiteDatabase, antes: Int, ahora: Int) {
        // v2 (0.12.0): las kcal pasan a ser netas, (MET − 1) en lugar de MET (propuesta #19). Las ya guardadas se
        // escalan por (MET − 1) / MET con la velocidad media de cada una; el desnivel es poco y se escala igual.
        if (antes < 2) bd.rawQuery("SELECT id, tipo, segundos, metros, kcal FROM actividades", null).use { c ->
            while (c.moveToNext()) {
                val met = Recorridos.met(TipoRecorrido.de(c.getString(1)), Recorridos.kmh(c.getDouble(3), c.getLong(2)))
                if (met <= 0) continue
                val kcal = (c.getInt(4) * ((met - 1.0).coerceAtLeast(0.0) / met)).toInt()
                bd.execSQL("UPDATE actividades SET kcal = ? WHERE id = ?", arrayOf<Any>(kcal, c.getLong(0)))
            }
        }
    }

    private fun recorrido(c: Cursor) = Recorrido(
        id = c.getLong(0), tipo = TipoRecorrido.de(c.getString(1)), inicio = c.getLong(2),
        fin = if (c.isNull(3)) null else c.getLong(3), segundos = c.getLong(4), metros = c.getDouble(5),
        desnivel = c.getDouble(6), kcal = c.getInt(7), esfuerzo = c.getInt(8),
        reanudado = if (c.isNull(9)) null else c.getLong(9), segmento = c.getInt(10),
    )

    private val columnas = "id, tipo, inicio, fin, segundos, metros, desnivel, kcal, esfuerzo, reanudado, segmento"

    private fun consulta(donde: String, args: Array<String>? = null): List<Recorrido> =
        readableDatabase.rawQuery("SELECT $columnas FROM actividades $donde", args).use { c ->
            buildList { while (c.moveToNext()) add(recorrido(c)) }
        }

    /** Las terminadas, de la más reciente a la más antigua. */
    fun terminadas(): Flow<List<Recorrido>> = cambios.map { leerTerminadas() }.flowOn(Dispatchers.IO)

    fun leerTerminadas(): List<Recorrido> = consulta("WHERE fin IS NOT NULL ORDER BY inicio DESC")

    fun obtener(id: Long): Recorrido? = consulta("WHERE id = ?", arrayOf(id.toString())).firstOrNull()

    fun observar(id: Long): Flow<Recorrido?> = cambios.map { obtener(id) }.flowOn(Dispatchers.IO)

    /** La que está a medias (como mucho una). */
    fun enCurso(): Recorrido? = consulta("WHERE fin IS NULL ORDER BY inicio DESC LIMIT 1").firstOrNull()

    fun puntos(id: Long): List<PuntoGps> =
        readableDatabase.rawQuery("SELECT t, lat, lon, alt, precision, segmento FROM puntos WHERE actividad = ? ORDER BY t", arrayOf(id.toString())).use { c ->
            buildList {
                while (c.moveToNext()) add(PuntoGps(c.getLong(0), c.getDouble(1), c.getDouble(2), if (c.isNull(3)) null else c.getDouble(3), c.getFloat(4), c.getInt(5)))
            }
        }

    /** Empieza una actividad (si ya había otra a medias, devuelve esa). */
    fun empezar(tipo: TipoRecorrido, ahora: Long): Long {
        enCurso()?.let { return it.id }
        val id = writableDatabase.insert("actividades", null, ContentValues().apply {
            put("tipo", tipo.name); put("inicio", ahora); put("reanudado", ahora); put("segmento", 0)
        })
        avisar()
        return id
    }

    fun anadirPunto(id: Long, p: PuntoGps, metros: Double, desnivel: Double, kcal: Int) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            bd.insert("puntos", null, ContentValues().apply {
                put("actividad", id); put("t", p.t); put("lat", p.lat); put("lon", p.lon)
                if (p.alt != null) put("alt", p.alt) else putNull("alt")
                put("precision", p.precision.toDouble()); put("segmento", p.segmento)
            })
            bd.update("actividades", ContentValues().apply { put("metros", metros); put("desnivel", desnivel); put("kcal", kcal) }, "id = ?", arrayOf(id.toString()))
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        avisar()
    }

    /** Pausa: el tiempo hasta ahora se suma a los segundos en movimiento. */
    fun pausar(id: Long, ahora: Long) {
        val r = obtener(id) ?: return
        if (r.reanudado == null) return
        writableDatabase.update("actividades", ContentValues().apply { put("segundos", r.segundosA(ahora)); putNull("reanudado") }, "id = ?", arrayOf(id.toString()))
        avisar()
    }

    /** Seguir tras una pausa: empieza un segmento nuevo (no se une con una línea al punto de antes). */
    fun seguir(id: Long, ahora: Long) {
        val r = obtener(id) ?: return
        if (r.reanudado != null) return
        writableDatabase.update("actividades", ContentValues().apply { put("reanudado", ahora); put("segmento", r.segmento + 1) }, "id = ?", arrayOf(id.toString()))
        avisar()
    }

    /** Termina y calcula todo con los puntos guardados. */
    fun terminar(id: Long, ahora: Long, pesoKg: Double): Recorrido? {
        val r = obtener(id) ?: return null
        val pts = puntos(id)
        val segundos = r.segundosA(ahora)
        val metros = Recorridos.distancia(pts)
        val desnivel = Recorridos.desnivel(pts)
        val kcal = Recorridos.kcal(r.tipo, metros, segundos, desnivel, pesoKg)
        val esfuerzo = Recorridos.esfuerzo(kcal, segundos, pesoKg)
        writableDatabase.update("actividades", ContentValues().apply {
            put("fin", ahora); put("segundos", segundos); put("metros", metros); put("desnivel", desnivel)
            put("kcal", kcal); put("esfuerzo", esfuerzo); putNull("reanudado")
        }, "id = ?", arrayOf(id.toString()))
        avisar()
        return obtener(id)
    }

    /** Para la copia de seguridad: todas las actividades y sus puntos. */
    fun exportar(): org.json.JSONObject {
        val bd = readableDatabase
        return org.json.JSONObject()
            .put("actividades", bd.rawQuery("SELECT * FROM actividades", null).use { CopiaFormato.filas(it) })
            .put("puntos", bd.rawQuery("SELECT * FROM puntos", null).use { CopiaFormato.filas(it) })
    }

    /** Sustituye las actividades por las de la copia (importar dos veces deja lo mismo). */
    fun importar(o: org.json.JSONObject) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            bd.delete("puntos", null, null)
            bd.delete("actividades", null, null)
            CopiaFormato.insertar(bd, "actividades", o.optJSONArray("actividades"))
            CopiaFormato.insertar(bd, "puntos", o.optJSONArray("puntos"))
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        avisar()
    }

    fun borrar(id: Long) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            bd.delete("puntos", "actividad = ?", arrayOf(id.toString()))
            bd.delete("actividades", "id = ?", arrayOf(id.toString()))
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        avisar()
    }
}
