package com.fenixasistente.app.bolita

import com.fenixasistente.app.bolita.PaletaBolita.FUEGO
import com.fenixasistente.app.bolita.PaletaBolita.ZAFIRO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletaBolitaTest {
    @Test fun fuegoEsLibre() = assertFalse(FUEGO.deApoyo)
    @Test fun lasDemasSonDeApoyo() = assertTrue(PaletaBolita.entries.filter { it != FUEGO }.all { it.deApoyo })
    @Test fun apoyadorVeLaQueEligio() = assertEquals(ZAFIRO, paletaVisible(ZAFIRO, apoyador = true))
    @Test fun sinApoyoVuelveAFuego() = assertEquals(FUEGO, paletaVisible(ZAFIRO, apoyador = false))
    @Test fun fuegoSiempreVisible() = assertEquals(FUEGO, paletaVisible(FUEGO, apoyador = false))
    @Test fun nombreDesconocidoEsFuego() {
        assertEquals(FUEGO, paletaPorNombre(null))
        assertEquals(FUEGO, paletaPorNombre("ARCOIRIS"))
        assertEquals(ZAFIRO, paletaPorNombre("ZAFIRO"))
    }
    @Test fun fuegoEsNaranja() {
        val h = FUEGO.halo
        assertTrue("el halo de Fuego tiene más rojo que azul", h.red > h.blue)
    }
}
