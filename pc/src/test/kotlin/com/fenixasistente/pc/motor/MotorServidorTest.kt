package com.fenixasistente.pc.motor

import com.fenixasistente.app.llm.EstadoMotor
import com.fenixasistente.app.llm.ModeloInfo
import com.fenixasistente.app.llm.MotorNoDisponible
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class MotorServidorTest {
    private val servidor = MockWebServer()
    private val info = ModeloInfo("m", "Modelo", "m.gguf", "", 0, "")
    private val sse = "data: {\"content\":\"Ho\",\"stop\":false}\n\ndata: {\"content\":\"la\",\"stop\":false}\n\n" +
        "data: {\"content\":\"\",\"stop\":true}\n\n"

    private class ProcesoFalso(override val puerto: Int) : ProcesoServidor {
        override var vivo = true
        override fun detener() { vivo = false }
    }

    private val procesos = mutableListOf<ProcesoFalso>()
    private val lanzador = LanzadorServidor { _, _, _ -> ProcesoFalso(servidor.port).also { procesos += it } }

    private fun motor(binario: File? = File("/x/llama-server"), modelo: File? = File("/x/m.gguf")) =
        MotorServidor({ binario }, { modelo }, { info }, lanzador, OkHttpClient(), kotlinx.coroutines.GlobalScope, sondeoMs = 10)

    @After fun cerrar() = servidor.shutdown()

    @Test fun generaEnTrozosYMandaLaGramatica() = runBlocking {
        val cuerpos = mutableListOf<String>()
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> { cuerpos += request.body.readUtf8(); MockResponse().setBody(sse).setHeader("Content-Type", "text/event-stream") }
            }
        }
        val m = motor()
        assertEquals(listOf("Ho", "la"), m.generar("hola", "root ::= \"x\"", 50).toList())
        assertTrue(cuerpos.single().contains("\"grammar\""))
        assertTrue(cuerpos.single().contains("\"n_predict\":50"))
        assertTrue(m.estado.value is EstadoMotor.Listo)
    }

    @Test fun sinServidorDiceComoInstalar() = runBlocking {
        val m = motor(binario = null)
        try { m.generar("hola", null, 10).toList(); fail("debía fallar") } catch (e: MotorNoDisponible) {
            assertTrue(e.message!!, e.message!!.contains("instalar-llama.fish"))
        }
        assertTrue(m.estado.value is EstadoMotor.Fallo)
        assertTrue(procesos.isEmpty())
    }

    @Test fun sinModeloDiceQueFaltaDescargar() = runBlocking {
        val m = motor(modelo = null)
        try { m.generar("hola", null, 10).toList(); fail("debía fallar") } catch (e: MotorNoDisponible) {
            assertTrue(e.message!!, e.message!!.contains("descargar"))
        }
        assertEquals(EstadoMotor.SinModelo, m.estado.value)
    }

    @Test fun servidorCaidoSeReinicia() = runBlocking {
        var pedidos = 0
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> if (++pedidos == 1) {
                    procesos.last().vivo = false   // el proceso se muere a mitad de la respuesta
                    MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                } else MockResponse().setBody(sse)
            }
        }
        val m = motor()
        try { val r = m.generar("hola", null, 10).toList(); fail("debía fallar: $r pedidos=$pedidos procesos=${procesos.size}") } catch (e: MotorNoDisponible) {
            assertTrue(e.message!!, e.message!!.contains("se me cayó el modelo"))
        }
        assertEquals(listOf("Ho", "la"), m.generar("hola", null, 10).toList())
        assertEquals(2, procesos.size)
    }
}
