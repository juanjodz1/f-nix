package com.fenixasistente.pc.sistema

import com.fenixasistente.app.activacion.FuenteAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Un micrófono abierto: [leer] devuelve -1 cuando se cerró o se cortó. */
interface CanalAudio : FuenteAudio, AutoCloseable

/** Abre el micrófono; null si no se pudo. */
fun interface Microfono {
    fun abrir(): CanalAudio?
}

/** 16 kHz, mono, 16 bits: lo que esperan Vosk y whisper. */
val PW_RECORD = listOf("pw-record", "--raw", "--rate", "16000", "--channels", "1", "--format", "s16", "-")

/** El micrófono de PipeWire: un proceso `pw-record` que escribe las muestras por su salida. */
class MicrofonoPipeWire(private val comando: List<String> = PW_RECORD) : Microfono {
    override fun abrir(): CanalAudio? = try {
        val p = ProcessBuilder(comando).redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))).start()
        CanalProceso(p)
    } catch (_: IOException) {
        null
    }
}

private class CanalProceso(private val proceso: Process) : CanalAudio {
    private val entrada: InputStream = proceso.inputStream
    private var bytes = ByteArray(0)
    private var sobra = -1   // un byte suelto de la lectura anterior
    @Volatile private var cerrado = false

    override suspend fun leer(buffer: ShortArray): Int = withContext(Dispatchers.IO) {
        if (cerrado) return@withContext -1
        if (bytes.size < buffer.size * 2) bytes = ByteArray(buffer.size * 2)
        var inicio = 0
        if (sobra >= 0) { bytes[0] = sobra.toByte(); sobra = -1; inicio = 1 }
        val n = try { entrada.read(bytes, inicio, buffer.size * 2 - inicio) } catch (_: IOException) { -1 }
        if (n < 0) return@withContext -1
        val total = inicio + n
        val muestras = total / 2
        for (i in 0 until muestras) {
            buffer[i] = ((bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
        }
        if (total % 2 == 1) sobra = bytes[total - 1].toInt() and 0xFF
        muestras
    }

    override fun close() {
        cerrado = true
        proceso.destroy()
        runCatching { entrada.close() }
    }
}

/**
 * Una grabación de Fénix que quedó suelta: el mismo `pw-record` con los mismos argumentos, pero su padre ya no es
 * Java (Fénix se cerró de golpe y systemd la adoptó). pw-record no se detiene solo cuando nadie lee su audio.
 */
fun esGrabacionHuerfana(comando: String?, argumentos: List<String>, comandoPadre: String?): Boolean =
    comando?.substringAfterLast('/') == PW_RECORD.first() && argumentos == PW_RECORD.drop(1) &&
        comandoPadre?.substringAfterLast('/') != "java"

/** Detiene las grabaciones sueltas de un Fénix anterior; devuelve cuántas. */
fun matarGrabacionesHuerfanas(): Int = ProcessHandle.allProcesses().toList().count { p ->
    val info = p.info()
    val padre = p.parent().flatMap { it.info().command() }.orElse(null)
    val huerfana = esGrabacionHuerfana(info.command().orElse(null), info.arguments().map { it.toList() }.orElse(emptyList()), padre)
    if (huerfana) p.destroy()
    huerfana
}

/** Al cerrar Fénix: Java no detiene a sus hijos (pw-record, piper, pw-play), así que se detienen aquí. */
fun terminarHijos() {
    ProcessHandle.current().descendants().forEach { it.destroy() }
}
