package com.fenixasistente.pc.voz

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VozPiperTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun fin() = alcance.cancel()

    @Test fun hablaEnOrden() = runBlocking {
        val dichos = mutableListOf<String>()
        val v = VozEnCola({ t, _ -> delay(50); synchronized(dichos) { dichos += t } }, alcance)
        v.decir("Uno.")
        v.decir("Dos.")
        withTimeout(2000) { v.esperarFin() }
        assertEquals(listOf("Uno.", "Dos."), dichos)
    }

    @Test fun callarCortaLaFraseEnCurso() = runBlocking {
        val empezadas = mutableListOf<String>()
        val cortada = CompletableDeferred<Unit>()
        val v = VozEnCola({ t, _ ->
            synchronized(empezadas) { empezadas += t }
            try { awaitCancellation() } finally { cortada.complete(Unit) }
        }, alcance)
        v.decir("Larga.")
        v.decir("Otra.")
        delay(100)
        v.callar()
        withTimeout(1000) { cortada.await(); v.esperarFin() }
        delay(200)
        assertEquals(listOf("Larga."), empezadas)
    }

    @Test fun locutorRealSeMataAlCancelar() = runBlocking {
        val dir = Files.createTempDirectory("piperfalso").toFile()
        val falso = File(dir, "piper").apply { writeText("#!/bin/sh\nexec sleep 30\n"); setExecutable(true) }
        val voz = File(dir, "voz.onnx").apply { writeText("") }
        val locutor = LocutorPiper(falso, voz, reproductor = listOf("sh", "-c", "cat > /dev/null"), registro = File(dir, "log"))
        val j = alcance.launch { locutor.hablar("Hola.", 1f) }
        delay(500)
        j.cancel()
        withTimeout(3000) { j.join() }
        delay(300)
        val vivos = ProcessHandle.current().descendants().filter { it.isAlive }
            .filter { h -> h.info().commandLine().orElse("").let { it.contains(dir.path) || it.contains("cat > /dev/null") || it.contains("sleep 30") } }
            .count()
        assertEquals(0L, vivos)
    }
}
