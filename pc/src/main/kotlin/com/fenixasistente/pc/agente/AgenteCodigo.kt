package com.fenixasistente.pc.agente

import com.fenixasistente.app.idioma.IdiomaActual
import com.fenixasistente.pc.mejora.Fin
import com.fenixasistente.pc.mejora.Lanzador
import com.fenixasistente.pc.mejora.entornoLimpio
import com.fenixasistente.pc.navegador.Agente
import com.fenixasistente.pc.navegador.Entorno
import com.fenixasistente.pc.navegador.EntornoTerminado
import com.fenixasistente.pc.navegador.Paso
import com.fenixasistente.pc.navegador.PuertaEnter
import com.fenixasistente.pc.navegador.ResultadoAccion
import com.fenixasistente.pc.navegador.fraseSinSaldoApi
import com.fenixasistente.pc.navegador.sinSaldo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions

/** Tope de vueltas de Claude, como en AgenteClaude. */
private const val MAX_VUELTAS = 40
/**
 * Tiempos de Claude Code para las herramientas MCP (ms): pedir_permiso puede esperar minutos a Juan.
 * Más largos que [AgenteCodigo.esperaPermisoMs] para que el tope lo ponga Fénix y no el cliente.
 */
private const val TIEMPO_HERRAMIENTA_MS = "600000"
/** Tiempo para conectar con el servidor MCP al arrancar (ms). */
private const val TIEMPO_ARRANQUE_MS = "30000"

private val SEÑAS_SALDO = listOf("credit balance is too low")
private val SEÑAS_LIMITE = listOf("usage limit", "rate_limit", "rate limit", "limit reached")
/** Solo frases del CLI sobre la sesión: un «login» suelto puede ser un formulario de la página. */
private val SEÑAS_SESION = listOf("/login", "not logged in", "invalid api key", "please run /login")
/**
 * Opciones de Claude Code recientes que un CLI viejo no conoce (se reintenta sin ellas). `--safe-mode` no va: apaga
 * también el servidor de `--mcp-config` (comprobado con 2.1.357) y Claude se queda sin herramientas.
 */
private val OPCIONES_MODO_SEGURO = listOf("--disable-slash-commands")

/**
 * Hace una tarea en un [Entorno] con Claude Code y la cuenta de Juan (sin clave de API): levanta un [ServidorMcp]
 * con las acciones del entorno y `pedir_permiso`, lanza `claude -p` apuntando a él y traduce lo que pasa al mismo
 * contrato [Paso] que [com.fenixasistente.pc.navegador.AgenteClaude].
 *
 * Seguros en el código: `pedir_permiso` y cualquier Enter sin «sí» previo ([PuertaEnter]) dejan la llamada MCP
 * esperando la respuesta de Juan (como mucho [esperaPermisoMs]; sin respuesta es «no» y se cierra todo). Con «no», al cerrar o al
 * cancelarse la corrutina que espera («Fénix, para»), se mata el proceso, se cierra el servidor y se borra la carpeta.
 */
class AgenteCodigo(
    private val entorno: Entorno,
    private val lanzador: Lanzador,
    private val idioma: IdiomaActual,
    private val extra: List<HerramientaMcp> = emptyList(),
    private val comando: List<String> = listOf("claude"),
    private val carpetaTemporal: () -> File = { Files.createTempDirectory("fenix-agente").toFile() },
    private val entornoHost: Map<String, String> = System.getenv(),
    private val esperaPermisoMs: Long = 5 * 60_000L,
    private val limiteMs: Long = 60 * 60_000L,
) : Agente {
    private sealed interface Evento {
        class Pregunta(val resumen: String, val enter: Boolean, val respuesta: CompletableDeferred<Boolean>) : Evento
        class Termino(val fin: Fin, val resultado: JsonObject?, val sueltas: List<String>) : Evento
        class Falla(val mensaje: String) : Evento
    }

    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val eventos = Channel<Evento>(Channel.UNLIMITED)
    private val puerta = PuertaEnter(idioma)
    /** Una herramienta a la vez: dos preguntas a Juan nunca se pisan. */
    private val turno = Mutex()
    private val candado = Any()

    @Volatile private var pregunta: Evento.Pregunta? = null
    @Volatile private var cerrado = false
    /** La pregunta que Juan tiene delante la retiró Claude (abandonó la llamada); la tarea sigue. */
    @Volatile private var retirada = false
    private var carpeta: File? = null
    private var servidor: ServidorMcp? = null
    private var proceso: Job? = null

    override suspend fun empezar(tarea: String): Paso = protegido {
        val dir = carpetaTemporal()
        carpeta = dir
        Files.setPosixFilePermissions(dir.toPath(), PosixFilePermissions.fromString("rwx------"))
        // Claude trabaja en una carpeta vacía; el archivo con la clave queda al lado, no dentro.
        val trabajo = File(dir, "trabajo").apply { mkdir() }
        val herramientas = (herramientasDe(EntornoVigilado(), extra) + permiso()).map { h ->
            HerramientaMcp(h.nombre, h.descripcion, h.esquema) { a ->
                turno.withLock { withContext(ReglaEnter(::activarComoEnter)) { h.hacer(a) } }
            }
        }
        val srv = ServidorMcp(herramientas, alcance)
        servidor = srv
        srv.arrancar()
        val config = File(dir, "mcp.json")
        Files.createFile(config.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        Files.writeString(config.toPath(), conTiempo(srv.configClaude()), StandardOpenOption.TRUNCATE_EXISTING)
        val args = argumentos(tarea, config, herramientas.map { it.nombre })
        proceso = alcance.launch { correr(args, trabajo) }
        siguiente()
    }

    override suspend fun responderPermiso(si: Boolean): Paso = protegido {
        val p = pregunta
        pregunta = null
        if (!cerrado && p == null && retirada) {
            // La pregunta ya no existe: con «sí» se sigue con lo siguiente que pase; con «no» se para todo.
            retirada = false
            if (si) siguiente() else { cerrar(); noLoHice() }
        } else if (cerrado || p == null) {
            if (!si) noLoHice()
            else Paso.Falla(idioma.t("La tarea ya había terminado.", "Il compito era già finito.",
                "La tâche était déjà finie.", "The task had already ended."))
        } else if (!resolver(p, si)) {
            // Ya se había resuelto sola (sin respuesta a tiempo = «no»): la tarea está cerrada o cerrándose.
            if (!si) noLoHice()
            else Paso.Falla(idioma.t("La tarea ya había terminado.", "Il compito era già finito.",
                "La tâche était déjà finie.", "The task had already ended."))
        } else if (!si) {
            cerrar()
            noLoHice()
        } else {
            siguiente()
        }
    }

    override suspend fun cerrar(): Unit = withContext(NonCancellable) {
        synchronized(candado) {
            if (cerrado) return@withContext
            cerrado = true
        }
        pregunta?.respuesta?.complete(false)
        pregunta = null
        // Primero el proceso (el Lanzador lo mata con sus hijos), luego el servidor y la carpeta.
        withTimeoutOrNull(10_000) { proceso?.cancelAndJoin() }
        soltar()
        alcance.cancel()
        eventos.close()
        Unit
    }

    /**
     * Da la respuesta a una pregunta una sola vez (Juan o el tope de tiempo, lo que llegue antes). Un «sí» a un Enter
     * abre la puerta antes de que la herramienta siga. false si ya estaba resuelta.
     */
    private fun resolver(p: Evento.Pregunta, si: Boolean): Boolean = synchronized(candado) {
        if (p.respuesta.isCompleted) return false
        if (si && p.enter) puerta.permitir()
        p.respuesta.complete(si)
        true
    }

    private fun noLoHice() = Paso.Fin(idioma.t("Vale, no lo hice.", "Va bene, non l'ho fatto.",
        "D'accord, je ne l'ai pas fait.", "OK, I didn't do it."), 0.0)

    /** Si se cancela quien espera (callar, «Fénix, para», otro turno), la tarea entera se cierra. */
    private suspend fun protegido(bloque: suspend () -> Paso): Paso = try {
        bloque()
    } catch (e: CancellationException) {
        cerrar()
        throw e
    } catch (e: Exception) {
        cerrar()
        Paso.Falla(idioma.t("No pude empezar la tarea con Claude Code", "Non sono riuscito a iniziare il compito con Claude Code",
            "Je n'ai pas pu commencer la tâche avec Claude Code", "I couldn't start the task with Claude Code") +
            ": " + (e.message ?: e.javaClass.simpleName))
    }

    /** Espera lo siguiente que pase: una pregunta para Juan, el final del proceso o una falla del entorno. */
    private suspend fun siguiente(): Paso {
        while (true) {
            val e = eventos.receiveCatching().getOrNull() ?: return noLoHice()
            return when (e) {
                // Una pregunta que Claude retiró antes de que llegara a Juan no se hace.
                is Evento.Pregunta -> if (e.respuesta.isCompleted) continue else {
                    pregunta = e
                    Paso.Permiso(e.resumen, 0.0)
                }
                is Evento.Falla -> { cerrar(); Paso.Falla(e.mensaje) }
                is Evento.Termino -> { cerrar(); pasoFinal(e) }
            }
        }
    }

    private suspend fun correr(argsConModoSeguro: List<String>, dir: File) {
        var args = argsConModoSeguro
        var resultado: JsonObject? = null
        val sueltas = ArrayDeque<String>()
        var fin = lanzar(args, dir, sueltas) { resultado = it }
        // Un Claude Code viejo no conoce alguna opción nueva y sale con «unknown option»: se reintenta sin ellas.
        if (fin.codigo != 0 && resultado == null &&
            synchronized(sueltas) { sueltas.any { "unknown option" in it.lowercase() && OPCIONES_MODO_SEGURO.any { o -> o in it } } }
        ) {
            args = args.filterNot { it in OPCIONES_MODO_SEGURO }
            synchronized(sueltas) { sueltas.clear() }
            fin = lanzar(args, dir, sueltas) { resultado = it }
        }
        // Lo que era del proceso se suelta ya, aunque nadie esté esperando el final.
        soltar()
        eventos.trySend(Evento.Termino(fin, resultado, synchronized(sueltas) { sueltas.toList() }))
    }

    private suspend fun lanzar(args: List<String>, dir: File, sueltas: ArrayDeque<String>, alResultado: (JsonObject) -> Unit): Fin =
        try {
            lanzador.correr(args, dir, entornoClaude(), limiteMs) { linea ->
                val obj = runCatching { Json.parseToJsonElement(linea) as? JsonObject }.getOrNull()
                synchronized(sueltas) {
                    when {
                        obj == null -> { sueltas.addLast(linea); if (sueltas.size > 50) sueltas.removeFirst() }
                        obj.texto("type") == "result" -> alResultado(obj)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Fin(1, e.message ?: e.javaClass.simpleName)
        }

    /** Cierra el servidor y borra la carpeta de la tarea. Se puede llamar varias veces. */
    private fun soltar() {
        synchronized(candado) {
            servidor?.cerrar()
            servidor = null
            carpeta?.deleteRecursively()
            carpeta = null
        }
    }

    private fun pasoFinal(e: Evento.Termino): Paso {
        if (e.fin.codigo == 127) return Paso.Falla(idioma.t(
            "No encuentro Claude Code. Instálalo y abre una terminal con claude para iniciar sesión.",
            "Non trovo Claude Code. Installalo e apri un terminale con claude per accedere.",
            "Je ne trouve pas Claude Code. Installe-le et ouvre un terminal avec claude pour te connecter.",
            "I can't find Claude Code. Install it and open a terminal with claude to sign in."))
        val r = e.resultado
        val texto = r?.texto("result").orEmpty().trim()
        if (r?.texto("subtype") == "error_max_turns") return Paso.Tope(idioma.t(
            "Llegué al límite de pasos sin terminar.", "Ho raggiunto il limite di passi senza finire.",
            "J'ai atteint la limite d'étapes sans finir.", "I hit the step limit before finishing.") +
            (texto.takeIf { it.isNotEmpty() }?.let { " $it" } ?: ""), 0.0)
        val exito = r != null && (r["is_error"] as? JsonPrimitive)?.booleanOrNull == false
        // Solo el texto del resultado y las líneas que no son JSON: nunca lo que Claude leyó en pantalla.
        val todo = (e.sueltas + texto).joinToString("\n").lowercase()
        return when {
            exito && "usage limit reached" !in texto.lowercase() ->
                Paso.Fin(texto.ifEmpty { idioma.t("Listo.", "Fatto.", "C'est fait.", "Done.") }, 0.0)
            sinSaldo(todo) || SEÑAS_SALDO.any { it in todo } -> Paso.Falla(fraseSinSaldoApi(idioma))
            SEÑAS_LIMITE.any { it in todo } -> Paso.Falla(idioma.t(
                "Llegaste al límite de uso de tu plan de Claude; prueba más tarde.",
                "Hai raggiunto il limite di utilizzo del tuo piano Claude; riprova più tardi.",
                "Tu as atteint la limite d'utilisation de ton forfait Claude ; réessaie plus tard.",
                "You've hit your Claude plan's usage limit; try again later."))
            SEÑAS_SESION.any { it in todo } -> Paso.Falla(idioma.t(
                "Claude Code no tiene tu sesión iniciada: abre una terminal, escribe claude y entra con tu cuenta.",
                "Claude Code non ha la tua sessione: apri un terminale, scrivi claude e accedi con il tuo account.",
                "Claude Code n'a pas ta session : ouvre un terminal, tape claude et connecte-toi avec ton compte.",
                "Claude Code isn't signed in: open a terminal, type claude and sign in with your account."))
            else -> Paso.Falla(idioma.t("Claude Code no pudo hacer la tarea", "Claude Code non è riuscito a fare il compito",
                "Claude Code n'a pas pu faire la tâche", "Claude Code couldn't do the task") +
                (texto.ifEmpty { e.sueltas.lastOrNull { it.isNotBlank() }.orEmpty() }.trim().take(200)
                    .takeIf { it.isNotEmpty() }?.let { ": $it" } ?: "."))
        }
    }

    private fun argumentos(tarea: String, config: File, nombres: List<String>): List<String> = comando + listOf(
        "-p",
        // Sin herramientas propias (terminal, archivos, web) y sin los ajustes, hooks ni MCP de Juan.
        "--tools", "",
        "--strict-mcp-config", "--mcp-config", config.path,
        "--setting-sources", "",
        // Sin skills ni comandos (si el CLI es viejo y no la conoce, se reintenta sin ella).
        *OPCIONES_MODO_SEGURO.toTypedArray(),
        "--allowedTools", nombres.joinToString(",") { "mcp__fenix__$it" },
        "--output-format", "stream-json", "--verbose",
        "--max-turns", MAX_VUELTAS.toString(),
        // Lo que se vio en pantalla no se guarda en ~/.claude.
        "--no-session-persistence",
        "--append-system-prompt", reglasDe(entorno, extra),
        "--", tarea,
    )

    /** Entorno limpio (sin claves de API: usa la sesión de Claude Code de Juan) más los tiempos de MCP. */
    private fun entornoClaude(): Map<String, String> = entornoLimpio(entornoHost) + mapOf(
        "MCP_TOOL_TIMEOUT" to TIEMPO_HERRAMIENTA_MS,
        "CLAUDE_CODE_MCP_TOOL_IDLE_TIMEOUT" to TIEMPO_HERRAMIENTA_MS,
        "MCP_TIMEOUT" to TIEMPO_ARRANQUE_MS,
        // Sin los CLAUDE.md de Juan (~/.claude/CLAUDE.md); un CLI que no conozca la variable la ignora.
        "CLAUDE_CODE_DISABLE_CLAUDE_MDS" to "1",
    )

    /** La configuración del servidor con su propio tiempo de espera por llamada («timeout», en ms). */
    private fun conTiempo(config: String): String {
        val raiz = Json.parseToJsonElement(config).jsonObject
        val servidores = raiz["mcpServers"]!!.jsonObject
        return buildJsonObject {
            putJsonObject("mcpServers") {
                for ((nombre, s) in servidores) put(nombre, JsonObject(s.jsonObject + ("timeout" to JsonPrimitive(TIEMPO_HERRAMIENTA_MS.toLong()))))
            }
        }.toString()
    }

    /** Pregunta a Juan (por [siguiente]) y espera su respuesta; sin respuesta a tiempo, o al cerrar, es «no». */
    private suspend fun preguntar(resumen: String, enter: Boolean): Boolean {
        val d = CompletableDeferred<Boolean>()
        val p = Evento.Pregunta(resumen, enter, d)
        if (cerrado || eventos.trySend(p).isFailure) return false
        val r = try {
            withTimeoutOrNull(esperaPermisoMs) { d.await() }
        } catch (e: CancellationException) {
            // Claude abandonó la llamada (o se cierra todo): la pregunta queda en «no», y un «sí» tardío no abre Enter
            // para una acción que nunca se hizo.
            if (resolver(p, false) && pregunta === p) {
                pregunta = null
                retirada = true
            }
            throw e
        }
        if (r != null) return r
        // Sin respuesta a tiempo es un «no» de verdad: se cierra todo, como con un «no» de Juan. Se cierra desde fuera:
        // esta llamada corre en el alcance que cerrar() cancela.
        if (resolver(p, false)) {
            if (pregunta === p) pregunta = null
            CoroutineScope(Dispatchers.IO).launch { cerrar() }
        }
        return d.await()
    }

    private fun permiso() = HerramientaMcp(
        "pedir_permiso",
        "Pide permiso a Juan por voz antes de una acción delicada (comprar, pagar, enviar, borrar, publicar, iniciar sesión, " +
            "aceptar términos, descargar, escribir en una terminal o cambiar ajustes del sistema). Devuelve su respuesta.",
        buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("resumen") {
                    put("type", "string")
                    put("description", "Qué vas a hacer, en una frase corta en el idioma de la tarea (p. ej. «Enviar el formulario de reserva»).")
                }
            }
            put("required", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("resumen"))))
            put("additionalProperties", false)
        },
    ) { a ->
        val resumen = a.texto("resumen")?.takeIf { it.isNotBlank() } ?: "?"
        val si = preguntar(resumen, enter = false)
        RespuestaMcp(listOf(ContenidoMcp.Texto(
            if (si) "The user approved: yes, go ahead."
            else "The user said no. Stop now: don't do it and don't try another way.",
        )))
    }

    /** Para las herramientas que activan un elemento que equivale a Enter (pulsar_elemento en un campo). */
    private suspend fun activarComoEnter(descripcion: String): Boolean {
        if (puerta.permitido) return true.also { puerta.anotarActivado() }
        if (!preguntar(puerta.resumenActivar(descripcion), enter = true)) return false
        puerta.anotarActivado()
        return true
    }

    /** El entorno con la regla de Enter delante; si el entorno ya no sirve, la tarea termina con su mensaje. */
    private inner class EntornoVigilado : Entorno by entorno {
        override suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion {
            if (puerta.pregunta(accion, entrada) && !preguntar(puerta.resumen(accion, entrada), enter = true))
                return ResultadoAccion(texto = "Error: the user did not allow pressing Enter. Stop now.", error = true)
            val r = try {
                entorno.ejecutar(accion, entrada)
            } catch (e: EntornoTerminado) {
                val m = e.message ?: "?"
                eventos.trySend(Evento.Falla(m))
                return ResultadoAccion(texto = "Error: $m The task is over.", error = true)
            }
            puerta.anotar(accion, entrada, r)
            return r
        }
    }

    private fun JsonObject.texto(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
}
