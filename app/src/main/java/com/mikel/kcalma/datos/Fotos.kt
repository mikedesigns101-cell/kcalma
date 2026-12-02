package com.mikel.kcalma.datos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.mikel.kcalma.dominio.Medidas
import java.io.File

/**
 * Fotos de progreso: viven solo en el almacenamiento interno de la app (`filesDir/fotos/`).
 * Nunca se suben ni se comparten, y tampoco van en la copia de seguridad.
 */
class Fotos(private val contexto: Context) {
    private val carpeta get() = File(contexto.filesDir, "fotos").also { it.mkdirs() }

    fun archivo(nombre: String): File = File(carpeta, File(nombre).name)

    /** Fichero temporal donde la cámara del sistema deja la foto; se borra tras procesarla. */
    fun temporal(): File = File(contexto.cacheDir, "fotos_temp").also { it.mkdirs() }.let { File(it, "nueva.jpg") }

    /** Lee [uri], la gira según su EXIF, la reduce (~1600 px) y la guarda en JPEG 85. Devuelve el nombre del fichero, o null si falla. */
    fun guardar(uri: Uri, fecha: String): String? = runCatching {
        val resolver = contexto.contentResolver
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, limites) }
        val opciones = BitmapFactory.Options().apply { inSampleSize = Medidas.muestreo(limites.outWidth, limites.outHeight) }
        val original = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opciones) }!!
        val grados = resolver.openInputStream(uri)!!.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
        val escala = Medidas.escalaFoto(original.width, original.height)
        val m = Matrix().apply { postScale(escala, escala); postRotate(grados) }
        val lista = Bitmap.createBitmap(original, 0, 0, original.width, original.height, m, true)
        val nombre = "${fecha}_${System.currentTimeMillis()}.jpg"
        archivo(nombre).outputStream().use { lista.compress(Bitmap.CompressFormat.JPEG, Medidas.CALIDAD_JPEG, it) }
        nombre
    }.onFailure { Registro.error("Guardar foto de progreso", it) }.getOrNull()

    /** Carga la foto para verla; [lado] limita su tamaño en pantalla. */
    fun cargar(nombre: String, lado: Int): Bitmap? = runCatching {
        val f = archivo(nombre)
        val l = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, l)
        var m = 1
        while (maxOf(l.outWidth, l.outHeight) / (m * 2) >= lado) m *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = m })
    }.getOrNull()

    fun borrar(nombre: String) { runCatching { archivo(nombre).delete() } }
}
