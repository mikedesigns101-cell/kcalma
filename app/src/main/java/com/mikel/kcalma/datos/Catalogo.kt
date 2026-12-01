package com.mikel.kcalma.datos

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.mikel.kcalma.dominio.Alimento
import com.mikel.kcalma.dominio.gramosDeCantidad
import com.mikel.kcalma.dominio.normalizar
import java.io.File

/**
 * Catálogo de alimentos de solo lectura (assets/alimentos.db, generado por
 * datos/scripts/05_bd_movil.py). Se copia al móvil la primera vez y cada vez que
 * cambia VERSION. Nunca se escribe en él: los datos del usuario van en [Diario].
 */
class Catalogo(private val contexto: Context) {
    private var bd: SQLiteDatabase? = null

    /** Subir a la vez que `PRAGMA user_version` del script cuando se regenere la base. */
    private val version = 6

    @Synchronized
    private fun abrir(): SQLiteDatabase {
        bd?.let { return it }
        val archivo = contexto.getDatabasePath("alimentos.db")
        if (!archivo.exists() || versionDe(archivo) != version) copiar(archivo)
        return SQLiteDatabase.openDatabase(archivo.path, null, SQLiteDatabase.OPEN_READONLY).also { bd = it }
    }

    private fun versionDe(archivo: File): Int = try {
        SQLiteDatabase.openDatabase(archivo.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
    } catch (e: Exception) { -1 }

    private fun copiar(archivo: File) {
        archivo.parentFile?.mkdirs()
        val temporal = File(archivo.path + ".tmp")
        contexto.assets.open("alimentos.db").use { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
        archivo.delete()
        temporal.renameTo(archivo)
    }

    /**
     * Busca por palabras (cada una como principio de palabra en nombre, marca o supermercado).
     * [supermercado] = null para todos; "" para solo genéricos.
     */
    /**
     * Busca por palabras (en plural también encuentra el singular). Si se busca un tipo de pasta, añade delante
     * la pasta genérica (seca y cocida), que no se llama «espaguetis» ni «macarrones».
     */
    fun buscar(consulta: String, supermercado: String? = null, limite: Int = 40): List<Alimento> {
        val palabras = normalizar(consulta).split(' ').filter { it.isNotEmpty() }.take(5).map(::singular)
        if (palabras.isEmpty()) return emptyList()
        // «banana» es el genérico «Plátano»: sale delante, para que no gane un producto como «Banana chips»
        if (palabras.any { it in SINONIMOS } && (supermercado == null || supermercado == "")) {
            val genericas = consultar(palabras.map { SINONIMOS[it] ?: it }, "", 6).sortedBy { it.nombre.length }
            return (genericas + consultar(palabras, supermercado, limite)).distinctBy { it.nombre + "|" + it.marca }.take(limite)
        }
        // «huevo a la plancha»: delante, los genéricos del alimento sin la forma de cocinarlo (luego se elige en la ficha)
        val sinCocinar = palabras.filter { w -> w !in VACIAS && COCINADOS.none { w.startsWith(it) } }
        if (sinCocinar.isNotEmpty() && sinCocinar.size < palabras.size && palabras.any { w -> COCINADOS.any { w.startsWith(it) } } && (supermercado == null || supermercado == "")) {
            // Primero el genérico ya hecho así («Pollo, pechuga, plancha»), si lo hay
            val genericas = consultar(palabras.filter { it !in VACIAS }, "", 3) + consultar(sinCocinar, "", 3)
            return (genericas + consultar(palabras, supermercado, limite)).distinctBy { it.nombre + "|" + it.marca }.take(limite)
        }
        val pasta = palabras.indexOfFirst { w -> PASTAS.any { w.startsWith(it) } }
        if (pasta < 0 || (supermercado != null && supermercado != "")) return consultar(palabras, supermercado, limite)
        val genericas = consultar(palabras.toMutableList().apply { set(pasta, "pasta"); add("alimenticia") }, "", 8)
            .sortedWith(compareBy({ "rellena" in it.nombre || "vegetales" in it.nombre }, { it.nombre.length })).take(6)
        return (genericas + consultar(palabras, supermercado, limite)).distinctBy { it.nombre + "|" + it.marca }.take(limite)
    }

    private fun consultar(palabras: List<String>, supermercado: String?, limite: Int): List<Alimento> {
        val condiciones = palabras.map { "busca LIKE ?" }.toMutableList()
        val argumentos = palabras.map { "% $it%" }.toMutableList()
        when (supermercado) {
            null -> {}
            "" -> condiciones += "tipo = 'generico'"
            else -> { condiciones += "supermercado = ?"; argumentos += supermercado }
        }
        argumentos += " ${palabras.first()}%"
        val sql = "SELECT * FROM alimentos WHERE ${condiciones.joinToString(" AND ")} " +
            "ORDER BY (busca LIKE ?) DESC, popularidad DESC, LENGTH(nombre) LIMIT $limite"
        return abrir().rawQuery(sql, argumentos.toTypedArray()).use { c -> generateSequence { if (c.moveToNext()) c.alimento() else null }.toList() }
    }

    companion object {
        /** Palabra que se busca (normalizada y en singular) → cómo se llama el genérico. */
        private val SINONIMOS = mapOf("banana" to "platano", "banano" to "platano")

        private val COCINADOS = listOf("plancha", "frit", "hervid", "horno", "asad", "airfryer", "rebozad", "empanad")
        private val VACIAS = setOf("a", "al", "la", "el", "de", "del", "en", "con", "y")

        private val PASTAS = listOf("espagueti", "spaghetti", "macarron", "tallarin", "fideo", "penne", "fusil", "tagliatelle", "linguine", "lacito")

        /** «macarrones» → «macarron», «lentejas» → «lenteja». Como se busca por inicio de palabra, solo amplía. */
        fun singular(w: String): String = when {
            w.length > 5 && w.endsWith("es") && w[w.length - 3] !in "aeiou" -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") -> w.dropLast(1)
            else -> w
        }
    }

    fun porCodigo(codigo: String): Alimento? =
        abrir().rawQuery("SELECT * FROM alimentos WHERE codigo_barras = ? LIMIT 1", arrayOf(codigo))
            .use { if (it.moveToFirst()) it.alimento() else null }

    private fun Cursor.alimento(): Alimento {
        fun s(c: String) = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getString(it) }
        fun d(c: String) = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getDouble(it) }
        val cantidad = s("cantidad")
        return Alimento(
            nombre = s("nombre") ?: "",
            marca = s("marca"),
            supermercado = s("supermercado"),
            codigoBarras = s("codigo_barras"),
            generico = s("tipo") == "generico",
            racion = s("racion"),
            racionG = d("racion_g"),
            envaseG = gramosDeCantidad(cantidad),
            kcal = d("kcal_100g") ?: 0.0,
            proteinas = d("proteinas_100g") ?: 0.0,
            hidratos = d("hidratos_100g") ?: 0.0,
            grasas = d("grasas_100g") ?: 0.0,
            azucares = d("azucares_100g"),
            saturadas = d("saturadas_100g"),
            fibra = d("fibra_100g"),
            sal = d("sal_100g"),
        )
    }
}
