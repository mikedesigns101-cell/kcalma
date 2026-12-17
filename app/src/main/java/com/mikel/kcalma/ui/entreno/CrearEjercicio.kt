package com.mikel.kcalma.ui.entreno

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.dominio.Ejercicio
import com.mikel.kcalma.dominio.EjerciciosPropios
import com.mikel.kcalma.dominio.Material
import com.mikel.kcalma.dominio.Musculo
import com.mikel.kcalma.dominio.Patron
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.ChipSeleccion
import com.mikel.kcalma.ui.componentes.EstadoChip
import com.mikel.kcalma.ui.componentes.Etiqueta
import com.mikel.kcalma.ui.componentes.FilaChips
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.theme.KcalmaTheme

/**
 * Formulario de «Crear ejercicio» (o de editar uno propio si [inicial] no es null).
 * [onGuardar] recibe el ejercicio ya hecho y si hay que compartirlo con la comunidad.
 */
@Composable
fun PantallaCrearEjercicio(
    inicial: Ejercicio?, nombreInicial: String, onAtras: () -> Unit, onGuardar: (Ejercicio, Boolean) -> Unit,
    /** Al editar: si ya se mandó a la comunidad (no se vuelve a mandar) o si espera en la cola de envío. */
    yaEnviado: Boolean = false, pendiente: Boolean = false,
    /** Materiales que se ofrecen (desde el editor de rutinas, los de su sección). */
    materiales: List<Material> = Material.entries,
) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    var nombre by rememberSaveable { mutableStateOf(inicial?.nombre ?: nombreInicial.trim().take(EjerciciosPropios.NOMBRE_MAX)) }
    var material by rememberSaveable { mutableStateOf(inicial?.material ?: materiales.firstOrNull { it == Material.CUERPO } ?: materiales.first()) }
    var principales by rememberSaveable { mutableStateOf(inicial?.principales ?: emptySet()) }
    var secundarios by rememberSaveable { mutableStateOf(inicial?.secundarios ?: emptySet()) }
    var patron by rememberSaveable { mutableStateOf(inicial?.patron) }
    var porLado by rememberSaveable { mutableStateOf(inicial?.porLado ?: false) }
    var porTiempo by rememberSaveable { mutableStateOf(inicial?.porTiempo ?: false) }
    var pasos by rememberSaveable { mutableStateOf((inicial?.pasos?.map { it.first } ?: emptyList()).let { it + List(EjerciciosPropios.MAX_PASOS - it.size) { "" } }) }
    var error by rememberSaveable { mutableStateOf(inicial?.error ?: "") }
    // Al crear, marcada. Al editar, solo si ya esperaba en la cola: editar nunca comparte por sorpresa
    var compartir by rememberSaveable { mutableStateOf(inicial == null || pendiente) }
    // Mientras no elija el tipo de movimiento, se propone uno según el músculo principal
    val patronEfectivo = patron ?: EjerciciosPropios.patronPorDefecto(principales, material)
    val motivo = EjerciciosPropios.motivo(nombre, principales, secundarios, patronEfectivo, pasos, error)

    Box(Modifier.fillMaxSize().fondoKcalma()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN)) {
            BarraSuperior("✕", onAtras, if (inicial == null) "Crear ejercicio" else "Editar ejercicio")
            Etiqueta("Nombre")
            Campo(nombre, "Por ejemplo: Remo con toalla", EjerciciosPropios.NOMBRE_MAX) { nombre = it }

            Etiqueta("Material")
            FilaChips { materiales.forEach { m -> ChipSeleccion(m.nombre, if (m == material) EstadoChip.SI else EstadoChip.NEUTRO) { material = m } } }

            Etiqueta("Músculos principales")
            FilaChips {
                Musculo.entries.forEach { m ->
                    ChipSeleccion(m.nombre, if (m in principales) EstadoChip.SI else EstadoChip.NEUTRO) {
                        if (m in principales) principales = principales - m
                        else if (principales.size < EjerciciosPropios.MAX_MUSCULOS) { principales = principales + m; secundarios = secundarios - m }
                    }
                }
            }
            Etiqueta("Músculos secundarios (opcional)")
            FilaChips {
                Musculo.entries.filter { it !in principales }.forEach { m ->
                    ChipSeleccion(m.nombre, if (m in secundarios) EstadoChip.SI else EstadoChip.NEUTRO) {
                        secundarios = if (m in secundarios) secundarios - m else if (secundarios.size < EjerciciosPropios.MAX_MUSCULOS) secundarios + m else secundarios
                    }
                }
            }

            Etiqueta("Tipo de movimiento (para la animación)")
            FilaChips {
                EjerciciosPropios.PATRONES.forEach { (p, n) ->
                    ChipSeleccion(n, if (p == patronEfectivo) EstadoChip.SI else EstadoChip.NEUTRO) { patron = p }
                }
            }

            Etiqueta("Cómo se mide")
            FilaChips {
                ChipSeleccion("Por lado", if (porLado) EstadoChip.SI else EstadoChip.NEUTRO) { porLado = !porLado }
                ChipSeleccion("Por tiempo", if (porTiempo) EstadoChip.SI else EstadoChip.NEUTRO) { porTiempo = !porTiempo }
            }

            Etiqueta("Pasos (opcional, máximo ${EjerciciosPropios.MAX_PASOS})")
            pasos.forEachIndexed { i, texto ->
                Box(Modifier.padding(bottom = 6.dp)) { Campo(texto, "Paso ${i + 1}", EjerciciosPropios.MAX_LINEA) { v -> pasos = pasos.toMutableList().also { it[i] = v } } }
            }
            Etiqueta("Error típico (opcional)")
            Campo(error, "Lo que más se suele hacer mal", EjerciciosPropios.MAX_LINEA) { error = it }

            if (inicial != null && yaEnviado) {
                Text("Los cambios no se vuelven a enviar a la comunidad.", style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 14.dp))
            } else if (inicial?.propio != false) {
                Row(
                    Modifier.padding(top = 14.dp).fillMaxWidth().vidrio(RoundedCornerShape(16.dp)).clickable { compartir = !compartir }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (compartir) "☑" else "☐", style = t.titulo, color = if (compartir) c.acento else c.texto3)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text("Compartir con la comunidad", style = t.tituloTarjeta, color = c.texto)
                        Text("Lo verán todos los usuarios de Kcalma, sin tu nombre.", style = t.pequeno, color = c.texto2)
                    }
                }
            }
            if (motivo != null && (nombre.isNotBlank() || principales.isNotEmpty())) {
                Text(motivo, style = t.pequeno, color = c.aviso, modifier = Modifier.padding(top = 10.dp))
            }
            Box(Modifier.padding(bottom = 110.dp))
        }
        BotonPrincipal(
            "Guardar",
            {
                val e = EjerciciosPropios.crear(
                    inicial?.id ?: EjerciciosPropios.idNuevo(), nombre, material, patronEfectivo, principales, secundarios, pasos, error, porLado, porTiempo,
                )
                onGuardar(e, compartir)
            },
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = MARGEN, vertical = 12.dp),
            activo = motivo == null,
        )
    }
}

@Composable
private fun Campo(valor: String, ejemplo: String, maximo: Int, onCambio: (String) -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    BasicTextField(
        valor, { if (it.length <= maximo + 20 && '\n' !in it) onCambio(it) }, singleLine = true,
        textStyle = t.cuerpo.copy(color = c.texto), cursorBrush = SolidColor(c.acento),
        modifier = Modifier.fillMaxWidth().vidrio(RoundedCornerShape(16.dp)).padding(12.dp),
        decorationBox = { campo -> Box { if (valor.isEmpty()) Text(ejemplo, style = t.cuerpo, color = c.texto3); campo() } },
    )
}

/** Botón «+ Crear ejercicio» (y su variante cuando la búsqueda no encuentra nada). */
@Composable
internal fun BotonCrearEjercicio(busca: String, sinResultados: Boolean, onCrear: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val q = busca.trim()
    Column(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().vidrio(RoundedCornerShape(16.dp), resaltado = sinResultados).clickable(onClick = onCrear).padding(12.dp),
    ) {
        Text(
            if (sinResultados && q.isNotEmpty()) "¿No encuentras «$q»? Crear ejercicio" else "+ Crear ejercicio",
            style = t.tituloTarjeta, color = c.acento,
        )
        if (sinResultados) Text("Se guarda en tu móvil y, si quieres, lo comparten todos los usuarios.", style = t.pequeno, color = c.texto2)
    }
}
