package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CocinadoTest {
    private fun g(nombre: String, kcal: Double) = Alimento(nombre = nombre, generico = true, kcal = kcal)
    private val base = listOf(
        g("Huevo de gallina fresco", 148.9), g("Huevo de gallina, frito", 184.6), g("Huevo de gallina, hervido, duro", 144.9),
        g("Huevo de gallina, pasado por agua", 143.6), g("Pollo empanado, frito", 226.8), g("Pollo, frito", 201.6),
        g("Pollo, pechuga, plancha", 145.0), g("Pollo, pechuga, con piel, crudo", 104.5), g("Pollo, entero, con piel, asado", 176.7),
    )

    @Test fun nombreDiceElCocinado() {
        assertEquals(Cocinado.PLANCHA, Cocinado.delNombre("Pollo, pechuga, plancha"))
        assertEquals(Cocinado.FRITO, Cocinado.delNombre("Pollo empanado, frito"))
        assertNull(Cocinado.delNombre("Huevo de gallina, pasado por agua"))
        assertNull(Cocinado.delNombre("Huevo de gallina fresco"))
    }

    @Test fun empanadoAPlanchaCambiaDeAlimento() {
        assertEquals("Pollo, pechuga, plancha", Cocinado.aplicar(base[4], Cocinado.PLANCHA, base).nombre)
    }

    @Test fun huevoFritoUsaElDeLaBase() {
        assertEquals("Huevo de gallina, frito", Cocinado.aplicar(base[0], Cocinado.FRITO, base).nombre)
        assertEquals("Huevo de gallina, hervido, duro", Cocinado.aplicar(base[0], Cocinado.HERVIDO, base).nombre)
    }

    @Test fun sinVersionSeSumaAceite() {
        val huevo = Cocinado.aplicar(base[0], Cocinado.PLANCHA, base)
        assertEquals("Huevo de gallina fresco", huevo.nombre)
        assertEquals(2.0, Cocinado.aceitePara(Cocinado.PLANCHA, huevo, 60.0), 0.001)
    }

    @Test fun yaCocinadoNoSumaAceite() {
        assertEquals(0.0, Cocinado.aceitePara(Cocinado.PLANCHA, base[6], 150.0), 0.001)
        assertEquals(Cocinado.PLANCHA, Cocinado.paraAlimento("Pollo, pechuga, plancha", Cocinado.TAL_CUAL))
    }

    @Test fun productoNoSeCambia() {
        val producto = Alimento(nombre = "Pechuga de pollo", marca = "Hacendado", kcal = 110.0)
        assertEquals(producto, Cocinado.aplicar(producto, Cocinado.PLANCHA, base))
        assertEquals(4.5, Cocinado.aceitePara(Cocinado.PLANCHA, producto, 150.0), 0.001)
    }
}
