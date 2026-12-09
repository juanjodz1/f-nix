package com.fenixasistente.app.voz


sealed interface ResultadoOido {
    data class Texto(val texto: String) : ResultadoOido
    data object Silencio : ResultadoOido
    data class Error(val mensaje: String) : ResultadoOido
}

/** Escucha una frase y la devuelve como texto. */
interface Oido {
    /** Si en [maxSilencioMs] no empieza a hablar nadie, devuelve [ResultadoOido.Silencio]. */
    suspend fun escuchar(maxSilencioMs: Long): ResultadoOido
    fun cancelar()
}
