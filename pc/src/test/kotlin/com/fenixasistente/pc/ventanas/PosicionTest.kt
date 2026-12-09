package com.fenixasistente.pc.ventanas

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Dimension
import java.awt.Point
import java.awt.Rectangle

class PosicionTest {
    private val pantalla = Rectangle(0, 0, 1280, 800)

    @Test fun globoEncimaDeLaBolitaAlineadoALaDerecha() {
        val p = posicionGlobo(Rectangle(1160, 680, 96, 96), Dimension(360, 480), pantalla)
        assertEquals(Point(1160 + 96 - 360, 680 - 480 - 8), p)
    }

    @Test fun bolitaArribaPoneElGloboDebajo() {
        val p = posicionGlobo(Rectangle(600, 20, 96, 96), Dimension(360, 480), pantalla)
        assertEquals(Point(600 + 96 - 360, 20 + 96 + 8), p)
    }

    @Test fun bolitaPegadaALaIzquierdaNoSacaElGloboDeLaPantalla() {
        val p = posicionGlobo(Rectangle(10, 680, 96, 96), Dimension(360, 480), pantalla)
        assertEquals(0, p.x)
    }
}

class AvisoVozTest {
    @org.junit.Test fun falloDeVozSeMuestraEntero() {
        org.junit.Assert.assertEquals(
            com.fenixasistente.pc.voz.MENSAJE_SIN_VOZ,
            avisoVoz("voz: ${com.fenixasistente.pc.voz.MENSAJE_SIN_VOZ}"),
        )
        org.junit.Assert.assertNull(avisoVoz("escuchando…"))
    }
}
