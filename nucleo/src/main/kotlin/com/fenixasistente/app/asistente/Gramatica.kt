package com.fenixasistente.app.asistente

import com.fenixasistente.app.herramientas.Herramienta

/**
 * Gramáticas GBNF para llama.cpp. Obligan al modelo a responder con:
 *  - texto normal en español (que no empiece por «{»), o
 *  - una llamada JSON exacta a una herramienta conocida, con sus parámetros por nombre.
 * Así un modelo pequeño no puede inventarse herramientas ni romper el JSON.
 */
object Gramatica {
    private const val COMUNES = """
texto ::= [^{ \t\n] .*
cadena ::= "\"" ( [^"\\\x00-\x1f] | "\\" ["\\/nt] )* "\""
"""

    /** Solo texto: para la respuesta final, después de usar una herramienta. */
    const val SOLO_TEXTO: String = "root ::= texto\n$COMUNES"

    fun decision(herramientas: List<Herramienta>): String {
        if (herramientas.isEmpty()) return SOLO_TEXTO
        val reglas = herramientas.joinToString("\n") { h -> "ll-${regla(h.nombre)} ::= ${llamada(h)}" }
        val alternativas = herramientas.joinToString(" | ") { "ll-${regla(it.nombre)}" }
        return "root ::= texto | $alternativas\n$reglas\n$COMUNES"
    }

    private fun regla(nombre: String) = nombre.replace('_', '-')

    private fun llamada(h: Herramienta): String {
        val obligatorios = h.parametros.keys.filter { it !in h.opcionales }
        val opcionales = h.parametros.keys.filter { it in h.opcionales }
        require(obligatorios.isNotEmpty() || opcionales.size <= 1) {
            "${h.nombre}: con varios parámetros opcionales hace falta al menos uno obligatorio"
        }
        val partes = mutableListOf<String>()
        obligatorios.forEachIndexed { i, p ->
            partes += (if (i > 0) "\", \" " else "") + "\"\\\"$p\\\": \" cadena"
        }
        opcionales.forEach { p ->
            val coma = if (obligatorios.isNotEmpty()) "\", \" " else ""
            partes += "( $coma\"\\\"$p\\\": \" cadena )?"
        }
        val args = if (partes.isEmpty()) "" else partes.joinToString(" ") + " "
        return "\"{\\\"herramienta\\\": \\\"${h.nombre}\\\", \\\"args\\\": {\" $args\"}}\""
    }
}
