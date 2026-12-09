package com.fenixasistente.app.activacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class PuertaSonidoTest {
    private var fase = 0
    /** Un trozo de 30 ms (480 muestras a 16 kHz) de un seno de 440 Hz con la amplitud dada. */
    private fun trozo(amplitud: Int) = ShortArray(480) { (amplitud * sin(2 * PI * 440 * (fase + it) / 16000.0)).toInt().toShort() }
        .also { fase += 480 }
    /** Pasa [segundos] de audio y devuelve cuántos trozos salieron hacia el detector. */
    private fun PuertaSonido.pasar(amplitud: Int, segundos: Double): Int =
        (0 until (segundos * 1000 / 30).toInt()).sumOf { procesar(trozo(amplitud)).size }

    @Test
    fun silencioNoAbre() {
        val p = PuertaSonido()
        assertEquals(0, p.pasar(30, 2.0))
        assertFalse(p.abierta)
    }

    @Test
    fun vozAbreYDevuelveElPrevio() {
        val p = PuertaSonido()
        p.pasar(30, 1.0)
        val salida = p.procesar(trozo(8000))
        assertTrue(p.abierta)
        assertEquals(1 + 300 / 30, salida.size)   // los 300 ms anteriores + el trozo actual
    }

    @Test
    fun abiertaDejaPasarCadaTrozo() {
        val p = PuertaSonido()
        p.pasar(30, 1.0)
        p.procesar(trozo(8000))
        assertEquals(1, p.procesar(trozo(8000)).size)
    }

    @Test
    fun cierraTrasLaCola() {
        val p = PuertaSonido()
        p.pasar(30, 1.0)
        p.pasar(8000, 0.5)
        p.pasar(30, 1.6)
        assertFalse(p.abierta)
    }

    @Test
    fun siguePasandoDuranteLaCola() {
        val p = PuertaSonido()
        p.pasar(30, 1.0)
        p.pasar(8000, 0.3)
        assertTrue(p.pasar(30, 1.0) > 0)   // el final de la frase llega al detector aunque baje la voz
        assertTrue(p.abierta)
    }

    @Test
    fun ruidoConstanteTerminaCerrando() {
        val p = PuertaSonido()
        p.pasar(30, 2.0)
        p.pasar(3000, 60.0)
        assertFalse(p.abierta)
    }

    @Test
    fun silencioDigitalNoRompe() {
        val p = PuertaSonido()
        assertEquals(0, p.procesar(ShortArray(480)).size)
    }

    /** En el PC, con el atajo, se puede hablar desde el primer trozo: un ruido de fondo inicial fijo lo permite. */
    @Test
    fun ruidoInicialPermiteVozInmediata() {
        val p = PuertaSonido(ruidoInicialDb = -60f)
        p.procesar(trozo(8000))
        assertTrue(p.abierta)
    }

    @Test
    fun sinRuidoInicialElPrimerTrozoEsElFondo() {
        val p = PuertaSonido()
        p.procesar(trozo(8000))
        assertFalse(p.abierta)
    }
}
