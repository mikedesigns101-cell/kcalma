package com.mikel.kcalma.datos

import android.content.Context
import com.mikel.kcalma.dominio.Alimento
import com.mikel.kcalma.dominio.CorreccionGlobal
import com.mikel.kcalma.dominio.Precision
import com.mikel.kcalma.dominio.normalizar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Punto único de acceso a los alimentos: catálogo, productos guardados y Open Food Facts. */
class Repositorio(contexto: Context) {
    val catalogo = Catalogo(contexto)
    val diario = Diario(contexto)
    val entrenos = Entrenos(contexto)
    val correcciones = Correcciones(contexto)

    /** [supermercado]: null = todos, "" = solo genéricos. */
    suspend fun buscar(consulta: String, supermercado: String?): List<Alimento> = withContext(Dispatchers.IO) {
        val propios = if (supermercado == null) diario.buscarProductos(consulta) else emptyList()
        // Los de la comunidad van al final y solo si ese código no lo tiene ya el usuario ni el catálogo
        val delCatalogo = catalogo.buscar(consulta, supermercado)
        val vistos = (propios + delCatalogo).mapNotNull { it.codigoBarras }.toSet()
        val comunidad = if (supermercado == null) diario.buscarComunidad(consulta).filter { it.codigoBarras !in vistos } else emptyList()
        propios + delCatalogo + comunidad
    }

    /**
     * Alimento de la base que corresponde a lo que propone la IA: genéricos primero (de la consulta más
     * estricta a la más amplia) y, si no, cualquier producto. Null si nada encaja.
     */
    suspend fun emparejar(busqueda: String, nombre: String, kcal100: Double): Alimento? = emparejarCorregido(busqueda, nombre, kcal100)?.alimento

    /** Alimento elegido y, si viene de una corrección de la comunidad con factor fiable, el factor para los gramos de la IA. */
    data class Emparejo(val alimento: Alimento, val factor: Double? = null)

    /** Orden: lo que ya eligió este usuario, lo que corrige la comunidad y, por último, el emparejado automático. */
    suspend fun emparejarCorregido(busqueda: String, nombre: String, kcal100: Double): Emparejo? {
        // Si el usuario ya corrigió antes este mismo alimento, vale su elección
        withContext(Dispatchers.IO) { runCatching { diario.preferido(busqueda) }.getOrNull() }?.let { return Emparejo(it) }
        // Si la comunidad lo corrige de forma clara y ese alimento está en este móvil, vale esa corrección
        Precision.elegirCorreccion(correcciones.globales(), busqueda)?.let { g ->
            resolver(g)?.let { return Emparejo(it, g.factor) }
        }
        val consultas = Emparejado.consultas(busqueda, nombre)
        val a = consultas.firstNotNullOfOrNull { q -> Emparejado.elegir(buscar(q, "").take(30), "$busqueda $nombre", kcal100) }
            ?: consultas.firstNotNullOfOrNull { q -> Emparejado.elegir(buscar(q, null).take(30), "$busqueda $nombre", kcal100) }
        return a?.let { Emparejo(it) }
    }

    /** Busca en datos de este móvil (nunca en internet) el alimento al que apunta una corrección de la comunidad. */
    private suspend fun resolver(g: CorreccionGlobal): Alimento? = withContext(Dispatchers.IO) {
        runCatching {
            if (g.codigo != null) diario.productoPorCodigo(g.codigo) ?: catalogo.porCodigo(g.codigo) ?: diario.comunidadPorCodigo(g.codigo)
            else catalogo.buscar(g.nombre, "", 50).firstOrNull { it.generico && normalizar(it.nombre) == normalizar(g.nombre) }
        }.getOrNull()
    }

    /**
     * El alimento a apuntar si [original] se hace con [cocinado]: su versión ya cocinada de la base
     * («Pollo, pechuga, plancha») si la hay; si no, [original], al que se suma el aceite.
     */
    suspend fun cocinar(original: Alimento, cocinado: com.mikel.kcalma.dominio.Cocinado): Alimento = withContext(Dispatchers.IO) {
        val primera = com.mikel.kcalma.dominio.normalizar(original.nombre).substringBefore(' ')
        val genericos = if (original.generico && primera.isNotEmpty()) runCatching { catalogo.buscar(primera, "", 80) }.getOrDefault(emptyList()) else emptyList()
        com.mikel.kcalma.dominio.Cocinado.aplicar(original, cocinado, genericos)
    }

    /** Orden: productos ya guardados, catálogo y, si no está, Open Food Facts (se guarda en el móvil). */
    suspend fun porCodigo(codigo: String): Busqueda = withContext(Dispatchers.IO) {
        diario.productoPorCodigo(codigo)?.let { return@withContext Busqueda.Encontrado(it) }
        catalogo.porCodigo(codigo)?.let { return@withContext Busqueda.Encontrado(it) }
        val off = OpenFoodFacts.buscar(codigo).also { if (it is Busqueda.Encontrado) diario.guardarProducto(it.alimento) }
        // La comunidad solo cuenta si no está en el móvil, en el catálogo ni en Open Food Facts: nunca pisa datos oficiales
        if (off is Busqueda.Encontrado) off else diario.comunidadPorCodigo(codigo)?.let { Busqueda.Encontrado(it) } ?: off
    }
}
