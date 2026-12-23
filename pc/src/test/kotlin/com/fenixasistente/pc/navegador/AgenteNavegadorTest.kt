package com.fenixasistente.pc.navegador

import com.anthropic.client.okhttp.AnthropicOkHttpClient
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
import org.junit.Assert.assertTrue
import org.junit.Test

/** Navegador de mentira: apunta cada acción y falla en las que se le digan. */
class NavegadorFalso(private val fallar: Set<Int> = emptySet(), private val cerradoEn: Int? = null) : Navegador {
    val hechas = mutableListOf<String>()
    var cerrado = false
    override suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion {
        hechas += accion
        val n = hechas.size
        if (n == cerradoEn) return ResultadoAccion(texto = CERRADO, error = true)
        if (n in fallar) return ResultadoAccion(texto = "Error: falló", error = true)
        return when (accion) {
            "screenshot" -> ResultadoAccion(png = byteArrayOf(1, 2, 3))
            "navigate" -> ResultadoAccion(texto = "Navigated", pestanas = listOf(Pestana("tab-1", "Menú", "https://x.co", true)))
            else -> ResultadoAccion(texto = "ok $accion")
        }
    }
    override fun cerrar() { cerrado = true }
}

class AgenteNavegadorTest {
    // Sin respuesta en la cola, 404 al instante (si no, el agente esperaría para siempre).
    private val api = MockWebServer().apply { (dispatcher as okhttp3.mockwebserver.QueueDispatcher).setFailFast(true); start() }

    @After
    fun fin() = api.shutdown()

    private fun cliente() = AnthropicOkHttpClient.builder()
        .baseUrl(api.url("/").toString().trimEnd('/'))
        .apiKey("prueba")
        .maxRetries(0)
        .build()

    private fun agente(nav: Navegador, max: Int = 40) =
        AgenteNavegador(cliente(), nav, "claude-opus-5-5", IdiomaActual(), max)

    private fun uso() = """"usage":{"input_tokens":100,"output_tokens":10}"""

    private fun herramientas(vararg llamadas: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(
        """{"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"tool_use","stop_sequence":null,
           "content":[{"type":"text","text":"Voy."},${llamadas.joinToString(",")}],${uso()}}""",
    )

    private fun fin(texto: String, razon: String = "end_turn") = MockResponse().setHeader("Content-Type", "application/json").setBody(
        """{"id":"msg_2","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"$razon","stop_sequence":null,
           "content":[{"type":"text","text":"$texto"}],${uso()}}""",
    )

    private var n = 0
    private fun nav(nombre: String, input: String = "{}") =
        """{"type":"tool_use","id":"toolu_${++n}","name":"$nombre","toolset_name":"browser","input":$input}"""
    private fun permiso(resumen: String) =
        """{"type":"tool_use","id":"toolu_${++n}","name":"pedir_permiso","input":{"resumen":"$resumen"}}"""

    private fun cuerpo(i: Int): JsonObject {
        val r = generateSequence { api.takeRequest() }.take(i + 1).last()
        return Json.parseToJsonElement(r.body.readUtf8()).jsonObject
    }

    private fun resultados(c: JsonObject) =
        c["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun terminaConTextoFinal() = runBlocking {
        api.enqueue(herramientas(nav("navigate", """{"url":"x.co"}"""), nav("read_page")))
        api.enqueue(fin("El menú está abierto."))
        val f = NavegadorFalso()
        val p = agente(f).empezar("abre el menú")
        assertTrue(p.toString(), p is Paso.Fin)
        assertEquals("El menú está abierto.", (p as Paso.Fin).texto)
        assertEquals(listOf("navigate", "read_page"), f.hechas)
        api.takeRequest()
        val r = resultados(Json.parseToJsonElement(api.takeRequest().body.readUtf8()).jsonObject)
        assertEquals(2, r.size)
        assertTrue(r.all { it["type"]!!.jsonPrimitive.content == "tool_result" && it["toolset_name"]!!.jsonPrimitive.content == "browser" })
    }

    @Test
    fun primeraFallaCortaLaVuelta() = runBlocking {
        api.enqueue(herramientas(nav("navigate"), nav("left_click"), nav("type", """{"text":"a"}""")))
        api.enqueue(fin("No pude."))
        val f = NavegadorFalso(fallar = setOf(2))
        agente(f).empezar("haz algo")
        assertEquals(listOf("navigate", "left_click"), f.hechas)
        api.takeRequest()
        val r = resultados(Json.parseToJsonElement(api.takeRequest().body.readUtf8()).jsonObject)
        assertEquals(true, r[2]["is_error"]!!.jsonPrimitive.content.toBoolean())
        assertTrue(r[2].toString(), "Not executed: an earlier action in this turn failed." in r[2].toString())
    }

    @Test
    fun pideYUsaPermiso() = runBlocking {
        api.enqueue(herramientas(nav("navigate"), permiso("Enviar el formulario"), nav("left_click")))
        api.enqueue(fin("Enviado."))
        val f = NavegadorFalso()
        val a = agente(f)
        val p = a.empezar("envía el formulario")
        assertEquals("Enviar el formulario", (p as Paso.Permiso).resumen)
        assertEquals(listOf("navigate"), f.hechas)
        val p2 = a.responderPermiso(true)
        assertEquals(listOf("navigate", "left_click"), f.hechas)
        assertEquals("Enviado.", (p2 as Paso.Fin).texto)
    }

    @Test
    fun permisoNegadoPara() = runBlocking {
        api.enqueue(herramientas(permiso("Pagar")))
        val f = NavegadorFalso()
        val a = agente(f)
        a.empezar("compra")
        val p = a.responderPermiso(false)
        assertTrue(p is Paso.Fin)
        assertEquals(1, api.requestCount)
        assertTrue(f.hechas.isEmpty())
    }

    @Test
    fun paraEnElTope() = runBlocking {
        repeat(3) { api.enqueue(herramientas(nav("screenshot"))) }
        api.enqueue(fin("Abrí el juego y moví dos fichas; faltó ganar."))
        val p = agente(NavegadorFalso(), max = 3).empezar("juega")
        assertTrue(p.toString(), p is Paso.Tope)
        val t = (p as Paso.Tope).texto
        assertTrue(t, "Abrí el juego y moví dos fichas; faltó ganar." in t)
        assertTrue(t, "Voy." !in t)
        assertEquals(4, api.requestCount)
        val ultimo = cuerpo(3)
        assertEquals("none", ultimo["tool_choice"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun topeSinResumenDiceSoloElLimite() = runBlocking {
        repeat(2) { api.enqueue(herramientas(nav("screenshot"))) }
        api.enqueue(MockResponse().setResponseCode(500).setBody("{}"))
        val p = agente(NavegadorFalso(), max = 2).empezar("juega")
        assertTrue(p.toString(), p is Paso.Tope)
        assertEquals("Llegué al límite de pasos sin terminar.", (p as Paso.Tope).texto)
    }

    @Test
    fun rechazoNoEjecuta() = runBlocking {
        api.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
            """{"id":"m","type":"message","role":"assistant","model":"claude-opus-5-5","stop_reason":"refusal","stop_sequence":null,
               "content":[${nav("navigate")}],${uso()}}""",
        ))
        val f = NavegadorFalso()
        val p = agente(f).empezar("algo")
        assertTrue(p.toString(), p is Paso.Falla)
        assertTrue(f.hechas.isEmpty())
    }

    @Test
    fun claveRechazada() = runBlocking {
        api.enqueue(MockResponse().setResponseCode(401).setHeader("Content-Type", "application/json")
            .setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""))
        val p = agente(NavegadorFalso()).empezar("algo")
        assertTrue(p.toString(), p is Paso.Falla && "rechazó la clave" in p.mensaje)
    }

    @Test
    fun ventanaCerradaPara() = runBlocking {
        api.enqueue(herramientas(nav("navigate"), nav("read_page")))
        val p = agente(NavegadorFalso(cerradoEn = 1)).empezar("algo")
        assertTrue(p.toString(), p is Paso.Falla && "Cerraste el navegador" in p.mensaje)
        assertEquals(1, api.requestCount)
    }

    @Test
    fun peticionLlevaModeloToolsetYRespaldo() = runBlocking {
        api.enqueue(fin("Listo."))
        agente(NavegadorFalso()).empezar("algo")
        val r = api.takeRequest()
        val c = r.body.readUtf8()
        assertTrue(c, "\"model\":\"claude-opus-5-5\"" in c)
        assertTrue(c, "\"type\":\"browser_toolset_20260801\"" in c)
        assertTrue(c, "\"fallbacks\":\"default\"" in c)
        assertTrue(c, "\"effort\":\"high\"" in c)
        assertTrue(r.getHeader("anthropic-beta")!!, "server-side-fallback-2026-07-01" in r.getHeader("anthropic-beta")!!)
    }

    @Test
    fun costoOpus() {
        assertEquals(6.0, costoUsd("claude-opus-5-5", 1_000_000, 0, 0, 100_000), 0.001)
        assertEquals(3.0, costoUsd("claude-sonnet-5-5", 1_000_000, 0, 0, 100_000), 0.001)
    }

    @Test
    fun enterEnElNavegadorTambienPidePermiso() = runBlocking {
        api.enqueue(herramientas(nav("type", """{"text":"hola jefe"}"""), nav("key", """{"text":"Enter"}""")))
        api.enqueue(fin("Enviado."))
        val navegador = NavegadorFalso()
        val a = agente(navegador)
        val p = a.empezar("escribe")
        assertTrue(p.toString(), p is Paso.Permiso && p.resumen == "Pulsar Enter: hola jefe")
        assertEquals(listOf("type"), navegador.hechas)
        assertEquals("Enviado.", (a.responderPermiso(true) as Paso.Fin).texto)
        assertEquals(listOf("type", "key"), navegador.hechas)
    }
}
