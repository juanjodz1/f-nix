package com.fenixasistente.pc.navegador

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.correo.CLAUDE_CLAVE
import com.fenixasistente.pc.correo.Llavero
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HerramientaNavegadorTest {
    private val api = MockWebServer().apply { start() }
    private val nav = NavegadorFalso()
    private var claveUsada: String? = null

    @After fun fin() = api.shutdown()

    private fun herramienta(clave: String? = "sk-ant-prueba") = HerramientaNavegador(
        object : Llavero { override suspend fun leer(servicio: String) = if (servicio == CLAUDE_CLAVE) clave else null },
        IdiomaActual(), { "claude-opus-5-5" },
    ) { k, modelo ->
        claveUsada = k
        val c = AnthropicOkHttpClient.builder().baseUrl(api.url("/").toString().trimEnd('/')).apiKey(k!!).maxRetries(0).build()
        AgenteNavegador(c, nav, modelo, IdiomaActual(), 3)
    }

    private fun json(cuerpo: String, codigo: Int = 200) = MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)
    private fun respuesta(razon: String, contenido: String) = json(
        """{"id":"m","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"$razon","stop_sequence":null,
           "content":[$contenido],"usage":{"input_tokens":1000000,"output_tokens":0}}""",
    )
    private fun texto(t: String) = """{"type":"text","text":"$t"}"""
    private fun permiso(r: String) = """{"type":"tool_use","id":"toolu_p","name":"pedir_permiso","input":{"resumen":"$r"}}"""
    private val tarea = JsonObject(mapOf("tarea" to JsonPrimitive("juega 2048")))

    @Test fun sinClaveExplicaElScript() = runBlocking {
        val r = herramienta(clave = null).ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Error && "configurar-claude.fish" in r.mensaje)
        assertEquals(0, api.requestCount)
    }

    @Test fun finDiceTextoYCosto() = runBlocking {
        api.enqueue(respuesta("end_turn", texto("Gané 2048.")))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok && r.texto.startsWith("Gané 2048.") && "US$ 4.00" in r.texto)
        // El resumen de Claude puede traer texto de la página: se dice tal cual, pero marca la conversación.
        assertTrue((r as ResultadoHerramienta.Ok).ajeno)
        assertEquals("sk-ant-prueba", claveUsada)
    }

    @Test fun permisoDaConfirmar() = runBlocking {
        api.enqueue(respuesta("tool_use", permiso("Enviar el formulario")))
        api.enqueue(respuesta("end_turn", texto("Enviado.")))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Confirmar)
        val a = (r as ResultadoHerramienta.Confirmar).accion
        assertEquals("Enviar el formulario", a.resumen)
        // El resumen lo escribió Claude (puede venir de la página): la tarjeta marca la conversación.
        assertTrue(a.ajeno)
        assertTrue(a.lectura, "Enviar el formulario" in a.lectura)
        assertTrue(a.ejecutar().startsWith("Enviado."))
        assertEquals(2, api.requestCount)
        assertEquals(null, a.siguiente())
    }

    @Test fun permisoEncadenado() = runBlocking {
        api.enqueue(respuesta("tool_use", permiso("Iniciar sesión")))
        api.enqueue(respuesta("tool_use", permiso("Pagar")))
        val a = (herramienta().ejecutar(tarea) as ResultadoHerramienta.Confirmar).accion
        a.ejecutar()
        assertEquals("Pagar", a.siguiente()?.resumen)
    }

    @Test fun falla401DaError() = runBlocking {
        api.enqueue(json("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}""", 401))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Error && "rechazó la clave" in r.mensaje)
    }

    @Test fun topeDiceLimite() = runBlocking {
        repeat(3) { api.enqueue(respuesta("tool_use", """{"type":"tool_use","id":"toolu_$it","name":"screenshot","toolset_name":"browser","input":{}}""")) }
        api.enqueue(respuesta("end_turn", texto("Abrí la página; faltó jugar.")))
        val r = herramienta().ejecutar(tarea)
        assertTrue(r.toString(), r is ResultadoHerramienta.Ok && "límite" in r.texto && "listo" !in r.texto.lowercase())
        assertTrue((r as ResultadoHerramienta.Ok).ajeno)
    }

    /** Agente de mentira (como AgenteCodigo): no cobra y anota si se cerró. */
    private class AgenteFalso(private val pasos: ArrayDeque<Paso>) : Agente {
        var cerrado = 0
        var respuestas = mutableListOf<Boolean>()
        override suspend fun empezar(tarea: String) = pasos.removeFirst()
        override suspend fun responderPermiso(si: Boolean): Paso { respuestas += si; return pasos.removeFirst() }
        override suspend fun cerrar() { cerrado++ }
    }

    private var llaveroLeido = 0
    private fun conCodigo(agente: AgenteFalso, usarClave: Boolean = false, clave: String? = null) = HerramientaNavegador(
        object : Llavero { override suspend fun leer(servicio: String): String? { llaveroLeido++; return clave } },
        IdiomaActual(), { "claude-opus-5-5" }, { usarClave },
    ) { k, _ -> claveUsada = k; agente }

    @Test fun resumenEsAjeno() = runBlocking {
        val agente = AgenteFalso(ArrayDeque(listOf(Paso.Fin("El dólar está a 4000.", 0.0))))
        val r = conCodigo(agente).ejecutar(tarea)
        // Con el plan de Juan no hay costo que decir.
        assertEquals(ResultadoHerramienta.Ok("El dólar está a 4000.", ajeno = true), r)
        assertEquals(1, agente.cerrado)
    }

    @Test fun sinClaveApiNoPideLaClave() = runBlocking {
        val agente = AgenteFalso(ArrayDeque(listOf(Paso.Permiso("Pagar", 0.0), Paso.Fin("Vale, no lo hice.", 0.0))))
        val r = conCodigo(agente).ejecutar(tarea)
        assertEquals(0, llaveroLeido)
        assertEquals(null, claveUsada)
        val a = (r as ResultadoHerramienta.Confirmar).accion
        assertTrue(a.ajeno)
        a.alCancelar()
        assertEquals(listOf(false), agente.respuestas)
        assertEquals(1, agente.cerrado)
    }

    @Test fun conClaveApiUsaElCaminoDeHoy() = runBlocking {
        val agente = AgenteFalso(ArrayDeque(listOf(Paso.Fin("Hecho.", 0.0))))
        assertTrue(conCodigo(agente, usarClave = true, clave = null).ejecutar(tarea).let { it is ResultadoHerramienta.Error && "configurar-claude.fish" in it.mensaje })
        conCodigo(agente, usarClave = true, clave = "clave-de-mentira").ejecutar(tarea)
        assertEquals("clave-de-mentira", claveUsada)
        assertEquals(2, llaveroLeido)
    }
}
