package com.fenixasistente.app.voz

import java.util.Locale

/** Español en orden de preferencia paral usuario (Colombia). Google suele traer sin conexión es-US y es-ES. */
private val PREFERIDOS = listOf("es-CO", "es-US", "es-419", "es-MX", "es-ES")

/**
 * Idiomas a probar con el reconocedor, en orden.
 * @param instalados los que el teléfono dice tener descargados (null = no lo sabemos).
 */
fun candidatosIdioma(instalados: List<String>?): List<String> {
    val espanoles = instalados.orEmpty()
        .map { Locale.forLanguageTag(it).toLanguageTag() }
        .filter { it == "es" || it.startsWith("es-") }
        .distinct()
    if (espanoles.isEmpty()) return PREFERIDOS
    return PREFERIDOS.filter { it in espanoles } + espanoles.filter { it !in PREFERIDOS }
}
