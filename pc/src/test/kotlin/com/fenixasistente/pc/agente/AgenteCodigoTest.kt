package com.fenixasistente.pc.agente

import com.anthropic.models.beta.messages.MessageCreateParams
import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.mejora.Fin
import com.fenixasistente.pc.mejora.Lanzador
import com.fenixasistente.pc.mejora.LanzadorReal
import com.fenixasistente.pc.navegador.Entorno
import com.fenixasistente.pc.navegador.EntornoTerminado
import com.fenixasistente.pc.navegador.Paso
import com.fenixasistente.pc.navegador.ResultadoAccion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope as coroutineScopeDe
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ConnectException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/** Escritorio de mentira: anota cada acción con su entrada. */
class EntornoDeTexto(private val terminarCon: String? = null) : Entorno {
    val hechas = mutableListOf<Pair<String, JsonObject>>()
    override val toolset = "computer"
    override val textoNoEjecutado = "Not executed."
    override val sistema = "Eres el escritorio de prueba."
    override fun agregarHerramienta(b: MessageCreateParams.Builder) = Unit
    override suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion {
        if (terminarCon != null) throw EntornoTerminado(terminarCon)
        hechas += accion to entrada
        return if (accion == "screenshot") ResultadoAccion(png = byteArrayOf(1, 2, 3)) else ResultadoAccion(texto = "OK")
    }
}

/** Habla MCP por HTTP con la dirección y la clave del archivo de `--mcp-config`, como haría Claude Code. */
class ClienteMcp(config: File) {
    private val servidor = Json.parseToJsonElement(config.readText()).jsonObject["mcpServers"]!!.jsonObject["fenix"]!!.jsonObject
    val url: String = servidor["url"]!!.jsonPrimitive.content
    val autorizacion: String = servidor["headers"]!!.jsonObject["Authorization"]!!.jsonPrimitive.content
    private val http = HttpClient.newHttpClient()
    @Volatile var id = 0
        private set

    /** Como Claude Code al abandonar una llamada: `notifications/cancelled` con su id. */
    suspend fun cancelar(idPeticion: Int) {
        val cuerpo = buildJsonObject {
            put("jsonrpc", "2.0"); put("method", "notifications/cancelled")
            put("params", buildJsonObject { put("requestId", idPeticion); put("reason", "abandonada") })
        }
        http.sendAsync(
            HttpRequest.newBuilder(URI(url)).header("Authorization", autorizacion).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString())).build(),
            HttpResponse.BodyHandlers.discarding(),
        ).await()
    }

    /** Llama a una herramienta y devuelve el texto de la respuesta (todos los trozos de texto juntos). */
    suspend fun llamar(nombre: String, argumentos: JsonObject = JsonObject(emptyMap())): String {
        val cuerpo = buildJsonObject {
            put("jsonrpc", "2.0"); put("id", ++id); put("method", "tools/call")
            put("params", buildJsonObject { put("name", nombre); put("arguments", argumentos) })
        }
        val r = http.sendAsync(
            HttpRequest.newBuilder(URI(url)).header("Authorization", autorizacion).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString())).build(),
            HttpResponse.BodyHandlers.ofString(),
        ).await()
        val resultado = Json.parseToJsonElement(r.body().trim()).jsonObject["result"]!!.jsonObject
        return resultado["content"]!!.jsonArray.mapNotNull { (it as JsonObject)["text"]?.jsonPrimitive?.content }.joinToString("\n")
    }

    suspend fun lista(): List<String> {
        val r = http.sendAsync(
            HttpRequest.newBuilder(URI(url)).header("Authorization", autorizacion).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""{"jsonrpc":"2.0","id":0,"method":"tools/list"}""")).build(),
            HttpResponse.BodyHandlers.ofString(),
        ).await()
        return Json.parseToJsonElement(r.body().trim()).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
    }
}

/**
 * Un `claude` de mentira: en vez de lanzar un proceso, lee el archivo de `--mcp-config`, llama a las herramientas
 * con [guion] y «sale» con las líneas de stream-json que devuelve el guion.
 */
class ClaudeFalso(
    private val codigo: Int = 0,
    private val guion: suspend ClienteMcp.() -> List<String> = { listOf(resultado("Listo.")) },
) : Lanzador {
    var args: List<String> = emptyList()
    var dir: File? = null
    var entorno: Map<String, String> = emptyMap()
    var config: File? = null
    var textoConfig = ""
    var permisosConfig: String? = null
    var permisosCarpeta: String? = null
    var dirVacio = false
    var cliente: ClienteMcp? = null
    val empezo = CompletableDeferred<Unit>()
    @Volatile var matado = false
    @Volatile var termino = false

    override suspend fun correr(
        args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long, alLinea: (String) -> Unit,
    ): Fin {
        this.args = args; this.dir = dir; this.entorno = entorno
        val c = File(args[args.indexOf("--mcp-config") + 1])
        config = c
        textoConfig = c.readText()
        permisosConfig = PosixFilePermissions.toString(Files.getPosixFilePermissions(c.toPath()))
        permisosCarpeta = PosixFilePermissions.toString(Files.getPosixFilePermissions(c.parentFile.toPath()))
        dirVacio = dir.isDirectory && dir.listFiles().isNullOrEmpty()
        val cl = ClienteMcp(c).also { cliente = it }
        empezo.complete(Unit)
        try {
            val lineas = cl.guion()
            lineas.forEach(alLinea)
            termino = true
            return Fin(codigo, lineas.joinToString("\n"))
        } catch (e: CancellationException) {
            matado = true
            throw e
        }
    }

    companion object {
        fun resultado(texto: String, error: Boolean = false, subtipo: String = "success") = buildJsonObject {
            put("type", "result"); put("subtype", subtipo); put("is_error", error); put("result", texto)
            put("total_cost_usd", 0.25); put("num_turns", 3)
        }.toString()
    }
}

/** Árbol de accesibilidad de mentira para pulsar_elemento. */
class ArbolDePrueba(private val elementos: List<com.fenixasistente.pc.escritorio.Elemento>) : com.fenixasistente.pc.escritorio.ArbolAccesible {
    val pulsados = mutableListOf<Int>()
    override suspend fun leer() = elementos
    override suspend fun pulsar(n: Int) = elementos.any { it.n == n }.also { if (it) pulsados += n }
    override suspend fun enfocar(n: Int) = elementos.any { it.n == n }
}

class AgenteCodigoTest {
    private val raiz = Files.createTempDirectory("agente-codigo-prueba").toFile()
    private var ultimaCarpeta: File? = null

    private fun agente(entorno: Entorno, claude: Lanzador, esperaMs: Long = 60_000) = AgenteCodigo(
        entorno, claude, IdiomaActual(),
        carpetaTemporal = { Files.createTempDirectory(raiz.toPath(), "tarea").toFile().also { ultimaCarpeta = it } },
        entornoHost = mapOf("HOME" to "/home/juan", "PATH" to "/usr/bin", "ANTHROPIC_API_KEY" to "clave-de-mentira"),
        esperaPermisoMs = esperaMs,
    )

    private fun tecla(combo: String) = buildJsonObject { put("combo", combo) }
    private fun escribir(t: String) = buildJsonObject { put("texto", t) }
    private fun permiso(r: String) = buildJsonObject { put("resumen", r) }

    private fun valorDe(args: List<String>, opcion: String) = args[args.indexOf(opcion) + 1]

    @Test fun argumentosSeguros() = runBlocking {
        val claude = ClaudeFalso()
        agente(EntornoDeTexto(), claude).empezar("abre la calculadora")
        val a = claude.args
        assertEquals("claude", a.first())
        assertEquals("", valorDe(a, "--tools"))
        assertTrue("--strict-mcp-config" in a)
        assertTrue("--mcp-config" in a)
        assertEquals("40", valorDe(a, "--max-turns"))
        assertEquals("stream-json", valorDe(a, "--output-format"))
        assertTrue("--verbose" in a)
        assertTrue("--no-session-persistence" in a)
        assertFalse("user" in valorDe(a, "--setting-sources"))
        assertFalse("--bare" in a)
        val permitidas = valorDe(a, "--allowedTools").split(",")
        assertTrue(permitidas.toString(), permitidas.all { it.startsWith("mcp__fenix__") })
        assertTrue("mcp__fenix__pedir_permiso" in permitidas && "mcp__fenix__captura" in permitidas)
        assertTrue(valorDe(a, "--append-system-prompt").contains("pedir_permiso"))
        // La tarea va al final, tras «--»: una tarea que empiece por «-» no se lee como opción.
        assertEquals(listOf("--", "abre la calculadora"), a.takeLast(2))
        // La clave solo está en el archivo de configuración: ni en los argumentos ni en el entorno.
        val clave = claude.cliente!!.autorizacion.removePrefix("Bearer ")
        assertEquals(64, clave.length)
        assertTrue(a.none { clave in it })
        assertTrue(claude.entorno.values.none { clave in it })
        // Sin clave de API heredada (usaría la API pagada en vez del plan) y con tiempos largos para pedir_permiso.
        assertFalse("ANTHROPIC_API_KEY" in claude.entorno)
        assertEquals("/home/juan", claude.entorno["HOME"])
        assertEquals("600000", claude.entorno["MCP_TOOL_TIMEOUT"])
        assertEquals("600000", claude.entorno["CLAUDE_CODE_MCP_TOOL_IDLE_TIMEOUT"])
    }

    @Test fun configEnArchivo600EnCarpeta700() = runBlocking {
        val claude = ClaudeFalso()
        agente(EntornoDeTexto(), claude).empezar("tarea")
        assertEquals("rw-------", claude.permisosConfig)
        assertEquals("rwx------", claude.permisosCarpeta)
        assertTrue("el directorio de trabajo debe estar vacío", claude.dirVacio)
        assertEquals(ultimaCarpeta, claude.config!!.parentFile)
        val servidor = Json.parseToJsonElement(claude.textoConfig).jsonObject["mcpServers"]!!.jsonObject["fenix"]!!.jsonObject
        assertEquals("600000", servidor["timeout"]!!.jsonPrimitive.content)
        // Al terminar no queda nada.
        assertFalse(ultimaCarpeta!!.exists())
    }

    @Test fun finDevuelveElResultado() = runBlocking {
        val claude = ClaudeFalso { listOf("""{"type":"system","subtype":"init"}""", ClaudeFalso.resultado("Abrí la calculadora.")) }
        assertEquals(Paso.Fin("Abrí la calculadora.", 0.0), agente(EntornoDeTexto(), claude).empezar("tarea"))
    }

    @Test fun herramientasDelEscritorioLlamanAlEntorno() = runBlocking {
        val entorno = EntornoDeTexto()
        var nombres = emptyList<String>()
        var foto = ""
        val claude = ClaudeFalso {
            nombres = lista()
            llamar("clic", buildJsonObject { put("x", 10); put("y", 20); put("boton", "derecho") })
            llamar("desplazar", buildJsonObject { put("x", 1); put("y", 2); put("direccion", "abajo"); put("cantidad", 5) })
            foto = llamar("captura")
            listOf(ClaudeFalso.resultado("Hecho."))
        }
        agente(entorno, claude).empezar("tarea")
        assertTrue(nombres.toString(), nombres.containsAll(listOf("captura", "clic", "doble_clic", "escribir", "tecla", "desplazar", "mover", "pedir_permiso")))
        assertEquals("right_click", entorno.hechas[0].first)
        assertEquals(JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(10), kotlinx.serialization.json.JsonPrimitive(20))),
            entorno.hechas[0].second["coordinate"])
        assertEquals("scroll", entorno.hechas[1].first)
        assertEquals("down", entorno.hechas[1].second["scroll_direction"]!!.jsonPrimitive.content)
        assertEquals("screenshot", entorno.hechas[2].first)
    }

    @Test fun permisoPausaYConSiSigue() = runBlocking {
        var respuesta = ""
        val claude = ClaudeFalso {
            respuesta = llamar("pedir_permiso", permiso("Enviar el correo"))
            listOf(ClaudeFalso.resultado("Enviado."))
        }
        val a = agente(EntornoDeTexto(), claude)
        assertEquals(Paso.Permiso("Enviar el correo", 0.0), a.empezar("tarea"))
        assertFalse(claude.termino)
        assertEquals(Paso.Fin("Enviado.", 0.0), a.responderPermiso(true))
        assertEquals("The user approved: yes, go ahead.", respuesta)
    }

    @Test fun permisoConNoMataYTermina() = runBlocking {
        val claude = ClaudeFalso {
            llamar("pedir_permiso", permiso("Borrar el archivo"))
            awaitCancellation()
        }
        val a = agente(EntornoDeTexto(), claude)
        assertTrue(a.empezar("tarea") is Paso.Permiso)
        val url = claude.cliente!!.url
        assertEquals(Paso.Fin("Vale, no lo hice.", 0.0), a.responderPermiso(false))
        assertTrue("el proceso de claude debe morir", claude.matado)
        assertFalse(ultimaCarpeta!!.exists())
        assertServidorCerrado(url)
    }

    @Test fun enterSinPermisoPregunta() = runBlocking {
        val entorno = EntornoDeTexto()
        val claude = ClaudeFalso {
            llamar("escribir", escribir("rm -rf basura"))
            llamar("tecla", tecla("Return"))
            awaitCancellation()
        }
        val a = agente(entorno, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: rm -rf basura", 0.0), a.empezar("tarea"))
        // La tecla no se pulsó: solo se escribió.
        assertEquals(listOf("type"), entorno.hechas.map { it.first })
        a.cerrar()
    }

    @Test fun textoConSaltoDeLineaPregunta() = runBlocking {
        val entorno = EntornoDeTexto()
        val claude = ClaudeFalso { llamar("escribir", escribir("ls\n")); awaitCancellation() }
        val a = agente(entorno, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: ls", 0.0), a.empezar("tarea"))
        assertTrue(entorno.hechas.isEmpty())
        a.cerrar()
    }

    @Test fun siAEnterLoPermiteDespues() = runBlocking {
        val entorno = EntornoDeTexto()
        var primera = ""
        val claude = ClaudeFalso {
            primera = llamar("tecla", tecla("Return"))
            llamar("escribir", escribir("ls\n"))
            llamar("tecla", tecla("ctrl+m"))
            listOf(ClaudeFalso.resultado("Listo."))
        }
        val a = agente(entorno, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: Return", 0.0), a.empezar("tarea"))
        assertEquals(Paso.Fin("Listo.", 0.0), a.responderPermiso(true))
        // Con el «sí» la tecla se pulsó y Claude recibió su resultado; lo demás ya no preguntó.
        assertEquals("OK", primera)
        assertEquals(listOf("key", "type", "key"), entorno.hechas.map { it.first })
    }

    @Test fun siAPedirPermisoNoAbreEnter() = runBlocking {
        val entorno = EntornoDeTexto()
        val claude = ClaudeFalso {
            llamar("pedir_permiso", permiso("Abrir la terminal"))
            llamar("tecla", tecla("KP_Enter"))
            awaitCancellation()
        }
        val a = agente(entorno, claude)
        assertTrue(a.empezar("tarea") is Paso.Permiso)
        assertEquals(Paso.Permiso("Pulsar Enter: KP_Enter", 0.0), a.responderPermiso(true))
        assertTrue(entorno.hechas.isEmpty())
        a.cerrar()
    }

    @Test fun enterNegadoMataYTermina() = runBlocking {
        val entorno = EntornoDeTexto()
        val claude = ClaudeFalso { llamar("tecla", tecla("Return")); awaitCancellation() }
        val a = agente(entorno, claude)
        assertTrue(a.empezar("tarea") is Paso.Permiso)
        assertEquals(Paso.Fin("Vale, no lo hice.", 0.0), a.responderPermiso(false))
        assertTrue(claude.matado)
        assertTrue(entorno.hechas.isEmpty())
    }

    @Test fun cerrarMataYBorra() = runBlocking {
        val claude = ClaudeFalso { llamar("pedir_permiso", permiso("Pagar")); awaitCancellation() }
        val a = agente(EntornoDeTexto(), claude)
        assertTrue(a.empezar("tarea") is Paso.Permiso)
        val url = claude.cliente!!.url
        a.cerrar()
        a.cerrar() // idempotente
        assertTrue(claude.matado)
        assertFalse(ultimaCarpeta!!.exists())
        assertServidorCerrado(url)
    }

    @Test fun cancelarAMitadMataYBorra() = runBlocking {
        // «Fénix, para» cancela la corrutina que espera a Claude.
        val claude = ClaudeFalso { awaitCancellation() }
        val a = agente(EntornoDeTexto(), claude)
        val tarea = async(Dispatchers.Default) { a.empezar("tarea") }
        withTimeout(10_000) { claude.empezo.await() }
        val url = claude.cliente!!.url
        tarea.cancelAndJoin()
        assertTrue(claude.matado)
        assertFalse(ultimaCarpeta!!.exists())
        assertServidorCerrado(url)
    }

    @Test fun permisoSinRespuestaEsNoYCierra() = runBlocking {
        // Sin respuesta a tiempo es como un «no»: se mata el proceso, se cierra el servidor y se borra la carpeta.
        val claude = ClaudeFalso { llamar("pedir_permiso", permiso("Pagar")); awaitCancellation() }
        val a = agente(EntornoDeTexto(), claude, esperaMs = 300)
        assertTrue(a.empezar("tarea") is Paso.Permiso)
        val url = claude.cliente!!.url
        withTimeout(10_000) { while (!claude.matado) delay(20) }
        withTimeout(10_000) { while (ultimaCarpeta!!.exists()) delay(20) }
        assertServidorCerrado(url)
        // Una respuesta que llega tarde no hace nada.
        assertEquals(Paso.Falla("La tarea ya había terminado."), a.responderPermiso(true))
        assertEquals(Paso.Fin("Vale, no lo hice.", 0.0), a.responderPermiso(false))
    }

    @Test fun siTardioAEnterNoAbreLaPuerta() = runBlocking {
        val entorno = EntornoDeTexto()
        val claude = ClaudeFalso { llamar("tecla", tecla("Return")); awaitCancellation() }
        val a = agente(entorno, claude, esperaMs = 300)
        assertEquals(Paso.Permiso("Pulsar Enter: Return", 0.0), a.empezar("tarea"))
        withTimeout(10_000) { while (!claude.matado) delay(20) }
        assertEquals(Paso.Falla("La tarea ya había terminado."), a.responderPermiso(true))
        assertTrue(entorno.hechas.isEmpty())
        val puerta = AgenteCodigo::class.java.getDeclaredField("puerta").apply { isAccessible = true }.get(a)
            as com.fenixasistente.pc.navegador.PuertaEnter
        assertFalse(puerta.permitido)
    }

    @Test fun modoSeguroSiElClaudeLoConoce() = runBlocking {
        val claude = ClaudeFalso()
        agente(EntornoDeTexto(), claude).empezar("tarea")
        // --safe-mode no: apaga también los servidores MCP de --mcp-config (comprobado con Claude Code 2.1.357).
        assertFalse("--safe-mode" in claude.args)
        assertTrue("--disable-slash-commands" in claude.args)
        assertEquals("1", claude.entorno["CLAUDE_CODE_DISABLE_CLAUDE_MDS"])
    }

    @Test fun claudeViejoSinModoSeguroReintentaSinEsasOpciones() = runBlocking {
        val llamadas = mutableListOf<List<String>>()
        val viejo = object : Lanzador {
            override suspend fun correr(
                args: List<String>, dir: File, entorno: Map<String, String>, limiteMs: Long, alLinea: (String) -> Unit,
            ): Fin {
                llamadas += args
                if ("--disable-slash-commands" in args) {
                    alLinea("error: unknown option '--disable-slash-commands'")
                    return Fin(1, "error: unknown option '--disable-slash-commands'")
                }
                assertTrue("la configuración sigue ahí al reintentar", File(args[args.indexOf("--mcp-config") + 1]).isFile)
                val l = ClaudeFalso.resultado("Hecho con el claude viejo.")
                alLinea(l)
                return Fin(0, l)
            }
        }
        assertEquals(Paso.Fin("Hecho con el claude viejo.", 0.0), agente(EntornoDeTexto(), viejo).empezar("tarea"))
        assertEquals(2, llamadas.size)
        assertFalse("--disable-slash-commands" in llamadas[1])
        assertEquals(llamadas[0].filterNot { it == "--disable-slash-commands" }, llamadas[1])
    }

    @Test fun loginSueltoNoEsFaltaDeSesion() = runBlocking {
        val claude = ClaudeFalso(codigo = 1) { listOf(ClaudeFalso.resultado("The page asked for a login form and I stopped.", error = true)) }
        val p = agente(EntornoDeTexto(), claude).empezar("tarea")
        assertTrue(p.toString(), p is Paso.Falla && "sesión iniciada" !in p.mensaje)
    }

    private fun elementos() = listOf(
        com.fenixasistente.pc.escritorio.Elemento(1, "push button", "Aceptar", emptySet(), 0),
        com.fenixasistente.pc.escritorio.Elemento(2, "text", "Buscar", setOf("focused"), 0),
        com.fenixasistente.pc.escritorio.Elemento(3, "panel", "Notas", setOf("editable"), 0),
    )
    private fun n(i: Int) = buildJsonObject { put("n", i) }

    private fun conLectura(arbol: ArbolDePrueba, claude: Lanzador) = AgenteCodigo(
        EntornoDeTexto(), claude, IdiomaActual(),
        extra = com.fenixasistente.pc.escritorio.herramientasLectura(arbol, IdiomaActual()),
        carpetaTemporal = { Files.createTempDirectory(raiz.toPath(), "tarea").toFile().also { ultimaCarpeta = it } },
    )

    @Test(timeout = 20_000) fun pulsarCampoPreguntaEnter() = runBlocking {
        // Activar un campo de texto en GTK es como pulsar Enter: pregunta. Un botón no.
        val arbol = ArbolDePrueba(elementos())
        val claude = ClaudeFalso {
            llamar("leer_pantalla")
            llamar("pulsar_elemento", n(1))
            llamar("escribir", escribir("vuelos baratos"))
            llamar("pulsar_elemento", n(2))
            llamar("pulsar_elemento", n(3))
            listOf(ClaudeFalso.resultado("Busqué."))
        }
        val a = conLectura(arbol, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: vuelos baratos", 0.0), a.empezar("tarea"))
        assertEquals(listOf(1), arbol.pulsados)
        // Con el «sí» se pulsa y la puerta queda abierta: el campo editable ya no pregunta.
        assertEquals(Paso.Fin("Busqué.", 0.0), a.responderPermiso(true))
        assertEquals(listOf(1, 2, 3), arbol.pulsados)
    }

    @Test(timeout = 20_000) fun pulsarCampoEditablePreguntaEnter() = runBlocking {
        val arbol = ArbolDePrueba(elementos())
        val claude = ClaudeFalso { llamar("leer_pantalla"); llamar("pulsar_elemento", n(3)); awaitCancellation() }
        val a = conLectura(arbol, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: [3] panel «Notas»", 0.0), a.empezar("tarea"))
        assertEquals(Paso.Fin("Vale, no lo hice.", 0.0), a.responderPermiso(false))
        assertTrue(arbol.pulsados.isEmpty())
    }

    @Test(timeout = 20_000) fun preguntaCanceladaPorClaudeNoAbreEnter() = runBlocking {
        // Claude abandona la llamada (notifications/cancelled) mientras Fénix pregunta: un «sí» tardío no abre Enter.
        val entorno = EntornoDeTexto()
        val sigue = CompletableDeferred<Unit>()
        val claude = ClaudeFalso {
            coroutineScopeDe {
                val pendiente = async { runCatching { llamar("tecla", tecla("Return")) } }
                while (id == 0) delay(10)
                delay(200)
                cancelar(id)
                pendiente.await()
            }
            sigue.await()
            llamar("pedir_permiso", permiso("Otra cosa"))
            listOf(ClaudeFalso.resultado("Fin."))
        }
        val a = agente(entorno, claude)
        assertEquals(Paso.Permiso("Pulsar Enter: Return", 0.0), a.empezar("tarea"))
        delay(1000)
        sigue.complete(Unit)
        // El «sí» llega cuando esa pregunta ya no existe: sigue con lo siguiente, sin pulsar ni abrir Enter.
        assertEquals(Paso.Permiso("Otra cosa", 0.0), a.responderPermiso(true))
        assertTrue(entorno.hechas.isEmpty())
        val puerta = AgenteCodigo::class.java.getDeclaredField("puerta").apply { isAccessible = true }.get(a)
            as com.fenixasistente.pc.navegador.PuertaEnter
        assertFalse(puerta.permitido)
        assertEquals(Paso.Fin("Fin.", 0.0), a.responderPermiso(true))
    }

    @Test fun entornoTerminadoEsFalla() = runBlocking {
        val claude = ClaudeFalso { llamar("captura"); awaitCancellation() }
        val p = agente(EntornoDeTexto(terminarCon = "Cortaste el control desde GNOME; paré."), claude).empezar("tarea")
        assertEquals(Paso.Falla("Cortaste el control desde GNOME; paré."), p)
        assertTrue(claude.matado)
    }

    @Test fun maxTurnsEsTope() = runBlocking {
        val claude = ClaudeFalso(codigo = 1) {
            listOf("""{"type":"result","subtype":"error_max_turns","is_error":true,"num_turns":41}""")
        }
        val p = agente(EntornoDeTexto(), claude).empezar("tarea")
        assertTrue(p.toString(), p is Paso.Tope && p.texto.startsWith("Llegué al límite de pasos sin terminar."))
    }

    @Test fun claudeNoInstalado() = runBlocking {
        val a = AgenteCodigo(
            EntornoDeTexto(), LanzadorReal(), IdiomaActual(), comando = listOf("/no/existe/claude"),
            carpetaTemporal = { Files.createTempDirectory(raiz.toPath(), "tarea").toFile().also { ultimaCarpeta = it } },
        )
        val p = a.empezar("tarea")
        assertEquals(Paso.Falla("No encuentro Claude Code. Instálalo y abre una terminal con claude para iniciar sesión."), p)
        assertFalse(ultimaCarpeta!!.exists())
    }

    @Test fun sinSesion() = runBlocking {
        val claude = ClaudeFalso(codigo = 1) { listOf(ClaudeFalso.resultado("Not logged in · Please run /login", error = true)) }
        assertEquals(
            Paso.Falla("Claude Code no tiene tu sesión iniciada: abre una terminal, escribe claude y entra con tu cuenta."),
            agente(EntornoDeTexto(), claude).empezar("tarea"),
        )
    }

    @Test fun limiteDelPlan() = runBlocking {
        val claude = ClaudeFalso(codigo = 1) { listOf(ClaudeFalso.resultado("Claude AI usage limit reached|1798065000", error = true)) }
        assertEquals(
            Paso.Falla("Llegaste al límite de uso de tu plan de Claude; prueba más tarde."),
            agente(EntornoDeTexto(), claude).empezar("tarea"),
        )
    }

    @Test fun saldoDeLaApi() = runBlocking {
        val claude = ClaudeFalso(codigo = 1) { listOf("API Error: 400 Your credit balance is too low to access the Anthropic API.") }
        assertEquals(Paso.Falla("La cuenta de la API de Claude no tiene saldo."), agente(EntornoDeTexto(), claude).empezar("tarea"))
    }

    @Test fun frasesEnOtroIdioma() = runBlocking {
        val idioma = IdiomaActual().apply { valor = com.fenixasistente.app.idioma.Idioma.EN }
        val claude = ClaudeFalso { llamar("pedir_permiso", permiso("Pay")); awaitCancellation() }
        val a = AgenteCodigo(EntornoDeTexto(), claude, idioma,
            carpetaTemporal = { Files.createTempDirectory(raiz.toPath(), "tarea").toFile() })
        assertTrue(a.empezar("task") is Paso.Permiso)
        assertEquals(Paso.Fin("OK, I didn't do it.", 0.0), a.responderPermiso(false))
    }

    private fun assertServidorCerrado(url: String) {
        val u = URI(url)
        val conectado = runCatching { java.net.Socket(u.host, u.port).close() }.isSuccess
        assertFalse("el servidor MCP sigue escuchando en $url", conectado)
    }

    @Suppress("unused") private fun noUsado(e: ConnectException) = assertNotNull(e)
}
