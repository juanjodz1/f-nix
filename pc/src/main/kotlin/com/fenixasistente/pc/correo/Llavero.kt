package com.fenixasistente.pc.correo

import com.fenixasistente.pc.sistema.Comandos

/** Nombres con que se guardan en el llavero la dirección de Gmail y su contraseña de aplicación. */
const val GMAIL_CUENTA = "gmail-cuenta"
const val GMAIL_CLAVE = "gmail-clave"

/** La clave de la API de Claude (para el navegador); la guarda `pc/configurar-claude.fish`. */
const val CLAUDE_CLAVE = "claude-api"

/** Secretos guardados fuera del repo y de los archivos de ajustes. */
interface Llavero {
    /** El secreto guardado con ese nombre, o null si no hay. */
    suspend fun leer(servicio: String): String?
}

/**
 * El llavero de GNOME (Secret Service), por medio de `secret-tool`. Los secretos los guarda Juan con
 * `pc/configurar-gmail.fish`; Fénix solo los lee y nunca los escribe en ningún archivo.
 */
class LlaveroGnome(private val comandos: Comandos) : Llavero {
    override suspend fun leer(servicio: String): String? {
        val s = comandos.correr("secret-tool", "lookup", "aplicacion", "fenix", "servicio", servicio)
        return if (s.codigo == 0) s.texto.trim().takeIf { it.isNotEmpty() } else null
    }
}
