package com.fenixasistente.pc.escritorio

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.correo.CLAUDE_CLAVE
import com.fenixasistente.pc.correo.Llavero
import com.fenixasistente.pc.navegador.AgenteClaude
import com.fenixasistente.pc.navegador.EntornoFalso
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HerramientaEscritorioTest {
    private val api = MockWebServer().apply { start() }
    private val escena = EscenaFalsa()
    private val ce = ControlEscritorio(escena)
    private var control: Control = ControlFalso()
    private var soltado = 0
    private var entorno: com.fenixasistente.pc.navegador.Entorno = EntornoFalso()

    @After fun fin() = api.shutdown()

    private fun herramienta() = HerramientaEscritorio(
        object : Llavero { override suspend fun leer(servicio: String) = if (servicio == CLAUDE_CLAVE) "sk-ant-prueba" else null },
        IdiomaActual(), { "claude-opus-5-5" }, ce,
    ) { k, modelo ->
        val c = AnthropicOkHttpClient.builder().baseUrl(api.url("/").toString().trimEnd('/')).apiKey(k!!).maxRetries(0).build()
        TareaEscritorio(control, AgenteClaude(c, entorno, modelo, IdiomaActual(), 3)) { soltado++ }
    }

    private fun respuesta(razon: String, contenido: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(
        """{"id":"m","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"$razon","stop_sequence":null,
           "content":[$contenido],"usage":{"input_tokens":1000000,"output_tokens":0}}""",
    )
    private fun texto(t: String) = """{"type":"text","text":"$t"}"""
    private fun permiso(r: String) = """{"type":"tool_use","id":"toolu_p","name":"pedir_permiso","input":{"resumen":"$r"}}"""
    private val tarea = JsonObject(mapOf("tarea" to JsonPrimitive("usa el escritorio para abrir la calculadora")))

    @Test fun permisoNegadoNoLlamaAClaude() = runBlocking {
        control = object : Control by ControlFalso() { override suspend fun abrir() = AperturaControl.Negada }
        val r = herramienta().ejecutar(tarea)
        assertEquals(ResultadoHerramienta.Error("Necesito tu permiso de GNOME para usar el ratón y el teclado."), r)
        assertEquals(0, api.requestCount)
    }

    @Test fun finCierraYDiceCosto() = runBlocking {
        api.enqueue(respuesta("end_turn", texto("Abrí la calculadora.")))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok && r.texto.startsWith("Abrí la calculadora.") && "US$ 4.00" in r.texto)
        // La frase de Claude se dice tal cual: no pasa por el modelo local (que puede no estar cargado).
        assertTrue(!(r as ResultadoHerramienta.Ok).externo)
        assertTrue(r.ajeno)
        assertTrue((control as ControlFalso).cerrado)
        assertEquals(1, soltado)
        assertTrue(escena.eventos.containsAll(listOf("sinBarra", "esconder(false)", "escuchar(false)")))
    }

    @Test fun permisoPausaEscucha() = runBlocking {
        api.enqueue(respuesta("tool_use", permiso("Borrar el archivo")))
        api.enqueue(respuesta("end_turn", texto("Borrado.")))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Confirmar)
        assertTrue((r as ResultadoHerramienta.Confirmar).accion.ajeno)
        assertEquals("escuchar(false)", escena.eventos.last())
        assertTrue("sinBarra" !in escena.eventos)
        val dicho = (r as ResultadoHerramienta.Confirmar).accion.ejecutar()
        assertTrue(dicho, dicho.startsWith("Borrado."))
        assertTrue(escena.eventos.toString(), "escuchar(true)" in escena.eventos.dropWhile { it != "escuchar(false)" })
        assertTrue((control as ControlFalso).cerrado)
    }

    @Test fun cancelarPermisoCierra() = runBlocking {
        api.enqueue(respuesta("tool_use", permiso("Borrar el archivo")))
        val r = herramienta().ejecutar(tarea) as ResultadoHerramienta.Confirmar
        r.accion.alCancelar()
        assertTrue((control as ControlFalso).cerrado)
        assertEquals(1, api.requestCount)
    }

    @Test fun excepcionDelEntornoCierra() = runBlocking {
        entorno = object : com.fenixasistente.pc.navegador.Entorno by EntornoFalso() {
            override suspend fun ejecutar(accion: String, entrada: JsonObject): com.fenixasistente.pc.navegador.ResultadoAccion =
                throw IllegalStateException("la sesión de GNOME se cerró")
        }
        api.enqueue(respuesta("tool_use", """{"type":"tool_use","id":"toolu_1","name":"left_click","toolset_name":"computer","input":{"coordinate":[1,2]}}"""))
        val r = try { herramienta().ejecutar(tarea) } catch (e: IllegalStateException) { null }
        assertTrue((control as ControlFalso).cerrado)
        assertTrue(escena.eventos.toString(), escena.eventos.containsAll(listOf("sinBarra", "esconder(false)")))
        assertTrue(r.toString(), r is ResultadoHerramienta.Error)
    }

    @Test fun pararMientrasClaudePiensaEsInmediato() = runBlocking {
        api.enqueue(respuesta("end_turn", texto("tarde")).setHeadersDelay(5, java.util.concurrent.TimeUnit.SECONDS))
        val inicio = System.currentTimeMillis()
        val r = kotlinx.coroutines.coroutineScope {
            val d = this.async(kotlinx.coroutines.Dispatchers.Default) { herramienta().ejecutar(tarea) }
            kotlinx.coroutines.delay(500)
            ce.parar()
            d.await()
        }
        val ms = System.currentTimeMillis() - inicio
        assertEquals(ResultadoHerramienta.Ok("Paré."), r)
        assertTrue("tardó $ms ms", ms < 2500)
        assertTrue((control as ControlFalso).cerrado)
    }

    @Test fun preguntaSinSignosDobles() = runBlocking {
        api.enqueue(respuesta("tool_use", permiso("El juego no está instalado. ¿Lo instalo desde Flathub?")))
        val r = herramienta().ejecutar(tarea) as ResultadoHerramienta.Confirmar
        assertTrue(r.accion.lectura, "??" !in r.accion.lectura)
        r.accion.alCancelar()
    }

    private class AgenteFalso(private val pasos: ArrayDeque<com.fenixasistente.pc.navegador.Paso>) : com.fenixasistente.pc.navegador.Agente {
        var cerrado = 0
        override suspend fun empezar(tarea: String) = pasos.removeFirst()
        override suspend fun responderPermiso(si: Boolean) = pasos.removeFirst()
        override suspend fun cerrar() { cerrado++ }
    }

    @Test fun conCodigoNoPideClaveYResumenEsAjeno() = runBlocking {
        val agente = AgenteFalso(ArrayDeque(listOf(com.fenixasistente.pc.navegador.Paso.Fin("Abrí la calculadora.", 0.0))))
        var leido = 0
        var claveUsada: String? = "?"
        val h = HerramientaEscritorio(
            object : Llavero { override suspend fun leer(servicio: String): String? { leido++; return null } },
            IdiomaActual(), { "claude-opus-5-5" }, ce, { false },
        ) { k, _ -> claveUsada = k; TareaEscritorio(control, agente) { soltado++ } }
        val r = h.ejecutar(tarea)
        assertEquals(ResultadoHerramienta.Ok("Abrí la calculadora.", ajeno = true), r)
        assertEquals(0, leido)
        assertEquals(null, claveUsada)
        assertEquals(1, agente.cerrado)
        assertTrue((control as ControlFalso).cerrado)
    }
}
