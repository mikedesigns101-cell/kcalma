package com.mikel.kcalma.datos

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mikel.kcalma.dominio.Alimento
import com.mikel.kcalma.dominio.ComidaDia
import com.mikel.kcalma.dominio.Entrada
import com.mikel.kcalma.dominio.Unidad
import com.mikel.kcalma.dominio.normalizar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Comida habitual guardada para repetirla con un toque. */
data class Habitual(val id: Long, val nombre: String, val entradas: List<Entrada>)

/**
 * Datos del usuario (diario.db): lo que come, sus comidas habituales y los productos
 * traídos de Open Food Facts. Cada fila guarda una copia completa del alimento.
 */
class Diario(private val contexto: Context) : SQLiteOpenHelper(contexto, "diario.db", null, 6) {

    /** Sube cada vez que algo cambia, para que las pantallas vuelvan a leer. */
    private val cambios = MutableStateFlow(0)

    private val alimento = "nombre TEXT NOT NULL, marca TEXT, supermercado TEXT, codigo_barras TEXT, generico INTEGER, " +
        "racion TEXT, racion_g REAL, envase_g REAL, kcal REAL, proteinas REAL, hidratos REAL, grasas REAL, " +
        "azucares REAL, saturadas REAL, fibra REAL, sal REAL"

    override fun onCreate(bd: SQLiteDatabase) {
        bd.execSQL("CREATE TABLE entradas (id INTEGER PRIMARY KEY, fecha TEXT NOT NULL, comida INTEGER NOT NULL, gramos REAL, unidad TEXT, cantidad REAL, creado INTEGER, planificada INTEGER DEFAULT 0, $alimento)")
        bd.execSQL("CREATE INDEX idx_fecha ON entradas(fecha)")
        bd.execSQL("CREATE TABLE productos (id INTEGER PRIMARY KEY, busca TEXT, $alimento)")
        bd.execSQL("CREATE UNIQUE INDEX idx_producto_codigo ON productos(codigo_barras)")
        bd.execSQL("CREATE TABLE habituales (id INTEGER PRIMARY KEY, nombre TEXT NOT NULL, creado INTEGER)")
        bd.execSQL("CREATE TABLE habitual_items (id INTEGER PRIMARY KEY, habitual_id INTEGER, gramos REAL, unidad TEXT, cantidad REAL, $alimento)")
        crearPlatos(bd)
        crearPreferidos(bd)
        crearComunidad(bd)
        crearMedidasYFotos(bd)
    }

    /** v4: el alimento que el usuario eligió al corregir a la IA, para acertar la próxima vez. */
    private fun crearPreferidos(bd: SQLiteDatabase) {
        bd.execSQL("CREATE TABLE IF NOT EXISTS preferidos (busca TEXT PRIMARY KEY, $alimento)")
    }

    /** v5: alimentos de la comunidad, copia de la lista que se baja de GitHub; se rehace entera en cada descarga. */
    private fun crearComunidad(bd: SQLiteDatabase) {
        bd.execSQL("CREATE TABLE IF NOT EXISTS comunidad (id INTEGER PRIMARY KEY, busca TEXT, $alimento)")
        bd.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_comunidad_codigo ON comunidad(codigo_barras)")
    }

    /** v6: medidas del cuerpo (cm) y fotos de progreso (solo el nombre del fichero; la foto vive en filesDir/fotos). */
    private fun crearMedidasYFotos(bd: SQLiteDatabase) {
        bd.execSQL("CREATE TABLE IF NOT EXISTS medidas (id INTEGER PRIMARY KEY, fecha TEXT NOT NULL, cintura REAL, cadera REAL, pecho REAL, brazo REAL, muslo REAL)")
        bd.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_medidas_fecha ON medidas(fecha)")
        bd.execSQL("CREATE TABLE IF NOT EXISTS fotos (id INTEGER PRIMARY KEY, fecha TEXT NOT NULL, fichero TEXT NOT NULL)")
    }

    /** v6: entradas planificadas (0 = confirmada). Las filas que ya había quedan como confirmadas. */
    private fun anadirPlanificada(bd: SQLiteDatabase) {
        val existe = bd.rawQuery("PRAGMA table_info(entradas)", null).use { c ->
            generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) else null }.any { it == "planificada" }
        }
        if (!existe) bd.execSQL("ALTER TABLE entradas ADD COLUMN planificada INTEGER DEFAULT 0")
        bd.execSQL("UPDATE entradas SET planificada = 0 WHERE planificada IS NULL")
    }

    /** v3: platos caseros (la olla entera y sus raciones). */
    private fun crearPlatos(bd: SQLiteDatabase) {
        bd.execSQL("CREATE TABLE IF NOT EXISTS platos (id INTEGER PRIMARY KEY, nombre TEXT NOT NULL, raciones INTEGER, creado INTEGER)")
        bd.execSQL("CREATE TABLE IF NOT EXISTS plato_items (id INTEGER PRIMARY KEY, plato_id INTEGER, gramos REAL, $alimento)")
    }

    override fun onUpgrade(bd: SQLiteDatabase, antes: Int, ahora: Int) {
        // Migraciones siempre sin borrar datos del usuario.
        if (antes < 2) corregirGenericos(bd)
        if (antes < 3) crearPlatos(bd)
        if (antes < 4) crearPreferidos(bd)
        if (antes < 5) crearComunidad(bd)
        if (antes < 6) { anadirPlanificada(bd); crearMedidasYFotos(bd) }
    }

    /** v2: lo ya apuntado con genéricos de BEDCA que tenían datos erróneos (ver datos/scripts/07_correcciones.py). */
    private fun corregirGenericos(bd: SQLiteDatabase) {
        CORRECCIONES.forEach { (nombre, v) ->
            val campos = listOf("kcal", "proteinas", "hidratos", "grasas", "fibra").zip(v.toList()).filter { it.second != null }
            val sql = "UPDATE %s SET " + campos.joinToString { "${it.first} = ?" } + " WHERE generico = 1 AND nombre = ?"
            val args = campos.map { it.second as Any } + nombre
            listOf("entradas", "habitual_items").forEach { tabla -> bd.execSQL(sql.format(tabla), args.toTypedArray()) }
        }
    }

    // ---------- Copia de seguridad ----------

    private val TABLAS = listOf("entradas", "productos", "habituales", "habitual_items", "platos", "plato_items", "preferidos", "medidas")

    /** Todas las tablas en JSON (fila = objeto columna → valor). */
    fun exportar(): org.json.JSONObject {
        val o = org.json.JSONObject()
        TABLAS.forEach { t ->
            val filas = org.json.JSONArray()
            readableDatabase.query(t, null, null, null, null, null, null).use { c ->
                while (c.moveToNext()) {
                    val f = org.json.JSONObject()
                    for (i in 0 until c.columnCount) when (c.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> f.put(c.getColumnName(i), c.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> f.put(c.getColumnName(i), c.getDouble(i))
                        Cursor.FIELD_TYPE_STRING -> f.put(c.getColumnName(i), c.getString(i))
                        else -> {}
                    }
                    filas.put(f)
                }
            }
            o.put(t, filas)
        }
        return o
    }

    /** Sustituye todo el diario por el de la copia, en una sola transacción. */
    fun importar(o: org.json.JSONObject) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            TABLAS.forEach { t ->
                val filas = o.optJSONArray(t)
                // Las copias de antes de la 0.10 no traen medidas: las que haya en el móvil se quedan
                if (filas == null && t == "medidas") return@forEach
                bd.delete(t, null, null)
                if (filas == null) return@forEach
                for (i in 0 until filas.length()) {
                    val f = filas.getJSONObject(i)
                    val v = ContentValues()
                    f.keys().forEach { k ->
                        when (val x = f.get(k)) {
                            is Int -> v.put(k, x.toLong()); is Long -> v.put(k, x)
                            is Double -> v.put(k, x); is Number -> v.put(k, x.toDouble())
                            else -> v.put(k, x.toString())
                        }
                    }
                    bd.insert(t, null, v)
                }
            }
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        avisar()
    }

    // ---------- Diario ----------

    /** Solo lo confirmado: es lo que cuenta en totales, widget, recordatorios, amigos y competición. */
    fun entradasDe(fecha: String): Flow<List<Entrada>> =
        cambios.map { leerEntradas("fecha = ?", arrayOf(fecha), "creado") }.flowOn(Dispatchers.IO)

    /** Todo lo del día, también lo planificado, para las listas de Hoy y de cada comida. */
    fun entradasDelDia(fecha: String): Flow<List<Entrada>> =
        cambios.map { leerEntradas("fecha = ?", arrayOf(fecha), "creado", incluirPlanificadas = true) }.flowOn(Dispatchers.IO)

    /** Totales por día (aaaa-mm-dd) desde [fecha], para Progreso. */
    fun totalesDesde(fecha: String): Flow<Map<String, com.mikel.kcalma.dominio.Nutrientes>> =
        cambios.map {
            leerEntradas("fecha >= ?", arrayOf(fecha), "fecha").groupBy { it.fecha }
                .mapValues { (_, l) -> l.fold(com.mikel.kcalma.dominio.Nutrientes()) { s, e -> s + e.nutrientes } }
        }.flowOn(Dispatchers.IO)

    /** Por fecha desde [fecha]: cuántas comidas distintas tienen algo apuntado y las kcal (solo lo confirmado). Para Puntos. */
    fun resumenDesde(fecha: String): Map<String, Pair<Int, Double>> =
        leerEntradas("fecha >= ?", arrayOf(fecha), "fecha").groupBy { it.fecha }
            .mapValues { (_, l) -> l.map { it.comida }.distinct().size to l.sumOf { it.nutrientes.kcal } }

    /** Lo apuntado en una fecha futura se guarda como planificado (ver [com.mikel.kcalma.dominio.Planificadas]). */
    fun anadir(
        fecha: String, comida: ComidaDia, alimento: Alimento, gramos: Double, unidad: Unidad, cantidad: Double,
        planificada: Boolean = com.mikel.kcalma.dominio.Planificadas.esPlan(fecha),
    ) {
        val v = valores(alimento).apply {
            put("fecha", fecha); put("comida", comida.ordinal); put("gramos", gramos)
            put("unidad", unidad.name); put("cantidad", cantidad); put("creado", System.currentTimeMillis())
            put("planificada", if (planificada) 1 else 0)
        }
        writableDatabase.insert("entradas", null, v)
        avisar()
    }

    /** Pantallas y widget vuelven a leer. */
    private fun avisar() {
        cambios.value++
        com.mikel.kcalma.widget.WidgetHoy.refrescar(contexto)
    }

    fun actualizar(id: Long, gramos: Double, unidad: Unidad, cantidad: Double) {
        val v = ContentValues().apply { put("gramos", gramos); put("unidad", unidad.name); put("cantidad", cantidad) }
        writableDatabase.update("entradas", v, "id = ?", arrayOf(id.toString()))
        avisar()
    }

    /** Confirma las planificadas [ids]: pasan a contar como comidas. */
    fun confirmar(ids: List<Long>) {
        if (ids.isEmpty()) return
        writableDatabase.update("entradas", ContentValues().apply { put("planificada", 0) }, "id IN (${ids.joinToString(",")})", null)
        avisar()
    }

    /** Pasa las entradas [ids] a otra comida del mismo día. */
    fun mover(ids: List<Long>, comida: ComidaDia) {
        if (ids.isEmpty()) return
        val v = ContentValues().apply { put("comida", comida.ordinal) }
        writableDatabase.update("entradas", v, "id IN (${ids.joinToString(",")})", null)
        avisar()
    }

    /** La última cantidad apuntada de cada alimento (clave nombre|marca), para empezar con ella. */
    fun ultimasCantidades(): Map<String, Entrada> =
        leerEntradas(null, null, "creado DESC", 400).distinctBy { clave(it.alimento) }.associateBy { clave(it.alimento) }

    fun ultimaDe(a: Alimento): Entrada? =
        leerEntradas("nombre = ? AND IFNULL(marca, '') = ?", arrayOf(a.nombre, a.marca ?: ""), "creado DESC", 1).firstOrNull()

    fun borrar(id: Long) {
        writableDatabase.delete("entradas", "id = ?", arrayOf(id.toString()))
        avisar()
    }

    companion object {
        fun clave(a: Alimento) = a.nombre + "|" + (a.marca ?: "")
    }

    /** Últimos alimentos distintos que se han apuntado. */
    fun recientes(limite: Int = 8): List<Alimento> {
        val vistos = mutableSetOf<String>()
        return leerEntradas(null, null, "creado DESC", 60).map { it.alimento }
            .filter { vistos.add(it.nombre + "|" + it.marca) }.take(limite)
    }

    /** Lo apuntado en [comida] el último día anterior a [antesDe] en que se apuntó algo en ella. */
    fun ultimaComida(comida: ComidaDia, antesDe: String): List<Entrada> {
        val fecha = readableDatabase.rawQuery(
            "SELECT MAX(fecha) FROM entradas WHERE comida = ? AND fecha < ? AND IFNULL(planificada, 0) = 0", arrayOf(comida.ordinal.toString(), antesDe),
        ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null } ?: return emptyList()
        return leerEntradas("comida = ? AND fecha = ?", arrayOf(comida.ordinal.toString(), fecha), "creado")
    }

    /**
     * Lo que más se repite en [comida] desde [desde] (al menos 2 veces), con la cantidad de la última vez,
     * para añadirlo de un toque tal cual se suele tomar.
     */
    fun frecuentes(comida: ComidaDia, desde: String, limite: Int = 6): List<Entrada> =
        leerEntradas("comida = ? AND fecha >= ?", arrayOf(comida.ordinal.toString(), desde), "creado DESC")
            .groupBy { it.alimento.nombre + "|" + it.alimento.marca }
            .values.filter { it.size >= 2 }
            .sortedByDescending { it.size }
            .take(limite).map { it.first() }

    /** Por defecto solo confirmadas: así ninguna consulta de totales, recientes o frecuentes cuenta lo planificado. */
    private fun leerEntradas(donde: String?, args: Array<String>?, orden: String, limite: Int? = null, incluirPlanificadas: Boolean = false): List<Entrada> {
        val filtro = if (incluirPlanificadas) donde else listOfNotNull(donde, "IFNULL(planificada, 0) = 0").joinToString(" AND ")
        return readableDatabase.query("entradas", null, filtro, args, null, null, orden, limite?.toString()).use { c ->
            generateSequence { if (c.moveToNext()) c.entrada("fecha") else null }.toList()
        }
    }

    // ---------- Medidas y fotos ----------

    fun medidas(): Flow<List<com.mikel.kcalma.dominio.Medida>> = cambios.map { leerMedidas() }.flowOn(Dispatchers.IO)

    private fun leerMedidas(): List<com.mikel.kcalma.dominio.Medida> =
        readableDatabase.query("medidas", null, null, null, null, null, "fecha").use { c ->
            generateSequence {
                if (!c.moveToNext()) null else com.mikel.kcalma.dominio.Medida(
                    c.getLong(c.getColumnIndexOrThrow("id")), c.getString(c.getColumnIndexOrThrow("fecha")),
                    com.mikel.kcalma.dominio.Zona.entries.mapNotNull { z -> c.d(z.columna)?.let { z to it } }.toMap(),
                )
            }.toList()
        }

    /** Guarda las medidas de [fecha]; si ese día ya había, solo cambia las zonas nuevas. */
    fun guardarMedidas(fecha: String, nuevas: Map<com.mikel.kcalma.dominio.Zona, Double>) {
        if (nuevas.isEmpty()) return
        val previo = leerMedidas().firstOrNull { it.fecha == fecha }
        val v = ContentValues().apply {
            put("fecha", fecha)
            nuevas.forEach { (z, cm) -> put(z.columna, cm) }
        }
        if (previo != null) writableDatabase.update("medidas", v, "id = ?", arrayOf(previo.id.toString()))
        else writableDatabase.insert("medidas", null, v)
        cambios.value++
    }

    fun borrarMedidas(id: Long) { writableDatabase.delete("medidas", "id = ?", arrayOf(id.toString())); cambios.value++ }

    fun fotos(): Flow<List<com.mikel.kcalma.dominio.Foto>> = cambios.map {
        readableDatabase.query("fotos", null, null, null, null, null, "fecha DESC, id DESC").use { c ->
            generateSequence {
                if (c.moveToNext()) com.mikel.kcalma.dominio.Foto(c.getLong(c.getColumnIndexOrThrow("id")), c.s("fecha") ?: "", c.s("fichero") ?: "") else null
            }.toList()
        }
    }.flowOn(Dispatchers.IO)

    fun anadirFoto(fecha: String, fichero: String) {
        writableDatabase.insert("fotos", null, ContentValues().apply { put("fecha", fecha); put("fichero", fichero) })
        cambios.value++
    }

    fun borrarFoto(id: Long) { writableDatabase.delete("fotos", "id = ?", arrayOf(id.toString())); cambios.value++ }

    // ---------- Comidas habituales ----------

    fun guardarHabitual(nombre: String, entradas: List<Entrada>) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            val id = bd.insert("habituales", null, ContentValues().apply {
                put("nombre", nombre); put("creado", System.currentTimeMillis())
            })
            entradas.forEach { e ->
                bd.insert("habitual_items", null, valores(e.alimento).apply {
                    put("habitual_id", id); put("gramos", e.gramos); put("unidad", e.unidad.name); put("cantidad", e.cantidad)
                })
            }
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        cambios.value++
    }

    fun habituales(): List<Habitual> {
        val bd = readableDatabase
        val cabeceras = bd.query("habituales", arrayOf("id", "nombre"), null, null, null, null, "creado DESC").use { c ->
            generateSequence { if (c.moveToNext()) c.getLong(0) to c.getString(1) else null }.toList()
        }
        return cabeceras.map { (id, nombre) ->
            val items = bd.query("habitual_items", null, "habitual_id = ?", arrayOf(id.toString()), null, null, "id").use { c ->
                generateSequence { if (c.moveToNext()) c.entrada(null) else null }.toList()
            }
            Habitual(id, nombre, items)
        }
    }

    fun borrarHabitual(id: Long) {
        writableDatabase.delete("habitual_items", "habitual_id = ?", arrayOf(id.toString()))
        writableDatabase.delete("habituales", "id = ?", arrayOf(id.toString()))
        cambios.value++
    }

    // ---------- Platos caseros ----------

    fun platos(): List<com.mikel.kcalma.dominio.Plato> {
        val bd = readableDatabase
        val cabeceras = bd.query("platos", arrayOf("id", "nombre", "raciones"), null, null, null, null, "nombre COLLATE NOCASE").use { c ->
            generateSequence { if (c.moveToNext()) Triple(c.getLong(0), c.getString(1), c.getInt(2)) else null }.toList()
        }
        return cabeceras.map { (id, nombre, raciones) ->
            val items = bd.query("plato_items", null, "plato_id = ?", arrayOf(id.toString()), null, null, "id").use { c ->
                generateSequence { if (c.moveToNext()) com.mikel.kcalma.dominio.Ingrediente(c.alimento(), c.d("gramos") ?: 0.0) else null }.toList()
            }
            com.mikel.kcalma.dominio.Plato(id, nombre, raciones, items)
        }
    }

    /** Crea ([Plato.id] = 0) o sustituye un plato. */
    fun guardarPlato(p: com.mikel.kcalma.dominio.Plato) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            val v = ContentValues().apply { put("nombre", p.nombre); put("raciones", p.raciones); put("creado", System.currentTimeMillis()) }
            val id = if (p.id > 0) {
                bd.update("platos", v, "id = ?", arrayOf(p.id.toString()))
                bd.delete("plato_items", "plato_id = ?", arrayOf(p.id.toString()))
                p.id
            } else bd.insert("platos", null, v)
            p.ingredientes.forEach { i -> bd.insert("plato_items", null, valores(i.alimento).apply { put("plato_id", id); put("gramos", i.gramos) }) }
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
        cambios.value++
    }

    fun borrarPlato(id: Long) {
        writableDatabase.delete("plato_items", "plato_id = ?", arrayOf(id.toString()))
        writableDatabase.delete("platos", "id = ?", arrayOf(id.toString()))
        cambios.value++
    }

    // ---------- Productos de Open Food Facts guardados ----------

    fun guardarProducto(a: Alimento) {
        val busca = " " + listOfNotNull(a.nombre, a.marca, a.supermercado).joinToString(" ") { normalizar(it) } + " "
        writableDatabase.insertWithOnConflict("productos", null, valores(a).apply { put("busca", busca) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun productoPorCodigo(codigo: String): Alimento? =
        readableDatabase.query("productos", null, "codigo_barras = ?", arrayOf(codigo), null, null, null, "1")
            .use { if (it.moveToFirst()) it.alimento() else null }

    fun buscarProductos(consulta: String): List<Alimento> {
        val palabras = normalizar(consulta).split(' ').filter { it.isNotEmpty() }.take(5)
        if (palabras.isEmpty()) return emptyList()
        return readableDatabase.query(
            "productos", null, palabras.joinToString(" AND ") { "busca LIKE ?" },
            palabras.map { "% $it%" }.toTypedArray(), null, null, null, "10",
        ).use { c -> generateSequence { if (c.moveToNext()) c.alimento() else null }.toList() }
    }

    // ---------- Alimentos de la comunidad ----------

    fun reemplazarComunidad(lista: List<Alimento>) {
        val bd = writableDatabase
        bd.beginTransaction()
        try {
            bd.delete("comunidad", null, null)
            lista.forEach { a ->
                val busca = " " + listOfNotNull(a.nombre, a.marca).joinToString(" ") { normalizar(it) } + " "
                bd.insertWithOnConflict("comunidad", null, valores(a).apply { put("busca", busca) }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            bd.setTransactionSuccessful()
        } finally { bd.endTransaction() }
    }

    fun comunidadPorCodigo(codigo: String): Alimento? =
        readableDatabase.query("comunidad", null, "codigo_barras = ?", arrayOf(codigo), null, null, null, "1")
            .use { if (it.moveToFirst()) it.alimento() else null }

    fun buscarComunidad(consulta: String): List<Alimento> {
        val palabras = normalizar(consulta).split(' ').filter { it.isNotEmpty() }.take(5)
        if (palabras.isEmpty()) return emptyList()
        return readableDatabase.query(
            "comunidad", null, palabras.joinToString(" AND ") { "busca LIKE ?" },
            palabras.map { "% $it%" }.toTypedArray(), null, null, null, "10",
        ).use { c -> generateSequence { if (c.moveToNext()) c.alimento() else null }.toList() }
    }

    fun borrarComunidad(codigo: String) { writableDatabase.delete("comunidad", "codigo_barras = ?", arrayOf(codigo)) }

    // ---------- Correcciones a la IA ----------

    /** [busca] es lo que dijo la IA («pollo pechuga»); [a], lo que el usuario puso en su lugar. */
    fun guardarPreferido(busca: String, a: Alimento) {
        val clave = normalizar(busca).trim()
        if (clave.isNotEmpty()) writableDatabase.insertWithOnConflict("preferidos", null, valores(a).apply { put("busca", clave) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun preferido(busca: String): Alimento? =
        readableDatabase.query("preferidos", null, "busca = ?", arrayOf(normalizar(busca).trim()), null, null, null, "1")
            .use { if (it.moveToFirst()) it.alimento() else null }

    // ---------- Conversión ----------

    private fun valores(a: Alimento) = ContentValues().apply {
        put("nombre", a.nombre); put("marca", a.marca); put("supermercado", a.supermercado)
        put("codigo_barras", a.codigoBarras); put("generico", if (a.generico) 1 else 0)
        put("racion", a.racion); put("racion_g", a.racionG); put("envase_g", a.envaseG)
        put("kcal", a.kcal); put("proteinas", a.proteinas); put("hidratos", a.hidratos); put("grasas", a.grasas)
        put("azucares", a.azucares); put("saturadas", a.saturadas); put("fibra", a.fibra); put("sal", a.sal)
    }

    private fun Cursor.s(c: String) = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getString(it) }
    private fun Cursor.d(c: String) = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getDouble(it) }

    private fun Cursor.alimento() = Alimento(
        nombre = s("nombre") ?: "", marca = s("marca"), supermercado = s("supermercado"),
        codigoBarras = s("codigo_barras"), generico = d("generico") == 1.0,
        racion = s("racion"), racionG = d("racion_g"), envaseG = d("envase_g"),
        kcal = d("kcal") ?: 0.0, proteinas = d("proteinas") ?: 0.0, hidratos = d("hidratos") ?: 0.0, grasas = d("grasas") ?: 0.0,
        azucares = d("azucares"), saturadas = d("saturadas"), fibra = d("fibra"), sal = d("sal"),
    )

    /** [columnaFecha] = null para las filas de comidas habituales, que no tienen fecha ni comida. */
    private fun Cursor.entrada(columnaFecha: String?) = Entrada(
        id = getLong(getColumnIndexOrThrow("id")),
        fecha = columnaFecha?.let { s(it) } ?: "",
        comida = if (columnaFecha != null) ComidaDia.entries[getInt(getColumnIndexOrThrow("comida"))] else ComidaDia.COMIDA,
        alimento = alimento(),
        gramos = d("gramos") ?: 0.0,
        unidad = runCatching { Unidad.valueOf(s("unidad") ?: "") }.getOrDefault(Unidad.GRAMOS),
        cantidad = d("cantidad") ?: 0.0,
        planificada = getColumnIndex("planificada").let { it >= 0 && !isNull(it) && getInt(it) == 1 },
    )
}

/** Mismos valores que CORRECCIONES en datos/scripts/07_correcciones.py: kcal, proteínas, hidratos, grasas, fibra. */
private data class Valores(val kcal: Double?, val p: Double?, val h: Double?, val g: Double?, val f: Double?) {
    fun toList() = listOf(kcal, p, h, g, f)
}

private val CORRECCIONES = mapOf(
    "Arroz, hervido" to Valores(130.0, 2.7, 28.2, 0.3, 0.4),
    "Garbanzo, hervido" to Valores(148.0, 8.9, 18.7, 2.5, 7.6),
    "Lenteja, hervida" to Valores(116.0, 9.0, 12.2, 0.4, 7.9),
    "Judías blancas, cocidas" to Valores(139.0, 9.7, 18.8, 0.4, 6.3),
    "Garbanzo, en conserva" to Valores(120.0, null, null, null, null),
    "Bonito, enlatado en aceite, escurrido" to Valores(null, null, null, 11.0, null),
    "Cangrejo" to Valores(87.0, 18.1, 0.0, 1.1, null),
    "Nécora" to Valores(87.0, 18.1, 0.0, 1.1, null),
    "Chirla" to Valores(47.0, null, null, null, null),
    "Dorada, cruda" to Valores(133.0, null, null, null, null),
    "Jurel, crudo" to Valores(null, null, null, 5.2, null),
    "Kebab" to Valores(173.0, null, null, null, null),
    "Pimienta, negra" to Valores(251.0, null, null, null, null),
    "Pimienta, blanca" to Valores(296.0, null, null, null, null),
    "Puré de patata y queso, en copos" to Valores(350.0, null, null, null, null),
)
