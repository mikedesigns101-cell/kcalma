package com.mikel.kcalma.datos

import android.content.Context
import android.net.Uri
import com.mikel.kcalma.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Copia de seguridad en un archivo JSON que el usuario guarda donde quiera (Drive, Descargas…).
 * Formato 2: perfil, historial de peso, diario (con medidas), entrenos, actividades con GPS, movilidad y grupo de
 * Amigos, y (campo opcional) los ejercicios propios. La clave de Gemini no va (está cifrada con una llave de este móvil) ni las fotos de progreso.
 */
object Copia {
    /** El texto de la copia con lo que hay ahora en el móvil. */
    suspend fun texto(contexto: Context, almacen: AlmacenPerfil, diario: Diario, entrenos: Entrenos): String = withContext(Dispatchers.IO) {
        val app = contexto.applicationContext
        CopiaFormato.armar(
            BuildConfig.VERSION_NAME, System.currentTimeMillis(),
            almacen.exportar(), diario.exportar(), entrenos.exportar(),
            Actividades.de(app).exportar(), AlmacenMovilidad(app).exportar(), Amigos(app).exportar(),
        ).put("cuenta", Cuenta(app).nombre).put("puntos", AlmacenPuntos(app).exportar())
            .put("ejercicios", AlmacenEjercicios.de(app).exportar())
            .put("ejercicios_comunidad", AlmacenEjercicios.de(app).exportarComunidadEnUso()).toString()
    }

    suspend fun exportar(contexto: Context, destino: Uri, almacen: AlmacenPerfil, diario: Diario, entrenos: Entrenos) {
        val texto = texto(contexto, almacen, diario, entrenos)
        withContext(Dispatchers.IO) {
            contexto.contentResolver.openOutputStream(destino, "wt")!!.use { it.write(texto.toByteArray()) }
        }
        Registro.anotar("Copia exportada")
    }

    /** Devuelve false si el archivo no es una copia de Kcalma. Importar dos veces deja lo mismo. */
    suspend fun importar(contexto: Context, origen: Uri, almacen: AlmacenPerfil, diario: Diario, entrenos: Entrenos): Boolean = withContext(Dispatchers.IO) {
        val texto = contexto.contentResolver.openInputStream(origen)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val o = CopiaFormato.leer(texto) ?: return@withContext false
        val app = contexto.applicationContext
        diario.importar(o.getJSONObject("diario"))
        // Las copias de antes de la 0.8.0 no traen entrenos: los que haya en el móvil se quedan
        o.optJSONObject("entreno")?.let { entrenos.importar(it) }
        // Las secciones del formato 2 no están en las copias del 1: lo que haya en el móvil se queda
        o.optJSONObject("actividades")?.let { Actividades.de(app).importar(it) }
        o.optJSONObject("movilidad")?.let { AlmacenMovilidad(app).importar(it) }
        o.optJSONObject("amigos")?.let { Amigos(app).importar(it) }
        // Campo opcional (0.13): las copias anteriores no lo traen y los ejercicios propios del móvil se quedan
        AlmacenEjercicios.de(app).importar(o.optJSONArray("ejercicios"))
        AlmacenEjercicios.de(app).importarComunidadEnUso(o.optJSONArray("ejercicios_comunidad"))
        o.optJSONObject("puntos")?.let { AlmacenPuntos(app).importar(it) }
        almacen.importar(o.getJSONObject("perfil"))
        // El nombre de la cuenta viaja en la copia: al recuperarla en otro móvil sigue siendo el mismo
        o.optString("cuenta").takeIf { it.isNotBlank() }?.let { Cuenta(app).ponerNombre(it) }
        Registro.anotar("Copia importada (formato ${CopiaFormato.formato(o)}, ${o.optString("version")})")
        true
    }
}
