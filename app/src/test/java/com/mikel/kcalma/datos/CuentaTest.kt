package com.mikel.kcalma.datos

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CuentaTest {
    private val zona = ZoneId.of("Europe/Madrid")
    private fun ms(f: LocalDateTime) = f.atZone(zona).toInstant().toEpochMilli()

    private fun copia2() = CopiaFormato.armar(
        "0.12.0", 1000L,
        JSONObject().put("peso", JSONObject().put("t", "double").put("v", 80.5)),
        JSONObject().put("entradas", JSONArray().put(JSONObject().put("id", 1).put("fecha", "2026-12-01"))),
        JSONObject().put("rutinas", JSONArray()),
        JSONObject().put("actividades", JSONArray().put(JSONObject().put("id", 7).put("metros", 5000.5))).put("puntos", JSONArray()),
        JSONObject().put("nivel", 3).put("dias", "2026-12-01"),
        JSONObject().put("codigo", "ABCD").put("apodo", "Mikel").put("miembro", "a1b2c3d4").put("detalle", true).put("comidas", false),
    )

    @Test fun `la copia de formato 2 vuelve igual y lleva todo`() {
        val o = CopiaFormato.leer(copia2().toString())!!
        assertEquals(2, CopiaFormato.formato(o))
        assertEquals("a1b2c3d4", o.getJSONObject("amigos").getString("miembro"))
        assertEquals(7L, o.getJSONObject("actividades").getJSONArray("actividades").getJSONObject(0).getLong("id"))
        assertEquals(3, o.getJSONObject("movilidad").getInt("nivel"))
        assertEquals(80.5, o.getJSONObject("perfil").getJSONObject("peso").getDouble("v"), 0.0)
        assertEquals(copia2().toString(), o.toString())
    }

    @Test fun `nunca lleva la clave de Gemini ni fotos`() {
        val t = copia2().toString().lowercase()
        assertFalse("gemini" in t)
        assertFalse("foto" in t)
    }

    @Test fun `una copia de formato 1 sigue entrando`() {
        val v1 = JSONObject().put("app", "kcalma").put("formato", 1).put("perfil", JSONObject()).put("diario", JSONObject())
        val o = CopiaFormato.leer(v1.toString())
        assertNotNull(o)
        assertEquals(1, CopiaFormato.formato(o!!))
        assertNull(o.optJSONObject("actividades"))
        assertNull(o.optJSONObject("amigos"))
        // Sin campo formato, también es la 1
        assertEquals(1, CopiaFormato.formato(JSONObject().put("app", "kcalma")))
    }

    @Test fun `lo que no es una copia se rechaza`() {
        assertNull(CopiaFormato.leer("esto no es json"))
        assertNull(CopiaFormato.leer("""{"app":"otra","perfil":{},"diario":{}}"""))
        assertNull(CopiaFormato.leer("""{"app":"kcalma"}"""))
    }

    @Test fun `copia como mucho cada 30 minutos`() {
        assertTrue(Cuenta.toca(10_000_000L, 0L))
        assertFalse(Cuenta.toca(10_000_000L, 10_000_000L - 29 * 60_000L))
        assertTrue(Cuenta.toca(10_000_000L, 10_000_000L - 30 * 60_000L))
    }

    @Test fun `nombre del archivo sin tildes ni simbolos`() {
        assertEquals("kcalma-cuenta-mikel.json", Cuenta.nombreArchivo("Mikel"))
        assertEquals("kcalma-cuenta-jose-maria.json", Cuenta.nombreArchivo("  José María!  "))
        assertEquals("kcalma-cuenta-mi.json", Cuenta.nombreArchivo("???"))
    }

    @Test fun `texto de la ultima copia`() {
        val ahora = ms(LocalDateTime.of(2026, 12, 14, 20, 0))
        assertEquals("sin copia aún", Cuenta.textoUltima(ahora, 0L, zona))
        assertEquals("hoy 18:40", Cuenta.textoUltima(ahora, ms(LocalDateTime.of(2026, 12, 14, 18, 40)), zona))
        assertEquals("ayer 09:12", Cuenta.textoUltima(ahora, ms(LocalDateTime.of(2026, 12, 13, 9, 12)), zona))
        assertEquals("1/12 07:05", Cuenta.textoUltima(ahora, ms(LocalDateTime.of(2026, 12, 1, 7, 5)), zona))
    }
}
