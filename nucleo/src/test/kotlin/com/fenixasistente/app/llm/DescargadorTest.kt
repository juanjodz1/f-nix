package com.fenixasistente.app.llm

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class DescargadorTest {
    @get:Rule val carpeta = TemporaryFolder()
    private val servidor = MockWebServer()
    private val contenido = ByteArray(300_000) { (it % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(contenido).joinToString("") { "%02x".format(it) }

    @Before fun arrancar() = servidor.start()
    @After fun parar() = servidor.shutdown()

    private fun modelo(sha256: String = sha) =
        ModeloInfo("m", "M", "m.gguf", servidor.url("/m.gguf").toString(), contenido.size.toLong(), sha256)

    private fun descargador() = Descargador(carpeta.root, OkHttpClient())

    @Test
    fun descargaCompletaConShaCorrecto() = runTest {
        servidor.enqueue(MockResponse().setBody(Buffer().write(contenido)))
        val d = descargador()
        val eventos = d.descargar(modelo()).toList()
        assertEquals(Progreso.Listo, eventos.last())
        assertTrue(d.estaDescargado(modelo()))
        assertFalse(java.io.File(carpeta.root, "m.gguf.part").exists())
    }

    @Test
    fun shaIncorrectoFallaYNoDejaArchivo() = runTest {
        servidor.enqueue(MockResponse().setBody(Buffer().write(contenido)))
        val d = descargador()
        val m = modelo(sha256 = "0".repeat(64))
        val eventos = d.descargar(m).toList()
        assertTrue(eventos.last() is Progreso.Fallo)
        assertFalse(d.ruta(m).exists())
        assertFalse(d.estaDescargado(m))
    }

    @Test
    fun reanudaConRangeSiHayUnaParteDescargada() = runTest {
        java.io.File(carpeta.root, "m.gguf.part").writeBytes(contenido.copyOfRange(0, 1000))
        servidor.enqueue(
            MockResponse().setResponseCode(206).setBody(Buffer().write(contenido.copyOfRange(1000, contenido.size)))
        )
        val d = descargador()
        val eventos = d.descargar(modelo()).toList()
        assertEquals("bytes=1000-", servidor.takeRequest().getHeader("Range"))
        assertEquals(Progreso.Listo, eventos.last())
        assertTrue(d.estaDescargado(modelo()))
    }

    @Test
    fun errorDelServidorEsFalloYConservaLaParte() = runTest {
        servidor.enqueue(MockResponse().setResponseCode(500))
        val eventos = descargador().descargar(modelo()).toList()
        assertTrue(eventos.last() is Progreso.Fallo)
    }

    @Test
    fun importarDesdeArchivoVerificaElSha() = runTest {
        val d = descargador()
        val eventos = d.importar(contenido.inputStream(), modelo()).toList()
        assertEquals(Progreso.Listo, eventos.last())
        assertTrue(d.estaDescargado(modelo()))
    }

    @Test
    fun parteYaCompletaConRespuesta416SoloVerifica() = runTest {
        java.io.File(carpeta.root, "m.gguf.part").writeBytes(contenido)
        servidor.enqueue(MockResponse().setResponseCode(416))
        val d = descargador()
        assertEquals(Progreso.Listo, d.descargar(modelo()).toList().last())
        assertTrue(d.estaDescargado(modelo()))
    }
}
