package com.fenixasistente.pc.motor

import com.fenixasistente.app.llm.Descargador
import com.fenixasistente.app.llm.ModeloInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class GestorModeloTest {
    private val servidor = MockWebServer()
    private val dir = Files.createTempDirectory("modelos").toFile()
    private val datosVision = byteArrayOf(4, 5, 6, 7)
    private val modelo = ModeloInfo("m", "Modelo", "m.gguf", "http://no.se.usa/m.gguf", 3, "x")
    private fun vision() = ModeloInfo(
        "v", "Visión", "mmproj.gguf", servidor.url("/mmproj.gguf").toString(), datosVision.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(datosVision).joinToString("") { "%02x".format(it) },
    )

    @After fun cerrar() { servidor.shutdown(); dir.deleteRecursively() }

    private fun gestor(vision: ModeloInfo?, alTerminar: () -> Unit = {}) = GestorModelo(
        Descargador(dir, OkHttpClient()), modelo, File("/x/llama-server"), kotlinx.coroutines.GlobalScope,
        entorno = emptyMap(), alTerminar = alTerminar, vision = vision,
    )

    @Test fun sinVisionDescargadaFaltaVision() {
        File(dir, "m.gguf").writeBytes(byteArrayOf(1, 2, 3))
        val g = gestor(vision())
        assertNotNull(g.modelo())
        assertNull(g.proyector())
        assertTrue(g.faltaVision)
    }

    @Test fun sinPiezaDeVisionConfiguradaNoFalta() {
        assertFalse(gestor(null).faltaVision)
        assertNull(gestor(null).proyector())
    }

    @Test fun gestorBajaSoloLaVisionSiYaHayModelo() = runBlocking {
        File(dir, "m.gguf").writeBytes(byteArrayOf(1, 2, 3))
        servidor.enqueue(MockResponse().setBody(Buffer().write(datosVision)))
        var terminado = false
        val g = gestor(vision()) { terminado = true }
        g.descargar()
        withTimeout(5_000) { while (!terminado) kotlinx.coroutines.delay(20) }
        assertEquals(1, servidor.requestCount)
        assertEquals("/mmproj.gguf", servidor.takeRequest().path)
        assertNotNull(g.proyector())
        assertFalse(g.faltaVision)
        assertNull(g.progreso.first())
    }

    @Test fun proyectorDelEntorno() {
        val f = File(dir, "otro.gguf").apply { writeBytes(byteArrayOf(1)) }
        val g = GestorModelo(Descargador(dir, OkHttpClient()), modelo, File("/x"), kotlinx.coroutines.GlobalScope,
            entorno = mapOf("FENIX_PROYECTOR" to f.path), vision = vision())
        assertEquals(f, g.proyector())
    }
}
