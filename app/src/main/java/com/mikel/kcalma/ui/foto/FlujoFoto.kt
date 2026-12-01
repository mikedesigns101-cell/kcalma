package com.mikel.kcalma.ui.foto

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mikel.kcalma.datos.Claves
import com.mikel.kcalma.datos.Emparejado
import com.mikel.kcalma.datos.Gemini
import com.mikel.kcalma.datos.Reconocido
import com.mikel.kcalma.datos.Registro
import com.mikel.kcalma.datos.Repositorio
import com.mikel.kcalma.datos.Respuesta
import com.mikel.kcalma.dominio.Alimento
import com.mikel.kcalma.dominio.Cocinado
import com.mikel.kcalma.dominio.ItemFinal
import com.mikel.kcalma.dominio.Precision
import com.mikel.kcalma.dominio.PropuestaIA
import com.mikel.kcalma.dominio.ComidaDia
import com.mikel.kcalma.dominio.Voz
import com.mikel.kcalma.ui.diario.PantallaAnadir
import kotlinx.coroutines.launch

/** Un alimento del plato, ya emparejado con la base de datos (o con la estimación de la IA). */
data class ItemFoto(
    val id: Int,
    val alimento: Alimento,
    val gramos: Double,
    val confianza: String,
    val deLaNota: Boolean = false,
    val estimado: Boolean = false,
    val cocinado: Cocinado = Cocinado.TAL_CUAL,
    /** Lo que buscó la IA para este alimento; sirve para recordar la corrección del usuario. */
    val busqueda: String = "",
    /** El alimento antes de cambiarlo por su versión cocinada; null si no se ha cambiado. */
    val original: Alimento? = null,
    /** Lo que propuso la IA (null si el item no viene de la IA); sirve para saber qué corrige el usuario. */
    val propuesta: PropuestaIA? = null,
)

/** Los alimentos más el aceite de cocinarlos, sumado por tipo de cocinado. Es lo que se apunta en el diario. */
fun List<ItemFoto>.conAceite(): List<ItemFoto> = this + filter { it.gramos > 0 }.groupBy { it.cocinado }
    .mapNotNull { (coc, l) -> l.sumOf { Cocinado.aceitePara(coc, it.alimento, it.gramos) }.takeIf { it > 0 }?.let { ItemFoto(-1 - coc.ordinal, coc.alimentoAceite(), it, "alta") } }

private enum class Paso { CLAVE, CAMARA, DICTAR, ANALIZANDO, RESULTADO, BUSCAR }

/**
 * Foto con IA: clave (solo la primera vez), foto con nota, análisis y revisión.
 * [onAnadir] recibe los alimentos y gramos finales.
 */
@Composable
fun FlujoFoto(
    comidaInicial: ComidaDia,
    repo: Repositorio,
    supermercados: List<String>,
    onCerrar: () -> Unit,
    onAnadir: (ComidaDia, List<ItemFoto>) -> Unit,
    /** En vez de una foto, se dicta (o se escribe) lo comido. Funciona también sin clave de Gemini. */
    dictar: Boolean = false,
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val claves = remember { Claves(contexto.applicationContext) }
    var paso by remember { mutableStateOf(if (dictar) Paso.DICTAR else if (!claves.hayGemini()) Paso.CLAVE else Paso.CAMARA) }
    var frase by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    var comida by remember { mutableStateOf(comidaInicial) }
    var nota by remember { mutableStateOf("") }
    var foto by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var avance by remember { mutableStateOf(0) } // 0 reconociendo · 1 cantidades · 2 base de datos
    val items = remember { mutableStateListOf<ItemFoto>() }
    var editando by remember { mutableStateOf<Int?>(null) } // id del item que se cambia; null = añadir uno nuevo
    var siguienteId by remember { mutableStateOf(0) }

    var preciso by remember { mutableStateOf(false) }
    fun analizar(jpeg: ByteArray, conPrecision: Boolean = false) {
        preciso = conPrecision
        val clave = claves.gemini() ?: run { paso = Paso.CLAVE; return }
        error = null
        avance = 0
        paso = Paso.ANALIZANDO
        alcance.launch {
            when (val r = Gemini.analizar(clave, jpeg, nota, conPrecision)) {
                is Respuesta.Ok -> {
                    avance = 2
                    items.clear()
                    r.valor.forEach { rec -> items += emparejar(rec, repo, siguienteId++, conFactor = true) }
                    Registro.anotar("Reconocidos: " + items.joinToString { "${it.alimento.nombre} ${it.gramos.toInt()} g${if (it.estimado) " (estimado)" else ""}" })
                    paso = Paso.RESULTADO
                }
                Respuesta.ClaveMala -> { error = "Google no acepta la clave. Revísala o crea otra."; paso = Paso.CLAVE }
                Respuesta.Limite -> error = "Has llegado al límite gratuito de Gemini por ahora. Espera un minuto y vuelve a intentarlo."
                Respuesta.SinConexion -> error = "Sin conexión. La foto con IA necesita internet."
                is Respuesta.Fallo -> error = if (r.detalle == "tiempo agotado") "Gemini está tardando demasiado. Prueba otra vez en un momento."
                    else "Gemini no ha podido analizar la foto (${r.detalle}). Prueba otra vez."
            }
        }
    }

    /** Lo dictado → alimentos. Con clave lo separa Gemini; sin clave, sin red o si falla, el intérprete local. */
    fun reconocer() {
        val texto = frase.trim()
        if (texto.isEmpty() || ocupado) return
        error = null
        ocupado = true
        alcance.launch {
            val ia = claves.gemini()?.let { Gemini.dictado(it, texto) }
            items.clear()
            var aviso: String? = null
            if (ia is Respuesta.Ok && ia.valor.isNotEmpty()) ia.valor.forEach { rec -> items += emparejar(rec, repo, siguienteId++, conFactor = false) }
            else {
                val sin = mutableListOf<String>()
                Voz.separar(texto).forEach { p ->
                    val a = repo.emparejar(p.texto, p.texto, 0.0)
                    if (a == null) sin += p.texto
                    else items += ItemFoto(
                        siguienteId++, a, p.cantidad?.entrada(a, comida)?.gramos ?: a.gramosRapidos,
                        if (p.cantidad != null) "alta" else "media", cocinado = Cocinado.paraAlimento(a.nombre, p.cocinado),
                    )
                }
                if (sin.isNotEmpty()) aviso = "No he encontrado: ${sin.joinToString()}. Añádelo con «Añadir algo que falte»."
            }
            Registro.anotar("Dictado (${if (ia is Respuesta.Ok) "IA" else "local"}): " + items.joinToString { "${it.alimento.nombre} ${it.gramos.toInt()} g" })
            ocupado = false
            if (items.isEmpty()) error = "No he entendido ningún alimento. Dilo de otra forma o escríbelo."
            else { error = aviso; paso = Paso.RESULTADO }
        }
    }

    BackHandler {
        when (paso) {
            Paso.BUSCAR -> paso = Paso.RESULTADO
            Paso.RESULTADO -> paso = if (dictar) Paso.DICTAR else Paso.CAMARA
            Paso.ANALIZANDO -> paso = Paso.CAMARA
            else -> onCerrar()
        }
    }

    when (paso) {
        Paso.CLAVE -> PantallaClave(
            errorInicial = error,
            onCerrar = onCerrar,
            onAbrirWeb = {
                contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            },
            probar = { clave -> Gemini.probarClave(clave) },
            onGuardada = { clave -> claves.guardarGemini(clave); error = null; paso = Paso.CAMARA },
        )
        Paso.CAMARA -> PantallaCamara(
            comida = comida,
            nota = nota,
            onNota = { nota = it },
            onComida = { comida = it },
            onCerrar = onCerrar,
            onFoto = { bitmap, jpeg -> foto = bitmap; analizar(jpeg) },
        )
        Paso.DICTAR -> PantallaDictar(
            comida = comida, frase = frase, ocupado = ocupado, error = error, conIa = claves.hayGemini(),
            onFrase = { frase = it }, onComida = { comida = it }, onReconocer = ::reconocer, onCerrar = onCerrar,
        )
        Paso.ANALIZANDO -> PantallaAnalizando(
            foto = foto,
            avance = avance,
            error = error,
            onCerrar = { paso = Paso.CAMARA },
            onReintentar = { foto?.let { analizar(prepararFoto(it).second) } },
        )
        Paso.RESULTADO -> PantallaResultado(
            comida = comida,
            items = items,
            onComida = { comida = it },
            onAtras = { paso = if (dictar) Paso.DICTAR else Paso.CAMARA },
            frase = frase.takeIf { dictar },
            onPreciso = if (!dictar && !preciso && foto != null) ({ foto?.let { analizar(prepararFoto(it).second, conPrecision = true) } }) else null,
            aviso = error.takeIf { dictar },
            onGramos = { id, g -> items.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { items[it] = items[it].copy(gramos = g) } },
            onCocinado = { id, coc ->
                items.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { i ->
                    items[i] = items[i].copy(cocinado = coc)
                    // Si la base tiene ese alimento ya hecho así, se cambia por él (sus datos ya cuentan el cocinado)
                    val original = items[i].original ?: items[i].alimento
                    alcance.launch {
                        val nuevo = repo.cocinar(original, coc)
                        val j = items.indexOfFirst { it.id == id }
                        if (j >= 0 && items[j].cocinado == coc) items[j] = items[j].copy(alimento = nuevo, original = original.takeIf { nuevo != it })
                    }
                }
            },
            onQuitar = { id -> items.removeAll { it.id == id } },
            onCambiar = { id -> editando = id; paso = Paso.BUSCAR },
            onAnadirOtro = { editando = null; paso = Paso.BUSCAR },
            mejorarCamara = remember { repo.correcciones.activo },
            onConfirmar = {
                // Las correcciones van a la cola ya (es instantáneo); el envío lo hace la app, que sigue viva al cerrar esta pantalla
                runCatching { repo.correcciones.encolar(Precision.cambios(items.map { ItemFinal(it.propuesta, it.original ?: it.alimento, it.gramos) })) }
                onAnadir(comida, items.toList().conAceite())
            },
        )
        Paso.BUSCAR -> {
            fun elegir(a: Alimento) {
                val i = items.indexOfFirst { it.id == editando }
                if (i >= 0) {
                    // Se recuerda la corrección: la próxima vez que la IA diga lo mismo, sale este alimento
                    items[i].busqueda.takeIf { it.isNotBlank() }?.let { b -> alcance.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { repo.diario.guardarPreferido(b, a) } } }
                    items[i] = items[i].copy(alimento = a, confianza = "alta", estimado = false, original = null, cocinado = Cocinado.delNombre(a.nombre) ?: items[i].cocinado)
                }
                else items += ItemFoto(siguienteId++, a, a.gramosRapidos, "alta")
                paso = Paso.RESULTADO
            }
            PantallaAnadir(
                comida = comida,
                supermercados = supermercados,
                repo = repo,
                onCambiarComida = {},
                onCerrar = { paso = Paso.RESULTADO },
                onAbrir = ::elegir,
                onAnadirRapido = ::elegir,
                onHabitual = { h ->
                    h.entradas.forEach { e -> items += ItemFoto(siguienteId++, e.alimento, e.gramos, "alta") }
                    paso = Paso.RESULTADO
                },
                onEscanear = null,
                titulo = if (editando != null) "Cambiar" else "Añadir",
                selectorComida = false,
            )
        }
    }
}

/**
 * Busca el alimento reconocido en la base (genéricos primero). Si no aparece, o lo que aparece
 * tiene unas calorías muy distintas de lo esperado (p. ej. «caldo de pollo» por «pollo»), se usa la
 * estimación de la IA marcada como estimada.
 */
private suspend fun emparejar(r: Reconocido, repo: Repositorio, id: Int, conFactor: Boolean): ItemFoto {
    val e = repo.emparejarCorregido(r.busqueda, r.nombre, r.kcal100)
    val candidato = e?.alimento
    return if (candidato != null) {
        val g = Precision.gramosEstimados(r.unidades, candidato.racionValida, r.gramos, if (conFactor && !r.deLaNota) e.factor else null)
        ItemFoto(
            id, candidato, g, r.confianza, r.deLaNota, cocinado = Cocinado.paraAlimento(candidato.nombre, Cocinado.de(r.cocinado)), busqueda = r.busqueda,
            propuesta = PropuestaIA(r.busqueda, r.nombre, r.gramos, Precision.clave(candidato), g, r.kcal100),
        )
    } else {
        val estimado = Alimento(
            nombre = r.nombre, marca = "Estimado por IA",
            kcal = r.kcal100, proteinas = r.proteinas100, hidratos = r.hidratos100, grasas = r.grasas100,
        )
        ItemFoto(
            id, estimado, r.gramos, r.confianza, r.deLaNota, estimado = true, busqueda = r.busqueda,
            propuesta = PropuestaIA(r.busqueda, r.nombre, r.gramos, Precision.clave(estimado), r.gramos, r.kcal100),
        )
    }
}
