package com.mikel.kcalma.dominio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class RecorridoTest {
    // 1 grado de latitud ≈ 111.195 m con el radio medio de la Tierra
    private val gradoM = 111_194.9

    /** Puntos hacia el norte cada [paso] metros y [dt] segundos. */
    private fun recta(n: Int, paso: Double, dt: Long, segmento: Int = 0, desde: Int = 0, alt: (Int) -> Double? = { null }) =
        (0 until n).map { i -> PuntoGps((desde + i) * dt * 1000, 40.0 + (desde + i) * paso / gradoM, -3.7, alt(i), 5f, segmento) }

    @Test
    fun haversineDaLaDistanciaReal() {
        assertEquals(gradoM, Recorridos.metros(40.0, -3.7, 41.0, -3.7), 1.0)
        // Madrid (Sol) - Barcelona (pl. Catalunya): unos 505 km
        assertEquals(505_000.0, Recorridos.metros(40.4169, -3.7035, 41.3870, 2.1701), 5_000.0)
    }

    @Test
    fun laDistanciaNoUneLosSegmentosDeUnaPausa() {
        val a = recta(11, 10.0, 5)                                  // 100 m
        val b = recta(11, 10.0, 5, segmento = 1, desde = 50)        // 100 m, empieza 400 m más allá
        assertEquals(200.0, Recorridos.distancia(a + b), 0.5)
    }

    @Test
    fun filtraPuntosMalos() {
        val ultimo = PuntoGps(0, 40.0, -3.7, null, 5f)
        fun a(metros: Double, seg: Long, prec: Float = 5f) = PuntoGps(seg * 1000, 40.0 + metros / gradoM, -3.7, null, prec)
        assertTrue(Recorridos.aceptar(a(10.0, 5), ultimo, TipoRecorrido.CAMINAR))
        assertFalse("precisión peor de 25 m", Recorridos.aceptar(a(10.0, 5, 30f), ultimo, TipoRecorrido.CAMINAR))
        assertFalse("quieto", Recorridos.aceptar(a(1.0, 5), ultimo, TipoRecorrido.CAMINAR))
        // 100 m en 5 s = 72 km/h: imposible caminando o corriendo, posible no en bici (25 m/s = 90 km/h sí)
        assertFalse(Recorridos.aceptar(a(100.0, 5), ultimo, TipoRecorrido.CAMINAR))
        assertFalse(Recorridos.aceptar(a(100.0, 5), ultimo, TipoRecorrido.CORRER))
        assertTrue(Recorridos.aceptar(a(100.0, 5), ultimo, TipoRecorrido.BICI))
        assertFalse(Recorridos.aceptar(a(200.0, 5), ultimo, TipoRecorrido.BICI))
        // El primero de un segmento nuevo vale aunque esté lejos
        assertTrue(Recorridos.aceptar(a(500.0, 5).copy(segmento = 1), ultimo, TipoRecorrido.CAMINAR))
        assertTrue(Recorridos.aceptar(a(0.0, 0), null, TipoRecorrido.CAMINAR))
    }

    @Test
    fun desnivelSinRuido() {
        // Llano con ruido de ±2 m: no suma
        val llano = (0 until 60).map { 100.0 + if (it % 2 == 0) 2.0 else -2.0 }
        assertEquals(0.0, Recorridos.desnivel(llano), 0.01)
        // Subida de 40 m con ruido y bajada: cuenta unos 40
        val subida = (0..40).map { 100.0 + it + if (it % 2 == 0) 1.5 else -1.5 } + (40 downTo 0).map { 100.0 + it }
        assertEquals(40.0, Recorridos.desnivel(subida), 4.0)
        assertEquals(0.0, Recorridos.desnivel(emptyList<Double>()), 0.0)
    }

    @Test
    fun ritmoYVelocidad() {
        // 4,86 km en 52:30 → 10:48 /km
        assertEquals(648L, Recorridos.ritmo(4860.0, 52 * 60 + 30L))
        assertEquals("10:48", Recorridos.ritmoTexto(Recorridos.ritmo(4860.0, 3150)))
        assertNull(Recorridos.ritmo(5.0, 60))
        assertEquals("–:––", Recorridos.ritmoTexto(null))
        assertEquals(18.0, Recorridos.kmh(5000.0, 1000), 0.001)
        assertEquals("10:48" to "min/km", Recorridos.marcha(TipoRecorrido.CAMINAR, 4860.0, 3150))
        assertEquals("18,0" to "km/h", Recorridos.marcha(TipoRecorrido.BICI, 5000.0, 1000))
    }

    @Test
    fun textos() {
        assertEquals("4,86", Recorridos.km(4860.0))
        assertEquals("0,00", Recorridos.km(0.0))
        assertEquals("52:30", Recorridos.tiempo(3150))
        assertEquals("1:02:05", Recorridos.tiempo(3725))
        assertEquals("0:09", Recorridos.tiempo(9))
    }

    @Test
    fun tramosPorKm() {
        // 2.500 m a 10 m cada 6 s: cada km 600 s y un último tramo de 500 m en 300 s
        val t = Recorridos.tramos(recta(251, 10.0, 6))
        assertEquals(3, t.size)
        assertEquals(600L, t[0].segundos)
        assertEquals(600L, t[1].segundos)
        assertEquals(500.0, t[2].metros, 1.0)
        assertEquals(300L, t[2].segundos)
        // La pausa entre segmentos no cuenta como tiempo del km
        val conPausa = recta(51, 10.0, 6) + recta(51, 10.0, 6, segmento = 1, desde = 1000)
        val tp = Recorridos.tramos(conPausa)
        assertEquals(1, tp.size)
        assertEquals(600L, tp[0].segundos)
        // Menos de 50 m: sin tramos
        assertTrue(Recorridos.tramos(recta(3, 10.0, 6)).isEmpty())
    }

    @Test
    fun metSegunVelocidad() {
        assertEquals(3.5, Recorridos.met(TipoRecorrido.CAMINAR, 4.8), 0.001)
        assertEquals(3.9, Recorridos.met(TipoRecorrido.CAMINAR, 5.2), 0.001)   // entre 3,5 y 4,3
        assertEquals(2.0, Recorridos.met(TipoRecorrido.CAMINAR, 1.0), 0.001)   // por debajo de la tabla
        assertEquals(9.8, Recorridos.met(TipoRecorrido.CORRER, 9.7), 0.001)
        assertEquals(19.0, Recorridos.met(TipoRecorrido.CORRER, 25.0), 0.001)  // por encima de la tabla
        assertEquals(8.0, Recorridos.met(TipoRecorrido.BICI, 20.5), 0.001)
    }

    @Test
    fun kcalConPesoYDesnivel() {
        // Caminata de la maqueta: 4,86 km, 52:30, +38 m, 80 kg
        val llano = Recorridos.kcal(TipoRecorrido.CAMINAR, 4860.0, 3150, 0.0, 80.0)
        val conCuesta = Recorridos.kcal(TipoRecorrido.CAMINAR, 4860.0, 3150, 38.0, 80.0)
        // 5,55 km/h → (MET 4,26 − 1 en reposo) · 80 kg · 0,875 h = 228
        assertEquals(228, llano)
        // + 1,8 ml/kg/m · 38 m · 80 kg · 5 kcal/l = 27
        assertEquals(llano + 27, conCuesta)
        // Proporcional al peso
        assertEquals(llano / 2.0, Recorridos.kcal(TipoRecorrido.CAMINAR, 4860.0, 3150, 0.0, 40.0).toDouble(), 1.0)
        // Correr 5 km en 30 min (10 km/h): (MET 9,99 − 1) · 80 · 0,5 = 360
        assertEquals(360, Recorridos.kcal(TipoRecorrido.CORRER, 5000.0, 1800, 0.0, 80.0))
        assertEquals(0, Recorridos.kcal(TipoRecorrido.BICI, 0.0, 0, 0.0, 80.0))
        // Bici: 100 m de subida con 80 kg ≈ 75 kcal extra
        assertEquals(75.0, Recorridos.kcalSubida(TipoRecorrido.BICI, 100.0, 80.0), 1.0)
    }

    @Test
    fun esfuerzoYSuNombre() {
        val kcal = Recorridos.kcal(TipoRecorrido.CAMINAR, 4860.0, 3150, 38.0, 80.0)
        assertEquals(5, Recorridos.esfuerzo(kcal, 3150, 80.0))
        assertEquals("Moderado", Recorridos.nombreEsfuerzo(5))
        // Correr una hora a 10 km/h: intenso
        val hora = Recorridos.kcal(TipoRecorrido.CORRER, 10_000.0, 3600, 0.0, 80.0)
        assertEquals(8, Recorridos.esfuerzo(hora, 3600, 80.0))
        assertEquals("Intenso", Recorridos.nombreEsfuerzo(8))
        // Paseo corto: suave
        val paseo = Recorridos.kcal(TipoRecorrido.CAMINAR, 1000.0, 900, 0.0, 80.0)
        assertTrue(Recorridos.esfuerzo(paseo, 900, 80.0) <= 3)
        assertEquals("Suave", Recorridos.nombreEsfuerzo(2))
        // Nunca fuera de 1-10
        assertEquals(1, Recorridos.esfuerzo(0, 0, 80.0))
        assertEquals(10, Recorridos.esfuerzo(5000, 4 * 3600, 70.0))
    }

    private fun rec(tipo: TipoRecorrido, metros: Double, segundos: Long, kcal: Int, inicio: Long = 0, fin: Long? = 1) =
        Recorrido(1, tipo, inicio, fin, segundos, metros, 0.0, kcal, 5)

    @Test
    fun pasosDeLaActividadNoCuentanDosVeces() {
        val p = Perfil(pesoKg = 80.0, alturaCm = 175, pasos = Pasos.DE_5_A_8K) // el plan ya da por hechos 6.500
        // Caminar 4,86 km con 175 cm: zancada 0,73 m → unos 6.692 pasos
        assertEquals(6692L, Recorridos.pasosEstimados(TipoRecorrido.CAMINAR, 4860.0, 175))
        assertEquals(0L, Recorridos.pasosEstimados(TipoRecorrido.BICI, 20_000.0, 175))
        val caminata = rec(TipoRecorrido.CAMINAR, 4860.0, 3150, 265)
        // 14.000 pasos en el día: sin la caminata serían 7.308 → 808 de más → 32 kcal → la mitad, 20
        assertEquals(20 + 265, Recorridos.ejercicioDelDia(p, 14_000, listOf(caminata)))
        // Sin la resta habría sumado por pasos 150 (no se cuenta doble)
        assertEquals(150, Actividad.suma(p, 14_000))
        // Sin pasos del móvil: solo la actividad
        assertEquals(265, Recorridos.ejercicioDelDia(p, null, listOf(caminata)))
        // Sin actividades: igual que antes
        assertEquals(Actividad.suma(p, 10_000), Recorridos.ejercicioDelDia(p, 10_000, emptyList()))
        // Pasos que no llegan a lo de la caminata: nunca negativo
        assertEquals(265, Recorridos.ejercicioDelDia(p, 2_000, listOf(caminata)))
    }

    @Test
    fun entrenosParaAmigos() {
        val zona = ZoneOffset.UTC
        val dia = LocalDate.of(2026, 12, 2).atStartOfDay(zona).toInstant().toEpochMilli()
        val lista = listOf(
            rec(TipoRecorrido.CORRER, 5000.0, 20 * 60L, 300, dia),          // cuenta
            rec(TipoRecorrido.BICI, 8000.0, 19 * 60L, 200, dia),            // menos de 20 min
            rec(TipoRecorrido.CAMINAR, 6000.0, 70 * 60L, 300, dia),         // caminar no cuenta
            rec(TipoRecorrido.BICI, 15000.0, 45 * 60L, 500, dia + 86_400_000L),
            rec(TipoRecorrido.CORRER, 5000.0, 40 * 60L, 300, dia, fin = null), // en curso
        )
        assertEquals(listOf(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3)), Recorridos.fechasEntreno(lista, zona))
        assertEquals(LocalDate.of(2026, 12, 2), Recorridos.fecha(dia, ZoneId.of("UTC")))
    }

    @Test
    fun tiempoEnMovimientoConPausa() {
        val r = Recorrido(1, TipoRecorrido.CORRER, 0, null, 600, 0.0, 0.0, 0, 0, reanudado = 1_000_000)
        assertEquals(660L, r.segundosA(1_060_000))
        val pausado = r.copy(reanudado = null)
        assertTrue(pausado.enPausa)
        assertEquals(600L, pausado.segundosA(9_999_999))
    }
}
