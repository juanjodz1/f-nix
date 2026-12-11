package com.fenixasistente.pc.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TextosTest {
    private val home = File("/home/juan")
    private fun h(rel: String, m: Motivo, b: Long, queda: String? = null) =
        Hallazgo(File(home, rel), m, b, queda?.let { File(home, it) })

    @Test fun tamanoLegible() {
        assertEquals("0 B", tamanoLegible(0))
        assertEquals("512 B", tamanoLegible(512))
        assertEquals("1,5 KB", tamanoLegible(1536))
        assertEquals("2,3 GB", tamanoLegible((2.3 * 1024 * 1024 * 1024).toLong()))
        assertEquals("1 GB", tamanoLegible(1024L * 1024 * 1024))
    }

    @Test fun lecturaTodoLimpio() = assertEquals("Todo limpio.", lecturaEscaneo(Escaneo(emptyList(), false)))

    @Test fun lecturaConCifras() {
        val e = Escaneo(listOf(h("a", Motivo.REPETIDO, 1024, "b"), h("c", Motivo.REPETIDO, 1024, "b"), h("d", Motivo.TEMPORAL, 1024)), false)
        assertEquals("Encontré 2 repetidos y 1 de basura, 3 KB. ¿Los mando a la papelera?", lecturaEscaneo(e))
        val uno = Escaneo(listOf(h("a", Motivo.REPETIDO, 10, "b")), false)
        assertEquals("Encontré 1 repetido, 10 B. ¿Lo mando a la papelera?", lecturaEscaneo(uno))
        val basura = Escaneo(listOf(h("a", Motivo.VACIO, 0), h("b", Motivo.TEMPORAL, 0)), false)
        assertEquals("Encontré 2 de basura, 0 B. ¿Los mando a la papelera?", lecturaEscaneo(basura))
    }

    @Test fun lecturaIncompleta() {
        val e = Escaneo(listOf(h("a", Motivo.TEMPORAL, 10)), true)
        assertTrue(lecturaEscaneo(e).startsWith("Revisé hasta donde alcancé. Encontré"))
        assertEquals("Revisé hasta donde alcancé. Todo limpio.", lecturaEscaneo(Escaneo(emptyList(), true)))
    }

    @Test fun tarjetaEscaneoOrdenaYCortaA15() {
        val hs = (1..20).map { h("Descargas/a$it.tmp", Motivo.TEMPORAL, it.toLong()) } +
            h("Descargas/foto.jpg", Motivo.REPETIDO, 100, "Documentos/foto.jpg")
        val t = tarjetaEscaneo(Escaneo(hs, false), home).lines()
        assertEquals(16, t.size)
        assertEquals("Descargas/foto.jpg · repetido · 100 B (queda Documentos/foto.jpg)", t[0])
        assertEquals("…y 6 más", t.last())
    }

    @Test fun tarjetaPasosResumeMovidos() {
        val pasos = listOf(
            Paso.CrearCarpeta("/home/juan/Descargas/Imágenes"),
            Paso.Mover("/home/juan/Descargas/a.jpg", "/home/juan/Descargas/Imágenes/a.jpg", Firma(1, 1)),
            Paso.Mover("/home/juan/Descargas/b.jpg", "/home/juan/Descargas/Imágenes/b.jpg", Firma(1, 1)),
            Paso.Mover("/home/juan/Descargas/c.pdf", "/home/juan/Descargas/Documentos/c.pdf", Firma(1, 1)),
        )
        val t = tarjetaPasos(pasos, home).lines()
        assertEquals("3 archivos: 2 → Imágenes, 1 → Documentos", t[0])
        assertTrue(t.contains("crear carpeta Descargas/Imágenes"))
        assertTrue(t.contains("mover Descargas/a.jpg → Descargas/Imágenes/a.jpg"))
    }

    @Test fun tarjetaPasosUnoSoloSinResumen() {
        val t = tarjetaPasos(listOf(Paso.CrearArchivo("/home/juan/Documentos/lista.txt", "x")), home)
        assertEquals("crear archivo Documentos/lista.txt", t)
    }

    @Test fun pasosLimpiezaDejaCarpetasVaciasAlFinal() {
        val e = Escaneo(listOf(h("Documentos/vacia", Motivo.CARPETA_VACIA, 0), h("Documentos/a.tmp", Motivo.TEMPORAL, 3)), false)
        val pasos = pasosLimpieza(e)
        assertEquals(listOf("/home/juan/Documentos/a.tmp", "/home/juan/Documentos/vacia"), pasos.map { (it as Paso.Papelera).ruta })
    }
}
