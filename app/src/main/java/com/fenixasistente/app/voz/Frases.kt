package com.fenixasistente.app.voz

/**
 * Junta los trozos de texto que va soltando el modelo y entrega frases completas,
 * para poder hablar la primera frase mientras el resto se sigue generando.
 */
class DivisorFrases {
    private val buffer = StringBuilder()

    /** Añade un trozo y devuelve las frases que quedaron completas (puede ser ninguna). */
    fun agregar(fragmento: String): List<String> {
        buffer.append(fragmento)
        val frases = mutableListOf<String>()
        var inicio = 0
        var i = 0
        while (i < buffer.length) {
            val c = buffer[i]
            val fin = when {
                c == '\n' -> true
                c in ".!?…" -> i + 1 < buffer.length && buffer[i + 1].isWhitespace() && !esAbreviatura(i)
                else -> false
            }
            if (fin) {
                buffer.substring(inicio, i + 1).trim().takeIf { it.isNotEmpty() }?.let(frases::add)
                inicio = i + 1
            }
            i++
        }
        buffer.delete(0, inicio)
        return frases
    }

    /** Lo que quedó sin cerrar al terminar la respuesta (o null si no queda nada). */
    fun terminar(): String? {
        val resto = buffer.toString().trim()
        buffer.clear()
        return resto.ifEmpty { null }
    }

    private fun esAbreviatura(posPunto: Int): Boolean {
        if (buffer[posPunto] != '.') return false
        var j = posPunto
        while (j > 0 && buffer[j - 1].isLetter()) j--
        return buffer.substring(j, posPunto).lowercase() in ABREVIATURAS
    }

    private companion object {
        val ABREVIATURAS = setOf("sr", "sra", "srta", "dr", "dra", "ud", "uds", "etc", "lic", "ing", "av")
    }
}
