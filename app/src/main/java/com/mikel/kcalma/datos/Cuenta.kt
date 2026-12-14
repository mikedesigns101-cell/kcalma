package com.mikel.kcalma.datos

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Lo que enseña la sección «Tu cuenta» de Perfil. */
data class EstadoCuenta(val vinculada: Boolean, val nombre: String, val ultima: String, val fallo: Boolean)

/**
 * «Tu cuenta Kcalma»: un archivo de copia que el usuario eligió (normalmente en su Google Drive) y que la app
 * mantiene al día sola. Sin servidor: solo guardamos aquí la dirección del archivo, el nombre y cuándo se copió.
 */
class Cuenta(contexto: Context) {
    private val app = contexto.applicationContext
    private val p = app.getSharedPreferences("cuenta", Context.MODE_PRIVATE)

    val uri: Uri? get() = p.getString("uri", null)?.let { Uri.parse(it) }
    val nombre: String get() = p.getString("nombre", "") ?: ""
    val ultima: Long get() = p.getLong("ultima", 0L)
    val fallo: Boolean get() = p.getBoolean("fallo", false)
    val vinculada: Boolean get() = uri != null

    /** Si ya se le ofreció crear la cuenta (una sola vez, al acabar el alta). */
    var ofrecida: Boolean
        get() = p.getBoolean("ofrecida", false)
        set(v) { p.edit().putBoolean("ofrecida", v).apply() }

    fun estado(ahora: Long = System.currentTimeMillis()) = EstadoCuenta(vinculada, nombre, textoUltima(ahora, ultima), fallo)

    /** Guarda el permiso duradero sobre el archivo y lo deja como destino de la copia. */
    fun vincular(destino: Uri, nombre: String? = null) {
        val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        // Si el proveedor no deja escribir, se vincula igual y el primer intento de copia avisará
        runCatching { app.contentResolver.takePersistableUriPermission(destino, rw) }
            .recoverCatching { app.contentResolver.takePersistableUriPermission(destino, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val anterior = uri
        if (anterior != null && anterior != destino) runCatching { app.contentResolver.releasePersistableUriPermission(anterior, rw) }
        p.edit().putString("uri", destino.toString()).apply {
            if (nombre != null) putString("nombre", nombre.trim().take(30))
        }.putBoolean("fallo", false).putBoolean("ofrecida", true).apply()
    }

    fun ponerNombre(n: String) { p.edit().putString("nombre", n.trim().take(30)).apply() }

    fun desvincular() {
        uri?.let { u -> runCatching { app.contentResolver.releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        p.edit().remove("uri").remove("ultima").remove("intento").remove("fallo").putBoolean("ofrecida", true).apply()
    }

    /** Copia si hay cuenta y han pasado 30 minutos desde el último intento (o siempre con [forzar]). */
    suspend fun copiar(almacen: AlmacenPerfil, diario: Diario, entrenos: Entrenos, forzar: Boolean = false): Boolean {
        val destino = uri ?: return false
        val ahora = System.currentTimeMillis()
        if (!forzar && !toca(ahora, p.getLong("intento", 0L))) return false
        return candado.withLock {
            p.edit().putLong("intento", ahora).apply()
            runCatching { Copia.exportar(app, destino, almacen, diario, entrenos) }
                .onSuccess { p.edit().putLong("ultima", System.currentTimeMillis()).putBoolean("fallo", false).apply() }
                .onFailure { p.edit().putBoolean("fallo", true).apply(); Registro.error("Copia de la cuenta", it) }
                .isSuccess
        }
    }

    companion object {
        const val INTERVALO_MS = 30 * 60_000L
        private val candado = Mutex()

        fun toca(ahora: Long, ultimoIntento: Long): Boolean = ahora - ultimoIntento >= INTERVALO_MS

        /** `kcalma-cuenta-<nombre>.json`, con el nombre sin tildes ni símbolos. */
        fun nombreArchivo(nombre: String): String {
            val limpio = Normalizer.normalize(nombre.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24)
            return "kcalma-cuenta-${limpio.ifEmpty { "mi" }}.json"
        }

        /** «hoy 18:40», «ayer 09:12», «12/12 18:40» o «sin copia aún». */
        fun textoUltima(ahora: Long, ultima: Long, zona: ZoneId = ZoneId.systemDefault()): String {
            if (ultima <= 0L) return "sin copia aún"
            val f = Instant.ofEpochMilli(ultima).atZone(zona)
            val hoy = Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate()
            val hora = f.format(DateTimeFormatter.ofPattern("HH:mm"))
            return when (f.toLocalDate()) {
                hoy -> "hoy $hora"
                hoy.minusDays(1) -> "ayer $hora"
                else -> f.format(DateTimeFormatter.ofPattern("d/M")) + " " + hora
            }
        }
    }
}
