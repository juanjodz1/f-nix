package com.fenixasistente.pc.correo

import com.fenixasistente.app.idioma.Idioma
import com.fenixasistente.app.idioma.porIdioma
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Cómo se dice «a mí» en cada idioma: el correo va a la propia dirección de Gmail. */
const val PARA_MI = "yo"

private val YO = mapOf(
    Idioma.ES to Regex("^(?:m[ií](?: mism[oa])?|yo)$", RegexOption.IGNORE_CASE),
    Idioma.EN to Regex("^(?:me|myself)$", RegexOption.IGNORE_CASE),
    Idioma.FR to Regex("^(?:moi(?:[- ]m[eê]me)?)$", RegexOption.IGNORE_CASE),
    Idioma.IT to Regex("^(?:me|mi|me stess[oa])$", RegexOption.IGNORE_CASE),
)

/** Las mismas formas de decir «yo» en cualquier idioma (para lo que pone el modelo en «para»). */
fun esParaMi(para: String) = para.trim().equals(PARA_MI, ignoreCase = true) || YO.values.any { it.matches(para.trim()) }

/**
 * Dos órdenes por idioma: «verbo + correo (+ a quién) + diciendo + idea» y «verbo + a quién + correo + diciendo + idea».
 * El grupo «yo» marca los verbos que ya dicen a quién («mándame»).
 */
private fun reglas(yo: String, otro: String, cosa: String, a: String, conector: String): List<Regex> {
    val verbo = "(?:(?<yo>$yo)|$otro)"
    val fin = ",?\\s+(?:$conector)(?:\\s+|(?<='))(?<idea>.+)$"
    return listOf(
        Regex("^$verbo\\s+$cosa(?:\\s+$a\\s+(?<para>.+?))?$fin", RegexOption.IGNORE_CASE),
        Regex("^$verbo\\s+$a\\s+(?<para>.+?)\\s+$cosa$fin", RegexOption.IGNORE_CASE),
    )
}

private val REGLAS = mapOf(
    Idioma.ES to reglas(
        "m[aá]ndame|env[ií]ame|escr[ií]beme|red[aá]ctame",
        "m[aá]ndales?|env[ií]ales?|escr[ií]beles?|manda|env[ií]a|escribe|redacta",
        "(?:un |una )?(?:correo(?: electr[oó]nico)?|e-?mail|mail)",
        "(?:a|para)",
        "diciendo(?:les?)?(?: que)?|que diga(?: que)?|para decir(?:les?)?(?: que)?|avis[aá]ndo(?:les?)?(?: que)?|que",
    ),
    Idioma.EN to reglas(
        "send me|write me|email me|mail me",
        "send|write|email|mail",
        "(?:an? )?(?:e-?mail|mail)",
        "to",
        "saying(?: that)?|that says(?: that)?|telling (?:him|her|them)(?: that)?|to say(?: that)?|that",
    ),
    Idioma.FR to reglas(
        "envoie[- ]moi|[ée]cris[- ]moi",
        "envoie|[ée]cris",
        "(?:un |une )?(?:e-?mail|mail|courriel)",
        "(?:à|a)",
        "disant(?: que| qu')?|qui dit(?: que| qu')?|pour (?:lui |leur )?dire(?: que| qu')?|que|qu'",
    ),
    Idioma.IT to reglas(
        "mandami|inviami|scrivimi",
        "manda|invia|scrivi",
        "(?:un'|una |un )?\\s*(?:e-?mail|mail)",
        "(?:a|al|alla|ai|agli)",
        "dicendo(?:gli|le)?(?: che)?|che dice(?: che)?|per dir(?:gli|le|e)(?: che)?|che",
    ),
)

private val FENIX = Regex("^f[eé]nix[,.]?\\s+", RegexOption.IGNORE_CASE)

/**
 * «Mándame un correo diciendo hola», «escríbele a mi jefe que estoy enfermo»: órdenes de correo tan claras que no se
 * le deja la decisión al modelo (uno pequeño a veces contestaba «enviado» sin enviar nada).
 * Devuelve {para, idea}; «para» es [PARA_MI] cuando el correo es para uno mismo, y falta si no se dijo a quién.
 */
fun atajoCorreo(texto: String, idioma: Idioma): JsonObject? {
    val t = texto.trim().replace(FENIX, "").trimEnd('.', '!', ' ')
    for (r in REGLAS.getValue(idioma)) {
        val m = r.find(t) ?: continue
        val idea = m.groups["idea"]?.value?.trim()?.ifEmpty { null } ?: continue
        val dicho = m.groups["para"]?.value?.trim()
        val para = when {
            dicho != null && YO.getValue(idioma).matches(dicho) -> PARA_MI
            dicho != null -> dicho
            m.groups["yo"] != null -> PARA_MI
            else -> null
        }
        return JsonObject(buildMap {
            para?.let { put("para", JsonPrimitive(it)) }
            put("idea", JsonPrimitive(idea))
        })
    }
    return null
}

val ATAJO_CORREO = porIdioma(::atajoCorreo)

private val ASUNTO = Regex("^\\s*(?:asunto|subject|objet|oggetto)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)

/** «Asunto: X», línea vacía y el texto → (X, texto). null si el modelo no lo escribió así. */
fun partirRedaccion(t: String): Pair<String, String>? {
    val lineas = t.trim().lines()
    val asunto = ASUNTO.find(lineas.firstOrNull() ?: return null)?.groupValues?.get(1)?.trim()?.ifEmpty { null } ?: return null
    val cuerpo = lineas.drop(1).joinToString("\n").trim().ifEmpty { null } ?: return null
    return asunto to cuerpo
}
