package com.fenixasistente.pc.escritorio

import com.fenixasistente.pc.sistema.Comandos

/** El portapapeles de Juan: para escribir tildes, ñ o emojis se pega y luego se deja como estaba. */
interface Portapapeles {
    /** Texto que hay ahora; null si no hay texto o no se puede leer. */
    suspend fun leer(): String?
    /** false si no se pudo (p. ej. falta wl-clipboard). */
    suspend fun poner(texto: String): Boolean
}

/** Con `wl-paste`/`wl-copy` (paquete wl-clipboard). Sin ellos, leer = null y poner = false. */
class PortapapelesWayland(private val comandos: Comandos) : Portapapeles {
    override suspend fun leer(): String? = runCatching {
        comandos.correr("wl-paste", "--no-newline", "--type", "text").takeIf { it.codigo == 0 }?.texto
    }.getOrNull()

    override suspend fun poner(texto: String): Boolean = runCatching {
        comandos.correr("wl-copy", "--", texto).codigo == 0
    }.getOrDefault(false)
}
