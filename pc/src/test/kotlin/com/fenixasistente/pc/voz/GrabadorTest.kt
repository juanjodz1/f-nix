package com.fenixasistente.pc.voz

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrabadorTest {
    private fun segundos(g: Grabacion) = (g as Grabacion.Frase).muestras.size / 16_000.0

    @Test fun soloSilencioEsSilencio() = runBlocking {
        assertEquals(Grabacion.Silencio, grabarFrase(FuenteFalsa(silencio(2.0), alFinal = 0), maxSilencioMs = 1000))
    }

    @Test fun vozEntreSilenciosEsFrase() = runBlocking {
        val g = grabarFrase(FuenteFalsa(silencio(0.5) + seno(1.0) + silencio(2.0)), maxSilencioMs = 3000)
        val s = segundos(g)
        assertTrue("duró $s s", s in 1.0..2.5)
    }

    @Test fun hablarDesdeElPrimerTrozo() = runBlocking {
        val g = grabarFrase(FuenteFalsa(seno(1.0) + silencio(2.0)), maxSilencioMs = 3000)
        assertTrue(g is Grabacion.Frase)
    }

    @Test fun cortaEnElMaximo() = runBlocking {
        val g = grabarFrase(FuenteFalsa(ShortArray(0), senoSinFin = true), maxSilencioMs = 3000, maxMs = 3000)
        assertTrue("duró ${segundos(g)} s", segundos(g) <= 3.1)
    }

    @Test fun microfonoCaidoEsFallo() = runBlocking {
        assertEquals(Grabacion.Fallo, grabarFrase(FuenteFalsa(ShortArray(0)), maxSilencioMs = 3000))
    }
}
