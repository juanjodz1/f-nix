package com.fenixasistente.pc.sistema

import java.io.File

/** Dónde guarda Fénix sus cosas en el PC (siguiendo las carpetas estándar de Linux). */
object Rutas {
    private val home = File(System.getProperty("user.home"))
    private fun xdg(variable: String, porDefecto: String) =
        System.getenv(variable)?.takeIf { it.isNotBlank() }?.let(::File) ?: File(home, porDefecto)

    val datos: File get() = File(xdg("XDG_DATA_HOME", ".local/share"), "fenix")
    val ajustes: File get() = File(xdg("XDG_CONFIG_HOME", ".config"), "fenix")
    val modelos: File get() = File(datos, "modelos")
    val llamaServer: File get() = File(datos, "llama/llama-server")
    val registroServidor: File get() = File(datos, "llama-server.log")
    val pidServidor: File get() = File(datos, "llama-server.pid")
}
