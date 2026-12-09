package com.fenixasistente.pc.voz

import com.fenixasistente.app.activacion.ModeloVosk
import com.fenixasistente.app.voz.Oido
import com.fenixasistente.app.voz.ResultadoOido
import java.io.File

const val MENSAJE_SIN_VOZ = "Me falta la voz. En una terminal corre: fish ~/f-nix/pc/instalar-voz.fish"

/** Nombres de los archivos de voz dentro de ~/.local/share/fenix/voz (los pone pc/instalar-voz.fish). */
object ArchivosVoz {
    const val WHISPER = "whisper-server"
    const val WHISPER_MODELO = "ggml-large-v3-turbo-q5_0.bin"
    const val PIPER = "piper/piper"
    const val VOZ = "es_MX-claude-high.onnx"
    const val VOZ_JSON = "es_MX-claude-high.onnx.json"
    const val VOSK = "vosk"
}

/** Qué partes de la voz están instaladas: oír (whisper), hablar (Piper) y la frase de activación (Vosk). */
data class EstadoVoz(val oido: Boolean, val voz: Boolean, val frase: Boolean) {
    /** Qué decir si falta algo; null si está todo. */
    val falta: String? get() = if (oido && voz && frase) null else MENSAJE_SIN_VOZ
}

fun revisarVoz(carpeta: File): EstadoVoz {
    fun hay(n: String) = File(carpeta, n).isFile
    return EstadoVoz(
        oido = hay(ArchivosVoz.WHISPER) && hay(ArchivosVoz.WHISPER_MODELO),
        voz = hay(ArchivosVoz.PIPER) && hay(ArchivosVoz.VOZ) && hay(ArchivosVoz.VOZ_JSON),
        frase = ModeloVosk.listo(File(carpeta, ArchivosVoz.VOSK)),
    )
}

/** El oído cuando la voz no está instalada: siempre dice cómo instalarla. */
object OidoSinVoz : Oido {
    override suspend fun escuchar(maxSilencioMs: Long) = ResultadoOido.Error(MENSAJE_SIN_VOZ)
    override fun cancelar() {}
}
