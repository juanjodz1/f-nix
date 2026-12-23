package com.fenixasistente.pc.sistema

import com.fenixasistente.pc.voz.ArchivosVoz
import java.io.File

/** Dónde guarda Fénix sus cosas en el PC (siguiendo las carpetas estándar de Linux). */
object Rutas {
    private val home = File(System.getProperty("user.home"))
    private fun xdg(variable: String, porDefecto: String) =
        System.getenv(variable)?.takeIf { it.isNotBlank() }?.let(::File) ?: File(home, porDefecto)

    val datos: File get() = File(xdg("XDG_DATA_HOME", ".local/share"), "fenix")
    val ajustes: File get() = File(xdg("XDG_CONFIG_HOME", ".config"), "fenix")
    /** A quién puede escribir Fénix: nombre y dirección (lo lee y escribe solo Fénix). */
    val contactos: File get() = File(ajustes, "contactos.json")
    /** Marca de que ya se avisó, una vez, de que hay correos en las notas. */
    val avisoContactos: File get() = File(datos, "contactos-aviso")
    val modelos: File get() = File(datos, "modelos")
    val llamaServer: File get() = File(datos, "llama/llama-server")
    val registroServidor: File get() = File(datos, "llama-server.log")
    val pidServidor: File get() = File(datos, "llama-server.pid")
    /** Las últimas cosas que Fénix hizo con tus archivos, para poder deshacerlas (etapa 5). */
    val operaciones: File get() = File(datos, "operaciones.json")
    /** La papelera de GNOME (formato freedesktop). */
    val papelera: File get() = File(xdg("XDG_DATA_HOME", ".local/share"), "Trash")

    // Voz (etapa 2): lo instala pc/instalar-voz.fish.
    val voz: File get() = File(datos, "voz")
    val whisperServidor: File get() = File(voz, ArchivosVoz.WHISPER)
    val whisperModelo: File get() = File(voz, ArchivosVoz.WHISPER_MODELO)
    val piper: File get() = File(voz, ArchivosVoz.PIPER)
    val vozPiper: File get() = File(voz, ArchivosVoz.VOZ)
    val vozPiperJson: File get() = File(voz, ArchivosVoz.VOZ_JSON)
    val vosk: File get() = File(voz, ArchivosVoz.VOSK)
    val pidWhisper: File get() = File(datos, "whisper-server.pid")
    val registroWhisper: File get() = File(datos, "whisper-server.log")

    /**
     * Carpeta que vigila Fénix para el atajo de teclado (en memoria, se borra al apagar). Sin XDG_RUNTIME_DIR, una en /tmp
     * solo si es del usuario y con permisos 700 ([buzonPrivado]); si no, null y el atajo queda apagado.
     */
    val buzon: File? get() = System.getenv("XDG_RUNTIME_DIR")?.takeIf { it.isNotBlank() && File(it).isDirectory }
        ?.let { File(it, "fenix") } ?: buzonPrivado(File("/tmp/fenix-${System.getProperty("user.name")}"))
}
