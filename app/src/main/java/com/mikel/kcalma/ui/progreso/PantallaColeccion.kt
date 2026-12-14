package com.mikel.kcalma.ui.progreso

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.datos.AlmacenPuntos
import com.mikel.kcalma.dominio.Insignia
import com.mikel.kcalma.dominio.Insignias
import com.mikel.kcalma.dominio.Puntos
import com.mikel.kcalma.dominio.Rareza
import com.mikel.kcalma.dominio.Sobre
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.Ic
import com.mikel.kcalma.ui.componentes.Icono
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.KcalmaTheme

@Composable
fun Rareza.color(): Color {
    val c = KcalmaTheme.colores
    return when (this) {
        Rareza.COMUN -> c.rarezaComun
        Rareza.RARA -> c.rarezaRara
        Rareza.EPICA -> c.rarezaEpica
        Rareza.LEGENDARIA -> c.rarezaLegendaria
    }
}

/** Insignia dibujada con Compose: círculo con el color de su rareza y un icono de la app. Sin [conseguida], silueta. */
@Composable
fun InsigniaVista(insignia: Insignia, tamano: Dp, conseguida: Boolean = true, modifier: Modifier = Modifier) {
    val c = KcalmaTheme.colores
    val color = if (conseguida) insignia.rareza.color() else c.texto3
    Box(
        modifier.size(tamano).clip(CircleShape).background(color.copy(alpha = if (conseguida) .18f else .08f))
            .border(if (insignia.rareza == Rareza.LEGENDARIA && conseguida) 2.5.dp else 1.5.dp, color.copy(alpha = if (conseguida) 1f else .4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (conseguida) Icono(runCatching { Ic.valueOf(insignia.icono) }.getOrDefault(Ic.ESTRELLA), tamano = tamano * .52f, color = color)
        else Text("?", style = KcalmaTheme.tipo.titulo, color = color)
    }
}

/** Colección de insignias: saldo, cómo se ganan los puntos, sobres y rejilla. */
@Composable
fun PantallaColeccion(ganados: Int, almacen: AlmacenPuntos, onAtras: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    var saldo by remember { mutableIntStateOf((ganados - almacen.gastado).coerceAtLeast(0)) }
    var coleccion by remember { mutableStateOf(almacen.coleccion) }
    var llevada by remember { mutableStateOf(almacen.llevada) }
    var elegida by remember { mutableStateOf<String?>(null) }
    var sobre by remember { mutableStateOf<Sobre?>(null) }
    val giro = remember { Animatable(0f) }
    var cuentaSobres by remember { mutableIntStateOf(0) }
    LaunchedEffect(cuentaSobres) {
        if (cuentaSobres == 0) return@LaunchedEffect
        giro.snapTo(0f)
        giro.animateTo(180f, tween(900))
    }

    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding()) {
        Box(Modifier.padding(horizontal = 16.dp)) { BarraSuperior("‹", onAtras, "Colección") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
            // Saldo y sobre
            Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(18.dp), resaltado = true).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PUNTOS", style = t.etiqueta, color = c.acento)
                Text("$saldo", style = t.numeroGrande, color = c.texto)
                Spacer(Modifier.height(10.dp))
                val actual = sobre
                if (actual != null) {
                    val mostrandoFrente = giro.value >= 90f
                    Box(
                        Modifier.size(132.dp).graphicsLayer { rotationY = giro.value; cameraDistance = 14f * density },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!mostrandoFrente) Box(
                            Modifier.size(120.dp).clip(RoundedCornerShape(18.dp)).background(c.fondo4).border(1.5.dp, c.acento, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icono(Ic.CHISPAS, tamano = 40.dp) }
                        else Box(Modifier.graphicsLayer { rotationY = 180f }, contentAlignment = Alignment.Center) {
                            InsigniaVista(actual.insignia, 120.dp)
                        }
                    }
                    if (mostrandoFrente) {
                        Text(actual.insignia.nombre, style = t.titulo, color = actual.insignia.rareza.color(), modifier = Modifier.padding(top = 8.dp))
                        Text(
                            actual.insignia.rareza.nombre + if (actual.repetida) " · repetida, te devolvemos ${Insignias.REPETIDA} puntos" else " · nueva",
                            style = t.pequeno, color = c.texto2, textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                BotonPrincipal(
                    "Abrir sobre (${Insignias.COSTE_SOBRE})",
                    {
                        almacen.abrirSobre(saldo)?.let { s ->
                            saldo = (ganados - almacen.gastado).coerceAtLeast(0)
                            coleccion = almacen.coleccion
                            sobre = s
                            cuentaSobres++
                        }
                    },
                    activo = saldo >= Insignias.COSTE_SOBRE,
                )
                if (saldo < Insignias.COSTE_SOBRE) Text(
                    "Te faltan ${Insignias.COSTE_SOBRE - saldo} puntos para el siguiente sobre.", style = t.pequeno, color = c.texto3,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // Cómo se ganan
            Text("CÓMO SE GANAN", style = t.etiqueta, color = c.texto3, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp))
            Column(Modifier.fillMaxWidth().vidrio(RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Regla("Apuntar al menos 2 comidas", Puntos.DOS_COMIDAS)
                Regla("Quedar dentro de tu objetivo (±10 %)", Puntos.EN_OBJETIVO)
                Regla("Terminar un entreno", Puntos.ENTRENO)
                Regla("Actividad con GPS de 20 min o más", Puntos.ACTIVIDAD)
                Regla("Pesarte", Puntos.PESARSE)
                Regla("Hacer movilidad guiada", Puntos.MOVILIDAD)
                Regla("Cada ${Puntos.DIAS_RACHA} días seguidos apuntando", Puntos.RACHA)
                Text("El primer sobre es de regalo. Cuenta cada día desde que instalaste esta versión; el objetivo puntúa al cerrar el día.", style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 4.dp))
            }

            // Detalle de la tocada
            val vista = Insignias.de(elegida)
            if (vista != null) {
                Row(
                    Modifier.padding(top = 16.dp).fillMaxWidth().vidrio(RoundedCornerShape(18.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InsigniaVista(vista, 52.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(vista.nombre, style = t.titulo, color = c.texto)
                        Text(vista.rareza.nombre, style = t.pequeno, color = vista.rareza.color())
                        Text(vista.frase, style = t.pequeno, color = c.texto2)
                    }
                    val lleva = llevada == vista.id
                    Text(
                        if (lleva) "La llevas" else "Llevar esta", style = t.tituloTarjeta, color = if (lleva) c.texto3 else c.acento,
                        modifier = Modifier.vidrio(RoundedCornerShape(14.dp))
                            .clickable(enabled = !lleva) { almacen.llevada = vista.id; llevada = vista.id }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            // Rejilla
            Text(
                "COLECCIÓN · ${coleccion.size} de ${Insignias.todas.size}", style = t.etiqueta, color = c.texto3,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp, start = 2.dp),
            )
            Insignias.todas.chunked(4).forEach { fila ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fila.forEach { ins ->
                        val tengo = ins.id in coleccion
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(enabled = tengo) { elegida = ins.id }.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            InsigniaVista(ins, 54.dp, conseguida = tengo)
                            Text(
                                if (tengo) ins.nombre else "Sin conseguir", style = t.diminuto, color = if (tengo) c.texto2 else c.texto3,
                                textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 4.dp),
                            )
                            if (llevada == ins.id) Text("llevada", style = t.diminuto, color = c.acento)
                        }
                    }
                    repeat(4 - fila.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Regla(texto: String, puntos: Int) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(texto, style = t.cuerpo, color = c.texto2, modifier = Modifier.weight(1f))
        Text("+$puntos", style = t.tituloTarjeta, color = c.acento)
    }
}

/** Insignia pequeña junto al apodo en Amigos; nada si el id no existe. */
@Composable
fun InsigniaApodo(id: String?, modifier: Modifier = Modifier) {
    val i = Insignias.de(id) ?: return
    InsigniaVista(i, 20.dp, modifier = modifier)
}
