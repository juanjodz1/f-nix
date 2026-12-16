package com.fenixasistente.app.voz

import com.fenixasistente.app.idioma.Idioma

sealed interface ResultadoOido {
    /** @param idioma el que detectó el reconocimiento de voz, si lo sabe. */
    data class Texto(val texto: String, val idioma: Idioma? = null) : ResultadoOido
    data object Silencio : ResultadoOido
    data class Error(val mensaje: String) : ResultadoOido
}

/** Escucha una frase y la devuelve como texto. */
interface Oido {
    /** Si en [maxSilencioMs] no empieza a hablar nadie, devuelve [ResultadoOido.Silencio]. */
    suspend fun escuchar(maxSilencioMs: Long): ResultadoOido
    /**
     * Como [escuchar], pero sin adivinar el idioma: para la respuesta a una pregunta (un «sí» corto se confunde con
     * el «see» inglés). Quien no distingue idiomas escucha como siempre.
     */
    suspend fun escucharEn(maxSilencioMs: Long, idioma: Idioma): ResultadoOido = escuchar(maxSilencioMs)
    fun cancelar()
}
