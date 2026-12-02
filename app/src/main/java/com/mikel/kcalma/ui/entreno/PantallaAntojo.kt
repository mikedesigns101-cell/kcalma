package com.mikel.kcalma.ui.entreno

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.datos.Respuesta
import com.mikel.kcalma.dominio.Alimento
import com.mikel.kcalma.dominio.Antojo
import com.mikel.kcalma.dominio.IntensidadAntojo
import com.mikel.kcalma.dominio.TipoAntojo
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.Segmentado
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.KcalmaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ESPERA_MS = 10 * 60 * 1000L

/** Lo que enseña la respuesta: las acciones, la ración y si vienen de la IA. */
private class Respuesta0(
    val acciones: List<Antojo.Accion>, val deIa: Boolean, val avisoIa: String?,
    val racion: Antojo.Racion, val alimento: Alimento, val texto: String,
)

/**
 * «Tengo un antojo»: el usuario elige qué le apetece y cuánto, y el entrenador responde en burbujas. Las acciones las redacta
 * Gemini si hay clave (si no, o si falla, salen las fijas); la ración la calcula el código con lo que queda hoy.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun PantallaAntojo(
    restantesKcal: Int, restantesProteina: Int, comidoHoy: String, objetivo: com.mikel.kcalma.dominio.Objetivo,
    /** Null si no hay clave de Gemini. */
    pedirIa: (suspend (String) -> Respuesta<List<Antojo.Accion>>)?,
    /** Alimento del catálogo para una consulta, o null. */
    buscar: suspend (String) -> Alimento?,
    onAtras: () -> Unit, onApuntar: (Alimento, Double) -> Unit,
) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val alcance = rememberCoroutineScope()
    var tipo by rememberSaveable { mutableStateOf(TipoAntojo.DULCE) }
    var intensidad by rememberSaveable { mutableStateOf(IntensidadAntojo.BASTANTE) }
    var pregunta by rememberSaveable { mutableStateOf<String?>(null) }
    var pensando by remember { mutableStateOf(false) }
    var respuesta by remember { mutableStateOf<Respuesta0?>(null) }
    // Cuenta atrás: instante en que acaba (0 = no hay) y si ya acabó
    var fin by rememberSaveable { mutableLongStateOf(0L) }
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var acabada by rememberSaveable { mutableStateOf(false) }
    var desenlace by rememberSaveable { mutableStateOf<Int?>(null) } // 0 pasó, 1 sigue
    val lista = rememberLazyListState()

    LaunchedEffect(fin) {
        if (fin == 0L) return@LaunchedEffect
        while (true) {
            ahora = System.currentTimeMillis()
            if (ahora >= fin) { acabada = true; fin = 0L; break }
            delay(250)
        }
    }

    fun preguntar() {
        if (pensando) return
        pregunta = "Me apetece algo ${tipo.nombre.lowercase()} · ${intensidad.nombre.lowercase()}"
        respuesta = null; fin = 0L; acabada = false; desenlace = null
        pensando = true
        val hora = java.time.LocalTime.now().hour
        alcance.launch {
            val ops = Antojo.opciones(tipo)
            val hallados = ops.map { o -> o to buscar(o.consulta)?.takeIf { it.kcal > 0 && Antojo.catalogoValido(o, it.kcal) } }
            val racion = Antojo.racion(tipo, intensidad, restantesKcal, hallados.mapNotNull { (o, a) -> a?.let { o.consulta to it.kcal } }.toMap())
            val alimento = hallados.firstOrNull { it.first == racion.opcion }?.second ?: racion.opcion.alimento()
            var acciones = Antojo.acciones(tipo, intensidad, hora)
            var deIa = false
            var aviso: String? = null
            if (pedirIa != null) {
                val peticion = Antojo.peticion(tipo, intensidad, hora, restantesKcal, restantesProteina, comidoHoy, objetivo)
                when (val r = pedirIa(peticion)) {
                    is Respuesta.Ok -> { acciones = r.valor; deIa = true }
                    Respuesta.ClaveMala -> aviso = "La clave de Gemini no es válida, así que te dejo estas ideas fijas."
                    Respuesta.Limite -> aviso = "Has llegado al límite gratuito de Gemini por ahora, así que te dejo estas ideas fijas."
                    Respuesta.SinConexion -> aviso = "Sin conexión a internet, así que te dejo estas ideas fijas."
                    is Respuesta.Fallo -> aviso = "La IA no respondió, así que te dejo estas ideas fijas."
                }
            }
            respuesta = Respuesta0(acciones, deIa, aviso, racion, alimento, Antojo.textoRacion(racion, restantesKcal))
            pensando = false
        }
    }

    val esperando = fin > 0L
    LaunchedEffect(respuesta, esperando, acabada, desenlace) { if (respuesta != null) lista.animateScrollToItem(lista.layoutInfo.totalItemsCount) }

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.padding(horizontal = MARGEN)) { BarraSuperior("‹", onAtras, "Tengo un antojo") }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lista, contentPadding = PaddingValues(horizontal = MARGEN, vertical = 4.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TipoAntojo.entries.forEach { o ->
                        val on = o == tipo
                        Text(
                            o.nombre, style = t.diminuto, color = if (on) c.texto else c.texto2, textAlign = TextAlign.Center, maxLines = 1,
                            modifier = Modifier.weight(1f).vidrio(RoundedCornerShape(12.dp), resaltado = on).clickable { tipo = o }
                                .padding(horizontal = 4.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            item { Segmentado(IntensidadAntojo.entries.map { it.nombre }, intensidad.ordinal) { intensidad = IntensidadAntojo.entries[it] } }
            if (pregunta == null) item {
                Burbuja("Cuéntame qué te apetece y cuánto. Te propongo qué hacer antes de abrir la nevera, sin culpas.")
            }
            pregunta?.let { p -> item { Burbuja(p, mio = true) } }
            if (pensando) item { Text("Pensando…", style = t.pequeno, color = c.texto3, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)) }
            respuesta?.let { r ->
                item {
                    Burbuja(buildString {
                        append(Antojo.intro(intensidad))
                        r.acciones.forEachIndexed { i, a -> append("\n\n${i + 1}. ${a.titulo}\n${a.texto}") }
                        if (r.avisoIa != null) append("\n\n${r.avisoIa}")
                    })
                }
                item { Burbuja("Si te lo vas a comer igualmente\n${r.texto}") }
                if (esperando) item { CuentaAtras((fin - ahora).coerceAtLeast(0), ESPERA_MS) }
                if (acabada) item {
                    Column {
                        Burbuja("Han pasado los 10 minutos. ¿Sigue el antojo?")
                        if (desenlace == null) Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotonPastilla("Ya se me ha pasado", { desenlace = 0 })
                            BotonTexto("Sigue", { desenlace = 1 }, color = c.texto2)
                        }
                    }
                }
                desenlace?.let { d ->
                    item { Burbuja(if (d == 0) "Muy bien: esperar funciona. Y si vuelve, aquí estoy." else "Es normal, a veces sigue. Si te lo vas a comer, hazlo con calma y en un plato: la ración de arriba te encaja.", mio = false) }
                }
            }
        }
        val r = respuesta
        Column(Modifier.padding(horizontal = MARGEN).padding(top = 8.dp, bottom = 12.dp)) {
            if (r == null) BotonPrincipal(if (pensando) "Pensando…" else "Dime qué hago", { preguntar() }, activo = !pensando)
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (esperando) BotonVidrio("Cancelar la espera") { fin = 0L }
                    else BotonVidrio("Esperar 10 min") { acabada = false; desenlace = null; fin = System.currentTimeMillis() + ESPERA_MS; ahora = System.currentTimeMillis() }
                }
                Box(Modifier.weight(1f)) { BotonPrincipal("Apuntar ${r.racion.etiquetaCorta}", { onApuntar(r.alimento, r.racion.gramos) }) }
            }
        }
    }
}

@Composable
private fun BotonVidrio(texto: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(52.dp).vidrio(RoundedCornerShape(26.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(texto, style = KcalmaTheme.tipo.tituloTarjeta, color = KcalmaTheme.colores.texto) }
}

@Composable
private fun Burbuja(texto: String, mio: Boolean = false) {
    val c = KcalmaTheme.colores
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = if (mio) Alignment.End else Alignment.Start) {
        Text(
            texto, style = KcalmaTheme.tipo.cuerpo, color = c.texto,
            modifier = Modifier.widthIn(max = 320.dp).vidrio(RoundedCornerShape(18.dp), resaltado = mio).padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

/** Anillo con el tiempo que queda; el texto va centrado de verdad (Box centrado y cifras de ancho fijo). */
@Composable
private fun CuentaAtras(quedaMs: Long, totalMs: Long) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val seg = ((quedaMs + 999) / 1000).toInt()
    val progreso = (quedaMs.toFloat() / totalMs).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val grosor = 9.dp.toPx()
                val lado = size.minDimension - grosor
                val arriba = Offset((size.width - lado) / 2, (size.height - lado) / 2)
                drawArc(c.fondo3, 0f, 360f, false, arriba, Size(lado, lado), style = Stroke(grosor))
                drawArc(c.acento, -90f, 360f * progreso, false, arriba, Size(lado, lado), style = Stroke(grosor, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "%d:%02d".format(seg / 60, seg % 60),
                    style = t.numeroGrande.copy(fontFeatureSettings = "tnum"), color = c.texto, textAlign = TextAlign.Center,
                )
                Text("respira y haz otra cosa", style = t.diminuto, color = c.texto3, textAlign = TextAlign.Center)
            }
        }
    }
}
