package com.fenixasistente.pc.navegador

import com.anthropic.client.AnthropicClient
import com.anthropic.core.JsonValue
import com.anthropic.core.jsonMapper
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaBrowserStateBlockParam
import com.anthropic.models.beta.messages.BetaBrowserStateTabEntry
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.BetaToolChoiceNone
import com.anthropic.models.beta.messages.BetaToolUseBlock
import com.anthropic.models.beta.messages.MessageCreateParams
import com.fenixasistente.app.idioma.IdiomaActual
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

/** En qué quedó una tarea de Claude (navegador o escritorio). */
sealed interface Paso {
    /** Terminó: [texto] es el resumen final de Claude. */
    data class Fin(val texto: String, val costoUsd: Double) : Paso
    /** Claude pide permiso antes de algo delicado; se sigue con [AgenteClaude.responderPermiso]. */
    data class Permiso(val resumen: String, val costoUsd: Double) : Paso
    /** Llegó al tope de vueltas sin terminar; [texto] dice hasta dónde llegó. */
    data class Tope(val texto: String, val costoUsd: Double) : Paso
    /** No se pudo seguir (sin internet, clave, navegador cerrado…). */
    data class Falla(val mensaje: String) : Paso
}

/** Un mundo que Claude maneja con un toolset (el navegador, el escritorio). */
interface Entorno {
    /** Nombre del toolset en las llamadas y resultados: «browser» o «computer». */
    val toolset: String
    /** Texto exacto para las acciones que no se hicieron porque una anterior del mismo turno falló. */
    val textoNoEjecutado: String
    val sistema: String
    fun agregarHerramienta(b: MessageCreateParams.Builder)
    /** Lanza [EntornoTerminado] para cortar la tarea con ese mensaje. */
    suspend fun ejecutar(accion: String, entrada: JsonObject): ResultadoAccion
    /** Foto para el último resultado cuando el lote no terminó en screenshot/zoom; null = nada. */
    suspend fun fotoFinal(): ByteArray? = null
}

/** El entorno ya no sirve (navegador cerrado, GNOME cortó…): la tarea termina con este mensaje. */
class EntornoTerminado(mensaje: String) : Exception(mensaje)

/**
 * Hace una tarea con Claude en un [Entorno]: le manda la tarea con el toolset del entorno, ejecuta cada acción
 * que pide y repite hasta que termina, pide permiso o llega al tope.
 * El historial solo crece (nunca se borran capturas viejas): así el razonamiento guardado sigue valiendo.
 */
open class AgenteClaude(
    private val cliente: AnthropicClient,
    private val entorno: Entorno,
    private val modelo: String,
    private val idioma: IdiomaActual,
    private val maxVueltas: Int = 40,
) {
    private val mensajes = mutableListOf<BetaMessageParam>()
    private var vueltas = 0
    private var costo = 0.0
    private var ultimoTexto = ""

    /** Llamadas de la vuelta en curso que faltan por hacer y resultados ya listos (cuando se pausó por un permiso). */
    private var pendientes: List<BetaToolUseBlock> = emptyList()
    private val listos = mutableListOf<BetaContentBlockParam>()
    private var permisoAbierto: BetaToolUseBlock? = null
    /**
     * Una acción con Enter que paró el propio código (no Claude) hasta el «sí»: Claude puede saltarse las reglas de su
     * prompt si una página o un correo en pantalla se lo pide, y Enter envía mensajes o corre comandos.
     */
    private var enterAbierto: BetaToolUseBlock? = null
    /**
     * true en cuanto Juan dijo «sí» a un «Pulsar Enter» en esta tarea: desde entonces Enter ya no pregunta. Un «sí» a un
     * pedir_permiso de Claude no cuenta (el resumen lo escribe Claude). Cada tarea empieza en false.
     */
    private var permitido = false
    /** Lo último que se escribió y aún no se envió con Enter (para decir qué se enviaría). */
    private var ultimoEscrito = ""

    suspend fun empezar(tarea: String): Paso {
        mensajes += BetaMessageParam.ofUser(tarea)
        return seguir()
    }

    /** Respuesta de Juan al último [Paso.Permiso]. Con «no» la tarea para ahí, sin volver a llamar a Claude. */
    suspend fun responderPermiso(si: Boolean): Paso {
        val p = permisoAbierto
        val enter = enterAbierto
        if (p == null && enter == null) return Paso.Fin(ultimoTexto, costo)
        permisoAbierto = null
        enterAbierto = null
        if (!si) {
            pendientes = emptyList(); listos.clear()
            return Paso.Fin(idioma.t("Vale, no lo hice.", "Va bene, non l'ho fatto.", "D'accord, je ne l'ai pas fait.", "OK, I didn't do it."), costo)
        }
        if (enter != null) permitido = true
        val resto = pendientes
        pendientes = emptyList()
        if (p != null) listos += resultadoTexto(p, "The user approved: yes, go ahead.", herramientaPropia = true)
        // La acción con Enter se hace ahora y Claude recibe su resultado como cualquier otra.
        return ejecutarLlamadas(listOfNotNull(enter) + resto) ?: seguir()
    }

    /** Pide la siguiente respuesta a Claude y la procesa, hasta terminar, pedir permiso o llegar al tope. */
    private suspend fun seguir(): Paso {
        while (true) {
            if (vueltas >= maxVueltas) return Paso.Tope(
                (idioma.t("Llegué al límite de pasos sin terminar.", "Ho raggiunto il limite di passi senza finire.",
                    "J'ai atteint la limite d'étapes sans finir.", "I hit the step limit before finishing.") +
                    (resumenAlTope()?.let { " $it" } ?: "")),
                costo,
            )
            vueltas++
            val r = try {
                // Asíncrona: «Fénix, para» la corta en el acto aunque Claude siga pensando.
                cliente.async().beta().messages().create(parametros()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Paso.Falla(mensajeDeError(e))
            }
            costo += r.usage().let { u ->
                costoUsd(modelo, u.inputTokens(), u.cacheCreationInputTokens().orElse(0), u.cacheReadInputTokens().orElse(0), u.outputTokens())
            }
            val texto = r.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(" ").trim()
            if (texto.isNotBlank()) ultimoTexto = texto
            mensajes += r.toParam()
            when (r.stopReason().orElse(null)) {
                BetaStopReason.REFUSAL -> return Paso.Falla(idioma.t(
                    "Claude no quiso hacer esa tarea.", "Claude non ha voluto fare questo compito.",
                    "Claude n'a pas voulu faire cette tâche.", "Claude declined that task."))
                BetaStopReason.MAX_TOKENS, BetaStopReason.MODEL_CONTEXT_WINDOW_EXCEEDED -> return Paso.Falla(idioma.t(
                    "La tarea se hizo demasiado larga para Claude.", "Il compito è diventato troppo lungo per Claude.",
                    "La tâche est devenue trop longue pour Claude.", "The task got too long for Claude."))
                BetaStopReason.PAUSE_TURN -> continue
                BetaStopReason.TOOL_USE -> {
                    val llamadas = r.content().mapNotNull { it.toolUse().orElse(null) }
                    ejecutarLlamadas(llamadas)?.let { return it }
                }
                else -> return Paso.Fin(texto.ifBlank { ultimoTexto }, costo)
            }
        }
    }

    /**
     * Al llegar al tope: una última llamada sin herramientas para que Claude diga, en pasado, qué hizo y qué faltó
     * (el último texto suelto que escribió suele ser algo como «Voy a bajar», o en inglés). null si falla.
     */
    private suspend fun resumenAlTope(): String? = try {
        mensajes += BetaMessageParam.ofUser(
            "You've reached the step limit; stop now and don't use any tool. In one or two short sentences, in the " +
                "language the task was written in, say in past tense what you managed to do and what is still missing. " +
                "Do not say the task is done.",
        )
        val r = cliente.async().beta().messages()
            .create(parametros().toBuilder().toolChoice(BetaToolChoiceNone.builder().build()).build()).await()
        costo += r.usage().let { u ->
            costoUsd(modelo, u.inputTokens(), u.cacheCreationInputTokens().orElse(0), u.cacheReadInputTokens().orElse(0), u.outputTokens())
        }
        mensajes += r.toParam()
        if (r.stopReason().orElse(null) == BetaStopReason.REFUSAL) null
        else r.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString(" ").trim().ifEmpty { null }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * Ejecuta las llamadas en orden y deja sus resultados como el siguiente mensaje del usuario.
     * Devuelve un [Paso] si hay que parar aquí (permiso o falla); null para seguir con Claude.
     */
    private suspend fun ejecutarLlamadas(llamadas: List<BetaToolUseBlock>): Paso? {
        var fallo = listos.any { it.toolResult().orElse(null)?.isError()?.orElse(false) == true }
        for ((i, ll) in llamadas.withIndex()) {
            if (fallo) {
                listos += resultadoTexto(ll, entorno.textoNoEjecutado, error = true)
                continue
            }
            if (ll.toolsetName().orElse(null) == entorno.toolset) {
                val datos = entrada(ll)
                val conEnter = pulsaEnter(ll.name(), datos)
                if (conEnter && !permitido) {
                    enterAbierto = ll
                    pendientes = llamadas.drop(i + 1)
                    return Paso.Permiso(resumenEnter(ll.name(), datos), costo)
                }
                val res = try {
                    entorno.ejecutar(ll.name(), datos)
                } catch (e: EntornoTerminado) {
                    return terminarConFalla(e.message ?: "?")
                }
                if (!res.error) when {
                    // Con Enter lo escrito ya se envió: queda solo lo que va después del último salto de línea.
                    ll.name() == "type" -> ultimoEscrito = texto(datos).split('\n', '\r').last()
                    conEnter -> ultimoEscrito = ""
                }
                val foto = if (!res.error && i == llamadas.lastIndex && ll.name() !in setOf("screenshot", "zoom")) entorno.fotoFinal() else null
                listos += resultadoEntorno(ll, res, foto)
                if (res.error) fallo = true
            } else if (ll.name() == "pedir_permiso") {
                val resumen = entrada(ll)["resumen"]?.jsonPrimitive?.contentOrNull ?: "?"
                permisoAbierto = ll
                pendientes = llamadas.drop(i + 1)
                return Paso.Permiso(resumen, costo)
            } else {
                listos += resultadoTexto(ll, "Error: unknown tool ${ll.name()}.", error = true, herramientaPropia = true)
                fallo = true
            }
        }
        mensajes += BetaMessageParam.ofUserOfContentBlockParams(listos.toList())
        listos.clear()
        return null
    }

    /** «Pulsar Enter: <las últimas palabras escritas>», o la tecla si no se escribió nada. */
    private fun resumenEnter(accion: String, e: JsonObject): String {
        val t = texto(e)
        val escrito = (if (accion == "type") ultimasPalabras(t) else "").ifEmpty { ultimasPalabras(ultimoEscrito) }
        val que = escrito.ifEmpty { if (accion == "type") "Enter" else t.trim() }
        return idioma.t("Pulsar Enter: $que", "Premere Invio: $que", "Appuyer sur Entrée : $que", "Press Enter: $que")
    }

    private fun texto(e: JsonObject): String = (e["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun terminarConFalla(mensaje: String): Paso {
        listos.clear(); pendientes = emptyList()
        return Paso.Falla(mensaje)
    }

    private fun entrada(ll: BetaToolUseBlock): JsonObject =
        try { Json.parseToJsonElement(jsonMapper().writeValueAsString(ll._input())).jsonObject } catch (_: Exception) { JsonObject(emptyMap()) }

    private fun resultadoTexto(ll: BetaToolUseBlock, texto: String, error: Boolean = false, herramientaPropia: Boolean = false) =
        BetaContentBlockParam.ofToolResult(
            BetaToolResultBlockParam.builder().toolUseId(ll.id()).apply {
                if (!herramientaPropia && ll.toolsetName().isPresent) toolsetName(entorno.toolset)
                if (error) isError(true)
            }.contentOfBlocks(listOf(BetaToolResultBlockParam.Content.Block.ofText(texto))).build(),
        )

    private fun resultadoEntorno(ll: BetaToolUseBlock, res: ResultadoAccion, fotoExtra: ByteArray? = null): BetaContentBlockParam {
        val bloques = mutableListOf<BetaToolResultBlockParam.Content.Block>()
        res.texto?.let { bloques += BetaToolResultBlockParam.Content.Block.ofText(it) }
        for (png in listOfNotNull(res.png, fotoExtra)) {
            bloques += BetaToolResultBlockParam.Content.Block.ofImage(
                BetaBase64ImageSource.builder().mediaType(BetaBase64ImageSource.MediaType.IMAGE_PNG)
                    .data(Base64.getEncoder().encodeToString(png)).build(),
            )
        }
        if (!res.error) res.pestanas?.let { tabs ->
            bloques += BetaToolResultBlockParam.Content.Block.ofBrowserState(
                BetaBrowserStateBlockParam.builder().tabs(tabs.map {
                    BetaBrowserStateTabEntry.builder().tabId(it.id).title(it.titulo).url(it.url).apply { if (it.activa) active(true) }.build()
                }).apply { res.abiertas.forEach { addTabOpenedStateChange(it) } }.build(),
            )
        }
        if (bloques.isEmpty()) bloques += BetaToolResultBlockParam.Content.Block.ofText("OK")
        return BetaContentBlockParam.ofToolResult(
            BetaToolResultBlockParam.builder().toolUseId(ll.id()).toolsetName(entorno.toolset)
                .apply { if (res.error) isError(true) }.contentOfBlocks(bloques).build(),
        )
    }

    private fun parametros(): MessageCreateParams = MessageCreateParams.builder()
        .model(modelo)
        .maxTokens(16_000L)
        .system(entorno.sistema)
        .apply { entorno.agregarHerramienta(this) }
        .addTool(PERMISO)
        .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.HIGH).build())
        .addBeta("server-side-fallback-2026-07-01")
        .fallbacksDefault()
        .cacheControl(BetaCacheControlEphemeral.builder().build())
        .messages(mensajes.toList())
        .build()

    private fun mensajeDeError(e: Exception): String = when (e) {
        is UnauthorizedException -> idioma.t(
            "Claude rechazó la clave. Vuelve a correr configurar-claude.fish.", "Claude ha rifiutato la chiave. Esegui di nuovo configurar-claude.fish.",
            "Claude a refusé la clé. Relance configurar-claude.fish.", "Claude rejected the key. Run configurar-claude.fish again.")
        is PaymentRequiredException, is PermissionDeniedException -> idioma.t(
            "Tu cuenta de Claude no tiene saldo o permiso para esto. Revisa console.anthropic.com.",
            "Il tuo account Claude non ha credito o permesso per questo. Controlla console.anthropic.com.",
            "Ton compte Claude n'a pas de crédit ou d'autorisation pour ça. Vérifie console.anthropic.com.",
            "Your Claude account has no credit or permission for this. Check console.anthropic.com.")
        is RateLimitException, is OverloadedException -> idioma.t(
            "Claude está ocupado; intenta en un minuto.", "Claude è occupato; riprova tra un minuto.",
            "Claude est occupé ; réessaie dans une minute.", "Claude is busy; try again in a minute.")
        is AnthropicIoException -> idioma.t(
            "No hay internet para Claude.", "Non c'è internet per Claude.", "Pas d'internet pour Claude.", "No internet for Claude.")
        is AnthropicServiceException -> idioma.t("Claude respondió con un error", "Claude ha risposto con un errore",
            "Claude a répondu par une erreur", "Claude answered with an error") + ": " + (e.message ?: e.statusCode().toString())
        else -> idioma.t("No pude hablar con Claude", "Non sono riuscito a parlare con Claude",
            "Je n'ai pas pu parler à Claude", "I couldn't reach Claude") + ": " + (e.message ?: e.javaClass.simpleName)
    }

    companion object {
        private val PERMISO: BetaTool = BetaTool.builder()
            .name("pedir_permiso")
            .description("Pide permiso a Juan por voz antes de una acción delicada (comprar, pagar, enviar, borrar, publicar, iniciar sesión, aceptar términos, descargar, escribir en una terminal o cambiar ajustes del sistema). Devuelve su respuesta.")
            .inputSchema(
                BetaTool.InputSchema.builder()
                    .properties(JsonValue.from(mapOf("resumen" to mapOf(
                        "type" to "string",
                        "description" to "Qué vas a hacer, en una frase corta en el idioma de la tarea (p. ej. «Enviar el formulario de reserva»).",
                    ))))
                    .addRequired("resumen")
                    .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                    .build(),
            )
            .strict(true)
            .build()
    }
}

/** Costo aproximado en dólares de una respuesta de Claude (precios por millón de tokens). */
fun costoUsd(modelo: String, entrada: Long, escrituraCache: Long, lecturaCache: Long, salida: Long): Double {
    val (pin, pout, pcache) = when {
        "opus" in modelo -> Triple(4.0, 20.0, 0.20)
        "sonnet" in modelo -> Triple(2.0, 10.0, 0.10)
        "haiku" in modelo -> Triple(0.10, 0.50, 0.01)
        else -> Triple(4.0, 20.0, 0.20)
    }
    return (entrada * pin + escrituraCache * pin * 1.25 + lecturaCache * pcache + salida * pout) / 1_000_000.0
}
