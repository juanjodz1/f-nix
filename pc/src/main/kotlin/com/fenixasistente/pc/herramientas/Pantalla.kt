package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.Herramienta
import com.fenixasistente.app.herramientas.ResultadoHerramienta
import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.herramientas.texto
import com.fenixasistente.app.llm.MotorNoDisponible
import com.fenixasistente.pc.motor.SinVision
import com.fenixasistente.pc.pantalla.Captura
import com.fenixasistente.pc.pantalla.ModoPantalla
import com.fenixasistente.pc.pantalla.ResultadoCaptura
import com.fenixasistente.pc.pantalla.achicar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val PREGUNTA_PANTALLA = Regex(
    "^(que (dice|pone) (esto|aqui|ahi|eso)|que (dice|hay en|ves en) (mi|la) pantalla|que (ves|es esto|es eso)" +
        "|(lee|leeme|mira|revisa) (mi|la) pantalla|explicame (esto|eso|este error|lo que hay en (mi|la) pantalla))$",
)

/** Preguntas claras sobre la pantalla; la pregunta va tal cual al modelo. Lo demás lo decide el modelo. */
fun atajoPantalla(texto: String): JsonObject? {
    val s = simplificar(texto).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        .removePrefix("fenix ").removeSuffix(" por favor")
    return if (PREGUNTA_PANTALLA.matches(s)) JsonObject(mapOf("pregunta" to JsonPrimitive(texto.trim()))) else null
}

const val MENSAJE_PANTALLA_NEGADA = "GNOME no me dejó ver la pantalla. Si alguna vez le dijiste que no, GNOME lo recuerda: " +
    "para que vuelva a preguntar, corre en una terminal fish ~/f-nix/pc/permitir-pantalla.fish y pídemelo otra vez."
const val MENSAJE_SIN_VISION = "Para ver tu pantalla me falta una pieza (853 MB). Bájala desde el globo."

/**
 * «¿Qué dice esto?»: esconde a Fénix, toma la foto de la pantalla, la achica y se la muestra al modelo con la pregunta.
 * La foto no se guarda ni sale del PC.
 */
class HerramientaPantalla(
    private val captura: Captura,
    private val ver: suspend (String, ByteArray) -> String,
    private val esconder: suspend (suspend () -> ResultadoCaptura) -> ResultadoCaptura,
    /** Con el modo pantalla activo, cualquier frase (que no sea orden clara de otra herramienta) mira de nuevo. */
    private val modo: ModoPantalla? = null,
) : Herramienta {
    override val nombre = "ver_pantalla"
    override val descripcion = "Mira lo que hay ahora en la pantalla del computador y responde una pregunta sobre eso " +
        "(leer un texto, explicar un error, decir qué es algo)."
    override val parametros = mapOf("pregunta" to "lo que el usuario quiere saber de su pantalla")
    override val opcionales = setOf("pregunta")
    override val ejemplos = listOf(
        "¿Qué dice esto?" to """{"pregunta": "¿Qué dice esto?"}""",
        "Tradúceme lo que hay en la pantalla" to """{"pregunta": "Tradúceme lo que hay en la pantalla"}""",
    )
    // Esta herramienta va última en la lista: los atajos de las demás («pon música») se revisan antes.
    override fun atajo(texto: String) = atajoPantalla(texto)
        ?: texto.trim().takeIf { it.isNotEmpty() && modo?.activo?.value == true }
            ?.let { JsonObject(mapOf("pregunta" to JsonPrimitive(it))) }

    override suspend fun ejecutar(args: JsonObject): ResultadoHerramienta {
        val pregunta = args.texto("pregunta")?.trim()?.ifEmpty { null } ?: "¿Qué hay en mi pantalla?"
        val resultado = mirar(pregunta)
        // Si salió bien, las siguientes frases vuelven a mirar; si falló, no repetir el mismo error en cada mensaje.
        if (resultado is ResultadoHerramienta.Ok) modo?.activar() else modo?.apagar()
        return resultado
    }

    private suspend fun mirar(pregunta: String): ResultadoHerramienta {
        val png = when (val r = esconder { captura.capturar() }) {
            is ResultadoCaptura.Ok -> r.png
            ResultadoCaptura.Negada -> return ResultadoHerramienta.Error(MENSAJE_PANTALLA_NEGADA)
            is ResultadoCaptura.Fallo -> return ResultadoHerramienta.Error("No pude tomar la foto de la pantalla: ${r.mensaje}.")
        }
        return try {
            val chica = withContext(Dispatchers.Default) { achicar(png) }
            ResultadoHerramienta.Ok(ver(pregunta, chica).ifBlank { "Miré la pantalla, pero no supe qué decir. Pregúntame de otra forma." })
        } catch (_: SinVision) {
            ResultadoHerramienta.Error(MENSAJE_SIN_VISION)
        } catch (e: MotorNoDisponible) {
            ResultadoHerramienta.Error(e.message ?: "El modelo no está listo.")
        }
    }
}
