package com.fenixasistente.pc.archivos

import com.fenixasistente.pc.sistema.ComandosFalsos
import com.fenixasistente.pc.sistema.ok
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ZonasTest {
    @get:Rule val tmp = TemporaryFolder()
    private val casa by lazy { Casa(tmp.newFolder("home")) }
    private val z get() = casa.zonas

    @Test fun fueraDeHomeNoEsTocable() {
        assertFalse(z.tocable(File("/etc/hosts")))
        assertFalse(z.tocable(File(casa.home, "../x")))
    }

    @Test fun homeMismaNoEsTocable() = assertFalse(z.tocable(casa.home))

    @Test fun ocultoNoEsTocable() {
        assertFalse(z.tocable(casa.archivo(".config/a")))
        assertFalse(z.tocable(casa.archivo("Documentos/.secreto")))
        assertTrue(z.tocable(casa.archivo("Documentos/visible.txt")))
    }

    @Test fun repoEsProtegidoConTodoAdentro() {
        casa.dir("f-nix/.git")
        val kt = casa.archivo("f-nix/pc/x.kt")
        assertTrue(z.protegida(kt))
        assertTrue(z.protegida(File(casa.home, "f-nix")))
        assertFalse(z.tocable(kt))
    }

    @Test fun carpetaQueContieneRepoNoEsMovible() {
        casa.dir("Proyectos/f-nix/.git")
        val notas = casa.archivo("Proyectos/notas.txt")
        assertFalse(z.movible(File(casa.home, "Proyectos")))
        assertTrue(z.tocable(File(casa.home, "Proyectos")))
        assertTrue(z.tocable(notas))
        assertTrue(z.movible(notas))
        assertTrue(z.movible(casa.documentos))
    }

    @Test fun enlaceNoEsTocable() {
        val destino = casa.archivo("Documentos/real.txt")
        val enlace = File(casa.documentos, "enlace.txt")
        Files.createSymbolicLink(enlace.toPath(), destino.toPath())
        assertFalse(z.tocable(enlace))
    }

    @Test fun carpetaPorNombreEntiendeMisDescargas() {
        assertEquals(casa.descargas, z.carpetaPorNombre("mis descargas"))
        assertEquals(casa.descargas, z.carpetaPorNombre("Descargas"))
        assertEquals(casa.imagenes, z.carpetaPorNombre("la carpeta de fotos"))
        val facturas = casa.dir("Documentos/Facturas")
        assertEquals(facturas, z.carpetaPorNombre("facturas"))
        assertEquals(null, z.carpetaPorNombre("no existe"))
    }

    @Test fun preferenciaOrdenaDocumentosPrimero() {
        assertTrue(z.preferencia(File(casa.documentos, "a")) < z.preferencia(File(casa.imagenes, "a")))
        assertTrue(z.preferencia(File(casa.imagenes, "a")) < z.preferencia(File(casa.escritorio, "a")))
        assertTrue(z.preferencia(File(casa.escritorio, "a")) < z.preferencia(File(casa.descargas, "a")))
        assertTrue(z.preferencia(File(casa.descargas, "a")) < z.preferencia(File(casa.home, "Otra/a")))
    }

    @Test fun leerCarpetasUsuarioOmiteLasQueApuntanAHome() = runBlocking {
        val home = casa.home.canonicalFile
        val c = ComandosFalsos(mapOf(
            "xdg-user-dir DESKTOP" to ok("${home.path}\n"),
            "xdg-user-dir DOWNLOAD" to ok("${casa.descargas.path}\n"),
            "xdg-user-dir DOCUMENTS" to ok("${home.path}/NoExiste\n"),
        ))
        val m = leerCarpetasUsuario(c, home)
        assertEquals(mapOf(CarpetaUsuario.DESCARGAS to casa.descargas.canonicalFile), m)
    }
}
