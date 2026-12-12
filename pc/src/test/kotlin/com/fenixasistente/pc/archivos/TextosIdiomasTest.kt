package com.fenixasistente.pc.archivos

import com.fenixasistente.app.idioma.Idioma
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TextosIdiomasTest {
    @get:Rule val tmp = TemporaryFolder()
    private val home = File("/home/juan")

    @Test fun tamanoConElSeparadorDelIdioma() {
        assertEquals("1.4 MB", tamanoLegible(1_500_000, Idioma.EN))
        assertEquals("1,4 Mo", tamanoLegible(1_500_000, Idioma.FR))
        assertEquals("1,4 MB", tamanoLegible(1_500_000, Idioma.IT))
        assertEquals("1,4 MB", tamanoLegible(1_500_000))
    }

    @Test fun tarjetaDePasosEnIngles() {
        val pasos = (1..18).map { Paso.Mover("/home/juan/Descargas/f$it.jpg", "/home/juan/Descargas/Imágenes/f$it.jpg", Firma(1, 1)) }
        val t = tarjetaPasos(pasos, home, Idioma.EN)
        assertEquals("18 files: 18 → Imágenes", t.lines().first())
        assertEquals("move Descargas/f1.jpg → Descargas/Imágenes/f1.jpg", t.lines()[1])
        assertEquals("…and 4 more", t.lines().last())
    }

    @Test fun carpetasEnCuatroIdiomas() {
        val casa = Casa(tmp.newFolder("home"))
        val z = casa.zonas
        for (n in listOf("downloads", "my downloads", "téléchargements", "mes téléchargements", "scaricati", "i miei scaricati"))
            assertEquals(n, casa.descargas, z.carpetaPorNombre(n))
        for (n in listOf("documents", "documenti", "the documents folder")) assertEquals(n, casa.documentos, z.carpetaPorNombre(n))
        for (n in listOf("desktop", "bureau", "le bureau", "scrivania")) assertEquals(n, casa.escritorio, z.carpetaPorNombre(n))
        for (n in listOf("pictures", "photos", "images", "immagini", "foto")) assertEquals(n, casa.imagenes, z.carpetaPorNombre(n))
        for (n in listOf("music", "musique", "musica")) assertEquals(n, casa.musica, z.carpetaPorNombre(n))
        for (n in listOf("videos", "vidéos", "video")) assertEquals(n, casa.videos, z.carpetaPorNombre(n))
    }
}
