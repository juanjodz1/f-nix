package com.fenixasistente.pc.sistema

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ComandosRealesTest {
    /** «gio launch»: gio termina enseguida, pero la app que abrió hereda su salida y sigue viva. */
    @Test fun noEsperaAQueSeCierreLoQueAbrio() = runBlocking {
        assumeTrue(File("/usr/bin/gio").exists() && File("/usr/bin/dbus-run-session").exists())
        val app = File.createTempFile("dormilon", ".desktop").apply {
            writeText("[Desktop Entry]\nType=Application\nName=Dormilon\nExec=sh -c \"sleep 8; echo fin\"\n")
            deleteOnExit()
        }
        val inicio = System.currentTimeMillis()
        val s = ComandosReales().correr("dbus-run-session", "--", "gio", "launch", app.path)
        val ms = System.currentTimeMillis() - inicio
        assertEquals(0, s.codigo)
        assertTrue("tardó $ms ms", ms < 3000)
    }

    @Test fun respetaElTiempoMaximo() = runBlocking {
        val inicio = System.currentTimeMillis()
        val s = ComandosReales(timeoutSeg = 1).correr("sleep", "8")
        assertEquals(124, s.codigo)
        assertTrue(System.currentTimeMillis() - inicio < 4000)
    }

    @Test fun programaInexistenteDa127() = runBlocking {
        assertEquals(127, ComandosReales().correr("no-existe-este-programa-xyz").codigo)
    }
}
