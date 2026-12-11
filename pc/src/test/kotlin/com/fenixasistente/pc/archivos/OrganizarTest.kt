package com.fenixasistente.pc.archivos

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OrganizarTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }

    @Test fun tipoDeConoceLosComunes() {
        mapOf(
            "a.jpg" to "Imágenes", "B.PNG" to "Imágenes", "c.pdf" to "Documentos", "d.docx" to "Documentos",
            "e.txt" to "Documentos", "f.mp4" to "Vídeos", "g.mkv" to "Vídeos", "h.mp3" to "Música", "i.flac" to "Música",
            "j.zip" to "Comprimidos", "k.tar.gz" to "Comprimidos", "l.AppImage" to "Instaladores", "m.exe" to "Instaladores",
            "n.xyz" to "Otros", "sinextension" to "Otros",
        ).forEach { (n, t) -> assertEquals(n, t, tipoDe(File(n))) }
    }

    @Test fun organizarSoloSueltos() = runBlocking {
        casa.archivo("Descargas/foto.jpg", "1"); casa.archivo("Descargas/doc.pdf", "2")
        casa.archivo("Descargas/sub/dentro.jpg", "3"); casa.archivo("Descargas/.oculto.jpg", "4")
        val pasos = (planOrganizar(casa.descargas, casa.zonas) as Planeado.Listo).pasos
        val movidos = pasos.filterIsInstance<Paso.Mover>().map { File(it.origen).name }.toSet()
        assertEquals(setOf("foto.jpg", "doc.pdf"), movidos)
        assertEquals(2, pasos.filterIsInstance<Paso.CrearCarpeta>().size)
        val e = Ejecutor(File(tmp.root, "r.json"), PapeleraFalsa(tmp.newFolder("T")), File(tmp.root, "T"))
        e.ejecutar(pasos, "organizar")
        assertTrue(File(casa.descargas, "Imágenes/foto.jpg").exists())
        assertTrue(File(casa.descargas, "Documentos/doc.pdf").exists())
        assertTrue(File(casa.descargas, "sub/dentro.jpg").exists())
    }

    @Test fun organizarNoPisaArchivoLlamadoComoTipo() {
        casa.archivo("Descargas/Imágenes", "soy un archivo")
        casa.archivo("Descargas/foto.jpg", "1")
        val pasos = (planOrganizar(casa.descargas, casa.zonas) as Planeado.Listo).pasos
        val mover = pasos.filterIsInstance<Paso.Mover>().single { File(it.origen).name == "foto.jpg" }
        assertEquals(File(casa.descargas, "Imágenes (2)/foto.jpg").path, mover.destino)
    }

    @Test fun organizarYaOrdenadoMueveDentroDeSuTipo() {
        casa.archivo("Descargas/Imágenes/foto.jpg", "viejo")
        casa.archivo("Descargas/foto.jpg", "nuevo")
        val pasos = (planOrganizar(casa.descargas, casa.zonas) as Planeado.Listo).pasos
        assertEquals(File(casa.descargas, "Imágenes/foto (2).jpg").path, pasos.filterIsInstance<Paso.Mover>().single().destino)
        assertEquals(0, pasos.filterIsInstance<Paso.CrearCarpeta>().size)
    }

    @Test fun organizarVacioSeRechaza() {
        casa.dir("Descargas/sub")
        assertEquals(Planeado.Rechazado("No hay archivos sueltos en Descargas."), planOrganizar(casa.descargas, casa.zonas))
    }

    @Test fun organizarProtegidaSeRechaza() {
        casa.dir("Proyectos/.git"); casa.archivo("Proyectos/a.txt")
        assertTrue(planOrganizar(File(casa.home, "Proyectos"), casa.zonas) is Planeado.Rechazado)
    }

    @Test fun organizarNoSigueEnlaceNiEntraEnProyecto() {
        val fuera = tmp.newFolder("fuera")
        java.nio.file.Files.createSymbolicLink(File(casa.descargas, "Imágenes").toPath(), fuera.toPath())
        casa.dir("Descargas/Documentos/.git")
        casa.archivo("Descargas/foto.jpg", "1"); casa.archivo("Descargas/doc.pdf", "2")
        val pasos = (planOrganizar(casa.descargas, casa.zonas) as Planeado.Listo).pasos.filterIsInstance<Paso.Mover>()
        assertEquals(File(casa.descargas, "Imágenes (2)/foto.jpg").path, pasos.single { it.origen.endsWith("foto.jpg") }.destino)
        assertEquals(File(casa.descargas, "Documentos (2)/doc.pdf").path, pasos.single { it.origen.endsWith("doc.pdf") }.destino)
    }
}
