package com.mikel.kcalma.ui.entreno

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.dominio.Ejercicio
import com.mikel.kcalma.dominio.EstadoMov
import com.mikel.kcalma.dominio.Material
import com.mikel.kcalma.dominio.MovMovilidad
import com.mikel.kcalma.dominio.Movilidad
import com.mikel.kcalma.dominio.Musculo
import com.mikel.kcalma.dominio.SesionMov
import com.mikel.kcalma.dominio.Valoracion
import com.mikel.kcalma.dominio.ZonaMov
import com.mikel.kcalma.ui.componentes.BotonCristal
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.Ic
import com.mikel.kcalma.ui.componentes.Icono
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.theme.KcalmaTheme
import kotlinx.coroutines.delay
import java.time.LocalDate

// ---------- Textos y figura ----------

private fun musculosDe(z: ZonaMov): Set<Musculo> = when (z) {
    ZonaMov.CADERA -> setOf(Musculo.GLUTEO, Musculo.ADUCTORES)
    ZonaMov.ESPALDA_HOMBROS -> setOf(Musculo.DORSAL, Musculo.HOMBRO, Musculo.TRAPECIO)
    ZonaMov.TOBILLOS_PIERNAS -> setOf(Musculo.GEMELOS, Musculo.ISQUIOS, Musculo.CUADRICEPS)
    ZonaMov.CUERPO_ENTERO -> setOf(Musculo.ABDOMEN, Musculo.DORSAL, Musculo.GLUTEO, Musculo.CUADRICEPS)
}

/** La figura de un movimiento: un ejercicio sin material con la zona resaltada. */
private fun ejercicioDe(m: MovMovilidad) = Ejercicio(m.id, m.nombre, Material.CUERPO, m.patron, musculosDe(m.zona))

private fun reloj(seg: Int) = "%d:%02d".format(seg / 60, seg % 60)

private fun avisarMov(contexto: Context) {
    runCatching {
        contexto.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE))
    }
    runCatching {
        val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, 400)
    }
}

// ---------- Tarjeta de hoy (Hoy y Entreno) ----------

/** "Movilidad de hoy": zona, minutos, nivel, la semana marcada y el botón Empezar. */
@Composable
fun TarjetaMovilidadHoy(estado: EstadoMov, dias: Set<LocalDate>, onEmpezar: () -> Unit, modifier: Modifier = Modifier) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val hoy = LocalDate.now()
    val base = Movilidad.alEmpezar(estado, hoy)
    val sesion = remember(base.nivel, hoy) { Movilidad.sesion(base.nivel, hoy) }
    val lunes = hoy.minusDays(hoy.dayOfWeek.value - 1L)
    val hecha = estado.ultimaFecha == hoy
    Column(modifier.fillMaxWidth().vidrio(RoundedCornerShape(22.dp), resaltado = true).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (hecha) "Movilidad · hecha hoy" else "Movilidad de hoy", style = t.pequeno, color = c.texto2)
                Text("${sesion.zona.nombre} · ${Math.round(sesion.segundos / 60f)} min", style = t.tituloPaso, color = c.texto)
                Text("${sesion.pasos.size} movimientos suaves, sin material. Nivel ${base.nivel} de ${Movilidad.NIVEL_MAX}.", style = t.pequeno, color = c.texto2)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (i in 0..6) {
                val dia = lunes.plusDays(i.toLong())
                val esHoy = dia == hoy
                Column(
                    Modifier.weight(1f).vidrio(RoundedCornerShape(14.dp), resaltado = esHoy).padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(DIAS[i], style = t.diminuto, color = c.texto3)
                    when {
                        dia in dias || (dia == estado.ultimaFecha) -> Icono(Ic.CHECK, tamano = 15.dp, modifier = Modifier.padding(top = 2.dp))
                        esHoy -> Text("hoy", style = t.diminuto, color = c.texto, modifier = Modifier.padding(top = 2.dp))
                        else -> Text("·", style = t.diminuto, color = c.texto3, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        BotonPastilla(if (hecha) "Otra vez" else "Empezar", onEmpezar, Modifier.padding(top = 12.dp))
    }
}

/** Contenido de la sección Movilidad de Entreno. */
@Composable
fun ContenidoMovilidad(estado: EstadoMov, dias: Set<LocalDate>, onEmpezar: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val hoy = LocalDate.now()
    val base = Movilidad.alEmpezar(estado, hoy)
    val sesion = remember(base.nivel, hoy) { Movilidad.sesion(base.nivel, hoy) }
    Column {
        TarjetaMovilidadHoy(estado, dias, onEmpezar)
        Box(Modifier.padding(top = 10.dp)) { ResumenMovilidad(base, Movilidad.rachaActual(estado, hoy)) }
        Rotulo("La sesión de hoy")
        sesion.pasos.forEach { p ->
            Row(
                Modifier.padding(bottom = 6.dp).fillMaxWidth().vidrio(RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(p.mov.nombre, style = t.tituloTarjeta, color = c.texto, modifier = Modifier.weight(1f))
                Text((if (p.mov.porLado) "por lado · " else "") + "${p.segundos} s", style = t.pequeno, color = c.texto2)
            }
        }
        Text(
            "Pasa sola: avisa con un pitido y una vibración al cambiar de movimiento y de lado. No cuenta como entreno en Amigos.",
            style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 4.dp, start = 2.dp),
        )
    }
}

/** Nivel, progreso al siguiente y racha. */
@Composable
private fun ResumenMovilidad(e: EstadoMov, racha: Int) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(22.dp)).padding(14.dp)) {
        Text("Tu movilidad", style = t.tituloTarjeta, color = c.texto)
        Fila("Nivel", "${e.nivel} de ${Movilidad.NIVEL_MAX}")
        if (e.nivel < Movilidad.NIVEL_MAX) {
            Fila("Para subir al nivel ${e.nivel + 1}", "${e.sesionesEnNivel.coerceAtMost(Movilidad.PUNTOS_SUBIR)} de ${Movilidad.PUNTOS_SUBIR} sesiones")
            Barra(e.sesionesEnNivel / Movilidad.PUNTOS_SUBIR.toFloat())
        } else Fila("Nivel máximo", "alcanzado")
        Box(Modifier.padding(top = 10.dp)) { Fila("Racha de movilidad", if (racha == 1) "1 día" else "$racha días") }
    }
}

@Composable
private fun Fila(etiqueta: String, valor: String) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, style = t.cuerpo, color = c.texto2, modifier = Modifier.weight(1f))
        Text(valor, style = t.numero, color = c.texto)
    }
}

@Composable
private fun Barra(fraccion: Float) {
    val c = KcalmaTheme.colores
    val f = fraccion.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).vidrio(RoundedCornerShape(4.dp))) {
        if (f > 0f) Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(c.acento, c.acento2)), size = Size(size.width * f, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
            )
        }
    }
}

// ---------- Sesión guiada y final ----------

/** Pantalla completa de movilidad: primero la sesión guiada, al acabar la pregunta final. */
@Composable
fun PantallaMovilidad(sesion: SesionMov, base: EstadoMov, onSalir: () -> Unit, onGuardar: (Valoracion) -> Unit) {
    var segundos by remember { mutableStateOf<Int?>(null) }
    val s = segundos
    if (s == null) Guiada(sesion, onSalir) { segundos = it } else Final(sesion, base, s, onSalir, onGuardar)
}

@Composable
private fun Guiada(sesion: SesionMov, onSalir: () -> Unit, onTerminar: (Int) -> Unit) {
    val contexto = LocalContext.current
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    var indice by remember { mutableIntStateOf(0) }
    var restante by remember { mutableLongStateOf(sesion.pasos[0].segundos * 1000L) }
    var pausado by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    var total by remember { mutableLongStateOf(0L) }
    var ladoAvisado by remember { mutableStateOf(false) }
    val paso = sesion.pasos[indice]
    val ejercicio = remember(paso.mov.id) { ejercicioDe(paso.mov) }
    BackHandler { pausado = true; confirmar = true }
    val vista = LocalView.current
    DisposableEffect(Unit) { vista.keepScreenOn = true; onDispose { vista.keepScreenOn = false } }

    fun siguiente() {
        avisarMov(contexto)
        if (indice + 1 < sesion.pasos.size) {
            indice++
            restante = sesion.pasos[indice].segundos * 1000L
            ladoAvisado = false
        } else onTerminar((total / 1000).toInt())
    }
    LaunchedEffect(indice, pausado) {
        if (pausado) return@LaunchedEffect
        var antes = System.nanoTime()
        while (true) {
            delay(100)
            val ahora = System.nanoTime()
            val d = (ahora - antes) / 1_000_000
            antes = ahora
            restante -= d; total += d
            val lado = paso.cambioDeLado
            if (lado != null && !ladoAvisado && restante <= (paso.segundos - lado) * 1000L) { ladoAvisado = true; avisarMov(contexto) }
            if (restante <= 0) { siguiente(); return@LaunchedEffect }
        }
    }

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonCristal(Ic.CERRAR, { pausado = true; confirmar = true })
            Text("Movilidad · ${sesion.zona.nombre}", style = t.marca, color = c.texto, modifier = Modifier.weight(1f).padding(start = 10.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            sesion.pasos.forEachIndexed { i, _ ->
                Box(
                    Modifier.weight(1f).vidrio(RoundedCornerShape(12.dp), resaltado = i == indice).padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (i < indice) Icono(Ic.CHECK, tamano = 14.dp)
                    else Text("${i + 1}", style = t.numero, color = if (i == indice) c.texto else c.texto3)
                }
            }
        }
        Column(
            Modifier.padding(top = 12.dp).fillMaxWidth().vidrio(RoundedCornerShape(22.dp)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FiguraEjercicio(ejercicio, Modifier.fillMaxWidth().padding(top = 10.dp).height(140.dp), velocidad = .45f)
            Text(paso.mov.nombre, style = t.tituloPaso, color = c.texto, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Text(paso.mov.instruccion, style = t.cuerpo, color = c.texto2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) {
            val fraccion = (restante / (paso.segundos * 1000f)).coerceIn(0f, 1f)
            val pista = c.texto.copy(alpha = .1f)
            Canvas(Modifier.size(170.dp)) {
                val grosor = 10.dp.toPx()
                val lado = size.minDimension - grosor
                val arriba = Offset(grosor / 2f, grosor / 2f)
                drawArc(pista, 0f, 360f, false, arriba, Size(lado, lado), style = Stroke(grosor))
                drawArc(
                    Brush.linearGradient(listOf(c.acento, c.acento2)), -90f, 360f * fraccion, false, arriba, Size(lado, lado),
                    style = Stroke(grosor, cap = StrokeCap.Round),
                )
            }
            // El número va justo en el centro del anillo (cifras de ancho fijo); el rótulo, debajo, no lo desplaza
            Text(
                reloj(((restante + 999) / 1000).toInt().coerceAtLeast(0)),
                style = t.numeroGrande.copy(fontFeatureSettings = "tnum"), color = c.texto, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
            if (paso.mov.porLado) Text(
                if (ladoAvisado) "segundo lado" else "primer lado",
                style = t.pequeno, color = c.texto2, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).offset(y = 38.dp),
            )
        }
        val sig = sesion.pasos.getOrNull(indice + 1)
        Text(
            when {
                paso.cambioDeLado != null && !ladoAvisado -> "A mitad cambias de lado · pitido y vibración"
                sig != null -> "Siguiente: ${sig.mov.nombre}"
                else -> "Es el último movimiento"
            },
            style = t.cuerpo, color = c.texto2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        if (paso.cambioDeLado != null && !ladoAvisado && sig != null) {
            Text("Siguiente: ${sig.mov.nombre}", style = t.pequeno, color = c.texto3, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonSecundario(if (pausado) "Seguir" else "Pausa", { pausado = !pausado }, Modifier.weight(1f))
            BotonSecundario("Saltar ›", { siguiente() }, Modifier.weight(1f))
        }
    }
    if (confirmar) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmar = false; pausado = false },
        title = { Text("¿Salir de la sesión?") },
        text = { Text("Si sales ahora no se guarda nada.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onSalir) { Text("Salir") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmar = false; pausado = false }) { Text("Seguir") } },
    )
}

@Composable
private fun BotonSecundario(texto: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(50.dp).vidrio(RoundedCornerShape(25.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(texto, style = KcalmaTheme.tipo.titulo, color = KcalmaTheme.colores.texto) }
}

@Composable
private fun Final(sesion: SesionMov, base: EstadoMov, segundos: Int, onSalir: () -> Unit, onGuardar: (Valoracion) -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val hoy = remember { LocalDate.now() }
    var valoracion by remember { mutableStateOf(Valoracion.BIEN) }
    val despues = Movilidad.alTerminar(base, valoracion, hoy)
    BackHandler(onBack = onSalir)
    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("¡Hecho! · ${reloj(segundos)}", style = t.tituloGrande, color = c.texto, modifier = Modifier.padding(top = 20.dp, bottom = 12.dp))
            Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(22.dp)).padding(14.dp)) {
                Text("¿Qué tal ha ido?", style = t.tituloTarjeta, color = c.texto)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Valoracion.entries.forEach { v ->
                        val on = v == valoracion
                        Box(
                            Modifier.weight(1f).vidrio(RoundedCornerShape(14.dp), resaltado = on).clickable { valoracion = v }.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(v.nombre, style = t.cuerpo, color = if (on) c.texto else c.texto2, textAlign = TextAlign.Center) }
                    }
                }
                Text("«Fácil» te sube antes de nivel; «Me ha costado» repite el nivel.", style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 8.dp))
            }
            Box(Modifier.padding(top = 10.dp)) { ResumenMovilidad(despues, despues.racha) }
            if (despues.nivel > base.nivel) Text(
                "¡Subes al nivel ${despues.nivel}!", style = t.titulo, color = c.acento, modifier = Modifier.padding(top = 10.dp, start = 2.dp),
            )
            Text(
                "Si pasas una semana sin hacerla, baja un escalón para volver con suavidad. No cuenta como entreno en Amigos: lleva su propia racha.",
                style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 10.dp, start = 2.dp),
            )
        }
        BotonPrincipal("Guardar", { onGuardar(valoracion) }, Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
    }
}
