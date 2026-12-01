package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrecisionTest {
    private val platano = Alimento(nombre = "Plátano", generico = true, racionG = 120.0, kcal = 90.0)
    private val yogur = Alimento(nombre = "Yogur Danone", codigoBarras = "8410000123456", kcal = 60.0)
    private fun propuesta(a: Alimento, g: Double = 100.0, mostrados: Double = g) =
        PropuestaIA("platano", "Plátano", g, Precision.clave(a), mostrados, 90.0)

    @Test fun sinCambiosNoHayCorreccion() {
        assertTrue(Precision.cambios(listOf(ItemFinal(propuesta(platano), platano, 100.0), ItemFinal(propuesta(platano), platano, 103.0))).isEmpty())
    }

    @Test fun cambiarDeAlimentoOGramosGeneraCorreccion() {
        val c = Precision.cambios(listOf(ItemFinal(propuesta(platano), yogur, 100.0), ItemFinal(propuesta(platano), platano, 150.0)))
        assertEquals(2, c.size)
        assertEquals("8410000123456", c[0].codigoFinal)
        assertFalse(c[0].generico)
        assertEquals(100.0, c[0].gramosIA, 0.0)
        assertNull(c[1].codigoFinal)
        assertEquals(150.0, c[1].gramosFinales, 0.0)
    }

    @Test fun losGramosSeComparanConLoQueSeEnseño() {
        // La IA dijo 100 g, la app enseñó 130 (factor) y el usuario lo dejó en 130: no ha corregido nada
        assertTrue(Precision.cambios(listOf(ItemFinal(propuesta(platano, 100.0, 130.0), platano, 130.0))).isEmpty())
        // Se manda la estimación cruda de la IA, no la que se enseñó
        assertEquals(100.0, Precision.cambios(listOf(ItemFinal(propuesta(platano, 100.0, 130.0), platano, 200.0))).single().gramosIA, 0.0)
    }

    @Test fun losItemsSinPropuestaOSinGramosNoCuentan() {
        assertTrue(Precision.cambios(listOf(ItemFinal(null, yogur, 100.0), ItemFinal(propuesta(platano), yogur, 0.0))).isEmpty())
    }

    @Test fun correccionGlobalSoloConTresMoviles() {
        val m = mapOf("platano" to CorreccionGlobal("platano", "Plátano", null, true, 2, 1.2))
        assertNull(Precision.elegirCorreccion(m, "Plátano"))
        val m3 = mapOf("platano" to CorreccionGlobal("platano", "Plátano", null, true, 3, 1.2))
        assertEquals("Plátano", Precision.elegirCorreccion(m3, " PLÁTANO ")?.nombre)
        assertNull(Precision.elegirCorreccion(m3, "manzana"))
    }

    @Test fun factorAcotado() {
        assertEquals(1.6, Precision.factorSeguro(5.0)!!, 0.0)
        assertEquals(0.6, Precision.factorSeguro(0.1)!!, 0.0)
        assertEquals(1.25, Precision.factorSeguro(1.25)!!, 0.0)
        assertNull(Precision.factorSeguro(1.01))
        assertNull(Precision.factorSeguro(null))
        assertNull(Precision.factorSeguro(Double.NaN))
    }

    @Test fun gramosConFactor() {
        assertEquals(130.0, Precision.gramosEstimados(null, null, 100.0, 1.3), 0.001)
        assertEquals(160.0, Precision.gramosEstimados(null, null, 100.0, 3.0), 0.001)
        assertEquals(100.0, Precision.gramosEstimados(null, null, 100.0, null), 0.001)
    }

    @Test fun unidadesPorRacion() {
        // 2 huevos de 55 g mandan sobre los 80 g que dio la IA
        assertEquals(110.0, Precision.gramosEstimados(2.0, 55.0, 80.0, null), 0.001)
        // Sin ración válida, o con una ración absurda (1-4 g), valen los gramos de la IA
        assertEquals(80.0, Precision.gramosEstimados(2.0, null, 80.0, null), 0.001)
        assertEquals(80.0, Precision.gramosEstimados(2.0, 3.0, 80.0, null), 0.001)
        // Una ración que se aleja mucho de lo que estimó la IA no se fía
        assertEquals(100.0, Precision.gramosEstimados(1.0, 500.0, 100.0, null), 0.001)
        // Las unidades mandan sobre el factor
        assertEquals(120.0, Precision.gramosEstimados(1.0, 120.0, 100.0, 1.5), 0.001)
    }

    @Test fun avisoRevisa() {
        assertTrue(Precision.revisar(380.0, 60.0, 200.0, false))
        assertTrue(Precision.revisar(30.0, 250.0, 100.0, false))
        assertFalse(Precision.revisar(110.0, 90.0, 200.0, false))
        assertFalse(Precision.revisar(380.0, 60.0, 200.0, true))
        assertTrue(Precision.revisar(100.0, 100.0, 1600.0, false))
        assertFalse(Precision.revisar(100.0, 0.0, 200.0, false))
    }
}
