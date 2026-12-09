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
}
