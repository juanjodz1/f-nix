package com.fenixasistente.pc.navegador

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URI

private val MODIFICADORES = mapOf(
    "ctrl" to "Control", "control" to "Control",
    "alt" to "Alt", "option" to "Alt",
    "shift" to "Shift",
    "cmd" to "Meta", "command" to "Meta", "super" to "Meta", "meta" to "Meta", "win" to "Meta",
)

private val TECLAS = mapOf(
    "esc" to "Escape", "escape" to "Escape",
    "return" to "Enter", "enter" to "Enter",
    "up" to "ArrowUp", "down" to "ArrowDown", "left" to "ArrowLeft", "right" to "ArrowRight",
    "arrowup" to "ArrowUp", "arrowdown" to "ArrowDown", "arrowleft" to "ArrowLeft", "arrowright" to "ArrowRight",
    "page_up" to "PageUp", "pageup" to "PageUp", "page_down" to "PageDown", "pagedown" to "PageDown",
    "space" to "Space", "del" to "Delete", "delete" to "Delete", "backspace" to "Backspace",
    "tab" to "Tab", "home" to "Home", "end" to "End", "insert" to "Insert",
)

/**
 * Convierte el texto de la acción `key` del navegador de Claude («Enter», «ctrl+a», «Backspace Backspace»)
 * en las pulsaciones que entiende Playwright: una por cada parte separada por espacios.
 */
fun teclasPlaywright(texto: String): List<String> =
    texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { acorde ->
        acorde.split("+").filter { it.isNotEmpty() }.map { parte ->
            val p = parte.lowercase()
            MODIFICADORES[p] ?: TECLAS[p] ?: when {
                parte.length == 1 -> parte
                Regex("f\\d{1,2}").matches(p) -> p.uppercase()
                else -> parte.replaceFirstChar { it.uppercase() }
            }
        }.joinToString("+")
    }

/**
 * La URL que Fénix acepta abrir: solo http y https (una dirección sin esquema se toma como https).
 * Devuelve null para javascript:, file:, data:, ftp: y cualquier otra cosa.
 */
fun urlParaNavegar(url: String): String? {
    val u = url.trim()
    if (u.isEmpty()) return null
    val conEsquema = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(u) && !Regex("^[^/:]+:\\d+").containsMatchIn(u)) u else "https://$u"
    val uri = try { URI(conEsquema) } catch (e: Exception) { return null }
    val esquema = uri.scheme?.lowercase() ?: return null
    if (esquema != "http" && esquema != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return conEsquema
}

private val ENTER = setOf("return", "enter", "kp_enter", "iso_enter", "numpadenter", "linefeed")
private val CONTROL = setOf("ctrl", "control", "control_l", "control_r")

/**
 * true si la acción de Claude pulsaría Enter (envía mensajes y formularios, corre comandos en una terminal): una tecla con
 * Enter, sola o con modificadores, o Ctrl+M / Ctrl+J, que en una terminal hacen lo mismo; o un texto con salto de línea.
 * Sirve para el navegador y el escritorio: los clics y la rueda del escritorio también aprietan las teclas de «text».
 */
fun pulsaEnter(accion: String, entrada: JsonObject): Boolean {
    val texto = (entrada["text"] as? JsonPrimitive)?.contentOrNull ?: return false
    if (accion == "type") return '\n' in texto || '\r' in texto
    return texto.trim().split(Regex("\\s+")).any { acorde ->
        val partes = acorde.split('+').map { it.trim().lowercase() }
        partes.any { it in ENTER } || (partes.any { it in CONTROL } && partes.any { it == "m" || it == "j" })
    }
}

/** Las últimas palabras de [texto] (hasta 6 y 80 letras), para decir en voz alta qué se enviaría. */
fun ultimasPalabras(texto: String): String =
    texto.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.takeLast(6).joinToString(" ").takeLast(80)
