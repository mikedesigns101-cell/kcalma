package com.mikel.kcalma.ui.perfil

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.mikel.kcalma.ui.componentes.vidrio
import com.mikel.kcalma.ui.theme.KcalmaTheme

private const val PERMISOS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION

/** Crear el archivo de la cuenta pidiendo un permiso que dure (con el selector normal se pierde al reiniciar). */
class CrearArchivoCuenta : ActivityResultContracts.CreateDocument("application/json") {
    override fun createIntent(context: Context, input: String): Intent = super.createIntent(context, input).addFlags(PERMISOS)
}

/** Elegir la copia con permiso duradero, para seguir copiando en ese mismo archivo. */
class ElegirArchivoCuenta : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "application/octet-stream", "text/plain"))
            .addFlags(PERMISOS)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
}

/** Pide el nombre de la cuenta; luego se abre el selector de Drive. */
@Composable
fun DialogoCrearCuenta(nombreInicial: String, onCrear: (String) -> Unit, onCerrar: () -> Unit) {
    val c = KcalmaTheme.colores
    val t = KcalmaTheme.tipo
    var nombre by remember { mutableStateOf(nombreInicial) }
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = c.hoja,
        title = { Text("Tu cuenta Kcalma", style = t.titulo, color = c.texto) },
        text = {
            Column {
                Text(
                    "Si cambias de móvil, recuperas tus datos desde un archivo de copia. En la siguiente pantalla guárdalo en Google Drive: la app lo mantendrá al día sola.",
                    style = t.cuerpo, color = c.texto2,
                )
                BasicTextField(
                    nombre, { nombre = it.take(30) }, singleLine = true,
                    textStyle = t.cuerpo.copy(color = c.texto), cursorBrush = SolidColor(c.acento),
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp).vidrio(RoundedCornerShape(14.dp)).padding(12.dp),
                    decorationBox = { campo ->
                        Box {
                            if (nombre.isEmpty()) Text("Tu nombre", style = t.cuerpo, color = c.texto3)
                            campo()
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onCrear(nombre.trim().ifEmpty { "mi" }) }) { Text("Elegir dónde guardar", color = c.acento) }
        },
        dismissButton = { TextButton(onClick = onCerrar) { Text("Más tarde", color = c.texto3) } },
    )
}
