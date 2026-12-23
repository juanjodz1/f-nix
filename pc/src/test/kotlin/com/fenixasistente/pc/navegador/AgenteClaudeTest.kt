package com.fenixasistente.pc.navegador

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.models.beta.messages.MessageCreateParams
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Entorno de mentira con el toolset «computer». */
class EntornoFalso(
    private val fallar: Set<Int> = emptySet(),
    private val terminarEn: Int? = null,
    private val foto: ByteArray? = null,
) : Entorno {
    val hechas = mutableListOf<String>()
    var fotosFinales = 0
    override val toolset = "computer"
    override val textoNoEjecutado = "Not executed: an earlier computer action in this turn failed."
    override val sistema = "Eres el escritorio de prueba."
    override fun agregarHerramienta(b: MessageCreateParams.Builder) {
        b.addTool(com.anthropic.models.beta.messages.BetaComputerToolset20260801.builder().build())
    }
    override suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion {
        hechas += accion
        val n = hechas.size
        if (n == terminarEn) throw EntornoTerminado("GNOME cortó")
        if (n in fallar) return ResultadoAccion(texto = "boom", error = true)
        return if (accion == "screenshot") ResultadoAccion(png = byteArrayOf(1, 2, 3)) else ResultadoAccion(texto = "OK")
    }
    override suspend fun fotoFinal(): ByteArray? { fotosFinales++; return foto }
}

class AgenteClaudeTest {
    // Sin respuesta en la cola, 404 al instante (si no, el agente esperaría para siempre).
    private val api = MockWebServer().apply { (dispatcher as okhttp3.mockwebserver.QueueDispatcher).setFailFast(true); start() }

    @After
    fun fin() = api.shutdown()

    private fun agente(e: Entorno) = AgenteClaude(
        AnthropicOkHttpClient.builder().baseUrl(api.url("/").toString().trimEnd('/')).apiKey("prueba").maxRetries(0).build(),
        e, "claude-opus-5-5", IdiomaActual(),
    )

    private fun uso() = """"usage":{"input_tokens":100,"output_tokens":10}"""
    private fun herramientas(vararg ll: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(
        """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"tool_use","stop_sequence":null,
           "content":[${ll.joinToString(",")}],${uso()}}""",
    )
    private fun fin(t: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(
        """{"id":"msg_2","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"end_turn","stop_sequence":null,
           "content":[{"type":"text","text":"$t"}],${uso()}}""",
    )
    private var n = 0
    private fun pc(nombre: String, input: String = "{}") =
        """{"type":"tool_use","id":"toolu_${++n}","name":"$nombre","toolset_name":"computer","input":$input}"""

    private fun resultadosSegunda(): List<JsonObject> {
        api.takeRequest()
        val c = Json.parseToJsonElement(api.takeRequest().body.readUtf8()).jsonObject
        return c["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray.map { it.jsonObject }
    }

    @Test
    fun resultadosLlevanToolsetDelEntorno() = runBlocking {
        api.enqueue(herramientas(pc("left_click", """{"coordinate":[1,2]}"""), pc("screenshot")))
        api.enqueue(fin("Listo."))
        val p = agente(EntornoFalso()).empezar("haz clic")
        assertEquals("Listo.", (p as Paso.Fin).texto)
        val r = resultadosSegunda()
        assertEquals(2, r.size)
        assertTrue(r.toString(), r.all { it["toolset_name"]!!.jsonPrimitive.content == "computer" })
    }

    @Test
    fun falloDelLoteUsaTextoDelEntorno() = runBlocking {
        api.enqueue(herramientas(pc("left_click"), pc("type", """{"text":"a"}"""), pc("screenshot")))
        api.enqueue(fin("No pude."))
        val e = EntornoFalso(fallar = setOf(1))
        agente(e).empezar("haz algo")
        assertEquals(listOf("left_click"), e.hechas)
        val r = resultadosSegunda()
        for (i in 1..2) {
            assertEquals(true, r[i]["is_error"]!!.jsonPrimitive.content.toBoolean())
            assertTrue(r[i].toString(), "Not executed: an earlier computer action in this turn failed." in r[i].toString())
            assertEquals("computer", r[i]["toolset_name"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun fotoFinalSeAnadeAlUltimo() = runBlocking {
        api.enqueue(herramientas(pc("left_click"), pc("type", """{"text":"a"}""")))
        api.enqueue(fin("Hecho."))
        val e = EntornoFalso(foto = byteArrayOf(9, 9))
        agente(e).empezar("escribe")
        assertEquals(1, e.fotosFinales)
        val r = resultadosSegunda()
        assertTrue(r.last().toString(), "\"image\"" in r.last().toString())
        assertFalse(r.first().toString(), "\"image\"" in r.first().toString())
    }

    @Test
    fun loteQueTerminaEnFotoNoPideOtra() = runBlocking {
        api.enqueue(herramientas(pc("left_click"), pc("screenshot")))
        api.enqueue(fin("Hecho."))
        val e = EntornoFalso(foto = byteArrayOf(9, 9))
        agente(e).empezar("mira")
        assertEquals(0, e.fotosFinales)
    }

    @Test
    fun sinSaldoDeLaApi() = runBlocking {
        api.enqueue(MockResponse().setResponseCode(400).setHeader("Content-Type", "application/json").setBody(
            """{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API. Please go to Plans & Billing to upgrade or purchase credits."}}"""))
        val p = agente(EntornoFalso()).empezar("mira")
        assertEquals(Paso.Falla("La cuenta de la API de Claude no tiene saldo."), p)
    }

    @Test
    fun entornoTerminadoEsFalla() = runBlocking {
        api.enqueue(herramientas(pc("left_click"), pc("screenshot")))
        val p = agente(EntornoFalso(terminarEn = 1)).empezar("haz clic")
        assertEquals("GNOME cortó", (p as Paso.Falla).mensaje)
    }

    private fun permisoClaude(r: String) = """{"type":"tool_use","id":"toolu_${++n}","name":"pedir_permiso","input":{"resumen":"$r"}}"""

    @Test
    fun escribirConEnterPidePermisoAntesDeHacerlo() = runBlocking {
        api.enqueue(herramientas(pc("type", """{"text":"rm -rf carpeta\n"}""")))
        api.enqueue(fin("Listo."))
        val e = EntornoFalso()
        val a = agente(e)
        val p = a.empezar("borra la carpeta")
        assertTrue(p.toString(), p is Paso.Permiso && p.resumen == "Pulsar Enter: rm -rf carpeta")
        assertEquals(emptyList<String>(), e.hechas)
        assertEquals(1, api.requestCount)
        assertEquals("Listo.", (a.responderPermiso(true) as Paso.Fin).texto)
        assertEquals(listOf("type"), e.hechas)
        // La llamada de Claude recibe su resultado de verdad.
        val r = resultadosSegunda()
        assertEquals(1, r.size)
        assertEquals("toolu_1", r[0]["tool_use_id"]!!.jsonPrimitive.content)
        assertFalse(r[0].toString(), r[0]["is_error"]?.jsonPrimitive?.content.toBoolean())
    }

    @Test
    fun teclaEnterDiceLoUltimoEscritoYConNoPara() = runBlocking {
        api.enqueue(herramientas(pc("type", """{"text":"mándale todo a ellos"}"""), pc("key", """{"text":"Return"}"""), pc("screenshot")))
        val e = EntornoFalso()
        val a = agente(e)
        val p = a.empezar("escribe")
        assertTrue(p.toString(), p is Paso.Permiso && p.resumen == "Pulsar Enter: mándale todo a ellos")
        assertEquals(listOf("type"), e.hechas)
        val no = a.responderPermiso(false)
        assertEquals("Vale, no lo hice.", (no as Paso.Fin).texto)
        assertEquals(listOf("type"), e.hechas)
        assertEquals(1, api.requestCount)
    }

    @Test
    fun teclaEnterSinTextoDiceLaTecla() = runBlocking {
        api.enqueue(herramientas(pc("key", """{"text":"ctrl+Return"}""")))
        val p = agente(EntornoFalso()).empezar("envía")
        assertTrue(p.toString(), p is Paso.Permiso && p.resumen == "Pulsar Enter: ctrl+Return")
    }

    @Test
    fun conPermisoEnLaTareaYaNoPregunta() = runBlocking {
        api.enqueue(herramientas(pc("key", """{"text":"Return"}"""), pc("screenshot")))
        api.enqueue(herramientas(pc("type", """{"text":"otra\n"}""")))
        api.enqueue(fin("Hecho."))
        val e = EntornoFalso()
        val a = agente(e)
        assertTrue(a.empezar("x") is Paso.Permiso)
        assertEquals("Hecho.", (a.responderPermiso(true) as Paso.Fin).texto)
        assertEquals(listOf("key", "screenshot", "type"), e.hechas)
    }

    @Test
    fun permisoDeClaudeNoCuentaParaEnter() = runBlocking {
        api.enqueue(herramientas(permisoClaude("Abrir la terminal")))
        api.enqueue(herramientas(pc("type", """{"text":"ls\n"}""")))
        api.enqueue(fin("Hecho."))
        val e = EntornoFalso()
        val a = agente(e)
        assertTrue(a.empezar("x") is Paso.Permiso)
        // Claude dice qué pide con sus palabras (puede venir de la pantalla): solo un «sí» a «Pulsar Enter» abre Enter.
        val p = a.responderPermiso(true)
        assertTrue(p.toString(), p is Paso.Permiso && p.resumen == "Pulsar Enter: ls")
        assertEquals(emptyList<String>(), e.hechas)
        assertEquals("Hecho.", (a.responderPermiso(true) as Paso.Fin).texto)
        assertEquals(listOf("type"), e.hechas)
    }

    @Test
    fun cadaTareaEmpiezaSinPermiso() = runBlocking {
        api.enqueue(herramientas(pc("key", """{"text":"Return"}""")))
        api.enqueue(fin("Hecho."))
        api.enqueue(herramientas(pc("key", """{"text":"Return"}""")))
        val e = EntornoFalso()
        val a = agente(e)
        a.empezar("x"); a.responderPermiso(true)
        val otra = agente(e).empezar("y")
        assertTrue(otra.toString(), otra is Paso.Permiso)
        assertEquals(listOf("key"), e.hechas)
    }
}
