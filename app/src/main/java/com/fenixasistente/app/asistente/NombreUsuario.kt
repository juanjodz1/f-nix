package com.fenixasistente.app.asistente

/** Máximo de caracteres (puntos de código) del nombre que va en el prompt. */
const val MAX_NOMBRE = 30

/**
 * El nombre que escribe el usuario, listo para el prompt: una sola línea, sin caracteres de control, sin espacios
 * de sobra y como mucho [MAX_NOMBRE] caracteres (sin partir emojis).
 */
fun limpiarNombre(crudo: String): String {
    val sinControles = crudo.codePoints()
        .map { if (it == '\n'.code || it == '\r'.code || it == '\t'.code) ' '.code else it }
        .filter { !Character.isISOControl(it) }
        .toArray()
    val unaLinea = String(sinControles, 0, sinControles.size).trim().replace(Regex("\\s+"), " ")
    val puntos = unaLinea.codePoints().limit(MAX_NOMBRE.toLong()).toArray()
    return String(puntos, 0, puntos.size).trim()
}
