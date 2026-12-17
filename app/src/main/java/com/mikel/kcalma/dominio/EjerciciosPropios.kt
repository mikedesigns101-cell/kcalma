package com.mikel.kcalma.dominio

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/**
 * Ejercicios que crea el usuario y ejercicios de la comunidad. Sin Android, para probarlo con tests unitarios.
 * Las comprobaciones son las mismas que hace el robot de GitHub (comunidad/ejercicios.py): la app las repite
 * al mandar y al recibir, para no fiarse del archivo.
 *
 * Ids: propios «u_<aleatorio>», comunidad «c_<n>». Ningún id del catálogo empieza así.
 */
object EjerciciosPropios {
    const val PREFIJO_PROPIO = "u_"
    const val PREFIJO_COMUNIDAD = "c_"

    const val NOMBRE_MIN = 3
    const val NOMBRE_MAX = 60
    const val MAX_MUSCULOS = 6
    const val MAX_PASOS = 3
    const val MAX_LINEA = 140

    /** Patrones de movilidad: solo sirven en sus rutinas, no se ofrecen al crear. */
    val PATRONES_MOVILIDAD = setOf(
        Patron.GATO, Patron.ROT_TORACICA, Patron.SENTADO, Patron.SENT_PROFUNDA, Patron.CIRCULO_BRAZOS,
        Patron.INCLINACION, Patron.PIERNA_BALANCEO, Patron.TOBILLO, Patron.ROT_SUELO,
    )

    /** Tipos de movimiento que se pueden elegir, con su nombre en español. */
    val PATRONES: List<Pair<Patron, String>> = listOf(
        Patron.SENTADILLA to "Sentadilla", Patron.GOBLET to "Sentadilla goblet", Patron.ZANCADA to "Zancada",
        Patron.BISAGRA to "Bisagra de cadera", Patron.PUENTE to "Puente de glúteo", Patron.EXTENSION_PIERNA to "Extensión de pierna",
        Patron.CURL_PIERNA to "Curl de pierna", Patron.GEMELO to "Gemelos",
        Patron.PRESS_BANCA to "Press horizontal", Patron.PRESS_VERTICAL to "Press sobre la cabeza", Patron.FLEXION to "Flexión",
        Patron.FONDOS to "Fondos", Patron.TRICEPS to "Tríceps", Patron.ELEVACION to "Elevación lateral",
        Patron.REMO to "Remo", Patron.DOMINADA to "Dominada", Patron.JALON to "Jalón", Patron.CURL to "Curl de bíceps",
        Patron.CRUNCH to "Abdominal", Patron.PLANCHA to "Plancha", Patron.ESCALADOR to "Escalador",
        Patron.SWING to "Swing", Patron.CLEAN to "Cargada (clean)", Patron.SNATCH to "Arrancada (snatch)",
        Patron.THRUSTER to "Thruster", Patron.HALO to "Halo",
        Patron.SALTO to "Salto", Patron.TIJERA to "Saltos de tijera", Patron.PASO_TIJERA to "Paso de tijera",
        Patron.RODILLAS to "Rodillas arriba", Patron.MARCHA to "Marcha", Patron.PATADA_GLUTEO to "Talones al glúteo",
        Patron.BOXEO to "Boxeo", Patron.LATERAL to "Desplazamiento lateral",
    )

    fun nombrePatron(p: Patron): String = PATRONES.firstOrNull { it.first == p }?.second ?: p.name

    /** Tipo de movimiento razonable según el músculo principal, para no empezar con una lista sin marcar. */
    fun patronPorDefecto(principales: Set<Musculo>, material: Material): Patron {
        val m = Musculo.entries.firstOrNull { it in principales } ?: return Patron.SENTADILLA
        return when (m) {
            Musculo.PECHO -> Patron.PRESS_BANCA
            Musculo.HOMBRO -> Patron.PRESS_VERTICAL
            Musculo.BICEPS, Musculo.ANTEBRAZO -> Patron.CURL
            Musculo.TRICEPS -> Patron.TRICEPS
            Musculo.ABDOMEN, Musculo.OBLICUOS -> Patron.CRUNCH
            Musculo.CUADRICEPS -> if (material == Material.CUERPO) Patron.SENTADILLA else Patron.SENTADILLA
            Musculo.ADUCTORES -> Patron.ZANCADA
            Musculo.GEMELOS -> Patron.GEMELO
            Musculo.TRAPECIO, Musculo.DORSAL -> Patron.REMO
            Musculo.LUMBAR, Musculo.ISQUIOS -> Patron.BISAGRA
            Musculo.GLUTEO -> Patron.PUENTE
        }
    }

    /** Materiales que caben en cada sección (los mismos que usa [Ejercicios.de]). */
    fun materialesDe(s: Seccion): List<Material> = when (s) {
        Seccion.KETTLEBELL -> listOf(Material.KETTLEBELL, Material.CUERPO)
        Seccion.CASA -> listOf(Material.CUERPO, Material.MANCUERNAS, Material.KETTLEBELL)
        Seccion.GIMNASIO -> Material.entries
    }

    /** Cuánto sube el peso al progresar, según el material (igual que en el catálogo). */
    fun saltoDe(m: Material) = when (m) { Material.MAQUINA -> 5.0; Material.MANCUERNAS -> 2.0; Material.CUERPO -> 0.0; else -> 2.5 }

    /** Para comparar nombres: sin tildes, en minúsculas y solo letras y cifras. */
    fun normalizar(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().filter { it.isLetterOrDigit() }

    private fun textoLimpio(s: String, min: Int, max: Int): Boolean {
        val t = s.trim()
        if (t.length !in min..max) return false
        if (t.any { it.code < 32 || it == '<' || it == '>' }) return false
        val plano = t.lowercase()
        return "http" !in plano && "www." !in plano
    }

    /** Por qué no vale, o null si vale. Los textos van pensados para enseñarse al usuario. */
    fun motivo(
        nombre: String, principales: Set<Musculo>, secundarios: Set<Musculo>, patron: Patron,
        pasos: List<String>, error: String,
    ): String? {
        val n = nombre.trim()
        if (n.length < NOMBRE_MIN) return "El nombre necesita al menos $NOMBRE_MIN letras."
        if (n.length > NOMBRE_MAX) return "El nombre es demasiado largo (máximo $NOMBRE_MAX)."
        if (!textoLimpio(n, NOMBRE_MIN, NOMBRE_MAX) || !n.any { it.isLetter() }) return "El nombre no puede llevar enlaces ni símbolos raros."
        if (principales.isEmpty()) return "Elige al menos un músculo principal."
        if (principales.size > MAX_MUSCULOS || secundarios.size > MAX_MUSCULOS) return "Demasiados músculos: máximo $MAX_MUSCULOS de cada tipo."
        if (patron in PATRONES_MOVILIDAD) return "Ese tipo de movimiento no está disponible."
        val lineas = pasos.map { it.trim() }.filter { it.isNotEmpty() }
        if (lineas.size > MAX_PASOS) return "Máximo $MAX_PASOS pasos."
        if (lineas.any { !textoLimpio(it, 1, MAX_LINEA) }) return "Los pasos no pueden llevar enlaces y tienen un máximo de $MAX_LINEA letras cada uno."
        val e = error.trim()
        if (e.isNotEmpty() && !textoLimpio(e, 1, MAX_LINEA)) return "El error típico no puede llevar enlaces y tiene un máximo de $MAX_LINEA letras."
        return null
    }

    /** Comprobación de un ejercicio ya hecho (al recibirlo de la comunidad o al leerlo de una copia). */
    fun valido(e: Ejercicio): Boolean = motivo(e.nombre, e.principales, e.secundarios, e.patron, e.pasos.map { it.first }, e.error) == null &&
        e.pasos.all { it.second.isEmpty() }

    /** Construye el ejercicio ya limpio (sin comprobar: llama antes a [motivo]). */
    fun crear(
        id: String, nombre: String, material: Material, patron: Patron, principales: Set<Musculo>, secundarios: Set<Musculo>,
        pasos: List<String>, error: String, porLado: Boolean, porTiempo: Boolean,
    ) = Ejercicio(
        id = id, nombre = nombre.trim(), material = material, patron = patron,
        principales = principales, secundarios = secundarios - principales,
        pasos = pasos.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_PASOS).map { it to "" },
        error = error.trim(), salto = saltoDe(material), porLado = porLado, porTiempo = porTiempo,
    )

    /** Un id nuevo para un ejercicio propio. */
    fun idNuevo(): String = PREFIJO_PROPIO + java.util.UUID.randomUUID().toString().replace("-", "").take(10)

    // ---- JSON (almacén local, copia de seguridad y archivo de la comunidad) ----

    fun aJson(e: Ejercicio): JSONObject = JSONObject()
        .put("id", e.id).put("nombre", e.nombre).put("material", e.material.name).put("patron", e.patron.name)
        .put("principales", JSONArray(e.principales.map { it.name })).put("secundarios", JSONArray(e.secundarios.map { it.name }))
        .put("pasos", JSONArray(e.pasos.map { it.first })).put("error", e.error)
        .put("por_lado", e.porLado).put("por_tiempo", e.porTiempo)

    /** El ejercicio de un JSON, o null si falta algo o no pasa la validación. El id debe empezar por [prefijo]. */
    fun deJson(o: JSONObject, prefijo: String): Ejercicio? = runCatching {
        fun musculos(k: String): Set<Musculo> {
            val a = o.optJSONArray(k) ?: return emptySet()
            return (0 until a.length()).map { Musculo.valueOf(a.getString(it)) }.toSet()
        }
        val id = o.getString("id")
        if (!id.startsWith(prefijo) || id.length !in (prefijo.length + 1)..40 || !id.all { it.isLetterOrDigit() || it == '_' }) return null
        val pasosJson = o.optJSONArray("pasos")
        val pasos = if (pasosJson == null) emptyList() else (0 until pasosJson.length()).map { pasosJson.getString(it) }
        val e = crear(
            id, o.getString("nombre"), Material.valueOf(o.getString("material")), Patron.valueOf(o.getString("patron")),
            musculos("principales"), musculos("secundarios"), pasos, o.optString("error", ""),
            o.optBoolean("por_lado", false), o.optBoolean("por_tiempo", false),
        )
        e.takeIf { valido(it) }
    }.getOrNull()

    fun listaAJson(l: List<Ejercicio>): JSONArray = JSONArray().also { a -> l.forEach { a.put(aJson(it)) } }

    /** Lee una lista, ignorando lo que no vale. Máximo [tope] elementos. */
    fun listaDeJson(a: JSONArray?, prefijo: String, tope: Int = 5000): List<Ejercicio> =
        if (a == null) emptyList() else (0 until minOf(a.length(), tope)).mapNotNull { a.optJSONObject(it)?.let { o -> deJson(o, prefijo) } }

    /** Lo que se manda a la comunidad (sin id: lo pone el robot). */
    fun paraEnviar(e: Ejercicio): JSONObject = aJson(e).also { it.remove("id") }
}
