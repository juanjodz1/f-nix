package com.fenixasistente.pc.agente

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val VERSION_PREFERIDA = "2025-06-18"
private val VERSIONES = setOf(VERSION_PREFERIDA, "2025-03-26", "2024-11-05")

/** Lo más grande que se acepta en una petición; las de Claude son de unos pocos KB. */
private const val MAX_CUERPO = 4 * 1024 * 1024

/**
 * Servidor MCP («streamable HTTP», sin sesiones) para un agente de Claude Code. Solo escucha en
 * 127.0.0.1 y exige la [clave], que es nueva en cada servidor (uno por tarea) y no se escribe en
 * ningún registro. Las herramientas corren en [alcance]; [cerrar] cancela las que sigan en marcha.
 *
 * Una llamada puede tardar minutos (esperando el permiso): las cabeceras salen enseguida y cada
 * [latidoMs] va un espacio, que en JSON no cuenta, para que el cliente no dé la conexión por muerta.
 * Si el cliente cuelga o manda `notifications/cancelled`, la herramienta se cancela.
 * Tras [cerrar] no se puede volver a arrancar.
 */
class ServidorMcp(
    private val herramientas: List<HerramientaMcp>,
    alcance: CoroutineScope,
    private val latidoMs: Long = 10_000,
) {
    val clave: String = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val autorizacion = "Bearer $clave".toByteArray()

    /** Hijo de [alcance]: cerrar el servidor cancela sus llamadas sin tocar lo demás. */
    private val trabajo = SupervisorJob(alcance.coroutineContext[Job])
    private val llamadas = CoroutineScope(alcance.coroutineContext + trabajo)

    @Volatile private var servidor: HttpServer? = null
    @Volatile private var hilos: ExecutorService? = null

    /** Llamadas a herramientas en marcha, por el id de la petición, para poder cancelarlas. */
    private val enCurso = ConcurrentHashMap<JsonElement, Job>()

    /** Dónde escucha (null si no está en marcha). */
    val direccion: InetSocketAddress? get() = servidor?.address

    /** Empieza a escuchar en un puerto libre y lo devuelve. */
    fun arrancar(): Int {
        check(!trabajo.isCancelled) { "El servidor ya se cerró" }
        check(servidor == null) { "El servidor ya está en marcha" }
        val ejecutor = Executors.newCachedThreadPool { r -> Thread(r, "fenix-mcp").apply { isDaemon = true } }
        val http = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        http.executor = ejecutor
        http.createContext("/") { atender(it) }
        http.start()
        hilos = ejecutor
        servidor = http
        return http.address.port
    }

    /** Contenido del archivo de `--mcp-config`. Lleva la clave: hay que guardarlo con modo 600. */
    fun configClaude(): String {
        val puerto = checkNotNull(direccion) { "El servidor no está en marcha" }.port
        return buildJsonObject {
            putJsonObject("mcpServers") {
                putJsonObject("fenix") {
                    put("type", "http")
                    put("url", "http://127.0.0.1:$puerto/mcp")
                    putJsonObject("headers") { put("Authorization", "Bearer $clave") }
                }
            }
        }.toString()
    }

    fun cerrar() {
        trabajo.cancel()
        servidor?.stop(0)
        hilos?.shutdown()
        servidor = null
        hilos = null
    }

    private fun atender(x: HttpExchange) {
        try {
            val cabecera = x.requestHeaders.getFirst("Authorization").orEmpty().toByteArray()
            when {
                !MessageDigest.isEqual(cabecera, autorizacion) -> vacio(x, 401)
                x.requestURI.path != "/mcp" -> vacio(x, 404)
                // Sin flujo GET ni sesiones que borrar.
                x.requestMethod != "POST" -> {
                    x.responseHeaders.set("Allow", "POST")
                    vacio(x, 405)
                }
                else -> post(x)
            }
        } catch (_: IOException) {
            // El cliente colgó (por ejemplo, se mató el proceso de Claude).
        } finally {
            x.close()
        }
    }

    private fun vacio(x: HttpExchange, codigo: Int) = x.sendResponseHeaders(codigo, -1)

    private fun post(x: HttpExchange) {
        val bytes = x.requestBody.readNBytes(MAX_CUERPO + 1)
        if (bytes.size > MAX_CUERPO) return vacio(x, 413)
        val texto = bytes.decodeToString()
        val cuerpo = try {
            Json.parseToJsonElement(texto)
        } catch (_: IllegalArgumentException) {
            return json(x, fallo(JsonNull, -32700, "JSON no válido"))
        }
        val mensajes = if (cuerpo is JsonArray) cuerpo.toList() else listOf(cuerpo)
        if (mensajes.isEmpty()) return json(x, fallo(JsonNull, -32600, "Petición no válida"))

        for (m in mensajes) cancelarSiLoPide(m)

        // Sin método pero con resultado: una respuesta del cliente; como los avisos, no se contesta.
        val pendientes = mensajes.filterNot { m ->
            m is JsonObject && (if ("method" in m) "id" !in m else "result" in m || "error" in m)
        }
        if (pendientes.isEmpty()) return vacio(x, 202)

        fun unir(respuestas: List<JsonObject>): JsonElement =
            if (cuerpo is JsonArray) JsonArray(respuestas) else respuestas.single()

        if (pendientes.none { (it as? JsonObject)?.cadena("method") == "tools/call" }) {
            return json(x, unir(runBlocking { pendientes.map { responder(it) } }))
        }

        x.responseHeaders.set("Content-Type", "application/json")
        x.sendResponseHeaders(200, 0)
        val salida = x.responseBody
        salida.flush()
        val respuesta = llamadas.async { unir(pendientes.map { responder(it) }) }
        // Si el latido no se puede escribir (el cliente colgó) o algo falla, la herramienta no sigue sola.
        try {
            val resultado = runBlocking {
                var r: JsonElement? = null
                while (r == null) {
                    r = esperar(respuesta)
                    if (r == null) {
                        salida.write(' '.code)
                        salida.flush()
                    }
                }
                r
            }
            salida.write(resultado.toString().toByteArray())
        } finally {
            respuesta.cancel() // No hace nada si ya acabó.
        }
    }

    private fun cancelarSiLoPide(mensaje: JsonElement) {
        if (mensaje !is JsonObject || "id" in mensaje || mensaje.cadena("method") != "notifications/cancelled") return
        val id = (mensaje["params"] as? JsonObject)?.get("requestId") ?: return
        enCurso[id]?.cancel()
    }

    /** La respuesta, o null si aún no está tras [latidoMs]. Si se cancela (al cerrar), corta la conexión. */
    private suspend fun esperar(respuesta: Deferred<JsonElement>): JsonElement? = try {
        withTimeoutOrNull(latidoMs) { respuesta.await() }
    } catch (e: CancellationException) {
        throw IOException("Llamada cancelada", e)
    }

    private fun json(x: HttpExchange, cuerpo: JsonElement) {
        val bytes = cuerpo.toString().toByteArray()
        x.responseHeaders.set("Content-Type", "application/json")
        x.sendResponseHeaders(200, bytes.size.toLong())
        x.responseBody.write(bytes)
    }

    private suspend fun responder(mensaje: JsonElement): JsonObject {
        val peticion = mensaje as? JsonObject ?: return fallo(JsonNull, -32600, "Petición no válida")
        val id = peticion["id"] ?: JsonNull
        val metodo = peticion.cadena("method") ?: return fallo(id, -32600, "Petición no válida")
        val params = peticion["params"] as? JsonObject ?: JsonObject(emptyMap())
        return when (metodo) {
            "initialize" -> exito(id, saludo(params.cadena("protocolVersion")))
            "ping" -> exito(id, JsonObject(emptyMap()))
            "tools/list" -> exito(id, lista())
            "tools/call" -> {
                val nombre = params.cadena("name")
                val herramienta = herramientas.firstOrNull { it.nombre == nombre }
                    ?: return fallo(id, -32602, "Herramienta desconocida: $nombre")
                val argumentos = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
                cancelable(id) { llamar(herramienta, argumentos) }
            }
            else -> fallo(id, -32601, "Método desconocido: $metodo")
        }
    }

    /** Corre la llamada en un trabajo propio, que `notifications/cancelled` puede cortar por su [id]. */
    private suspend fun cancelable(id: JsonElement, llamada: suspend () -> JsonObject): JsonObject = coroutineScope {
        val tarea = async { llamada() }
        enCurso[id] = tarea
        try {
            exito(id, tarea.await())
        } catch (e: CancellationException) {
            ensureActive() // Si lo cancelado es todo (cerrar o cliente colgado), no hay a quién contestar.
            fallo(id, -32800, "Llamada cancelada")
        } finally {
            enCurso.remove(id, tarea)
        }
    }

    private fun saludo(pedida: String?) = buildJsonObject {
        put("protocolVersion", pedida?.takeIf { it in VERSIONES } ?: VERSION_PREFERIDA)
        putJsonObject("capabilities") { putJsonObject("tools") {} }
        putJsonObject("serverInfo") {
            put("name", "fenix")
            put("version", "1")
        }
    }

    private fun lista() = buildJsonObject {
        putJsonArray("tools") {
            for (h in herramientas) addJsonObject {
                put("name", h.nombre)
                put("description", h.descripcion)
                put("inputSchema", h.esquema)
            }
        }
    }

    private suspend fun llamar(herramienta: HerramientaMcp, argumentos: JsonObject): JsonObject {
        val respuesta = try {
            herramienta.hacer(argumentos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RespuestaMcp(listOf(ContenidoMcp.Texto(e.message ?: e.javaClass.simpleName)), error = true)
        }
        return buildJsonObject {
            putJsonArray("content") {
                for (c in respuesta.contenido) addJsonObject {
                    when (c) {
                        is ContenidoMcp.Texto -> {
                            put("type", "text")
                            put("text", c.texto)
                        }
                        is ContenidoMcp.Imagen -> {
                            put("type", "image")
                            put("data", Base64.getEncoder().encodeToString(c.png))
                            put("mimeType", "image/png")
                        }
                    }
                }
            }
            put("isError", respuesta.error)
        }
    }

    private fun exito(id: JsonElement, resultado: JsonObject) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", resultado)
    }

    private fun fallo(id: JsonElement, codigo: Int, mensaje: String) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", codigo)
            put("message", mensaje)
        }
    }

    private fun JsonObject.cadena(campo: String): String? = (this[campo] as? JsonPrimitive)?.contentOrNull
}
