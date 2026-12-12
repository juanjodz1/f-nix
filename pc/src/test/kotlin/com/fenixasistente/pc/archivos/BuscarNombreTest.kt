package com.fenixasistente.pc.archivos

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BuscarNombreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private fun buscar(dicho: String) = buscarPorNombre(dicho, casa.zonas.zonaEscaneo(), casa.zonas)

    @Test fun encuentraConTildesYParentesis() {
        val f = casa.archivo("Descargas/Recibo_ICETEX-2026 (1).pdf")
        assertEquals(listOf(f), buscar("el pdf del icetex"))
    }

    @Test fun exactoGanaAContiene() {
        val exacto = casa.archivo("Documentos/playa.jpg")
        casa.archivo("Imágenes/playa de noche.jpg")
        assertEquals(exacto, buscar("playa").first())
    }

    @Test fun nombreConEmojiYEnie() {
        val f = casa.archivo("Imágenes/Año Nuevo 🎉.jpg")
        assertEquals(listOf(f), buscar("año nuevo"))
    }

    @Test fun noBuscaEnOcultasNiProtegidas() {
        casa.archivo("Documentos/.oculta/informe.txt")
        casa.dir("Documentos/repo/.git")
        casa.archivo("Documentos/repo/informe.txt")
        assertEquals(emptyList<Any>(), buscar("informe"))
    }

    @Test fun maximoTres() {
        (1..5).forEach { casa.archivo("Documentos/nota $it.txt") }
        assertEquals(3, buscar("nota").size)
    }

    @Test fun nombreDichoConExtension() {
        val dat = casa.archivo("Descargas/user1.dat")
        val txt = casa.archivo("Descargas/archivo_descargado_2026-12-11_21-28.txt")
        assertEquals(listOf(dat), buscar("user1.dat"))
        assertEquals(listOf(txt), buscar("archivo_descargado_2026-12-11_21-28.txt"))
    }
}
