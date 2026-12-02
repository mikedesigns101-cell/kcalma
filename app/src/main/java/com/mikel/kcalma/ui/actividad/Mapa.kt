package com.mikel.kcalma.ui.actividad

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mikel.kcalma.dominio.PuntoGps
import com.mikel.kcalma.ui.theme.KcalmaTheme
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

/** Mapas libres de OpenFreeMap (OpenStreetMap): gratis, sin clave y sin cuenta (D86). */
const val ESTILO_MAPA = "https://tiles.openfreemap.org/styles/liberty"
const val ATRIBUCION_MAPA = "© OpenMapTiles © OpenStreetMap"

private const val FUENTE_LINEA = "kc-recorrido"
private const val FUENTE_INICIO = "kc-inicio"
private const val FUENTE_ACTUAL = "kc-actual"
private const val FUENTE_MARGEN = "kc-margen"

/** "rgba(r,g,b,a)" para los estilos de MapLibre, sacado de un color del tema. */
internal fun rgba(c: Color) = "rgba(${(c.red * 255).toInt()},${(c.green * 255).toInt()},${(c.blue * 255).toInt()},${c.alpha})"

/** Coordenadas GeoJSON ([lon, lat]) de cada segmento: entre dos segmentos (una pausa) no hay línea. */
internal fun geojsonLinea(puntos: List<PuntoGps>): String {
    val segmentos = puntos.groupBy { it.segmento }.values.filter { it.size >= 2 }
    val lineas = segmentos.joinToString(",") { s -> s.joinToString(",", "[", "]") { "[${it.lon},${it.lat}]" } }
    return """{"type":"Feature","properties":{},"geometry":{"type":"MultiLineString","coordinates":[$lineas]}}"""
}

internal fun geojsonPunto(p: PuntoGps?): String =
    if (p == null) """{"type":"FeatureCollection","features":[]}"""
    else """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""

/** Estilo mínimo sin calles (solo el fondo) para cuando no hay red: el recorrido se dibuja igual encima. */
internal fun estiloSinRed(fondo: Color) =
    """{"version":8,"sources":{},"layers":[{"id":"fondo","type":"background","paint":{"background-color":"${rgba(fondo)}"}}]}"""

private fun nuevoMapa(c: Context, interactivo: Boolean): MapView {
    MapLibre.getInstance(c)
    // TextureView: se puede recortar con esquinas redondas dentro de Compose
    val opciones = MapLibreMapOptions.createFromAttributes(c).textureMode(true)
        .attributionEnabled(false).logoEnabled(false).compassEnabled(false)
        .rotateGesturesEnabled(false).tiltGesturesEnabled(false)
        .scrollGesturesEnabled(interactivo).zoomGesturesEnabled(interactivo)
        .doubleTapGesturesEnabled(interactivo).quickZoomGesturesEnabled(interactivo)
    return MapView(c, opciones).apply { onCreate(null) }
}

/**
 * Mapa con el recorrido (línea con los colores de acento), el inicio y la posición actual.
 * [seguir]: la cámara va detrás del último punto (en directo); si no, encuadra todo el recorrido.
 * Sin red se ve el dibujo sobre el fondo vacío. La atribución de OpenStreetMap siempre se ve.
 */
@Composable
fun MapaRecorrido(
    puntos: List<PuntoGps>, modifier: Modifier = Modifier, seguir: Boolean = false, interactivo: Boolean = true,
    /** Dónde está ahora el usuario (punto azul con su margen de error); si es null, el último punto del recorrido. */
    posicion: PuntoGps? = null,
) {
    val c = KcalmaTheme.colores
    val contexto = LocalContext.current
    val ciclo = LocalLifecycleOwner.current.lifecycle
    val vista = remember { nuevoMapa(contexto, interactivo) }
    var mapa by remember { mutableStateOf<MapLibreMap?>(null) }
    var estilo by remember { mutableStateOf<Style?>(null) }
    val margen = with(LocalDensity.current) { 36.dp.roundToPx() }
    val acento = c.acento.toArgb()
    val acento2 = c.acento2.toArgb()
    val verde = c.verde.toArgb()
    val borde = c.texto.toArgb()
    val fondo = c.fondo0

    fun capas(s: Style) {
        if (s.getSourceAs<GeoJsonSource>(FUENTE_LINEA) != null) return
        s.addSource(GeoJsonSource(FUENTE_LINEA, GeoJsonOptions().withLineMetrics(true)))
        s.addSource(GeoJsonSource(FUENTE_INICIO))
        s.addSource(GeoJsonSource(FUENTE_ACTUAL))
        s.addSource(GeoJsonSource(FUENTE_MARGEN))
        s.addLayer(
            LineLayer("kc-linea", FUENTE_LINEA).withProperties(
                PropertyFactory.lineWidth(5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineGradient(
                    Expression.interpolate(
                        Expression.linear(), Expression.lineProgress(),
                        Expression.stop(0, Expression.color(acento)), Expression.stop(1, Expression.color(acento2)),
                    )
                ),
            )
        )
        s.addLayer(
            CircleLayer("kc-inicio", FUENTE_INICIO).withProperties(
                PropertyFactory.circleRadius(5f), PropertyFactory.circleColor(verde),
            )
        )
        // Margen de error de la posición, como un círculo transparente debajo del punto
        s.addLayer(
            CircleLayer("kc-margen", FUENTE_MARGEN).withProperties(
                PropertyFactory.circleColor(acento), PropertyFactory.circleOpacity(.18f),
                PropertyFactory.circleStrokeColor(acento), PropertyFactory.circleStrokeOpacity(.45f), PropertyFactory.circleStrokeWidth(1f),
            )
        )
        s.addLayer(
            CircleLayer("kc-actual", FUENTE_ACTUAL).withProperties(
                PropertyFactory.circleRadius(7f), PropertyFactory.circleColor(acento),
                PropertyFactory.circleStrokeWidth(3f), PropertyFactory.circleStrokeColor(borde),
            )
        )
        estilo = s
    }

    DisposableEffect(vista) {
        var sinRed = false
        // Sin red no carga el estilo de OpenFreeMap: se pone uno vacío y el recorrido encima
        vista.addOnDidFailLoadingMapListener {
            if (!sinRed) { sinRed = true; mapa?.setStyle(Style.Builder().fromJson(estiloSinRed(fondo))) { capas(it) } }
        }
        vista.getMapAsync { m ->
            mapa = m
            m.setStyle(Style.Builder().fromUri(ESTILO_MAPA)) { capas(it) }
        }
        onDispose { }
    }

    // Ciclo de vida del MapView atado al de la pantalla
    DisposableEffect(ciclo, vista) {
        var arrancado = false
        var activo = false
        fun subir(hasta: Lifecycle.State) {
            if (hasta.isAtLeast(Lifecycle.State.STARTED) && !arrancado) { vista.onStart(); arrancado = true }
            if (hasta.isAtLeast(Lifecycle.State.RESUMED) && !activo) { vista.onResume(); activo = true }
        }
        fun bajar(hasta: Lifecycle.State) {
            if (!hasta.isAtLeast(Lifecycle.State.RESUMED) && activo) { vista.onPause(); activo = false }
            if (!hasta.isAtLeast(Lifecycle.State.STARTED) && arrancado) { vista.onStop(); arrancado = false }
        }
        subir(ciclo.currentState)
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> subir(e.targetState)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> bajar(e.targetState)
                else -> {}
            }
        }
        ciclo.addObserver(obs)
        onDispose {
            ciclo.removeObserver(obs)
            bajar(Lifecycle.State.CREATED)
            vista.onDestroy()
        }
    }

    var encuadrado by remember { mutableStateOf(false) }
    LaunchedEffect(puntos, posicion, estilo) {
        val s = estilo ?: return@LaunchedEffect
        val m = mapa ?: return@LaunchedEffect
        runCatching {
            s.getSourceAs<GeoJsonSource>(FUENTE_LINEA)?.setGeoJson(geojsonLinea(puntos))
            s.getSourceAs<GeoJsonSource>(FUENTE_INICIO)?.setGeoJson(geojsonPunto(puntos.firstOrNull()))
            val aqui = if (seguir) posicion ?: puntos.lastOrNull() else puntos.lastOrNull().takeIf { puntos.size > 1 }
            s.getSourceAs<GeoJsonSource>(FUENTE_ACTUAL)?.setGeoJson(geojsonPunto(aqui))
            // El círculo del margen: su radio en píxeles crece con el zoom (metros por píxel de MapLibre, teselas de 512)
            s.getSourceAs<GeoJsonSource>(FUENTE_MARGEN)?.setGeoJson(geojsonPunto(aqui.takeIf { seguir }))
            if (seguir && aqui != null) {
                val porPixel0 = 78271.517 * Math.cos(Math.toRadians(aqui.lat))
                val metros = aqui.precision.coerceIn(3f, 150f).toDouble()
                s.getLayerAs<CircleLayer>("kc-margen")?.setProperties(PropertyFactory.circleRadius(
                    Expression.interpolate(Expression.exponential(2), Expression.zoom(),
                        Expression.stop(0, metros / porPixel0), Expression.stop(22, metros / porPixel0 * Math.pow(2.0, 22.0))),
                ))
            }
            val ultimo = (if (seguir) aqui else puntos.lastOrNull()) ?: return@runCatching
            val distintos = puntos.map { it.lat to it.lon }.distinct().size
            when {
                seguir -> m.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(ultimo.lat, ultimo.lon), 16.0), 600)
                encuadrado -> {}
                distintos < 2 -> { m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(ultimo.lat, ultimo.lon), 15.0)); encuadrado = true }
                else -> {
                    val b = LatLngBounds.Builder().apply { puntos.forEach { include(LatLng(it.lat, it.lon)) } }.build()
                    m.moveCamera(CameraUpdateFactory.newLatLngBounds(b, margen)); encuadrado = true
                }
            }
        }
    }

    Box(modifier) {
        AndroidView({ vista }, Modifier.matchParentSize())
        Text(
            ATRIBUCION_MAPA, style = KcalmaTheme.tipo.diminuto, color = c.texto,
            // Sobre fondo oscuro para que se lea también encima de un mapa claro
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                .background(c.fondo0.copy(alpha = .72f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
