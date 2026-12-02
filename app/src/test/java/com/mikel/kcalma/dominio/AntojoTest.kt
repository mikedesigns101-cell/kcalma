package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntojoTest {
    @Test
    fun dulceBastanteConHolguraSonDosOnzas() {
        val r = Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.BASTANTE, 640)
        assertEquals(2, r.unidades)
        assertEquals(20.0, r.gramos, 0.01)
        assertEquals(110, r.kcal)
        assertTrue(r.cabe)
    }

    @Test
    fun laRacionSeRecortaALoQueQueda() {
        // Mucho pide 3 onzas (165 kcal), pero solo quedan 120: caben 2
        val r = Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.MUCHO, 120)
        assertEquals(2, r.unidades)
        assertTrue(r.cabe)
    }

    @Test
    fun siNoCabeElChocolateSeProponeLoMasLigero() {
        // Quedan 40 kcal: la onza (55) no cabe, 100 g de fresas (33) sí
        val r = Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.POCO, 40)
        assertEquals("Fresas", r.opcion.nombre)
        assertTrue(r.cabe)
    }

    @Test
    fun siNoQuedaNadaSeDiceConHonestidad() {
        val r = Antojo.racion(TipoAntojo.SALADO, IntensidadAntojo.MUCHO, 0)
        assertFalse(r.cabe)
        assertEquals(1, r.unidades)
        assertEquals(56, r.kcal) // 15 g de palomitas: la más ligera
        assertEquals(56, r.kcalPasadas)
        assertTrue(Antojo.textoRacion(r, 0).contains("ya has llegado"))
        val negativo = Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.POCO, -200)
        assertEquals(negativo.kcal, negativo.kcalPasadas)
    }

    @Test
    fun usaLasKcalDelCatalogoSoloSiSeParecen() {
        // Chocolate al 600 kcal/100 g: la onza pasa a 60 kcal
        assertEquals(60, Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.POCO, 500, mapOf("chocolate negro" to 600.0)).kcal)
        // 120 kcal/100 g no es chocolate negro: se ignora
        assertEquals(55, Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.POCO, 500, mapOf("chocolate negro" to 120.0)).kcal)
    }

    @Test
    fun textoCuandoCabeNombraLasKcalQueQuedan() {
        val r = Antojo.racion(TipoAntojo.DULCE, IntensidadAntojo.BASTANTE, 640)
        val t = Antojo.textoRacion(r, 640)
        assertTrue(t.contains("640 kcal"))
        assertTrue(t.contains("2 onzas de chocolate negro"))
    }

    @Test
    fun accionesFijasSonCuatroYDeNocheIncluyenElSueno() {
        for (tipo in TipoAntojo.entries) for (i in IntensidadAntojo.entries) {
            assertEquals(4, Antojo.acciones(tipo, i, 16).size)
            assertTrue(Antojo.acciones(tipo, i, 16).none { it.titulo.contains("dormido") })
            assertTrue(Antojo.acciones(tipo, i, 23).last().titulo.contains("dormido"))
        }
        assertTrue(Antojo.acciones(TipoAntojo.DULCE, IntensidadAntojo.MUCHO, 12).first().texto.contains("15 minutos"))
        assertFalse(Antojo.acciones(TipoAntojo.DULCE, IntensidadAntojo.POCO, 12).first().texto.contains("15 minutos"))
    }

    @Test
    fun validarDescartaLoVacioYExigeTres() {
        val ok = List(5) { Antojo.Accion("Acción $it", "Texto $it") }
        assertEquals(4, Antojo.validar(ok)?.size)
        assertNull(Antojo.validar(listOf(ok[0], ok[1], Antojo.Accion("", "x"))))
        assertNotNull(Antojo.validar(ok.take(3)))
    }
}
