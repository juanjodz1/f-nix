package com.fenixasistente.pc.pantalla

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

private fun png(ancho: Int, alto: Int): ByteArray =
    ByteArrayOutputStream().also { ImageIO.write(BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

private fun medidas(png: ByteArray) = ImageIO.read(png.inputStream()).let { it.width to it.height }

class ImagenTest {
    @Test fun achicaPanoramica() {
        assertEquals(1280 to 360, medidas(achicar(png(3840, 1080))))
    }

    @Test fun achicaAlta() {
        assertEquals(640 to 1280, medidas(achicar(png(1080, 2160))))
    }

    @Test fun noAgrandaLaPequena() {
        val original = png(800, 600)
        assertSame(original, achicar(original))
    }
}

class EsconderTest {
    @Test fun escondeDuranteYMuestraDespues() = kotlinx.coroutines.runBlocking {
        val oculto = kotlinx.coroutines.flow.MutableStateFlow(false)
        var durante = false
        val r = esconderMientras(oculto, esperaMs = 10) { durante = oculto.value; ResultadoCaptura.Negada }
        assertEquals(true, durante)
        assertEquals(false, oculto.value)
        assertEquals(ResultadoCaptura.Negada, r)
    }

    @Test fun muestraAunqueFalle() = kotlinx.coroutines.runBlocking {
        val oculto = kotlinx.coroutines.flow.MutableStateFlow(false)
        runCatching { esconderMientras(oculto, esperaMs = 10) { error("uy") } }
        assertEquals(false, oculto.value)
    }
}
