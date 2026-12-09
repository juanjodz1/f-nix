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

    // Voz (etapa 2): lo instala pc/instalar-voz.fish.
    val voz: File get() = File(datos, "voz")
    val whisperServidor: File get() = File(voz, "whisper-server")
    val whisperModelo: File get() = File(voz, "ggml-large-v3-turbo-q5_0.bin")
    val piper: File get() = File(voz, "piper/piper")
    val vozPiper: File get() = File(voz, "es_MX-claude-high.onnx")
    val vozPiperJson: File get() = File(voz, "es_MX-claude-high.onnx.json")
    val vosk: File get() = File(voz, "vosk")
    val pidWhisper: File get() = File(datos, "whisper-server.pid")
    val registroWhisper: File get() = File(datos, "whisper-server.log")

    /** Carpeta que vigila Fénix para el atajo de teclado (en memoria, se borra al apagar). */
    val buzon: File get() = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() && File(it).isDirectory }
        ?.let { File(it, "fenix") } ?: File("/tmp/fenix-${System.getProperty("user.name")}")
}
