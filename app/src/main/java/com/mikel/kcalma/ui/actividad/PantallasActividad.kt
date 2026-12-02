package com.mikel.kcalma.ui.actividad

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mikel.kcalma.datos.Actividades
import com.mikel.kcalma.datos.Grabacion
import com.mikel.kcalma.datos.ServicioRecorrido
import com.mikel.kcalma.dominio.Perfil
import com.mikel.kcalma.dominio.PuntoGps
import com.mikel.kcalma.dominio.Recorrido
import com.mikel.kcalma.dominio.Recorridos
import com.mikel.kcalma.dominio.TipoRecorrido
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.esferaBrillo
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.KcalmaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pantallas de las actividades con GPS. Se apilan como un único destino de la app. */
sealed interface VistaActividad {
    /** Nombre para los informes de fallos (escrito a mano: en la release R8 cambia los nombres de las clases). */
    val nombre: String

    data object EnDirecto : VistaActividad { override val nombre = "Actividad en directo" }
    data class Resumen(val id: Long) : VistaActividad { override val nombre = "Resumen de actividad" }
    data object Historial : VistaActividad { override val nombre = "Historial de actividades" }
    data class Compartir(val id: Long) : VistaActividad { override val nombre = "Compartir actividad" }
}

private val MARGEN = 16.dp
private val espanol = Locale.forLanguageTag("es-ES")

/** "hoy 18:05", "ayer 18:05" o "2 dic". */
internal fun cuando(millis: Long, hoy: LocalDate = LocalDate.now()): String {
    val momento = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
    val hora = momento.format(DateTimeFormatter.ofPattern("HH:mm"))
    return when (momento.toLocalDate()) {
        hoy -> "hoy $hora"
        hoy.minusDays(1) -> "ayer $hora"
        else -> fechaCorta(millis)
    }
}

/** "2 dic" */
internal fun fechaCorta(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("d MMM", espanol)).removeSuffix(".")

/** Detalle de una fila: «5,20 km · 29:40 · 5:42 /km» (o «… · 18,4 km/h» en bici). */
internal fun detalle(r: Recorrido): String {
    val (m, u) = Recorridos.marcha(r.tipo, r.metros, r.segundos)
    return "${Recorridos.km(r.metros)} km · ${Recorridos.tiempo(r.segundos)} · $m ${if (u == "min/km") "/km" else u}"
}

/** El texto bajo el «Ejercicio» de Hoy cuando hay actividades o pasos de más. null si no hay nada que contar. */
fun textoEjercicio(pasosHoy: Long?, deHoy: List<Recorrido>, ejercicio: Int): String? {
    if (ejercicio <= 0) return null
    val partes = mutableListOf<String>()
    deHoy.groupBy { it.tipo }.forEach { (tipo, l) -> partes += "${tipo.emoji} ${Recorridos.km(l.sumOf { it.metros })} km · ${l.sumOf { it.kcal }} kcal" }
    pasosHoy?.let { partes += "👟 ${"%,d".format(Locale.US, it).replace(',', '.')} pasos" }
    val final = if (deHoy.isEmpty()) "sumamos la mitad de lo que caminas de más" else "los pasos de tus actividades no cuentan dos veces"
    return partes.joinToString(" · ") + " · " + final
}

// ---------------------------------------------------------------- Entreno: «Salir a moverme» y «Últimas actividades»

/**
 * Bloque de arriba de Entreno: Caminar, Correr y Bici. Pide la ubicación precisa (y las notificaciones en Android 13+)
 * la primera vez, explicando para qué. Si hay una actividad a medias, enseña la tarjeta para volver a ella.
 */
@Composable
fun BloqueMoverse(onDirecto: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val directo by Grabacion.estado.collectAsState()
    var explicar by remember { mutableStateOf<TipoRecorrido?>(null) }
    var sinGps by remember { mutableStateOf(false) }
    var pendiente by remember { mutableStateOf<TipoRecorrido?>(null) }
    val aviso: (String) -> Unit = { Toast.makeText(contexto, it, Toast.LENGTH_LONG).show() }

    fun arrancar(tipo: TipoRecorrido) {
        if (!ServicioRecorrido.gpsEncendido(contexto)) { pendiente = tipo; sinGps = true; return }
        ServicioRecorrido.empezar(contexto, tipo)
        onDirecto()
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val tipo = pendiente ?: return@rememberLauncherForActivityResult
        when {
            r[Manifest.permission.ACCESS_FINE_LOCATION] == true || ServicioRecorrido.hayPermiso(contexto) -> arrancar(tipo)
            r[Manifest.permission.ACCESS_COARSE_LOCATION] == true ->
                aviso("Hace falta la ubicación precisa: con la aproximada el recorrido sale con errores de cientos de metros.")
            else -> aviso("Sin permiso de ubicación no se puede grabar el recorrido.")
        }
    }
    fun empezar(tipo: TipoRecorrido) {
        pendiente = tipo
        if (ServicioRecorrido.hayPermiso(contexto)) arrancar(tipo) else explicar = tipo
    }

    Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Text("SALIR A MOVERME", style = t.etiqueta, color = c.acento)
        Text("Con GPS: mapa en directo, km, tiempo y esfuerzo.", style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
        val enCurso = directo?.recorrido
        if (enCurso != null) {
            var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) { while (true) { ahora = System.currentTimeMillis(); delay(1000) } }
            Row(
                Modifier.fillMaxWidth().vidrio(RoundedCornerShape(18.dp), resaltado = true).clickable(onClick = onDirecto).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(enCurso.tipo.emoji, style = t.marca)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("${enCurso.tipo.enCurso} · ${Recorridos.tiempo(enCurso.segundosA(ahora))}", style = t.tituloTarjeta, color = c.texto)
                    Text("${Recorridos.km(enCurso.metros)} km${if (enCurso.enPausa) " · en pausa" else ""}", style = t.pequeno, color = c.texto2)
                }
                Text("Volver ›", style = t.tituloTarjeta, color = c.acento)
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TipoRecorrido.entries.forEach { tipo ->
                Column(
                    Modifier.weight(1f).height(78.dp).esferaBrillo(RoundedCornerShape(18.dp)).clickable { empezar(tipo) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text(tipo.emoji, style = t.marca)
                    Text(tipo.nombre, style = t.tituloTarjeta, color = c.texto, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }

    explicar?.let { tipo ->
        AlertDialog(
            onDismissRequest = { explicar = null },
            containerColor = c.hoja,
            title = { Text("Ubicación para el recorrido", style = t.titulo, color = c.texto) },
            text = {
                Text(
                    "Kcalma usa el GPS solo mientras grabas la actividad, también con la pantalla apagada, para dibujar el " +
                        "recorrido y medir km, ritmo y desnivel. Hace falta la ubicación precisa. El recorrido se guarda solo en " +
                        "tu móvil. La notificación fija enseña el tiempo y los km y permite pausar o terminar.",
                    style = t.cuerpo, color = c.texto2,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explicar = null; pendiente = tipo
                    pedir.launch(
                        buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }.toTypedArray()
                    )
                }) { Text("Continuar", color = c.acento) }
            },
            dismissButton = { TextButton(onClick = { explicar = null }) { Text("Ahora no", color = c.texto2) } },
        )
    }
    if (sinGps) AlertDialog(
        onDismissRequest = { sinGps = false },
        containerColor = c.hoja,
        title = { Text("La ubicación está apagada", style = t.titulo, color = c.texto) },
        text = { Text("Enciende la ubicación del móvil para grabar el recorrido y vuelve a tocar el botón.", style = t.cuerpo, color = c.texto2) },
        confirmButton = {
            TextButton(onClick = {
                sinGps = false
                runCatching { contexto.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }) { Text("Abrir ajustes", color = c.acento) }
        },
        dismissButton = { TextButton(onClick = { sinGps = false }) { Text("Cancelar", color = c.texto2) } },
    )
}

/** Las 3 últimas actividades terminadas y, si hay más, «Ver todas». Nada si no hay ninguna. */
@Composable
fun UltimasActividades(lista: List<Recorrido>, onAbrir: (Recorrido) -> Unit, onTodas: () -> Unit) {
    if (lista.isEmpty()) return
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ÚLTIMAS ACTIVIDADES", style = t.etiqueta, color = c.texto3, modifier = Modifier.weight(1f))
            if (lista.size > 3) Text("Ver todas ›", style = t.pequeno, color = c.acento, modifier = Modifier.clickable(onClick = onTodas))
        }
        lista.take(3).forEach { r -> FilaActividad(r) { onAbrir(r) } }
    }
}

@Composable
internal fun FilaActividad(r: Recorrido, onClick: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Row(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().vidrio(RoundedCornerShape(18.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).vidrio(CircleShape), contentAlignment = Alignment.Center) { Text(r.tipo.emoji, style = t.titulo) }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            val dia = when (Recorridos.fecha(r.inicio)) {
                LocalDate.now() -> "hoy"
                LocalDate.now().minusDays(1) -> "ayer"
                else -> fechaCorta(r.inicio)
            }
            Text("${r.tipo.nombre} · $dia", style = t.tituloTarjeta, color = c.texto)
            Text(detalle(r), style = t.pequeno, color = c.texto2)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${r.kcal}", style = t.numero, color = c.texto)
            Text("kcal", style = t.diminuto, color = c.texto3)
        }
    }
}

// ---------------------------------------------------------------- Contenedor

/** Recupera la actividad que quedó a medias si Android cerró la app: vuelve a grabar y abre la pantalla en directo. */
@Composable
fun RecuperarActividad(pesoKg: Double, onDirecto: () -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val trabajo = alcance.launch {
            if (Grabacion.estado.value != null) return@launch
            val aMedias = withContext(Dispatchers.IO) { Actividades.de(contexto).enCurso() } ?: return@launch
            if (!ServicioRecorrido.hayPermiso(contexto)) {
                // Sin permiso no se puede seguir grabando: se cierra con lo que había
                withContext(Dispatchers.IO) { Actividades.de(contexto).terminar(aMedias.id, System.currentTimeMillis(), pesoKg) }
                return@launch
            }
            runCatching { ServicioRecorrido.reanudar(contexto) }.onSuccess { onDirecto() }
        }
        onPauseOrDispose { trabajo.cancel() }
    }
}

/** Pinta la vista de actividad que toca. [onIr] cambia la vista actual; [onAbrir] apila otra encima. */
@Composable
fun PantallaActividad(
    vista: VistaActividad, perfil: Perfil, apodo: String,
    onIr: (VistaActividad) -> Unit, onAbrir: (VistaActividad) -> Unit, onCerrar: () -> Unit,
) {
    when (vista) {
        VistaActividad.EnDirecto -> PantallaEnDirecto(perfil, onCerrar = onCerrar, onTerminada = { onIr(VistaActividad.Resumen(it)) })
        is VistaActividad.Resumen -> PantallaResumen(vista.id, onAtras = onCerrar, onCompartir = { onAbrir(VistaActividad.Compartir(vista.id)) })
        VistaActividad.Historial -> PantallaHistorial(onAtras = onCerrar, onAbrir = { onAbrir(VistaActividad.Resumen(it.id)) })
        is VistaActividad.Compartir -> PantallaCompartir(vista.id, apodo, onAtras = onCerrar)
    }
}

// ---------------------------------------------------------------- Piezas comunes

@Composable
private fun Cifra(valor: String, etiqueta: String, modifier: Modifier = Modifier) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Column(modifier.vidrio(RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(valor, style = t.tituloPaso.copy(fontSize = t.numeroGrande.fontSize * 0.7f), color = c.texto, maxLines = 1)
        Text(etiqueta, style = t.pequeno, color = c.texto2)
    }
}

@Composable
private fun Cuadricula(cifras: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cifras.chunked(2).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                fila.forEach { (v, e) -> Cifra(v, e, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun BotonSecundario(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(52.dp).vidrio(RoundedCornerShape(26.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(texto, style = KcalmaTheme.tipo.titulo, color = KcalmaTheme.colores.texto) }
}

@Composable
private fun Confirmar(titulo: String, texto: String, si: String, onSi: () -> Unit, onNo: () -> Unit) {
    val c = KcalmaTheme.colores
    AlertDialog(
        onDismissRequest = onNo,
        containerColor = c.hoja,
        title = { Text(titulo, style = KcalmaTheme.tipo.titulo, color = c.texto) },
        text = { Text(texto, style = KcalmaTheme.tipo.cuerpo, color = c.texto2) },
        confirmButton = { TextButton(onClick = onSi) { Text(si, color = c.acento) } },
        dismissButton = { TextButton(onClick = onNo) { Text("Cancelar", color = c.texto2) } },
    )
}

// ---------------------------------------------------------------- 2 · En directo

@Composable
private fun PantallaEnDirecto(perfil: Perfil, onCerrar: () -> Unit, onTerminada: (Long) -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val directo by Grabacion.estado.collectAsState()
    val terminada by Grabacion.terminada.collectAsState()
    var idVisto by remember { mutableStateOf<Long?>(null) }
    var confirmar by remember { mutableStateOf(false) }
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { ahora = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(directo) { directo?.recorrido?.id?.let { idVisto = it } }
    // Terminada (aquí o desde la notificación): al resumen
    LaunchedEffect(terminada, idVisto) {
        val id = terminada ?: return@LaunchedEffect
        if (id == idVisto) { Grabacion.terminada.value = null; onTerminada(id) }
    }
    // Si no llega nada en unos segundos (no había actividad o falló el servicio), se cierra
    LaunchedEffect(directo == null) {
        if (directo == null) { delay(6000); if (Grabacion.estado.value == null && Grabacion.terminada.value == null) onCerrar() }
    }

    val d = directo
    val r = d?.recorrido
    val tipo = r?.tipo ?: TipoRecorrido.CAMINAR
    val segundos = r?.segundosA(ahora) ?: 0
    val metros = r?.metros ?: 0.0
    val kcal = r?.let { Recorridos.kcal(it.tipo, metros, segundos, it.desnivel, perfil.pesoKg) } ?: 0
    val (marcha, unidad) = Recorridos.marcha(tipo, metros, segundos)

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding().padding(horizontal = MARGEN)) {
        BarraSuperior("✕", onCerrar, if (r == null) "Preparando el GPS…" else "${tipo.enCurso} · ${Recorridos.tiempo(segundos)}")
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(22.dp)).vidrio(RoundedCornerShape(22.dp))) {
            MapaRecorrido(d?.puntos.orEmpty(), Modifier.fillMaxSize(), seguir = true, posicion = d?.posicion)
            val mensaje = when {
                r == null -> null
                r.enPausa -> "En pausa"
                d.senal.not() -> "Buscando señal del GPS… Sal a cielo abierto."
                else -> null
            }
            if (mensaje != null) Text(
                mensaje, style = t.pequeno, color = c.texto,
                modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).vidrio(RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Cuadricula(listOf(Recorridos.km(metros) to "km", marcha to unidad, Recorridos.tiempo(segundos) to "tiempo", "$kcal" to "kcal"))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonSecundario(
                if (r?.enPausa == true) "Seguir" else "Pausa",
                { if (r?.enPausa == true) ServicioRecorrido.seguir(contexto) else ServicioRecorrido.pausar(contexto) },
                Modifier.weight(1f),
            )
            BotonPrincipal("Terminar", { confirmar = true }, Modifier.weight(1f), activo = r != null)
        }
    }
    if (confirmar) Confirmar(
        "¿Terminar la ${tipo.titulo.lowercase()}?",
        "Se guarda con ${Recorridos.km(metros)} km y ${Recorridos.tiempo(segundos)}. Si no querías, podrás borrarla en el resumen.",
        "Terminar",
        onSi = { confirmar = false; ServicioRecorrido.terminar(contexto) },
        onNo = { confirmar = false },
    )
}

// ---------------------------------------------------------------- 3 · Resumen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PantallaResumen(id: Long, onAtras: () -> Unit, onCompartir: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val bd = remember { Actividades.de(contexto) }
    val alcance = rememberCoroutineScope()
    val r by remember(id) { bd.observar(id) }.collectAsState(initial = null)
    val puntos by produceState<List<PuntoGps>?>(null, id, r?.fin) { value = withContext(Dispatchers.IO) { bd.puntos(id) } }
    var verTramos by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding().padding(horizontal = MARGEN)) {
        val x = r
        BarraSuperior("‹", onAtras, x?.let { "${it.tipo.titulo} · ${cuando(it.inicio)}" } ?: "") {
            if (x != null && !x.enCurso) Text("Borrar", style = t.pequeno, color = c.rojo, modifier = Modifier.clickable { borrar = true }.padding(8.dp))
        }
        if (x == null || x.enCurso) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("Guardando la actividad…", style = t.cuerpo, color = c.texto2) }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(22.dp)).vidrio(RoundedCornerShape(22.dp))) {
                val pts = puntos
                if (pts == null) Unit else if (pts.isNotEmpty()) MapaRecorrido(pts, Modifier.fillMaxSize())
                else Text("Sin recorrido: el GPS no llegó a dar puntos buenos.", style = t.pequeno, color = c.texto2, modifier = Modifier.align(Alignment.Center).padding(20.dp), textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(12.dp))
            val (marcha, unidad) = Recorridos.marcha(x.tipo, x.metros, x.segundos)
            Cuadricula(
                listOf(
                    Recorridos.km(x.metros) to "km", Recorridos.tiempo(x.segundos) to "tiempo",
                    marcha to if (x.tipo.porRitmo) "ritmo medio /km" else "velocidad media km/h",
                    "+${x.desnivel.toInt()} m" to "desnivel",
                )
            )
            Spacer(Modifier.height(10.dp))
            TarjetaEsfuerzo(x)
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonSecundario("Tramos por km", { verTramos = true }, Modifier.weight(1f))
            BotonPrincipal("Compartir tarjeta", onCompartir, Modifier.weight(1f))
        }
    }

    if (verTramos) ModalBottomSheet(
        onDismissRequest = { verTramos = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.hoja,
    ) { HojaTramos(r, puntos.orEmpty()) }
    if (borrar) Confirmar(
        "¿Borrar la actividad?", "Se borran el recorrido y sus datos, y sus kcal dejan de sumar a tu Ejercicio. No se puede deshacer.", "Borrar",
        onSi = {
            borrar = false
            alcance.launch { withContext(Dispatchers.IO) { bd.borrar(id) }; Toast.makeText(contexto, "Actividad borrada", Toast.LENGTH_SHORT).show(); onAtras() }
        },
        onNo = { borrar = false },
    )
}

@Composable
private fun TarjetaEsfuerzo(r: Recorrido) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val deHoy = Recorridos.fecha(r.inicio) == LocalDate.now()
    Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text("ESFUERZO ESTIMADO", style = t.etiqueta, color = c.acento)
        Text("${Recorridos.nombreEsfuerzo(r.esfuerzo)} · ${r.esfuerzo} de 10", style = t.titulo, color = c.texto, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        BarraEsfuerzo(r.esfuerzo)
        Text(
            "${r.kcal} kcal · ${if (deHoy) "se suman a tu Ejercicio de hoy" else "se sumaron a tu Ejercicio de ese día"}. Calculado con tu ritmo, el desnivel y tu peso.",
            style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** 10 rayitas: las del esfuerzo con el degradado de la marca. */
@Composable
internal fun BarraEsfuerzo(valor: Int) {
    val c = KcalmaTheme.colores
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        (1..10).forEach { i ->
            Box(
                Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                    .then(if (i <= valor) Modifier.background(c.degradado) else Modifier.background(c.fondo4))
            )
        }
    }
}

@Composable
private fun HojaTramos(r: Recorrido?, puntos: List<PuntoGps>) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val tramos = remember(puntos) { Recorridos.tramos(puntos) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
        Text("Tramos por km", style = t.marca, color = c.texto, modifier = Modifier.padding(bottom = 12.dp))
        if (tramos.isEmpty()) Text("Aún no hay un km completo.", style = t.cuerpo, color = c.texto2)
        val porRitmo = r?.tipo?.porRitmo != false
        // La barra es más larga cuanto más rápido es el tramo
        val rapidez = tramos.map { it.metros / it.segundos.coerceAtLeast(1) }
        val maximo = rapidez.maxOrNull() ?: 1.0
        tramos.forEachIndexed { i, tr ->
            val valor = if (porRitmo) Recorridos.ritmoTexto(Recorridos.ritmo(tr.metros, tr.segundos)) + " /km"
            else Recorridos.velocidadTexto(Recorridos.kmh(tr.metros, tr.segundos)) + " km/h"
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (tr.metros < 999) "${Recorridos.km(tr.metros)}" else "Km ${tr.km}", style = t.cuerpo, color = c.texto2, modifier = Modifier.width(64.dp))
                Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.fondo3)) {
                    Box(Modifier.fillMaxWidth((rapidez[i] / maximo).toFloat().coerceIn(0.05f, 1f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.degradado))
                }
                Text(valor, style = t.numero, color = c.texto, modifier = Modifier.width(96.dp), textAlign = TextAlign.End)
            }
        }
    }
}

// ---------------------------------------------------------------- Historial

@Composable
private fun PantallaHistorial(onAtras: () -> Unit, onAbrir: (Recorrido) -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val lista by remember { Actividades.de(contexto).terminadas() }.collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().padding(horizontal = MARGEN)) {
        BarraSuperior("‹", onAtras, "Actividades")
        val mes = java.time.YearMonth.now()
        val delMes = lista.filter { java.time.YearMonth.from(Recorridos.fecha(it.inicio)) == mes }
        if (delMes.isNotEmpty()) Text(
            "Este mes: ${delMes.size} ${if (delMes.size == 1) "actividad" else "actividades"} · ${Recorridos.km(delMes.sumOf { it.metros })} km · ${delMes.sumOf { it.kcal }} kcal",
            style = t.pequeno, color = c.texto2, modifier = Modifier.padding(bottom = 10.dp),
        )
        if (lista.isEmpty()) Text("Aún no hay actividades. Empieza una desde Entreno → Salir a moverme.", style = t.cuerpo, color = c.texto2)
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
            items(lista, key = { it.id }) { r -> FilaActividad(r) { onAbrir(r) } }
        }
    }
}
