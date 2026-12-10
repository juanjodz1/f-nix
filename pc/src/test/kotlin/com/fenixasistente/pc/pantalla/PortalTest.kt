package com.fenixasistente.pc.pantalla

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PortalTest {
    @Test fun rutaSolicitudDelPortal() {
        assertEquals("/org/freedesktop/portal/desktop/request/1_42/fenix7", rutaSolicitud(":1.42", "fenix7"))
    }

    @Test fun uriConEspaciosYTildes() {
        assertEquals(
            File("/home/j/Imágenes/Captura de pantalla.png"),
            archivoDeUri("file:///home/j/Im%C3%A1genes/Captura%20de%20pantalla.png"),
        )
    }

    @Test fun uriQueNoEsArchivo() {
        assertNull(archivoDeUri("https://ejemplo.com/a.png"))
    }

    @Test fun codigoCeroConUriEsArchivo() {
        assertEquals(null to File("/tmp/a b.png"), interpretarRespuesta(0, "file:///tmp/a%20b.png"))
    }

    @Test fun codigoUnoEsNegada() {
        assertEquals(ResultadoCaptura.Negada to null, interpretarRespuesta(1, null))
    }

    /** xdg-desktop-portal responde 2 cuando se niega el permiso o se cierra su aviso (y después, siempre). */
    @Test fun codigoDosEsNegada() {
        assertEquals(ResultadoCaptura.Negada to null, interpretarRespuesta(2, null))
    }

    @Test fun otroCodigoEsFallo() {
        assertTrue(interpretarRespuesta(3, null).first is ResultadoCaptura.Fallo)
    }

    @Test fun mensajesSinPuntoFinal() {
        for (c in listOf(0, 3)) {
            val m = (interpretarRespuesta(c, null).first as ResultadoCaptura.Fallo).mensaje
            assertTrue(m, !m.endsWith("."))
        }
    }

    @Test fun codigoCeroSinUriEsFallo() {
        assertTrue(interpretarRespuesta(0, null).first is ResultadoCaptura.Fallo)
    }
}
