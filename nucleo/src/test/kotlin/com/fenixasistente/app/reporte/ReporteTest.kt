package com.fenixasistente.app.reporte

import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReporteTest {
    private fun parametro(url: String, nombre: String): String =
        url.substringAfter("?").split("&").first { it.startsWith("$nombre=") }
            .substringAfter("=").let { URLDecoder.decode(it, "UTF-8") }

    @Test
    fun `la url abre un issue nuevo en el repo publico`() {
        val url = urlReporte("hola", MotivoReporte.OFENSIVA, "1.0.0")
        assertTrue(url.startsWith("https://github.com/juanjodz1/fenix-web/issues/new?"))
    }

    @Test
    fun `el titulo lleva el motivo y el cuerpo la respuesta, el motivo y la version`() {
        val url = urlReporte("Respuesta mala & rara", MotivoReporte.PELIGROSA, "1.0.0")
        assertEquals("Reporte de respuesta: peligrosa", parametro(url, "title"))
        val cuerpo = parametro(url, "body")
        assertTrue(cuerpo.contains("Respuesta mala & rara"))
        assertTrue(cuerpo.contains("Motivo: peligrosa"))
        assertTrue(cuerpo.contains("Versión: 1.0.0"))
    }

    @Test
    fun `una respuesta muy larga se recorta para que la url no se rompa`() {
        val url = urlReporte("x".repeat(10_000), MotivoReporte.OTRA, "1.0.0")
        val cuerpo = parametro(url, "body")
        assertTrue(cuerpo.contains("x".repeat(MAX_REPORTE) + "…"))
        assertFalse(cuerpo.contains("x".repeat(MAX_REPORTE + 1)))
    }

    @Test
    fun `los caracteres raros y los saltos de linea sobreviven a la codificacion`() {
        val texto = "línea 1\nlínea 2 #3 ?a=b 🔥"
        assertTrue(parametro(urlReporte(texto, MotivoReporte.FALSA, "1.0.0"), "body").contains(texto))
    }
}
