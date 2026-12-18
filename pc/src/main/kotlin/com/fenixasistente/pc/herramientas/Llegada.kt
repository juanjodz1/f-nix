package com.fenixasistente.pc.herramientas

import com.fenixasistente.app.herramientas.simplificar
import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val ORDEN_LLEGADA = mapOf(
    Idioma.ES to Regex("^(?:ya )?(?:llegue(?: a (?:la )?casa)?|estoy en (?:la )?casa)(?: (?:y |e )?(?:vamos a jugar(?: a)?|juguemos(?: a)?|abre|abreme) (.+))?$"),
    Idioma.IT to Regex("^(?:sono a casa|sono arrivat[oa](?: a casa)?|eccomi a casa)(?: (?:e )?(?:giochiamo a|apri) (.+))?$"),
    Idioma.FR to Regex("^(?:je suis (?:rentre|rentree|a la maison))(?: (?:et )?(?:on joue a|jouons a|ouvre) (.+))?$"),
    Idioma.EN to Regex("^(?:i m|im|i am) (?:home|back)(?: (?:and )?(?:let s play|lets play|open) (.+))?$"),
)

/** Texto sin tildes, signos ni «fénix» delante: «Fénix, ya llegué.» → «ya llegue». */
internal fun normalizarOrden(t: String) =
    simplificar(t).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim().removePrefix("fenix ")

/**
 * «Llegué», «estoy en casa, vamos a jugar Hades», «I'm home»… → `{}` sin juego o `{"juego": "hades"}`.
 * Preguntas, otras frases o un juego de más de 5 palabras → null.
 */
fun atajoLlegada(t: String, idioma: Idioma = Idioma.ES): JsonObject? {
    if ('?' in t) return null
    val m = ORDEN_LLEGADA.getValue(idioma).matchEntire(normalizarOrden(t)) ?: return null
    val juego = m.groupValues[1].trim()
    if (juego.isEmpty()) return JsonObject(emptyMap())
    if (juego.split(" ").size > 5) return null
    return JsonObject(mapOf("juego" to JsonPrimitive(juego)))
}

internal val ATAJO_LLEGADA = porIdioma(::atajoLlegada)
