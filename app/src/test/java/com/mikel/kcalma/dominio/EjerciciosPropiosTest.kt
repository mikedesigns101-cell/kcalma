package com.mikel.kcalma.dominio

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EjerciciosPropiosTest {
    private fun motivo(
        nombre: String = "Remo con toalla", prin: Set<Musculo> = setOf(Musculo.DORSAL), sec: Set<Musculo> = emptySet(),
        patron: Patron = Patron.REMO, pasos: List<String> = emptyList(), error: String = "",
    ) = EjerciciosPropios.motivo(nombre, prin, sec, patron, pasos, error)

    private fun ejemplo(id: String = "u_abc123") = EjerciciosPropios.crear(
        id, "  Remo con toalla ", Material.CUERPO, Patron.REMO, setOf(Musculo.DORSAL), setOf(Musculo.BICEPS, Musculo.DORSAL),
        listOf("Agarra la toalla", " ", "Tira hacia ti"), "Encoger los hombros.", porLado = true, porTiempo = false,
    )

    @Test fun uno_valido_no_tiene_motivo() = assertNull(motivo())

    @Test fun nombre_de_3_a_60() {
        assertNotNull(motivo(nombre = "ab"))
        assertNotNull(motivo(nombre = "  a  "))
        assertNull(motivo(nombre = "abc"))
        assertNull(motivo(nombre = "x".repeat(60)))
        assertNotNull(motivo(nombre = "x".repeat(61)))
    }

    @Test fun nombre_sin_enlaces_ni_simbolos() {
        assertNotNull(motivo(nombre = "Mira http://x.es"))
        assertNotNull(motivo(nombre = "Ve a www.x.es"))
        assertNotNull(motivo(nombre = "<b>Remo</b>"))
        assertNotNull(motivo(nombre = "Remo\nlargo"))
        assertNotNull(motivo(nombre = "12345"))
    }

    @Test fun hace_falta_un_musculo_principal() {
        assertNotNull(motivo(prin = emptySet()))
        assertNotNull(motivo(prin = emptySet(), sec = setOf(Musculo.PECHO)))
    }

    @Test fun maximos_de_pasos_y_error() {
        assertNull(motivo(pasos = listOf("a", "b", "c")))
        assertNotNull(motivo(pasos = listOf("a", "b", "c", "d")))
        assertNull(motivo(pasos = listOf("a", "", "")))
        assertNotNull(motivo(pasos = listOf("x".repeat(141))))
        assertNotNull(motivo(pasos = listOf("mira https://malo.es")))
        assertNotNull(motivo(error = "x".repeat(141)))
        assertNotNull(motivo(error = "<script>"))
    }

    @Test fun los_patrones_de_movilidad_no_valen() {
        assertNotNull(motivo(patron = Patron.GATO))
        assertTrue(EjerciciosPropios.PATRONES.none { it.first in EjerciciosPropios.PATRONES_MOVILIDAD })
        assertEquals(EjerciciosPropios.PATRONES.size, EjerciciosPropios.PATRONES.map { it.first }.toSet().size)
    }

    @Test fun el_patron_por_defecto_es_razonable() {
        assertEquals(Patron.PRESS_BANCA, EjerciciosPropios.patronPorDefecto(setOf(Musculo.PECHO), Material.CUERPO))
        assertEquals(Patron.CURL, EjerciciosPropios.patronPorDefecto(setOf(Musculo.BICEPS), Material.MANCUERNAS))
        assertEquals(Patron.SENTADILLA, EjerciciosPropios.patronPorDefecto(emptySet(), Material.CUERPO))
    }

    @Test fun crear_limpia_y_quita_secundarios_repetidos() {
        val e = ejemplo()
        assertEquals("Remo con toalla", e.nombre)
        assertEquals(setOf(Musculo.BICEPS), e.secundarios)
        assertEquals(listOf("Agarra la toalla" to "", "Tira hacia ti" to ""), e.pasos)
        assertEquals(0.0, e.salto, 0.0)
        assertTrue(e.propio && !e.deComunidad)
        assertTrue(EjerciciosPropios.valido(e))
    }

    @Test fun json_ida_y_vuelta() {
        val e = ejemplo()
        val texto = EjerciciosPropios.aJson(e).toString()
        assertEquals(e, EjerciciosPropios.deJson(JSONObject(texto), "u_"))
    }

    @Test fun la_lista_ignora_lo_que_no_vale() {
        val bueno = EjerciciosPropios.aJson(ejemplo("u_uno"))
        val sinMusculo = EjerciciosPropios.aJson(ejemplo("u_dos")).put("principales", JSONArray())
        val patronRaro = EjerciciosPropios.aJson(ejemplo("u_tres")).put("patron", "NOEXISTE")
        val prefijoMalo = EjerciciosPropios.aJson(ejemplo("x_cuatro"))
        val nombreCorto = EjerciciosPropios.aJson(ejemplo("u_cinco")).put("nombre", "ab")
        val a = JSONArray().put(bueno).put(sinMusculo).put(patronRaro).put(prefijoMalo).put(nombreCorto).put("basura")
        assertEquals(listOf("u_uno"), EjerciciosPropios.listaDeJson(a, "u_").map { it.id })
        assertEquals(emptyList<Ejercicio>(), EjerciciosPropios.listaDeJson(null, "u_"))
    }

    @Test fun un_id_de_comunidad_no_entra_como_propio_ni_al_reves() {
        val c = EjerciciosPropios.aJson(ejemplo("c_12"))
        assertNull(EjerciciosPropios.deJson(c, "u_"))
        assertEquals("c_12", EjerciciosPropios.deJson(c, "c_")?.id)
        assertTrue(EjerciciosPropios.deJson(c, "c_")!!.deComunidad)
    }

    @Test fun lo_que_se_envia_no_lleva_id() {
        val o = EjerciciosPropios.paraEnviar(ejemplo())
        assertFalse(o.has("id"))
        assertEquals("REMO", o.getString("patron"))
    }

    @Test fun ids_nuevos_no_chocan_con_el_catalogo() {
        val ids = (1..200).map { EjerciciosPropios.idNuevo() }
        assertEquals(200, ids.toSet().size)
        assertTrue(ids.all { it.startsWith("u_") })
        assertTrue(Ejercicios.todos.none { it.id.startsWith("u_") || it.id.startsWith("c_") })
    }

    @Test fun los_extra_se_resuelven_por_id_y_el_catalogo_no_se_pisa() {
        val v = Ejercicios.version
        val pisa = ejemplo("sentadilla")
        Ejercicios.ponerExtra(listOf(ejemplo("u_zzz"), pisa))
        try {
            assertEquals("Remo con toalla", Ejercicios.porId("u_zzz")?.nombre)
            assertEquals("Sentadilla", Ejercicios.porId("sentadilla")?.nombre)
            assertTrue(Ejercicios.todos.any { it.id == "u_zzz" })
            assertTrue(Ejercicios.version > v)
        } finally { Ejercicios.ponerExtra(emptyList()) }
        assertNull(Ejercicios.porId("u_zzz"))
    }

    @Test fun normalizar_ignora_tildes_mayusculas_y_signos() {
        assertEquals(EjerciciosPropios.normalizar("Sentadilla búlgara"), EjerciciosPropios.normalizar(" sentadilla  BULGARA!"))
    }

    @Test fun un_retenido_se_resuelve_por_id_pero_no_sale_en_la_lista() {
        Ejercicios.ponerExtra(emptyList(), listOf(ejemplo("c_7")))
        try {
            assertEquals("Remo con toalla", Ejercicios.porId("c_7")?.nombre)
            assertTrue(Ejercicios.todos.none { it.id == "c_7" })
        } finally { Ejercicios.ponerExtra(emptyList()) }
        assertNull(Ejercicios.porId("c_7"))
    }

    @Test fun los_materiales_del_formulario_siguen_la_seccion() {
        assertEquals(listOf(Material.KETTLEBELL, Material.CUERPO), EjerciciosPropios.materialesDe(Seccion.KETTLEBELL))
        assertTrue(Material.BARRA !in EjerciciosPropios.materialesDe(Seccion.CASA))
        assertEquals(Material.entries, EjerciciosPropios.materialesDe(Seccion.GIMNASIO))
        // Lo que se crea con esos materiales aparece en la propia sección
        Seccion.entries.forEach { s -> EjerciciosPropios.materialesDe(s).forEach { m -> assertTrue(m in Material.entries) } }
    }
}
