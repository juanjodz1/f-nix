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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        @Volatile override var vivo = true
        override fun detener() { vivo = false }
        override fun esperarFin(ms: Long): Boolean {
            val limite = System.currentTimeMillis() + ms
            while (vivo && System.currentTimeMillis() < limite) Thread.sleep(10)
            return !vivo
        }
    }

    private val procesos = mutableListOf<ProcesoFalso>()
    private val proyectores = mutableListOf<File?>()
    private val claves = mutableListOf<String>()
    private val lanzador = LanzadorServidor { _, _, proyector, _, clave ->
        proyectores += proyector
        claves += clave
        ProcesoFalso(servidor.port).also { procesos += it }
    }

    private fun motor(
        binario: File? = File("/x/llama-server"), modelo: File? = File("/x/m.gguf"), inactividadMs: Long = 60_000,
        proyector: () -> File? = { null },
    ) = MotorServidor(
        { binario }, { modelo }, proyector, { info }, lanzador, OkHttpClient(), kotlinx.coroutines.GlobalScope,
        sondeoMs = 10, inactividadMs = inactividadMs,
    )

    @Test fun lanzaConProyectorSiExiste() = runBlocking {
        saludable()
        assertTrue(motor(proyector = { File("/x/mmproj.gguf") }).asegurarCargado())
        assertEquals(listOf(File("/x/mmproj.gguf")), proyectores)
    }

    @Test fun lanzaSinProyectorSiFalta() = runBlocking {
        saludable()
        assertTrue(motor().asegurarCargado())
        assertEquals(listOf<File?>(null), proyectores)
    }

    @Test fun argumentosConProyector() {
        val a = argumentosServidor(File("/b/llama-server"), File("/m/m.gguf"), File("/m/mmproj.gguf"), 8080)
        val i = a.indexOf("--mmproj")
        assertTrue(i > 0)
        assertEquals("/m/mmproj.gguf", a[i + 1])
        assertFalse("--mmproj" in argumentosServidor(File("/b/llama-server"), File("/m/m.gguf"), null, 8080))
    }

    /** 4096 no alcanzaba: la lista de herramientas y la conversación ya llegaban a 4100. */
    @Test fun contextoDe8192() {
        val a = argumentosServidor(File("/b/llama-server"), File("/m/m.gguf"), null, 8080)
        assertEquals("8192", a[a.indexOf("-c") + 1])
    }

    /** Sin «-ngl» fijo, llama-server reparte el modelo según la memoria libre de la tarjeta (un juego abierto ya no lo tumba). */
    @Test fun noFijaCapasEnLaTarjeta() {
        assertFalse("-ngl" in argumentosServidor(File("/b/llama-server"), File("/m/m.gguf"), null, 8080))
    }

    @Test fun laClaveVaEnElEntornoYNoEnLosArgumentos() {
        val a = argumentosServidor(File("/b/llama-server"), File("/m/m.gguf"), null, 8080)
        // Los argumentos los ve cualquier usuario del PC en /proc; el entorno, solo el mismo usuario.
        assertFalse(a.toString(), "--api-key" in a)
        assertTrue(a.toString(), "--no-slots" in a)
        val e = entornoServidor("abc123")
        assertEquals("abc123", e["LLAMA_API_KEY"])
        assertEquals(MARCA_IMAGEN, e["LLAMA_MEDIA_MARKER"])
    }

    @Test fun claveAleatoriaDe32Hex() {
        val a = claveAleatoria()
        assertTrue(a, Regex("[0-9a-f]{32}").matches(a))
        assertTrue(a != claveAleatoria())
    }

    @Test fun todasLasPeticionesLlevanLaClave() = runBlocking {
        val cabeceras = java.util.Collections.synchronizedList(mutableListOf<Pair<String?, String?>>())
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                cabeceras += request.path to request.getHeader("Authorization")
                return when (request.path) {
                    "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                    else -> MockResponse().setBody(sse).setHeader("Content-Type", "text/event-stream")
                }
            }
        }
        val m = motor()
        assertEquals(listOf("Ho", "la"), m.generar("hola", null, 5).toList())
        val clave = claves.single()
        assertTrue(clave, Regex("[0-9a-f]{32}").matches(clave))
        assertTrue(cabeceras.toString(), cabeceras.any { it.first == "/health" } && cabeceras.any { it.first == "/completion" })
        assertTrue(cabeceras.toString(), cabeceras.all { it.second == "Bearer $clave" })
        // Otro arranque de Fénix, otra clave.
        motor().asegurarCargado()
        assertEquals(2, claves.size)
        assertTrue(claves[0] != claves[1])
    }

    @Test fun verImagenLlevaLaClave() = runBlocking {
        val cabeceras = mutableListOf<String?>()
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> { cabeceras += request.getHeader("Authorization"); MockResponse().setBody("{\"content\":\"ok\"}") }
            }
        }
        motor(proyector = { File("/x/mmproj.gguf") }).verImagen("¿Qué es?", byteArrayOf(1))
        assertEquals(listOf("Bearer ${claves.single()}"), cabeceras)
    }

    private fun saludable() {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody("{\"status\":\"ok\"}")
        }
    }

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

    /** Cargado al arrancar y sin ninguna pregunta: igual debe soltar la tarjeta gráfica tras la inactividad. */
    @Test fun cargadoAlArrancarSeLiberaSinUso() = runBlocking {
        saludable()
        val m = motor(inactividadMs = 200)
        assertTrue(m.asegurarCargado())
        kotlinx.coroutines.delay(800)
        assertTrue("el proceso sigue vivo", !procesos.single().vivo)
        assertEquals(EstadoMotor.SinModelo, m.estado.value)
    }

    /** El socket se cierra un instante antes de que Java note que el proceso murió. */
    @Test fun caidaSeDetectaAunqueElProcesoTardeEnMorir() = runBlocking {
        var pedidos = 0
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> if (++pedidos == 1) {
                    val p = procesos.last()
                    Thread { Thread.sleep(150); p.vivo = false }.start()
                    MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
                } else MockResponse().setBody(sse)
            }
        }
        val m = motor()
        try { m.generar("hola", null, 10).toList(); fail("debía fallar") } catch (e: MotorNoDisponible) {
            assertTrue(e.message!!, e.message!!.contains("se me cayó el modelo"))
        }
        assertEquals(listOf("Ho", "la"), m.generar("hola", null, 10).toList())
    }

    private fun conCompletion(cuerpos: MutableList<String>, respuesta: String = "{\"content\":\"Dice hola\",\"stop\":true}") {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> { cuerpos += request.body.readUtf8(); MockResponse().setBody(respuesta) }
            }
        }
    }

    @Test fun verImagenMandaLaImagenYElMarcador() = runBlocking {
        val cuerpos = mutableListOf<String>()
        conCompletion(cuerpos)
        val png = byteArrayOf(1, 2, 3, 4)
        val r = motor(proyector = { File("/x/mmproj.gguf") }).verImagen("¿Qué dice esto?", png)
        assertEquals("Dice hola", r)
        val cuerpo = kotlinx.serialization.json.Json.parseToJsonElement(cuerpos.single()).jsonObject
        val prompt = cuerpo["prompt"]!!.jsonObject
        assertEquals(java.util.Base64.getEncoder().encodeToString(png), prompt["multimodal_data"]!!.jsonArray[0].jsonPrimitive.content)
        val texto = prompt["prompt_string"]!!.jsonPrimitive.content
        assertTrue(texto.contains("$MARCA_IMAGEN\n¿Qué dice esto?"))
        assertTrue(texto.endsWith("<|im_start|>assistant\n"))
        assertEquals("false", cuerpo["stream"]!!.jsonPrimitive.content)
    }

    @Test fun sinProyectorDaError() = runBlocking {
        saludable()
        try {
            motor().verImagen("¿Qué dice esto?", byteArrayOf(1))
            fail("debía faltar la visión")
        } catch (_: SinVision) {
        }
    }

    @Test fun reiniciaSiLlegoElProyector() = runBlocking {
        val cuerpos = mutableListOf<String>()
        conCompletion(cuerpos)
        var proyector: File? = null
        val m = motor(proyector = { proyector })
        assertTrue(m.asegurarCargado())
        proyector = File("/x/mmproj.gguf")
        assertEquals("Dice hola", m.verImagen("¿Qué es?", byteArrayOf(1)))
        assertEquals(listOf(null, File("/x/mmproj.gguf")), proyectores)
        assertEquals(false, procesos[0].vivo)
        assertEquals(true, procesos[1].vivo)
    }

    @Test fun verImagenSinModeloDiceQueFalta() = runBlocking {
        try {
            motor(modelo = null, proyector = { File("/x/mmproj.gguf") }).verImagen("¿Qué es?", byteArrayOf(1))
            fail("debía faltar el modelo")
        } catch (e: MotorNoDisponible) {
            assertEquals(MENSAJE_SIN_MODELO, e.message)
        }
    }

    @Test fun errorDelServidorDiceElMotivo() = runBlocking {
        servidor.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/health" -> MockResponse().setBody("{\"status\":\"ok\"}")
                else -> MockResponse().setResponseCode(400)
                    .setBody("{\"error\":{\"code\":400,\"message\":\"Multimodal data provided, but model does not support multimodal requests.\"}}")
            }
        }
        try {
            motor(proyector = { File("/x/mmproj.gguf") }).verImagen("¿Qué es?", byteArrayOf(1))
            fail("debía fallar")
        } catch (e: MotorNoDisponible) {
            assertTrue(e.message, e.message!!.contains("does not support multimodal"))
        }
    }

    /** llama-server inventa la marca de la imagen al azar en cada arranque si no se la fija (LLAMA_MEDIA_MARKER). */
    @Test fun elServidorUsaLaMismaMarcaQueElPrompt() {
        assertEquals(MARCA_IMAGEN, entornoServidor("k")["LLAMA_MEDIA_MARKER"])
    }
}
