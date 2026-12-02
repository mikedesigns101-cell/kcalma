package com.mikel.kcalma.ui.hoy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.dominio.ComidaDia
import com.mikel.kcalma.dominio.Entrada
import com.mikel.kcalma.dominio.Planificadas
import com.mikel.kcalma.ui.componentes.BurbujaIcono
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.icono
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.KcalmaTheme
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Planificar mañana: las comidas del día siguiente, que se apuntan como planificadas hasta confirmarlas. */
@Composable
fun PantallaPlanificar(
    fecha: String,
    objetivoKcal: Int,
    entradas: List<Entrada>,
    onAtras: () -> Unit,
    onComida: (ComidaDia) -> Unit,
    onAnadir: (ComidaDia) -> Unit,
) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val dia = remember(fecha) { LocalDate.parse(fecha).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("es-ES")) }
    val total = Planificadas.totalPlanificado(entradas).kcalInt
    Column(Modifier.fillMaxSize().fondoKcalma().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        BarraSuperior("‹", onAtras, "Mañana · $dia")
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("${com.mikel.kcalma.ui.hoy.miles(total)} kcal planificadas de ${com.mikel.kcalma.ui.hoy.miles(objetivoKcal)}", style = t.titulo, color = c.texto, modifier = Modifier.padding(bottom = 12.dp))
            ComidaDia.entries.forEach { cd ->
                val deEsta = entradas.filter { it.comida == cd && it.planificada }
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 9.dp).vidrio(RoundedCornerShape(18.dp))
                        .clickable { if (deEsta.isEmpty()) onAnadir(cd) else onComida(cd) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BurbujaIcono(cd.icono(), tamano = 38.dp, icon = 19.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(cd.nombre, style = t.tituloTarjeta, color = c.texto)
                        Text(
                            if (deEsta.isEmpty()) "Sin planificar" else deEsta.joinToString(" · ") { it.alimento.nombre + " " + it.etiquetaCantidad },
                            style = t.pequeno, color = c.texto2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (deEsta.isEmpty()) Text("+ Añadir", style = t.pequeno, color = c.acento, modifier = Modifier.clickable { onAnadir(cd) }.padding(6.dp))
                    else Text("Planificado", style = t.diminuto, color = c.texto3)
                }
            }
            Text(
                "Mañana salen en gris en Hoy. Un toque en ✓ las confirma tal cual, o las cambias si comes otra cosa. Mientras no las confirmes no cuentan en tus totales.",
                style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
            )
        }
    }
}
