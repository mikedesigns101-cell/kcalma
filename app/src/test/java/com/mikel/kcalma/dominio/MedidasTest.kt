package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class MedidasTest {
    private fun m(f: String, vararg v: Pair<Zona, Double>) = Medida(0, f, v.toMap())
    private val lista = listOf(
        m("2026-11-01", Zona.CINTURA to 87.0, Zona.BRAZO to 34.0),
        m("2026-12-01", Zona.CINTURA to 84.0, Zona.BRAZO to 34.0, Zona.CADERA to 98.0),
        m("2026-10-01", Zona.CINTURA to 88.0),
    )

    @Test fun cambioDesdeLaPrimera() {
        assertEquals(-4.0, Medidas.cambio(lista, Zona.CINTURA)!!, 1e-9)
        assertEquals(0.0, Medidas.cambio(lista, Zona.BRAZO)!!, 1e-9)
        assertNull(Medidas.cambio(lista, Zona.CADERA)) // solo una medida
        assertNull(Medidas.cambio(lista, Zona.MUSLO))
        assertEquals(84.0, Medidas.ultima(lista, Zona.CINTURA)!!, 1e-9)
    }

    @Test fun serieOrdenadaPorFecha() {
        assertEquals(listOf(88.0, 87.0, 84.0), Medidas.serie(lista, Zona.CINTURA).map { it.second })
    }

    @Test fun textoDelCambio() {
        assertEquals("−3 cm", Medidas.textoCambio(-3.0))
        assertEquals("+1,5 cm", Medidas.textoCambio(1.5))
        assertEquals("=", Medidas.textoCambio(0.0))
        assertEquals("=", Medidas.textoCambio(0.04))
    }

    @Test fun parsearAcotaValores() {
        assertEquals(84.5, Medidas.parsear("84,5")!!, 1e-9)
        assertNull(Medidas.parsear("5"))
        assertNull(Medidas.parsear("abc"))
        assertNull(Medidas.parsear("400"))
    }

    @Test fun fusionarConservaLoNoMedido() {
        val r = Medidas.fusionar(mapOf(Zona.CINTURA to 85.0, Zona.BRAZO to 34.0), mapOf(Zona.CINTURA to 84.0))
        assertEquals(84.0, r[Zona.CINTURA]!!, 1e-9)
        assertEquals(34.0, r[Zona.BRAZO]!!, 1e-9)
    }

    @Test fun escalaYMuestreoDeFotos() {
        assertEquals(0.4f, Medidas.escalaFoto(4000, 3000), 1e-6f)
        assertEquals(1f, Medidas.escalaFoto(1200, 900), 1e-6f)
        assertEquals(2, Medidas.muestreo(4000, 3000))
        assertEquals(1, Medidas.muestreo(2000, 1500))
    }

    @Test fun seleccionDeDosFotos() {
        assertEquals(listOf(1L), Medidas.alternar(emptyList(), 1))
        assertEquals(listOf(1L, 2L), Medidas.alternar(listOf(1L), 2))
        assertEquals(listOf(2L, 3L), Medidas.alternar(listOf(1L, 2L), 3))
        assertEquals(listOf(2L), Medidas.alternar(listOf(1L, 2L), 1))
    }

    @Test fun avisoMensualElDiaUno() {
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), Medidas.proximoAvisoMensual(LocalDateTime.of(2026, 11, 20, 12, 0), 9, 0))
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), Medidas.proximoAvisoMensual(LocalDateTime.of(2026, 12, 1, 9, 5), 9, 0))
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), Medidas.proximoAvisoMensual(LocalDateTime.of(2026, 12, 1, 8, 0), 9, 0))
    }
}
