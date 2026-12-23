package com.fenixasistente.pc.archivos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class LibresTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home").canonicalFile) }
    private val vault by lazy { casa.dir("Documentos/Notas") }
    private fun zona(): ZonaLibre = zonaLibre(casa.home, vault)

    private fun mover(origen: File, destino: File) = Paso.Mover(origen.path, destino.path, firma(origen))
    private fun libre(p: Paso) = zona().permite(listOf(p))
    private fun foto() = casa.archivo("Descargas/foto.jpg")
    private fun hacia(rel: String) = libre(mover(foto(), File(casa.dir(rel), "foto.jpg")))
    private fun desde(rel: String) = libre(mover(casa.archivo("$rel/foto.jpg"), File(casa.imagenes, "foto.jpg")))
    private fun xdg(texto: String) = casa.archivo(".config/user-dirs.dirs", texto)

    @Test fun moverFotoEntreLibresEsLibre() {
        assertTrue(hacia("Imágenes"))
        assertTrue(hacia("Documentos/Viajes"))
        val f = foto()
        assertTrue(pasoLibre(mover(f, File(casa.musica, "f.jpg")), zona().carpetas, vault))
    }

    @Test fun moverCarpetaNoEsLibre() {
        val d = casa.dir("Descargas/viaje")
        assertFalse(libre(mover(d, File(casa.imagenes, "viaje"))))
        assertFalse(libre(mover(casa.documentos, File(casa.musica, "Documentos"))))
    }

    @Test fun loQueNoEsMoverNoEsLibre() {
        val f = foto()
        assertFalse(libre(Paso.Papelera(f.path, firma(f))))
        assertFalse(libre(Paso.CrearCarpeta(File(casa.documentos, "x").path)))
        assertFalse(libre(Paso.CrearArchivo(File(casa.documentos, "x.txt").path, "a")))
    }

    @Test fun unPlanMezcladoOVacioNoEsLibre() {
        val m = mover(foto(), File(casa.imagenes, "foto.jpg"))
        assertFalse(zona().permite(listOf(Paso.CrearCarpeta(File(casa.imagenes, "x").path), m)))
        assertFalse(zona().permite(emptyList()))
    }

    @Test fun sinCarpetaDeDestinoNoEsLibre() =
        assertFalse(libre(mover(foto(), File(casa.imagenes, "NoExiste/foto.jpg"))))

    @Test fun haciaPapeleraNoEsLibre() = assertFalse(hacia(".local/share/Trash/files"))

    @Test fun haciaPublicoNoEsLibre() {
        assertFalse(hacia("Público"))
        assertFalse(hacia("Documentos/Público"))
        assertFalse(hacia("Documentos/Public"))
        assertFalse(hacia("Documentos/Plantillas"))
        assertFalse(desde("Documentos/Templates"))
    }

    @Test fun laPublicaYPlantillasDeXdgNoSonLibresAunqueSeLlamenDistinto() {
        xdg("XDG_PUBLICSHARE_DIR=\"\$HOME/Documentos/Compartido\"\nXDG_TEMPLATES_DIR=\"\$HOME/Documentos/Moldes\"\n")
        assertFalse(hacia("Documentos/Compartido"))
        assertFalse(hacia("Documentos/Moldes"))
        assertTrue(hacia("Documentos/Otra"))
    }

    @Test fun haciaDropboxNoEsLibre() {
        for (n in listOf("Dropbox", "Nextcloud", "ownCloud", "Google Drive", "OneDrive", "MEGA", "OneDrive - Empresa", "MEGAsync")) {
            assertFalse(n, hacia("Documentos/$n"))
            assertFalse(n, desde("Documentos/$n/fotos"))
        }
        assertTrue(hacia("Documentos/Megaman"))
    }

    @Test fun dentroDeSyncthingNoEsLibre() {
        casa.dir("Documentos/compartida/.stfolder")
        assertFalse(hacia("Documentos/compartida"))
        assertFalse(hacia("Documentos/compartida/sub"))
        assertFalse(desde("Documentos/compartida"))
        casa.archivo("Música/otra/.sync")
        assertFalse(hacia("Música/otra"))
        casa.archivo("Vídeos/nube/.sync_abc.db")
        assertFalse(hacia("Vídeos/nube"))
    }

    @Test fun haciaElVaultNoEsLibre() {
        assertFalse(hacia("Documentos/Notas"))
        assertFalse(hacia("Documentos/Notas/dentro"))
        assertFalse(desde("Documentos/Notas"))
    }

    @Test fun enlaceNoEsLibre() {
        val real = casa.archivo("Documentos/real.txt")
        val enlace = File(casa.descargas, "enlace.txt")
        Files.createSymbolicLink(enlace.toPath(), real.toPath())
        assertFalse(libre(mover(enlace, File(casa.imagenes, "enlace.txt"))))
        // Una carpeta enlazada hacia una sincronizada tampoco sirve.
        val nube = casa.dir("Dropbox")
        val atajo = File(casa.documentos, "atajo")
        Files.createSymbolicLink(atajo.toPath(), nube.toPath())
        assertFalse(libre(mover(foto(), File(atajo, "foto.jpg"))))
    }

    @Test fun fueraDeLasSeisNoEsLibre() {
        assertFalse(hacia("proyectos"))
        assertFalse(desde("proyectos"))
        assertFalse(libre(mover(casa.archivo("suelto.txt"), File(casa.documentos, "suelto.txt"))))
        assertFalse(libre(mover(casa.archivo("Documentos/.oculto"), File(casa.imagenes, "o"))))
        casa.dir("Documentos/repo/.git")
        assertFalse(hacia("Documentos/repo"))
    }

    @Test fun lasCarpetasSalenDeUserDirs() {
        casa.dir("Docs"); casa.dir("Pics")
        xdg(
            """
            # comentario
            XDG_DOCUMENTS_DIR="${'$'}HOME/Docs"
            XDG_PICTURES_DIR="${casa.home.path}/Pics"
            XDG_DESKTOP_DIR="${'$'}HOME/"
            XDG_MUSIC_DIR="/tmp"
            """.trimIndent()
        )
        val libres = carpetasLibres(casa.home, leerXdg(casa.home), vault).map { it.name }.toSet()
        // Escritorio (apagado) y Música (fuera de casa) se quedan fuera; lo que no dice, por su nombre de siempre.
        assertEquals(setOf("Docs", "Pics", "Descargas", "Vídeos"), libres)
    }

    @Test fun sinUserDirsValenLosNombresEnIngles() {
        val h = tmp.newFolder("otra").canonicalFile
        File(h, "Documents").mkdirs(); File(h, "Downloads").mkdirs()
        assertEquals(listOf("Downloads", "Documents"), carpetasLibres(h, leerXdg(h), File(h, "Obsidian")).map { it.name })
    }

    @Test fun unaCarpetaDentroDelVaultNoEsLibre() {
        val libres = carpetasLibres(casa.home, emptyMap(), casa.documentos)
        assertFalse(casa.documentos in libres)
        assertTrue(casa.imagenes in libres)
    }
    @Test fun elEscritorioApuntadoALaPersonalNoLaHaceLibre() {
        casa.dir("Escritorio")
        xdg("XDG_DESKTOP_DIR=\"\$HOME\"\n")
        assertFalse(casa.home in zona().carpetas)
        assertFalse(casa.escritorio in zona().carpetas)
        assertFalse(libre(mover(casa.archivo("suelto.txt"), File(casa.imagenes, "suelto.txt"))))
        assertFalse(libre(mover(foto(), File(casa.home, "foto.jpg"))))
    }

    @Test fun unaCarpetaEnlazadaADropboxDentroDeDocumentosNoEsLibre() {
        val nube = casa.dir("Dropbox/fotos")
        val atajo = File(casa.documentos, "atajo")
        Files.createSymbolicLink(atajo.toPath(), nube.toPath())
        assertFalse(libre(mover(foto(), File(atajo, "foto.jpg"))))
        casa.archivo("Dropbox/fotos/playa.jpg")
        assertFalse(libre(mover(File(atajo, "playa.jpg"), File(casa.imagenes, "playa.jpg"))))
    }
}
