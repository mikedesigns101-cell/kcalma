package com.mikel.kcalma.ui.progreso

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mikel.kcalma.datos.Diario
import com.mikel.kcalma.datos.Fotos
import com.mikel.kcalma.dominio.Foto
import com.mikel.kcalma.dominio.Medida
import com.mikel.kcalma.dominio.Medidas
import com.mikel.kcalma.dominio.Zona
import com.mikel.kcalma.ui.componentes.BotonPrincipal
import com.mikel.kcalma.ui.componentes.CampoNumero
import com.mikel.kcalma.ui.componentes.fondoKcalma
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.diario.BarraSuperior
import com.mikel.kcalma.ui.perfil.fechaCorta
import com.mikel.kcalma.ui.theme.KcalmaTheme
import com.mikel.kcalma.dominio.decimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Progreso › Medidas y fotos: medidas del cuerpo en cm y fotos que solo viven en este móvil. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaMedidas(diario: Diario, onAtras: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val almacen = remember { Fotos(contexto.applicationContext) }
    val medidas by remember { diario.medidas() }.collectAsState(initial = emptyList<Medida>())
    val fotos by remember { diario.fotos() }.collectAsState(initial = emptyList<Foto>())
    var hoja by rememberSaveable { mutableStateOf(false) }
    var elegidas by remember { mutableStateOf(emptyList<Long>()) }
    var comparar by remember { mutableStateOf(false) }
    var borrar by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun procesar(uri: Uri) {
        alcance.launch {
            val nombre = withContext(Dispatchers.IO) { almacen.guardar(uri, LocalDate.now().toString()) }
            if (nombre != null) withContext(Dispatchers.IO) { diario.anadirFoto(LocalDate.now().toString(), nombre) }
            else error = "No se ha podido guardar la foto."
        }
    }

    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) procesar(uri) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { hecha ->
        val f = almacen.temporal()
        if (hecha) procesar(Uri.fromFile(f)) else f.delete()
    }
    fun lanzarCamara() {
        val f = almacen.temporal().also { it.delete() }
        camara.launch(FileProvider.getUriForFile(contexto, "${contexto.packageName}.archivos", f))
    }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) lanzarCamara() else error = "Sin permiso de cámara no se puede hacer la foto. Puedes elegir una de la galería."
    }
    fun hacerFoto() {
        if (ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) lanzarCamara()
        else permiso.launch(Manifest.permission.CAMERA)
    }

    Box(Modifier.fillMaxSize().fondoKcalma()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            BarraSuperior("‹", onAtras, "Medidas y fotos")
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // ---- Cintura ----
                val forma = RoundedCornerShape(16.dp)
                Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).vidrio(forma).padding(14.dp)) {
                    Text("Cintura", style = t.titulo, color = c.texto2)
                    val ultima = Medidas.ultima(medidas, Zona.CINTURA)
                    val cambio = Medidas.cambio(medidas, Zona.CINTURA)
                    if (ultima == null) {
                        Text("Aún no has apuntado la cintura. Mídela a la altura del ombligo, sin apretar.", style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 6.dp))
                    } else {
                        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                            Text(decimal(ultima), style = t.numeroGrande, color = c.texto)
                            Text(
                                " cm" + if (cambio != null) " · ${Medidas.textoCambio(cambio)} desde que empezaste" else "",
                                style = t.pequeno, color = c.texto3, modifier = Modifier.padding(bottom = 7.dp, start = 4.dp),
                            )
                        }
                        val serie = Medidas.serie(medidas, Zona.CINTURA)
                        if (serie.size >= 2) GraficaCintura(serie.map { it.second })
                    }
                }
                // ---- Resto de zonas ----
                listOf(Zona.CADERA, Zona.PECHO, Zona.BRAZO, Zona.MUSLO).chunked(2).forEach { par ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        par.forEach { z ->
                            Column(Modifier.weight(1f).vidrio(RoundedCornerShape(16.dp)).padding(12.dp)) {
                                Text(z.nombre, style = t.pequeno, color = c.texto2)
                                val u = Medidas.ultima(medidas, z)
                                Text(if (u == null) "—" else "${decimal(u)} cm", style = t.campo, color = c.texto)
                                val d = Medidas.cambio(medidas, z)
                                Text(if (d == null) " " else Medidas.textoCambio(d), style = t.diminuto, color = c.texto3)
                            }
                        }
                    }
                }
                BotonPrincipal("Añadir medidas de hoy", { hoja = true })

                // ---- Fotos ----
                Text("Fotos (solo en tu móvil)", style = t.titulo, color = c.texto2, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                if (fotos.isEmpty()) Text("Todavía no has hecho ninguna foto de progreso.", style = t.cuerpo, color = c.texto3, modifier = Modifier.padding(bottom = 8.dp))
                fotos.chunked(3).forEach { fila ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fila.forEach { f ->
                            val orden = elegidas.indexOf(f.id)
                            Box(
                                Modifier.weight(1f).aspectRatio(.75f).clip(RoundedCornerShape(12.dp)).background(c.fondo4)
                                    .then(if (orden >= 0) Modifier.border(2.dp, c.acento, RoundedCornerShape(12.dp)) else Modifier)
                                    .clickable { elegidas = Medidas.alternar(elegidas, f.id) },
                            ) {
                                Miniatura(almacen, f.fichero)
                                Text(
                                    fechaCorta(f.fecha), style = t.diminuto, color = c.texto,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(c.fondo0.copy(alpha = .7f)).padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                                if (orden >= 0) Text(
                                    "${orden + 1}", style = t.diminuto, color = c.sobreAcento,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).clip(RoundedCornerShape(8.dp)).background(c.acento).padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        repeat(3 - fila.size) { Box(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Boton("📷 Hacer foto", Modifier.weight(1f)) { hacerFoto() }
                    Boton("🖼️ Galería", Modifier.weight(1f)) { galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
                if (elegidas.size == 2) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Boton("Ver lado a lado", Modifier.weight(1f), resaltado = true) { comparar = true }
                }
                if (elegidas.size == 1) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Boton("Ver grande", Modifier.weight(1f), resaltado = true) { comparar = true }
                    Boton("Borrar", Modifier.weight(1f)) { borrar = true }
                }
                error?.let { Text(it, style = t.pequeno, color = c.aviso, modifier = Modifier.padding(top = 8.dp)) }
                Text(
                    "Toca dos fotos para verlas lado a lado. Las fotos no se suben a ningún sitio ni se comparten con amigos, y no entran en la copia de seguridad: si cambias de móvil, no se pasan. Las medidas sí entran en la copia.",
                    style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    "Puedes recibir un aviso al mes para medirte y hacerte la foto, en Recordatorios (viene apagado).",
                    style = t.pequeno, color = c.texto3, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
                )
            }
        }
    }

    if (hoja) {
        val hoy = LocalDate.now().toString()
        val previa = medidas.firstOrNull { it.fecha == hoy }
        var textos by remember { mutableStateOf(Zona.entries.associateWith { previa?.valores?.get(it)?.let { v -> decimal(v) } ?: "" }) }
        val validos = textos.mapNotNull { (z, tx) -> if (tx.isBlank()) null else Medidas.parsear(tx)?.let { z to it } }.toMap()
        val malos = textos.any { (_, tx) -> tx.isNotBlank() && Medidas.parsear(tx) == null }
        ModalBottomSheet(
            onDismissRequest = { hoja = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = c.hoja,
        ) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
                Text("Medidas de hoy", style = t.tituloPaso, color = c.texto)
                Text("Apunta solo las que quieras. Entre 10 y 250 cm.", style = t.pequeno, color = c.texto2, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                Zona.entries.forEach { z ->
                    val tx = textos.getValue(z)
                    CampoNumero(z.nombre, tx, "cm", { textos = textos + (z to it) }, decimales = true, ejemplo = "—", error = tx.isNotBlank() && Medidas.parsear(tx) == null)
                }
                BotonPrincipal("Guardar", {
                    val nuevas = Medidas.fusionar(previa?.valores ?: emptyMap(), validos)
                    alcance.launch(Dispatchers.IO) { diario.guardarMedidas(hoy, nuevas) }
                    hoja = false
                }, activo = validos.isNotEmpty() && !malos)
            }
        }
    }

    if (comparar) {
        val lista = elegidas.mapNotNull { id -> fotos.firstOrNull { it.id == id } }
        Dialog(onDismissRequest = { comparar = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(c.fondo0).statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    lista.sortedBy { it.fecha }.forEach { f ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fondo4)) { Miniatura(almacen, f.fichero, lado = 1200, escala = ContentScale.Fit) }
                            Text(fechaCorta(f.fecha), style = t.cuerpo, color = c.texto2, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                Box(Modifier.padding(top = 10.dp)) { BotonPrincipal("Cerrar", { comparar = false }) }
            }
        }
    }

    if (borrar) {
        val f = fotos.firstOrNull { it.id == elegidas.firstOrNull() }
        AlertDialog(
            onDismissRequest = { borrar = false },
            containerColor = c.hoja,
            title = { Text("¿Borrar esta foto?", style = t.titulo, color = c.texto) },
            text = { Text("Se borra del móvil y no se puede recuperar.", style = t.cuerpo, color = c.texto2) },
            confirmButton = {
                TextButton({
                    if (f != null) alcance.launch(Dispatchers.IO) { almacen.borrar(f.fichero); diario.borrarFoto(f.id) }
                    elegidas = emptyList(); borrar = false
                }) { Text("Borrar", color = c.rojo) }
            },
            dismissButton = { TextButton({ borrar = false }) { Text("Cancelar", color = c.texto2) } },
        )
    }
}

@Composable
private fun Miniatura(almacen: Fotos, fichero: String, lado: Int = 400, escala: ContentScale = ContentScale.Crop) {
    val bmp by produceState<Bitmap?>(null, fichero) { value = withContext(Dispatchers.IO) { almacen.cargar(fichero, lado) } }
    bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = escala) }
}

@Composable
private fun Boton(texto: String, modifier: Modifier, resaltado: Boolean = false, onClick: () -> Unit) {
    val c = KcalmaTheme.colores
    Box(
        modifier.vidrio(RoundedCornerShape(14.dp), resaltado = resaltado).clickable(onClick = onClick).padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, style = KcalmaTheme.tipo.tituloTarjeta, color = if (resaltado) c.texto else c.texto2) }
}

/** Línea de la cintura a lo largo del tiempo, con el último punto marcado. */
@Composable
private fun GraficaCintura(valores: List<Double>) {
    val c = KcalmaTheme.colores
    val min = valores.min() - 1
    val max = valores.max() + 1
    val degradado = c.degradado
    val punto = c.acento2
    Canvas(Modifier.fillMaxWidth().height(90.dp).padding(vertical = 8.dp)) {
        fun x(i: Int) = i.toFloat() / (valores.size - 1).coerceAtLeast(1) * size.width
        fun y(v: Double) = (size.height * (1 - (v - min) / (max - min))).toFloat()
        val path = Path().apply { valores.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
        drawPath(path, degradado, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(punto, 4.dp.toPx(), Offset(x(valores.lastIndex), y(valores.last())))
    }
}
