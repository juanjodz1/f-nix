package com.fenixasistente.pc.sistema

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BuzonTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val carpeta = Files.createTempDirectory("buzon").toFile()
    @After fun fin() = alcance.cancel()

    @Test fun tocarElArchivoEmiteLaOrden() = runBlocking {
        val b = Buzon(carpeta, alcance)
        val orden = async { b.ordenes.first() }
        delay(300)
        File(carpeta, "hablar").createNewFile()
        assertEquals("hablar", withTimeout(3000) { orden.await() })
        delay(100)
        assertFalse(File(carpeta, "hablar").exists())
        b.cerrar()
    }

    @Test fun ordenViejaSeIgnora() = runBlocking {
        File(carpeta, "hablar").createNewFile()
        val b = Buzon(carpeta, alcance)
        assertNull(withTimeoutOrNull(800) { b.ordenes.first() })
        assertFalse(File(carpeta, "hablar").exists())
        b.cerrar()
    }

    @Test fun creaLaCarpetaSiNoExiste() = runBlocking {
        val nueva = File(carpeta, "sub/fenix")
        val b = Buzon(nueva, alcance)
        val orden = async { b.ordenes.first() }
        delay(300)
        File(nueva, "hablar").createNewFile()
        assertEquals("hablar", withTimeout(3000) { orden.await() })
        b.cerrar()
    }

    private val uidRoot = java.nio.file.Files.getAttribute(carpeta.toPath(), "unix:uid") as Int

    @Test fun respaldoSeCreaCon700() {
        val f = File(carpeta, "fenix-juan")
        assertEquals(f, buzonPrivado(f, uidRoot))
        assertEquals("rwx------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())))
    }

    @Test fun respaldoDeOtroDuenoNoSirve() {
        val f = File(carpeta, "fenix-juan").apply { mkdir() }
        Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
        assertEquals(f, buzonPrivado(f, uidRoot))
        assertNull(buzonPrivado(f, uidRoot + 4242))
    }

    @Test fun respaldoConPermisosAbiertosNoSirve() {
        val f = File(carpeta, "fenix-juan").apply { mkdir() }
        for (modo in listOf("rwxrwxrwx", "rwx-w----", "rwx----w-")) {
            Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString(modo))
            assertNull(modo, buzonPrivado(f, uidRoot))
        }
        Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwxrwxrwx"))
        // No se arreglan solos: alguien pudo dejar cosas mientras estaba abierto.
        assertEquals("rwxrwxrwx", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())))
    }

    @Test fun respaldoViejoSoloDelDuenoSeCierraA700() {
        val f = File(carpeta, "fenix-juan").apply { mkdir() }
        Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"))
        assertEquals(f, buzonPrivado(f, uidRoot))
        assertEquals("rwx------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())))
        // De otro dueño no se toca.
        Files.setPosixFilePermissions(f.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"))
        assertNull(buzonPrivado(f, uidRoot + 4242))
        assertEquals("rwxr-xr-x", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())))
    }

    @Test fun respaldoQueEsArchivoOEnlaceNoSirve() {
        val archivo = File(carpeta, "fenix-a").apply { writeText("x") }
        assertNull(buzonPrivado(archivo, uidRoot))
        val destino = File(carpeta, "otra").apply { mkdir() }
        Files.setPosixFilePermissions(destino.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
        val enlace = File(carpeta, "fenix-b")
        Files.createSymbolicLink(enlace.toPath(), destino.toPath())
        assertNull(buzonPrivado(enlace, uidRoot))
    }

    @Test fun uidActualEsElDelProceso() {
        assertEquals(uidRoot, uidActual())
    }
}
