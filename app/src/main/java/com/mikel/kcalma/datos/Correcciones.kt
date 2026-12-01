package com.mikel.kcalma.datos

import android.content.Context
import com.mikel.kcalma.BuildConfig
import com.mikel.kcalma.dominio.Correccion
import com.mikel.kcalma.dominio.CorreccionGlobal
import com.mikel.kcalma.dominio.Precision
import com.mikel.kcalma.dominio.normalizar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom

/**
 * La cámara aprende de lo que corrigen los usuarios, sin servidor: al confirmar un plato, las correcciones (solo texto y
 * gramos, nunca la foto) se guardan en una cola y se mandan en lote como comentario de una incidencia fija. Un robot
 * (comunidad/correcciones.py) las agrega y publica comunidad/correcciones.json, que las apps bajan cada pocas horas.
 */
class Correcciones(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("correcciones", Context.MODE_PRIVATE)

    /** Si se ayuda a mejorar la cámara mandando las correcciones. Encendido salvo que el usuario lo apague. */
    var activo: Boolean
        get() = prefs.getBoolean("activo", true)
        set(v) { prefs.edit().putBoolean("activo", v).apply(); if (!v) prefs.edit().remove("cola").apply() }

    /** Identificador al azar de este móvil; no dice nada del usuario. */
    private val movil: String
        get() = prefs.getString("movil", null) ?: ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            .also { prefs.edit().putString("movil", it).apply() }

    @Volatile private var memoria: Map<String, CorreccionGlobal>? = null

    /** Las correcciones de la comunidad ya bajadas (vacío si aún no hay). */
    fun globales(): Map<String, CorreccionGlobal> = memoria ?: leer(prefs.getString("cache", null) ?: "[]").also { memoria = it }

    /** Guarda en la cola las correcciones del plato recién confirmado. Es instantáneo: el envío va aparte. */
    @Synchronized
    fun encolar(lista: List<Correccion>) {
        if (!activo || INCIDENCIA_CORRECCIONES == 0 || lista.isEmpty()) return
        val cola = JSONArray(prefs.getString("cola", "[]"))
        lista.forEach { cola.put(aJson(it)) }
        // Si hay demasiadas pendientes se tiran las más viejas
        val recortada = JSONArray((maxOf(0, cola.length() - MAX_COLA) until cola.length()).map { cola.get(it) })
        prefs.edit().putString("cola", recortada.toString()).apply()
    }

    /** Manda la cola en un solo comentario, como mucho una vez cada [ESPERA_ENVIO_MS]. Si falla, se queda para la próxima. */
    suspend fun enviarPendientes() {
        if (!activo || INCIDENCIA_CORRECCIONES == 0 || !GitHub.hayToken) return
        val lote: JSONArray
        synchronized(this) {
            val cola = JSONArray(prefs.getString("cola", "[]"))
            if (cola.length() == 0 || System.currentTimeMillis() - prefs.getLong("ultimoEnvio", 0) < ESPERA_ENVIO_MS) return
            // Se anota el intento ya, para que tampoco se reintente de golpe si falla
            prefs.edit().putLong("ultimoEnvio", System.currentTimeMillis()).apply()
            lote = JSONArray((0 until minOf(cola.length(), MAX_LOTE)).map { cola.get(it) })
        }
        val cuerpo = JSONObject().put("v", 1).put("m", movil).put("c", lote)
        val ok = GitHub.comentario(INCIDENCIA_CORRECCIONES, "```json\n$cuerpo\n```")
        Registro.anotar("Correcciones de la cámara: ${lote.length()} ${if (ok) "enviadas" else "no enviadas"}")
        if (ok) synchronized(this) {
            val cola = JSONArray(prefs.getString("cola", "[]"))
            prefs.edit().putString("cola", JSONArray((lote.length() until cola.length()).map { cola.get(it) }).toString()).apply()
        }
    }

    /** Baja las correcciones de la comunidad si hace más de [CADA_MS]. Un 404 (aún no hay archivo) no es un error. */
    suspend fun sincronizar(forzar: Boolean = false) = withContext(Dispatchers.IO) {
        if (!forzar && System.currentTimeMillis() - prefs.getLong("ultima", 0) < CADA_MS) return@withContext
        runCatching {
            val c = URL(ARCHIVO).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.setRequestProperty("User-Agent", "Kcalma/${BuildConfig.VERSION_NAME} (Android)")
            if (c.responseCode != 200) { c.disconnect(); prefs.edit().putLong("ultima", System.currentTimeMillis()).apply(); return@runCatching }
            val bytes = c.inputStream.use { entrada ->
                val salida = java.io.ByteArrayOutputStream()
                val trozo = ByteArray(8192)
                while (salida.size() <= MAX_BYTES) { val n = entrada.read(trozo); if (n < 0) break; salida.write(trozo, 0, n) }
                salida.toByteArray()
            }.also { c.disconnect() }
            if (bytes.size > MAX_BYTES) return@runCatching
            val texto = String(bytes)
            val mapa = leer(texto) // si no es legible lanza o queda vacío; solo se guarda lo que se ha podido leer
            prefs.edit().putString("cache", texto).putLong("ultima", System.currentTimeMillis()).apply()
            memoria = mapa
            Registro.anotar("Correcciones de la comunidad: ${mapa.size}")
        }.onFailure { Registro.error("Correcciones", it) }
    }

    companion object {
        /**
         * Incidencia fija «Buzón de correcciones de la cámara (no cerrar)», con la etiqueta «correcciones».
         * Mientras valga 0 no se envía nada.
         */
        const val INCIDENCIA_CORRECCIONES = 0 // TODO directora: crear incidencia
        private const val ARCHIVO = "https://raw.githubusercontent.com/${Actualizador.REPOSITORIO}/main/comunidad/correcciones.json"
        private const val CADA_MS = 6 * 3600_000L
        private const val ESPERA_ENVIO_MS = 10 * 60_000L
        private const val MAX_COLA = 100
        private const val MAX_LOTE = 50
        private const val MAX_BYTES = 1_000_000

        private fun aJson(c: Correccion) = JSONObject().put("b", c.busqueda).put("n", c.nombreIA).put("g", c.gramosIA)
            .put("f", c.nombreFinal).put("k", c.codigoFinal ?: JSONObject.NULL).put("e", c.generico).put("x", c.gramosFinales)

        /** Lee el archivo de la comunidad; lo que no tenga la forma esperada se descarta. */
        internal fun leer(texto: String): Map<String, CorreccionGlobal> {
            val lista = JSONArray(texto)
            val mapa = HashMap<String, CorreccionGlobal>()
            for (i in 0 until minOf(lista.length(), 5000)) {
                val o = lista.optJSONObject(i) ?: continue
                runCatching {
                    val b = normalizar(o.getString("b"))
                    val codigo = if (o.isNull("c")) null else o.getString("c")
                    val f = if (o.isNull("f")) null else Precision.factorSeguro(o.getDouble("f"))
                    if (b.isNotEmpty()) mapa[b] = CorreccionGlobal(b, o.getString("n").take(80), codigo, o.getBoolean("e"), o.getInt("m"), f)
                }
            }
            return mapa
        }
    }
}
