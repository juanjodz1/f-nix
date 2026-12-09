package com.fenixasistente.pc.motor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HuerfanoTest {
    private val dir = Files.createTempDirectory("huerfano").toFile()
    private val pid = File(dir, "llama-server.pid")

    @Test fun cierraElServidorQueQuedoDeAntes() {
        val viejo = ProcessBuilder("sleep", "30").start()
        pid.writeText(viejo.pid().toString())
        matarHuerfano(pid, nombre = "sleep")
        assertTrue(viejo.waitFor(3, java.util.concurrent.TimeUnit.SECONDS))
        assertFalse(pid.exists())
    }

    @Test fun noTocaOtroProgramaQueReusoElNumero() {
        val otro = ProcessBuilder("sleep", "30").start()
        pid.writeText(otro.pid().toString())
        matarHuerfano(pid, nombre = "llama-server")
        assertTrue(otro.isAlive)
        otro.destroyForcibly()
        assertFalse(pid.exists())
    }

    @Test fun sinArchivoOArchivoRaroNoFalla() {
        matarHuerfano(pid)
        pid.writeText("basura")
        matarHuerfano(pid)
        assertFalse(pid.exists())
    }
}
