package com.fenixasistente.pc.agente

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64
import java.util.concurrent.TimeUnit

class ServidorMcpTest {

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cliente = HttpClient.newHttpClient()
    private val png = byteArrayOf(1, 2, 3, 4, 5)
    private val permiso = CompletableDeferred<String>()
    private val entrada = CompletableDeferred<Unit>()
    private val cancelada = CompletableDeferred<Unit>()
    private val vacio = buildJsonObject { put("type", "object") }

    private fun herramienta(nombre: String, hacer: suspend (JsonObject) -> RespuestaMcp) =
        HerramientaMcp(nombre, "Descripción de $nombre", vacio, hacer)

    private val servidor = ServidorMcp(
        listOf(
            herramienta("eco") { a -> RespuestaMcp(listOf(ContenidoMcp.Texto("eco: ${a["texto"]?.jsonPrimitive?.content}"))) },
            herramienta("foto") { RespuestaMcp(listOf(ContenidoMcp.Imagen(png))) },
            herramienta("rota") { error("se rompió la cosa") },
            herramienta("espera") {
                entrada.complete(Unit)
                RespuestaMcp(listOf(ContenidoMcp.Texto(permiso.await())))
            },
            herramienta("eterna") {
                entrada.complete(Unit)
                try {
                    awaitCancellation()
                } catch (e: CancellationException) {
                    cancelada.complete(Unit)
                    throw e
                }
            },
        ),
        alcance,
        latidoMs = 50,
    )
    private var puerto = 0

    @Before
    fun antes() {
        puerto = servidor.arrancar()
    }

    @After
    fun despues() {
        servidor.cerrar()
        alcance.cancel()
    }

    private fun peticion(
        cuerpo: String?, metodo: String = "POST", autorizacion: String? = "Bearer ${servidor.clave}", ruta: String = "/mcp",
    ): HttpRequest {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$puerto$ruta"))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
        autorizacion?.let { b.header("Authorization", it) }
        val publicador = cuerpo?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody()
        return b.method(metodo, publicador).build()
    }

    private fun enviar(peticion: HttpRequest): HttpResponse<String> =
        cliente.sendAsync(peticion, HttpResponse.BodyHandlers.ofString()).get(10, TimeUnit.SECONDS)

    private fun rpc(metodo: String, params: String = "{}", id: Int = 1) =
        """{"jsonrpc":"2.0","id":$id,"method":"$metodo","params":$params}"""

    private fun llamar(metodo: String, params: String = "{}"): JsonObject {
        val r = enviar(peticion(rpc(metodo, params)))
        assertEquals(200, r.statusCode())
        assertTrue(r.headers().firstValue("Content-Type").get().startsWith("application/json"))
        return Json.parseToJsonElement(r.body()).jsonObject
    }

    private fun resultado(metodo: String, params: String = "{}") = llamar(metodo, params)["result"]!!.jsonObject

    private fun JsonElement.texto(campo: String) = jsonObject[campo]!!.jsonPrimitive.content

    private fun codigoError(r: JsonObject) = r["error"]!!.jsonObject["code"]!!.jsonPrimitive.int

    @Test
    fun sinClaveDa401() {
        for (metodo in listOf("POST", "GET", "DELETE")) {
            val r = enviar(peticion(rpc("tools/list"), metodo, autorizacion = null))
            assertEquals(metodo, 401, r.statusCode())
            assertEquals("", r.body())
        }
        assertEquals(401, enviar(peticion(rpc("ping"), autorizacion = null, ruta = "/otra")).statusCode())
    }

    @Test
    fun claveEquivocadaDa401() {
        assertEquals(401, enviar(peticion(rpc("tools/list"), autorizacion = "Bearer ${"0".repeat(64)}")).statusCode())
        assertEquals(401, enviar(peticion(rpc("tools/list"), autorizacion = servidor.clave)).statusCode())
        assertEquals(401, enviar(peticion(rpc("tools/list"), autorizacion = "Bearer ${servidor.clave}x")).statusCode())
    }

    @Test
    fun claveAleatoriaDe32BytesEnHex() {
        assertTrue(servidor.clave.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(servidor.clave, ServidorMcp(emptyList(), alcance).clave)
    }

    @Test
    fun escuchaSoloEnLocal() {
        assertEquals("127.0.0.1", servidor.direccion!!.address.hostAddress)
        assertEquals(puerto, servidor.direccion!!.port)
    }

    @Test
    fun initializeYToolsList() {
        val inicio = enviar(peticion(rpc("initialize", """{"protocolVersion":"2025-03-26","capabilities":{}}""")))
        assertEquals(200, inicio.statusCode())
        assertFalse("sin sesiones", inicio.headers().firstValue("Mcp-Session-Id").isPresent)
        val r = Json.parseToJsonElement(inicio.body()).jsonObject["result"]!!.jsonObject
        assertEquals("2025-03-26", r.texto("protocolVersion"))
        assertTrue("tools" in r["capabilities"]!!.jsonObject)
        assertEquals("fenix", r["serverInfo"]!!.texto("name"))

        val herramientas = resultado("tools/list")["tools"]!!.jsonArray
        assertEquals(listOf("eco", "foto", "rota", "espera", "eterna"), herramientas.map { it.texto("name") })
        assertEquals("Descripción de eco", herramientas[0].texto("description"))
        assertEquals(vacio, herramientas[0].jsonObject["inputSchema"])
    }

    @Test
    fun versionDesconocidaRespondeLaNuestra() {
        assertEquals("2025-06-18", resultado("initialize", """{"protocolVersion":"1999-01-01"}""").texto("protocolVersion"))
        assertEquals("2025-06-18", resultado("initialize").texto("protocolVersion"))
    }

    @Test
    fun pingYCabeceraDeSesionAjena() {
        val p = HttpRequest.newBuilder(peticion(rpc("ping")), { _, _ -> true })
            .header("Mcp-Session-Id", "cualquiera").header("MCP-Protocol-Version", "2025-06-18").build()
        val r = enviar(p)
        assertEquals(200, r.statusCode())
        assertEquals(JsonObject(emptyMap()), Json.parseToJsonElement(r.body()).jsonObject["result"])
    }

    @Test
    fun toolsCallTexto() {
        val r = llamar("tools/call", """{"name":"eco","arguments":{"texto":"hola ñ 🐦"}}""")
        assertEquals("2.0", r.texto("jsonrpc"))
        assertEquals(1, r["id"]!!.jsonPrimitive.int)
        val res = r["result"]!!.jsonObject
        assertFalse(res["isError"]!!.jsonPrimitive.boolean)
        val contenido = res["content"]!!.jsonArray.single()
        assertEquals("text", contenido.texto("type"))
        assertEquals("eco: hola ñ 🐦", contenido.texto("text"))
    }

    @Test
    fun toolsCallImagen() {
        val contenido = resultado("tools/call", """{"name":"foto"}""")["content"]!!.jsonArray.single()
        assertEquals("image", contenido.texto("type"))
        assertEquals("image/png", contenido.texto("mimeType"))
        assertArrayEquals(png, Base64.getDecoder().decode(contenido.texto("data")))
    }

    @Test
    fun herramientaQueFallaDaIsError() {
        val res = resultado("tools/call", """{"name":"rota","arguments":{}}""")
        assertTrue(res["isError"]!!.jsonPrimitive.boolean)
        assertTrue("se rompió la cosa" in res["content"]!!.jsonArray.single().texto("text"))
        // El fallo no tira el alcance ni el servidor.
        assertFalse(resultado("tools/call", """{"name":"foto"}""")["isError"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun herramientaDesconocidaDaMenos32602() {
        assertEquals(-32602, codigoError(llamar("tools/call", """{"name":"nada"}""")))
    }

    @Test
    fun metodoDesconocidoDaMenos32601() {
        assertEquals(-32601, codigoError(llamar("resources/list")))
    }

    @Test
    fun cuerpoQueNoEsJsonDaMenos32700() {
        val r = enviar(peticion("{no es json"))
        val obj = Json.parseToJsonElement(r.body()).jsonObject
        assertEquals(-32700, codigoError(obj))
        assertEquals(JsonNull, obj["id"])
    }

    @Test
    fun getDa405() {
        assertEquals(405, enviar(peticion(null, "GET")).statusCode())
        assertEquals(405, enviar(peticion(null, "DELETE")).statusCode())
    }

    @Test
    fun otraRutaDa404() {
        assertEquals(404, enviar(peticion(rpc("ping"), ruta = "/mcpx")).statusCode())
    }

    @Test
    fun notificacionDa202() {
        val r = enviar(peticion("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(202, r.statusCode())
        assertEquals("", r.body())
    }

    @Test
    fun loteRespondeArray() {
        val lote = "[${rpc("ping", id = 7)},{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"},${rpc("nada", id = 8)}]"
        val r = Json.parseToJsonElement(enviar(peticion(lote)).body()) as JsonArray
        assertEquals(listOf(7, 8), r.map { it.jsonObject["id"]!!.jsonPrimitive.int })
        assertNull(r[0].jsonObject["error"])
        assertEquals(-32601, codigoError(r[1].jsonObject))
        val soloAvisos = "[{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}]"
        assertEquals(202, enviar(peticion(soloAvisos)).statusCode())
    }

    @Test
    fun llamadaLentaNoBloqueaOtra() {
        val lenta = cliente.sendAsync(
            peticion(rpc("tools/call", """{"name":"espera"}""")), HttpResponse.BodyHandlers.ofString(),
        )
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000) { entrada.await() } }
        val rapida = resultado("tools/call", """{"name":"eco","arguments":{"texto":"ya"}}""")
        assertEquals("eco: ya", rapida["content"]!!.jsonArray.single().texto("text"))
        assertFalse(lenta.isDone)
        permiso.complete("sí")
        assertTrue("sí" in lenta.get(10, TimeUnit.SECONDS).body())
    }

    @Test
    fun unaLlamadaLargaMandaCabecerasYRellenoAntesDeAcabar() {
        val r = cliente.sendAsync(
            peticion(rpc("tools/call", """{"name":"espera"}""")), HttpResponse.BodyHandlers.ofInputStream(),
        ).get(5, TimeUnit.SECONDS)
        assertEquals(200, r.statusCode())
        assertTrue(r.headers().firstValue("Content-Type").get().startsWith("application/json"))
        r.body().use { flujo ->
            assertEquals(' '.code, flujo.read())
            permiso.complete("sí")
            val cuerpo = flujo.readBytes().decodeToString()
            assertTrue("sí" in Json.parseToJsonElement(cuerpo).jsonObject["result"].toString())
        }
    }

    private fun esperar(senal: CompletableDeferred<Unit>) =
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000) { senal.await() } }

    @Test
    fun siElClienteCuelgaSeCancelaLaHerramienta() {
        val cuerpo = rpc("tools/call", """{"name":"eterna"}""")
        Socket("127.0.0.1", puerto).use { s ->
            s.getOutputStream().write(
                ("POST /mcp HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer ${servidor.clave}\r\n" +
                    "Content-Type: application/json\r\nContent-Length: ${cuerpo.length}\r\n\r\n$cuerpo").toByteArray(),
            )
            esperar(entrada)
        }
        esperar(cancelada)
    }

    @Test
    fun avisoDeCancelacionCancelaEsaLlamada() {
        val colgada = cliente.sendAsync(
            peticion(rpc("tools/call", """{"name":"eterna"}""", id = 42)), HttpResponse.BodyHandlers.ofString(),
        )
        esperar(entrada)
        fun aviso(id: String) =
            """{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":$id}}"""
        // Otro id (incluso el mismo número como texto) no la toca.
        assertEquals(202, enviar(peticion(aviso("43"))).statusCode())
        assertEquals(202, enviar(peticion(aviso("\"42\""))).statusCode())
        Thread.sleep(200)
        assertFalse(cancelada.isCompleted)
        assertEquals(202, enviar(peticion(aviso("42"))).statusCode())
        esperar(cancelada)
        val r = Json.parseToJsonElement(colgada.get(5, TimeUnit.SECONDS).body()).jsonObject
        assertEquals(42, r["id"]!!.jsonPrimitive.int)
        assertEquals(-32800, codigoError(r))
    }

    @Test
    fun cuerpoDemasiadoGrandeDa413() {
        val tope = 4 * 1024 * 1024
        assertEquals(200, enviar(peticion(rpc("ping").padEnd(tope))).statusCode())
        assertEquals(413, enviar(peticion(rpc("ping").padEnd(tope + 1))).statusCode())
        assertEquals(401, enviar(peticion(rpc("ping"), autorizacion = null)).statusCode())
    }

    @Test
    fun trasCerrarNoSePuedeVolverAArrancar() {
        servidor.cerrar()
        servidor.cerrar()
        assertTrue(runCatching { servidor.arrancar() }.exceptionOrNull() is IllegalStateException)
        assertNull(servidor.direccion)
    }

    @Test
    fun cerrarSueltaLasLlamadasColgadasYNoCancelaElAlcance() {
        val colgada = cliente.sendAsync(
            peticion(rpc("tools/call", """{"name":"eterna"}""")), HttpResponse.BodyHandlers.ofString(),
        )
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(5_000) { entrada.await() } }
        servidor.cerrar()
        // Se corta o contesta con error, pero no se queda esperando.
        colgada.handle { _, _ -> Unit }.get(5, TimeUnit.SECONDS)
        assertTrue(alcance.coroutineContext[kotlinx.coroutines.Job]!!.isActive)
        assertTrue(runCatching { enviar(peticion(rpc("ping"))) }.isFailure)
    }

    @Test
    fun configClaudeTieneUrlYClave() {
        val fenix = Json.parseToJsonElement(servidor.configClaude()).jsonObject["mcpServers"]!!.jsonObject["fenix"]!!.jsonObject
        assertEquals("http", fenix.texto("type"))
        assertEquals("http://127.0.0.1:$puerto/mcp", fenix.texto("url"))
        assertEquals("Bearer ${servidor.clave}", fenix["headers"]!!.texto("Authorization"))
    }
}
