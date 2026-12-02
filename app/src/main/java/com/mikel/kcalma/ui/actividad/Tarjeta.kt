package com.mikel.kcalma.ui.actividad

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.mikel.kcalma.R
import com.mikel.kcalma.datos.Actividades
import com.mikel.kcalma.datos.Registro
import com.mikel.kcalma.dominio.PuntoGps
import com.mikel.kcalma.dominio.Recorrido
import com.mikel.kcalma.dominio.Recorridos
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.Segmentado
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.Colores
import com.mikel.kcalma.ui.theme.KcalmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.snapshotter.MapSnapshotter
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Datos que se pueden enseñar en la tarjeta (D88). */
enum class DatoTarjeta(val nombre: String) { KM("Km"), TIEMPO("Tiempo"), RITMO("Ritmo"), ESFUERZO("Esfuerzo"), TRAMOS("Tramos"), DESNIVEL("Desnivel"), KCAL("Kcal") }

/** Fondo del mapa ya hecho con su proyección (de lat/lon a píxeles de la imagen del mapa). */
class FondoMapa(val imagen: Bitmap, val pixel: (PuntoGps) -> PointF)

private const val ANCHO = 1080
private const val ALTO = 1350
private const val ZONA_X = 70f
private const val ZONA_Y = 250f
private const val ZONA_ANCHO = ANCHO - 2 * ZONA_X
private const val ZONA_ALTO = 640f

/**
 * Dibuja la tarjeta (1080×1350) con Canvas: título, fecha, apodo, el dibujo del recorrido y los datos elegidos.
 * Con [mapa] el recorrido va encima del mapa; sin él, solo el dibujo (sin calles: nadie sabe por dónde vives).
 */
fun dibujarTarjeta(
    contexto: Context, r: Recorrido, puntos: List<PuntoGps>, apodo: String, datos: Set<DatoTarjeta>, col: Colores, mapa: FondoMapa?,
): Bitmap {
    val bmp = Bitmap.createBitmap(ANCHO, ALTO, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val outfit = runCatching { ResourcesCompat.getFont(contexto, R.font.outfit) }.getOrNull() ?: Typeface.DEFAULT
    val negrita = Typeface.create(outfit, Typeface.BOLD)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)

    // Fondo: cielo de la app con las dos luces de color
    p.shader = LinearGradient(0f, 0f, 0f, ALTO.toFloat(), col.cielo.toArgb(), col.fondo0.toArgb(), Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, ANCHO.toFloat(), ALTO.toFloat(), p)
    p.shader = RadialGradient(ANCHO * .2f, ALTO * .35f, ANCHO * .6f, col.luz1.toArgb(), 0, Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, ANCHO.toFloat(), ALTO.toFloat(), p)
    p.shader = RadialGradient(ANCHO * .9f, ALTO * .75f, ANCHO * .6f, col.luz2.toArgb(), 0, Shader.TileMode.CLAMP)
    cv.drawRect(0f, 0f, ANCHO.toFloat(), ALTO.toFloat(), p)
    p.shader = null

    // Título y fecha
    p.typeface = negrita; p.textSize = 64f; p.color = col.texto.toArgb()
    cv.drawText("${r.tipo.emoji} ${r.tipo.titulo} de ${Recorridos.km(r.metros)} km", ZONA_X, 140f, p)
    p.typeface = outfit; p.textSize = 38f; p.color = col.texto2.toArgb()
    cv.drawText(listOf(apodo.trim(), fechaCorta(r.inicio)).filter { it.isNotEmpty() }.joinToString(" · "), ZONA_X, 200f, p)

    // Recorrido
    val zona = RectF(ZONA_X, ZONA_Y, ZONA_X + ZONA_ANCHO, ZONA_Y + ZONA_ALTO)
    val pixel: (PuntoGps) -> PointF
    if (mapa != null) {
        cv.save()
        val marco = Path().apply { addRoundRect(zona, 36f, 36f, Path.Direction.CW) }
        cv.clipPath(marco)
        cv.drawBitmap(mapa.imagen, null, zona, null)
        p.color = col.fondo0.copy(alpha = .25f).toArgb()
        cv.drawRect(zona, p)
        cv.restore()
        val ex = zona.width() / mapa.imagen.width
        val ey = zona.height() / mapa.imagen.height
        pixel = { q -> mapa.pixel(q).let { PointF(zona.left + it.x * ex, zona.top + it.y * ey) } }
        p.typeface = outfit; p.textSize = 22f; p.color = col.texto2.toArgb()
        p.textAlign = Paint.Align.RIGHT
        cv.drawText(ATRIBUCION_MAPA, zona.right - 16f, zona.bottom - 16f, p)
        p.textAlign = Paint.Align.LEFT
    } else pixel = proyeccion(puntos, RectF(zona.left + 40f, zona.top + 40f, zona.right - 40f, zona.bottom - 40f))
    val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 14f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        shader = LinearGradient(zona.left, zona.top, zona.right, zona.bottom, col.acento.toArgb(), col.acento2.toArgb(), Shader.TileMode.CLAMP)
        setShadowLayer(18f, 0f, 0f, col.acento.copy(alpha = .5f).toArgb())
    }
    puntos.groupBy { it.segmento }.values.filter { it.size >= 2 }.forEach { seg ->
        val camino = Path()
        seg.forEachIndexed { i, q -> pixel(q).let { if (i == 0) camino.moveTo(it.x, it.y) else camino.lineTo(it.x, it.y) } }
        cv.drawPath(camino, trazo)
    }
    puntos.firstOrNull()?.let { pixel(it) }?.let { inicio ->
        p.color = col.verde.toArgb(); cv.drawCircle(inicio.x, inicio.y, 13f, p)
    }

    // Datos elegidos, en el orden de la lista
    val (marcha, unidad) = Recorridos.marcha(r.tipo, r.metros, r.segundos)
    val cifras = datos.sortedBy { it.ordinal }.mapNotNull { d ->
        when (d) {
            DatoTarjeta.KM -> Recorridos.km(r.metros) to "km"
            DatoTarjeta.TIEMPO -> Recorridos.tiempo(r.segundos) to "tiempo"
            DatoTarjeta.RITMO -> marcha to if (unidad == "min/km") "/km" else unidad
            DatoTarjeta.ESFUERZO -> "${r.esfuerzo}/10" to "esfuerzo"
            DatoTarjeta.DESNIVEL -> "+${r.desnivel.toInt()} m" to "desnivel"
            DatoTarjeta.KCAL -> "${r.kcal}" to "kcal"
            DatoTarjeta.TRAMOS -> null
        }
    }
    val yCifras = ZONA_Y + ZONA_ALTO + 120f
    if (cifras.isNotEmpty()) {
        val porFila = min(cifras.size, 4)
        val ancho = ZONA_ANCHO / porFila
        cifras.forEachIndexed { i, (v, e) ->
            val cx = ZONA_X + ancho * (i % porFila) + ancho / 2
            val y = yCifras + (i / porFila) * 130f
            p.textAlign = Paint.Align.CENTER
            p.typeface = negrita; p.textSize = if (porFila >= 4) 56f else 64f; p.color = col.texto.toArgb()
            cv.drawText(v, cx, y, p)
            p.typeface = outfit; p.textSize = 30f; p.color = col.texto2.toArgb()
            cv.drawText(e, cx, y + 44f, p)
            p.textAlign = Paint.Align.LEFT
        }
    }
    // Tramos: una barra por km (más alta cuanto más rápido) con su ritmo debajo
    if (DatoTarjeta.TRAMOS in datos) {
        val tramos = Recorridos.tramos(puntos).take(12)
        if (tramos.isNotEmpty()) {
            val filas = if (cifras.isEmpty()) 0 else (cifras.size + 3) / 4
            val base = yCifras + filas * 130f + (if (filas > 0) 30f else -40f) + 90f
            val rapidez = tramos.map { it.metros / it.segundos.coerceAtLeast(1) }
            val maximo = rapidez.max()
            val ancho = ZONA_ANCHO / tramos.size
            tramos.forEachIndexed { i, tr ->
                val alto = 90f * (rapidez[i] / maximo).toFloat().coerceIn(.15f, 1f)
                val x = ZONA_X + ancho * i
                p.shader = LinearGradient(x, base - alto, x, base, col.acento.toArgb(), col.acento2.toArgb(), Shader.TileMode.CLAMP)
                cv.drawRoundRect(RectF(x + ancho * .18f, base - alto, x + ancho * .82f, base), 8f, 8f, p)
                p.shader = null
                p.textAlign = Paint.Align.CENTER; p.typeface = outfit; p.textSize = if (tramos.size > 8) 20f else 24f; p.color = col.texto2.toArgb()
                val texto = if (r.tipo.porRitmo) Recorridos.ritmoTexto(Recorridos.ritmo(tr.metros, tr.segundos)) else Recorridos.velocidadTexto(Recorridos.kmh(tr.metros, tr.segundos))
                cv.drawText(texto, x + ancho / 2, base + 32f, p)
                p.textAlign = Paint.Align.LEFT
            }
        }
    }

    // Marca
    p.typeface = negrita; p.textSize = 34f; p.color = col.texto2.toArgb(); p.textAlign = Paint.Align.RIGHT
    cv.drawText("Kcalma", ANCHO - ZONA_X, ALTO - 60f, p)
    return bmp
}

/** Proyección simple (equirectangular corregida por la latitud) que encaja el recorrido en [caja] sin deformarlo. */
private fun proyeccion(puntos: List<PuntoGps>, caja: RectF): (PuntoGps) -> PointF {
    if (puntos.isEmpty()) return { PointF(caja.centerX(), caja.centerY()) }
    val k = cos(Math.toRadians(puntos.map { it.lat }.average()))
    val xs = puntos.map { it.lon * k }
    val ys = puntos.map { it.lat }
    val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
    val esc = min(caja.width() / max(maxX - minX, 1e-9), caja.height() / max(maxY - minY, 1e-9))
    val dx = caja.left + (caja.width() - (maxX - minX) * esc) / 2
    val dy = caja.top + (caja.height() - (maxY - minY) * esc) / 2
    return { q -> PointF((dx + (q.lon * k - minX) * esc).toFloat(), (dy + (maxY - q.lat) * esc).toFloat()) }
}

/** Foto del mapa del recorrido con MapLibre (necesita red). null si falla o tarda más de 15 s. */
private suspend fun fotoMapa(contexto: Context, puntos: List<PuntoGps>): FondoMapa? {
    if (puntos.map { it.lat to it.lon }.distinct().size < 2) return null
    return withTimeoutOrNull(15_000) {
        suspendCancellableCoroutine { cont ->
            runCatching {
                MapLibre.getInstance(contexto)
                val b = LatLngBounds.Builder().apply { puntos.forEach { include(LatLng(it.lat, it.lon)) } }.build()
                val opciones = MapSnapshotter.Options(ZONA_ANCHO.toInt(), ZONA_ALTO.toInt())
                    .withStyle(ESTILO_MAPA).withRegion(b).withPadding(60, 60, 60, 60)
                    .withPixelRatio(1f).withLogo(false).withAttribution(false)
                val s = MapSnapshotter(contexto, opciones)
                cont.invokeOnCancellation { runCatching { s.cancel() } }
                s.start(
                    { foto -> if (cont.isActive) cont.resume(FondoMapa(foto.bitmap) { q -> foto.pixelForLatLng(LatLng(q.lat, q.lon)) }) },
                    { error -> Registro.error("Tarjeta con mapa", Exception(error)); if (cont.isActive) cont.resume(null) },
                )
            }.onFailure { Registro.error("Tarjeta con mapa", it); if (cont.isActive) cont.resume(null) }
        }
    }
}

/** Guarda la imagen en la caché y abre el menú de compartir del sistema (WhatsApp, Instagram…). */
private fun intentCompartir(contexto: Context, bmp: Bitmap, r: Recorrido): Intent {
    val carpeta = File(contexto.cacheDir, "tarjetas").apply { mkdirs() }
    carpeta.listFiles()?.forEach { it.delete() }
    val archivo = File(carpeta, "kcalma-${r.tipo.name.lowercase()}-${r.id}.png")
    archivo.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.archivos", archivo)
    val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    i.clipData = ClipData.newRawUri("", uri)
    return Intent.createChooser(i, "Compartir actividad")
}

// ---------------------------------------------------------------- 4 · Compartir

@Composable
internal fun PantallaCompartir(id: Long, apodo: String, onAtras: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val bd = remember { Actividades.de(contexto) }
    val r by remember(id) { bd.observar(id) }.collectAsState(initial = null)
    val puntos by produceState<List<PuntoGps>?>(null, id) { value = withContext(Dispatchers.IO) { bd.puntos(id) } }
    var conMapa by remember { mutableStateOf(false) }
    var datos by remember { mutableStateOf(setOf(DatoTarjeta.KM, DatoTarjeta.TIEMPO, DatoTarjeta.RITMO, DatoTarjeta.ESFUERZO)) }
    var fondo by remember { mutableStateOf<FondoMapa?>(null) }
    var cargandoMapa by remember { mutableStateOf(false) }

    LaunchedEffect(conMapa, puntos) {
        val pts = puntos ?: return@LaunchedEffect
        if (!conMapa || fondo != null) return@LaunchedEffect
        cargandoMapa = true
        fondo = fotoMapa(contexto, pts)
        cargandoMapa = false
        if (fondo == null) {
            conMapa = false
            Toast.makeText(contexto, "No se ha podido cargar el mapa (¿sin conexión?). Se queda solo el dibujo.", Toast.LENGTH_LONG).show()
        }
    }
    val tarjeta by produceState<Bitmap?>(null, r, puntos, datos, conMapa, fondo, c) {
        val x = r ?: return@produceState
        val pts = puntos ?: return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching { dibujarTarjeta(contexto, x, pts, apodo, datos, c, if (conMapa) fondo else null) }
                .onFailure { Registro.error("Dibujar tarjeta", it) }.getOrNull()
        }
    }

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        BarraSuperior("‹", onAtras, "Compartir")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().aspectRatio(ANCHO / ALTO.toFloat()).clip(RoundedCornerShape(22.dp)).vidrio(RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                tarjeta?.let { Image(it.asImageBitmap(), contentDescription = "Tarjeta para compartir", modifier = Modifier.fillMaxSize()) }
                    ?: Text("Preparando la tarjeta…", style = t.pequeno, color = c.texto2)
                if (cargandoMapa) Text(
                    "Cargando el mapa…", style = t.pequeno, color = c.texto,
                    modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).vidrio(RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Text("FONDO", style = t.etiqueta, color = c.texto3, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp))
            Segmentado(listOf("Con mapa", "Solo el dibujo"), if (conMapa) 0 else 1) { conMapa = it == 0 }
            Text("DATOS QUE SE VEN", style = t.etiqueta, color = c.texto3, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp, start = 2.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DatoTarjeta.entries.forEach { d ->
                    val on = d in datos
                    Text(
                        d.nombre, style = t.cuerpo, color = if (on) c.texto else c.texto2,
                        modifier = Modifier.vidrio(RoundedCornerShape(14.dp), resaltado = on)
                            .clickable { datos = if (on) datos - d else datos + d }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            Text(
                "Con «Solo el dibujo» no se ven calles: nadie sabe por dónde vives. Se comparte como imagen por WhatsApp, Instagram o lo que elijas.",
                style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 14.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
        BotonPrincipal(
            "Compartir imagen",
            {
                val x = r; val b = tarjeta
                if (x != null && b != null) alcance.launch {
                    runCatching { contexto.startActivity(withContext(Dispatchers.IO) { intentCompartir(contexto, b, x) }) }
                        .onFailure { Registro.error("Compartir tarjeta", it); Toast.makeText(contexto, "No se ha podido compartir", Toast.LENGTH_SHORT).show() }
                }
            },
            Modifier.padding(vertical = 12.dp), activo = tarjeta != null,
        )
    }
}
