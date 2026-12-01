package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ComidasAmigoTest {
    private val arroz = Alimento(nombre = "Arroz blanco cocido", generico = true, kcal = 130.0)
    private fun e(f: String, c: ComidaDia, g: Double) = Entrada(0, f, c, arroz, g, Unidad.GRAMOS, g)

    @Test fun ultimosDiasOrdenYSuma() {
        val hoy = LocalDate.parse("2026-12-01")
        val entradas = mapOf(
            "2026-12-01" to listOf(e("2026-12-01", ComidaDia.CENA, 100.0), e("2026-12-01", ComidaDia.DESAYUNO, 200.0)),
            "2026-11-29" to listOf(e("2026-11-29", ComidaDia.COMIDA, 50.0)),
            "2026-11-20" to listOf(e("2026-11-20", ComidaDia.COMIDA, 50.0)),
        )
        val d = Competicion.ultimosDias(entradas, hoy)
        assertEquals(listOf("2026-12-01", "2026-11-29"), d.map { it.fecha })
        assertEquals(390, d[0].kcal)
        assertEquals(ComidaDia.DESAYUNO.ordinal, d[0].comidos.first().comida)
    }

    @Test fun limitaAlimentosPorDia() {
        val f = "2026-12-01"
        val d = Competicion.ultimosDias(mapOf(f to List(40) { e(f, ComidaDia.COMIDA, 10.0) }), LocalDate.parse(f))
        assertEquals(Competicion.MAX_COMIDOS_DIA, d[0].comidos.size)
    }
}
